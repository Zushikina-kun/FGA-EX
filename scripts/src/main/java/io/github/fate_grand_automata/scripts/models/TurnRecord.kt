package io.github.fate_grand_automata.scripts.models

/**
 * Captures what happened in a single battle turn for passive learning.
 *
 * Lives in `scripts/` as a pure JVM data class (no Android imports).
 * Collected by [Battle][io.github.fate_grand_automata.scripts.modules.Battle]
 * and persisted by BattleHistoryManager in `app/`.
 *
 * [wave] and [turn] are 1-based, matching the debug-capture sidecar naming
 * (`w{wave}_t{turn}_*.json`) so a history record cross-references its capture directly.
 *
 * [skillsUsed] holds the token chars (as single-character strings, e.g. `["a", "d"]`) of every
 * servant/master skill cast during this turn, as recorded by [SkillCooldownTracker].
 *
 * Fields omitted until they carry real signal:
 * - `completedCleanly` removed: was always `true`; no code path ever produced `false`.
 */
data class TurnRecord(
    val wave: Int,
    val turn: Int,
    val npsFired: List<String>,
    val cardsChosen: List<String>,
    val cardAffinities: List<String>,
    val skillsUsed: List<String> = emptyList(),
)
