package com.example.ui.waves

import androidx.lifecycle.ViewModel
import com.example.physics.waves.EchoAnalysis
import com.example.physics.waves.EchoEnvironmentPreset
import com.example.physics.waves.EchoParameters
import com.example.physics.waves.RoomAcousticsEngine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class EchoesUiState(
  val params: EchoParameters,
  val analysis: EchoAnalysis,
  val isEquationsExpanded: Boolean,
)

class EchoesController(
  initialParameters: EchoParameters = EchoParameters(),
) {
  val engine = RoomAcousticsEngine()
  private var params = initialParameters
  private var isEquationsExpanded = false

  private val _uiState = MutableStateFlow(buildUiState())
  val uiState: StateFlow<EchoesUiState> = _uiState.asStateFlow()

  fun applyPreset(preset: EchoEnvironmentPreset) {
    params = params.copy(
      reflectorDistanceMeters = preset.distanceMeters,
      reflectionCoefficient = preset.reflectionCoeff,
      airTemperatureCelsius = preset.tempCelsius,
      isUnderwaterSonar = preset == EchoEnvironmentPreset.SONAR,
    )
    publish()
  }

  fun setDistanceMeters(distance: Double) {
    params = params.copy(reflectorDistanceMeters = distance.coerceIn(2.0, 350.0))
    publish()
  }

  fun setReflectionCoeff(coeff: Double) {
    params = params.copy(reflectionCoefficient = coeff.coerceIn(0.10, 0.95))
    publish()
  }

  fun setTemperatureCelsius(temp: Double) {
    params = params.copy(airTemperatureCelsius = temp.coerceIn(-20.0, 45.0))
    publish()
  }

  fun setUnderwater(underwater: Boolean) {
    params = params.copy(isUnderwaterSonar = underwater)
    publish()
  }

  fun toggleEquationsExpanded() {
    isEquationsExpanded = !isEquationsExpanded
    publish()
  }

  private fun publish() {
    _uiState.value = buildUiState()
  }

  private fun buildUiState(): EchoesUiState = EchoesUiState(
    params = params,
    analysis = engine.analyzeEcho(params),
    isEquationsExpanded = isEquationsExpanded,
  )
}

class EchoesViewModel : ViewModel() {
  val controller = EchoesController()
}
