package com.example.physics.waves

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/** Geometry experiment mode inside W30/W35 — Diffraction of Waves. */
enum class DiffractionGeometry(val label: String) {
  SINGLE_SLIT("Single Slit"),
  DOUBLE_SLIT("Double Slit"),
  CIRCULAR_APERTURE("Circular"),
  OBSTACLE("Obstacle"),
  HUYGENS("Huygens"),
}

/** Qualitative diffraction strength determined by wavelength-to-aperture ratio `λ / a` (or `λ / D`). */
enum class DiffractionRegime(val label: String) {
  STRONG_SPREADING("Strong (λ ≈ a or larger)"),
  MODERATE_SPREADING("Moderate"),
  WEAK_GEOMETRIC("Weak (λ ≪ a, shadow)"),
}

/** Far-field vs near-field indicator using the Fresnel number `N_F = a² / (λ L)`. */
enum class DiffractionFieldRegime(val label: String) {
  FRAUNHOFER_FAR_FIELD("Far-field (Fraunhofer valid)"),
  TRANSITION("Transition (0.1 < N_F ≤ 1)"),
  FRESNEL_NEAR_FIELD("Near-field (Fresnel — Fraunhofer invalid)"),
}

/** Resolution state of two equal-brightness incoherent point sources under Rayleigh's criterion. */
enum class RayleighResolutionStatus(val label: String) {
  RESOLVED("Resolved"),
  JUST_RESOLVED("Just resolved (θ ≈ θ_R)"),
  UNRESOLVED("Unresolved"),
}

/**
 * Validated SI parameters for W30/W35 — Diffraction of Waves (Curricula W49 & W53).
 *
 * Covers:
 * - **Single-slit Fraunhofer:** `I(θ) = I₀ sinc²(β)`, `β = π a sin(θ) / λ`.
 * - **Finite-width double-slit Fraunhofer:** `I(θ) = I₀ cos²(α) sinc²(β)`, `α = π d sin(θ) / λ`,
 *   with missing interference orders where `m_int / m_env = d / a`.
 * - **Circular-aperture Airy pattern & Rayleigh criterion:**
 *   `I(θ) = I₀ [2 J₁(x) / x]²`, `x = π D sin(θ) / λ`, `sin θ₁ ≈ 1.2197 λ / D`.
 * - **Qualitative 2D Huygens–Fresnel wavelet superposition** for slits and obstacles.
 *
 * Far-field Fraunhofer formulas assume uniform coherent monochromatic illumination,
 * stationary aperture, and `N_F ≪ 1` (not accurate in the Fresnel near-field regime).
 */
data class WaveDiffractionParameters(
  val geometry: DiffractionGeometry = DiffractionGeometry.SINGLE_SLIT,
  /** Wavelength `λ` (m). */
  val wavelengthM: Double = DEFAULT_WAVELENGTH_M,
  /** Slit width `a`, circular aperture diameter `D`, or obstacle width `w` (m). */
  val featureWidthM: Double = DEFAULT_APERTURE_M,
  /** Observation screen distance `L` (m). */
  val screenDistanceM: Double = DEFAULT_SCREEN_DISTANCE_M,
  /** Reference peak central intensity `I₀` (W/m² or normalized). */
  val centralIntensity: Double = 1.0,
  /** Number of discrete Huygens secondary wavelets used for explanatory visualization. */
  val huygensWaveletCount: Int = DEFAULT_HUYGENS_COUNT,
  /** Center-to-center slit separation `d` (m) for double-slit diffraction (`d >= a`). */
  val slitSeparationM: Double = DEFAULT_SEPARATION_M,
  /** Angular separation `Δθ` (deg) between two equal incoherent point sources for Rayleigh demo. */
  val sourceAngularSeparationDeg: Double = DEFAULT_RAYLEIGH_SEPARATION_DEG,
) {
  init {
    require(wavelengthM.isFinite() && wavelengthM > 0.0) {
      "wavelengthM must be finite and > 0 m, got $wavelengthM"
    }
    require(featureWidthM.isFinite() && featureWidthM > 0.0) {
      "featureWidthM must be finite and > 0 m, got $featureWidthM"
    }
    require(screenDistanceM.isFinite() && screenDistanceM > 0.0) {
      "screenDistanceM must be finite and > 0 m, got $screenDistanceM"
    }
    require(centralIntensity.isFinite() && centralIntensity >= 0.0) {
      "centralIntensity must be finite and >= 0, got $centralIntensity"
    }
    require(huygensWaveletCount in 2..41) {
      "huygensWaveletCount must be in [2, 41], got $huygensWaveletCount"
    }
    require(slitSeparationM.isFinite() && slitSeparationM > 0.0) {
      "slitSeparationM must be finite and > 0 m, got $slitSeparationM"
    }
    if (geometry == DiffractionGeometry.DOUBLE_SLIT) {
      require(slitSeparationM + 1e-9 >= featureWidthM) {
        "slitSeparationM ($slitSeparationM) must be >= slit width featureWidthM ($featureWidthM)"
      }
    }
    require(sourceAngularSeparationDeg.isFinite() && sourceAngularSeparationDeg in 0.0..90.0) {
      "sourceAngularSeparationDeg must be in [0, 90] deg, got $sourceAngularSeparationDeg"
    }
  }

  /** Dimensionless ratio `λ / a` (or `λ / D` for circular aperture). */
  val wavelengthToWidthRatio: Double get() = wavelengthM / featureWidthM

  /** Slit separation-to-width ratio `d / a` for double-slit diffraction. */
  val slitRatioDToA: Double get() = slitSeparationM / featureWidthM

  /** Aperture Fresnel number `N_F = a² / (λ L)` (or `D² / (λ L)` for circular aperture). */
  val fresnelNumber: Double get() = (featureWidthM * featureWidthM) / (wavelengthM * screenDistanceM)

  /** Double-slit array Fresnel number `N_F,d = d² / (λ L)` governing inter-slit far-field phase curvature. */
  val doubleSlitArrayFresnelNumber: Double
    get() = (slitSeparationM * slitSeparationM) / (wavelengthM * screenDistanceM)

  /** Effective Fresnel number relevant to the selected aperture geometry. */
  val effectiveFresnelNumber: Double
    get() = if (geometry == DiffractionGeometry.DOUBLE_SLIT) doubleSlitArrayFresnelNumber else fresnelNumber

  val fieldRegime: DiffractionFieldRegime
    get() = when {
      effectiveFresnelNumber <= 0.1 -> DiffractionFieldRegime.FRAUNHOFER_FAR_FIELD
      effectiveFresnelNumber <= 1.0 -> DiffractionFieldRegime.TRANSITION
      else -> DiffractionFieldRegime.FRESNEL_NEAR_FIELD
    }

  val diffractionRegime: DiffractionRegime
    get() = when {
      wavelengthToWidthRatio >= 0.8 -> DiffractionRegime.STRONG_SPREADING
      wavelengthToWidthRatio >= 0.25 -> DiffractionRegime.MODERATE_SPREADING
      else -> DiffractionRegime.WEAK_GEOMETRIC
    }

  /** Single-slit first-order minimum angle `θ₁ = arcsin(λ / a)` (rad), or `null` when `λ ≥ a`. */
  val firstMinimumAngleRad: Double?
    get() = if (wavelengthToWidthRatio < 1.0) asin(wavelengthToWidthRatio) else null

  /** Full angular width of the single-slit central maximum (rad), or `π` when `λ ≥ a`. */
  val centralMaxFullWidthRad: Double
    get() = firstMinimumAngleRad?.let { 2.0 * it } ?: PI

  /** Small-angle single-slit approximation `2 λ / a` (rad). */
  val smallAngleCentralWidthRad: Double get() = 2.0 * wavelengthToWidthRatio

  /** Linear width of the single-slit central maximum on a flat screen at distance `L`. */
  val centralMaxScreenWidthM: Double?
    get() = firstMinimumAngleRad?.let { 2.0 * screenDistanceM * tan(it) }

  /** Physically accessible positive single-slit / envelope minima orders `m = 1..⌊a/λ⌋`. */
  val accessibleMinimaOrders: List<Int>
    get() {
      val list = ArrayList<Int>()
      var m = 1
      while (m * wavelengthToWidthRatio < 1.0 - 1e-12 && m <= MAX_REPORTED_ORDERS) {
        list.add(m)
        m++
      }
      return list
    }

  /** Exact single-slit / envelope minimum angle `θ_m = arcsin(m λ / a)` (rad). */
  fun minimumAngleRad(order: Int): Double? {
    if (order == 0) return null
    val sinVal = order * wavelengthToWidthRatio
    if (abs(sinVal) >= 1.0) return null
    return asin(sinVal)
  }

  /** Exact double-slit interference maximum angle `θ_m = arcsin(m λ / d)` (rad). */
  fun interferenceMaximumAngleRad(order: Int): Double? {
    val sinVal = order * (wavelengthM / slitSeparationM)
    if (abs(sinVal) >= 1.0) return null
    return asin(sinVal)
  }

  /** Physically accessible positive double-slit interference maxima orders `m = 1..⌊d/λ⌋`. */
  fun accessibleInterferenceMaximaOrders(maxOrder: Int = MAX_REPORTED_ORDERS): List<Int> {
    val out = ArrayList<Int>()
    val step = wavelengthM / slitSeparationM
    var m = 1
    while (m <= maxOrder && m * step < 1.0 - 1e-12) {
      out.add(m)
      m++
    }
    return out
  }

  /**
   * Returns positive interference orders `m_int` whose principal maximum coincides with a
   * single-slit diffraction envelope minimum (`m_int * (a / d) ≈ m_env`, `m_env ≥ 1`).
   */
  fun missingOrders(maxOrder: Int = MAX_REPORTED_ORDERS, tolerance: Double = 0.02): List<Int> =
    accessibleInterferenceMaximaOrders(maxOrder).filter { isOrderMissing(it, tolerance) }

  /** Checks whether interference order `m` is suppressed by an envelope minimum. */
  fun isOrderMissing(order: Int, tolerance: Double = 0.02): Boolean {
    if (order == 0) return false
    val mEnvReal = abs(order) * (featureWidthM / slitSeparationM)
    val nearestEnv = mEnvReal.roundToInt()
    if (nearestEnv < 1) return false
    if (nearestEnv * wavelengthToWidthRatio >= 1.0 - 1e-12) return false
    return abs(mEnvReal - nearestEnv) <= tolerance
  }

  /** Exact angular separation between `m = 0` and `m = 1` double-slit interference maxima (rad). */
  val doubleSlitFringeSpacingRad: Double?
    get() = interferenceMaximumAngleRad(1)

  /** Small-angle double-slit screen fringe spacing `Δy ≈ λ L / d` (m). */
  val doubleSlitSmallAngleFringeSpacingM: Double
    get() = wavelengthM * screenDistanceM / slitSeparationM

  /** Exact first dark-ring angle of a circular aperture `θ₁ = arcsin(1.2197 λ / D)` (rad). */
  val firstAiryDarkRingAngleRad: Double?
    get() {
      val s = AIRY_FACTOR * wavelengthToWidthRatio
      return if (s < 1.0) asin(s) else null
    }

  /** Small-angle Airy / Rayleigh angle `1.2197 λ / D` (rad). */
  val rayleighSmallAngleRad: Double get() = AIRY_FACTOR * wavelengthToWidthRatio

  /** Exact Rayleigh angular resolution limit `θ_R = arcsin(1.2197 λ / D)` (rad), or `null` if `1.22 λ ≥ D`. */
  val rayleighLimitAngleRad: Double? get() = firstAiryDarkRingAngleRad

  /** Full angular diameter of the central Airy disc `2 θ₁` (rad), or `π` if dark ring is inaccessible. */
  val airyDiscAngularDiameterRad: Double
    get() = firstAiryDarkRingAngleRad?.let { 2.0 * it } ?: PI

  /** Linear diameter of the central Airy disc on a flat screen at distance `L`: `2 L tan(θ₁)` (m). */
  val airyDiscScreenDiameterM: Double?
    get() = firstAiryDarkRingAngleRad?.let { 2.0 * screenDistanceM * tan(it) }

  /** Current two-source angular separation in radians. */
  val sourceAngularSeparationRad: Double get() = sourceAngularSeparationDeg * PI / 180.0

  /** Classification of two equal-brightness incoherent point sources separated by `Δθ`. */
  val rayleighResolutionStatus: RayleighResolutionStatus
    get() {
      val limit = rayleighLimitAngleRad ?: return RayleighResolutionStatus.UNRESOLVED
      val sep = sourceAngularSeparationRad
      return when {
        sep < limit * 0.96 -> RayleighResolutionStatus.UNRESOLVED
        sep <= limit * 1.04 -> RayleighResolutionStatus.JUST_RESOLVED
        else -> RayleighResolutionStatus.RESOLVED
      }
    }

  /** Geometry-aware primary angular width (rad): Airy disc for circular, central max for slit modes. */
  val primaryCentralWidthRad: Double
    get() = if (geometry == DiffractionGeometry.CIRCULAR_APERTURE) {
      airyDiscAngularDiameterRad
    } else {
      centralMaxFullWidthRad
    }

  companion object {
    const val DEFAULT_WAVELENGTH_M = 0.60
    const val DEFAULT_APERTURE_M = 1.20
    const val DEFAULT_SCREEN_DISTANCE_M = 20.0
    const val DEFAULT_HUYGENS_COUNT = 9
    const val DEFAULT_SEPARATION_M = 2.40
    const val DEFAULT_RAYLEIGH_SEPARATION_DEG = 24.8
    /** First positive root of Bessel function `J₁(x) = 0`. */
    const val FIRST_AIRY_ZERO_X = 3.8317059702075125
    /** Exact Airy constant `x₁ / π ≈ 1.21967` (commonly rounded to `1.22`). */
    const val AIRY_FACTOR = FIRST_AIRY_ZERO_X / PI
    private const val MAX_REPORTED_ORDERS = 20

    fun narrowSlit(): WaveDiffractionParameters = WaveDiffractionParameters(
      geometry = DiffractionGeometry.SINGLE_SLIT,
      wavelengthM = 0.65,
      featureWidthM = 0.65,
      screenDistanceM = 15.0,
    )

    fun comparableSlit(): WaveDiffractionParameters = WaveDiffractionParameters(
      geometry = DiffractionGeometry.SINGLE_SLIT,
      wavelengthM = 0.60,
      featureWidthM = 1.20,
      screenDistanceM = 20.0,
    )

    fun wideSlit(): WaveDiffractionParameters = WaveDiffractionParameters(
      geometry = DiffractionGeometry.SINGLE_SLIT,
      wavelengthM = 0.50,
      featureWidthM = 2.50,
      screenDistanceM = 30.0,
    )

    /** Double slit with non-integer `d/a = 3.5` (clean fringes under sinc² envelope). */
    fun doubleSlitGeneral(): WaveDiffractionParameters = WaveDiffractionParameters(
      geometry = DiffractionGeometry.DOUBLE_SLIT,
      wavelengthM = 0.55,
      featureWidthM = 0.50,
      slitSeparationM = 1.75,
      screenDistanceM = 35.0,
    )

    /** Double slit with integer `d/a = 3.0` producing missing order `m = ±3`. */
    fun doubleSlitMissingOrder(): WaveDiffractionParameters = WaveDiffractionParameters(
      geometry = DiffractionGeometry.DOUBLE_SLIT,
      wavelengthM = 0.45,
      featureWidthM = 0.60,
      slitSeparationM = 1.80,
      screenDistanceM = 40.0,
    )

    /** Circular aperture demonstrating Airy disc and well-resolved pair. */
    fun circularAiry(): WaveDiffractionParameters = WaveDiffractionParameters(
      geometry = DiffractionGeometry.CIRCULAR_APERTURE,
      wavelengthM = 0.55,
      featureWidthM = 1.60,
      screenDistanceM = 30.0,
      sourceAngularSeparationDeg = 36.0,
    )

    /** Circular aperture with two incoherent sources placed exactly at Rayleigh limit `θ_R`. */
    fun rayleighJustResolved(): WaveDiffractionParameters {
      val base = circularAiry()
      val thetaRDeg = (base.rayleighLimitAngleRad ?: (PI / 6.0)) * 180.0 / PI
      return base.copy(sourceAngularSeparationDeg = thetaRDeg)
    }

    fun obstacleMode(): WaveDiffractionParameters = WaveDiffractionParameters(
      geometry = DiffractionGeometry.OBSTACLE,
      wavelengthM = 0.70,
      featureWidthM = 1.10,
      screenDistanceM = 18.0,
    )

    fun huygensMode(): WaveDiffractionParameters = WaveDiffractionParameters(
      geometry = DiffractionGeometry.HUYGENS,
      wavelengthM = 0.65,
      featureWidthM = 1.60,
      screenDistanceM = 20.0,
      huygensWaveletCount = 9,
    )
  }
}

/** One sampled point of the far-field Fraunhofer single-slit pattern (preserved for W30). */
data class DiffractionAngleSample(
  val angleRad: Double,
  val beta: Double,
  val normalizedIntensity: Double,
  val intensity: Double,
)

/** Unified geometry-aware sampled point for single-slit, double-slit, and Airy patterns. */
data class DiffractionPatternSample(
  val angleRad: Double,
  val normalizedIntensity: Double,
  /** Single-slit envelope `sinc²(β)` for double slit; equals `normalizedIntensity` otherwise. */
  val envelopeIntensity: Double,
  /** Pure two-slit interference factor `cos²(α)` for double slit; `1.0` otherwise. */
  val interferenceFactor: Double,
  /** Two incoherent source sum `I(θ-Δθ/2) + I(θ+Δθ/2)` for circular Rayleigh mode; `0.0` otherwise. */
  val twoSourceSumIntensity: Double,
)

/** Side-by-side summary comparing two diffraction configurations. */
data class DiffractionComparisonSummary(
  val primaryRatio: Double,
  val referenceRatio: Double,
  val primaryCentralWidthDeg: Double,
  val referenceCentralWidthDeg: Double,
  val widthFactor: Double,
)

/**
 * Pure Kotlin/JVM analytical & Huygens–Fresnel diffraction engine for W30 & W35
 * (Curricula W49 & W53).
 */
class WaveDiffractionEngine(
  initialParameters: WaveDiffractionParameters = WaveDiffractionParameters.comparableSlit(),
) {
  var parameters: WaveDiffractionParameters = initialParameters
    private set

  var phaseTimeSeconds: Double = 0.0
    private set

  fun configure(newParameters: WaveDiffractionParameters) {
    parameters = newParameters
  }

  fun reset() {
    phaseTimeSeconds = 0.0
  }

  fun step(dtSeconds: Double): Boolean {
    if (!dtSeconds.isFinite() || dtSeconds <= 0.0) return false
    val next = phaseTimeSeconds + dtSeconds
    if (!next.isFinite() || next <= phaseTimeSeconds) return false
    phaseTimeSeconds = next
    return true
  }

  /** Evaluates the single-slit diffraction phase parameter `β = π a sin(θ) / λ`. */
  fun betaAtAngle(angleRad: Double): Double {
    require(angleRad.isFinite()) { "angleRad must be finite" }
    val p = parameters
    return PI * p.featureWidthM * sin(angleRad) / p.wavelengthM
  }

  /** Evaluates the double-slit interference phase parameter `α = π d sin(θ) / λ`. */
  fun alphaAtAngle(angleRad: Double): Double {
    require(angleRad.isFinite()) { "angleRad must be finite" }
    val p = parameters
    return PI * p.slitSeparationM * sin(angleRad) / p.wavelengthM
  }

  /** Evaluates circular-aperture Airy argument `x = π D sin(θ) / λ`. */
  fun airyXAtAngle(angleRad: Double): Double {
    require(angleRad.isFinite()) { "angleRad must be finite" }
    val p = parameters
    return PI * p.featureWidthM * sin(angleRad) / p.wavelengthM
  }

  /** Evaluates normalized single-slit Fraunhofer intensity `I(θ) / I₀ = sinc²(β)`. */
  fun normalizedIntensityAtAngle(angleRad: Double): Double {
    val s = sinc(betaAtAngle(angleRad))
    val out = s * s
    return if (out.isFinite()) out.coerceIn(0.0, 1.0) else 0.0
  }

  /** Evaluates physical single-slit Fraunhofer intensity `I(θ) = I₀ sinc²(β)`. */
  fun intensityAtAngle(angleRad: Double): Double =
    parameters.centralIntensity * normalizedIntensityAtAngle(angleRad)

  /** Evaluates the finite-width double-slit diffraction envelope `sinc²(β)`. */
  fun doubleSlitEnvelopeAtAngle(angleRad: Double): Double = normalizedIntensityAtAngle(angleRad)

  /** Evaluates the pure two-slit interference modulation `cos²(α)`. */
  fun doubleSlitInterferenceFactorAtAngle(angleRad: Double): Double {
    val c = cos(alphaAtAngle(angleRad))
    return (c * c).coerceIn(0.0, 1.0)
  }

  /** Evaluates normalized finite-width double-slit intensity `cos²(α) sinc²(β)`. */
  fun doubleSlitNormalizedIntensityAtAngle(angleRad: Double): Double =
    (doubleSlitInterferenceFactorAtAngle(angleRad) * doubleSlitEnvelopeAtAngle(angleRad)).coerceIn(0.0, 1.0)

  /** Evaluates physical double-slit intensity `I₀ cos²(α) sinc²(β)`. */
  fun doubleSlitIntensityAtAngle(angleRad: Double): Double =
    parameters.centralIntensity * doubleSlitNormalizedIntensityAtAngle(angleRad)

  /** Evaluates normalized circular-aperture Airy intensity `[2 J₁(x) / x]²`. */
  fun airyNormalizedIntensityAtAngle(angleRad: Double): Double {
    val amp = airyAmplitudeRatio(airyXAtAngle(angleRad))
    val out = amp * amp
    return if (out.isFinite()) out.coerceIn(0.0, 1.0) else 0.0
  }

  /** Evaluates physical circular-aperture Airy intensity `I₀ [2 J₁(x) / x]²`. */
  fun airyIntensityAtAngle(angleRad: Double): Double =
    parameters.centralIntensity * airyNormalizedIntensityAtAngle(angleRad)

  /**
   * Evaluates incoherent sum of two equal-brightness point sources centered at `±Δθ / 2`.
   * At exact Rayleigh separation `Δθ = θ_R`, midpoint `θ = 0` drops to `≈ 0.735` while
   * each source peak stays at `1.0` (`~26.5%` central dip).
   */
  fun twoSourceAirySumAtAngle(
    angleRad: Double,
    sourceSeparationRad: Double = parameters.sourceAngularSeparationRad,
  ): Double {
    require(angleRad.isFinite() && sourceSeparationRad.isFinite())
    val halfSep = sourceSeparationRad * 0.5
    val i1 = airyNormalizedIntensityAtAngle(angleRad - halfSep)
    val i2 = airyNormalizedIntensityAtAngle(angleRad + halfSep)
    return (i1 + i2).coerceIn(0.0, 2.0)
  }

  /**
   * Computes Rayleigh saddle-dip ratio `I(0) / max(I)` for two equal incoherent sources.
   * Values `< 0.80` indicate a clearly visible dip (`≈ 0.735` at exact Rayleigh criterion `θ_R`).
   */
  fun rayleighSaddleToPeakRatio(
    sourceSeparationRad: Double = parameters.sourceAngularSeparationRad,
  ): Double {
    val mid = twoSourceAirySumAtAngle(0.0, sourceSeparationRad)
    val atSource = twoSourceAirySumAtAngle(sourceSeparationRad * 0.5, sourceSeparationRad)
    val peak = maxOf(mid, atSource, 1e-12)
    return (mid / peak).coerceIn(0.0, 1.0)
  }

  /** Samples the far-field single-slit intensity profile across `[minAngleRad, maxAngleRad]` (W30 API). */
  fun sampleIntensityProfile(
    minAngleRad: Double = -PI * 0.48,
    maxAngleRad: Double = PI * 0.48,
    sampleCount: Int = DEFAULT_PROFILE_SAMPLES,
  ): List<DiffractionAngleSample> {
    require(minAngleRad.isFinite() && maxAngleRad.isFinite() && maxAngleRad > minAngleRad)
    require(sampleCount >= 3)
    val span = maxAngleRad - minAngleRad
    val denom = (sampleCount - 1).toDouble()
    val out = ArrayList<DiffractionAngleSample>(sampleCount)
    for (i in 0 until sampleCount) {
      val theta = minAngleRad + span * (i / denom)
      val beta = betaAtAngle(theta)
      val norm = (sinc(beta) * sinc(beta)).coerceIn(0.0, 1.0)
      out.add(
        DiffractionAngleSample(
          angleRad = theta,
          beta = beta,
          normalizedIntensity = norm,
          intensity = parameters.centralIntensity * norm,
        ),
      )
    }
    return out
  }

  /** Samples the active geometry's far-field pattern including envelope or two-source Rayleigh sum. */
  fun sampleGeometryProfile(
    minAngleRad: Double = -PI * 0.48,
    maxAngleRad: Double = PI * 0.48,
    sampleCount: Int = DEFAULT_PROFILE_SAMPLES,
  ): List<DiffractionPatternSample> {
    require(minAngleRad.isFinite() && maxAngleRad.isFinite() && maxAngleRad > minAngleRad)
    require(sampleCount >= 3)
    val span = maxAngleRad - minAngleRad
    val denom = (sampleCount - 1).toDouble()
    val p = parameters
    val out = ArrayList<DiffractionPatternSample>(sampleCount)
    for (i in 0 until sampleCount) {
      val theta = minAngleRad + span * (i / denom)
      val sample = when (p.geometry) {
        DiffractionGeometry.DOUBLE_SLIT -> {
          val env = doubleSlitEnvelopeAtAngle(theta)
          val inter = doubleSlitInterferenceFactorAtAngle(theta)
          DiffractionPatternSample(
            angleRad = theta,
            normalizedIntensity = (env * inter).coerceIn(0.0, 1.0),
            envelopeIntensity = env,
            interferenceFactor = inter,
            twoSourceSumIntensity = 0.0,
          )
        }
        DiffractionGeometry.CIRCULAR_APERTURE -> {
          val single = airyNormalizedIntensityAtAngle(theta)
          DiffractionPatternSample(
            angleRad = theta,
            normalizedIntensity = single,
            envelopeIntensity = single,
            interferenceFactor = 1.0,
            twoSourceSumIntensity = twoSourceAirySumAtAngle(theta),
          )
        }
        DiffractionGeometry.SINGLE_SLIT, DiffractionGeometry.OBSTACLE, DiffractionGeometry.HUYGENS -> {
          val single = normalizedIntensityAtAngle(theta)
          DiffractionPatternSample(
            angleRad = theta,
            normalizedIntensity = single,
            envelopeIntensity = single,
            interferenceFactor = 1.0,
            twoSourceSumIntensity = 0.0,
          )
        }
      }
      out.add(sample)
    }
    return out
  }

  /**
   * Returns discrete secondary Huygens emitter y-coordinates along the barrier at `x = 0`.
   * - `SINGLE_SLIT` / `HUYGENS` / `CIRCULAR_APERTURE`: emitters span `[-a/2, +a/2]`.
   * - `DOUBLE_SLIT`: emitters distributed across BOTH slits centered at `±d/2`.
   * - `OBSTACLE`: emitters span the two open outer regions outside `[-w/2, +w/2]`.
   */
  fun huygensEmitterPositionsY(halfDomainYM: Double = 4.0): List<Double> {
    val p = parameters
    val halfW = p.featureWidthM * 0.5
    val count = p.huygensWaveletCount
    return when (p.geometry) {
      DiffractionGeometry.SINGLE_SLIT, DiffractionGeometry.HUYGENS, DiffractionGeometry.CIRCULAR_APERTURE -> {
        val out = ArrayList<Double>(count)
        for (i in 0 until count) {
          val frac = if (count == 1) 0.5 else i.toDouble() / (count - 1).toDouble()
          out.add(-halfW + frac * p.featureWidthM)
        }
        out
      }
      DiffractionGeometry.DOUBLE_SLIT -> {
        val perSlit = (count / 2).coerceAtLeast(3)
        val out = ArrayList<Double>(perSlit * 2)
        val halfD = p.slitSeparationM * 0.5
        for (center in doubleArrayOf(-halfD, halfD)) {
          for (i in 0 until perSlit) {
            val frac = if (perSlit == 1) 0.5 else i.toDouble() / (perSlit - 1).toDouble()
            out.add(center - halfW + frac * p.featureWidthM)
          }
        }
        out
      }
      DiffractionGeometry.OBSTACLE -> {
        val perSide = (count / 2).coerceAtLeast(3)
        val out = ArrayList<Double>(perSide * 2)
        val span = (halfDomainYM - halfW).coerceAtLeast(0.4)
        for (i in 0 until perSide) {
          val offset = (i.toDouble() / (perSide - 1).coerceAtLeast(1)) * span
          out.add(-(halfW + offset))
          out.add(halfW + offset)
        }
        out.sorted()
      }
    }
  }

  /**
   * Evaluates qualitative 2D Huygens–Fresnel amplitude envelope `∈ [0, 1]` at `(xM, yM)` for `xM > 0`.
   */
  fun huygensEnvelopeAt(
    xM: Double,
    yM: Double,
    emittersY: List<Double> = huygensEmitterPositionsY(),
  ): Double {
    if (xM <= 0.0 || emittersY.isEmpty()) return 0.0
    val k = 2.0 * PI / parameters.wavelengthM
    var re = 0.0
    var im = 0.0
    var weightSum = 0.0
    for (ey in emittersY) {
      val r = hypot(xM, yM - ey).coerceAtLeast(0.12)
      val w = 1.0 / sqrt(r)
      re += w * cos(k * r)
      im += w * sin(k * r)
      weightSum += w
    }
    return if (weightSum <= 0.0) 0.0 else (hypot(re, im) / weightSum).coerceIn(0.0, 1.0)
  }

  /** Compares primary configuration's primary central/Airy angular width against a reference. */
  fun compareWith(reference: WaveDiffractionParameters): DiffractionComparisonSummary {
    val pDeg = parameters.primaryCentralWidthRad * 180.0 / PI
    val rDeg = reference.primaryCentralWidthRad * 180.0 / PI
    return DiffractionComparisonSummary(
      primaryRatio = parameters.wavelengthToWidthRatio,
      referenceRatio = reference.wavelengthToWidthRatio,
      primaryCentralWidthDeg = pDeg,
      referenceCentralWidthDeg = rDeg,
      widthFactor = if (rDeg > 0.0) pDeg / rDeg else 1.0,
    )
  }

  companion object {
    const val DEFAULT_PROFILE_SAMPLES = 161

    /** Singularity-free unnormalized sinc function `sin(x) / x`. */
    fun sinc(x: Double): Double {
      if (!x.isFinite()) return 0.0
      val ax = abs(x)
      if (ax < 1e-4) {
        val x2 = x * x
        return 1.0 - x2 / 6.0 + (x2 * x2) / 120.0
      }
      return sin(x) / x
    }

    /**
     * Numerically stable pure-Kotlin Bessel function of the first kind `J₁(x)`.
     * - `|x| ≤ 10.0`: convergent power series `Σ (-1)^k (x/2)^(2k+1) / (k! (k+1)!)`.
     * - `|x| > 10.0`: Hankel asymptotic expansion (`P₁(x) cos χ - Q₁(x) sin χ`).
     * Exact odd symmetry `J₁(-x) = -J₁(x)`, finite for all inputs.
     */
    fun besselJ1(x: Double): Double {
      if (!x.isFinite()) return 0.0
      if (x == 0.0) return 0.0
      val sign = if (x < 0.0) -1.0 else 1.0
      val ax = abs(x)

      val result = if (ax <= 10.0) {
        val halfX = ax * 0.5
        val negHalfX2 = -(halfX * halfX)
        var term = halfX
        var sum = term
        var k = 1
        while (k < 45) {
          term *= negHalfX2 / (k.toDouble() * (k + 1).toDouble())
          sum += term
          if (abs(term) <= 1e-15 * (abs(sum) + 1e-15)) break
          k++
        }
        sum
      } else {
        // Hankel asymptotic series for ν = 1 (μ = 4 ν² = 4)
        val mu = 4.0
        val inv8x = 1.0 / (8.0 * ax)
        var p = 1.0
        var q = 0.0
        var coeff = 1.0
        var termSign = 1.0
        for (k in 1..10) {
          val factor = (mu - (2 * k - 1).toDouble() * (2 * k - 1).toDouble()) * inv8x / k.toDouble()
          coeff *= factor
          if (k % 2 == 1) {
            val qSign = if (((k - 1) / 2) % 2 == 0) 1.0 else -1.0
            q += qSign * coeff
          } else {
            termSign = -termSign
            p += termSign * coeff
          }
          if (abs(coeff) < 1e-14) break
        }
        val chi = ax - 0.75 * PI
        sqrt(2.0 / (PI * ax)) * (p * cos(chi) - q * sin(chi))
      }

      return if (result.isFinite()) sign * result else 0.0
    }

    /**
     * Singularity-free circular-aperture Airy amplitude ratio `2 J₁(x) / x`.
     * Uses Taylor expansion `1 - x²/8 + x⁴/192` near `x = 0` so `airyAmplitudeRatio(0) = 1.0`.
     */
    fun airyAmplitudeRatio(x: Double): Double {
      if (!x.isFinite()) return 0.0
      val ax = abs(x)
      if (ax < 1e-3) {
        val x2 = x * x
        return 1.0 - x2 / 8.0 + (x2 * x2) / 192.0
      }
      val out = 2.0 * besselJ1(x) / x
      return if (out.isFinite()) out.coerceIn(-1.0, 1.0) else 0.0
    }
  }
}
