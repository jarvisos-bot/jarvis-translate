package com.jarvis.translate
import org.junit.Assert.*
import org.junit.Test
class PowerPolicyTest {
    private val normal=PowerPolicy.State(75,false,false,true,true)
    @Test fun powerLimits(){for(s in listOf(normal.copy(battery=14),normal.copy(battery=-1),normal.copy(saver=true),normal.copy(severeHeat=true),normal.copy(interactive=false))){assertFalse(PowerPolicy.allowInference(s))}}
    @Test fun localLimits(){assertTrue(PowerPolicy.allowInference(normal.copy(connected=false)));assertTrue(PowerPolicy.allowInference(normal.copy(battery=15)));assertFalse(PowerPolicy.allowInference(normal.copy(battery=101)))}
}
