# Ortak Kedi Mama Takip

Ailenin aynı kedinin **mama saatlerini** gerçek zamanlı senkronize biçimde takip ettiği Android uygulaması.

Bir kişi **“MAMA VERİLDİ”** dediğinde, diğer tüm aile üyeleri bunu **anında** görür ve bildirim alır.
Aynı öğünün iki kez işaretlenmesi güvenli biçimde engellenir; ağ yokken bile işlemler kaybolmaz.

> Ayrıntılı tasarım ve veri sözleşmesi: [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md)
> Firebase kurulumu ve APK dağıtımı: [`docs/KURULUM.md`](docs/KURULUM.md)

---

## İçindekiler

- [Özellikler](#özellikler)
- [Durum renkleri](#durum-renkleri)
- [Ekranlar](#ekranlar)
- [Yerel mod ve bulut modu](#yerel-mod-ve-bulut-modu)
- [Teknoloji yığını](#teknoloji-yığını)
- [Hızlı başlangıç](#hızlı-başlangıç)
- [Proje yapısı](#proje-yapısı)
- [Testler](#testler)
- [Bilinen sınırlar](#bilinen-sınırlar)

---

## Özellikler

| | Özellik | Açıklama |
|---|---|---|
| 🔄 | **Gerçek zamanlı senkron** | Bir üye mama verdiğinde tüm cihazlar anında güncellenir (Firestore snapshot listener). |
| 🔔 | **Idempotent bildirim** | Push Worker (Cloudflare), gönderim defteri (`notifications/{opId}` + `sent=true`) ile aynı olayı bir kez iletir. |
| 🐾 | **Atomik “MAMA VERİLDİ”** | `runTransaction` + compare-and-set güvenlik kuralı; eşzamanlı çift tıklamada ilk yazan kazanır, diğer üyeye bilgi gösterilir. |
| 📴 | **Çevrimdışı outbox** | Ağ yokken mutasyonlar Room’daki kalıcı kuyruğa yazılır; bağlantı gelince `SyncWorker` sırayla uygular. |
| ↩️ | **Geri alma (UNDO)** | İşlemi yapan üye veya `OWNER` mama durumunu geri alabilir. |
| ✅ | **OK / onay sistemi** | Üyeler “gördüm” işaretler; mama durumu değişmez, sadece onay kaydı tutulur. |
| 📊 | **Geçmiş ve raporlar** | Bugün / 7 gün / 30 gün için mama verildi, gecikti, bekliyor istatistikleri. |
| ⏰ | **Kesin yerel alarm** | `AlarmManager` ile mama saati hatırlatması; öğün zaten verildiyse bildirim gösterilmez. |
| 👨‍👩‍👧 | **Aile ve davet** | Aile oluşturma, davet kodu ile katılma, üye listesi, rol ve üye çıkarma. |
| 🔐 | **Güvenlik** | Özel anahtar APK’da yok; FCM gönderimi yalnızca Cloudflare Worker’da (servis hesabı). Kurallar üyeliği `users/{uid}.familyId` üzerinden doğrular. |

## Durum renkleri

| Durum | Renk |
|---|---|
| Bekliyor | Nötr (gri / mavi) |
| Mama verildi | Yeşil |
| Gecikti | Turuncu / kırmızı |
| Senkronize edilmedi | Sarı + ikon |

## Ekranlar

<p align="center">
  <img src="docs/ekran/02-home.png" width="200" alt="Ana ekran">
  <img src="docs/ekran/03-meal-detail.png" width="200" alt="Öğün detayı">
  <img src="docs/ekran/04-schedule.png" width="200" alt="Mama saatleri">
  <img src="docs/ekran/06-members.png" width="200" alt="Üyeler">
</p>
<p align="center">
  <img src="docs/ekran/01-splash.png" width="200" alt="Açılış">
  <img src="docs/ekran/05-history.png" width="200" alt="Geçmiş">
  <img src="docs/ekran/07-settings.png" width="200" alt="Ayarlar">
  <img src="docs/ekran/08-about.png" width="200" alt="Hakkında">
</p>

1. **Gate** — Oturum/aile durumuna göre yönlendirme, çevrimdışı uyarısı
2. **Auth** — Kayıt / giriş (e-posta & şifre veya isimle hızlı giriş)
3. **Family** — Aile oluştur / davet koduyla katıl
4. **Home** — Kedi adı, bugünün öğünleri, geri sayım, “MAMA VERİLDİ”, onaylar
5. **MealDetail** — Bildirimden açılan öğün detayı: durum, kim verdi, kimler onayladı, OK, geri al
6. **Schedule** — Günlük mama saatleri (ekle / sil / düzenle) ve izin durumları
7. **History** — Günlük / haftalık / aylık geçmiş, plan vs. gerçek
8. **Members** — Üyeler, roller, davet kodu/bağlantısı
9. **Settings** — İzinler, kedi bilgisi, bildirim tercihleri, çıkış

## Yerel mod ve bulut modu

Uygulama **iki modda** çalışır ve hangi modda olduğunu arayüzde açıkça gösterir; asla sessizce
“senkronize” gibi davranmaz.

| | Yerel mod | Bulut modu |
|---|---|---|
| Koşul | Geçerli `google-services.json` yok (yer tutucu) | Gerçek Firebase projesi yapılandırılmış |
| Depolama | Yalnızca Room + DataStore (bu cihaz) | Firestore gerçek zamanlı + Room önbellek |
| Bildirim | Yerel alarm | Yerel alarm + FCM (diğer üyeler) |
| Arayüz | “Bulut servisi (Firebase) yapılandırılmadı…” uyarısı | “Bulut senkronizasyonu etkin” |

> Depo, yer tutucu `app/google-services.json` ile **derlenir ve çalışır**. Gerçek proje kimliği
> yerleştirilene kadar uygulama yerel moddadır. Çok cihazlı canlı senkron için gerçek
> `google-services.json` gerekir.

## Teknoloji yığını

| Katman | Seçim |
|---|---|
| Dil / UI | Kotlin + Jetpack Compose (Material 3) |
| Mimari | MVVM + tek yönlü veri akışı + Repository |
| DI | Hilt 2.60.1 (KSP) |
| Yerel DB | Room 2.8.5 (önbellek + outbox) |
| Tercihler | DataStore Preferences |
| Kimlik | Firebase Authentication |
| Gerçek zamanlı DB | Cloud Firestore |
| Uzak bildirim | Firebase Cloud Messaging + Cloudflare Worker (ücretsiz push göndericisi) |
| Zamanlama | AlarmManager (kesin alarm) + WorkManager |
| Yapı | Gradle 9.6.0 / AGP 9.4.1 / Kotlin 2.4.21 / compileSdk 37 / minSdk 26 |

## Hızlı başlangıç

Gereksinimler: **JDK 17+** (Android Studio’nun JBR’si yeterli) ve **Android SDK** (`local.properties`
içindeki `sdk.dir`). Gradle wrapper depoya dahildir.

```powershell
# Windows (PowerShell)
cd kedi-mama

# Hata ayıklama APK'sı
.\gradlew.bat assembleDebug

# Birim testleri
.\gradlew.bat testDebugUnitTest

# APK çıktısı:
# app\build\outputs\apk\debug\app-debug.apk
```

```bash
# macOS / Linux
cd kedi-mama
./gradlew assembleDebug
./gradlew testDebugUnitTest
```

Cihaza kurulum:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

> **Windows + Türkçe yol notu:** `gradle.properties` içinde `-Dfile.encoding=COMPAT` kullanılır.
> Bu, Gradle’ın test worker sınıf yolunu (`@argfile`) java launcher’ın okuduğu yerel kodlamayla
> yazmasını sağlar. Aksi hâlde proje yolu Türkçe karakter içerdiğinde (ör. `Varsayılan`) testler
> `ClassNotFoundException` ile başarısız olur. Ayrıntı: [KURULUM / Sorun giderme](docs/KURULUM.md#sorun-giderme).

## Proje yapısı

```
kedi-mama/
├─ app/                         Android uygulaması
│  ├─ src/main/java/com/aile/kedimama/
│  │  ├─ core/                  Zaman/biçimlendirme yardımcıları, rota sabitleri
│  │  ├─ data/
│  │  │  ├─ local/              Room (DAO, entity, outbox)
│  │  │  ├─ remote/             Firestore/FCM sarmalayıcıları, FirebaseHolder
│  │  │  ├─ repository/         İş kuralları (aile, öğün, saat, kimlik)
│  │  │  └─ sync/               SyncEngine + SyncWorker
│  │  ├─ di/                    Hilt modülleri ve AppEntryPoint
│  │  ├─ notify/                AlarmManager, FCM, bildirim aksiyonları
│  │  └─ ui/                    Compose ekranları + ViewModel’ler
│  ├─ src/test/                 Birim testleri (JUnit)
│  └─ google-services.json      Yer tutucu (gerçek proje ile değiştirilir)
├─ push-worker/                 Cloudflare Worker (ücretsiz FCM push göndericisi)
│  └─ src/index.ts              /notify, /member-removed + ID token doğrulama
├─ push-relay-vercel/           Vercel proxy (operatör engelini aşar; sır içermez)
├─ docs/
│  ├─ ARCHITECTURE.md           Tek doğruluk kaynağı (şema, akışlar)
│  └─ KURULUM.md                Firebase kurulumu + APK dağıtımı
├─ firestore.rules              Güvenlik kuralları
├─ firestore.indexes.json       Bileşik dizinler (şu an boş)
├─ firebase.json / .firebaserc  Firebase CLI yapılandırması
└─ gradlew / gradlew.bat        Gradle wrapper (9.6.0)
```

## Testler

```powershell
.\gradlew.bat testDebugUnitTest
```

JUnit testleri saf Kotlin mantığını (Android bağımlılığı olmadan) doğrular:

| Test | Kapsam |
|---|---|
| `TimeFormatTest` | Türkçe saat/süre biçimlendirme, yerel saat → `Instant` dönüşümü |
| `MealTest` | Deterministik öğün kimliği, durum geçişleri, gecikme hesabı |
| `FamilyInviteCodeTest` | Davet kodu üretme/doğrulama |
| `RoutesTest` | Navigasyon rota sabitleri ve derin bağlantı kalıbı |

Firestore güvenlik kuralları emülatörde test edilir (Node 20+ ve Java 11+ gerekir):

```sh
cd rules-test
npm install
npm test
```

## Bilinen sınırlar

- Gerçek Firebase projesi olmadan uygulama **yalnızca yerel moddadır** (çok cihazlı senkron yoktur).
- FCM push gönderimi, ücretsiz **Cloudflare Worker** ile yapılır (Blaze/Cloud Functions gerekmez).
  Operatör engelini aşmak için araya ücretsiz bir **Vercel proxy'si** (`push-relay-vercel/`) girer.
  Adres `PushConfig.WORKER_URL` içine yazılır; boşsa uygulama yine sorunsuz çalışır (push atlanır).
- `firestore.indexes.json` boş; uygulama yalnızca tek alanlık (`whereIn("date")`) sorgu kullanır.
  Farklı bir sorgu eklenirse bileşik dizin gerekebilir.
- Bildirimler cihaz üreticisinin pil optimizasyonundan etkilenebilir; Ayarlar ekranındaki izin
  yönlendirmeleri kullanılmalıdır.

## Lisans

[MIT](LICENSE). Uygulamadaki sesler proje için kaydedildi ve aynı lisansla gelir.
Kendi kurulumunuz için kendi Firebase projenizi açın ve `app/google-services.json` dosyasını ekleyin (bkz. [`docs/KURULUM.md`](docs/KURULUM.md)).
