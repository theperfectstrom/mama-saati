# Bildirim Sesleri — Doğrulanmış Envanter

Amaç: "Hangi bildirim tipi hangi kanal ve hangi sesi çalar?" sorusuna **tek** doğruluk kaynağından cevap vermek. AI ajanları ve geliştiriciler bu belgenin `NotificationChannels.kt` ile aynı olması gerektiğini varsayarak hareket etmelidir.

## Kural
- Her bildirim türü **en az bir kanal** kullanır; farklı türler farklı ses kullanmak zorunda değil ama kanal kimliği farklı olabilir.
- Android 8+ nedeniyle ses **kanal düzeyinde** ayarlanır; kanal oluşturulduktan sonra koddan değiştirilemez.
- Kanal kimlikleri sürümlü (`_v4`) ve türe özgü ise `_<tür>` içerir.
- `family_seen_*` **mutlaka** `goruldu.mp3` kullanır; hiçbir şekilde `kedi_sesi.mp3` ile **takas edilmemelidir**.

## Aktif Eşleme

| Bildirim Türü | Kod Yolu | Kanal Fonksiyonu | Aktif Kanal (CAT) | Ses (CAT) | Öncelik |
|---|---|---|---|---|---|
| **Hatırlatma (yerel)** | `NotificationHelper.showReminder` | `NotificationChannels.reminderChannelId(species)` | `reminder_cat_v4` | `R.raw.kedi_sesi` | HIGH |
| **Mama verildi (başka üye)** | `NotificationHelper.showMealFed` | `NotificationChannels.familyFedChannelId(species)` | `family_fed_cat_v4` | `R.raw.yeme_sesi` | HIGH |
| **Gördüm / "görüldü" onayı (MEAL_ACK)** | `NotificationHelper.showMealAck` | `NotificationChannels.familySeenChannelId(species)` | `family_seen_cat_v4` | `R.raw.goruldu` | DEFAULT (IMPORTANCE_DEFAULT) |
| **Geri alındı** | `NotificationHelper.showMealUndone` | `NotificationChannels.familySeenChannelId(species)` | `family_seen_cat_v4` | `R.raw.goruldu` | DEFAULT |
| **Test bildirimi** | `NotificationHelper.showTest` | `NotificationChannels.familyChannelId(species)` | `family_cat_v4` | `R.raw.kedi_sesi` | DEFAULT |
| **Yerel sonuç (düşük öncelik)** | `NotificationHelper.showLocalResult` | `NotificationChannels.SYNC` | `sync_channel_v4` | sistem (ses yok) | LOW |

## Kanal Oluşturma
- Kanallar `NotificationChannels.ensure()` içinde oluşturulur ve gerekirse eski kanalları temizler.
- Özel sesi tanımlı olmayan türler (CAT dışı) şu varsayılan kanalları kullanır: `reminder_default_v4`, `family_default_v4`, `family_fed_default_v4`, `family_seen_default_v4`.

## LEGACY Kuralı
`NotificationChannels.LEGACY` listesi yalnızca **gerçekten kullanılmayan** eski kanal kimliklerini içerir. Aktif kanal kimlikleri bu listeye eklenirse `ensure()` onları her uygulama açılışında silip yeniden oluşturur ve kullanıcının kanal tercihlerini sıfırlar.

## Testler
- `NotificationChannelsTest`: kanal kimlikleri, ses eşlemeleri ve LEGACY çakışmalarını **regresyon olarak kilitler**.
- `NotificationSoundAssetsTest`: `res/raw` ses dosyalarının **var olduğunu, makul boyutta ve sürede** olduğunu ve birbirinden farklı olduğunu doğrular (kod çözücü gerektirmez).
- `tools/check-sound-levels.ps1`: ses dosyalarının **gerçek ses yüksekliğini (LUFS)** ve süresini ffmpeg ile ölçer; çok sessiz/çok uzun dosyada hata verir. `tools/publish-update.ps1` bunu yayından **önce** çalıştırır (ihlalde yayın durur).
- Bu testlere yapılan bilinçli güncellemeler, testin doküman görevi gören iddialarını da güncellemeyi zorunlu kılar.

## Denetim Notu
AUDIT (PHASE 1) bulgusuna göre: `goruldu.mp3` kodda hiçbir yerde referans verilmeden yeni eklendi ve MEAL_ACK için ayrı `family_seen_*` kanalına bağlandı. Bu, "Gördüm" bildiriminin kedi sesiyle çalması sorununu, kanal/ses ayrımıyla düzeltir.

Ek düzeltme: "Geri alındı" (`NotificationHelper.showMealUndone`) bildirimi de `familyChannelId` yerine aynı `family_seen_*` kanalına (goruldu.mp3) taşındı; böylece "Verildi" bölümündeki geri alma bildirimi "Görüldü" ile **aynı sesi** çalar.

## Düzeltme (1.0.19) — "Mama verildi" bildirimi sessizdi

**Kök neden (PHASE 1'de doğrulandı):** Kanal kimliği (`family_fed_cat_v4`), kanal ses URI'si, önem derecesi ve FCM yönlendirmesi **doğruydu**. Sorun dosyanın **kendisiydi**: `res/raw/yeme_sesi.mp3` 59.32 saniye uzunluğunda ve entegre ses yüksekliği **-37.8 LUFS** idi; çalışan diğer sesler `goruldu.mp3` -10.8 LUFS, `kedi_sesi.mp3` -13.6 LUFS. Yani bildirim **geliyordu ama pratikte duyulmuyordu** (1.0.14'ten itibaren).

**Düzeltme:** `res/raw/yeme_sesi.mp3` **aynı dosya adıyla** duyulabilir bir sesle değiştirildi. Kaynak: mevcut kaydın en iyi ~3.1 saniyelik bölümü (high-pass + gürültü azaltma + fade + limiter). Sonuç: **-14.0 LUFS**, tepe **-2.0 dBTP**, **3.10 s** (çalışan seslerle aynı aralık).

**Neden yeni kanal kimliği GEREKMEDİ:** Android, kanalın ses **URI'sini** saklar (`android.resource://com.aile.kedimama/2131492867` = `raw/yeme_sesi`). Kaynak kimliği (`0x7f0c0003`) ve kanal kimliği (`family_fed_cat_v4`) değişmedi; bu yüzden dosya içeriği güncellenince mevcut kanal yeni sesi çalar. Kullanıcı bildirim ayarları **sıfırlanmaz**, `NotificationChannels.kt` / `LEGACY` **değişmez**.

**Yedek / geri dönüş:** Düzeltme öncesi (sessiz) dosya yayınlanmış APK'ların içinde durur: `hosting/_backup_v18/mama-pati-release.bin` içindeki `res/Nu.mp3` (sha256 `24e680e5ac46917a7a8ef07c1abc318cc316519b9ba09867c01e6aed40afd79a`).

## Düzeltme (1.0.20) — "Mama verildi" sesi doğal değildi

**Kök neden:** 1.0.19'da dosya artık **duyuluyordu** ama doğal değildi. Sorun segmentte değil **işlemede**ydi: ses **+56 dB ham kazançla** yükseltilmiş, ardından ~19 dB'lik limiter kırpması uygulanmıştı. Ham kazanç, özgün kaydın gürültü tabanını **-67.2 dBFS'ten -22.5 dBFS'e** çıkardı; bu yüzden bildirim "gürültülü/yapay" duyuluyordu.

**Düzeltme:** `res/raw/yeme_sesi.mp3` **aynı dosya adıyla** yeniden işlenmiş sesle değiştirildi. Ses yüksekliği artık ham kazançla değil, **kompresör + güvenlik limiteri** dengesiyle sağlandı. Aynı muhafazakâr zincir dört adaya uygulandı (bkz. `tools/audio-candidates/README.md`):

- `highpass=f=70` → `afftdn=nr=8` (hafif gürültü azaltma) → `acompressor=threshold=-16:ratio=3:attack=3:release=250:knee=8` (yalnızca tepe tıraşlama) → saf kazanç → `alimiter` (gerçek tepe ≤ -1 dBTP) → yalnızca sessiz bölgelerde fade.
- Seçilen aday: **C** (kaynak bölüm 25.95–27.47 s), stereo 44.1 kHz 256 kb/s.
- Sonuç: **-16.6 LUFS**, gerçek tepe **-2.1 dBTP**, **1.52 s**, gürültü tabanı **-36.7 dBFS** (p10) — 1.0.19'a göre **~14 dB daha düşük** gürültü tabanı. Sessizlik bölgeleri tamamen bastırıldı.

**DİNLEME YAPILMADI:** Aday sesler **kulakla dinlenmedi**; seçim yalnızca objektif ölçümlere (LUFS, gerçek tepe, gürültü tabanı, limiter işi, süre) dayanır. **Doğallık ve fiziksel cihazda duyulabilirlik doğrulanmadı** (bkz. AGENTS.md → Cihaz Testi). Dört adayın tamamı `tools/audio-candidates/` altında dinleme için saklanır.

**Neden yeni kanal kimliği GEREKMEDİ:** 1.0.19'daki gerekçenin aynısı — kanal ses **URI'sini** (`android.resource://com.aile.kedimama/...` = `raw/yeme_sesi`) saklar; kaynak kimliği (`0x7f0c0003`) ve kanal kimliği (`family_fed_cat_v4`) değişmedi. `NotificationChannels.kt`, `NotificationHelper`, `FcmService`, `LEGACY`, `goruldu.mp3`, `kedi_sesi.mp3` ve yönlendirme **değişmedi**.

**Yedek / geri dönüş:**
- 1.0.19'da yayınlanan (yapay/gürültülü) dosya: `tools/audio-originals/yeme_sesi.v1.0.19-shipped.mp3` (sha256 `8ee10653c6...4638a756`).
- 1.0.19'un canlı APK'ları + `version.json`: `hosting/_backup_v20/`.
- Özgün kayıt: `tools/audio-originals/yeme_sesi.original.mp3` (sha256 `24e680e5ac...40afd79a`).
- Bu sürümde konan dosya: `tools/audio-originals/yeme_sesi.v1.0.20-selected.mp3` (sha256 `c207e74558...d75561f6`).
