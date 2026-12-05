package com.jarvis.translate
import org.json.JSONObject
import org.json.JSONArray
import com.jarvis.translate.MessageArchivePolicy.Message

/** Bounded local extracts; deleted messages never become current owner actions. */
internal object OwnerBriefing {
    private val topics=listOf("Requests and decisions" to Regex("\\b(approve|approval|confirm|decision|decide|permission|need|please|can you|could you)\\b",RegexOption.IGNORE_CASE),"Opening and staffing" to Regex("\\b(open|opens|opening|close|closing|shift|staff|coverage|schedule|tomorrow|absence|appointment|booking)\\b",RegexOption.IGNORE_CASE),"Money and supplies" to Regex("\\b(payment|cash|invoice|sales|supplier|stock|inventory|order|delivery|shortage|cost)\\b",RegexOption.IGNORE_CASE),"Problems and deadlines" to Regex("\\b(urgent|problem|broken|issue|delay|late|deadline|cancel|complaint|repair|today|emergency)\\b",RegexOption.IGNORE_CASE))
    private data class Extract(val text:String,val id:String,val at:Long,val tags:List<String>,val score:Int)
    fun build(owner:String,messages:List<Message>,now:Long=System.currentTimeMillis()):JSONObject{
        val recent=messages.filter{it.deletedAt==null&&it.messageMs in (now-86400000)..now}.takeLast(64)
        val extracts=recent.mapNotNull{m->val r=m.current?:return@mapNotNull null;val english=r.english;if(english.isBlank())return@mapNotNull null;val tags=topics.filter{it.second.containsMatchIn(english)}.map{it.first};val mention=owner.isNotBlank()&&Regex("(?<![\\p{L}\\p{N}])"+Regex.escape(owner)+"(?![\\p{L}\\p{N}])",RegexOption.IGNORE_CASE).containsMatchIn(english);val flat=english.replace(Regex("\\s+")," ").trim();Extract(if(flat.length<=180)flat else flat.take(179)+"…",m.messageId,m.messageMs,tags,tags.size*3+(if(mention)8 else 0))}.sortedWith(compareByDescending<Extract>{it.score}.thenByDescending{it.at})
        val picks=extracts.filter{it.score>0}.take(3).ifEmpty{extracts.take(1)};val pending=recent.count{it.current?.english.isNullOrBlank()}
        return JSONObject().put("title",if(owner.isBlank())"Owner briefing" else "Briefing for $owner").put("window","Last 24 hours").put("summary",if(picks.isNotEmpty())picks.joinToString("\n"){"“${it.text}”"}else if(recent.isEmpty())"No current archived messages in the last 24 hours." else "Recent messages are waiting for English processing.").put("topics",picks.flatMap{it.tags}.distinct().joinToString(" · ")).put("sources",JSONArray(picks.map{JSONObject().put("message_id",it.id).put("timestamp_ms",it.at).put("excerpt",it.text)})).put("caveat","Local extracts, not verified decisions. Check the original messages. Deleted messages excluded."+if(pending>0)" $pending recent messages awaiting translation." else "")
    }
}
