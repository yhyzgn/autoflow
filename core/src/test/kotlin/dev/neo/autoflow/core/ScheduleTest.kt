package dev.neo.autoflow.core

import java.time.Instant
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertFailsWith

class ScheduleTest {
    private val utc = ZoneId.of("UTC")

    @Test fun `daily schedules skip already elapsed time and excluded weekends`() {
        val trigger = Trigger.Daily(9, 0, (1..5).toSet())
        assertEquals(Instant.parse("2026-11-30T09:00:00Z"), trigger.nextAfter(Instant.parse("2026-11-27T09:00:00Z"), utc))
    }

    @Test fun `same day before the configured minute is retained`() {
        assertEquals(Instant.parse("2026-11-30T09:00:00Z"), Trigger.Daily().nextAfter(Instant.parse("2026-11-30T08:59:59Z"), utc))
    }

    @Test fun `DST gaps advance to the first valid local offset without a missing day`() {
        assertEquals(Instant.parse("2026-03-08T07:30:00Z"), Trigger.Daily(2, 30).nextAfter(Instant.parse("2026-03-08T05:00:00Z"), ZoneId.of("America/New_York")))
    }

    @Test fun `fall back does not execute the same daily occurrence twice`() {
        val trigger = Trigger.Daily(1, 30)
        assertEquals(Instant.parse("2026-11-02T06:30:00Z"), trigger.nextAfter(Instant.parse("2026-11-01T05:30:00Z"), ZoneId.of("America/New_York")))
    }

    @Test fun `intervals remain anchored rather than drifting after late delivery`() {
        val anchor = Instant.parse("2026-11-30T08:00:00Z")
        val trigger = Trigger.Interval(30, anchor.toEpochMilli())
        assertEquals(Instant.parse("2026-11-30T09:30:00Z"), trigger.nextAfter(Instant.parse("2026-11-30T09:06:00Z"), utc))
        assertEquals(anchor, trigger.nextAfter(anchor.minusSeconds(1), utc))
    }

    @Test fun `expired one shot and non temporal triggers never receive future alarms`() {
        val now = Instant.parse("2026-11-30T09:00:00Z")
        assertNull(Trigger.Once(now.toEpochMilli()).nextAfter(now, utc))
        assertNull(Trigger.Manual.nextAfter(now, utc))
        EventKind.entries.forEach { assertNull(Trigger.DeviceEvent(it).nextAfter(now, utc)) }
    }

    @Test fun `invalid interval rejected before division or overflow`() {
        assertFailsWith<IllegalArgumentException> { Trigger.Interval(0).nextAfter(Instant.EPOCH) }
        assertFailsWith<IllegalArgumentException> { Trigger.Interval(Long.MAX_VALUE).nextAfter(Instant.EPOCH) }
    }
}
