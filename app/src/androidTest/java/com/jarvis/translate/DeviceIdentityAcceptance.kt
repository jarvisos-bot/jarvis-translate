package com.jarvis.translate

import android.app.Instrumentation
import android.util.Base64
import org.json.JSONObject
import java.security.KeyFactory
import java.security.SecureRandom
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.UUID

/** Prove possession of a real Android Keystore key, without issuing any live credential. */
internal object DeviceIdentityAcceptance {
    fun run(test:Instrumentation,report:JSONObject){
        val c=test.targetContext
        require(c.packageName.endsWith(".acceptance")&&!PrivateApi.configured())
        val id=DeviceIdentity.load(c);val second=DeviceIdentity.load(c)
        check(id.installationId==second.installationId&&id.publicDer.contentEquals(second.publicDer))
        check(UUID.fromString(id.installationId).version()==4)
        val request=UUID.randomUUID().toString();val challenge=Base64.encodeToString(ByteArray(32).also{SecureRandom().nextBytes(it)},Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
        val register=id.sign("register",request,challenge);val claim=id.sign("claim",request,challenge)
        val key=KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(id.publicDer))
        fun verify(purpose:String,sig:ByteArray):Boolean=Signature.getInstance("SHA256withECDSA").run{initVerify(key);update(DeviceIdentity.proofBytes(purpose,request,id.installationId,id.fingerprint,challenge));verify(sig)}
        check(verify("register",register)&&verify("claim",claim)&&!verify("claim",register))
        report.put("device_identity",JSONObject().put("android_keystore_signing",true).put("stable_installation",true).put("purpose_binding",true).put("live_access",false))
    }
}
