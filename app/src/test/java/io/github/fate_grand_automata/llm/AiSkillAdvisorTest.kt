package io.github.fate_grand_automata.llm

import io.mockk.every
import io.mockk.mockk
import kotlin.test.Test
import kotlin.test.assertEquals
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
    fun `returns the trimmed command when the model output parses`() {
        val client = mockk<LlmClient>()
        every { client.complete(any(), any(), any()) } returns " a1b2 "
        val advisor = AiSkillAdvisor(client, knowledgeBase)

        assertEquals(
            "a1b2",
            advisor.suggestFallback(
                stage = 0,
                turn = 0,
                deployedSlots = 3,
                errorDescription = "boom",
            ),
        )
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
}
