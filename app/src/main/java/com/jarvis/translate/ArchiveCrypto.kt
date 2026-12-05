package com.jarvis.translate

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Encrypt local content with non-exportable Android Keystore keys. No plaintext fallback. */
internal class ArchiveCrypto(private val namespace:String){
    init{require(namespace.matches(Regex("[a-z0-9_]{1,40}")))}
    private fun loadKey(suffix:String,algorithm:String,purposes:Int):SecretKey=synchronized(lock){
        val alias="jarvis_local_archive_${namespace}_$suffix";val ks=KeyStore.getInstance("AndroidKeyStore").apply{load(null)}
        (ks.getKey(alias,null) as? SecretKey)?:KeyGenerator.getInstance(algorithm,"AndroidKeyStore").apply{
            val b=KeyGenParameterSpec.Builder(alias,purposes)
            if(algorithm==KeyProperties.KEY_ALGORITHM_AES)b.setKeySize(256).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            else b.setDigests(KeyProperties.DIGEST_SHA256)
            init(b.build())
        }.generateKey()
    }
    private val aes by lazy {loadKey("aes",KeyProperties.KEY_ALGORITHM_AES,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)}
    private val index by lazy {loadKey("index",KeyProperties.KEY_ALGORITHM_HMAC_SHA256,KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY)}
    fun id(value:String):String=Mac.getInstance("HmacSHA256").apply{init(index)}.doFinal(value.toByteArray(Charsets.UTF_8)).joinToString(""){(it.toInt() and 255).toString(16).padStart(2,'0')}
    fun encrypt(text:String,aad:String):ByteArray=Cipher.getInstance("AES/GCM/NoPadding").run{init(Cipher.ENCRYPT_MODE,aes);updateAAD(aad.toByteArray(Charsets.UTF_8));check(iv.size==12);iv+doFinal(text.toByteArray(Charsets.UTF_8))}
    fun decrypt(bytes:ByteArray,aad:String):String=Cipher.getInstance("AES/GCM/NoPadding").run{require(bytes.size>=28);init(Cipher.DECRYPT_MODE,aes,GCMParameterSpec(128,bytes.copyOfRange(0,12)));updateAAD(aad.toByteArray(Charsets.UTF_8));String(doFinal(bytes.copyOfRange(12,bytes.size)),Charsets.UTF_8)}
    companion object {private val lock=Any()}
}
