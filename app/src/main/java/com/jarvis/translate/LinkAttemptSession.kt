package com.jarvis.translate

/** Activity-independent state for the bounded, temporary pairing experiment. No credential persistence. */
internal data class LinkAttemptSnapshot(val state:String,val code:String?=null,val remainingSeconds:Long=0){
    val active:Boolean get()=state in listOf("connecting","code_ready","cancelling")
}
internal interface LinkAttemptHandle {
    fun start(number:String,consent:Boolean):Boolean
    fun snapshot():LinkAttemptSnapshot
    fun cancel()
    fun diagnosticStages():List<Pair<String,Long>> = emptyList()
}
internal class LinkAttemptSession(private val clock:()->Long,private val diagnostics:LinkDiagnostics=LinkDiagnostics(),private val factory:()->LinkAttemptHandle){
    private var handle:LinkAttemptHandle?=null
    private var deadline=0L
    private var nativeSeen=0
    fun lifecycle(event:String){diagnostics.lifecycle(event)}
    private fun trace(h:LinkAttemptHandle){
        try{val events=h.diagnosticStages().take(32);for((stage,ms) in events.drop(nativeSeen))diagnostics.native(stage,ms);nativeSeen=events.size}catch(_:Exception){}
    }
    private fun recordState(next:LinkAttemptSnapshot){if(next.state!=last.state)diagnostics.state(next.state);last=next}
    private var last=LinkAttemptSnapshot("idle")
    fun start(number:String,consent:Boolean):Boolean{
        if(!consent||LinkNumbers.normalise(number)!=number||handle!=null)return false
        var candidate:LinkAttemptHandle?=null
        return try{
            candidate=factory()
            if(!candidate.start(number,true)){recordState(LinkAttemptSnapshot("start_failed"));false}
            else{handle=candidate;nativeSeen=0;deadline=clock()+120000L;recordState(LinkAttemptSnapshot("connecting",remainingSeconds=120));true}
        }catch(_:Exception){try{candidate?.cancel()}catch(_:Exception){};recordState(LinkAttemptSnapshot("initialisation_failed"));false}
    }
    fun snapshot():LinkAttemptSnapshot{
        val h=handle?:return last
        val remaining=((deadline-clock()).coerceAtLeast(0L)+999L)/1000L
        if(remaining==0L){finish("expired",true);return last}
        return try{
            val current=h.snapshot();trace(h)
            if(current.active){recordState(LinkAttemptSnapshot(current.state,if(current.state=="code_ready")LinkCodeClipboard.value(current.code)else null,remaining))}
            else{finish(current.state,false)}
            last
        }catch(_:Exception){finish("connection_failed",true);last}
    }
    fun cancel(){if(handle!=null)finish("cancelled",true)}
    fun interrupt(){if(handle!=null)finish("interrupted",true)}
    fun restoreInterrupted(){if(handle==null&&last.state=="idle"){diagnostics.lifecycle("restored_after_process_loss");recordState(LinkAttemptSnapshot("interrupted"))}}
    private fun finish(state:String,cancel:Boolean){
        val h=handle;handle=null;deadline=0L
        recordState(LinkAttemptSnapshot(state))
        if(cancel)try{h?.cancel()}catch(_:Exception){}
    }
}
