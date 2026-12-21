package com.lujinyu.xiting

/**
 * 会话状态的唯一出口：持有当前快照，变化时通知订阅者。
 *
 * 与 Android 无关，怎么分发由构造参数决定（正式环境在主线程，单测直接调用）。
 * 相同的快照不重复分发——发布方可以每次都调 [accept]，不必自己判断「变没变」。
 * 各出口（通知、小组件、黑幕计时、首页）据此只在自己显示的内容变化时才重做。
 */
internal class SessionHub(private val dispatch:(()->Unit)->Unit) {
    private val listeners=LinkedHashSet<(SessionSnapshot)->Unit>()
    private var dispatching=false
    private var pending=false
    @Volatile var snapshot:SessionSnapshot=SessionSnapshot()
        private set

    /** 发布新快照；与当前相同时什么都不做。 */
    @Synchronized fun accept(next:SessionSnapshot) {
        if(next==snapshot)return
        snapshot=next
        if(dispatching) { pending=true;return }   // 监听器里又发布了状态：外层循环会补发最新的
        dispatching=true
        try {
            do {
                pending=false
                val current=snapshot
                for(listener in listeners.toList())dispatch { listener(current) }
            } while(pending)
        } finally { dispatching=false }
    }

    /** 订阅：立即回放当前快照，返回退订函数（重复调用无害）。同一时刻所有订阅者拿到的是同一份快照。 */
    @Synchronized fun subscribe(listener:(SessionSnapshot)->Unit):()->Unit {
        listeners.add(listener)
        val current=snapshot
        dispatch { listener(current) }
        return { synchronized(this) { listeners.remove(listener) } }
    }
}

/** 快照里按分钟显示时用这个；通知、首页、小组件都用它判断「可见内容变没变」。 */
internal val SessionSnapshot.displayMinute:Int
    get()=if(remainingMs<=0)0 else ((remainingMs+59_999)/60_000).toInt()
