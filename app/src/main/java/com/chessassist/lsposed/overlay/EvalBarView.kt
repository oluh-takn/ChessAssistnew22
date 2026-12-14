package com.chessassist.lsposed.overlay

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import android.view.animation.DecelerateInterpolator

/**
 * Вертикальная полоска оценки (Eval Bar) сбоку от доски (spec 7.4).
 * Отдельный View — рисует сам; адаптируется под isWhiteBottom; значение
 * меняется плавно (~200 мс), без мигания.
 */
class EvalBarView(context: Context) : View(context) {

    private companion object {
        const val BAR_WIDTH_DP = 10f
        const val MIN_EVAL = -8f
        const val MAX_EVAL = 8f
        const val ANIM_MS = 200L
        const val BG_COLOR = "#27272A"
        const val WHITE_COLOR = "#F4F4F5"
    }

    private val density = resources.displayMetrics.density
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor(BG_COLOR) }
    private val whitePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor(WHITE_COLOR) }

    private var currentEval = 0f
    private var whiteBottom = true

    private var animator: ValueAnimator? = null

    /** Оценка в сантипешках за белых; знак нормируется вызывающей стороной. */
    fun update(evalWhiteCp: Int, isWhiteBottom: Boolean) {
        whiteBottom = isWhiteBottom
        val target = (evalWhiteCp / 100f).coerceIn(MIN_EVAL, MAX_EVAL)
        animator?.cancel()
        val from = currentEval
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = ANIM_MS
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                currentEval = lerp(from, target, it.animatedValue as Float)
                invalidate()
            }
            start()
        }
    }

    fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val barW = BAR_WIDTH_DP * density
        val left = (width - barW) / 2f
        val h = height.toFloat()
        canvas.drawRoundRect(RectF(left, 0f, left + barW, h), barW / 2f, barW / 2f, bgPaint)

        // Доля оценки: 1.0 = перевес белых; при белых снизу белая зона растёт снизу.
        val fraction = ((currentEval - MIN_EVAL) / (MAX_EVAL - MIN_EVAL)).coerceIn(0f, 1f)
        val whiteHeight = h * fraction
        val whiteRect = if (whiteBottom) {
            RectF(left, h - whiteHeight, left + barW, h)
        } else {
            RectF(left, 0f, left + barW, whiteHeight)
        }
        canvas.drawRoundRect(whiteRect, barW / 2f, barW / 2f, whitePaint)
    }

    /** Инвариант 12: снять анимацию перед удалением. */
    fun teardown() {
        animator?.cancel()
        animator = null
    }
}
