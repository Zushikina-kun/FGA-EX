package io.github.fate_grand_automata.llm

import io.github.fate_grand_automata.scripts.ICardPicker
import io.github.fate_grand_automata.scripts.models.ParsedCard
import timber.log.Timber

class AiCardPicker(
    private val llmClient: LlmClient,
    private val knowledgeBase: FgoKnowledgeBase,
    private val servantNpTypes: Map<String, String> = emptyMap(),
) : ICardPicker {
    override fun pick(
        cards: List<ParsedCard>,
        npCards: Set<Int>,
        stage: Int,
        turn: Int,
        servantNpTypes: Map<String, String>,
    ): List<Int>? = try {
        // Per-turn slot -> NP type context wins; the constructor map is the per-run fallback.
        val npTypes = servantNpTypes.ifEmpty { this.servantNpTypes }
        val cardDescriptions =
            cards.mapIndexed { index, card ->
                "$index: type=${card.type.name} affinity=${card.affinity.name} " +
                    "servant=${card.servant.name}(${npTypes[card.servant.name] ?: "Unknown"}NP)"
            }.joinToString(", ")
        val isFinalWaveHint = if (stage >=
            2
        ) {
            "This is likely the final wave: prioritize Buster cards for maximum damage."
        } else {
            "This is an early wave: prioritize Arts cards to build NP gauge."
        }
        val userPrompt =
            "Wave ${stage + 1}, Turn ${turn + 1}. Cards: [$cardDescriptions]." +
                " NP slots active: $npCards." +
                " $isFinalWaveHint" +
                " Return a JSON array of exactly 3 card indices (0-4) to tap."
        val systemPrompt = knowledgeBase.buildCardPickerSystemPrompt()
        val response = llmClient.complete(systemPrompt, userPrompt, maxTokens = 32)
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
