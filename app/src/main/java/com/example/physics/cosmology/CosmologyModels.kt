package com.example.physics.cosmology

import com.example.physics.thermodynamics.BlackbodySummary

/**
 * Explicit model/approximation tier for [CosmologyEngine].
 *
 * Grounded strictly in authoritative Branch A group **`A-A`**
 * (`Astrophysics and cosmology`, `A10–A12` and `A13–A15` educational scope;
 * `INCOMPLETE_GROUPED_DESCRIPTIONS` per `DQI-002` — no fabricated individual A concept IDs).
 */
enum class CosmologyModelTier(val label: String) {
  FLRW_ANALYTICAL("Analytical homogeneous isotropic FLRW metric relations"),
  FLRW_QUADRATURE("Numerical FLRW integral via EF-2 adaptive Simpson quadrature"),
  FLRW_ODE_EXPANSION("Numerical Friedmann expansion history via EF-5 Dormand–Prince 5(4)"),
  CMB_BLACKBODY_DELEGATION("Equilibrium blackbody CMB thermodynamics delegated to EF-9 engines"),
}

/** Typed failure reasons for [CosmologyEngine]. */
sealed class CosmologyFailure(val message: String) {
  class InvalidInput(message: String) : CosmologyFailure(message)
  class OutOfValidityDomain(message: String) : CosmologyFailure(message)
  class NumericalFailure(message: String) : CosmologyFailure(message)
}

/** Explicit typed result wrapper matching EF-2–EF-19 conventions. */
sealed class CosmologyResult<out T> {
  data class Ok<T>(val value: T) : CosmologyResult<T>()
  data class Err(val failure: CosmologyFailure) : CosmologyResult<Nothing>()

  fun getOrNull(): T? = (this as? Ok)?.value
  fun getOrThrow(): T = when (this) {
    is Ok -> value
    is Err -> error("CosmologyResult.Err(${failure::class.simpleName}): ${failure.message}")
  }
}

/**
 * Homogeneous isotropic FLRW background cosmological parameters (flat, open, or closed).
 *
 * Curvature density parameter is derived as `Ω_k = 1 - Ω_m - Ω_r - Ω_Λ`.
 * Constant-`w` dark energy is fixed to cosmological constant `w = -1` in this bounded model.
 */
data class CosmologyParams(
  val h0KmSPerMpc: Double,
  val omegaM: Double,
  val omegaR: Double,
  val omegaLambda: Double,
  val tCmb0K: Double = 2.7255,
) {
  val omegaK: Double get() = 1.0 - omegaM - omegaR - omegaLambda

  companion object {
    /** Representative Planck 2018-like flat `ΛCDM` parameter set (radiation included). */
    val PLANCK_FLAT_LCDM = CosmologyParams(
      h0KmSPerMpc = 67.4,
      omegaM = 0.315,
      omegaR = 9.2e-5,
      omegaLambda = 1.0 - 0.315 - 9.2e-5,
      tCmb0K = 2.7255,
    )

    /** Flat matter-dominated Einstein–de Sitter benchmark (`t_0 = 2 / (3 H_0)`). */
    val EINSTEIN_DE_SITTER = CosmologyParams(
      h0KmSPerMpc = 70.0,
      omegaM = 1.0,
      omegaR = 0.0,
      omegaLambda = 0.0,
    )

    /** Flat radiation-dominated benchmark (`t_0 = 1 / (2 H_0)`). */
    val RADIATION_ONLY = CosmologyParams(
      h0KmSPerMpc = 70.0,
      omegaM = 0.0,
      omegaR = 1.0,
      omegaLambda = 0.0,
    )

    /** Empty negatively curved Milne universe (`Ω_k = 1`, `t_0 = 1 / H_0`). */
    val EMPTY_MILNE = CosmologyParams(
      h0KmSPerMpc = 70.0,
      omegaM = 0.0,
      omegaR = 0.0,
      omegaLambda = 0.0,
    )
  }
}

/** Friedmann and acceleration equation residuals at scale factor `a`. */
data class FriedmannDiagnostics(
  val tier: CosmologyModelTier,
  val scaleFactorA: Double,
  val redshiftZ: Double,
  val dimensionlessHubbleE: Double,
  val hubblePerS: Double,
  val hubbleKmSPerMpc: Double,
  val criticalDensityKgPerM3: Double,
  val decelerationParameterQ: Double,
  val firstFriedmannResidual: Double,
  val omegaMEffective: Double,
  val omegaREffective: Double,
  val omegaKEffective: Double,
  val omegaLambdaEffective: Double,
)

/** FLRW cosmological distances at redshift `z` with explicit model metadata. */
data class CosmologyDistancesResult(
  val tier: CosmologyModelTier,
  val redshiftZ: Double,
  val scaleFactorA: Double,
  val comovingDistanceMpc: Double,
  val transverseComovingDistanceMpc: Double,
  val angularDiameterDistanceMpc: Double,
  val luminosityDistanceMpc: Double,
  val distanceModulusMag: Double?,
  val etheringtonReciprocityRatio: Double?,
  val curvatureType: String,
  val scopeNote: String,
)

/** Cosmic age and lookback-time summary at redshift `z`. */
data class CosmicTimeResult(
  val tier: CosmologyModelTier,
  val redshiftZ: Double,
  val scaleFactorA: Double,
  val hubbleTimeGyr: Double,
  val ageAtZ0Gyr: Double,
  val ageAtZGyr: Double,
  val lookbackTimeGyr: Double,
  val scopeNote: String,
)

/** Numerical expansion history `a(t)` integrated via EF-5 adaptive ODE solver. */
class ExpansionHistoryResult internal constructor(
  val tier: CosmologyModelTier,
  val params: CosmologyParams,
  private val timesGyr: DoubleArray,
  private val scaleFactors: DoubleArray,
  private val hubbleKmSPerMpc: DoubleArray,
  val scopeNote: String,
) {
  val sampleCount: Int get() = timesGyr.size
  fun copyTimesGyr(): DoubleArray = timesGyr.copyOf()
  fun copyScaleFactors(): DoubleArray = scaleFactors.copyOf()
  fun copyHubbleKmSPerMpc(): DoubleArray = hubbleKmSPerMpc.copyOf()
}

/** CMB equilibrium photon-bath state at redshift `z`, delegating to EF-9 engines. */
data class CmbRedshiftState(
  val tier: CosmologyModelTier,
  val redshiftZ: Double,
  val temperatureK: Double,
  val energyDensityJPerM3: Double,
  val photonNumberDensityPerM3: Double,
  val blackbody: BlackbodySummary,
  val scopeNote: String,
)
