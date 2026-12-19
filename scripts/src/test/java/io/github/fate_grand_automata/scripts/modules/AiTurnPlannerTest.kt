package io.github.fate_grand_automata.scripts.modules

import io.github.fate_grand_automata.scripts.AiTurnPlannerHolder
import io.github.fate_grand_automata.scripts.IAiTurnPlanner
import io.github.fate_grand_automata.scripts.IFgoAutomataApi
import io.github.fate_grand_automata.scripts.IImageLoader
import io.github.fate_grand_automata.scripts.IScriptMessages
import io.github.fate_grand_automata.scripts.locations.Locations
import io.github.fate_grand_automata.scripts.models.AutoSkillCommand
import io.github.fate_grand_automata.scripts.models.NPUsage
import io.github.fate_grand_automata.scripts.models.battle.BattleState
import io.github.fate_grand_automata.scripts.prefs.IBattleConfig
import io.github.fate_grand_automata.scripts.prefs.IPreferences
import io.mockk.Runs
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.verify
import kotlin.test.Test
import kotlin.time.Duration

/**
 * Tests the [IAiTurnPlanner] contract as exercised through [Battle].
 *
 * [AiTurnPlanner] (the LLM-backed implementation) lives in the app module and cannot be
 * unit-tested here. We test the Battle-side contract:
 *   1. When useAiAutoMode=true and planner returns a valid command, autoSkill.execute() is bypassed.
 *   2. When the planner returns null, NPUsage.none is used without calling autoSkill.execute().
 *   3. When the holder contains null (no planner configured), Battle falls back to autoSkill.execute().
 *   4. An exception thrown by executeCommand in AI Auto Mode is swallowed and returns NPUsage.none.
 */
class AiTurnPlannerTest {

    private fun buildBattle(
        planner: IAiTurnPlanner?,
        prefs: IPreferences,
        autoSkill: AutoSkill,
        card: Card,
        skillSpam: SkillSpam,
        battleConfig: IBattleConfig,
    ): Battle {
        val api = mockk<IFgoAutomataApi>(relaxed = true)
        val messages = mockk<IScriptMessages>(relaxed = true)
        val servantTracker = mockk<ServantTracker>(relaxed = true)
        every { api.prefs } returns prefs
        every { api.messages } returns messages
        every { api.images } returns mockk<IImageLoader>(relaxed = true)
        every { api.locations } returns mockk<Locations>(relaxed = true)
        every { servantTracker.deployed } returns emptyMap()
        every { battleConfig.shuffleCardsWave } returns -1
        every { prefs.waitBeforeTurn } returns Duration.ZERO
        every { prefs.waitBeforeCards } returns Duration.ZERO

        return Battle(
            api,
            servantTracker,
            BattleState(),
            battleConfig,
            autoSkill,
            mockk<Caster>(relaxed = true),
            card,
            skillSpam,
            mockk<ShuffleChecker>(relaxed = true),
            mockk<StageTracker>(relaxed = true),
            mockk<AutoChooseTarget>(relaxed = true),
            mockk(relaxed = true),
            AiTurnPlannerHolder(planner),
        )
    }

    @Test
    fun `when useAiAutoMode true and planner returns valid command, autoSkill execute is not called`() {
        val prefs = mockk<IPreferences>(relaxed = true)
        val autoSkill = mockk<AutoSkill>()
        val card = mockk<Card>()
        val skillSpam = mockk<SkillSpam>()
        val battleConfig = mockk<IBattleConfig>(relaxed = true)

        every { prefs.useAiAutoMode } returns true
        every { prefs.useAiSkillFallback } returns false
        every { battleConfig.maxWaves } returns 3
        every { battleConfig.shuffleCardsWave } returns -1

        val plannerCommand = AutoSkillCommand.parse("a1")
        val planner = mockk<IAiTurnPlanner>()
        every { planner.planTurn(any(), any(), any(), any(), any()) } returns plannerCommand
        every { autoSkill.executeCommand(any(), any(), any()) } returns NPUsage.none
        every { skillSpam.spamSkills() } just Runs
        every { card.allSlotsCoveredByNps(any()) } returns false
        every { card.readCommandCards() } returns emptyList()
        every { card.clickCommandCards(any(), any()) } just Runs

        buildBattle(planner, prefs, autoSkill, card, skillSpam, battleConfig).performBattle()

        verify { autoSkill.executeCommand(plannerCommand, 0, 0) }
        verify(exactly = 0) { autoSkill.execute(any(), any()) }
    }

    @Test
    fun `when useAiAutoMode true but planner returns null, NPUsage is none and autoSkill execute is not called`() {
        val prefs = mockk<IPreferences>(relaxed = true)
        val autoSkill = mockk<AutoSkill>()
        val card = mockk<Card>()
        val skillSpam = mockk<SkillSpam>()
        val battleConfig = mockk<IBattleConfig>(relaxed = true)

        every { prefs.useAiAutoMode } returns true
        every { prefs.useAiSkillFallback } returns false
        every { battleConfig.maxWaves } returns 3
        every { battleConfig.shuffleCardsWave } returns -1

        val planner = mockk<IAiTurnPlanner>()
        every { planner.planTurn(any(), any(), any(), any(), any()) } returns null
        every { skillSpam.spamSkills() } just Runs
        every { card.allSlotsCoveredByNps(any()) } returns false
        every { card.readCommandCards() } returns emptyList()
        every { card.clickCommandCards(any(), any()) } just Runs

        buildBattle(planner, prefs, autoSkill, card, skillSpam, battleConfig).performBattle()

        verify(exactly = 0) { autoSkill.execute(any(), any()) }
        verify(exactly = 0) { autoSkill.executeCommand(any(), any(), any()) }
        verify { card.clickCommandCards(any(), NPUsage.none) }
    }

    @Test
    fun `when holder has null planner, falls back to autoSkill execute`() {
        val prefs = mockk<IPreferences>(relaxed = true)
        val autoSkill = mockk<AutoSkill>()
        val card = mockk<Card>()
        val skillSpam = mockk<SkillSpam>()
        val battleConfig = mockk<IBattleConfig>(relaxed = true)

        every { prefs.useAiAutoMode } returns true
        every { prefs.useAiSkillFallback } returns false
        every { battleConfig.shuffleCardsWave } returns -1
        every { autoSkill.execute(any(), any()) } returns NPUsage.none
        every { skillSpam.spamSkills() } just Runs
        every { card.allSlotsCoveredByNps(any()) } returns false
        every { card.readCommandCards() } returns emptyList()
        every { card.clickCommandCards(any(), any()) } just Runs

        // null planner in holder — should fall back even if pref is true
        buildBattle(null, prefs, autoSkill, card, skillSpam, battleConfig).performBattle()

        verify { autoSkill.execute(any(), any()) }
    }

    @Test
    fun `executeCommand exception in AI Auto Mode is swallowed and returns NPUsage none`() {
        val prefs = mockk<IPreferences>(relaxed = true)
        val autoSkill = mockk<AutoSkill>()
        val card = mockk<Card>()
        val skillSpam = mockk<SkillSpam>()
        val battleConfig = mockk<IBattleConfig>(relaxed = true)

        every { prefs.useAiAutoMode } returns true
        every { prefs.useAiSkillFallback } returns false
        every { battleConfig.maxWaves } returns 3
        every { battleConfig.shuffleCardsWave } returns -1

        val plannerCommand = AutoSkillCommand.parse("a1")
        val planner = mockk<IAiTurnPlanner>()
        every { planner.planTurn(any(), any(), any(), any(), any()) } returns plannerCommand
        every { autoSkill.executeCommand(any(), any(), any()) } throws RuntimeException("boom")
        every { skillSpam.spamSkills() } just Runs
        every { card.allSlotsCoveredByNps(any()) } returns false
        every { card.readCommandCards() } returns emptyList()
        every { card.clickCommandCards(any(), any()) } just Runs

        // Should NOT throw — exception is swallowed
        buildBattle(planner, prefs, autoSkill, card, skillSpam, battleConfig).performBattle()

        verify { card.clickCommandCards(any(), NPUsage.none) }
    }
}
