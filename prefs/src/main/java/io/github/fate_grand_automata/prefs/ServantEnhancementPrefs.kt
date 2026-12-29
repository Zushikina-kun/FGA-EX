package io.github.fate_grand_automata.prefs

import io.github.fate_grand_automata.prefs.core.PrefsCore
import io.github.fate_grand_automata.prefs.core.ServantEnhancementPrefsCore
import io.github.fate_grand_automata.scripts.prefs.IServantEnhancementPreferences

internal class ServantEnhancementPrefs(
    val prefsCore: ServantEnhancementPrefsCore,
    private val globalPrefsCore: PrefsCore,
) : IServantEnhancementPreferences {
    override var shouldRedirectAscension: Boolean by prefsCore.shouldRedirectAscension
    override val shouldPerformAscension: Boolean by prefsCore.shouldPerformAscension
    override var shouldRedirectGrail: Boolean by prefsCore.shouldRedirectGrail
    override val grailTargetLevel: Int by globalPrefsCore.grail.grailTargetLevel
}
