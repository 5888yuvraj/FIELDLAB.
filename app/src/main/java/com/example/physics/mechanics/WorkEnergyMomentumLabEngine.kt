package com.example.physics.mechanics

import com.example.physics.Vec2
import com.example.physics.math.ConservativeCheckResult
import com.example.physics.math.ConservativeDiagnostics
import com.example.physics.math.DerivativeScheme
import com.example.physics.math.GaussLegendreOrder
import com.example.physics.math.IntegralTheoremChecks
import com.example.physics.math.ParametricCurve2D
import com.example.physics.math.ParametricCurve3D
import com.example.physics.math.PathComparison
import com.example.physics.math.PathIndependenceResult
import com.example.physics.math.PotentialSignConvention
import com.example.physics.math.Quadrature
import com.example.physics.math.QuadratureErrorEstimate
import com.example.physics.math.QuadratureResult
import com.example.physics.math.ScalarField2D
import com.example.physics.math.SymplecticMethod
import com.example.physics.math.Vec3
import com.example.physics.math.VectorField2D
import com.example.physics.math.VectorField3D
import com.example.physics.math.VectorIntegrals
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max

/** Sign classification for constant-force work `W = F · Δr` (M41). */
enum class WorkSignRegime {
  POSITIVE,
  NEGATIVE,
  ZERO_PERPENDICULAR,
  ZERO_INPUT,
}

/** Result for constant-force work with angle-based decomposition (M41). */
data class ConstantWorkResult(
  val workJ: Double,
  val forceMagnitudeN: Double,
  val displacementMagnitudeM: Double,
  val angleRad: Double?,
  val angleDeg: Double?,
  val cosTheta: Double?,
  val tangentialForceN: Double?,
  val signRegime: WorkSignRegime,
  val origin: SolutionOrigin,
)

/** Method identifier for variable-force and line-integral work (M42). */
enum class VariableWorkMode {
  ONE_D_QUADRATURE,
  LINE_INTEGRAL_2D,
  LINE_INTEGRAL_3D_ADAPTIVE,
  LINE_INTEGRAL_3D_GAUSS_LEGENDRE,
}

/** Result for variable-force or oriented line-integral work (M42). */
data class VariableWorkResult(
  val workJ: Double,
  val mode: VariableWorkMode,
  val origin: SolutionOrigin,
  val errorEstimate: QuadratureErrorEstimate? = null,
  val evaluationCount: Int? = null,
  val subintervalsUsed: Int = 1,
  val note: String? = null,
)

/** Single-state translational kinetic energy result (M43). */
data class KineticEnergyResult(
  val massKg: Double,
  val velocityMPerS: Vec3,
  val speedMPerS: Double,
  val kineticEnergyJ: Double,
  val origin: SolutionOrigin,
)

/** Comparison between two translational kinetic-energy states (M43). */
data class KineticEnergyComparisonResult(
  val initial: KineticEnergyResult,
  val final: KineticEnergyResult,
  val deltaKineticJ: Double,
  val energyRatio: Double?,
  val speedRatio: Double?,
  val origin: SolutionOrigin,
)

/** Supported potential-energy models (M44). */
enum class PotentialEnergyForm {
  UNIFORM_GRAVITY,
  HOOKE_SPRING,
  NEWTONIAN_GRAVITY,
}

/** Potential-energy evaluation result (M44). */
data class PotentialEnergyResult(
  val form: PotentialEnergyForm,
  val potentialEnergyJ: Double,
  val specificPotentialJPerKg: Double? = null,
  val origin: SolutionOrigin,
)

/** Combined 2D conservative-force diagnostics delegating to EF-2 [IntegralTheoremChecks] (M45). */
data class ConservativeField2DReport(
  val localDiagnostics: ConservativeDiagnostics,
  val pathComparison: PathComparison? = null,
  val recoveredDeltaPotentialJ: Double? = null,
  val isConsistentWithConservative: Boolean,
  val origin: SolutionOrigin,
)

/** Combined 3D conservative-force diagnostics delegating to EF-2 [IntegralTheoremChecks] (M45). */
data class ConservativeField3DReport(
  val localDiagnostics: ConservativeDiagnostics,
  val pathComparison: PathComparison? = null,
  val recoveredDeltaPotentialJ: Double? = null,
  val isConsistentWithConservative: Boolean,
  val origin: SolutionOrigin,
)

/** Numerical method used to compute non-conservative work along a path (M46). */
enum class TrajectoryWorkMethod {
  ADAPTIVE_SIMPSON_CURVE,
  TRAPEZOID_POWER_SAMPLES,
}

/** Dissipative / non-conservative work result along a curve or sampled trajectory (M46). */
data class DissipativeWorkResult(
  val workNonConservativeJ: Double,
  val totalPathLengthM: Double,
  /** Defined as `-workNonConservativeJ` (positive when mechanical energy is removed; never clamped). */
  val energyDissipatedJ: Double,
  val method: TrajectoryWorkMethod,
  val sampleCount: Int?,
  val subintervalsUsed: Int?,
  val assumptionsNote: String,
  val origin: SolutionOrigin,
)

/** Coulomb friction work evaluation composing [NewtonianDynamics.evaluateFriction] and [WorkEnergyEngine.workConstantForce] (M46). */
data class FrictionWorkResult(
  val friction: FrictionEvaluation,
  val workByFrictionJ: Double,
  val energyDissipatedJ: Double,
  val origin: SolutionOrigin,
)

/** Work-energy theorem evaluation explicitly distinguishing theorem residual from energy conservation (M47). */
data class WorkEnergyTheoremResult(
  val budget: EnergyBudgetResult,
  val toleranceJ: Double,
  /** True iff `abs(budget.workEnergyResidualJ) <= toleranceJ`. */
  val theoremSatisfied: Boolean,
  /** True iff `abs(budget.mechanicalEnergyDriftJ) <= toleranceJ` (delegated from [EnergyBudgetResult.isConservedWithinTolerance]). */
  val mechanicalEnergyConserved: Boolean,
  val origin: SolutionOrigin,
)

/** Optional specification for cross-checking energy drift with EF-18 [AnalyticalMechanicsEngine.integrateSeparableSymplectic] (M48). */
data class SymplecticCrossCheckSpec(
  val name: String,
  val q0: DoubleArray,
  val v0: DoubleArray,
  val stepCount: Int,
  val acceleration: (t: Double, q: DoubleArray) -> DoubleArray,
  val totalEnergy: (q: DoubleArray, v: DoubleArray, t: Double) -> Double,
  val method: SymplecticMethod = SymplecticMethod.VELOCITY_VERLET,
)

/** Mechanical-energy conservation and drift result with optional symplectic cross-check (M48). */
data class EnergyConservationResult(
  val simulation: MechanicsSimulationResult,
  val symplecticComparison: AnalyticalTrajectory?,
  val initialEnergyJ: Double,
  val finalEnergyJ: Double,
  val energyDriftJ: Double,
  val maxAbsEnergyDriftJ: Double,
  val relativeMaxDrift: Double,
  val toleranceJ: Double,
  val isConservedWithinTolerance: Boolean,
  val origin: SolutionOrigin,
)

/** Physical range classification for mechanical efficiency `η = output / input` (M49). */
enum class EfficiencyRegime {
  NEGATIVE_OUTPUT,
  ZERO_OUTPUT,
  CONVENTIONAL,
  UNIT_IDEAL,
  OVER_UNITY,
}

/** Mechanical efficiency evaluation preserving raw un-clamped values (M49). */
data class EfficiencyResult(
  val efficiency: Double,
  val efficiencyPercent: Double,
  val regime: EfficiencyRegime,
  val note: String?,
  val origin: SolutionOrigin,
)

/** Single-particle linear momentum result (M50). */
data class ParticleMomentumResult(
  val massKg: Double,
  val velocityMPerS: Vec3,
  val momentumKgMPerS: Vec3,
  val magnitudeKgMPerS: Double,
  val origin: SolutionOrigin,
)

/** Multi-particle system linear momentum and centre-of-mass velocity result (M50). */
data class SystemMomentumResult(
  val totalMassKg: Double,
  val totalMomentumKgMPerS: Vec3,
  val magnitudeKgMPerS: Double,
  val centreOfMassVelocityMPerS: Vec3,
  val particleMomenta: List<ParticleMomentumResult>,
  val origin: SolutionOrigin,
)

/** Constant or variable-force impulse result (M51). */
data class ImpulseResult(
  val impulseNs: Vec3,
  val magnitudeNs: Double,
  val signedDurationS: Double,
  val averageForceN: Vec3?,
  val subintervalsUsed: Int,
  val origin: SolutionOrigin,
  val note: String? = null,
)

/** Momentum-balance verification over an interval accounting for external impulse (M52). */
data class MomentumBalanceResult(
  val initialMomentumKgMPerS: Vec3,
  val finalMomentumKgMPerS: Vec3,
  val externalImpulseNs: Vec3,
  val predictedFinalMomentumKgMPerS: Vec3,
  val deltaMomentumKgMPerS: Vec3,
  val residualVectorKgMPerS: Vec3,
  val residualMagnitudeKgMPerS: Double,
  val toleranceKgMPerS: Double,
  val isBalancedWithinTolerance: Boolean,
  val origin: SolutionOrigin,
)

/** Collision regime classification for two-body point-mass impacts (M53–M55). */
enum class CollisionType(val label: String) {
  ELASTIC("Elastic (e = 1)"),
  PARTIALLY_INELASTIC("Partially inelastic (0 < e < 1)"),
  PERFECTLY_INELASTIC("Perfectly inelastic (e = 0)"),
}

/** Two-body collision result delegating directly to [CollisionSolver] (M53–M55). */
data class CollisionLabResult(
  val type: CollisionType,
  val outcome: CollisionOutcome,
  val fractionalEnergyLoss: Double?,
  val relativeNormalSpeedBeforeMPerS: Double,
  val relativeNormalSpeedAfterMPerS: Double,
  val scopeNote: String,
  val origin: SolutionOrigin,
)

/** Scoped 2D smooth point-mass oblique collision result delegating to [CollisionSolver.solveOblique] (M56). */
data class Collision2DLabResult(
  val collision: CollisionLabResult,
  val contactNormal: Vec3,
  val v1BeforeMPerS: Vec3,
  val v2BeforeMPerS: Vec3,
  val v1AfterMPerS: Vec3,
  val v2AfterMPerS: Vec3,
  val body1DeflectionAngleRad: Double?,
  val body2DeflectionAngleRad: Double?,
  val impactParameterM: Double?,
  val combinedRadiusM: Double?,
  val momentumResidualKgMPerS: Double,
  val scopeNote: String,
  val origin: SolutionOrigin,
)

/** Two-body explosion/recoil accounting result delegating to [CollisionSolver.twoBodyRecoil] (M57). */
data class RecoilLabResult(
  val outcome: RecoilOutcome,
  val m1Kg: Double,
  val m2Kg: Double,
  val parentVelocityMPerS: Vec3,
  val momentumBeforeKgMPerS: Vec3,
  val momentumAfterKgMPerS: Vec3,
  val kineticEnergyBeforeJ: Double,
  val kineticEnergyAfterJ: Double,
  val deltaKineticEnergyJ: Double,
  val comSpeedRatioV1OverV2: Double,
  val origin: SolutionOrigin,
)

/** System centre-of-mass result delegating to [MomentumAndCom.computeCentreOfMass] and optionally [RigidBodyMechanics.assembleCompositeBody] (M58). */
data class CentreOfMassLabResult(
  val comResult: CentreOfMassResult,
  val externalNetForceN: Vec3,
  val comAccelerationMPerS2: Vec3,
  val compositeRigidBody: CompositeRigidBody? = null,
  val origin: SolutionOrigin,
)

/**
 * Lightweight, stateless concept-level facade for Mechanics Group `M-C` concepts `M41–M58`.
 *
 * Strictly delegates all core physics formulas, quadratures, vector-calculus checks, ODE
 * integration, and collision solvers to FIELDLAB's accepted EF-6A, EF-2, and EF-18 engines:
 * [WorkEnergyEngine], [MomentumAndCom], [CollisionSolver], [MechanicsSimulator],
 * [NewtonianDynamics], [NewtonianGravitation], [IntegralTheoremChecks], [VectorIntegrals],
 * [Quadrature], and [AnalyticalMechanicsEngine].
 */
object WorkEnergyMomentumLabEngine {

  private const val COLLISION_SCOPE_NOTE =
    "Two-body smooth point-mass collision along contactNormal; simultaneous multi-body contact and rotational impact dynamics are out of scope."

  private const val COLLISION_2D_SCOPE_NOTE =
    "Two-body smooth (frictionless) 2D oblique collision in the XY plane (z = 0); tangential velocity components are conserved per body and rotational spin/friction are out of scope."

  private const val CURVE_DISSIPATIVE_NOTE =
    "Evaluates non-conservative force F_nc(u, r(u), v(u)) directly at the curve state and integrates F_nc · r'(u) via EF-2 adaptive Simpson quadrature across the requested subintervals."

  private const val SAMPLED_DISSIPATIVE_NOTE =
    "Composite trapezoidal integration of instantaneous power P(t_i) = F_nc(t_i, r_i, v_i) · v_i over actual trajectory samples in ascending time; chord-length sum approximates total path length."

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

  private fun validateTolerances(absTol: Double, relTol: Double): MechanicsResult.Err? {
    if (!absTol.isFinite() || absTol < 0.0 || !relTol.isFinite() || relTol < 0.0 || (absTol == 0.0 && relTol == 0.0)) {
      return MechanicsResult.Err(
        MechanicsFailure.InvalidInput("Tolerances must be finite, >= 0, and not both 0 (absTol=$absTol, relTol=$relTol)"),
      )
    }
    return null
  }

  private fun validateNonNegativeFinite(value: Double, name: String): MechanicsResult.Err? {
    if (!value.isFinite() || value < 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("$name must be finite and >= 0, got $value"))
    }
    return null
  }

  // ---- M41: Work done by constant forces ----

  /** Evaluates constant-force work `W = F · Δr` with angle decomposition and sign regime (M41). */
  fun evaluateConstantWork(
    forceN: Vec3,
    displacementM: Vec3,
    zeroTol: Double = 1e-12,
  ): MechanicsResult<ConstantWorkResult> {
    validateNonNegativeFinite(zeroTol, "zeroTol")?.let { return it }
    val work = when (val r = WorkEnergyEngine.workConstantForce(forceN, displacementM)) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val fMag = forceN.magnitude()
    val dMag = displacementM.magnitude()
    if (!fMag.isFinite() || !dMag.isFinite()) {
      return MechanicsResult.Err(MechanicsFailure.NonFiniteOutput("Vector magnitude overflowed"))
    }
    val hasAngle = fMag > 0.0 && dMag > 0.0
    val angleRad = if (hasAngle) atan2(forceN.cross(displacementM).magnitude(), work) else null
    val angleDeg = angleRad?.let { it * 180.0 / PI }
    val cosTheta = if (hasAngle) cos(angleRad!!) else null
    val fTan = if (hasAngle) fMag * cosTheta!! else null
    val regime = when {
      !hasAngle -> WorkSignRegime.ZERO_INPUT
      abs(work) <= zeroTol * max(1.0, fMag * dMag) -> WorkSignRegime.ZERO_PERPENDICULAR
      work > 0.0 -> WorkSignRegime.POSITIVE
      else -> WorkSignRegime.NEGATIVE
    }
    return MechanicsResult.Ok(
      ConstantWorkResult(
        workJ = work,
        forceMagnitudeN = fMag,
        displacementMagnitudeM = dMag,
        angleRad = angleRad,
        angleDeg = angleDeg,
        cosTheta = cosTheta,
        tangentialForceN = fTan,
        signRegime = regime,
        origin = SolutionOrigin.EXACT_ANALYTICAL,
      ),
    )
  }

  // ---- M42: Work done by variable forces ----

  /** Evaluates 1D variable-force work `∫_{xStart}^{xEnd} F(x) dx`, delegating to [WorkEnergyEngine.workVariableForce1D] (M42). */
  fun evaluateVariableWork1D(
    xStartM: Double,
    xEndM: Double,
    forceAtX: (xM: Double) -> Double,
    absTol: Double = 1e-10,
    relTol: Double = 1e-9,
    subintervals: Int = 1,
  ): MechanicsResult<VariableWorkResult> {
    if (!xStartM.isFinite() || !xEndM.isFinite()) {
      return MechanicsResult.Err(MechanicsFailure.NonFiniteInput("Integration bounds must be finite"))
    }
    if (subintervals < 1) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("subintervals must be >= 1, got $subintervals"))
    }
    validateTolerances(absTol, relTol)?.let { return it }

    if (subintervals == 1 || xStartM == xEndM) {
      val work = when (val r = WorkEnergyEngine.workVariableForce1D(xStartM, xEndM, forceAtX, absTol, relTol)) {
        is MechanicsResult.Ok -> r.value
        is MechanicsResult.Err -> return r
      }
      return MechanicsResult.Ok(
        VariableWorkResult(
          workJ = work,
          mode = VariableWorkMode.ONE_D_QUADRATURE,
          origin = SolutionOrigin.NUMERICAL_APPROXIMATION,
          subintervalsUsed = if (xStartM == xEndM) 0 else 1,
        ),
      )
    }

    val acc = NeumaierSum()
    val perAbsTol = absTol / subintervals
    val span = xEndM - xStartM
    for (i in 0 until subintervals) {
      val a = xStartM + (span * i) / subintervals
      val b = if (i == subintervals - 1) xEndM else xStartM + (span * (i + 1)) / subintervals
      val seg = when (val r = WorkEnergyEngine.workVariableForce1D(a, b, forceAtX, perAbsTol, relTol)) {
        is MechanicsResult.Ok -> r.value
        is MechanicsResult.Err -> return r
      }
      acc.add(seg)
    }
    val total = acc.total()
    if (!total.isFinite()) {
      return MechanicsResult.Err(MechanicsFailure.NonFiniteOutput("Variable-force work overflowed"))
    }
    return MechanicsResult.Ok(
      VariableWorkResult(
        workJ = total,
        mode = VariableWorkMode.ONE_D_QUADRATURE,
        origin = SolutionOrigin.NUMERICAL_APPROXIMATION,
        subintervalsUsed = subintervals,
        note = "Subdivided across $subintervals equal segments before adaptive Simpson quadrature.",
      ),
    )
  }

  /** Evaluates 2D oriented line-integral work `∫_C F · dr` via EF-2 [VectorIntegrals.vectorLineIntegral2D] (M42). */
  fun evaluateLineIntegralWork2D(
    field: VectorField2D,
    curve: ParametricCurve2D,
    order: GaussLegendreOrder = GaussLegendreOrder.N8,
    subintervals: Int = 1,
    step: Double? = null,
    scheme: DerivativeScheme = DerivativeScheme.CENTRAL_4,
  ): MechanicsResult<VariableWorkResult> {
    return when (val r = VectorIntegrals.vectorLineIntegral2D(field, curve, order, subintervals, step, scheme)) {
      is QuadratureResult.Succeeded -> MechanicsResult.Ok(
        VariableWorkResult(
          workJ = r.value,
          mode = VariableWorkMode.LINE_INTEGRAL_2D,
          origin = SolutionOrigin.NUMERICAL_APPROXIMATION,
          errorEstimate = r.errorEstimate,
          evaluationCount = r.evaluationCount,
          subintervalsUsed = subintervals,
        ),
      )
      is QuadratureResult.Failed -> MechanicsResult.Err(MechanicsFailure.NumericalFailure("2D line work failed: ${r.failure}"))
    }
  }

  /** Evaluates 3D oriented line-integral work `∫_C F · dr` via EF-2 [VectorIntegrals.vectorLineIntegral3D] (M42). */
  fun evaluateLineIntegralWork3D(
    field: VectorField3D,
    curve: ParametricCurve3D,
    order: GaussLegendreOrder = GaussLegendreOrder.N8,
    subintervals: Int = 1,
    step: Double? = null,
    scheme: DerivativeScheme = DerivativeScheme.CENTRAL_4,
  ): MechanicsResult<VariableWorkResult> {
    return when (val r = VectorIntegrals.vectorLineIntegral3D(field, curve, order, subintervals, step, scheme)) {
      is QuadratureResult.Succeeded -> MechanicsResult.Ok(
        VariableWorkResult(
          workJ = r.value,
          mode = VariableWorkMode.LINE_INTEGRAL_3D_GAUSS_LEGENDRE,
          origin = SolutionOrigin.NUMERICAL_APPROXIMATION,
          errorEstimate = r.errorEstimate,
          evaluationCount = r.evaluationCount,
          subintervalsUsed = subintervals,
        ),
      )
      is QuadratureResult.Failed -> MechanicsResult.Err(MechanicsFailure.NumericalFailure("3D line work failed: ${r.failure}"))
    }
  }

  /** Evaluates 3D line-integral work `∫ F(r(u)) · r'(u) du` via [WorkEnergyEngine.workLineIntegral3D] (M42). */
  fun evaluateLineIntegralWork3DAdaptive(
    uStart: Double,
    uEnd: Double,
    positionAt: (u: Double) -> Vec3,
    velocityAt: (u: Double) -> Vec3,
    forceAt: (posM: Vec3) -> Vec3,
    absTol: Double = 1e-9,
    relTol: Double = 1e-8,
  ): MechanicsResult<VariableWorkResult> {
    validateTolerances(absTol, relTol)?.let { return it }
    val work = when (
      val r = WorkEnergyEngine.workLineIntegral3D(uStart, uEnd, positionAt, velocityAt, forceAt, absTol, relTol)
    ) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    return MechanicsResult.Ok(
      VariableWorkResult(
        workJ = work,
        mode = VariableWorkMode.LINE_INTEGRAL_3D_ADAPTIVE,
        origin = SolutionOrigin.NUMERICAL_APPROXIMATION,
      ),
    )
  }

  // ---- M43: Kinetic energy ----

  /** Evaluates translational kinetic energy `K = ½ m |v|²` via [WorkEnergyEngine.kineticEnergy] (M43). */
  fun evaluateKineticEnergy(massKg: Double, velocityMPerS: Vec3): MechanicsResult<KineticEnergyResult> {
    val ke = when (val r = WorkEnergyEngine.kineticEnergy(massKg, velocityMPerS)) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    return MechanicsResult.Ok(
      KineticEnergyResult(
        massKg = massKg,
        velocityMPerS = velocityMPerS,
        speedMPerS = velocityMPerS.magnitude(),
        kineticEnergyJ = ke,
        origin = SolutionOrigin.EXACT_ANALYTICAL,
      ),
    )
  }

  /** Compares two translational kinetic-energy states (M43). */
  fun compareKineticEnergy(
    initialMassKg: Double,
    initialVelocityMPerS: Vec3,
    finalVelocityMPerS: Vec3,
    finalMassKg: Double = initialMassKg,
  ): MechanicsResult<KineticEnergyComparisonResult> {
    val k0 = when (val r = evaluateKineticEnergy(initialMassKg, initialVelocityMPerS)) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val k1 = when (val r = evaluateKineticEnergy(finalMassKg, finalVelocityMPerS)) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    return MechanicsResult.Ok(
      KineticEnergyComparisonResult(
        initial = k0,
        final = k1,
        deltaKineticJ = k1.kineticEnergyJ - k0.kineticEnergyJ,
        energyRatio = if (k0.kineticEnergyJ > 0.0) k1.kineticEnergyJ / k0.kineticEnergyJ else null,
        speedRatio = if (k0.speedMPerS > 0.0) k1.speedMPerS / k0.speedMPerS else null,
        origin = SolutionOrigin.EXACT_ANALYTICAL,
      ),
    )
  }

  // ---- M44: Potential energy ----

  /** Evaluates uniform gravitational potential energy `U_g = m g h` (requires `m > 0`, `g > 0`) (M44). */
  fun evaluateUniformGravitationalPotential(
    massKg: Double,
    heightM: Double,
    gravityMPerS2: Double = MechanicsUnits.DEFAULT_GRAVITY_M_S2,
  ): MechanicsResult<PotentialEnergyResult> {
    if (!massKg.isFinite() || massKg <= 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("massKg must be finite and > 0, got $massKg"))
    }
    val u = when (val r = WorkEnergyEngine.gravitationalPotentialUniform(massKg, heightM, gravityMPerS2)) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    return MechanicsResult.Ok(
      PotentialEnergyResult(
        form = PotentialEnergyForm.UNIFORM_GRAVITY,
        potentialEnergyJ = u,
        specificPotentialJPerKg = gravityMPerS2 * heightM,
        origin = SolutionOrigin.EXACT_ANALYTICAL,
      ),
    )
  }

  /** Evaluates Hookean spring potential energy `U_s = ½ k x²` via [WorkEnergyEngine.springPotentialEnergy] (M44). */
  fun evaluateSpringPotential(
    springConstantNPerM: Double,
    displacementM: Double,
  ): MechanicsResult<PotentialEnergyResult> {
    val u = when (val r = WorkEnergyEngine.springPotentialEnergy(springConstantNPerM, displacementM)) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    return MechanicsResult.Ok(
      PotentialEnergyResult(
        form = PotentialEnergyForm.HOOKE_SPRING,
        potentialEnergyJ = u,
        origin = SolutionOrigin.EXACT_ANALYTICAL,
      ),
    )
  }

  /** Evaluates two-body Newtonian gravitational potential energy `U = -G M m / r` (requires positive masses and `r > 0`) (M44). */
  fun evaluateNewtonianGravitationalPotential(
    sourceMassKg: Double,
    testMassKg: Double,
    separationM: Double,
  ): MechanicsResult<PotentialEnergyResult> {
    if (!sourceMassKg.isFinite() || sourceMassKg <= 0.0 || !testMassKg.isFinite() || testMassKg <= 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("sourceMassKg and testMassKg must be finite and > 0"))
    }
    val u = when (val r = NewtonianGravitation.potentialEnergy(sourceMassKg, testMassKg, separationM)) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val phi = when (val r = NewtonianGravitation.potential(sourceMassKg, separationM)) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    return MechanicsResult.Ok(
      PotentialEnergyResult(
        form = PotentialEnergyForm.NEWTONIAN_GRAVITY,
        potentialEnergyJ = u,
        specificPotentialJPerKg = phi,
        origin = SolutionOrigin.EXACT_ANALYTICAL,
      ),
    )
  }

  // ---- M45: Conservative forces ----

  /** Pointwise 2D curl check delegating to [WorkEnergyEngine.isConservative2D] with explicit tolerance validation (M45). */
  fun checkLocalConservative2DPoint(
    fx: (x: Double, y: Double) -> Double,
    fy: (x: Double, y: Double) -> Double,
    xM: Double,
    yM: Double,
    stepM: Double = 1e-5,
    curlTol: Double = 1e-6,
  ): MechanicsResult<Pair<Boolean, Double>> {
    validateNonNegativeFinite(curlTol, "curlTol")?.let { return it }
    return WorkEnergyEngine.isConservative2D(fx, fy, xM, yM, stepM, curlTol)
  }

  /** 2D conservative-force diagnostics including optional path-independence and potential-difference checks via EF-2 (M45). */
  fun diagnoseConservative2D(
    field: VectorField2D,
    samplePoints: List<Vec2>,
    curlTolerance: Double = 1e-6,
    analyticCurl: ScalarField2D? = null,
    pathA: ParametricCurve2D? = null,
    pathB: ParametricCurve2D? = null,
    order: GaussLegendreOrder = GaussLegendreOrder.N8,
    subintervals: Int = 1,
    endpointTol: Double = 1e-9,
    absTol: Double = 1e-8,
    relTol: Double = 1e-8,
    scheme: DerivativeScheme = DerivativeScheme.CENTRAL_4,
  ): MechanicsResult<ConservativeField2DReport> {
    if ((pathA == null) != (pathB == null)) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Provide both pathA and pathB, or neither"))
    }
    val local = when (
      val r = IntegralTheoremChecks.checkConservative2D(field, samplePoints, curlTolerance, analyticCurl, scheme = scheme)
    ) {
      is ConservativeCheckResult.Checked -> r.diagnostics
      is ConservativeCheckResult.Failed -> return MechanicsResult.Err(
        MechanicsFailure.NumericalFailure("2D conservative check failed at sample ${r.sampleIndex}: ${r.failure}"),
      )
    }
    var pathComp: PathComparison? = null
    var deltaU: Double? = null
    if (pathA != null && pathB != null) {
      pathComp = when (
        val r = IntegralTheoremChecks.checkPathIndependence2D(
          field, pathA, pathB, order, subintervals, endpointTol, absTol, relTol, scheme = scheme,
        )
      ) {
        is PathIndependenceResult.Compared -> r.comparison
        is PathIndependenceResult.EndpointMismatch -> return MechanicsResult.Err(
          MechanicsFailure.PhysicalConstraintViolation("Path endpoint mismatch (${r.endpoint}): distance=${r.distance} > tol=${r.tolerance}"),
        )
        is PathIndependenceResult.Failed -> return MechanicsResult.Err(
          MechanicsFailure.NumericalFailure("2D path independence failed (${r.side}): ${r.failure}"),
        )
      }
      deltaU = when (
        val r = IntegralTheoremChecks.recoverPotentialDifference2D(
          field, pathA, PotentialSignConvention.FORCE_MINUS_GRAD, order, subintervals, scheme = scheme,
        )
      ) {
        is QuadratureResult.Succeeded -> r.value
        is QuadratureResult.Failed -> return MechanicsResult.Err(
          MechanicsFailure.NumericalFailure("2D potential recovery failed: ${r.failure}"),
        )
      }
    }
    val consistent = local.isLocallyIrrotational && (pathComp?.withinTolerance ?: true)
    return MechanicsResult.Ok(
      ConservativeField2DReport(
        localDiagnostics = local,
        pathComparison = pathComp,
        recoveredDeltaPotentialJ = deltaU,
        isConsistentWithConservative = consistent,
        origin = SolutionOrigin.NUMERICAL_APPROXIMATION,
      ),
    )
  }

  /** 3D conservative-force diagnostics including optional path-independence and potential-difference checks via EF-2 (M45). */
  fun diagnoseConservative3D(
    field: VectorField3D,
    samplePoints: List<Vec3>,
    curlTolerance: Double = 1e-6,
    analyticCurl: VectorField3D? = null,
    pathA: ParametricCurve3D? = null,
    pathB: ParametricCurve3D? = null,
    order: GaussLegendreOrder = GaussLegendreOrder.N8,
    subintervals: Int = 1,
    endpointTol: Double = 1e-9,
    absTol: Double = 1e-8,
    relTol: Double = 1e-8,
    scheme: DerivativeScheme = DerivativeScheme.CENTRAL_4,
  ): MechanicsResult<ConservativeField3DReport> {
    if ((pathA == null) != (pathB == null)) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Provide both pathA and pathB, or neither"))
    }
    val local = when (
      val r = IntegralTheoremChecks.checkConservative3D(field, samplePoints, curlTolerance, analyticCurl, scheme = scheme)
    ) {
      is ConservativeCheckResult.Checked -> r.diagnostics
      is ConservativeCheckResult.Failed -> return MechanicsResult.Err(
        MechanicsFailure.NumericalFailure("3D conservative check failed at sample ${r.sampleIndex}: ${r.failure}"),
      )
    }
    var pathComp: PathComparison? = null
    var deltaU: Double? = null
    if (pathA != null && pathB != null) {
      pathComp = when (
        val r = IntegralTheoremChecks.checkPathIndependence3D(
          field, pathA, pathB, order, subintervals, endpointTol, absTol, relTol, scheme = scheme,
        )
      ) {
        is PathIndependenceResult.Compared -> r.comparison
        is PathIndependenceResult.EndpointMismatch -> return MechanicsResult.Err(
          MechanicsFailure.PhysicalConstraintViolation("Path endpoint mismatch (${r.endpoint}): distance=${r.distance} > tol=${r.tolerance}"),
        )
        is PathIndependenceResult.Failed -> return MechanicsResult.Err(
          MechanicsFailure.NumericalFailure("3D path independence failed (${r.side}): ${r.failure}"),
        )
      }
      deltaU = when (
        val r = IntegralTheoremChecks.recoverPotentialDifference3D(
          field, pathA, PotentialSignConvention.FORCE_MINUS_GRAD, order, subintervals, scheme = scheme,
        )
      ) {
        is QuadratureResult.Succeeded -> r.value
        is QuadratureResult.Failed -> return MechanicsResult.Err(
          MechanicsFailure.NumericalFailure("3D potential recovery failed: ${r.failure}"),
        )
      }
    }
    val consistent = local.isLocallyIrrotational && (pathComp?.withinTolerance ?: true)
    return MechanicsResult.Ok(
      ConservativeField3DReport(
        localDiagnostics = local,
        pathComparison = pathComp,
        recoveredDeltaPotentialJ = deltaU,
        isConsistentWithConservative = consistent,
        origin = SolutionOrigin.NUMERICAL_APPROXIMATION,
      ),
    )
  }

  // ---- M46: Non-conservative forces & dissipative trajectory work ----

  /** Evaluates Coulomb friction and its constant-displacement work using [NewtonianDynamics.evaluateFriction] and [WorkEnergyEngine.workConstantForce] (M46). */
  fun evaluateFrictionWork(
    normalForceN: Double,
    muStatic: Double,
    muKinetic: Double,
    appliedTangentForceN: Double,
    displacementM: Double,
    velocityTangentMPerS: Double = displacementM,
  ): MechanicsResult<FrictionWorkResult> {
    if (!displacementM.isFinite()) {
      return MechanicsResult.Err(MechanicsFailure.NonFiniteInput("displacementM must be finite"))
    }
    val friction = when (
      val r = NewtonianDynamics.evaluateFriction(
        normalForceN = normalForceN,
        muStatic = muStatic,
        muKinetic = muKinetic,
        appliedTangentForceN = appliedTangentForceN,
        velocityTangentMPerS = velocityTangentMPerS,
      )
    ) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val work = when (
      val r = WorkEnergyEngine.workConstantForce(
        forceN = Vec3(friction.frictionForceN, 0.0, 0.0),
        displacementM = Vec3(displacementM, 0.0, 0.0),
      )
    ) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    return MechanicsResult.Ok(
      FrictionWorkResult(
        friction = friction,
        workByFrictionJ = work,
        energyDissipatedJ = -work,
        origin = SolutionOrigin.EXACT_ANALYTICAL,
      ),
    )
  }

  /**
   * Computes non-conservative work `W_nc = ∫ F_nc(u, r(u), v(u)) · r'(u) du` along a parametric curve.
   * Always evaluates [nonConservativeForceAt] at the exact curve state `(u, r(u), v(u))`.
   */
  fun evaluateDissipativeWorkAlongCurve(
    uStart: Double,
    uEnd: Double,
    positionAt: (u: Double) -> Vec3,
    velocityAt: (u: Double) -> Vec3,
    nonConservativeForceAt: (u: Double, posM: Vec3, velMPerS: Vec3) -> Vec3,
    absTol: Double = 1e-9,
    relTol: Double = 1e-8,
    subintervals: Int = 1,
  ): MechanicsResult<DissipativeWorkResult> {
    if (!uStart.isFinite() || !uEnd.isFinite()) {
      return MechanicsResult.Err(MechanicsFailure.NonFiniteInput("Curve parameter bounds must be finite"))
    }
    if (subintervals < 1) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("subintervals must be >= 1, got $subintervals"))
    }
    validateTolerances(absTol, relTol)?.let { return it }

    val workSum = NeumaierSum()
    val lenSum = NeumaierSum()
    val span = uEnd - uStart
    val perAbsTol = absTol / subintervals
    val powerIntegrand: (Double) -> Double = { u ->
      val pos = positionAt(u)
      val vel = velocityAt(u)
      val f = nonConservativeForceAt(u, pos, vel)
      if (!pos.isFinite() || !vel.isFinite() || !f.isFinite()) Double.NaN else f.dot(vel)
    }
    val speedIntegrand: (Double) -> Double = { u ->
      val vel = velocityAt(u)
      if (!vel.isFinite()) Double.NaN else vel.magnitude()
    }

    if (uStart != uEnd) {
      for (i in 0 until subintervals) {
        val a = uStart + (span * i) / subintervals
        val b = if (i == subintervals - 1) uEnd else uStart + (span * (i + 1)) / subintervals
        val wSeg = when (val r = Quadrature.adaptiveSimpson(powerIntegrand, a, b, perAbsTol, relTol)) {
          is QuadratureResult.Succeeded -> r.value
          is QuadratureResult.Failed -> return MechanicsResult.Err(
            MechanicsFailure.NumericalFailure("Dissipative work quadrature failed: ${r.failure}"),
          )
        }
        val lSeg = when (val r = Quadrature.adaptiveSimpson(speedIntegrand, a, b, perAbsTol, relTol)) {
          is QuadratureResult.Succeeded -> r.value
          is QuadratureResult.Failed -> return MechanicsResult.Err(
            MechanicsFailure.NumericalFailure("Path length quadrature failed: ${r.failure}"),
          )
        }
        workSum.add(wSeg)
        lenSum.add(abs(lSeg))
      }
    }
    val work = workSum.total()
    val length = lenSum.total()
    if (!work.isFinite() || !length.isFinite()) {
      return MechanicsResult.Err(MechanicsFailure.NonFiniteOutput("Dissipative work or path length overflowed"))
    }
    return MechanicsResult.Ok(
      DissipativeWorkResult(
        workNonConservativeJ = work,
        totalPathLengthM = length,
        energyDissipatedJ = -work,
        method = TrajectoryWorkMethod.ADAPTIVE_SIMPSON_CURVE,
        sampleCount = null,
        subintervalsUsed = if (uStart == uEnd) 0 else subintervals,
        assumptionsNote = CURVE_DISSIPATIVE_NOTE,
        origin = SolutionOrigin.NUMERICAL_APPROXIMATION,
      ),
    )
  }

  /**
   * Computes non-conservative work along a time-ordered sampled trajectory using composite
   * trapezoidal integration of instantaneous power `P_i = F_nc(t_i, r_i, v_i) · v_i`, delegating
   * each power evaluation to [WorkEnergyEngine.instantaneousPower] (M46).
   */
  fun evaluateDissipativeWorkAlongTrajectory(
    states: List<ParticleState>,
    nonConservativeForceAt: (tS: Double, posM: Vec3, velMPerS: Vec3) -> Vec3,
  ): MechanicsResult<DissipativeWorkResult> {
    if (states.size < 2) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("At least 2 trajectory states are required"))
    }
    val workSum = NeumaierSum()
    val lenSum = NeumaierSum()
    var prevState = states[0]
    val f0 = nonConservativeForceAt(prevState.timeS, prevState.positionM, prevState.velocityMPerS)
    var prevPower = when (val r = WorkEnergyEngine.instantaneousPower(f0, prevState.velocityMPerS)) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    for (i in 1 until states.size) {
      val cur = states[i]
      val dt = cur.timeS - prevState.timeS
      if (!dt.isFinite() || dt < 0.0) {
        return MechanicsResult.Err(MechanicsFailure.InvalidInput("Trajectory timestamps must be non-decreasing (index $i)"))
      }
      val ds = (cur.positionM - prevState.positionM).magnitude()
      if (dt == 0.0 && ds > 0.0) {
        return MechanicsResult.Err(MechanicsFailure.PhysicalConstraintViolation("Position changed across zero elapsed time at index $i"))
      }
      val fCur = nonConservativeForceAt(cur.timeS, cur.positionM, cur.velocityMPerS)
      val curPower = when (val r = WorkEnergyEngine.instantaneousPower(fCur, cur.velocityMPerS)) {
        is MechanicsResult.Ok -> r.value
        is MechanicsResult.Err -> return r
      }
      workSum.add(0.5 * (prevPower + curPower) * dt)
      lenSum.add(ds)
      prevState = cur
      prevPower = curPower
    }
    val work = workSum.total()
    val length = lenSum.total()
    if (!work.isFinite() || !length.isFinite()) {
      return MechanicsResult.Err(MechanicsFailure.NonFiniteOutput("Trajectory dissipative work overflowed"))
    }
    return MechanicsResult.Ok(
      DissipativeWorkResult(
        workNonConservativeJ = work,
        totalPathLengthM = length,
        energyDissipatedJ = -work,
        method = TrajectoryWorkMethod.TRAPEZOID_POWER_SAMPLES,
        sampleCount = states.size,
        subintervalsUsed = states.size - 1,
        assumptionsNote = SAMPLED_DISSIPATIVE_NOTE,
        origin = SolutionOrigin.NUMERICAL_APPROXIMATION,
      ),
    )
  }

  // ---- M47: Work-energy theorem ----

  /**
   * Evaluates the work-energy theorem `ΔK + ΔU = W_nc` via [WorkEnergyEngine.evaluateEnergyBudget].
   * Explicitly checks `abs(workEnergyResidualJ) <= toleranceJ` instead of relying on
   * [EnergyBudgetResult.isConservedWithinTolerance] (which only checks mechanical energy drift).
   */
  fun evaluateWorkEnergyTheorem(
    initialKineticJ: Double,
    finalKineticJ: Double,
    initialPotentialJ: Double,
    finalPotentialJ: Double,
    nonConservativeWorkJ: Double = 0.0,
    toleranceJ: Double = 1e-6,
  ): MechanicsResult<WorkEnergyTheoremResult> {
    validateNonNegativeFinite(toleranceJ, "toleranceJ")?.let { return it }
    val budget = when (
      val r = WorkEnergyEngine.evaluateEnergyBudget(
        initialKineticJ = initialKineticJ,
        finalKineticJ = finalKineticJ,
        initialPotentialJ = initialPotentialJ,
        finalPotentialJ = finalPotentialJ,
        nonConservativeWorkJ = nonConservativeWorkJ,
        tolJ = toleranceJ,
      )
    ) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    return MechanicsResult.Ok(
      WorkEnergyTheoremResult(
        budget = budget,
        toleranceJ = toleranceJ,
        theoremSatisfied = abs(budget.workEnergyResidualJ) <= toleranceJ,
        mechanicalEnergyConserved = budget.isConservedWithinTolerance,
        origin = SolutionOrigin.EXACT_ANALYTICAL,
      ),
    )
  }

  // ---- M48: Conservation of mechanical energy ----

  /**
   * Simulates a conservative system via [MechanicsSimulator.simulate], quantifies mechanical-energy
   * drift, and optionally cross-checks against EF-18 [AnalyticalMechanicsEngine.integrateSeparableSymplectic] (M48).
   */
  fun evaluateMechanicalEnergyConservation(
    initialState: ParticleState,
    durationS: Double,
    outputStepS: Double,
    conservativeForceModel: (tS: Double, posM: Vec3, velMPerS: Vec3) -> Vec3,
    potentialEnergyAt: (posM: Vec3) -> Double,
    toleranceJ: Double = 1e-4,
    integrator: MechanicsIntegrator = MechanicsIntegrator.ADAPTIVE_DOPRI5,
    absTol: Double = 1e-10,
    relTol: Double = 1e-9,
    symplecticCrossCheck: SymplecticCrossCheckSpec? = null,
  ): MechanicsResult<EnergyConservationResult> {
    validateNonNegativeFinite(toleranceJ, "toleranceJ")?.let { return it }
    validateTolerances(absTol, relTol)?.let { return it }
    val sim = when (
      val r = MechanicsSimulator.simulate(
        initialState = initialState,
        durationS = durationS,
        outputStepS = outputStepS,
        forceModel = conservativeForceModel,
        potentialEnergyAt = potentialEnergyAt,
        integrator = integrator,
        absTol = absTol,
        relTol = relTol,
      )
    ) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val e0 = sim.initialEnergyJ
      ?: return MechanicsResult.Err(MechanicsFailure.NumericalFailure("Initial mechanical energy missing"))
    val eFinal = sim.finalEnergyJ
      ?: return MechanicsResult.Err(MechanicsFailure.NumericalFailure("Final mechanical energy missing"))
    val maxDrift = sim.maxAbsEnergyDriftJ
      ?: return MechanicsResult.Err(MechanicsFailure.NumericalFailure("Energy drift metric missing"))
    val symp = if (symplecticCrossCheck != null) {
      when (
        val r = AnalyticalMechanicsEngine.integrateSeparableSymplectic(
          name = symplecticCrossCheck.name,
          q0 = symplecticCrossCheck.q0,
          v0 = symplecticCrossCheck.v0,
          t0 = initialState.timeS,
          tEnd = initialState.timeS + durationS,
          stepCount = symplecticCrossCheck.stepCount,
          acceleration = symplecticCrossCheck.acceleration,
          totalEnergy = symplecticCrossCheck.totalEnergy,
          method = symplecticCrossCheck.method,
        )
      ) {
        is MechanicsResult.Ok -> r.value
        is MechanicsResult.Err -> return r
      }
    } else {
      null
    }
    return MechanicsResult.Ok(
      EnergyConservationResult(
        simulation = sim,
        symplecticComparison = symp,
        initialEnergyJ = e0,
        finalEnergyJ = eFinal,
        energyDriftJ = eFinal - e0,
        maxAbsEnergyDriftJ = maxDrift,
        relativeMaxDrift = maxDrift / max(1.0, abs(e0)),
        toleranceJ = toleranceJ,
        isConservedWithinTolerance = maxDrift <= toleranceJ,
        origin = SolutionOrigin.NUMERICAL_APPROXIMATION,
      ),
    )
  }

  // ---- M49: Power & efficiency ----

  /** Instantaneous mechanical power `P = F · v` via [WorkEnergyEngine.instantaneousPower] (M49). */
  fun evaluateInstantaneousPower(forceN: Vec3, velocityMPerS: Vec3): MechanicsResult<Double> =
    WorkEnergyEngine.instantaneousPower(forceN, velocityMPerS)

  /** Average mechanical power `P_avg = W / Δt` via [WorkEnergyEngine.averagePower] (M49). */
  fun evaluateAveragePower(workJ: Double, durationS: Double): MechanicsResult<Double> =
    WorkEnergyEngine.averagePower(workJ, durationS)

  /**
   * Mechanical efficiency `η = output / input` via [WorkEnergyEngine.efficiency].
   * Does not clamp values outside `[0, 1]`; instead classifies [EfficiencyRegime] explicitly.
   */
  fun evaluateEfficiency(usefulOutput: Double, totalInput: Double): MechanicsResult<EfficiencyResult> {
    val eta = when (val r = WorkEnergyEngine.efficiency(usefulOutput, totalInput)) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val (regime, note) = when {
      eta < 0.0 -> EfficiencyRegime.NEGATIVE_OUTPUT to
        "Negative efficiency indicates useful output opposes the reference input sign."
      eta == 0.0 -> EfficiencyRegime.ZERO_OUTPUT to "Zero useful output for positive input."
      eta < 1.0 -> EfficiencyRegime.CONVENTIONAL to null
      eta == 1.0 -> EfficiencyRegime.UNIT_IDEAL to "Ideal lossless transfer (η = 100%)."
      else -> EfficiencyRegime.OVER_UNITY to
        "Over-unity ratio (η > 100%): indicates an unaccounted external energy source, heat-pump COP-style metric, or inconsistent input boundary."
    }
    return MechanicsResult.Ok(
      EfficiencyResult(
        efficiency = eta,
        efficiencyPercent = eta * 100.0,
        regime = regime,
        note = note,
        origin = SolutionOrigin.EXACT_ANALYTICAL,
      ),
    )
  }

  // ---- M50: Linear momentum ----

  /** Single-particle linear momentum `p = m v` via [MomentumAndCom.linearMomentum] (M50). */
  fun evaluateParticleMomentum(massKg: Double, velocityMPerS: Vec3): MechanicsResult<ParticleMomentumResult> {
    val p = when (val r = MomentumAndCom.linearMomentum(massKg, velocityMPerS)) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    return MechanicsResult.Ok(
      ParticleMomentumResult(
        massKg = massKg,
        velocityMPerS = velocityMPerS,
        momentumKgMPerS = p,
        magnitudeKgMPerS = p.magnitude(),
        origin = SolutionOrigin.EXACT_ANALYTICAL,
      ),
    )
  }

  /** Multi-particle system momentum delegating to [MomentumAndCom.computeCentreOfMass] and [MomentumAndCom.linearMomentum] (M50). */
  fun evaluateSystemMomentum(system: ParticleSystem): MechanicsResult<SystemMomentumResult> {
    val com = when (val r = MomentumAndCom.computeCentreOfMass(system)) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val items = system.particles.map { state ->
      when (val r = evaluateParticleMomentum(state.massKg, state.velocityMPerS)) {
        is MechanicsResult.Ok -> r.value
        is MechanicsResult.Err -> return r
      }
    }
    return MechanicsResult.Ok(
      SystemMomentumResult(
        totalMassKg = com.totalMassKg,
        totalMomentumKgMPerS = com.totalMomentumKgMPerS,
        magnitudeKgMPerS = com.totalMomentumKgMPerS.magnitude(),
        centreOfMassVelocityMPerS = com.velocityMPerS,
        particleMomenta = items,
        origin = SolutionOrigin.EXACT_ANALYTICAL,
      ),
    )
  }

  // ---- M51: Impulse ----

  /** Constant-force impulse `J = F Δt` via [MomentumAndCom.impulseConstantForce] (M51). */
  fun evaluateConstantImpulse(forceN: Vec3, durationS: Double): MechanicsResult<ImpulseResult> {
    val j = when (val r = MomentumAndCom.impulseConstantForce(forceN, durationS)) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val fAvg = if (durationS > 0.0) {
      when (val r = MomentumAndCom.averageForce(j, durationS)) {
        is MechanicsResult.Ok -> r.value
        is MechanicsResult.Err -> return r
      }
    } else {
      null
    }
    return MechanicsResult.Ok(
      ImpulseResult(
        impulseNs = j,
        magnitudeNs = j.magnitude(),
        signedDurationS = durationS,
        averageForceN = fAvg,
        subintervalsUsed = 1,
        origin = SolutionOrigin.EXACT_ANALYTICAL,
        note = if (durationS == 0.0) "Zero duration yields zero impulse; average force is undefined." else null,
      ),
    )
  }

  /**
   * Variable-force impulse `J = ∫_{tStart}^{tEnd} F(t) dt` delegating per subinterval to
   * [MomentumAndCom.impulseVariableForce] with Neumaier-compensated component summation.
   *
   * Set [subintervals] > 1 (or use [evaluateOscillatoryImpulse]) for oscillatory force profiles
   * containing cancelling positive and negative lobes.
   */
  fun evaluateVariableImpulse(
    tStartS: Double,
    tEndS: Double,
    forceAtTime: (t: Double) -> Vec3,
    subintervals: Int = 1,
    absTol: Double = 1e-10,
    relTol: Double = 1e-9,
  ): MechanicsResult<ImpulseResult> {
    if (!tStartS.isFinite() || !tEndS.isFinite()) {
      return MechanicsResult.Err(MechanicsFailure.NonFiniteInput("Time bounds must be finite"))
    }
    if (subintervals < 1) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("subintervals must be >= 1, got $subintervals"))
    }
    validateTolerances(absTol, relTol)?.let { return it }

    val jx = NeumaierSum()
    val jy = NeumaierSum()
    val jz = NeumaierSum()
    val span = tEndS - tStartS
    val perAbsTol = absTol / subintervals
    if (tStartS != tEndS) {
      for (i in 0 until subintervals) {
        val a = tStartS + (span * i) / subintervals
        val b = if (i == subintervals - 1) tEndS else tStartS + (span * (i + 1)) / subintervals
        val seg = when (val r = MomentumAndCom.impulseVariableForce(a, b, forceAtTime, perAbsTol, relTol)) {
          is MechanicsResult.Ok -> r.value
          is MechanicsResult.Err -> return r
        }
        jx.add(seg.x)
        jy.add(seg.y)
        jz.add(seg.z)
      }
    }
    val impulse = Vec3(jx.total(), jy.total(), jz.total())
    if (!impulse.isFinite()) {
      return MechanicsResult.Err(MechanicsFailure.NonFiniteOutput("Variable impulse overflowed"))
    }
    val fAvg = if (span > 0.0) {
      when (val r = MomentumAndCom.averageForce(impulse, span)) {
        is MechanicsResult.Ok -> r.value
        is MechanicsResult.Err -> return r
      }
    } else {
      null
    }
    val note = when {
      span == 0.0 -> "Zero time span yields zero impulse; average force is undefined."
      span < 0.0 -> "Reversed time bounds preserve signed integral; average force omitted for negative duration."
      subintervals > 1 -> "Subdivided across $subintervals segments with Neumaier summation to guard against lobe cancellation."
      else -> null
    }
    return MechanicsResult.Ok(
      ImpulseResult(
        impulseNs = impulse,
        magnitudeNs = impulse.magnitude(),
        signedDurationS = span,
        averageForceN = fAvg,
        subintervalsUsed = if (span == 0.0) 0 else subintervals,
        origin = SolutionOrigin.NUMERICAL_APPROXIMATION,
        note = note,
      ),
    )
  }

  /**
   * Robust variable-force impulse helper for oscillatory profiles of known [frequencyHz].
   * Automatically subdivides the span using at least [subdivisionsPerHalfCycle] intervals per half-cycle.
   */
  fun evaluateOscillatoryImpulse(
    tStartS: Double,
    tEndS: Double,
    frequencyHz: Double,
    forceAtTime: (t: Double) -> Vec3,
    subdivisionsPerHalfCycle: Int = 4,
    absTol: Double = 1e-10,
    relTol: Double = 1e-9,
  ): MechanicsResult<ImpulseResult> {
    if (!tStartS.isFinite() || !tEndS.isFinite()) {
      return MechanicsResult.Err(MechanicsFailure.NonFiniteInput("Time bounds must be finite"))
    }
    if (!frequencyHz.isFinite() || frequencyHz <= 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("frequencyHz must be finite and > 0, got $frequencyHz"))
    }
    if (subdivisionsPerHalfCycle < 1) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("subdivisionsPerHalfCycle must be >= 1"))
    }
    val halfCycles = abs(tEndS - tStartS) * 2.0 * frequencyHz
    val countDouble = ceil(halfCycles * subdivisionsPerHalfCycle)
    if (!countDouble.isFinite() || countDouble > 10_000.0) {
      return MechanicsResult.Err(
        MechanicsFailure.InvalidInput("Required oscillatory subdivisions (${countDouble.toLong()}) exceed safety bound (10000)"),
      )
    }
    val segments = max(1, countDouble.toInt())
    return evaluateVariableImpulse(tStartS, tEndS, forceAtTime, segments, absTol, relTol)
  }

  // ---- M52: Conservation of momentum ----

  /** Evaluates linear momentum balance `p_initial + J_ext = p_final` with explicit residual check (M52). */
  fun evaluateMomentumBalance(
    initialMomentumKgMPerS: Vec3,
    finalMomentumKgMPerS: Vec3,
    externalImpulseNs: Vec3 = Vec3.ZERO,
    toleranceKgMPerS: Double = 1e-6,
  ): MechanicsResult<MomentumBalanceResult> {
    if (!initialMomentumKgMPerS.isFinite() || !finalMomentumKgMPerS.isFinite() || !externalImpulseNs.isFinite()) {
      return MechanicsResult.Err(MechanicsFailure.NonFiniteInput("Momentum and impulse vectors must be finite"))
    }
    validateNonNegativeFinite(toleranceKgMPerS, "toleranceKgMPerS")?.let { return it }
    val predicted = initialMomentumKgMPerS + externalImpulseNs
    val deltaP = finalMomentumKgMPerS - initialMomentumKgMPerS
    val residualVec = finalMomentumKgMPerS - predicted
    val residualMag = residualVec.magnitude()
    if (!residualMag.isFinite()) {
      return MechanicsResult.Err(MechanicsFailure.NonFiniteOutput("Momentum balance residual overflowed"))
    }
    return MechanicsResult.Ok(
      MomentumBalanceResult(
        initialMomentumKgMPerS = initialMomentumKgMPerS,
        finalMomentumKgMPerS = finalMomentumKgMPerS,
        externalImpulseNs = externalImpulseNs,
        predictedFinalMomentumKgMPerS = predicted,
        deltaMomentumKgMPerS = deltaP,
        residualVectorKgMPerS = residualVec,
        residualMagnitudeKgMPerS = residualMag,
        toleranceKgMPerS = toleranceKgMPerS,
        isBalancedWithinTolerance = residualMag <= toleranceKgMPerS,
        origin = SolutionOrigin.EXACT_ANALYTICAL,
      ),
    )
  }

  /** Evaluates linear momentum balance between two [ParticleSystem] snapshots (M52). */
  fun evaluateSystemMomentumBalance(
    before: ParticleSystem,
    after: ParticleSystem,
    externalImpulseNs: Vec3 = Vec3.ZERO,
    toleranceKgMPerS: Double = 1e-6,
  ): MechanicsResult<MomentumBalanceResult> {
    val p0 = when (val r = evaluateSystemMomentum(before)) {
      is MechanicsResult.Ok -> r.value.totalMomentumKgMPerS
      is MechanicsResult.Err -> return r
    }
    val p1 = when (val r = evaluateSystemMomentum(after)) {
      is MechanicsResult.Ok -> r.value.totalMomentumKgMPerS
      is MechanicsResult.Err -> return r
    }
    return evaluateMomentumBalance(p0, p1, externalImpulseNs, toleranceKgMPerS)
  }

  // ---- M53–M55: Two-body collisions ----

  /** Two-body 1D elastic collision (`e = 1`) delegating to [CollisionSolver.solve1D] (M53). */
  fun evaluateElasticCollision1D(
    m1Kg: Double,
    v1BeforeMPerS: Double,
    m2Kg: Double,
    v2BeforeMPerS: Double,
  ): MechanicsResult<CollisionLabResult> =
    evaluateCollisionOblique(
      m1Kg, Vec3(v1BeforeMPerS, 0.0, 0.0),
      m2Kg, Vec3(v2BeforeMPerS, 0.0, 0.0),
      Vec3.UNIT_X,
      restitution = 1.0,
    )

  /** Two-body 1D partially inelastic collision (`0 < e < 1`) delegating to [CollisionSolver.solve1D] (M54). */
  fun evaluatePartiallyInelasticCollision1D(
    m1Kg: Double,
    v1BeforeMPerS: Double,
    m2Kg: Double,
    v2BeforeMPerS: Double,
    restitution: Double,
  ): MechanicsResult<CollisionLabResult> {
    if (!restitution.isFinite() || restitution <= 0.0 || restitution >= 1.0) {
      return MechanicsResult.Err(
        MechanicsFailure.InvalidInput("Partially inelastic collision requires 0 < e < 1, got $restitution"),
      )
    }
    return evaluateCollisionOblique(
      m1Kg, Vec3(v1BeforeMPerS, 0.0, 0.0),
      m2Kg, Vec3(v2BeforeMPerS, 0.0, 0.0),
      Vec3.UNIT_X,
      restitution = restitution,
    )
  }

  /** Two-body 1D perfectly inelastic collision (`e = 0`, bodies coalesce) delegating to [CollisionSolver.solve1D] (M55). */
  fun evaluatePerfectlyInelasticCollision1D(
    m1Kg: Double,
    v1BeforeMPerS: Double,
    m2Kg: Double,
    v2BeforeMPerS: Double,
  ): MechanicsResult<CollisionLabResult> =
    evaluateCollisionOblique(
      m1Kg, Vec3(v1BeforeMPerS, 0.0, 0.0),
      m2Kg, Vec3(v2BeforeMPerS, 0.0, 0.0),
      Vec3.UNIT_X,
      restitution = 0.0,
    )

  /** Two-body smooth point-mass collision along [contactNormal] delegating to [CollisionSolver.solveOblique] (M53–M55). */
  fun evaluateCollisionOblique(
    m1Kg: Double,
    v1BeforeMPerS: Vec3,
    m2Kg: Double,
    v2BeforeMPerS: Vec3,
    contactNormal: Vec3,
    restitution: Double,
  ): MechanicsResult<CollisionLabResult> {
    val outcome = when (
      val r = CollisionSolver.solveOblique(m1Kg, v1BeforeMPerS, m2Kg, v2BeforeMPerS, contactNormal, restitution)
    ) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val n = contactNormal.normalizedOrNull()
      ?: return MechanicsResult.Err(MechanicsFailure.DegenerateGeometry("Contact normal must be non-zero and finite"))
    val type = when (restitution) {
      1.0 -> CollisionType.ELASTIC
      0.0 -> CollisionType.PERFECTLY_INELASTIC
      else -> CollisionType.PARTIALLY_INELASTIC
    }
    val vRelBefore = (v1BeforeMPerS - v2BeforeMPerS).dot(n)
    val vRelAfter = (outcome.v1AfterMPerS - outcome.v2AfterMPerS).dot(n)
    val fracLoss = if (outcome.kineticEnergyBeforeJ > 0.0) {
      outcome.kineticEnergyLossJ / outcome.kineticEnergyBeforeJ
    } else {
      null
    }
    return MechanicsResult.Ok(
      CollisionLabResult(
        type = type,
        outcome = outcome,
        fractionalEnergyLoss = fracLoss,
        relativeNormalSpeedBeforeMPerS = vRelBefore,
        relativeNormalSpeedAfterMPerS = vRelAfter,
        scopeNote = COLLISION_SCOPE_NOTE,
        origin = SolutionOrigin.EXACT_ANALYTICAL,
      ),
    )
  }

  // ---- M56: Two-dimensional collisions ----

  /**
   * Computes the unit contact normal in the XY plane from disk/sphere radii `(r1, r2)` and signed
   * impact parameter `b` (`|b| < r1 + r2`) relative to unit [approachDirection] (M56).
   *
   * Convention: `b = 0` is head-on along `approachDirection`; positive `b` offsets body 1 to the
   * left-hand normal `(-dir.y, dir.x, 0)` of `approachDirection`.
   */
  fun contactNormalFromImpactParameter2D(
    radius1M: Double,
    radius2M: Double,
    impactParameterM: Double,
    approachDirection: Vec3 = Vec3.UNIT_X,
  ): MechanicsResult<Vec3> {
    if (!radius1M.isFinite() || radius1M <= 0.0 || !radius2M.isFinite() || radius2M <= 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Radii must be finite and > 0"))
    }
    if (!impactParameterM.isFinite()) {
      return MechanicsResult.Err(MechanicsFailure.NonFiniteInput("impactParameterM must be finite"))
    }
    if (!approachDirection.isFinite() || abs(approachDirection.z) > 1e-12) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("approachDirection must be finite and lie in the XY plane (z = 0)"))
    }
    val dir = approachDirection.normalizedOrNull()
      ?: return MechanicsResult.Err(MechanicsFailure.DegenerateGeometry("approachDirection must be non-zero"))
    val rSum = radius1M + radius2M
    if (abs(impactParameterM) >= rSum) {
      return MechanicsResult.Err(
        MechanicsFailure.DegenerateGeometry("No collision: |impactParameter| (${abs(impactParameterM)}) >= r1 + r2 ($rSum)"),
      )
    }
    val sinAlpha = impactParameterM / rSum
    val cosAlpha = kotlin.math.sqrt((1.0 - sinAlpha * sinAlpha).coerceAtLeast(0.0))
    val perp = Vec3(-dir.y, dir.x, 0.0)
    val normal = (dir * cosAlpha + perp * sinAlpha).normalizedOrNull()
      ?: return MechanicsResult.Err(MechanicsFailure.DegenerateGeometry("Degenerate contact normal"))
    return MechanicsResult.Ok(normal)
  }

  /**
   * Two-body smooth (frictionless) 2D oblique collision in the XY plane delegating to
   * [evaluateCollisionOblique] → [CollisionSolver.solveOblique] (M56).
   */
  fun evaluateCollision2D(
    m1Kg: Double,
    v1BeforeMPerS: Vec3,
    m2Kg: Double,
    v2BeforeMPerS: Vec3,
    contactNormal: Vec3,
    restitution: Double = 1.0,
    impactParameterM: Double? = null,
    combinedRadiusM: Double? = null,
  ): MechanicsResult<Collision2DLabResult> {
    if (!v1BeforeMPerS.isFinite() || !v2BeforeMPerS.isFinite() || !contactNormal.isFinite()) {
      return MechanicsResult.Err(MechanicsFailure.NonFiniteInput("2D collision vectors must be finite"))
    }
    if (abs(v1BeforeMPerS.z) > 1e-12 || abs(v2BeforeMPerS.z) > 1e-12 || abs(contactNormal.z) > 1e-12) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("2D collision requires planar XY vectors (z = 0)"))
    }
    if (impactParameterM != null && !impactParameterM.isFinite()) {
      return MechanicsResult.Err(MechanicsFailure.NonFiniteInput("impactParameterM must be finite"))
    }
    if (combinedRadiusM != null && (!combinedRadiusM.isFinite() || combinedRadiusM <= 0.0)) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("combinedRadiusM must be finite and > 0"))
    }
    val base = when (val r = evaluateCollisionOblique(m1Kg, v1BeforeMPerS, m2Kg, v2BeforeMPerS, contactNormal, restitution)) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val n = contactNormal.normalizedOrNull()
      ?: return MechanicsResult.Err(MechanicsFailure.DegenerateGeometry("Contact normal must be non-zero"))
    val o = base.outcome
    return MechanicsResult.Ok(
      Collision2DLabResult(
        collision = base.copy(scopeNote = COLLISION_2D_SCOPE_NOTE),
        contactNormal = n,
        v1BeforeMPerS = v1BeforeMPerS,
        v2BeforeMPerS = v2BeforeMPerS,
        v1AfterMPerS = o.v1AfterMPerS,
        v2AfterMPerS = o.v2AfterMPerS,
        body1DeflectionAngleRad = signedPlanarDeflectionRad(v1BeforeMPerS, o.v1AfterMPerS),
        body2DeflectionAngleRad = signedPlanarDeflectionRad(v2BeforeMPerS, o.v2AfterMPerS),
        impactParameterM = impactParameterM,
        combinedRadiusM = combinedRadiusM,
        momentumResidualKgMPerS = o.momentumResidualKgMPerS,
        scopeNote = COLLISION_2D_SCOPE_NOTE,
        origin = SolutionOrigin.EXACT_ANALYTICAL,
      ),
    )
  }

  /** Convenience adapter resolving `contactNormal` from `(radius1M, radius2M, impactParameterM)` along relative approach direction (M56). */
  fun evaluateCollision2DFromImpactParameter(
    m1Kg: Double,
    v1BeforeMPerS: Vec3,
    radius1M: Double,
    m2Kg: Double,
    v2BeforeMPerS: Vec3,
    radius2M: Double,
    impactParameterM: Double,
    restitution: Double = 1.0,
  ): MechanicsResult<Collision2DLabResult> {
    if (!v1BeforeMPerS.isFinite() || !v2BeforeMPerS.isFinite()) {
      return MechanicsResult.Err(MechanicsFailure.NonFiniteInput("Velocities must be finite"))
    }
    if (abs(v1BeforeMPerS.z) > 1e-12 || abs(v2BeforeMPerS.z) > 1e-12) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("2D collision requires planar XY velocities (z = 0)"))
    }
    val relDir = (v1BeforeMPerS - v2BeforeMPerS).normalizedOrNull()
      ?: return MechanicsResult.Err(MechanicsFailure.DegenerateGeometry("Relative velocity is zero; impact parameter direction is undefined"))
    val n = when (val r = contactNormalFromImpactParameter2D(radius1M, radius2M, impactParameterM, relDir)) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    return evaluateCollision2D(
      m1Kg = m1Kg,
      v1BeforeMPerS = v1BeforeMPerS,
      m2Kg = m2Kg,
      v2BeforeMPerS = v2BeforeMPerS,
      contactNormal = n,
      restitution = restitution,
      impactParameterM = impactParameterM,
      combinedRadiusM = radius1M + radius2M,
    )
  }

  // ---- M57: Explosions and recoil ----

  /**
   * Two-body explosion/recoil with full momentum and kinetic-energy accounting delegating to
   * [CollisionSolver.twoBodyRecoil] (M57).
   */
  fun evaluateTwoBodyRecoil(
    m1Kg: Double,
    m2Kg: Double,
    releasedEnergyJ: Double,
    separationDirection: Vec3 = Vec3.UNIT_X,
    parentVelocityMPerS: Vec3 = Vec3.ZERO,
  ): MechanicsResult<RecoilLabResult> {
    if (!m1Kg.isFinite() || !m2Kg.isFinite() || !releasedEnergyJ.isFinite() ||
      !separationDirection.isFinite() || !parentVelocityMPerS.isFinite()
    ) {
      return MechanicsResult.Err(MechanicsFailure.NonFiniteInput("Recoil inputs must be finite"))
    }
    val outcome = when (
      val r = CollisionSolver.twoBodyRecoil(m1Kg, m2Kg, releasedEnergyJ, separationDirection, parentVelocityMPerS)
    ) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val pBefore = parentVelocityMPerS * (m1Kg + m2Kg)
    val pAfter = outcome.v1AfterMPerS * m1Kg + outcome.v2AfterMPerS * m2Kg
    val keBefore = 0.5 * (m1Kg + m2Kg) * parentVelocityMPerS.magnitudeSquared()
    val keAfter = 0.5 * m1Kg * outcome.v1AfterMPerS.magnitudeSquared() +
      0.5 * m2Kg * outcome.v2AfterMPerS.magnitudeSquared()
    if (!pAfter.isFinite() || !keAfter.isFinite()) {
      return MechanicsResult.Err(MechanicsFailure.NonFiniteOutput("Recoil output overflowed"))
    }
    return MechanicsResult.Ok(
      RecoilLabResult(
        outcome = outcome,
        m1Kg = m1Kg,
        m2Kg = m2Kg,
        parentVelocityMPerS = parentVelocityMPerS,
        momentumBeforeKgMPerS = pBefore,
        momentumAfterKgMPerS = pAfter,
        kineticEnergyBeforeJ = keBefore,
        kineticEnergyAfterJ = keAfter,
        deltaKineticEnergyJ = keAfter - keBefore,
        comSpeedRatioV1OverV2 = m2Kg / m1Kg,
        origin = SolutionOrigin.EXACT_ANALYTICAL,
      ),
    )
  }

  // ---- M58: Centre of mass ----

  /**
   * Computes discrete-system centre-of-mass position, velocity, König KE decomposition, and
   * instantaneous COM acceleration `a_cm = ΣF_ext / M`, delegating to [MomentumAndCom.computeCentreOfMass] (M58).
   */
  fun evaluateCentreOfMass(
    system: ParticleSystem,
    externalNetForceN: Vec3 = Vec3.ZERO,
  ): MechanicsResult<CentreOfMassLabResult> {
    if (!externalNetForceN.isFinite()) {
      return MechanicsResult.Err(MechanicsFailure.NonFiniteInput("externalNetForceN must be finite"))
    }
    val com = when (val r = MomentumAndCom.computeCentreOfMass(system)) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val aCom = externalNetForceN / com.totalMassKg
    if (!aCom.isFinite()) {
      return MechanicsResult.Err(MechanicsFailure.NonFiniteOutput("COM acceleration overflowed"))
    }
    return MechanicsResult.Ok(
      CentreOfMassLabResult(
        comResult = com,
        externalNetForceN = externalNetForceN,
        comAccelerationMPerS2 = aCom,
        compositeRigidBody = null,
        origin = SolutionOrigin.EXACT_ANALYTICAL,
      ),
    )
  }

  /**
   * Computes combined centre of mass and principal inertia properties for composite extended rigid
   * parts, delegating to [RigidBodyMechanics.assembleCompositeBody] and [MomentumAndCom.computeCentreOfMass] (M58).
   */
  fun evaluateCompositeBodyCentreOfMass(
    parts: List<CompositeBodyPart>,
    externalNetForceN: Vec3 = Vec3.ZERO,
  ): MechanicsResult<CentreOfMassLabResult> {
    if (!externalNetForceN.isFinite()) {
      return MechanicsResult.Err(MechanicsFailure.NonFiniteInput("externalNetForceN must be finite"))
    }
    val body = when (val r = RigidBodyMechanics.assembleCompositeBody(parts)) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val sys = ParticleSystem(
      parts.mapIndexed { idx, part ->
        ParticleState(id = part.label.ifBlank { "part_$idx" }, massKg = part.massKg, positionM = part.comPositionM, velocityMPerS = Vec3.ZERO)
      },
    )
    val com = when (val r = MomentumAndCom.computeCentreOfMass(sys)) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val aCom = externalNetForceN / body.totalMassKg
    if (!aCom.isFinite()) {
      return MechanicsResult.Err(MechanicsFailure.NonFiniteOutput("COM acceleration overflowed"))
    }
    return MechanicsResult.Ok(
      CentreOfMassLabResult(
        comResult = com,
        externalNetForceN = externalNetForceN,
        comAccelerationMPerS2 = aCom,
        compositeRigidBody = body,
        origin = SolutionOrigin.EXACT_ANALYTICAL,
      ),
    )
  }

  private fun signedPlanarDeflectionRad(before: Vec3, after: Vec3): Double? {
    val magB = kotlin.math.hypot(before.x, before.y)
    val magA = kotlin.math.hypot(after.x, after.y)
    if (magB <= 1e-12 || magA <= 1e-12) return null
    val crossZ = before.x * after.y - before.y * after.x
    val dot = before.x * after.x + before.y * after.y
    return atan2(crossZ, dot)
  }
}
