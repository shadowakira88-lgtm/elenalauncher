package com.elena.launcher

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup

object VrMath {
    val NAMES = arrayOf("Penuh", "16:9", "4:3", "1:1")
    private val RATIOS = floatArrayOf(0f, 16f / 9f, 4f / 3f, 1f)

    /** Saiz kandungan (lebar, tinggi) dalam satu mata. */
    fun contentSize(eyeW: Float, eyeH: Float, scalePct: Int, aspectIdx: Int): FloatArray {
        var cw = eyeW
        var ch = eyeH
        val r = RATIOS[aspectIdx.coerceIn(0, RATIOS.size - 1)]
        if (r > 0f) {
            ch = cw / r
            if (ch > eyeH) {
                ch = eyeH
                cw = ch * r
            }
        }
        val s = scalePct / 100f
        return floatArrayOf(cw * s, ch * s)
    }
}

/**
 * Bekas untuk seluruh UI. Mod biasa: kandungan memenuhi skrin.
 * Mod VR: skrin dibelah dua. Kanan = UI sebenar (boleh disentuh / keypad),
 * kiri = salinan (mirror) sebelah kanan.
 */
class VrLayout(ctx: Context) : ViewGroup(ctx) {
    private var vr = false
    private var scalePct = 90
    private var ipd = 0
    private var yOff = 0
    private var aspect = 0
    private val leftR = Rect()
    private val rightR = Rect()
    private var touchLeft = false

    init {
        setWillNotDraw(false)
        setBackgroundColor(Color.BLACK)
    }

    fun configure(vr: Boolean, scale: Int, ipd: Int, y: Int, aspect: Int) {
        this.vr = vr
        this.scalePct = scale
        this.ipd = ipd
        this.yOff = y
        this.aspect = aspect
        requestLayout()
        invalidate()
    }

    private fun computeRects(w: Int, h: Int) {
        val eyeW = w / 2f
        val sz = VrMath.contentSize(eyeW, h.toFloat(), scalePct, aspect)
        val cw = sz[0].toInt().coerceAtLeast(1)
        val ch = sz[1].toInt().coerceAtLeast(1)
        val cy = h / 2 + yOff
        val lcx = (eyeW / 2f + ipd).toInt()
        val rcx = (eyeW + eyeW / 2f - ipd).toInt()
        leftR.set(lcx - cw / 2, cy - ch / 2, lcx - cw / 2 + cw, cy - ch / 2 + ch)
        rightR.set(rcx - cw / 2, cy - ch / 2, rcx - cw / 2 + cw, cy - ch / 2 + ch)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec)
        setMeasuredDimension(w, h)
        val c = getChildAt(0) ?: return
        computeRects(w, h)
        if (vr) {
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
        if (vr) {
            computeRects(measuredWidth, measuredHeight)
            c.layout(rightR.left, rightR.top, rightR.right, rightR.bottom)
        } else {
            c.layout(0, 0, measuredWidth, measuredHeight)
        }
    }

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        if (!vr) return
        val c: View = getChildAt(0) ?: return
        canvas.save()
        canvas.clipRect(0, 0, width / 2, height)
        canvas.translate(leftR.left.toFloat(), leftR.top.toFloat())
        canvas.clipRect(0, 0, c.width, c.height)
        c.draw(canvas)
        canvas.restore()
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (!vr) return super.dispatchTouchEvent(ev)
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
