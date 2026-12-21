package com.lujinyu.xiting

/** 一次黑幕会话结束时的结算结果。 */
internal data class SettledSession(val endedAt:Long,val durationMs:Long,val lockedOutMs:Long)

/**
 * 会话结算的纯计算：时长、锁屏扣除、能量进位、稀有能量掉落。
 * 以前这些算式写在 BlackOverlay.hide() 里，JVM 上测不到。
 */
internal object SessionSettlement {
    const val RARE_MIN_MS=300_000L
    const val RARE_MIN_BONUS=15

    /**
     * 时长优先用单调时钟（系统时间被改、跨天都不受影响）；
     * 只有设备中途重启（elapsed 回绕为负）才退回墙钟差。
     * 锁屏期间不算听剧，从时长里扣除；不足 1 分钟的会话不记录（见 SessionLog.add）。
     */
    fun settle(startedAtWall:Long,startedAtElapsed:Long,lockedTotalMs:Long,lockStartedAt:Long,
        nowWall:Long,nowElapsed:Long):SettledSession {
        val elapsed=nowElapsed-startedAtElapsed
        val raw=if(elapsed>=0)elapsed else nowWall-startedAtWall
        val locked=lockedTotalMs+if(lockStartedAt>0)(nowElapsed-lockStartedAt).coerceAtLeast(0)else 0
        return SettledSession(nowWall,(raw-locked).coerceAtLeast(0),locked)
    }

    /** 每满 1 分钟 1 点能量，不足 1 分钟的毫秒数结转到下次；返回（本次能量，新的结转毫秒）。 */
    fun energy(carryMs:Long,durationMs:Long):Pair<Int,Long> {
        val total=carryMs+durationMs
        return (total/60_000).toInt() to total%60_000
    }

    /** ≥5 分钟的会话才可能掉稀有能量，加成 = 分钟数，至少 15。 */
    fun rareBonus(durationMs:Long):Int=
        if(durationMs>=RARE_MIN_MS)(durationMs/60_000).toInt().coerceAtLeast(RARE_MIN_BONUS)else 0
}
