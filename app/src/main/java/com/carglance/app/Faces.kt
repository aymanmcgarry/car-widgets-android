package com.carglance.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import android.text.format.DateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

const val NIGHT_COLOR = 0x0D0A30
const val WIDGET_BACK = 0x17124A
const val TRACK = 0x2C2766
const val INK = 0xEEF1FF
const val SOFT = 0xA9B2D8

/**
 * Text that Android keeps right by itself, without waking the phone: the time, the date, the length of a drive, the time left on a meter.
 * It has to be in the phone's own typeface. Everything else is part of the picture.
 */
data class Ticker(val shows: Shows, val box: RectF, val size: Float, val color: Int, val isCentered: Boolean, val isBold: Boolean = false) {
    sealed interface Shows
    data class Clock(val pattern12: String, val pattern24: String) : Shows
    data class Since(val start: Long) : Shows
    data class Until(val end: Long) : Shows
}

enum class Tap { START_DRIVE, STOP_DRIVE, PARK_ONE_HOUR, PARK_TWO_HOURS, LEAVE_SPOT }

/** One drawn widget: a picture, what ticks on top of it, two hands for the clocks that have them, and the places that do something when tapped. */
class Face(val back: Bitmap, val tickers: List<Ticker>, val hands: Pair<Bitmap, Bitmap>?, val front: Bitmap?, val taps: List<Pair<Tap, RectF>>, val spoken: String)

class Faces(private val context: Context) {
    private val regular = Typeface.createFromAsset(context.assets, "Sora-Regular.ttf")
    private val semibold = Typeface.createFromAsset(context.assets, "Sora-SemiBold.ttf")
    private val bold = Typeface.createFromAsset(context.assets, "Sora-Bold.ttf")
    private val store = Store(context)
    val uses24Hours get() = DateFormat.is24HourFormat(context)

    /** `picture` replaces the saved photo: the sample car, or one that is not saved yet. */
    fun draw(kind: Kind, setup: Setup, now: Long, width: Int, height: Int, picture: Bitmap? = null, style: ClockStyle = setup.shownClockStyle): Face {
        val sheet = Sheet(width, height, setup.glowFor(kind))
        val spoken = when (kind) {
            Kind.PHOTO -> sheet.photo(setup, now, picture ?: setup.photo(now)?.let { store.open(it, now) })
            Kind.CLOCK -> sheet.clock(style, now)
            Kind.DATES -> setup.nextDate(day(now)).let { if (it == null) sheet.prompt(kind) else sheet.countdown(it.title, Countdown.of(it.day.date(), day(now), it.repeats != Repeats.NEVER)) }
            Kind.WEATHER -> if (setup.isLocked(kind) || setup.weather == null) sheet.prompt(kind, setup.isLocked(kind) && setup.weather != null) else sheet.weather(setup.weather, now, picture ?: setup.photo(now)?.let { store.open(it, now) })
            Kind.DRIVE -> sheet.drive(setup.live, now)
            Kind.PARKING -> sheet.parking(setup.live, now)
            Kind.SERVICE -> if (setup.isLocked(kind) || setup.isUnset(kind)) sheet.prompt(kind, setup.isLocked(kind) && !setup.isUnset(kind)) else sheet.card(setup.service, setup.facts)
        }
        return Face(sheet.back, sheet.tickers, sheet.hands, sheet.front, sheet.taps, spoken)
    }

    /** One picture of the whole widget, for the app. */
    fun flat(face: Face, now: Long): Bitmap {
        val canvas = Canvas(face.back)
        val time = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault())
        face.hands?.let { (hour, minute) ->
            for ((hand, angle) in listOf(hour to (time.hour % 12 + time.minute / 60f) * 30, minute to time.minute * 6f)) {
                canvas.save()
                canvas.translate(face.back.width / 2f, face.back.height / 2f); canvas.rotate(angle)
                canvas.drawBitmap(hand, -hand.width / 2f, -hand.height / 2f, null)
                canvas.restore()
            }
        }
        for (ticker in face.tickers) {
            val text = when (val shows = ticker.shows) {
                is Ticker.Clock -> time.format(DateTimeFormatter.ofPattern(if (uses24Hours) shows.pattern24 else shows.pattern12, Locale.getDefault()))
                is Ticker.Since -> (now / MINUTE - shows.start / MINUTE).toInt().let { "${it / 60}h ${"%02d".format(it % 60)}m" }
                is Ticker.Until -> ((shows.end - now) / 1000).coerceAtLeast(0).let { s -> if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%02d:%02d".format(s / 60, s % 60) }
            }
            val paint = tickPaint(ticker.size, ticker.isBold).also { it.color = ticker.color }
            val metrics = paint.fontMetrics
            val x = if (ticker.isCentered) ticker.box.centerX() - paint.measureText(text) / 2 else ticker.box.left
            canvas.drawText(text, x, ticker.box.centerY() - (metrics.ascent + metrics.descent) / 2, paint)
        }
        face.front?.let { canvas.drawBitmap(it, 0f, 0f, null) }
        return face.back
    }

    private fun day(now: Long): LocalDate = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalDate()
    private fun tickPaint(size: Float, isBold: Boolean) = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).also { it.typeface = Typeface.create(Typeface.SANS_SERIF, if (isBold) 700 else 500, false); it.textSize = size }

    /** One widget while it is being drawn. Sizes are parts of the shorter side, as on the iPhone. */
    private inner class Sheet(val width: Int, val height: Int, val glow: Glow) {
        val back: Bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        var canvas = Canvas(back)
        val side = min(width, height).toFloat()
        val cx = width / 2f; val cy = height / 2f
        val tickers = mutableListOf<Ticker>()
        val taps = mutableListOf<Pair<Tap, RectF>>()
        var hands: Pair<Bitmap, Bitmap>? = null
        var front: Bitmap? = null

        fun fill(hex: Int, alpha: Float = 1f) = canvas.drawColor(argb(hex, alpha))
        fun paint(color: Int = argb(0)) = Paint(Paint.ANTI_ALIAS_FLAG).also { it.color = color }
        fun square(padding: Float) = (side * (0.5f - padding)).let { RectF(cx - it, cy - it, cx + it, cy + it) }
        fun gradient(box: RectF) = LinearGradient(box.left, box.top, box.right, box.bottom, argb(glow.partner), argb(glow.hex), Shader.TileMode.CLAMP)
        fun stroke(width: Float, box: RectF? = null, color: Int = argb(TRACK)) = paint(color).also { it.style = Paint.Style.STROKE; it.strokeWidth = width; it.strokeCap = Paint.Cap.ROUND; if (box != null) it.shader = gradient(box) }
        fun round(box: RectF, corner: Float, paint: Paint) = canvas.drawRoundRect(box, corner, corner, paint)

        fun line(face: Typeface) = regularLine(face)
        private fun regularLine(face: Typeface) = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).also { it.typeface = face }

        /** Writes one line and returns where the next one starts. Long text gets smaller, down to half, and then ends in dots. */
        fun write(text: String, x: Float, top: Float, size: Float, face: Typeface = semibold, color: Int = argb(INK), room: Float, center: Boolean = false, end: Boolean = false, shader: Shader? = null): Float {
            val paint = line(face).also { it.textSize = size; it.color = color; it.shader = shader }
            val fullHeight = paint.fontMetrics.let { it.descent - it.ascent }
            val wide = paint.measureText(text)
            if (wide > room) paint.textSize = max(size * 0.5f, size * room / wide)
            // Letters do not shrink evenly, so the first guess can be a hair too wide.
            while (paint.measureText(text) > room && paint.textSize > size * 0.5f) paint.textSize *= 0.98f
            val shown = TextUtils.ellipsize(text, paint, room, TextUtils.TruncateAt.END).toString()
            val metrics = paint.fontMetrics; val length = paint.measureText(shown)
            val left = if (center) x - length / 2 else if (end) x - length else x
            canvas.drawText(shown, left, top + fullHeight / 2 - (metrics.ascent + metrics.descent) / 2, paint)
            return top + fullHeight
        }
        fun lineHeight(size: Float, face: Typeface = semibold) = line(face).also { it.textSize = size }.fontMetrics.let { it.descent - it.ascent }

        /** The largest size, up to `size`, at which the widest text fits. */
        fun fit(sample: String, size: Float, room: Float, isBold: Boolean = false) = min(size, size * room / tickPaint(size, isBold).measureText(sample) * 0.97f)
        fun time(box: RectF, size: Float, center: Boolean = true, isBold: Boolean = false, color: Int = argb(INK)) =
            tickers.add(Ticker(Ticker.Clock("h:mm", "HH:mm"), box, fit("00:00", size, box.width(), isBold), color, center, isBold))
        fun date(skeleton: String, sample: String, box: RectF, size: Float, center: Boolean = true, isBold: Boolean = false, color: Int = argb(INK)) =
            datePattern(skeleton).let { tickers.add(Ticker(Ticker.Clock(it, it), box, fit(sample, size, box.width(), isBold), color, center, isBold)) }
        fun row(center: Float, high: Float, padding: Float = 0.08f) = RectF(side * padding, center - high / 2, width - side * padding, center + high / 2)

        fun ring(progress: Float) {
            val box = square(0.1f)
            canvas.drawOval(box, stroke(side * 0.065f))
            canvas.drawArc(box, -90f, 360 * progress.coerceIn(0.005f, 1f), false, stroke(side * 0.065f, box))
        }

        fun symbol(id: Int, box: RectF, color: Int? = null) {
            // Drawn on its own first, so the gradient only covers the symbol.
            val picture = Bitmap.createBitmap(max(1, box.width().roundToInt()), max(1, box.height().roundToInt()), Bitmap.Config.ARGB_8888)
            context.getDrawable(id)!!.mutate().also { it.setTint(color ?: -1); it.bounds = Rect(0, 0, picture.width, picture.height); it.draw(Canvas(picture)) }
            if (color == null) Canvas(picture).drawPaint(Paint().also { it.shader = gradient(RectF(0f, 0f, box.width(), box.height())); it.xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.SRC_IN) })
            canvas.drawBitmap(picture, box.left, box.top, null)
        }
        fun centered(size: Float, y: Float) = RectF(cx - size / 2, y - size / 2, cx + size / 2, y + size / 2)

        // The faces. Each returns what a screen reader says.

        /** Shown when a widget has nothing to show yet. It never mentions Plus: no ads and no prices in widgets. */
        fun prompt(kind: Kind, isLocked: Boolean = false): String {
            fill(WIDGET_BACK)
            symbol(if (isLocked) R.drawable.ic_lock else R.drawable.ic_edit, centered(side * 0.17f, cy - side * 0.2f))
            var y = write(kind.title, cx, cy - side * 0.07f, side * 0.12f, room = width - side * 0.16f, center = true)
            y = write(t("Open the app"), cx, y + side * 0.03f, side * 0.085f, regular, argb(SOFT), width - side * 0.16f, center = true)
            write(if (isLocked) t("to turn it on") else t("to set it up"), cx, y, side * 0.085f, regular, argb(SOFT), width - side * 0.16f, center = true)
            return if (isLocked) t("%s. Open the app to turn it on.", kind.title) else t("%s. Open the app to set it up.", kind.title)
        }

        /**
         * The middle of the picture, a little lower on wide widgets, so the car keeps its wheels. Most phones make widgets higher than
         * they are wide. The sky is stretched then, so the car keeps its front and back.
         */
        fun cover(image: Bitmap) {
            val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
            if (height > width && image.width == image.height) {
                val part = max(width * 1.05f, height / 1.3f); val sky = height - part; val left = (width - part) / 2
                // The further above the car, the more it is stretched. At the join it is not stretched at all, so nobody sees one.
                // Where the top is only plain sky, that alone is stretched, and the sun stays round.
                val isPlain = plainTop(image); val above = if (isPlain) part * PLAIN else (sky * 1.35f).coerceIn(part * 0.15f, part * CarSpot.END_OF_WORDS)
                val room = sky + above; val bend = sky / (room * room)
                val rows = 50; val points = FloatArray((rows + 1) * 4)
                for (row in 0..rows) {
                    val from = part * row / rows
                    val y = if (from >= above) sky + from else if (isPlain) from * room / above else room - 2 * (above - from) / (1 + sqrt(max(0f, 1 - 4 * bend * (above - from))))
                    points[row * 4] = left; points[row * 4 + 1] = y; points[row * 4 + 2] = left + part; points[row * 4 + 3] = y
                }
                canvas.drawBitmapMesh(image, 1, rows, points, 0, null, 0, paint)
                return
            }
            val scale = max(width / image.width.toFloat(), height / image.height.toFloat())
            val wide = (width / scale).roundToInt().coerceAtMost(image.width); val high = (height / scale).roundToInt().coerceAtMost(image.height)
            val top = ((0.86f * image.height - high).roundToInt()).coerceIn(0, image.height - high); val left = (image.width - wide) / 2
            canvas.drawBitmap(image, Rect(left, top, left + wide, top + high), RectF(0f, 0f, width.toFloat(), height.toFloat()), paint)
        }
        private fun plainTop(image: Bitmap): Boolean {
            val step = max(1, image.width / 90); val end = (image.height * PLAIN).toInt()
            for (y in 0 until end step step) for (x in 0 until image.width - step step step) {
                val a = image.getPixel(x, y); val b = image.getPixel(x + step, y)
                if (abs(Color.red(a) - Color.red(b)) + abs(Color.green(a) - Color.green(b)) + abs(Color.blue(a) - Color.blue(b)) > 18) return false
            }
            return true
        }
        /** Darkens the photo behind the words, so they can be read on a bright sky too. */
        fun shade(top: Boolean, bottom: Boolean) = canvas.drawPaint(Paint().also {
            it.shader = LinearGradient(0f, 0f, 0f, height.toFloat(), intArrayOf(argb(0, if (top) 0.62f else 0f), argb(0, if (top) 0.4f else 0f), 0, 0, argb(0, if (bottom) 0.6f else 0f)), floatArrayOf(0f, 0.26f, 0.5f, 0.72f, 1f), Shader.TileMode.CLAMP)
        })

        fun photo(setup: Setup, now: Long, image: Bitmap?): String {
            if (image == null) {
                fill(WIDGET_BACK)
                symbol(R.drawable.ic_add, centered(side * 0.26f, cy - side * 0.09f), argb(INK))
                write(t("Add your car"), cx, cy + side * 0.08f, side * 0.1f, room = width - side * 0.16f, center = true)
                return t("Add your car")
            }
            cover(image)
            val words = setup.photoWords; val name = if (words.name) setup.carName else ""
            shade(words.time || words.date, name.isNotEmpty())
            val left = side * 0.09f; val room = width - 2 * left; var y = side * 0.07f
            if (words.time) { time(RectF(left, y, left + room, y + side * 0.22f), side * 0.2f, false, true, -1); y += side * 0.22f }
            if (words.date) {
                val size = side * if (words.time) 0.075f else 0.09f
                date("EEEEMMMMd", longestDate("EEEEMMMMd"), RectF(left, y, left + room, y + size * 1.3f), size, false, false, -1)
            }
            if (name.isNotEmpty()) write(name, left, height - side * 0.07f - lineHeight(side * 0.09f), side * 0.09f, color = -1, room = room)
            return listOf(t("Photo of your car"), name).filter { it.isNotEmpty() }.joinToString(", ")
        }

        fun clock(style: ClockStyle, now: Long): String {
            fill(WIDGET_BACK)
            val time = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault())
            val progress = (time.hour * 60 + time.minute) / 1440f
            fun middle(size: Float, wide: Float) = RectF(cx - side * wide / 2, cy - side * size * 0.6f, cx + side * wide / 2, cy + side * size * 0.6f)
            when (style) {
                ClockStyle.RING -> { ring(progress); time(middle(0.23f, 0.62f), side * 0.23f) }
                ClockStyle.DIAL -> {
                    repeat(12) {
                        val isBig = it % 3 == 0; val wide = side * if (isBig) 0.03f else 0.015f
                        canvas.save(); canvas.rotate(it * 30f, cx, cy)
                        round(RectF(cx - wide / 2, cy - side * 0.42f, cx + wide / 2, cy - side * 0.34f), wide / 2, paint(if (isBig) argb(INK) else argb(SOFT, 0.5f)))
                        canvas.restore()
                    }
                    hands = hand { c, m -> c.drawRoundRect(RectF(m - side * 0.025f, m - side * 0.22f, m + side * 0.025f, m + side * 0.02f), side, side, paint(argb(INK))) } to hand { c, m ->
                        val box = RectF(m - side * 0.018f, m - side * 0.33f, m + side * 0.018f, m)
                        c.drawRoundRect(box, side, side, paint().also { it.shader = gradient(box) })
                        c.drawCircle(m, m, side * 0.045f, paint(argb(glow.hex)))
                    }
                }
                ClockStyle.DIGITS -> {
                    val size = fit("00", side * 0.5f, width - side * 0.16f, true)
                    tickers.add(Ticker(Ticker.Clock("h", "HH"), row(cy - side * 0.2f, side * 0.5f), size, argb(INK), true, true))
                    tickers.add(Ticker(Ticker.Clock("mm", "mm"), row(cy + side * 0.2f, side * 0.5f), size, argb(glow.hex), true, true))
                }
                ClockStyle.BAR -> {
                    val left = side * 0.11f; val box = RectF(left, cy + side * 0.26f, width - left, cy + side * 0.335f)
                    date("EEEd", longestDate("EEEd"), RectF(left, cy - side * 0.36f, width - left, cy - side * 0.2f), side * 0.12f, false, false, argb(SOFT))
                    time(RectF(left, cy - side * 0.17f, width - left, cy + side * 0.2f), side * 0.31f, false)
                    round(box, box.height() / 2, paint(argb(TRACK)))
                    round(RectF(box.left, box.top, box.left + max(box.height(), box.width() * progress), box.bottom), box.height() / 2, paint().also { it.shader = gradient(box) })
                }
                ClockStyle.DATE -> {
                    date("EEEE", longestDate("EEEE"), row(cy - side * 0.31f, side * 0.17f), side * 0.12f, color = argb(glow.hex))
                    tickers.add(Ticker(Ticker.Clock("d", "d"), row(cy - side * 0.01f, side * 0.48f), side * 0.44f, argb(INK), true, true))
                    time(row(cy + side * 0.31f, side * 0.2f), side * 0.16f)
                }
                ClockStyle.GAUGE -> {
                    canvas.translate(0f, side * 0.04f)
                    val box = square(0.14f)
                    canvas.drawArc(box, 150f, 240f, false, stroke(side * 0.07f))
                    canvas.drawArc(box, 150f, 240 * max(0.005f, progress), false, stroke(side * 0.07f, box))
                    repeat(9) {
                        canvas.save(); canvas.rotate(it * 30f - 120, cx, cy)
                        round(RectF(cx - side * 0.006f, cy - side * 0.295f, cx + side * 0.006f, cy - side * 0.265f), side * 0.006f, paint(argb(SOFT, 0.7f)))
                        canvas.restore()
                    }
                    canvas.translate(0f, -side * 0.04f)
                    time(middle(0.2f, 0.5f).also { it.offset(0f, side * 0.04f) }, side * 0.2f)
                    date("EEEd", longestDate("EEEd"), middle(0.1f, 0.5f).also { it.offset(0f, side * 0.29f) }, side * 0.095f, color = argb(SOFT))
                }
                ClockStyle.FLIP -> {
                    val wide = side * 0.41f; val half = side * 0.3f; val gap = side * 0.012f
                    front = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                    for ((index, pattern) in listOf(Ticker.Clock("h", "HH"), Ticker.Clock("mm", "mm")).withIndex()) {
                        val left = if (index == 0) cx - side * 0.02f - wide else cx + side * 0.02f
                        val card = RectF(left, cy - half, left + wide, cy + half)
                        round(card, side * 0.08f, paint(argb(TRACK)))
                        canvas.save(); canvas.clipRect(left, cy, left + wide, cy + half); round(card, side * 0.08f, paint(argb(0x231E5A))); canvas.restore()
                        Canvas(front!!).drawRect(left, cy - gap / 2, left + wide, cy + gap / 2, paint(argb(WIDGET_BACK)))
                        tickers.add(Ticker(pattern, card, fit("00", side * 0.31f, wide * 0.88f, true), if (index == 0) argb(INK) else argb(glow.hex), true, true))
                    }
                }
                ClockStyle.ORBIT -> {
                    for (across in listOf(0.76f, 0.54f)) canvas.drawCircle(cx, cy, side * across / 2, stroke(side * 0.012f))
                    hands = hand { c, m -> c.drawCircle(m, m - side * 0.27f, side * 0.065f, paint(argb(INK))) } to hand { c, m ->
                        // A tail behind the minute, like a comet.
                        val box = RectF(m - side * 0.38f, m - side * 0.38f, m + side * 0.38f, m + side * 0.38f)
                        repeat(30) { c.drawArc(box, -92f - it * 3, 3.4f, false, stroke(side * 0.022f, color = argb(glow.hex, 1 - it / 30f)).also { p -> p.strokeCap = Paint.Cap.BUTT }) }
                        c.drawCircle(m, m - side * 0.38f, side * 0.05f, paint(argb(glow.hex)))
                    }
                    time(middle(0.13f, 0.38f), side * 0.13f)
                }
            }
            return t("Clock")
        }
        /** A hand that points at 12, on a square as large as the clock. Android turns it. */
        fun hand(draw: (Canvas, Float) -> Unit): Bitmap = Bitmap.createBitmap(side.toInt(), side.toInt(), Bitmap.Config.ARGB_8888).also { it.density = context.resources.displayMetrics.densityDpi; draw(Canvas(it), side.toInt() / 2f) }

        /** The widest day of the year in this language, so the words keep fitting all year. */
        fun longestDate(skeleton: String): String { val paint = tickPaint(100f, false); return (0L until 365 step if (skeleton.contains("MMMM")) 5L else 1L).map { LocalDate.of(2027, 1, 1).plusDays(it).show(skeleton) }.maxBy { paint.measureText(it) } }

        fun countdown(title: String, text: Countdown): String {
            fill(WIDGET_BACK)
            ring(text.progress)
            val room = side * 0.58f
            val big = side * if (text.big.length > 3) 0.17f else 0.25f; val small = if (text.small.isEmpty()) 0f else side * 0.08f
            val total = lineHeight(big) + (if (small > 0) lineHeight(small, regular) else 0f) + lineHeight(side * 0.085f)
            var y = write(text.big, cx, cy - total / 2, big, room = room, center = true)
            if (small > 0) y = write(text.small, cx, y, small, regular, argb(SOFT), room, center = true)
            write(title, cx, y, side * 0.085f, room = side * 0.55f, center = true)
            return listOf(text.big, text.small, title).filter { it.isNotEmpty() }.joinToString(" ")
        }

        fun weather(forecast: Forecast, now: Long, image: Bitmap?): String {
            val hour = forecast.hour(now)
            if (image != null) cover(image) else canvas.drawPaint(Paint().also { it.shader = LinearGradient(0f, 0f, 0f, height.toFloat(), argb(0x1D3A6E), argb(0x0F1B38), Shader.TileMode.CLAMP) })
            if (hour != null) falling(hour.sky)
            shade(true, true)
            val left = side * 0.09f; val room = width - 2 * left; var y = side * 0.05f
            val degrees = hour?.let { degrees(it.celsius) }
            if (degrees != null) y = write(degrees, left, y, side * 0.21f, color = -1, room = room)
            val words = forecast.words(now) { clockTime(it, uses24Hours) } ?: t("No weather right now")
            write(words, left, if (degrees == null) side * 0.07f else y, side * 0.085f, color = -1, room = room)
            // The service asks for its name next to its weather.
            write("MET Norway", left, height - side * 0.06f - lineHeight(side * 0.06f, regular), side * 0.06f, regular, -1, room)
            return listOfNotNull(t("Weather"), degrees, words).joinToString(", ")
        }

        /** Rain, snow or fog in front of the car. The same drops every time, so the picture stands still between two updates. */
        fun falling(sky: Sky) {
            val random = dice(21)
            when (sky) {
                Sky.RAIN, Sky.STORM -> {
                    fill(0x0E1A30, if (sky == Sky.STORM) 0.4f else 0.26f)
                    repeat(if (sky == Sky.STORM) 120 else 85) {
                        val x = random() * 1.15f * width; val y = (random() * 1.1f - 0.1f) * height; val near = random(); val length = side * (0.04f + near * 0.07f)
                        canvas.drawLine(x, y, x - length * 0.22f, y + length, stroke(side * (0.003f + near * 0.004f), color = argb(0xFFFFFF, 0.2f + near * 0.35f)))
                    }
                }
                Sky.SNOW -> {
                    fill(0x8FA6C8, 0.16f)
                    repeat(95) { val near = random(); canvas.drawCircle(random() * width, random() * height, side * (0.004f + near * near * 0.014f), paint(argb(0xFFFFFF, 0.45f + near * 0.45f))) }
                }
                Sky.FOG -> canvas.drawPaint(Paint().also { it.shader = LinearGradient(0f, 0f, 0f, height.toFloat(), intArrayOf(argb(0x8E9BAE, 0.35f), argb(0xC9D2DE, 0.55f), argb(0x8E9BAE, 0.2f)), null, Shader.TileMode.CLAMP) })
                Sky.CLEAR, Sky.CLOUDS -> {}
            }
        }

        /** One tap anywhere on it starts the drive, the next one stops it. A driver should not have to aim. */
        fun drive(live: Live, now: Long): String {
            fill(WIDGET_BACK)
            val all = RectF(0f, 0f, width.toFloat(), height.toFloat())
            val driven = live.driven(now)
            if (driven == null) {
                taps.add(Tap.START_DRIVE to all)
                symbol(R.drawable.ic_wheel, centered(side * 0.42f, cy - side * 0.09f))
                write(t("Start drive"), cx, cy + side * 0.17f, side * 0.12f, room = width - side * 0.2f, center = true)
                return t("Start drive")
            }
            taps.add(Tap.STOP_DRIVE to all)
            ring(driven / Live.UNTIL_BREAK.toFloat())
            val isDue = driven >= Live.UNTIL_BREAK; val room = side * 0.58f
            val box = RectF(cx - room / 2, cy - side * 0.18f, cx + room / 2, cy + side * 0.05f)
            tickers.add(Ticker(Ticker.Since(live.driveStart!!), box, fit("00h 00m", side * 0.2f, room), argb(INK), true))
            val words = if (isDue) t("Time for a break") else t("Break at %s", clockTime(live.driveStart + Live.UNTIL_BREAK, uses24Hours))
            write(words, cx, cy + side * 0.05f, side * 0.085f, if (isDue) semibold else regular, if (isDue) argb(INK) else argb(SOFT), room, center = true)
            canvas.drawRoundRect(centered(side * 0.065f, cy + side * 0.23f), side * 0.012f, side * 0.012f, paint(argb(glow.hex)))
            return t("Driving for %s", spell((driven / MINUTE).toInt(), true)) + ". " + words + ". " + t("Tap to stop")
        }

        fun parking(live: Live, now: Long): String {
            fill(WIDGET_BACK)
            val edge = side * 0.1f; val room = width - 2 * edge; val sign = RectF(edge, edge, edge + side * 0.2f, edge + side * 0.2f)
            round(sign, side * 0.05f, paint(argb(TRACK)))
            write("P", sign.centerX(), sign.centerY() - lineHeight(side * 0.14f, bold) / 2, side * 0.14f, bold, room = side * 0.2f, center = true, shader = gradient(sign))
            val beside = sign.right + side * 0.05f
            fun title(text: String, size: Float, space: Float) = write(text, beside, sign.centerY() - lineHeight(size) / 2, size, room = space)
            if (!live.isParked(now)) {
                title(t("Parking"), side * 0.12f, width - edge - beside)
                val gap = side * 0.06f; val wide = (room - gap) / 2
                for ((index, tap) in listOf(Tap.PARK_ONE_HOUR, Tap.PARK_TWO_HOURS).withIndex()) {
                    val left = edge + index * (wide + gap); val button = RectF(left, height - edge - side * 0.42f, left + wide, height - edge)
                    round(button, side * 0.09f, paint(argb(TRACK)))
                    write(spell(60 * (index + 1)), button.centerX(), button.centerY() - lineHeight(side * 0.17f) / 2, side * 0.17f, room = wide * 0.86f, center = true)
                    taps.add(tap to button)
                }
                return t("Parking")
            }
            val done = RectF(width - edge - side * 0.2f, edge, width - edge, edge + side * 0.2f)
            canvas.drawOval(done, paint(argb(TRACK)))
            symbol(R.drawable.ic_done, RectF(done).also { it.inset(side * 0.045f, side * 0.045f) }, argb(INK))
            // The place to tap is larger than what is drawn.
            taps.add(Tap.LEAVE_SPOT to RectF(done.left - side * 0.08f, 0f, width.toFloat(), done.bottom + side * 0.08f))
            val left = live.minutesLeft(now)
            // Without a meter the spot is what matters, so it stands large below.
            title(if (left == null || live.spot.isEmpty()) t("Parked") else live.spot, side * 0.1f, done.left - beside - side * 0.03f)
            val ends = live.meter(now)
            if (left != null && ends != null) {
                val bar = RectF(edge, height - edge - side * 0.24f, width - edge, height - edge - side * 0.175f)
                val box = RectF(edge, bar.top - side * 0.34f, width - edge, bar.top - side * 0.02f)
                if (left == 0) write(t("Time is up"), edge, box.centerY() - lineHeight(side * 0.2f) / 2, side * 0.2f, room = room)
                else tickers.add(Ticker(Ticker.Until(ends), box, fit(if (left >= 60) "00:00:00" else "00:00", side * 0.27f, room), argb(INK), false))
                round(bar, bar.height() / 2, paint(argb(TRACK)))
                round(RectF(bar.left, bar.top, bar.left + max(bar.height(), bar.width() * live.meterLeft(now)), bar.bottom), bar.height() / 2, paint().also { it.shader = gradient(bar) })
                write(t("Until %s", clockTime(ends, uses24Hours)), edge, bar.bottom + side * 0.03f, side * 0.1f, regular, argb(SOFT), room)
            } else {
                val lines = wrap(live.spot, side * 0.2f, room)
                val high = lineHeight(side * 0.2f, bold) * 0.92f; var y = height - edge - high * lines.size
                for (text in lines) { write(text, edge, y, side * 0.2f, bold, room = room); y += high }
            }
            val time = left?.let { if (it == 0) t("Time is up") else t("%s left", spell(it, true)) }
            return listOfNotNull(live.spot.ifEmpty { t("Parked") }, time).joinToString(". ")
        }
        /** Up to three lines, broken between words. */
        fun wrap(text: String, size: Float, room: Float): List<String> {
            val paint = line(bold).also { it.textSize = size }; val lines = mutableListOf<String>()
            for (word in text.split(' ')) {
                val last = lines.lastOrNull()
                if (last != null && (paint.measureText("$last $word") <= room || lines.size == 3)) lines[lines.size - 1] = "$last $word" else lines.add(word)
            }
            return lines
        }

        fun band(high: Float) = canvas.drawRect(0f, 0f, width.toFloat(), high, Paint().also { it.shader = LinearGradient(0f, 0f, width.toFloat(), 0f, argb(glow.band.first), argb(glow.band.second), Shader.TileMode.CLAMP) })

        /** One card about the car: the next service, like the sticker a garage leaves on the windshield, and what people look up at a gas pump. */
        fun card(note: ServiceNote?, facts: CarFacts): String {
            fill(WIDGET_BACK)
            val left = side * 0.1f; val room = width - 2 * left
            val mileage = note?.mileage?.let { "${grouped(it)} ${note.unit}" }
            when {
                note == null -> rows(facts, side * 0.1f, height - side * 0.1f, side * 0.085f, side * if (facts.rows.size > 2) 0.115f else 0.15f, side * 0.055f)
                facts.isEmpty -> {
                    band(side * 0.3f)
                    write(note.shownTitle, cx, side * 0.15f - lineHeight(side * 0.115f) / 2, side * 0.115f, color = -1, room = room, center = true)
                    val middle = (side * 0.3f + height) / 2
                    if (note.mileage != null) {
                        val total = lineHeight(side * 0.25f, bold) + lineHeight(side * 0.11f) + if (note.day != null) lineHeight(side * 0.09f, regular) else 0f
                        var y = write(grouped(note.mileage), cx, middle - total / 2, side * 0.25f, bold, room = room, center = true)
                        y = write(note.unit, cx, y, side * 0.11f, color = argb(SOFT), room = room, center = true)
                        note.shownDay?.let { write(t("or %s", it), cx, y, side * 0.09f, regular, argb(SOFT), room, center = true) }
                    } else note.shownDay?.let { write(it, cx, middle - lineHeight(side * 0.17f, bold) / 2, side * 0.17f, bold, room = room, center = true) }
                }
                else -> {
                    val second = if (note.mileage != null) note.shownDay else null
                    val high = side * if (second != null) 0.44f else 0.36f
                    band(high)
                    val total = lineHeight(side * 0.085f) + lineHeight(side * 0.145f, bold) + if (second != null) lineHeight(side * 0.075f, regular) else 0f
                    var y = write(note.shownTitle, left, (high - total) / 2, side * 0.085f, color = -1, room = room)
                    y = write(mileage ?: note.shownDay.orEmpty(), left, y, side * 0.145f, bold, -1, room)
                    second?.let { write(t("or %s", it), left, y, side * 0.075f, regular, -1, room) }
                    rows(facts, high + side * 0.03f, height - side * 0.05f, side * 0.08f, side * 0.095f, side * 0.01f)
                }
            }
            return (listOfNotNull(note?.shownTitle, mileage, note?.shownDay) + facts.rows.map { "${it.first} ${it.second}" }).joinToString(", ")
        }
        fun rows(facts: CarFacts, top: Float, bottom: Float, name: Float, value: Float, gap: Float) {
            val rows = facts.rows; val left = side * 0.1f; val room = width - 2 * left
            val high = min(lineHeight(value, bold), (bottom - top - gap * (rows.size - 1)) / rows.size)
            var y = (top + bottom) / 2 - (high * rows.size + gap * (rows.size - 1)) / 2
            for ((title, text) in rows) {
                val space = line(semibold).also { it.textSize = name }.measureText(title)
                write(title, left, y + high / 2 - lineHeight(name) / 2, name, color = argb(glow.hex), room = room * 0.6f)
                write(text, width - left, y + high / 2 - lineHeight(value, bold) / 2, value, bold, room = room - min(space, room * 0.6f) - name * 0.5f, end = true)
                y += high + gap
            }
        }
    }

    companion object {
        private val fahrenheit = setOf("US", "LR", "BS", "BZ", "KY", "PW", "FM", "MH")
        fun degrees(celsius: Double, region: String = Locale.getDefault().country): String = "${(if (region in fahrenheit) celsius * 1.8 + 32 else celsius).roundToInt()}°"
        /**
         * A time zone in which a clock shows how long ago something started: 0h 45m. Android then counts on by itself.
         * Never more than 12 hours away: with more than 18, Android's own clock crashes, and the Home Screen with it.
         */
        fun zoneSince(start: Long): String {
            val since = Math.floorMod(start / MINUTE, 1440L).toInt(); val ahead = if (since > 720) 1440 - since else -since
            return "GMT%s%02d:%02d".format(Locale.ROOT, if (ahead < 0) "-" else "+", abs(ahead) / 60, abs(ahead) % 60)
        }
    }
}

/** How much of the top of a photo is looked at to see if it is plain sky. */
private const val PLAIN = 0.08f
