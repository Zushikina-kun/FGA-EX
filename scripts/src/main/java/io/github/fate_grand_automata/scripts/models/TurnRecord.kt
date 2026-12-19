package io.github.fate_grand_automata.scripts.models

/**
 * Captures what happened in a single battle turn for passive learning.
 *
 * Lives in `scripts/` as a pure JVM data class (no Android imports).
 * Collected by [Battle][io.github.fate_grand_automata.scripts.modules.Battle]
 * and persisted by BattleHistoryManager in `app/`.
 */
data class TurnRecord(
    val wave: Int,
    val turn: Int,
    val skillsUsed: List<String>,
    val npsFired: List<String>,
    val cardsChosen: List<String>,
    val cardAffinities: List<String>,
    val completedCleanly: Boolean,
)
