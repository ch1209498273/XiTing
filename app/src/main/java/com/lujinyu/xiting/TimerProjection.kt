package com.lujinyu.xiting

/**
 * 定时器字段 → 快照字段的换算。纯函数：
 * 服务里的几个字段怎么组合成 TimerPhase 与 remainingMs，只在这里定义一次。
 */
internal object TimerProjection {
    fun phase(deadline:Long,episodeArmed:Boolean,waiting:Boolean,resultPending:Boolean):TimerPhase=when {
        deadline<=0 && resultPending -> TimerPhase.ENDED
        deadline<=0 -> TimerPhase.NONE
        waiting -> TimerPhase.WAITING
        episodeArmed -> TimerPhase.EPISODE
        else -> TimerPhase.FIXED
    }

    fun remainingMs(deadline:Long,waiting:Boolean,episodeRemainingMs:Long,now:Long):Long=when {
        deadline<=0 -> 0L
        waiting -> episodeRemainingMs
        else -> (deadline-now).coerceAtLeast(0L)
    }
}
