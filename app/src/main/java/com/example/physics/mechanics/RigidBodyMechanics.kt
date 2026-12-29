package com.example.physics.mechanics

import com.example.physics.foundations.InertiaTensor
import com.example.physics.foundations.Quaternion
import com.example.physics.math.AdaptiveOdeConfig
import com.example.physics.math.AdaptiveOdeSolver
import com.example.physics.math.AnalysisResult
import com.example.physics.math.DenseMatrix
import com.example.physics.math.LinearAlgebraResult
import com.example.physics.math.MathTolerances
import com.example.physics.math.OdeSystem
import com.example.physics.math.Vec3
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Full 3D rigid-body kinematic state in coherent SI units (M59–M61, M65–M67, M92).
 *
 * Orientation convention:
 * - [orientation] is a unit [Quaternion] performing an **active** body→world rotation:
 *   `v_world = orientation.rotate(v_body)` and `v_body = orientation.conjugate().rotate(v_world)`.
 * - Right-handed Cartesian coordinates in both body and world frames.
 * - [omegaBodyRadPerS] is expressed in the **body-fixed frame** (matching body-frame `I_body`).
 */
data class RigidBodyState(
  val timeS: Double = 0.0,
  val comPositionM: Vec3 = Vec3.ZERO,
  val comVelocityMPerS: Vec3 = Vec3.ZERO,
  val orientation: Quaternion = Quaternion.IDENTITY,
  val omegaBodyRadPerS: Vec3 = Vec3.ZERO,
) {
  init {
    MathTolerances.requireFinite(timeS, "timeS")
    require(comPositionM.isFinite() && comVelocityMPerS.isFinite() && omegaBodyRadPerS.isFinite()) {
      "RigidBodyState vectors must be finite"
    }
    require(orientation.norm > 0.0 && orientation.norm.isFinite()) { "Invalid orientation quaternion" }
  }

  private val unitQ: Quaternion get() = orientation.normalized()

  fun bodyToWorld(vectorBody: Vec3): Vec3 = unitQ.rotate(vectorBody)
  fun worldToBody(vectorWorld: Vec3): Vec3 = unitQ.conjugate().rotate(vectorWorld)

  /** World-frame angular velocity `ω_world = R(q) ω_body`. */
  val omegaWorldRadPerS: Vec3 get() = bodyToWorld(omegaBodyRadPerS)

  /** Body-frame inertia tensor transformed into the world frame: `I_world = R I_body Rᵀ`. */
  fun worldInertia(inertiaBody: InertiaTensor): InertiaTensor = inertiaBody.rotate(unitQ)

  /** Angular momentum in world frame: `L_world = R (I_body ω_body)`. */
  fun angularMomentumWorld(inertiaBody: InertiaTensor): Vec3 =
    bodyToWorld(inertiaBody.angularMomentum(omegaBodyRadPerS))

  /** Rotational kinetic energy `T_rot = ½ ω_body · (I_body ω_body)` (frame invariant). */
  fun rotationalKineticEnergyJ(inertiaBody: InertiaTensor): Double =
    inertiaBody.rotationalKineticEnergyJ(omegaBodyRadPerS)

  /** Quaternion time derivative `q̇ = ½ q ⊗ (0, ω_body)`. */
  fun orientationDerivative(): Quaternion {
    val q = unitQ
    val w = Quaternion(0.0, omegaBodyRadPerS.x, omegaBodyRadPerS.y, omegaBodyRadPerS.z)
    val prod = q * w
    return Quaternion(0.5 * prod.w, 0.5 * prod.x, 0.5 * prod.y, 0.5 * prod.z)
  }
}

/** Component of a composite rigid body with local CM inertia tensor (M63, M72). */
data class CompositeBodyPart(
  val label: String,
  val massKg: Double,
  val comPositionM: Vec3,
  val inertiaAboutPartComKgM2: InertiaTensor,
) {
  init {
    MathTolerances.requirePositive(massKg, "massKg")
    require(comPositionM.isFinite()) { "comPositionM must be finite" }
  }
}

/** Assembled composite rigid-body mass properties about its combined centre of mass. */
data class CompositeRigidBody(
  val totalMassKg: Double,
  val comPositionM: Vec3,
  val inertiaAboutCom: InertiaTensor,
  val principalMomentsKgM2: Vec3,
  val principalAxes: DenseMatrix,
)

/** Result of a 3D Euler rigid-body rotational simulation with conservation diagnostics (M66, M92). */
data class RigidBodyRotationTrajectory(
  val states: List<RigidBodyState>,
  val initialAngularMomentumWorld: Vec3,
  val maxAngularMomentumDrift: Double,
  val initialRotationalEnergyJ: Double,
  val maxRotationalEnergyDriftJ: Double,
  val maxQuaternionNormError: Double,
  val origin: SolutionOrigin = SolutionOrigin.NUMERICAL_APPROXIMATION,
)

/** Axisymmetric rigid-body precession / nutation summary (M74–M75). */
data class SteadyPrecessionResult(
  val spinMomentKgM2: Double,
  val transverseMomentKgM2: Double,
  val spinRateRadPerS: Double,
  val torqueMagnitudeNm: Double,
  val precessionRateRadPerS: Double,
  val bodyFramePrecessionRateRadPerS: Double?, // Non-null for torque-free symmetric body
  val validityNote: String,
)

/** Result of a heavy symmetric top trajectory in Euler angles `(φ, θ, ψ)` (M74–M75). */
data class SymmetricTopSample(
  val timeS: Double,
  val precessionPhiRad: Double,
  val nutationThetaRad: Double,
  val spinPsiRad: Double,
  val phiDotRadPerS: Double,
  val thetaDotRadPerS: Double,
  val energyJ: Double,
)

/** Trajectory and conservation checks for a heavy symmetric top with precession & nutation (M74–M75). */
data class SymmetricTopTrajectory(
  val samples: List<SymmetricTopSample>,
  val minThetaRad: Double,
  val maxThetaRad: Double,
  val totalPrecessionDeltaPhiRad: Double,
  val maxEnergyDriftJ: Double,
  val conservedPPhi: Double,
  val conservedPPsi: Double,
  val origin: SolutionOrigin = SolutionOrigin.NUMERICAL_APPROXIMATION,
)

/** Transition analysis for a round object launched with sliding velocity on a rough horizontal surface (M69–M70). */
data class RollingSlipTransitionResult(
  val shapeFactorC: Double,
  val initialLinearSpeedMPerS: Double,
  val initialAngularSpeedRadPerS: Double,
  val initialSlipSpeedMPerS: Double,
  val transitionTimeS: Double,
  val pureRollingLinearSpeedMPerS: Double,
  val pureRollingAngularSpeedRadPerS: Double,
  val distanceDuringSlipM: Double,
  val frictionWorkLostJ: Double,
  val initialKineticEnergyJ: Double,
  val finalKineticEnergyJ: Double,
)

/** Static 3D equilibrium diagnostic (M71). */
data class StaticEquilibrium3DResult(
  val netForceN: Vec3,
  val netTorqueAboutPivotNm: Vec3,
  val isTranslationalEquilibrium: Boolean,
  val isRotationalEquilibrium: Boolean,
  val isStaticEquilibrium: Boolean,
)

/** Reaction forces for a simply supported beam (supports at `x = 0` and `x = lengthM`, M71). */
data class SimpleBeamReactions(
  val leftReactionN: Double,
  val rightReactionN: Double,
  val forceBalanceResidualN: Double,
  val momentBalanceResidualNm: Double,
)

/**
 * Rigid-body mechanics, composite inertia assembly, theorems, Euler rotation integration,
 * gyroscopic precession/nutation, rolling with slipping, and static rotational equilibrium
 * (M59–M75, M92).
 *
 * Reuses [InertiaTensor], [Quaternion], [RotationalMechanics], and [AdaptiveOdeSolver].
 */
object RigidBodyMechanics {
  /** Radius of gyration `k = √(I / M)` (m, M64). */
  fun radiusOfGyration(momentKgM2: Double, massKg: Double): MechanicsResult<Double> {
    if (!momentKgM2.isFinite() || momentKgM2 < 0.0 || !massKg.isFinite() || massKg <= 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("momentKgM2 >= 0 and massKg > 0 required"))
    }
    return MechanicsResult.Ok(sqrt(momentKgM2 / massKg))
  }

  /** Parallel-axis theorem (Steiner) delegating directly to [InertiaTensor.parallelAxisShift] (M72). */
  fun parallelAxisTheorem(
    inertiaAboutCom: InertiaTensor,
    massKg: Double,
    offsetFromComM: Vec3,
  ): MechanicsResult<InertiaTensor> {
    if (!massKg.isFinite() || massKg < 0.0 || !offsetFromComM.isFinite()) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("massKg >= 0 and finite offset required"))
    }
    return MechanicsResult.Ok(inertiaAboutCom.parallelAxisShift(massKg, offsetFromComM))
  }

  /**
   * Perpendicular-axis theorem for a **planar lamina** lying in the `x-y` plane: `I_z = I_x + I_y` (M73).
   */
  fun perpendicularAxisTheoremLamina(ixKgM2: Double, iyKgM2: Double): MechanicsResult<Double> {
    if (!ixKgM2.isFinite() || ixKgM2 < 0.0 || !iyKgM2.isFinite() || iyKgM2 < 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Planar moments ix and iy must be finite and >= 0"))
    }
    return MechanicsResult.Ok(ixKgM2 + iyKgM2)
  }

  /** Assembles a composite rigid body about its combined centre of mass using parallel-axis shifts (M63, M72). */
  fun assembleCompositeBody(parts: List<CompositeBodyPart>): MechanicsResult<CompositeRigidBody> {
    if (parts.isEmpty()) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Composite body requires at least one part"))
    }
    val totalMass = parts.sumOf { it.massKg }
    if (!totalMass.isFinite() || totalMass <= 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Total mass must be finite and > 0"))
    }
    var rCom = Vec3.ZERO
    for (p in parts) rCom += p.comPositionM * p.massKg
    rCom /= totalMass

    var matSum = (DenseMatrix.zeros(3, 3) as LinearAlgebraResult.Ok).value
    for (p in parts) {
      val shifted = p.inertiaAboutPartComKgM2.parallelAxisShift(p.massKg, p.comPositionM - rCom)
      matSum = (matSum.add(shifted.matrix) as LinearAlgebraResult.Ok).value
    }
    val inertia = InertiaTensor.fromMatrix(matSum)
    val principal = inertia.principalMomentsAndAxes()
    return MechanicsResult.Ok(
      CompositeRigidBody(totalMass, rCom, inertia, principal.momentsKgM2, principal.principalAxes),
    )
  }

  /**
   * Integrates 3D rigid-body rotational motion in body frame using [AdaptiveOdeSolver]:
   * - `q̇ = ½ q ⊗ (0, ω_body)`
   * - `I_body ω̇ = τ_body(t, q, ω_body) - ω_body × (I_body ω_body)`
   *
   * Re-normalizes the quaternion after every sampled step and reports world-frame angular-momentum
   * drift and rotational-energy drift (M66, M92).
   */
  fun simulateRotation(
    initialState: RigidBodyState,
    inertiaBody: InertiaTensor,
    durationS: Double,
    outputStepS: Double,
    torqueBodyNm: (timeS: Double, orientation: Quaternion, omegaBody: Vec3) -> Vec3 = { _, _, _ -> Vec3.ZERO },
    absTol: Double = 1e-11,
    relTol: Double = 1e-10,
  ): MechanicsResult<RigidBodyRotationTrajectory> {
    if (!durationS.isFinite() || durationS <= 0.0 || !outputStepS.isFinite() || outputStepS <= 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("durationS and outputStepS must be > 0"))
    }

    val sys = OdeSystem { t, y, out ->
      val q = Quaternion(y[0], y[1], y[2], y[3]).normalized()
      val w = Vec3(y[4], y[5], y[6])
      val tau = torqueBodyNm(t, q, w)
      val alpha = when (val r = RotationalMechanics.eulerAngularAcceleration(inertiaBody, w, tau)) {
        is MechanicsResult.Ok -> r.value
        is MechanicsResult.Err -> throw IllegalStateException("Euler acceleration failed: ${r.failure}")
      }
      val qDot = q * Quaternion(0.0, w.x, w.y, w.z)
      out[0] = 0.5 * qDot.w
      out[1] = 0.5 * qDot.x
      out[2] = 0.5 * qDot.y
      out[3] = 0.5 * qDot.z
      out[4] = alpha.x
      out[5] = alpha.y
      out[6] = alpha.z
    }

    val q0 = initialState.orientation.normalized()
    var curT = initialState.timeS
    val tEnd = curT + durationS
    var curY = doubleArrayOf(
      q0.w, q0.x, q0.y, q0.z,
      initialState.omegaBodyRadPerS.x, initialState.omegaBodyRadPerS.y, initialState.omegaBodyRadPerS.z,
    )

    val l0 = initialState.angularMomentumWorld(inertiaBody)
    val e0 = initialState.rotationalKineticEnergyJ(inertiaBody)
    var maxLDrift = 0.0
    var maxEDrift = 0.0
    var maxQErr = 0.0

    val outStates = ArrayList<RigidBodyState>()
    outStates.add(initialState.copy(orientation = q0))
    val cfg = AdaptiveOdeConfig(absTol = absTol, relTol = relTol, recordTrajectory = false)

    while (curT < tEnd - 1e-14 * durationS) {
      val nextT = minOf(tEnd, curT + outputStepS)
      val res = try {
        when (val r = AdaptiveOdeSolver.solve(sys, curT, curY, nextT, cfg)) {
          is AnalysisResult.Ok -> r.value
          is AnalysisResult.Err -> return MechanicsResult.Err(MechanicsFailure.NumericalFailure("Rotation ODE failed: ${r.failure}"))
        }
      } catch (e: IllegalStateException) {
        return MechanicsResult.Err(MechanicsFailure.PhysicalConstraintViolation(e.message ?: "Euler solve failed"))
      }
      val raw = res.finalState.copyValues()
      val qRaw = Quaternion(raw[0], raw[1], raw[2], raw[3])
      maxQErr = maxOf(maxQErr, abs(qRaw.norm - 1.0))
      val qNorm = qRaw.normalized()
      val wNext = Vec3(raw[4], raw[5], raw[6])
      val st = RigidBodyState(
        timeS = nextT,
        comPositionM = initialState.comPositionM,
        comVelocityMPerS = initialState.comVelocityMPerS,
        orientation = qNorm,
        omegaBodyRadPerS = wNext,
      )
      outStates.add(st)
      maxLDrift = maxOf(maxLDrift, (st.angularMomentumWorld(inertiaBody) - l0).magnitude())
      maxEDrift = maxOf(maxEDrift, abs(st.rotationalKineticEnergyJ(inertiaBody) - e0))

      curT = nextT
      curY = doubleArrayOf(qNorm.w, qNorm.x, qNorm.y, qNorm.z, wNext.x, wNext.y, wNext.z)
    }

    return MechanicsResult.Ok(
      RigidBodyRotationTrajectory(outStates, l0, maxLDrift, e0, maxEDrift, maxQErr),
    )
  }

  /**
   * Steady gyroscopic precession approximation `Ω_p = τ / (I_s ω_s)` (M74–M75).
   * Valid in the fast-spin regime `I_s ω_s² >> m g l`.
   */
  fun steadyGyroscopicPrecession(
    spinMomentKgM2: Double,
    transverseMomentKgM2: Double,
    spinRateRadPerS: Double,
    torqueMagnitudeNm: Double,
  ): MechanicsResult<SteadyPrecessionResult> {
    if (!spinMomentKgM2.isFinite() || spinMomentKgM2 <= 0.0 ||
      !transverseMomentKgM2.isFinite() || transverseMomentKgM2 <= 0.0 ||
      !spinRateRadPerS.isFinite() || spinRateRadPerS == 0.0 ||
      !torqueMagnitudeNm.isFinite()
    ) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Positive moments, nonzero spinRate, and finite torque required"))
    }
    val omegaP = torqueMagnitudeNm / (spinMomentKgM2 * spinRateRadPerS)
    val omegaBody = ((spinMomentKgM2 - transverseMomentKgM2) / transverseMomentKgM2) * spinRateRadPerS
    return MechanicsResult.Ok(
      SteadyPrecessionResult(
        spinMomentKgM2 = spinMomentKgM2,
        transverseMomentKgM2 = transverseMomentKgM2,
        spinRateRadPerS = spinRateRadPerS,
        torqueMagnitudeNm = torqueMagnitudeNm,
        precessionRateRadPerS = omegaP,
        bodyFramePrecessionRateRadPerS = omegaBody,
        validityNote = "Steady precession assumes fast spin (I_s * ω_s^2 >> τ); body-frame rate applies to torque-free axisymmetric body",
      ),
    )
  }

  /**
   * Integrates a **heavy symmetric top** (Euler angles `φ, θ, ψ`, pivot fixed) with conserved
   * canonical momenta `p_φ` and `p_ψ` and total energy `E` (M74–M75):
   * - `φ̇ = (p_φ - p_ψ cos θ) / (I₁ sin²θ)`
   * - `ψ̇ = p_ψ / I₃ - φ̇ cos θ`
   * - `I₁ θ̈ = I₁ φ̇² sin θ cos θ - p_ψ φ̇ sin θ + m g l sin θ`
   */
  fun simulateHeavySymmetricTop(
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
  ): MechanicsResult<SymmetricTopTrajectory> {
    if (massKg <= 0.0 || pivotToComM <= 0.0 || transverseInertiaI1KgM2 <= 0.0 || spinInertiaI3KgM2 <= 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Mass, pivot distance, and moments must be > 0"))
    }
    if (!initialThetaRad.isFinite() || initialThetaRad <= 1e-4 || initialThetaRad >= Math.PI - 1e-4) {
      return MechanicsResult.Err(MechanicsFailure.PhysicalConstraintViolation("initialThetaRad must avoid gimbal singularities (0, π)"))
    }
    if (!durationS.isFinite() || durationS <= 0.0 || !outputStepS.isFinite() || outputStepS <= 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("durationS and outputStepS must be > 0"))
    }

    val i1 = transverseInertiaI1KgM2
    val i3 = spinInertiaI3KgM2
    val mgl = massKg * gravityMPerS2 * pivotToComM
    val s0 = sin(initialThetaRad)
    val c0 = cos(initialThetaRad)
    val pPsi = i3 * initialSpinOmega3RadPerS
    val pPhi = i1 * initialPhiDotRadPerS * s0 * s0 + pPsi * c0

    fun energyOf(theta: Double, thetaDot: Double, phiDot: Double): Double =
      0.5 * i1 * (thetaDot * thetaDot + phiDot * phiDot * sin(theta) * sin(theta)) +
        0.5 * (pPsi * pPsi) / i3 + mgl * cos(theta)

    val sys = OdeSystem { _, y, out ->
      val theta = y[1]
      val thDot = y[3]
      val s = sin(theta)
      val c = cos(theta)
      if (abs(s) < 1e-6) throw IllegalStateException("Top hit pole singularity sin(theta) ≈ 0")
      val phDot = (pPhi - pPsi * c) / (i1 * s * s)
      val psDot = pPsi / i3 - phDot * c
      val thDDot = phDot * phDot * s * c - (pPsi / i1) * phDot * s + (mgl / i1) * s
      out[0] = phDot
      out[1] = thDot
      out[2] = psDot
      out[3] = thDDot
    }

    val e0 = energyOf(initialThetaRad, initialThetaDotRadPerS, initialPhiDotRadPerS)
    var curT = 0.0
    var curY = doubleArrayOf(0.0, initialThetaRad, 0.0, initialThetaDotRadPerS)
    val samples = ArrayList<SymmetricTopSample>()
    samples.add(SymmetricTopSample(0.0, 0.0, initialThetaRad, 0.0, initialPhiDotRadPerS, initialThetaDotRadPerS, e0))
    var minTh = initialThetaRad
    var maxTh = initialThetaRad
    var maxEDrift = 0.0
    val cfg = AdaptiveOdeConfig(absTol = 1e-11, relTol = 1e-10, recordTrajectory = false)

    while (curT < durationS - 1e-14 * durationS) {
      val nextT = minOf(durationS, curT + outputStepS)
      val res = try {
        when (val r = AdaptiveOdeSolver.solve(sys, curT, curY, nextT, cfg)) {
          is AnalysisResult.Ok -> r.value
          is AnalysisResult.Err -> return MechanicsResult.Err(MechanicsFailure.NumericalFailure("Top ODE failed: ${r.failure}"))
        }
      } catch (e: IllegalStateException) {
        return MechanicsResult.Err(MechanicsFailure.DegenerateGeometry(e.message ?: "Pole singularity"))
      }
      curY = res.finalState.copyValues()
      curT = nextT
      val th = curY[1]
      val thDot = curY[3]
      val phDot = (pPhi - pPsi * cos(th)) / (i1 * sin(th) * sin(th))
      val e = energyOf(th, thDot, phDot)
      maxEDrift = maxOf(maxEDrift, abs(e - e0))
      minTh = minOf(minTh, th)
      maxTh = maxOf(maxTh, th)
      samples.add(SymmetricTopSample(curT, curY[0], th, curY[2], phDot, thDot, e))
    }

    return MechanicsResult.Ok(
      SymmetricTopTrajectory(samples, minTh, maxTh, samples.last().precessionPhiRad, maxEDrift, pPhi, pPsi),
    )
  }

  /**
   * Analyzes a symmetric body (`I_cm = c M R²`) launched on a rough horizontal surface with initial
   * translational velocity [v0MPerS] and angular velocity [omega0RadPerS] (positive = forward roll),
   * computing the exact transition time from **rolling with slipping** to **pure rolling** (M69–M70).
   */
  fun horizontalRollingWithSlipping(
    massKg: Double,
    radiusM: Double,
    momentAboutComKgM2: Double,
    v0MPerS: Double,
    omega0RadPerS: Double,
    muKinetic: Double,
    gravityMPerS2: Double = MechanicsUnits.DEFAULT_GRAVITY_M_S2,
  ): MechanicsResult<RollingSlipTransitionResult> {
    if (massKg <= 0.0 || radiusM <= 0.0 || momentAboutComKgM2 <= 0.0 || muKinetic <= 0.0 || gravityMPerS2 <= 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("mass, radius, inertia, muKinetic, and gravity must be > 0"))
    }
    val c = momentAboutComKgM2 / (massKg * radiusM * radiusM)
    val vSlip0 = v0MPerS - omega0RadPerS * radiusM // contact-point velocity relative to ground
    val sign = when {
      vSlip0 > 0.0 -> 1.0
      vSlip0 < 0.0 -> -1.0
      else -> 0.0
    }
    val aLin = -sign * muKinetic * gravityMPerS2
    val alpha = sign * (muKinetic * gravityMPerS2) / (c * radiusM)
    val tTrans = if (sign == 0.0) 0.0 else abs(vSlip0) / (muKinetic * gravityMPerS2 * (1.0 + 1.0 / c))
    val vFinal = v0MPerS + aLin * tTrans
    val wFinal = omega0RadPerS + alpha * tTrans
    val dist = v0MPerS * tTrans + 0.5 * aLin * tTrans * tTrans
    val ke0 = 0.5 * massKg * v0MPerS * v0MPerS + 0.5 * momentAboutComKgM2 * omega0RadPerS * omega0RadPerS
    val ke1 = 0.5 * massKg * vFinal * vFinal + 0.5 * momentAboutComKgM2 * wFinal * wFinal
    return MechanicsResult.Ok(
      RollingSlipTransitionResult(
        shapeFactorC = c,
        initialLinearSpeedMPerS = v0MPerS,
        initialAngularSpeedRadPerS = omega0RadPerS,
        initialSlipSpeedMPerS = vSlip0,
        transitionTimeS = tTrans,
        pureRollingLinearSpeedMPerS = vFinal,
        pureRollingAngularSpeedRadPerS = wFinal,
        distanceDuringSlipM = dist,
        frictionWorkLostJ = ke0 - ke1,
        initialKineticEnergyJ = ke0,
        finalKineticEnergyJ = ke1,
      ),
    )
  }

  /** Evaluates 3D static equilibrium `ΣF = 0` and `Σ(r_i - r_pivot) × F_i = 0` (M71). */
  fun checkStaticEquilibrium3D(
    pivotM: Vec3,
    appliedForces: List<Pair<Vec3, Vec3>>, // (applicationPointM, forceVectorN)
    forceTolN: Double = 1e-9,
    torqueTolNm: Double = 1e-9,
  ): MechanicsResult<StaticEquilibrium3DResult> {
    if (!pivotM.isFinite()) return MechanicsResult.Err(MechanicsFailure.NonFiniteInput("pivotM must be finite"))
    var fSum = Vec3.ZERO
    var tSum = Vec3.ZERO
    for ((pos, f) in appliedForces) {
      if (!pos.isFinite() || !f.isFinite()) return MechanicsResult.Err(MechanicsFailure.NonFiniteInput("Invalid force/position"))
      fSum += f
      tSum += (pos - pivotM).cross(f)
    }
    val fOk = fSum.magnitude() <= forceTolN
    val tOk = tSum.magnitude() <= torqueTolNm
    return MechanicsResult.Ok(StaticEquilibrium3DResult(fSum, tSum, fOk, tOk, fOk && tOk))
  }

  /** Reactions for a simply supported beam carrying downward point loads `(xM, downwardForceN)` (M71). */
  fun simplySupportedBeamReactions(
    lengthM: Double,
    pointLoads: List<Pair<Double, Double>>,
  ): MechanicsResult<SimpleBeamReactions> {
    if (!lengthM.isFinite() || lengthM <= 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("lengthM must be > 0"))
    }
    var totalLoad = 0.0
    var momentAboutLeft = 0.0
    for ((x, loadN) in pointLoads) {
      if (!x.isFinite() || x !in 0.0..lengthM || !loadN.isFinite()) {
        return MechanicsResult.Err(MechanicsFailure.InvalidInput("Load position $x must lie in [0, $lengthM]"))
      }
      totalLoad += loadN
      momentAboutLeft += loadN * x
    }
    val rRight = momentAboutLeft / lengthM
    val rLeft = totalLoad - rRight
    val fRes = (rLeft + rRight) - totalLoad
    val mRes = rRight * lengthM - momentAboutLeft
    return MechanicsResult.Ok(SimpleBeamReactions(rLeft, rRight, fRes, mRes))
  }
}
