package com.elena.launcher

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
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

    private val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
    private val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
    private val REQ_WALL = 11
    private val REQ_PROJ = 12

    private lateinit var prefs: Prefs
    private lateinit var vrLayout: VrLayout
    private lateinit var wallpaperView: ImageView
    private lateinit var host: FrameLayout
    private lateinit var toastView: TextView

    private val ui = Handler(Looper.getMainLooper())
    private val stack = ArrayList<Screen>()
    private val valueUpdaters = ArrayList<() -> Unit>()
    private var previewVr = false

    private var apps: List<AppRepo.App> = emptyList()
    private var appAdapter: AppAdapter? = null
    private var appsRv: RecyclerView? = null
    private var homeStatus: TextView? = null
    private var updateChip: TextView? = null
    private var updateInfo: Updater.Info? = null
    private var downloaded: File? = null
    private var stickCode = 0
    private var stickMs = 0L

    private val homeView: View by lazy { buildHome() }
    private val homeScreen = Screen({ homeView })

    private val pkgReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) {
            reloadApps()
        }
    }

    // ───────────────────────────── kitar hayat ─────────────────────────────

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs.get(this)
        WindowCompat.setDecorFitsSystemWindows(window, false)

        val content = FrameLayout(this)
        wallpaperView = ImageView(this)
        wallpaperView.scaleType = ImageView.ScaleType.CENTER_CROP
        content.addView(wallpaperView, FrameLayout.LayoutParams(MATCH, MATCH))
        val scrim = View(this)
        scrim.setBackgroundColor(0x77000000)
        content.addView(scrim, FrameLayout.LayoutParams(MATCH, MATCH))
        host = FrameLayout(this)
        content.addView(host, FrameLayout.LayoutParams(MATCH, MATCH))

        toastView = makeLabel(this, "", 14f)
        toastView.setPadding(dp(16), dp(8), dp(16), dp(8))
        toastView.visibility = View.GONE
        val tbg = GradientDrawable()
        tbg.setColor(0xEE1A2236.toInt())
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
    }

    override fun onStop() {
        super.onStop()
        try {
            unregisterReceiver(pkgReceiver)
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
        if (intent.hasCategory(Intent.CATEGORY_HOME)) {
            while (stack.size > 1) stack.removeAt(stack.size - 1)
            previewVr = false
            applyVr()
            render()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        pop()
    }

    private fun hideBars() {
        val c = WindowCompat.getInsetsController(window, window.decorView)
        c.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        c.hide(WindowInsetsCompat.Type.systemBars())
    }

    // ───────────────────────────── input (keypad / gamepad) ─────────────────────────────

    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        when (e.keyCode) {
            KeyEvent.KEYCODE_BUTTON_B -> {
                if (e.action == KeyEvent.ACTION_UP) pop()
                return true
            }
            KeyEvent.KEYCODE_BUTTON_START -> {
                if (e.action == KeyEvent.ACTION_UP && stack.size == 1) push(settingsScreen())
                return true
            }
            KeyEvent.KEYCODE_BUTTON_SELECT -> {
                if (e.action == KeyEvent.ACTION_UP) {
                    prefs.vrOn = !prefs.vrOn
                    applyVr()
                    say("Mod VR: " + (if (prefs.vrOn) "HIDUP" else "MATI"))
                }
                return true
            }
        }
        return super.dispatchKeyEvent(e)
    }

    /** Joystick kiri digunakan sebagai D-pad. */
    override fun dispatchGenericMotionEvent(ev: MotionEvent): Boolean {
        if ((ev.source and InputDevice.SOURCE_JOYSTICK) != 0 && ev.action == MotionEvent.ACTION_MOVE) {
            val x = ev.getAxisValue(MotionEvent.AXIS_X)
            val y = ev.getAxisValue(MotionEvent.AXIS_Y)
            val code = when {
                x > 0.6f -> KeyEvent.KEYCODE_DPAD_RIGHT
                x < -0.6f -> KeyEvent.KEYCODE_DPAD_LEFT
                y > 0.6f -> KeyEvent.KEYCODE_DPAD_DOWN
                y < -0.6f -> KeyEvent.KEYCODE_DPAD_UP
                else -> 0
            }
            if (code == 0) {
                stickCode = 0
            } else {
                val now = SystemClock.uptimeMillis()
                if (code != stickCode || now - stickMs > 220) {
                    stickCode = code
                    stickMs = now
                    dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
                    dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
                }
            }
            return true
        }
        return super.dispatchGenericMotionEvent(ev)
    }

    // ───────────────────────────── navigasi skrin ─────────────────────────────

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
        host.addView(v, FrameLayout.LayoutParams(MATCH, MATCH))
        v.post {
            if (v === homeView) focusHome() else v.requestFocus()
        }
    }

    private fun focusHome() {
        val rv = appsRv
        if (rv != null && rv.childCount > 0) rv.requestFocus() else homeView.requestFocus()
    }

    private fun refreshValues() {
        for (u in valueUpdaters) u()
    }

    private fun say(msg: String) {
        toastView.text = msg
        toastView.visibility = View.VISIBLE
        ui.removeCallbacksAndMessages("toast")
        ui.postAtTime({ toastView.visibility = View.GONE }, "toast", SystemClock.uptimeMillis() + 2600)
    }

    private fun applyVr() {
        vrLayout.configure(
            prefs.vrOn || previewVr, prefs.vrScale, prefs.vrIpd, prefs.vrY, prefs.vrAspect
        )
        refreshStatus()
    }

    private fun refreshStatus() {
        homeStatus?.text = "Wi-Fi " + wifiState() + "   •   VR " + (if (prefs.vrOn) "HIDUP" else "MATI")
        updateChip?.text = if (updateInfo != null) "🆕" else "⬆"
    }

    // ───────────────────────────── skrin utama ─────────────────────────────

    private fun buildHome(): View {
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(dp(18), dp(10), dp(18), dp(6))

        val top = LinearLayout(this)
        top.orientation = LinearLayout.HORIZONTAL
        top.gravity = Gravity.CENTER_VERTICAL

        val clockBox = LinearLayout(this)
        clockBox.orientation = LinearLayout.VERTICAL
        val clock = TextClock(this)
        clock.format12Hour = "HH:mm"
        clock.format24Hour = "HH:mm"
        clock.setTextColor(T.text)
        clock.setTextSize(TypedValue.COMPLEX_UNIT_SP, 30f)
        clock.typeface = Typeface.DEFAULT_BOLD
        val date = TextClock(this)
        date.format12Hour = "EEE, d MMM"
        date.format24Hour = "EEE, d MMM"
        date.setTextColor(T.sub)
        date.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        val status = makeLabel(this, "", 11f, T.sub)
        homeStatus = status
        clockBox.addView(clock)
        clockBox.addView(date)
        clockBox.addView(status)
        top.addView(clockBox)

        val hint = makeLabel(this, "", 13f, T.accent)
        hint.gravity = Gravity.CENTER
        top.addView(hint, LinearLayout.LayoutParams(0, WRAP, 1f))

        fun chip(label: String, size: Float, name: () -> String, action: () -> Unit): TextView {
            val c = makeLabel(this, label, size, T.text, true)
            c.gravity = Gravity.CENTER
            c.background = focusBg(this, 23)
            c.isFocusable = true
            c.isClickable = true
            val lp = LinearLayout.LayoutParams(dp(46), dp(46))
            lp.leftMargin = dp(6)
            c.layoutParams = lp
            c.setOnFocusChangeListener { _, f -> if (f) hint.text = name() }
            c.zoomOnFocus(1.1f)
            c.setOnClickListener {
                action()
                hint.text = name()
                refreshStatus()
            }
            return c
        }

        top.addView(chip("📶", 20f, { "Wi-Fi: " + wifiState() }) { toggleWifi() })
        top.addView(chip("VR", 14f, { "Mod VR: " + (if (prefs.vrOn) "HIDUP" else "MATI") }) {
            prefs.vrOn = !prefs.vrOn
            applyVr()
        })
        top.addView(chip("🖼", 20f, { "Wallpaper" }) { push(wallpaperScreen()) })
        val upd = chip("⬆", 20f, { if (updateInfo != null) "Kemas kini baharu tersedia!" else "Kemas kini" }) {
            push(updateScreen())
        }
        updateChip = upd
        top.addView(upd)
        top.addView(chip("⚙", 20f, { "Tetapan" }) { push(settingsScreen()) })
        root.addView(top, LinearLayout.LayoutParams(MATCH, WRAP))

        val rv = RecyclerView(this)
        val lm = GridLayoutManager(this, 2, RecyclerView.HORIZONTAL, false)
        rv.layoutManager = lm
        val ad = AppAdapter()
        appAdapter = ad
        ad.items = apps
        rv.adapter = ad
        rv.clipToPadding = false
        rv.setPadding(0, dp(6), 0, dp(4))
        rv.overScrollMode = View.OVER_SCROLL_NEVER
        rv.itemAnimator = null
        rv.addOnLayoutChangeListener { _, _, t, _, b, _, ot, _, ob ->
            if (b - t != ob - ot) rv.post { adaptCells(rv, lm, ad) }
        }
        appsRv = rv
        root.addView(rv, LinearLayout.LayoutParams(MATCH, 0, 1f))

        val legend = makeLabel(
            this,
            "A: buka   •   Y / tahan: menu apl   •   START: tetapan   •   SELECT: mod VR   •   B: kembali",
            10f, T.sub
        )
        legend.gravity = Gravity.CENTER
        root.addView(legend, LinearLayout.LayoutParams(MATCH, WRAP))
        return root
    }

    private fun adaptCells(rv: RecyclerView, lm: GridLayoutManager, ad: AppAdapter) {
        val h = rv.height - rv.paddingTop - rv.paddingBottom
        if (h <= 0) return
        val span = if (h >= dp(240)) 2 else 1
        val cell = h / span
        if (lm.spanCount != span || ad.cellH != cell) {
            lm.spanCount = span
            ad.cellH = cell
            ad.notifyDataSetChanged()
        }
    }

    private inner class AppAdapter : RecyclerView.Adapter<AppAdapter.VH>() {
        var items: List<AppRepo.App> = emptyList()
        var cellH = dp(110)

        inner class VH(val box: LinearLayout, val icon: ImageView, val label: TextView) :
            RecyclerView.ViewHolder(box)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val box = LinearLayout(this@MainActivity)
            box.orientation = LinearLayout.VERTICAL
            box.gravity = Gravity.CENTER
            box.isFocusable = true
            box.isClickable = true
            box.isLongClickable = true
            box.background = focusBg(this@MainActivity, 14)
            box.setPadding(dp(6), dp(6), dp(6), dp(6))
            val icon = ImageView(this@MainActivity)
            box.addView(icon, LinearLayout.LayoutParams(dp(52), dp(52)))
            val label = makeLabel(this@MainActivity, "", 12f)
            label.gravity = Gravity.CENTER
            label.maxLines = 2
            label.ellipsize = android.text.TextUtils.TruncateAt.END
            val llp = LinearLayout.LayoutParams(MATCH, WRAP)
            llp.topMargin = dp(4)
            box.addView(label, llp)
            box.zoomOnFocus(1.06f)
            return VH(box, icon, label)
        }

        override fun getItemCount(): Int = items.size

        override fun onBindViewHolder(h: VH, position: Int) {
            val app = items[position]
            h.icon.setImageDrawable(app.icon)
            h.label.text = app.label
            val lp = RecyclerView.LayoutParams(dp(112), (cellH - dp(10)).coerceAtLeast(dp(60)))
            lp.setMargins(dp(5), dp(5), dp(5), dp(5))
            h.box.layoutParams = lp
            h.box.setOnClickListener { launchApp(app) }
            h.box.setOnLongClickListener {
                push(appMenu(app))
                true
            }
            h.box.setOnKeyListener { _, code, ev ->
                if ((code == KeyEvent.KEYCODE_MENU || code == KeyEvent.KEYCODE_BUTTON_Y) &&
                    ev.action == KeyEvent.ACTION_UP
                ) {
                    push(appMenu(app))
                    true
                } else {
                    false
                }
            }
        }
    }

    private fun reloadApps() {
        Thread {
            val list = AppRepo.load(packageManager, packageName)
            runOnUiThread {
                apps = list
                appAdapter?.items = list
                appAdapter?.notifyDataSetChanged()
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
            say("Tak dapat buka " + a.label)
        }
    }

    private fun appMenu(a: AppRepo.App): Screen = Screen({
        page(a.label) {
            addV(btn("Buka") {
                pop()
                launchApp(a)
            })
            addV(btn("Maklumat apl") {
                startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + a.pkg))
                )
            })
            addV(btn("Nyahpasang") {
                startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:" + a.pkg)))
            })
        }
    })

    // ───────────────────────────── pembina halaman tetapan ─────────────────────────────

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
        col.setPadding(dp(24), dp(12), dp(24), dp(16))
        val head = LinearLayout(this)
        head.orientation = LinearLayout.HORIZONTAL
        head.gravity = Gravity.CENTER_VERTICAL
        head.addView(btn("◀  Kembali") { pop() })
        val tt = lbl(title, 20f, T.text, true)
        tt.setPadding(dp(16), 0, 0, 0)
        head.addView(tt)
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
        r.setPadding(dp(16), dp(12), dp(16), dp(12))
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
        val t = lbl(title, 16f)
        val v = lbl(value(), 14f, T.accent)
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
        val t = lbl(title, 16f)
        val v = lbl(fmt(get()), 15f, T.accent)
        v.setPadding(dp(12), 0, dp(12), 0)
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

    // ───────────────────────────── tetapan ─────────────────────────────

    private fun settingsScreen(): Screen = Screen({
        page("Tetapan Elena") {
            addView(row("Mod VR (skrin berpecah)", { if (prefs.vrOn) "HIDUP" else "MATI" }) {
                prefs.vrOn = !prefs.vrOn
                applyVr()
            })
            addView(row("Laras paparan VR", { prefs.vrScale.toString() + "%" }) {
                previewVr = true
                applyVr()
                push(vrAdjustScreen())
            })
            addView(row("Mirror VR untuk apl lain (eksperimen)", { if (MirrorService.running) "AKTIF" else "MATI" }) {
                push(mirrorScreen())
            })
            addView(row("Wallpaper", { "" }) { push(wallpaperScreen()) })
            addView(row("Wi-Fi", { wifiState() }) { toggleWifi() })
            addView(row("Paksa landscape semua apl", { if (prefs.forceLandscape) "HIDUP" else "MATI" }) {
                toggleForceLandscape()
            })
            addView(row("Kemas kini Elena Launcher", { if (updateInfo != null) "ADA BARU" else "" }) {
                push(updateScreen())
            })
            addView(row("Jadikan launcher lalai", { "" }) {
                try {
                    startActivity(Intent(Settings.ACTION_HOME_SETTINGS))
                } catch (e: Exception) {
                    say("Buka Tetapan > Apl > Apl lalai > Apl Home")
                }
            })
            addView(row("Tetapan Android", { "" }) { startActivity(Intent(Settings.ACTION_SETTINGS)) })
            val about = lbl("Elena Launcher v" + BuildConfig.VERSION_NAME, 12f, T.sub)
            about.setPadding(dp(4), dp(10), 0, 0)
            addView(about)
        }
    })

    private fun vrAdjustScreen(): Screen = Screen({
        page("Laras paparan VR") {
            val tip = lbl(
                "Kiri/kanan pada setiap baris untuk laras (atau butang − / +). " +
                    "Paparan kiri = salinan kanan.", 12f, T.sub
            )
            tip.setPadding(dp(4), 0, 0, dp(8))
            addView(tip)
            addView(adjRow("Saiz", { prefs.vrScale }, { prefs.vrScale = it }, 50, 110, 5) { "$it%" })
            addView(adjRow("Jarak mata (IPD)", { prefs.vrIpd }, { prefs.vrIpd = it }, -150, 150, 5) { "$it" })
            addView(adjRow("Anjak menegak", { prefs.vrY }, { prefs.vrY = it }, -150, 150, 5) { "$it" })
            addView(row("Nisbah paparan", { VrMath.NAMES[prefs.vrAspect.coerceIn(0, VrMath.NAMES.size - 1)] }) {
                prefs.vrAspect = (prefs.vrAspect + 1) % VrMath.NAMES.size
                applyVr()
            })
            addView(row("Set semula", { "" }) {
                prefs.vrScale = 90
                prefs.vrIpd = 0
                prefs.vrY = 0
                prefs.vrAspect = 0
                applyVr()
                render()
            })
        }
    }, onLeave = {
        previewVr = false
        applyVr()
    })

    private fun mirrorScreen(): Screen = Screen({
        page("Mirror VR (eksperimen)") {
            val info = lbl(
                "Untuk guna apl lain dalam VR:\n" +
                    "1. Buka Recents, pilih Split screen. Letak apl yang abang nak guna di sebelah KANAN.\n" +
                    "2. Tekan Mula di bawah. Sebelah KIRI akan jadi salinan sebelah kanan.\n" +
                    "3. Bila Android tanya kebenaran rakam skrin, pilih 'Seluruh skrin'.\n" +
                    "Saiz dan jarak salinan boleh dilaras di Laras paparan VR.", 13f, T.sub
            )
            info.setLineSpacing(0f, 1.15f)
            info.setPadding(dp(4), 0, 0, dp(10))
            addView(info)
            addView(row("Mirror", { if (MirrorService.running) "AKTIF (tekan untuk henti)" else "MATI (tekan untuk mula)" }) {
                if (MirrorService.running) MirrorService.stop(this@MainActivity) else startMirror()
            })
        }
    })

    private fun startMirror() {
        if (!Settings.canDrawOverlays(this)) {
            say("Benarkan 'Paparan atas apl lain' untuk Elena, kemudian cuba semula")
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
        intArrayOf(0xFF111111.toInt(), 0xFF2B2B2B.toInt())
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
            val l1 = lbl("Pilih warna:", 14f, T.sub)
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
                outer.addView(inner, LinearLayout.LayoutParams(dp(72), dp(48)))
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
            addView(row("Pilih gambar dari galeri", { "" }) { pickWallpaper() })
            addView(row("Guna warna sahaja", { "" }) {
                prefs.wallMode = 0
                applyWallpaper()
            })
        }
    })

    private fun pickWallpaper() {
        val i = Intent(Intent.ACTION_GET_CONTENT)
        i.type = "image/*"
        i.addCategory(Intent.CATEGORY_OPENABLE)
        try {
            startActivityForResult(i, REQ_WALL)
        } catch (e: Exception) {
            say("Tiada apl galeri / pemilih fail")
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
            Thread {
                val ok = saveWallpaper(uri)
                runOnUiThread {
                    if (ok) {
                        prefs.wallMode = 1
                        applyWallpaper()
                        say("Wallpaper ditukar")
                    } else {
                        say("Gagal guna gambar itu")
                    }
                }
            }.start()
        } else if (requestCode == REQ_PROJ) {
            if (resultCode == RESULT_OK && data != null) {
                MirrorService.start(this, resultCode, data)
                say("Mirror VR dimulakan")
                ui.postDelayed({ refreshValues() }, 900)
            } else {
                say("Kebenaran rakam skrin tidak diberi")
            }
        }
    }

    // ───────────────────────────── Wi-Fi & orientasi ─────────────────────────────

    private fun wifiMgr(): WifiManager =
        applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager

    private fun wifiState(): String = try {
        if (wifiMgr().isWifiEnabled) "HIDUP" else "MATI"
    } catch (e: Exception) {
        "?"
    }

    @Suppress("DEPRECATION")
    private fun toggleWifi() {
        if (Build.VERSION.SDK_INT < 29) {
            try {
                val w = wifiMgr()
                w.isWifiEnabled = !w.isWifiEnabled
                say("Wi-Fi " + (if (w.isWifiEnabled) "dihidupkan" else "dimatikan"))
            } catch (e: Exception) {
                startActivity(Intent(Settings.ACTION_WIFI_SETTINGS))
            }
            return
        }
        // Android 10+ tak benarkan apl on/off Wi-Fi terus; buka panel Wi-Fi sistem (ada suis).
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

    private fun toggleForceLandscape() {
        if (!Settings.System.canWrite(this)) {
            say("Benarkan 'Ubah tetapan sistem' untuk Elena, kemudian cuba semula")
            startActivity(
                Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:$packageName"))
            )
            return
        }
        prefs.forceLandscape = !prefs.forceLandscape
        if (prefs.forceLandscape) {
            Settings.System.putInt(contentResolver, Settings.System.ACCELEROMETER_ROTATION, 0)
            Settings.System.putInt(contentResolver, Settings.System.USER_ROTATION, Surface.ROTATION_90)
            say("Apl dipaksa landscape (apl yang kunci potret mungkin kekal)")
        } else {
            Settings.System.putInt(contentResolver, Settings.System.ACCELEROMETER_ROTATION, 1)
            say("Putaran skrin dikembalikan auto")
        }
    }

    // ───────────────────────────── kemas kini ─────────────────────────────

    private fun checkUpdateSilently() {
        Thread {
            val r = runCatching { Updater.latest() }
            runOnUiThread {
                val info = r.getOrNull()
                if (info != null && info.code > BuildConfig.VERSION_CODE) {
                    updateInfo = info
                    refreshStatus()
                    say("Kemas kini baharu tersedia (" + info.tag + ")")
                }
            }
        }.start()
    }

    private fun updateScreen(): Screen = Screen({
        page("Kemas kini") {
            addV(lbl("Versi dipasang: " + BuildConfig.VERSION_NAME + " (build " + BuildConfig.VERSION_CODE + ")", 15f))
            val status = lbl(
                if (updateInfo != null) "Ada versi baharu: " + updateInfo!!.tag else "Tekan 'Semak kemas kini'.",
                14f, T.sub
            )
            addV(status)
            val install = btn("Muat turun dan pasang") { doInstall(status) }
            install.visibility = if (updateInfo != null) View.VISIBLE else View.GONE
            addV(btn("Semak kemas kini") { checkUpdate(status, install) })
            addV(install)
        }
    })

    private fun checkUpdate(status: TextView, install: View) {
        status.text = "Menyemak…"
        Thread {
            val r = runCatching { Updater.latest() }
            runOnUiThread {
                r.fold(
                    onSuccess = { info ->
                        if (info != null && info.code > BuildConfig.VERSION_CODE) {
                            updateInfo = info
                            status.text = "Ada versi baharu: " + info.tag
                            install.visibility = View.VISIBLE
                        } else {
                            updateInfo = null
                            status.text = "Sudah versi terkini."
                            install.visibility = View.GONE
                        }
                        refreshStatus()
                    },
                    onFailure = { e -> status.text = "Gagal semak: " + (e.message ?: "tiada internet?") }
                )
            }
        }.start()
    }

    private fun doInstall(status: TextView) {
        val info = updateInfo ?: return
        val have = downloaded
        if (have != null && have.exists()) {
            if (!Updater.install(this, have)) {
                status.text = "Benarkan 'pasang apl tidak diketahui' untuk Elena, kemudian tekan semula."
            }
            return
        }
        status.text = "Memuat turun 0%"
        Thread {
            try {
                val f = Updater.download(this, info.url) { p ->
                    runOnUiThread { status.text = "Memuat turun $p%" }
                }
                downloaded = f
                runOnUiThread {
                    status.text = "Siap. Membuka pemasang…"
                    if (!Updater.install(this, f)) {
                        status.text = "Benarkan 'pasang apl tidak diketahui' untuk Elena, kemudian tekan semula."
                    }
                }
            } catch (e: Exception) {
                runOnUiThread { status.text = "Gagal muat turun: " + (e.message ?: "ralat") }
            }
        }.start()
    }
}
