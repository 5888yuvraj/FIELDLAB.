package com.example.ui.waves

import androidx.lifecycle.ViewModel
import com.example.physics.waves.MusicalInstrumentAnalysis
import com.example.physics.waves.MusicalInstrumentModel
import com.example.physics.waves.MusicalInstrumentsEngine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class MusicalInstrumentsUiState(
  val model: MusicalInstrumentModel,
  val lengthMeters: Double,
  val tensionMultiplier: Double,
  val analysis: MusicalInstrumentAnalysis,
  val isEquationsExpanded: Boolean,
)

class MusicalInstrumentsController(
  initialModel: MusicalInstrumentModel = MusicalInstrumentModel.GUITAR,
) {
  val engine = MusicalInstrumentsEngine()
  private var model = initialModel
  private var lengthMeters = initialModel.defaultLengthMeters
  private var tensionMultiplier = 1.0
  private var isEquationsExpanded = false

  private val _uiState = MutableStateFlow(buildUiState())
  val uiState: StateFlow<MusicalInstrumentsUiState> = _uiState.asStateFlow()

  fun selectModel(next: MusicalInstrumentModel) {
    model = next
    lengthMeters = next.defaultLengthMeters
    tensionMultiplier = 1.0
    publish()
  }

  fun setLengthMeters(length: Double) {
    lengthMeters = length.coerceIn(model.minLengthMeters, model.maxLengthMeters)
    publish()
  }

  fun setTensionMultiplier(multiplier: Double) {
    tensionMultiplier = multiplier.coerceIn(0.4, 2.5)
    publish()
  }

  fun toggleEquationsExpanded() {
    isEquationsExpanded = !isEquationsExpanded
    publish()
  }

  private fun publish() {
    _uiState.value = buildUiState()
  }

  private fun buildUiState(): MusicalInstrumentsUiState = MusicalInstrumentsUiState(
    model = model,
    lengthMeters = lengthMeters,
    tensionMultiplier = tensionMultiplier,
    analysis = engine.analyze(
      model = model,
      lengthMeters = lengthMeters,
      tensionMultiplier = tensionMultiplier,
    ),
    isEquationsExpanded = isEquationsExpanded,
  )
}

class MusicalInstrumentsViewModel : ViewModel() {
  val controller = MusicalInstrumentsController()
}
