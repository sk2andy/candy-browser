package dev.sk2andy.materialbrowser.data

internal object HistoryRetentionRules {
    val allowedDays = listOf(0, 1, 7, 30, 90, 365)

    fun normalizeDays(days: Int): Int = days.takeIf { it in allowedDays } ?: 0

    fun cutoff(days: Int, nowMillis: Long): Long? =
        normalizeDays(days).takeIf { it > 0 }?.let { nowMillis - it * 86_400_000L }
}
