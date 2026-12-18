package com.neitl.clock.ui

import android.app.Activity
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.TextView
import androidx.core.view.WindowInsetsControllerCompat
import com.neitl.clock.R

enum class ThemeId(val id: String, val label: String) {
    OLED("oled", "AMOLED Чёрная"),
    GRAPHITE("graphite", "Графит (IPS)"),
    MIDNIGHT("midnight", "Полночь (Океан)"),
    NORD("nord", "Норд (Арктика)"),
    TERMINAL("terminal", "Терминал (Зелёная)"),
    AMBER("amber", "Янтарь (CRT)"),
    CRIMSON("crimson", "Рубин (Ночная)"),
    SYNTH("synth", "Неон (Фиолет)"),
    SEPIA("sepia", "Сепия (Тёплая)"),
    PAPER("paper", "Светлая (E-Ink)");

    companion object {
        fun fromId(id: String?): ThemeId = entries.firstOrNull { it.id == id } ?: OLED
    }
}

data class ThemePalette(
    val id: ThemeId,
    val isLight: Boolean,
    val bg: Int,
    val surface: Int,
    val chip: Int,
    val pressed: Int,
    val border: Int,
    val textPrimary: Int,
    val textSecondary: Int,
    val textMuted: Int,
    val accent: Int,
    val warn: Int,
    val danger: Int,
    val dropHighlight: Int
)

object ThemeManager {

    fun palette(id: ThemeId): ThemePalette = when (id) {
        ThemeId.OLED -> ThemePalette(
            id = id,
            isLight = false,
            bg = 0xFF000000.toInt(),
            surface = 0xFF0A0A0A.toInt(),
            chip = 0xFF0E0E0E.toInt(),
            pressed = 0xFF1E1E1E.toInt(),
            border = 0xFF2A2A2A.toInt(),
            textPrimary = 0xFFEDEDED.toInt(),
            textSecondary = 0xFF9A9A9A.toInt(),
            textMuted = 0xFF7A7A7A.toInt(),
            accent = 0xFF4ADE80.toInt(),
            warn = 0xFFFBBF24.toInt(),
            danger = 0xFFF87171.toInt(),
            dropHighlight = 0xFF102418.toInt()
        )
        ThemeId.GRAPHITE -> ThemePalette(
            id = id,
            isLight = false,
            bg = 0xFF121316.toInt(),
            surface = 0xFF181A1F.toInt(),
            chip = 0xFF1D2026.toInt(),
            pressed = 0xFF2B303A.toInt(),
            border = 0xFF333944.toInt(),
            textPrimary = 0xFFF2F4F8.toInt(),
            textSecondary = 0xFFA3ACB9.toInt(),
            textMuted = 0xFF8690A0.toInt(),
            accent = 0xFF60A5FA.toInt(),
            warn = 0xFFFBBF24.toInt(),
            danger = 0xFFF87171.toInt(),
            dropHighlight = 0xFF17263B.toInt()
        )
        ThemeId.TERMINAL -> ThemePalette(
            id = id,
            isLight = false,
            bg = 0xFF030A05.toInt(),
            surface = 0xFF07120A.toInt(),
            chip = 0xFF0A190E.toInt(),
            pressed = 0xFF14311C.toInt(),
            border = 0xFF1A3A22.toInt(),
            textPrimary = 0xFF86EFAC.toInt(),
            textSecondary = 0xFF4ADE80.toInt(),
            textMuted = 0xFF3E8E5A.toInt(),
            accent = 0xFF34D399.toInt(),
            warn = 0xFFFDE047.toInt(),
            danger = 0xFFF87171.toInt(),
            dropHighlight = 0xFF0F2F19.toInt()
        )
        ThemeId.AMBER -> ThemePalette(
            id = id,
            isLight = false,
            bg = 0xFF0B0702.toInt(),
            surface = 0xFF140D04.toInt(),
            chip = 0xFF1A1105.toInt(),
            pressed = 0xFF2F200A.toInt(),
            border = 0xFF36250D.toInt(),
            textPrimary = 0xFFFDE68A.toInt(),
            textSecondary = 0xFFF59E0B.toInt(),
            textMuted = 0xFFB07822.toInt(),
            accent = 0xFFFBBF24.toInt(),
            warn = 0xFFFB923C.toInt(),
            danger = 0xFFF87171.toInt(),
            dropHighlight = 0xFF2D1E08.toInt()
        )
        ThemeId.PAPER -> ThemePalette(
            id = id,
            isLight = true,
            bg = 0xFFF5F5F0.toInt(),
            surface = 0xFFECECE6.toInt(),
            chip = 0xFFE8E8E1.toInt(),
            pressed = 0xFFD6D6CE.toInt(),
            border = 0xFFBEBEB6.toInt(),
            textPrimary = 0xFF141414.toInt(),
            textSecondary = 0xFF4A4A4A.toInt(),
            textMuted = 0xFF666666.toInt(),
            accent = 0xFF116932.toInt(),
            warn = 0xFFB45309.toInt(),
            danger = 0xFFDC2626.toInt(),
            dropHighlight = 0xFFD8F0DF.toInt()
        )
        ThemeId.MIDNIGHT -> ThemePalette(
            id = id,
            isLight = false,
            bg = 0xFF060B16.toInt(),
            surface = 0xFF0C1426.toInt(),
            chip = 0xFF111C33.toInt(),
            pressed = 0xFF1B2B4B.toInt(),
            border = 0xFF233659.toInt(),
            textPrimary = 0xFFE8F1FC.toInt(),
            textSecondary = 0xFF93B4D8.toInt(),
            textMuted = 0xFF6482A6.toInt(),
            accent = 0xFF38BDF8.toInt(),
            warn = 0xFFFBBF24.toInt(),
            danger = 0xFFF87171.toInt(),
            dropHighlight = 0xFF112642.toInt()
        )
        ThemeId.NORD -> ThemePalette(
            id = id,
            isLight = false,
            bg = 0xFF1B2028.toInt(),
            surface = 0xFF232933.toInt(),
            chip = 0xFF2A313D.toInt(),
            pressed = 0xFF384252.toInt(),
            border = 0xFF434E60.toInt(),
            textPrimary = 0xFFECEFF4.toInt(),
            textSecondary = 0xFFA5B1C2.toInt(),
            textMuted = 0xFF7D8899.toInt(),
            accent = 0xFF88C0D0.toInt(),
            warn = 0xFFEBCB8B.toInt(),
            danger = 0xFFBF616A.toInt(),
            dropHighlight = 0xFF243844.toInt()
        )
        ThemeId.CRIMSON -> ThemePalette(
            id = id,
            isLight = false,
            bg = 0xFF0B0405.toInt(),
            surface = 0xFF16080A.toInt(),
            chip = 0xFF200C0F.toInt(),
            pressed = 0xFF361419.toInt(),
            border = 0xFF471B22.toInt(),
            textPrimary = 0xFFFDE8EA.toInt(),
            textSecondary = 0xFFD9949C.toInt(),
            textMuted = 0xFFA3646C.toInt(),
            accent = 0xFFF87171.toInt(),
            warn = 0xFFFB923C.toInt(),
            danger = 0xFFEF4444.toInt(),
            dropHighlight = 0xFF331116.toInt()
        )
        ThemeId.SYNTH -> ThemePalette(
            id = id,
            isLight = false,
            bg = 0xFF0B0714.toInt(),
            surface = 0xFF140D24.toInt(),
            chip = 0xFF1C1333.toInt(),
            pressed = 0xFF2D1E52.toInt(),
            border = 0xFF3B2866.toInt(),
            textPrimary = 0xFFF3E8FF.toInt(),
            textSecondary = 0xFFC4A7E7.toInt(),
            textMuted = 0xFF8E72B3.toInt(),
            accent = 0xFFC084FC.toInt(),
            warn = 0xFFFBBF24.toInt(),
            danger = 0xFFFB7185.toInt(),
            dropHighlight = 0xFF261745.toInt()
        )
        ThemeId.SEPIA -> ThemePalette(
            id = id,
            isLight = false,
            bg = 0xFF130F0B.toInt(),
            surface = 0xFF1D1711.toInt(),
            chip = 0xFF261E16.toInt(),
            pressed = 0xFF3A2D21.toInt(),
            border = 0xFF4A3A2B.toInt(),
            textPrimary = 0xFFF5EBD8.toInt(),
            textSecondary = 0xFFC8B498.toInt(),
            textMuted = 0xFF968268.toInt(),
            accent = 0xFFEAB308.toInt(),
            warn = 0xFFF59E0B.toInt(),
            danger = 0xFFF87171.toInt(),
            dropHighlight = 0xFF332615.toInt()
        )
    }

    fun applySystemBars(activity: Activity, p: ThemePalette) {
        val window = activity.window
        window.statusBarColor = p.bg
        window.navigationBarColor = p.bg
        window.setBackgroundDrawable(ColorDrawable(p.bg))
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.isAppearanceLightStatusBars = p.isLight
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            controller.isAppearanceLightNavigationBars = p.isLight
        }
    }

    fun chipDrawable(p: ThemePalette, density: Float, strokeColor: Int = p.border): Drawable {
        val shape = GradientDrawable().apply {
            setColor(p.chip)
            setStroke((1 * density).toInt().coerceAtLeast(1), strokeColor)
            cornerRadius = 4 * density
        }
        return RippleDrawable(ColorStateList.valueOf(p.pressed), shape, null)
    }

    fun highlightedChipDrawable(p: ThemePalette, density: Float, strokeColor: Int): Drawable {
        val shape = GradientDrawable().apply {
            setColor(p.dropHighlight)
            setStroke((1.5f * density).toInt().coerceAtLeast(1), strokeColor)
            cornerRadius = 4 * density
        }
        return RippleDrawable(ColorStateList.valueOf(p.pressed), shape, null)
    }

    fun surfaceCardDrawable(p: ThemePalette, density: Float, strokeColor: Int = p.border): Drawable {
        return GradientDrawable().apply {
            setColor(p.surface)
            setStroke((1 * density).toInt().coerceAtLeast(1), strokeColor)
            cornerRadius = 4 * density
        }
    }

    fun inputDrawable(p: ThemePalette, density: Float): Drawable {
        return GradientDrawable().apply {
            setColor(p.surface)
            setStroke((1 * density).toInt().coerceAtLeast(1), p.border)
            cornerRadius = 4 * density
        }
    }

    fun rowRippleDrawable(p: ThemePalette): Drawable {
        return RippleDrawable(
            ColorStateList.valueOf(p.pressed),
            ColorDrawable(0x00000000),
            ColorDrawable(0xFFFFFFFF.toInt())
        )
    }

    private val pressInterpolator = DecelerateInterpolator()

    fun attachPressScale(view: View) {
        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.animate()
                        .scaleX(0.97f)
                        .scaleY(0.97f)
                        .setDuration(110L)
                        .setInterpolator(pressInterpolator)
                        .start()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.animate()
                        .scaleX(1f)
                        .scaleY(1f)
                        .setDuration(110L)
                        .setInterpolator(pressInterpolator)
                        .start()
                }
            }
            false
        }
    }

    fun applyTypography(root: View?, fontScale: Float, bold: Boolean) {
        if (root == null) return
        val scale = fontScale.coerceIn(0.85f, 1.6f)
        if (root is TextView) {
            val basePx = (root.getTag(R.id.tag_base_text_size) as? Float) ?: root.textSize.also {
                root.setTag(R.id.tag_base_text_size, it)
            }
            root.setTextSize(TypedValue.COMPLEX_UNIT_PX, basePx * scale)
            val style = if (bold) Typeface.BOLD else Typeface.NORMAL
            if (root.typeface?.style != style) {
                root.setTypeface(Typeface.MONOSPACE, style)
            }
        }
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) {
                applyTypography(root.getChildAt(i), scale, bold)
            }
        }
    }
}
