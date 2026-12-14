package com.chessassist.lsposed.engine

import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * UCI-обвязка Stockfish 17 (spec D3, инварианты 1, 2, 3, 5, 6, 7).
 *
 * Модель I/O (инвариант 5): один читающий демон-поток складывает строки в
 * LinkedBlockingQueue; анализ читает очередь через poll() с дедлайном.
 * Блокирующий readLine() внутри анализа запрещён.
 *
 * [logFn] — инъекция логгера: в рантайме LSPosed это XposedBridge.log,
 * в unit-тестах — свой сборщик (Xposed API в JVM недоступен).
 */
class StockfishEngine(
    private val nativeLibraryDir: String,
    private val logFn: (String) -> Unit = { },
    private val verifyElf: Boolean = true,
    private val readyTimeoutMs: Long = 1500L,
    private val pollGraceMs: Long = 2500L,
    private val firstAnalysisGraceMs: Long = 3000L,
    private val restartDelayMs: Long = 2000L,
) {
    companion object {
        const val BINARY_NAME = "libstockfish.so"

        private const val DEFAULT_THREADS = 4
        private const val DEFAULT_HASH_MB = 128
        private const val MOVE_OVERHEAD_MS = 30
    }

    /** Подтипы ошибок движка (инвариант 7). */
    sealed class EngineError(cause: String) : Exception(cause) {
        class Timeout : EngineError("timeout")
        class Dead(detail: String) : EngineError("dead:$detail")
        class None : EngineError("none")

        val statusText: String
            get() = when (this) {
                is Timeout -> "Err:SF(timeout)"
                is Dead -> "Err:SF(dead)"
                is None -> "Err:SF(none)"
            }
    }

    /** Честный статус наличия/запускаемости бинарника (инварианты 1, 2). */
    sealed class BinaryCheck {
        object Absent : BinaryCheck()
        data class BadElf(val reason: String) : BinaryCheck()
        object Ok : BinaryCheck()
    }

    private val running = AtomicBoolean(false)
    private var process: Process? = null
    private var writer: BufferedWriter? = null
    private val outputQueue = LinkedBlockingQueue<String>()
    private var readerThread: Thread? = null
    private var stderrThread: Thread? = null
    private val lock = Any()
    private var firstAnalysis = true

    fun log(msg: String) = logFn(msg)

    fun binaryCheck(): BinaryCheck {
        val f = File(nativeLibraryDir, BINARY_NAME)
        if (!f.exists() || !f.isFile) return BinaryCheck.Absent
        if (!verifyElf) return BinaryCheck.Ok
        // ELF-заголовок: 0x7f 'E' 'L' 'F'; aarch64 => e_machine = 0xB7 (LE).
        val header = ByteArray(20)
        var read = 0
        f.inputStream().use { ins ->
            while (read < header.size) {
                val n = ins.read(header, read, header.size - read)
                if (n < 0) break
                read += n
            }
        }
        if (read < 20) return BinaryCheck.BadElf("short header")
        if (header[0] != 0x7f.toByte() || header[1] != 'E'.code.toByte() ||
            header[2] != 'L'.code.toByte() || header[3] != 'F'.code.toByte()
        ) {
            return BinaryCheck.BadElf("not an ELF file")
        }
        // 64-bit little-endian: EI_CLASS=2, EI_DATA=1.
        if (header[4] != 2.toByte() || header[5] != 1.toByte()) {
            return BinaryCheck.BadElf("not ELF64 LE")
        }
        val machine = (header[18].toInt() and 0xFF) or ((header[19].toInt() and 0xFF) shl 8)
        if (machine != 0xB7) {
            return BinaryCheck.BadElf("not aarch64 (e_machine=0x${machine.toString(16)})")
        }
        return BinaryCheck.Ok
    }

    fun isAlive(): Boolean = running.get() && process?.isAlive == true

    @Synchronized
    fun start(): Boolean {
        if (isAlive()) return true
        stop()
        when (val check = binaryCheck()) {
            BinaryCheck.Absent -> {
                log("Нет libstockfish.so в $nativeLibraryDir — движок не запускается (инвариант 1)")
                return false
            }
            is BinaryCheck.BadElf -> {
                log("Бинарник не официальный aarch64: ${check.reason} — движок не запускается (инвариант 2)")
                return false
            }
            BinaryCheck.Ok -> Unit
        }
        return try {
            val bin = File(nativeLibraryDir, BINARY_NAME)
            val pb = ProcessBuilder(bin.absolutePath)
                .directory(File(nativeLibraryDir))
                .redirectErrorStream(false)
            val p = pb.start()
            process = p
            writer = BufferedWriter(OutputStreamWriter(p.outputStream))
            outputQueue.clear()
            running.set(true)
            startReader(p)
            sendRaw("uci")
            if (!awaitLine({ UciParser.isUciOk(it) }, readyTimeoutMs)) {
                log("Нет uciok за ${readyTimeoutMs}мс — рестарт")
                stop()
                return false
            }
            configure(DEFAULT_THREADS, DEFAULT_HASH_MB, MOVE_OVERHEAD_MS)
            sendRaw("isready")
            if (!awaitLine({ UciParser.isReadyOk(it) }, readyTimeoutMs)) {
                log("Нет readyok за ${readyTimeoutMs}мс — рестарт")
                stop()
                return false
            }
            true
        } catch (e: Exception) {
            // Инвариант 2: точная причина отказа exec в логе.
            log("Не удалось запустить libstockfish.so: ${e.javaClass.simpleName}: ${e.message}")
            stop()
            false
        }
    }

    private fun startReader(p: Process) {
        readerThread = Thread {
            try {
                val br = BufferedReader(InputStreamReader(p.inputStream))
                while (running.get()) {
                    val line = br.readLine() ?: break
                    outputQueue.put(line)
                    log("SF_OUT: $line")
                }
            } catch (e: Exception) {
                if (running.get()) {
                    log("Читающий поток упал: ${e.javaClass.simpleName}: ${e.message}")
                }
            } finally {
                running.set(false)
            }
        }.apply { isDaemon = true; name = "sf-reader"; start() }

        stderrThread = Thread {
            try {
                val br = BufferedReader(InputStreamReader(p.errorStream))
                while (running.get()) {
                    val line = br.readLine() ?: break
                    log("SF_ERR: $line")
                }
            } catch (e: Exception) {
                // stderr-поток завершится вместе с процессом; не критично.
            }
        }.apply { isDaemon = true; name = "sf-stderr"; start() }
    }

    private fun sendRaw(cmd: String) {
        try {
            writer?.let { w ->
                w.write(cmd)
                w.newLine()
                w.flush()
                log("SF_IN: $cmd")
            }
        } catch (e: Exception) {
            log("Ошибка записи в stdin: ${e.message}")
        }
    }

    private fun awaitLine(predicate: (String) -> Boolean, timeoutMs: Long): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            val line = outputQueue.poll(50, TimeUnit.MILLISECONDS) ?: continue
            if (predicate(line)) return true
        }
        return false
    }

    private fun configure(threads: Int, hashMb: Int, moveOverheadMs: Int) {
        sendRaw("setoption name Threads value $threads")
        sendRaw("setoption name Hash value $hashMb")
        sendRaw("setoption name Move Overhead value $moveOverheadMs")
    }

    /**
     * Анализ позиции: MultiPV 1..3, movetime 300..6000.
     * Возвращает bestmove или последний PV (инвариант 7).
     */
    fun analyze(fen: String, elo: Int, isUltra: Boolean, multiPv: Int, movetimeMs: Long): UciParser.Result {
        val infoLines = mutableListOf<UciParser.PvLine>()
        if (!isAlive() && !start()) {
            // Инвариант 6: смерть процесса — автоперезапуск с задержкой.
            Thread.sleep(restartDelayMs)
            if (!start()) throw EngineError.Dead("restart failed")
        }
        synchronized(lock) {
            sendRaw("stop")
            outputQueue.clear()
            sendRaw("setoption name MultiPV value ${multiPv.coerceIn(1, 3)}")
            if (isUltra) {
                sendRaw("setoption name UCI_LimitStrength value false")
                sendRaw("setoption name Skill Level value 20")
            } else {
                sendRaw("setoption name UCI_LimitStrength value true")
                sendRaw("setoption name UCI_Elo value ${elo.coerceIn(1320, 3190)}")
            }
            sendRaw("isready")
            if (!awaitLine({ UciParser.isReadyOk(it) }, readyTimeoutMs)) {
                throw EngineError.Dead("no readyok before search")
            }
            sendRaw("position fen $fen")
            sendRaw("go movetime $movetimeMs")

            val deadline = System.currentTimeMillis() + movetimeMs + pollGraceMs +
                (if (firstAnalysis) firstAnalysisGraceMs else 0)
            firstAnalysis = false
            var bestmove: Pair<String, String?>? = null
            loop@ while (System.currentTimeMillis() < deadline) {
                val line = outputQueue.poll(50, TimeUnit.MILLISECONDS) ?: continue@loop
                val bm = UciParser.parseBestMove(line)
                if (bm != null) {
                    bestmove = bm
                    break@loop
                }
                UciParser.parseInfoLine(line)?.let { infoLines.add(it) }
            }
            val merged = UciParser.mergeByMultiPv(infoLines)
            val bm = bestmove
            if (bm == null) {
                if (merged.isEmpty() && !isAlive()) throw EngineError.Dead("process died mid-search")
                if (merged.isEmpty()) throw EngineError.Timeout()
                // bestmove не пришёл, но PV есть — используем последний PV (инвариант 7).
                return UciParser.Result.NoBestMove(UciParser.Result.Reason.NONE, merged)
            }
            return UciParser.Result.BestMove(bm.first, bm.second, merged)
        }
    }

    @Synchronized
    fun stop() {
        running.set(false)
        try {
            sendRaw("quit")
        } catch (_: Exception) {
            // процесс может быть уже мёртв — это нормально
        }
        process?.destroy()
        try {
            process?.waitFor(500, TimeUnit.MILLISECONDS)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        }
        process?.destroyForcibly()
        process = null
        writer = null
        outputQueue.clear()
        readerThread = null
        stderrThread = null
    }
}
