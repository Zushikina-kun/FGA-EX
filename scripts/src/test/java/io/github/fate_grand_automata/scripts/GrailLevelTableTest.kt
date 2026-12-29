package io.github.fate_grand_automata.scripts

import assertk.assertThat
import assertk.assertions.isEqualTo
import kotlin.test.Test

class GrailLevelTableTest {
    @Test
    fun grailsNeededFrom90To100() {
        assertThat(GrailLevelTable.grailsNeeded(90, 100)).isEqualTo(5)
    }

    @Test
    fun grailsNeededFrom100To120() {
        assertThat(GrailLevelTable.grailsNeeded(100, 120)).isEqualTo(10)
    }

    @Test
    fun coinsNeededFrom90To100IsZero() {
        assertThat(GrailLevelTable.coinsNeeded(90, 100)).isEqualTo(0)
    }

    @Test
    fun coinsNeededFrom100To120Is300() {
        assertThat(GrailLevelTable.coinsNeeded(100, 120)).isEqualTo(300)
    }

    @Test
    fun coinsNeededFrom90To120Is300() {
        assertThat(GrailLevelTable.coinsNeeded(90, 120)).isEqualTo(300)
    }

    @Test
    fun coinsNeededFrom100To110Is150() {
        assertThat(GrailLevelTable.coinsNeeded(100, 110)).isEqualTo(150)
    }
}
