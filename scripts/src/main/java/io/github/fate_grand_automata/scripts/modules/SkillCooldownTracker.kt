package io.github.fate_grand_automata.scripts.modules

import io.github.lib_automata.dagger.ScriptScope
import javax.inject.Inject

/**
 * Tracks per-turn skill usage so the AI advisor only suggests skills off cooldown.
 * Skill tokens a-i map to servant skills (a=A1, b=A2, c=A3, d=B1, e=B2, f=B3, g=C1, h=C2, i=C3).
 * j-l are master skills. All are tracked the same way.
 */
@ScriptScope
class SkillCooldownTracker @Inject constructor() {
    companion object {
        const val TYPICAL_COOLDOWN_MAX = 6
    }

    private val lastUsedTurn = mutableMapOf<Char, Int>()

    /** Record that [skillToken] was used on [turn] (0-indexed global turn counter). */
    fun recordSkillUsed(skillToken: Char, turn: Int) {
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

    /**
     * Returns all skill tokens (a-i, j-l) that are currently off cooldown on [currentTurn].
     * Uses [TYPICAL_COOLDOWN_MAX] for all skills.
     */
    fun availableSkills(currentTurn: Int): List<Char> =
        (('a'..'i') + ('j'..'l')).filter { isAvailable(it, currentTurn) }

    /** Reset all cooldown state. Call at the start of each new run. */
    fun reset() {
        lastUsedTurn.clear()
    }
}
