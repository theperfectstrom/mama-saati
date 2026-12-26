package com.aile.kedimama.di

import android.content.Context
import androidx.room.Room
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.aile.kedimama.data.local.AckDao
import com.aile.kedimama.data.local.FamilyDao
import com.aile.kedimama.data.local.KediMamaDatabase
import com.aile.kedimama.data.local.MealDao
import com.aile.kedimama.data.local.MemberDao
import com.aile.kedimama.data.local.OutboxDao
import com.aile.kedimama.data.local.ScheduleDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): KediMamaDatabase =
        Room.databaseBuilder(context, KediMamaDatabase::class.java, "kedi_mama.db")
            .addMigrations(MIGRATION_1_2)
            .fallbackToDestructiveMigration(dropAllTables = true)
            .build()

    /**
     * 1 → 2: aileye `species` (evcil hayvan türü) kolonu eklenir. Mevcut kayıtlar
     * silinmez; varsayılan "cat" ile doldurulur (veri korunur).
     */
    private val MIGRATION_1_2 = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE families ADD COLUMN species TEXT NOT NULL DEFAULT 'cat'")
        }
    }

    @Provides
    fun provideFamilyDao(db: KediMamaDatabase): FamilyDao = db.familyDao()

    @Provides
    fun provideMemberDao(db: KediMamaDatabase): MemberDao = db.memberDao()

    @Provides
    fun provideScheduleDao(db: KediMamaDatabase): ScheduleDao = db.scheduleDao()

    @Provides
    fun provideMealDao(db: KediMamaDatabase): MealDao = db.mealDao()

    @Provides
    fun provideAckDao(db: KediMamaDatabase): AckDao = db.ackDao()

    @Provides
    fun provideOutboxDao(db: KediMamaDatabase): OutboxDao = db.outboxDao()
}
