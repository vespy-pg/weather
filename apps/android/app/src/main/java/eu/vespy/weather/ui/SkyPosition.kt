package eu.vespy.weather.ui

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

private const val Radians = PI / 180
internal const val MoonHorizon = -.8
internal const val SkyDateLimit = 100L

internal data class SunWindow(val rise: Int, val set: Int, val estimated: Boolean = true) {
    val length: Int get() = set - rise

    fun daylightSpans(): List<Pair<Int, Int>> = when {
        length == 0 -> emptyList()
        set <= 1440 -> listOf(rise to set)
        else -> listOf(0 to set - 1440, rise to 1440)
    }
}

internal fun estimatedSunWindow(date: LocalDate, latitude: Double, longitude: Double, zone: ZoneId): SunWindow {
    // NOAA General Solar Position Calculations, evaluated at noon.
    val gamma = 2 * PI * (date.dayOfYear - 1) / date.lengthOfYear()
    val equation = 229.18 * (.000075 + .001868 * cos(gamma) - .032077 * sin(gamma) -
        .014615 * cos(2 * gamma) - .040849 * sin(2 * gamma))
    val declination = .006918 - .399912 * cos(gamma) + .070257 * sin(gamma) -
        .006758 * cos(2 * gamma) + .000907 * sin(2 * gamma) -
        .002697 * cos(3 * gamma) + .00148 * sin(3 * gamma)
    val phi = latitude.coerceIn(-89.999, 89.999) * Radians
    val cosine = (sin(-.833 * Radians) - sin(phi) * sin(declination)) / (cos(phi) * cos(declination))
    if (cosine <= -1) return SunWindow(0, 1440)
    if (cosine >= 1) return SunWindow(720, 720)

    val midnight = date.atStartOfDay().toInstant(ZoneOffset.UTC)
    val noonUtc = 720 - 4 * longitude - equation
    fun localAt(utcMinute: Double) = midnight.plusSeconds(utcMinute.roundToInt() * 60L).atZone(zone)
    val correction = (date.toEpochDay() - localAt(noonUtc).toLocalDate().toEpochDay()) * 1440
    val halfDay = acos(cosine) / Radians * 4
    fun clockAt(utcMinute: Double): Int = localAt(utcMinute + correction).let { it.hour * 60 + it.minute }
    val rise = clockAt(noonUtc - halfDay)
    val set = clockAt(noonUtc + halfDay)
    return SunWindow(rise, if (set < rise) set + 1440 else set)
}

private val lunarEpoch = Instant.parse("2000-01-01T12:00:00Z")

private data class LunarOrbit(
    val days: Double,
    val longitude: Double,
    val latitude: Double,
    val distance: Double,
    val phase: Double,
)

internal data class MoonPosition(val minute: Int, val altitude: Double, val azimuth: Double, val phase: Double)
internal data class MoonDay(
    val samples: List<MoonPosition>,
    val rise: MoonPosition?,
    val set: MoonPosition?,
    val highest: MoonPosition?,
    val phase: Double,
)

private fun sinDegrees(value: Double) = sin(value * Radians)
private fun cosDegrees(value: Double) = cos(value * Radians)
private fun wrapDegrees(value: Double) = (value % 360 + 360) % 360

private fun lunarOrbit(time: Instant): LunarOrbit {
    // Largest periodic terms of the low-precision lunar orbit (Meeus, Astronomical Algorithms).
    val days = (time.toEpochMilli() - lunarEpoch.toEpochMilli()) / 86_400_000.0
    val meanLongitude = 218.316 + 13.176396 * days
    val anomaly = 134.963 + 13.064993 * days
    val elongation = 297.850 + 12.190749 * days
    val latitudeArgument = 93.272 + 13.229350 * days
    val solarAnomaly = 357.529 + .98560028 * days
    val longitude = meanLongitude + 6.289 * sinDegrees(anomaly) + 1.274 * sinDegrees(2 * elongation - anomaly) +
        .658 * sinDegrees(2 * elongation) + .214 * sinDegrees(2 * anomaly) -
        .186 * sinDegrees(solarAnomaly) - .114 * sinDegrees(2 * latitudeArgument)
    val latitude = 5.128 * sinDegrees(latitudeArgument) +
        .280 * sinDegrees(anomaly + latitudeArgument) + .277 * sinDegrees(anomaly - latitudeArgument) +
        .173 * sinDegrees(2 * elongation - latitudeArgument) +
        .055 * sinDegrees(2 * elongation + latitudeArgument - anomaly) +
        .046 * sinDegrees(2 * elongation - latitudeArgument - anomaly)
    val distance = 385001 - 20905 * cosDegrees(anomaly) - 3699 * cosDegrees(2 * elongation - anomaly) -
        2956 * cosDegrees(2 * elongation) - 570 * cosDegrees(2 * anomaly)
    val solarLongitude = 280.459 + .98564736 * days + 1.915 * sinDegrees(solarAnomaly) + .020 * sinDegrees(2 * solarAnomaly)
    return LunarOrbit(days, longitude, latitude, distance, wrapDegrees(longitude - solarLongitude) / 360)
}

internal fun moonPhase(date: LocalDate): Double = lunarOrbit(date.atTime(12, 0).toInstant(ZoneOffset.UTC)).phase

internal fun moonPosition(minute: Int, time: Instant, latitude: Double, longitude: Double): MoonPosition {
    val orbit = lunarOrbit(time)
    val x = cosDegrees(orbit.longitude) * cosDegrees(orbit.latitude)
    val eclipticY = sinDegrees(orbit.longitude) * cosDegrees(orbit.latitude)
    val eclipticZ = sinDegrees(orbit.latitude)
    val obliquity = 23.4393 - .00000036 * orbit.days
    val y = eclipticY * cosDegrees(obliquity) - eclipticZ * sinDegrees(obliquity)
    val z = eclipticY * sinDegrees(obliquity) + eclipticZ * cosDegrees(obliquity)
    val sidereal = 280.46061837 + 360.98564736629 * orbit.days + longitude
    val meridian = x * cosDegrees(sidereal) + y * sinDegrees(sidereal)
    val east = y * cosDegrees(sidereal) - x * sinDegrees(sidereal)
    val north = z * cosDegrees(latitude) - meridian * sinDegrees(latitude)
    val up = z * sinDegrees(latitude) + meridian * cosDegrees(latitude) - 6378 / orbit.distance
    return MoonPosition(minute, atan2(up, hypot(north, east)) / Radians, wrapDegrees(atan2(east, north) / Radians), orbit.phase)
}

internal fun moonDay(date: LocalDate, latitude: Double, longitude: Double, zone: ZoneId): MoonDay {
    fun at(minute: Int): MoonPosition? {
        val wallTime = date.atStartOfDay().plusMinutes(minute.toLong())
        val offset = zone.rules.getValidOffsets(wallTime).firstOrNull() ?: return null
        return moonPosition(minute, wallTime.toInstant(offset), latitude, longitude)
    }
    val samples = mutableListOf<MoonPosition>()
    var rise: MoonPosition? = null
    var set: MoonPosition? = null
    for (minute in 0..1440 step 10) {
        val sample = at(minute) ?: continue
        val previous = samples.lastOrNull()
        if (previous != null && (previous.altitude < MoonHorizon) != (sample.altitude < MoonHorizon)) {
            val part = (previous.altitude - MoonHorizon) / (previous.altitude - sample.altitude)
            val crossingMinute = (previous.minute + (minute - previous.minute) * part).roundToInt()
            val crossing = (at(crossingMinute) ?: sample).copy(altitude = MoonHorizon)
            samples += crossing
            if (crossing.minute < 1440) {
                if (sample.altitude >= MoonHorizon) rise = crossing else set = crossing
            }
        }
        samples += sample
    }
    val peak = samples.filter { it.minute < 1440 && it.altitude >= MoonHorizon }.maxByOrNull { it.altitude }
    val highest = peak?.let { sample ->
        ((sample.minute - 9).coerceAtLeast(0)..(sample.minute + 9).coerceAtMost(1439))
            .mapNotNull(::at).maxByOrNull { it.altitude } ?: sample
    }
    return MoonDay(samples, rise, set, highest, at(720)?.phase ?: moonPhase(date))
}

internal fun sunPeakFractions(latitude: Double, current: Double, shortest: Double, longest: Double): List<Float> {
    val absoluteLatitude = abs(latitude).coerceAtMost(90.0)
    val shortestAltitude = (90 - absoluteLatitude - 23.44).coerceAtLeast(0.0)
    val longestAltitude = 90 - abs(absoluteLatitude - 23.44)
    val shortestPeak = .88 * shortestAltitude / longestAltitude
    val season = ((current - shortest) / (longest - shortest).coerceAtLeast(60.0)).coerceIn(0.0, 1.0)
    return listOf(shortestPeak.toFloat(), (shortestPeak + (.88 - shortestPeak) * season).toFloat(), .88f)
}
