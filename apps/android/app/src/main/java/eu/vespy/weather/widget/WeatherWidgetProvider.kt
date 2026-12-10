package eu.vespy.weather.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.ComponentName
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.util.SizeF
import android.widget.RemoteViews
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import eu.vespy.weather.MainActivity
import eu.vespy.weather.R
import eu.vespy.weather.withSavedAppLocale
import eu.vespy.weather.data.TemperatureTimeline
import eu.vespy.weather.data.WeatherApi
import eu.vespy.weather.data.WeatherPreferences
import eu.vespy.weather.data.forWidgetForecast
import eu.vespy.weather.data.visibleAlerts
import eu.vespy.weather.diagnostics.WidgetFrameCache
import eu.vespy.weather.ui.DEFAULT_LOCATIONS
import eu.vespy.weather.ui.ForecastGraphics
import eu.vespy.weather.ui.forecastSummaryText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

open class WeatherWidgetProvider : AppWidgetProvider() {
    protected open val advisoryFooter = false
    protected open val compactStrip = false

    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        val result = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val preferences = WeatherPreferences(context)
                val savedLocations = preferences.locations(DEFAULT_LOCATIONS)
                val fallbackLocation = preferences.activeLocation(savedLocations.first())
                val widgetLocations = appWidgetIds.associateWith { preferences.widgetLocation(it, fallbackLocation) }
                val temperatureUnit = preferences.temperatureUnit()
                val displaySettings = preferences.displaySettings()
                val localizedContext = context.withSavedAppLocale()
                val language = displaySettings.language.takeUnless { it == "system" }
                    ?: localizedContext.resources.configuration.locales[0].toLanguageTag()
                val forecasts = mutableMapOf<Pair<Double, Double>, eu.vespy.weather.data.WeatherForecast>()
                appWidgetIds.forEach { widgetId ->
                    val location = widgetLocations.getValue(widgetId)
                    val widgetSettings = preferences.widgetDisplaySettings(widgetId, displaySettings)
                    val locationKey = location.latitude to location.longitude
                    val forecast = if (widgetSettings.demo) widgetDemoForecast() else forecasts[locationKey]
                        ?: WeatherApi().forecast(location, language = language).also { forecasts[locationKey] = it }
                    // Read dismissals after the network request. A render started before the user
                    // dismissed an alert must not overwrite a newer widget frame with stale state.
                    val dismissedAlertKeys = preferences.dismissedAlertKeys()
                    val visibleAlerts = forecast.visibleAlerts(location, dismissedAlertKeys)
                    val visibleAlert = visibleAlerts.firstOrNull().takeIf { widgetSettings.showAlerts }
                    val options = manager.getAppWidgetOptions(widgetId)
                    val density = context.resources.displayMetrics.density.coerceAtMost(2f)
                    val forecastHours = preferences.widgetForecastHours(widgetId)
                    val dark = when (widgetSettings.theme) {
                        "dark" -> true
                        "light" -> false
                        else -> context.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK == android.content.res.Configuration.UI_MODE_NIGHT_YES
                    }
                    val viewsBySize = widgetSizes(context, options).associateWith { size ->
                        val widthDp = size.width.roundToInt().coerceAtLeast(40)
                        val heightDp = size.height.roundToInt().coerceAtLeast(40)
                        val columns = (widthDp / 80).coerceIn(1, 8)
                        val rows = if (compactStrip) 1 else widgetRowCount(heightDp)
                        val rawWidth = (widthDp * density).roundToInt()
                        val rawHeight = (heightDp * density).roundToInt()
                        val bitmapScale = min(1f, min(MAX_BITMAP_SIZE.toFloat() / rawWidth, MAX_BITMAP_SIZE.toFloat() / rawHeight))
                        val bitmapWidth = (rawWidth * bitmapScale).roundToInt()
                        val bitmapHeight = (rawHeight * bitmapScale).roundToInt()
                        val hourly = forecast.hourly.take(forecastHours.coerceIn(6, 120))
                        val renderedPoints = hourly.forWidgetForecast(forecastHours, columns)
                        val labelSize = if (compactStrip) 18f else 24f
                        val periods = (hourly.size / 12f).coerceAtLeast(1f)
                        val labelWidth = labelSize * widgetSettings.temperatureTextScale * 2.4f + if (compactStrip) 20f else 0f
                        val labelsPerPeriod = (widthDp / (periods * labelWidth)).toInt().coerceIn(1, 3)
                        val temperatureTimeline = TemperatureTimeline(hourly, renderedPoints, forecast.daily, labelsPerPeriod)
                        val bitmap = renderWidget(
                            width = bitmapWidth,
                            height = bitmapHeight,
                            points = renderedPoints,
                            temperatureTimeline = temperatureTimeline,
                            days = forecast.daily,
                            dark = dark,
                            todayLabel = context.getString(R.string.today),
                            density = density * bitmapScale,
                            rows = rows,
                            temperatureUnit = temperatureUnit,
                            temperatureThresholds = displaySettings.temperatureThresholds,
                            locationLabel = location.name.takeIf { !widgetSettings.demo && (displaySettings.showWidgetLocation || widgetSettings.forceLocationName) },
                            widgetSettings = widgetSettings,
                            advisoryText = if (advisoryFooter) {
                                visibleAlert?.let { localizedContext.getString(R.string.widget_alert_prefix, it.headline) }
                                    ?: forecastSummaryText(localizedContext, forecast)
                            } else null,
                            advisoryLabel = localizedContext.getString(R.string.forecast_summary_label),
                            advisoryIsAlert = advisoryFooter && visibleAlert != null,
                            showAlertIndicator = visibleAlert != null,
                            compactStrip = compactStrip,
                        )
                        val manifest = JSONObject()
                            .put("renderedAt", Instant.now().toString())
                            .put("widgetType", when {
                                compactStrip -> "strip"
                                advisoryFooter -> "advisory"
                                else -> "timeline"
                            })
                            .put("launcherSize", JSONObject().put("widthDp", widthDp).put("heightDp", heightDp))
                            .put("bitmap", JSONObject()
                                .put("widthPx", bitmapWidth)
                                .put("heightPx", bitmapHeight)
                                .put("deviceDensity", context.resources.displayMetrics.density)
                                .put("renderDensity", density * bitmapScale)
                                .put("bitmapScale", bitmapScale))
                            .put("layout", JSONObject()
                                .put("rows", rows)
                                .put("columns", columns)
                                .put("forecastHours", forecastHours)
                                .put("pointCount", renderedPoints.size)
                                .put("temperatureUnit", temperatureUnit)
                                .put("resolvedTheme", if (dark) "dark" else "light"))
                            .put("settings", widgetSettings.toDiagnosticJson())
                            .put("alerts", JSONObject()
                                .put("forecastIds", JSONArray(forecast.alerts.map { it.id }))
                                .put("visibleIds", JSONArray(visibleAlerts.map { it.id }))
                                .put("displayEnabled", widgetSettings.showAlerts))
                            .put("forecast", JSONObject()
                                .put("currentTimestamp", forecast.current.timestamp)
                                .put("hourly", renderedPoints.hourlyDiagnosticJson())
                                .put("temperatureTimeline", JSONArray(hourly.map { point ->
                                    JSONObject()
                                        .put("timestamp", point.timestamp)
                                        .put("temperature", point.temperature)
                                        .put("apparentTemperature", point.apparentTemperature)
                                }))
                                .put("temperatureLabelIndices", JSONArray(temperatureTimeline.labelIndices))
                                .put("daily", forecast.daily.dailyDiagnosticJson()))
                        WidgetFrameCache.store(context, widgetId, bitmap, manifest)
                        views(context, bitmap, widgetId, location, widgetSettings.demo)
                    }
                    manager.updateAppWidget(widgetId, viewsBySize.values.first())
                }
            } catch (_: Exception) {
                // Keep the last successful widget frame when the network or provider is unavailable.
            } finally {
                result.finish()
            }
        }
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, appWidgetId: Int, newOptions: Bundle) {
        onUpdate(context, manager, intArrayOf(appWidgetId))
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        val preferences = WeatherPreferences(context)
        appWidgetIds.forEach { widgetId ->
            preferences.removeWidgetLocation(widgetId)
            WidgetFrameCache.remove(context, widgetId)
        }
    }

    private fun widgetSizes(context: Context, options: Bundle): List<SizeF> {
        val minWidth = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 80).coerceAtLeast(40)
        val minHeight = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 110).coerceAtLeast(40)
        val maxWidth = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, minWidth).coerceAtLeast(minWidth)
        val maxHeight = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, minHeight).coerceAtLeast(minHeight)
        val landscape = context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val currentSize = SizeF(
            if (landscape) maxWidth.toFloat() else minWidth.toFloat(),
            if (landscape) minHeight.toFloat() else maxHeight.toFloat(),
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val advertisedSizes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                options.getParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES, SizeF::class.java)
            } else {
                @Suppress("DEPRECATION")
                options.getParcelableArrayList<SizeF>(AppWidgetManager.OPTION_APPWIDGET_SIZES)
            }
            advertisedSizes
                ?.filter { it.width >= 40f && it.height >= 40f }
                ?.distinct()
                ?.minByOrNull { abs(it.width - currentSize.width) + abs(it.height - currentSize.height) }
                ?.let { return listOf(it) }
        }
        return listOf(currentSize)
    }

    private fun views(
        context: Context,
        bitmap: Bitmap,
        widgetId: Int,
        location: eu.vespy.weather.data.WeatherLocation,
        demo: Boolean,
    ): RemoteViews =
        RemoteViews(context.packageName, R.layout.weather_widget).apply {
            setImageViewBitmap(R.id.widget_image, bitmap)
            val intent = Intent(context, MainActivity::class.java).apply {
                action = "eu.vespy.weather.OPEN_WIDGET_LOCATION"
                data = Uri.Builder()
                    .scheme("vespy-weather")
                    .authority("widget")
                    .appendPath(widgetId.toString())
                    .appendQueryParameter("latitude", location.latitude.toString())
                    .appendQueryParameter("longitude", location.longitude.toString())
                    .appendQueryParameter("demo", demo.toString())
                    .build()
                flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra("widget_location_name", location.name)
                putExtra("widget_location_country", location.country)
                putExtra("widget_location_latitude", location.latitude)
                putExtra("widget_location_longitude", location.longitude)
                putExtra("widget_location_timezone", location.timezone)
                putExtra("widget_demo", demo)
            }
            val pendingIntent = PendingIntent.getActivity(context, widgetId, intent, PendingIntent.FLAG_CANCEL_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            setOnClickPendingIntent(R.id.widget_root, pendingIntent)
            setOnClickPendingIntent(R.id.widget_image, pendingIntent)
        }

    private fun renderWidget(
        width: Int,
        height: Int,
        points: List<eu.vespy.weather.data.HourlyWeather>,
        temperatureTimeline: TemperatureTimeline,
        days: List<eu.vespy.weather.data.DailyWeather>,
        dark: Boolean,
        todayLabel: String,
        density: Float,
        rows: Int,
        temperatureUnit: String,
        temperatureThresholds: eu.vespy.weather.data.TemperatureThresholds,
        locationLabel: String?,
        widgetSettings: eu.vespy.weather.data.WidgetDisplaySettings,
        advisoryText: String?,
        advisoryLabel: String,
        advisoryIsAlert: Boolean,
        showAlertIndicator: Boolean,
        compactStrip: Boolean,
    ): Bitmap {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val radius = min(width, height) * .08f
        val bounds = RectF(0f, 0f, width.toFloat(), height.toFloat())
        canvas.drawRoundRect(bounds, radius, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (dark) Color.rgb(12, 18, 27) else Color.rgb(247, 250, 255)
        })
        canvas.save()
        canvas.clipPath(android.graphics.Path().apply { addRoundRect(bounds, radius, radius, android.graphics.Path.Direction.CW) })
        val footerHeight = if (advisoryText != null) {
            // Taller widgets reserve a dedicated 64dp timeline header for weekday, hour and
            // temperature. Keep the advisory compact so the chart still has room for its layers.
            val maximumFooterHeight = if (rows >= 3) 62f else 54f
            min(maximumFooterHeight * density, height * if (rows >= 3) .42f else .48f)
        } else 0f
        val chartHeight = height - footerHeight
        val expanded = rows >= 3
        val labelHeight = when {
            compactStrip -> chartHeight * .42f
            rows == 1 -> chartHeight * .38f
            rows == 2 -> min(50f * density, chartHeight * .36f)
            else -> min(64f * density, chartHeight * .38f)
        }
        val contentHeight = chartHeight - labelHeight
        val skyHeight = if (compactStrip) {
            chartHeight * .30f
        } else if (expanded) {
            min(50f * density, contentHeight * .38f)
        } else {
            min(56f * density, contentHeight * .3f)
        }
        val windHeight = if (compactStrip) {
            chartHeight - labelHeight - skyHeight
        } else if (expanded) {
            min(38f * density, contentHeight * .30f)
        } else {
            min(34f * density, contentHeight * .18f)
        }
        val mushroomHeight = if (widgetSettings.showMushrooms && expanded) min(34f * density, contentHeight * .18f) else 0f
        ForecastGraphics.drawTimeline(
            canvas, RectF(0f, 0f, width.toFloat(), chartHeight), points, days, dark, todayLabel, labelHeight, skyHeight, windHeight,
            pixelScale = density,
            textScale = when {
                expanded -> 1.6f
                rows == 1 -> 2.6f
                else -> 1.5f
            },
            showHours = expanded,
            precipitationScale = if (expanded) 1.8f else 1.55f,
            minimumPrecipitationRadiusDp = 4f,
            showWeekdayNames = true,
            temperatureUnit = temperatureUnit,
            dayLabelTextSize = (if (compactStrip) 11f else 16f) * density,
            hourTextSize = 13f * density,
            temperatureTextSize = (if (compactStrip) 18f else 24f) * density * widgetSettings.temperatureTextScale,
            windScale = if (expanded) 1.22f else 1f,
            temperatureThresholds = temperatureThresholds,
            showTemperatureValues = widgetSettings.showHourlyTemperatures,
            showApparentTemperature = widgetSettings.showApparentTemperature,
            showPrecipitation = widgetSettings.showPrecipitation,
            showWindArrows = widgetSettings.showWindArrows,
            showMushrooms = widgetSettings.showMushrooms,
            mushroomHeight = mushroomHeight,
            showTemperatureChart = !compactStrip,
            demoLabel = "DEMO".takeIf { widgetSettings.demo },
            lightningScale = .68f,
            inlineCompactHeader = compactStrip,
            separateHeaderRows = expanded,
            temperatureTimeline = temperatureTimeline,
        )
        if (locationLabel != null) {
            val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (dark) Color.argb(102, 255, 255, 255) else Color.argb(102, 23, 34, 52)
                textAlign = Paint.Align.RIGHT
                textSize = 14f * density
                typeface = android.graphics.Typeface.create("monospace", android.graphics.Typeface.BOLD)
            }
            val maxLabelWidth = width * .62f
            val fittingCharacters = labelPaint.breakText(locationLabel, true, maxLabelWidth, null)
            val displayedLabel = if (fittingCharacters < locationLabel.length) {
                locationLabel.take((fittingCharacters - 1).coerceAtLeast(1)).trimEnd() + "…"
            } else {
                locationLabel
            }
            canvas.drawText(displayedLabel, width - 7f * density, chartHeight - windHeight - mushroomHeight - 7f * density, labelPaint)
        }
        if (showAlertIndicator) drawAlertIndicator(canvas, width, height, dark, density, compactStrip)
        canvas.restore()
        if (advisoryText != null) drawAdvisoryFooter(canvas, width, height, footerHeight, advisoryLabel, advisoryText, advisoryIsAlert, dark, density, rows)
        return bitmap
    }

    private fun drawAlertIndicator(canvas: Canvas, width: Int, height: Int, dark: Boolean, density: Float, compact: Boolean) {
        val radius = min(if (compact) 10f else 12f, height / density * .18f) * density
        val centerX = width - radius - 5f * density
        val centerY = radius + 5f * density
        val accent = Color.rgb(230, 182, 47)
        canvas.drawCircle(centerX, centerY, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent })
        val symbolPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (dark) Color.rgb(17, 24, 32) else Color.rgb(23, 34, 52)
            textAlign = Paint.Align.CENTER
            textSize = radius * 1.35f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        }
        canvas.drawText("!", centerX, centerY - (symbolPaint.ascent() + symbolPaint.descent()) / 2f, symbolPaint)
    }

    private fun drawAdvisoryFooter(
        canvas: Canvas,
        width: Int,
        height: Int,
        footerHeight: Float,
        label: String,
        text: String,
        alert: Boolean,
        dark: Boolean,
        density: Float,
        rows: Int,
    ) {
        val top = height - footerHeight
        val accent = if (alert) Color.rgb(230, 182, 47) else if (dark) Color.rgb(88, 166, 255) else Color.rgb(23, 111, 193)
        canvas.drawRect(0f, top, width.toFloat(), height.toFloat(), Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (dark) Color.rgb(20, 28, 40) else Color.rgb(238, 244, 251)
        })
        canvas.drawRect(0f, top, width.toFloat(), top + max(1f, density), Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent })
        canvas.drawText(label, 12f * density, top + 20f * density, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accent
            textSize = 11f * density
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        })
        val prefixWidth = if (alert) 34f * density else 12f * density
        if (alert) canvas.drawText("!", 17f * density, top + footerHeight * .62f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accent
            textAlign = Paint.Align.CENTER
            textSize = 28f * density
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        })
        val descriptionTextSize = if (rows >= 3) 18f else 14f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (dark) Color.rgb(231, 237, 247) else Color.rgb(23, 34, 52)
            textSize = descriptionTextSize * density
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        }
        val availableWidth = width - prefixWidth - 10f * density
        val firstLength = paint.breakText(text, true, availableWidth, null).coerceAtLeast(1)
        var firstLine = text.take(firstLength).trimEnd()
        var remainder = text.drop(firstLength).trimStart()
        if (remainder.isNotEmpty() && firstLine.contains(' ')) {
            val split = firstLine.lastIndexOf(' ')
            remainder = (firstLine.drop(split + 1) + " " + remainder).trim()
            firstLine = firstLine.take(split)
        }
        val secondLength = paint.breakText(remainder, true, availableWidth, null).coerceAtLeast(0)
        val secondLine = if (remainder.length > secondLength && secondLength > 1) remainder.take(secondLength - 1).trimEnd() + "…" else remainder
        val x = prefixWidth
        val baseline = top + if (secondLine.isBlank()) footerHeight * .74f else footerHeight * .52f
        canvas.drawText(firstLine, x, baseline, paint)
        if (secondLine.isNotBlank()) {
            val lineSpacing = if (rows >= 3) 23f else 18f
            canvas.drawText(secondLine, x, baseline + lineSpacing * density, paint)
        }
    }

    companion object {
        private const val MAX_BITMAP_SIZE = 1600

        fun refreshAll(context: Context) {
            val manager = try {
                AppWidgetManager.getInstance(context)
            } catch (error: RuntimeException) {
                Log.w("WeatherWidgetProvider", "Widget service is unavailable", error)
                return
            }
            listOf(
                WeatherWidgetProvider::class.java,
                WeatherAdvisoryWidgetProvider::class.java,
                WeatherStripWidgetProvider::class.java,
            ).forEach { providerClass ->
                try {
                    val component = ComponentName(context, providerClass)
                    val widgetIds = manager.getAppWidgetIds(component)
                    if (widgetIds.isNotEmpty()) context.sendBroadcast(Intent(context, providerClass).apply {
                        action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                        data = Uri.Builder()
                            .scheme("vespy-weather")
                            .authority("widgets-refresh")
                            .appendPath(providerClass.simpleName)
                            .appendQueryParameter("request", System.currentTimeMillis().toString())
                            .build()
                        putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, widgetIds)
                    })
                } catch (error: RuntimeException) {
                    Log.w("WeatherWidgetProvider", "Could not refresh ${providerClass.simpleName}", error)
                }
            }
        }

        fun refresh(context: Context, widgetId: Int) {
            val component = AppWidgetManager.getInstance(context).getAppWidgetInfo(widgetId)?.provider
                ?: ComponentName(context, WeatherWidgetProvider::class.java)
            context.sendBroadcast(Intent().setComponent(component).apply {
                action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                // A unique data URI prevents Android from coalescing a save with an earlier
                // update broadcast. Saving widget settings must always render a fresh bitmap.
                data = Uri.Builder()
                    .scheme("vespy-weather")
                    .authority("widget-refresh")
                    .appendPath(widgetId.toString())
                    .appendQueryParameter("request", System.currentTimeMillis().toString())
                    .build()
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, intArrayOf(widgetId))
            })
        }
    }
}

private fun eu.vespy.weather.data.WidgetDisplaySettings.toDiagnosticJson() = JSONObject()
    .put("theme", theme)
    .put("forceLocationName", forceLocationName)
    .put("temperatureTextScale", temperatureTextScale)
    .put("showHourlyTemperatures", showHourlyTemperatures)
    .put("showApparentTemperature", showApparentTemperature)
    .put("showPrecipitation", showPrecipitation)
    .put("showWindArrows", showWindArrows)
    .put("showMushrooms", showMushrooms)
    .put("showAlerts", showAlerts)
    .put("demo", demo)

private fun List<eu.vespy.weather.data.HourlyWeather>.hourlyDiagnosticJson() = JSONArray().apply {
    this@hourlyDiagnosticJson.forEach { point ->
        put(JSONObject()
            .put("timestamp", point.timestamp)
            .put("groupHours", point.groupHours)
            .put("temperature", point.temperature)
            .put("apparentTemperature", point.apparentTemperature)
            .put("precipitationProbability", point.precipitationProbability)
            .put("precipitation", point.precipitation)
            .put("rain", point.rain)
            .put("snowfall", point.snowfall)
            .put("weatherCode", point.weatherCode)
            .put("cloudCover", point.cloudCover)
            .put("windSpeed", point.windSpeed)
            .put("windDirection", point.windDirection)
            .put("windGusts", point.windGusts)
            .put("tornado", point.tornado))
    }
}

private fun List<eu.vespy.weather.data.DailyWeather>.dailyDiagnosticJson() = JSONArray().apply {
    this@dailyDiagnosticJson.forEach { day ->
        put(JSONObject()
            .put("date", day.date)
            .put("sunrise", day.sunrise)
            .put("sunset", day.sunset)
            .put("mushroom", day.mushroom?.let { mushroom -> JSONObject()
                .put("score", mushroom.score)
                .put("level", mushroom.level)
                .put("recentRainfall", mushroom.recentRainfall)
                .put("relativeHumidity", mushroom.relativeHumidity)
                .put("soilMoisture", mushroom.soilMoisture)
            } ?: JSONObject.NULL))
    }
}

internal fun widgetRowCount(heightDp: Int): Int = ((heightDp + 20) / 65).coerceIn(1, 8)
