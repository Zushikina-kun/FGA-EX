package io.github.fate_grand_automata.scripts

import io.github.fate_grand_automata.scripts.enums.EnemyClass
import io.github.fate_grand_automata.scripts.models.AutoSkillCommand
import io.github.fate_grand_automata.scripts.models.FieldSlot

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
     *
     * [mainDpsSlot] is the field slot of the main DPS servant for this wave (derived from
     * servant priority), or null when not configured. When non-null, the prompt directs ATK/NP
     * buffs at that slot.
     *
     * [enemyHpFills] maps each [FieldSlot] label ("A"/"B"/"C") to 0–100 HP fill percent,
     * or null per slot when unreadable. When all entries are null the HP context is omitted
     * from the prompt to avoid confusing the LLM with unknown data.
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
        /** Main DPS field slot for this wave, or null when not configured. */
        mainDpsSlot: FieldSlot? = null,
        /** Enemy HP fill per field slot (FieldSlot -> 0-100, null = unknown). */
        enemyHpFills: Map<FieldSlot, Int?> = emptyMap(),
        /** Detected enemy class per field slot (FieldSlot -> EnemyClass, null = unknown). */
        enemyClasses: Map<FieldSlot, EnemyClass?> = emptyMap(),
        /** Optional raid context prepended to the system prompt (EX-on, raid mode only). */
        raidHint: String? = null,
        /** Layer 1: summary of what happened last turn, or null on the first turn of a wave. */
        previousTurnSummary: String? = null,
        /** Layer 2: one-line summaries of each completed wave this run (oldest first, max 3). */
        waveHistory: List<String> = emptyList(),
        /** Layer 3: cross-run session performance summary from BattleHistoryManager, or null. */
        sessionContext: String? = null,
        /** Skills the preset cast this turn — AI must not re-cast these (they are on cooldown). */
        presetSkillsUsed: Set<String> = emptySet(),
        /** Available skill tokens not cast by the preset this turn — AI may cast any of these. */
        uncoveredSkills: List<Char> = emptyList(),
    ): AutoSkillCommand?
}
