package com.jarvis.translate
import org.junit.Assert.*
import org.junit.Test
import com.jarvis.translate.MessageArchivePolicy.Event
import com.jarvis.translate.MessageArchivePolicy.Change
import com.jarvis.translate.MessageArchivePolicy.Result
import com.jarvis.translate.MessageArchivePolicy.Decision
import com.jarvis.translate.MessageArchivePolicy.Message
import com.jarvis.translate.MessageArchivePolicy.Revision
class MessageArchivePolicyTest {
    private fun event(id:String="m1",change:Change=Change.MESSAGE,at:Long=100,text:String="Original",group:String="fixture",ephemeral:Boolean=false,viewOnce:Boolean=false)=Event(group,"message",id,change,100,at,"Fixture sender","text",text,ephemeral,viewOnce)
    private fun apply(old:Message?,e:Event,selected:Boolean=true,retain:Boolean=true)=MessageArchivePolicy.apply(old,e,selected,retain)
    @Test fun editAndDeletionRetainObservedVersions(){val a=apply(null,event());assertEquals(Result.NEW,a.result);val b=apply(a.message,event("edit",Change.EDIT,200,"Edited"));val c=apply(b.message,event("delete",Change.DELETE,300,""));assertEquals(Result.DELETED,c.result);assertEquals(listOf("Original","Edited"),c.message!!.revisions.map{it.original});assertEquals(300L,c.message.deletedAt!!);assertEquals("Edited",c.message.current!!.original)}
    @Test fun duplicateIsIdempotent(){val e=event();val a=apply(null,e);assertEquals(Decision(Result.DUPLICATE,a.message),apply(a.message,e));assertEquals(Decision(Result.DUPLICATE,a.message),apply(a.message,e.copy(text="Changed payload")))}
    @Test fun unknownDeletionCannotRecoverOriginal(){val d=apply(null,event("delete",Change.DELETE,200,""));assertTrue(d.message!!.revisions.isEmpty());assertEquals(Result.ALREADY_DELETED,apply(d.message,event()).result);assertNull(d.message.current)}
    @Test fun outOfOrderEditsDoNotReplaceLatest(){val a=apply(null,event());val b=apply(a.message,event("new",Change.EDIT,300,"Newest"));val c=apply(b.message,event("old",Change.EDIT,200,"Earlier"));assertEquals(listOf("Original","Earlier","Newest"),c.message!!.revisions.map{it.original})}
    @Test fun excludedOrPrivateEventsNotStored(){for(e in listOf(event(ephemeral=true),event(viewOnce=true)))assertEquals(Decision(Result.EXCLUDED,null),apply(null,e));assertEquals(Decision(Result.EXCLUDED,null),apply(null,event(),false))}
    @Test fun noRetentionHonoursDeletion(){val a=apply(null,event(),retain=false);val b=apply(a.message,event("edit",Change.EDIT,200,"Edited"),retain=false);assertEquals(listOf("Edited"),b.message!!.revisions.map{it.original});val c=apply(b.message,event("delete",Change.DELETE,300,""),retain=false);assertTrue(c.message!!.revisions.isEmpty())}
    @Test fun translationBelongsToExactRevision(){val a=apply(null,event()).message!!;val b=apply(a,event("edit",Change.EDIT,200,"Edited")).message!!;val c=MessageArchivePolicy.translated(b,"m1","Original","Translated original","es");assertEquals("Translated original",c.revisions.first().english);assertEquals("",c.current!!.english);assertEquals(c,MessageArchivePolicy.translated(c,"edit","Wrong input","Wrong output","es"))}
    @Test fun groupIdentityCannotBeChanged(){val a=apply(null,event()).message!!;try{apply(a,event("other",group="other-group"));fail("Cross-group update accepted")}catch(_:IllegalArgumentException){}}
    @Test fun capacityIsExplicitAndDeletionStillRecorded(){var a=apply(null,event()).message!!;for(i in 1..127)a=apply(a,event("edit-$i",Change.EDIT,100L+i,"Revision $i")).message!!;assertEquals(Result.CAPACITY,apply(a,event("extra",Change.EDIT,400,"Extra")).result);assertEquals(Result.DELETED,apply(a,event("delete",Change.DELETE,500,"")).result)}
}
