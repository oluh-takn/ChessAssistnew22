package com.chessassist.lsposed.hook

import android.app.Activity
import android.app.AndroidAppHelper
import android.content.Context
import com.chessassist.lsposed.overlay.OverlaySession
import com.chessassist.lsposed.prefs.PrefsStore
import com.chessassist.lsposed.util.Slog
import de.robv.android.xposed.IXposedHookLoadPackage
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage

/**
 * Точка входа модуля (spec D2). Фильтр packageName == "com.chess";
 * lifecycle-хуки Activity; DexKit-скан один раз в фоне (инвариант 10).
 */
class MainHook : IXposedHookLoadPackage {

    companion object {
        private const val HOST_PACKAGE = "com.chess"
        private const val MODULE_PACKAGE = "com.chessassist.lsposed"

        /**
         * Единственный экземпляр: LSPosed создаёт класс через Class.newInstance()
         * (требует public no-arg конструктора), остальной код ходит через синглтон.
         */
        val instance = MainHook()

        /** Кнопка «Пересканировать хуки» (spec D6). */
        fun requestRescan() = instance.requestRescan()
    }

    @Volatile
    private var signatures: FenHookFinder.FoundSignatures? = null

    @Volatile
    private var hooksAttached: Boolean = false

    @Volatile
    private var lastLpparam: XC_LoadPackage.LoadPackageParam? = null

    @Volatile
    private var cacheRef: HookSignatureCache? = null

    @Volatile
    private var hostContextRef: Context? = null

    @Volatile
    private var moduleNativeLibDir: String? = null

    @Volatile
    private var prefs: PrefsStore? = null

    private var currentSession: OverlaySession? = null

    /** Кнопка «Пересканировать хуки» — см. companion object MainHook.requestRescan(). */
    fun requestRescan() {
        val lpparam = lastLpparam ?: return
        val cache = cacheRef ?: return
        val hostContext = hostContextRef ?: return
        Thread {
            try {
                cache.clear()
                hooksAttached = false
                val version = FenHookFinder.hostVersion(lpparam.appInfo, hostContext)
                signatures = FenHookFinder.loadCacheOrScan(lpparam, hostContext, cache, version)
                attachHooks()
            } catch (e: Throwable) {
                Slog.e("пересканирование", e)
            }
        }.apply { name = "cvp-rescan"; isDaemon = true }.start()
    }

    override fun handleLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam) {
        // LSPosed создаёт собственный экземпляр через Class.newInstance() —
        // перенаправляем в синглтон, чтобы всё состояние жило в одном месте.
        if (this !== instance) {
            instance.handleLoadPackage(lpparam)
            return
        }
        // Работаем только в процессе хоста Chess.com.
        if (lpparam.packageName != HOST_PACKAGE) return
        try {
            lastLpparam = lpparam
            hookActivityLifecycle(lpparam)

            // DexKit-скан ОДИН раз в фоновом потоке (инвариант 10). Application
            // может быть ещё не создан — тогда инициализация откладывается до onResume.
            Thread {
                try {
                    val app = AndroidAppHelper.currentApplication()
                    if (app != null) {
                        initHostScope(lpparam, app)
                    } else {
                        Slog.i("Application ещё не создан — инициализация отложена до onResume")
                    }
                } catch (e: Throwable) {
                    Slog.e("фоновый DexKit-скан", e)
                }
            }.apply { name = "cvp-dexkit"; isDaemon = true }.start()
        } catch (e: Throwable) {
            // Ни одна ошибка инициализации не роняет хост (инвариант 10).
            Slog.e("handleLoadPackage", e)
        }
    }

    /**
     * Единая инициализация: контекст хоста, prefs, кэш, скан, хуки.
     * Вызывается из фонового потока после handleLoadPackage и из onResume,
     * если Application тогда ещё не был создан.
     */
    private fun initHostScope(lpparam: XC_LoadPackage.LoadPackageParam, hostContext: Context) {
        synchronized(this) {
            if (hostContextRef != null) return
            hostContextRef = hostContext
            prefs = prefs ?: PrefsStore.create(hostContext)
            val cache = HookSignatureCache(hostContext.filesDir)
            cacheRef = cache
            val version = FenHookFinder.hostVersion(lpparam.appInfo, hostContext)
            signatures = FenHookFinder.loadCacheOrScan(lpparam, hostContext, cache, version)
            attachHooks()
        }
    }

    private fun attachHooks() {
        if (hooksAttached) return
        val sig = signatures ?: return
        val lpparam = lastLpparam ?: return
        try {
            val hooked = FenHookFinder.hookSignatures(lpparam.classLoader, sig) { fen ->
                val session = currentSession
                if (session != null) {
                    session.detectOrientation(fen)
                    session.onFen(fen)
                }
            }
            hooksAttached = hooked > 0
            Slog.i("Навешено хуков: $hooked")
            if (!hooksAttached) {
                Slog.i("Хуки не найдены — обновился Chess.com?")
            }
        } catch (e: Throwable) {
            Slog.e("навешивание хуков", e)
        }
    }

    private fun hookActivityLifecycle(lpparam: XC_LoadPackage.LoadPackageParam) {
        try {
            XposedHelpers.findAndHookMethod(
                "android.app.Activity",
                lpparam.classLoader,
                "onResume",
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        try {
                            val activity = param.thisObject as? Activity ?: return
                            onActivityResumed(activity)
                        } catch (e: Throwable) {
                            Slog.e("onResume-хук", e)
                        }
                    }
                },
            )
            XposedHelpers.findAndHookMethod(
                "android.app.Activity",
                lpparam.classLoader,
                "onDestroy",
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        try {
                            val activity = param.thisObject as? Activity ?: return
                            onActivityDestroyed(activity)
                        } catch (e: Throwable) {
                            Slog.e("onDestroy-хук", e)
                        }
                    }
                },
            )
        } catch (e: Throwable) {
            Slog.e("lifecycle-хуки", e)
        }
    }

    private fun onActivityResumed(activity: Activity) {
        try {
            // Фильтр по имени класса — только активности Chess.com (spec 7.2).
            if (!activity.javaClass.name.startsWith("com.chess")) return
            if (currentSession != null) return

            // Отложенная инициализация, если Application не был готов при handleLoadPackage.
            val lpparam = lastLpparam
            if (hostContextRef == null && lpparam != null) {
                initHostScope(lpparam, activity.applicationContext)
            }

            // Инвариант 3: собственный контекст модуля — через createPackageContext
            // активности; nativeLibraryDir модуля — единственное место бинарника.
            if (moduleNativeLibDir == null) {
                val moduleContext = activity.createPackageContext(
                    MODULE_PACKAGE,
                    Context.CONTEXT_IGNORE_SECURITY,
                )
                moduleNativeLibDir = moduleContext.applicationInfo.nativeLibraryDir
                Slog.i("nativeLibraryDir модуля: $moduleNativeLibDir")
            }

            val libDir = moduleNativeLibDir ?: return
            val hostCtx = hostContextRef ?: activity.applicationContext
            val store = prefs ?: PrefsStore.create(hostCtx).also { prefs = it }
            if (currentSession == null) {
                currentSession = OverlaySession(activity, store, libDir, hostCtx)
                Slog.i("OverlaySession создана для ${activity.javaClass.name}")
            }
            attachHooks()
        } catch (e: Throwable) {
            Slog.e("onActivityResumed", e)
        }
    }

    private fun onActivityDestroyed(activity: Activity) {
        try {
            if (!activity.javaClass.name.startsWith("com.chess")) return
            currentSession?.teardown()
            currentSession = null
        } catch (e: Throwable) {
            Slog.e("onActivityDestroyed", e)
        }
    }
}
