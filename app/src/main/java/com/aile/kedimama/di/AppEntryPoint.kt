package com.aile.kedimama.di

import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/**
 * BroadcastReceiver / WorkManager / FCM gibi Hilt ile doğrudan enjekte edilemeyen
 * bileşenlerin ihtiyaç duyduğu bağımlılıklara erişim noktası.
 */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface AppEntryPoint {
    fun mealRepository(): com.aile.kedimama.data.repository.MealRepository
    fun authRepository(): com.aile.kedimama.data.repository.AuthRepository
    fun familyRepository(): com.aile.kedimama.data.repository.FamilyRepository
    fun scheduleRepository(): com.aile.kedimama.data.repository.ScheduleRepository
    fun notificationHelper(): com.aile.kedimama.notify.NotificationHelper
    fun notificationChannels(): com.aile.kedimama.notify.NotificationChannels
    fun reminderScheduler(): com.aile.kedimama.notify.ReminderScheduler
    fun fcmTokenRegistrar(): com.aile.kedimama.notify.FcmTokenRegistrar
    fun mealDao(): com.aile.kedimama.data.local.MealDao
    fun familyDao(): com.aile.kedimama.data.local.FamilyDao
    fun scheduleDao(): com.aile.kedimama.data.local.ScheduleDao
    fun outboxDao(): com.aile.kedimama.data.local.OutboxDao
    fun prefs(): com.aile.kedimama.data.prefs.UserPrefs
    fun syncEngine(): com.aile.kedimama.data.sync.SyncEngine
    fun firebaseMessaging(): com.google.firebase.messaging.FirebaseMessaging?
    fun familyRemote(): com.aile.kedimama.data.remote.FamilyRemote
    fun authRemote(): com.aile.kedimama.data.remote.AuthRemote
    fun firebaseHolder(): com.aile.kedimama.data.remote.FirebaseHolder
    fun networkMonitor(): com.aile.kedimama.data.remote.NetworkMonitor
}