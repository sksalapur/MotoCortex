package com.motocortex.feature.settings

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.motocortex.core.bluetooth.ConnectionState
import com.motocortex.core.bluetooth.Elm327Service
import com.motocortex.core.model.TelemetryState
import com.motocortex.data.local.MotoCortexDatabase
import com.motocortex.data.local.entity.BikeProfileEntity
import com.motocortex.data.preferences.CockpitPreferences
import com.motocortex.data.preferences.CockpitUiConfig
import com.motocortex.data.preferences.TelemetrySurfaceMetric
import com.motocortex.data.repository.BikeProfileRepository
import com.motocortex.data.repository.FuelRepository
import com.motocortex.domain.trip.DailyPeaks
import com.motocortex.domain.trip.ExternalImuStatus
import com.motocortex.domain.trip.SensorFusionManager
import com.motocortex.feature.auto.WidgetUpdateBridge
import com.motocortex.ui.theme.HudLayout
import com.motocortex.ui.theme.HudPalette
import com.motocortex.ui.theme.LiquidGlassMode
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val bikeProfileRepository: BikeProfileRepository,
    private val fuelRepository: FuelRepository,
    private val elm327Service: Elm327Service,
    private val sensorFusionManager: SensorFusionManager,
    private val cockpitPreferences: CockpitPreferences,
    private val widgetUpdateBridge: WidgetUpdateBridge,
    private val database: MotoCortexDatabase
) : ViewModel() {

    val activeProfile: StateFlow<BikeProfileEntity?> =
        bikeProfileRepository.getActiveProfile()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val allProfiles: StateFlow<List<BikeProfileEntity>> =
        bikeProfileRepository.getAllProfiles()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val connectionState: StateFlow<ConnectionState> = elm327Service.connectionState
    val telemetryState: StateFlow<TelemetryState> = elm327Service.telemetryState
    val dailyPeaks: StateFlow<DailyPeaks> = sensorFusionManager.dailyPeaks
    val externalImuStatus: StateFlow<ExternalImuStatus> = sensorFusionManager.externalImuStatus
    val uiConfig: StateFlow<CockpitUiConfig> = cockpitPreferences.config

    private val _voltageOffset = MutableStateFlow(0.3f)
    val voltageOffset: StateFlow<Float> = _voltageOffset.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val backupStatus: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _latestExportResult = MutableStateFlow<BackupExportResult?>(null)
    val latestExportResult: StateFlow<BackupExportResult?> = _latestExportResult.asStateFlow()

    private val _restoreSummary = MutableStateFlow<BackupImportSummary?>(null)
    val restoreSummary: StateFlow<BackupImportSummary?> = _restoreSummary.asStateFlow()

    private val _backupBusy = MutableStateFlow(false)
    val backupBusy: StateFlow<Boolean> = _backupBusy.asStateFlow()

    init {
        viewModelScope.launch {
            bikeProfileRepository.getActiveProfile().collect { profile ->
                if (profile != null) {
                    _voltageOffset.value = profile.voltageOffsetV
                }
            }
        }
    }

    fun setHudLayout(layout: HudLayout) = cockpitPreferences.setHudLayout(layout)
    fun setHudPalette(palette: HudPalette) = cockpitPreferences.setHudPalette(palette)
    fun setShiftLightEnabled(enabled: Boolean) = cockpitPreferences.setShiftLightEnabled(enabled)
    fun setShowGForcePod(show: Boolean) = cockpitPreferences.setShowGForcePod(show)
    fun setRideModeEnabled(enabled: Boolean) = cockpitPreferences.setRideModeEnabled(enabled)
    fun setPowerUnitKw(useKw: Boolean) {
        cockpitPreferences.setPowerUnitKw(useKw)
        widgetUpdateBridge.triggerImmediateUpdate()
    }
    fun setExternalImuEnabled(enabled: Boolean) = cockpitPreferences.setExternalImuEnabled(enabled)
    fun setLiquidGlassMode(mode: LiquidGlassMode) = cockpitPreferences.setLiquidGlassMode(mode)

    fun toggleAutoSurfaceMetric(metric: TelemetrySurfaceMetric) {
        cockpitPreferences.toggleAutoSurfaceMetric(metric)
        widgetUpdateBridge.triggerImmediateUpdate()
    }

    fun toggleWidgetSurfaceMetric(metric: TelemetrySurfaceMetric) {
        val accepted = cockpitPreferences.toggleWidgetSurfaceMetric(metric)
        if (!accepted) {
            _statusMessage.value = "Widget holds 1–4 active attributes from your Auto list"
        } else {
            widgetUpdateBridge.triggerImmediateUpdate()
        }
    }

    fun resetAutoAndWidgetMetrics() {
        cockpitPreferences.resetAutoAndWidgetMetrics()
        widgetUpdateBridge.triggerImmediateUpdate()
        _statusMessage.value = "Android Auto & Widget attributes reset to defaults"
    }

    fun switchProfile(profileId: String) {
        viewModelScope.launch {
            bikeProfileRepository.setActiveProfile(profileId)
        }
    }

    fun updateVoltageOffset(offset: Float) {
        _voltageOffset.value = offset
        viewModelScope.launch {
            val profile = bikeProfileRepository.getActiveProfileOnce() ?: return@launch
            bikeProfileRepository.updateVoltageOffset(profile.profileId, offset)
        }
    }

    fun saveTpsBounds(idlePct: Double, wotPct: Double) {
        if (wotPct <= idlePct + 1.0) {
            _statusMessage.value = "WOT TPS must be higher than Idle TPS"
            return
        }
        viewModelScope.launch {
            val profile = bikeProfileRepository.getActiveProfileOnce()
            if (profile == null) {
                elm327Service.setTpsBounds(idlePct, wotPct)
                _statusMessage.value = "TPS bounds applied locally (create a bike profile to persist)"
            } else {
                bikeProfileRepository.updateTpsBounds(profile.profileId, idlePct, wotPct)
                _statusMessage.value = "Saved TPS bounds: ${String.format(java.util.Locale.US, "%.1f", idlePct)}% – ${String.format(java.util.Locale.US, "%.1f", wotPct)}%"
            }
        }
    }

    fun logRefuel(
        odometerKm: Double,
        litresAdded: Double,
        isFullTank: Boolean,
        costInr: Double,
        applyVeCalibration: Boolean
    ) {
        viewModelScope.launch {
            val profile = bikeProfileRepository.getActiveProfileOnce()
            if (profile == null) {
                _statusMessage.value = "Create or select a bike profile first"
                return@launch
            }
            val res = fuelRepository.logRefuel(
                bikeProfileId = profile.profileId,
                odometerKm = odometerKm,
                litresAdded = litresAdded,
                isFullTank = isFullTank,
                costInr = costInr,
                applyVeCalibration = applyVeCalibration
            )
            if (res != null) {
                val msg = buildString {
                    append("Logged ${String.format(java.util.Locale.US, "%.2f", litresAdded)} L • Tank: ${String.format(java.util.Locale.US, "%.2f", res.newRemainingFuelL)} L • Range: ${res.estimatedDteKm.toInt()} km")
                    res.computedMileageKmL?.let {
                        append(" • Mileage: ${String.format(java.util.Locale.US, "%.1f", it)} km/L")
                    }
                    res.suggestedVeFactor?.let {
                        append(" • VE x${String.format(java.util.Locale.US, "%.2f", it)}")
                    }
                }
                _statusMessage.value = msg
                widgetUpdateBridge.triggerImmediateUpdate()
            }
        }
    }

    fun calibrateRangeDte(targetDteKm: Double, baselineMileageKmL: Double) {
        viewModelScope.launch {
            val profile = bikeProfileRepository.getActiveProfileOnce()
            if (profile == null) {
                _statusMessage.value = "Create or select a bike profile first"
                return@launch
            }
            val res = fuelRepository.calibrateRangeFromDte(
                bikeProfileId = profile.profileId,
                targetDteKm = targetDteKm,
                baselineMileageKmL = baselineMileageKmL
            )
            if (res != null) {
                widgetUpdateBridge.triggerImmediateUpdate()
                val cappedNote = if (res.wasClampedToTank) " (capped to tank max)" else ""
                _statusMessage.value =
                    "Range calibrated: ${res.resultingDteKm.toInt()} km DTE • Tank ${String.format(java.util.Locale.US, "%.2f", res.remainingFuelL)} L @ ${String.format(java.util.Locale.US, "%.1f", res.baselineMileageKmL)} km/L$cappedNote"
            }
        }
    }

    fun resetDailyLeanPeaks() {
        sensorFusionManager.resetDailyPeaks()
        _statusMessage.value = "Daily lean & G-force peaks reset"
    }

    fun exportData(context: Context) {
        if (_backupBusy.value) return
        viewModelScope.launch {
            _backupBusy.value = true
            try {
                val result = DataBackupManager.exportFullBackupZip(context, database)
                result.onSuccess { exported ->
                    _latestExportResult.value = exported
                    _statusMessage.value = "Saved full ZIP backup: ${exported.displayLocation}"
                }.onFailure { err ->
                    _statusMessage.value = err.message ?: "Export failed"
                }
            } finally {
                _backupBusy.value = false
            }
        }
    }

    fun shareLatestBackup(context: Context) {
        val latest = _latestExportResult.value ?: return
        if (!latest.cacheZipFile.exists()) {
            _statusMessage.value = "Export a ZIP backup first"
            return
        }
        val intent = DataBackupManager.buildShareZipIntent(context, latest.cacheZipFile)
        context.startActivity(android.content.Intent.createChooser(intent, "Share MotoCortex Backup"))
    }

    fun importDataFromUri(context: Context, uri: Uri) {
        if (_backupBusy.value) return
        viewModelScope.launch {
            _backupBusy.value = true
            try {
                val result = DataBackupManager.importFullBackupFromUri(
                    context = context,
                    uri = uri,
                    database = database,
                    onPrefsRestored = {
                        cockpitPreferences.reload()
                        sensorFusionManager.reloadFromPrefs()
                    }
                )
                result.onSuccess { summary ->
                    _restoreSummary.value = summary
                }.onFailure { err ->
                    _statusMessage.value = err.message ?: "Import failed"
                }
            } finally {
                _backupBusy.value = false
            }
        }
    }

    fun finishRestoreAndRelaunch(context: Context) {
        _restoreSummary.value = null
        DataBackupManager.relaunchApp(context)
    }

    fun dismissBackupStatus() {
        _statusMessage.value = null
    }
}
