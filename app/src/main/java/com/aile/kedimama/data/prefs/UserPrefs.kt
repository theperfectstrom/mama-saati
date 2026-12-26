package com.aile.kedimama.data.prefs

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Kullanıcı tercihleri: seçili aile, görünen ad, bildirim tercihleri ve
 * tek seferlik yönlendirmeler. Uygulama yeniden açıldığında önceki gruba dönülür.
 */
@Singleton
class UserPrefs @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) {
    private object Keys {
        val familyId = stringPreferencesKey("family_id")
        val displayName = stringPreferencesKey("display_name")
        val localUid = stringPreferencesKey("local_uid")
        val onboardingDone = booleanPreferencesKey("onboarding_done")
        val introSeen = booleanPreferencesKey("intro_seen")
        val notificationsEnabled = booleanPreferencesKey("notifications_enabled")
        val invitationSeen = stringPreferencesKey("invitation_seen")
        val notificationPermissionAsked = booleanPreferencesKey("notification_permission_asked")
    }

    val familyId: Flow<String?> = dataStore.data.map { it[Keys.familyId] }
    val displayName: Flow<String?> = dataStore.data.map { it[Keys.displayName] }
    val localUid: Flow<String?> = dataStore.data.map { it[Keys.localUid] }
    val onboardingDone: Flow<Boolean> = dataStore.data.map { it[Keys.onboardingDone] ?: false }
    val notificationsEnabled: Flow<Boolean> = dataStore.data.map { it[Keys.notificationsEnabled] ?: true }

    /** İlk-kurulum tanıtımı bir kez gösterildi mi? */
    val introSeen: Flow<Boolean> = dataStore.data.map { it[Keys.introSeen] ?: false }

    suspend fun setFamilyId(id: String?) = dataStore.edit { prefs ->
        if (id == null) prefs.remove(Keys.familyId) else prefs[Keys.familyId] = id
        prefs[Keys.onboardingDone] = true
    }

    suspend fun setLocalUid(uid: String) = dataStore.edit { it[Keys.localUid] = uid }

    suspend fun setDisplayName(name: String) = dataStore.edit { it[Keys.displayName] = name }

    suspend fun setNotificationsEnabled(enabled: Boolean) =
        dataStore.edit { it[Keys.notificationsEnabled] = enabled }

    /** Tanıtım ekranı bir daha gösterilmemek üzere işaretlenir. */
    suspend fun setIntroSeen() = dataStore.edit { it[Keys.introSeen] = true }

    val notificationPermissionAsked: Flow<Boolean> = dataStore.data.map { it[Keys.notificationPermissionAsked] ?: false }

    suspend fun setNotificationPermissionAsked() = dataStore.edit { it[Keys.notificationPermissionAsked] = true }

    suspend fun markInvitationSeen(value: String) =
        dataStore.edit { it[Keys.invitationSeen] = value }

    suspend fun invitationSeen(): String? =
        dataStore.data.map { it[Keys.invitationSeen] }.first()

    suspend fun clearFamily() = dataStore.edit { prefs ->
        prefs.remove(Keys.familyId)
    }
}
