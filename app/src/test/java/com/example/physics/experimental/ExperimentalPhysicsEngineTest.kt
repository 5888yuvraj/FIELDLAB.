package com.example.physics.experimental

import com.example.physics.foundations.PhysicalConstants
import com.example.physics.math.UncertainValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sqrt

class ExperimentalPhysicsEngineTest {

  @Test
  fun linearAndPolynomialCalibrationRecoveryAndUncertaintyPropagation() {
    val x = doubleArrayOf(0.0, 1.0, 2.0, 3.0, 4.0, 5.0)
    // Exact line y = 2.5 + 1.8 x
    val yLin = DoubleArray(x.size) { i -> 2.5 + 1.8 * x[i] }
    val sig = DoubleArray(x.size) { 0.1 }
    val linCal = ExperimentalPhysicsEngine.fitLinearCalibration(x, yLin, sig).getOrThrow()
    assertEquals(2.5, linCal.fit.intercept, 1e-12)
    assertEquals(1.8, linCal.fit.slope, 1e-12)
    assertEquals(0.0, linCal.fit.chiSquared, 1e-12)
    assertEquals(1.0, linCal.fit.rSquared, 1e-12)
    assertTrue(linCal.copyNormalizedPulls().all { abs(it) < 1e-12 })

    // Exact quadratic y = 1.0 - 0.5 x + 0.25 x²
    val yQuad = DoubleArray(x.size) { i -> 1.0 - 0.5 * x[i] + 0.25 * x[i] * x[i] }
    val polyCal = ExperimentalPhysicsEngine.fitPolynomialCalibration(x, yQuad, sig, degree = 2).getOrThrow()
    val coeffs = polyCal.copyCoefficients()
    assertEquals(1.0, coeffs[0], 1e-10)
    assertEquals(-0.5, coeffs[1], 1e-10)
    assertEquals(0.25, coeffs[2], 1e-10)
    assertEquals(0.0, polyCal.chiSquared, 1e-10)
    val (yPred, yUnc) = polyCal.predict(2.5)
    assertEquals(1.0 - 0.5 * 2.5 + 0.25 * 6.25, yPred, 1e-10)
    assertTrue("Predicted uncertainty should be > 0, got $yUnc", yUnc > 0.0)

    // Measurement summary (random + systematic quadrature)
    val ms = ExperimentalPhysicsEngine.summarizeMeasurements(
      samples = doubleArrayOf(9.9, 10.0, 10.1, 10.0),
      systematicUncertainty = 0.05,
      coverageFactorK = 2.0,
      referenceValue = 10.0,
    ).getOrThrow()
    assertEquals(10.0, ms.mean, 1e-12)
    assertEquals(0.0, ms.biasFromReference!!, 1e-12)
    assertEquals(sqrt(ms.standardErrorOfMean * ms.standardErrorOfMean + 0.05 * 0.05), ms.combinedUncertainty, 1e-12)
    assertEquals(2.0 * ms.combinedUncertainty, ms.expandedUncertainty, 1e-12)

    // Uncertainty propagation delegation: f(a, b) = a * b
    val prop = ExperimentalPhysicsEngine.propagateUncertainty(
      f = { v -> v[0] * v[1] },
      inputs = listOf(UncertainValue(2.0, 0.2), UncertainValue(5.0, 0.5)),
    ).getOrThrow()
    assertEquals(10.0, prop.value, 1e-10)
    assertEquals(sqrt(2.0), prop.rssUncertainty, 1e-6)
  }

  @Test
  fun signalChainSnrAndAdcQuantizationDiagnostics() {
    val sc = ExperimentalPhysicsEngine.signalChainDiagnostics(
      signalRmsV = 1.0,
      noiseRmsV = 0.01,
      adcBits = 12,
      fullScaleRangeV = 4.096,
    ).getOrThrow()
    assertEquals(40.0, sc.snrDb, 1e-10)
    assertEquals(0.001, sc.quantizationStepLsbV!!, 1e-12)
    assertEquals(0.001 / sqrt(12.0), sc.quantizationNoiseRmsV!!, 1e-12)
  }

  @Test
  fun vacuumRegimesMeanFreePathConductanceAndCryogenicLimits() {
    // Atmospheric pressure (101325 Pa): 1 atm, 760 Torr, 1013.25 mbar, viscous flow, mfp ~ 65-70 nm
    val atm = ExperimentalPhysicsEngine.vacuumGasDiagnostics(PhysicalConstants.STANDARD_ATMOSPHERE_ATM).getOrThrow()
    assertEquals(1.0, atm.pressureAtm, 1e-9)
    assertEquals(760.0, atm.pressureTorr, 1e-6)
    assertEquals(1013.25, atm.pressureMbar, 1e-6)
    assertEquals(VacuumFlowRegime.VISCOUS, atm.flowRegime)
    assertTrue("Air MFP at 1 atm should be ~65-70 nm, got ${atm.meanFreePathM}", atm.meanFreePathM in 6.0e-8..7.5e-8)

    // Ultra-high vacuum (1e-6 Pa): free molecular flow, mfp ~ thousands of meters
    val uhv = ExperimentalPhysicsEngine.vacuumGasDiagnostics(1e-6, characteristicLengthM = 0.1).getOrThrow()
    assertEquals(VacuumFlowRegime.MOLECULAR, uhv.flowRegime)
    assertTrue(uhv.meanFreePathM > 100.0)

    // Pumping speed & series/parallel conductance
    assertEquals(0.05, ExperimentalPhysicsEngine.effectivePumpingSpeed(0.1, 0.1).getOrThrow(), 1e-12)
    assertEquals(0.05, ExperimentalPhysicsEngine.seriesConductance(doubleArrayOf(0.1, 0.1)).getOrThrow(), 1e-12)
    assertEquals(0.3, ExperimentalPhysicsEngine.parallelConductance(doubleArrayOf(0.1, 0.2)).getOrThrow(), 1e-12)

    val cAp = ExperimentalPhysicsEngine.molecularApertureConductance(1.0e-4, 293.15).getOrThrow()
    val cTube = ExperimentalPhysicsEngine.molecularLongTubeConductance(0.05, 1.0, 293.15).getOrThrow()
    assertTrue(cAp > 0.0 && cTube > 0.0)

    // Cryogenic Carnot limit: T_c = 4 K, T_h = 300 K → COP = 4 / 296 ≈ 0.01351
    val cryo = ExperimentalPhysicsEngine.cryogenicHeatLoad(
      tColdK = 4.0, tHotK = 300.0,
      thermalConductivityWmK = 0.5, conductionAreaM2 = 1e-4, conductionLengthM = 0.5,
      radiationAreaM2 = 0.1, emissivityHot = 0.05, emissivityCold = 0.05,
    ).getOrThrow()
    assertEquals(4.0 / 296.0, cryo.carnotCop, 1e-12)
    assertEquals(cryo.conductionLoadW + cryo.radiationLoadW, cryo.totalHeatLoadW, 1e-12)
    assertEquals(cryo.totalHeatLoadW * (296.0 / 4.0), cryo.minCompressorPowerW, 1e-10)
    // Pure conduction limit when radiationAreaM2 == 0
    val condOnly = ExperimentalPhysicsEngine.cryogenicHeatLoad(100.0, 200.0, 1.0, 1.0, 1.0, 0.0).getOrThrow()
    assertEquals(0.0, condOnly.radiationLoadW, 0.0)
    assertEquals(100.0, condOnly.conductionLoadW, 1e-12)
  }

  @Test
  fun deadTimeParalyzableNonParalyzableAndDetectorResponse() {
    val nTrue = 1.0e5
    val tau = 2.0e-6 // n τ = 0.2

    // Non-paralyzable: m = n / (1 + n τ)
    val mNonPar = nTrue / (1.0 + nTrue * tau)
    val npCorr = ExperimentalPhysicsEngine.correctNonParalyzableDeadTime(mNonPar, tau).getOrThrow()
    assertEquals(nTrue, npCorr.trueRatePerS, 1e-6)
    assertEquals(1.0 / 1.2, npCorr.liveTimeFraction, 1e-10)

    // Paralyzable lower branch: m = n exp(-n τ)
    val mParLow = nTrue * exp(-nTrue * tau)
    val pLow = ExperimentalPhysicsEngine.correctParalyzableDeadTime(mParLow, tau, upperParalyzedBranch = false).getOrThrow()
    assertEquals(nTrue, pLow.trueRatePerS, 1e-4)

    // Paralyzable upper branch: n_hi τ = 2.0
    val nHigh = 2.0 / tau
    val mParHigh = nHigh * exp(-2.0)
    val pHigh = ExperimentalPhysicsEngine.correctParalyzableDeadTime(mParHigh, tau, upperParalyzedBranch = true).getOrThrow()
    assertEquals(nHigh, pHigh.trueRatePerS, 1e-3)

    // Acceptance at d = 0 limit approaches 0.5; check finite distance, pile-up, Fano FWHM & EF-15 stats
    val det = ExperimentalPhysicsEngine.detectorResponse(
      sourceToDetectorM = 0.1,
      detectorRadiusM = 0.1,
      intrinsicEfficiency = 0.8,
      trueRatePerS = 1e4,
      shapingTimeS = 1e-6,
      energyEv = 662_000.0,
      fwhmEv = 1_500.0,
      fanoFactor = 0.115,
      pairCreationEnergyEv = 2.96, // HPGe
      grossCounts = 10_000.0,
      liveTimeS = 100.0,
    ).getOrThrow()
    assertEquals(0.5 * (1.0 - 1.0 / sqrt(2.0)), det.geometricAcceptance, 1e-12)
    assertEquals(det.geometricAcceptance * 0.8, det.absoluteEfficiency, 1e-12)
    assertEquals(1.0 - exp(-0.01), det.pileUpProbability!!, 1e-12)
    assertEquals(1_500.0 / 662_000.0, det.energyResolutionFraction!!, 1e-12)
    assertTrue("HPGe Fano FWHM at 662 keV ≈ 1.1 keV, got ${det.fanoLimitedFwhmEv}", det.fanoLimitedFwhmEv!! in 1000.0..1250.0)
    assertNotNull(det.countingStats)
    assertEquals(100.0, det.countingStats!!.netRatePerS, 1e-10)
  }

  @Test
  fun invalidParametersAndSaturationRejectedCleanly() {
    assertTrue(ExperimentalPhysicsEngine.summarizeMeasurements(doubleArrayOf(1.0)) is ExperimentalResult.Err)
    assertTrue(ExperimentalPhysicsEngine.fitLinearCalibration(doubleArrayOf(1.0, 2.0), doubleArrayOf(1.0, 2.0), doubleArrayOf(0.1, 0.1)) is ExperimentalResult.Err)
    assertTrue(ExperimentalPhysicsEngine.fitPolynomialCalibration(doubleArrayOf(1.0, 2.0), doubleArrayOf(1.0, 2.0), doubleArrayOf(0.1, 0.1), 2) is ExperimentalResult.Err)
    assertTrue(ExperimentalPhysicsEngine.signalChainDiagnostics(-1.0, 0.1) is ExperimentalResult.Err)
    assertTrue(ExperimentalPhysicsEngine.vacuumGasDiagnostics(0.0) is ExperimentalResult.Err)
    assertTrue(ExperimentalPhysicsEngine.molecularLongTubeConductance(0.1, 0.2, 300.0) is ExperimentalResult.Err) // L < 5 d
    assertTrue(ExperimentalPhysicsEngine.cryogenicHeatLoad(300.0, 200.0, 1.0, 1.0, 1.0) is ExperimentalResult.Err)
    // Saturated dead-time rejections
    assertTrue(ExperimentalPhysicsEngine.correctNonParalyzableDeadTime(1.0e6, 1.0e-6) is ExperimentalResult.Err)
    assertTrue(ExperimentalPhysicsEngine.correctParalyzableDeadTime(0.5e6, 1.0e-6) is ExperimentalResult.Err) // 0.5 > 1/e
    assertTrue(ExperimentalPhysicsEngine.detectorResponse(0.0, 0.1, 0.8) is ExperimentalResult.Err)
  }
}
