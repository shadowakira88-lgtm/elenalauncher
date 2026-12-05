package com.elena.launcher

import android.content.Context
import android.content.SharedPreferences

class Prefs private constructor(ctx: Context) {
    val sp: SharedPreferences =
        ctx.applicationContext.getSharedPreferences("elena", Context.MODE_PRIVATE)

    var vrOn: Boolean
        get() = sp.getBoolean("vrOn", false)
        set(v) { sp.edit().putBoolean("vrOn", v).apply() }

    /** Saiz (zoom) kandungan dalam setiap mata, peratus. */
    var vrScale: Int
        get() = sp.getInt("vrScale", 90)
        set(v) { sp.edit().putInt("vrScale", v).apply() }

    /** Jarak mata (IPD): positif = kedua-dua paparan rapat ke tengah. */
    var vrIpd: Int
        get() = sp.getInt("vrIpd", 0)
        set(v) { sp.edit().putInt("vrIpd", v).apply() }

    /** Anjakan mendatar (kedua-dua mata ke arah sama), piksel. */
    var vrX: Int
        get() = sp.getInt("vrX", 0)
        set(v) { sp.edit().putInt("vrX", v).apply() }

    /** Anjakan menegak, piksel. */
    var vrY: Int
        get() = sp.getInt("vrY", 0)
        set(v) { sp.edit().putInt("vrY", v).apply() }

    /** Indeks ratio (lihat VrMath.NAMES). Lalai: Portrait 3:4. */
    var vrRatio: Int
        get() = sp.getInt("vrRatio", 2)
        set(v) { sp.edit().putInt("vrRatio", v).apply() }

    /** Laras halus lebar / tinggi, peratus. */
    var vrW: Int
        get() = sp.getInt("vrW", 100)
        set(v) { sp.edit().putInt("vrW", v).apply() }

    var vrH: Int
        get() = sp.getInt("vrH", 100)
        set(v) { sp.edit().putInt("vrH", v).apply() }

    /** 0 = warna/gradien, 1 = gambar pilihan. */
    var wallMode: Int
        get() = sp.getInt("wallMode", 0)
        set(v) { sp.edit().putInt("wallMode", v).apply() }

    var wallPreset: Int
        get() = sp.getInt("wallPreset", 0)
        set(v) { sp.edit().putInt("wallPreset", v).apply() }

    var forceLandscape: Boolean
        get() = sp.getBoolean("forceLandscape", false)
        set(v) { sp.edit().putBoolean("forceLandscape", v).apply() }

    /** Senarai pakej apl kegemaran mengikut susunan. */
    var favs: List<String>
        get() = (sp.getString("favs", "") ?: "").split("|").filter { it.isNotEmpty() }
        set(v) { sp.edit().putString("favs", v.joinToString("|")).apply() }

    fun keyFor(action: String): Int = sp.getInt("key_$action", KeyMap.DEFAULTS[action] ?: 0)

    fun setKey(action: String, code: Int) {
        sp.edit().putInt("key_$action", code).apply()
    }

    fun resetKeys() {
        val e = sp.edit()
        for (a in KeyMap.ACTIONS) e.remove("key_$a")
        e.apply()
    }

    fun resetVr() {
        sp.edit().remove("vrScale").remove("vrIpd").remove("vrY").remove("vrX")
            .remove("vrRatio").remove("vrW").remove("vrH").apply()
    }

    companion object {
        @Volatile
        private var inst: Prefs? = null

        fun get(c: Context): Prefs =
            inst ?: synchronized(this) { inst ?: Prefs(c).also { inst = it } }
    }
}
