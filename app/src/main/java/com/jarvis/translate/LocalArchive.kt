package com.jarvis.translate

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONArray
import org.json.JSONObject
import com.jarvis.translate.MessageArchivePolicy.Event
import com.jarvis.translate.MessageArchivePolicy.Change
import com.jarvis.translate.MessageArchivePolicy.Result
import com.jarvis.translate.MessageArchivePolicy.Decision
import com.jarvis.translate.MessageArchivePolicy.Message
import com.jarvis.translate.MessageArchivePolicy.Revision

/** App-private encrypted content and keyed identifiers. Only explicitly selected groups enter the archive. */
internal class LocalArchive(context:Context,private val fixture:Boolean=false):SQLiteOpenHelper(context,if(fixture)"local_archive_fixture_v1.db" else "local_archive_v1.db",null,1) {
    init{require(!fixture||BuildConfig.ACCEPTANCE_TEST)}
    data class Group(val id:String,val name:String,val description:String="",val owner:String="",val retainHistory:Boolean=false,val active:Boolean=true,val mock:Boolean=false)
    private val crypto=ArchiveCrypto(if(fixture)"fixture" else "local")
    override fun onCreate(db:SQLiteDatabase){db.execSQL("CREATE TABLE groups (gid TEXT PRIMARY KEY, payload BLOB NOT NULL)");db.execSQL("CREATE TABLE messages (gid TEXT NOT NULL, mid TEXT NOT NULL, message_ms INTEGER NOT NULL, payload BLOB NOT NULL, PRIMARY KEY(gid,mid), FOREIGN KEY(gid) REFERENCES groups(gid))");db.execSQL("CREATE INDEX message_order ON messages(gid,message_ms,mid)")}
    override fun onConfigure(db:SQLiteDatabase){db.setForeignKeyConstraintsEnabled(true);db.setMaximumSize(128L*1024*1024)}
    override fun onUpgrade(db:SQLiteDatabase,oldVersion:Int,newVersion:Int){error("Unsupported archive migration")}
    private fun groupKey(id:String)=crypto.id("group:$id")
    private fun messageKey(gid:String,id:String)=crypto.id("message:$gid:$id")
    private fun groupPayload(g:Group)=JSONObject().put("id",g.id).put("name",g.name).put("description",g.description).put("owner",g.owner).put("retain",g.retainHistory).put("active",g.active).put("mock",g.mock).toString()
    private fun decodeGroup(key:String,bytes:ByteArray):Group=JSONObject(crypto.decrypt(bytes,"group:$key")).let{Group(it.getString("id"),it.getString("name"),it.getString("description"),it.getString("owner"),it.getBoolean("retain"),it.getBoolean("active"),it.getBoolean("mock"))}
    private fun encode(m:Message):String=JSONObject().put("group",m.groupId).put("id",m.messageId).put("sender",m.sender).put("kind",m.kind).put("message_ms",m.messageMs).put("deleted_at",m.deletedAt?:JSONObject.NULL).put("observed",JSONArray(m.observed)).put("revisions",JSONArray(m.revisions.map{r->JSONObject().put("id",r.eventId).put("change",r.change.name).put("at",r.at).put("original",r.original).put("english",r.english).put("language",r.language)})).toString()
    private fun decode(gid:String,mid:String,bytes:ByteArray):Message=JSONObject(crypto.decrypt(bytes,"message:$gid:$mid")).let{j->val a=j.getJSONArray("revisions");val observed=j.getJSONArray("observed");Message(j.getString("group"),j.getString("id"),j.getString("sender"),j.getString("kind"),j.getLong("message_ms"),(0 until a.length()).map{a.getJSONObject(it).let{r->Revision(r.getString("id"),Change.valueOf(r.getString("change")),r.getLong("at"),r.getString("original"),r.getString("english"),r.getString("language"))}},(0 until observed.length()).map{observed.getString(it)},if(j.isNull("deleted_at"))null else j.getLong("deleted_at"))}
    private fun group(db:SQLiteDatabase,key:String):Group?=db.query("groups",arrayOf("payload"),"gid=?",arrayOf(key),null,null,null).use{if(it.moveToFirst())decodeGroup(key,it.getBlob(0))else null}
    private fun message(db:SQLiteDatabase,gid:String,mid:String):Message?=db.query("messages",arrayOf("payload"),"gid=? AND mid=?",arrayOf(gid,mid),null,null,null).use{if(it.moveToFirst())decode(gid,mid,it.getBlob(0))else null}
    private fun write(db:SQLiteDatabase,gid:String,mid:String,m:Message){val data=crypto.encrypt(encode(m),"message:$gid:$mid");require(data.size<=1024*1024){"Message revision capacity reached"};check(db.insertWithOnConflict("messages",null,ContentValues().apply{put("gid",gid);put("mid",mid);put("message_ms",m.messageMs);put("payload",data)},SQLiteDatabase.CONFLICT_REPLACE)!=-1L)}
    /** Explicit local selection only; the future transport must obtain metadata through legitimate linked-device access. */
    @Synchronized fun select(g:Group){
        require(g.id.matches(Regex("[A-Za-z0-9_.:@-]{1,180}"))&&g.name.isNotBlank()&&g.name.length<=256&&g.description.length<=4000&&g.owner.length<=80)
        require(g.mock==fixture){"Fixture and real stores are separate"}
        val k=groupKey(g.id);val db=writableDatabase;db.beginTransaction();try{
            // Do not silently alter a history policy once selected. Retention changes need a dedicated reviewed cleanup action.
            val old=group(db,k);require(old==null||old.retainHistory==g.retainHistory){"History policy change requires explicit migration"}
            val exists=old!=null
            if(!exists)db.rawQuery("SELECT COUNT(*) FROM groups",null).use{it.moveToFirst();require(it.getInt(0)<100){"Group capacity reached"}}
            val v=ContentValues().apply{put("gid",k);put("payload",crypto.encrypt(groupPayload(g),"group:$k"))};if(exists)check(db.update("groups",v,"gid=?",arrayOf(k))==1)else check(db.insertOrThrow("groups",null,v)!=-1L)
            db.setTransactionSuccessful()
        }finally{db.endTransaction()}
    }
    @Synchronized fun ingest(e:Event):Result {
        if(e.ephemeral||e.viewOnce)return Result.EXCLUDED
        val db=writableDatabase;val gid=groupKey(e.groupId);val mid=messageKey(e.groupId,e.messageId);db.beginTransaction();try{
            val g=group(db,gid);if(g==null||!g.active)return Result.EXCLUDED
            val old=message(db,gid,mid);val d=MessageArchivePolicy.apply(old,e,true,g.retainHistory)
            if(d.result in listOf(Result.NEW,Result.UPDATED,Result.DELETED)){val m=checkNotNull(d.message);if(d.result!=Result.DELETED&&encode(m).toByteArray(Charsets.UTF_8).size>1000*1024)return Result.CAPACITY;write(db,gid,mid,m)}
            db.setTransactionSuccessful();return d.result
        }finally{db.endTransaction()}
    }
    @Synchronized fun groups():List<Group> =readableDatabase.query("groups",arrayOf("gid","payload"),null,null,null,null,null).use{c->buildList{while(c.moveToNext()){val g=decodeGroup(c.getString(0),c.getBlob(1));if(g.active)add(g)}}}
    @Synchronized fun getGroup(id:String):Group?=group(readableDatabase,groupKey(id))?.takeIf{it.active}
    @Synchronized fun latest(id:String):Long?{val gid=groupKey(id);val db=readableDatabase;if(group(db,gid)?.active!=true)return null;return db.rawQuery("SELECT MAX(message_ms) FROM messages WHERE gid=?",arrayOf(gid)).use{it.moveToFirst();if(it.isNull(0))null else it.getLong(0)}}
    @Synchronized fun messages(id:String,limit:Int=100):List<Message>{require(limit in 1..500);val gid=groupKey(id);val db=readableDatabase;if(group(db,gid)?.active!=true)return emptyList();return db.query("messages",arrayOf("mid","payload"),"gid=?",arrayOf(gid),null,null,"message_ms DESC,mid DESC",limit.toString()).use{c->buildList{while(c.moveToNext())add(decode(gid,c.getString(0),c.getBlob(1)))}}.asReversed()}
    @Synchronized fun translated(groupId:String,messageId:String,eventId:String,original:String,english:String,language:String){val db=writableDatabase;val gid=groupKey(groupId);val mid=messageKey(groupId,messageId);db.beginTransaction();try{if(group(db,gid)?.active!=true)return;val old=message(db,gid,mid)?:return;if(old.deletedAt!=null)return;val next=MessageArchivePolicy.translated(old,eventId,original,english,language);if(next!=old)write(db,gid,mid,next);db.setTransactionSuccessful()}finally{db.endTransaction()}}
}
