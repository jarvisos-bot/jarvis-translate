package com.jarvis.translate

import android.app.Instrumentation
import android.content.Intent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.EditText
import android.widget.CheckBox
import org.json.JSONObject

/** No valid number, network request, approval or account session is used in automation. */
internal object LinkTestAcceptance {
    fun run(test:Instrumentation,report:JSONObject){
        val c=test.targetContext;check(BuildConfig.ACCEPTANCE_TEST&&BuildConfig.LINK_TEST&&c.packageName.endsWith(".acceptance"))
        val wrapper=Class.forName("linktest.Linktest",true,c.classLoader);check(wrapper.getMethod("checkLocalStore").invoke(null)==true);val handle=checkNotNull(wrapper.getMethod("newLinkTest").invoke(null));val start=handle.javaClass.getMethod("start",String::class.java,Boolean::class.javaPrimitiveType);val snapshot=handle.javaClass.getMethod("snapshot")
        check(JSONObject(snapshot.invoke(handle) as String).getString("state")=="idle");check(start.invoke(handle,"",true)==false);check(start.invoke(handle,"15555555555",false)==false);check(JSONObject(snapshot.invoke(handle) as String).getString("state")=="idle")
        check(org.json.JSONArray(handle.javaClass.getMethod("diagnostics").invoke(handle) as String).length()==0)
        // A distinct synthetic-only preference store; do not read or overwrite saved user numbers.
        val fixture=LinkNumbers.Presets("447700900123","593990000000");LinkNumberPresets(c,true).save(fixture);check(LinkNumberPresets(c,true).load()==fixture)
        val clip=checkNotNull(LinkCodeClipboard.clip("ABCDEFGH"));check(clip.getItemAt(0).text.toString()=="ABCDEFGH");check(LinkCodeClipboard.clip(null)==null)
        if(android.os.Build.VERSION.SDK_INT>=33)check(clip.description.extras?.getBoolean(android.content.ClipDescription.EXTRA_IS_SENSITIVE)==true)
        val a=test.startActivitySync(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
        var failure:Throwable?=null
        try{test.runOnMainSync{try{
            fun descendants(v:View):List<View>{val out=mutableListOf(v);if(v is ViewGroup)for(i in 0 until v.childCount)out.addAll(descendants(v.getChildAt(i)));return out}
            fun named(prefix:String)=descendants(a.window.decorView).filterIsInstance<TextView>().first{it.text.toString().startsWith(prefix)}
            named("WhatsApp linked-device setup").performClick();check(named("Temporary pairing experiment").text.isNotEmpty());check(!named("Copy code").isEnabled);val ordered=descendants(a.window.decorView).filterIsInstance<TextView>();check(ordered.indexOf(named("Copy code"))<ordered.indexOf(named("Saved numbers")));val button=named("Request genuine linking code");check(!button.isEnabled)
            val consent=descendants(a.window.decorView).filterIsInstance<CheckBox>().single();val number=descendants(a.window.decorView).filterIsInstance<EditText>().single();check(number.text.isEmpty()&&!consent.isChecked);consent.isChecked=true;check(button.isEnabled);button.performClick();check(number.error!=null);check(named("Not requested").text.isNotEmpty());consent.isChecked=false;check(!button.isEnabled)
            check(a.window.attributes.flags and android.view.WindowManager.LayoutParams.FLAG_SECURE==0)
        }catch(t:Throwable){failure=t}};failure?.let{throw it}}finally{test.runOnMainSync{a.finish()}}
        report.put("local_link_test",JSONObject().put("native_loaded",true).put("idle_diagnostic_trace_empty",true).put("code_copy_payload",true).put("code_first_layout",true).put("encrypted_saved_number_fixture",true).put("actual_temporary_schema",true).put("explicit_consent",true).put("invalid_input_rejected",true).put("user_operated_ui",true).put("screenshots_allowed",true).put("live_request_performed",false))
    }
}
