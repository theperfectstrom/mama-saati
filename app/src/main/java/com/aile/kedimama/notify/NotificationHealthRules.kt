package com.aile.kedimama.notify

enum class ChannelHealth { APP_BLOCKED, MISSING, BLOCKED, SILENT, READY }

object NotificationHealthRules {
    fun channel(appAllowed:Boolean, exists:Boolean, blocked:Boolean, groupBlocked:Boolean, soundPresent:Boolean, audibleImportance:Boolean):ChannelHealth = when {
        !appAllowed -> ChannelHealth.APP_BLOCKED
        !exists -> ChannelHealth.MISSING
        blocked || groupBlocked -> ChannelHealth.BLOCKED
        !soundPresent || !audibleImportance -> ChannelHealth.SILENT
        else -> ChannelHealth.READY
    }
}
