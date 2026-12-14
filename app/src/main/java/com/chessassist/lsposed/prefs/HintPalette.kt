package com.chessassist.lsposed.prefs

import android.graphics.Color

/**
 * Палитра и стили подсказок — общая точка для настроек и отрисовки (spec 7.4).
 */
object HintPalette {

    /** ARGB для каждого цвета палитры. */
    fun argb(color: PrefsStore.PaletteColor): Int = when (color) {
        PrefsStore.PaletteColor.BLUE -> Color.parseColor("#3B82F6")
        PrefsStore.PaletteColor.EMERALD -> Color.parseColor("#10B981")
        PrefsStore.PaletteColor.TEAL -> Color.parseColor("#14B8A6")
        PrefsStore.PaletteColor.PURPLE -> Color.parseColor("#8B5CF6")
        PrefsStore.PaletteColor.RED -> Color.parseColor("#EF4444")
        PrefsStore.PaletteColor.ORANGE -> Color.parseColor("#F97316")
        PrefsStore.PaletteColor.WHITE -> Color.parseColor("#F4F4F5")
    }

    /** Читаемое имя на экране настроек (русский UI). */
    fun label(color: PrefsStore.PaletteColor): String = when (color) {
        PrefsStore.PaletteColor.BLUE -> "Синий"
        PrefsStore.PaletteColor.EMERALD -> "Изумрудный"
        PrefsStore.PaletteColor.TEAL -> "Бирюзовый"
        PrefsStore.PaletteColor.PURPLE -> "Фиолетовый"
        PrefsStore.PaletteColor.RED -> "Красный"
        PrefsStore.PaletteColor.ORANGE -> "Оранжевый"
        PrefsStore.PaletteColor.WHITE -> "Белый"
    }

    /** Имя стиля на экране настроек (русский UI). */
    fun label(style: PrefsStore.HintStyle): String = when (style) {
        PrefsStore.HintStyle.ARROW -> "Стрелка"
        PrefsStore.HintStyle.THIN -> "Тонкая"
        PrefsStore.HintStyle.PIECE -> "Фигура"
        PrefsStore.HintStyle.SQUARES -> "Клетки"
        PrefsStore.HintStyle.DOTS -> "Точки"
        PrefsStore.HintStyle.CORNERS -> "Уголки"
        PrefsStore.HintStyle.AURA -> "Аура"
    }

    /** Короткий глиф стиля для кнопки настроек. */
    fun styleGlyph(style: PrefsStore.HintStyle): String = when (style) {
        PrefsStore.HintStyle.ARROW -> "➤"
        PrefsStore.HintStyle.THIN -> "↗"
        PrefsStore.HintStyle.PIECE -> "♞"
        PrefsStore.HintStyle.SQUARES -> "▣"
        PrefsStore.HintStyle.DOTS -> "⦁"
        PrefsStore.HintStyle.CORNERS -> "⌐"
        PrefsStore.HintStyle.AURA -> "◉"
    }
}
