package com.aile.kedimama.core

/**
 * Uygulama genelinde kullanılan, kullanıcıya Türkçe mesaj gösterilebilen hata tipi.
 * Ağ, izin, yapılandırma ve çakışma hataları burada tek noktada toplanır.
 */
sealed class AppException(message: String, cause: Throwable? = null) : Exception(message, cause) {

    /** İnternet yok / sunucuya ulaşılamadı. İşlem outbox'a alınır. */
    class Network(cause: Throwable? = null) :
        AppException("İnternet bağlantısı yok. İşlem beklemeye alındı; bağlantı gelince otomatik tamamlanacak.", cause)

    /** Kullanıcının bu işlem için yetkisi yok. */
    class Permission :
        AppException("Bu işlem için yetkiniz yok. Yalnızca aile sahibi ya da işlemi yapan kişi geri alabilir.")

    /** Firebase yapılandırılmamış (google-services.json eksik/yer tutucu). */
    class NotConfigured :
        AppException("Bulut servisi yapılandırılmadı. Uygulama şu an yalnızca bu cihazda çalışıyor.")

    /** Öğün başkası tarafından zaten işaretlenmiş. */
    class AlreadyFed(val byName: String) :
        AppException("Bu öğün $byName tarafından zaten \"mama verildi\" olarak işaretlenmiş.")

    /** Davet kodu geçersiz veya süresi dolmuş. */
    class InvalidInviteCode :
        AppException("Davet kodu geçersiz. Lütfen kodu kontrol edip tekrar deneyin.")

    /** Kayıt bulunamadı. */
    class NotFound :
        AppException("Kayıt bulunamadı. Lütfen listeyi yenileyin.")

    /** Kimlik doğrulama hatası (yanlış şifre, kayıtlı e-posta vb.). */
    class Auth(detail: String) : AppException(detail)

    /** Sunucu işlemi reddetti (ön koşul sağlanmadı). Mesaj sunucudan gelir. */
    class Rejected(detail: String) : AppException(detail)

    /** Beklenmeyen hata. */
    class Unknown(detail: String? = null, cause: Throwable? = null) :
        AppException(detail?.let { "Beklenmeyen bir hata oluştu: $it" } ?: "Beklenmeyen bir hata oluştu.", cause)
}

/** Herhangi bir [Throwable]'ı kullanıcıya gösterilecek Türkçe mesaja çevirir. */
fun Throwable.toUserMessage(): String = when (this) {
    is AppException -> message ?: "Beklenmeyen bir hata oluştu."
    else -> "Beklenmeyen bir hata oluştu. Lütfen tekrar deneyin."
}
