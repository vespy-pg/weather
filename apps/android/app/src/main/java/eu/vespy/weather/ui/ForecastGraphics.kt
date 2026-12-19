package eu.vespy.weather.ui

import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import eu.vespy.weather.data.DailyWeather
import eu.vespy.weather.data.HourlyWeather
import eu.vespy.weather.data.PrecipitationType
import eu.vespy.weather.data.TemperatureThresholds
import eu.vespy.weather.data.TemperatureTimeline
import eu.vespy.weather.data.precipitationMarkers
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.TextStyle
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

data class ForecastPalette(
    val background: Int,
    val day: Int,
    val night: Int,
    val grid: Int,
    val separator: Int,
    val text: Int,
    val muted: Int,
    val cloud: Int,
    val moon: Int,
    val moonCutout: Int,
    val rain: Int,
    val snow: Int,
    val wind: Int,
)

object ForecastGraphics {
    fun palette(dark: Boolean) = if (dark) ForecastPalette(
        background = Color.rgb(13, 17, 24),
        day = Color.rgb(22, 36, 52),
        night = Color.rgb(2, 5, 9),
        grid = Color.argb(45, 154, 164, 178),
        separator = Color.argb(210, 180, 193, 208),
        text = Color.rgb(231, 237, 247),
        muted = Color.rgb(141, 152, 170),
        cloud = Color.rgb(190, 199, 211),
        moon = Color.rgb(219, 232, 255),
        moonCutout = Color.rgb(2, 5, 9),
        rain = Color.rgb(88, 166, 255),
        snow = Color.rgb(217, 241, 255),
        wind = Color.rgb(155, 199, 215),
    ) else ForecastPalette(
        background = Color.rgb(247, 250, 255),
        day = Color.rgb(222, 235, 249),
        night = Color.rgb(207, 218, 232),
        grid = Color.argb(50, 74, 91, 113),
        separator = Color.argb(210, 75, 94, 119),
        text = Color.rgb(23, 34, 52),
        muted = Color.rgb(91, 107, 128),
        cloud = Color.rgb(91, 107, 128),
        moon = Color.rgb(80, 100, 127),
        moonCutout = Color.rgb(207, 218, 232),
        rain = Color.rgb(25, 118, 189),
        snow = Color.rgb(40, 121, 174),
        wind = Color.rgb(66, 116, 139),
    )

    fun drawLegend(
        canvas: Canvas,
        bounds: RectF,
        dark: Boolean,
        labelHeight: Float,
        skyHeight: Float,
        windHeight: Float,
        environmentHeight: Float = 0f,
        mushroomHeight: Float = 0f,
        pixelScale: Float,
    ) {
        val palette = palette(dark)
        val skyBottom = bounds.top + labelHeight + skyHeight
        val temperatureBottom = bounds.bottom - windHeight - environmentHeight - mushroomHeight
        val windBottom = temperatureBottom + windHeight
        val environmentBottom = bounds.bottom - mushroomHeight
        val centerX = bounds.centerX()
        canvas.drawRect(bounds, Paint().apply { color = palette.background })

        val separator = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.separator
            strokeWidth = 1.25f * pixelScale
        }
        canvas.drawLine(bounds.right - pixelScale, bounds.top, bounds.right - pixelScale, bounds.bottom, separator)
        canvas.drawLine(bounds.left, skyBottom, bounds.right, skyBottom, separator)
        canvas.drawLine(bounds.left, temperatureBottom, bounds.right, temperatureBottom, separator)
        if (environmentHeight > 0f) canvas.drawLine(bounds.left, windBottom, bounds.right, windBottom, separator)
        if (mushroomHeight > 0f) canvas.drawLine(bounds.left, environmentBottom, bounds.right, environmentBottom, separator)

        val skySectionHeight = skyBottom - bounds.top
        val iconStroke = 1.6f * pixelScale
        val sunRadius = min(bounds.width() * .12f, skySectionHeight * .055f)
        val sunY = bounds.top + skySectionHeight * .18f
        val sunPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(255, 211, 61)
            this.style = Paint.Style.STROKE
            strokeWidth = iconStroke
            strokeCap = Paint.Cap.ROUND
        }
        canvas.drawCircle(centerX, sunY, sunRadius, sunPaint)
        repeat(8) { ray ->
            val angle = ray * PI.toFloat() / 4f
            val inner = sunRadius * 1.55f
            val outer = sunRadius * 2.15f
            canvas.drawLine(centerX + cos(angle) * inner, sunY + sin(angle) * inner, centerX + cos(angle) * outer, sunY + sin(angle) * outer, sunPaint)
        }

        val cloudY = bounds.top + skySectionHeight * .45f
        val cloudWidth = bounds.width() * .52f
        val cloudPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.cloud
            style = Paint.Style.STROKE
            strokeWidth = iconStroke
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val cloudPath = Path().apply {
            moveTo(centerX - cloudWidth * .42f, cloudY + cloudWidth * .12f)
            cubicTo(centerX - cloudWidth * .62f, cloudY - cloudWidth * .12f, centerX - cloudWidth * .35f, cloudY - cloudWidth * .3f, centerX - cloudWidth * .18f, cloudY - cloudWidth * .2f)
            cubicTo(centerX - cloudWidth * .03f, cloudY - cloudWidth * .5f, centerX + cloudWidth * .36f, cloudY - cloudWidth * .42f, centerX + cloudWidth * .38f, cloudY - cloudWidth * .12f)
            cubicTo(centerX + cloudWidth * .65f, cloudY - cloudWidth * .08f, centerX + cloudWidth * .58f, cloudY + cloudWidth * .2f, centerX + cloudWidth * .38f, cloudY + cloudWidth * .2f)
            lineTo(centerX - cloudWidth * .42f, cloudY + cloudWidth * .2f)
        }
        canvas.drawPath(cloudPath, cloudPaint)
        drawDrop(canvas, centerX, bounds.top + skySectionHeight * .76f, min(bounds.width() * .22f, skySectionHeight * .11f), 1f, palette)

        val temperatureTop = skyBottom
        val temperatureHeight = temperatureBottom - temperatureTop
        val thermometerHeight = min(temperatureHeight * .62f, bounds.width() * 1.5f)
        val thermometerTop = temperatureTop + (temperatureHeight - thermometerHeight) / 2f
        val bulbRadius = min(bounds.width() * .15f, thermometerHeight * .15f)
        val bulbCenterY = thermometerTop + thermometerHeight - bulbRadius
        val tubeBottom = bulbCenterY - bulbRadius * .79f
        val scalePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                centerX, tubeBottom, centerX, thermometerTop,
                intArrayOf(Color.WHITE, Color.rgb(127, 137, 150), Color.rgb(35, 88, 199), Color.rgb(69, 207, 136), Color.rgb(242, 142, 62), Color.rgb(255, 38, 63)),
                null,
                Shader.TileMode.CLAMP,
            )
            strokeWidth = max(3f * pixelScale, bulbRadius * .65f)
            strokeCap = Paint.Cap.ROUND
        }
        canvas.drawLine(centerX, tubeBottom, centerX, thermometerTop + bulbRadius * .25f, scalePaint)
        canvas.drawCircle(centerX, bulbCenterY, bulbRadius * .68f, scalePaint)
        val thermometerOutline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.text
            style = Paint.Style.STROKE
            strokeWidth = 1.7f * pixelScale
            strokeCap = Paint.Cap.ROUND
        }
        canvas.drawLine(centerX - bulbRadius * .62f, thermometerTop + bulbRadius * .28f, centerX - bulbRadius * .62f, tubeBottom, thermometerOutline)
        canvas.drawLine(centerX + bulbRadius * .62f, thermometerTop + bulbRadius * .28f, centerX + bulbRadius * .62f, tubeBottom, thermometerOutline)
        canvas.drawArc(RectF(centerX - bulbRadius * .62f, thermometerTop, centerX + bulbRadius * .62f, thermometerTop + bulbRadius * .56f), 180f, 180f, false, thermometerOutline)
        canvas.drawCircle(centerX, bulbCenterY, bulbRadius, thermometerOutline)

        val windCenterY = temperatureBottom + windHeight / 2f
        val windPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.wind
            style = Paint.Style.STROKE
            strokeWidth = 1.7f * pixelScale
            strokeCap = Paint.Cap.ROUND
        }
        val iconScale = min(bounds.width() / 40f, windHeight / 38f) * .9f
        val iconLeft = centerX - 20f * iconScale
        val iconTop = windCenterY - 19f * iconScale
        canvas.drawPath(Path().apply {
            moveTo(iconLeft + 3f * iconScale, iconTop + 11f * iconScale)
            lineTo(iconLeft + 25f * iconScale, iconTop + 11f * iconScale)
            cubicTo(iconLeft + 32f * iconScale, iconTop + 11f * iconScale, iconLeft + 32f * iconScale, iconTop + 3f * iconScale, iconLeft + 27f * iconScale, iconTop + 3f * iconScale)
            cubicTo(iconLeft + 24f * iconScale, iconTop + 3f * iconScale, iconLeft + 23f * iconScale, iconTop + 5f * iconScale, iconLeft + 23f * iconScale, iconTop + 7f * iconScale)
        }, windPaint)
        canvas.drawPath(Path().apply {
            moveTo(iconLeft + 3f * iconScale, iconTop + 18f * iconScale)
            lineTo(iconLeft + 33f * iconScale, iconTop + 18f * iconScale)
            cubicTo(iconLeft + 40f * iconScale, iconTop + 18f * iconScale, iconLeft + 40f * iconScale, iconTop + 9f * iconScale, iconLeft + 35f * iconScale, iconTop + 9f * iconScale)
            cubicTo(iconLeft + 32f * iconScale, iconTop + 9f * iconScale, iconLeft + 30f * iconScale, iconTop + 11f * iconScale, iconLeft + 30f * iconScale, iconTop + 13f * iconScale)
        }, windPaint)
        canvas.drawPath(Path().apply {
            moveTo(iconLeft + 3f * iconScale, iconTop + 25f * iconScale)
            lineTo(iconLeft + 23f * iconScale, iconTop + 25f * iconScale)
            cubicTo(iconLeft + 30f * iconScale, iconTop + 25f * iconScale, iconLeft + 30f * iconScale, iconTop + 35f * iconScale, iconLeft + 24f * iconScale, iconTop + 35f * iconScale)
            cubicTo(iconLeft + 20f * iconScale, iconTop + 35f * iconScale, iconLeft + 19f * iconScale, iconTop + 32f * iconScale, iconLeft + 19f * iconScale, iconTop + 30f * iconScale)
        }, windPaint)
    }

    internal fun drawTimeline(
        canvas: Canvas,
        bounds: RectF,
        points: List<HourlyWeather>,
        days: List<DailyWeather>,
        dark: Boolean,
        todayLabel: String,
        labelHeight: Float,
        skyHeight: Float,
        windHeight: Float,
        skyValuesHeight: Float = 0f,
        environmentHeight: Float = 0f,
        mushroomHeight: Float = 0f,
        temperatureUnit: String = "C",
        pixelScale: Float = 1f,
        textScale: Float = 1f,
        showHours: Boolean = true,
        temperatureStep: Int = 1,
        precipitationScale: Float = 1f,
        minimumPrecipitationRadiusDp: Float = 0f,
        showWeekdayNames: Boolean = false,
        fullWeekdayNames: Boolean = false,
        dayLabelTextSize: Float? = null,
        hourTextSize: Float? = null,
        temperatureTextSize: Float? = null,
        windScale: Float = 1f,
        showTemperatureValues: Boolean = true,
        showApparentTemperature: Boolean = true,
        showPrecipitation: Boolean = true,
        showWind: Boolean = true,
        showWindArrows: Boolean = false,
        temperatureThresholds: TemperatureThresholds = TemperatureThresholds(),
        currentTimestamp: String? = null,
        showDates: Boolean = false,
        showHistory: Boolean = false,
        historyLabel: String = "",
        showMushrooms: Boolean = false,
        showTemperatureChart: Boolean = true,
        temperatureMinimum: Double? = null,
        temperatureMaximum: Double? = null,
        demoLabel: String? = null,
        demoEveryDay: Boolean = false,
        pointOffset: Int = 0,
        lightningScale: Float = 1f,
        inlineCompactHeader: Boolean = false,
        separateHeaderRows: Boolean = false,
        drawAnnotations: Boolean = true,
        temperatureTimeline: TemperatureTimeline? = null,
    ) {
        if (points.isEmpty() || bounds.width() <= 0f || bounds.height() <= 0f) return
        val palette = palette(dark)
        val sky = RectF(bounds.left, bounds.top, bounds.right, bounds.top + labelHeight + skyHeight)
        val temperature = RectF(
            sky.left,
            sky.bottom + skyValuesHeight,
            sky.right,
            if (showTemperatureChart) bounds.bottom - windHeight - environmentHeight - mushroomHeight else sky.bottom,
        )
        val wind = RectF(bounds.left, temperature.bottom, bounds.right, temperature.bottom + windHeight)
        val mushrooms = RectF(bounds.left, bounds.bottom - mushroomHeight, bounds.right, bounds.bottom)
        canvas.drawRect(bounds, Paint().apply { color = palette.background })
        drawSky(
            canvas, sky, points, days, palette, todayLabel, labelHeight, temperatureUnit,
            pixelScale, textScale, showHours, temperatureStep.coerceAtLeast(1), precipitationScale,
            minimumPrecipitationRadiusDp * pixelScale,
            showWeekdayNames, fullWeekdayNames, dayLabelTextSize, hourTextSize, temperatureTextSize,
            showTemperatureValues, showPrecipitation, temperatureThresholds, currentTimestamp, showDates,
            inlineCompactHeader, separateHeaderRows, temperatureTimeline,
        )
        if (showTemperatureChart) {
            drawTemperature(
                canvas, temperature, temperatureTimeline?.hourly ?: points, palette, pixelScale,
                showApparentTemperature, temperatureThresholds, temperatureMinimum, temperatureMaximum,
                lightningScale, temperatureTimeline, points.size, showTemperatureValues,
            )
            if (demoLabel != null) drawDemoWatermarks(canvas, temperature, points, demoLabel, demoEveryDay, pixelScale, palette)
        }
        if (showWind) {
            drawWind(canvas, wind, points, palette, pixelScale, windScale, pointOffset)
            if (showWindArrows) drawWindAnnotations(canvas, wind, points, palette, pixelScale)
        }
        if (showMushrooms && mushroomHeight > 0f) drawMushrooms(canvas, mushrooms, points, days, palette, pixelScale)
        if (drawAnnotations) {
            drawTimelineAnnotations(canvas, bounds, points, dark, currentTimestamp, showHistory, historyLabel, pixelScale)
        }
        val border = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = palette.grid; strokeWidth = pixelScale; style = Paint.Style.STROKE }
        canvas.drawLine(bounds.left, sky.bottom, bounds.right, sky.bottom, border)
        if (skyValuesHeight > 0f) canvas.drawLine(bounds.left, temperature.top, bounds.right, temperature.top, border)
        if (showTemperatureChart) canvas.drawLine(bounds.left, temperature.bottom, bounds.right, temperature.bottom, border)
        if (environmentHeight > 0f) canvas.drawLine(bounds.left, wind.bottom, bounds.right, wind.bottom, border)
        if (showMushrooms && mushroomHeight > 0f) canvas.drawLine(bounds.left, mushrooms.top, bounds.right, mushrooms.top, border)
        canvas.drawLine(bounds.left, bounds.bottom - 1f, bounds.right, bounds.bottom - 1f, border)
    }

    fun drawTimelineAnnotations(
        canvas: Canvas,
        bounds: RectF,
        points: List<HourlyWeather>,
        dark: Boolean,
        currentTimestamp: String?,
        showHistory: Boolean,
        historyLabel: String,
        pixelScale: Float,
    ) {
        if (points.isEmpty()) return
        if (showHistory && currentTimestamp != null) {
            drawHistoryOverlay(canvas, bounds, points, currentTimestamp, historyLabel, pixelScale, palette(dark))
        }
        drawDaySeparators(canvas, bounds, points, palette(dark), pixelScale)
    }

    private fun drawMushrooms(
        canvas: Canvas,
        bounds: RectF,
        points: List<HourlyWeather>,
        days: List<DailyWeather>,
        palette: ForecastPalette,
        pixelScale: Float,
    ) {
        if (points.isEmpty() || bounds.height() <= 0f) return
        val conditions = days.associateBy(DailyWeather::date)
        val cell = bounds.width() / points.size
        points.forEachIndexed { index, point ->
            val score = conditions[point.timestamp.take(10)]?.mushroom?.score
            val color = if (score == null) palette.background else Color.HSVToColor(
                if (Color.luminance(palette.background) < .5f) 210 else 238,
                floatArrayOf(18f + score.coerceIn(0, 100) / 100f * 82f, .4f, if (Color.luminance(palette.background) < .5f) .28f else .78f),
            )
            val left = bounds.left + index * cell
            canvas.drawRect(left, bounds.top, left + cell, bounds.bottom, Paint().apply { this.color = color })
            if (index == 0 || point.timestamp.take(10) != points[index - 1].timestamp.take(10)) {
                val icon = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    this.color = if (Color.luminance(color) < .5f) Color.WHITE else Color.rgb(53, 45, 31)
                    textSize = 9f * pixelScale
                    typeface = Typeface.create("monospace", Typeface.BOLD)
                }
                val iconX = left + 10f * pixelScale
                val iconY = bounds.centerY()
                canvas.drawArc(RectF(iconX - 6f * pixelScale, iconY - 7f * pixelScale, iconX + 6f * pixelScale, iconY + 3f * pixelScale), 180f, 180f, true, icon)
                canvas.drawRoundRect(RectF(iconX - 2f * pixelScale, iconY, iconX + 2f * pixelScale, iconY + 7f * pixelScale), pixelScale, pixelScale, icon)
                canvas.drawText("${score ?: "-"}/100", iconX + 9f * pixelScale, iconY - (icon.ascent() + icon.descent()) / 2f, icon)
            }
        }
    }

    private fun drawSky(
        canvas: Canvas,
        bounds: RectF,
        points: List<HourlyWeather>,
        days: List<DailyWeather>,
        palette: ForecastPalette,
        todayLabel: String,
        labelHeight: Float,
        temperatureUnit: String,
        pixelScale: Float,
        textScale: Float,
        showHours: Boolean,
        temperatureStep: Int,
        precipitationScale: Float,
        minimumPrecipitationRadius: Float,
        showWeekdayNames: Boolean,
        fullWeekdayNames: Boolean,
        dayLabelTextSize: Float?,
        hourTextSize: Float?,
        temperatureTextSize: Float?,
        showTemperatureValues: Boolean,
        showPrecipitation: Boolean,
        temperatureThresholds: TemperatureThresholds,
        currentTimestamp: String?,
        showDates: Boolean,
        inlineCompactHeader: Boolean,
        separateHeaderRows: Boolean,
        temperatureTimeline: TemperatureTimeline?,
    ) {
        val cell = bounds.width() / points.size
        val daylightByDate = days.associateBy({ it.date }, { day ->
            Pair(parseDateTime(day.sunrise), parseDateTime(day.sunset))
        })
        val daylight = points.map { point ->
            val time = parseDateTime(point.timestamp)
            val sun = daylightByDate[point.timestamp.take(10)]
            if (time != null && sun?.first != null && sun.second != null) time >= sun.first && time < sun.second
            else (time?.hour ?: 12) in 7..18
        }
        val fill = Paint()
        val grid = Paint().apply { color = palette.grid; strokeWidth = pixelScale * .6f }
        points.forEachIndexed { index, _ ->
            val left = bounds.left + index * cell
            fill.color = if (daylight[index]) palette.day else palette.night
            canvas.drawRect(left, bounds.top, left + cell, bounds.bottom, fill)
            canvas.drawLine(left + cell, bounds.top, left + cell, bounds.bottom, grid)
        }

        drawHeader(
            canvas, bounds, points, palette, todayLabel, labelHeight, cell, temperatureUnit,
            textScale, showHours, temperatureStep, pixelScale, showWeekdayNames, fullWeekdayNames,
            dayLabelTextSize, hourTextSize, temperatureTextSize, showTemperatureValues, temperatureThresholds,
            currentTimestamp, showDates, inlineCompactHeader, separateHeaderRows, temperatureTimeline,
        )
        val weatherLine = bounds.top + labelHeight
        val weatherDepth = (bounds.height() - labelHeight) * .58f
        val smoothedClouds = smooth(points.map { (it.cloudCover ?: 0.0).toFloat().coerceIn(0f, 100f) })
        val sunValues = smoothedClouds.mapIndexed { index, cloud ->
            if (!daylight[index]) 0f else (100f - cloud) * sunlightEdge(points[index], daylightByDate)
        }
        drawWeatherArea(canvas, bounds, sunValues, weatherLine, weatherDepth, true, palette)

        var nightStart: Int? = null
        (daylight + true).forEachIndexed { index, isDay ->
            if (!isDay && nightStart == null) nightStart = index
            if (!isDay || nightStart == null) {
                return@forEachIndexed
            }
                val centerX = bounds.left + ((nightStart + index) / 2f) * cell
            val centerY = weatherLine + (bounds.bottom - weatherLine) * .33f
            val radius = min(cell * .23f, (bounds.bottom - weatherLine) * .18f).coerceAtLeast(5f * pixelScale)
            val moon = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = palette.moon
                maskFilter = BlurMaskFilter(radius * .45f, BlurMaskFilter.Blur.NORMAL)
            }
            canvas.drawCircle(centerX, centerY, radius, moon)
            moon.maskFilter = null
            moon.color = palette.moonCutout
            canvas.drawCircle(centerX + radius * .42f, centerY - radius * .42f, radius, moon)
            nightStart = null
        }

        drawWeatherArea(canvas, bounds, smoothedClouds, weatherLine, weatherDepth, false, palette)
        val skyDepth = bounds.bottom - weatherLine
        val widgetMarkerInset = min(minimumPrecipitationRadius * 2.7f, skyDepth * .52f)
        val precipitationY = bounds.bottom - maxOf(9f, skyDepth * .18f, widgetMarkerInset)
        val fogBottom = weatherLine + (precipitationY - weatherLine) * .8f
        val fogRowSpacing = min(6f * pixelScale, (fogBottom - weatherLine) / 4f)
        val fogPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f * pixelScale
            strokeCap = Paint.Cap.ROUND
        }
        points.forEachIndexed { index, point ->
            if (point.weatherCode != 45 && point.weatherCode != 48) return@forEachIndexed
            fogPaint.color = withAlpha(palette.cloud, if (point.weatherCode == 48) 184 else 128)
            val left = bounds.left + index * cell
            val inset = min(3f * pixelScale, cell * .25f)
            repeat(3) { row ->
                val y = fogBottom - (2 - row) * fogRowSpacing
                canvas.drawLine(
                    left + if (row % 2 == 0) 0f else inset,
                    y,
                    left + cell - if (row % 2 == 0) inset else 0f,
                    y,
                    fogPaint,
                )
            }
        }
        if (showPrecipitation) points.forEachIndexed { index, point ->
            val markers = point.precipitationMarkers()
            val centerX = bounds.left + (index + .5f) * cell
            val offset = min(cell * .24f, 8f * pixelScale)
            val heightLimit = (bounds.bottom - precipitationY) * .68f
            val widthLimit = if (markers.size == 2) offset else cell * .42f
            val sizeLimit = min(heightLimit, widthLimit)
            val alpha = if (minimumPrecipitationRadius > 0f) .95f else .85f
            markers.forEachIndexed { markerIndex, marker ->
                val x = if (markers.size == 2) centerX + (markerIndex * 2 - 1) * offset else centerX
                val scaledSize = marker.size * pixelScale * precipitationScale
                val size = if (minimumPrecipitationRadius > 0f) {
                    val baseRadius = min(minimumPrecipitationRadius, sizeLimit * .6f)
                    // Fit the size range to the widget lane so small amounts remain distinct.
                    baseRadius + (sizeLimit - baseRadius) * scaledSize / (scaledSize + sizeLimit)
                } else {
                    min(scaledSize, sizeLimit)
                }
                when (marker.type) {
                    PrecipitationType.SNOW -> drawSnow(canvas, x, precipitationY, size, alpha, palette)
                    PrecipitationType.HAIL -> drawHail(canvas, x, precipitationY, size, alpha, palette)
                    PrecipitationType.RAIN -> drawDrop(canvas, x, precipitationY, size, alpha, palette)
                }
            }
        }
    }

    private fun drawHeader(
        canvas: Canvas,
        bounds: RectF,
        points: List<HourlyWeather>,
        palette: ForecastPalette,
        todayLabel: String,
        height: Float,
        cell: Float,
        unit: String,
        textScale: Float,
        showHours: Boolean,
        temperatureStep: Int,
        pixelScale: Float,
        showWeekdayNames: Boolean,
        fullWeekdayNames: Boolean,
        dayLabelTextSize: Float?,
        hourTextSize: Float?,
        temperatureTextSize: Float?,
        showTemperatureValues: Boolean,
        temperatureThresholds: TemperatureThresholds,
        currentTimestamp: String?,
        showDates: Boolean,
        inlineCompactHeader: Boolean,
        separateHeaderRows: Boolean,
        temperatureTimeline: TemperatureTimeline?,
    ) {
        val mono = Typeface.create("monospace", Typeface.BOLD)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = mono; textAlign = Paint.Align.CENTER }
        val today = parseDateTime(currentTimestamp)?.toLocalDate() ?: LocalDate.now()
        val temperatureBaseline = when {
            inlineCompactHeader -> bounds.top + height - max(2f * pixelScale, height * .08f)
            separateHeaderRows -> bounds.top + height * .96f
            showHours -> bounds.top + height * .91f
            else -> bounds.top + height - max(3f * pixelScale, height * .08f)
        }
        val resolvedTemperatureSize = temperatureTextSize ?: height * (if (showHours) .24f else .28f) * textScale
        val groupedHeader = temperatureTimeline?.headerSampleIndices
            ?.takeIf { points.any { point -> point.groupHours > 1 } }
            ?.map { temperatureTimeline.hourly[it] }
        val groupedTemperatureSize = if (groupedHeader != null && showTemperatureValues) {
            paint.textSize = resolvedTemperatureSize
            val widest = groupedHeader.maxOfOrNull { paint.measureText(shortTemperature(it.temperature, unit)) } ?: 0f
            val available = (cell - 4f * pixelScale).coerceAtLeast(1f)
            resolvedTemperatureSize * if (widest > available) available / widest else 1f
        } else resolvedTemperatureSize
        val compactLabelBounds = mutableMapOf<String, Pair<Float, Float>>()
        points.forEachIndexed { index, point ->
            val dateTime = parseDateTime(point.timestamp)
            val newDay = index == 0 || point.timestamp.take(10) != points[index - 1].timestamp.take(10)
            if (newDay) {
                paint.color = palette.text
                paint.textAlign = Paint.Align.LEFT
                paint.textSize = dayLabelTextSize ?: height * .17f * textScale
                val dayName = if (dateTime?.toLocalDate() == today) todayLabel.uppercase() else dateTime?.let {
                    if (showWeekdayNames) it.dayOfWeek.getDisplayName(if (fullWeekdayNames) TextStyle.FULL else TextStyle.SHORT, Locale.getDefault()).uppercase()
                    else "%02d/%02d".format(it.dayOfMonth, it.monthValue)
                }.orEmpty()
                val dateLabel = if (showDates && dateTime != null && dateTime.toLocalDate() != today) {
                    " " + dateTime.format(DateTimeFormatter.ofPattern("d MMM", Locale.getDefault()))
                } else ""
                val label = dayName + dateLabel
                val labelBaseline = if (inlineCompactHeader) {
                    bounds.top + height - max(2f * pixelScale, height * .08f)
                } else if (separateHeaderRows) {
                    bounds.top + max(-paint.fontMetrics.top + 2f * pixelScale, height * .34f)
                } else {
                    bounds.top + max(2f * pixelScale, height * .01f) - paint.fontMetrics.top
                }
                val nextDayIndex = ((index + 1) until points.size).firstOrNull { points[it].timestamp.take(10) != point.timestamp.take(10) } ?: points.size
                val labelX = bounds.left + index * cell + 6f * pixelScale
                val dayRight = bounds.left + nextDayIndex * cell
                if (inlineCompactHeader) {
                    compactLabelBounds[point.timestamp.take(10)] = (labelX + paint.measureText(label) + 2f * pixelScale) to dayRight
                }
                canvas.save()
                canvas.clipRect(bounds.left + index * cell, bounds.top, dayRight, bounds.top + paint.textSize + 4f * pixelScale)
                canvas.drawText(label, labelX, labelBaseline, paint)
                canvas.restore()
            }
            paint.textAlign = Paint.Align.CENTER
            val groupedSample = groupedHeader?.get(index)
            val columnCenter = bounds.left + (index + .5f) * cell
            if (showHours) {
                paint.color = palette.muted
                paint.textSize = hourTextSize ?: height * .2f * textScale
                val hourBaseline = if (separateHeaderRows) bounds.top + height * .58f else bounds.top + height * .55f
                val hourTime = if (groupedSample != null) parseDateTime(groupedSample.timestamp) else dateTime
                val hourText = hourTime?.let { "%02d".format(it.hour) } ?: "--"
                val hourOffset = if (temperatureTimeline != null && groupedSample == null) .5f / point.groupHours else .5f
                val hourX = max(bounds.left + paint.measureText(hourText) / 2f, bounds.left + (index + hourOffset) * cell)
                canvas.drawText(hourText, hourX, hourBaseline, paint)
            }
            if (showTemperatureValues && groupedSample?.temperature?.isFinite() == true) {
                paint.color = temperatureColor(groupedSample.temperature, temperatureThresholds)
                paint.textSize = groupedTemperatureSize
                canvas.drawText(shortTemperature(groupedSample.temperature, unit), columnCenter, temperatureBaseline, paint)
            }
            if (temperatureTimeline == null && showTemperatureValues && index % temperatureStep == 0 && !(inlineCompactHeader && newDay)) {
                paint.color = temperatureColor(point.temperature, temperatureThresholds)
                paint.textSize = resolvedTemperatureSize
                val temperature = shortTemperature(point.temperature, unit)
                val center = bounds.left + (index + .72f) * cell
                val halfWidth = paint.measureText(temperature) / 2f
                val textX = center.coerceIn(bounds.left + halfWidth + 3f * pixelScale, bounds.right - halfWidth - 3f * pixelScale)
                canvas.drawText(temperature, textX, temperatureBaseline, paint)
            }
        }
        if (showTemperatureValues && temperatureTimeline != null && groupedHeader == null) {
            paint.textSize = resolvedTemperatureSize
            drawTemperatureLabels(canvas, bounds, cell, unit, pixelScale, temperatureThresholds, temperatureBaseline, paint, temperatureTimeline, compactLabelBounds)
        }
    }

    private data class TemperatureLabel(val text: String, val value: Double, val halfWidth: Float, var x: Float)

    private fun drawTemperatureLabels(
        canvas: Canvas,
        bounds: RectF,
        cell: Float,
        unit: String,
        pixelScale: Float,
        thresholds: TemperatureThresholds,
        baseline: Float,
        paint: Paint,
        timeline: TemperatureTimeline,
        compactLabelBounds: Map<String, Pair<Float, Float>>,
    ) {
        val groupedIndices = timeline.labelIndices.groupBy { index ->
            if (compactLabelBounds.isEmpty()) "" else timeline.hourly[index].timestamp.take(10)
        }
        groupedIndices.forEach { (date, indices) ->
            val (left, right) = compactLabelBounds[date] ?: (bounds.left to bounds.right)
            if (left >= right) return@forEach
            val labels = mutableListOf<TemperatureLabel>()
            var occupiedRight = left
            var totalWidth = 0f
            indices.forEach label@{ index ->
                val value = timeline.hourly[index].temperature ?: return@label
                val text = shortTemperature(value, unit)
                val halfWidth = paint.measureText(text) / 2f + 2f * pixelScale
                if (totalWidth + 2 * halfWidth > right - left) return@label
                val x = max(bounds.left + timeline.columns[index].center * cell, occupiedRight + halfWidth)
                labels += TemperatureLabel(text, value, halfWidth, x)
                occupiedRight = x + halfWidth
                totalWidth += 2 * halfWidth
            }
            var occupiedLeft = right
            for (index in labels.indices.reversed()) {
                val label = labels[index]
                label.x = min(label.x, occupiedLeft - label.halfWidth)
                occupiedLeft = label.x - label.halfWidth
            }
            labels.forEach { label ->
                paint.color = temperatureColor(label.value, thresholds)
                canvas.drawText(label.text, label.x, baseline, paint)
            }
        }
    }

    private fun drawWeatherArea(canvas: Canvas, bounds: RectF, values: List<Float>, top: Float, depth: Float, sunlight: Boolean, palette: ForecastPalette) {
        if (values.isEmpty()) return
        val cell = bounds.width() / values.size
        val path = smoothAreaPath(bounds.left, top, cell, values.map { top + sqrt(it / 100f) * depth })
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        if (sunlight) {
            paint.shader = LinearGradient(0f, top, 0f, top + depth * 1.5f, intArrayOf(Color.argb(225, 255, 216, 55), Color.argb(105, 255, 196, 32), Color.TRANSPARENT), null, Shader.TileMode.CLAMP)
            paint.maskFilter = BlurMaskFilter(5f, BlurMaskFilter.Blur.NORMAL)
        } else {
            val alpha = (55 + (values.average() / 100.0 * 125)).toInt()
            paint.color = Color.argb(alpha, Color.red(palette.cloud), Color.green(palette.cloud), Color.blue(palette.cloud))
        }
        canvas.drawPath(path, paint)
    }

    private fun smoothAreaPath(left: Float, top: Float, cell: Float, ys: List<Float>): Path = Path().apply {
        moveTo(left, top)
        lineTo(left, ys.first())
        ys.forEachIndexed { index, y ->
            if (index == 0) return@forEachIndexed
            val previousX = left + (index - .5f) * cell
            val x = left + (index + .5f) * cell
            quadTo(previousX, ys[index - 1], (previousX + x) / 2f, (ys[index - 1] + y) / 2f)
        }
        lineTo(left + ys.size * cell, ys.last())
        lineTo(left + ys.size * cell, top)
        close()
    }

    private fun drawTemperature(
        canvas: Canvas,
        bounds: RectF,
        points: List<HourlyWeather>,
        palette: ForecastPalette,
        pixelScale: Float,
        showApparentTemperature: Boolean,
        temperatureThresholds: TemperatureThresholds,
        fixedMinimum: Double?,
        fixedMaximum: Double?,
        lightningScale: Float,
        timeline: TemperatureTimeline?,
        columnCount: Int,
        showTemperatureValues: Boolean,
    ) {
        val values = points.flatMap { point ->
            if (showApparentTemperature) listOfNotNull(point.temperature, point.apparentTemperature) else listOfNotNull(point.temperature)
        }
        if (points.size < 2 || values.isEmpty()) return
        val minimum = fixedMinimum ?: values.min() - 3.0
        val maximum = fixedMaximum ?: values.max() + 3.0
        val span = max(1.0, maximum - minimum)
        val cell = bounds.width() / columnCount
        fun x(index: Int) = bounds.left + (timeline?.columns?.get(index)?.center ?: index + .5f) * cell
        fun y(value: Double) = bounds.top + bounds.height() * .1f + ((maximum - value) / span).toFloat() * bounds.height() * .8f

        val grid = Paint().apply { color = palette.grid; strokeWidth = pixelScale * .6f }
        repeat(3) { row ->
            val lineY = bounds.top + bounds.height() * (row + 1) / 4f
            canvas.drawLine(bounds.left, lineY, bounds.right, lineY, grid)
        }
        if (minimum <= 0 && maximum >= 0) {
            val zero = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(140, 86, 215, 229); strokeWidth = pixelScale; pathEffect = android.graphics.DashPathEffect(floatArrayOf(4f * pixelScale, 4f * pixelScale), 0f) }
            canvas.drawLine(bounds.left, y(0.0), bounds.right, y(0.0), zero)
        }

        if (showApparentTemperature) points.zipWithNext().forEachIndexed { index, pair ->
            val actualStart = pair.first.temperature ?: return@forEachIndexed
            val actualEnd = pair.second.temperature ?: return@forEachIndexed
            val apparentStart = pair.first.apparentTemperature ?: actualStart
            val apparentEnd = pair.second.apparentTemperature ?: actualEnd
            val area = Path().apply {
                moveTo(x(index), y(actualStart)); lineTo(x(index + 1), y(actualEnd))
                lineTo(x(index + 1), y(apparentEnd)); lineTo(x(index), y(apparentStart)); close()
            }
            val warmer = apparentStart + apparentEnd >= actualStart + actualEnd
            canvas.drawPath(area, Paint().apply { color = if (warmer) Color.argb(72, 242, 142, 62) else Color.argb(72, 59, 142, 229) })
        }
        if (showApparentTemperature) {
            fun drawApparentEdge(left: Float, right: Float, point: HourlyWeather) {
                val actual = point.temperature ?: return
                val apparent = point.apparentTemperature ?: actual
                val warmer = apparent >= actual
                canvas.drawRect(left, min(y(actual), y(apparent)), right, max(y(actual), y(apparent)), Paint().apply {
                    color = if (warmer) Color.argb(72, 242, 142, 62) else Color.argb(72, 59, 142, 229)
                })
            }
            drawApparentEdge(bounds.left, x(0), points.first())
            drawApparentEdge(x(points.lastIndex), bounds.right, points.last())
        }

        points.zipWithNext().forEachIndexed { index, pair ->
            val start = pair.first.temperature ?: return@forEachIndexed
            val end = pair.second.temperature ?: return@forEachIndexed
            val startX = x(index)
            val endX = x(index + 1)
            val middleX = (startX + endX) / 2f
            val segment = Path().apply {
                moveTo(startX, y(start))
                if (timeline == null) cubicTo(middleX, y(start), middleX, y(end), endX, y(end))
                else lineTo(endX, y(end))
            }
            canvas.drawPath(segment, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 3.2f * pixelScale
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
                shader = LinearGradient(startX, 0f, endX, 0f, temperatureColor(start, temperatureThresholds), temperatureColor(end, temperatureThresholds), Shader.TileMode.CLAMP)
            })
        }
        points.first().temperature?.let { first ->
            canvas.drawLine(bounds.left, y(first), x(0), y(first), Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = temperatureColor(first, temperatureThresholds)
                strokeWidth = 3.2f * pixelScale
                strokeCap = Paint.Cap.ROUND
            })
        }
        points.last().temperature?.let { last ->
            canvas.drawLine(x(points.lastIndex), y(last), bounds.right, y(last), Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = temperatureColor(last, temperatureThresholds)
                strokeWidth = 3.2f * pixelScale
                strokeCap = Paint.Cap.ROUND
            })
        }
        val storms = mutableMapOf<Int, Int>()
        points.forEachIndexed { index, point ->
            if (point.weatherCode !in listOf(95, 96, 99) || point.temperature == null) return@forEachIndexed
            val column = timeline?.columns?.get(index)?.start?.toInt() ?: index
            val previous = storms[column]
            if (previous == null || (point.precipitationProbability ?: 0.0) > (points[previous].precipitationProbability ?: 0.0)) {
                storms[column] = index
            }
        }
        storms.values.forEach { index ->
            val point = points[index]
            val temperature = point.temperature ?: return@forEach
            val probability = ((point.precipitationProbability ?: 0.0) / 100.0).toFloat().coerceIn(0f, 1f)
            drawLightning(canvas, x(index), max(bounds.top + 16f * pixelScale, y(temperature) - 16f * pixelScale), (1.2f + probability * 1.4f) * pixelScale * lightningScale)
        }
        if (showTemperatureValues && timeline != null) {
            val marker = Paint(Paint.ANTI_ALIAS_FLAG)
            timeline.labelIndices.forEach { index ->
                val value = points[index].temperature ?: return@forEach
                marker.color = temperatureColor(value, temperatureThresholds)
                canvas.drawCircle(x(index), y(value), 2.8f * pixelScale, marker)
            }
        }
    }

    private fun smoothLinePath(left: Float, cell: Float, values: List<Float?>): Path {
        val path = Path()
        var drawing = false
        values.forEachIndexed { index, y ->
            if (y == null) { drawing = false; return@forEachIndexed }
            val x = left + (index + .5f) * cell
            if (!drawing) { path.moveTo(if (index == 0) left else x, y); path.lineTo(x, y); drawing = true; return@forEachIndexed }
            val next = values.getOrNull(index + 1)
            if (next == null) path.lineTo(x, y) else {
                val nextX = left + (index + 1.5f) * cell
                path.quadTo(x, y, (x + nextX) / 2f, (y + next) / 2f)
            }
        }
        values.lastOrNull()?.let { y -> path.lineTo(left + values.size * cell, y) }
        return path
    }

    private fun drawWindAnnotations(canvas: Canvas, bounds: RectF, points: List<HourlyWeather>, palette: ForecastPalette, pixelScale: Float) {
        if (points.isEmpty()) return
        val cell = bounds.width() / points.size
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.wind
            textAlign = Paint.Align.CENTER
            textSize = 7f * pixelScale
            strokeWidth = 1.2f * pixelScale
            strokeCap = Paint.Cap.ROUND
            typeface = Typeface.create("monospace", Typeface.BOLD)
        }
        points.forEachIndexed { index, point ->
            val centerX = bounds.left + (index + .5f) * cell
            val centerY = bounds.top + bounds.height() * .34f
            val direction = (point.windDirection ?: 0.0).toFloat()
            val arrowLength = min(cell * .28f, 7f * pixelScale)
            canvas.save()
            canvas.rotate(direction, centerX, centerY)
            canvas.drawLine(centerX, centerY + arrowLength, centerX, centerY - arrowLength, paint)
            canvas.drawLine(centerX, centerY - arrowLength, centerX - arrowLength * .45f, centerY - arrowLength * .45f, paint)
            canvas.drawLine(centerX, centerY - arrowLength, centerX + arrowLength * .45f, centerY - arrowLength * .45f, paint)
            canvas.restore()
            canvas.drawText((point.windSpeed ?: 0.0).toInt().toString(), centerX, bounds.bottom - 2f * pixelScale, paint)
        }
    }

    fun drawWindLayer(canvas: Canvas, bounds: RectF, points: List<HourlyWeather>, dark: Boolean, pixelScale: Float, windScale: Float, showAnnotations: Boolean, pointOffset: Int = 0) {
        val palette = palette(dark)
        drawWind(canvas, bounds, points, palette, pixelScale, windScale, pointOffset)
        if (showAnnotations) drawWindAnnotations(canvas, bounds, points, palette, pixelScale)
        canvas.drawLine(bounds.left, bounds.top, bounds.right, bounds.top, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.separator
            strokeWidth = 1.25f * pixelScale
        })
        drawDaySeparators(canvas, bounds, points, palette, pixelScale)
    }

    fun drawMetricLayer(
        canvas: Canvas,
        bounds: RectF,
        points: List<HourlyWeather>,
        values: List<Double?>,
        dark: Boolean,
        color: Int,
        metricStyle: String,
        pixelScale: Float,
        pressureHighLabel: String = "H",
        pressureLowLabel: String = "L",
        fixedMinimum: Double? = null,
        fixedMaximum: Double? = null,
        fixedAverage: Double? = null,
    ) {
        if (points.isEmpty() || bounds.height() <= 0f) return
        val palette = palette(dark)
        canvas.drawRect(bounds, Paint().apply { this.color = palette.background })
        val available = values.filterNotNull()
        val minimum = fixedMinimum ?: available.minOrNull() ?: 0.0
        val maximum = fixedMaximum ?: available.maxOrNull() ?: minimum + 1.0
        val range = (maximum - minimum).coerceAtLeast(1.0)
        val cell = bounds.width() / points.size
        when (metricStyle) {
            "uv" -> drawUvIntensityBand(canvas, bounds, values, maximum, cell, dark, pixelScale)
            "humidity" -> drawHumidityDots(canvas, bounds, values, cell, color, pixelScale)
            "pressure" -> drawPressureBand(canvas, bounds, values, minimum, maximum, fixedAverage, cell, dark, pressureHighLabel, pressureLowLabel, pixelScale)
            "airQuality" -> drawAirQualityDots(canvas, bounds, values, maximum, cell, color, pixelScale)
            "pollen" -> drawPollenCloud(canvas, bounds, values, maximum, cell, pixelScale)
            else -> {
                val verticalPadding = 6f * pixelScale
                val yValues = values.map { value ->
                    value?.let { bounds.bottom - verticalPadding - ((it - minimum) / range).toFloat().coerceIn(0f, 1f) * (bounds.height() - verticalPadding * 2) }
                }
                val linePath = smoothLinePath(bounds.left, cell, yValues)
                canvas.drawPath(linePath, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    this.color = color
                    style = Paint.Style.STROKE
                    strokeWidth = 2.8f * pixelScale
                    strokeCap = Paint.Cap.ROUND
                    strokeJoin = Paint.Join.ROUND
                })
            }
        }
        drawMissingDataSegments(canvas, bounds, values, cell, palette, pixelScale)
        canvas.drawLine(bounds.left, bounds.top, bounds.right, bounds.top, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = palette.separator
            strokeWidth = 1.25f * pixelScale
        })
        drawDaySeparators(canvas, bounds, points, palette, pixelScale)
    }

    fun drawValueTable(
        canvas: Canvas,
        bounds: RectF,
        rows: List<List<String>>,
        dark: Boolean,
        pixelScale: Float,
    ) {
        if (rows.isEmpty() || bounds.height() <= 0f) return
        val palette = palette(dark)
        canvas.drawRect(bounds, Paint().apply { color = palette.background })
        val rowHeight = bounds.height() / rows.size
        val columns = rows.maxOfOrNull(List<String>::size)?.coerceAtLeast(1) ?: 1
        val cellWidth = bounds.width() / columns
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.muted
            textAlign = Paint.Align.CENTER
            textSize = (rowHeight * .62f).coerceIn(11f * pixelScale, 16f * pixelScale)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.grid
            strokeWidth = pixelScale
        }
        rows.forEachIndexed { rowIndex, values ->
            val baseline = bounds.top + rowHeight * (rowIndex + .5f) - (textPaint.ascent() + textPaint.descent()) / 2f
            values.forEachIndexed { columnIndex, value ->
                canvas.drawText(value, bounds.left + cellWidth * (columnIndex + .5f), baseline, textPaint)
            }
            canvas.drawLine(bounds.left, bounds.top + rowHeight * rowIndex, bounds.right, bounds.top + rowHeight * rowIndex, gridPaint)
        }
        canvas.drawLine(bounds.left, bounds.bottom - pixelScale, bounds.right, bounds.bottom - pixelScale, gridPaint)
    }

    fun drawValueTableLegend(
        canvas: Canvas,
        bounds: RectF,
        labels: List<String>,
        dark: Boolean,
        pixelScale: Float,
    ) {
        if (labels.isEmpty() || bounds.height() <= 0f) return
        val palette = palette(dark)
        canvas.drawRect(bounds, Paint().apply { color = palette.background })
        val rowHeight = bounds.height() / labels.size
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.muted
            textAlign = Paint.Align.CENTER
            textSize = (rowHeight * .48f).coerceIn(9f * pixelScale, 12f * pixelScale)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        labels.forEachIndexed { index, label ->
            val baseline = bounds.top + rowHeight * (index + .5f) - (paint.ascent() + paint.descent()) / 2f
            canvas.drawText(label, bounds.centerX(), baseline, paint)
        }
    }

    fun drawCompactValueLegend(
        canvas: Canvas,
        bounds: RectF,
        style: String,
        unit: String,
        dark: Boolean,
        pixelScale: Float,
        color: Int,
    ) {
        val palette = palette(dark)
        canvas.drawRect(bounds, Paint().apply { this.color = palette.background })
        val iconX = bounds.left + 12f * pixelScale
        val centerY = bounds.centerY()
        val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            this.style = Paint.Style.STROKE
            strokeWidth = 1.7f * pixelScale
            strokeCap = Paint.Cap.ROUND
        }
        when (style) {
            "wind" -> repeat(3) { index ->
                val y = centerY + (index - 1) * 3f * pixelScale
                canvas.drawLine(iconX - 7f * pixelScale, y, iconX + (if (index == 1) 7f else 4f) * pixelScale, y, iconPaint)
            }
            "humidity" -> {
                val size = 6f * pixelScale
                val drop = Path().apply {
                    moveTo(iconX, centerY - size)
                    cubicTo(iconX - size * .7f, centerY, iconX - size * .55f, centerY + size * .8f, iconX, centerY + size)
                    cubicTo(iconX + size * .55f, centerY + size * .8f, iconX + size * .7f, centerY, iconX, centerY - size)
                    close()
                }
                canvas.drawPath(drop, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color })
            }
            "uv" -> {
                canvas.drawCircle(iconX, centerY, 5f * pixelScale, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = Color.rgb(121, 20, 245) })
                repeat(8) { index ->
                    val angle = index * PI.toFloat() / 4f
                    canvas.drawLine(
                        iconX + cos(angle) * 7f * pixelScale, centerY + sin(angle) * 7f * pixelScale,
                        iconX + cos(angle) * 9f * pixelScale, centerY + sin(angle) * 9f * pixelScale,
                        iconPaint,
                    )
                }
            }
            "pressure" -> {
                canvas.drawCircle(iconX, centerY, 7f * pixelScale, iconPaint)
                canvas.drawLine(iconX, centerY, iconX + 4f * pixelScale, centerY - 4f * pixelScale, iconPaint)
            }
            "airQuality" -> {
                listOf(-5f to 2f, 0f to -3f, 5f to 1f).forEach { (dx, dy) ->
                    canvas.drawCircle(iconX + dx * pixelScale, centerY + dy * pixelScale, 2.8f * pixelScale, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color })
                }
            }
            "pollen" -> {
                repeat(5) { index ->
                    val angle = -PI.toFloat() / 2f + index * PI.toFloat() * 2f / 5f
                    canvas.drawCircle(iconX + cos(angle) * 5f * pixelScale, centerY + sin(angle) * 5f * pixelScale, 3.2f * pixelScale, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = Color.rgb(241, 84, 91) })
                }
                canvas.drawCircle(iconX, centerY, 2.8f * pixelScale, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = Color.rgb(255, 199, 45) })
            }
            "mushrooms" -> {
                canvas.drawOval(RectF(iconX - 7f * pixelScale, centerY - 5f * pixelScale, iconX + 7f * pixelScale, centerY + 2f * pixelScale), Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color })
                canvas.drawRect(iconX - 2f * pixelScale, centerY, iconX + 2f * pixelScale, centerY + 7f * pixelScale, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = Color.rgb(226, 211, 174) })
            }
        }
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = palette.muted
            textAlign = Paint.Align.LEFT
            textSize = 7.5f * pixelScale
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        canvas.drawText(unit, bounds.left + 23f * pixelScale, centerY - (textPaint.ascent() + textPaint.descent()) / 2f, textPaint)
        canvas.drawLine(bounds.right - pixelScale, bounds.top, bounds.right - pixelScale, bounds.bottom, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = palette.separator
            strokeWidth = 1.25f * pixelScale
        })
    }

    private fun drawMissingDataSegments(
        canvas: Canvas,
        bounds: RectF,
        values: List<Double?>,
        cell: Float,
        palette: ForecastPalette,
        pixelScale: Float,
    ) {
        if (values.isEmpty() || values.none { it == null }) return
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (Color.red(palette.background) < 80) Color.argb(42, 190, 200, 214) else Color.argb(34, 58, 72, 92)
        }
        val hatch = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (Color.red(palette.background) < 80) Color.argb(78, 190, 200, 214) else Color.argb(62, 58, 72, 92)
            strokeWidth = 1f * pixelScale
        }
        var start = 0
        while (start < values.size) {
            if (values[start] != null) {
                start++
                continue
            }
            var end = start + 1
            while (end < values.size && values[end] == null) end++
            val left = bounds.left + start * cell
            val right = bounds.left + end * cell
            canvas.drawRect(left, bounds.top, right, bounds.bottom, fill)
            canvas.save()
            canvas.clipRect(left, bounds.top, right, bounds.bottom)
            val step = 9f * pixelScale
            var x = left - bounds.height()
            while (x < right) {
                canvas.drawLine(x, bounds.bottom, x + bounds.height(), bounds.top, hatch)
                x += step
            }
            canvas.restore()
            start = end
        }
    }

    fun drawMetricLegend(canvas: Canvas, bounds: RectF, dark: Boolean, label: String, color: Int, metricStyle: String, pixelScale: Float) {
        val palette = palette(dark)
        canvas.drawRect(bounds, Paint().apply { this.color = palette.background })
        canvas.drawLine(bounds.left, bounds.top, bounds.right, bounds.top, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = palette.separator
            strokeWidth = 1.25f * pixelScale
        })
        canvas.drawLine(bounds.right - pixelScale, bounds.top, bounds.right - pixelScale, bounds.bottom, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = palette.separator
            strokeWidth = 1.25f * pixelScale
        })
        fun drawLabel(text: String, x: Float, textSize: Float, textColor: Int = color) {
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = textColor
                textAlign = Paint.Align.CENTER
                this.textSize = textSize * pixelScale
                typeface = Typeface.create("monospace", Typeface.BOLD)
            }
            canvas.drawText(text, x, bounds.centerY() - (paint.ascent() + paint.descent()) / 2f, paint)
        }
        when (metricStyle) {
        "wind" -> {
            val centerY = bounds.centerY()
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = palette.wind
                style = Paint.Style.STROKE
                strokeWidth = 1.8f * pixelScale
                strokeCap = Paint.Cap.ROUND
            }
            repeat(3) { index ->
                val y = centerY + (index - 1) * 4.5f * pixelScale
                val path = Path().apply {
                    moveTo(bounds.left + 5f * pixelScale, y)
                    cubicTo(bounds.centerX() - 7f * pixelScale, y - 3f * pixelScale, bounds.centerX(), y + 3f * pixelScale, bounds.centerX() + 5f * pixelScale, y)
                }
                canvas.drawPath(path, paint)
            }
            drawLabel(label, bounds.right - 12f * pixelScale, 7.5f, palette.muted)
        }
        "mushrooms" -> {
            val centerX = bounds.centerX() - 5f * pixelScale
            val centerY = bounds.centerY()
            canvas.drawOval(
                RectF(centerX - 9f * pixelScale, centerY - 7f * pixelScale, centerX + 9f * pixelScale, centerY + 3f * pixelScale),
                Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = Color.rgb(224, 83, 66) },
            )
            canvas.drawRoundRect(
                centerX - 2.5f * pixelScale, centerY, centerX + 2.5f * pixelScale, centerY + 10f * pixelScale,
                2f * pixelScale, 2f * pixelScale,
                Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = Color.rgb(226, 211, 174) },
            )
            drawLabel(label, bounds.right - 12f * pixelScale, 8f, palette.muted)
        }
        "humidity" -> {
            val x = bounds.centerX() - 9f * pixelScale
            val y = bounds.centerY()
            val size = 8.5f * pixelScale
            val drop = Path().apply {
                moveTo(x, y - size)
                cubicTo(x - size * .7f, y, x - size * .55f, y + size * .8f, x, y + size)
                cubicTo(x + size * .55f, y + size * .8f, x + size * .7f, y, x, y - size)
                close()
            }
            canvas.drawPath(drop, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color })
            drawLabel(label, bounds.centerX() + 11f * pixelScale, 14f)
        }
        "pollen" -> {
            val flowerX = bounds.centerX()
            val flowerY = bounds.centerY() - 5f * pixelScale
            val green = Color.rgb(83, 176, 72)
            canvas.drawLine(flowerX, flowerY + 5f * pixelScale, flowerX, bounds.bottom - 2f * pixelScale, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = green
                strokeWidth = 2.2f * pixelScale
                strokeCap = Paint.Cap.ROUND
            })
            val leaf = Path().apply {
                moveTo(flowerX, bounds.centerY() + 5f * pixelScale)
                cubicTo(flowerX - 5f * pixelScale, bounds.centerY() + 1f * pixelScale, flowerX - 10f * pixelScale, bounds.centerY() + 4f * pixelScale, flowerX - 11f * pixelScale, bounds.centerY() + 8f * pixelScale)
                cubicTo(flowerX - 6f * pixelScale, bounds.centerY() + 9f * pixelScale, flowerX - 2f * pixelScale, bounds.centerY() + 8f * pixelScale, flowerX, bounds.centerY() + 5f * pixelScale)
                close()
            }
            canvas.drawPath(leaf, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = green })
            repeat(5) { index ->
                val angle = -PI.toFloat() / 2f + index * PI.toFloat() * 2f / 5f
                canvas.drawCircle(
                    flowerX + cos(angle) * 5.8f * pixelScale,
                    flowerY + sin(angle) * 5.8f * pixelScale,
                    4.8f * pixelScale,
                    Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = Color.rgb(241, 84, 91) },
                )
            }
            canvas.drawCircle(flowerX, flowerY, 4f * pixelScale, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = Color.rgb(255, 199, 45) })
        }
        "airQuality" -> {
            val chimneyLeft = bounds.centerX() - 9f * pixelScale
            val chimneyTop = bounds.centerY() - 1f * pixelScale
            val chimneyBottom = bounds.bottom - 3f * pixelScale
            val chimney = Path().apply {
                moveTo(chimneyLeft + 2f * pixelScale, chimneyTop)
                lineTo(chimneyLeft + 8f * pixelScale, chimneyTop)
                lineTo(chimneyLeft + 10f * pixelScale, chimneyBottom)
                lineTo(chimneyLeft, chimneyBottom)
                close()
            }
            canvas.save()
            canvas.clipPath(chimney)
            canvas.drawRect(chimneyLeft, chimneyTop, chimneyLeft + 10f * pixelScale, chimneyBottom, Paint().apply { this.color = Color.rgb(211, 55, 55) })
            val stripeHeight = 4f * pixelScale
            canvas.drawRect(chimneyLeft, chimneyTop + stripeHeight, chimneyLeft + 10f * pixelScale, chimneyTop + stripeHeight * 2f, Paint().apply { this.color = Color.rgb(240, 240, 236) })
            canvas.drawRect(chimneyLeft, chimneyTop + stripeHeight * 3f, chimneyLeft + 10f * pixelScale, chimneyTop + stripeHeight * 4f, Paint().apply { this.color = Color.rgb(240, 240, 236) })
            canvas.restore()
            canvas.drawPath(chimney, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = Color.rgb(55, 59, 65)
                style = Paint.Style.STROKE
                strokeWidth = 1.3f * pixelScale
            })
            val smoke = Color.rgb(112, 109, 104)
            canvas.drawCircle(bounds.centerX() - 5f * pixelScale, bounds.centerY() - 8f * pixelScale, 5.2f * pixelScale, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = smoke })
            canvas.drawCircle(bounds.centerX() + 2f * pixelScale, bounds.centerY() - 10f * pixelScale, 4.5f * pixelScale, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = smoke })
            canvas.drawCircle(bounds.centerX() + 8f * pixelScale, bounds.centerY() - 12f * pixelScale, 3.3f * pixelScale, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = smoke })
            canvas.drawCircle(bounds.centerX() + 13f * pixelScale, bounds.centerY() - 13f * pixelScale, 1.8f * pixelScale, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = smoke })
        }
        "uv" -> {
            val centerX = bounds.centerX()
            val centerY = bounds.centerY()
            val purple = Color.rgb(121, 20, 245)
            repeat(8) { index ->
                val angle = index * PI.toFloat() / 4f
                val perpendicularX = -sin(angle)
                val perpendicularY = cos(angle)
                val innerRadius = 11.5f * pixelScale
                val outerRadius = 17f * pixelScale
                val halfWidth = 2.8f * pixelScale
                val ray = Path().apply {
                    moveTo(centerX + cos(angle) * outerRadius, centerY + sin(angle) * outerRadius)
                    lineTo(centerX + cos(angle) * innerRadius + perpendicularX * halfWidth, centerY + sin(angle) * innerRadius + perpendicularY * halfWidth)
                    lineTo(centerX + cos(angle) * innerRadius - perpendicularX * halfWidth, centerY + sin(angle) * innerRadius - perpendicularY * halfWidth)
                    close()
                }
                canvas.drawPath(ray, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = purple })
            }
            canvas.drawCircle(centerX, centerY, 10.5f * pixelScale, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = purple })
            drawLabel(label, centerX, 10.5f, Color.WHITE)
        }
        "pressure" -> {
            val centerX = bounds.centerX()
            val centerY = bounds.centerY() - 1.5f * pixelScale
            val radius = 13.5f * pixelScale
            val stroke = 3.2f * pixelScale
            val dialBounds = RectF(centerX - radius, centerY - radius, centerX + radius, centerY + radius)
            canvas.drawArc(dialBounds, 130f, 140f, false, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = Color.rgb(44, 139, 245)
                style = Paint.Style.STROKE
                strokeWidth = stroke
                strokeCap = Paint.Cap.ROUND
            })
            canvas.drawArc(dialBounds, 270f, 140f, false, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = Color.rgb(240, 72, 86)
                style = Paint.Style.STROKE
                strokeWidth = stroke
                strokeCap = Paint.Cap.ROUND
            })
            repeat(5) { index ->
                val angle = Math.toRadians((140.0 + index * 35.0))
                canvas.drawLine(
                    centerX + cos(angle).toFloat() * radius * .62f,
                    centerY + sin(angle).toFloat() * radius * .62f,
                    centerX + cos(angle).toFloat() * radius * .82f,
                    centerY + sin(angle).toFloat() * radius * .82f,
                    Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        this.color = palette.text
                        strokeWidth = 1.5f * pixelScale
                        strokeCap = Paint.Cap.ROUND
                    },
                )
            }
            val needleAngle = Math.toRadians(318.0)
            canvas.drawLine(
                centerX,
                centerY,
                centerX + cos(needleAngle).toFloat() * radius * .7f,
                centerY + sin(needleAngle).toFloat() * radius * .7f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    this.color = palette.text
                    strokeWidth = 2.6f * pixelScale
                    strokeCap = Paint.Cap.ROUND
                },
            )
            canvas.drawCircle(centerX, centerY, 3f * pixelScale, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = palette.text })
            val cloudColor = if (dark) Color.rgb(218, 230, 247) else Color.rgb(225, 236, 250)
            val cloudY = bounds.bottom - 5f * pixelScale
            canvas.drawCircle(centerX - 5.5f * pixelScale, cloudY, 4.6f * pixelScale, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = cloudColor })
            canvas.drawCircle(centerX, cloudY - 2.5f * pixelScale, 6f * pixelScale, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = cloudColor })
            canvas.drawCircle(centerX + 6f * pixelScale, cloudY, 4.8f * pixelScale, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = cloudColor })
            canvas.drawRoundRect(
                centerX - 10f * pixelScale,
                cloudY,
                centerX + 10f * pixelScale,
                cloudY + 4f * pixelScale,
                2f * pixelScale,
                2f * pixelScale,
                Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = cloudColor },
            )
        }
        else -> drawLabel(label, bounds.centerX(), 12f)
        }
    }

    private fun drawUvIntensityBand(canvas: Canvas, bounds: RectF, values: List<Double?>, maximum: Double, cell: Float, dark: Boolean, pixelScale: Float) {
        val bandHeight = 8f * pixelScale
        val top = bounds.centerY() - bandHeight / 2f
        val empty = if (dark) Color.rgb(31, 29, 47) else Color.rgb(239, 236, 252)
        fun uvColor(value: Double?): Int {
            val intensity = ((value ?: 0.0) / maximum.coerceAtLeast(1.0)).toFloat().coerceIn(0f, 1f)
            return blendColor(empty, Color.rgb(121, 20, 245), intensity.pow(.72f))
        }
        if (values.isEmpty()) return
        val colors = IntArray(values.size + 2)
        val positions = FloatArray(values.size + 2)
        colors[0] = uvColor(values.first())
        positions[0] = 0f
        values.forEachIndexed { index, value ->
            colors[index + 1] = uvColor(value)
            positions[index + 1] = (index + .5f) / values.size
        }
        colors[colors.lastIndex] = uvColor(values.last())
        positions[positions.lastIndex] = 1f
        canvas.drawRect(bounds.left, top, bounds.right, top + bandHeight, Paint().apply {
            shader = LinearGradient(bounds.left, 0f, bounds.right, 0f, colors, positions, Shader.TileMode.CLAMP)
        })
    }

    private fun drawHumidityDots(canvas: Canvas, bounds: RectF, values: List<Double?>, cell: Float, color: Int, pixelScale: Float) {
        val columns = max(1, (bounds.width() / (5.5f * pixelScale)).toInt())
        val rows = 7
        val rowSpacing = 4.1f * pixelScale
        val cloudHeight = (rows - 1) * rowSpacing
        repeat(columns) { column ->
            val x = bounds.left + (column + .5f) * bounds.width() / columns
            val pointPosition = (x - bounds.left) / cell - .5f
            val humidity = (interpolatedValue(values, pointPosition) ?: return@repeat).div(100.0).toFloat().coerceIn(0f, 1f)
            val density = ((humidity - .18f) / .82f).coerceIn(0f, 1f)
            repeat(rows) { row ->
                val seed = (column + 3) * 47 + (row + 11) * 43
                val threshold = ((row + .3f) / rows + (((seed * 31) % 11) - 5) / 110f).coerceIn(0f, 1f)
                val presence = ((density - threshold) * 6f + .2f).coerceIn(0f, 1f)
                if (presence > .02f) {
                    val xJitter = (((seed * 29) % 17) - 8) / 10f * pixelScale
                    val yJitter = (((seed * 41) % 13) - 6) / 12f * pixelScale
                    val y = bounds.centerY() - cloudHeight / 2f + row * rowSpacing + yJitter
                    val radius = (.65f + humidity * 1.45f + (seed % 5) * .08f) * (.25f + presence * .75f) * pixelScale
                    canvas.drawCircle(x + xJitter, y, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        this.color = withAlpha(color, ((80 + humidity * 175) * presence).toInt())
                    })
                }
            }
        }
    }

    private fun drawPollenCloud(canvas: Canvas, bounds: RectF, values: List<Double?>, maximum: Double, cell: Float, pixelScale: Float) {
        val colors = intArrayOf(Color.rgb(85, 207, 138), Color.rgb(255, 200, 61), Color.rgb(255, 138, 61))
        val columns = max(1, (bounds.width() / (6f * pixelScale)).toInt())
        val rows = 7
        repeat(columns) { column ->
            val x = bounds.left + (column + .5f) * bounds.width() / columns
            val pointPosition = (x - bounds.left) / cell - .5f
            val concentration = interpolatedValue(values, pointPosition) ?: return@repeat
            val density = (concentration / maximum.coerceAtLeast(1.0)).toFloat().coerceIn(0f, 1f)
            repeat(rows) { row ->
                val seed = (column + 5) * 47 + (row + 13) * 29
                val threshold = ((row + .35f) / rows + (((seed * 37) % 13) - 6) / 100f).coerceIn(0f, 1f)
                val presence = ((density - threshold) * 6f + .2f).coerceIn(0f, 1f)
                if (presence > .02f) {
                    val xJitter = (((seed * 31) % 19) - 9) / 10f * pixelScale
                    val lane = (row + .5f) / rows
                    val y = bounds.top + 4f * pixelScale + lane * (bounds.height() - 8f * pixelScale) + (((seed * 43) % 17) - 8) / 10f * pixelScale
                    val radius = (.75f + density * 1.5f + (seed % 7) * .07f) * (.25f + presence * .75f) * pixelScale
                    canvas.drawCircle(x + xJitter, y, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = withAlpha(colors[seed % colors.size], ((115 + density * 140) * presence).toInt())
                    })
                }
            }
        }
    }

    private fun drawAirQualityDots(canvas: Canvas, bounds: RectF, values: List<Double?>, maximum: Double, cell: Float, color: Int, pixelScale: Float) {
        val columns = max(1, (bounds.width() / (5.8f * pixelScale)).toInt())
        val rows = 7
        val rowSpacing = 4.1f * pixelScale
        val cloudHeight = (rows - 1) * rowSpacing
        repeat(columns) { column ->
            val x = bounds.left + (column + .5f) * bounds.width() / columns
            val pointPosition = (x - bounds.left) / cell - .5f
            val aqi = interpolatedValue(values, pointPosition) ?: return@repeat
            val density = (aqi / maximum.coerceAtLeast(1.0)).toFloat().coerceIn(0f, 1f)
            repeat(rows) { row ->
                val seed = (column + 17) * 53 + (row + 7) * 37
                val threshold = ((row + .3f) / rows + (((seed * 29) % 11) - 5) / 110f).coerceIn(0f, 1f)
                val presence = ((density - threshold) * 6f + .2f).coerceIn(0f, 1f)
                if (presence > .02f) {
                    val xJitter = (((seed * 31) % 17) - 8) / 10f * pixelScale
                    val yJitter = (((seed * 43) % 13) - 6) / 12f * pixelScale
                    val y = bounds.centerY() - cloudHeight / 2f + row * rowSpacing + yJitter
                    val radius = (.75f + density * 1.4f + (seed % 5) * .08f) * (.25f + presence * .75f) * pixelScale
                    canvas.drawCircle(x + xJitter, y, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        this.color = withAlpha(color, ((95 + density * 150) * presence).toInt())
                    })
                }
            }
        }
    }

    private fun drawPressureBand(canvas: Canvas, bounds: RectF, values: List<Double?>, minimum: Double, maximum: Double, fixedAverage: Double?, cell: Float, dark: Boolean, highLabel: String, lowLabel: String, pixelScale: Float) {
        val centerY = bounds.centerY()
        val available = values.filterNotNull()
        val average = fixedAverage ?: available.average().takeIf { !it.isNaN() } ?: (minimum + maximum) / 2.0
        val maximumDeviation = max(kotlin.math.abs(maximum - average), kotlin.math.abs(minimum - average)).coerceAtLeast(.1)
        val baseColor = if (dark) Color.rgb(47, 55, 69) else Color.rgb(220, 228, 240)
        canvas.drawLine(bounds.left, centerY, bounds.right, centerY, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = baseColor
            strokeWidth = 2f * pixelScale
        })
        fun halfThickness(value: Double) = (3.8f + kotlin.math.abs(value - average).toFloat() / maximumDeviation.toFloat() * 10.5f) * pixelScale
        for (index in 0 until values.lastIndex) {
            val startValue = values[index] ?: continue
            val endValue = values[index + 1] ?: continue
            val x1 = bounds.left + (index + .5f) * cell
            val x2 = bounds.left + (index + 1.5f) * cell
            val h1 = halfThickness(startValue)
            val h2 = halfThickness(endValue)
            val path = Path().apply {
                moveTo(x1, centerY - h1)
                lineTo(x2, centerY - h2)
                lineTo(x2, centerY + h2)
                lineTo(x1, centerY + h1)
                close()
            }
            val segmentAverage = (startValue + endValue) / 2.0
            val intensity = (kotlin.math.abs(segmentAverage - average) / maximumDeviation).toFloat().coerceIn(0f, 1f)
            val bandColor = if (segmentAverage >= average) blendColor(Color.rgb(255, 226, 232), Color.rgb(230, 61, 91), intensity)
                else blendColor(Color.rgb(220, 238, 255), Color.rgb(43, 132, 232), intensity)
            canvas.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(bandColor, 225) })
        }
        var labelBudget = 0f
        var lastHigh: Boolean? = null
        values.forEachIndexed { index, value ->
            value ?: return@forEachIndexed
            val signedDeviation = (value - average) / maximumDeviation
            val intensity = kotlin.math.abs(signedDeviation).toFloat().coerceIn(0f, 1f)
            if (intensity < .12f) {
                labelBudget = 0f
                lastHigh = null
                return@forEachIndexed
            }
            val isHigh = signedDeviation > 0
            if (lastHigh != null && lastHigh != isHigh) labelBudget = 0f
            lastHigh = isHigh
            labelBudget += .12f + intensity * .38f
            if (labelBudget >= 1f) {
                drawPressureMarker(
                    canvas = canvas,
                    x = bounds.left + (index + .5f) * cell,
                    y = centerY,
                    label = if (isHigh) highLabel else lowLabel,
                    color = if (isHigh) Color.rgb(210, 43, 76) else Color.rgb(32, 112, 210),
                    converge = isHigh,
                    pixelScale = pixelScale,
                )
                labelBudget -= 1f
            }
        }
    }

    private fun drawPressureMarker(canvas: Canvas, x: Float, y: Float, label: String, color: Int, converge: Boolean, pixelScale: Float) {
        val radius = 6.5f * pixelScale
        val distance = 11f * pixelScale
        drawChevron(canvas, x - distance, y, pointsRight = converge, color, pixelScale)
        drawChevron(canvas, x + distance, y, pointsRight = !converge, color, pixelScale)
        canvas.drawCircle(x, y, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color })
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = Color.WHITE
            textAlign = Paint.Align.CENTER
            textSize = 8f * pixelScale
            typeface = Typeface.DEFAULT_BOLD
        }
        canvas.drawText(label, x, y - (textPaint.ascent() + textPaint.descent()) / 2f, textPaint)
    }

    private fun drawChevron(canvas: Canvas, x: Float, y: Float, pointsRight: Boolean, color: Int, pixelScale: Float) {
        val direction = if (pointsRight) 1f else -1f
        val path = Path().apply {
            moveTo(x - direction * 2.2f * pixelScale, y - 2.5f * pixelScale)
            lineTo(x + direction * 1.8f * pixelScale, y)
            lineTo(x - direction * 2.2f * pixelScale, y + 2.5f * pixelScale)
        }
        canvas.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = withAlpha(color, 190)
            style = Paint.Style.STROKE
            strokeWidth = 1.1f * pixelScale
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        })
    }

    private fun drawDemoWatermarks(canvas: Canvas, bounds: RectF, points: List<HourlyWeather>, label: String, everyDay: Boolean, pixelScale: Float, palette: ForecastPalette) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = withAlpha(palette.text, 72)
            textSize = 9f * pixelScale
            typeface = Typeface.create("monospace", Typeface.BOLD)
        }
        val cell = bounds.width() / points.size.coerceAtLeast(1)
        val ranges = if (!everyDay) listOf(0 until points.size) else points.indices.groupBy { points[it].timestamp.take(10) }.values.map { it.first()..it.last() }
        ranges.forEach { range ->
            val left = bounds.left + range.first * cell + 5f * pixelScale
            val right = bounds.left + (range.last + 1) * cell - 5f * pixelScale
            val top = bounds.top + 12f * pixelScale
            val bottom = bounds.bottom - 5f * pixelScale
            paint.textAlign = Paint.Align.LEFT
            canvas.drawText(label, left, top, paint)
            canvas.drawText(label, left, bottom, paint)
            paint.textAlign = Paint.Align.RIGHT
            canvas.drawText(label, right, top, paint)
            canvas.drawText(label, right, bottom, paint)
        }
    }

    private fun drawWind(canvas: Canvas, bounds: RectF, points: List<HourlyWeather>, palette: ForecastPalette, pixelScale: Float, windScale: Float, pointOffset: Int) {
        if (points.size < 2) return
        canvas.drawRect(bounds, Paint().apply { color = withAlpha(palette.background, if (Color.luminance(palette.background) < .5f) 255 else 245) })
        val cell = bounds.width() / points.size
        val raw = points.map { max(0.0, it.windSpeed ?: 0.0).toFloat() }
        val gustiness = points.mapIndexed { index, point -> ((max(raw[index].toDouble(), point.windGusts ?: raw[index].toDouble()) - raw[index]) / 30.0).toFloat().coerceIn(0f, 1f) }
        val speed = raw.mapIndexed { index, _ ->
            val weights = intArrayOf(1, 2, 3, 4, 3, 2, 1)
            var total = 0f; var weight = 0
            for (offset in -3..3) raw.getOrNull(index + offset)?.let { total += it * weights[offset + 3]; weight += weights[offset + 3] }
            total / max(1, weight)
        }
        val strength = speed.map { min(1f, it / 32f) }
        val directions = points.mapIndexed { index, _ ->
            var vectorX = 0f
            var vectorY = 0f
            for (nearby in max(0, index - 1)..min(points.lastIndex, index + 1)) {
                val radians = ((points[nearby].windDirection ?: 0.0) * PI / 180.0).toFloat()
                vectorX += cos(radians)
                vectorY += sin(radians)
            }
            atan2(vectorY, vectorX)
        }
        fun cumulativePhases(frequencies: List<Float>, initial: Float): List<Float> = buildList {
            frequencies.forEachIndexed { index, frequency ->
                add(if (index == 0) initial else last() + (frequencies[index - 1] + frequency) / 2f)
            }
        }
        val wavePhases = cumulativePhases(strength.mapIndexed { index, value -> .28f + value * .06f + gustiness[index].pow(1.35f) * 5f }, pointOffset * .42f)
        val gustPhases = cumulativePhases(gustiness.map { .68f + it * 6f }, pointOffset * .82f)
        val lanes = floatArrayOf(-1f, -.6f, -.2f, .2f, .6f, 1f)
        val laneWeights = floatArrayOf(.58f, .78f, 1f, .96f, .76f, .56f)
        fun sample(values: List<Float>, position: Float): Float {
            val start = position.toInt().coerceIn(0, values.lastIndex); val end = min(values.lastIndex, start + 1); val progress = (position - start).coerceIn(0f, 1f)
            return values[start] + (values[end] - values[start]) * progress
        }
        val flowCenters = points.indices.map { index ->
            bounds.top + bounds.height() * .61f + sin((index + pointOffset) * .085f + directions[index] * .2f) * (.15f + strength[index] * 1.2f) * windScale
        }
        fun lineY(position: Float, laneIndex: Int): Float {
            val current = sample(strength, position); val gust = sample(gustiness, position)
            val direction = sample(directions, position)
            val lane = lanes[laneIndex]
            val baseAmplitude = current.pow(1.08f) * bounds.height() * .18f * windScale
            val amplitude = min(bounds.height() * .34f * windScale, baseAmplitude * (1f + gust.pow(1.6f) * 1.8f))
            val mainWave = sin(sample(wavePhases, position) + direction * .14f + laneIndex * .11f) * amplitude
            val secondaryWave = sin((position + pointOffset) * .16f + laneIndex * .23f) * amplitude * .28f
            val gustWave = sin(sample(gustPhases, position) + laneIndex * .37f) * gust * baseAmplitude * .8f
            val separation = lane * (2.2f + current * 5.1f) * pixelScale * windScale
            return (sample(flowCenters, position) + separation + mainWave + secondaryWave + gustWave)
                .coerceIn(bounds.top + 3f * pixelScale * windScale, bounds.bottom - 3f * pixelScale * windScale)
        }
        fun lineX(position: Float): Float = when {
            position <= 0f -> bounds.left
            position >= points.lastIndex -> bounds.right
            else -> bounds.left + (position + .5f) * cell
        }
        val gradientPositions = strength.indices.map { it.toFloat() / max(1, strength.lastIndex) }.toFloatArray()
        val envelopeGradient = LinearGradient(
            bounds.left,
            0f,
            bounds.right,
            0f,
            strength.map { withAlpha(palette.wind, ((.006f + it.pow(1.35f) * .065f) * 255).toInt()) }.toIntArray(),
            gradientPositions,
            Shader.TileMode.CLAMP,
        )
        val envelope = Path()
        for (index in 0 until points.lastIndex) {
            val startX = lineX(index.toFloat())
            val endX = lineX(index + 1f)
            val startLines = lanes.indices.map { lineY(index.toFloat(), it) }
            val endLines = lanes.indices.map { lineY(index + 1f, it) }
            val startTop = startLines.min()
            val startBottom = startLines.max()
            val endTop = endLines.min()
            val endBottom = endLines.max()
            envelope.moveTo(startX, startTop)
            envelope.cubicTo(startX + cell * .42f, startTop, endX - cell * .42f, endTop, endX, endTop)
            envelope.lineTo(endX, endBottom)
            envelope.cubicTo(endX - cell * .42f, endBottom, startX + cell * .42f, startBottom, startX, startBottom)
            envelope.close()
        }
        canvas.drawPath(envelope, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = envelopeGradient
            style = Paint.Style.FILL
            maskFilter = BlurMaskFilter(2.5f * pixelScale * windScale, BlurMaskFilter.Blur.NORMAL)
        })
        val broadGradient = LinearGradient(
            bounds.left,
            0f,
            bounds.right,
            0f,
            strength.map { withAlpha(palette.wind, ((.006f + it.pow(1.35f) * .09f) * 255).toInt()) }.toIntArray(),
            gradientPositions,
            Shader.TileMode.CLAMP,
        )
        lanes.forEachIndexed { laneIndex, _ ->
            val path = Path().apply {
                moveTo(bounds.left, lineY(0f, laneIndex))
                val samples = (points.size - 1) * 8
                for (sampleIndex in 1..samples) {
                    val position = sampleIndex / 8f
                    lineTo(lineX(position), lineY(position, laneIndex))
                }
            }
            canvas.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = broadGradient
                style = Paint.Style.STROKE
                strokeWidth = 5f * laneWeights[laneIndex] * pixelScale * windScale
                strokeCap = Paint.Cap.ROUND
                maskFilter = BlurMaskFilter(5f * pixelScale * windScale, BlurMaskFilter.Blur.NORMAL)
            })
            for (index in 0 until points.lastIndex) {
                val averageStrength = (strength[index] + strength[index + 1]) / 2f
                val segment = Path().apply {
                    moveTo(lineX(index.toFloat()), lineY(index.toFloat(), laneIndex))
                    for (step in 1..8) {
                        val position = index + step / 8f
                        lineTo(lineX(position), lineY(position, laneIndex))
                    }
                }
                val opacity = (.001f + averageStrength.pow(1.22f) * .92f) * (.65f + laneWeights[laneIndex] * .35f)
                canvas.drawPath(segment, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = withAlpha(palette.wind, (opacity * 255).toInt())
                    style = Paint.Style.STROKE
                    strokeWidth = (.35f + averageStrength * 1.85f) * (.82f + laneWeights[laneIndex] * .18f) * pixelScale * windScale
                    strokeCap = Paint.Cap.ROUND
                })
            }
        }
        var tornadoStart: Int? = null
        points.forEachIndexed { index, point ->
            if (point.tornado && tornadoStart == null) tornadoStart = index
            val closes = tornadoStart != null && (!point.tornado || index == points.lastIndex)
            if (closes) {
                val start = tornadoStart
                val end = if (point.tornado) index else index - 1
                val centerX = bounds.left + ((start + end + 1) / 2f) * cell
                val funnelWidth = max(18f * pixelScale, min(34f * pixelScale, (end - start + 1) * cell * 1.2f))
                drawTornadoFunnel(canvas, centerX, bounds, funnelWidth, palette.wind, pixelScale)
                tornadoStart = null
            }
        }
    }

    private fun drawTornadoFunnel(canvas: Canvas, centerX: Float, bounds: RectF, width: Float, color: Int, pixelScale: Float) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            style = Paint.Style.STROKE
            strokeWidth = 1.5f * pixelScale
            strokeCap = Paint.Cap.ROUND
        }
        val top = bounds.top + bounds.height() * .16f
        val height = bounds.height() * .68f
        repeat(5) { index ->
            val progress = index / 4f
            val y = top + progress * height
            val half = width * (1f - progress * .78f) / 2f
            canvas.drawArc(centerX - half, y - 2f * pixelScale, centerX + half, y + 2f * pixelScale, if (index % 2 == 0) 195f else 15f, 300f, false, paint)
        }
    }

    private fun drawDaySeparators(canvas: Canvas, bounds: RectF, points: List<HourlyWeather>, palette: ForecastPalette, pixelScale: Float) {
        val cell = bounds.width() / points.size
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = palette.separator; strokeWidth = 1.25f * pixelScale }
        points.forEachIndexed { index, point ->
            if (index > 0 && point.timestamp.take(10) != points[index - 1].timestamp.take(10)) {
                val x = bounds.left + index * cell
                canvas.drawLine(x, bounds.top, x, bounds.bottom, paint)
            }
        }
    }

    private fun drawHistoryOverlay(canvas: Canvas, bounds: RectF, points: List<HourlyWeather>, currentTimestamp: String, historyLabel: String, pixelScale: Float, palette: ForecastPalette) {
        val currentIndex = points.indexOfLast { it.timestamp.take(13) <= currentTimestamp.take(13) }
        if (currentIndex < 0) return
        val cell = bounds.width() / points.size
        val markerX = if (points.last().timestamp.take(13) <= currentTimestamp.take(13)) bounds.right else bounds.left + currentIndex * cell
        canvas.drawRect(bounds.left, bounds.top, markerX, bounds.bottom, Paint().apply { color = Color.argb(32, 244, 123, 50) })
        canvas.drawLine(bounds.left, bounds.top + 1.5f * pixelScale, markerX, bounds.top + 1.5f * pixelScale, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(165, 244, 123, 50)
            strokeWidth = 2f * pixelScale
        })
        canvas.drawLine(markerX, bounds.top, markerX, bounds.bottom, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.separator
            strokeWidth = 1.25f * pixelScale
        })
        if (historyLabel.isNotBlank()) {
            canvas.drawText(historyLabel.uppercase(), markerX - 5f * pixelScale, bounds.top + 13f * pixelScale, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(244, 123, 50)
                textAlign = Paint.Align.RIGHT
                textSize = 8f * pixelScale
                typeface = Typeface.create("monospace", Typeface.BOLD)
            })
        }
    }

    private fun drawDrop(canvas: Canvas, x: Float, y: Float, size: Float, alpha: Float, palette: ForecastPalette) {
        val path = Path().apply { moveTo(x, y - size); cubicTo(x - size * .65f, y - size * .15f, x - size * .55f, y + size * .55f, x, y + size * .65f); cubicTo(x + size * .55f, y + size * .55f, x + size * .65f, y - size * .15f, x, y - size); close() }
        canvas.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(palette.rain, (alpha * 255).toInt()) })
    }

    private fun drawSnow(canvas: Canvas, x: Float, y: Float, size: Float, alpha: Float, palette: ForecastPalette) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = withAlpha(palette.snow, (alpha * 255).toInt())
            strokeWidth = size * .25f
            strokeCap = Paint.Cap.ROUND
        }
        repeat(3) { arm ->
            val angle = (arm * PI / 3).toFloat()
            val dx = cos(angle) * size
            val dy = sin(angle) * size
            canvas.drawLine(x - dx, y - dy, x + dx, y + dy, paint)
        }
    }

    private fun drawHail(canvas: Canvas, x: Float, y: Float, size: Float, alpha: Float, palette: ForecastPalette) {
        val path = Path().apply { moveTo(x, y - size * 1.35f); lineTo(x + size * .78f, y); lineTo(x, y + size * 1.35f); lineTo(x - size * .78f, y); close() }
        canvas.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(palette.snow, (alpha * 255).toInt()) })
    }

    private fun drawLightning(canvas: Canvas, x: Float, y: Float, scale: Float) {
        val path = Path().apply { moveTo(x + 2f * scale, y - 9f * scale); lineTo(x - 4f * scale, y + scale); lineTo(x, y + scale); lineTo(x - 2f * scale, y + 10f * scale); lineTo(x + 6f * scale, y - 2f * scale); lineTo(x + 2f * scale, y - 2f * scale); close() }
        canvas.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(126, 82, 0)
            style = Paint.Style.STROKE
            strokeWidth = 1.25f * scale
            strokeJoin = Paint.Join.ROUND
        })
        canvas.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(255, 220, 68); style = Paint.Style.FILL })
    }

    private fun sunlightEdge(point: HourlyWeather, daylight: Map<String, Pair<LocalDateTime?, LocalDateTime?>>): Float {
        val time = parseDateTime(point.timestamp) ?: return 1f
        val sun = daylight[point.timestamp.take(10)] ?: return 1f
        val sunrise = sun.first ?: return 1f; val sunset = sun.second ?: return 1f
        if (time <= sunrise || time >= sunset) return 0f
        val fromRise = java.time.Duration.between(sunrise, time).toMinutes() / 60f
        val toSet = java.time.Duration.between(time, sunset).toMinutes() / 60f
        return min(1f, min(fromRise, toSet)).coerceAtLeast(0f)
    }

    private fun smooth(values: List<Float>): List<Float> = values.mapIndexed { index, value ->
        val previous = values.getOrNull(index - 1) ?: value; val next = values.getOrNull(index + 1) ?: value
        (previous + value * 2f + next) / 4f
    }

    private fun parseDateTime(value: String?): LocalDateTime? = runCatching { LocalDateTime.parse(value) }.getOrNull()
    private fun interpolatedValue(values: List<Double?>, position: Float): Double? {
        if (values.isEmpty()) return null
        val clamped = position.coerceIn(0f, values.lastIndex.toFloat())
        val leftIndex = clamped.toInt().coerceIn(values.indices)
        val rightIndex = (leftIndex + 1).coerceAtMost(values.lastIndex)
        val fraction = clamped - leftIndex
        val left = values[leftIndex]
        val right = values[rightIndex]
        return when {
            left != null && right != null -> left + (right - left) * fraction
            left != null -> left * (1f - fraction)
            right != null -> right * fraction
            else -> null
        }
    }
    private fun shortTemperature(value: Double?, unit: String): String = value?.let { "${(if (unit == "F") it * 9 / 5 + 32 else it).toInt()}°" } ?: "-"
    private fun withAlpha(color: Int, alpha: Int) = Color.argb(alpha.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))
    private fun blendColor(start: Int, end: Int, progress: Float): Int {
        val amount = progress.coerceIn(0f, 1f)
        return Color.rgb(
            (Color.red(start) + (Color.red(end) - Color.red(start)) * amount).toInt(),
            (Color.green(start) + (Color.green(end) - Color.green(start)) * amount).toInt(),
            (Color.blue(start) + (Color.blue(end) - Color.blue(start)) * amount).toInt(),
        )
    }

    fun temperatureColor(value: Double?, thresholds: TemperatureThresholds = TemperatureThresholds()): Int {
        if (value == null) return Color.rgb(141, 152, 170)
        val stops = listOf(
            -40.0 to Color.WHITE, thresholds.deepFrost.toDouble() - .001 to Color.WHITE,
            thresholds.deepFrost.toDouble() to Color.rgb(127, 137, 150), -.001 to Color.rgb(127, 137, 150),
            0.0 to Color.rgb(35, 88, 199), thresholds.mild.toDouble() - .001 to Color.rgb(59, 158, 229),
            thresholds.mild.toDouble() to Color.rgb(69, 207, 136), thresholds.warm.toDouble() - .001 to Color.rgb(69, 207, 136),
            thresholds.warm.toDouble() to Color.rgb(242, 142, 62), thresholds.hot.toDouble() - .001 to Color.rgb(242, 142, 62),
            thresholds.hot.toDouble() to Color.rgb(255, 38, 63), 50.0 to Color.rgb(255, 38, 63),
        )
        if (value <= stops.first().first) return stops.first().second
        if (value >= stops.last().first) return stops.last().second
        val upper = stops.indexOfFirst { it.first >= value }
        val lowerStop = stops[upper - 1]; val upperStop = stops[upper]
        val progress = ((value - lowerStop.first) / (upperStop.first - lowerStop.first)).toFloat().coerceIn(0f, 1f)
        return Color.rgb(
            (Color.red(lowerStop.second) + (Color.red(upperStop.second) - Color.red(lowerStop.second)) * progress).toInt(),
            (Color.green(lowerStop.second) + (Color.green(upperStop.second) - Color.green(lowerStop.second)) * progress).toInt(),
            (Color.blue(lowerStop.second) + (Color.blue(upperStop.second) - Color.blue(lowerStop.second)) * progress).toInt(),
        )
    }
}
