package com.example.ui.waves

import androidx.lifecycle.ViewModel
import com.example.physics.waves.AirColumnAnalysis
import com.example.physics.waves.AirColumnEngine
import com.example.physics.waves.AirColumnParameters
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class AirColumnResonanceUiState(
  val params: AirColumnParameters,
  val analysis: AirColumnAnalysis,
  val isEquationsExpanded: Boolean,
)

class AirColumnResonanceController(
  initialParameters: AirColumnParameters = AirColumnParameters(),
) {
  val engine = AirColumnEngine()
  private var params = initialParameters
  private var isEquationsExpanded = false

  private val _uiState = MutableStateFlow(buildUiState())
  val uiState: StateFlow<AirColumnResonanceUiState> = _uiState.asStateFlow()

  fun setTuningForkFrequencyHz(freq: Double) {
    params = params.copy(tuningForkFrequencyHz = freq.coerceIn(256.0, 1024.0))
    publish()
  }

  fun setTubeLengthMeters(length: Double) {
    params = params.copy(tubeLengthMeters = length.coerceIn(0.05, params.maxTubeLengthMeters))
    publish()
  }

  fun setTubeRadiusMeters(radius: Double) {
    params = params.copy(tubeRadiusMeters = radius.coerceIn(0.005, 0.06))
    publish()
  }

  fun jumpToResonance(index: Int) {
    val analysis = engine.analyzeAirColumn(params)
    val target = analysis.resonantLengthsMeters.getOrNull(index) ?: return
    setTubeLengthMeters(target)
  }

  fun toggleEquationsExpanded() {
    isEquationsExpanded = !isEquationsExpanded
    publish()
  }

  private fun publish() {
    _uiState.value = buildUiState()
  }

  private fun buildUiState(): AirColumnResonanceUiState = AirColumnResonanceUiState(
    params = params,
    analysis = engine.analyzeAirColumn(params),
    isEquationsExpanded = isEquationsExpanded,
  )
}

class AirColumnResonanceViewModel : ViewModel() {
  val controller = AirColumnResonanceController()
}
