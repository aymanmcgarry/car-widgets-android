package com.carglance.app

import android.app.Application
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.io.File
import java.util.regex.Pattern

/** What only a phone can prove: finding the car, the weather over the internet, and widgets on the Home Screen. */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class RealPhoneTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val tools = InstrumentationRegistry.getInstrumentation()
    private val app = tools.targetContext.applicationContext as Application
    private val phone = UiDevice.getInstance(tools)
    private val model get() = ViewModelProvider(compose.activity)[AppModel::class.java]

    private fun shell(command: String) = ParcelFileDescriptor.AutoCloseInputStream(tools.uiAutomation.executeShellCommand(command)).use { it.readBytes().decodeToString() }
    private fun picture(name: String) { phone.waitForIdle(); Thread.sleep(700); shell("mkdir -p /sdcard/Pictures/test"); shell("screencap -p /sdcard/Pictures/test/$name.png") }
    private fun carPhoto(): Uri { val file = File(app.cacheDir, "car.jpg"); tools.context.assets.open("car.jpg").use { from -> file.outputStream().use(from::copyTo) }; return Uri.fromFile(file) }
    private fun wait(what: String, seconds: Int = 30, until: () -> Boolean) { val end = System.currentTimeMillis() + seconds * 1000; while (!until()) { assertTrue(what, System.currentTimeMillis() < end); Thread.sleep(50) } }

    @Test fun a_findsTheCarInAPhoto() {
        val maker = PhotoMaker(app); val photo = maker.open(carPhoto())!!
        val start = System.currentTimeMillis(); val draft = maker.prepare(photo); val time = System.currentTimeMillis() - start
        val car = draft.car; assertNotNull("No car found", car); car!!
        File(app.filesDir, "cut.png").outputStream().use { car.compress(Bitmap.CompressFormat.PNG, 100, it) }
        shell("mkdir -p /sdcard/Pictures/test"); tools.sendStatus(0, android.os.Bundle().apply { putString("stream", "\nCut-out: ${car.width} x ${car.height} in $time ms\n") })
        val wide = photo.width * 0.661f // measured in the photo
        assertEquals("As wide as the car", wide, car.width.toFloat(), wide * 0.02f); assertEquals("As high as the car", photo.height * 0.202f, car.height.toFloat(), wide * 0.02f)
        val again = maker.cutOut(photo, 0.5f to 0.6f)!!; assertEquals("A tap on the car finds the same", car.width.toFloat(), again.width.toFloat(), wide * 0.05f)
    }

    @Test fun b_theWeatherServiceAnswers() {
        assertTrue("No answer from MET Norway", Weather.refresh(app, 29.4, -98.5))
        val weather = Store(app).loadWeather()!!; assertTrue(weather.hours.size > 20); assertNotNull(weather.words(System.currentTimeMillis()) { clockTime(it, false) }); assertTrue(weather.goodUntil > System.currentTimeMillis() - MINUTE)
        Store(app).save(null as Forecast?)
    }

    @Test fun c_aPhotoBecomesAWidgetOnTheHomeScreen() {
        compose.runOnUiThread { model.start(); model.picked(carPhoto()) }
        wait("The photo never opened") { model.draft != null }; compose.waitForIdle(); picture("1-fit")
        compose.onNodeWithText("Looks good").performClick(); wait("The photo was not saved") { model.setup.photos.size == 1 && model.path.isEmpty() }; compose.waitForIdle(); picture("2-home")
        compose.onNodeWithText("Add to my Home Screen").performClick(); compose.waitForIdle(); picture("3-place")
        for ((index, kind) in listOf(Kind.PHOTO, Kind.CLOCK, Kind.DRIVE, Kind.PARKING).withIndex()) {
            compose.onNodeWithTag("add-${kind.id}").performScrollTo().performClick()
            val button = By.text(Pattern.compile("(?i)add automatically|add to home screen"))
            assertNotNull("The phone did not ask about ${kind.id}", phone.wait(Until.findObject(button), 10_000))
            if (index == 0) picture("4-phone-asks")
            // Its question slides in, so the button may have moved since it was found.
            for (again in 1..5) if (runCatching { phone.findObject(button).click() }.isSuccess) break else Thread.sleep(500)
            wait("${kind.id} is not on the Home Screen") { Widgets.isPlaced(app, kind) }; phone.wait(Until.gone(By.text(Pattern.compile("(?i)add automatically|add to home screen"))), 5000)
            tools.targetContext.startActivity(Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); compose.waitForIdle()
        }
        phone.pressHome(); Thread.sleep(3000); picture("5-home-screen")
        // The buttons on the widgets work without opening the app.
        val hour = phone.wait(Until.findObject(By.desc("1 hour")), 5000) ?: run { phone.swipe(phone.displayWidth * 9 / 10, phone.displayHeight / 2, phone.displayWidth / 10, phone.displayHeight / 2, 10); phone.wait(Until.findObject(By.desc("1 hour")), 5000) }
        assertNotNull("No parking widget to see", hour); hour.click(); wait("The meter did not start") { Store(app).loadLive().minutesLeft(System.currentTimeMillis()) in listOf(59, 60) }
        Thread.sleep(2500); picture("6-parked")
        val drive = phone.findObject(By.desc("Start drive")); assertNotNull(drive); drive.click(); wait("The drive did not start") { Store(app).loadLive().driven(System.currentTimeMillis()) != null }
        Thread.sleep(2500); picture("7-driving")
        // Whatever a widget shows, the Home Screen has to survive it.
        for (hours in 1..11) { Store(app).save(Live(driveStart = System.currentTimeMillis() - hours * HOUR)); Widgets.refresh(app); Thread.sleep(700) }
        Store(app).save(Live(driveStart = System.currentTimeMillis())); Widgets.refresh(app); Thread.sleep(2000)
        assertNotNull("The Home Screen went away", phone.wait(Until.findObject(By.descContains("Photo of your car")), 10_000))
    }

    @Test fun d_aPlannedUpdateIsWaiting() {
        val alarms = shell("dumpsys alarm"); assertTrue("Nothing planned", alarms.contains("com.carglance.app/.RefreshReceiver") || alarms.contains("com.carglance.app"))
        val ids = AppWidgetManager.getInstance(app).getAppWidgetIds(Widgets.provider(app, Kind.PHOTO)); assertTrue(ids.isNotEmpty()); Widgets.refresh(app)
    }

    @Test fun e_everyPageOpens() {
        compose.runOnUiThread { model.start() }
        for ((name, screen) in listOf("photos" to Screen.Photos, "clock" to Screen.Edit(Kind.CLOCK), "card" to Screen.Edit(Kind.SERVICE), "date" to Screen.Date(null), "drive" to Screen.Drive, "parking" to Screen.Parking, "weather" to Screen.Weather, "news" to Screen.News, "plus" to Screen.Plus, "settings" to Screen.Settings, "privacy" to Screen.Privacy)) {
            compose.runOnUiThread { model.home(); model.go(screen) }; compose.waitForIdle(); Thread.sleep(2500); picture("page-$name")
        }
        phone.pressBack(); compose.waitForIdle(); assertTrue(model.path.isEmpty()); picture("page-home")
    }
}
