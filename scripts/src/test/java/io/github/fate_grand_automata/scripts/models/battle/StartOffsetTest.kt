package io.github.fate_grand_automata.scripts.models.battle

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Tests for [BattleState.applyStartOffset] (G2 start-at-wave/turn).
 *
 * RunState.stage and RunState.turn both start at -1.
 * nextStage() increments stage by 1 and also resets turn to -1.
 * nextTurn() increments turn by 1.
 *
 * The normal first-turn flow: checkCurrentStage() → nextStage() (stage -1→0),
 * then nextTurnWithOffset() → nextTurn() (turn -1→0).
 *
 * applyStartOffset(startWave, startTurn) pre-seeds stage so the first nextStage()
 * in onTurnStarted lands on startWave. The turn seed is stored as pendingTurnSeed
 * and consumed inside the first nextTurnWithOffset() call (after the stage advance),
 * because nextStage() resets turn to -1.
 */
class StartOffsetTest {
    @Test
    fun `no offset leaves stage and turn at minus one`() {
        val s = BattleState()
        s.applyStartOffset(0, 0)
        assertEquals(-1, s.stage)
        assertEquals(-1, s.turn)
    }

    @Test
    fun `zero offset is a no-op`() {
        val s = BattleState()
        s.applyStartOffset(0, 0)
        assertEquals(-1, s.stage)
        assertEquals(-1, s.turn)
    }

    @Test
    fun `offset wave 1 seeds stage to 0 so first nextStage lands on 1`() {
        val s = BattleState()
        s.applyStartOffset(startWave = 1, startTurn = 0)
        // After applyStartOffset: stage seeded once → stage=0
        assertEquals(0, s.stage)
        // Simulate first onTurnStarted: nextStage then nextTurnWithOffset
        s.nextStage()
        s.nextTurnWithOffset()
        assertEquals(1, s.stage)
        assertEquals(0, s.turn)
    }

    @Test
    fun `offset turn 2 seeds pending turn so nextTurnWithOffset lands on turn 2`() {
        val s = BattleState()
        s.applyStartOffset(startWave = 0, startTurn = 2)
        // No stage seed (startWave=0), pendingTurnSeed=2
        assertEquals(-1, s.stage)
        assertEquals(-1, s.turn)
        // Simulate first onTurnStarted
        s.nextStage() // stage: -1 → 0, resets turn to -1
        s.nextTurnWithOffset() // turn: -1 → 0, then +2 from pending seed → turn=2
        assertEquals(0, s.stage)
        assertEquals(2, s.turn)
    }

    @Test
    fun `offset wave 2 turn 1 seeds both stage and pending turn`() {
        val s = BattleState()
        s.applyStartOffset(startWave = 2, startTurn = 1)
        // After applyStartOffset: stage seeded twice → stage=1, turn=-1 (reset by last nextStage)
        assertEquals(1, s.stage)
        assertEquals(-1, s.turn)
        // Simulate first onTurnStarted
        s.nextStage() // stage: 1 → 2, resets turn to -1
        s.nextTurnWithOffset() // turn: -1 → 0, then +1 from pending seed → turn=1
        assertEquals(2, s.stage)
        assertEquals(1, s.turn)
    }

    @Test
    fun `applyStartOffset is idempotent - second call does nothing`() {
        val s = BattleState()
        s.applyStartOffset(1, 1)
        val stageAfterFirst = s.stage
        s.applyStartOffset(1, 1) // should be a no-op
        assertEquals(stageAfterFirst, s.stage)
    }

    @Test
    fun `pending turn seed is consumed only on first nextTurnWithOffset`() {
        val s = BattleState()
        s.applyStartOffset(startWave = 0, startTurn = 1)
        // Simulate two turns on wave 0
        s.nextStage()
        s.nextTurnWithOffset() // consumes pending seed → turn=1
        assertEquals(1, s.turn)
        s.nextTurnWithOffset() // normal increment → turn=2
        assertEquals(2, s.turn)
    }
}
