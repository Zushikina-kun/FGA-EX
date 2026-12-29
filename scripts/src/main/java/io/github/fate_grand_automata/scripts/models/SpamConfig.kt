package io.github.fate_grand_automata.scripts.models

import io.github.fate_grand_automata.scripts.enums.SpamEnum
import kotlinx.serialization.Serializable

enum class SkillSpamTarget {
    None,
    Self,
    Slot1,
    Slot2,
    Slot3,
    Left,
    Right,

    /** Resolve to the main DPS field slot at runtime via servant priority. Falls back to null (no-op) when not configured. */
    MainDps,
}

@Serializable
data class SkillSpamConfig(
    val waves: Set<Int> = (1..3).toSet(),
    val spam: SpamEnum = SpamEnum.None,
    val target: SkillSpamTarget = SkillSpamTarget.None,
    /** When non-empty, spam is restricted to these 1-indexed turns within the wave. Empty = all turns. */
    val turns: Set<Int> = emptySet(),
)

@Serializable
data class NpSpamConfig(
    val waves: Set<Int> = (1..3).toSet(),
    val spam: SpamEnum = SpamEnum.None,
    /** When non-empty, spam is restricted to these 1-indexed turns within the wave. Empty = all turns. */
    val turns: Set<Int> = emptySet(),
)

@Serializable
data class ServantSpamConfig(
    val skills: List<SkillSpamConfig> = (1..3).map { SkillSpamConfig() },
    val np: NpSpamConfig = NpSpamConfig(),
)

class SpamConfigPerTeamSlot(private val config: List<ServantSpamConfig>) {
    operator fun get(teamSlot: TeamSlot): ServantSpamConfig = config
        .getOrElse(teamSlot.position - 1) { ServantSpamConfig() }
}
