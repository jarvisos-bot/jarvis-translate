package com.jarvis.translate
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

internal object GroupSelector {
    fun latest(g:JSONObject):Long?=g.optLong("latest_message_ms",Long.MIN_VALUE).takeIf{it!=Long.MIN_VALUE}
    fun ordered(a:JSONArray):List<JSONObject> =(0 until a.length()).mapNotNull{a.optJSONObject(it)}.sortedWith(
        compareByDescending<JSONObject>{latest(it)!=null}.thenByDescending{latest(it)?:Long.MIN_VALUE}.thenBy{it.optString("name").lowercase(Locale.ROOT)}.thenBy{it.optString("id")}
    )
}
