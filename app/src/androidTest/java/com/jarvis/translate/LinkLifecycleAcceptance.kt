package com.jarvis.translate

import android.app.Activity
import android.app.Application
import android.app.Instrumentation
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import org.json.JSONObject
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/** Actual activity recreation with a fake handle; no native account adapter in this APK. */
internal object LinkLifecycleAcceptance {
    private class Fake:LinkAttemptHandle {
        var starts=0;var cancels=0;var state=LinkAttemptSnapshot("code_ready","ABCDEFGH")
        override fun start(number:String,consent:Boolean):Boolean {starts++;return consent}
        override fun snapshot()=state
        override fun cancel(){cancels++}
    }
    private fun descendants(v:View):List<View>{val out=mutableListOf(v);if(v is ViewGroup)for(i in 0 until v.childCount)out.addAll(descendants(v.getChildAt(i)));return out}
    private fun named(a:Activity,prefix:String)=descendants(a.window.decorView).filterIsInstance<TextView>().first{it.text.toString().startsWith(prefix)}
    fun run(test:Instrumentation,report:JSONObject){
        val c=test.targetContext;check(BuildConfig.ACCEPTANCE_TEST&&BuildConfig.LIFECYCLE_FIXTURE&&!BuildConfig.LINK_TEST&&!BuildConfig.NATIVE_PROBE)
        check(runCatching{Class.forName("linktest.Linktest",false,c.classLoader)}.isFailure)
        val original=test.startActivitySync(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
        val app=original.application;val next=AtomicReference<MainActivity>();val ready=CountDownLatch(1)
        val callback=object:Application.ActivityLifecycleCallbacks{
            override fun onActivityCreated(a:Activity,b:Bundle?){}
            override fun onActivityStarted(a:Activity){}
            override fun onActivityResumed(a:Activity){if(a is MainActivity&&a!==original){next.set(a);ready.countDown()}}
            override fun onActivityPaused(a:Activity){}
            override fun onActivityStopped(a:Activity){}
            override fun onActivitySaveInstanceState(a:Activity,b:Bundle){}
            override fun onActivityDestroyed(a:Activity){}
        }
        val fake=Fake();val session=LinkAttemptSession(SystemClock::elapsedRealtime){fake}
        var failure:Throwable?=null
        fun main(checks:()->Unit){failure=null;test.runOnMainSync{try{checks()}catch(t:Throwable){failure=t}};failure?.let{throw it}}
        try{
            main{original.linkAttempt.session=session;check(session.start("15555555555",true));named(original,"WhatsApp linked-device setup").performClick();check(named(original,"Copy code").isEnabled);app.registerActivityLifecycleCallbacks(callback);original.recreate()}
            check(ready.await(15,TimeUnit.SECONDS)){"Recreated activity not resumed"}
            val a=checkNotNull(next.get());main{check(a.linkAttempt.session===session);check(fake.starts==1&&fake.cancels==0);check(named(a,"Copy code").isEnabled);check(named(a,"Enter this code yourself").text.isNotEmpty());fake.state=LinkAttemptSnapshot("server_rejected")}
            SystemClock.sleep(700)
            main{check(!named(a,"Copy code").isEnabled);check(named(a,"WhatsApp rejected").text.toString().contains("No retry"));check(fake.starts==1&&fake.cancels==0);named(a,"‹ Back to groups").performClick();check(fake.starts==1)}
            report.put("lifecycle_fixture",JSONObject().put("actual_activity_recreation",true).put("same_session",true).put("no_duplicate_request",true).put("rejection_terminal",true).put("copy_disabled_after_failure",true).put("network_adapter_absent",true).put("live_access",false))
        }finally{main{app.unregisterActivityLifecycleCallbacks(callback);(next.get()?:original).finish()}}
    }
}
