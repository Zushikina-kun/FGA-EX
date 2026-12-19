package io.github.fate_grand_automata.util

import io.github.fate_grand_automata.scripts.entrypoints.AutoBattle
import io.github.fate_grand_automata.scripts.enums.MaterialEnum
import io.github.fate_grand_automata.scripts.models.TurnRecord
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import timber.log.Timber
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
    val skillsUsed: List<String> = emptyList(),
    val npsFired: List<String> = emptyList(),
    val cardsChosen: List<String> = emptyList(),
    val cardAffinities: List<String> = emptyList(),
    val completedCleanly: Boolean = true,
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
class BattleHistoryManager @Inject constructor(private val storageProvider: StorageProvider) {
    companion object {
        private const val HISTORY_DIR = "history"
        private const val HISTORY_FILE = "battle_history.jsonl"
        private const val MAX_DISPLAY_ENTRIES = 50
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
                        skillsUsed = r.skillsUsed,
                        npsFired = r.npsFired,
                        cardsChosen = r.cardsChosen,
                        cardAffinities = r.cardAffinities,
                        completedCleanly = r.completedCleanly,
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
    }

    private fun appendEntry(entry: BattleHistoryEntry) {
        val line = json.encodeToString(entry) + "\n"
        val historyDir = storageProvider.getOrCreateHistoryDir()
        val file = historyDir.findFile(HISTORY_FILE)
            ?: historyDir.createFile("application/json", HISTORY_FILE)
            ?: run {
                Timber.w("Could not create battle history file")
                return
            }

        // DocumentFile append: open in append mode ("wa")
        storageProvider.resolver.openOutputStream(file.uri, "wa")?.use { out ->
            out.write(line.toByteArray(Charsets.UTF_8))
        }
    }

    fun readLast(n: Int = MAX_DISPLAY_ENTRIES): List<BattleHistoryEntry> {
        return try {
            val historyDir = storageProvider.findHistoryDir() ?: return emptyList()
            val file = historyDir.findFile(HISTORY_FILE) ?: return emptyList()

            val lines = storageProvider.resolver.openInputStream(file.uri)?.use { stream ->
                stream.bufferedReader(Charsets.UTF_8).readLines()
            } ?: return emptyList()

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
}
