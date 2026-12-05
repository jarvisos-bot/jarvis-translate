package com.jarvis.translate

import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.util.Locale

internal object MessageTimes {
    val ECUADOR:ZoneId=ZoneId.of("America/Guayaquil")
    private val legacy=DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm 'UTC'",Locale.ROOT).withResolverStyle(ResolverStyle.STRICT)
    private val displayFormat=DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm",Locale.ROOT)
    fun display(epochMs:Long?,utcFallback:String,localZone:ZoneId):List<String>{
        val instant=try{if(epochMs!=null)Instant.ofEpochMilli(epochMs)else LocalDateTime.parse(utcFallback,legacy).toInstant(ZoneOffset.UTC)}catch(_:Exception){return listOf(utcFallback.ifBlank{"Time unavailable"})}
        val local=instant.atZone(localZone).toLocalDateTime()
        val ecuador=instant.atZone(ECUADOR).toLocalDateTime()
        val shown=local.format(displayFormat)
        return if(local==ecuador)listOf(shown)else listOf("Local $shown","Ecuador ${ecuador.format(displayFormat)}")
    }
}
