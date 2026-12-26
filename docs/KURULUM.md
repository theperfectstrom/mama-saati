# Kurulum Kılavuzu

Bu kılavuz iki senaryoyu kapsar:

1. **Yerel mod** — Firebase olmadan, tek cihazda hemen derlenip çalıştırma.
2. **Bulut modu** — Gerçek Firebase projesiyle çok cihazlı, canlı senkronizasyon.

Ayrıca APK derleme, cihaza kurulum ve sorun giderme adımlarını içerir.

> Mimari ve veri şeması için: [`ARCHITECTURE.md`](ARCHITECTURE.md)

---

## 1. Gereksinimler

| Bileşen | Sürüm / Not |
|---|---|
| JDK | 17 veya üzeri (Android Studio’nun dahili JBR’si önerilir) |
| Android SDK | `local.properties` içindeki `sdk.dir` ile tanımlı |
| Gradle | Depoda gelen wrapper (9.6.0) — ayrı kurulum gerekmez |
| Node.js | 20.x — yalnızca push Worker (Cloudflare) için |
| Firebase CLI | `npm i -g firebase-tools` — yalnızca bulut modu için |
| Cloudflare | Ücretsiz hesap + `npx wrangler` (push göndericisi) |
| Firebase planı | **Blaze gerekmez** — push için ücretsiz Cloudflare Worker kullanılır |

## 2. Yerel mod (Firebase’siz) — hemen çalıştır

Depodaki `app/google-services.json` **yer tutucudur** (`project_id = kedi-mama-placeholder`).
Uygulama bunu algılar, derlenir ve **yalnızca bu cihazda** çalışır; ekranlarda
“Bulut servisi (Firebase) yapılandırılmadı…” uyarısı görünür.

```powershell
cd kedi-mama

# Testleri çalıştır
.\gradlew.bat testDebugUnitTest

# Hata ayıklama APK'sı üret
.\gradlew.bat assembleDebug
```

Çıktı: `app\build\outputs\apk\debug\app-debug.apk`

Cihaza kurulum:

```powershell
adb install -r app\build\outputs\apk\debug\app-debug.apk
```

Yayın (release) derlemesi için imzalama gerekir; bkz. bölüm 9.

## 3. Firebase projesi oluşturma (bulut modu)

1. <https://console.firebase.google.com/> → **Add project**.
2. **Authentication → Sign-in method**:
   - **Email/Password**: Enable
   - **Anonymous**: Enable (isimle hızlı giriş için)
3. **Build → Firestore Database → Create database** (production mode).
4. **Project settings → General → Your apps → Add app → Android**:
   - **Package name**: `com.aile.kedimama` (tam bu ada sahip olmalı)
   - `google-services.json` dosyasını indir.
5. İndirilen dosyayı depo içindeki **`app/google-services.json`** ile **değiştir**
   (yer tutucuyu üzerine yaz).

> Uygulama, `project_id` alanı boş/`placeholder` içeriyorsa yerel modda kalır. Gerçek dosyayı
> yerleştirdikten sonra yeniden derleyin.

## 4. Firebase CLI ve proje bağlama

```bash
npm i -g firebase-tools
firebase login
```

Depo kökünde `.firebaserc` dosyasını gerçek proje kimliğinizle düzenleyin:

```json
{
  "projects": {
    "default": "sizin-firebase-proje-id"
  }
}
```

Alternatif olarak: `firebase use --add`

## 5. Güvenlik kuralları ve dizinler

```bash
firebase deploy --only firestore:rules
firebase deploy --only firestore:indexes
```

- `firestore.rules` — üyelik doğrulaması `users/{uid}.familyId` üzerinden yapılır (döngüsüz,
  hızlı). Üye olmayan kimse aile verisini okuyamaz/yazamaz.
- `firestore.indexes.json` — şu an boş; uygulama yalnızca tek alanlık (`whereIn("date")`) sorgu
  kullanır.

## 6. Push Worker (Cloudflare) dağıtımı — ücretsiz

FCM push bildirimleri için **Cloud Functions yerine ücretsiz bir Cloudflare Worker** kullanılır.
Böylece Firebase **Blaze** planı gerekmez. Worker, uygulamadan gelen isteği alır, Firebase ID
token'ını doğrular ve aile üyelerinin FCM token'larına data mesajı gönderir.

> **Operatör engeli:** Bazı mobil operatörler `*.workers.dev` alan adını SNI üzerinden engeller
> (aşağıdaki ayrıntıya bakın). Bu yüzden uygulama, Worker'a doğrudan değil, engellenmeyen bir
> **Vercel proxy'si** (`push-relay-vercel/`) üzerinden erişir. Proxy sır içermez; doğrulama yine
> Worker'da yapılır.

İki uç nokta:

| Uç nokta | Görev |
|---|---|
| `POST /notify` | Mama verildi / geri alındı olayını diğer üyelere iletir; `notifications/{opId}` defteriyle idempotency sağlar; geçersiz token'ları temizler. |
| `POST /member-removed` | Üye çıkarıldığında `users/{uid}.familyId` bağını servis hesabıyla temizler (`onMemberDeleted` eşdeğeri). |

Kurulum:

```powershell
cd push-worker
npm install

# Firebase servis hesabı anahtarını sır olarak ekle (repoda tutulmaz)
npx wrangler secret put SERVICE_ACCOUNT_JSON

# Dağıt
npx wrangler deploy
```

### Push proxy'si (operatör engelini aşmak için)

Uygulamanın işaret ettiği adres bu proxy'yi gösterir (`push-relay-vercel/`). Engellenmeyen bir
barındırıcıya (Vercel) dağıtılır ve isteği Worker'a iletir. Sır içermez.

```powershell
cd push-relay-vercel
npx vercel@latest deploy --prod --token=<VERCEL_TOKEN> --yes
```

Dağıtım çıktısındaki adresi uygulamaya yazın:
`app/src/main/java/com/aile/kedimama/data/remote/PushConfig.kt` → `WORKER_URL`
(proxy için sonuna `/api` eklenir, ör. `https://<proje>.vercel.app/api`).
Ardından APK'yı yeniden derleyin. `WORKER_URL` boş bırakılırsa push atlanır, uygulama yine çalışır.

Servis hesabı anahtarı: Firebase Console → **Project settings → Service accounts →
Generate new private key**. Bu anahtar yalnızca Worker sırrı olarak saklanır; **APK içine gömülmez**.

FCM veri mesajı anahtarları `app/.../notify/FcmService.kt` ile paylaşılan sözleşmedir:
`type, familyId, mealId, actorUid, actorName, catName, plannedTimeText`.

## 7. Bulut modunda derleme ve test

Gerçek `app/google-services.json` yerindeyken:

```powershell
.\gradlew.bat testDebugUnitTest
.\gradlew.bat assembleDebug
adb install -r app\build\outputs\apk\debug\app-debug.apk
```

## 8. Kurulum sonrası doğrulama (2 cihaz)

1. **1. cihaz**: Uygulamayı aç → kayıt ol → **Aile oluştur** (kedi adı, saat dilimi).
   Aile oluşturulunca örnek saatler otomatik gelir: **Sabah 08:00**, **Akşam 20:00**.
2. **Ayarlar → Mama saatleri**’nden saatleri düzenleyin.
3. **2. cihaz**: Ayrı bir hesapla giriş yap → **Davet kodu** ile katıl.
4. 1. cihazda bir öğün için **MAMA VERİLDİ** deyin.
   - 2. cihazda öğün **anında** yeşile döner ve bildirim gelir.
5. Aynı anda iki cihazda **MAMA VERİLDİ**’ye basın: yalnızca ilk yazan geçerli olur; diğerine
   “Bu öğün &lt;isim&gt; tarafından zaten mama verildi olarak işaretlenmiş.” bilgisi gösterilir.
6. Çevrimdışı testi: 2. cihazın ağını kapatın, mama verin (“Bekliyor, senkronize edilmedi”),
   ağı açın → `SyncWorker` işlemi sunucuya iletir.

## 9. Release APK imzalama

`app/build.gradle.kts` içindeki `release` bloğunda önerilen `signingConfig` henüz tanımlı değildir.
İmzalama için:

1. Keystore oluşturun (bir kez):

   ```bash
   keytool -genkeypair -v -keystore kedi-mama.jks -keyalg RSA -keysize 2048 -validity 10000 -alias kedi
   ```

2. Keystore bilgilerini `local.properties` veya ortam değişkenlerinden okuyup `signingConfigs`
   ekleyin (sır dosyalarını **depoya commit etmeyin**).
3. Derleyin:

   ```powershell
   .\gradlew.bat assembleRelease
   ```

   Çıktı: `app\build\outputs\apk\release\app-release.apk`

## 10. Sorun giderme

### “Bulut servisi (Firebase) yapılandırılmadı” uyarısı görünüyor

- `app/google-services.json` hâlâ yer tutucu olabilir. Gerçek dosyayla değiştirin.
- `project_id` alanı `placeholder` içermemeli ve `package_name` = `com.aile.kedimama` olmalı.
- Değişiklikten sonra **yeniden derleyin** (`.\gradlew.bat assembleDebug`).

### Testler `ClassNotFoundException: ...Test` ile başarısız oluyor

**Kök neden:** Windows’ta proje yolu Türkçe karakter içeriyorsa (ör. `Varsayılan Proje`) ve JDK 18+
`file.encoding` varsayılanı UTF-8 ise, Gradle test worker sınıf yolunu (`@argfile`) UTF-8 yazar;
fakat `java.exe` `@argfile`’ı yerel kodlamayla (`sun.jnu.encoding`, ör. `Cp1254`) okur. “Varsayılan”
kelimesindeki `ı` bozulur → sınıf yolu geçersiz olur → test sınıfı bulunamaz.

**Çözüm (depoda uygulanmıştır):** `gradle.properties` içinde JEP 400 `COMPAT` değeri:

```properties
org.gradle.jvmargs=-Xmx3072m -Dfile.encoding=COMPAT
```

`COMPAT`, `file.encoding`’i yerel (ANSI) kodlamaya eşitler; böylece yazma ve okuma kodlamaları
eşleşir. Değişiklikten sonra daemon’u yeniden başlatın:

```powershell
.\gradlew.bat --stop
.\gradlew.bat testDebugUnitTest
```

### `SCHEDULE_EXACT_ALARM` / kesin alarm

Android 12+’ta kesin alarm özel erişim gerektirir. **Ayarlar** ekranındaki kart sizi sistem
ayarlarına yönlendirir. Bu izin verilmezse hatırlatmalar kesin zaman yerine yaklaşık çalışabilir.

### Bildirimler gelmiyor

- **Android 13+**: İlk açılışta `POST_NOTIFICATIONS` istenir; vermezseniz Ayarlar’dan etkinleştirin.
- **Pil optimizasyonu**: Üretici (Xiaomi/Huawei/Samsung vb.) uygulamayı uyutabilir. Ayarlar
  ekranındaki pil optimizasyonu yönlendirmesini kullanın.
- Cihazı bir Firebase test mesajıyla doğrulayabilirsiniz (Console → Messaging).

### Push bildirimleri gelmiyor

- **Önce:** Firebase Console → Authentication → **Anonymous** açık olmalı (isimle hızlı giriş).
- **Worker:** `PushConfig.WORKER_URL` dolu muydu? Test: `https://<worker-yolu>/health` → `{"ok":true}`.
  (Uygulama artık doğrudan Worker yerine proxy'yi çağırır; proxy adresi `.../api` ile biter.)
- **Servis hesabı:** Worker sırrı `SERVICE_ACCOUNT_JSON` doğru mu? (FCM + Firestore izni gerekir.)
- **Token:** Her iki cihazda da aile üyesi belgesinde `fcmTokens` dolu olmalı (uygulamayı bir kez
  açıp giriş yapmak yeterlidir).
- Sunucu tarafını canlı izlemek için: `cd push-worker; npx wrangler tail`.
- **Operatör engeli (çözüldü):** Bazı mobil operatörler (ör. Türkiye’deki bazı hatlar) `*.workers.dev`
  ve `*.pages.dev` adreslerini SNI üzerinden engeller; bu durumda cihazdan Worker'a doğrudan erişim
  (`curl .../health`) başarısız olur (`000` / SSL hatası). Bu yüzden uygulama, engellenmeyen bir
  **Vercel proxy'si** (`push-relay-vercel/`) üzerinden erişir. Proxy'yi yeniden dağıtmanız gerekirse:
  `cd push-relay-vercel; npx vercel@latest deploy --prod --token=<TOKEN> --yes` ve çıkan adresi
  `PushConfig.WORKER_URL`'e (`.../api`) yazın. Engellenmeyen barındırıcılar: `vercel.app`, `netlify.app`,
  `deno.dev`, `onrender.com` (test edildi).

### Gradle daemon / bellek

Gerekirse `gradle.properties` içindeki `-Xmx3072m` değerini artırın. Yavaşlıkta:

```powershell
.\gradlew.bat --stop
Remove-Item .gradle -Recurse -Force     # yapılandırma önbelleğini temizler
```

## 11. Güvenlik notları

- Özel anahtar **APK içinde yok**; yalnızca istemciye özel olmayan `google-services.json` bulunur.
- FCM gönderme yetkisi **yalnızca Cloudflare Worker**’da (Firebase servis hesabı); anahtar Worker
  sırrı olarak saklanır, APK’ya gömülmez.
- `firestore.rules` ile aile üyeliği zorunludur; `members.fcmTokens` yalnız aynı aile üyelerince
  okunabilir.
- Geri almayı yalnızca işlemi yapan üye (`fedByUid == auth.uid`) veya `OWNER` yapabilir.
- Sır dosyaları (keystore, servis hesabı anahtarları) depoya commit edilmemelidir.

## 12. Güncelleme yayınlama (otomatik + zorunlu)

Uygulama, açılışta **`https://kedi-mama-takip.web.app/version.json`** adresini okur ve kurulu sürümle karşılaştırır:
`minVersionCode`'dan eskiyse **zorunlu** (uygulama kilitlenir), yalnız `versionCode`'dan eskiyse **isteğe bağlı**
güncelleme sunulur. Ağ yoksa hiçbir şey olmaz.

Yeni sürüm yayınlamak için:

1. `app/build.gradle.kts` içinde sürümü artır (`versionCode` **ve** `versionName`, örn. 1.0.5 / 6).
2. Şu komutu çalıştır (her şeyi o yapar: derle → `.bin` kopyala → sha256'lı `version.json` → Firebase Hosting):

   ```powershell
   .\tools\publish-update.ps1 -Notes "Kısa sürüm notu"
   ```

   - Varsayılan **zorunlu**: yeni sürümden eski **herkes** güncelleme ekranına düşer.
   - Sadece öneri olsun istersen: `.\tools\publish-update.ps1 -MinVersionCode 0 -Notes "..."`
   - APK'lar zaten derlenmişse: `-SkipBuild` ekle.

**Neden `.bin`?** Firebase Hosting'in ücretsiz (Spark) planı `.apk` gibi "çalıştırılabilir" uzantıları reddeder
(`Executable files are forbidden on the Spark billing plan`). Paketler `.bin` olarak yayınlanır; uygulama
indirdiğini yerelde `mama-pati-update.apk` adıyla kaydedip kurar.

**İki imza akışı:** Manifest hem `release` hem `debug` paketini taşır. Debug imzalı telefonlar
debug paketini, release imzalı telefonlar release paketini çeker. Böylece güncelleme her cihazda
**veri korunarak** (kaldır-kur olmadan) uygulanır.

**Android sınırı:** Sessiz kurulum yoktur; kullanıcı sistemin "Kur" ekranında bir kez onaylar. İlk seferde
"bilinmeyen kaynak" izni istenir (uygulama sizi ilgili ayar ekranına yönlendirir).

> Not: 1.0.3 ve öncesi sürümler güncelleyici içermez; her cihaza **bir kez elle** 1.0.4 kurulmalıdır. Sonrası otomatiktir.
