package com.example.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class AppPreferences(
    val defaultCountryCode: String = "",
    val minDelaySeconds: Int = 5,
    val maxDelaySeconds: Int = 12,
    val targetApp: TargetApp = TargetApp.WHATSAPP,
    val autoAdvanceEnabled: Boolean = true,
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
        val minDelay = prefs.getInt(KEY_MIN_DELAY, 5).coerceIn(1, 60)
        val maxDelay = prefs.getInt(KEY_MAX_DELAY, 12).coerceIn(minDelay, 120)
        return AppPreferences(
            defaultCountryCode = prefs.getString(KEY_COUNTRY_CODE, "").orEmpty(),
            minDelaySeconds = minDelay,
            maxDelaySeconds = maxDelay,
            targetApp = TargetApp.entries.firstOrNull { it.name == targetAppName } ?: TargetApp.WHATSAPP,
            autoAdvanceEnabled = prefs.getBoolean(KEY_AUTO_ADVANCE, true),
            selectedTemplateId = templateId,
            selectedGroupId = groupId
        )
    }

    fun update(transform: (AppPreferences) -> AppPreferences) {
        val updated = transform(_preferences.value).let { next ->
            val safeMin = next.minDelaySeconds.coerceIn(1, 60)
            val safeMax = next.maxDelaySeconds.coerceIn(safeMin, 120)
            next.copy(minDelaySeconds = safeMin, maxDelaySeconds = safeMax)
        }
        prefs.edit()
            .putString(KEY_COUNTRY_CODE, updated.defaultCountryCode)
            .putInt(KEY_MIN_DELAY, updated.minDelaySeconds)
            .putInt(KEY_MAX_DELAY, updated.maxDelaySeconds)
            .putString(KEY_TARGET_APP, updated.targetApp.name)
            .putBoolean(KEY_AUTO_ADVANCE, updated.autoAdvanceEnabled)
            .putLong(KEY_TEMPLATE_ID, updated.selectedTemplateId ?: -1L)
            .putLong(KEY_GROUP_ID, updated.selectedGroupId ?: -1L)
            .apply()
        _preferences.value = updated
    }

    companion object {
        private const val KEY_COUNTRY_CODE = "country_code"
        private const val KEY_MIN_DELAY = "min_delay"
        private const val KEY_MAX_DELAY = "max_delay"
        private const val KEY_TARGET_APP = "target_app"
        private const val KEY_AUTO_ADVANCE = "auto_advance"
        private const val KEY_TEMPLATE_ID = "selected_template_id"
        private const val KEY_GROUP_ID = "selected_group_id"
    }
}
