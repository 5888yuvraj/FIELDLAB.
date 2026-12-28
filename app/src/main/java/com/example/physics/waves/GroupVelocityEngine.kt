package com.example.physics.waves

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sqrt

/** Physical dispersion relations explored in W41 — Group Velocity (Curriculum W60). */
enum class DispersionModel(
  val label: String,
  val shortLabel: String,
  val equation: String,
) {
  NON_DISPERSIVE("Non-dispersive", "Linear", "ω(k) = c k"),
  DEEP_WATER("Deep Water", "Water", "ω(k) = √(g k)"),
  WAVEGUIDE("Waveguide / KG", "Waveguide", "ω(k) = √(c²k² + ω_c²)"),
  STIFF_STRING("Stiff String", "Stiff", "ω(k) = c k √(1 + α k²)"),
  BACKWARD_ENVELOPE("Backward Group", "Backward", "ω(k) = ω₀ − b k²");
}

/** Classification of group vs. phase velocity ordering. */
enum class DispersionRegime(val label: String) {
  NON_DISPERSIVE("Non-dispersive (v_g = v_p)"),
  NORMAL("Normal (v_g < v_p)"),
  ANOMALOUS("Anomalous (v_g > v_p)"),
  BACKWARD("Backward envelope (v_g < 0 < v_p)"),
}

/** Validated parameters for W41 — Group Velocity (Curriculum W60). */
data class GroupVelocityParameters(
  val model: DispersionModel = DispersionModel.DEEP_WATER,
  /** Central carrier wavenumber `k₀ > 0` (rad/m). */
  val wavenumberK: Double = DEFAULT_K,
  /** Half-bandwidth `Δk` (rad/m) for the two-wave beat analogy verifying `Δω/Δk → dω/dk`. */
  val deltaK: Double = DEFAULT_DELTA_K,
  /** Characteristic speed parameter `c` (m/s) for linear, waveguide, and stiff-string models. */
  val baseSpeedC: Double = DEFAULT_SPEED_C,
  /** Cutoff frequency `ω_c` (rad/s) for waveguide / Klein–Gordon dispersion. */
  val cutoffOmegaC: Double = DEFAULT_CUTOFF_OMEGA,
  /** Stiffness parameter `α` (m²) for stiff-string dispersion. */
  val stiffnessAlpha: Double = DEFAULT_STIFFNESS_ALPHA,
  /** Effective gravity `g` (m/s²) for deep-water gravity waves. */
  val gravityG: Double = DEFAULT_GRAVITY_G,
  /** Base offset `ω₀` (rad/s) for backward-envelope dispersion. */
  val backwardOmega0: Double = DEFAULT_BACKWARD_OMEGA0,
  /** Negative curvature coefficient `b` (m²/s) for backward-envelope dispersion. */
  val backwardB: Double = DEFAULT_BACKWARD_B,
) {
  init {
    require(wavenumberK.isFinite() && wavenumberK > 0.0) { "wavenumberK must be > 0" }
    require(deltaK.isFinite() && deltaK > 0.0) { "deltaK must be > 0" }
    require(baseSpeedC.isFinite() && baseSpeedC > 0.0) { "baseSpeedC must be > 0" }
    require(cutoffOmegaC.isFinite() && cutoffOmegaC >= 0.0) { "cutoffOmegaC must be >= 0" }
    require(stiffnessAlpha.isFinite() && stiffnessAlpha >= 0.0) { "stiffnessAlpha must be >= 0" }
    require(gravityG.isFinite() && gravityG > 0.0) { "gravityG must be > 0" }
    require(backwardOmega0.isFinite() && backwardOmega0 > 0.0) { "backwardOmega0 must be > 0" }
    require(backwardB.isFinite() && backwardB > 0.0) { "backwardB must be > 0" }
  }

  companion object {
    const val DEFAULT_K = 2.0
    const val DEFAULT_DELTA_K = 0.25
    const val DEFAULT_SPEED_C = 2.5
    const val DEFAULT_CUTOFF_OMEGA = 3.5
    const val DEFAULT_STIFFNESS_ALPHA = 0.18
    const val DEFAULT_GRAVITY_G = 9.81
    const val DEFAULT_BACKWARD_OMEGA0 = 10.0
    const val DEFAULT_BACKWARD_B = 0.35
  }
}

/** Dispersion analysis snapshot at wavenumber `k₀`. */
data class GroupVelocityAnalysis(
  val omegaRadPerS: Double,
  val phaseVelocityMps: Double,
  val groupVelocityMps: Double,
  /** Finite-difference group speed `Δω / Δk` from the two-wave beat pair around `k₀`. */
  val secantGroupVelocityMps: Double,
  val ratioVgOverVp: Double,
  val regime: DispersionRegime,
  val vpTimesVg: Double,
  val wavelengthMeters: Double,
  val isValidBand: Boolean,
)

/**
 * Pure Kotlin/JVM physics engine for W41 — Group Velocity (Curriculum W60).
 *
 * Compares carrier phase velocity `v_p = ω(k) / k` with envelope group velocity `v_g = dω / dk`
 * across five dispersion relations, alongside a two-wave beat visualization showing `Δω/Δk → dω/dk`.
 */
class GroupVelocityEngine(
  initialParameters: GroupVelocityParameters = GroupVelocityParameters(),
) {
  var parameters: GroupVelocityParameters = initialParameters
    private set

  var timeSeconds: Double = 0.0
    private set

  fun updateParameters(next: GroupVelocityParameters) {
    parameters = next
  }

  fun advanceBy(dtSeconds: Double) {
    if (!dtSeconds.isFinite() || dtSeconds <= 0.0) return
    timeSeconds += dtSeconds
  }

  fun resetTime() {
    timeSeconds = 0.0
  }

  /** Evaluates angular frequency `ω(k)` (rad/s). Clamped to `>= 0` for backward-envelope beyond band edge. */
  fun omegaAt(kRadPerM: Double): Double {
    val p = parameters
    val k = kRadPerM.coerceAtLeast(1e-6)
    return when (p.model) {
      DispersionModel.NON_DISPERSIVE -> p.baseSpeedC * k
      DispersionModel.DEEP_WATER -> sqrt(p.gravityG * k)
      DispersionModel.WAVEGUIDE -> sqrt(p.baseSpeedC * p.baseSpeedC * k * k + p.cutoffOmegaC * p.cutoffOmegaC)
      DispersionModel.STIFF_STRING -> p.baseSpeedC * k * sqrt(1.0 + p.stiffnessAlpha * k * k)
      DispersionModel.BACKWARD_ENVELOPE -> (p.backwardOmega0 - p.backwardB * k * k).coerceAtLeast(0.0)
    }
  }

  /** Exact analytical group velocity `v_g = dω / dk` (m/s). */
  fun groupVelocityAt(kRadPerM: Double): Double {
    val p = parameters
    val k = kRadPerM.coerceAtLeast(1e-6)
    return when (p.model) {
      DispersionModel.NON_DISPERSIVE -> p.baseSpeedC
      DispersionModel.DEEP_WATER -> 0.5 * sqrt(p.gravityG / k)
      DispersionModel.WAVEGUIDE -> {
        val omega = sqrt(p.baseSpeedC * p.baseSpeedC * k * k + p.cutoffOmegaC * p.cutoffOmegaC)
        (p.baseSpeedC * p.baseSpeedC * k) / omega
      }
      DispersionModel.STIFF_STRING -> {
        val ak2 = p.stiffnessAlpha * k * k
        p.baseSpeedC * (1.0 + 2.0 * ak2) / sqrt(1.0 + ak2)
      }
      DispersionModel.BACKWARD_ENVELOPE -> -2.0 * p.backwardB * k
    }
  }

  fun analyze(): GroupVelocityAnalysis {
    val p = parameters
    val k0 = p.wavenumberK
    val isValidBand = p.model != DispersionModel.BACKWARD_ENVELOPE ||
      (p.backwardOmega0 - p.backwardB * k0 * k0) > 0.05
    val omega = omegaAt(k0)
    val vp = omega / k0
    val vg = groupVelocityAt(k0)
    val effectiveDk = p.deltaK.coerceAtMost(k0 * 0.45)
    val secantVg = (omegaAt(k0 + effectiveDk) - omegaAt(k0 - effectiveDk)) / (2.0 * effectiveDk)
    val ratio = if (abs(vp) > 1e-9) vg / vp else 0.0

    val regime = when {
      vg < -1e-4 && vp > 1e-4 -> DispersionRegime.BACKWARD
      abs(vg - vp) <= 1e-3 * maxOf(1.0, abs(vp)) -> DispersionRegime.NON_DISPERSIVE
      vg < vp -> DispersionRegime.NORMAL
      else -> DispersionRegime.ANOMALOUS
    }

    return GroupVelocityAnalysis(
      omegaRadPerS = omega,
      phaseVelocityMps = vp,
      groupVelocityMps = vg,
      secantGroupVelocityMps = secantVg,
      ratioVgOverVp = ratio,
      regime = regime,
      vpTimesVg = vp * vg,
      wavelengthMeters = 2.0 * PI / k0,
      isValidBand = isValidBand,
    )
  }

  /** Normalized two-wave superposition `0.5 [cos(k₋x − ω₋t) + cos(k₊x − ω₊t)]`. */
  fun waveGroupAt(xMeters: Double, tSeconds: Double = timeSeconds): Double {
    val p = parameters
    val dk = p.deltaK.coerceAtMost(p.wavenumberK * 0.45)
    val k1 = p.wavenumberK - dk
    val k2 = p.wavenumberK + dk
    return 0.5 * (cos(k1 * xMeters - omegaAt(k1) * tSeconds) + cos(k2 * xMeters - omegaAt(k2) * tSeconds))
  }

  /** Envelope factor `cos(Δk x − Δω t)` of the two-wave group. */
  fun envelopeAt(xMeters: Double, tSeconds: Double = timeSeconds): Double {
    val p = parameters
    val dk = p.deltaK.coerceAtMost(p.wavenumberK * 0.45)
    val dOmega = 0.5 * (omegaAt(p.wavenumberK + dk) - omegaAt(p.wavenumberK - dk))
    return cos(dk * xMeters - dOmega * tSeconds)
  }

  /** Wrapped position of a tracked carrier crest or envelope peak across `[0, windowWidthMeters]`. */
  fun wrappedMarkerX(velocityMps: Double, initialX: Double, windowWidthMeters: Double, tSeconds: Double = timeSeconds): Double {
    val raw = initialX + velocityMps * tSeconds
    val mod = raw % windowWidthMeters
    return if (mod < 0.0) mod + windowWidthMeters else mod
  }
}
