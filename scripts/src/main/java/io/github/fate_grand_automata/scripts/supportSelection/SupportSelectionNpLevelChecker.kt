package io.github.fate_grand_automata.scripts.supportSelection

import io.github.fate_grand_automata.scripts.IFgoAutomataApi
import io.github.fate_grand_automata.scripts.prefs.ISupportPreferences
import io.github.lib_automata.dagger.ScriptScope
import javax.inject.Inject

/**
 * Reads the NP level badge (1–5) from a support servant card using OCR.
 *
 * The NP badge appears at the top-left of the servant portrait within the support card.
 * Position relative to SupportBounds.region: approximately x+19, y+12, 47×47px at 1440p.
 * Measured from the support list screenshot (1079×607, 16:9 device).
 */
@ScriptScope
class SupportSelectionNpLevelChecker @Inject constructor(
    private val supportPrefs: ISupportPreferences,
    private val api: IFgoAutomataApi,
) : IFgoAutomataApi by api {
    /**
     * NP level (1-5) of the servant shown in [bounds], or null when it could not be read.
     * Uses OCR on the NP badge region at the top-left of the servant portrait.
     * Returns null on any OCR failure — never throws.
     */
    fun detectNpLevel(bounds: SupportBounds): Int? {
        if (supportPrefs.preferMinNpLevel <= 0) return null
        return try {
            // NP badge is at top-left of the servant portrait within the card region.
            // Offset from card top-left: x+19, y+12, size 47×47 at 1440p.
            val npBadgeRegion = bounds.region.copy(
                x = bounds.region.x + 19,
                y = bounds.region.y + 12,
                width = 47,
                height = 47,
            )
            val text = npBadgeRegion.detectText(upscale = true).trim()
            // NP badge shows just the digit (1–5) or sometimes "NP1" etc.
            text.filter { it.isDigit() }.lastOrNull()?.digitToIntOrNull()
                ?.takeIf { it in 1..5 }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Whether the support entry in [bounds] stays selectable given the detected NP level and
     * [ISupportPreferences.preferMinNpLevel]. Entries whose detected level is below the
     * preference are skipped; a null level never filters an entry out.
     */
    fun check(bounds: SupportBounds): Boolean = passesMinNpLevel(detectNpLevel(bounds), supportPrefs.preferMinNpLevel)

    companion object {
        fun passesMinNpLevel(npLevel: Int?, preferMinNpLevel: Int): Boolean =
            npLevel == null || npLevel >= preferMinNpLevel
    }
}
