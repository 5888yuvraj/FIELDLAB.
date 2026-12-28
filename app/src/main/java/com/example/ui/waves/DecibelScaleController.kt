package com.example.ui.waves

import androidx.lifecycle.ViewModel
import com.example.physics.waves.DecibelQuantityKind
import com.example.physics.waves.DecibelScaleAnalysis
import com.example.physics.waves.DecibelScaleEngine
import com.example.physics.waves.DecibelScaleParameters
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class DecibelScaleUiState(
  val params: DecibelScaleParameters,
  val analysis: DecibelScaleAnalysis,
  val isEquationsExpanded: Boolean,
)

class DecibelScaleController(
  initialParameters: DecibelScaleParameters = DecibelScaleParameters(),
) {
  val engine = DecibelScaleEngine(initialParameters)

  private var isEquationsExpanded = false
  private val _uiState = MutableStateFlow(buildUiState())
  val uiState: StateFlow<DecibelScaleUiState> = _uiState.asStateFlow()

  fun setKind(kind: DecibelQuantityKind) {
    engine.updateParameters(engine.parameters.copy(kind = kind))
    publish()
  }

  fun setLevelDb(levelDb: Double) {
    engine.updateParameters(engine.parameters.copy(levelDb = levelDb.coerceIn(-20.0, 140.0)))
    publish()
  }

  fun setSecondaryLevelDb(levelDb: Double) {
    engine.updateParameters(engine.parameters.copy(secondaryLevelDb = levelDb.coerceIn(0.0, 140.0)))
    publish()
  }

  fun applyStepDelta(deltaDb: Double) {
    setLevelDb(engine.parameters.levelDb + deltaDb)
  }

  fun reset() {
    engine.updateParameters(DecibelScaleParameters())
    publish()
  }

  fun toggleEquationsExpanded() {
    isEquationsExpanded = !isEquationsExpanded
    publish()
  }

  private fun publish() {
    _uiState.value = buildUiState()
  }

  private fun buildUiState(): DecibelScaleUiState = DecibelScaleUiState(
    params = engine.parameters,
    analysis = engine.analyze(),
    isEquationsExpanded = isEquationsExpanded,
  )
}

class DecibelScaleViewModel : ViewModel() {
  val controller = DecibelScaleController()
}
