package com.carglance.app

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale
import java.util.TimeZone

/** The same checks as `RulesTests.swift` in the iPhone app. */
@RunWith(RobolectricTestRunner::class)
class RulesTest {
    private val zone = ZoneId.of("America/Chicago")
    private val oldZone = TimeZone.getDefault(); private val oldPlace = Locale.getDefault()
    @Before fun chicago() { TimeZone.setDefault(TimeZone.getTimeZone(zone)); Locale.setDefault(Locale.US) }
    @After fun back() { TimeZone.setDefault(oldZone); Locale.setDefault(oldPlace) }

    private fun at(year: Int, month: Int, day: Int, hour: Int = 0, minute: Int = 0) = LocalDateTime.of(year, month, day, hour, minute).atZone(zone).toInstant().toEpochMilli()
    private fun on(year: Int, month: Int, day: Int) = LocalDate.of(year, month, day)
    private fun Long.after(minutes: Number) = this + (minutes.toDouble() * MINUTE).toLong()
    private fun countdown(target: LocalDate, today: LocalDate) = Countdown.of(target, today).run { listOf(big, small).filter { it.isNotEmpty() }.joinToString(" ") }

    @Test fun countdownCountsWholeDays() {
        assertEquals("12 days to", countdown(on(2027, 1, 5), on(2026, 12, 24)))
        assertEquals("1 day to", countdown(on(2027, 1, 5), on(2027, 1, 4)))
        assertEquals("Today", countdown(on(2027, 1, 5), on(2027, 1, 5)))
        assertEquals("1 day since", countdown(on(2027, 1, 5), on(2027, 1, 6)))
        assertEquals("10 days since", countdown(on(2027, 1, 5), on(2027, 1, 15)))
        assertEquals("2 days to", countdown(on(2027, 3, 15), on(2027, 3, 13)))
        assertEquals("2 days to", countdown(on(2028, 3, 1), on(2028, 2, 28)))
        fun progress(days: Long) = Countdown.of(on(2027, 1, 31), on(2027, 1, 31).minusDays(days)).progress
        assertEquals(1f, progress(0)); assertEquals(0.5f, progress(15), 0.001f); assertEquals(0.04f, progress(300))
    }

    @Test fun theWidgetShowsWhatIsDueNext() {
        var setup = Setup(hasPlus = true)
        assertNull(setup.nextDate(on(2027, 1, 1)))
        setup = setup.copy(dates = listOf(CarDate("Trip", Day(2027, 2, 1)), CarDate("Oil", Day(2027, 3, 1), Repeats.HALF_YEAR), CarDate("Insurance", Day(2027, 6, 1), Repeats.YEAR)))
        fun shown(month: Int, day: Int) = setup.nextDate(on(2027, month, day))?.title
        assertEquals("Trip", shown(1, 10)); assertEquals("All day long", "Trip", shown(2, 1))
        assertEquals("A trip makes way once it is over", "Oil", shown(2, 2)); assertEquals("An oil change stays until it is done", "Oil", shown(4, 20))
        assertEquals("days late", Countdown.of(on(2027, 3, 1), on(2027, 3, 4), true).small)
        setup = setup.finish(setup.dates[1].id, on(2027, 4, 20))
        assertEquals(Day(2027, 9, 1), setup.dates[1].day); assertEquals("Insurance", shown(4, 20))
        setup = setup.copy(dates = listOf(CarDate("Trip", Day(2027, 2, 1))))
        assertEquals("With nothing else it counts the days since", "Trip", shown(2, 9))
    }

    @Test fun doneMovesADateToItsNextTime() {
        fun next(day: Day, repeats: Repeats, today: LocalDate) = CarDate("x", day, repeats).next(today)?.day
        val start = Day(2027, 1, 31)
        assertEquals("Done early", Day(2027, 7, 31), next(start, Repeats.HALF_YEAR, on(2027, 1, 20)))
        assertEquals(Day(2028, 1, 31), next(start, Repeats.YEAR, on(2027, 1, 31)))
        assertEquals("Skips the times that have passed", Day(2028, 7, 31), next(start, Repeats.HALF_YEAR, on(2028, 3, 1)))
        assertNull(next(start, Repeats.NEVER, on(2027, 2, 1)))
        assertEquals(Day(2029, 2, 28), next(Day(2028, 2, 29), Repeats.YEAR, on(2028, 3, 1)))
        assertEquals(Day(2029, 5, 1), next(Day(2027, 5, 1), Repeats.TWO_YEARS, on(2027, 5, 2)))
        val setup = Setup(dates = listOf(CarDate("Trip", start)))
        assertTrue(setup.finish(setup.dates[0].id, on(2027, 2, 1)).dates.isEmpty())
    }

    @Test fun oneDateIsFreeAndPlusKeepsTwenty() {
        var setup = Setup()
        fun add(title: String) { setup = setup.keep(CarDate(title, Day(2027, 5, 1))) }
        add("a"); add("b")
        assertEquals(listOf("a"), setup.dates.map { it.title })
        setup = setup.keep(setup.dates[0].copy(title = "changed"))
        assertEquals("Changing it stays free", listOf("changed"), setup.dates.map { it.title })
        setup = setup.copy(hasPlus = true); repeat(30) { add("$it") }
        assertEquals(20, setup.shownDates.size)
        setup = setup.copy(hasPlus = false)
        assertEquals(listOf("changed"), setup.shownDates.map { it.title }); assertFalse(setup.canAddDate); assertEquals("Nothing is deleted", 20, setup.dates.size)
    }

    @Test fun freeKeepsOnePhotoRingAndOneColor() {
        val free = Setup(photos = listOf("a", "b"), clockStyle = ClockStyle.DIAL, glow = Glow.ORANGE, widgetGlow = mapOf(Kind.CLOCK to Glow.MINT))
        assertEquals(listOf("a"), free.shownPhotos); assertEquals(ClockStyle.RING, free.shownClockStyle); assertEquals(Glow.ORANGE, free.glowFor(Kind.CLOCK))
        assertEquals(listOf(Kind.PHOTO, Kind.CLOCK, Kind.DATES, Kind.DRIVE, Kind.PARKING), Kind.entries.filter { !free.isLocked(it) })
        val plus = free.copy(hasPlus = true)
        assertEquals(listOf("a", "b"), plus.shownPhotos); assertEquals(ClockStyle.DIAL, plus.shownClockStyle); assertEquals(Glow.MINT, plus.glowFor(Kind.CLOCK))
        assertTrue(Kind.entries.none(plus::isLocked))
    }

    @Test fun aDriveCountsUpToTheBreak() {
        val start = at(2026, 12, 28, 9, 40) + 20_000
        var setup = Setup()
        assertNull(setup.live.driven(start)); assertNull("Nothing to count yet", Kind.DRIVE.nextUpdate(start, setup))
        setup = setup.copy(live = setup.live.park("C12", start, start.after(10)).startDrive(start))
        assertFalse("Driving off ends the parking", setup.live.isParked(start))
        assertEquals(65 * MINUTE, setup.live.driven(start.after(65)))
        assertNull("The clock was set back", setup.live.driven(start.after(-1)))
        assertEquals("On the minute of the break", start + Live.UNTIL_BREAK, Kind.DRIVE.nextUpdate(start.after(119.5), setup))
        assertEquals("Someone forgot to stop it", start + Live.FORGOTTEN, Kind.DRIVE.nextUpdate(start + Live.FORGOTTEN - 1000, setup))
        assertNull(setup.live.driven(start + Live.FORGOTTEN))
        assertNull(Kind.DRIVE.nextUpdate(start.after(10), setup.copy(live = setup.live.stopDrive(start.after(10)))))
    }

    @Test fun aShortStopIsPartOfTheSameDrive() {
        val start = at(2026, 12, 28, 9, 40); fun min(minutes: Int) = start.after(minutes)
        var live = Live().startDrive(start).startDrive(min(30))
        assertEquals("Started twice", 30 * MINUTE, live.driven(min(30)))
        live = live.stopDrive(min(115)).stopDrive(min(120)).startDrive(min(124))
        assertEquals("Nine minutes later it goes on", 124 * MINUTE, live.driven(min(124)))
        live = live.stopDrive(min(130)).startDrive(min(140))
        assertEquals("Ten minutes later it is a new one", 0L, live.driven(min(140)))
        live = live.startDrive(min(259)); assertEquals(119 * MINUTE, live.driven(min(259)))
        live = live.startDrive(min(260)); assertEquals("The last one was never stopped", 0L, live.driven(min(260)))
        live = live.stopDrive(min(270)).park("", min(271), min(300)).startDrive(min(272))
        assertEquals("Parking is a real stop", 0L, live.driven(min(272)))
        live = live.stopDrive(min(280)).startDrive(min(275)); assertEquals("The clock was set back", 0L, live.driven(min(275)))
        assertEquals("Nothing to stop", Live(), Live().stopDrive(start))
        live = live.stopDrive(min(285)); assertEquals(live, liveFrom(live.toJson()))
        assertNotNull(liveFrom("""{"driveStart":800000000}""").driveStart)
    }

    @Test fun theMeterCountsDown() {
        val start = at(2026, 12, 28, 9, 40) + 20_000; val ends = start.after(60)
        var setup = Setup(live = Live().startDrive(start).park("C12", start, ends))
        assertNull("Parking ends the drive", setup.live.driven(start))
        assertEquals(listOf(60, 60, 59, 1, 0, 0), listOf(0, 1, 60, 3599, 3600, 7200).map { setup.live.minutesLeft(start + it * 1000L) })
        assertEquals(0.75f, setup.live.meterLeft(start.after(15)), 0.001f); assertEquals(0f, setup.live.meterLeft(ends.after(1)))
        assertEquals(ends, Kind.PARKING.nextUpdate(ends - 1000, setup)); assertEquals(ends + Live.FORGOTTEN, Kind.PARKING.nextUpdate(ends, setup))
        val later = ends + Live.FORGOTTEN
        assertNull(setup.live.minutesLeft(later)); assertTrue("Only the spot is left", setup.live.isParked(later))
        assertFalse(Live().park("", start, ends).isParked(later))
        val spot = Live().park("C12", start, null)
        assertNull(spot.minutesLeft(start)); assertTrue(spot.isParked(later)); assertEquals(Live(), spot.leaveSpot())
    }

    @Test fun serviceAndFactsShowWhatWasTyped() {
        assertEquals(62_500, ServiceNote.mileage("62,500 mi")); assertEquals("Arabic numerals", 62_500, ServiceNote.mileage("٦٢٥٠٠"))
        assertEquals(1_234_567, ServiceNote.mileage("123456789")); assertNull(ServiceNote.mileage("soon"))
        assertTrue("A title alone says nothing", ServiceNote("Oil").isEmpty); assertFalse(ServiceNote(day = Day(2027, 3, 5)).isEmpty)
        val setup = Setup(hasPlus = true); assertEquals(listOf(Kind.DATES, Kind.WEATHER, Kind.SERVICE), Kind.entries.filter(setup::isUnset))
        val facts = CarFacts("35 psi", height = "6 ft 8 in"); assertEquals(listOf("Front", "Height"), facts.rows.map { it.first }); assertFalse(setup.copy(facts = facts).isUnset(Kind.SERVICE))
    }

    @Test fun photosTakeTurnsAndSkiesFollowTheDay() {
        val start = at(2026, 12, 24, 9, 40); val setup = Setup(hasPlus = true, photos = listOf("a", "b", "c"))
        var now = start; val shown = List(9) { setup.photo(now).also { now = Kind.PHOTO.nextUpdate(now, setup)!! } }
        assertTrue(shown.zipWithNext().all { it.first != it.second }); assertNull(Setup().photo(start)); assertNull(Kind.PHOTO.nextUpdate(start, Setup()))
        assertEquals("nnnnndddDDDDDDDDDssuunnn", (0..23).joinToString("") { when (DayPart.at(at(2026, 12, 24, it))) { DayPart.NIGHT -> "n"; DayPart.DAWN -> "d"; DayPart.DAY -> "D"; DayPart.SUNSET -> "s"; DayPart.DUSK -> "u" } })
        assertEquals(at(2026, 12, 24, 19), Kind.PHOTO.nextUpdate(at(2026, 12, 24, 18, 30), Setup(photos = listOf("a"))))
        assertEquals(at(2026, 12, 25, 5), DayPart.nextChange(at(2026, 12, 24, 21)))
        assertEquals(CarView.SIDE, CarView.of(1839, 566)); assertEquals("At an angle", CarView.FRONT, CarView.of(1500, 750))
    }

    private fun weather(skies: List<Sky>, start: Long) = Forecast(start, skies.mapIndexed { i, sky -> Forecast.Hour(start + i * HOUR, i.toDouble(), sky) })
    @Test fun theWeatherSaysWhatChangesNext() {
        val nine = at(2026, 12, 30, 9); val now = nine.after(10)
        fun words(vararg skies: Sky) = weather(skies.toList(), nine).words(now) { clockTime(it, false) }?.replace('\u202F', ' ')
        assertEquals("Snow until 11:00 AM", words(Sky.SNOW, Sky.SNOW, Sky.CLOUDS)); assertEquals("Rain at 3:00 PM", words(Sky.CLEAR, Sky.CLOUDS, Sky.CLEAR, Sky.CLEAR, Sky.CLEAR, Sky.CLEAR, Sky.RAIN))
        assertEquals("Rain", words(Sky.RAIN, Sky.RAIN)); assertEquals("Rain until 10:00 AM", words(Sky.RAIN, Sky.SNOW)); assertEquals("Cloudy", words(Sky.CLOUDS, Sky.CLEAR))
        assertEquals("Tomorrow is too far away", "Clear", words(*Array(14) { Sky.CLEAR }, Sky.RAIN)); assertNull(words())
    }
    @Test fun oldWeatherIsNeverShownAndTheServiceIsAskedNowAndThen() {
        val nine = at(2026, 12, 30, 9); val forecast = weather(listOf(Sky.RAIN, Sky.CLEAR), nine)
        assertNull(forecast.hour(nine - 1)); assertEquals(Sky.RAIN, forecast.hour(nine)?.sky); assertEquals(Sky.CLEAR, forecast.hour(nine.after(60))?.sky); assertNull(forecast.hour(nine.after(120)))
        fun isOld(minutes: Int, isFar: Boolean = false, goodUntil: Long = 0) = forecast.copy(goodUntil = goodUntil).isOld(nine.after(minutes), isFar)
        assertFalse(isOld(179)); assertTrue(isOld(180)); assertFalse("Not on every mile of a trip", isOld(59, true)); assertTrue(isOld(60, true)); assertTrue("The clock was set back", isOld(-5))
        assertFalse("The service asked to wait", isOld(200, goodUntil = nine.after(240)))
        assertNull(Kind.WEATHER.nextUpdate(nine, Setup(weather = forecast))); assertEquals(nine.after(60), Kind.WEATHER.nextUpdate(nine.after(1), Setup(true, weather = forecast)))
        assertEquals(forecast, forecastFrom(forecast.toJson()))
    }

    @Test fun theListOfNewThingsIsWhatIsInTheApp() {
        assertEquals(Backdrop.entries.toSet(), (Drop.all.map { it.scene } + Backdrop.entries.filter { it.isPhoto } + Backdrop.NIGHT + Backdrop.SKY).toSet())
        assertEquals(ClockStyle.entries.toSet(), (Drop.all.map { it.clock } + listOf(ClockStyle.RING, ClockStyle.DIAL, ClockStyle.DIGITS, ClockStyle.BAR, ClockStyle.DATE)).toSet())
        assertEquals(listOf(Backdrop.NIGHT, Backdrop.SKY, Backdrop.TRACK, Backdrop.DESERT, Backdrop.GARAGE), Backdrop.entries.filter { !it.needsPlus })
        assertEquals(15, Backdrop.entries.count { it.isPhoto }); assertTrue(Drop.all.all { it.scene.needsPlus && it.clock.needsPlus })
    }

    @Test fun datesChangeAtMidnightAlsoWhenTheClocksDo() {
        val setup = Setup(dates = listOf(CarDate("Trip", Day(2027, 1, 5))))
        assertEquals(at(2026, 12, 25), Kind.DATES.nextUpdate(at(2026, 12, 24, 9), setup)); assertEquals(at(2027, 3, 15), Kind.DATES.nextUpdate(at(2027, 3, 14, 1), setup)); assertNull(Kind.DATES.nextUpdate(at(2027, 1, 1), Setup()))
    }

    @Test fun textsReadWell() {
        assertEquals("45m", spell(45)); assertEquals("1h 5m", spell(65)); assertEquals("2h", spell(120)); assertEquals("62,500", grouped(62_500)); assertEquals("Jan 5, 2027", on(2027, 1, 5).show("yMMMd"))
        assertEquals("15:05", clockTime(at(2026, 12, 24, 15, 5), true)); assertEquals("3:05 PM", clockTime(at(2026, 12, 24, 15, 5), false).replace('\u202F', ' '))
    }

    /** The file as version 1.0 writes it. Later versions must keep reading it. */
    @Test fun versionThreeFileOpens() {
        val setup = setupFrom("""{"version":3,"hasPlus":true,"carName":"Midnight","photos":["a","b"],"photoWords":{"time":false,"date":true,"name":false},"glow":"mint","widgetGlow":{"clock":"sky"},"clockStyle":"bar","dates":[{"id":"1","title":"Registration","day":{"year":2027,"month":1,"day":5},"repeats":"year"},{"title":7}],"service":{"title":"Oil change","mileage":62500,"inKilometers":false,"day":{"year":2027,"month":3,"day":5}},"facts":{"front":"35 psi","rear":"33 psi","fuel":"Diesel","height":""}}""")!!
        assertEquals(Setup(true, "Midnight", listOf("a", "b"), PhotoWords(false, true, false), Glow.MINT, mapOf(Kind.CLOCK to Glow.SKY), ClockStyle.BAR, listOf(CarDate("Registration", Day(2027, 1, 5), Repeats.YEAR, "1")),
            ServiceNote("Oil change", 62_500, false, Day(2027, 3, 5)), CarFacts("35 psi", "33 psi", "Diesel")), setup)
        assertEquals(setup, setupFrom(setup.toJson())); assertTrue(setup.toJson().contains("\"version\":3"))
    }
    @Test fun oneDamagedPartDoesNotCostTheRest() {
        val setup = setupFrom("""{"hasPlus":true,"carName":"Midnight","photos":["a"],"glow":"no such color","clockStyle":7,"dates":"x"}""")!!
        assertEquals(Setup(true, "Midnight", listOf("a")), setup); assertEquals(Live(spot = "C12"), liveFrom("""{"spot":"C12","meterEnds":"soon"}""")); assertNull(setupFrom("half a fi"))
    }

    @Test fun noCarRunsIntoTheWords() {
        val low = CarSpot(566 / 1839f, 0.775f); assertEquals("A low car keeps its full size", 0.9f, low.width, 0.001f); assertEquals("and its place", 0.775f, low.ground, 0f)
        for (step in 10..100) for (usual in listOf(0.76f, 0.775f)) {
            val shape = step / 50f; val spot = CarSpot(shape, usual)
            assertTrue("Height $shape", spot.ground - spot.height >= CarSpot.END_OF_WORDS - 0.0001f); assertTrue(spot.width <= 0.9001f); assertTrue("The name fits below", spot.ground <= 0.8301f)
            assertEquals("Never squeezed", shape, spot.height / spot.width, 0.0001f)
        }
        assertTrue("An SUV stays large", CarSpot(0.55f, 0.775f).width > 0.7f)
        assertEquals("The person can still make it larger", CarSpot(0.55f, 0.775f).width * 1.5f, CarSpot(0.55f, 0.775f, 1.5f).width, 0.0001f); assertEquals(CarSpot(0.55f, 0.775f).ground, CarSpot(0.55f, 0.775f, 1.5f).ground, 0.0001f)
    }

    /** A drive that started in the afternoon in Texas once crashed the whole Home Screen: Android refuses zones more than 18 hours away. */
    @Test fun theDriveCountsWheneverItStarted() {
        val midnight = 1_798_588_800_000L; assertEquals(0L, midnight % (24 * HOUR))
        for (minute in 0 until 1440) {
            val start = midnight + minute * MINUTE; val zone = java.util.TimeZone.getTimeZone(Faces.zoneSince(start)).toZoneId()
            assertTrue("$minute", kotlin.math.abs(zone.rules.getOffset(java.time.Instant.ofEpochMilli(start)).totalSeconds) <= 12 * 3600)
            assertEquals("$minute", java.time.LocalTime.of(1, 5), java.time.Instant.ofEpochMilli(start + 65 * MINUTE).atZone(zone).toLocalTime())
        }
    }
}
