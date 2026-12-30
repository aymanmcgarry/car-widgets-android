package com.carglance.app

import android.app.Application
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import java.util.Locale
import java.security.MessageDigest
import java.time.LocalDate
import java.util.concurrent.Executors

sealed interface Screen {
    data object Photos : Screen
    data class Edit(val kind: Kind, val style: ClockStyle? = null) : Screen
    data object Dates : Screen
    data class Date(val id: String?) : Screen
    data object Weather : Screen
    data object Drive : Screen
    data object Parking : Screen
    data object News : Screen
    data object Place : Screen
    data object Settings : Screen
    data object Privacy : Screen
    data object Fit : Screen
    data object Plus : Screen
}

/** The one place the app reads and changes what the person has set up. State is only touched on the main thread. */
class AppModel(app: Application) : AndroidViewModel(app) {
    private val context: Context get() = getApplication()
    val store = Store(app)
    val scenes = Scenes(app)
    val faces = Faces(app)
    private val maker = PhotoMaker(app)
    private val main = Handler(Looper.getMainLooper())
    /** Photos and files, one after the other. */
    private val worker = Executors.newSingleThreadExecutor()
    private val settings = app.getSharedPreferences("app", Context.MODE_PRIVATE)

    var setup by mutableStateOf(store.load()); private set
    val path = mutableStateListOf<Screen>()
    var started by mutableStateOf(settings.getBoolean("started", false)); private set
    /** True from the first time the person sees Plus with its price, however they got there. */
    var sawPlus: Boolean get() = settings.getBoolean("sawPlus", false); set(value) = settings.edit().putBoolean("sawPlus", value).apply()

    /** Goes up each time the person finishes something: a photo that looks good, or a date that is done. */
    var justFinished by mutableIntStateOf(0); private set
    private var finishedCount: Int get() = settings.getInt("finished", 0); set(value) = settings.edit().putInt("finished", value).apply()
    var askedForRating: Boolean get() = settings.getBoolean("askedForRating", false); set(value) = settings.edit().putBoolean("askedForRating", value).apply()
    /** Plus was open since the app started, so this is no time to ask for a rating too. */
    private var openedPlus = false
    /** Google's own rating question comes once, right after the third thing they finish. Never next to Plus or during a task. */
    val mayAskForRating get() = started && !askedForRating && finishedCount >= 3 && !openedPlus && (sawPlus || setup.hasPlus) && path.lastOrNull().let { it == null || it == Screen.Dates } && draft == null && !picksPhoto && !isPreparing && message == null
    private fun finishedSomething() { finishedCount++; justFinished++ }

    var draft by mutableStateOf<Draft?>(null); private set
    var isPreparing by mutableStateOf(false); private set
    var isSaving by mutableStateOf(false); private set
    var message by mutableStateOf<String?>(null)
    /** Set right after a purchase, so the main screen can say so. */
    var justGotPlus by mutableStateOf(false)
    /** The widget the person was looking at when they opened Plus. */
    var wanted: Kind? = null
    /** Goes up when a saved picture changes, so what is on the screen is drawn again. */
    var pictures by mutableIntStateOf(0); private set
    /** Set to open Android's photo picker, which `MainActivity` owns. */
    var picksPhoto by mutableStateOf(false)
    var placed by mutableStateOf(emptySet<Kind>()); private set

    private fun inBackground(work: () -> Unit) = worker.execute(work)
    private fun onMain(work: () -> Unit) { main.post(work) }

    fun start() { started = true; settings.edit().putBoolean("started", true).apply() }

    /** Someone may have tapped a widget, or placed one, while the app was away. */
    fun wake() {
        setup = setup.copy(live = store.loadLive(), weather = store.loadWeather())
        placed = Kind.entries.filter { Widgets.isPlaced(context, it) }.toSet()
        Widgets.refreshSoon(context)
    }

    fun update(change: (Setup) -> Setup): Boolean {
        val next = change(setup)
        if (next == setup) return true
        setup = next
        if (!next.hasPlus) justGotPlus = false
        val isSaved = store.save(next)
        if (!isSaved) message = t("Your phone is full. Your last change could not be saved. Free up some space and try again.")
        Widgets.refreshSoon(context)
        return isSaved
    }

    /** Starts or ends a drive or a parking spot. A widget may have changed it a moment ago, so it is read again first. */
    fun updateLive(change: (Live) -> Live) {
        val live = change(store.loadLive())
        setup = setup.copy(live = live)
        if (!store.save(live)) message = t("Your phone is full. Your last change could not be saved. Free up some space and try again.")
        Widgets.refreshSoon(context, listOf(Kind.DRIVE, Kind.PARKING))
    }

    /** Marks a date as done. One that comes back moves to its next time. */
    fun finish(id: String) { if (update { it.finish(id, today()) }) finishedSomething() }

    /** Where the person changes a widget. */
    fun open(kind: Kind) {
        if (kind == Kind.PHOTO && setup.shownPhotos.isEmpty()) { picksPhoto = true; return }
        go(when (kind) {
            Kind.PHOTO -> Screen.Photos
            Kind.DATES -> if (setup.dates.isEmpty()) Screen.Date(null) else Screen.Dates
            Kind.DRIVE -> Screen.Drive
            Kind.PARKING -> Screen.Parking
            Kind.WEATHER -> Screen.Weather
            Kind.CLOCK, Kind.SERVICE -> Screen.Edit(kind)
        })
    }
    /** A second quick tap on a page that is already open does nothing. */
    fun go(screen: Screen) { if (path.lastOrNull() != screen) path.add(screen) }
    fun back() { if (path.removeLastOrNull() == Screen.Fit) draft = null }
    fun home() { path.clear(); draft = null }
    /** A tap on a widget opens its page, unless someone is in the middle of a photo. */
    fun openFromWidget(kind: Kind) { if (started && draft == null) { path.clear(); if (kind != Kind.PHOTO || setup.shownPhotos.isNotEmpty()) open(kind) } }

    fun openPlus(kind: Kind? = null) { wanted = kind; openedPlus = true; go(Screen.Plus) }

    /** Plus opens by itself once ever, on the main screen, after the first widget is in place. Never while someone is busy. */
    val mayShowPlusOnce get() = started && !sawPlus && !setup.hasPlus && path.isEmpty() && draft == null && !picksPhoto && !isPreparing && message == null && placed.isNotEmpty()

    /** Google's reviewers cannot pay, so a code opens Plus for them. Only its fingerprint is in here. */
    private var isReviewer: Boolean get() = settings.getBoolean("isReviewer", false); set(value) = settings.edit().putBoolean("isReviewer", value).apply()
    fun useCode(text: String) {
        val code = text.uppercase(Locale.ROOT).filter { it in 'A'..'Z' || it in '0'..'9' }
        if (fingerprint(code) != REVIEW_CODE) { message = t("This code does not work."); return }
        isReviewer = true
        plusChanged(true)
        message = t("Plus is on.")
    }

    fun plusChanged(isPaid: Boolean) {
        val hasPlus = isPaid || isReviewer
        if (hasPlus == setup.hasPlus) return
        update { it.copy(hasPlus = hasPlus) }
        if (!hasPlus || path.lastOrNull() != Screen.Plus) return
        path.removeLastOrNull()
        // They paid for this scene, so they come back to it and can save it right away. An empty widget can be filled in.
        if (path.lastOrNull() == Screen.Fit) return
        justGotPlus = true
        val wanted = wanted
        path.clear()
        if (wanted != null && wanted.needsPlus && setup.isUnset(wanted)) open(wanted)
    }

    // Photos

    fun picked(uri: Uri?) {
        if (uri == null || isPreparing) return
        isPreparing = true
        inBackground {
            val ready = maker.open(uri)?.let(maker::prepare)
            onMain { isPreparing = false; if (ready == null) message = t("That photo could not be opened. Please pick a different one.") else fit(ready) }
        }
    }
    private fun fit(ready: Draft) { draft = ready; path.remove(Screen.Fit); path.add(Screen.Fit) }

    /** The person tapped on their car, because it was not found or something else was. */
    fun find(x: Float, y: Float) {
        val now = draft ?: return
        if (isPreparing) return
        isPreparing = true
        inBackground {
            val car = maker.cutOut(now.photo, x to y)
            onMain { isPreparing = false; if (car == null) message = t("No car was found there. Try the middle of your car.") else if (draft === now) draft = Draft(now.photo, car, PhotoMaker.suggestGlow(car), now.saved, now.look) }
        }
    }

    /** Opens a photo from the app again, maybe with another scene already chosen. */
    fun change(name: String, scene: Backdrop? = null) = inBackground {
        val opened = store.openDraft(name)
        onMain {
            if (opened == null) picksPhoto = true
            else fit(if (scene != null && opened.car != null) Draft(opened.photo, opened.car, opened.suggestedGlow, opened.saved, (opened.look ?: PhotoLook()).copy(scene = scene)) else opened)
        }
    }

    /** Adds a photo, or saves a changed one in its place. Without Plus it takes the place of the current one. */
    fun save(draft: Draft, look: PhotoLook) {
        if (isSaving) return
        isSaving = true
        inBackground {
            val name = store.savePhoto(draft, look, scenes)
            onMain {
                isSaving = false
                if (name == null) { message = t("The photo could not be saved. Your phone may be out of space."); return@onMain }
                val old = setup.photos
                update { now ->
                    now.copy(glow = look.glow, photos = when {
                        draft.saved in now.photos -> now.photos.map { if (it == draft.saved) name else it }
                        now.hasPlus -> (listOf(name) + now.photos).take(Setup.MAX_PHOTOS)
                        // Extra photos from an earlier plan stay on the phone.
                        else -> listOf(name) + now.photos.drop(1)
                    })
                }
                val gone = old - setup.photos.toSet()
                inBackground { gone.forEach(store::deletePhoto) }
                pictures++
                start(); home(); finishedSomething()
            }
        }
    }

    fun removePhoto(name: String) { update { it.copy(photos = it.photos - name) }; inBackground { store.deletePhoto(name) }; pictures++; if (setup.photos.isEmpty()) home() }

    /** Puts the finished pictures in the phone's own gallery. Free for everyone, also for photos that only show with Plus. */
    fun savePicturesToGallery() {
        val names = setup.photos
        inBackground {
            val isSaved = names.all { name -> runCatching {
                val files = context.contentResolver
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, "Carglance-${name.take(8)}.jpg"); put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
                    put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Carglance")
                }
                val place = files.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)!!
                files.openOutputStream(place)!!.use { out -> store.picture(name, System.currentTimeMillis(), true).inputStream().use { it.copyTo(out) } }
            }.isSuccess }
            onMain { message = if (!isSaved) t("Not everything could be saved. Your phone may be out of space.") else if (names.size == 1) t("Your picture is in your gallery.") else t("Your pictures are in your gallery.") }
        }
    }

    /** The car of the first photo without its background, for previews. The sample car before there is one. */
    fun previewCar(ready: (Bitmap) -> Unit) = inBackground { val car = setup.shownPhotos.firstOrNull()?.let(store::openDraft)?.car ?: scenes.sample; onMain { ready(car) } }

    // The weather

    enum class WeatherState { IDLE, CHECKING, FAILED, OFF, NO_PLACE }
    var weatherState by mutableStateOf(WeatherState.IDLE); private set

    /** Brings the weather up to date, if the last answer is old. */
    fun checkWeather() {
        if (weatherState == WeatherState.CHECKING) return
        if (!Weather.mayAskWhere(context)) { if (setup.weather != null) weatherState = WeatherState.OFF; return }
        weatherState = WeatherState.CHECKING
        inBackground {
            val last = store.loadWeather(); val place = Weather.place(context) ?: last?.let { it.latitude to it.longitude }; val now = System.currentTimeMillis()
            val result = when {
                place == null -> WeatherState.NO_PLACE
                last != null && !last.isOld(now, Weather.isFar(last, place.first, place.second)) -> WeatherState.IDLE
                Weather.refresh(context, place.first, place.second) -> WeatherState.IDLE
                else -> WeatherState.FAILED
            }
            val weather = store.loadWeather()
            Widgets.refresh(context, listOf(Kind.WEATHER))
            onMain { weatherState = result; setup = setup.copy(weather = weather) }
        }
    }
    fun placeAnswered(isAllowed: Boolean) { if (isAllowed) checkWeather() else weatherState = WeatherState.OFF }

    // Everything the person made

    val hasMadeSomething get() = setup.copy(hasPlus = false) != Setup()
    /** Everything typed as plain text, to keep outside the app. Free, also for what only shows with Plus. */
    val writtenOut get() = (listOf(setup.carName) +
        setup.dates.sortedBy { it.day.date() }.map { "${it.title}: ${it.day.long()}" + if (it.repeats == Repeats.NEVER) "" else " (${it.repeats.title})" } +
        listOfNotNull(setup.service?.let { note -> "${note.shownTitle}: " + listOfNotNull(note.mileage?.let { "${grouped(it)} ${note.unit}" }, note.day?.long()).joinToString(", ") }) +
        setup.facts.rows.map { "${it.first}: ${it.second}" } + setup.live.spot).filter { it.isNotEmpty() }.joinToString("\n")

    /** Plus stays on for people who pay. */
    fun deleteEverything() {
        val photos = setup.photos
        store.save(null as Forecast?); store.save(Live())
        update { Setup(hasPlus = it.hasPlus) }
        inBackground { photos.forEach(store::deletePhoto) }
        weatherState = WeatherState.IDLE
        pictures++
        Widgets.refreshSoon(context)
    }

    fun today(): LocalDate = LocalDate.now()
}

internal var REVIEW_CODE = "e96bb3495c908a0733850933e3c75fbde83d17beac5e76fec30f18b8e39e1869"
internal fun fingerprint(text: String) = MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }
