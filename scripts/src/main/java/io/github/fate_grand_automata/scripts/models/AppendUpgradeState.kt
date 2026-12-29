package io.github.fate_grand_automata.scripts.models

import io.github.lib_automata.dagger.ScriptScope
import javax.inject.Inject

@ScriptScope
class AppendUpgradeState @Inject constructor() {
    var isNothingSelected = false

    /** One entry per append slot (index 0 = append 1). Incremented on each confirmed enhancement. */
    var attemptCounts: MutableList<Int> = MutableList(5) { 0 }
}
