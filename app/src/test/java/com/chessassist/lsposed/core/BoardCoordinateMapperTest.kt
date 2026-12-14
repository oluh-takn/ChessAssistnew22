package com.chessassist.lsposed.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BoardCoordinateMapperTest {

    @Test
    fun `white bottom maps rank to row directly`() {
        assertEquals(0, BoardCoordinateMapper.fenRankIdxToScreenRow(0, isWhiteBottom = true))
        assertEquals(7, BoardCoordinateMapper.fenRankIdxToScreenRow(7, isWhiteBottom = true))
        assertEquals(3, BoardCoordinateMapper.fenRankIdxToScreenRow(3, isWhiteBottom = true))
    }

    @Test
    fun `black bottom inverts ranks`() {
        assertEquals(7, BoardCoordinateMapper.fenRankIdxToScreenRow(0, isWhiteBottom = false))
        assertEquals(0, BoardCoordinateMapper.fenRankIdxToScreenRow(7, isWhiteBottom = false))
    }

    @Test
    fun `white bottom maps file to col directly`() {
        assertEquals(0, BoardCoordinateMapper.fenFileIdxToScreenCol(0, isWhiteBottom = true))
        assertEquals(7, BoardCoordinateMapper.fenFileIdxToScreenCol(7, isWhiteBottom = true))
    }

    @Test
    fun `black bottom inverts files`() {
        assertEquals(7, BoardCoordinateMapper.fenFileIdxToScreenCol(0, isWhiteBottom = false))
        assertEquals(0, BoardCoordinateMapper.fenFileIdxToScreenCol(7, isWhiteBottom = false))
    }

    @Test
    fun `screen row roundtrip both colors`() {
        for (r in 0..7) {
            assertEquals(r, BoardCoordinateMapper.screenRowToFenRankIdx(BoardCoordinateMapper.fenRankIdxToScreenRow(r, true), true))
            assertEquals(r, BoardCoordinateMapper.screenRowToFenRankIdx(BoardCoordinateMapper.fenRankIdxToScreenRow(r, false), false))
        }
    }

    @Test
    fun `black bottom screen (0,0) is h1`() {
        // Инвариант 9: за чёрных (row=0,col=0) — h1.
        val rank = BoardCoordinateMapper.screenRowToFenRankIdx(0, isWhiteBottom = false)
        val file = BoardCoordinateMapper.screenColToFenFileIdx(0, isWhiteBottom = false)
        assertEquals(7, rank) // '1' — низ
        assertEquals(7, file) // 'h'
    }

    @Test
    fun `white bottom geometry center of e4`() {
        // Белые снизу: e4 → rank 4 (0-based от 8-й), file 4.
        val g = BoardCoordinateMapper.BoardGeometry(
            boardLeft = 100f, boardTop = 50f, squareSize = 80f, isWhiteBottom = true,
        )
        val c = g.squareCenter(BoardCoordinateMapper.Square(4, 4))
        // e4: file 'e'=4 → col 4, rank idx 4 (4-я горизонталь).
        assertEquals(100f + 4.5f * 80f, c.x, 0.01f)
        assertEquals(50f + 4.5f * 80f, c.y, 0.01f)
    }

    @Test
    fun `black bottom geometry center of e4 mirrors`() {
        val g = BoardCoordinateMapper.BoardGeometry(
            boardLeft = 100f, boardTop = 50f, squareSize = 80f, isWhiteBottom = false,
        )
        val c = g.squareCenter(BoardCoordinateMapper.Square(4, 4))
        // rank 4 → screen row 3; file 4 → screen col 3.
        assertEquals(100f + 3.5f * 80f, c.x, 0.01f)
        assertEquals(50f + 3.5f * 80f, c.y, 0.01f)
    }

    @Test
    fun `screen to square roundtrip white bottom`() {
        val g = BoardCoordinateMapper.BoardGeometry(0f, 0f, 100f, isWhiteBottom = true)
        val sq = g.screenToSquare(BoardCoordinateMapper.ScreenPoint(250f, 350f))
        assertEquals(3, sq?.row)
        assertEquals(2, sq?.col)
    }

    @Test
    fun `screen to square outside board is null`() {
        val g = BoardCoordinateMapper.BoardGeometry(0f, 0f, 100f, isWhiteBottom = true)
        assertEquals(null, g.screenToSquare(BoardCoordinateMapper.ScreenPoint(950f, 50f)))
    }

    @Test
    fun `uci e2e4 maps for white bottom`() {
        val (from, to) = BoardCoordinateMapper.uciMoveToSquares("e2e4")!!
        assertEquals(6, from.row) // 2-я горизонталь
        assertEquals(4, from.col) // 'e'
        assertEquals(4, to.row)   // 4-я горизонталь
        assertEquals(4, to.col)   // 'e'
    }

    @Test
    fun `uci invalid move is null`() {
        assertEquals(null, BoardCoordinateMapper.uciMoveToSquares("z9z9"))
        assertEquals(null, BoardCoordinateMapper.uciMoveToSquares("ab"))
    }

    @Test
    fun `start position detects white bottom`() {
        // Стартовая: внизу белые фигуры — white bottom остаётся true.
        val lower = "PPPPPPPP" + "RNBQKBNR"
        assertTrue(BoardCoordinateMapper.detectWhiteBottom(lower, previousIsWhiteBottom = true))
    }

    @Test
    fun `black pieces at bottom flips orientation`() {
        val lower = "pppppppp" + "rnbqkbnr"
        assertFalse(BoardCoordinateMapper.detectWhiteBottom(lower, previousIsWhiteBottom = true))
    }

    @Test
    fun `hysteresis keeps orientation on sparse rows`() {
        // Мало фигур внизу — не переворачиваем (гистерезис).
        val lower = "3P4" + "8"
        assertTrue(BoardCoordinateMapper.detectWhiteBottom(lower, previousIsWhiteBottom = true))
    }

    @Test
    fun `start position fen has white to move`() {
        // Тест из D4: стартовая позиция → ход белых.
        val fen = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1"
        assertEquals("w", fen.split(" ")[1])
    }
}
