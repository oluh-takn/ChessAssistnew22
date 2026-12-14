package com.chessassist.lsposed.prefs

import android.content.SharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Маппинг PrefsStore на карте значений SharedPreferences — без Android-рендера
 * (spec D6 приёмка: ключи с префиксом cvp_, дефолты, округление Elo, Ultra).
 */
class PrefsStoreTest {

    /** Карта значений — общая для FakePrefs и его Editor. */
    private class FakePrefs(
        val store: MutableMap<String, Any?> = mutableMapOf(),
    ) : SharedPreferences {
        override fun getAll(): MutableMap<String, *> = store
        override fun getString(key: String?, defValue: String?): String? = store[key] as? String ?: defValue
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? =
            @Suppress("UNCHECKED_CAST") (store[key] as? MutableSet<String>) ?: defValues
        override fun getInt(key: String?, defValue: Int): Int = store[key] as? Int ?: defValue
        override fun getLong(key: String?, defValue: Long): Long = store[key] as? Long ?: defValue
        override fun getFloat(key: String?, defValue: Float): Float = store[key] as? Float ?: defValue
        override fun getBoolean(key: String?, defValue: Boolean): Boolean = store[key] as? Boolean ?: defValue
        override fun contains(key: String?): Boolean = store.containsKey(key)
        override fun edit(): SharedPreferences.Editor = FakeEditor(store)
        override fun registerOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) {}
        override fun unregisterOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) {}

        private class FakeEditor(private val store: MutableMap<String, Any?>) : SharedPreferences.Editor {
            override fun putString(key: String, value: String?): SharedPreferences.Editor = apply { store[key] = value }
            override fun putStringSet(key: String, values: MutableSet<String>?): SharedPreferences.Editor = apply { store[key] = values }
            override fun putInt(key: String, value: Int): SharedPreferences.Editor = apply { store[key] = value }
            override fun putLong(key: String, value: Long): SharedPreferences.Editor = apply { store[key] = value }
            override fun putFloat(key: String, value: Float): SharedPreferences.Editor = apply { store[key] = value }
            override fun putBoolean(key: String, value: Boolean): SharedPreferences.Editor = apply { store[key] = value }
            override fun remove(key: String): SharedPreferences.Editor = apply { store.remove(key) }
            override fun clear(): SharedPreferences.Editor = apply { store.clear() }
            override fun apply() {}
            override fun commit(): Boolean = true
        }
    }

    @Test
    fun `keys carry cvp_ prefix`() {
        assertTrue(PrefsStore.KEY_ENABLED.startsWith("cvp_"))
        assertTrue(PrefsStore.KEY_STYLE.startsWith("cvp_"))
        assertTrue(PrefsStore.KEY_COLOR.startsWith("cvp_"))
        assertTrue(PrefsStore.KEY_LINES.startsWith("cvp_"))
        assertTrue(PrefsStore.KEY_ELO.startsWith("cvp_"))
        assertTrue(PrefsStore.KEY_MOVETIME.startsWith("cvp_"))
        assertTrue(PrefsStore.KEY_EVAL_BAR.startsWith("cvp_"))
    }

    @Test
    fun `defaults are used when nothing stored`() {
        val store = PrefsStore(FakePrefs())
        assertTrue(store.enabled)
        assertTrue(store.showHints)
        assertEquals(PrefsStore.HintStyle.ARROW, store.style)
        assertEquals(PrefsStore.PaletteColor.BLUE, store.color)
        assertEquals(1, store.lines)
        assertEquals(PrefsStore.DEFAULT_ELO, store.elo)
        assertEquals(PrefsStore.DEFAULT_MOVETIME_MS, store.movetimeMs)
        assertTrue(store.evalBar)
    }

    @Test
    fun `elo is coerced into 1320 - 3190`() {
        val store = PrefsStore(FakePrefs())
        store.elo = 5000
        assertEquals(PrefsStore.MAX_ELO, store.elo)
        store.elo = 100
        assertEquals(PrefsStore.MIN_ELO, store.elo)
        store.elo = 2000
        assertEquals(2000, store.elo)
    }

    @Test
    fun `elo rounds to step of 10`() {
        val store = PrefsStore(FakePrefs())
        store.elo = 1985
        assertEquals(1980, store.elo)
    }

    @Test
    fun `ultra maps to limit strength false and skill 20`() {
        val store = PrefsStore(FakePrefs())
        store.elo = PrefsStore.MAX_ELO
        assertTrue(store.isUltra)
        assertFalse(store.limitStrength)
        assertEquals(20, store.skillLevel)
    }

    @Test
    fun `non ultra maps to limit strength true and no skill override`() {
        val store = PrefsStore(FakePrefs())
        store.elo = 1800
        assertFalse(store.isUltra)
        assertTrue(store.limitStrength)
        assertNull(store.skillLevel)
    }

    @Test
    fun `lines are coerced 1 - 3`() {
        val store = PrefsStore(FakePrefs())
        store.lines = 7
        assertEquals(3, store.lines)
        store.lines = 0
        assertEquals(1, store.lines)
        store.lines = 2
        assertEquals(2, store.lines)
    }

    @Test
    fun `movetime is coerced into 300 - 6000`() {
        val store = PrefsStore(FakePrefs())
        store.movetimeMs = 10000
        assertEquals(PrefsStore.MAX_MOVETIME_MS, store.movetimeMs)
        store.movetimeMs = 50
        assertEquals(PrefsStore.MIN_MOVETIME_MS, store.movetimeMs)
    }

    @Test
    fun `corrupted style string falls back to ARROW`() {
        val fake = FakePrefs()
        fake.store[PrefsStore.KEY_STYLE] = "NOT_A_STYLE"
        val store = PrefsStore(fake)
        assertEquals(PrefsStore.HintStyle.ARROW, store.style)
    }

    @Test
    fun `reset restores defaults`() {
        val store = PrefsStore(FakePrefs())
        store.elo = 1500
        store.lines = 3
        store.reset()
        assertEquals(PrefsStore.DEFAULT_ELO, store.elo)
        assertEquals(1, store.lines)
    }
}
