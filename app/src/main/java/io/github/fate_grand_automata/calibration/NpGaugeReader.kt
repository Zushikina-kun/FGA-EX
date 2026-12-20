package io.github.fate_grand_automata.calibration

// Option B calibration stubs. estimateNpGaugePercent() returns null
// until NP gauge coordinates are captured per docs/TODO-EX.md calibration checklist.

import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Reads NP gauge percentages for servant slots A, B, and C.
 *
 * Uses [CalibrationService] to obtain the current screen regions and to perform
 * the actual pixel reading. This class never throws; any failure returns null for
 * the affected slot.
 */
@Singleton
class NpGaugeReader
@Inject
constructor(private val calibrationService: CalibrationService) {
    /**
     * Returns a map of `"A"`, `"B"`, `"C"` to their current NP gauge percentages
     * (0–100), or null for each slot where the reading failed or is not yet
     * implemented.
     *
     * When the device is not yet calibrated all values are null.
     */
    fun readGauges(): Map<String, Int?> {
        val calibration = try {
            calibrationService.loadCalibration()
        } catch (e: Exception) {
            Timber.w(e, "NpGaugeReader: failed to load calibration")
            null
        }

        if (calibration == null) {
            return mapOf("A" to null, "B" to null, "C" to null)
        }

        fun readSlot(label: String, region: android.graphics.Rect): Int? = try {
            calibrationService.estimateNpGaugePercent(region)
        } catch (e: Exception) {
            Timber.w(e, "NpGaugeReader: failed to read NP gauge for slot $label")
            null
        }

        return mapOf(
            "A" to readSlot("A", calibration.npGaugeRegionA),
            "B" to readSlot("B", calibration.npGaugeRegionB),
            "C" to readSlot("C", calibration.npGaugeRegionC),
        )
    }
}
