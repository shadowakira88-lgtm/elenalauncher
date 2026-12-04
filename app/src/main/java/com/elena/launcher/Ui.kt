package com.elena.launcher

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.TextView

object T {
    val bg = 0xFF0B1020.toInt()
    val card = 0xCC1A2236.toInt()
    val cardFocus = 0xFF2D4170.toInt()
    val accent = 0xFF4FD1C5.toInt()
    val text = 0xFFEAF0FF.toInt()
    val sub = 0xFFA9B6D8.toInt()
}

fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()

fun focusBg(ctx: Context, radiusDp: Int = 14): StateListDrawable {
    fun shape(fill: Int, strokeW: Int): GradientDrawable = GradientDrawable().apply {
        setColor(fill)
        cornerRadius = ctx.dp(radiusDp).toFloat()
        if (strokeW > 0) setStroke(ctx.dp(strokeW), T.accent)
    }
    return StateListDrawable().apply {
        addState(intArrayOf(android.R.attr.state_focused), shape(T.cardFocus, 3))
        addState(intArrayOf(android.R.attr.state_pressed), shape(T.cardFocus, 2))
        addState(intArrayOf(), shape(T.card, 0))
    }
}

fun makeLabel(ctx: Context, text: String, sp: Float, color: Int = T.text, bold: Boolean = false): TextView {
    val tv = TextView(ctx)
    tv.text = text
    tv.setTextColor(color)
    tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
    if (bold) tv.typeface = Typeface.DEFAULT_BOLD
    return tv
}

fun makeButton(ctx: Context, text: String, sp: Float = 15f, onClick: () -> Unit): TextView {
    val b = makeLabel(ctx, text, sp)
    b.gravity = Gravity.CENTER
    b.setPadding(ctx.dp(16), ctx.dp(10), ctx.dp(16), ctx.dp(10))
    b.background = focusBg(ctx, 12)
    b.isFocusable = true
    b.isClickable = true
    b.setOnClickListener { onClick() }
    return b
}

/** Besarkan sedikit paparan apabila difokus (untuk keypad / gamepad). */
fun View.zoomOnFocus(amount: Float = 1.05f) {
    val old = onFocusChangeListener
    setOnFocusChangeListener { v, f ->
        val s = if (f) amount else 1f
        v.animate().scaleX(s).scaleY(s).setDuration(120).start()
        old?.onFocusChange(v, f)
    }
}
