package io.github.fate_grand_automata.scripts.modules

import io.github.fate_grand_automata.scripts.IFgoAutomataApi
import io.github.fate_grand_automata.scripts.Images
import io.github.fate_grand_automata.scripts.models.EnemyTarget
import io.github.fate_grand_automata.scripts.models.FieldSlot
import io.github.fate_grand_automata.scripts.models.battle.BattleState
import io.github.lib_automata.dagger.ScriptScope
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds

@ScriptScope
class AutoChooseTarget @Inject constructor(
    api: IFgoAutomataApi,
    private val state: BattleState,
    private val enemyHpTracker: EnemyHpTracker,
) : IFgoAutomataApi by api {
    private fun isPriorityTarget(enemy: EnemyTarget): Boolean {
        val region = locations.battle.dangerRegion(enemy)

        val isDanger = images[Images.TargetDanger] in region
        val isServant = images[Images.TargetServant] in region

        return isDanger || isServant
    }

    private fun chooseTarget(enemy: EnemyTarget) {
        locations.battle.locate(enemy).click()

        0.5.seconds.wait()

        locations.battle.extraInfoWindowCloseClick.click()
    }

    /** Maps [EnemyTarget] to the [FieldSlot] that covers the same screen position. */
    private fun EnemyTarget.toFieldSlot(): FieldSlot = when (this) {
        EnemyTarget.A -> FieldSlot.A
        EnemyTarget.B -> FieldSlot.B
        EnemyTarget.C -> FieldSlot.C
    }

    fun choose() {
        // EX Features ON: use HP-based threat scoring to pick the highest-threat enemy.
        // Falls back to the rightmost Danger/Servant icon logic when all HP reads return null.
        // The EX-off path skips this block entirely and runs the same logic as upstream FGA.
        if (prefs.useExFeatures) {
            val hpFills: Map<FieldSlot, Int?> = try {
                enemyHpTracker.readAll()
            } catch (e: Exception) {
                emptyMap()
            }

            val hasAnyHpData = hpFills.any { it.value != null }

            if (hasAnyHpData) {
                val stage = state.stage
                // waveMultiplier: 1.0 for wave 1, 1.5 for wave 2, 2.0 for wave 3+
                val waveMultiplier = when {
                    stage <= 0 -> 1.0
                    stage == 1 -> 1.5
                    else -> 2.0
                }

                // dangerBonus: 1.3 when the Danger icon is detected on that enemy slot.
                val scores: Map<EnemyTarget, Double> = EnemyTarget.list.associate { enemy ->
                    val slot = enemy.toFieldSlot()
                    val hp = hpFills[slot] ?: 0
                    val dangerBonus = if (isPriorityTarget(enemy)) 1.3 else 1.0
                    enemy to (hp * waveMultiplier * dangerBonus)
                }

                val maxScore = scores.values.maxOrNull() ?: 0.0
                val tiedCandidates = scores.entries.filter { (_, score) ->
                    maxScore - score < 10.0 * waveMultiplier
                }

                // Tie-break: when scores are within margin, keep the rightmost-last Danger/Servant logic.
                val bestTarget = if (tiedCandidates.size > 1) {
                    // Among tied candidates prefer the one that is a priority target (rightmost last).
                    tiedCandidates
                        .lastOrNull { (enemy, _) -> isPriorityTarget(enemy) }
                        ?.key
                        ?: tiedCandidates.last().key
                } else {
                    tiedCandidates.firstOrNull()?.key
                        ?: EnemyTarget.list.last { scores[it] == maxScore }
                }

                if (bestTarget != null && state.chosenTarget != bestTarget) {
                    chooseTarget(bestTarget)
                }

                state.chosenTarget = bestTarget
                return
            }
            // All HP reads null — fall through to existing icon logic below.
        }

        // from my experience, most boss stages are ordered like(Servant 1)(Servant 2)(Servant 3),
        // where(Servant 3) is the most powerful one. see docs/ boss_stage.png
        // that's why the table is iterated backwards.

        val dangerTarget = EnemyTarget.list
            .lastOrNull { isPriorityTarget(it) }

        if (dangerTarget != null && state.chosenTarget != dangerTarget) {
            chooseTarget(dangerTarget)
        }

        state.chosenTarget = dangerTarget
    }
}
