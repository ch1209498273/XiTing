package com.lujinyu.xiting

import org.junit.Assert.*
import org.junit.Test

class EpisodeTimerPolicyTest {
    @Test fun anAdvancingEpisodeMovesTheDeadlineWithItAndClearsGrace() {
        val t=EpisodeTimerPolicy.step(remainingOfEpisode=120_000,advancing=true,previousGraceAt=9_000,now=1_000)
        assertFalse(t.waiting);assertTrue(t.keeping)
        assertEquals(124_000L,t.remainingMs);assertEquals(125_000L,t.deadline);assertEquals(0L,t.graceAt)
    }
    @Test fun aPausedEpisodeWaitsInsteadOfCountingDown() {
        val t=EpisodeTimerPolicy.step(remainingOfEpisode=120_000,advancing=false,previousGraceAt=0,now=1_000)
        assertTrue(t.waiting);assertTrue(t.keeping);assertEquals(125_000L,t.deadline)
    }
    @Test fun aFinishedEpisodeGetsAFourSecondGraceThatNeverExtends() {
        val first=EpisodeTimerPolicy.step(remainingOfEpisode=0,advancing=true,previousGraceAt=0,now=10_000)
        assertFalse(first.waiting);assertFalse(first.keeping)
        assertEquals(14_000L,first.graceAt);assertEquals(14_000L,first.deadline)
        val later=EpisodeTimerPolicy.step(remainingOfEpisode=0,advancing=true,previousGraceAt=first.graceAt,now=10_900)
        assertEquals(14_000L,later.graceAt);assertEquals(14_000L,later.deadline)
    }
    @Test fun remainingIsCappedAtTheLongestAllowedTimer() {
        val t=EpisodeTimerPolicy.step(SleepTimerPolicy.MAX_DURATION_MS+50_000,true,0,0)
        assertEquals(SleepTimerPolicy.MAX_DURATION_MS+EpisodeTimerPolicy.TAIL_MS,t.remainingMs)
    }
}
