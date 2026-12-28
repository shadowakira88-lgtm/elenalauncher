package com.elena.launcher

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.MediaStore
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Surface
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextClock
import android.widget.TextView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.io.File

class MainActivity : Activity() {

    private class Screen(val build: () -> View, val onLeave: (() -> Unit)? = null)

    /** type: 0 = header (jam + pintasan), 1 = tajuk kategori, 2 = apl, 3 = nota. */
    private class Row(val type: Int, val title: String = "", val app: AppRepo.App? = null)

    private val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
    private val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
    private val REQ_WALL = 11
    private val REQ_PROJ = 12
    private val REQ_PERM = 13

    private lateinit var prefs: Prefs
    private lateinit var vrLayout: VrLayout
    private lateinit var wallpaperView: ImageView
    private lateinit var host: FrameLayout
    private lateinit var toastView: TextView

    private val ui = Handler(Looper.getMainLooper())
    private val stack = ArrayList<Screen>()
    private val valueUpdaters = ArrayList<() -> Unit>()
    private var previewVr = false
    private var captureAction: String? = null

    private var apps: List<AppRepo.App> = emptyList()
    private var homeAdapter: HomeAdapter? = null
    private var appsRv: RecyclerView? = null
    private var homeStatus: TextView? = null
    private var wifiChip: LinearLayout? = null
    private var vrChip: LinearLayout? = null
    private var updateChip: LinearLayout? = null
    private var updateInfo: Updater.Info? = null
    private var downloaded: File? = null
    private var downloadedTag = ""
    private var homeHeld = false
    private val hintRunnable = Runnable { say("Keep holding to exit Elena Launcher…") }
    private val exitRunnable = Runnable {
        homeHeld = true
        exitLauncher()
    }
    private var axisDir = 0
    private var axisBlock = false
    private val axisRepeat = object : Runnable {
        override fun run() {
            if (axisDir != 0 && !axisBlock) {
                onAxisDir(axisDir)
                ui.postDelayed(this, 130)
            }
        }
    }
    private var testLog: TextView? = null
    private val testLines = ArrayList<String>()

    private val homeView: View by lazy { buildHome() }
    private val homeScreen = Screen({ homeView })

    private val pkgReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) {
            reloadApps()
        }
    }

    private val wifiReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) {
            refreshStatus()
            refreshValues()
        }
    }

    // ───────────────────────────── lifecycle ─────────────────────────────

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs.get(this)
        Fonts.init(this)
        WindowCompat.setDecorFitsSystemWindows(window, false)

        val content = FrameLayout(this)
        wallpaperView = ImageView(this)
        wallpaperView.scaleType = ImageView.ScaleType.CENTER_CROP
        content.addView(wallpaperView, FrameLayout.LayoutParams(MATCH, MATCH))
        val scrim = View(this)
        scrim.setBackgroundColor(0x55000000)
        content.addView(scrim, FrameLayout.LayoutParams(MATCH, MATCH))
        host = FrameLayout(this)
        content.addView(host, FrameLayout.LayoutParams(MATCH, MATCH))

        toastView = makeLabel(this, "", 14f)
        toastView.setPadding(dp(16), dp(8), dp(16), dp(8))
        toastView.visibility = View.GONE
        val tbg = GradientDrawable()
        tbg.setColor(0xF2232325.toInt())
        tbg.cornerRadius = dp(18).toFloat()
        toastView.background = tbg
        val tlp = FrameLayout.LayoutParams(WRAP, WRAP, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
        tlp.bottomMargin = dp(16)
        content.addView(toastView, tlp)

        vrLayout = VrLayout(this)
        vrLayout.addView(content, ViewGroup.LayoutParams(MATCH, MATCH))
        setContentView(vrLayout)

        applyVr()
        applyWallpaper()
        stack.add(homeScreen)
        render()
        reloadApps()
        checkUpdateSilently()
    }

    override fun onStart() {
        super.onStart()
        val f = IntentFilter()
        f.addAction(Intent.ACTION_PACKAGE_ADDED)
        f.addAction(Intent.ACTION_PACKAGE_REMOVED)
        f.addAction(Intent.ACTION_PACKAGE_CHANGED)
        f.addDataScheme("package")
        registerReceiver(pkgReceiver, f)
        registerReceiver(wifiReceiver, IntentFilter(WifiManager.WIFI_STATE_CHANGED_ACTION))
    }

    override fun onStop() {
        super.onStop()
        try {
            unregisterReceiver(pkgReceiver)
            unregisterReceiver(wifiReceiver)
        } catch (e: Exception) {
        }
    }

    override fun onResume() {
        super.onResume()
        hideBars()
        refreshValues()
        refreshStatus()
        if (stack.size == 1 && currentFocus == null) focusHome()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideBars()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // Tekan butang Home: balik ke skrin utama.
        if (intent.hasCategory(Intent.CATEGORY_HOME)) goHomePage()
    }

    /** Pergi ke halaman utama Elena Launcher (tutup semua tetapan / skrin yang terbuka). */
    private fun goHomePage() {
        while (stack.size > 1) stack.removeAt(stack.size - 1).onLeave?.invoke()
        previewVr = false
        captureAction = null
        applyVr()
        render()
        ui.postDelayed({
            appsRv?.scrollToPosition(0)
            focusHome()
        }, 150)
    }

    /** Keluar ke launcher lain (tanpa menukar launcher lalai). */
    private fun exitLauncher() {
        val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val others = packageManager.queryIntentActivities(homeIntent, 0)
            .filter { it.activityInfo.packageName != packageName }
        if (others.isEmpty()) {
            say("No other launcher found")
            moveTaskToBack(true)
        } else if (others.size == 1) {
            openOtherHome(others[0])
        } else {
            push(exitPickerScreen(others))
        }
    }

    private fun openOtherHome(ri: ResolveInfo) {
        try {
            val i = Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_HOME)
                .setClassName(ri.activityInfo.packageName, ri.activityInfo.name)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(i)
            finishAndRemoveTask()
        } catch (e: Exception) {
            say("Could not open that launcher")
        }
    }

    private fun exitPickerScreen(list: List<ResolveInfo>): Screen = Screen({
        page("Exit to which launcher?") {
            val tip = lbl(
                "Elena Launcher stays the default, so pressing Home brings you back here. " +
                    "To remove it as default, use the last row.", 12f, T.sub
            )
            tip.setPadding(dp(4), 0, 0, dp(8))
            addView(tip)
            for (ri in list) {
                val r = rowBase()
                val ic = ImageView(this@MainActivity)
                ic.setImageDrawable(ri.loadIcon(packageManager))
                r.addView(ic, LinearLayout.LayoutParams(dp(32), dp(32)))
                val t = lbl(ri.loadLabel(packageManager).toString(), 15f)
                t.setPadding(dp(12), 0, 0, 0)
                r.addView(t, LinearLayout.LayoutParams(0, WRAP, 1f))
                r.setOnClickListener { openOtherHome(ri) }
                addView(r)
            }
            addView(row("Change default launcher in Android settings", { "" }) {
                try {
                    startActivity(Intent(Settings.ACTION_HOME_SETTINGS))
                } catch (e: Exception) {
                    say("Open Android Settings > Apps > Default apps > Home app")
                }
            })
        }
    })

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        pop()
    }

    private fun hideBars() {
        val c = WindowCompat.getInsetsController(window, window.decorView)
        c.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        c.hide(WindowInsetsCompat.Type.systemBars())
    }

    // ───────────────────────────── keypad / gamepad ─────────────────────────────

    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        if (testLog != null && e.keyCode != KeyEvent.KEYCODE_BACK) {
            logInput(
                "KEY " + (if (e.action == KeyEvent.ACTION_DOWN) "DOWN " else "UP   ") +
                    KeyEvent.keyCodeToString(e.keyCode).removePrefix("KEYCODE_") + " (" + e.keyCode + ")" +
                    "  src=0x" + Integer.toHexString(e.source) + "  dev=" + (e.device?.name ?: "?")
            )
            return true
        }
        val cap = captureAction
        if (cap != null) {
            if (e.keyCode == KeyEvent.KEYCODE_BACK) return super.dispatchKeyEvent(e)
            if (e.action == KeyEvent.ACTION_UP) handleCapture(cap, e.keyCode)
            return true
        }
        var act: String? = KeyMap.actionFor(prefs, e.keyCode)
        if (act == null && e.keyCode == KeyEvent.KEYCODE_MENU) act = "menu"
        if (act != null) {
            val navCode = KeyMap.NAV_CODE[act]
            if (navCode != null) {
                // Butang yang dipetakan sebagai D-pad / OK dihantar sebagai kekunci D-pad sebenar.
                if (act == "select") {
                    super.dispatchKeyEvent(KeyEvent(e.downTime, e.eventTime, e.action, navCode, e.repeatCount))
                } else if (e.action == KeyEvent.ACTION_DOWN) {
                    injectKey(navCode)
                }
                return true
            }
            if (act == "home") {
                // Tekan sekejap = halaman utama Elena; tahan 5 saat = keluar dari Elena Launcher.
                if (e.action == KeyEvent.ACTION_DOWN) {
                    if (e.repeatCount == 0) {
                        homeHeld = false
                        ui.removeCallbacks(hintRunnable)
                        ui.removeCallbacks(exitRunnable)
                        ui.postDelayed(hintRunnable, 1000)
                        ui.postDelayed(exitRunnable, 5000)
                    }
                } else if (e.action == KeyEvent.ACTION_UP) {
                    ui.removeCallbacks(hintRunnable)
                    ui.removeCallbacks(exitRunnable)
                    if (!homeHeld) goHomePage()
                    homeHeld = false
                }
                return true
            }
            val onDown = act == "pgup" || act == "pgdn"
            if (onDown && e.action == KeyEvent.ACTION_DOWN) {
                perform(act)
            } else if (!onDown && e.action == KeyEvent.ACTION_UP) {
                perform(act)
            }
            return true
        }
        return super.dispatchKeyEvent(e)
    }

    private fun handleCapture(action: String, code: Int) {
        if (KeyMap.reserved(code, action)) {
            say("That button cannot be used for this action. Press another one.")
            return
        }
        for (a in KeyMap.ACTIONS) {
            if (a != action && prefs.keyFor(a) == code) prefs.setKey(a, 0)
        }
        prefs.setKey(action, code)
        say((KeyMap.TITLES[action] ?: action) + ": " + KeyMap.keyName(code))
        pop()
    }

    private fun perform(act: String) {
        when (act) {
            "back" -> pop()
            "settings" -> if (stack.size == 1) push(settingsScreen())
            "vr" -> {
                prefs.vrOn = !prefs.vrOn
                applyVr()
                say("VR mode: " + (if (prefs.vrOn) "ON" else "OFF"))
            }
            "menu" -> {
                val app = currentFocus?.tag as? AppRepo.App
                if (app != null) push(appMenu(app))
            }
            "wifi" -> toggleWifi()
            "pgup" -> for (i in 1..5) injectKey(KeyEvent.KEYCODE_DPAD_UP)
            "pgdn" -> for (i in 1..5) injectKey(KeyEvent.KEYCODE_DPAD_DOWN)
            "top" -> scrollTop()
        }
    }

    /** Hantar kekunci terus ke sistem (tanpa melalui pemetaan) supaya tiada gelung. */
    private fun injectKey(code: Int) {
        val handled = super.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
        super.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
        // Kekunci tiruan tidak melalui ViewRootImpl, jadi gerakkan fokus sendiri.
        if (!handled) navigate(code)
    }

    private fun navigate(code: Int) {
        val dir = when (code) {
            KeyEvent.KEYCODE_DPAD_UP -> View.FOCUS_UP
            KeyEvent.KEYCODE_DPAD_DOWN -> View.FOCUS_DOWN
            KeyEvent.KEYCODE_DPAD_LEFT -> View.FOCUS_LEFT
            KeyEvent.KEYCODE_DPAD_RIGHT -> View.FOCUS_RIGHT
            else -> return
        }
        val f = currentFocus
        if (f == null) {
            if (stack.size == 1) focusHome() else host.getChildAt(0)?.requestFocus()
            return
        }
        val next = f.focusSearch(dir)
        if (next != null && next !== f) next.requestFocus(dir)
    }

    private fun logInput(line: String) {
        testLines.add(line)
        while (testLines.size > 9) testLines.removeAt(0)
        testLog?.text = testLines.joinToString("\n")
    }

    /** Arah HAT / joystick: tangkap untuk mapping, atau gerakkan fokus. */
    private fun onAxisDir(dir: Int) {
        val cap = captureAction
        if (cap != null) {
            axisBlock = true
            handleCapture(cap, dir)
            return
        }
        val act = KeyMap.actionFor(prefs, dir)
        val code: Int? = if (act != null) {
            KeyMap.NAV_CODE[act]
        } else {
            when (dir) {
                KeyMap.AX_UP -> KeyEvent.KEYCODE_DPAD_UP
                KeyMap.AX_DOWN -> KeyEvent.KEYCODE_DPAD_DOWN
                KeyMap.AX_LEFT -> KeyEvent.KEYCODE_DPAD_LEFT
                KeyMap.AX_RIGHT -> KeyEvent.KEYCODE_DPAD_RIGHT
                else -> null
            }
        }
        if (code != null) injectKey(code)
    }

    private fun scrollTop() {
        if (stack.size == 1) {
            appsRv?.scrollToPosition(0)
            ui.postDelayed({ focusHome() }, 120)
        } else {
            (host.getChildAt(0) as? ScrollView)?.scrollTo(0, 0)
            host.getChildAt(0)?.requestFocus()
        }
    }

    /** D-pad keypad yang dihantar sebagai paksi HAT, serta joystick kiri / kanan, digunakan sebagai D-pad. */
    override fun dispatchGenericMotionEvent(ev: MotionEvent): Boolean {
        if (ev.isFromSource(InputDevice.SOURCE_JOYSTICK) && ev.actionMasked == MotionEvent.ACTION_MOVE) {
            if (testLog != null) {
                logInput(
                    "MOTION src=0x" + Integer.toHexString(ev.source) + "  dev=" + (ev.device?.name ?: "?") +
                        "\n   hat=(" + "%.1f".format(ev.getAxisValue(MotionEvent.AXIS_HAT_X)) + "," +
                        "%.1f".format(ev.getAxisValue(MotionEvent.AXIS_HAT_Y)) + ")" +
                        "  L=(" + "%.1f".format(ev.getAxisValue(MotionEvent.AXIS_X)) + "," +
                        "%.1f".format(ev.getAxisValue(MotionEvent.AXIS_Y)) + ")" +
                        "  R=(" + "%.1f".format(ev.getAxisValue(MotionEvent.AXIS_Z)) + "," +
                        "%.1f".format(ev.getAxisValue(MotionEvent.AXIS_RZ)) + ")"
                )
                return true
            }
            val hx = ev.getAxisValue(MotionEvent.AXIS_HAT_X)
            val hy = ev.getAxisValue(MotionEvent.AXIS_HAT_Y)
            val lx = ev.getAxisValue(MotionEvent.AXIS_X)
            val ly = ev.getAxisValue(MotionEvent.AXIS_Y)
            val rx = ev.getAxisValue(MotionEvent.AXIS_Z)
            val ry = ev.getAxisValue(MotionEvent.AXIS_RZ)
            var x = 0f
            var y = 0f
            if (maxOf(Math.abs(hx), Math.abs(hy)) > 0.5f) {
                x = hx
                y = hy
            } else if (maxOf(Math.abs(lx), Math.abs(ly)) > 0.6f) {
                x = lx
                y = ly
            } else if (maxOf(Math.abs(rx), Math.abs(ry)) > 0.6f) {
                x = rx
                y = ry
            }
            val dir = if (x == 0f && y == 0f) {
                0
            } else if (Math.abs(x) >= Math.abs(y)) {
                if (x > 0f) KeyMap.AX_RIGHT else KeyMap.AX_LEFT
            } else {
                if (y > 0f) KeyMap.AX_DOWN else KeyMap.AX_UP
            }
            if (dir == 0) axisBlock = false
            if (dir != axisDir) {
                axisDir = dir
                ui.removeCallbacks(axisRepeat)
                if (dir != 0 && !axisBlock) {
                    onAxisDir(dir)
                    ui.postDelayed(axisRepeat, 380)
                }
            }
            return true
        }
        return super.dispatchGenericMotionEvent(ev)
    }

    // ───────────────────────────── navigation ─────────────────────────────

    private fun push(s: Screen) {
        stack.add(s)
        render()
    }

    private fun pop() {
        if (stack.size <= 1) return
        stack.removeAt(stack.size - 1).onLeave?.invoke()
        render()
    }

    private fun render() {
        valueUpdaters.clear()
        host.removeAllViews()
        val v = stack[stack.size - 1].build()
        (v.parent as? ViewGroup)?.removeView(v)
        if (v === homeView) rebuildRows()
        host.addView(v, FrameLayout.LayoutParams(MATCH, MATCH))
        v.post {
            if (v === homeView) focusHome() else v.requestFocus()
        }
    }

    private fun focusHome() {
        val rv = appsRv ?: return
        for (i in 0 until rv.childCount) {
            val c = rv.getChildAt(i)
            if (c.tag is AppRepo.App) {
                c.requestFocus()
                return
            }
        }
        rv.requestFocus()
    }

    private fun refreshValues() {
        for (u in valueUpdaters) u()
    }

    private fun say(msg: String) {
        toastView.text = msg
        toastView.visibility = View.VISIBLE
        ui.removeCallbacksAndMessages("toast")
        ui.postAtTime({ toastView.visibility = View.GONE }, "toast", SystemClock.uptimeMillis() + 2800)
    }

    private fun applyVr() {
        vrLayout.configure(prefs.vrCfg(prefs.vrOn || previewVr, previewVr))
        refreshStatus()
    }

    private fun setChipOn(c: LinearLayout?, on: Boolean) {
        val l = c?.getChildAt(1) as? TextView ?: return
        l.setCompoundDrawablesRelative(if (on) dotDrawable(this, 6, T.accent) else null, null, null, null)
        l.compoundDrawablePadding = dp(4)
        l.setTextColor(if (on) T.text else T.sub)
        (c.getChildAt(0) as? ImageView)?.setColorFilter(if (on) T.text else T.sub)
        c.background = focusBg(this, 12, quiet = !on, raised = on)
    }

    private fun refreshStatus() {
        val wifi = wifiOn()
        homeStatus?.text = "Wi-Fi " + (if (wifi) "on" else "off") + " · VR " + (if (prefs.vrOn) "on" else "off")
        setChipOn(wifiChip, wifi)
        setChipOn(vrChip, prefs.vrOn)
        setChipOn(updateChip, updateInfo != null)
    }

    // ───────────────────────────── home ─────────────────────────────

    private fun isFav(pkg: String): Boolean = prefs.favs.contains(pkg)

    private fun toggleFav(pkg: String) {
        val l = ArrayList(prefs.favs)
        if (l.contains(pkg)) l.remove(pkg) else l.add(pkg)
        prefs.favs = l
    }

    private fun rebuildRows() {
        val ad = homeAdapter ?: return
        val rows = ArrayList<Row>()
        rows.add(Row(0))
        rows.add(Row(1, "Favourites"))
        val favApps = prefs.favs.mapNotNull { p -> apps.firstOrNull { it.pkg == p } }
        if (favApps.isEmpty()) {
            rows.add(Row(3, "No favourites yet. Tap \"+ Add\" to choose your apps."))
        } else {
            for (a in favApps) rows.add(Row(2, "fav", a))
        }
        rows.add(Row(1, "All apps"))
        for (a in apps) rows.add(Row(2, "all", a))
        ad.rows = rows
        ad.notifyDataSetChanged()
    }

    private fun buildHome(): View {
        val rv = RecyclerView(this)
        val ad = HomeAdapter()
        homeAdapter = ad
        val lm = GridLayoutManager(this, 3)
        lm.spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
            override fun getSpanSize(position: Int): Int =
                if (position < ad.rows.size && ad.rows[position].type == 2) 1 else lm.spanCount
        }
        rv.layoutManager = lm
        rv.adapter = ad
        rv.clipToPadding = false
        rv.setPadding(dp(6), dp(4), dp(6), dp(8))
        rv.overScrollMode = View.OVER_SCROLL_NEVER
        rv.itemAnimator = null
        rv.addOnLayoutChangeListener { _, l, _, r, _, ol, _, or2, _ ->
            if (r - l != or2 - ol) {
                rv.post {
                    val w = rv.width - rv.paddingLeft - rv.paddingRight
                    val span = (w / dp(96)).coerceAtLeast(2)
                    if (lm.spanCount != span) lm.spanCount = span
                }
            }
        }
        appsRv = rv
        return rv
    }

    private fun chip(icon: Int, label: String, action: () -> Unit): LinearLayout {
        val c = LinearLayout(this)
        c.orientation = LinearLayout.VERTICAL
        c.gravity = Gravity.CENTER
        c.background = focusBg(this, 12, quiet = true)
        c.isFocusable = true
        c.isClickable = true
        val e = ImageView(this)
        e.setImageResource(icon)
        e.setColorFilter(T.sub)
        c.addView(e, LinearLayout.LayoutParams(dp(20), dp(20)))
        val l = makeLabel(this, label, 11f, T.sub)
        l.gravity = Gravity.CENTER
        l.maxLines = 1
        val llp = LinearLayout.LayoutParams(WRAP, WRAP)
        llp.topMargin = dp(4)
        c.addView(l, llp)
        val lp = LinearLayout.LayoutParams(0, dp(56), 1f)
        lp.setMargins(dp(2), 0, dp(2), 0)
        c.layoutParams = lp
        c.zoomOnFocus(1.03f)
        c.setOnClickListener {
            action()
            refreshStatus()
        }
        return c
    }

    private fun buildHeader(): View {
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(4), dp(4), dp(4), dp(8))

        val timeRow = LinearLayout(this)
        timeRow.orientation = LinearLayout.HORIZONTAL
        timeRow.gravity = Gravity.BOTTOM
        val clock = TextClock(this)
        clock.format12Hour = "HH:mm"
        clock.format24Hour = "HH:mm"
        clock.setTextColor(T.text)
        clock.setTextSize(TypedValue.COMPLEX_UNIT_SP, 44f)
        clock.typeface = Fonts.regular
        clock.includeFontPadding = false
        timeRow.addView(clock, LinearLayout.LayoutParams(0, WRAP, 1f))
        val side = LinearLayout(this)
        side.orientation = LinearLayout.VERTICAL
        side.gravity = Gravity.END
        val date = TextClock(this)
        date.format12Hour = "EEEE, d MMMM"
        date.format24Hour = "EEEE, d MMMM"
        date.setTextColor(T.sub)
        date.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        date.typeface = Fonts.regular
        date.gravity = Gravity.END
        val status = makeLabel(this, "", 12f, T.muted)
        status.typeface = Typeface.MONOSPACE
        status.gravity = Gravity.END
        homeStatus = status
        side.addView(date)
        side.addView(status)
        timeRow.addView(side, LinearLayout.LayoutParams(WRAP, WRAP))
        col.addView(timeRow, LinearLayout.LayoutParams(MATCH, WRAP))

        val chips = LinearLayout(this)
        chips.orientation = LinearLayout.HORIZONTAL
        chips.setPadding(dp(2), dp(4), dp(2), dp(4))
        val barBg = GradientDrawable()
        barBg.setColor(T.card)
        barBg.cornerRadius = dp(16).toFloat()
        barBg.setStroke(1, T.hair)
        chips.background = barBg
        val w = chip(R.drawable.ic_wifi, "Wi-Fi") { toggleWifi() }
        wifiChip = w
        chips.addView(w)
        val v = chip(R.drawable.ic_vr, "VR") {
            prefs.vrOn = !prefs.vrOn
            applyVr()
        }
        vrChip = v
        chips.addView(v)
        chips.addView(chip(R.drawable.ic_image, "Wallpaper") { push(wallpaperScreen()) })
        val u = chip(R.drawable.ic_download, "Update") { push(updateScreen()) }
        updateChip = u
        chips.addView(u)
        chips.addView(chip(R.drawable.ic_sliders, "Settings") { push(settingsScreen()) })
        val clp = LinearLayout.LayoutParams(MATCH, WRAP)
        clp.topMargin = dp(16)
        col.addView(chips, clp)
        refreshStatus()
        return col
    }

    private inner class HomeAdapter : RecyclerView.Adapter<HomeAdapter.VH>() {
        var rows: List<Row> = emptyList()

        inner class VH(val v: View, val t: TextView?, val btn: View?, val icon: ImageView?) :
            RecyclerView.ViewHolder(v)

        override fun getItemViewType(position: Int): Int = rows[position].type

        override fun getItemCount(): Int = rows.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            return when (viewType) {
                0 -> VH(buildHeader(), null, null, null)
                1 -> {
                    val row = LinearLayout(this@MainActivity)
                    row.orientation = LinearLayout.HORIZONTAL
                    row.gravity = Gravity.CENTER_VERTICAL
                    row.setPadding(dp(4), dp(24), dp(2), dp(8))
                    val title = makeLabel(this@MainActivity, "", 13f, T.sub, true)
                    row.addView(title, LinearLayout.LayoutParams(0, WRAP, 1f))
                    val add = makeButton(this@MainActivity, "Add", 13f) { push(favPickerScreen()) }
                    add.setPadding(dp(8), dp(4), dp(12), dp(4))
                    add.setCompoundDrawablesRelative(tintedIcon(this@MainActivity, R.drawable.ic_plus, 16, T.text), null, null, null)
                    add.compoundDrawablePadding = dp(4)
                    row.addView(add)
                    VH(row, title, add, null)
                }
                2 -> {
                    val box = LinearLayout(this@MainActivity)
                    box.orientation = LinearLayout.VERTICAL
                    box.gravity = Gravity.CENTER
                    box.isFocusable = true
                    box.isClickable = true
                    box.isLongClickable = true
                    box.background = focusBg(this@MainActivity, 12, quiet = true)
                    box.setPadding(dp(4), dp(6), dp(4), dp(6))
                    val icon = ImageView(this@MainActivity)
                    box.addView(icon, LinearLayout.LayoutParams(dp(48), dp(48)))
                    val label = makeLabel(this@MainActivity, "", 12f)
                    label.gravity = Gravity.CENTER
                    label.maxLines = 2
                    label.ellipsize = android.text.TextUtils.TruncateAt.END
                    val llp = LinearLayout.LayoutParams(MATCH, WRAP)
                    llp.topMargin = dp(8)
                    box.addView(label, llp)
                    box.zoomOnFocus(1.03f)
                    VH(box, label, null, icon)
                }
                else -> {
                    val n = makeLabel(this@MainActivity, "", 13f, T.sub)
                    n.setPadding(dp(8), dp(4), dp(8), dp(8))
                    VH(n, n, null, null)
                }
            }
        }

        override fun onBindViewHolder(h: VH, position: Int) {
            val r = rows[position]
            when (r.type) {
                0 -> h.v.layoutParams = RecyclerView.LayoutParams(MATCH, WRAP)
                1 -> {
                    h.t?.text = r.title
                    h.btn?.visibility = if (r.title == "Favourites") View.VISIBLE else View.GONE
                    h.v.layoutParams = RecyclerView.LayoutParams(MATCH, WRAP)
                }
                2 -> {
                    val app = r.app!!
                    val lp = RecyclerView.LayoutParams(MATCH, dp(104))
                    lp.setMargins(dp(2), dp(2), dp(2), dp(2))
                    h.v.layoutParams = lp
                    h.icon?.setImageDrawable(app.icon)
                    h.t?.text = app.label
                    h.t?.setCompoundDrawablesRelative(
                        if (r.title == "all" && isFav(app.pkg)) dotDrawable(this@MainActivity, 5, T.muted) else null,
                        null, null, null
                    )
                    h.t?.compoundDrawablePadding = dp(6)
                    h.v.tag = app
                    h.v.setOnClickListener { launchApp(app) }
                    h.v.setOnLongClickListener {
                        push(appMenu(app))
                        true
                    }
                }
                else -> {
                    h.t?.text = r.title
                    h.v.layoutParams = RecyclerView.LayoutParams(MATCH, WRAP)
                }
            }
        }
    }

    private fun reloadApps() {
        Thread {
            val list = AppRepo.load(packageManager, packageName)
            runOnUiThread {
                apps = list
                if (stack.size == 1) rebuildRows()
            }
        }.start()
    }

    private fun launchApp(a: AppRepo.App) {
        val i = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .setClassName(a.pkg, a.cls)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        // Dalam split-screen: buka apl di panel sebelah.
        if (isInMultiWindowMode) i.addFlags(Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT)
        try {
            startActivity(i)
        } catch (e: Exception) {
            say("Cannot open " + a.label)
        }
    }

    private fun appMenu(a: AppRepo.App): Screen = Screen({
        page(a.label) {
            addV(btn("Open") {
                pop()
                launchApp(a)
            })
            addV(btn(if (isFav(a.pkg)) "Remove from Favourites" else "Add to Favourites") {
                toggleFav(a.pkg)
                pop()
            })
            addV(btn("App info") {
                startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + a.pkg))
                )
            })
            addV(btn("Uninstall") {
                push(
                    confirmScreen("Uninstall " + a.label + "?", "This removes the app from your phone.", "Uninstall") {
                        startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:" + a.pkg)))
                    }
                )
            })
        }
    })

    private fun favPickerScreen(): Screen = Screen({
        page("Choose favourites") {
            val tip = lbl("Tap an app to add it to, or remove it from, Favourites.", 12f, T.sub)
            tip.setPadding(dp(4), 0, 0, dp(8))
            addView(tip)
            for (a in apps) addView(appToggleRow(a))
        }
    })

    private fun appToggleRow(a: AppRepo.App): View {
        val r = rowBase()
        val ic = ImageView(this)
        ic.setImageDrawable(a.icon)
        r.addView(ic, LinearLayout.LayoutParams(dp(32), dp(32)))
        val t = lbl(a.label, 15f)
        t.setPadding(dp(12), 0, dp(8), 0)
        t.maxLines = 1
        t.ellipsize = android.text.TextUtils.TruncateAt.END
        r.addView(t, LinearLayout.LayoutParams(0, WRAP, 1f))
        val v = lbl(if (isFav(a.pkg)) "Added" else "Add", 13f, T.accent)
        r.addView(v)
        r.setOnClickListener {
            toggleFav(a.pkg)
            v.text = if (isFav(a.pkg)) "Added" else "Add"
        }
        return r
    }

    // ───────────────────────────── page builders ─────────────────────────────

    private fun btn(text: String, onClick: () -> Unit): TextView = makeButton(this, text, 15f, onClick)

    private fun lbl(text: String, sp: Float, color: Int = T.text, bold: Boolean = false): TextView =
        makeLabel(this, text, sp, color, bold)

    private fun LinearLayout.addV(v: View) {
        val lp = LinearLayout.LayoutParams(MATCH, WRAP)
        lp.bottomMargin = dp(8)
        addView(v, lp)
    }

    private fun page(title: String, content: LinearLayout.() -> Unit): View {
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(14), dp(10), dp(14), dp(14))
        val head = LinearLayout(this)
        head.orientation = LinearLayout.HORIZONTAL
        head.gravity = Gravity.CENTER_VERTICAL
        head.addView(btn("◀ Back") { pop() })
        val tt = lbl(title, 18f, T.text, true)
        tt.setPadding(dp(12), 0, 0, 0)
        tt.maxLines = 2
        head.addView(tt, LinearLayout.LayoutParams(0, WRAP, 1f))
        val hlp = LinearLayout.LayoutParams(MATCH, WRAP)
        hlp.bottomMargin = dp(10)
        col.addView(head, hlp)
        col.content()
        val sv = ScrollView(this)
        sv.isFillViewport = true
        sv.addView(col, ViewGroup.LayoutParams(MATCH, WRAP))
        return sv
    }

    private fun rowBase(): LinearLayout {
        val r = LinearLayout(this)
        r.orientation = LinearLayout.HORIZONTAL
        r.gravity = Gravity.CENTER_VERTICAL
        r.setPadding(dp(14), dp(11), dp(14), dp(11))
        r.background = focusBg(this, 10)
        r.isFocusable = true
        r.isClickable = true
        val lp = LinearLayout.LayoutParams(MATCH, WRAP)
        lp.bottomMargin = dp(6)
        r.layoutParams = lp
        return r
    }

    private fun row(title: String, value: () -> String, action: () -> Unit): View {
        val r = rowBase()
        val t = lbl(title, 15f)
        val v = lbl(value(), 13f, T.accent)
        v.setPadding(dp(8), 0, 0, 0)
        r.addView(t, LinearLayout.LayoutParams(0, WRAP, 1f))
        r.addView(v)
        valueUpdaters.add { v.text = value() }
        r.setOnClickListener {
            action()
            v.text = value()
            ui.postDelayed({ v.text = value() }, 700)
        }
        return r
    }

    private fun adjRow(
        title: String, get: () -> Int, set: (Int) -> Unit,
        min: Int, max: Int, step: Int, fmt: (Int) -> String
    ): View {
        val r = rowBase()
        val t = lbl(title, 15f)
        val v = lbl(fmt(get()), 14f, T.accent)
        v.gravity = Gravity.CENTER
        v.setPadding(dp(8), 0, dp(8), 0)
        v.minWidth = dp(96)
        fun change(d: Int) {
            val n = (get() + d * step).coerceIn(min, max)
            set(n)
            v.text = fmt(n)
            applyVr()
        }
        val minus = btn("−") { change(-1) }
        val plus = btn("+") { change(1) }
        minus.isFocusable = false
        plus.isFocusable = false
        r.addView(t, LinearLayout.LayoutParams(0, WRAP, 1f))
        r.addView(minus)
        r.addView(v)
        r.addView(plus)
        r.setOnKeyListener { _, code, ev ->
            if (ev.action == KeyEvent.ACTION_DOWN && code == KeyEvent.KEYCODE_DPAD_LEFT) {
                change(-1)
                true
            } else if (ev.action == KeyEvent.ACTION_DOWN && code == KeyEvent.KEYCODE_DPAD_RIGHT) {
                change(1)
                true
            } else {
                false
            }
        }
        r.setOnClickListener {
            if (get() >= max) {
                set(min)
                v.text = fmt(min)
                applyVr()
            } else {
                change(1)
            }
        }
        return r
    }

    /** Skrin pengesahan dalam apl (boleh guna keypad dan sentuh, kekal dalam paparan VR). */
    private fun confirmScreen(title: String, msg: String, yes: String, onYes: () -> Unit): Screen = Screen({
        page(title) {
            addV(lbl(msg, 14f, T.sub))
            addV(btn("Cancel") { pop() })
            addV(btn(yes) {
                pop()
                onYes()
            })
        }
    })

    // ───────────────────────────── settings ─────────────────────────────

    private fun settingsScreen(): Screen = Screen({
        page("Settings") {
            addView(row("VR mode", { if (prefs.vrOn) "ON" else "OFF" }) {
                prefs.vrOn = !prefs.vrOn
                applyVr()
            })
            addView(row("VR settings", { "" }) {
                previewVr = true
                applyVr()
                push(vrSettingsScreen())
            })
            addView(row("Keypad mapping", { "" }) { push(keymapScreen()) })
            addView(row("Favourite apps", { prefs.favs.size.toString() }) { push(favPickerScreen()) })
            addView(row("Wallpaper", { "" }) { push(wallpaperScreen()) })
            addView(row("Wi-Fi (tap to toggle)", { wifiState() }) { toggleWifi() })
            addView(row("Force landscape for all apps", { if (prefs.forceLandscape) "ON" else "OFF" }) {
                toggleForceLandscape()
            })
            addView(row("VR mirror for other apps (experimental)", { if (MirrorService.running) "ACTIVE" else "OFF" }) {
                push(mirrorScreen())
            })
            addView(row("Permissions", { "" }) { push(permissionsScreen()) })
            addView(row("Check for updates", { if (updateInfo != null) "NEW VERSION" else "" }) {
                push(updateScreen())
            })
            addView(row("Set as default launcher", { "" }) {
                try {
                    startActivity(Intent(Settings.ACTION_HOME_SETTINGS))
                } catch (e: Exception) {
                    say("Open Android Settings > Apps > Default apps > Home app")
                }
            })
            addView(row("Exit Elena Launcher", { "" }) {
                push(confirmScreen("Exit Elena Launcher?", "Switches to another launcher. Press Home to come back.", "Exit") {
                    exitLauncher()
                })
            })
            addView(row("Android settings", { "" }) { startActivity(Intent(Settings.ACTION_SETTINGS)) })
            val about = lbl("Elena Launcher v" + BuildConfig.VERSION_NAME, 12f, T.sub)
            about.setPadding(dp(4), dp(10), 0, 0)
            addView(about)
        }
    })

    private fun vrSettingsScreen(): Screen = Screen({
        page("VR settings") {
            val tip = lbl(
                "Preview stays on while you are here. The yellow frame is the view of each eye: " +
                    "match it to the lens frame of your goggles. Left/Right on a row (or − / +) to adjust. " +
                    "Left eye is a copy of the right eye.", 12f, T.sub
            )
            tip.setPadding(dp(4), 0, 0, dp(8))
            addView(tip)
            addView(row("VR mode", { if (prefs.vrOn) "ON" else "OFF" }) { prefs.vrOn = !prefs.vrOn })
            // Same list, same order as ElenaKodi and Shadow Explorer.
            addView(adjRow("Eye distance", { prefs.vrIpd }, { prefs.vrIpd = it }, -300, 300, 5) { "$it px" })
            addView(adjRow("Vertical shift", { prefs.vrY }, { prefs.vrY = it }, -200, 200, 5) { "$it px" })
            addView(adjRow("Horizontal shift", { prefs.vrX }, { prefs.vrX = it }, -300, 300, 5) { "$it px" })
            addView(adjRow("UI size", { prefs.vrScale }, { prefs.vrScale = it }, 30, 110, 5) { "$it%" })
            addView(adjRow("System zoom (both eyes)", { prefs.vrSys }, { prefs.vrSys = it }, 50, 150, 5) { "$it%" })
            addView(adjRow("System view resize horizontal: both", { prefs.vrBoxW }, { prefs.vrBoxW = it }, 30, 100, 5) { "$it%" })
            addView(adjRow("System view resize horizontal: right", { prefs.vrCutR }, { prefs.vrCutR = it }, 0, 60, 5) { "$it%" })
            addView(adjRow("System view resize horizontal: left", { prefs.vrCutL }, { prefs.vrCutL = it }, 0, 60, 5) { "$it%" })
            addView(adjRow("System view resize vertical: both", { prefs.vrBoxH }, { prefs.vrBoxH = it }, 30, 100, 5) { "$it%" })
            addView(adjRow("System view resize vertical: up", { prefs.vrCutT }, { prefs.vrCutT = it }, 0, 60, 5) { "$it%" })
            addView(adjRow("System view resize vertical: down", { prefs.vrCutB }, { prefs.vrCutB = it }, 0, 60, 5) { "$it%" })
            addView(adjRow("Left eye: vertical", { prefs.vrLy }, { prefs.vrLy = it }, -150, 150, 1) { "$it px" })
            addView(adjRow("Right eye: vertical", { prefs.vrRy }, { prefs.vrRy = it }, -150, 150, 1) { "$it px" })
            addView(adjRow("Left eye: horizontal", { prefs.vrLx }, { prefs.vrLx = it }, -150, 150, 1) { "$it px" })
            addView(adjRow("Right eye: horizontal", { prefs.vrRx }, { prefs.vrRx = it }, -150, 150, 1) { "$it px" })
            addView(row("Reset calibration", { "" }) {
                push(confirmScreen("Reset calibration?", "Eye distance, shifts, UI size, zoom, view resize and left/right eye calibration go back to default.", "Reset") {
                    prefs.resetVr()
                    applyVr()
                    render()
                })
            })
            // Launcher extras (below Reset calibration)
            addView(adjRow("Ratio", { prefs.vrRatio }, { prefs.vrRatio = it }, 0, VrMath.NAMES.size - 1, 1) {
                VrMath.NAMES[it]
            })
            addView(row("Keypad mapping", { "" }) { push(keymapScreen()) })
        }
    }, onLeave = {
        previewVr = false
        applyVr()
    })

    private fun keymapScreen(): Screen = Screen({
        page("Keypad mapping") {
            val tip = lbl(
                "Tap an action, then press the gamepad or keypad button you want. " +
                    "D-pad and OK rows are optional: leave them on Default to use the normal D-pad, " +
                    "or assign any other button to act as D-pad. Back, Home and Power cannot be remapped.", 12f, T.sub
            )
            tip.setPadding(dp(4), 0, 0, dp(8))
            addView(tip)
            addView(row("Input test (see what your keypad sends)", { "" }) { push(inputTestScreen()) })
            for (a in KeyMap.ACTIONS) {
                addView(row(KeyMap.TITLES[a] ?: a, {
                    val c = prefs.keyFor(a)
                    if (c == 0 && a in KeyMap.NAV) "Default" else KeyMap.keyName(c)
                }) {
                    captureAction = a
                    push(captureScreen(a))
                })
            }
            addView(row("Reset to defaults", { "" }) {
                push(confirmScreen("Reset keypad mapping?", "All buttons go back to default.", "Reset") {
                    prefs.resetKeys()
                    render()
                })
            })
        }
    })

    private fun inputTestScreen(): Screen = Screen({
        page("Input test") {
            addV(
                lbl(
                    "Press buttons, move the D-pad or sticks on your keypad. What Android receives is shown " +
                        "below. Use the Back button on screen to leave.", 12f, T.sub
                )
            )
            val tv = lbl("(nothing yet)", 12f)
            testLines.clear()
            testLog = tv
            addV(tv)
        }
    }, onLeave = { testLog = null })

    private fun captureScreen(a: String): Screen = Screen({
        page("Press a button") {
            addV(lbl("Press the button to use for:\n" + (KeyMap.TITLES[a] ?: a), 16f))
            addV(lbl("Press the system Back button, or tap Cancel, to keep the current mapping.", 12f, T.sub))
            addV(btn("Clear this mapping") {
                prefs.setKey(a, 0)
                pop()
            })
            addV(btn("Cancel") { pop() })
        }
    }, onLeave = { captureAction = null })

    private fun permissionsScreen(): Screen = Screen({
        page("Permissions") {
            val tip = lbl(
                "Android shows these system screens outside VR view. Grant them once, with VR mode off.",
                12f, T.sub
            )
            tip.setPadding(dp(4), 0, 0, dp(8))
            addView(tip)
            addView(row("Install apps (for updates)", { granted(packageManager.canRequestPackageInstalls()) }) {
                startActivity(
                    Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName"))
                )
            })
            addView(row("Display over other apps (VR mirror)", { granted(Settings.canDrawOverlays(this@MainActivity)) }) {
                startActivity(
                    Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
                )
            })
            addView(row("Modify system settings (force landscape)", { granted(Settings.System.canWrite(this@MainActivity)) }) {
                startActivity(
                    Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:$packageName"))
                )
            })
            addView(row("Photos (wallpaper gallery)", { granted(hasPhotoPerm()) }) { requestPhotoPerm() })
        }
    })

    private fun granted(b: Boolean): String = if (b) "GRANTED" else "TAP TO GRANT"

    private fun mirrorScreen(): Screen = Screen({
        page("VR mirror (experimental)") {
            val info = lbl(
                "To use another app in VR:\n" +
                    "1. Open Recents and choose Split screen. Put the app you want on the RIGHT.\n" +
                    "2. Tap Start below. The LEFT side becomes a copy of the right side.\n" +
                    "3. When Android asks to record the screen, choose \"Entire screen\".\n" +
                    "Size and position of the copy follow your VR settings.", 13f, T.sub
            )
            info.setLineSpacing(0f, 1.15f)
            info.setPadding(dp(4), 0, 0, dp(10))
            addView(info)
            addView(row("Mirror", { if (MirrorService.running) "ACTIVE (tap to stop)" else "OFF (tap to start)" }) {
                if (MirrorService.running) MirrorService.stop(this@MainActivity) else startMirror()
            })
        }
    })

    private fun startMirror() {
        if (!Settings.canDrawOverlays(this)) {
            say("Allow \"Display over other apps\" for Elena, then try again")
            startActivity(
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
            )
            return
        }
        val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        startActivityForResult(mpm.createScreenCaptureIntent(), REQ_PROJ)
    }

    // ───────────────────────────── wallpaper ─────────────────────────────

    private val presets = arrayOf(
        intArrayOf(0xFF0B1020.toInt(), 0xFF1B2A55.toInt()),
        intArrayOf(0xFF023E58.toInt(), 0xFF0FB5AE.toInt()),
        intArrayOf(0xFF3A1C71.toInt(), 0xFFD76D77.toInt(), 0xFFFFAF7B.toInt()),
        intArrayOf(0xFF0F2027.toInt(), 0xFF2C5364.toInt()),
        intArrayOf(0xFF41295A.toInt(), 0xFF2F0743.toInt()),
        intArrayOf(0xFF111111.toInt(), 0xFF2B2B2B.toInt()),
        intArrayOf(0xFF17181C.toInt(), 0xFF0F0F10.toInt())
    )

    private fun presetDrawable(i: Int): GradientDrawable =
        GradientDrawable(GradientDrawable.Orientation.TL_BR, presets[i.coerceIn(0, presets.size - 1)])

    private fun applyWallpaper() {
        val f = File(filesDir, "wallpaper.jpg")
        if (prefs.wallMode == 1 && f.exists()) {
            val b = BitmapFactory.decodeFile(f.path)
            if (b != null) {
                wallpaperView.background = null
                wallpaperView.setImageBitmap(b)
                return
            }
        }
        wallpaperView.setImageDrawable(null)
        wallpaperView.background = presetDrawable(prefs.wallPreset)
    }

    private fun wallpaperScreen(): Screen = Screen({
        page("Wallpaper") {
            val l1 = lbl("Colours:", 13f, T.sub)
            l1.setPadding(dp(4), 0, 0, dp(6))
            addView(l1)
            val sw = LinearLayout(this@MainActivity)
            sw.orientation = LinearLayout.HORIZONTAL
            for (i in presets.indices) {
                val outer = LinearLayout(this@MainActivity)
                outer.setPadding(dp(4), dp(4), dp(4), dp(4))
                outer.background = focusBg(this@MainActivity, 12)
                outer.isFocusable = true
                outer.isClickable = true
                val inner = View(this@MainActivity)
                inner.background = presetDrawable(i)
                outer.addView(inner, LinearLayout.LayoutParams(dp(64), dp(44)))
                outer.setOnClickListener {
                    prefs.wallPreset = i
                    prefs.wallMode = 0
                    applyWallpaper()
                }
                val olp = LinearLayout.LayoutParams(WRAP, WRAP)
                olp.rightMargin = dp(8)
                sw.addView(outer, olp)
            }
            val hs = HorizontalScrollView(this@MainActivity)
            hs.isHorizontalScrollBarEnabled = false
            hs.addView(sw)
            val hlp = LinearLayout.LayoutParams(MATCH, WRAP)
            hlp.bottomMargin = dp(10)
            addView(hs, hlp)
            addView(row("Choose a photo", { "" }) { push(galleryScreen()) })
            addView(row("Use colour only", { "" }) {
                prefs.wallMode = 0
                applyWallpaper()
            })
        }
    })

    private fun photoPerm(): String =
        if (Build.VERSION.SDK_INT >= 33) "android.permission.READ_MEDIA_IMAGES"
        else android.Manifest.permission.READ_EXTERNAL_STORAGE

    private fun hasPhotoPerm(): Boolean =
        checkSelfPermission(photoPerm()) == PackageManager.PERMISSION_GRANTED

    private fun requestPhotoPerm() {
        requestPermissions(arrayOf(photoPerm()), REQ_PERM)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_PERM) {
            refreshValues()
            if (stack.size > 1) render()
        }
    }

    /** Pemilih gambar dalam apl, supaya kekal dalam paparan VR dan boleh guna keypad. */
    private fun galleryScreen(): Screen = Screen({
        page("Choose a photo") {
            if (!hasPhotoPerm()) {
                addV(lbl("Elena needs access to your photos to show them here.", 14f, T.sub))
                addV(btn("Allow photo access") { requestPhotoPerm() })
            } else {
                val grid = LinearLayout(this@MainActivity)
                grid.orientation = LinearLayout.VERTICAL
                addView(grid)
                loadGallery(grid)
            }
            addView(row("Use the system picker instead", { "" }) { pickWallpaperSystem() })
        }
    })

    private fun loadGallery(grid: LinearLayout) {
        Thread {
            val ids = ArrayList<Long>()
            try {
                contentResolver.query(
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                    arrayOf(MediaStore.Images.Media._ID), null, null, "date_added DESC"
                )?.use { c ->
                    while (c.moveToNext() && ids.size < 60) ids.add(c.getLong(0))
                }
            } catch (e: Exception) {
            }
            val uris = ids.map { ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, it) }
            val views = ArrayList<ImageView>()
            runOnUiThread {
                if (uris.isEmpty()) {
                    grid.addView(lbl("No photos found.", 14f, T.sub))
                    return@runOnUiThread
                }
                var line: LinearLayout? = null
                for ((i, uri) in uris.withIndex()) {
                    if (i % 3 == 0) {
                        val l = LinearLayout(this)
                        l.orientation = LinearLayout.HORIZONTAL
                        grid.addView(l, LinearLayout.LayoutParams(MATCH, WRAP))
                        line = l
                    }
                    val outer = LinearLayout(this)
                    outer.setPadding(dp(3), dp(3), dp(3), dp(3))
                    outer.background = focusBg(this, 10)
                    outer.isFocusable = true
                    outer.isClickable = true
                    val img = ImageView(this)
                    img.scaleType = ImageView.ScaleType.CENTER_CROP
                    img.setBackgroundColor(0x33FFFFFF)
                    outer.addView(img, LinearLayout.LayoutParams(MATCH, dp(84)))
                    outer.setOnClickListener { chooseWallpaper(uri) }
                    val lp = LinearLayout.LayoutParams(0, WRAP, 1f)
                    lp.setMargins(dp(3), dp(3), dp(3), dp(3))
                    line?.addView(outer, lp)
                    views.add(img)
                }
                // Isi baki sel kosong pada baris terakhir supaya lebar sama.
                val rest = (3 - uris.size % 3) % 3
                for (k in 0 until rest) {
                    val sp = View(this)
                    line?.addView(sp, LinearLayout.LayoutParams(0, dp(1), 1f))
                }
            }
            Thread.sleep(300)
            for ((i, uri) in uris.withIndex()) {
                val bmp = thumb(uri) ?: continue
                runOnUiThread {
                    if (i < views.size) views[i].setImageBitmap(bmp)
                }
            }
        }.start()
    }

    private fun thumb(uri: Uri): Bitmap? {
        try {
            val o = BitmapFactory.Options()
            o.inJustDecodeBounds = true
            contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o) }
            var s = 1
            while (maxOf(o.outWidth, o.outHeight) / s > 300) s *= 2
            val o2 = BitmapFactory.Options()
            o2.inSampleSize = s
            return contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o2) }
        } catch (e: Exception) {
            return null
        }
    }

    private fun chooseWallpaper(uri: Uri) {
        say("Applying wallpaper…")
        Thread {
            val ok = saveWallpaper(uri)
            runOnUiThread {
                if (ok) {
                    prefs.wallMode = 1
                    applyWallpaper()
                    say("Wallpaper changed")
                    pop()
                } else {
                    say("Could not use that photo")
                }
            }
        }.start()
    }

    private fun pickWallpaperSystem() {
        val i = Intent(Intent.ACTION_GET_CONTENT)
        i.type = "image/*"
        i.addCategory(Intent.CATEGORY_OPENABLE)
        try {
            startActivityForResult(i, REQ_WALL)
        } catch (e: Exception) {
            say("No gallery or file picker found")
        }
    }

    private fun saveWallpaper(uri: Uri): Boolean {
        try {
            val bounds = BitmapFactory.Options()
            bounds.inJustDecodeBounds = true
            contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 2000) sample *= 2
            val opts = BitmapFactory.Options()
            opts.inSampleSize = sample
            val bmp = contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
                ?: return false
            File(filesDir, "wallpaper.jpg").outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            return true
        } catch (e: Exception) {
            return false
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_WALL && resultCode == RESULT_OK) {
            val uri = data?.data ?: return
            chooseWallpaper(uri)
        } else if (requestCode == REQ_PROJ) {
            if (resultCode == RESULT_OK && data != null) {
                MirrorService.start(this, resultCode, data)
                say("VR mirror started")
                ui.postDelayed({ refreshValues() }, 900)
            } else {
                say("Screen recording permission was not granted")
            }
        }
    }

    // ───────────────────────────── Wi-Fi & orientation ─────────────────────────────

    private fun wifiMgr(): WifiManager =
        applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager

    private fun wifiOn(): Boolean = try {
        wifiMgr().isWifiEnabled
    } catch (e: Exception) {
        false
    }

    private fun wifiState(): String = if (wifiOn()) "ON" else "OFF"

    @Suppress("DEPRECATION")
    private fun toggleWifi() {
        val target = !wifiOn()
        var ok = false
        try {
            ok = wifiMgr().setWifiEnabled(target)
        } catch (e: Exception) {
            ok = false
        }
        if (ok) {
            say("Wi-Fi turning " + (if (target) "on" else "off"))
        } else {
            say("Android blocked direct toggle. Opening the Wi-Fi panel.")
            val action = if (Build.VERSION.SDK_INT >= 30) {
                "android.settings.panel.action.WIFI"
            } else {
                "android.settings.panel.action.INTERNET_CONNECTIVITY"
            }
            try {
                startActivity(Intent(action))
            } catch (e: Exception) {
                startActivity(Intent(Settings.ACTION_WIFI_SETTINGS))
            }
        }
        ui.postDelayed({
            refreshStatus()
            refreshValues()
        }, 1500)
    }

    private fun toggleForceLandscape() {
        if (!Settings.System.canWrite(this)) {
            say("Allow \"Modify system settings\" for Elena, then try again")
            startActivity(
                Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:$packageName"))
            )
            return
        }
        prefs.forceLandscape = !prefs.forceLandscape
        if (prefs.forceLandscape) {
            Settings.System.putInt(contentResolver, Settings.System.ACCELEROMETER_ROTATION, 0)
            Settings.System.putInt(contentResolver, Settings.System.USER_ROTATION, Surface.ROTATION_90)
            say("Apps forced to landscape (apps that lock portrait may stay portrait)")
        } else {
            Settings.System.putInt(contentResolver, Settings.System.ACCELEROMETER_ROTATION, 1)
            say("Screen rotation back to auto")
        }
    }

    // ───────────────────────────── updates ─────────────────────────────

    private fun checkUpdateSilently() {
        Thread {
            val r = runCatching { Updater.latest() }
            runOnUiThread {
                val info = r.getOrNull()
                if (info != null && info.code > BuildConfig.VERSION_CODE) {
                    updateInfo = info
                    refreshStatus()
                    say("New version available (" + info.tag + ")")
                }
            }
        }.start()
    }

    private fun updateScreen(): Screen = Screen({
        page("Update") {
            addV(lbl("Installed: " + BuildConfig.VERSION_NAME + " (build " + BuildConfig.VERSION_CODE + ")", 15f))
            val status = lbl(
                if (updateInfo != null) "New version available: " + updateInfo!!.tag else "Tap \"Check for updates\".",
                14f, T.sub
            )
            addV(status)
            val install = btn("Download and install") { doInstall(status) }
            install.visibility = if (updateInfo != null) View.VISIBLE else View.GONE
            addV(btn("Check for updates") { checkUpdate(status, install) })
            addV(install)
        }
    }, onLeave = { Updater.listener = null })

    private fun checkUpdate(status: TextView, install: View) {
        status.text = "Checking…"
        Thread {
            val r = runCatching { Updater.latest() }
            runOnUiThread {
                r.fold(
                    onSuccess = { info ->
                        if (info != null && info.code > BuildConfig.VERSION_CODE) {
                            updateInfo = info
                            status.text = "New version available: " + info.tag
                            install.visibility = View.VISIBLE
                        } else {
                            updateInfo = null
                            status.text = "You are on the latest version."
                            install.visibility = View.GONE
                        }
                        refreshStatus()
                    },
                    onFailure = { e -> status.text = "Check failed: " + (e.message ?: "no internet?") }
                )
            }
        }.start()
    }

    private fun startInstall(status: TextView, f: File) {
        Updater.listener = { msg -> status.text = msg }
        if (MirrorService.running) MirrorService.stop(this)
        if (Updater.install(this, f)) {
            status.text = "Installing… confirm the system prompt if it appears."
        } else {
            status.text = "Allow \"Install unknown apps\" for Elena, then tap again."
        }
    }

    private fun doInstall(status: TextView) {
        val info = updateInfo ?: return
        val have = downloaded
        if (have != null && have.exists() && downloadedTag == info.tag) {
            startInstall(status, have)
            return
        }
        status.text = "Downloading 0%"
        Thread {
            try {
                val f = Updater.download(this, info.url) { p ->
                    runOnUiThread { status.text = "Downloading $p%" }
                }
                downloaded = f
                downloadedTag = info.tag
                runOnUiThread { startInstall(status, f) }
            } catch (e: Exception) {
                runOnUiThread { status.text = "Download failed: " + (e.message ?: "error") }
            }
        }.start()
    }
}
