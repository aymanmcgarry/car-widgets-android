package com.carglance.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.google.android.play.core.review.ReviewManagerFactory
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    private val model: AppModel by viewModels()
    private lateinit var purchases: Purchases

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0))
        purchases = Purchases(this, model::plusChanged)
        if (savedInstanceState == null) follow(intent)
        setContent { App(model, purchases) }
    }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); follow(intent) }
    /** A tap on a widget opens the page where it can be changed. */
    private fun follow(intent: Intent?) { intent?.data?.takeIf { it.scheme == "carglance" }?.host?.let(Kind::of)?.let(model::openFromWidget) }
    override fun onResume() { super.onResume(); model.wake(); purchases.refresh() }
    override fun onDestroy() { super.onDestroy(); purchases.close() }
}

@Composable
fun App(model: AppModel, purchases: Purchases, fixedTime: Long? = null) {
    var now by remember { mutableLongStateOf(fixedTime ?: System.currentTimeMillis()) }
    if (fixedTime == null) LaunchedEffect(Unit) { while (true) { delay(MINUTE - System.currentTimeMillis() % MINUTE + 20); now = System.currentTimeMillis() } }
    val density = LocalDensity.current
    CompositionLocalProvider(
        LocalModel provides model, LocalPurchases provides purchases, LocalNow provides now, LocalSora provides rememberSora(),
        // Larger than this, long words no longer fit beside the widgets.
        LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(1.6f)),
    ) {
        MaterialTheme(darkColorScheme(primary = Glow.PINK.color, onPrimary = Night, surface = Card, surfaceContainerHigh = Card, surfaceContainerHighest = ChipBack, onSurface = Ink, onSurfaceVariant = Soft, background = Night, outline = Line)) { Screens(model, purchases) }
    }
}

@Composable
private fun Screens(model: AppModel, purchases: Purchases) {
    val picker = rememberLauncherForActivityResult(PickVisualMedia()) { model.picksPhoto = false; model.picked(it) }
    LaunchedEffect(model.picksPhoto) { if (model.picksPhoto) runCatching { picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) }.onFailure { model.picksPhoto = false } }
    BackHandler(model.path.isNotEmpty()) { model.back() }

    // Without a price there is nothing to show yet, so it waits for another time.
    LaunchedEffect(model.mayShowPlusOnce) {
        if (!model.mayShowPlusOnce) return@LaunchedEffect
        purchases.load()
        // First a moment to see their own widgets again.
        delay(1500)
        if (model.mayShowPlusOnce && purchases.plans.isNotEmpty()) model.openPlus()
    }

    // Google decides whether its question really shows.
    val activity = LocalActivity.current
    LaunchedEffect(model.justFinished) {
        if (model.justFinished == 0 || activity == null) return@LaunchedEffect
        // First a moment to see the result.
        delay(2000)
        if (!model.mayAskForRating) return@LaunchedEffect
        model.askedForRating = true
        val reviews = ReviewManagerFactory.create(activity)
        reviews.requestReviewFlow().addOnSuccessListener { reviews.launchReviewFlow(activity, it) }
    }

    val holder = rememberSaveableStateHolder(); val screen = model.path.lastOrNull(); val place = "${model.path.size} $screen"
    Box(Modifier.fillMaxSize().background(Night)) {
        holder.SaveableStateProvider(place) {
            androidx.compose.runtime.key(place) {
                when (screen) {
                    null -> if (model.started) HomeScreen() else FirstOpenScreen()
                    Screen.Photos -> PhotosScreen()
                    is Screen.Edit -> EditScreen(screen.kind, screen.style)
                    Screen.Dates -> DatesScreen()
                    is Screen.Date -> DateScreen(screen.id)
                    Screen.Weather -> WeatherScreen()
                    Screen.Drive -> DriveScreen()
                    Screen.Parking -> ParkingScreen()
                    Screen.News -> NewsScreen()
                    Screen.Place -> PlaceScreen()
                    Screen.Settings -> SettingsScreen()
                    Screen.Privacy -> PrivacyScreen()
                    Screen.Fit -> model.draft?.let { FitScreen(it) }
                    Screen.Plus -> PlusScreen()
                }
            }
        }
        if (model.isPreparing || purchases.isBusy) Box(Modifier.fillMaxSize().background(Night.copy(alpha = 0.85f)).clickable(enabled = true, indication = null, interactionSource = null) {}, Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                CircularProgressIndicator(color = Ink)
                if (model.isPreparing) Strong(t("Finding your car"))
            }
        }
        (model.message ?: purchases.message)?.let { text -> Notice(text) { model.message = null; purchases.message = null } }
    }
}

@Composable
fun Notice(text: String, onDone: () -> Unit) = AlertDialog(onDone, { TextButton(onDone) { Strong(t("OK"), 16, color = Glow.PINK.color) } }, text = { Words(text, 17) }, containerColor = Card)
@Composable
fun Question(title: String, detail: String?, yes: String, onNo: () -> Unit, onYes: () -> Unit) = AlertDialog(onNo, { TextButton({ onNo(); onYes() }) { Strong(yes, 16, color = Glow.PINK.color) } },
    dismissButton = { TextButton(onNo) { Strong(t("Cancel"), 16) } }, title = { Strong(title, 20) }, text = detail?.let { { Words(it, 16, color = Soft) } }, containerColor = Card)
