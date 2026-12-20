package io.github.fate_grand_automata.scripts

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isTrue
import io.github.fate_grand_automata.scripts.prefs.IBattleConfig
import io.github.fate_grand_automata.scripts.prefs.matchesTag
import io.github.fate_grand_automata.scripts.prefs.parseConfigTags
import io.mockk.every
import io.mockk.mockk
import kotlin.test.Test

class ConfigTagsTest {

    private fun battleConfig(configTags: String = ""): IBattleConfig = mockk<IBattleConfig>().also {
        every { it.configTags } returns configTags
    }

    @Test
    fun `tags are split on commas, trimmed and emptied of blanks`() {
        assertThat(parseConfigTags(" lotto , arash, , 90++ ")).isEqualTo(listOf("lotto", "arash", "90++"))
    }

    @Test
    fun `config with tags matches each of its own filter tags`() {
        val config = battleConfig("lotto,arash")

        assertThat(config.matchesTag("lotto")).isTrue()
        assertThat(config.matchesTag("arash")).isTrue()
    }

    @Test
    fun `config with tags does not match a filter tag it lacks`() {
        val config = battleConfig("lotto,arash")

        assertThat(config.matchesTag("bond")).isFalse()
    }

    @Test
    fun `tag matching is case-insensitive`() {
        val config = battleConfig("Lotto,Arash")

        assertThat(config.matchesTag("LOTTO")).isTrue()
        assertThat(config.matchesTag("arash")).isTrue()
    }

    @Test
    fun `config without tags matches no filter tag`() {
        val config = battleConfig("")

        assertThat(config.matchesTag("lotto")).isFalse()
    }
}
