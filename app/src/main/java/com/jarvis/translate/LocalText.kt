package com.jarvis.translate

import android.content.Context
import com.google.android.gms.tasks.Task
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.TranslateRemoteModel
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** No implicit downloads and no network translation. Only downloaded language packs. */
internal object LocalText {
    data class Result(val language:String,val english:String)
    private suspend fun <T> Task<T>.awaitLocal():T=suspendCancellableCoroutine{c->addOnCompleteListener{t->if(c.isActive){if(t.isSuccessful)c.resume(t.result)else c.resumeWithException(t.exception?:IllegalStateException("Local model failed"))}}}
    suspend fun spanishReady():Boolean=RemoteModelManager.getInstance().isModelDownloaded(TranslateRemoteModel.Builder(TranslateLanguage.SPANISH).build()).awaitLocal()
    suspend fun identify(text:String):String{require(text.isNotBlank()&&text.length<=12000);val model=LanguageIdentification.getClient();return try{model.identifyLanguage(text).awaitLocal()}finally{model.close()}}
    suspend fun translate(text:String,hint:String=""):Result{
        require(text.isNotBlank()&&text.length<=12000){"Empty or oversized message"};val language=if(hint in listOf("es","en"))hint else identify(text)
        if(language=="en")return Result("en",text)
        require(language=="es"){"Unable to identify English or Spanish reliably"};check(spanishReady()){ "Download the Spanish translation model in Models first" }
        val client=Translation.getClient(TranslatorOptions.Builder().setSourceLanguage(TranslateLanguage.SPANISH).setTargetLanguage(TranslateLanguage.ENGLISH).build())
        return try{val english=client.translate(text).awaitLocal();check(english.isNotBlank());Result("es",english)}finally{client.close()}
    }
}
