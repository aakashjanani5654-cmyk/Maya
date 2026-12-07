package com.kakashi.jarvis
import android.app.Activity
import android.content.*
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.*
import android.speech.RecognizerIntent
import android.view.Gravity
import android.widget.*

class DictateActivity : Activity() {
    private lateinit var et: EditText
    private var lang = "en-IN"
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val cy = Color.parseColor("#4FE3FF")
        val r = LinearLayout(this); r.orientation = LinearLayout.VERTICAL; r.setBackgroundColor(Color.BLACK); r.setPadding(24, 24, 24, 24)
        et = EditText(this).apply { setTextColor(Color.WHITE); hint = "Pesunga, text varum..."; setHintTextColor(Color.GRAY); gravity = Gravity.TOP }
        r.addView(et, LinearLayout.LayoutParams(-1, 0, 1f))
        fun btn(s: String, a: () -> Unit) = Button(this).apply {
            text = s; setTextColor(cy); textSize = 12f; isAllCaps = false; setOnClickListener { a() }
            background = GradientDrawable().apply { setColor(Color.parseColor("#0B1A22")); cornerRadius = 30f; setStroke(2, cy) }
        }
        val row = LinearLayout(this)
        row.addView(btn("Mic Tamil") { mic("ta-IN") }); row.addView(btn("Mic English") { mic("en-IN") })
        row.addView(btn("Tanglish") { ai("Convert this to Tanglish (Tamil written in English letters). Output only the result: ") })
        row.addView(btn("Copy") { (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("t", et.text)); Toast.makeText(this, "Copied Boss", Toast.LENGTH_SHORT).show() })
        row.addView(btn("To English") { ai("Translate to English. Output only the translation: ") })
        row.addView(btn("To Tamil") { ai("Translate to Tamil. Output only the translation: ") })
        row.addView(btn("PDF") { val u = Util.pdf(this, "Jarvis_${System.currentTimeMillis()}.pdf", et.text.toString()); Toast.makeText(this, if (u != null) "PDF Downloads la save aachu" else "PDF aagala", Toast.LENGTH_LONG).show()
            if (u != null) getSharedPreferences("p", 0).edit().putString("lastfile", u.toString()).putString("lastmime", "application/pdf").apply() })
        r.addView(HorizontalScrollView(this).apply { addView(row) })
        setContentView(r)
    }
    private fun mic(l: String) { lang = l; startActivityForResult(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM).putExtra(RecognizerIntent.EXTRA_LANGUAGE, l), 5) }
    private fun ai(p: String) { val t = et.text.toString(); Thread { val a = Ai.ask(this, p + t); runOnUiThread { et.setText(a) } }.start() }
    override fun onActivityResult(rq: Int, rs: Int, d: Intent?) {
        val t = d?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull() ?: return
        et.append((if (et.text.isEmpty()) "" else " ") + t)
    }
}
