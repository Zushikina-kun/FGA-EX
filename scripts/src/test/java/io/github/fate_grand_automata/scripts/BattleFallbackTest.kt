package io.github.fate_grand_automata.scripts

import io.github.fate_grand_automata.scripts.enums.CardTypeEnum
import io.github.fate_grand_automata.scripts.locations.Locations
import io.github.fate_grand_automata.scripts.models.AutoSkillCommand
import io.github.fate_grand_automata.scripts.models.NPUsage
import io.github.fate_grand_automata.scripts.models.battle.BattleState
import io.github.fate_grand_automata.scripts.modules.AutoChooseTarget
import io.github.fate_grand_automata.scripts.modules.AutoSkill
import io.github.fate_grand_automata.scripts.modules.Battle
import io.github.fate_grand_automata.scripts.modules.Card
import io.github.fate_grand_automata.scripts.modules.Caster
import io.github.fate_grand_automata.scripts.modules.EnemyHpTracker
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
import io.mockk.verify
import kotlin.test.Test
import kotlin.time.Duration

/**
 * Tests the two clean battle paths:
 *
 * EX OFF: autoSkill.execute (preset) owns the turn.
 * EX ON:  AI planner owns the turn; preset and Spam V2 are not consulted.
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
            AiTurnPlannerHolder(planner),
            SkillCooldownTracker(),
            mockk(relaxed = true), // npGaugeTracker
            mockk<EnemyHpTracker>(relaxed = true), // enemyHpTracker
            mockk(relaxed = true), // enemyClassDetector
            mockk(relaxed = true), // debugCapture
            mockk(relaxed = true), // raidDetector
        )
    }

    private fun baseCard(): Card {
        val card = mockk<Card>()
        every { card.allSlotsCoveredByNps(any()) } returns false
        every { card.readCommandCards() } returns emptyList()
        every { card.clickCommandCards(any(), any(), any(), any()) } just Runs
        return card
    }

    private fun baseSkillSpam(): SkillSpam {
        val skillSpam = mockk<SkillSpam>()
        every { skillSpam.spamSkills() } just Runs
        return skillSpam
    }

    // ── EX OFF: preset owns the turn ─────────────────────────────────────────────────────

    @Test
    fun `when pendingScriptOverride is null, autoSkill execute is called normally`() {
        val prefs = mockk<IPreferences>(relaxed = true)
        every { prefs.useExFeatures } returns false
        every { prefs.pendingScriptOverride } returns null

        val autoSkill = mockk<AutoSkill>()
        every { autoSkill.hasActionsAt(any(), any()) } returns true
        every { autoSkill.execute(any(), any()) } returns
            NPUsage.none

        val card = baseCard()
        val skillSpam = baseSkillSpam()
        val battleConfig = mockk<IBattleConfig>(relaxed = true)

        buildBattle(null, prefs, autoSkill, card, skillSpam, battleConfig).performBattle()

        verify { autoSkill.execute(any(), any()) }
        verify(exactly = 0) { autoSkill.executeCommand(any(), any(), any(), any()) }
    }

    // ── EX ON: AI planner owns the turn ──────────────────────────────────────────────────

    @Test
    fun `EX on — planner runs the turn, autoSkill execute is never called`() {
        // EX on: planner owns the whole turn — autoSkill and Spam V2 are irrelevant.
        // This test verifies the planner path runs and autoSkill.execute is never consulted.
        val prefs = mockk<IPreferences>(relaxed = true)
        every { prefs.useExFeatures } returns true

        val autoSkill = mockk<AutoSkill>()
        val card = baseCard()
        val skillSpam = baseSkillSpam()
        val battleConfig = mockk<IBattleConfig>(relaxed = true)
        every { battleConfig.maxWaves } returns 3

        val plannerCommand = AutoSkillCommand.parse("a1")
        val planner = mockk<IAiTurnPlanner>()
        every {
            planner.planTurn(
                any(), any(), any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any(), any(),
            )
        } returns plannerCommand
        every { autoSkill.executeCommand(any(), any(), any(), any()) } returns NPUsage.none

        buildBattle(planner, prefs, autoSkill, card, skillSpam, battleConfig).performBattle()

        verify { planner.planTurn(any(), any(), any(), any(), any(), any(), any()) }
        verify(exactly = 0) { autoSkill.execute(any(), any()) }
    }

    @Test
    fun `EX on — no planner configured, turn is skill-less, preset never runs`() {
        // EX on: the planner is the only path; Spam V2 no longer exists in the EX path.
        // With no planner, turn is skill-less.
        val prefs = mockk<IPreferences>(relaxed = true)
        every { prefs.useExFeatures } returns true

        val autoSkill = mockk<AutoSkill>()
        val card = baseCard()
        val skillSpam = baseSkillSpam()
        val battleConfig = mockk<IBattleConfig>(relaxed = true)
        every { battleConfig.maxWaves } returns 3

        val planner = mockk<IAiTurnPlanner>()

        buildBattle(null, prefs, autoSkill, card, skillSpam, battleConfig).performBattle()

        verify(exactly = 0) { autoSkill.execute(any(), any()) }
        verify(exactly = 0) { planner.planTurn(any(), any(), any(), any(), any(), any(), any()) }
        verify { card.clickCommandCards(any(), NPUsage.none, any(), any()) }
    }

    @Test
    fun `when pendingScriptOverride is set, executeCommand is called with parsed override and execute is not called`() {
        // EX on: planner runs. With null planner, turn is skill-less regardless of override.
        // Override is an EX-off-only concept; this test documents that behaviour under EX off.
        val prefs = mockk<IPreferences>(relaxed = true)
        every { prefs.useExFeatures } returns false
        every { prefs.pendingScriptOverride } returns "a1b2"
        every { prefs.manualRecoveryOnScriptFailure } returns false

        val autoSkill = mockk<AutoSkill>()
        every { autoSkill.executeCommand(any(), any(), any(), any()) } returns NPUsage.none

        val card = baseCard()
        val skillSpam = baseSkillSpam()
        val battleConfig = mockk<IBattleConfig>(relaxed = true)

        buildBattle(null, prefs, autoSkill, card, skillSpam, battleConfig).performBattle()

        verify(exactly = 0) { autoSkill.execute(any(), any()) }
        verify { autoSkill.executeCommand(any(), any(), any(), any()) }
    }

    @Test
    fun `EX off — autoSkill result flows to cards, planner never consulted`() {
        // EX off: Spam V2 does not exist. autoSkill.execute result flows directly to cards.
        val prefs = mockk<IPreferences>(relaxed = true)
        every { prefs.useExFeatures } returns false
        every { prefs.pendingScriptOverride } returns null
        every { prefs.manualRecoveryOnScriptFailure } returns false

        val autoSkill = mockk<AutoSkill>()
        val npUsage =
            NPUsage(nps = setOf(io.github.fate_grand_automata.scripts.models.CommandCard.NP.A), cardsBeforeNP = 0)
        every { autoSkill.hasActionsAt(any(), any()) } returns true
        every { autoSkill.execute(any(), any()) } returns
            npUsage

        val planner = mockk<IAiTurnPlanner>()
        val card = baseCard()
        val skillSpam = baseSkillSpam()
        val battleConfig = mockk<IBattleConfig>(relaxed = true)

        buildBattle(planner, prefs, autoSkill, card, skillSpam, battleConfig).performBattle()

        verify(exactly = 0) { planner.planTurn(any(), any(), any(), any(), any(), any(), any()) }
        verify { card.clickCommandCards(any(), npUsage, any(), any()) }
    }
}
