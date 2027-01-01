package io.github.fate_grand_automata.scripts.modules

import io.github.fate_grand_automata.scripts.AiTurnPlannerHolder
import io.github.fate_grand_automata.scripts.IFgoAutomataApi
import io.github.fate_grand_automata.scripts.IImageLoader
import io.github.fate_grand_automata.scripts.IScriptMessages
import io.github.fate_grand_automata.scripts.ScriptLog
import io.github.fate_grand_automata.scripts.ScriptNotify
import io.github.fate_grand_automata.scripts.locations.Locations
import io.github.fate_grand_automata.scripts.models.NPUsage
import io.github.fate_grand_automata.scripts.models.ServantTarget
import io.github.fate_grand_automata.scripts.models.battle.BattleState
import io.github.fate_grand_automata.scripts.prefs.IBattleConfig
import io.github.fate_grand_automata.scripts.prefs.IPreferences
import io.mockk.Runs
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.verify
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertSame
import kotlin.time.Duration

/**
 * Tests the battle paths gated by the EX features toggle:
 *
 * - EX OFF: preset command string runs (autoSkill.execute), manual recovery on exception.
 * - EX ON (legacy): AI planner runs, preset is never consulted; planner null = skill-less.
 * - EX ON + AI ASSIST: preset runs first, planner only gap-fills; planner null still runs preset.
 */
class BattleFallbackTest {
    private val prefs = mockk<IPreferences>(relaxed = true)
    private val messages = mockk<IScriptMessages>(relaxed = true)
    private val api = mockk<IFgoAutomataApi>(relaxed = true)
    private val servantTracker = mockk<ServantTracker>(relaxed = true)
    private val state = BattleState()
    private val battleConfig = mockk<IBattleConfig>(relaxed = true)
    private val autoSkill = mockk<AutoSkill>()
    private val caster = mockk<Caster>(relaxed = true)
    private val card = mockk<Card>()
    private val skillSpam = mockk<SkillSpam>()
    private val shuffleChecker = mockk<ShuffleChecker>(relaxed = true)
    private val stageTracker = mockk<StageTracker>(relaxed = true)
    private val autoChooseTarget = mockk<AutoChooseTarget>(relaxed = true)
    private val skillCooldownTracker = SkillCooldownTracker()
    private val noAiTurnPlanner = AiTurnPlannerHolder(null)

    private fun buildBattle(useExFeatures: Boolean, useAiAssistMode: Boolean = false): Battle {
        every { api.prefs } returns prefs
        every { api.messages } returns messages
        every { api.images } returns mockk<IImageLoader>(relaxed = true)
        every { api.locations } returns mockk<Locations>(relaxed = true)
        every { servantTracker.deployed } returns emptyMap()
        every { battleConfig.shuffleCardsWave } returns -1
        every { prefs.waitBeforeTurn } returns Duration.ZERO
        every { prefs.waitBeforeCards } returns Duration.ZERO
        every { prefs.pendingScriptOverride } returns null
        every { prefs.useExFeatures } returns useExFeatures
        every { prefs.useAiAssistMode } returns useAiAssistMode

        return Battle(
            api, servantTracker, state, battleConfig, autoSkill, caster, card,
            skillSpam, shuffleChecker, stageTracker, autoChooseTarget,
            noAiTurnPlanner, skillCooldownTracker,
            mockk(relaxed = true), // npGaugeTracker
            mockk(relaxed = true), // enemyHpTracker
            mockk(relaxed = true), // enemyClassDetector
            mockk(relaxed = true), // debugCapture
            mockk(relaxed = true), // raidDetector
        )
    }

    private fun expectNormalAttackFlow() {
        every { skillSpam.spamSkills() } just Runs
        every { card.allSlotsCoveredByNps(any()) } returns false
        every { card.readCommandCards() } returns emptyList()
        every { card.clickCommandCards(any(), any(), any(), any()) } just Runs
    }

    // ── EX OFF: preset path ───────────────────────────────────────────────────────────────

    @Test
    fun `when pendingScriptOverride is null, autoSkill execute is called normally`() {
        every { prefs.pendingScriptOverride } returns null
        every { autoSkill.hasActionsAt(any(), any()) } returns true
        every { autoSkill.execute(any(), any()) } returns
            NPUsage.none
        expectNormalAttackFlow()

        buildBattle(useExFeatures = false).performBattle()

        verify { autoSkill.execute(any(), any()) }
        verify { card.clickCommandCards(any(), any(), any(), any()) }
    }

    @Test
    fun `EX off — autoSkill exception with manual recovery off continues skill-less`() {
        every { prefs.manualRecoveryOnScriptFailure } returns false
        every { autoSkill.hasActionsAt(any(), any()) } returns true
        every { autoSkill.execute(any(), any()) } throws
            RuntimeException("boom")
        expectNormalAttackFlow()

        buildBattle(useExFeatures = false).performBattle()

        verify(exactly = 0) { messages.notify(any<ScriptNotify.ManualRecoveryNeeded>()) }
        verify { messages.log(any<ScriptLog.AutoRecovered>()) }
        verify { card.clickCommandCards(any(), NPUsage.none, any(), any()) }
    }

    @Test
    fun `EX off — autoSkill exception with manual recovery on throws and notifies`() {
        every { prefs.manualRecoveryOnScriptFailure } returns true
        val failure = RuntimeException("boom")
        every { autoSkill.hasActionsAt(any(), any()) } returns true
        every { autoSkill.execute(any(), any()) } throws
            failure

        assertSame(
            failure,
            assertFailsWith<RuntimeException> {
                buildBattle(useExFeatures = false).performBattle()
            },
        )

        verify { messages.notify(any<ScriptNotify.ManualRecoveryNeeded>()) }
        verify(exactly = 0) { card.clickCommandCards(any(), any(), any(), any()) }
    }

    @Test
    fun `EX off — a turn without anomalies clicks cards`() {
        every { autoSkill.hasActionsAt(any(), any()) } returns true
        every { autoSkill.execute(any(), any()) } returns
            NPUsage.none
        expectNormalAttackFlow()

        buildBattle(useExFeatures = false).performBattle()

        verify { card.clickCommandCards(any(), any(), any(), any()) }
    }

    // ── EX ON: AI planner path ────────────────────────────────────────────────────────────

    @Test
    fun `EX on — no planner configured, turn is skill-less, preset never runs`() {
        expectNormalAttackFlow()

        buildBattle(useExFeatures = true).performBattle()

        verify(exactly = 0) { autoSkill.execute(any(), any()) }
        verify { card.clickCommandCards(any(), NPUsage.none, any(), any()) }
    }

    @Test
    fun `EX on — preset is never called even when AI planner is null`() {
        every { autoSkill.hasActionsAt(any(), any()) } returns true
        every { autoSkill.execute(any(), any()) } returns
            NPUsage.none
        expectNormalAttackFlow()

        buildBattle(useExFeatures = true).performBattle()

        // Preset must not run regardless — EX on means AI owns the turn
        verify(exactly = 0) { autoSkill.execute(any(), any()) }
    }

    // ── EX ON + AI ASSIST MODE ───────────────────────────────────────────────────────────

    @Test
    fun `EX on assist — preset still runs when no planner is configured`() {
        every { autoSkill.hasActionsAt(any(), any()) } returns true
        every { autoSkill.execute(any(), any()) } returns NPUsage.none
        expectNormalAttackFlow()

        buildBattle(useExFeatures = true, useAiAssistMode = true).performBattle()

        verify { autoSkill.execute(any(), any()) }
        verify { card.clickCommandCards(any(), NPUsage.none, any(), any()) }
    }

    @Test
    fun `EX on assist — support override script runs instead of the preset`() {
        every { autoSkill.hasActionsAt(any(), any()) } returns true
        every { autoSkill.executeCommand(any(), any(), any(), any()) } returns NPUsage.none
        expectNormalAttackFlow()

        val battle = buildBattle(useExFeatures = true, useAiAssistMode = true)
        // Stub AFTER buildBattle: buildBattle itself stubs pendingScriptOverride to null.
        every { prefs.pendingScriptOverride } returns "a1"
        battle.performBattle()

        verify { autoSkill.executeCommand(any(), any(), any(), any()) }
        verify(exactly = 0) { autoSkill.execute(any(), any()) }
    }

    @Test
    fun `EX on assist — no fallback fires when the preset has actions for the turn`() {
        // Regression for the v9.6.1 fix missing on the assist branch: hasActionsAt must be
        // part of the fallback gate there too, so a turn the preset covers never runs the
        // skill-spam fallback (no caster.castServantSkill taps).
        every { autoSkill.hasActionsAt(any(), any()) } returns true
        every { autoSkill.execute(any(), any()) } returns NPUsage.none
        expectNormalAttackFlow()

        buildBattle(useExFeatures = true, useAiAssistMode = true).performBattle()

        verify { autoSkill.execute(any(), any()) }
        verify(exactly = 0) { caster.castServantSkill(any(), any<ServantTarget>()) }
        verify(exactly = 0) {
            messages.log(
                match {
                    it is ScriptLog.AutoRecovered && it.reason.contains("fallback activated")
                },
            )
        }
    }
}
