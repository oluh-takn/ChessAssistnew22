package com.chessassist.lsposed.overlay

import android.app.Activity
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import com.chessassist.lsposed.core.BoardCoordinateMapper
import com.chessassist.lsposed.engine.StockfishEngine
import com.chessassist.lsposed.engine.UciParser
import com.chessassist.lsposed.hook.MainHook
import com.chessassist.lsposed.prefs.HintPalette
import com.chessassist.lsposed.prefs.PrefsStore
import com.chessassist.lsposed.util.Slog

/**
 * OverlaySession (spec D5, инвариант 12): владеет BoardOverlayView, EvalBar,
 * StatusPill и двигателем; создаётся на onResume активности доски,
 * разбирается на onDestroy. Все обновления UI — через mainHandler
 * (spec 7.5); тяжёлая работа — в фоне.
 */
class OverlaySession(
    private val activity: Activity,
    private val prefs: PrefsStore,
    private val moduleNativeLibDir: String,
    private val hostContext: Context,
) {
    companion object {
        private const val GEOMETRY_RECHECK_MS = 600L
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val decor = activity.window.decorView as ViewGroup

    private val overlayView = BoardOverlayView(activity)
    private val evalBar = EvalBarView(activity)
    private val pill = StatusPill(activity)
    private val tracker = BoardGeometryTracker(decor)
    private val engine = StockfishEngine(
        moduleNativeLibDir,
        logFn = { msg -> Slog.i(msg) },
    )
    private val debounce = com.chessassist.lsposed.core.FenDebounce()

    /** Флаг ориентации доски с гистерезисом (инвариант 9). */
    @Volatile
    var isWhiteBottom: Boolean = true
        private set

    @Volatile
    private var whiteToMove: Boolean = true

    @Volatile
    private var lastStatus: String = ""
    private var destroyed = false

    private val geometryRunnable = object : Runnable {
        override fun run() {
            if (destroyed) return
            try {
                val bounds = tracker.findBoard()
                val g = bounds?.let { b ->
                    BoardCoordinateMapper.BoardGeometry(b.left, b.top, b.size, isWhiteBottom)
                }
                overlayView.updateGeometry(g)
                layoutEvalBar(g)
            } catch (e: Exception) {
                com.chessassist.lsposed.util.Slog.e("геометрия", e)
            }
            mainHandler.postDelayed(this, GEOMETRY_RECHECK_MS)
        }
    }

    init {
        mainHandler.post {
            try {
                // Контейнер над доской, прозрачный для касаний (инвариант 12).
                val host = FrameLayout(activity)
                host.addView(
                    overlayView,
                    FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    ),
                )
                evalBar.layoutParams = FrameLayout.LayoutParams(dp(14), dp(220), Gravity.CENTER_VERTICAL)
                host.addView(evalBar)
                decor.addView(
                    host,
                    ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT),
                )
                val pillParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                )
                pillParams.gravity = Gravity.TOP or Gravity.START
                decor.addView(pill, pillParams)
                pill.x = dp(24).toFloat()
                pill.y = dp(80).toFloat()
                pill.animateIn()

                pill.onToggleHints = { setHintsShown(!prefs.showHints) }
                pill.onToggleColor = { toggleColor() }
                pill.onPillTap = { setHintsShown(!prefs.showHints) }

                mainHandler.post(geometryRunnable)
            } catch (e: Throwable) {
                com.chessassist.lsposed.util.Slog.e("инициализация оверлея", e)
            }
        }
    }

    /** Новый FEN от хуков. Тяжёлое — в фон; UI — через mainHandler. */
    fun onFen(fenRaw: String) {
        if (destroyed) return
        val now = System.currentTimeMillis()
        if (!debounce.shouldProcess(fenRaw, now)) return

        Thread {
            try {
                val checked = com.chessassist.lsposed.core.FenValidator.validateOrSwap(fenRaw)
                if (checked == null) {
                    // Инвариант 8: статус «Проверь позицию».
                    setStatus("Проверь позицию")
                    return@Thread
                }
                val fen = checked.first
                whiteToMove = fen.split(" ").getOrNull(1) == "w"

                if (!prefs.enabled) {
                    overlayView.fadeOut(); evalBar.teardown()
                    return@Thread
                }
                if (engine.binaryCheck() is StockfishEngine.BinaryCheck.Absent) {
                    setStatus("Нет libstockfish.so")
                    return@Thread
                }
                val result = engine.analyze(
                    fen = fen,
                    elo = prefs.elo,
                    isUltra = prefs.isUltra,
                    multiPv = prefs.lines,
                    movetimeMs = prefs.movetimeMs,
                )
                renderResult(result)
            } catch (e: StockfishEngine.EngineError) {
                setStatus(e.statusText)
            } catch (e: Throwable) {
                com.chessassist.lsposed.util.Slog.e("анализ", e)
                setStatus("Err:SF(dead)")
            }
        }.apply { name = "cvp-analysis"; isDaemon = true }.start()
    }

    private fun renderResult(result: UciParser.Result) {
        mainHandler.post {
            if (destroyed) return@post
            try {
                val bounds = tracker.lastBounds ?: return@post
                val geometry = BoardCoordinateMapper.BoardGeometry(
                    bounds.left, bounds.top, bounds.size, isWhiteBottom,
                )
                val lines = when (result) {
                    is UciParser.Result.BestMove -> result.lines
                    is UciParser.Result.NoBestMove -> result.lines
                }
                val main = lines.firstOrNull()
                val whiteView = isWhiteBottom // hints map FEN coords; eval sign normalized to white
                val evalCp = main?.whiteCentipawns(true) ?: 0
                val color = HintPalette.argb(prefs.color)
                if (prefs.showHints) {
                    overlayView.updateHints(lines, whiteView, color, prefs.style, geometry)
                }
                if (prefs.evalBar && main != null) {
                    evalBar.update(evalCp, isWhiteBottom)
                }
                val evalText = main?.formatEval(true) ?: "—"
                pill.render(evalText, whiteToMove, lastStatus.ifEmpty { "SF✓" }, prefs.showHints)
            } catch (e: Throwable) {
                com.chessassist.lsposed.util.Slog.e("отрисовка", e)
            }
        }
    }

    private fun setStatus(s: String) {
        lastStatus = s
        mainHandler.post {
            if (!destroyed) pill.render(pill.eval(), whiteToMove, s, prefs.showHints)
        }
    }

    private fun setHintsShown(show: Boolean) {
        prefs.showHints = show
        if (show) {
            overlayView.setShowHints(true)
        } else {
            overlayView.fadeOut()
        }
        pill.render(pill.eval(), whiteToMove, lastStatus.ifEmpty { "SF✓" }, show)
    }

    private fun toggleColor() {
        // Ручная кнопка ⚪/⚫ — инвертировать ориентацию (инвариант 9).
        isWhiteBottom = !isWhiteBottom
        mainHandler.post {
            overlayView.updateGeometry(
                tracker.lastBounds?.let {
                    BoardCoordinateMapper.BoardGeometry(it.left, it.top, it.size, isWhiteBottom)
                },
            )
        }
    }

    /** Автоопределение ориентации по нижним рядам позиции (инвариант 9). */
    fun detectOrientation(fen: String) {
        try {
            val ranks = fen.split(" ")[0].split("/")
            val lowerRows = (ranks.getOrNull(6) ?: "") + (ranks.getOrNull(7) ?: "")
            val detected = BoardCoordinateMapper.detectWhiteBottom(lowerRows, isWhiteBottom)
            if (detected != isWhiteBottom) {
                isWhiteBottom = detected
            }
        } catch (e: Throwable) {
            com.chessassist.lsposed.util.Slog.e("определение цвета", e)
        }
    }

    /** Пересканировать хуки (кнопка в настройках) — делегирует в MainHook. */
    fun rescan() {
        MainHook.requestRescan()
    }
    private fun layoutEvalBar(g: BoardCoordinateMapper.BoardGeometry?) {
        // Полоска сбоку от доски.
        val params = evalBar.layoutParams as? FrameLayout.LayoutParams ?: return
        if (g == null) {
            evalBar.visibility = View.GONE
        } else {
            evalBar.visibility = if (prefs.evalBar) View.VISIBLE else View.GONE
            params.leftMargin = g.boardLeft.toInt() - dp(20)
            params.topMargin = g.boardTop.toInt()
            params.height = g.squareSize.toInt()
            evalBar.layoutParams = params
        }
    }

    fun teardown() {
        destroyed = true
        mainHandler.removeCallbacks(geometryRunnable)
        mainHandler.post {
            try {
                overlayView.teardown()
                evalBar.teardown()
                pill.teardown()
                (overlayView.parent as? ViewGroup)?.removeView(overlayView)
                (evalBar.parent as? ViewGroup)?.removeView(evalBar)
                (pill.parent as? ViewGroup)?.removeView(pill)
            } catch (e: Throwable) {
                com.chessassist.lsposed.util.Slog.e("разбор оверлея", e)
            }
        }
        Thread {
            engine.stop()
        }.apply { isDaemon = true; name = "cvp-engine-stop"; start() }
    }

    private fun dp(v: Int): Int = (v * activity.resources.displayMetrics.density).toInt()
}
