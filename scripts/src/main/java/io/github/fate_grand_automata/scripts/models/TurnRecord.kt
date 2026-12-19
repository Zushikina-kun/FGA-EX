package io.github.fate_grand_automata.scripts.models

/**
 * Captures what happened in a single battle turn for passive learning.
 *
 * Lives in `scripts/` as a pure JVM data class (no Android imports).
 * Collected by [Battle][io.github.fate_grand_automata.scripts.modules.Battle]
 * and persisted by BattleHistoryManager in `app/`.
 *
 * Fields omitted until they carry real signal:
 * - `skillsUsed` removed: was always `["ai_auto"]` or `[]`, not actual executed skill tokens.
 * - `completedCleanly` removed: was always `true`; no code path ever produced `false`.
 */
data class TurnRecord(
    val wave: Int,
    val turn: Int,
    val npsFired: List<String>,
    val cardsChosen: List<String>,
    val cardAffinities: List<String>,
)
