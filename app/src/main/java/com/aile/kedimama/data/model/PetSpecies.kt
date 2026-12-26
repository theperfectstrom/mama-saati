package com.aile.kedimama.data.model

/**
 * Evcil hayvan türü. Kodu Firestore'da `families/{familyId}.species` alanında
 * saklanır ([code]) ve Room'da aynı adlı metin kolonunda tutulur.
 *
 * Geriye dönük uyumluluk: alan yoksa/boşsa [DEFAULT] (Kedi) kabul edilir; böylece
 * tür özelliğinden önce kurulmuş aileler sorunsuz çalışmaya devam eder.
 */
enum class PetSpecies(
    val code: String,
    val emoji: String,
    val label: String,
) {
    CAT("cat", "🐱", "Kedi"),
    DOG("dog", "🐶", "Köpek"),
    BIRD("bird", "🐦", "Kuş"),
    FISH("fish", "🐟", "Balık"),
    RODENT("rodent", "🐹", "Kemirgen"),
    REPTILE("reptile", "🦎", "Sürüngen"),
    OTHER("other", "🐾", "Diğer");

    companion object {
        /** Bilinmeyen/boş tür için varsayılan. */
        val DEFAULT: PetSpecies = CAT

        fun fromCode(code: String?): PetSpecies =
            entries.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: DEFAULT
    }
}
