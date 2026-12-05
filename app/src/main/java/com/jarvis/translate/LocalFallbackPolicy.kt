package com.jarvis.translate

/** Foreground-only, once per content version. No network or model calls in policy. */
internal class LocalFallbackPolicy(private val capacity:Int=100) {
    private data class Observation(val since:Long,var attempted:Boolean=false)
    private val observed=object:LinkedHashMap<String,Observation>(capacity+1,.75f,true){
        override fun removeEldestEntry(eldest:MutableMap.MutableEntry<String,Observation>?)=size>capacity
    }
    fun observe(key:String,status:String,now:Long){
        if(!pending(status)){observed.remove(key);return}
        if(key !in observed)observed[key]=Observation(now)
    }
    fun eligible(key:String,status:String,kind:String,now:Long):Boolean{
        val entry=observed[key]?:return false
        if(entry.attempted||!pending(status)||now<entry.since||kind !in listOf("text","audio"))return false
        return status=="processing_failed" || now-entry.since>=if(kind=="audio")10_000L else 5_000L
    }
    fun attempted(key:String){observed[key]?.attempted=true}
    fun clear(){observed.clear()}
    private fun pending(status:String)=status in listOf("translation_pending","transcription_pending","processing_failed")
}
