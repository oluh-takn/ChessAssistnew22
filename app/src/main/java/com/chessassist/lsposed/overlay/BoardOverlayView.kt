package com.chessassist.lsposed.overlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import com.chessassist.lsposed.core.BoardCoordinateMapper
import com.chessassist.lsposed.engine.UciParser
import com.chessassist.lsposed.prefs.PrefsStore

/**
 * Слой подсказок поверх доски (spec D5). View добавляется в DecorView,
 * MATCH_PARENT, прозрачен для касаний (инвариант 12) — тапы проходят к доске,
 * перетаскивание живёт только на пилюле.
 */
class BoardOverlayView(context: Context) : View(context) {

    private var geometry: BoardCoordinateMapper.BoardGeometry? = null
    private var hints: List<HintRenderer.MoveHint> = emptyList()
    private var replyHint: HintRenderer.MoveHint? = null
    private var hintColor = Color.BLUE
    private var style = PrefsStore.HintStyle.ARROW
    private var appearAlpha = 0f
    private var showHints = true

    private val anim = android.animation.ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 150
        interpolator = DecelerateInterpolator()
        addUpdateListener {
            appearAlpha = it.animatedValue as Float
            invalidate()
        }
    }

    fun updateGeometry(g: BoardCoordinateMapper.BoardGeometry?) {
        geometry = g
        invalidate()
    }

    /** Рисуем только результат последнего FEN: полный replace, а не слияние. */
    fun updateHints(
        lines: List<UciParser.PvLine>,
        whiteView: Boolean,
        color: Int,
        style: PrefsStore.HintStyle,
        geometryForMapping: BoardCoordinateMapper.BoardGeometry,
    ) {
        this.hintColor = color
        this.style = style
        // Пересчёт FEN→экран с учётом текущей ориентации.
        this.hints = HintRenderer.hintsFromLines(lines, 3)
        // Ожидаемый ответ соперника: второй ход главной линии.
        this.replyHint = lines.firstOrNull()?.moves?.getOrNull(1)?.let { uci ->
            BoardCoordinateMapper.uciMoveToSquares(uci)?.let { HintRenderer.MoveHint(it.first, it.second) }
        }
        if (appearAlpha == 0f) {
            anim.cancel()
            appearAlpha = 0f
            anim.start()
        }
        invalidate()
    }

    fun setShowHints(show: Boolean) {
        showHints = show
        invalidate()
    }

    fun fadeOut() {
        anim.cancel()
        appearAlpha = 0f
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val g = geometry ?: return
        if (!showHints || hints.isEmpty() || appearAlpha <= 0f) return
        HintRenderer.draw(canvas, g, hints, replyHint, hintColor, style, appearAlpha)
    }

    /** Инвариант 12: слой не перехватывает касания. */
    override fun onTouchEvent(event: MotionEvent?): Boolean = false

    /** Инвариант 12: снять анимации перед удалением. */
    fun teardown() {
        anim.cancel()
        (parent as? ViewGroup)?.removeView(this)
    }
}
