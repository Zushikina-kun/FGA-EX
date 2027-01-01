package io.github.fate_grand_automata.scripts.modules

import io.github.fate_grand_automata.scripts.IFgoAutomataApi
import io.github.fate_grand_automata.scripts.models.AutoSkillAction
import io.github.fate_grand_automata.scripts.models.AutoSkillCommand
import io.github.fate_grand_automata.scripts.models.NPUsage
import io.github.lib_automata.dagger.ScriptScope
import javax.inject.Inject

@ScriptScope
class AutoSkill @Inject constructor(
    api: IFgoAutomataApi,
    private val skillCommand: AutoSkillCommand,
    private val caster: Caster,
    private val skillCooldownTracker: SkillCooldownTracker,
) : IFgoAutomataApi by api {
    private fun act(action: AutoSkillAction) = when (action) {
        is AutoSkillAction.Atk -> {}
        is AutoSkillAction.ServantSkill -> caster.castServantSkill(action.skill, action.targets)
        is AutoSkillAction.MasterSkill -> caster.castMasterSkill(action.skill, action.target)
        is AutoSkillAction.CommandSpell -> caster.castCommandSpell(action.skill, action.target)
        is AutoSkillAction.TargetEnemy -> caster.selectEnemyTarget(action.enemy)
        is AutoSkillAction.OrderChange -> caster.orderChange(action)
    }

    fun execute(stage: Int, turn: Int): NPUsage = executeCommand(skillCommand, stage, turn)

    /**
     * Returns true when the configured skill command has at least one action for [stage]/[turn].
     * Used by Battle to decide whether the EX-off fallback should fire — the fallback must only
     * run on turns where the preset has no configured moves at all.
     */
    fun hasActionsAt(stage: Int, turn: Int): Boolean = skillCommand[stage, turn].isNotEmpty()

    /**
     * Executes [command] at [stage]/[turn]. [cooldownTurn] carries the cooldown tracker's
     * monotonic per-run turn index, because single-turn commands supplied by the AI are always
     * addressed at [0, 0]. Defaults to the tracker's current turn so preset-driven runs
     * (`execute`) attribute skills to the correct turn without extra plumbing.
     */
    fun executeCommand(
        command: AutoSkillCommand,
        stage: Int,
        turn: Int,
        cooldownTurn: Int = skillCooldownTracker.currentTurn,
    ): NPUsage {
        val commandList = command[stage, turn]
        var npUsage = NPUsage.none

        if (commandList.isNotEmpty()) {
            for (action in commandList) {
                if (action is AutoSkillAction.Atk) {
                    npUsage = action.toNPUsage()
                }
                act(action)

                // EX-only recording: with EX features off the tracker's turn counter never
                // advances (Battle.onTurnStarted gates nextTurn() on useExFeatures), so a
                // recorded skill would stay "on cooldown" for the whole run and suppress all
                // later preset/spam casts of it. Gating here keeps the EX-off path identical
                // to upstream FGA, which has no cooldown tracker at all.
                if (prefs.useExFeatures) {
                    when (action) {
                        is AutoSkillAction.ServantSkill -> skillCooldownTracker.recordSkillUsed(
                            action.skill.autoSkillCode,
                            cooldownTurn,
                        )

                        is AutoSkillAction.MasterSkill -> skillCooldownTracker.recordSkillUsed(
                            action.skill.autoSkillCode,
                            cooldownTurn,
                        )

                        else -> {}
                    }
                }
            }
        }

        return npUsage
    }
}
