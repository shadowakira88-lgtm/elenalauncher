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

    // ---- VR calibration shared with the other Elena apps ----
    // vrScale = UI size, vrIpd = eye distance, vrX = horizontal shift, vrY = vertical shift (older keys kept)

    /** System zoom (both eyes), percent. */
    var vrSys: Int
        get() = sp.getInt("vrSys", 100)
        set(v) { sp.edit().putInt("vrSys", v).apply() }

    /** View resize: size of the frame of each eye, percent ("both" sides). */
    var vrBoxW: Int
        get() = sp.getInt("vrBoxW", 100)
        set(v) { sp.edit().putInt("vrBoxW", v).apply() }

    var vrBoxH: Int
        get() = sp.getInt("vrBoxH", 100)
        set(v) { sp.edit().putInt("vrBoxH", v).apply() }

    /** View resize from one side only: percent trimmed from that edge of the frame. */
    var vrCutL: Int
        get() = sp.getInt("vrCutL", 0)
        set(v) { sp.edit().putInt("vrCutL", v).apply() }

    var vrCutR: Int
        get() = sp.getInt("vrCutR", 0)
        set(v) { sp.edit().putInt("vrCutR", v).apply() }

    var vrCutT: Int
        get() = sp.getInt("vrCutT", 0)
        set(v) { sp.edit().putInt("vrCutT", v).apply() }

    var vrCutB: Int
        get() = sp.getInt("vrCutB", 0)
        set(v) { sp.edit().putInt("vrCutB", v).apply() }

    /** Per-eye calibration, pixels. */
    var vrLx: Int
        get() = sp.getInt("vrLx", 0)
        set(v) { sp.edit().putInt("vrLx", v).apply() }

    var vrLy: Int
        get() = sp.getInt("vrLy", 0)
        set(v) { sp.edit().putInt("vrLy", v).apply() }

    var vrRx: Int
        get() = sp.getInt("vrRx", 0)
        set(v) { sp.edit().putInt("vrRx", v).apply() }

    var vrRy: Int
        get() = sp.getInt("vrRy", 0)
        set(v) { sp.edit().putInt("vrRy", v).apply() }

    fun vrCfg(on: Boolean = vrOn, guide: Boolean = false) = VrCfg(
        on, vrIpd, vrY, vrX, vrScale, vrSys, vrBoxW, vrCutL, vrCutR, vrBoxH, vrCutT, vrCutB,
        vrLx, vrLy, vrRx, vrRy, vrRatio, guide
    )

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

    /** Reset calibration: every VR value except the ratio and the on/off switch. */
    fun resetVr() {
        sp.edit().remove("vrScale").remove("vrIpd").remove("vrY").remove("vrX")
            .remove("vrSys").remove("vrBoxW").remove("vrBoxH")
            .remove("vrCutL").remove("vrCutR").remove("vrCutT").remove("vrCutB")
            .remove("vrLx").remove("vrLy").remove("vrRx").remove("vrRy").apply()
    }

    companion object {
        @Volatile
        private var inst: Prefs? = null

        fun get(c: Context): Prefs =
            inst ?: synchronized(this) { inst ?: Prefs(c).also { inst = it } }
    }
}
