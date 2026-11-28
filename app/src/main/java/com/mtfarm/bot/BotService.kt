package com.mtfarm.bot

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.IntentCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** Ön plan servisi: ekran yakalama + motor + balon arayüz + Telegram. */
class BotService : Service() {

    companion object {
        const val ACTION_START = "com.mtfarm.bot.START"
        const val ACTION_STOP = "com.mtfarm.bot.STOP"
        private const val CHANNEL = "mtfarm"
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val main = Handler(Looper.getMainLooper())
    private var projection: MediaProjection? = null
    private var capture: ScreenCapture? = null
    private var engine: BotEngine? = null
    private var overlay: Overlay? = null
    private var prefs: Prefs? = null
    private var tg: Telegram? = null
    private var closed = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> shutdown()
            ACTION_START -> setup(intent)
        }
        return START_NOT_STICKY
    }

    private fun setup(intent: Intent) {
        if (engine != null) return
        createChannel()
        ServiceCompat.startForeground(
            this, 1, buildNotification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
        )

        val code = intent.getIntExtra("code", 0)
        val data = IntentCompat.getParcelableExtra(intent, "data", Intent::class.java)
        if (data == null) {
            shutdown()
            return
        }
        if (!Vision.init()) {
            Toast.makeText(this, "OpenCV yüklenemedi", Toast.LENGTH_LONG).show()
            shutdown()
            return
        }

        val p = Prefs(this)
        val t = Telegram(p)
        prefs = p
        tg = t

        val mpm = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val proj = mpm.getMediaProjection(code, data)
        proj.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() {
                shutdown()
            }
        }, main)
        projection = proj

        val cap = ScreenCapture(this, proj)
        cap.start()
        capture = cap

        val eng = BotEngine(this, p, cap, t) { s -> overlay?.setStatus(s) }
        eng.reloadTemplates()
        engine = eng

        val ov = Overlay(this, this, p, cap, eng)
        overlay = ov
        ov.show()

        scope.launch { t.poll { cmd -> onCommand(cmd) } }
    }

    private suspend fun onCommand(raw: String) {
        val t = tg ?: return
        val eng = engine ?: return
        val cmd = raw.trim().lowercase().substringBefore('@').substringBefore(' ')
        when (cmd) {
            "/durum" -> t.send((if (eng.running) "🟢 Çalışıyor\n" else "🔴 Durdu\n") + eng.stats.text())
            "/dur" -> {
                eng.stop()
                t.send("⏹ Durdurma komutu alındı")
            }
            "/basla" -> {
                if (eng.running) t.send("Zaten çalışıyor") else {
                    eng.start(scope)
                    t.send("▶ Başlatma komutu alındı")
                }
            }
            "/ss" -> {
                val b = capture?.grab()
                if (b != null) {
                    t.sendPhoto(b, "📸 Ekran")
                    b.recycle()
                }
            }
            "/yardim", "/start" -> t.send("Komutlar:\n/durum  /basla  /dur  /ss")
        }
    }

    /** Balon arayüzünden çağrılır. */
    fun toggleEngine() {
        val e = engine ?: return
        if (e.running) e.stop() else e.start(scope)
    }

    fun shutdown() {
        if (closed) return
        closed = true
        engine?.stop()
        val run = Runnable {
            overlay?.remove()
            capture?.stop()
            try { projection?.stop() } catch (_: Exception) {}
            scope.cancel()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
        if (Looper.myLooper() == Looper.getMainLooper()) run.run() else main.post(run)
    }

    override fun onDestroy() {
        shutdown()
        super.onDestroy()
    }

    private fun createChannel() {
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Bot", NotificationManager.IMPORTANCE_LOW))
    }

    private fun buildNotification(): Notification {
        val stop = PendingIntent.getService(
            this, 0,
            Intent(this, BotService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL)
            .setContentTitle("Metin Farm Bot")
            .setContentText("Hazır — oyundaki ⚔ balonundan yönet")
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setOngoing(true)
            .addAction(0, "Kapat", stop)
            .build()
    }
}
