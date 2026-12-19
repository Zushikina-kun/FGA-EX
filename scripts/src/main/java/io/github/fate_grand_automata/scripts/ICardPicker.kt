package io.github.fate_grand_automata.scripts

import io.github.fate_grand_automata.scripts.models.ParsedCard

interface ICardPicker {
    /**
     * Returns 0-based indices into [cards] for the 3 face cards to tap, or null to fall
     * back to the existing FaceCardPriority logic.
     * This is called from the script thread — implementations must be blocking.
     */
    fun pick(cards: List<ParsedCard>, npCards: Set<Int>, stage: Int, turn: Int): List<Int>?
}
