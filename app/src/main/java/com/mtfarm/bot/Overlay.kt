package com.mtfarm.bot

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.io.File
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Oyunun üstünde duran ⚔ balonu + kontrol paneli.
 * Şablon ve nokta seçimi, dondurulmuş ekran görüntüsü üzerinden yapılır.
 */
class Overlay(
    private val ctx: Context,
    private val svc: BotService,
    private val prefs: Prefs,
    private val capture: ScreenCapture,
    private val engine: BotEngine
) {
    private val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val ui = Handler(Looper.getMainLooper())
    private val dp = ctx.resources.displayMetrics.density
    private val tplDir = File(ctx.filesDir, "templates")

    private var bubble: TextView? = null
    private var bubbleLp: WindowManager.LayoutParams? = null
    private var panel: View? = null
    private var statusView: TextView? = null
    private var picker: View? = null
    private var bubbleGreen = false

    private val MP = ViewGroup.LayoutParams.MATCH_PARENT
    private val WC = ViewGroup.LayoutParams.WRAP_CONTENT

    private fun d(v: Int) = (v * dp).toInt()

    private fun params(w: Int, h: Int): WindowManager.LayoutParams {
        val flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        val lp = WindowManager.LayoutParams(
            w, h, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, flags, PixelFormat.TRANSLUCENT
        )
        lp.gravity = Gravity.TOP or Gravity.START
        if (Build.VERSION.SDK_INT >= 28) {
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        return lp
    }

    private fun rounded(color: Int, r: Int) = GradientDrawable().apply {
        cornerRadius = r.toFloat()
        setColor(color)
    }

    private fun oval(color: Int) = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(color)
    }

    private fun toast(msg: String) {
        Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()
    }

    // ------------------------------------------------------------- balon

    fun show() {
        ui.post { addBubble() }
    }

    private fun addBubble() {
        val b = TextView(ctx)
        b.text = "⚔"
        b.textSize = 20f
        b.gravity = Gravity.CENTER
        b.setTextColor(Color.WHITE)
        b.background = oval(0xCC7B1FA2.toInt())
        val lp = params(d(44), d(44))
        lp.x = d(6)
        lp.y = d(120)
        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        var moved = false
        b.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX; downY = e.rawY
                    startX = lp.x; startY = lp.y
                    moved = false
                }
                MotionEvent.ACTION_MOVE -> {
                    val mx = e.rawX - downX
                    val my = e.rawY - downY
                    if (abs(mx) > d(6) || abs(my) > d(6)) moved = true
                    if (moved) {
                        lp.x = startX + mx.toInt()
                        lp.y = startY + my.toInt()
                        try { wm.updateViewLayout(b, lp) } catch (_: Exception) {}
                    }
                }
                MotionEvent.ACTION_UP -> if (!moved) togglePanel()
            }
            true
        }
        wm.addView(b, lp)
        bubble = b
        bubbleLp = lp
    }

    fun setStatus(text: String) {
        ui.post {
            statusView?.text = text
            val green = engine.running
            if (green != bubbleGreen) {
                bubbleGreen = green
                bubble?.background = oval(if (green) 0xCC2E7D32.toInt() else 0xCC7B1FA2.toInt())
            }
        }
    }

    // ------------------------------------------------------------- panel

    private fun togglePanel() {
        if (panel != null) closePanel() else mainPage()
    }

    private fun closePanel() {
        panel?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        panel = null
        statusView = null
    }

    private fun btn(label: String, onClick: () -> Unit): Button {
        val b = Button(ctx)
        b.text = label
        b.textSize = 12f
        b.isAllCaps = false
        b.minHeight = 0
        b.minimumHeight = d(36)
        b.setTextColor(Color.WHITE)
        b.background = rounded(0xFF3A3A4D.toInt(), d(8))
        b.setPadding(d(8), d(4), d(8), d(4))
        val lp = LinearLayout.LayoutParams(MP, WC)
        lp.topMargin = d(4)
        b.layoutParams = lp
        b.setOnClickListener { onClick() }
        return b
    }

    private fun showPanel(header: String?, withStatus: Boolean, items: List<Pair<String, () -> Unit>>) {
        closePanel()
        val box = LinearLayout(ctx)
        box.orientation = LinearLayout.VERTICAL
        box.background = rounded(0xF01B1B24.toInt(), d(14))
        box.setPadding(d(10), d(10), d(10), d(10))
        if (header != null) {
            val h = TextView(ctx)
            h.text = header
            h.textSize = 13f
            h.setTextColor(Color.WHITE)
            box.addView(h)
        }
        if (withStatus) {
            val s = TextView(ctx)
            s.textSize = 12f
            s.setTextColor(0xFFB9F6CA.toInt())
            s.text = if (engine.running) "Çalışıyor…" else "Hazır"
            box.addView(s)
            statusView = s
        }
        for ((label, act) in items) box.addView(btn(label, act))

        val scroll = ScrollView(ctx)
        scroll.addView(box)

        val width = d(250)
        box.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        val maxH = (capture.height * 0.88).toInt()
        val h = min(box.measuredHeight, maxH)

        val lp = params(width, h)
        val blp = bubbleLp
        var x = (blp?.x ?: 0) + d(50)
        if (x + width > capture.width) x = max(0, (blp?.x ?: 0) - width - d(6))
        lp.x = x
        lp.y = max(0, min((blp?.y ?: 0), capture.height - h))
        wm.addView(scroll, lp)
        panel = scroll
    }

    private fun mainPage() {
        showPanel(null, true, listOf(
            (if (engine.running) "⏸ Durdur" else "▶ Başlat") to {
                svc.toggleEngine()
                closePanel() // bot çalışırken panel dokunuşları engellemesin
            },
            "📷 Şablon ekle" to { templatePage() },
            "📍 Nokta seç" to { pointPage() },
            "↩ Küçült" to { closePanel() },
            "⏻ Servisi kapat" to { svc.shutdown() }
        ))
    }

    private fun tplCount(cat: String): Int =
        tplDir.listFiles { f -> f.name.startsWith(cat + "_") }?.size ?: 0

    private fun templatePage() {
        val items = ArrayList<Pair<String, () -> Unit>>()
        for ((cat, label) in TplCats.all) {
            items.add("$label (${tplCount(cat)})" to { pickTemplate(cat, label) })
        }
        items.add("🗑 Hepsini sil" to {
            tplDir.listFiles()?.forEach { it.delete() }
            engine.reloadTemplates()
            toast("Şablonlar silindi")
            templatePage()
        })
        items.add("← Geri" to { mainPage() })
        showPanel("Şablon ekle: oyunda hedef görünürken seç", false, items)
    }

    private fun pointPage() {
        val items = ArrayList<Pair<String, () -> Unit>>()
        for ((key, label) in PointKeys.all) {
            val mark = if (prefs.getPoint(key) != null) "✓ " else ""
            items.add("$mark$label" to { pickPoint(key, label) })
        }
        items.add("← Geri" to { mainPage() })
        showPanel("Nokta seç: parmağı sürükle, bırakınca kaydolur", false, items)
    }

    // ------------------------------------------------------------- seçiciler

    private fun hideAll() {
        closePanel()
        bubble?.visibility = View.GONE
    }

    private fun restore() {
        bubble?.visibility = View.VISIBLE
        mainPage()
    }

    private fun pickTemplate(cat: String, label: String) {
        hideAll()
        ui.postDelayed({
            val bmp = capture.grab()
            if (bmp == null) {
                toast("Ekran görüntüsü alınamadı, tekrar dene")
                restore()
                return@postDelayed
            }
            showPicker(bmp, true, "$label — çerçeve çiz") { r ->
                if (r != null) saveTemplate(bmp, cat, r)
                bmp.recycle()
                restore()
            }
        }, 450)
    }

    private fun pickPoint(key: String, label: String) {
        hideAll()
        ui.postDelayed({
            val bmp = capture.grab()
            if (bmp == null) {
                toast("Ekran görüntüsü alınamadı, tekrar dene")
                restore()
                return@postDelayed
            }
            showPicker(bmp, false, "$label — dokun/sürükle") { r ->
                if (r != null) {
                    val x = r.left.toInt().coerceIn(0, bmp.width - 1)
                    val y = r.top.toInt().coerceIn(0, bmp.height - 1)
                    prefs.setPoint(key, Pt(x, y))
                    if (key == "hpL") prefs.hpColor = bmp.getPixel(x, y)
                    toast("Kaydedildi ($x, $y)")
                }
                bmp.recycle()
                restore()
            }
        }, 450)
    }

    private fun saveTemplate(bmp: Bitmap, cat: String, r: RectF) {
        val x = r.left.toInt().coerceIn(0, bmp.width - 1)
        val y = r.top.toInt().coerceIn(0, bmp.height - 1)
        val w = r.width().toInt().coerceAtMost(bmp.width - x)
        val h = r.height().toInt().coerceAtMost(bmp.height - y)
        if (w < 16 || h < 16) {
            toast("Çerçeve çok küçük")
            return
        }
        tplDir.mkdirs()
        val crop = Bitmap.createBitmap(bmp, x, y, w, h)
        val f = File(tplDir, "${cat}_${System.currentTimeMillis()}.png")
        f.outputStream().use { crop.compress(Bitmap.CompressFormat.PNG, 100, it) }
        crop.recycle()
        engine.reloadTemplates()
        toast("Şablon kaydedildi")
    }

    private fun showPicker(bmp: Bitmap, rectMode: Boolean, hint: String, done: (RectF?) -> Unit) {
        val v = PickerView(bmp, rectMode, hint) { r ->
            picker?.let { try { wm.removeView(it) } catch (_: Exception) {} }
            picker = null
            done(r)
        }
        val lp = params(MP, MP)
        lp.x = 0
        lp.y = 0
        wm.addView(v, lp)
        picker = v
    }

    private inner class PickerView(
        private val bmp: Bitmap,
        private val rectMode: Boolean,
        private val hint: String,
        private val done: (RectF?) -> Unit
    ) : View(ctx) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private var sx = 0f
        private var sy = 0f
        private var ex = 0f
        private var ey = 0f
        private var active = false
        private val cancelSize = d(56)

        override fun onDraw(c: Canvas) {
            c.drawBitmap(bmp, null, Rect(0, 0, width, height), null)
            paint.style = Paint.Style.FILL
            paint.color = 0x44000000
            c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)

            paint.color = 0xDD000000.toInt()
            c.drawRect(0f, 0f, width.toFloat(), d(34).toFloat(), paint)
            paint.color = Color.WHITE
            paint.textSize = d(13).toFloat()
            c.drawText(hint, d(10).toFloat(), d(22).toFloat(), paint)

            paint.color = 0xFFD32F2F.toInt()
            c.drawRect((width - cancelSize).toFloat(), 0f, width.toFloat(), d(34).toFloat(), paint)
            paint.color = Color.WHITE
            c.drawText("✖", (width - cancelSize / 2 - d(6)).toFloat(), d(22).toFloat(), paint)

            if (active) {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = d(2).toFloat()
                paint.color = 0xFF00E676.toInt()
                if (rectMode) {
                    c.drawRect(min(sx, ex), min(sy, ey), max(sx, ex), max(sy, ey), paint)
                } else {
                    c.drawLine(ex - d(24), ey, ex + d(24), ey, paint)
                    c.drawLine(ex, ey - d(24), ex, ey + d(24), paint)
                    c.drawCircle(ex, ey, d(10).toFloat(), paint)
                }
            }
        }

        override fun onTouchEvent(e: MotionEvent): Boolean {
            val x = e.x
            val y = e.y
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    if (x > width - cancelSize && y < d(34)) {
                        done(null)
                        return true
                    }
                    sx = x; sy = y; ex = x; ey = y
                    active = true
                }
                MotionEvent.ACTION_MOVE -> {
                    ex = x; ey = y
                }
                MotionEvent.ACTION_UP -> {
                    ex = x; ey = y
                    active = false
                    val fx = bmp.width.toFloat() / width
                    val fy = bmp.height.toFloat() / height
                    if (rectMode) {
                        val r = RectF(min(sx, ex) * fx, min(sy, ey) * fy, max(sx, ex) * fx, max(sy, ey) * fy)
                        if (r.width() < 16 || r.height() < 16) {
                            toast("Çerçeve çok küçük, tekrar çiz")
                            invalidate()
                            return true
                        }
                        done(r)
                    } else {
                        done(RectF(ex * fx, ey * fy, ex * fx, ey * fy))
                    }
                    return true
                }
            }
            invalidate()
            return true
        }
    }

    fun remove() {
        ui.post {
            closePanel()
            picker?.let { try { wm.removeView(it) } catch (_: Exception) {} }
            picker = null
            bubble?.let { try { wm.removeView(it) } catch (_: Exception) {} }
            bubble = null
        }
    }
}
