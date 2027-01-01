package dev.sk2andy.materialbrowser.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HistoryRetentionRulesTest {
    @Test
    fun `unlimited and invalid stored settings never prune`() {
        assertNull(HistoryRetentionRules.cutoff(0, 100_000L))
        assertNull(HistoryRetentionRules.cutoff(-1, 100_000L))
        assertNull(HistoryRetentionRules.cutoff(5, 100_000L))
    }

    @Test
    fun `retention durations use elapsed days`() {
        val now = 400L * 86_400_000L
        HistoryRetentionRules.allowedDays.filter { it > 0 }.forEach { days ->
            assertEquals(now - days * 86_400_000L, HistoryRetentionRules.cutoff(days, now))
        }
    }
}
