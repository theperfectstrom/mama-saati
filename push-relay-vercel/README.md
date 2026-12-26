# Kedi Mama — Vercel push relay (proxy)

Bazı mobil operatörler `*.workers.dev` alan adını (SNI üzerinden) engeller. Bu
küçük proxy, Vercel'in engellenmeyen alan adı üzerinden gelen istekleri mevcut
Cloudflare Worker'ına iletir. **Sır içermez**; tüm doğrulama (Firebase ID token +
Firestore üyeliği) Worker tarafında yapılır.

## Dağıtım

```powershell
cd kedi-mama/push-relay-vercel
npx vercel@latest deploy --prod --token=<VERCEL_TOKEN> --yes
```

Dağıtım çıktısındaki URL: `https://<proje>.vercel.app`

Ardından uygulama tarafında:

```kotlin
// PushConfig.kt
const val WORKER_URL = "https://<proje>.vercel.app/api"
```

(uç noktalar: `/api/notify`, `/api/member-removed`, `/api/health`)

## Test

```bash
curl https://<proje>.vercel.app/api/health   # {"ok":true}
```
