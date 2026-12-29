package com.example.ui.waves

import androidx.lifecycle.ViewModel
import com.example.physics.waves.PeriodicCrystalPreset
import com.example.physics.waves.PeriodicMediaAnalysis
import com.example.physics.waves.PeriodicMediaEngine
import com.example.physics.waves.PeriodicMediaParameters
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class PeriodicMediaUiState(
  val params: PeriodicMediaParameters,
  val analysis: PeriodicMediaAnalysis,
  val activePreset: PeriodicCrystalPreset?,
  val isEquationsExpanded: Boolean,
)

class PeriodicMediaController(
  initialParameters: PeriodicMediaParameters = PeriodicMediaParameters(),
) {
  val engine = PeriodicMediaEngine()
  private var params = initialParameters
  private var activePreset: PeriodicCrystalPreset? = PeriodicCrystalPreset.TIO2_SIO2
  private var isEquationsExpanded = false

  private val _uiState = MutableStateFlow(buildUiState())
  val uiState: StateFlow<PeriodicMediaUiState> = _uiState.asStateFlow()

  fun selectPreset(preset: PeriodicCrystalPreset) {
    activePreset = preset
    params = params.copy(
      index1 = preset.n1,
      index2 = preset.n2,
      dutyFraction1 = preset.dutyFraction1,
    )
    publish()
  }

  fun setIndex1(n1: Double) {
    activePreset = null
    params = params.copy(index1 = n1.coerceIn(1.0, 4.0))
    publish()
  }

  fun setCellCount(n: Int) {
    params = params.copy(cellCount = n.coerceIn(1, 16))
    publish()
  }

  fun setDutyFraction1(frac: Double) {
    activePreset = null
    params = params.copy(dutyFraction1 = frac.coerceIn(0.15, 0.85))
    publish()
  }

  fun setProbeOmega(omegaNorm: Double) {
    params = params.copy(normalizedFreqOmega = omegaNorm.coerceIn(0.02, 1.0))
    publish()
  }

  fun toggleEquationsExpanded() {
    isEquationsExpanded = !isEquationsExpanded
    publish()
  }

  private fun publish() {
    _uiState.value = buildUiState()
  }

  private fun buildUiState(): PeriodicMediaUiState = PeriodicMediaUiState(
    params = params,
    analysis = engine.analyze(params),
    activePreset = activePreset,
    isEquationsExpanded = isEquationsExpanded,
  )
}

class PeriodicMediaViewModel : ViewModel() {
  val controller = PeriodicMediaController()
}
