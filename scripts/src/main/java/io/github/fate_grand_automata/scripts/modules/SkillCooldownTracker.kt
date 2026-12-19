package io.github.fate_grand_automata.scripts.modules

import io.github.lib_automata.dagger.ScriptScope
import javax.inject.Inject

/**
 * Tracks per-turn skill usage so the AI advisor and turn planner only suggest skills off cooldown.
 * Skill tokens a-i map to servant skills (a=A1, b=A2, c=A3, d=B1, e=B2, f=B3, g=C1, h=C2, i=C3).
 * j-l are master skills. All are tracked the same way.
 *
 * Cooldown model: a single blanket cooldown ([TYPICAL_COOLDOWN_MAX]) is applied to every token
 * because the tracker has no per-skill cooldown data. Real FGO cooldowns vary per skill (roughly
 * five to nine turns depending on rank and upgrades), so short-cooldown skills are withheld a
 * little too long while long-cooldown ones may be re-offered slightly early. The constant
 * deliberately errs toward withholding: a wrongly withheld skill costs one skipped suggestion,
 * while a wrongly offered one becomes a failed cast attempt in the game.
 *
 * Turns are indexed by a monotonic per-run counter advanced once per battle turn via [nextTurn],
 * not derived from stage/turn: a wave boundary costs exactly one turn of cooldown and long waves
 * cannot produce colliding indices.
 */
@ScriptScope
class SkillCooldownTracker @Inject constructor() {
    companion object {
        const val TYPICAL_COOLDOWN_MAX = 8

        /** Cooldown-gated skill letters: servant skills a-i followed by master skills j-l. */
        val SKILL_TOKENS: List<Char> = ('a'..'i') + ('j'..'l')

        /** Tokens that are never cooldown-gated: NP cards 4/5/6 and the command spell o. */
        val ALWAYS_AVAILABLE_TOKENS: List<Char> = listOf('4', '5', '6', 'o')

        /** Full prompt token list: skill letters plus the always-available NP/command-spell tokens. */
        val ALL_TOKENS: List<Char> = SKILL_TOKENS + ALWAYS_AVAILABLE_TOKENS
    }

    private val lastUsedTurn = mutableMapOf<Char, Int>()
    private var turnCounter = 0

    /** Monotonic index of the battle turn currently being executed (0 before the first turn). */
    val currentTurn: Int get() = turnCounter

    /** Advance the per-run turn counter; call once per battle turn (Battle.onTurnStarted). */
    fun nextTurn(): Int = ++turnCounter

    /** Record that [skillToken] was used on [turn] (defaults to the current turn index). */
    fun recordSkillUsed(skillToken: Char, turn: Int = turnCounter) {
        lastUsedTurn[skillToken] = turn
    }

    /**
     * Returns true if [skillToken] is off cooldown on [currentTurn].
     * A skill used on turn T is available again on turn T + [cooldown].
     */
    fun isAvailable(skillToken: Char, currentTurn: Int, cooldown: Int = TYPICAL_COOLDOWN_MAX): Boolean {
        val usedOn = lastUsedTurn[skillToken] ?: return true
        return currentTurn - usedOn >= cooldown
    }

    /** Skill letters (a-l) that are off cooldown on [currentTurn]. */
    fun availableSkills(currentTurn: Int = this.currentTurn): List<Char> =
        SKILL_TOKENS.filter { isAvailable(it, currentTurn) }

    /**
     * Returns all skill tokens that were recorded as used during the current turn
     * (i.e. whose last-used turn matches [turnCounter]).
     */
    fun skillsUsedThisTurn(): List<Char> = lastUsedTurn.entries
        .filter { (_, usedOn) -> usedOn == turnCounter }
        .map { (token, _) -> token }

    /**
     * Prompt token list for this turn: cooldown-gated skill letters that are off cooldown plus the
     * always-usable NP (4/5/6) and command-spell (o) tokens. Including the non-gated tokens keeps an
     * "only use tokens from this list" instruction from narrowing the grammar the executor accepts.
     */
    fun availableTokens(currentTurn: Int = this.currentTurn): List<Char> =
        availableSkills(currentTurn) + ALWAYS_AVAILABLE_TOKENS

    /** Reset all cooldown state, including the per-run turn counter. Call at the start of each new run. */
    fun reset() {
        lastUsedTurn.clear()
        turnCounter = 0
    }
}
