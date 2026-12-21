package com.lujinyu.xiting

enum class PauseDecision { REQUEST,ALREADY_PAUSED,UNAVAILABLE }

object SleepTimerPolicy {
    // State-aware entry point; unknown states need their own regression cases.
    fun pauseDecision(available:Boolean,state:Int,supportsPause:Boolean):PauseDecision = when {
        !available -> PauseDecision.UNAVAILABLE
        state==2 -> PauseDecision.ALREADY_PAUSED
        state !in listOf(3,6,8) || !supportsPause -> PauseDecision.UNAVAILABLE
        else -> PauseDecision.REQUEST
    }
    const val MAX_DURATION_MS=600L*60_000
    fun deadline(minutes:Long,endAt:Long,wallNow:Long,elapsedNow:Long):Long {
        val duration=when {
            endAt>0 -> if(endAt<=wallNow)0L else (endAt-wallNow).coerceAtMost(MAX_DURATION_MS)
            minutes>0 -> minutes.coerceAtMost(600)*60_000
            else -> 0L
        }
        return if(duration<=0)0 else elapsedNow+duration
    }
}

/** 「听完这集」定时走一步之后的状态。[keeping]=true 表示还跟着本集，一秒后再看。 */
internal data class EpisodeTick(val waiting:Boolean,val remainingMs:Long,val graceAt:Long,val deadline:Long,val keeping:Boolean)

/** 跟随单集进度推进定时的纯计算；读进度、开关定时器等副作用仍留在服务里。 */
internal object EpisodeTimerPolicy {
    /** 片尾余量：给慢切集的播放器留出提交下一集的时间，也作为播完后的宽限 */
    const val TAIL_MS=4_000L

    fun step(remainingOfEpisode:Long,advancing:Boolean,previousGraceAt:Long,now:Long):EpisodeTick {
        val waiting=!advancing
        val remaining=remainingOfEpisode.coerceAtMost(SleepTimerPolicy.MAX_DURATION_MS)+TAIL_MS
        // 暂停、缓冲或还没到片尾：截止时刻跟着进度走，清掉宽限
        if(waiting || remainingOfEpisode>0)return EpisodeTick(waiting,remaining,0,now+remaining,true)
        // 播完了：给 4 秒宽限，宽限只在第一次进入时定下，之后不再顺延
        val grace=if(previousGraceAt==0L)now+TAIL_MS else previousGraceAt
        return EpisodeTick(waiting,remaining,grace,grace,false)
    }
}
