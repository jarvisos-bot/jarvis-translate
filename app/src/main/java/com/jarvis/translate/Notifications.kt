package com.jarvis.translate

import android.app.*
import android.content.*
import android.os.Build
import android.Manifest
import android.content.pm.PackageManager

internal object NotificationDelivery {
    const val ID=10
    const val CHANNEL="updates"
    fun allowed(c:Context):Boolean{
        if(Build.VERSION.SDK_INT>=33&&c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)return false
        val nm=c.getSystemService(NotificationManager::class.java)
        return nm.areNotificationsEnabled()&&nm.getNotificationChannel(CHANNEL)?.importance!=NotificationManager.IMPORTANCE_NONE
    }
    fun post(c:Context,newArrival:Boolean,optedIn:Boolean):Boolean{
        if(!newArrival||!optedIn||!allowed(c))return false
        val nm=c.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL,"New messages",NotificationManager.IMPORTANCE_DEFAULT))
        if(!allowed(c))return false
        val intent=PendingIntent.getActivity(c,0,Intent(c,MainActivity::class.java),PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        nm.notify(ID,Notification.Builder(c,CHANNEL).setSmallIcon(R.drawable.ic_app).setContentTitle("Jarvis Translate").setContentText("New messages available").setVisibility(Notification.VISIBILITY_PRIVATE).setContentIntent(intent).setAutoCancel(true).build());return true
    }
}
