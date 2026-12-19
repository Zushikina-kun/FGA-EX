package io.github.fate_grand_automata.llm

import io.github.fate_grand_automata.scripts.models.AutoSkillCommand
import io.mockk.every
import io.mockk.mockk
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class AiSkillAdvisorTest {
    private val knowledgeBase = mockk<FgoKnowledgeBase>(relaxed = true)

    @Test
    fun `returns null when no LLM provider is configured`() {
        val advisor = AiSkillAdvisor(LlmClient("", "", ""), knowledgeBase)

        assertNull(
            advisor.suggestFallback(
                stage = 0,
                turn = 0,
                deployedSlots = 3,
                errorDescription = "boom",
            ),
        )
    }

    @Test
    fun `returns a parsed command when the model output is a valid single-turn string`() {
        val client = mockk<LlmClient>()
        every { client.complete(any(), any(), any()) } returns " a1b2 "
        val advisor = AiSkillAdvisor(client, knowledgeBase)

        val result = advisor.suggestFallback(
            stage = 0,
            turn = 0,
            deployedSlots = 3,
            errorDescription = "boom",
        )

        assertNotNull(result)
        // The parsed command at [0,0] must be non-empty (a1, b2 actions).
        assert(result[0, 0].isNotEmpty())
    }

    @Test
    fun `returns null when the model output is not a valid command`() {
        val client = mockk<LlmClient>()
        every { client.complete(any(), any(), any()) } returns "not a skill command!!"
        val advisor = AiSkillAdvisor(client, knowledgeBase)

        assertNull(
            advisor.suggestFallback(
                stage = 0,
                turn = 0,
                deployedSlots = 3,
                errorDescription = "boom",
            ),
        )
    }

    @Test
    fun `returns null when the model output parses but has empty actions at index 0,0`() {
        // A wave-separator response like "1,#,a1b2" parses fine but has nothing at [0,0].
        val client = mockk<LlmClient>()
        every { client.complete(any(), any(), any()) } returns "1,#,a1b2"
        val advisor = AiSkillAdvisor(client, knowledgeBase)

        // "1,#,a1b2" splits on ",#," giving wave-0 = "1" (NP 1 action — non-empty) and
        // wave-1 = "a1b2". Actually wave-0 = "1" is a valid NP action. Let's use a true
        // empty-first-wave case with just a wave separator prefix.
        // ",#,a1b2" splits to ["", "a1b2"], so wave-0 turn-0 is empty list.
        every { client.complete(any(), any(), any()) } returns ",#,a1b2"

        assertNull(
            advisor.suggestFallback(
                stage = 0,
                turn = 0,
                deployedSlots = 3,
                errorDescription = "boom",
            ),
        )
    }

    @Test
    fun `the no-op skip command 0 returns a command whose action list is a NoOp Atk`() {
        val client = mockk<LlmClient>()
        every { client.complete(any(), any(), any()) } returns "0"
        val advisor = AiSkillAdvisor(client, knowledgeBase)

        val result = advisor.suggestFallback(
            stage = 0,
            turn = 0,
            deployedSlots = 3,
            errorDescription = "boom",
        )

        // "0" is SpecialCommand.NoOp which parses as AutoSkillAction.Atk.noOp() — non-empty.
        assertNotNull(result)
        assert(result[0, 0].isNotEmpty())
    }
}
