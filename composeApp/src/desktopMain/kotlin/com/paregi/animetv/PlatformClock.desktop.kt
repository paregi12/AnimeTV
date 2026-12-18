package com.paregi.animetv

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale

private class CachedDesktopClock(val locale: Locale, val zoneId: ZoneId) {
    val clockFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("h:mm a", locale)
    val dayFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("MMM d", locale)
    val shortTimeFormat: DateTimeFormatter = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale)
}

private val threadLocalClock = ThreadLocal<CachedDesktopClock>()

private fun clock(): CachedDesktopClock {
    val locale = Locale.getDefault()
    val zoneId = ZoneId.systemDefault()
    val current = threadLocalClock.get()
    if (current != null && current.locale == locale && current.zoneId == zoneId) {
        return current
    }
    return CachedDesktopClock(locale, zoneId).also(threadLocalClock::set)
}

actual fun platformClockLabel(): String {
    val state = clock()
    return Instant.now().atZone(state.zoneId).toLocalTime().format(state.clockFormat)
}

actual fun platformScheduleDays(): List<PlatformScheduleDay> {
    val state = clock()
    val today = LocalDate.now(state.zoneId)
    return (0..6).map { offset ->
        val date = today.plusDays(offset.toLong())
        PlatformScheduleDay(
            offset = offset,
            dayName = date.dayOfWeek.getDisplayName(TextStyle.FULL, state.locale),
            shortName = date.dayOfWeek.getDisplayName(TextStyle.SHORT, state.locale),
            dateLabel = date.format(state.dayFormat),
            isToday = offset == 0
        )
    }
}

actual fun platformAiringInfo(epochSeconds: Long): PlatformAiringInfo {
    val state = clock()
    val nowInstant = Instant.now()
    val today = nowInstant.atZone(state.zoneId).toLocalDate()
    val event = Instant.ofEpochSecond(epochSeconds).atZone(state.zoneId)
    val eventDate = event.toLocalDate()
    val dayOffset = ChronoUnit.DAYS.between(today, eventDate).toInt()
    return PlatformAiringInfo(
        weekdayIndex = eventDate.dayOfWeek.value % 7,
        timeLabel = event.toLocalTime().format(state.shortTimeFormat),
        isToday = dayOffset == 0,
        hasAired = epochSeconds < nowInstant.epochSecond,
        dayOffset = dayOffset
    )
}

actual fun platformCurrentWeekdayIndex(): Int =
    LocalDate.now(clock().zoneId).dayOfWeek.value % 7

actual fun platformCurrentTimeMillis(): Long = System.currentTimeMillis()
