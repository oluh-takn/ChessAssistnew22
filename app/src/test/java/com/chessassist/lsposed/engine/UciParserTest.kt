package com.chessassist.lsposed.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UciParserTest {

    @Test
    fun `info line with cp score parses`() {
        val line = "info depth 12 seldepth 15 multipv 1 score cp 42 nodes 1200 nps 100000 hashfull 0 tbhits 0 time 12 pv e2e4 e7e5"
        val pv = UciParser.parseInfoLine(line)
        assertNotNull(pv)
        assertEquals(1, pv!!.multiPvIndex)
        assertEquals(12, pv.depth)
        assertEquals(42, pv.scoreCp)
        assertNull(pv.mateIn)
        assertEquals(listOf("e2e4", "e7e5"), pv.moves)
    }

    @Test
    fun `info line with negative cp parses`() {
        val line = "info depth 8 multipv 2 score cp -137 pv d2d4"
        val pv = UciParser.parseInfoLine(line)
        assertNotNull(pv)
        assertEquals(2, pv!!.multiPvIndex)
        assertEquals(-137, pv.scoreCp)
    }

    @Test
    fun `info line with mate parses`() {
        val line = "info depth 9 multipv 1 score mate 3 pv f6f7"
        val pv = UciParser.parseInfoLine(line)
        assertNotNull(pv)
        assertEquals(3, pv!!.mateIn)
    }

    @Test
    fun `negative mate parses`() {
        val line = "info depth 9 multipv 1 score mate -2 pv a1a2"
        val pv = UciParser.parseInfoLine(line)
        assertNotNull(pv)
        assertEquals(-2, pv!!.mateIn)
    }

    @Test
    fun `info without pv is ignored`() {
        assertNull(UciParser.parseInfoLine("info depth 5 nodes 300"))
        assertNull(UciParser.parseInfoLine("Chess960 starting position engine."))
    }

    @Test
    fun `bestmove with ponder parses`() {
        val res = UciParser.parseBestMove("bestmove e2e4 ponder e7e5")
        assertNotNull(res)
        assertEquals("e2e4", res!!.first)
        assertEquals("e7e5", res.second)
    }

    @Test
    fun `bestmove without ponder parses`() {
        val res = UciParser.parseBestMove("bestmove d2d4")
        assertNotNull(res)
        assertEquals("d2d4", res!!.first)
        assertNull(res.second)
    }

    @Test
    fun `bestmove none parses to null`() {
        assertNull(UciParser.parseBestMove("bestmove (none)"))
        assertNull(UciParser.parseBestMove("bestmove none"))
        assertNull(UciParser.parseInfoLine("bestmove e2e4"))
    }

    @Test
    fun `handshake markers`() {
        assertTrue(UciParser.isUciOk("uciok"))
        assertFalse(UciParser.isUciOk("uciok extra"))
        assertTrue(UciParser.isReadyOk("readyok"))
        assertFalse(UciParser.isReadyOk("uciok"))
    }

    @Test
    fun `merge keeps max depth per multipv index`() {
        val lines = listOf(
            UciParser.PvLine(1, 30, null, 6, listOf("a1a2")),
            UciParser.PvLine(1, 40, null, 10, listOf("b1b2")),
            UciParser.PvLine(2, 10, null, 9, listOf("c1c2")),
            UciParser.PvLine(2, 20, null, 7, listOf("d1d2")),
        )
        val merged = UciParser.mergeByMultiPv(lines)
        assertEquals(2, merged.size)
        assertEquals(10, merged[0].depth)
        assertEquals(40, merged[0].scoreCp)
        assertEquals(9, merged[1].depth)
    }

    @Test
    fun `eval formatting white positive`() {
        val pv = UciParser.PvLine(1, 140, null, 10, listOf("e2e4"))
        assertEquals("+1.4", pv.formatEval(whiteView = true))
    }

    @Test
    fun `eval formatting black view flips sign`() {
        val pv = UciParser.PvLine(1, 140, null, 10, listOf("e2e4"))
        assertEquals("-1.4", pv.formatEval(whiteView = false))
    }

    @Test
    fun `eval formatting negative small`() {
        val pv = UciParser.PvLine(1, -80, null, 10, listOf("e2e4"))
        assertEquals("-0.8", pv.formatEval(whiteView = true))
        assertEquals("+0.8", pv.formatEval(whiteView = false))
    }

    @Test
    fun `eval formatting mate`() {
        val mate = UciParser.PvLine(1, null, 3, 12, listOf("f6f7"))
        assertEquals("M3", mate.formatEval(whiteView = true))
        val mateNeg = UciParser.PvLine(1, null, -3, 12, listOf("f6f7"))
        assertEquals("M3", mateNeg.formatEval(whiteView = true))
    }

    @Test
    fun `white centipawns normalizes for black`() {
        val pv = UciParser.PvLine(1, 100, null, 10, listOf("e2e4"))
        assertEquals(100, pv.whiteCentipawns(whiteView = true))
        assertEquals(-100, pv.whiteCentipawns(whiteView = false))
    }

    @Test
    fun `mate centipawns are large`() {
        val pv = UciParser.PvLine(1, null, 1, 12, listOf("f6f7"))
        assertTrue(pv.whiteCentipawns(true) >= 9000)
        val pvLost = UciParser.PvLine(1, null, -1, 12, listOf("f6f7"))
        assertTrue(pvLost.whiteCentipawns(true) <= -9000)
    }
}
