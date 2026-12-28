package com.example.ui.waves

import androidx.lifecycle.ViewModel
import com.example.physics.waves.NonlinearWaveAnalysis
import com.example.physics.waves.NonlinearWaveEngine
import com.example.physics.waves.NonlinearWaveParameters
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class NonlinearWavesUiState(
  val params: NonlinearWaveParameters,
  val analysis: NonlinearWaveAnalysis,
  val profile: DoubleArray,
  val isEquationsExpanded: Boolean,
)

class NonlinearWavesController(
  initialParameters: NonlinearWaveParameters = NonlinearWaveParameters(),
) {
  val engine = NonlinearWaveEngine()
  private var params = initialParameters
  private var isEquationsExpanded = false

  private val _uiState = MutableStateFlow(buildUiState())
  val uiState: StateFlow<NonlinearWavesUiState> = _uiState.asStateFlow()

  fun setSteepeningSigma(sigma: Double) {
    params = params.copy(steepeningSigma = sigma.coerceIn(0.0, 0.99))
    publish()
  }

  fun setBeta(beta: Double) {
    params = params.copy(nonlinearityBeta = beta.coerceIn(0.3, 3.0))
    publish()
  }

  fun setAmplitudeU0(u0: Double) {
    params = params.copy(amplitudeU0 = u0.coerceIn(0.4, 2.0))
    publish()
  }

  fun toggleEquationsExpanded() {
    isEquationsExpanded = !isEquationsExpanded
    publish()
  }

  private fun publish() {
    _uiState.value = buildUiState()
  }

  private fun buildUiState(): NonlinearWavesUiState = NonlinearWavesUiState(
    params = params,
    analysis = engine.analyze(params),
    profile = engine.sampleProfile(params),
    isEquationsExpanded = isEquationsExpanded,
  )
}

class NonlinearWavesViewModel : ViewModel() {
  val controller = NonlinearWavesController()
}
