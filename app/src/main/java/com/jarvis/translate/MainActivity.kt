package com.jarvis.translate

import android.Manifest
import android.os.Bundle
import android.os.Build
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.WindowManager
import android.widget.*
import android.media.MediaPlayer
import androidx.activity.ComponentActivity
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.lifecycle.lifecycleScope
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.UUID

class MainActivity:ComponentActivity() {
    private lateinit var root:LinearLayout
    private var token:String?=null
    private var player:MediaPlayer?=null
    private var audioFile:java.io.File?=null
    private var generation=0
    private val dark=Color.rgb(16,27,32); private val panel=Color.rgb(29,44,51); private val accent=Color.rgb(117,227,191)
    private val deviceKey by lazy { getPreferences(MODE_PRIVATE).let { p -> p.getString("device",null)?:UUID.randomUUID().toString().also { p.edit().putString("device",it).apply() } } }
    override fun onCreate(savedInstanceState:Bundle?) { super.onCreate(savedInstanceState); window.addFlags(WindowManager.LayoutParams.FLAG_SECURE); cacheDir.listFiles()?.filter{it.name.startsWith("voice-")}?.forEach{it.delete()}; token=SessionStore.get(this); if(token==null) login() else groups() }
    override fun onStop(){super.onStop();stopAudio()}
    override fun onDestroy(){stopAudio();super.onDestroy()}
    private fun dp(n:Int)=(n*resources.displayMetrics.density).toInt()
    private fun box()=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(14),dp(10),dp(14),dp(10))}
    private fun label(s:String,size:Float=16f,color:Int=Color.WHITE,heavy:Boolean=false)=TextView(this).apply{text=s;textSize=size;setTextColor(color);if(heavy)setTypeface(null,Typeface.BOLD);setPadding(0,dp(4),0,dp(4));setTextIsSelectable(true)}
    private fun button(s:String,action:()->Unit)=Button(this).apply{text=s;isAllCaps=false;setOnClickListener{action()}}
    private fun screen(title:String,subtitle:String){stopAudio();root=box().apply{setBackgroundColor(dark);fitsSystemWindows=true};setContentView(root);root.addView(label(title,25f,Color.WHITE,true));root.addView(label(subtitle,13f,accent))}
    private fun login(note:String="Choose an authorised Google account on this phone."){generation++;token=null;screen("Jarvis Translate","PRIVATE / READ-ONLY");root.addView(label("Conversations, in both languages.",22f));root.addView(label(note));root.addView(button("Sign in with Google"){signIn()})}
    private fun signIn(){if(!PrivateApi.configured()){login("This preview has no private gateway configuration. No conversations are accessible.");return};val g=++generation;screen("Jarvis Translate","Google sign-in");root.addView(label("Verifying account…"));lifecycleScope.launch{try{
        val c=withContext(Dispatchers.IO){PrivateApi.auth("/api/native/google/challenge",JSONObject().put("app","jarvis-translate").put("device_key",deviceKey))};val nonce=c.getString("nonce")
        val opt=GetGoogleIdOption.Builder().setFilterByAuthorizedAccounts(false).setServerClientId(c.getString("server_client_id")).setNonce(nonce).setAutoSelectEnabled(false).build()
        val credential=CredentialManager.create(this@MainActivity).getCredential(this@MainActivity,GetCredentialRequest.Builder().addCredentialOption(opt).build()).credential
        require(credential is CustomCredential && credential.type==GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL)
        val id=GoogleIdTokenCredential.createFrom(credential.data).idToken
        val grant=withContext(Dispatchers.IO){PrivateApi.auth("/api/native/google/exchange",JSONObject().put("app","jarvis-translate").put("device_key",deviceKey).put("nonce",nonce).put("id_token",id))}
        if(g!=generation)return@launch;token=grant.getString("session_token");SessionStore.save(this@MainActivity,token!!);groups()
    }catch(_:Exception){if(g==generation)login("Sign-in unavailable or account not authorised. Try again.")}}}
    private fun list():LinearLayout{val s=ScrollView(this);val c=box();s.addView(c);root.addView(s,LinearLayout.LayoutParams(-1,0,1f));return c}
    private fun load(path:String,done:(JSONObject)->Unit){val t=token?:return login();val g=++generation;lifecycleScope.launch{try{val j=withContext(Dispatchers.IO){PrivateApi.get(path,t)};if(g==generation&&token==t)done(j)}catch(_:PrivateApi.Denied){if(g==generation){signOut();login("Access expired or denied.")}}catch(_:Exception){if(g==generation)root.addView(label("Connection unavailable. Tap Refresh to retry.",13f))}}}
    private fun signOut(){generation++;token=null;SessionStore.clear(this);BackgroundUpdates.disable(this);getSharedPreferences("updates",MODE_PRIVATE).edit().clear().apply();login()}
    private fun groups(){screen("Conversations","Original + English · Read-only");val row=LinearLayout(this);row.addView(button("Refresh"){groups()});row.addView(button("Sign out"){signOut()});root.addView(row);val notifications=Switch(this).apply{text="Background notifications (battery saver)";setTextColor(Color.WHITE);isChecked=getPreferences(MODE_PRIVATE).getBoolean("notifications",false);setOnCheckedChangeListener{_,on->getPreferences(MODE_PRIVATE).edit().putBoolean("notifications",on).apply();if(on){if(Build.VERSION.SDK_INT>=33)requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS),10);BackgroundUpdates.enable(this@MainActivity)}else BackgroundUpdates.disable(this@MainActivity)}};root.addView(notifications);if(notifications.isChecked)BackgroundUpdates.enable(this);val content=list();content.addView(label("Loading authorised groups…"));load("/v1/groups"){j->content.removeAllViews();val a=j.getJSONArray("groups");if(a.length()==0)content.addView(label("No authorised groups."));for(i in 0 until a.length()){val o=a.getJSONObject(i);val id=o.getString("id");val title=o.getString("name");content.addView(button(title){conversation(id,title)})}}}
    private fun conversation(id:String,name:String,before:String?=null){if(!id.matches(Regex("[A-Za-z0-9_-]{1,128}")))return;screen(name,"Read-only · Español / English");val row=LinearLayout(this);row.addView(button("Groups"){groups()});row.addView(button("Refresh"){conversation(id,name)});root.addView(row);val content=list();content.addView(label("Loading messages…"));val q=if(before==null)"" else "?before="+java.net.URLEncoder.encode(before,"UTF-8");load("/v1/groups/$id/messages$q"){j->content.removeAllViews();val a=j.getJSONArray("messages");if(a.length()==0)content.addView(label("No messages received yet."));for(i in 0 until a.length())message(content,a.getJSONObject(i));val next=j.optString("next_before","");if(next.isNotBlank()&&next!="null")content.addView(button("Older messages"){conversation(id,name,next)})}}
    private fun message(parent:LinearLayout,o:JSONObject){val card=box();card.background=GradientDrawable().apply{setColor(panel);cornerRadius=dp(14).toFloat()};parent.addView(card,LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=dp(10)});val name=o.optString("sender","Unknown sender");val colors=intArrayOf(0xFF75E3BF.toInt(),0xFFA9B7FA.toInt(),0xFFF4BD82.toInt(),0xFFDAB0EE.toInt());val senderColor=colors[(o.optString("sender_id",name).hashCode() and Int.MAX_VALUE)%colors.size];val heading=LinearLayout(this).apply{gravity=android.view.Gravity.CENTER_VERTICAL};val avatar=label(name.take(1).uppercase(),15f,senderColor,true).apply{gravity=android.view.Gravity.CENTER;background=GradientDrawable().apply{setColor(Color.rgb(43,60,68));cornerRadius=dp(18).toFloat()}};heading.addView(avatar,LinearLayout.LayoutParams(dp(34),dp(34)).apply{marginEnd=dp(10)});val attribution=box().apply{setPadding(0,0,0,0);addView(label(name,15f,senderColor,true));addView(label(o.optString("timestamp"),12f,Color.LTGRAY))};heading.addView(attribution,LinearLayout.LayoutParams(0,-2,1f));card.addView(heading);val kind=o.optString("kind");val lang=o.optString("language");val original=o.optString("original","");val en=o.optString("english","");if(kind=="audio"){val id=o.optString("audio_id");if(id.matches(Regex("[A-Za-z0-9_-]{1,128}")))card.addView(button("Play original voice note"){play(id)});card.addView(label(if(lang=="en")"Original English transcript" else "Original transcript",12f,accent))}else card.addView(label(if(lang=="en")"Original English" else "Original message",12f,accent));if(original.isNotBlank()&&original!="null")card.addView(label(original));if(en.isNotBlank()&&en!="null"&&(lang!="en"||original.trim()!=en.trim())){card.addView(label("English translation",12f,accent));card.addView(label(en))};val status=o.optString("status");if(status.isNotBlank()&&status!="ready")card.addView(label(status.replace('_',' '),12f,Color.LTGRAY))}
    private fun stopAudio(){player?.release();player=null;audioFile?.delete();audioFile=null}
    private fun play(id:String){val t=token?:return;val g=generation;stopAudio();lifecycleScope.launch{try{val f=withContext(Dispatchers.IO){PrivateApi.audio(this@MainActivity,id,t)};if(g!=generation||token!=t||!lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)){f.delete();return@launch};stopAudio();audioFile=f;player=MediaPlayer().apply{setDataSource(f.absolutePath);setOnPreparedListener{it.start()};setOnCompletionListener{stopAudio()};setOnErrorListener{_,_,_->stopAudio();true};prepareAsync()}}catch(_:Exception){Toast.makeText(this@MainActivity,"Audio unavailable",Toast.LENGTH_SHORT).show()}}}
}
