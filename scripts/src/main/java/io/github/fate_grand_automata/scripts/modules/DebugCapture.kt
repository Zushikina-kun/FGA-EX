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
     * Saves this turn's debug capture: the pre-Attack screenshot plus a sidecar built from the
     * gauge readings taken on that same screen, the turn's NP usage, the parsed cards and the
     * deployed servants. Called after the cards are known but before they are clicked. Skips
     * the turn when no pre-Attack screenshot is pending — there is no faithful fallback after
     * the Attack tap has replaced the battle screen.
     */
    fun captureTurn(npUsage: NPUsage, cards: List<ParsedCard>, deployedServants: Map<String, String>) {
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
    ): String = buildString {
        append("{\n")
        append("  \"wave\": ").append(wave).append(",\n")
        append("  \"turn\": ").append(turn).append(",\n")
        append("  \"timestamp\": ").append(timestamp).append(",\n")
        append("  \"screenshotWidth\": ").append(screenshotWidth).append(",\n")
        append("  \"screenshotHeight\": ").append(screenshotHeight).append(",\n")
        append("  \"npGauges\": {")
        append(
            npGauges.entries.joinToString(", ") { (slot, value) ->
                "${jsonString(slot)}: ${value ?: "null"}"
            },
        )
        append("},\n")
        append("  \"npUsage\": {\"nps\": [")
        append(npUsage.nps.joinToString(", ") { jsonString(it.toString()) })
        append("], \"cardsBeforeNP\": ").append(npUsage.cardsBeforeNP).append("},\n")
        append("  \"cards\": [")
        append(
            cards.joinToString(", ") { card ->
                "{\"card\": ${jsonString(card.card.toString())}, " +
                    "\"type\": ${jsonString(card.type.name)}, " +
                    "\"affinity\": ${jsonString(card.affinity.name)}}"
            },
        )
        append("],\n")
        append("  \"deployedServants\": {")
        append(
            deployedServants.entries.joinToString(", ") { (slot, teamSlot) ->
                "${jsonString(slot)}: ${jsonString(teamSlot)}"
            },
        )
        append("}\n")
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
