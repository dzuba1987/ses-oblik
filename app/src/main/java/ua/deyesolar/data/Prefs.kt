package ua.deyesolar.data

import android.content.Context
import androidx.core.content.edit
import java.security.MessageDigest
import java.time.LocalDate

/** Everything the app keeps locally: tariffs, Deye credentials, token, station, hourly purchase cache. */
class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("deye", Context.MODE_PRIVATE)

    var tariffs: Tariffs
        get() = Tariffs(
            sell = sp.getFloat("sell", 5.90f).toDouble(),
            buyDay = sp.getFloat("buyDay", 4.32f).toDouble(),
            buyNight = sp.getFloat("buyNight", 2.16f).toDouble(),
            nightStart = sp.getInt("nightStart", 23),
            nightEnd = sp.getInt("nightEnd", 7),
        )
        set(t) = sp.edit {
            putFloat("sell", t.sell.toFloat())
            putFloat("buyDay", t.buyDay.toFloat())
            putFloat("buyNight", t.buyNight.toFloat())
            putInt("nightStart", t.nightStart)
            putInt("nightEnd", t.nightEnd)
        }

    var baseUrl: String
        get() = sp.getString("baseUrl", null) ?: DEFAULT_BASE_URL
        set(v) = sp.edit { putString("baseUrl", v.trim().trimEnd('/')) }
    var appId: String
        get() = sp.getString("appId", "")!!
        set(v) = sp.edit { putString("appId", v.trim()) }
    var appSecret: String
        get() = sp.getString("appSecret", "")!!
        set(v) = sp.edit { putString("appSecret", v.trim()) }
    var email: String
        get() = sp.getString("email", "")!!
        set(v) = sp.edit { putString("email", v.trim()) }

    /** Only the SHA-256 of the password is stored — that is what the Deye API expects anyway. */
    var passwordHash: String
        get() = sp.getString("passwordHash", "")!!
        set(v) = sp.edit { putString("passwordHash", v) }

    val hasCredentials: Boolean
        get() = appId.isNotEmpty() && appSecret.isNotEmpty() && email.isNotEmpty() && passwordHash.isNotEmpty()

    var token: String?
        get() = sp.getString("token", null)?.takeIf { System.currentTimeMillis() < sp.getLong("tokenUntil", 0) }
        private set(v) = sp.edit { putString("token", v) }

    fun saveToken(token: String, expiresInSec: Long) = sp.edit {
        putString("token", token)
        // Refresh a minute early so a request never starts with an expiring token.
        putLong("tokenUntil", System.currentTimeMillis() + (expiresInSec - 60).coerceAtLeast(60) * 1000)
    }

    fun clearToken() = sp.edit { remove("token"); remove("tokenUntil") }

    var station: Station?
        get() = sp.getLong("stationId", -1).takeIf { it > 0 }?.let { Station(it, sp.getString("stationName", "")!!) }
        set(s) = sp.edit {
            if (s == null) { remove("stationId"); remove("stationName") }
            else { putLong("stationId", s.id); putString("stationName", s.name) }
        }

    var lastUpdateCheck: Long
        get() = sp.getLong("lastUpdateCheck", 0)
        set(v) = sp.edit { putLong("lastUpdateCheck", v) }

    /** Cached hourly purchase profile of a finished day; an empty array means Deye had no frames. */
    fun profile(date: LocalDate): DoubleArray? =
        sp.getString("profile_$date", null)?.let { text ->
            if (text.isEmpty()) DoubleArray(0) else text.split(',').map(String::toDouble).toDoubleArray()
        }

    fun saveProfile(date: LocalDate, profile: DoubleArray) =
        sp.edit { putString("profile_$date", profile.joinToString(",")) }

    fun clearProfiles() = sp.edit { sp.all.keys.filter { it.startsWith("profile_") }.forEach(::remove) }

    companion object {
        const val DEFAULT_BASE_URL = "https://eu1-developer.deyecloud.com/v1.0"

        fun sha256(text: String): String =
            MessageDigest.getInstance("SHA-256").digest(text.toByteArray())
                .joinToString("") { "%02x".format(it) }
    }
}
