package com.jarvis.translate

import android.app.Instrumentation
import android.content.Intent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import org.json.JSONObject
import java.time.Instant
import java.util.TimeZone

/** Render real native message views using only synthetic fixtures. */
internal object MessageUiAcceptance {
    fun run(test:Instrumentation,report:JSONObject){
        val c=test.targetContext
        check(c.packageName.endsWith(".acceptance") && BuildConfig.ACCEPTANCE_TEST)
        val a=test.startActivitySync(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
        var failure:Throwable?=null
        try{
            test.runOnMainSync {
                val previous=TimeZone.getDefault()
                try{
                    val ui=ChatUi(a)
                    fun render(zone:String,kind:String,epoch:String?,fallback:String,expected:List<String>,width:Int):List<String>{
                        TimeZone.setDefault(TimeZone.getTimeZone(zone))
                        val parent=ui.col(8)
                        val row=JSONObject().put("sender","Synthetic Staff").put("timestamp",fallback).put("kind",kind).put("language","es").put("original","Mañana abrimos a las ocho.").put("english","Tomorrow we open at eight.").put("status","ready")
                        if(epoch!=null)row.put("timestamp_ms",Instant.parse(epoch).toEpochMilli())
                        ui.message(parent,row){}
                        parent.measure(View.MeasureSpec.makeMeasureSpec(ui.dp(width),View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));parent.layout(0,0,parent.measuredWidth,parent.measuredHeight)
                        fun texts(v:View):List<TextView>{val out=mutableListOf<TextView>();if(v is TextView)out.add(v);if(v is ViewGroup)for(i in 0 until v.childCount)out.addAll(texts(v.getChildAt(i)));return out}
                        val labels=texts(parent);val values=labels.map{it.text.toString()};check(values.count{it in expected}==expected.size && expected.all{it in values}){"Unexpected timestamp layout: $zone $kind"}
                        check(values.count{it.startsWith("Local ")||it.startsWith("Ecuador ")}==if(expected.size==2)2 else 0)
                        check(values.contains("Mañana abrimos a las ocho.")&&values.contains("Tomorrow we open at eight."))
                        for(label in labels.filter{it.text.toString() in expected})check(label.width>0&&label.height>0){"Timestamp view has no size"}
                        return expected
                    }
                    val cases=org.json.JSONArray()
                    for(kind in listOf("text","audio")){
                        cases.put(JSONObject().put("kind",kind).put("zone","America/Guayaquil").put("labels",org.json.JSONArray(render("America/Guayaquil",kind,"2026-12-05T14:40:00Z","",listOf("2026-12-05 09:40"),320))))
                        cases.put(JSONObject().put("kind",kind).put("zone","Europe/London").put("labels",org.json.JSONArray(render("Europe/London",kind,"2026-07-02T00:15:00Z","",listOf("Local 2026-07-02 01:15","Ecuador 2026-07-01 19:15"),320))))
                    }
                    render("America/New_York","text",null,"2026-12-05 14:40 UTC",listOf("2026-12-05 09:40"),320)
                    report.put("native_timestamp_views",cases).put("legacy_equal_offset_render",true)
                }catch(t:Throwable){failure=t}finally{TimeZone.setDefault(previous)}
            }
            failure?.let{throw it}
        }finally{test.runOnMainSync{a.finish()}}
    }
}
