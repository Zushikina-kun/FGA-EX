package io.github.fate_grand_automata.scripts

import io.github.fate_grand_automata.scripts.models.AutoSkillCommand

interface IAiTurnPlanner {
    /**
     * Called at the start of each battle turn INSTEAD of AutoSkill.execute().
     * Returns an AutoSkillCommand for this turn's skills (may be empty/no-op).
     * Returns null to fall back to the configured AutoSkill command string.
     * Must never throw.
     */
    fun planTurn(
        stage: Int,
        turn: Int,
        deployedServants: Map<String, String>, // FieldSlot.name ("A".."C") -> TeamSlot.name ("A".."F")
        npCardTypes: Map<String, String>, // TeamSlot.name -> CardTypeEnum name read by ServantTracker
        isFinalWave: Boolean,
        waveCount: Int,
    ): AutoSkillCommand?
}
