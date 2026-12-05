package com.jarvis.translate
import org.junit.Assert.*
import org.junit.Test
class LocalFallbackPolicyTest {
    @Test fun delayBeforeFallback(){val p=LocalFallbackPolicy();p.observe("one","translation_pending",100);assertFalse(p.eligible("one","translation_pending","text",5099));assertTrue(p.eligible("one","translation_pending","text",5100));assertFalse(p.eligible("one","transcription_pending","audio",5100));assertTrue(p.eligible("one","transcription_pending","audio",10100))}
    @Test fun failureImmediateAndOncePerVersion(){val p=LocalFallbackPolicy();p.observe("one:v1","processing_failed",10);assertTrue(p.eligible("one:v1","processing_failed","audio",10));p.attempted("one:v1");p.observe("one:v1","processing_failed",20);assertFalse(p.eligible("one:v1","processing_failed","audio",20000));p.observe("one:v2","processing_failed",20);assertTrue(p.eligible("one:v2","processing_failed","audio",20))}
    @Test fun serverRecoveryClearsPending(){val p=LocalFallbackPolicy();p.observe("one","translation_pending",0);p.observe("one","ready",5000);assertFalse(p.eligible("one","processing_failed","text",6000))}
    @Test fun noUnobservedOrUnsupportedWork(){val p=LocalFallbackPolicy();assertFalse(p.eligible("missing","processing_failed","text",0));p.observe("one","processing_failed",0);assertFalse(p.eligible("one","processing_failed","image",0));p.clear();assertFalse(p.eligible("one","processing_failed","text",0))}
    @Test fun boundedObservations(){val p=LocalFallbackPolicy(2);for(x in listOf("one","two","three"))p.observe(x,"processing_failed",0);assertFalse(p.eligible("one","processing_failed","text",10));assertTrue(p.eligible("three","processing_failed","text",10))}
}
