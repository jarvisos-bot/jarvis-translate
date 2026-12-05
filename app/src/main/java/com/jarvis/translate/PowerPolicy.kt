package com.jarvis.translate

/** Deterministic power policy. No model calls or network activity. */
internal object PowerPolicy {
    data class State(val battery:Int,val saver:Boolean,val severeHeat:Boolean,val connected:Boolean,val interactive:Boolean)
    fun allowInference(s:State):Boolean=s.interactive&&!s.saver&&!s.severeHeat&&s.battery in 15..100
}
