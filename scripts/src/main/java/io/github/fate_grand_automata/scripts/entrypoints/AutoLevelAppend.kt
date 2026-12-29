package io.github.fate_grand_automata.scripts.entrypoints

import io.github.fate_grand_automata.scripts.IFgoAutomataApi
import io.github.fate_grand_automata.scripts.Images
import io.github.fate_grand_automata.scripts.enums.GameServer
import io.github.fate_grand_automata.scripts.models.AppendUpgradeState
import io.github.fate_grand_automata.scripts.modules.ConnectionRetry
import io.github.fate_grand_automata.scripts.modules.EnhancementScreen
import io.github.fate_grand_automata.scripts.modules.SkillLevel
import io.github.fate_grand_automata.scripts.modules.SkillLevelReader
import io.github.fate_grand_automata.scripts.modules.parseSkillLevel
import io.github.lib_automata.EntryPoint
import io.github.lib_automata.ExitManager
import io.github.lib_automata.ScriptAbortException
import io.github.lib_automata.dagger.ScriptScope
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds

/** Consecutive loop iterations without a level increase before giving up. */
private const val MAX_ITERATIONS_WITHOUT_PROGRESS = 60

/**
 * Enhances append skills of the selected Servant on the Append Enhancement screen.
 * Supports unlock (via Servant Coins) and leveling up to configured targets.
 */
@ScriptScope
class AutoLevelAppend @Inject constructor(
    private val connectionRetry: ConnectionRetry,
    private val enhancementScreen: EnhancementScreen,
    private val skillLevelReader: SkillLevelReader,
    private val state: AppendUpgradeState,
    exitManager: ExitManager,
    api: IFgoAutomataApi,
) : EntryPoint(exitManager),
    IFgoAutomataApi by api {

    sealed class ExitReason(val cause: Exception? = null) {
        data object Done : ExitReason()
        data object RanOutOfQP : ExitReason()
        data object InsufficientCoins : ExitReason()
        data object NoServantSelected : ExitReason()
        data object ServantDeselected : ExitReason()
        data object NoProgress : ExitReason()
        data object Abort : ExitReason()
        class Unexpected(cause: Exception) : ExitReason(cause)
    }

    enum class AppendResult {
        Locked,
        AlreadyAtTarget,
        NotSelected,
        TargetReached,
        Unlocked,
        InsufficientCoins,
        InsufficientQP,
        InsufficientMaterials,
        ServantDeselected,
        NoProgress,
        NotFinished,
    }

    data class Summary(
        val appendNumber: Int,
        val startLevel: Int?,
        val endLevel: Int?,
        val targetLevel: Int,
        val result: AppendResult,
    )

    class ExitException(val reason: ExitReason, val summaries: List<Summary>) : Exception(reason.cause)

    private class StopException(val reason: ExitReason) : Exception()

    private val appendSkillCount: Int
        get() = when (prefs.gameServer) {
            is GameServer.Jp -> 5
            else -> 3
        }

    override fun script(): Nothing {
        val reason = try {
            upgradeAppends()
        } catch (e: StopException) {
            e.reason
        } catch (e: ScriptAbortException) {
            ExitReason.Abort
        } catch (e: Exception) {
            ExitReason.Unexpected(e)
        }

        val summaries = buildSummaries()
        throw ExitException(reason, summaries)
    }

    private val summaryList = mutableListOf<Summary>()

    private fun buildSummaries(): List<Summary> = summaryList.toList()

    private fun upgradeAppends(): ExitReason {
        if (enhancementScreen.isNothingSelected()) {
            return ExitReason.NoServantSelected
        }

        for (i in 0 until appendSkillCount) {
            val appendNumber = i + 1
            val shouldUnlock = try {
                prefs.appendUpgrade.shouldUnlock.getOrElse(i) { false }
            } catch (e: Exception) {
                false
            }
            val upgradeTarget = try {
                prefs.appendUpgrade.upgradeTarget.getOrElse(i) { 0 }
            } catch (e: Exception) {
                0
            }

            if (!shouldUnlock && upgradeTarget <= 0) {
                summaryList.add(
                    Summary(appendNumber, null, null, upgradeTarget, AppendResult.NotSelected),
                )
                continue
            }

            // Attempt OCR to read the current level
            val ocrLevel = try {
                val region = locations.append.appendLevelRegion(appendNumber)
                val text = region.detectText(upscale = true)
                (parseSkillLevel(text) as? SkillLevel.Known)?.level
            } catch (e: Exception) {
                null
            }

            val startLevel = ocrLevel

            // Check if currently locked
            val isLocked = try {
                images[Images.AppendLocked] in locations.append.appendLevelRegion(appendNumber)
            } catch (e: Exception) {
                false
            }

            // Unlock if requested and locked
            if (shouldUnlock && isLocked) {
                val unlockResult = unlockAppend(appendNumber)
                if (unlockResult == AppendResult.InsufficientCoins) {
                    summaryList.add(
                        Summary(appendNumber, startLevel, startLevel, upgradeTarget, AppendResult.InsufficientCoins),
                    )
                    continue
                }
            }

            // Skip upgrading if target is 0
            if (upgradeTarget <= 0) {
                summaryList.add(
                    Summary(appendNumber, startLevel, startLevel, upgradeTarget, AppendResult.Unlocked),
                )
                continue
            }

            // Skip if already at or above target
            if (startLevel != null && startLevel >= upgradeTarget) {
                summaryList.add(
                    Summary(appendNumber, startLevel, startLevel, upgradeTarget, AppendResult.AlreadyAtTarget),
                )
                continue
            }

            val upgradeResult = upgradeAppend(appendNumber, startLevel ?: 0, upgradeTarget)
            val endLevel = try {
                val text = locations.append.appendLevelRegion(appendNumber).detectText(upscale = true)
                (parseSkillLevel(text) as? SkillLevel.Known)?.level ?: startLevel
            } catch (e: Exception) {
                startLevel
            }

            summaryList.add(
                Summary(appendNumber, startLevel, endLevel, upgradeTarget, upgradeResult),
            )

            if (upgradeResult == AppendResult.InsufficientQP) {
                // Mark remaining appends as NotFinished
                for (j in (i + 1) until appendSkillCount) {
                    val remainTarget = try {
                        prefs.appendUpgrade.upgradeTarget.getOrElse(j) { 0 }
                    } catch (e: Exception) {
                        0
                    }
                    summaryList.add(
                        Summary(j + 1, null, null, remainTarget, AppendResult.NotFinished),
                    )
                }
                return ExitReason.RanOutOfQP
            }
        }

        return ExitReason.Done
    }

    private fun unlockAppend(appendNumber: Int): AppendResult {
        return try {
            locations.append.appendLocation(appendNumber).click()
            2.seconds.wait()

            if (try {
                    images[Images.AppendInsufficientCoins] in locations.append.insufficientCoinsRegion
                } catch (e: Exception) {
                    false
                }
            ) {
                return AppendResult.InsufficientCoins
            }

            try {
                locations.append.unlockButtonRegion.click()
            } catch (e: Exception) {
                return AppendResult.InsufficientCoins
            }
            3.seconds.wait()

            try {
                locations.append.unlockOkButtonRegion.click()
            } catch (e: Exception) {
                // ignore
            }
            2.seconds.wait()

            AppendResult.Unlocked
        } catch (e: Exception) {
            AppendResult.InsufficientCoins
        }
    }

    private sealed class Screen {
        data object ConnectionError : Screen()
        data object ServantEmpty : Screen()
        data object ConfirmationDialog : Screen()
        data object InsufficientCoins : Screen()
        data object InsufficientQP : Screen()
        data object InsufficientMaterials : Screen()
        data object AppendMenu : Screen()
        data object Other : Screen()
    }

    private fun detectScreen(appendNumber: Int): Screen {
        if (connectionRetry.needsToRetry()) return Screen.ConnectionError
        if (enhancementScreen.isNothingSelected()) return Screen.ServantEmpty

        if (try {
                enhancementScreen.isOkButtonIn(locations.append.confirmationDialogRegion)
            } catch (e: Exception) {
                false
            }
        ) {
            return Screen.ConfirmationDialog
        }

        if (try {
                images[Images.AppendInsufficientCoins] in locations.append.insufficientCoinsRegion
            } catch (e: Exception) {
                false
            }
        ) {
            return Screen.InsufficientCoins
        }

        if (try {
                images[Images.AppendInsufficientQP] in locations.append.insufficientQpRegion
            } catch (e: Exception) {
                false
            }
        ) {
            return Screen.InsufficientQP
        }

        if (try {
                images[Images.AppendInsufficientMaterials] in locations.append.insufficientMaterialsRegion
            } catch (e: Exception) {
                false
            }
        ) {
            return Screen.InsufficientMaterials
        }

        if (try {
                images[Images.AppendMenuBanner] in locations.enhancementBannerRegion
            } catch (e: Exception) {
                false
            }
        ) {
            return Screen.AppendMenu
        }

        return Screen.Other
    }

    private fun upgradeAppend(appendNumber: Int, startLevel: Int, targetLevel: Int): AppendResult {
        val index = appendNumber - 1
        var confirmedLevel = startLevel
        var iterationsWithoutProgress = 0

        while (confirmedLevel < targetLevel) {
            if (++iterationsWithoutProgress > MAX_ITERATIONS_WITHOUT_PROGRESS) {
                throw StopException(ExitReason.NoProgress)
            }

            when (val screen = useSameSnapIn { detectScreen(appendNumber) }) {
                Screen.ConnectionError -> {
                    connectionRetry.retry()
                    iterationsWithoutProgress = 0
                }

                Screen.ServantEmpty -> return AppendResult.ServantDeselected

                Screen.ConfirmationDialog -> {
                    try {
                        locations.append.confirmationDialogRegion.click()
                    } catch (e: Exception) {
                        // ignore placeholder coord
                    }
                    confirmedLevel++
                    state.attemptCounts[index]++
                    iterationsWithoutProgress = 0
                    1.seconds.wait()
                }

                Screen.InsufficientCoins -> return AppendResult.InsufficientCoins

                Screen.InsufficientQP -> return AppendResult.InsufficientQP

                Screen.InsufficientMaterials -> return AppendResult.InsufficientMaterials

                Screen.AppendMenu -> locations.enhancementClick.click()

                Screen.Other -> skipAnimation()
            }

            0.5.seconds.wait()
        }

        return AppendResult.TargetReached
    }

    private fun skipAnimation() = locations.enhancementSkipRapidClick.click(5)
}
