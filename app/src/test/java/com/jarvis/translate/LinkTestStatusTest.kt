package com.jarvis.translate
import org.junit.Assert.*
import org.junit.Test
class LinkTestStatusTest {
    @Test fun handshakeDoesNotClaimAuthentication(){val message=LinkTestStatus.terminalMessage("handshake_observed_connection_unverified");assertTrue(message.contains("authenticated connection not verified"));assertTrue(message.contains("the link failed"));assertFalse(message.contains("Pairing test completed"));assertEquals(message,LinkTestStatus.terminalMessage("linked_test_complete"))}
    @Test fun serverRejectionStops(){assertTrue(LinkTestStatus.terminalMessage("server_rejected").contains("Stop the test"));assertTrue(LinkTestStatus.terminalMessage("rate_limited").contains("do not repeatedly"))}
    @Test fun failuresAreDistinct(){val states=listOf("connection_failed","storage_failed","invalid_response_format","server_rejected","request_failed","dns_failed","certificate_failed");assertEquals(states.size,states.map(LinkTestStatus::terminalMessage).toSet().size)}
    @Test fun unknownStateDoesNotExposeRawDetails(){assertEquals("Pairing test stopped. No retry was made.",LinkTestStatus.terminalMessage("synthetic-private-detail"))}
}
