package com.example.physics.experimental

import com.example.physics.foundations.PhysicalConstants
import com.example.physics.foundations.StochasticAndStatsEngine
import com.example.physics.foundations.UnitsConverter
import com.example.physics.math.AnalysisResult
import com.example.physics.math.DenseMatrix
import com.example.physics.math.ErrorPropagation
import com.example.physics.math.LinearAlgebraResult
import com.example.physics.math.LuDecomposition
import com.example.physics.math.PropagatedResult
import com.example.physics.math.UncertainValue
import com.example.physics.nuclear.NuclearPhysicsEngine
import com.example.physics.nuclear.NuclearResult
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Pure Kotlin/JVM experimental physics and instrumentation engine (`Branch A`, group **`A-H`**,
 * `A106–A120` educational scope; `INCOMPLETE_GROUPED_DESCRIPTIONS` per `DQI-002` —
 * no fabricated individual A concept IDs).
 *
 * Covers weighted linear & polynomial calibration, GUM uncertainty summaries & propagation,
 * signal-chain SNR/ADC diagnostics, vacuum regimes/mean-free-path/conductance/pumping speed,
 * simplified cryogenic heat-load & Carnot power limits, detector acceptance/efficiency,
 * paralyzable/non-paralyzable dead-time correction, pile-up, and Fano energy resolution.
 *
 * Reuses EF-2 [PhysicalConstants], [UnitsConverter], [StochasticAndStatsEngine],
 * [ErrorPropagation], EF-3 [DenseMatrix]/[LuDecomposition], and EF-15 [NuclearPhysicsEngine].
 *
 * Excludes hardware DAQ, instrument-control protocols, and Monte Carlo detector transport.
 */
object ExperimentalPhysicsEngine {
  private val KB = PhysicalConstants.BOLTZMANN_CONSTANT_KB
  private val SIGMA = PhysicalConstants.STEFAN_BOLTZMANN_SIGMA
  private val R_GAS = PhysicalConstants.MOLAR_GAS_CONSTANT_R
  private val FWHM_FACTOR = 2.0 * sqrt(2.0 * ln(2.0)) // 2.354820045...

  // ---- Measurement theory, calibration & uncertainty (A106–A108) ----

  /** Delegates ND first-order uncertainty propagation to EF-2 [ErrorPropagation.propagateND]. */
  fun propagateUncertainty(
    f: (DoubleArray) -> Double,
    inputs: List<UncertainValue>,
  ): ExperimentalResult<PropagatedResult> =
    when (val r = ErrorPropagation.propagateND(f, inputs)) {
      is AnalysisResult.Ok -> ExperimentalResult.Ok(r.value)
      is AnalysisResult.Err -> errInvalid("Uncertainty propagation failed: ${r.failure}")
    }

  /** Summarizes repeated scalar readings with random/systematic combined and expanded uncertainty. */
  fun summarizeMeasurements(
    samples: DoubleArray,
    systematicUncertainty: Double = 0.0,
    coverageFactorK: Double = 2.0,
    referenceValue: Double? = null,
  ): ExperimentalResult<MeasurementSummaryResult> {
    if (samples.size < 2 || samples.any { !it.isFinite() }) {
      return errInvalid("Require at least 2 finite measurement samples")
    }
    if (!systematicUncertainty.isFinite() || systematicUncertainty < 0.0 ||
      !coverageFactorK.isFinite() || coverageFactorK <= 0.0 ||
      (referenceValue != null && !referenceValue.isFinite())
    ) {
      return errInvalid("Require finite systematicUncertainty >= 0, coverageFactorK > 0, and finite referenceValue")
    }
    val n = samples.size
    val mean = samples.sum() / n
    var ss = 0.0
    for (v in samples) {
      val d = v - mean
      ss += d * d
    }
    val stdDev = sqrt(ss / (n - 1))
    val sem = stdDev / sqrt(n.toDouble())
    val uc = sqrt(sem * sem + systematicUncertainty * systematicUncertainty)
    return ExperimentalResult.Ok(
      MeasurementSummaryResult(
        tier = ExperimentalModelTier.CALIBRATION_WLS,
        count = n,
        mean = mean,
        sampleStdDev = stdDev,
        standardErrorOfMean = sem,
        systematicUncertainty = systematicUncertainty,
        combinedUncertainty = uc,
        expandedUncertainty = coverageFactorK * uc,
        coverageFactorK = coverageFactorK,
        biasFromReference = referenceValue?.let { mean - it },
        scopeNote = "Type-A SEM combined in quadrature with Type-B systematic uncertainty; assumes independent readings",
      ),
    )
  }

  /** Weighted linear calibration (`y = a + b x`) reusing EF-2 [StochasticAndStatsEngine.weightedLinearFit]. */
  fun fitLinearCalibration(
    x: DoubleArray,
    y: DoubleArray,
    sigmaY: DoubleArray,
  ): ExperimentalResult<LinearCalibrationResult> {
    if (x.size < 3 || y.size != x.size || sigmaY.size != x.size ||
      x.any { !it.isFinite() } || y.any { !it.isFinite() } || sigmaY.any { !it.isFinite() || it <= 0.0 }
    ) {
      return errInvalid("Require matching finite x, y, sigmaY arrays of length >= 3 with sigmaY > 0")
    }
    val fit = try {
      StochasticAndStatsEngine.weightedLinearFit(x, y, sigmaY)
    } catch (e: IllegalArgumentException) {
      return errInvalid("Weighted linear fit failed: ${e.message}")
    }
    val res = DoubleArray(x.size) { i -> y[i] - (fit.intercept + fit.slope * x[i]) }
    val pulls = DoubleArray(x.size) { i -> res[i] / sigmaY[i] }
    return ExperimentalResult.Ok(
      LinearCalibrationResult(
        tier = ExperimentalModelTier.CALIBRATION_WLS,
        fit = fit,
        residuals = res,
        normalizedPulls = pulls,
        scopeNote = "Exact WLS linear calibration; assumes uncorrelated Gaussian y errors and negligible x error",
      ),
    )
  }

  /**
   * Weighted polynomial calibration (`y = Σ_{k=0}^d c_k x^k`) solved via normal equations using
   * EF-3 [DenseMatrix] and [LuDecomposition] for exact parameter covariance `(Xᵀ W X)⁻¹`.
   */
  fun fitPolynomialCalibration(
    x: DoubleArray,
    y: DoubleArray,
    sigmaY: DoubleArray,
    degree: Int,
  ): ExperimentalResult<PolynomialCalibrationResult> {
    val n = x.size
    if (degree < 1 || degree > 6) return errInvalid("degree must be in [1, 6], got $degree")
    val p = degree + 1
    if (n <= p || y.size != n || sigmaY.size != n ||
      x.any { !it.isFinite() } || y.any { !it.isFinite() } || sigmaY.any { !it.isFinite() || it <= 0.0 }
    ) {
      return errInvalid("Require n > degree + 1 matching finite arrays with sigmaY > 0")
    }
    // Assemble normal matrix A = X^T W X and RHS b = X^T W y
    val aRows = Array(p) { DoubleArray(p) }
    val rhs = DoubleArray(p)
    var wSum = 0.0
    var wySum = 0.0
    for (i in 0 until n) {
      val w = 1.0 / (sigmaY[i] * sigmaY[i])
      wSum += w
      wySum += w * y[i]
      val pows = DoubleArray(p)
      var xp = 1.0
      for (k in 0 until p) {
        pows[k] = xp
        xp *= x[i]
      }
      for (r in 0 until p) {
        rhs[r] += w * pows[r] * y[i]
        for (c in 0 until p) {
          aRows[r][c] += w * pows[r] * pows[c]
        }
      }
    }
    val mat = when (val r = DenseMatrix.fromRows(aRows)) {
      is LinearAlgebraResult.Ok -> r.value
      is LinearAlgebraResult.Err -> return errNum("Normal matrix construction failed: ${r.failure}")
    }
    val lu = when (val r = LuDecomposition.factorize(mat)) {
      is LinearAlgebraResult.Ok -> r.value
      is LinearAlgebraResult.Err -> return errNum("Normal matrix LU factorization failed (ill-conditioned design): ${r.failure}")
    }
    val coeffs = when (val r = lu.solve(rhs)) {
      is LinearAlgebraResult.Ok -> r.value
      is LinearAlgebraResult.Err -> return errNum("Normal equation solve failed: ${r.failure}")
    }
    val covMat = when (val r = lu.inverse()) {
      is LinearAlgebraResult.Ok -> r.value
      is LinearAlgebraResult.Err -> return errNum("Covariance matrix inversion failed: ${r.failure}")
    }
    val covFlat = DoubleArray(p * p) { idx -> covMat[idx / p, idx % p] }
    val stdErrs = DoubleArray(p) { k -> sqrt(maxOf(0.0, covMat[k, k])) }

    val yBar = wySum / wSum
    val res = DoubleArray(n)
    var chi2 = 0.0
    var ssTot = 0.0
    for (i in 0 until n) {
      var yHat = 0.0
      var xp = 1.0
      for (k in 0 until p) {
        yHat += coeffs[k] * xp
        xp *= x[i]
      }
      val rVal = y[i] - yHat
      res[i] = rVal
      val w = 1.0 / (sigmaY[i] * sigmaY[i])
      chi2 += w * rVal * rVal
      val dy = y[i] - yBar
      ssTot += w * dy * dy
    }
    val dof = n - p
    val r2 = if (ssTot > 0.0) 1.0 - chi2 / ssTot else 1.0
    return ExperimentalResult.Ok(
      PolynomialCalibrationResult(
        tier = ExperimentalModelTier.CALIBRATION_WLS,
        degree = degree,
        coefficients = coeffs,
        coefficientStdErrs = stdErrs,
        covarianceFlat = covFlat,
        residuals = res,
        chiSquared = chi2,
        degreesOfFreedom = dof,
        reducedChiSquared = chi2 / dof,
        rSquared = r2,
        scopeNote = "WLS polynomial normal equations (deg <= 6); high-degree uncentered x can be ill-conditioned",
      ),
    )
  }

  // ---- Signal-chain SNR & ADC quantization diagnostics (A109–A111) ----

  /** Computes amplitude SNR (dB), ENOB, and optional ideal ADC quantization step/RMS noise. */
  fun signalChainDiagnostics(
    signalRmsV: Double,
    noiseRmsV: Double,
    adcBits: Int? = null,
    fullScaleRangeV: Double? = null,
  ): ExperimentalResult<SignalChainResult> {
    if (!signalRmsV.isFinite() || signalRmsV <= 0.0 || !noiseRmsV.isFinite() || noiseRmsV <= 0.0) {
      return errInvalid("signalRmsV and noiseRmsV must be finite and > 0")
    }
    val snrLin = signalRmsV / noiseRmsV
    val snrDb = 20.0 * log10(snrLin)
    val enob = (snrDb - 1.76) / 6.02
    var lsb: Double? = null
    var qNoise: Double? = null
    if (adcBits != null && fullScaleRangeV != null) {
      if (adcBits !in 1..32 || !fullScaleRangeV.isFinite() || fullScaleRangeV <= 0.0) {
        return errInvalid("Require adcBits in [1, 32] and fullScaleRangeV > 0")
      }
      lsb = fullScaleRangeV / 2.0.pow(adcBits.toDouble())
      qNoise = lsb / sqrt(12.0)
    }
    return ExperimentalResult.Ok(
      SignalChainResult(
        tier = ExperimentalModelTier.ADC_SIGNAL_CHAIN,
        snrLinearAmplitude = snrLin,
        snrDb = snrDb,
        effectiveNumberOfBits = enob,
        quantizationStepLsbV = lsb,
        quantizationNoiseRmsV = qNoise,
        scopeNote = "Ideal full-scale sine ENOB = (SNR_dB - 1.76)/6.02 and uniform quantization noise LSB/√12",
      ),
    )
  }

  // ---- Vacuum & cryogenic physics (A115–A117) ----

  /**
   * Computes vacuum unit conversions (delegating to EF-2 [UnitsConverter]), ideal-gas number
   * density, kinetic mean free path `λ = 1 / (√2 π d² n)`, Knudsen number, and flow regime.
   */
  fun vacuumGasDiagnostics(
    pressurePa: Double,
    temperatureK: Double = 293.15,
    molarMassKgPerMol: Double = 0.02897,
    molecularDiameterM: Double = 3.72e-10,
    characteristicLengthM: Double = 0.1,
  ): ExperimentalResult<VacuumGasDiagnostics> {
    if (!pressurePa.isFinite() || pressurePa <= 0.0 || !temperatureK.isFinite() || temperatureK <= 0.0 ||
      !molarMassKgPerMol.isFinite() || molarMassKgPerMol <= 0.0 ||
      !molecularDiameterM.isFinite() || molecularDiameterM <= 0.0 ||
      !characteristicLengthM.isFinite() || characteristicLengthM <= 0.0
    ) {
      return errInvalid("All vacuum gas inputs must be finite and > 0")
    }
    val n = pressurePa / (KB * temperatureK)
    val vBar = sqrt((8.0 * R_GAS * temperatureK) / (PI * molarMassKgPerMol))
    val mfp = 1.0 / (sqrt(2.0) * PI * molecularDiameterM * molecularDiameterM * n)
    val kn = mfp / characteristicLengthM
    val regime = when {
      kn < 0.01 -> VacuumFlowRegime.VISCOUS
      kn <= 0.5 -> VacuumFlowRegime.TRANSITIONAL
      else -> VacuumFlowRegime.MOLECULAR
    }
    return ExperimentalResult.Ok(
      VacuumGasDiagnostics(
        tier = ExperimentalModelTier.VACUUM_KINETIC,
        pressurePa = pressurePa,
        pressureMbar = UnitsConverter.convert(pressurePa, UnitsConverter.PASCAL, UnitsConverter.MILLIBAR),
        pressureTorr = UnitsConverter.convert(pressurePa, UnitsConverter.PASCAL, UnitsConverter.TORR),
        pressureAtm = UnitsConverter.convert(pressurePa, UnitsConverter.PASCAL, UnitsConverter.ATMOSPHERE),
        numberDensityPerM3 = n,
        meanThermalSpeedMps = vBar,
        meanFreePathM = mfp,
        knudsenNumber = kn,
        flowRegime = regime,
        scopeNote = "Ideal-gas hard-sphere kinetic theory (defaults represent dry air / N2 near 293 K)",
      ),
    )
  }

  /** Effective pumping speed `S_eff = (1/S_pump + 1/C_total)^(-1)` (`m³/s`). */
  fun effectivePumpingSpeed(pumpSpeedM3PerS: Double, conductanceM3PerS: Double): ExperimentalResult<Double> {
    if (!pumpSpeedM3PerS.isFinite() || pumpSpeedM3PerS <= 0.0 ||
      !conductanceM3PerS.isFinite() || conductanceM3PerS <= 0.0
    ) {
      return errInvalid("pumpSpeedM3PerS and conductanceM3PerS must be finite and > 0")
    }
    return ExperimentalResult.Ok((pumpSpeedM3PerS * conductanceM3PerS) / (pumpSpeedM3PerS + conductanceM3PerS))
  }

  /** Series conductance `1 / C_eff = Σ 1 / C_i` (`m³/s`). */
  fun seriesConductance(conductancesM3PerS: DoubleArray): ExperimentalResult<Double> {
    if (conductancesM3PerS.isEmpty() || conductancesM3PerS.any { !it.isFinite() || it <= 0.0 }) {
      return errInvalid("Require non-empty positive conductances")
    }
    return ExperimentalResult.Ok(1.0 / conductancesM3PerS.sumOf { 1.0 / it })
  }

  /** Parallel conductance `C_eff = Σ C_i` (`m³/s`). */
  fun parallelConductance(conductancesM3PerS: DoubleArray): ExperimentalResult<Double> {
    if (conductancesM3PerS.isEmpty() || conductancesM3PerS.any { !it.isFinite() || it < 0.0 }) {
      return errInvalid("Require non-empty non-negative conductances")
    }
    return ExperimentalResult.Ok(conductancesM3PerS.sum())
  }

  /** Free-molecular-flow orifice conductance `C = (v_bar / 4) A` (`m³/s`). */
  fun molecularApertureConductance(areaM2: Double, temperatureK: Double, molarMassKgPerMol: Double = 0.02897): ExperimentalResult<Double> {
    if (!areaM2.isFinite() || areaM2 <= 0.0 || !temperatureK.isFinite() || temperatureK <= 0.0 ||
      !molarMassKgPerMol.isFinite() || molarMassKgPerMol <= 0.0
    ) {
      return errInvalid("Require positive finite areaM2, temperatureK, and molarMassKgPerMol")
    }
    val vBar = sqrt((8.0 * R_GAS * temperatureK) / (PI * molarMassKgPerMol))
    return ExperimentalResult.Ok(0.25 * vBar * areaM2)
  }

  /** Long cylindrical tube free-molecular conductance `C = (π / 12) v_bar d³ / L` (`L >> d`). */
  fun molecularLongTubeConductance(
    diameterM: Double,
    lengthM: Double,
    temperatureK: Double,
    molarMassKgPerMol: Double = 0.02897,
  ): ExperimentalResult<Double> {
    if (!diameterM.isFinite() || diameterM <= 0.0 || !lengthM.isFinite() || lengthM <= 0.0 ||
      !temperatureK.isFinite() || temperatureK <= 0.0 || !molarMassKgPerMol.isFinite() || molarMassKgPerMol <= 0.0
    ) {
      return errInvalid("Require positive finite tube geometry, temperatureK, and molarMassKgPerMol")
    }
    if (lengthM < 5.0 * diameterM) {
      return errDomain("Long-tube molecular conductance approximation requires L >= 5 d (use aperture/Clausing factor for short tubes)")
    }
    val vBar = sqrt((8.0 * R_GAS * temperatureK) / (PI * molarMassKgPerMol))
    return ExperimentalResult.Ok((PI / 12.0) * vBar * diameterM.pow(3) / lengthM)
  }

  /** Simplified cryogenic conduction + parallel-plate radiation load + Carnot minimum work. */
  fun cryogenicHeatLoad(
    tColdK: Double,
    tHotK: Double,
    thermalConductivityWmK: Double,
    conductionAreaM2: Double,
    conductionLengthM: Double,
    radiationAreaM2: Double = 0.0,
    emissivityHot: Double = 0.1,
    emissivityCold: Double = 0.1,
  ): ExperimentalResult<CryogenicLoadResult> {
    if (!tColdK.isFinite() || tColdK <= 0.0 || !tHotK.isFinite() || tHotK <= tColdK ||
      !thermalConductivityWmK.isFinite() || thermalConductivityWmK < 0.0 ||
      !conductionAreaM2.isFinite() || conductionAreaM2 < 0.0 ||
      !conductionLengthM.isFinite() || conductionLengthM <= 0.0 ||
      !radiationAreaM2.isFinite() || radiationAreaM2 < 0.0 ||
      emissivityHot !in 0.0..1.0 || emissivityCold !in 0.0..1.0
    ) {
      return errInvalid("Require 0 < tColdK < tHotK, positive length, non-negative loads, and emissivities in [0, 1]")
    }
    val qCond = (thermalConductivityWmK * conductionAreaM2 * (tHotK - tColdK)) / conductionLengthM
    val epsEff = if (radiationAreaM2 > 0.0 && emissivityHot > 0.0 && emissivityCold > 0.0) {
      1.0 / (1.0 / emissivityHot + 1.0 / emissivityCold - 1.0)
    } else 0.0
    val qRad = epsEff * SIGMA * radiationAreaM2 * (tHotK.pow(4) - tColdK.pow(4))
    val qTot = qCond + qRad
    val cop = tColdK / (tHotK - tColdK)
    return ExperimentalResult.Ok(
      CryogenicLoadResult(
        tier = ExperimentalModelTier.CRYOGENIC_SIMPLIFIED,
        conductionLoadW = qCond,
        radiationLoadW = qRad,
        totalHeatLoadW = qTot,
        carnotCop = cop,
        minCompressorPowerW = qTot / cop,
        scopeNote = "Constant-k Fourier conduction, diffuse-grey parallel shields, and ideal Carnot limit (real cryocoolers are much less efficient)",
      ),
    )
  }

  // ---- Detector efficiency, dead time, pile-up & resolution (A118–A120) ----

  /** Non-paralyzable dead-time correction: exact `n = m / (1 - m τ)` (`m τ < 1`). */
  fun correctNonParalyzableDeadTime(observedRatePerS: Double, deadTimeS: Double): ExperimentalResult<DeadTimeResult> {
    if (!observedRatePerS.isFinite() || observedRatePerS < 0.0 || !deadTimeS.isFinite() || deadTimeS < 0.0) {
      return errInvalid("observedRatePerS and deadTimeS must be finite and >= 0")
    }
    val mTau = observedRatePerS * deadTimeS
    if (mTau >= 1.0) {
      return errDomain("Non-paralyzable detector saturated: m·τ = $mTau >= 1")
    }
    val nTrue = observedRatePerS / (1.0 - mTau)
    val live = 1.0 - mTau
    return ExperimentalResult.Ok(
      DeadTimeResult(
        tier = ExperimentalModelTier.DETECTOR_DEAD_TIME,
        modelName = "Non-paralyzable (extending = false)",
        observedRatePerS = observedRatePerS,
        trueRatePerS = nTrue,
        deadTimeS = deadTimeS,
        liveTimeFraction = live,
        countingLossFraction = mTau,
        scopeNote = "Exact stationary Poisson non-paralyzable model m = n / (1 + n τ)",
      ),
    )
  }

  /**
   * Paralyzable dead-time correction solving `m = n exp(-n τ)` via Newton–Raphson on either
   * the unsaturated lower branch (`n τ ∈ [0, 1)`, default) or upper paralyzed branch (`n τ > 1`).
   */
  fun correctParalyzableDeadTime(
    observedRatePerS: Double,
    deadTimeS: Double,
    upperParalyzedBranch: Boolean = false,
  ): ExperimentalResult<DeadTimeResult> {
    if (!observedRatePerS.isFinite() || observedRatePerS < 0.0 || !deadTimeS.isFinite() || deadTimeS < 0.0) {
      return errInvalid("observedRatePerS and deadTimeS must be finite and >= 0")
    }
    if (observedRatePerS == 0.0 || deadTimeS == 0.0) {
      return ExperimentalResult.Ok(
        DeadTimeResult(
          ExperimentalModelTier.DETECTOR_DEAD_TIME, "Paralyzable (extending = true)",
          observedRatePerS, observedRatePerS, deadTimeS, 1.0, 0.0,
          "Zero rate or zero dead time yields exact unit live fraction",
        ),
      )
    }
    val y = observedRatePerS * deadTimeS // target x * exp(-x)
    val yMax = exp(-1.0)
    if (y > yMax + 1e-12) {
      return errDomain("Observed m·τ = $y exceeds paralyzable maximum 1/e ≈ $yMax")
    }
    val yClamped = minOf(y, yMax)
    var x = if (yClamped >= yMax - 1e-12) 1.0 else if (upperParalyzedBranch) maxOf(1.5, -ln(yClamped) + 1.0) else yClamped
    repeat(80) {
      val f = x * exp(-x) - yClamped
      val df = (1.0 - x) * exp(-x)
      if (abs(f) < 1e-13 * maxOf(1.0, yClamped)) {
        val nTrue = x / deadTimeS
        val live = exp(-x)
        return ExperimentalResult.Ok(
          DeadTimeResult(
            tier = ExperimentalModelTier.DETECTOR_DEAD_TIME,
            modelName = if (upperParalyzedBranch) "Paralyzable (upper paralyzed branch)" else "Paralyzable (lower unsaturated branch)",
            observedRatePerS = observedRatePerS,
            trueRatePerS = nTrue,
            deadTimeS = deadTimeS,
            liveTimeFraction = live,
            countingLossFraction = 1.0 - live,
            scopeNote = "Stationary Poisson paralyzable model m = n exp(-n τ); Newton–Raphson branch inversion",
          ),
        )
      }
      if (abs(df) < 1e-15) return errNum("Zero derivative near paralyzable turnover m·τ = 1/e")
      val next = x - f / df
      x = if (upperParalyzedBranch) maxOf(1.0 + 1e-9, next) else next.coerceIn(0.0, 1.0 - 1e-12)
    }
    return errNum("Paralyzable dead-time Newton–Raphson did not converge")
  }

  /**
   * Computes circular on-axis geometric acceptance, absolute efficiency, optional Poisson pile-up
   * probability, energy resolution (`FWHM/E0` and Fano limit), and optional EF-15 counting stats.
   */
  fun detectorResponse(
    sourceToDetectorM: Double,
    detectorRadiusM: Double,
    intrinsicEfficiency: Double,
    trueRatePerS: Double? = null,
    shapingTimeS: Double? = null,
    energyEv: Double? = null,
    fwhmEv: Double? = null,
    fanoFactor: Double? = null,
    pairCreationEnergyEv: Double? = null,
    grossCounts: Double? = null,
    liveTimeS: Double? = null,
    backgroundCounts: Double = 0.0,
  ): ExperimentalResult<DetectorResponseResult> {
    if (!sourceToDetectorM.isFinite() || sourceToDetectorM <= 0.0 ||
      !detectorRadiusM.isFinite() || detectorRadiusM < 0.0 ||
      !intrinsicEfficiency.isFinite() || intrinsicEfficiency !in 0.0..1.0
    ) {
      return errInvalid("Require distance > 0, radius >= 0, and intrinsicEfficiency in [0, 1]")
    }
    val gAcc = 0.5 * (1.0 - sourceToDetectorM / sqrt(sourceToDetectorM * sourceToDetectorM + detectorRadiusM * detectorRadiusM))
    val epsAbs = gAcc * intrinsicEfficiency
    val pileUp = if (trueRatePerS != null && shapingTimeS != null) {
      if (!trueRatePerS.isFinite() || trueRatePerS < 0.0 || !shapingTimeS.isFinite() || shapingTimeS < 0.0) {
        return errInvalid("trueRatePerS and shapingTimeS must be finite and >= 0")
      }
      1.0 - exp(-trueRatePerS * shapingTimeS)
    } else null
    val resFrac = if (energyEv != null && fwhmEv != null) {
      if (!energyEv.isFinite() || energyEv <= 0.0 || !fwhmEv.isFinite() || fwhmEv < 0.0) {
        return errInvalid("energyEv must be > 0 and fwhmEv >= 0")
      }
      fwhmEv / energyEv
    } else null
    val fanoFwhm = if (energyEv != null && fanoFactor != null && pairCreationEnergyEv != null) {
      if (energyEv <= 0.0 || fanoFactor < 0.0 || pairCreationEnergyEv <= 0.0) {
        return errInvalid("Require energyEv > 0, fanoFactor >= 0, pairCreationEnergyEv > 0")
      }
      FWHM_FACTOR * sqrt(fanoFactor * pairCreationEnergyEv * energyEv)
    } else null
    val stats = if (grossCounts != null && liveTimeS != null) {
      when (
        val r = NuclearPhysicsEngine.countingStatistics(
          grossCounts = grossCounts,
          liveTimeS = liveTimeS,
          backgroundCounts = backgroundCounts,
          backgroundLiveTimeS = liveTimeS,
          detectorEfficiency = epsAbs,
        )
      ) {
        is NuclearResult.Ok -> r.value
        is NuclearResult.Err -> return errInvalid("Counting stats delegation failed: ${r.failure.message}")
      }
    } else null
    return ExperimentalResult.Ok(
      DetectorResponseResult(
        tier = ExperimentalModelTier.DETECTOR_DEAD_TIME,
        geometricAcceptance = gAcc,
        absoluteEfficiency = epsAbs,
        pileUpProbability = pileUp,
        energyResolutionFraction = resFrac,
        fanoLimitedFwhmEv = fanoFwhm,
        countingStats = stats,
        scopeNote = "Point-source on-axis circular acceptance, Poisson pile-up, Fano limit, and EF-15 counting stats",
      ),
    )
  }

  private fun errInvalid(msg: String): ExperimentalResult.Err = ExperimentalResult.Err(ExperimentalFailure.InvalidInput(msg))
  private fun errDomain(msg: String): ExperimentalResult.Err = ExperimentalResult.Err(ExperimentalFailure.OutOfValidityDomain(msg))
  private fun errNum(msg: String): ExperimentalResult.Err = ExperimentalResult.Err(ExperimentalFailure.NumericalFailure(msg))
}
