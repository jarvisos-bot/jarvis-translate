package com.jarvis.translate

import org.junit.Assert.*
import org.junit.Test

class ScopedSignInTest {
    @Test fun noGatewayDisablesBothMethods(){val o=ServerSignInOptions(false,true);assertFalse(o.apiKey);assertFalse(o.google)}
    @Test fun configuredApiWithoutGoogleOffersOnlyKey(){val o=ServerSignInOptions(true,false);assertTrue(o.apiKey);assertFalse(o.google)}
    @Test fun bothApprovedEndpointsOfferBothMethods(){val o=ServerSignInOptions(true,true);assertTrue(o.apiKey);assertTrue(o.google)}
    @Test fun verifiesBothEndpointsInOrder(){val steps=mutableListOf<String>();val r=ScopedSignIn.verify("fixture-only",{steps.add("groups");Unit},{steps.add("updates");"revision"});assertEquals(listOf("groups","updates"),steps);assertEquals("revision",r)}
    @Test fun blankCredentialNeverContactsGateway(){var called=false;assertThrows(IllegalArgumentException::class.java){ScopedSignIn.verify(" ",{called=true},{called=true})};assertFalse(called)}
    @Test fun deniedGroupAccessPreventsFurtherValidation(){var updates=false;assertThrows(IllegalStateException::class.java){ScopedSignIn.verify("fixture-only",{error("fixture denial")},{updates=true})};assertFalse(updates)}
    @Test fun failedUpdateValidationDoesNotReturnSession(){assertThrows(IllegalStateException::class.java){ScopedSignIn.verify("fixture-only",{},{error("fixture invalid updates")})}}
}
