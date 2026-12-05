package com.jarvis.translate

/** Activity-independent state for the bounded, temporary pairing experiment. No credential persistence. */
internal data class LinkAttemptSnapshot(val state:String,val code:String?=null,val remainingSeconds:Long=0){
    val active:Boolean get()=state in listOf("connecting","code_ready","cancelling")
}
internal interface LinkAttemptHandle {
    fun start(number:String,consent:Boolean):Boolean
    fun snapshot():LinkAttemptSnapshot
    fun cancel()
}
internal class LinkAttemptSession(private val clock:()->Long,private val factory:()->LinkAttemptHandle){
    private var handle:LinkAttemptHandle?=null
    private var deadline=0L
    private var last=LinkAttemptSnapshot("idle")
    fun start(number:String,consent:Boolean):Boolean{
        if(!consent||LinkNumbers.normalise(number)!=number||handle!=null)return false
        var candidate:LinkAttemptHandle?=null
        return try{
            candidate=factory()
            if(!candidate.start(number,true)){last=LinkAttemptSnapshot("start_failed");false}
            else{handle=candidate;deadline=clock()+120000L;last=LinkAttemptSnapshot("connecting",remainingSeconds=120);true}
        }catch(_:Exception){try{candidate?.cancel()}catch(_:Exception){};last=LinkAttemptSnapshot("initialisation_failed");false}
    }
    fun snapshot():LinkAttemptSnapshot{
        val h=handle?:return last
        val remaining=((deadline-clock()).coerceAtLeast(0L)+999L)/1000L
        if(remaining==0L){finish("expired",true);return last}
        return try{
            val current=h.snapshot()
            if(current.active){last=LinkAttemptSnapshot(current.state,if(current.state=="code_ready")LinkCodeClipboard.value(current.code)else null,remaining)}
            else{finish(current.state,false)}
            last
        }catch(_:Exception){finish("connection_failed",true);last}
    }
    fun cancel(){if(handle!=null)finish("cancelled",true)}
    fun interrupt(){if(handle!=null)finish("interrupted",true)}
    fun restoreInterrupted(){if(handle==null&&last.state=="idle")last=LinkAttemptSnapshot("interrupted")}
    private fun finish(state:String,cancel:Boolean){
        val h=handle;handle=null;deadline=0L
        last=LinkAttemptSnapshot(state)
        if(cancel)try{h?.cancel()}catch(_:Exception){}
    }
}
