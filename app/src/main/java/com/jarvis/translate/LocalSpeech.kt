package com.jarvis.translate

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.os.SystemClock
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineWhisperModelConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import java.nio.ByteOrder
import java.security.MessageDigest

/** Multilingual Whisper Base INT8, downloaded explicitly. No server inference and no microphone access. */
internal object LocalSpeech {
    private const val base="https://huggingface.co/csukuangfj/sherpa-onnx-whisper-base/resolve/bb53ee204431c90d314c1cc08d28d23e5b7927cc/"
    private data class Asset(val name:String,val bytes:Long,val sha:String)
    private val assets=listOf(
        Asset("base-encoder.int8.onnx",29120534,"0b8fb1304b6109976038efff5ace81720e00386f3ff6b54ee8c75291ca0a1e11"),
        Asset("base-decoder.int8.onnx",130672026,"9759d217388a01b3a4c7c15533201067b48ae819c4daafc8624e64b9409dc02d"),
        Asset("base-tokens.txt",816730,"b34b360dbb493e781e479794586d661700670d65564001f23024971d1f2fa126")
    )
    val bytes=assets.sumOf{it.bytes}
    private val lock=Mutex()
    private fun dir(c:Context)=File(c.filesDir,"models/whisper-base-int8-v1")
    private fun sha(f:File):String {val md=MessageDigest.getInstance("SHA-256");f.inputStream().use{input->val b=ByteArray(65536);while(true){val n=input.read(b);if(n<0)break;md.update(b,0,n)}};return md.digest().joinToString(""){"%02x".format(it.toInt() and 255)}}
    private fun valid(f:File,a:Asset)=f.isFile&&f.length()==a.bytes&&sha(f)==a.sha
    private fun installed(c:Context)=assets.all{valid(File(dir(c),it.name),it)}
    suspend fun ready(c:Context)=withContext(Dispatchers.IO){lock.withLock{installed(c)}}
    suspend fun remove(c:Context)=withContext(Dispatchers.IO){lock.withLock{for(a in assets){File(dir(c),a.name).delete();File(dir(c),a.name+".part").delete()}}}
    suspend fun download(c:Context,progress:(Int)->Unit)=withContext(Dispatchers.IO){lock.withLock{
        val d=dir(c);d.mkdirs();check(d.usableSpace>=bytes+16*1024*1024){"Insufficient storage"};var total=0L
        for(a in assets){currentCoroutineContext().ensureActive();val final=File(d,a.name);if(valid(final,a)){total+=a.bytes;progress((total*100/bytes).toInt());continue}
            val part=File(d,a.name+".part");part.delete();var url=URL(base+a.name);var conn:HttpsURLConnection?=null
            try {
                repeat(8){if(conn==null){check(url.protocol=="https");val request=url.openConnection() as HttpsURLConnection;request.connectTimeout=15000;request.readTimeout=20000;request.instanceFollowRedirects=false;val status=request.responseCode;if(status in 300..399){val location=request.getHeaderField("Location")?:error("Invalid redirect");url=URL(url,location);request.disconnect()}else if(status==200){conn=request}else{request.disconnect();error("Model download HTTP $status")}}}
                val request=conn?:error("Too many redirects");var count=0L;val md=MessageDigest.getInstance("SHA-256")
                request.inputStream.use{input->part.outputStream().use{out->val buffer=ByteArray(65536);while(true){currentCoroutineContext().ensureActive();val n=input.read(buffer);if(n<0)break;count+=n;check(count<=a.bytes){"Unexpected model size"};md.update(buffer,0,n);out.write(buffer,0,n);progress(((total+count)*100/bytes).toInt())};out.fd.sync()}}
                check(count==a.bytes&&md.digest().joinToString(""){"%02x".format(it.toInt() and 255)}==a.sha){"Model integrity check failed"};check(part.renameTo(final)){"Cannot install verified model"};total+=a.bytes
            } finally {conn?.disconnect();part.delete()}
        };check(installed(c));progress(100)
    }}
    data class Result(val original:String,val english:String,val language:String,val modelLoadMs:Long,val totalMs:Long)
    private data class Samples(val data:FloatArray,val rate:Int)
    /** Decode bounded local audio via platform codecs, including Ogg Opus on supported phones. */
    private fun decodeAudio(file:File):Samples {
        require(file.isFile&&file.length() in 1..(25L*1024*1024));val ex=MediaExtractor();var codec:MediaCodec?=null
        try {
            ex.setDataSource(file.absolutePath);val index=(0 until ex.trackCount).firstOrNull{ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/")==true}?:error("No audio track")
            val format=ex.getTrackFormat(index);val mime=format.getString(MediaFormat.KEY_MIME)?:error("Unsupported audio");if(format.containsKey(MediaFormat.KEY_DURATION))require(format.getLong(MediaFormat.KEY_DURATION)<=60_000_000L){"Local test supports up to 60 seconds"}
            ex.selectTrack(index);val mc=MediaCodec.createDecoderByType(mime);codec=mc;mc.configure(format,null,null,0);mc.start();var rate=format.getInteger(MediaFormat.KEY_SAMPLE_RATE);var channels=format.getInteger(MediaFormat.KEY_CHANNEL_COUNT);var encoding=2;var ended=false;var inputDone=false;val info=MediaCodec.BufferInfo();val samples=ArrayList<FloatArray>();var count=0;val deadline=SystemClock.elapsedRealtime()+30_000
            while(!ended){check(SystemClock.elapsedRealtime()<deadline){"Audio decoder timeout"};if(!inputDone){val i=mc.dequeueInputBuffer(5000);if(i>=0){val b=mc.getInputBuffer(i)?:error("Missing decoder buffer");b.clear();val n=ex.readSampleData(b,0);if(n<0){mc.queueInputBuffer(i,0,0,0,MediaCodec.BUFFER_FLAG_END_OF_STREAM);inputDone=true}else{mc.queueInputBuffer(i,0,n,ex.sampleTime,0);ex.advance()}}};val i=mc.dequeueOutputBuffer(info,5000);if(i==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED){val out=mc.outputFormat;rate=out.getInteger(MediaFormat.KEY_SAMPLE_RATE);channels=out.getInteger(MediaFormat.KEY_CHANNEL_COUNT);encoding=if(out.containsKey(MediaFormat.KEY_PCM_ENCODING))out.getInteger(MediaFormat.KEY_PCM_ENCODING) else 2;require(rate in 8000..48000&&channels in 1..2&&encoding in listOf(2,4)){"Unsupported PCM format"}}else if(i>=0){try{if(info.size>0){require(rate in 8000..48000&&channels in 1..2);val buf=mc.getOutputBuffer(i)?:error("Missing audio data");buf.position(info.offset);buf.limit(info.offset+info.size);buf.order(ByteOrder.LITTLE_ENDIAN);val frames=info.size/(channels*if(encoding==4)4 else 2);require(count+frames<=rate*60){"Local test supports up to 60 seconds"};val block=FloatArray(frames);for(f in 0 until frames){var sum=0f;repeat(channels){sum+=if(encoding==4)buf.float.coerceIn(-1f,1f) else buf.short/32768f};block[f]=sum/channels};samples.add(block);count+=frames}}finally{mc.releaseOutputBuffer(i,false)};ended=(info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM)!=0}}
            require(count>0){"Empty audio"};val out=FloatArray(count);var at=0;for(block in samples){block.copyInto(out,at);at+=block.size};return Samples(out,rate)
        }finally{try{codec?.stop()}catch(_:Exception){};codec?.release();ex.release()}
    }
    suspend fun transcribe(c:Context,file:File,languageHint:String=""):Result=withContext(Dispatchers.IO){lock.withLock{
        require(installed(c)){"Download the speech model first"};require(languageHint in listOf("","es","en"));val start=SystemClock.elapsedRealtime();val audio=decodeAudio(file);val d=dir(c);var modelLoad=0L
        fun run(task:String,hint:String):Pair<String,String>{
            val loading=SystemClock.elapsedRealtime();val cfg=OfflineRecognizerConfig(featConfig=FeatureConfig(sampleRate=16000,featureDim=80),modelConfig=OfflineModelConfig(whisper=OfflineWhisperModelConfig(encoder=File(d,assets[0].name).absolutePath,decoder=File(d,assets[1].name).absolutePath,language=hint,task=task),tokens=File(d,assets[2].name).absolutePath,numThreads=3,debug=false,provider="cpu",modelType="whisper"));val recognizer=OfflineRecognizer(config=cfg);modelLoad+=SystemClock.elapsedRealtime()-loading
            try{val stream=recognizer.createStream();try{if(hint.isEmpty())stream.setOption("language_candidates","es,en");stream.acceptWaveform(audio.data,audio.rate);recognizer.decode(stream);val result=recognizer.getResult(stream);return result.text.trim() to result.lang.removePrefix("<|").removeSuffix("|>")}finally{stream.release()}}finally{recognizer.release()}
        }
        val (original,lang)=run("transcribe",languageHint);check(original.isNotBlank()){ "No speech detected" };currentCoroutineContext().ensureActive();val actual=lang.takeIf{it in listOf("es","en")}?:languageHint.takeIf{it.isNotEmpty()}?:LocalText.identify(original)
        val english=when(actual){"en"->original;"es"->if(LocalText.spanishReady())LocalText.translate(original,"es").english else run("translate","es").first;else->""};Result(original,english,actual,modelLoad,SystemClock.elapsedRealtime()-start)
    }}
}
