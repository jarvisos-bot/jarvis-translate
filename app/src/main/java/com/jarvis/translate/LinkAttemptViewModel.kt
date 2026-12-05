package com.jarvis.translate

import android.os.SystemClock
import androidx.lifecycle.ViewModel
import org.json.JSONObject
import org.json.JSONArray

/** Retain only the current in-memory experiment across configuration changes. */
internal class LinkAttemptViewModel:ViewModel(){
    internal var session=LinkAttemptSession(SystemClock::elapsedRealtime,LinkDiagnostics{android.util.Log.i("JarvisLinkDiag",it)}){ReflectiveLinkHandle()}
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
    override fun diagnosticStages():List<Pair<String,Long>>{
        val raw=native.javaClass.getMethod("diagnostics").invoke(native) as? String?:return emptyList()
        if(raw.length>4096)return emptyList()
        val a=JSONArray(raw)
        if(a.length()>32)return emptyList()
        return (0 until a.length()).map{val j=a.getJSONObject(it);j.getString("stage") to j.getLong("elapsed_ms")}
    }
    override fun cancel(){native.javaClass.getMethod("cancel").invoke(native)}
}
