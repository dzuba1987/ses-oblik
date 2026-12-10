package ua.deyesolar.data

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.LocalDate
import java.time.ZoneId

class DeyeException(message: String) : Exception(message)

/**
 * Deye Cloud OpenAPI. Responses are flat: payload fields sit next to success/code/msg.
 * Blocking calls — run them off the main thread. Not thread-safe around token refresh: callers serialize.
 */
class DeyeApi(private val prefs: Prefs, private val zone: ZoneId = ZoneId.systemDefault()) {

    /** Logs in afresh, picks the first station and remembers it. */
    fun connect(): Station {
        prefs.clearToken()
        val station = stations().firstOrNull() ?: throw DeyeException("В акаунті Deye немає жодної станції")
        if (prefs.station?.id != station.id) prefs.clearProfiles()
        prefs.station = station
        return station
    }

    fun stationId(): Long = prefs.station?.id ?: connect().id

    fun stations(): List<Station> {
        val list = call("/station/list", JSONObject().put("page", 1).put("size", 20)).optJSONArray("stationList")
        return list.objects().map { Station(it.optLong("id"), it.optString("name")) }.filter { it.id > 0 }
    }

    fun latest(stationId: Long): LivePower {
        val r = call("/station/latest", JSONObject().put("stationId", stationId))
        return LivePower(
            soc = r.num("batterySOC"),
            generationW = r.num("generationPower"),
            consumptionW = r.num("consumptionPower"),
            soldW = r.num("gridPower"),
            purchasedW = r.num("purchasePower"),
            chargeW = r.num("chargePower"),
            dischargeW = r.num("dischargePower"),
        )
    }

    /** Daily totals for [from, toExclusive), at most 31 days. */
    fun daily(stationId: Long, from: LocalDate, toExclusive: LocalDate): List<DayEnergy> {
        val r = call(
            "/station/history",
            JSONObject().put("stationId", stationId).put("granularity", 2)
                .put("startAt", from.toString()).put("endAt", toExclusive.toString()),
        )
        return r.optJSONArray("stationDataItems").objects().mapNotNull { item ->
            val date = runCatching {
                LocalDate.of(item.getInt("year"), item.getInt("month"), item.getInt("day"))
            }.getOrNull() ?: return@mapNotNull null
            DayEnergy(
                date = date,
                generation = item.num("generationValue") ?: 0.0,
                consumption = item.num("consumptionValue") ?: 0.0,
                sold = item.num("gridValue") ?: 0.0,
                purchased = item.num("purchaseValue") ?: 0.0,
                charge = item.num("chargeValue") ?: 0.0,
                discharge = item.num("dischargeValue") ?: 0.0,
            )
        }.sortedBy { it.date }
    }

    /** Five-minute frames of one day, only those with a timestamp and purchasePower. */
    fun samples(stationId: Long, date: LocalDate): List<PowerSample> {
        val r = call(
            "/station/history",
            JSONObject().put("stationId", stationId).put("granularity", 1).put("startAt", date.toString()),
        )
        return r.optJSONArray("stationDataItems").objects().mapNotNull { item ->
            val at = Energy.parseTimestamp(item.opt("timeStamp"), zone) ?: return@mapNotNull null
            val watts = item.num("purchasePower") ?: return@mapNotNull null
            PowerSample(at, watts)
        }
    }

    // ---- transport ----

    private fun call(path: String, body: JSONObject): JSONObject {
        val first = post(path, body, token(refresh = false))
        if (!first.authFailed) return first.checked()
        return post(path, body, token(refresh = true)).checked()
    }

    private fun token(refresh: Boolean): String {
        if (!refresh) prefs.token?.let { return it }
        if (!prefs.hasCredentials) throw DeyeException("Заповніть App ID, App Secret, email і пароль у Налаштуваннях")
        val query = "?appId=" + URLEncoder.encode(prefs.appId, "UTF-8")
        val body = JSONObject()
            .put("appSecret", prefs.appSecret)
            .put("email", prefs.email)
            .put("password", prefs.passwordHash)
        val r = post("/account/token$query", body, bearer = null).checked()
        val token = r.optString("accessToken").takeIf { it.isNotEmpty() }
            ?: throw DeyeException("Deye не повернув токен: ${r.optString("msg")}")
        prefs.saveToken(token, r.optString("expiresIn").toLongOrNull() ?: 3600)
        return token
    }

    private class Reply(val http: Int, val json: JSONObject) {
        val code: String get() = json.optString("code")
        val authFailed: Boolean get() = http == 401 || code == "2101019"

        fun checked(): JSONObject {
            val ok = http in 200..299 && json.optBoolean("success", true)
            if (ok) return json
            val msg = json.optString("msg").ifEmpty { "HTTP $http" }
            throw DeyeException("Deye: $msg" + if (code.isNotEmpty()) " (код $code)" else "")
        }
    }

    private fun post(path: String, body: JSONObject, bearer: String?): Reply {
        val conn = URL(prefs.baseUrl + path).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.connectTimeout = 20_000
            conn.readTimeout = 30_000
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json")
            conn.setRequestProperty("Accept", "application/json")
            if (bearer != null) conn.setRequestProperty("Authorization", "Bearer $bearer")
            conn.outputStream.use { it.write(body.toString().toByteArray()) }
            val http = conn.responseCode
            val text = (if (http >= 400) conn.errorStream else conn.inputStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            val json = try {
                JSONObject(text)
            } catch (e: JSONException) {
                // An error status without a JSON body still has to reach the 401 retry and checked().
                if (http >= 400) JSONObject() else throw DeyeException("Deye відповів HTTP $http без JSON")
            }
            return Reply(http, json)
        } catch (e: IOException) {
            throw DeyeException("Немає зв'язку з Deye Cloud: ${e.message ?: e.javaClass.simpleName}")
        } finally {
            conn.disconnect()
        }
    }
}

private fun JSONArray?.objects(): List<JSONObject> =
    if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }

/** Number that may come as JSON number or numeric string; null when absent. */
private fun JSONObject.num(name: String): Double? =
    if (isNull(name)) null else optDouble(name).takeUnless { it.isNaN() }
