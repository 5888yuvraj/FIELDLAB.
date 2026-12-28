package com.example.ui.waves

import androidx.lifecycle.ViewModel
import com.example.physics.waves.AcousticEngineeringEngine
import com.example.physics.waves.BarrierMaterial
import com.example.physics.waves.SoundInsulationAnalysis
import com.example.physics.waves.SoundInsulationParameters
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class SoundInsulationUiState(
  val params: SoundInsulationParameters,
  val analysis: SoundInsulationAnalysis,
  val isEquationsExpanded: Boolean,
)

class SoundInsulationController(
  initialParameters: SoundInsulationParameters = SoundInsulationParameters(),
) {
  val engine = AcousticEngineeringEngine()
  private var params = initialParameters
  private var isEquationsExpanded = false

  private val _uiState = MutableStateFlow(buildUiState())
  val uiState: StateFlow<SoundInsulationUiState> = _uiState.asStateFlow()

  fun setMaterial(material: BarrierMaterial) {
    params = params.copy(material = material)
    publish()
  }

  fun setFrequencyHz(freq: Double) {
    params = params.copy(frequencyHz = freq.coerceIn(63.0, 8000.0))
    publish()
  }

  fun setOpeningAreaFraction(fraction: Double) {
    params = params.copy(openingAreaFraction = fraction.coerceIn(0.0, 0.35))
    publish()
  }

  fun setOpeningTlDb(tl: Double) {
    params = params.copy(openingTlDb = tl.coerceIn(0.0, 45.0))
    publish()
  }

  fun toggleEquationsExpanded() {
    isEquationsExpanded = !isEquationsExpanded
    publish()
  }

  private fun publish() {
    _uiState.value = buildUiState()
  }

  private fun buildUiState(): SoundInsulationUiState = SoundInsulationUiState(
    params = params,
    analysis = engine.analyzeInsulation(params),
    isEquationsExpanded = isEquationsExpanded,
  )
}

class SoundInsulationViewModel : ViewModel() {
  val controller = SoundInsulationController()
}
