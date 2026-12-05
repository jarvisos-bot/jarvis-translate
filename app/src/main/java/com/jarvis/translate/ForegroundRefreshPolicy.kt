package com.jarvis.translate

/** Do not acknowledge a changed revision while the visible screen cannot refresh. */
internal object ForegroundRefreshPolicy {
    fun shouldRefresh(previous:String?,incoming:String,screenReady:Boolean,audioPlaying:Boolean,localProcessing:Boolean):Boolean =
        previous!=incoming && screenReady && !audioPlaying && !localProcessing
}
