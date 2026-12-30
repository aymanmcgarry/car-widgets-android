package com.carglance.app

import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.UUID
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

const val MINUTE = 60_000L
const val HOUR = 60 * MINUTE

/** The same rules as `Shared/Model.swift` in the iPhone app. Change both together. */
enum class Kind(val id: String, val needsPlus: Boolean = false) {
    PHOTO("photo"), CLOCK("clock"), DATES("dates"), WEATHER("weather", true), DRIVE("drive"), PARKING("parking"), SERVICE("service", true);

    val title get() = when (this) {
        PHOTO -> t("Photo"); CLOCK -> t("Clock"); DATES -> t("Dates"); WEATHER -> t("Weather")
        DRIVE -> t("Drive"); PARKING -> t("Parking"); SERVICE -> t("Car card")
    }
    companion object { fun of(id: String?) = entries.firstOrNull { it.id == id } }
}

enum class ClockStyle(val id: String) {
    RING("ring"), DIAL("dial"), DIGITS("digits"), BAR("bar"), DATE("date"),
    // One more in every monthly update, see Drop.
    GAUGE("gauge"), FLIP("flip"), ORBIT("orbit");

    val needsPlus get() = this != RING
    val title get() = when (this) {
        RING -> t("Ring"); DIAL -> t("Dial"); DIGITS -> t("Digits"); BAR -> t("Bar"); DATE -> t("Date")
        GAUGE -> t("Gauge"); FLIP -> t("Flip"); ORBIT -> t("Orbit")
    }
}

/** What is behind the car in a photo widget. */
enum class Backdrop(val id: String, val isPhoto: Boolean = false, val hasTwoViews: Boolean = false, val isFree: Boolean = false) {
    NIGHT("night", isFree = true), SKY("sky", isFree = true),
    TRACK("track", true, true, true), DESERT("desert", true, true, true), GARAGE("garage", true, true, true),
    SHOWROOM("showroom", true), COAST("coast", true, true), SKYLINE("skyline", true), CANYON("canyon", true, true),
    SUNSET("sunset", true, true), SNOW("snow", true, true), ROOFTOP("rooftop", true), LASTLAP("lastlap", true, true),
    AUTUMN("autumn", true, true), GOLDEN("golden", true, true), HANGAR("hangar", true), WORKSHOP("workshop", true),
    // One more in every monthly update, see Drop.
    AURORA("aurora"), RAIN("rain"), GRID("grid");

    val needsPlus get() = !isFree
    val title get() = when (this) {
        NIGHT -> t("Night glow"); SKY -> t("Live sky"); TRACK -> t("Track day"); DESERT -> t("Dry lake"); GARAGE -> t("White garage")
        SHOWROOM -> t("Showroom"); COAST -> t("Ocean drive"); SKYLINE -> t("City lights"); CANYON -> t("Canyon wall"); SUNSET -> t("Sunset coast")
        SNOW -> t("Snow forest"); ROOFTOP -> t("Rooftop at dusk"); LASTLAP -> t("Last lap"); AUTUMN -> t("Autumn road"); GOLDEN -> t("Golden hour")
        HANGAR -> t("Hangar"); WORKSHOP -> t("Workshop"); AURORA -> t("Northern lights"); RAIN -> t("City rain"); GRID -> t("Neon grid")
    }
}

/** How the car stands in the photo. From the side a car is long and low. From the front, or at an angle, it is shorter and taller. */
enum class CarView { SIDE, FRONT;
    companion object { fun of(width: Int, height: Int) = if (width > height * 2.6) SIDE else FRONT }
}

/**
 * Where the car stands on the widget, as parts of its side. A tall car, such as an SUV, gets smaller and stands lower, so its roof stays
 * clear of the time and the date. A low car keeps its full size. What the person zooms and moves counts on top of this.
 */
class CarSpot(shape: Float, usual: Float, zoom: Float = 1f) {
    val height = min(0.9f * shape, LOWEST - END_OF_WORDS) * zoom
    val width = height / shape
    /** Where the wheels stand. */
    val ground = max(usual, min(LOWEST, END_OF_WORDS + height / zoom))
    companion object { const val END_OF_WORDS = 0.42f; const val LOWEST = 0.83f }
}

/** What stands on the photo widget, next to the car. */
data class PhotoWords(val time: Boolean = true, val date: Boolean = true, val name: Boolean = true)

/** The time of day, for the scene whose sky follows the clock. The night goes on until dawn. */
enum class DayPart(val start: Int) {
    DAWN(5), DAY(8), SUNSET(17), DUSK(19), NIGHT(21);

    val title get() = when (this) { DAWN -> t("Dawn"); DAY -> t("Day"); SUNSET -> t("Sunset"); DUSK -> t("Dusk"); NIGHT -> t("Night") }
    companion object {
        fun at(now: Long, zone: ZoneId = ZoneId.systemDefault()): DayPart {
            val hour = Instant.ofEpochMilli(now).atZone(zone).hour
            return entries.lastOrNull { it.start <= hour } ?: NIGHT
        }
        fun nextChange(now: Long, zone: ZoneId = ZoneId.systemDefault()): Long {
            val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
            return (0L..1L).flatMap { day -> entries.map { today.plusDays(day).atTime(it.start, 0).atZone(zone).toInstant().toEpochMilli() } }.first { it > now }
        }
    }
}

/** What one monthly update adds to Plus. Only what is in this version is listed here, newest first. */
data class Drop(val scene: Backdrop, val clock: ClockStyle) {
    companion object {
        val all = listOf(Drop(Backdrop.AURORA, ClockStyle.GAUGE), Drop(Backdrop.RAIN, ClockStyle.FLIP), Drop(Backdrop.GRID, ClockStyle.ORBIT))
        val newest = all.first()
    }
}

/** The six colors a person can pick. `partner` is the second color of the gradient, `band` is dark enough for white letters. */
enum class Glow(val id: String, val hex: Int, val partner: Int, val band: Pair<Int, Int>) {
    PINK("pink", 0xFF4FA0, 0xFF9A4A, 0xF02C8C to 0xE0452B),
    ORANGE("orange", 0xFF9A4A, 0xFF4F7B, 0xE8622A to 0xB83280),
    VIOLET("violet", 0x7A5CFF, 0xF02C8C, 0x6A2CF5 to 0xF02C8C),
    SKY("sky", 0x38D6FF, 0x7A5CFF, 0x2F5BF0 to 0x0E86C4),
    MINT("mint", 0x33D6A6, 0x38D6FF, 0x0B7F6B to 0x1D5FBF),
    WHITE("white", 0xEEF1FF, 0xA9B2D8, 0x5A639C to 0x2C2766);

    val title get() = when (this) { PINK -> t("Pink"); ORANGE -> t("Orange"); VIOLET -> t("Violet"); SKY -> t("Sky"); MINT -> t("Mint"); WHITE -> t("White") }
}

/** A day on the calendar. It stays that day when the person travels to another time zone. */
data class Day(val year: Int, val month: Int, val day: Int) {
    constructor(date: LocalDate) : this(date.year, date.monthValue, date.dayOfMonth)
    fun date(): LocalDate = LocalDate.of(year, month, 1).let { it.withDayOfMonth(min(day, it.lengthOfMonth())) }
}

enum class Repeats(val id: String, val months: Long?) {
    NEVER("never", null), HALF_YEAR("halfYear", 6), YEAR("year", 12), TWO_YEARS("twoYears", 24);
    val title get() = when (this) { NEVER -> t("Never"); HALF_YEAR -> t("Every 6 months"); YEAR -> t("Every year"); TWO_YEARS -> t("Every 2 years") }
}

data class CarDate(val title: String, val day: Day, val repeats: Repeats = Repeats.NEVER, val id: String = UUID.randomUUID().toString()) {
    /** The next time after this one that is still ahead. Always counted from the first day, so January 31 does not slowly move to the 28th. */
    fun next(today: LocalDate): CarDate? {
        val months = repeats.months ?: return null
        return (1L..1200L).firstNotNullOfOrNull { n -> day.date().plusMonths(months * n).takeIf { it > today } }?.let { copy(day = Day(it)) }
    }
}

/** What the Dates widget says on a given day. Something that has to be done is late once its day has passed. A trip is simply over. */
data class Countdown(val big: String, val small: String, val progress: Float) {
    companion object {
        fun days(target: LocalDate, today: LocalDate) = ChronoUnit.DAYS.between(today, target).toInt()
        fun of(target: LocalDate, today: LocalDate, mustBeDone: Boolean = false): Countdown {
            val days = days(target, today)
            val (big, small) = when {
                days == 0 -> t("Today") to ""
                days == 1 -> "1" to t("day to")
                days > 1 -> "$days" to t("days to")
                days == -1 -> "1" to if (mustBeDone) t("day late") else t("day since")
                else -> "${-days}" to if (mustBeDone) t("days late") else t("days since")
            }
            // The ring fills over the last 30 days.
            return Countdown(big, small, if (days <= 0) 1f else max(0.04f, 1 - min(days, 30) / 30f))
        }
    }
}

/** The next service, like the sticker a garage leaves on the windshield. */
data class ServiceNote(val title: String = "", val mileage: Int? = null, val inKilometers: Boolean = false, val day: Day? = null) {
    val isEmpty get() = mileage == null && day == null
    val unit get() = if (inKilometers) t("km") else t("mi")
    val shownTitle get() = title.ifEmpty { t("Oil change") }
    val shownDay get() = day?.date()?.show("yMMMd")
    companion object {
        /** What someone typed, in whatever numerals their keyboard has. Seven digits are enough for any car. */
        fun mileage(text: String): Int? = text.filter { it.isDigit() }.take(7).map { it.digitToInt() }.takeIf { it.isNotEmpty() }?.fold(0) { sum, digit -> sum * 10 + digit }
    }
}

/** What people look up at a gas pump or in front of a low garage. */
data class CarFacts(val front: String = "", val rear: String = "", val fuel: String = "", val height: String = "") {
    val rows get() = listOf(t("Front") to front, t("Rear") to rear, t("Fuel") to fuel, t("Height") to height).filter { it.second.isNotEmpty() }
    val isEmpty get() = rows.isEmpty()
}

enum class Sky(val id: String, val isWet: Boolean = false) {
    CLEAR("clear"), CLOUDS("clouds"), FOG("fog"), RAIN("rain", true), SNOW("snow", true), STORM("storm", true);
    val title get() = when (this) { CLEAR -> t("Clear"); CLOUDS -> t("Cloudy"); FOG -> t("Fog"); RAIN -> t("Rain"); SNOW -> t("Snow"); STORM -> t("Storm") }
}

/** The weather for the next hours. `goodUntil` is the moment before which the weather service does not want to be asked again. */
data class Forecast(val checked: Long, val hours: List<Hour>, val latitude: Double = 0.0, val longitude: Double = 0.0, val goodUntil: Long = 0) {
    data class Hour(val start: Long, val celsius: Double, val sky: Sky)

    /** Null once the known hours are over. Old weather is never shown as if it were new. */
    fun hour(now: Long) = hours.lastOrNull { it.start <= now }?.takeIf { now - it.start < HOUR }

    /** What it is now and when that changes: “Snow until 11 AM”, “Rain at 3 PM”, “Clear”. */
    fun words(now: Long, time: (Long) -> String): String? {
        val current = hour(now) ?: return null
        val coming = hours.filter { it.start > now && it.start - now <= 12 * HOUR }
        if (current.sky.isWet) {
            val dry = coming.firstOrNull { it.sky != current.sky } ?: return current.sky.title
            return t("%s until %s", current.sky.title, time(dry.start))
        }
        val wet = coming.firstOrNull { it.sky.isWet } ?: return current.sky.title
        return t("%s at %s", wet.sky.title, time(wet.start))
    }

    fun isOld(now: Long, isFarAway: Boolean = false): Boolean {
        val age = now - checked
        return age < 0 || (now >= goodUntil && (age >= FRESH || (isFarAway && age >= HOUR)))
    }
    companion object { const val FRESH = 3 * HOUR }
}

/** What is going on right now: a drive or a parked car, never both. */
data class Live(
    val driveStart: Long? = null,
    /** Set once the drive is over. The start stays, in case it goes on. */
    val driveEnd: Long? = null,
    val spot: String = "", val meterStart: Long? = null, val meterEnds: Long? = null,
) {
    /** Starts a drive, or goes on with the one from a moment ago, so a short stop does not hide that it is time for a break. */
    fun startDrive(now: Long) = Live(driveStart = if (goesOn(now)) driveStart else now)
    fun stopDrive(now: Long) = if (driven(now) != null) copy(driveEnd = now) else this
    private fun goesOn(now: Long): Boolean {
        val start = driveStart ?: return false
        if (now - start !in 0 until FORGOTTEN) return false
        // Started twice without a stop: after more than two hours someone forgot to stop the last one.
        return driveEnd?.let { now - it in 0 until SAME_DRIVE } ?: (now - start < UNTIL_BREAK)
    }
    fun park(at: String, now: Long, until: Long?) = Live(spot = at, meterStart = if (until == null) null else now, meterEnds = until)
    fun leaveSpot() = copy(spot = "", meterStart = null, meterEnds = null)

    /** How long the drive has lasted. Null when nobody is driving. */
    fun driven(now: Long): Long? = driveStart?.takeIf { driveEnd == null }?.let { now - it }?.takeIf { it in 0 until FORGOTTEN }
    /** The end of the time on the meter. Null without a meter, and long after it ran out. */
    fun meter(now: Long): Long? = meterEnds?.takeIf { now - it < FORGOTTEN }
    fun minutesLeft(now: Long): Int? = meter(now)?.let { max(0, ceil((it - now) / MINUTE.toDouble()).toInt()) }
    fun meterLeft(now: Long): Float {
        val start = meterStart ?: return 0f; val ends = meter(now) ?: return 0f
        return if (ends <= start) 0f else ((ends - now).toFloat() / (ends - start)).coerceIn(0f, 1f)
    }
    fun isParked(now: Long) = spot.isNotEmpty() || meter(now) != null

    companion object {
        const val UNTIL_BREAK = 2 * HOUR
        const val FORGOTTEN = 12 * HOUR
        const val SAME_DRIVE = 10 * MINUTE
    }
}

/** Everything a person has set up. The rules for free and Plus live here, so the app and the widgets always agree. */
data class Setup(
    val hasPlus: Boolean = false,
    val carName: String = "",
    val photos: List<String> = emptyList(),
    val photoWords: PhotoWords = PhotoWords(),
    val glow: Glow = Glow.PINK,
    val widgetGlow: Map<Kind, Glow> = emptyMap(),
    val clockStyle: ClockStyle = ClockStyle.RING,
    val dates: List<CarDate> = emptyList(),
    val service: ServiceNote? = null,
    val facts: CarFacts = CarFacts(),
    /** Kept in files of their own, because widgets change them too. */
    val live: Live = Live(),
    val weather: Forecast? = null,
) {
    val shownPhotos get() = if (hasPlus) photos else photos.take(1)
    val shownDates get() = if (hasPlus) dates else dates.take(1)
    val canAddDate get() = dates.size < if (hasPlus) MAX_DATES else 1
    val shownClockStyle get() = if (hasPlus) clockStyle else ClockStyle.RING

    fun glowFor(kind: Kind): Glow {
        if (!hasPlus) return glow
        return widgetGlow[kind] ?: when (kind) {
            Kind.DATES, Kind.WEATHER -> Glow.SKY
            Kind.DRIVE -> Glow.MINT
            Kind.PARKING, Kind.SERVICE -> Glow.ORANGE
            else -> glow
        }
    }
    /** Without Plus, one color is used everywhere. */
    fun withGlow(value: Glow, kind: Kind) = if (hasPlus) copy(widgetGlow = widgetGlow + (kind to value)) else copy(glow = value)
    fun isLocked(kind: Kind) = kind.needsPlus && !hasPlus
    fun isUnset(kind: Kind) = when (kind) {
        Kind.DATES -> shownDates.isEmpty()
        Kind.WEATHER -> weather == null
        Kind.SERVICE -> service == null && facts.isEmpty
        else -> false
    }

    /** Something that comes back stays first until it is done. A trip makes way once it is over. */
    fun nextDate(today: LocalDate): CarDate? =
        shownDates.filter { it.repeats != Repeats.NEVER || it.day.date() >= today }.minByOrNull { it.day.date() } ?: shownDates.maxByOrNull { it.day.date() }

    /** Adds a date, or saves a changed one in its place. */
    fun keep(date: CarDate) = when {
        dates.any { it.id == date.id } -> copy(dates = dates.map { if (it.id == date.id) date else it })
        canAddDate -> copy(dates = dates + date)
        else -> this
    }
    /** Moves a date to its next time, or takes it off the list when it does not come back. */
    fun finish(id: String, today: LocalDate) = copy(dates = dates.mapNotNull { if (it.id == id) it.next(today) else it })

    /** Photos take turns, one an hour. */
    fun photo(now: Long): String? = shownPhotos.takeIf { it.isNotEmpty() }?.let { it[Math.floorMod(now / HOUR, it.size.toLong()).toInt()] }

    companion object {
        const val MAX_PHOTOS = 20
        const val MAX_DATES = 20
        /** Goes up when the saved file changes shape. Numbers match the iPhone app, so 1 and 2 never existed here. */
        const val VERSION = 3
    }
}

/**
 * When a widget has to be drawn again. Clocks, the time on the photo, the length of a drive and the meter count by themselves,
 * so this is only for what they cannot do: rings and bars, skies, photos that take turns, and midnight.
 */
fun Kind.nextUpdate(now: Long, setup: Setup, zone: ZoneId = ZoneId.systemDefault()): Long? {
    val quarter = (now / (15 * MINUTE) + 1) * 15 * MINUTE
    fun midnight() = Instant.ofEpochMilli(now).atZone(zone).toLocalDate().plusDays(1).atTime(LocalTime.MIDNIGHT).atZone(zone).toInstant().toEpochMilli()
    return when (this) {
        Kind.CLOCK -> quarter
        Kind.PHOTO -> when {
            setup.shownPhotos.isEmpty() -> null
            setup.shownPhotos.size > 1 -> min((now / HOUR + 1) * HOUR, DayPart.nextChange(now, zone))
            else -> DayPart.nextChange(now, zone)
        }
        Kind.DATES -> if (setup.shownDates.isEmpty()) null else midnight()
        Kind.DRIVE -> setup.live.driven(now)?.let { driven ->
            val start = now - driven
            listOf(quarter, start + Live.UNTIL_BREAK, start + Live.FORGOTTEN).filter { it > now }.min()
        }
        Kind.PARKING -> setup.live.meter(now)?.let { ends -> if (ends > now) min(quarter, ends) else ends + Live.FORGOTTEN }
        Kind.WEATHER -> if (setup.isLocked(this)) null else (now / HOUR + 1) * HOUR
        Kind.SERVICE -> null
    }
}

// The saved files. Each part is read by itself, so one damaged or missing part never costs the person the rest.

private fun <T> read(block: () -> T?): T? = runCatching(block).getOrNull()
private fun JSONObject.long(key: String) = read { if (isNull(key)) null else (get(key) as Number).toLong() }
private fun JSONObject.text(key: String) = read { get(key) as String } ?: ""
private fun JSONObject.flag(key: String, other: Boolean) = read { get(key) as Boolean } ?: other
private fun Day.json() = JSONObject().put("year", year).put("month", month).put("day", day)
private fun JSONObject.day() = Day(getInt("year"), getInt("month"), getInt("day")).also { it.date() }
private fun <T> JSONArray.each(item: (Int) -> T): List<T> = (0 until length()).mapNotNull { read { item(it) } }

fun Setup.toJson(): String = JSONObject()
    .put("version", Setup.VERSION).put("hasPlus", hasPlus).put("carName", carName).put("photos", JSONArray(photos))
    .put("photoWords", JSONObject().put("time", photoWords.time).put("date", photoWords.date).put("name", photoWords.name))
    .put("glow", glow.id).put("widgetGlow", JSONObject().also { all -> widgetGlow.forEach { (kind, glow) -> all.put(kind.id, glow.id) } })
    .put("clockStyle", clockStyle.id)
    .put("dates", JSONArray(dates.map { JSONObject().put("id", it.id).put("title", it.title).put("day", it.day.json()).put("repeats", it.repeats.id) }))
    .put("service", service?.let { JSONObject().put("title", it.title).put("mileage", it.mileage).put("inKilometers", it.inKilometers).put("day", it.day?.json()) })
    .put("facts", JSONObject().put("front", facts.front).put("rear", facts.rear).put("fuel", facts.fuel).put("height", facts.height))
    .toString()

/** Null when the file as a whole cannot be read. */
fun setupFrom(json: String): Setup? = read {
    val file = JSONObject(json)
    fun glow(id: Any?) = Glow.entries.firstOrNull { it.id == id }
    Setup(
        hasPlus = file.flag("hasPlus", false),
        carName = file.text("carName"),
        photos = read { file.getJSONArray("photos").each { i -> file.getJSONArray("photos").get(i) as String } } ?: emptyList(),
        photoWords = read { file.getJSONObject("photoWords").let { PhotoWords(it.flag("time", true), it.flag("date", true), it.flag("name", true)) } } ?: PhotoWords(),
        glow = glow(file.opt("glow")) ?: Glow.PINK,
        widgetGlow = read { file.getJSONObject("widgetGlow").let { all -> Kind.entries.mapNotNull { kind -> glow(all.opt(kind.id))?.let { kind to it } }.toMap() } } ?: emptyMap(),
        clockStyle = ClockStyle.entries.firstOrNull { it.id == file.opt("clockStyle") } ?: ClockStyle.RING,
        dates = read { file.getJSONArray("dates") }?.let { list -> list.each { i ->
            val date = list.getJSONObject(i)
            CarDate(date.get("title") as String, date.getJSONObject("day").day(), Repeats.entries.first { it.id == date.getString("repeats") }, date.getString("id"))
        } } ?: emptyList(),
        service = read { file.getJSONObject("service") }?.let { ServiceNote(it.text("title"), it.long("mileage")?.toInt(), it.flag("inKilometers", false), read { it.getJSONObject("day").day() }) }?.takeIf { !it.isEmpty },
        facts = read { file.getJSONObject("facts") }?.let { CarFacts(it.text("front"), it.text("rear"), it.text("fuel"), it.text("height")) } ?: CarFacts(),
    )
}

fun Live.toJson(): String = JSONObject().put("driveStart", driveStart).put("driveEnd", driveEnd).put("spot", spot).put("meterStart", meterStart).put("meterEnds", meterEnds).toString()
fun liveFrom(json: String): Live = read { JSONObject(json) }?.let { Live(it.long("driveStart"), it.long("driveEnd"), it.text("spot"), it.long("meterStart"), it.long("meterEnds")) } ?: Live()

fun Forecast.toJson(): String = JSONObject().put("checked", checked).put("latitude", latitude).put("longitude", longitude).put("goodUntil", goodUntil)
    .put("hours", JSONArray(hours.map { JSONObject().put("start", it.start).put("celsius", it.celsius).put("sky", it.sky.id) })).toString()
fun forecastFrom(json: String): Forecast? = read {
    val file = JSONObject(json); val list = file.getJSONArray("hours")
    Forecast(file.getLong("checked"), list.each { i -> list.getJSONObject(i).let { hour -> Forecast.Hour(hour.getLong("start"), hour.getDouble("celsius"), Sky.entries.first { it.id == hour.getString("sky") }) } },
        file.getDouble("latitude"), file.getDouble("longitude"), file.optLong("goodUntil"))
}
