package com.jarvis.translate

/** Normalised receive-only events. No WhatsApp operations or network credentials. */
internal object MessageArchivePolicy {
    enum class Change { MESSAGE, EDIT, DELETE }
    enum class Result { NEW, UPDATED, DELETED, DUPLICATE, EXCLUDED, ALREADY_DELETED, CAPACITY }
    data class Event(val groupId:String,val messageId:String,val eventId:String,val change:Change,val messageMs:Long,val eventMs:Long,val sender:String="",val kind:String="text",val text:String="",val ephemeral:Boolean=false,val viewOnce:Boolean=false)
    data class Revision(val eventId:String,val change:Change,val at:Long,val original:String,val english:String="",val language:String="")
    data class Message(val groupId:String,val messageId:String,val sender:String,val kind:String,val messageMs:Long,val revisions:List<Revision>,val observed:List<String>,val deletedAt:Long?=null) {
        val current:Revision? get()=revisions.lastOrNull()
        val originalObserved:Boolean get()=revisions.any{it.change==Change.MESSAGE}
    }
    data class Decision(val result:Result,val message:Message?)
    private val id=Regex("[A-Za-z0-9_.:@-]{1,180}")
    private const val MAX_EVENTS=128
    fun apply(previous:Message?,event:Event,selected:Boolean,retainHistory:Boolean):Decision {
        if(!selected||event.ephemeral||event.viewOnce)return Decision(Result.EXCLUDED,previous)
        require(id.matches(event.groupId)&&id.matches(event.messageId)&&id.matches(event.eventId))
        require(event.messageMs>0&&event.eventMs>=event.messageMs&&event.sender.length<=256&&event.text.length<=12000&&event.kind in listOf("text","audio"))
        if(previous!=null){require(previous.groupId==event.groupId&&previous.messageId==event.messageId);if(event.eventId in previous.observed)return Decision(Result.DUPLICATE,previous);if(previous.deletedAt!=null)return Decision(Result.ALREADY_DELETED,previous)}
        val base=previous?:Message(event.groupId,event.messageId,event.sender,event.kind,event.messageMs,emptyList(),emptyList())
        if(event.change==Change.DELETE){
            // Only retain content that was already observed before a deletion.
            return Decision(Result.DELETED,base.copy(deletedAt=event.eventMs,revisions=if(retainHistory)base.revisions else emptyList(),observed=(base.observed+event.eventId).takeLast(MAX_EVENTS+1)))
        }
        require(event.kind==base.kind&&event.messageMs==base.messageMs)
        if(event.change==Change.EDIT)require(event.kind=="text")
        if(event.kind=="text")require(event.text.isNotBlank())
        if(base.observed.size>=MAX_EVENTS)return Decision(Result.CAPACITY,previous)
        val revision=Revision(event.eventId,event.change,event.eventMs,event.text)
        val versions=(base.revisions+revision).sortedWith(compareBy<Revision>{it.at}.thenBy{if(it.change==Change.MESSAGE)0 else 1}.thenBy{it.eventId})
        val result=base.copy(sender=base.sender.ifBlank{event.sender},revisions=if(retainHistory)versions else versions.takeLast(1),observed=base.observed+event.eventId)
        return Decision(if(previous==null&&event.change==Change.MESSAGE)Result.NEW else Result.UPDATED,result)
    }
    fun translated(message:Message,eventId:String,original:String,english:String,language:String):Message {
        require(english.length<=12000&&original.length<=12000&&language in listOf("es","en"))
        return message.copy(revisions=message.revisions.map{r->if(r.eventId==eventId&&(message.kind=="audio"||r.original==original))r.copy(original=original,english=english,language=language)else r})
    }
}
