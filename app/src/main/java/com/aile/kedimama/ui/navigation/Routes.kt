package com.aile.kedimama.ui.navigation

/** NavHost rotaları ve derin bağlantı desenleri. */
object Routes {
    const val GATE = "gate"

    /** İlk-kurulum tanıtımı (splash'ten sonra, yalnızca bir kez). */
    const val INTRO = "intro"

    /** Tanıtımın Ayarlar'dan tekrar açılan hâli (salt okunur). */
    const val ABOUT = "about"

    const val AUTH = "auth"
    const val FAMILY = "family"
    const val HOME = "home"
    const val MEAL_DETAIL = "meal/{familyId}/{mealId}"
    const val SCHEDULE = "schedule"
    const val HISTORY = "history"
    const val MEMBERS = "members"
    const val SETTINGS = "settings"

    const val ARG_FAMILY_ID = "familyId"
    const val ARG_MEAL_ID = "mealId"

    fun mealDetail(familyId: String, mealId: String): String = "meal/$familyId/$mealId"

    const val DEEP_LINK_MEAL = "kedimama://meal/{familyId}/{mealId}"
}
