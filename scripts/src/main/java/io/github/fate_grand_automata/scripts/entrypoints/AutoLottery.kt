package io.github.fate_grand_automata.scripts.entrypoints

import io.github.fate_grand_automata.scripts.IFgoAutomataApi
import io.github.fate_grand_automata.scripts.Images
import io.github.fate_grand_automata.scripts.modules.ConnectionRetry
import io.github.lib_automata.EntryPoint
import io.github.lib_automata.ExitManager
import io.github.lib_automata.dagger.ScriptScope
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds

/**
 * Continually opens lottery boxes until either the present box is full or there is no currency left.
 */
@ScriptScope
class AutoLottery @Inject constructor(
    exitManager: ExitManager,
    api: IFgoAutomataApi,
    private val giftBox: AutoGiftBox,
    private val connectionRetry: ConnectionRetry,
) : EntryPoint(exitManager),
    IFgoAutomataApi by api {
    sealed class ExitReason {
        object RanOutOfCurrency : ExitReason()
        object PresentBoxFull : ExitReason()
    }

    class ExitException(val reason: ExitReason) : Exception()

    private fun spin() {
        if (prefs.lotteryUseLongPress) {
            // Long press the spin button — the game repeats the spin while the button is held.
            // Faster than 20 individual taps. Duration is configurable; 2000ms is a safe default.
            locations.lottery.spinClick.longPress(prefs.lotteryLongPressDurationMs.toLong())
        } else {
            // Don't increase this too much or you'll regret when you're not able to stop the script
            // And your phone won't let you press anything
            locations.lottery.spinClick.click(20)
        }
    }

    private fun presentBoxFull() {
        if (prefs.receiveEmbersWhenGiftBoxFull) {
            val moveToPresentBox = locations.lottery.fullPresentBoxRegion
                .find(images[Images.PresentBoxFull])

            moveToPresentBox?.region?.click()

            3.seconds.wait()

            try {
                giftBox.script()
            } catch (e: Exception) {
                // GiftBox script finished (throws its own ExitException on completion).
                // If lotteryLoopToGiftBox is on, navigate back and resume spinning instead
                // of stopping the entire session.
            }

            if (prefs.lotteryLoopToGiftBox) {
                // Navigate back to the lottery event screen before checking whether the
                // lottery box is still active. The gift box script exits by throwing
                // CannotSelectAnyMore, leaving the UI on the gift box / present box screen.
                // Tapping the Close button returns to the lottery screen.
                locations.lottery.presentBoxCloseClick.click()
                2.seconds.wait()

                // Brief settle wait, then check if we're back on the active lottery screen
                // (box not finished). If the lottery screen is active, resume spinning.
                3.seconds.wait()
                val backOnLottery = !locations.lottery.doneRegion.exists(
                    images[Images.LotteryBoxFinished],
                    similarity = 0.85,
                ) && !locations.lottery.checkRegion.exists(images[Images.LotteryBoxFinished])
                if (backOnLottery) {
                    return // resume the main loop which will continue spinning
                }
            }
        }

        throw ExitException(ExitReason.PresentBoxFull)
    }

    private fun isTransition() = images[Images.LotteryTransition] in locations.lottery.transitionRegion

    private fun isLotteryDone() = locations.lottery.doneRegion.exists(
        images[Images.LotteryBoxFinished],
        similarity = 0.85,
    )

    private fun confirmIfLotteryDone() {
        run verify@{
            repeat(2) {
                if (connectionRetry.needsToRetry()) {
                    connectionRetry.retry()
                }
                spin()
                val falseDetection = locations.lottery.doneRegion.waitVanish(
                    images[Images.LotteryBoxFinished],
                    timeout = 5.seconds,
                    similarity = 0.85,
                )
                if (falseDetection) {
                    return@verify
                }
            }
            val exist = isLotteryDone()
            if (exist) {
                throw ExitException(ExitReason.RanOutOfCurrency)
            }
        }
    }

    override fun script(): Nothing {
        val screens: Map<() -> Boolean, () -> Unit> = mapOf(
            { connectionRetry.needsToRetry() } to { connectionRetry.retry() },
            { images[Images.PresentBoxFull] in locations.lottery.fullPresentBoxRegion } to { presentBoxFull() },
            { isLotteryDone() } to { confirmIfLotteryDone() },
            { isTransition() } to { locations.lottery.transitionRegion.click() },
        )

        while (true) {
            val actor = useSameSnapIn {
                screens
                    .asSequence()
                    .filter { (validator, _) -> validator() }
                    .map { (_, actor) -> actor }
                    .firstOrNull()
            } ?: { spin() }

            actor.invoke()
        }
    }
}
