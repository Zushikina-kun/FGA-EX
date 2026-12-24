package io.github.fate_grand_automata.scripts

import assertk.assertThat
import assertk.assertions.isEqualTo
import io.github.fate_grand_automata.scripts.enums.CardTypeEnum
import io.github.fate_grand_automata.scripts.locations.Locations
import io.github.fate_grand_automata.scripts.models.AutoSkillCommand
import io.github.fate_grand_automata.scripts.models.CommandCard
import io.github.fate_grand_automata.scripts.models.NPUsage
import io.github.fate_grand_automata.scripts.models.battle.BattleState
import io.github.fate_grand_automata.scripts.modules.AutoChooseTarget
import io.github.fate_grand_automata.scripts.modules.AutoSkill
import io.github.fate_grand_automata.scripts.modules.Battle
import io.github.fate_grand_automata.scripts.modules.Card
import io.github.fate_grand_automata.scripts.modules.Caster
import io.github.fate_grand_automata.scripts.modules.ServantTracker
import io.github.fate_grand_automata.scripts.modules.ShuffleChecker
import io.github.fate_grand_automata.scripts.modules.SkillCooldownTracker
import io.github.fate_grand_automata.scripts.modules.SkillSpam
import io.github.fate_grand_automata.scripts.modules.StageTracker
import io.github.fate_grand_automata.scripts.prefs.IBattleConfig
import io.github.fate_grand_automata.scripts.prefs.IPreferences
import io.mockk.Runs
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlin.test.Test
import kotlin.time.Duration

/**
 * Tests the Spam V2 fallback path: when AutoSkill returns NPUsage.none and useSpamV2 is true,
 * the AI turn planner is called; when useSpamV2 is false it is not.
 */
class BattleFallbackTest {

    private fun buildBattle(
        planner: IAiTurnPlanner?,
        prefs: IPreferences,
        autoSkill: AutoSkill,
        card: Card,
        skillSpam: SkillSpam,
        battleConfig: IBattleConfig,
    ): Battle {
        val api = mockk<IFgoAutomataApi>(relaxed = true)
        val servantTracker = mockk<ServantTracker>(relaxed = true)
        every { api.prefs } returns prefs
        every { api.messages } returns mockk(relaxed = true)
        every { api.images } returns mockk<IImageLoader>(relaxed = true)
        every { api.locations } returns mockk<Locations>(relaxed = true)
        every { servantTracker.deployed } returns emptyMap()
        every { servantTracker.getNpCardType(any()) } returns CardTypeEnum.Unknown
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
            SkillCooldownTracker(),
            mockk(relaxed = true), // npGaugeTracker
        )
    }

    private fun basePrefs(useSpamV2: Boolean, useAiAutoMode: Boolean = false): IPreferences {
        val prefs = mockk<IPreferences>(relaxed = true)
        every { prefs.useExFeatures } returns true
        every { prefs.useAiAutoMode } returns useAiAutoMode
        every { prefs.useSpamV2 } returns useSpamV2
        every { prefs.useAiSkillFallback } returns false
        every { prefs.pendingScriptOverride } returns null
        return prefs
    }

    private fun baseCard(): Card {
        val card = mockk<Card>()
        every { card.allSlotsCoveredByNps(any()) } returns false
        every { card.readCommandCards() } returns emptyList()
        every { card.clickCommandCards(any(), any()) } just Runs
        return card
    }

    private fun baseSkillSpam(): SkillSpam {
        val skillSpam = mockk<SkillSpam>()
        every { skillSpam.spamSkills() } just Runs
        return skillSpam
    }

    @Test
    fun `when autoSkill returns NPUsage none and useSpamV2 true, planner is called`() {
        val prefs = basePrefs(useSpamV2 = true)
        val autoSkill = mockk<AutoSkill>()
        val card = baseCard()
        val skillSpam = baseSkillSpam()
        val battleConfig = mockk<IBattleConfig>(relaxed = true)

        every { battleConfig.maxWaves } returns 3
        every { autoSkill.execute(any(), any()) } returns NPUsage.none

        val plannerCommand = AutoSkillCommand.parse("a1")
        val planner = mockk<IAiTurnPlanner>()
        every { planner.planTurn(any(), any(), any(), any(), any(), any(), any()) } returns plannerCommand
        every { autoSkill.executeCommand(any(), any(), any(), any()) } returns NPUsage.none

        buildBattle(planner, prefs, autoSkill, card, skillSpam, battleConfig).performBattle()

        verify { planner.planTurn(any(), any(), any(), any(), any(), any(), any()) }
        verify { autoSkill.executeCommand(plannerCommand, 0, 0, any()) }
    }

    @Test
    fun `when useSpamV2 false, planner is NOT called even when autoSkill returns NPUsage none`() {
        val prefs = basePrefs(useSpamV2 = false)
        val autoSkill = mockk<AutoSkill>()
        val card = baseCard()
        val skillSpam = baseSkillSpam()
        val battleConfig = mockk<IBattleConfig>(relaxed = true)

        every { battleConfig.maxWaves } returns 3
        every { autoSkill.execute(any(), any()) } returns NPUsage.none

        val planner = mockk<IAiTurnPlanner>()

        buildBattle(planner, prefs, autoSkill, card, skillSpam, battleConfig).performBattle()

        verify(exactly = 0) { planner.planTurn(any(), any(), any(), any(), any(), any(), any()) }
        verify(exactly = 0) { autoSkill.executeCommand(any(), any(), any(), any()) }
        // The original NPUsage.none result flows through to the card click unchanged.
        verify { card.clickCommandCards(any(), NPUsage.none) }
    }

    @Test
    fun `when autoSkill returns non-none NPUsage and useSpamV2 true, planner is NOT called`() {
        val prefs = basePrefs(useSpamV2 = true)
        val autoSkill = mockk<AutoSkill>()
        val card = baseCard()
        val skillSpam = baseSkillSpam()
        val battleConfig = mockk<IBattleConfig>(relaxed = true)

        every { battleConfig.maxWaves } returns 3
        // AutoSkill already fired an NP — planner should be skipped.
        val npUsage = NPUsage(nps = setOf(CommandCard.NP.A), cardsBeforeNP = 0)
        every { autoSkill.execute(any(), any()) } returns npUsage

        val planner = mockk<IAiTurnPlanner>()

        buildBattle(planner, prefs, autoSkill, card, skillSpam, battleConfig).performBattle()

        verify(exactly = 0) { planner.planTurn(any(), any(), any(), any(), any(), any(), any()) }
        verify { card.clickCommandCards(any(), npUsage) }
    }

    @Test
    fun `when useSpamV2 true but planner holder is null, autoSkill result is used`() {
        val prefs = basePrefs(useSpamV2 = true)
        val autoSkill = mockk<AutoSkill>()
        val card = baseCard()
        val skillSpam = baseSkillSpam()
        val battleConfig = mockk<IBattleConfig>(relaxed = true)

        every { battleConfig.maxWaves } returns 3
        every { autoSkill.execute(any(), any()) } returns NPUsage.none

        // null planner in holder
        buildBattle(null, prefs, autoSkill, card, skillSpam, battleConfig).performBattle()

        verify(exactly = 0) { autoSkill.executeCommand(any(), any(), any(), any()) }
        verify { card.clickCommandCards(any(), NPUsage.none) }
    }

    @Test
    fun `spam v2 planner result is forwarded as npUsage to card click`() {
        val prefs = basePrefs(useSpamV2 = true)
        val autoSkill = mockk<AutoSkill>()
        val card = baseCard()
        val skillSpam = baseSkillSpam()
        val battleConfig = mockk<IBattleConfig>(relaxed = true)

        every { battleConfig.maxWaves } returns 3
        every { autoSkill.execute(any(), any()) } returns NPUsage.none

        val plannerCommand = AutoSkillCommand.parse("a1")
        val plannerNpUsage = NPUsage(nps = setOf(CommandCard.NP.A), cardsBeforeNP = 0)
        val planner = mockk<IAiTurnPlanner>()
        every { planner.planTurn(any(), any(), any(), any(), any(), any(), any()) } returns plannerCommand
        every { autoSkill.executeCommand(any(), any(), any(), any()) } returns plannerNpUsage

        val capturedNp = slot<NPUsage>()
        every { card.clickCommandCards(any(), capture(capturedNp)) } just Runs

        buildBattle(planner, prefs, autoSkill, card, skillSpam, battleConfig).performBattle()

        assertThat(capturedNp.captured).isEqualTo(plannerNpUsage)
    }

    @Test
    fun `when useAiAutoMode true and useSpamV2 true, AI Auto Mode takes priority and autoSkill is not called`() {
        // Both flags on: the AI Auto Mode if-branch runs — autoSkill.execute() is never called,
        // and the planner fires exactly once (from AI Auto Mode, not Spam V2).
        val prefs = basePrefs(useSpamV2 = true, useAiAutoMode = true)
        val autoSkill = mockk<AutoSkill>()
        val card = baseCard()
        val skillSpam = baseSkillSpam()
        val battleConfig = mockk<IBattleConfig>(relaxed = true)

        every { battleConfig.maxWaves } returns 3

        val plannerCommand = AutoSkillCommand.parse("a1")
        val planner = mockk<IAiTurnPlanner>()
        every { planner.planTurn(any(), any(), any(), any(), any(), any(), any()) } returns plannerCommand
        every { autoSkill.executeCommand(any(), any(), any(), any()) } returns NPUsage.none

        buildBattle(planner, prefs, autoSkill, card, skillSpam, battleConfig).performBattle()

        // AI Auto Mode branch: planner called exactly once, autoSkill.execute() never called.
        verify(exactly = 1) { planner.planTurn(any(), any(), any(), any(), any(), any(), any()) }
        verify(exactly = 0) { autoSkill.execute(any(), any()) }
        // executeCommand called once (from AI Auto Mode planner result).
        verify(exactly = 1) { autoSkill.executeCommand(any(), any(), any(), any()) }
    }

    @Test
    fun `when pendingScriptOverride is set, executeCommand is called with parsed override and execute is not called`() {
        val prefs = basePrefs(useSpamV2 = false)
        val overrideString = "a1b2"
        every { prefs.pendingScriptOverride } returns overrideString

        val autoSkill = mockk<AutoSkill>()
        every { autoSkill.executeCommand(any(), any(), any(), any()) } returns NPUsage.none

        val card = baseCard()
        val skillSpam = baseSkillSpam()
        val battleConfig = mockk<IBattleConfig>(relaxed = true)
        every { battleConfig.maxWaves } returns 3

        buildBattle(null, prefs, autoSkill, card, skillSpam, battleConfig).performBattle()

        // Override path: executeCommand called with the parsed override command, execute never called.
        verify(exactly = 0) { autoSkill.execute(any(), any()) }
        verify { autoSkill.executeCommand(any(), any(), any(), any()) }
    }

    @Test
    fun `when pendingScriptOverride is null, autoSkill execute is called normally`() {
        val prefs = basePrefs(useSpamV2 = false)
        every { prefs.pendingScriptOverride } returns null

        val autoSkill = mockk<AutoSkill>()
        every { autoSkill.execute(any(), any()) } returns NPUsage.none

        val card = baseCard()
        val skillSpam = baseSkillSpam()
        val battleConfig = mockk<IBattleConfig>(relaxed = true)
        every { battleConfig.maxWaves } returns 3

        buildBattle(null, prefs, autoSkill, card, skillSpam, battleConfig).performBattle()

        verify { autoSkill.execute(any(), any()) }
        verify(exactly = 0) { autoSkill.executeCommand(any(), any(), any(), any()) }
    }
}
