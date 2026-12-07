package com.kakashi.jarvis
import android.animation.*
import android.content.Context
import android.graphics.*
import android.net.Uri
import android.view.*
import android.view.animation.LinearInterpolator
import android.widget.*
import java.io.File

object Logo {
    fun file(c: Context) = File(c.filesDir, "logo.png")
    fun bitmap(c: Context): Bitmap? = try { if (file(c).exists()) BitmapFactory.decodeFile(file(c).path) else null } catch (e: Exception) { null }
    fun save(c: Context, uri: Uri): Boolean {
        return try {
            val src = c.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) } ?: return false
            val k = 256f / maxOf(src.width, src.height)
            val bm = if (k < 1f) Bitmap.createScaledBitmap(src, (src.width * k).toInt(), (src.height * k).toInt(), true) else src
            file(c).outputStream().use { bm.compress(Bitmap.CompressFormat.PNG, 100, it) }
            true
        } catch (e: Exception) { false }
    }
}

object Fx {
    /** Ring HUD badge (+ user's logo in the centre if uploaded). */
    fun badge(c: Context, px: Int): View {
        val f = FrameLayout(c)
        val bm = Logo.bitmap(c)
        f.addView(ReactorView(c, false), FrameLayout.LayoutParams(px, px))
        if (bm != null) {
            val iv = ImageView(c); iv.setImageBitmap(bm); iv.scaleType = ImageView.ScaleType.CENTER_CROP
            val s = (px * 0.42f).toInt()
            f.addView(iv, FrameLayout.LayoutParams(s, s, Gravity.CENTER))
            val an = ObjectAnimator.ofFloat(iv, "alpha", 0.65f, 1f).apply { duration = 900; repeatCount = ValueAnimator.INFINITE; repeatMode = ValueAnimator.REVERSE }
            f.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) { an.start() }
                override fun onViewDetachedFromWindow(v: View) { an.cancel() }
            })
        }
        return f
    }
}

object Hud {
    val CY = Color.parseColor("#4FE3FF"); val LB = Color.parseColor("#5FC8F0"); val YE = Color.parseColor("#FFC83D")
    /** M.A.Y.A reference ring: thin outer ring, tick ring, segmented blue band, white inner ring, yellow arc. a = alpha 0..1, k = rotation degrees. */
    fun draw(c: Canvas, p: Paint, cx: Float, cy: Float, r: Float, a: Float, k: Float) {
        p.shader = null; p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.BUTT
        val o = RectF(cx - r, cy - r, cx + r, cy + r)
        p.color = CY; p.strokeWidth = r * 0.025f; p.alpha = (230 * a).toInt()
        c.save(); c.rotate(k * 0.3f, cx, cy)
        c.drawArc(o, 0f, 110f, false, p); c.drawArc(o, 125f, 70f, false, p); c.drawArc(o, 210f, 140f, false, p)
        c.restore()
        p.strokeWidth = r * 0.008f; p.alpha = (170 * a).toInt()
        c.save(); c.rotate(-k * 0.2f, cx, cy)
        for (i in 0 until 90) { c.drawLine(cx, cy - r * 0.94f, cx, cy - r * (if (i % 5 == 0) 0.85f else 0.89f), p); c.rotate(4f, cx, cy) }
        c.restore()
        p.color = LB; p.strokeWidth = r * 0.15f; p.alpha = (150 * a).toInt()
        val b = RectF(cx - r * 0.72f, cy - r * 0.72f, cx + r * 0.72f, cy + r * 0.72f)
        c.save(); c.rotate(-k * 0.6f, cx, cy)
        for (i in 0 until 11) c.drawArc(b, i * 27f, 24f, false, p)
        c.restore()
        p.color = Color.WHITE; p.strokeWidth = r * 0.03f; p.alpha = (220 * a).toInt(); c.drawCircle(cx, cy, r * 0.5f, p)
        p.strokeWidth = r * 0.012f; p.alpha = (140 * a).toInt(); c.drawCircle(cx, cy, r * 0.56f, p)
        p.color = YE; p.strokeWidth = r * 0.03f; p.alpha = (255 * a).toInt()
        val y = RectF(cx - r * 0.62f, cy - r * 0.62f, cx + r * 0.62f, cy + r * 0.62f)
        c.save(); c.rotate(k * 1.4f, cx, cy); c.drawArc(y, 0f, 55f, false, p)
        p.style = Paint.Style.FILL; for (i in 0 until 3) c.drawCircle(cx + r * 0.62f * Math.cos(Math.toRadians(70.0 + i * 9.0)).toFloat(), cy + r * 0.62f * Math.sin(Math.toRadians(70.0 + i * 9.0)).toFloat(), r * 0.018f, p)
        c.restore()
        p.style = Paint.Style.STROKE; p.color = CY
    }
}

/** Mic-reactive wave bars shown under the badge while Jarvis listens / speaks. */
class WaveView(c: Context) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Hud.CY; strokeCap = Paint.Cap.ROUND }
    private var ph = 0f; private var lv = 0f
    private val an = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 1200; repeatCount = ValueAnimator.INFINITE; interpolator = LinearInterpolator()
        addUpdateListener { ph = it.animatedValue as Float; lv = lv * 0.7f + Hook.level * 0.3f; invalidate() }
    }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); an.start() }
    override fun onDetachedFromWindow() { an.cancel(); super.onDetachedFromWindow() }
    override fun onDraw(c: Canvas) {
        val n = 25; val w = width.toFloat(); val h = height.toFloat(); val step = w / n
        p.strokeWidth = step * 0.5f
        for (i in 0 until n) {
            val wv = 0.45f + 0.55f * Math.abs(Math.sin(ph * 6.283 + i * 0.6)).toFloat()
            val mid = 1f - Math.abs(i - n / 2) / (n * 0.9f)
            val bh = (h * (0.10f + 0.90f * lv) * wv * mid).coerceAtLeast(3f)
            p.alpha = (90 + 165 * lv).toInt().coerceAtMost(255)
            val x = step * (i + 0.5f)
            c.drawLine(x, h / 2 - bh / 2, x, h / 2 + bh / 2, p)
        }
    }
}

/** Animated dark HUD background: faint grid, drifting particles, slow scan line. */
class HudBackground(c: Context) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rnd = java.util.Random(7)
    private val n = 36
    private val px = FloatArray(n) { rnd.nextFloat() }
    private val py = FloatArray(n) { rnd.nextFloat() }
    private val sp = IntArray(n) { 1 + rnd.nextInt(3) }
    private val pr = FloatArray(n) { 1.2f + rnd.nextFloat() * 2.2f }
    private var ph = 0f
    private val an = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 12000; repeatCount = ValueAnimator.INFINITE; interpolator = LinearInterpolator()
        addUpdateListener { ph = it.animatedValue as Float; invalidate() }
    }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); an.start() }
    override fun onDetachedFromWindow() { an.cancel(); super.onDetachedFromWindow() }
    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        c.drawColor(Color.parseColor("#05080C"))
        p.style = Paint.Style.STROKE; p.strokeWidth = 1f; p.color = Color.parseColor("#4FE3FF"); p.alpha = 14
        val g = resources.displayMetrics.density * 48f
        var x = 0f; while (x < w) { c.drawLine(x, 0f, x, h, p); x += g }
        var y = 0f; while (y < h) { c.drawLine(0f, y, w, y, p); y += g }
        p.alpha = 45; p.strokeWidth = 2f
        val sy = ph * h; c.drawLine(0f, sy, w, sy, p)
        p.style = Paint.Style.FILL; p.alpha = 90
        for (i in 0 until n) {
            val yy = (((py[i] - ph * sp[i]) % 1f) + 1f) % 1f
            c.drawCircle(px[i] * w, yy * h, pr[i], p)
        }
    }
}

/** Full-screen boot intro based on the M.A.Y.A ring reference. Tap to skip. */
class IntroView(c: Context, private val onDone: () -> Unit) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.MONOSPACE; textAlign = Paint.Align.CENTER }
    private var t = 0f
    private var finished = false
    private var cx = 0f; private var cy = 0f; private var r = 0f
    private var glow: Shader? = null
    private val lines = listOf("INITIALIZING CORE SYSTEMS...", "VOICE MODULE ........ ONLINE", "AI LINK .............. READY", "WELCOME BACK, BOSS")
    private val anim = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 5200; interpolator = LinearInterpolator()
        addUpdateListener { t = it.animatedValue as Float; invalidate() }
        addListener(object : AnimatorListenerAdapter() { override fun onAnimationEnd(a: Animator) { finish() } })
    }
    private fun finish() { if (!finished) { finished = true; onDone() } }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); anim.start() }
    override fun onDetachedFromWindow() { anim.removeAllListeners(); anim.cancel(); super.onDetachedFromWindow() }
    override fun onTouchEvent(e: MotionEvent): Boolean { if (e.action == MotionEvent.ACTION_DOWN) anim.cancel(); return true }
    private fun seg(v: Float, a: Float, b: Float) = ((v - a) / (b - a)).coerceIn(0f, 1f)
    private fun ease(x: Float) = x * x * (3f - 2f * x)
    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        cx = w / 2f; cy = h * 0.40f; r = minOf(w * 0.42f, h * 0.26f)
        glow = RadialGradient(cx, cy, r * 1.7f, Color.argb(110, 79, 227, 255), Color.TRANSPARENT, Shader.TileMode.CLAMP)
    }
    override fun onDraw(c: Canvas) {
        if (r <= 0f) return
        val w = width.toFloat(); val h = height.toFloat()
        c.drawColor(Color.BLACK)
        p.shader = null; p.style = Paint.Style.STROKE; p.strokeWidth = 1f; p.color = Hud.CY; p.alpha = (ease(seg(t, 0f, .25f)) * 30).toInt()
        var g = 0f; while (g < w) { c.drawLine(g, 0f, g, h, p); g += w / 10f }
        g = 0f; while (g < h) { c.drawLine(0f, g, w, g, p); g += w / 10f }
        val a = ease(seg(t, 0f, .3f))
        p.style = Paint.Style.FILL; p.shader = glow; p.alpha = (a * 255).toInt(); c.drawCircle(cx, cy, r * 1.7f, p); p.shader = null
        Hud.draw(c, p, cx, cy, r * (0.6f + 0.4f * a), a, ease(t) * 720f)
        val ta = seg(t, .3f, .45f)
        if (ta > 0f) {
            tp.color = Color.WHITE; tp.alpha = (255 * ta).toInt(); tp.isFakeBoldText = true
            tp.textSize = r * 0.12f; tp.letterSpacing = 0.1f; tp.setShadowLayer(14f, 0f, 0f, Hud.CY)
            c.drawText("M.A.Y.A", cx, cy + r * 0.04f, tp)
            tp.clearShadowLayer(); tp.isFakeBoldText = false; tp.letterSpacing = 0.05f; tp.textSize = r * 0.085f
            for (i in lines.indices) {
                val pr = seg(t, .45f + i * .08f, .53f + i * .08f)
                if (pr <= 0f) continue
                val s = lines[i]; val k = (s.length * pr).toInt()
                tp.color = if (i == lines.size - 1) Hud.YE else Hud.CY; tp.alpha = 220
                c.drawText(s.substring(0, k), cx, cy + r * 1.3f + r * 0.17f * i, tp)
            }
        }
        val by = h * 0.93f; val bw = w * 0.6f
        p.style = Paint.Style.STROKE; p.strokeWidth = 2f; p.color = Hud.CY; p.alpha = 120
        c.drawRect(cx - bw / 2, by, cx + bw / 2, by + 10f, p)
        p.style = Paint.Style.FILL; p.alpha = 230; c.drawRect(cx - bw / 2, by, cx - bw / 2 + bw * t, by + 10f, p)
        tp.color = Color.LTGRAY; tp.alpha = 90; tp.textSize = r * 0.07f; tp.letterSpacing = 0.1f
        c.drawText("TAP TO SKIP", cx, by + 40f, tp)
    }
}
