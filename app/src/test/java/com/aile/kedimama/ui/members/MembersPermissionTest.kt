package com.aile.kedimama.ui.members

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * "Hesabı sil" düğmesinin görünürlük kuralını kilitler (regresyon koruması).
 *
 * Not: Bu yalnızca arayüz kolaylığıdır. Gerçek yetki sunucuda
 * (`functions/src/index.ts` → `deleteMemberAccount`) ve Firestore güvenlik
 * kurallarında (`firestore.rules` → members delete) doğrulanır; ilgili sunucu
 * kararı `functions/src/deleteMemberPolicy.test.ts` ile test edilir.
 */
class MembersPermissionTest {

    @Test
    fun `sahip baska bir uyeyi silebilir`() {
        assertTrue(canDeleteMember(isOwner = true, currentUid = "owner", memberUid = "member"))
    }

    @Test
    fun `sahip kendi hesabini silemez`() {
        assertFalse(canDeleteMember(isOwner = true, currentUid = "owner", memberUid = "owner"))
    }

    @Test
    fun `normal uye kimseyi silemez`() {
        assertFalse(canDeleteMember(isOwner = false, currentUid = "m1", memberUid = "m2"))
        assertFalse(canDeleteMember(isOwner = false, currentUid = "m1", memberUid = "m1"))
    }
}
