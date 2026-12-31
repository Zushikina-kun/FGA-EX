package io.github.fate_grand_automata.scripts

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isNull
import io.github.fate_grand_automata.scripts.IFgoAutomataApi
import io.github.fate_grand_automata.scripts.enums.BondCEEffectEnum
import io.github.fate_grand_automata.scripts.enums.SupportClass
import io.github.fate_grand_automata.scripts.enums.SupportSelectionModeEnum
import io.github.fate_grand_automata.scripts.models.SupportScriptMapping
import io.github.fate_grand_automata.scripts.prefs.ISupportPreferences
import io.github.fate_grand_automata.scripts.supportSelection.SupportBounds
import io.github.fate_grand_automata.scripts.supportSelection.SupportSelectionNpLevelChecker
import io.github.lib_automata.Region
import io.mockk.mockk
import kotlin.test.Test

class SupportNpLevelSelectionTest {
    private val bounds = SupportBounds(Region(0, 0, 2356, 428))

    private fun supportPrefs(preferMinNpLevel: Int) = object : ISupportPreferences {
        override val friendNames = emptyList<String>()
        override val preferredServants = emptyList<String>()
        override val mlb = false
        override val mlbFallback = false
        override val preferMinNpLevel = preferMinNpLevel
        override val preferredCEs = emptyList<String>()
        override val friendsOnly = false
        override val selectionMode = SupportSelectionModeEnum.Preferred
        override val fallbackTo = SupportSelectionModeEnum.Manual
        override val supportClass = SupportClass.None
        override val alsoCheckAll = false
        override val maxAscended = false
        override val skill1Max = false
        override val skill2Max = false
        override val skill3Max = false
        override val grandServant = false
        override val bondCEEffect = BondCEEffectEnum.Ignore
        override val requireBothNormalAndRewardMatch = false
        override val supportOverrideScript = ""
        override val supportScriptMappings = emptyList<SupportScriptMapping>()
    }

    @Test
    fun `null detected np level leaves selection unchanged`() {
        // OCR throws in pure-JVM test context (no real screen), so detectNpLevel returns null.
        // Every entry still passes the check regardless of preferMinNpLevel.
        val mockApi = mockk<IFgoAutomataApi>(relaxed = true)
        (0..5).forEach { min ->
            val checker = SupportSelectionNpLevelChecker(supportPrefs(min), mockApi)

            assertThat(checker.detectNpLevel(bounds)).isNull()
            assertThat(checker.check(bounds)).isEqualTo(true)
        }
    }

    @Test
    fun `entries below preferMinNpLevel are filtered out`() {
        // Once detection returns real levels, the same seam decides per-entry filtering.
        assertThat(SupportSelectionNpLevelChecker.passesMinNpLevel(1, 3)).isEqualTo(false)
        assertThat(SupportSelectionNpLevelChecker.passesMinNpLevel(2, 3)).isEqualTo(false)
        assertThat(SupportSelectionNpLevelChecker.passesMinNpLevel(3, 3)).isEqualTo(true)
        assertThat(SupportSelectionNpLevelChecker.passesMinNpLevel(5, 3)).isEqualTo(true)
        assertThat(SupportSelectionNpLevelChecker.passesMinNpLevel(5, 5)).isEqualTo(true)
    }
}
