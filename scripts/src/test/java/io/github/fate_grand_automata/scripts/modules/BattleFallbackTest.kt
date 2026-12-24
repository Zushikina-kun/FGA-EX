package io.github.fate_grand_automata.scripts.modules

import assertk.assertThat
import assertk.assertions.containsAll
import assertk.assertions.doesNotContain
import assertk.assertions.isEqualTo
import assertk.assertions.isTrue
import io.github.fate_grand_automata.scripts.AiTurnPlannerHolder
import io.github.fate_grand_automata.scripts.IAiSkillAdvisor
import io.github.fate_grand_automata.scripts.IFgoAutomataApi
import io.github.fate_grand_automata.scripts.IImageLoader
import io.github.fate_grand_automata.scripts.IScriptMessages
import io.github.fate_grand_automata.scripts.ScriptLog
import io.github.fate_grand_automata.scripts.ScriptNotify
import io.github.fate_grand_automata.scripts.locations.Locations
import io.github.fate_grand_automata.scripts.models.AutoSkillAction
import io.github.fate_grand_automata.scripts.models.AutoSkillCommand
import io.github.fate_grand_automata.scripts.models.NPUsage
import io.github.fate_grand_automata.scripts.models.battle.BattleState
import io.github.fate_grand_automata.scripts.prefs.IBattleConfig
import io.github.fate_grand_automata.scripts.prefs.IPreferences
import io.mockk.Runs
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertSame
import kotlin.time.Duration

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
    private val advisor = mockk<IAiSkillAdvisor>()

    // Real tracker: Battle must forward this instance's cooldown-filtered token list and its
    // monotonic turn index into the advisor and executor calls (asserted by the forwarding test).
    private val skillCooldownTracker = SkillCooldownTracker()

    // No AI Auto Mode planner in fallback tests — holder contains null.
    private val noAiTurnPlanner = AiTurnPlannerHolder(null)

    private val battle by lazy {
        every { api.prefs } returns prefs
        every { api.messages } returns messages
        every { api.images } returns mockk<IImageLoader>(relaxed = true)
        every { api.locations } returns mockk<Locations>(relaxed = true)
        every { servantTracker.deployed } returns emptyMap()
        // A relaxed Int answer of 0 would collide with the untouched initial stage of -1 and
        // take the shuffle branch, which these tests do not exercise.
        every { battleConfig.shuffleCardsWave } returns -1
        every { prefs.waitBeforeTurn } returns Duration.ZERO
        every { prefs.waitBeforeCards } returns Duration.ZERO
        // Relaxed mock returns "" for String? properties; pin to null so the override path is not taken.
        every { prefs.pendingScriptOverride } returns null
        // EX tests exercise EX features; enable the master toggle so the EX code path runs.
        every { prefs.useExFeatures } returns true

        Battle(
            api,
            servantTracker,
            state,
            battleConfig,
            autoSkill,
            caster,
            card,
            skillSpam,
            shuffleChecker,
            stageTracker,
            autoChooseTarget,
            advisor,
            noAiTurnPlanner,
            skillCooldownTracker,
            mockk(relaxed = true), // npGaugeTracker — always returns null for tests
        )
    }

    private fun expectNormalAttackFlow() {
        every { skillSpam.spamSkills() } just Runs
        every { card.allSlotsCoveredByNps(any()) } returns false
        every { card.readCommandCards() } returns emptyList()
        every { card.clickCommandCards(any(), any()) } just Runs
    }

    @Test
    fun `a turn without anomalies clicks cards`() {
        every { autoSkill.execute(any(), any()) } returns NPUsage.none
        expectNormalAttackFlow()

        battle.performBattle()

        verify { card.clickCommandCards(any(), any()) }
        verify(exactly = 0) { advisor.suggestFallback(any(), any(), any(), any()) }
    }

    @Test
    fun `an AI fallback command is executed and the turn still attacks with cards`() {
        every { prefs.useAiSkillFallback } returns true
        every { autoSkill.execute(any(), any()) } throws RuntimeException("boom")
        every { advisor.suggestFallback(any(), any(), any(), any()) } returns AutoSkillCommand.parse("a1b2")
        every { autoSkill.executeCommand(any(), any(), any(), any()) } returns NPUsage.none
        expectNormalAttackFlow()

        battle.performBattle()

        verify { advisor.suggestFallback(-1, -1, 0, "boom") }
        verify { autoSkill.executeCommand(any(), 0, 0, any()) }
        verify { skillSpam.spamSkills() }
        verify { card.clickCommandCards(any(), any()) }
    }

    @Test
    fun `an AI skip suggestion still reaches card selection`() {
        every { prefs.useAiSkillFallback } returns true
        every { autoSkill.execute(any(), any()) } throws RuntimeException("boom")
        every { advisor.suggestFallback(any(), any(), any(), any()) } returns AutoSkillCommand.parse("0")
        every { autoSkill.executeCommand(any(), any(), any(), any()) } returns NPUsage.none
        expectNormalAttackFlow()

        battle.performBattle()

        verify { autoSkill.executeCommand(any(), 0, 0, any()) }
        verify { card.clickCommandCards(any(), any()) }
    }

    @Test
    fun `fallback forwards tracker-filtered tokens and the real turn index, and filters the command`() {
        every { prefs.useAiSkillFallback } returns true
        every { autoSkill.execute(any(), any()) } throws RuntimeException("boom")

        // Force the lazy Battle construction first: its init calls resetState(), which resets the
        // tracker, so the cooldown seeding below must happen after the battle exists.
        battle

        // 'a' was used on turn 0, so it stays on cooldown during the first battle turn.
        skillCooldownTracker.recordSkillUsed('a', 0)

        val availableSkillsSlot = slot<List<Char>>()
        val commandSlot = slot<AutoSkillCommand>()
        val cooldownTurnSlot = slot<Int>()
        every {
            advisor.suggestFallback(any(), any(), any(), any(), any(), capture(availableSkillsSlot))
        } returns AutoSkillCommand.parse("a1b2")
        every {
            autoSkill.executeCommand(capture(commandSlot), 0, 0, capture(cooldownTurnSlot))
        } returns NPUsage.none
        expectNormalAttackFlow()

        battle.performBattle()

        // Verify with the captured token list: omitting the trailing parameters would make mockk
        // compare them against the interface defaults (full token list), which no longer equals
        // the cooldown-filtered list Battle forwards.
        verify {
            advisor.suggestFallback(
                -1,
                -1,
                0,
                "boom",
                servantNpTypes = any(),
                availableSkills = availableSkillsSlot.captured,
            )
        }

        // The forwarded list excludes the on-cooldown skill letter but keeps the always-usable
        // NP and command-spell tokens, so the "only use tokens from this list" instruction does
        // not narrow the grammar.
        assertThat(availableSkillsSlot.captured).doesNotContain('a')
        assertThat(availableSkillsSlot.captured).containsAll('b', '4', '5', '6', 'o')

        // The AI call site forwards the tracker's real monotonic turn index.
        assertThat(cooldownTurnSlot.captured).isEqualTo(skillCooldownTracker.currentTurn)

        // The executed command keeps the off-cooldown skill but drops the on-cooldown one.
        val actions = commandSlot.captured[0, 0]

        assertThat(
            actions.none { it is AutoSkillAction.ServantSkill && it.skill.autoSkillCode == 'a' },
        ).isTrue()
        assertThat(
            actions.any { it is AutoSkillAction.ServantSkill && it.skill.autoSkillCode == 'b' },
        ).isTrue()

        verify { card.clickCommandCards(any(), any()) }
    }

    @Test
    fun `null advice with manual recovery off continues skill-less without a dialog`() {
        every { prefs.useAiSkillFallback } returns true
        every { prefs.manualRecoveryOnScriptFailure } returns false
        every { autoSkill.execute(any(), any()) } throws RuntimeException("boom")
        every { advisor.suggestFallback(any(), any(), any(), any()) } returns null
        expectNormalAttackFlow()

        battle.performBattle()

        verify(exactly = 0) { messages.notify(any<ScriptNotify.ManualRecoveryNeeded>()) }
        verify { messages.log(any<ScriptLog.AutoRecovered>()) }
        verify { skillSpam.spamSkills() }
        verify { card.clickCommandCards(any(), any()) }
    }

    @Test
    fun `null advice surfaces the failure and can request manual recovery`() {
        every { prefs.useAiSkillFallback } returns true
        every { prefs.manualRecoveryOnScriptFailure } returns true
        val failure = RuntimeException("boom")
        every { autoSkill.execute(any(), any()) } throws failure
        every { advisor.suggestFallback(any(), any(), any(), any()) } returns null

        assertSame(failure, assertFailsWith<RuntimeException> { battle.performBattle() })

        verify { messages.notify(any<ScriptNotify.ManualRecoveryNeeded>()) }
        verify(exactly = 0) { autoSkill.executeCommand(any(), any(), any(), any()) }
        verify(exactly = 0) { card.clickCommandCards(any(), any()) }
    }

    @Test
    fun `a suggested command that also fails continues the turn skill-less`() {
        every { prefs.useAiSkillFallback } returns true
        every { autoSkill.execute(any(), any()) } throws RuntimeException("boom")
        every { advisor.suggestFallback(any(), any(), any(), any()) } returns AutoSkillCommand.parse("a1b2")
        every { autoSkill.executeCommand(any(), any(), any(), any()) } throws RuntimeException("worse")
        expectNormalAttackFlow()

        battle.performBattle()

        verify { autoSkill.executeCommand(any(), any(), any(), any()) }
        verify { messages.log(any<ScriptLog.AutoRecovered>()) }
        verify(exactly = 0) { messages.notify(any<ScriptNotify.ManualRecoveryNeeded>()) }
        verify { card.clickCommandCards(any(), any()) }
    }

    @Test
    fun `a disabled fallback never consults the advisor`() {
        every { prefs.useAiSkillFallback } returns false
        every { prefs.manualRecoveryOnScriptFailure } returns false
        every { autoSkill.execute(any(), any()) } throws RuntimeException("boom")
        every { advisor.suggestFallback(any(), any(), any(), any()) } returns AutoSkillCommand.parse("a1b2")
        expectNormalAttackFlow()

        battle.performBattle()

        verify(exactly = 0) { advisor.suggestFallback(any(), any(), any(), any()) }
        verify(exactly = 0) { autoSkill.executeCommand(any(), any(), any(), any()) }
        verify { messages.log(any<ScriptLog.AutoRecovered>()) }
        verify { card.clickCommandCards(any(), any()) }
    }
}
