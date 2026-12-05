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
    private var token:String?=null
    private var player:MediaPlayer?=null
    private var audioFile:java.io.File?=null
    private var generation=0
    private var backAction:(()->Unit)?=null
    private var foregroundRefresh:(()->Unit)?=null
    private var foregroundRevision:String?=null
    private val dark=Color.rgb(16,27,32); private val panel=Color.rgb(29,44,51); private val accent=Color.rgb(117,227,191)
    private val deviceKey by lazy { getPreferences(MODE_PRIVATE).let { p -> p.getString("device",null)?:UUID.randomUUID().toString().also { p.edit().putString("device",it).apply() } } }
    override fun onCreate(savedInstanceState:Bundle?) { super.onCreate(savedInstanceState); onBackPressedDispatcher.addCallback(this,object:androidx.activity.OnBackPressedCallback(true){override fun handleOnBackPressed(){val action=backAction;if(action!=null)action()else{isEnabled=false;onBackPressedDispatcher.onBackPressed();isEnabled=true}}}); window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE); if(!BuildConfig.MOCK_DEMO && getPreferences(MODE_PRIVATE).getBoolean("protect_screenshots",false)) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE); cacheDir.listFiles()?.filter{it.name.startsWith("voice-")}?.forEach{it.delete()}; token=SessionStore.get(this); startForegroundSync(); if(BuildConfig.MOCK_DEMO) demoGroups() else if(token==null) login() else groups() }
    override fun onStop(){super.onStop();stopAudio()}
    override fun onDestroy(){stopAudio();super.onDestroy()}
    private fun startForegroundSync(){
        if(BuildConfig.MOCK_DEMO)return
        lifecycleScope.launch{repeatOnLifecycle(Lifecycle.State.RESUMED){
            while(true){delay(3000);val t=token?:continue;val callback=foregroundRefresh?:continue
                try{val update=withContext(Dispatchers.IO){PrivateApi.get("/v1/updates",t)};if(token!=t)continue;val revision=update.getString("revision");val previous=foregroundRevision
                    if(previous!=null&&previous!=revision&&player==null){foregroundRevision=revision;foregroundRefresh?.invoke()}else if(previous==null)foregroundRevision=revision
                }catch(_:PrivateApi.Denied){if(token==t)signOut()}catch(_:Exception){delay(12000)}
            }
        }}
    }
    private fun dp(n:Int)=(n*resources.displayMetrics.density).toInt()
    private fun box()=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(14),dp(10),dp(14),dp(10))}
    private fun label(s:String,size:Float=16f,color:Int=Color.WHITE,heavy:Boolean=false)=TextView(this).apply{text=s;textSize=size;setTextColor(color);if(heavy)setTypeface(null,Typeface.BOLD);setPadding(0,dp(4),0,dp(4));setTextIsSelectable(true)}
    private fun button(s:String,action:()->Unit)=Button(this).apply{text=s;isAllCaps=false;setOnClickListener{action()}}
    private fun screen(title:String,subtitle:String){stopAudio();root=box().apply{setBackgroundColor(dark);fitsSystemWindows=true};setContentView(root);root.addView(label(title,25f,Color.WHITE,true));root.addView(label(subtitle,13f,accent))}
    private fun login(note:String="Choose an authorised Google account on this phone."){foregroundRefresh=null;foregroundRevision=null;backAction=null;generation++;token=null;screen("Jarvis Translate","PRIVATE / READ-ONLY");root.addView(label("Conversations, in both languages.",22f));root.addView(label(note));if(!BuildConfig.MOCK_DEMO)root.addView(button("Sign in with Google"){signIn()});root.addView(button(if(BuildConfig.MOCK_DEMO)"Open test group" else "Use API key"){if(BuildConfig.MOCK_DEMO)demoGroups() else apiKeyLogin()})}
    private fun signIn(){if(!PrivateApi.googleConfigured()){login("This preview has no private gateway configuration. No conversations are accessible.");return};val g=++generation;screen("Jarvis Translate","Google sign-in");root.addView(label("Verifying account…"));lifecycleScope.launch{try{
        val c=withContext(Dispatchers.IO){PrivateApi.auth("/api/native/google/challenge",JSONObject().put("app","jarvis-translate").put("device_key",deviceKey))};val nonce=c.getString("nonce")
        val opt=GetGoogleIdOption.Builder().setFilterByAuthorizedAccounts(false).setServerClientId(c.getString("server_client_id")).setNonce(nonce).setAutoSelectEnabled(false).build()
        val credential=CredentialManager.create(this@MainActivity).getCredential(this@MainActivity,GetCredentialRequest.Builder().addCredentialOption(opt).build()).credential
        require(credential is CustomCredential && credential.type==GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL)
        val id=GoogleIdTokenCredential.createFrom(credential.data).idToken
        val grant=withContext(Dispatchers.IO){PrivateApi.auth("/api/native/google/exchange",JSONObject().put("app","jarvis-translate").put("device_key",deviceKey).put("nonce",nonce).put("id_token",id))}
        if(g!=generation)return@launch;token=grant.getString("session_token");SessionStore.save(this@MainActivity,token!!);groups()
    }catch(_:Exception){if(g==generation)login("Sign-in unavailable or account not authorised. Try again.")}}}
    private fun apiKeyLogin(){
        if(!PrivateApi.configured()){login("Private API is not configured. No conversations are accessible.");return}
        val input=EditText(this).apply{hint="Paste scoped app API key";inputType=android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD;importantForAutofill=android.view.View.IMPORTANT_FOR_AUTOFILL_NO}
        android.app.AlertDialog.Builder(this).setTitle("API key sign-in").setView(input).setNegativeButton("Cancel",null).setPositiveButton("Verify"){_,_->val candidate=input.text.toString().trim();input.text.clear();if(candidate.isEmpty())return@setPositiveButton;val g=++generation;lifecycleScope.launch{try{withContext(Dispatchers.IO){PrivateApi.get("/v1/groups",candidate)};if(g!=generation)return@launch;SessionStore.save(this@MainActivity,candidate);token=candidate;groups()}catch(_:Exception){if(g==generation)login("API key was rejected or the gateway is unavailable.")}}}.show()
    }
    private fun groupShell(title:String,subtitle:String){
        backAction=null;stopAudio();generation++;root=ui.col();root.setBackgroundColor(ui.bg);root.fitsSystemWindows=true;setContentView(root)
        val header=ui.col(16);header.setBackgroundColor(ui.toolbar);header.addView(ui.text(title,26f,ui.white,true));ui.add(header,ui.text(subtitle,12f,ui.green),6);root.addView(header);root.addView(ui.divider())
    }
    private fun previewGroups():List<JSONObject>{
        val a=mutableListOf<JSONObject>()
        if(!mockHidden())a.add(JSONObject().put("id","mock").put("name","Test group · Barber shop").put("category","barber").put("context","Fictional staff conversation • Spanish + English").put("preview","Voice notes and bilingual messages").put("badge","DEMO").put("is_mock",true));return a
    }
    private fun mockHidden()=getSharedPreferences("preview_settings",MODE_PRIVATE).getBoolean("mock_hidden",false)
    private fun groupItem(g:JSONObject,bm:android.graphics.Bitmap?,reload:()->Unit,open:()->Unit):View {
        val item=ui.col();item.addView(ui.groupRow(g,bm,open));if(g.optBoolean("is_mock")){item.addView(ui.action("Remove test group","Permanently hide the test group on this device"){android.app.AlertDialog.Builder(this).setTitle("Remove test group?").setMessage("This only hides the synthetic test group in this app. It cannot modify WhatsApp.").setNegativeButton("Cancel",null).setPositiveButton("Remove"){_,_->getSharedPreferences("preview_settings",MODE_PRIVATE).edit().putBoolean("mock_hidden",true).commit();reload()}.show()})};return item
    }
    private fun photo(g:JSONObject):android.graphics.Bitmap?=groupPhotos[g.optString("id")]
    private fun fetchPhoto(group:JSONObject,onReady:(android.graphics.Bitmap)->Unit){
        if(BuildConfig.MOCK_DEMO)return;val id=group.optString("id");if(!id.matches(Regex("[A-Za-z0-9_-]{1,128}")))return;val t=token?:return;val g=generation;groupPhotos[id]?.let{onReady(it);return};lifecycleScope.launch{try{val bitmap=withContext(Dispatchers.IO){PrivateApi.groupAvatar(id,t)};if(g==generation&&token==t&&bitmap!=null){groupPhotos[id]=bitmap;onReady(bitmap)}}catch(_:Exception){}}
    }
    private fun demoGroups(){
        if(!BuildConfig.MOCK_DEMO)return;groupShell("Jarvis Translate","OFFLINE PREVIEW · NOT AUTHENTICATED")
        val search=EditText(this).apply{hint="Search groups";setSingleLine(true);textSize=15f;setTextColor(ui.white);setHintTextColor(ui.muted);background=ui.round(ui.bubble,24);setPadding(dp(16),dp(12),dp(16),dp(12))};root.addView(search,LinearLayout.LayoutParams(-1,-2).apply{setMargins(dp(14),dp(12),dp(14),dp(8))});val content=list();val groups=previewGroups()
        fun draw(query:String){content.removeAllViews();groups.filter{it.optString("name").contains(query,true)||it.optString("context").contains(query,true)}.forEach{g->groupCache[g.getString("id")]=g;content.addView(groupItem(g,photo(g),{demoGroups()}){demoConversation(g)});content.addView(ui.divider())};ui.add(content,ui.text("Preview only • One fictional test conversation. Real groups require a valid API key.",12f,ui.muted),16)}
        draw("");search.addTextChangedListener(object:android.text.TextWatcher{override fun beforeTextChanged(s:CharSequence?,start:Int,count:Int,after:Int){};override fun onTextChanged(s:CharSequence?,start:Int,before:Int,count:Int){draw(s.toString())};override fun afterTextChanged(e:android.text.Editable?){}})
    }
    private fun chatShell(g:JSONObject,onBack:()->Unit,onRefresh:()->Unit){
        backAction=onBack;stopAudio();generation++;root=ui.col();root.setBackgroundColor(ui.bg);root.fitsSystemWindows=true;setContentView(root)
        val header=ui.row();header.tag="chat_header";header.setBackgroundColor(ui.toolbar);header.setPadding(dp(3),dp(8),dp(4),dp(8));header.addView(ui.action("‹","Back to groups",onBack));header.addView(ui.avatar(g.optString("name"),g.optString("category"),42,photo(g)));if(!BuildConfig.MOCK_DEMO&&photo(g)==null)fetchPhoto(g){bm->header.removeViewAt(1);header.addView(ui.avatar(g.optString("name"),g.optString("category"),42,bm),1)};val info=ui.col();info.addView(ui.text(g.optString("name"),16f,ui.white,true).apply{maxLines=2});ui.add(info,ui.text(g.optString("description").ifBlank{g.optString("context","No group description")},12f,ui.muted).apply{maxLines=2;ellipsize=android.text.TextUtils.TruncateAt.END},4);header.addView(info,LinearLayout.LayoutParams(0,-2,1f).apply{marginStart=dp(10)});header.addView(ui.action("↻","Refresh conversation",onRefresh));root.addView(header);root.addView(ui.divider())
        info.setOnClickListener{android.app.AlertDialog.Builder(this).setTitle(g.optString("name")).setMessage("WhatsApp description: "+g.optString("description").ifBlank{"Not provided"}+"\n\nBusiness context: "+g.optString("context","Not specified")).setPositiveButton("Close",null).show()}
    }
    private fun footer(){val t=ui.text("🔒   Read-only conversation",12f,ui.muted).apply{gravity=android.view.Gravity.CENTER;setPadding(dp(10),dp(12),dp(10),dp(12));setBackgroundColor(ui.toolbar)};root.addView(t)}
    private fun demoConversation(g:JSONObject){
        if(!BuildConfig.MOCK_DEMO)return;chatShell(g,{demoGroups()},{demoConversation(g)});val mock=g.optString("id")=="mock";val brief=if(mock)JSONObject().put("window","Demo · Today").put("summary","Staff are confirming tomorrow’s opening time and availability. Daniel and Alex intend to be there in the morning.").put("topics","Opening hours · Staff coverage").put("timeline","Tomorrow 08:00 — planned opening; remaining shift coverage not confirmed.").put("caveat","Fictional example. Not generated from real WhatsApp messages.") else JSONObject().put("window","No activity").put("summary","No staff messages or voice notes in this preview.").put("caveat","Live gateway not connected. No conclusions can be drawn about staff activity.");ui.briefing(root,brief);val content=list();if(!mock){ui.add(content,ui.text("No messages yet",16f,ui.muted).apply{gravity=android.view.Gravity.CENTER},28);footer();return}
        fun item(sender:String,time:String,kind:String,lang:String,original:String,english:String,audio:String="")=JSONObject().put("sender",sender).put("timestamp",time).put("kind",kind).put("language",lang).put("original",original).put("english",english).put("status","ready").put("audio_id",audio)
        ui.add(content,ui.text("TODAY · SYNTHETIC EXAMPLE",11f,ui.muted,true).apply{gravity=android.view.Gravity.CENTER},3,12)
        message(content,item("Lucía (mock)","09:40","text","es","Buenos días, ¿quién trabaja mañana?","Good morning, who is working tomorrow?"));message(content,item("Daniel (mock)","09:41","text","en","I will be there in the morning.","I will be there in the morning."));message(content,item("María (mock)","09:43","audio","es","Hola, buenos días. Mañana abrimos a las ocho.","Hello, good morning. Tomorrow we open at eight.","mock_es"));message(content,item("Lucía (mock)","09:45","text","es","¡Qué puntual eres! 😂","You’re very punctual! 😂").put("context_notes",org.json.JSONArray().put(JSONObject().put("kind","inferred_tone").put("label","Possibly teasing or sarcastic").put("explanation","The exclamation and laughing emoji could signal playful criticism; the preceding context is insufficient to be sure."))));message(content,item("Alex (mock)","09:46","audio","en","Thank you. I will see everyone tomorrow morning.","Thank you. I will see everyone tomorrow morning.","mock_en"));ui.add(content,ui.text("Reference transcripts, not live model output.",11f,ui.muted),4);footer()
    }
    private fun list():LinearLayout{val s=ScrollView(this);val c=ui.col(12);s.addView(c);root.addView(s,LinearLayout.LayoutParams(-1,0,1f));return c}
    private fun load(path:String,done:(JSONObject)->Unit){val t=token?:return login();val g=++generation;lifecycleScope.launch{try{val j=withContext(Dispatchers.IO){PrivateApi.get(path,t)};if(g==generation&&token==t)done(j)}catch(_:PrivateApi.Denied){if(g==generation){signOut();login("Access expired or denied.")}}catch(_:Exception){if(g==generation)root.addView(label("Connection unavailable. Tap Refresh to retry.",13f))}}}
    private fun signOut(){generation++;token=null;groupCache.clear();groupPhotos.clear();SessionStore.clear(this);BackgroundUpdates.disable(this);getSharedPreferences("updates",MODE_PRIVATE).edit().clear().apply();login()}
    private fun groups(){
        groupShell("Jarvis Translate","READ-ONLY · ORIGINAL + ENGLISH");foregroundRefresh={groups()};val controls=ui.row();controls.addView(ui.action("Refresh"){groups()});controls.addView(ui.action("Settings"){settingsDialog()});controls.addView(ui.action("Sign out"){signOut()});root.addView(controls);val content=list();content.addView(ui.text("Validating scoped access…"));load("/v1/groups"){j->content.removeAllViews();val a=j.getJSONArray("groups");if(a.length()==0)content.addView(ui.text("No authorised groups."));for(i in 0 until a.length()){val o=a.getJSONObject(i);val id=o.getString("id");if(o.optBoolean("is_mock")&&mockHidden())continue;groupCache[id]=o;val slot=ui.col();slot.addView(groupItem(o,photo(o),{groups()}){conversation(id,o.getString("name"))});content.addView(slot);if(photo(o)==null)fetchPhoto(o){bm->slot.removeAllViews();slot.addView(groupItem(o,bm,{groups()}){conversation(id,o.getString("name"))})};content.addView(ui.divider())}}
        if(getPreferences(MODE_PRIVATE).getBoolean("notifications",false))BackgroundUpdates.enable(this)
    }
    private fun settingsDialog(){val prefs=getPreferences(MODE_PRIVATE);val choices=arrayOf("Background notifications","Block screenshots");val selected=booleanArrayOf(prefs.getBoolean("notifications",false),prefs.getBoolean("protect_screenshots",false));android.app.AlertDialog.Builder(this).setTitle("Settings").setMultiChoiceItems(choices,selected){_,i,on->selected[i]=on}.setPositiveButton("Save"){_,_->prefs.edit().putBoolean("notifications",selected[0]).putBoolean("protect_screenshots",selected[1]).apply();if(selected[1])window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE);if(selected[0]){if(Build.VERSION.SDK_INT>=33)requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS),10);BackgroundUpdates.enable(this)}else BackgroundUpdates.disable(this)}.setNegativeButton("Cancel",null).show()}
    private fun conversation(id:String,name:String,before:String?=null){if(!id.matches(Regex("[A-Za-z0-9_-]{1,128}")))return;val group=groupCache[id]?:JSONObject().put("id",id).put("name",name);chatShell(group,{groups()},{conversation(id,name)});foregroundRefresh=if(before==null){{conversation(id,name)}}else null;val content=list();content.addView(ui.text("Loading messages…"));val q=if(before==null)"" else "?before="+java.net.URLEncoder.encode(before,"UTF-8");load("/v1/groups/$id/messages$q"){j->if(photo(group)==null)fetchPhoto(group){bm->val h=root.findViewWithTag<LinearLayout>("chat_header");if(h!=null){h.removeViewAt(1);h.addView(ui.avatar(name,group.optString("category"),42,bm),1)}};content.removeAllViews();val b=ui.briefing(root,j.optJSONObject("briefing"));root.removeView(b);root.addView(b,2);val a=j.getJSONArray("messages");if(a.length()==0)content.addView(ui.text("No messages received yet."));for(i in 0 until a.length())message(content,a.getJSONObject(i));val next=j.optString("next_before","");if(next.isNotBlank()&&next!="null")content.addView(ui.action("Older messages"){conversation(id,name,next)})};footer()}
    private fun message(parent:LinearLayout,o:JSONObject){ui.message(parent,o){play(it)}}
    private fun stopAudio(){player?.release();player=null;audioFile?.delete();audioFile=null}
    private fun play(id:String){if(BuildConfig.MOCK_DEMO){if(id !in listOf("mock_es","mock_en"))return;stopAudio();val res=resources.getIdentifier(id,"raw",packageName);if(res==0){Toast.makeText(this,"Fixture audio unavailable",Toast.LENGTH_SHORT).show();return};player=MediaPlayer.create(this,res)?.apply{setOnCompletionListener{stopAudio()};start()};return};val t=token?:return;val g=generation;stopAudio();lifecycleScope.launch{try{val f=withContext(Dispatchers.IO){PrivateApi.audio(this@MainActivity,id,t)};if(g!=generation||token!=t||!lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)){f.delete();return@launch};stopAudio();audioFile=f;player=MediaPlayer().apply{setDataSource(f.absolutePath);setOnPreparedListener{it.start()};setOnCompletionListener{stopAudio()};setOnErrorListener{_,_,_->stopAudio();true};prepareAsync()}}catch(_:Exception){Toast.makeText(this@MainActivity,"Audio unavailable",Toast.LENGTH_SHORT).show()}}}
}
