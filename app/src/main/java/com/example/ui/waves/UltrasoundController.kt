package com.example.ui.waves

import androidx.lifecycle.ViewModel
import com.example.physics.waves.BeyondAudibleAcousticsEngine
import com.example.physics.waves.UltrasoundAnalysis
import com.example.physics.waves.UltrasoundMedium
import com.example.physics.waves.UltrasoundParameters
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class UltrasoundUiState(
  val params: UltrasoundParameters,
  val analysis: UltrasoundAnalysis,
  val isEquationsExpanded: Boolean,
)

class UltrasoundController(
  initialParameters: UltrasoundParameters = UltrasoundParameters(),
) {
  val engine = BeyondAudibleAcousticsEngine()
  private var params = initialParameters
  private var isEquationsExpanded = false

  private val _uiState = MutableStateFlow(buildUiState())
  val uiState: StateFlow<UltrasoundUiState> = _uiState.asStateFlow()

  fun setFrequencyMHz(freq: Double) {
    params = params.copy(frequencyMHz = freq.coerceIn(0.5, 18.0))
    publish()
  }

  fun setDepthCm(depth: Double) {
    params = params.copy(depthCm = depth.coerceIn(1.0, 20.0))
    publish()
  }

  fun setInterface(m1: UltrasoundMedium, m2: UltrasoundMedium) {
    params = params.copy(medium1 = m1, medium2 = m2)
    publish()
  }

  fun toggleEquationsExpanded() {
    isEquationsExpanded = !isEquationsExpanded
    publish()
  }

  private fun publish() {
    _uiState.value = buildUiState()
  }

  private fun buildUiState(): UltrasoundUiState = UltrasoundUiState(
    params = params,
    analysis = engine.analyzeUltrasound(params),
    isEquationsExpanded = isEquationsExpanded,
  )
}

class UltrasoundViewModel : ViewModel() {
  val controller = UltrasoundController()
}
