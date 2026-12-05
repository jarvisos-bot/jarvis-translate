package com.jarvis.translate

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.util.UUID

/** Installation identity and proof; the UUID alone grants no access. */
internal class DeviceIdentity private constructor(val installationId:String,val publicDer:ByteArray,private val privateKey:PrivateKey) {
    val fingerprint:String=MessageDigest.getInstance("SHA-256").digest(publicDer).joinToString(""){(it.toInt() and 255).toString(16).padStart(2,'0')}
    fun sign(purpose:String,requestId:String,challenge:String):ByteArray {
        require(purpose in listOf("register","claim"))
        require(UUID.fromString(requestId).toString()==requestId)
        require(challenge.matches(Regex("[A-Za-z0-9_-]{43}")))
        return Signature.getInstance("SHA256withECDSA").apply{initSign(privateKey);update(proofBytes(purpose,requestId,installationId,fingerprint,challenge))}.sign()
    }
    companion object {
        private const val alias="jarvis_translate_device_proof_v1"
        internal fun proofBytes(purpose:String,requestId:String,installationId:String,fingerprint:String,challenge:String):ByteArray=
            listOf("jarvis-translate-device-v1",purpose,requestId,installationId,fingerprint,challenge).joinToString("\n").toByteArray(Charsets.US_ASCII)
        @Synchronized fun load(c:Context):DeviceIdentity{
            val prefs=c.getSharedPreferences("device_identity_v1",Context.MODE_PRIVATE)
            val ks=KeyStore.getInstance("AndroidKeyStore").apply{load(null)}
            var entry=ks.getEntry(alias,null) as? KeyStore.PrivateKeyEntry
            val newlyGenerated=entry==null
            if(entry==null){
                KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC,"AndroidKeyStore").apply{initialize(KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY).setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1")).setDigests(KeyProperties.DIGEST_SHA256).build())}.generateKeyPair()
                entry=ks.getEntry(alias,null) as? KeyStore.PrivateKeyEntry ?: error("Device identity unavailable")
            }
            val existing=prefs.getString("installation_id",null)
            val id=if(newlyGenerated||existing==null)UUID.randomUUID().toString().also{check(prefs.edit().putString("installation_id",it).commit())}else existing
            return DeviceIdentity(id,entry.certificate.publicKey.encoded,entry.privateKey)
        }
    }
}
