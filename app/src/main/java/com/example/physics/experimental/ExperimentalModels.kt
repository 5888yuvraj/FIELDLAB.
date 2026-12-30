package com.example.physics.experimental

import com.example.physics.foundations.WeightedLinearFitResult
import com.example.physics.nuclear.CountingStatsResult

/**
 * Explicit model/approximation tier for [ExperimentalPhysicsEngine].
 *
 * Grounded strictly in authoritative Branch A group **`A-H`**
 * (`Experimental physics and instrumentation`, `A106–A120`, `INCOMPLETE_GROUPED_DESCRIPTIONS`
 * per `DQI-002` — no fabricated individual A concept IDs).
 *
 * Pure Kotlin/JVM analytical/statistical utilities — NOT a hardware DAQ, instrument-control,
 * or Monte Carlo detector transport framework.
 */
enum class ExperimentalModelTier(val label: String) {
  CALIBRATION_WLS("Weighted least-squares calibration & GUM first-order uncertainty propagation"),
  ADC_SIGNAL_CHAIN("Idealized SNR, quantization noise, and ENOB measurement-chain diagnostics"),
  VACUUM_KINETIC("Ideal-gas kinetic vacuum mean-free-path, flow regime, and molecular conductance"),
  CRYOGENIC_SIMPLIFIED("Simplified Fourier conduction, grey parallel-plate radiation, and Carnot limit"),
  DETECTOR_DEAD_TIME("Idealized paralyzable / non-paralyzable dead-time, acceptance, and pile-up models"),
}

/** Flow regimes classified by Knudsen number `Kn = λ / L`. */
enum class VacuumFlowRegime(val label: String) {
  VISCOUS("Viscous / continuum flow (Kn < 0.01)"),
  TRANSITIONAL("Transitional / Knudsen flow (0.01 <= Kn <= 0.5)"),
  MOLECULAR("Free molecular flow (Kn > 0.5)"),
}

/** Typed failure reasons for [ExperimentalPhysicsEngine]. */
sealed class ExperimentalFailure(val message: String) {
  class InvalidInput(message: String) : ExperimentalFailure(message)
  class OutOfValidityDomain(message: String) : ExperimentalFailure(message)
  class NumericalFailure(message: String) : ExperimentalFailure(message)
}

/** Explicit typed result wrapper matching EF-2–EF-22 conventions. */
sealed class ExperimentalResult<out T> {
  data class Ok<T>(val value: T) : ExperimentalResult<T>()
  data class Err(val failure: ExperimentalFailure) : ExperimentalResult<Nothing>()

  fun getOrNull(): T? = (this as? Ok)?.value
  fun getOrThrow(): T = when (this) {
    is Ok -> value
    is Err -> error("ExperimentalResult.Err(${failure::class.simpleName}): ${failure.message}")
  }
}

/** Weighted linear calibration result wrapping EF-2 [WeightedLinearFitResult] with residuals. */
class LinearCalibrationResult internal constructor(
  val tier: ExperimentalModelTier,
  val fit: WeightedLinearFitResult,
  private val residuals: DoubleArray,
  private val normalizedPulls: DoubleArray,
  val scopeNote: String,
) {
  fun copyResiduals(): DoubleArray = residuals.copyOf()
  fun copyNormalizedPulls(): DoubleArray = normalizedPulls.copyOf()
}

/** Weighted polynomial calibration (`y = Σ c_k x^k`) with full covariance matrix from EF-3 LU inverse. */
class PolynomialCalibrationResult internal constructor(
  val tier: ExperimentalModelTier,
  val degree: Int,
  private val coefficients: DoubleArray,
  private val coefficientStdErrs: DoubleArray,
  private val covarianceFlat: DoubleArray,
  private val residuals: DoubleArray,
  val chiSquared: Double,
  val degreesOfFreedom: Int,
  val reducedChiSquared: Double,
  val rSquared: Double,
  val scopeNote: String,
) {
  val paramCount: Int get() = coefficients.size
  fun copyCoefficients(): DoubleArray = coefficients.copyOf()
  fun copyCoefficientStdErrs(): DoubleArray = coefficientStdErrs.copyOf()
  fun copyResiduals(): DoubleArray = residuals.copyOf()

  /** Evaluates calibrated polynomial prediction and propagated 1σ uncertainty at [x]. */
  fun predict(x: Double): Pair<Double, Double> {
    val p = coefficients.size
    var y = 0.0
    val basis = DoubleArray(p)
    var xPow = 1.0
    for (k in 0 until p) {
      basis[k] = xPow
      y += coefficients[k] * xPow
      xPow *= x
    }
    var variance = 0.0
    for (i in 0 until p) {
      for (j in 0 until p) {
        variance += basis[i] * covarianceFlat[i * p + j] * basis[j]
      }
    }
    return y to kotlin.math.sqrt(maxOf(0.0, variance))
  }
}

/** Precision, accuracy, and combined uncertainty summary for repeated scalar measurements. */
data class MeasurementSummaryResult(
  val tier: ExperimentalModelTier,
  val count: Int,
  val mean: Double,
  val sampleStdDev: Double,
  val standardErrorOfMean: Double,
  val systematicUncertainty: Double,
  val combinedUncertainty: Double,
  val expandedUncertainty: Double,
  val coverageFactorK: Double,
  val biasFromReference: Double?,
  val scopeNote: String,
)

/** Idealized signal-chain / ADC quantization diagnostics. */
data class SignalChainResult(
  val tier: ExperimentalModelTier,
  val snrLinearAmplitude: Double,
  val snrDb: Double,
  val effectiveNumberOfBits: Double,
  val quantizationStepLsbV: Double?,
  val quantizationNoiseRmsV: Double?,
  val scopeNote: String,
)

/** Ideal-gas vacuum pressure conversion, mean-free-path, and Knudsen flow-regime summary. */
data class VacuumGasDiagnostics(
  val tier: ExperimentalModelTier,
  val pressurePa: Double,
  val pressureMbar: Double,
  val pressureTorr: Double,
  val pressureAtm: Double,
  val numberDensityPerM3: Double,
  val meanThermalSpeedMps: Double,
  val meanFreePathM: Double,
  val knudsenNumber: Double,
  val flowRegime: VacuumFlowRegime,
  val scopeNote: String,
)

/** Simplified cryogenic heat-load and Carnot minimum-work summary. */
data class CryogenicLoadResult(
  val tier: ExperimentalModelTier,
  val conductionLoadW: Double,
  val radiationLoadW: Double,
  val totalHeatLoadW: Double,
  val carnotCop: Double,
  val minCompressorPowerW: Double,
  val scopeNote: String,
)

/** Paralyzable / non-paralyzable detector dead-time correction summary. */
data class DeadTimeResult(
  val tier: ExperimentalModelTier,
  val modelName: String,
  val observedRatePerS: Double,
  val trueRatePerS: Double,
  val deadTimeS: Double,
  val liveTimeFraction: Double,
  val countingLossFraction: Double,
  val scopeNote: String,
)

/** Detector acceptance, absolute efficiency, Poisson pile-up, and energy resolution summary. */
data class DetectorResponseResult(
  val tier: ExperimentalModelTier,
  val geometricAcceptance: Double,
  val absoluteEfficiency: Double,
  val pileUpProbability: Double?,
  val energyResolutionFraction: Double?,
  val fanoLimitedFwhmEv: Double?,
  val countingStats: CountingStatsResult?,
  val scopeNote: String,
)
