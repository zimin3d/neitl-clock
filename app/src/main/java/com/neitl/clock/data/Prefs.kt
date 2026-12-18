package com.neitl.clock.data

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import com.neitl.clock.ui.ThemeId
import com.neitl.clock.util.ClockUtils

class Prefs(context: Context) {

    private val sp: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getThemeId(): ThemeId = ThemeId.fromId(sp.getString(KEY_THEME_ID, ThemeId.OLED.id))

    fun hasExplicitTheme(): Boolean = sp.getBoolean(KEY_THEME_EXPLICIT, false)

    fun setThemeId(id: ThemeId, explicit: Boolean = true) {
        sp.edit()
            .putString(KEY_THEME_ID, id.id)
            .apply {
                if (explicit) putBoolean(KEY_THEME_EXPLICIT, true)
            }
            .apply()
    }

    /**
     * Adopts a theme synced from NEITL Launcher unless the user explicitly chose a theme in Clock.
     * Returns true if the active theme changed.
     */
    fun adoptSyncedThemeIfNotOverridden(themeIdStr: String?): Boolean {
        if (themeIdStr.isNullOrBlank() || hasExplicitTheme()) return false
        val incoming = ThemeId.entries.firstOrNull { it.id == themeIdStr } ?: return false
        if (incoming == getThemeId()) return false
        setThemeId(incoming, explicit = false)
        return true
    }

    fun getFontScale(): Float = sp.getFloat(KEY_FONT_SCALE, 1.0f).coerceIn(0.85f, 1.6f)

    fun isBoldText(): Boolean = sp.getBoolean(KEY_BOLD_TEXT, false)

    fun adoptSyncedTypography(intent: Intent?): Boolean {
        if (intent == null) return false
        var changed = false
        val editor = sp.edit()
        if (intent.hasExtra(EXTRA_FONT_SCALE)) {
            val scale = intent.getFloatExtra(EXTRA_FONT_SCALE, 1.0f).coerceIn(0.85f, 1.6f)
            if (scale != getFontScale()) {
                editor.putFloat(KEY_FONT_SCALE, scale)
                changed = true
            }
        }
        if (intent.hasExtra(EXTRA_BOLD_TEXT)) {
            val bold = intent.getBooleanExtra(EXTRA_BOLD_TEXT, false)
            if (bold != isBoldText()) {
                editor.putBoolean(KEY_BOLD_TEXT, bold)
                changed = true
            }
        }
        if (changed) editor.apply()
        return changed
    }

    fun loadAlarms(): List<AlarmItem> = ClockUtils.alarmsFromJson(sp.getString(KEY_ALARMS_JSON, null))

    fun saveAlarms(alarms: List<AlarmItem>) {
        val sorted = alarms.sortedWith(compareBy<AlarmItem> { it.hour }.thenBy { it.minute }.thenBy { it.id })
        sp.edit().putString(KEY_ALARMS_JSON, ClockUtils.alarmsToJson(sorted)).apply()
    }

    fun nextAlarmId(): Int {
        val next = sp.getInt(KEY_NEXT_ALARM_ID, 1).coerceAtLeast(1)
        sp.edit().putInt(KEY_NEXT_ALARM_ID, next + 1).apply()
        return next
    }

    // Timer state persistence (survives backgrounding / process death)
    fun getTimerTotalMillis(): Long = sp.getLong(KEY_TIMER_TOTAL_MS, DEFAULT_TIMER_MS)
    fun getTimerRemainingMillis(): Long = sp.getLong(KEY_TIMER_REMAINING_MS, DEFAULT_TIMER_MS)
    fun getTimerEndAtMillis(): Long = sp.getLong(KEY_TIMER_END_AT_MS, 0L)
    fun isTimerRunning(): Boolean = sp.getBoolean(KEY_TIMER_RUNNING, false)

    fun saveTimerState(totalMillis: Long, remainingMillis: Long, endAtMillis: Long, running: Boolean) {
        sp.edit()
            .putLong(KEY_TIMER_TOTAL_MS, totalMillis.coerceAtLeast(0L))
            .putLong(KEY_TIMER_REMAINING_MS, remainingMillis.coerceAtLeast(0L))
            .putLong(KEY_TIMER_END_AT_MS, endAtMillis.coerceAtLeast(0L))
            .putBoolean(KEY_TIMER_RUNNING, running)
            .apply()
    }

    companion object {
        private const val PREFS_NAME = "neitl_clock_prefs"
        private const val KEY_THEME_ID = "theme_id"
        private const val KEY_THEME_EXPLICIT = "theme_explicit"
        private const val KEY_FONT_SCALE = "font_scale"
        private const val KEY_BOLD_TEXT = "bold_text"
        const val EXTRA_FONT_SCALE = "com.neitl.EXTRA_FONT_SCALE"
        const val EXTRA_BOLD_TEXT = "com.neitl.EXTRA_BOLD_TEXT"
        private const val KEY_ALARMS_JSON = "alarms_json"
        private const val KEY_NEXT_ALARM_ID = "next_alarm_id"

        private const val KEY_TIMER_TOTAL_MS = "timer_total_ms"
        private const val KEY_TIMER_REMAINING_MS = "timer_remaining_ms"
        private const val KEY_TIMER_END_AT_MS = "timer_end_at_ms"
        private const val KEY_TIMER_RUNNING = "timer_running"
        const val DEFAULT_TIMER_MS = 5L * 60L * 1000L
    }
}
