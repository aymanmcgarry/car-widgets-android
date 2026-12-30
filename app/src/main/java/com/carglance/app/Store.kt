package com.carglance.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.AtomicFile
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.UUID

/** Files shared by the app and its widgets. Everything stays on the phone: backups are off in the manifest. */
class Store(context: Context) {
    private val folder: File = context.filesDir
    private fun file(kind: String, name: String, type: String) = File(folder, "$kind-$name.$type")

    /** The setup with the drive, the parking spot and the weather of this moment. */
    fun load(): Setup = loadSetup().copy(live = loadLive(), weather = loadWeather())

    // One at a time: AtomicFile throws away a save that is half done when something else reads the file at that moment.
    private fun text(name: String): String? = synchronized(files) { runCatching { AtomicFile(File(folder, name)).readFully().decodeToString() }.getOrNull() }
    /** False when the phone is full. What was saved before is still there then. */
    private fun write(name: String, text: String): Boolean = synchronized(files) {
        val file = AtomicFile(File(folder, name))
        val out = try { file.startWrite() } catch (_: IOException) { return@synchronized false }
        try { out.write(text.encodeToByteArray()); file.finishWrite(out); true } catch (_: IOException) { file.failWrite(out); false }
    }

    private fun loadSetup(): Setup {
        val text = text("setup.json") ?: return Setup()
        // When the file is damaged, the photos are separate files, so they can be found again.
        return setupFrom(text) ?: Setup(photos = folder.list().orEmpty().filter { it.startsWith("photo-") && it.endsWith(".jpg") }.map { it.removeSurrounding("photo-", ".jpg") })
    }
    fun save(setup: Setup) = write("setup.json", setup.toJson())

    /** A tap on a widget changes only this file, so it never gets in the way of what the app saves. */
    fun loadLive() = text("live.json")?.let(::liveFrom) ?: Live()
    fun save(live: Live) = write("live.json", live.toJson())

    fun loadWeather() = text("weather.json")?.let(::forecastFrom)
    /** Null forgets it, and with it the place it was for. */
    fun save(weather: Forecast?) { if (weather == null) synchronized(files) { AtomicFile(File(folder, "weather.json")).delete() } else write("weather.json", weather.toJson()) }

    /** The picture to show at a moment. Only a photo whose sky follows the clock has more than one. */
    fun picture(name: String, now: Long, large: Boolean = false): File {
        val sky = file((if (large) "largesky" else "sky") + "-" + DayPart.at(now).name.lowercase(), name, "jpg")
        return if (sky.exists()) sky else file(if (large) "large" else "photo", name, "jpg")
    }
    fun open(name: String, now: Long, large: Boolean = false): Bitmap? = BitmapFactory.decodeFile(picture(name, now, large).path)

    /** Saves the finished pictures, and the parts they were made from, so the scene can be changed later. Null when the phone is full. */
    fun savePhoto(draft: Draft, look: PhotoLook, scenes: Scenes): String? {
        val name = UUID.randomUUID().toString()
        fun write(image: Bitmap, file: File, format: Bitmap.CompressFormat = Bitmap.CompressFormat.JPEG) =
            file.outputStream().use { if (!image.compress(format, if (format == Bitmap.CompressFormat.PNG) 100 else 90, it)) throw IOException() }
        return try {
            fun render(side: Int, part: DayPart = DayPart.DAY) = scenes.render(draft.photo, draft.car, look, side, part)
            write(render(WIDGET_SIDE), file("photo", name, "jpg"))
            write(render(APP_SIDE), file("large", name, "jpg"))
            if (look.scene == Backdrop.SKY && draft.car != null) for (part in DayPart.entries) {
                write(render(WIDGET_SIDE, part), file("sky-" + part.name.lowercase(), name, "jpg"))
                write(render(APP_SIDE, part), file("largesky-" + part.name.lowercase(), name, "jpg"))
            }
            write(draft.photo, file("source", name, "jpg"))
            draft.car?.let { write(it, file("cutout", name, "png"), Bitmap.CompressFormat.PNG) }
            file("look", name, "json").writeText(look.toJson())
            name
        } catch (_: IOException) {
            // Half a photo is no use and takes up space the phone does not have.
            deletePhoto(name)
            null
        }
    }

    fun openDraft(name: String): Draft? {
        val photo = BitmapFactory.decodeFile(file("source", name, "jpg").path) ?: return null
        return Draft(photo, BitmapFactory.decodeFile(file("cutout", name, "png").path), Glow.PINK, name, runCatching { lookFrom(file("look", name, "json").readText()) }.getOrNull())
    }

    fun deletePhoto(name: String) = folder.listFiles().orEmpty().filter { it.nameWithoutExtension.endsWith("-$name") }.forEach { it.delete() }

    companion object {
        private val files = Any()
        /** Widgets may only hold small pictures, so the app keeps a sharper copy for itself. */
        const val WIDGET_SIDE = 720
        const val APP_SIDE = 1200
    }
}

/** A picked photo, before it is saved. `saved` is set when it comes from a photo that is already in the app. */
class Draft(val photo: Bitmap, val car: Bitmap?, val suggestedGlow: Glow, val saved: String? = null, val look: PhotoLook? = null)

fun PhotoLook.toJson(): String = JSONObject().put("scene", scene?.id ?: "own").put("glow", glow.id).put("zoom", zoom.toDouble()).put("x", x.toDouble()).put("y", y.toDouble()).put("view", view?.name).toString()
fun lookFrom(json: String): PhotoLook = JSONObject(json).let { file ->
    PhotoLook(
        scene = file.optString("scene").let { id -> if (id == "own") null else Backdrop.entries.firstOrNull { it.id == id } ?: Backdrop.NIGHT },
        glow = Glow.entries.firstOrNull { it.id == file.optString("glow") } ?: Glow.PINK,
        zoom = file.optDouble("zoom", 1.0).toFloat(), x = file.optDouble("x", 0.0).toFloat(), y = file.optDouble("y", 0.0).toFloat(),
        view = CarView.entries.firstOrNull { it.name == file.optString("view") },
    )
}
