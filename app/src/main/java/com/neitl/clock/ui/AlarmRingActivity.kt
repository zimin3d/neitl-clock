package com.neitl.clock.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import android.app.Activity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.neitl.clock.alarm.AlarmRingingService
import com.neitl.clock.alarm.AlarmScheduler
import com.neitl.clock.data.Prefs
import com.neitl.clock.util.ClockUtils

class AlarmRingActivity : Activity() {

    private lateinit var prefs: Prefs
    private var theme: ThemePalette = ThemeManager.palette(ThemeId.OLED)

    private var alarmId: Int = -1
    private var alarmHour: Int = 0
    private var alarmMinute: Int = 0
    private var alarmLabel: String = ""
    private var isTimer: Boolean = false

    private lateinit var rootLayout: LinearLayout
    private lateinit var badgeView: TextView
    private lateinit var timeView: TextView
    private lateinit var labelView: TextView
    private lateinit var btnSnooze: TextView
    private lateinit var btnDismiss: TextView

    private val stopReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == AlarmScheduler.ACTION_RING_STOPPED && !isFinishing) {
                finish()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureLockScreenWindow()

        prefs = Prefs(this)
        theme = ThemeManager.palette(prefs.getThemeId())
        ThemeManager.applySystemBars(this, theme)

        extractExtras(intent)
        buildUi()
        ThemeManager.applyTypography(rootLayout, prefs.getFontScale(), prefs.isBoldText())
        setContentView(rootLayout)

        ViewCompat.setOnApplyWindowInsetsListener(rootLayout) { _, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            applyRootPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        ViewCompat.requestApplyInsets(rootLayout)

        ContextCompat.registerReceiver(
            this,
            stopReceiver,
            IntentFilter(AlarmScheduler.ACTION_RING_STOPPED),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        bindContent()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractExtras(intent)
        bindContent()
    }

    override fun onDestroy() {
        try {
            unregisterReceiver(stopReceiver)
        } catch (_: IllegalArgumentException) {
        }
        super.onDestroy()
    }

    private fun extractExtras(intent: Intent?) {
        alarmId = intent?.getIntExtra(AlarmScheduler.EXTRA_ALARM_ID, -1) ?: -1
        alarmHour = (intent?.getIntExtra(AlarmScheduler.EXTRA_ALARM_HOUR, 0) ?: 0).coerceIn(0, 23)
        alarmMinute = (intent?.getIntExtra(AlarmScheduler.EXTRA_ALARM_MINUTE, 0) ?: 0).coerceIn(0, 59)
        alarmLabel = intent?.getStringExtra(AlarmScheduler.EXTRA_ALARM_LABEL).orEmpty().take(64)
        isTimer = intent?.getBooleanExtra(AlarmScheduler.EXTRA_IS_TIMER, false) ?: false
    }

    private fun configureLockScreenWindow() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    private fun applyRootPadding(barsLeft: Int, barsTop: Int, barsRight: Int, barsBottom: Int) {
        val w = resources.configuration.screenWidthDp
        val hPad = if (w >= 640) ((w - 480) / 2).coerceAtLeast(24) else 20
        rootLayout.setPadding(
            barsLeft + dp(hPad),
            barsTop + dp(24),
            barsRight + dp(hPad),
            barsBottom + dp(24)
        )
    }

    private fun buildUi() {
        val density = resources.displayMetrics.density
        val compactW = resources.configuration.screenWidthDp <= 340

        rootLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setBackgroundColor(theme.bg)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.MATCH_PARENT
            )
        }
        applyRootPadding(0, 0, 0, 0)

        val topSpacer = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(1, 0, 1f)
        }
        rootLayout.addView(topSpacer)

        badgeView = TextView(this).apply {
            typeface = Typeface.MONOSPACE
            textSize = 13f
            letterSpacing = 0.12f
            setTextColor(theme.accent)
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(6), dp(12), dp(6))
            background = ThemeManager.surfaceCardDrawable(theme, density, theme.accent)
        }
        rootLayout.addView(badgeView)

        timeView = TextView(this).apply {
            typeface = Typeface.MONOSPACE
            textSize = if (compactW) 52f else 64f
            setTextColor(theme.textPrimary)
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(20)
            }
        }
        rootLayout.addView(timeView)

        labelView = TextView(this).apply {
            typeface = Typeface.MONOSPACE
            textSize = 15f
            setTextColor(theme.textSecondary)
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(8)
            }
        }
        rootLayout.addView(labelView)

        val midSpacer = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(1, 0, 1.2f)
        }
        rootLayout.addView(midSpacer)

        btnSnooze = TextView(this).apply {
            typeface = Typeface.MONOSPACE
            textSize = 15f
            text = "[ОТЛОЖИТЬ +5м]"
            gravity = Gravity.CENTER
            minHeight = dp(56)
            setTextColor(theme.warn)
            background = ThemeManager.chipDrawable(theme, density, theme.warn)
            setPadding(dp(16), dp(14), dp(16), dp(14))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(12)
            }
            ThemeManager.attachPressScale(this)
            setOnClickListener {
                it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                if (!isTimer && alarmId > 0) {
                    AlarmScheduler.scheduleSnooze(
                        applicationContext,
                        alarmId,
                        alarmHour,
                        alarmMinute,
                        alarmLabel,
                        snoozeMinutes = 5
                    )
                }
                stopService(Intent(applicationContext, AlarmRingingService::class.java))
                finish()
            }
        }
        rootLayout.addView(btnSnooze)

        btnDismiss = TextView(this).apply {
            typeface = Typeface.MONOSPACE
            textSize = 16f
            text = "[ВЫКЛЮЧИТЬ]"
            gravity = Gravity.CENTER
            minHeight = dp(60)
            setTextColor(theme.danger)
            background = ThemeManager.highlightedChipDrawable(theme, density, theme.danger)
            setPadding(dp(16), dp(16), dp(16), dp(16))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            ThemeManager.attachPressScale(this)
            setOnClickListener {
                it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                stopService(Intent(applicationContext, AlarmRingingService::class.java))
                finish()
            }
        }
        rootLayout.addView(btnDismiss)
    }

    private fun bindContent() {
        if (isTimer) {
            badgeView.text = "● ТАЙМЕР"
            timeView.text = "00:00"
            labelView.text = alarmLabel.ifBlank { "ТАЙМЕР ЗАВЕРШЁН" }
            btnSnooze.visibility = View.GONE
        } else {
            badgeView.text = "● БУДИЛЬНИК"
            timeView.text = ClockUtils.formatTime(alarmHour, alarmMinute)
            labelView.text = alarmLabel.ifBlank { "Пора вставать" }
            btnSnooze.visibility = if (alarmId > 0) View.VISIBLE else View.GONE
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
