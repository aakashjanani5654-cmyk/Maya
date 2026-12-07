package com.kakashi.jarvis
import android.content.Context
import org.json.*
import java.net.*

object Ai {
    fun post(url: String, body: String, h: Map<String, String>): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.requestMethod = "POST"; c.doOutput = true; c.connectTimeout = 15000; c.readTimeout = 40000
        c.setRequestProperty("Content-Type", "application/json")
        h.forEach { (k, v) -> c.setRequestProperty(k, v) }
        c.outputStream.use { it.write(body.toByteArray()) }
        val ok = c.responseCode < 400
        val s = (if (ok) c.inputStream else c.errorStream).bufferedReader().readText()
        if (!ok) throw Exception(s)
        return s
    }

    private fun geminiKeys(ctx: Context): List<String> {
        val sp = ctx.getSharedPreferences("p", 0)
        return listOf("gemini1", "gemini2", "gemini3").mapNotNull { sp.getString(it, "")?.trim() }.filter { it.isNotBlank() }
    }

    // ---------- memory ----------
    fun mem(ctx: Context): String = ctx.getSharedPreferences("p", 0).getString("mem", "") ?: ""

    fun addMem(ctx: Context, fact: String) {
        val f = fact.trim().trim(';').trim()
        if (f.isBlank()) return
        val sp = ctx.getSharedPreferences("p", 0)
        val cur = mem(ctx).split(";").map { it.trim() }.filter { it.isNotBlank() }.toMutableList()
        if (cur.any { it.equals(f, true) }) return
        cur.add(f)
        var s = cur.joinToString("; ")
        while (s.length > 3000 && cur.size > 1) { cur.removeAt(0); s = cur.joinToString("; ") }
        sp.edit().putString("mem", s).apply()
    }

    fun forget(ctx: Context, key: String): Int {
        val k = key.trim().lowercase()
        if (k.isBlank()) return 0
        val cur = mem(ctx).split(";").map { it.trim() }.filter { it.isNotBlank() }
        val keep = cur.filter { !it.lowercase().contains(k) }
        ctx.getSharedPreferences("p", 0).edit().putString("mem", keep.joinToString("; ")).apply()
        return cur.size - keep.size
    }

    // ---------- chat ----------
    fun ask(ctx: Context, prompt: String, img: String? = null, mime: String = "image/jpeg", raw: Boolean = false): String {
        val sp = ctx.getSharedPreferences("p", 0)
        val sys = if (raw) "Follow the instruction exactly. Output only the requested result, no extra words."
        else "You are Maya, a helpful voice assistant. Call the user 'Boss', never 'Sir'. Answer only what is asked, briefly, in the user's language (Tamil, Tanglish or English). " +
            "Do not make small talk. If the user states a lasting personal fact or preference worth remembering, append at the very end of your reply: [[MEM: short fact]] (never mention this tag). Memory: " + mem(ctx)
        var out: String? = null
        Hook.err = null
        for (gk in geminiKeys(ctx)) for (model in listOf("gemini-2.5-flash", "gemini-2.0-flash")) {
            if (out != null) break
            try {
                val parts = JSONArray().put(JSONObject().put("text", prompt))
                if (img != null) parts.put(JSONObject().put("inline_data", JSONObject().put("mime_type", mime).put("data", img)))
                val b = JSONObject().put("system_instruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", sys))))
                    .put("contents", JSONArray().put(JSONObject().put("parts", parts)))
                val r = JSONObject(post("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent", b.toString(), mapOf("x-goog-api-key" to gk)))
                out = r.getJSONArray("candidates").getJSONObject(0).getJSONObject("content").getJSONArray("parts").getJSONObject(0).getString("text").trim(); Hook.err = null
            } catch (e: Exception) { Hook.err = (e.message ?: "error").replace(Regex("\\s+"), " ").take(140) }
        }
        // optional text-only fallbacks (only used if the key is filled in the Keys panel)
        if (out == null && img == null) {
            val fb = listOf(
                Triple(sp.getString("groq", "")?.trim() ?: "", "https://api.groq.com/openai/v1/chat/completions", "llama-3.3-70b-versatile"),
                Triple(sp.getString("openai", "")?.trim() ?: "", "https://api.openai.com/v1/chat/completions", "gpt-4o-mini")
            )
            for ((key, url, model) in fb) {
                if (key.isBlank()) continue
                try {
                    val b = JSONObject().put("model", model).put("messages", JSONArray()
                        .put(JSONObject().put("role", "system").put("content", sys))
                        .put(JSONObject().put("role", "user").put("content", prompt)))
                    val r = JSONObject(post(url, b.toString(), mapOf("Authorization" to "Bearer $key")))
                    out = r.getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content").trim()
                    break
                } catch (e: Exception) {}
            }
        }
        var r = out ?: return if (geminiKeys(ctx).isEmpty()) "Boss, API key set aagala. Keys la paste pannunga." else "Boss, AI error: " + (Hook.err ?: "internet illa") + ". Offline-la phone commands mattum work aagum."
        if (!raw) {
            val re = Regex("\\[\\[MEM:(.*?)\\]\\]", RegexOption.DOT_MATCHES_ALL)
            re.findAll(r).forEach { addMem(ctx, it.groupValues[1]) }
            r = re.replace(r, "").trim()
        }
        return r
    }

    /** Asks the model for a JSON object and parses it. Returns null if offline / not JSON. */
    fun json(ctx: Context, prompt: String): JSONObject? {
        val r = ask(ctx, prompt, null, "image/jpeg", true)
        val a = r.indexOf('{'); val b = r.lastIndexOf('}')
        if (a < 0 || b <= a) return null
        return try { JSONObject(r.substring(a, b + 1)) } catch (e: Exception) { null }
    }

    fun tts(ctx: Context, text: String): ByteArray? {
        for (k in geminiKeys(ctx)) {
            try {
                val b = JSONObject().put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(JSONObject().put("text", text)))))
                    .put("generationConfig", JSONObject().put("responseModalities", JSONArray().put("AUDIO"))
                        .put("speechConfig", JSONObject().put("voiceConfig", JSONObject().put("prebuiltVoiceConfig", JSONObject().put("voiceName", "Algenib")))))
                val r = JSONObject(post("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash-preview-tts:generateContent", b.toString(), mapOf("x-goog-api-key" to k)))
                val d = r.getJSONArray("candidates").getJSONObject(0).getJSONObject("content").getJSONArray("parts").getJSONObject(0).getJSONObject("inlineData").getString("data")
                return android.util.Base64.decode(d, android.util.Base64.DEFAULT)
            } catch (e: Exception) {}
        }
        return null
    }
}
