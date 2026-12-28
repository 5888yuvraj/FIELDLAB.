package com.example.ui.waves

import androidx.lifecycle.ViewModel
import com.example.physics.waves.BeyondAudibleAcousticsEngine
import com.example.physics.waves.InfrasoundAnalysis
import com.example.physics.waves.InfrasoundParameters
import com.example.physics.waves.InfrasoundSourcePreset
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class InfrasoundUiState(
  val params: InfrasoundParameters,
  val analysis: InfrasoundAnalysis,
  val selectedPreset: InfrasoundSourcePreset?,
  val isEquationsExpanded: Boolean,
)

class InfrasoundController(
  initialParameters: InfrasoundParameters = InfrasoundParameters(),
) {
  val engine = BeyondAudibleAcousticsEngine()
  private var params = initialParameters
  private var selectedPreset: InfrasoundSourcePreset? = null
  private var isEquationsExpanded = false

  private val _uiState = MutableStateFlow(buildUiState())
  val uiState: StateFlow<InfrasoundUiState> = _uiState.asStateFlow()

  fun applyPreset(preset: InfrasoundSourcePreset) {
    selectedPreset = preset
    params = params.copy(
      frequencyHz = preset.frequencyHz,
      obstacleSizeMeters = preset.typicalObstacleMeters,
    )
    publish()
  }

  fun setFrequencyHz(freq: Double) {
    selectedPreset = null
    params = params.copy(frequencyHz = freq.coerceIn(0.1, 20.0))
    publish()
  }

  fun setObstacleSizeMeters(size: Double) {
    selectedPreset = null
    params = params.copy(obstacleSizeMeters = size.coerceIn(5.0, 1500.0))
    publish()
  }

  fun toggleEquationsExpanded() {
    isEquationsExpanded = !isEquationsExpanded
    publish()
  }

  private fun publish() {
    _uiState.value = buildUiState()
  }

  private fun buildUiState(): InfrasoundUiState = InfrasoundUiState(
    params = params,
    analysis = engine.analyzeInfrasound(params),
    selectedPreset = selectedPreset,
    isEquationsExpanded = isEquationsExpanded,
  )
}

class InfrasoundViewModel : ViewModel() {
  val controller = InfrasoundController()
}
