package com.jarvis.translate

import android.app.*
import android.content.*
import android.os.Build
import android.Manifest
import android.content.pm.PackageManager
import androidx.work.*
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

internal object BackgroundUpdates {
    const val name="translation-batched-sync"
    private const val initial="translation-initial-sync"
    private fun constraints()=Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).setRequiresBatteryNotLow(true).build()
    fun enable(c:Context) {
        val request=PeriodicWorkRequestBuilder<UpdateWorker>(30,TimeUnit.MINUTES,10,TimeUnit.MINUTES).setConstraints(constraints()).setBackoffCriteria(BackoffPolicy.EXPONENTIAL,30,TimeUnit.MINUTES).build()
        WorkManager.getInstance(c).enqueueUniquePeriodicWork(name,ExistingPeriodicWorkPolicy.KEEP,request)
    }
    fun syncNow(c:Context){val request=OneTimeWorkRequestBuilder<UpdateWorker>().setConstraints(constraints()).setBackoffCriteria(BackoffPolicy.EXPONENTIAL,30,TimeUnit.SECONDS).build();WorkManager.getInstance(c).enqueueUniqueWork(initial,ExistingWorkPolicy.KEEP,request)}
    fun disable(c:Context) { WorkManager.getInstance(c).cancelUniqueWork(name);WorkManager.getInstance(c).cancelUniqueWork(initial); c.getSystemService(NotificationManager::class.java).cancel(10);c.getSharedPreferences("updates",Context.MODE_PRIVATE).edit().clear().apply() }
    fun notificationOptIn(c:Context):Boolean {
        val cls=MainActivity::class.java.name;val name=if(cls.startsWith(c.packageName+"."))cls.removePrefix(c.packageName+".") else cls
        return c.getSharedPreferences(name,Context.MODE_PRIVATE).getBoolean("notifications",false)
    }
    private val idPattern=Regex("[a-f0-9]{32}")
    private fun groups(j:JSONObject):List<ArrivalPolicy.Group>{
        val a=j.optJSONArray("arrivals")?:return emptyList();val result=mutableListOf<ArrivalPolicy.Group>()
        for(i in 0 until minOf(a.length(),100)){val g=a.optJSONObject(i)?:continue;val id=g.optString("group_id");if(!id.matches(idPattern))continue;val ids=g.optJSONArray("ids")?:continue;val values=mutableListOf<String>();for(k in 0 until minOf(ids.length(),100)){val m=ids.optString(k);if(m.matches(idPattern))values.add(m)};result.add(ArrivalPolicy.Group(id,g.optBoolean("is_mock"),values))};return result
    }
    @Synchronized fun observe(c:Context,j:JSONObject,token:String,baseline:Boolean=false){
        if(SessionStore.get(c)!=token||!j.has("arrivals"))return
        val p=c.getSharedPreferences("updates",Context.MODE_PRIVATE);val old=try{JSONObject(p.getString("seen","{}")?:"{}")}catch(_:Exception){JSONObject()};val previous=mutableMapOf<String,List<String>>()
        if(!baseline){val it=old.keys();while(it.hasNext()&&previous.size<100){val k=it.next();val a=old.optJSONArray(k)?:continue;previous[k]=(0 until minOf(a.length(),300)).map{a.optString(it)}}}
        val hidden=c.getSharedPreferences("preview_settings",Context.MODE_PRIVATE).getBoolean("mock_hidden",false);val decision=ArrivalPolicy.evaluate(previous,groups(j),hidden)
        if(SessionStore.get(c)!=token)return;val seen=JSONObject();for((id,ids) in decision.seen)seen.put(id,JSONArray(ids));p.edit().putString("seen",seen.toString()).commit()
        if(decision.notify&&!baseline&&notificationOptIn(c)){
            if(Build.VERSION.SDK_INT>=33 && c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)return
            val nm=c.getSystemService(NotificationManager::class.java);nm.createNotificationChannel(NotificationChannel("updates","New messages",NotificationManager.IMPORTANCE_DEFAULT));val intent=PendingIntent.getActivity(c,0,Intent(c,MainActivity::class.java),PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            nm.notify(10,Notification.Builder(c,"updates").setSmallIcon(R.drawable.ic_app).setContentTitle("Jarvis Translate").setContentText("New messages available").setVisibility(Notification.VISIBILITY_PRIVATE).setContentIntent(intent).setAutoCancel(true).build())
        }
    }
}
class UpdateWorker(c:Context,p:WorkerParameters):Worker(c,p) {
    override fun doWork():Result {
        val c=applicationContext; if(!BackgroundUpdates.notificationOptIn(c))return Result.success(); val token=SessionStore.get(c)?:return Result.success()
        if(Build.VERSION.SDK_INT>=33 && c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED) return Result.success()
        return try {val j=PrivateApi.get("/v1/updates",token);BackgroundUpdates.observe(c,j,token);Result.success()}
        catch(_:PrivateApi.Denied){ if(SessionStore.get(c)==token){SessionStore.clear(c);BackgroundUpdates.disable(c)};Result.success() } catch(_:Exception){Result.retry()}
    }
}
