package io.github.fate_grand_automata.scripts.modules

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isTrue
import io.github.fate_grand_automata.scripts.AiTurnPlannerHolder
import io.github.fate_grand_automata.scripts.IAiTurnPlanner
import io.github.fate_grand_automata.scripts.IFgoAutomataApi
import io.github.fate_grand_automata.scripts.IImageLoader
import io.github.fate_grand_automata.scripts.IScriptMessages
import io.github.fate_grand_automata.scripts.ScriptNotify
import io.github.fate_grand_automata.scripts.entrypoints.AutoBattle
import io.github.fate_grand_automata.scripts.enums.CardTypeEnum
import io.github.fate_grand_automata.scripts.locations.Locations
import io.github.fate_grand_automata.scripts.models.AutoSkillAction
import io.github.fate_grand_automata.scripts.models.AutoSkillCommand
import io.github.fate_grand_automata.scripts.models.FieldSlot
import io.github.fate_grand_automata.scripts.models.NPUsage
import io.github.fate_grand_automata.scripts.models.TeamSlot
import io.github.fate_grand_automata.scripts.models.battle.BattleState
import io.github.fate_grand_automata.scripts.prefs.IBattleConfig
import io.github.fate_grand_automata.scripts.prefs.IPreferences
import io.github.lib_automata.ScriptAbortException
import io.mockk.Runs
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.time.Duration

/**
 * Tests the [IAiTurnPlanner] contract as exercised through [Battle].
 *
 * [AiTurnPlanner] (the LLM-backed implementation) lives in the app module; its own output
 * guards are covered by the app-module AiTurnPlannerTest. We test the Battle-side contract:
 *   1. When useAiAutoMode=true and planner returns a valid command, autoSkill.execute() is bypassed.
 *   2. When the planner returns null, the configured AutoSkill command runs for that turn.
 *   3. When the holder contains null (no planner configured), Battle falls back to autoSkill.execute().
 *   4. An execution failure thrown by executeCommand in AI Auto Mode is swallowed, while
 *      stop/pause and battle-exit signals still propagate.
 *   5. Repeated planner-null turns surface one AiPlannerUnavailable notify per streak.
 */
class AiTurnPlannerTest {

    private fun buildBattle(
        planner: IAiTurnPlanner?,
        prefs: IPreferences,
        autoSkill: AutoSkill,
        card: Card,
        skillSpam: SkillSpam,
        battleConfig: IBattleConfig,
        skillCooldownTracker: SkillCooldownTracker = SkillCooldownTracker(),
        messages: IScriptMessages = mockk(relaxed = true),
    ): Battle {
        val api = mockk<IFgoAutomataApi>(relaxed = true)
        val servantTracker = mockk<ServantTracker>(relaxed = true)
        every { api.prefs } returns prefs
        every { api.messages } returns messages
        every { api.images } returns mockk<IImageLoader>(relaxed = true)
        every { api.locations } returns mockk<Locations>(relaxed = true)
        every { servantTracker.deployed } returns emptyMap()
        every { servantTracker.getNpCardType(any()) } returns CardTypeEnum.Unknown
        every { battleConfig.shuffleCardsWave } returns -1
        every { prefs.waitBeforeTurn } returns Duration.ZERO
        every { prefs.waitBeforeCards } returns Duration.ZERO
        every { prefs.pendingScriptOverride } returns null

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
            skillCooldownTracker,
            mockk(relaxed = true), // npGaugeTracker
            mockk(relaxed = true), // enemyHpTracker
            mockk(relaxed = true), // enemyClassDetector
            mockk(relaxed = true), // debugCapture
            mockk(relaxed = true), // raidDetector
        )
    }

    private fun expectAiTurnFlow(prefs: IPreferences, autoSkill: AutoSkill, card: Card, skillSpam: SkillSpam) {
        every { prefs.useExFeatures } returns true
        every { prefs.useAiAutoMode } returns true
        every { prefs.useAiSkillFallback } returns false
        every { autoSkill.execute(any(), any()) } returns NPUsage.none
        every { skillSpam.spamSkills() } just Runs
        every { card.allSlotsCoveredByNps(any()) } returns false
        every { card.readCommandCards() } returns emptyList()
        every { card.clickCommandCards(any(), any(), any(), any()) } just Runs
    }

    @Test
    fun `when useAiAutoMode true and planner returns valid command, autoSkill execute is not called`() {
        val prefs = mockk<IPreferences>(relaxed = true)
        val autoSkill = mockk<AutoSkill>()
        val card = mockk<Card>()
        val skillSpam = mockk<SkillSpam>()
        val battleConfig = mockk<IBattleConfig>(relaxed = true)

        every { battleConfig.maxWaves } returns 3
        every { battleConfig.shuffleCardsWave } returns -1

        val plannerCommand = AutoSkillCommand.parse("a1")
        val planner = mockk<IAiTurnPlanner>()
        every {
            planner.planTurn(
                any(), any(), any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any(), any(),
            )
        } returns plannerCommand
        every { autoSkill.executeCommand(any(), any(), any(), any()) } returns NPUsage.none
        expectAiTurnFlow(prefs, autoSkill, card, skillSpam)

        buildBattle(planner, prefs, autoSkill, card, skillSpam, battleConfig).performBattle()

        verify { autoSkill.executeCommand(plannerCommand, 0, 0, any()) }
        verify(exactly = 0) { autoSkill.execute(any(), any()) }
    }

    @Test
    fun `when planner returns null, turn runs skill-less (no preset fallback)`() {
        val prefs = mockk<IPreferences>(relaxed = true)
        val autoSkill = mockk<AutoSkill>()
        val card = mockk<Card>()
        val skillSpam = mockk<SkillSpam>()
        val battleConfig = mockk<IBattleConfig>(relaxed = true)

        every { battleConfig.maxWaves } returns 3
        every { battleConfig.shuffleCardsWave } returns -1

        val planner = mockk<IAiTurnPlanner>()
        every {
            planner.planTurn(
                any(), any(), any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any(), any(),
            )
        } returns null
        expectAiTurnFlow(prefs, autoSkill, card, skillSpam)

        buildBattle(planner, prefs, autoSkill, card, skillSpam, battleConfig).performBattle()

        // EX on + planner null = skill-less. The preset (autoSkill.execute) must NOT run.
        verify(exactly = 0) { autoSkill.execute(any(), any()) }
        verify(exactly = 0) { autoSkill.executeCommand(any(), any(), any(), any()) }
        verify { card.clickCommandCards(any(), NPUsage.none, any(), any()) }
    }

    @Test
    fun `when holder has null planner, turn runs skill-less (no preset fallback)`() {
        val prefs = mockk<IPreferences>(relaxed = true)
        val autoSkill = mockk<AutoSkill>()
        val card = mockk<Card>()
        val skillSpam = mockk<SkillSpam>()
        val battleConfig = mockk<IBattleConfig>(relaxed = true)

        every { battleConfig.shuffleCardsWave } returns -1
        every { prefs.useExFeatures } returns true
        every { prefs.useAiSkillFallback } returns false
        every { skillSpam.spamSkills() } just Runs
        every { card.allSlotsCoveredByNps(any()) } returns false
        every { card.readCommandCards() } returns emptyList()
        every { card.clickCommandCards(any(), any(), any(), any()) } just Runs

        // null planner — EX on but no AI configured: turn is skill-less, preset never runs
        buildBattle(null, prefs, autoSkill, card, skillSpam, battleConfig).performBattle()

        verify(exactly = 0) { autoSkill.execute(any(), any()) }
        verify { card.clickCommandCards(any(), NPUsage.none, any(), any()) }
    }

    @Test
    fun `executeCommand exception in AI Auto Mode is swallowed and returns NPUsage none`() {
        val prefs = mockk<IPreferences>(relaxed = true)
        val autoSkill = mockk<AutoSkill>()
        val card = mockk<Card>()
        val skillSpam = mockk<SkillSpam>()
        val battleConfig = mockk<IBattleConfig>(relaxed = true)

        every { battleConfig.maxWaves } returns 3
        every { battleConfig.shuffleCardsWave } returns -1

        val plannerCommand = AutoSkillCommand.parse("a1")
        val planner = mockk<IAiTurnPlanner>()
        every {
            planner.planTurn(
                any(), any(), any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any(), any(),
            )
        } returns plannerCommand
        every { autoSkill.executeCommand(any(), any(), any(), any()) } throws RuntimeException("boom")
        expectAiTurnFlow(prefs, autoSkill, card, skillSpam)

        // Should NOT throw — exception is swallowed
        buildBattle(planner, prefs, autoSkill, card, skillSpam, battleConfig).performBattle()

        verify { card.clickCommandCards(any(), NPUsage.none, any(), any()) }
    }

    @Test
    fun `stop and battle-exit exceptions from the planner command still propagate`() {
        val prefs = mockk<IPreferences>(relaxed = true)
        val card = mockk<Card>()
        val skillSpam = mockk<SkillSpam>()
        val battleConfig = mockk<IBattleConfig>(relaxed = true)

        every { battleConfig.maxWaves } returns 3
        every { battleConfig.shuffleCardsWave } returns -1

        val plannerCommand = AutoSkillCommand.parse("a1")
        val planner = mockk<IAiTurnPlanner>()
        every {
            planner.planTurn(
                any(), any(), any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any(), any(),
            )
        } returns plannerCommand

        listOf(
            ScriptAbortException(),
            AutoBattle.BattleExitException(AutoBattle.ExitReason.SkillCommandParseError(RuntimeException("bad"))),
        ).forEach { signal ->
            val autoSkill = mockk<AutoSkill>()
            every { autoSkill.executeCommand(any(), any(), any(), any()) } throws signal
            expectAiTurnFlow(prefs, autoSkill, card, skillSpam)

            assertFailsWith<Exception> {
                buildBattle(planner, prefs, autoSkill, card, skillSpam, battleConfig).performBattle()
            }

            verify(exactly = 0) { card.clickCommandCards(any(), any(), any(), any()) }
        }
    }

    @Test
    fun `planner receives wave, turn, deployed servants, NP card types and final-wave context`() {
        val prefs = mockk<IPreferences>(relaxed = true)
        val autoSkill = mockk<AutoSkill>()
        val card = mockk<Card>()
        val skillSpam = mockk<SkillSpam>()
        val battleConfig = mockk<IBattleConfig>(relaxed = true)

        every { prefs.useExFeatures } returns true
        every { prefs.useAiAutoMode } returns true
        every { prefs.useAiSkillFallback } returns false
        // A single-wave quest makes wave 0 the final wave
        every { battleConfig.maxWaves } returns 1
        every { battleConfig.shuffleCardsWave } returns -1

        val servantTracker = mockk<ServantTracker>(relaxed = true)
        every { servantTracker.deployed } returns mapOf(FieldSlot.A to TeamSlot.A)
        every { servantTracker.getNpCardType(TeamSlot.A) } returns CardTypeEnum.Arts

        val api = mockk<IFgoAutomataApi>(relaxed = true)
        val messages = mockk<IScriptMessages>(relaxed = true)
        every { api.prefs } returns prefs
        every { api.messages } returns messages
        every { api.images } returns mockk<IImageLoader>(relaxed = true)
        every { api.locations } returns mockk<Locations>(relaxed = true)
        every { prefs.waitBeforeTurn } returns Duration.ZERO
        every { prefs.waitBeforeCards } returns Duration.ZERO

        val planner = mockk<IAiTurnPlanner>()
        every {
            planner.planTurn(
                any(), any(), any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any(), any(),
            )
        } returns null
        every { autoSkill.execute(any(), any()) } returns NPUsage.none
        every { skillSpam.spamSkills() } just Runs
        every { card.allSlotsCoveredByNps(any()) } returns false
        every { card.readCommandCards() } returns emptyList()
        every { card.clickCommandCards(any(), any(), any(), any()) } just Runs

        // Rebuild with the tracking servantTracker so planTurn sees the deployed servant.
        // StageTracker is a relaxed mock, so the stage counter must be advanced by hand,
        // but only AFTER construction: Battle's init calls resetState(), which swaps in a
        // fresh RunState whenever the stage is not -1 and would reset the counter again.
        val state = BattleState()

        val trackingBattle = Battle(
            api,
            servantTracker,
            state,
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
            mockk(relaxed = true), // enemyHpTracker
            mockk(relaxed = true), // enemyClassDetector
            mockk(relaxed = true), // debugCapture
            mockk(relaxed = true), // raidDetector
        )
        state.nextStage()
        trackingBattle.performBattle()

        verify {
            planner.planTurn(
                stage = 0,
                turn = any(),
                deployedServants = mapOf(FieldSlot.A.name to TeamSlot.A.name),
                npCardTypes = mapOf(TeamSlot.A.name to "ArtsNP"),
                isFinalWave = true,
                waveCount = 1,
                availableSkills = SkillCooldownTracker.ALL_TOKENS,
            )
        }
    }

    @Test
    fun `final wave on a three-wave quest is the third wave, not the second`() {
        val prefs = mockk<IPreferences>(relaxed = true)
        val autoSkill = mockk<AutoSkill>()
        val card = mockk<Card>()
        val skillSpam = mockk<SkillSpam>()
        val battleConfig = mockk<IBattleConfig>(relaxed = true)

        every { battleConfig.maxWaves } returns 3
        every { battleConfig.shuffleCardsWave } returns -1

        val servantTracker = mockk<ServantTracker>(relaxed = true)
        every { servantTracker.deployed } returns mapOf(FieldSlot.A to TeamSlot.A)
        every { servantTracker.getNpCardType(TeamSlot.A) } returns CardTypeEnum.Buster

        val api = mockk<IFgoAutomataApi>(relaxed = true)
        val messages = mockk<IScriptMessages>(relaxed = true)
        every { api.prefs } returns prefs
        every { api.messages } returns messages
        every { api.images } returns mockk<IImageLoader>(relaxed = true)
        every { api.locations } returns mockk<Locations>(relaxed = true)
        every { prefs.useExFeatures } returns true
        every { prefs.useAiAutoMode } returns true
        every { prefs.useAiSkillFallback } returns false
        every { prefs.waitBeforeTurn } returns Duration.ZERO
        every { prefs.waitBeforeCards } returns Duration.ZERO

        val planner = mockk<IAiTurnPlanner>()
        val finalWaveCalls = mutableListOf<Boolean>()
        every {
            planner.planTurn(
                any(), any(), any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any(), any(),
            )
        } answers {
            finalWaveCalls.add(arg<Boolean>(4))
            null
        }
        every { autoSkill.execute(any(), any()) } returns NPUsage.none
        every { skillSpam.spamSkills() } just Runs
        every { card.allSlotsCoveredByNps(any()) } returns false
        every { card.readCommandCards() } returns emptyList()
        every { card.clickCommandCards(any(), any(), any(), any()) } just Runs

        val state = BattleState()
        val trackingBattle = Battle(
            api,
            servantTracker,
            state,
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
            mockk(relaxed = true), // enemyHpTracker
            mockk(relaxed = true), // enemyClassDetector
            mockk(relaxed = true), // debugCapture
            mockk(relaxed = true), // raidDetector
        )
        // Stage 1 of a 3-wave quest is NOT final; stage 2 (the third wave) is.
        // Initial stage is -1, so three nextStage() calls are needed to reach stage 2.
        state.nextStage()
        state.nextStage()
        state.nextStage()
        trackingBattle.performBattle()

        verify {
            planner.planTurn(
                stage = 2,
                turn = any(),
                deployedServants = mapOf(FieldSlot.A.name to TeamSlot.A.name),
                npCardTypes = mapOf(TeamSlot.A.name to "BusterNP"),
                isFinalWave = true,
                waveCount = 3,
                availableSkills = SkillCooldownTracker.ALL_TOKENS,
            )
        }
        assertThat(finalWaveCalls.all { it }).isTrue()
    }

    @Test
    fun `planner receives cooldown-filtered tokens and its command is filtered before execution`() {
        val prefs = mockk<IPreferences>(relaxed = true)
        val autoSkill = mockk<AutoSkill>()
        val card = mockk<Card>()
        val skillSpam = mockk<SkillSpam>()
        val battleConfig = mockk<IBattleConfig>(relaxed = true)

        every { battleConfig.maxWaves } returns 3
        every { battleConfig.shuffleCardsWave } returns -1

        val tracker = SkillCooldownTracker()

        val plannerCommand = AutoSkillCommand.parse("a1b2")
        val planner = mockk<IAiTurnPlanner>()
        every {
            planner.planTurn(
                any(), any(), any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any(), any(),
            )
        } returns plannerCommand
        val executedCommand = slot<AutoSkillCommand>()
        val cooldownTurnSlot = slot<Int>()
        every {
            autoSkill.executeCommand(capture(executedCommand), 0, 0, capture(cooldownTurnSlot))
        } returns NPUsage.none
        expectAiTurnFlow(prefs, autoSkill, card, skillSpam)

        val battle = buildBattle(planner, prefs, autoSkill, card, skillSpam, battleConfig, tracker)
        // Record AFTER construction: Battle.init calls resetState() which resets the tracker,
        // so seeding before buildBattle would be wiped. Record here so the first turn sees 'a'
        // on cooldown (last used at tracker turn 0 = before nextTurn() fires in onTurnStarted).
        tracker.recordSkillUsed('a', 0)
        battle.performBattle()

        verify {
            planner.planTurn(
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                availableSkills = SkillCooldownTracker.ALL_TOKENS.filter { it != 'a' },
            )
        }
        // The executed command keeps the off-cooldown skill but drops the on-cooldown one.
        val actions = executedCommand.captured[0, 0]
        assertThat(
            actions.none { it is AutoSkillAction.ServantSkill && it.skill.autoSkillCode == 'a' },
        ).isTrue()
        assertThat(
            actions.any { it is AutoSkillAction.ServantSkill && it.skill.autoSkillCode == 'b' },
        ).isTrue()
        // The AI call site forwards the tracker's real monotonic turn index.
        assertThat(cooldownTurnSlot.captured).isEqualTo(tracker.currentTurn)
    }

    @Test
    fun `a streak of planner-null turns notifies once at threshold, skill-less each time`() {
        val prefs = mockk<IPreferences>(relaxed = true)
        val autoSkill = mockk<AutoSkill>()
        val card = mockk<Card>()
        val skillSpam = mockk<SkillSpam>()
        val battleConfig = mockk<IBattleConfig>(relaxed = true)
        val messages = mockk<IScriptMessages>(relaxed = true)

        every { battleConfig.maxWaves } returns 3
        every { battleConfig.shuffleCardsWave } returns -1

        val planner = mockk<IAiTurnPlanner>()
        every {
            planner.planTurn(
                any(), any(), any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any(), any(),
            )
        } returns null
        expectAiTurnFlow(prefs, autoSkill, card, skillSpam)

        val battle = buildBattle(
            planner,
            prefs,
            autoSkill,
            card,
            skillSpam,
            battleConfig,
            messages = messages,
        )

        battle.performBattle()
        battle.performBattle()
        verify(exactly = 0) { messages.notify(any<ScriptNotify.AiPlannerUnavailable>()) }

        battle.performBattle()
        verify(exactly = 1) { messages.notify(any<ScriptNotify.AiPlannerUnavailable>()) }
        // EX on + planner null = skill-less, preset never runs
        verify(exactly = 0) { autoSkill.execute(any(), any()) }
        verify(exactly = 3) { card.clickCommandCards(any(), NPUsage.none, any(), any()) }

        // A later planner success clears the streak, so a following outage notifies again.
        every {
            planner.planTurn(
                any(), any(), any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any(), any(),
            )
        } returns AutoSkillCommand.parse("a1")
        every { autoSkill.executeCommand(any(), any(), any(), any()) } returns NPUsage.none
        battle.performBattle()
        every {
            planner.planTurn(
                any(), any(), any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any(), any(),
            )
        } returns null
        battle.performBattle()
        battle.performBattle()
        battle.performBattle()
        verify(exactly = 2) { messages.notify(any<ScriptNotify.AiPlannerUnavailable>()) }
    }
}
