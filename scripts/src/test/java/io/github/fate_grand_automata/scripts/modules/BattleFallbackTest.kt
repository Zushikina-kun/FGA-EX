package io.github.fate_grand_automata.scripts.modules

import io.github.fate_grand_automata.scripts.AiTurnPlannerHolder
import io.github.fate_grand_automata.scripts.IAiSkillAdvisor
import io.github.fate_grand_automata.scripts.IFgoAutomataApi
import io.github.fate_grand_automata.scripts.IImageLoader
import io.github.fate_grand_automata.scripts.IScriptMessages
import io.github.fate_grand_automata.scripts.ScriptNotify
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

    // Real tracker: cooldown state is plain and its availability list must match the
    // interface default (all tokens unused) for the mockk verifications below.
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
    fun `a suggested command that also fails rethrows the original error`() {
        every { prefs.useAiSkillFallback } returns true
        every { autoSkill.execute(any(), any()) } throws RuntimeException("boom")
        every { advisor.suggestFallback(any(), any(), any(), any()) } returns AutoSkillCommand.parse("a1b2")
        every { autoSkill.executeCommand(any(), any(), any(), any()) } throws RuntimeException("worse")

        assertFailsWith<RuntimeException> { battle.performBattle() }

        verify(exactly = 0) { card.clickCommandCards(any(), any()) }
    }

    @Test
    fun `a disabled fallback never consults the advisor`() {
        every { prefs.useAiSkillFallback } returns false
        every { autoSkill.execute(any(), any()) } throws RuntimeException("boom")
        every { advisor.suggestFallback(any(), any(), any(), any()) } returns AutoSkillCommand.parse("a1b2")

        assertFailsWith<RuntimeException> { battle.performBattle() }

        verify(exactly = 0) { advisor.suggestFallback(any(), any(), any(), any()) }
        verify(exactly = 0) { autoSkill.executeCommand(any(), any(), any(), any()) }
    }
}
