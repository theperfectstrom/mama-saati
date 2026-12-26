package com.aile.kedimama.data.remote

import com.aile.kedimama.data.local.AckEntity
import com.aile.kedimama.data.local.MealEntity
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot
import java.util.Date

/**
 * Firestore belgesi ↔ Room varlığı çevrimleri (tek ortak nokta).
 * Üst düzey (top-level) extension'lar sayesinde aynı pakette doğrudan çağrılır.
 */

/** `date` ve `scheduleId` alanları eksikse null (belge bu uygulamaya ait değil). */
fun DocumentSnapshot.toMealEntity(fid: String): MealEntity? {
    val date = getString("date") ?: return null
    val scheduleId = getString("scheduleId") ?: return null
    val planned = getTimestamp("plannedAt") ?: return null
    return MealEntity(
        id = "${date}_$scheduleId",
        familyId = fid,
        date = date,
        scheduleId = scheduleId,
        plannedAt = planned.toDate().time,
        status = getString("status") ?: "PENDING",
        fedByUid = getString("fedByUid"),
        fedByName = getString("fedByName"),
        fedAt = getTimestamp("fedAt")?.toDate()?.time,
        updatedAt = (getTimestamp("updatedAt") ?: planned).toDate().time,
        pendingSync = false,
    )
}

@Suppress("UNCHECKED_CAST")
fun DocumentSnapshot.toAckEntities(mealId: String, nowMillis: Long): List<AckEntity> {
    val acks = get("acks") as? Map<String, Any> ?: return emptyList()
    return acks.mapNotNull { (uid, raw) ->
        val value = raw as? Map<String, Any> ?: return@mapNotNull null
        val byName = value["byName"] as? String ?: return@mapNotNull null
        val atMillis = when (val t = value["at"]) {
            is Timestamp -> t.toDate().time
            is Date -> t.time
            is Long -> t
            is Number -> t.toLong()
            else -> nowMillis
        }
        AckEntity(mealId = mealId, uid = uid, byName = byName, at = atMillis)
    }
}