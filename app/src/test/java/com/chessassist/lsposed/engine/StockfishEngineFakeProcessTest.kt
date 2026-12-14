package com.chessassist.lsposed.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Тест-фейк процесса (скриптованный stdin/stdout) — без реального бинарника
 * (spec D3 приёмка). Скрипт-«движок» на /bin/sh: отвечает uciok/readyok,
 * рисует info-строки, отдаёт bestmove.
 */
class StockfishEngineFakeProcessTest {

    private val tempDir: File by lazy {
        val d = File.createTempFile("cvp-engine-test", "")
        d.delete()
        d.mkdirs()
        d
    }

    private val fakeEngineScript: File by lazy {
        val f = File(tempDir, "libstockfish.so")
        f.writeText(
            "#!/bin/sh\n" +
                "while IFS= read -r line; do\n" +
                "  case \"\$line\" in\n" +
                "    uci) echo \"id name FakeFish\"; echo \"uciok\" ;;\n" +
                "    isready) echo \"readyok\" ;;\n" +
                "    \"position fen\"*) echo \"info depth 1 multipv 1 score cp 10 pv e2e4\" ;;\n" +
                "    \"go\"*)\n" +
                "        echo \"info depth 10 multipv 1 score cp 35 pv g1f3 e7e5\"\n" +
                "        echo \"info depth 12 multipv 1 score cp 38 pv g1f3\"\n" +
                "        echo \"bestmove g1f3 ponder e7e5\"\n" +
                "        ;;\n" +
                "    quit) exit 0 ;;\n" +
                "  esac\n" +
                "done\n",
        )
        f.setExecutable(true)
        f
    }

    private fun newEngine(verifyElf: Boolean) = StockfishEngine(
        nativeLibraryDir = tempDir.absolutePath,
        logFn = { },
        verifyElf = verifyElf,
        readyTimeoutMs = 1500L,
        pollGraceMs = 500L,
        firstAnalysisGraceMs = 0L,
        restartDelayMs = 10L,
    )

    @Test
    fun `absent binary reports honest status`() {
        val engine = newEngine(verifyElf = true)
        assertEquals(StockfishEngine.BinaryCheck.Absent, engine.binaryCheck())
        assertEquals(false, engine.start())
    }

    @Test
    fun `shell script without elf header is rejected in production mode`() {
        fakeEngineScript // создаёт скрипт без ELF-заголовка
        val engine = newEngine(verifyElf = true)
        val check = engine.binaryCheck()
        assertTrue("expected BadElf, got $check", check is StockfishEngine.BinaryCheck.BadElf)
    }

    @Test
    fun `handshake and analysis work against fake process`() {
        fakeEngineScript
        val engine = newEngine(verifyElf = false)
        assertTrue(engine.start())
        val result = engine.analyze(
            fen = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1",
            elo = 2000,
            isUltra = false,
            multiPv = 1,
            movetimeMs = 200,
        )
        assertTrue(result is UciParser.Result.BestMove)
        result as UciParser.Result.BestMove
        assertEquals("g1f3", result.move)
        assertEquals("e7e5", result.ponder)
        // Главная линия — максимальная глубина (12, cp 38).
        assertEquals(38, result.lines.first().scoreCp)
        assertEquals(12, result.lines.first().depth)
        engine.stop()
    }

    @Test
    fun `kill process then analyze restarts engine`() {
        fakeEngineScript
        val engine = newEngine(verifyElf = false)
        assertTrue(engine.start())
        // Убить процесс — движок должен восстановиться сам (инвариант 6).
        engine.stop()
        val result = engine.analyze(
            fen = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1",
            elo = 2000,
            isUltra = false,
            multiPv = 1,
            movetimeMs = 200,
        )
        assertTrue(result is UciParser.Result.BestMove)
        engine.stop()
    }
}
