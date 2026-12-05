package com.jarvis.translate

import android.app.Instrumentation
import android.content.Intent
import android.graphics.Bitmap
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject

/** Native group-selector acceptance on synthetic-only, unconnected builds. */
internal object GroupSelectorAcceptance {
    fun run(test:Instrumentation,report:JSONObject){
        val c=test.targetContext
        check(c.packageName.endsWith(".acceptance")&&!PrivateApi.configured()&&BuildConfig.ACCEPTANCE_TEST)
        val a=test.startActivitySync(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
        var failure:Throwable?=null
        try{test.runOnMainSync {
            try{
                val ui=ChatUi(a);val image=Bitmap.createBitmap(8,8,Bitmap.Config.ARGB_8888).apply{eraseColor(android.graphics.Color.GREEN)}
                fun group(id:String,name:String,ts:Long?,desc:String,summary:String):JSONObject=JSONObject().put("id",id).put("name",name).put("description",desc).put("is_mock",true).put("avatar_available",id=="new").put("latest_message_ms",ts?:JSONObject.NULL).put("briefing",JSONObject().put("title","Owner briefing · synthetic QA").put("window","Last 24 hours").put("summary",summary).put("topics","Opening and staffing").put("caveat","Synthetic test only"))
                val recent=group("new","QA Zeta",1764945600000L,"Exact QA description","Please confirm tomorrow's opening time.")
                val older=group("old","QA Alpha",1764945500000L,"","Awaiting translation")
                val empty=group("empty","QA Empty",null,"","No recent activity")
                val sorted=GroupSelector.ordered(JSONArray(listOf(empty,older,recent)));check(sorted.map{it.getString("id")}==listOf("new","old","empty"))
                fun descendants(v:View):List<View>{val out=mutableListOf(v);if(v is ViewGroup)for(i in 0 until v.childCount)out.addAll(descendants(v.getChildAt(i)));return out}
                var opened=0
                for(width in listOf(320,600)){
                    val parent=ui.col();for(g in sorted){parent.addView(ui.groupRow(g,if(g===recent)image else null){opened++});parent.addView(ui.groupBriefing(g){opened++})}
                    parent.measure(View.MeasureSpec.makeMeasureSpec(ui.dp(width),View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));parent.layout(0,0,parent.measuredWidth,parent.measuredHeight)
                    val views=descendants(parent);val texts=views.filterIsInstance<TextView>().map{it.text.toString()};check(texts.indexOf("QA Zeta")<texts.indexOf("QA Alpha")&&texts.indexOf("QA Alpha")<texts.indexOf("QA Empty"))
                    check(texts.indexOf("Exact QA description")<texts.indexOf("Please confirm tomorrow's opening time."));check(texts.indexOf("Please confirm tomorrow's opening time.")<texts.indexOf("QA Alpha"));check(texts.contains("No WhatsApp description provided"));check(texts.contains("No group image available"));check(texts.count{it=="TEST"}==3);check(views.filterIsInstance<ImageView>().any{it.contentDescription=="Group image"&&it.width>0&&it.height>0});check(parent.getChildAt(0).performClick())
                }
                check(opened==2);report.put("group_selector",JSONObject().put("order",JSONArray(sorted.map{it.optString("id")})).put("inline_owner_briefing",true).put("source_description_preserved",true).put("actual_fixture_bitmap",true).put("missing_image_label",true).put("mock_badges",true).put("narrow_wide_layout",true).put("click",true))
            }catch(t:Throwable){failure=t}
        };failure?.let{throw it}}finally{test.runOnMainSync{a.finish()}}
    }
}
