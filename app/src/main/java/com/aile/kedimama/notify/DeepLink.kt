package com.aile.kedimama.notify

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.aile.kedimama.MainActivity

/**
 * Derin bağlantı kuralları. Bildirime tıklanınca ilgili mama öğünü doğrudan açılır.
 */
object DeepLink {
    const val SCHEME = "kedimama"
    const val HOST_MEAL = "meal"

    /** kedimama://meal/{familyId}/{mealId} */
    fun mealUri(familyId: String, mealId: String): Uri =
        Uri.parse("$SCHEME://$HOST_MEAL/$familyId/$mealId")

    fun mealIntent(context: Context, familyId: String, mealId: String): Intent =
        Intent(Intent.ACTION_VIEW, mealUri(familyId, mealId)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            setClass(context, MainActivity::class.java)
        }

    data class MealTarget(val familyId: String, val mealId: String)

    /** Intent/URI'den derin bağlantı hedefini çözer; uygun değilse null. */
    fun resolveMealTarget(intent: Intent?): MealTarget? {
        val uri = intent?.data ?: return null
        if (uri.scheme != SCHEME || uri.host != HOST_MEAL) return null
        val segments = uri.pathSegments
        if (segments.size != 2) return null
        return MealTarget(segments[0], segments[1])
    }
}