package com.lujinyu.xiting

import org.junit.Assert.*
import org.junit.Test

class TimerProjectionTest {
    @Test fun noDeadlineMeansNoneOrEndedDependingOnThePendingResult() {
        assertEquals(TimerPhase.NONE,TimerProjection.phase(0,false,false,false))
        assertEquals(TimerPhase.ENDED,TimerProjection.phase(0,true,true,true))
    }
    @Test fun anArmedDeadlineIsWaitingThenEpisodeThenFixed() {
        assertEquals(TimerPhase.WAITING,TimerProjection.phase(10,true,true,false))
        assertEquals(TimerPhase.WAITING,TimerProjection.phase(10,false,true,false))
        assertEquals(TimerPhase.EPISODE,TimerProjection.phase(10,true,false,false))
        assertEquals(TimerPhase.FIXED,TimerProjection.phase(10,false,false,false))
        // 还没到期时待展示的结果不参与判定
        assertEquals(TimerPhase.FIXED,TimerProjection.phase(10,false,false,true))
    }
    @Test fun nothingRemainsWithoutADeadline() {
        assertEquals(0L,TimerProjection.remainingMs(0,true,5000,100))
        assertEquals(0L,TimerProjection.remainingMs(0,false,0,100))
    }
    @Test fun waitingShowsTheEpisodeEstimateInsteadOfTheDeadline() {
        assertEquals(42L,TimerProjection.remainingMs(1000,true,42,0))
    }
    @Test fun remainingNeverGoesNegative() {
        assertEquals(600L,TimerProjection.remainingMs(1000,false,0,400))
        assertEquals(0L,TimerProjection.remainingMs(1000,false,0,5000))
    }
}
