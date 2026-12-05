package com.jarvis.translate

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal object PrivateApi {
    private val auth = BuildConfig.AUTH_BASE.trimEnd('/')
    private val api = BuildConfig.API_BASE.trimEnd('/')
    fun configured() = api.startsWith("https://")
    fun googleConfigured() = configured() && auth.startsWith("https://")
    class Denied: Exception()
    fun auth(path:String, data:JSONObject) = json(auth, path, data, null)
    fun get(path:String, token:String) = json(api, path, null, token)
    private fun connection(base:String,path:String,token:String?):HttpURLConnection {
        require(!BuildConfig.MOCK_DEMO && configured() && base.startsWith("https://") && path.startsWith('/') && !path.startsWith("//"))
        val c=URL(base+path).openConnection() as HttpURLConnection
        c.instanceFollowRedirects=false; c.connectTimeout=10000; c.readTimeout=20000
        if(token!=null) c.setRequestProperty("Authorization","Bearer $token")
        return c
    }
    private fun json(base:String,path:String,data:JSONObject?,token:String?):JSONObject {
        val c=connection(base,path,token)
        try {
            c.setRequestProperty("Accept","application/json")
            if(data!=null) { require(base==auth && path in listOf("/api/native/google/challenge","/api/native/google/exchange")); c.requestMethod="POST"; c.doOutput=true; c.setRequestProperty("Content-Type","application/json"); c.outputStream.use { it.write(data.toString().toByteArray()) } }
            if(c.responseCode in listOf(401,403)) throw Denied()
            check(c.responseCode in 200..299)
            val body=c.inputStream.use { input -> val out=java.io.ByteArrayOutputStream();val buffer=ByteArray(8192);while(true){val n=input.read(buffer);if(n<0)break;check(out.size()+n<=4*1024*1024){"Response exceeds limit"};out.write(buffer,0,n)};out.toString("UTF-8") };return JSONObject(body)
        } finally { c.disconnect() }
    }
    fun groupAvatar(id:String,token:String):android.graphics.Bitmap? {
        require(id.matches(Regex("[A-Za-z0-9_-]{1,128}")))
        val c=connection(api,"/v1/groups/$id/avatar",token)
        try { if(c.responseCode==404)return null; if(c.responseCode in listOf(401,403))throw Denied();check(c.responseCode==200);check(c.contentType?.startsWith("image/")==true)
            val bytes=c.inputStream.use { input -> val out=java.io.ByteArrayOutputStream();val buf=ByteArray(8192);while(true){val n=input.read(buf);if(n<0)break;check(out.size()+n<=2*1024*1024);out.write(buf,0,n)};out.toByteArray() }
            val bounds=android.graphics.BitmapFactory.Options().apply{inJustDecodeBounds=true};android.graphics.BitmapFactory.decodeByteArray(bytes,0,bytes.size,bounds);check(bounds.outWidth in 1..8192&&bounds.outHeight in 1..8192);val opts=android.graphics.BitmapFactory.Options().apply{inSampleSize=maxOf(1,maxOf(bounds.outWidth,bounds.outHeight)/256)};return android.graphics.BitmapFactory.decodeByteArray(bytes,0,bytes.size,opts)
        } finally { c.disconnect() }
    }
    fun audio(ctx:Context,id:String,token:String):java.io.File {
        require(id.matches(Regex("[A-Za-z0-9_-]{1,128}")))
        val c=connection(api,"/v1/audio/$id",token); val f=java.io.File.createTempFile("voice-",".audio",ctx.cacheDir)
        try { if(c.responseCode in listOf(401,403))throw Denied(); check(c.responseCode==200); check(c.contentType?.startsWith("audio/")==true); c.inputStream.use { input -> f.outputStream().use { out -> val b=ByteArray(8192); var total=0; while(true) { val n=input.read(b); if(n<0) break; total+=n; check(total<=25*1024*1024); out.write(b,0,n) } } }; return f } catch(e:Exception) { f.delete(); throw e } finally { c.disconnect() }
    }
}
internal object SessionStore {
    private const val alias="jarvis_translate_session_v1"
    private fun prefs(c:Context)=c.getSharedPreferences("session",Context.MODE_PRIVATE)
    private fun key():SecretKey {
        val ks=KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(alias,null) as? SecretKey)?.let{return it}
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore").apply { init(KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build()) }.generateKey()
    }
    fun save(c:Context,token:String) { val x=Cipher.getInstance("AES/GCM/NoPadding"); x.init(Cipher.ENCRYPT_MODE,key()); check(prefs(c).edit().putString("token",Base64.encodeToString(x.iv+x.doFinal(token.toByteArray()),Base64.NO_WRAP)).commit()){ "Unable to save session securely" } }
    fun get(c:Context):String? = try { val v=prefs(c).getString("token",null); if(v==null) null else { val b=Base64.decode(v,Base64.NO_WRAP); val x=Cipher.getInstance("AES/GCM/NoPadding"); x.init(Cipher.DECRYPT_MODE,key(),GCMParameterSpec(128,b.copyOfRange(0,12))); String(x.doFinal(b.copyOfRange(12,b.size))) } } catch(_:Exception){clear(c);null}
    fun clear(c:Context) { prefs(c).edit().clear().commit() }
}
