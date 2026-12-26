package com.aile.kedimama.notify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.aile.kedimama.data.model.OutboxType
import com.aile.kedimama.data.repository.ActionOutcome

/**
 * Hatırlatma bildirimindeki "MAMA VERİLDİ" düğmesini işler.
 *
 * - İşlem [ActionOutcome] sonucuna göre Türkçe bir sonuç bildirimi gösterir
 *   (Applied / Conflict / PendingSync / Error).
 * - Çevrimdışıysa işlem outbox'a yazıldığı için veri kaybolmaz;
 *   "senkronize edilmedi" mesajı ile dürüst biçimde bildirilir.
 */
class MarkFedReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        val familyId = intent.getStringExtra(NotificationHelper.EXTRA_FAMILY_ID)
        val mealId = intent.getStringExtra(NotificationHelper.EXTRA_MEAL_ID)
        if (action != NotificationHelper.ACTION_MARK_FED || familyId == null || mealId == null) return

        runInBackground(this, context) { entry ->
            val authRepository = entry.authRepository()
            val mealRepository = entry.mealRepository()
            val helper = entry.notificationHelper()

            // Kuyrukta bekleyen aynı işlem varsa tekrarlayan tıklamayı yut (idempotent).
            val alreadyQueued = entry.outboxDao().find(mealId, OutboxType.MARK_FED.name) != null
            helper.cancelReminder(mealId)
            // Öğün verildi: 5 dakikalık tekrarlı hatırlatma zincirini durdur.
            entry.reminderScheduler().cancelRetry(familyId, mealId)
            if (alreadyQueued) {
                helper.showLocalResult(mealId, "Mama verildi işleminiz zaten kuyrukta; senkronize ediliyor.")
                return@runInBackground
            }

            val identity = authRepository.currentIdentity()
            if (identity == null) {
                helper.showLocalResult(mealId, "Önce uygulamaya giriş yapmalısınız.")
                return@runInBackground
            }

            when (val outcome = mealRepository.markFed(familyId, mealId, identity)) {
                is ActionOutcome.Applied -> helper.showLocalResult(mealId, outcome.message)
                is ActionOutcome.PendingSync -> helper.showLocalResult(mealId, outcome.message)
                is ActionOutcome.Conflict -> helper.showLocalResult(mealId, outcome.message)
                is ActionOutcome.Error -> helper.showLocalResult(mealId, outcome.message)
            }
        }
    }
}