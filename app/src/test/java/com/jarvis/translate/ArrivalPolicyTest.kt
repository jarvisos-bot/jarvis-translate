package com.jarvis.translate
import org.junit.Assert.*
import org.junit.Test

class ArrivalPolicyTest {
    private fun group(vararg ids:String)=ArrivalPolicy.Group("one",false,ids.toList())
    @Test fun firstSyncDoesNotNotify(){val a=ArrivalPolicy.evaluate(emptyMap(),listOf(group("old")),false);assertFalse(a.notify);assertEquals(listOf("old"),a.seen["one"])}
    @Test fun newArrivalNotifiesOnce(){val a=ArrivalPolicy.evaluate(mapOf("one" to listOf("old")),listOf(group("old","new")),false);assertTrue(a.notify);assertFalse(ArrivalPolicy.evaluate(a.seen,listOf(group("old","new")),false).notify)}
    @Test fun editOrTranslationCompletionDoesNotNotify(){assertFalse(ArrivalPolicy.evaluate(mapOf("one" to listOf("old")),listOf(group("old")),false).notify)}
    @Test fun deletionAndReappearanceDoNotNotify(){val a=ArrivalPolicy.evaluate(mapOf("one" to listOf("old","new")),listOf(group("new")),false);assertFalse(a.notify);assertFalse(ArrivalPolicy.evaluate(a.seen,listOf(group("old","new")),false).notify)}
    @Test fun hiddenMockDoesNotNotify(){val a=ArrivalPolicy.evaluate(mapOf("mock" to listOf("old")),listOf(ArrivalPolicy.Group("mock",true,listOf("new"))),true);assertFalse(a.notify);assertTrue(a.seen.isEmpty())}
    @Test fun newlyAuthorisedGroupStartsWithBaseline(){assertFalse(ArrivalPolicy.evaluate(mapOf("one" to listOf("a")),listOf(group("a"),ArrivalPolicy.Group("two",false,listOf("b"))),false).notify)}
    @Test fun historyIsBounded(){val old=(1..300).map{it.toString()};val a=ArrivalPolicy.evaluate(mapOf("one" to old),listOf(group("301")),false);assertTrue(a.notify);assertEquals(300,a.seen["one"]!!.size)}
}
