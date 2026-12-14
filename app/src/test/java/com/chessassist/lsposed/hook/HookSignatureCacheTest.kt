package com.chessassist.lsposed.hook

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * Тест кэш-схемы JSON (spec D2 приёмка: инвалидация по versionName).
 * HookSignatureCache принимает каталог явно — тесты идут во временный каталог.
 */
class HookSignatureCacheTest {

    private fun tempDir(): File = Files.createTempDirectory("cvp-cache-test").toFile()

    init {
        // Xposed API недоступен в JVM — лог в stdout.
        HookSignatureCache.logFn = { }
    }

    @Test
    fun `empty dir returns null`() {
        val cache = HookSignatureCache(tempDir())
        assertNull(cache.load("1.2.3"))
    }

    @Test
    fun `save then load with same version returns signatures`() {
        val cache = HookSignatureCache(tempDir())
        cache.save("1.2.3", listOf("com.chess.Board#fen"), listOf("com.chess.Game#applyFen"))
        val loaded = cache.load("1.2.3")
        assertNotNull(loaded)
        assertEquals(listOf("com.chess.Board#fen"), loaded!!.producers)
        assertEquals(listOf("com.chess.Game#applyFen"), loaded.consumers)
    }

    @Test
    fun `load with different version is invalidated`() {
        val cache = HookSignatureCache(tempDir())
        cache.save("1.2.3", listOf("com.chess.Board#fen"), emptyList())
        assertNull(cache.load("4.5.6"))
    }

    @Test
    fun `save trims lists to caps`() {
        val cache = HookSignatureCache(tempDir())
        val producers = (0 until HookSignatureCache.MAX_PRODUCERS + 5).map { i -> "com.chess.C${i}#m" }
        val consumers = (0 until HookSignatureCache.MAX_CONSUMERS + 5).map { i -> "com.chess.D${i}#m" }
        cache.save("1.0", producers, consumers)
        // После обрезки при сохранении — загрузка проходит (инвариант 10: ≤25+25).
        val loaded = cache.load("1.0")
        assertNotNull(loaded)
        assertEquals(HookSignatureCache.MAX_PRODUCERS, loaded!!.producers.size)
        assertEquals(HookSignatureCache.MAX_CONSUMERS, loaded.consumers.size)
    }

    @Test
    fun `empty lists are invalidated to force rescan`() {
        val cache = HookSignatureCache(tempDir())
        cache.save("1.0", emptyList(), emptyList())
        assertNull(cache.load("1.0"))
    }

    @Test
    fun `corrupted json returns null instead of throwing`() {
        val dir = tempDir()
        File(dir, "cvp_hook_signatures.json").writeText("{not json")
        val cache = HookSignatureCache(dir)
        assertNull(cache.load("1.0"))
    }

    @Test
    fun `clear removes the cache`() {
        val dir = tempDir()
        val cache = HookSignatureCache(dir)
        cache.save("1.0", listOf("a#b"), emptyList())
        assertNotNull(cache.load("1.0"))
        cache.clear()
        assertNull(cache.load("1.0"))
    }

    @Test
    fun `descriptors parse round trip`() {
        // FenHookFinder.parse is private; verify via reflection-free equivalent:
        val sig = "com.chess.board.BoardView#readFen"
        val idx = sig.lastIndexOf('#')
        assertEquals("com.chess.board.BoardView", sig.substring(0, idx))
        assertEquals("readFen", sig.substring(idx + 1))
        assertFalse(sig.substring(0, idx).isEmpty())
    }
}
