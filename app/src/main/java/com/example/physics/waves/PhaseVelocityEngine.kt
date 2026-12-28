package com.example.physics.waves

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sqrt

/** Physical medium or dispersion regime used to examine phase velocity `v_p = ω/k`. */
enum class PhaseVelocityMedium(
  val label: String,
  val shortLabel: String,
  val description: String,
  val isWaveguideSuperluminal: Boolean = false,
) {
  AIR("Air / Reference", "Air", "Non-dispersive acoustic/EM reference (n = 1.00)"),
  WATER("Water (n = 1.333)", "Water", "Optical phase speed reduced by refractive index n"),
  GLASS("Crown Glass (n = 1.52)", "Glass", "Slower crest velocity, compressed wavelength at fixed f"),
  DEEP_WATER("Deep Water Wave", "Deep H₂O", "Gravity wave ω = √(gk); crests travel at 2× group speed"),
  WAVEGUIDE("EM Waveguide", "Waveguide", "ω = √(c²k² + ω_c²); phase velocity exceeds c while v_g < c", true);
}

/** Validated parameters for W42 — Phase Velocity (Curriculum W61). */
data class PhaseVelocityParameters(
  val medium: PhaseVelocityMedium = PhaseVelocityMedium.WATER,
  /** Wave angular frequency `ω` or cyclic frequency `f` in normalized lab units (Hz). */
  val frequencyHz: Double = DEFAULT_FREQUENCY_HZ,
  /** Normalized reference speed `c_ref` (m/s) used for display clarity. */
  val referenceSpeedMps: Double = DEFAULT_REF_SPEED_MPS,
  /** Probe separation `Δx` (meters) measuring phase lag `Δφ = kΔx` and delay `Δt = Δx / v_p`. */
  val probeDeltaXMeters: Double = DEFAULT_PROBE_DX_M,
  /** Wave amplitude (normalized display units). */
  val amplitude: Double = 1.0,
) {
  init {
    require(frequencyHz.isFinite() && frequencyHz > 0.0) { "frequencyHz must be > 0" }
    require(referenceSpeedMps.isFinite() && referenceSpeedMps > 0.0) { "referenceSpeedMps must be > 0" }
    require(probeDeltaXMeters.isFinite() && probeDeltaXMeters >= 0.0) { "probeDeltaXMeters must be >= 0" }
    require(amplitude.isFinite() && amplitude >= 0.0) { "amplitude must be >= 0" }
  }

  companion object {
    const val DEFAULT_FREQUENCY_HZ = 0.75
    const val DEFAULT_REF_SPEED_MPS = 4.0
    const val DEFAULT_PROBE_DX_M = 3.0
    const val N_AIR = 1.0
    const val N_WATER = 1.333
    const val N_GLASS = 1.52
    /** Normalized waveguide cutoff frequency (Hz). */
    const val WAVEGUIDE_CUTOFF_HZ = 0.55
  }
}

/** Derived kinematic quantities for a harmonic traveling wave's phase velocity. */
data class PhaseVelocityAnalysis(
  val angularFreqRadPerS: Double,
  val periodSeconds: Double,
  val phaseVelocityMps: Double,
  val groupVelocityMps: Double,
  val refractiveIndexEff: Double,
  val wavenumberRadPerM: Double,
  val wavelengthMeters: Double,
  val referenceWavelengthMeters: Double,
  val phaseDelaySeconds: Double,
  val phaseDifferenceRad: Double,
  val phaseDifferenceDeg: Double,
  val ratioVpOverRef: Double,
  val isSuperluminalPhase: Boolean,
)

/**
 * Pure Kotlin/JVM physics engine for W42 — Phase Velocity (Curriculum W61).
 *
 * Models constant-phase crest motion `kx − ωt = const ⇒ v_p = ω / k = λ / T = f λ`,
 * wavelength compression at constant frequency across media, and waveguide phase speeds `v_p > c`.
 */
class PhaseVelocityEngine(
  initialParameters: PhaseVelocityParameters = PhaseVelocityParameters(),
) {
  var parameters: PhaseVelocityParameters = initialParameters
    private set

  var timeSeconds: Double = 0.0
    private set

  fun updateParameters(next: PhaseVelocityParameters) {
    parameters = next
  }

  fun advanceBy(dtSeconds: Double) {
    if (!dtSeconds.isFinite() || dtSeconds <= 0.0) return
    timeSeconds += dtSeconds
  }

  fun resetTime() {
    timeSeconds = 0.0
  }

  fun analyze(): PhaseVelocityAnalysis {
    val p = parameters
    val f = p.frequencyHz
    val cRef = p.referenceSpeedMps
    val omega = 2.0 * PI * f
    val period = 1.0 / f
    val lambdaRef = cRef / f

    val vp: Double
    val vg: Double
    val k: Double

    when (p.medium) {
      PhaseVelocityMedium.AIR -> {
        vp = cRef
        vg = cRef
        k = omega / vp
      }
      PhaseVelocityMedium.WATER -> {
        vp = cRef / PhaseVelocityParameters.N_WATER
        vg = vp
        k = omega / vp
      }
      PhaseVelocityMedium.GLASS -> {
        vp = cRef / PhaseVelocityParameters.N_GLASS
        vg = vp
        k = omega / vp
      }
      PhaseVelocityMedium.DEEP_WATER -> {
        // Choose g_eff so deep-water waves share comparable screen speeds around f ≈ 0.75 Hz.
        val gEff = 18.0
        k = (omega * omega) / gEff
        vp = omega / k
        vg = 0.5 * vp
      }
      PhaseVelocityMedium.WAVEGUIDE -> {
        // Enforce propagating mode above cutoff ω > ω_c.
        val omegaC = 2.0 * PI * PhaseVelocityParameters.WAVEGUIDE_CUTOFF_HZ.coerceAtMost(f * 0.85)
        k = sqrt((omega * omega - omegaC * omegaC).coerceAtLeast(1e-6)) / cRef
        vp = omega / k
        vg = (cRef * cRef * k) / omega
      }
    }

    val lambda = 2.0 * PI / k
    val nEff = cRef / vp
    val deltaT = p.probeDeltaXMeters / vp
    val deltaPhi = k * p.probeDeltaXMeters

    return PhaseVelocityAnalysis(
      angularFreqRadPerS = omega,
      periodSeconds = period,
      phaseVelocityMps = vp,
      groupVelocityMps = vg,
      refractiveIndexEff = nEff,
      wavenumberRadPerM = k,
      wavelengthMeters = lambda,
      referenceWavelengthMeters = lambdaRef,
      phaseDelaySeconds = deltaT,
      phaseDifferenceRad = deltaPhi,
      phaseDifferenceDeg = deltaPhi * (180.0 / PI),
      ratioVpOverRef = vp / cRef,
      isSuperluminalPhase = vp > cRef * 1.001,
    )
  }

  /** Instantaneous displacement of the active wave `y(x, t) = A cos(kx − ωt)`. */
  fun waveAt(xMeters: Double, tSeconds: Double = timeSeconds): Double {
    val a = analyze()
    return parameters.amplitude * cos(a.wavenumberRadPerM * xMeters - a.angularFreqRadPerS * tSeconds)
  }

  /** Instantaneous displacement of the reference wave traveling at `c_ref`. */
  fun referenceWaveAt(xMeters: Double, tSeconds: Double = timeSeconds): Double {
    val omega = 2.0 * PI * parameters.frequencyHz
    val kRef = omega / parameters.referenceSpeedMps
    return parameters.amplitude * cos(kRef * xMeters - omega * tSeconds)
  }

  /** Wrapped position of a constant-phase crest (`kx − ωt = 0`) across `[0, windowWidthMeters]`. */
  fun wrappedCrestX(speedMps: Double, windowWidthMeters: Double, tSeconds: Double = timeSeconds): Double {
    val raw = speedMps * tSeconds
    val mod = raw % windowWidthMeters
    return if (mod < 0.0) mod + windowWidthMeters else mod
  }
}
