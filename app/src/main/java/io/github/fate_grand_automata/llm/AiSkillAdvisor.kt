package io.github.fate_grand_automata.llm

import io.github.fate_grand_automata.scripts.IAiSkillAdvisor
import io.github.fate_grand_automata.scripts.models.AutoSkillCommand
import timber.log.Timber

class AiSkillAdvisor(private val llmClient: LlmClient, private val knowledgeBase: FgoKnowledgeBase) : IAiSkillAdvisor {
    override fun suggestFallback(stage: Int, turn: Int, deployedSlots: Int, errorDescription: String): String? = try {
        val systemPrompt = knowledgeBase.adaptiveRecoveryContext + "\n" + knowledgeBase.grammarSummary
        val userPrompt = "Battle state: Wave ${stage + 1}, Turn ${turn + 1}, $deployedSlots servants on field. " +
            "Error: '$errorDescription'. " +
            "Generate a SINGLE-TURN AutoSkill command string to best recover and continue. " +
            "Output ONLY the command string (e.g. 'a1b2' or '0' for skip skills)."
        val response = llmClient.complete(systemPrompt, userPrompt, maxTokens = 64)
        val trimmed = response.trim()
        // Validate by trying to parse it
        AutoSkillCommand.parse(trimmed)
        trimmed
    } catch (e: Exception) {
        Timber.e(e, "AiSkillAdvisor failed")
        null
    }
}
