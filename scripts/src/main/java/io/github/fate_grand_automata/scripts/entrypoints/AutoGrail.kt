package io.github.fate_grand_automata.scripts.entrypoints

import io.github.fate_grand_automata.scripts.GrailLevelTable
import io.github.fate_grand_automata.scripts.IFgoAutomataApi
import io.github.fate_grand_automata.scripts.Images
import io.github.fate_grand_automata.scripts.ScriptLog
import io.github.fate_grand_automata.scripts.modules.ConnectionRetry
import io.github.fate_grand_automata.scripts.modules.EnhancementScreen
import io.github.lib_automata.EntryPoint
import io.github.lib_automata.ExitManager
import io.github.lib_automata.ScriptAbortException
import io.github.lib_automata.dagger.ScriptScope
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds

/**
 * Automates Palingenesis (grailing) on the Grail Enhancement screen.
 * Performs grails up to the configured target level.
 * Requires the user to navigate to the Palingenesis screen before starting.
 */
@ScriptScope
class AutoGrail @Inject constructor(
    private val connectionRetry: ConnectionRetry,
    private val enhancementScreen: EnhancementScreen,
    exitManager: ExitManager,
    api: IFgoAutomataApi,
) : EntryPoint(exitManager),
    IFgoAutomataApi by api {

    sealed class ExitReason(val cause: Exception? = null) {
        data object Done : ExitReason()
        data object TargetReached : ExitReason()
        data object InsufficientGrails : ExitReason()
        data object InsufficientCoins : ExitReason()
        data object NoServantSelected : ExitReason()
        data object Abort : ExitReason()

        /**
         * At least one grail was performed but the servant's new level cap is still below
         * the target — leveling is needed before the next grail can be attempted.
         * The calling code can surface this to the user as a notification.
         */
        data object NeedsLeveling : ExitReason()
        class Unexpected(cause: Exception) : ExitReason(cause)
    }

    class ExitException(val reason: ExitReason, val grailsUsed: Int, val finalLevelCap: Int?) : Exception(reason.cause)

    private class GrailStopException(val reason: ExitReason) : Exception()

    override fun script(): Nothing {
        var grailsUsed = 0
        try {
            grailsUsed = grailLoop()
        } catch (e: GrailStopException) {
            throw ExitException(e.reason, grailsUsed, readCurrentLevelCap())
        } catch (e: ScriptAbortException) {
            throw ExitException(ExitReason.Abort, grailsUsed, readCurrentLevelCap())
        } catch (e: Exception) {
            throw ExitException(ExitReason.Unexpected(e), grailsUsed, readCurrentLevelCap())
        }
        throw ExitException(ExitReason.Done, grailsUsed, readCurrentLevelCap())
    }

    private fun grailLoop(): Int {
        if (enhancementScreen.isNothingSelected()) {
            throw GrailStopException(ExitReason.NoServantSelected)
        }

        val targetLevel = prefs.servant.grailTargetLevel
        var grailsUsed = 0
        // Consecutive Screen.Other detections: if this exceeds 30 (≈15 s at 0.5 s/loop),
        // log a warning and reset the counter — do NOT exit, just surface the stall.
        var otherScreenConsecutiveCount = 0

        while (true) {
            val screen = useSameSnapIn { detectScreen() }

            // Reset the consecutive-Other counter whenever we see a non-Other screen.
            if (screen !is Screen.Other) {
                otherScreenConsecutiveCount = 0
            }

            when (screen) {
                Screen.ConnectionError -> {
                    connectionRetry.retry()
                }

                Screen.NothingSelected -> {
                    // Servant was deselected mid-run — treat as done
                    throw GrailStopException(ExitReason.Done)
                }

                Screen.InsufficientGrails -> throw GrailStopException(ExitReason.InsufficientGrails)

                Screen.InsufficientCoins -> throw GrailStopException(ExitReason.InsufficientCoins)

                Screen.ConfirmationDialog -> {
                    try {
                        locations.grail.grailConfirmOkRegion.click()
                    } catch (e: Exception) {
                        // ignore placeholder coord
                    }
                    grailsUsed++
                    2.5.seconds.wait()
                }

                Screen.GrailMenu -> {
                    // GrailMenu detection (images[Images.ServantGrailBanner] in
                    // locations.enhancementBannerRegion) correctly identifies when we
                    // return to the grail menu after animation — no code change needed here.
                    val currentCap = readCurrentLevelCap()
                    if (currentCap != null && currentCap >= targetLevel) {
                        throw GrailStopException(ExitReason.TargetReached)
                    }
                    // Safety ceiling: when OCR keeps failing (currentCap == null) the branches
                    // above cannot fire, so the loop below would re-tap Enhance until the
                    // grail supply runs out. Bound grailsUsed by the table-derived need plus a
                    // small margin and exit Done — the target may already have been reached.
                    // The natural max is unknown here (no rarity pref on this entrypoint), so
                    // the conservative lowest natural max (★1 = 60) yields the largest allowed
                    // grail count, mirroring AutoServantLevel.performGrailCycle's guard.
                    val lowestNaturalMax = GrailLevelTable.naturalMax.values.min()
                    val maxGrailsAllowed =
                        GrailLevelTable.grailsNeeded(lowestNaturalMax, targetLevel) + 2
                    if (grailsUsed >= maxGrailsAllowed) {
                        messages.log(
                            ScriptLog.AutoRecovered(
                                "AutoGrail: grailsUsed ($grailsUsed) reached the safety ceiling " +
                                    "($maxGrailsAllowed) for target level $targetLevel; exiting Done.",
                            ),
                        )
                        throw GrailStopException(ExitReason.Done)
                    }
                    // If we have already grailed at least once and the cap is still below target,
                    // the servant needs leveling before we can grail again.
                    if (grailsUsed > 0 && currentCap != null && currentCap < targetLevel) {
                        throw GrailStopException(ExitReason.NeedsLeveling)
                    }
                    try {
                        locations.grail.grailEnhanceClick.click()
                    } catch (e: Exception) {
                        // ignore placeholder coord
                    }
                }

                Screen.Other -> {
                    otherScreenConsecutiveCount++
                    if (otherScreenConsecutiveCount > 30) {
                        messages.log(
                            ScriptLog.AutoRecovered(
                                "AutoGrail: animation screen detected for $otherScreenConsecutiveCount " +
                                    "consecutive loops (≈${otherScreenConsecutiveCount / 2}s); " +
                                    "still waiting for grail menu to return.",
                            ),
                        )
                        otherScreenConsecutiveCount = 0
                    }
                    // Up to 5 rapid taps to advance the animation/result screen.
                    try {
                        locations.enhancementSkipRapidClick.click(5)
                    } catch (e: Exception) {
                        // ignore
                    }
                    // Secondary tap at the middle of the screen as a fallback.
                    try {
                        locations.middleOfScreenClick.click()
                    } catch (e: Exception) {
                        // ignore
                    }
                }
            }

            0.5.seconds.wait()
        }
    }

    private sealed class Screen {
        data object ConnectionError : Screen()
        data object NothingSelected : Screen()
        data object InsufficientGrails : Screen()
        data object InsufficientCoins : Screen()
        data object ConfirmationDialog : Screen()
        data object GrailMenu : Screen()
        data object Other : Screen()
    }

    private fun detectScreen(): Screen {
        if (connectionRetry.needsToRetry()) return Screen.ConnectionError
        if (enhancementScreen.isNothingSelected()) return Screen.NothingSelected

        if (try {
                images[Images.GrailInsufficientGrails] in locations.grail.insufficientGrailsRegion
            } catch (e: Exception) {
                false
            }
        ) {
            return Screen.InsufficientGrails
        }

        if (try {
                images[Images.GrailInsufficientCoins] in locations.grail.insufficientCoinsRegion
            } catch (e: Exception) {
                false
            }
        ) {
            return Screen.InsufficientCoins
        }

        if (try {
                enhancementScreen.isOkButtonIn(locations.grail.grailConfirmOkRegion)
            } catch (e: Exception) {
                false
            }
        ) {
            return Screen.ConfirmationDialog
        }

        if (try {
                locations.enhancementBannerRegion.exists(images[Images.ServantGrailBanner], similarity = 0.8)
            } catch (e: Exception) {
                false
            }
        ) {
            return Screen.GrailMenu
        }

        return Screen.Other
    }

    /**
     * Reads the servant's current level cap via OCR.
     * Returns null if OCR fails — non-fatal, the loop continues.
     *
     * The region text can contain two numbers ("Lv.100/100 → Lv.100/102"); the LAST digit
     * sequence is the right-hand (new) cap, so the first match must never be used.
     */
    private fun readCurrentLevelCap(): Int? = try {
        val text = locations.grail.currentLevelCapRegion.detectText(upscale = true)
        Regex("""\d+""").findAll(text).lastOrNull()?.value?.toIntOrNull()
    } catch (e: Exception) {
        null
    }
}
