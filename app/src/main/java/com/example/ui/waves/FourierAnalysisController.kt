package com.example.ui.waves

import androidx.lifecycle.ViewModel
import com.example.physics.waves.FourierAnalysisEngine
import com.example.physics.waves.FourierAnalysisResult
import com.example.physics.waves.FourierWaveform
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class FourierAnalysisUiState(
  val waveform: FourierWaveform,
  val termCount: Int,
  val result: FourierAnalysisResult,
  val isEquationsExpanded: Boolean,
)

class FourierAnalysisController(
  initialWaveform: FourierWaveform = FourierWaveform.SQUARE,
  initialTermCount: Int = 7,
) {
  val engine = FourierAnalysisEngine()
  private var waveform = initialWaveform
  private var termCount = initialTermCount
  private var isEquationsExpanded = false

  private val _uiState = MutableStateFlow(buildUiState())
  val uiState: StateFlow<FourierAnalysisUiState> = _uiState.asStateFlow()

  fun setWaveform(next: FourierWaveform) {
    waveform = next
    publish()
  }

  fun setTermCount(count: Int) {
    termCount = count.coerceIn(1, 25)
    publish()
  }

  fun toggleEquationsExpanded() {
    isEquationsExpanded = !isEquationsExpanded
    publish()
  }

  private fun publish() {
    _uiState.value = buildUiState()
  }

  private fun buildUiState(): FourierAnalysisUiState = FourierAnalysisUiState(
    waveform = waveform,
    termCount = termCount,
    result = engine.analyze(waveform, termCount),
    isEquationsExpanded = isEquationsExpanded,
  )
}

class FourierAnalysisViewModel : ViewModel() {
  val controller = FourierAnalysisController()
}
