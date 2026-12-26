package com.aile.kedimama.notify

import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.aile.kedimama.data.model.PetSpecies
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * FCM veri mesajlarını alır ve aile bildirimi olarak gösterir.
 *
 * Cloud Function `notifications/{opId}` dokümanı oluşturulduğunda token'lara
 * data mesajı gönderir (idempotency sunucuda `sent=true` ile korunur).
 * Mesaj yalnızca **data** içerir; uygulama arka plandayken bile gösterilebilecek
 * şekilde bildirimi istemci kurar.
 *
 * Kişi kendi işleminin bildirimini almaz (`actorUid == me` ise atlanır).
 */
class FcmService : FirebaseMessagingService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onMessageReceived(message: RemoteMessage) {
        val data = message.data
        if (data.isNullOrEmpty()) return
        val type = data[TYPE] ?: return
        val familyId = data[FAMILY_ID] ?: return
        val actorUid = data[ACTOR_UID]

        scope.launch {
            val entry = appEntry()
            val helper = entry.notificationHelper()
            val family = entry.familyDao().get(familyId)
            val species = PetSpecies.fromCode(
                data[SPECIES]?.takeIf { it.isNotBlank() } ?: family?.species,
            )
            val actorName = data[ACTOR_NAME] ?: "Bir aile üyesi"

            // Deneme bildirimi: öğüne bağlı değildir ve gönderen (sahip) de alır.
            if (type == TYPE_TEST) {
                helper.showTest(familyId, actorName, species)
                return@launch
            }

            val mealId = data[MEAL_ID] ?: return@launch
            val catName = data[CAT_NAME]?.takeIf { it.isNotBlank() }
                ?: family?.catName?.takeIf { it.isNotBlank() }
                ?: species.label
            val plannedTimeText = data[PLANNED_TIME_TEXT] ?: ""

            // Kendi işleminin yankısını atla (UI zaten güncellendi).
            val me = entry.authRepository().currentIdentity()
            if (me != null && me.uid.isNotEmpty() && me.uid == actorUid) return@launch

            when (type) {
                TYPE_MEAL_FED -> helper.showMealFed(
                    familyId, mealId, actorName, catName, plannedTimeText, species,
                )
                TYPE_MEAL_UNDONE -> helper.showMealUndone(
                    familyId, mealId, actorName, catName, plannedTimeText, species,
                )
                TYPE_MEAL_ACK -> helper.showMealAck(
                    familyId, mealId, actorUid.orEmpty(), actorName, catName, plannedTimeText, species,
                )
            }
        }
    }

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        scope.launch {
            appEntry().fcmTokenRegistrar().registerIfPossible(token)
        }
    }

    companion object {
        // Cloud Function ile paylaşılan data mesajı anahtarları (functions/ için sözleşme).
        const val TYPE = "type"
        const val TYPE_MEAL_FED = "MEAL_FED"
        const val TYPE_MEAL_UNDONE = "MEAL_UNDONE"
        const val TYPE_MEAL_ACK = "MEAL_ACK"
        const val TYPE_TEST = "TEST"
        const val FAMILY_ID = "familyId"
        const val MEAL_ID = "mealId"
        const val ACTOR_UID = "actorUid"
        const val ACTOR_NAME = "actorName"
        const val CAT_NAME = "catName"
        const val SPECIES = "species"
        const val PLANNED_TIME_TEXT = "plannedTimeText"
    }
}