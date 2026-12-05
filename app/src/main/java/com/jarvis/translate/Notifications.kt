package com.jarvis.translate

import android.app.*
import android.content.*
import android.os.Build
import android.Manifest
import android.content.pm.PackageManager
import androidx.work.*
import java.util.concurrent.TimeUnit

internal object BackgroundUpdates {
    const val name="translation-batched-sync"
    fun enable(c:Context) {
        val constraints=Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).setRequiresBatteryNotLow(true).build()
        val request=PeriodicWorkRequestBuilder<UpdateWorker>(30,TimeUnit.MINUTES,10,TimeUnit.MINUTES).setConstraints(constraints).setBackoffCriteria(BackoffPolicy.EXPONENTIAL,30,TimeUnit.MINUTES).build()
        WorkManager.getInstance(c).enqueueUniquePeriodicWork(name,ExistingPeriodicWorkPolicy.KEEP,request)
    }
    fun disable(c:Context) { WorkManager.getInstance(c).cancelUniqueWork(name); c.getSystemService(NotificationManager::class.java).cancelAll() }
}
class UpdateWorker(c:Context,p:WorkerParameters):Worker(c,p) {
    override fun doWork():Result {
        val c=applicationContext; val token=SessionStore.get(c)?:return Result.success()
        if(Build.VERSION.SDK_INT>=33 && c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED) return Result.success()
        return try {
            // One small authenticated revision request; never downloads messages or audio in background.
            val j=PrivateApi.get("/v1/updates",token); if(SessionStore.get(c)!=token) return Result.success()
            val revision=j.getString("revision"); val p=c.getSharedPreferences("updates",Context.MODE_PRIVATE); val old=p.getString("revision",null)
            if(old!=null && old!=revision && j.optBoolean("has_new_messages")) {
                val nm=c.getSystemService(NotificationManager::class.java)
                nm.createNotificationChannel(NotificationChannel("updates","New messages",NotificationManager.IMPORTANCE_DEFAULT))
                val intent=PendingIntent.getActivity(c,0,Intent(c,MainActivity::class.java),PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                nm.notify(10,Notification.Builder(c,"updates").setSmallIcon(R.drawable.ic_app).setContentTitle("Jarvis Translate").setContentText("New messages available").setVisibility(Notification.VISIBILITY_PRIVATE).setContentIntent(intent).setAutoCancel(true).build())
            }
            p.edit().putString("revision",revision).apply(); Result.success()
        } catch(_:PrivateApi.Denied){ if(SessionStore.get(c)==token) SessionStore.clear(c); Result.success() } catch(_:Exception){Result.retry()}
    }
}
