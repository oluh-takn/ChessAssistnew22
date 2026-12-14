package com.chessassist.lsposed.core

/**
 * Полная валидация FEN до отправки в движок (инвариант 8).
 * Чистая логика без Android-зависимостей — покрыта unit-тестами.
 */
object FenValidator {

    private const val BOARD_ROWS = 8
    private const val ROW_SEPARATORS = 7
    private const val FEN_FIELDS = 6

    /** Результат валидации: VALID_AFTER_* — FEN восстановлен (инверсия хода или флаги рокировки → '-'). */
    enum class Outcome { VALID, VALID_AFTER_SWAP, INVALID }

    /** Стартовый ряд для флагов рокировки (FEN: индекс 0 — 8-я горизонталь/чёрные). */
    private const val WHITE_BACKRANK = 7
    private const val BLACK_BACKRANK = 0
    private const val WHITE_KING_FILE = 'e'
    private const val BLACK_KING_FILE = 'e'

    fun validate(fen: String): Outcome {
        val trimmed = fen.trim()
        val fields = trimmed.split(" ")
        if (fields.size != FEN_FIELDS) return Outcome.INVALID
        val board = fields[0]
        val sideToMove = fields[1]
        val castling = fields[2]
        val ep = fields[3]
        val halfmove = fields[4]
        val fullmove = fields[5]

        if (sideToMove != "w" && sideToMove != "b") return Outcome.INVALID
        if (halfmove.isNotEmpty() && halfmove.toIntOrNull()?.let { it < 0 } != false) return Outcome.INVALID
        if (fullmove.isNotEmpty() && fullmove.toIntOrNull()?.let { it < 1 } != false) return Outcome.INVALID
        if (ep != "-") {
            val file = ep.getOrNull(0) ?: return Outcome.INVALID
            val rank = ep.getOrNull(1) ?: return Outcome.INVALID
            if (file !in 'a'..'h') return Outcome.INVALID
            if (rank !in '1'..'8') return Outcome.INVALID
            if (ep.length != 2) return Outcome.INVALID
        }

        val ranks = board.split("/")
        if (ranks.size != BOARD_ROWS) return Outcome.INVALID
        if (board.count { it == '/' } != ROW_SEPARATORS) return Outcome.INVALID

        // Каждый ряд: сумма цифр и букв = 8; допустимы только шахматные символы.
        for (rank in ranks) {
            var width = 0
            for (c in rank) {
                when {
                    c.isDigit() -> {
                        if (c == '0' || c == '9') return Outcome.INVALID
                        width += c - '0'
                    }
                    c in "pnbrqkPNBRQK" -> width += 1
                    else -> return Outcome.INVALID
                }
            }
            if (width != 8) return Outcome.INVALID
        }

        // Ровно один K и один k.
        val whiteKings = board.count { it == 'K' }
        val blackKings = board.count { it == 'k' }
        if (whiteKings != 1 || blackKings != 1) return Outcome.INVALID

        // Пешек нет на 1-й и 8-й горизонтали.
        if (ranks.first().any { it == 'p' || it == 'P' }) return Outcome.INVALID
        if (ranks.last().any { it == 'p' || it == 'P' }) return Outcome.INVALID

        // Короли не на соседних клетках.
        val whiteKing = findKing(ranks, 'K') ?: return Outcome.INVALID
        val blackKing = findKing(ranks, 'k') ?: return Outcome.INVALID
        if (kingsAdjacent(whiteKing, blackKing)) return Outcome.INVALID

        // Флаги рокировки: неизвестные буквы — INVALID; известные буквы с фигурами
        // не на стартовых местах — восстанавливаются в '-' (инвариант 8).
        if (castling.any { it !in "KQkq" }) return Outcome.INVALID
        // Инвариант 8: неконсистентные флаги => '-'.
        val normalizedCastling = normalizeCastling(castling, ranks)

        val repaired = listOf(
            board,
            sideToMove,
            normalizedCastling,
            ep,
            halfmove.ifEmpty { "0" },
            fullmove.ifEmpty { "1" },
        ).joinToString(" ")

        return if (repaired == trimmed) Outcome.VALID else Outcome.VALID_AFTER_SWAP
    }

    /**
     * Полный цикл: валидация, затем инверсия хода w↔b как первая попытка
     * ремонта (инвариант 8). Возвращает исправленный FEN и исход.
     */
    fun validateOrSwap(fen: String): Pair<String, Outcome>? {
        when (val outcome = validate(fen)) {
            Outcome.VALID -> return fen.trim() to Outcome.VALID
            Outcome.INVALID -> {
                val swapped = swapSideToMove(fen) ?: return null
                return if (validate(swapped) == Outcome.VALID) swapped to Outcome.VALID_AFTER_SWAP else null
            }
            Outcome.VALID_AFTER_SWAP -> return normalize(fen)?.let { it to outcome }
        }
    }

    /** Нормализация: пустые счётчики и неконсистентные флаги рокировки исправляются. */
    fun normalize(fen: String): String? {
        val fields = fen.trim().split(" ")
        if (fields.size != FEN_FIELDS) return null
        val castling = normalizeCastling(fields[2], fields[0].split("/"))
        return listOf(
            fields[0],
            fields[1],
            castling,
            fields[3],
            fields[4].ifEmpty { "0" },
            fields[5].ifEmpty { "1" },
        ).joinToString(" ")
    }

    /** Инверсия очереди хода w↔b (первая попытка ремонта, инвариант 8). */
    fun swapSideToMove(fen: String): String? {
        val fields = fen.trim().split(" ")
        if (fields.size != FEN_FIELDS) return null
        val swapped = when (fields[1]) {
            "w" -> "b"
            "b" -> "w"
            else -> return null
        }
        return listOf(fields[0], swapped, fields[2], fields[3], fields[4], fields[5]).joinToString(" ")
    }

    private fun findKing(ranks: List<String>, king: Char): Pair<Int, Int>? {
        ranks.forEachIndexed { rankIdx, row ->
            var file = 0
            for (c in row) {
                if (c.isDigit()) {
                    file += c - '0'
                } else {
                    if (c == king) return rankIdx to file
                    file++
                }
            }
        }
        return null
    }

    private fun kingsAdjacent(a: Pair<Int, Int>, b: Pair<Int, Int>): Boolean {
        val dr = kotlin.math.abs(a.first - b.first)
        val df = kotlin.math.abs(a.second - b.second)
        return dr <= 1 && df <= 1
    }

    /**
     * Неконсистентные флаги рокировки заменяются на '-' (инвариант 8).
     * Неизвестные буквы отбрасываются; валидность букв проверяет вызывающий.
     */
    private fun normalizeCastling(castling: String, ranks: List<String>): String {
        if (castling == "-") return "-"
        val kept = buildString {
            for (c in castling) {
                val ok = when (c) {
                    'K' -> pieceAt(ranks, WHITE_BACKRANK, 'h') == 'R' && pieceAt(ranks, WHITE_BACKRANK, 'e') == 'K'
                    'Q' -> pieceAt(ranks, WHITE_BACKRANK, 'a') == 'R' && pieceAt(ranks, WHITE_BACKRANK, 'e') == 'K'
                    'k' -> pieceAt(ranks, BLACK_BACKRANK, 'h') == 'r' && pieceAt(ranks, BLACK_BACKRANK, 'e') == 'k'
                    'q' -> pieceAt(ranks, BLACK_BACKRANK, 'a') == 'r' && pieceAt(ranks, BLACK_BACKRANK, 'e') == 'k'
                    else -> false
                }
                if (ok) append(c)
            }
        }
        return if (kept.isEmpty()) "-" else kept
    }

    /** Фигура на (rankIndex от 8-й горизонтали вниз, file 'a'..'h'). */
    private fun pieceAt(ranks: List<String>, rankIdx: Int, file: Char): Char? {
        if (rankIdx !in ranks.indices) return null
        val fileIdx = file - 'a'
        var current = 0
        for (c in ranks[rankIdx]) {
            if (c.isDigit()) {
                if (current <= fileIdx && fileIdx < current + (c - '0')) return null
                current += c - '0'
            } else {
                if (current == fileIdx) return c
                current++
            }
        }
        return null
    }
}
