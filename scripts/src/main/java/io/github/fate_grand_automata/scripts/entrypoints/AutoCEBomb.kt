package io.github.fate_grand_automata.scripts.entrypoints

import io.github.fate_grand_automata.scripts.IFgoAutomataApi
import io.github.fate_grand_automata.scripts.Images
import io.github.fate_grand_automata.scripts.modules.ConnectionRetry
import io.github.lib_automata.EntryPoint
import io.github.lib_automata.ExitManager
import io.github.lib_automata.Location
import io.github.lib_automata.ScriptAbortException
import io.github.lib_automata.dagger.ScriptScope
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds

/**
 * CE bomb maker script.
 *
 * Start from the CE Enhancement screen with no CE selected. The CE picking screen must be
 * set to the smallest item size. The script will:
 * 1. Optionally configure sort (ascending by level) and filter (by fodder rarities) on the
 *    first pass, unless the skip flags are set.
 * 2. Select a target CE in the configured rarity from the grid.
 * 3. Auto-select fodder CEs, enable auto-fill, and confirm the enhancement.
 * 4. Repeat until no suitable target or fodder is found.
 *
 * NOTE: All screen coordinates are placeholder TODOs — calibrate with real device screenshots.
 */
@ScriptScope
class AutoCEBomb @Inject constructor(
    private val connectionRetry: ConnectionRetry,
    exitManager: ExitManager,
    api: IFgoAutomataApi,
) : EntryPoint(exitManager),
    IFgoAutomataApi by api {

    sealed class ExitReason {
        object NoFodderFound : ExitReason()
        object NoTargetFound : ExitReason()
        object Abort : ExitReason()

        /** Kept for backwards compatibility with ScriptManager. */
        object NoSuitableTargetCEFound : ExitReason()
    }

    class ExitException(val reason: ExitReason) : Exception()

    // ── state ─────────────────────────────────────────────────────────────────────────

    private var setupDone = false
    private var currentTargetCELocation: Location? = null

    // ── entry ─────────────────────────────────────────────────────────────────────────

    override fun script(): Nothing {
        try {
            if (!isEmptySlot()) {
                throw ExitException(ExitReason.NoTargetFound)
            }
            if (!prefs.ceBomb.skipSortSetup) configureSortOnFirstPass()
            if (!prefs.ceBomb.skipFilterSetup) configureFiltersOnFirstPass()
            loop()
        } catch (e: ExitException) {
            throw e
        } catch (e: ScriptAbortException) {
            throw ExitException(ExitReason.Abort)
        } catch (e: Exception) {
            throw ExitException(ExitReason.NoTargetFound)
        }
    }

    // ── main loop ─────────────────────────────────────────────────────────────────────

    private fun loop(): Nothing {
        while (true) {
            val actor = useSameSnapIn {
                screenMap.asSequence()
                    .filter { (check, _) -> check() }
                    .map { (_, act) -> act }
                    .firstOrNull()
            } ?: {
                // No screen matched — tap the enhance slot area and wait
                locations.ceBomb.ceEnhanceEmptySlotRegion.click()
                1.seconds.wait()
            }
            actor.invoke()
            0.5.seconds.wait()
        }
    }

    private val screenMap: Map<() -> Boolean, () -> Unit>
        get() = mapOf(
            { connectionRetry.needsToRetry() } to { connectionRetry.retry() },
            { isAutoFillToggleVisible() } to { enableAutoFill() },
            { isEnhanceConfirmVisible() } to { confirmEnhancement() },
            { isAutoSelectFodderVisible() } to { autoSelectFodder() },
            { isEmptySlot() && currentTargetCELocation == null } to { selectTargetCE() },
        )

    // ── setup ─────────────────────────────────────────────────────────────────────────

    /**
     * Opens the sort dialog and selects ascending-by-level order so the lowest-level CEs are
     * at the top. Runs once before the main loop. TODO: calibrate sort button coordinates.
     */
    private fun configureSortOnFirstPass() {
        if (setupDone) return
        locations.ceBomb.ceSortButtonLocation.click()
        1.seconds.wait()
        // Select "Sort by Level" then confirm
        locations.ceBomb.ceSortByLevelLocation.click()
        0.5.seconds.wait()
        // Tap Sort button again to confirm / close dialog
        locations.ceBomb.ceSortButtonLocation.click()
        1.seconds.wait()
    }

    /**
     * Opens the filter dialog and enables the configured fodder rarities.
     * Runs once before the main loop. TODO: calibrate filter button coordinates.
     */
    private fun configureFiltersOnFirstPass() {
        if (setupDone) return
        setupDone = true
        locations.ceBomb.ceFilterButtonLocation.click()
        1.seconds.wait()
        for (rarity in prefs.ceBomb.fodderRarities) {
            locations.ceBomb.ceFilterRarityLocation(rarity).click()
            0.3.seconds.wait()
        }
        // Confirm filter dialog
        locations.ceBomb.ceFilterButtonLocation.click()
        1.seconds.wait()
    }

    // ── screen detectors ─────────────────────────────────────────────────────────────

    /**
     * True when the CE enhancement main slot appears empty (no target CE set yet).
     * Uses [Images.EmptyEnhance] which marks the un-filled enhancement slot.
     */
    private fun isEmptySlot(): Boolean = images[Images.EmptyEnhance] in locations.emptyEnhanceRegion

    /**
     * True when the auto-fill toggle for CE material selection is visible and can be tapped.
     * TODO: replace [Images.StateON] check with a CE-specific auto-fill image once calibrated.
     */
    private fun isAutoFillToggleVisible(): Boolean = locations.ceBomb.ceAutoFillToggleRegion.exists(
        images[Images.StateON],
        timeout = 0.seconds,
    )

    /**
     * True when the enhance confirmation OK button is visible.
     * TODO: calibrate confirm region once real screenshots are available.
     */
    private fun isEnhanceConfirmVisible(): Boolean = images[Images.Ok] in locations.questConfirmationRegion

    /**
     * True when the auto-select fodder button is on screen.
     */
    private fun isAutoSelectFodderVisible(): Boolean = locations.ceBomb.ceAutoFillToggleRegion.exists(
        images[Images.LimitBroken],
        timeout = 0.seconds,
    )

    // ── handlers ─────────────────────────────────────────────────────────────────────

    /**
     * Scans the CE grid for a target-rarity CE and taps it. If nothing is found, exits.
     * Optionally long-presses to auto-lock the selected CE.
     */
    private fun selectTargetCE() {
        val targetImages = imagesForTargetRarity()
        for (img in targetImages) {
            val match = locations.levelOneCERegion.find(images[img]) ?: continue
            currentTargetCELocation = match.region.center
            if (!prefs.ceBomb.skipAutoLock) {
                match.region.center.longPress()
                0.5.seconds.wait()
            }
            match.region.click()
            1.seconds.wait()
            return
        }
        // Nothing found — also try scanning by grid position (fallback)
        for (row in 0..3) {
            for (col in 0..6) {
                val loc = locations.ceBomb.ceGridCellLocation(row, col)
                // Click and see if a CE was selected
                loc.click()
                0.5.seconds.wait()
                if (!isEmptySlot()) {
                    currentTargetCELocation = loc
                    return
                }
            }
        }
        throw ExitException(ExitReason.NoTargetFound)
    }

    private fun autoSelectFodder() {
        locations.ceBomb.ceAutoSelectFodderLocation.click()
        val found = locations.ceBomb.ceAutoFillToggleRegion.exists(
            images[Images.StateON],
            timeout = 3.seconds,
        )
        if (!found) {
            throw ExitException(ExitReason.NoFodderFound)
        }
    }

    private fun enableAutoFill() {
        locations.ceBomb.ceAutoFillToggleRegion.click()
        0.5.seconds.wait()
    }

    private fun confirmEnhancement() {
        locations.questConfirmationRegion.click()
        1.seconds.wait()
        // After enhancement, reset target so the next cycle picks a fresh one
        currentTargetCELocation = null
        // Return to CE enhancement screen
        locations.ceEnhanceClick.click()
        2.seconds.wait()
    }

    // ── helpers ───────────────────────────────────────────────────────────────────────

    private fun imagesForTargetRarity(): List<Images> = when (prefs.ceBomb.targetRarity) {
        1 -> listOf(
            Images.CEStarvationLv1,
            Images.CEAwakeningLv1,
            Images.CEBarrierLv1,
            Images.CELinkageLv1,
            Images.CECombatLv1,
        )

        2 -> listOf(
            Images.CEGloomLv1,
            Images.CESynchronizationLv1,
            Images.CEDeceptionLv1,
            Images.CEProsperityLv1,
            Images.CEMercyLv1,
        )

        else -> emptyList()
    }
}
