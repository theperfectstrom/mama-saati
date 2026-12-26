package com.aile.kedimama.data.local

import com.aile.kedimama.data.model.Ack
import com.aile.kedimama.data.model.Family
import com.aile.kedimama.data.model.FeedingSchedule
import com.aile.kedimama.data.model.Meal
import com.aile.kedimama.data.model.MealStatus
import com.aile.kedimama.data.model.Member
import com.aile.kedimama.data.model.MemberRole
import com.aile.kedimama.data.model.PetSpecies
import java.time.Instant
import java.time.LocalDate

fun FamilyEntity.toDomain(): Family = Family(
    id = id,
    name = name,
    inviteCode = inviteCode,
    catName = catName,
    catPhotoUrl = catPhotoUrl,
    species = PetSpecies.fromCode(species),
    timezone = timezone,
    ownerUid = ownerUid,
    updatedAt = Instant.ofEpochMilli(updatedAt),
)

fun Family.toEntity(): FamilyEntity = FamilyEntity(
    id = id,
    name = name,
    inviteCode = inviteCode,
    catName = catName,
    catPhotoUrl = catPhotoUrl,
    species = species.code,
    timezone = timezone,
    ownerUid = ownerUid,
    updatedAt = updatedAt.toEpochMilli(),
)

fun MemberEntity.toDomain(): Member = Member(
    uid = uid,
    displayName = displayName,
    role = MemberRole.fromWire(role),
    joinedAt = Instant.ofEpochMilli(joinedAt),
    notificationsEnabled = notificationsEnabled,
)

fun Member.toEntity(familyId: String): MemberEntity = MemberEntity(
    familyId = familyId,
    uid = uid,
    displayName = displayName,
    role = role.name,
    joinedAt = joinedAt.toEpochMilli(),
    notificationsEnabled = notificationsEnabled,
)

fun ScheduleEntity.toDomain(): FeedingSchedule = FeedingSchedule(
    id = id,
    hour = hour,
    minute = minute,
    label = label,
    enabled = enabled,
    sortOrder = sortOrder,
)

fun FeedingSchedule.toEntity(familyId: String): ScheduleEntity = ScheduleEntity(
    id = id,
    familyId = familyId,
    hour = hour,
    minute = minute,
    label = label,
    enabled = enabled,
    sortOrder = sortOrder,
)

fun MealEntity.toDomain(): Meal = Meal(
    id = id,
    familyId = familyId,
    date = LocalDate.parse(date),
    scheduleId = scheduleId,
    plannedAt = Instant.ofEpochMilli(plannedAt),
    status = MealStatus.fromWire(status),
    fedByUid = fedByUid,
    fedByName = fedByName,
    fedAt = fedAt?.let(Instant::ofEpochMilli),
    pendingSync = pendingSync,
    updatedAt = Instant.ofEpochMilli(updatedAt),
)

fun Meal.toEntity(): MealEntity = MealEntity(
    id = id,
    familyId = familyId,
    date = date.toString(),
    scheduleId = scheduleId,
    plannedAt = plannedAt.toEpochMilli(),
    status = status.name,
    fedByUid = fedByUid,
    fedByName = fedByName,
    fedAt = fedAt?.toEpochMilli(),
    updatedAt = (fedAt ?: plannedAt).toEpochMilli(),
    pendingSync = pendingSync,
)

fun AckEntity.toDomain(): Ack = Ack(
    mealId = mealId,
    uid = uid,
    byName = byName,
    at = Instant.ofEpochMilli(at),
)

fun Ack.toEntity(): AckEntity = AckEntity(
    mealId = mealId,
    uid = uid,
    byName = byName,
    at = at.toEpochMilli(),
)
