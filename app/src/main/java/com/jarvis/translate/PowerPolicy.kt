package com.jarvis.translate

/** Deterministic power policy. No model calls or network activity. */
internal object PowerPolicy {
    data class State(val battery:Int,val saver:Boolean,val severeHeat:Boolean,val connected:Boolean,val interactive:Boolean)
    fun allowInference(s:State):Boolean=s.interactive&&!s.saver&&!s.severeHeat&&s.battery in 15..100
    fun pollDelayMs(s:State,unchanged:Int,failures:Int):Long{
        if(!s.connected||!allowInference(s))return 30_000L
        if(failures>0)return (12_000L*(1L shl (failures-1).coerceIn(0,4))).coerceAtMost(120_000L)
        return if(unchanged<20)3_000L else 10_000L
    }
}
