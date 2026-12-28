package com.example.ui.waves

import androidx.lifecycle.ViewModel
import com.example.physics.waves.AdvancedWaveSystemsEngine
import com.example.physics.waves.WaveTurbulenceAnalysis
import com.example.physics.waves.WaveTurbulenceParameters
import com.example.physics.waves.WaveTurbulenceRegime
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class WaveTurbulenceUiState(
  val params: WaveTurbulenceParameters,
  val analysis: WaveTurbulenceAnalysis,
  val fieldSample: DoubleArray,
  val isEquationsExpanded: Boolean,
)

class WaveTurbulenceController(
  initialParameters: WaveTurbulenceParameters = WaveTurbulenceParameters(),
) {
  val engine = AdvancedWaveSystemsEngine()
  private var params = initialParameters
  private var isEquationsExpanded = false

  private val _uiState = MutableStateFlow(buildUiState())
  val uiState: StateFlow<WaveTurbulenceUiState> = _uiState.asStateFlow()

  fun setRegime(regime: WaveTurbulenceRegime) {
    params = params.copy(regime = regime)
    publish()
  }

  fun setForcingK(kf: Double) {
    val clamped = kf.coerceIn(1.0, (params.dissipationK - 4.0).coerceAtLeast(1.0))
    params = params.copy(forcingK = clamped)
    publish()
  }

  fun setDissipationK(kd: Double) {
    val clamped = kd.coerceIn((params.forcingK + 4.0).coerceAtMost(95.0), 95.0)
    params = params.copy(dissipationK = clamped)
    publish()
  }

  fun toggleEquationsExpanded() {
    isEquationsExpanded = !isEquationsExpanded
    publish()
  }

  private fun publish() {
    _uiState.value = buildUiState()
  }

  private fun buildUiState(): WaveTurbulenceUiState = WaveTurbulenceUiState(
    params = params,
    analysis = engine.analyzeTurbulence(params),
    fieldSample = engine.sampleTurbulentField(params),
    isEquationsExpanded = isEquationsExpanded,
  )
}

class WaveTurbulenceViewModel : ViewModel() {
  val controller = WaveTurbulenceController()
}
