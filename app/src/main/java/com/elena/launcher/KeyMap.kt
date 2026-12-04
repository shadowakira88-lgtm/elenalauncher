package com.elena.launcher

import android.view.KeyEvent

/** Tindakan launcher yang boleh dipetakan ke butang keypad / gamepad. */
object KeyMap {
    val ACTIONS = arrayOf("back", "settings", "vr", "menu", "wifi", "pgup", "pgdn", "top")

    val TITLES = mapOf(
        "back" to "Back",
        "settings" to "Open settings",
        "vr" to "Toggle VR mode",
        "menu" to "App menu (on focused app)",
        "wifi" to "Toggle Wi-Fi",
        "pgup" to "Scroll page up",
        "pgdn" to "Scroll page down",
        "top" to "Jump to top"
    )

    val DEFAULTS = mapOf(
        "back" to KeyEvent.KEYCODE_BUTTON_B,
        "settings" to KeyEvent.KEYCODE_BUTTON_START,
        "vr" to KeyEvent.KEYCODE_BUTTON_SELECT,
        "menu" to KeyEvent.KEYCODE_BUTTON_Y,
        "wifi" to KeyEvent.KEYCODE_BUTTON_X,
        "pgup" to KeyEvent.KEYCODE_BUTTON_L1,
        "pgdn" to KeyEvent.KEYCODE_BUTTON_R1,
        "top" to 0
    )

    private val RESERVED = setOf(
        KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN,
        KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT,
        KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER,
        KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_BUTTON_A,
        KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_HOME,
        KeyEvent.KEYCODE_POWER, KeyEvent.KEYCODE_APP_SWITCH
    )

    /** Butang navigasi asas tidak boleh dipetakan semula supaya tidak terkunci. */
    fun reserved(code: Int): Boolean = code in RESERVED

    fun actionFor(prefs: Prefs, code: Int): String? {
        if (code == 0) return null
        for (a in ACTIONS) {
            if (prefs.keyFor(a) == code) return a
        }
        return null
    }

    fun keyName(code: Int): String =
        if (code == 0) "Not set" else KeyEvent.keyCodeToString(code).removePrefix("KEYCODE_")
}
