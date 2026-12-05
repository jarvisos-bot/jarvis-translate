package com.jarvis.translate

/** An unconfigured build must not offer a working connection or self-authorise. */
internal class ServerSignInOptions(apiConfigured:Boolean,authConfigured:Boolean){
    val apiKey=apiConfigured
    val google=apiConfigured&&authConfigured
}

/** Validate both existing scoped endpoints before the caller persists a session. No credential issuance. */
internal object ScopedSignIn {
    fun <T> verify(candidate:String,validateGroups:()->Unit,validateUpdates:()->T):T {
        require(candidate.isNotBlank())
        validateGroups()
        return validateUpdates()
    }
}
