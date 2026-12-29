package io.github.fate_grand_automata.util

import android.content.Context
import androidx.documentfile.provider.DocumentFile
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.fate_grand_automata.scripts.entrypoints.AutoBattle
import io.github.fate_grand_automata.scripts.enums.MaterialEnum
import io.github.fate_grand_automata.scripts.models.TurnRecord
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import timber.log.Timber
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration

@Serializable
data class TurnRecordEntry(
    val wave: Int,
    val turn: Int,
    val npsFired: List<String> = emptyList(),
    val cardsChosen: List<String> = emptyList(),
    val cardAffinities: List<String> = emptyList(),
    val skillsUsed: List<String> = emptyList(),
)

@Serializable
data class BattleHistoryEntry(
    val configName: String,
    val configId: String = "",
    val timestamp: String,
    val durationSeconds: Long,
    val exitReason: String,
    val wavesCleared: Int,
    val runsCompleted: Int,
    val drops: Map<String, Int> = emptyMap(),
    val turnRecords: List<TurnRecordEntry> = emptyList(),
)

@Singleton
class BattleHistoryManager @Inject constructor(
    private val storageProvider: StorageProvider,
    @ApplicationContext private val context: Context,
) {
    companion object {
        private const val HISTORY_DIR = "history"
        private const val HISTORY_FILE = "battle_history.jsonl"
        private const val MAX_DISPLAY_ENTRIES = 50

        /** History is capped so months of unattended farming cannot grow the JSONL unbounded. */
        private const val MAX_HISTORY_ENTRIES = 1000
        private val dateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())

        private val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }
    }

    fun record(
        configName: String,
        configId: String,
        duration: Duration,
        reason: AutoBattle.ExitReason,
        wavesCleared: Int,
        runsCompleted: Int,
        materials: Map<MaterialEnum, Int>,
        turnRecords: List<TurnRecord> = emptyList(),
    ) {
        try {
            val entry = BattleHistoryEntry(
                configName = configName,
                configId = configId,
                timestamp = dateFormat.format(Date()),
                durationSeconds = duration.inWholeSeconds,
                exitReason = exitReasonName(reason),
                wavesCleared = wavesCleared,
                runsCompleted = runsCompleted,
                drops = materials.entries.associate { (k, v) -> k.name to v },
                turnRecords = turnRecords.map { r ->
                    TurnRecordEntry(
                        wave = r.wave,
                        turn = r.turn,
                        npsFired = r.npsFired,
                        cardsChosen = r.cardsChosen,
                        cardAffinities = r.cardAffinities,
                        skillsUsed = r.skillsUsed,
                    )
                },
            )
            appendEntry(entry)
        } catch (e: Exception) {
            Timber.w(e, "Failed to record battle history")
        }
    }

    private fun exitReasonName(reason: AutoBattle.ExitReason): String = when (reason) {
        AutoBattle.ExitReason.Abort -> "Abort"
        is AutoBattle.ExitReason.Unexpected -> "Unexpected"
        AutoBattle.ExitReason.CEGet -> "CEGet"
        is AutoBattle.ExitReason.LimitCEs -> "LimitCEs(${reason.count})"
        AutoBattle.ExitReason.FirstClearRewards -> "FirstClearRewards"
        is AutoBattle.ExitReason.LimitMaterials -> "LimitMaterials(${reason.count})"
        AutoBattle.ExitReason.WithdrawDisabled -> "WithdrawDisabled"
        AutoBattle.ExitReason.APRanOut -> "APRanOut"
        AutoBattle.ExitReason.InventoryFull -> "InventoryFull"
        is AutoBattle.ExitReason.LimitRuns -> "LimitRuns(${reason.count})"
        AutoBattle.ExitReason.SupportSelectionManual -> "SupportSelectionManual"
        AutoBattle.ExitReason.SupportSelectionPreferredNotSet -> "SupportSelectionPreferredNotSet"
        is AutoBattle.ExitReason.SkillCommandParseError -> "SkillCommandParseError"
        is AutoBattle.ExitReason.CardPriorityParseError -> "CardPriorityParseError"
        AutoBattle.ExitReason.Paused -> "Paused"
        AutoBattle.ExitReason.StopAfterThisRun -> "StopAfterThisRun"
        AutoBattle.ExitReason.OutOfCommandSpells -> "OutOfCommandSpells"
        AutoBattle.ExitReason.StopOnBondLevelUp -> "StopOnBondLevelUp"
        AutoBattle.ExitReason.RaidEndedByCommunity -> "RaidEndedByCommunity"
    }

    private fun appendEntry(entry: BattleHistoryEntry) {
        val line = json.encodeToString(entry) + "\n"

        // Prefer the user-selected folder; fall back to internal app storage so history
        // always works even when no folder has been picked in Settings → Storage.
        try {
            val historyDir = storageProvider.getOrCreateHistoryDir()
            val file = historyDir.findFile(HISTORY_FILE)
                ?: historyDir.createFile("application/json", HISTORY_FILE)
                ?: run {
                    Timber.w("Could not create battle history file in storage folder — using internal storage")
                    appendToInternalFile(line)
                    return
                }
            storageProvider.resolver.openOutputStream(file.uri, "wa")?.use { out ->
                out.write(line.toByteArray(Charsets.UTF_8))
            }

            trimUserFolderHistory(file)
        } catch (e: Exception) {
            // Storage folder not set or unavailable — write to internal app storage instead
            Timber.w(e, "Storage folder unavailable for battle history — writing to internal storage")
            appendToInternalFile(line)
        }
    }

    /** Keeps only the most recent [MAX_HISTORY_ENTRIES] lines of the user-folder history file.
     *
     * Trim failures must never propagate into the run-exit path, so everything is caught here.
     */
    private fun trimUserFolderHistory(file: DocumentFile) {
        try {
            val lines = storageProvider.resolver.openInputStream(file.uri)?.use { stream ->
                stream.bufferedReader(Charsets.UTF_8).readLines()
            } ?: return

            if (lines.size > MAX_HISTORY_ENTRIES) {
                val kept = lines.takeLast(MAX_HISTORY_ENTRIES)
                storageProvider.resolver.openOutputStream(file.uri, "w")?.use { out ->
                    out.write(
                        kept.joinToString("\n").plus("\n").toByteArray(Charsets.UTF_8),
                    )
                }
            }
        } catch (e: Exception) {
            Timber.w(e, "Failed to trim battle history in user folder")
        }
    }

    /** Same cap for the internal-storage fallback history file. */
    private fun trimInternalHistoryFile() {
        try {
            val file = File(File(context.filesDir, HISTORY_DIR), HISTORY_FILE)
            if (!file.exists()) return

            val lines = file.readLines(Charsets.UTF_8)
            if (lines.size > MAX_HISTORY_ENTRIES) {
                file.writeText(
                    lines.takeLast(MAX_HISTORY_ENTRIES).joinToString("\n").plus("\n"),
                    Charsets.UTF_8,
                )
            }
        } catch (e: Exception) {
            Timber.w(e, "Failed to trim battle history in internal storage")
        }
    }

    private fun appendToInternalFile(line: String) {
        try {
            val dir = File(context.filesDir, HISTORY_DIR).also { it.mkdirs() }
            File(dir, HISTORY_FILE).appendText(line, Charsets.UTF_8)

            trimInternalHistoryFile()
        } catch (e: Exception) {
            Timber.w(e, "Failed to write battle history to internal storage")
        }
    }

    fun readLast(n: Int = MAX_DISPLAY_ENTRIES): List<BattleHistoryEntry> {
        return try {
            // Try user-selected storage folder first, fall back to internal storage
            val lines: List<String> = run {
                val historyDir = storageProvider.findHistoryDir()
                val file = historyDir?.findFile(HISTORY_FILE)
                if (file != null) {
                    storageProvider.resolver.openInputStream(file.uri)?.use { stream ->
                        stream.bufferedReader(Charsets.UTF_8).readLines()
                    } ?: emptyList()
                } else {
                    // Try internal storage fallback
                    val internalFile = File(File(context.filesDir, HISTORY_DIR), HISTORY_FILE)
                    if (internalFile.exists()) internalFile.readLines(Charsets.UTF_8) else emptyList()
                }
            }
            if (lines.isEmpty()) return emptyList()

            lines.asReversed()
                .take(n)
                .mapNotNull { line ->
                    try {
                        json.decodeFromString<BattleHistoryEntry>(line)
                    } catch (_: SerializationException) {
                        null
                    } catch (_: IllegalArgumentException) {
                        null
                    }
                }
        } catch (e: Exception) {
            Timber.w(e, "Failed to read battle history")
            emptyList()
        }
    }

    /** Reads the last [n] entries for a given [configId]. */
    fun readLastForConfig(configId: String, n: Int = 20): List<BattleHistoryEntry> {
        return try {
            val historyDir = storageProvider.findHistoryDir() ?: return emptyList()
            val file = historyDir.findFile(HISTORY_FILE) ?: return emptyList()

            val lines = storageProvider.resolver.openInputStream(file.uri)?.use { stream ->
                stream.bufferedReader(Charsets.UTF_8).readLines()
            } ?: return emptyList()

            lines.asReversed()
                .mapNotNull { line ->
                    try {
                        json.decodeFromString<BattleHistoryEntry>(line)
                    } catch (_: SerializationException) {
                        null
                    } catch (_: IllegalArgumentException) {
                        null
                    }
                }
                .filter { it.configId == configId }
                .take(n)
        } catch (e: Exception) {
            Timber.w(e, "Failed to read battle history for config $configId")
            emptyList()
        }
    }

    /** Count of recorded runs for a given [configId]. */
    fun countForConfig(configId: String): Int {
        return try {
            val historyDir = storageProvider.findHistoryDir() ?: return 0
            val file = historyDir.findFile(HISTORY_FILE) ?: return 0

            val lines = storageProvider.resolver.openInputStream(file.uri)?.use { stream ->
                stream.bufferedReader(Charsets.UTF_8).readLines()
            } ?: return 0

            lines.count { line ->
                try {
                    json.decodeFromString<BattleHistoryEntry>(line).configId == configId
                } catch (_: Exception) {
                    false
                }
            }
        } catch (e: Exception) {
            Timber.w(e, "Failed to count history for config $configId")
            0
        }
    }

    /** Total number of recorded entries across all configs.
     *
     * Counts entries from both the user-selected folder and the internal-storage fallback.
     * Both can contain entries when a user folder is set after some runs were already written
     * to internal storage, so the two counts are summed to avoid underreporting.
     */
    fun countEntries(): Int {
        var total = 0
        try {
            val historyDir = storageProvider.findHistoryDir()
            val file = historyDir?.findFile(HISTORY_FILE)
            if (file != null) {
                total += storageProvider.resolver.openInputStream(file.uri)?.use { stream ->
                    stream.bufferedReader(Charsets.UTF_8).readLines().count { it.isNotBlank() }
                } ?: 0
            }
        } catch (e: Exception) {
            Timber.w(e, "Failed to count history entries from user folder")
        }
        try {
            val internalFile = File(File(context.filesDir, HISTORY_DIR), HISTORY_FILE)
            if (internalFile.exists()) {
                total += internalFile.readLines(Charsets.UTF_8).count { it.isNotBlank() }
            }
        } catch (e: Exception) {
            Timber.w(e, "Failed to count history entries from internal storage")
        }
        return total
    }

    /** Deletes the JSONL history file from both internal storage and the user folder. */
    fun clearHistory() {
        try {
            val historyDir = storageProvider.findHistoryDir()
            historyDir?.findFile(HISTORY_FILE)?.delete()
        } catch (e: Exception) {
            Timber.w(e, "Failed to delete history from user folder")
        }
        try {
            val internalFile = File(File(context.filesDir, HISTORY_DIR), HISTORY_FILE)
            if (internalFile.exists()) {
                internalFile.delete()
            }
        } catch (e: Exception) {
            Timber.w(e, "Failed to delete history from internal storage")
        }
    }
}
