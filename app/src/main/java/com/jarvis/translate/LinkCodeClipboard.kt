package com.jarvis.translate

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.PersistableBundle

/** Copy only the current eight-character code on a direct user tap. */
internal object LinkCodeClipboard {
    fun value(raw:String?):String?=raw?.takeIf{it.matches(Regex("[1-9A-HJ-NP-TV-Z]{8}"))}
    fun clip(raw:String?):ClipData?=value(raw)?.let{code->ClipData.newPlainText("WhatsApp linking code",code).apply{
        if(Build.VERSION.SDK_INT>=33)description.extras=PersistableBundle().apply{putBoolean(ClipDescription.EXTRA_IS_SENSITIVE,true)}
    }}
    fun copy(context:Context,raw:String?):Boolean{
        val data=clip(raw)?:return false
        val manager=context.getSystemService(ClipboardManager::class.java)?:return false
        manager.setPrimaryClip(data);return true
    }
}
