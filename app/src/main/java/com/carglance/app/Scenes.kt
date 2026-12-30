package com.carglance.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin

fun argb(hex: Int, alpha: Float = 1f) = ((alpha.coerceIn(0f, 1f) * 255 + 0.5f).toInt() shl 24) or (hex and 0xFFFFFF)

/** The same row of numbers every time, so a scene never changes between two drawings. */
fun dice(seed: Long): () -> Float {
    var value = seed
    return { value = (value * 1_103_515_245 + 12345) and 0x7FFF_FFFF; (value shr 8) / 8_388_608f }
}

/** Draws a scene in parts of its width, so it looks the same at every size. 0, 0 is the top left and 1, 1 the bottom right. */
private class Pen(val canvas: Canvas, val side: Float) {
    private fun paint(color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).also { it.color = color }
    fun box(x: Float, y: Float, width: Float, height: Float, hex: Int, alpha: Float = 1f) =
        canvas.drawRect(x * side, y * side, (x + width) * side, (y + height) * side, paint(argb(hex, alpha)))
    fun fill(hex: Int) = box(0f, 0f, 1f, 1f, hex)
    fun fade(colors: List<Int>, top: Float, bottom: Float) {
        val paint = Paint(Paint.DITHER_FLAG)
        paint.shader = LinearGradient(0f, top * side, 0f, bottom * side, colors.toIntArray(), null, Shader.TileMode.CLAMP)
        canvas.drawRect(0f, top * side, side, bottom * side + 1, paint)
    }
    fun light(hex: Int, alpha: Float, x: Float, y: Float, radius: Float, tall: Float = 1f) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
        paint.shader = RadialGradient(0f, 0f, radius * side, intArrayOf(argb(hex, alpha), argb(hex, alpha * 0.45f), argb(hex, 0f)), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
        canvas.save()
        canvas.translate(x * side, y * side)
        canvas.scale(1f, tall)
        canvas.drawCircle(0f, 0f, radius * side, paint)
        canvas.restore()
    }
    fun dot(x: Float, y: Float, radius: Float, hex: Int, alpha: Float = 1f) = canvas.drawCircle(x * side, y * side, radius * side, paint(argb(hex, alpha)))
    fun shape(hex: Int, vararg points: Float) {
        val path = Path()
        for (i in points.indices step 2) if (i == 0) path.moveTo(points[0] * side, points[1] * side) else path.lineTo(points[i] * side, points[i + 1] * side)
        path.close()
        canvas.drawPath(path, paint(argb(hex)))
    }
    fun line(x: Float, y: Float, endX: Float, endY: Float, hex: Int, alpha: Float, width: Float) {
        val paint = paint(argb(hex, alpha)); paint.strokeWidth = width * side; paint.strokeCap = Paint.Cap.ROUND
        canvas.drawLine(x * side, y * side, endX * side, endY * side, paint)
    }
    fun stars(count: Int, bottom: Float, random: () -> Float) = repeat(count) { dot(random(), random() * bottom, 0.001f + random() * 0.002f, 0xFFFFFF, 0.3f + random() * 0.6f) }
    inline fun onFloor(block: () -> Unit) { canvas.save(); canvas.clipRect(0f, FLOOR * side, side, side); block(); canvas.restore() }
}

private const val FLOOR = 0.64f

private class Sun(val x: Float, val y: Float, val size: Float, val color: Int, val halo: Int)
private class Light(val colors: List<Int>, val sun: Sun?, val stars: Int, val cloud: Int, val far: Int, val near: Int, val road: List<Int>, val rim: Int, val shade: Int, val strength: Float)

private fun sky(part: DayPart) = when (part) {
    DayPart.DAWN -> Light(listOf(0x3B3F8F, 0xB07CC6, 0xFFB08A, 0xFFE0A6), Sun(0.2f, 0.56f, 0.05f, 0xFFF1C9, 0xFFB46B), 0, 0xFFD3D9, 0x8D6CB0, 0x4F4385, listOf(0x6A5A94, 0x2C274F), 0xFFC58A, 0x3A2A6A, 0.14f)
    DayPart.DAY -> Light(listOf(0x1E7BE0, 0x55ADF5, 0xBFE6FF), Sun(0.8f, 0.17f, 0.055f, 0xFFFFFF, 0xFFF3B8), 0, 0xFFFFFF, 0x6FA9D8, 0x3E9A74, listOf(0x77859A, 0x4A5568), 0xFFFFFF, 0x103060, 0.03f)
    DayPart.SUNSET -> Light(listOf(0x3A2A8C, 0xC23C86, 0xFF7A3C, 0xFFD25E), Sun(0.7f, 0.55f, 0.085f, 0xFFF0A8, 0xFF8A3C), 0, 0xFF9E7A, 0x8A2F72, 0x4A1D5C, listOf(0x7A3A5E, 0x2A1638), 0xFFB04A, 0x5A1A3C, 0.16f)
    DayPart.DUSK -> Light(listOf(0x0B1550, 0x2F3FA0, 0x8A5CC8, 0xF08AA8), null, 16, 0x7A6AC8, 0x3A3A86, 0x1C1F56, listOf(0x34346E, 0x12122F), 0xC79BFF, 0x120A3C, 0.24f)
    DayPart.NIGHT -> Light(listOf(0x030720, 0x0B1A4C, 0x24408A), null, 60, 0x2A4488, 0x14275F, 0x0A1538, listOf(0x1A2752, 0x070B1E), 0x9FC4FF, 0x050A28, 0.34f)
}
private fun opaque(colors: List<Int>) = colors.map { argb(it) }

/** The light on the edge of the car. The night scene uses the person's own glow color. */
private fun Backdrop.rim(glow: Glow, part: DayPart) = when (this) {
    Backdrop.NIGHT -> glow.hex
    Backdrop.SKY -> sky(part).rim
    Backdrop.AURORA -> 0x2BF0A0
    Backdrop.RAIN -> 0xFF9A4A
    Backdrop.GRID -> 0xFF4FD0
    else -> 0xFFFFFF
}

/** How dark the car gets, so it sits in the scene. For photos it is the light of each place, measured in it. */
private fun Backdrop.shade(part: DayPart): Pair<Int, Float> = when (this) {
    Backdrop.SKY -> sky(part).let { it.shade to it.strength }
    Backdrop.TRACK -> 0x0D1A26 to 0.10f
    Backdrop.DESERT -> 0x231D17 to 0.13f
    Backdrop.GARAGE -> 0x0B1015 to 0.11f
    Backdrop.SHOWROOM -> 0x0C0C14 to 0.10f
    Backdrop.COAST -> 0x1A334D to 0.03f
    Backdrop.SKYLINE -> 0x190C2C to 0.34f
    Backdrop.CANYON -> 0x181823 to 0.15f
    Backdrop.SUNSET -> 0x27170F to 0.21f
    Backdrop.SNOW -> 0x193144 to 0.09f
    Backdrop.ROOFTOP -> 0x1C1133 to 0.28f
    Backdrop.LASTLAP -> 0x251414 to 0.24f
    Backdrop.AUTUMN -> 0x201910 to 0.08f
    Backdrop.GOLDEN -> 0x1F1710 to 0.14f
    Backdrop.HANGAR -> 0x17120F to 0.24f
    Backdrop.WORKSHOP -> 0x0D1719 to 0.10f
    else -> 0x120A3C to 0.16f
}

private fun Pen.night(glow: Glow) {
    fill(0x120C40)
    light(0x6028E6, 0.9f, 0.5f, 0.22f, 0.75f)
    light(glow.hex, 0.95f, 0.25f, 0.5f, 0.62f)
    light(glow.partner, 0.95f, 0.85f, 0.56f, 0.5f)
    // The floor: the same light, much darker.
    fade(listOf(argb(0x0C0928, 0.72f), argb(0x0C0928)), FLOOR, 1f)
}

private fun Pen.sky(part: DayPart) {
    val sky = com.carglance.app.sky(part); val day = part == DayPart.DAY
    fade(opaque(sky.colors), 0f, FLOOR)
    if (sky.stars > 0) stars(sky.stars, if (part == DayPart.NIGHT) 0.5f else 0.28f, dice(11))
    sky.sun?.let { light(it.halo, 0.95f, it.x, it.y, 0.42f); dot(it.x, it.y, it.size, it.color) }
    if (part == DayPart.NIGHT) {
        light(0xBFD4FF, 0.5f, 0.77f, 0.18f, 0.24f)
        dot(0.77f, 0.18f, 0.055f, 0xF4F7FF)
        dot(0.755f, 0.165f, 0.012f, 0xCBD6F2); dot(0.785f, 0.195f, 0.016f, 0xCBD6F2); dot(0.79f, 0.16f, 0.008f, 0xCBD6F2)
    }
    for ((x, y, width) in listOf(Triple(0.22f, 0.2f, 0.2f), Triple(0.6f, 0.3f, 0.26f), Triple(0.95f, 0.24f, 0.18f), Triple(0.08f, 0.38f, 0.16f)))
        for ((aside, down, size) in listOf(Triple(-0.3f, 0.02f, 0.5f), Triple(0f, 0f, 0.8f), Triple(0.34f, 0.03f, 0.55f)))
            light(sky.cloud, if (day) 0.75f else 0.4f, x + aside * width, y + down, size * width, 0.22f)
    shape(sky.far, 0f, 0.64f, 0f, 0.53f, 0.1f, 0.5f, 0.21f, 0.545f, 0.33f, 0.47f, 0.45f, 0.54f, 0.58f, 0.5f, 0.7f, 0.55f, 0.83f, 0.485f, 0.93f, 0.53f, 1f, 0.51f, 1f, 0.64f)
    shape(sky.near, 0f, 0.64f, 0f, 0.595f, 0.14f, 0.575f, 0.3f, 0.605f, 0.46f, 0.585f, 0.62f, 0.61f, 0.8f, 0.575f, 1f, 0.6f, 1f, 0.64f)
    fade(opaque(sky.road), FLOOR, 1f)
    // The road takes some of the sun's color.
    sky.sun?.let { onFloor { light(it.halo, if (day) 0.12f else 0.5f, it.x, 0.7f, 0.5f, 0.3f) } }
    repeat(5) { box(0.02f + it * 0.22f, 0.93f, 0.12f, 0.008f, 0xFFFFFF, if (day) 0.75f else 0.4f) }
}

private fun Pen.aurora() {
    fade(opaque(listOf(0x050B26, 0x0B2A4A, 0x11645F)), 0f, FLOOR)
    stars(46, 0.45f, dice(7))
    repeat(26) {
        val part = it / 25f
        light(if (it % 7 == 3) 0x7A5CFF else if (it % 3 == 0) 0x25D0E8 else 0x2BF0A0, 0.34f, -0.02f + part * 1.04f, 0.27f + sin(part * 5.2f) * 0.09f, 0.07f, 3.4f)
    }
    light(0x2BF0A0, 0.5f, 0.3f, 0.6f, 0.5f, 0.35f)
    light(0x7A5CFF, 0.45f, 0.85f, 0.6f, 0.4f, 0.35f)
    shape(0x07152B, 0f, 0.64f, 0f, 0.545f, 0.12f, 0.49f, 0.22f, 0.55f, 0.34f, 0.505f, 0.47f, 0.575f, 0.6f, 0.53f, 0.74f, 0.47f, 0.86f, 0.54f, 1f, 0.5f, 1f, 0.64f)
    fade(opaque(listOf(0x0B3B45, 0x061226, 0x040A1A)), FLOOR, 1f)
    light(0x2BF0A0, 0.35f, 0.35f, 0.66f, 0.5f, 0.25f)
}

private fun Pen.rain() {
    fade(opaque(listOf(0x0A0B2C, 0x1B1550, 0x3A1B63)), 0f, FLOOR)
    val random = dice(21)
    repeat(13) {
        val x = it / 13f; val width = 0.05f + random() * 0.05f; val height = 0.16f + random() * 0.3f
        box(x, FLOOR - height, width, height, 0x0B0A2A, 0.92f)
        repeat(kotlin.math.ceil(height * 70).toInt()) {
            if (random() > 0.35f) {
                val column = (random() * 4).toInt(); val row = (random() * height * 40).toInt()
                box(x + 0.008f + column * (width - 0.012f) / 4, FLOOR - height + 0.012f + row / 40f * 0.95f, 0.008f, 0.011f, if (random() > 0.5f) 0xFFC46B else 0x7FD8FF, 0.75f)
            }
        }
    }
    val colors = listOf(0xFF4FA0, 0xFF9A4A, 0x38D6FF, 0x7A5CFF, 0xFFD36B)
    val lamps = List(17) {
        val x = random(); val y = 0.3f + random() * 0.32f; val size = 0.018f + random() * 0.036f; val color = colors[(random() * 5).toInt()]
        dot(x, y, size, color, 0.3f)
        dot(x, y, size * 0.8f, color, 0.22f)
        Triple(x, color, size)
    }
    // The wet street mirrors the lamps as long stripes.
    fade(opaque(listOf(0x1A1242, 0x0B0826)), FLOOR, 1f)
    onFloor { for ((x, color, size) in lamps) light(color, 0.6f, x, 0.8f, size * 1.5f, 5.5f) }
    repeat(70) {
        val x = random() * 1.1f; val y = random(); val length = 0.03f + random() * 0.04f
        line(x, y, x - length * 0.18f, y + length, 0xCFE4FF, 0.1f + random() * 0.16f, 0.0018f)
    }
}

private fun Pen.grid() {
    fade(opaque(listOf(0x0E0636, 0x3A0F7A, 0xB8228F)), 0f, FLOOR)
    stars(34, 0.3f, dice(3))
    light(0xFF4FA0, 0.8f, 0.5f, 0.42f, 0.5f)
    canvas.save()
    canvas.clipPath(Path().apply { addCircle(0.5f * side, 0.4f * side, 0.25f * side, Path.Direction.CW) })
    fade(opaque(listOf(0xFFE27A, 0xFF8A4A, 0xFF3F96)), 0.15f, 0.65f)
    repeat(6) { box(0.2f, 0.42f + it * 0.038f, 0.6f, 0.006f + it * 0.0032f, 0x7A1A88) }
    canvas.restore()
    fade(opaque(listOf(0x2A0A5E, 0x0B0528)), FLOOR, 1f)
    for (step in -14..14) line(0.5f + step * 0.045f, FLOOR, 0.5f + step * 0.24f, 1f, 0xFF4FD0, 0.6f, 0.003f)
    repeat(9) { val y = FLOOR + 0.36f * (it / 8f).pow(2); line(0f, y, 1f, y, 0x38D6FF, 0.55f, 0.003f) }
}

/** A shadow with soft edges, made of thin layers. */
private fun softShadow(canvas: Canvas, box: RectF, strength: Float, blur: Float) {
    val layers = 16
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).also { it.color = argb(0, 1 - (1 - strength).pow(1f / layers)) }
    repeat(layers) {
        val move = blur * 2 * (1 - 2 * (it + 0.5f) / layers); val down = max(move, -box.height() * 0.45f)
        canvas.drawOval(box.left - move, box.top - down, box.right + move, box.bottom + down, paint)
    }
}

/** How the person wants a photo to look. No scene keeps the photo's own background. The offset is a part of the widget's width. */
data class PhotoLook(val scene: Backdrop? = Backdrop.NIGHT, val glow: Glow = Glow.PINK, val zoom: Float = 1f, val x: Float = 0f, val y: Float = 0f, val view: CarView? = null) {
    /** Keeps the car in the picture, and a plain photo without empty edges. */
    fun keptInside(photo: Bitmap, hasCar: Boolean): PhotoLook {
        val onScene = scene != null && hasCar
        val zoom = zoom.coerceIn(if (onScene) 0.5f else 1f, 4f)
        val short = minOf(photo.width, photo.height).toFloat()
        val wide = if (onScene) 0.3f else (photo.width / short * zoom - 1) / 2
        val high = if (onScene) 0.3f else (photo.height / short * zoom - 1) / 2
        return copy(zoom = zoom, x = x.coerceIn(-wide, wide), y = y.coerceIn(-high, high))
    }
}

/** Draws the widget picture. The fitting screen and the saved file both use it, so they always match. */
class Scenes(private val context: Context) {
    /** The photo of a place. Small tiles use a small copy, so twenty of them open quickly. */
    private fun place(scene: Backdrop, view: CarView, side: Float): Bitmap? {
        val name = "bg_${scene.id}" + (if (scene.hasTwoViews && view == CarView.FRONT) "_front" else "") + (if (side <= 330) "_small" else "")
        val id = context.resources.getIdentifier(name, "drawable", context.packageName)
        return if (id == 0) null else BitmapFactory.decodeResource(context.resources, id, BitmapFactory.Options().apply { inScaled = false })
    }

    val sample: Bitmap by lazy { BitmapFactory.decodeResource(context.resources, R.drawable.sample_car, BitmapFactory.Options().apply { inScaled = false }) }

    fun render(photo: Bitmap?, car: Bitmap?, look: PhotoLook, side: Int, part: DayPart = DayPart.DAY): Bitmap {
        val result = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(result)
        if (look.scene != null && car != null) drawCar(canvas, car, look, look.scene, part, side.toFloat())
        else if (photo != null) {
            val fill = side / minOf(photo.width, photo.height).toFloat() * look.zoom
            val width = photo.width * fill; val height = photo.height * fill
            val left = (side - width) / 2 + look.x * side; val top = (side - height) / 2 + look.y * side
            canvas.drawBitmap(photo, null, RectF(left, top, left + width, top + height), smooth())
        }
        return result
    }

    private fun smooth() = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)

    private fun drawCar(canvas: Canvas, original: Bitmap, look: PhotoLook, scene: Backdrop, part: DayPart, side: Float) {
        val pen = Pen(canvas, side)
        when (scene) {
            Backdrop.NIGHT -> pen.night(look.glow)
            Backdrop.SKY -> pen.sky(part)
            Backdrop.AURORA -> pen.aurora()
            Backdrop.RAIN -> pen.rain()
            Backdrop.GRID -> pen.grid()
            else -> place(scene, look.view ?: CarView.of(original.width, original.height), side)?.let { canvas.drawBitmap(it, null, RectF(0f, 0f, side, side), smooth()) }
        }
        var width = side * 0.9f * look.zoom; var height = width * original.height / original.width
        val tallest = side * 0.62f * look.zoom
        if (height > tallest) { width *= tallest / height; height = tallest }
        val left = (side - width) / 2 + look.x * side
        val bottom = side * (if (scene.isPhoto) 0.775f else 0.76f) + look.y * side
        val place = RectF(left, bottom - height, left + width, bottom)

        if (scene.isPhoto) {
            // Real light from above: a dark line where the tires stand, softer further out.
            softShadow(canvas, RectF(place.centerX() - width * 0.49f, bottom - height * 0.13f, place.centerX() + width * 0.49f, bottom + height * 0.07f), 0.7f, 0.02f * side)
            softShadow(canvas, RectF(place.centerX() - width * 0.455f, bottom - height * 0.125f, place.centerX() + width * 0.455f, bottom + height * 0.025f), 0.95f, 0.006f * side)
        } else if (scene == Backdrop.SKY) {
            // A bright road shows the shadow, so it is soft.
            pen.light(0x05061A, 0.95f, place.centerX() / side, (bottom - height * 0.03f) / side, width * 0.56f / side, 0.16f)
        } else {
            softShadow(canvas, RectF(left + width * 0.04f, bottom - height * 0.09f, left + width * 0.96f, bottom + height * 0.03f), 0.9f, 0.022f * side)
        }

        // Light on the edges, then the car itself, slightly darkened to sit in the scene. Made small in steps, so thin lines stay smooth.
        val car = shrink(original, width.toInt().coerceAtLeast(1), height.toInt().coerceAtLeast(1))
        if (!scene.isPhoto) {
            val offset = IntArray(2)
            val alpha = car.extractAlpha(Paint().also { it.maskFilter = BlurMaskFilter(max(1f, side * 0.02f), BlurMaskFilter.Blur.NORMAL) }, offset)
            canvas.drawBitmap(alpha, left + offset[0], place.top + offset[1] - side * 0.004f, Paint(Paint.FILTER_BITMAP_FLAG).also { it.color = argb(scene.rim(look.glow, part)) })
        }
        canvas.drawBitmap(car, null, place, smooth())
        val (color, strength) = scene.shade(part)
        canvas.drawBitmap(car, null, place, smooth().also { it.colorFilter = PorterDuffColorFilter(argb(color), PorterDuff.Mode.SRC_IN); it.alpha = (strength * 255).toInt() })
    }

    private fun shrink(image: Bitmap, width: Int, height: Int): Bitmap {
        var now = image
        while (now.width > width * 2 && now.height > height * 2) now = Bitmap.createScaledBitmap(now, now.width / 2, now.height / 2, true)
        return if (now.width > width) Bitmap.createScaledBitmap(now, width, height, true) else now
    }
}
