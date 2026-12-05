package com.jarvis.translate
import org.junit.Assert.*
import org.junit.Test
class LinkAttemptSessionTest {
    private class Fake:LinkAttemptHandle{
        var starts=0;var cancels=0;var state=LinkAttemptSnapshot("connecting")
        override fun start(number:String,consent:Boolean):Boolean{starts++;return consent}
        override fun snapshot()=state
        override fun cancel(){cancels++}
    }
    @Test fun sameSessionCanBeObservedByRecreatedScreen(){val f=Fake();val s=LinkAttemptSession({1000}){f};assertTrue(s.start("15555555555",true));f.state=LinkAttemptSnapshot("code_ready","ABCDEFGH");val before=s.snapshot();val after=s.snapshot();assertEquals(before,after);assertEquals(1,f.starts);assertEquals(0,f.cancels)}
    @Test fun handshakeIsTerminalNotAuthenticated(){val f=Fake();val s=LinkAttemptSession({1000}){f};s.start("15555555555",true);f.state=LinkAttemptSnapshot("handshake_observed_connection_unverified","ABCDEFGH");val terminal=s.snapshot();assertFalse(terminal.active);assertNull(terminal.code);assertEquals("handshake_observed_connection_unverified",terminal.state);assertEquals(1,f.starts)}
    @Test fun refusalIsTerminalAndNeverRetries(){val f=Fake();val s=LinkAttemptSession({1000}){f};s.start("15555555555",true);f.state=LinkAttemptSnapshot("server_rejected","ABCDEFGH");repeat(5){assertEquals(LinkAttemptSnapshot("server_rejected"),s.snapshot())};assertEquals(1,f.starts)}
    @Test fun processRestoreDoesNotReissue(){val f=Fake();val s=LinkAttemptSession({1000}){f};s.restoreInterrupted();assertEquals("interrupted",s.snapshot().state);assertEquals(0,f.starts)}
    @Test fun expiryClearsCodeAndCancelsOnce(){val f=Fake();var now=1000L;val s=LinkAttemptSession({now}){f};s.start("15555555555",true);f.state=LinkAttemptSnapshot("code_ready","ABCDEFGH");assertNotNull(s.snapshot().code);now+=120000;repeat(3){assertEquals(LinkAttemptSnapshot("expired"),s.snapshot())};assertEquals(1,f.cancels)}
    @Test fun explicitExitClearsCode(){val f=Fake();val s=LinkAttemptSession({1000}){f};s.start("15555555555",true);s.interrupt();assertEquals(LinkAttemptSnapshot("interrupted"),s.snapshot());assertEquals(1,f.cancels)}
    @Test fun noImplicitConsentOrConcurrentStart(){val f=Fake();val s=LinkAttemptSession({1000}){f};assertFalse(s.start("15555555555",false));assertTrue(s.start("15555555555",true));assertFalse(s.start("15555555555",true));assertEquals(1,f.starts)}
}
