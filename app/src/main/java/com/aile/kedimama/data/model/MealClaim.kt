package com.aile.kedimama.data.model

data class MealClaim(
    val mealId:String,
    val uid:String,
    val name:String,
    val startedAtMillis:Long,
    val mealUpdatedAtMillis:Long,
) {
    companion object { const val DURATION_MILLIS=600_000L }
    fun active(nowMillis:Long,meal:Meal):Boolean =
        meal.status!=MealStatus.FED && !meal.pendingSync &&
        validForRevision(nowMillis,meal.updatedAt?.toEpochMilli())
    fun validForRevision(nowMillis:Long,revision:Long?):Boolean =
        startedAtMillis>0 && revision==mealUpdatedAtMillis && nowMillis<startedAtMillis+DURATION_MILLIS
    fun minutesRemaining(nowMillis:Long):Long =
        ((startedAtMillis+DURATION_MILLIS-nowMillis+59_999)/60_000).coerceIn(0,10)
}

data class MealClaimsSnapshot(
    val items:Map<String,MealClaim> = emptyMap(),
    val serverConfirmed:Boolean = false,
    val error:String? = null,
)
