package com.example.ui.waves

import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.mutableLongStateOf
import androidx.lifecycle.ViewModel
import com.example.physics.waves.DiffractionComparisonSummary
import com.example.physics.waves.DiffractionFieldRegime
import com.example.physics.waves.DiffractionGeometry
import com.example.physics.waves.DiffractionRegime
import com.example.physics.waves.RayleighResolutionStatus
import com.example.physics.waves.WaveDiffractionEngine
import com.example.physics.waves.WaveDiffractionParameters
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.math.PI

/** Presets for W30/W35 — Diffraction of Waves (Curricula W49 & W53). */
enum class WaveDiffractionPreset(val testTag: String) {
  NARROW_SLIT("w30_preset_narrow"),
  COMPARABLE_SLIT("w30_preset_comparable"),
  WIDE_SLIT("w30_preset_wide"),
  DOUBLE_SLIT("w35_preset_double_slit"),
  MISSING_ORDER("w35_preset_missing_order"),
  CIRCULAR_AIRY("w35_preset_airy"),
  RAYLEIGH_LIMIT("w35_preset_rayleigh"),
  OBSTACLE("w30_preset_obstacle"),
  HUYGENS("w30_preset_huygens"),
  FAR_FIELD_COMPARE("w30_preset_compare"),
}

/** Quick reference configurations used to compare diffraction beam widths. */
enum class DiffractionReferenceOption(val label: String, val testTag: String) {
  WIDE("Wide", "w30_ref_wide"),
  COMPARABLE("λ≈a/2", "w30_ref_comparable"),
  NARROW("Narrow", "w30_ref_narrow"),
}

/** Validated SI ranges for W30/W35 diffraction sliders. */
object WaveDiffractionControlRanges {
  const val MIN_WAVELENGTH_M = 0.25
  const val MAX_WAVELENGTH_M = 1.50
  const val MIN_FEATURE_WIDTH_M = 0.40
  const val MAX_FEATURE_WIDTH_M = 3.50
  const val MIN_SLIT_SEPARATION_M = 0.50
  const val MAX_SLIT_SEPARATION_M = 4.50
  const val MIN_SCREEN_DISTANCE_M = 2.0
  const val MAX_SCREEN_DISTANCE_M = 60.0
  const val MIN_RAYLEIGH_DEG = 0.0
  const val MAX_RAYLEIGH_DEG = 70.0
  const val MIN_HUYGENS_COUNT = 3
  const val MAX_HUYGENS_COUNT = 21
  /** Visual propagation speed (m/s) used for smooth phase animation across wavelengths. */
  const val VISUAL_WAVE_SPEED_M_S = 1.35
}

/** Immutable UI state for W30/W35 — Diffraction of Waves. */
data class WaveDiffractionUiState(
  val playbackState: ShmPlaybackState,
  val geometry: DiffractionGeometry,
  val phaseTimeSeconds: Double,
  val wavelengthM: Double,
  val featureWidthM: Double,
  val slitSeparationM: Double,
  val screenDistanceM: Double,
  val sourceAngularSeparationDeg: Double,
  val huygensWaveletCount: Int,
  val wavelengthToWidthRatio: Double,
  val slitRatioDToA: Double,
  val diffractionRegime: DiffractionRegime,
  val fresnelNumber: Double,
  val doubleSlitArrayFresnelNumber: Double,
  val effectiveFresnelNumber: Double,
  val fieldRegime: DiffractionFieldRegime,
  val firstMinimumAngleDeg: Double?,
  val centralMaxFullWidthDeg: Double,
  val smallAngleCentralWidthDeg: Double,
  val centralMaxScreenWidthM: Double?,
  val accessibleMinimaOrders: List<Int>,
  val accessibleInterferenceOrders: List<Int>,
  val missingOrders: List<Int>,
  val doubleSlitFringeSpacingDeg: Double?,
  val doubleSlitSmallAngleFringeSpacingM: Double,
  val firstAiryDarkRingDeg: Double?,
  val airyDiscAngularDiameterDeg: Double,
  val airyDiscScreenDiameterM: Double?,
  val rayleighLimitDeg: Double?,
  val rayleighSmallAngleDeg: Double,
  val rayleighStatus: RayleighResolutionStatus,
  val rayleighSaddleRatio: Double,
  val showComparison: Boolean,
  val referenceOption: DiffractionReferenceOption,
  val referenceParameters: WaveDiffractionParameters,
  val comparison: DiffractionComparisonSummary,
  val playbackSpeed: Double,
  val isEquationsExpanded: Boolean,
  val errorMessage: String? = null,
)

/**
 * UI-independent controller managing deterministic wave-phase playback, presets,
 * reference comparison, double-slit, circular Airy/Rayleigh, and Fresnel/Fraunhofer telemetry.
 */
class WaveDiffractionController(
  initialParameters: WaveDiffractionParameters = WaveDiffractionParameters.comparableSlit(),
) {
  val engine: WaveDiffractionEngine = WaveDiffractionEngine(initialParameters)

  private val _canvasTick: MutableLongState = mutableLongStateOf(0L)
  val canvasTick: MutableLongState get() = _canvasTick

  private var playbackState: ShmPlaybackState = ShmPlaybackState.READY
  private var frameLoopActive: Boolean = false
  private var lastFrameNanos: Long = NO_FRAME_TIME
  private var lastTelemetryNanos: Long = NO_FRAME_TIME
  private var accumulatedSeconds: Double = 0.0

  private var showComparison: Boolean = true
  private var referenceOption: DiffractionReferenceOption = DiffractionReferenceOption.WIDE
  private var playbackSpeed: Double = 1.0
  private var isEquationsExpanded: Boolean = false

  private val _uiState = MutableStateFlow(buildUiState(errorMessage = null))
  val uiState: StateFlow<WaveDiffractionUiState> = _uiState.asStateFlow()

  fun start() {
    if (playbackState == ShmPlaybackState.RUNNING) return
    playbackState = ShmPlaybackState.RUNNING
    lastFrameNanos = NO_FRAME_TIME
    lastTelemetryNanos = NO_FRAME_TIME
    accumulatedSeconds = 0.0
    publishState(errorMessage = null)
  }

  fun pause() {
    if (playbackState != ShmPlaybackState.RUNNING) return
    playbackState = ShmPlaybackState.PAUSED
    lastFrameNanos = NO_FRAME_TIME
    accumulatedSeconds = 0.0
    publishState(errorMessage = null)
  }

  fun resume() {
    if (playbackState != ShmPlaybackState.PAUSED) return
    playbackState = ShmPlaybackState.RUNNING
    lastFrameNanos = NO_FRAME_TIME
    lastTelemetryNanos = NO_FRAME_TIME
    accumulatedSeconds = 0.0
    publishState(errorMessage = null)
  }

  fun reset() {
    playbackState = ShmPlaybackState.READY
    lastFrameNanos = NO_FRAME_TIME
    lastTelemetryNanos = NO_FRAME_TIME
    accumulatedSeconds = 0.0
    engine.reset()
    bumpCanvasTick()
    publishState(errorMessage = null)
  }

  fun applyPreset(preset: WaveDiffractionPreset) {
    val next = when (preset) {
      WaveDiffractionPreset.NARROW_SLIT -> {
        referenceOption = DiffractionReferenceOption.WIDE
        WaveDiffractionParameters.narrowSlit()
      }
      WaveDiffractionPreset.COMPARABLE_SLIT -> WaveDiffractionParameters.comparableSlit()
      WaveDiffractionPreset.WIDE_SLIT -> {
        referenceOption = DiffractionReferenceOption.NARROW
        WaveDiffractionParameters.wideSlit()
      }
      WaveDiffractionPreset.DOUBLE_SLIT -> WaveDiffractionParameters.doubleSlitGeneral()
      WaveDiffractionPreset.MISSING_ORDER -> WaveDiffractionParameters.doubleSlitMissingOrder()
      WaveDiffractionPreset.CIRCULAR_AIRY -> WaveDiffractionParameters.circularAiry()
      WaveDiffractionPreset.RAYLEIGH_LIMIT -> WaveDiffractionParameters.rayleighJustResolved()
      WaveDiffractionPreset.OBSTACLE -> WaveDiffractionParameters.obstacleMode()
      WaveDiffractionPreset.HUYGENS -> WaveDiffractionParameters.huygensMode()
      WaveDiffractionPreset.FAR_FIELD_COMPARE -> {
        showComparison = true
        referenceOption = DiffractionReferenceOption.WIDE
        WaveDiffractionParameters.comparableSlit()
      }
    }
    engine.configure(next)
    engine.reset()
    bumpCanvasTick()
    publishState(errorMessage = null)
  }

  fun applyParameters(
    geometry: DiffractionGeometry = engine.parameters.geometry,
    wavelengthM: Double = engine.parameters.wavelengthM,
    featureWidthM: Double = engine.parameters.featureWidthM,
    slitSeparationM: Double = engine.parameters.slitSeparationM,
    screenDistanceM: Double = engine.parameters.screenDistanceM,
    sourceAngularSeparationDeg: Double = engine.parameters.sourceAngularSeparationDeg,
    huygensWaveletCount: Int = engine.parameters.huygensWaveletCount,
  ) {
    val r = WaveDiffractionControlRanges
    val safeWidth = featureWidthM.coerceIn(r.MIN_FEATURE_WIDTH_M, r.MAX_FEATURE_WIDTH_M)
    val minSep = if (geometry == DiffractionGeometry.DOUBLE_SLIT) {
      maxOf(r.MIN_SLIT_SEPARATION_M, safeWidth)
    } else {
      r.MIN_SLIT_SEPARATION_M
    }
    val safeSep = slitSeparationM.coerceIn(minSep, r.MAX_SLIT_SEPARATION_M)
    val next = try {
      engine.parameters.copy(
        geometry = geometry,
        wavelengthM = wavelengthM.coerceIn(r.MIN_WAVELENGTH_M, r.MAX_WAVELENGTH_M),
        featureWidthM = safeWidth,
        slitSeparationM = safeSep,
        screenDistanceM = screenDistanceM.coerceIn(r.MIN_SCREEN_DISTANCE_M, r.MAX_SCREEN_DISTANCE_M),
        sourceAngularSeparationDeg = sourceAngularSeparationDeg.coerceIn(r.MIN_RAYLEIGH_DEG, r.MAX_RAYLEIGH_DEG),
        huygensWaveletCount = huygensWaveletCount.coerceIn(r.MIN_HUYGENS_COUNT, r.MAX_HUYGENS_COUNT),
      )
    } catch (e: IllegalArgumentException) {
      publishState(errorMessage = e.message ?: "Invalid parameters")
      return
    }
    engine.configure(next)
    bumpCanvasTick()
    publishState(errorMessage = null)
  }

  fun setShowComparison(show: Boolean) {
    showComparison = show
    publishState(errorMessage = null)
  }

  fun setReferenceOption(option: DiffractionReferenceOption) {
    referenceOption = option
    showComparison = true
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

  fun onFrameLoopStarted() {
    frameLoopActive = true
    lastFrameNanos = NO_FRAME_TIME
  }

  fun onFrameLoopStopped() {
    frameLoopActive = false
    lastFrameNanos = NO_FRAME_TIME
    accumulatedSeconds = 0.0
  }

  fun onVisibilityLost() {
    lastFrameNanos = NO_FRAME_TIME
    accumulatedSeconds = 0.0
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

    val frameDt = (deltaNanos / 1_000_000_000.0).coerceAtMost(MAX_FRAME_DT_SECONDS) * playbackSpeed
    accumulatedSeconds += frameDt

    var steps = 0
    var stepped = false
    while (accumulatedSeconds + ACCUMULATOR_EPS >= FIXED_DT && steps < MAX_STEPS_PER_FRAME) {
      if (!engine.step(FIXED_DT)) {
        playbackState = ShmPlaybackState.PAUSED
        accumulatedSeconds = 0.0
        publishState(errorMessage = "Paused: invalid time step")
        return
      }
      if (engine.phaseTimeSeconds >= WRAP_TIME_SECONDS) {
        engine.reset()
      }
      accumulatedSeconds -= FIXED_DT
      steps++
      stepped = true
    }
    if (accumulatedSeconds < 0.0) accumulatedSeconds = 0.0
    if (!stepped) return

    bumpCanvasTick()
    if (lastTelemetryNanos == NO_FRAME_TIME || frameTimeNanos - lastTelemetryNanos >= TELEMETRY_INTERVAL_NANOS) {
      lastTelemetryNanos = frameTimeNanos
      publishState(errorMessage = null)
    }
  }

  private fun resolveReferenceParameters(): WaveDiffractionParameters = when (referenceOption) {
    DiffractionReferenceOption.WIDE -> WaveDiffractionParameters.wideSlit()
    DiffractionReferenceOption.COMPARABLE -> WaveDiffractionParameters.comparableSlit()
    DiffractionReferenceOption.NARROW -> WaveDiffractionParameters.narrowSlit()
  }

  private fun bumpCanvasTick() {
    _canvasTick.longValue = _canvasTick.longValue + 1L
  }

  private fun publishState(errorMessage: String?) {
    _uiState.value = buildUiState(errorMessage)
  }

  private fun buildUiState(errorMessage: String?): WaveDiffractionUiState {
    val p = engine.parameters
    val ref = resolveReferenceParameters()
    val radToDeg = 180.0 / PI
    return WaveDiffractionUiState(
      playbackState = playbackState,
      geometry = p.geometry,
      phaseTimeSeconds = engine.phaseTimeSeconds,
      wavelengthM = p.wavelengthM,
      featureWidthM = p.featureWidthM,
      slitSeparationM = p.slitSeparationM,
      screenDistanceM = p.screenDistanceM,
      sourceAngularSeparationDeg = p.sourceAngularSeparationDeg,
      huygensWaveletCount = p.huygensWaveletCount,
      wavelengthToWidthRatio = p.wavelengthToWidthRatio,
      slitRatioDToA = p.slitRatioDToA,
      diffractionRegime = p.diffractionRegime,
      fresnelNumber = p.fresnelNumber,
      doubleSlitArrayFresnelNumber = p.doubleSlitArrayFresnelNumber,
      effectiveFresnelNumber = p.effectiveFresnelNumber,
      fieldRegime = p.fieldRegime,
      firstMinimumAngleDeg = p.firstMinimumAngleRad?.let { it * radToDeg },
      centralMaxFullWidthDeg = p.centralMaxFullWidthRad * radToDeg,
      smallAngleCentralWidthDeg = p.smallAngleCentralWidthRad * radToDeg,
      centralMaxScreenWidthM = p.centralMaxScreenWidthM,
      accessibleMinimaOrders = p.accessibleMinimaOrders,
      accessibleInterferenceOrders = p.accessibleInterferenceMaximaOrders(),
      missingOrders = p.missingOrders(),
      doubleSlitFringeSpacingDeg = p.doubleSlitFringeSpacingRad?.let { it * radToDeg },
      doubleSlitSmallAngleFringeSpacingM = p.doubleSlitSmallAngleFringeSpacingM,
      firstAiryDarkRingDeg = p.firstAiryDarkRingAngleRad?.let { it * radToDeg },
      airyDiscAngularDiameterDeg = p.airyDiscAngularDiameterRad * radToDeg,
      airyDiscScreenDiameterM = p.airyDiscScreenDiameterM,
      rayleighLimitDeg = p.rayleighLimitAngleRad?.let { it * radToDeg },
      rayleighSmallAngleDeg = p.rayleighSmallAngleRad * radToDeg,
      rayleighStatus = p.rayleighResolutionStatus,
      rayleighSaddleRatio = engine.rayleighSaddleToPeakRatio(),
      showComparison = showComparison,
      referenceOption = referenceOption,
      referenceParameters = ref,
      comparison = engine.compareWith(ref),
      playbackSpeed = playbackSpeed,
      isEquationsExpanded = isEquationsExpanded,
      errorMessage = errorMessage,
    )
  }

  companion object {
    const val FIXED_DT: Double = 1.0 / 120.0
    const val MAX_FRAME_DT_SECONDS: Double = 0.05
    const val MAX_STEPS_PER_FRAME: Int = 10
    private const val WRAP_TIME_SECONDS: Double = 120.0
    private const val TELEMETRY_INTERVAL_NANOS: Long = 50_000_000L
    private const val ACCUMULATOR_EPS: Double = 1e-12
    private const val NO_FRAME_TIME: Long = -1L
  }
}

/** ViewModel wrapper owning [WaveDiffractionController] across configuration changes. */
class WaveDiffractionViewModel : ViewModel() {
  val controller: WaveDiffractionController = WaveDiffractionController()
}
