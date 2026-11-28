package com.mtfarm.bot

import android.content.Context
import android.graphics.Bitmap
import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.opencv.core.Mat
import java.io.File
import java.util.Random
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Farm botunun beyni. Ekranı okur, durum makinesiyle karar verir:
 *
 *   SEARCH  -> hedef (metin taşı/canavar) ara, en yakınını seç, dokun
 *   ENGAGE  -> saldır + skill döngüsü, hedef kayboldu mu kontrol et
 *   LOOT    -> yere düşenleri topla
 *
 * Her turda ayrıca: bağlantı koptu / öldün / pencere kapat, otomatik pot,
 * takılma tespiti, insan gibi gecikme-sapma ve rastgele molalar çalışır.
 */
class BotEngine(
    private val ctx: Context,
    private val prefs: Prefs,
    private val capture: ScreenCapture,
    private val tg: Telegram,
    private val onStatus: (String) -> Unit
) {
    enum class State { SEARCH, ENGAGE, LOOT }

    val stats = Stats()
    private var job: Job? = null
    val running: Boolean get() = job?.isActive == true

    private var tpls: Map<String, List<Template>> = emptyMap()
    private val tplDir = File(ctx.filesDir, "templates")
    private val rnd = Random()

    private var state = State.SEARCH
    private var stateSince = 0L
    private var target: Match? = null
    private var miss = 0
    private var lastCheck = 0L
    private var searchFails = 0
    private var lastPot = 0L
    private var lastAttack = 0L
    private val lastSkill = LongArray(4)
    private var prevSig: Mat? = null
    private var stillSince = 0L
    private var actions = 0
    private var nextBreak = 40
    private var discStreak = 0
    private var exploreToggle = false
    private var stopReason: String? = null

    private fun now() = SystemClock.elapsedRealtime()

    fun reloadTemplates() {
        val old = tpls
        tpls = Vision.loadTemplates(tplDir)
        for (list in old.values) for (t in list) t.release()
    }

    fun start(scope: CoroutineScope) {
        if (running) return
        reloadTemplates()
        if (tpls["target"].isNullOrEmpty()) {
            onStatus("Önce 'Şablon ekle → Hedef' ile metin taşını/canavarı tanıt.")
            return
        }
        stats.reset()
        stopReason = null
        job = scope.launch(Dispatchers.Default) {
            try {
                loop()
            } finally {
                prevSig?.release()
                prevSig = null
            }
        }
    }

    fun stop() {
        job?.cancel()
    }

    // ---------------------------------------------------------------- ana döngü

    private suspend fun CoroutineScope.loop() {
        val t0 = now()
        setState(State.SEARCH)
        target = null
        searchFails = 0
        stillSince = t0
        discStreak = 0
        actions = 0
        nextBreak = 35 + rnd.nextInt(55)
        tg.send("▶ Bot başladı")
        try {
            while (isActive) {
                val maxMin = prefs.maxMinutes
                if (maxMin > 0 && now() - t0 > maxMin * 60_000L) {
                    stopReason = "Süre doldu ($maxMin dk)"
                    break
                }
                if (stopReason != null) break
                if (FarmAccessibilityService.instance == null) {
                    onStatus("Erişilebilirlik servisi kapalı!")
                    delay(1500)
                    continue
                }
                val bmp = capture.grab()
                if (bmp == null) {
                    delay(300)
                    continue
                }
                var wait = 600L
                val gray = Vision.prepare(bmp)
                try {
                    wait = step(bmp, gray)
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    onStatus("Hata: ${e.javaClass.simpleName} ${e.message ?: ""}")
                    wait = 1500
                } finally {
                    gray.release()
                    bmp.recycle()
                }
                onStatus("${stateLabel()}\n${stats.compact()}")
                if (actions >= nextBreak) {
                    onStatus("Kısa mola…\n${stats.compact()}")
                    if (prefs.humanize) delay(2000L + rnd.nextInt(5000))
                    actions = 0
                    nextBreak = 35 + rnd.nextInt(55)
                }
                delay(humanize(wait))
            }
        } finally {
            val reason = stopReason ?: "Durduruldu"
            withContext(NonCancellable) {
                tg.send("⏹ $reason\n${stats.text()}")
            }
            onStatus("Durdu: $reason\n${stats.compact()}")
        }
    }

    private fun stateLabel() = when (state) {
        State.SEARCH -> "🔍 Hedef aranıyor"
        State.ENGAGE -> "⚔ Saldırıyor"
        State.LOOT -> "🎁 Eşya topluyor"
    }

    private fun setState(s: State) {
        state = s
        stateSince = now()
        if (s == State.ENGAGE) {
            miss = 0
            lastCheck = now() + 800
        }
        if (s == State.SEARCH) target = null
    }

    // ---------------------------------------------------------------- tek tur

    private suspend fun step(bmp: Bitmap, gray: Mat): Long {
        val thr = prefs.threshold.toDouble()
        val n = now()

        // --- bağlantı koptu / giriş ekranı
        val disc = tpls["disc"]
        if (disc != null) {
            val m = Vision.find(gray, disc, thr, 1)
            if (m.isNotEmpty()) {
                discStreak++
                tg.sendPhoto(bmp, "⚠ Bağlantı/giriş ekranı ($discStreak. deneme)")
                if (discStreak >= 4) {
                    stopReason = "Bağlantı geri gelmedi"
                    return 100
                }
                tapAt(m[0].x, m[0].y)
                return 6000
            }
            discStreak = 0
        }

        // --- öldün
        val dead = tpls["dead"]
        if (dead != null) {
            val m = Vision.find(gray, dead, thr, 1)
            if (m.isNotEmpty()) {
                stats.deaths++
                tg.sendPhoto(bmp, "☠ Öldün (toplam ${stats.deaths})")
                tapAt(m[0].x, m[0].y)
                setState(State.SEARCH)
                return 3500
            }
        }

        // --- açılan pencere / tamam
        val popup = tpls["popup"]
        if (popup != null) {
            val m = Vision.find(gray, popup, thr, 1)
            if (m.isNotEmpty()) {
                tapAt(m[0].x, m[0].y)
                return 900
            }
        }

        // --- otomatik pot
        val hp = hpRatio(bmp)
        if (hp != null && hp * 100 < prefs.potPercent && n - lastPot > 1600) {
            tapPoint("pot")
            lastPot = n
            stats.pots++
            return 350
        }

        // --- takılma tespiti (arama sırasında ekran uzun süre değişmiyorsa)
        val sig = Vision.signature(gray)
        val prev = prevSig
        if (prev != null) {
            if (Vision.diff(prev, sig) > 1.5) stillSince = n
            prev.release()
        }
        prevSig = sig
        if (state == State.SEARCH && n - stillSince > 25_000) {
            stats.stuck++
            stillSince = n
            tg.sendPhoto(bmp, "🧱 Takılma şüphesi, hareket ettiriliyor")
            explore()
            explore()
            return 800
        }

        return when (state) {
            State.SEARCH -> doSearch(gray, thr)
            State.ENGAGE -> doEngage(gray, thr, n)
            State.LOOT -> doLoot(gray, thr, n)
        }
    }

    private suspend fun doSearch(gray: Mat, thr: Double): Long {
        val list = tpls["target"] ?: return 1500
        val ms = Vision.find(gray, list, thr, 5)
        if (ms.isEmpty()) {
            searchFails++
            if (prefs.searchSwipe) explore()
            if (searchFails % 15 == 0) tg.send("🔍 Hedef bulunamıyor ($searchFails deneme). Konum/şablonu kontrol et.")
            return 900
        }
        searchFails = 0
        val cx = capture.width / 2.0
        val cy = capture.height / 2.0
        val best = ms.minByOrNull { hypot(it.x - cx, it.y - cy) } ?: ms[0]
        target = best
        tapAt(best.x, best.y)
        setState(State.ENGAGE)
        return 700
    }

    private suspend fun doEngage(gray: Mat, thr: Double, n: Long): Long {
        // hedef hala var mı?
        val list = tpls["target"]
        if (n - lastCheck > 1100 && list != null) {
            lastCheck = n
            val ms = Vision.find(gray, list, thr, 6)
            val t = target
            val near = if (t == null) null else ms.minByOrNull { hypot((it.x - t.x).toDouble(), (it.y - t.y).toDouble()) }
            if (near != null && t != null && hypot((near.x - t.x).toDouble(), (near.y - t.y).toDouble()) < 280) {
                target = near
                miss = 0
            } else {
                miss++
            }
            if (miss >= 2) {
                stats.kills++
                setState(if (prefs.lootEnabled) State.LOOT else State.SEARCH)
                return 500
            }
        }

        // zaman aşımı
        if (n - stateSince > prefs.engageTimeoutSec * 1000L) {
            stats.timeouts++
            setState(State.SEARCH)
            explore()
            return 600
        }

        // skill döngüsü (tur başına en fazla bir eylem)
        for (i in 0 until 4) {
            val p = prefs.getPoint("skill${i + 1}") ?: continue
            if (n - lastSkill[i] > prefs.skillCdMs + i * 250) {
                tapAt(p.x, p.y)
                lastSkill[i] = n
                return 450
            }
        }

        // normal saldırı
        if (n - lastAttack > prefs.attackMs) {
            lastAttack = n
            if (prefs.getPoint("attack") != null) tapPoint("attack")
            else target?.let { tapAt(it.x, it.y) }
        }
        return 300
    }

    private suspend fun doLoot(gray: Mat, thr: Double, n: Long): Long {
        // Eşyaların düşmesi için kısa bekleme
        if (n - stateSince < 900) return 300
        val list = tpls["loot"]
        if (list != null) {
            val ms = Vision.find(gray, list, thr, 4)
            for (m in ms) {
                tapAt(m.x, m.y)
                stats.loots++
                delay(humanize(380))
            }
        }
        if (prefs.getPoint("pickup") != null) tapPoint("pickup")
        setState(State.SEARCH)
        return 500
    }

    // ---------------------------------------------------------------- yardımcılar

    private fun hpRatio(bmp: Bitmap): Double? {
        val l = prefs.getPoint("hpL") ?: return null
        val r = prefs.getPoint("hpR") ?: return null
        val ref = prefs.hpColor
        if (ref == 0) return null
        val total = 40
        var ok = 0
        val y = ((l.y + r.y) / 2).coerceIn(0, bmp.height - 1)
        for (i in 0 until total) {
            val x = (l.x + (r.x - l.x) * i / (total - 1)).coerceIn(0, bmp.width - 1)
            if (Vision.colorDist(bmp.getPixel(x, y), ref) < 70) ok++
        }
        return ok.toDouble() / total
    }

    private fun humanize(ms: Long): Long {
        if (!prefs.humanize) return ms
        return (ms * (0.8 + rnd.nextDouble() * 0.45)).toLong()
    }

    private fun jit(v: Int, r: Int = 6): Int =
        if (prefs.humanize) v + rnd.nextInt(2 * r + 1) - r else v

    private suspend fun tapAt(x: Int, y: Int) {
        val s = FarmAccessibilityService.instance ?: return
        val cx = jit(x).coerceIn(1, capture.width - 2)
        val cy = jit(y).coerceIn(1, capture.height - 2)
        s.tap(cx.toFloat(), cy.toFloat(), 40L + rnd.nextInt(50))
        actions++
    }

    private suspend fun tapPoint(key: String) {
        val p = prefs.getPoint(key) ?: return
        tapAt(p.x, p.y)
    }

    /** Hedef yokken: kamerayı çevir veya joystick ile biraz yürü. */
    private suspend fun explore() {
        val s = FarmAccessibilityService.instance ?: return
        exploreToggle = !exploreToggle
        val w = capture.width
        val h = capture.height
        val joy = prefs.getPoint("joy")
        if (exploreToggle || joy == null) {
            val y = (h * 0.45 + rnd.nextInt(80)).toFloat()
            val x1 = (w * 0.62).toFloat()
            val dx = (if (rnd.nextBoolean()) 1 else -1) * (180 + rnd.nextInt(160))
            val x2 = (x1 + dx).coerceIn(10f, (w - 10).toFloat())
            s.swipe(x1, y, x2, y, 280L + rnd.nextInt(150))
        } else {
            val a = rnd.nextDouble() * Math.PI * 2
            val r = 120.0
            val x2 = (joy.x + cos(a) * r).toFloat().coerceIn(10f, (w - 10).toFloat())
            val y2 = (joy.y + sin(a) * r).toFloat().coerceIn(10f, (h - 10).toFloat())
            s.swipe(joy.x.toFloat(), joy.y.toFloat(), x2, y2, 700L + rnd.nextInt(900))
        }
        actions++
    }
}
