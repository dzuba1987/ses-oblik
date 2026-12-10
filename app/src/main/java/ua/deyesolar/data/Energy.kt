package ua.deyesolar.data

import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** Money for one day (or a sum of days) at given tariffs. Purchases are positive costs. */
data class Money(
    val soldKwh: Double,
    val earned: Double,
    val nightKwh: Double,
    val nightCost: Double,
    val dayKwh: Double,
    val dayCost: Double,
    /** True when some purchase was priced at the day tariff because hourly data was missing. */
    val estimated: Boolean,
) {
    val purchaseCost: Double get() = nightCost + dayCost
    val balance: Double get() = earned - purchaseCost

    operator fun plus(o: Money) = Money(
        soldKwh + o.soldKwh, earned + o.earned,
        nightKwh + o.nightKwh, nightCost + o.nightCost,
        dayKwh + o.dayKwh, dayCost + o.dayCost,
        estimated || o.estimated,
    )

    companion object {
        val ZERO = Money(0.0, 0.0, 0.0, 0.0, 0.0, 0.0, false)
    }
}

object Energy {
    const val MAX_GAP_MS = 15 * 60_000L
    const val DEFAULT_STEP_MS = 5 * 60_000L

    /**
     * Purchased energy per local hour of day (24 values, Wh), integrating purchasePower over time.
     * Each sample holds until the next one, but never longer than 15 min; the last holds 5 min.
     * Hourly bins (not a night share) are kept so changing night hours needs no new download.
     * Returns an empty array when there are no samples.
     */
    fun hourlyProfile(samples: List<PowerSample>, zone: ZoneId): DoubleArray {
        if (samples.isEmpty()) return DoubleArray(0)
        val sorted = samples.sortedBy { it.epochMs }
        val bins = DoubleArray(24)
        sorted.forEachIndexed { i, sample ->
            val span = sorted.getOrNull(i + 1)?.let { it.epochMs - sample.epochMs } ?: DEFAULT_STEP_MS
            val end = sample.epochMs + span.coerceIn(0, MAX_GAP_MS)
            val watts = sample.purchaseW.coerceAtLeast(0.0)
            var t = sample.epochMs
            while (t < end) {
                val local = Instant.ofEpochMilli(t).atZone(zone)
                val hourEnd = local.truncatedTo(ChronoUnit.HOURS).plusHours(1).toInstant().toEpochMilli()
                val chunkEnd = minOf(end, hourEnd)
                bins[local.hour] += watts * (chunkEnd - t) / 3_600_000.0
                t = chunkEnd
            }
        }
        return bins
    }

    /** Night fraction of purchases, or null when the profile is missing or has no purchases. */
    fun nightShare(profile: DoubleArray?, tariffs: Tariffs): Double? {
        if (profile == null || profile.size != 24) return null
        val total = profile.sum()
        if (total <= 0.0) return null
        val night = profile.indices.filter(tariffs::isNightHour).sumOf { profile[it] }
        return night / total
    }

    fun money(day: DayEnergy, profile: DoubleArray?, tariffs: Tariffs): Money {
        val share = nightShare(profile, tariffs)
        val nightKwh = day.purchased * (share ?: 0.0)
        val dayKwh = day.purchased - nightKwh
        return Money(
            soldKwh = day.sold,
            earned = day.sold * tariffs.sell,
            nightKwh = nightKwh,
            nightCost = nightKwh * tariffs.buyNight,
            dayKwh = dayKwh,
            dayCost = dayKwh * tariffs.buyDay,
            estimated = share == null && day.purchased > 0.0,
        )
    }

    /** Deye timestamps come as epoch seconds, epoch milliseconds or ISO text. */
    fun parseTimestamp(value: Any?, zone: ZoneId): Long? = when (value) {
        is Number -> fromEpochNumber(value.toDouble())
        is String -> value.trim().let { text ->
            text.toDoubleOrNull()?.let(::fromEpochNumber) ?: parseIso(text, zone)
        }
        else -> null
    }

    private fun fromEpochNumber(n: Double): Long? = when {
        n <= 0.0 || n.isNaN() -> null
        n < 1e11 -> (n * 1000).toLong()
        else -> n.toLong()
    }

    private fun parseIso(text: String, zone: ZoneId): Long? {
        if (text.isEmpty()) return null
        runCatching { return Instant.parse(text).toEpochMilli() }
        runCatching { return OffsetDateTime.parse(text).toInstant().toEpochMilli() }
        runCatching { return LocalDateTime.parse(text.replace(' ', 'T')).atZone(zone).toInstant().toEpochMilli() }
        return null
    }
}
