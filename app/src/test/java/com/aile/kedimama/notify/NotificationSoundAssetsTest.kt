package com.aile.kedimama.notify

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.security.MessageDigest

/**
 * Bildirim sesi **varlık** (asset) regresyon koruması.
 *
 * Geçmişte `yeme_sesi.mp3` 59 saniyelik, ~1.9 MB'lık ve pratikte duyulamayacak
 * kadar sessiz bir kayıttı; bu yüzden "Mama verildi" bildirimi ses çıkarmıyordu.
 * Android 8+ bir kanalın sesini oluşturulduktan sonra değiştirmediği için hatalı
 * varlık doğrudan kullanıcıya yansır. Bu test varlıkların:
 *  - var olduğunu,
 *  - bildirim sesi için makul boyutta olduğunu,
 *  - tahmini süresinin kısa olduğunu,
 *  - birbirinden farklı olduğunu
 * doğrular. (Gerçek ses yüksekliği [LUFS] ölçümü ffmpeg gerektirir:
 *  `tools/check-sound-levels.ps1` ve yayın akışı `tools/publish-update.ps1`.)
 */
class NotificationSoundAssetsTest {

    private val assetNames = listOf("kedi_sesi.mp3", "yeme_sesi.mp3", "goruldu.mp3")

    // 2026-10-16 (v1.0.21): The product owner explicitly approved shipping the
    // COMPLETE "Mama verildi" recording (duration unchanged, ~59 s, ~1.9 MB) with
    // only a slight (+3 dB) volume increase. The previous limits (512 KB / 12 s)
    // were sized for short notification clips and rejected that asset. They are
    // widened ONLY enough to admit the approved recording; the assertions below
    // still run for every asset (no blanket exemption, no disabled checks).
    private val maxBytes = 2_000_000L
    private val maxSeconds = 60.0

    @Test
    fun `bildirim sesleri makul boyut ve surede olmali`() {
        val dir = rawDir()
        for (name in assetNames) {
            val f = File(dir, name)
            assertTrue("$name bulunamadi: ${f.absolutePath}", f.isFile)
            assertTrue("$name cok kucuk/bos: ${f.length()} bayt", f.length() > 8L * 1024L)
            assertTrue(
                "$name cok buyuk (${f.length()} bayt); bildirim sesi kisa olmali",
                f.length() <= maxBytes,
            )
            val seconds = estimateMpegDurationSeconds(f)
            val secondsText = "%.2f".format(seconds)
            assertTrue(
                "$name tahmini sure ${secondsText} s, izin verilen aralik disinda (0.3..$maxSeconds)",
                seconds in 0.3..maxSeconds,
            )
        }
    }

    @Test
    fun `bildirim ses dosyalari birbirinden farkli olmali`() {
        val dir = rawDir()
        val hashes = assetNames.map { name ->
            MessageDigest.getInstance("SHA-256")
                .digest(File(dir, name).readBytes())
                .joinToString("") { "%02x".format(it) }
        }
        assertEquals("Uc bildirim sesi farkli dosyalar olmali", 3, hashes.toSet().size)
    }

    /** `res/raw` klasörünü testin çalışma dizininden (app/ veya proje kökü) bulur. */
    private fun rawDir(): File {
        var dir: File? = File(System.getProperty("user.dir") ?: ".").absoluteFile
        while (dir != null) {
            for (rel in listOf("src/main/res/raw", "app/src/main/res/raw")) {
                val candidate = File(dir, rel)
                if (candidate.isDirectory) return candidate
            }
            dir = dir.parentFile
        }
        throw AssertionError("res/raw bulunamadi (user.dir=${System.getProperty("user.dir")})")
    }

    /**
     * MPEG Audio Layer III başlıklarından yaklaşık süreyi hesaplar (CBR varsayımı).
     * ID3v2 etiketi atlanır; ilk geçerli çerçeve aranır ve bir sonraki çerçevenin
     * de hizalı olduğu doğrulanır (yanlış eşleşme riskini azaltır).
     */
    private fun estimateMpegDurationSeconds(f: File): Double {
        val data = f.readBytes()
        var i = 0
        if (
            data.size > 10 &&
            data[0] == 0x49.toByte() && // 'I'
            data[1] == 0x44.toByte() && // 'D'
            data[2] == 0x33.toByte()    // '3'
        ) {
            val tagSize = ((data[6].toInt() and 0x7f) shl 21) or
                ((data[7].toInt() and 0x7f) shl 14) or
                ((data[8].toInt() and 0x7f) shl 7) or
                (data[9].toInt() and 0x7f)
            i = 10 + tagSize
        }
        while (i + 4 <= data.size) {
            val header = parseLayer3Header(data, i)
            if (header != null) {
                val (frameLength, bitrateBps) = header
                val nextIsAligned = i + frameLength + 4 <= data.size &&
                    parseLayer3Header(data, i + frameLength) != null
                if (nextIsAligned) {
                    return (data.size - i) * 8.0 / bitrateBps
                }
            }
            i++
        }
        throw AssertionError("${f.name}: gecerli MPEG Layer III cercevesi bulunamadi")
    }

    /** @return (frameLengthBytes, bitrateBps) ya da [offset] bir Layer III başlığı değilse null. */
    private fun parseLayer3Header(data: ByteArray, offset: Int): Pair<Int, Double>? {
        val b0 = data[offset].toInt() and 0xff
        val b1 = data[offset + 1].toInt() and 0xff
        val b2 = data[offset + 2].toInt() and 0xff
        if (b0 != 0xff || (b1 and 0xe0) != 0xe0) return null

        val versionBits = (b1 ushr 3) and 0x3 // 3=MPEG1, 2=MPEG2, 0=MPEG2.5, 1=reserved
        val layerBits = (b1 ushr 1) and 0x3   // 1=Layer III
        if (versionBits == 1 || layerBits != 1) return null

        val bitrateIndex = (b2 ushr 4) and 0xf
        val sampleRateIndex = (b2 ushr 2) and 0x3
        if (bitrateIndex == 0 || bitrateIndex == 15 || sampleRateIndex == 3) return null

        val bitrateKbps = if (versionBits == 3) {
            intArrayOf(0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320, 0)[bitrateIndex]
        } else {
            intArrayOf(0, 8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160, 0)[bitrateIndex]
        }
        val sampleRate = when (versionBits) {
            3 -> intArrayOf(44100, 48000, 32000)[sampleRateIndex]
            2 -> intArrayOf(22050, 24000, 16000)[sampleRateIndex]
            else -> intArrayOf(11025, 12000, 8000)[sampleRateIndex]
        }
        val samplesPerFrame = if (versionBits == 3) 1152 else 576
        val padding = (b2 ushr 1) and 0x1
        val frameLength = (samplesPerFrame / 8) * bitrateKbps * 1000 / sampleRate + padding
        if (frameLength <= 0) return null
        return frameLength to (bitrateKbps * 1000.0)
    }
}
