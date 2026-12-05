package com.jarvis.translate
import android.content.Context
import com.jarvis.translate.MessageArchivePolicy.Event
import com.jarvis.translate.MessageArchivePolicy.Result

/** Called only by a verified source adapter; excluded groups and duplicates never notify. */
internal class LocalReceive(private val context:Context,private val archive:LocalArchive){
    fun accept(event:Event,liveArrival:Boolean,notificationsEnabled:Boolean):Result{
        val result=archive.ingest(event)
        if(result==Result.NEW&&liveArrival&&notificationsEnabled)NotificationDelivery.post(context,true,true)
        return result
    }
}
