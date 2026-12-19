package io.github.fate_grand_automata.llm

import io.github.fate_grand_automata.scripts.IAiSkillAdvisor
import io.github.fate_grand_automata.scripts.models.AutoSkillCommand
import timber.log.Timber

class AiSkillAdvisor(
    private val llmClient: LlmClient,
    private val knowledgeBase: FgoKnowledgeBase,
    private val learningContext: String? = null,
) : IAiSkillAdvisor {
    override fun suggestFallback(
        stage: Int,
        turn: Int,
        deployedSlots: Int,
        errorDescription: String,
        servantNpTypes: Map<String, String>,
        availableSkills: List<Char>,
    ): AutoSkillCommand? = try {
        val systemPrompt = knowledgeBase.adaptiveRecoveryContext + "\n" + knowledgeBase.grammarSummary
        val npTypeContext = if (servantNpTypes.isNotEmpty()) {
            " Servant NP types: ${servantNpTypes.entries.joinToString(", ") { "Slot ${it.key}=${it.value} NP" }}."
        } else {
            ""
        }
        val userPromptBase = "Battle state: Wave ${stage + 1}, Turn ${turn + 1}, $deployedSlots servants on field. " +
            npTypeContext +
            "Error: '$errorDescription'. " +
            "Generate a SINGLE-TURN AutoSkill command string to best recover and continue. " +
            "Output ONLY the command string (e.g. 'a1b2' or '0' for skip skills). " +
            "Do NOT include wave or turn separators (no commas). " +
            " Available skill tokens this turn: $availableSkills. Skill letters outside this list are on cooldown; " +
            "NP tokens (4/5/6) and the command spell (o) are always usable. Only use tokens from this list."
        val userPrompt = if (!learningContext.isNullOrBlank()) {
            "Learning context: $learningContext\n$userPromptBase"
        } else {
            userPromptBase
        }
        val response = llmClient.complete(systemPrompt, userPrompt, maxTokens = 64)
        val trimmed = response.trim()
        val parsed = AutoSkillCommand.parse(trimmed)
        // Reject responses whose wave-0/turn-0 slice is empty: they would silently produce
        // a skill-less turn that is indistinguishable from a deliberate "0" skip.
        if (parsed[0, 0].isEmpty()) {
            Timber.w("AiSkillAdvisor: parsed command has empty action list at [0,0], treating as null")
            null
        } else {
            parsed
        }
    } catch (e: Exception) {
        Timber.e(e, "AiSkillAdvisor failed")
        null
    }
}
