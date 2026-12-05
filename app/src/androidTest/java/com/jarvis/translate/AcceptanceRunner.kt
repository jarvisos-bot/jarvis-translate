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
            require(BuildConfig.ACCEPTANCE_TEST)
            if(args.getString("lifecycle_fixture_only")=="yes"){
                LinkLifecycleAcceptance.run(this,report);result.putString("status","PASS");result.putString("report",report.toString());finish(Activity.RESULT_OK,result);return
            }
            if(args.getString("link_test_only")=="yes"){
                LinkTestAcceptance.run(this,report);result.putString("status","PASS");result.putString("report",report.toString());finish(Activity.RESULT_OK,result);return
            }
            if(args.getString("setup_privacy_test")=="yes")SetupPrivacyAcceptance.run(this,report)
            if(args.getString("native_probe_only")=="yes"){
                NativeProbeAcceptance.run(this,report);result.putString("status","PASS");result.putString("report",report.toString());finish(Activity.RESULT_OK,result);return
            }
            if(args.getString("archive_test")=="yes")LocalArchiveAcceptance.run(this,report)
            if(args.getString("group_selector_test")=="yes")GroupSelectorAcceptance.run(this,report)
            if(args.getString("group_selector_only")=="yes"){
                require(args.getString("group_selector_test")=="yes");result.putString("status","PASS");result.putString("report",report.toString());finish(Activity.RESULT_OK,result);return
            }
            if(args.getString("notification_test")=="yes")NotificationAcceptance.run(this,report)
            if(args.getString("notification_only")=="yes"){
                require(args.getString("notification_test")=="yes");result.putString("status","PASS");result.putString("report",report.toString());finish(Activity.RESULT_OK,result);return
            }
            require(args.getString("download_models")=="yes"){"Explicit model-download consent required"}
            val c=targetContext
            MessageUiAcceptance.run(this,report)
            val connectivity=requireNotNull(c.getSystemService(android.net.ConnectivityManager::class.java)){"Connectivity service unavailable"}
            val deadline=SystemClock.elapsedRealtime()+15_000
            var wifi=false;var unmetered=false;var validated=false;var present=false
            do {
                val network=connectivity.activeNetwork;present=network!=null
                val capabilities=network?.let{connectivity.getNetworkCapabilities(it)}
                wifi=capabilities?.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI)==true
                unmetered=capabilities?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_NOT_METERED)==true
                validated=capabilities?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED)==true
                if(wifi&&unmetered&&validated)break
                SystemClock.sleep(250)
            }while(SystemClock.elapsedRealtime()<deadline)
            report.put("network",JSONObject().put("default_present",present).put("wifi",wifi).put("unmetered",unmetered).put("validated",validated).put("legacy_metered",connectivity.isActiveNetworkMetered))
            require(wifi&&unmetered&&validated){"Validated unmetered Wi-Fi is required for model downloads"}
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
