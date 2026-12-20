package io.github.fate_grand_automata.scripts.modules

import io.github.fate_grand_automata.scripts.IFgoAutomataApi
import io.github.fate_grand_automata.scripts.Images
import io.github.fate_grand_automata.scripts.ScriptNotify
import io.github.fate_grand_automata.scripts.entrypoints.AutoBattle
import io.github.fate_grand_automata.scripts.enums.RefillResourceEnum
import io.github.lib_automata.dagger.ScriptScope
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds

@ScriptScope
class Refill @Inject constructor(api: IFgoAutomataApi) : IFgoAutomataApi by api {
    var timesRefilled = 0
        private set

    /**
     * Refills the AP with apples depending on preferences.
     * If needed, loops and wait for AP regeneration
     */
    private fun refillOnce() {
        val perServerConfigPref = prefs.selectedServerConfigPref

        // If the user wants to create Blue Apples and Bronze is a selected resource,
        // tap the Exchange button first so newly synthesised apples become available.
        if (perServerConfigPref.autoCreateBlueApples &&
            RefillResourceEnum.Bronze in perServerConfigPref.resources
        ) {
            messages.notify(ScriptNotify.CreatingBlueApples)
            locations.staminaExchangeClick.click()
            2.seconds.wait()
            // Guard: if Exchange navigated away from the AP recovery screen,
            // bail so the caller's loop can handle the unexpected screen.
            if (images[Images.Stamina] !in locations.staminaScreenRegion) {
                return
            }
        }

        if (perServerConfigPref.resources.isNotEmpty() &&
            timesRefilled < perServerConfigPref.currentAppleCount
        ) {
            // TODO check for OK image between each resource
            perServerConfigPref.resources
                .flatMap { locations.locate(it) }
                .forEach { it.click() }

            1.seconds.wait()
            locations.staminaOkClick.click()
            ++timesRefilled

            3.seconds.wait()
        } else if (perServerConfigPref.waitForAPRegen) {
            locations.staminaCloseClick.click()

            messages.notify(ScriptNotify.WaitForAPRegen())

            60.seconds.wait()
        } else {
            throw AutoBattle.BattleExitException(AutoBattle.ExitReason.APRanOut)
        }
    }

    fun refill() {
        if (images[Images.Stamina] in locations.staminaScreenRegion) {
            refillOnce()
        }
    }

    fun autoDecrement() {
        val perServerConfigPref = prefs.selectedServerConfigPref
        // Auto-decrement apples
        perServerConfigPref.currentAppleCount -= timesRefilled
    }
}
