package io.github.fate_grand_automata.util

import io.github.fate_grand_automata.scripts.ISessionContext
import io.github.lib_automata.dagger.ScriptScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import timber.log.Timber
import java.io.Closeable
import javax.inject.Inject

/**
 * Computes a session performance summary from recent battle history on a background coroutine
 * at construction time. Returns null until the coroutine finishes (non-blocking on the
 * script thread) or when fewer than 5 completed runs are available.
 *
 * Implements [Closeable] so callers can cancel the background coroutine when the
 * [ScriptScope] component is torn down, preventing an orphaned IO thread.
 */
@ScriptScope
class SessionContextImpl @Inject constructor(private val historyManager: BattleHistoryManager) :
    ISessionContext,
    Closeable {

    @Volatile
    private var cachedSummary: String? = null

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    init {
        scope.launch {
            try {
                cachedSummary = computeSummary()
            } catch (e: Exception) {
                Timber.w(e, "SessionContextImpl: failed to compute session summary")
            }
        }
    }

    override val sessionSummary: String? get() = cachedSummary

    override fun close() {
        scope.cancel()
    }

    private fun computeSummary(): String? {
        val entries = historyManager.readLast(10)
        if (entries.size < 5) return null

        // Average turns per run: total turn records / number of entries.
        val avgTurns = if (entries.isNotEmpty()) {
            entries.sumOf { it.turnRecords.size }.toDouble() / entries.size
        } else {
            return null
        }

        // Average NPs fired per run.
        val avgNps = entries.sumOf { entry ->
            entry.turnRecords.sumOf { it.npsFired.size }
        }.toDouble() / entries.size

        // Find the wave that most often has the most turns (longest wave).
        val waveWithMostTurnsPerRun = entries.mapNotNull { entry ->
            if (entry.turnRecords.isEmpty()) return@mapNotNull null
            // Count turns per wave for this entry.
            val turnsPerWave = entry.turnRecords
                .groupBy { it.wave }
                .mapValues { (_, records) -> records.size }
            // The wave with the most turns in this run.
            turnsPerWave.maxByOrNull { it.value }?.key
        }
        val longestWave = if (waveWithMostTurnsPerRun.isNotEmpty()) {
            waveWithMostTurnsPerRun
                .groupBy { it }
                .maxByOrNull { it.value.size }
                ?.key
        } else {
            null
        }

        val avgTurnsStr = String.format("%.1f", avgTurns)
        val avgNpsStr = String.format("%.1f", avgNps)
        val waveHint = if (longestWave != null) {
            " Longest wave is typically wave $longestWave. Optimise for fewer turns."
        } else {
            ""
        }

        return "Session performance (last ${entries.size} runs): " +
            "avg $avgTurnsStr turns/wave, avg $avgNpsStr NPs/run.$waveHint"
    }
}
