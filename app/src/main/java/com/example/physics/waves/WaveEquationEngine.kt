package com.example.physics.waves

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/** Boundary conditions supported by the W23 1D classical wave-equation solver. */
enum class WaveEquationBoundary(val label: String) {
  /** Dirichlet endpoints: `u(0, t) = 0` and `u(L, t) = 0` (rigidly fixed string ends). */
  FIXED("Fixed (u = 0)"),

  /** Wrap-around domain: `u(x + L, t) = u(x, t)` (ring / infinite periodic medium). */
  PERIODIC("Periodic"),
}

/** Initial profile & analytical reference family for W23. */
enum class WaveEquationProfile(val label: String) {
  /** Right-traveling Gaussian pulse `F(x - ct)` (exact under PERIODIC; fixed-end reflection when FIXED). */
  GAUSSIAN_TRAVELING("Gaussian Pulse"),

  /** Single-mode sinusoidal traveling wave `A sin(kx - ωt)` (exact reference under PERIODIC). */
  SINUSOIDAL_TRAVELING("Traveling Sine"),

  /** Standing wave `A sin(kx) cos(ωt)` formed by opposing traveling waves (exact under FIXED & PERIODIC). */
  STANDING_WAVE("Standing Wave"),

  /** Plucked Gaussian released from rest (`v₀ = 0`) showing d'Alembert splitting and fixed-end reflections. */
  FIXED_END_PLUCK("Fixed-End Pluck"),

  /** Periodic superposition `F(x - ct) + G(x + ct)` combining right- and left-traveling harmonics. */
  PERIODIC_SUPERPOSITION("Periodic F+G"),
}

/** Result status returned by [WaveEquationEngine.step]. */
enum class WaveEquationStepStatus {
  ADVANCED,
  REJECTED_CFL_UNSTABLE,
  REJECTED_INVALID_DT,
  REJECTED_NON_FINITE,
}

/**
 * Validated configuration for the W23 1D classical wave equation:
 * `∂²u/∂t² = c² ∂²u/∂x²` on `[0, L]`.
 *
 * Explicit second-order central-time central-space (CTCS) finite-difference scheme:
 * `u_i^{n+1} = 2 u_i^n − u_i^{n-1} + r² (u_{i+1}^n − 2 u_i^n + u_{i-1}^n)`,
 * where the Courant–Friedrichs–Lewy (CFL) number is `r = c · Δt / Δx`.
 *
 * Stability requires `r ≤ 1.0`. Unstable configurations (`r > 1.0`) are preserved as explicitly
 * flagged invalid configurations and refused during [WaveEquationEngine.step] rather than silently clamped.
 */
data class WaveEquationConfig(
  val domainLengthM: Double = DEFAULT_LENGTH_M,
  val waveSpeedMPerS: Double = DEFAULT_WAVE_SPEED_M_PER_S,
  val gridSegments: Int = DEFAULT_GRID_SEGMENTS,
  val timeStepSeconds: Double = DEFAULT_TIME_STEP_S,
  val boundary: WaveEquationBoundary = WaveEquationBoundary.PERIODIC,
  val profile: WaveEquationProfile = WaveEquationProfile.GAUSSIAN_TRAVELING,
  val amplitudeM: Double = DEFAULT_AMPLITUDE_M,
  val pulseWidthM: Double = DEFAULT_PULSE_WIDTH_M,
  val harmonicNumber: Int = DEFAULT_HARMONIC_NUMBER,
) {
  init {
    require(domainLengthM.isFinite() && domainLengthM > 0.0) {
      "Domain length L must be finite and > 0 m, got $domainLengthM"
    }
    require(waveSpeedMPerS.isFinite() && waveSpeedMPerS > 0.0) {
      "Wave speed c must be finite and > 0 m/s, got $waveSpeedMPerS"
    }
    require(gridSegments >= MIN_GRID_SEGMENTS && gridSegments <= MAX_GRID_SEGMENTS) {
      "gridSegments must be in [$MIN_GRID_SEGMENTS, $MAX_GRID_SEGMENTS], got $gridSegments"
    }
    require(timeStepSeconds.isFinite() && timeStepSeconds > 0.0) {
      "timeStepSeconds Δt must be finite and > 0 s, got $timeStepSeconds"
    }
    require(amplitudeM.isFinite() && amplitudeM >= 0.0) {
      "amplitudeM must be finite and >= 0 m, got $amplitudeM"
    }
    require(pulseWidthM.isFinite() && pulseWidthM > 0.0) {
      "pulseWidthM must be finite and > 0 m, got $pulseWidthM"
    }
    require(harmonicNumber >= 1) {
      "harmonicNumber must be >= 1, got $harmonicNumber"
    }
  }

  /** Spatial grid spacing `Δx = L / gridSegments` (m). */
  val dxM: Double get() = domainLengthM / gridSegments.toDouble()

  /**
   * Number of stored nodes:
   * - `FIXED`: `gridSegments + 1` nodes including both endpoints `x = 0` and `x = L`.
   * - `PERIODIC`: `gridSegments` unique nodes `x_i = i Δx` (`x = L` wraps to node `0`).
   */
  val nodeCount: Int
    get() = if (boundary == WaveEquationBoundary.FIXED) gridSegments + 1 else gridSegments

  /** Courant–Friedrichs–Lewy (CFL) number `r = c · Δt / Δx`. */
  val courantNumber: Double get() = (waveSpeedMPerS * timeStepSeconds) / dxM

  /** Maximum stable explicit time step `Δt_max = Δx / c` (`r = 1.0`). */
  val maxStableTimeStepSeconds: Double get() = dxM / waveSpeedMPerS

  /** True iff the explicit CTCS scheme satisfies `r = c Δt / Δx ≤ 1.0`. */
  val isCflStable: Boolean get() = courantNumber <= CFL_STABILITY_LIMIT + CFL_EPS

  /** True when this profile + boundary combination has an exact closed-form analytical reference. */
  val hasAnalyticalReference: Boolean
    get() = when (profile) {
      WaveEquationProfile.GAUSSIAN_TRAVELING -> true
      WaveEquationProfile.SINUSOIDAL_TRAVELING -> boundary == WaveEquationBoundary.PERIODIC
      WaveEquationProfile.STANDING_WAVE ->
        boundary == WaveEquationBoundary.FIXED || harmonicNumber % 2 == 0
      WaveEquationProfile.FIXED_END_PLUCK -> boundary == WaveEquationBoundary.FIXED
      WaveEquationProfile.PERIODIC_SUPERPOSITION -> boundary == WaveEquationBoundary.PERIODIC
    }

  /** Fundamental wavelength for sinusoidal/standing profiles (m). */
  val referenceWavelengthM: Double
    get() = when (profile) {
      WaveEquationProfile.SINUSOIDAL_TRAVELING,
      WaveEquationProfile.PERIODIC_SUPERPOSITION,
      -> domainLengthM / harmonicNumber.toDouble()
      WaveEquationProfile.STANDING_WAVE -> 2.0 * domainLengthM / harmonicNumber.toDouble()
      else -> domainLengthM
    }

  /** Reference angular frequency `ω = c k = 2π c / λ` (rad/s). */
  val referenceAngularFrequencyRadPerS: Double
    get() = 2.0 * PI * waveSpeedMPerS / referenceWavelengthM

  companion object {
    const val DEFAULT_LENGTH_M: Double = 8.0
    const val DEFAULT_WAVE_SPEED_M_PER_S: Double = 2.0
    const val DEFAULT_GRID_SEGMENTS: Int = 80
    const val DEFAULT_TIME_STEP_S: Double = 0.04 // r = 2.0 * 0.04 / 0.1 = 0.80
    const val DEFAULT_AMPLITUDE_M: Double = 0.8
    const val DEFAULT_PULSE_WIDTH_M: Double = 0.55
    const val DEFAULT_HARMONIC_NUMBER: Int = 2
    const val MIN_GRID_SEGMENTS: Int = 12
    const val MAX_GRID_SEGMENTS: Int = 200
    const val CFL_STABILITY_LIMIT: Double = 1.0
    private const val CFL_EPS: Double = 1e-12

    fun travelingGaussian(cflFactor: Double = 0.8, gridSegments: Int = 80): WaveEquationConfig {
      val dx = DEFAULT_LENGTH_M / gridSegments.toDouble()
      return WaveEquationConfig(
        domainLengthM = DEFAULT_LENGTH_M,
        waveSpeedMPerS = DEFAULT_WAVE_SPEED_M_PER_S,
        gridSegments = gridSegments,
        timeStepSeconds = cflFactor * dx / DEFAULT_WAVE_SPEED_M_PER_S,
        boundary = WaveEquationBoundary.PERIODIC,
        profile = WaveEquationProfile.GAUSSIAN_TRAVELING,
        amplitudeM = 0.85,
        pulseWidthM = 0.55,
      )
    }

    fun sinusoidalTraveling(cflFactor: Double = 0.8, gridSegments: Int = 80): WaveEquationConfig {
      val dx = DEFAULT_LENGTH_M / gridSegments.toDouble()
      return WaveEquationConfig(
        domainLengthM = DEFAULT_LENGTH_M,
        waveSpeedMPerS = DEFAULT_WAVE_SPEED_M_PER_S,
        gridSegments = gridSegments,
        timeStepSeconds = cflFactor * dx / DEFAULT_WAVE_SPEED_M_PER_S,
        boundary = WaveEquationBoundary.PERIODIC,
        profile = WaveEquationProfile.SINUSOIDAL_TRAVELING,
        amplitudeM = 0.75,
        harmonicNumber = 2,
      )
    }

    fun standingWave(cflFactor: Double = 0.8, gridSegments: Int = 80): WaveEquationConfig {
      val dx = DEFAULT_LENGTH_M / gridSegments.toDouble()
      return WaveEquationConfig(
        domainLengthM = DEFAULT_LENGTH_M,
        waveSpeedMPerS = DEFAULT_WAVE_SPEED_M_PER_S,
        gridSegments = gridSegments,
        timeStepSeconds = cflFactor * dx / DEFAULT_WAVE_SPEED_M_PER_S,
        boundary = WaveEquationBoundary.FIXED,
        profile = WaveEquationProfile.STANDING_WAVE,
        amplitudeM = 0.85,
        harmonicNumber = 2,
      )
    }

    fun fixedEndString(cflFactor: Double = 0.8, gridSegments: Int = 80): WaveEquationConfig {
      val dx = DEFAULT_LENGTH_M / gridSegments.toDouble()
      return WaveEquationConfig(
        domainLengthM = DEFAULT_LENGTH_M,
        waveSpeedMPerS = DEFAULT_WAVE_SPEED_M_PER_S,
        gridSegments = gridSegments,
        timeStepSeconds = cflFactor * dx / DEFAULT_WAVE_SPEED_M_PER_S,
        boundary = WaveEquationBoundary.FIXED,
        profile = WaveEquationProfile.FIXED_END_PLUCK,
        amplitudeM = 0.9,
        pulseWidthM = 0.55,
      )
    }

    fun periodicWave(cflFactor: Double = 0.8, gridSegments: Int = 80): WaveEquationConfig {
      val dx = DEFAULT_LENGTH_M / gridSegments.toDouble()
      return WaveEquationConfig(
        domainLengthM = DEFAULT_LENGTH_M,
        waveSpeedMPerS = DEFAULT_WAVE_SPEED_M_PER_S,
        gridSegments = gridSegments,
        timeStepSeconds = cflFactor * dx / DEFAULT_WAVE_SPEED_M_PER_S,
        boundary = WaveEquationBoundary.PERIODIC,
        profile = WaveEquationProfile.PERIODIC_SUPERPOSITION,
        amplitudeM = 0.8,
        harmonicNumber = 1,
      )
    }
  }
}

/** Discrete energy breakdown (normalized unit linear density `μ = 1`, tension `T = c²`). */
data class WaveEquationEnergy(
  val kineticEnergy: Double,
  val potentialEnergy: Double,
  val totalEnergy: Double,
  val initialTotalEnergy: Double,
) {
  val relativeDrift: Double
    get() = if (initialTotalEnergy > 1e-12) (totalEnergy - initialTotalEnergy) / initialTotalEnergy else 0.0
}

/** Error metrics comparing numerical FD nodes against the exact analytical solution. */
data class WaveEquationErrorMetrics(
  val hasReference: Boolean,
  val rmseM: Double,
  val maxAbsErrorM: Double,
)

/** Immutable snapshot of spatial profiles for rendering and analysis. */
data class WaveEquationSnapshot(
  val timeSeconds: Double,
  val stepCount: Long,
  val positionsM: DoubleArray,
  val initialProfileM: DoubleArray,
  val numericalDisplacementM: DoubleArray,
  val numericalVelocityMPerS: DoubleArray,
  val analyticalDisplacementM: DoubleArray?,
  val errorM: DoubleArray?,
  val energy: WaveEquationEnergy,
  val errorMetrics: WaveEquationErrorMetrics,
)

/**
 * Pure Kotlin/JVM engine for W23 — The 1D Classical Wave Equation (`∂²u/∂t² = c² ∂²u/∂x²`).
 *
 * Distinct from Stage 6L's `com.example.physics.wavepropagation.WaveEquationEngine`:
 * pairs exact analytical solutions (d'Alembert, traveling sine, standing wave, reflections,
 * periodic superposition) with an explicit CTCS finite-difference scheme featuring strict
 * non-clamped CFL checking (`r = c Δt / Δx ≤ 1`), discrete energy tracking, and pointwise
 * analytical-vs-numerical error reporting.
 */
class WaveEquationEngine(
  initialConfig: WaveEquationConfig = WaveEquationConfig.travelingGaussian(),
) {
  var config: WaveEquationConfig = initialConfig
    private set

  private var uPrev = DoubleArray(0)
  private var uCurr = DoubleArray(0)
  private var uNext = DoubleArray(0)
  private var uInit = DoubleArray(0)
  private var vCurr = DoubleArray(0)
  private var positions = DoubleArray(0)
  private var initialEnergyValue: Double = 0.0

  var timeSeconds: Double = 0.0
    private set

  var stepCount: Long = 0L
    private set

  init {
    initializeBuffers(initialConfig)
  }

  /** Reconfigures the solver and resets `t = 0`. */
  fun configure(newConfig: WaveEquationConfig) {
    config = newConfig
    initializeBuffers(newConfig)
  }

  /** Resets simulation state to `t = 0` for the current configuration. */
  fun reset() {
    initializeBuffers(config)
  }

  /**
   * Advances the explicit CTCS finite-difference scheme by one configured time step `Δt`.
   * Rejects unstable CFL configurations (`r > 1.0`) without modifying committed state.
   */
  fun step(): WaveEquationStepStatus {
    val cfg = config
    if (!cfg.isCflStable) return WaveEquationStepStatus.REJECTED_CFL_UNSTABLE
    val dt = cfg.timeStepSeconds
    if (!dt.isFinite() || dt <= 0.0) return WaveEquationStepStatus.REJECTED_INVALID_DT

    val n = uCurr.size
    val r = cfg.courantNumber
    val r2 = r * r

    if (stepCount == 0L) {
      // Second-order Taylor startup using exact initial velocity v₀(x):
      // u_i¹ = u_i⁰ + v_i⁰ Δt + ½ r² (u_{i+1}⁰ − 2u_i⁰ + u_{i-1}⁰)
      if (cfg.boundary == WaveEquationBoundary.FIXED) {
        uNext[0] = 0.0
        uNext[n - 1] = 0.0
        for (i in 1 until n - 1) {
          val v0 = initialVelocityAt(positions[i], cfg)
          val lap = uCurr[i + 1] - 2.0 * uCurr[i] + uCurr[i - 1]
          val valNext = uCurr[i] + v0 * dt + 0.5 * r2 * lap
          if (!valNext.isFinite()) return WaveEquationStepStatus.REJECTED_NON_FINITE
          uNext[i] = valNext
        }
      } else {
        for (i in 0 until n) {
          val left = uCurr[if (i == 0) n - 1 else i - 1]
          val right = uCurr[if (i == n - 1) 0 else i + 1]
          val v0 = initialVelocityAt(positions[i], cfg)
          val valNext = uCurr[i] + v0 * dt + 0.5 * r2 * (right - 2.0 * uCurr[i] + left)
          if (!valNext.isFinite()) return WaveEquationStepStatus.REJECTED_NON_FINITE
          uNext[i] = valNext
        }
      }
    } else {
      // Leapfrog CTCS recurrence: u_i^{n+1} = 2 u_i^n − u_i^{n-1} + r² (u_{i+1}^n − 2u_i^n + u_{i-1}^n)
      if (cfg.boundary == WaveEquationBoundary.FIXED) {
        uNext[0] = 0.0
        uNext[n - 1] = 0.0
        for (i in 1 until n - 1) {
          val lap = uCurr[i + 1] - 2.0 * uCurr[i] + uCurr[i - 1]
          val valNext = 2.0 * uCurr[i] - uPrev[i] + r2 * lap
          if (!valNext.isFinite()) return WaveEquationStepStatus.REJECTED_NON_FINITE
          uNext[i] = valNext
        }
      } else {
        for (i in 0 until n) {
          val left = uCurr[if (i == 0) n - 1 else i - 1]
          val right = uCurr[if (i == n - 1) 0 else i + 1]
          val valNext = 2.0 * uCurr[i] - uPrev[i] + r2 * (right - 2.0 * uCurr[i] + left)
          if (!valNext.isFinite()) return WaveEquationStepStatus.REJECTED_NON_FINITE
          uNext[i] = valNext
        }
      }
    }

    // Rotate buffers atomically after validation.
    val tmpPrev = uPrev
    uPrev = uCurr
    uCurr = uNext
    uNext = tmpPrev

    timeSeconds = (stepCount + 1L) * dt
    stepCount += 1L

    // Update backward-difference velocity estimate at the committed step.
    val invDt = 1.0 / dt
    for (i in 0 until n) {
      vCurr[i] = (uCurr[i] - uPrev[i]) * invDt
    }
    if (cfg.boundary == WaveEquationBoundary.FIXED) {
      vCurr[0] = 0.0
      vCurr[n - 1] = 0.0
    }

    return WaveEquationStepStatus.ADVANCED
  }

  /** Evaluates exact analytical reference displacement `u(x, t)` when supported by active BC. */
  fun evaluateAnalytical(xM: Double, tSeconds: Double = timeSeconds): Double? {
    val cfg = config
    if (!cfg.hasAnalyticalReference) return null
    require(xM.isFinite() && tSeconds.isFinite()) { "xM and tSeconds must be finite" }
    val l = cfg.domainLengthM
    val c = cfg.waveSpeedMPerS
    val a = cfg.amplitudeM
    val x0 = 0.5 * l
    val sigma = cfg.pulseWidthM

    return when (cfg.profile) {
      WaveEquationProfile.GAUSSIAN_TRAVELING -> {
        if (cfg.boundary == WaveEquationBoundary.PERIODIC) {
          periodicGaussian(xM - c * tSeconds, l, x0, sigma, a)
        } else {
          // Released-from-rest odd-reflection approximation matching FIXED boundary if configured
          // with v₀ = -c f' is non-periodic; use exact d'Alembert image sum for zero-velocity pulse
          // OR exact right-moving odd extension of f(x - ct). Wait: for fixed-end with v0=0,
          // FIXED_END_PLUCK is the exact standing/splitting case.
          val uRight = oddPeriodicGaussian(xM - c * tSeconds, l, x0, sigma, a)
          val uLeft = oddPeriodicGaussian(xM + c * tSeconds, l, x0, sigma, a)
          0.5 * (uRight + uLeft)
        }
      }
      WaveEquationProfile.SINUSOIDAL_TRAVELING -> {
        val k = 2.0 * PI * cfg.harmonicNumber.toDouble() / l
        a * sin(k * (xM - c * tSeconds))
      }
      WaveEquationProfile.STANDING_WAVE -> {
        val k = PI * cfg.harmonicNumber.toDouble() / l
        val omega = c * k
        a * sin(k * xM) * cos(omega * tSeconds)
      }
      WaveEquationProfile.FIXED_END_PLUCK -> {
        val uRight = oddPeriodicGaussian(xM - c * tSeconds, l, x0, sigma, a)
        val uLeft = oddPeriodicGaussian(xM + c * tSeconds, l, x0, sigma, a)
        0.5 * (uRight + uLeft)
      }
      WaveEquationProfile.PERIODIC_SUPERPOSITION -> {
        val k1 = 2.0 * PI * cfg.harmonicNumber.toDouble() / l
        val k2 = 2.0 * k1
        0.5 * a * (sin(k1 * (xM - c * tSeconds)) + 0.65 * sin(k2 * (xM + c * tSeconds)))
      }
    }
  }

  /** Computes current discrete energy snapshot (kinetic + elastic potential, `μ = 1, T = c²`). */
  fun computeEnergy(): WaveEquationEnergy {
    val cfg = config
    val dx = cfg.dxM
    val c2 = cfg.waveSpeedMPerS * cfg.waveSpeedMPerS
    val n = uCurr.size
    var ke = 0.0
    var pe = 0.0

    for (i in 0 until n) {
      val v = vCurr[i]
      ke += 0.5 * v * v * dx
    }
    if (cfg.boundary == WaveEquationBoundary.FIXED) {
      for (i in 0 until n - 1) {
        val slope = (uCurr[i + 1] - uCurr[i]) / dx
        pe += 0.5 * c2 * slope * slope * dx
      }
    } else {
      for (i in 0 until n) {
        val next = uCurr[if (i == n - 1) 0 else i + 1]
        val slope = (next - uCurr[i]) / dx
        pe += 0.5 * c2 * slope * slope * dx
      }
    }
    return WaveEquationEnergy(
      kineticEnergy = ke,
      potentialEnergy = pe,
      totalEnergy = ke + pe,
      initialTotalEnergy = initialEnergyValue,
    )
  }

  /** Returns an immutable snapshot of positions, numerical, initial, analytical, and error profiles. */
  fun snapshot(): WaveEquationSnapshot {
    val n = uCurr.size
    val posCopy = positions.copyOf()
    val initCopy = uInit.copyOf()
    val numCopy = uCurr.copyOf()
    val velCopy = vCurr.copyOf()

    val hasRef = config.hasAnalyticalReference
    val analyticalCopy = if (hasRef) DoubleArray(n) else null
    val errCopy = if (hasRef) DoubleArray(n) else null

    var sumSq = 0.0
    var maxErr = 0.0
    if (analyticalCopy != null && errCopy != null) {
      for (i in 0 until n) {
        val exact = evaluateAnalytical(posCopy[i], timeSeconds) ?: 0.0
        val err = numCopy[i] - exact
        analyticalCopy[i] = exact
        errCopy[i] = err
        sumSq += err * err
        maxErr = max(maxErr, abs(err))
      }
    }

    val rmse = if (hasRef && n > 0) sqrt(sumSq / n.toDouble()) else 0.0
    return WaveEquationSnapshot(
      timeSeconds = timeSeconds,
      stepCount = stepCount,
      positionsM = posCopy,
      initialProfileM = initCopy,
      numericalDisplacementM = numCopy,
      numericalVelocityMPerS = velCopy,
      analyticalDisplacementM = analyticalCopy,
      errorM = errCopy,
      energy = computeEnergy(),
      errorMetrics = WaveEquationErrorMetrics(
        hasReference = hasRef,
        rmseM = rmse,
        maxAbsErrorM = maxErr,
      ),
    )
  }

  private fun initializeBuffers(cfg: WaveEquationConfig) {
    val n = cfg.nodeCount
    val dx = cfg.dxM
    positions = DoubleArray(n) { i -> i * dx }
    uInit = DoubleArray(n)
    uCurr = DoubleArray(n)
    uPrev = DoubleArray(n)
    uNext = DoubleArray(n)
    vCurr = DoubleArray(n)

    for (i in 0 until n) {
      val x = positions[i]
      val u0 = initialDisplacementAt(x, cfg)
      val v0 = initialVelocityAt(x, cfg)
      uInit[i] = u0
      uCurr[i] = u0
      uPrev[i] = u0
      vCurr[i] = v0
    }
    if (cfg.boundary == WaveEquationBoundary.FIXED) {
      uInit[0] = 0.0
      uInit[n - 1] = 0.0
      uCurr[0] = 0.0
      uCurr[n - 1] = 0.0
      uPrev[0] = 0.0
      uPrev[n - 1] = 0.0
      vCurr[0] = 0.0
      vCurr[n - 1] = 0.0
    }
    timeSeconds = 0.0
    stepCount = 0L
    initialEnergyValue = computeEnergy().totalEnergy
  }

  private fun initialDisplacementAt(x: Double, cfg: WaveEquationConfig): Double {
    val l = cfg.domainLengthM
    val a = cfg.amplitudeM
    val x0 = 0.5 * l
    val sigma = cfg.pulseWidthM
    return when (cfg.profile) {
      WaveEquationProfile.GAUSSIAN_TRAVELING -> {
        if (cfg.boundary == WaveEquationBoundary.PERIODIC) {
          periodicGaussian(x, l, x0, sigma, a)
        } else {
          oddPeriodicGaussian(x, l, x0, sigma, a)
        }
      }
      WaveEquationProfile.SINUSOIDAL_TRAVELING -> {
        val k = 2.0 * PI * cfg.harmonicNumber.toDouble() / l
        a * sin(k * x)
      }
      WaveEquationProfile.STANDING_WAVE -> {
        val k = PI * cfg.harmonicNumber.toDouble() / l
        a * sin(k * x)
      }
      WaveEquationProfile.FIXED_END_PLUCK -> {
        oddPeriodicGaussian(x, l, x0, sigma, a)
      }
      WaveEquationProfile.PERIODIC_SUPERPOSITION -> {
        val k1 = 2.0 * PI * cfg.harmonicNumber.toDouble() / l
        val k2 = 2.0 * k1
        0.5 * a * (sin(k1 * x) + 0.65 * sin(k2 * x))
      }
    }
  }

  private fun initialVelocityAt(x: Double, cfg: WaveEquationConfig): Double {
    val l = cfg.domainLengthM
    val c = cfg.waveSpeedMPerS
    val a = cfg.amplitudeM
    val x0 = 0.5 * l
    val sigma = cfg.pulseWidthM
    return when (cfg.profile) {
      WaveEquationProfile.GAUSSIAN_TRAVELING -> {
        if (cfg.boundary == WaveEquationBoundary.PERIODIC) {
          // v₀(x) = −c f'(x) produces a pure right-traveling pulse F(x − ct)
          periodicGaussianVelocityRight(x, l, x0, sigma, a, c)
        } else {
          // Zero initial velocity ensures exact fixed-end d'Alembert splitting reference.
          0.0
        }
      }
      WaveEquationProfile.SINUSOIDAL_TRAVELING -> {
        val k = 2.0 * PI * cfg.harmonicNumber.toDouble() / l
        -c * k * a * cos(k * x)
      }
      WaveEquationProfile.STANDING_WAVE,
      WaveEquationProfile.FIXED_END_PLUCK,
      -> 0.0
      WaveEquationProfile.PERIODIC_SUPERPOSITION -> {
        val k1 = 2.0 * PI * cfg.harmonicNumber.toDouble() / l
        val k2 = 2.0 * k1
        0.5 * a * (-c * k1 * cos(k1 * x) + 0.65 * c * k2 * cos(k2 * x))
      }
    }
  }

  companion object {
    /** Evaluates `L`-periodic wrapped Gaussian pulse centered at [x0]. */
    private fun periodicGaussian(s: Double, l: Double, x0: Double, sigma: Double, a: Double): Double {
      val wrapped = (((s - x0) + 0.5 * l) % l + l) % l - 0.5 * l
      val z = wrapped / sigma
      return a * exp(-0.5 * z * z)
    }

    /** Derivative `-c d/dx [periodicGaussian]` for pure right-traveling wave initialization. */
    private fun periodicGaussianVelocityRight(
      s: Double,
      l: Double,
      x0: Double,
      sigma: Double,
      a: Double,
      c: Double,
    ): Double {
      val wrapped = (((s - x0) + 0.5 * l) % l + l) % l - 0.5 * l
      val z = wrapped / sigma
      return c * (wrapped / (sigma * sigma)) * a * exp(-0.5 * z * z)
    }

    /**
     * Evaluates odd `2L`-periodic extension of a Gaussian centered at [x0] inside `[0, L]`,
     * guaranteeing exact Dirichlet zero values at `x = 0` and `x = L` for d'Alembert reflection.
     */
    private fun oddPeriodicGaussian(s: Double, l: Double, x0: Double, sigma: Double, a: Double): Double {
      val period = 2.0 * l
      val w = ((s % period) + period) % period
      val sign: Double
      val xEff: Double
      if (w <= l) {
        sign = 1.0
        xEff = w
      } else {
        sign = -1.0
        xEff = period - w
      }
      // Subtract tiny endpoint offset so boundary value is strictly 0 even for wide pulses.
      val g = { x: Double ->
        val z = (x - x0) / sigma
        a * exp(-0.5 * z * z)
      }
      val edge = g(0.0)
      val raw = g(xEff) - edge
      return sign * raw
    }
  }
}
