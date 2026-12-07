package com.kakashi.jarvis
import android.app.*
import android.content.*
import android.os.Bundle
import org.json.*
import java.text.SimpleDateFormat
import java.util.*

/** Reminders: "anji manikku cloud ku poganum nu remind pannu", "10 minutes la ...", "5:30 pm ...". Survives reboot. */
object Rem {
    private val words = linkedMapOf("onnu" to 1, "ondru" to 1, "rendu" to 2, "moonu" to 3, "naalu" to 4, "anji" to 5, "aaru" to 6,
        "ezhu" to 7, "ettu" to 8, "onbadhu" to 9, "pathu" to 10, "pathinonnu" to 11, "panniradu" to 12, "pannirendu" to 12)

    fun fmt(at: Long): String = SimpleDateFormat("h:mm a", Locale.ENGLISH).format(Date(at))

    fun parse(t: String): Pair<Long, String>? {
        val now = Calendar.getInstance()
        val cal = Calendar.getInstance().apply { set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }
        var used: String? = null
        val rel = Regex("(\\d{1,3})\\s*(min|mins|minute|minutes|nimidam|nimisham|hour|hours|hr|hrs)\\b").find(t)
        if (rel != null) {
            val n = rel.groupValues[1].toInt(); val u = rel.groupValues[2]
            cal.add(if (u.startsWith("h")) Calendar.HOUR_OF_DAY else Calendar.MINUTE, n)
            used = rel.value
        } else {
            var h = -1; var m = 0
            val ab = Regex("(\\d{1,2})(?:[:.](\\d{2}))?\\s*(am|pm|mani|manikku|oclock|o'clock)?\\b").findAll(t)
                .firstOrNull { it.groupValues[2].isNotEmpty() || it.groupValues[3].isNotEmpty() }
            if (ab != null) {
                h = ab.groupValues[1].toInt(); m = ab.groupValues[2].toIntOrNull() ?: 0; used = ab.value
            } else {
                for ((w, n) in words) {
                    val r = Regex("\\b$w\\s+(mani|manikku)\\b").find(t)
                    if (r != null) { h = n; used = r.value; break }
                }
            }
            if (h < 0 || h > 23 || m > 59) return null
            val isPm = Regex("\\b(pm|evening|maalai|night|iravu|afternoon|madhiyam)\\b").containsMatchIn(t)
            val isAm = Regex("\\b(am|morning|kalai|kaalai)\\b").containsMatchIn(t)
            if (isPm && h < 12) h += 12
            if (isAm && h == 12) h = 0
            cal.set(Calendar.HOUR_OF_DAY, h % 24); cal.set(Calendar.MINUTE, m)
            if (!isPm && !isAm && h in 1..12) { var g = 0; while (cal.before(now) && g++ < 3) cal.add(Calendar.HOUR_OF_DAY, 12) }
            else if (cal.before(now)) cal.add(Calendar.DAY_OF_YEAR, 1)
        }
        var msg = t
        if (used != null) msg = msg.replace(used, " ")
        msg = msg.replace(Regex("\\b(jarvis|remind|reminder|pannu|panni|pannunga|ninaivu|ninaivupaduthu|manikku|mani|nu|kulla|la|aprom|me|in|at|am|pm)\\b"), " ")
            .replace(Regex("\\s+"), " ").trim()
        return Pair(cal.timeInMillis, msg)
    }

    fun add(c: Context, at: Long, msg: String) {
        val id = (System.currentTimeMillis() % 1000000000L).toInt()
        val spoken = "Boss, mani ${fmt(at)} aachi" + (if (msg.isBlank()) "" else ", $msg nu sonneenga")
        val sp = c.getSharedPreferences("p", 0)
        val arr = try { JSONArray(sp.getString("rems", "[]")) } catch (e: Exception) { JSONArray() }
        arr.put(JSONObject().put("id", id).put("at", at).put("s", spoken))
        sp.edit().putString("rems", arr.toString()).apply()
        schedule(c, id, at, spoken)
    }

    fun schedule(c: Context, id: Int, at: Long, spoken: String) {
        val am = c.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val fire = PendingIntent.getBroadcast(c, id, Intent(c, ReminderReceiver::class.java).putExtra("t", spoken).putExtra("id", id),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val show = PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        // setAlarmClock is exact, needs no extra permission, and may start the service from background on Android 12
        am.setAlarmClock(AlarmManager.AlarmClockInfo(at, show), fire)
    }

    fun done(c: Context, id: Int) {
        val sp = c.getSharedPreferences("p", 0)
        val arr = try { JSONArray(sp.getString("rems", "[]")) } catch (e: Exception) { return }
        val keep = JSONArray()
        for (i in 0 until arr.length()) { val o = arr.getJSONObject(i); if (o.getInt("id") != id) keep.put(o) }
        sp.edit().putString("rems", keep.toString()).apply()
    }

    fun restore(c: Context) {
        val sp = c.getSharedPreferences("p", 0)
        val arr = try { JSONArray(sp.getString("rems", "[]")) } catch (e: Exception) { return }
        val keep = JSONArray()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            if (o.getLong("at") > System.currentTimeMillis()) { keep.put(o); schedule(c, o.getInt("id"), o.getLong("at"), o.getString("s")) }
        }
        sp.edit().putString("rems", keep.toString()).apply()
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        Rem.done(c, i.getIntExtra("id", -1))
        c.startForegroundService(Intent(c, WakeService::class.java).setAction("speak").putExtra("t", i.getStringExtra("t")))
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) { if (i.action == Intent.ACTION_BOOT_COMPLETED) Rem.restore(c) }
}

/** "Jarvis unlock": wakes the screen and shows the PIN/fingerprint prompt. Android never lets an app bypass the lock. */
class UnlockActivity : Activity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val km = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        if (android.os.Build.VERSION.SDK_INT >= 26) {
            km.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
                override fun onDismissSucceeded() { finish() }
                override fun onDismissCancelled() { finish() }
                override fun onDismissError() { finish() }
            })
        } else finish()
    }
}
