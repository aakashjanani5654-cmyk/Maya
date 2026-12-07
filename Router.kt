package com.kakashi.jarvis
import android.app.*
import android.content.*
import android.media.*
import android.net.Uri
import android.os.*
import android.provider.*
import android.telecom.TelecomManager
import android.view.KeyEvent
import java.text.SimpleDateFormat
import java.util.*

class Router(val c: Context, val say: (String) -> Unit) {
    private val main = Handler(Looper.getMainLooper())
    private var pending: (() -> Unit)? = null
    private var pendingAt = 0L

    private fun has(t: String, vararg k: String) = k.any { t.contains(it) }
    /** Convert common Tamil-script speech results to the same command words used by the router.
     * Keep the original words too, so names and free-form questions are not discarded. */
    private fun normalizeTamilSpeech(input: String): String {
        var value = input.lowercase().trim()
            .replace(Regex("[\\p{Punct}\\s]+"), " ")
            .replace(Regex("\\s+"), " ")
        // Natural Tamil/Tanglish variants are mapped to one canonical command.
        // This is phrase matching, not unrestricted language understanding.
        val phrases = linkedMapOf(
            // Home / launcher
            "home ku po" to "go home", "home-ku po" to "go home", "home kku po" to "go home",
            "home ku va" to "go home", "home screen ku po" to "go home", "home screen kku po" to "go home",
            "home screen ku va" to "go home", "home screen pogu" to "go home", "home poga" to "go home",
            "veetukku po" to "go home", "veettukku po" to "go home", "veetuku po" to "go home",
            "mugappukku po" to "go home", "mugappukku sellu" to "go home", "mugappu thiraikku po" to "go home",
            "முகப்புக்கு போ" to "go home", "முகப்புக்குப் போ" to "go home", "முகப்பு திரைக்கு போ" to "go home",
            "வீட்டுக்குப் போ" to "go home", "வீட்டுக்கு போ" to "go home",
            // Back
            "back ku po" to "go back", "back-ku po" to "go back", "pinnadi po" to "go back",
            "munnadi pona page ku po" to "go back", "previous page ku po" to "go back",
            // Screen reading
            "screen ah padi" to "read screen", "screen a padi" to "read screen", "screen la enna irukku" to "read screen",
            "screen la enna irukku nu sollu" to "read screen", "screen la irukkuratha padi" to "read screen",
            // Scrolling
            "keezha po" to "scroll down", "keela po" to "scroll down", "keezha thallu" to "scroll down",
            "mela po" to "scroll up", "mele po" to "scroll up", "mela thallu" to "scroll up",
            // Notifications / recent apps
            "notification ah kaatu" to "open notifications", "notification kaatu" to "open notifications",
            "notifications ah thira" to "open notifications", "recent apps kaatu" to "recent apps",
            "open recent apps" to "recent apps",
            "திரையை படி" to "read screen", "திரையில் என்ன இருக்கிறது" to "read screen",
            "திரையில் என்ன இருக்கு" to "read screen", "திரையை வாசி" to "read screen",
            "மீண்டும் சொல்" to "repeat", "திரும்ப சொல்லு" to "repeat", "மறுபடியும் சொல்" to "repeat",
            "கீழே உருட்டு" to "scroll down", "கீழே ஸ்க்ரோல் செய்" to "scroll down",
            "மேலே உருட்டு" to "scroll up", "மேலே ஸ்க்ரோல் செய்" to "scroll up",
            "பின்னால் செல்" to "go back", "பின் செல்" to "go back", "முந்தைய பக்கத்திற்கு செல்" to "go back",
            "முகப்புக்கு செல்" to "go home", "முகப்பு திரைக்கு செல்" to "go home", "ஹோம் போ" to "go home",
            "அறிவிப்புகளை திற" to "open notifications", "அறிவிப்புகள் திற" to "open notifications",
            "விரைவு அமைப்புகளை திற" to "open quick settings", "விரைவு அமைப்புகள் திற" to "open quick settings",
            "சமீபத்திய செயலிகளை காட்டு" to "recent apps", "சமீபத்திய செயலிகள்" to "recent apps",
            "ஒளிர்விளக்கை இயக்கு" to "torch on", "டார்ச் ஆன் செய்" to "torch on",
            "ஒளிர்விளக்கை அணை" to "torch off", "டார்ச் ஆஃப் செய்" to "torch off",
            "ஒலியை கூட்டு" to "volume up", "சத்தத்தை கூட்டு" to "volume up",
            "ஒலியை குறை" to "volume down", "சத்தத்தை குறை" to "volume down",
            "அமைப்புகளை திற" to "open settings", "செட்டிங்ஸ் திற" to "open settings",
            "வைஃபை இயக்கு" to "wifi on", "வைஃபை அணை" to "wifi off",
            "புளூடூத் இயக்கு" to "bluetooth on", "புளூடூத் அணை" to "bluetooth off",
            "பேட்டரி எவ்வளவு" to "battery level", "பேட்டரி சதவீதம்" to "battery percent",
            "இப்போது மணி என்ன" to "time now", "நேரம் என்ன" to "time now",
            "இன்று என்ன தேதி" to "today date", "இன்றைய தேதி" to "today date",
            "திரைப்பிடிப்பு எடு" to "take screenshot", "ஸ்கிரீன்ஷாட் எடு" to "take screenshot",
            "பூட்டு" to "lock screen", "உதவி செய்" to "help", "என்ன சொல்லலாம்" to "what can i say",
            "ஆம்" to "yes", "ஆமாம்" to "yes", "சரி" to "yes", "வேண்டாம்" to "no", "இல்லை" to "no", "ரத்து செய்" to "cancel"
        )
        for ((tamil, english) in phrases) value = value.replace(tamil, english)
        return value
    }
    private fun hw(t: String, vararg k: String) = k.any { Regex("\\b" + Regex.escape(it) + "\\b").containsMatchIn(t) }
    private fun go(i: Intent) { i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); try { c.startActivity(i) } catch (e: Exception) { say("Boss, open panna mudiyala") } }
    private val au get() = c.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val a11 get() = JarvisA11y.inst
    private val sp get() = c.getSharedPreferences("p", 0)
    private fun media(code: Int) { au.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code)); au.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code)) }
    private fun inCall(): Boolean = au.mode == AudioManager.MODE_IN_CALL || au.mode == AudioManager.MODE_IN_COMMUNICATION
    private fun clean(t: String) = t.replace(Regex("\\b(maya|maaya|மாயா|மாய|jarvis|boss|pannu|panu|pannunga|podu|sei|ku|kku|ah|la|open|search|play|youtube|thedu|nu)\\b"), " ").replace(Regex("\\s+"), " ").trim()
    private fun number(n: String): String? {
        if (n.isBlank()) return null
        try {
            for (v in listOf(n, n.replace("ak", "aak"))) {
                val cu = c.contentResolver.query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI, arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER),
                    "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?", arrayOf("%$v%"), null)
                cu?.use { if (it.moveToFirst()) return it.getString(0).filter { ch -> ch.isDigit() || ch == '+' } }
            }
        } catch (_: SecurityException) {
            say("Boss, Contacts permission allow pannunga")
        } catch (_: Exception) {}
        return null
    }
    private fun ai(q: String, img: String? = null, then: (String) -> Unit) = Thread { val r = Ai.ask(c, q, img); main.post { then(r) } }.start()

    fun nameOf(n: String): String {
        val u = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(n))
        try { c.contentResolver.query(u, arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) return it.getString(0) } } catch (e: Exception) {}
        return n
    }
    fun announce(n: String) = say("Boss, ${nameOf(n)} call panranga")

    // ---------- yes / no confirmations ----------
    fun pendingActive() = pending != null && System.currentTimeMillis() - pendingAt < 40000
    private fun ask(action: () -> Unit) { pending = action; pendingAt = System.currentTimeMillis(); Hook.listen() }
    fun resolve(t: String) {
        val p = pending; pending = null
        if (p == null || System.currentTimeMillis() - pendingAt >= 40000) return
        when {
            hw(t, "venam", "vendam", "no", "cancel", "illa", "illai", "beda", "wait") -> say("Cancel pannitten Boss")
            hw(t, "aama", "ama", "amam", "yes", "ok", "okay", "send", "anuppu", "anuppunga", "sari", "seri", "correct") -> p()
            else -> { say("Purila Boss. Aama illa venam nu sollunga"); ask(p) }
        }
    }

    // ---------- media ----------
    private fun seek(fwd: Boolean, secs: Int) {
        val a = a11
        if (a == null) { media(if (fwd) KeyEvent.KEYCODE_MEDIA_FAST_FORWARD else KeyEvent.KEYCODE_MEDIA_REWIND); return }
        val n = (secs / 10).coerceIn(1, 12)
        val dm = c.resources.displayMetrics
        val y = if (dm.widthPixels > dm.heightPixels) 0.5f else 0.22f
        val x = if (fwd) 0.82f else 0.18f
        for (i in 0 until n) main.postDelayed({ a.doubleTap(x, y) }, i * 450L)
    }

    private fun mediaControl(t: String) {
        val secs = Regex("(\\d{1,3})\\s*(?:sec|s\\b|vinadi)").find(t)?.groupValues?.get(1)?.toIntOrNull() ?: 10
        when {
            hw(t, "forward") -> seek(true, secs)
            hw(t, "backward", "rewind", "replay") -> seek(false, secs)
            hw(t, "unmute") -> au.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_UNMUTE, 0)
            hw(t, "mute") -> au.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_MUTE, 0)
            hw(t, "pause", "stop") -> media(KeyEvent.KEYCODE_MEDIA_PAUSE)
            else -> media(KeyEvent.KEYCODE_MEDIA_PLAY)
        }
    }

    // ---------- call audio routing ----------
    private fun routeAudio(t: String) {
        val a = au
        try {
            when {
                hw(t, "speaker") -> { a.stopBluetoothSco(); a.isBluetoothScoOn = false; a.isSpeakerphoneOn = true; say("Speaker on Boss") }
                hw(t, "bluetooth", "headset") -> { a.isSpeakerphoneOn = false; a.startBluetoothSco(); a.isBluetoothScoOn = true; say("Bluetooth ku maathitten Boss") }
                else -> { a.isSpeakerphoneOn = false; a.stopBluetoothSco(); a.isBluetoothScoOn = false; say("Phone speaker ku maathitten Boss") }
            }
        } catch (e: Exception) { say("Audio maatha mudiyala Boss") }
    }

    /** After dialling / answering: speaker if asked, else auto-use Bluetooth or wired headset when connected. */
    private fun autoRoute(t: String) {
        val a = au
        try {
            val outs = a.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            val bt = outs.any { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO || it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP }
            val wired = outs.any { it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET || it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES || it.type == AudioDeviceInfo.TYPE_USB_HEADSET }
            when {
                hw(t, "speaker") -> { a.mode = AudioManager.MODE_IN_CALL; a.isSpeakerphoneOn = true }
                hw(t, "bluetooth") || bt -> { a.startBluetoothSco(); a.isBluetoothScoOn = true }
                wired -> a.isSpeakerphoneOn = false
            }
        } catch (e: Exception) {}
    }

    // ---------- settings toggles ----------
    private fun onOff(t: String) = !hw(t, "off", "close", "disable", "aff", "nirutthu", "cut")
    private fun toggleFlow(labels: List<String>, nav: List<String>, on: Boolean, name: String) {
        val a = a11
        if (a == null) { say("Boss, Access on pannunga"); return }
        a.flow(labels, nav, on) { r ->
            say(when (r) {
                1 -> "$name setting is now ${if (on) "on" else "off"}"
                2 -> "$name already ${if (on) "on" else "off"} Boss"
                else -> "$name setting kidaikkala Boss, settings la paarunga"
            })
        }
    }

    // ---------- extras: torch / volume ----------
    private fun torch(on: Boolean) {
        try {
            val cm = c.getSystemService(Context.CAMERA_SERVICE) as android.hardware.camera2.CameraManager
            val id = cm.cameraIdList.first { cm.getCameraCharacteristics(it).get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }
            cm.setTorchMode(id, on); say("Torch ${if (on) "on" else "off"} Boss")
        } catch (e: Exception) { say("Torch maatha mudiyala Boss") }
    }
    private fun volume(t: String) {
        val a = au; val st = AudioManager.STREAM_MUSIC; val mx = a.getStreamMaxVolume(st)
        val n = Regex("(\\d{1,3})").find(t)?.groupValues?.get(1)?.toIntOrNull()
        val cur = a.getStreamVolume(st)
        val v = when {
            n != null -> mx * n.coerceIn(0, 100) / 100
            hw(t, "full", "max") -> mx
            hw(t, "up", "increase", "athigam", "adhigam", "perusa") -> minOf(mx, cur + 3)
            else -> maxOf(0, cur - 3)
        }
        a.setStreamVolume(st, v, 0); say("Volume ${v * 100 / mx} percent Boss")
    }
    private fun global(code: Int, ok: String) {
        val a = a11
        if (a == null) say("Boss, Access on pannunga") else { a.performGlobalAction(code); say(ok) }
    }

    // ---------- WhatsApp ----------
    private fun waText(t: String) {
        Thread {
            var name = ""; var msg = ""
            val j = Ai.json(c, "Voice command (Tamil/Tanglish/English): \"$t\". Extract the WhatsApp contact name and the message to send. " +
                "Write the message in Tanglish (Tamil written in English letters) unless the user asked for another language. " +
                "Reply ONLY with JSON: {\"name\":\"\",\"msg\":\"\"}")
            if (j != null) { name = j.optString("name", "").trim(); msg = j.optString("msg", "").trim() }
            if (name.isBlank()) {
                val m = Regex("(\\w+)\\s+(?:contact\\s+)?(?:ku\\s+|kku\\s+)?whatsapp\\s*(?:la\\s+)?(.*)").find(t)
                name = m?.groupValues?.get(1) ?: ""
                msg = (m?.groupValues?.get(2) ?: "").replace(Regex("\\b(send|pannu|type|solli|nu)\\b"), "").trim()
            }
            val n0 = number(name)
            main.post {
                if (n0 == null) { say("Boss, $name contact kidaikkala"); return@post }
                val n = if (n0.length == 10) "91$n0" else n0
                go(Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/${n.removePrefix("+")}?text=" + Uri.encode(msg))).setPackage("com.whatsapp"))
                if (msg.isNotBlank()) {
                    val sendIt: () -> Unit = { a11?.retry("Send", { say("Message anuppitten Boss") }, { say("Send button kidaikkala Boss") }) }
                    if (sp.getBoolean("wa_confirm", true)) { say("Boss, message: $msg. Anuppatuma?"); ask(sendIt) } else sendIt()
                }
            }
        }.start()
    }

    private fun shareScreen(t: String) {
        val a = a11
        if (a == null) { say("Boss, Access on pannunga"); return }
        val pk = if (has(t, "chatgpt")) "com.openai.chatgpt" else "com.google.android.apps.bard"
        Hook.hideOv()
        main.postDelayed({
            a.shotBytes(1, 85) { bytes ->
                if (bytes == null) { say("Screenshot edukka mudiyala Boss"); return@shotBytes }
                val u = Util.save(c, "jarvis_screen_${System.currentTimeMillis()}.jpg", "image/jpeg", bytes)
                if (u == null) { say("Screenshot save aagala Boss"); return@shotBytes }
                val i = Intent(Intent.ACTION_SEND).setType("image/jpeg").putExtra(Intent.EXTRA_STREAM, u).putExtra(Intent.EXTRA_TEXT, t)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                val direct = Intent(i).setPackage(pk)
                try { go(direct) } catch (e: Exception) { go(Intent.createChooser(i, "Share")) }
            }
        }, 400)
    }

    fun handle(raw: String) {
        val t = normalizeTamilSpeech(raw)
        val tm = c.getSystemService(Context.TELECOM_SERVICE) as TelecomManager
        val isMedia = hw(t, "youtube", "video", "song", "music", "reel", "reels")
        val mctl = hw(t, "pause", "stop", "resume", "forward", "backward", "rewind", "replay", "mute", "unmute") ||
            (hw(t, "play") && hw(t, "video") && !has(t, "youtube"))
        when {
            hw(t, "what can i say", "commands", "help", "enna sollanum", "commands sollu") -> {
                say("Boss, you can say: read screen, repeat, scroll down, scroll up, go back, go home, open notifications, open quick settings, recent apps, tap followed by a button name, torch on, volume up, and time enna.")
            }
            hw(t, "read screen", "screen read", "padichu kaatu", "enna irukku screen la", "what is on screen") -> {
                val a = a11
                val text = a?.readVisibleText().orEmpty()
                say(if (text.isBlank()) "Boss, screen-la readable text kidaikkala. Access service enable pannunga." else text)
            }
            hw(t, "repeat", "thirumba sollu", "again sollu") -> {
                val previous = Hook.lastSpoken
                say(previous ?: "Boss, innum repeat panna reply illa.")
            }
            hw(t, "scroll down", "keezha scroll", "down scroll") -> {
                val a = a11
                if (a == null) say("Boss, Maya Control accessibility enable pannunga") else { a.scroll(true); say("Keela scroll pannitten Boss") }
            }
            hw(t, "scroll up", "mele scroll", "up scroll") -> {
                val a = a11
                if (a == null) say("Boss, Maya Control accessibility enable pannunga") else { a.scroll(false); say("Mela scroll pannitten Boss") }
            }
            hw(t, "go back", "back", "pinnadi po") -> {
                val a = a11
                if (a == null) say("Boss, Maya Control accessibility enable pannunga") else { a.global(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK); say("Back") }
            }
            hw(t, "go home", "home screen", "home", "veetukku po", "veetuku po", "mugappukku po") -> {
                val a = a11
                if (a == null) say("Boss, Maya Control accessibility enable pannunga") else { a.global(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME); say("Home screen") }
            }
            hw(t, "notifications", "notification panel") -> {
                val a = a11
                if (a == null) say("Boss, Maya Control accessibility enable pannunga") else { a.global(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS); say("Notifications open pannitten") }
            }
            hw(t, "quick settings", "quick panel") -> {
                val a = a11
                if (a == null) say("Boss, Maya Control accessibility enable pannunga") else { a.global(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS); say("Quick settings open pannitten") }
            }
            hw(t, "recent apps", "recents") -> {
                val a = a11
                if (a == null) say("Boss, Maya Control accessibility enable pannunga") else { a.global(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_RECENTS); say("Recent apps") }
            }
            (t.startsWith("tap ") || t.startsWith("click ")) -> {
                val a = a11
                val label = t.substringAfter(" ").trim()
                if (a == null) say("Boss, Maya Control accessibility enable pannunga")
                else say(if (label.isNotBlank() && a.click(label)) "$label click pannitten Boss" else "$label button kidaikkala Boss")
            }
            hw(t, "yaar", "who", "missed") && hw(t, "call") -> {
                if (has(t, "missed")) {
                    val l = ArrayList<String>()
                    try { c.contentResolver.query(CallLog.Calls.CONTENT_URI, arrayOf(CallLog.Calls.CACHED_NAME, CallLog.Calls.NUMBER), "${CallLog.Calls.TYPE}=?", arrayOf(CallLog.Calls.MISSED_TYPE.toString()), "${CallLog.Calls.DATE} DESC")?.use { while (it.moveToNext() && l.size < 3) l.add(it.getString(0)?.takeIf { s -> s.isNotBlank() } ?: it.getString(1)) } } catch (e: Exception) {}
                    say(if (l.isEmpty()) "Missed call illa Boss" else "Boss, missed calls: " + l.joinToString(", "))
                } else say(Hook.lastIn?.let { "Boss, ${nameOf(it)} call panranga" } ?: "Ippo yaarum call pannala Boss")
            }
            hw(t, "attend", "pickup") || (hw(t, "answer") && hw(t, "call")) -> {
                try { tm.acceptRingingCall() } catch (e: Exception) {}
                if (hw(t, "mute")) main.postDelayed({ au.isMicrophoneMute = true }, 1500)
                main.postDelayed({ autoRoute(t) }, 1500)
                say("Call attend pannitten Boss")
            }
            hw(t, "reject", "hang up", "decline") || (hw(t, "cut", "end") && hw(t, "call")) -> {
                try { tm.endCall() } catch (e: Exception) {}
                if (hw(t, "reject")) Hook.lastIn?.let { try { val sm = if (Build.VERSION.SDK_INT >= 31) c.getSystemService(android.telephony.SmsManager::class.java) else @Suppress("DEPRECATION") android.telephony.SmsManager.getDefault(); sm.sendTextMessage(it, null, "Konjam busy-ah irukken, apram koopdren.", null, null) } catch (e: Exception) {} }
                say("Done Boss")
            }
            inCall() && hw(t, "speaker", "bluetooth", "earpiece", "headset") -> routeAudio(t)
            isMedia && mctl -> mediaControl(t)
            hw(t, "type", "ezhudhu", "ezhuthu") && !has(t, "whatsapp") -> {
                val lang = when {
                    has(t, "english") -> "English (translate it)"
                    hw(t, "tamil") -> "Tamil script"
                    else -> "Tanglish (Tamil written in English letters) unless the speech is already English"
                }
                val fallback = t.replace(Regex("\\b(maya|maaya|மாயா|மாய|jarvis|type|ezhudhu|ezhuthu|pannu|panni|pannunga|english|la|nu|solli)\\b"), " ").replace(Regex("\\s+"), " ").trim()
                Thread {
                    val r = Ai.ask(c, "Voice command: \"$t\". The user wants some text typed into a text box. Extract exactly that text (not the command words). Output language: $lang. Output only the text.", null, "image/jpeg", true)
                    val out = if (Hook.err != null || r.startsWith("Boss, API key")) fallback else r
                    main.post { a11?.type(out); say("Type pannitten Boss") }
                }.start()
            }
            has(t, "song") && has(t, "kandupidi", "find", "identify", "enna", "which", "name") -> {
                say("Kekkuren Boss"); Hook.pause()
                Thread {
                    try {
                        Thread.sleep(2500)
                        val f = java.io.File(c.cacheDir, "s.m4a")
                        val mr = MediaRecorder(); mr.setAudioSource(MediaRecorder.AudioSource.MIC); mr.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                        mr.setAudioEncoder(MediaRecorder.AudioEncoder.AAC); mr.setOutputFile(f.path); mr.prepare(); mr.start(); Thread.sleep(10000); mr.stop(); mr.release()
                        Hook.resume()
                        val r = Ai.ask(c, "Identify the song playing in this audio. Reply only as: Song name - Artist. If unsure, give your best guess.", android.util.Base64.encodeToString(f.readBytes(), android.util.Base64.NO_WRAP), "audio/mp4", true)
                        say("Boss, idhu: $r")
                        go(Intent(Intent.ACTION_SEARCH).setPackage("com.google.android.youtube").putExtra("query", r))
                    } catch (e: Exception) { Hook.resume(); say("Song kandupidikka mudiyala Boss") }
                }.start()
            }
            has(t, "gemini", "chatgpt") && hw(t, "share", "anuppu", "send") && !has(t, "whatsapp") -> shareScreen(t)
            has(t, "screen") && has(t, "paaru", "share", "enna", "solu", "look", "read", "explain", "translate", "check") -> {
                val a = a11
                if (a == null) say("Boss, Access on pannunga") else {
                    Hook.hideOv()
                    main.postDelayed({
                        a.shot { b64 ->
                            if (b64 == null) say("Screenshot edukka mudiyala Boss") else ai("User asked (Tamil/Tanglish): $t . Answer briefly about this screenshot.", b64) { say(it) }
                        }
                    }, 400)
                }
            }
            has(t, "voice to text", "dictate", "text convert") -> go(Intent(c, DictateActivity::class.java))
            has(t, "send", "anuppu") && has(t, "photo", "image", "video", "pdf", "document", "file", "audio", "song", "voice") && !hw(t, "type") -> {
                val v = has(t, "video"); val doc = has(t, "pdf", "document", "file"); val aud = !v && !doc && has(t, "audio", "song", "voice")
                val u: Uri? = when {
                    doc -> sp.getString("lastfile", null)?.let { Uri.parse(it) }
                    aud -> Util.latestAudio(c)
                    else -> Util.latest(c, v)
                }
                val mime = when { doc -> sp.getString("lastmime", "*/*")!!; aud -> "audio/*"; v -> "video/*"; else -> "image/*" }
                if (u == null) { say("Boss, file kidaikkala"); return }
                val pk = when { has(t, "telegram") -> "org.telegram.messenger"; has(t, "gmail", "mail") -> "com.google.android.gm"; has(t, "instagram") -> "com.instagram.android"; else -> "com.whatsapp" }
                val name = clean(t.replace(Regex("send|anuppu|photo|image|video|pdf|document|file|audio|song|voice|whatsapp|telegram|gmail|mail|instagram|selected|latest|last"), " "))
                val i = Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, u).setPackage(pk).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                var n = if (pk == "com.whatsapp" && name.isNotBlank()) number(name) else null
                if (n != null) { if (n.length == 10) n = "91$n"; i.putExtra("jid", n.removePrefix("+") + "@s.whatsapp.net") }
                go(i); a11?.retry("Send", { say("Anuppitten Boss") }, { say("Send button kidaikkala Boss") })
            }
            has(t, "pdf", "letter", "kaditham") -> ai("Write the requested document in plain text only (no markdown, no symbols). Request: $t") { r ->
                val u = Util.pdf(c, "Jarvis_${System.currentTimeMillis()}.pdf", r)
                if (u != null) { sp.edit().putString("lastfile", u.toString()).putString("lastmime", "application/pdf").apply(); say("PDF ready Boss, Downloads la irukku") } else say("PDF create aagala Boss")
            }
            has(t, "whatsapp") -> waText(t)
            hw(t, "call") -> {
                val name = clean(t.substringBefore("call").replace("speaker", ""))
                val n = number(name) ?: run { say("Boss, ${if (name.isBlank()) "yaaru" else name} contact kidaikkala"); return }
                go(Intent(Intent.ACTION_CALL, Uri.parse("tel:$n")))
                main.postDelayed({ autoRoute(t) }, 4000)
            }
            hw(t, "forward") -> media(KeyEvent.KEYCODE_MEDIA_FAST_FORWARD)
            hw(t, "backward", "rewind") -> media(KeyEvent.KEYCODE_MEDIA_REWIND)
            hw(t, "pause") -> media(KeyEvent.KEYCODE_MEDIA_PAUSE)
            has(t, "youtube") -> {
                val q = Regex("[\"'*]+(.+?)[\"'*]+").find(t)?.groupValues?.get(1) ?: clean(t)
                if (q.isBlank() && !has(t, "search", "thedu")) go(c.packageManager.getLaunchIntentForPackage("com.google.android.youtube") ?: Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com")))
                else if (q.isBlank() || has(t, "resume")) media(KeyEvent.KEYCODE_MEDIA_PLAY)
                else go(Intent(Intent.ACTION_SEARCH).setPackage("com.google.android.youtube").putExtra("query", q))
            }
            has(t, "play store", "playstore", "install") || (has(t, "download") && has(t, "app")) -> {
                val q = clean(t.replace(Regex("play store|playstore|download|install|app"), ""))
                go(Intent(Intent.ACTION_VIEW, Uri.parse("market://search?q=" + Uri.encode(q))))
                a11?.retry("Install", { say("Download start aachu Boss") })
            }
            has(t, "google") || hw(t, "search", "thedu") -> {
                val q = clean(t.replace(Regex("google|search|thedu"), " "))
                if (q.isBlank()) go(c.packageManager.getLaunchIntentForPackage("com.google.android.googlequicksearchbox") ?: Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com")))
                else go(Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, q))
            }
            has(t, "otg") -> {
                go(Intent(Settings.ACTION_SETTINGS))
                toggleFlow(listOf("OTG"), listOf("More settings", "Other settings", "System management", "Additional settings", "System"), onOff(t), "OTG")
            }
            hw(t, "wifi", "wi-fi", "wlan") -> { go(Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY)); toggleFlow(listOf("Wi-Fi", "WLAN", "Wi Fi"), emptyList(), onOff(t), "Wi-Fi") }
            hw(t, "bluetooth") -> { go(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)); toggleFlow(listOf("Use Bluetooth", "Bluetooth"), emptyList(), onOff(t), "Bluetooth") }
            hw(t, "data") && (has(t, "mobile") || hw(t, "on", "off")) -> { go(Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY)); toggleFlow(listOf("Mobile data", "Cellular data"), emptyList(), onOff(t), "Mobile data") }
            hw(t, "torch", "flashlight", "flash") -> torch(onOff(t))
            hw(t, "volume") -> volume(t)
            hw(t, "lock") && Build.VERSION.SDK_INT >= 28 -> global(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN, "Lock pannitten Boss")
            hw(t, "screenshot") && Build.VERSION.SDK_INT >= 28 -> global(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT, "Screenshot eduthutten Boss")
            hw(t, "recents", "recent") -> global(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_RECENTS, "Recents Boss")
            hw(t, "notification", "notifications") -> global(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS, "Notifications Boss")
            hw(t, "setting", "settings") -> go(Intent(Settings.ACTION_SETTINGS))
            hw(t, "scroll", "keezha", "mela") -> a11?.scroll(!hw(t, "mela", "up"))
            hw(t, "back") -> a11?.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
            hw(t, "home") -> a11?.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME)
            hw(t, "unlock") -> go(Intent(c, UnlockActivity::class.java))
            has(t, "remind", "ninaivu") -> {
                val r = Rem.parse(t)
                if (r == null) { say("Boss, endha neram nu sollunga"); return }
                Rem.add(c, r.first, r.second)
                say("Okay Boss, ${Rem.fmt(r.first)} ku remind pannuren")
            }
            has(t, "memory add", "remember", "memory la", "kathukko") -> {
                Ai.addMem(c, t.replace(Regex("memory add|memory la|remember|kathukko|maya|maaya|மாயா|மாய|jarvis"), "").trim())
                say("Memory la add pannitten Boss")
            }
            has(t, "memory kaatu", "memory show", "what do you remember", "enna ninaivu") -> { val m = Ai.mem(c); say(if (m.isBlank()) "Memory empty Boss" else m) }
            has(t, "memory clear", "memory delete", "forget all") -> { c.getSharedPreferences("p", 0).edit().remove("mem").apply(); say("Memory clear pannitten Boss") }
            hw(t, "forget", "marandhudu") -> { val k = t.replace(Regex("\\b(maya|maaya|மாயா|மாய|jarvis|forget|marandhudu|pannu|nu|ah)\\b"), " ").trim(); val n = Ai.forget(c, k); say(if (n > 0) "Marandhutten Boss" else "Adhu memory la illa Boss") }
            hw(t, "time", "neram") && hw(t, "enna", "what", "now", "ippo") -> say("Boss, ippo " + SimpleDateFormat("h:mm a", Locale.ENGLISH).format(Date()))
            hw(t, "date", "today", "inniku", "indha") && hw(t, "date", "thethi", "naal") -> say("Boss, " + SimpleDateFormat("EEEE, d MMMM yyyy", Locale.ENGLISH).format(Date()))
            hw(t, "battery", "charge") && hw(t, "enna", "what", "evlo", "percent", "level") -> {
                val b = (c.getSystemService(Context.BATTERY_SERVICE) as BatteryManager).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
                say("Boss, battery $b percent")
            }
            else -> {
                val app = c.packageManager.getInstalledApplications(0).firstOrNull { c.packageManager.getLaunchIntentForPackage(it.packageName) != null && t.contains("open") && t.contains(c.packageManager.getApplicationLabel(it).toString().lowercase()) }
                if (app != null) go(c.packageManager.getLaunchIntentForPackage(app.packageName)!!) else ai(t) { say(it) }
            }
        }
    }
}
