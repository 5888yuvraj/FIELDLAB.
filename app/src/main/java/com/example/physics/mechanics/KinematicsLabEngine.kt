package com.example.physics.mechanics

import com.example.physics.math.Quadrature
import com.example.physics.math.QuadratureResult
import com.example.physics.math.Vec3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure Kotlin/JVM kinematics laboratory facade composing EF-6A [Kinematics] and EF-2 [Quadrature]
 * to power all 20 concepts of Branch `M`, Group **`M-A`** (`M1–M20`).
 *
 * Strictly offline and independent of Android/Compose. All quantities are SI unless noted.
 */
data class MotionPoint2D(
  val tS: Double,
  val xM: Double,
  val yM: Double,
  val zM: Double = 0.0,
)

data class GraphCurveSample(
  val tS: Double,
  val xM: Double,
  val vMPerS: Double,
  val aMPerS2: Double,
  val cumulativeDistanceM: Double,
)

data class MotionSnapshot(
  val tProbeS: Double,
  val tMaxS: Double,
  val samples: List<GraphCurveSample>,
  val trajectory2D: List<MotionPoint2D>,
  val comparisonTrajectory2D: List<MotionPoint2D> = emptyList(),
  val metrics: List<LabMetricValue>,
  val regimeLabel: String,
  val interpretation: String,
  val edgeNote: String? = null,
  val origin: SolutionOrigin = SolutionOrigin.EXACT_ANALYTICAL,
)

data class LabMetricValue(
  val label: String,
  val value: Double,
  val unit: String,
  val precision: Int = 2,
  val isHighlight: Boolean = false,
)

data class DistanceDisplacementParams(
  val outDistanceM: Double = 60.0,
  val returnDistanceM: Double = 25.0,
  val lateralOffsetM: Double = 0.0,
  val durationS: Double = 10.0,
)

data class LinearKinematicsParams(
  val x0M: Double = 0.0,
  val v0MPerS: Double = 4.0,
  val accelMPerS2: Double = 2.0,
  val jerkMPerS3: Double = 0.4,
  val waveAmpM: Double = 12.0,
  val waveFreqHz: Double = 0.2,
  val tMaxS: Double = 10.0,
  val tProbeS: Double = 5.0,
)

data class RelativeMotionParams(
  val bodySpeedMPerS: Double = 6.0,
  val bodyAngleDeg: Double = 90.0,
  val frameSpeedMPerS: Double = 3.0,
  val frameAngleDeg: Double = 0.0,
  val riverWidthM: Double = 60.0,
  val tMaxS: Double = 15.0,
  val tProbeS: Double = 6.0,
)

data class MultiDKinematicsParams(
  val r0XM: Double = 0.0,
  val r0YM: Double = 2.0,
  val v0XMPerS: Double = 8.0,
  val v0YMPerS: Double = 10.0,
  val aXMPerS2: Double = -1.0,
  val aYMPerS2: Double = -3.0,
  val helixRadiusM: Double = 6.0,
  val helixOmegaRadPerS: Double = 1.2,
  val helixVzMPerS: Double = 2.0,
  val tMaxS: Double = 8.0,
  val tProbeS: Double = 4.0,
)

data class ProjectileLabParams(
  val launchSpeedMPerS: Double = 24.0,
  val launchAngleDeg: Double = 42.0,
  val launchHeightM: Double = 0.0,
  val gravityMPerS2: Double = MechanicsUnits.DEFAULT_GRAVITY_M_S2,
  val massKg: Double = 1.0,
  val quadraticDragCoeffKgPerM: Double = 0.04,
  val compareDrag: Boolean = true,
  val compareComplementary: Boolean = true,
  val tProbeFraction: Double = 0.5,
)

data class CircularLabParams(
  val radiusM: Double = 4.0,
  val omega0RadPerS: Double = 1.6,
  val alphaRadPerS2: Double = 0.45,
  val tMaxS: Double = 6.0,
  val tProbeS: Double = 2.5,
)

data class PolarLabParams(
  val r0M: Double = 3.0,
  val rDotMPerS: Double = 0.6,
  val rDDotMPerS2: Double = 0.15,
  val theta0Deg: Double = 20.0,
  val thetaDotRadPerS: Double = 1.2,
  val thetaDDotRadPerS2: Double = 0.25,
  val tMaxS: Double = 6.0,
  val tProbeS: Double = 2.0,
)

data class PolarSnapshot(
  val polar: PolarKinematicsResult,
  val tProbeS: Double,
  val tMaxS: Double,
  val spiralPath: List<MotionPoint2D>,
  val metrics: List<LabMetricValue>,
  val interpretation: String,
  val edgeNote: String? = null,
)

data class CircularSnapshot(
  val polar: PolarKinematicsResult,
  val tProbeS: Double,
  val tMaxS: Double,
  val path: List<MotionPoint2D>,
  val totalAccelMPerS2: Double,
  val accelLagDeg: Double,
  val periodS: Double?,
  val frequencyHz: Double,
  val arcLengthM: Double,
  val metrics: List<LabMetricValue>,
  val interpretation: String,
  val edgeNote: String? = null,
)

data class SuvatEvaluation(
  val xM: Double,
  val vMPerS: Double,
  val displacementM: Double,
  val speedFromDispMPerS: Double?,
  val averageVelocityMPerS: Double,
  val unreachableDetail: String? = null,
)

object KinematicsLabEngine {

  private const val DEFAULT_SAMPLES = 65

  /** M1 — Distance vs displacement along a piecewise outbound-then-return path with optional lateral leg. */
  fun evaluateDistanceDisplacement(params: DistanceDisplacementParams): MechanicsResult<MotionSnapshot> {
    if (!params.outDistanceM.isFinite() || !params.returnDistanceM.isFinite() ||
      !params.lateralOffsetM.isFinite() || !params.durationS.isFinite() ||
      params.outDistanceM < 0.0 || params.returnDistanceM < 0.0 || params.durationS <= 0.0
    ) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Distances must be >= 0 and duration > 0"))
    }
    val dOut = params.outDistanceM
    val dRet = params.returnDistanceM
    val dLat = params.lateralOffsetM
    val totalDist = dOut + abs(dLat) + dRet
    val netX = dOut - dRet
    val netY = dLat
    val netMag = hypot(netX, netY)
    val ratio = if (totalDist > 1e-12) netMag / totalDist else 1.0

    val p0 = MotionPoint2D(0.0, 0.0, 0.0)
    val p1 = MotionPoint2D(params.durationS * 0.4, dOut, 0.0)
    val p2 = MotionPoint2D(params.durationS * 0.65, dOut, dLat)
    val p3 = MotionPoint2D(params.durationS, netX, netY)
    val path = listOf(p0, p1, p2, p3)
    val straightLine = listOf(p0, p3)

    val curve = listOf(
      GraphCurveSample(0.0, 0.0, 0.0, 0.0, 0.0),
      GraphCurveSample(p1.tS, dOut, dOut / p1.tS, 0.0, dOut),
      GraphCurveSample(p2.tS, dOut, abs(dLat) / (p2.tS - p1.tS), 0.0, dOut + abs(dLat)),
      GraphCurveSample(p3.tS, netX, if (p3.tS > p2.tS) dRet / (p3.tS - p2.tS) else 0.0, 0.0, totalDist),
    )

    val edge = when {
      netMag < 1e-9 && totalDist > 0.0 -> "Closed loop: net displacement is zero despite positive distance travelled."
      abs(ratio - 1.0) < 1e-6 -> "Straight unidirectional path: |Δr| equals total distance d."
      else -> null
    }
    return MechanicsResult.Ok(
      MotionSnapshot(
        tProbeS = params.durationS,
        tMaxS = params.durationS,
        samples = curve,
        trajectory2D = path,
        comparisonTrajectory2D = straightLine,
        metrics = listOf(
          LabMetricValue("Distance (d)", totalDist, "m", 2, isHighlight = true),
          LabMetricValue("Displacement |Δr|", netMag, "m", 2, isHighlight = true),
          LabMetricValue("Net Δx", netX, "m", 2),
          LabMetricValue("Net Δy", netY, "m", 2),
          LabMetricValue("Straightness |Δr|/d", ratio, "", 3),
          LabMetricValue("Avg Speed", totalDist / params.durationS, "m/s", 2),
          LabMetricValue("Avg |Velocity|", netMag / params.durationS, "m/s", 2),
        ),
        regimeLabel = if (dRet > 0.0 || abs(dLat) > 1e-6) "REVERSAL / 2D PATH" else "UNIDIRECTIONAL",
        interpretation = "Path length accumulates every segment magnitude (scalar ≥ 0); displacement connects only start to finish (vector). Always d ≥ |Δr|.",
        edgeNote = edge,
      ),
    )
  }

  /**
   * M2, M3, M4, M5, M6, M7, M8, M9, M11 — Unified 1D kinematics evaluator reusing EF-6A [Kinematics]
   * and EF-2 [Quadrature.adaptiveSimpson] for exact signed displacement and distance integrals.
   */
  fun evaluateLinearMotion(
    conceptId: String,
    params: LinearKinematicsParams,
  ): MechanicsResult<MotionSnapshot> {
    if (!params.x0M.isFinite() || !params.v0MPerS.isFinite() || !params.accelMPerS2.isFinite() ||
      !params.jerkMPerS3.isFinite() || !params.waveAmpM.isFinite() || !params.waveFreqHz.isFinite() ||
      !params.tMaxS.isFinite() || params.tMaxS <= 0.0 || !params.tProbeS.isFinite()
    ) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Linear kinematics parameters must be finite with tMaxS > 0"))
    }
    val tProbe = params.tProbeS.coerceIn(0.0, params.tMaxS)
    val tMax = params.tMaxS

    val posFn: (Double) -> Vec3 = when (conceptId) {
      "M4" -> { t -> Vec3(params.x0M + params.v0MPerS * t, 0.0, 0.0) }
      "M5" -> { t ->
        val omega = 2.0 * PI * params.waveFreqHz
        Vec3(params.x0M + params.v0MPerS * t + params.waveAmpM * sin(omega * t), 0.0, 0.0)
      }
      "M3" -> { t ->
        Vec3(
          params.x0M + params.v0MPerS * t + 0.5 * params.accelMPerS2 * t * t +
            (params.jerkMPerS3 / 6.0) * t * t * t,
          0.0,
          0.0,
        )
      }
      "M11" -> { t ->
        val g = MechanicsUnits.DEFAULT_GRAVITY_M_S2
        Vec3(0.0, params.x0M + params.v0MPerS * t - 0.5 * g * t * t, 0.0)
      }
      else -> { t ->
        Vec3(params.x0M + params.v0MPerS * t + 0.5 * params.accelMPerS2 * t * t, 0.0, 0.0)
      }
    }

    val sampled = when (
      val r = Kinematics.sampleParametricTrajectory(0.0, tMax, DEFAULT_SAMPLES, posFn)
    ) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }

    val samples = sampled.map { s ->
      val coord = if (conceptId == "M11") s.positionM.y else s.positionM.x
      val vel = if (conceptId == "M11") s.velocityMPerS.y else s.velocityMPerS.x
      val acc = if (conceptId == "M11") s.accelerationMPerS2.y else s.accelerationMPerS2.x
      GraphCurveSample(s.timeS, coord, vel, acc, s.cumulativeDistanceM)
    }

    val traj = samples.map { s ->
      if (conceptId == "M11") MotionPoint2D(s.tS, 0.0, s.xM) else MotionPoint2D(s.tS, s.xM, 0.0)
    }

    val probe = sampleAt(samples, tProbe)
    val start = samples.first()
    val netDisp = probe.xM - start.xM
    val avgVel = if (tProbe > 1e-9) netDisp / tProbe else probe.vMPerS
    val avgSpeed = if (tProbe > 1e-9) probe.cumulativeDistanceM / tProbe else abs(probe.vMPerS)
    val avgAcc = if (tProbe > 1e-9) (probe.vMPerS - start.vMPerS) / tProbe else probe.aMPerS2

    val velArea = when (
      val q = Quadrature.adaptiveSimpson({ t -> interpolateVelocity(samples, t) }, 0.0, tProbe, 1e-6, 1e-5)
    ) {
      is QuadratureResult.Succeeded -> q.value
      is QuadratureResult.Failed -> netDisp
    }
    val accArea = when (
      val q = Quadrature.adaptiveSimpson({ t -> interpolateAccel(samples, t) }, 0.0, tProbe, 1e-6, 1e-5)
    ) {
      is QuadratureResult.Succeeded -> q.value
      is QuadratureResult.Failed -> probe.vMPerS - start.vMPerS
    }

    val g = MechanicsUnits.DEFAULT_GRAVITY_M_S2
    val metrics = ArrayList<LabMetricValue>(8)
    var regime = "CONSTANT ACCEL"
    var interp = "Instantaneous velocity v = dx/dt and acceleration a = dv/dt link position, velocity, and acceleration histories."
    var edge: String? = null

    when (conceptId) {
      "M2" -> {
        metrics.add(LabMetricValue("Inst. Velocity v", probe.vMPerS, "m/s", 2, true))
        metrics.add(LabMetricValue("Inst. Speed |v|", abs(probe.vMPerS), "m/s", 2, true))
        metrics.add(LabMetricValue("Avg Velocity", avgVel, "m/s", 2))
        metrics.add(LabMetricValue("Avg Speed", avgSpeed, "m/s", 2))
        metrics.add(LabMetricValue("Displacement Δx", netDisp, "m", 2))
        metrics.add(LabMetricValue("Distance d", probe.cumulativeDistanceM, "m", 2))
        regime = if (probe.vMPerS >= 0.0) "POSITIVE VELOCITY" else "NEGATIVE VELOCITY"
        interp = "Average velocity Δx/Δt tracks the secant slope on x(t); instantaneous velocity is the tangent slope at t = probe."
        if (abs(avgSpeed - abs(avgVel)) > 1e-2) edge = "Direction reversal occurred: average speed exceeds |average velocity|."
      }
      "M3" -> {
        val avProd = probe.aMPerS2 * probe.vMPerS
        metrics.add(LabMetricValue("Inst. Accel a(t)", probe.aMPerS2, "m/s²", 2, true))
        metrics.add(LabMetricValue("Avg Accel Δv/Δt", avgAcc, "m/s²", 2))
        metrics.add(LabMetricValue("Jerk j = da/dt", params.jerkMPerS3, "m/s³", 2))
        metrics.add(LabMetricValue("Velocity v(t)", probe.vMPerS, "m/s", 2, true))
        metrics.add(LabMetricValue("Position x(t)", probe.xM, "m", 2))
        metrics.add(LabMetricValue("a·v product", avProd, "m²/s³", 2))
        regime = when {
          abs(probe.aMPerS2) < 1e-4 -> "ZERO ACCEL"
          avProd > 0.0 -> "SPEEDING UP"
          avProd < 0.0 -> "SLOWING DOWN"
          else -> "AT REST (INST.)"
        }
        interp = "Speed increases whenever a and v share the same sign (a·v > 0), regardless of whether a is positive or negative."
      }
      "M4" -> {
        metrics.add(LabMetricValue("Position x(t)", probe.xM, "m", 2, true))
        metrics.add(LabMetricValue("Constant v", params.v0MPerS, "m/s", 2, true))
        metrics.add(LabMetricValue("Displacement Δx", netDisp, "m", 2))
        metrics.add(LabMetricValue("Acceleration a", 0.0, "m/s²", 2))
        metrics.add(LabMetricValue("Initial x₀", params.x0M, "m", 2))
        regime = if (abs(params.v0MPerS) < 1e-6) "STATIC REST" else "UNIFORM (a = 0)"
        interp = "Zero acceleration yields linear x(t) = x₀ + v t and flat v(t); equal displacements occur in equal time intervals."
      }
      "M5" -> {
        val turningPoints = countVelocitySignChanges(samples)
        metrics.add(LabMetricValue("Position x(t)", probe.xM, "m", 2, true))
        metrics.add(LabMetricValue("Inst. v(t)", probe.vMPerS, "m/s", 2, true))
        metrics.add(LabMetricValue("Inst. a(t)", probe.aMPerS2, "m/s²", 2))
        metrics.add(LabMetricValue("Distance d", probe.cumulativeDistanceM, "m", 2))
        metrics.add(LabMetricValue("Displacement Δx", netDisp, "m", 2))
        metrics.add(LabMetricValue("Turning Points", turningPoints.toDouble(), "", 0))
        regime = if (turningPoints > 0) "OSCILLATORY / REVERSING" else "NON-UNIFORM"
        interp = "Time-varying acceleration curves x(t) nonlinearly; instantaneous kinematics require differentiation/integration rather than constant-a SUVAT."
        if (turningPoints > 0) edge = "Detected $turningPoints velocity sign reversal(s) over [0, ${fmt(tMax)} s]."
      }
      "M6" -> {
        metrics.add(LabMetricValue("x(t_probe)", probe.xM, "m", 2, true))
        metrics.add(LabMetricValue("Tangent Slope v", probe.vMPerS, "m/s", 2, true))
        metrics.add(LabMetricValue("Secant Slope v_avg", avgVel, "m/s", 2))
        metrics.add(LabMetricValue("Curvature a(t)", probe.aMPerS2, "m/s²", 2))
        metrics.add(LabMetricValue("Δx from t=0", netDisp, "m", 2))
        regime = if (probe.aMPerS2 > 1e-5) "CONCAVE UP (a > 0)" else if (probe.aMPerS2 < -1e-5) "CONCAVE DOWN (a < 0)" else "LINEAR"
        interp = "On an x–t graph, slope equals velocity and concavity sign matches acceleration."
      }
      "M7" -> {
        metrics.add(LabMetricValue("v(t_probe)", probe.vMPerS, "m/s", 2, true))
        metrics.add(LabMetricValue("Signed Area ∫v dt", velArea, "m", 2, true))
        metrics.add(LabMetricValue("Exact Δx", netDisp, "m", 2))
        metrics.add(LabMetricValue("Distance ∫|v|dt", probe.cumulativeDistanceM, "m", 2))
        metrics.add(LabMetricValue("Slope dv/dt = a", probe.aMPerS2, "m/s²", 2))
        regime = if (probe.cumulativeDistanceM > abs(netDisp) + 1e-2) "SIGNED AREA CANCELLATION" else "MONOTONIC MOTION"
        interp = "Signed area under v–t equals displacement Δx; total unsigned area equals distance d; slope equals acceleration."
      }
      "M8" -> {
        metrics.add(LabMetricValue("a(t_probe)", probe.aMPerS2, "m/s²", 2, true))
        metrics.add(LabMetricValue("Area ∫a dt = Δv", accArea, "m/s", 2, true))
        metrics.add(LabMetricValue("v(t_probe) = v₀+Δv", probe.vMPerS, "m/s", 2, true))
        metrics.add(LabMetricValue("Initial v₀", start.vMPerS, "m/s", 2))
        metrics.add(LabMetricValue("Position x(t)", probe.xM, "m", 2))
        regime = if (abs(params.accelMPerS2) < 1e-6) "ZERO AREA" else "CONSTANT IMPULSE RATE"
        interp = "Area under a–t gives the velocity change Δv only; initial velocity v₀ is required to determine absolute v(t)."
      }
      "M9" -> {
        val suvat = evaluateSuvat(params.x0M, params.v0MPerS, params.accelMPerS2, tProbe, netDisp)
        metrics.add(LabMetricValue("v = v₀ + a t", suvat.vMPerS, "m/s", 2, true))
        metrics.add(LabMetricValue("Δx = v₀t + ½at²", suvat.displacementM, "m", 2, true))
        metrics.add(LabMetricValue("v² check √(v₀²+2aΔx)", suvat.speedFromDispMPerS ?: Double.NaN, "m/s", 2))
        metrics.add(LabMetricValue("Avg v = ½(v₀+v)", suvat.averageVelocityMPerS, "m/s", 2))
        metrics.add(LabMetricValue("x(t) = x₀ + Δx", suvat.xM, "m", 2))
        regime = "EXACT SUVAT"
        interp = "The four SUVAT equations are algebraically equivalent consequences of constant acceleration a = const."
        edge = suvat.unreachableDetail ?: "Valid strictly when acceleration a is constant across the entire interval."
      }
      "M11" -> {
        val tApex = if (params.v0MPerS > 0.0) params.v0MPerS / g else 0.0
        val yApex = params.x0M + params.v0MPerS * tApex - 0.5 * g * tApex * tApex
        val tGround = if (params.x0M >= 0.0) (params.v0MPerS + sqrt(params.v0MPerS * params.v0MPerS + 2.0 * g * params.x0M)) / g else Double.NaN
        metrics.add(LabMetricValue("Height y(t)", probe.xM, "m", 2, true))
        metrics.add(LabMetricValue("Vertical v_y(t)", probe.vMPerS, "m/s", 2, true))
        metrics.add(LabMetricValue("Max Height y_max", yApex, "m", 2))
        metrics.add(LabMetricValue("Time to Apex", tApex, "s", 2))
        if (tGround.isFinite()) metrics.add(LabMetricValue("Ground Hit Time", tGround, "s", 2))
        metrics.add(LabMetricValue("Gravity a_y", -g, "m/s²", 2))
        regime = when {
          abs(probe.vMPerS) < 0.25 -> "NEAR APEX (v_y ≈ 0)"
          probe.vMPerS > 0.0 -> "ASCENDING"
          else -> "FALLING"
        }
        interp = "1D vertical free fall keeps constant downward acceleration −g throughout ascent, instantaneous stop at apex, and descent."
        edge = "Vacuum free-fall model; ignores air drag. Negative y indicates descent below y = 0."
      }
      else -> Unit
    }

    return MechanicsResult.Ok(
      MotionSnapshot(
        tProbeS = tProbe,
        tMaxS = tMax,
        samples = samples,
        trajectory2D = traj,
        metrics = metrics,
        regimeLabel = regime,
        interpretation = interp,
        edgeNote = edge,
        origin = SolutionOrigin.EXACT_ANALYTICAL,
      ),
    )
  }

  /** Helper wrapping EF-6A [Kinematics.uniformAcceleration] and [Kinematics.speedFromDisplacement1D]. */
  fun evaluateSuvat(
    x0M: Double,
    v0MPerS: Double,
    accelMPerS2: Double,
    tS: Double,
    targetDeltaXM: Double,
  ): SuvatEvaluation {
    val ua = (Kinematics.uniformAcceleration(Vec3(x0M, 0.0, 0.0), Vec3(v0MPerS, 0.0, 0.0), Vec3(accelMPerS2, 0.0, 0.0), tS) as MechanicsResult.Ok).value
    val speedRes = Kinematics.speedFromDisplacement1D(v0MPerS, accelMPerS2, targetDeltaXM)
    return SuvatEvaluation(
      xM = ua.positionM.x,
      vMPerS = ua.velocityMPerS.x,
      displacementM = ua.displacementM.x,
      speedFromDispMPerS = (speedRes as? MechanicsResult.Ok)?.value,
      averageVelocityMPerS = 0.5 * (v0MPerS + ua.velocityMPerS.x),
      unreachableDetail = (speedRes as? MechanicsResult.Err)?.failure?.toString(),
    )
  }

  /** M10 — Galilean relative motion `v_{A/G} = v_{A/B} + v_{B/G}` using [Kinematics.relativeVector]. */
  fun evaluateRelativeMotion(params: RelativeMotionParams): MechanicsResult<MotionSnapshot> {
    if (!params.bodySpeedMPerS.isFinite() || params.bodySpeedMPerS < 0.0 ||
      !params.frameSpeedMPerS.isFinite() || params.frameSpeedMPerS < 0.0 ||
      !params.riverWidthM.isFinite() || params.riverWidthM <= 0.0 ||
      !params.tMaxS.isFinite() || params.tMaxS <= 0.0
    ) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Speeds must be >= 0, width and tMax > 0"))
    }
    val thA = params.bodyAngleDeg * PI / 180.0
    val thB = params.frameAngleDeg * PI / 180.0
    val vARelFrame = Vec3(params.bodySpeedMPerS * cos(thA), params.bodySpeedMPerS * sin(thA), 0.0)
    val vFrameGround = Vec3(params.frameSpeedMPerS * cos(thB), params.frameSpeedMPerS * sin(thB), 0.0)
    val vAGround = vARelFrame + vFrameGround
    // Verify consistency via Kinematics.relativeVector: v_{A/F} = v_A - v_F
    val check = when (val r = Kinematics.relativeVector(vAGround, vFrameGround)) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val tCross = if (vAGround.y > 1e-6) params.riverWidthM / vAGround.y else Double.POSITIVE_INFINITY
    val drift = if (tCross.isFinite()) vAGround.x * tCross else Double.POSITIVE_INFINITY
    val tEnd = if (tCross.isFinite()) minOf(params.tMaxS, tCross) else params.tMaxS
    val tProbe = params.tProbeS.coerceIn(0.0, tEnd)

    val groundPath = List(DEFAULT_SAMPLES) { i ->
      val t = tEnd * i / (DEFAULT_SAMPLES - 1)
      MotionPoint2D(t, vAGround.x * t, vAGround.y * t)
    }
    val framePath = List(DEFAULT_SAMPLES) { i ->
      val t = tEnd * i / (DEFAULT_SAMPLES - 1)
      MotionPoint2D(t, check.x * t, check.y * t)
    }
    val samples = groundPath.map { p ->
      GraphCurveSample(p.tS, hypot(p.xM, p.yM), vAGround.magnitude(), 0.0, vAGround.magnitude() * p.tS)
    }
    val canReachOpposite = vAGround.y > 1e-6
    val edge = when {
      !canReachOpposite -> "Net y-velocity ≤ 0: swimmer/boat cannot reach the opposite bank."
      abs(vAGround.x) < 1e-2 -> "Zero drift heading: ground path crosses straight across."
      else -> null
    }
    return MechanicsResult.Ok(
      MotionSnapshot(
        tProbeS = tProbe,
        tMaxS = tEnd,
        samples = samples,
        trajectory2D = groundPath,
        comparisonTrajectory2D = framePath,
        metrics = listOf(
          LabMetricValue("Ground Speed |v_A/G|", vAGround.magnitude(), "m/s", 2, true),
          LabMetricValue("Ground Bearing", atan2(vAGround.y, vAGround.x) * 180.0 / PI, "deg", 1),
          LabMetricValue("Relative |v_A/F|", check.magnitude(), "m/s", 2),
          LabMetricValue("Crossing Time", if (tCross.isFinite()) tCross else Double.NaN, "s", 2, true),
          LabMetricValue("Downstream Drift", if (drift.isFinite()) drift else Double.NaN, "m", 2),
          LabMetricValue("Frame v_x", vFrameGround.x, "m/s", 2),
        ),
        regimeLabel = if (canReachOpposite) "GALILEAN CROSSING" else "NO CROSSING (v_y ≤ 0)",
        interpretation = "Solid emerald shows the ground-frame path; dashed cyan shows motion relative to the moving medium. Galilean addition holds for speeds ≪ c.",
        edgeNote = edge,
      ),
    )
  }

  /** M12 (2D constant-accel vector motion) and M13 (3D parametric helix). */
  fun evaluateMultiDMotion(conceptId: String, params: MultiDKinematicsParams): MechanicsResult<MotionSnapshot> {
    if (!params.tMaxS.isFinite() || params.tMaxS <= 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("tMaxS must be > 0"))
    }
    val tProbe = params.tProbeS.coerceIn(0.0, params.tMaxS)

    return if (conceptId == "M13") {
      val fn: (Double) -> Vec3 = { t ->
        val th = params.helixOmegaRadPerS * t
        Vec3(params.helixRadiusM * cos(th), params.helixRadiusM * sin(th), params.helixVzMPerS * t)
      }
      val sampled = when (val r = Kinematics.sampleParametricTrajectory(0.0, params.tMaxS, DEFAULT_SAMPLES, fn)) {
        is MechanicsResult.Ok -> r.value
        is MechanicsResult.Err -> return r
      }
      val path3D = sampled.map { MotionPoint2D(it.timeS, it.positionM.x, it.positionM.y, it.positionM.z) }
      val shadow = sampled.map { MotionPoint2D(it.timeS, it.positionM.x, it.positionM.y, 0.0) }
      val curves = sampled.map { GraphCurveSample(it.timeS, it.positionM.magnitude(), it.speedMPerS, it.accelerationMPerS2.magnitude(), it.cumulativeDistanceM) }
      val sp = sampled.minByOrNull { abs(it.timeS - tProbe) }!!
      val pitch = if (abs(params.helixOmegaRadPerS) > 1e-6) abs(params.helixVzMPerS) * 2.0 * PI / abs(params.helixOmegaRadPerS) else 0.0
      MechanicsResult.Ok(
        MotionSnapshot(
          tProbeS = tProbe,
          tMaxS = params.tMaxS,
          samples = curves,
          trajectory2D = path3D,
          comparisonTrajectory2D = shadow,
          metrics = listOf(
            LabMetricValue("Radius |r(t)|", sp.positionM.magnitude(), "m", 2, true),
            LabMetricValue("3D Speed |v|", sp.speedMPerS, "m/s", 2, true),
            LabMetricValue("3D |a|", sp.accelerationMPerS2.magnitude(), "m/s²", 2),
            LabMetricValue("Arc Length s", sp.cumulativeDistanceM, "m", 2),
            LabMetricValue("Height z(t)", sp.positionM.z, "m", 2),
            LabMetricValue("Helix Pitch", pitch, "m", 2),
          ),
          regimeLabel = "3D ISOMETRIC HELIX",
          interpretation = "Orthogonal (x, y, z) components evolve independently; dashed ellipse shows the xy-plane projection (shadow).",
          edgeNote = "Helical path combines uniform circular motion in x–y with constant drift v_z along z.",
          origin = SolutionOrigin.NUMERICAL_APPROXIMATION,
        ),
      )
    } else {
      val r0 = Vec3(params.r0XM, params.r0YM, 0.0)
      val v0 = Vec3(params.v0XMPerS, params.v0YMPerS, 0.0)
      val acc = Vec3(params.aXMPerS2, params.aYMPerS2, 0.0)
      val samples = ArrayList<GraphCurveSample>(DEFAULT_SAMPLES)
      val traj = ArrayList<MotionPoint2D>(DEFAULT_SAMPLES)
      var cumDist = 0.0
      var prev = r0
      for (i in 0 until DEFAULT_SAMPLES) {
        val t = params.tMaxS * i / (DEFAULT_SAMPLES - 1)
        val ua = when (val r = Kinematics.uniformAcceleration(r0, v0, acc, t)) {
          is MechanicsResult.Ok -> r.value
          is MechanicsResult.Err -> return r
        }
        if (i > 0) cumDist += ua.positionM.distanceTo(prev)
        prev = ua.positionM
        traj.add(MotionPoint2D(t, ua.positionM.x, ua.positionM.y))
        samples.add(GraphCurveSample(t, ua.positionM.magnitude(), ua.speedMPerS, acc.magnitude(), cumDist))
      }
      val uaP = (Kinematics.uniformAcceleration(r0, v0, acc, tProbe) as MechanicsResult.Ok).value
      val vHat = if (uaP.speedMPerS > 1e-9) uaP.velocityMPerS / uaP.speedMPerS else Vec3.ZERO
      val aPar = acc.dot(vHat)
      val aPerp = sqrt((acc.magnitudeSquared() - aPar * aPar).coerceAtLeast(0.0))
      MechanicsResult.Ok(
        MotionSnapshot(
          tProbeS = tProbe,
          tMaxS = params.tMaxS,
          samples = samples,
          trajectory2D = traj,
          metrics = listOf(
            LabMetricValue("x(t)", uaP.positionM.x, "m", 2),
            LabMetricValue("y(t)", uaP.positionM.y, "m", 2),
            LabMetricValue("Speed |v|", uaP.speedMPerS, "m/s", 2, true),
            LabMetricValue("v_x", uaP.velocityMPerS.x, "m/s", 2),
            LabMetricValue("v_y", uaP.velocityMPerS.y, "m/s", 2),
            LabMetricValue("a_∥ (speeding)", aPar, "m/s²", 2, true),
            LabMetricValue("a_⊥ (turning)", aPerp, "m/s²", 2),
            LabMetricValue("Path Length", samples.last().cumulativeDistanceM, "m", 2),
          ),
          regimeLabel = "2D VECTOR KINEMATICS",
          interpretation = "Horizontal and vertical motions evolve independently under constant (a_x, a_y). a_∥ changes speed; a_⊥ curves the trajectory.",
        ),
      )
    }
  }

  /** M14 (projectile + vacuum vs drag), M15 (horizontal cliff launch), M16 (oblique + complementary angle). */
  fun evaluateProjectile(conceptId: String, params: ProjectileLabParams): MechanicsResult<MotionSnapshot> {
    val angleDeg = if (conceptId == "M15") 0.0 else params.launchAngleDeg.coerceIn(0.0, 90.0)
    val launchY = if (conceptId == "M15") params.launchHeightM.coerceAtLeast(1.0) else params.launchHeightM.coerceAtLeast(0.0)
    val angleRad = angleDeg * PI / 180.0

    val vac = when (
      val r = Kinematics.projectileVacuum(
        launchSpeedMPerS = params.launchSpeedMPerS,
        launchAngleRad = angleRad,
        launchPositionM = Vec3(0.0, launchY, 0.0),
        landingHeightM = 0.0,
        gravityMPerS2 = params.gravityMPerS2,
        sampleCount = DEFAULT_SAMPLES,
      )
    ) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }

    var compPts: List<MotionPoint2D> = emptyList()
    val metrics = ArrayList<LabMetricValue>(8)
    var regime = "EXACT VACUUM"
    var interp = "Horizontal velocity remains constant while vertical motion undergoes constant acceleration −g."
    var edge: String? = null
    var origin = SolutionOrigin.EXACT_ANALYTICAL

    metrics.add(LabMetricValue("Range R", vac.horizontalRangeM, "m", 2, true))
    metrics.add(LabMetricValue("Max Height", vac.maxHeightM, "m", 2, true))
    metrics.add(LabMetricValue("Flight Time T", vac.timeOfFlightS, "s", 2))
    metrics.add(LabMetricValue("Time to Apex", vac.timeToApexS, "s", 2))
    metrics.add(LabMetricValue("Impact Speed", vac.impactSpeedMPerS, "m/s", 2))

    when (conceptId) {
      "M14" -> {
        if (params.compareDrag && params.quadraticDragCoeffKgPerM > 0.0) {
          val drag = Kinematics.projectileWithQuadraticDrag(
            massKg = params.massKg,
            quadraticDragCoeffKgPerM = params.quadraticDragCoeffKgPerM,
            launchSpeedMPerS = params.launchSpeedMPerS,
            launchAngleRad = angleRad,
            launchPositionM = Vec3(0.0, launchY, 0.0),
            landingHeightM = 0.0,
            gravityMPerS2 = params.gravityMPerS2,
            maxTimeS = maxOf(60.0, vac.timeOfFlightS * 2.5),
            stepS = (vac.timeOfFlightS / 60.0).coerceIn(0.01, 0.25),
          )
          if (drag is MechanicsResult.Ok) {
            val d = drag.value
            compPts = d.samples.map { MotionPoint2D(it.timeS, it.positionM.x, it.positionM.y) }
            val rangeLossPct = if (vac.horizontalRangeM > 1e-6) (1.0 - d.horizontalRangeM / vac.horizontalRangeM) * 100.0 else 0.0
            metrics.add(LabMetricValue("Drag Range", d.horizontalRangeM, "m", 2))
            metrics.add(LabMetricValue("Range Loss", rangeLossPct, "%", 1))
            regime = "VACUUM VS DRAG"
            interp = "Solid emerald = ideal vacuum parabola; dashed cyan = quadratic drag (F_d = −k|v|v, Dormand–Prince 5(4)). Drag breaks ascent/descent symmetry."
            origin = SolutionOrigin.NUMERICAL_APPROXIMATION
          } else {
            edge = "Drag trajectory exceeded integration window; showing vacuum baseline."
          }
        }
      }
      "M15" -> {
        metrics.add(LabMetricValue("Fall Time √(2h/g)", sqrt(2.0 * launchY / params.gravityMPerS2), "s", 2))
        metrics.add(LabMetricValue("Impact Angle", vac.impactAngleRad * 180.0 / PI, "deg", 1))
        regime = "HORIZONTAL CLIFF"
        interp = "Flight time depends strictly on drop height h, independent of horizontal launch speed v₀."
      }
      "M16" -> {
        val compDeg = 90.0 - angleDeg
        if (params.compareComplementary && abs(compDeg - angleDeg) > 1.0 && launchY < 1e-6) {
          val comp = Kinematics.projectileVacuum(
            launchSpeedMPerS = params.launchSpeedMPerS,
            launchAngleRad = compDeg * PI / 180.0,
            launchPositionM = Vec3.ZERO,
            landingHeightM = 0.0,
            gravityMPerS2 = params.gravityMPerS2,
            sampleCount = DEFAULT_SAMPLES,
          )
          if (comp is MechanicsResult.Ok) {
            compPts = comp.value.samples.map { MotionPoint2D(it.timeS, it.positionM.x, it.positionM.y) }
            metrics.add(LabMetricValue("Comp. Angle", compDeg, "deg", 0))
            metrics.add(LabMetricValue("Comp. Range", comp.value.horizontalRangeM, "m", 2))
            edge = "Complementary angles (${fmt(angleDeg)}° and ${fmt(compDeg)}°) produce identical level range."
          }
        } else if (launchY > 1e-6) {
          edge = "Elevated launch (y₀ > 0): maximum range occurs below 45° and complementary angles differ."
        }
        regime = "OBLIQUE LAUNCH"
        interp = "On level ground, range R = v₀² sin(2θ)/g peaks at θ = 45°."
      }
    }

    val samples = vac.samples.map { s ->
      GraphCurveSample(s.timeS, s.positionM.y, s.speedMPerS, s.accelerationMPerS2.magnitude(), s.cumulativeDistanceM)
    }
    val vacPts = vac.samples.map { MotionPoint2D(it.timeS, it.positionM.x, it.positionM.y) }
    val tProbe = (vac.timeOfFlightS * params.tProbeFraction).coerceIn(0.0, vac.timeOfFlightS)

    return MechanicsResult.Ok(
      MotionSnapshot(
        tProbeS = tProbe,
        tMaxS = vac.timeOfFlightS,
        samples = samples,
        trajectory2D = vacPts,
        comparisonTrajectory2D = compPts,
        metrics = metrics,
        regimeLabel = regime,
        interpretation = interp,
        edgeNote = edge,
        origin = origin,
      ),
    )
  }

  /** M17 (circular motion), M18 (uniform circular), M19 (non-uniform circular) reusing [Kinematics.circularMotion]. */
  fun evaluateCircular(conceptId: String, params: CircularLabParams): MechanicsResult<CircularSnapshot> {
    if (!params.radiusM.isFinite() || params.radiusM <= 0.0 ||
      !params.omega0RadPerS.isFinite() || !params.alphaRadPerS2.isFinite() ||
      !params.tMaxS.isFinite() || params.tMaxS <= 0.0
    ) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("radiusM > 0, tMaxS > 0, finite angular inputs required"))
    }
    val alpha = if (conceptId == "M18") 0.0 else params.alphaRadPerS2
    val tProbe = params.tProbeS.coerceIn(0.0, params.tMaxS)
    val theta = params.omega0RadPerS * tProbe + 0.5 * alpha * tProbe * tProbe
    val omega = params.omega0RadPerS + alpha * tProbe

    val polar = when (val r = Kinematics.circularMotion(params.radiusM, theta, omega, alpha)) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val path = List(DEFAULT_SAMPLES + 1) { i ->
      val ang = 2.0 * PI * i / DEFAULT_SAMPLES
      MotionPoint2D(ang, params.radiusM * cos(ang), params.radiusM * sin(ang))
    }
    val aTotal = hypot(polar.radialAccelerationMPerS2, polar.transverseAccelerationMPerS2)
    val lagDeg = atan2(abs(polar.transverseAccelerationMPerS2), abs(polar.radialAccelerationMPerS2)) * 180.0 / PI
    val period = if (abs(omega) > 1e-6) 2.0 * PI / abs(omega) else null
    val freq = abs(omega) / (2.0 * PI)
    val arc = params.radiusM * abs(theta)

    val metrics = listOf(
      LabMetricValue("Speed v = ωr", abs(polar.transverseVelocityMPerS), "m/s", 2, true),
      LabMetricValue("Centripetal |a_c|", abs(polar.centripetalAccelerationTermMPerS2), "m/s²", 2, true),
      LabMetricValue("Tangential a_t", polar.transverseAccelerationMPerS2, "m/s²", 2),
      LabMetricValue("Total |a|", aTotal, "m/s²", 2),
      LabMetricValue("Angular ω(t)", omega, "rad/s", 2),
      LabMetricValue("Arc Length s", arc, "m", 2),
      LabMetricValue("Period T", period ?: Double.NaN, "s", 2),
    )
    val interp = when (conceptId) {
      "M18" -> "Constant angular speed ω means zero tangential acceleration; net acceleration points strictly inward (a_c = ω²r = v²/r) perpendicular to v."
      "M19" -> "With α ≠ 0, acceleration tilts off the radial line by ${fmt(lagDeg)}°: a_c changes direction while a_t = αr changes speed."
      else -> "Circular kinematics links angular variables (θ, ω, α) linearly to arc-length quantities (s = rθ, v = rω, a_t = rα)."
    }
    val edge = when {
      abs(omega) < 1e-4 && abs(alpha) < 1e-4 -> "Zero ω and α: particle is stationary on the circle."
      abs(omega) < 1e-4 -> "Momentary reversal/rest: centripetal acceleration vanishes instantaneously while a_t may be nonzero."
      else -> null
    }
    return MechanicsResult.Ok(
      CircularSnapshot(
        polar = polar,
        tProbeS = tProbe,
        tMaxS = params.tMaxS,
        path = path,
        totalAccelMPerS2 = aTotal,
        accelLagDeg = lagDeg,
        periodS = period,
        frequencyHz = freq,
        arcLengthM = arc,
        metrics = metrics,
        interpretation = interp,
        edgeNote = edge,
      ),
    )
  }

  /** M20 — General 2D polar kinematics `(r, θ)` with Coriolis `2ṙθ̇` and centripetal `−rθ̇²` terms. */
  fun evaluatePolar(params: PolarLabParams): MechanicsResult<PolarSnapshot> {
    if (!params.r0M.isFinite() || params.r0M < 0.0 || !params.tMaxS.isFinite() || params.tMaxS <= 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("r0M >= 0 and tMaxS > 0 required"))
    }
    val tProbe = params.tProbeS.coerceIn(0.0, params.tMaxS)
    val theta0 = params.theta0Deg * PI / 180.0
    fun rAt(t: Double): Double = (params.r0M + params.rDotMPerS * t + 0.5 * params.rDDotMPerS2 * t * t).coerceAtLeast(0.0)
    fun rDotAt(t: Double): Double = params.rDotMPerS + params.rDDotMPerS2 * t
    fun thAt(t: Double): Double = theta0 + params.thetaDotRadPerS * t + 0.5 * params.thetaDDotRadPerS2 * t * t
    fun thDotAt(t: Double): Double = params.thetaDotRadPerS + params.thetaDDotRadPerS2 * t

    val rNow = rAt(tProbe)
    val rDotNow = rDotAt(tProbe)
    val rDDotNow = if (rNow <= 1e-9 && rDotNow < 0.0) 0.0 else params.rDDotMPerS2
    val polar = when (
      val r = Kinematics.polarKinematics(
        rM = rNow,
        thetaRad = thAt(tProbe),
        rDotMPerS = rDotNow,
        thetaDotRadPerS = thDotAt(tProbe),
        rDDotMPerS2 = rDDotNow,
        thetaDDotRadPerS2 = params.thetaDDotRadPerS2,
      )
    ) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }

    val spiral = List(DEFAULT_SAMPLES + 1) { i ->
      val t = params.tMaxS * i / DEFAULT_SAMPLES
      val rr = rAt(t)
      val th = thAt(t)
      MotionPoint2D(t, rr * cos(th), rr * sin(th))
    }

    val edge = if (rNow < 1e-4) {
      "Origin singularity approached (r ≈ 0): unit vectors r̂ and θ̂ become undefined at r = 0."
    } else null

    return MechanicsResult.Ok(
      PolarSnapshot(
        polar = polar,
        tProbeS = tProbe,
        tMaxS = params.tMaxS,
        spiralPath = spiral,
        metrics = listOf(
          LabMetricValue("Radius r(t)", polar.rM, "m", 2),
          LabMetricValue("Angle θ(t)", polar.thetaRad * 180.0 / PI, "deg", 1),
          LabMetricValue("v_r = ṙ", polar.radialVelocityMPerS, "m/s", 2),
          LabMetricValue("v_θ = rθ̇", polar.transverseVelocityMPerS, "m/s", 2),
          LabMetricValue("a_r = r̈ − rθ̇²", polar.radialAccelerationMPerS2, "m/s²", 2, true),
          LabMetricValue("a_θ = rθ̈ + 2ṙθ̇", polar.transverseAccelerationMPerS2, "m/s²", 2, true),
          LabMetricValue("Coriolis 2ṙθ̇", polar.coriolisAccelerationTermMPerS2, "m/s²", 2),
          LabMetricValue("Centripetal −rθ̇²", polar.centripetalAccelerationTermMPerS2, "m/s²", 2),
        ),
        interpretation = "Rotating basis vectors (r̂, θ̂) contribute two extra terms beyond r̈ and rθ̈: inward centripetal −rθ̇² and transverse Coriolis 2ṙθ̇.",
        edgeNote = edge,
      ),
    )
  }

  private fun sampleAt(samples: List<GraphCurveSample>, t: Double): GraphCurveSample {
    if (samples.isEmpty()) return GraphCurveSample(0.0, 0.0, 0.0, 0.0, 0.0)
    if (t <= samples.first().tS) return samples.first()
    if (t >= samples.last().tS) return samples.last()
    return GraphCurveSample(
      tS = t,
      xM = interpolate(samples, t) { it.xM },
      vMPerS = interpolate(samples, t) { it.vMPerS },
      aMPerS2 = interpolate(samples, t) { it.aMPerS2 },
      cumulativeDistanceM = interpolate(samples, t) { it.cumulativeDistanceM },
    )
  }

  private fun interpolateVelocity(samples: List<GraphCurveSample>, t: Double): Double =
    interpolate(samples, t) { it.vMPerS }

  private fun interpolateAccel(samples: List<GraphCurveSample>, t: Double): Double =
    interpolate(samples, t) { it.aMPerS2 }

  private fun interpolate(
    samples: List<GraphCurveSample>,
    t: Double,
    selector: (GraphCurveSample) -> Double,
  ): Double {
    if (samples.isEmpty()) return 0.0
    if (t <= samples.first().tS) return selector(samples.first())
    if (t >= samples.last().tS) return selector(samples.last())
    var lo = 0
    var hi = samples.lastIndex
    while (hi - lo > 1) {
      val mid = (lo + hi) ushr 1
      if (samples[mid].tS <= t) lo = mid else hi = mid
    }
    val s0 = samples[lo]
    val s1 = samples[hi]
    val frac = (t - s0.tS) / (s1.tS - s0.tS).coerceAtLeast(1e-12)
    return selector(s0) + frac * (selector(s1) - selector(s0))
  }

  private fun countVelocitySignChanges(samples: List<GraphCurveSample>): Int {
    var count = 0
    var prevSign = 0
    for (s in samples) {
      val sign = when {
        s.vMPerS > 1e-4 -> 1
        s.vMPerS < -1e-4 -> -1
        else -> 0
      }
      if (sign != 0) {
        if (prevSign != 0 && sign != prevSign) count++
        prevSign = sign
      }
    }
    return count
  }

  private fun fmt(value: Double): String = String.format(java.util.Locale.US, "%.1f", value)
}
