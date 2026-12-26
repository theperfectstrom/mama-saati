package com.aile.kedimama.notify

import org.junit.Assert.assertEquals
import org.junit.Test

class NotificationHealthRulesTest {
    @Test fun globalPermissionOverridesChannelReadiness() {
        assertEquals(ChannelHealth.APP_BLOCKED,NotificationHealthRules.channel(false,true,false,false,true,true))
    }
    @Test fun missingChannelIsNotReady() {
        assertEquals(ChannelHealth.MISSING,NotificationHealthRules.channel(true,false,false,false,false,false))
    }
    @Test fun blockedGroupOverridesOpenChannel() {
        assertEquals(ChannelHealth.BLOCKED,NotificationHealthRules.channel(true,true,false,true,true,true))
    }
    @Test fun blockedChannelOverridesSound() {
        assertEquals(ChannelHealth.BLOCKED,NotificationHealthRules.channel(true,true,true,false,true,true))
    }
    @Test fun noSoundAndLowImportanceAreBothSilent() {
        assertEquals(ChannelHealth.SILENT,NotificationHealthRules.channel(true,true,false,false,false,true))
        assertEquals(ChannelHealth.SILENT,NotificationHealthRules.channel(true,true,false,false,true,false))
    }
    @Test fun openAudibleChannelIsReady() {
        assertEquals(ChannelHealth.READY,NotificationHealthRules.channel(true,true,false,false,true,true))
    }
}
