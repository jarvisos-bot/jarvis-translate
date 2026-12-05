package com.jarvis.translate

import android.app.Instrumentation
import android.os.Build
import org.json.JSONObject

/** Verify JNI loading and the pinned module on the isolated QA package only. */
internal object NativeProbeAcceptance {
    fun run(test:Instrumentation,report:JSONObject){
        check(BuildConfig.ACCEPTANCE_TEST&&BuildConfig.NATIVE_PROBE&&test.targetContext.packageName.endsWith(".acceptance"))
        val wrapper=Class.forName("probe.Probe",true,test.targetContext.classLoader)
        val info=wrapper.getMethod("buildInfo").invoke(null) as String
        check(wrapper.getMethod("contract").invoke(null)==true)
        val expectedArch=when(Build.SUPPORTED_ABIS.first()){ "arm64-v8a" -> "arm64"; "x86_64" -> "amd64"; else -> error("Unexpected ABI") }
        check(info=="android/$expectedArch go1.27.4 v0.0.0-20261202155347-f9f3b1a41006"){"Unexpected native library version or target: $info"}
        val exported=wrapper.methods.filter{it.declaringClass==wrapper}.map{it.name}.toSet()
        check(exported==setOf("touch","buildInfo","contract")){"Unexpected exported native operation"}
        report.put("native_probe",JSONObject().put("jni_loaded",true).put("module",info).put("configuration_contract",true).put("no_connection_api",true).put("live_access",false))
    }
}
