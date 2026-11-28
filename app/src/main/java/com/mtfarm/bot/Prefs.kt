package com.mtfarm.bot

import android.content.Context

class Prefs(ctx: Context) {
    private val sp = ctx.getSharedPreferences("mtfarm", Context.MODE_PRIVATE)

    var tgToken: String
        get() = sp.getString("tgToken", "") ?: ""
        set(v) = sp.edit().putString("tgToken", v.trim()).apply()

    var tgChat: String
        get() = sp.getString("tgChat", "") ?: ""
        set(v) = sp.edit().putString("tgChat", v.trim()).apply()

    /** Şablon eşleşme eşiği (0.50 - 0.95). Düşük = daha toleranslı. */
    var threshold: Float
        get() = sp.getFloat("threshold", 0.75f)
        set(v) = sp.edit().putFloat("threshold", v.coerceIn(0.5f, 0.97f)).apply()

    /** HP bu yüzdenin altına inince pot basılır. */
    var potPercent: Int
        get() = sp.getInt("potPercent", 45)
        set(v) = sp.edit().putInt("potPercent", v.coerceIn(1, 95)).apply()

    /** 0 = sınırsız. */
    var maxMinutes: Int
        get() = sp.getInt("maxMinutes", 0)
        set(v) = sp.edit().putInt("maxMinutes", v.coerceAtLeast(0)).apply()

    var attackMs: Int
        get() = sp.getInt("attackMs", 700)
        set(v) = sp.edit().putInt("attackMs", v.coerceIn(150, 5000)).apply()

    var skillCdMs: Int
        get() = sp.getInt("skillCdMs", 6000)
        set(v) = sp.edit().putInt("skillCdMs", v.coerceIn(500, 120000)).apply()

    var engageTimeoutSec: Int
        get() = sp.getInt("engageTimeoutSec", 50)
        set(v) = sp.edit().putInt("engageTimeoutSec", v.coerceIn(5, 600)).apply()

    var lootEnabled: Boolean
        get() = sp.getBoolean("loot", true)
        set(v) = sp.edit().putBoolean("loot", v).apply()

    var humanize: Boolean
        get() = sp.getBoolean("humanize", true)
        set(v) = sp.edit().putBoolean("humanize", v).apply()

    var searchSwipe: Boolean
        get() = sp.getBoolean("searchSwipe", true)
        set(v) = sp.edit().putBoolean("searchSwipe", v).apply()

    /** HP barının dolu halinin rengi (HP sol uç seçilirken otomatik kaydedilir). */
    var hpColor: Int
        get() = sp.getInt("hpColor", 0)
        set(v) = sp.edit().putInt("hpColor", v).apply()

    fun getPoint(key: String): Pt? {
        val s = sp.getString("pt_$key", null) ?: return null
        val p = s.split(",")
        if (p.size != 2) return null
        val x = p[0].toIntOrNull() ?: return null
        val y = p[1].toIntOrNull() ?: return null
        return Pt(x, y)
    }

    fun setPoint(key: String, p: Pt) {
        sp.edit().putString("pt_$key", "${p.x},${p.y}").apply()
    }
}
