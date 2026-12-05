package com.jarvis.translate

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager

internal object DevicePower {
    fun state(c:Context):PowerPolicy.State{
        val p=c.getSystemService(PowerManager::class.java)
        val b=c.getSystemService(BatteryManager::class.java)
        val n=c.getSystemService(ConnectivityManager::class.java)
        val caps=n?.activeNetwork?.let{n.getNetworkCapabilities(it)}
        return PowerPolicy.State(b?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?:-1,p?.isPowerSaveMode!=false,Build.VERSION.SDK_INT>=29&&(p?.currentThermalStatus?:PowerManager.THERMAL_STATUS_SEVERE)>=PowerManager.THERMAL_STATUS_SEVERE,caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)==true,p?.isInteractive==true)
    }
}
