package dev.neo.autoflow.core

import java.time.Instant
import java.time.ZoneId

fun Trigger.nextAfter(now: Instant, zone: ZoneId = ZoneId.systemDefault()): Instant? = when (this) {
    Trigger.Manual, is Trigger.DeviceEvent -> null
    is Trigger.Once -> Instant.ofEpochMilli(atEpochMillis).takeIf { it > now }
    is Trigger.Interval -> {
        require(minutes in 15..525600) { "重复间隔须为 15 分钟到 365 天" }
        val interval = Math.multiplyExact(minutes, 60_000L)
        val elapsed = now.toEpochMilli() - anchorEpochMillis
        val slots = if (elapsed < 0) 0 else elapsed / interval + 1
        Instant.ofEpochMilli(Math.addExact(anchorEpochMillis, Math.multiplyExact(slots, interval)))
    }
    is Trigger.Daily -> {
        require(hour in 0..23 && minute in 0..59 && second in 0..59 && days.isNotEmpty() && days.all { it in 1..7 })
        val today = now.atZone(zone).toLocalDate()
        (0L..7L).asSequence()
            .map { today.plusDays(it) }
            .filter { it.dayOfWeek.value in days }
            .map { it.atTime(hour, minute, second).atZone(zone).toInstant() }
            .firstOrNull { it > now }
    }
}
