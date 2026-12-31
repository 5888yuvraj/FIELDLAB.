package com.example.physics.mechanics

import com.example.physics.foundations.InertiaTensor
import com.example.physics.foundations.Quaternion
import com.example.physics.math.AdaptiveOdeConfig
import com.example.physics.math.AdaptiveOdeSolver
import com.example.physics.math.AnalysisResult
import com.example.physics.math.CholeskyDecomposition
import com.example.physics.math.LinearAlgebraResult
import com.example.physics.math.OdeSystem
import com.example.physics.math.Quadrature
import com.example.physics.math.QuadratureErrorEstimate
import com.example.physics.math.QuadratureResult
import com.example.physics.math.Vec3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

// ---- DTOs for Rotational Mechanics (Authoritative M59–M75) ----

/** Constant-angular-acceleration kinematics with wrapped angle and optional rim kinematics (M59–M61). */
data class UniformAngularKinematicsResult(
  val initialThetaRad: Double,
  val initialOmegaRadPerS: Double,
  val alphaRadPerS2: Double,
  val timeS: Double,
  val thetaRad: Double,
  val deltaThetaRad: Double,
  val wrappedThetaRad: Double,
  val revolutions: Double,
  val omegaRadPerS: Double,
  val arcLengthM: Double?,
  val tangentialSpeedMPerS: Double?,
  val tangentialAccelMPerS2: Double?,
  val centripetalAccelMPerS2: Double?,
  val origin: SolutionOrigin,
)

/** Average angular velocity and acceleration over `[t0, t1]` (M59–M61). */
data class AverageAngularKinematicsResult(
  val deltaThetaRad: Double,
  val deltaTimeS: Double,
  val averageOmegaRadPerS: Double,
  val averageAlphaRadPerS2: Double?,
  val origin: SolutionOrigin,
)

/** Single sample of numerically integrated variable angular acceleration `α(t)` (M59–M61). */
data class VariableAngularSample(
  val timeS: Double,
  val thetaRad: Double,
  val wrappedThetaRad: Double,
  val omegaRadPerS: Double,
  val alphaRadPerS2: Double,
)

/** Integrated angular trajectory for caller-supplied `α(t)` via EF-2 [AdaptiveOdeSolver] (M59–M61). */
data class VariableAngularKinematicsResult(
  val samples: List<VariableAngularSample>,
  val finalThetaRad: Double,
  val finalOmegaRadPerS: Double,
  val netDisplacementRad: Double,
  val origin: SolutionOrigin,
)

/** Torque evaluation `τ = r × F` with lever-arm decomposition (M62). */
data class TorqueLabResult(
  val leverArmM: Vec3,
  val forceN: Vec3,
  val torqueNm: Vec3,
  val magnitudeNm: Double,
  val signedTorqueZNm: Double,
  val perpendicularLeverArmM: Double?,
  val angleRad: Double?,
  val angleDeg: Double?,
  val origin: SolutionOrigin,
)

/** Standard rigid-body moment-of-inertia shape presets (M63). */
enum class InertiaShapePreset(val label: String) {
  SOLID_SPHERE("Solid Sphere"),
  HOLLOW_SPHERE("Hollow Sphere"),
  SOLID_CYLINDER("Solid Cylinder"),
  THIN_DISK("Thin Disk"),
  HOLLOW_CYLINDER_HOOP("Hoop / Thin Shell"),
  ANNULAR_CYLINDER("Annular Cylinder"),
  SOLID_BOX("Solid Box"),
  THIN_PLATE("Thin Plate"),
  THIN_ROD("Thin Rod"),
}

/** Moment-of-inertia result carrying explicit principal-axis and SPD diagnostics (M63). */
data class InertiaLabResult(
  val tensor: InertiaTensor,
  val principalMomentsKgM2: Vec3,
  val isPositiveSemidefinite: Boolean,
  val isStrictlyPositiveDefinite: Boolean,
  val geometricAssumption: String,
  val eulerIntegrationNote: String,
  val origin: SolutionOrigin,
)

/** Radius of gyration result `k = √(I / M)` (M64). */
data class RadiusOfGyrationResult(
  val momentKgM2: Double,
  val massKg: Double,
  val radiusOfGyrationM: Double,
  val origin: SolutionOrigin,
)

/** Multi-particle or single-body angular momentum result (M65). */
data class SystemAngularMomentumResult(
  val originM: Vec3,
  val totalAngularMomentum: Vec3,
  val magnitude: Double,
  val particleContributions: List<Vec3>,
  val origin: SolutionOrigin,
)

/** Fixed-COM 3D rotational conservation result delegating to [RigidBodyMechanics.simulateRotation] (M66). */
data class AngularMomentumConservationResult(
  val trajectory: RigidBodyRotationTrajectory,
  val tolerance: Double,
  val isConservedWithinTolerance: Boolean,
  val scopeNote: String,
  val origin: SolutionOrigin,
)

/** Rotational kinetic energy breakdown (optionally paired with translational KE, M67). */
data class RotationalEnergyResult(
  val rotationalKineticEnergyJ: Double,
  val translationalKineticEnergyJ: Double?,
  val totalKineticEnergyJ: Double,
  val rotationalFraction: Double?,
  val origin: SolutionOrigin,
)

/** Rotational work evaluation (constant torque or EF-2 adaptive quadrature of `τ(θ)`, M68). */
data class RotationalWorkResult(
  val workJ: Double,
  val isVariableTorque: Boolean,
  val errorEstimate: QuadratureErrorEstimate? = null,
  val evaluationCount: Int? = null,
  val origin: SolutionOrigin,
)

/** Pure rolling-without-slipping evaluation on an incline with energy-conservation check at distance `s` (M69). */
data class RollingWithoutSlippingResult(
  val incline: RollingInclineResult,
  val travelDistanceM: Double,
  val speedAtDistanceMPerS: Double,
  val omegaAtDistanceRadPerS: Double,
  val translationalKineticEnergyJ: Double,
  val rotationalKineticEnergyJ: Double,
  val totalKineticEnergyJ: Double,
  val potentialDropJ: Double,
  val energyResidualJ: Double,
  val origin: SolutionOrigin,
)

/** Sample point along a rolling-with-slipping transition trajectory (M70). */
data class RollingSlipSample(
  val timeS: Double,
  val positionM: Double,
  val linearSpeedMPerS: Double,
  val angularSpeedRadPerS: Double,
  val slipSpeedMPerS: Double,
  val kineticEnergyJ: Double,
)

/** Horizontal rolling-with-slipping result delegating to [RigidBodyMechanics.horizontalRollingWithSlipping] (M70). */
data class HorizontalRollingSlipResult(
  val transition: RollingSlipTransitionResult,
  val samples: List<RollingSlipSample>,
  val assumptionNote: String,
  val origin: SolutionOrigin,
)

/** Incline rolling-with-slipping result extending [RotationalMechanics.rollingOnIncline] with slip trajectory and energy loss (M70). */
data class InclineRollingSlipResult(
  val incline: RollingInclineResult,
  val isSlipping: Boolean,
  val samples: List<RollingSlipSample>,
  val frictionForceN: Double,
  val distanceM: Double,
  val rotationAngleRad: Double,
  val slipDistanceM: Double,
  val frictionEnergyLostJ: Double,
  val finalKineticEnergyJ: Double,
  val potentialDropJ: Double,
  val energyResidualJ: Double,
  val assumptionNote: String,
  val origin: SolutionOrigin,
)

/** Parallel-axis (Steiner) theorem result delegating to [RigidBodyMechanics.parallelAxisTheorem] (M72). */
data class ParallelAxisLabResult(
  val inertiaAboutCom: InertiaTensor,
  val shiftedInertia: InertiaTensor,
  val massKg: Double,
  val offsetFromComM: Vec3,
  val deltaIzzKgM2: Double,
  val comOriginAssumption: String,
  val origin: SolutionOrigin,
)

/** Perpendicular-axis theorem result delegating to [RigidBodyMechanics.perpendicularAxisTheoremLamina] (M73). */
data class PerpendicularAxisLabResult(
  val ixKgM2: Double,
  val iyKgM2: Double,
  val izKgM2: Double,
  val laminaAssumption: String,
  val origin: SolutionOrigin,
)

/** Gyroscopic steady-precession result with explicit fast-spin regime validation (M74). */
data class GyroscopicPrecessionLabResult(
  val forcedPrecessionRateRadPerS: Double,
  val torqueFreeBodyPrecessionRateRadPerS: Double?,
  val spinAngularMomentumKgM2PerS: Double,
  val spinEnergyJ: Double,
  val fastSpinRatio: Double?,
  val isFastSpinApproximationValid: Boolean,
  val validityWarning: String?,
  val scopeNote: String,
  val origin: SolutionOrigin,
)

/** Heavy symmetric-top precession & nutation result with explicit Euler-angle convention (M75). */
data class PrecessionNutationLabResult(
  val trajectory: SymmetricTopTrajectory,
  val angleConventionNote: String,
  val singularityNote: String,
  val origin: SolutionOrigin,
)

/**
 * Lightweight, stateless concept-level facade for Mechanics Group **`M-D` — Rotational mechanics**
 * (`M59–M75` authoritative titles from `curriculum/fieldlab-curriculum-v1.json`).
 *
 * Strictly delegates core physics to accepted FIELDLAB engines:
 * [RotationalMechanics], [RigidBodyMechanics], [InertiaTensor], [Quaternion], [Kinematics],
 * [Quadrature], [AdaptiveOdeSolver], and [CholeskyDecomposition].
 */
object RotationalMechanicsLabEngine {

  private const val TWO_PI = 2.0 * PI
  private const val FAST_SPIN_THRESHOLD = 20.0
  private const val FIXED_COM_SCOPE_NOTE =
    "Pure fixed-COM 3D rigid-body rotation only (comPositionM and comVelocityMPerS remain constant); not a coupled 6-DOF force-and-torque integrator."
  private const val COM_ORIGIN_NOTE =
    "Parallel-axis theorem (Steiner): input inertia MUST be specified about the body's centre-of-mass (COM) frame."
  private const val LAMINA_NOTE =
    "Perpendicular-axis theorem applies strictly to flat planar laminas lying in the x–y plane (zero thickness, z = 0): I_z = I_x + I_y."
  private const val TOP_ANGLE_CONVENTION_NOTE =
    "Heavy symmetric-top Euler-angle convention: θ = 0 points upright along +Z (unstable equilibrium), θ = π/2 is horizontal, and θ = π hangs straight down."
  private const val TOP_SINGULARITY_NOTE =
    "Reduced Euler-angle equations have coordinate singularities at the poles θ = 0 and θ = π; energy drift is monitored numerically while p_φ and p_ψ are enforced analytically."

  private class NeumaierSum {
    private var sum = 0.0
    private var compensation = 0.0
    fun add(value: Double) {
      val t = sum + value
      compensation += if (abs(sum) >= abs(value)) (sum - t) + value else (value - t) + sum
      sum = t
    }
    fun total(): Double = sum + compensation
  }

  private fun wrapAngleZeroToTwoPi(thetaRad: Double): Double {
    val m = thetaRad % TWO_PI
    return if (m < 0.0) m + TWO_PI else m
  }

  // ---- M59–M61: Angular displacement, velocity & acceleration ----

  /** Constant-angular-acceleration kinematics delegating to [RotationalMechanics.uniformAngularKinematics] and [Kinematics.circularMotion] (M59–M61). */
  fun evaluateUniformAngularKinematics(
    initialThetaRad: Double,
    initialOmegaRadPerS: Double,
    alphaRadPerS2: Double,
    timeS: Double,
    radiusM: Double? = null,
  ): MechanicsResult<UniformAngularKinematicsResult> {
    if (!initialThetaRad.isFinite() || !initialOmegaRadPerS.isFinite() || !alphaRadPerS2.isFinite() || !timeS.isFinite()) {
      return MechanicsResult.Err(MechanicsFailure.NonFiniteInput("Angular kinematics inputs must be finite"))
    }
    if (radiusM != null && (!radiusM.isFinite() || radiusM <= 0.0)) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("radiusM must be finite and > 0"))
    }
    val (theta, omega) = when (val r = RotationalMechanics.uniformAngularKinematics(initialThetaRad, initialOmegaRadPerS, alphaRadPerS2, timeS)) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    if (!theta.isFinite() || !omega.isFinite()) {
      return MechanicsResult.Err(MechanicsFailure.NonFiniteOutput("Angular kinematics output overflowed"))
    }
    val dTheta = theta - initialThetaRad
    val circ = radiusM?.let { r ->
      when (val c = Kinematics.circularMotion(r, theta, omega, alphaRadPerS2)) {
        is MechanicsResult.Ok -> c.value
        is MechanicsResult.Err -> return c
      }
    }
    return MechanicsResult.Ok(
      UniformAngularKinematicsResult(
        initialThetaRad = initialThetaRad,
        initialOmegaRadPerS = initialOmegaRadPerS,
        alphaRadPerS2 = alphaRadPerS2,
        timeS = timeS,
        thetaRad = theta,
        deltaThetaRad = dTheta,
        wrappedThetaRad = wrapAngleZeroToTwoPi(theta),
        revolutions = dTheta / TWO_PI,
        omegaRadPerS = omega,
        arcLengthM = radiusM?.let { it * dTheta },
        tangentialSpeedMPerS = circ?.transverseVelocityMPerS,
        tangentialAccelMPerS2 = circ?.transverseAccelerationMPerS2,
        centripetalAccelMPerS2 = circ?.radialAccelerationMPerS2,
        origin = SolutionOrigin.EXACT_ANALYTICAL,
      ),
    )
  }

  /** Time-independent constant-`α` relation `ω² = ω₀² + 2 α Δθ` (returns `|ω|`, M60–M61). */
  fun evaluateAngularSpeedFromDisplacement(
    omega0RadPerS: Double,
    alphaRadPerS2: Double,
    deltaThetaRad: Double,
  ): MechanicsResult<Double> {
    if (!omega0RadPerS.isFinite() || !alphaRadPerS2.isFinite() || !deltaThetaRad.isFinite()) {
      return MechanicsResult.Err(MechanicsFailure.NonFiniteInput("Inputs must be finite"))
    }
    val omegaSq = omega0RadPerS * omega0RadPerS + 2.0 * alphaRadPerS2 * deltaThetaRad
    if (!omegaSq.isFinite()) {
      return MechanicsResult.Err(MechanicsFailure.NonFiniteOutput("omega^2 overflowed"))
    }
    if (omegaSq < -1e-12) {
      return MechanicsResult.Err(MechanicsFailure.PhysicalConstraintViolation("Unreachable angular displacement: ω² = $omegaSq < 0"))
    }
    return MechanicsResult.Ok(sqrt(omegaSq.coerceAtLeast(0.0)))
  }

  /** Average angular velocity `Δθ / Δt` and optional average angular acceleration `Δω / Δt` (M59–M61). */
  fun evaluateAverageAngularKinematics(
    theta0Rad: Double,
    theta1Rad: Double,
    t0S: Double,
    t1S: Double,
    omega0RadPerS: Double? = null,
    omega1RadPerS: Double? = null,
  ): MechanicsResult<AverageAngularKinematicsResult> {
    if (!theta0Rad.isFinite() || !theta1Rad.isFinite() || !t0S.isFinite() || !t1S.isFinite()) {
      return MechanicsResult.Err(MechanicsFailure.NonFiniteInput("Angle and time values must be finite"))
    }
    val dt = t1S - t0S
    if (dt <= 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Interval requires t1S > t0S"))
    }
    val dTheta = theta1Rad - theta0Rad
    val avgOmega = dTheta / dt
    val avgAlpha = if (omega0RadPerS != null && omega1RadPerS != null) {
      if (!omega0RadPerS.isFinite() || !omega1RadPerS.isFinite()) {
        return MechanicsResult.Err(MechanicsFailure.NonFiniteInput("Angular velocities must be finite"))
      }
      (omega1RadPerS - omega0RadPerS) / dt
    } else {
      null
    }
    if (!avgOmega.isFinite() || (avgAlpha != null && !avgAlpha.isFinite())) {
      return MechanicsResult.Err(MechanicsFailure.NonFiniteOutput("Average angular kinematics overflowed"))
    }
    return MechanicsResult.Ok(AverageAngularKinematicsResult(dTheta, dt, avgOmega, avgAlpha, SolutionOrigin.EXACT_ANALYTICAL))
  }

  /**
   * Integrates variable angular acceleration `θ̇ = ω, ω̇ = α(t)` over `[0, durationS]` using
   * EF-2 [AdaptiveOdeSolver] (M59–M61).
   */
  fun evaluateVariableAngularKinematics(
    initialThetaRad: Double,
    initialOmegaRadPerS: Double,
    durationS: Double,
    sampleCount: Int = 60,
    alphaAtTime: (tS: Double) -> Double,
    absTol: Double = 1e-10,
    relTol: Double = 1e-9,
  ): MechanicsResult<VariableAngularKinematicsResult> {
    if (!initialThetaRad.isFinite() || !initialOmegaRadPerS.isFinite() || !durationS.isFinite() || durationS <= 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Finite initial conditions and durationS > 0 required"))
    }
    if (sampleCount < 2 || sampleCount > 500) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("sampleCount must be in [2, 500]"))
    }
    if (!absTol.isFinite() || absTol < 0.0 || !relTol.isFinite() || relTol < 0.0 || (absTol == 0.0 && relTol == 0.0)) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Invalid ODE tolerances"))
    }
    val sys = OdeSystem { t, y, out ->
      val a = alphaAtTime(t)
      if (!a.isFinite()) throw IllegalStateException("alpha(t) returned non-finite value $a at t=$t")
      out[0] = y[1]
      out[1] = a
    }
    val cfg = AdaptiveOdeConfig(absTol = absTol, relTol = relTol, recordTrajectory = false)
    val dt = durationS / sampleCount
    var curT = 0.0
    var curY = doubleArrayOf(initialThetaRad, initialOmegaRadPerS)
    val a0 = alphaAtTime(0.0)
    if (!a0.isFinite()) {
      return MechanicsResult.Err(MechanicsFailure.NonFiniteOutput("alpha(0) returned non-finite value $a0"))
    }
    val samples = ArrayList<VariableAngularSample>(sampleCount + 1)
    samples.add(VariableAngularSample(0.0, initialThetaRad, wrapAngleZeroToTwoPi(initialThetaRad), initialOmegaRadPerS, a0))
    for (i in 1..sampleCount) {
      val nextT = if (i == sampleCount) durationS else i * dt
      val res = try {
        when (val r = AdaptiveOdeSolver.solve(sys, curT, curY, nextT, cfg)) {
          is AnalysisResult.Ok -> r.value
          is AnalysisResult.Err -> return MechanicsResult.Err(MechanicsFailure.NumericalFailure("Angular ODE failed: ${r.failure}"))
        }
      } catch (e: IllegalStateException) {
        return MechanicsResult.Err(MechanicsFailure.NonFiniteOutput(e.message ?: "Non-finite alpha(t)"))
      }
      curY = res.finalState.copyValues()
      curT = nextT
      val aVal = alphaAtTime(curT)
      if (!curY[0].isFinite() || !curY[1].isFinite() || !aVal.isFinite()) {
        return MechanicsResult.Err(MechanicsFailure.NonFiniteOutput("Non-finite angular state at t=$curT"))
      }
      samples.add(VariableAngularSample(curT, curY[0], wrapAngleZeroToTwoPi(curY[0]), curY[1], aVal))
    }
    val last = samples.last()
    return MechanicsResult.Ok(
      VariableAngularKinematicsResult(samples, last.thetaRad, last.omegaRadPerS, last.thetaRad - initialThetaRad, SolutionOrigin.NUMERICAL_APPROXIMATION),
    )
  }

  // ---- M62: Torque ----

  /** Evaluates torque `τ = r × F` with perpendicular lever arm, delegating to [RotationalMechanics.torque] (M62). */
  fun evaluateTorque(leverArmM: Vec3, forceN: Vec3): MechanicsResult<TorqueLabResult> {
    if (!leverArmM.isFinite() || !forceN.isFinite()) {
      return MechanicsResult.Err(MechanicsFailure.NonFiniteInput("leverArmM and forceN must be finite"))
    }
    val tau = when (val r = RotationalMechanics.torque(leverArmM, forceN)) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    if (!tau.isFinite()) {
      return MechanicsResult.Err(MechanicsFailure.NonFiniteOutput("Torque overflowed"))
    }
    val rMag = leverArmM.magnitude()
    val fMag = forceN.magnitude()
    val tauMag = tau.magnitude()
    val angleRad = if (rMag > 0.0 && fMag > 0.0) {
      val cosT = (leverArmM.dot(forceN) / (rMag * fMag)).coerceIn(-1.0, 1.0)
      acos(cosT)
    } else null
    val rPerp = if (fMag > 0.0) tauMag / fMag else null
    return MechanicsResult.Ok(
      TorqueLabResult(
        leverArmM = leverArmM,
        forceN = forceN,
        torqueNm = tau,
        magnitudeNm = tauMag,
        signedTorqueZNm = tau.z,
        perpendicularLeverArmM = rPerp,
        angleRad = angleRad,
        angleDeg = angleRad?.let { it * 180.0 / PI },
        origin = SolutionOrigin.EXACT_ANALYTICAL,
      ),
    )
  }

  /** Constant-torque angular impulse delegating to [RotationalMechanics.angularImpulse]. */
  fun evaluateAngularImpulse(torqueNm: Vec3, durationS: Double): MechanicsResult<Vec3> {
    if (!torqueNm.isFinite() || !durationS.isFinite() || durationS < 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("torqueNm finite and durationS >= 0 required"))
    }
    return RotationalMechanics.angularImpulse(torqueNm, durationS)
  }

  // ---- M63: Moment of inertia ----

  /** Computes moment-of-inertia tensor for standard geometric presets, delegating to [InertiaTensor] (M63). */
  fun evaluateInertiaPreset(
    preset: InertiaShapePreset,
    massKg: Double,
    radiusM: Double = 1.0,
    innerRadiusM: Double = 0.5,
    lengthM: Double = 1.0,
    widthM: Double = 1.0,
    heightM: Double = 1.0,
  ): MechanicsResult<InertiaLabResult> {
    if (!massKg.isFinite() || massKg <= 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("massKg must be finite and > 0"))
    }
    val (tensor, assumption) = when (preset) {
      InertiaShapePreset.SOLID_SPHERE -> {
        if (!radiusM.isFinite() || radiusM <= 0.0) return invalid("radiusM must be > 0")
        InertiaTensor.solidSphere(massKg, radiusM) to "Uniform solid sphere about its center: I = (2/5) M R²."
      }
      InertiaShapePreset.HOLLOW_SPHERE -> {
        if (!radiusM.isFinite() || radiusM <= 0.0) return invalid("radiusM must be > 0")
        InertiaTensor.hollowSphere(massKg, radiusM) to "Uniform thin hollow spherical shell about its center: I = (2/3) M R²."
      }
      InertiaShapePreset.SOLID_CYLINDER -> {
        if (!radiusM.isFinite() || radiusM <= 0.0 || !lengthM.isFinite() || lengthM <= 0.0) {
          return invalid("radiusM and lengthM must be > 0")
        }
        InertiaTensor.solidCylinder(massKg, radiusM, lengthM) to "Uniform solid cylinder (axis along Z) about COM: I_zz = ½ M R², I_⊥ = M(3R² + L²)/12."
      }
      InertiaShapePreset.THIN_DISK -> {
        if (!radiusM.isFinite() || radiusM <= 0.0) return invalid("radiusM must be > 0")
        InertiaTensor.solidCylinder(massKg, radiusM, 0.0) to "Ideal zero-thickness uniform circular disk in x–y plane: I_zz = ½ M R², I_xx = I_yy = ¼ M R²."
      }
      InertiaShapePreset.HOLLOW_CYLINDER_HOOP -> {
        if (!radiusM.isFinite() || radiusM <= 0.0 || !lengthM.isFinite() || lengthM < 0.0) {
          return invalid("radiusM > 0 and lengthM >= 0 required")
        }
        val izz = massKg * radiusM * radiusM
        val iperp = massKg * (6.0 * radiusM * radiusM + lengthM * lengthM) / 12.0
        InertiaTensor.fromComponents(iperp, iperp, izz) to "Facade preset: thin-walled cylindrical shell/hoop (wall thickness → 0, axis along Z): I_zz = M R², I_⊥ = M(6R² + L²)/12."
      }
      InertiaShapePreset.ANNULAR_CYLINDER -> {
        if (!radiusM.isFinite() || !innerRadiusM.isFinite() || !lengthM.isFinite() ||
          innerRadiusM < 0.0 || radiusM <= innerRadiusM || lengthM < 0.0
        ) {
          return invalid("Annular cylinder requires 0 <= innerRadiusM < radiusM and lengthM >= 0")
        }
        val rSumSq = innerRadiusM * innerRadiusM + radiusM * radiusM
        val izz = 0.5 * massKg * rSumSq
        val iperp = massKg * (3.0 * rSumSq + lengthM * lengthM) / 12.0
        InertiaTensor.fromComponents(iperp, iperp, izz) to "Facade preset: uniform annular cylinder (0 ≤ R₁ < R₂, axis along Z): I_zz = ½ M(R₁² + R₂²), I_⊥ = M(3(R₁² + R₂²) + L²)/12."
      }
      InertiaShapePreset.SOLID_BOX -> {
        if (!lengthM.isFinite() || lengthM <= 0.0 || !widthM.isFinite() || widthM <= 0.0 || !heightM.isFinite() || heightM <= 0.0) {
          return invalid("Box dimensions must be > 0")
        }
        InertiaTensor.solidBox(massKg, lengthM, widthM, heightM) to "Uniform solid rectangular box (lx, ly, lz) about COM."
      }
      InertiaShapePreset.THIN_PLATE -> {
        if (!lengthM.isFinite() || lengthM <= 0.0 || !widthM.isFinite() || widthM <= 0.0) {
          return invalid("Plate dimensions must be > 0")
        }
        InertiaTensor.solidBox(massKg, lengthM, widthM, 0.0) to "Ideal zero-thickness rectangular plate in x–y plane: I_zz = M(lx² + ly²)/12."
      }
      InertiaShapePreset.THIN_ROD -> {
        if (!lengthM.isFinite() || lengthM <= 0.0) return invalid("lengthM must be > 0")
        InertiaTensor.thinRod(massKg, lengthM) to "Ideal zero-radius slender rod along Z axis: I_xx = I_yy = M L²/12, I_zz = 0 (positive semidefinite)."
      }
    }
    return classifyInertiaTensor(tensor, assumption)
  }

  /** Evaluates discrete point-mass inertia tensor about the origin, delegating to [InertiaTensor.fromPointMasses] (M63). */
  fun evaluatePointMassInertia(masses: List<Pair<Double, Vec3>>): MechanicsResult<InertiaLabResult> {
    if (masses.isEmpty()) return invalid("At least one point mass is required")
    for ((m, p) in masses) {
      if (!m.isFinite() || m < 0.0 || !p.isFinite()) return invalid("All masses must be >= 0 and positions finite")
    }
    val tensor = InertiaTensor.fromPointMasses(masses)
    return classifyInertiaTensor(tensor, "Discrete point-mass system evaluated about the coordinate origin (0, 0, 0).")
  }

  private fun classifyInertiaTensor(tensor: InertiaTensor, assumption: String): MechanicsResult<InertiaLabResult> {
    val principal = tensor.principalMomentsAndAxes().momentsKgM2
    val minMoment = minOf(principal.x, principal.y, principal.z)
    val scale = maxOf(1.0, abs(principal.x), abs(principal.y), abs(principal.z))
    val isPsd = minMoment >= -1e-12 * scale
    val isSpd = isPsd && (CholeskyDecomposition.factorize(tensor.matrix) is LinearAlgebraResult.Ok)
    val eulerNote = if (isSpd) {
      "Strictly positive definite: admissible for Cholesky-based 3D Euler rigid-body integration."
    } else {
      "Positive semidefinite / singular principal moment (e.g., I_zz = 0): cannot be passed directly to Cholesky-based 3D Euler integration without altering physical geometry."
    }
    return MechanicsResult.Ok(
      InertiaLabResult(tensor, principal, isPsd, isSpd, assumption, eulerNote, SolutionOrigin.EXACT_ANALYTICAL),
    )
  }

  // ---- M64: Radius of gyration ----

  /** Evaluates radius of gyration `k = √(I / M)` delegating to [RigidBodyMechanics.radiusOfGyration] (M64). */
  fun evaluateRadiusOfGyration(momentKgM2: Double, massKg: Double): MechanicsResult<RadiusOfGyrationResult> {
    if (!momentKgM2.isFinite() || !massKg.isFinite()) {
      return MechanicsResult.Err(MechanicsFailure.NonFiniteInput("momentKgM2 and massKg must be finite"))
    }
    val k = when (val r = RigidBodyMechanics.radiusOfGyration(momentKgM2, massKg)) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    return MechanicsResult.Ok(RadiusOfGyrationResult(momentKgM2, massKg, k, SolutionOrigin.EXACT_ANALYTICAL))
  }

  // ---- M65: Angular momentum ----

  /** Aggregates orbital angular momentum `L = Σ (r_i − r₀) × (m_i v_i)` using Neumaier summation (M65). */
  fun evaluateSystemAngularMomentum(
    system: ParticleSystem,
    originM: Vec3 = Vec3.ZERO,
  ): MechanicsResult<SystemAngularMomentumResult> {
    if (!originM.isFinite()) return MechanicsResult.Err(MechanicsFailure.NonFiniteInput("originM must be finite"))
    val sx = NeumaierSum(); val sy = NeumaierSum(); val sz = NeumaierSum()
    val contributions = system.particles.map { p ->
      val l = p.angularMomentumAbout(originM)
      if (!l.isFinite()) return MechanicsResult.Err(MechanicsFailure.NonFiniteOutput("Angular momentum overflowed for '${p.id}'"))
      sx.add(l.x); sy.add(l.y); sz.add(l.z)
      l
    }
    val total = Vec3(sx.total(), sy.total(), sz.total())
    if (!total.isFinite()) return MechanicsResult.Err(MechanicsFailure.NonFiniteOutput("Total angular momentum overflowed"))
    return MechanicsResult.Ok(SystemAngularMomentumResult(originM, total, total.magnitude(), contributions, SolutionOrigin.EXACT_ANALYTICAL))
  }

  /** World-frame rigid-body angular momentum delegating to [RigidBodyState.angularMomentumWorld] (M65). */
  fun evaluateRigidBodyAngularMomentum(
    state: RigidBodyState,
    inertiaBody: InertiaTensor,
  ): MechanicsResult<Vec3> {
    val lWorld = state.angularMomentumWorld(inertiaBody)
    if (!lWorld.isFinite()) return MechanicsResult.Err(MechanicsFailure.NonFiniteOutput("Rigid-body angular momentum overflowed"))
    return MechanicsResult.Ok(lWorld)
  }

  // ---- M66: Conservation of angular momentum ----

  /**
   * Fixed-COM torque-free (or custom body-torque) 3D Euler simulation verifying conservation of
   * world-frame angular momentum `L_world`, delegating to [RigidBodyMechanics.simulateRotation] (M66).
   */
  fun evaluateAngularMomentumConservation(
    initialState: RigidBodyState,
    inertiaBody: InertiaTensor,
    durationS: Double,
    outputStepS: Double,
    tolerance: Double = 1e-6,
    torqueBodyNm: (timeS: Double, orientation: Quaternion, omegaBody: Vec3) -> Vec3 = { _, _, _ -> Vec3.ZERO },
  ): MechanicsResult<AngularMomentumConservationResult> {
    if (!durationS.isFinite() || durationS <= 0.0 || !outputStepS.isFinite() || outputStepS <= 0.0) {
      return invalid("durationS and outputStepS must be finite and > 0")
    }
    if (!tolerance.isFinite() || tolerance < 0.0) return invalid("tolerance must be finite and >= 0")
    if (CholeskyDecomposition.factorize(inertiaBody.matrix) !is LinearAlgebraResult.Ok) {
      return MechanicsResult.Err(
        MechanicsFailure.PhysicalConstraintViolation(
          "3D Euler rotation requires a strictly positive-definite inertia tensor (singular/zero principal moments cannot be integrated via Cholesky).",
        ),
      )
    }
    val traj = when (
      val r = RigidBodyMechanics.simulateRotation(initialState, inertiaBody, durationS, outputStepS, torqueBodyNm)
    ) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    return MechanicsResult.Ok(
      AngularMomentumConservationResult(
        trajectory = traj,
        tolerance = tolerance,
        isConservedWithinTolerance = traj.maxAngularMomentumDrift <= tolerance,
        scopeNote = FIXED_COM_SCOPE_NOTE,
        origin = SolutionOrigin.NUMERICAL_APPROXIMATION,
      ),
    )
  }

  // ---- M67: Rotational kinetic energy ----

  /** Rotational kinetic energy `½ ωᵀ I ω` with optional translational KE breakdown (M67). */
  fun evaluateRotationalKineticEnergy(
    inertia: InertiaTensor,
    omegaRadPerS: Vec3,
    massKg: Double? = null,
    comVelocityMPerS: Vec3? = null,
  ): MechanicsResult<RotationalEnergyResult> {
    if (!omegaRadPerS.isFinite()) return MechanicsResult.Err(MechanicsFailure.NonFiniteInput("omegaRadPerS must be finite"))
    val kRot = inertia.rotationalKineticEnergyJ(omegaRadPerS)
    if (!kRot.isFinite() || kRot < -1e-12) {
      return MechanicsResult.Err(MechanicsFailure.PhysicalConstraintViolation("Invalid rotational kinetic energy: $kRot"))
    }
    val kRotSafe = kRot.coerceAtLeast(0.0)
    val kTrans = if (massKg != null && comVelocityMPerS != null) {
      if (!massKg.isFinite() || massKg <= 0.0 || !comVelocityMPerS.isFinite()) {
        return invalid("massKg > 0 and finite comVelocityMPerS required")
      }
      0.5 * massKg * comVelocityMPerS.magnitudeSquared()
    } else null
    val kTot = kRotSafe + (kTrans ?: 0.0)
    return MechanicsResult.Ok(
      RotationalEnergyResult(
        rotationalKineticEnergyJ = kRotSafe,
        translationalKineticEnergyJ = kTrans,
        totalKineticEnergyJ = kTot,
        rotationalFraction = if (kTot > 0.0) kRotSafe / kTot else null,
        origin = SolutionOrigin.EXACT_ANALYTICAL,
      ),
    )
  }

  // ---- M68: Rotational work and power ----

  /** Constant-torque work `W = τ · Δθ` delegating to [RotationalMechanics.rotationalWork] (M68). */
  fun evaluateConstantRotationalWork(torqueNm: Vec3, angularDisplacementRad: Vec3): MechanicsResult<RotationalWorkResult> {
    if (!torqueNm.isFinite() || !angularDisplacementRad.isFinite()) {
      return MechanicsResult.Err(MechanicsFailure.NonFiniteInput("torqueNm and angularDisplacementRad must be finite"))
    }
    val w = RotationalMechanics.rotationalWork(torqueNm, angularDisplacementRad)
    if (!w.isFinite()) return MechanicsResult.Err(MechanicsFailure.NonFiniteOutput("Rotational work overflowed"))
    return MechanicsResult.Ok(RotationalWorkResult(w, isVariableTorque = false, origin = SolutionOrigin.EXACT_ANALYTICAL))
  }

  /** Variable-torque work `W = ∫_{θ1}^{θ2} τ(θ) dθ` via EF-2 [Quadrature.adaptiveSimpson] (M68). */
  fun evaluateVariableRotationalWork(
    thetaStartRad: Double,
    thetaEndRad: Double,
    torqueAtTheta: (thetaRad: Double) -> Double,
    absTol: Double = 1e-10,
    relTol: Double = 1e-9,
  ): MechanicsResult<RotationalWorkResult> {
    if (!thetaStartRad.isFinite() || !thetaEndRad.isFinite()) {
      return MechanicsResult.Err(MechanicsFailure.NonFiniteInput("Angle bounds must be finite"))
    }
    if (!absTol.isFinite() || absTol < 0.0 || !relTol.isFinite() || relTol < 0.0 || (absTol == 0.0 && relTol == 0.0)) {
      return invalid("Invalid quadrature tolerances")
    }
    return when (val q = Quadrature.adaptiveSimpson(torqueAtTheta, thetaStartRad, thetaEndRad, absTol, relTol)) {
      is QuadratureResult.Succeeded -> MechanicsResult.Ok(
        RotationalWorkResult(q.value, isVariableTorque = true, errorEstimate = q.errorEstimate, evaluationCount = q.evaluationCount, origin = SolutionOrigin.NUMERICAL_APPROXIMATION),
      )
      is QuadratureResult.Failed -> MechanicsResult.Err(MechanicsFailure.NumericalFailure("Rotational work quadrature failed: ${q.failure}"))
    }
  }

  /** Instantaneous rotational power `P = τ · ω` delegating to [RotationalMechanics.rotationalPower] (M68). */
  fun evaluateRotationalPower(torqueNm: Vec3, omegaRadPerS: Vec3): MechanicsResult<Double> {
    if (!torqueNm.isFinite() || !omegaRadPerS.isFinite()) {
      return MechanicsResult.Err(MechanicsFailure.NonFiniteInput("torqueNm and omegaRadPerS must be finite"))
    }
    val p = RotationalMechanics.rotationalPower(torqueNm, omegaRadPerS)
    if (!p.isFinite()) return MechanicsResult.Err(MechanicsFailure.NonFiniteOutput("Rotational power overflowed"))
    return MechanicsResult.Ok(p)
  }

  /** Average rotational power `P_avg = W / Δt` (M68). */
  fun evaluateAverageRotationalPower(workJ: Double, durationS: Double): MechanicsResult<Double> {
    if (!workJ.isFinite() || !durationS.isFinite() || durationS <= 0.0) {
      return invalid("workJ finite and durationS > 0 required")
    }
    val p = workJ / durationS
    if (!p.isFinite()) return MechanicsResult.Err(MechanicsFailure.NonFiniteOutput("Average rotational power overflowed"))
    return MechanicsResult.Ok(p)
  }

  // ---- M69: Rolling without slipping ----

  /**
   * Pure rolling-without-slipping evaluation on an incline, enforcing `I > 0` and `μ_k ≤ μ_s`,
   * delegating to [RotationalMechanics.rollingOnIncline] (M69).
   */
  fun evaluateRollingWithoutSlippingOnIncline(
    massKg: Double,
    radiusM: Double,
    momentAboutAxisKgM2: Double,
    angleRad: Double,
    muStatic: Double,
    travelDistanceM: Double = 2.0,
    gravityMPerS2: Double = MechanicsUnits.DEFAULT_GRAVITY_M_S2,
  ): MechanicsResult<RollingWithoutSlippingResult> {
    if (!massKg.isFinite() || !radiusM.isFinite() || !momentAboutAxisKgM2.isFinite() ||
      !angleRad.isFinite() || !muStatic.isFinite() || !travelDistanceM.isFinite() || !gravityMPerS2.isFinite()
    ) {
      return MechanicsResult.Err(MechanicsFailure.NonFiniteInput("Rolling inputs must be finite"))
    }
    if (momentAboutAxisKgM2 <= 0.0 || travelDistanceM < 0.0 || gravityMPerS2 <= 0.0) {
      return invalid("Requires momentAboutAxisKgM2 > 0, travelDistanceM >= 0, gravityMPerS2 > 0")
    }
    val res = when (
      val r = RotationalMechanics.rollingOnIncline(massKg, radiusM, momentAboutAxisKgM2, angleRad, muStatic, muStatic, gravityMPerS2)
    ) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val v = sqrt((2.0 * res.accelerationMPerS2 * travelDistanceM).coerceAtLeast(0.0))
    val w = v / radiusM
    val kTrans = 0.5 * massKg * v * v
    val kRot = 0.5 * momentAboutAxisKgM2 * w * w
    val kTot = kTrans + kRot
    val drop = massKg * gravityMPerS2 * travelDistanceM * sin(angleRad)
    return MechanicsResult.Ok(
      RollingWithoutSlippingResult(
        incline = res,
        travelDistanceM = travelDistanceM,
        speedAtDistanceMPerS = v,
        omegaAtDistanceRadPerS = w,
        translationalKineticEnergyJ = kTrans,
        rotationalKineticEnergyJ = kRot,
        totalKineticEnergyJ = kTot,
        potentialDropJ = drop,
        energyResidualJ = if (res.pureRollingMaintained) kTot - drop else Double.NaN,
        origin = SolutionOrigin.EXACT_ANALYTICAL,
      ),
    )
  }

  // ---- M70: Rolling with slipping ----

  /**
   * Flat-surface rolling-with-slipping transition delegating to [RigidBodyMechanics.horizontalRollingWithSlipping],
   * adding strict NaN/Inf validation and a deterministic trajectory sample list (M70).
   */
  fun evaluateHorizontalRollingWithSlipping(
    massKg: Double,
    radiusM: Double,
    momentAboutComKgM2: Double,
    v0MPerS: Double,
    omega0RadPerS: Double,
    muKinetic: Double,
    sampleCount: Int = 32,
    gravityMPerS2: Double = MechanicsUnits.DEFAULT_GRAVITY_M_S2,
  ): MechanicsResult<HorizontalRollingSlipResult> {
    if (!massKg.isFinite() || !radiusM.isFinite() || !momentAboutComKgM2.isFinite() ||
      !v0MPerS.isFinite() || !omega0RadPerS.isFinite() || !muKinetic.isFinite() || !gravityMPerS2.isFinite()
    ) {
      return MechanicsResult.Err(MechanicsFailure.NonFiniteInput("Horizontal rolling-slip inputs must be finite"))
    }
    if (sampleCount < 2 || sampleCount > 500) return invalid("sampleCount must be in [2, 500]")
    val tr = when (
      val r = RigidBodyMechanics.horizontalRollingWithSlipping(
        massKg, radiusM, momentAboutComKgM2, v0MPerS, omega0RadPerS, muKinetic, gravityMPerS2,
      )
    ) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val sign = when {
      tr.initialSlipSpeedMPerS > 0.0 -> 1.0
      tr.initialSlipSpeedMPerS < 0.0 -> -1.0
      else -> 0.0
    }
    val aLin = -sign * muKinetic * gravityMPerS2
    val alpha = sign * (muKinetic * gravityMPerS2) / (tr.shapeFactorC * radiusM)
    val tEnd = if (tr.transitionTimeS > 0.0) tr.transitionTimeS else 1.0
    val samples = (0..sampleCount).map { i ->
      val t = tEnd * i / sampleCount
      val x = v0MPerS * t + 0.5 * aLin * t * t
      val v = v0MPerS + aLin * t
      val w = omega0RadPerS + alpha * t
      val ke = 0.5 * massKg * v * v + 0.5 * momentAboutComKgM2 * w * w
      RollingSlipSample(t, x, v, w, v - w * radiusM, ke)
    }
    return MechanicsResult.Ok(
      HorizontalRollingSlipResult(
        transition = tr,
        samples = samples,
        assumptionNote = "Constant kinetic friction μ_k > 0 on a flat surface until slip velocity v − ωR vanishes; μ_k = 0 is rejected because pure rolling is never reached.",
        origin = SolutionOrigin.EXACT_ANALYTICAL,
      ),
    )
  }

  /**
   * Incline rolling-with-slipping trajectory and energy-loss analysis for a symmetric body released
   * from rest (`v₀ = 0, ω₀ = 0`), enforcing `μ_k ≤ μ_s` and `I > 0`, delegating to
   * [RotationalMechanics.rollingOnIncline] (M70).
   */
  fun evaluateInclineRollingWithSlipping(
    massKg: Double,
    radiusM: Double,
    momentAboutAxisKgM2: Double,
    angleRad: Double,
    muStatic: Double,
    muKinetic: Double,
    durationS: Double,
    sampleCount: Int = 40,
    gravityMPerS2: Double = MechanicsUnits.DEFAULT_GRAVITY_M_S2,
  ): MechanicsResult<InclineRollingSlipResult> {
    if (!massKg.isFinite() || !radiusM.isFinite() || !momentAboutAxisKgM2.isFinite() ||
      !angleRad.isFinite() || !muStatic.isFinite() || !muKinetic.isFinite() ||
      !durationS.isFinite() || !gravityMPerS2.isFinite()
    ) {
      return MechanicsResult.Err(MechanicsFailure.NonFiniteInput("Incline rolling-slip inputs must be finite"))
    }
    if (momentAboutAxisKgM2 <= 0.0 || durationS <= 0.0 || gravityMPerS2 <= 0.0) {
      return invalid("Requires momentAboutAxisKgM2 > 0, durationS > 0, gravityMPerS2 > 0")
    }
    if (muKinetic > muStatic) {
      return MechanicsResult.Err(
        MechanicsFailure.PhysicalConstraintViolation("Kinetic friction μ_k ($muKinetic) must not exceed static friction μ_s ($muStatic)"),
      )
    }
    if (sampleCount < 2 || sampleCount > 500) return invalid("sampleCount must be in [2, 500]")
    val res = when (
      val r = RotationalMechanics.rollingOnIncline(massKg, radiusM, momentAboutAxisKgM2, angleRad, muStatic, muKinetic, gravityMPerS2)
    ) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val fFric = if (res.pureRollingMaintained) res.requiredStaticFrictionN else muKinetic * massKg * gravityMPerS2 * cos(angleRad)
    val a = res.accelerationMPerS2
    val alpha = res.angularAccelerationRadPerS2
    val samples = (0..sampleCount).map { i ->
      val t = durationS * i / sampleCount
      val x = 0.5 * a * t * t
      val v = a * t
      val w = alpha * t
      val ke = 0.5 * massKg * v * v + 0.5 * momentAboutAxisKgM2 * w * w
      RollingSlipSample(t, x, v, w, v - w * radiusM, ke)
    }
    val dist = 0.5 * a * durationS * durationS
    val thetaRot = 0.5 * alpha * durationS * durationS
    val slipDist = (dist - radiusM * thetaRot).coerceAtLeast(0.0)
    val eLoss = if (res.pureRollingMaintained) 0.0 else fFric * slipDist
    val keFinal = samples.last().kineticEnergyJ
    val drop = massKg * gravityMPerS2 * dist * sin(angleRad)
    return MechanicsResult.Ok(
      InclineRollingSlipResult(
        incline = res,
        isSlipping = !res.pureRollingMaintained,
        samples = samples,
        frictionForceN = fFric,
        distanceM = dist,
        rotationAngleRad = thetaRot,
        slipDistanceM = slipDist,
        frictionEnergyLostJ = eLoss,
        finalKineticEnergyJ = keFinal,
        potentialDropJ = drop,
        energyResidualJ = (keFinal + eLoss) - drop,
        assumptionNote = "Released from rest (v₀ = 0, ω₀ = 0) down the incline; kinetic friction opposes down-plane slip when μ_s < tan(θ)·c/(1+c).",
        origin = SolutionOrigin.EXACT_ANALYTICAL,
      ),
    )
  }

  // ---- M71: Rotational equilibrium ----

  /** 3D static equilibrium check delegating to [RigidBodyMechanics.checkStaticEquilibrium3D] (M71). */
  fun evaluateStaticEquilibrium3D(
    pivotM: Vec3,
    appliedForces: List<Pair<Vec3, Vec3>>,
    forceTolN: Double = 1e-9,
    torqueTolNm: Double = 1e-9,
  ): MechanicsResult<StaticEquilibrium3DResult> {
    if (!forceTolN.isFinite() || forceTolN < 0.0 || !torqueTolNm.isFinite() || torqueTolNm < 0.0) {
      return invalid("Tolerances must be finite and >= 0")
    }
    return RigidBodyMechanics.checkStaticEquilibrium3D(pivotM, appliedForces, forceTolN, torqueTolNm)
  }

  /** Simply supported beam reactions delegating to [RigidBodyMechanics.simplySupportedBeamReactions] (M71). */
  fun evaluateSimplySupportedBeam(
    lengthM: Double,
    pointLoads: List<Pair<Double, Double>>,
  ): MechanicsResult<SimpleBeamReactions> =
    RigidBodyMechanics.simplySupportedBeamReactions(lengthM, pointLoads)

  // ---- M72: Parallel-axis theorem ----

  /** Parallel-axis theorem (Steiner) shift from COM frame, delegating to [RigidBodyMechanics.parallelAxisTheorem] (M72). */
  fun evaluateParallelAxisTheorem(
    inertiaAboutCom: InertiaTensor,
    massKg: Double,
    offsetFromComM: Vec3,
  ): MechanicsResult<ParallelAxisLabResult> {
    if (!massKg.isFinite() || massKg <= 0.0 || !offsetFromComM.isFinite()) {
      return invalid("massKg > 0 and finite offsetFromComM required")
    }
    val shifted = when (val r = RigidBodyMechanics.parallelAxisTheorem(inertiaAboutCom, massKg, offsetFromComM)) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    return MechanicsResult.Ok(
      ParallelAxisLabResult(
        inertiaAboutCom = inertiaAboutCom,
        shiftedInertia = shifted,
        massKg = massKg,
        offsetFromComM = offsetFromComM,
        deltaIzzKgM2 = shifted.matrix[2, 2] - inertiaAboutCom.matrix[2, 2],
        comOriginAssumption = COM_ORIGIN_NOTE,
        origin = SolutionOrigin.EXACT_ANALYTICAL,
      ),
    )
  }

  // ---- M73: Perpendicular-axis theorem ----

  /** Perpendicular-axis theorem for planar laminas, delegating to [RigidBodyMechanics.perpendicularAxisTheoremLamina] (M73). */
  fun evaluatePerpendicularAxisTheorem(
    ixKgM2: Double,
    iyKgM2: Double,
  ): MechanicsResult<PerpendicularAxisLabResult> {
    if (!ixKgM2.isFinite() || !iyKgM2.isFinite()) {
      return MechanicsResult.Err(MechanicsFailure.NonFiniteInput("ixKgM2 and iyKgM2 must be finite"))
    }
    val iz = when (val r = RigidBodyMechanics.perpendicularAxisTheoremLamina(ixKgM2, iyKgM2)) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    return MechanicsResult.Ok(PerpendicularAxisLabResult(ixKgM2, iyKgM2, iz, LAMINA_NOTE, SolutionOrigin.EXACT_ANALYTICAL))
  }

  // ---- M74: Gyroscopic motion ----

  /**
   * Steady gyroscopic precession `Ω_p = τ / (I_s ω_s)` with explicit fast-spin regime validation
   * and overflow guards, delegating to [RigidBodyMechanics.steadyGyroscopicPrecession] (M74).
   */
  fun evaluateSteadyGyroscopicPrecession(
    spinMomentKgM2: Double,
    transverseMomentKgM2: Double,
    spinRateRadPerS: Double,
    torqueMagnitudeNm: Double,
  ): MechanicsResult<GyroscopicPrecessionLabResult> {
    if (!spinMomentKgM2.isFinite() || !transverseMomentKgM2.isFinite() ||
      !spinRateRadPerS.isFinite() || !torqueMagnitudeNm.isFinite()
    ) {
      return MechanicsResult.Err(MechanicsFailure.NonFiniteInput("Gyroscopic inputs must be finite"))
    }
    val raw = when (
      val r = RigidBodyMechanics.steadyGyroscopicPrecession(spinMomentKgM2, transverseMomentKgM2, spinRateRadPerS, torqueMagnitudeNm)
    ) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    if (!raw.precessionRateRadPerS.isFinite()) {
      return MechanicsResult.Err(MechanicsFailure.NonFiniteOutput("Precession rate overflowed for spinRate=$spinRateRadPerS"))
    }
    val lSpin = spinMomentKgM2 * spinRateRadPerS
    val eSpin = 0.5 * spinMomentKgM2 * spinRateRadPerS * spinRateRadPerS
    val ratio = if (abs(torqueMagnitudeNm) > 0.0) (spinMomentKgM2 * spinRateRadPerS * spinRateRadPerS) / abs(torqueMagnitudeNm) else null
    val isValidFastSpin = ratio == null || ratio >= FAST_SPIN_THRESHOLD
    val warn = if (!isValidFastSpin) {
      "Fast-spin approximation weak (I_s ω_s² / |τ| = ${String.format(java.util.Locale.US, "%.2f", ratio)} < $FAST_SPIN_THRESHOLD); use full heavy-symmetric-top ODE for accurate precession and nutation."
    } else null
    val bodyRate = if (abs(torqueMagnitudeNm) == 0.0) raw.bodyFramePrecessionRateRadPerS else null
    return MechanicsResult.Ok(
      GyroscopicPrecessionLabResult(
        forcedPrecessionRateRadPerS = raw.precessionRateRadPerS,
        torqueFreeBodyPrecessionRateRadPerS = bodyRate,
        spinAngularMomentumKgM2PerS = lSpin,
        spinEnergyJ = eSpin,
        fastSpinRatio = ratio,
        isFastSpinApproximationValid = isValidFastSpin,
        validityWarning = warn,
        scopeNote = "Idealized steady precession Ω_p = τ / (I_s ω_s) assumes fast spin (I_s ω_s² >> |τ|). Torque-free body-frame rate is reported only when τ = 0.",
        origin = SolutionOrigin.EXACT_ANALYTICAL,
      ),
    )
  }

  // ---- M75: Precession and nutation ----

  /**
   * Full heavy symmetric-top precession & nutation ODE with strict NaN/Inf guards and explicit
   * Euler-angle convention (`θ = 0` upright `+Z`), delegating to [RigidBodyMechanics.simulateHeavySymmetricTop] (M75).
   */
  fun evaluateHeavySymmetricTop(
    massKg: Double,
    pivotToComM: Double,
    transverseInertiaI1KgM2: Double,
    spinInertiaI3KgM2: Double,
    initialThetaRad: Double,
    initialThetaDotRadPerS: Double,
    initialPhiDotRadPerS: Double,
    initialSpinOmega3RadPerS: Double,
    durationS: Double,
    outputStepS: Double,
    gravityMPerS2: Double = MechanicsUnits.DEFAULT_GRAVITY_M_S2,
  ): MechanicsResult<PrecessionNutationLabResult> {
    if (!massKg.isFinite() || !pivotToComM.isFinite() || !transverseInertiaI1KgM2.isFinite() ||
      !spinInertiaI3KgM2.isFinite() || !initialThetaRad.isFinite() || !initialThetaDotRadPerS.isFinite() ||
      !initialPhiDotRadPerS.isFinite() || !initialSpinOmega3RadPerS.isFinite() ||
      !durationS.isFinite() || !outputStepS.isFinite() || !gravityMPerS2.isFinite()
    ) {
      return MechanicsResult.Err(MechanicsFailure.NonFiniteInput("All heavy symmetric-top inputs must be finite"))
    }
    if (gravityMPerS2 <= 0.0) return invalid("gravityMPerS2 must be > 0")
    val traj = when (
      val r = RigidBodyMechanics.simulateHeavySymmetricTop(
        massKg = massKg,
        pivotToComM = pivotToComM,
        transverseInertiaI1KgM2 = transverseInertiaI1KgM2,
        spinInertiaI3KgM2 = spinInertiaI3KgM2,
        initialThetaRad = initialThetaRad,
        initialThetaDotRadPerS = initialThetaDotRadPerS,
        initialPhiDotRadPerS = initialPhiDotRadPerS,
        initialSpinOmega3RadPerS = initialSpinOmega3RadPerS,
        durationS = durationS,
        outputStepS = outputStepS,
        gravityMPerS2 = gravityMPerS2,
      )
    ) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    if (!traj.maxEnergyDriftJ.isFinite() || !traj.totalPrecessionDeltaPhiRad.isFinite()) {
      return MechanicsResult.Err(MechanicsFailure.NonFiniteOutput("Symmetric-top trajectory produced non-finite values"))
    }
    return MechanicsResult.Ok(
      PrecessionNutationLabResult(
        trajectory = traj,
        angleConventionNote = TOP_ANGLE_CONVENTION_NOTE,
        singularityNote = TOP_SINGULARITY_NOTE,
        origin = SolutionOrigin.NUMERICAL_APPROXIMATION,
      ),
    )
  }

  private fun invalid(detail: String): MechanicsResult.Err =
    MechanicsResult.Err(MechanicsFailure.InvalidInput(detail))
}
