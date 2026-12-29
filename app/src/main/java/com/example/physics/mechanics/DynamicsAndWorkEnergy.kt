package com.example.physics.mechanics

import com.example.physics.math.Quadrature
import com.example.physics.math.QuadratureResult
import com.example.physics.math.Vec3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.cosh
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/** Free-body force accumulation & Newton's 1st/2nd law analysis (M21–M24). */
data class FreeBodyAnalysis(
  val massKg: Double,
  val forces: List<ForceContribution>,
  val netForceN: Vec3,
  val accelerationMPerS2: Vec3,
  val isEquilibrium: Boolean,
  val balancingForceN: Vec3,
)

/** Friction evaluation result distinguishing static hold vs kinetic slip (M25, M27–M29). */
data class FrictionEvaluation(
  val normalForceN: Double,
  val maxStaticFrictionN: Double,
  val kineticFrictionN: Double,
  val appliedTangentForceN: Double,
  val frictionForceN: Double, // Signed opposite to tendency/motion
  val isStatic: Boolean,
  val slipNetForceN: Double,
)

/** Inclined plane dynamics result (M25–M30). */
data class InclinedPlaneResult(
  val angleRad: Double,
  val normalForceN: Double,
  val weightParallelN: Double, // Down-plane (+ = down)
  val maxStaticFrictionN: Double,
  val frictionForceN: Double,  // + = up-plane
  val willSlip: Boolean,
  val accelerationDownPlaneMPerS2: Double,
  val criticalSlipAngleRad: Double,
)

/** Result for connected-body pulley systems (M26, M31–M32). */
data class ConnectedBodyResult(
  val accelerationMPerS2: Double, // Signed: + means m1 descends (Atwood) or m2 descends (table pulley)
  val tensionsN: List<Double>,
  val netDrivingForceN: Double,
  val totalInertiaKg: Double,
  val isStatic: Boolean,
)

/** Breakdown of fictitious (pseudo) forces in a rotating, accelerating frame (M33–M36). */
data class NonInertialForcesResult(
  val translationalPseudoN: Vec3,
  val coriolisForceN: Vec3,
  val centrifugalForceN: Vec3,
  val eulerForceN: Vec3,
  val totalPseudoForceN: Vec3,
)

/** Work-energy theorem & mechanical energy accounting result (M41–M49). */
data class EnergyBudgetResult(
  val initialKineticJ: Double,
  val finalKineticJ: Double,
  val deltaKineticJ: Double,
  val initialPotentialJ: Double,
  val finalPotentialJ: Double,
  val deltaPotentialJ: Double,
  val nonConservativeWorkJ: Double,
  val totalInitialEnergyJ: Double,
  val totalFinalEnergyJ: Double,
  val mechanicalEnergyDriftJ: Double,
  val workEnergyResidualJ: Double,
  val isConservedWithinTolerance: Boolean,
)

/**
 * Newtonian dynamics, friction, inclined planes, connected bodies, non-inertial frames, drag
 * forces, and work/energy/power (M21–M49).
 */
object NewtonianDynamics {
  /** Accumulates all named forces acting on a body and evaluates `a = ΣF / m` (M21–M24). */
  fun analyzeFreeBody(
    massKg: Double,
    forces: List<ForceContribution>,
    equilibriumTolN: Double = 1e-9,
  ): MechanicsResult<FreeBodyAnalysis> {
    if (!massKg.isFinite() || massKg <= 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("massKg must be > 0"))
    }
    if (!equilibriumTolN.isFinite() || equilibriumTolN < 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("equilibriumTolN must be >= 0"))
    }
    var net = Vec3.ZERO
    for (f in forces) {
      if (!f.vectorN.isFinite()) {
        return MechanicsResult.Err(MechanicsFailure.NonFiniteInput("Non-finite force '${f.label}'"))
      }
      net += f.vectorN
    }
    val acc = net / massKg
    if (!acc.isFinite()) {
      return MechanicsResult.Err(MechanicsFailure.NonFiniteOutput("Acceleration overflowed"))
    }
    return MechanicsResult.Ok(
      FreeBodyAnalysis(
        massKg = massKg,
        forces = forces.toList(),
        netForceN = net,
        accelerationMPerS2 = acc,
        isEquilibrium = net.magnitude() <= equilibriumTolN,
        balancingForceN = -net,
      ),
    )
  }

  /** Newton's third law action-reaction pair `F_{B on A} = -F_{A on B}` (M23). */
  fun actionReactionPair(forceAonBN: Vec3): MechanicsResult<Pair<Vec3, Vec3>> {
    if (!forceAonBN.isFinite()) {
      return MechanicsResult.Err(MechanicsFailure.NonFiniteInput("forceAonBN must be finite"))
    }
    return MechanicsResult.Ok(Pair(forceAonBN, -forceAonBN))
  }

  /**
   * Evaluates static or kinetic Coulomb friction (M27–M28).
   *
   * Convention: [appliedTangentForceN] is the signed external tangential force; [velocityTangentMPerS]
   * is the current signed sliding velocity (if `|v| > speedTol`, kinetic friction opposes motion).
   */
  fun evaluateFriction(
    normalForceN: Double,
    muStatic: Double,
    muKinetic: Double,
    appliedTangentForceN: Double,
    velocityTangentMPerS: Double = 0.0,
    speedTolMPerS: Double = 1e-12,
  ): MechanicsResult<FrictionEvaluation> {
    if (!normalForceN.isFinite() || normalForceN < 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("normalForceN must be >= 0"))
    }
    if (!muStatic.isFinite() || muStatic < 0.0 || !muKinetic.isFinite() || muKinetic < 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Friction coefficients must be >= 0"))
    }
    if (muKinetic > muStatic) {
      return MechanicsResult.Err(
        MechanicsFailure.PhysicalConstraintViolation("Kinetic friction coefficient ($muKinetic) must not exceed static ($muStatic)"),
      )
    }
    if (!appliedTangentForceN.isFinite() || !velocityTangentMPerS.isFinite()) {
      return MechanicsResult.Err(MechanicsFailure.NonFiniteInput("Tangential force and velocity must be finite"))
    }
    val fMaxS = muStatic * normalForceN
    val fK = muKinetic * normalForceN

    return if (abs(velocityTangentMPerS) > speedTolMPerS) {
      val fFric = if (velocityTangentMPerS > 0.0) -fK else fK
      MechanicsResult.Ok(
        FrictionEvaluation(normalForceN, fMaxS, fK, appliedTangentForceN, fFric, false, appliedTangentForceN + fFric),
      )
    } else if (abs(appliedTangentForceN) <= fMaxS) {
      MechanicsResult.Ok(
        FrictionEvaluation(normalForceN, fMaxS, fK, appliedTangentForceN, -appliedTangentForceN, true, 0.0),
      )
    } else {
      val fFric = if (appliedTangentForceN > 0.0) -fK else fK
      MechanicsResult.Ok(
        FrictionEvaluation(normalForceN, fMaxS, fK, appliedTangentForceN, fFric, false, appliedTangentForceN + fFric),
      )
    }
  }

  /** Rolling resistance force `F_rr = C_rr * N` opposing motion (M29). */
  fun rollingResistanceForce(normalForceN: Double, rollingCoeff: Double): MechanicsResult<Double> {
    if (!normalForceN.isFinite() || normalForceN < 0.0 || !rollingCoeff.isFinite() || rollingCoeff < 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("normalForceN and rollingCoeff must be finite and >= 0"))
    }
    return MechanicsResult.Ok(rollingCoeff * normalForceN)
  }

  /** Inclined plane equilibrium and sliding dynamics with optional external force along plane (+ = down-plane, M30). */
  fun inclinedPlane(
    massKg: Double,
    angleRad: Double,
    muStatic: Double = 0.0,
    muKinetic: Double = 0.0,
    appliedDownPlaneForceN: Double = 0.0,
    velocityDownPlaneMPerS: Double = 0.0,
    gravityMPerS2: Double = MechanicsUnits.DEFAULT_GRAVITY_M_S2,
  ): MechanicsResult<InclinedPlaneResult> {
    if (!massKg.isFinite() || massKg <= 0.0 || !gravityMPerS2.isFinite() || gravityMPerS2 <= 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("massKg and gravityMPerS2 must be > 0"))
    }
    if (!angleRad.isFinite() || angleRad !in 0.0..(0.5 * PI)) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("angleRad must be in [0, π/2]"))
    }
    val w = massKg * gravityMPerS2
    val normal = w * cos(angleRad)
    val wPar = w * sin(angleRad)
    val fric = when (
      val r = evaluateFriction(normal, muStatic, muKinetic, wPar + appliedDownPlaneForceN, velocityDownPlaneMPerS)
    ) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    return MechanicsResult.Ok(
      InclinedPlaneResult(
        angleRad = angleRad,
        normalForceN = normal,
        weightParallelN = wPar,
        maxStaticFrictionN = fric.maxStaticFrictionN,
        frictionForceN = fric.frictionForceN,
        willSlip = !fric.isStatic,
        accelerationDownPlaneMPerS2 = fric.slipNetForceN / massKg,
        criticalSlipAngleRad = kotlin.math.atan(muStatic),
      ),
    )
  }

  /**
   * Ideal Atwood machine with massless frictionless pulley (M26, M31–M32).
   * Positive acceleration means `m1` descends and `m2` ascends.
   */
  fun atwoodMachine(
    m1Kg: Double,
    m2Kg: Double,
    gravityMPerS2: Double = MechanicsUnits.DEFAULT_GRAVITY_M_S2,
  ): MechanicsResult<ConnectedBodyResult> {
    if (!m1Kg.isFinite() || m1Kg <= 0.0 || !m2Kg.isFinite() || m2Kg <= 0.0 || !gravityMPerS2.isFinite() || gravityMPerS2 <= 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Masses and gravity must be > 0"))
    }
    val mTot = m1Kg + m2Kg
    val drive = (m1Kg - m2Kg) * gravityMPerS2
    val a = drive / mTot
    val t = (2.0 * m1Kg * m2Kg * gravityMPerS2) / mTot
    return MechanicsResult.Ok(ConnectedBodyResult(a, listOf(t), drive, mTot, a == 0.0))
  }

  /**
   * Half-Atwood / table-pulley system: horizontal block `mTable` with friction connected over an
   * ideal pulley to hanging mass `mHanging` (M26, M30–M32).
   */
  fun tablePulleySystem(
    mTableKg: Double,
    mHangingKg: Double,
    muStatic: Double = 0.0,
    muKinetic: Double = 0.0,
    gravityMPerS2: Double = MechanicsUnits.DEFAULT_GRAVITY_M_S2,
  ): MechanicsResult<ConnectedBodyResult> {
    if (!mTableKg.isFinite() || mTableKg <= 0.0 || !mHangingKg.isFinite() || mHangingKg <= 0.0 || !gravityMPerS2.isFinite() || gravityMPerS2 <= 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Masses and gravity must be > 0"))
    }
    val fric = when (
      val r = evaluateFriction(mTableKg * gravityMPerS2, muStatic, muKinetic, mHangingKg * gravityMPerS2, 0.0)
    ) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val mTot = mTableKg + mHangingKg
    return if (fric.isStatic) {
      MechanicsResult.Ok(ConnectedBodyResult(0.0, listOf(mHangingKg * gravityMPerS2), 0.0, mTot, true))
    } else {
      val a = fric.slipNetForceN / mTot
      val t = mHangingKg * (gravityMPerS2 - a)
      MechanicsResult.Ok(ConnectedBodyResult(a, listOf(t), fric.slipNetForceN, mTot, false))
    }
  }

  /**
   * Centripetal force magnitude `F_c = m v² / r` (M33).
   */
  fun centripetalForceN(massKg: Double, speedMPerS: Double, radiusM: Double): MechanicsResult<Double> {
    if (!massKg.isFinite() || massKg <= 0.0 || !speedMPerS.isFinite() || !radiusM.isFinite() || radiusM <= 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("massKg and radiusM must be > 0, speed finite"))
    }
    return MechanicsResult.Ok(massKg * (speedMPerS / radiusM) * speedMPerS)
  }

  /**
   * Evaluates all pseudo (fictitious) forces on a mass in a non-inertial reference frame (M34–M36):
   * - Translational: `-m a_frame`
   * - Coriolis: `-2 m (ω × v')`
   * - Centrifugal: `-m (ω × (ω × r'))`
   * - Euler: `-m (α × r')`
   */
  fun nonInertialPseudoForces(
    massKg: Double,
    posInFrameM: Vec3,
    velInFrameMPerS: Vec3,
    frameAccelMPerS2: Vec3 = Vec3.ZERO,
    omegaRadPerS: Vec3 = Vec3.ZERO,
    alphaRadPerS2: Vec3 = Vec3.ZERO,
  ): MechanicsResult<NonInertialForcesResult> {
    if (!massKg.isFinite() || massKg <= 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("massKg must be > 0"))
    }
    if (!posInFrameM.isFinite() || !velInFrameMPerS.isFinite() || !frameAccelMPerS2.isFinite() ||
      !omegaRadPerS.isFinite() || !alphaRadPerS2.isFinite()
    ) {
      return MechanicsResult.Err(MechanicsFailure.NonFiniteInput("Non-inertial frame vectors must be finite"))
    }
    val fTrans = frameAccelMPerS2 * (-massKg)
    val fCor = omegaRadPerS.cross(velInFrameMPerS) * (-2.0 * massKg)
    val fCent = omegaRadPerS.cross(omegaRadPerS.cross(posInFrameM)) * (-massKg)
    val fEuler = alphaRadPerS2.cross(posInFrameM) * (-massKg)
    return MechanicsResult.Ok(
      NonInertialForcesResult(fTrans, fCor, fCent, fEuler, fTrans + fCor + fCent + fEuler),
    )
  }

  /** Terminal speed under linear drag `F_d = -b v`: `v_t = m g / b` (M38–M39). */
  fun terminalSpeedLinearDrag(
    massKg: Double,
    linearCoeffNsPerM: Double,
    gravityMPerS2: Double = MechanicsUnits.DEFAULT_GRAVITY_M_S2,
  ): MechanicsResult<Double> {
    if (!massKg.isFinite() || massKg <= 0.0 || !linearCoeffNsPerM.isFinite() || linearCoeffNsPerM <= 0.0 || !gravityMPerS2.isFinite() || gravityMPerS2 <= 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("massKg, linearCoeffNsPerM, and gravity must be > 0"))
    }
    return MechanicsResult.Ok((massKg * gravityMPerS2) / linearCoeffNsPerM)
  }

  /** Terminal speed under quadratic drag `F_d = -k |v| v`: `v_t = √(m g / k)` (M38–M39). */
  fun terminalSpeedQuadraticDrag(
    massKg: Double,
    quadraticCoeffKgPerM: Double,
    gravityMPerS2: Double = MechanicsUnits.DEFAULT_GRAVITY_M_S2,
  ): MechanicsResult<Double> {
    if (!massKg.isFinite() || massKg <= 0.0 || !quadraticCoeffKgPerM.isFinite() || quadraticCoeffKgPerM <= 0.0 || !gravityMPerS2.isFinite() || gravityMPerS2 <= 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("massKg, quadraticCoeffKgPerM, and gravity must be > 0"))
    }
    return MechanicsResult.Ok(sqrt((massKg * gravityMPerS2) / quadraticCoeffKgPerM))
  }

  /** Exact downward velocity and drop distance from rest under linear drag (M38–M40). */
  fun verticalDropLinearDragFromRest(
    massKg: Double,
    linearCoeffNsPerM: Double,
    timeS: Double,
    gravityMPerS2: Double = MechanicsUnits.DEFAULT_GRAVITY_M_S2,
  ): MechanicsResult<Pair<Double, Double>> {
    val vt = when (val r = terminalSpeedLinearDrag(massKg, linearCoeffNsPerM, gravityMPerS2)) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    if (!timeS.isFinite() || timeS < 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("timeS must be >= 0"))
    }
    val tau = massKg / linearCoeffNsPerM
    val expTerm = exp(-timeS / tau)
    val vDown = vt * (1.0 - expTerm)
    val yDown = vt * (timeS - tau * (1.0 - expTerm))
    return MechanicsResult.Ok(Pair(vDown, yDown))
  }

  /** Exact downward velocity and drop distance from rest under quadratic drag (M38–M40). */
  fun verticalDropQuadraticDragFromRest(
    massKg: Double,
    quadraticCoeffKgPerM: Double,
    timeS: Double,
    gravityMPerS2: Double = MechanicsUnits.DEFAULT_GRAVITY_M_S2,
  ): MechanicsResult<Pair<Double, Double>> {
    val vt = when (val r = terminalSpeedQuadraticDrag(massKg, quadraticCoeffKgPerM, gravityMPerS2)) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    if (!timeS.isFinite() || timeS < 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("timeS must be >= 0"))
    }
    val arg = (gravityMPerS2 * timeS) / vt
    val vDown = vt * tanh(arg)
    // Numerically stable ln(cosh(arg)) for large arg avoids overflow
    val lnCosh = if (arg > 20.0) arg - ln(2.0) + ln(1.0 + exp(-2.0 * arg)) else ln(cosh(arg))
    val yDown = (vt * vt / gravityMPerS2) * lnCosh
    return MechanicsResult.Ok(Pair(vDown, yDown))
  }
}

/** Work, energy, conservative-force diagnostics, power, and efficiency (M41–M49). */
object WorkEnergyEngine {
  /** Constant-force work `W = F · Δr` (J, M41). */
  fun workConstantForce(forceN: Vec3, displacementM: Vec3): MechanicsResult<Double> {
    if (!forceN.isFinite() || !displacementM.isFinite()) {
      return MechanicsResult.Err(MechanicsFailure.NonFiniteInput("forceN and displacementM must be finite"))
    }
    return MechanicsResult.Ok(forceN.dot(displacementM))
  }

  /** 1D variable-force work `W = ∫_{x1}^{x2} F(x) dx` (J, M42) via adaptive Simpson quadrature. */
  fun workVariableForce1D(
    xStartM: Double,
    xEndM: Double,
    forceAtX: (xM: Double) -> Double,
    absTol: Double = 1e-10,
    relTol: Double = 1e-9,
  ): MechanicsResult<Double> {
    return when (val r = Quadrature.adaptiveSimpson(forceAtX, xStartM, xEndM, absTol, relTol)) {
      is QuadratureResult.Succeeded -> MechanicsResult.Ok(r.value)
      is QuadratureResult.Failed -> MechanicsResult.Err(MechanicsFailure.NumericalFailure("Work integral failed: ${r.failure}"))
    }
  }

  /** 3D line-integral work `W = ∫ F(r(u)) · r'(u) du` (J, M42). */
  fun workLineIntegral3D(
    uStart: Double,
    uEnd: Double,
    positionAt: (u: Double) -> Vec3,
    velocityAt: (u: Double) -> Vec3,
    forceAt: (posM: Vec3) -> Vec3,
    absTol: Double = 1e-9,
    relTol: Double = 1e-8,
  ): MechanicsResult<Double> {
    val integrand: (Double) -> Double = { u -> forceAt(positionAt(u)).dot(velocityAt(u)) }
    return when (val r = Quadrature.adaptiveSimpson(integrand, uStart, uEnd, absTol, relTol)) {
      is QuadratureResult.Succeeded -> MechanicsResult.Ok(r.value)
      is QuadratureResult.Failed -> MechanicsResult.Err(MechanicsFailure.NumericalFailure("3D line work failed: ${r.failure}"))
    }
  }

  /** Kinetic energy `K = ½ m |v|²` (J, M43). */
  fun kineticEnergy(massKg: Double, velocityMPerS: Vec3): MechanicsResult<Double> {
    if (!massKg.isFinite() || massKg <= 0.0 || !velocityMPerS.isFinite()) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("massKg must be > 0 and velocity finite"))
    }
    val v = velocityMPerS.magnitude()
    return MechanicsResult.Ok(0.5 * massKg * v * v)
  }

  /** Uniform gravitational potential energy `U_g = m g h` (J, M44). */
  fun gravitationalPotentialUniform(
    massKg: Double,
    heightM: Double,
    gravityMPerS2: Double = MechanicsUnits.DEFAULT_GRAVITY_M_S2,
  ): MechanicsResult<Double> {
    if (!massKg.isFinite() || massKg < 0.0 || !heightM.isFinite() || !gravityMPerS2.isFinite() || gravityMPerS2 <= 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Invalid gravitational potential inputs"))
    }
    return MechanicsResult.Ok(massKg * gravityMPerS2 * heightM)
  }

  /** Hookean spring potential energy `U_s = ½ k x²` (J, M44). */
  fun springPotentialEnergy(springConstantNPerM: Double, displacementM: Double): MechanicsResult<Double> {
    if (!springConstantNPerM.isFinite() || springConstantNPerM < 0.0 || !displacementM.isFinite()) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("k must be >= 0 and displacement finite"))
    }
    return MechanicsResult.Ok(0.5 * springConstantNPerM * displacementM * displacementM)
  }

  /** Finite-difference 2D curl diagnostic `∂Fy/∂x - ∂Fx/∂y` testing local conservativeness (M45–M46). */
  fun isConservative2D(
    fx: (x: Double, y: Double) -> Double,
    fy: (x: Double, y: Double) -> Double,
    xM: Double,
    yM: Double,
    stepM: Double = 1e-5,
    curlTol: Double = 1e-6,
  ): MechanicsResult<Pair<Boolean, Double>> {
    if (!xM.isFinite() || !yM.isFinite() || !stepM.isFinite() || stepM <= 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Point and step must be finite, step > 0"))
    }
    val dFyDx = (fy(xM + stepM, yM) - fy(xM - stepM, yM)) / (2.0 * stepM)
    val dFxDy = (fx(xM, yM + stepM) - fx(xM, yM - stepM)) / (2.0 * stepM)
    val curlZ = dFyDx - dFxDy
    if (!curlZ.isFinite()) {
      return MechanicsResult.Err(MechanicsFailure.NonFiniteOutput("Curl evaluation produced non-finite value"))
    }
    return MechanicsResult.Ok(Pair(abs(curlZ) <= curlTol, curlZ))
  }

  /** Audits the work-energy theorem `ΔK + ΔU = W_nc` and energy conservation (M47–M48). */
  fun evaluateEnergyBudget(
    initialKineticJ: Double,
    finalKineticJ: Double,
    initialPotentialJ: Double,
    finalPotentialJ: Double,
    nonConservativeWorkJ: Double = 0.0,
    tolJ: Double = 1e-6,
  ): MechanicsResult<EnergyBudgetResult> {
    if (!initialKineticJ.isFinite() || !finalKineticJ.isFinite() ||
      !initialPotentialJ.isFinite() || !finalPotentialJ.isFinite() || !nonConservativeWorkJ.isFinite()
    ) {
      return MechanicsResult.Err(MechanicsFailure.NonFiniteInput("Energy values must be finite"))
    }
    val dK = finalKineticJ - initialKineticJ
    val dU = finalPotentialJ - initialPotentialJ
    val e0 = initialKineticJ + initialPotentialJ
    val e1 = finalKineticJ + finalPotentialJ
    val drift = e1 - e0
    val residual = (dK + dU) - nonConservativeWorkJ
    return MechanicsResult.Ok(
      EnergyBudgetResult(
        initialKineticJ = initialKineticJ,
        finalKineticJ = finalKineticJ,
        deltaKineticJ = dK,
        initialPotentialJ = initialPotentialJ,
        finalPotentialJ = finalPotentialJ,
        deltaPotentialJ = dU,
        nonConservativeWorkJ = nonConservativeWorkJ,
        totalInitialEnergyJ = e0,
        totalFinalEnergyJ = e1,
        mechanicalEnergyDriftJ = drift,
        workEnergyResidualJ = residual,
        isConservedWithinTolerance = abs(drift) <= tolJ,
      ),
    )
  }

  /** Instantaneous mechanical power `P = F · v` (W, M49). */
  fun instantaneousPower(forceN: Vec3, velocityMPerS: Vec3): MechanicsResult<Double> {
    if (!forceN.isFinite() || !velocityMPerS.isFinite()) {
      return MechanicsResult.Err(MechanicsFailure.NonFiniteInput("forceN and velocityMPerS must be finite"))
    }
    return MechanicsResult.Ok(forceN.dot(velocityMPerS))
  }

  /** Average power `P_avg = W / Δt` (W, M49). */
  fun averagePower(workJ: Double, durationS: Double): MechanicsResult<Double> {
    if (!workJ.isFinite() || !durationS.isFinite() || durationS <= 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("workJ finite and durationS > 0 required"))
    }
    return MechanicsResult.Ok(workJ / durationS)
  }

  /** Mechanical efficiency `η = output / input` (dimensionless, validates `input > 0`). */
  fun efficiency(usefulOutput: Double, totalInput: Double): MechanicsResult<Double> {
    if (!usefulOutput.isFinite() || !totalInput.isFinite() || totalInput <= 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("totalInput must be finite and > 0"))
    }
    return MechanicsResult.Ok(usefulOutput / totalInput)
  }
}
