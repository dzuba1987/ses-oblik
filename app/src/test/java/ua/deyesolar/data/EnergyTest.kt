package ua.deyesolar.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

class EnergyTest {
    private val zone: ZoneId = ZoneOffset.ofHours(2)
    private val date = LocalDate.of(2026, 12, 1)
    private val tariffs = Tariffs()

    private fun at(h: Int, m: Int) = LocalDateTime.of(2026, 12, 1, h, m).atZone(zone).toInstant().toEpochMilli()

    /** 1 kW every 5 minutes from [fromH] for [hours] hours. */
    private fun steady(fromH: Int, hours: Int) = (0 until hours * 12).map { PowerSample(at(fromH, 0) + it * 300_000L, 1000.0) }

    @Test
    fun `integrates power into hourly Wh`() {
        val profile = Energy.hourlyProfile(steady(22, 2), zone)
        assertEquals(1000.0, profile[22], 1e-6)
        assertEquals(1000.0, profile[23], 1e-6)
        assertEquals(2000.0, profile.sum(), 1e-6)
    }

    @Test
    fun `gap between frames is capped at 15 minutes`() {
        val samples = listOf(PowerSample(at(10, 0), 1200.0), PowerSample(at(12, 0), 0.0))
        // 1.2 kW held 15 min, not 2 hours.
        assertEquals(300.0, Energy.hourlyProfile(samples, zone).sum(), 1e-6)
    }

    @Test
    fun `interval crossing an hour boundary is split between hours`() {
        val samples = listOf(PowerSample(at(22, 55), 600.0), PowerSample(at(23, 5), 0.0))
        val profile = Energy.hourlyProfile(samples, zone)
        assertEquals(50.0, profile[22], 1e-6)
        assertEquals(50.0, profile[23], 1e-6)
    }

    @Test
    fun `night share follows night hours without new data`() {
        val profile = Energy.hourlyProfile(steady(22, 2), zone)
        assertEquals(0.5, Energy.nightShare(profile, tariffs)!!, 1e-9)
        assertEquals(1.0, Energy.nightShare(profile, tariffs.copy(nightStart = 22))!!, 1e-9)
        assertEquals(0.0, Energy.nightShare(profile, tariffs.copy(nightStart = 0, nightEnd = 6))!!, 1e-9)
    }

    @Test
    fun `money splits purchase by night share`() {
        val day = DayEnergy(date, 30.0, 20.0, sold = 10.0, purchased = 4.0, charge = 0.0, discharge = 0.0)
        val m = Energy.money(day, Energy.hourlyProfile(steady(22, 2), zone), tariffs)
        assertEquals(59.0, m.earned, 1e-9)
        assertEquals(2.0, m.nightKwh, 1e-9)
        assertEquals(2.0 * 2.16 + 2.0 * 4.32, m.purchaseCost, 1e-9)
        assertEquals(59.0 - 12.96, m.balance, 1e-9)
        assertFalse(m.estimated)
    }

    @Test
    fun `without frames purchase is priced at day tariff and flagged`() {
        val day = DayEnergy(date, 0.0, 5.0, sold = 0.0, purchased = 5.0, charge = 0.0, discharge = 0.0)
        val m = Energy.money(day, DoubleArray(0), tariffs)
        assertEquals(5.0 * 4.32, m.dayCost, 1e-9)
        assertEquals(0.0, m.nightCost, 1e-9)
        assertTrue(m.estimated)
        assertFalse(Energy.money(day.copy(purchased = 0.0), null, tariffs).estimated)
    }

    @Test
    fun `night zone wraps midnight`() {
        assertTrue(tariffs.isNightHour(23))
        assertTrue(tariffs.isNightHour(0))
        assertTrue(tariffs.isNightHour(6))
        assertFalse(tariffs.isNightHour(7))
        assertFalse(tariffs.isNightHour(22))
    }

    @Test
    fun `timestamps in seconds, milliseconds and ISO`() {
        val ms = at(10, 30)
        assertEquals(ms, Energy.parseTimestamp(ms / 1000, zone))
        assertEquals(ms, Energy.parseTimestamp(ms, zone))
        assertEquals(ms, Energy.parseTimestamp((ms / 1000).toString(), zone))
        assertEquals(ms, Energy.parseTimestamp("2026-12-01T08:30:00Z", zone))
        assertEquals(ms, Energy.parseTimestamp("2026-12-01T10:30:00+02:00", zone))
        assertEquals(ms, Energy.parseTimestamp("2026-12-01 10:30:00", zone))
        assertNull(Energy.parseTimestamp("вчора", zone))
        assertNull(Energy.parseTimestamp(null, zone))
    }
}
