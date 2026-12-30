package com.carglance.app

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.RectF
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.util.SizeF
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import kotlin.concurrent.thread
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Puts the faces on the Home Screen and draws them again when needed. */
object Widgets {
    private val providers = mapOf(
        Kind.PHOTO to PhotoWidget::class.java, Kind.CLOCK to ClockWidget::class.java, Kind.DATES to DatesWidget::class.java, Kind.WEATHER to WeatherWidget::class.java,
        Kind.DRIVE to DriveWidget::class.java, Kind.PARKING to ParkingWidget::class.java, Kind.SERVICE to ServiceWidget::class.java,
    )
    fun provider(context: Context, kind: Kind) = ComponentName(context, providers.getValue(kind))
    private fun ids(context: Context, kind: Kind) = AppWidgetManager.getInstance(context).getAppWidgetIds(provider(context, kind))
    fun isPlaced(context: Context, kind: Kind) = ids(context, kind).isNotEmpty()
    fun anyPlaced(context: Context) = Kind.entries.any { isPlaced(context, it) }

    /** Opens the phone's own question to add this widget. False when its Home Screen cannot do that. */
    fun askToPlace(context: Context, kind: Kind): Boolean {
        val manager = AppWidgetManager.getInstance(context)
        return manager.isRequestPinAppWidgetSupported && manager.requestPinAppWidget(provider(context, kind), null, null)
    }

    /** Draws the widgets that are on the Home Screen, and plans the next time. Never on the main thread: it opens photos. */
    @Synchronized
    fun refresh(context: Context, kinds: Collection<Kind> = Kind.entries, now: Long = System.currentTimeMillis()) {
        val placed = Kind.entries.filter { isPlaced(context, it) }
        val setup = Store(context).load()
        val faces = Faces(context)
        for (kind in kinds) if (kind in placed) for (id in ids(context, kind)) runCatching { AppWidgetManager.getInstance(context).updateAppWidget(id, views(context, faces, kind, setup, id, now)) }.onFailure { Log.w("Carglance", "A widget could not be drawn", it) }
        plan(context, placed.mapNotNull { it.nextUpdate(now, setup) }.minOrNull())
        if (Kind.WEATHER in placed && !setup.isLocked(Kind.WEATHER)) Weather.checkSoon(context, setup.weather, now)
    }
    fun refreshSoon(context: Context, kinds: Collection<Kind> = Kind.entries) { val app = context.applicationContext; thread { refresh(app, kinds) } }

    private fun plan(context: Context, at: Long?) {
        val alarms = context.getSystemService(AlarmManager::class.java)
        val intent = PendingIntent.getBroadcast(context, 0, Intent(context, RefreshReceiver::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        // Not a wake-up alarm: with the screen off nobody sees a widget, so it waits until the phone is awake anyway.
        if (at == null) alarms.cancel(intent) else alarms.setWindow(AlarmManager.RTC, at, 10 * MINUTE, intent)
    }

    private fun views(context: Context, faces: Faces, kind: Kind, setup: Setup, id: Int, now: Long): RemoteViews {
        val options = AppWidgetManager.getInstance(context).getAppWidgetOptions(id)
        @Suppress("DEPRECATION") val sizes = options.getParcelableArrayList<SizeF>(AppWidgetManager.OPTION_APPWIDGET_SIZES)?.filter { it.width > 0 && it.height > 0 }?.distinct()?.take(4)
        return if (sizes.isNullOrEmpty()) view(context, faces, kind, setup, SizeF(160f, 160f), now)
        else RemoteViews(sizes.associateWith { view(context, faces, kind, setup, it, now, sizes.size) })
    }

    fun view(context: Context, faces: Faces, kind: Kind, setup: Setup, size: SizeF, now: Long, copies: Int = 1): RemoteViews {
        val density = context.resources.displayMetrics.density
        // Widgets may only hold so many pixels, so a very large one is drawn smaller and stretched.
        val scale = min(density, (if (copies > 2) 480f else 720f) / max(size.width, size.height))
        val face = faces.draw(kind, setup, now, max(1, (size.width * scale).roundToInt()), max(1, (size.height * scale).roundToInt()))
        fun dp(pixels: Float) = pixels / scale

        val views = RemoteViews(context.packageName, R.layout.widget)
        views.setImageViewBitmap(R.id.back, face.back)
        // A widget that is already there keeps its old parts, so everything is hidden before the parts of this moment are shown.
        for (part in clocks.map { it.id } + taps + listOf(R.id.hands, R.id.left_until, R.id.front)) views.setViewVisibility(part, View.GONE)
        views.setContentDescription(R.id.root, face.spoken)
        face.front?.let { views.setImageViewBitmap(R.id.front, it); views.setViewVisibility(R.id.front, View.VISIBLE) }
        fun place(view: Int, box: RectF) {
            views.setViewVisibility(view, View.VISIBLE)
            views.setViewLayoutWidth(view, dp(box.width()), TypedValue.COMPLEX_UNIT_DIP); views.setViewLayoutHeight(view, dp(box.height()), TypedValue.COMPLEX_UNIT_DIP)
            views.setViewLayoutMargin(view, RemoteViews.MARGIN_LEFT, dp(box.left), TypedValue.COMPLEX_UNIT_DIP); views.setViewLayoutMargin(view, RemoteViews.MARGIN_TOP, dp(box.top), TypedValue.COMPLEX_UNIT_DIP)
        }
        val free = clocks.toMutableList()
        for (ticker in face.tickers) {
            val shows = ticker.shows
            val slot = if (shows is Ticker.Until) R.id.left_until else free.first { it.isCentered == ticker.isCentered && it.isBold == ticker.isBold }.also { free.remove(it) }.id
            place(slot, ticker.box)
            views.setTextViewTextSize(slot, TypedValue.COMPLEX_UNIT_DIP, dp(ticker.size))
            views.setTextColor(slot, ticker.color)
            when (shows) {
                is Ticker.Clock -> { views.setCharSequence(slot, "setFormat12Hour", shows.pattern12); views.setCharSequence(slot, "setFormat24Hour", shows.pattern24) }
                is Ticker.Since -> { for (setter in listOf("setFormat12Hour", "setFormat24Hour")) views.setCharSequence(slot, setter, "H'h' mm'm'"); views.setString(slot, "setTimeZone", Faces.zoneSince(shows.start)) }
                is Ticker.Until -> { views.setChronometerCountDown(slot, true); views.setChronometer(slot, SystemClock.elapsedRealtime() + shows.end - now, null, true) }
            }
        }
        face.hands?.let { (hour, minute) ->
            val side = hour.width.toFloat()
            place(R.id.hands, RectF((face.back.width - side) / 2, (face.back.height - side) / 2, (face.back.width + side) / 2, (face.back.height + side) / 2))
            // The clock draws them at their own size, so they must be as large as their place.
            val density2 = (context.resources.displayMetrics.densityDpi * scale / density).roundToInt()
            hour.density = density2; minute.density = density2
            views.setIcon(R.id.hands, "setHourHand", Icon.createWithBitmap(hour)); views.setIcon(R.id.hands, "setMinuteHand", Icon.createWithBitmap(minute))
        }
        views.setOnClickPendingIntent(R.id.root, open(context, kind))
        for ((index, tap) in face.taps.withIndex()) {
            val slot = taps[index]
            place(slot, tap.second)
            views.setOnClickPendingIntent(slot, act(context, tap.first))
            views.setContentDescription(slot, when (tap.first) {
                Tap.START_DRIVE, Tap.STOP_DRIVE -> face.spoken
                Tap.PARK_ONE_HOUR -> spell(60, true)
                Tap.PARK_TWO_HOURS -> spell(120, true)
                Tap.LEAVE_SPOT -> t("End parking")
            })
        }
        return views
    }

    private class Slot(val id: Int, val isCentered: Boolean, val isBold: Boolean)
    private val clocks = listOf(
        Slot(R.id.center_1, true, false), Slot(R.id.center_2, true, false), Slot(R.id.center_bold_1, true, true), Slot(R.id.center_bold_2, true, true),
        Slot(R.id.start_1, false, false), Slot(R.id.start_2, false, false), Slot(R.id.start_bold_1, false, true),
    )
    private val taps = listOf(R.id.tap_1, R.id.tap_2)

    private fun open(context: Context, kind: Kind) = PendingIntent.getActivity(context, 0,
        Intent(context, MainActivity::class.java).setData(Uri.parse("carglance://${kind.id}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    private fun act(context: Context, tap: Tap) = PendingIntent.getBroadcast(context, 0,
        Intent(context, TapReceiver::class.java).setAction(tap.name), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    fun apply(tap: Tap, live: Live, now: Long) = when (tap) {
        Tap.START_DRIVE -> live.startDrive(now)
        Tap.STOP_DRIVE -> live.stopDrive(now)
        Tap.PARK_ONE_HOUR -> live.park("", now, now + HOUR)
        Tap.PARK_TWO_HOURS -> live.park("", now, now + 2 * HOUR)
        Tap.LEAVE_SPOT -> live.leaveSpot()
    }
}

/** Does work that is too slow for the main thread while Android keeps the app awake. */
fun BroadcastReceiver.inBackground(work: () -> Unit) {
    val pending = goAsync()
    thread { try { work() } finally { pending.finish() } }
}

abstract class CarWidget(private val kind: Kind) : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = inBackground { Widgets.refresh(context, listOf(kind)) }
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) = inBackground { Widgets.refresh(context, listOf(kind)) }
}
class PhotoWidget : CarWidget(Kind.PHOTO)
class ClockWidget : CarWidget(Kind.CLOCK)
class DatesWidget : CarWidget(Kind.DATES)
class WeatherWidget : CarWidget(Kind.WEATHER)
class DriveWidget : CarWidget(Kind.DRIVE)
class ParkingWidget : CarWidget(Kind.PARKING)
class ServiceWidget : CarWidget(Kind.SERVICE)

/** The planned time has come, or the clock, the time zone, the language or the app has changed. */
class RefreshReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = inBackground { Widgets.refresh(context) }
}

/** The buttons on the Drive and Parking widgets. */
class TapReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val tap = Tap.entries.firstOrNull { it.name == intent.action } ?: return
        inBackground {
            val store = Store(context)
            synchronized(Widgets) { store.save(Widgets.apply(tap, store.loadLive(), System.currentTimeMillis())) }
            Widgets.refresh(context, listOf(Kind.DRIVE, Kind.PARKING))
        }
    }
}
