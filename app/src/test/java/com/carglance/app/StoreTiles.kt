package com.carglance.app

import android.app.Application
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale
import java.util.TimeZone

/** The app's own scenes and widgets as separate pictures, for the store page. */
@RunWith(RobolectricTestRunner::class)
class StoreTiles {
    @Test fun draw() {
        TimeZone.setDefault(TimeZone.getTimeZone("America/Chicago")); Locale.setDefault(Locale.US)
        val app = ApplicationProvider.getApplicationContext<Application>(); val scenes = Scenes(app); val faces = Faces(app)
        val folder = File("build/pictures/store").apply { mkdirs() }
        fun save(name: String, picture: Bitmap) = folder.resolve("$name.png").outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val now = LocalDateTime.of(2027, 1, 14, 18, 9).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        for (scene in Backdrop.entries) save("scene-${scene.id}", scenes.render(scenes.sample, scenes.sample, PhotoLook(scene, Glow.SKY), 600))
        for (part in DayPart.entries) save("sky-${part.name.lowercase()}", scenes.render(scenes.sample, scenes.sample, PhotoLook(Backdrop.SKY, Glow.SKY), 1000, part))
        val glows = listOf(Glow.PINK, Glow.SKY, Glow.ORANGE, Glow.MINT, Glow.VIOLET, Glow.WHITE, Glow.SKY, Glow.ORANGE)
        ClockStyle.entries.forEachIndexed { i, style -> save("clock-$i", faces.flat(faces.draw(Kind.CLOCK, Setup(true, glow = glows[i % 8]), now, 500, 500, style = style), now)) }
        val coast = scenes.render(scenes.sample, scenes.sample, PhotoLook(Backdrop.COAST), 720)
        val full = Setup(true, "Midnight", service = ServiceNote("", 62_500), facts = CarFacts("35 psi", "33 psi", "Unleaded", "6 ft 8 in"), dates = listOf(CarDate("Registration", Day(2027, 1, 26), Repeats.YEAR)),
            widgetGlow = mapOf(Kind.DRIVE to Glow.MINT, Kind.PARKING to Glow.ORANGE, Kind.SERVICE to Glow.ORANGE, Kind.DATES to Glow.PINK), glow = Glow.SKY,
            weather = Forecast(now, List(12) { Forecast.Hour(now / HOUR * HOUR + it * HOUR, 7.0, if (it < 3) Sky.RAIN else Sky.CLOUDS) }), live = Live(driveStart = now - 47 * MINUTE))
        for (kind in Kind.entries) save("widget-${kind.id}", faces.flat(faces.draw(kind, if (kind == Kind.PARKING) full.copy(live = Live().park("Level 3, C12", now - 18 * MINUTE, now + 102 * MINUTE)) else full, now, 600, 600, coast), now))
    }
}
