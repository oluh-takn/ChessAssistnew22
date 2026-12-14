package com.chessassist.lsposed.overlay

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.DashPathEffect
import com.chessassist.lsposed.core.BoardCoordinateMapper
import com.chessassist.lsposed.engine.UciParser
import com.chessassist.lsposed.prefs.PrefsStore

/**
 * Отрисовка 7 стилей подсказок на Canvas (spec D5, инвариант 4 — только
 * нативные View/Canvas). Чистые функции вычисления геометрии вынесены для
 * unit-тестов, сам Canvas-код тонкий.
 */
object HintRenderer {

    data class MoveHint(val from: BoardCoordinateMapper.Square, val to: BoardCoordinateMapper.Square)

    /** Результаты анализа → список подсказок (главная линия + до 2 дополнительных). */
    fun hintsFromLines(lines: List<UciParser.PvLine>, maxLines: Int): List<MoveHint> {
        val out = mutableListOf<MoveHint>()
        for (line in lines.sortedBy { it.multiPvIndex }.take(maxLines.coerceIn(1, 3))) {
            val first = line.moves.firstOrNull() ?: continue
            val squares = BoardCoordinateMapper.uciMoveToSquares(first) ?: continue
            out.add(MoveHint(squares.first, squares.second))
        }
        return out
    }

    /** Alpha главной линии (0..255). */
    fun mainLineAlpha(): Int = 220

    /** Alpha пунктирной линии ожидаемого ответа соперника (~50% от главной). */
    fun replyDashedAlpha(): Int = mainLineAlpha() / 2

    /** Ширина линии от размера клетки: главная — 12%, тонкая — 5%. */
    fun mainStrokeWidth(squareSize: Float): Float = squareSize * 0.12f
    fun thinStrokeWidth(squareSize: Float): Float = squareSize * 0.05f

    /** Радиус точки/уголка от размера клетки. */
    fun dotRadius(squareSize: Float): Float = squareSize * 0.10f
    fun cornerLength(squareSize: Float): Float = squareSize * 0.28f

    /** Радиус свечения Aura: не больше половины клетки. */
    fun auraRadius(squareSize: Float): Float = squareSize * 0.5f

    /** Пунктирный интервал ответа соперника. */
    fun dashEffect(): DashPathEffect = DashPathEffect(floatArrayOf(12f, 10f), 0f)

    /**
     * Нарисовать подсказки. Актуальность: caller передаёт только результат
     * последнего FEN («рисуем только последний FEN», инвариант 7.4).
     */
    fun draw(
        canvas: Canvas,
        geometry: BoardCoordinateMapper.BoardGeometry,
        hints: List<MoveHint>,
        replyHint: MoveHint?,
        color: Int,
        style: PrefsStore.HintStyle,
        appearAlpha: Float,
    ) {
        if (hints.isEmpty()) return
        val a = appearAlpha.coerceIn(0f, 1f)
        val mainPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            this.alpha = (mainLineAlpha() * a).toInt()
            this.style = Paint.Style.FILL
        }
        val replyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            this.alpha = (replyDashedAlpha() * a).toInt()
            this.style = Paint.Style.STROKE
            strokeWidth = thinStrokeWidth(geometry.squareSize)
            pathEffect = dashEffect()
        }

        // Главная линия — выбранный стиль; остальные — приглушённый вариант того же стиля.
        hints.forEachIndexed { idx, hint ->
            val isMain = idx == 0
            val paint = if (isMain) mainPaint else Paint(mainPaint).apply { alpha = (alpha * 0.7f).toInt() }
            when (style) {
                PrefsStore.HintStyle.ARROW -> drawArrow(canvas, geometry, hint, paint, mainStrokeWidth(geometry.squareSize), isMain)
                PrefsStore.HintStyle.THIN -> drawArrow(canvas, geometry, hint, paint, thinStrokeWidth(geometry.squareSize), isMain)
                PrefsStore.HintStyle.PIECE -> drawPieceGhost(canvas, geometry, hint, paint, mainStrokeWidth(geometry.squareSize) * 0.6f)
                PrefsStore.HintStyle.SQUARES -> drawSquares(canvas, geometry, hint, paint)
                PrefsStore.HintStyle.DOTS -> drawDots(canvas, geometry, hint, paint)
                PrefsStore.HintStyle.CORNERS -> drawCorners(canvas, geometry, hint, paint)
                PrefsStore.HintStyle.AURA -> drawAura(canvas, geometry, hint, paint)
            }
        }

        // Ожидаемый ответ соперника на главную — пунктиром тем же цветом (~50%).
        replyHint?.let { reply ->
            val from = geometry.squareCenter(BoardCoordinateMapper.Square(reply.from.row, reply.from.col))
            val to = geometry.squareCenter(BoardCoordinateMapper.Square(reply.to.row, reply.to.col))
            val path = Path().apply {
                moveTo(from.x, from.y)
                lineTo(to.x, to.y)
            }
            canvas.drawPath(path, replyPaint)
            drawArrowHead(canvas, from, to, replyPaint, thinStrokeWidth(geometry.squareSize) * 2f)
        }
    }

    private fun drawArrow(canvas: Canvas, g: BoardCoordinateMapper.BoardGeometry, hint: MoveHint, paint: Paint, strokeWidth: Float, withHead: Boolean) {
        val from = g.squareCenter(hint.from)
        val to = g.squareCenter(hint.to)
        val path = Path().apply {
            moveTo(from.x, from.y)
            lineTo(to.x, to.y)
        }
        canvas.drawPath(path, paint)
        if (withHead) drawArrowHead(canvas, from, to, paint, strokeWidth * 2.2f)
    }

    private fun drawArrowHead(canvas: Canvas, from: BoardCoordinateMapper.ScreenPoint, to: BoardCoordinateMapper.ScreenPoint, paint: Paint, size: Float) {
        val dx = to.x - from.x
        val dy = to.y - from.y
        val len = kotlin.math.sqrt(dx * dx + dy * dy)
        if (len < 1f) return
        val ux = dx / len
        val uy = dy / len
        val head = Path().apply {
            moveTo(to.x, to.y)
            lineTo(to.x - ux * size - uy * size * 0.5f, to.y - uy * size + ux * size * 0.5f)
            lineTo(to.x - ux * size + uy * size * 0.5f, to.y - uy * size - ux * size * 0.5f)
            close()
        }
        canvas.drawPath(head, paint)
    }

    private fun drawPieceGhost(canvas: Canvas, g: BoardCoordinateMapper.BoardGeometry, hint: MoveHint, paint: Paint, strokeWidth: Float) {
        // Полупрозрачный «призрак» фигуры (круг) на клетке назначения + тонкая стрелка.
        val to = g.squareCenter(hint.to)
        val ghost = Paint(paint).apply { alpha = (paint.alpha * 0.45f).toInt() }
        canvas.drawCircle(to.x, to.y, g.squareSize * 0.36f, ghost)
        drawArrow(canvas, g, hint, Paint(paint).apply { this.strokeWidth = strokeWidth }, strokeWidth, true)
    }

    private fun drawSquares(canvas: Canvas, g: BoardCoordinateMapper.BoardGeometry, hint: MoveHint, paint: Paint) {
        val stroke = Paint(paint).apply { style = Paint.Style.STROKE; strokeWidth = g.squareSize * 0.06f }
        for (sq in listOf(hint.from, hint.to)) {
            val c = g.squareCenter(sq)
            val half = g.squareSize * 0.42f
            canvas.drawRect(RectF(c.x - half, c.y - half, c.x + half, c.y + half), stroke)
        }
    }

    private fun drawDots(canvas: Canvas, g: BoardCoordinateMapper.BoardGeometry, hint: MoveHint, paint: Paint) {
        for (sq in listOf(hint.from, hint.to)) {
            val c = g.squareCenter(sq)
            canvas.drawCircle(c.x, c.y, dotRadius(g.squareSize), paint)
        }
    }

    private fun drawCorners(canvas: Canvas, g: BoardCoordinateMapper.BoardGeometry, hint: MoveHint, paint: Paint) {
        val stroke = Paint(paint).apply { style = Paint.Style.STROKE; strokeWidth = g.squareSize * 0.06f }
        val c = g.squareCenter(hint.to)
        val half = g.squareSize * 0.42f
        val len = cornerLength(g.squareSize)
        // Четыре уголка вокруг целевой клетки.
        canvas.drawLine(c.x - half, c.y - half, c.x - half + len, c.y - half, stroke)
        canvas.drawLine(c.x - half, c.y - half, c.x - half, c.y - half + len, stroke)
        canvas.drawLine(c.x + half, c.y - half, c.x + half - len, c.y - half, stroke)
        canvas.drawLine(c.x + half, c.y - half, c.x + half, c.y - half + len, stroke)
        canvas.drawLine(c.x - half, c.y + half, c.x - half + len, c.y + half, stroke)
        canvas.drawLine(c.x - half, c.y + half, c.x - half, c.y + half - len, stroke)
        canvas.drawLine(c.x + half, c.y + half, c.x + half - len, c.y + half, stroke)
        canvas.drawLine(c.x + half, c.y + half, c.x + half, c.y + half - len, stroke)
    }

    private fun drawAura(canvas: Canvas, g: BoardCoordinateMapper.BoardGeometry, hint: MoveHint, paint: Paint) {
        val c = g.squareCenter(hint.to)
        val radius = auraRadius(g.squareSize)
        val shader = RadialGradient(
            c.x, c.y, radius,
            intArrayOf(paint.color, Color.TRANSPARENT),
            floatArrayOf(0f, 1f),
            Shader.TileMode.CLAMP,
        )
        val auraPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.shader = shader
            alpha = paint.alpha
        }
        canvas.drawCircle(c.x, c.y, radius, auraPaint)
    }
}
