package io.github.fate_grand_automata.calibration

import android.graphics.Rect
import io.github.fate_grand_automata.scripts.INpGaugeCalibration
import io.github.lib_automata.GameAreaManager
import io.github.lib_automata.Location
import io.github.lib_automata.Region
import io.github.lib_automata.Scale
import io.github.lib_automata.Size

/**
 * Android-side implementation of [INpGaugeCalibration].
 *
 * Converts the raw device-pixel NP gauge rectangles stored in [CalibrationData] into
 * script-space [Region]s (1440p, origin = top-left of the game area) using the same
 * [Scale] and [GameAreaManager] that [ScriptAreaTransforms] uses internally.
 *
 * Conversion formula (per coordinate axis):
 *   scriptCoord = (devicePixel - gameAreaOffset) / scriptToScreen
 *
 * where [Scale.scriptToScreen] = gameArea.width / scriptDimension.width (or height
 * equivalent), and [GameAreaManager.gameArea] carries the letterbox offset.
 *
 * Returns null from [calibratedRegion] when:
 * - [CalibrationData.deviceWidth] is 0 (uncalibrated)
 * - the slot index is out of range (only 0–2 are valid)
 * - conversion produces a zero-area or off-screen region (defensive guard)
 *
 * Used only inside the [ScriptComponent] (ScriptScope); a new instance is created for
 * each automation run so stale calibration data is never cached across runs.
 */
class NpGaugeCalibrationImpl(
    private val data: CalibrationData?,
    private val scale: Scale,
    private val gameAreaManager: GameAreaManager,
) : INpGaugeCalibration {

    /** Lazily computed calibrated regions; null entries mean "use fallback". */
    private val regions: Array<Region?> by lazy { buildRegions() }

    private fun buildRegions(): Array<Region?> {
        val d = data ?: return arrayOfNulls(3)
        if (d.deviceWidth <= 0) return arrayOfNulls(3)

        val s2s = scale.scriptToScreen // e.g. 0.5 on a 1440p device (2560→1440 script)
        if (s2s <= 0.0) return arrayOfNulls(3)

        val offsetX = gameAreaManager.gameArea.x
        val offsetY = gameAreaManager.gameArea.y

        fun Rect.toScriptRegion(): Region? {
            val left = ((left - offsetX) / s2s).toInt()
            val top = ((top - offsetY) / s2s).toInt()
            val right = ((right - offsetX) / s2s).toInt()
            val bottom = ((bottom - offsetY) / s2s).toInt()
            val w = right - left
            val h = bottom - top
            if (w <= 0 || h <= 0) return null
            return Region(Location(left, top), Size(w, h))
        }

        return arrayOf(
            d.npGaugeRegionA.toScriptRegion(),
            d.npGaugeRegionB.toScriptRegion(),
            d.npGaugeRegionC.toScriptRegion(),
        )
    }

    override fun calibratedRegion(slotIndex: Int): Region? {
        if (slotIndex !in 0..2) return null
        return regions[slotIndex]
    }
}
