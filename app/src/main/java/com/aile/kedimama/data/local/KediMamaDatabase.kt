package com.aile.kedimama.data.local

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [
        FamilyEntity::class,
        MemberEntity::class,
        ScheduleEntity::class,
        MealEntity::class,
        AckEntity::class,
        OutboxEntity::class,
    ],
    version = 2,
    exportSchema = true,
)
abstract class KediMamaDatabase : RoomDatabase() {
    abstract fun familyDao(): FamilyDao
    abstract fun memberDao(): MemberDao
    abstract fun scheduleDao(): ScheduleDao
    abstract fun mealDao(): MealDao
    abstract fun ackDao(): AckDao
    abstract fun outboxDao(): OutboxDao
}
