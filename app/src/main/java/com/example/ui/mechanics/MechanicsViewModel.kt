package com.example.ui.mechanics

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import com.example.physics.mechanics.CircularLabParams
import com.example.physics.mechanics.CircularSnapshot
import com.example.physics.mechanics.DistanceDisplacementParams
import com.example.physics.mechanics.KinematicsLabEngine
import com.example.physics.mechanics.LabMetricValue
import com.example.physics.mechanics.LinearKinematicsParams
import com.example.physics.mechanics.MechanicsResult
import com.example.physics.mechanics.MotionSnapshot
import com.example.physics.mechanics.MultiDKinematicsParams
import com.example.physics.mechanics.PolarLabParams
import com.example.physics.mechanics.PolarSnapshot
import com.example.physics.mechanics.ProjectileLabParams
import com.example.physics.mechanics.RelativeMotionParams
import com.example.physics.mechanics.SolutionOrigin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.math.PI
import kotlin.math.asin

/** Unified render payload produced for the active [MechanicsMode]. */
@Immutable
data class MechanicsDisplaySnapshot(
  val motion: MotionSnapshot? = null,
  val circular: CircularSnapshot? = null,
  val polar: PolarSnapshot? = null,
  val metrics: List<LabMetricValue> = emptyList(),
  val regimeLabel: String = "READY",
  val interpretation: String = "",
  val edgeNote: String? = null,
  val origin: SolutionOrigin = SolutionOrigin.EXACT_ANALYTICAL,
  val tProbeS: Double = 0.0,
  val tMaxS: Double = 10.0,
  val errorMessage: String? = null,
)

/** Complete immutable state for the Mechanics (`M-A` Kinematics) workspace. */
@Immutable
data class MechanicsUiState(
  val distanceParams: DistanceDisplacementParams = DistanceDisplacementParams(),
  val linearParams: LinearKinematicsParams = LinearKinematicsParams(),
  val freeFallParams: LinearKinematicsParams = LinearKinematicsParams(
    x0M = 12.0,
    v0MPerS = 18.0,
    accelMPerS2 = -9.80665,
    tMaxS = 4.5,
    tProbeS = 1.84,
  ),
  val relativeParams: RelativeMotionParams = RelativeMotionParams(),
  val multiDParams: MultiDKinematicsParams = MultiDKinematicsParams(),
  val projectileParams: ProjectileLabParams = ProjectileLabParams(),
  val horizontalProjectileParams: ProjectileLabParams = ProjectileLabParams(
    launchSpeedMPerS = 18.0,
    launchAngleDeg = 0.0,
    launchHeightM = 25.0,
    compareDrag = false,
    compareComplementary = false,
  ),
  val circularParams: CircularLabParams = CircularLabParams(),
  val polarParams: PolarLabParams = PolarLabParams(),
)

/**
 * Pure Kotlin/AndroidX ViewModel driving all 20 concepts (`M1–M20`) in the Mechanics workspace
 * via [KinematicsLabEngine]. Inputs are strictly clamped to safe physical ranges.
 */
class MechanicsWorkspaceViewModel : ViewModel() {

  private val _uiState = MutableStateFlow(MechanicsUiState())
  val uiState: StateFlow<MechanicsUiState> = _uiState.asStateFlow()

  fun evaluate(mode: MechanicsMode, state: MechanicsUiState): MechanicsDisplaySnapshot {
    return when (mode) {
      MechanicsMode.DISTANCE_DISPLACEMENT ->
        wrapMotion(KinematicsLabEngine.evaluateDistanceDisplacement(state.distanceParams))

      MechanicsMode.SPEED_VELOCITY,
      MechanicsMode.ACCELERATION,
      MechanicsMode.UNIFORM_MOTION,
      MechanicsMode.NON_UNIFORM_MOTION,
      MechanicsMode.POSITION_TIME_GRAPH,
      MechanicsMode.VELOCITY_TIME_GRAPH,
      MechanicsMode.ACCELERATION_TIME_GRAPH,
      MechanicsMode.EQUATIONS_OF_MOTION,
      -> wrapMotion(KinematicsLabEngine.evaluateLinearMotion(mode.curriculumId, state.linearParams))

      MechanicsMode.MOTION_1D ->
        wrapMotion(KinematicsLabEngine.evaluateLinearMotion("M11", state.freeFallParams))

      MechanicsMode.RELATIVE_MOTION ->
        wrapMotion(KinematicsLabEngine.evaluateRelativeMotion(state.relativeParams))

      MechanicsMode.MOTION_2D,
      MechanicsMode.MOTION_3D,
      -> wrapMotion(KinematicsLabEngine.evaluateMultiDMotion(mode.curriculumId, state.multiDParams))

      MechanicsMode.PROJECTILE_MOTION,
      MechanicsMode.OBLIQUE_PROJECTILE,
      -> wrapMotion(KinematicsLabEngine.evaluateProjectile(mode.curriculumId, state.projectileParams))

      MechanicsMode.HORIZONTAL_PROJECTILE ->
        wrapMotion(KinematicsLabEngine.evaluateProjectile("M15", state.horizontalProjectileParams))

      MechanicsMode.CIRCULAR_MOTION,
      MechanicsMode.UNIFORM_CIRCULAR_MOTION,
      MechanicsMode.NON_UNIFORM_CIRCULAR_MOTION,
      -> wrapCircular(KinematicsLabEngine.evaluateCircular(mode.curriculumId, state.circularParams))

      MechanicsMode.POLAR_COORDINATES ->
        wrapPolar(KinematicsLabEngine.evaluatePolar(state.polarParams))
    }
  }

  fun updateDistance(transform: (DistanceDisplacementParams) -> DistanceDisplacementParams) {
    _uiState.update { state ->
      val next = transform(state.distanceParams)
      state.copy(
        distanceParams = next.copy(
          outDistanceM = next.outDistanceM.coerceIn(0.0, 200.0),
          returnDistanceM = next.returnDistanceM.coerceIn(0.0, 200.0),
          lateralOffsetM = next.lateralOffsetM.coerceIn(-120.0, 120.0),
          durationS = next.durationS.coerceIn(1.0, 60.0),
        ),
      )
    }
  }

  fun updateLinear(transform: (LinearKinematicsParams) -> LinearKinematicsParams) {
    _uiState.update { state ->
      val next = transform(state.linearParams)
      val tMax = next.tMaxS.coerceIn(2.0, 20.0)
      state.copy(
        linearParams = next.copy(
          x0M = next.x0M.coerceIn(-50.0, 50.0),
          v0MPerS = next.v0MPerS.coerceIn(-20.0, 20.0),
          accelMPerS2 = next.accelMPerS2.coerceIn(-10.0, 10.0),
          jerkMPerS3 = next.jerkMPerS3.coerceIn(-2.0, 2.0),
          waveAmpM = next.waveAmpM.coerceIn(0.0, 30.0),
          waveFreqHz = next.waveFreqHz.coerceIn(0.05, 1.0),
          tMaxS = tMax,
          tProbeS = next.tProbeS.coerceIn(0.0, tMax),
        ),
      )
    }
  }

  fun updateFreeFall(transform: (LinearKinematicsParams) -> LinearKinematicsParams) {
    _uiState.update { state ->
      val next = transform(state.freeFallParams)
      val tMax = next.tMaxS.coerceIn(1.5, 12.0)
      state.copy(
        freeFallParams = next.copy(
          x0M = next.x0M.coerceIn(0.0, 80.0),
          v0MPerS = next.v0MPerS.coerceIn(-25.0, 35.0),
          tMaxS = tMax,
          tProbeS = next.tProbeS.coerceIn(0.0, tMax),
        ),
      )
    }
  }

  fun updateRelative(transform: (RelativeMotionParams) -> RelativeMotionParams) {
    _uiState.update { state ->
      val next = transform(state.relativeParams)
      val tMax = next.tMaxS.coerceIn(2.0, 40.0)
      state.copy(
        relativeParams = next.copy(
          bodySpeedMPerS = next.bodySpeedMPerS.coerceIn(0.5, 20.0),
          bodyAngleDeg = next.bodyAngleDeg.coerceIn(0.0, 180.0),
          frameSpeedMPerS = next.frameSpeedMPerS.coerceIn(0.0, 15.0),
          frameAngleDeg = next.frameAngleDeg.coerceIn(-90.0, 90.0),
          riverWidthM = next.riverWidthM.coerceIn(10.0, 150.0),
          tMaxS = tMax,
          tProbeS = next.tProbeS.coerceIn(0.0, tMax),
        ),
      )
    }
  }

  fun updateMultiD(transform: (MultiDKinematicsParams) -> MultiDKinematicsParams) {
    _uiState.update { state ->
      val next = transform(state.multiDParams)
      val tMax = next.tMaxS.coerceIn(2.0, 16.0)
      state.copy(
        multiDParams = next.copy(
          v0XMPerS = next.v0XMPerS.coerceIn(-20.0, 20.0),
          v0YMPerS = next.v0YMPerS.coerceIn(-20.0, 20.0),
          aXMPerS2 = next.aXMPerS2.coerceIn(-8.0, 8.0),
          aYMPerS2 = next.aYMPerS2.coerceIn(-8.0, 8.0),
          helixRadiusM = next.helixRadiusM.coerceIn(1.0, 12.0),
          helixOmegaRadPerS = next.helixOmegaRadPerS.coerceIn(0.2, 4.0),
          helixVzMPerS = next.helixVzMPerS.coerceIn(-6.0, 6.0),
          tMaxS = tMax,
          tProbeS = next.tProbeS.coerceIn(0.0, tMax),
        ),
      )
    }
  }

  fun updateProjectile(
    isHorizontal: Boolean,
    transform: (ProjectileLabParams) -> ProjectileLabParams,
  ) {
    _uiState.update { state ->
      val base = if (isHorizontal) state.horizontalProjectileParams else state.projectileParams
      val next = transform(base)
      val clamped = next.copy(
        launchSpeedMPerS = next.launchSpeedMPerS.coerceIn(2.0, 60.0),
        launchAngleDeg = if (isHorizontal) 0.0 else next.launchAngleDeg.coerceIn(5.0, 85.0),
        launchHeightM = if (isHorizontal) next.launchHeightM.coerceIn(2.0, 100.0) else next.launchHeightM.coerceIn(0.0, 60.0),
        gravityMPerS2 = next.gravityMPerS2.coerceIn(1.0, 25.0),
        massKg = next.massKg.coerceIn(0.2, 20.0),
        quadraticDragCoeffKgPerM = next.quadraticDragCoeffKgPerM.coerceIn(0.0, 0.25),
        tProbeFraction = next.tProbeFraction.coerceIn(0.0, 1.0),
      )
      if (isHorizontal) {
        state.copy(horizontalProjectileParams = clamped)
      } else {
        state.copy(projectileParams = clamped)
      }
    }
  }

  fun updateCircular(transform: (CircularLabParams) -> CircularLabParams) {
    _uiState.update { state ->
      val next = transform(state.circularParams)
      val tMax = next.tMaxS.coerceIn(2.0, 16.0)
      state.copy(
        circularParams = next.copy(
          radiusM = next.radiusM.coerceIn(1.0, 12.0),
          omega0RadPerS = next.omega0RadPerS.coerceIn(-4.0, 4.0),
          alphaRadPerS2 = next.alphaRadPerS2.coerceIn(-2.0, 2.0),
          tMaxS = tMax,
          tProbeS = next.tProbeS.coerceIn(0.0, tMax),
        ),
      )
    }
  }

  fun updatePolar(transform: (PolarLabParams) -> PolarLabParams) {
    _uiState.update { state ->
      val next = transform(state.polarParams)
      val tMax = next.tMaxS.coerceIn(2.0, 12.0)
      state.copy(
        polarParams = next.copy(
          r0M = next.r0M.coerceIn(0.0, 8.0),
          rDotMPerS = next.rDotMPerS.coerceIn(-2.5, 3.0),
          rDDotMPerS2 = next.rDDotMPerS2.coerceIn(-1.5, 1.5),
          thetaDotRadPerS = next.thetaDotRadPerS.coerceIn(-3.0, 3.0),
          thetaDDotRadPerS2 = next.thetaDDotRadPerS2.coerceIn(-1.5, 1.5),
          tMaxS = tMax,
          tProbeS = next.tProbeS.coerceIn(0.0, tMax),
        ),
      )
    }
  }

  /** Updates the active probe fraction `[0, 1]` used by playback and the time scrubber. */
  fun setProbeFraction(mode: MechanicsMode, fraction: Float) {
    val f = fraction.toDouble().coerceIn(0.0, 1.0)
    when (mode) {
      MechanicsMode.DISTANCE_DISPLACEMENT -> Unit
      MechanicsMode.SPEED_VELOCITY,
      MechanicsMode.ACCELERATION,
      MechanicsMode.UNIFORM_MOTION,
      MechanicsMode.NON_UNIFORM_MOTION,
      MechanicsMode.POSITION_TIME_GRAPH,
      MechanicsMode.VELOCITY_TIME_GRAPH,
      MechanicsMode.ACCELERATION_TIME_GRAPH,
      MechanicsMode.EQUATIONS_OF_MOTION,
      -> updateLinear { it.copy(tProbeS = f * it.tMaxS) }

      MechanicsMode.MOTION_1D -> updateFreeFall { it.copy(tProbeS = f * it.tMaxS) }
      MechanicsMode.RELATIVE_MOTION -> updateRelative { it.copy(tProbeS = f * it.tMaxS) }
      MechanicsMode.MOTION_2D,
      MechanicsMode.MOTION_3D,
      -> updateMultiD { it.copy(tProbeS = f * it.tMaxS) }

      MechanicsMode.PROJECTILE_MOTION,
      MechanicsMode.OBLIQUE_PROJECTILE,
      -> updateProjectile(isHorizontal = false) { it.copy(tProbeFraction = f) }

      MechanicsMode.HORIZONTAL_PROJECTILE ->
        updateProjectile(isHorizontal = true) { it.copy(tProbeFraction = f) }

      MechanicsMode.CIRCULAR_MOTION,
      MechanicsMode.UNIFORM_CIRCULAR_MOTION,
      MechanicsMode.NON_UNIFORM_CIRCULAR_MOTION,
      -> updateCircular { it.copy(tProbeS = f * it.tMaxS) }

      MechanicsMode.POLAR_COORDINATES -> updatePolar { it.copy(tProbeS = f * it.tMaxS) }
    }
  }

  fun applyPreset(mode: MechanicsMode, preset: MechanicsPreset) {
    when (preset) {
      MechanicsPreset.UNIDIRECTIONAL ->
        updateDistance { it.copy(outDistanceM = 80.0, returnDistanceM = 0.0, lateralOffsetM = 0.0) }
      MechanicsPreset.OUT_AND_BACK ->
        updateDistance { it.copy(outDistanceM = 60.0, returnDistanceM = 35.0, lateralOffsetM = 0.0) }
      MechanicsPreset.CLOSED_LOOP ->
        updateDistance { it.copy(outDistanceM = 50.0, returnDistanceM = 50.0, lateralOffsetM = 0.0) }
      MechanicsPreset.ZERO_DRIFT -> updateRelative { p ->
        val ratio = (p.frameSpeedMPerS / p.bodySpeedMPerS.coerceAtLeast(0.5)).coerceIn(0.0, 0.99)
        val angleDeg = 90.0 + asin(ratio) * 180.0 / PI
        p.copy(bodyAngleDeg = angleDeg, frameAngleDeg = 0.0)
      }
      MechanicsPreset.STRAIGHT_AIM ->
        updateRelative { it.copy(bodyAngleDeg = 90.0, frameAngleDeg = 0.0) }
      MechanicsPreset.DOWNSTREAM ->
        updateRelative { it.copy(bodyAngleDeg = 45.0, frameAngleDeg = 0.0) }
      MechanicsPreset.EARTH_G ->
        updateProjectile(isHorizontal = mode == MechanicsMode.HORIZONTAL_PROJECTILE) {
          it.copy(gravityMPerS2 = 9.80665)
        }
      MechanicsPreset.MOON_G ->
        updateProjectile(isHorizontal = mode == MechanicsMode.HORIZONTAL_PROJECTILE) {
          it.copy(gravityMPerS2 = 1.62)
        }
      MechanicsPreset.MARS_G ->
        updateProjectile(isHorizontal = mode == MechanicsMode.HORIZONTAL_PROJECTILE) {
          it.copy(gravityMPerS2 = 3.72)
        }
      MechanicsPreset.ANGLE_45 ->
        updateProjectile(isHorizontal = false) { it.copy(launchAngleDeg = 45.0, launchHeightM = 0.0) }
    }
  }

  fun resetMode(mode: MechanicsMode) {
    val defaults = MechanicsUiState()
    _uiState.update { state ->
      when (mode) {
        MechanicsMode.DISTANCE_DISPLACEMENT -> state.copy(distanceParams = defaults.distanceParams)
        MechanicsMode.SPEED_VELOCITY,
        MechanicsMode.ACCELERATION,
        MechanicsMode.UNIFORM_MOTION,
        MechanicsMode.NON_UNIFORM_MOTION,
        MechanicsMode.POSITION_TIME_GRAPH,
        MechanicsMode.VELOCITY_TIME_GRAPH,
        MechanicsMode.ACCELERATION_TIME_GRAPH,
        MechanicsMode.EQUATIONS_OF_MOTION,
        -> state.copy(linearParams = defaults.linearParams)
        MechanicsMode.MOTION_1D -> state.copy(freeFallParams = defaults.freeFallParams)
        MechanicsMode.RELATIVE_MOTION -> state.copy(relativeParams = defaults.relativeParams)
        MechanicsMode.MOTION_2D,
        MechanicsMode.MOTION_3D,
        -> state.copy(multiDParams = defaults.multiDParams)
        MechanicsMode.PROJECTILE_MOTION,
        MechanicsMode.OBLIQUE_PROJECTILE,
        -> state.copy(projectileParams = defaults.projectileParams)
        MechanicsMode.HORIZONTAL_PROJECTILE ->
          state.copy(horizontalProjectileParams = defaults.horizontalProjectileParams)
        MechanicsMode.CIRCULAR_MOTION,
        MechanicsMode.UNIFORM_CIRCULAR_MOTION,
        MechanicsMode.NON_UNIFORM_CIRCULAR_MOTION,
        -> state.copy(circularParams = defaults.circularParams)
        MechanicsMode.POLAR_COORDINATES -> state.copy(polarParams = defaults.polarParams)
      }
    }
  }

  private fun wrapMotion(result: MechanicsResult<MotionSnapshot>): MechanicsDisplaySnapshot =
    when (result) {
      is MechanicsResult.Ok -> MechanicsDisplaySnapshot(
        motion = result.value,
        metrics = result.value.metrics,
        regimeLabel = result.value.regimeLabel,
        interpretation = result.value.interpretation,
        edgeNote = result.value.edgeNote,
        origin = result.value.origin,
        tProbeS = result.value.tProbeS,
        tMaxS = result.value.tMaxS,
      )
      is MechanicsResult.Err -> MechanicsDisplaySnapshot(
        regimeLabel = "INVALID INPUT",
        errorMessage = result.failure.toString(),
      )
    }

  private fun wrapCircular(result: MechanicsResult<CircularSnapshot>): MechanicsDisplaySnapshot =
    when (result) {
      is MechanicsResult.Ok -> MechanicsDisplaySnapshot(
        circular = result.value,
        metrics = result.value.metrics,
        regimeLabel = if (result.value.polar.transverseAccelerationMPerS2 == 0.0) "UNIFORM CIRCULAR" else "NON-UNIFORM CIRCULAR",
        interpretation = result.value.interpretation,
        edgeNote = result.value.edgeNote,
        tProbeS = result.value.tProbeS,
        tMaxS = result.value.tMaxS,
      )
      is MechanicsResult.Err -> MechanicsDisplaySnapshot(
        regimeLabel = "INVALID INPUT",
        errorMessage = result.failure.toString(),
      )
    }

  private fun wrapPolar(result: MechanicsResult<PolarSnapshot>): MechanicsDisplaySnapshot =
    when (result) {
      is MechanicsResult.Ok -> MechanicsDisplaySnapshot(
        polar = result.value,
        metrics = result.value.metrics,
        regimeLabel = "POLAR (r, θ)",
        interpretation = result.value.interpretation,
        edgeNote = result.value.edgeNote,
        tProbeS = result.value.tProbeS,
        tMaxS = result.value.tMaxS,
      )
      is MechanicsResult.Err -> MechanicsDisplaySnapshot(
        regimeLabel = "INVALID INPUT",
        errorMessage = result.failure.toString(),
      )
    }
}
