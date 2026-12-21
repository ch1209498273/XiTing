package com.lujinyu.xiting

import android.content.Context
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import org.json.JSONObject

/**
 * 会话状态的唯一来源。持久检查点里不含媒体身份或 token。
 *
 * 任何一方改了状态都从这里发布；通知、小组件、黑幕计时、首页通过 [subscribe] 各自渲染，
 * 不再靠二十几处调用点挨个去刷——「某一处显示旧值」这类 bug 的根源就是靠人记得去刷。
 */
internal object SessionRuntime {
    private const val CHECKPOINT="session_checkpoint_v1"
    private const val SCENE="listening_scene_v1"
    private var coordinator=SessionCoordinator()
    private val main by lazy { Handler(Looper.getMainLooper()) }
    // 订阅者都是界面出口：在主线程上发布就同步分发（服务依赖「发布即已重发通知」的先后次序），
    // 其它线程发布则投递到主线程
    private val hub=SessionHub { action -> if(Looper.myLooper()==Looper.getMainLooper())action() else main.post(action) }
    fun snapshot():SessionSnapshot=hub.snapshot

    /** 订阅会话状态：立即回放当前快照，回调在主线程；返回退订函数。 */
    fun subscribe(listener:(SessionSnapshot)->Unit):()->Unit=hub.subscribe(listener)

    @Synchronized fun selectScene(ctx:Context,scene:String) {
        if(scene !in SessionCoordinator.SCENES)return
        ctx.prefs().edit().putString(SCENE,scene).apply();coordinator.scene(scene)
        ctx.prefs().getString(CHECKPOINT,null)?.let { saved ->
            try { ctx.prefs().edit().putString(CHECKPOINT,JSONObject(saved).put("scene",scene).toString()).commit() }
            catch(_:Exception) { }
        }
        hub.accept(coordinator.snapshot)
    }
    @Synchronized fun recover(ctx:Context) {
        if(OverlayService.isRunning)return
        // Settle a previous process's checkpoint before creating a new live coordinator.
        val old=ctx.prefs().getString(CHECKPOINT,null)
        if(old!=null)try {
            val o=JSONObject(old)
            SessionOutcomeStore.record(ctx,SessionOutcome(o.getString("id"),o.getLong("start"),null,
                o.getString("scene"),"interrupted","unconfirmed"))
            ctx.prefs().edit().remove(CHECKPOINT).commit()
            hub.accept(snapshot().copy(assistant=AssistantPhase.INTERRUPTED,curtain=CurtainPhase.OFF,timer=TimerPhase.NONE,remainingMs=0))
        } catch(_:Exception) { /* Preserve malformed/unwritable checkpoint for diagnosis. */ }
    }
    @Synchronized fun started(ctx:Context) {
        recover(ctx)
        coordinator=SessionCoordinator()
        coordinator.scene(ctx.prefs().getString(SCENE,"continuous") ?: "continuous")
        publish(ctx,coordinator.snapshot.copy(assistant=AssistantPhase.RUNNING))
    }
    @Synchronized fun begin(ctx:Context) {
        if(snapshot().id.isNotEmpty() && ctx.prefs().contains(CHECKPOINT))return
        val now=System.currentTimeMillis()
        coordinator.begin(java.util.UUID.randomUUID().toString(),now,snapshot().scene)
        val s=coordinator.snapshot
        val checkpoint=JSONObject().put("id",s.id).put("start",now).put("scene",s.scene)
        ctx.prefs().edit().putString(CHECKPOINT,checkpoint.toString()).commit()
        hub.accept(s)
    }
    @Synchronized fun publish(ctx:Context,snapshot:SessionSnapshot) {
        coordinator.update(snapshot.assistant,snapshot.curtain,snapshot.playback,snapshot.timer,snapshot.remainingMs,snapshot.pauseKeepBlack)
        hub.accept(coordinator.snapshot)
    }
    @Synchronized fun pause(ctx:Context,report:PauseReport,sessionId:String=snapshot().id) {
        if(sessionId==snapshot().id) { coordinator.pause(report);hub.accept(coordinator.snapshot) }
        // Update an already-written timer outcome without adding a second row.
        if(sessionId.isNotEmpty() && (sessionId!=snapshot().id || !ctx.prefs().contains(CHECKPOINT))) {
            try { SessionOutcomeStore.list(ctx).firstOrNull { it.id==sessionId }?.let {
                SessionOutcomeStore.record(ctx,it.copy(pause=report.name.lowercase(java.util.Locale.ROOT)))
            } } catch(_:Exception) { }
        }
    }
    @Synchronized fun finish(ctx:Context,reason:SessionEndReason,knownTime:Boolean=true) {
        val result=coordinator.finish(reason,if(knownTime)System.currentTimeMillis() else null) ?: return
        try {
            SessionOutcomeStore.record(ctx,SessionOutcome(result.id,result.startedAt,result.endedAt,result.scene,result.reason,result.pause))
            ctx.prefs().edit().remove(CHECKPOINT).commit()
        } catch(_:Exception) { /* Keep checkpoint; never crash the service or invent a saved result. */ }
        hub.accept(coordinator.snapshot)
    }
    fun playback(state:PlaybackState?):PlaybackReport=when(state?.state) {
        null->PlaybackReport.UNKNOWN
        PlaybackState.STATE_PLAYING->PlaybackReport.PLAYING
        PlaybackState.STATE_PAUSED->PlaybackReport.PAUSED
        PlaybackState.STATE_BUFFERING,PlaybackState.STATE_CONNECTING->PlaybackReport.BUFFERING
        else->PlaybackReport.INVALID
    }
}
