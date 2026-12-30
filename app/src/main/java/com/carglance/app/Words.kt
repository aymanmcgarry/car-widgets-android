package com.carglance.app

import android.icu.text.MeasureFormat
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import android.text.format.DateFormat
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/**
 * Every text people read goes through here, written in English. Translations are looked up by the English text,
 * the same way as in the iPhone app, so both apps can share them. Version 1 has none.
 */
fun t(english: String, vararg values: Any): String = if (values.isEmpty()) english else String.format(Locale.getDefault(), english, *values)

private fun pattern(skeleton: String) = DateFormat.getBestDateTimePattern(Locale.getDefault(), skeleton)
fun LocalDate.show(skeleton: String): String = format(DateTimeFormatter.ofPattern(pattern(skeleton), Locale.getDefault()))
fun datePattern(skeleton: String): String = pattern(skeleton)

/** 3:15 PM or 15:15, the way this phone is set. */
fun clockTime(at: Long, uses24Hours: Boolean, zone: ZoneId = ZoneId.systemDefault()): String =
    Instant.ofEpochMilli(at).atZone(zone).format(DateTimeFormatter.ofPattern(pattern(if (uses24Hours) "Hm" else "hma"), Locale.getDefault()))

/** 45m, 1h 5m. */
fun spell(minutes: Int, wide: Boolean = false): String {
    val hours = minutes / 60; val rest = minutes % 60
    val parts = buildList {
        if (hours > 0) add(Measure(hours, MeasureUnit.HOUR))
        if (rest > 0 || hours == 0) add(Measure(rest, MeasureUnit.MINUTE))
    }
    return MeasureFormat.getInstance(Locale.getDefault(), if (wide) MeasureFormat.FormatWidth.WIDE else MeasureFormat.FormatWidth.NARROW).formatMeasures(*parts.toTypedArray())
}

fun grouped(number: Int): String = NumberFormat.getIntegerInstance(Locale.getDefault()).format(number)
fun Day.long(): String = date().format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG))
