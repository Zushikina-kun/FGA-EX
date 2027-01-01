package io.github.fate_grand_automata.scripts.modules

import io.github.fate_grand_automata.scripts.IFgoAutomataApi
import io.github.fate_grand_automata.scripts.enums.SpamEnum
import io.github.fate_grand_automata.scripts.models.FieldSlot
import io.github.fate_grand_automata.scripts.models.ServantTarget
import io.github.fate_grand_automata.scripts.models.SkillSpamConfig
import io.github.fate_grand_automata.scripts.models.SkillSpamTarget
import io.github.fate_grand_automata.scripts.models.SpamConfigPerTeamSlot
import io.github.fate_grand_automata.scripts.models.battle.BattleState
import io.github.fate_grand_automata.scripts.models.skills
import io.github.lib_automata.dagger.ScriptScope
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds

@ScriptScope
class SkillSpam @Inject constructor(
    api: IFgoAutomataApi,
    private val servantTracker: ServantTracker,
    private val state: BattleState,
    private val spamConfig: SpamConfigPerTeamSlot,
    private val caster: Caster,
    private val skillCooldownTracker: SkillCooldownTracker,
    private val enemyHpTracker: EnemyHpTracker,
) : IFgoAutomataApi by api {
    companion object {
        val skillSpamDelay = 0.25.seconds
    }

    /**
     * Lazily-cached enemy HP fills for the current spam pass.
     * Computed once per [spamSkills] call and cleared afterwards to avoid stale reads
     * on the next turn. null = not yet read this pass.
     */
    private var cachedHpFills: Map<FieldSlot, Int?>? = null

    private fun enemyHpFills(): Map<FieldSlot, Int?> {
        val cached = cachedHpFills
        if (cached != null) return cached
        val fills = try {
            if (prefs.useExFeatures) enemyHpTracker.readAll() else emptyMap()
        } catch (e: Exception) {
            emptyMap()
        }
        cachedHpFills = fills
        return fills
    }

    fun spamSkills() {
        cachedHpFills = null // reset cache for this pass

        for (servantSlot in FieldSlot.list) {
            val skills = servantSlot.skills()
            val teamSlot = servantTracker.deployed[servantSlot] ?: continue
            val servantSpamConfig = spamConfig[teamSlot]

            servantSpamConfig.skills.forEachIndexed { skillIndex, skillSpamConfig ->
                if (canSpamWithHp(skillSpamConfig.spam) &&
                    (state.stage + 1) in skillSpamConfig.waves &&
                    (skillSpamConfig.turns.isEmpty() || (state.turn + 1) in skillSpamConfig.turns)
                ) {
                    val skill = skills[skillIndex]
                    val skillImage = servantTracker
                        .checkImages[teamSlot]
                        ?.skills
                        ?.getOrNull(skillIndex)

                    if (skillImage != null) {
                        // Some delay for skill icon to be loaded
                        skillSpamDelay.wait()

                        if (skillImage in locations.battle.imageRegion(skill)) {
                            // Skip if the AI planner or a prior spam cast already used this
                            // skill this turn — avoids a wasted tap and UI timing issues.
                            if (!skillCooldownTracker.isAvailable(
                                    skill.autoSkillCode,
                                    skillCooldownTracker.currentTurn,
                                )
                            ) {
                                return@forEachIndexed
                            }

                            val target = skillSpamConfig.determineTarget(servantSlot)

                            caster.castServantSkill(skill, target)

                            // Spam casts sit outside AutoSkill.executeCommand, so record them
                            // here to keep the cooldown availability list accurate — EX-only,
                            // for the same reason as the AutoSkill recording: the tracker's
                            // turn counter never advances when EX features are off, so a
                            // recorded skill would be suppressed for the rest of the run.
                            if (prefs.useExFeatures) {
                                skillCooldownTracker.recordSkillUsed(skill.autoSkillCode)
                            }
                        }
                    }
                }
            }
        }

        cachedHpFills = null // clear after pass
    }

    /**
     * Returns true when any enemy HP fill exceeds the configured threshold.
     * Only checked when EX features are on; always returns false on the EX-off path.
     * This is an ADDITIVE condition for [SpamEnum.Danger] — it supplements the existing
     * icon-detection logic, never replaces it.
     */
    private fun isDangerByHp(): Boolean {
        if (!prefs.useExFeatures) return false
        val threshold = try {
            prefs.dangerHpThreshold
        } catch (e: Exception) {
            60
        }
        return try {
            enemyHpFills().any { (_, fill) -> fill != null && fill > threshold }
        } catch (e: Exception) {
            false
        }
    }

    /**
     * Extends [Caster.canSpam] with the HP-threshold Danger condition (EX only).
     * EX-off path: delegates directly to [caster.canSpam] — no new code executes.
     * EX-on path: for [SpamEnum.Danger], also fires when any enemy HP fill > threshold.
     */
    private fun canSpamWithHp(spam: SpamEnum): Boolean {
        if (!prefs.useExFeatures) return caster.canSpam(spam)
        return caster.canSpam(spam) || (spam == SpamEnum.Danger && isDangerByHp())
    }

    private fun SkillSpamConfig.determineTarget(fieldSlot: FieldSlot) = when (target) {
        SkillSpamTarget.None -> null

        SkillSpamTarget.Self -> when (fieldSlot) {
            FieldSlot.A -> ServantTarget.A
            FieldSlot.B -> ServantTarget.B
            FieldSlot.C -> ServantTarget.C
        }

        SkillSpamTarget.Slot1 -> ServantTarget.A

        SkillSpamTarget.Slot2 -> ServantTarget.B

        SkillSpamTarget.Slot3 -> ServantTarget.C

        SkillSpamTarget.Left -> ServantTarget.Left

        SkillSpamTarget.Right -> ServantTarget.Right

        SkillSpamTarget.MainDps -> {
            // Resolve to the DPS field slot from servant priority at runtime.
            // Returns null (no-op target, same as None) when servant priority is not configured.
            try {
                if (prefs.useExFeatures) {
                    val waveIdx = state.stage
                    val priorityEnabled = prefs.selectedBattleConfig.useServantPriority
                        .getOrElse(waveIdx.coerceIn(prefs.selectedBattleConfig.useServantPriority.indices)) { false }
                    if (priorityEnabled) {
                        val topTeamSlot = prefs.selectedBattleConfig.servantPriority.atWave(waveIdx).firstOrNull()
                        if (topTeamSlot != null) {
                            when (
                                servantTracker.deployed.entries.firstOrNull { (_, team) ->
                                    team == topTeamSlot
                                }?.key
                            ) {
                                FieldSlot.A -> ServantTarget.A
                                FieldSlot.B -> ServantTarget.B
                                FieldSlot.C -> ServantTarget.C
                                else -> null
                            }
                        } else {
                            null
                        }
                    } else {
                        null
                    }
                } else {
                    null
                }
            } catch (e: Exception) {
                null
            }
        }
    }
}
