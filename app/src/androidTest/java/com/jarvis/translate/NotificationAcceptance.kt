package com.jarvis.translate

import android.Manifest
import android.app.Instrumentation
import android.app.NotificationManager
import android.os.Build
import android.os.SystemClock
import org.json.JSONObject

/** Exercises real Android notification delivery using mock arrival metadata only. */
internal object NotificationAcceptance {
    fun run(test:Instrumentation,report:JSONObject){
        val c=test.targetContext
        require(c.packageName.endsWith(".acceptance")&&BuildConfig.ACCEPTANCE_TEST)
        if(Build.VERSION.SDK_INT>=33)test.uiAutomation.grantRuntimePermission(c.packageName,Manifest.permission.POST_NOTIFICATIONS)
        val nm=c.getSystemService(NotificationManager::class.java)
        fun active()=nm.activeNotifications.firstOrNull{it.id==NotificationDelivery.ID}
        fun waitUntil(p:()->Boolean){val end=SystemClock.elapsedRealtime()+3000;while(!p()&&SystemClock.elapsedRealtime()<end)SystemClock.sleep(50);check(p()){ "Android notification state did not match" }}
        val baseline=false;val fresh=true;val repeat=false;val hidden=false
        nm.cancel(NotificationDelivery.ID)
        try{
            waitUntil{active()==null};check(NotificationDelivery.allowed(c))
            check(!NotificationDelivery.post(c,baseline,true));check(!NotificationDelivery.post(c,hidden,true));check(!NotificationDelivery.post(c,fresh,false));check(active()==null)
            check(NotificationDelivery.post(c,fresh,true));waitUntil{active()!=null}
            val notice=checkNotNull(active()).notification
            check(notice.extras.getCharSequence("android.text").toString()=="New messages available")
            check(notice.visibility==android.app.Notification.VISIBILITY_PRIVATE)
            check(notice.contentIntent!=null)
            nm.cancel(NotificationDelivery.ID);waitUntil{active()==null};check(!NotificationDelivery.post(c,repeat,true));check(active()==null)
            val p=DevicePower.state(c)
            report.put("notification",JSONObject().put("mock_posted",true).put("generic_private_content",true).put("baseline_hidden_optout_suppressed",true).put("duplicate_suppressed",true).put("android_permission",true).put("device_battery",p.battery).put("device_saver",p.saver).put("device_thermal_severe",p.severeHeat).put("battery_exemption",c.getSystemService(android.os.PowerManager::class.java).isIgnoringBatteryOptimizations(c.packageName)))
        }finally{nm.cancel(NotificationDelivery.ID)}
    }
}
