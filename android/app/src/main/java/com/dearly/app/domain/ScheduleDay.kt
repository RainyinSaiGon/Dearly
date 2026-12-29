package com.dearly.app.domain

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Schedules follow Vietnam time wherever the phone is. Matches the server's default APP_TIMEZONE. */
val ScheduleZone: ZoneId = ZoneId.of("Asia/Ho_Chi_Minh")

fun scheduleDay(now: Instant = Instant.now()): LocalDate = now.atZone(ScheduleZone).toLocalDate()

fun LocalDate.startInstant(): Instant = atStartOfDay(ScheduleZone).toInstant()

fun untilNextScheduleDay(now: Instant = Instant.now()): Duration =
    Duration.between(now, scheduleDay(now).plusDays(1).startInstant())
