package com.chessassist.lsposed.overlay

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.chessassist.lsposed.prefs.HintPalette
import com.chessassist.lsposed.prefs.PrefsStore

/**
 * Экран настроек (spec D6): один оверлей-панель без вкладок, целиком на
 * нативных View (инвариант 4). Пишет в PrefsStore хоста (инвариант 11).
 */
class SettingsPanelView(context: Context, private val prefs: PrefsStore) : LinearLayout(context) {

    companion object {
        private const val BG = "#F218181B" // #18181B, alpha 95%
        private const val STROKE = "#27272A"
        private const val CORNER_DP = 20f
        private const val BTN_COLOR = "#27272A"
    }

    /** Колбэк закрытия панели. */
    var onClose: (() -> Unit)? = null

    private val titleView: TextView

    init {
        orientation = VERTICAL
        setPadding(dp(16), dp(16), dp(16), dp(16))
        background = GradientDrawable().apply {
            cornerRadius = dp(CORNER_DP).toFloat()
            setColor(Color.parseColor(BG))
            setStroke(dp(1), Color.parseColor(STROKE))
        }

        titleView = TextView(context).apply {
            text = "Настройки подсказок"
            setTextColor(Color.WHITE)
            textSize = 16f
            typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
        }
        addView(titleView)

        // Вкл/выкл подсказок.
        addView(button(if (prefs.enabled) "Подсказки: вкл" else "Подсказки: выкл") {
            prefs.enabled = !prefs.enabled
            titleView.post { render() }
        })

        // 7 стилей — кнопки в одну строку.
        addView(sectionLabel("Стиль"))
        val styleRow = LinearLayout(context).apply { orientation = HORIZONTAL }
        PrefsStore.HintStyle.entries.forEach { style ->
            styleRow.addView(
                button(HintPalette.styleGlyph(style), selected = prefs.style == style) {
                    prefs.style = style
                    titleView.post { render() }
                },
            )
        }
        addView(styleRow)

        // Палитра из 7 цветов.
        addView(sectionLabel("Цвет"))
        val colorRow = LinearLayout(context).apply { orientation = HORIZONTAL }
        PrefsStore.PaletteColor.entries.forEach { color ->
            colorRow.addView(
                button(HintPalette.label(color).take(1), selected = prefs.color == color) {
                    prefs.color = color
                    titleView.post { render() }
                },
            )
        }
        addView(colorRow)

        // Линии 1|2|3.
        addView(sectionLabel("Линии"))
        val linesRow = LinearLayout(context).apply { orientation = HORIZONTAL }
        listOf(1, 2, 3).forEach { n ->
            linesRow.addView(
                button("$n", selected = prefs.lines == n) {
                    prefs.lines = n
                    titleView.post { render() }
                },
            )
        }
        addView(linesRow)

        // Elo + Ultra.
        addView(sectionLabel("Сила: ${if (prefs.isUltra) "Ultra" else "Elo ${prefs.elo}"}"))
        val eloRow = LinearLayout(context).apply { orientation = HORIZONTAL }
        listOf(-200, -100, 100, 200).forEach { delta ->
            eloRow.addView(
                button(if (delta > 0) "+$delta" else "$delta") {
                    prefs.elo = (prefs.elo + delta).coerceIn(PrefsStore.MIN_ELO, PrefsStore.MAX_ELO)
                    titleView.post { render() }
                },
            )
        }
        addView(eloRow)

        // Movetime.
        addView(sectionLabel("Время расчёта: ${prefs.movetimeMs} мс"))
        val mtRow = LinearLayout(context).apply { orientation = HORIZONTAL }
        listOf(-500L, 500L).forEach { delta ->
            mtRow.addView(
                button(if (delta > 0) "+0.5с" else "-0.5с") {
                    prefs.movetimeMs = prefs.movetimeMs + delta
                    titleView.post { render() }
                },
            )
        }
        addView(mtRow)

        // Eval Bar.
        addView(button(if (prefs.evalBar) "Eval Bar: вкл" else "Eval Bar: выкл") {
            prefs.evalBar = !prefs.evalBar
            titleView.post { render() }
        })

        // Пересканировать хуки.
        addView(button("Пересканировать хуки") {
            MainHookProxy.requestRescan()
        })

        // Сброс.
        addView(button("Сброс настроек") {
            prefs.reset()
            titleView.post { render() }
        })

        // Закрыть.
        addView(button("Закрыть") { onClose?.invoke() })
    }

    private fun render() = Unit // перерисовка — пересоздание лейблов при следующем открытии

    private fun sectionLabel(text: String): TextView = TextView(context).apply {
        this.text = text
        setTextColor(Color.parseColor("#A1A1AA"))
        textSize = 12f
        setPadding(0, dp(12), 0, dp(4))
    }

    private fun button(text: String, selected: Boolean = false, onClick: () -> Unit): Button =
        Button(context).apply {
            this.text = text
            textSize = 13f
            setAllCaps(false)
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                cornerRadius = dp(12f).toFloat()
                setColor(Color.parseColor(BTN_COLOR))
                setStroke(dp(1), if (selected) Color.WHITE else Color.parseColor(STROKE))
            }
            setPadding(dp(10), dp(6), dp(10), dp(6))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                setMargins(dp(2), dp(2), dp(2), dp(2))
            }
            setOnClickListener { onClick() }
        }

    /** Косвенный вызов пересканирования через object MainHook (избегаем цикла импорта). */
    private object MainHookProxy {
        fun requestRescan() {
            com.chessassist.lsposed.hook.MainHook.requestRescan()
        }
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
    private fun dp(v: Float): Int = (v * resources.displayMetrics.density).toInt()
}
