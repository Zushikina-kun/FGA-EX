package io.github.fate_grand_automata.llm

import io.github.fate_grand_automata.scripts.ICardPicker
import io.github.fate_grand_automata.scripts.enums.BraveChainEnum
import io.github.fate_grand_automata.scripts.models.ParsedCard
import timber.log.Timber

class AiCardPicker(
    private val llmClient: LlmClient,
    private val knowledgeBase: FgoKnowledgeBase,
    private val learningContext: String? = null,
) : ICardPicker {
    override fun pick(
        cards: List<ParsedCard>,
        npCards: Set<Int>,
        stage: Int,
        turn: Int,
        servantNpTypes: Map<String, String>,
        isFinalWave: Boolean,
        waveCount: Int,
        braveChainEnum: BraveChainEnum,
    ): List<Int>? = try {
        // Per-turn slot -> NP type context; the prompt renders "Unknown" for unmapped slots.
        val npTypes = servantNpTypes
        val cardDescriptions =
            cards.mapIndexed { index, card ->
                "$index: type=${card.type.name} affinity=${card.affinity.name} " +
                    "servant=${card.servant.name}(${npTypes[card.servant.name] ?: "Unknown"}NP)"
            }.joinToString(", ")
        // Wave position comes from the caller's maxWaves-derived flag — the same derivation the
        // AI turn planner uses — so 2-wave and 4+-wave quests get consistent guidance.
        val waveLabel = if (isFinalWave) "FINAL wave ($waveCount total)" else "early wave ($waveCount total)"
        val waveHint = if (isFinalWave) {
            "This is the final wave: prioritize Buster cards for maximum damage."
        } else {
            "This is an early wave: prioritize Arts cards to build NP gauge."
        }
        val userPromptBase =
            "Wave ${stage + 1} of $waveCount ($waveLabel), Turn ${turn + 1}. Cards: [$cardDescriptions]." +
                " NP slots active this turn: ${if (npCards.isEmpty()) {
                    "none"
                } else {
                    npCards.map {
                        ('A' + it).toString()
                    }.joinToString(", ")
                }}." +
                " $waveHint" +
                " User's preferred chain mode: ${braveChainEnum.name}. Prefer this chain type when available." +
                " Return a JSON array of exactly 3 card indices (0-4) to tap."
        val userPrompt = if (!learningContext.isNullOrBlank()) {
            "Learning context: $learningContext\n$userPromptBase"
        } else {
            userPromptBase
        }
        val systemPrompt = knowledgeBase.buildCardPickerSystemPrompt()
        val response = llmClient.complete(systemPrompt, userPrompt, maxTokens = 32, timeoutMs = 3000L)
        // Parse JSON array: expect something like [0,1,2]
        val trimmed =
            response.trim()
                .removePrefix("```json")
                .removePrefix("```")
                .removeSuffix("```")
                .trim()
        // Guard: if LLM returned prose with no brackets, return null cleanly
        if (!trimmed.contains('[') || !trimmed.contains(']')) return null
        val jsonContent = trimmed.substringAfter('[').substringBefore(']')
        val indices = jsonContent.split(',').mapNotNull { it.trim().toIntOrNull() }
        // Validate against actual cards size, not hardcoded 4
        if (indices.size == 3 && indices.all { it in 0 until cards.size }) indices else null
    } catch (e: Exception) {
        Timber.e(e, "AiCardPicker failed, falling back to priority")
        null
    }
}
