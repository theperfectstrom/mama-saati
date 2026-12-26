# yeme_sesi.mp3 — aday sesler (1.0.20)

Amaç: "Mama verildi" (FED) bildirim sesi olan `app/src/main/res/raw/yeme_sesi.mp3`
için, korunmuş özgün kayıttan üretilen aday sesler. İnsan kulağıyla dinleme
mümkün olmadığı için dört aday da bu klasöre **dinleme (audition) amacıyla**
bırakıldı. Uygulamaya konan aday: **C**.

## Kaynak
- `tools/audio-originals/yeme_sesi.original.mp3`
  (59.324 s, stereo 256 kb/s, sha256 `24e680e5ac46917a7a8ef07c1abc318cc316519b9ba09867c01e6aed40afd79a`)

## Ortak işleme zinciri (dört aday için de aynı)
Tüm adaylar **tek ve muhafazakâr** bir zincirden geçirildi (stereo korunur,
44.1 kHz, MP3 256 kb/s):

1. `highpass=f=70` — alt bas/titreşim temizliği
2. `afftdn=nf=-67:nr=8` — **hafif** gürültü azaltma (yalnızca ~8 dB) —
   aşırı gürültü azaltma / "musical noise" yok
3. `acompressor=threshold=-16dB:ratio=3:attack=3:release=250:knee=8` —
   yalnızca **tepe** (transient) tıraşlayan yumuşak kompresör
4. `volume` — hedef ses yüksekliği için **saf kazanç** (dB)
5. `alimiter` — güvenlik limiteri, tepe ≤ -1 dBTP olacak şekilde ayarlandı
6. `afade` — yalnızca zaten sessiz olan bölgelerde kısa giriş/çıkış fade

> Önemli: Ses yüksekliği **kazanç ile** değil, çoğunlukla kompresör+limiter
> dengesiyle sağlandı. 1.0.19'da sesi bozan şey +56 dB ham kazanç ve ardından
> gelen ~19 dB'lik limiter kırpmasıydı (gürültü tabanı -67 → -22.5 dBFS).
> Burada taban -67 dBFS'ten **-36.7 dBFS**'e (p10) yükseldi ve sessizlik
> bölgeleri tamamen bastırıldı; eski dosyada taban -22.5 dBFS idi.

## Ölçümler (ffmpeg ebur128, entegre LUFS = "I", gerçek tepe = "Peak")

| Aday | Kaynak bölüm (s) | Süre | Kazanç | Entegre I | Gerçek tepe | Limiter işi | Taban p10 | Taban p05 | Tepe (crest) |
|---|---|---|---|---|---|---|---|---|---|
| A | 18.01–20.27 | 2.26 s | +34.36 dB | -16.60 LUFS | -1.80 dBTP | 7.00 dB | -35.2 dBFS | -37.4 dBFS | 14.8 dB |
| B | 22.84–24.93 | 2.09 s | +35.81 dB | -16.60 LUFS | -1.20 dBTP | 5.50 dB | -34.1 dBFS | -37.8 dBFS | 15.4 dB |
| **C** | **25.95–27.47** | **1.52 s** | **+35.29 dB** | **-16.60 LUFS** | **-2.10 dBTP** | **6.20 dB** | **-36.7 dBFS** | **-42.1 dBFS** | **14.5 dB** |
| E | 32.37–35.64 | 3.27 s | +35.59 dB | -16.60 LUFS | -1.60 dBTP | 6.90 dB | -34.2 dBFS | -35.7 dBFS | 15.0 dB |

Referans: çalışan sesler `goruldu.mp3` ≈ -10.8 LUFS, `kedi_sesi.mp3` ≈ -13.6 LUFS.
Eski (bozuk) `yeme_sesi.mp3` = -14.0 LUFS ama gürültü tabanı -22.5 dBFS.

## Seçim (objektif)
Dört aday da ses yüksekliği (-16.60 LUFS) ve tepe (≤ -1 dBTP) bakımından
**eşdeğer**; işleme yükü de neredeyse aynı (41.3–42.5 dB toplam).
Bu yüzden seçim **gürültü tabanına** göre yapıldı (kullanıcının asıl şikâyeti
yükseltilmiş arka plan gürültüsüydü):

- **C**: en düşük gürültü tabanı (p10 -36.7, p05 -42.1), en az limiter işi (6.20 dB),
  bildirim için ideal kısa süre (1.52 s), 4 ayrı "çıtırtı" (tanınabilir).
- A: taban -35.2/-37.4, 6 çıtırtı, 2.26 s. B: -34.1/-37.8. E: -34.2/-35.7 (en uzun).

## DİNLEME YAPILMADI
Bu adaylar **dinlenmedi**; seçim yalnızca objektif ölçümlere dayanır.
Doğallık ve fiziksel cihazda duyulabilirlik **doğrulanmadı**
(bkz. `docs/NOTIFICATION_SOUNDS.md` → 1.0.20).

## Özgün kaydı yeniden işleme
Adaylar şu ffmpeg zinciriyle üretildi (örnek: aday C, bölüm 25.95–27.47 s):

```
ffmpeg -ss 25.95 -t 1.52 -i tools/audio-originals/yeme_sesi.original.mp3 \
  -ac 2 -ar 44100 \
  -af "highpass=f=70:poles=2,afftdn=nf=-67:nr=8,\
acompressor=threshold=-16dB:ratio=3:attack=3:release=250:knee=8,\
volume=35.29dB,alimiter=limit=0.6800:level=0:attack=1:release=50,\
afade=t=in:st=0:d=0.012,afade=t=out:st=1.42:d=0.10" \
  -c:a libmp3lame -b:a 256k yeme_sesi_candidate_C.mp3
```
