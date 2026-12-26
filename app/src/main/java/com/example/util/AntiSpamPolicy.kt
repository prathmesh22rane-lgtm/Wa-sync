package com.example.util

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class SafetyStatus(
    val sentToday: Int,
    val dailyLimit: Int,
    val isDailyLimitReached: Boolean,
    val isWithinSafeHours: Boolean,
    val safeHoursEnabled: Boolean,
    val safeHourStart: Int,
    val safeHourEnd: Int,
    val messagesUntilCooldown: Int
)

object AntiSpamPolicy {
    fun todayKey(nowMillis: Long = System.currentTimeMillis()): String {
        val formatter = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        return formatter.format(Date(nowMillis))
    }

    fun isWithinSafeHours(
        hourOfDay: Int,
        enabled: Boolean,
        startHour: Int,
        endHour: Int
    ): Boolean {
        if (!enabled) return true
        val start = startHour.coerceIn(0, 23)
        val end = endHour.coerceIn(0, 23)
        return when {
            start == end -> true
            start < end -> hourOfDay in start until end
            else -> hourOfDay >= start || hourOfDay < end
        }
    }

    fun currentHour(nowMillis: Long = System.currentTimeMillis()): Int {
        val cal = Calendar.getInstance()
        cal.timeInMillis = nowMillis
        return cal.get(Calendar.HOUR_OF_DAY)
    }

    fun shouldTriggerCooldown(
        sessionDispatchedSinceBreak: Int,
        batchSize: Int
    ): Boolean {
        if (batchSize <= 0 || sessionDispatchedSinceBreak <= 0) return false
        return sessionDispatchedSinceBreak >= batchSize
    }

    fun evaluate(
        sentToday: Int,
        dailyLimit: Int,
        safeHoursEnabled: Boolean,
        safeHourStart: Int,
        safeHourEnd: Int,
        batchSize: Int,
        sessionDispatchedSinceBreak: Int,
        nowMillis: Long = System.currentTimeMillis()
    ): SafetyStatus {
        val safeLimit = dailyLimit.coerceAtLeast(1)
        val safeBatch = batchSize.coerceAtLeast(1)
        val remainingInBatch = (safeBatch - (sessionDispatchedSinceBreak % safeBatch)).let {
            if (it == 0) safeBatch else it
        }
        return SafetyStatus(
            sentToday = sentToday.coerceAtLeast(0),
            dailyLimit = safeLimit,
            isDailyLimitReached = sentToday >= safeLimit,
            isWithinSafeHours = isWithinSafeHours(
                hourOfDay = currentHour(nowMillis),
                enabled = safeHoursEnabled,
                startHour = safeHourStart,
                endHour = safeHourEnd
            ),
            safeHoursEnabled = safeHoursEnabled,
            safeHourStart = safeHourStart.coerceIn(0, 23),
            safeHourEnd = safeHourEnd.coerceIn(0, 23),
            messagesUntilCooldown = remainingInBatch
        )
    }

    fun formatHour(hour: Int): String {
        val h = hour.coerceIn(0, 23)
        val amPm = if (h < 12) "AM" else "PM"
        val display = when {
            h == 0 -> 12
            h > 12 -> h - 12
            else -> h
        }
        return "$display:00 $amPm"
    }

    /**
     * Computes remaining countdown seconds using wall-clock time so Doze/sleep
     * throttling never drifts or freezes a queue timer.
     */
    fun computeRemainingSeconds(targetMillis: Long, nowMillis: Long = System.currentTimeMillis()): Int {
        val remainingMs = targetMillis - nowMillis
        if (remainingMs <= 0L) return 0
        return ((remainingMs + 999L) / 1000L).toInt()
    }

    fun formatDuration(seconds: Int): String {
        val safe = seconds.coerceAtLeast(0)
        return if (safe >= 60) {
            val m = safe / 60
            val s = safe % 60
            "${m}m ${s}s"
        } else {
            "${safe}s"
        }
    }

    fun formatTime(hour: Int, minute: Int): String {
        val h = hour.coerceIn(0, 23)
        val m = minute.coerceIn(0, 59)
        val amPm = if (h < 12) "AM" else "PM"
        val displayHour = when {
            h == 0 -> 12
            h > 12 -> h - 12
            else -> h
        }
        val mm = m.toString().padStart(2, '0')
        return "$displayHour:$mm $amPm"
    }

    fun computeBatchLimit(pendingCount: Int, dailyLimit: Int, sentToday: Int): Int {
        val remainingToday = (dailyLimit.coerceAtLeast(1) - sentToday.coerceAtLeast(0)).coerceAtLeast(0)
        return pendingCount.coerceAtLeast(0).coerceAtMost(remainingToday)
    }
}
