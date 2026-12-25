package com.example.physics.acoustics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

class AcousticRelaxationAnalysisTest {

  private fun assertThrowsIllegalArgument(block: () -> Unit) {
    var threw = false
    try {
      block()
    } catch (_: IllegalArgumentException) {
      threw = true
    }
    assertTrue("Expected IllegalArgumentException", threw)
  }

  /**
   * Independent naive complex reference evaluator directly implementing the defining equations:
   *   K*(ω) = K₀ [ 1 + Σᵢ Δᵢ (jωτᵢ) / (1 + jωτᵢ) ]
   *   Z*(ω) = √(ρ K*(ω)),  k*(ω) = ω √(ρ / K*(ω))
   * using polar square roots for cross-checking [AcousticRelaxationAnalysis].
   */
  private fun referenceEvaluatePolar(
    rho: Double,
    c0: Double,
    mechanisms: List<AcousticRelaxationMechanism>,
    frequencyHz: Double,
  ): Pair<ComplexNumber, Pair<ComplexNumber, ComplexNumber>> {
    val omega = 2.0 * PI * frequencyHz
    val k0 = rho * c0 * c0
    var sum = ComplexNumber.ZERO
    for (m in mechanisms) {
      val jwt = ComplexNumber(0.0, omega * m.relaxationTimeSeconds)
      val term = (jwt / (ComplexNumber.ONE + jwt)) * m.strength
      sum += term
    }
    val kStar = (ComplexNumber.ONE + sum) * k0
    val rhoK = kStar * rho
    val zStar = ComplexNumber.fromPolar(sqrt(rhoK.magnitude), 0.5 * rhoK.phaseRad)
    val rhoOverK = ComplexNumber(rho, 0.0) / kStar
    val kWave = ComplexNumber.fromPolar(omega * sqrt(rhoOverK.magnitude), 0.5 * rhoOverK.phaseRad)
    return kStar to (zStar to kWave)
  }

  private fun assertRelClose(expected: Double, actual: Double, relTol: Double, msg: String = "") {
    val scale = maxOf(1.0, abs(expected))
    val err = abs(actual - expected) / scale
    assertTrue("$msg expected=$expected actual=$actual relErr=$err (tol=$relTol)", err <= relTol)
  }

  @Test
  fun test01_zeroRelaxationStrengthReproducesLosslessPropagation() {
    val rho = 1.225
    val c0 = 343.0
    val k0 = rho * c0 * c0
    val z0 = rho * c0

    val losslessSingle = AcousticRelaxationMaterial.lossless(rho, c0, referenceRelaxationTimeSeconds = 1e-3)
    val losslessMulti = AcousticRelaxationMaterial(
      densityKgPerM3 = rho,
      relaxedSoundSpeedMPerS = c0,
      mechanisms = listOf(
        AcousticRelaxationMechanism(0.0, 1e-6),
        AcousticRelaxationMechanism(0.0, 1e-3),
        AcousticRelaxationMechanism(0.0, 1.0),
      ),
    )

    assertTrue(losslessSingle.isLossless)
    assertTrue(losslessMulti.isLossless)
    assertEquals(c0, losslessSingle.unrelaxedSoundSpeedMPerS, 0.0)
    assertEquals(k0, losslessSingle.unrelaxedBulkModulusPa, 0.0)
    assertEquals(z0, losslessSingle.unrelaxedCharacteristicImpedance, 0.0)

    for (mat in listOf(losslessSingle, losslessMulti)) {
      for (f in listOf(0.0, 1.0, 100.0, 1000.0, 1e5, 1e8)) {
        val s = AcousticRelaxationAnalysis.evaluate(mat, f)
        val omega = 2.0 * PI * f
        assertEquals(1.0, s.normalizedModulus.real, 0.0)
        assertEquals(0.0, s.normalizedModulus.imag, 0.0)
        assertEquals(k0, s.bulkModulus.real, 0.0)
        assertEquals(0.0, s.bulkModulus.imag, 0.0)
        assertEquals(z0, s.characteristicImpedance.real, 0.0)
        assertEquals(0.0, s.characteristicImpedance.imag, 0.0)
        assertEquals(omega / c0, s.wavenumber.real, 0.0)
        assertEquals(0.0, s.wavenumber.imag, 0.0)
        assertEquals(0.0, s.attenuationNpPerM, 0.0)
        assertRelClose(c0, s.phaseVelocityMPerS, 1e-15, "Lossless c_p at f=$f")
      }
    }
  }

  @Test
  fun test02_singleRelaxationProducesAttenuationDispersionAndPeakLoss() {
    val rho = 1.2
    val c0 = 340.0
    val delta = 0.25
    val tau = 1.0e-3
    val fPeak = 1.0 / (2.0 * PI * tau) // ωτ = 1
    val mat = AcousticRelaxationMaterial.singleRelaxation(rho, c0, delta, tau, "Single")

    assertFalse(mat.isLossless)

    val sPeak = AcousticRelaxationAnalysis.evaluate(mat, fPeak)
    val (refK, refZK) = referenceEvaluatePolar(rho, c0, mat.mechanisms, fPeak)
    val (refZ, refKWave) = refZK

    // Exact value at ωτ = 1: m = (1 + Δ/2) + j (Δ/2).
    assertEquals(1.0 + 0.5 * delta, sPeak.normalizedModulus.real, 1e-14)
    assertEquals(0.5 * delta, sPeak.normalizedModulus.imag, 1e-14)
    assertRelClose(refK.real, sPeak.bulkModulus.real, 1e-14)
    assertRelClose(refK.imag, sPeak.bulkModulus.imag, 1e-14)
    assertRelClose(refZ.real, sPeak.characteristicImpedance.real, 1e-14)
    assertRelClose(refZ.imag, sPeak.characteristicImpedance.imag, 1e-14)
    assertRelClose(refKWave.real, sPeak.wavenumber.real, 1e-14)
    assertRelClose(refKWave.imag, sPeak.wavenumber.imag, 1e-14)

    // Im(K*) at peak strictly exceeds values below and above peak frequency.
    val sLow = AcousticRelaxationAnalysis.evaluate(mat, fPeak * 0.2)
    val sHigh = AcousticRelaxationAnalysis.evaluate(mat, fPeak * 5.0)
    assertTrue("Im(K*) must peak at ωτ = 1", sPeak.bulkModulus.imag > sLow.bulkModulus.imag)
    assertTrue("Im(K*) must peak at ωτ = 1", sPeak.bulkModulus.imag > sHigh.bulkModulus.imag)

    // Attenuation is strictly positive and phase velocity rises strictly with frequency (normal dispersion).
    assertTrue(sLow.attenuationNpPerM > 0.0)
    assertTrue(sPeak.attenuationNpPerM > 0.0)
    assertTrue(sHigh.attenuationNpPerM > 0.0)
    assertTrue(sLow.phaseVelocityMPerS > c0)
    assertTrue(sPeak.phaseVelocityMPerS > sLow.phaseVelocityMPerS)
    assertTrue(sHigh.phaseVelocityMPerS > sPeak.phaseVelocityMPerS)
    assertTrue(sHigh.phaseVelocityMPerS < mat.unrelaxedSoundSpeedMPerS)
  }

  @Test
  fun test03_multipleRelaxationMechanismsCombineCorrectly() {
    val rho = 1000.0
    val c0 = 1500.0
    val mechs = listOf(
      AcousticRelaxationMechanism(0.08, 1.0e-2), // peak ~ 15.9 Hz
      AcousticRelaxationMechanism(0.15, 1.0e-4), // peak ~ 1.59 kHz
      AcousticRelaxationMechanism(0.22, 1.0e-6), // peak ~ 159 kHz
    )
    val mat = AcousticRelaxationMaterial(rho, c0, mechs, "MultiRelax")

    // Exact linear superposition in m(ω) = 1 + Σ Δᵢ jωτᵢ / (1 + jωτᵢ).
    for (f in listOf(5.0, 16.0, 180.0, 1590.0, 15_000.0, 159_000.0, 2_000_000.0)) {
      val s = AcousticRelaxationAnalysis.evaluate(mat, f)
      val (refK, refZK) = referenceEvaluatePolar(rho, c0, mechs, f)
      val (refZ, refKWave) = refZK
      assertRelClose(refK.real, s.bulkModulus.real, 1e-13, "K* Re at f=$f")
      assertRelClose(refK.imag, s.bulkModulus.imag, 1e-13, "K* Im at f=$f")
      assertRelClose(refZ.real, s.characteristicImpedance.real, 1e-13, "Z* Re at f=$f")
      assertRelClose(refZ.imag, s.characteristicImpedance.imag, 1e-13, "Z* Im at f=$f")
      assertRelClose(refKWave.real, s.wavenumber.real, 1e-13, "k* Re at f=$f")
      assertRelClose(refKWave.imag, s.wavenumber.imag, 1e-13, "k* Im at f=$f")
    }

    // Between separated relaxation frequencies, c_p approaches intermediate unrelaxed plateaus.
    val cPlateau1 = c0 * sqrt(1.0 + 0.08)
    val cPlateau2 = c0 * sqrt(1.0 + 0.08 + 0.15)
    val cPlateau3 = c0 * sqrt(1.0 + 0.08 + 0.15 + 0.22)
    assertRelClose(cPlateau1, AcousticRelaxationAnalysis.evaluate(mat, 160.0).phaseVelocityMPerS, 5e-3)
    assertRelClose(cPlateau2, AcousticRelaxationAnalysis.evaluate(mat, 16_000.0).phaseVelocityMPerS, 5e-3)
    assertRelClose(cPlateau3, AcousticRelaxationAnalysis.evaluate(mat, 2_000_000.0).phaseVelocityMPerS, 5e-3)

    // Verify 3 distinct loss peaks in Im(K*) at each mechanism's transition frequency.
    val lossAtP1 = AcousticRelaxationAnalysis.evaluate(mat, mechs[0].characteristicFrequencyHz).bulkModulus.imag
    val lossDip12 = AcousticRelaxationAnalysis.evaluate(mat, 160.0).bulkModulus.imag
    val lossAtP2 = AcousticRelaxationAnalysis.evaluate(mat, mechs[1].characteristicFrequencyHz).bulkModulus.imag
    val lossDip23 = AcousticRelaxationAnalysis.evaluate(mat, 16_000.0).bulkModulus.imag
    val lossAtP3 = AcousticRelaxationAnalysis.evaluate(mat, mechs[2].characteristicFrequencyHz).bulkModulus.imag
    assertTrue(lossAtP1 > lossDip12 && lossAtP2 > lossDip12)
    assertTrue(lossAtP2 > lossDip23 && lossAtP3 > lossDip23)
  }

  @Test
  fun test04_passiveMaterialsNeverProduceNegativeAttenuationAndRespectBranchCuts() {
    val mat = AcousticRelaxationMaterial(
      densityKgPerM3 = 1.2,
      relaxedSoundSpeedMPerS = 340.0,
      mechanisms = listOf(
        AcousticRelaxationMechanism(0.05, 1e-1),
        AcousticRelaxationMechanism(0.8, 1e-4),
        AcousticRelaxationMechanism(2.5, 1e-7),
      ),
    )
    val sweep = AcousticRelaxationAnalysis.sweep(
      material = mat,
      sweepParameters = AcousticFrequencySweepParameters(1e-6, 1e12, 401, AcousticFrequencySpacing.LOGARITHMIC),
    )
    var prevCp = mat.relaxedSoundSpeedMPerS
    for (s in sweep.samples) {
      assertTrue("Re(Z*) > 0 required at f=${s.frequencyHz}", s.characteristicImpedance.real > 0.0)
      assertTrue("Im(Z*) >= 0 required at f=${s.frequencyHz}", s.characteristicImpedance.imag >= 0.0)
      assertTrue("Re(k*) > 0 required at f=${s.frequencyHz}", s.wavenumber.real > 0.0)
      assertTrue("Im(k*) <= 0 required at f=${s.frequencyHz}", s.wavenumber.imag <= 0.0)
      assertTrue("α >= 0 required at f=${s.frequencyHz}", s.attenuationNpPerM >= 0.0)
      assertEquals(-s.wavenumber.imag, s.attenuationNpPerM, 0.0)

      // Forward-propagating wave e^{-j k* x} must decay strictly (or stay unit) for x > 0.
      val distance = 1.0
      val forwardAmp = exp(s.wavenumber.imag * distance)
      assertTrue("Forward wave must not grow: amp=$forwardAmp at f=${s.frequencyHz}", forwardAmp <= 1.0)

      // Causal sum of passive Debye terms always exhibits non-decreasing phase velocity.
      assertTrue(
        "Expected monotonic dispersion at f=${s.frequencyHz}: c_p=${s.phaseVelocityMPerS} < prev=$prevCp",
        s.phaseVelocityMPerS >= prevCp - 1e-12 * prevCp,
      )
      prevCp = s.phaseVelocityMPerS
    }
  }

  @Test
  fun test05_lowFrequencyLimitAndQuadraticAttenuationLaw() {
    val rho = 1.2
    val c0 = 340.0
    val mechs = listOf(
      AcousticRelaxationMechanism(0.2, 2.0e-3),
      AcousticRelaxationMechanism(0.35, 5.0e-4),
    )
    val mat = AcousticRelaxationMaterial(rho, c0, mechs)

    // Exact DC limit f = 0 Hz.
    val s0 = AcousticRelaxationAnalysis.evaluate(mat, 0.0)
    assertEquals(0.0, s0.angularFrequencyRadS, 0.0)
    assertEquals(mat.relaxedBulkModulusPa, s0.bulkModulus.real, 0.0)
    assertEquals(0.0, s0.bulkModulus.imag, 0.0)
    assertEquals(mat.relaxedCharacteristicImpedance, s0.characteristicImpedance.real, 0.0)
    assertEquals(0.0, s0.characteristicImpedance.imag, 0.0)
    assertEquals(0.0, s0.wavenumber.real, 0.0)
    assertEquals(0.0, s0.wavenumber.imag, 0.0)
    assertEquals(0.0, s0.attenuationNpPerM, 0.0)
    assertEquals(c0, s0.phaseVelocityMPerS, 0.0)

    // Low-frequency limit ωτ_i << 1: c_p -> c0, α(ω) -> (ω² / (2 c0)) Σ Δᵢ τᵢ.
    val fLow = 1.0e-3 // max ωτ ≈ 1.26e-5
    val omegaLow = 2.0 * PI * fLow
    val sumDeltaTau = mechs.sumOf { it.strength * it.relaxationTimeSeconds }
    val expectedLowAlpha = (omegaLow * omegaLow / (2.0 * c0)) * sumDeltaTau
    val sLow = AcousticRelaxationAnalysis.evaluate(mat, fLow)

    assertRelClose(c0, sLow.phaseVelocityMPerS, 1e-9, "Low-freq c_p -> c0")
    assertRelClose(mat.relaxedCharacteristicImpedance, sLow.characteristicImpedance.real, 1e-9)
    assertRelClose(expectedLowAlpha, sLow.attenuationNpPerM, 1e-8, "Low-freq quadratic α(ω)")

    // Doubling frequency in the low-frequency regime quadruples α (within small higher-order error).
    val sLow2 = AcousticRelaxationAnalysis.evaluate(mat, 2.0 * fLow)
    assertRelClose(4.0, sLow2.attenuationNpPerM / sLow.attenuationNpPerM, 1e-7)
  }

  @Test
  fun test06_highFrequencyLimitAndAttenuationAsymptote() {
    val rho = 1.2
    val c0 = 340.0
    val mechs = listOf(
      AcousticRelaxationMechanism(0.2, 2.0e-3),
      AcousticRelaxationMechanism(0.6, 5.0e-4),
    )
    val mat = AcousticRelaxationMaterial(rho, c0, mechs)
    val sumDelta = 0.8
    val expectedCInf = c0 * sqrt(1.0 + sumDelta)
    val expectedZInf = rho * expectedCInf
    val expectedKInf = mat.relaxedBulkModulusPa * (1.0 + sumDelta)
    val sumDeltaOverTau = mechs.sumOf { it.strength / it.relaxationTimeSeconds }
    val expectedAlphaInf = sumDeltaOverTau / (2.0 * expectedCInf * (1.0 + sumDelta))

    val fHigh = 1.0e8 // min ωτ ≈ 3.14e5
    val sHigh = AcousticRelaxationAnalysis.evaluate(mat, fHigh)

    assertRelClose(expectedCInf, mat.unrelaxedSoundSpeedMPerS, 1e-15)
    assertRelClose(expectedCInf, sHigh.phaseVelocityMPerS, 1e-9, "High-freq c_p -> c_∞")
    assertRelClose(expectedZInf, sHigh.characteristicImpedance.real, 1e-9, "High-freq Z* -> Z_∞")
    assertRelClose(expectedKInf, sHigh.bulkModulus.real, 1e-9, "High-freq K* -> K_∞")
    assertRelClose(expectedAlphaInf, sHigh.attenuationNpPerM, 1e-8, "High-freq α -> α_∞")
  }

  @Test
  fun test07_definingComplexEquationsSatisfied() {
    val rho = 2.5
    val c0 = 420.0
    val mat = AcousticRelaxationMaterial(
      densityKgPerM3 = rho,
      relaxedSoundSpeedMPerS = c0,
      mechanisms = listOf(
        AcousticRelaxationMechanism(0.3, 4e-4),
        AcousticRelaxationMechanism(1.2, 1.5e-5),
      ),
    )

    for (f in listOf(20.0, 400.0, 3500.0, 25_000.0, 500_000.0)) {
      val s = AcousticRelaxationAnalysis.evaluate(mat, f)
      val omega = 2.0 * PI * f
      val kStar = s.bulkModulus
      val zStar = s.characteristicImpedance
      val kWave = s.wavenumber

      // (Z*)² = ρ K*
      val zSq = zStar * zStar
      val rhoK = kStar * rho
      assertRelClose(rhoK.real, zSq.real, 1e-13, "Z*² Re at f=$f")
      assertRelClose(rhoK.imag, zSq.imag, 1e-13, "Z*² Im at f=$f")

      // (k*)² = ω² ρ / K*
      val kSq = kWave * kWave
      val rhsKSq = ComplexNumber(omega * omega * rho, 0.0) / kStar
      assertRelClose(rhsKSq.real, kSq.real, 1e-13, "k*² Re at f=$f")
      assertRelClose(rhsKSq.imag, kSq.imag, 1e-13, "k*² Im at f=$f")

      // Z* · k* = ω ρ
      val zTimesK = zStar * kWave
      assertRelClose(omega * rho, zTimesK.real, 1e-13, "Z*k* Re at f=$f")
      assertTrue("Z*k* Im should vanish at f=$f, got ${zTimesK.imag}", abs(zTimesK.imag) <= 1e-13 * omega * rho)

      // Z* / k* = K* / ω
      val zOverK = zStar / kWave
      val kOverOmega = kStar * (1.0 / omega)
      assertRelClose(kOverOmega.real, zOverK.real, 1e-13, "Z*/k* Re at f=$f")
      assertRelClose(kOverOmega.imag, zOverK.imag, 1e-13, "Z*/k* Im at f=$f")

      // c_p = ω / Re(k*) and α = -Im(k*)
      assertRelClose(omega / kWave.real, s.phaseVelocityMPerS, 1e-15)
      assertEquals(-kWave.imag, s.attenuationNpPerM, 0.0)
    }
  }

  @Test
  fun test08_bothRelaxationRegimesSmallAndLargeOmegaTau() {
    val rho = 1.2
    val c0 = 340.0
    val delta = 0.5
    val tau = 1.0e-3
    val mat = AcousticRelaxationMaterial.singleRelaxation(rho, c0, delta, tau)

    // ωτ << 1 regime: Re(m) - 1 ≈ Δ (ωτ)², Im(m) ≈ Δ (ωτ).
    for (wt in listOf(1e-6, 1e-3)) {
      val f = wt / (2.0 * PI * tau)
      val s = AcousticRelaxationAnalysis.evaluate(mat, f)
      val expectedRe = 1.0 + delta * (wt * wt) / (1.0 + wt * wt)
      val expectedIm = delta * wt / (1.0 + wt * wt)
      assertRelClose(expectedRe, s.normalizedModulus.real, 1e-14)
      assertRelClose(expectedIm, s.normalizedModulus.imag, 1e-13, "Small ωτ=$wt Im(m)")
      assertTrue("Attenuation must stay strictly positive for ωτ=$wt", s.attenuationNpPerM > 0.0)
      assertTrue("Im(Z*) must stay strictly positive for ωτ=$wt", s.characteristicImpedance.imag > 0.0)
    }

    // ωτ >> 1 regime: Re(m) ≈ 1 + Δ, Im(m) ≈ Δ / (ωτ).
    for (wt in listOf(1e3, 1e6)) {
      val f = wt / (2.0 * PI * tau)
      val s = AcousticRelaxationAnalysis.evaluate(mat, f)
      val expectedRe = 1.0 + delta * (wt * wt) / (1.0 + wt * wt)
      val expectedIm = delta * wt / (1.0 + wt * wt)
      assertRelClose(expectedRe, s.normalizedModulus.real, 1e-14)
      assertRelClose(expectedIm, s.normalizedModulus.imag, 1e-13, "Large ωτ=$wt Im(m)")
      assertTrue("Attenuation must stay strictly positive for ωτ=$wt", s.attenuationNpPerM > 0.0)
      assertTrue("c_p must remain below c_∞ for ωτ=$wt", s.phaseVelocityMPerS < mat.unrelaxedSoundSpeedMPerS)
    }
  }

  @Test
  fun test09_extremeButValidParameterCombinations() {
    val rho = 1.2
    val c0 = 340.0

    // 1. Huge ωτ where (ωτ)² overflows Double (1e160)² = +Inf, yet x itself is finite.
    val matLargeTau = AcousticRelaxationMaterial.singleRelaxation(rho, c0, 0.5, 1.0e80)
    val sLargeX = AcousticRelaxationAnalysis.evaluate(matLargeTau, 1.0e80)
    assertTrue(sLargeX.bulkModulus.isFinite() && sLargeX.characteristicImpedance.isFinite() && sLargeX.wavenumber.isFinite())
    assertRelClose(matLargeTau.unrelaxedSoundSpeedMPerS, sLargeX.phaseVelocityMPerS, 1e-14)
    assertTrue(sLargeX.attenuationNpPerM >= 0.0)

    // 2. Overflowing product ωτ > Double.MAX_VALUE: must take exact asymptotic branch without NaN/Inf.
    val matHugeTau = AcousticRelaxationMaterial.singleRelaxation(rho, c0, 1.0, 1.0e200)
    val sOverflowWt = AcousticRelaxationAnalysis.evaluate(matHugeTau, 1.0e200)
    assertTrue(sOverflowWt.bulkModulus.isFinite())
    assertTrue(sOverflowWt.characteristicImpedance.isFinite())
    assertTrue(sOverflowWt.wavenumber.isFinite())
    assertEquals(1.0 + 1.0, sOverflowWt.normalizedModulus.real, 0.0)
    assertEquals(0.0, sOverflowWt.normalizedModulus.imag, 0.0)
    assertRelClose(c0 * sqrt(2.0), sOverflowWt.phaseVelocityMPerS, 1e-14)
    assertEquals(0.0, sOverflowWt.attenuationNpPerM, 0.0)

    // 3. Extremely short relaxation time τ = 1e-18 s at ultrasonic frequency f = 1e6 Hz.
    val matFast = AcousticRelaxationMaterial.singleRelaxation(rho, c0, 0.4, 1.0e-18)
    val sFast = AcousticRelaxationAnalysis.evaluate(matFast, 1.0e6)
    assertTrue(sFast.bulkModulus.isFinite() && sFast.characteristicImpedance.isFinite() && sFast.wavenumber.isFinite())
    assertRelClose(c0, sFast.phaseVelocityMPerS, 1e-14)
    assertTrue(sFast.attenuationNpPerM > 0.0)

    // 4. Tiny non-zero relaxation strength Δ = 1e-12 retains cancellation-free Im(K*) and α.
    val matWeak = AcousticRelaxationMaterial.singleRelaxation(rho, c0, 1.0e-12, 1.0e-3)
    val fWeakPeak = 1.0 / (2.0 * PI * 1.0e-3)
    val sWeak = AcousticRelaxationAnalysis.evaluate(matWeak, fWeakPeak)
    assertRelClose(0.5e-12, sWeak.normalizedModulus.imag, 1e-12)
    assertTrue(sWeak.attenuationNpPerM > 0.0)
    val expectedWeakAlpha = (2.0 * PI * fWeakPeak / c0) * (0.25e-12)
    assertRelClose(expectedWeakAlpha, sWeak.attenuationNpPerM, 1e-11)

    // 5. Large relaxation strength Δ = 1e6 and extreme valid density/sound speed.
    val matExtreme = AcousticRelaxationMaterial.singleRelaxation(1.0e-4, 1.0e5, 1.0e6, 1.0e-4)
    val sExt = AcousticRelaxationAnalysis.evaluate(matExtreme, 1.0e6)
    assertTrue(sExt.bulkModulus.isFinite() && sExt.characteristicImpedance.isFinite() && sExt.wavenumber.isFinite())
    assertTrue(sExt.characteristicImpedance.real > 0.0 && sExt.characteristicImpedance.imag >= 0.0)
    assertTrue(sExt.wavenumber.real > 0.0 && sExt.wavenumber.imag <= 0.0)
    assertTrue(sExt.attenuationNpPerM > 0.0)
    assertTrue(sExt.phaseVelocityMPerS > 1.0e5 && sExt.phaseVelocityMPerS < matExtreme.unrelaxedSoundSpeedMPerS)

    // 6. Product ωτ underflows below smallest subnormal -> exact relaxed limit.
    val matUltraSlow = AcousticRelaxationMaterial.singleRelaxation(rho, c0, 0.5, 1.0e-200)
    val sUnderflow = AcousticRelaxationAnalysis.evaluate(matUltraSlow, 1.0e-200)
    assertTrue(sUnderflow.bulkModulus.isFinite() && sUnderflow.characteristicImpedance.isFinite() && sUnderflow.wavenumber.isFinite())
    assertEquals(1.0, sUnderflow.normalizedModulus.real, 0.0)
    assertEquals(0.0, sUnderflow.normalizedModulus.imag, 0.0)
    assertRelClose(c0, sUnderflow.phaseVelocityMPerS, 1e-14)
    assertEquals(0.0, sUnderflow.attenuationNpPerM, 0.0)

    // 7. Confirm cos/sin phase consistency for forward wave e^{-jk*x} using finite sample.
    val phase = -sExt.wavenumber.real * 0.01
    val mag = exp(sExt.wavenumber.imag * 0.01)
    assertTrue(hypot(mag * cos(phase), mag * sin(phase)) < 1.0)
  }

  @Test
  fun test10_invalidInputsAndNonRepresentableResultsRejectedAtomically() {
    // Invalid mechanisms.
    for (badDelta in listOf(Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, -1e-9)) {
      assertThrowsIllegalArgument { AcousticRelaxationMechanism(badDelta, 1e-3) }
    }
    for (badTau in listOf(Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, 0.0, -1e-3)) {
      assertThrowsIllegalArgument { AcousticRelaxationMechanism(0.1, badTau) }
    }

    val validMech = listOf(AcousticRelaxationMechanism(0.1, 1e-3))
    // Invalid density and relaxed sound speed.
    for (badRho in listOf(Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, 0.0, -1.2)) {
      assertThrowsIllegalArgument { AcousticRelaxationMaterial(badRho, 340.0, validMech) }
    }
    for (badC0 in listOf(Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, 0.0, -340.0)) {
      assertThrowsIllegalArgument { AcousticRelaxationMaterial(1.2, badC0, validMech) }
    }

    // Empty mechanism list rejected (requires one or more).
    assertThrowsIllegalArgument { AcousticRelaxationMaterial(1.2, 340.0, emptyList()) }

    // Overflowing derived K0 / K_inf.
    assertThrowsIllegalArgument { AcousticRelaxationMaterial(1.0e200, 1.0e100, validMech) }
    assertThrowsIllegalArgument {
      AcousticRelaxationMaterial(
        1.0e200,
        1.0e50,
        listOf(AcousticRelaxationMechanism(1.0e10, 1.0)),
      )
    }

    val mat = AcousticRelaxationMaterial(1.2, 340.0, validMech)
    val buffer = AcousticRelaxationResultBuffer()
    AcousticRelaxationAnalysis.evaluateInto(mat, 500.0, buffer)
    val saved = buffer.toSample()

    // Invalid frequencies must throw and leave buffer completely unmodified.
    for (badF in listOf(Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, -1.0, Double.MAX_VALUE)) {
      assertThrowsIllegalArgument { AcousticRelaxationAnalysis.evaluateInto(mat, badF, buffer) }
      assertEquals(saved, buffer.toSample())
    }

    // Non-representable underflow of Re(k*) at positive frequency must throw instead of silently returning 0 or NaN.
    val tinyFreq = 1.0e-322
    assertThrowsIllegalArgument { AcousticRelaxationAnalysis.evaluateInto(mat, tinyFreq, buffer) }
    assertEquals(saved, buffer.toSample())
  }

  @Test
  fun test11_repeatedEvaluationAndSweepAreDeterministicAndMatchBufferApi() {
    val mutableMechs = mutableListOf(
      AcousticRelaxationMechanism(0.12, 2e-3),
      AcousticRelaxationMechanism(0.28, 3e-5),
    )
    val mat = AcousticRelaxationMaterial(1.2, 340.0, mutableMechs, "DetTest")
    // Mutating caller list after construction must not affect material.
    mutableMechs.clear()
    assertEquals(2, mat.mechanismCount)

    val sweepParams = AcousticFrequencySweepParameters(10.0, 100_000.0, 61, AcousticFrequencySpacing.LOGARITHMIC)
    val sweep1 = AcousticRelaxationAnalysis.sweep(mat, sweepParams)
    val sweep2 = AcousticRelaxationAnalysis.sweep(mat, sweepParams)
    assertEquals(sweep1.samples, sweep2.samples)

    val reusedBuffer = AcousticRelaxationResultBuffer()
    for (sample in sweep1.samples) {
      AcousticRelaxationAnalysis.evaluateInto(mat, sample.frequencyHz, reusedBuffer)
      assertEquals(sample, reusedBuffer.toSample())
    }
  }

  @Test
  fun test12_stage6TAnd6UAcousticsUnchangedAndDistinctFromCausalDispersion() {
    // Stage 6T lossless slab remains constant-speed & energy-conserving.
    val duct = LayeredAcousticDuctParameters(
      lengthMeters = 1.5,
      crossSectionAreaM2 = 0.04,
      cellCount = 90,
      layers = listOf(
        AcousticLayer(30, 1.2, 340.0, "Air"),
        AcousticLayer(30, 3.6, 400.0, "Slab"),
        AcousticLayer(30, 1.2, 340.0, "AirOut"),
      ),
    )
    val s6t = AcousticInterfaceAnalysis.evaluateLayeredTransmission(duct, 500.0)
    val s6uLossless = AcousticAttenuationAnalysis.evaluate(
      duct,
      List(3) { AcousticAttenuationParameters.LOSSLESS },
      500.0,
    )
    assertEquals(s6t.energyReflection, s6uLossless.energyReflection, 1e-13)
    assertEquals(s6t.energyTransmission, s6uLossless.energyTransmission, 1e-13)
    assertEquals(0.0, s6uLossless.energyAbsorption, 1e-12)

    // Contrast: Stage 6W produces causal dispersion (varying c_p) coupled to attenuation.
    val causalMat = AcousticRelaxationMaterial.singleRelaxation(1.2, 340.0, 0.2, 1.0e-3)
    val low = AcousticRelaxationAnalysis.evaluate(causalMat, 10.0)
    val high = AcousticRelaxationAnalysis.evaluate(causalMat, 10_000.0)
    assertTrue("Stage 6W phase velocity must increase with frequency", high.phaseVelocityMPerS > low.phaseVelocityMPerS + 25.0)
    assertTrue("Stage 6W attenuation must be strictly positive", high.attenuationNpPerM > low.attenuationNpPerM)
  }
}
