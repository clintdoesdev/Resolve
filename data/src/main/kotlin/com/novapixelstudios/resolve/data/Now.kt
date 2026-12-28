package com.novapixelstudios.resolve.data

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** The only clock in the app. It asks for the time zone every time, because phones travel, and tests can replace it. */
open class Now {
    open fun ms(): Long = System.currentTimeMillis()
    open fun zone(): ZoneId = ZoneId.systemDefault()

    fun local(): LocalDateTime = localAt(ms())
    fun today(): LocalDate = local().toLocalDate()
    fun localAt(ms: Long): LocalDateTime = Instant.ofEpochMilli(ms).atZone(zone()).toLocalDateTime()
    fun msAt(local: LocalDateTime): Long = local.atZone(zone()).toInstant().toEpochMilli()
}
