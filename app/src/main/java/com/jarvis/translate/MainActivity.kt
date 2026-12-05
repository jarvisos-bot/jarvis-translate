package com.jarvis.translate

import android.Manifest
import android.os.Bundle
import android.os.Build
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.WindowManager
import android.view.View
import android.widget.*
import android.media.MediaPlayer
import androidx.activity.ComponentActivity
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.UUID

class MainActivity:ComponentActivity() {
    private lateinit var root:LinearLayout
    private val ui by lazy { ChatUi(this) }
    private val groupCache=mutableMapOf<String,JSONObject>()
    private val groupPhotos=mutableMapOf<String,android.graphics.Bitmap>()
    private val groupPhotoVersions=mutableMapOf<String,String>()
    private var token:String?=null
    private var localJob:kotlinx.coroutines.Job?=null
    private val fallbackPolicy=LocalFallbackPolicy()
    private val autoCandidates=mutableListOf<()->Boolean>()
    private data class LocalResult(val original:String,val english:String,val language:String,val elapsed:Long)
    private val localResults=object:LinkedHashMap<String,LocalResult>(101,.75f,true){override fun removeEldestEntry(eldest:MutableMap.MutableEntry<String,LocalResult>?)=size>100}
    private var player:MediaPlayer?=null
    private var audioFile:java.io.File?=null
    private var generation=0
    private var backAction:(()->Unit)?=null
    private var foregroundRefresh:(()->Unit)?=null
    private var pickedSpeech:((android.net.Uri)->Unit)?=null
    private val speechPicker=registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()){uri->val callback=pickedSpeech;pickedSpeech=null;if(uri!=null)callback?.invoke(uri)}
    private var offlineTranslator:com.google.mlkit.nl.translate.Translator?=null
    private var foregroundRevision:String?=null
    private val dark=Color.rgb(16,27,32); private val panel=Color.rgb(29,44,51); private val accent=Color.rgb(117,227,191)
    private val deviceKey by lazy { getPreferences(MODE_PRIVATE).let { p -> p.getString("device",null)?:UUID.randomUUID().toString().also { p.edit().putString("device",it).apply() } } }
    override fun onCreate(savedInstanceState:Bundle?) { super.onCreate(savedInstanceState); onBackPressedDispatcher.addCallback(this,object:androidx.activity.OnBackPressedCallback(true){override fun handleOnBackPressed(){val action=backAction;if(action!=null)action()else{isEnabled=false;onBackPressedDispatcher.onBackPressed();isEnabled=true}}}); window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE); if(!BuildConfig.MOCK_DEMO && getPreferences(MODE_PRIVATE).getBoolean("protect_screenshots",false)) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE); cacheDir.listFiles()?.filter{it.name.startsWith("voice-")||it.name.startsWith("local-speech-")}?.forEach{it.delete()}; token=SessionStore.get(this); startForegroundSync(); if(BuildConfig.MOCK_DEMO) demoGroups() else if(token==null) login() else groups() }
    override fun onStop(){super.onStop();localJob?.cancel();stopAudio()}
    override fun onDestroy(){offlineTranslator?.close();offlineTranslator=null;stopAudio();super.onDestroy()}
    override fun onResume(){super.onResume();if(token!=null&&!BuildConfig.MOCK_DEMO){if(BackgroundUpdates.notificationOptIn(this)&&NotificationDelivery.allowed(this))BackgroundUpdates.enable(this)else BackgroundUpdates.cancelSchedule(this)}}
    override fun onRequestPermissionsResult(requestCode:Int,permissions:Array<String>,grantResults:IntArray){super.onRequestPermissionsResult(requestCode,permissions,grantResults);if(requestCode==10&&token!=null){if(NotificationDelivery.allowed(this)){BackgroundUpdates.enable(this);BackgroundUpdates.syncNow(this)}else BackgroundUpdates.cancelSchedule(this)}}
    private fun startForegroundSync(){
        if(BuildConfig.MOCK_DEMO||!PrivateApi.configured())return
        lifecycleScope.launch{repeatOnLifecycle(Lifecycle.State.RESUMED){
            var unchanged=0;var failures=0;BackgroundUpdates.foregroundPolling=true
            try{while(true){
                val t=token
                if(t==null){delay(3000);continue}
                delay(PowerPolicy.pollDelayMs(DevicePower.state(this@MainActivity),unchanged,failures))
                if(token!=t)continue
                val power=DevicePower.state(this@MainActivity)
                if(!power.connected||!power.interactive)continue
                try{
                    val update=withContext(Dispatchers.IO){PrivateApi.get("/v1/updates",t).also{BackgroundUpdates.observe(this@MainActivity,it,t)}}
                    if(token!=t)continue;failures=0;val revision=update.getString("revision");val previous=foregroundRevision
                    if(ForegroundRefreshPolicy.shouldRefresh(previous,revision,foregroundRefresh!=null,player!=null,localJob?.isActive==true)){unchanged=0;foregroundRevision=revision;foregroundRefresh?.invoke()}
                    else if(previous==revision){unchanged=(unchanged+1).coerceAtMost(20);if(player==null&&localJob?.isActive!=true&&getPreferences(MODE_PRIVATE).getBoolean("automatic_local_backup",true)&&PowerPolicy.allowInference(power)){if(autoCandidates.firstOrNull{it()}!=null)unchanged=0}}
                }catch(_:PrivateApi.Denied){if(token==t)signOut()}
                catch(e:kotlinx.coroutines.CancellationException){throw e}
                catch(_:Exception){failures=(failures+1).coerceAtMost(8)}
            }}finally{BackgroundUpdates.foregroundPolling=false}
        }}
    }
    private fun dp(n:Int)=(n*resources.displayMetrics.density).toInt()
    private fun box()=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(14),dp(10),dp(14),dp(10))}
    private fun label(s:String,size:Float=16f,color:Int=Color.WHITE,heavy:Boolean=false)=TextView(this).apply{text=s;textSize=size;setTextColor(color);if(heavy)setTypeface(null,Typeface.BOLD);setPadding(0,dp(4),0,dp(4));setTextIsSelectable(true)}
    private fun button(s:String,action:()->Unit)=Button(this).apply{text=s;isAllCaps=false;setOnClickListener{action()}}
    private fun screen(title:String,subtitle:String){stopAudio();root=box().apply{setBackgroundColor(dark);fitsSystemWindows=true};setContentView(root);root.addView(label(title,25f,Color.WHITE,true));root.addView(label(subtitle,13f,accent))}
    private fun login(note:String="Use Google sign-in or an administrator-issued scoped API key."){
        foregroundRefresh=null;foregroundRevision=null;backAction=null;generation++;token=null
        groupShell(if(BuildConfig.ACCEPTANCE_TEST)"Jarvis Translate QA" else "Jarvis Translate",if(BuildConfig.ACCEPTANCE_TEST)"ISOLATED QA · ${BuildConfig.VERSION_NAME} · NOT CONNECTED" else "NOT CONNECTED")
        val content=list();val availability=ServerSignInOptions(PrivateApi.configured(),PrivateApi.googleConfigured())
        ui.add(content,ui.text("Connect to your groups",23f,ui.white,true),12)
        ui.add(content,ui.text(if(availability.apiKey)note else "The private group gateway is not configured in this build. No live conversations are available.",14f,ui.muted),8)
        val google=ui.action("Sign in with Google","Use the authorised account chooser"){signIn()};google.isEnabled=availability.google;google.alpha=if(google.isEnabled)1f else .45f;ui.add(content,google,8)
        if(!availability.google&&availability.apiKey)ui.add(content,ui.text("Google sign-in is not configured. Use an existing administrator-issued API key.",12f,ui.muted),6)
        val key=EditText(this).apply{hint="Enter scoped API key";setHintTextColor(ui.muted);setTextColor(ui.white);setSingleLine(true);inputType=android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD;importantForAutofill=android.view.View.IMPORTANT_FOR_AUTOFILL_NO;isSaveEnabled=false;setPadding(dp(14),dp(14),dp(14),dp(14));background=ui.round(ui.bubble,14);isEnabled=availability.apiKey};ui.add(content,key,16)
        val connect=ui.action("Connect", "Verify scoped API key"){val value=key.text.toString().trim();key.text.clear();if(value.isNotEmpty())verifyKey(value)};connect.isEnabled=availability.apiKey;connect.alpha=if(connect.isEnabled)1f else .45f;ui.add(content,connect,8)
        ui.add(content,ui.text("Access requires server approval. This app cannot send WhatsApp messages.",12f,ui.muted),6);ui.add(content,ui.divider(),16);ui.add(content,ui.action("Offline models & local translation"){localModels()},12)
    }
    private fun beginSignIn(message:String):Int {
        foregroundRefresh=null;groupShell("Jarvis Translate","CONNECTING")
        val content=list();ui.add(content,ui.text(message,18f,ui.white,true),16)
        backAction={login("Connection cancelled. No session was accepted.")}
        ui.add(content,ui.action("Cancel"){backAction?.invoke()},12)
        return generation
    }
    private suspend fun acceptScopedSession(candidate:String,g:Int){
        val initial=withContext(Dispatchers.IO){ScopedSignIn.verify(candidate,
            validateGroups={PrivateApi.get("/v1/groups",candidate).getJSONArray("groups");Unit},
            validateUpdates={PrivateApi.get("/v1/updates",candidate).also{require(it.getString("revision").isNotBlank())}})}
        if(g!=generation)return
        try {
            SessionStore.save(this,candidate);token=candidate;foregroundRevision=initial.getString("revision")
            BackgroundUpdates.observe(this,initial,candidate,true);BackgroundUpdates.enable(this);groups()
        }catch(e:Exception){token=null;SessionStore.clear(this);BackgroundUpdates.disable(this);throw e}
    }
    private fun connectionError(e:Exception):String=when(e){
        is PrivateApi.Denied->"Access denied. Ask your authorised administrator to check the app and group permissions."
        is java.net.UnknownHostException->"Cannot find the private gateway. Check your connection."
        is java.net.SocketTimeoutException->"Connection timed out. No session was accepted."
        is javax.net.ssl.SSLException->"Secure gateway connection failed. No session was accepted."
        is androidx.credentials.exceptions.GetCredentialCancellationException->"Google sign-in cancelled."
        else->"Sign-in could not be completed. Verify the gateway and account approval."
    }
    private fun verifyKey(candidate:String){
        if(!PrivateApi.configured()||BuildConfig.MOCK_DEMO)return
        val g=beginSignIn("Verifying approved group access…")
        lifecycleScope.launch{try{acceptScopedSession(candidate,g)}catch(e:kotlinx.coroutines.CancellationException){throw e}catch(e:Exception){if(g==generation)login(connectionError(e))}}
    }
    private fun localModels(){
        foregroundRefresh=null;groupShell("Offline models","LOCAL TEXT TRANSLATION · NO ACCOUNT REQUIRED");backAction={if(BuildConfig.MOCK_DEMO)demoGroups()else if(token!=null)groups()else login()};val content=list();ui.add(content,ui.action("‹ Back"){backAction?.invoke()});ui.add(content,ui.text("Spanish → English",20f,ui.white,true),8);ui.add(content,ui.text("Google ML Kit • on-device translation • approximately 30 MB per language pack",13f,ui.muted),6)
        val status=ui.text("Checking downloaded models…",14f,ui.green,true);ui.add(content,status,14);val options=com.google.mlkit.nl.translate.TranslatorOptions.Builder().setSourceLanguage(com.google.mlkit.nl.translate.TranslateLanguage.SPANISH).setTargetLanguage(com.google.mlkit.nl.translate.TranslateLanguage.ENGLISH).build();offlineTranslator?.close();val client=com.google.mlkit.nl.translate.Translation.getClient(options);offlineTranslator=client;val manager=com.google.mlkit.common.model.RemoteModelManager.getInstance();val model=com.google.mlkit.nl.translate.TranslateRemoteModel.Builder(com.google.mlkit.nl.translate.TranslateLanguage.SPANISH).build();val g=generation;var ready=false;var busy=false
        val sample=EditText(this).apply{setText("Hola, mañana abrimos a las ocho.");setTextColor(ui.white);setHintTextColor(ui.muted);setPadding(dp(12),dp(12),dp(12),dp(12));background=ui.round(ui.bubble,14);minLines=2;hint="Enter Spanish text"};val output=ui.text("Translation appears here after model download.",16f,ui.white)
        val translate=ui.action("Translate on device"){if(!ready||busy)return@action;busy=true;val source=sample.text.toString();val start=android.os.SystemClock.elapsedRealtime();status.text="Translating locally…";client.translate(source).addOnSuccessListener(this){result->if(g==generation){output.text=result;status.text="Translated locally in "+(android.os.SystemClock.elapsedRealtime()-start)+" ms";busy=false}}.addOnFailureListener(this){if(g==generation){status.text="Translation failed. Check the model download.";busy=false}}};translate.isEnabled=false;translate.alpha=.5f
        fun setReady(value:Boolean){ready=value;translate.isEnabled=value;translate.alpha=if(value)1f else .5f;status.text=if(value)"Spanish model downloaded" else "Model not downloaded"}
        manager.isModelDownloaded(model).addOnSuccessListener(this){if(g==generation)setReady(it)}.addOnFailureListener(this){if(g==generation)status.text="Unable to check model status"}
        ui.add(content,ui.action("Download translation model (Wi-Fi)"){if(busy)return@action;busy=true;status.text="Downloading model over Wi-Fi…";client.downloadModelIfNeeded(com.google.mlkit.common.model.DownloadConditions.Builder().requireWifi().build()).addOnSuccessListener(this){if(g==generation){busy=false;setReady(true)}}.addOnFailureListener(this){if(g==generation){busy=false;status.text="Download failed. Check Wi-Fi and retry."}}},10);ui.add(content,ui.action("Remove downloaded Spanish model"){if(busy)return@action;android.app.AlertDialog.Builder(this).setTitle("Remove model?").setMessage("This removes only the local translation model.").setNegativeButton("Cancel",null).setPositiveButton("Remove"){_,_->manager.deleteDownloadedModel(model).addOnSuccessListener(this){if(g==generation)setReady(false)}.addOnFailureListener(this){if(g==generation)status.text="Unable to remove model"}}.show()});ui.add(content,sample,14);ui.add(content,translate,8);ui.add(content,output,10);ui.add(content,ui.divider(),18);ui.add(content,ui.text("Speech recognition",18f,ui.white,true),12);ui.add(content,ui.text("Multilingual Whisper Base INT8 • local recognition and English translation • 161 MB model download",13f,ui.muted),6)
            ui.add(content,ui.action("Manage speech model & test audio"){speechModels()},10)
    }
    private fun speechModels(){
        foregroundRefresh=null;groupShell("Offline speech model","ON-DEVICE · WHISPER BASE");backAction={localModels()};val content=list();val g=generation;var ready=false;var busy=false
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
    private fun signIn(){
        if(!PrivateApi.googleConfigured()||BuildConfig.MOCK_DEMO){login("Google sign-in is not configured.");return}
        val g=beginSignIn("Waiting for Google account approval…")
        lifecycleScope.launch{try{
            val c=withContext(Dispatchers.IO){PrivateApi.auth("/api/native/google/challenge",JSONObject().put("app","jarvis-translate").put("device_key",deviceKey))}
            if(g!=generation)return@launch
            val nonce=c.getString("nonce");require(nonce.isNotBlank())
            val opt=GetGoogleIdOption.Builder().setFilterByAuthorizedAccounts(false).setServerClientId(c.getString("server_client_id")).setNonce(nonce).setAutoSelectEnabled(false).build()
            val credential=CredentialManager.create(this@MainActivity).getCredential(this@MainActivity,GetCredentialRequest.Builder().addCredentialOption(opt).build()).credential
            if(g!=generation)return@launch
            require(credential is CustomCredential && credential.type==GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL)
            val id=GoogleIdTokenCredential.createFrom(credential.data).idToken
            val grant=withContext(Dispatchers.IO){PrivateApi.auth("/api/native/google/exchange",JSONObject().put("app","jarvis-translate").put("device_key",deviceKey).put("nonce",nonce).put("id_token",id))}
            if(g!=generation)return@launch
            acceptScopedSession(grant.getString("session_token"),g)
        }catch(e:kotlinx.coroutines.CancellationException){throw e}catch(e:Exception){if(g==generation)login(connectionError(e))}}
    }
    private fun groupShell(title:String,subtitle:String){
        backAction=null;pickedSpeech=null;autoCandidates.clear();localJob?.cancel();offlineTranslator?.close();offlineTranslator=null;stopAudio();generation++;root=ui.col();root.setBackgroundColor(ui.bg);root.fitsSystemWindows=true;setContentView(root)
        val header=ui.col(16);header.setBackgroundColor(ui.toolbar);header.addView(ui.text(title,26f,ui.white,true));ui.add(header,ui.text(subtitle,12f,ui.green),6);root.addView(header);root.addView(ui.divider())
    }
    private fun previewGroups():List<JSONObject>{
        val a=mutableListOf<JSONObject>()
        if(!mockHidden())a.add(JSONObject().put("id","mock").put("name","Test group · Barber shop").put("category","barber").put("context","Fictional staff conversation • Spanish + English").put("preview","Voice notes and bilingual messages").put("badge","DEMO").put("is_mock",true).put("briefing",JSONObject().put("title","Owner briefing · fictional example").put("window","Demo").put("summary","Opening time and staff availability are being discussed in this fictional conversation.").put("caveat","Synthetic preview only. Not live group activity.")));return a
    }
    private fun mockHidden()=getSharedPreferences("preview_settings",MODE_PRIVATE).getBoolean("mock_hidden",false)
    private fun groupItem(g:JSONObject,bm:android.graphics.Bitmap?,reload:()->Unit,open:()->Unit):View {
        val item=ui.col();item.addView(ui.groupRow(g,bm,open));item.addView(ui.groupBriefing(g,open));if(g.optBoolean("is_mock")){item.addView(ui.action("Remove test group","Permanently hide the test group on this device"){android.app.AlertDialog.Builder(this).setTitle("Remove test group?").setMessage("This only hides the synthetic test group in this app. It cannot modify WhatsApp.").setNegativeButton("Cancel",null).setPositiveButton("Remove"){_,_->getSharedPreferences("preview_settings",MODE_PRIVATE).edit().putBoolean("mock_hidden",true).commit();reload()}.show()})};return item
    }
    private fun photo(g:JSONObject):android.graphics.Bitmap?=groupPhotos[g.optString("id")]?.takeIf{g.optBoolean("avatar_available")&&groupPhotoVersions[g.optString("id")]==g.optString("avatar_version")}
    private fun fetchPhoto(group:JSONObject,onReady:(android.graphics.Bitmap)->Unit){
        if(BuildConfig.MOCK_DEMO||!group.optBoolean("avatar_available"))return;val id=group.optString("id");if(!id.matches(Regex("[A-Za-z0-9_-]{1,128}")))return;val t=token?:return;val g=generation;photo(group)?.let{onReady(it);return};lifecycleScope.launch{try{val bitmap=withContext(Dispatchers.IO){PrivateApi.groupAvatar(id,t)};if(g==generation&&token==t&&bitmap!=null){groupPhotos[id]=bitmap;groupPhotoVersions[id]=group.optString("avatar_version");onReady(bitmap)}}catch(_:Exception){}}
    }
    private fun demoGroups(){
        if(!BuildConfig.MOCK_DEMO)return;groupShell("Jarvis Translate Demo","OFFLINE PREVIEW · NOT AUTHENTICATED")
        val search=EditText(this).apply{hint="Search groups";setSingleLine(true);textSize=15f;setTextColor(ui.white);setHintTextColor(ui.muted);background=ui.round(ui.bubble,24);setPadding(dp(16),dp(12),dp(16),dp(12))};root.addView(search,LinearLayout.LayoutParams(-1,-2).apply{setMargins(dp(14),dp(12),dp(14),dp(8))});val content=list();val groups=previewGroups()
        fun draw(query:String){content.removeAllViews();groups.filter{it.optString("name").contains(query,true)||it.optString("context").contains(query,true)}.forEach{g->groupCache[g.getString("id")]=g;content.addView(groupItem(g,photo(g),{demoGroups()}){demoConversation(g)});content.addView(ui.divider())};ui.add(content,ui.text("Preview only • One fictional test conversation. Real groups require a valid API key.",12f,ui.muted),16)}
        draw("");search.addTextChangedListener(object:android.text.TextWatcher{override fun beforeTextChanged(s:CharSequence?,start:Int,count:Int,after:Int){};override fun onTextChanged(s:CharSequence?,start:Int,before:Int,count:Int){draw(s.toString())};override fun afterTextChanged(e:android.text.Editable?){}})
    }
    private fun chatShell(g:JSONObject,onBack:()->Unit,onRefresh:()->Unit){
        backAction=onBack;autoCandidates.clear();localJob?.cancel();stopAudio();generation++;root=ui.col();root.setBackgroundColor(ui.bg);root.fitsSystemWindows=true;setContentView(root)
        val header=ui.row();header.tag="chat_header";header.setBackgroundColor(ui.toolbar);header.setPadding(dp(3),dp(8),dp(4),dp(8));header.addView(ui.action("‹","Back to groups",onBack));header.addView(ui.avatar(g.optString("name"),g.optString("category"),42,photo(g)));if(!BuildConfig.MOCK_DEMO&&photo(g)==null)fetchPhoto(g){bm->header.removeViewAt(1);header.addView(ui.avatar(g.optString("name"),g.optString("category"),42,bm),1)};val info=ui.col();info.addView(ui.text(g.optString("name"),16f,ui.white,true).apply{maxLines=2});ui.add(info,ui.text(g.optString("description").ifBlank{g.optString("context","No group description")},12f,ui.muted).apply{maxLines=2;ellipsize=android.text.TextUtils.TruncateAt.END},4);header.addView(info,LinearLayout.LayoutParams(0,-2,1f).apply{marginStart=dp(10)});header.addView(ui.action("↻","Refresh conversation",onRefresh));root.addView(header);root.addView(ui.divider())
        info.setOnClickListener{android.app.AlertDialog.Builder(this).setTitle(g.optString("name")).setMessage("WhatsApp description: "+g.optString("description").ifBlank{"Not provided"}+"\n\nBusiness context: "+g.optString("context","Not specified")).setPositiveButton("Close",null).show()}
    }
    private fun footer(){val t=ui.text("🔒   Read-only conversation",12f,ui.muted).apply{gravity=android.view.Gravity.CENTER;setPadding(dp(10),dp(12),dp(10),dp(12));setBackgroundColor(ui.toolbar)};root.addView(t)}
    private fun demoConversation(g:JSONObject){
        if(!BuildConfig.MOCK_DEMO)return;chatShell(g,{demoGroups()},{demoConversation(g)});val mock=g.optString("id")=="mock";val brief=if(mock)JSONObject().put("window","Demo · Today").put("summary","Staff are confirming tomorrow’s opening time and availability. Daniel and Alex intend to be there in the morning.").put("topics","Opening hours · Staff coverage").put("timeline","Tomorrow 08:00 — planned opening; remaining shift coverage not confirmed.").put("caveat","Fictional example. Not generated from real WhatsApp messages.") else JSONObject().put("window","No activity").put("summary","No staff messages or voice notes in this preview.").put("caveat","Live gateway not connected. No conclusions can be drawn about staff activity.");ui.briefing(root,brief);val content=list();if(!mock){ui.add(content,ui.text("No messages yet",16f,ui.muted).apply{gravity=android.view.Gravity.CENTER},28);footer();return}
        fun item(sender:String,time:String,kind:String,lang:String,original:String,english:String,audio:String="")=JSONObject().put("sender",sender).put("timestamp",time).put("timestamp_ms",java.time.LocalDateTime.of(java.time.LocalDate.of(2026,12,5),java.time.LocalTime.parse(time)).atZone(MessageTimes.ECUADOR).toInstant().toEpochMilli()).put("kind",kind).put("language",lang).put("original",original).put("english",english).put("status","ready").put("audio_id",audio)
        ui.add(content,ui.text("TODAY · SYNTHETIC EXAMPLE",11f,ui.muted,true).apply{gravity=android.view.Gravity.CENTER},3,12)
        message(content,item("Lucía (mock)","09:40","text","es","Buenos días, ¿quién trabaja mañana?","Good morning, who is working tomorrow?"));message(content,item("Daniel (mock)","09:41","text","en","I will be there in the morning.","I will be there in the morning."));message(content,item("María (mock)","09:43","audio","es","Hola, buenos días. Mañana abrimos a las ocho.","Hello, good morning. Tomorrow we open at eight.","mock_es"));message(content,item("Lucía (mock)","09:45","text","es","¡Qué puntual eres! 😂","You’re very punctual! 😂").put("context_notes",org.json.JSONArray().put(JSONObject().put("kind","inferred_tone").put("label","Possibly teasing or sarcastic").put("explanation","The exclamation and laughing emoji could signal playful criticism; the preceding context is insufficient to be sure."))));message(content,item("Alex (mock)","09:46","audio","en","Thank you. I will see everyone tomorrow morning.","Thank you. I will see everyone tomorrow morning.","mock_en"));ui.add(content,ui.text("Reference transcripts, not live model output.",11f,ui.muted),4);footer()
    }
    private fun list():LinearLayout{val s=ScrollView(this);val c=ui.col(12);s.addView(c);root.addView(s,LinearLayout.LayoutParams(-1,0,1f));return c}
    private fun load(path:String,done:(JSONObject)->Unit){val t=token?:return login();val g=++generation;lifecycleScope.launch{try{val j=withContext(Dispatchers.IO){PrivateApi.get(path,t)};if(g==generation&&token==t)done(j)}catch(_:PrivateApi.Denied){if(g==generation){signOut();login("Access expired or denied.")}}catch(_:Exception){if(g==generation)root.addView(label("Connection unavailable. Tap Refresh to retry.",13f))}}}
    private fun signOut(){generation++;token=null;localJob?.cancel();autoCandidates.clear();fallbackPolicy.clear();localResults.clear();groupCache.clear();groupPhotos.clear();groupPhotoVersions.clear();SessionStore.clear(this);BackgroundUpdates.disable(this);getSharedPreferences("updates",MODE_PRIVATE).edit().clear().apply();login()}
    private fun groups(){
        groupShell("Jarvis Translate","READ-ONLY · ORIGINAL + ENGLISH");foregroundRefresh={groups()};val controls=ui.row();controls.addView(ui.action("Refresh"){groups()});controls.addView(ui.action("Settings"){settingsDialog()});controls.addView(ui.action("Models"){localModels()});controls.addView(ui.action("Sign out"){signOut()});root.addView(controls);val content=list();content.addView(ui.text("Validating scoped access…"));load("/v1/groups"){j->content.removeAllViews();val a=j.getJSONArray("groups");groupCache.clear();val currentIds=(0 until a.length()).map{a.getJSONObject(it).getString("id")}.toSet();groupPhotos.keys.retainAll(currentIds);groupPhotoVersions.keys.retainAll(currentIds);if(a.length()==0)content.addView(ui.text("No authorised groups."));for(o in GroupSelector.ordered(a)){val id=o.getString("id");if(o.optBoolean("is_mock")&&mockHidden())continue;groupCache[id]=o;val slot=ui.col();slot.addView(groupItem(o,photo(o),{groups()}){conversation(id,o.getString("name"))});content.addView(slot);if(photo(o)==null)fetchPhoto(o){bm->slot.removeAllViews();slot.addView(groupItem(o,bm,{groups()}){conversation(id,o.getString("name"))})};content.addView(ui.divider())}}
    }
    private fun settingsDialog(){val prefs=getPreferences(MODE_PRIVATE);val choices=arrayOf("Background notifications","Block screenshots","Automatic local backup");val selected=booleanArrayOf(prefs.getBoolean("notifications",false),prefs.getBoolean("protect_screenshots",false),prefs.getBoolean("automatic_local_backup",true));android.app.AlertDialog.Builder(this).setTitle("Settings").setMultiChoiceItems(choices,selected){_,i,on->selected[i]=on}.setPositiveButton("Save"){_,_->prefs.edit().putBoolean("notifications",selected[0]).putBoolean("protect_screenshots",selected[1]).putBoolean("automatic_local_backup",selected[2]).apply();if(selected[1])window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE);if(selected[0]){if(Build.VERSION.SDK_INT>=33)requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS),10);BackgroundUpdates.enable(this);BackgroundUpdates.syncNow(this)}else BackgroundUpdates.disable(this)}.setNegativeButton("Cancel",null).show()}
    private fun conversation(id:String,name:String,before:String?=null){if(!id.matches(Regex("[A-Za-z0-9_-]{1,128}")))return;val group=groupCache[id]?:JSONObject().put("id",id).put("name",name);chatShell(group,{groups()},{conversation(id,name)});foregroundRefresh=if(before==null){{conversation(id,name)}}else null;val content=list();content.addView(ui.text("Loading messages…"));val q=if(before==null)"" else "?before="+java.net.URLEncoder.encode(before,"UTF-8");load("/v1/groups/$id/messages$q"){j->if(photo(group)==null)fetchPhoto(group){bm->val h=root.findViewWithTag<LinearLayout>("chat_header");if(h!=null){h.removeViewAt(1);h.addView(ui.avatar(name,group.optString("category"),42,bm),1)}};content.removeAllViews();val b=ui.briefing(root,j.optJSONObject("briefing"));root.removeView(b);root.addView(b,2);val a=j.getJSONArray("messages");if(a.length()==0)content.addView(ui.text("No messages received yet."));for(i in 0 until a.length())message(content,a.getJSONObject(i),before==null);val next=j.optString("next_before","");if(next.isNotBlank()&&next!="null")content.addView(ui.action("Older messages"){conversation(id,name,next)})};footer()}
    private fun message(parent:LinearLayout,o:JSONObject,allowAuto:Boolean=false){
        val slot=ui.col();parent.addView(slot);val version=o.optString("content_version");val id=o.optString("id");val cacheKey=if(id.isNotBlank()&&version.isNotBlank())"$id:$version" else null
        if(allowAuto&&cacheKey!=null)fallbackPolicy.observe(cacheKey,o.optString("status"),android.os.SystemClock.elapsedRealtime())
        fun render(){
            slot.removeAllViews();val pending=o.optString("status") in listOf("translation_pending","transcription_pending","processing_failed");val cached=if(pending&&cacheKey!=null)localResults[cacheKey]else null
            if(!pending&&cacheKey!=null)localResults.remove(cacheKey)
            val shown=if(cached!=null)JSONObject(o.toString()).put("original",cached.original).put("english",cached.english).put("language",cached.language).put("status",if(cached.english.isBlank())"local_transcript_only" else "ready").put("context_notes",org.json.JSONArray())else o
            ui.message(slot,shown){play(it)}
            if(cached!=null){ui.add(slot,ui.text("On-device result · "+cached.elapsed+" ms · not uploaded",11f,ui.green),0,8);return}
            if(!BuildConfig.MOCK_DEMO&&pending&&cacheKey!=null&&token!=null&&(o.optString("kind")=="text"||o.optString("audio_id").isNotBlank())){
                val detail=ui.text("",12f,ui.muted)
                fun startLocal(automatic:Boolean):Boolean{
                    val t=token?:return false;val g=generation;if(localJob?.isActive==true||!lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)){return false}
                    if(SessionStore.get(this@MainActivity)!=t)return false
                    if(!PowerPolicy.allowInference(DevicePower.state(this@MainActivity))){detail.text="Local processing paused to protect battery or temperature";return false}
                    if(automatic)fallbackPolicy.attempted(cacheKey)
                    detail.text=if(automatic)"Automatic on-device backup…" else "Processing on device…";localJob=lifecycleScope.launch{var file:java.io.File?=null;val started=android.os.SystemClock.elapsedRealtime();try{
                        val result=if(o.optString("kind")=="audio"){
                            check(LocalSpeech.ready(this@MainActivity)){"Download the speech model in Models first"}
                            val f=withContext(Dispatchers.IO){PrivateApi.audio(this@MainActivity,o.getString("audio_id"),t).also{file=it}};val r=LocalSpeech.transcribe(this@MainActivity,f,o.optString("language").takeIf{it in listOf("en","es")}.orEmpty());LocalResult(r.original,r.english,r.language,android.os.SystemClock.elapsedRealtime()-started)
                        }else{val original=o.optString("original");val r=withContext(Dispatchers.IO){LocalText.translate(original,o.optString("language"))};LocalResult(original,r.english,r.language,android.os.SystemClock.elapsedRealtime()-started)}
                        if(g==generation&&token==t&&SessionStore.get(this@MainActivity)==t&&lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)){localResults[cacheKey]=result;render()}
                    }catch(_:PrivateApi.Denied){if(token==t)signOut()}catch(e:kotlinx.coroutines.CancellationException){if(g==generation)detail.text="Local processing cancelled";throw e}catch(e:Exception){if(g==generation)detail.text=e.message?.take(160)?:"Local processing unavailable"}catch(_:LinkageError){if(g==generation)detail.text="Native speech runtime unavailable"}finally{file?.delete()}}
                    return true
                }
                val b=ui.action(if(o.optString("kind")=="audio")"Transcribe on this phone" else "Translate on this phone"){startLocal(false)};ui.add(slot,b);ui.add(slot,detail,0,10)
                if(allowAuto)autoCandidates.add{fallbackPolicy.eligible(cacheKey,o.optString("status"),o.optString("kind"),android.os.SystemClock.elapsedRealtime())&&startLocal(true)}
            }
        };render()
    }
    private fun stopAudio(){player?.release();player=null;audioFile?.delete();audioFile=null}
    private fun play(id:String){if(BuildConfig.MOCK_DEMO){if(id !in listOf("mock_es","mock_en"))return;stopAudio();val res=resources.getIdentifier(id,"raw",packageName);if(res==0){Toast.makeText(this,"Fixture audio unavailable",Toast.LENGTH_SHORT).show();return};player=MediaPlayer.create(this,res)?.apply{setOnCompletionListener{stopAudio()};start()};return};val t=token?:return;val g=generation;stopAudio();lifecycleScope.launch{try{val f=withContext(Dispatchers.IO){PrivateApi.audio(this@MainActivity,id,t)};if(g!=generation||token!=t||!lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)){f.delete();return@launch};stopAudio();audioFile=f;player=MediaPlayer().apply{setDataSource(f.absolutePath);setOnPreparedListener{it.start()};setOnCompletionListener{stopAudio()};setOnErrorListener{_,_,_->stopAudio();true};prepareAsync()}}catch(_:Exception){Toast.makeText(this@MainActivity,"Audio unavailable",Toast.LENGTH_SHORT).show()}}}
}
