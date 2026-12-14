package com.chessassist.lsposed.prefs

import android.content.Context
import android.content.SharedPreferences

/**
 * Настройки в SharedPreferences хоста, файлы с префиксом `cvp_` (инвариант 11).
 * Хост — процесс com.chess; контекст модуля для конфига не используется.
 */
class PrefsStore(private val prefs: SharedPreferences) {

    companion object {
        private const val FILE_NAME = "cvp_settings"
        const val KEY_ENABLED = "cvp_enabled"
        const val KEY_STYLE = "cvp_style"
        const val KEY_COLOR = "cvp_color"
        const val KEY_LINES = "cvp_lines"
        const val KEY_ELO = "cvp_elo"
        const val KEY_MOVETIME = "cvp_movetime"
        const val KEY_EVAL_BAR = "cvp_eval_bar"
        const val KEY_SHOW_HINTS = "cvp_show_hints"

        const val DEFAULT_ELO = 3190
        const val MIN_ELO = 1320
        const val MAX_ELO = 3190
        const val DEFAULT_MOVETIME_MS = 1200L
        const val MIN_MOVETIME_MS = 300L
        const val MAX_MOVETIME_MS = 6000L

        /** Крайнее правое положение ползунка: полная сила (Skill Level 20). */
        const val ELO_ULTRA = MAX_ELO

        fun create(hostContext: Context): PrefsStore =
            PrefsStore(hostContext.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE))
    }

    /** 7 стилей подсказок (spec 7.4). */
    enum class HintStyle { ARROW, THIN, PIECE, SQUARES, DOTS, CORNERS, AURA }

    /** Палитра из 7 цветов. */
    enum class PaletteColor { BLUE, EMERALD, TEAL, PURPLE, RED, ORANGE, WHITE }

    var enabled: Boolean
        get() = prefs.getBoolean(KEY_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_ENABLED, value).apply()

    var showHints: Boolean
        get() = prefs.getBoolean(KEY_SHOW_HINTS, true)
        set(value) = prefs.edit().putBoolean(KEY_SHOW_HINTS, value).apply()

    var style: HintStyle
        get() = runCatching { HintStyle.valueOf(prefs.getString(KEY_STYLE, null) ?: HintStyle.ARROW.name) }
            .getOrDefault(HintStyle.ARROW)
        set(value) = prefs.edit().putString(KEY_STYLE, value.name).apply()

    var color: PaletteColor
        get() = runCatching { PaletteColor.valueOf(prefs.getString(KEY_COLOR, null) ?: PaletteColor.BLUE.name) }
            .getOrDefault(PaletteColor.BLUE)
        set(value) = prefs.edit().putString(KEY_COLOR, value.name).apply()

    /** Линий анализа 1|2|3. */
    var lines: Int
        get() = prefs.getInt(KEY_LINES, 1).coerceIn(1, 3)
        set(value) = prefs.edit().putInt(KEY_LINES, value.coerceIn(1, 3)).apply()

    /** Elo 1320..3190; 3190 = Ultra. */
    var elo: Int
        get() = prefs.getInt(KEY_ELO, DEFAULT_ELO).coerceIn(MIN_ELO, MAX_ELO)
        set(value) = prefs.edit().putInt(KEY_ELO, value.roundToStep()).apply()

    var movetimeMs: Long
        get() = prefs.getLong(KEY_MOVETIME, DEFAULT_MOVETIME_MS).coerceIn(MIN_MOVETIME_MS, MAX_MOVETIME_MS)
        set(value) = prefs.edit().putLong(KEY_MOVETIME, value.coerceIn(MIN_MOVETIME_MS, MAX_MOVETIME_MS)).apply()

    var evalBar: Boolean
        get() = prefs.getBoolean(KEY_EVAL_BAR, true)
        set(value) = prefs.edit().putBoolean(KEY_EVAL_BAR, value).apply()

    /** Ultra = UCI_LimitStrength false + Skill Level 20. */
    val isUltra: Boolean get() = elo >= ELO_ULTRA

    /** UCI_LimitStrength: false в режиме Ultra. */
    val limitStrength: Boolean get() = !isUltra

    /** Skill Level: 20 в Ultra, иначе не задаётся (LimitStrength рулит). */
    val skillLevel: Int? get() = if (isUltra) 20 else null

    /** Округление Elo к шагу 10 — слайдеру удобнее, движку всё равно. */
    private fun Int.roundToStep(): Int = (this / 10) * 10

    fun reset() {
        prefs.edit().clear().apply()
    }
}
