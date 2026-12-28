package com.example.ui.waves

import androidx.lifecycle.ViewModel
import com.example.physics.waves.AirColumnEngine
import com.example.physics.waves.OrganPipeAnalysis
import com.example.physics.waves.OrganPipeParameters
import com.example.physics.waves.OrganPipeType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class OrganPipesUiState(
  val params: OrganPipeParameters,
  val analysis: OrganPipeAnalysis,
  val isEquationsExpanded: Boolean,
)

class OrganPipesController(
  initialParameters: OrganPipeParameters = OrganPipeParameters(),
) {
  val engine = AirColumnEngine()
  private var params = initialParameters
  private var isEquationsExpanded = false

  private val _uiState = MutableStateFlow(buildUiState())
  val uiState: StateFlow<OrganPipesUiState> = _uiState.asStateFlow()

  fun setPipeType(type: OrganPipeType) {
    params = params.copy(pipeType = type)
    publish()
  }

  fun setPipeLengthMeters(length: Double) {
    params = params.copy(pipeLengthMeters = length.coerceIn(0.20, 2.00))
    publish()
  }

  fun setPipeRadiusMeters(radius: Double) {
    params = params.copy(pipeRadiusMeters = radius.coerceIn(0.005, 0.08))
    publish()
  }

  fun setSelectedHarmonicIndex(index: Int) {
    params = params.copy(selectedHarmonicIndex = index.coerceIn(0, 5))
    publish()
  }

  fun toggleEquationsExpanded() {
    isEquationsExpanded = !isEquationsExpanded
    publish()
  }

  private fun publish() {
    _uiState.value = buildUiState()
  }

  private fun buildUiState(): OrganPipesUiState = OrganPipesUiState(
    params = params,
    analysis = engine.analyzeOrganPipe(params),
    isEquationsExpanded = isEquationsExpanded,
  )
}

class OrganPipesViewModel : ViewModel() {
  val controller = OrganPipesController()
}
