package com.kakashi.jarvis
import android.app.*
import android.content.*
import android.content.pm.ServiceInfo
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.media.*
import android.os.*
import android.provider.Settings
import android.speech.*
import android.telephony.TelephonyManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.view.*
import android.widget.*
import java.util.*
import java.util.concurrent.*
import java.util.concurrent.atomic.AtomicInteger

class WakeService : Service(), TextToSpeech.OnInitListener {
    private lateinit var tts: TextToSpeech
    private lateinit var router: Router
    private lateinit var wm: WindowManager
    private lateinit var au: AudioManager
    private val h = Handler(Looper.getMainLooper())
    @Volatile private var muted = false      // user said "mute": no voice replies
    @Volatile private var stopped = false    // user said "stop"
    @Volatile private var paused = false     // user said "pause"/"hold"
    @Volatile private var micBusy = false    // internal: song finder is using the mic
    @Volatile private var confirming = false // waiting for a yes/no style follow-up answer
    @Volatile private var listening = false
    // Once "Hey Maya" is detected, accept commands without repeating the wake phrase.
    @Volatile private var sessionActive = false
    @Volatile private var run = true
    private val speaking = AtomicInteger(0)
    private var sr: SpeechRecognizer? = null
    private var box: LinearLayout? = null
    private var tv: TextView? = null
    private var flip = true
    private var cur: AudioTrack? = null
    private val keys = listOf("maya", "maaya", "மாயா", "மாய")

    override fun onBind(i: Intent?): IBinder? = null
    override fun onInit(s: Int) {
        tts.language = Locale("ta", "IN")
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) {}
            override fun onDone(id: String?) { speaking.decrementAndGet() }
            @Deprecated("Deprecated in Java") override fun onError(id: String?) { speaking.decrementAndGet() }
        })
    }

    // Bluetooth / wired headset: follow the connected device automatically (mic + audio)
    private val devCb = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(d: Array<out AudioDeviceInfo>?) { routeMic() }
        override fun onAudioDevicesRemoved(d: Array<out AudioDeviceInfo>?) { routeMic() }
    }

    private fun routeMic() {
        try {
            val bt = au.getDevices(AudioManager.GET_DEVICES_INPUTS).firstOrNull { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO }
            if (bt != null) {
                if (Build.VERSION.SDK_INT >= 31) au.availableCommunicationDevices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO }?.let { au.setCommunicationDevice(it) }
                au.startBluetoothSco()
            } else {
                au.stopBluetoothSco()
                if (Build.VERSION.SDK_INT >= 31) au.clearCommunicationDevice()
            }
        } catch (e: Exception) {}
    }

    private fun prefIn(): AudioDeviceInfo? = try {
        val l = au.getDevices(AudioManager.GET_DEVICES_INPUTS)
        l.firstOrNull { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO } ?: l.firstOrNull { it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET }
            ?: l.firstOrNull { it.type == AudioDeviceInfo.TYPE_USB_HEADSET }
    } catch (e: Exception) { null }

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel("j", "Maya", NotificationManager.IMPORTANCE_LOW))
        val n = Notification.Builder(this, "j").setContentTitle("Maya ready - say Hey Maya").setSmallIcon(android.R.drawable.ic_btn_speak_now).build()
        if (Build.VERSION.SDK_INT >= 29) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE) else startForeground(1, n)
        tts = TextToSpeech(this, this)
        router = Router(this) { say(it) }
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        au = getSystemService(AUDIO_SERVICE) as AudioManager
        routeMic()
        try { au.registerAudioDeviceCallback(devCb, h) } catch (e: Exception) {}
        Hook.pause = { micBusy = true }
        Hook.resume = { micBusy = false }
        Hook.listen = { followUp() }
        Hook.hideOv = { h.post { hideOverlay() } }
        registerReceiver(ring, IntentFilter(TelephonyManager.ACTION_PHONE_STATE_CHANGED))
        startGate()
    }

    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int {
        if (i?.action == "speak") {
            val t = i.getStringExtra("t") ?: ""
            h.post { showOverlay(t) }
            say(t, true)
            h.postDelayed({ hideOverlay() }, 8000)
        }
        return START_STICKY
    }

    private val ring = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            if (i.getStringExtra(TelephonyManager.EXTRA_STATE) == TelephonyManager.EXTRA_STATE_RINGING) {
                val n = i.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER)
                if (n != null) { Hook.lastIn = n; router.announce(n) }
            }
        }
    }

    // ---------- speech out ----------
    private fun say(t: String, force: Boolean = false) {
        if ((muted && !force) || t.isBlank()) return
        Hook.lastSpoken = t
        // Prefer Tamil speech for Tamil-script replies; use Indian English for English/Tanglish text.
        val hasTamil = t.any { it in '\u0B80'..'\u0BFF' }
        try { tts.language = if (hasTamil) Locale("ta", "IN") else Locale("en", "IN") } catch (e: Exception) {}
        speaking.incrementAndGet()
        h.post { tv?.text = t }
        Thread {
            val pcm = Ai.tts(this, t)
            if (pcm != null) { Hook.level = 0.6f; play(pcm); Hook.level = 0f; speaking.decrementAndGet() }
            else h.post { tts.speak(t, TextToSpeech.QUEUE_ADD, null, "j") }
        }.start()
    }

    @Synchronized private fun play(pcm: ByteArray) {
        val at = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            .setAudioFormat(AudioFormat.Builder().setSampleRate(24000).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setBufferSizeInBytes(pcm.size).setTransferMode(AudioTrack.MODE_STATIC).build()
        cur = at; at.write(pcm, 0, pcm.size); at.play()
        Thread.sleep(pcm.size / 48L + 200); at.release(); cur = null
    }

    private fun waitSpeech() {
        try { Thread.sleep(500); var w = 0; while (speaking.get() > 0 && w < 40) { Thread.sleep(300); w++ }; Thread.sleep(250) } catch (e: Exception) {}
    }

    /** Listen once more without the wake word (used for confirmations and after a bare "Hey Maya"). */
    private fun followUp() {
        confirming = true
        Thread {
            waitSpeech()
            h.post { if (run) listen(false) { confirming = false } else confirming = false }
        }.start()
    }

    // ---------- overlay: small logo badge at the bottom ----------
    private fun showOverlay(t: String) {
        if (!Settings.canDrawOverlays(this)) return
        if (box == null) {
            val d = resources.displayMetrics.density
            val b = LinearLayout(this); b.orientation = LinearLayout.VERTICAL; b.gravity = Gravity.CENTER_HORIZONTAL
            val x = TextView(this); x.setTextColor(Color.WHITE); x.textSize = 16f; x.setPadding(40, 20, 40, 20)
            x.maxWidth = (resources.displayMetrics.widthPixels * 0.9f).toInt()
            x.background = GradientDrawable().apply { setColor(Color.parseColor("#CC050B10")); cornerRadius = 40f; setStroke(2, Color.parseColor("#4FE3FF")) }
            b.addView(x)
            val px = (76 * d).toInt()
            b.addView(Fx.badge(this, px), LinearLayout.LayoutParams(px, px).apply { topMargin = (6 * d).toInt() })
            b.addView(WaveView(this), LinearLayout.LayoutParams((200 * d).toInt(), (30 * d).toInt()).apply { topMargin = (2 * d).toInt() })
            val lp = WindowManager.LayoutParams(-2, -2, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE, PixelFormat.TRANSLUCENT)
            lp.gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL; lp.y = 60
            b.scaleX = 0.3f; b.scaleY = 0.3f; b.alpha = 0f
            wm.addView(b, lp); box = b; tv = x
            b.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(200).start()
        }
        tv?.text = t
    }

    private fun hideOverlay() {
        val b = box ?: return
        box = null; tv = null
        b.animate().alpha(0f).scaleX(0.3f).scaleY(0.3f).setDuration(200).withEndAction { try { wm.removeView(b) } catch (e: Exception) {} }.start()
    }

    // ---------- wake gate: cheap audio-level gate, then Android speech recognition ----------
    private fun startGate() {
        Thread {
            while (run) {
                try {
                    if (micBusy || listening || confirming) { Thread.sleep(300); continue }
                    val sz = AudioRecord.getMinBufferSize(16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT) * 2
                    val ar = AudioRecord(MediaRecorder.AudioSource.MIC, 16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, sz)
                    try { ar.setPreferredDevice(prefIn()) } catch (e: Exception) {}
                    ar.startRecording()
                    val b = ShortArray(1600); var hit = 0; var floor = 300.0
                    while (run && !micBusy && !confirming && hit < 2) {
                        val n = ar.read(b, 0, b.size); if (n <= 0) break
                        var s = 0.0; for (k in 0 until n) s += b[k] * b[k].toDouble()
                        val rms = Math.sqrt(s / n)
                        if (rms > maxOf(450.0, floor * 2.8)) hit++ else { hit = 0; floor = floor * 0.95 + rms * 0.05 }
                    }
                    ar.stop(); ar.release()
                    if (!run) break
                    if (micBusy || confirming || hit < 2) { Thread.sleep(150); continue }
                    val l = CountDownLatch(1)
                    listening = true
                    h.post { listen(!sessionActive) { l.countDown() } }
                    l.await(25, TimeUnit.SECONDS); listening = false; Thread.sleep(250)
                } catch (e: Exception) { Thread.sleep(2000) }
            }
        }.start()
    }

    private fun listen(wake: Boolean, done: () -> Unit) {
        sr?.destroy()
        val r = SpeechRecognizer.createSpeechRecognizer(this); sr = r
        val ri = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, if (flip) "ta-IN" else "en-IN")
            .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        flip = !flip
        r.setRecognitionListener(object : RecognitionListener {
            override fun onResults(b: Bundle) { r.destroy(); onText(b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull() ?: "", wake, done) }
            override fun onError(e: Int) { r.destroy(); Hook.level = 0f; hideOverlay(); done() }
            override fun onReadyForSpeech(p: Bundle?) {}; override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(v: Float) { Hook.level = ((v + 2f) / 12f).coerceIn(0f, 1f) }
            override fun onBufferReceived(b: ByteArray?) {}; override fun onEndOfSpeech() { Hook.level = 0f }; override fun onEvent(t: Int, b: Bundle?) {}
            // live text + instant badge: show as soon as "Maya" is heard, then keep updating with what the user says
            override fun onPartialResults(b: Bundle?) {
                val p = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.lowercase() ?: return
                if (p.isBlank()) return
                if (wake && keys.none { p.contains(it) }) return
                if ((paused || stopped) && !Regex("\\bun(hold|stop|mute)\\b").containsMatchIn(p)) return
                showOverlay(p)
            }
        })
        r.startListening(ri)
    }

    private fun onText(raw: String, wake: Boolean, done: () -> Unit) {
        val t = raw.lowercase().trim()
        if (wake) {
            val kw = keys.firstOrNull { t.contains(it) }
            val greeted = Regex("\\b(hey|hi|hay|ok|okay)\\b").containsMatchIn(t) || t.startsWith("maya") || t.startsWith("maaya") || t.startsWith("மாயா") || t.startsWith("மாய") || t.startsWith("ஏய்") || t.startsWith("ஹே")
            if (kw == null || !greeted) { hideOverlay(); done(); return }
            sessionActive = true
            val cmd = t.substringAfter(kw).trim()
            if (cmd.isBlank()) { showOverlay("Maya ready"); say("மாயா தயார். சொல்லுங்கள்."); done(); followUp() }
            else { execute(cmd); done(); if (sessionActive) followUp() }
        } else {
            val sleepCommand = listOf("maya sleep", "sleep maya", "மாயா தூங்கு", "தூங்கு மாயா", "மாயா ஓய்வெடு", "maya stop listening", "listening stop pannu", "listening niruthu").any { t.contains(it) }
            if (sleepCommand) {
                sessionActive = false
                say("சரி. மீண்டும் ஹே மாயா என்று அழைக்கவும்.")
                hideOverlay(); done(); return
            }
            execute(t); done(); if (sessionActive && run) followUp()
        }
    }

    private fun execute(t: String) {
        showOverlay(t)
        // "video / youtube / song" + pause/mute/stop is a MEDIA command, not a Maya command
        val media = Regex("\\b(youtube|video|song|music|reel|reels)\\b").containsMatchIn(t)
        val inCall = au.mode == AudioManager.MODE_IN_CALL || au.mode == AudioManager.MODE_IN_COMMUNICATION
        when {
            Regex("\\b(exit|quit)\\b").containsMatchIn(t) -> { run = false; hideOverlay(); stopSelf(); return }
            router.pendingActive() -> router.resolve(t)
            Regex("\\bunmute\\b").containsMatchIn(t) && !media -> { muted = false; if (inCall) au.isMicrophoneMute = false; say("Voice replies on Boss") }
            Regex("\\bunhold\\b").containsMatchIn(t) -> { paused = false; say("Resumed Boss") }
            Regex("\\bunstop\\b").containsMatchIn(t) -> { stopped = false; say("Ready Boss") }
            Regex("\\bpause\\b").containsMatchIn(t) && !media -> { paused = true; hideOverlay(); tts.stop(); cur?.stop(); return }
            Regex("\\bmute\\b").containsMatchIn(t) && !media && inCall -> { au.isMicrophoneMute = true; say("Mic mute pannitten Boss") }
            Regex("\\bmute\\b").containsMatchIn(t) && !media -> { muted = true; hideOverlay(); tts.stop(); cur?.stop(); return }
            Regex("\\b(stop|quiet|silent)\\b").containsMatchIn(t) && !media -> { stopped = true; tts.stop(); cur?.stop(); hideOverlay(); return }
            paused || stopped -> { hideOverlay(); return }
            else -> router.handle(t)
        }
        h.postDelayed({ hideOverlay() }, 4000)
    }

    override fun onDestroy() {
        run = false
        try { unregisterReceiver(ring) } catch (e: Exception) {}
        try { au.unregisterAudioDeviceCallback(devCb) } catch (e: Exception) {}
        sr?.destroy(); tts.shutdown(); hideOverlay(); super.onDestroy()
    }
}
