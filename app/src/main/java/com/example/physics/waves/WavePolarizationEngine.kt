package com.example.physics.waves

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/** Whether the incident transverse wave has a definite phase relation or is ideally unpolarized. */
enum class PolarizationIncidentKind(val label: String) {
  POLARIZED("Polarized"),
  UNPOLARIZED("Unpolarized"),
}

/** Classification of the transverse electric-field (or displacement) polarization state. */
enum class PolarizationState(val label: String) {
  ZERO_FIELD("Zero field"),
  UNPOLARIZED("Unpolarized"),
  LINEAR_HORIZONTAL("Linear (H, 0°)"),
  LINEAR_VERTICAL("Linear (V, 90°)"),
  LINEAR_OBLIQUE("Linear (Oblique)"),
  CIRCULAR_CW("Circular (CW)"),
  CIRCULAR_CCW("Circular (CCW)"),
  ELLIPTICAL_CW("Elliptical (CW)"),
  ELLIPTICAL_CCW("Elliptical (CCW)"),
}

/** Instantaneous transverse field vector components at a fixed plane (or traveling position `z`). */
data class PolarizationFieldSample(
  val ex: Double,
  val ey: Double,
  val magnitude: Double,
  val instantaneousAngleRad: Double,
)

/** Summary of transmitted intensities through sequential ideal linear polarizer and analyzer. */
data class PolarizerAnalyzerResult(
  val incidentIntensity: Double,
  val afterPolarizerIntensity: Double,
  val afterAnalyzerIntensity: Double,
  val polarizerTransmissionFraction: Double,
  val analyzerTransmissionFraction: Double,
  val totalTransmissionFraction: Double,
  val relativeAngleDeg: Double,
)

/** Fresnel reflection & Brewster-angle analysis for a non-magnetic dielectric interface. */
data class BrewsterReflectionResult(
  val brewsterAngleRad: Double,
  val brewsterAngleDeg: Double,
  val incidentAngleRad: Double,
  val refractedAngleRad: Double?,
  val isTotalInternalReflection: Boolean,
  val isAtBrewsterAngle: Boolean,
  val reflectanceS: Double,
  val reflectanceP: Double,
  val transmittanceS: Double,
  val transmittanceP: Double,
  /** Degree of linear polarization of the reflected beam for unpolarized incident light `∈ [0, 1]`. */
  val reflectedDegreeOfPolarization: Double,
)

/**
 * Validated SI/dimensionless parameters for W36 — Polarization of Waves (Curriculum W54).
 *
 * Conventions:
 * - Wave propagates along **`+z`**, while the transverse field oscillates in the **`x–y`** plane:
 *   `Eₓ(t) = Aₓ cos(ωt)` and `Eᵧ(t) = Aᵧ cos(ωt + δ)`.
 * - Handedness (`CW` vs `CCW`) is stated for an observer looking back toward the source
 *   (`+x` right, `+y` up, `+z` toward observer): `sin(δ) > 0` rotates clockwise, `sin(δ) < 0`
 *   rotates counter-clockwise.
 * - Brewster's law (`tan θ_B = n₂ / n₁`) assumes isotropic, lossless, non-magnetic (`μ₁ = μ₂ = μ₀`)
 *   dielectric media separated by a flat interface.
 * - Note: Not all electromagnetic waves are linearly polarized; ideal longitudinal waves oscillate
 *   strictly parallel to propagation and therefore cannot exhibit ordinary transverse polarization.
 */
data class WavePolarizationParameters(
  val incidentKind: PolarizationIncidentKind = PolarizationIncidentKind.POLARIZED,
  /** Horizontal field component amplitude `Aₓ ≥ 0`. */
  val amplitudeX: Double = DEFAULT_AMPLITUDE,
  /** Vertical field component amplitude `Aᵧ ≥ 0`. */
  val amplitudeY: Double = 0.0,
  /** Phase offset `δ` (rad) of `Eᵧ` relative to `Eₓ`: `Eᵧ = Aᵧ cos(ωt + δ)`. */
  val phaseDiffRad: Double = 0.0,
  /** Reference angular frequency `ω = 2π f` (rad/s) for time evolution. */
  val frequencyHz: Double = DEFAULT_FREQUENCY_HZ,
  /** Incident average intensity `I₀ ≥ 0` entering the polarizer/analyzer stage. */
  val incidentIntensity: Double = 1.0,
  /** First ideal linear polarizer transmission axis angle `θ₁` (deg, measured from `+x`). */
  val polarizerAxisDeg: Double = 0.0,
  /** Second ideal linear polarizer (analyzer) transmission axis angle `θ₂` (deg, measured from `+x`). */
  val analyzerAxisDeg: Double = 0.0,
  /** Refractive index of incident dielectric medium `n₁ > 0`. */
  val refractiveIndex1: Double = DEFAULT_N1,
  /** Refractive index of transmitting dielectric medium `n₂ > 0`. */
  val refractiveIndex2: Double = DEFAULT_N2,
  /** Angle of incidence `θ_i` (deg) measured from the boundary normal. */
  val incidentAngleDeg: Double = DEFAULT_BREWSTER_DEG,
) {
  init {
    require(amplitudeX.isFinite() && amplitudeX >= 0.0) {
      "amplitudeX must be finite and >= 0, got $amplitudeX"
    }
    require(amplitudeY.isFinite() && amplitudeY >= 0.0) {
      "amplitudeY must be finite and >= 0, got $amplitudeY"
    }
    require(phaseDiffRad.isFinite()) {
      "phaseDiffRad must be finite, got $phaseDiffRad"
    }
    require(frequencyHz.isFinite() && frequencyHz > 0.0) {
      "frequencyHz must be finite and > 0 Hz, got $frequencyHz"
    }
    require(incidentIntensity.isFinite() && incidentIntensity >= 0.0) {
      "incidentIntensity must be finite and >= 0, got $incidentIntensity"
    }
    require(polarizerAxisDeg.isFinite()) {
      "polarizerAxisDeg must be finite, got $polarizerAxisDeg"
    }
    require(analyzerAxisDeg.isFinite()) {
      "analyzerAxisDeg must be finite, got $analyzerAxisDeg"
    }
    require(refractiveIndex1.isFinite() && refractiveIndex1 > 0.0) {
      "refractiveIndex1 must be finite and > 0, got $refractiveIndex1"
    }
    require(refractiveIndex2.isFinite() && refractiveIndex2 > 0.0) {
      "refractiveIndex2 must be finite and > 0, got $refractiveIndex2"
    }
    require(incidentAngleDeg.isFinite() && incidentAngleDeg in 0.0..<90.0) {
      "incidentAngleDeg must be finite and in [0, 90), got $incidentAngleDeg"
    }
  }

  /** Wrapped phase difference `δ ∈ (−π, π]`, reusing W24's phase-wrapping helper. */
  val wrappedPhaseDiffRad: Double
    get() = WaveDisplacementPhaseParameters.wrapMinusPiToPi(phaseDiffRad)

  /** Wrapped phase difference in degrees `(−180°, 180°]`. */
  val wrappedPhaseDiffDeg: Double
    get() = wrappedPhaseDiffRad * 180.0 / PI

  /** Angular frequency `ω = 2π f` (rad/s). */
  val angularFrequencyRadPerS: Double
    get() = 2.0 * PI * frequencyHz

  /** Peak resultant amplitude scale `√(Aₓ² + Aᵧ²)`. */
  val combinedAmplitude: Double
    get() = hypot(amplitudeX, amplitudeY)

  /** Classified polarization state of the incident wave before any polarizer. */
  val polarizationState: PolarizationState
    get() = WavePolarizationEngine.classifyState(
      incidentKind = incidentKind,
      amplitudeX = amplitudeX,
      amplitudeY = amplitudeY,
      phaseDiffRad = phaseDiffRad,
    )

  /**
   * Polarization ellipse major-axis orientation angle `ψ ∈ (−90°, 90°]` measured from `+x`,
   * or `null` when undefined (circular, unpolarized, or zero field).
   */
  val orientationAngleDeg: Double?
    get() {
      val state = polarizationState
      if (state == PolarizationState.ZERO_FIELD ||
        state == PolarizationState.UNPOLARIZED ||
        state == PolarizationState.CIRCULAR_CW ||
        state == PolarizationState.CIRCULAR_CCW
      ) {
        return null
      }
      val ax2 = amplitudeX * amplitudeX
      val ay2 = amplitudeY * amplitudeY
      val num = 2.0 * amplitudeX * amplitudeY * cos(wrappedPhaseDiffRad)
      val den = ax2 - ay2
      val psiRad = if (abs(num) < EPS && abs(den) < EPS) {
        0.0
      } else {
        0.5 * atan2(num, den)
      }
      var deg = psiRad * 180.0 / PI
      if (deg <= -90.0 + 1e-9) deg += 180.0
      if (abs(deg) < 1e-9) deg = 0.0
      return deg
    }

  /** Relative angle `θ = θ₂ − θ₁` between analyzer and polarizer axes, wrapped into `[0°, 180°)`. */
  val relativeAnalyzerAngleDeg: Double
    get() = WavePolarizationEngine.wrapZeroTo180(analyzerAxisDeg - polarizerAxisDeg)

  /** Brewster angle `θ_B = arctan(n₂ / n₁)` (rad). */
  val brewsterAngleRad: Double
    get() = atan(refractiveIndex2 / refractiveIndex1)

  /** Brewster angle `θ_B` (deg). */
  val brewsterAngleDeg: Double
    get() = brewsterAngleRad * 180.0 / PI

  companion object {
    const val DEFAULT_AMPLITUDE = 1.0
    const val DEFAULT_FREQUENCY_HZ = 0.65
    const val DEFAULT_N1 = 1.0
    const val DEFAULT_N2 = 1.5
    const val DEFAULT_BREWSTER_DEG = 56.31
    private const val EPS = 1e-9

    fun horizontal(): WavePolarizationParameters = WavePolarizationParameters(
      incidentKind = PolarizationIncidentKind.POLARIZED,
      amplitudeX = 1.0,
      amplitudeY = 0.0,
      phaseDiffRad = 0.0,
      polarizerAxisDeg = 0.0,
      analyzerAxisDeg = 0.0,
    )

    fun vertical(): WavePolarizationParameters = WavePolarizationParameters(
      incidentKind = PolarizationIncidentKind.POLARIZED,
      amplitudeX = 0.0,
      amplitudeY = 1.0,
      phaseDiffRad = 0.0,
      polarizerAxisDeg = 90.0,
      analyzerAxisDeg = 90.0,
    )

    fun diagonal(): WavePolarizationParameters = WavePolarizationParameters(
      incidentKind = PolarizationIncidentKind.POLARIZED,
      amplitudeX = 0.85,
      amplitudeY = 0.85,
      phaseDiffRad = 0.0,
      polarizerAxisDeg = 45.0,
      analyzerAxisDeg = 45.0,
    )

    fun circular(): WavePolarizationParameters = WavePolarizationParameters(
      incidentKind = PolarizationIncidentKind.POLARIZED,
      amplitudeX = 0.90,
      amplitudeY = 0.90,
      phaseDiffRad = PI * 0.5,
      polarizerAxisDeg = 0.0,
      analyzerAxisDeg = 45.0,
    )

    fun elliptical(): WavePolarizationParameters = WavePolarizationParameters(
      incidentKind = PolarizationIncidentKind.POLARIZED,
      amplitudeX = 1.0,
      amplitudeY = 0.60,
      phaseDiffRad = PI / 3.0,
      polarizerAxisDeg = 0.0,
      analyzerAxisDeg = 30.0,
    )

    fun unpolarized(): WavePolarizationParameters = WavePolarizationParameters(
      incidentKind = PolarizationIncidentKind.UNPOLARIZED,
      amplitudeX = 0.85,
      amplitudeY = 0.85,
      phaseDiffRad = 0.0,
      polarizerAxisDeg = 0.0,
      analyzerAxisDeg = 30.0,
    )

    fun crossedPolarizers(): WavePolarizationParameters = WavePolarizationParameters(
      incidentKind = PolarizationIncidentKind.UNPOLARIZED,
      amplitudeX = 0.85,
      amplitudeY = 0.85,
      phaseDiffRad = 0.0,
      polarizerAxisDeg = 0.0,
      analyzerAxisDeg = 90.0,
    )

    fun parallelPolarizers(): WavePolarizationParameters = WavePolarizationParameters(
      incidentKind = PolarizationIncidentKind.UNPOLARIZED,
      amplitudeX = 0.85,
      amplitudeY = 0.85,
      phaseDiffRad = 0.0,
      polarizerAxisDeg = 20.0,
      analyzerAxisDeg = 20.0,
    )

    fun brewsterAngle(): WavePolarizationParameters {
      val n1 = 1.0
      val n2 = 1.5
      return WavePolarizationParameters(
        incidentKind = PolarizationIncidentKind.UNPOLARIZED,
        amplitudeX = 0.85,
        amplitudeY = 0.85,
        phaseDiffRad = 0.0,
        polarizerAxisDeg = 0.0,
        analyzerAxisDeg = 0.0,
        refractiveIndex1 = n1,
        refractiveIndex2 = n2,
        incidentAngleDeg = atan(n2 / n1) * 180.0 / PI,
      )
    }
  }
}

/**
 * Pure Kotlin/JVM physics engine for W36 — Polarization of Waves (Curriculum W54).
 *
 * Covers orthogonal transverse field reconstruction, state classification, ideal linear
 * polarizer/analyzer transmission (Malus's law & unpolarized `I₀/2`), and Brewster's law
 * with exact non-magnetic dielectric Fresnel reflectances.
 */
class WavePolarizationEngine(
  initialParameters: WavePolarizationParameters = WavePolarizationParameters.diagonal(),
) {
  var parameters: WavePolarizationParameters = initialParameters
    private set

  var timeSeconds: Double = 0.0
    private set

  fun configure(newParameters: WavePolarizationParameters) {
    parameters = newParameters
  }

  fun reset() {
    timeSeconds = 0.0
  }

  fun step(dtSeconds: Double): Boolean {
    if (!dtSeconds.isFinite() || dtSeconds <= 0.0) return false
    val next = timeSeconds + dtSeconds
    if (!next.isFinite() || next <= timeSeconds) return false
    timeSeconds = next
    return true
  }

  /**
   * Evaluates instantaneous orthogonal field components at phase offset `spatialPhaseRad`
   * (e.g. `kz`) and time [tSeconds]:
   * `Eₓ = Aₓ cos(ωt − kz)`, `Eᵧ = Aᵧ cos(ωt − kz + δ)`.
   */
  fun fieldAt(
    tSeconds: Double = timeSeconds,
    spatialPhaseRad: Double = 0.0,
  ): PolarizationFieldSample {
    require(tSeconds.isFinite() && spatialPhaseRad.isFinite()) {
      "Time and spatial phase must be finite"
    }
    val p = parameters
    val arg = p.angularFrequencyRadPerS * tSeconds - spatialPhaseRad
    val ex = p.amplitudeX * cos(arg)
    val ey = p.amplitudeY * cos(arg + p.wrappedPhaseDiffRad)
    val mag = hypot(ex, ey)
    val ang = if (mag < 1e-12) 0.0 else atan2(ey, ex)
    return PolarizationFieldSample(ex = ex, ey = ey, magnitude = mag, instantaneousAngleRad = ang)
  }

  /** Samples one full closed period of the transverse `(Eₓ, Eᵧ)` trajectory. */
  fun sampleTrajectory(sampleCount: Int = 96): List<PolarizationFieldSample> {
    require(sampleCount >= 8) { "sampleCount must be >= 8" }
    val p = parameters
    val out = ArrayList<PolarizationFieldSample>(sampleCount + 1)
    for (i in 0..sampleCount) {
      val phase = (i.toDouble() / sampleCount.toDouble()) * 2.0 * PI
      val ex = p.amplitudeX * cos(phase)
      val ey = p.amplitudeY * cos(phase + p.wrappedPhaseDiffRad)
      val mag = hypot(ex, ey)
      val ang = if (mag < 1e-12) 0.0 else atan2(ey, ex)
      out.add(PolarizationFieldSample(ex, ey, mag, ang))
    }
    return out
  }

  /**
   * Evaluates ideal sequential linear polarizer (`θ₁`) and analyzer (`θ₂`) transmission.
   * - Unpolarized incident light: `I₁ = I₀ / 2`, then Malus's law `I₂ = I₁ cos²(θ₂ − θ₁)`.
   * - Polarized incident light: exact cycle-averaged projection onto `θ₁`
   *   `T₁ = (Aₓ² cos²θ₁ + Aᵧ² sin²θ₁ + Aₓ Aᵧ sin(2θ₁) cos δ) / (Aₓ² + Aᵧ²)`,
   *   then Malus's law `I₂ = I₁ cos²(θ₂ − θ₁)`.
   */
  fun analyzePolarizers(
    polarizerAxisDeg: Double = parameters.polarizerAxisDeg,
    analyzerAxisDeg: Double = parameters.analyzerAxisDeg,
  ): PolarizerAnalyzerResult {
    require(polarizerAxisDeg.isFinite() && analyzerAxisDeg.isFinite())
    val p = parameters
    val i0 = p.incidentIntensity
    val theta1 = polarizerAxisDeg * PI / 180.0
    val relRad = (analyzerAxisDeg - polarizerAxisDeg) * PI / 180.0

    val t1 = when (p.incidentKind) {
      PolarizationIncidentKind.UNPOLARIZED -> 0.5
      PolarizationIncidentKind.POLARIZED -> {
        val denom = p.amplitudeX * p.amplitudeX + p.amplitudeY * p.amplitudeY
        if (denom < 1e-12) {
          0.0
        } else {
          val c1 = cos(theta1)
          val s1 = sin(theta1)
          val num = p.amplitudeX * p.amplitudeX * c1 * c1 +
            p.amplitudeY * p.amplitudeY * s1 * s1 +
            2.0 * p.amplitudeX * p.amplitudeY * c1 * s1 * cos(p.wrappedPhaseDiffRad)
          (num / denom).coerceIn(0.0, 1.0)
        }
      }
    }
    val i1 = i0 * t1
    val t2 = malusFraction(relRad)
    val i2 = i1 * t2
    val totalFrac = if (i0 > 0.0) (i2 / i0).coerceIn(0.0, 1.0) else 0.0

    return PolarizerAnalyzerResult(
      incidentIntensity = i0,
      afterPolarizerIntensity = i1,
      afterAnalyzerIntensity = i2,
      polarizerTransmissionFraction = t1,
      analyzerTransmissionFraction = t2,
      totalTransmissionFraction = totalFrac,
      relativeAngleDeg = wrapZeroTo180(analyzerAxisDeg - polarizerAxisDeg),
    )
  }

  /** Evaluates transmitted intensity over analyzer angles `[0°, 180°]` for the Malus graph. */
  fun sampleMalusCurve(sampleCount: Int = 91): List<Pair<Double, Double>> {
    require(sampleCount >= 3)
    val out = ArrayList<Pair<Double, Double>>(sampleCount)
    for (i in 0 until sampleCount) {
      val deg = (i.toDouble() / (sampleCount - 1).toDouble()) * 180.0
      val res = analyzePolarizers(analyzerAxisDeg = deg)
      out.add(deg to res.totalTransmissionFraction)
    }
    return out
  }

  /** Evaluates Brewster angle and exact non-magnetic dielectric Fresnel reflectances. */
  fun analyzeBrewsterReflection(
    incidentAngleDeg: Double = parameters.incidentAngleDeg,
  ): BrewsterReflectionResult {
    require(incidentAngleDeg.isFinite() && incidentAngleDeg in 0.0..<90.0) {
      "incidentAngleDeg must be in [0, 90), got $incidentAngleDeg"
    }
    val n1 = parameters.refractiveIndex1
    val n2 = parameters.refractiveIndex2
    val thetaB = atan(n2 / n1)
    val thetaBDeg = thetaB * 180.0 / PI
    val thetaI = incidentAngleDeg * PI / 180.0
    val sinT = (n1 / n2) * sin(thetaI)
    val isBrewster = abs(incidentAngleDeg - thetaBDeg) <= 0.6

    if (sinT >= 1.0) {
      return BrewsterReflectionResult(
        brewsterAngleRad = thetaB,
        brewsterAngleDeg = thetaBDeg,
        incidentAngleRad = thetaI,
        refractedAngleRad = null,
        isTotalInternalReflection = true,
        isAtBrewsterAngle = false,
        reflectanceS = 1.0,
        reflectanceP = 1.0,
        transmittanceS = 0.0,
        transmittanceP = 0.0,
        reflectedDegreeOfPolarization = 0.0,
      )
    }

    val thetaT = asin(sinT.coerceIn(-1.0, 1.0))
    val cosI = cos(thetaI)
    val cosT = cos(thetaT)

    val rsDen = n1 * cosI + n2 * cosT
    val rs = if (rsDen > 1e-12) (n1 * cosI - n2 * cosT) / rsDen else 0.0
    val rpDen = n2 * cosI + n1 * cosT
    val rp = if (rpDen > 1e-12) (n2 * cosI - n1 * cosT) / rpDen else 0.0

    val rS = (rs * rs).coerceIn(0.0, 1.0)
    val rP = (rp * rp).coerceIn(0.0, 1.0)
    val sumR = rS + rP
    val dop = if (sumR > 1e-12) (abs(rS - rP) / sumR).coerceIn(0.0, 1.0) else 0.0

    return BrewsterReflectionResult(
      brewsterAngleRad = thetaB,
      brewsterAngleDeg = thetaBDeg,
      incidentAngleRad = thetaI,
      refractedAngleRad = thetaT,
      isTotalInternalReflection = false,
      isAtBrewsterAngle = isBrewster,
      reflectanceS = rS,
      reflectanceP = rP,
      transmittanceS = (1.0 - rS).coerceIn(0.0, 1.0),
      transmittanceP = (1.0 - rP).coerceIn(0.0, 1.0),
      reflectedDegreeOfPolarization = dop,
    )
  }

  companion object {
    private const val AMP_ZERO_EPS = 1e-6
    private const val AMP_EQUAL_REL_TOL = 0.03
    private const val PHASE_TOL_RAD = 4.0 * PI / 180.0

    /** Pure Malus's law transmission fraction `cos²(θ)`. */
    fun malusFraction(relativeAngleRad: Double): Double {
      require(relativeAngleRad.isFinite()) { "relativeAngleRad must be finite" }
      val c = cos(relativeAngleRad)
      return (c * c).coerceIn(0.0, 1.0)
    }

    /** Ideal linear polarizer average transmission for unpolarized incident light: `I₀ / 2`. */
    fun unpolarizedTransmission(incidentIntensity: Double): Double {
      require(incidentIntensity.isFinite() && incidentIntensity >= 0.0) {
        "incidentIntensity must be finite and >= 0"
      }
      return incidentIntensity * 0.5
    }

    /** Pure Brewster's law angle `θ_B = arctan(n₂ / n₁)` (rad). */
    fun brewsterAngleRad(n1: Double, n2: Double): Double {
      require(n1.isFinite() && n1 > 0.0) { "n1 must be finite and > 0, got $n1" }
      require(n2.isFinite() && n2 > 0.0) { "n2 must be finite and > 0, got $n2" }
      return atan(n2 / n1)
    }

    /** Wraps an axis angle in degrees into `[0°, 180°)`. */
    fun wrapZeroTo180(angleDeg: Double): Double {
      require(angleDeg.isFinite()) { "angleDeg must be finite" }
      var w = angleDeg % 180.0
      if (w < 0.0) w += 180.0
      if (w >= 180.0) w = 0.0
      return if (w == 0.0) 0.0 else w
    }

    /** Classifies the polarization state from incident kind, amplitudes, and phase difference. */
    fun classifyState(
      incidentKind: PolarizationIncidentKind,
      amplitudeX: Double,
      amplitudeY: Double,
      phaseDiffRad: Double,
    ): PolarizationState {
      if (incidentKind == PolarizationIncidentKind.UNPOLARIZED) {
        return PolarizationState.UNPOLARIZED
      }
      val axZero = amplitudeX <= AMP_ZERO_EPS
      val ayZero = amplitudeY <= AMP_ZERO_EPS
      if (axZero && ayZero) return PolarizationState.ZERO_FIELD
      if (ayZero) return PolarizationState.LINEAR_HORIZONTAL
      if (axZero) return PolarizationState.LINEAR_VERTICAL

      val wrapped = WaveDisplacementPhaseParameters.wrapMinusPiToPi(phaseDiffRad)
      val absDelta = abs(wrapped)
      if (absDelta <= PHASE_TOL_RAD || abs(absDelta - PI) <= PHASE_TOL_RAD) {
        return PolarizationState.LINEAR_OBLIQUE
      }

      val isQuad = abs(absDelta - PI * 0.5) <= PHASE_TOL_RAD
      val ampScale = maxOf(amplitudeX, amplitudeY)
      val isEqual = abs(amplitudeX - amplitudeY) <= AMP_EQUAL_REL_TOL * ampScale
      val clockwise = sin(wrapped) > 0.0

      return when {
        isQuad && isEqual && clockwise -> PolarizationState.CIRCULAR_CW
        isQuad && isEqual && !clockwise -> PolarizationState.CIRCULAR_CCW
        clockwise -> PolarizationState.ELLIPTICAL_CW
        else -> PolarizationState.ELLIPTICAL_CCW
      }
    }
  }
}
