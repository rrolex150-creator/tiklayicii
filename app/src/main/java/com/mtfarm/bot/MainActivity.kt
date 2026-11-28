package com.mtfarm.bot

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat

class MainActivity : ComponentActivity() {

    private lateinit var prefs: Prefs
    private lateinit var permView: TextView
    private lateinit var fToken: EditText
    private lateinit var fChat: EditText
    private lateinit var fThr: EditText
    private lateinit var fPot: EditText
    private lateinit var fMax: EditText
    private lateinit var fAtk: EditText
    private lateinit var fSkill: EditText
    private lateinit var fEngage: EditText
    private lateinit var cLoot: CheckBox
    private lateinit var cHuman: CheckBox
    private lateinit var cSwipe: CheckBox

    private val notifPerm = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    private val projLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val data = r.data
        if (r.resultCode == Activity.RESULT_OK && data != null) {
            val i = Intent(this, BotService::class.java)
                .setAction(BotService.ACTION_START)
                .putExtra("code", r.resultCode)
                .putExtra("data", data)
            ContextCompat.startForegroundService(this, i)
            Toast.makeText(this, "Hazır! Oyuna geç, ⚔ balonuna dokun.", Toast.LENGTH_LONG).show()
            moveTaskToBack(true)
        } else {
            Toast.makeText(this, "Ekran yakalama izni verilmedi", Toast.LENGTH_SHORT).show()
        }
    }

    private val MP = ViewGroup.LayoutParams.MATCH_PARENT
    private val WC = ViewGroup.LayoutParams.WRAP_CONTENT

    private fun d(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun label(text: String, size: Float = 13f, color: Int = 0xFFB0B0C0.toInt()): TextView {
        val t = TextView(this)
        t.text = text
        t.textSize = size
        t.setTextColor(color)
        val lp = LinearLayout.LayoutParams(MP, WC)
        lp.topMargin = d(10)
        t.layoutParams = lp
        return t
    }

    private fun field(parent: LinearLayout, title: String, value: String, numeric: Boolean): EditText {
        parent.addView(label(title))
        val e = EditText(this)
        e.setText(value)
        e.setTextColor(Color.WHITE)
        e.setHintTextColor(0xFF707080.toInt())
        e.textSize = 14f
        if (numeric) e.inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        else e.inputType = InputType.TYPE_CLASS_TEXT
        parent.addView(e, LinearLayout.LayoutParams(MP, WC))
        return e
    }

    private fun check(parent: LinearLayout, title: String, on: Boolean): CheckBox {
        val c = CheckBox(this)
        c.text = title
        c.isChecked = on
        c.setTextColor(Color.WHITE)
        parent.addView(c, LinearLayout.LayoutParams(MP, WC))
        return c
    }

    private fun button(parent: LinearLayout, title: String, color: Int, onClick: () -> Unit): Button {
        val b = Button(this)
        b.text = title
        b.isAllCaps = false
        b.setTextColor(Color.WHITE)
        b.setBackgroundColor(color)
        val lp = LinearLayout.LayoutParams(MP, WC)
        lp.topMargin = d(8)
        parent.addView(b, lp)
        b.setOnClickListener { onClick() }
        return b
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(d(18), d(24), d(18), d(32))
        root.setBackgroundColor(0xFF101018.toInt())

        root.addView(label("⚔ Metin Farm Bot", 24f, Color.WHITE))
        root.addView(label("Ekranı okuyup senin yerine dokunan, kök gerektirmeyen farm botu.", 13f))

        // --- izinler
        root.addView(label("1) İzinler", 16f, 0xFFCE93D8.toInt()))
        permView = label("", 13f, Color.WHITE)
        root.addView(permView)
        button(root, "Üstte gösterme iznini aç", 0xFF3A3A4D.toInt()) {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        }
        button(root, "Erişilebilirlik ayarlarını aç", 0xFF3A3A4D.toInt()) {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            Toast.makeText(this, "'Metin Farm Bot (dokunma)' servisini aç", Toast.LENGTH_LONG).show()
        }

        // --- ayarlar
        root.addView(label("2) Ayarlar", 16f, 0xFFCE93D8.toInt()))
        fThr = field(root, "Eşleşme hassasiyeti (0.50–0.95, düşük = daha toleranslı)", prefs.threshold.toString(), true)
        fPot = field(root, "HP % kaçın altında pot bas", prefs.potPercent.toString(), true)
        fAtk = field(root, "Saldırı butonuna basma aralığı (ms)", prefs.attackMs.toString(), true)
        fSkill = field(root, "Skill bekleme süresi (ms)", prefs.skillCdMs.toString(), true)
        fEngage = field(root, "Tek hedefte en fazla kaç saniye uğraş", prefs.engageTimeoutSec.toString(), true)
        fMax = field(root, "Kaç dakika sonra otomatik dur (0 = sınırsız)", prefs.maxMinutes.toString(), true)
        cLoot = check(root, "Yere düşen eşyaları topla", prefs.lootEnabled)
        cHuman = check(root, "İnsan gibi davran (rastgele gecikme, sapma, mola)", prefs.humanize)
        cSwipe = check(root, "Hedef yokken kamerayı çevir / yürü", prefs.searchSwipe)

        // --- telegram
        root.addView(label("3) Telegram (isteğe bağlı)", 16f, 0xFFCE93D8.toInt()))
        root.addView(label("@BotFather'dan bot aç, token'ı yapıştır. Chat ID için @userinfobot'a yaz. Komutlar: /durum /basla /dur /ss", 12f))
        fToken = field(root, "Bot token", prefs.tgToken, false)
        fChat = field(root, "Chat ID", prefs.tgChat, false)

        // --- başlat
        root.addView(label("4) Başlat", 16f, 0xFFCE93D8.toInt()))
        root.addView(label("Önce oyunu AÇ ve yatay/dikey son konumuna getir; sonra buradan başlat. Oyuna geçince ⚔ balonundan 'Şablon ekle' ve 'Nokta seç' ile botu tanıt.", 12f))
        button(root, "💾 Kaydet ve botu hazırla", 0xFF7B1FA2.toInt()) { startBot() }

        val scroll = ScrollView(this)
        scroll.setBackgroundColor(0xFF101018.toInt())
        scroll.addView(root)
        setContentView(scroll)

        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    override fun onResume() {
        super.onResume()
        val ov = Settings.canDrawOverlays(this)
        val acc = FarmAccessibilityService.instance != null
        permView.text = (if (ov) "✅" else "❌") + " Üstte gösterme\n" +
            (if (acc) "✅" else "❌") + " Erişilebilirlik (dokunma)"
    }

    private fun save() {
        prefs.threshold = fThr.text.toString().toFloatOrNull() ?: prefs.threshold
        prefs.potPercent = fPot.text.toString().toFloatOrNull()?.toInt() ?: prefs.potPercent
        prefs.attackMs = fAtk.text.toString().toFloatOrNull()?.toInt() ?: prefs.attackMs
        prefs.skillCdMs = fSkill.text.toString().toFloatOrNull()?.toInt() ?: prefs.skillCdMs
        prefs.engageTimeoutSec = fEngage.text.toString().toFloatOrNull()?.toInt() ?: prefs.engageTimeoutSec
        prefs.maxMinutes = fMax.text.toString().toFloatOrNull()?.toInt() ?: prefs.maxMinutes
        prefs.lootEnabled = cLoot.isChecked
        prefs.humanize = cHuman.isChecked
        prefs.searchSwipe = cSwipe.isChecked
        prefs.tgToken = fToken.text.toString()
        prefs.tgChat = fChat.text.toString()
    }

    private fun startBot() {
        save()
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Önce 'üstte gösterme' iznini ver", Toast.LENGTH_LONG).show()
            return
        }
        if (FarmAccessibilityService.instance == null) {
            Toast.makeText(this, "Önce erişilebilirlik servisini aç", Toast.LENGTH_LONG).show()
            return
        }
        val mpm = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        projLauncher.launch(mpm.createScreenCaptureIntent())
    }
}
