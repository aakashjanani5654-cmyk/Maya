package com.kakashi.jarvis
import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.*
import android.provider.*
import android.util.Base64
import android.view.Gravity
import android.view.View
import android.widget.*
import java.net.URL
import java.net.URLEncoder

class MainActivity : Activity() {
    private val sp by lazy { getSharedPreferences("p", 0) }
    private var file: Triple<ByteArray, String, String>? = null
    private lateinit var chat: LinearLayout
    private lateinit var scroll: ScrollView
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private val cyan = Color.parseColor("#4FE3FF")

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        window.statusBarColor = Color.BLACK; window.navigationBarColor = Color.BLACK
        setContentView(IntroView(this) { ui() })
    }

    private fun btn(s: String, a: () -> Unit) = Button(this).apply {
        text = s; setTextColor(cyan); textSize = 12f; isAllCaps = false
        background = GradientDrawable().apply { setColor(Color.parseColor("#0B1A22")); cornerRadius = 30f; setStroke(2, cyan) }
        setOnClickListener { a() }
    }

    private fun key(hint: String, k: String) = EditText(this).apply {
        this.hint = hint; setHintTextColor(Color.GRAY); setTextColor(Color.WHITE); setText(sp.getString(k, "")); textSize = 13f; isSingleLine = true
        addTextChangedListener(object : android.text.TextWatcher {
            override fun afterTextChanged(s: android.text.Editable?) { sp.edit().putString(k, s.toString().trim()).apply() }
            override fun beforeTextChanged(a: CharSequence?, b: Int, c: Int, d: Int) {}; override fun onTextChanged(a: CharSequence?, b: Int, c: Int, d: Int) {}
        })
    }

    private fun ui() {
        val frame = FrameLayout(this)
        frame.addView(HudBackground(this), FrameLayout.LayoutParams(-1, -1))
        val root = LinearLayout(this); root.orientation = LinearLayout.VERTICAL; root.setPadding(dp(8), dp(8), dp(8), dp(8))
        frame.addView(root, FrameLayout.LayoutParams(-1, -1))
        val top = LinearLayout(this); top.gravity = Gravity.CENTER_VERTICAL
        top.addView(Fx.badge(this, dp(48)), LinearLayout.LayoutParams(dp(48), dp(48)))
        top.addView(TextView(this).apply { text = "  M.A.Y.A"; setTextColor(cyan); textSize = 18f; letterSpacing = 0.15f })
        root.addView(top)

        val keys = LinearLayout(this); keys.orientation = LinearLayout.VERTICAL; keys.visibility = View.GONE
        keys.addView(key("Gemini API key 1 (Primary)", "gemini1")); keys.addView(key("Gemini API key 2 (Fallback)", "gemini2")); keys.addView(key("Gemini API key 3 (Fallback)", "gemini3"))
        keys.addView(key("Groq API key (optional, free)", "groq")); keys.addView(key("OpenAI API key (optional)", "openai"))
        keys.addView(CheckBox(this).apply {
            text = "WhatsApp message anuppura munnadi confirm pannu"; setTextColor(Color.LTGRAY); textSize = 12f
            isChecked = sp.getBoolean("wa_confirm", true)
            setOnCheckedChangeListener { _, v -> sp.edit().putBoolean("wa_confirm", v).apply() }
        })
        keys.addView(TextView(this).apply { text = "Wake word: Hey Maya (no Picovoice key). Keys stay on this device. Extra keys are only fallbacks; they do not increase Google quota."; setTextColor(Color.LTGRAY); textSize = 12f })

        val row = LinearLayout(this)
        row.addView(btn("Start") { if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) startAssistant() else askPerms() })
        row.addView(btn("Dictate") { startActivity(Intent(this, DictateActivity::class.java)) })
        row.addView(btn("Keys") { keys.visibility = if (keys.visibility == View.GONE) View.VISIBLE else View.GONE })
        row.addView(btn("Logo") { startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE), 8) })
        row.addView(btn("Memory") {
            val m = Ai.mem(this)
            AlertDialog.Builder(this).setTitle("Memory").setMessage(if (m.isBlank()) "Empty Boss" else m)
                .setPositiveButton("OK", null).setNegativeButton("Clear") { _, _ -> sp.edit().remove("mem").apply() }.show()
        })
        row.addView(btn("Access") { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) })
        row.addView(btn("Overlay") { startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))) })
        row.addView(btn("Battery") { startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))) })
        root.addView(HorizontalScrollView(this).apply { addView(row) }); root.addView(keys)

        chat = LinearLayout(this); chat.orientation = LinearLayout.VERTICAL
        scroll = ScrollView(this); scroll.addView(chat); root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        val bar = LinearLayout(this); val inp = EditText(this).apply { hint = "Boss, type pannunga..."; setHintTextColor(Color.GRAY); setTextColor(Color.WHITE) }
        bar.addView(btn("+") { startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE), 7) })
        bar.addView(inp, LinearLayout.LayoutParams(0, -2, 1f))
        bar.addView(btn("Send") { val q = inp.text.toString().trim(); if (q.isNotEmpty()) { inp.setText(""); send(q) } })
        root.addView(bar); setContentView(frame)
        add("Vanakkam Boss. Ennaku enna pannanum?", false)
    }

    private fun startAssistant() {
        startForegroundService(Intent(this, WakeService::class.java))
        add("Maya ready aagitten Boss. 'Hey Maya' sollunga.", false)
    }

    override fun onRequestPermissionsResult(rq: Int, p: Array<out String>, r: IntArray) {
        super.onRequestPermissionsResult(rq, p, r)
        if (rq == 1) {
            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) startAssistant()
            else Toast.makeText(this, "Mic permission illa Boss, Maya start aagathu", Toast.LENGTH_LONG).show()
        }
    }

    private fun askPerms() = requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.CALL_PHONE, Manifest.permission.READ_CONTACTS,
        Manifest.permission.ANSWER_PHONE_CALLS, Manifest.permission.READ_PHONE_STATE, Manifest.permission.POST_NOTIFICATIONS, Manifest.permission.READ_CALL_LOG,
        Manifest.permission.SEND_SMS, Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_AUDIO,
        Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.READ_EXTERNAL_STORAGE), 1)

    private fun add(s: String, user: Boolean): TextView {
        val v = TextView(this).apply {
            text = s; setTextColor(Color.WHITE); textSize = 15f; setPadding(dp(12), dp(8), dp(12), dp(8))
            background = GradientDrawable().apply { setColor(Color.parseColor(if (user) "#12303A" else "#0B1A22")); cornerRadius = 30f; if (!user) setStroke(2, cyan) }
            alpha = 0f
        }
        chat.addView(v, LinearLayout.LayoutParams(-2, -2).apply { setMargins(0, dp(4), 0, dp(4)); gravity = if (user) Gravity.END else Gravity.START })
        v.animate().alpha(1f).setDuration(250).start()
        scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
        return v
    }

    private fun send(q: String) {
        add(q, true)
        val lq = q.lowercase()
        if (lq.startsWith("image ") || lq.startsWith("draw ")) {
            add("Image generate pannuren Boss...", false)
            Thread {
                try {
                    val u = "https://image.pollinations.ai/prompt/" + URLEncoder.encode(q.substringAfter(" "), "UTF-8") + "?width=768&height=768&nologo=true"
                    val bm = BitmapFactory.decodeStream(URL(u).openStream())
                    runOnUiThread { chat.addView(ImageView(this).apply { setImageBitmap(bm); adjustViewBounds = true }, LinearLayout.LayoutParams(-1, -2)); scroll.post { scroll.fullScroll(View.FOCUS_DOWN) } }
                } catch (e: Exception) { runOnUiThread { add("Image generate aagala Boss", false) } }
            }.start(); return
        }
        val fl = file; file = null
        Thread {
            var p = q; var img: String? = null; var mime = "image/jpeg"
            if (fl != null) {
                if (fl.second.startsWith("image/")) { img = Base64.encodeToString(fl.first, Base64.NO_WRAP); mime = fl.second }
                else if (fl.second.startsWith("text/")) p += "\n\nFile (${fl.third}):\n" + String(fl.first).take(20000)
                else p += "\n\n(File attached: ${fl.third})"
            }
            val a = Ai.ask(this, p, img, mime)
            runOnUiThread { add(a, false) }
        }.start()
    }

    override fun onActivityResult(rq: Int, rs: Int, d: Intent?) {
        val u = d?.data ?: return
        if (rs != RESULT_OK) return
        if (rq == 8) {
            Toast.makeText(this, if (Logo.save(this, u)) "Logo set aachu Boss. Overlay la varum" else "Logo save aagala Boss", Toast.LENGTH_LONG).show()
            return
        }
        if (rq != 7) return
        val c = contentResolver.query(u, null, null, null, null)
        var size = 0L; var name = "file"
        c?.use { if (it.moveToFirst()) { size = it.getLong(it.getColumnIndexOrThrow(OpenableColumns.SIZE)); name = it.getString(it.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME)) } }
        if (size > 5 * 1024 * 1024) { Toast.makeText(this, "5MB ku mela upload panna mudiyathu Boss", Toast.LENGTH_LONG).show(); return }
        val bytes = try { contentResolver.openInputStream(u)?.use { it.readBytes() } } catch (_: Exception) { null }
        if (bytes == null) {
            Toast.makeText(this, "File read panna mudiyala Boss", Toast.LENGTH_LONG).show()
            return
        }
        file = Triple(bytes, contentResolver.getType(u) ?: "application/octet-stream", name)
        file?.let { f -> Util.save(this, name, f.second, f.first)?.let { sp.edit().putString("lastfile", it.toString()).putString("lastmime", f.second).apply() } }
        add("Attached: $name", true)
    }
}
