package com.carglance.app

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/** Draws every scene and every widget into build/pictures, to look at. */
@RunWith(RobolectricTestRunner::class)
class PicturesTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val scenes = Scenes(app); private val faces = Faces(app)
    private val now = 1798645260000L // Dec 30, 2026, 9:41 in Chicago

    private fun sheet(name: String, tiles: List<Bitmap>, across: Int) {
        val side = tiles[0].width; val gap = 16; val rows = (tiles.size + across - 1) / across
        val sheet = Bitmap.createBitmap(across * (side + gap) + gap, rows * (side + gap) + gap, Bitmap.Config.ARGB_8888); val canvas = Canvas(sheet)
        canvas.drawColor(Color.rgb(70, 72, 90))
        tiles.forEachIndexed { i, tile -> canvas.drawBitmap(tile, (gap + i % across * (side + gap)).toFloat(), (gap + i / across * (side + gap)).toFloat(), null) }
        File("build/pictures").apply { mkdirs() }.resolve("$name.png").outputStream().use { sheet.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    @Test fun scenes() {
        sheet("scenes", Backdrop.entries.map { scenes.render(null, scenes.sample, PhotoLook(it), 360) }, 5)
        sheet("scenes-front", Backdrop.entries.filter { it.hasTwoViews }.map { scenes.render(null, scenes.sample, PhotoLook(it, view = CarView.FRONT), 360) }, 5)
        sheet("sky", DayPart.entries.map { scenes.render(null, scenes.sample, PhotoLook(Backdrop.SKY), 360, it) }, 5)
        sheet("glows", Glow.entries.map { scenes.render(null, scenes.sample, PhotoLook(Backdrop.NIGHT, it), 360) }, 6)
    }
    private val full = Setup(true, "Midnight", listOf("a"), dates = listOf(CarDate("Registration", Day(2027, 1, 11), Repeats.YEAR)), service = ServiceNote("", 62_500, day = Day(2027, 3, 5)), facts = CarFacts("35 psi", "33 psi", "Unleaded", "6 ft 8 in"),
        weather = Forecast(now, List(12) { Forecast.Hour(now / HOUR * HOUR + it * HOUR, 7.0, if (it < 3) Sky.RAIN else Sky.CLOUDS) }), live = Live(driveStart = now - 65 * MINUTE))
    private val parked = Live().park("Level 3, C12", now - 15 * MINUTE, now + 45 * MINUTE)
    @Test fun widgets() {
        val photo = scenes.render(null, scenes.sample, PhotoLook(), 480)
        fun tile(kind: Kind, setup: Setup, style: ClockStyle = setup.shownClockStyle, wide: Int = 400, high: Int = 400, picture: Bitmap? = photo) = faces.flat(faces.draw(kind, setup, now, wide, high, picture, style), now)
        val empty = Setup()
        sheet("widgets", Kind.entries.map { tile(it, if (it == Kind.PARKING) full.copy(live = parked) else full) } + ClockStyle.entries.map { tile(Kind.CLOCK, full, it) } + Kind.entries.map { tile(it, empty, picture = null) } +
            listOf(tile(Kind.DRIVE, full.copy(live = Live(now - 130 * MINUTE))), tile(Kind.PARKING, full.copy(live = Live().park("", now - HOUR, now - MINUTE))), tile(Kind.PARKING, full.copy(live = Live().park("Level 3, C12", now, null))),
                tile(Kind.SERVICE, full.copy(facts = CarFacts())), tile(Kind.SERVICE, full.copy(service = null)), tile(Kind.DATES, full.copy(dates = listOf(CarDate("A very long name here", Day(2026, 12, 20), Repeats.YEAR))))), 7)
        for ((name, wide, high) in listOf(Triple("wide", 420, 220), Triple("tall", 240, 420))) sheet("widgets-$name", Kind.entries.map { kind -> Bitmap.createBitmap(420, 420, Bitmap.Config.ARGB_8888).also { Canvas(it).drawBitmap(tile(kind, if (kind == Kind.PARKING) full.copy(live = parked) else full, wide = wide, high = high), 0f, 0f, null) } }, 7)
        assertTrue(File("build/pictures/widgets.png").length() > 10_000)
    }
    @Test fun previews() {
        val photo = scenes.render(null, scenes.sample, PhotoLook(), 480); val folder = File("build/previews").apply { mkdirs() }
        for (kind in Kind.entries) folder.resolve("preview_${kind.id}.png").outputStream().use { faces.flat(faces.draw(kind, if (kind == Kind.PARKING) full.copy(live = parked) else full, now, 440, 440, photo, ClockStyle.RING), now).compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
