package com.motocortex.feature.diagnostics

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.motocortex.core.bluetooth.ConnectionState
import com.motocortex.core.bluetooth.Elm327Service
import com.motocortex.data.local.entity.DtcEntity
import com.motocortex.data.repository.ActiveDtc
import com.motocortex.data.repository.DiagnosticRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * ViewModel for the Diagnostics screen.
 *
 * Uses [flatMapLatest] on [_searchQuery] so rapid typing never leaks stale collectors.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class DiagnosticsViewModel @Inject constructor(
    private val diagnosticRepository: DiagnosticRepository,
    private val elm327Service: Elm327Service
) : ViewModel() {

    val connectionState: StateFlow<ConnectionState> = elm327Service.connectionState

    private val _scanState = MutableStateFlow<ScanState>(ScanState.Idle)
    val scanState: StateFlow<ScanState> = _scanState.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    val searchResults: StateFlow<List<DtcEntity>> = _searchQuery
        .flatMapLatest { query ->
            if (query.isBlank()) {
                flowOf(emptyList())
            } else {
                diagnosticRepository.searchDtcs(query.trim())
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _clearState = MutableStateFlow<ClearState>(ClearState.Idle)
    val clearState: StateFlow<ClearState> = _clearState.asStateFlow()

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
                if (success) {
                    kotlinx.coroutines.delay(1000)
                    scanDtcs()
                }
            } catch (e: Exception) {
                _clearState.value = ClearState.Failed
            }
        }
    }

    fun updateSearch(query: String) {
        _searchQuery.value = query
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
