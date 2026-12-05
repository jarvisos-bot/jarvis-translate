package com.jarvis.translate

import android.os.Bundle
import android.view.View
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.ViewModelProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Job
import org.json.JSONObject
import org.json.JSONArray
import com.jarvis.translate.MessageArchivePolicy.Event
import com.jarvis.translate.MessageArchivePolicy.Change
import com.jarvis.translate.MessageArchivePolicy.Result
import com.jarvis.translate.MessageArchivePolicy.Decision
import com.jarvis.translate.MessageArchivePolicy.Message
import com.jarvis.translate.MessageArchivePolicy.Revision

class MainActivity:ComponentActivity(){
    private lateinit var root:LinearLayout
    private val ui by lazy{ChatUi(this)}
    private val archive by lazy{LocalArchive(this,BuildConfig.ACCEPTANCE_TEST)}
    private var generation=0
    private var backAction:(()->Unit)?=null
    private var pickedSpeech:((android.net.Uri)->Unit)?=null
    private var offlineTranslator:com.google.mlkit.nl.translate.Translator?=null
    private var processing:Job?=null
    private var linkTestUi:LocalLinkTestUi?=null
    internal val linkAttempt by lazy{ViewModelProvider(this)[LinkAttemptViewModel::class.java]}
    private var linkScreen=false
    private val speechPicker=registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()){uri->val cb=pickedSpeech;pickedSpeech=null;if(uri!=null)cb?.invoke(uri)}
    private fun dp(n:Int)=ui.dp(n)
    override fun onCreate(savedInstanceState:Bundle?){super.onCreate(savedInstanceState);onBackPressedDispatcher.addCallback(this,object:androidx.activity.OnBackPressedCallback(true){override fun handleOnBackPressed(){val cb=backAction;if(cb!=null)cb()else{isEnabled=false;onBackPressedDispatcher.onBackPressed();isEnabled=true}}});if(savedInstanceState?.getBoolean("link_screen")==true){if(savedInstanceState.getBoolean("link_attempt_active"))linkAttempt.session.restoreInterrupted();linkSetup()}else groups()}
    override fun onSaveInstanceState(outState:Bundle){outState.putBoolean("link_screen",linkScreen);if(linkScreen)outState.putBoolean("link_attempt_active",linkAttempt.session.snapshot().active);super.onSaveInstanceState(outState)}
    override fun onStop(){super.onStop();processing?.cancel()}
    override fun onDestroy(){if(isChangingConfigurations)linkTestUi?.detach()else linkTestUi?.close();linkTestUi=null;processing?.cancel();offlineTranslator?.close();archive.close();super.onDestroy()}
    private fun groupShell(title:String,subtitle:String){
        linkTestUi?.close();linkTestUi=null;linkScreen=false
        backAction=null;pickedSpeech=null;processing?.cancel();offlineTranslator?.close();offlineTranslator=null;generation++;root=ui.col();root.setBackgroundColor(ui.bg);root.fitsSystemWindows=true;setContentView(root)
        val header=ui.col(16);header.setBackgroundColor(ui.toolbar);header.addView(ui.text(title,26f,ui.white,true));ui.add(header,ui.text(subtitle,12f,ui.green),6);root.addView(header);root.addView(ui.divider())
    }
    private fun list():LinearLayout{val s=ScrollView(this);val c=ui.col(12);s.addView(c);root.addView(s,LinearLayout.LayoutParams(-1,0,1f));return c}
    private fun groups(){
        groupShell(if(BuildConfig.ACCEPTANCE_TEST)"Jarvis Translate Local QA" else "Jarvis Translate","PHONE ONLY · NO SERVER · DIRECT LINK NOT AVAILABLE")
        val c=list();ui.add(c,ui.text("WhatsApp connection not linked",19f,ui.white,true),8);ui.add(c,ui.text("Direct linked-device transport is still under development. There is no API-key login or Home1 dependency. Only explicitly selected groups will be archived.",13f,ui.muted),6)
        ui.add(c,ui.action("WhatsApp linked-device setup"){linkSetup()},8)
        ui.add(c,ui.action("Offline translation & voice models"){localModels()},8)
        if(BuildConfig.ACCEPTANCE_TEST)ui.add(c,ui.action("Open synthetic archive test"){seedFixture()},6)
        val slot=ui.col();ui.add(c,slot,12);val g=generation;lifecycleScope.launch{try{val data=withContext(Dispatchers.IO){archive.groups().map{Triple(it,archive.latest(it.id),OwnerBriefing.build(it.owner,archive.messages(it.id,64)))}.sortedWith(compareByDescending<Triple<LocalArchive.Group,Long?,JSONObject>>{it.second?:Long.MIN_VALUE}.thenBy{it.first.name.lowercase()})};if(g==generation){if(data.isEmpty())ui.add(slot,ui.text("No selected groups.",15f,ui.muted),10);for((group,ts,briefing) in data){val o=groupJson(group,ts,briefing);slot.addView(ui.groupRow(o,null){conversation(group.id)});slot.addView(ui.groupBriefing(o){conversation(group.id)});slot.addView(ui.divider())}}}catch(_:Exception){if(g==generation)ui.add(slot,ui.text("Local archive unavailable. No data has been reset.",14f,ui.muted),8)}}
    }
    private fun linkSetup(){
        groupShell("Link WhatsApp","DIRECT PHONE CONNECTION · NOT LINKED");linkScreen=true;backAction={groups()};val c=list()
        if(BuildConfig.ACCEPTANCE_TEST&&(BuildConfig.LINK_TEST||BuildConfig.LIFECYCLE_FIXTURE)){
            linkTestUi=LocalLinkTestUi(this,ui,c,linkAttempt.session);ui.add(c,ui.action("‹ Back to groups"){groups()},8);return
        }
        ui.add(c,ui.action("‹ Back to groups"){groups()});ui.add(c,ui.text("Pairing code unavailable. The connection adapter is not implemented in this build. This is not a WhatsApp authentication error.",14f,ui.muted),6)
        ui.add(c,ui.text("1. When available, request a code in Jarvis Translate.\n2. Open WhatsApp → Linked devices → Link a device → Link with phone number instead.\n3. Verify the device name and enter the eight-character code yourself.\n4. Return here and select the groups to archive.",14f),14)
        ui.add(c,ui.text("Unofficial linked-device clients can lead to account restrictions. First test using a separate account. Never share your linking code with another person or enter it into a chat.",13f,ui.muted),12)
        val button=ui.action("Request linking code (transport unavailable)"){};button.isEnabled=false;button.alpha=.5f;ui.add(c,button,10)
        ui.add(c,ui.action("Open official WhatsApp"){val intent=packageManager.getLaunchIntentForPackage("com.whatsapp");if(intent==null)Toast.makeText(this,"Official WhatsApp not available",Toast.LENGTH_SHORT).show()else startActivity(intent)},6)
    }
    private fun groupJson(group:LocalArchive.Group,ts:Long?,briefing:JSONObject):JSONObject=JSONObject().put("id",group.id).put("name",group.name).put("description",group.description).put("is_mock",group.mock).put("latest_message_ms",ts?:JSONObject.NULL).put("avatar_available",false).put("briefing",briefing)
    private fun seedFixture(){
        check(BuildConfig.ACCEPTANCE_TEST);val g=generation;lifecycleScope.launch{try{withContext(Dispatchers.IO){val group=LocalArchive.Group("fixture-barber","Synthetic test group","Fictional conversation for local QA","Owner",retainHistory=true,mock=true);archive.select(group);if(archive.latest(group.id)==null){val t=System.currentTimeMillis()-180000;archive.ingest(Event(group.id,"fixture-1","fixture-message",Change.MESSAGE,t,t,"Fixture staff","text","Mañana abrimos a las ocho."));archive.ingest(Event(group.id,"fixture-1","fixture-edit",Change.EDIT,t,t+60000,"Fixture staff","text","Mañana abrimos a las nueve."));archive.ingest(Event(group.id,"fixture-2","fixture-message-2",Change.MESSAGE,t+120000,t+120000,"Fixture staff","text","Please confirm the delivery."));archive.ingest(Event(group.id,"fixture-2","fixture-delete",Change.DELETE,t+120000,t+180000,"Fixture staff","text",""))}};if(g==generation)groups()}catch(_:Exception){Toast.makeText(this@MainActivity,"Archive test failed",Toast.LENGTH_SHORT).show()}}
    }
    private fun conversation(id:String){
        groupShell("Local conversation","READ ONLY · ARCHIVED ON THIS DEVICE");backAction={groups()};val c=list();ui.add(c,ui.action("‹ Back to groups"){groups()});val g=generation
        lifecycleScope.launch{try{val data=withContext(Dispatchers.IO){val group=archive.getGroup(id)?:error("Group not selected");Triple(group,archive.latest(id),archive.messages(id))};if(g!=generation)return@launch
            ui.add(c,ui.text(data.first.name,20f,ui.white,true),8);ui.add(c,ui.text(data.first.description.ifBlank{"No group description provided"},13f,ui.muted),6);ui.add(c,ui.text(if(data.first.retainHistory)"Revision history enabled" else "Revision history disabled",12f,ui.green),4)
            if(data.third.isEmpty())ui.add(c,ui.text("No archived messages.",14f,ui.muted),10)
            for(m in data.third){val r=m.current;val o=JSONObject().put("id",m.messageId).put("sender",m.sender.ifBlank{"Unknown sender"}).put("timestamp_ms",m.messageMs).put("kind",m.kind).put("original",r?.original.orEmpty()).put("english",r?.english.orEmpty()).put("language",r?.language.orEmpty()).put("status",if(m.deletedAt!=null)"deleted" else if(m.revisions.size>1)"edited" else if(r?.english.isNullOrBlank())"translation pending" else "ready");ui.message(c,o){}
                if(m.deletedAt!=null)ui.add(c,ui.text(if(r==null)"Deletion observed; original content not available." else "Deletion observed after receipt. Archived content retained by local policy.",12f,ui.muted),2,6)
                if(m.revisions.size>1)ui.add(c,ui.action("Revision history (${m.revisions.size})"){history(m)},2)
                if(m.deletedAt==null&&m.kind=="text"&&r!=null&&r.english.isBlank())ui.add(c,ui.action("Translate on this device"){translate(id,m,r,g)},2,6)
            }
        }catch(_:Exception){if(g==generation)ui.add(c,ui.text("Unable to open the local archive.",14f,ui.muted),10)}}
    }
    private fun translate(id:String,m:Message,r:Revision,g:Int){
        if(processing?.isActive==true)return
        if(!PowerPolicy.allowInference(DevicePower.state(this))){Toast.makeText(this,"Translation paused to protect battery or temperature",Toast.LENGTH_SHORT).show();return}
        processing=lifecycleScope.launch{try{val result=withContext(Dispatchers.IO){LocalText.translate(r.original);};withContext(Dispatchers.IO){archive.translated(id,m.messageId,r.eventId,r.original,result.english,result.language)};if(g==generation)conversation(id)}catch(e:kotlinx.coroutines.CancellationException){throw e}catch(_:Exception){if(g==generation)Toast.makeText(this@MainActivity,"Local translation unavailable. Check Models.",Toast.LENGTH_SHORT).show()}}
    }
    private fun history(m:Message){val content=ui.col(14);for(r in m.revisions){ui.add(content,ui.text(r.change.name.lowercase().replaceFirstChar{it.uppercase()}+" · "+MessageTimes.display(r.at,"",java.time.ZoneId.systemDefault()).joinToString(" · "),12f,ui.green),10);ui.add(content,ui.text(r.original,15f),4);if(r.english.isNotBlank()&&r.english!=r.original)ui.add(content,ui.text(r.english,14f),4)};val scroll=ScrollView(this).apply{addView(content)};android.app.AlertDialog.Builder(this).setTitle("Observed message revisions").setView(scroll).setPositiveButton("Close",null).show()}
    private fun localModels(){
        groupShell("Offline models","LOCAL TEXT TRANSLATION · NO ACCOUNT REQUIRED");backAction={groups()};val content=list();ui.add(content,ui.action("‹ Back"){backAction?.invoke()});ui.add(content,ui.text("Spanish → English",20f,ui.white,true),8);ui.add(content,ui.text("Google ML Kit • on-device translation • approximately 30 MB per language pack",13f,ui.muted),6)
        val status=ui.text("Checking downloaded models…",14f,ui.green,true);ui.add(content,status,14);val options=com.google.mlkit.nl.translate.TranslatorOptions.Builder().setSourceLanguage(com.google.mlkit.nl.translate.TranslateLanguage.SPANISH).setTargetLanguage(com.google.mlkit.nl.translate.TranslateLanguage.ENGLISH).build();offlineTranslator?.close();val client=com.google.mlkit.nl.translate.Translation.getClient(options);offlineTranslator=client;val manager=com.google.mlkit.common.model.RemoteModelManager.getInstance();val model=com.google.mlkit.nl.translate.TranslateRemoteModel.Builder(com.google.mlkit.nl.translate.TranslateLanguage.SPANISH).build();val g=generation;var ready=false;var busy=false
        val sample=EditText(this).apply{setText("Hola, mañana abrimos a las ocho.");setTextColor(ui.white);setHintTextColor(ui.muted);setPadding(dp(12),dp(12),dp(12),dp(12));background=ui.round(ui.bubble,14);minLines=2;hint="Enter Spanish text"};val output=ui.text("Translation appears here after model download.",16f,ui.white)
        val translate=ui.action("Translate on device"){if(!ready||busy)return@action;busy=true;val source=sample.text.toString();val start=android.os.SystemClock.elapsedRealtime();status.text="Translating locally…";client.translate(source).addOnSuccessListener(this){result->if(g==generation){output.text=result;status.text="Translated locally in "+(android.os.SystemClock.elapsedRealtime()-start)+" ms";busy=false}}.addOnFailureListener(this){if(g==generation){status.text="Translation failed. Check the model download.";busy=false}}};translate.isEnabled=false;translate.alpha=.5f
        fun setReady(value:Boolean){ready=value;translate.isEnabled=value;translate.alpha=if(value)1f else .5f;status.text=if(value)"Spanish model downloaded" else "Model not downloaded"}
        manager.isModelDownloaded(model).addOnSuccessListener(this){if(g==generation)setReady(it)}.addOnFailureListener(this){if(g==generation)status.text="Unable to check model status"}
        ui.add(content,ui.action("Download translation model (Wi-Fi)"){if(busy)return@action;busy=true;status.text="Downloading model over Wi-Fi…";client.downloadModelIfNeeded(com.google.mlkit.common.model.DownloadConditions.Builder().requireWifi().build()).addOnSuccessListener(this){if(g==generation){busy=false;setReady(true)}}.addOnFailureListener(this){if(g==generation){busy=false;status.text="Download failed. Check Wi-Fi and retry."}}},10);ui.add(content,ui.action("Remove downloaded Spanish model"){if(busy)return@action;android.app.AlertDialog.Builder(this).setTitle("Remove model?").setMessage("This removes only the local translation model.").setNegativeButton("Cancel",null).setPositiveButton("Remove"){_,_->manager.deleteDownloadedModel(model).addOnSuccessListener(this){if(g==generation)setReady(false)}.addOnFailureListener(this){if(g==generation)status.text="Unable to remove model"}}.show()});ui.add(content,sample,14);ui.add(content,translate,8);ui.add(content,output,10);ui.add(content,ui.divider(),18);ui.add(content,ui.text("Speech recognition",18f,ui.white,true),12);ui.add(content,ui.text("Multilingual Whisper Base INT8 • local recognition and English translation • 161 MB model download",13f,ui.muted),6)
            ui.add(content,ui.action("Manage speech model & test audio"){speechModels()},10)
    }
    private fun speechModels(){
        groupShell("Offline speech model","ON-DEVICE · WHISPER BASE");backAction={localModels()};val content=list();val g=generation;var ready=false;var busy=false
        ui.add(content,ui.action("‹ Back"){localModels()});ui.add(content,ui.text("English and Spanish voice notes",20f,ui.white,true),10);ui.add(content,ui.text("161 MB download. Files are verified against pinned checksums. Voice recordings stay on your phone; processing starts only when requested.",13f,ui.muted),6)
        val status=ui.text("Checking model…",14f,ui.green,true);ui.add(content,status,14);val output=ui.text("Select an audio file to test the local model.",15f);ui.add(content,output,12)
        val actions=mutableListOf<View>();fun update(){for(v in actions){v.isEnabled=ready&&!busy;v.alpha=if(v.isEnabled)1f else .5f}}
        fun setReady(value:Boolean){ready=value;status.text=if(value)"Whisper model downloaded and verified" else "Speech model not downloaded";update()}
        fun test(open:()->java.io.InputStream){if(!ready||busy)return;busy=true;update();status.text="Loading model and transcribing…";lifecycleScope.launch{var temp:java.io.File?=null;try{
            val f=withContext(Dispatchers.IO){val file=java.io.File.createTempFile("local-speech-",".audio",cacheDir);temp=file;open().use{input->file.outputStream().use{out->val b=ByteArray(65536);var total=0L;while(true){val n=input.read(b);if(n<0)break;total+=n;require(total<=25L*1024*1024){"Audio exceeds 25 MB"};out.write(b,0,n)}}};file};val r=LocalSpeech.transcribe(this@MainActivity,f);if(g==generation){output.text="Original ("+r.language+"):\n"+r.original+"\n\nEnglish:\n"+r.english;status.text="Local result: "+r.totalMs+" ms · model load: "+r.modelLoadMs+" ms"}
        }catch(e:Exception){if(g==generation)status.text="Local speech test failed: "+(e.message?:e.javaClass.simpleName)}catch(e:LinkageError){if(g==generation)status.text="Native speech runtime unavailable on this device"}finally{temp?.delete();if(g==generation){busy=false;update()}}}}
        fun download(){if(busy)return;busy=true;update();status.text="Downloading speech model…";lifecycleScope.launch{try{var last=-1;LocalSpeech.download(this@MainActivity){percent->if(percent!=last){last=percent;runOnUiThread{if(g==generation)status.text="Downloading speech model: $percent%"}}};if(g==generation)setReady(true)}catch(e:Exception){if(g==generation)status.text="Download failed: "+(e.message?:e.javaClass.simpleName)}finally{if(g==generation){busy=false;update()}}}}
        ui.add(content,ui.action("Download speech model (161 MB)"){val cm=getSystemService(android.net.ConnectivityManager::class.java);if(cm?.isActiveNetworkMetered==true)android.app.AlertDialog.Builder(this).setTitle("Metered network").setMessage("Download 161 MB using this connection?").setNegativeButton("Cancel",null).setPositiveButton("Download"){_,_->download()}.show()else download()},12)
        ui.add(content,ui.action("Remove speech model"){if(!busy)android.app.AlertDialog.Builder(this).setTitle("Remove speech model?").setMessage("Only the downloaded speech-model files will be removed.").setNegativeButton("Cancel",null).setPositiveButton("Remove"){_,_->busy=true;update();lifecycleScope.launch{try{LocalSpeech.remove(this@MainActivity);if(g==generation)setReady(false)}finally{if(g==generation){busy=false;update()}}}}.show()},4)
        val choose=ui.action("Transcribe audio file"){if(!ready||busy)return@action;pickedSpeech={uri->if(g==generation)test{contentResolver.openInputStream(uri)?:error("Cannot open selected audio")}};speechPicker.launch(arrayOf("audio/*"))};actions.add(choose);ui.add(content,choose,12)
        for((id,title) in listOf("mock_es" to "Test Spanish recording","mock_en" to "Test English recording")){val res=resources.getIdentifier(id,"raw",packageName);if(res!=0){val v=ui.action(title){test{resources.openRawResource(res)}};actions.add(v);ui.add(content,v,4)}}
        update();lifecycleScope.launch{try{val available=LocalSpeech.ready(this@MainActivity);if(g==generation)setReady(available)}catch(_:Exception){if(g==generation)status.text="Model check failed"}}
    }
}
