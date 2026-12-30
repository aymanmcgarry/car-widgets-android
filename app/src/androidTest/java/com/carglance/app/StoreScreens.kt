package com.carglance.app

import android.app.Application
import android.app.WallpaperManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDate
import java.util.regex.Pattern

/** Takes the screens for the store page on a simulated phone, so they show the real app. Only runs when `ci/phone.sh` asks for it. */
@RunWith(AndroidJUnit4::class)
class StoreScreens {
    private val tools = InstrumentationRegistry.getInstrumentation()
    private val app = tools.targetContext.applicationContext as Application
    private val phone = UiDevice.getInstance(tools)
    private fun shell(command: String) = ParcelFileDescriptor.AutoCloseInputStream(tools.uiAutomation.executeShellCommand(command)).use { it.readBytes().decodeToString() }
    private fun picture(name: String) { phone.waitForIdle(); Thread.sleep(3500); shell("screencap -p /sdcard/Pictures/store/$name.png") }

    @Test fun take() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("store") == "yes")
        shell("mkdir -p /sdcard/Pictures/store")
        for (extra in listOf("enter", "notifications -e visible false", "battery -e level 100 -e plugged false", "network -e wifi show -e level 4 -e fully true", "network -e mobile hide")) shell("am broadcast -a com.android.systemui.demo -e command $extra")
        val now = System.currentTimeMillis(); val store = Store(app); val scenes = Scenes(app); val maker = PhotoMaker(app); val today = LocalDate.now()
        val file = File(app.cacheDir, "car.jpg"); tools.context.assets.open("car.jpg").use { from -> file.outputStream().use(from::copyTo) }
        val draft = maker.prepare(maker.open(Uri.fromFile(file))!!)
        val photo = store.savePhoto(draft, PhotoLook(Backdrop.SKY, Glow.SKY), scenes)!!
        fun day(ahead: Long) = today.plusDays(ahead).let { Day(it.year, it.monthValue, it.dayOfMonth) }
        store.save(Setup(true, "Midnight", photos = listOf(photo), glow = Glow.SKY, widgetGlow = mapOf(Kind.DRIVE to Glow.MINT, Kind.DATES to Glow.PINK),
            dates = listOf(CarDate("Registration", day(12), Repeats.YEAR), CarDate("Oil change", day(48), Repeats.NEVER), CarDate("Insurance", day(96), Repeats.YEAR)),
            service = ServiceNote("", 62_500), facts = CarFacts("35 psi", "33 psi", "Unleaded", "6 ft 8 in")))
        store.save(Live(driveStart = now - 47 * MINUTE))
        store.save(Forecast(now, List(14) { Forecast.Hour(now / HOUR * HOUR + it * HOUR, 7.0, if (it < 3) Sky.RAIN else Sky.CLOUDS) }, 29.4, -98.5, now + 12 * HOUR))
        app.getSharedPreferences("app", 0).edit().putBoolean("started", true).putBoolean("sawPlus", true).putBoolean("askedForRating", true).commit()
        for (kind in listOf(Kind.PHOTO, Kind.DATES, Kind.WEATHER, Kind.DRIVE)) if (!Widgets.isPlaced(app, kind)) {
            ActivityScenario.launch(MainActivity::class.java).use { it.onActivity { page -> Widgets.askToPlace(page, kind) }
                val button = By.text(Pattern.compile("(?i)add automatically|add to home screen")); phone.wait(Until.findObject(button), 15_000)
                for (again in 1..5) if (runCatching { phone.findObject(button).click() }.isSuccess) break else Thread.sleep(500)
                Thread.sleep(2000) }
        }
        Widgets.refresh(app); home("home-plain")
        // A new wallpaper makes some Home Screens start again, so this comes last and waits until the widgets are back.
        wallpaper(); Thread.sleep(8000); home("home")
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var model: AppModel; scenario.onActivity { model = ViewModelProvider(it)[AppModel::class.java] }
            picture("app")
            for ((name, screen) in listOf("dates" to Screen.Dates, "weather" to Screen.Weather, "clock" to Screen.Edit(Kind.CLOCK), "card" to Screen.Edit(Kind.SERVICE), "drive" to Screen.Drive, "news" to Screen.News)) { scenario.onActivity { model.home(); model.go(screen) }; picture(name) }
            scenario.onActivity { model.home(); model.picked(Uri.fromFile(file)) }; Thread.sleep(6000); phone.findObject(By.text("Track day"))?.click(); picture("fit")
        }
    }

    private fun home(name: String) {
        for (again in 1..6) { phone.pressHome(); if (phone.wait(Until.hasObject(By.descContains("Photo of your car")), 10_000) == true) break else println("The Home Screen is not there yet") }
        picture(name)
    }

    private fun wallpaper() = runCatching {
        tools.uiAutomation.adoptShellPermissionIdentity(android.Manifest.permission.SET_WALLPAPER)
        val picture = Bitmap.createBitmap(1080, 2400, Bitmap.Config.ARGB_8888)
        Canvas(picture).drawPaint(Paint().also { it.shader = LinearGradient(0f, 0f, 700f, 2400f, intArrayOf(argb(0x0D0A30), argb(0x3A1F8F), argb(0xB03A86)), null, Shader.TileMode.CLAMP) })
        WallpaperManager.getInstance(app).setBitmap(picture); tools.uiAutomation.dropShellPermissionIdentity()
    }.onFailure { println("No wallpaper: $it") }
}
