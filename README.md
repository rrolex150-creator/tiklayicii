# ⚔ Metin Farm Bot (Android)

Ekranı okuyup senin yerine dokunan, **root gerektirmeyen** farm botu.
Oyunun belleğine dokunmaz; sadece ekrana bakar ve parmakla dokunur gibi çalışır.

## Neler yapar

| Özellik | Açıklama |
|---|---|
| Hedef bulma | Metin taşı / canavarı görüntü tanıma (OpenCV, 3 ölçekli şablon eşleştirme) ile bulur, merkeze en yakını seçer |
| Saldırı + skill | Saldırı butonuna basar, 4 skill'i bekleme süresine göre döndürür |
| Hedef takibi | Hedef kayboldu mu diye izler → kırıldı sayar |
| Eşya toplama | Yere düşen eşyaları şablonla bulup toplar (+ isteğe bağlı toplama butonu) |
| Otomatik pot | HP barını renkten okur, belirlediğin %'nin altında pot basar |
| Öldün / bağlantı | Canlan butonunu, bağlantı koptu/giriş ekranını, açılan pencereleri tanır ve halleder |
| Takılma tespiti | Ekran 25 sn değişmezse kamera çevirir / joystick ile yürür |
| İnsan gibi | Rastgele dokunma sapması, gecikme ve belirli aralıklarla kısa mola |
| Telegram | Ölüm, bağlantı, takılma anında ekran görüntüsüyle haber verir. `/durum /basla /dur /ss` |
| Süre sınırı | İstediğin dakikada kendiliğinden durur |

## APK nasıl alınır (telefonla da olur)

**Yol 1 – GitHub (bilgisayar gerekmez)**
1. GitHub'da boş bir repo aç, bu klasörün içindekileri yükle.
2. *Actions* sekmesi → **APK Derle** → *Run workflow*.
3. Bitince çıktıdaki `MetinFarmBot-apk` dosyasını indir, içinden `app-debug.apk`'yı kur.

**Yol 2 – Android Studio**
Klasörü aç → *Build → Build APK(s)*.

## İlk kurulum

1. Uygulamayı aç → **Üstte gösterme** ve **Erişilebilirlik** izinlerini ver
   (Erişilebilirlikte "Metin Farm Bot (dokunma)" servisini aç).
2. Oyunu aç, ekranı oynayacağın yöne getir (yatay/dikey), sonra uygulamaya dönüp
   **Kaydet ve botu hazırla** de.
3. Oyuna geç → ⚔ balonuna dokun:
   - **📷 Şablon ekle → Hedef**: Metin taşı (veya canavar) ekranda görünürken etrafına çerçeve çiz.
     Farklı açı/ışıkta 2–3 şablon eklemek tanımayı çok artırır.
   - İstersen **Yerdeki eşya**, **Canlan butonu**, **Bağlantı koptu butonu**, **Pencere/Tamam** şablonlarını da ekle.
   - **📍 Nokta seç**: Saldırı butonu, pot, skill'ler, joystick merkezi.
     HP barı için *SOL uç* (dolu kısımda) ve *SAĞ uç* noktalarını seç.
4. **▶ Başlat**. Bot çalışırken panel kendini kapatır; durdurmak için balona tekrar dokun.

## Ayar ipuçları

- Hedef bulunamıyorsa **hassasiyeti** 0.65–0.70'e düşür veya yeni açıdan şablon ekle.
- Yanlış yerlere basıyorsa hassasiyeti 0.80'e çıkar, şablonu daha sıkı kes.
- Şablonları ve noktaları **hangi yönde (yatay/dikey)** seçtiysen botu o yönde çalıştır.
- Bot çalışırken balon ve paneli oyunun önemli butonlarının üstüne koyma (dokunuşları engelleyebilir).
- Telefonda ekran kapanmasın; pil tasarrufu modunu uygulama için kapat.

## Önemli notlar

- Sunucuların çoğunda bot kullanımı kurallara aykırıdır ve hesap kapatılabilir. Riski sen üstleniyorsun.
- Bu kod bu ortamda **derlenip denenmedi** (Android SDK yok); ilk derlemede küçük bir hata çıkarsa
  hata mesajını gönder, düzeltilir. Oyunun kendi arayüzüne göre ince ayar (eşik, şablon) gerekir.
- Mimari: `BotEngine` (durum makinesi), `Vision` (OpenCV), `ScreenCapture` (MediaProjection),
  `FarmAccessibilityService` (dokunma), `Overlay` (balon/panel), `Telegram`.
