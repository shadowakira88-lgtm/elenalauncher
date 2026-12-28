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
    val bg = 0xFF0F0F10.toInt()
    val card = 0xCC19191B.toInt()
    val cardFocus = 0xFF232325.toInt()
    val hair = 0x14EDEDED
    val accent = 0xFFF2B552.toInt()
    val text = 0xFFEDEDED.toInt()
    val sub = 0xFFA1A1A6.toInt()
    val muted = 0xFF85858B.toInt()
}

object Fonts {
    var regular: Typeface = Typeface.DEFAULT
    var medium: Typeface = Typeface.DEFAULT_BOLD
    fun init(ctx: Context) {
        regular = androidx.core.content.res.ResourcesCompat.getFont(ctx, R.font.inter_regular) ?: Typeface.DEFAULT
        medium = androidx.core.content.res.ResourcesCompat.getFont(ctx, R.font.inter_medium) ?: Typeface.DEFAULT_BOLD
    }
}

fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()

/** quiet = no fill or outline until focused (app tiles). */
fun focusBg(ctx: Context, radiusDp: Int = 12, quiet: Boolean = false, raised: Boolean = false): StateListDrawable {
    fun shape(fill: Int, strokeW: Int, stroke: Int): GradientDrawable = GradientDrawable().apply {
        setColor(fill)
        cornerRadius = ctx.dp(radiusDp).toFloat()
        if (strokeW > 0) setStroke(strokeW, stroke)
    }
    val idle = when {
        quiet -> shape(0x00000000, 0, 0)
        raised -> shape(T.cardFocus, 1, T.hair)
        else -> shape(T.card, 1, T.hair)
    }
    return StateListDrawable().apply {
        addState(intArrayOf(android.R.attr.state_focused), shape(T.cardFocus, ctx.dp(2), T.accent))
        addState(intArrayOf(android.R.attr.state_pressed), shape(T.cardFocus, 1, T.hair))
        addState(intArrayOf(), idle)
    }
}

fun makeLabel(ctx: Context, text: String, sp: Float, color: Int = T.text, bold: Boolean = false): TextView {
    val tv = TextView(ctx)
    tv.text = text
    tv.setTextColor(color)
    tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
    tv.typeface = if (bold) Fonts.medium else Fonts.regular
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

fun tintedIcon(ctx: Context, res: Int, sizeDp: Int, color: Int): android.graphics.drawable.Drawable {
    val d = androidx.core.content.ContextCompat.getDrawable(ctx, res)!!.mutate()
    d.setBounds(0, 0, ctx.dp(sizeDp), ctx.dp(sizeDp))
    androidx.core.graphics.drawable.DrawableCompat.setTint(d, color)
    return d
}

fun dotDrawable(ctx: Context, sizeDp: Int, color: Int): android.graphics.drawable.Drawable =
    GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(color)
        setSize(ctx.dp(sizeDp), ctx.dp(sizeDp))
        setBounds(0, 0, ctx.dp(sizeDp), ctx.dp(sizeDp))
    }

/** Besarkan sedikit paparan apabila difokus (untuk keypad / gamepad). */
fun View.zoomOnFocus(amount: Float = 1.03f) {
    val old = onFocusChangeListener
    setOnFocusChangeListener { v, f ->
        val s = if (f) amount else 1f
        v.animate().scaleX(s).scaleY(s).setDuration(120).start()
        old?.onFocusChange(v, f)
    }
}
