package io.github.fate_grand_automata.scripts.supportSelection

import io.github.fate_grand_automata.scripts.IFgoAutomataApi
import io.github.fate_grand_automata.scripts.Images
import io.github.fate_grand_automata.scripts.entrypoints.AutoBattle
import io.github.fate_grand_automata.scripts.prefs.ISupportPreferences
import io.github.lib_automata.Region
import io.github.lib_automata.dagger.ScriptScope
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds

@ScriptScope
class PreferredSupportSelection @Inject constructor(
    private val supportPrefs: ISupportPreferences,
    api: IFgoAutomataApi,
    private val boundsFinder: SupportBoundsFinder,
    private val friendChecker: SupportFriendChecker,
    private val grandChecker: SupportSelectionGrandChecker,
    private val servantSelection: ServantSelection,
    private val ceSelection: CESelection,
    private val friendSelection: FriendSelection,
    private val npLevelChecker: SupportSelectionNpLevelChecker,
) : SupportSelectionProvider,
    IFgoAutomataApi by api {
    private val servants = supportPrefs.preferredServants
    private val ces = supportPrefs.preferredCEs
    private val friendNames = supportPrefs.friendNames

    /**
     * When set to true by [io.github.fate_grand_automata.scripts.modules.Support], the MLB
     * filter is skipped for this selection pass (MLB fallback retry).
     */
    var mlbFallbackMode: Boolean = false

    private data class ScrollBarState(
        val topScrollbar: Boolean = false,
        val movedScrollbar: Boolean = false,
        val bottomScrollbar: Boolean = false,
    ) {
        fun resultWhenNoMatch(): SupportSelectionResult = when {
            topScrollbar -> SupportSelectionResult.ScrollDown
            movedScrollbar && !bottomScrollbar -> SupportSelectionResult.ScrollDown
            else -> SupportSelectionResult.EarlyRefresh
        }
    }

    override fun select(): SupportSelectionResult {
        if (servants.isEmpty() && ces.isEmpty()) {
            throw AutoBattle.BattleExitException(AutoBattle.ExitReason.SupportSelectionPreferredNotSet)
        }

        return useSameSnapIn {
            if (supportPrefs.friendsOnly && !friendChecker.isFriend()) {
                // no friends on screen, so there's no point in scrolling anymore
                return@useSameSnapIn SupportSelectionResult.Refresh
            }

            val matched = boundsFinder.all()
                .firstNotNullOfOrNull { isMatch(it) }

            if (matched != null) {
                matched.click()
                // Confirm the selection registered — if the support list is still visible
                // after 0.5s, the click missed (lag or tap slightly off). Retry once.
                // Upstream issue #2165: support selection occasionally not registered.
                0.5.seconds.wait()
                if (images[Images.SupportScreen] in locations.support.screenCheckRegion) {
                    matched.click()
                }
                val mappings = supportPrefs.supportScriptMappings
                // Safe fallback: pattern-based mapping is only applied when exactly one
                // preferred servant is configured. When multiple servants are listed we
                // cannot determine which one was actually matched on-screen without
                // refactoring ServantSelection.check() to return the matched file name(s).
                // TODO: refactor ServantSelection.check() to return matched file names and
                //   thread the result through isMatch() so mappings work for multi-servant lists.
                val resolvedOverride = if (mappings.isNotEmpty() && servants.size == 1) {
                    mappings
                        .firstOrNull { mapping ->
                            mapping.servantPattern.isNotEmpty() &&
                                servants.any { path ->
                                    path.contains(mapping.servantPattern, ignoreCase = true)
                                }
                        }
                        ?.script
                        ?.takeIf { it.isNotEmpty() }
                        ?: supportPrefs.supportOverrideScript.takeIf { it.isNotEmpty() }
                } else {
                    supportPrefs.supportOverrideScript.takeIf { it.isNotEmpty() }
                }
                if (resolvedOverride != null) {
                    prefs.pendingScriptOverride = resolvedOverride
                }
                SupportSelectionResult.Done
            } else {
                val scrollBarState = readScrollBarState()
                scrollBarState.resultWhenNoMatch()
            }
        }
    }

    private fun readScrollBarState(): ScrollBarState {
        val topScrollbar = images[Images.SupportScrollBarTop] in locations.support.topScrollbarRegion

        if (topScrollbar) return ScrollBarState(topScrollbar = true)

        return ScrollBarState(
            movedScrollbar = images[Images.SupportScrollBarMoved] in locations.support.topScrollbarRegion,
            bottomScrollbar = images[Images.SupportScrollBarBottom] in locations.support.bottomScrollbarRegion,
        )
    }

    private fun isMatch(bounds: SupportBounds): Region? {
        if (supportPrefs.friendsOnly && !friendChecker.isFriend(bounds)) {
            return null
        }

        ceSelection.mlbActive = !mlbFallbackMode

        return if (
            (!supportPrefs.grandServant || grandChecker.isGrand(bounds)) &&
            servantSelection.check(servants, bounds) &&
            ceSelection.check(ces, bounds) &&
            (!supportPrefs.friendsOnly || friendSelection.check(friendNames, bounds)) &&
            npLevelChecker.check(bounds)
        ) {
            bounds.region
        } else {
            null
        }
    }
}
