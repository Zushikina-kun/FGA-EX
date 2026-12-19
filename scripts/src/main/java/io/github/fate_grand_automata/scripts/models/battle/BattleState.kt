package io.github.fate_grand_automata.scripts.models.battle

import io.github.lib_automata.dagger.ScriptScope
import javax.inject.Inject
import kotlin.time.Duration
import kotlin.time.TimeSource

@ScriptScope
class BattleState @Inject constructor() : AutoCloseable {
    private var timestamp = TimeSource.Monotonic.markNow()
    fun markStartTime() {
        timestamp = TimeSource.Monotonic.markNow()
    }

    val totalBattleTime get() = timestamp.elapsedNow()

    var maxTimePerRun = Duration.ZERO
        private set
    var minTimePerRun = Duration.INFINITE
        private set
    var averageTimePerRun = Duration.ZERO
        private set

    private var totalTurns = 0
    var maxTurnsPerRun = 0
        private set
    var minTurnsPerRun = Int.MAX_VALUE
        private set
    var averageTurnsPerRun: Double = 0.0
        private set

    var runs = 0
        private set(value) {
            field = value

            val runTime = runState.runTime

            maxTimePerRun = maxOf(runTime, maxTimePerRun)
            minTimePerRun = minOf(runTime, minTimePerRun)
            averageTimePerRun = totalBattleTime / runs

            totalTurns += runState.totalTurns
            maxTurnsPerRun = maxOf(maxTurnsPerRun, runState.totalTurns)
            minTurnsPerRun = minOf(minTurnsPerRun, runState.totalTurns)
            averageTurnsPerRun = totalTurns / runs.toDouble()

            runState.close()
            runState = RunState()
        }

    private var runState = RunState()

    var chosenTarget
        get() = runState.stageState.chosenTarget
        set(value) {
            runState.stageState.chosenTarget = value
        }

    var stageCountSnapshot
        get() = runState.stageState.stageCountSnapshot
        set(value) {
            runState.stageState.stageCountSnapshot = value
        }

    var shuffled
        get() = runState.shuffled
        set(value) {
            runState.shuffled = value
        }

    val stage get() = runState.stage
    val turn get() = runState.turn

    fun nextTurn() = runState.nextTurn()
    fun nextStage() = runState.nextStage()

    fun nextRun() = ++runs

    private var startOffsetApplied = false
    private var pendingTurnSeed = 0

    /**
     * Seeds the stage/turn counters so the script behaves as if [startWave] waves and
     * [startTurn] turns have already elapsed. Only takes effect once per [BattleState]
     * lifetime (i.e. for the first run), so subsequent runs of a multi-run session always
     * start at wave 1 / turn 1.
     *
     * Both values are 0-based (0 = no skip). Calling with (0, 0) is a no-op.
     *
     * Implementation note: RunState resets `turn` to -1 each time stage advances, so we
     * cannot seed turns before stage changes. Instead we store [pendingTurnSeed] and apply
     * it on the first [nextTurn] call, which happens right after [nextStage] in
     * [onTurnStarted].
     */
    fun applyStartOffset(startWave: Int, startTurn: Int) {
        if (startOffsetApplied) return
        startOffsetApplied = true

        // Each nextStage() increments stage by 1; the first checkCurrentStage() will add one
        // more, so we pre-seed (startWave) extra increments so that first call lands on
        // stage index startWave.
        repeat(startWave) { runState.nextStage() }

        // Because nextStage() resets turn to -1, we cannot call nextTurn() now.
        // Store the seed and apply it in nextTurnWithOffset() below.
        pendingTurnSeed = startTurn
    }

    /**
     * Called by [Battle.onTurnStarted] instead of the raw [nextTurn].
     * On the very first call it also advances by [pendingTurnSeed] extra turns so that
     * the script appears to start at the configured turn within the configured wave.
     */
    fun nextTurnWithOffset(): Int {
        val current = runState.nextTurn()
        if (pendingTurnSeed > 0) {
            repeat(pendingTurnSeed) { runState.nextTurn() }
            pendingTurnSeed = 0
        }
        return current
    }

    override fun close() = runState.close()
}
