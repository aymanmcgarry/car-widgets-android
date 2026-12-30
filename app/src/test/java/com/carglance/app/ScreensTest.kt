package com.carglance.app

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.Locale
import java.util.TimeZone

/** Opens every page, writes a picture of it into build/screens, and presses what people press. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h914dp-xhdpi")
class ScreensTest {
    @get:Rule val compose = createComposeRule()
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val now = 1798645260000L
    private lateinit var model: AppModel; private lateinit var purchases: Purchases

    @Before fun open() {
        TimeZone.setDefault(TimeZone.getTimeZone("America/Chicago")); Locale.setDefault(Locale.US); drawsAtOnce = true
        model = AppModel(app); purchases = Purchases(app, model::plusChanged)
        purchases.plans = listOf(Plan(false, "$4.99", "m"), Plan(true, "$19.99", "y"))
        compose.setContent { App(model, purchases, now) }
    }
    private fun picture(name: String) { compose.waitForIdle(); File("build/screens").apply { mkdirs() }.resolve("$name.png").outputStream().use { compose.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) } }
    private fun press(text: String) { compose.onNodeWithText(text).performClick(); compose.waitForIdle() }
    private fun change(work: () -> Unit) { compose.runOnUiThread(work); compose.waitForIdle() }
    private fun wait(until: () -> Boolean) { val end = System.currentTimeMillis() + 20_000; while (!until() && System.currentTimeMillis() < end) { Thread.sleep(20); org.robolectric.shadows.ShadowLooper.idleMainLooper() }; assertTrue(until()); compose.waitForIdle() }
    private fun draft(car: Bitmap? = model.scenes.sample) = Draft(Bitmap.createBitmap(800, 600, Bitmap.Config.ARGB_8888).also { it.eraseColor(-0x8a7560); android.graphics.Canvas(it).drawBitmap(model.scenes.sample, null, android.graphics.Rect(60, 200, 740, 420), null) }, car, Glow.PINK, null, null)

    @Test fun lookAround() {
        picture("01-first"); press("Look around first"); picture("02-home-empty")
        change { model.go(Screen.Settings) }; picture("03-settings"); change { model.back(); model.go(Screen.Place) }; picture("04-place"); change { model.back(); model.go(Screen.News) }; picture("05-news")
        change { model.home(); model.go(Screen.Privacy) }; picture("06-privacy")
    }
    @Test fun savesAPhotoAndUsesEveryPage() {
        change { model.start(); model.javaClass.getDeclaredMethod("fit", Draft::class.java).also { it.isAccessible = true }.invoke(model, draft()) }
        picture("10-fit"); compose.onNodeWithTag("scene-sky").performScrollTo().performClick(); picture("11-fit-sky")
        change { model.path.clear(); model.javaClass.getDeclaredMethod("fit", Draft::class.java).also { it.isAccessible = true }.invoke(model, draft(null)) }; picture("12-fit-no-car")
        change { model.save(draft(), PhotoLook()) }; wait { model.setup.photos.size == 1 }
        assertTrue(model.path.isEmpty()); picture("13-home")
        change { model.open(Kind.PHOTO) }; picture("14-photos"); change { model.go(Screen.Edit(Kind.PHOTO)) }; picture("15-words")
        compose.onNodeWithTag("Your car’s name").performTextInput("Midnight"); press("Save"); assertEquals("Midnight", model.setup.carName)
        change { model.home(); model.open(Kind.DATES) }; picture("16-date"); compose.onAllNodesWithText("Registration")[0].performClick(); press("Save"); assertEquals("Registration", model.setup.dates.single().title)
        change { model.home(); model.open(Kind.DATES) }; picture("17-dates"); compose.onNodeWithText("Color").performScrollTo()
        change { model.home(); model.open(Kind.DRIVE) }; press("Start drive"); picture("18-drive"); assertTrue(model.setup.live.driveStart != null); press("Stop drive"); assertTrue(model.setup.live.driveEnd != null)
        change { model.home(); model.open(Kind.PARKING) }; compose.onNodeWithTag("Where is your car?").performTextInput("Level 3, C12"); press("2h"); picture("19-parking"); press("Save"); assertEquals("Level 3, C12", model.setup.live.spot)
        change { model.home(); model.open(Kind.CLOCK) }; picture("20-clock")
        change { model.home(); model.open(Kind.SERVICE) }; picture("21-card"); change { model.home(); model.open(Kind.WEATHER) }; picture("22-weather")
        change { model.home(); model.openPlus() }; picture("23-plus"); assertTrue(model.sawPlus)
        change { model.back(); model.go(Screen.Settings) }; picture("24-settings"); assertTrue(model.writtenOut.startsWith("Midnight\nRegistration: "))
        compose.onNodeWithText("Delete everything I made").performScrollTo().performClick(); press("Delete"); assertEquals(Setup(), model.setup); wait { app.filesDir.walk().none { it.extension == "jpg" || it.extension == "png" } }
    }
    @Test fun whatPlusOpens() {
        change { model.start(); model.save(draft(), PhotoLook()) }; wait { model.setup.photos.size == 1 }
        change { model.openPlus(Kind.SERVICE); model.plusChanged(true) }; picture("30-after-buying"); assertTrue(model.path.last() is Screen.Edit)
        compose.onNodeWithTag("At what mileage?").performScrollTo().performTextInput("62,500"); press("Save"); assertEquals(62_500, model.setup.service?.mileage)
        picture("31-home-plus"); change { model.save(draft(), PhotoLook(Backdrop.COAST)) }; wait { model.setup.photos.size == 2 }
        change { model.open(Kind.PHOTO) }; picture("32-photos-plus"); change { purchases.renews = false; model.home(); model.go(Screen.Settings) }; picture("33-settings-plus")
        change { model.home(); model.plusChanged(false) }; assertEquals("Nothing is deleted", 2, model.setup.photos.size); assertEquals(1, model.setup.shownPhotos.size); assertTrue(model.setup.service != null); assertFalse(model.justGotPlus)
        change { model.go(Screen.Place) }; picture("34-place-free")
    }
    @Test fun aReviewerGetsPlusWithTheCode() {
        REVIEW_CODE = fingerprint("TESTCODE"); change { model.start(); model.go(Screen.Settings) }
        fun enter(code: String) { compose.onNodeWithText("Your version").performTouchInput { longClick() }; compose.waitForIdle(); compose.onNodeWithTag("Reviewer code").performTextReplacement(code); press("Use code") }
        enter("wrong"); assertFalse(model.setup.hasPlus); assertEquals("This code does not work.", model.message); change { model.message = null }
        enter("test-code"); assertTrue(model.setup.hasPlus); change { model.message = null }
        change { model.plusChanged(false) }; assertTrue("Google Play saying there is no plan does not turn it off", model.setup.hasPlus)
    }
    @Test @Config(fontScale = 2f, qualifiers = "w320dp-h640dp-xhdpi") fun largeLettersOnASmallPhone() {
        picture("40-first-small"); change { model.start() }; picture("41-home-small"); change { model.openPlus() }; picture("42-plus-small"); change { model.back(); model.open(Kind.PARKING) }; picture("43-parking-small"); change { model.back(); model.open(Kind.CLOCK) }; picture("44-clock-small"); change { model.back(); model.go(Screen.Settings) }; picture("45-settings-small")
    }
    @Test @Config(qualifiers = "w1280dp-h800dp-mdpi") fun onATablet() { change { model.start() }; picture("50-home-tablet"); change { model.openPlus() }; picture("51-plus-tablet") }
}
