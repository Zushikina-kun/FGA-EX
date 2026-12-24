package io.github.fate_grand_automata.scripts.modules

import io.github.fate_grand_automata.scripts.AiTurnPlannerHolder
import io.github.fate_grand_automata.scripts.IAiSkillAdvisor
import io.github.fate_grand_automata.scripts.IFgoAutomataApi
import io.github.fate_grand_automata.scripts.Images
import io.github.fate_grand_automata.scripts.ScriptLog
import io.github.fate_grand_automata.scripts.ScriptNotify
import io.github.fate_grand_automata.scripts.entrypoints.AutoBattle
import io.github.fate_grand_automata.scripts.models.AutoSkillAction
import io.github.fate_grand_automata.scripts.models.AutoSkillCommand
import io.github.fate_grand_automata.scripts.models.NPUsage
import io.github.fate_grand_automata.scripts.models.ParsedCard
import io.github.fate_grand_automata.scripts.models.Skill
import io.github.fate_grand_automata.scripts.models.TurnRecord
import io.github.fate_grand_automata.scripts.models.battle.BattleState
import io.github.fate_grand_automata.scripts.prefs.IBattleConfig
import io.github.fate_grand_automata.scripts.prefs.enrichNpDescription
import io.github.lib_automata.ScriptAbortException
import io.github.lib_automata.dagger.ScriptScope
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds

@ScriptScope
class Battle @Inject constructor(
    api: IFgoAutomataApi,
    private val servantTracker: ServantTracker,
    private val state: BattleState,
    private val battleConfig: IBattleConfig,
    private val autoSkill: AutoSkill,
    private val caster: Caster,
    private val card: Card,
    private val skillSpam: SkillSpam,
    private val shuffleChecker: ShuffleChecker,
    private val stageTracker: StageTracker,
    private val autoChooseTarget: AutoChooseTarget,
    private val aiSkillAdvisor: IAiSkillAdvisor,
    private val aiTurnPlannerHolder: AiTurnPlannerHolder,
    private val skillCooldownTracker: SkillCooldownTracker,
    private val npGaugeTracker: NpGaugeTracker,
) : IFgoAutomataApi by api {
    /** Consecutive turns the AI Auto Mode planner returned null; reset on the first success. */
    private var aiPlannerNullStreak = 0

    /** Consecutive Spam V2 turns where the planner returned null; reset on first success. */
    private var spamV2PlannerNullStreak = 0

    /**
     * Parsed [AutoSkillCommand] for a pending support-override script, or null when no override
     * is active. Set once per run in [resetState] so the parse cost is paid exactly once.
     */
    private var overrideCommand: AutoSkillCommand? = null

    /** Per-turn records accumulated during this run; reset each run in [resetState]. */
    private val _turnRecords: MutableList<TurnRecord> = mutableListOf()

    /** Immutable view of the turn records collected so far; consumed by BattleHistoryManager at run end. */
    val turnRecords: List<TurnRecord> get() = _turnRecords

    private companion object {
        /** Streak length after which the planner-unavailable notify fires once per streak. */
        const val AI_PLANNER_NULL_NOTIFY_THRESHOLD = 3
    }

    init {
        prefs.stopAfterThisRun = false
        state.markStartTime()

        resetState()

        // Seed stage/turn counters on the very first run so the script starts at the
        // configured wave and turn. The flag inside applyStartOffset ensures this only
        // fires once even if init is never called again.
        if (state.runs == 0) {
            state.applyStartOffset(battleConfig.startWave, battleConfig.startTurn)
            // Note: SkillCooldownTracker starts empty on the first run. When startWave > 0, skills used in
            // the skipped waves are not reflected — the AI may suggest skills that would have been on cooldown.
        }
    }

    fun resetState() {
        // Cooldown state belongs to a single battle run, not to the whole script session.
        skillCooldownTracker.reset()

        // Clear per-turn records for the new run.
        _turnRecords.clear()

        // Reset Spam V2 planner null streak for the new run.
        spamV2PlannerNullStreak = 0

        // Don't increment no. of runs if we're just clicking on quest again and again
        // This can happen due to lags introduced during some events
        if (state.stage != -1) {
            state.nextRun()

            servantTracker.nextRun()

            prefs.updateCompletedRuns(state.runs)
        }

        // Clear any override set when the preferred support servant was found in the previous run,
        // but capture and parse it first so performBattle() can use it this run.
        overrideCommand = prefs.pendingScriptOverride?.let { AutoSkillCommand.parse(it) }
        prefs.pendingScriptOverride = null

        if (prefs.stopAfterThisRun) {
            prefs.stopAfterThisRun = false
            throw AutoBattle.BattleExitException(AutoBattle.ExitReason.StopAfterThisRun)
        }

        if (prefs.selectedServerConfigPref.shouldLimitRuns && state.runs >= prefs.selectedServerConfigPref.limitRuns) {
            throw AutoBattle.BattleExitException(AutoBattle.ExitReason.LimitRuns(state.runs))
        }
    }

    fun isIdle() = images[Images.BattleScreen] in locations.battle.screenCheckRegion

    fun clickAttack(): List<ParsedCard> {
        locations.battle.attackClick.click()

        // Wait for Attack button to disappear
        locations.battle.screenCheckRegion.waitVanish(images[Images.BattleScreen], 5.seconds)

        prefs.waitBeforeCards.wait()

        return card.readCommandCards()
    }

    private fun clickAttackWithoutRead() {
        locations.battle.attackClick.click()

        // Wait for Attack button to disappear
        locations.battle.screenCheckRegion.waitVanish(images[Images.BattleScreen], 5.seconds)

        prefs.waitBeforeCards.wait()
    }

    /**
     * Executes one battle turn. Decision priority — the preset command string is
     * authoritative; AI features only assist:
     *
     * 1. **AI Auto Mode** (`useAiAutoMode` + planner): the LLM turn planner replaces the
     *    preset command string entirely. If the planner keeps returning null, the preset
     *    takes back over so an LLM outage cannot disable skills for the whole run
     *    (see `aiPlannerNullStreak`).
     * 2. **Preset command string** (`autoSkill.execute` / support-override command): runs
     *    whenever AI Auto Mode is off (or its planner is unavailable). This is what the
     *    user configured, so it wins over every AI path below.
     * 3. **Spam V2**: only when the preset returned `NPUsage.none` for this turn — the AI
     *    fills in exactly the turns the preset does not cover, never overrides covered ones.
     * 4. **AI skill fallback**: only when preset execution threw an exception; the advisor
     *    suggests a recovery command for the same turn. When it cannot help either (or is
     *    disabled), the turn continues skill-less instead of stopping the run — unless
     *    `manualRecoveryOnScriptFailure` is set, which keeps the blocking dialog.
     * 5. **AI card picker**: runs after all skills and NPs are decided, inside
     *    `card.clickCommandCards`, to choose the face cards.
     */
    fun performBattle() {
        prefs.waitBeforeTurn.wait()

        onTurnStarted()

        if (battleConfig.addRaidTurnDelay) {
            battleConfig.raidTurnDelaySeconds.seconds.wait()
        }

        servantTracker.beginTurn()

        // When EX features are off, run the upstream FGA battle path: plain autoSkill.execute,
        // no AI, no cooldown tracking, no NP gauge reads, no turn record collection.
        if (!prefs.useExFeatures) {
            val npUsage = autoSkill.execute(state.stage, state.turn)
            skillSpam.spamSkills()
            val cards = clickAttack()
                .takeUnless { shouldShuffle(it, npUsage) }
                ?: shuffleCards()
            card.clickCommandCards(cards, npUsage)
            0.5.seconds.wait()
            return
        }

        // --- EX features path (useExFeatures == true) ---

        // Field-slot name -> enriched NP description (e.g. "Arjuna Alter (BusterNP)").
        // Keys are "A"/"B"/"C" = current field positions (3 on-field servants).
        // Used by the AI skill advisor for per-slot context.
        val servantNpTypes = servantTracker.deployed.entries.associate { (fieldSlot, teamSlot) ->
            fieldSlot.name to
                battleConfig.enrichNpDescription(fieldSlot.name, servantTracker.getNpCardType(teamSlot).name)
        }

        // Read NP gauge percentages. Returns null per slot when unreadable (gauge region
        // outside screen, coordinates not yet verified for this device, etc.). The AI
        // uses null to mean "unknown" and falls back to conservative decision-making.
        val npGauges = npGaugeTracker.readAll()

        // Same map used by the AI turn planner — reuse servantNpTypes for consistency.
        val npTypes = servantNpTypes

        // Monotonic per-run turn index and cooldown-gated token list for this turn.
        val cooldownTurn = skillCooldownTracker.currentTurn
        val availableTokens = skillCooldownTracker.availableTokens()

        val npUsage: NPUsage = if (prefs.useAiAutoMode && aiTurnPlannerHolder.planner != null) {
            // AI Auto Mode: LLM decides skills each turn without a pre-written script.
            // Field-slot keys ("A"/"B"/"C") used throughout — matches AutoSkill grammar.
            val deployedMap = servantTracker.deployed.entries
                .associate { (slot, teamSlot) -> slot.name to teamSlot.name }
            val maxWaves = battleConfig.maxWaves
            val isFinalWave = state.stage >= maxWaves - 1
            val plannedCommand = aiTurnPlannerHolder.planner.planTurn(
                stage = state.stage,
                turn = state.turn,
                deployedServants = deployedMap,
                npCardTypes = npTypes,
                isFinalWave = isFinalWave,
                waveCount = maxWaves,
                availableSkills = availableTokens,
                npGauges = npGauges,
            )
            if (plannedCommand != null) {
                // Planner succeeded — reset the null-streak counter.
                aiPlannerNullStreak = 0
                try {
                    autoSkill.executeCommand(
                        plannedCommand.withoutOnCooldownSkills(),
                        0,
                        0,
                        cooldownTurn = cooldownTurn,
                    )
                } catch (e: Exception) {
                    // Stop/pause and battle-exit signals must still propagate — swallowing them
                    // would keep the battle running after the user asked it to stop.
                    if (e is ScriptAbortException || e is AutoBattle.BattleExitException) throw e

                    NPUsage.none
                }
            } else {
                // Planner returned null (every LLM provider failed or its output was unparseable):
                // fall back to the configured AutoSkill command string for this turn, matching the
                // IAiTurnPlanner contract, so a persistent outage cannot silently disable skills
                // and NPs for the whole run.
                aiPlannerNullStreak++
                if (aiPlannerNullStreak == AI_PLANNER_NULL_NOTIFY_THRESHOLD) {
                    messages.notify(ScriptNotify.AiPlannerUnavailable(aiPlannerNullStreak))
                }
                try {
                    autoSkill.execute(state.stage, state.turn)
                } catch (e: Exception) {
                    if (e is ScriptAbortException || e is AutoBattle.BattleExitException) throw e

                    NPUsage.none
                }
            }
        } else {
            val autoSkillResult = try {
                if (overrideCommand != null) {
                    autoSkill.executeCommand(overrideCommand!!, state.stage, state.turn, cooldownTurn)
                } else {
                    autoSkill.execute(state.stage, state.turn)
                }
            } catch (e: Exception) {
                // A fresh single-turn command string from the advisor is parsed and executed for
                // this turn, then the turn continues with the normal attack flow below. "0" parses
                // to a skill-less no-op turn, so it needs no special case.
                val fallbackNpUsage = if (prefs.useAiSkillFallback) {
                    // Defensive wrap: IAiSkillAdvisor contract says never throw, but guard anyway
                    // so an advisor exception doesn't displace the original error 'e'.
                    val suggestion = try {
                        aiSkillAdvisor.suggestFallback(
                            stage = state.stage,
                            turn = state.turn,
                            deployedSlots = servantTracker.deployed.size,
                            errorDescription = e.message ?: "unknown error",
                            servantNpTypes = servantNpTypes,
                            availableSkills = availableTokens,
                        )
                    } catch (advisorEx: Exception) {
                        if (advisorEx is ScriptAbortException ||
                            advisorEx is AutoBattle.BattleExitException
                        ) {
                            throw advisorEx
                        }
                        null
                    }
                    suggestion?.let { parsedCommand ->
                        try {
                            autoSkill.executeCommand(
                                parsedCommand.withoutOnCooldownSkills(),
                                0,
                                0,
                                cooldownTurn = cooldownTurn,
                            )
                        } catch (e: Exception) {
                            // The AI command failed too — fall through to the normal error handling,
                            // but never swallow stop/pause or battle-exit signals.
                            if (e is ScriptAbortException || e is AutoBattle.BattleExitException) throw e

                            null
                        }
                    }
                } else {
                    null
                }

                if (fallbackNpUsage == null) {
                    if (prefs.manualRecoveryOnScriptFailure) {
                        messages.notify(
                            ScriptNotify.ManualRecoveryNeeded(
                                "Unexpected battle state detected. Please recover manually.",
                            ),
                        )

                        throw e
                    }

                    // Silent auto-recovery: neither the preset command nor the AI fallback could
                    // run this turn's skills. Log it and continue the turn without skills — the
                    // face-card selection below still happens, so the run keeps progressing.
                    messages.log(
                        ScriptLog.AutoRecovered(
                            "AutoSkill failed on stage ${state.stage} turn ${state.turn}: " +
                                "${e.message}; continuing the turn without skills",
                        ),
                    )

                    NPUsage.none
                } else {
                    fallbackNpUsage
                }
            }

            // Spam V2: when the AutoSkill command string had no entry for this turn
            // (returned NPUsage.none) and the user opted in, hand the turn to the AI planner.
            if (prefs.useSpamV2 && autoSkillResult == NPUsage.none && aiTurnPlannerHolder.planner != null) {
                val deployedMap = servantTracker.deployed.entries
                    .associate { (slot, teamSlot) -> slot.name to teamSlot.name }
                val maxWaves = battleConfig.maxWaves
                val isFinalWave = state.stage >= maxWaves - 1
                val spamV2Planner = aiTurnPlannerHolder.planner
                val plannedCommand = try {
                    spamV2Planner.planTurn(
                        stage = state.stage,
                        turn = state.turn,
                        deployedServants = deployedMap,
                        npCardTypes = npTypes,
                        isFinalWave = isFinalWave,
                        waveCount = maxWaves,
                        availableSkills = availableTokens,
                        npGauges = npGauges,
                    )
                } catch (e: Exception) {
                    if (e is ScriptAbortException || e is AutoBattle.BattleExitException) throw e
                    null
                }
                if (plannedCommand != null) {
                    spamV2PlannerNullStreak = 0
                    try {
                        autoSkill.executeCommand(
                            plannedCommand.withoutOnCooldownSkills(),
                            0,
                            0,
                            cooldownTurn = cooldownTurn,
                        )
                    } catch (e: Exception) {
                        if (e is ScriptAbortException || e is AutoBattle.BattleExitException) throw e
                        NPUsage.none
                    }
                } else {
                    spamV2PlannerNullStreak++
                    if (spamV2PlannerNullStreak == AI_PLANNER_NULL_NOTIFY_THRESHOLD) {
                        messages.notify(ScriptNotify.SpamV2PlannerUnavailable(spamV2PlannerNullStreak))
                    }
                    NPUsage.none
                }
            } else {
                autoSkillResult
            }
        }
        skillSpam.spamSkills()

        // Always read the face cards — the G1 fast-path inside clickCommandCards handles
        // the 3-NP case using a single consistent spamNps snapshot, eliminating the race
        // condition that occurred when allSlotsCoveredByNps() and clickCommandCards both
        // evaluated spamNps independently (2-scripted + 1-spam NP could cause emptyList
        // to be passed into clickCommandCards, resulting in zero face cards tapped).
        val cards = clickAttack()
            .takeUnless { shouldShuffle(it, npUsage) }
            ?: shuffleCards()

        card.clickCommandCards(cards, npUsage)

        // Collect a TurnRecord for passive learning. Wrapped in try/catch so history
        // collection can NEVER break a farming run.
        try {
            val npsFired: List<String> = npUsage.nps.map { it.toString() }
            val cardsChosen: List<String> = cards.map { it.card.toString() }
            val cardAffinities: List<String> = cards.map { it.affinity.name }
            val skillsUsedThisTurn: List<String> = skillCooldownTracker.skillsUsedThisTurn().map { it.toString() }
            _turnRecords.add(
                TurnRecord(
                    wave = state.stage,
                    turn = state.turn,
                    npsFired = npsFired,
                    cardsChosen = cardsChosen,
                    cardAffinities = cardAffinities,
                    skillsUsed = skillsUsedThisTurn,
                ),
            )
        } catch (e: Exception) {
            // History collection must never stop a run.
        }

        0.5.seconds.wait()
    }

    /**
     * Drops skill-cast actions whose token the tracker still reports on cooldown, so commands
     * produced by the AI (turn planner or fallback advisor) never attempt casts the game would
     * reject. A rejected attempt would otherwise also be recorded as a fresh use and freeze the
     * token out of later suggestions. Non-skill actions (NP attacks, target changes, order
     * change) pass through untouched, and the same instance is returned when nothing is filtered.
     */
    private fun AutoSkillCommand.withoutOnCooldownSkills(): AutoSkillCommand {
        val turn = skillCooldownTracker.currentTurn
        val actions = this[0, 0]
        val filtered = actions.filterNot { action ->
            when (action) {
                is AutoSkillAction.ServantSkill ->
                    !skillCooldownTracker.isAvailable(action.skill.autoSkillCode, turn)

                is AutoSkillAction.MasterSkill ->
                    !skillCooldownTracker.isAvailable(action.skill.autoSkillCode, turn)

                else -> false
            }
        }
        return if (filtered.size == actions.size) this else AutoSkillCommand.of(listOf(listOf(filtered)))
    }

    private fun shouldShuffle(cards: List<ParsedCard>, npUsage: NPUsage): Boolean {
        // Not this wave
        if (state.stage != (battleConfig.shuffleCardsWave - 1)) {
            return false
        }

        // Already shuffled
        if (state.shuffled) {
            return false
        }

        return shuffleChecker.shouldShuffle(
            mode = battleConfig.shuffleCards,
            cards = cards,
            npUsage = npUsage,
        )
    }

    private fun shuffleCards(): List<ParsedCard> {
        locations.attack.backClick.click()

        caster.castMasterSkill(Skill.Master.C)
        // The shuffle consumes master skill C: record the cast so the availability list that the
        // AI prompt paths use stays accurate for the rest of the run.
        skillCooldownTracker.recordSkillUsed(Skill.Master.C.autoSkillCode)
        state.shuffled = true

        return clickAttack()
    }

    private fun onTurnStarted() = useSameSnapIn {
        // One monotonic index step per battle turn keeps cooldown math independent of how the
        // stage/turn counters jump across wave boundaries.
        skillCooldownTracker.nextTurn()

        stageTracker.checkCurrentStage()

        state.nextTurnWithOffset()

        if (battleConfig.autoChooseTarget) {
            autoChooseTarget.choose()
        }
    }
}
