# Ortak Kedi Mama Takip — Mimari ve Tasarım Sözleşmesi

> Bu belge, ürünün ve kodun üzerine inşa edildiği **tek doğruluk kaynağıdır (single source of truth)**.
> Kod bu belgeye uymak zorundadır; belge kod ile birlikte güncellenir.

## 1. Problem ve temel kural

Ailede birden fazla kişi aynı kedinin mama saatlerini takip eder. **Bir kişi "MAMA VERİLDİ" dediğinde
diğer tüm aile üyeleri bunu gerçek zamanlı görmeli** ve bildirim almalıdır. Aynı öğünün iki kez
işaretlenmesi güvenli biçimde engellenmelidir.

## 2. Teknoloji seçimleri ve gerekçeleri

| Katman | Seçim | Gerekçe |
|---|---|---|
| Android UI | Kotlin + Jetpack Compose (Material 3) | Bildirimsel, erişilebilir, Türkçe tipografi kolay |
| Mimari | MVVM + tek yönlü veri akışı (UDF) + Repository | Test edilebilirlik, net sorumluluklar |
| DI | Hilt 2.60.1 | Standart, KSP ile derleme zamanı |
| Yerel DB | Room 2.8 (önbellek + **outbox** kuyruğu) | Çevrimdışı çalışma ve kalıcılık |
| Tercihler | DataStore Preferences | Aile/üye seçimleri, alarm durumu |
| Kimlik | Firebase Authentication (E-posta/Şifre + Anonim hızlı giriş) | Sunucu taraflı kimlik, UID tabanlı güvenlik |
| Gerçek zamanlı DB | Cloud Firestore (snapshot listener) | Anlık senkronizasyon, kalıcı veri, çevrimdışı önbellek |
| Uzak bildirim | Firebase Cloud Messaging + Cloudflare Worker (ücretsiz gönderici) | Gönderim yetkisi sunucuda; APK’da sır yok |
| Uygulama içi hatırlatma | AlarmManager (kesin alarm) + WorkManager (yinelenen) | Uygulama kapalıyken güvenilirlik |
| Yapı taşı | Gradle 9.6 / AGP 9.4.1 / JDK 17 hedefi / compileSdk 37 | Kurulu zincir ile doğrulandı |

### Firebase neden tercih edildi?
Gerçek zamanlı senkronizasyon (`snapshot listener`), kalıcı veri, kimlik doğrulama ve uzaktan
bildirim tek platformda, istemciyi sunucu barındırmadan, ücretsiz katmanla sağlanıyor.
Alternatifler (Supabase, Ktor + PostgreSQL + WebSocket) aynı özellikleri verir ancak
**bir sunucu barındırma/DevOps yükü** getirir ve Android istemci için hazır çevrimdışı önbellek
sunmaz. Bu proje aile ölçeğinde olduğu için Firebase en düşük toplam maliyetlidir.

## 3. Veri şeması

### 3.1 Firestore (bulut / doğruluk kaynağı)

```
users/{uid}
    displayName: string
    familyId: string?
    updatedAt: timestamp

inviteCodes/{code}                      // get: herkese açık (list: kapalı)
    familyId: string
    createdAt: timestamp

families/{familyId}
    name: string
    catName: string
    catPhotoUrl: string?
    timezone: string                    // IANA, örn "Europe/Istanbul"
    ownerUid: string
    inviteCode: string                  // görüntüleme kolaylığı için
    createdAt: timestamp
    updatedAt: timestamp

    members/{uid}
        displayName: string
        role: "OWNER" | "MEMBER"
        joinedAt: timestamp
        notificationsEnabled: boolean
        fcmTokens: string[]             // yalnız aynı ailenin üyeleri okuyabilir

    schedules/{scheduleId}              // günlük tekrar eden mama saatleri
        hour: int                       // 0..23 (yerel saat)
        minute: int                     // 0..59
        label: string                   // "Sabah maması"
        enabled: boolean
        sortOrder: int

    meals/{mealId}                      // mealId = "{yyyy-MM-dd}_{scheduleId}" (deterministik)
        date: string                    // "2026-10-11" (aile saat dilimi)
        scheduleId: string
        plannedAt: timestamp            // epoch, yerel saate göre hesaplanmış
        status: "PENDING" | "FED" | "LATE"
        fedByUid: string?
        fedByName: string?
        fedAt: timestamp?
        updatedAt: timestamp
        fedOpId: string?                // idempotency anahtarı

        acks/{uid}                      // "Gördüm / OK"
            byName: string
            at: timestamp

    notifications/{mealId}              // Cloud Function'ın gönderim defteri (idempotency)
        type: "MEAL_FED" | "MEAL_UNDONE"
        actorName: string
        sent: boolean
        createdAt: timestamp
```

### 3.2 Room (yerel, çevrimdışı)

`families`, `members`, `schedules`, `meals`, `acks` → Firestore'un yerel yansıması.
`outbox` → **henüz sunucuya yazılmamış** mutasyonlar (kalıcı işlem kuyruğu).

`meals.pendingSync = 1` iken öğün ekranda **"Bekliyor (senkronize edilmedi)"** olarak işaretlenir;
asla "tamamlandı" gibi gösterilmez.

### 3.3 Öğün kimliği (deterministik)

`mealId = "${date}_${scheduleId}"` → aynı gün/saat için tek doküman; iki cihaz aynı anda
oluştursa bile çakışma olmaz (idempotent yazma).

## 4. Mama verildi iş akışı (atomik)

```
Kullanıcı → "MAMA VERİLDİ"
  1. Room'a iyimser yazım: status=FED, fedBy=ben, pendingSync=1  (anında UI)
  2. outbox'a MARK_FED satırı eklenir (kalıcı, süreç öldürülse bile kalır)
  3. SyncEngine.flush():
       Firestore.runTransaction { meal ->
         if (meal.status == FED)  -> Conflict(byName)      // eşzamanlı tıklama çözümü
         else meal.status = FED, fedByUid = auth.uid, fedAt = now, fedOpId = opId
       }
  4. Başarı:  pendingSync=0 + sunucudan gelen gerçek alanlar (fedByName/fedAt) yazılır
     Çakışma: pendingSync=0, sunucu değerleri yazılır, kullanıcıya bilgi verilir:
              "Bu öğün <isim> tarafından zaten mama verildi olarak işaretlenmiş."
     Ağ yok: outbox satırı kalır; WorkManager bağlantı gelince tekrar dener
```

- **Atomiklik:** Firestore `runTransaction` + güvenlik kuralları (compare-and-set).
- **Eşzamanlılık:** İlk yazan kazanır; ikinci istemci `FED` görür ve kullanıcıya bilgi gösterir.
- **Idempotency (bildirim):** FCM yalnızca `notifications/{mealId}` dokümanı **oluşturulurken**
  tetiklenir ve gönderim öncesi `sent=true` işaretlenir (transaction ile "claim").
- **Geri alma:** `UNDO_FED`. Firestore kuralı izin verir: `fedByUid == auth.uid` **veya** üye
  `role == "OWNER"`. Sunucu değerleri tüm ailelere yayılır.

## 5. Aile onayı (OK) sistemi

- `meals/{mealId}/acks/{uid}` yazımı yalnız kendi `uid`'si için serbest (kural ile).
- OK, **mama durumunu değiştirmez**; sadece "gördüm" kaydıdır.
- Home ekranında "Onaylayanlar / Bekleyenler" listesi realtime akar.

## 6. Yerel hatırlatma vs. uzak bildirim — çift bildirim engeli

| | Yerel (AlarmManager) | Uzak (FCM) |
|---|---|---|
| Tetikleyici | Aynı cihazda mama saati geldiğinde | Başka bir üye mama verdiğinde |
| Kanal | `reminder_channel` | `family_channel` |
| Bildirim ID | `stableId(mealId)` (aynı öğün → aynı ID, üzerine yazar) | `stableId(mealId, "fcm")` |
| Tekrar engeli | Alarm çalarken Room'dan öğün durumu okunur; **FED ise bildirim gösterilmez** | `notifications/{mealId}` dokümanı ile bir kez gönderilir |

Böylece aynı olay için **iki ayrı kanal** tasarlanır ve aynı öğün için ikinci bir hatırlatma
gönderilmez. Alarm tetiklendiğinde ayrıca yerel önbellek sunucu ile `pendingSync`'e bakılmaksızın
doğrulanır (uygulama açılışında `SyncEngine`).

## 7. Ekran listesi

| # | Ekran | Görev |
|---|---|---|
| 1 | `GateScreen` | Oturum/aile durumuna göre yönlendirme, çevrimdışı uyarısı |
| 2 | `AuthScreen` | Kayıt / giriş (e-posta veya "isimle hızlı giriş") |
| 3 | `FamilyScreen` | Aile oluştur / davet koduyla katıl |
| 4 | `HomeScreen` | Kedi adı+foto, bugünün öğünleri, geri sayım, MAMA VERİLDİ, onaylar, geçmiş özeti |
| 5 | `MealDetailScreen` | Bildirimden açılan öğün detayı: durum, kim verdi, kimler onayladı, OK, geri al |
| 6 | `ScheduleScreen` | Günlük mama saatleri (ekle/sil/düzenle), izin durumları |
| 7 | `HistoryScreen` | Günlük / haftalık / aylık geçmiş, plan vs. gerçek, kaçırılan/geciken |
| 8 | `MembersScreen` | Üyeler, roller, davet kodu/bağlantısı, görüldü durumları |
| 9 | `SettingsScreen` | İzinler (bildirim/alarm/pil), kedi bilgisi, bildirim tercihleri, çıkış |

Durum renkleri: **Bekliyor = nötr (gri/mavi)**, **Mama verildi = yeşil**, **Gecikti = turuncu/kırmızı**,
**Senkronize edilmedi = sarı + ikon**.

## 8. Çevrimdışı ve hata yönetimi

- Ağ yok → Room'daki son bilinen durum gösterilir + üst bantta "Çevrimdışı" uyarısı.
- Çevrimdışı mutasyon → outbox'a yazılır, `pendingSync` ile işaretlenir.
- Ağ gelince → `SyncWorker` (NetworkType.CONNECTED kısıtı) kuyruğu sırayla işler.
- Çakışma → kullanıcıya **Türkçe** anlaşılır mesaj; sunucu değeri kazanır.
- Tüm hatalar `AppException` → `toUserMessage()` ile Türkçe metne çevrilir.

## 9. Güvenlik

- Özel anahtar **APK içinde yok**; yalnızca `google-services.json` (genel istemci anahtarı) bulunur.
- FCM gönderme yetkisi **yalnızca Cloudflare Worker**’da (Firebase servis hesabı); anahtar Worker sırrıdır, APK’ya gömülmez.
- `firestore.rules` ile: aile üyesi olmayan hiç kimse o ailenin verisini okuyamaz/yazamaz.
- Yalnız `OWNER` veya işlemi yapan kişi geri alma yapabilir.

## 10. Geliştirme aşamaları (uygulanan)

1. Gereksinim + mimari + şema ✅ (bu belge)
2. Android projesi + backend bağlantısı ✅
3. Kayıt/giriş + aile grubu + davet ✅
4. Mama saatleri + ana ekran ✅
5. Mama verildi + gerçek zamanlı senkronizasyon ✅
6. Bildirim + OK/onay ✅
7. Yerel alarm + çevrimdışı + hata yönetimi ✅
8. Geçmiş + raporlar ✅
9. Güvenlik kuralları + eşzamanlılık ✅
10. APK + kurulum + test sonuçları ✅
