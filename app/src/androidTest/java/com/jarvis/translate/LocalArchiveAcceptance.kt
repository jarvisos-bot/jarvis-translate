package com.jarvis.translate
import android.app.Instrumentation
import org.json.JSONObject
import java.util.UUID
import com.jarvis.translate.MessageArchivePolicy.Event
import com.jarvis.translate.MessageArchivePolicy.Change
import com.jarvis.translate.MessageArchivePolicy.Result

/** Actual encrypted SQLite/Keystore acceptance; synthetic group only. */
internal object LocalArchiveAcceptance {
    fun run(test:Instrumentation,report:JSONObject){
        val c=test.targetContext;check(BuildConfig.ACCEPTANCE_TEST&&c.packageName.endsWith(".acceptance"))
        val id="fixture-"+UUID.randomUUID();val marker="Synthetic original "+UUID.randomUUID();val now=System.currentTimeMillis()-10000
        fun event(mid:String,eid:String,change:Change,at:Long,text:String="",group:String=id,ephemeral:Boolean=false,once:Boolean=false)=Event(group,mid,eid,change,now,at,"Fixture employee","text",text,ephemeral,once)
        LocalArchive(c,true).use{db->
            check(db.ingest(event("excluded","ex",Change.MESSAGE,now,marker,group="unselected"))==Result.EXCLUDED)
            db.select(LocalArchive.Group(id,"Fixture group","Synthetic description","Fixture owner",retainHistory=true,mock=true))
            val original=event("one","create",Change.MESSAGE,now,marker)
            check(db.ingest(original)==Result.NEW);check(db.ingest(original)==Result.DUPLICATE)
            check(db.ingest(event("one","edit",Change.EDIT,now+100,"Edited synthetic message"))==Result.UPDATED)
            db.translated(id,"one","edit","Edited synthetic message","Please confirm opening time","en")
            check(db.messages(id).single().current?.english=="Please confirm opening time")
            check(OwnerBriefing.build("Fixture owner",db.messages(id)).getString("summary").contains("confirm opening"))
            check(db.ingest(event("one","delete",Change.DELETE,now+200))==Result.DELETED)
            check(db.ingest(event("one","late",Change.EDIT,now+300,"Late edit"))==Result.ALREADY_DELETED)
            check(db.ingest(event("unknown","tombstone",Change.DELETE,now+200))==Result.DELETED)
            check(db.ingest(event("unknown","late-original",Change.MESSAGE,now,marker))==Result.ALREADY_DELETED)
            check(db.ingest(event("private","ephemeral",Change.MESSAGE,now,marker,ephemeral=true))==Result.EXCLUDED)
            check(db.ingest(event("private","view-once",Change.MESSAGE,now,marker,once=true))==Result.EXCLUDED)
            check(db.messages(id).size==2);check(!OwnerBriefing.build("Fixture owner",db.messages(id)).getString("summary").contains("confirm opening"))
        }
        LocalArchive(c,true).use{db->val items=db.messages(id);val one=items.single{it.messageId=="one"};check(one.deletedAt!=null&&one.revisions.map{it.original}==listOf(marker,"Edited synthetic message"));check(items.single{it.messageId=="unknown"}.revisions.isEmpty());check(db.latest(id)==now);db.select(checkNotNull(db.getGroup(id)).copy(active=false));check(db.messages(id).isEmpty());check(db.ingest(event("blocked","new",Change.MESSAGE,now,marker))==Result.EXCLUDED)}
        val file=c.getDatabasePath("local_archive_fixture_v1.db");check(file.isFile&&file.length()>0);check(!String(file.readBytes(),Charsets.ISO_8859_1).contains(marker))
        report.put("archive",JSONObject().put("encrypted_sqlite",true).put("keystore_reopen",true).put("edits_and_deletion",true).put("duplicate_suppressed",true).put("unknown_deletion_not_recovered",true).put("unselected_and_ephemeral_excluded",true).put("owner_brief_excludes_deleted",true).put("live_access",false))
    }
}
