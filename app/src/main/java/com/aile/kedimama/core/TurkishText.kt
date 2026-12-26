package com.aile.kedimama.core

/**
 * Türkçe metin yardımcıları.
 *
 * Özel isimlere ek eklenirken kesme işareti kullanılır. Bu yardımcı, evcil
 * hayvanın adı kullanıcı tarafından serbestçe girildiği için iyelik (genitif)
 * ekini ünlü uyumuna göre üretir:
 *
 * - "Tarçın" → "Tarçın'ın maması"
 * - "Pamuk"  → "Pamuk'un maması"
 * - "Maviş"  → "Maviş'in maması"
 * - "Bobi"   → "Bobi'nin maması" (ünlüyle biten isimlerde kaynaştırma "n")
 */
object TurkishText {

    private const val VOWELS = "aeıioöuü"

    /**
     * Özel isme iyelik ekini kesme işaretiyle ekler: `"Tarçın"` → `"Tarçın'ın"`.
     * Boş isimde isim aynen döner.
     */
    fun possessive(name: String): String {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return name

        // Türkçe büyük harf küçültme ("I" → "ı", "İ" → "i") güvenli olsun.
        val lower = trimmed.replace('I', 'ı').replace('İ', 'i').lowercase()

        val lastVowel = lower.lastOrNull { it in VOWELS } ?: 'e'
        val suffix = when (lastVowel) {
            'a', 'ı' -> "ın"
            'e', 'i' -> "in"
            'o', 'u' -> "un"
            'ö', 'ü' -> "ün"
            else -> "in"
        }
        // İsim ünlüyle bitiyorsa kaynaştırma "n" eklenir: "Bobi'nin".
        val link = if (lower.last() in VOWELS) "n" else ""
        return "$trimmed'$link$suffix"
    }
}
