package com.jarvis.translate

/** Display only known, sanitised status categories from the native experiment. */
internal object LinkTestStatus {
    fun terminalMessage(state:String):String=when(state){
        "handshake_observed_connection_unverified", "linked_test_complete"->"Pairing handshake observed; authenticated connection not verified. The temporary session has ended. Check Linked devices in official WhatsApp and remove the experimental entry if present. If WhatsApp reports an error, the link failed."
        "expired"->"Request expired. Start a new request manually."
        "interrupted"->"Pairing was interrupted. Authentication is not verified. No automatic retry was made."
        "start_failed"->"Request could not start. No retry was made."
        "cancelled"->"Request cancelled."
        "additional_verification_required"->"Additional verification required; test stopped."
        "server_rejected"->"WhatsApp rejected this experimental linking request. Stop the test. No retry was made."
        "rate_limited"->"WhatsApp is limiting linking requests. Stop the test; do not repeatedly request codes."
        "client_outdated"->"WhatsApp reports that the experimental client is outdated. No retry was made."
        "server_unavailable"->"WhatsApp service unavailable. No retry was made."
        "server_error"->"WhatsApp returned an unexpected server error. No retry was made."
        "dns_failed"->"Unable to resolve WhatsApp's network address. Check your internet connection."
        "certificate_failed"->"Secure connection certificate verification failed. No connection was established."
        "network_timeout"->"The network connection timed out. No retry was made."
        "storage_failed"->"Temporary on-device database could not be initialised."
        "initialisation_failed"->"The native linking session could not be initialised."
        "connection_failed"->"Could not establish the initial connection to WhatsApp. No retry was made."
        "request_failed"->"The code request did not complete successfully. No retry was made."
        "invalid_response_format"->"The library returned an unexpected code format. No code was displayed."
        "pairing_failed"->"WhatsApp pairing failed. No retry was made."
        "unexpected_state"->"Unexpected pairing state. The experiment stopped."
        "closed"->"The pairing connection closed before completion. No retry was made."
        else->"Pairing test stopped. No retry was made."
    }
}
