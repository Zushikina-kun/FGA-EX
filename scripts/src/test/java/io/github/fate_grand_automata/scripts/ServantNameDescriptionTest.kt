package io.github.fate_grand_automata.scripts

import assertk.assertThat
import assertk.assertions.contains
import assertk.assertions.isEqualTo
import io.github.fate_grand_automata.scripts.prefs.IBattleConfig
import io.github.fate_grand_automata.scripts.prefs.enrichNpDescription
import io.mockk.every
import io.mockk.mockk
import kotlin.test.Test

class ServantNameDescriptionTest {

    private fun battleConfig(nameA: String = "", nameB: String = "", nameC: String = ""): IBattleConfig =
        mockk<IBattleConfig>().also {
            every { it.servantNameA } returns nameA
            every { it.servantNameB } returns nameB
            every { it.servantNameC } returns nameC
        }

    @Test
    fun `slot A description includes servant name when set`() {
        val config = battleConfig(nameA = "Arjuna Alter")
        val description = config.enrichNpDescription("A", "Buster")
        assertThat(description).contains("Arjuna Alter")
    }

    @Test
    fun `slot A description includes NP type when name is set`() {
        val config = battleConfig(nameA = "Arjuna Alter")
        val description = config.enrichNpDescription("A", "Buster")
        assertThat(description).isEqualTo("Arjuna Alter (BusterNP)")
    }

    @Test
    fun `slot A description is bare NP type when name is empty`() {
        val config = battleConfig(nameA = "")
        val description = config.enrichNpDescription("A", "Buster")
        assertThat(description).isEqualTo("BusterNP")
    }

    @Test
    fun `slot B description includes servant name when set`() {
        val config = battleConfig(nameB = "Oberon")
        val description = config.enrichNpDescription("B", "Arts")
        assertThat(description).contains("Oberon")
        assertThat(description).isEqualTo("Oberon (ArtsNP)")
    }

    @Test
    fun `slot C description includes servant name when set`() {
        val config = battleConfig(nameC = "Castoria")
        val description = config.enrichNpDescription("C", "Arts")
        assertThat(description).isEqualTo("Castoria (ArtsNP)")
    }

    @Test
    fun `unknown slot returns bare NP type`() {
        val config = battleConfig(nameA = "Arjuna Alter")
        val description = config.enrichNpDescription("D", "Buster")
        assertThat(description).isEqualTo("BusterNP")
    }
}
