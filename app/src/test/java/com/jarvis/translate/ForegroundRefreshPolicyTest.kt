package com.jarvis.translate

import org.junit.Assert.*
import org.junit.Test

class ForegroundRefreshPolicyTest {
    @Test fun initialRevisionRefreshesWhenScreenReady(){assertTrue(ForegroundRefreshPolicy.shouldRefresh(null,"one",true,false,false))}
    @Test fun unchangedRevisionDoesNotRefresh(){assertFalse(ForegroundRefreshPolicy.shouldRefresh("one","one",true,false,false))}
    @Test fun changedRevisionWaitsForPlayback(){assertFalse(ForegroundRefreshPolicy.shouldRefresh("one","two",true,true,false));assertTrue(ForegroundRefreshPolicy.shouldRefresh("one","two",true,false,false))}
    @Test fun changedRevisionWaitsForLocalProcessing(){assertFalse(ForegroundRefreshPolicy.shouldRefresh("one","two",true,false,true));assertTrue(ForegroundRefreshPolicy.shouldRefresh("one","two",true,false,false))}
    @Test fun hiddenScreenDoesNotAcknowledgeRevision(){assertFalse(ForegroundRefreshPolicy.shouldRefresh("one","two",false,false,false))}
}
