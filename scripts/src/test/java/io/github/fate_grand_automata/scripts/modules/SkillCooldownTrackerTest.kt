package io.github.fate_grand_automata.scripts.modules

import assertk.assertThat
import assertk.assertions.containsAll
import assertk.assertions.doesNotContain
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
}
