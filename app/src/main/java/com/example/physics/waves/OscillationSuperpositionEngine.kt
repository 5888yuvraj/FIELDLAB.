package com.example.physics.waves

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Validated SI parameters for the superposition of two mutually perpendicular simple harmonic
 * motions along the `x` and `y` axes:
 * - `x(t) = Aₓ sin(ωₓ t + φₓ)`
 * - `y(t) = Aᵧ sin(ωᵧ t + φᵧ)`
 *
 * Note: perpendicular superposition is a kinematic combination of two independent oscillators
 * (not necessarily a coupled mechanical system).
 */
data class SuperpositionParameters(
  val amplitudeXM: Double = DEFAULT_AMPLITUDE_X_M,
  val amplitudeYM: Double = DEFAULT_AMPLITUDE_Y_M,
  val omegaXRadPerS: Double = DEFAULT_OMEGA_X_RAD_PER_S,
  val omegaYRadPerS: Double = DEFAULT_OMEGA_Y_RAD_PER_S,
  val phaseXRad: Double = 0.0,
  val phaseYRad: Double = DEFAULT_PHASE_Y_RAD,
) {
  init {
    require(amplitudeXM.isFinite() && amplitudeXM >= 0.0) {
      "Aₓ must be finite and >= 0 m, got $amplitudeXM"
    }
    require(amplitudeYM.isFinite() && amplitudeYM >= 0.0) {
      "Aᵧ must be finite and >= 0 m, got $amplitudeYM"
    }
    require(omegaXRadPerS.isFinite() && omegaXRadPerS > 0.0) {
      "ωₓ must be finite and > 0 rad/s, got $omegaXRadPerS"
    }
    require(omegaYRadPerS.isFinite() && omegaYRadPerS > 0.0) {
      "ωᵧ must be finite and > 0 rad/s, got $omegaYRadPerS"
    }
    require(phaseXRad.isFinite()) { "φₓ must be finite, got $phaseXRad" }
    require(phaseYRad.isFinite()) { "φᵧ must be finite, got $phaseYRad" }
  }

  /** Wrapped phase difference `Δφ = φᵧ − φₓ` in `(−π, π]`. */
  val phaseDifferenceRad: Double
    get() = wrapToMinusPiPi(phaseYRad - phaseXRad)

  companion object {
    const val DEFAULT_AMPLITUDE_X_M: Double = 1.0
    const val DEFAULT_AMPLITUDE_Y_M: Double = 1.0
    const val DEFAULT_OMEGA_X_RAD_PER_S: Double = 2.0
    const val DEFAULT_OMEGA_Y_RAD_PER_S: Double = 2.0
    const val DEFAULT_PHASE_Y_RAD: Double = PI / 2.0

    fun straightLine(
      amplitudeM: Double = 1.0,
      omegaRadPerS: Double = 2.0,
      oppositePhase: Boolean = false,
    ): SuperpositionParameters = SuperpositionParameters(
      amplitudeXM = amplitudeM,
      amplitudeYM = amplitudeM,
      omegaXRadPerS = omegaRadPerS,
      omegaYRadPerS = omegaRadPerS,
      phaseXRad = 0.0,
      phaseYRad = if (oppositePhase) PI else 0.0,
    )

    fun circle(
      amplitudeM: Double = 1.0,
      omegaRadPerS: Double = 2.0,
      clockwise: Boolean = true,
    ): SuperpositionParameters = SuperpositionParameters(
      amplitudeXM = amplitudeM,
      amplitudeYM = amplitudeM,
      omegaXRadPerS = omegaRadPerS,
      omegaYRadPerS = omegaRadPerS,
      phaseXRad = 0.0,
      phaseYRad = if (clockwise) PI / 2.0 else -PI / 2.0,
    )

    fun ellipse(): SuperpositionParameters = SuperpositionParameters(
      amplitudeXM = 1.2,
      amplitudeYM = 0.7,
      omegaXRadPerS = 2.0,
      omegaYRadPerS = 2.0,
      phaseXRad = 0.0,
      phaseYRad = 50.0 * PI / 180.0,
    )

    /** Classic origin-crossing figure-eight (`1:2`, `φₓ = 0, φᵧ = 0`). */
    fun figureEight(): SuperpositionParameters = SuperpositionParameters(
      amplitudeXM = 1.0,
      amplitudeYM = 1.0,
      omegaXRadPerS = 1.0,
      omegaYRadPerS = 2.0,
      phaseXRad = 0.0,
      phaseYRad = 0.0,
    )

    /** Representative tilted `1:2` Lissajous pattern (`φᵧ = 45°`). */
    fun lissajous1To2(): SuperpositionParameters = SuperpositionParameters(
      amplitudeXM = 1.0,
      amplitudeYM = 1.0,
      omegaXRadPerS = 1.0,
      omegaYRadPerS = 2.0,
      phaseXRad = 0.0,
      phaseYRad = 45.0 * PI / 180.0,
    )

    /** Representative `2:3` Lissajous pattern (`φᵧ = 90°`). */
    fun lissajous2To3(): SuperpositionParameters = SuperpositionParameters(
      amplitudeXM = 1.0,
      amplitudeYM = 1.0,
      omegaXRadPerS = 2.0,
      omegaYRadPerS = 3.0,
      phaseXRad = 0.0,
      phaseYRad = PI / 2.0,
    )

    /** Non-closing quasiperiodic case using an irrational frequency ratio (`√2 : 1`). */
    fun quasiperiodicSqrt2(): SuperpositionParameters = SuperpositionParameters(
      amplitudeXM = 1.0,
      amplitudeYM = 1.0,
      omegaXRadPerS = kotlin.math.sqrt(2.0),
      omegaYRadPerS = 1.0,
      phaseXRad = 0.0,
      phaseYRad = PI / 3.0,
    )

    internal fun wrapToMinusPiPi(angleRad: Double): Double {
      var a = angleRad
      while (a <= -PI) a += 2.0 * PI
      while (a > PI) a -= 2.0 * PI
      return if (a == 0.0) 0.0 else a
    }
  }
}

/** Whether the resulting 2D trajectory closes periodically or fills space quasiperiodically. */
enum class SuperpositionPeriodicity {
  CLOSED_PERIODIC,
  OPEN_QUASIPERIODIC,
  ONE_DIMENSIONAL_AXIS,
  STATIC_POINT,
}

/** Qualitative geometric family of the resulting `x-y` trajectory. */
enum class SuperpositionShape {
  POINT,
  AXIS_X,
  AXIS_Y,
  STRAIGHT_LINE,
  CIRCLE,
  ELLIPSE,
  FIGURE_EIGHT,
  LISSAJOUS_CLOSED,
  QUASIPERIODIC_OPEN,
}

/** Phase relationship helper for equal-frequency motions. */
enum class SuperpositionPhaseCase {
  IN_PHASE,
  OPPOSITE_PHASE,
  QUADRATURE,
  GENERAL,
  NOT_APPLICABLE,
}

/** Frequency-ratio, periodicity, and trajectory classification summary. */
data class SuperpositionAnalysis(
  val frequencyRatio: Double,
  val ratioP: Int?,
  val ratioQ: Int?,
  val closedPeriodSeconds: Double?,
  val periodicity: SuperpositionPeriodicity,
  val shape: SuperpositionShape,
  val phaseDifferenceRad: Double,
  val phaseCase: SuperpositionPhaseCase,
) {
  val isClosed: Boolean
    get() = periodicity == SuperpositionPeriodicity.CLOSED_PERIODIC ||
      periodicity == SuperpositionPeriodicity.ONE_DIMENSIONAL_AXIS ||
      periodicity == SuperpositionPeriodicity.STATIC_POINT

  val ratioLabel: String
    get() = if (ratioP != null && ratioQ != null) "$ratioP:$ratioQ" else "≈ ${formatTwoDecimals(frequencyRatio)}:1 (irrational)"

  private fun formatTwoDecimals(v: Double): String {
    val scaled = (v * 100.0).roundToInt() / 100.0
    return scaled.toString()
  }
}

/** Single sampled point on the analytical `x-y` trajectory. */
data class TrajectoryPoint(
  val timeSeconds: Double,
  val xM: Double,
  val yM: Double,
)

/** Immutable kinematic snapshot of the superposed particle at simulation time `t`. */
data class SuperpositionSnapshot(
  val timeSeconds: Double,
  val xM: Double,
  val yM: Double,
  val vxMPerS: Double,
  val vyMPerS: Double,
  val axMPerS2: Double,
  val ayMPerS2: Double,
  val displacementMagnitudeM: Double,
  val speedMPerS: Double,
  val analysis: SuperpositionAnalysis,
)

/**
 * Pure Kotlin/JVM analytical engine for the superposition of two mutually perpendicular SHMs:
 * `x(t) = Aₓ sin(ωₓ t + φₓ)` and `y(t) = Aᵧ sin(ωᵧ t + φᵧ)`.
 */
class OscillationSuperpositionEngine(
  initialParameters: SuperpositionParameters = SuperpositionParameters.circle(),
) {
  var parameters: SuperpositionParameters = initialParameters
    private set

  var analysis: SuperpositionAnalysis = analyze(initialParameters)
    private set

  private var timeSeconds: Double = 0.0

  val simulationTimeSeconds: Double get() = timeSeconds

  fun configure(newParameters: SuperpositionParameters) {
    val nextAnalysis = analyze(newParameters)
    parameters = newParameters
    analysis = nextAnalysis
    timeSeconds = 0.0
  }

  fun reset() {
    timeSeconds = 0.0
  }

  /** Advances simulation time deterministically by [dtSeconds]. Returns `false` for invalid steps. */
  fun step(dtSeconds: Double): Boolean {
    if (!dtSeconds.isFinite() || dtSeconds <= 0.0) return false
    val next = timeSeconds + dtSeconds
    if (!next.isFinite() || next <= timeSeconds) return false
    timeSeconds = next
    return true
  }

  /** Evaluates exact analytical kinematics at the current [timeSeconds]. */
  fun snapshot(): SuperpositionSnapshot = snapshotAt(timeSeconds)

  /** Evaluates exact analytical kinematics at arbitrary finite time [tSeconds]. */
  fun snapshotAt(tSeconds: Double): SuperpositionSnapshot {
    require(tSeconds.isFinite()) { "tSeconds must be finite, got $tSeconds" }
    val p = parameters
    val argX = p.omegaXRadPerS * tSeconds + p.phaseXRad
    val argY = p.omegaYRadPerS * tSeconds + p.phaseYRad

    val x = canonicalizeZero(p.amplitudeXM * sin(argX))
    val y = canonicalizeZero(p.amplitudeYM * sin(argY))
    val vx = canonicalizeZero(p.amplitudeXM * p.omegaXRadPerS * cos(argX))
    val vy = canonicalizeZero(p.amplitudeYM * p.omegaYRadPerS * cos(argY))
    val ax = canonicalizeZero(-p.omegaXRadPerS * p.omegaXRadPerS * x)
    val ay = canonicalizeZero(-p.omegaYRadPerS * p.omegaYRadPerS * y)

    return SuperpositionSnapshot(
      timeSeconds = tSeconds,
      xM = x,
      yM = y,
      vxMPerS = vx,
      vyMPerS = vy,
      axMPerS2 = ax,
      ayMPerS2 = ay,
      displacementMagnitudeM = canonicalizeZero(hypot(x, y)),
      speedMPerS = canonicalizeZero(hypot(vx, vy)),
      analysis = analysis,
    )
  }

  /**
   * Generates uniformly sampled points on the analytical `x-y` trajectory.
   * Closed periodic paths sample exactly one full closed period `[0, T_closed]`; open
   * quasiperiodic paths sample [openCycles] cycles of the slower component.
   */
  fun sampleAnalyticalTrajectory(
    sampleCount: Int = DEFAULT_TRAJECTORY_SAMPLES,
    openCycles: Double = DEFAULT_OPEN_CYCLES,
  ): List<TrajectoryPoint> {
    require(sampleCount >= 2) { "sampleCount must be >= 2, got $sampleCount" }
    require(openCycles.isFinite() && openCycles > 0.0) { "openCycles must be finite and > 0" }
    val p = parameters
    val slowerOmega = minOf(p.omegaXRadPerS, p.omegaYRadPerS)
    val tSpan = analysis.closedPeriodSeconds ?: (openCycles * 2.0 * PI / slowerOmega)

    val out = ArrayList<TrajectoryPoint>(sampleCount)
    val denom = (sampleCount - 1).toDouble()
    for (i in 0 until sampleCount) {
      val t = tSpan * (i / denom)
      val x = canonicalizeZero(p.amplitudeXM * sin(p.omegaXRadPerS * t + p.phaseXRad))
      val y = canonicalizeZero(p.amplitudeYM * sin(p.omegaYRadPerS * t + p.phaseYRad))
      out.add(TrajectoryPoint(t, x, y))
    }
    return out
  }

  companion object {
    const val DEFAULT_TRAJECTORY_SAMPLES: Int = 360
    const val DEFAULT_OPEN_CYCLES: Double = 14.0
    private const val RATIONAL_TOL: Double = 1e-6
    private const val MAX_RATIO_DENOMINATOR: Int = 25
    private const val PHASE_TOL_RAD: Double = 2e-2
    private const val AMP_TOL: Double = 1e-9

    /** Computes exact frequency ratio, periodicity, phase relationship, and shape family. */
    fun analyze(parameters: SuperpositionParameters): SuperpositionAnalysis {
      val ax = parameters.amplitudeXM
      val ay = parameters.amplitudeYM
      val wx = parameters.omegaXRadPerS
      val wy = parameters.omegaYRadPerS
      val ratio = wx / wy
      val dPhi = parameters.phaseDifferenceRad

      if (ax <= AMP_TOL && ay <= AMP_TOL) {
        return SuperpositionAnalysis(
          frequencyRatio = ratio,
          ratioP = null,
          ratioQ = null,
          closedPeriodSeconds = null,
          periodicity = SuperpositionPeriodicity.STATIC_POINT,
          shape = SuperpositionShape.POINT,
          phaseDifferenceRad = dPhi,
          phaseCase = SuperpositionPhaseCase.NOT_APPLICABLE,
        )
      }

      if (ax <= AMP_TOL) {
        return SuperpositionAnalysis(
          frequencyRatio = ratio,
          ratioP = null,
          ratioQ = null,
          closedPeriodSeconds = 2.0 * PI / wy,
          periodicity = SuperpositionPeriodicity.ONE_DIMENSIONAL_AXIS,
          shape = SuperpositionShape.AXIS_Y,
          phaseDifferenceRad = dPhi,
          phaseCase = SuperpositionPhaseCase.NOT_APPLICABLE,
        )
      }

      if (ay <= AMP_TOL) {
        return SuperpositionAnalysis(
          frequencyRatio = ratio,
          ratioP = null,
          ratioQ = null,
          closedPeriodSeconds = 2.0 * PI / wx,
          periodicity = SuperpositionPeriodicity.ONE_DIMENSIONAL_AXIS,
          shape = SuperpositionShape.AXIS_X,
          phaseDifferenceRad = dPhi,
          phaseCase = SuperpositionPhaseCase.NOT_APPLICABLE,
        )
      }

      val rational = approximateRational(ratio, MAX_RATIO_DENOMINATOR, RATIONAL_TOL)
      if (rational == null) {
        return SuperpositionAnalysis(
          frequencyRatio = ratio,
          ratioP = null,
          ratioQ = null,
          closedPeriodSeconds = null,
          periodicity = SuperpositionPeriodicity.OPEN_QUASIPERIODIC,
          shape = SuperpositionShape.QUASIPERIODIC_OPEN,
          phaseDifferenceRad = dPhi,
          phaseCase = SuperpositionPhaseCase.NOT_APPLICABLE,
        )
      }

      val (p, q) = rational
      val closedPeriod = 2.0 * PI * p / wx

      if (p == 1 && q == 1) {
        val sinDelta = abs(sin(dPhi))
        val cosDelta = abs(cos(dPhi))
        val phaseCase = when {
          abs(dPhi) <= PHASE_TOL_RAD -> SuperpositionPhaseCase.IN_PHASE
          abs(abs(dPhi) - PI) <= PHASE_TOL_RAD -> SuperpositionPhaseCase.OPPOSITE_PHASE
          cosDelta <= PHASE_TOL_RAD -> SuperpositionPhaseCase.QUADRATURE
          else -> SuperpositionPhaseCase.GENERAL
        }
        val ampEqual = abs(ax - ay) <= 1e-3 * maxOf(ax, ay)
        val shape = when {
          sinDelta <= PHASE_TOL_RAD -> SuperpositionShape.STRAIGHT_LINE
          ampEqual && cosDelta <= PHASE_TOL_RAD -> SuperpositionShape.CIRCLE
          else -> SuperpositionShape.ELLIPSE
        }
        return SuperpositionAnalysis(
          frequencyRatio = ratio,
          ratioP = 1,
          ratioQ = 1,
          closedPeriodSeconds = closedPeriod,
          periodicity = SuperpositionPeriodicity.CLOSED_PERIODIC,
          shape = shape,
          phaseDifferenceRad = dPhi,
          phaseCase = phaseCase,
        )
      }

      // Check symmetric origin-crossing figure-eight for 1:2 or 2:1 ratios.
      val isFigureEight = when {
        p == 1 && q == 2 -> abs(sin(parameters.phaseYRad - 2.0 * parameters.phaseXRad)) <= PHASE_TOL_RAD
        p == 2 && q == 1 -> abs(sin(parameters.phaseXRad - 2.0 * parameters.phaseYRad)) <= PHASE_TOL_RAD
        else -> false
      }

      return SuperpositionAnalysis(
        frequencyRatio = ratio,
        ratioP = p,
        ratioQ = q,
        closedPeriodSeconds = closedPeriod,
        periodicity = SuperpositionPeriodicity.CLOSED_PERIODIC,
        shape = if (isFigureEight) SuperpositionShape.FIGURE_EIGHT else SuperpositionShape.LISSAJOUS_CLOSED,
        phaseDifferenceRad = dPhi,
        phaseCase = SuperpositionPhaseCase.NOT_APPLICABLE,
      )
    }

    /** Finds the lowest-terms rational `p / q` approximating [value] within [tol], or `null`. */
    internal fun approximateRational(value: Double, maxDenom: Int, tol: Double): Pair<Int, Int>? {
      if (!value.isFinite() || value <= 0.0) return null
      var bestP = 0
      var bestQ = 1
      var bestErr = Double.POSITIVE_INFINITY
      for (q in 1..maxDenom) {
        val p = (value * q).roundToInt()
        if (p <= 0) continue
        val err = abs(value - p.toDouble() / q.toDouble())
        if (err < bestErr) {
          bestErr = err
          bestP = p
          bestQ = q
        }
        if (err <= tol * maxOf(1.0, value)) {
          val g = gcd(p, q)
          return Pair(p / g, q / g)
        }
      }
      return if (bestErr <= tol * maxOf(1.0, value)) {
        val g = gcd(bestP, bestQ)
        Pair(bestP / g, bestQ / g)
      } else {
        null
      }
    }

    private fun gcd(a: Int, b: Int): Int {
      var x = abs(a)
      var y = abs(b)
      while (y != 0) {
        val t = x % y
        x = y
        y = t
      }
      return if (x == 0) 1 else x
    }

    private fun canonicalizeZero(value: Double): Double = if (value == 0.0) 0.0 else value
  }
}
