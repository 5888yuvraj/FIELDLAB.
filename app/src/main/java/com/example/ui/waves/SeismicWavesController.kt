package com.example.ui.waves

import androidx.lifecycle.ViewModel
import com.example.physics.waves.SeismicMediumPreset
import com.example.physics.waves.SeismicWaveAnalysis
import com.example.physics.waves.SeismicWaveParameters
import com.example.physics.waves.SeismicWavesEngine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class SeismicWavesUiState(
  val params: SeismicWaveParameters,
  val analysis: SeismicWaveAnalysis,
  val seismogram: DoubleArray,
  val tEndSeconds: Double,
  val isEquationsExpanded: Boolean,
)

class SeismicWavesController(
  initialParameters: SeismicWaveParameters = SeismicWaveParameters(),
) {
  val engine = SeismicWavesEngine()
  private var params = initialParameters
  private var isEquationsExpanded = false

  private val _uiState = MutableStateFlow(buildUiState())
  val uiState: StateFlow<SeismicWavesUiState> = _uiState.asStateFlow()

  fun setMedium(medium: SeismicMediumPreset) {
    params = params.copy(medium = medium)
    publish()
  }

  fun setDistanceKm(distKm: Double) {
    params = params.copy(distanceKm = distKm.coerceIn(20.0, 800.0))
    publish()
  }

  fun setFocalDepthKm(depthKm: Double) {
    params = params.copy(focalDepthKm = depthKm.coerceIn(1.0, 180.0))
    publish()
  }

  fun toggleEquationsExpanded() {
    isEquationsExpanded = !isEquationsExpanded
    publish()
  }

  private fun publish() {
    _uiState.value = buildUiState()
  }

  private fun buildUiState(): SeismicWavesUiState {
    val analysis = engine.analyze(params)
    val tEnd = (analysis.rayleighArrivalSeconds * 1.28).coerceAtLeast(25.0)
    return SeismicWavesUiState(
      params = params,
      analysis = analysis,
      seismogram = engine.sampleSeismogram(params, tEnd),
      tEndSeconds = tEnd,
      isEquationsExpanded = isEquationsExpanded,
    )
  }
}

class SeismicWavesViewModel : ViewModel() {
  val controller = SeismicWavesController()
}
