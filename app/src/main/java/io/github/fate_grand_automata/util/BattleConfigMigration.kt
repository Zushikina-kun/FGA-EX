package io.github.fate_grand_automata.util

import androidx.documentfile.provider.DocumentFile
import io.github.fate_grand_automata.prefs.BattleConfigFile
import io.github.fate_grand_automata.prefs.IBattleConfigStorage
import io.github.fate_grand_automata.prefs.core.PrefsCore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

/**
 * One-time migration that copies battle configs from their legacy per-UUID SharedPreferences
 * files into `<storage root>/configs/<uuid>.json`.
 *
 * Also implements [IBattleConfigStorage] so that [PreferencesImpl] can delegate
 * file-level add/remove/list operations to this class.
 *
 * Detection: [PrefsCore.migrationVersion] < [CURRENT_MIGRATION_VERSION].
 * On completion the version is bumped so this never runs again.
 *
 * The migration is non-destructive: legacy SharedPreferences files are left in place.
 * [io.github.fate_grand_automata.prefs.core.BattleConfigCore.onJsonFlush] is registered
 * for every config so subsequent writes are mirrored to the JSON file automatically.
 */
@Singleton
class BattleConfigMigration @Inject constructor(
    private val prefsCore: PrefsCore,
    private val storageProvider: StorageProvider,
) : IBattleConfigStorage {

    companion object {
        /** Bump this whenever a new migration step is added. */
        const val CURRENT_MIGRATION_VERSION = 1
    }

    /**
     * Background scope for JSON flush I/O.  Using [SupervisorJob] so an individual flush
     * failure does not cancel pending flushes for other configs.
     */
    private val flushScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // ── IBattleConfigStorage ──────────────────────────────────────────────────

    /**
     * Returns the set of UUIDs found in `<root>/configs/` (file names stripped of `.json`),
     * or null if the storage root is not set yet. Excludes anything that isn't a `.json` file.
     */
    override fun listConfigIds(): Set<String>? = try {
        storageProvider.configsDir
            .listFiles()
            .filter { it.name?.endsWith(".json") == true && !it.isDirectory }
            .mapNotNull { it.name?.removeSuffix(".json") }
            .toSet()
    } catch (e: Exception) {
        // Storage root not set or inaccessible — fall back to SharedPreferences list.
        null
    }

    /**
     * Creates an empty `configs/<uuid>.json` placeholder and wires the flush listener.
     * No-op if the file already exists.
     */
    override fun createConfig(uuid: String) {
        try {
            val configsDir = storageProvider.configsDir
            val fileName = "$uuid.json"
            if (configsDir.findFile(fileName) == null) {
                configsDir.createFile("application/json", fileName)
                    ?: Timber.w("Could not create placeholder for $uuid")
            }
            wireFlushListener(uuid)
        } catch (e: Exception) {
            Timber.w(e, "createConfig failed for $uuid")
        }
    }

    /**
     * Deletes `configs/<uuid>.json` if it exists.
     */
    override fun deleteConfig(uuid: String) {
        try {
            val fileName = "$uuid.json"
            storageProvider.configsDir.findFile(fileName)?.delete()
        } catch (e: Exception) {
            Timber.w(e, "deleteConfig failed for $uuid")
        }
    }

    // ── Migration ─────────────────────────────────────────────────────────────

    /**
     * Runs the migration in the background if it has not been completed yet.
     * Also wires the flush listener for every existing config so writes go to JSON going forward.
     * Safe to call on any thread; switches to IO internally.
     */
    suspend fun runIfNeeded() = withContext(Dispatchers.IO) {
        // Always wire flush listeners regardless of migration state so writes persist.
        wireAllFlushListeners()

        if (prefsCore.migrationVersion.get() >= CURRENT_MIGRATION_VERSION) {
            return@withContext
        }

        try {
            val allConfigsMigrated = migrateConfigs()
            if (allConfigsMigrated) {
                prefsCore.migrationVersion.set(CURRENT_MIGRATION_VERSION)
                Timber.i("BattleConfig migration to v$CURRENT_MIGRATION_VERSION complete")
            } else {
                // Leave the version below CURRENT so the next launch retries the configs
                // that failed. SharedPreferences stay authoritative either way.
                Timber.w(
                    "BattleConfig migration incomplete; keeping version at " +
                        "${prefsCore.migrationVersion.get()} to retry on next launch",
                )
            }
        } catch (e: Exception) {
            // A partial migration is safe — the fallback read path still uses SharedPreferences,
            // and runIfNeeded will retry on next launch.
            Timber.e(e, "BattleConfig migration failed; will retry on next launch")
        }
    }

    /**
     * Migrates every config that still has unmigrated SharedPreferences data.
     *
     * @return true only when every config either migrated, already had its JSON file, or had
     * nothing to migrate. Any per-config failure returns false so [runIfNeeded] leaves the
     * migration version unbumped and the config is retried on the next launch.
     */
    private fun migrateConfigs(): Boolean {
        val uuids = prefsCore.battleConfigList.get()
        if (uuids.isEmpty()) return true

        val configsDir = storageProvider.configsDir
        var allSucceeded = true
        for (uuid in uuids) {
            try {
                migrateOneConfig(uuid, configsDir)
            } catch (e: Exception) {
                allSucceeded = false
                Timber.w(e, "Failed to migrate config $uuid; will retry on next launch")
            }
        }
        return allSucceeded
    }

    private fun migrateOneConfig(uuid: String, configsDir: DocumentFile) {
        val core = prefsCore.forBattleConfig(uuid)
        val exportMap = core.export()

        // Skip completely empty configs — they have no data to migrate.
        if (exportMap.isEmpty()) return

        val fileName = "$uuid.json"
        // If the file already exists (e.g. partial previous migration run), skip it.
        if (configsDir.findFile(fileName) != null) return

        val json = BattleConfigFile.encode(exportMap)
        writeConfigFile(configsDir, fileName, json)
    }

    // ── Flush-listener wiring ─────────────────────────────────────────────────

    private fun wireAllFlushListeners() {
        val uuids = prefsCore.battleConfigList.get()
        for (uuid in uuids) {
            wireFlushListener(uuid)
        }
    }

    /**
     * Attaches a JSON-flush callback to [io.github.fate_grand_automata.prefs.core.BattleConfigCore]
     * for [uuid] so that every SharedPreferences write is mirrored to `configs/<uuid>.json`.
     * Setting the callback multiple times is safe — it simply replaces the previous one.
     *
     * The callback captures [exportMap] and dispatches the SAF I/O to [flushScope] so that
     * the [android.content.SharedPreferences.OnSharedPreferenceChangeListener] delivery thread
     * (the main thread) is never blocked.
     */
    fun wireFlushListener(uuid: String) {
        val core = prefsCore.forBattleConfig(uuid)
        core.onJsonFlush = { exportMap ->
            flushScope.launch {
                try {
                    val configsDir = storageProvider.configsDir
                    val fileName = "$uuid.json"
                    val json = BattleConfigFile.encode(exportMap)
                    writeConfigFile(configsDir, fileName, json)
                } catch (e: Exception) {
                    Timber.w(e, "Failed to flush config $uuid to JSON")
                }
            }
        }
    }

    // ── File helpers ──────────────────────────────────────────────────────────

    /**
     * Writes or overwrites `<configsDir>/<fileName>` with [json].
     * Creates the file if it does not exist; recreates it if it is somehow a directory.
     */
    private fun writeConfigFile(configsDir: DocumentFile, fileName: String, json: String) {
        val existing = configsDir.findFile(fileName)
        val file = if (existing != null && !existing.isDirectory) {
            existing
        } else {
            existing?.delete()
            configsDir.createFile("application/json", fileName)
                ?: throw IllegalStateException("Could not create config file $fileName")
        }

        // "wt" = write + truncate so stale bytes from a larger previous version are removed.
        storageProvider.resolver.openOutputStream(file.uri, "wt")?.use { stream ->
            stream.write(json.toByteArray(Charsets.UTF_8))
        } ?: throw IllegalStateException("Could not open output stream for $fileName")
    }
}
