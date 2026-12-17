package eu.vespy.weather.data

import java.time.Duration
import java.time.LocalDateTime
import kotlin.math.floor

internal data class HourlyPlotColumn(val start: Float, val center: Float)

internal class TemperatureTimeline(
    val hourly: List<HourlyWeather>,
    groups: List<HourlyWeather>,
    days: List<DailyWeather>,
    labelsPerPeriod: Int,
    labelEveryColumn: Boolean = false,
) {
    val columns = groups.flatMapIndexed { column, group ->
        List(group.groupHours) { hour ->
            HourlyPlotColumn(column + hour.toFloat() / group.groupHours, column + (hour + .5f) / group.groupHours)
        }
    }
    val labelIndices = temperatureLabelIndices(hourly, days, labelsPerPeriod).let { preferred ->
        if (!labelEveryColumn) preferred else {
            val extrema = preferred.toSet()
            var start = 0
            groups.mapNotNull { group ->
                val indices = start until (start + group.groupHours)
                start += group.groupHours
                indices.firstOrNull { it in extrema }
                    ?: indices.firstOrNull { hourly[it].temperature?.isFinite() == true }
            }
        }
    }

    fun pointAt(column: Float): HourlyWeather? =
        hourly.getOrNull(columns.indexOfLast { it.start <= column })
}

private data class DaylightTransition(val time: LocalDateTime, val daylight: Boolean)

private fun localTime(value: String?): LocalDateTime? =
    value?.let { runCatching { LocalDateTime.parse(it) }.getOrNull() }

private fun temperatureLabelIndices(hourly: List<HourlyWeather>, days: List<DailyWeather>, labelsPerPeriod: Int): List<Int> {
    if (hourly.isEmpty() || labelsPerPeriod < 1) return emptyList()
    val first = localTime(hourly.first().timestamp)?.toLocalDate() ?: return emptyList()
    val last = localTime(hourly.last().timestamp)?.toLocalDate() ?: return emptyList()
    val daily = days.associateBy { it.date }
    val transitions = generateSequence(first.minusDays(1)) { it.plusDays(1) }
        .takeWhile { it <= last.plusDays(1) }
        .flatMap { date ->
            val day = daily[date.toString()]
            sequenceOf(
                DaylightTransition(localTime(day?.sunrise) ?: date.atTime(7, 0), daylight = true),
                DaylightTransition(localTime(day?.sunset) ?: date.atTime(19, 0), daylight = false),
            )
        }
        .sortedBy { it.time }
        .toList()
    val selected = mutableMapOf<Int, Int>()
    var period = 0
    hourly.forEachIndexed { index, point ->
        val value = point.temperature?.takeIf { it.isFinite() } ?: return@forEachIndexed
        val time = localTime(point.timestamp) ?: return@forEachIndexed
        while (period + 1 < transitions.size && time >= transitions[period + 1].time) period++
        val start = transitions[period]
        val end = transitions.getOrNull(period + 1) ?: return@forEachIndexed
        if (time < start.time) return@forEachIndexed
        val elapsed = Duration.between(start.time, time).seconds.toDouble()
        val span = Duration.between(start.time, end.time).seconds
        val part = floor(elapsed / span * labelsPerPeriod).toInt()
        val key = period * labelsPerPeriod + part
        val previous = selected[key]?.let { hourly[it].temperature }
        if (previous == null || (if (start.daylight) value > previous else value < previous)) {
            selected[key] = index
        }
    }
    return selected.values.toList()
}
