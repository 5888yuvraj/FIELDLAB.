package com.example.physics.mechanics

import com.example.physics.foundations.InertiaTensor
import com.example.physics.foundations.PhysicalConstants
import com.example.physics.math.CholeskyDecomposition
import com.example.physics.math.LinearAlgebraResult
import com.example.physics.math.Vec3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Outcome of a two-body collision (1D or oblique 2D/3D) with conservation diagnostics (M53–M56). */
data class CollisionOutcome(
  val v1AfterMPerS: Vec3,
  val v2AfterMPerS: Vec3,
  val restitutionUsed: Double,
  val impulseOnBody1Ns: Vec3,
  val momentumBeforeKgMPerS: Vec3,
  val momentumAfterKgMPerS: Vec3,
  val momentumResidualKgMPerS: Double,
  val kineticEnergyBeforeJ: Double,
  val kineticEnergyAfterJ: Double,
  val kineticEnergyLossJ: Double,
)

/** Outcome of a two-body explosion/recoil from a parent rest or moving state (M57). */
data class RecoilOutcome(
  val v1AfterMPerS: Vec3,
  val v2AfterMPerS: Vec3,
  val kineticEnergyReleasedJ: Double,
  val momentumResidualKgMPerS: Double,
)

/** Collision, explosion, and recoil solvers (M53–M57). */
object CollisionSolver {
  /**
   * Solves a 1D collision along `+X` with coefficient of restitution `e ∈ [0, 1]`.
   * - `e = 1`: perfectly elastic
   * - `0 < e < 1`: partially inelastic
   * - `e = 0`: perfectly inelastic (bodies coalesce)
   */
  fun solve1D(
    m1Kg: Double,
    v1BeforeMPerS: Double,
    m2Kg: Double,
    v2BeforeMPerS: Double,
    restitution: Double = 1.0,
  ): MechanicsResult<CollisionOutcome> = solveOblique(
    m1Kg = m1Kg,
    v1BeforeMPerS = Vec3(v1BeforeMPerS, 0.0, 0.0),
    m2Kg = m2Kg,
    v2BeforeMPerS = Vec3(v2BeforeMPerS, 0.0, 0.0),
    contactNormal = Vec3.UNIT_X,
    restitution = restitution,
  )

  /**
   * Solves a smooth (frictionless) 2D/3D oblique collision along [contactNormal] using
   * coefficient of restitution `e ∈ [0, 1]`. Tangential velocity components are conserved for
   * each body; normal components satisfy `e = -(v1'_n - v2'_n) / (v1_n - v2_n)`.
   */
  fun solveOblique(
    m1Kg: Double,
    v1BeforeMPerS: Vec3,
    m2Kg: Double,
    v2BeforeMPerS: Vec3,
    contactNormal: Vec3,
    restitution: Double = 1.0,
  ): MechanicsResult<CollisionOutcome> {
    if (!m1Kg.isFinite() || m1Kg <= 0.0 || !m2Kg.isFinite() || m2Kg <= 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Masses must be finite and > 0"))
    }
    if (!v1BeforeMPerS.isFinite() || !v2BeforeMPerS.isFinite()) {
      return MechanicsResult.Err(MechanicsFailure.NonFiniteInput("Velocities must be finite"))
    }
    if (!restitution.isFinite() || restitution !in 0.0..1.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Coefficient of restitution must be in [0, 1], got $restitution"))
    }
    val n = contactNormal.normalizedOrNull()
      ?: return MechanicsResult.Err(MechanicsFailure.DegenerateGeometry("Contact normal must be non-zero and finite"))

    val vRelN = (v1BeforeMPerS - v2BeforeMPerS).dot(n)
    val mu = (m1Kg * m2Kg) / (m1Kg + m2Kg)
    // Scalar normal impulse applied to body 1 along n: J_n = -(1 + e) * mu * (v1 - v2)·n
    val jn = -(1.0 + restitution) * mu * vRelN
    val impulse1 = n * jn
    val v1After = v1BeforeMPerS + impulse1 / m1Kg
    val v2After = v2BeforeMPerS - impulse1 / m2Kg

    val pBefore = v1BeforeMPerS * m1Kg + v2BeforeMPerS * m2Kg
    val pAfter = v1After * m1Kg + v2After * m2Kg
    val keBefore = 0.5 * m1Kg * v1BeforeMPerS.magnitudeSquared() + 0.5 * m2Kg * v2BeforeMPerS.magnitudeSquared()
    val keAfter = 0.5 * m1Kg * v1After.magnitudeSquared() + 0.5 * m2Kg * v2After.magnitudeSquared()

    return MechanicsResult.Ok(
      CollisionOutcome(
        v1AfterMPerS = v1After,
        v2AfterMPerS = v2After,
        restitutionUsed = restitution,
        impulseOnBody1Ns = impulse1,
        momentumBeforeKgMPerS = pBefore,
        momentumAfterKgMPerS = pAfter,
        momentumResidualKgMPerS = (pAfter - pBefore).magnitude(),
        kineticEnergyBeforeJ = keBefore,
        kineticEnergyAfterJ = keAfter,
        kineticEnergyLossJ = keBefore - keAfter,
      ),
    )
  }

  /**
   * Two-body explosion/recoil releasing internal chemical/elastic energy [releasedEnergyJ] along
   * unit [separationDirection] (directed toward body 1) from initial parent velocity [parentVelocityMPerS] (M57).
   */
  fun twoBodyRecoil(
    m1Kg: Double,
    m2Kg: Double,
    releasedEnergyJ: Double,
    separationDirection: Vec3 = Vec3.UNIT_X,
    parentVelocityMPerS: Vec3 = Vec3.ZERO,
  ): MechanicsResult<RecoilOutcome> {
    if (!m1Kg.isFinite() || m1Kg <= 0.0 || !m2Kg.isFinite() || m2Kg <= 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Fragment masses must be > 0"))
    }
    if (!releasedEnergyJ.isFinite() || releasedEnergyJ < 0.0 || !parentVelocityMPerS.isFinite()) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("releasedEnergyJ must be >= 0 and parentVelocity finite"))
    }
    val dir = separationDirection.normalizedOrNull()
      ?: return MechanicsResult.Err(MechanicsFailure.DegenerateGeometry("separationDirection must be non-zero"))
    // In COM frame: ΔK = ½ μ v_rel² -> v_rel = √(2 ΔK / μ)
    val mu = (m1Kg * m2Kg) / (m1Kg + m2Kg)
    val vRel = sqrt((2.0 * releasedEnergyJ) / mu)
    val v1 = parentVelocityMPerS + dir * ((m2Kg / (m1Kg + m2Kg)) * vRel)
    val v2 = parentVelocityMPerS - dir * ((m1Kg / (m1Kg + m2Kg)) * vRel)
    val pBefore = parentVelocityMPerS * (m1Kg + m2Kg)
    val pAfter = v1 * m1Kg + v2 * m2Kg
    return MechanicsResult.Ok(RecoilOutcome(v1, v2, releasedEnergyJ, (pAfter - pBefore).magnitude()))
  }
}

/** Rolling-without-slipping dynamics on an inclined plane (reuses [InertiaTensor] moments). */
data class RollingInclineResult(
  val shapeFactorC: Double, // I_cm / (M R^2), e.g., 2/5 solid sphere, 1/2 solid cylinder, 1 hoop
  val accelerationMPerS2: Double,
  val requiredStaticFrictionN: Double,
  val maxStaticFrictionN: Double,
  val pureRollingMaintained: Boolean,
  val minMuStaticForNoSlip: Double,
  val angularAccelerationRadPerS2: Double,
)

/** Rotational dynamics and rolling-constraint calculations, reusing [InertiaTensor] from EF-2. */
object RotationalMechanics {
  /** Torque `τ = r × F` (N·m). */
  fun torque(leverArmM: Vec3, forceN: Vec3): MechanicsResult<Vec3> {
    if (!leverArmM.isFinite() || !forceN.isFinite()) {
      return MechanicsResult.Err(MechanicsFailure.NonFiniteInput("leverArmM and forceN must be finite"))
    }
    return MechanicsResult.Ok(leverArmM.cross(forceN))
  }

  /** Constant-torque angular impulse `J_rot = τ Δt` (N·m·s). */
  fun angularImpulse(torqueNm: Vec3, durationS: Double): MechanicsResult<Vec3> {
    if (!torqueNm.isFinite() || !durationS.isFinite() || durationS < 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("torqueNm finite and durationS >= 0 required"))
    }
    return MechanicsResult.Ok(torqueNm * durationS)
  }

  /** Constant-angular-acceleration kinematics: `(θ(t), ω(t))`. */
  fun uniformAngularKinematics(
    theta0Rad: Double,
    omega0RadPerS: Double,
    alphaRadPerS2: Double,
    timeS: Double,
  ): MechanicsResult<Pair<Double, Double>> {
    if (!theta0Rad.isFinite() || !omega0RadPerS.isFinite() || !alphaRadPerS2.isFinite() || !timeS.isFinite()) {
      return MechanicsResult.Err(MechanicsFailure.NonFiniteInput("Angular kinematics inputs must be finite"))
    }
    val theta = theta0Rad + omega0RadPerS * timeS + 0.5 * alphaRadPerS2 * timeS * timeS
    val omega = omega0RadPerS + alphaRadPerS2 * timeS
    return MechanicsResult.Ok(Pair(theta, omega))
  }

  /** Rotational work `W = τ · Δθ` (J) and instantaneous power `P = τ · ω` (W). */
  fun rotationalWork(torqueNm: Vec3, angularDisplacementRad: Vec3): Double = torqueNm.dot(angularDisplacementRad)
  fun rotationalPower(torqueNm: Vec3, omegaRadPerS: Vec3): Double = torqueNm.dot(omegaRadPerS)

  /**
   * Solves Euler's rigid-body rotational equation in the body frame for angular acceleration `α`:
   * `I α + ω × (I ω) = τ` using [CholeskyDecomposition] on the SPD [InertiaTensor].
   */
  fun eulerAngularAcceleration(
    inertia: InertiaTensor,
    omegaBodyRadPerS: Vec3,
    netTorqueBodyNm: Vec3,
  ): MechanicsResult<Vec3> {
    if (!omegaBodyRadPerS.isFinite() || !netTorqueBodyNm.isFinite()) {
      return MechanicsResult.Err(MechanicsFailure.NonFiniteInput("omega and torque must be finite"))
    }
    val lBody = inertia.angularMomentum(omegaBodyRadPerS)
    val rhsVec = netTorqueBodyNm - omegaBodyRadPerS.cross(lBody)
    val chol = when (val f = CholeskyDecomposition.factorize(inertia.matrix)) {
      is LinearAlgebraResult.Ok -> f.value
      is LinearAlgebraResult.Err -> return MechanicsResult.Err(
        MechanicsFailure.PhysicalConstraintViolation("Inertia tensor is not strictly positive definite: ${f.failure}"),
      )
    }
    val alphaArr = when (val s = chol.solve(doubleArrayOf(rhsVec.x, rhsVec.y, rhsVec.z))) {
      is LinearAlgebraResult.Ok -> s.value
      is LinearAlgebraResult.Err -> return MechanicsResult.Err(MechanicsFailure.NumericalFailure("Cholesky solve failed: ${s.failure}"))
    }
    return MechanicsResult.Ok(Vec3(alphaArr[0], alphaArr[1], alphaArr[2]))
  }

  /**
   * Rolling-without-slipping analysis of a symmetric body (`I_cm = c M R²`) released from rest on an
   * inclined plane of angle [angleRad], verifying the static-friction no-slip threshold
   * `μ_s >= tan(θ) * c / (1 + c)`.
   */
  fun rollingOnIncline(
    massKg: Double,
    radiusM: Double,
    momentAboutAxisKgM2: Double,
    angleRad: Double,
    muStatic: Double,
    muKinetic: Double = muStatic,
    gravityMPerS2: Double = MechanicsUnits.DEFAULT_GRAVITY_M_S2,
  ): MechanicsResult<RollingInclineResult> {
    if (!massKg.isFinite() || massKg <= 0.0 || !radiusM.isFinite() || radiusM <= 0.0 ||
      !momentAboutAxisKgM2.isFinite() || momentAboutAxisKgM2 < 0.0
    ) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("massKg and radiusM must be > 0, inertia >= 0"))
    }
    if (!angleRad.isFinite() || angleRad !in 0.0..<(0.5 * PI) || !muStatic.isFinite() || muStatic < 0.0 || !muKinetic.isFinite() || muKinetic < 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Invalid incline angle or friction coefficient"))
    }
    val c = momentAboutAxisKgM2 / (massKg * radiusM * radiusM)
    val normal = massKg * gravityMPerS2 * cos(angleRad)
    val fMaxS = muStatic * normal
    val fReq = (c / (1.0 + c)) * massKg * gravityMPerS2 * sin(angleRad)
    val minMu = (c / (1.0 + c)) * kotlin.math.tan(angleRad)
    val pureRoll = fReq <= fMaxS + 1e-12
    return if (pureRoll) {
      val a = (gravityMPerS2 * sin(angleRad)) / (1.0 + c)
      MechanicsResult.Ok(RollingInclineResult(c, a, fReq, fMaxS, true, minMu, a / radiusM))
    } else {
      val fk = muKinetic * normal
      val a = (massKg * gravityMPerS2 * sin(angleRad) - fk) / massKg
      val alpha = if (momentAboutAxisKgM2 > 0.0) (fk * radiusM) / momentAboutAxisKgM2 else Double.POSITIVE_INFINITY
      MechanicsResult.Ok(RollingInclineResult(c, a, fReq, fMaxS, false, minMu, alpha))
    }
  }
}

/** Static Newtonian gravitation primitives (full orbital propagation deferred to EF-7). */
object NewtonianGravitation {
  const val G: Double = PhysicalConstants.GRAVITATIONAL_CONSTANT_G

  /** Gravitational force exerted ON [body2PosM] BY [body1PosM]: `F = -G m₁ m₂ r̂ / r²`. */
  fun forceOnBody2(
    m1Kg: Double,
    body1PosM: Vec3,
    m2Kg: Double,
    body2PosM: Vec3,
    softeningM: Double = 0.0,
  ): MechanicsResult<Vec3> {
    if (!m1Kg.isFinite() || m1Kg <= 0.0 || !m2Kg.isFinite() || m2Kg <= 0.0 || !softeningM.isFinite() || softeningM < 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Masses must be > 0 and softeningM >= 0"))
    }
    val d = body2PosM - body1PosM
    val r2 = d.magnitudeSquared() + softeningM * softeningM
    if (r2 == 0.0 || !r2.isFinite()) {
      return MechanicsResult.Err(MechanicsFailure.DegenerateGeometry("Zero separation between gravitational bodies"))
    }
    val r = sqrt(r2)
    return MechanicsResult.Ok(d * (-(G * m1Kg * m2Kg) / (r2 * r)))
  }

  /** Gravitational field vector `g(r) = -G M r̂ / r²` (m/s²). */
  fun fieldAt(
    sourceMassKg: Double,
    sourcePosM: Vec3,
    evalPosM: Vec3,
    softeningM: Double = 0.0,
  ): MechanicsResult<Vec3> = forceOnBody2(sourceMassKg, sourcePosM, 1.0, evalPosM, softeningM)

  /** Gravitational potential `Φ = -G M / r` (J/kg). */
  fun potential(sourceMassKg: Double, distanceM: Double): MechanicsResult<Double> {
    if (!sourceMassKg.isFinite() || sourceMassKg < 0.0 || !distanceM.isFinite() || distanceM <= 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("sourceMassKg >= 0 and distanceM > 0 required"))
    }
    return MechanicsResult.Ok(-(G * sourceMassKg) / distanceM)
  }

  /** Two-body gravitational potential energy `U = -G m₁ m₂ / r` (J). */
  fun potentialEnergy(m1Kg: Double, m2Kg: Double, distanceM: Double): MechanicsResult<Double> {
    if (!m1Kg.isFinite() || m1Kg < 0.0 || !m2Kg.isFinite() || m2Kg < 0.0 || !distanceM.isFinite() || distanceM <= 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Masses >= 0 and distanceM > 0 required"))
    }
    return MechanicsResult.Ok(-(G * m1Kg * m2Kg) / distanceM)
  }

  /** Net gravitational force on body [targetIndex] due to all other bodies in [bodies] (`(massKg, posM)`). */
  fun netGravitationalForce(
    bodies: List<Pair<Double, Vec3>>,
    targetIndex: Int,
    softeningM: Double = 0.0,
  ): MechanicsResult<Vec3> {
    if (targetIndex !in bodies.indices) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("targetIndex $targetIndex out of bounds"))
    }
    val (mt, pt) = bodies[targetIndex]
    var sum = Vec3.ZERO
    for (i in bodies.indices) {
      if (i == targetIndex) continue
      val (mi, pi) = bodies[i]
      val f = when (val r = forceOnBody2(mi, pi, mt, pt, softeningM)) {
        is MechanicsResult.Ok -> r.value
        is MechanicsResult.Err -> return r
      }
      sum += f
    }
    return MechanicsResult.Ok(sum)
  }

  /** Escape speed `v_esc = √(2 G M / r)` (m/s). */
  fun escapeSpeed(centralMassKg: Double, radiusM: Double): MechanicsResult<Double> {
    if (!centralMassKg.isFinite() || centralMassKg <= 0.0 || !radiusM.isFinite() || radiusM <= 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("centralMassKg and radiusM must be > 0"))
    }
    return MechanicsResult.Ok(sqrt((2.0 * G * centralMassKg) / radiusM))
  }

  /** Circular orbit speed `v = √(G M / r)` and period `T = 2π √(r³ / G M)` (full orbital propagation deferred to EF-7). */
  fun circularOrbit(centralMassKg: Double, radiusM: Double): MechanicsResult<Pair<Double, Double>> {
    if (!centralMassKg.isFinite() || centralMassKg <= 0.0 || !radiusM.isFinite() || radiusM <= 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("centralMassKg and radiusM must be > 0"))
    }
    val v = sqrt((G * centralMassKg) / radiusM)
    val period = (2.0 * PI * radiusM) / v
    return MechanicsResult.Ok(Pair(v, period))
  }
}
