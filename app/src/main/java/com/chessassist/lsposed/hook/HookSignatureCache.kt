package com.chessassist.lsposed.hook

import de.robv.android.xposed.XposedBridge
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Кэш сигнатур хуков (инвариант 10). Каталог передаётся явно — в рантайме это
 * filesDir хоста, в тестах — временный каталог. Ключ инвалидации — versionName
 * хоста: обновился Chess.com → пересканировать.
 * JSON: {"hostVersion":"...","producers":["Class#method",...],"consumers":[...]}
 */
class HookSignatureCache(private val baseDir: File) {

    companion object {
        private const val CACHE_FILE = "cvp_hook_signatures.json"
        const val MAX_PRODUCERS = 25
        const val MAX_CONSUMERS = 25

        /** Инъекция логгера: в рантайме XposedBridge.log, в JVM-тестах — тихо. */
        var logFn: (String) -> Unit = { msg -> XposedBridge.log(msg) }

        data class Signatures(
            val hostVersion: String,
            val producers: List<String>,
            val consumers: List<String>,
        )
    }

    private fun log(msg: String) = logFn(msg)

    private val file: File get() = File(baseDir, CACHE_FILE)

    fun load(hostVersion: String): Signatures? {
        return try {
            if (!file.exists()) return null
            val obj = JSONObject(file.readText())
            if (obj.optString("hostVersion") != hostVersion) return null
            val producers = obj.getJSONArray("producers").toStringList()
            val consumers = obj.getJSONArray("consumers").toStringList()
            // Инвариант 10: не больше ~25 продюсеров + 25 консьюмеров.
            if (producers.size > MAX_PRODUCERS || consumers.size > MAX_CONSUMERS) return null
            if (producers.isEmpty() && consumers.isEmpty()) return null
            Signatures(hostVersion, producers, consumers)
        } catch (e: Exception) {
            log("[ChessAssist] Кэш сигнатур повреждён, пересканирую: ${e.message}")
            null
        }
    }

    fun save(hostVersion: String, producers: List<String>, consumers: List<String>) {
        try {
            val obj = JSONObject()
                .put("hostVersion", hostVersion)
                .put("producers", JSONArray(producers.take(MAX_PRODUCERS)))
                .put("consumers", JSONArray(consumers.take(MAX_CONSUMERS)))
            val tmp = File(baseDir, "$CACHE_FILE.tmp")
            tmp.writeText(obj.toString())
            if (!tmp.renameTo(file)) {
                file.writeText(obj.toString())
                tmp.delete()
            }
        } catch (e: Exception) {
            log("[ChessAssist] Не удалось сохранить кэш сигнатур: ${e.message}")
        }
    }

    fun clear() {
        try {
            file.delete()
        } catch (e: Exception) {
            log("[ChessAssist] Не удалось удалить кэш: ${e.message}")
        }
    }

    private fun JSONArray.toStringList(): List<String> {
        val out = mutableListOf<String>()
        for (i in 0 until length()) out.add(getString(i))
        return out
    }
}
