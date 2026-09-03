package com.motocortex.feature.diagnostics

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.motocortex.core.bluetooth.ConnectionState
import com.motocortex.core.bluetooth.Elm327Service
import com.motocortex.data.local.entity.DtcEntity
import com.motocortex.data.repository.ActiveDtc
import com.motocortex.data.repository.DiagnosticRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * ViewModel for the Diagnostics screen.
 *
 * Manages DTC scanning (Mode 03), clearing (Mode 04),
 * and local database search operations.
 */
@HiltViewModel
class DiagnosticsViewModel @Inject constructor(
    private val diagnosticRepository: DiagnosticRepository,
    private val elm327Service: Elm327Service
) : ViewModel() {

    val connectionState: StateFlow<ConnectionState> = elm327Service.connectionState

    // ── Scan results ────────────────────────────────────────────────

    private val _scanState = MutableStateFlow<ScanState>(ScanState.Idle)
    val scanState: StateFlow<ScanState> = _scanState.asStateFlow()

    // ── Search results ──────────────────────────────────────────────

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _searchResults = MutableStateFlow<List<DtcEntity>>(emptyList())
    val searchResults: StateFlow<List<DtcEntity>> = _searchResults.asStateFlow()

    // ── Clear state ─────────────────────────────────────────────────

    private val _clearState = MutableStateFlow<ClearState>(ClearState.Idle)
    val clearState: StateFlow<ClearState> = _clearState.asStateFlow()

    /**
     * Scans the ECU for active DTCs via Mode 03.
     */
    fun scanDtcs() {
        viewModelScope.launch {
            _scanState.value = ScanState.Scanning
            try {
                val results = diagnosticRepository.readActiveDtcs()
                _scanState.value = if (results.isEmpty()) {
                    ScanState.NoCodes
                } else {
                    ScanState.Results(results)
                }
            } catch (e: Exception) {
                _scanState.value = ScanState.Error(e.message ?: "Scan failed")
            }
        }
    }

    /**
     * Clears all DTCs via Mode 04. Only callable after user confirmation.
     */
    fun clearDtcs() {
        viewModelScope.launch {
            _clearState.value = ClearState.Clearing
            try {
                val success = diagnosticRepository.clearDtcs()
                _clearState.value = if (success) {
                    ClearState.Success
                } else {
                    ClearState.Failed
                }
                // Re-scan after clearing
                if (success) {
                    kotlinx.coroutines.delay(1000)
                    scanDtcs()
                }
            } catch (e: Exception) {
                _clearState.value = ClearState.Failed
            }
        }
    }

    /**
     * Searches the local DTC database by keyword.
     */
    fun updateSearch(query: String) {
        _searchQuery.value = query
        if (query.isBlank()) {
            _searchResults.value = emptyList()
            return
        }
        viewModelScope.launch {
            diagnosticRepository.searchDtcs(query).collect { results ->
                _searchResults.value = results
            }
        }
    }

    fun resetClearState() {
        _clearState.value = ClearState.Idle
    }
}

sealed interface ScanState {
    data object Idle : ScanState
    data object Scanning : ScanState
    data object NoCodes : ScanState
    data class Results(val dtcs: List<ActiveDtc>) : ScanState
    data class Error(val message: String) : ScanState
}

sealed interface ClearState {
    data object Idle : ClearState
    data object Clearing : ClearState
    data object Success : ClearState
    data object Failed : ClearState
}
