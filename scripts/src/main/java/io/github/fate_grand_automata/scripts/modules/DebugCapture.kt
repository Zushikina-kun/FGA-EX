package io.github.fate_grand_automata.scripts.modules

import io.github.fate_grand_automata.IStorageProvider
import io.github.fate_grand_automata.scripts.IFgoAutomataApi
import io.github.fate_grand_automata.scripts.ScriptLog
import io.github.fate_grand_automata.scripts.models.NPUsage
import io.github.fate_grand_automata.scripts.models.ParsedCard
import io.github.fate_grand_automata.scripts.models.battle.BattleState
import io.github.lib_automata.Pattern
import io.github.lib_automata.ScreenshotManager
import io.github.lib_automata.dagger.ScriptScope
import javax.inject.Inject

/**
 * Debug Capture Mode: when enabled in Settings, every battle turn saves a color screenshot of
 * the battle screen plus a JSON sidecar holding the diagnostic data the script saw that turn —
 * NP gauge readings, planned NP usage, parsed command cards and the deployed servants.
 *
 * The screenshot is taken BEFORE the Attack tap, while the NP gauge bars are still visible, so
 * the gauge readings in the sidecar can be checked against the exact pixels that were sampled —
 * that is what makes it useful for NP gauge coordinate calibration. It comes from
 * [ScreenshotManager], so it is the cropped-and-scaled game-area image in the same coordinate
 * space the `npGaugeRegionA/B/C` regions are defined against — the saved PNG maps onto the
 * gauge regions directly, and the sidecar records its pixel size. Files land in the debug/
 * subfolder of the same storage root battle history uses (history/), so captures and the run
 * summaries stay co-located; wave/turn labels are 1-based to match the history's turn records.
 *
 * Captures are best-effort: every failure is logged as an auto-recovery and swallowed, because
 * debug capture must never stop a farming run. A turn whose pre-Attack screenshot failed is
 * skipped rather than saved with a post-Attack fallback — the gauge bars are gone by then, and
 * a screenshot that cannot be checked against the readings would defeat the feature's purpose.
 * While the pref is off, all entry points return before doing any work.
 */
@ScriptScope
class DebugCapture @Inject constructor(
    api: IFgoAutomataApi,
    private val screenshotManager: ScreenshotManager,
    private val npGaugeTracker: NpGaugeTracker,
    private val storageProvider: IStorageProvider,
    private val state: BattleState,
) : IFgoAutomataApi by api {
    /**
     * Screenshot of the battle screen captured before this turn's Attack tap, owned until
     * [captureTurn] hands it to storage. Null once consumed or when capture failed.
     */
    private var pendingScreenshot: Pattern? = null

    /** Gauge readings taken from the same battle screen as [pendingScreenshot]. */
    private var pendingNpGauges: Map<String, Int?>? = null

    /**
     * Captures the battle screen and reads the NP gauges on it, before the Attack tap clears
     * the gauge bars. No-op unless Debug Capture is enabled. Call once per turn, before
     * [Battle.clickAttack].
     */
    fun captureBattleScreen() {
        if (!prefs.debugCapture) {
            return
        }

        try {
            useColor {
                val screenshot = screenshotManager.getScreenshot().copy()

                closePending()
                pendingScreenshot = screenshot
            }
            pendingNpGauges = npGaugeTracker.readAll()
        } catch (e: Exception) {
            // Debug capture must never stop a farming run.
            messages.log(
                ScriptLog.AutoRecovered(
                    "Debug capture failed before the Attack tap on wave ${state.stage + 1} " +
                        "turn ${state.turn + 1}: ${e.message}; skipping this turn's capture",
                ),
            )
            closePending()
        }
    }

    /**
     * Saves this turn's debug capture: the pre-Attack screenshot plus a comprehensive sidecar
     * containing everything the script knew at decision time — gauges, cards, servants, enemy
     * state, targeting, AI decisions, session context, and app version. Called after the cards
     * are known but before they are clicked.
     */
    fun captureTurn(
        npUsage: NPUsage,
        cards: List<ParsedCard>,
        deployedServants: Map<String, String>,
        // Extended fields — all optional/nullable so callers don't break when not provided
        enemyHpFills: Map<String, Int?> = emptyMap(),
        enemyClasses: Map<String, String> = emptyMap(),
        chosenTarget: String? = null,
        isRaidMode: Boolean = false,
        fallbackActive: Boolean = false,
        skillsUsedThisTurn: List<String> = emptyList(),
        npTypes: Map<String, String> = emptyMap(),
        waveCount: Int = 0,
        runNumber: Int = 0,
        configName: String = "",
        useExFeatures: Boolean = false,
        useServantPriority: Boolean = false,
        aiPlannerOutput: String? = null,
        mainDpsSlot: String? = null,
    ) {
        if (!prefs.debugCapture) {
            return
        }

        try {
            val screenshot = pendingScreenshot
            val npGauges = pendingNpGauges
            if (screenshot == null || npGauges == null) {
                messages.log(
                    ScriptLog.AutoRecovered(
                        "No pre-Attack screenshot pending for wave ${state.stage + 1} " +
                            "turn ${state.turn + 1}; skipping this turn's debug capture",
                    ),
                )
                return
            }
            pendingScreenshot = null
            pendingNpGauges = null

            val ts = System.currentTimeMillis()
            val wave = state.stage + 1
            val turn = state.turn + 1

            screenshot.use {
                storageProvider.saveDebugCapture(
                    wave = wave,
                    turn = turn,
                    timestamp = ts,
                    screenshotPng = screenshot,
                    sidecarJson = buildSidecarJson(
                        wave = wave,
                        turn = turn,
                        timestamp = ts,
                        screenshotWidth = screenshot.width,
                        screenshotHeight = screenshot.height,
                        npGauges = npGauges,
                        npUsage = npUsage,
                        cards = cards,
                        deployedServants = deployedServants,
                        enemyHpFills = enemyHpFills,
                        enemyClasses = enemyClasses,
                        chosenTarget = chosenTarget,
                        isRaidMode = isRaidMode,
                        fallbackActive = fallbackActive,
                        skillsUsedThisTurn = skillsUsedThisTurn,
                        npTypes = npTypes,
                        waveCount = waveCount,
                        runNumber = runNumber,
                        configName = configName,
                        useExFeatures = useExFeatures,
                        useServantPriority = useServantPriority,
                        aiPlannerOutput = aiPlannerOutput,
                        mainDpsSlot = mainDpsSlot,
                    ),
                )
            }
        } catch (e: Exception) {
            // Debug capture must never stop a farming run.
            messages.log(
                ScriptLog.AutoRecovered(
                    "Debug capture failed on wave ${state.stage + 1} turn ${state.turn + 1}: " +
                        "${e.message}; continuing the turn",
                ),
            )
        } finally {
            closePending()
        }
    }

    /**
     * Releases an unconsumed pre-Attack screenshot. Called between runs and at script exit so
     * a turn aborted between [captureBattleScreen] and [captureTurn] cannot leak its native
     * image until component teardown.
     */
    fun discardPending() = closePending()

    /**
     * Hand-builds the sidecar JSON — the scripts module has no serialization dependency, and the
     * payload is small and fixed-shape. Keys and nesting are part of the calibration tooling
     * contract, so keep them exactly as documented on the feature.
     */
    private fun buildSidecarJson(
        wave: Int,
        turn: Int,
        timestamp: Long,
        screenshotWidth: Int,
        screenshotHeight: Int,
        npGauges: Map<String, Int?>,
        npUsage: NPUsage,
        cards: List<ParsedCard>,
        deployedServants: Map<String, String>,
        enemyHpFills: Map<String, Int?> = emptyMap(),
        enemyClasses: Map<String, String> = emptyMap(),
        chosenTarget: String? = null,
        isRaidMode: Boolean = false,
        fallbackActive: Boolean = false,
        skillsUsedThisTurn: List<String> = emptyList(),
        npTypes: Map<String, String> = emptyMap(),
        waveCount: Int = 0,
        runNumber: Int = 0,
        configName: String = "",
        useExFeatures: Boolean = false,
        useServantPriority: Boolean = false,
        aiPlannerOutput: String? = null,
        mainDpsSlot: String? = null,
    ): String = buildString {
        append("{\n")
        // --- Session context ---
        append("  \"appVersion\": ").append(jsonString(prefs.appVersion)).append(",\n")
        append("  \"runNumber\": ").append(runNumber).append(",\n")
        append("  \"configName\": ").append(jsonString(configName)).append(",\n")
        append("  \"useExFeatures\": ").append(useExFeatures).append(",\n")
        append("  \"useServantPriority\": ").append(useServantPriority).append(",\n")
        // --- Turn identity ---
        append("  \"wave\": ").append(wave).append(",\n")
        append("  \"waveCount\": ").append(waveCount).append(",\n")
        append("  \"turn\": ").append(turn).append(",\n")
        append("  \"timestamp\": ").append(timestamp).append(",\n")
        // --- Screenshot / device info ---
        append("  \"screenshotWidth\": ").append(screenshotWidth).append(",\n")
        append("  \"screenshotHeight\": ").append(screenshotHeight).append(",\n")
        // --- Servant state ---
        append("  \"deployedServants\": {")
        append(
            deployedServants.entries.joinToString(", ") { (slot, teamSlot) ->
                "${jsonString(slot)}: ${jsonString(teamSlot)}"
            },
        )
        append("},\n")
        append("  \"npTypes\": {")
        append(
            npTypes.entries.joinToString(", ") { (slot, type) ->
                "${jsonString(slot)}: ${jsonString(type)}"
            },
        )
        append("},\n")
        append("  \"mainDpsSlot\": ").append(if (mainDpsSlot != null) jsonString(mainDpsSlot) else "null").append(",\n")
        // --- NP gauges ---
        append("  \"npGauges\": {")
        append(
            npGauges.entries.joinToString(", ") { (slot, value) ->
                "${jsonString(slot)}: ${value ?: "null"}"
            },
        )
        append("},\n")
        // --- Enemy state ---
        append("  \"enemyHpFills\": {")
        append(
            enemyHpFills.entries.joinToString(", ") { (slot, value) ->
                "${jsonString(slot)}: ${value ?: "null"}"
            },
        )
        append("},\n")
        append("  \"enemyClasses\": {")
        append(
            enemyClasses.entries.joinToString(", ") { (slot, cls) ->
                "${jsonString(slot)}: ${jsonString(cls)}"
            },
        )
        append("},\n")
        append("  \"chosenTarget\": ").append(
            if (chosenTarget !=
                null
            ) {
                jsonString(chosenTarget)
            } else {
                "null"
            },
        ).append(",\n")
        // --- Battle flags ---
        append("  \"isRaidMode\": ").append(isRaidMode).append(",\n")
        append("  \"fallbackActive\": ").append(fallbackActive).append(",\n")
        // --- NP usage ---
        append("  \"npUsage\": {\"nps\": [")
        append(npUsage.nps.joinToString(", ") { jsonString(it.toString()) })
        append("], \"cardsBeforeNP\": ").append(npUsage.cardsBeforeNP).append("},\n")
        // --- Skills ---
        append("  \"skillsUsedThisTurn\": [")
        append(skillsUsedThisTurn.joinToString(", ") { jsonString(it) })
        append("],\n")
        // --- Face cards ---
        append("  \"cards\": [")
        append(
            cards.joinToString(", ") { card ->
                "{\"card\": ${jsonString(card.card.toString())}, " +
                    "\"type\": ${jsonString(card.type.name)}, " +
                    "\"affinity\": ${jsonString(card.affinity.name)}, " +
                    "\"servant\": ${jsonString(card.servant.name)}}"
            },
        )
        append("],\n")
        // --- AI planner output (EX on only) ---
        append("  \"aiPlannerOutput\": ").append(
            if (aiPlannerOutput !=
                null
            ) {
                jsonString(aiPlannerOutput)
            } else {
                "null"
            },
        ).append("\n")
        append("}\n")
    }

    private fun jsonString(value: String) = "\"" +
        value
            .replace("\\", "\\\\")
            .replace("\"", "\\\"") +
        "\""

    private fun closePending() {
        pendingScreenshot?.close()
        pendingScreenshot = null
        pendingNpGauges = null
    }
}
