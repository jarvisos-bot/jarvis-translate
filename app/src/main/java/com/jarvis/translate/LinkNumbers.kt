package com.jarvis.translate

import android.content.Context
import android.util.Base64
import org.json.JSONObject

internal object LinkNumbers {
    fun normalise(value:String):String?=value.trim().removePrefix("+").replace(Regex("[ ()-]"),"").takeIf{it.matches(Regex("[1-9][0-9]{6,14}"))}
    data class Presets(val uk:String?=null,val ec:String?=null)
    fun validate(uk:String,ec:String):Presets?{
        val a=normalise(uk);val b=normalise(ec)
        if(uk.isNotBlank()&&(a==null||!a.startsWith("44")||a.length!=12))return null
        if(ec.isNotBlank()&&(b==null||!b.startsWith("593")||b.length!=12))return null
        return Presets(a,b)
    }
    fun parsePair(text:String):Presets?{
        if(text.length>160)return null
        val lines=text.lines().map{it.trim()}.filter{it.isNotBlank()}
        if(lines.size!=2)return null
        val a=lines.map{normalise(it)?:return null}
        return validate(a.singleOrNull{it.startsWith("44")}?:return null,a.singleOrNull{it.startsWith("593")}?:return null)
    }
    fun mask(number:String):String=(if(number.startsWith("44"))"+44" else "+593")+" •••• "+number.takeLast(4)
}

/** Saved numbers are local preferences, not credentials or consent. */
internal class LinkNumberPresets(context:Context,fixture:Boolean=false){
    init{require(!fixture||BuildConfig.ACCEPTANCE_TEST)}
    private val name=if(fixture)"link_numbers_fixture_v1" else "link_numbers_v1"
    private val prefs=context.getSharedPreferences(name,Context.MODE_PRIVATE)
    private val crypto=ArchiveCrypto(name)
    fun load():LinkNumbers.Presets{
        val raw=prefs.getString("encrypted_presets",null)?:return LinkNumbers.Presets()
        val j=JSONObject(crypto.decrypt(Base64.decode(raw,Base64.NO_WRAP),name))
        return checkNotNull(LinkNumbers.validate(j.optString("uk",""),j.optString("ec","")))
    }
    fun save(value:LinkNumbers.Presets){
        val v=checkNotNull(LinkNumbers.validate(value.uk.orEmpty(),value.ec.orEmpty()))
        val j=JSONObject().put("uk",v.uk.orEmpty()).put("ec",v.ec.orEmpty())
        val blob=Base64.encodeToString(crypto.encrypt(j.toString(),name),Base64.NO_WRAP)
        check(prefs.edit().putString("encrypted_presets",blob).commit())
    }
}
