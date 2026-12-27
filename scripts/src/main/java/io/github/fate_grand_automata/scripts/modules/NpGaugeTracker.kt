package io.github.fate_grand_automata.scripts.modules

import io.github.fate_grand_automata.scripts.IFgoAutomataApi
import io.github.fate_grand_automata.scripts.models.FieldSlot
import io.github.lib_automata.dagger.ScriptScope
import javax.inject.Inject

/**
 * Estimates NP gauge percentages for field slots A, B, C using brightness-threshold
 * pixel analysis of the NP gauge bar regions.
 *
 * The NP gauge bar fills left-to-right from 0% to 100%. We crop a thin horizontal
 * strip of the gauge region, threshold it to isolate bright (lit) pixels, then
 * count lit vs total pixels to estimate the fill percentage.
 *
 * Coordinates are defined in [BattleScreenLocations.npGaugeRegionA/B/C] and measured
 * from real device screenshots per docs/agents/coordinates.md.
 *
 * Returns null for any slot where reading fails (e.g. servant not deployed, region
 * outside screen bounds). The AI prompt uses null to mean "unknown" and falls back
 * to conservative decision-making.
 */
@ScriptScope
class NpGaugeTracker @Inject constructor(api: IFgoAutomataApi) : IFgoAutomataApi by api {

    companion object {
        /** Brightness threshold (0.0–1.0) above which a pixel is counted as "lit".
         *  The NP gauge gold/yellow color is significantly brighter than the dark background. */
        private const val BRIGHTNESS_THRESHOLD = 0.5
    }

    /**
     * Returns estimated NP gauge percentage (0–100) for the given field slot,
     * or null if reading is not possible.
     */
    fun readGauge(slot: FieldSlot): Int? = try {
        val region = when (slot) {
            FieldSlot.A -> locations.battle.npGaugeRegionA
            FieldSlot.B -> locations.battle.npGaugeRegionB
            FieldSlot.C -> locations.battle.npGaugeRegionC
            else -> return null
        }

        // Crop the gauge strip and threshold to isolate lit pixels.
        // isWhite() returns true when the thresholded image has any bright pixels —
        // but we need a percentage, so we sample N horizontal slices.
        val strip = region.getPattern("NP-GAUGE-${slot.name}")

        strip.use { strip ->
            // Sample 20 vertical slices across the gauge width to estimate fill.
            val slices = 20
            var litCount = 0
            val sliceWidth = region.width / slices.toDouble()

            for (i in 0 until slices) {
                val sliceX = (i * sliceWidth).toInt()
                val sliceRegion = io.github.lib_automata.Region(
                    sliceX,
                    0,
                    maxOf(1, sliceWidth.toInt()),
                    region.height,
                )
                val slicePattern = strip.crop(sliceRegion)
                val isLit = slicePattern.use { it.threshold(BRIGHTNESS_THRESHOLD) }.use { it.isWhite() }
                if (isLit) litCount++
            }

            (litCount * 100 / slices).coerceIn(0, 100)
        }
    } catch (e: Exception) {
        // Gauge region outside screen, servant not deployed, etc. — not an error.
        null
    }

    /**
     * Reads all three field slots and returns a map of slot name to percentage.
     * Always returns all three keys; value is null when unreadable.
     */
    fun readAll(): Map<String, Int?> = mapOf(
        "A" to readGauge(FieldSlot.A),
        "B" to readGauge(FieldSlot.B),
        "C" to readGauge(FieldSlot.C),
    )
}
