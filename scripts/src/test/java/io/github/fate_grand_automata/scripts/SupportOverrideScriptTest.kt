package io.github.fate_grand_automata.scripts

import io.github.fate_grand_automata.scripts.locations.Locations
import io.github.fate_grand_automata.scripts.prefs.IPreferences
import io.github.fate_grand_automata.scripts.prefs.ISupportPreferences
import io.github.fate_grand_automata.scripts.supportSelection.CESelection
import io.github.fate_grand_automata.scripts.supportSelection.FriendSelection
import io.github.fate_grand_automata.scripts.supportSelection.PreferredSupportSelection
import io.github.fate_grand_automata.scripts.supportSelection.ServantSelection
import io.github.fate_grand_automata.scripts.supportSelection.SupportBounds
import io.github.fate_grand_automata.scripts.supportSelection.SupportBoundsFinder
import io.github.fate_grand_automata.scripts.supportSelection.SupportFriendChecker
import io.github.fate_grand_automata.scripts.supportSelection.SupportSelectionGrandChecker
import io.github.fate_grand_automata.scripts.supportSelection.SupportSelectionNpLevelChecker
import io.github.fate_grand_automata.scripts.supportSelection.SupportSelectionResult
import io.github.lib_automata.Region
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlin.test.Test

/**
 * Tests that [PreferredSupportSelection] assigns [IPreferences.pendingScriptOverride] when a
 * preferred servant match succeeds and [ISupportPreferences.supportOverrideScript] is non-empty,
 * and does NOT assign it when the override string is empty.
 */
class SupportOverrideScriptTest {

    private fun buildSelection(supportOverrideScript: String, prefs: IPreferences): PreferredSupportSelection {
        val supportPrefs = mockk<ISupportPreferences>(relaxed = true)
        every { supportPrefs.preferredServants } returns listOf("ArjunaAlter")
        every { supportPrefs.preferredCEs } returns emptyList()
        every { supportPrefs.friendsOnly } returns false
        every { supportPrefs.grandServant } returns false
        every { supportPrefs.supportOverrideScript } returns supportOverrideScript

        val api = mockk<IFgoAutomataApi>(relaxed = true)
        every { api.prefs } returns prefs
        every { api.images } returns mockk<IImageLoader>(relaxed = true)
        every { api.locations } returns mockk<Locations>(relaxed = true)

        // useSameSnapIn calls through to the API, just execute the lambda
        every { api.useSameSnapIn<SupportSelectionResult>(any()) } answers {
            firstArg<() -> SupportSelectionResult>().invoke()
        }

        // boundsFinder returns one entry so the loop finds a match candidate
        val fakeBounds = SupportBounds(Region(0, 0, 100, 100))
        val boundsFinder = mockk<SupportBoundsFinder>()
        every { boundsFinder.all() } returns listOf(fakeBounds)

        // All checkers pass (relaxed = true means true for Boolean returns)
        val servantSelection = mockk<ServantSelection>(relaxed = true)
        every { servantSelection.check(any(), any()) } returns true

        val ceSelection = mockk<CESelection>(relaxed = true)
        every { ceSelection.check(any(), any()) } returns true

        val npLevelChecker = mockk<SupportSelectionNpLevelChecker>(relaxed = true)
        every { npLevelChecker.check(any()) } returns true

        return PreferredSupportSelection(
            supportPrefs = supportPrefs,
            api = api,
            boundsFinder = boundsFinder,
            friendChecker = mockk(relaxed = true),
            grandChecker = mockk(relaxed = true),
            servantSelection = servantSelection,
            ceSelection = ceSelection,
            friendSelection = mockk(relaxed = true),
            npLevelChecker = npLevelChecker,
        )
    }

    @Test
    fun `pendingScriptOverride is set when match found and supportOverrideScript is non-empty`() {
        val prefs = mockk<IPreferences>(relaxed = true)

        val selection = buildSelection(supportOverrideScript = "a1b2", prefs = prefs)
        val result = selection.select()

        assert(result == SupportSelectionResult.Done)
        verify { prefs.pendingScriptOverride = "a1b2" }
    }

    @Test
    fun `pendingScriptOverride is NOT set when match found and supportOverrideScript is empty`() {
        val prefs = mockk<IPreferences>(relaxed = true)

        val selection = buildSelection(supportOverrideScript = "", prefs = prefs)
        val result = selection.select()

        assert(result == SupportSelectionResult.Done)
        verify(exactly = 0) { prefs.pendingScriptOverride = any() }
    }
}
