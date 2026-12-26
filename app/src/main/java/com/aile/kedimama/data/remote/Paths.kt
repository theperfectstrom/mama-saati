package com.aile.kedimama.data.remote

/** Firestore koleksiyon/doküman yolları tek noktada. */
object Paths {
    const val USERS = "users"
    const val INVITE_CODES = "inviteCodes"
    const val FAMILIES = "families"

    fun user(uid: String) = "$USERS/$uid"
    fun inviteCode(code: String) = "$INVITE_CODES/${code.uppercase()}"

    fun family(familyId: String) = "$FAMILIES/$familyId"
    fun members(familyId: String) = "${family(familyId)}/members"
    fun member(familyId: String, uid: String) = "${members(familyId)}/$uid"
    fun schedules(familyId: String) = "${family(familyId)}/schedules"
    fun schedule(familyId: String, scheduleId: String) = "${schedules(familyId)}/$scheduleId"
    fun meals(familyId: String) = "${family(familyId)}/meals"
    fun meal(familyId: String, mealId: String) = "${meals(familyId)}/$mealId"
    fun notifications(familyId: String) = "${family(familyId)}/notifications"

    /** Bildirim idempotency defteri dokümanı (işlem başına tek, opId = doküman kimliği). */
    fun notification(familyId: String, opId: String) = "${notifications(familyId)}/$opId"
}
