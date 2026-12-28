package com.example.ui.waves

import androidx.lifecycle.ViewModel
import com.example.physics.waves.GasShockAnalysis
import com.example.physics.waves.GasShockParameters
import com.example.physics.waves.GasShockWaveEngine
import com.example.physics.waves.ShockGasPreset
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class GasShockWavesUiState(
  val params: GasShockParameters,
  val analysis: GasShockAnalysis,
  val isEquationsExpanded: Boolean,
)

class GasShockWavesController(
  initialParameters: GasShockParameters = GasShockParameters(),
) {
  val engine = GasShockWaveEngine()
  private var params = initialParameters
  private var isEquationsExpanded = false

  private val _uiState = MutableStateFlow(buildUiState())
  val uiState: StateFlow<GasShockWavesUiState> = _uiState.asStateFlow()

  fun setGas(gas: ShockGasPreset) {
    params = params.copy(gas = gas)
    publish()
  }

  fun setUpstreamMach(mach: Double) {
    params = params.copy(upstreamMach = mach.coerceIn(1.0, 8.0))
    publish()
  }

  fun toggleEquationsExpanded() {
    isEquationsExpanded = !isEquationsExpanded
    publish()
  }

  private fun publish() {
    _uiState.value = buildUiState()
  }

  private fun buildUiState(): GasShockWavesUiState = GasShockWavesUiState(
    params = params,
    analysis = engine.analyze(params),
    isEquationsExpanded = isEquationsExpanded,
  )
}

class GasShockWavesViewModel : ViewModel() {
  val controller = GasShockWavesController()
}
