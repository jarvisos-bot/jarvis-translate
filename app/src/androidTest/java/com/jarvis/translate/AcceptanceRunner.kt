package com.jarvis.translate

import android.app.Activity
import android.app.Instrumentation
import android.os.Bundle
import android.os.SystemClock
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

/** Explicit, synthetic-only device acceptance test. Never reads a production session. */
class AcceptanceRunner:Instrumentation(){
    private var args=Bundle()
    override fun onCreate(arguments:Bundle?){super.onCreate(arguments);args=arguments?:Bundle();start()}
    override fun onStart(){
        val report=JSONObject();val result=Bundle()
        try{
            require(targetContext.packageName.endsWith(".acceptance")){"Run only in isolated acceptance package"}
            require(!PrivateApi.configured()){ "Acceptance package must not connect to a real gateway" }
            require(args.getString("download_models")=="yes"){"Explicit model-download consent required"}
            val c=targetContext;val connectivity=c.getSystemService(android.net.ConnectivityManager::class.java);require(connectivity!=null&&!connectivity.isActiveNetworkMetered){"An unmetered network is required"}
            val opts=TranslatorOptions.Builder().setSourceLanguage(TranslateLanguage.SPANISH).setTargetLanguage(TranslateLanguage.ENGLISH).build();val client=Translation.getClient(opts)
            try{Tasks.await(client.downloadModelIfNeeded(DownloadConditions.Builder().requireWifi().build()),5,TimeUnit.MINUTES)}finally{client.close()}
            runBlocking{
                val start=SystemClock.elapsedRealtime();val translation=LocalText.translate("Mañana abrimos a las ocho.");check(translation.language=="es"&&translation.english.contains("tomorrow",true)&&Regex("(?i)\\b(eight|8)\\b").containsMatchIn(translation.english));report.put("text_translation",JSONObject().put("english",translation.english).put("elapsed_ms",SystemClock.elapsedRealtime()-start))
                LocalSpeech.download(c){};check(LocalSpeech.ready(c))
                for(lang in listOf("es","en")){
                    val res=c.resources.getIdentifier("mock_$lang","raw",c.packageName);check(res!=0);val file=File.createTempFile("acceptance-",".wav",c.cacheDir)
                    try{c.resources.openRawResource(res).use{input->file.outputStream().use{out->input.copyTo(out)}};val r=LocalSpeech.transcribe(c,file);report.put("speech_$lang",JSONObject().put("original",r.original).put("english",r.english).put("language",r.language).put("elapsed_ms",r.totalMs).put("model_load_ms",r.modelLoadMs));check(r.language==lang&&r.original.isNotBlank()&&r.english.contains("tomorrow",true));if(lang=="es"){check(r.original.contains("mañana",true)&&Regex("(?i)\\b(eight|8)\\b").containsMatchIn(r.english))}else check(r.original==r.english)}finally{file.delete()}
                }
            }
            result.putString("status","PASS");result.putString("report",report.toString());finish(Activity.RESULT_OK,result)
        }catch(t:Throwable){result.putString("status","FAIL");result.putString("error",t.javaClass.simpleName+": "+(t.message?:""));result.putString("report",report.toString());finish(Activity.RESULT_CANCELED,result)}
    }
}
