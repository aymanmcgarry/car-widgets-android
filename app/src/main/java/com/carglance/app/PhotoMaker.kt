package com.carglance.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.net.Uri
import org.tensorflow.lite.Interpreter
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Turns a photo into a car without its background. All of it runs on the phone, nothing is sent anywhere. */
class PhotoMaker(private val context: Context) {
    /** Reads the photo small and the right way up, so a huge photo cannot use up the memory. */
    fun open(uri: Uri): Bitmap? = runCatching {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
            val scale = min(1f, LONGEST / max(info.size.width, info.size.height).toFloat())
            decoder.setTargetSize(max(1, (info.size.width * scale).toInt()), max(1, (info.size.height * scale).toInt()))
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.isMutableRequired = false
        }.let { if (it.config == Bitmap.Config.ARGB_8888) it else it.copy(Bitmap.Config.ARGB_8888, false) }
    }.getOrNull()

    fun prepare(photo: Bitmap): Draft = cutOut(photo).let { Draft(photo, it, it?.let(::suggestGlow) ?: Glow.PINK) }

    /** The car is what stands in the middle, or a little below it. Someone who taps on their car says exactly where it is. */
    fun cutOut(photo: Bitmap, at: Pair<Float, Float>? = null): Bitmap? = runCatching {
        val spots = if (at != null) listOf(at) else listOf(0.5f to 0.55f, 0.5f to 0.65f, 0.4f to 0.55f, 0.6f to 0.55f)
        interpreter().use { finder -> spots.firstNotNullOfOrNull { cut(finder, photo, it) } }
    }.getOrNull()

    /** Looks twice: once to find the car, and once at only the car, which follows its edge much closer. */
    private fun cut(finder: Interpreter, photo: Bitmap, spot: Pair<Float, Float>): Bitmap? {
        val rough = mask(finder, photo, spot); val box = bounds(photo, rough) ?: return null
        val margin = (box.width() * 0.06f).toInt()
        val near = Rect(max(0, box.left - margin), max(0, box.top - margin), min(photo.width, box.right + margin), min(photo.height, box.bottom + margin))
        val part = Bitmap.createBitmap(photo, near.left, near.top, near.width(), near.height())
        val there = ((spot.first * photo.width - near.left) / near.width()).coerceIn(0f, 1f) to ((spot.second * photo.height - near.top) / near.height()).coerceIn(0f, 1f)
        val fine = mask(finder, part, there); val again = bounds(part, fine)
        // The second look may lose the car. Then the first one counts.
        return if (again != null && again.width() > box.width() * 0.85f && again.height() > box.height() * 0.8f) cut(part, fine) else cut(photo, rough)
    }

    private fun interpreter(): Interpreter = context.assets.openFd("magic_touch.tflite").use { model ->
        FileInputStream(model.fileDescriptor).channel.use { Interpreter(it.map(FileChannel.MapMode.READ_ONLY, model.startOffset, model.declaredLength), Interpreter.Options().setNumThreads(4)) }
    }

    /** How much of each spot is car, from 0 to 1, on a square of 512 by 512 around the photo. */
    private fun mask(finder: Interpreter, photo: Bitmap, spot: Pair<Float, Float>): FloatArray {
        val longest = max(photo.width, photo.height).toFloat(); val scale = SIZE / longest
        val left = (SIZE - photo.width * scale) / 2; val top = (SIZE - photo.height * scale) / 2
        val square = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        Canvas(square).drawBitmap(photo, null, RectF(left, top, SIZE - left, SIZE - top), Paint(Paint.FILTER_BITMAP_FLAG))
        val pixels = IntArray(SIZE * SIZE).also { square.getPixels(it, 0, SIZE, 0, 0, SIZE, SIZE) }
        val x = left + spot.first * photo.width * scale; val y = top + spot.second * photo.height * scale
        val input = ByteBuffer.allocateDirect(SIZE * SIZE * 16).order(ByteOrder.nativeOrder())
        for (i in pixels.indices) {
            val color = pixels[i]; val aside = i % SIZE - x; val down = i / SIZE - y
            input.putFloat(Color.red(color) / 255f).putFloat(Color.green(color) / 255f).putFloat(Color.blue(color) / 255f)
            input.putFloat(if (aside * aside + down * down <= 49) 1f else 0f)
        }
        input.rewind()
        val output = ByteBuffer.allocateDirect(SIZE * SIZE * 4).order(ByteOrder.nativeOrder())
        finder.run(input, output)
        output.rewind()
        return FloatArray(SIZE * SIZE).also { output.asFloatBuffer().get(it) }
    }

    companion object {
        const val SIZE = 512
        const val LONGEST = 1400f

        /** Where the car is in the photo. Null when what was found is tiny, or the whole photo: that is not a car. */
        private fun bounds(photo: Bitmap, mask: FloatArray): Rect? {
            keepLargest(mask)
            val scale = SIZE / max(photo.width, photo.height).toFloat()
            val left = (SIZE - photo.width * scale) / 2; val top = (SIZE - photo.height * scale) / 2
            var (minX, minY) = SIZE to SIZE; var (maxX, maxY) = -1 to -1; var count = 0
            for (i in mask.indices) if (mask[i] > 0.5f) {
                val x = i % SIZE; val y = i / SIZE
                minX = min(minX, x); maxX = max(maxX, x); minY = min(minY, y); maxY = max(maxY, y); count++
            }
            val area = photo.width * scale * photo.height * scale
            if (maxX - minX < photo.width * scale * 0.2f || count < area * 0.02f || count > area * 0.95f) return null

            val x0 = max(0, ((minX - 1 - left) / scale).toInt()); val x1 = min(photo.width, ((maxX + 2 - left) / scale).toInt() + 1)
            val y0 = max(0, ((minY - 1 - top) / scale).toInt()); val y1 = min(photo.height, ((maxY + 2 - top) / scale).toInt() + 1)
            return Rect(x0, y0, x1, y1)
        }

        /** Cuts the photo along the mask. */
        fun cut(photo: Bitmap, mask: FloatArray): Bitmap? {
            val box = bounds(photo, mask) ?: return null
            val scale = SIZE / max(photo.width, photo.height).toFloat()
            val left = (SIZE - photo.width * scale) / 2; val top = (SIZE - photo.height * scale) / 2
            val x0 = box.left; val y0 = box.top; val width = box.width(); val height = box.height()
            val pixels = IntArray(width * height).also { photo.getPixels(it, 0, width, x0, y0, width, height) }
            for (y in 0 until height) for (x in 0 until width) {
                // Between the spots of the mask, so the edge has no steps.
                val mx = ((x + x0 + 0.5f) * scale + left - 0.5f).coerceIn(0f, SIZE - 1.001f); val my = ((y + y0 + 0.5f) * scale + top - 0.5f).coerceIn(0f, SIZE - 1.001f)
                val ix = mx.toInt(); val iy = my.toInt(); val fx = mx - ix; val fy = my - iy; val at = iy * SIZE + ix
                val upper = mask[at] * (1 - fx) + mask[at + 1] * fx; val lower = mask[at + SIZE] * (1 - fx) + mask[at + SIZE + 1] * fx
                // A little tighter than the mask, so none of the old background shines along the edge.
                val alpha = (((upper * (1 - fy) + lower * fy) - 0.35f) / 0.45f).coerceIn(0f, 1f)
                val i = y * width + x
                pixels[i] = (pixels[i] and 0xFFFFFF) or ((alpha * 255).toInt() shl 24)
            }
            return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
        }

        /** Loose spots far from the car, such as a bit of another car, are left out. */
        private fun keepLargest(mask: FloatArray) {
            val group = IntArray(mask.size); val queue = IntArray(mask.size)
            var groups = 0; var best = 0; var bestSize = 0
            for (start in mask.indices) if (mask[start] > 0.2f && group[start] == 0) {
                groups++
                var head = 0; var tail = 0
                queue[tail++] = start; group[start] = groups
                while (head < tail) {
                    val at = queue[head++]; val x = at % SIZE
                    fun visit(next: Int) { if (next in mask.indices && group[next] == 0 && mask[next] > 0.2f) { group[next] = groups; queue[tail++] = next } }
                    if (x > 0) visit(at - 1); if (x < SIZE - 1) visit(at + 1); visit(at - SIZE); visit(at + SIZE)
                }
                if (tail > bestSize) { bestSize = tail; best = groups }
            }
            for (i in mask.indices) if (group[i] != best) mask[i] = 0f
        }

        /** Picks the glow color furthest from the paint, so the car stands out. */
        fun suggestGlow(car: Bitmap): Glow {
            var red = 0L; var green = 0L; var blue = 0L; var count = 0L
            for (y in 0 until car.height step 4) for (x in 0 until car.width step 4) car.getPixel(x, y).let {
                if (Color.alpha(it) > 200) { red += Color.red(it); green += Color.green(it); blue += Color.blue(it); count++ }
            }
            return if (count == 0L) Glow.PINK else suited((red / count).toInt(), (green / count).toInt(), (blue / count).toInt())
        }
        fun suited(red: Int, green: Int, blue: Int): Glow {
            val paint = FloatArray(3).also { Color.RGBToHSV(red, green, blue, it) }
            // White, silver, gray and black cars suit any color.
            if (paint[1] <= 0.2f) return Glow.PINK
            fun distance(glow: Glow): Float { val other = FloatArray(3).also { Color.colorToHSV(argb(glow.hex), it) }; return abs(other[0] - paint[0]).let { min(it, 360 - it) } }
            return listOf(Glow.PINK, Glow.ORANGE, Glow.VIOLET, Glow.SKY, Glow.MINT).maxBy(::distance)
        }
    }
}
