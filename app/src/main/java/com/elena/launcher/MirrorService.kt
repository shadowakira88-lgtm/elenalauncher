package com.elena.launcher

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.View
import android.view.WindowManager

/** Lapisan atas di sebelah KIRI skrin yang menyalin sebelah KANAN (untuk apl lain dalam split-screen). */
class MirrorView(ctx: Context, private val prefs: Prefs) : View(ctx) {
    @Volatile
    var frame: Bitmap? = null
    @Volatile
    var srcLeft = 0
    @Volatile
    var srcW = 1
    @Volatile
    var srcH = 1

    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val src = Rect()
    private val dst = RectF()

    override fun onDraw(c: Canvas) {
        c.drawColor(Color.BLACK)
        val bmp = frame ?: return
        val eyeW = width.toFloat()
        val eyeH = height.toFloat()
        val srcAspect = srcW.toFloat() / srcH.toFloat()
        var cw = eyeW
        var ch = cw / srcAspect
        if (ch > eyeH) {
            ch = eyeH
            cw = ch * srcAspect
        }
        val s = prefs.vrScale / 100f
        cw *= s * prefs.vrW / 100f
        ch *= s * prefs.vrH / 100f
        val cx = eyeW / 2f + prefs.vrIpd + prefs.vrX
        val cy = eyeH / 2f + prefs.vrY
        dst.set(cx - cw / 2f, cy - ch / 2f, cx + cw / 2f, cy + ch / 2f)
        src.set(srcLeft, 0, srcLeft + srcW, srcH)
        c.drawBitmap(bmp, src, dst, paint)
    }
}

class MirrorService : Service() {
    companion object {
        @Volatile
        var running = false
        const val ACTION_STOP = "com.elena.launcher.STOP_MIRROR"
        private const val CHANNEL = "mirror"

        fun start(ctx: Context, code: Int, data: Intent) {
            val i = Intent(ctx, MirrorService::class.java)
                .putExtra("code", code)
                .putExtra("data", data)
            ctx.startForegroundService(i)
        }

        fun stop(ctx: Context) {
            ctx.stopService(Intent(ctx, MirrorService::class.java))
        }
    }

    private val main = Handler(Looper.getMainLooper())
    private var thread: HandlerThread? = null
    private var projection: MediaProjection? = null
    private var display: VirtualDisplay? = null
    private var reader: ImageReader? = null
    private var overlay: MirrorView? = null
    private var wm: WindowManager? = null
    private var bmp: Bitmap? = null

    override fun onBind(intent: Intent?): IBinder? = null

    @Suppress("DEPRECATION")
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null || intent.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (running) return START_NOT_STICKY

        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "VR Mirror", NotificationManager.IMPORTANCE_LOW)
        )
        val stopPi = PendingIntent.getService(
            this, 0,
            Intent(this, MirrorService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notif = Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setContentTitle("VR Mirror active")
            .setContentText("The left side mirrors the right side")
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop", stopPi)
            .build()
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(1, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(1, notif)
        }

        val code = intent.getIntExtra("code", 0)
        val data = intent.getParcelableExtra<Intent>("data")
        if (data == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        try {
            begin(code, data)
            running = true
        } catch (e: Exception) {
            stopSelf()
        }
        return START_NOT_STICKY
    }

    @Suppress("DEPRECATION")
    private fun begin(code: Int, data: Intent) {
        val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val proj = mpm.getMediaProjection(code, data)
        projection = proj
        val t = HandlerThread("elena-mirror")
        t.start()
        thread = t
        val h = Handler(t.looper)
        proj.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() {
                main.post { stopSelf() }
            }
        }, h)

        val windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        wm = windowManager
        val dm = DisplayMetrics()
        windowManager.defaultDisplay.getRealMetrics(dm)
        val fullW = dm.widthPixels
        val fullH = dm.heightPixels
        val quality = 0.75f
        val capW = (fullW * quality).toInt()
        val capH = (fullH * quality).toInt()

        val view = MirrorView(this, Prefs.get(this))
        overlay = view
        val lp = WindowManager.LayoutParams(
            fullW / 2, fullH,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.OPAQUE
        )
        lp.gravity = Gravity.TOP or Gravity.START
        windowManager.addView(view, lp)

        val ir = ImageReader.newInstance(capW, capH, PixelFormat.RGBA_8888, 2)
        reader = ir
        ir.setOnImageAvailableListener({ r ->
            val img = r.acquireLatestImage()
            if (img != null) {
                try {
                    val plane = img.planes[0]
                    val bw = plane.rowStride / plane.pixelStride
                    var b = bmp
                    if (b == null || b.width != bw || b.height != capH) {
                        b = Bitmap.createBitmap(bw, capH, Bitmap.Config.ARGB_8888)
                        bmp = b
                    }
                    b!!.copyPixelsFromBuffer(plane.buffer)
                    view.srcLeft = capW / 2
                    view.srcW = capW - capW / 2
                    view.srcH = capH
                    view.frame = b
                    view.postInvalidate()
                } finally {
                    img.close()
                }
            }
        }, h)

        display = proj.createVirtualDisplay(
            "elena-mirror", capW, capH, dm.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            ir.surface, null, h
        )
    }

    override fun onDestroy() {
        running = false
        try { display?.release() } catch (e: Exception) { }
        try { reader?.close() } catch (e: Exception) { }
        try { projection?.stop() } catch (e: Exception) { }
        try { overlay?.let { wm?.removeView(it) } } catch (e: Exception) { }
        thread?.quitSafely()
        display = null
        reader = null
        projection = null
        overlay = null
        super.onDestroy()
    }
}
