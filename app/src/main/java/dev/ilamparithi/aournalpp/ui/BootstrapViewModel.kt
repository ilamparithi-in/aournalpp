package dev.ilamparithi.aournalpp.ui

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.ilamparithi.aournalpp.runtime.BootstrapInstaller
import dev.ilamparithi.aournalpp.runtime.InstallProgress
import dev.ilamparithi.aournalpp.runtime.LinuxEnvironment
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File

sealed interface BootstrapState {
    data object Checking : BootstrapState
    data class StorageWarning(
        val requiredBytes: Long,
        val availableBytes: Long,
        val isInsufficient: Boolean,
        val missingBytes: Long
    ) : BootstrapState
    data class UpdatePrompt(
        val installedVersion: Long,
        val newVersion: Long,
        val countdownSeconds: Int,
        val diff: dev.ilamparithi.aournalpp.runtime.BootstrapDiff? = null
    ) : BootstrapState
    data class Installing(
        val progress: InstallProgress? = null,
        val message: String = ""
    ) : BootstrapState
    data object Ready : BootstrapState
    data class Error(val throwable: Throwable) : BootstrapState
}

class BootstrapViewModel @JvmOverloads constructor(
    application: Application,
    private val env: LinuxEnvironment = LinuxEnvironment(application),
    private val installer: BootstrapInstaller = BootstrapInstaller(application, env),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) : AndroidViewModel(application) {

    companion object {
        private const val TAG = "BootstrapViewModel"
        private const val UPDATE_TIMEOUT_SECONDS = 10
    }

    private val _uiState = MutableStateFlow<BootstrapState>(BootstrapState.Checking)
    val uiState: StateFlow<BootstrapState> = _uiState.asStateFlow()
    val state: StateFlow<BootstrapState> get() = uiState

    private val _isOnboardingCompleted = MutableStateFlow(false)
    val isOnboardingCompleted: StateFlow<Boolean> = _isOnboardingCompleted.asStateFlow()

    private val _isOnboardingStateLoaded = MutableStateFlow(false)
    val isOnboardingStateLoaded: StateFlow<Boolean> = _isOnboardingStateLoaded.asStateFlow()

    private var updateCountdownJob: Job? = null
    private var installJob: Job? = null

    init {
        checkAndInitialize()
    }

    fun completeOnboarding() {
        env.setOnboardingCompleted(true)
        _isOnboardingCompleted.value = true
        _isOnboardingStateLoaded.value = true
        Log.i(TAG, "Onboarding marked as completed.")
    }

    fun retry() {
        Log.i(TAG, "Retry requested by user. Clearing previous installation state...")
        updateCountdownJob?.cancel()
        updateCountdownJob = null
        viewModelScope.launch {
            withContext(ioDispatcher) {
                installer.clearInstallation()
            }
            performInstallOrUpgrade()
        }
    }

    fun startInstallOrUpgrade() {
        Log.i(TAG, "Starting install/upgrade immediately...")
        updateCountdownJob?.cancel()
        updateCountdownJob = null
        performInstallOrUpgrade()
    }

    fun cancelUpdateCountdown() {
        Log.i(TAG, "User opened package details. Cancelling environment update countdown...")
        updateCountdownJob?.cancel()
        updateCountdownJob = null
        val current = _uiState.value
        if (current is BootstrapState.UpdatePrompt && current.countdownSeconds > 0) {
            _uiState.value = current.copy(countdownSeconds = 0)
        }
    }

    fun skipUpdateForCurrentSession() {
        Log.i(TAG, "User chose to skip environment update for this launch.")
        updateCountdownJob?.cancel()
        updateCountdownJob = null
        viewModelScope.launch {
            val isValid = withContext(ioDispatcher) {
                installer.hasValidInstallation()
            }
            if (isValid) {
                _uiState.value = BootstrapState.Ready
            } else {
                performInstallOrUpgrade()
            }
        }
    }

    fun proceedAfterStorageWarning() {
        Log.i(TAG, "User chose to continue with bootstrap extraction despite storage threshold.")
        performInstallOrUpgrade()
    }

    fun checkAndInitialize() {
        viewModelScope.launch {
            _uiState.value = BootstrapState.Checking
            Log.i(TAG, "Checking bootstrap status (rootDir: ${env.rootDir.absolutePath})...")

            // Resolve onboarding completion before manifest/archive bootstrap checks so updated
            // or cold-started installs never flash OnboardingScreen while checking for upgrades.
            val onboardingDone = withContext(ioDispatcher) { env.isOnboardingCompleted() }
            _isOnboardingCompleted.value = onboardingDone
            _isOnboardingStateLoaded.value = true

            val (needsUpgrade, isUpgrade, currentVer, installedVer) = withContext(ioDispatcher) {
                BootstrapCheckSnapshot(
                    needsUpgrade = installer.needsBootstrap(),
                    isUpgrade = installer.isUpgradeAvailable(),
                    currentVer = installer.getCurrentAppVersionCode(),
                    installedVer = installer.getInstalledVersion() ?: 0L
                )
            }

            Log.i(TAG, "needsBootstrap: $needsUpgrade, isUpgradeAvailable: $isUpgrade, onboardingDone: $onboardingDone (currentAppVersion: $currentVer)")

            if (!onboardingDone) {
                // First install: extract in background while user views onboarding unless storage threshold is triggered
                if (needsUpgrade) {
                    val storageCheck = withContext(ioDispatcher) { installer.checkStorageThresholds() }
                    if (storageCheck.isInsufficient || storageCheck.isLowStorageWarning) {
                        Log.w(TAG, "Storage threshold warning during onboarding: insufficient=${storageCheck.isInsufficient}, lowStorage=${storageCheck.isLowStorageWarning}")
                        _uiState.value = BootstrapState.StorageWarning(
                            requiredBytes = storageCheck.requiredBytes,
                            availableBytes = storageCheck.availableBytes,
                            isInsufficient = storageCheck.isInsufficient,
                            missingBytes = storageCheck.missingBytes
                        )
                    } else {
                        performInstallOrUpgrade()
                    }
                } else {
                    verifyAndSetReady()
                }
            } else if (isUpgrade) {
                // Existing install update: show prompt with 10s countdown
                startUpdateCountdown(installedVer, currentVer)
            } else if (needsUpgrade) {
                // Incomplete install: check storage thresholds before extracting
                val storageCheck = withContext(ioDispatcher) { installer.checkStorageThresholds() }
                if (storageCheck.isInsufficient || storageCheck.isLowStorageWarning) {
                    Log.w(TAG, "Storage threshold warning: insufficient=${storageCheck.isInsufficient}, lowStorage=${storageCheck.isLowStorageWarning}")
                    _uiState.value = BootstrapState.StorageWarning(
                        requiredBytes = storageCheck.requiredBytes,
                        availableBytes = storageCheck.availableBytes,
                        isInsufficient = storageCheck.isInsufficient,
                        missingBytes = storageCheck.missingBytes
                    )
                } else {
                    performInstallOrUpgrade()
                }
            } else {
                // All up to date
                verifyAndSetReady()
            }
        }
    }

    private data class BootstrapCheckSnapshot(
        val needsUpgrade: Boolean,
        val isUpgrade: Boolean,
        val currentVer: Long,
        val installedVer: Long
    )

    private fun startUpdateCountdown(installedVersion: Long, newVersion: Long) {
        updateCountdownJob?.cancel()
        updateCountdownJob = viewModelScope.launch {
            val diff = withContext(ioDispatcher) { installer.computeDiff() }
            if (diff != null && !diff.hasSufficientSpace) {
                _uiState.value = BootstrapState.UpdatePrompt(installedVersion, newVersion, 0, diff)
                return@launch
            }
            for (sec in UPDATE_TIMEOUT_SECONDS downTo 1) {
                _uiState.value = BootstrapState.UpdatePrompt(installedVersion, newVersion, sec, diff)
                delay(1.seconds)
            }
            Log.i(TAG, "Update countdown timer expired. Auto-starting update...")
            performInstallOrUpgrade()
        }
    }

    private fun performInstallOrUpgrade() {
        if (installJob?.isActive == true) {
            Log.i(TAG, "Extraction job is already active in ViewModel. Ignoring duplicate trigger.")
            return
        }
        installJob = viewModelScope.launch {
            val diff = withContext(ioDispatcher) { installer.computeDiff() }
            if (diff != null && !diff.hasSufficientSpace) {
                val reqMb = diff.requiredSpaceBytes / (1024 * 1024)
                val availMb = diff.availableSpaceBytes / (1024 * 1024)
                val errMsg = "Insufficient storage space: $reqMb MB required, but only $availMb MB available."
                Log.e(TAG, errMsg)
                _uiState.value = BootstrapState.Error(
                    dev.ilamparithi.aournalpp.runtime.InsufficientStorageException(
                        diff.requiredSpaceBytes,
                        diff.availableSpaceBytes
                    )
                )
                return@launch
            }

            _uiState.value = BootstrapState.Installing(message = "Starting runtime extraction...")
            Log.i(TAG, "Starting bootstrap extraction/upgrade...")
            val result = installer.installOrUpgrade { progress ->
                _uiState.value = BootstrapState.Installing(
                    progress = progress,
                    message = "Extracting ${progress.currentFile}..."
                )
            }

            if (result.isFailure) {
                val err = result.exceptionOrNull() ?: Exception("Unknown extraction failure")
                Log.e(TAG, "Bootstrap installation/upgrade failed", err)
                _uiState.value = BootstrapState.Error(err)
                return@launch
            }

            verifyAndSetReady()
        }
    }

    private suspend fun verifyAndSetReady() {
        val state = withContext(ioDispatcher) {
            val xournalBin = env.resolveExecutable("xournalpp")
            val openboxBin = env.resolveExecutable("openbox")

            val xournalExists = xournalBin.exists()
            val xournalExec = xournalBin.canExecute()
            val openboxExists = openboxBin.exists()
            val openboxExec = openboxBin.canExecute()

            Log.i(TAG, "Verification check:")
            Log.i(TAG, " - usrDir: ${env.usrDir.absolutePath} (exists=${env.usrDir.exists()})")
            Log.i(TAG, " - binDir: ${env.binDir.absolutePath} (exists=${env.binDir.exists()})")
            Log.i(TAG, " - nativeLibDir: ${env.nativeLibDir.absolutePath} (exists=${env.nativeLibDir.exists()})")
            Log.i(TAG, " - xournalpp: ${xournalBin.absolutePath} (exists=$xournalExists, canExecute=$xournalExec, size=${if (xournalExists) xournalBin.length() else 0})")
            Log.i(TAG, " - openbox: ${openboxBin.absolutePath} (exists=$openboxExists, canExecute=$openboxExec)")

            if (xournalExists && xournalExec) {
                Log.i(TAG, "Bootstrap verified successfully. Transitioning to Ready.")
                BootstrapState.Ready
            } else {
                val binFiles = env.binDir.list()?.take(15)?.joinToString() ?: "none"
                val diagnostic = StringBuilder()
                    .append("Executable verification failed.\n")
                    .append("xournalpp path: ${xournalBin.absolutePath}\n")
                    .append("exists: $xournalExists, canExecute: $xournalExec\n")
                    .append("bin directory contents: $binFiles")
                    .toString()

                Log.e(TAG, diagnostic)
                BootstrapState.Error(IllegalStateException(diagnostic))
            }
        }
        _uiState.value = state
    }
}
