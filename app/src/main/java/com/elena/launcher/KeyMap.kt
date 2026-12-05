package com.elena.launcher

import android.view.KeyEvent

/** Tindakan launcher yang boleh dipetakan ke butang keypad / gamepad. */
object KeyMap {
    /** Kod maya untuk arah HAT / joystick (keypad yang hantar D-pad sebagai paksi, bukan butang). */
    const val AX_UP = -1
    const val AX_DOWN = -2
    const val AX_LEFT = -3
    const val AX_RIGHT = -4

    val ACTIONS = arrayOf(
        "up", "down", "left", "right", "select",
        "back", "home", "settings", "vr", "menu", "wifi", "pgup", "pgdn", "top"
    )

    /** Tindakan navigasi (D-pad). Boleh dipetakan ke mana-mana butang selain butang sistem. */
    val NAV = setOf("up", "down", "left", "right", "select")

    /** Kod D-pad sebenar yang dihantar bagi setiap tindakan navigasi. */
    val NAV_CODE = mapOf(
        "up" to KeyEvent.KEYCODE_DPAD_UP,
        "down" to KeyEvent.KEYCODE_DPAD_DOWN,
        "left" to KeyEvent.KEYCODE_DPAD_LEFT,
        "right" to KeyEvent.KEYCODE_DPAD_RIGHT,
        "select" to KeyEvent.KEYCODE_DPAD_CENTER
    )

    val TITLES = mapOf(
        "up" to "D-pad up",
        "down" to "D-pad down",
        "left" to "D-pad left",
        "right" to "D-pad right",
        "select" to "OK / select",
        "back" to "Back",
        "home" to "Home (hold 5 s to exit launcher)",
        "settings" to "Open settings",
        "vr" to "Toggle VR mode",
        "menu" to "App menu (on focused app)",
        "wifi" to "Toggle Wi-Fi",
        "pgup" to "Scroll page up",
        "pgdn" to "Scroll page down",
        "top" to "Jump to top"
    )

    val DEFAULTS = mapOf(
        "up" to 0,
        "down" to 0,
        "left" to 0,
        "right" to 0,
        "select" to 0,
        "back" to KeyEvent.KEYCODE_BUTTON_B,
        "home" to KeyEvent.KEYCODE_BUTTON_MODE,
        "settings" to KeyEvent.KEYCODE_BUTTON_START,
        "vr" to KeyEvent.KEYCODE_BUTTON_SELECT,
        "menu" to KeyEvent.KEYCODE_BUTTON_Y,
        "wifi" to KeyEvent.KEYCODE_BUTTON_X,
        "pgup" to KeyEvent.KEYCODE_BUTTON_L1,
        "pgdn" to KeyEvent.KEYCODE_BUTTON_R1,
        "top" to 0
    )

    private val SYSTEM = setOf(
        KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_HOME,
        KeyEvent.KEYCODE_POWER, KeyEvent.KEYCODE_APP_SWITCH
    )

    private val NATIVE_NAV = setOf(
        KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN,
        KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT,
        KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER,
        KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_BUTTON_A
    )

    /**
     * Butang sistem tidak boleh dipetakan. Butang navigasi asli (D-pad, A, Enter) hanya boleh
     * ditetapkan semula melalui tindakan D-pad / OK, supaya pengguna tidak terkunci.
     */
    fun reserved(code: Int, action: String): Boolean =
        code in SYSTEM || (action !in NAV && (code in NATIVE_NAV || code < 0))

    fun actionFor(prefs: Prefs, code: Int): String? {
        if (code == 0) return null
        for (a in ACTIONS) {
            if (prefs.keyFor(a) == code) return a
        }
        return null
    }

    fun keyName(code: Int): String = when (code) {
        0 -> "Not set"
        AX_UP -> "HAT / stick UP"
        AX_DOWN -> "HAT / stick DOWN"
        AX_LEFT -> "HAT / stick LEFT"
        AX_RIGHT -> "HAT / stick RIGHT"
        else -> KeyEvent.keyCodeToString(code).removePrefix("KEYCODE_")
    }
}
