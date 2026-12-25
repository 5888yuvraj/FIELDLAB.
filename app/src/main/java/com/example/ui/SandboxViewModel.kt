package com.example.ui

import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.mutableLongStateOf
import androidx.lifecycle.ViewModel
import com.example.physics.Camera2D
import com.example.physics.DEFAULT_SOFTENING_EPSILON
import com.example.physics.DynamicParticle
import com.example.physics.HitTarget
import com.example.physics.IntegratorType
import com.example.physics.InteractionTool
import com.example.physics.PhysicsEngine
import com.example.physics.PresetConfig
import com.example.physics.PresetId
import com.example.physics.Presets
import com.example.physics.SimulationController
import com.example.physics.SimulationSnapshot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class SandboxUiState(
  val activePreset: PresetId = PresetId.CYCLOTRON_ORBIT,
  val activeTool: InteractionTool = InteractionTool.SELECT_MOVE,
  val isRunning: Boolean = true,
  val timeScale: Float = 1.0f,
  val integrator: IntegratorType = IntegratorType.BORIS,
  val showEFieldGrid: Boolean = false,
  val showVelocityVectors: Boolean = true,
  val showForceVectors: Boolean = true,
  val eGridSpacingPx: Float = 44f,
  val trailLength: Int = 480,
  val softeningEpsilon: Double = DEFAULT_SOFTENING_EPSILON,
  val showHud: Boolean = true,
  val showSettingsSheet: Boolean = false,
  val launchPositiveCharge: Boolean = true,
  val bZonePositiveOut: Boolean = true,
  val eZoneStrength: Double = 0.25,
  val bZoneStrength: Double = 0.20,
  val pointChargeMagnitude: Double = 5.0e-11,
  val fps: Double = 0.0,
  val snapshot: SimulationSnapshot = SimulationSnapshot(
    simulationTime = 0.0,
    stepCount = 0L,
    activeParticleCount = 0,
    totalObjectCount = 0,
    selectedParticleId = null,
    selectedParticleKE = null,
    selectedParticleSpeed = null,
    selectedParticleCharge = null,
    selectedObjectLabel = null,
    integrator = IntegratorType.BORIS,
    lastSubstepsMax = 1,
    totalKineticEnergy = 0.0,
  ),
)

/**
 * Owns the pure [PhysicsEngine], [SimulationController], and [Camera2D] instances.
 *
 * Frame-rate rendering reads [canvasTick] strictly inside the Compose `Canvas` DrawScope,
 * while [uiState] telemetry emits at ~12 Hz to eliminate per-frame UI recompositions.
 */
class SandboxViewModel : ViewModel() {
  val engine = PhysicsEngine(
    softeningEpsilon = DEFAULT_SOFTENING_EPSILON,
    integratorType = IntegratorType.BORIS,
    maxTrailLength = 480,
  )
  val controller = SimulationController(engine)
  val camera = Camera2D()

  /** Observed strictly inside the Canvas draw lambda to trigger invalidation without recomposition. */
  val canvasTick: MutableLongState = mutableLongStateOf(0L)

  var selectedTarget: HitTarget? = null
    private set

  private var currentPresetConfig: PresetConfig = Presets.load(engine, PresetId.CYCLOTRON_ORBIT)
  private var hasFittedInitialCamera = false

  private val _uiState = MutableStateFlow(SandboxUiState())
  val uiState: StateFlow<SandboxUiState> = _uiState.asStateFlow()

  init {
    selectPreset(PresetId.CYCLOTRON_ORBIT, refitCamera = false)
  }

  fun onCanvasViewportChanged(widthPx: Double, heightPx: Double, density: Double) {
    camera.setViewport(widthPx, heightPx, density)
    if (!hasFittedInitialCamera && widthPx > 10.0 && heightPx > 10.0) {
      hasFittedInitialCamera = true
      resetCameraToPreset()
      bumpCanvas()
    }
  }

  fun selectPreset(presetId: PresetId, refitCamera: Boolean = true) {
    currentPresetConfig = Presets.load(engine, presetId)
    controller.resetTiming()
    // Pre-select the first particle so KE telemetry is immediately informative.
    val firstParticle = engine.particles.firstOrNull()
    selectedTarget = firstParticle?.let {
      val sign = if (it.q >= 0.0) "+" else "-"
      HitTarget.Particle(it.id, "Particle ($sign)")
    }

    if (refitCamera && camera.viewportWidth > 10.0 && camera.viewportHeight > 10.0) {
      resetCameraToPreset()
    } else if (refitCamera) {
      hasFittedInitialCamera = false
    }

    _uiState.update {
      it.copy(
        activePreset = presetId,
        showEFieldGrid = currentPresetConfig.defaultShowEGrid,
        showVelocityVectors = currentPresetConfig.defaultShowVelocity,
        showForceVectors = currentPresetConfig.defaultShowForce,
        softeningEpsilon = engine.softeningEpsilon,
      )
    }
    publishTelemetryNow()
    bumpCanvas()
  }

  fun resetPreset() {
    selectPreset(_uiState.value.activePreset, refitCamera = true)
  }

  fun resetCameraToPreset() {
    camera.fitSpan(
      currentPresetConfig.recommendedCenterX,
      currentPresetConfig.recommendedCenterY,
      currentPresetConfig.recommendedSpanMeters,
    )
    bumpCanvas()
  }

  fun zoomBy(factor: Double) {
    camera.zoomAtCenter(factor)
    bumpCanvas()
  }

  fun selectTool(tool: InteractionTool) {
    _uiState.update { it.copy(activeTool = tool) }
    bumpCanvas()
  }

  fun togglePlayPause() {
    val running = controller.togglePlayPause()
    _uiState.update { it.copy(isRunning = running) }
    publishTelemetryNow()
  }

  fun singleStep() {
    if (controller.isRunning) {
      controller.pause()
    }
    controller.singleStep()
    _uiState.update { it.copy(isRunning = false) }
    publishTelemetryNow()
    bumpCanvas()
  }

  fun setTimeScale(scale: Float) {
    val clamped = scale.coerceIn(
      SimulationController.MIN_TIME_SCALE.toFloat(),
      SimulationController.MAX_TIME_SCALE.toFloat(),
    )
    controller.timeScale = clamped.toDouble()
    _uiState.update { it.copy(timeScale = clamped) }
  }

  fun setIntegrator(type: IntegratorType) {
    engine.integratorType = type
    _uiState.update { it.copy(integrator = type) }
    publishTelemetryNow()
  }

  fun clearTrails() {
    engine.clearTrails()
    bumpCanvas()
  }

  fun setShowEFieldGrid(show: Boolean) {
    _uiState.update { it.copy(showEFieldGrid = show) }
    bumpCanvas()
  }

  fun setShowVelocityVectors(show: Boolean) {
    _uiState.update { it.copy(showVelocityVectors = show) }
    bumpCanvas()
  }

  fun setShowForceVectors(show: Boolean) {
    _uiState.update { it.copy(showForceVectors = show) }
    bumpCanvas()
  }

  fun setEGridSpacingPx(spacing: Float) {
    _uiState.update { it.copy(eGridSpacingPx = spacing.coerceIn(28f, 96f)) }
    bumpCanvas()
  }

  fun setTrailLength(length: Int) {
    val clamped = length.coerceIn(60, 1200)
    engine.maxTrailLength = clamped
    _uiState.update { it.copy(trailLength = clamped) }
    bumpCanvas()
  }

  fun setSofteningEpsilon(epsilon: Double) {
    engine.softeningEpsilon = epsilon
    _uiState.update { it.copy(softeningEpsilon = engine.softeningEpsilon) }
    bumpCanvas()
  }

  fun setLaunchPositiveCharge(positive: Boolean) {
    _uiState.update { it.copy(launchPositiveCharge = positive) }
  }

  fun setBZonePositiveOut(positiveOut: Boolean) {
    _uiState.update { it.copy(bZonePositiveOut = positiveOut) }
  }

  fun setShowSettingsSheet(show: Boolean) {
    _uiState.update { it.copy(showSettingsSheet = show) }
  }

  fun toggleHudVisibility() {
    _uiState.update { it.copy(showHud = !it.showHud) }
  }

  fun selectTarget(target: HitTarget?) {
    selectedTarget = target
    publishTelemetryNow()
    bumpCanvas()
  }

  fun onSceneMutated() {
    publishTelemetryNow()
    bumpCanvas()
  }

  fun onVisibilityLost() {
    controller.onVisibilityLost()
  }

  fun onAnimationFrame(frameTimeNanos: Long) {
    val steps = controller.onFrameNanos(frameTimeNanos)
    if (steps > 0) {
      bumpCanvas()
    }
    if (controller.shouldEmitHudUpdate(frameTimeNanos)) {
      publishTelemetryNow()
    }
  }

  fun bumpCanvas() {
    canvasTick.longValue = canvasTick.longValue + 1L
  }

  fun launchParticle(wx: Double, wy: Double, vx: Double, vy: Double) {
    val positive = _uiState.value.launchPositiveCharge
    val q = if (positive) 1.0e-6 else -1.0e-6
    val color = if (positive) 0xFFFB7185L else 0xFF22D3EEL
    val id = engine.nextId("p")
    val particle = DynamicParticle(
      id = id,
      x = wx,
      y = wy,
      vx = vx,
      vy = vy,
      q = q,
      m = 1.0e-8,
      colorArgb = color,
      trailCapacity = engine.maxTrailLength,
    )
    if (engine.addParticle(particle)) {
      selectedTarget = HitTarget.Particle(id, if (positive) "Particle (+)" else "Particle (−)")
      onSceneMutated()
    }
  }

  fun publishTelemetryNow() {
    val selTarget = selectedTarget
    var selectedParticle: DynamicParticle? = null
    if (selTarget is HitTarget.Particle) {
      selectedParticle = engine.particles.firstOrNull { it.id == selTarget.id && it.active }
      if (selectedParticle == null) {
        selectedTarget = null
      }
    } else if (selTarget != null) {
      val stillExists = when (selTarget) {
        is HitTarget.Charge -> engine.pointCharges.any { it.id == selTarget.id }
        is HitTarget.EFieldZone -> engine.electricFieldRegions.any { it.id == selTarget.id }
        is HitTarget.BFieldZone -> engine.magneticFieldRegions.any { it.id == selTarget.id }
        is HitTarget.Particle -> false
      }
      if (!stillExists) selectedTarget = null
    }

    val snapshot = SimulationSnapshot(
      simulationTime = engine.simulationTime,
      stepCount = engine.stepCount,
      activeParticleCount = engine.activeParticleCount(),
      totalObjectCount = engine.totalObjectCount(),
      selectedParticleId = selectedParticle?.id,
      selectedParticleKE = selectedParticle?.kineticEnergy(),
      selectedParticleSpeed = selectedParticle?.speed(),
      selectedParticleCharge = selectedParticle?.q,
      selectedObjectLabel = selectedTarget?.label,
      integrator = engine.integratorType,
      lastSubstepsMax = engine.lastMaxSubsteps,
      totalKineticEnergy = engine.totalKineticEnergy(),
    )

    _uiState.update {
      it.copy(
        fps = controller.fps,
        isRunning = controller.isRunning,
        snapshot = snapshot,
      )
    }
  }
}
