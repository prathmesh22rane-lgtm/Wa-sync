package com.example.data

import android.content.Context
import com.example.util.AntiSpamPolicy
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class AppPreferences(
    val defaultCountryCode: String = "+91",
    val minDelaySeconds: Int = 12,
    val maxDelaySeconds: Int = 30,
    val targetApp: TargetApp = TargetApp.WHATSAPP,
    val autoAdvanceEnabled: Boolean = true,
    val autoMarkSentOnReturn: Boolean = true,
    val dailySendLimit: Int = 50,
    val batchSizeBeforeCooldown: Int = 15,
    val batchCooldownMinutes: Int = 5,
    val safeHoursEnabled: Boolean = true,
    val safeHourStart: Int = 9,
    val safeHourEnd: Int = 20,
    val keepScreenAwake: Boolean = true,
    val nativeScheduleModeEnabled: Boolean = false,
    val nativeScheduleHour: Int = 10,
    val nativeScheduleMinute: Int = 0,
    val nativeScheduleDelaySeconds: Int = 4,
    val todayDateKey: String = AntiSpamPolicy.todayKey(),
    val todaySentCount: Int = 0,
    val selectedTemplateId: Long? = null,
    val selectedGroupId: Long? = null
)

class PreferencesStore(context: Context) {
    private val prefs = context.getSharedPreferences("wavesend_prefs", Context.MODE_PRIVATE)

    private val _preferences = MutableStateFlow(loadPreferences())
    val preferences: StateFlow<AppPreferences> = _preferences.asStateFlow()

    private fun loadPreferences(): AppPreferences {
        val targetAppName = prefs.getString(KEY_TARGET_APP, TargetApp.WHATSAPP.name)
        val templateId = prefs.getLong(KEY_TEMPLATE_ID, -1L).takeIf { it > 0L }
        val groupId = prefs.getLong(KEY_GROUP_ID, -1L).takeIf { it > 0L }
        val minDelay = prefs.getInt(KEY_MIN_DELAY, 12).coerceIn(3, 120)
        val maxDelay = prefs.getInt(KEY_MAX_DELAY, 30).coerceIn(minDelay, 180)
        val currentDay = AntiSpamPolicy.todayKey()
        val storedDay = prefs.getString(KEY_TODAY_DATE, currentDay) ?: currentDay
        val storedSent = if (storedDay == currentDay) prefs.getInt(KEY_TODAY_SENT, 0).coerceAtLeast(0) else 0

        return AppPreferences(
            defaultCountryCode = prefs.getString(KEY_COUNTRY_CODE, "+91") ?: "+91",
            minDelaySeconds = minDelay,
            maxDelaySeconds = maxDelay,
            targetApp = TargetApp.entries.firstOrNull { it.name == targetAppName } ?: TargetApp.WHATSAPP,
            autoAdvanceEnabled = prefs.getBoolean(KEY_AUTO_ADVANCE, true),
            autoMarkSentOnReturn = prefs.getBoolean(KEY_AUTO_MARK_RETURN, true),
            dailySendLimit = prefs.getInt(KEY_DAILY_LIMIT, 50).coerceIn(5, 300),
            batchSizeBeforeCooldown = prefs.getInt(KEY_BATCH_SIZE, 15).coerceIn(5, 60),
            batchCooldownMinutes = prefs.getInt(KEY_COOLDOWN_MINS, 5).coerceIn(1, 30),
            safeHoursEnabled = prefs.getBoolean(KEY_SAFE_HOURS_ENABLED, true),
            safeHourStart = prefs.getInt(KEY_SAFE_HOUR_START, 9).coerceIn(0, 23),
            safeHourEnd = prefs.getInt(KEY_SAFE_HOUR_END, 20).coerceIn(0, 23),
            keepScreenAwake = prefs.getBoolean(KEY_KEEP_SCREEN_AWAKE, true),
            nativeScheduleModeEnabled = prefs.getBoolean(KEY_NATIVE_SCHEDULE_MODE, false),
            nativeScheduleHour = prefs.getInt(KEY_NATIVE_SCHEDULE_HOUR, 10).coerceIn(0, 23),
            nativeScheduleMinute = prefs.getInt(KEY_NATIVE_SCHEDULE_MINUTE, 0).coerceIn(0, 59),
            nativeScheduleDelaySeconds = prefs.getInt(KEY_NATIVE_SCHEDULE_DELAY, 4).coerceIn(2, 30),
            todayDateKey = currentDay,
            todaySentCount = storedSent,
            selectedTemplateId = templateId,
            selectedGroupId = groupId
        )
    }

    fun update(transform: (AppPreferences) -> AppPreferences) {
        val currentDay = AntiSpamPolicy.todayKey()
        val current = _preferences.value.let {
            if (it.todayDateKey == currentDay) it else it.copy(todayDateKey = currentDay, todaySentCount = 0)
        }
        val updated = transform(current).let { next ->
            val safeMin = next.minDelaySeconds.coerceIn(3, 120)
            val safeMax = next.maxDelaySeconds.coerceIn(safeMin, 180)
            val safeDaySent = if (next.todayDateKey == currentDay) next.todaySentCount.coerceAtLeast(0) else 0
            next.copy(
                minDelaySeconds = safeMin,
                maxDelaySeconds = safeMax,
                dailySendLimit = next.dailySendLimit.coerceIn(5, 300),
                batchSizeBeforeCooldown = next.batchSizeBeforeCooldown.coerceIn(5, 60),
                batchCooldownMinutes = next.batchCooldownMinutes.coerceIn(1, 30),
                safeHourStart = next.safeHourStart.coerceIn(0, 23),
                safeHourEnd = next.safeHourEnd.coerceIn(0, 23),
                nativeScheduleHour = next.nativeScheduleHour.coerceIn(0, 23),
                nativeScheduleMinute = next.nativeScheduleMinute.coerceIn(0, 59),
                nativeScheduleDelaySeconds = next.nativeScheduleDelaySeconds.coerceIn(2, 30),
                todayDateKey = currentDay,
                todaySentCount = safeDaySent
            )
        }
        prefs.edit()
            .putString(KEY_COUNTRY_CODE, updated.defaultCountryCode)
            .putInt(KEY_MIN_DELAY, updated.minDelaySeconds)
            .putInt(KEY_MAX_DELAY, updated.maxDelaySeconds)
            .putString(KEY_TARGET_APP, updated.targetApp.name)
            .putBoolean(KEY_AUTO_ADVANCE, updated.autoAdvanceEnabled)
            .putBoolean(KEY_AUTO_MARK_RETURN, updated.autoMarkSentOnReturn)
            .putInt(KEY_DAILY_LIMIT, updated.dailySendLimit)
            .putInt(KEY_BATCH_SIZE, updated.batchSizeBeforeCooldown)
            .putInt(KEY_COOLDOWN_MINS, updated.batchCooldownMinutes)
            .putBoolean(KEY_SAFE_HOURS_ENABLED, updated.safeHoursEnabled)
            .putInt(KEY_SAFE_HOUR_START, updated.safeHourStart)
            .putInt(KEY_SAFE_HOUR_END, updated.safeHourEnd)
            .putBoolean(KEY_KEEP_SCREEN_AWAKE, updated.keepScreenAwake)
            .putBoolean(KEY_NATIVE_SCHEDULE_MODE, updated.nativeScheduleModeEnabled)
            .putInt(KEY_NATIVE_SCHEDULE_HOUR, updated.nativeScheduleHour)
            .putInt(KEY_NATIVE_SCHEDULE_MINUTE, updated.nativeScheduleMinute)
            .putInt(KEY_NATIVE_SCHEDULE_DELAY, updated.nativeScheduleDelaySeconds)
            .putString(KEY_TODAY_DATE, updated.todayDateKey)
            .putInt(KEY_TODAY_SENT, updated.todaySentCount)
            .putLong(KEY_TEMPLATE_ID, updated.selectedTemplateId ?: -1L)
            .putLong(KEY_GROUP_ID, updated.selectedGroupId ?: -1L)
            .apply()
        _preferences.value = updated
    }

    fun incrementTodaySent(by: Int = 1) {
        update { it.copy(todaySentCount = it.todaySentCount + by.coerceAtLeast(1)) }
    }

    companion object {
        private const val KEY_COUNTRY_CODE = "country_code"
        private const val KEY_MIN_DELAY = "min_delay"
        private const val KEY_MAX_DELAY = "max_delay"
        private const val KEY_TARGET_APP = "target_app"
        private const val KEY_AUTO_ADVANCE = "auto_advance"
        private const val KEY_AUTO_MARK_RETURN = "auto_mark_return"
        private const val KEY_DAILY_LIMIT = "daily_limit"
        private const val KEY_BATCH_SIZE = "batch_size"
        private const val KEY_COOLDOWN_MINS = "cooldown_mins"
        private const val KEY_SAFE_HOURS_ENABLED = "safe_hours_enabled"
        private const val KEY_SAFE_HOUR_START = "safe_hour_start"
        private const val KEY_SAFE_HOUR_END = "safe_hour_end"
        private const val KEY_KEEP_SCREEN_AWAKE = "keep_screen_awake"
        private const val KEY_NATIVE_SCHEDULE_MODE = "native_schedule_mode"
        private const val KEY_NATIVE_SCHEDULE_HOUR = "native_schedule_hour"
        private const val KEY_NATIVE_SCHEDULE_MINUTE = "native_schedule_minute"
        private const val KEY_NATIVE_SCHEDULE_DELAY = "native_schedule_delay"
        private const val KEY_TODAY_DATE = "today_date_key"
        private const val KEY_TODAY_SENT = "today_sent_count"
        private const val KEY_TEMPLATE_ID = "selected_template_id"
        private const val KEY_GROUP_ID = "selected_group_id"
    }
}
