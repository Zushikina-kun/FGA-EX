package io.github.fate_grand_automata.scripts.modules

import io.github.fate_grand_automata.scripts.models.CommandCard
import io.github.fate_grand_automata.scripts.models.FieldSlot
import io.github.fate_grand_automata.scripts.models.ServantPriorityPerWave
import io.github.fate_grand_automata.scripts.models.TeamSlot
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Unit tests for [orderNpsForOvercharge] — the pure function that reorders the NP firing
 * list so the highest-priority servant's NP fires last (for maximum overcharge).
 */
class DpsNpLastTest {
    // Deployed: slot A → team slot 1, slot B → team slot 2
    private val deployed: Map<FieldSlot, TeamSlot> = mapOf(
        FieldSlot.A to TeamSlot.list[0],
        FieldSlot.B to TeamSlot.list[1],
    )

    // Default servant priority: team slot 1 is highest priority (fires first in priority list).
    private val defaultPriority = ServantPriorityPerWave.default

    @Test
    fun `dpsNpLast=true with 2 NPs moves DPS (slot A) to last`() {
        // NP.A corresponds to FieldSlot.A which maps to TeamSlot[0] (highest priority).
        // NP.B corresponds to FieldSlot.B.
        // With dpsNpLast=true, NP.A should fire last, NP.B first.
        val allNps = linkedSetOf(CommandCard.NP.A, CommandCard.NP.B)
        val result = orderNpsForOvercharge(
            allNps = allNps,
            dpsNpLast = true,
            useServantPriority = listOf(true),
            servantPriority = defaultPriority,
            deployed = deployed,
            waveIndex = 0,
        )
        assertEquals(listOf(CommandCard.NP.B, CommandCard.NP.A), result)
    }

    @Test
    fun `dpsNpLast=false preserves original order`() {
        val allNps = linkedSetOf(CommandCard.NP.A, CommandCard.NP.B)
        val result = orderNpsForOvercharge(
            allNps = allNps,
            dpsNpLast = false,
            useServantPriority = listOf(true),
            servantPriority = defaultPriority,
            deployed = deployed,
            waveIndex = 0,
        )
        assertEquals(listOf(CommandCard.NP.A, CommandCard.NP.B), result)
    }

    @Test
    fun `single NP with dpsNpLast=true is not reordered`() {
        val allNps = linkedSetOf(CommandCard.NP.A)
        val result = orderNpsForOvercharge(
            allNps = allNps,
            dpsNpLast = true,
            useServantPriority = listOf(true),
            servantPriority = defaultPriority,
            deployed = deployed,
            waveIndex = 0,
        )
        assertEquals(listOf(CommandCard.NP.A), result)
    }

    @Test
    fun `dpsNpLast=true without servant priority uses default field slot order (A is DPS)`() {
        // useServantPriority=false → FieldSlot.list order (A, B, C) → slot A is DPS.
        val allNps = linkedSetOf(CommandCard.NP.A, CommandCard.NP.B)
        val result = orderNpsForOvercharge(
            allNps = allNps,
            dpsNpLast = true,
            useServantPriority = listOf(false),
            servantPriority = defaultPriority,
            deployed = deployed,
            waveIndex = 0,
        )
        assertEquals(listOf(CommandCard.NP.B, CommandCard.NP.A), result)
    }

    @Test
    fun `dpsNpLast=true with 3 NPs moves slot A NP to last`() {
        val allDeployed = mapOf(
            FieldSlot.A to TeamSlot.list[0],
            FieldSlot.B to TeamSlot.list[1],
            FieldSlot.C to TeamSlot.list[2],
        )
        val allNps = linkedSetOf(CommandCard.NP.A, CommandCard.NP.B, CommandCard.NP.C)
        val result = orderNpsForOvercharge(
            allNps = allNps,
            dpsNpLast = true,
            useServantPriority = listOf(true),
            servantPriority = defaultPriority,
            deployed = allDeployed,
            waveIndex = 0,
        )
        assertEquals(CommandCard.NP.A, result.last(), "DPS NP (slot A, highest priority) must be last")
        assertEquals(3, result.size)
    }
}
