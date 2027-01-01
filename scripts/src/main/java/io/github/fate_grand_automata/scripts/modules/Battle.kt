package io.github.fate_grand_automata.scripts.modules

import io.github.fate_grand_automata.scripts.AiTurnPlannerHolder
import io.github.fate_grand_automata.scripts.IFgoAutomataApi
import io.github.fate_grand_automata.scripts.ISessionContext
import io.github.fate_grand_automata.scripts.ISessionHints
import io.github.fate_grand_automata.scripts.Images
import io.github.fate_grand_automata.scripts.ScriptLog
import io.github.fate_grand_automata.scripts.ScriptNotify
import io.github.fate_grand_automata.scripts.entrypoints.AutoBattle
import io.github.fate_grand_automata.scripts.enums.EnemyClass
import io.github.fate_grand_automata.scripts.models.AutoSkillAction
import io.github.fate_grand_automata.scripts.models.AutoSkillCommand
import io.github.fate_grand_automata.scripts.models.CommandCard
import io.github.fate_grand_automata.scripts.models.FieldSlot
import io.github.fate_grand_automata.scripts.models.NPUsage
import io.github.fate_grand_automata.scripts.models.ParsedCard
import io.github.fate_grand_automata.scripts.models.ServantTarget
import io.github.fate_grand_automata.scripts.models.Skill
import io.github.fate_grand_automata.scripts.models.TurnRecord
import io.github.fate_grand_automata.scripts.models.battle.BattleState
import io.github.fate_grand_automata.scripts.models.skills
import io.github.fate_grand_automata.scripts.prefs.IBattleConfig
import io.github.fate_grand_automata.scripts.prefs.enrichNpDescription
import io.github.lib_automata.ScriptAbortException
import io.github.lib_automata.dagger.ScriptScope
import javax.inject.Inject
import kotlin.time.Duration.Companion.milliseconds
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
    private val enemyHpTracker: EnemyHpTracker,
    private val enemyClassDetector: EnemyClassDetector,
    private val debugCapture: DebugCapture,
    private val raidDetector: RaidDetector,
    private val sessionContext: ISessionContext = object : ISessionContext {
        override val sessionSummary: String? get() = null
    },
    private val sessionHints: ISessionHints = object : ISessionHints {
        override fun recordHint(hint: String, configId: String?) = Unit
    },
    /**
     * The preset AutoSkillCommand for the current run. Injected directly so the EX-off fallback
     * can check whether any actions are configured without calling through the AutoSkill mock
     * (which may be a strict mock in tests). Defaults to an empty command so test call sites
     * that don't supply this argument continue to work.
     */
    private val presetSkillCommand: AutoSkillCommand = AutoSkillCommand.parse(""),
) : IFgoAutomataApi by api {
    /** Consecutive turns the AI Auto Mode planner returned null; reset on the first success. */
    private var aiPlannerNullStreak = 0

    /** True after the first EX-on-but-no-LLM-key warning fires this run; resets in [resetState]. */
    private var exNoKeyWarningFired = false

    // ── Memory Layer fields ───────────────────────────────────────────────────────────────

    /** Layer 1: summary string from the last completed turn, passed to the next turn's planTurn(). */
    private var lastTurnSummary: String? = null

    /** Layer 1: wave index when [lastTurnSummary] was produced; resets summary on wave change. */
    private var lastSummaryWave: Int = -1

    /** Layer 2: completed-wave summaries accumulated this run (one entry per cleared wave). */
    private val waveHistory: MutableList<String> = mutableListOf()

    /** Layer 2: turn index at which the current wave started (matches state.turn's -1 initial value). */
    private var waveStartTurn: Int = -1

    /** Layer 3: session-level performance summary, read once per run from [sessionContext]. */
    private var currentSessionSummary: String? = null
    // ── End memory layer fields ───────────────────────────────────────────────────────────

    /**
     * Parsed [AutoSkillCommand] for a pending support-override script, or null when no override
     * is active. Set once per run in [resetState] so the parse cost is paid exactly once.
     */
    private var overrideCommand: AutoSkillCommand? = null

    /** True once this run's support-override script (if any) has been consumed in performBattle. */
    private var overrideConsumed = false

    /** Per-turn records accumulated during this run; reset each run in [resetState]. */
    private val _turnRecords: MutableList<TurnRecord> = mutableListOf()

    /** Immutable view of the turn records collected so far; consumed by BattleHistoryManager at run end. */
    val turnRecords: List<TurnRecord> get() = _turnRecords

    private companion object {
        /** Streak length after which the planner-unavailable notify fires once per streak. */
        const val AI_PLANNER_NULL_NOTIFY_THRESHOLD = 3

        /** Fire the planner-unavailable notify again every this many turns after the threshold. */
        const val AI_PLANNER_NULL_NOTIFY_REPEAT = 10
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

        // Drop a debug-capture screenshot left pending by a turn that never reached its
        // save point (run aborted between the pre-Attack capture and the card read).
        debugCapture.discardPending()

        // Clear per-turn records for the new run.
        _turnRecords.clear()

        // Reset memory layer state for the new run.
        lastTurnSummary = null
        lastSummaryWave = -1
        waveHistory.clear()
        waveStartTurn = -1
        currentSessionSummary = null

        // Reset the EX-no-key warning so it fires once per run.
        exNoKeyWarningFired = false

        // Don't increment no. of runs if we're just clicking on quest again and again
        // This can happen due to lags introduced during some events
        if (state.stage != -1) {
            state.nextRun()

            servantTracker.nextRun()

            prefs.updateCompletedRuns(state.runs)
        }

        // Support-override script: NOT consumed here. resetState runs before this run's
        // support selection (both menu() and repeatQuest() reset first, select later), so a
        // pref parsed at this point always belonged to the PREVIOUS run's selection and could
        // go stale when the preferred support wasn't found this run. The pref is now consumed
        // at the first battle turn of the run (performBattle), after this run's support has
        // actually been chosen — see the EX-off branch there.
        overrideConsumed = false
        overrideCommand = null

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

        if (raidDetector.isRaidMode && battleConfig.raidModeMaxSpeed) {
            maxOf(prefs.waitBeforeCards, 300.milliseconds).wait()
        } else {
            prefs.waitBeforeCards.wait()
        }

        return card.readCommandCards()
    }

    private fun clickAttackWithoutRead() {
        locations.battle.attackClick.click()

        // Wait for Attack button to disappear
        locations.battle.screenCheckRegion.waitVanish(images[Images.BattleScreen], 5.seconds)

        if (raidDetector.isRaidMode && battleConfig.raidModeMaxSpeed) {
            maxOf(prefs.waitBeforeCards, 300.milliseconds).wait()
        } else {
            prefs.waitBeforeCards.wait()
        }
    }

    /**
     * Executes one battle turn.
     *
     * **EX Features OFF (default):** Pure upstream FGA. The preset command string runs
     * exactly as configured — `autoSkill.execute` → attack → face cards. No AI of any
     * kind runs. This path is a verbatim copy of upstream FGA's battle logic.
     *
     * **EX Features ON, AI Assist Mode (default):** the preset command string runs first and the
     * AI planner only gap-fills skills/NPs the preset did not cover; it can never remove or
     * reorder what the preset chose. With `useAiAssistMode = false`, the legacy EX-on behaviour
     * applies instead: the AI planner owns the whole turn and the preset is ignored. If the AI
     * planner is unavailable or returns null, that turn runs skill-less (NPs from the planner's
     * last result, face cards chosen by AI card picker).
     */
    fun performBattle() {
        raidDetector.detect()

        if (raidDetector.isRaidMode && battleConfig.raidModeMaxSpeed) {
            100.milliseconds.wait()
        } else {
            prefs.waitBeforeTurn.wait()
        }

        onTurnStarted()

        if (battleConfig.addRaidTurnDelay) {
            battleConfig.raidTurnDelaySeconds.seconds.wait()
        }

        servantTracker.beginTurn()

        // ── EX FEATURES OFF: verbatim upstream FGA ───────────────────────────────────────
        if (!prefs.useExFeatures) {
            // Consume the support-override script once per run, here — after this run's
            // support selection has actually happened — so the command always matches the
            // support that was picked for THIS run (resetState runs before selection, which
            // is why the old resetState-time parse lagged one run and could go stale when
            // the preferred support wasn't found). The parse is guarded so a typo'd override
            // string logs AutoRecovered and falls back to the preset command instead of
            // exiting mid-session with a blocking SkillCommandParseError dialog.
            if (!overrideConsumed) {
                overrideConsumed = true
                overrideCommand = try {
                    prefs.pendingScriptOverride?.let { AutoSkillCommand.parse(it) }
                } catch (e: Exception) {
                    if (e is ScriptAbortException || e is AutoBattle.BattleExitException) {
                        messages.log(
                            ScriptLog.AutoRecovered(
                                "Support override script failed to parse: ${e.message}; " +
                                    "using the normal command string for this run",
                            ),
                        )
                    }
                    null
                }
                prefs.pendingScriptOverride = null
            }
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

            // EX-off fallback: activated ONLY when no configured moves exist for this stage/turn.
            // Check the actual AutoSkill command (not presetSkillCommand which may be empty
            // when Hilt uses the default parameter). We use autoSkill directly since it holds
            // the parsed battleConfig.skillCommand. The fallback must NOT fire when the preset
            // already ran skills this turn — only when there are genuinely no moves configured.
            var fallbackActive = false
            val npUsageFinal = if (npUsage == NPUsage.none) {
                val safeStage = state.stage.coerceAtLeast(0)
                val safeTurn = state.turn.coerceAtLeast(0)
                // Check the override command first, then the actual AutoSkill command.
                // presetSkillCommand is kept only as a test-seam fallback when both are empty.
                val hasConfigured = overrideCommand?.get(safeStage, safeTurn)?.isNotEmpty() == true ||
                    autoSkill.hasActionsAt(safeStage, safeTurn) ||
                    presetSkillCommand[safeStage, safeTurn].isNotEmpty()
                if (!hasConfigured) {
                    fallbackActive = true
                    runExOffFallback(npUsage)
                } else {
                    npUsage
                }
            } else {
                npUsage
            }

            skillSpam.spamSkills()

            // Debug Capture: grab the battle screen while the NP gauge bars are still visible
            // and read the gauges on that same screen — both only when the pref is on, so the
            // EX-off path pays nothing for the feature while it stays disabled.
            debugCapture.captureBattleScreen()

            val cards = clickAttack()
                .takeUnless { shouldShuffle(it, npUsageFinal) }
                ?: shuffleCards()
            val skillsThisTurn = skillCooldownTracker.skillsUsedThisTurn().map { it.toString() }
            debugCapture.captureTurn(
                npUsage = npUsageFinal,
                cards = cards,
                deployedServants = servantTracker.deployed.entries
                    .associate { (slot, teamSlot) -> slot.name to teamSlot.name },
                fallbackActive = fallbackActive,
                isRaidMode = raidDetector.isRaidMode,
                skillsUsedThisTurn = skillsThisTurn,
                waveCount = battleConfig.maxWaves,
                runNumber = state.runs,
                configName = battleConfig.name,
                useExFeatures = false,
                useServantPriority = battleConfig.useServantPriority.isNotEmpty(),
            )
            card.clickCommandCards(cards, npUsageFinal, forceDpsPriority = fallbackActive)
            // Collect a TurnRecord — same try/catch as EX-on; cannot break a run.
            try {
                val npsFired: List<String> = npUsageFinal.nps.map { it.toString() }
                val cardsChosen: List<String> = cards.map { it.card.toString() }
                val cardAffinities: List<String> = cards.map { it.affinity.name }
                val skillsUsedThisTurn: List<String> = skillCooldownTracker.skillsUsedThisTurn().map { it.toString() }
                _turnRecords.add(
                    TurnRecord(
                        // 1-based, so a record cross-references its debug-capture sidecar
                        // (w{wave}_t{turn}_*.json) without an off-by-one.
                        wave = state.stage + 1,
                        turn = state.turn + 1,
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

        // ── EX FEATURES ON ───────────────────────────────────────────────────────────────
        // The whole EX-on turn body runs under the same recover-and-continue net as the
        // EX-off path: any unexpected exception is logged and the turn is abandoned for the
        // main loop to recover from, instead of surfacing a blocking BattleExit dialog that
        // halts an unattended farming session. Stop/pause and battle-exit signals still
        // propagate. Gauge readings themselves swallow their own exceptions and return null.
        try {
            // Warn once per run when EX is on but no LLM key was configured.
            if (aiTurnPlannerHolder.planner == null && !exNoKeyWarningFired) {
                messages.notify(ScriptNotify.ExFeaturesNoLlmKey)
                exNoKeyWarningFired = true
            }

            var lastPlannedCommand: String? = null // hoisted for debug capture

            // True when the assist branch activated the no-configured-moves fallback this turn.
            var assistFallbackActive = false

            val servantNpTypes = servantTracker.deployed.entries.associate { (fieldSlot, teamSlot) ->
                fieldSlot.name to
                    battleConfig.enrichNpDescription(fieldSlot.name, servantTracker.getNpCardType(teamSlot).name)
            }
            val npTypes = servantNpTypes

            // Read NP gauges BEFORE the planner and BEFORE clickAttack() — the gauge bars render
            // on the battle screen next to the servant portraits, not on the card selection
            // screen. Readings feed the AI prompt context and are logged for coordinate
            // verification only. They are deliberately NOT used to gate NP taps: the gauge
            // regions are still unverified per-device, and filtering NPs on bad readings can
            // silently drop charged NPs and stall the card screen (regression in 7.5/7.6,
            // reverted here).
            val npGauges = npGaugeTracker.readAll()
            messages.log(ScriptLog.NpGaugeReading(npGauges))

            // Read enemy HP fills BEFORE the planner so both the AI prompt and AutoChooseTarget
            // share the same frame. All reads are null-safe; null means unreadable this frame.
            val enemyHpFills: Map<FieldSlot, Int?> = try {
                enemyHpTracker.readAll()
            } catch (e: Exception) {
                emptyMap()
            }

            // Detect enemy classes BEFORE the planner so class labels appear in the prompt.
            // All detection is null-safe; null means undetectable (asset missing or no match).
            // EnemyClassDetector.detectAll() never throws.
            val enemyClasses: Map<FieldSlot, EnemyClass?> = try {
                enemyClassDetector.detectAll()
            } catch (e: Exception) {
                emptyMap()
            }

            // Determine main DPS field slot from servant priority when configured.
            // Returns null silently when servant priority is not set for this wave.
            val mainDpsSlot: FieldSlot? = try {
                val waveIdx = state.stage
                val priorityEnabled = battleConfig.useServantPriority
                    .getOrElse(waveIdx.coerceIn(battleConfig.useServantPriority.indices)) { false }
                if (priorityEnabled) {
                    val topTeamSlot = battleConfig.servantPriority.atWave(waveIdx).firstOrNull()
                    if (topTeamSlot != null) {
                        servantTracker.deployed.entries.firstOrNull { (_, team) -> team == topTeamSlot }?.key
                    } else {
                        null
                    }
                } else {
                    null
                }
            } catch (e: Exception) {
                null
            }

            // Layer 3: read session summary once on first turn of a run.
            if (currentSessionSummary == null && state.turn == 0 && state.stage == 0) {
                currentSessionSummary = try {
                    sessionContext.sessionSummary
                } catch (e: Exception) {
                    null
                }
            }

            // Layer 1: reset turn summary when wave changes.
            if (state.stage != lastSummaryWave) {
                lastTurnSummary = null
            }

            val finalNpUsage: NPUsage

            if (prefs.useAiAssistMode) {
                // ── AI-ASSIST MODE: preset runs first as the law, AI gap-fills ────────────
                // Consume the support-override script once per run, exactly as the EX-off
                // path does, so a per-support override chosen during support selection also
                // applies while EX + assist is on.
                if (!overrideConsumed) {
                    overrideConsumed = true
                    overrideCommand = try {
                        prefs.pendingScriptOverride?.let { AutoSkillCommand.parse(it) }
                    } catch (e: Exception) {
                        if (e is ScriptAbortException || e is AutoBattle.BattleExitException) {
                            messages.log(
                                ScriptLog.AutoRecovered(
                                    "Support override script failed to parse: ${e.message}; " +
                                        "using the normal command string for this run",
                                ),
                            )
                        }
                        null
                    }
                    prefs.pendingScriptOverride = null
                }

                // Step 1: run preset (or the support-override script); never skipped
                val presetNpUsage = try {
                    if (overrideCommand != null) {
                        autoSkill.executeCommand(overrideCommand!!, state.stage, state.turn, 0)
                    } else {
                        autoSkill.execute(state.stage, state.turn)
                    }
                } catch (e: Exception) {
                    if (e is ScriptAbortException || e is AutoBattle.BattleExitException) throw e
                    messages.log(
                        ScriptLog.AutoRecovered(
                            "Preset failed on stage ${state.stage} turn ${state.turn}: ${e.message}",
                        ),
                    )
                    NPUsage.none
                }
                val presetSkillsUsedSet: Set<String> =
                    skillCooldownTracker.skillsUsedThisTurn().map { it.toString() }.toSet()

                // Step 2: AI gap-fill (preset is law — AI can only ADD)
                val aiAdditions: NPUsage = runAiGapFill(
                    presetNpUsage = presetNpUsage,
                    presetSkillsUsed = presetSkillsUsedSet,
                    npTypes = npTypes,
                    npGauges = npGauges,
                    enemyHpFills = enemyHpFills,
                    enemyClasses = enemyClasses,
                    mainDpsSlot = mainDpsSlot,
                )
                lastPlannedCommand =
                    if (aiAdditions.nps.isNotEmpty() || presetSkillsUsedSet.isNotEmpty()) "assist" else null

                // Assist fallback: with no planner configured (no LLM key) and no configured
                // moves for this stage/turn, reuse the EX-off fallback so a battle that outlives
                // its preset turns cannot stall skill-less. When the planner exists, its
                // additions (or its clean null) already cover the turn.
                val presetBase: NPUsage = if (
                    presetNpUsage == NPUsage.none &&
                    aiAdditions.nps.isEmpty() &&
                    aiTurnPlannerHolder.planner == null
                ) {
                    val safeStage = state.stage.coerceAtLeast(0)
                    val safeTurn = state.turn.coerceAtLeast(0)
                    // Mirrors the EX-off branch's gate: autoSkill holds the parsed
                    // battleConfig.skillCommand, so hasActionsAt is the authoritative
                    // "preset has moves for this turn" check. presetSkillCommand stays only
                    // as the test seam for runs built with the empty constructor default.
                    val hasConfigured = overrideCommand?.get(safeStage, safeTurn)?.isNotEmpty() == true ||
                        autoSkill.hasActionsAt(safeStage, safeTurn) ||
                        presetSkillCommand[safeStage, safeTurn].isNotEmpty()
                    if (!hasConfigured) {
                        assistFallbackActive = true
                        runExOffFallback(presetNpUsage)
                    } else {
                        presetNpUsage
                    }
                } else {
                    presetNpUsage
                }

                // Step 3: merge — preset NPs + AI NP additions; preset cardsBeforeNP always wins
                finalNpUsage = mergeNpUsage(presetBase, aiAdditions)
            } else {
                // ── LEGACY EX-ON: AI owns the whole turn ─────────────────────────────────
                val cooldownTurn = skillCooldownTracker.currentTurn
                val availableTokens = skillCooldownTracker.availableTokens()

                val legacyNpUsage: NPUsage = if (aiTurnPlannerHolder.planner != null) {
                    val deployedMap = servantTracker.deployed.entries
                        .associate { (slot, teamSlot) -> slot.name to teamSlot.name }
                    val maxWaves = battleConfig.maxWaves
                    val isFinalWave = state.stage >= maxWaves - 1
                    val raidHint: String? = if (raidDetector.isRaidMode) {
                        "RAID MODE: This enemy has very high HP shared across all players. " +
                            "Use ALL Noble Phantasms and Buster face cards every turn without exception. " +
                            "Do not conserve batteries or cooldowns. " +
                            "Target enemy priority: largest remaining HP. " +
                            "Apply buffs to the main DPS servant first."
                    } else {
                        null
                    }

                    val plannedCommand = try {
                        aiTurnPlannerHolder.planner.planTurn(
                            stage = state.stage,
                            turn = state.turn,
                            deployedServants = deployedMap,
                            npCardTypes = npTypes,
                            isFinalWave = isFinalWave,
                            waveCount = maxWaves,
                            availableSkills = availableTokens,
                            npGauges = npGauges,
                            mainDpsSlot = mainDpsSlot,
                            enemyHpFills = enemyHpFills,
                            enemyClasses = enemyClasses,
                            raidHint = raidHint,
                            previousTurnSummary = lastTurnSummary,
                            waveHistory = waveHistory.takeLast(3),
                            sessionContext = currentSessionSummary,
                        )
                    } catch (e: Exception) {
                        if (e is ScriptAbortException || e is AutoBattle.BattleExitException) throw e
                        null
                    }

                    if (plannedCommand != null) {
                        lastPlannedCommand = "planned"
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
                        aiPlannerNullStreak++
                        if (aiPlannerNullStreak >= AI_PLANNER_NULL_NOTIFY_THRESHOLD &&
                            (aiPlannerNullStreak - AI_PLANNER_NULL_NOTIFY_THRESHOLD) % AI_PLANNER_NULL_NOTIFY_REPEAT ==
                            0
                        ) {
                            messages.notify(ScriptNotify.AiPlannerUnavailable(aiPlannerNullStreak))
                        }
                        NPUsage.none
                    }
                } else {
                    NPUsage.none
                }
                finalNpUsage = legacyNpUsage
            }

            skillSpam.spamSkills()

            // Debug Capture: same pre-Attack screenshot + same-screen gauge read as the EX-off
            // path. The gauges fed to the planner above were taken before skill spam, so they
            // are deliberately not reused here — capture pairs readings with pixels instead.
            debugCapture.captureBattleScreen()

            val cards = clickAttack()
                .takeUnless { shouldShuffle(it, finalNpUsage) }
                ?: shuffleCards()
            val skillsThisTurnEx = skillCooldownTracker.skillsUsedThisTurn().map { it.toString() }
            debugCapture.captureTurn(
                npUsage = finalNpUsage,
                cards = cards,
                deployedServants = servantTracker.deployed.entries
                    .associate { (slot, teamSlot) -> slot.name to teamSlot.name },
                enemyHpFills = enemyHpFills.entries.associate { (k, v) -> k.name to v },
                enemyClasses = enemyClasses.entries
                    .filter { it.value != null }
                    .associate { (k, v) -> k.name to v!!.name },
                chosenTarget = state.chosenTarget?.let { it::class.simpleName },
                isRaidMode = raidDetector.isRaidMode,
                fallbackActive = assistFallbackActive,
                skillsUsedThisTurn = skillsThisTurnEx,
                npTypes = npTypes.entries.associate { (k, v) -> k to v },
                waveCount = battleConfig.maxWaves,
                runNumber = state.runs,
                configName = battleConfig.name,
                useExFeatures = true,
                useServantPriority = battleConfig.useServantPriority.isNotEmpty(),
                aiPlannerOutput = lastPlannedCommand,
                mainDpsSlot = mainDpsSlot?.name,
            )
            card.clickCommandCards(cards, finalNpUsage, enemyHpFills, forceDpsPriority = assistFallbackActive)

            // Collect a TurnRecord for passive learning.
            try {
                val npsFired: List<String> = finalNpUsage.nps.map { it.toString() }
                val cardsChosen: List<String> = cards.map { it.card.toString() }
                val cardAffinities: List<String> = cards.map { it.affinity.name }
                val skillsUsedThisTurn: List<String> = skillCooldownTracker.skillsUsedThisTurn().map { it.toString() }
                _turnRecords.add(
                    TurnRecord(
                        // 1-based, so a record cross-references its debug-capture sidecar
                        // (w{wave}_t{turn}_*.json) without an off-by-one.
                        wave = state.stage + 1,
                        turn = state.turn + 1,
                        npsFired = npsFired,
                        cardsChosen = cardsChosen,
                        cardAffinities = cardAffinities,
                        skillsUsed = skillsUsedThisTurn,
                    ),
                )

                // Layer 1: build turn summary for injection into the NEXT turn's prompt.
                lastTurnSummary = buildTurnSummary(
                    wave = state.stage + 1,
                    turn = state.turn + 1,
                    npsFired = npsFired,
                    skillsUsed = skillsUsedThisTurn,
                    enemyHpFills = enemyHpFills,
                    chosenTarget = state.chosenTarget,
                    fallbackActive = assistFallbackActive,
                    cards = cards,
                )
                lastSummaryWave = state.stage
            } catch (e: Exception) {
                // History collection must never stop a run.
            }
        } catch (e: Exception) {
            if (e is ScriptAbortException || e is AutoBattle.BattleExitException) throw e

            messages.log(
                ScriptLog.AutoRecovered(
                    "EX turn failed on stage ${state.stage} turn ${state.turn}: " +
                        "${e.message}; continuing to the next turn",
                ),
            )
        }

        0.5.seconds.wait()
    }

    /**
     * EX-on AI-assist gap-fill. Runs AFTER the preset; preset is law.
     * Computes uncovered skills (available tokens not already cast by the preset),
     * calls planTurn() with preset context injected, executes any returned skills
     * that are still uncovered, and returns the AI's NP additions.
     * Any exception is caught — the preset result always stands.
     */
    private fun runAiGapFill(
        presetNpUsage: NPUsage,
        presetSkillsUsed: Set<String>,
        npTypes: Map<String, String>,
        npGauges: Map<String, Int?>,
        enemyHpFills: Map<FieldSlot, Int?>,
        enemyClasses: Map<FieldSlot, EnemyClass?>,
        mainDpsSlot: FieldSlot?,
    ): NPUsage {
        return try {
            val planner = aiTurnPlannerHolder.planner ?: return NPUsage.none

            val cooldownTurn = skillCooldownTracker.currentTurn
            val availableNow: List<Char> = skillCooldownTracker.availableTokens()
            // Uncovered = skill letters ('a'..'l') that are off cooldown and were NOT cast by
            // the preset this turn. The always-available NP/command-spell tokens ('4','5','6','o')
            // are excluded so the prompt's uncovered list names skills only.
            val uncovered: List<Char> = availableNow
                .filter { it in SkillCooldownTracker.SKILL_TOKENS }
                .filter { tok -> tok.toString() !in presetSkillsUsed }

            val deployedMap = servantTracker.deployed.entries
                .associate { (slot, teamSlot) -> slot.name to teamSlot.name }
            val maxWaves = battleConfig.maxWaves
            val isFinalWave = state.stage >= maxWaves - 1
            val raidHint: String? = if (raidDetector.isRaidMode) {
                "RAID MODE: Use ALL Noble Phantasms and Buster face cards every turn. Apply buffs to the main DPS servant first."
            } else {
                null
            }

            val plannedCommand = planner.planTurn(
                stage = state.stage,
                turn = state.turn,
                deployedServants = deployedMap,
                npCardTypes = npTypes,
                isFinalWave = isFinalWave,
                waveCount = maxWaves,
                availableSkills = availableNow,
                npGauges = npGauges,
                mainDpsSlot = mainDpsSlot,
                enemyHpFills = enemyHpFills,
                enemyClasses = enemyClasses,
                raidHint = raidHint,
                previousTurnSummary = lastTurnSummary,
                waveHistory = waveHistory.takeLast(3),
                sessionContext = currentSessionSummary,
                presetSkillsUsed = presetSkillsUsed,
                uncoveredSkills = uncovered,
            ) ?: return NPUsage.none

            // Filter the AI command: only execute skills that are uncovered (not cast by preset)
            // and still available on the cooldown tracker.
            val filteredCommand = run {
                val actions = plannedCommand.withoutOnCooldownSkills()[0, 0]
                val aiOnly = actions.filterNot { action ->
                    when (action) {
                        is AutoSkillAction.ServantSkill ->
                            action.skill.autoSkillCode.toString() in presetSkillsUsed

                        is AutoSkillAction.MasterSkill ->
                            action.skill.autoSkillCode.toString() in presetSkillsUsed

                        else -> false
                    }
                }
                if (aiOnly.size == actions.size) {
                    plannedCommand.withoutOnCooldownSkills()
                } else {
                    AutoSkillCommand.of(listOf(listOf(aiOnly)))
                }
            }

            // Execute AI-only skills
            try {
                autoSkill.executeCommand(filteredCommand, 0, 0, cooldownTurn = cooldownTurn)
            } catch (e: Exception) {
                if (e is ScriptAbortException || e is AutoBattle.BattleExitException) throw e
                NPUsage.none
            }
        } catch (e: Exception) {
            if (e is ScriptAbortException || e is AutoBattle.BattleExitException) throw e
            // AI gap-fill failed — preset result stands, no extra NPs
            NPUsage.none
        }
    }

    /**
     * Merges preset and AI NP usages. AI can ADD NPs but cannot change cardsBeforeNP.
     * Never produces duplicates. Preset's cardsBeforeNP always wins.
     */
    private fun mergeNpUsage(preset: NPUsage, aiAdditions: NPUsage): NPUsage {
        if (aiAdditions.nps.isEmpty()) return preset
        val merged = (preset.nps + aiAdditions.nps).toSet()
        return NPUsage(nps = merged, cardsBeforeNP = preset.cardsBeforeNP)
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
     * Builds a compact turn summary for Layer 1 (previous-turn context).
     * Returns null on any failure. Truncates to 200 chars.
     */
    private fun buildTurnSummary(
        wave: Int,
        turn: Int,
        npsFired: List<String>,
        skillsUsed: List<String>,
        enemyHpFills: Map<FieldSlot, Int?>,
        chosenTarget: Any?,
        fallbackActive: Boolean,
        cards: List<ParsedCard>,
    ): String? = try {
        buildString {
            append("Wave $wave Turn $turn:")
            if (npsFired.isNotEmpty()) append(" NPs=$npsFired")
            if (skillsUsed.isNotEmpty()) append(", skills=$skillsUsed")
            val validHp = enemyHpFills.filter { it.value != null }
            if (validHp.isNotEmpty()) {
                val hpStr = validHp.entries.joinToString(",") { (k, v) -> "${k.name}:$v%" }
                append(", enemy HP=[$hpStr]")
            }
            if (chosenTarget != null) append(", target=${chosenTarget::class.simpleName}")
            if (fallbackActive) append(", fallback=true")
            if (cards.isNotEmpty()) {
                val cardStr = cards.joinToString(",") { "${it.card::class.simpleName}(${it.affinity.name})" }
                append(", cards=[$cardStr]")
            }
        }.take(200)
    } catch (e: Exception) {
        null
    }

    /**
     * Layer 4: analyse this run's turn records for inefficiency patterns and persist the hints
     * immediately. Called at true end-of-run so hints are never lost if the user exits after a
     * single run. The call in [resetState] was removed in favour of this explicit call from
     * [AutoBattle.script]'s finally block alongside [BattleHistoryManager.save].
     */
    fun savePendingHints() {
        if (prefs.useExFeatures) {
            analyseAndRecordHints()
        }
    }

    /**
     * Layer 4: scans completed turn records for inefficiency patterns and writes hints via
     * [sessionHints]. Best-effort — any failure is silently ignored.
     */
    private fun analyseAndRecordHints() {
        try {
            if (_turnRecords.isEmpty()) return
            // Group by wave.
            val byWave = _turnRecords.groupBy { it.wave }
            for ((wave, records) in byWave) {
                val turnCount = records.size
                // Pattern: wave took 3+ turns and NP never fired.
                val npNeverFired = records.all { it.npsFired.isEmpty() }
                if (turnCount >= 3 && npNeverFired) {
                    sessionHints.recordHint(
                        "Wave $wave consistently takes $turnCount+ turns — consider saving DPS NP for wave $wave",
                        battleConfig.id,
                    )
                } else if (turnCount > 3) {
                    sessionHints.recordHint(
                        "Wave $wave took $turnCount turns — optimise buff order or NP timing for wave $wave",
                        battleConfig.id,
                    )
                }
            }
        } catch (e: Exception) {
            // Best-effort only.
        }
    }

    /**
     * EX-off fallback for turns where no AutoSkill moves are configured.
     * Spams all servant skills targeting the DPS (from servantPriority or FieldSlot.A as default).
     * Fires NPs for any servant at >= 90% gauge. Guards against infinite loops with a cast counter.
     * Never throws — all failures are caught and logged.
     */
    private fun runExOffFallback(currentNpUsage: NPUsage): NPUsage {
        messages.log(
            ScriptLog.AutoRecovered(
                "EX-off fallback activated for stage ${state.stage} turn ${state.turn}: " +
                    "no configured moves. Spamming skills to DPS; firing NPs at >= 90% gauge.",
            ),
        )

        // Determine DPS target slot from servant priority, fall back to FieldSlot.A.
        val dpsFieldSlot: FieldSlot = try {
            val waveIdx = state.stage
            val priorities = battleConfig.useServantPriority
            val priorityEnabled = if (priorities.isEmpty()) {
                false
            } else {
                priorities.getOrElse(waveIdx.coerceIn(0, priorities.lastIndex)) { false }
            }
            if (priorityEnabled) {
                val topTeamSlot = battleConfig.servantPriority.atWave(waveIdx).firstOrNull()
                if (topTeamSlot != null) {
                    servantTracker.deployed.entries.firstOrNull { (_, team) -> team == topTeamSlot }?.key
                        ?: FieldSlot.A
                } else {
                    FieldSlot.A
                }
            } else {
                FieldSlot.A
            }
        } catch (e: Exception) {
            FieldSlot.A
        }

        val dpsTarget: ServantTarget = when (dpsFieldSlot) {
            FieldSlot.A -> ServantTarget.A
            FieldSlot.B -> ServantTarget.B
            FieldSlot.C -> ServantTarget.C
        }

        // Spam all servant skills targeting the DPS (top priority slot).
        // - Targetable skills (batteries, ATK up, etc.) will fire at the DPS.
        // - Self-only skills auto-fire regardless of target passed — no harm done.
        // Using dpsTarget for all servants because: top priority slot = DPS,
        // and all support buffs/batteries should go to that servant.
        // Skills still on cooldown per the tracker are skipped without tapping to avoid
        // wasted taps and misclicks during the cooldown animation.
        var fallbackSkillAttempts = 0
        val maxFallbackSkillAttempts = 20
        for (servantSlot in FieldSlot.list) {
            for (skill in servantSlot.skills()) {
                if (fallbackSkillAttempts >= maxFallbackSkillAttempts) break
                // Skip skills the cooldown tracker knows are still on cooldown.
                if (!skillCooldownTracker.isAvailable(skill.autoSkillCode, skillCooldownTracker.currentTurn)) {
                    continue
                }
                try {
                    caster.castServantSkill(skill, dpsTarget)
                    // Only count a successful cast against the attempt budget and record it in
                    // the tracker (EX-only recording — the tracker's turn counter never
                    // advances when EX features are off). A throw before this line leaves the
                    // slot free for a future attempt and does not burn one of the 20 slots
                    // unnecessarily.
                    fallbackSkillAttempts++
                    if (prefs.useExFeatures) {
                        skillCooldownTracker.recordSkillUsed(
                            skill.autoSkillCode,
                            skillCooldownTracker.currentTurn,
                        )
                    }
                } catch (e: Exception) {
                    if (e is ScriptAbortException || e is AutoBattle.BattleExitException) throw e
                    messages.log(
                        ScriptLog.AutoRecovered(
                            "EX-off fallback: skill $skill cast failed: ${e.message}; skipping",
                        ),
                    )
                }
            }
            if (fallbackSkillAttempts >= maxFallbackSkillAttempts) break
        }

        // Build NP usage from gauges >= 90%.
        val npGauges = try {
            npGaugeTracker.readAll()
        } catch (e: Exception) {
            emptyMap()
        }
        val npsToFire = mutableSetOf<CommandCard.NP>()
        val slotToNp = mapOf(
            "A" to CommandCard.NP.A,
            "B" to CommandCard.NP.B,
            "C" to CommandCard.NP.C,
        )
        for ((slotName, gauge) in npGauges) {
            if (gauge != null && gauge >= 90) {
                slotToNp[slotName]?.let { npsToFire.add(it) }
            }
        }

        return if (npsToFire.isNotEmpty()) {
            NPUsage(nps = npsToFire, cardsBeforeNP = currentNpUsage.cardsBeforeNP)
        } else {
            currentNpUsage
        }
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

        // Layer 2: detect wave change and record a completed-wave summary before moving on.
        // `stageTracker.checkCurrentStage()` may increment `state.stage` AND reset `state.turn`
        // to -1 (via RunState.nextStage), so we capture BOTH the stage index AND the turn index
        // BEFORE the check to know when a wave has just been cleared and how many turns it took.
        val stageBefore = state.stage
        val turnBefore = state.turn
        stageTracker.checkCurrentStage()
        if (prefs.useExFeatures && state.stage != stageBefore && stageBefore >= 0) {
            // A wave was just cleared — build its summary from the records collected so far.
            // turnBefore is the last turn of the cleared wave (0-based); waveStartTurn is -1
            // at the start of each wave (mirrors the -1 that nextStage() resets turn to), so
            // the count is turnBefore - waveStartTurn (e.g. turns 0,1 → 1 - (-1) = 2).
            val turnsThisWave = turnBefore - waveStartTurn
            val npsThisWave = _turnRecords
                .filter { it.wave == stageBefore + 1 }
                .flatMap { it.npsFired }
                .distinct()
            val turnsToKill = if (turnsThisWave > 0) turnsThisWave else null
            val summary = buildString {
                append("Wave ${stageBefore + 1}: $turnsThisWave turn${if (turnsThisWave != 1) "s" else ""}")
                if (npsThisWave.isNotEmpty()) append(", NPs fired=$npsThisWave")
                if (turnsToKill != null) append(", enemy killed after $turnsToKill turn(s)")
            }.take(120) // keep wave summaries concise
            waveHistory.add(summary)
            // Reset to -1 so the next wave's formula (turn - waveStartTurn) starts from zero.
            waveStartTurn = -1
        }

        // nextTurnWithOffset is an EX addition (start-wave/start-turn seeding). When
        // startWave=0 and startTurn=0 (the defaults), it behaves identically to upstream's
        // nextTurn(). The divergence only matters when non-zero offsets are configured.
        state.nextTurnWithOffset()

        if (battleConfig.autoChooseTarget) {
            autoChooseTarget.choose()
        }
    }
}
