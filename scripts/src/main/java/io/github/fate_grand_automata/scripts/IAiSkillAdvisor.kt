package io.github.fate_grand_automata.scripts

import io.github.fate_grand_automata.scripts.models.AutoSkillCommand

interface IAiSkillAdvisor {
    /**
     * Called when AutoSkill.execute() throws or battle state is unexpected.
     * Returns a parsed [AutoSkillCommand] with a non-empty action list at [0, 0] to
     * execute instead, or null to skip skills and proceed to card selection.
     *
     * [availableSkills] lists the tokens usable this turn: cooldown-gated skill letters that are
     * off cooldown plus the always-usable NP tokens (4/5/6) and command spell (o), so an
     * "only use tokens from this list" instruction never narrows the grammar.
     * Must NEVER throw — return null on any error.
     */
    fun suggestFallback(
        stage: Int,
        turn: Int,
        deployedSlots: Int,
        errorDescription: String,
        servantNpTypes: Map<String, String> = emptyMap(),
        availableSkills: List<Char> = ('a'..'i') + ('j'..'l') + listOf('4', '5', '6', 'o'),
    ): AutoSkillCommand?
}
