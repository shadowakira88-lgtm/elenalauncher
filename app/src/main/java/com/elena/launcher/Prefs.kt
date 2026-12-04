package com.elena.launcher

import android.content.Context
import android.content.SharedPreferences

class Prefs private constructor(ctx: Context) {
    val sp: SharedPreferences =
        ctx.applicationContext.getSharedPreferences("elena", Context.MODE_PRIVATE)

    var vrOn: Boolean
        get() = sp.getBoolean("vrOn", false)
        set(v) { sp.edit().putBoolean("vrOn", v).apply() }

    /** Saiz kandungan dalam setiap mata, peratus. */
    var vrScale: Int
        get() = sp.getInt("vrScale", 90)
        set(v) { sp.edit().putInt("vrScale", v).apply() }

    /** Jarak mata (IPD): positif = kedua-dua paparan rapat ke tengah. */
    var vrIpd: Int
        get() = sp.getInt("vrIpd", 0)
        set(v) { sp.edit().putInt("vrIpd", v).apply() }

    /** Anjakan menegak, piksel. */
    var vrY: Int
        get() = sp.getInt("vrY", 0)
        set(v) { sp.edit().putInt("vrY", v).apply() }

    var vrAspect: Int
        get() = sp.getInt("vrAspect", 0)
        set(v) { sp.edit().putInt("vrAspect", v).apply() }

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

    companion object {
        @Volatile
        private var inst: Prefs? = null

        fun get(c: Context): Prefs =
            inst ?: synchronized(this) { inst ?: Prefs(c).also { inst = it } }
    }
}
