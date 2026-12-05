package com.jarvis.translate

import android.app.Activity
import android.os.SystemClock
import android.text.InputType
import android.view.View
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject

/** Opt-in, on-device experiment. No remote account actions or persistent session. */
internal class LocalLinkTestUi(private val activity:ComponentActivity,private val ui:ChatUi,private val container:LinearLayout){
    private var watcher:Job?=null
    private var native:Any?=null
    private var closed=false
    private fun createNative():Any {
        check(BuildConfig.ACCEPTANCE_TEST&&BuildConfig.LINK_TEST)
        return Class.forName("linktest.Linktest").getMethod("newLinkTest").invoke(null)?:error("Native link test unavailable")
    }
    private fun call(name:String):Any?=native?.let{it.javaClass.getMethod(name).invoke(it)}
    private fun normalise(value:String):String? {
        val v=value.trim().removePrefix("+").replace(Regex("[ ()-]"),"")
        return v.takeIf{it.matches(Regex("[1-9][0-9]{6,14}"))}
    }
    init {
        require(BuildConfig.ACCEPTANCE_TEST&&BuildConfig.LINK_TEST)
        ui.add(container,ui.text("Temporary pairing experiment",18f,ui.green,true),8)
        ui.add(container,ui.text("Separate test account only. This unofficial protocol test requests a genuine code on your phone, then disconnects and discards the temporary session. It does not collect group messages or create a usable permanent connection. Your main WhatsApp account is not approved for this test. Unofficial clients can lead to restrictions.",13f,ui.muted),6)
        val number=EditText(activity).apply{inputType=InputType.TYPE_CLASS_PHONE;hint="Test number, including country code";setTextColor(ui.white);setHintTextColor(ui.muted);setSingleLine();isSaveEnabled=false;importantForAutofill=View.IMPORTANT_FOR_AUTOFILL_NO}
        ui.add(container,number,12)
        val consent=CheckBox(activity).apply{text="I own and control this separate test account. I understand that I must remove the experimental linked device in official WhatsApp after the test, even if it is interrupted.";setTextColor(ui.white);isSaveEnabled=false}
        ui.add(container,consent,10)
        val status=ui.text("Not requested",15f,ui.muted,true);ui.add(container,status,12)
        val code=ui.text("",34f,ui.white,true).apply{gravity=android.view.Gravity.CENTER;isSaveEnabled=false};ui.add(container,code,8)
        val open=ui.action("Open official WhatsApp"){
            val i=activity.packageManager.getLaunchIntentForPackage("com.whatsapp");if(i!=null)activity.startActivity(i)else Toast.makeText(activity,"Official WhatsApp not installed",Toast.LENGTH_SHORT).show()
        }
        var busy=false
        val cancel=ui.action("Cancel pairing test"){try{call("cancel");status.text="Cancelling…";code.text=""}catch(_:Exception){status.text="Close setup to end the test."}}.apply{isEnabled=false;alpha=.5f}
        lateinit var request:View
        fun update(){request.isEnabled=!busy&&consent.isChecked;request.alpha=if(request.isEnabled)1f else .5f;cancel.isEnabled=busy;cancel.alpha=if(busy)1f else .5f;number.isEnabled=!busy;consent.isEnabled=!busy}
        request=ui.action("Request genuine linking code"){
            if(closed||busy||!consent.isChecked)return@action
            val digits=normalise(number.text.toString());if(digits==null){number.error="Enter an international test-account number";return@action}
            try{
                native=createNative();val n=checkNotNull(native)
                val started=n.javaClass.getMethod("start",String::class.java,Boolean::class.javaPrimitiveType).invoke(n,digits,true)==true
                if(!started){status.text="Request could not start";return@action}
                number.text.clear();busy=true;code.text="";status.text="Requesting code from WhatsApp…";update()
                val startedAt=SystemClock.elapsedRealtime()
                watcher=activity.lifecycleScope.launch{
                    try{while(!closed){
                        val j=JSONObject(call("snapshot") as String);val state=j.getString("state")
                        if(state=="connecting"||state=="cancelling"||state=="code_ready"){
                            val seconds=((120000L-(SystemClock.elapsedRealtime()-startedAt)).coerceAtLeast(0L)+999L)/1000L
                            status.text=when(state){"code_ready"->"Enter this code yourself in official WhatsApp · up to ${seconds}s remaining";"cancelling"->"Cancelling…";else->"Connecting to WhatsApp…"}
                            code.text=if(state=="code_ready")j.optString("code").takeIf{it.matches(Regex("[1-9A-HJ-NP-TV-Z]{8}"))}?.chunked(4)?.joinToString(" ").orEmpty()else ""
                            delay(350);continue
                        }
                        code.text="";status.text=when(state){"linked_test_complete"->"Pairing test completed. The temporary session has been discarded. Remove the experimental device in official WhatsApp now.";"expired"->"Request expired. Start a new request manually.";"cancelled"->"Request cancelled.";"additional_verification_required"->"Additional verification required; test stopped.";else->"Pairing test failed or closed. Check the test account and network; no retry was made."};break
                    }}catch(e:kotlinx.coroutines.CancellationException){throw e}catch(_:Exception){code.text="";status.text="Native test failed."}finally{try{call("cancel")}catch(_:Exception){};native=null;busy=false;if(!closed){consent.isChecked=false;update()}}
                }
            }catch(_:Exception){try{call("cancel")}catch(_:Exception){};native=null;busy=false;status.text="Native test unavailable.";update()}
        }
        consent.setOnCheckedChangeListener{_,_->update()};update();ui.add(container,request,12);ui.add(container,open,4);ui.add(container,cancel,4)
        ui.add(container,ui.text("In official WhatsApp: Linked devices → Link a device → Link with phone number instead. The experimental device may be labelled Chrome (Android). Verify the link yourself. Never send or share your linking code. Return here to see the result. Remove the experimental linked device afterwards.",13f,ui.muted),14)
    }
    fun close(){closed=true;try{call("cancel")}catch(_:Exception){};watcher?.cancel();watcher=null;native=null}
}
