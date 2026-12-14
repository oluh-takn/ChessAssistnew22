package com.chessassist.lsposed.overlay

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.ViewGroup
import android.view.animation.OvershootInterpolator
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Тёмная стеклянная пилюля-статус (spec 7.4). Перетаскивается пальцем,
 * раскрывается по одиночному тапу; на ней же — кнопка скрыть/показать
 * подсказки и индикатор очереди ⚪/⚫ (инвариант 12: интерактив только здесь).
 */
class StatusPill(context: Context) : LinearLayout(context) {

    companion object {
        private const val BG = "#D918181B" // #18181B, alpha 85%
        private const val STROKE = "#27272A"
        private const val CORNER_RADIUS_DP = 20f
        private const val ANIM_MS = 200L
    }

    private val evalText: TextView
    private val turnText: TextView
    private val statusText: TextView
    private val toggleText: TextView

    /** Тап по кнопке скрыть/показать подсказки. */
    var onToggleHints: (() -> Unit)? = null

    /** Ручное переключение цвета игрока ⚪/⚫. */
    var onToggleColor: (() -> Unit)? = null

    /** Тап по пилюле (не по кнопкам) — показать/скрыть подсказки тоже. */
    var onPillTap: (() -> Unit)? = null

    private var downX = 0f
    private var downY = 0f
    private var isDragging = false

    private var lastEvalText = "—"

    /** Последний текст оценки — для перерисовки без смены значения. */
    fun eval(): String = lastEvalText

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(12), dp(8), dp(12), dp(8))
        background = GradientDrawable().apply {
            cornerRadius = dp(CORNER_RADIUS_DP).toFloat()
            setColor(Color.parseColor(BG))
            setStroke(dp(1), Color.parseColor(STROKE))
        }

        fun pillText(sizeSp: Float, bold: Boolean): TextView = TextView(context).apply {
            setTextColor(Color.WHITE)
            textSize = sizeSp
            if (bold) typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
        }

        evalText = pillText(16f, true)
        turnText = pillText(14f, false)
        statusText = pillText(12f, false).apply { alpha = 0.7f }
        toggleText = pillText(16f, false)

        addView(evalText)
        addView(turnText)
        addView(statusText)
        addView(toggleText)

        toggleText.setOnClickListener { onToggleHints?.invoke() }
        turnText.setOnClickListener { onToggleColor?.invoke() }
        setOnClickListener { onPillTap?.invoke() }

        setupDragging()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupDragging() {
        var startX = 0f
        var startY = 0f
        var startRawX = 0f
        var startRawY = 0f
        setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.x; downY = event.y
                    startX = v.x; startY = v.y
                    startRawX = event.rawX; startRawY = event.rawY
                    isDragging = false
                    false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - startRawX
                    val dy = event.rawY - startRawY
                    if (!isDragging && (kotlin.math.abs(dx) > 8 || kotlin.math.abs(dy) > 8)) isDragging = true
                    if (isDragging) {
                        v.x = startX + dx
                        v.y = startY + dy
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!isDragging) {
                        performClick()
                        true
                    } else {
                        true
                    }
                }
                else -> false
            }
        }
    }

    /** Обновление содержимого пилюли: оценка, очередь, статус. */
    fun render(eval: String, whiteToMove: Boolean, status: String, hintsShown: Boolean) {
        lastEvalText = eval
        post {
            evalText.text = eval
            turnText.text = if (whiteToMove) "⚪" else "⚫"
            statusText.text = status
            toggleText.text = if (hintsShown) "👁" else "🚫"
        }
    }

    /** Появление пилюли: scale+fade, 150–250 мс (spec 7.4). */
    fun animateIn() {
        scaleX = 0.8f
        scaleY = 0.8f
        alpha = 0f
        animate().scaleX(1f).scaleY(1f).alpha(1f)
            .setDuration(ANIM_MS)
            .setInterpolator(OvershootInterpolator(1.2f))
            .start()
    }

    /** Плавное изменение размера контента пилюли (аналог animateContentSize). */
    fun animateHeightChange() {
        val target = measuredHeight
        if (target == height) return
        val anim = ValueAnimator.ofInt(height, target).apply {
            duration = ANIM_MS
            addUpdateListener {
                layoutParams = layoutParams.apply { height = it.animatedValue as Int }
            }
        }
        anim.start()
    }

    fun teardown() {
        onToggleHints = null
        onToggleColor = null
        onPillTap = null
        (parent as? ViewGroup)?.removeView(this)
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
    private fun dp(v: Float): Int = (v * resources.displayMetrics.density).toInt()
}
