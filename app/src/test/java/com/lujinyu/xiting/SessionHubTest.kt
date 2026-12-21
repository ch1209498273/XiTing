package com.lujinyu.xiting

import org.junit.Assert.*
import org.junit.Test

class SessionHubTest {
    private fun running()=SessionSnapshot(assistant=AssistantPhase.RUNNING)

    @Test fun anUnchangedSnapshotIsNotDeliveredAgain() {
        val seen=mutableListOf<SessionSnapshot>();val hub=SessionHub { it() }
        hub.subscribe { seen+=it }
        hub.accept(SessionSnapshot());hub.accept(running());hub.accept(running().copy())
        assertEquals(listOf(SessionSnapshot(),running()),seen)
    }
    @Test fun subscribingReplaysTheCurrentSnapshot() {
        val hub=SessionHub { it() };hub.accept(running())
        val seen=mutableListOf<SessionSnapshot>()
        hub.subscribe { seen+=it }
        assertEquals(listOf(running()),seen)
    }
    @Test fun unsubscribingStopsDeliveryAndCanBeRepeated() {
        val seen=mutableListOf<SessionSnapshot>();val hub=SessionHub { it() }
        val stop=hub.subscribe { seen+=it };stop();stop()
        hub.accept(running())
        assertEquals(listOf(SessionSnapshot()),seen)
    }
    @Test fun everyListenerSeesTheSameSnapshotInSubscriptionOrder() {
        val order=mutableListOf<String>();val hub=SessionHub { it() }
        hub.subscribe { order+="first:${it.assistant}" }
        hub.subscribe { order+="second:${it.assistant}" }
        hub.accept(running())
        assertEquals(listOf("first:IDLE","second:IDLE","first:RUNNING","second:RUNNING"),order)
    }
    @Test fun publishingFromInsideAListenerEndsAtTheLatestSnapshot() {
        val seen=mutableListOf<TimerPhase>();val hub=SessionHub { it() }
        hub.subscribe { s->
            seen+=s.timer
            if(s.assistant==AssistantPhase.RUNNING&&s.timer==TimerPhase.NONE)hub.accept(s.copy(timer=TimerPhase.FIXED))
        }
        hub.accept(running())
        assertEquals(listOf(TimerPhase.NONE,TimerPhase.NONE,TimerPhase.FIXED),seen)
        assertEquals(TimerPhase.FIXED,hub.snapshot.timer)
    }
    @Test fun aListenerThatLeavesDuringDispatchIsNotCalledAgain() {
        val seen=mutableListOf<Int>();val hub=SessionHub { it() }
        lateinit var leave:()->Unit
        hub.subscribe { if(it.remainingMs>0) { seen+=1;leave() } }.also { leave=it }
        hub.subscribe { seen+=2 }
        hub.accept(SessionSnapshot(remainingMs=1000));hub.accept(SessionSnapshot(remainingMs=2000))
        assertEquals(listOf(2,1,2,2),seen)
    }
    @Test fun dispatchDecidesWhereListenersRun() {
        val posted=mutableListOf<()->Unit>();val seen=mutableListOf<AssistantPhase>()
        val hub=SessionHub { posted+=it }
        hub.subscribe { seen+=it.assistant }
        hub.accept(running())
        assertTrue(seen.isEmpty())
        while(posted.isNotEmpty())posted.removeAt(0)()
        assertEquals(listOf(AssistantPhase.IDLE,AssistantPhase.RUNNING),seen)
    }
    @Test fun displayMinuteRoundsUpSoPerSecondChangesStayInOneMinute() {
        assertEquals(0,SessionSnapshot().displayMinute)
        for((ms,minute) in listOf(1L to 1,59_999L to 1,60_000L to 1,60_001L to 2,119_999L to 2))
            assertEquals("$ms ms",minute,SessionSnapshot(remainingMs=ms).displayMinute)
    }
}
