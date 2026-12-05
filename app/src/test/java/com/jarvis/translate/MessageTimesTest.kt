package com.jarvis.translate

import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test

class MessageTimesTest {
    private fun show(utc:String,zone:String)=MessageTimes.display(Instant.parse(utc).toEpochMilli(),"",ZoneId.of(zone))
    @Test fun mainlandEcuadorShowsOnce(){assertEquals(listOf("2026-12-05 09:40"),show("2026-12-05T14:40:00Z","America/Guayaquil"))}
    @Test fun sameClockInDifferentZoneShowsOnce(){assertEquals(listOf("2026-12-05 09:40"),show("2026-12-05T14:40:00Z","America/New_York"))}
    @Test fun ukWinterShowsBoth(){assertEquals(listOf("Local 2026-12-05 14:40","Ecuador 2026-12-05 09:40"),show("2026-12-05T14:40:00Z","Europe/London"))}
    @Test fun ukSummerUsesDstAndDifferentDates(){assertEquals(listOf("Local 2026-07-02 01:15","Ecuador 2026-07-01 19:15"),show("2026-07-02T00:15:00Z","Europe/London"))}
    @Test fun legacyUtcTimestamp(){assertEquals(listOf("2026-12-05 09:40"),MessageTimes.display(null,"2026-12-05 14:40 UTC",MessageTimes.ECUADOR))}
    @Test fun invalidLegacyDoesNotInventTime(){assertEquals(listOf("09:40"),MessageTimes.display(null,"09:40",MessageTimes.ECUADOR));assertEquals(listOf("Time unavailable"),MessageTimes.display(null,"",MessageTimes.ECUADOR))}
}
