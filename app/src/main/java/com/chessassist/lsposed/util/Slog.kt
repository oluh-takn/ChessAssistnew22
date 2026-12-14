package com.chessassist.lsposed.util

import de.robv.android.xposed.XposedBridge

/**
 * Единая точка логирования модуля в LSPosed-Bridge.
 */
object Slog {
    private const val TAG = "ChessAssist"

    fun i(msg: String) {
        XposedBridge.log("[$TAG] $msg")
    }

    fun e(what: String, t: Throwable?) {
        XposedBridge.log("[$TAG] Ошибка $what: ${t?.javaClass?.name}: ${t?.message}")
        t?.let { XposedBridge.log(it) }
    }
}
