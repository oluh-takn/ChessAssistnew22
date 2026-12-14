package com.chessassist.lsposed.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FenDebounceTest {

    @Test
    fun `first fen is processed`() {
        val d = FenDebounce()
        assertTrue(d.shouldProcess("FEN_A", nowMs = 0L, minIntervalMs = 300L))
    }

    @Test
    fun `same fen within interval is dropped`() {
        val d = FenDebounce()
        assertTrue(d.shouldProcess("FEN_A", 0L, 300L))
        assertFalse(d.shouldProcess("FEN_A", 100L, 300L))
    }

    @Test
    fun `same fen after interval passes`() {
        val d = FenDebounce()
        assertTrue(d.shouldProcess("FEN_A", 0L, 300L))
        assertTrue(d.shouldProcess("FEN_A", 400L, 300L))
    }

    @Test
    fun `different fen always passes`() {
        val d = FenDebounce()
        assertTrue(d.shouldProcess("FEN_A", 0L, 300L))
        assertTrue(d.shouldProcess("FEN_B", 50L, 300L))
        assertFalse(d.shouldProcess("FEN_B", 60L, 300L))
    }

    @Test
    fun `reset clears memory`() {
        val d = FenDebounce()
        assertTrue(d.shouldProcess("FEN_A", 0L, 300L))
        d.reset()
        assertTrue(d.shouldProcess("FEN_A", 10L, 300L))
    }
}
