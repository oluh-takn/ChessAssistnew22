package com.chessassist.lsposed.core

/**
 * Дебаунс FEN (инвариант 10): повторный FEN, равный предыдущему, не отправляется.
 * Чистая логика — покрыта unit-тестами.
 */
class FenDebounce {
    private var lastFen: String? = null
    private var lastAtMs: Long = 0L

    /**
     * Вернуть true, если FEN нужно отправить в анализ:
     * он отличается от предыдущего, либо с момента прошлого прошло больше [minIntervalMs].
     */
    @Synchronized
    fun shouldProcess(fen: String, nowMs: Long, minIntervalMs: Long = 300L): Boolean {
        if (fen == lastFen && nowMs - lastAtMs < minIntervalMs) return false
        if (fen == lastFen && nowMs - lastAtMs >= minIntervalMs) {
            // Тот же FEN после паузы — позиция не менялась, но перепроверка не мешает.
            lastAtMs = nowMs
            return true
        }
        lastFen = fen
        lastAtMs = nowMs
        return true
    }

    @Synchronized
    fun reset() {
        lastFen = null
        lastAtMs = 0L
    }
}
