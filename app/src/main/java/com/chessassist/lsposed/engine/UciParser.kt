package com.chessassist.lsposed.engine

/**
 * Разбор UCI-вывода Stockfish (spec D3). Чистые функции — покрыты unit-тестами.
 */
object UciParser {

    /** Одна линия анализа MultiPV. */
    data class PvLine(
        val multiPvIndex: Int,
        val scoreCp: Int?,
        val mateIn: Int?,
        val depth: Int,
        val moves: List<String>,
    ) {
        /** Знак нормируется за белых: плюс = перевес белых. */
        fun whiteCentipawns(whiteView: Boolean): Int {
            val raw = when {
                mateIn != null -> {
                    val cp = if (mateIn > 0) 10000 - mateIn * 10 else -10000 - mateIn * 10
                    cp
                }
                scoreCp != null -> scoreCp
                else -> 0
            }
            return if (whiteView) raw else -raw
        }

        /** Формат +1.4 / -0.8 / M3. */
        fun formatEval(whiteView: Boolean): String {
            mateIn?.let {
                return "M${kotlin.math.abs(it)}"
            }
            val cp = whiteCentipawns(whiteView)
            val sign = if (cp >= 0) "+" else "-"
            val whole = kotlin.math.abs(cp) / 100
            val frac = (kotlin.math.abs(cp) % 100) / 10
            return "$sign$whole.$frac"
        }
    }

    /** Итог анализа: bestmove или последний PV при его отсутствии. */
    sealed class Result {
        data class BestMove(val move: String, val ponder: String?, val lines: List<PvLine>) : Result()
        data class NoBestMove(val reason: Reason, val lines: List<PvLine>) : Result()

        enum class Reason { TIMEOUT, DEAD, NONE }
    }

    /** Строка `info depth D multipv N score cp X ... pv m1 m2 ...`. */
    fun parseInfoLine(line: String): PvLine? {
        if (!line.startsWith("info ")) return null
        if (!line.contains(" pv ")) return null

        val depth = regexInt(line, "depth") ?: 0
        val multiPv = regexInt(line, "multipv") ?: 1

        val cp = regexInt(line, "score cp")
        val mate = regexInt(line, "score mate")

        val pvIdx = line.indexOf(" pv ")
        if (pvIdx < 0) return null
        val moves = line.substring(pvIdx + 4).trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (moves.isEmpty()) return null

        return PvLine(
            multiPvIndex = multiPv,
            scoreCp = cp,
            mateIn = mate,
            depth = depth,
            moves = moves,
        )
    }

    /** bestmove e2e4 ponder e7e5 / bestmove (none). */
    fun parseBestMove(line: String): Pair<String, String?>? {
        if (!line.startsWith("bestmove ")) return null
        val rest = line.removePrefix("bestmove ").trim()
        if (rest == "(none)" || rest == "none") return null
        val parts = rest.split(Regex("\\s+"))
        val move = parts.getOrNull(0) ?: return null
        var ponder: String? = null
        if (parts.size >= 3 && parts[1] == "ponder") ponder = parts[2]
        return move to ponder
    }

    /** uciok / readyok. */
    fun isUciOk(line: String): Boolean = line.trim() == "uciok"
    fun isReadyOk(line: String): Boolean = line.trim() == "readyok"

    /**
     * Слить несколько PvLine: на каждый multipv-индекс берём строку
     * с максимальной глубиной.
     */
    fun mergeByMultiPv(lines: List<PvLine>): List<PvLine> {
        val best = LinkedHashMap<Int, PvLine>()
        for (l in lines) {
            val cur = best[l.multiPvIndex]
            if (cur == null || l.depth >= cur.depth) best[l.multiPvIndex] = l
        }
        return best.values.sortedBy { it.multiPvIndex }
    }

    private fun regexInt(line: String, key: String): Int? {
        val re = Regex("""\b$key (-?\d+)""")
        return re.find(line)?.groupValues?.get(1)?.toIntOrNull()
    }
}
