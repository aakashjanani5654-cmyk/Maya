package com.kakashi.jarvis
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.view.View
import android.view.animation.LinearInterpolator

/** Rotating reference-style HUD ring used as the floating badge and top bar icon. */
class ReactorView(c: Context, private val withText: Boolean = false) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.MONOSPACE; textAlign = Paint.Align.CENTER; color = Color.WHITE; isFakeBoldText = true }
    private var a = 0f
    private val an = ValueAnimator.ofFloat(0f, 360f).apply {
        duration = 6000; repeatCount = -1; interpolator = LinearInterpolator()
        addUpdateListener { a = it.animatedValue as Float; invalidate() }
    }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); an.start() }
    override fun onDetachedFromWindow() { an.cancel(); super.onDetachedFromWindow() }
    override fun onDraw(c: Canvas) {
        val cx = width / 2f; val cy = height / 2f; val r = minOf(cx, cy) * 0.95f
        Hud.draw(c, p, cx, cy, r, 1f, a)
        if (withText) { tp.textSize = r * 0.12f; tp.letterSpacing = 0.1f; c.drawText("M.A.Y.A", cx, cy + r * 0.04f, tp) }
        else { p.style = Paint.Style.FILL; p.color = Hud.CY; p.alpha = (110 + 100 * Math.sin(Math.toRadians(a * 2.0))).toInt(); c.drawCircle(cx, cy, r * 0.16f, p); p.style = Paint.Style.STROKE }
    }
}
