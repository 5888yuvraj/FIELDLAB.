package com.example.ui.waves

import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.mutableLongStateOf
import androidx.lifecycle.ViewModel
import com.example.physics.waves.DistanceIntensityComparison
import com.example.physics.waves.IntensityPointResult
import com.example.physics.waves.ScalingComparisonResult
import com.example.physics.waves.WaveIntensityEngine
import com.example.physics.waves.WaveIntensityParameters
import com.example.physics.waves.WaveIntensityTransportMode
import com.example.physics.waves.WaveSpreadingModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Six comparative presets for W26 Wave Intensity. */
enum class WaveIntensityPreset(val testTag: String) {
  SPHERICAL("w26_preset_spherical"),
  CYLINDRICAL("w26_preset_cylindrical"),
  PLANE("w26_preset_plane"),
  ATTENUATED("w26_preset_attenuated"),
  DENSE_WATER("w26_preset_water"),
  STANDING("w26_preset_standing"),
}

/** Validated SI control ranges for W26 Wave Intensity. */
object WaveIntensityControlRanges {
  const val MIN_POWER_W = 0.0
  const val MAX_POWER_W = 500.0
  const val MIN_DISTANCE_M = 0.5
  const val MAX_DISTANCE_M = 12.0
  const val PLOT_MIN_R_M = 0.5
  const val PLOT_MAX_R_M = 12.0
  const val MIN_PLANE_AREA_M2 = 0.5
  const val MAX_PLANE_AREA_M2 = 10.0
  const val MIN_CYL_LENGTH_M = 0.5
  const val MAX_CYL_LENGTH_M = 6.0
  const val MIN_ATTENUATION_PER_M = 0.0
  const val MAX_ATTENUATION_PER_M = 0.50
  const val MIN_DENSITY_KG_M3 = 0.5
  const val MAX_DENSITY_KG_M3 = 1200.0
  const val MIN_WAVE_SPEED_M_S = 50.0
  const val MAX_WAVE_SPEED_M_S = 2000.0
  const val MIN_AMPLITUDE_UM = 0.0
  const val MAX_AMPLITUDE_UM = 50.0
  const val MIN_FREQUENCY_HZ = 0.0
  const val MAX_FREQUENCY_HZ = 1500.0
  const val MIN_TIME_S = 0.0
  const val MAX_TIME_S = 20.0
  const val MIN_PATCH_AREA_M2 = 0.1
  const val MAX_PATCH_AREA_M2 = 5.0
}

/** Immutable UI state for W26 Wave Intensity. */
data class WaveIntensityUiState(
  val playbackState: ShmPlaybackState,
  val spreadingModel: WaveSpreadingModel,
  val transportMode: WaveIntensityTransportMode,
  val sourcePowerWatts: Double,
  val distance1M: Double,
  val distance2M: Double,
  val planeAreaM2: Double,
  val cylinderAxialLengthM: Double,
  val intensityAttenuationPerM: Double,
  val amplitudeAttenuationNpPerM: Double,
  val attenuationDbPerM: Double,
  val mediumDensityKgPerM3: Double,
  val waveSpeedMPerS: Double,
  val characteristicImpedance: Double,
  val wavelengthM: Double?,
  val amplitudeM: Double,
  val frequencyHz: Double,
  val observationTimeSeconds: Double,
  val samplePatchAreaM2: Double,
  val comparison: DistanceIntensityComparison,
  val planeWaveEnergyDensityJPerM3: Double,
  val planeWaveAverageIntensityWPerM2: Double,
  val planeWavePowerAcrossAreaWatts: Double,
  val doubleAmplitudeScaling: ScalingComparisonResult,
  val doubleFrequencyScaling: ScalingComparisonResult,
  val doubleBothScaling: ScalingComparisonResult,
  val playbackSpeed: Double,
  val wavefrontPhase: Double,
  val isEquationsExpanded: Boolean,
  val errorMessage: String? = null,
) {
  val pointAtR1: IntensityPointResult get() = comparison.first
  val pointAtR2: IntensityPointResult get() = comparison.second
}

/**
 * UI-independent controller managing wave-front animation phase and live SI readouts
 * for [WaveIntensityEngine].
 */
class WaveIntensityController(
  initialParameters: WaveIntensityParameters = WaveIntensityParameters.sphericalPointSource(),
) {
  val engine: WaveIntensityEngine = WaveIntensityEngine(initialParameters)

  private val _canvasTick: MutableLongState = mutableLongStateOf(0L)
  val canvasTick: MutableLongState get() = _canvasTick

  private var playbackState: ShmPlaybackState = ShmPlaybackState.READY
  private var frameLoopActive: Boolean = false
  private var lastFrameNanos: Long = NO_FRAME_TIME
  private var lastTelemetryNanos: Long = NO_FRAME_TIME

  private var distance1M: Double = 2.0
  private var distance2M: Double = 4.0
  private var playbackSpeed: Double = 0.75
  private var wavefrontPhaseValue: Double = 0.25
  private var isEquationsExpanded: Boolean = false

  val wavefrontPhase: Double get() = wavefrontPhaseValue

  private val _uiState = MutableStateFlow(buildUiState(errorMessage = null))
  val uiState: StateFlow<WaveIntensityUiState> = _uiState.asStateFlow()

  fun start() {
    if (playbackState == ShmPlaybackState.RUNNING) return
    playbackState = ShmPlaybackState.RUNNING
    lastFrameNanos = NO_FRAME_TIME
    lastTelemetryNanos = NO_FRAME_TIME
    publishState(errorMessage = null)
  }

  fun pause() {
    if (playbackState != ShmPlaybackState.RUNNING) return
    playbackState = ShmPlaybackState.PAUSED
    lastFrameNanos = NO_FRAME_TIME
    publishState(errorMessage = null)
  }

  fun resume() {
    if (playbackState != ShmPlaybackState.PAUSED) return
    playbackState = ShmPlaybackState.RUNNING
    lastFrameNanos = NO_FRAME_TIME
    lastTelemetryNanos = NO_FRAME_TIME
    publishState(errorMessage = null)
  }

  fun reset() {
    playbackState = ShmPlaybackState.READY
    lastFrameNanos = NO_FRAME_TIME
    lastTelemetryNanos = NO_FRAME_TIME
    wavefrontPhaseValue = 0.25
    bumpCanvasTick()
    publishState(errorMessage = null)
  }

  fun applyPreset(preset: WaveIntensityPreset) {
    val next = when (preset) {
      WaveIntensityPreset.SPHERICAL -> {
        distance1M = 2.0
        distance2M = 4.0
        WaveIntensityParameters.sphericalPointSource()
      }
      WaveIntensityPreset.CYLINDRICAL -> {
        distance1M = 2.0
        distance2M = 6.0
        WaveIntensityParameters.cylindricalLineSource()
      }
      WaveIntensityPreset.PLANE -> {
        distance1M = 2.0
        distance2M = 8.0
        WaveIntensityParameters.losslessPlaneWave()
      }
      WaveIntensityPreset.ATTENUATED -> {
        distance1M = 2.0
        distance2M = 6.0
        WaveIntensityParameters.attenuatedMedium()
      }
      WaveIntensityPreset.DENSE_WATER -> {
        distance1M = 2.0
        distance2M = 8.0
        WaveIntensityParameters.denseMediumWater()
      }
      WaveIntensityPreset.STANDING -> {
        distance1M = 2.0
        distance2M = 6.0
        WaveIntensityParameters.standingWaveZeroNet()
      }
    }
    configure(next)
  }

  fun applyParameters(
    sourcePowerWatts: Double = engine.parameters.sourcePowerWatts,
    spreadingModel: WaveSpreadingModel = engine.parameters.spreadingModel,
    transportMode: WaveIntensityTransportMode = engine.parameters.transportMode,
    planeAreaM2: Double = engine.parameters.planeAreaM2,
    cylinderAxialLengthM: Double = engine.parameters.cylinderAxialLengthM,
    intensityAttenuationPerM: Double = engine.parameters.intensityAttenuationPerM,
    mediumDensityKgPerM3: Double = engine.parameters.mediumDensityKgPerM3,
    waveSpeedMPerS: Double = engine.parameters.waveSpeedMPerS,
    amplitudeM: Double = engine.parameters.amplitudeM,
    frequencyHz: Double = engine.parameters.frequencyHz,
    observationTimeSeconds: Double = engine.parameters.observationTimeSeconds,
    samplePatchAreaM2: Double = engine.parameters.samplePatchAreaM2,
  ) {
    val r = WaveIntensityControlRanges
    val next = try {
      WaveIntensityParameters(
        sourcePowerWatts = sourcePowerWatts.coerceIn(r.MIN_POWER_W, r.MAX_POWER_W),
        spreadingModel = spreadingModel,
        transportMode = transportMode,
        planeAreaM2 = planeAreaM2.coerceIn(r.MIN_PLANE_AREA_M2, r.MAX_PLANE_AREA_M2),
        cylinderAxialLengthM = cylinderAxialLengthM.coerceIn(r.MIN_CYL_LENGTH_M, r.MAX_CYL_LENGTH_M),
        intensityAttenuationPerM = intensityAttenuationPerM.coerceIn(r.MIN_ATTENUATION_PER_M, r.MAX_ATTENUATION_PER_M),
        mediumDensityKgPerM3 = mediumDensityKgPerM3.coerceIn(r.MIN_DENSITY_KG_M3, r.MAX_DENSITY_KG_M3),
        waveSpeedMPerS = waveSpeedMPerS.coerceIn(r.MIN_WAVE_SPEED_M_S, r.MAX_WAVE_SPEED_M_S),
        amplitudeM = amplitudeM.coerceIn(r.MIN_AMPLITUDE_UM * 1e-6, r.MAX_AMPLITUDE_UM * 1e-6),
        frequencyHz = frequencyHz.coerceIn(r.MIN_FREQUENCY_HZ, r.MAX_FREQUENCY_HZ),
        observationTimeSeconds = observationTimeSeconds.coerceIn(r.MIN_TIME_S, r.MAX_TIME_S),
        samplePatchAreaM2 = samplePatchAreaM2.coerceIn(r.MIN_PATCH_AREA_M2, r.MAX_PATCH_AREA_M2),
      )
    } catch (e: IllegalArgumentException) {
      publishState(errorMessage = e.message ?: "Invalid parameters")
      return
    }
    configure(next)
  }

  fun setDistance1M(value: Double) {
    distance1M = value.coerceIn(WaveIntensityControlRanges.MIN_DISTANCE_M, WaveIntensityControlRanges.MAX_DISTANCE_M)
    bumpCanvasTick()
    publishState(errorMessage = null)
  }

  fun setDistance2M(value: Double) {
    distance2M = value.coerceIn(WaveIntensityControlRanges.MIN_DISTANCE_M, WaveIntensityControlRanges.MAX_DISTANCE_M)
    bumpCanvasTick()
    publishState(errorMessage = null)
  }

  fun setPlaybackSpeed(speed: Double) {
    playbackSpeed = speed.coerceIn(0.25, 2.5)
    _uiState.update { it.copy(playbackSpeed = playbackSpeed) }
  }

  fun toggleEquationsExpanded() {
    isEquationsExpanded = !isEquationsExpanded
    _uiState.update { it.copy(isEquationsExpanded = isEquationsExpanded) }
  }

  private fun configure(next: WaveIntensityParameters) {
    engine.configure(next)
    bumpCanvasTick()
    publishState(errorMessage = null)
  }

  fun onFrameLoopStarted() {
    frameLoopActive = true
    lastFrameNanos = NO_FRAME_TIME
  }

  fun onFrameLoopStopped() {
    frameLoopActive = false
    lastFrameNanos = NO_FRAME_TIME
  }

  fun onVisibilityLost() {
    lastFrameNanos = NO_FRAME_TIME
    if (playbackState == ShmPlaybackState.RUNNING) {
      playbackState = ShmPlaybackState.PAUSED
      publishState(errorMessage = null)
    }
  }

  fun onAnimationFrame(frameTimeNanos: Long) {
    if (!frameLoopActive || playbackState != ShmPlaybackState.RUNNING) {
      lastFrameNanos = NO_FRAME_TIME
      return
    }
    if (lastFrameNanos == NO_FRAME_TIME) {
      lastFrameNanos = frameTimeNanos
      lastTelemetryNanos = frameTimeNanos
      return
    }
    val deltaNanos = frameTimeNanos - lastFrameNanos
    lastFrameNanos = frameTimeNanos
    if (deltaNanos <= 0L) return

    val dt = (deltaNanos / 1_000_000_000.0).coerceAtMost(MAX_FRAME_DT_SECONDS)
    val speedScale = (engine.parameters.waveSpeedMPerS / 343.0).coerceIn(0.4, 2.0)
    wavefrontPhaseValue = (wavefrontPhaseValue + dt * BASE_CYCLE_HZ * playbackSpeed * speedScale) % 1.0
    if (wavefrontPhaseValue < 0.0) wavefrontPhaseValue += 1.0

    bumpCanvasTick()
    if (lastTelemetryNanos == NO_FRAME_TIME || frameTimeNanos - lastTelemetryNanos >= TELEMETRY_INTERVAL_NANOS) {
      lastTelemetryNanos = frameTimeNanos
      _uiState.update { it.copy(wavefrontPhase = wavefrontPhaseValue) }
    }
  }

  private fun bumpCanvasTick() {
    _canvasTick.longValue = _canvasTick.longValue + 1L
  }

  private fun publishState(errorMessage: String?) {
    _uiState.value = buildUiState(errorMessage)
  }

  private fun buildUiState(errorMessage: String?): WaveIntensityUiState {
    val p = engine.parameters
    return WaveIntensityUiState(
      playbackState = playbackState,
      spreadingModel = p.spreadingModel,
      transportMode = p.transportMode,
      sourcePowerWatts = p.sourcePowerWatts,
      distance1M = distance1M,
      distance2M = distance2M,
      planeAreaM2 = p.planeAreaM2,
      cylinderAxialLengthM = p.cylinderAxialLengthM,
      intensityAttenuationPerM = p.intensityAttenuationPerM,
      amplitudeAttenuationNpPerM = p.amplitudeAttenuationNpPerM,
      attenuationDbPerM = p.attenuationDbPerM,
      mediumDensityKgPerM3 = p.mediumDensityKgPerM3,
      waveSpeedMPerS = p.waveSpeedMPerS,
      characteristicImpedance = p.characteristicImpedance,
      wavelengthM = p.wavelengthM,
      amplitudeM = p.amplitudeM,
      frequencyHz = p.frequencyHz,
      observationTimeSeconds = p.observationTimeSeconds,
      samplePatchAreaM2 = p.samplePatchAreaM2,
      comparison = engine.compareDistances(distance1M, distance2M),
      planeWaveEnergyDensityJPerM3 = p.planeWaveEnergyDensityJPerM3,
      planeWaveAverageIntensityWPerM2 = p.planeWaveAverageIntensityWPerM2,
      planeWavePowerAcrossAreaWatts = p.planeWavePowerAcrossAreaWatts,
      doubleAmplitudeScaling = engine.comparePlaneWaveScaling(2.0, 1.0),
      doubleFrequencyScaling = engine.comparePlaneWaveScaling(1.0, 2.0),
      doubleBothScaling = engine.comparePlaneWaveScaling(2.0, 2.0),
      playbackSpeed = playbackSpeed,
      wavefrontPhase = wavefrontPhaseValue,
      isEquationsExpanded = isEquationsExpanded,
      errorMessage = errorMessage,
    )
  }

  companion object {
    const val BASE_CYCLE_HZ: Double = 0.55
    const val MAX_FRAME_DT_SECONDS: Double = 0.05
    private const val TELEMETRY_INTERVAL_NANOS: Long = 60_000_000L
    private const val NO_FRAME_TIME: Long = -1L
  }
}

/** ViewModel wrapper preserving [WaveIntensityController] across configuration changes. */
class WaveIntensityViewModel : ViewModel() {
  val controller: WaveIntensityController = WaveIntensityController()
}
