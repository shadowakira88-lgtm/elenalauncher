package com.elena.launcher

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup

/**
 * VR calibration, the same set and the same meaning as in the other Elena apps
 * (ElenaKodi, Shadow Explorer): eye distance, vertical / horizontal shift, UI size, system zoom,
 * view resize (both / one side), per-eye vertical and horizontal.
 */
class VrCfg(
    val on: Boolean,
    val sep: Int,
    val v: Int,
    val h: Int,
    val ui: Int,
    val sys: Int,
    val boxW: Int,
    val cutL: Int,
    val cutR: Int,
    val boxH: Int,
    val cutT: Int,
    val cutB: Int,
    val lx: Int,
    val ly: Int,
    val rx: Int,
    val ry: Int,
    val ratio: Int,
    val guide: Boolean
)

object VrMath {
    val NAMES = arrayOf(
        "Fill eye", "Portrait 9:16", "Portrait 3:4", "Square 1:1", "Landscape 4:3", "Landscape 16:9"
    )
    private val RATIOS = floatArrayOf(0f, 9f / 16f, 3f / 4f, 1f, 4f / 3f, 16f / 9f)

    fun ratioOf(idx: Int): Float = RATIOS[idx.coerceIn(0, RATIOS.size - 1)]

    private fun offX(c: VrCfg, eye: Int): Float =
        if (eye == 0) (c.sep + c.h + c.lx).toFloat() else (-c.sep + c.h + c.rx).toFloat()

    private fun offY(c: VrCfg, eye: Int): Float = (c.v + (if (eye == 0) c.ly else c.ry)).toFloat()

    /** Frame (visible window) of one eye, in screen pixels, with the per-eye calibration applied. */
    fun frame(eyeW: Float, eyeH: Float, c: VrCfg, eye: Int): RectF {
        val bw = c.boxW / 100f
        val bh = c.boxH / 100f
        var l = (1f - bw) / 2f + c.cutL / 100f
        var r = (1f + bw) / 2f - c.cutR / 100f
        var t = (1f - bh) / 2f + c.cutT / 100f
        var b = (1f + bh) / 2f - c.cutB / 100f
        if (r - l < 0.2f) { val m = (l + r) / 2f; l = m - 0.1f; r = m + 0.1f }
        if (b - t < 0.2f) { val m = (t + b) / 2f; t = m - 0.1f; b = m + 0.1f }
        val ox = offX(c, eye)
        val oy = offY(c, eye)
        return RectF(eye * eyeW + l * eyeW + ox, t * eyeH + oy, eye * eyeW + r * eyeW + ox, b * eyeH + oy)
    }

    /**
     * Where the content sits inside one eye: it fits [aspect] (0 = fill) in the frame, then UI size
     * x system zoom is applied around the middle of the frame.
     */
    fun content(eyeW: Float, eyeH: Float, c: VrCfg, eye: Int, aspect: Float): RectF {
        val f = frame(eyeW, eyeH, c, eye)
        var cw = f.width()
        var ch = f.height()
        if (aspect > 0f) {
            ch = cw / aspect
            if (ch > f.height()) {
                ch = f.height()
                cw = ch * aspect
            }
        }
        val s = c.ui * c.sys / 10000f
        cw = (cw * s).coerceIn(1f, eyeW)
        ch = (ch * s).coerceIn(1f, eyeH)
        val cx = f.centerX()
        val cy = f.centerY()
        return RectF(cx - cw / 2f, cy - ch / 2f, cx + cw / 2f, cy + ch / 2f)
    }
}

/**
 * Bekas untuk seluruh UI. Mod biasa: kandungan memenuhi skrin.
 * Mod VR: skrin dibelah dua. Kanan = UI sebenar (boleh disentuh / keypad),
 * kiri = salinan (mirror) sebelah kanan.
 */
class VrLayout(ctx: Context) : ViewGroup(ctx) {
    private var cfg = VrCfg(false, 0, 0, 0, 90, 100, 100, 0, 0, 100, 0, 0, 0, 0, 0, 0, 2, false)
    private val leftR = Rect()
    private val rightR = Rect()
    private val leftF = RectF()
    private val rightF = RectF()
    private var touchLeft = false
    private val guidePaint = Paint().apply {
        style = Paint.Style.STROKE
        color = Color.YELLOW
        isAntiAlias = true
    }

    init {
        setWillNotDraw(false)
        setBackgroundColor(Color.BLACK)
    }

    fun configure(c: VrCfg) {
        cfg = c
        requestLayout()
        invalidate()
    }

    private fun computeRects(w: Int, h: Int) {
        val eyeW = w / 2f
        val ratio = VrMath.ratioOf(cfg.ratio)
        val l = VrMath.content(eyeW, h.toFloat(), cfg, 0, ratio)
        val r = VrMath.content(eyeW, h.toFloat(), cfg, 1, ratio)
        leftR.set(l.left.toInt(), l.top.toInt(), l.left.toInt() + l.width().toInt().coerceAtLeast(1), l.top.toInt() + l.height().toInt().coerceAtLeast(1))
        rightR.set(r.left.toInt(), r.top.toInt(), r.left.toInt() + r.width().toInt().coerceAtLeast(1), r.top.toInt() + r.height().toInt().coerceAtLeast(1))
        leftF.set(VrMath.frame(eyeW, h.toFloat(), cfg, 0))
        rightF.set(VrMath.frame(eyeW, h.toFloat(), cfg, 1))
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec)
        setMeasuredDimension(w, h)
        val c = getChildAt(0) ?: return
        computeRects(w, h)
        if (cfg.on) {
            c.measure(
                MeasureSpec.makeMeasureSpec(rightR.width(), MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(rightR.height(), MeasureSpec.EXACTLY)
            )
        } else {
            c.measure(
                MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY)
            )
        }
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val c = getChildAt(0) ?: return
        if (cfg.on) {
            computeRects(measuredWidth, measuredHeight)
            c.layout(rightR.left, rightR.top, rightR.right, rightR.bottom)
        } else {
            c.layout(0, 0, measuredWidth, measuredHeight)
        }
    }

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        if (!cfg.on) return
        val c: View = getChildAt(0) ?: return
        canvas.save()
        canvas.clipRect(0, 0, width / 2, height)
        canvas.translate(leftR.left.toFloat(), leftR.top.toFloat())
        canvas.clipRect(0, 0, c.width, c.height)
        c.draw(canvas)
        canvas.restore()
        if (cfg.guide) drawGuide(canvas)
    }

    /** Outline of the frame of each eye (+ a centre cross) to match against the goggles' lens frame. */
    private fun drawGuide(canvas: Canvas) {
        val d = resources.displayMetrics.density
        guidePaint.strokeWidth = 2f * d
        for (eye in 0..1) {
            val f = if (eye == 0) leftF else rightF
            canvas.save()
            canvas.clipRect(eye * width / 2f, 0f, (eye + 1) * width / 2f, height.toFloat())
            canvas.drawRect(f, guidePaint)
            canvas.drawLine(f.centerX() - 12f * d, f.centerY(), f.centerX() + 12f * d, f.centerY(), guidePaint)
            canvas.drawLine(f.centerX(), f.centerY() - 12f * d, f.centerX(), f.centerY() + 12f * d, guidePaint)
            canvas.restore()
        }
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (!cfg.on) return super.dispatchTouchEvent(ev)
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) touchLeft = ev.x < width / 2f
        if (!touchLeft) return super.dispatchTouchEvent(ev)
        // Sentuhan di mata kiri dipetakan ke kandungan sebenar (kanan).
        val e = MotionEvent.obtain(ev)
        e.offsetLocation((rightR.left - leftR.left).toFloat(), (rightR.top - leftR.top).toFloat())
        val res = super.dispatchTouchEvent(e)
        e.recycle()
        return res
    }
}
