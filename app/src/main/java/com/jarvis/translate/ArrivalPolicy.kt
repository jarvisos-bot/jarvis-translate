package com.jarvis.translate

/** Pure notification decision. Processing revisions are deliberately not notification events. */
internal object ArrivalPolicy {
    data class Group(val id:String,val mock:Boolean,val recent:List<String>)
    data class Result(val notify:Boolean,val seen:Map<String,List<String>>)
    fun evaluate(previous:Map<String,List<String>>,current:List<Group>,hideMock:Boolean):Result {
        var notify=false;val next=linkedMapOf<String,List<String>>()
        for(g in current){
            if(g.mock&&hideMock)continue
            val ids=g.recent.distinct().takeLast(100);val old=previous[g.id]
            if(old!=null&&ids.any{it !in old})notify=true
            // Keep a bounded overlap history so deletions or reordering do not normally re-alert.
            next[g.id]=((old?:emptyList()).filter{it !in ids}+ids).takeLast(300)
        }
        return Result(notify,next)
    }
}
