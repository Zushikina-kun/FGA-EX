package io.github.fate_grand_automata.llm

import io.github.fate_grand_automata.scripts.ICardPicker
import io.github.fate_grand_automata.scripts.models.ParsedCard
import timber.log.Timber

class AiCardPicker(private val llmClient: LlmClient) : ICardPicker {
    override fun pick(cards: List<ParsedCard>, npCards: Set<Int>, stage: Int, turn: Int): List<Int>? = try {
        val cardDescriptions =
            cards.mapIndexed { index, card ->
                "$index: type=${card.type.name} affinity=${card.affinity.name} servant=${card.servant}"
            }.joinToString(", ")
        val userPrompt =
            "Wave ${stage + 1}, Turn ${turn + 1}. Cards: [$cardDescriptions]." +
                " NP slots active: $npCards." +
                " Return a JSON array of exactly 3 card indices (0-4) to tap."
        val systemPrompt =
            "You are an FGO battle AI. Given 5 face cards with their type" +
                " (Buster/Arts/Quick), affinity (Weak/Resists/Normal), and servant slot," +
                " return a JSON array of exactly 3 card indices (0-based) to tap for" +
                " maximum damage. Output only the JSON array, e.g. [0,1,2]."
        val response = llmClient.complete(systemPrompt, userPrompt, maxTokens = 32)
        // Parse JSON array: expect something like [0,1,2]
        val trimmed =
            response.trim()
                .removePrefix("```json")
                .removePrefix("```")
                .removeSuffix("```")
                .trim()
        val jsonContent = trimmed.substringAfter('[').substringBefore(']')
        val indices = jsonContent.split(',').map { it.trim().toInt() }
        if (indices.size == 3 && indices.all { it in 0..4 }) indices else null
    } catch (e: Exception) {
        Timber.e(e, "AiCardPicker failed, falling back to priority")
        null
    }
}
