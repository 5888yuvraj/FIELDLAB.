package com.example.physics.waves

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln

/**
 * Idealized geometric wave-spreading models for W26 — Wave Intensity.
 *
 * All models assume a uniform, isotropic medium and lossless geometry before optional
 * exponential absorption `exp(-α_I · r)` is applied.
 */
enum class WaveSpreadingModel(
  val label: String,
  val distanceExponent: Double,
) {
  /** Uniform plane wave with constant cross-sectional area `A` (`I ∝ r⁰`). */
  PLANE("Plane", 0.0),

  /** Infinite line source of axial length `L_ax`: `A(r) = 2π r L_ax` (`I ∝ 1/r`). */
  CYLINDRICAL("Cylindrical", 1.0),

  /** Isotropic point source: `A(r) = 4π r²` (`I ∝ 1/r²`). */
  SPHERICAL("Spherical", 2.0),
}

/**
 * Transport regime distinguishing progressive traveling waves from standing waves.
 *
 * In a standing wave, kinetic and potential energy densities oscillate locally, so instantaneous
 * flux is nonzero away from nodes/antinodes, yet the **net time-averaged outward intensity is 0**.
 */
enum class WaveIntensityTransportMode(val label: String) {
  TRAVELING("Traveling"),
  STANDING("Standing"),
}

/**
 * Validated SI parameters for W26 — Wave Intensity, Spreading, and Plane-Wave Scaling.
 *
 * Attenuation convention:
 * - [intensityAttenuationPerM] is the Beer–Lambert **intensity** attenuation coefficient `α_I`
 *   in `m⁻¹`, so `I(r) = I_geom(r) · exp(-α_I · r)`.
 * - Because `I ∝ A²`, the corresponding **amplitude** attenuation coefficient is
 *   `α_amp = α_I / 2` in `Np/m`, and the loss rate in `dB/m` is `10·log₁₀(e)·α_I`.
 *
 * Modeling distinction from W25:
 * - W25 reports 1D stretched-string line power in watts (`W`). Here, intensity is 3D power flux
 *   density per unit transverse area (`W/m²`). No arbitrary cross-sectional area is assumed for
 *   a 1D string; plane-wave cross-section [planeAreaM2] and cylindrical axial length
 *   [cylinderAxialLengthM] are explicit geometric parameters.
 */
data class WaveIntensityParameters(
  val sourcePowerWatts: Double = DEFAULT_SOURCE_POWER_W,
  val spreadingModel: WaveSpreadingModel = WaveSpreadingModel.SPHERICAL,
  val transportMode: WaveIntensityTransportMode = WaveIntensityTransportMode.TRAVELING,
  val planeAreaM2: Double = DEFAULT_PLANE_AREA_M2,
  val cylinderAxialLengthM: Double = DEFAULT_CYLINDER_LENGTH_M,
  val intensityAttenuationPerM: Double = DEFAULT_ATTENUATION_PER_M,
  val mediumDensityKgPerM3: Double = DEFAULT_MEDIUM_DENSITY_KG_M3,
  val waveSpeedMPerS: Double = DEFAULT_WAVE_SPEED_M_S,
  val amplitudeM: Double = DEFAULT_AMPLITUDE_M,
  val frequencyHz: Double = DEFAULT_FREQUENCY_HZ,
  val observationTimeSeconds: Double = DEFAULT_OBSERVATION_TIME_S,
  val samplePatchAreaM2: Double = DEFAULT_SAMPLE_PATCH_AREA_M2,
) {
  init {
    require(sourcePowerWatts.isFinite() && sourcePowerWatts >= 0.0) {
      "sourcePowerWatts must be finite and >= 0 W, got $sourcePowerWatts"
    }
    require(planeAreaM2.isFinite() && planeAreaM2 > 0.0) {
      "planeAreaM2 must be finite and > 0 m², got $planeAreaM2"
    }
    require(cylinderAxialLengthM.isFinite() && cylinderAxialLengthM > 0.0) {
      "cylinderAxialLengthM must be finite and > 0 m, got $cylinderAxialLengthM"
    }
    require(intensityAttenuationPerM.isFinite() && intensityAttenuationPerM >= 0.0) {
      "intensityAttenuationPerM must be finite and >= 0 m⁻¹, got $intensityAttenuationPerM"
    }
    require(mediumDensityKgPerM3.isFinite() && mediumDensityKgPerM3 > 0.0) {
      "mediumDensityKgPerM3 must be finite and > 0 kg/m³, got $mediumDensityKgPerM3"
    }
    require(waveSpeedMPerS.isFinite() && waveSpeedMPerS > 0.0) {
      "waveSpeedMPerS must be finite and > 0 m/s, got $waveSpeedMPerS"
    }
    require(amplitudeM.isFinite() && amplitudeM >= 0.0) {
      "amplitudeM must be finite and >= 0 m, got $amplitudeM"
    }
    require(frequencyHz.isFinite() && frequencyHz >= 0.0) {
      "frequencyHz must be finite and >= 0 Hz, got $frequencyHz"
    }
    require(observationTimeSeconds.isFinite() && observationTimeSeconds >= 0.0) {
      "observationTimeSeconds must be finite and >= 0 s, got $observationTimeSeconds"
    }
    require(samplePatchAreaM2.isFinite() && samplePatchAreaM2 >= 0.0) {
      "samplePatchAreaM2 must be finite and >= 0 m², got $samplePatchAreaM2"
    }
  }

  /** Angular frequency `ω = 2π f` (rad/s). */
  val angularFrequencyRadPerS: Double get() = 2.0 * PI * frequencyHz

  /** Characteristic specific acoustic/mechanical impedance `Z = ρ v` (kg/(m²·s)). */
  val characteristicImpedance: Double get() = mediumDensityKgPerM3 * waveSpeedMPerS

  /** Wavelength `λ = v / f` (m), or `null` in the static limit `f = 0`. */
  val wavelengthM: Double? get() = if (frequencyHz > 0.0) waveSpeedMPerS / frequencyHz else null

  /**
   * Amplitude attenuation coefficient `α_amp = α_I / 2` in nepers per meter (`Np/m`),
   * matching `A(r) = A₀ exp(-α_amp r)` when intensity decays as `I(r) = I₀ exp(-α_I r)`.
   */
  val amplitudeAttenuationNpPerM: Double get() = intensityAttenuationPerM * 0.5

  /** Equivalent intensity attenuation rate in decibels per meter (`dB/m`). */
  val attenuationDbPerM: Double get() = TEN_DIV_LN10 * intensityAttenuationPerM

  /**
   * Cycle- and space-averaged energy density `⟨u⟩` (`J/m³`) for the sinusoidal mechanical plane wave:
   * - Traveling wave `s = A sin(kx − ωt)`: `⟨u⟩ = ½ ρ ω² A²`.
   * - Standing wave `s = A sin(kx) cos(ωt)`: `⟨u⟩ = ¼ ρ ω² A²`.
   */
  val planeWaveEnergyDensityJPerM3: Double
    get() {
      val factor = if (transportMode == WaveIntensityTransportMode.TRAVELING) 0.5 else 0.25
      return factor * mediumDensityKgPerM3 * angularFrequencyRadPerS * angularFrequencyRadPerS * amplitudeM * amplitudeM
    }

  /**
   * Time-averaged intensity `I` (`W/m²`) for the sinusoidal mechanical plane wave:
   * - Traveling wave: `I = ⟨u⟩ · v = ½ ρ v ω² A²`.
   * - Standing wave: `0.0` (local oscillatory flux averages to zero net transport).
   */
  val planeWaveAverageIntensityWPerM2: Double
    get() = when (transportMode) {
      WaveIntensityTransportMode.TRAVELING -> planeWaveEnergyDensityJPerM3 * waveSpeedMPerS
      WaveIntensityTransportMode.STANDING -> 0.0
    }

  /** Total power carried by the plane-wave model across [planeAreaM2]: `P = I · A` (W). */
  val planeWavePowerAcrossAreaWatts: Double
    get() = planeWaveAverageIntensityWPerM2 * planeAreaM2

  companion object {
    private val TEN_DIV_LN10: Double = 10.0 / ln(10.0)

    const val DEFAULT_SOURCE_POWER_W: Double = 100.0
    const val DEFAULT_PLANE_AREA_M2: Double = 4.0
    const val DEFAULT_CYLINDER_LENGTH_M: Double = 2.0
    const val DEFAULT_ATTENUATION_PER_M: Double = 0.0
    const val DEFAULT_MEDIUM_DENSITY_KG_M3: Double = 1.21 // Air at ~20 °C
    const val DEFAULT_WAVE_SPEED_M_S: Double = 343.0 // Sound in air at ~20 °C
    const val DEFAULT_AMPLITUDE_M: Double = 1.0e-5 // 10 µm displacement amplitude
    const val DEFAULT_FREQUENCY_HZ: Double = 500.0
    const val DEFAULT_OBSERVATION_TIME_S: Double = 2.0
    const val DEFAULT_SAMPLE_PATCH_AREA_M2: Double = 1.0

    fun sphericalPointSource(): WaveIntensityParameters = WaveIntensityParameters(
      sourcePowerWatts = 100.0,
      spreadingModel = WaveSpreadingModel.SPHERICAL,
      transportMode = WaveIntensityTransportMode.TRAVELING,
      intensityAttenuationPerM = 0.0,
    )

    fun cylindricalLineSource(): WaveIntensityParameters = WaveIntensityParameters(
      sourcePowerWatts = 100.0,
      spreadingModel = WaveSpreadingModel.CYLINDRICAL,
      cylinderAxialLengthM = 2.0,
      transportMode = WaveIntensityTransportMode.TRAVELING,
      intensityAttenuationPerM = 0.0,
    )

    fun losslessPlaneWave(): WaveIntensityParameters = WaveIntensityParameters(
      sourcePowerWatts = 100.0,
      spreadingModel = WaveSpreadingModel.PLANE,
      planeAreaM2 = 4.0,
      transportMode = WaveIntensityTransportMode.TRAVELING,
      intensityAttenuationPerM = 0.0,
    )

    fun attenuatedMedium(): WaveIntensityParameters = WaveIntensityParameters(
      sourcePowerWatts = 100.0,
      spreadingModel = WaveSpreadingModel.SPHERICAL,
      transportMode = WaveIntensityTransportMode.TRAVELING,
      intensityAttenuationPerM = 0.15,
    )

    fun denseMediumWater(): WaveIntensityParameters = WaveIntensityParameters(
      sourcePowerWatts = 100.0,
      spreadingModel = WaveSpreadingModel.PLANE,
      planeAreaM2 = 4.0,
      transportMode = WaveIntensityTransportMode.TRAVELING,
      mediumDensityKgPerM3 = 1000.0,
      waveSpeedMPerS = 1480.0,
      amplitudeM = 2.0e-7,
      frequencyHz = 500.0,
      intensityAttenuationPerM = 0.0,
    )

    fun standingWaveZeroNet(): WaveIntensityParameters = WaveIntensityParameters(
      sourcePowerWatts = 100.0,
      spreadingModel = WaveSpreadingModel.PLANE,
      planeAreaM2 = 4.0,
      transportMode = WaveIntensityTransportMode.STANDING,
      intensityAttenuationPerM = 0.0,
    )
  }
}

/**
 * Physical evaluation at a single observation distance `r` (m).
 * Degenerate singularities (such as `r = 0` for point/line sources) yield `isDefined = false`
 * with `null` values instead of misleading `Infinity` or `NaN`.
 */
data class IntensityPointResult(
  val distanceM: Double,
  val isDefined: Boolean,
  /** Surface/cross-section area `A(r)` (m²), or `null` at a geometric singularity. */
  val geometricAreaM2: Double?,
  /** Lossless progressive intensity `P / A(r)` (W/m²), ignoring attenuation. */
  val losslessIntensityWPerM2: Double?,
  /** Beer–Lambert decay factor `exp(-α_I · r)` (dimensionless in `[0, 1]`). */
  val attenuationFactor: Double,
  /** Progressive attenuated intensity `(P / A(r)) · exp(-α_I · r)` (W/m²). */
  val progressiveIntensityWPerM2: Double?,
  /**
   * Net time-averaged outward intensity (`W/m²`):
   * equals [progressiveIntensityWPerM2] for traveling waves, and strictly `0.0` for standing waves.
   */
  val netAverageIntensityWPerM2: Double?,
  /** Local average energy density `⟨u⟩ = I_prog / v` (J/m³) for progressive propagation. */
  val progressiveEnergyDensityJPerM3: Double?,
  /** Total energy crossing [WaveIntensityParameters.samplePatchAreaM2] in `observationTimeSeconds` (J). */
  val energyTransferredJ: Double?,
  /** Optional physical diagnostic note (e.g., singularity or zero net transport). */
  val diagnosticNote: String? = null,
)

/** Side-by-side comparison of intensity at two observation distances `r₁` and `r₂`. */
data class DistanceIntensityComparison(
  val first: IntensityPointResult,
  val second: IntensityPointResult,
  /** Distance ratio `r₂ / r₁`, or `null` when `r₁ = 0`. */
  val distanceRatio: Double?,
  /** Lossless geometric ratio `I_lossless(r₂) / I_lossless(r₁)`, or `null` if undefined/zero base. */
  val geometricIntensityRatio: Double?,
  /** Net attenuated ratio `I(r₂) / I(r₁)`, or `null` if undefined/zero base. */
  val intensityRatio: Double?,
  /** Percentage change `(I(r₂) − I(r₁)) / I(r₁) × 100%`, or `null` if undefined/zero base. */
  val percentageChange: Double?,
  /** Attenuation factor between `r₁` and `r₂`: `exp(-α_I (r₂ − r₁))`. */
  val relativeAttenuationFactor: Double,
)

/** Scaling comparison showing how multiplying amplitude and/or frequency scales plane-wave intensity. */
data class ScalingComparisonResult(
  val baseIntensityWPerM2: Double,
  val scaledIntensityWPerM2: Double,
  val amplitudeFactor: Double,
  val frequencyFactor: Double,
  /** Exact multiplier `aFactor² · fFactor²` (`4×` when doubling `A` or `f`, `16×` for both). */
  val intensityMultiplier: Double,
  /** Percentage change `(intensityMultiplier − 1) × 100%`. */
  val percentageChange: Double,
)

/**
 * Pure Kotlin/JVM analytical engine for W26 — Wave Intensity.
 *
 * Covers:
 * - Intensity definition `I = P / A` (`W/m²`) and energy transfer `E = I · A · Δt` (`J`).
 * - Idealized plane (`I ∝ r⁰`), cylindrical (`I = P / (2π r L)`), and spherical (`I = P / (4π r²)`)
 *   spreading models.
 * - Sinusoidal mechanical plane-wave relation `I = ⟨u⟩ v = ½ ρ v ω² A²`.
 * - Exponential intensity attenuation `I(r) = I_geom(r) exp(-α_I r)`.
 * - Exact standing-wave interpretation (`I_net = 0` despite nonzero oscillatory energy density).
 * - Explicit helper separating 1D string power (W25) from 3D area intensity (W26).
 */
class WaveIntensityEngine(
  initialParameters: WaveIntensityParameters = WaveIntensityParameters.sphericalPointSource(),
) {
  var parameters: WaveIntensityParameters = initialParameters
    private set

  fun configure(newParameters: WaveIntensityParameters) {
    parameters = newParameters
  }

  /**
   * Computes geometric surface/cross-section area `A(r)` (m²) for the active spreading model.
   * Returns `null` for singular `r = 0` in cylindrical/spherical geometries.
   */
  fun effectiveAreaAtDistanceM(distanceM: Double): Double? {
    require(distanceM.isFinite() && distanceM >= 0.0) {
      "distanceM must be finite and >= 0 m, got $distanceM"
    }
    val p = parameters
    return when (p.spreadingModel) {
      WaveSpreadingModel.PLANE -> p.planeAreaM2
      WaveSpreadingModel.CYLINDRICAL -> {
        if (distanceM == 0.0) null else 2.0 * PI * distanceM * p.cylinderAxialLengthM
      }
      WaveSpreadingModel.SPHERICAL -> {
        if (distanceM == 0.0) null else 4.0 * PI * distanceM * distanceM
      }
    }
  }

  /** Evaluates intensity, energy density, attenuation, and energy transfer at [distanceM]. */
  fun evaluateAt(distanceM: Double): IntensityPointResult {
    require(distanceM.isFinite() && distanceM >= 0.0) {
      "distanceM must be finite and >= 0 m, got $distanceM"
    }
    val p = parameters
    val atten = attenuationFactorAt(distanceM, p.intensityAttenuationPerM)
    val area = effectiveAreaAtDistanceM(distanceM)
    if (area == null || area <= 0.0) {
      return IntensityPointResult(
        distanceM = distanceM,
        isDefined = false,
        geometricAreaM2 = null,
        losslessIntensityWPerM2 = null,
        attenuationFactor = atten,
        progressiveIntensityWPerM2 = null,
        netAverageIntensityWPerM2 = null,
        progressiveEnergyDensityJPerM3 = null,
        energyTransferredJ = null,
        diagnosticNote = "Singular r = 0 for idealized ${p.spreadingModel.label.lowercase()} source; use r > 0.",
      )
    }

    val losslessI = safeRatio(p.sourcePowerWatts, area)
    val progressiveI = losslessI?.let { canonicalizeZero(it * atten) }
    val netI = when (p.transportMode) {
      WaveIntensityTransportMode.TRAVELING -> progressiveI
      WaveIntensityTransportMode.STANDING -> 0.0
    }
    val energyDensity = progressiveI?.let { canonicalizeZero(it / p.waveSpeedMPerS) }
    val energyTransferred = netI?.let {
      energyTransferredJ(it, p.samplePatchAreaM2, p.observationTimeSeconds)
    }
    val note = if (p.transportMode == WaveIntensityTransportMode.STANDING) {
      "Standing wave: local flux oscillates, net time-averaged outward intensity is 0 W/m²."
    } else if (p.sourcePowerWatts == 0.0) {
      "Zero source power yields zero intensity everywhere."
    } else {
      null
    }

    return IntensityPointResult(
      distanceM = distanceM,
      isDefined = losslessI != null && progressiveI != null,
      geometricAreaM2 = area,
      losslessIntensityWPerM2 = losslessI?.let(::canonicalizeZero),
      attenuationFactor = atten,
      progressiveIntensityWPerM2 = progressiveI,
      netAverageIntensityWPerM2 = netI?.let(::canonicalizeZero),
      progressiveEnergyDensityJPerM3 = energyDensity,
      energyTransferredJ = energyTransferred,
      diagnosticNote = note,
    )
  }

  /** Compares intensity at two distances [r1M] and [r2M] with exact geometric and attenuated ratios. */
  fun compareDistances(r1M: Double, r2M: Double): DistanceIntensityComparison {
    val first = evaluateAt(r1M)
    val second = evaluateAt(r2M)
    val dRatio = if (r1M > 0.0 && r2M.isFinite()) safeRatio(r2M, r1M) else null

    val geomRatio = if (first.losslessIntensityWPerM2 != null && second.losslessIntensityWPerM2 != null && first.losslessIntensityWPerM2 > 0.0) {
      safeRatio(second.losslessIntensityWPerM2, first.losslessIntensityWPerM2)
    } else {
      null
    }

    val netRatio = if (first.progressiveIntensityWPerM2 != null && second.progressiveIntensityWPerM2 != null && first.progressiveIntensityWPerM2 > 0.0) {
      safeRatio(second.progressiveIntensityWPerM2, first.progressiveIntensityWPerM2)
    } else {
      null
    }

    val pctChange = netRatio?.let { canonicalizeZero((it - 1.0) * 100.0) }
    val relAtten = exp(-parameters.intensityAttenuationPerM * (r2M - r1M))

    return DistanceIntensityComparison(
      first = first,
      second = second,
      distanceRatio = dRatio,
      geometricIntensityRatio = geomRatio,
      intensityRatio = netRatio,
      percentageChange = pctChange,
      relativeAttenuationFactor = if (relAtten.isFinite()) relAtten else 0.0,
    )
  }

  /**
   * Evaluates how scaling [amplitudeFactor] and/or [frequencyFactor] scales the sinusoidal
   * mechanical plane-wave intensity (`I ∝ A² f²`).
   */
  fun comparePlaneWaveScaling(
    amplitudeFactor: Double,
    frequencyFactor: Double,
  ): ScalingComparisonResult {
    require(amplitudeFactor.isFinite() && amplitudeFactor >= 0.0) {
      "amplitudeFactor must be finite and >= 0, got $amplitudeFactor"
    }
    require(frequencyFactor.isFinite() && frequencyFactor >= 0.0) {
      "frequencyFactor must be finite and >= 0, got $frequencyFactor"
    }
    val baseI = parameters.planeWaveAverageIntensityWPerM2
    val multiplier = amplitudeFactor * amplitudeFactor * frequencyFactor * frequencyFactor
    val scaledI = canonicalizeZero(baseI * multiplier)
    return ScalingComparisonResult(
      baseIntensityWPerM2 = canonicalizeZero(baseI),
      scaledIntensityWPerM2 = scaledI,
      amplitudeFactor = amplitudeFactor,
      frequencyFactor = frequencyFactor,
      intensityMultiplier = canonicalizeZero(multiplier),
      percentageChange = canonicalizeZero((multiplier - 1.0) * 100.0),
    )
  }

  /** Samples an intensity profile over `[rMinM, rMaxM]` for plotting `I(r)` vs `r`. */
  fun sampleIntensityProfile(
    rMinM: Double,
    rMaxM: Double,
    sampleCount: Int = DEFAULT_PROFILE_SAMPLES,
  ): List<IntensityPointResult> {
    require(rMinM.isFinite() && rMaxM.isFinite() && rMinM >= 0.0 && rMaxM > rMinM) {
      "Invalid distance range [$rMinM, $rMaxM]"
    }
    require(sampleCount >= 2) { "sampleCount must be >= 2" }
    val span = rMaxM - rMinM
    val denom = (sampleCount - 1).toDouble()
    val out = ArrayList<IntensityPointResult>(sampleCount)
    for (i in 0 until sampleCount) {
      out.add(evaluateAt(rMinM + span * (i / denom)))
    }
    return out
  }

  companion object {
    const val DEFAULT_PROFILE_SAMPLES: Int = 96

    /**
     * Fundamental definition `I = P / A` (`W/m²`).
     * Returns `null` for non-positive or non-finite area, avoiding division-by-zero singularities.
     */
    fun intensityFromPowerAndArea(powerWatts: Double, areaM2: Double): Double? {
      if (!powerWatts.isFinite() || !areaM2.isFinite()) return null
      if (powerWatts < 0.0 || areaM2 <= 0.0) return null
      return safeRatio(powerWatts, areaM2)
    }

    /**
     * Explicit conversion helper from a 1D wave power (such as W25's stretched-string power in `W`)
     * to intensity (`W/m²`) **only when a physically justified effective cross-sectional area is
     * supplied**. Returns `null` when [effectiveAreaM2] is non-positive or invalid.
     */
    fun intensityFromLinePowerWithExplicitArea(
      linePowerWatts: Double,
      effectiveAreaM2: Double,
    ): Double? = intensityFromPowerAndArea(linePowerWatts, effectiveAreaM2)

    /**
     * Total energy transferred `E = I · A · Δt` (J). Returns `0.0` if any factor is `0.0`.
     */
    fun energyTransferredJ(
      intensityWPerM2: Double,
      areaM2: Double,
      durationSeconds: Double,
    ): Double {
      require(intensityWPerM2.isFinite() && intensityWPerM2 >= 0.0) {
        "intensityWPerM2 must be finite and >= 0"
      }
      require(areaM2.isFinite() && areaM2 >= 0.0) {
        "areaM2 must be finite and >= 0"
      }
      require(durationSeconds.isFinite() && durationSeconds >= 0.0) {
        "durationSeconds must be finite and >= 0"
      }
      val energy = intensityWPerM2 * areaM2 * durationSeconds
      require(energy.isFinite()) { "energy transfer overflowed" }
      return canonicalizeZero(energy)
    }

    /**
     * Energy density relation for a uniform traveling wave: `⟨u⟩ = I / v` (`J/m³`).
     * Returns `null` if wave speed is non-positive or invalid.
     */
    fun energyDensityFromIntensity(
      intensityWPerM2: Double,
      waveSpeedMPerS: Double,
    ): Double? {
      if (!intensityWPerM2.isFinite() || !waveSpeedMPerS.isFinite()) return null
      if (intensityWPerM2 < 0.0 || waveSpeedMPerS <= 0.0) return null
      return safeRatio(intensityWPerM2, waveSpeedMPerS)
    }

    /**
     * Beer–Lambert intensity attenuation factor `exp(-α_I · r)` with `α_I` in `m⁻¹`.
     */
    fun attenuationFactorAt(distanceM: Double, intensityAttenuationPerM: Double): Double {
      require(distanceM.isFinite() && distanceM >= 0.0) { "distanceM must be finite and >= 0" }
      require(intensityAttenuationPerM.isFinite() && intensityAttenuationPerM >= 0.0) {
        "intensityAttenuationPerM must be finite and >= 0"
      }
      val value = exp(-intensityAttenuationPerM * distanceM)
      return if (value.isFinite()) value else 0.0
    }

    /** Relative percentage change `((I₂ − I₁) / I₁) × 100%`, or `null` when `I₁ ≤ 0`. */
    fun percentageChange(referenceIntensity: Double, newIntensity: Double): Double? {
      if (!referenceIntensity.isFinite() || !newIntensity.isFinite()) return null
      if (referenceIntensity <= 0.0 || newIntensity < 0.0) return null
      val pct = ((newIntensity - referenceIntensity) / referenceIntensity) * 100.0
      return if (pct.isFinite()) canonicalizeZero(pct) else null
    }

    private fun safeRatio(numerator: Double, denominator: Double): Double? {
      if (!numerator.isFinite() || !denominator.isFinite() || denominator <= 0.0) return null
      val result = numerator / denominator
      return if (result.isFinite()) canonicalizeZero(result) else null
    }

    private fun canonicalizeZero(value: Double): Double = if (abs(value) == 0.0) 0.0 else value
  }
}
