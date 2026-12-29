package com.example.physics.mechanics

import com.example.physics.math.AdaptiveOdeConfig
import com.example.physics.math.AdaptiveOdeSolver
import com.example.physics.math.AnalysisResult
import com.example.physics.math.MathTolerances
import com.example.physics.math.OdeSystem
import com.example.physics.math.Quadrature
import com.example.physics.math.QuadratureResult
import com.example.physics.math.Vec3
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/** Sample point for position-time, velocity-time, and acceleration-time analysis (M1–M8). */
data class KinematicsSample(
  val timeS: Double,
  val positionM: Vec3,
  val velocityMPerS: Vec3,
  val accelerationMPerS2: Vec3,
  val cumulativeDistanceM: Double,
) {
  val speedMPerS: Double get() = velocityMPerS.magnitude()
}

/** Exact SUVAT result for constant-acceleration 3D (or 1D/2D) motion (M4, M9, M11–M13). */
data class UniformAccelResult(
  val timeS: Double,
  val positionM: Vec3,
  val displacementM: Vec3,
  val velocityMPerS: Vec3,
  val speedMPerS: Double,
  val accelerationMPerS2: Vec3,
  val origin: SolutionOrigin = SolutionOrigin.EXACT_ANALYTICAL,
)

/** Summary of a projectile launch with level or elevated launch/landing (M14–M16). */
data class ProjectileSummary(
  val launchPositionM: Vec3,
  val launchVelocityMPerS: Vec3,
  val launchAngleRad: Double,
  val landingHeightM: Double,
  val timeOfFlightS: Double,
  val horizontalRangeM: Double,
  val maxHeightM: Double,
  val timeToApexS: Double,
  val impactVelocityMPerS: Vec3,
  val impactSpeedMPerS: Double,
  val impactAngleRad: Double,
  val origin: SolutionOrigin,
  val samples: List<KinematicsSample>,
)

/** Polar kinematics state `(r, θ, ṙ, θ̇, r̈, θ̈)` in a 2D plane (M17–M20). */
data class PolarKinematicsResult(
  val rM: Double,
  val thetaRad: Double,
  val rDotMPerS: Double,
  val thetaDotRadPerS: Double,
  val rDDotMPerS2: Double,
  val thetaDDotRadPerS2: Double,
  val radialVelocityMPerS: Double,
  val transverseVelocityMPerS: Double,
  val radialAccelerationMPerS2: Double,
  val transverseAccelerationMPerS2: Double,
  val coriolisAccelerationTermMPerS2: Double,
  val centripetalAccelerationTermMPerS2: Double,
  val cartesianPositionM: Vec3,
  val cartesianVelocityMPerS: Vec3,
  val cartesianAccelerationMPerS2: Vec3,
)

/**
 * 1D/2D/3D kinematics, relative motion, projectile motion (vacuum & quadratic/linear drag),
 * circular motion, and polar coordinates (M1–M20).
 */
object Kinematics {
  /** Constant-acceleration motion: `r(t) = r₀ + v₀ t + ½ a t²`, `v(t) = v₀ + a t`. */
  fun uniformAcceleration(
    r0M: Vec3,
    v0MPerS: Vec3,
    accelMPerS2: Vec3,
    timeS: Double,
  ): MechanicsResult<UniformAccelResult> {
    if (!r0M.isFinite() || !v0MPerS.isFinite() || !accelMPerS2.isFinite() || !timeS.isFinite()) {
      return MechanicsResult.Err(MechanicsFailure.NonFiniteInput("Uniform acceleration inputs must be finite"))
    }
    val disp = v0MPerS * timeS + accelMPerS2 * (0.5 * timeS * timeS)
    val pos = r0M + disp
    val vel = v0MPerS + accelMPerS2 * timeS
    if (!pos.isFinite() || !vel.isFinite()) {
      return MechanicsResult.Err(MechanicsFailure.NonFiniteOutput("Kinematic state overflowed"))
    }
    return MechanicsResult.Ok(
      UniformAccelResult(timeS, pos, disp, vel, vel.magnitude(), accelMPerS2),
    )
  }

  /**
   * 1D kinematic equation `v² = v₀² + 2 a Δx` solving for final velocity magnitude (sign matches `v0`
   * if not specified; rejects negative radicand `v₀² + 2 a Δx < 0`).
   */
  fun speedFromDisplacement1D(v0MPerS: Double, accelMPerS2: Double, deltaXM: Double): MechanicsResult<Double> {
    if (!v0MPerS.isFinite() || !accelMPerS2.isFinite() || !deltaXM.isFinite()) {
      return MechanicsResult.Err(MechanicsFailure.NonFiniteInput("Inputs must be finite"))
    }
    val v2 = v0MPerS * v0MPerS + 2.0 * accelMPerS2 * deltaXM
    if (v2 < 0.0) {
      return MechanicsResult.Err(
        MechanicsFailure.PhysicalConstraintViolation("Position unreachable under constant acceleration (v² = $v2 < 0)"),
      )
    }
    return MechanicsResult.Ok(sqrt(v2))
  }

  /**
   * Samples a parametric 3D trajectory `r(t)` over `[tStart, tEnd]`, computing velocity and
   * acceleration via central finite differences (one-sided at endpoints) and cumulative path
   * distance via adaptive Simpson arc-length quadrature (`M1–M3, M5–M8, M11–M13`).
   */
  fun sampleParametricTrajectory(
    tStartS: Double,
    tEndS: Double,
    sampleCount: Int,
    positionAt: (t: Double) -> Vec3,
    fdStepS: Double? = null,
  ): MechanicsResult<List<KinematicsSample>> {
    if (!tStartS.isFinite() || !tEndS.isFinite() || tEndS <= tStartS) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Require finite tEndS > tStartS"))
    }
    if (sampleCount < 2) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("sampleCount must be >= 2"))
    }
    val span = tEndS - tStartS
    val dtSample = span / (sampleCount - 1)
    val h = fdStepS ?: (1e-5 * span.coerceAtLeast(1.0))
    if (!h.isFinite() || h <= 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("fdStepS must be finite and > 0"))
    }

    fun velAt(t: Double): Vec3 = (positionAt(t + h) - positionAt(t - h)) / (2.0 * h)
    fun accAt(t: Double): Vec3 = (positionAt(t + h) - positionAt(t) * 2.0 + positionAt(t - h)) / (h * h)

    val out = ArrayList<KinematicsSample>(sampleCount)
    var cumDist = 0.0
    var prevT = tStartS
    for (i in 0 until sampleCount) {
      val t = if (i == sampleCount - 1) tEndS else tStartS + i * dtSample
      val r = positionAt(t)
      val v = velAt(t)
      val a = accAt(t)
      if (!r.isFinite() || !v.isFinite() || !a.isFinite()) {
        return MechanicsResult.Err(MechanicsFailure.NonFiniteOutput("Non-finite trajectory sample at t=$t"))
      }
      if (i > 0) {
        val seg = when (val q = Quadrature.adaptiveSimpson({ tau -> velAt(tau).magnitude() }, prevT, t, 1e-8, 1e-7)) {
          is QuadratureResult.Succeeded -> q.value
          is QuadratureResult.Failed -> return MechanicsResult.Err(MechanicsFailure.NumericalFailure("Arc-length failed: ${q.failure}"))
        }
        cumDist += seg
      }
      out.add(KinematicsSample(t, r, v, a, cumDist))
      prevT = t
    }
    return MechanicsResult.Ok(out)
  }

  /** Relative motion in Galilean frames: `X_{A/B} = X_A - X_B` (M10). */
  fun relativeVector(quantityA: Vec3, quantityB: Vec3): MechanicsResult<Vec3> {
    if (!quantityA.isFinite() || !quantityB.isFinite()) {
      return MechanicsResult.Err(MechanicsFailure.NonFiniteInput("Frame vectors must be finite"))
    }
    return MechanicsResult.Ok(quantityA - quantityB)
  }

  /**
   * Exact vacuum **projectile motion** (2D `x-y` plane, `+y` up, M14–M16) supporting horizontal
   * (`angleRad = 0`), oblique, and elevated launch/landing (`landingYM != launchPositionM.y`).
   */
  fun projectileVacuum(
    launchSpeedMPerS: Double,
    launchAngleRad: Double,
    launchPositionM: Vec3 = Vec3.ZERO,
    landingHeightM: Double = 0.0,
    gravityMPerS2: Double = MechanicsUnits.DEFAULT_GRAVITY_M_S2,
    sampleCount: Int = 50,
  ): MechanicsResult<ProjectileSummary> {
    if (!launchSpeedMPerS.isFinite() || launchSpeedMPerS < 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("launchSpeedMPerS must be >= 0"))
    }
    if (!launchAngleRad.isFinite() || !launchPositionM.isFinite() || !landingHeightM.isFinite()) {
      return MechanicsResult.Err(MechanicsFailure.NonFiniteInput("Projectile parameters must be finite"))
    }
    if (!gravityMPerS2.isFinite() || gravityMPerS2 <= 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("gravityMPerS2 must be > 0"))
    }
    if (sampleCount < 2) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("sampleCount must be >= 2"))
    }

    val vx0 = launchSpeedMPerS * cos(launchAngleRad)
    val vy0 = launchSpeedMPerS * sin(launchAngleRad)
    val dy0 = launchPositionM.y - landingHeightM
    val disc = vy0 * vy0 + 2.0 * gravityMPerS2 * dy0
    if (disc < 0.0) {
      return MechanicsResult.Err(
        MechanicsFailure.PhysicalConstraintViolation("Projectile cannot reach landingHeightM=$landingHeightM"),
      )
    }
    val tFlight = (vy0 + sqrt(disc)) / gravityMPerS2
    val tApex = if (vy0 > 0.0) vy0 / gravityMPerS2 else 0.0
    val maxH = launchPositionM.y + vy0 * tApex - 0.5 * gravityMPerS2 * tApex * tApex
    val range = vx0 * tFlight
    val vImpact = Vec3(vx0, vy0 - gravityMPerS2 * tFlight, 0.0)
    val aVec = Vec3(0.0, -gravityMPerS2, 0.0)

    val samples = ArrayList<KinematicsSample>(sampleCount)
    var cumDist = 0.0
    var prevPos = launchPositionM
    for (i in 0 until sampleCount) {
      val t = if (i == sampleCount - 1) tFlight else tFlight * i / (sampleCount - 1)
      val r = Vec3(
        launchPositionM.x + vx0 * t,
        launchPositionM.y + vy0 * t - 0.5 * gravityMPerS2 * t * t,
        launchPositionM.z,
      )
      val v = Vec3(vx0, vy0 - gravityMPerS2 * t, 0.0)
      if (i > 0) cumDist += r.distanceTo(prevPos)
      samples.add(KinematicsSample(t, r, v, aVec, cumDist))
      prevPos = r
    }

    return MechanicsResult.Ok(
      ProjectileSummary(
        launchPositionM = launchPositionM,
        launchVelocityMPerS = Vec3(vx0, vy0, 0.0),
        launchAngleRad = launchAngleRad,
        landingHeightM = landingHeightM,
        timeOfFlightS = tFlight,
        horizontalRangeM = range,
        maxHeightM = maxH,
        timeToApexS = tApex,
        impactVelocityMPerS = vImpact,
        impactSpeedMPerS = vImpact.magnitude(),
        impactAngleRad = kotlin.math.atan2(vImpact.y, vImpact.x),
        origin = SolutionOrigin.EXACT_ANALYTICAL,
        samples = samples,
      ),
    )
  }

  /**
   * Numerical projectile trajectory with **quadratic aerodynamic drag** `F_d = -k |v| v`, where
   * `k = ½ ρ C_d A`, integrated via [AdaptiveOdeSolver] (Dormand–Prince 5(4)).
   */
  fun projectileWithQuadraticDrag(
    massKg: Double,
    quadraticDragCoeffKgPerM: Double,
    launchSpeedMPerS: Double,
    launchAngleRad: Double,
    launchPositionM: Vec3 = Vec3.ZERO,
    landingHeightM: Double = 0.0,
    gravityMPerS2: Double = MechanicsUnits.DEFAULT_GRAVITY_M_S2,
    maxTimeS: Double = 120.0,
    stepS: Double = 0.02,
  ): MechanicsResult<ProjectileSummary> {
    if (!massKg.isFinite() || massKg <= 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("massKg must be > 0"))
    }
    if (!quadraticDragCoeffKgPerM.isFinite() || quadraticDragCoeffKgPerM < 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("quadraticDragCoeffKgPerM must be >= 0"))
    }
    if (quadraticDragCoeffKgPerM == 0.0) {
      return projectileVacuum(launchSpeedMPerS, launchAngleRad, launchPositionM, landingHeightM, gravityMPerS2)
    }
    if (!launchSpeedMPerS.isFinite() || launchSpeedMPerS < 0.0 || !maxTimeS.isFinite() || maxTimeS <= 0.0 || !stepS.isFinite() || stepS <= 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Invalid launch or timing parameters"))
    }
    if (launchPositionM.y < landingHeightM) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Drag projectile must start at or above landingHeightM"))
    }

    val kOverM = quadraticDragCoeffKgPerM / massKg
    val sys = OdeSystem { _, s, out ->
      val vx = s[2]; val vy = s[3]
      val speed = hypot(vx, vy)
      out[0] = vx
      out[1] = vy
      out[2] = -kOverM * speed * vx
      out[3] = -gravityMPerS2 - kOverM * speed * vy
    }

    var state = doubleArrayOf(launchPositionM.x, launchPositionM.y, launchSpeedMPerS * cos(launchAngleRad), launchSpeedMPerS * sin(launchAngleRad))
    var t = 0.0
    val samples = ArrayList<KinematicsSample>()
    var cumDist = 0.0
    var maxH = launchPositionM.y
    var tApex = 0.0
    var prevPos = launchPositionM

    fun addSample(ti: Double, st: DoubleArray) {
      val r = Vec3(st[0], st[1], launchPositionM.z)
      val v = Vec3(st[2], st[3], 0.0)
      val spd = hypot(st[2], st[3])
      val a = Vec3(-kOverM * spd * st[2], -gravityMPerS2 - kOverM * spd * st[3], 0.0)
      if (samples.isNotEmpty()) cumDist += r.distanceTo(prevPos)
      samples.add(KinematicsSample(ti, r, v, a, cumDist))
      prevPos = r
      if (r.y > maxH) { maxH = r.y; tApex = ti }
    }

    addSample(0.0, state)
    val odeCfg = AdaptiveOdeConfig(absTol = 1e-10, relTol = 1e-9, recordTrajectory = false)

    while (t < maxTimeS) {
      val nextT = minOf(maxTimeS, t + stepS)
      val res = when (val r = AdaptiveOdeSolver.solve(sys, t, state, nextT, odeCfg)) {
        is AnalysisResult.Ok -> r.value
        is AnalysisResult.Err -> return MechanicsResult.Err(MechanicsFailure.NumericalFailure("Drag ODE failed: ${r.failure}"))
      }
      val nextState = res.finalState.copyValues()
      if (t > 0.0 || nextState[1] < landingHeightM) {
        if (nextState[1] <= landingHeightM && state[1] > landingHeightM) {
          // Refine impact time via bisection on [t, nextT]
          var lo = t; var hi = nextT
          var sHi = nextState
          repeat(36) {
            val mid = 0.5 * (lo + hi)
            val mRes = AdaptiveOdeSolver.solve(sys, t, state, mid, odeCfg)
            if (mRes !is AnalysisResult.Ok) return MechanicsResult.Err(MechanicsFailure.NumericalFailure("Impact refinement failed"))
            val sMid = mRes.value.finalState.copyValues()
            if (sMid[1] > landingHeightM) {
              lo = mid
            } else {
              hi = mid
              sHi = sMid
            }
          }
          addSample(hi, sHi)
          val vImp = Vec3(sHi[2], sHi[3], 0.0)
          return MechanicsResult.Ok(
            ProjectileSummary(
              launchPositionM = launchPositionM,
              launchVelocityMPerS = Vec3(launchSpeedMPerS * cos(launchAngleRad), launchSpeedMPerS * sin(launchAngleRad), 0.0),
              launchAngleRad = launchAngleRad,
              landingHeightM = landingHeightM,
              timeOfFlightS = hi,
              horizontalRangeM = sHi[0] - launchPositionM.x,
              maxHeightM = maxH,
              timeToApexS = tApex,
              impactVelocityMPerS = vImp,
              impactSpeedMPerS = vImp.magnitude(),
              impactAngleRad = kotlin.math.atan2(vImp.y, vImp.x),
              origin = SolutionOrigin.NUMERICAL_APPROXIMATION,
              samples = samples,
            ),
          )
        }
      }
      t = nextT
      state = nextState
      addSample(t, state)
    }

    return MechanicsResult.Err(
      MechanicsFailure.NumericalFailure("Projectile did not reach landingHeightM=$landingHeightM within maxTimeS=$maxTimeS"),
    )
  }

  /**
   * Evaluates 2D polar kinematics (M17–M20):
   * - `v = ṙ r̂ + (r θ̇) θ̂`
   * - `a = (r̈ - r θ̇²) r̂ + (r θ̈ + 2 ṙ θ̇) θ̂`
   */
  fun polarKinematics(
    rM: Double,
    thetaRad: Double,
    rDotMPerS: Double,
    thetaDotRadPerS: Double,
    rDDotMPerS2: Double = 0.0,
    thetaDDotRadPerS2: Double = 0.0,
  ): MechanicsResult<PolarKinematicsResult> {
    if (!rM.isFinite() || rM < 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Radial coordinate rM must be finite and >= 0"))
    }
    if (!thetaRad.isFinite() || !rDotMPerS.isFinite() || !thetaDotRadPerS.isFinite() ||
      !rDDotMPerS2.isFinite() || !thetaDDotRadPerS2.isFinite()
    ) {
      return MechanicsResult.Err(MechanicsFailure.NonFiniteInput("Polar kinematics inputs must be finite"))
    }
    val c = cos(thetaRad)
    val s = sin(thetaRad)
    val rHat = Vec3(c, s, 0.0)
    val tHat = Vec3(-s, c, 0.0)

    val vR = rDotMPerS
    val vT = rM * thetaDotRadPerS
    val centrip = -rM * thetaDotRadPerS * thetaDotRadPerS
    val coriolis = 2.0 * rDotMPerS * thetaDotRadPerS
    val aR = rDDotMPerS2 + centrip
    val aT = rM * thetaDDotRadPerS2 + coriolis

    return MechanicsResult.Ok(
      PolarKinematicsResult(
        rM = rM,
        thetaRad = MathTolerances.canonicalizeZero(thetaRad),
        rDotMPerS = rDotMPerS,
        thetaDotRadPerS = thetaDotRadPerS,
        rDDotMPerS2 = rDDotMPerS2,
        thetaDDotRadPerS2 = thetaDDotRadPerS2,
        radialVelocityMPerS = vR,
        transverseVelocityMPerS = vT,
        radialAccelerationMPerS2 = aR,
        transverseAccelerationMPerS2 = aT,
        coriolisAccelerationTermMPerS2 = coriolis,
        centripetalAccelerationTermMPerS2 = centrip,
        cartesianPositionM = rHat * rM,
        cartesianVelocityMPerS = rHat * vR + tHat * vT,
        cartesianAccelerationMPerS2 = rHat * aR + tHat * aT,
      ),
    )
  }

  /** Uniform/non-uniform circular motion helper (M17–M19): `a_c = ω² r`, `a_t = α r`. */
  fun circularMotion(
    radiusM: Double,
    thetaRad: Double,
    omegaRadPerS: Double,
    alphaRadPerS2: Double = 0.0,
  ): MechanicsResult<PolarKinematicsResult> {
    if (!radiusM.isFinite() || radiusM <= 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("radiusM must be > 0"))
    }
    return polarKinematics(radiusM, thetaRad, 0.0, omegaRadPerS, 0.0, alphaRadPerS2)
  }
}
