package ua.deyesolar.data

import java.time.LocalDate

/** Prices in UAH per kWh; night zone in whole local hours, [nightStart, nightEnd) wrapping midnight. */
data class Tariffs(
    val sell: Double = 5.90,
    val buyDay: Double = 4.32,
    val buyNight: Double = 2.16,
    val nightStart: Int = 23,
    val nightEnd: Int = 7,
) {
    fun isNightHour(hour: Int): Boolean = when {
        nightStart == nightEnd -> false
        nightStart < nightEnd -> hour in nightStart until nightEnd
        else -> hour >= nightStart || hour < nightEnd
    }
}

/** One day of station totals from /station/history granularity 2, kWh. */
data class DayEnergy(
    val date: LocalDate,
    val generation: Double,
    val consumption: Double,
    val sold: Double,
    val purchased: Double,
    val charge: Double,
    val discharge: Double,
)

/** One frame from /station/history granularity 1. */
data class PowerSample(val epochMs: Long, val purchaseW: Double)

/** Current station state from /station/latest; every power is optional, in W. */
data class LivePower(
    val soc: Double?,
    val generationW: Double?,
    val consumptionW: Double?,
    val soldW: Double?,
    val purchasedW: Double?,
    val chargeW: Double?,
    val dischargeW: Double?,
)

data class Station(val id: Long, val name: String)
