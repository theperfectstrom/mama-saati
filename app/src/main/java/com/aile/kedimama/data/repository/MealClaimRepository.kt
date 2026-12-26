package com.aile.kedimama.data.repository

import com.aile.kedimama.data.model.MealClaim
import com.aile.kedimama.data.model.MealClaimsSnapshot
import com.aile.kedimama.data.remote.FirebaseHolder
import com.aile.kedimama.data.remote.NetworkMonitor
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.MetadataChanges
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton

/** Short-lived advisory reservations. Never enter the meal/outbox write path. */
@Singleton
class MealClaimRepository @Inject constructor(private val holder:FirebaseHolder,private val network:NetworkMonitor) {
    fun observe(familyId:String,dates:List<String>):Flow<MealClaimsSnapshot> {
        val db=holder.firestore
        if(!holder.isConfigured || db==null)return flowOf(MealClaimsSnapshot())
        return callbackFlow {
            val listener=db.collection("families/$familyId/mealClaims").whereIn("date",dates)
                .addSnapshotListener(MetadataChanges.INCLUDE) { snapshot,error ->
                    if(error!=null)trySend(MealClaimsSnapshot(error="Üstlenme bilgisi alınamadı; yenileyin."))
                    else if(snapshot!=null) {
                        val claims=snapshot.documents.mapNotNull { doc ->
                            val uid=doc.getString("byUid")?:return@mapNotNull null
                            val name=doc.getString("byName")?:return@mapNotNull null
                            val start=doc.getTimestamp("startedAt")?.toDate()?.time?:return@mapNotNull null
                            val revision=doc.getTimestamp("mealUpdatedAt")?.toDate()?.time?:return@mapNotNull null
                            doc.id to MealClaim(doc.id,uid,name,start,revision)
                        }.toMap()
                        trySend(MealClaimsSnapshot(claims,!snapshot.metadata.isFromCache && !snapshot.metadata.hasPendingWrites()))
                    }
                }
            awaitClose { listener.remove() }
        }
    }

    suspend fun acquire(familyId:String,mealId:String,uid:String):String = perform {
        val db=holder.firestore?:return@perform "Bulut bağlantısı gerekli."
        db.runTransaction { tx ->
            val mealRef=db.document("families/$familyId/meals/$mealId")
            val claimRef=db.document("families/$familyId/mealClaims/$mealId")
            val meal=tx.get(mealRef);val old=tx.get(claimRef)
            val member=tx.get(db.document("families/$familyId/members/$uid"))
            if(!meal.exists() || meal.getString("status")!="PENDING")return@runTransaction "Bu öğün artık üstlenilemez; ekranı yenileyin."
            val revision=meal.getTimestamp("updatedAt")?:return@runTransaction "Öğün bilgisi henüz eşitlenmedi."
            val name=member.getString("displayName")?.takeIf { it.isNotBlank() }?:return@runTransaction "Aile üyeliği doğrulanamadı."
            val oldStart=old.getTimestamp("startedAt")?.toDate()?.time
            val active=oldStart!=null && oldStart+MealClaim.DURATION_MILLIS>System.currentTimeMillis() && old.getTimestamp("mealUpdatedAt")==revision
            if(active)return@runTransaction if(old.getString("byUid")==uid)"Bu öğünü zaten üstlendiniz." else "Bu öğünü ${old.getString("byName")?:"başka bir üye"} üstlendi."
            tx.set(claimRef,mapOf("date" to meal.getString("date"),"byUid" to uid,"byName" to name,
                "startedAt" to FieldValue.serverTimestamp(),"mealUpdatedAt" to revision))
            "Öğünü 10 dakika üstlendiniz. Mama verdiğinizde MAMA VERİLDİ'ye basın."
        }.await()
    }

    suspend fun release(familyId:String,mealId:String,uid:String):String = perform {
        val db=holder.firestore?:return@perform "Bulut bağlantısı gerekli."
        db.runTransaction { tx ->
            val ref=db.document("families/$familyId/mealClaims/$mealId");val old=tx.get(ref)
            if(!old.exists())return@runTransaction "Üstlenme zaten sona ermiş."
            if(old.getString("byUid")!=uid)return@runTransaction "Yalnız kendi üstlenmenizi bırakabilirsiniz."
            tx.delete(ref);"Üstlenmeyi bıraktınız; öğün yeniden müsait."
        }.await()
    }

    private suspend fun perform(block:suspend ()->String):String {
        if(!network.isOnline())return "Üstlenme için internet gerekli; işlem sıraya alınmadı."
        return try {
            withTimeoutOrNull(15_000) { block() }?:"Sunucu sonucu doğrulanamadı; yeniden işlem yapmadan ekranı yenileyin."
        }catch(e:CancellationException){throw e}
        catch(_:Exception){"Üstlenme doğrulanamadı. Başka bir üye üstlenmiş olabilir; bağlantıyı kontrol edip yenileyin."}
    }
}
