package com.jarvis.translate

import android.os.SystemClock
import androidx.lifecycle.ViewModel
import org.json.JSONObject

/** Retain only the current in-memory experiment across configuration changes. */
internal class LinkAttemptViewModel:ViewModel(){
    internal var session=LinkAttemptSession(SystemClock::elapsedRealtime){ReflectiveLinkHandle()}
    override fun onCleared(){session.interrupt();super.onCleared()}
}
private class ReflectiveLinkHandle:LinkAttemptHandle{
    init{check(BuildConfig.ACCEPTANCE_TEST&&BuildConfig.LINK_TEST)}
    private val native=checkNotNull(Class.forName("linktest.Linktest").getMethod("newLinkTest").invoke(null))
    override fun start(number:String,consent:Boolean):Boolean=native.javaClass.getMethod("start",String::class.java,Boolean::class.javaPrimitiveType).invoke(native,number,consent)==true
    override fun snapshot():LinkAttemptSnapshot{
        val j=JSONObject(native.javaClass.getMethod("snapshot").invoke(native) as String)
        return LinkAttemptSnapshot(j.getString("state"),j.optString("code").takeIf{it.isNotBlank()})
    }
    override fun cancel(){native.javaClass.getMethod("cancel").invoke(native)}
}
