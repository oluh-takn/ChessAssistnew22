package com.chessassist.lsposed.core

/**
 * Единая математика координат FEN ↔ экран (инвариант 9).
 * isWhiteBottom = true:  fenRankIdx = screenRow, fenFileIdx = screenCol.
 * isWhiteBottom = false: fenRankIdx = 7 - screenRow, fenFileIdx = 7 - screenCol
 * (за чёрных (row=0,col=0) — это h1).
 */
object BoardCoordinateMapper {

    data class Square(val row: Int, val col: Int) {
        init {
            require(row in 0..7 && col in 0..7) { "Square out of board: $row,$col" }
        }
    }

    /** Центр клетки на экране в пикселях. */
    data class ScreenPoint(val x: Float, val y: Float)

    /** Экранная геометрия доски: верхний левый угол и размер клетки. */
    data class BoardGeometry(
        val boardLeft: Float,
        val boardTop: Float,
        val squareSize: Float,
        val isWhiteBottom: Boolean,
    ) {
        fun squareCenter(square: Square): ScreenPoint = ScreenPoint(
            x = boardLeft + (fileToScreenCol(square.col) + 0.5f) * squareSize,
            y = boardTop + (rankToScreenRow(square.row) + 0.5f) * squareSize,
        )

        fun screenToSquare(point: ScreenPoint): Square? {
            val col = ((point.x - boardLeft) / squareSize).toInt()
            val row = ((point.y - boardTop) / squareSize).toInt()
            if (col !in 0..7 || row !in 0..7) return null
            return Square(screenRowToRank(row), screenColToFile(col))
        }

        private fun rankToScreenRow(rank: Int): Int = if (isWhiteBottom) rank else 7 - rank
        private fun fileToScreenCol(file: Int): Int = if (isWhiteBottom) file else 7 - file
        private fun screenRowToRank(row: Int): Int = if (isWhiteBottom) row else 7 - row
        private fun screenColToFile(col: Int): Int = if (isWhiteBottom) col else 7 - col
    }

    /** FEN-горизонталь (0 = 8-я) → экранная строка. */
    fun fenRankIdxToScreenRow(fenRankIdx: Int, isWhiteBottom: Boolean): Int =
        if (isWhiteBottom) fenRankIdx else 7 - fenRankIdx

    /** FEN-файл (0 = 'a') → экранная колонка. */
    fun fenFileIdxToScreenCol(fenFileIdx: Int, isWhiteBottom: Boolean): Int =
        if (isWhiteBottom) fenFileIdx else 7 - fenFileIdx

    /** Экранная строка → FEN-горизонталь. */
    fun screenRowToFenRankIdx(screenRow: Int, isWhiteBottom: Boolean): Int =
        if (isWhiteBottom) screenRow else 7 - screenRow

    /** Экранная колонка → FEN-файл. */
    fun screenColToFenFileIdx(screenCol: Int, isWhiteBottom: Boolean): Int =
        if (isWhiteBottom) screenCol else 7 - screenCol

    /** UCI-ход "e2e4" → пара FEN-квадратов. */
    fun uciMoveToSquares(uci: String): Pair<Square, Square>? {
        if (uci.length < 4) return null
        val fromFile = uci[0] - 'a'
        val fromRank = '8' - uci[1]
        val toFile = uci[2] - 'a'
        val toRank = '8' - uci[3]
        if (fromFile !in 0..7 || toFile !in 0..7 || fromRank !in 0..7 || toRank !in 0..7) return null
        return Square(fromRank, fromFile) to Square(toRank, toFile)
    }

    /**
     * Автоопределение цвета по нижним рядам с гистерезисом (инвариант 9).
     * Смотрим фигуры в двух нижних рядах экрана: если там преимущественно чёрные
     * фигуры — доска перевёрнута (игрок за чёрных).
     */
    fun detectWhiteBottom(lowerRowsFen: String, previousIsWhiteBottom: Boolean): Boolean {
        // lowerRowsFen — содержимое двух нижних экранных рядов, слева направо.
        var whiteCount = 0
        var blackCount = 0
        for (c in lowerRowsFen) {
            when {
                c.isUpperCase() && c in "PNBRQK" -> whiteCount++
                c.isLowerCase() && c in "pnbrqk" -> blackCount++
            }
        }
        // Гистерезис: переворот только при явном преимуществе чужих фигур внизу.
        val flippedIsWhiteBottom = blackCount > whiteCount && blackCount >= 6
        val unflippedIsWhiteBottom = whiteCount >= blackCount
        return when {
            previousIsWhiteBottom && flippedIsWhiteBottom -> false
            !previousIsWhiteBottom && unflippedIsWhiteBottom && whiteCount >= 6 -> true
            else -> previousIsWhiteBottom
        }
    }
}
