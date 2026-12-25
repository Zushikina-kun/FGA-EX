package io.github.fate_grand_automata.scripts.modules

import io.github.fate_grand_automata.scripts.AiTurnPlannerHolder
import io.github.fate_grand_automata.scripts.IFgoAutomataApi
import io.github.fate_grand_automata.scripts.Images
import io.github.fate_grand_automata.scripts.ScriptLog
import io.github.fate_grand_automata.scripts.ScriptNotify
import io.github.fate_grand_automata.scripts.entrypoints.AutoBattle
import io.github.fate_grand_automata.scripts.models.AutoSkillAction
import io.github.fate_grand_automata.scripts.models.AutoSkillCommand
import io.github.fate_grand_automata.scripts.models.CommandCard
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
    private val aiTurnPlannerHolder: AiTurnPlannerHolder,
    private val skillCooldownTracker: SkillCooldownTracker,
    private val npGaugeTracker: NpGaugeTracker,
) : IFgoAutomataApi by api {
    /** Consecutive turns the AI Auto Mode planner returned null; reset on the first success. */
    private var aiPlannerNullStreak = 0

    /** True after the first EX-on-but-no-LLM-key warning fires this run; resets in [resetState]. */
    private var exNoKeyWarningFired = false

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

        /** Fire the planner-unavailable notify again every this many turns after the threshold. */
        const val AI_PLANNER_NULL_NOTIFY_REPEAT = 10

        /** NPs with a gauge reading below this value are blocked from firing. */
        const val NP_GAUGE_FIRE_THRESHOLD = 100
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

        // Reset the EX-no-key warning so it fires once per run.
        exNoKeyWarningFired = false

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
     * Executes one battle turn.
     *
     * **EX Features OFF (default):** Pure upstream FGA. The preset command string runs
     * exactly as configured — `autoSkill.execute` → attack → face cards. No AI of any
     * kind runs. This path is a verbatim copy of upstream FGA's battle logic.
     *
     * **EX Features ON:** The AI planner owns the whole turn. The preset command string
     * is ignored entirely. If the AI planner is unavailable or returns null, that turn
     * runs skill-less (no skills fired, NPs from the planner's last result, face cards
     * chosen by AI card picker). The two systems never mix.
     */
    fun performBattle() {
        prefs.waitBeforeTurn.wait()

        onTurnStarted()

        if (battleConfig.addRaidTurnDelay) {
            battleConfig.raidTurnDelaySeconds.seconds.wait()
        }

        servantTracker.beginTurn()

        // ── EX FEATURES OFF: verbatim upstream FGA ───────────────────────────────────────
        if (!prefs.useExFeatures) {
            val npUsage = try {
                if (overrideCommand != null) {
                    autoSkill.executeCommand(overrideCommand!!, state.stage, state.turn, 0)
                } else {
                    autoSkill.execute(state.stage, state.turn)
                }
            } catch (e: Exception) {
                if (e is ScriptAbortException || e is AutoBattle.BattleExitException) throw e
                if (prefs.manualRecoveryOnScriptFailure) {
                    messages.notify(
                        ScriptNotify.ManualRecoveryNeeded(
                            "Unexpected battle state detected. Please recover manually.",
                        ),
                    )
                    throw e
                }
                messages.log(
                    ScriptLog.AutoRecovered(
                        "AutoSkill failed on stage ${state.stage} turn ${state.turn}: " +
                            "${e.message}; continuing the turn without skills",
                    ),
                )
                NPUsage.none
            }
            skillSpam.spamSkills()
            val cards = clickAttack()
                .takeUnless { shouldShuffle(it, npUsage) }
                ?: shuffleCards()
            card.clickCommandCards(cards, npUsage)
            // Collect a TurnRecord — same try/catch as EX-on; cannot break a run.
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
            return
        }
        // ── END UPSTREAM PATH ─────────────────────────────────────────────────────────────

        // ── EX FEATURES ON: AI owns the whole turn, preset is not consulted ──────────────
        // Warn once per run when EX is on but no LLM key was configured.
        if (aiTurnPlannerHolder.planner == null && !exNoKeyWarningFired) {
            messages.notify(ScriptNotify.ExFeaturesNoLlmKey)
            exNoKeyWarningFired = true
        }

        val servantNpTypes = servantTracker.deployed.entries.associate { (fieldSlot, teamSlot) ->
            fieldSlot.name to
                battleConfig.enrichNpDescription(fieldSlot.name, servantTracker.getNpCardType(teamSlot).name)
        }
        val npTypes = servantNpTypes
        val cooldownTurn = skillCooldownTracker.currentTurn
        val availableTokens = skillCooldownTracker.availableTokens()

        // npGauges is read after clickAttack() so it is taken from the stable card-selection
        // screen where gauge bars are fully rendered. We capture a placeholder here and fill
        // it after the attack button tap (Change 4).
        val npUsage: NPUsage = if (aiTurnPlannerHolder.planner != null) {
            val deployedMap = servantTracker.deployed.entries
                .associate { (slot, teamSlot) -> slot.name to teamSlot.name }
            val maxWaves = battleConfig.maxWaves
            val isFinalWave = state.stage >= maxWaves - 1
            val plannedCommand = try {
                aiTurnPlannerHolder.planner.planTurn(
                    stage = state.stage,
                    turn = state.turn,
                    deployedServants = deployedMap,
                    npCardTypes = npTypes,
                    isFinalWave = isFinalWave,
                    waveCount = maxWaves,
                    availableSkills = availableTokens,
                    // Gauges not yet read; pass empty map — planner uses null-means-unknown rule.
                    npGauges = emptyMap(),
                )
            } catch (e: Exception) {
                if (e is ScriptAbortException || e is AutoBattle.BattleExitException) throw e
                null
            }

            if (plannedCommand != null) {
                aiPlannerNullStreak = 0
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
                // AI returned nothing this turn — run skill-less, don't fall back to preset.
                aiPlannerNullStreak++
                if (aiPlannerNullStreak >= AI_PLANNER_NULL_NOTIFY_THRESHOLD &&
                    (aiPlannerNullStreak - AI_PLANNER_NULL_NOTIFY_THRESHOLD) % AI_PLANNER_NULL_NOTIFY_REPEAT == 0
                ) {
                    messages.notify(ScriptNotify.AiPlannerUnavailable(aiPlannerNullStreak))
                }
                NPUsage.none
            }
        } else {
            // No AI planner configured — run skill-less every turn.
            NPUsage.none
        }

        skillSpam.spamSkills()

        val cards = clickAttack()
            .takeUnless { shouldShuffle(it, npUsage) }
            ?: shuffleCards()

        // Read NP gauges here — after clickAttack() — so the card screen is fully stable.
        // Log gauge readings every turn so coordinate accuracy can be verified in logcat.
        // Filter by tag "FGA-EX" and look for "NP gauge:" lines. Values 0-100; null = unreadable.
        val npGauges = npGaugeTracker.readAll()
        messages.log(ScriptLog.NpGaugeReading(npGauges))

        // Apply gauge gate to the npUsage produced by the AI planner: filter out NPs for
        // servants whose gauge is non-null and below 100%. When gauge is null (unreadable),
        // the NP is kept (conservative — don't block what can't be measured).
        val gatedNpUsage = npUsage.filterUnchargedNps(npGauges)

        card.clickCommandCards(cards, gatedNpUsage)

        // Collect a TurnRecord for passive learning.
        try {
            val npsFired: List<String> = gatedNpUsage.nps.map { it.toString() }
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

    /**
     * Removes [AutoSkillAction.Atk] entries whose NP slots have a gauge reading that is
     * non-null AND below 100. When the gauge is null (unreadable), the NP is kept
     * (conservative: don't block what can't be measured).
     *
     * Mapping: [CommandCard.NP.A] → "A", [CommandCard.NP.B] → "B", [CommandCard.NP.C] → "C".
     * Returns the same instance when nothing is removed.
     */
    private fun AutoSkillCommand.filterUnchargedNps(npGauges: Map<String, Int?>): AutoSkillCommand {
        val actions = this[0, 0]
        val filtered = actions.map { action ->
            if (action !is AutoSkillAction.Atk) return@map action
            val chargedNps = action.nps.filter { np ->
                val key = when (np) {
                    CommandCard.NP.A -> "A"
                    CommandCard.NP.B -> "B"
                    CommandCard.NP.C -> "C"
                }
                val gauge = npGauges[key]
                // null = unreadable → keep; non-null < 100 → remove
                gauge == null || gauge >= NP_GAUGE_FIRE_THRESHOLD
            }.toSet()
            if (chargedNps.size == action.nps.size) action else action.copy(nps = chargedNps)
        }
        return if (filtered == actions) this else AutoSkillCommand.of(listOf(listOf(filtered)))
    }

    /**
     * Filters NPs from an [NPUsage] using gauge readings. Applied after [clickAttack] returns
     * when gauges are read from the stable card-selection screen.
     */
    private fun NPUsage.filterUnchargedNps(npGauges: Map<String, Int?>): NPUsage {
        val chargedNps = nps.filter { np ->
            val key = when (np) {
                CommandCard.NP.A -> "A"
                CommandCard.NP.B -> "B"
                CommandCard.NP.C -> "C"
            }
            val gauge = npGauges[key]
            // null = unreadable → keep; non-null < 100 → remove
            gauge == null || gauge >= NP_GAUGE_FIRE_THRESHOLD
        }.toSet()
        return if (chargedNps.size == nps.size) this else NPUsage(chargedNps, cardsBeforeNP)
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
        // Record the cast so the AI cooldown tracker stays accurate — EX-on only,
        // since the tracker is never read when EX features are off.
        if (prefs.useExFeatures) {
            skillCooldownTracker.recordSkillUsed(Skill.Master.C.autoSkillCode)
        }
        state.shuffled = true

        return clickAttack()
    }

    private fun onTurnStarted() = useSameSnapIn {
        // One monotonic index step per battle turn keeps cooldown math independent of how the
        // stage/turn counters jump across wave boundaries. EX-only feature; harmless when off.
        if (prefs.useExFeatures) {
            skillCooldownTracker.nextTurn()
        }

        stageTracker.checkCurrentStage()

        // nextTurnWithOffset is an EX addition (start-wave/start-turn seeding). When
        // startWave=0 and startTurn=0 (the defaults), it behaves identically to upstream's
        // nextTurn(). The divergence only matters when non-zero offsets are configured.
        state.nextTurnWithOffset()

        if (battleConfig.autoChooseTarget) {
            autoChooseTarget.choose()
        }
    }
}
