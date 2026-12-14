package com.chessassist.lsposed.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FenValidatorTest {

    private val startFen = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1"

    @Test
    fun `valid start fen is valid`() {
        assertEquals(FenValidator.Outcome.VALID, FenValidator.validate(startFen))
    }

    @Test
    fun `after e4 position is valid`() {
        val fen = "rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq - 0 1"
        assertEquals(FenValidator.Outcome.VALID, FenValidator.validate(fen))
    }

    @Test
    fun `wrong number of rows is invalid`() {
        val fen = "rnbqkbnr/pppppppp/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1"
        assertEquals(FenValidator.Outcome.INVALID, FenValidator.validate(fen))
    }

    @Test
    fun `wrong number of slashes is invalid`() {
        val fen = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR/ w KQkq - 0 1"
        assertEquals(FenValidator.Outcome.INVALID, FenValidator.validate(fen))
    }

    @Test
    fun `two white kings is invalid`() {
        val fen = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKKNR w KQkq - 0 1"
        assertEquals(FenValidator.Outcome.INVALID, FenValidator.validate(fen))
    }

    @Test
    fun `missing black king is invalid`() {
        val fen = "rnbq1bnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1"
        assertEquals(FenValidator.Outcome.INVALID, FenValidator.validate(fen))
    }

    @Test
    fun `pawn on first rank is invalid`() {
        val fen = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/PNBQKBNR w KQkq - 0 1"
        // 1-я горизонталь (низ) — последний ряд.
        assertEquals(FenValidator.Outcome.INVALID, FenValidator.validate(fen))
    }

    @Test
    fun `pawn on eighth rank is invalid`() {
        val fen = "PNBQKBNR/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1"
        assertEquals(FenValidator.Outcome.INVALID, FenValidator.validate(fen))
    }

    @Test
    fun `kings adjacent is invalid`() {
        // Белый король e1, чёрный e2 — соседи.
        val fen = "4k3/8/8/8/8/8/4p3/4K3 w - - 0 1"
        // короли не соседние? e2 и e1 — соседние по вертикали: но у нас p на e2.
        val fenKings = "4k3/8/8/8/8/8/4K3/4k3 w - - 0 1"
        assertEquals(FenValidator.Outcome.INVALID, FenValidator.validate(fenKings))
        assertNotNull(fen)
    }

    @Test
    fun `castling flags without rooks are repaired to dash`() {
        val fen = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBN1 w KQkq - 0 1"
        // Ладья h1 снята: флаг K неконсистентен и отбрасывается; Qkq остаются
        // (a1-ладья, e1-король и все чёрные фигуры на стартовых местах).
        val outcome = FenValidator.validate(fen)
        assertEquals(FenValidator.Outcome.VALID_AFTER_SWAP, outcome)
        val normalized = FenValidator.normalize(fen)
        assertNotNull(normalized)
        assertEquals("Qkq", normalized!!.split(" ")[2])
    }

    @Test
    fun `white castling flags drop when no white rooks remain`() {
        val fen = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/1NBQKBN1 w KQkq - 0 1"
        assertEquals(FenValidator.Outcome.VALID_AFTER_SWAP, FenValidator.validate(fen))
        // Обе белые ладьи сняты → KQ отбрасываются; чёрные kq остаются.
        assertEquals("kq", FenValidator.normalize(fen)!!.split(" ")[2])
    }

    @Test
    fun `castling flags with pieces in place stay`() {
        assertEquals(
            FenValidator.Outcome.VALID,
            FenValidator.validate(startFen),
        )
        assertEquals("KQkq", FenValidator.normalize(startFen)!!.split(" ")[2])
    }

    @Test
    fun `wrong castling flag letters is invalid`() {
        val fen = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KXkq - 0 1"
        assertEquals(FenValidator.Outcome.INVALID, FenValidator.validate(fen))
    }

    @Test
    fun `extra seventh field is invalid`() {
        val fen = "$startFen extra"
        assertEquals(FenValidator.Outcome.INVALID, FenValidator.validate(fen))
    }

    @Test
    fun `five fields is invalid`() {
        val fen = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq -"
        assertEquals(FenValidator.Outcome.INVALID, FenValidator.validate(fen))
    }

    @Test
    fun `wrong side letter is invalid`() {
        val fen = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR x KQkq - 0 1"
        assertEquals(FenValidator.Outcome.INVALID, FenValidator.validate(fen))
    }

    @Test
    fun `digit zero in row is invalid`() {
        val fen = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPP0P/RNBQKBNR w KQkq - 0 1"
        assertEquals(FenValidator.Outcome.INVALID, FenValidator.validate(fen))
    }

    @Test
    fun `row width over 8 is invalid`() {
        val fen = "rnbqkbnr/pppppppp/9/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1"
        assertEquals(FenValidator.Outcome.INVALID, FenValidator.validate(fen))
    }

    @Test
    fun `side swap repairs wrong turn`() {
        // Позиция после 1. e4, но с 'w' — инверсия чинит.
        val fen = "rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR w KQkq - 0 1"
        val swapped = FenValidator.swapSideToMove(fen)
        assertNotNull(swapped)
        assertTrue(swapped!!.endsWith("0 1"))
        assertEquals(FenValidator.Outcome.VALID, FenValidator.validate(swapped))
    }

    @Test
    fun `structurally valid fen passes unchanged even with wrong turn`() {
        // Инвариант 8: инверсия w↔b — попытка ремонта только для невалидных FEN;
        // структурно валидный FEN возвращается как есть.
        val fen = "rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR w KQkq - 0 1"
        val res = FenValidator.validateOrSwap(fen)
        assertNotNull(res)
        assertEquals(FenValidator.Outcome.VALID, res!!.second)
        assertEquals('w', res.first.split(" ")[1][0])
    }

    @Test
    fun `swap on nonsense is null`() {
        assertNull(FenValidator.validateOrSwap("мусор"))
        assertFalse(FenValidator.validate("мусор") == FenValidator.Outcome.VALID)
    }

    @Test
    fun `legal middlegame position passes`() {
        val fen = "r1bqk2r/pppp1ppp/2n2n2/2b1p3/2B1P3/2N2N2/PPPP1PPP/R1BQK2R w KQkq - 0 1"
        assertEquals(FenValidator.Outcome.VALID, FenValidator.validate(fen))
    }
}
