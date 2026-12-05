package com.jarvis.translate

/** Fixed vocabulary, bounded values, no raw errors, credentials or request inputs. */
internal class LinkDiagnostics(private val sink:(String)->Unit={}) {
    private val nativeStages=setOf("attempt_started","storage_ready","client_initialised","channel_ready","socket_connect_returned","code_request_started","code_ready","handshake_observed","local_disconnect_started","cleanup_complete","cancel_requested","terminal")
    private val states=setOf("idle","connecting","code_ready","cancelling","expired","cancelled","interrupted","start_failed","initialisation_failed","storage_failed","connection_failed","request_failed","invalid_response_format","handshake_observed_connection_unverified","linked_test_complete","server_rejected","rate_limited","client_outdated","server_unavailable","server_error","dns_failed","certificate_failed","network_timeout","pairing_failed","unexpected_state","closed","link_failed","additional_verification_required")
    private val lifecycle=setOf("screen_attached","configuration_detach","screen_exit","restored_after_process_loss")
    fun native(stage:String,elapsedMs:Long){if(stage in nativeStages&&elapsedMs in 0..180000)sink("native stage=$stage elapsed_ms=$elapsedMs")}
    fun state(state:String){sink("state="+if(state in states)state else "unknown")}
    fun lifecycle(event:String){if(event in lifecycle)sink("ui event=$event")}
}
