package com.kakashi.jarvis
import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.os.*
import android.graphics.Bitmap
import android.util.Base64
import android.view.accessibility.*

class JarvisA11y : AccessibilityService() {
    companion object { var inst: JarvisA11y? = null }
    override fun onServiceConnected() { inst = this }
    override fun onAccessibilityEvent(e: AccessibilityEvent?) {}
    override fun onInterrupt() {}
    override fun onDestroy() { inst = null; super.onDestroy() }
    fun click(t: String): Boolean {
        val r = rootInActiveWindow ?: return false
        for (n in r.findAccessibilityNodeInfosByText(t)) {
            var x: AccessibilityNodeInfo? = n
            while (x != null) { if (x.isClickable) { x.performAction(AccessibilityNodeInfo.ACTION_CLICK); return true }; x = x.parent }
        }
        return false
    }
    fun retry(t: String, ok: () -> Unit = {}, fail: () -> Unit = {}) {
        val h = Handler(Looper.getMainLooper())
        fun go(i: Int) { if (click(t)) ok() else if (i >= 8) fail() else h.postDelayed({ go(i + 1) }, 700) }
        h.postDelayed({ go(0) }, 1200)
    }
    fun type(t: String): Boolean {
        val f = rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return false
        val b = Bundle(); b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, t)
        return f.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, b)
    }
    private fun findScroll(n: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (n == null) return null
        if (n.isScrollable) return n
        for (i in 0 until n.childCount) findScroll(n.getChild(i))?.let { return it }
        return null
    }
    /** Screenshot as JPEG bytes. scale=2 halves the size (for AI), scale=1 keeps full size (for sharing). */
    fun shotBytes(scale: Int, q: Int, cb: (ByteArray?) -> Unit) {
        if (Build.VERSION.SDK_INT < 30) { cb(null); return }
        takeScreenshot(android.view.Display.DEFAULT_DISPLAY, mainExecutor, object : AccessibilityService.TakeScreenshotCallback {
            override fun onSuccess(r: AccessibilityService.ScreenshotResult) {
                val bm = Bitmap.wrapHardwareBuffer(r.hardwareBuffer, r.colorSpace)?.copy(Bitmap.Config.ARGB_8888, false)
                r.hardwareBuffer.close()
                if (bm == null) { cb(null); return }
                val bo = java.io.ByteArrayOutputStream()
                val out = if (scale > 1) Bitmap.createScaledBitmap(bm, bm.width / scale, bm.height / scale, true) else bm
                out.compress(Bitmap.CompressFormat.JPEG, q, bo)
                cb(bo.toByteArray())
            }
            override fun onFailure(e: Int) { cb(null) }
        })
    }
    fun shot(cb: (String?) -> Unit) = shotBytes(2, 70) { b -> cb(if (b == null) null else Base64.encodeToString(b, Base64.NO_WRAP)) }

    /** Double tap at a screen fraction (YouTube: double tap right/left = +/-10 sec). */
    fun doubleTap(xf: Float, yf: Float): Boolean {
        val dm = resources.displayMetrics
        val p = Path().apply { moveTo(dm.widthPixels * xf, dm.heightPixels * yf) }
        val g = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(p, 0, 40))
            .addStroke(GestureDescription.StrokeDescription(p, 140, 40)).build()
        return dispatchGesture(g, null, null)
    }

    fun clickAny(labels: List<String>): Boolean { for (l in labels) if (click(l)) return true; return false }

    private fun findSwitch(n: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (n == null) return null
        if (n.isCheckable) return n
        for (i in 0 until n.childCount) findSwitch(n.getChild(i))?.let { return it }
        return null
    }

    /** 0 = not found, 1 = toggled to wanted state, 2 = was already in wanted state */
    fun toggle(labels: List<String>, on: Boolean): Int {
        val r = rootInActiveWindow ?: return 0
        for (l in labels) for (n in r.findAccessibilityNodeInfosByText(l)) {
            var x: AccessibilityNodeInfo? = n; var depth = 0
            while (x != null && depth < 4) {
                val s = findSwitch(x)
                if (s != null) {
                    if (s.isChecked == on) return 2
                    var c: AccessibilityNodeInfo? = s
                    while (c != null) { if (c.isClickable) { c.performAction(AccessibilityNodeInfo.ACTION_CLICK); return 1 }; c = c.parent }
                    return 0
                }
                x = x.parent; depth++
            }
        }
        return 0
    }

    /** Opens/walks through settings pages (nav labels) until a switch with one of `labels` is found, then sets it. */
    fun flow(labels: List<String>, nav: List<String>, on: Boolean, done: (Int) -> Unit) {
        val h = Handler(Looper.getMainLooper())
        fun step(i: Int) {
            val r = toggle(labels, on)
            if (r != 0) { done(r); return }
            if (i >= 18) { done(0); return }
            if ((nav.isNotEmpty() && clickAny(labels)) || clickAny(nav)) { } else scroll(true)
            h.postDelayed({ step(i + 1) }, 900)
        }
        h.postDelayed({ step(0) }, 1500)
    }


    /** Collects visible labels for spoken screen reading. It does not capture passwords or hidden fields. */
    fun readVisibleText(maxChars: Int = 2200): String {
        val root = rootInActiveWindow ?: return ""
        val found = LinkedHashSet<String>()
        fun walk(n: AccessibilityNodeInfo?) {
            if (n == null || found.sumOf { it.length } >= maxChars) return
            val label = (n.text?.toString() ?: "").trim()
            val desc = (n.contentDescription?.toString() ?: "").trim()
            if (label.isNotBlank() && label.length < 300) found.add(label)
            if (desc.isNotBlank() && desc.length < 300) found.add(desc)
            for (i in 0 until n.childCount) walk(n.getChild(i))
        }
        walk(root)
        return found.joinToString(". ").take(maxChars)
    }

    fun global(action: Int): Boolean = performGlobalAction(action)

    fun scroll(down: Boolean) {
        findScroll(rootInActiveWindow)?.performAction(if (down) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)
    }
}
