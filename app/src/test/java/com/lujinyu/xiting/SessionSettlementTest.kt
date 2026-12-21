package com.lujinyu.xiting

import org.junit.Assert.*
import org.junit.Test

class SessionSettlementTest {
    @Test fun durationIsElapsedTimeMinusLockScreenTime() {
        val s=SessionSettlement.settle(startedAtWall=1_000,startedAtElapsed=10_000,lockedTotalMs=60_000,
            lockStartedAt=500_000,nowWall=9_000,nowElapsed=510_000)
        assertEquals(9_000L,s.endedAt)
        assertEquals(430_000L,s.durationMs)
        assertEquals(70_000L,s.lockedOutMs)
    }
    @Test fun withoutLockScreenTheWholeElapsedCounts() {
        val s=SessionSettlement.settle(0,0,0,0,0,90_000)
        assertEquals(90_000L,s.durationMs);assertEquals(0L,s.lockedOutMs)
    }
    @Test fun elapsedRollingBackAfterARebootFallsBackToWallClock() {
        val s=SessionSettlement.settle(startedAtWall=1_000,startedAtElapsed=900_000,lockedTotalMs=0,
            lockStartedAt=0,nowWall=31_000,nowElapsed=5_000)
        assertEquals(30_000L,s.durationMs)
    }
    @Test fun durationNeverGoesNegative() {
        val s=SessionSettlement.settle(0,0,lockedTotalMs=500_000,lockStartedAt=1_000,nowWall=0,nowElapsed=60_000)
        assertEquals(0L,s.durationMs)
    }
    @Test fun energyCarriesTheRemainderIntoTheNextSession() {
        assertEquals(1 to 30_000L,SessionSettlement.energy(0,90_000))
        assertEquals(1 to 15_000L,SessionSettlement.energy(30_000,45_000))
        assertEquals(1 to 0L,SessionSettlement.energy(59_999,1))
        assertEquals(0 to 59_999L,SessionSettlement.energy(0,59_999))
    }
    @Test fun rareBonusStartsAtFiveMinutesAndIsAtLeastFifteen() {
        assertEquals(0,SessionSettlement.rareBonus(299_999))
        assertEquals(15,SessionSettlement.rareBonus(300_000))
        assertEquals(15,SessionSettlement.rareBonus(600_000))
        assertEquals(30,SessionSettlement.rareBonus(1_800_000))
    }
}
