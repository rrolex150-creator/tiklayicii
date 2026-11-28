package com.mtfarm.bot

import android.os.SystemClock

data class Pt(val x: Int, val y: Int)

/** Kullanıcının oyun ekranında işaretleyeceği noktalar. */
object PointKeys {
    val all: List<Pair<String, String>> = listOf(
        "attack" to "Saldırı butonu",
        "pot" to "HP pot butonu",
        "skill1" to "Skill 1",
        "skill2" to "Skill 2",
        "skill3" to "Skill 3",
        "skill4" to "Skill 4",
        "joy" to "Joystick merkezi",
        "pickup" to "Toplama butonu",
        "hpL" to "HP barı SOL uç (dolu kısım)",
        "hpR" to "HP barı SAĞ uç"
    )
}

/** Şablon (görüntü tanıma) kategorileri. */
object TplCats {
    val all: List<Pair<String, String>> = listOf(
        "target" to "Hedef (metin taşı / canavar)",
        "loot" to "Yerdeki eşya",
        "dead" to "Canlan / Şehre dön butonu",
        "disc" to "Bağlantı koptu / Giriş butonu",
        "popup" to "Kapatılacak pencere / Tamam"
    )
}

class Stats {
    @Volatile var kills = 0
    @Volatile var deaths = 0
    @Volatile var loots = 0
    @Volatile var pots = 0
    @Volatile var timeouts = 0
    @Volatile var stuck = 0
    @Volatile var startedAt = SystemClock.elapsedRealtime()

    fun reset() {
        kills = 0; deaths = 0; loots = 0; pots = 0; timeouts = 0; stuck = 0
        startedAt = SystemClock.elapsedRealtime()
    }

    private fun minutes() = (SystemClock.elapsedRealtime() - startedAt) / 60000

    fun compact() = "🗡 $kills  ☠ $deaths  🎁 $loots  🧪 $pots"

    fun text() =
        "⏱ ${minutes()} dk | 🗡 Kırılan: $kills | ☠ Ölüm: $deaths | 🎁 Toplanan: $loots | " +
            "🧪 Pot: $pots | ⌛ Zaman aşımı: $timeouts | 🧱 Takılma: $stuck"
}
