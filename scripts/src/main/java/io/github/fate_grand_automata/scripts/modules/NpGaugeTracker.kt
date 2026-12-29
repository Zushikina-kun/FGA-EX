package io.github.fate_grand_automata.scripts.modules

import io.github.fate_grand_automata.scripts.IFgoAutomataApi
import io.github.fate_grand_automata.scripts.INpGaugeCalibration
import io.github.fate_grand_automata.scripts.NoCalibration
import io.github.fate_grand_automata.scripts.models.FieldSlot
import io.github.lib_automata.Region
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
 * **Two-path coordinate resolution:**
 * - **Primary path (calibrated):** when [INpGaugeCalibration] returns a non-null region
 *   for a slot, that region is used. The region was derived from [CalibrationData] saved
 *   during the calibration step and already converted to script space (1440p).
 * - **Fallback path (hardcoded):** when calibration data is absent or the calibration
 *   returns null, the coordinates from [BattleScreenLocations.npGaugeRegionA/B/C] are
 *   used. Those are measured reference coords at 1440p that [IScriptAreaTransforms]
 *   already anchors to the actual device via [xFromCenter].
 *
 * Returns null for any slot where reading fails (e.g. servant not deployed, region
 * outside screen bounds). The AI prompt uses null to mean "unknown" and falls back
 * to conservative decision-making.
 */
@ScriptScope
class NpGaugeTracker @Inject constructor(
    api: IFgoAutomataApi,
    private val calibration: INpGaugeCalibration = NoCalibration,
) : IFgoAutomataApi by api {

    companion object {
        /** Brightness threshold (0.0–1.0) above which a pixel is counted as "lit".
         *  The NP gauge gold/yellow color is significantly brighter than the dark background. */
        private const val BRIGHTNESS_THRESHOLD = 0.5
    }

    /**
     * Returns the scan region for [slot]: the calibrated region when available, otherwise
     * the hardcoded fallback from [BattleScreenLocations].
     */
    private fun regionFor(slot: FieldSlot): Region = when (slot) {
        FieldSlot.A -> calibration.calibratedRegion(0) ?: locations.battle.npGaugeRegionA
        FieldSlot.B -> calibration.calibratedRegion(1) ?: locations.battle.npGaugeRegionB
        FieldSlot.C -> calibration.calibratedRegion(2) ?: locations.battle.npGaugeRegionC
    }

    /**
     * Returns estimated NP gauge percentage (0–100) for the given field slot,
     * or null if reading is not possible.
     */
    fun readGauge(slot: FieldSlot): Int? = try {
        val region = regionFor(slot)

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
                val sliceRegion = Region(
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
