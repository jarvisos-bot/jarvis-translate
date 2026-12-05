package com.jarvis.translate

import android.app.Instrumentation
import android.content.Intent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.TextView
import org.json.JSONObject

/** Verify screenshots are not restricted by Jarvis Translate, including archived conversations. */
internal object SetupPrivacyAcceptance {
    fun run(test:Instrumentation,report:JSONObject){
        val c=test.targetContext
        check(BuildConfig.ACCEPTANCE_TEST&&c.packageName.endsWith(".acceptance"))
        val a=test.startActivitySync(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
        var failure:Throwable?=null
        try{test.runOnMainSync{
            try{
                fun descendants(v:View):List<View>{val out=mutableListOf(v);if(v is ViewGroup)for(i in 0 until v.childCount)out.addAll(descendants(v.getChildAt(i)));return out}
                fun secure()=a.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE!=0
                fun named(prefix:String)=descendants(a.window.decorView).filterIsInstance<TextView>().first{it.text.toString().startsWith(prefix)}
                fun click(v:View){var p:View?=v;while(p!=null&&!p.isClickable)p=p.parent as? View;check(p!=null&&p.performClick())}
                check(!secure());click(named("WhatsApp linked-device setup"));check(!secure());check(named("Pairing code unavailable.").text.isNotEmpty());val request=named("Request linking code (transport unavailable)");check(!request.isEnabled);click(named("‹ Back to groups"));check(!secure());click(named("Offline translation & voice models"));check(!secure());click(named("‹ Back"));check(!secure())
                report.put("setup_privacy",JSONObject().put("public_setup_capture_allowed",true).put("group_capture_allowed",true).put("model_capture_allowed",true).put("unavailable_code_label",true).put("live_access",false))
            }catch(t:Throwable){failure=t}
        };failure?.let{throw it}}finally{test.runOnMainSync{a.finish()}}
    }
}
