package io.github.fate_grand_automata.scripts

import io.github.fate_grand_automata.scripts.enums.BraveChainEnum
import io.github.fate_grand_automata.scripts.models.FieldSlot
import io.github.fate_grand_automata.scripts.models.ParsedCard

interface ICardPicker {
    /**
     * Returns 0-based indices into [cards] for the 3 face cards to tap, or null to fall
     * back to the existing FaceCardPriority logic.
     * [servantNpTypes] maps team-slot names ("A".."F") to the servant's NP card type
     * ("Buster", "Arts", "Quick", "Unknown") for richer prompt context.
     * [isFinalWave]/[waveCount] carry the same wave position the AI turn planner receives
     * (derived from the battle config's wave count), so both AI components agree instead of
     * the picker guessing finality from the stage index.
     * [braveChainEnum] is the user's preferred chain mode — passed as a soft hint so the AI
     * can prefer that chain type when available, but it is not a hard constraint.
     * [enemyHpFills] maps each [FieldSlot] to 0–100 HP fill percent, or null per slot when
     * unreadable. When all entries are null the HP context is omitted from the prompt.
     * This is called from the script thread — implementations must be blocking.
     */
    fun pick(
        cards: List<ParsedCard>,
        npCards: Set<Int>,
        stage: Int,
        turn: Int,
        servantNpTypes: Map<String, String> = emptyMap(),
        isFinalWave: Boolean = false,
        waveCount: Int = 3,
        braveChainEnum: BraveChainEnum = BraveChainEnum.None,
        enemyHpFills: Map<FieldSlot, Int?> = emptyMap(),
    ): List<Int>?
}
