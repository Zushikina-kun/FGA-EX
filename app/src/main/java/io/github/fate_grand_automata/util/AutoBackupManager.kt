package io.github.fate_grand_automata.util

import android.content.Context
import androidx.core.net.toUri
import androidx.documentfile.provider.DocumentFile
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.fate_grand_automata.prefs.BattleConfigFile
import io.github.fate_grand_automata.scripts.prefs.IPreferences
import timber.log.Timber
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Manages automatic scheduled backup and restore of all battle configs.
 *
 * Backup destination is fully flexible via Android's Storage Access Framework (SAF):
 * - If the user picks a folder from the system file picker, it can be local device storage,
 *   an SD card, Google Drive, OneDrive, Dropbox, or any other SAF-accessible location.
 * - A separate backup folder URI (independent of the main FGA storage folder) can be set
 *   so configs live in one place and backups go somewhere else entirely.
 * - Falls back to internal app storage (context.filesDir/backups/) when no folder is set.
 *
 * No cloud SDK integration is needed — Android's SAF handles all cloud drives transparently.
 */
@Singleton
class AutoBackupManager @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val prefs: IPreferences,
) {
    companion object {
        private const val BACKUP_FOLDER = "fga-backups"
        private const val MAX_BACKUPS = 4
        private val dateFormat = SimpleDateFormat("yyyy-MM-dd_HH-mm", Locale.getDefault())
    }

    /** True when auto backup is enabled and the interval has elapsed since the last run. */
    fun shouldRunBackup(): Boolean {
        if (!prefs.autoBackupEnabled) return false
        val intervalMs = prefs.autoBackupIntervalDays.toLong() * 24 * 60 * 60 * 1000L
        return (System.currentTimeMillis() - prefs.autoBackupLastRun) >= intervalMs
    }

    /**
     * Zips all battle configs and writes the archive to the backup folder.
     * Never throws — all failures are logged via Timber.
     */
    fun runBackup(configIds: List<String>) {
        try {
            val timestamp = dateFormat.format(Date())
            val zipName = "fga-configs-backup-$timestamp.zip"
            val zipBytes = buildZip(configIds) ?: return

            val saved = writeToSaf(zipName, zipBytes) || writeToInternal(zipName, zipBytes)
            if (saved) {
                prefs.autoBackupLastRun = System.currentTimeMillis()
                Timber.i("Auto backup saved: $zipName (${configIds.size} configs)")
            }
        } catch (e: Exception) {
            Timber.w(e, "Auto backup failed")
        }
    }

    private fun buildZip(configIds: List<String>): ByteArray? = try {
        val baos = java.io.ByteArrayOutputStream()
        ZipOutputStream(baos).use { zip ->
            for (id in configIds) {
                try {
                    val config = prefs.forBattleConfig(id)
                    val json = BattleConfigFile.encode(config.export())
                    val entry = ZipEntry("$id.fga")
                    zip.putNextEntry(entry)
                    zip.write(json.toByteArray(Charsets.UTF_8))
                    zip.closeEntry()
                } catch (e: Exception) {
                    Timber.w(e, "Skipping config $id in backup")
                }
            }
        }
        baos.toByteArray()
    } catch (e: Exception) {
        Timber.w(e, "Failed to build backup zip")
        null
    }

    /** Write to the user-configured backup folder (SAF) if set. Returns true on success. */
    private fun writeToSaf(name: String, data: ByteArray): Boolean {
        val folderUri = prefs.autoBackupFolderUri.takeIf { it.isNotEmpty() }?.toUri()
            ?: prefs.autoBackupFolderUri.takeIf { it.isNotEmpty() }?.toUri()
            ?: return false

        return try {
            val dir = DocumentFile.fromTreeUri(context, folderUri) ?: return false
            val backupDir = dir.findFile(BACKUP_FOLDER)?.takeIf { it.isDirectory }
                ?: dir.createDirectory(BACKUP_FOLDER)
                ?: return false

            val file = backupDir.createFile("application/zip", name) ?: return false
            context.contentResolver.openOutputStream(file.uri)?.use { out ->
                out.write(data)
            }
            pruneOldBackupsSaf(backupDir)
            true
        } catch (e: Exception) {
            Timber.w(e, "SAF backup write failed")
            false
        }
    }

    /** Internal storage fallback. Returns true on success. */
    private fun writeToInternal(name: String, data: ByteArray): Boolean = try {
        val dir = File(context.filesDir, BACKUP_FOLDER).also { it.mkdirs() }
        File(dir, name).writeBytes(data)
        pruneOldBackupsInternal(dir)
        true
    } catch (e: Exception) {
        Timber.w(e, "Internal backup write failed")
        false
    }

    private fun pruneOldBackupsSaf(dir: DocumentFile) {
        try {
            val zips = dir.listFiles()
                .filter { it.name?.endsWith(".zip") == true }
                .sortedByDescending { it.lastModified() }
            zips.drop(MAX_BACKUPS).forEach { it.delete() }
        } catch (e: Exception) {
            Timber.w(e, "Failed to prune old SAF backups")
        }
    }

    private fun pruneOldBackupsInternal(dir: File) {
        try {
            dir.listFiles { f -> f.name.endsWith(".zip") }
                ?.sortedByDescending { it.lastModified() }
                ?.drop(MAX_BACKUPS)
                ?.forEach { it.delete() }
        } catch (e: Exception) {
            Timber.w(e, "Failed to prune old internal backups")
        }
    }

    // ── Restore ──────────────────────────────────────────────────────────────────────────────

    /**
     * Lists available backup zip files from the backup folder.
     * Returns pairs of (display name, URI/path string) sorted newest first.
     */
    fun listBackups(): List<Pair<String, String>> {
        val results = mutableListOf<Pair<String, String>>()

        // SAF folder
        try {
            val folderUri = prefs.autoBackupFolderUri.takeIf { it.isNotEmpty() }?.toUri()
            if (folderUri != null) {
                val dir = DocumentFile.fromTreeUri(context, folderUri)
                val backupDir = dir?.findFile(BACKUP_FOLDER)?.takeIf { it.isDirectory }
                backupDir?.listFiles()
                    ?.filter { it.name?.endsWith(".zip") == true }
                    ?.sortedByDescending { it.lastModified() }
                    ?.forEach { f -> f.name?.let { results += it to f.uri.toString() } }
            }
        } catch (e: Exception) {
            Timber.w(e, "Failed to list SAF backups")
        }

        // Internal fallback
        try {
            val dir = File(context.filesDir, BACKUP_FOLDER)
            if (dir.exists()) {
                dir.listFiles { f -> f.name.endsWith(".zip") }
                    ?.sortedByDescending { it.lastModified() }
                    ?.forEach { f -> results += f.name to f.absolutePath }
            }
        } catch (e: Exception) {
            Timber.w(e, "Failed to list internal backups")
        }

        return results
    }

    /**
     * Restores configs from a backup zip identified by [uriOrPath].
     * Returns the number of successfully restored configs.
     * Never throws — all failures are logged.
     */
    fun restoreBackup(uriOrPath: String, onRestore: (id: String, json: String) -> Unit): Int {
        var count = 0
        try {
            val bytes = readBackupBytes(uriOrPath) ?: return 0
            java.util.zip.ZipInputStream(bytes.inputStream()).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory && entry.name.endsWith(".fga")) {
                        try {
                            val json = zis.readBytes().toString(Charsets.UTF_8)
                            val id = entry.name.removeSuffix(".fga")
                            onRestore(id, json)
                            count++
                        } catch (e: Exception) {
                            Timber.w(e, "Failed to restore entry ${entry.name}")
                        }
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
        } catch (e: Exception) {
            Timber.w(e, "Restore backup failed for $uriOrPath")
        }
        return count
    }

    private fun readBackupBytes(uriOrPath: String): ByteArray? = try {
        if (uriOrPath.startsWith("/")) {
            File(uriOrPath).readBytes()
        } else {
            context.contentResolver.openInputStream(uriOrPath.toUri())?.use { it.readBytes() }
        }
    } catch (e: Exception) {
        Timber.w(e, "Failed to read backup $uriOrPath")
        null
    }
}
