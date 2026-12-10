package ua.deyesolar.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import ua.deyesolar.data.DayEnergy
import ua.deyesolar.data.DeyeApi
import ua.deyesolar.data.Energy
import ua.deyesolar.data.LivePower
import ua.deyesolar.data.Prefs
import ua.deyesolar.data.Release
import ua.deyesolar.data.Tariffs
import ua.deyesolar.data.Updater
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId

/**
 * Raw energy data plus tariffs. Money is never stored: screens compute it from these with
 * the current tariffs, so a price or night-hours change recalculates without a download.
 */
data class UiState(
    val tariffs: Tariffs,
    val configured: Boolean,
    val stationName: String?,
    val today: DayEnergy? = null,
    val live: LivePower? = null,
    val todayLoading: Boolean = false,
    val todayError: String? = null,
    val todayUpdated: LocalTime? = null,
    val month: YearMonth = YearMonth.now(),
    val monthDays: List<DayEnergy> = emptyList(),
    val monthLoading: Boolean = false,
    val monthProfilesPending: Int = 0,
    val monthError: String? = null,
    /** Hourly purchase profiles by date (today included); empty array = Deye had no frames. */
    val profiles: Map<LocalDate, DoubleArray> = emptyMap(),
    val connecting: Boolean = false,
    val connectMessage: String? = null,
    val connectOk: Boolean = false,
    val appVersion: String = "",
    val update: UpdateState = UpdateState.Idle,
)

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data class Available(val release: Release) : UpdateState
    data class Downloading(val release: Release, val progress: Float) : UpdateState
    /** Downloaded, waiting for the user to allow installs from this app. */
    data class NeedsPermission(val release: Release, val apk: File) : UpdateState
    data class Failed(val message: String, val release: Release?) : UpdateState
}

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = Prefs(app)
    private val zone = ZoneId.systemDefault()
    private val api = DeyeApi(prefs, zone)
    /** One request at a time: keeps token refresh single and stays polite to Deye rate limits. */
    private val apiLock = Mutex()
    private var monthJob: Job? = null
    private val updater = Updater(app)
    private val appVersion: String = app.packageManager.getPackageInfo(app.packageName, 0).versionName ?: "0"

    private val _state = MutableStateFlow(
        UiState(
            tariffs = prefs.tariffs, configured = prefs.hasCredentials, stationName = prefs.station?.name,
            appVersion = appVersion,
        ),
    )
    val state: StateFlow<UiState> = _state

    init {
        if (prefs.hasCredentials) {
            refreshToday()
            loadMonth(YearMonth.now(zone))
        }
        if (System.currentTimeMillis() - prefs.lastUpdateCheck > Updater.CHECK_INTERVAL_MS) checkForUpdate(manual = false)
    }

    // ---- self-update ----

    /** Automatic checks stay silent on failure; a manual one reports it. */
    fun checkForUpdate(manual: Boolean = true) {
        val current = _state.value.update
        if (current is UpdateState.Checking || current is UpdateState.Downloading) return
        _state.update { it.copy(update = UpdateState.Checking) }
        viewModelScope.launch {
            val next = try {
                val release = withContext(Dispatchers.IO) { updater.check(appVersion) }
                prefs.lastUpdateCheck = System.currentTimeMillis()
                if (release != null) UpdateState.Available(release) else if (manual) UpdateState.UpToDate else UpdateState.Idle
            } catch (e: Exception) {
                if (manual) UpdateState.Failed(e.userMessage(), null) else UpdateState.Idle
            }
            _state.update { it.copy(update = next) }
        }
    }

    fun installUpdate() {
        when (val current = _state.value.update) {
            is UpdateState.Available -> download(current.release)
            is UpdateState.Failed -> current.release?.let(::download) ?: checkForUpdate()
            is UpdateState.NeedsPermission -> installOrAskPermission(current.release, current.apk)
            else -> Unit
        }
    }

    /** Called on every resume: continues an install once the user has granted the permission. */
    fun onResume() {
        val current = _state.value.update
        if (current is UpdateState.NeedsPermission && updater.canInstall()) installOrAskPermission(current.release, current.apk)
    }

    private fun download(release: Release) {
        _state.update { it.copy(update = UpdateState.Downloading(release, 0f)) }
        viewModelScope.launch {
            try {
                val apk = withContext(Dispatchers.IO) {
                    updater.download(release) { p ->
                        _state.update { s -> if (s.update is UpdateState.Downloading) s.copy(update = UpdateState.Downloading(release, p)) else s }
                    }
                }
                installOrAskPermission(release, apk)
            } catch (e: Exception) {
                _state.update { it.copy(update = UpdateState.Failed(e.userMessage(), release)) }
            }
        }
    }

    private fun installOrAskPermission(release: Release, apk: File) {
        if (updater.canInstall()) {
            // Back to «available»: if the user cancels the system dialog, the button still works.
            _state.update { it.copy(update = UpdateState.Available(release)) }
            updater.install(apk)
        } else {
            _state.update { it.copy(update = UpdateState.NeedsPermission(release, apk)) }
            updater.openInstallPermissionSettings()
        }
    }

    private suspend fun <T> deye(block: () -> T): T = withContext(Dispatchers.IO) { apiLock.withLock { block() } }

    fun refreshToday() {
        if (_state.value.todayLoading) return
        _state.update { it.copy(todayLoading = true, todayError = null) }
        viewModelScope.launch {
            try {
                val date = LocalDate.now(zone)
                val id = deye { api.stationId() }
                val live = deye { api.latest(id) }
                val today = deye { api.daily(id, date, date.plusDays(1)) }.firstOrNull { it.date == date }
                    ?: DayEnergy(date, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0)
                // Today is unfinished, so its profile is always fetched fresh and never cached.
                val profile = deye { Energy.hourlyProfile(api.samples(id, date), zone) }
                _state.update {
                    it.copy(
                        today = today, live = live, todayLoading = false,
                        todayUpdated = LocalTime.now(zone), stationName = prefs.station?.name,
                        profiles = it.profiles + (date to profile),
                        monthDays = if (it.month == YearMonth.from(date)) it.monthDays.replaceDay(today) else it.monthDays,
                    )
                }
            } catch (e: Exception) {
                _state.update { it.copy(todayLoading = false, todayError = e.userMessage()) }
            }
        }
    }

    fun loadMonth(month: YearMonth) {
        monthJob?.cancel()
        _state.update {
            it.copy(month = month, monthDays = emptyList(), monthLoading = true, monthProfilesPending = 0, monthError = null)
        }
        monthJob = viewModelScope.launch {
            val today = LocalDate.now(zone)
            try {
                val id = deye { api.stationId() }
                val days = deye { api.daily(id, month.atDay(1), month.plusMonths(1).atDay(1)) }
                    .filter { !it.date.isAfter(today) }
                val cached = days.associate { it.date to it.date.cachedProfile(today) }
                val missing = days.filter { it.purchased > 0 && cached[it.date] == null && _state.value.profiles[it.date] == null }
                _state.update {
                    it.copy(
                        monthDays = days, monthLoading = false, monthProfilesPending = missing.size,
                        profiles = it.profiles + cached.filterValues { p -> p != null }.mapValues { (_, p) -> p!! },
                    )
                }
                // Hourly frames only matter for the night/day split of purchases; fill them in one by one.
                for ((index, day) in missing.withIndex()) {
                    val profile = deye { Energy.hourlyProfile(api.samples(id, day.date), zone) }
                    if (day.date.isBefore(today)) prefs.saveProfile(day.date, profile)
                    _state.update {
                        it.copy(profiles = it.profiles + (day.date to profile), monthProfilesPending = missing.size - index - 1)
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(monthLoading = false, monthProfilesPending = 0, monthError = e.userMessage()) }
            }
        }
    }

    private fun LocalDate.cachedProfile(today: LocalDate): DoubleArray? = if (isBefore(today)) prefs.profile(this) else null

    fun updateTariffs(tariffs: Tariffs) {
        prefs.tariffs = tariffs
        _state.update { it.copy(tariffs = tariffs) }
    }

    fun credentials() = Credentials(prefs.baseUrl, prefs.appId, prefs.appSecret, prefs.email, prefs.passwordHash.isNotEmpty())

    /** Saves credentials (password only as SHA-256), logs in and picks the first station. */
    fun saveAndConnect(baseUrl: String, appId: String, appSecret: String, email: String, password: String) {
        prefs.baseUrl = baseUrl.ifBlank { Prefs.DEFAULT_BASE_URL }
        prefs.appId = appId
        prefs.appSecret = appSecret
        prefs.email = email
        if (password.isNotEmpty()) prefs.passwordHash = Prefs.sha256(password)
        _state.update { it.copy(connecting = true, connectMessage = null, configured = prefs.hasCredentials) }
        viewModelScope.launch {
            try {
                val station = deye { api.connect() }
                _state.update {
                    it.copy(connecting = false, connectOk = true, stationName = station.name,
                        connectMessage = "Підключено: ${station.name}", profiles = emptyMap())
                }
                refreshToday()
                loadMonth(_state.value.month)
            } catch (e: Exception) {
                _state.update { it.copy(connecting = false, connectOk = false, connectMessage = e.userMessage()) }
            }
        }
    }
}

data class Credentials(val baseUrl: String, val appId: String, val appSecret: String, val email: String, val hasPassword: Boolean)

private fun List<DayEnergy>.replaceDay(day: DayEnergy): List<DayEnergy> =
    if (any { it.date == day.date }) map { if (it.date == day.date) day else it } else this + day

private fun Exception.userMessage(): String = message ?: javaClass.simpleName
