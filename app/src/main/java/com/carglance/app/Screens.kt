package com.carglance.app

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.material3.AlertDialog
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Locale

object Links {
    const val CREDITS = "https://jobcatcherapp.com/credits"
    const val TERMS = "https://jobcatcherapp.com/terms/carglance-android"
    const val PRIVACY = "https://jobcatcherapp.com/privacy/carglance-android"
    const val SUPPORT = "https://jobcatcherapp.com/support/carglance-android"
}
private fun Context.browse(link: String) { try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link))) } catch (_: ActivityNotFoundException) {} }

// First open and the main screen

@Composable
fun FirstOpenScreen() {
    val model = LocalModel.current
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.weight(1f).widthIn(max = 640.dp).verticalScroll(rememberScrollState())) {
            Box {
                Hero(null, Glow.PINK, 440.dp)
                Heading(t("Your car, glowing on your phone"), Modifier.padding(28.dp, 30.dp), 40)
            }
            Quiet(t("Turn one photo into widgets for your Home Screen."), 18, Modifier.padding(28.dp, 8.dp))
        }
        Column(Modifier.widthIn(max = 640.dp).padding(24.dp, 8.dp, 24.dp, 12.dp), Arrangement.spacedBy(4.dp)) {
            MainButton(t("Choose a photo")) { model.picksPhoto = true }
            QuietButton(t("Look around first")) { model.start() }
        }
    }
}

@Composable
fun HomeScreen() {
    val model = LocalModel.current; val setup = model.setup; val now = LocalNow.current
    val first = setup.shownPhotos.firstOrNull()
    val hero = remember(first, DayPart.at(now), model.pictures) { first?.let { model.store.open(it, now, true) } }
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.weight(1f).widthIn(max = 640.dp).verticalScroll(rememberScrollState())) {
            Box {
                Hero(hero, setup.glow, 300.dp)
                Row(Modifier.fillMaxWidth().padding(26.dp, 8.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    Heading(if (model.justGotPlus) t("Plus is on") else setup.carName.ifEmpty { t("Your widgets") }, Modifier.weight(1f), 30)
                    RoundButton(R.drawable.ic_settings, t("Settings")) { model.go(Screen.Settings) }
                }
            }
            Column(Modifier.padding(horizontal = 24.dp)) {
                for (kind in Kind.entries) { HomeRow(kind); Divider() }
                val drop = Drop.newest
                Row(Modifier.fillMaxWidth().clickable { model.go(Screen.News) }.padding(vertical = 11.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
                    SceneTile(drop.scene, model.scenes.sample, setup.glow, 78.dp)
                    Column(Modifier.weight(1f)) { Strong(t("New in this version"), 19); Quiet(t("%s and the %s clock", drop.scene.title, drop.clock.title)) }
                    Arrow()
                }
            }
        }
        Row(Modifier.widthIn(max = 640.dp).padding(24.dp, 10.dp, 24.dp, 12.dp), Arrangement.spacedBy(12.dp)) {
            if (first != null || model.justGotPlus) MainButton(t("Add to my Home Screen")) { model.go(Screen.Place) }
            else {
                MainButton(t("Add photo"), Modifier.weight(1f)) { model.picksPhoto = true }
                MainButton(t("Use the clock"), Modifier.weight(1f), Second, Ink) { model.go(Screen.Place) }
            }
        }
    }
}

/** Locked widgets show what they would look like. One that is empty shows a plus, because an example would look like a real deadline. */
@Composable
private fun HomeRow(kind: Kind) {
    val model = LocalModel.current; val setup = model.setup; val now = LocalNow.current
    // With large letters there is no room beside the name.
    val isTight = LocalDensity.current.fontScale > 1.3f
    val status = @Composable { Strong(if (setup.hasPlus) t("On") else if (kind.needsPlus) t("Plus") else t("Free"), 15, color = if (setup.isLocked(kind)) Glow.ORANGE.color else Soft) }
    Row(Modifier.fillMaxWidth().testTag("row-${kind.id}").clickable { model.open(kind) }.padding(vertical = 11.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
        if (!setup.isLocked(kind) && setup.isUnset(kind)) Box(Modifier.size(78.dp).clip(RoundedCornerShape(14.dp)).background(Color(argb(WIDGET_BACK))), Alignment.Center) { Symbol(R.drawable.ic_add, 24.dp) }
        else WidgetTile(kind, if (setup.isLocked(kind)) example(setup, now) else setup, 78.dp, if (setup.shownPhotos.isEmpty()) samplePicture() else null)
        Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) { Strong(kind.title, 19, lines = 1); Quiet(detail(kind, setup, now, model.faces.uses24Hours)); if (isTight) status() }
        if (!isTight) status()
        Arrow()
    }
}

/** What a Plus widget looks like, for people who have not filled it in. */
fun example(setup: Setup, now: Long) = setup.copy(
    hasPlus = true, weather = setup.weather?.takeIf { it.hour(now) != null } ?: Forecast(now, List(12) { Forecast.Hour(now / HOUR * HOUR + it * HOUR, if (it < 3) 7.0 else 8.0, if (it < 3) Sky.RAIN else Sky.CLOUDS) }),
    service = setup.service ?: if (setup.facts.isEmpty) ServiceNote("", 62_500) else null,
    facts = if (setup.service == null && setup.facts.isEmpty) CarFacts("35 psi", "33 psi") else setup.facts,
)
/** The sample car in the free scene, where someone's own photo will be. */
@Composable
fun samplePicture(): Bitmap { val model = LocalModel.current; val glow = model.setup.glow; return remember(glow) { model.scenes.render(null, model.scenes.sample, PhotoLook(glow = glow), 480) } }

private fun detail(kind: Kind, setup: Setup, now: Long, is24: Boolean): String {
    val live = setup.live
    return when (kind) {
        Kind.PHOTO -> if (setup.shownPhotos.isEmpty()) t("Add your car") else if (setup.shownPhotos.size > 1) t("%d photos taking turns", setup.shownPhotos.size) else t("With the time, date and name")
        Kind.CLOCK -> if (setup.shownClockStyle == ClockStyle.RING) t("Fills through the day") else t("%s style", setup.shownClockStyle.title)
        Kind.DATES -> setup.nextDate(LocalDate.now())?.title ?: t("Add a date")
        Kind.DRIVE -> if (live.driven(now) == null) t("Says when to take a break") else t("Driving since %s", clockTime(live.driveStart!!, is24))
        Kind.PARKING -> live.spot.ifEmpty { live.meter(now)?.let { t("Until %s", clockTime(it, is24)) } ?: t("Your spot and the meter") }
        Kind.SERVICE -> if (setup.isLocked(kind) || setup.isUnset(kind)) t("Next service, tires, fuel and height") else setup.service?.shownTitle ?: t("Tires, fuel and height")
        Kind.WEATHER -> setup.weather?.takeIf { !setup.isLocked(kind) }?.words(now) { clockTime(it, is24) } ?: t("Your car in the rain or the sun")
    }
}
// Photos

@Composable
fun PhotosScreen() {
    val model = LocalModel.current; val setup = model.setup
    var removing by remember { mutableStateOf<String?>(null) }
    val isFull = setup.photos.size >= Setup.MAX_PHOTOS
    Page(t("Photo"), { MainButton(if (!setup.hasPlus) t("Change photo") else if (isFull) t("All %d photos added", Setup.MAX_PHOTOS) else t("Add a photo"), enabled = !setup.hasPlus || !isFull) { model.picksPhoto = true } }) {
        Column(Modifier.fillMaxWidth().padding(top = 40.dp), Arrangement.spacedBy(24.dp), Alignment.CenterHorizontally) {
            WidgetTile(Kind.PHOTO, setup, 230.dp, isShining = true)
            Spacer(Modifier.height(2.dp))
            if (!setup.hasPlus) setup.shownPhotos.firstOrNull()?.let { photo -> QuietButton(t("Change the scene or fit")) { model.change(photo) } }
            BigRow(t("Time, date and name"), t("Choose what stands on your photo")) { model.go(Screen.Edit(Kind.PHOTO)) }
            if (setup.hasPlus) Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Quiet(if (setup.photos.size > 1) t("Your photos take turns, one an hour. Tap one to change its scene or fit.") else t("Add more and they take turns, one an hour. Tap a photo to change its scene or fit."), 16)
                for (pair in setup.photos.chunked(2)) Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    for (name in pair) Box(Modifier.weight(1f).aspectRatio(1f).clip(RoundedCornerShape(30.dp)).background(Card).clickable(onClickLabel = t("Change")) { model.change(name) }) {
                        Drawn(name, model.pictures, modifier = Modifier.fillMaxSize(), label = t("Photo of your car")) { model.store.open(name, System.currentTimeMillis()) }
                        Box(Modifier.align(Alignment.TopEnd).padding(6.dp)) { RoundButton(R.drawable.ic_close, t("Remove photo"), Night.copy(alpha = 0.75f)) { removing = name } }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            } else BigRow(t("Add up to %d photos", Setup.MAX_PHOTOS), t("They take turns, one an hour"), isPlus = true) { model.openPlus(Kind.PHOTO) }
        }
    }
    removing?.let { name -> Question(t("Remove this photo from your widget?"), t("The one in your gallery stays."), t("Remove photo"), { removing = null }) { model.removePhoto(name) } }
}

@Composable
private fun BigRow(title: String, detail: String, isPlus: Boolean = false, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Card).clickable(onClick = onClick).padding(18.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
    Column(Modifier.weight(1f)) { Strong(title); Quiet(detail) }
    if (isPlus) Strong(t("Plus"), 15, color = Glow.ORANGE.color)
    Arrow()
}

@Composable
fun FitScreen(draft: Draft) {
    val model = LocalModel.current
    var look by remember(draft) { mutableStateOf((draft.look ?: PhotoLook(if (draft.car == null) null else Backdrop.NIGHT, draft.suggestedGlow)).let { if (draft.car == null) it.copy(scene = null) else it }) }
    // The time of day the preview shows, for the sky that follows the clock.
    var part by remember { mutableStateOf(DayPart.at(System.currentTimeMillis())) }
    val needsPlus = !model.setup.hasPlus && look.scene?.needsPlus == true
    Page(t("Fit your photo"), {
        if (needsPlus) {
            Quiet(t("This scene is part of Plus. The ones without a lock are free."), align = TextAlign.Center)
            MainButton(t("Use it with Plus"), fill = Glow.PINK.color) { model.openPlus(Kind.PHOTO) }
        } else MainButton(if (model.isSaving) t("Saving") else t("Looks good"), enabled = !model.isSaving) { model.save(draft, look) }
    }) {
        val current by rememberUpdatedState(look)
        Box(Modifier.fillMaxWidth(0.82f).align(Alignment.CenterHorizontally).aspectRatio(1f).clip(RoundedCornerShape(24.dp)).background(Card).testTag("fit")
            .pointerInput(draft) {
                detectTransformGestures { _, pan, zoom, _ -> look = current.copy(zoom = current.zoom * zoom, x = current.x + pan.x / size.width, y = current.y + pan.y / size.height).keptInside(draft.photo, draft.car != null) }
            }
            // On the photo with its own background, a tap shows where the car is.
            .then(if (look.scene == null) Modifier.pointerInput(draft) { detectTapGestures { spot ->
                val fill = size.width / minOf(draft.photo.width, draft.photo.height).toFloat() * current.zoom
                val wide = draft.photo.width * fill; val high = draft.photo.height * fill
                model.find(((spot.x - (size.width - wide) / 2 - current.x * size.width) / wide).coerceIn(0f, 1f), ((spot.y - (size.height - high) / 2 - current.y * size.height) / high).coerceIn(0f, 1f))
            } } else Modifier)) {
            Drawn(draft, look, part, modifier = Modifier.fillMaxSize(), label = t("Your photo in the widget")) { model.scenes.render(draft.photo, draft.car, look, 640, part) }
        }
        Quiet(if (look.scene == null) t("Tap your car to cut it out. Drag or pinch to fit.") else t("Drag or pinch to fit"), 16, Modifier.fillMaxWidth().padding(vertical = 14.dp), TextAlign.Center)
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Card).padding(18.dp), Arrangement.spacedBy(14.dp)) {
            if (draft.car == null) Quiet(t("No car was found in this photo, so your background stays. Tap your car in the photo, or pick a photo of the whole car."))
            else {
                Heading(t("Scene"), size = 17)
                val all = listOf(null) + Backdrop.entries
                SideScroll(12.dp, 18.dp) {
                    for (pair in all.chunked(2)) Column(verticalArrangement = Arrangement.spacedBy(14.dp)) { for (scene in pair) SceneChoice(scene, draft, look, model.setup.hasPlus) { look = (if ((scene == null) != (look.scene == null)) look.copy(zoom = 1f, x = 0f, y = 0f) else look).copy(scene = scene) } }
                }
                if (look.scene == Backdrop.SKY) {
                    Quiet(t("The sky over your car follows the time of day."))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { for (time in DayPart.entries) Chip(time.title, part == time, Modifier.weight(1f), size = 13) { part = time } }
                }
                if (look.scene?.hasTwoViews == true) {
                    val shown = look.view ?: CarView.of(draft.car.width, draft.car.height)
                    Quiet(t("How does your car stand in the photo?"))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { for (view in CarView.entries) Chip(if (view == CarView.SIDE) t("From the side") else t("From the front"), view == shown, Modifier.weight(1f), size = 14) { look = look.copy(view = view) } }
                }
            }
            Divider()
            Heading(t("Glow color"), size = 17)
            GlowPicker(look.glow) { look = look.copy(glow = it) }
        }
    }
}

@Composable
private fun SceneChoice(scene: Backdrop?, draft: Draft, look: PhotoLook, hasPlus: Boolean, onPick: () -> Unit) {
    val isChosen = look.scene == scene; val isLocked = scene?.needsPlus == true && !hasPlus; val name = scene?.title ?: t("My own")
    Column(Modifier.width(92.dp).selectable(isChosen, role = Role.RadioButton, onClick = onPick).semantics(mergeDescendants = true) {}.testTag("scene-${scene?.id ?: "own"}"), Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) {
        Box(Modifier.size(92.dp).then(if (isChosen) Modifier.border(2.5.dp, Ink, RoundedCornerShape(23.dp)) else Modifier), Alignment.Center) {
            if (scene == null) Image(remember(draft) { draft.photo.asImageBitmap() }, null, Modifier.size(82.dp).clip(RoundedCornerShape(18.dp)), contentScale = ContentScale.Crop)
            else SceneTile(scene, draft.car, look.glow, 82.dp, look.view, 18.dp)
            if (isLocked) Box(Modifier.align(Alignment.TopEnd).padding(9.dp).size(26.dp).clip(RoundedCornerShape(13.dp)).background(Night.copy(alpha = 0.75f)), Alignment.Center) { Symbol(R.drawable.ic_lock, 14.dp, label = t("part of Plus")) }
        }
        Strong(name, 13, align = TextAlign.Center, lines = 2)
    }
}

// The photo's words, the clock and the car card

@Composable
fun EditScreen(kind: Kind, style: ClockStyle?) {
    val model = LocalModel.current; val saved = model.setup; val now = LocalNow.current
    // Plus widgets can be tried in full before paying.
    var draft by remember { mutableStateOf(saved.copy(hasPlus = saved.hasPlus || kind.needsPlus, clockStyle = style ?: if (saved.hasPlus) saved.clockStyle else ClockStyle.RING, service = saved.service ?: ServiceNote(inKilometers = Locale.getDefault().country !in setOf("US", "GB", "LR", "MM")))) }
    var mileage by remember { mutableStateOf(draft.service?.mileage?.toString() ?: "") }
    val needsPlus = !saved.hasPlus && (kind.needsPlus || (kind == Kind.CLOCK && draft.clockStyle.needsPlus))
    val facts = draft.facts.run { CarFacts(front.trim(), rear.trim(), fuel.trim(), height.trim()) }
    val note = draft.service?.let { it.copy(title = it.title.trim()) }?.takeIf { !it.isEmpty }
    // Something that was saved before may be emptied again.
    val isIncomplete = kind == Kind.SERVICE && note == null && facts.isEmpty && saved.isUnset(kind)
    fun save() { if (!isIncomplete) model.update { setup -> when (kind) {
        Kind.CLOCK -> (if (setup.hasPlus) setup.withGlow(draft.glowFor(kind), kind) else setup.copy(glow = draft.glow)).copy(clockStyle = draft.clockStyle)
        Kind.PHOTO -> setup.copy(carName = draft.carName.trim(), photoWords = draft.photoWords)
        Kind.SERVICE -> setup.copy(service = note, facts = facts, widgetGlow = setup.widgetGlow + (kind to draft.glowFor(kind)))
        else -> setup
    } } }
    SavesWhenLeaving { if (kind != Kind.CLOCK || !needsPlus) save() }
    Page(kind.title, {
        if (needsPlus) {
            Quiet(if (kind == Kind.CLOCK) t("This style is part of Plus. Ring is free.") else t("Try it as long as you like. Plus lets you add it to your Home Screen."), align = TextAlign.Center)
            // What they set up is kept, so it is ready the moment Plus is on.
            MainButton(if (kind == Kind.CLOCK) t("Use it with Plus") else t("Add it with Plus"), fill = Glow.PINK.color) { save(); model.openPlus(kind) }
        } else MainButton(t("Save"), enabled = !isIncomplete) { save(); model.back() }
    }) {
        Box(Modifier.fillMaxWidth().padding(top = 40.dp, bottom = 30.dp), Alignment.Center) {
            val shown = draft.copy(service = note, facts = facts, hasPlus = true, glow = draft.glowFor(kind), widgetGlow = mapOf(kind to draft.glowFor(kind)))
            WidgetTile(kind, if (kind == Kind.PHOTO) shown.copy(photos = saved.shownPhotos, hasPlus = saved.hasPlus) else if (isIncomplete) example(shown, now) else shown, 230.dp, if (kind == Kind.PHOTO && saved.shownPhotos.isEmpty()) samplePicture() else null, draft.clockStyle, true)
        }
        Column(verticalArrangement = Arrangement.spacedBy(26.dp)) {
            when (kind) {
                Kind.CLOCK -> Part(t("Style")) { SideScroll { for (option in ClockStyle.entries.sortedBy { it != saved.shownClockStyle }) Chip(option.title, option == draft.clockStyle, isLocked = option.needsPlus && !saved.hasPlus) { draft = draft.copy(clockStyle = option) } } }
                Kind.PHOTO -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    WordField(t("Your car’s name"), draft.carName, 18, t("Midnight")) { draft = draft.copy(carName = it) }
                    val words = draft.photoWords
                    SwitchLine(t("Show the name"), words.name) { draft = draft.copy(photoWords = words.copy(name = it)) }
                    SwitchLine(t("Show the time"), words.time) { draft = draft.copy(photoWords = words.copy(time = it)) }
                    SwitchLine(t("Show the date"), words.date) { draft = draft.copy(photoWords = words.copy(date = it)) }
                }
                Kind.SERVICE -> {
                    val service = draft.service ?: ServiceNote()
                    fun change(next: ServiceNote) { draft = draft.copy(service = next) }
                    Part(t("Next service"), 12) {
                        WordField(t("What is due?"), service.title, 20, t("Oil change")) { change(service.copy(title = it)) }
                        WordField(t("At what mileage?"), mileage, 9, "62500", KeyboardType.Number) { mileage = it; change(service.copy(mileage = ServiceNote.mileage(it))) }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Chip(t("Miles"), !service.inKilometers, Modifier.weight(1f)) { change(service.copy(inKilometers = false)) }; Chip(t("Kilometers"), service.inKilometers, Modifier.weight(1f)) { change(service.copy(inKilometers = true)) } }
                        SwitchLine(t("Also by a date"), service.day != null) { change(service.copy(day = if (it) Day(LocalDate.now().plusMonths(6)) else null)) }
                        service.day?.let { DayLine(it) { day -> change(service.copy(day = day)) } }
                    }
                    Part(t("Good to know"), 12) {
                        WordField(t("Front tires"), draft.facts.front, 12, "35 psi") { draft = draft.copy(facts = draft.facts.copy(front = it)) }
                        WordField(t("Rear tires"), draft.facts.rear, 12, "33 psi") { draft = draft.copy(facts = draft.facts.copy(rear = it)) }
                        WordField(t("Fuel"), draft.facts.fuel, 12, t("Unleaded")) { draft = draft.copy(facts = draft.facts.copy(fuel = it)) }
                        WordField(t("Height"), draft.facts.height, 12, "6 ft 8 in") { draft = draft.copy(facts = draft.facts.copy(height = it)) }
                        Quiet(t("The right tire pressure is on the sticker inside the driver’s door."))
                    }
                }
                else -> {}
            }
            // The photo has its own glow, from the page where it is fitted.
            if (kind != Kind.PHOTO) ColorPart(draft.glowFor(kind), !saved.hasPlus && !kind.needsPlus) { draft = draft.withGlow(it, kind) }
        }
    }
}

/** Android may close the app at any time after it leaves the screen, so nothing typed gets lost. */
@Composable
private fun SavesWhenLeaving(save: () -> Unit) {
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current; val latest by rememberUpdatedState(save)
    DisposableEffect(owner) {
        val watch = androidx.lifecycle.LifecycleEventObserver { _, event -> if (event == androidx.lifecycle.Lifecycle.Event.ON_PAUSE) latest() }
        owner.lifecycle.addObserver(watch)
        onDispose { owner.lifecycle.removeObserver(watch) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DayLine(day: Day, onPick: (Day) -> Unit) {
    var isOpen by remember { mutableStateOf(false) }
    FormLine(onClick = { isOpen = true }) { Strong(t("Date"), 17, Modifier.weight(1f)); Strong(day.date().show("yMMMd"), 17, color = Glow.PINK.color) }
    if (isOpen) {
        val state = rememberDatePickerState(day.date().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
        DatePickerDialog({ isOpen = false }, { TextButton({ isOpen = false; state.selectedDateMillis?.let { onPick(Day(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate())) } }) { Strong(t("OK"), 16, color = Glow.PINK.color) } },
            dismissButton = { TextButton({ isOpen = false }) { Strong(t("Cancel"), 16) } }) { DatePicker(state, showModeToggle = false) }
    }
}

// Dates

private fun until(days: Int, repeats: Repeats) = when {
    days == 0 -> t("Today")
    days == 1 -> t("Tomorrow")
    days > 1 -> t("In %d days", days)
    days == -1 -> if (repeats == Repeats.NEVER) t("Yesterday") else t("1 day late")
    else -> if (repeats == Repeats.NEVER) t("%d days ago", -days) else t("%d days late", -days)
}

@Composable
fun DatesScreen() {
    val model = LocalModel.current; val setup = model.setup; val today = LocalDate.now()
    LaunchedEffect(setup.dates.isEmpty()) { if (setup.dates.isEmpty()) model.home() }
    Page(Kind.DATES.title, {
        if (setup.canAddDate) MainButton(t("Add a date")) { model.go(Screen.Date(null)) }
        else if (setup.hasPlus) MainButton(t("All %d dates added", Setup.MAX_DATES), enabled = false) {}
        else { Quiet(t("Plus keeps up to %d dates and shows the next one.", Setup.MAX_DATES), align = TextAlign.Center); MainButton(t("Add more with Plus"), fill = Glow.PINK.color) { model.openPlus(Kind.DATES) } }
    }) {
        Box(Modifier.fillMaxWidth().padding(top = 40.dp, bottom = 30.dp), Alignment.Center) { WidgetTile(Kind.DATES, setup, 200.dp, isShining = true) }
        Column(Modifier.padding(bottom = 26.dp).clip(RoundedCornerShape(24.dp)).background(Card).padding(horizontal = 18.dp)) {
            setup.dates.sortedBy { it.day.date() }.forEachIndexed { index, date ->
                if (index > 0) Divider()
                val isShown = date in setup.shownDates; val days = Countdown.days(date.day.date(), today)
                Row(Modifier.fillMaxWidth().heightIn(min = 68.dp).clickable { model.go(Screen.Date(date.id)) }.padding(vertical = 10.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Strong(date.title); Words(until(days, date.repeats), 15, color = if (days <= 0 && isShown) Glow.ORANGE.color else Soft) }
                    if (!isShown) Strong(t("Plus"), 15, color = Glow.ORANGE.color)
                    if (days <= 0 && isShown) Chip(t("Done"), true, size = 16) { model.finish(date.id) } else Arrow()
                }
            }
        }
        ColorPart(setup.glowFor(Kind.DATES), !setup.hasPlus) { new -> model.update { it.withGlow(new, Kind.DATES) } }
    }
}

/** What car owners have to remember, in the words of the country the phone is set to. */
private fun ideas(): List<Pair<String, Repeats>> {
    val insurance = t("Insurance"); val oil = t("Oil change"); val trip = t("Road trip") to Repeats.NEVER; val year = Repeats.YEAR; val half = Repeats.HALF_YEAR
    return when (Locale.getDefault().country) {
        "GB" -> listOf("MOT" to year, insurance to year, t("Road tax") to year, t("Service") to year, trip)
        "AU" -> listOf("Rego" to year, insurance to year, t("Service") to half, trip)
        "CA" -> listOf(t("Registration") to year, insurance to year, oil to half, t("Winter tires") to year, trip)
        "FR" -> listOf(insurance to year, t("Service") to year, oil to year, t("Inspection") to Repeats.TWO_YEARS, trip)
        "DE", "IT", "JP", "KR" -> listOf(t("Registration") to year, insurance to year, oil to year, t("Inspection") to Repeats.TWO_YEARS, trip)
        "US" -> listOf(t("Registration") to year, insurance to half, oil to half, t("Inspection") to year, trip)
        else -> listOf(t("Registration") to year, insurance to year, oil to half, t("Inspection") to year, trip)
    }
}

@Composable
fun DateScreen(id: String?) {
    val model = LocalModel.current; val saved = remember { model.setup.dates.firstOrNull { it.id == id } }
    var draft by remember { mutableStateOf(saved ?: CarDate("", Day(LocalDate.now().plusDays(30)), Repeats.YEAR)) }
    var asksToDelete by remember { mutableStateOf(false) }; var picksRepeats by remember { mutableStateOf(false) }
    val title = draft.title.trim()
    fun save() { if (title.isNotEmpty()) model.update { it.keep(draft.copy(title = title)) } }
    SavesWhenLeaving { save() }
    Page(t("Date to remember"), { Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (saved != null) MainButton(t("Mark as done"), Modifier.weight(1f), Second, Ink, title.isNotEmpty()) { save(); model.finish(draft.id); model.back() }
        MainButton(t("Save"), Modifier.weight(1f), enabled = title.isNotEmpty()) { save(); model.back() }
    } }) {
        Box(Modifier.fillMaxWidth().padding(top = 30.dp, bottom = 26.dp), Alignment.Center) { WidgetTile(Kind.DATES, model.setup.copy(dates = listOf(draft.copy(title = title.ifEmpty { t("Registration") }))), 180.dp, isShining = true) }
        SideScroll { for ((name, repeats) in ideas()) Chip(name, title == name) { draft = draft.copy(title = name, repeats = repeats) } }
        Column(Modifier.padding(top = 22.dp), Arrangement.spacedBy(12.dp)) {
            WordField(t("What is it?"), draft.title, 20, t("Registration")) { draft = draft.copy(title = it) }
            DayLine(draft.day) { draft = draft.copy(day = it) }
            Box {
                FormLine(onClick = { picksRepeats = true }) { Strong(t("Repeats"), 17, Modifier.weight(1f)); Strong(draft.repeats.title, 17, color = Glow.PINK.color) }
                DropdownMenu(picksRepeats, { picksRepeats = false }, containerColor = ChipBack) { for (option in Repeats.entries) DropdownMenuItem({ Strong(option.title) }, { draft = draft.copy(repeats = option); picksRepeats = false }) }
            }
            if (saved != null) QuietButton(t("Delete this date")) { asksToDelete = true }
        }
    }
    if (asksToDelete) Question(t("Delete this date?"), null, t("Delete"), { asksToDelete = false }) { model.update { setup -> setup.copy(dates = setup.dates.filter { it.id != draft.id }) }; draft = draft.copy(title = ""); model.back() }
}

// On the road

@Composable
fun DriveScreen() {
    val model = LocalModel.current; val setup = model.setup; val now = LocalNow.current
    val isDriving = setup.live.driven(maxOf(now, setup.live.driveStart ?: 0)) != null
    Page(Kind.DRIVE.title, { MainButton(if (isDriving) t("Stop drive") else t("Start drive")) { model.updateLive { if (isDriving) it.stopDrive(System.currentTimeMillis()) else it.startDrive(System.currentTimeMillis()) } } }) {
        Box(Modifier.fillMaxWidth().padding(top = 40.dp, bottom = 30.dp), Alignment.Center) { WidgetTile(Kind.DRIVE, setup, 200.dp, isShining = true) }
        Column(Modifier.padding(top = 10.dp, bottom = 26.dp), Arrangement.spacedBy(10.dp)) {
            Words(t("Tap the widget when you set off. After two hours it says that it is time for a break."), 17)
            Words(t("A stop of less than 10 minutes counts as the same drive."), 17)
        }
        ColorPart(setup.glowFor(Kind.DRIVE), !setup.hasPlus) { new -> model.update { it.withGlow(new, Kind.DRIVE) } }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ParkingScreen() {
    val model = LocalModel.current; val setup = model.setup; val saved = setup.live; val now = LocalNow.current
    // A tap on the widget may have changed it, then this page starts over.
    var spot by remember(saved) { mutableStateOf(saved.spot) }
    var ends by remember(saved) { mutableStateOf(saved.meter(now)) }
    var minutes by remember(saved) { mutableStateOf<Int?>(null) }
    var picksTime by remember { mutableStateOf(false) }
    val place = spot.trim(); val isEmpty = place.isEmpty() && ends == null
    // The time that was already running goes on.
    val draft = if (ends != null && ends == saved.meterEnds) saved.copy(spot = place) else Live().park(place, now, ends)
    fun save() { if (!isEmpty && (place != saved.spot || ends != saved.meter(now))) model.updateLive { draft } }
    SavesWhenLeaving { save() }
    Page(Kind.PARKING.title, { Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (saved.isParked(now)) MainButton(t("End parking"), Modifier.weight(1f), Second, Ink) { model.updateLive { it.leaveSpot() }; model.back() }
        MainButton(t("Save"), Modifier.weight(1f), enabled = !isEmpty) { save(); model.back() }
    } }) {
        Box(Modifier.fillMaxWidth().padding(top = 40.dp, bottom = 30.dp), Alignment.Center) { WidgetTile(Kind.PARKING, setup.copy(live = draft), 200.dp, isShining = true) }
        WordField(t("Where is your car?"), spot, 24, t("Level 3, C12")) { spot = it }
        Column(Modifier.padding(vertical = 26.dp)) { Part(t("Time on the meter")) {
            SideScroll {
                Chip(t("None"), ends == null) { ends = null; minutes = null }
                for (length in listOf(30, 60, 120, 180, 240)) Chip(spell(length), minutes == length) { ends = System.currentTimeMillis() + length * MINUTE; minutes = length }
            }
            ends?.let { FormLine(onClick = { picksTime = true }) { Strong(t("Ends at"), 17, Modifier.weight(1f)); Strong(clockTime(it, model.faces.uses24Hours), 17, color = Glow.PINK.color) } }
            Quiet(t("The widget counts down. There is no alarm. Starting a drive clears it."))
        } }
        ColorPart(setup.glowFor(Kind.PARKING), !setup.hasPlus) { new -> model.update { it.withGlow(new, Kind.PARKING) } }
    }
    if (picksTime) {
        val zone = ZoneId.systemDefault(); val from = Instant.ofEpochMilli(ends ?: now).atZone(zone)
        val state = rememberTimePickerState(from.hour, from.minute, model.faces.uses24Hours)
        AlertDialog({ picksTime = false }, { TextButton({
            picksTime = false
            // A time earlier than now is meant for tomorrow.
            val today = Instant.ofEpochMilli(System.currentTimeMillis()).atZone(zone); val picked = today.withHour(state.hour).withMinute(state.minute).withSecond(0).withNano(0)
            ends = (if (picked > today) picked else picked.plusDays(1)).toInstant().toEpochMilli(); minutes = null
        }) { Strong(t("OK"), 16, color = Glow.PINK.color) } }, dismissButton = { TextButton({ picksTime = false }) { Strong(t("Cancel"), 16) } }, text = { TimePicker(state) }, containerColor = Card)
    }
}

// The weather

@Composable
fun WeatherScreen() {
    val model = LocalModel.current; val setup = model.setup; val now = LocalNow.current; val context = LocalContext.current; val state = model.weatherState
    val ask = rememberLauncherForActivityResult(RequestPermission()) { model.placeAnswered(it) }
    LaunchedEffect(Unit) { if (Weather.mayAskWhere(context)) model.checkWeather() }
    Page(Kind.WEATHER.title, {
        if (setup.hasPlus) MainButton(t("Add to my Home Screen"), enabled = setup.weather != null) { model.go(Screen.Place) }
        else { Quiet(t("Try it as long as you like. Plus lets you add it to your Home Screen."), align = TextAlign.Center); MainButton(t("Add it with Plus"), fill = Glow.PINK.color) { model.openPlus(Kind.WEATHER) } }
    }) {
        val shown = if (setup.weather == null) example(setup, now) else setup.copy(hasPlus = true, photos = setup.shownPhotos)
        Box(Modifier.fillMaxWidth().padding(top = 40.dp, bottom = 30.dp), Alignment.Center) { WidgetTile(Kind.WEATHER, shown, 230.dp, if (setup.shownPhotos.isEmpty()) samplePicture() else null, isShining = true) }
        Column(Modifier.padding(top = 10.dp), Arrangement.spacedBy(18.dp)) {
            Words(t("Your car in the weather outside: how warm it is and what changes next. When it rains or snows, it does so on your widget too."), 17)
            Quiet(when {
                state == AppModel.WeatherState.OFF -> t("Location is off for Carglance. Turn it on in your phone’s settings to see your weather.")
                state == AppModel.WeatherState.NO_PLACE -> t("Your phone does not know where it is. Turn on Location in its settings and try again.")
                state == AppModel.WeatherState.FAILED -> t("The weather service gave no answer. Please try again later.")
                setup.weather == null -> t("This is an example. For your own weather, your phone asks if Carglance may use your rough location.")
                else -> t("Checked at %s. The widget checks again every 3 hours, for the place where you last opened the app.", clockTime(setup.weather.checked, model.faces.uses24Hours))
            }, 17)
            when {
                state == AppModel.WeatherState.OFF -> MainButton(t("Open settings"), fill = ChipBack, color = Ink) { context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))) }
                setup.weather == null || state == AppModel.WeatherState.FAILED || state == AppModel.WeatherState.NO_PLACE ->
                    MainButton(if (state == AppModel.WeatherState.CHECKING) t("Checking the weather") else t("Show my weather"), fill = ChipBack, color = Ink, enabled = state != AppModel.WeatherState.CHECKING) {
                        if (Weather.mayAskWhere(context)) model.checkWeather() else ask.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                    }
            }
            Column {
                Quiet(t("Weather data from MET Norway, simplified."))
                Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) { TextLink(t("Source"), Weather.SOURCE); TextLink(t("License: CC BY 4.0"), Weather.LICENSE) }
            }
        }
    }
}
@Composable
private fun TextLink(title: String, link: String, color: Color = Glow.PINK.color) { val context = LocalContext.current; Box(Modifier.heightIn(min = 48.dp).clickable(role = Role.Button) { context.browse(link) }, Alignment.CenterStart) { Strong(title, 15, color = color) } }

// Putting it on the Home Screen

@Composable
fun PlaceScreen() {
    val model = LocalModel.current; val setup = model.setup; val context = LocalContext.current; val now = LocalNow.current
    var cannot by remember { mutableStateOf(false) }
    DisposableEffect(Unit) { onDispose { model.justGotPlus = false } }
    Page(footer = { MainButton(t("Done")) { model.home() } }) {
        Heading(t("Put it on your Home Screen"))
        Quiet(t("Tap Add, and your phone asks where it goes."), 17, Modifier.padding(top = 8.dp, bottom = 16.dp))
        for (kind in Kind.entries.filter { !setup.isLocked(it) }) {
            Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
                WidgetTile(kind, setup, 78.dp)
                Column(Modifier.weight(1f)) { Strong(kind.title, 19); Quiet(if (kind in model.placed) t("On your Home Screen") else detail(kind, setup, now, model.faces.uses24Hours)) }
                Chip(t("Add"), kind !in model.placed, Modifier.testTag("add-${kind.id}")) { if (!Widgets.askToPlace(context, kind)) cannot = true }
            }
            Divider()
        }
        Column(Modifier.padding(top = 26.dp), Arrangement.spacedBy(16.dp)) {
            Heading(t("Or do it yourself"), size = 20)
            StepList(listOf(
                t("Hold down an empty spot") to t("Do this on your Home Screen."),
                t("Tap Widgets") to t("Some phones call it Add widgets."),
                t("Find Carglance") to t("Then hold the widget you want and drag it where you like."),
            ))
        }
    }
    if (cannot) Notice(t("Your Home Screen does not let apps add widgets. The steps below always work.")) { cannot = false }
}

// Something new every month

@Composable
fun NewsScreen() {
    val model = LocalModel.current; var car by remember { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(Unit) { model.previewCar { car = it } }
    Page {
        Heading(t("New every month"))
        Quiet(t("Plus gets a new scene for your car and a new clock style every month, in an app update."), 17, Modifier.padding(top = 8.dp, bottom = 26.dp))
        Column(verticalArrangement = Arrangement.spacedBy(26.dp)) { for ((title, drops) in listOf(t("New in this version") to Drop.all.take(1), t("Already here") to Drop.all.drop(1))) Part(title) {
            for (drop in drops) Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(Card).padding(16.dp), Arrangement.spacedBy(14.dp)) {
                TryIt(drop.scene.title, { model.setup.shownPhotos.firstOrNull()?.let { model.change(it, drop.scene) } ?: run { model.picksPhoto = true } }) { side -> SceneTile(drop.scene, car ?: model.scenes.sample, model.setup.glow, side) }
                TryIt(t("%s clock", drop.clock.title), { model.go(Screen.Edit(Kind.CLOCK, drop.clock)) }) { side -> WidgetTile(Kind.CLOCK, model.setup, side, style = drop.clock) }
            }
        } }
    }
}
@Composable
private fun androidx.compose.foundation.layout.RowScope.TryIt(name: String, onClick: () -> Unit, picture: @Composable (androidx.compose.ui.unit.Dp) -> Unit) = Column(Modifier.weight(1f).clickable(onClick = onClick), Arrangement.spacedBy(8.dp)) {
    BoxWithConstraints { picture(maxWidth) }
    Strong(name, 16)
    Strong(t("Try it"), 15, color = Glow.PINK.color)
}

// Plus

@Composable
fun PlusScreen() {
    val model = LocalModel.current; val purchases = LocalPurchases.current; val now = LocalNow.current; val context = LocalContext.current; val activity = LocalActivity.current
    LaunchedEffect(Unit) { purchases.load() }
    LaunchedEffect(purchases.plans.isNotEmpty()) { if (purchases.plans.isNotEmpty()) model.sawPlus = true }
    Column(Modifier.fillMaxSize().background(Night).windowInsetsPadding(WindowInsets.safeDrawing), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.weight(1f).widthIn(max = 640.dp).verticalScroll(rememberScrollState())) {
            Box(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color(0xFF4A1C9E), Color(0xFF8A1F78), Night)))) {
                Box(Modifier.padding(20.dp, 8.dp)) { RoundButton(R.drawable.ic_close, t("Close"), Ink, Night) { model.back() } }
                val setup = example(model.setup, now); val picture = if (setup.photos.isEmpty()) samplePicture() else null
                BoxWithConstraints(Modifier.align(Alignment.Center).padding(24.dp, 64.dp, 24.dp, 12.dp)) {
                    val side = min(104.dp, (maxWidth - 20.dp) / 3)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { WidgetTile(Kind.WEATHER, setup, side, picture); WidgetTile(Kind.CLOCK, setup, side, style = ClockStyle.GAUGE); WidgetTile(Kind.SERVICE, setup, side) }
                }
            }
            Heading(t("Fill the whole screen"), Modifier.padding(24.dp, 10.dp), 30)
            CompareTable(Modifier.padding(horizontal = 24.dp))
            Column(Modifier.padding(24.dp, 30.dp, 24.dp, 16.dp), Arrangement.spacedBy(5.dp)) {
                Heading(t("And something new every month"), size = 20)
                Quiet(t("1 scene for your car and 1 clock style"), 16)
                Spacer(Modifier.height(8.dp))
                SideScroll(12.dp) { for (drop in Drop.all) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { SceneTile(drop.scene, model.scenes.sample, model.setup.glow, 92.dp); WidgetTile(Kind.CLOCK, model.setup, 92.dp, style = drop.clock) }
                    Strong(drop.scene.title, 15)
                } }
            }
        }
        Column(Modifier.widthIn(max = 640.dp).padding(24.dp, 12.dp, 24.dp, 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            val chosen = purchases.chosen
            if (chosen != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { for (plan in purchases.plans) {
                    val isChosen = plan == chosen
                    Column(Modifier.weight(1f).heightIn(min = 72.dp).clip(RoundedCornerShape(18.dp)).background(Card).border(if (isChosen) 3.dp else 1.dp, if (isChosen) Glow.PINK.color else Line, RoundedCornerShape(18.dp))
                        .selectable(isChosen, role = Role.RadioButton) { purchases.isYearlyChosen = plan.isYearly }.padding(8.dp), Arrangement.Center, Alignment.CenterHorizontally) {
                        Words(plan.price, 25, weight = FontWeight.Bold, lines = 1); Strong(if (plan.isYearly) t("a year") else t("a month"), 16)
                    }
                } }
                MainButton(if (chosen.isYearly) t("Subscribe for %s a year", chosen.price) else t("Subscribe for %s a month", chosen.price), Modifier.padding(top = 10.dp)) { activity?.let(purchases::buy) }
                Quiet(if (chosen.isYearly) t("Renews every year until you cancel in Google Play.") else t("Renews every month until you cancel in Google Play."), modifier = Modifier.padding(top = 8.dp), align = TextAlign.Center)
            } else if (purchases.couldNotLoad) {
                Quiet(t("Google Play could not be reached."), 16, Modifier.padding(bottom = 8.dp)); MainButton(t("Try again")) { purchases.load() }
            } else Box(Modifier.height(100.dp), Alignment.Center) { androidx.compose.material3.CircularProgressIndicator(color = Ink) }
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                for ((title, action) in listOf<Pair<String, () -> Unit>>(t("Restore") to { purchases.restore { model.setup.hasPlus } }, t("Terms") to { context.browse(Links.TERMS) }, t("Privacy") to { model.go(Screen.Privacy) }))
                    Box(Modifier.widthIn(min = 72.dp).height(48.dp).clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClick = action), Alignment.Center) { Quiet(title) }
            }
        }
    }
}

@Composable
private fun CompareTable(modifier: Modifier) {
    val rows = listOf(
        Triple(t("Widgets"), "${Kind.entries.count { !it.needsPlus }}", t("All %d", Kind.entries.size)), Triple(t("Your photos"), "1", "${Setup.MAX_PHOTOS}"), Triple(t("Dates to remember"), "1", "${Setup.MAX_DATES}"),
        Triple(t("Scenes"), "${Backdrop.entries.count { it.isFree }}", "${Backdrop.entries.size}"), Triple(t("Clock styles"), "1", "${ClockStyle.entries.size}"), Triple(t("Colors at once"), "1", t("One each")),
        Triple(t("New scene and clock"), t("None"), t("Monthly")),
    )
    Box(modifier) {
        Box(Modifier.matchParentSize()) { Box(Modifier.align(Alignment.CenterEnd).width(96.dp).fillMaxSize().clip(RoundedCornerShape(18.dp)).background(Brush.verticalGradient(listOf(Color(0xFF5A1FC8), Color(0xFFA0114F))))) }
        Column { (listOf(Triple("", t("Free"), t("Plus"))) + rows).forEachIndexed { index, (name, free, plus) ->
            if (index > 0) Divider()
            val spoken = if (index == 0) t("Free and Plus compared") else t("%s: free %s, Plus %s", name, free, plus)
            Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).semantics(mergeDescendants = true) { contentDescription = spoken }, verticalAlignment = Alignment.CenterVertically) {
                Strong(name, 16, Modifier.weight(1f)); Words(free, 15, Modifier.width(64.dp), if (index == 0) FontWeight.SemiBold else FontWeight.Normal, Soft, TextAlign.Center, 1); Words(plus, 15, Modifier.width(96.dp), FontWeight.Bold, Color.White, TextAlign.Center, 1)
            }
        } }
    }
}

// Settings and privacy

@Composable
fun SettingsScreen() {
    val model = LocalModel.current; val purchases = LocalPurchases.current; val context = LocalContext.current; val setup = model.setup
    var asksToDelete by remember { mutableStateOf(false) }; var asksForCode by remember { mutableStateOf(false) }; var code by remember { mutableStateOf("") }
    Page {
        Heading(t("Settings"), Modifier.padding(bottom = 22.dp))
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Group {
                Row(Modifier.fillMaxWidth().heightIn(min = 54.dp).pointerInput(Unit) { detectTapGestures(onLongPress = { asksForCode = true }) }, Arrangement.SpaceBetween, Alignment.CenterVertically) { Strong(t("Your version")); Strong(if (setup.hasPlus) t("Plus") else t("Free"), color = Soft) }
                if (setup.hasPlus) purchases.renews?.let { Quiet(if (it) t("Renews by itself until you cancel in Google Play.") else t("Canceled. Plus stays on until the time you paid for is over."), modifier = Modifier.padding(bottom = 14.dp)) }
                // Google's reviewers press and hold the line above. Nobody else needs this.
                if (asksForCode) { WordField(t("Reviewer code"), code, 24, "") { code = it }; Line(t("Use code")) { asksForCode = false; model.useCode(code) } }
                Divider()
                if (setup.hasPlus) Line(t("Manage plan")) { context.browse(Purchases.MANAGE) } else Line(t("Get Plus")) { model.openPlus() }
                Divider(); Line(t("New every month")) { model.go(Screen.News) }
                Divider(); Line(t("Restore purchase")) { purchases.restore { model.setup.hasPlus } }
            }
            Group { Line(t("Put it on your Home Screen")) { model.go(Screen.Place) }; Divider(); Line(t("Send feedback")) { context.browse(Links.SUPPORT) } }
            Group { Line(t("Privacy")) { model.go(Screen.Privacy) }; Divider(); Line(t("Terms")) { context.browse(Links.TERMS) } }
            if (model.hasMadeSomething) Group {
                if (setup.photos.isNotEmpty()) { Line(if (setup.photos.size == 1) t("Save my picture") else t("Save my pictures")) { model.savePicturesToGallery() }; Divider() }
                if (model.writtenOut.isNotEmpty()) { Line(t("Save what I typed")) { context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, model.writtenOut), null)) }; Divider() }
                Box(Modifier.fillMaxWidth().heightIn(min = 54.dp).clickable { asksToDelete = true }, Alignment.CenterStart) { Strong(t("Delete everything I made"), color = Glow.PINK.color) }
            }
            Column(Modifier.padding(horizontal = 6.dp)) {
                Quiet(t("No account, no ads, no tracking. What you make is saved on this phone only."))
                TextLink(t("Sample car photo by Bill Abbott, CC BY 4.0, edited"), Links.CREDITS, Soft)
            }
        }
    }
    if (asksToDelete) Question(t("Delete everything you made?"), t("This cannot be undone. Photos in your gallery stay."), t("Delete"), { asksToDelete = false }) { model.deleteEverything() }
}
@Composable private fun Group(content: @Composable ColumnScope.() -> Unit) = Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Card).padding(horizontal = 18.dp), content = content)
@Composable private fun Line(title: String, onClick: () -> Unit) = Row(Modifier.fillMaxWidth().heightIn(min = 54.dp).clickable(onClick = onClick), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { Strong(title, modifier = Modifier.weight(1f).padding(vertical = 10.dp)); Arrow() }

@Composable
fun PrivacyScreen() = Page {
    Heading(t("Privacy"), Modifier.padding(bottom = 18.dp))
    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        for ((title, text) in listOf(
            t("Your photos stay on your phone") to t("The app only sees the photos you pick. Cutting out your car happens on your phone, and nothing is uploaded."),
            t("What you type stays on your phone") to t("Your dates, drives, parking spot and car card are saved only on your phone."),
            t("Your location is only for the weather") to t("The app asks for it only when you tap Show my weather. Your location, rounded to about 10 km, goes to the weather service of MET Norway together with your internet address, as with any website. They do not learn your name. The widget asks again for the same place every few hours. We never see it."),
            t("We collect nothing") to t("There is no account, no ads and no tracking. We do not know who you are or how you use the app."),
            t("Google handles payments") to t("If you buy Plus, Google Play takes the payment. We never see your card."),
            t("Deleting") to t("Use Delete everything I made in Settings, or delete the app, and it is all gone."),
        )) Column(verticalArrangement = Arrangement.spacedBy(5.dp)) { Strong(title, 18); Quiet(text, 16) }
        TextLink(t("Read the full policy"), Links.PRIVACY)
    }
}
