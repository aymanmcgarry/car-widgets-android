package com.carglance.app

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.util.SizeF
import android.view.View
import android.view.ViewGroup
import android.widget.Chronometer
import android.widget.FrameLayout
import android.widget.TextClock
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.Locale
import java.util.TimeZone

/** The saved files, the cut-out, the weather's answers, and the widgets as Android itself builds them. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "xhdpi")
class PhoneTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val store = Store(app); private val scenes = Scenes(app)
    private val now = System.currentTimeMillis()
    @Before fun place() { android.os.SystemClock.setCurrentTimeMillis(now); TimeZone.setDefault(TimeZone.getTimeZone("America/Chicago")); Locale.setDefault(Locale.US) }

    private val full = Setup(true, "Midnight", dates = listOf(CarDate("Registration", Day(2030, 1, 11), Repeats.YEAR)), service = ServiceNote("", 62_500, day = Day(2027, 3, 5)), facts = CarFacts("35 psi", "33 psi", "Unleaded", "6 ft 8 in"),
        weather = Forecast(now, List(12) { Forecast.Hour(now / HOUR * HOUR + it * HOUR, 7.0, if (it < 3) Sky.SNOW else Sky.CLOUDS) }), live = Live(driveStart = now - 65 * MINUTE))
    private fun build(kind: Kind, setup: Setup, size: SizeF = SizeF(170f, 170f)): Pair<View, Bitmap> {
        val view = Widgets.view(app, Faces(app), kind, setup, size, now).apply(app, FrameLayout(app))
        val wide = (size.width * 2).toInt(); val high = (size.height * 2).toInt()
        view.measure(View.MeasureSpec.makeMeasureSpec(wide, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(high, View.MeasureSpec.EXACTLY)); view.layout(0, 0, wide, high)
        return view to Bitmap.createBitmap(wide, high, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) }
    }
    private fun View.all(): List<View> = listOf(this) + ((this as? ViewGroup)?.let { group -> (0 until group.childCount).flatMap { group.getChildAt(it).all() } } ?: emptyList())

    @Test fun androidBuildsEveryWidgetTheWayWeDrawIt() {
        val photo = store.savePhoto(Draft(scenes.sample, scenes.sample, Glow.PINK, null, null), PhotoLook(Backdrop.COAST), scenes)!!
        val setup = full.copy(photos = listOf(photo)); val parked = setup.copy(live = Live().park("Level 3, C12", now, now + 45 * MINUTE))
        val pictures = Kind.entries.map { build(it, if (it == Kind.PARKING) parked else setup).second } + ClockStyle.entries.map { build(Kind.CLOCK, setup.copy(clockStyle = it)).second } + Kind.entries.filter { it != Kind.PHOTO }.map { build(it, Setup()).second }
        val sheet = Bitmap.createBitmap(7 * 356, 3 * 356, Bitmap.Config.ARGB_8888); val canvas = Canvas(sheet).also { it.drawColor(Color.GRAY) }
        pictures.forEachIndexed { i, picture -> canvas.drawBitmap(picture, i % 7 * 356f + 8, i / 7 * 356f + 8, null) }
        File("build/pictures").apply { mkdirs() }.resolve("widgets-android.png").outputStream().use { sheet.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    /** Phones make widgets higher than wide. The front and the back of the car have to stay on them. */
    @Test fun aHighWidgetShowsTheWholeCar() {
        val sheet = Bitmap.createBitmap(4 * 356, 3 * 480, Bitmap.Config.ARGB_8888); val canvas = Canvas(sheet)
        Backdrop.entries.take(12).forEachIndexed { i, scene ->
            val photo = scenes.render(scenes.sample, scenes.sample, PhotoLook(scene), 720); val high = if (i % 2 == 0) 460 else 425
            val setup = Setup(photos = listOf("x"), carName = "Midnight", photoWords = PhotoWords(true, true, true))
            val face = Faces(app).draw(Kind.PHOTO, setup, now, 340, high, photo); canvas.drawBitmap(face.back, i % 4 * 356f, i / 4 * 480f, null)
            // The bottom is the untouched picture, a hair wider than the widget, so the car is whole.
            val part = 357; val small = Bitmap.createScaledBitmap(photo, part, part, true)
            for (x in listOf(20, 170, 320)) { val a = small.getPixel(x + 8, 220); val b = face.back.getPixel(x, high - part + 220); assertTrue("$scene $x", kotlin.math.abs(Color.red(a) - Color.red(b)) < 40) }
        }
        File("build/pictures").apply { mkdirs() }.resolve("widgets-high.png").outputStream().use { sheet.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    /** Android keeps the old parts of a widget and only changes what it is told, so whatever is no longer used has to be hidden. */
    @Test fun nothingOfTheOldWidgetStaysWhenItChanges() {
        val states = Kind.entries.flatMap { kind -> listOf(kind to full, kind to Setup(), kind to full.copy(live = Live().park("C12", now, now + 45 * MINUTE))) } + ClockStyle.entries.map { Kind.CLOCK to full.copy(clockStyle = it) }
        fun shown(view: View) = view.all().drop(1).filter { it.visibility == View.VISIBLE }.map { it.id to it.layoutParams.width }
        fun fresh(state: Pair<Kind, Setup>) = Widgets.view(app, Faces(app), state.first, state.second, SizeF(170f, 170f), now)
        val old = fresh(states.last()).apply(app, FrameLayout(app))
        for (first in states) for (then in listOf(states[0], states[12], states[13], states[14], states.last())) {
            fresh(first).reapply(app, old); fresh(then).reapply(app, old)
            assertEquals("${first.first} to ${then.first}", shown(fresh(then).apply(app, FrameLayout(app))).map { it.first }, shown(old).map { it.first })
        }
    }
    @Test fun aLockedWidgetDoesNotSayItHasToBeSetUp() {
        val ended = full.copy(hasPlus = false)
        for (kind in listOf(Kind.WEATHER, Kind.SERVICE)) {
            assertEquals("${kind.title}. Open the app to turn it on.", Faces(app).draw(kind, ended, now, 300, 300).spoken)
            assertEquals("${kind.title}. Open the app to set it up.", Faces(app).draw(kind, Setup(), now, 300, 300).spoken)
        }
        File("build/pictures").resolve("widget-locked.png").outputStream().use { build(Kind.SERVICE, ended).second.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    @Test fun aTallCarKeepsClearOfTheWords() {
        // The sample car, twice as high, as an SUV would be.
        val tall = Bitmap.createScaledBitmap(scenes.sample, scenes.sample.width, scenes.sample.height * 2, true)
        val picture = scenes.render(tall, tall, PhotoLook(Backdrop.COAST, view = CarView.SIDE), 720)
        val face = Faces(app).draw(Kind.PHOTO, Setup(photos = listOf("x"), carName = "Midnight"), now, 400, 400, picture)
        File("build/pictures").apply { mkdirs() }.resolve("widget-tall-car.png").outputStream().use { Faces(app).flat(face, now).compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    @Test fun theDriveAndTheMeterCountByThemselves() {
        val drive = build(Kind.DRIVE, full).first.all().filterIsInstance<TextClock>().single { it.visibility == View.VISIBLE }
        assertTrue(drive.text.toString(), drive.text.toString() in listOf("1h 05m", "1h 06m"))
        val meter = build(Kind.PARKING, full.copy(live = Live().park("", now, now + 45 * MINUTE))).first.all().filterIsInstance<Chronometer>().single()
        assertEquals(View.VISIBLE, meter.visibility); assertTrue(meter.isCountDown); assertTrue(meter.text.toString(), meter.text.toString().trim().startsWith("4"))
    }
    @Test fun aHugeWidgetStaysWithinWhatAndroidCarries() {
        for (size in listOf(SizeF(800f, 600f), SizeF(60f, 60f), SizeF(400f, 90f), SizeF(90f, 400f))) for (kind in Kind.entries) assertNotNull(build(kind, full, size))
        val face = Faces(app).draw(Kind.CLOCK, full, now, 720, 720, style = ClockStyle.FLIP)
        // Android allows about one and a half screens of pixels for one widget.
        assertTrue(face.back.byteCount + face.front!!.byteCount < 1080 * 2400 * 4 * 1.5)
    }
    @Test fun theButtonsOnTheWidgetsWork() {
        store.save(Widgets.apply(Tap.PARK_TWO_HOURS, store.loadLive(), now)); assertEquals(120, store.loadLive().minutesLeft(now))
        store.save(Widgets.apply(Tap.START_DRIVE, store.loadLive(), now)); assertEquals(Live(driveStart = now), store.loadLive())
        store.save(Widgets.apply(Tap.STOP_DRIVE, store.loadLive(), now + MINUTE)); assertNull(store.loadLive().driven(now + MINUTE))
        assertEquals(Live(), Widgets.apply(Tap.LEAVE_SPOT, Live().park("C12", now, null), now))
    }
    /** The app and its widgets read while a tap saves. Android's AtomicFile alone loses the save then, which a real phone showed. */
    @Test fun nothingIsLostWhenItIsReadAtTheSameMoment() {
        var isDone = false; var gaps = 0
        val readers = List(3) { kotlin.concurrent.thread { while (!isDone) if (Store(app).loadLive().spot != "C12") synchronized(this) { gaps++ } } }
        store.save(Live(spot = "C12")); Thread.sleep(50); synchronized(this) { gaps = 0 }
        var lost = 0
        repeat(400) { val live = Live(meterStart = it + 1L, spot = "C12"); store.save(live); if (store.loadLive() != live) lost++ }
        isDone = true; readers.forEach { it.join() }
        assertEquals("Lost", 0, lost); assertEquals("Read while there was nothing", 0, gaps)
    }
    @Test fun aPhotoOpensAgainWithItsSceneAndLeavesNothingBehind() {
        val look = PhotoLook(Backdrop.SNOW, Glow.MINT, 1.4f, 0.1f, -0.05f, CarView.FRONT)
        val name = store.savePhoto(Draft(scenes.sample, scenes.sample, Glow.PINK, null, null), look, scenes)!!
        val again = store.openDraft(name)!!; assertEquals(look, again.look); assertEquals(name, again.saved); assertNotNull(again.car); assertNotNull(store.open(name, now))
        val before = app.filesDir.walk().filter { it.isFile && name in it.path }.count(); assertTrue(before > 0)
        store.deletePhoto(name); assertEquals(0, app.filesDir.walk().filter { it.isFile && name in it.path }.count()); assertNull(store.open(name, now))
        val sky = store.savePhoto(Draft(scenes.sample, scenes.sample, Glow.PINK, null, null), PhotoLook(Backdrop.SKY), scenes)!!
        assertTrue("The sky changes with the hour", DayPart.entries.map { part -> store.picture(sky, java.time.LocalDate.now().atTime(part.start, 30).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli(), true).readBytes().contentHashCode() }.toSet().size == 5)
    }
    @Test fun whatIsSavedComesBack() {
        assertTrue(store.save(full)); store.save(full.live); store.save(full.weather); assertEquals(full, Store(app).load())
    }
    @Test fun theCutFollowsTheMask() {
        val photo = Bitmap.createBitmap(1000, 500, Bitmap.Config.ARGB_8888).also { it.eraseColor(Color.RED) }
        // The photo fills the middle half of the square the model sees.
        fun mask(isIn: (Int, Int) -> Boolean) = FloatArray(512 * 512) { if (isIn(it % 512, it / 512)) 1f else 0f }
        val car = PhotoMaker.cut(photo, mask { x, y -> x in 100..399 && y in 200..299 || x in 5..9 && y in 140..150 })!!
        assertEquals("Loose spots are left out", 600f, car.width.toFloat(), 14f); assertEquals(200f, car.height.toFloat(), 14f)
        assertEquals(Color.RED, car.getPixel(car.width / 2, car.height / 2)); assertEquals(0, Color.alpha(car.getPixel(0, 0)))
        assertNull("Tiny", PhotoMaker.cut(photo, mask { x, y -> x in 200..210 && y in 200..210 })); assertNull("Everything", PhotoMaker.cut(photo, mask { _, _ -> true })); assertNull(PhotoMaker.cut(photo, mask { _, _ -> false }))
        assertTrue(PhotoMaker.suited(200, 20, 20) in listOf(Glow.SKY, Glow.MINT)); assertEquals("White car", Glow.PINK, PhotoMaker.suited(230, 230, 230))
    }
    @Test fun theWeatherServiceIsUnderstood() {
        fun step(time: String, celsius: Double, symbol: String?) = """{"time":"$time","data":{"instant":{"details":{"air_temperature":$celsius}}${if (symbol == null) "" else ""","next_1_hours":{"summary":{"symbol_code":"$symbol"}}"""}}}"""
        val nine = java.time.Instant.parse("2026-12-30T09:00:00Z").toEpochMilli()
        val answer = """{"properties":{"timeseries":[${step("2026-12-30T07:00:00Z", 1.0, "rain")},${step("2026-12-30T09:00:00Z", -2.5, "lightsnowshowers_day")},${step("2026-12-30T10:00:00Z", 3.0, "partlycloudy_night")},${step("2026-12-30T12:00:00Z", 3.0, null)},${step("2027-01-02T09:00:00Z", 3.0, "rain")}]}}"""
        assertEquals(listOf(Forecast.Hour(nine, -2.5, Sky.SNOW), Forecast.Hour(nine + HOUR, 3.0, Sky.CLOUDS)), Weather.read(answer, nine + MINUTE)!!.hours)
        assertEquals(listOf(Sky.STORM, Sky.SNOW, Sky.RAIN, Sky.FOG, Sky.CLEAR, Sky.CLEAR, Sky.CLOUDS), listOf("heavyrainandthunder", "sleet", "lightrainshowers_day", "fog", "clearsky_night", "fair_day", "cloudy").map(Weather::sky))
        assertEquals("Rounded to about 10 km", 29.4, Weather.rough(29.4241), 0.0001); assertEquals(-98.5, Weather.rough(-98.4936), 0.0001)
        assertNull(Weather.read("""{"properties":{"timeseries":[]}}""", nine)); assertTrue(runCatching { Weather.read("no", nine) }.isFailure)
    }
}
