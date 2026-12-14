package com.chessassist.lsposed.overlay

import android.view.View
import android.view.ViewGroup

/**
 * Поиск квадратного View доски ≥300 px (spec D5). Fallback — крупнейший квадратный
 * дочерний View. Перепроверка каждые 600 мс и на onResume.
 */
class BoardGeometryTracker(private val decorView: ViewGroup) {

    companion object {
        private const val MIN_BOARD_PX = 300
        private const val MAX_ASPECT_DEVIATION = 0.12f // |w−h|/max ≤ 8–12%
        private val KEYWORDS = listOf("board", "chess")
    }

    data class BoardBounds(
        val left: Float,
        val top: Float,
        val size: Float,
    )

    var lastBounds: BoardBounds? = null
        private set

    /** Обход иерархии: квадратный View с именем класса board/chess, иначе крупнейший квадратный. */
    fun findBoard(): BoardBounds? {
        val candidates = mutableListOf<View>()
        collect(decorView, candidates)
        val square = candidates.filter { isSquare(it) && it.width >= MIN_BOARD_PX && it.height >= MIN_BOARD_PX }
        if (square.isEmpty()) {
            lastBounds = null
            return null
        }
        // Приоритет: имя класса содержит board/chess.
        val named = square.firstOrNull { v ->
            val n = v.javaClass.name.lowercase()
            KEYWORDS.any { it in n }
        }
        val chosen = named ?: square.maxByOrNull { it.width * it.height } ?: return null
        val loc = IntArray(2)
        chosen.getLocationOnScreen(loc)
        val bounds = BoardBounds(loc[0].toFloat(), loc[1].toFloat(), chosen.width.toFloat())
        lastBounds = bounds
        return bounds
    }

    private fun isSquare(v: View): Boolean {
        val w = v.width.toFloat()
        val h = v.height.toFloat()
        if (w <= 0f || h <= 0f) return false
        val max = maxOf(w, h)
        return kotlin.math.abs(w - h) / max <= MAX_ASPECT_DEVIATION
    }

    private fun collect(root: View, out: MutableList<View>) {
        out.add(root)
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) {
                collect(root.getChildAt(i), out)
            }
        }
    }
}
