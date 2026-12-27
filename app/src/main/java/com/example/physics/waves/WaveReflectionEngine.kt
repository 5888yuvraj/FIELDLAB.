package com.example.physics.waves

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

private fun canonicalZero(value: Double): Double = if (abs(value) == 0.0) 0.0 else value

/** Boundary type at `x = boundaryXM` for W28 — Reflection of Waves. */
enum class WaveReflectionBoundary(val label: String) {
  /** Rigid fixed boundary: `y(x_B, t) = 0`, `r = −1`, phase shift `π` (inverted). */
  FIXED("Fixed End"),

  /** Ideal massless free boundary: `∂y/∂x = 0` at `x_B`, `r = +1`, phase shift `0` (upright). */
  FREE("Free End"),

  /** Two stretched strings joined at `x_B` with impedances `Z₁ = √(T μ₁)` and `Z₂ = √(T μ₂)`. */
  IMPEDANCE_JUNCTION("Junction"),
}

/** Visualization mode inside W28 — localized pulse reflection vs steady-state standing wave. */
enum class WaveReflectionViewMode(val label: String) {
  PULSE("Pulse"),
  STANDING_WAVE("Standing Wave"),
}

/** Qualitative lifecycle stage of the localized pulse relative to the boundary at `x_B`. */
enum class ReflectionStage(val label: String) {
  APPROACHING("Approaching"),
  INTERACTING("At Boundary"),
  REFLECTED("Reflected"),
}

/**
 * Validated SI parameters for W28 — Reflection of Waves (Curriculum W47).
 *
 * Sign conventions:
 * - Incident wave travels in `+x` toward the boundary at `x = boundaryXM`.
 * - Displacement reflection coefficient `r = A_r / A_i`:
 *   - `FIXED`: `r = −1.0` (phase inversion by `π`)
 *   - `FREE`: `r = +1.0` (no phase inversion, `0 rad`)
 *   - `IMPEDANCE_JUNCTION`: `r = (Z₁ − Z₂) / (Z₁ + Z₂)`
 * - Energy reflection coefficient `R = |r|² ∈ [0, 1]` (always non-negative; never confused with signed `r`).
 * - Ideal lossless energy conservation: `R + T_E = 1.0`.
 */
data class WaveReflectionParameters(
  val boundary: WaveReflectionBoundary = WaveReflectionBoundary.FIXED,
  val viewMode: WaveReflectionViewMode = WaveReflectionViewMode.PULSE,
  val boundaryXM: Double = DEFAULT_BOUNDARY_X_M,
  val incidentAmplitudeM: Double = DEFAULT_AMPLITUDE_M,
  val pulseInitialCenterM: Double = DEFAULT_INITIAL_CENTER_M,
  val pulseWidthSigmaM: Double = DEFAULT_WIDTH_SIGMA_M,
  /** Shared string tension `T` (N) in the 1D string impedance model (`v_i = √(T/μ_i)`). */
  val tensionNewtons: Double = DEFAULT_TENSION_N,
  /** Incident medium linear mass density `μ₁` (kg/m). */
  val density1KgPerM: Double = DEFAULT_DENSITY_1,
  /** Transmitted medium linear mass density `μ₂` (kg/m), used for `IMPEDANCE_JUNCTION`. */
  val density2KgPerM: Double = DEFAULT_DENSITY_2,
  /** Sinusoidal wavelength `λ₁` (m) in medium 1 for standing-wave view. */
  val wavelengthM: Double = DEFAULT_WAVELENGTH_M,
) {
  init {
    require(boundaryXM.isFinite() && boundaryXM > 0.0) {
      "boundaryXM must be finite and > 0 m, got $boundaryXM"
    }
    require(incidentAmplitudeM.isFinite() && incidentAmplitudeM >= 0.0) {
      "incidentAmplitudeM must be finite and >= 0 m, got $incidentAmplitudeM"
    }
    require(pulseInitialCenterM.isFinite()) {
      "pulseInitialCenterM must be finite, got $pulseInitialCenterM"
    }
    require(pulseWidthSigmaM.isFinite() && pulseWidthSigmaM > 0.0) {
      "pulseWidthSigmaM must be finite and > 0 m, got $pulseWidthSigmaM"
    }
    require(tensionNewtons.isFinite() && tensionNewtons > 0.0) {
      "tensionNewtons must be finite and > 0 N, got $tensionNewtons"
    }
    require(density1KgPerM.isFinite() && density1KgPerM > 0.0) {
      "density1KgPerM must be finite and > 0 kg/m, got $density1KgPerM"
    }
    require(density2KgPerM.isFinite() && density2KgPerM > 0.0) {
      "density2KgPerM must be finite and > 0 kg/m, got $density2KgPerM"
    }
    require(wavelengthM.isFinite() && wavelengthM > 0.0) {
      "wavelengthM must be finite and > 0 m, got $wavelengthM"
    }
  }

  /** Wave speed in medium 1: `v₁ = √(T / μ₁)` (m/s). */
  val waveSpeed1MPerS: Double get() = sqrt(tensionNewtons / density1KgPerM)

  /** Wave speed in medium 2: `v₂ = √(T / μ₂)` (m/s). */
  val waveSpeed2MPerS: Double get() = sqrt(tensionNewtons / density2KgPerM)

  /** Characteristic mechanical impedance of string 1: `Z₁ = √(T μ₁) = μ₁ v₁` (kg/s). */
  val impedance1: Double get() = sqrt(tensionNewtons * density1KgPerM)

  /** Characteristic mechanical impedance of string 2: `Z₂ = √(T μ₂) = μ₂ v₂` (kg/s). */
  val impedance2: Double get() = sqrt(tensionNewtons * density2KgPerM)

  /** Signed displacement amplitude reflection coefficient `r = A_r / A_i ∈ [−1, +1]`. */
  val reflectionCoefficient: Double
    get() = when (boundary) {
      WaveReflectionBoundary.FIXED -> -1.0
      WaveReflectionBoundary.FREE -> 1.0
      WaveReflectionBoundary.IMPEDANCE_JUNCTION -> {
        canonicalZero((impedance1 - impedance2) / (impedance1 + impedance2))
      }
    }

  /** Signed displacement amplitude transmission coefficient `t_amp = A_t / A_i = 1 + r`. */
  val transmissionCoefficient: Double
    get() = when (boundary) {
      WaveReflectionBoundary.FIXED -> 0.0
      WaveReflectionBoundary.FREE -> 0.0
      WaveReflectionBoundary.IMPEDANCE_JUNCTION -> canonicalZero(1.0 + reflectionCoefficient)
    }

  /** Energy reflection coefficient `R = |r|² ∈ [0, 1]` (always non-negative). */
  val energyReflectionCoefficient: Double
    get() = canonicalZero(reflectionCoefficient * reflectionCoefficient)

  /** Energy transmission coefficient `T_E = 1 − R ∈ [0, 1]` for lossless 1D junction. */
  val energyTransmissionCoefficient: Double
    get() = when (boundary) {
      WaveReflectionBoundary.FIXED, WaveReflectionBoundary.FREE -> 0.0
      WaveReflectionBoundary.IMPEDANCE_JUNCTION -> {
        canonicalZero((4.0 * impedance1 * impedance2) / ((impedance1 + impedance2) * (impedance1 + impedance2)))
      }
    }

  /** Reflected displacement amplitude `A_r = r · A_i` (signed: negative means inverted). */
  val reflectedSignedAmplitudeM: Double
    get() = canonicalZero(reflectionCoefficient * incidentAmplitudeM)

  /** Transmitted displacement amplitude `A_t = t_amp · A_i` (m). */
  val transmittedAmplitudeM: Double
    get() = canonicalZero(transmissionCoefficient * incidentAmplitudeM)

  /** Phase shift introduced on reflection (rad): `π` when `r < 0`, `0` when `r ≥ 0`. */
  val reflectionPhaseShiftRad: Double
    get() = if (reflectionCoefficient < 0.0) PI else 0.0

  /** Frequency `f = v₁ / λ₁` (Hz) for the standing-wave demonstration. */
  val frequencyHz: Double get() = waveSpeed1MPerS / wavelengthM

  /** Angular frequency `ω = 2π f` (rad/s). */
  val angularFrequencyRadPerS: Double get() = 2.0 * PI * frequencyHz

  /** Wave number `k₁ = 2π / λ₁` (rad/m). */
  val waveNumber1RadPerM: Double get() = 2.0 * PI / wavelengthM

  /** True when reflection produces a `π` (180°) phase inversion. */
  val isPhaseInverted: Boolean get() = reflectionCoefficient < 0.0

  companion object {
    const val DEFAULT_BOUNDARY_X_M = 10.0
    const val DEFAULT_AMPLITUDE_M = 0.65
    const val DEFAULT_INITIAL_CENTER_M = 3.0
    const val DEFAULT_WIDTH_SIGMA_M = 0.75
    const val DEFAULT_TENSION_N = 16.0
    const val DEFAULT_DENSITY_1 = 1.0 // v₁ = 4.0 m/s, Z₁ = 4.0 kg/s
    const val DEFAULT_DENSITY_2 = 9.0 // v₂ = 1.33 m/s, Z₂ = 12.0 kg/s -> r = -0.5, R = 0.25, T_E = 0.75
    const val DEFAULT_WAVELENGTH_M = 4.0

    fun fixedEndPulse(): WaveReflectionParameters = WaveReflectionParameters(
      boundary = WaveReflectionBoundary.FIXED,
      viewMode = WaveReflectionViewMode.PULSE,
    )

    fun freeEndPulse(): WaveReflectionParameters = WaveReflectionParameters(
      boundary = WaveReflectionBoundary.FREE,
      viewMode = WaveReflectionViewMode.PULSE,
    )

    fun lightToHeavyJunction(): WaveReflectionParameters = WaveReflectionParameters(
      boundary = WaveReflectionBoundary.IMPEDANCE_JUNCTION,
      viewMode = WaveReflectionViewMode.PULSE,
      density1KgPerM = 1.0,
      density2KgPerM = 9.0, // Z₁ = 4, Z₂ = 12 -> r = -0.5 (inverted)
    )

    fun heavyToLightJunction(): WaveReflectionParameters = WaveReflectionParameters(
      boundary = WaveReflectionBoundary.IMPEDANCE_JUNCTION,
      viewMode = WaveReflectionViewMode.PULSE,
      density1KgPerM = 9.0,
      density2KgPerM = 1.0, // Z₁ = 12, Z₂ = 4 -> r = +0.5 (upright)
    )

    fun matchedJunction(): WaveReflectionParameters = WaveReflectionParameters(
      boundary = WaveReflectionBoundary.IMPEDANCE_JUNCTION,
      viewMode = WaveReflectionViewMode.PULSE,
      density1KgPerM = 4.0,
      density2KgPerM = 4.0, // Z₁ = Z₂ -> r = 0, T_E = 1
    )

    fun fixedStandingWave(): WaveReflectionParameters = WaveReflectionParameters(
      boundary = WaveReflectionBoundary.FIXED,
      viewMode = WaveReflectionViewMode.STANDING_WAVE,
      wavelengthM = 4.0,
    )

    fun freeStandingWave(): WaveReflectionParameters = WaveReflectionParameters(
      boundary = WaveReflectionBoundary.FREE,
      viewMode = WaveReflectionViewMode.STANDING_WAVE,
      wavelengthM = 4.0,
    )
  }
}

/** Local wave displacements and boundary metadata at `(xM, tSeconds)`. */
data class WaveReflectionSample(
  val xM: Double,
  val tSeconds: Double,
  val incidentM: Double,
  val reflectedM: Double,
  val transmittedM: Double,
  val resultantM: Double,
  val isTransmittedRegion: Boolean,
)

/**
 * Pure Kotlin/JVM analytical engine for W28 — Reflection of Waves (Curriculum W47).
 *
 * Uses the exact method-of-images identity `y_ref(x, t) = r · y_inc(2 x_B − x, t)` so that:
 * - Fixed boundary (`r = −1`): `y_res(x_B, t) = 0` identically (node, `π` phase inversion).
 * - Free boundary (`r = +1`): `∂y_res/∂x(x_B, t) = 0` identically (antinode, no inversion).
 * - Impedance junction (`r = (Z₁−Z₂)/(Z₁+Z₂)`): displacement continuity `y_1(x_B,t) = y_2(x_B,t)`
 *   and lossless energy conservation `R + T_E = 1.0`.
 */
class WaveReflectionEngine(
  initialParameters: WaveReflectionParameters = WaveReflectionParameters.fixedEndPulse(),
) {
  var parameters: WaveReflectionParameters = initialParameters
    private set

  var timeSeconds: Double = 0.0
    private set

  fun configure(newParameters: WaveReflectionParameters, resetTime: Boolean = false) {
    parameters = newParameters
    if (resetTime) timeSeconds = 0.0
  }

  fun reset() {
    timeSeconds = 0.0
  }

  fun setTime(tSeconds: Double) {
    require(tSeconds.isFinite() && tSeconds >= 0.0) { "tSeconds must be finite and >= 0" }
    timeSeconds = tSeconds
  }

  /** Advances clock deterministically. Returns `false` if invalid step. */
  fun step(dtSeconds: Double): Boolean {
    if (!dtSeconds.isFinite() || dtSeconds <= 0.0) return false
    val next = timeSeconds + dtSeconds
    if (!next.isFinite() || next <= timeSeconds) return false
    timeSeconds = next
    return true
  }

  /** Time when the incident pulse center reaches the boundary `x_B`. */
  val boundaryArrivalTimeSeconds: Double
    get() = (parameters.boundaryXM - parameters.pulseInitialCenterM) / parameters.waveSpeed1MPerS

  /** Current pulse center moving in `+x` toward `x_B`. */
  fun incidentCenterAt(tSeconds: Double = timeSeconds): Double =
    parameters.pulseInitialCenterM + parameters.waveSpeed1MPerS * tSeconds

  /** Current reflected image pulse center moving in `−x` away from `x_B`. */
  fun reflectedCenterAt(tSeconds: Double = timeSeconds): Double =
    2.0 * parameters.boundaryXM - incidentCenterAt(tSeconds)

  /** Current qualitative stage of the pulse reflection lifecycle. */
  fun stageAt(tSeconds: Double = timeSeconds): ReflectionStage {
    val dist = incidentCenterAt(tSeconds) - parameters.boundaryXM
    val threshold = 2.2 * parameters.pulseWidthSigmaM
    return when {
      dist < -threshold -> ReflectionStage.APPROACHING
      dist <= threshold -> ReflectionStage.INTERACTING
      else -> ReflectionStage.REFLECTED
    }
  }

  /** Evaluates incident, reflected, transmitted, and resultant displacements at `(xM, tSeconds)`. */
  fun evaluate(xM: Double, tSeconds: Double = timeSeconds): WaveReflectionSample {
    require(xM.isFinite() && tSeconds.isFinite()) { "xM and tSeconds must be finite" }
    val p = parameters
    val inTransmitted = xM > p.boundaryXM + BOUNDARY_EPS

    if (inTransmitted) {
      if (p.boundary != WaveReflectionBoundary.IMPEDANCE_JUNCTION) {
        return WaveReflectionSample(xM, tSeconds, 0.0, 0.0, 0.0, 0.0, isTransmittedRegion = true)
      }
      val trans = evaluateTransmitted(xM, tSeconds)
      return WaveReflectionSample(xM, tSeconds, 0.0, 0.0, trans, trans, isTransmittedRegion = true)
    }

    val yInc = evaluateIncidentUnbounded(xM, tSeconds)
    val yRef = canonicalZero(p.reflectionCoefficient * evaluateIncidentUnbounded(2.0 * p.boundaryXM - xM, tSeconds))
    return WaveReflectionSample(
      xM = xM,
      tSeconds = tSeconds,
      incidentM = yInc,
      reflectedM = yRef,
      transmittedM = 0.0,
      resultantM = canonicalZero(yInc + yRef),
      isTransmittedRegion = false,
    )
  }

  /** Exact left-side spatial slope `∂y_res / ∂x` at the boundary `x_B⁻`: `(1 − r) · ∂y_inc/∂x(x_B, t)`. */
  fun boundarySlopeAt(tSeconds: Double = timeSeconds): Double {
    require(tSeconds.isFinite()) { "tSeconds must be finite" }
    val p = parameters
    val dyIncDx = when (p.viewMode) {
      WaveReflectionViewMode.PULSE -> {
        val dx = p.boundaryXM - incidentCenterAt(tSeconds)
        val sigmaSq = p.pulseWidthSigmaM * p.pulseWidthSigmaM
        evaluateIncidentUnbounded(p.boundaryXM, tSeconds) * (-dx / sigmaSq)
      }
      WaveReflectionViewMode.STANDING_WAVE -> {
        val theta = -p.angularFrequencyRadPerS * tSeconds
        p.incidentAmplitudeM * p.waveNumber1RadPerM * cos(theta)
      }
    }
    return canonicalZero((1.0 - p.reflectionCoefficient) * dyIncDx)
  }

  /** Returns node or antinode positions inside `[0, boundaryXM]` for standing-wave view. */
  fun standingWaveNodesAndAntinodes(): Pair<List<Double>, List<Double>> {
    val p = parameters
    val halfLambda = p.wavelengthM * 0.5
    val nodes = ArrayList<Double>()
    val antinodes = ArrayList<Double>()
    var n = 0
    while (true) {
      val offset = n * halfLambda
      val nodeX = if (p.boundary == WaveReflectionBoundary.FIXED) {
        p.boundaryXM - offset
      } else {
        p.boundaryXM - (n + 0.5) * halfLambda
      }
      val antiX = if (p.boundary == WaveReflectionBoundary.FIXED) {
        p.boundaryXM - (n + 0.5) * halfLambda
      } else {
        p.boundaryXM - offset
      }
      if (nodeX >= -1e-9 && nodeX <= p.boundaryXM + 1e-9) nodes.add(nodeX.coerceIn(0.0, p.boundaryXM))
      if (antiX >= -1e-9 && antiX <= p.boundaryXM + 1e-9) antinodes.add(antiX.coerceIn(0.0, p.boundaryXM))
      if (nodeX < 0.0 && antiX < 0.0) break
      n++
    }
    return Pair(nodes.sorted(), antinodes.sorted())
  }

  /** Samples displacements across `[xStartM, xEndM]`. */
  fun sampleProfile(
    xStartM: Double,
    xEndM: Double,
    sampleCount: Int = DEFAULT_PROFILE_SAMPLES,
    tSeconds: Double = timeSeconds,
  ): List<WaveReflectionSample> {
    require(xStartM.isFinite() && xEndM.isFinite() && xEndM > xStartM) { "Invalid spatial range" }
    require(sampleCount >= 2) { "sampleCount must be >= 2" }
    val span = xEndM - xStartM
    val denom = (sampleCount - 1).toDouble()
    val out = ArrayList<WaveReflectionSample>(sampleCount)
    for (i in 0 until sampleCount) {
      out.add(evaluate(xStartM + span * (i / denom), tSeconds))
    }
    return out
  }

  private fun evaluateIncidentUnbounded(xM: Double, tSeconds: Double): Double {
    val p = parameters
    if (p.incidentAmplitudeM == 0.0) return 0.0
    return when (p.viewMode) {
      WaveReflectionViewMode.PULSE -> {
        val dx = xM - incidentCenterAt(tSeconds)
        val exponent = -(dx * dx) / (2.0 * p.pulseWidthSigmaM * p.pulseWidthSigmaM)
        if (exponent < -700.0) 0.0 else canonicalZero(p.incidentAmplitudeM * exp(exponent))
      }
      WaveReflectionViewMode.STANDING_WAVE -> {
        val theta = p.waveNumber1RadPerM * (xM - p.boundaryXM) - p.angularFrequencyRadPerS * tSeconds
        canonicalZero(p.incidentAmplitudeM * sin(theta))
      }
    }
  }

  private fun evaluateTransmitted(xM: Double, tSeconds: Double): Double {
    val p = parameters
    if (p.transmittedAmplitudeM == 0.0) return 0.0
    val ratioV = p.waveSpeed2MPerS / p.waveSpeed1MPerS
    return when (p.viewMode) {
      WaveReflectionViewMode.PULSE -> {
        // Equivalent arrival time mapping: t_eff(x) = t - (x - x_B)/v₂
        val equivalentX1 = p.boundaryXM - (xM - p.boundaryXM) / ratioV
        val dx = equivalentX1 - incidentCenterAt(tSeconds)
        val exponent = -(dx * dx) / (2.0 * p.pulseWidthSigmaM * p.pulseWidthSigmaM)
        if (exponent < -700.0) 0.0 else canonicalZero(p.transmittedAmplitudeM * exp(exponent))
      }
      WaveReflectionViewMode.STANDING_WAVE -> {
        val k2 = p.angularFrequencyRadPerS / p.waveSpeed2MPerS
        val theta = k2 * (xM - p.boundaryXM) - p.angularFrequencyRadPerS * tSeconds
        canonicalZero(p.transmittedAmplitudeM * sin(theta))
      }
    }
  }

  companion object {
    const val DEFAULT_PROFILE_SAMPLES: Int = 160
    private const val BOUNDARY_EPS: Double = 1e-12

    /** Helper for computing displacement reflection coefficient `r = (Z₁ − Z₂) / (Z₁ + Z₂)`. */
    fun reflectionCoefficientFromImpedance(z1: Double, z2: Double): Double {
      require(z1.isFinite() && z1 > 0.0 && z2.isFinite() && z2 > 0.0) {
        "Impedances must be finite and > 0"
      }
      return canonicalZero((z1 - z2) / (z1 + z2))
    }

    /** Non-negative energy reflection coefficient `R = |r|²`. */
    fun energyReflectance(amplitudeReflectionCoeff: Double): Double {
      require(amplitudeReflectionCoeff.isFinite()) { "r must be finite" }
      return canonicalZero(amplitudeReflectionCoeff * amplitudeReflectionCoeff)
    }

    /** Dimensionless sinusoidal envelope factor `|1 + r e^(−2ikd)|` at distance `d` from boundary. */
    fun standingEnvelopeFactor(r: Double, distanceFromBoundaryM: Double, wavelengthM: Double): Double {
      require(r.isFinite() && distanceFromBoundaryM.isFinite() && wavelengthM > 0.0)
      val twoKd = 4.0 * PI * distanceFromBoundaryM / wavelengthM
      val inside = 1.0 + r * r + 2.0 * r * cos(twoKd)
      return sqrt(inside.coerceAtLeast(0.0))
    }
  }
}
