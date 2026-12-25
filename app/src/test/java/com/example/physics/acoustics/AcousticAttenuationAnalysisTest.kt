package com.example.physics.acoustics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.cosh
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sinh

class AcousticAttenuationAnalysisTest {

  private fun assertThrowsIllegalArgument(block: () -> Unit) {
    var threw = false
    try {
      block()
    } catch (_: IllegalArgumentException) {
      threw = true
    }
    assertTrue("Expected IllegalArgumentException", threw)
  }

  private fun complexExp(real: Double, imag: Double): ComplexNumber {
    val mag = exp(real)
    return ComplexNumber(mag * cos(imag), mag * sin(imag))
  }

  private fun complexCos(theta: Double, beta: Double): ComplexNumber =
    ComplexNumber(cos(theta) * cosh(beta), sin(theta) * sinh(beta))

  private fun complexSin(theta: Double, beta: Double): ComplexNumber =
    ComplexNumber(sin(theta) * cosh(beta), -cos(theta) * sinh(beta))

  private fun makeThreeLayerDuct(
    z0Density: Double = 1.2,
    z0Speed: Double = 340.0,
    z1Density: Double = 3.6,
    z1Speed: Double = 340.0,
    z2Density: Double = 2.4,
    z2Speed: Double = 340.0,
    middleLengthM: Double = 0.5,
  ): LayeredAcousticDuctParameters {
    val totalLength = 0.5 + middleLengthM + 0.5
    return LayeredAcousticDuctParameters(
      lengthMeters = totalLength,
      crossSectionAreaM2 = 0.04,
      cellCount = 120,
      layers = listOf(
        AcousticLayer(40, z0Density, z0Speed, "Left"),
        AcousticLayer(40, z1Density, z1Speed, "Middle"),
        AcousticLayer(40, z2Density, z2Speed, "Right"),
      ),
    )
  }

  private fun makeFourLayerDuct(): LayeredAcousticDuctParameters =
    LayeredAcousticDuctParameters(
      lengthMeters = 2.0,
      crossSectionAreaM2 = 0.04,
      cellCount = 160,
      layers = listOf(
        AcousticLayer(40, 1.2, 340.0, "Air"),
        AcousticLayer(40, 4.0, 420.0, "Foam"),
        AcousticLayer(40, 8.0, 600.0, "Panel"),
        AcousticLayer(40, 2.0, 340.0, "Backing"),
      ),
    )

  /**
   * Independent closed-form complex single-slab Airy/Fabry-Perot formula under e^{+j ω t},
   * forward wave e^{-j k x}, k_1 = ω/c_1 - j α_1:
   *   r01 = (Z1 - Z0)/(Z1 + Z0), r12 = (Z2 - Z1)/(Z2 + Z1)
   *   t01 = 2 Z1 / (Z0 + Z1), t12 = 2 Z2 / (Z1 + Z2)
   *   phase = e^{-j k_1 L} = e^{-α_1 L - j ω L / c_1}
   *   R_p = (r01 + r12 * phase^2) / (1 + r01 * r12 * phase^2)
   *   T_p = (t01 * t12 * phase) / (1 + r01 * r12 * phase^2)
   */
  private fun closedFormSingleSlab(
    z0: Double,
    z1: Double,
    z2: Double,
    c1: Double,
    length1: Double,
    alpha1: Double,
    frequencyHz: Double,
  ): Pair<ComplexNumber, ComplexNumber> {
    val r01 = (z1 - z0) / (z1 + z0)
    val r12 = (z2 - z1) / (z2 + z1)
    val t01 = (2.0 * z1) / (z0 + z1)
    val t12 = (2.0 * z2) / (z1 + z2)
    val theta = (2.0 * PI * frequencyHz * length1) / c1
    val beta = alpha1 * length1
    val phase = complexExp(-beta, -theta)
    val phase2 = phase * phase
    val denom = ComplexNumber.ONE + phase2 * (r01 * r12)
    val rp = (ComplexNumber(r01, 0.0) + phase2 * r12) / denom
    val tp = (phase * (t01 * t12)) / denom
    return rp to tp
  }

  /** Independent complex input-impedance recursion for verifying coherent R_p across N layers. */
  private fun complexImpedanceRecursionRp(
    params: LayeredAcousticDuctParameters,
    alphas: List<Double>,
    frequencyHz: Double,
    direction: AcousticIncidenceDirection,
  ): ComplexNumber {
    val omega = 2.0 * PI * frequencyHz
    val fromRight = direction == AcousticIncidenceDirection.FROM_RIGHT
    val layers = if (fromRight) params.layers.reversed() else params.layers
    val alphaList = if (fromRight) alphas.reversed() else alphas
    val indexMap = if (fromRight) (params.layers.size - 1 downTo 0).toList() else params.layers.indices.toList()

    var zLoad = ComplexNumber(layers.last().characteristicImpedance, 0.0)
    for (k in layers.size - 2 downTo 1) {
      val origIdx = indexMap[k]
      val zI = layers[k].characteristicImpedance
      val lengthI = params.layerLengthMeters(origIdx)
      val theta = (omega * lengthI) / layers[k].soundSpeedMPerS
      val beta = alphaList[k] * lengthI
      val c = complexCos(theta, beta)
      val s = complexSin(theta, beta)
      val j = ComplexNumber(0.0, 1.0)
      val num = zLoad * c + j * s * zI
      val den = c * zI + j * s * zLoad
      zLoad = (num / den) * zI
    }
    val z0 = ComplexNumber(layers.first().characteristicImpedance, 0.0)
    return (zLoad - z0) / (zLoad + z0)
  }

  @Test
  fun test01_zeroAttenuationReproducesStage6TLosslessResponse() {
    val threeLayer = makeThreeLayerDuct()
    val fourLayer = makeFourLayerDuct()
    val lossless3 = List(3) { AcousticAttenuationParameters.LOSSLESS }
    val lossless4 = List(4) { AcousticAttenuationParameters.LOSSLESS }

    for (f in listOf(0.0, 35.0, 170.0, 340.0, 750.0, 1600.0)) {
      val ref3 = AcousticInterfaceAnalysis.evaluateLayeredTransmission(threeLayer, f)
      val att3 = AcousticAttenuationAnalysis.evaluate(threeLayer, lossless3, f)
      assertEquals(ref3.reflectionCoefficient.real, att3.reflectionCoefficient.real, 1e-13)
      assertEquals(ref3.reflectionCoefficient.imag, att3.reflectionCoefficient.imag, 1e-13)
      assertEquals(ref3.transmissionCoefficient.real, att3.transmissionCoefficient.real, 1e-13)
      assertEquals(ref3.transmissionCoefficient.imag, att3.transmissionCoefficient.imag, 1e-13)
      assertEquals(ref3.energyReflection, att3.energyReflection, 1e-13)
      assertEquals(ref3.energyTransmission, att3.energyTransmission, 1e-13)
      assertEquals(0.0, att3.energyAbsorption, 1e-12)

      val ref4 = AcousticInterfaceAnalysis.evaluateLayeredTransmission(fourLayer, f)
      val att4 = AcousticAttenuationAnalysis.evaluate(fourLayer, lossless4, f)
      assertEquals(ref4.reflectionCoefficient.real, att4.reflectionCoefficient.real, 1e-13)
      assertEquals(ref4.reflectionCoefficient.imag, att4.reflectionCoefficient.imag, 1e-13)
      assertEquals(ref4.transmissionCoefficient.real, att4.transmissionCoefficient.real, 1e-13)
      assertEquals(ref4.transmissionCoefficient.imag, att4.transmissionCoefficient.imag, 1e-13)
      assertEquals(ref4.energyReflection, att4.energyReflection, 1e-13)
      assertEquals(ref4.energyTransmission, att4.energyTransmission, 1e-13)
      assertEquals(0.0, att4.energyAbsorption, 1e-12)
    }
  }

  @Test
  fun test02_singleAttenuatingLayerDecreasesTransmissionWithAlphaAndDistance() {
    val freq = 500.0
    val baseDuct = makeThreeLayerDuct(
      z0Density = 1.2,
      z0Speed = 340.0,
      z1Density = 1.2,
      z1Speed = 340.0,
      z2Density = 1.2,
      z2Speed = 340.0,
      middleLengthM = 0.5,
    )
    val len = baseDuct.layerLengthMeters(1)

    var prevTe = Double.POSITIVE_INFINITY
    for (alpha in listOf(0.0, 0.2, 0.8, 2.0, 5.0)) {
      val models = listOf(
        AcousticAttenuationParameters.LOSSLESS,
        AcousticAttenuationParameters(alpha, freq, 1.0),
        AcousticAttenuationParameters.LOSSLESS,
      )
      val sample = AcousticAttenuationAnalysis.evaluate(baseDuct, models, freq)
      val expectedTe = exp(-2.0 * alpha * len)
      assertEquals(expectedTe, sample.energyTransmission, 1e-13)
      assertTrue("T_E must decrease strictly with alpha", sample.energyTransmission < prevTe)
      prevTe = sample.energyTransmission
    }

    // Increasing propagation distance at fixed alpha also strictly decreases transmitted energy.
    val alphaFixed = 1.2
    val modelsFixed = listOf(
      AcousticAttenuationParameters.LOSSLESS,
      AcousticAttenuationParameters(alphaFixed, freq, 1.0),
      AcousticAttenuationParameters.LOSSLESS,
    )
    var prevDistTe = Double.POSITIVE_INFINITY
    for (d in listOf(0.25, 0.5, 1.0, 2.0, 4.0)) {
      val duct = makeThreeLayerDuct(
        z0Density = 1.2,
        z0Speed = 340.0,
        z1Density = 1.2,
        z1Speed = 340.0,
        z2Density = 1.2,
        z2Speed = 340.0,
        middleLengthM = d,
      )
      val lenI = duct.layerLengthMeters(1)
      val sample = AcousticAttenuationAnalysis.evaluate(duct, modelsFixed, freq)
      assertEquals(exp(-2.0 * alphaFixed * lenI), sample.energyTransmission, 1e-13)
      assertTrue("T_E must decrease strictly with distance", sample.energyTransmission < prevDistTe)
      prevDistTe = sample.energyTransmission
    }
  }

  @Test
  fun test03_positiveAbsorptionCalculatedCorrectly() {
    val freq = 420.0
    val matched = makeThreeLayerDuct(
      z0Density = 1.2,
      z0Speed = 340.0,
      z1Density = 1.2,
      z1Speed = 340.0,
      z2Density = 1.2,
      z2Speed = 340.0,
      middleLengthM = 1.0,
    )
    val len = matched.layerLengthMeters(1)
    val alpha = 0.75
    val sampleMatched = AcousticAttenuationAnalysis.evaluate(
      matched,
      listOf(
        AcousticAttenuationParameters.LOSSLESS,
        AcousticAttenuationParameters(alpha, freq, 1.0),
        AcousticAttenuationParameters.LOSSLESS,
      ),
      freq,
    )
    assertEquals(1.0 - exp(-2.0 * alpha * len), sampleMatched.energyAbsorption, 1e-13)
    assertEquals(0.0, sampleMatched.energyReflection, 1e-26)

    // Mismatched attenuating slab vs independent closed-form single-slab formula.
    val mismatched = makeThreeLayerDuct(
      z0Density = 1.2,
      z0Speed = 340.0,
      z1Density = 4.8,
      z1Speed = 510.0,
      z2Density = 2.4,
      z2Speed = 340.0,
      middleLengthM = 0.6,
    )
    val sampleMis = AcousticAttenuationAnalysis.evaluate(
      mismatched,
      listOf(
        AcousticAttenuationParameters.LOSSLESS,
        AcousticAttenuationParameters(1.1, freq, 1.0),
        AcousticAttenuationParameters.LOSSLESS,
      ),
      freq,
    )
    val (expRp, expTp) = closedFormSingleSlab(
      z0 = mismatched.layers[0].characteristicImpedance,
      z1 = mismatched.layers[1].characteristicImpedance,
      z2 = mismatched.layers[2].characteristicImpedance,
      c1 = mismatched.layers[1].soundSpeedMPerS,
      length1 = mismatched.layerLengthMeters(1),
      alpha1 = 1.1,
      frequencyHz = freq,
    )
    val expRe = expRp.magnitudeSquared
    val expTe = (mismatched.layers[0].characteristicImpedance / mismatched.layers[2].characteristicImpedance) *
      expTp.magnitudeSquared
    val expAe = 1.0 - expRe - expTe
    assertTrue("Absorption must be strictly positive", sampleMis.energyAbsorption > 0.1)
    assertEquals(expRp.real, sampleMis.reflectionCoefficient.real, 1e-13)
    assertEquals(expRp.imag, sampleMis.reflectionCoefficient.imag, 1e-13)
    assertEquals(expTp.real, sampleMis.transmissionCoefficient.real, 1e-13)
    assertEquals(expTp.imag, sampleMis.transmissionCoefficient.imag, 1e-13)
    assertEquals(expAe, sampleMis.energyAbsorption, 1e-13)
  }

  @Test
  fun test04_energyAccountingSatisfiesUnityAcrossSweep() {
    val fourLayer = makeFourLayerDuct()
    val models = listOf(
      AcousticAttenuationParameters.LOSSLESS,
      AcousticAttenuationParameters(0.6, 500.0, 1.0),
      AcousticAttenuationParameters(0.3, 500.0, 2.0),
      AcousticAttenuationParameters.LOSSLESS,
    )
    val sweep = AcousticAttenuationAnalysis.sweep(
      parameters = fourLayer,
      layerAttenuationModels = models,
      sweepParameters = AcousticFrequencySweepParameters(50.0, 2500.0, 101, AcousticFrequencySpacing.LINEAR),
    )
    assertEquals(101, sweep.samples.size)
    assertTrue(sweep.maxEnergyBalanceResidual < 1e-14)
    for (s in sweep.samples) {
      assertEquals(1.0, s.energyReflection + s.energyTransmission + s.energyAbsorption, 1e-14)
      assertTrue("R_E must be in [0, 1]", s.energyReflection >= 0.0 && s.energyReflection <= 1.0 + 1e-12)
      assertTrue("T_E must be in [0, 1]", s.energyTransmission >= 0.0 && s.energyTransmission <= 1.0 + 1e-12)
      assertTrue("A_E must be strictly positive for f > 0 with lossy layers", s.energyAbsorption > 0.0)
    }
    assertTrue(sweep.maxAbsorptionSample.energyAbsorption >= sweep.samples.first().energyAbsorption)
  }

  @Test
  fun test05_equalImpedanceLayersWithAttenuationHaveNoArtificialReflection() {
    val fourMatched = LayeredAcousticDuctParameters(
      lengthMeters = 2.0,
      crossSectionAreaM2 = 0.04,
      cellCount = 160,
      layers = listOf(
        AcousticLayer(40, 1.2, 340.0, "M1"),
        AcousticLayer(40, 2.4, 170.0, "M2"), // same Z = 408 Pa*s/m, different rho and c!
        AcousticLayer(40, 0.6, 680.0, "M3"), // same Z = 408 Pa*s/m, different rho and c!
        AcousticLayer(40, 1.2, 340.0, "M4"),
      ),
    )
    val models = listOf(
      AcousticAttenuationParameters.LOSSLESS,
      AcousticAttenuationParameters(0.8, 500.0, 1.0),
      AcousticAttenuationParameters(1.4, 500.0, 2.0),
      AcousticAttenuationParameters.LOSSLESS,
    )
    val f = 750.0
    val sample = AcousticAttenuationAnalysis.evaluate(fourMatched, models, f)
    val expectedBeta = models[1].attenuationAt(f) * fourMatched.layerLengthMeters(1) +
      models[2].attenuationAt(f) * fourMatched.layerLengthMeters(2)

    assertEquals(0.0, sample.reflectionMagnitude, 1e-13)
    assertEquals(0.0, sample.energyReflection, 1e-26)
    assertEquals(exp(-expectedBeta), sample.transmissionMagnitude, 1e-13)
    assertEquals(exp(-2.0 * expectedBeta), sample.energyTransmission, 1e-13)
    assertEquals(1.0 - exp(-2.0 * expectedBeta), sample.energyAbsorption, 1e-13)
  }

  @Test
  fun test06_twoThreeAndFourLayerStacksPreserveCoherentInterference() {
    // 2-layer stack: single interface between semi-infinite layers -> flat response, zero interior loss.
    val twoLayer = LayeredAcousticDuctParameters(
      lengthMeters = 2.0,
      crossSectionAreaM2 = 0.04,
      cellCount = 80,
      layers = listOf(
        AcousticLayer(40, 1.2, 340.0, "Air"),
        AcousticLayer(40, 4.8, 340.0, "Dense"),
      ),
    )
    val single = AcousticInterfaceAnalysis.analyzeInterface(twoLayer, 0)
    val lossyOuter = listOf(
      AcousticAttenuationParameters(2.0, 500.0, 1.0),
      AcousticAttenuationParameters(3.0, 500.0, 1.0),
    )
    for (f in listOf(100.0, 500.0, 2000.0)) {
      val s2 = AcousticAttenuationAnalysis.evaluate(twoLayer, lossyOuter, f)
      assertEquals(abs(single.pressureReflection), s2.reflectionMagnitude, 1e-14)
      assertEquals(single.energyTransmission, s2.energyTransmission, 1e-14)
      assertEquals(0.0, s2.energyAbsorption, 1e-14)
    }

    // 3-layer stack: damped Fabry-Perot interference agrees with closed-form Airy series.
    val threeLayer = makeThreeLayerDuct(
      z0Density = 1.2,
      z0Speed = 340.0,
      z1Density = 4.8,
      z1Speed = 340.0,
      z2Density = 1.2,
      z2Speed = 340.0,
      middleLengthM = 0.5,
    )
    val models3 = listOf(
      AcousticAttenuationParameters.LOSSLESS,
      AcousticAttenuationParameters(0.35, 340.0, 1.0),
      AcousticAttenuationParameters.LOSSLESS,
    )
    val len1 = threeLayer.layerLengthMeters(1)
    val fHalfWave = 340.0 / (2.0 * len1) // constructive transmission resonance in lossless case
    val fQuarterWave = 340.0 / (4.0 * len1) // destructive transmission minimum
    val sHalf = AcousticAttenuationAnalysis.evaluate(threeLayer, models3, fHalfWave)
    val sQuarter = AcousticAttenuationAnalysis.evaluate(threeLayer, models3, fQuarterWave)
    assertTrue("Coherent half-wave resonance must transmit more than quarter-wave", sHalf.energyTransmission > sQuarter.energyTransmission + 0.2)
    val (expRpH, expTpH) = closedFormSingleSlab(
      threeLayer.layers[0].characteristicImpedance,
      threeLayer.layers[1].characteristicImpedance,
      threeLayer.layers[2].characteristicImpedance,
      threeLayer.layers[1].soundSpeedMPerS,
      len1,
      models3[1].attenuationAt(fHalfWave),
      fHalfWave,
    )
    assertEquals(expRpH.real, sHalf.reflectionCoefficient.real, 1e-13)
    assertEquals(expRpH.imag, sHalf.reflectionCoefficient.imag, 1e-13)
    assertEquals(expTpH.real, sHalf.transmissionCoefficient.real, 1e-13)
    assertEquals(expTpH.imag, sHalf.transmissionCoefficient.imag, 1e-13)

    // 4-layer stack: matches independent complex impedance recursion AND differs from naive product.
    val fourLayer = makeFourLayerDuct()
    val models4 = listOf(
      AcousticAttenuationParameters.LOSSLESS,
      AcousticAttenuationParameters(0.4, 500.0, 1.0),
      AcousticAttenuationParameters(0.25, 500.0, 2.0),
      AcousticAttenuationParameters.LOSSLESS,
    )
    val i0 = AcousticInterfaceAnalysis.analyzeInterface(fourLayer, 0)
    val i1 = AcousticInterfaceAnalysis.analyzeInterface(fourLayer, 1)
    val i2 = AcousticInterfaceAnalysis.analyzeInterface(fourLayer, 2)
    val naiveProductTe = i0.energyTransmission * i1.energyTransmission * i2.energyTransmission
    var maxDiffFromNaive = 0.0
    for (f in listOf(120.0, 310.0, 560.0, 920.0, 1450.0)) {
      val s4 = AcousticAttenuationAnalysis.evaluate(fourLayer, models4, f)
      val alphas = models4.map { it.attenuationAt(f) }
      val recRp = complexImpedanceRecursionRp(fourLayer, alphas, f, AcousticIncidenceDirection.FROM_LEFT)
      assertEquals(recRp.real, s4.reflectionCoefficient.real, 1e-12)
      assertEquals(recRp.imag, s4.reflectionCoefficient.imag, 1e-12)
      val dampedNaive = naiveProductTe * exp(
        -2.0 * (alphas[1] * fourLayer.layerLengthMeters(1) + alphas[2] * fourLayer.layerLengthMeters(2))
      )
      maxDiffFromNaive = maxOf(maxDiffFromNaive, abs(s4.energyTransmission - dampedNaive))
    }
    assertTrue("Coherent 4-layer stack must differ from naive interface product", maxDiffFromNaive > 0.05)
  }

  @Test
  fun test07_bothIncidenceDirectionsSymmetricAndAsymmetric() {
    // Symmetric stack: FROM_LEFT and FROM_RIGHT must match identically.
    val symmetric = makeThreeLayerDuct(
      z0Density = 1.2,
      z0Speed = 340.0,
      z1Density = 4.0,
      z1Speed = 420.0,
      z2Density = 1.2,
      z2Speed = 340.0,
    )
    val symModels = listOf(
      AcousticAttenuationParameters.LOSSLESS,
      AcousticAttenuationParameters(0.7, 500.0, 1.2),
      AcousticAttenuationParameters.LOSSLESS,
    )
    val symL = AcousticAttenuationAnalysis.evaluate(symmetric, symModels, 600.0, AcousticIncidenceDirection.FROM_LEFT)
    val symR = AcousticAttenuationAnalysis.evaluate(symmetric, symModels, 600.0, AcousticIncidenceDirection.FROM_RIGHT)
    assertEquals(symL.reflectionCoefficient.real, symR.reflectionCoefficient.real, 1e-13)
    assertEquals(symL.reflectionCoefficient.imag, symR.reflectionCoefficient.imag, 1e-13)
    assertEquals(symL.transmissionCoefficient.real, symR.transmissionCoefficient.real, 1e-13)
    assertEquals(symL.transmissionCoefficient.imag, symR.transmissionCoefficient.imag, 1e-13)
    assertEquals(symL.energyAbsorption, symR.energyAbsorption, 1e-13)

    // Asymmetric 4-layer stack: T_E obeys acoustic reciprocity, while R_E and A_E differ.
    val asymmetric = makeFourLayerDuct()
    val asymModels = listOf(
      AcousticAttenuationParameters.LOSSLESS,
      AcousticAttenuationParameters(0.9, 500.0, 1.0),
      AcousticAttenuationParameters(0.15, 500.0, 1.5),
      AcousticAttenuationParameters.LOSSLESS,
    )
    val freq = 520.0
    val left = AcousticAttenuationAnalysis.evaluate(asymmetric, asymModels, freq, AcousticIncidenceDirection.FROM_LEFT)
    val right = AcousticAttenuationAnalysis.evaluate(asymmetric, asymModels, freq, AcousticIncidenceDirection.FROM_RIGHT)
    val recRightRp = complexImpedanceRecursionRp(
      asymmetric,
      asymModels.map { it.attenuationAt(freq) },
      freq,
      AcousticIncidenceDirection.FROM_RIGHT,
    )

    assertEquals(recRightRp.real, right.reflectionCoefficient.real, 1e-12)
    assertEquals(recRightRp.imag, right.reflectionCoefficient.imag, 1e-12)
    assertEquals(left.energyTransmission, right.energyTransmission, 1e-12)
    assertTrue("Asymmetric stack must yield distinct R_E from left vs right", abs(left.energyReflection - right.energyReflection) > 1e-3)
    assertTrue("Asymmetric stack must yield distinct A_E from left vs right", abs(left.energyAbsorption - right.energyAbsorption) > 1e-3)
    assertEquals(1.0, right.energyReflection + right.energyTransmission + right.energyAbsorption, 1e-13)
  }

  @Test
  fun test08_powerLawAttenuationAcrossFrequenciesAndZeroFrequency() {
    val freqRef = 500.0
    val alphaRef = 0.8
    val duct = makeThreeLayerDuct(
      z0Density = 1.2,
      z0Speed = 340.0,
      z1Density = 1.2,
      z1Speed = 340.0,
      z2Density = 1.2,
      z2Speed = 340.0,
      middleLengthM = 0.5,
    )
    val len = duct.layerLengthMeters(1)

    for (n in listOf(0.0, 1.0, 1.5, 2.0)) {
      val model = AcousticAttenuationParameters(alphaRef, freqRef, n)
      val models = listOf(AcousticAttenuationParameters.LOSSLESS, model, AcousticAttenuationParameters.LOSSLESS)

      // Check f = 0 Hz explicitly.
      val s0 = AcousticAttenuationAnalysis.evaluate(duct, models, 0.0)
      val expectedAlpha0 = if (n == 0.0) alphaRef else 0.0
      assertEquals(expectedAlpha0, s0.layerAttenuationsNpPerM[1], 0.0)
      assertEquals(exp(-2.0 * expectedAlpha0 * len), s0.energyTransmission, 1e-13)

      for (f in listOf(125.0, 250.0, 500.0, 1000.0)) {
        val sample = AcousticAttenuationAnalysis.evaluate(duct, models, f)
        val expectedAlpha = alphaRef * (f / freqRef).pow(n)
        assertEquals(expectedAlpha, sample.layerAttenuationsNpPerM[1], 1e-14)
        assertEquals(exp(-2.0 * expectedAlpha * len), sample.energyTransmission, 1e-13)
        assertEquals(1.0 - exp(-2.0 * expectedAlpha * len), sample.energyAbsorption, 1e-13)
      }
    }
  }

  @Test
  fun test09_strongAttenuationAndExtremeImpedanceMismatchAreStable() {
    // Opaque strong attenuation: beta = 1000 Np and 10,000 Np (cosh/sinh would overflow Double!).
    val duct = makeThreeLayerDuct(
      z0Density = 1.2,
      z0Speed = 340.0,
      z1Density = 3.6,
      z1Speed = 400.0,
      z2Density = 9.6,
      z2Speed = 500.0,
      middleLengthM = 1.0,
    )
    val z0 = duct.layers[0].characteristicImpedance
    val z1 = duct.layers[1].characteristicImpedance
    val expectedFrontRp = (z1 - z0) / (z1 + z0)

    val z2 = duct.layers[2].characteristicImpedance
    val len1 = duct.layerLengthMeters(1)
    val t01 = (2.0 * z1) / (z0 + z1)
    val t12 = (2.0 * z2) / (z1 + z2)

    for (alpha in listOf(1000.0, 10_000.0)) {
      val s = AcousticAttenuationAnalysis.evaluate(
        duct,
        listOf(
          AcousticAttenuationParameters.LOSSLESS,
          AcousticAttenuationParameters(alpha, 500.0, 1.0),
          AcousticAttenuationParameters.LOSSLESS,
        ),
        500.0,
      )
      val beta = alpha * len1
      val expectedTpMag = t01 * t12 * exp(-beta)
      assertTrue(s.reflectionCoefficient.isFinite())
      assertTrue(s.transmissionCoefficient.isFinite())
      assertEquals(expectedFrontRp, s.reflectionCoefficient.real, 1e-13)
      assertEquals(0.0, s.reflectionCoefficient.imag, 1e-13)
      if (beta > 745.0) {
        assertEquals(0.0, s.transmissionMagnitude, 0.0)
      } else {
        val relErr = abs(s.transmissionMagnitude - expectedTpMag) / expectedTpMag
        assertTrue("Expected relative accuracy < 1e-12 at beta=$beta, got $relErr", relErr < 1e-12)
      }
      assertEquals(0.0, s.energyTransmission, 0.0)
      assertEquals(1.0 - expectedFrontRp * expectedFrontRp, s.energyAbsorption, 1e-13)
      assertEquals(1.0, s.energyReflection + s.energyTransmission + s.energyAbsorption, 1e-14)
    }

    // Extreme impedance mismatch (1e10:1) combined with attenuation.
    val extreme = LayeredAcousticDuctParameters(
      lengthMeters = 1.5,
      crossSectionAreaM2 = 0.04,
      cellCount = 90,
      layers = listOf(
        AcousticLayer(30, 1.0, 1.0, "Soft"),
        AcousticLayer(30, 1e5, 1e5, "UltraRigid"), // Z = 1e10
        AcousticLayer(30, 1.0, 1.0, "SoftOut"),
      ),
    )
    val sExt = AcousticAttenuationAnalysis.evaluate(
      extreme,
      listOf(
        AcousticAttenuationParameters.LOSSLESS,
        AcousticAttenuationParameters(2.0, 1000.0, 1.0),
        AcousticAttenuationParameters.LOSSLESS,
      ),
      1000.0,
    )
    assertTrue(sExt.reflectionCoefficient.isFinite())
    assertTrue(sExt.transmissionCoefficient.isFinite())
    assertTrue(sExt.energyAbsorption.isFinite())
    assertTrue(sExt.energyReflection in 0.0..(1.0 + 1e-12))
    assertTrue(sExt.energyTransmission in 0.0..1.0)
    assertEquals(1.0, sExt.energyReflection + sExt.energyTransmission + sExt.energyAbsorption, 1e-14)
  }

  @Test
  fun test10_invalidPhysicalInputsRejectedWithoutStateMutation() {
    val duct = makeThreeLayerDuct()
    val validModels = mutableListOf(
      AcousticAttenuationParameters.LOSSLESS,
      AcousticAttenuationParameters(0.5, 500.0, 1.0),
      AcousticAttenuationParameters.LOSSLESS,
    )
    val baseline = AcousticAttenuationAnalysis.evaluate(duct, validModels, 500.0)

    // Invalid parameter values.
    for (bad in listOf(Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, -0.001)) {
      assertThrowsIllegalArgument { AcousticAttenuationParameters(bad, 500.0, 1.0) }
      assertThrowsIllegalArgument { AcousticAttenuationParameters(0.5, 500.0, bad) }
    }
    for (badFreqRef in listOf(Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, 0.0, -10.0)) {
      assertThrowsIllegalArgument { AcousticAttenuationParameters(0.5, badFreqRef, 1.0) }
    }

    // Invalid evaluation frequency and mismatched layer count.
    for (badF in listOf(Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, -1.0)) {
      assertThrowsIllegalArgument { AcousticAttenuationAnalysis.evaluate(duct, validModels, badF) }
    }
    assertThrowsIllegalArgument {
      AcousticAttenuationAnalysis.evaluate(duct, validModels.take(2), 500.0)
    }

    // Overflowing attenuation computation.
    val hugeExp = AcousticAttenuationParameters(10.0, 1.0, 500.0)
    assertThrowsIllegalArgument {
      AcousticAttenuationAnalysis.evaluate(
        duct,
        listOf(AcousticAttenuationParameters.LOSSLESS, hugeExp, AcousticAttenuationParameters.LOSSLESS),
        1000.0,
      )
    }

    // Existing valid models and duct remain completely unchanged and deterministic.
    val after = AcousticAttenuationAnalysis.evaluate(duct, validModels, 500.0)
    assertEquals(baseline, after)
    assertEquals(3, validModels.size)
  }

  @Test
  fun test11_sweepDeterminismAndLosslessRegression() {
    val fourLayer = makeFourLayerDuct()
    val models = listOf(
      AcousticAttenuationParameters.LOSSLESS,
      AcousticAttenuationParameters(0.5, 400.0, 1.0),
      AcousticAttenuationParameters(0.25, 400.0, 2.0),
      AcousticAttenuationParameters.LOSSLESS,
    )
    val sweepParams = AcousticFrequencySweepParameters(100.0, 2000.0, 41, AcousticFrequencySpacing.LOGARITHMIC)
    val r1 = AcousticAttenuationAnalysis.sweep(fourLayer, models, sweepParams)
    val r2 = AcousticAttenuationAnalysis.sweep(fourLayer, models, sweepParams)
    assertEquals(r1.samples, r2.samples)
    assertEquals(r1.maxAbsorptionSample, r2.maxAbsorptionSample)
    assertEquals(r1.maxEnergyBalanceResidual, r2.maxEnergyBalanceResidual, 0.0)

    // Verify lossless Stage 6T sweep regression agreement.
    val losslessModels = List(4) { AcousticAttenuationParameters.LOSSLESS }
    val s6t = AcousticInterfaceAnalysis.sweepLayeredTransmission(fourLayer, sweepParams)
    val s6u = AcousticAttenuationAnalysis.sweep(fourLayer, losslessModels, sweepParams)
    assertEquals(s6t.samples.size, s6u.samples.size)
    for (i in s6t.samples.indices) {
      assertEquals(s6t.samples[i].energyReflection, s6u.samples[i].energyReflection, 1e-13)
      assertEquals(s6t.samples[i].energyTransmission, s6u.samples[i].energyTransmission, 1e-13)
      assertEquals(0.0, s6u.samples[i].energyAbsorption, 1e-12)
    }
  }
}
