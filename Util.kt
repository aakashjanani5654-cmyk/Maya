package com.kakashi.jarvis
import android.content.*
import android.graphics.*
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.*
import android.provider.MediaStore

object Hook {
    var pause: () -> Unit = {}      // internal mic hand-over (song finder); NOT the user's "pause"
    var resume: () -> Unit = {}
    var lastIn: String? = null
    var listen: () -> Unit = {}     // listen for a follow-up answer (confirmations)
    var hideOv: () -> Unit = {}     // hide the floating overlay (before screenshots)
    @Volatile var level: Float = 0f // mic level 0..1 for the wave animation
    @Volatile var err: String? = null // last AI error (shown to user instead of a vague message)
    @Volatile var lastSpoken: String? = null // last spoken reply for voice repeat
}

object Util {
    fun save(c: Context, name: String, mime: String, data: ByteArray): Uri? = try {
        val v = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name); put(MediaStore.MediaColumns.MIME_TYPE, mime)
            if (Build.VERSION.SDK_INT >= 29) put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
        }
        val col = if (Build.VERSION.SDK_INT >= 29) MediaStore.Downloads.EXTERNAL_CONTENT_URI else MediaStore.Files.getContentUri("external")
        val u = c.contentResolver.insert(col, v)!!
        c.contentResolver.openOutputStream(u)!!.use { it.write(data) }; u
    } catch (e: Exception) { null }

    fun pdf(c: Context, name: String, text: String): Uri? {
        val d = PdfDocument(); val p = Paint().apply { textSize = 13f; color = Color.BLACK }
        var n = 1; var page = d.startPage(PdfDocument.PageInfo.Builder(595, 842, n).create()); var y = 50f
        fun line(s: String) {
            if (y > 800f) { d.finishPage(page); n++; page = d.startPage(PdfDocument.PageInfo.Builder(595, 842, n).create()); y = 50f }
            page.canvas.drawText(s, 40f, y, p); y += 20f
        }
        for (para in text.split("\n")) {
            var s = para; if (s.isEmpty()) { line(""); continue }
            while (s.isNotEmpty()) { val k = p.breakText(s, true, 515f, null).coerceAtLeast(1); line(s.substring(0, k)); s = s.substring(k) }
        }
        d.finishPage(page)
        val bo = java.io.ByteArrayOutputStream(); d.writeTo(bo); d.close()
        return save(c, name, "application/pdf", bo.toByteArray())
    }

    fun latest(c: Context, video: Boolean): Uri? {
        val col = if (video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        c.contentResolver.query(col, arrayOf(MediaStore.MediaColumns._ID), null, null, "date_added DESC")?.use {
            if (it.moveToFirst()) return ContentUris.withAppendedId(col, it.getLong(0))
        }
        return null
    }

    fun latestAudio(c: Context): Uri? {
        val col = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        try {
            c.contentResolver.query(col, arrayOf(MediaStore.MediaColumns._ID), null, null, "date_added DESC")?.use {
                if (it.moveToFirst()) return ContentUris.withAppendedId(col, it.getLong(0))
            }
        } catch (e: Exception) {}
        return null
    }
}
