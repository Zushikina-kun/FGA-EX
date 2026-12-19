package io.github.fate_grand_automata.learning

import io.github.fate_grand_automata.util.BattleHistoryManager
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Analyses the last 20 runs for a given config and returns a compact summary
 * (< 200 tokens) that AI prompts can prepend as learning context.
 */
@Singleton
class ConfigLearningService @Inject constructor(private val battleHistoryManager: BattleHistoryManager) {
    /**
     * Returns a compact learning summary for [configId], or null when fewer than 2
     * runs have been recorded (not enough data to be meaningful).
     *
     * Note: this reads the history file synchronously. Call on a background thread
     * (e.g. via Dispatchers.IO). Within a @ScriptScope component the context is captured
     * once at construction time and stays fixed for that run; it refreshes between runs
     * because @ScriptScope is recreated per run. Within a single multi-run session the
     * first run always uses context from before that session started.
     */
    fun getSummary(configId: String): String? {
        if (configId.isBlank()) return null

        return try {
            val entries = battleHistoryManager.readLastForConfig(configId, n = 20)
            if (entries.size < 2) return null

            val total = entries.size
            val cleanRuns = entries.count { e -> isCleanExit(e.exitReason) }
            val successRate = if (total > 0) cleanRuns.toFloat() / total else 0f

            val avgDuration = if (total > 0) entries.map { it.durationSeconds }.average().toFloat() else 0f

            // Per-wave NP-fired rate: fraction of runs where any NP fired on the first turn of that wave.
            val perWaveNpFiredRate: Map<Int, Float> = computePerWaveNpRate(entries)

            // Common skills per wave: skills that fired in ≥50% of first turns for each wave.
            val commonSkillsPerWave: Map<Int, List<Pair<String, Float>>> = computeCommonSkillsPerWave(entries)

            // Anomaly rate: fraction of runs where AI fallback was needed (ManualRecoveryNeeded exit or
            // an Unexpected exit — a simple heuristic since we don't yet record fallback events directly).
            val anomalyCount = entries.count { isAnomalyExit(it.exitReason) }
            val anomalyRate = if (total > 0) anomalyCount.toFloat() / total else 0f

            val configLabel = entries.firstOrNull()?.configName?.takeIf { it.isNotBlank() } ?: configId.take(8)

            buildSummary(
                configLabel,
                cleanRuns,
                total,
                successRate,
                avgDuration,
                perWaveNpFiredRate,
                anomalyRate,
                commonSkillsPerWave,
            )
        } catch (e: Exception) {
            Timber.w(e, "ConfigLearningService: failed to build summary for $configId")
            null
        }
    }

    /** Count of recorded runs (used for the UI badge). */
    fun getRunCount(configId: String): Int {
        if (configId.isBlank()) return 0
        return try {
            battleHistoryManager.countForConfig(configId)
        } catch (e: Exception) {
            Timber.w(e, "ConfigLearningService: failed to count runs for $configId")
            0
        }
    }

    private fun isCleanExit(exitReason: String): Boolean = exitReason.startsWith("LimitRuns") ||
        exitReason == "StopAfterThisRun" ||
        exitReason == "Paused"

    private fun isAnomalyExit(exitReason: String): Boolean = exitReason.startsWith("Unexpected") ||
        exitReason == "WithdrawDisabled" ||
        exitReason == "OutOfCommandSpells"

    private fun computePerWaveNpRate(
        entries: List<io.github.fate_grand_automata.util.BattleHistoryEntry>,
    ): Map<Int, Float> {
        // Collect per-wave: for each run, was any NP fired on the first turn of that wave?
        val waveNpFired = mutableMapOf<Int, MutableList<Boolean>>()
        for (entry in entries) {
            // Group turn records by wave; look at the first turn per wave.
            val firstTurnPerWave = entry.turnRecords
                .groupBy { it.wave }
                .mapValues { (_, turns) -> turns.minByOrNull { it.turn } }
            for ((wave, record) in firstTurnPerWave) {
                val fired = record?.npsFired?.isNotEmpty() ?: false
                waveNpFired.getOrPut(wave) { mutableListOf() }.add(fired)
            }
        }
        return waveNpFired.mapValues { (_, flags) ->
            if (flags.isEmpty()) 0f else flags.count { it }.toFloat() / flags.size
        }
    }

    /**
     * Per-wave: skill tokens that appeared in ≥50% of runs (measured on the first turn of that wave).
     * Returns a map of wave → list of (token, rate) pairs, sorted by rate descending, then token.
     *
     * The denominator for each wave is the number of runs that contributed a first-turn record for
     * that wave, not the total run count. Runs that never reached wave N (e.g. failed before
     * clearing wave N-1) are excluded from wave N's denominator, so a skill used consistently in
     * every wave-3 attempt registers at or near 100% even when fewer than half of all runs
     * completed wave 2.
     */
    private fun computeCommonSkillsPerWave(
        entries: List<io.github.fate_grand_automata.util.BattleHistoryEntry>,
    ): Map<Int, List<Pair<String, Float>>> {
        if (entries.isEmpty()) return emptyMap()

        // For each wave, collect the set of skill tokens used on the first turn, per run.
        val waveSkillCounts = mutableMapOf<Int, MutableMap<String, Int>>()
        // Track how many runs contributed a first-turn record for each wave.
        val waveRunCounts = mutableMapOf<Int, Int>()
        for (entry in entries) {
            val firstTurnPerWave = entry.turnRecords
                .groupBy { it.wave }
                .mapValues { (_, turns) -> turns.minByOrNull { it.turn } }
            for ((wave, record) in firstTurnPerWave) {
                // This run contributed a record for this wave.
                waveRunCounts[wave] = (waveRunCounts[wave] ?: 0) + 1
                val skills = record?.skillsUsed ?: continue
                val counts = waveSkillCounts.getOrPut(wave) { mutableMapOf() }
                // Count each distinct token once per run (a skill used twice still counts once for frequency).
                for (token in skills.toSet()) {
                    counts[token] = (counts[token] ?: 0) + 1
                }
            }
        }

        return waveSkillCounts.mapValues { (wave, counts) ->
            val waveTotal = waveRunCounts[wave] ?: 1
            counts.entries
                .map { (token, count) -> token to count.toFloat() / waveTotal }
                .filter { (_, rate) -> rate >= 0.5f }
                .sortedWith(compareByDescending<Pair<String, Float>> { it.second }.thenBy { it.first })
        }.filterValues { it.isNotEmpty() }
    }

    private fun buildSummary(
        configLabel: String,
        cleanRuns: Int,
        total: Int,
        successRate: Float,
        avgDuration: Float,
        perWaveNpFiredRate: Map<Int, Float>,
        anomalyRate: Float,
        commonSkillsPerWave: Map<Int, List<Pair<String, Float>>>,
    ): String {
        val pct = (successRate * 100).toInt()
        val avgSec = avgDuration.toInt()
        val anomalyPct = (anomalyRate * 100).toInt()

        val npParts = perWaveNpFiredRate.entries
            .sortedBy { it.key }
            .joinToString(" ") { (wave, rate) ->
                "wave${wave + 1}=${(rate * 100).toInt()}%"
            }
        val npSection = if (npParts.isNotBlank()) " NP $npParts," else ""

        val skillParts = commonSkillsPerWave.entries
            .sortedBy { it.key }
            .joinToString(" ") { (wave, pairs) ->
                val tokens = pairs.joinToString("+") { (token, rate) -> "$token@${(rate * 100).toInt()}%" }
                "wave${wave + 1}:$tokens"
            }
        val skillSection = if (skillParts.isNotBlank()) " skills $skillParts," else ""

        return "Config $configLabel: $cleanRuns/$total runs clean ($pct%)," +
            " avg ${avgSec}s,$npSection$skillSection anomaly $anomalyPct%"
    }
}
