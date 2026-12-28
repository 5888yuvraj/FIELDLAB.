package com.example.ui.waves

import androidx.lifecycle.ViewModel
import com.example.physics.waves.AcousticEngineeringEngine
import com.example.physics.waves.ArchitecturalAcousticsAnalysis
import com.example.physics.waves.ArchitecturalAcousticsParameters
import com.example.physics.waves.ArchitecturalRoomPreset
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class ArchitecturalAcousticsUiState(
  val params: ArchitecturalAcousticsParameters,
  val analysis: ArchitecturalAcousticsAnalysis,
  val isEquationsExpanded: Boolean,
)

class ArchitecturalAcousticsController(
  initialParameters: ArchitecturalAcousticsParameters = ArchitecturalAcousticsParameters(),
) {
  val engine = AcousticEngineeringEngine()
  private var params = initialParameters
  private var isEquationsExpanded = false

  private val _uiState = MutableStateFlow(buildUiState())
  val uiState: StateFlow<ArchitecturalAcousticsUiState> = _uiState.asStateFlow()

  fun applyPreset(preset: ArchitecturalRoomPreset) {
    params = params.copy(
      lengthM = preset.lengthM,
      widthM = preset.widthM,
      heightM = preset.heightM,
      rt60Seconds = preset.rt60Seconds,
    )
    publish()
  }

  fun setLengthM(length: Double) {
    params = params.copy(lengthM = length.coerceIn(2.5, 48.0))
    publish()
  }

  fun setWidthM(width: Double) {
    params = params.copy(widthM = width.coerceIn(2.5, 28.0))
    publish()
  }

  fun setListenerDistanceM(dist: Double) {
    params = params.copy(listenerDistanceM = dist.coerceIn(0.5, 25.0))
    publish()
  }

  fun toggleEquationsExpanded() {
    isEquationsExpanded = !isEquationsExpanded
    publish()
  }

  private fun publish() {
    _uiState.value = buildUiState()
  }

  private fun buildUiState(): ArchitecturalAcousticsUiState = ArchitecturalAcousticsUiState(
    params = params,
    analysis = engine.analyzeArchitectural(params),
    isEquationsExpanded = isEquationsExpanded,
  )
}

class ArchitecturalAcousticsViewModel : ViewModel() {
  val controller = ArchitecturalAcousticsController()
}
