package eu.vespy.weather.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs

class WeatherScreenTest {
    @Test
    fun `sunlight chart fills the available range near the equator`() {
        val rows = listOf(
            Triple("shortest", 361, 1079),
            Triple("selected", 360, 1080),
            Triple("longest", 359, 1081),
        )

        assertEquals(359..1081, sunlightDomain(rows))
    }

    @Test
    fun `sunlight chart supports a complete polar-day range`() {
        val rows = listOf(
            Triple("shortest", 720, 720),
            Triple("selected", 60, 1380),
            Triple("longest", 0, 1440),
        )

        assertEquals(0..1440, sunlightDomain(rows))
    }

    @Test
    fun `sunlight chart keeps a safe domain when all events coincide`() {
        val rows = List(3) { Triple("collapsed", 720, 720) }

        assertEquals(690..750, sunlightDomain(rows))
    }

    @Test
    fun `estimates solar events in the forecast location without weather data`() {
        val zone = ZoneId.of("Europe/Warsaw")
        val winter = estimatedSunWindow(LocalDate.of(2026, 12, 21), 52.23, 21.01, zone)
        val summer = estimatedSunWindow(LocalDate.of(2026, 6, 21), 52.23, 21.01, zone)
        assertTrue(abs(winter.rise - 464) <= 5 && abs(winter.set - 926) <= 5)
        assertTrue(abs(summer.rise - 254) <= 5 && abs(summer.set - 1261) <= 5)
        val polarZone = ZoneId.of("Arctic/Longyearbyen")
        assertEquals(SunWindow(0, 1440), estimatedSunWindow(LocalDate.of(2026, 6, 21), 78.22, 15.65, polarZone))
        assertEquals(SunWindow(720, 720), estimatedSunWindow(LocalDate.of(2026, 12, 21), 78.22, 15.65, polarZone))
    }

    @Test
    fun `moon phase follows known new and full moon dates`() {
        val newMoon = moonPhase(LocalDate.of(2000, 1, 6))
        val fullMoon = moonPhase(LocalDate.of(2000, 1, 21))

        assertTrue(newMoon < .04 || newMoon > .96)
        assertTrue(fullMoon in 0.48..0.55)
    }

    @Test
    fun `moon samples follow the local horizon across midnight`() {
        // Reference for Warsaw: https://www.timeanddate.com/moon/poland/warsaw?month=12
        val orbit = moonDay(LocalDate.of(2026, 12, 18), 52.23, 21.01, ZoneId.of("Europe/Warsaw"))
        val rise = requireNotNull(orbit.rise)
        val set = requireNotNull(orbit.set)
        assertTrue(abs(set.minute - 27) <= 5 && abs(set.azimuth - 278) <= 3)
        assertTrue(abs(rise.minute - 701) <= 5 && abs(rise.azimuth - 77) <= 3)
        assertTrue(abs(requireNotNull(orbit.highest).altitude - 46.7) <= 1)
        assertTrue(orbit.samples.first().altitude > 0)
    }

    @Test
    fun `winter solar arc stays near the shortest day and summer arc uses the chart height`() {
        val peaks = sunPeakFractions(52.23, 27_610.0, 27_550.0, 60_550.0)
        assertTrue(peaks[1] - peaks[0] < .02)
        assertTrue(peaks[2] > .8)
    }

    @Test
    fun `scroll gesture stops at now without attracting nearby positions`() {
        assertEquals(NowBoundaryResult(100f, true), stopAtNowBoundary(80f, 120f, 100f, -1, false))
        assertEquals(NowBoundaryResult(100f, true), stopAtNowBoundary(120f, 80f, 100f, 1, false))
        assertEquals(NowBoundaryResult(92f, false), stopAtNowBoundary(80f, 92f, 100f, -1, false))
        assertEquals(NowBoundaryResult(100f, true), stopAtNowBoundary(100f, 140f, 100f, -1, true))
        assertEquals(NowBoundaryResult(120f, false), stopAtNowBoundary(100f, 120f, 100f, 0, false))
    }
}
