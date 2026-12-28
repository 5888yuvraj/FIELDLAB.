package com.example.ui.waves

import androidx.lifecycle.ViewModel
import com.example.physics.waves.KdvBalanceAnalysis
import com.example.physics.waves.KdvRegime
import com.example.physics.waves.SolitonKdvEngine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class KdvEquationUiState(
  val regime: KdvRegime,
  val amplitude: Double,
  val width: Double,
  val timeSeconds: Double,
  val profile: DoubleArray,
  val analysis: KdvBalanceAnalysis,
  val isEquationsExpanded: Boolean,
)

class KdvEquationController {
  val engine = SolitonKdvEngine()
  private var regime = KdvRegime.BALANCED_KDV
  private var amplitude = 1.6
  private var width = 1.0
  private var timeSeconds = 1.4
  private var isEquationsExpanded = false

  private val _uiState = MutableStateFlow(buildUiState())
  val uiState: StateFlow<KdvEquationUiState> = _uiState.asStateFlow()

  fun setRegime(next: KdvRegime) {
    regime = next
    publish()
  }

  fun setAmplitude(amp: Double) {
    amplitude = amp.coerceIn(0.5, 2.8)
    publish()
  }

  fun setWidth(w: Double) {
    width = w.coerceIn(0.6, 2.0)
    publish()
  }

  fun setTimeSeconds(t: Double) {
    timeSeconds = t.coerceIn(0.0, 3.0)
    publish()
  }

  fun toggleEquationsExpanded() {
    isEquationsExpanded = !isEquationsExpanded
    publish()
  }

  private fun publish() {
    _uiState.value = buildUiState()
  }

  private fun buildUiState(): KdvEquationUiState {
    val (profile, analysis) = engine.sampleKdvRegime(regime, amplitude, width, timeSeconds)
    return KdvEquationUiState(
      regime = regime,
      amplitude = amplitude,
      width = width,
      timeSeconds = timeSeconds,
      profile = profile,
      analysis = analysis,
      isEquationsExpanded = isEquationsExpanded,
    )
  }
}

class KdvEquationViewModel : ViewModel() {
  val controller = KdvEquationController()
}
