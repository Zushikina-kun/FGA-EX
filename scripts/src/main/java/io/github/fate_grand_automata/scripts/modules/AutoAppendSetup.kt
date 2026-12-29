package io.github.fate_grand_automata.scripts.modules

import io.github.fate_grand_automata.scripts.IFgoAutomataApi
import io.github.fate_grand_automata.scripts.models.AppendUpgradeState
import io.github.lib_automata.dagger.ScriptScope
import javax.inject.Inject

/**
 * Reads the Append Enhancement screen during auto-detection, so the launcher can show the
 * "nothing selected" state.
 */
@ScriptScope
class AutoAppendSetup @Inject constructor(
    api: IFgoAutomataApi,
    private val enhancementScreen: EnhancementScreen,
    private val state: AppendUpgradeState,
) : IFgoAutomataApi by api {

    /**
     * Called from AutoDetect to pre-populate AppendUpgradeState for the launcher.
     * OCR of individual append levels happens inside AutoLevelAppend during the run,
     * not during auto-detect, to keep detection fast.
     */
    fun readAppendScreen() {
        state.isNothingSelected = enhancementScreen.isNothingSelected()
    }
}
