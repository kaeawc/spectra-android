package dev.kaeawc.spectra

import android.app.Application
import android.os.Process
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.kaeawc.spectra.apps.InstalledApp
import dev.kaeawc.spectra.apps.InstalledApps
import dev.kaeawc.spectra.core.CoreSession
import dev.kaeawc.spectra.core.IngestSummary
import dev.kaeawc.spectra.mobilecore.BuildConfig as MobileCoreBuildConfig
import dev.kaeawc.spectra.net.ExerciseResult
import dev.kaeawc.spectra.net.NetworkExercise
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uniffi.spectra_mobile_core.Capabilities
import uniffi.spectra_mobile_core.MobileException
import uniffi.spectra_mobile_core.Report

data class MainState(
    val coreSource: String = MobileCoreBuildConfig.MOBILE_CORE_SOURCE,
    val capabilities: Capabilities? = null,
    val coreError: String? = null,
    val apps: List<InstalledApp>? = null,
    val exercising: Boolean = false,
    val exercise: List<ExerciseResult>? = null,
    val ingest: IngestSummary? = null,
    val persisted: String? = null,
    val report: Report? = null,
)

// Built by the default ViewModel factory, so its IO dispatcher is fixed; the logic it drives
// (CoreSession, NetworkExercise, InstalledApps) is what the tests cover.
@Suppress("InjectDispatcher")
class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val _state = MutableStateFlow(MainState())
    val state: StateFlow<MainState> = _state.asStateFlow()

    private var session: CoreSession? = null

    init {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { start() }
        }
    }

    // A missing native library is an UnsatisfiedLinkError, an Error: show it rather than crash.
    @Suppress("TooGenericExceptionCaught")
    private fun start() {
        val app = getApplication<Application>()
        val core =
            try {
                CoreSession.open(app.filesDir).also { session = it }
            } catch (e: Throwable) {
                _state.update { it.copy(coreError = e.describe()) }
                null
            }
        val apps = InstalledApps(app.packageManager).load()
        core?.register(apps)
        _state.update {
            it.copy(capabilities = core?.capabilities, apps = apps, report = core?.report())
        }
    }

    fun exercise() {
        if (_state.value.exercising) return
        _state.update { it.copy(exercising = true) }
        viewModelScope.launch {
            val results = withContext(Dispatchers.IO) { NetworkExercise().run() }
            val core = session
            val (ingest, persisted, report) =
                withContext(Dispatchers.IO) {
                    if (core == null) return@withContext Triple(null, null, null)
                    val ingest = core.ingest(results.map { it.observation }, Process.myUid())
                    val persisted =
                        try {
                            "${core.persist().size} issues touched"
                        } catch (e: MobileException) {
                            "not saved: ${e.describe()}"
                        }
                    Triple(ingest, persisted, core.report())
                }
            _state.update {
                it.copy(
                    exercising = false,
                    exercise = results,
                    ingest = ingest,
                    persisted = persisted,
                    report = report ?: it.report,
                )
            }
        }
    }

    override fun onCleared() {
        session?.close()
        session = null
    }

    private fun Throwable.describe() = "${javaClass.simpleName}: ${message.orEmpty()}"
}
