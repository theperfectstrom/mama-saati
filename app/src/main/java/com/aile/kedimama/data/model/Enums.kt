package com.aile.kedimama.data.model

/** Bir mama öğününün durumu. */
enum class MealStatus {
    PENDING,
    FED,
    LATE;

    companion object {
        fun fromWire(value: String?): MealStatus = when (value?.uppercase()) {
            "FED" -> FED
            "LATE" -> LATE
            else -> PENDING
        }
    }
}

/** Aile içindeki rol. */
enum class MemberRole {
    OWNER,
    MEMBER;

    companion object {
        fun fromWire(value: String?): MemberRole =
            if (value?.uppercase() == "OWNER") OWNER else MEMBER
    }
}

/** Outbox kuyruğundaki işlem tipleri. */
enum class OutboxType {
    MARK_FED,
    UNDO_FED,
    ACK;

    companion object {
        fun fromWire(value: String?): OutboxType? =
            entries.firstOrNull { it.name == value }
    }
}
