package com.chessassist.lsposed.hook

import android.content.Context
import android.content.pm.ApplicationInfo
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage
import org.luckypray.dexkit.DexKitBridge
import org.luckypray.dexkit.query.FindMethod
import org.luckypray.dexkit.query.matchers.MethodMatcher

/**
 * DexKit-поиск продюсеров/консьюмеров FEN (spec D2, инвариант 10).
 * Скан выполняется ОДИН раз в фоновом потоке; результат кэшируется
 * в filesDir хоста с ключом versionName.
 *
 * Сигнатура хранится как "Lcom/chess/...;#method" (methodSign) —
 * XposedHelpers понимает такой формат напрямую.
 */
object FenHookFinder {

    data class FoundSignatures(
        val producers: List<String>,  // methodSign — ()String, after-hook
        val consumers: List<String>,  // methodSign — (String), before-hook
    )

    fun hostVersion(appInfo: ApplicationInfo, hostContext: Context): String = try {
        hostContext.packageManager.getPackageInfo(hostContext.packageName, 0)?.versionName ?: "unknown"
    } catch (e: Exception) {
        XposedBridge.log("[ChessAssist] Не удалось прочитать versionName хоста: ${e.message}")
        "unknown"
    }

    /** Кэш или скан: при совпадении версии хоста скан пропускается (инвариант 10). */
    fun loadCacheOrScan(
        lpparam: XC_LoadPackage.LoadPackageParam,
        hostContext: Context,
        cache: HookSignatureCache,
        hostVersion: String,
    ): FoundSignatures {
        cache.load(hostVersion)?.let { cached ->
            XposedBridge.log("[ChessAssist] Сигнатуры хуков из кэша: ${cached.producers.size} продюсеров, ${cached.consumers.size} консьюмеров")
            return FoundSignatures(cached.producers, cached.consumers)
        }
        val found = scan(lpparam)
        if (found.producers.isEmpty() && found.consumers.isEmpty()) {
            XposedBridge.log("[ChessAssist] Хуки не найдены — обновился Chess.com?")
        }
        cache.save(hostVersion, found.producers, found.consumers)
        return found
    }

    /** DexKit-скан: строки `rnbqkbnr`, продюсеры ()String, консьюмеры (String). */
    fun scan(lpparam: XC_LoadPackage.LoadPackageParam): FoundSignatures {
        val producers = mutableListOf<String>()
        val consumers = mutableListOf<String>()
        try {
            System.loadLibrary("dexkit")
            DexKitBridge.create(lpparam.appInfo.sourceDir)?.use { bridge ->
                // Продюсеры: методы без аргументов, возвращающие String.
                val producerList = bridge.findMethod(
                    FindMethod().matcher(
                        MethodMatcher()
                            .usingStrings("rnbqkbnr")
                            .returnType("java.lang.String")
                            .paramCount(0),
                    ),
                )
                for (m in producerList) {
                    val decl = m.className // MethodData.getClassName()
                    if (decl.startsWith("com.chess") && producers.size < HookSignatureCache.MAX_PRODUCERS) {
                        producers.add(m.methodSign)
                    }
                }

                // Консьюмеры: методы с единственным параметром String.
                val consumerList = bridge.findMethod(
                    FindMethod().matcher(
                        MethodMatcher()
                            .usingStrings("rnbqkbnr")
                            .paramTypes("java.lang.String"),
                    ),
                )
                for (m in consumerList) {
                    val decl = m.className
                    if (decl.startsWith("com.chess") && consumers.size < HookSignatureCache.MAX_CONSUMERS) {
                        consumers.add(m.methodSign)
                    }
                }
            } ?: XposedBridge.log("[ChessAssist] DexKitBridge.create вернул null — не удалось открыть apk хоста")
        } catch (e: Throwable) {
            // Инвариант 10: скан не роняет хост.
            XposedBridge.log("[ChessAssist] Ошибка DexKit-скана: ${e.javaClass.name}: ${e.message}")
        }
        XposedBridge.log("[ChessAssist] DexKit: найдено ${producers.size} продюсеров, ${consumers.size} консьюмеров")
        return FoundSignatures(producers, consumers)
    }

    /**
     * Навесить хуки по готовым сигнатурам. Каждый — в try/catch (инвариант 10).
     * onFen — колбэк с провалидированным/нормализованным FEN.
     */
    fun hookSignatures(
        classLoader: ClassLoader,
        signatures: FoundSignatures,
        onFen: (String) -> Unit,
    ): Int {
        var hooked = 0
        for (sig in signatures.producers) {
            try {
                val (cls, method) = parse(sig) ?: continue
                XposedHelpers.findAndHookMethod(cls, classLoader, method, object : XC_MethodHook() {
                    // after-hook: результат валидируем (ровно 7 слэшей) и нормализуем.
                    override fun afterHookedMethod(param: MethodHookParam) {
                        try {
                            val result = param.result as? String ?: return
                            val normalized = com.chessassist.lsposed.core.FenValidator.validateOrSwap(result) ?: return
                            onFen(normalized.first)
                        } catch (e: Throwable) {
                            XposedBridge.log("[ChessAssist] Ошибка producer-хука $sig: ${e.message}")
                        }
                    }
                })
                hooked++
            } catch (e: Throwable) {
                XposedBridge.log("[ChessAssist] Хук producer $sig не навесился: ${e.message}")
            }
        }
        for (sig in signatures.consumers) {
            try {
                val (cls, method) = parse(sig) ?: continue
                XposedHelpers.findAndHookMethod(cls, classLoader, method, String::class.java, object : XC_MethodHook() {
                    // before-hook: аргумент валидируем так же.
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        try {
                            val arg = param.args.getOrNull(0) as? String ?: return
                            val normalized = com.chessassist.lsposed.core.FenValidator.validateOrSwap(arg) ?: return
                            onFen(normalized.first)
                        } catch (e: Throwable) {
                            XposedBridge.log("[ChessAssist] Ошибка consumer-хука $sig: ${e.message}")
                        }
                    }
                })
                hooked++
            } catch (e: Throwable) {
                XposedBridge.log("[ChessAssist] Хук consumer $sig не навесился: ${e.message}")
            }
        }
        return hooked
    }

    /** "Lcom/chess/Foo;#bar" → "com.chess.Foo" to "bar"; также принимает "com.chess.Foo#bar". */
    fun parse(sig: String): Pair<String, String>? {
        val idx = sig.lastIndexOf('#')
        if (idx <= 0 || idx == sig.length - 1) return null
        val clsRaw = sig.substring(0, idx)
        val method = sig.substring(idx + 1)
        // methodSign: "Lcom/chess/Foo;#bar" → "com.chess.Foo"
        val cls = clsRaw
            .removePrefix("L")
            .removeSuffix(";")
            .replace('/', '.')
        return cls to method
    }
}
