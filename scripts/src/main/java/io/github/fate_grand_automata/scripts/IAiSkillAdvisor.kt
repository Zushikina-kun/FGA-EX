package io.github.fate_grand_automata.scripts

interface IAiSkillAdvisor {
    /**
     * Called when AutoSkill.execute() throws or battle state is unexpected.
     * Returns a one-turn AutoSkill command string (e.g. "a1b2" or "0") to
     * execute instead, or null to skip skills and proceed to card selection.
     * Must NEVER throw — return null on any error.
     */
    fun suggestFallback(stage: Int, turn: Int, deployedSlots: Int, errorDescription: String): String?
}
