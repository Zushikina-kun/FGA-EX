package io.github.fate_grand_automata.scripts.modules

import assertk.assertThat
import assertk.assertions.containsAll
import assertk.assertions.doesNotContain
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isTrue
import org.junit.jupiter.api.Test

class SkillCooldownTrackerTest {
    private val tracker = SkillCooldownTracker()

    @Test
    fun `skill is available before first use`() {
        assertThat(tracker.isAvailable('a', 0)).isTrue()
    }

    @Test
    fun `skill is unavailable immediately after use`() {
        tracker.recordSkillUsed('a', 0)
        assertThat(tracker.isAvailable('a', 0)).isFalse()
        assertThat(tracker.isAvailable('a', 5)).isFalse()
    }

    @Test
    fun `skill becomes available after cooldown`() {
        tracker.recordSkillUsed('a', 0)
        assertThat(tracker.isAvailable('a', SkillCooldownTracker.TYPICAL_COOLDOWN_MAX)).isTrue()
        assertThat(tracker.isAvailable('a', SkillCooldownTracker.TYPICAL_COOLDOWN_MAX + 1)).isTrue()
    }

    @Test
    fun `availableSkills filters out skills on cooldown`() {
        tracker.recordSkillUsed('a', 0)
        tracker.recordSkillUsed('d', 0)
        val available = tracker.availableSkills(0)
        assertThat(available).doesNotContain('a')
        assertThat(available).doesNotContain('d')
    }

    @Test
    fun `availableSkills includes all skills after reset`() {
        tracker.recordSkillUsed('a', 0)
        tracker.reset()
        val available = tracker.availableSkills(0)
        assertThat(available).containsAll('a', 'b', 'c', 'd', 'e', 'f', 'g', 'h', 'i')
    }

    @Test
    fun `reset clears all cooldown state`() {
        ('a'..'i').forEach { tracker.recordSkillUsed(it, 0) }
        tracker.reset()
        ('a'..'i').forEach { char ->
            assertThat(tracker.isAvailable(char, 0)).isTrue()
        }
    }

    @Test
    fun `availableTokens keeps NP and command spell tokens while gating skill letters`() {
        tracker.recordSkillUsed('a', 0)
        tracker.recordSkillUsed('l', 0)
        val tokens = tracker.availableTokens(0)
        assertThat(tokens).doesNotContain('a')
        assertThat(tokens).doesNotContain('l')
        assertThat(tokens).containsAll('b', 'k', '4', '5', '6', 'o')
    }

    @Test
    fun `availableTokens with nothing used is the full token list`() {
        assertThat(tracker.availableTokens(0)).isEqualTo(SkillCooldownTracker.ALL_TOKENS)
    }

    @Test
    fun `nextTurn advances monotonically and reset restarts the counter`() {
        assertThat(tracker.currentTurn).isEqualTo(0)
        assertThat(tracker.nextTurn()).isEqualTo(1)
        assertThat(tracker.nextTurn()).isEqualTo(2)
        assertThat(tracker.currentTurn).isEqualTo(2)
        tracker.reset()
        assertThat(tracker.currentTurn).isEqualTo(0)
    }

    @Test
    fun `recordSkillUsed defaults to the current turn`() {
        tracker.nextTurn()
        tracker.recordSkillUsed('a')
        assertThat(tracker.isAvailable('a', tracker.currentTurn)).isFalse()
        assertThat(tracker.isAvailable('a', tracker.currentTurn + SkillCooldownTracker.TYPICAL_COOLDOWN_MAX)).isTrue()
    }

    @Test
    fun `skillsUsedThisTurn returns tokens recorded on the current turn`() {
        tracker.nextTurn() // turnCounter = 1
        tracker.recordSkillUsed('a')
        tracker.recordSkillUsed('d')
        // Record 'b' on a previous turn — it must NOT appear in skillsUsedThisTurn.
        tracker.recordSkillUsed('b', 0)

        val used = tracker.skillsUsedThisTurn()
        assertThat(used).containsAll('a', 'd')
        assertThat(used).doesNotContain('b')
        assertThat(used.size).isEqualTo(2)
    }
}
