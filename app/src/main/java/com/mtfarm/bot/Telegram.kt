package com.mtfarm.bot

import android.graphics.Bitmap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Telegram bildirimi + uzaktan komut (/durum /dur /basla /ss). */
class Telegram(private val prefs: Prefs) {

    private fun ready() = prefs.tgToken.isNotBlank() && prefs.tgChat.isNotBlank()
    private fun url(method: String) = "https://api.telegram.org/bot${prefs.tgToken}/$method"

    suspend fun send(text: String) {
        if (!ready()) return
        withContext(Dispatchers.IO) {
            try {
                val c = URL(url("sendMessage")).openConnection() as HttpURLConnection
                c.requestMethod = "POST"
                c.doOutput = true
                c.connectTimeout = 8000
                c.readTimeout = 8000
                val body = "chat_id=" + URLEncoder.encode(prefs.tgChat, "UTF-8") +
                    "&text=" + URLEncoder.encode(text, "UTF-8")
                c.outputStream.use { it.write(body.toByteArray()) }
                c.responseCode
                c.disconnect()
            } catch (_: Exception) {
            }
        }
    }

    suspend fun sendPhoto(bmp: Bitmap, caption: String) {
        if (!ready()) return
        val jpg = ByteArrayOutputStream().also {
            val small = Bitmap.createScaledBitmap(bmp, bmp.width / 2, bmp.height / 2, true)
            small.compress(Bitmap.CompressFormat.JPEG, 70, it)
            small.recycle()
        }.toByteArray()
        withContext(Dispatchers.IO) {
            try {
                val boundary = "----mtfarm" + System.currentTimeMillis()
                val c = URL(url("sendPhoto")).openConnection() as HttpURLConnection
                c.requestMethod = "POST"
                c.doOutput = true
                c.connectTimeout = 10000
                c.readTimeout = 15000
                c.setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
                c.outputStream.use { os ->
                    fun field(name: String, value: String) {
                        os.write(("--$boundary\r\nContent-Disposition: form-data; name=\"$name\"\r\n\r\n$value\r\n").toByteArray())
                    }
                    field("chat_id", prefs.tgChat)
                    field("caption", caption)
                    os.write(("--$boundary\r\nContent-Disposition: form-data; name=\"photo\"; filename=\"ss.jpg\"\r\nContent-Type: image/jpeg\r\n\r\n").toByteArray())
                    os.write(jpg)
                    os.write("\r\n--$boundary--\r\n".toByteArray())
                }
                c.responseCode
                c.disconnect()
            } catch (_: Exception) {
            }
        }
    }

    /** Sadece ayarlanan chat id'den gelen ve bot başladıktan sonra yazılmış komutlar işlenir. */
    suspend fun poll(onCmd: suspend (String) -> Unit) {
        val startSec = System.currentTimeMillis() / 1000
        withContext(Dispatchers.IO) {
            var offset = 0L
            while (isActive) {
                if (!ready()) {
                    delay(5000)
                    continue
                }
                try {
                    val c = URL(url("getUpdates") + "?timeout=20&offset=$offset").openConnection() as HttpURLConnection
                    c.connectTimeout = 10000
                    c.readTimeout = 30000
                    val txt = c.inputStream.bufferedReader().readText()
                    c.disconnect()
                    val arr = JSONObject(txt).optJSONArray("result")
                    if (arr != null) {
                        for (i in 0 until arr.length()) {
                            val u = arr.getJSONObject(i)
                            offset = u.getLong("update_id") + 1
                            val msg = u.optJSONObject("message") ?: continue
                            if (msg.optLong("date") < startSec) continue
                            val chat = msg.getJSONObject("chat").get("id").toString()
                            if (chat != prefs.tgChat.trim()) continue
                            onCmd(msg.optString("text", ""))
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    delay(5000)
                }
            }
        }
    }
}
