package com.jarvis.translate

import android.app.AlertDialog
import android.content.ClipboardManager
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
    private val presets by lazy{LinkNumberPresets(activity)}
    private fun normalise(value:String)=LinkNumbers.normalise(value)
    init {
        require(BuildConfig.ACCEPTANCE_TEST&&BuildConfig.LINK_TEST)
        val status=ui.text("Not requested",15f,ui.muted,true);ui.add(container,status,4)
        val code=ui.text("— — — —   — — — —",32f,ui.white,true).apply{gravity=android.view.Gravity.CENTER;isSaveEnabled=false;contentDescription="Linking code"};ui.add(container,code,6)
        var currentCode:String?=null
        val copy=ui.action("Copy code"){
            try{if(LinkCodeClipboard.copy(activity,currentCode))Toast.makeText(activity,"Code copied",Toast.LENGTH_SHORT).show()}catch(_:Exception){Toast.makeText(activity,"Could not copy code",Toast.LENGTH_SHORT).show()}
        }.apply{isEnabled=false;alpha=.5f}
        fun showCode(value:String?){currentCode=LinkCodeClipboard.value(value);code.text=currentCode?.chunked(4)?.joinToString(" - ")?:"— — — —   — — — —";copy.isEnabled=currentCode!=null;copy.alpha=if(copy.isEnabled)1f else .5f}
        ui.add(container,copy,2)
        ui.add(container,ui.text("Temporary pairing experiment",14f,ui.green,true),6)
        ui.add(container,ui.text("Separate test account only. The temporary session ends after the handshake. WhatsApp authentication is not verified.",12f,ui.muted),4)
        val number=EditText(activity).apply{inputType=InputType.TYPE_CLASS_PHONE;hint="Test number, including country code";setTextColor(ui.white);setHintTextColor(ui.muted);setSingleLine();isSaveEnabled=false;importantForAutofill=View.IMPORTANT_FOR_AUTOFILL_NO}
        val consent=CheckBox(activity).apply{text="I own and control the separate test account I select for this request. I will remove any experimental linked device in official WhatsApp after the test.";setTextColor(ui.white);isSaveEnabled=false}
        var saved=try{presets.load()}catch(_:Exception){LinkNumbers.Presets().also{status.text="Saved numbers unavailable; no data was reset."}}
        var busy=false
        var submit:(String)->Unit={}
        val uk=ui.action("UK · +44 · Not saved"){saved.uk?.let{number.setText("+$it");if(consent.isChecked&&!busy)submit(it)}}
        val ec=ui.action("Ecuador · +593 · Not saved"){saved.ec?.let{number.setText("+$it");if(consent.isChecked&&!busy)submit(it)}}
        fun refreshPresets(){uk.text=saved.uk?.let{"UK · "+LinkNumbers.mask(it)}?:"UK · +44 · Not saved";ec.text=saved.ec?.let{"Ecuador · "+LinkNumbers.mask(it)}?:"Ecuador · +593 · Not saved";uk.isEnabled=!busy&&saved.uk!=null;ec.isEnabled=!busy&&saved.ec!=null;uk.alpha=if(uk.isEnabled)1f else .5f;ec.alpha=if(ec.isEnabled)1f else .5f}
        ui.add(container,ui.text("Saved numbers",14f,ui.green,true),10)
        ui.add(container,consent,4)
        val buttons=ui.row();for(v in listOf(uk,ec))buttons.addView(v,LinearLayout.LayoutParams(0,-2,1f));ui.add(container,buttons,2)
        val saveStatus=ui.text("Confirm the test, then tap a saved number to request a code.",12f,ui.muted);ui.add(container,saveStatus,4)
        val edit=ui.action("Edit saved numbers"){
            if(busy)return@action
            val fields=ui.col(12)
            fun field(hintText:String,value:String?):EditText=EditText(activity).apply{hint=hintText;inputType=InputType.TYPE_CLASS_PHONE;isSaveEnabled=false;importantForAutofill=View.IMPORTANT_FOR_AUTOFILL_NO;setSingleLine();setText(value?.let{"+$it"}.orEmpty())}
            val u=field("UK number (+44)",saved.uk);val e=field("Ecuador number (+593)",saved.ec)
            ui.add(fields,u);ui.add(fields,e,6)
            ui.add(fields,ui.action("Paste both numbers"){
                // Read the clipboard only after the owner explicitly taps Paste.
                try{val clip=activity.getSystemService(ClipboardManager::class.java)?.primaryClip;val pair=LinkNumbers.parsePair(clip?.getItemAt(0)?.text?.toString().orEmpty());if(pair!=null){u.setText("+${pair.uk}");e.setText("+${pair.ec}")}else Toast.makeText(activity,"Copy one UK and one Ecuador number on separate lines",Toast.LENGTH_SHORT).show()}catch(_:Exception){Toast.makeText(activity,"Clipboard unavailable",Toast.LENGTH_SHORT).show()}
            },6)
            val d=AlertDialog.Builder(activity).setTitle("Remember numbers on this phone").setView(fields).setNegativeButton("Cancel",null).setPositiveButton("Save",null).create()
            d.setOnShowListener{d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener{
                val value=LinkNumbers.validate(u.text.toString(),e.text.toString())
                if(value==null){u.error="Check both country codes and number lengths";return@setOnClickListener}
                try{presets.save(value);saved=value;consent.isChecked=false;refreshPresets();saveStatus.text="Numbers saved on this device.";d.dismiss()}catch(_:Exception){saveStatus.text="Unable to save numbers; existing values have not been changed."}
            }};d.show()
        };ui.add(container,edit,3);ui.add(container,number,6)
        val open=ui.action("Open official WhatsApp"){
            val i=activity.packageManager.getLaunchIntentForPackage("com.whatsapp");if(i!=null)activity.startActivity(i)else Toast.makeText(activity,"Official WhatsApp not installed",Toast.LENGTH_SHORT).show()
        }
        val cancel=ui.action("Cancel pairing test"){try{call("cancel");status.text="Cancelling…";showCode(null)}catch(_:Exception){status.text="Close setup to end the test."}}.apply{isEnabled=false;alpha=.5f}
        lateinit var request:View
        fun update(){request.isEnabled=!busy&&consent.isChecked;request.alpha=if(request.isEnabled)1f else .5f;cancel.isEnabled=busy;cancel.alpha=if(busy)1f else .5f;number.isEnabled=!busy;consent.isEnabled=!busy;edit.isEnabled=!busy;refreshPresets()}
        submit=submit@{digits->
            if(closed||busy||!consent.isChecked)return@submit
            try{
                native=createNative();val n=checkNotNull(native)
                val started=n.javaClass.getMethod("start",String::class.java,Boolean::class.javaPrimitiveType).invoke(n,digits,true)==true
                if(!started){status.text="Request could not start. Another request may still be closing.";return@submit}
                number.text.clear();busy=true;showCode(null);status.text="Requesting code from WhatsApp…";update()
                val startedAt=SystemClock.elapsedRealtime()
                watcher=activity.lifecycleScope.launch{
                    try{while(!closed){
                        val j=JSONObject(call("snapshot") as String);val state=j.getString("state")
                        if(state=="connecting"||state=="cancelling"||state=="code_ready"){
                            val seconds=((120000L-(SystemClock.elapsedRealtime()-startedAt)).coerceAtLeast(0L)+999L)/1000L
                            status.text=when(state){"code_ready"->"Enter this code yourself in official WhatsApp · up to ${seconds}s remaining";"cancelling"->"Cancelling…";else->"Connecting to WhatsApp…"}
                            showCode(if(state=="code_ready"&&seconds>0)j.optString("code")else null)
                            delay(350);continue
                        }
                        showCode(null);status.text=LinkTestStatus.terminalMessage(state);break
                    }}catch(e:kotlinx.coroutines.CancellationException){throw e}catch(_:Exception){showCode(null);status.text="Native test failed."}finally{showCode(null);try{call("cancel")}catch(_:Exception){};native=null;busy=false;if(!closed){consent.isChecked=false;update()}}
                }
            }catch(_:Exception){try{call("cancel")}catch(_:Exception){};native=null;busy=false;status.text="Native test unavailable.";update()}
        }
        request=ui.action("Request genuine linking code"){
            if(closed||busy||!consent.isChecked)return@action
            val digits=normalise(number.text.toString());if(digits==null){number.error="Enter an international test-account number";return@action};submit(digits)
        }
        consent.setOnCheckedChangeListener{_,_->update()};update();ui.add(container,request,12);ui.add(container,open,4);ui.add(container,cancel,4)
        ui.add(container,ui.text("In official WhatsApp: Linked devices → Link a device → Link with phone number instead. The experimental device may be labelled Chrome (Android). Verify the link yourself. Paste your code only into official WhatsApp. Never send or share it. Return here to see the result. Remove the experimental linked device afterwards.",13f,ui.muted),14)
    }
    fun close(){closed=true;try{call("cancel")}catch(_:Exception){};watcher?.cancel();watcher=null;native=null}
}
