package com.carglance.app

import android.Manifest
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.CancellationSignal
import android.os.PowerManager
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream
import kotlin.concurrent.thread
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * The weather, from the Norwegian Meteorological Institute (MET Norway), free under CC BY 4.0. The owner accepted its terms on December 29, 2026.
 * They ask for a name in every request, at most 20 requests a second from everyone together, no request before the last answer runs out,
 * and none while nobody is using the app or its widget. See https://api.met.no/doc/TermsOfService
 */
object Weather {
    const val SOURCE = "https://api.met.no/"
    const val LICENSE = "https://creativecommons.org/licenses/by/4.0/"
    private const val NAME = "Carglance/${BuildConfig.VERSION_NAME} jobcatcherapp.com"

    /** About 10 km: enough for the weather, too rough for an address. */
    fun rough(degrees: Double) = (degrees * 10).roundToInt() / 10.0

    fun mayAskWhere(context: Context) = context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    /** Where the phone is, only while the app is open. Blocks for up to ten seconds. */
    fun place(context: Context): Pair<Double, Double>? {
        if (!mayAskWhere(context)) return null
        val manager = context.getSystemService(LocationManager::class.java)
        val provider = listOf(LocationManager.FUSED_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER).firstOrNull { runCatching { manager.isProviderEnabled(it) }.getOrDefault(false) } ?: return null
        var found: Location? = null
        try {
            found = manager.getLastKnownLocation(provider)?.takeIf { System.currentTimeMillis() - it.time < HOUR }
            if (found == null) {
                val ready = CountDownLatch(1); val stop = CancellationSignal()
                manager.getCurrentLocation(provider, stop, { it.run() }) { found = it; ready.countDown() }
                if (!ready.await(10, TimeUnit.SECONDS)) stop.cancel()
            }
        } catch (_: SecurityException) { return null } catch (_: IllegalArgumentException) { return null }
        return found?.let { rough(it.latitude) to rough(it.longitude) }
    }

    /** Asks for the weather and keeps it. False when there was no answer: then the old weather stays. */
    fun refresh(context: Context, latitude: Double, longitude: Double, now: Long = System.currentTimeMillis()): Boolean {
        val answer = runCatching { ask(latitude, longitude, now) }.getOrNull() ?: return false
        Store(context).save(answer)
        return true
    }

    private fun ask(latitude: Double, longitude: Double, now: Long): Forecast? {
        val connection = URL("https://api.met.no/weatherapi/locationforecast/2.0/compact?lat=%.1f&lon=%.1f".format(Locale.ROOT, latitude, longitude)).openConnection() as HttpURLConnection
        connection.connectTimeout = 10_000; connection.readTimeout = 10_000
        connection.setRequestProperty("User-Agent", NAME); connection.setRequestProperty("Accept-Encoding", "gzip")
        try {
            if (connection.responseCode !in 200..203) return null
            val body = connection.inputStream.let { if (connection.contentEncoding == "gzip") GZIPInputStream(it) else it }.use { it.readBytes().decodeToString() }
            val expires = connection.getHeaderFieldDate("Expires", 0)
            return read(body, now)?.copy(latitude = latitude, longitude = longitude, goodUntil = expires.coerceIn(0, now + 6 * HOUR))
        } finally { connection.disconnect() }
    }

    /** The hours of the next day and a half. Later ones come in steps of six hours, which would not be right for each hour. */
    fun read(answer: String, now: Long): Forecast? {
        val steps = JSONObject(answer).getJSONObject("properties").getJSONArray("timeseries")
        val hours = (0 until steps.length()).mapNotNull { i ->
            val step = steps.getJSONObject(i); val data = step.getJSONObject("data")
            val symbol = data.optJSONObject("next_1_hours")?.getJSONObject("summary")?.getString("symbol_code") ?: return@mapNotNull null
            Forecast.Hour(Instant.parse(step.getString("time")).toEpochMilli(), data.getJSONObject("instant").getJSONObject("details").getDouble("air_temperature"), sky(symbol))
        }.filter { it.start > now - HOUR && it.start < now + 36 * HOUR }
        return if (hours.isEmpty()) null else Forecast(now, hours)
    }

    fun sky(symbol: String): Sky = when {
        "thunder" in symbol -> Sky.STORM
        "snow" in symbol || "sleet" in symbol -> Sky.SNOW
        "rain" in symbol -> Sky.RAIN
        symbol.startsWith("fog") -> Sky.FOG
        symbol.startsWith("clearsky") || symbol.startsWith("fair") -> Sky.CLEAR
        else -> Sky.CLOUDS
    }

    fun isFar(from: Forecast, latitude: Double, longitude: Double) = abs(from.latitude - latitude) > 0.35 || abs(from.longitude - longitude) > 0.5

    /** For the widget: asks again for the same place, once the old answer is three hours old and someone has the screen on. */
    fun checkSoon(context: Context, last: Forecast?, now: Long) {
        if (last == null || !last.isOld(now) || !context.getSystemService(PowerManager::class.java).isInteractive) return
        val jobs = context.getSystemService(JobScheduler::class.java)
        if (jobs.getPendingJob(1) != null) return
        // Not at the same moment on every phone.
        jobs.schedule(JobInfo.Builder(1, ComponentName(context, WeatherJob::class.java)).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setMinimumLatency((Math.random() * 60_000).toLong()).build())
    }
}

class WeatherJob : JobService() {
    override fun onStartJob(job: JobParameters): Boolean {
        thread {
            Store(this).loadWeather()?.let { if (it.isOld(System.currentTimeMillis())) Weather.refresh(this, it.latitude, it.longitude) }
            Widgets.refresh(this, listOf(Kind.WEATHER))
            jobFinished(job, false)
        }
        return true
    }
    override fun onStopJob(job: JobParameters) = false
}
