package io.github.fate_grand_automata.scripts

import io.github.fate_grand_automata.scripts.models.AutoSkillCommand

interface IAiTurnPlanner {
    /**
     * Called at the start of each battle turn INSTEAD of AutoSkill.execute().
     * Returns an AutoSkillCommand for this turn's skills (may be empty/no-op).
     * Returns null when the LLM chain fails or its output cannot be parsed; [Battle] then
     * falls back to the configured AutoSkill command string for that turn.
     * Must never throw.
     *
     * [availableSkills] lists the tokens usable this turn: cooldown-gated skill letters that are
     * off cooldown plus the always-usable NP tokens (4/5/6) and command spell (o), so an
     * "only use tokens from this list" instruction never narrows the grammar.
     */
    fun planTurn(
        stage: Int,
        turn: Int,
        deployedServants: Map<String, String>,
        npCardTypes: Map<String, String>,
        isFinalWave: Boolean,
        waveCount: Int,
        availableSkills: List<Char> = ('a'..'i') + ('j'..'l') + listOf('4', '5', '6', 'o'),
        /** NP gauge percentages per field slot ("A"/"B"/"C" -> 0-100, null = unknown). */
        npGauges: Map<String, Int?> = emptyMap(),
    ): AutoSkillCommand?
}
