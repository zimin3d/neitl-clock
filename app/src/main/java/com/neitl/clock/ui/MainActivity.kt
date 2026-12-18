package com.neitl.clock.ui

import android.Manifest
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.text.InputFilter
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import android.app.Activity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.neitl.clock.alarm.AlarmScheduler
import com.neitl.clock.data.AlarmItem
import com.neitl.clock.data.LapEntry
import com.neitl.clock.data.Prefs
import com.neitl.clock.util.ClockUtils

class MainActivity : Activity() {

    private enum class Tab { ALARMS, TIMER, STOPWATCH }

    private lateinit var prefs: Prefs
    private var theme: ThemePalette = ThemeManager.palette(ThemeId.OLED)
    private val mainHandler = Handler(Looper.getMainLooper())

    private var activeTab: Tab = Tab.ALARMS
    private var alarms: MutableList<AlarmItem> = mutableListOf()

    // Timer state
    private var timerTotalMillis: Long = Prefs.DEFAULT_TIMER_MS
    private var timerRemainingMillis: Long = Prefs.DEFAULT_TIMER_MS
    private var timerEndAtMillis: Long = 0L
    private var timerRunning: Boolean = false

    // Stopwatch state
    private var swRunning: Boolean = false
    private var swAccumulatedMillis: Long = 0L
    private var swStartedElapsed: Long = 0L
    private var swLastLapTotal: Long = 0L
    private val swLaps: MutableList<LapEntry> = mutableListOf()

    // Root & chrome views
    private lateinit var rootLayout: LinearLayout
    private lateinit var exactAlarmBanner: TextView
    private lateinit var tabAlarmsBtn: TextView
    private lateinit var tabTimerBtn: TextView
    private lateinit var tabStopwatchBtn: TextView

    // Tab panes
    private lateinit var alarmsPane: LinearLayout
    private lateinit var timerPane: ScrollView
    private lateinit var stopwatchPane: LinearLayout

    // Alarms pane views
    private lateinit var nextAlarmStatus: TextView
    private lateinit var alarmsEmptyView: TextView
    private lateinit var alarmsRecycler: RecyclerView
    private lateinit var alarmsAdapter: AlarmsAdapter

    // Timer pane views
    private lateinit var timerStatusView: TextView
    private lateinit var timerDisplayView: TextView
    private lateinit var timerManualInput: EditText
    private lateinit var timerStartPauseBtn: TextView
    private lateinit var timerResetBtn: TextView

    // Stopwatch pane views
    private lateinit var swDisplayView: TextView
    private lateinit var swStartPauseBtn: TextView
    private lateinit var swLapBtn: TextView
    private lateinit var swResetBtn: TextView
    private lateinit var swLapsEmptyView: TextView
    private lateinit var swLapsRecycler: RecyclerView
    private lateinit var lapsAdapter: LapsAdapter

    private val alarmCountdownTicker = object : Runnable {
        override fun run() {
            if (!isFinishing && !isDestroyed && activeTab == Tab.ALARMS) {
                refreshAlarmStatus()
                alarmsAdapter.notifyDataSetChanged()
                mainHandler.postDelayed(this, 30_000L)
            }
        }
    }

    private val timerTicker = object : Runnable {
        override fun run() {
            if (!timerRunning || isFinishing || isDestroyed) return
            val rem = (timerEndAtMillis - System.currentTimeMillis()).coerceAtLeast(0L)
            timerRemainingMillis = rem
            updateTimerUi()
            if (rem <= 0L) {
                timerRunning = false
                timerEndAtMillis = 0L
                prefs.saveTimerState(timerTotalMillis, 0L, 0L, false)
                updateTimerUi()
            } else {
                mainHandler.postDelayed(this, 200L)
            }
        }
    }

    private val stopwatchTicker = object : Runnable {
        override fun run() {
            if (!swRunning || isFinishing || isDestroyed) return
            updateStopwatchDisplay()
            mainHandler.postDelayed(this, 33L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        prefs.adoptSyncedThemeIfNotOverridden(intent?.getStringExtra(EXTRA_THEME))
        prefs.adoptSyncedTypography(intent)
        theme = ThemeManager.palette(prefs.getThemeId())
        ThemeManager.applySystemBars(this, theme)

        if (savedInstanceState != null) {
            activeTab = Tab.entries.getOrElse(savedInstanceState.getInt(STATE_TAB, 0)) { Tab.ALARMS }
            swRunning = savedInstanceState.getBoolean(STATE_SW_RUNNING, false)
            swAccumulatedMillis = savedInstanceState.getLong(STATE_SW_ACCUM, 0L)
            swStartedElapsed = savedInstanceState.getLong(STATE_SW_STARTED, 0L)
            swLastLapTotal = savedInstanceState.getLong(STATE_SW_LAST_LAP, 0L)
        }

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

        loadAlarmsFromPrefs()
        syncTimerFromPrefs()
        selectTab(activeTab)
        updateStopwatchUi()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val themeChanged = prefs.adoptSyncedThemeIfNotOverridden(intent.getStringExtra(EXTRA_THEME))
        val typoChanged = prefs.adoptSyncedTypography(intent)
        if (themeChanged) {
            recreate()
            return
        }
        if (typoChanged) {
            ThemeManager.applyTypography(rootLayout, prefs.getFontScale(), prefs.isBoldText())
            alarmsAdapter.notifyDataSetChanged()
            lapsAdapter.notifyDataSetChanged()
        }
        if (intent.action == "android.intent.action.SHOW_ALARMS") {
            selectTab(Tab.ALARMS)
        }
    }

    override fun onResume() {
        super.onResume()
        updateExactAlarmBanner()
        loadAlarmsFromPrefs()
        syncTimerFromPrefs()
        restartActiveTickers()
    }

    override fun onPause() {
        super.onPause()
        mainHandler.removeCallbacks(alarmCountdownTicker)
        mainHandler.removeCallbacks(timerTicker)
        mainHandler.removeCallbacks(stopwatchTicker)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(STATE_TAB, activeTab.ordinal)
        outState.putBoolean(STATE_SW_RUNNING, swRunning)
        outState.putLong(STATE_SW_ACCUM, swAccumulatedMillis)
        outState.putLong(STATE_SW_STARTED, swStartedElapsed)
        outState.putLong(STATE_SW_LAST_LAP, swLastLapTotal)
    }

    override fun onDestroy() {
        mainHandler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    private fun applyRootPadding(barsLeft: Int, barsTop: Int, barsRight: Int, barsBottom: Int) {
        val cfg = resources.configuration
        val w = cfg.screenWidthDp
        val shortH = cfg.screenHeightDp < 460
        val hPad = when {
            w >= 640 && !shortH -> ((w - 540) / 2).coerceAtLeast(24)
            w <= 340 -> 12
            else -> 16
        }
        val vPad = if (shortH) 8 else 12
        rootLayout.setPadding(
            barsLeft + dp(hPad),
            barsTop + dp(vPad),
            barsRight + dp(hPad),
            barsBottom + dp(vPad)
        )
    }

    private fun buildUi() {
        val cfg = resources.configuration
        val compactW = cfg.screenWidthDp <= 340
        val shortH = cfg.screenHeightDp < 460
        val density = resources.displayMetrics.density

        rootLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(theme.bg)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.MATCH_PARENT
            )
        }
        applyRootPadding(0, 0, 0, 0)

        // Top bar: NEITL // ЧАСЫ + theme switcher
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(if (shortH) 6 else 10))
        }
        val headerTitle = TextView(this).apply {
            typeface = Typeface.MONOSPACE
            textSize = if (shortH) 11.5f else 12.5f
            letterSpacing = 0.08f
            text = "NEITL // ЧАСЫ"
            setTextColor(theme.textSecondary)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val btnTheme = TextView(this).apply {
            typeface = Typeface.MONOSPACE
            textSize = if (compactW) 15f else if (shortH) 11f else 11.5f
            text = if (compactW) "◐" else "[ТЕМА]"
            contentDescription = "Выбрать тему"
            gravity = Gravity.CENTER
            minWidth = dp(44)
            minHeight = dp(44)
            setTextColor(theme.textPrimary)
            background = ThemeManager.chipDrawable(theme, density)
            setPadding(dp(if (compactW) 10 else 12), dp(6), dp(if (compactW) 10 else 12), dp(6))
            ThemeManager.attachPressScale(this)
            setOnClickListener { showThemePicker() }
        }
        topBar.addView(headerTitle)
        topBar.addView(btnTheme)
        rootLayout.addView(topBar)

        // Exact alarm permission banner (API 31+ if revoked)
        exactAlarmBanner = TextView(this).apply {
            typeface = Typeface.MONOSPACE
            textSize = 11f
            text = "[→ РАЗРЕШИТЬ ТОЧНЫЕ БУДИЛЬНИКИ]"
            gravity = Gravity.CENTER
            minHeight = dp(44)
            setTextColor(theme.warn)
            background = ThemeManager.chipDrawable(theme, density, theme.warn)
            setPadding(dp(10), dp(8), dp(10), dp(8))
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(8)
            }
            ThemeManager.attachPressScale(this)
            setOnClickListener { openExactAlarmSettings() }
        }
        rootLayout.addView(exactAlarmBanner)

        // 3 terminal tabs
        val tabBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(if (shortH) 8 else 12)
            }
        }
        val tabTextSize = if (compactW) 10f else 11.5f
        tabAlarmsBtn = buildTabButton("БУДИЛЬНИК", tabTextSize) { selectTab(Tab.ALARMS) }
        tabTimerBtn = buildTabButton("ТАЙМЕР", tabTextSize) { selectTab(Tab.TIMER) }
        tabStopwatchBtn = buildTabButton("СЕКУНДОМЕР", tabTextSize) { selectTab(Tab.STOPWATCH) }

        tabBar.addView(tabAlarmsBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginEnd = dp(4)
        })
        tabBar.addView(tabTimerBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginStart = dp(2)
            marginEnd = dp(2)
        })
        tabBar.addView(tabStopwatchBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginStart = dp(4)
        })
        rootLayout.addView(tabBar)

        // Panes
        alarmsPane = buildAlarmsPane(compactW, density)
        timerPane = buildTimerPane(compactW, density)
        stopwatchPane = buildStopwatchPane(compactW, density)

        val paneLp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            0,
            1f
        )
        rootLayout.addView(alarmsPane, paneLp)
        rootLayout.addView(timerPane, paneLp)
        rootLayout.addView(stopwatchPane, paneLp)
    }

    private fun buildTabButton(title: String, textSizeSp: Float, onClick: () -> Unit): TextView {
        return TextView(this).apply {
            typeface = Typeface.MONOSPACE
            textSize = textSizeSp
            text = title
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            gravity = Gravity.CENTER
            minHeight = dp(44)
            setPadding(dp(4), dp(8), dp(4), dp(8))
            ThemeManager.attachPressScale(this)
            setOnClickListener {
                it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                onClick()
            }
        }
    }

    private fun buildAlarmsPane(compactW: Boolean, density: Float): LinearLayout {
        val pane = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        val statusRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(10)
            }
        }

        nextAlarmStatus = TextView(this).apply {
            typeface = Typeface.MONOSPACE
            textSize = if (compactW) 11f else 12f
            setTextColor(theme.textSecondary)
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(8)
            }
        }

        val btnAdd = TextView(this).apply {
            typeface = Typeface.MONOSPACE
            textSize = if (compactW) 11.5f else 12f
            text = "[+ НОВЫЙ]"
            gravity = Gravity.CENTER
            minHeight = dp(44)
            setTextColor(theme.accent)
            background = ThemeManager.highlightedChipDrawable(theme, density, theme.accent)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            ThemeManager.attachPressScale(this)
            setOnClickListener {
                it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                showAlarmEditorDialog(existing = null)
            }
        }

        statusRow.addView(nextAlarmStatus)
        statusRow.addView(btnAdd)
        pane.addView(statusRow)

        alarmsEmptyView = TextView(this).apply {
            typeface = Typeface.MONOSPACE
            textSize = 13f
            text = "Нет будильников.\nНажмите [+ НОВЫЙ], чтобы добавить."
            setTextColor(theme.textMuted)
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(36), dp(16), dp(36))
            visibility = View.GONE
        }
        pane.addView(alarmsEmptyView)

        alarmsAdapter = AlarmsAdapter(
            onToggle = { item -> toggleAlarm(item) },
            onEdit = { item -> showAlarmEditorDialog(item) },
            onDelete = { item -> confirmDeleteAlarm(item) }
        )
        alarmsRecycler = RecyclerView(this).apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            adapter = alarmsAdapter
            itemAnimator = null
            overScrollMode = View.OVER_SCROLL_NEVER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }
        pane.addView(alarmsRecycler)
        return pane
    }

    private fun buildTimerPane(compactW: Boolean, density: Float): ScrollView {
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            overScrollMode = View.OVER_SCROLL_NEVER
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = ThemeManager.surfaceCardDrawable(theme, density)
            setPadding(dp(16), dp(22), dp(16), dp(22))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(14)
            }
        }

        timerStatusView = TextView(this).apply {
            typeface = Typeface.MONOSPACE
            textSize = 11.5f
            letterSpacing = 0.1f
            setTextColor(theme.textSecondary)
            gravity = Gravity.CENTER
        }
        timerDisplayView = TextView(this).apply {
            typeface = Typeface.MONOSPACE
            textSize = if (compactW) 42f else 52f
            setTextColor(theme.textPrimary)
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(8)
            }
        }
        card.addView(timerStatusView)
        card.addView(timerDisplayView)
        content.addView(card)

        // Quick presets: 1м, 5м, 10м, 15м, 30м
        val presetsLabel = TextView(this).apply {
            typeface = Typeface.MONOSPACE
            textSize = 11f
            text = "БЫСТРЫЕ ПРЕСЕТЫ"
            letterSpacing = 0.08f
            setTextColor(theme.textMuted)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(6)
            }
        }
        content.addView(presetsLabel)

        val presetsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(14)
            }
        }
        val presets = listOf(1, 5, 10, 15, 30)
        presets.forEachIndexed { idx, mins ->
            val chip = TextView(this).apply {
                typeface = Typeface.MONOSPACE
                textSize = if (compactW) 11.5f else 12.5f
                text = "${mins}м"
                gravity = Gravity.CENTER
                minHeight = dp(44)
                setTextColor(theme.textPrimary)
                background = ThemeManager.chipDrawable(theme, density)
                ThemeManager.attachPressScale(this)
                setOnClickListener {
                    it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                    applyTimerPreset(mins * 60_000L)
                }
            }
            val lp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                if (idx > 0) marginStart = dp(4)
            }
            presetsRow.addView(chip, lp)
        }
        content.addView(presetsRow)

        // Manual MM:SS input
        val inputRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(16)
            }
        }
        timerManualInput = EditText(this).apply {
            typeface = Typeface.MONOSPACE
            textSize = 14f
            hint = "MM:SS (напр. 07:30)"
            setHintTextColor(theme.textMuted)
            setTextColor(theme.textPrimary)
            inputType = InputType.TYPE_CLASS_DATETIME or InputType.TYPE_DATETIME_VARIATION_TIME
            filters = arrayOf(InputFilter.LengthFilter(8))
            background = ThemeManager.inputDrawable(theme, density)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            minHeight = dp(44)
            isSingleLine = true
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(8)
            }
        }
        val btnSetManual = TextView(this).apply {
            typeface = Typeface.MONOSPACE
            textSize = 12f
            text = "[ЗАДАТЬ]"
            gravity = Gravity.CENTER
            minHeight = dp(44)
            setTextColor(theme.textPrimary)
            background = ThemeManager.chipDrawable(theme, density)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            ThemeManager.attachPressScale(this)
            setOnClickListener {
                it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                val parsed = ClockUtils.parseTimerInput(timerManualInput.text.toString())
                if (parsed == null) {
                    Toast.makeText(this@MainActivity, "Введите время в формате MM:SS", Toast.LENGTH_SHORT).show()
                } else {
                    timerManualInput.setText("")
                    applyTimerPreset(parsed)
                }
            }
        }
        inputRow.addView(timerManualInput)
        inputRow.addView(btnSetManual)
        content.addView(inputRow)

        // Start/Pause + Reset controls
        val controlsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        timerStartPauseBtn = TextView(this).apply {
            typeface = Typeface.MONOSPACE
            textSize = 14f
            gravity = Gravity.CENTER
            minHeight = dp(52)
            setPadding(dp(12), dp(12), dp(12), dp(12))
            ThemeManager.attachPressScale(this)
            setOnClickListener {
                it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                toggleTimerRun()
            }
        }
        timerResetBtn = TextView(this).apply {
            typeface = Typeface.MONOSPACE
            textSize = 14f
            text = "[СБРОС]"
            gravity = Gravity.CENTER
            minHeight = dp(52)
            setTextColor(theme.textPrimary)
            background = ThemeManager.chipDrawable(theme, density)
            setPadding(dp(12), dp(12), dp(12), dp(12))
            ThemeManager.attachPressScale(this)
            setOnClickListener {
                it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                resetTimer()
            }
        }
        controlsRow.addView(timerStartPauseBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.4f).apply {
            marginEnd = dp(8)
        })
        controlsRow.addView(timerResetBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        content.addView(controlsRow)

        scroll.addView(content)
        return scroll
    }

    private fun buildStopwatchPane(compactW: Boolean, density: Float): LinearLayout {
        val pane = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = ThemeManager.surfaceCardDrawable(theme, density)
            setPadding(dp(14), dp(22), dp(14), dp(22))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(12)
            }
        }
        swDisplayView = TextView(this).apply {
            typeface = Typeface.MONOSPACE
            textSize = if (compactW) 36f else 46f
            setTextColor(theme.textPrimary)
            gravity = Gravity.CENTER
            maxLines = 1
            text = "00:00.00"
        }
        card.addView(swDisplayView)
        pane.addView(card)

        // Controls: Start/Pause, Lap, Reset
        val controlsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(12)
            }
        }
        swStartPauseBtn = TextView(this).apply {
            typeface = Typeface.MONOSPACE
            textSize = if (compactW) 12f else 13f
            gravity = Gravity.CENTER
            minHeight = dp(48)
            ThemeManager.attachPressScale(this)
            setOnClickListener {
                it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                toggleStopwatch()
            }
        }
        swLapBtn = TextView(this).apply {
            typeface = Typeface.MONOSPACE
            textSize = if (compactW) 12f else 13f
            text = "[КРУГ]"
            gravity = Gravity.CENTER
            minHeight = dp(48)
            setTextColor(theme.textPrimary)
            background = ThemeManager.chipDrawable(theme, density)
            ThemeManager.attachPressScale(this)
            setOnClickListener {
                it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                recordStopwatchLap()
            }
        }
        swResetBtn = TextView(this).apply {
            typeface = Typeface.MONOSPACE
            textSize = if (compactW) 12f else 13f
            text = "[СБРОС]"
            gravity = Gravity.CENTER
            minHeight = dp(48)
            setTextColor(theme.textPrimary)
            background = ThemeManager.chipDrawable(theme, density)
            ThemeManager.attachPressScale(this)
            setOnClickListener {
                it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                resetStopwatch()
            }
        }
        controlsRow.addView(swStartPauseBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.2f).apply {
            marginEnd = dp(6)
        })
        controlsRow.addView(swLapBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginEnd = dp(6)
        })
        controlsRow.addView(swResetBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        pane.addView(controlsRow)

        swLapsEmptyView = TextView(this).apply {
            typeface = Typeface.MONOSPACE
            textSize = 12f
            text = "Кругов пока нет"
            setTextColor(theme.textMuted)
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(24), dp(12), dp(24))
        }
        pane.addView(swLapsEmptyView)

        lapsAdapter = LapsAdapter()
        swLapsRecycler = RecyclerView(this).apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            adapter = lapsAdapter
            itemAnimator = null
            overScrollMode = View.OVER_SCROLL_NEVER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }
        pane.addView(swLapsRecycler)
        return pane
    }

    private fun selectTab(tab: Tab) {
        activeTab = tab
        val density = resources.displayMetrics.density

        fun styleTab(btn: TextView, selected: Boolean) {
            if (selected) {
                btn.setTextColor(theme.accent)
                btn.background = ThemeManager.highlightedChipDrawable(theme, density, theme.accent)
            } else {
                btn.setTextColor(theme.textSecondary)
                btn.background = ThemeManager.chipDrawable(theme, density)
            }
        }

        styleTab(tabAlarmsBtn, tab == Tab.ALARMS)
        styleTab(tabTimerBtn, tab == Tab.TIMER)
        styleTab(tabStopwatchBtn, tab == Tab.STOPWATCH)

        alarmsPane.visibility = if (tab == Tab.ALARMS) View.VISIBLE else View.GONE
        timerPane.visibility = if (tab == Tab.TIMER) View.VISIBLE else View.GONE
        stopwatchPane.visibility = if (tab == Tab.STOPWATCH) View.VISIBLE else View.GONE

        restartActiveTickers()
    }

    private fun restartActiveTickers() {
        mainHandler.removeCallbacks(alarmCountdownTicker)
        mainHandler.removeCallbacks(timerTicker)
        mainHandler.removeCallbacks(stopwatchTicker)

        if (activeTab == Tab.ALARMS) {
            refreshAlarmStatus()
            mainHandler.postDelayed(alarmCountdownTicker, 30_000L)
        }
        if (timerRunning) {
            mainHandler.post(timerTicker)
        }
        if (swRunning) {
            mainHandler.post(stopwatchTicker)
        }
    }

    // --- Alarms logic ---

    private fun loadAlarmsFromPrefs() {
        alarms = prefs.loadAlarms().toMutableList()
        alarmsAdapter.submitList(alarms.toList())
        alarmsEmptyView.visibility = if (alarms.isEmpty()) View.VISIBLE else View.GONE
        alarmsRecycler.visibility = if (alarms.isEmpty()) View.GONE else View.VISIBLE
        refreshAlarmStatus()
    }

    private fun refreshAlarmStatus() {
        val now = System.currentTimeMillis()
        val nextMillis = alarms
            .asSequence()
            .filter { it.enabled }
            .map { ClockUtils.computeNextTriggerMillis(it.hour, it.minute, it.repeatDays, now) }
            .minOrNull()

        nextAlarmStatus.text = if (nextMillis != null) {
            "СЛЕДУЮЩИЙ · ${ClockUtils.formatCountdown(nextMillis - now)}"
        } else {
            "НЕТ АКТИВНЫХ БУДИЛЬНИКОВ"
        }
    }

    private fun toggleAlarm(item: AlarmItem) {
        val updated = item.copy(enabled = !item.enabled)
        val idx = alarms.indexOfFirst { it.id == item.id }
        if (idx < 0) return
        alarms[idx] = updated
        prefs.saveAlarms(alarms)
        if (updated.enabled) {
            requestNotificationPermissionIfNeeded()
            val triggerAt = AlarmScheduler.scheduleAlarm(this, updated)
            val countdown = ClockUtils.formatCountdown(triggerAt - System.currentTimeMillis())
            Toast.makeText(this, "Будильник $countdown", Toast.LENGTH_SHORT).show()
        } else {
            AlarmScheduler.cancelAlarm(this, updated.id)
        }
        loadAlarmsFromPrefs()
    }

    private fun saveAlarm(item: AlarmItem) {
        val idx = alarms.indexOfFirst { it.id == item.id }
        if (idx >= 0) {
            alarms[idx] = item
        } else {
            alarms.add(item)
        }
        prefs.saveAlarms(alarms)
        if (item.enabled) {
            requestNotificationPermissionIfNeeded()
            val triggerAt = AlarmScheduler.scheduleAlarm(this, item)
            val countdown = ClockUtils.formatCountdown(triggerAt - System.currentTimeMillis())
            Toast.makeText(this, "Будильник $countdown", Toast.LENGTH_SHORT).show()
        } else {
            AlarmScheduler.cancelAlarm(this, item.id)
        }
        loadAlarmsFromPrefs()
    }

    private fun deleteAlarm(item: AlarmItem) {
        AlarmScheduler.cancelAlarm(this, item.id)
        alarms.removeAll { it.id == item.id }
        prefs.saveAlarms(alarms)
        loadAlarmsFromPrefs()
    }

    private fun confirmDeleteAlarm(item: AlarmItem) {
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Удалить будильник ${ClockUtils.formatTime(item.hour, item.minute)}?")
            .setPositiveButton("Удалить") { _, _ -> deleteAlarm(item) }
            .setNegativeButton("Отмена", null)
            .show()
    }

    private fun showAlarmEditorDialog(existing: AlarmItem?) {
        val density = resources.displayMetrics.density
        var editHour = existing?.hour ?: 7
        var editMinute = existing?.minute ?: 0
        val selectedDays = (existing?.repeatDays ?: emptySet()).toMutableSet()

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(theme.surface)
            setPadding(dp(16), dp(16), dp(16), dp(16))
        }

        val titleView = TextView(this).apply {
            typeface = Typeface.MONOSPACE
            textSize = 13f
            letterSpacing = 0.08f
            text = if (existing == null) "НОВЫЙ БУДИЛЬНИК" else "РЕДАКТИРОВАТЬ БУДИЛЬНИК"
            setTextColor(theme.accent)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(14)
            }
        }
        container.addView(titleView)

        // Time selector row: [-] HH [+] : [-] MM [+]
        val timeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(14)
            }
        }

        val hourDisplay = TextView(this).apply {
            typeface = Typeface.MONOSPACE
            textSize = 28f
            setTextColor(theme.textPrimary)
            gravity = Gravity.CENTER
            minWidth = dp(48)
            text = String.format("%02d", editHour)
        }
        val minDisplay = TextView(this).apply {
            typeface = Typeface.MONOSPACE
            textSize = 28f
            setTextColor(theme.textPrimary)
            gravity = Gravity.CENTER
            minWidth = dp(48)
            text = String.format("%02d", editMinute)
        }

        fun makeStepBtn(label: String, onStep: () -> Unit): TextView = TextView(this).apply {
            typeface = Typeface.MONOSPACE
            textSize = 18f
            text = label
            gravity = Gravity.CENTER
            minWidth = dp(40)
            minHeight = dp(44)
            setTextColor(theme.textPrimary)
            background = ThemeManager.chipDrawable(theme, density)
            ThemeManager.attachPressScale(this)
            setOnClickListener {
                it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                onStep()
            }
        }

        val colonView = TextView(this).apply {
            typeface = Typeface.MONOSPACE
            textSize = 28f
            text = ":"
            setTextColor(theme.textSecondary)
            setPadding(dp(6), 0, dp(6), 0)
        }

        timeRow.addView(makeStepBtn("-") {
            editHour = (editHour + 23) % 24
            hourDisplay.text = String.format("%02d", editHour)
        })
        timeRow.addView(hourDisplay)
        timeRow.addView(makeStepBtn("+") {
            editHour = (editHour + 1) % 24
            hourDisplay.text = String.format("%02d", editHour)
        })
        timeRow.addView(colonView)
        timeRow.addView(makeStepBtn("-") {
            editMinute = (editMinute + 59) % 60
            minDisplay.text = String.format("%02d", editMinute)
        })
        timeRow.addView(minDisplay)
        timeRow.addView(makeStepBtn("+") {
            editMinute = (editMinute + 1) % 60
            minDisplay.text = String.format("%02d", editMinute)
        })
        container.addView(timeRow)

        // Weekday selector: ПН..ВС
        val daysLabel = TextView(this).apply {
            typeface = Typeface.MONOSPACE
            textSize = 11f
            text = "ПОВТОР ПО ДНЯМ (пусто = один раз)"
            setTextColor(theme.textMuted)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(6)
            }
        }
        container.addView(daysLabel)

        val daysRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(14)
            }
        }
        for (isoDay in 1..7) {
            val dayBtn = TextView(this).apply {
                typeface = Typeface.MONOSPACE
                textSize = 10.5f
                text = ClockUtils.DAY_LABELS[isoDay - 1]
                gravity = Gravity.CENTER
                minHeight = dp(40)
                ThemeManager.attachPressScale(this)
            }
            fun updateDayStyle() {
                if (isoDay in selectedDays) {
                    dayBtn.setTextColor(theme.accent)
                    dayBtn.background = ThemeManager.highlightedChipDrawable(theme, density, theme.accent)
                } else {
                    dayBtn.setTextColor(theme.textSecondary)
                    dayBtn.background = ThemeManager.chipDrawable(theme, density)
                }
            }
            updateDayStyle()
            dayBtn.setOnClickListener {
                it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                if (isoDay in selectedDays) selectedDays.remove(isoDay) else selectedDays.add(isoDay)
                updateDayStyle()
            }
            val lp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                if (isoDay > 1) marginStart = dp(3)
            }
            daysRow.addView(dayBtn, lp)
        }
        container.addView(daysRow)

        // Label input
        val labelInput = EditText(this).apply {
            typeface = Typeface.MONOSPACE
            textSize = 13.5f
            hint = "Метка (необязательно)"
            setText(existing?.label.orEmpty())
            setHintTextColor(theme.textMuted)
            setTextColor(theme.textPrimary)
            filters = arrayOf(InputFilter.LengthFilter(64))
            background = ThemeManager.inputDrawable(theme, density)
            setPadding(dp(10), dp(10), dp(10), dp(10))
            isSingleLine = true
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(16)
            }
        }
        container.addView(labelInput)

        val dialog = AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setView(container)
            .create()

        val actionRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
        }
        if (existing != null) {
            val btnDel = TextView(this).apply {
                typeface = Typeface.MONOSPACE
                textSize = 12f
                text = "[УДАЛИТЬ]"
                gravity = Gravity.CENTER
                minHeight = dp(44)
                setTextColor(theme.danger)
                background = ThemeManager.chipDrawable(theme, density, theme.danger)
                setPadding(dp(10), dp(8), dp(10), dp(8))
                ThemeManager.attachPressScale(this)
                setOnClickListener {
                    dialog.dismiss()
                    deleteAlarm(existing)
                }
            }
            actionRow.addView(btnDel, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                marginEnd = dp(8)
            })
        }

        val btnCancel = TextView(this).apply {
            typeface = Typeface.MONOSPACE
            textSize = 12f
            text = "[ОТМЕНА]"
            gravity = Gravity.CENTER
            minHeight = dp(44)
            setTextColor(theme.textSecondary)
            background = ThemeManager.chipDrawable(theme, density)
            setPadding(dp(10), dp(8), dp(10), dp(8))
            ThemeManager.attachPressScale(this)
            setOnClickListener { dialog.dismiss() }
        }
        val btnSave = TextView(this).apply {
            typeface = Typeface.MONOSPACE
            textSize = 12f
            text = "[СОХРАНИТЬ]"
            gravity = Gravity.CENTER
            minHeight = dp(44)
            setTextColor(theme.accent)
            background = ThemeManager.highlightedChipDrawable(theme, density, theme.accent)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            ThemeManager.attachPressScale(this)
            setOnClickListener {
                val id = existing?.id ?: prefs.nextAlarmId()
                val label = labelInput.text.toString().trim().take(64)
                val item = AlarmItem(
                    id = id,
                    hour = editHour,
                    minute = editMinute,
                    repeatDays = selectedDays.toSet(),
                    label = label,
                    enabled = true
                )
                dialog.dismiss()
                saveAlarm(item)
            }
        }
        actionRow.addView(btnCancel, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            marginEnd = dp(8)
        })
        actionRow.addView(btnSave)
        container.addView(actionRow)

        dialog.show()
    }

    // --- Timer logic ---

    private fun syncTimerFromPrefs() {
        timerTotalMillis = prefs.getTimerTotalMillis()
        timerRunning = prefs.isTimerRunning()
        timerEndAtMillis = prefs.getTimerEndAtMillis()
        if (timerRunning) {
            val rem = timerEndAtMillis - System.currentTimeMillis()
            if (rem <= 0L) {
                timerRunning = false
                timerRemainingMillis = 0L
                timerEndAtMillis = 0L
                prefs.saveTimerState(timerTotalMillis, 0L, 0L, false)
            } else {
                timerRemainingMillis = rem
            }
        } else {
            timerRemainingMillis = prefs.getTimerRemainingMillis()
        }
        updateTimerUi()
    }

    private fun applyTimerPreset(durationMillis: Long) {
        AlarmScheduler.cancelTimer(this)
        mainHandler.removeCallbacks(timerTicker)
        timerRunning = false
        timerTotalMillis = durationMillis
        timerRemainingMillis = durationMillis
        timerEndAtMillis = 0L
        prefs.saveTimerState(timerTotalMillis, timerRemainingMillis, 0L, false)
        updateTimerUi()
    }

    private fun toggleTimerRun() {
        if (timerRunning) {
            val rem = (timerEndAtMillis - System.currentTimeMillis()).coerceAtLeast(0L)
            timerRunning = false
            timerRemainingMillis = rem
            timerEndAtMillis = 0L
            AlarmScheduler.cancelTimer(this)
            mainHandler.removeCallbacks(timerTicker)
            prefs.saveTimerState(timerTotalMillis, timerRemainingMillis, 0L, false)
            updateTimerUi()
        } else {
            val startFrom = if (timerRemainingMillis > 0L) timerRemainingMillis else timerTotalMillis
            if (startFrom <= 0L) {
                Toast.makeText(this, "Задайте время таймера", Toast.LENGTH_SHORT).show()
                return
            }
            requestNotificationPermissionIfNeeded()
            timerRemainingMillis = startFrom
            timerEndAtMillis = System.currentTimeMillis() + startFrom
            timerRunning = true
            prefs.saveTimerState(timerTotalMillis, timerRemainingMillis, timerEndAtMillis, true)
            AlarmScheduler.scheduleTimer(this, timerEndAtMillis)
            updateTimerUi()
            mainHandler.removeCallbacks(timerTicker)
            mainHandler.post(timerTicker)
        }
    }

    private fun resetTimer() {
        AlarmScheduler.cancelTimer(this)
        mainHandler.removeCallbacks(timerTicker)
        timerRunning = false
        timerRemainingMillis = timerTotalMillis
        timerEndAtMillis = 0L
        prefs.saveTimerState(timerTotalMillis, timerRemainingMillis, 0L, false)
        updateTimerUi()
    }

    private fun updateTimerUi() {
        val density = resources.displayMetrics.density
        timerDisplayView.text = ClockUtils.formatTimerMillis(timerRemainingMillis)
        timerStatusView.text = when {
            timerRunning -> "[● ИДЁТ]"
            timerRemainingMillis == 0L -> "[ЗАВЕРШЁН]"
            timerRemainingMillis < timerTotalMillis -> "[ПАУЗА]"
            else -> "[ГОТОВ]"
        }
        timerStatusView.setTextColor(if (timerRunning) theme.accent else theme.textSecondary)

        if (timerRunning) {
            timerStartPauseBtn.text = "[ПАУЗА]"
            timerStartPauseBtn.setTextColor(theme.warn)
            timerStartPauseBtn.background = ThemeManager.chipDrawable(theme, density, theme.warn)
        } else {
            timerStartPauseBtn.text = "[СТАРТ]"
            timerStartPauseBtn.setTextColor(theme.accent)
            timerStartPauseBtn.background = ThemeManager.highlightedChipDrawable(theme, density, theme.accent)
        }
    }

    // --- Stopwatch logic ---

    private fun currentStopwatchMillis(): Long {
        return if (swRunning) {
            swAccumulatedMillis + (SystemClock.elapsedRealtime() - swStartedElapsed).coerceAtLeast(0L)
        } else {
            swAccumulatedMillis
        }
    }

    private fun toggleStopwatch() {
        if (swRunning) {
            swAccumulatedMillis = currentStopwatchMillis()
            swRunning = false
            mainHandler.removeCallbacks(stopwatchTicker)
        } else {
            swStartedElapsed = SystemClock.elapsedRealtime()
            swRunning = true
            mainHandler.removeCallbacks(stopwatchTicker)
            mainHandler.post(stopwatchTicker)
        }
        updateStopwatchUi()
    }

    private fun recordStopwatchLap() {
        if (!swRunning && swAccumulatedMillis == 0L) return
        val total = currentStopwatchMillis()
        val delta = (total - swLastLapTotal).coerceAtLeast(0L)
        swLastLapTotal = total
        val entry = LapEntry(index = swLaps.size + 1, lapMillis = delta, totalMillis = total)
        swLaps.add(0, entry)
        lapsAdapter.submitList(swLaps.toList())
        swLapsRecycler.scrollToPosition(0)
        updateStopwatchUi()
    }

    private fun resetStopwatch() {
        swRunning = false
        swAccumulatedMillis = 0L
        swStartedElapsed = 0L
        swLastLapTotal = 0L
        swLaps.clear()
        lapsAdapter.submitList(emptyList())
        mainHandler.removeCallbacks(stopwatchTicker)
        updateStopwatchUi()
    }

    private fun updateStopwatchDisplay() {
        swDisplayView.text = ClockUtils.formatStopwatchMillis(currentStopwatchMillis())
    }

    private fun updateStopwatchUi() {
        val density = resources.displayMetrics.density
        updateStopwatchDisplay()
        if (swRunning) {
            swStartPauseBtn.text = "[ПАУЗА]"
            swStartPauseBtn.setTextColor(theme.warn)
            swStartPauseBtn.background = ThemeManager.chipDrawable(theme, density, theme.warn)
        } else {
            swStartPauseBtn.text = "[СТАРТ]"
            swStartPauseBtn.setTextColor(theme.accent)
            swStartPauseBtn.background = ThemeManager.highlightedChipDrawable(theme, density, theme.accent)
        }
        val hasLaps = swLaps.isNotEmpty()
        swLapsEmptyView.visibility = if (hasLaps) View.GONE else View.VISIBLE
        swLapsRecycler.visibility = if (hasLaps) View.VISIBLE else View.GONE
    }

    // --- Permissions & Theme ---

    private fun updateExactAlarmBanner() {
        exactAlarmBanner.visibility =
            if (AlarmScheduler.canScheduleExactAlarms(this)) View.GONE else View.VISIBLE
    }

    private fun openExactAlarmSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            try {
                val intent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                    data = Uri.fromParts("package", packageName, null)
                }
                startActivity(intent)
            } catch (_: Exception) {
                Toast.makeText(this, "Откройте Настройки → Будильники и напоминания", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            ActivityCompat.requestPermissions(
                this,
                arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                REQ_NOTIFICATIONS
            )
        }
    }

    private fun showThemePicker() {
        val themes = ThemeId.entries
        val current = prefs.getThemeId()
        val labels = themes.map { t ->
            if (t == current) "● ${t.label}" else "  ${t.label}"
        }.toTypedArray()

        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Тема NEITL Clock")
            .setItems(labels) { _, which ->
                val chosen = themes[which]
                if (chosen != current) {
                    prefs.setThemeId(chosen)
                    recreate()
                }
            }
            .show()
    }

    // --- Adapters (pooled drawables created in onCreateViewHolder) ---

    private inner class AlarmsAdapter(
        private val onToggle: (AlarmItem) -> Unit,
        private val onEdit: (AlarmItem) -> Unit,
        private val onDelete: (AlarmItem) -> Unit
    ) : RecyclerView.Adapter<AlarmsAdapter.VH>() {

        private var items: List<AlarmItem> = emptyList()

        fun submitList(list: List<AlarmItem>) {
            items = list
            notifyDataSetChanged()
        }

        override fun getItemCount(): Int = items.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val density = resources.displayMetrics.density
            val compactW = resources.configuration.screenWidthDp <= 340

            val card = LinearLayout(parent.context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = ThemeManager.surfaceCardDrawable(theme, density)
                setPadding(dp(12), dp(10), dp(10), dp(10))
                layoutParams = RecyclerView.LayoutParams(
                    RecyclerView.LayoutParams.MATCH_PARENT,
                    RecyclerView.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = dp(8)
                }
            }

            val leftCol = LinearLayout(parent.context).apply {
                orientation = LinearLayout.VERTICAL
                background = ThemeManager.rowRippleDrawable(theme)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = dp(8)
                }
            }

            val timeView = TextView(parent.context).apply {
                typeface = Typeface.MONOSPACE
                textSize = if (compactW) 24f else 28f
                maxLines = 1
            }
            val metaView = TextView(parent.context).apply {
                typeface = Typeface.MONOSPACE
                textSize = if (compactW) 10.5f else 11.5f
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
            }
            leftCol.addView(timeView)
            leftCol.addView(metaView)

            val toggleBtn = TextView(parent.context).apply {
                typeface = Typeface.MONOSPACE
                textSize = if (compactW) 11f else 11.5f
                gravity = Gravity.CENTER
                minWidth = dp(58)
                minHeight = dp(44)
                setPadding(dp(8), dp(6), dp(8), dp(6))
                ThemeManager.attachPressScale(this)
            }

            val deleteBtn = TextView(parent.context).apply {
                typeface = Typeface.MONOSPACE
                textSize = 13f
                text = "✕"
                contentDescription = "Удалить будильник"
                gravity = Gravity.CENTER
                minWidth = dp(40)
                minHeight = dp(44)
                setTextColor(theme.textMuted)
                background = ThemeManager.chipDrawable(theme, density)
                ThemeManager.attachPressScale(this)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    marginStart = dp(6)
                }
            }

            card.addView(leftCol)
            card.addView(toggleBtn)
            card.addView(deleteBtn)

            val enabledToggleBg = ThemeManager.highlightedChipDrawable(theme, density, theme.accent)
            val disabledToggleBg = ThemeManager.chipDrawable(theme, density)

            return VH(card, leftCol, timeView, metaView, toggleBtn, deleteBtn, enabledToggleBg, disabledToggleBg)
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val item = items[position]
            holder.timeView.text = ClockUtils.formatTime(item.hour, item.minute)
            holder.timeView.setTextColor(if (item.enabled) theme.textPrimary else theme.textMuted)

            val daysStr = ClockUtils.formatRepeatDays(item.repeatDays)
            val parts = ArrayList<String>(3)
            parts.add(daysStr)
            if (item.label.isNotBlank()) parts.add(item.label)
            if (item.enabled) {
                val now = System.currentTimeMillis()
                val next = ClockUtils.computeNextTriggerMillis(item.hour, item.minute, item.repeatDays, now)
                parts.add(ClockUtils.formatCountdown(next - now))
            }
            holder.metaView.text = parts.joinToString(" · ")
            holder.metaView.setTextColor(if (item.enabled) theme.textSecondary else theme.textMuted)

            if (item.enabled) {
                holder.toggleBtn.text = "[ВКЛ]"
                holder.toggleBtn.setTextColor(theme.accent)
                holder.toggleBtn.background = holder.enabledToggleBg
            } else {
                holder.toggleBtn.text = "[ВЫКЛ]"
                holder.toggleBtn.setTextColor(theme.textMuted)
                holder.toggleBtn.background = holder.disabledToggleBg
            }

            holder.leftCol.setOnClickListener { onEdit(item) }
            holder.toggleBtn.setOnClickListener {
                it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                onToggle(item)
            }
            holder.deleteBtn.setOnClickListener {
                it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                onDelete(item)
            }
            ThemeManager.applyTypography(holder.itemView, prefs.getFontScale(), prefs.isBoldText())
        }

        inner class VH(
            itemView: View,
            val leftCol: LinearLayout,
            val timeView: TextView,
            val metaView: TextView,
            val toggleBtn: TextView,
            val deleteBtn: TextView,
            val enabledToggleBg: Drawable,
            val disabledToggleBg: Drawable
        ) : RecyclerView.ViewHolder(itemView)
    }

    private inner class LapsAdapter : RecyclerView.Adapter<LapsAdapter.VH>() {

        private var items: List<LapEntry> = emptyList()

        fun submitList(list: List<LapEntry>) {
            items = list
            notifyDataSetChanged()
        }

        override fun getItemCount(): Int = items.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val density = resources.displayMetrics.density
            val row = LinearLayout(parent.context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = ThemeManager.surfaceCardDrawable(theme, density)
                setPadding(dp(12), dp(10), dp(12), dp(10))
                layoutParams = RecyclerView.LayoutParams(
                    RecyclerView.LayoutParams.MATCH_PARENT,
                    RecyclerView.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = dp(6)
                }
            }
            val indexView = TextView(parent.context).apply {
                typeface = Typeface.MONOSPACE
                textSize = 12f
                setTextColor(theme.textMuted)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.7f)
            }
            val deltaView = TextView(parent.context).apply {
                typeface = Typeface.MONOSPACE
                textSize = 13f
                setTextColor(theme.accent)
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.2f)
            }
            val totalView = TextView(parent.context).apply {
                typeface = Typeface.MONOSPACE
                textSize = 13f
                setTextColor(theme.textPrimary)
                gravity = Gravity.END
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.2f)
            }
            row.addView(indexView)
            row.addView(deltaView)
            row.addView(totalView)
            return VH(row, indexView, deltaView, totalView)
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val entry = items[position]
            holder.indexView.text = String.format("#%02d", entry.index)
            holder.deltaView.text = "+${ClockUtils.formatStopwatchMillis(entry.lapMillis)}"
            holder.totalView.text = ClockUtils.formatStopwatchMillis(entry.totalMillis)
            ThemeManager.applyTypography(holder.itemView, prefs.getFontScale(), prefs.isBoldText())
        }

        inner class VH(
            itemView: View,
            val indexView: TextView,
            val deltaView: TextView,
            val totalView: TextView
        ) : RecyclerView.ViewHolder(itemView)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    companion object {
        const val EXTRA_THEME = "com.neitl.EXTRA_THEME"
        private const val REQ_NOTIFICATIONS = 2001
        private const val STATE_TAB = "active_tab"
        private const val STATE_SW_RUNNING = "sw_running"
        private const val STATE_SW_ACCUM = "sw_accum"
        private const val STATE_SW_STARTED = "sw_started"
        private const val STATE_SW_LAST_LAP = "sw_last_lap"
    }
}
