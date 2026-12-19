package eu.vespy.weather.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WeatherModelsTest {
    private fun point(timestamp: String, temperature: Double, precipitation: Double = 0.0) = HourlyWeather(
        timestamp = timestamp,
        temperature = temperature,
        apparentTemperature = temperature - 1,
        precipitationProbability = temperature,
        precipitation = precipitation,
        rain = precipitation,
        snowfall = 0.0,
        weatherCode = 3,
        cloudCover = temperature,
        windSpeed = temperature,
        windDirection = 90.0,
        windGusts = temperature + 2,
    )

    private fun forecast(points: List<HourlyWeather>) = WeatherForecast(
        location = WeatherLocation("Test", "Test", 0.0, 0.0, "UTC"),
        current = CurrentWeather(points.first().timestamp, points.first().temperature, points.first().apparentTemperature, 0.0, points.first().windSpeed),
        hourly = points,
        daily = emptyList(),
    )

    @Test
    fun precipitationIconsRequireAPositiveAmountAndKnownType() {
        val dry = point("2026-11-27T06:00", -4.9).copy(precipitationProbability = 44.0)
        assertTrue(dry.precipitationMarkers().isEmpty())
        assertTrue(dry.copy(weatherCode = 71, snowfall = 0.4).precipitationMarkers().isEmpty())
        assertTrue(dry.copy(weatherCode = 61, precipitation = null).precipitationMarkers().isEmpty())

        val wet = dry.copy(precipitation = 0.2, precipitationProbability = 0.0)
        assertTrue(wet.precipitationMarkers().isEmpty())
        assertEquals(PrecipitationType.RAIN, wet.copy(weatherCode = 61).precipitationMarkers().single().type)
        assertEquals(PrecipitationType.RAIN, wet.copy(rain = 0.2).precipitationMarkers().single().type)
        assertEquals(PrecipitationType.SNOW, wet.copy(snowfall = 0.4).precipitationMarkers().single().type)
        assertEquals(PrecipitationType.HAIL, wet.copy(weatherCode = 96).precipitationMarkers().single().type)
    }

    @Test
    fun snowMarkerUsesLiquidEquivalentInsteadOfSnowDepth() {
        val snow = point("2026-11-27T06:00", -4.9, precipitation = 0.7)
            .copy(weatherCode = 71, rain = 0.0, snowfall = 0.5)
        val light = snow.precipitationMarkers().single()

        assertEquals(0.7, light.millimeters, 0.0)
        assertTrue(light.size < 3f)
        assertEquals(light, snow.copy(snowfall = 5.0, precipitationProbability = 100.0).precipitationMarkers().single())
        assertTrue(snow.copy(precipitation = 4.0).precipitationMarkers().single().size > light.size)
    }

    @Test
    fun mixedPrecipitationShowsBothComponentsAndHailTakesPriority() {
        val mixed = point("2026-11-27T06:00", 0.0, precipitation = 0.75)
            .copy(weatherCode = 61, rain = 0.25, snowfall = 0.35)
        assertEquals(
            listOf(PrecipitationMarker(PrecipitationType.RAIN, 0.25), PrecipitationMarker(PrecipitationType.SNOW, 0.5)),
            mixed.precipitationMarkers(),
        )
        assertEquals(PrecipitationType.HAIL, mixed.copy(weatherCode = 96).precipitationMarkers().single().type)
    }

    private fun summaryPoints(transform: (Int, HourlyWeather) -> HourlyWeather = { _, value -> value }): List<HourlyWeather> =
        (0 until 72).map { hour ->
            point("2026-09-${(18 + hour / 24).toString().padStart(2, '0')}T${(hour % 24).toString().padStart(2, '0')}:00", 15.0)
                .copy(weatherCode = 2, windSpeed = 8.0, windGusts = 14.0)
                .let { transform(hour, it) }
        }

    @Test
    fun intervalSelectionKeepsExactSourceValues() {
        val points = (0..6).map { index ->
            HourlyWeather(
                timestamp = "2026-09-13T${index.toString().padStart(2, '0')}:00",
                temperature = index.toDouble(),
                apparentTemperature = index.toDouble(),
                precipitationProbability = null,
                precipitation = null,
                rain = null,
                snowfall = null,
                weatherCode = null,
                cloudCover = null,
                windSpeed = null,
                windGusts = null,
            )
        }

        assertEquals(listOf(0.0, 3.0, 6.0), points.atExactInterval(3).map { it.temperature })
    }

    @Test
    fun widgetForecastAdaptsGranularityToRangeAndWidth() {
        val points = (0 until 120).map { index ->
            point("2026-09-${(16 + index / 24).toString().padStart(2, '0')}T${(index % 24).toString().padStart(2, '0')}:00", index.toDouble())
        }

        assertEquals(6, points.forWidgetForecast(hours = 6, columns = 2).size)
        assertEquals(8, points.forWidgetForecast(hours = 24, columns = 2).size)
        assertEquals(15, points.forWidgetForecast(hours = 120, columns = 4).size)
        assertEquals(listOf(1.5, 5.5, 9.5, 13.5, 17.5, 21.5), points.forWidgetForecast(hours = 24, columns = 1).map { it.temperature })
    }

    @Test
    fun groupingMatchesWebGranularityAndAggregatesValues() {
        val points = listOf(
            point("2026-09-16T00:00", 10.0, 0.2).copy(relativeHumidity = 40.0, surfacePressure = 1000.0, uvIndex = 0.0, pollen = PollenForecast(0.0, 0.0, 2.0, 0.0, 0.0, 0.0), airQuality = AirQualityForecast(20.0, 4.0, 8.0, 10.0, 40.0, 1.0, 180.0)),
            point("2026-09-16T01:00", 12.0, 0.3).copy(relativeHumidity = 60.0, surfacePressure = 1002.0, uvIndex = 2.0, pollen = PollenForecast(0.0, 0.0, 6.0, 0.0, 0.0, 0.0), airQuality = AirQualityForecast(40.0, 8.0, 12.0, 14.0, 60.0, 3.0, 220.0)),
            point("2026-09-16T02:00", 14.0, 0.0),
            point("2026-09-16T03:00", 16.0, 0.5),
            point("2026-09-16T04:00", 20.0, 1.0),
        )

        val grouped = points.groupByHours(4)

        assertEquals(2, grouped.size)
        assertEquals(13.0, grouped[0].temperature!!, 0.001)
        assertEquals(1.0, grouped[0].precipitation!!, 0.001)
        assertEquals(50.0, grouped[0].relativeHumidity!!, 0.001)
        assertEquals(1001.0, grouped[0].surfacePressure!!, 0.001)
        assertEquals(1.0, grouped[0].uvIndex!!, 0.001)
        assertEquals(4.0, grouped[0].pollen!!.grass!!, 0.001)
        assertEquals(30.0, grouped[0].airQuality!!.europeanAqi!!, 0.001)
        assertEquals("2026-09-16T04:00", grouped[1].timestamp)
    }

    @Test
    fun temperatureTimelineKeepsEachHourInsideItsGroupedColumn() {
        val hourly = listOf("22", "23", "00", "01", "02", "03").mapIndexed { index, hour ->
            val date = if (index < 2) "2026-09-12" else "2026-09-13"
            point("${date}T${hour}:00", index.toDouble())
        }
        val grouped = hourly.groupByHours(3)
        val timeline = TemperatureTimeline(hourly, grouped, emptyList(), 1)

        assertEquals(listOf(2, 3, 1), grouped.map { it.groupHours })
        assertEquals(listOf(.25f, .75f, 1 + 1 / 6f, 1.5f, 1 + 5 / 6f, 2.5f), timeline.columns.map { it.center })
        assertEquals(hourly[2], timeline.pointAt(1.01f))
        assertEquals(hourly[4], timeline.pointAt(1.99f))
        assertEquals(hourly[5], timeline.pointAt(2f))
    }

    @Test
    fun temperatureLabelsUseDaytimeMaximaAndNighttimeMinimaAcrossMidnight() {
        val hourly = listOf(
            "12T19:00" to 8.0, "12T21:00" to 9.0, "12T23:00" to 12.0,
            "13T01:00" to 2.0, "13T04:00" to 1.0, "13T06:00" to 3.0,
            "13T07:00" to 4.0, "13T09:00" to 7.0, "13T11:00" to 9.0,
            "13T14:00" to 8.0, "13T16:00" to 7.0, "13T18:00" to 6.0,
            "13T19:00" to 10.0,
        ).map { (timestamp, temperature) -> point("2026-09-$timestamp", temperature) }
        val days = listOf("2026-09-12", "2026-09-13").map { date ->
            DailyWeather(date, "${date}T06:30", "${date}T18:30")
        }
        val grouped = hourly.groupByHours(6)

        assertEquals(listOf(4, 8, 12), TemperatureTimeline(hourly, grouped, days, 1).labelIndices)
        assertEquals(listOf(0, 4, 8, 9, 12), TemperatureTimeline(hourly, grouped, days, 2).labelIndices)
        assertEquals(listOf(0, 3, 4, 7, 8, 10, 12), TemperatureTimeline(hourly, grouped, days, 3).labelIndices)
        assertEquals(hourly.indices.toList(), TemperatureTimeline(hourly, hourly, days, 3, labelEveryColumn = true).labelIndices)
        val groupedHeaders = TemperatureTimeline(hourly, grouped, days, 1, labelEveryColumn = true)
        assertEquals(listOf(0, 3, 5, 9, 11), groupedHeaders.headerSampleIndices)
        assertEquals(groupedHeaders.headerSampleIndices, groupedHeaders.labelIndices)
    }

    @Test
    fun groupedTemperatureHeadersUseTheFirstAvailableReadingInEachColumn() {
        val hourly = listOf(null, 3.0, null, null, -12.0, -4.0).mapIndexed { index, value ->
            point("2026-09-13T0${index}:00", value ?: 0.0).copy(temperature = value)
        }
        val timeline = TemperatureTimeline(hourly, hourly.groupByHours(2), emptyList(), 3, labelEveryColumn = true)

        assertEquals(listOf(1, 2, 4), timeline.headerSampleIndices)
        assertEquals(listOf(1, 4), timeline.labelIndices)
    }

    @Test
    fun timelineWindowKeepsHistoryAndFullFutureHorizon() {
        val points = (0 until 12 * 24).map { hour ->
            point("2026-09-${(10 + hour / 24).toString().padStart(2, '0')}T${(hour % 24).toString().padStart(2, '0')}:00", hour.toDouble())
        }
        val currentTimestamp = points[3 * 24 + 8].timestamp

        val window = points.timelineWindow(currentTimestamp, futureDays = 5, historyDays = 3)

        assertEquals(3 * 24 + 5 * 24 + 16, window.size)
        assertEquals(points[8].timestamp, window.first().timestamp)
        assertEquals("2026-09-18T23:00", window.last().timestamp)
        assertEquals(3 * 24, window.currentIndex(currentTimestamp))
    }

    @Test
    fun nextDaysSummaryDetectsTemperatureTrends() {
        val warming = summaryPoints { hour, value -> value.copy(temperature = 8.0 + hour / 8.0) }
        val cooling = summaryPoints { hour, value -> value.copy(temperature = 20.0 - hour / 8.0) }

        assertEquals(ForecastSummary.WARMING, forecast(warming).nextDaysSummary())
        assertEquals(ForecastSummary.COOLING, forecast(cooling).nextDaysSummary())
    }

    @Test
    fun nextDaysSummaryPrioritizesSignificantWeather() {
        val windy = summaryPoints { hour, value -> if (hour == 36) value.copy(windSpeed = 40.0) else value }
        val stormy = summaryPoints { hour, value -> if (hour == 36) value.copy(weatherCode = 95, windSpeed = 40.0) else value }

        assertEquals(ForecastSummary.WINDY, forecast(windy).nextDaysSummary())
        assertEquals(ForecastSummary.THUNDERSTORMS, forecast(stormy).nextDaysSummary())
        assertEquals(ForecastSummary.STABLE, forecast(summaryPoints()).nextDaysSummary())
    }

    @Test
    fun nextDaysSummariesDescribeEasingWindAndLaterRain() {
        val points = summaryPoints { hour, value -> value.copy(
            windSpeed = if (hour < 24) 32.0 else 12.0,
            windGusts = if (hour < 24) 48.0 else 22.0,
            weatherCode = if (hour >= 36) 61 else 2,
            rain = if (hour >= 36) .4 else 0.0,
            precipitation = if (hour >= 36) .4 else 0.0,
        ) }

        assertEquals(
            listOf(ForecastSummary.WIND_EASING, ForecastSummary.RAIN),
            forecast(points).nextDaysSummaries(),
        )
    }

    @Test
    fun nextDaysSummariesPrioritizeFreezingPrecipitation() {
        val points = summaryPoints { hour, value -> when (hour) {
            12 -> value.copy(weatherCode = 67)
            30 -> value.copy(weatherCode = 95)
            else -> value
        } }

        assertEquals(
            listOf(ForecastSummary.FREEZING_PRECIPITATION, ForecastSummary.THUNDERSTORMS),
            forecast(points).nextDaysSummaries(),
        )
    }

    @Test
    fun dismissedWarningsAreScopedToTheirLocation() {
        val location = WeatherLocation("Test", "Test", 50.1, 19.2, "Europe/Warsaw")
        val otherLocation = location.copy(name = "Other", latitude = 50.2)
        val alert = WeatherAlert(
            id = "warning-1",
            event = "Wind",
            headline = "Strong wind",
            description = null,
            instruction = null,
            area = null,
            severity = "severe",
            onset = null,
            expires = null,
            source = "Test",
            sourceUrl = "https://example.com",
        )
        val source = forecast(summaryPoints()).copy(location = location, alerts = listOf(alert))
        val other = source.copy(location = otherLocation)
        val dismissed = setOf(location.alertDismissalKey(alert.id))

        assertEquals(emptyList<WeatherAlert>(), source.visibleAlerts(location, dismissed))
        assertEquals(listOf(alert), other.visibleAlerts(otherLocation, dismissed))
    }

    @Test
    fun dismissedImgwWarningMatchesChangingAreaSuffix() {
        val location = WeatherLocation("Test", "Test", 50.1, 19.2, "Europe/Warsaw")
        val alert = WeatherAlert(
            id = "2.49.0.0.616.0.PL.Sk20260920101303513.PL2464",
            event = "Wind",
            headline = "Strong wind",
            description = null,
            instruction = null,
            area = null,
            severity = "severe",
            onset = null,
            expires = null,
            source = "IMGW",
            sourceUrl = "https://example.com",
        )
        val source = forecast(summaryPoints()).copy(location = location, alerts = listOf(alert))
        val legacyDismissal = setOf(
            "${location.latitude},${location.longitude}|2.49.0.0.616.0.PL.Sk20260920101303513.PL2404",
        )

        assertEquals(emptyList<WeatherAlert>(), source.visibleAlerts(location, legacyDismissal))
    }
}
