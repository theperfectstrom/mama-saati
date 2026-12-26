package com.aile.kedimama.core

import com.aile.kedimama.data.model.*
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

class MealClaimTest {
    private val start=1_790_000_000_000L
    private val claim=MealClaim("meal","member","Member",start,start-1000)
    private fun meal(status:MealStatus=MealStatus.PENDING,pending:Boolean=false,revision:Long=start-1000)=Meal(
        id="meal",familyId="family",date=LocalDate.of(2026,10,25),scheduleId="schedule",plannedAt=Instant.ofEpochMilli(start),
        status=status,fedByUid=null,fedByName=null,fedAt=null,pendingSync=pending,updatedAt=Instant.ofEpochMilli(revision))
    @Test fun expiresExactlyAtTenMinutes(){assertTrue(claim.active(start+599_999,meal()));assertFalse(claim.active(start+600_000,meal()))}
    @Test fun fedAlwaysOverridesClaim(){assertFalse(claim.active(start,meal(MealStatus.FED)))}
    @Test fun offlinePendingWritesDoNotShowConfirmedReservation(){assertFalse(claim.active(start,meal(pending=true)))}
    @Test fun fedThenUndoOrRescheduleCannotReviveOldClaim(){assertFalse(claim.active(start+1000,meal(revision=start+500)))}
    @Test fun countdownIsBoundedAndRoundsUp(){assertEquals(10L,claim.minutesRemaining(start));assertEquals(1L,claim.minutesRemaining(start+599_999));assertEquals(0L,claim.minutesRemaining(start+600_000))}
    @Test fun missingRevisionCannotLookConfirmed(){assertFalse(claim.validForRevision(start,null))}
}
