package com.example.ui.waves

import androidx.lifecycle.ViewModel
import com.example.physics.waves.ReverberationAnalysis
import com.example.physics.waves.ReverberationParameters
import com.example.physics.waves.RoomAcousticPreset
import com.example.physics.waves.RoomAcousticsEngine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class ReverberationUiState(
  val params: ReverberationParameters,
  val analysis: ReverberationAnalysis,
  val isEquationsExpanded: Boolean,
)

class ReverberationController(
  initialParameters: ReverberationParameters = ReverberationParameters(),
) {
  val engine = RoomAcousticsEngine()
  private var params = initialParameters
  private var isEquationsExpanded = false

  private val _uiState = MutableStateFlow(buildUiState())
  val uiState: StateFlow<ReverberationUiState> = _uiState.asStateFlow()

  fun applyPreset(preset: RoomAcousticPreset) {
    params = ReverberationParameters(
      volumeM3 = preset.volumeM3,
      surfaceAreaM2 = preset.surfaceAreaM2,
      meanAbsorption = preset.meanAbsorption,
    )
    publish()
  }

  fun setVolumeM3(volume: Double) {
    params = params.copy(volumeM3 = volume.coerceIn(25.0, 30_000.0))
    publish()
  }

  fun setSurfaceAreaM2(area: Double) {
    params = params.copy(surfaceAreaM2 = area.coerceIn(50.0, 8_000.0))
    publish()
  }

  fun setMeanAbsorption(alpha: Double) {
    params = params.copy(meanAbsorption = alpha.coerceIn(0.03, 0.92))
    publish()
  }

  fun toggleEquationsExpanded() {
    isEquationsExpanded = !isEquationsExpanded
    publish()
  }

  private fun publish() {
    _uiState.value = buildUiState()
  }

  private fun buildUiState(): ReverberationUiState = ReverberationUiState(
    params = params,
    analysis = engine.analyzeReverberation(params),
    isEquationsExpanded = isEquationsExpanded,
  )
}

class ReverberationViewModel : ViewModel() {
  val controller = ReverberationController()
}
