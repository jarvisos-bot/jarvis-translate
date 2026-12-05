package com.jarvis.translate
import org.junit.Assert.*
import org.junit.Test
class PowerPolicyTest {
    private val normal=PowerPolicy.State(75,false,false,true,true)
    @Test fun adaptivePoll(){assertEquals(3000L,PowerPolicy.pollDelayMs(normal,0,0));assertEquals(10000L,PowerPolicy.pollDelayMs(normal,20,0))}
    @Test fun powerLimits(){for(s in listOf(normal.copy(battery=14),normal.copy(battery=-1),normal.copy(saver=true),normal.copy(severeHeat=true),normal.copy(interactive=false))){assertFalse(PowerPolicy.allowInference(s));assertEquals(30000L,PowerPolicy.pollDelayMs(s,0,0))}}
    @Test fun networkBackoff(){assertEquals(30000L,PowerPolicy.pollDelayMs(normal.copy(connected=false),0,0));assertEquals(12000L,PowerPolicy.pollDelayMs(normal,0,1));assertEquals(24000L,PowerPolicy.pollDelayMs(normal,0,2));assertEquals(120000L,PowerPolicy.pollDelayMs(normal,0,100))}
    @Test fun localLimits(){assertTrue(PowerPolicy.allowInference(normal.copy(connected=false)));assertTrue(PowerPolicy.allowInference(normal.copy(battery=15)));assertFalse(PowerPolicy.allowInference(normal.copy(battery=101)))}
}
