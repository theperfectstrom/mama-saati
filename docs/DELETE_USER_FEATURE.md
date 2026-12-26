# Sahip → Kullanıcı Silme (Hesap Silme)

> Hedef sürüm: **1.0.18** (versionCode 19). Sunucu tarafı **yayınlandı**
> (Cloudflare Worker `kedi-mama-push`, 2026-10-16); uygulama sürümü ile birlikte
> çıkar. Ayrıntı: "Yayın durumu".

## Ne yapar

Aile **sahibi**, "Üyeler" ekranından **başka bir üyenin hesabını kalıcı olarak
siler**. Silinen kayıtlar:

1. `families/{familyId}/members/{uid}` — aile üyeliği
2. `users/{uid}` — kullanıcı profili
3. **Firebase Authentication hesabı** — kullanıcı artık giriş yapamaz

Silinen kullanıcının geçmiş öğün kayıtları (`fedByUid`/`fedByName` denormalize
metin olarak tutulduğundan) bozulmaz; aile geçmişi korunur.

## Yetki modeli (savunma katmanlı)

| Katman | Kural | Nerede |
|---|---|---|
| Arayüz | Sil düğmesi yalnızca sahibe ve **kendisi dışındaki** üyelere görünür | `ui/members/MembersScreen.kt` → `canDeleteMember()` |
| Firestore kuralları | `members/{uid}` silme: kendisi **veya** `isOwnerOf(familyId)` | `firestore.rules` |
| Sunucu (aktif) | Giriş + çağıranın rolü `OWNER` + hedef var olan üye + hedef `OWNER` değil + kendini silme yasağı | `push-worker/src/deleteMemberPolicy.ts` |

Arayüz katmanı yalnızca kolaylıktır; **asıl yetki sunucuda** doğrulanır. Normal bir
üye çağrıyı doğrudan (arayüzü atlayarak) yapsa bile `403` alır.

## Mimari (aktif yol)

Silme istemcide **yapılmaz**; Firebase Authentication hesabını silmek yönetici
yetkisi gerektirir ve APK'da yönetici sırrı bulunmaz. Akış:

```
uygulama
  → POST https://push-relay-vercel.vercel.app/api/member-removed
    Authorization: Bearer <Firebase ID token>
    { familyId, targetUid, deleteAccount: true }
  → (Vercel Edge proxy, sırsız)  →  Cloudflare Worker
  → Worker: ID token doğrula → rol kontrolü → servis hesabıyla Auth + Firestore sil
```

`/member-removed` iki modda çalışır (geriye dönük uyumlu):

- `{ familyId, targetUid }` → yalnızca `users/{uid}.familyId` bağını temizler
  (ayrılma / üye çıkarma). **Eski davranış korunur.**
- `{ familyId, targetUid, deleteAccount: true }` → **sahip** başka bir üyenin
  hesabını tamamen siler. Yeni davranış.

### Sunucu yanıt sözleşmesi

| HTTP | Gövde | Anlamı | Uygulama mesajı |
|---|---|---|---|
| 200 | `{"deleted":true}` | Hesap (Auth + üyelik + profil) silindi | Başarı |
| 401 | `{"error":"unauthorized"}` | Oturum yok/geçersiz | "Oturumunuz doğrulanamadı…" |
| 403 | `{"error":"owner_required"}` | Çağıran sahip değil | "Bu işlemi yalnızca aile sahibi yapabilir." |
| 403 | `{"error":"self_delete_forbidden"}` | Sahip kendini silmeye çalıştı | "Sahip kendi hesabını bu yolla silemez." |
| 403 | `{"error":"owner_protected"}` | Hedef `OWNER` rolünde | "Aile sahibinin hesabı bu yolla silinemez." |
| 404 | `{"error":"member_not_found"}` | Hedef bu ailenin üyesi değil | "Kullanıcı bu ailede bulunamadı…" |
| 400 | `{"error":"bad_request"}` | Eksik parametre | "Geçersiz silme isteği." |
| 500 | `{"error":"auth_delete_failed"}` | Auth hesabı silinemedi | "Hesap silinemedi. Lütfen tekrar deneyin." |

**Sessiz geri düşme yoktur:** Auth silme başarısız olursa `500` döner ve
Firestore kayıtlarına **dokunulmaz** (tutarlı durum korunur).

## Dosyalar

- `push-worker/src/deleteMemberPolicy.ts` — saf yetki kararı (test edilebilir).
- `push-worker/src/deleteMemberPolicy.test.ts` — yetki birim testleri (8 senaryo).
- `push-worker/src/index.ts` — `/member-removed` uç noktası; `fsDelete`,
  `deleteAuthUser` (Identity Toolkit Admin REST), `SCOPE`'a `identitytoolkit`.
- `app/.../data/remote/AccountRemote.kt` — Worker'a HTTP çağrısı + hata eşlemesi.
- `app/.../data/repository/FamilyRepository.kt` → `deleteMemberAccount(uid)`.
- `app/.../data/remote/FamilyRemote.kt` — eski `removeMember` (yalnızca üyelik)
  kaldırıldı; yerini hesap silme aldı.
- `app/.../core/AppException.kt` → `Rejected` — sunucunun reddini gösterir.
- `app/.../ui/members/MembersViewModel.kt` → `deleteMember(member)`.
- `app/.../ui/members/MembersScreen.kt` — onay diyaloğu + `canDeleteMember()`.
- `app/src/test/.../ui/members/MembersPermissionTest.kt` — arayüz kuralı testi.
- `functions/src/deleteMemberPolicy.ts` / `index.ts` — **alternatif** uygulama
  (callable). Projede Cloud Functions yayınlanamadığı için (Spark planı) aktif
  yol **Worker**'dır; bu kod ileride Blaze'a geçilirse hazırdır.

`firestore.rules` **değişmedi**: üye silme yetkisi zaten sahip/kendisi ile
sınırlıydı (`allow delete: if isSignedIn() && (request.auth.uid == uid || isOwnerOf(familyId))`).

## Yayın durumu

- **Worker yayınlandı:** `kedi-mama-push`, sürüm `9e0d8486-fb35-4049-8c0f-1b7ee7688b20`
  (2026-10-16). Önceki sürüm (geri dönüş hedefi): `c7bb6213-8f58-44be-9618-099a54f0d432`.
- **Cloud Function yayınlanamadı:** proje **Spark (ücretsiz)** planında; v2
  fonksiyonlar **Blaze** gerektiriyor. Bu yüzden uygulama Worker'a bağlandı.
- Sıra: **önce sunucu (yayınlandı), sonra uygulama sürümü.**

## Testler

### Otomatik (emülatörsüz)

```powershell
# Sunucu yetki kararı (8 senaryo: sahip/üye/anonim/kendini silme/hedef/eksik parametre)
cd push-worker ; npm test ; npm run typecheck

# Uygulama (arayüz kuralı + regresyon)
cd .. ; .\gradlew.bat :app:testDebugUnitTest
```

Beklenen: `push-worker` → 8/8 ve typecheck temiz; `app` → 40/40
(`MembersPermissionTest` 3 test).

### Üretim uçtan uca (2026-10-16'da çalıştırıldı — 8/8 PASS)

Gerçek üretim arka ucuna (`push-relay-vercel.vercel.app/api/member-removed`),
yalnızca geçici hesaplarla, sonra temizlenerek:

| # | Senaryo | Beklenen | Sonuç |
|---|---|---|---|
| T1 | Sahip → üye **tam hesap silme** | 200; Auth + üyelik + `users/{uid}` gider | PASS |
| T1b | Sahibin kendi hesabı/üyeliği bozulmaz | sağlam | PASS |
| T2 | **Normal üye → sahip** (doğrudan arka uç çağrısı) | 403; sahip etkilenmez | PASS |
| T2b | Normal üye → başka üye (doğrudan çağrı) | 403; hedef etkilenmez | PASS |
| T3 | Sahip → kendisi | 403 `self_delete_forbidden` | PASS |
| T4 | Ailede olmayan hedef | 404 `member_not_found` | PASS |
| T5 | Kimliksiz istek | 401 | PASS |
| T6 | Geçersiz token | 401 | PASS |

Sonrasında doğrulandı: üretimde **kalıntı yok** (geçici aile dokümanı 0, test
kullanıcısı Auth'ta yok, `users/{uid}` yok).

### Cihaz testi (elle)

**PENDING — NO PHYSICAL DEVICE CONNECTED.** Emülatör kullanımı yasak
(bkz. `AGENTS.md` → "Cihaz Testi"). Fiziksel cihaz bağlandığında:

1. **Sahip** hesabıyla giriş → Üyeler.
2. Başka bir üyenin satırında **sil (çöp kutusu)** simgesi görünür.
3. **Kendi** satırında sil simgesi **görünmez**.
4. Sil → onay diyaloğu (kullanıcı adı açıkça yazılı) → "Hesabı sil".
5. Başarı mesajı çıkar; **liste yenilenir** (üye kaybolur).
6. Silinen kullanıcı cihazından giriş denenir → hesap yok.
7. **Normal üye** hesabıyla Üyeler → sil simgesi **yok**.
8. Çevrimdışıyken sil → anlaşılır ağ hatası; liste tutarlı kalır.

## Geri alma

- **Uygulama:** önceki sürüme dön (v18 / 1.0.17 yedeği `hosting/_backup_v18/`).
- **Sunucu:** `cd push-worker ; npx wrangler rollback c7bb6213-8f58-44be-9618-099a54f0d432`
  (veya `npx wrangler versions deploy`).
- Silinen hesaplar kullanıcı tarafından geri getirilemez (özellik gereği).

## Uygulama ayrıntıları

- **Silme sırası:** Auth hesabı → üyelik → `users/{uid}`. Auth'un önce silinmesi
  işlemi idempotent kılar; bir hata sonrası tekrar denemede hesap yoksa hata
  verilmez (Identity Toolkit `USER_NOT_FOUND` yok sayılır).
- **Yönetici sırları:** yalnızca sunucuda (Worker secret `SERVICE_ACCOUNT_JSON`).
  APK içinde servis hesabı anahtarı **yoktur**.
- **Ek yetki kapsamı:** Worker servis hesabı token'ı artık
  `https://www.googleapis.com/auth/identitytoolkit` kapsamını da ister.
- **Hata mesajları:** yetki → net Türkçe ret mesajı; ağ → bağlantı mesajı;
  sunucu reddi → `AppException.Rejected`.
