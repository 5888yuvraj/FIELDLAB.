package com.example.physics.acoustics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.cosh
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sinh

class DispersiveLayeredAcousticAnalysisTest {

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

  /**
   * Independent complex input-impedance recursion for verifying coherent R_p across arbitrary
   * layer counts and both incidence directions with frequency-dependent complex Z* and k*.
   */
  private fun independentComplexImpedanceRecursionRp(
    config: DispersiveLayeredAcousticConfiguration,
    frequencyHz: Double,
    direction: AcousticIncidenceDirection,
  ): ComplexNumber {
    val fromRight = direction == AcousticIncidenceDirection.FROM_RIGHT
    val layers = if (fromRight) config.layers.reversed() else config.layers
    val samples = layers.map { AcousticRelaxationAnalysis.evaluate(it.material, frequencyHz) }
    val j = ComplexNumber(0.0, 1.0)

    var zLoad = samples.last().characteristicImpedance
    for (i in layers.size - 2 downTo 1) {
      val len = layers[i].thicknessMeters
      if (len == 0.0 || frequencyHz == 0.0) continue
      val zI = samples[i].characteristicImpedance
      val theta = samples[i].wavenumber.real * len
      val beta = samples[i].attenuationNpPerM * len
      val c = complexCos(theta, beta)
      val s = complexSin(theta, beta)
      val num = zLoad * c + j * s * zI
      val den = c * zI + j * s * zLoad
      zLoad = (num / den) * zI
    }
    val z0 = samples.first().characteristicImpedance
    return (zLoad - z0) / (zLoad + z0)
  }

  /** Independent closed-form complex single-slab Airy/Fabry-Perot formula under e^{+j ω t}. */
  private fun independentSingleSlabAiry(
    z0: ComplexNumber,
    z1: ComplexNumber,
    z2: ComplexNumber,
    k1: ComplexNumber,
    length1: Double,
  ): Pair<ComplexNumber, ComplexNumber> {
    val r01 = (z1 - z0) / (z1 + z0)
    val r12 = (z2 - z1) / (z2 + z1)
    val t01 = (z1 * 2.0) / (z0 + z1)
    val t12 = (z2 * 2.0) / (z1 + z2)
    // e^{-j k1 L} = e^{-j (k_r + j k_i) L} = e^{k_i L - j k_r L}
    val phase = complexExp(k1.imag * length1, -k1.real * length1)
    val phase2 = phase * phase
    val denom = ComplexNumber.ONE + r01 * r12 * phase2
    val rp = (r01 + r12 * phase2) / denom
    val tp = (t01 * t12 * phase) / denom
    return rp to tp
  }

  private fun makeThreeLayerDuct(): LayeredAcousticDuctParameters =
    LayeredAcousticDuctParameters(
      lengthMeters = 1.6,
      crossSectionAreaM2 = 0.04,
      cellCount = 160,
      layers = listOf(
        AcousticLayer(50, 1.2, 340.0, "Air"),
        AcousticLayer(60, 3.6, 420.0, "Foam"),
        AcousticLayer(50, 2.4, 380.0, "Backing"),
      ),
    )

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

  @Test
  fun test01_zeroRelaxationStrengthsReproduceStage6TLosslessResponse() {
    val duct = makeFourLayerDuct()
    val losslessMaterials = duct.layers.map {
      AcousticRelaxationMaterial.lossless(it.densityKgPerM3, it.soundSpeedMPerS, label = it.label)
    }
    val config = DispersiveLayeredAcousticConfiguration.fromLayeredDuct(duct, losslessMaterials)

    for (f in listOf(0.0, 45.0, 180.0, 420.0, 950.0, 2100.0)) {
      val s6t = AcousticInterfaceAnalysis.evaluateLayeredTransmission(duct, f)
      val s6x = DispersiveLayeredAcousticAnalysis.evaluate(config, f)
      assertEquals(s6t.reflectionCoefficient.real, s6x.reflectionCoefficient.real, 1e-13)
      assertEquals(s6t.reflectionCoefficient.imag, s6x.reflectionCoefficient.imag, 1e-13)
      assertEquals(s6t.transmissionCoefficient.real, s6x.transmissionCoefficient.real, 1e-13)
      assertEquals(s6t.transmissionCoefficient.imag, s6x.transmissionCoefficient.imag, 1e-13)
      assertEquals(s6t.energyReflection, s6x.energyReflection, 1e-13)
      assertEquals(s6t.energyTransmission, s6x.energyTransmission, 1e-13)
      assertEquals(0.0, s6x.energyAbsorption, 1e-12)
      assertEquals(0.0, s6x.incidentReflectedFluxCrossTerm, 0.0)
      assertEquals(0.0, s6x.interiorEnergyAbsorption, 1e-12)
    }
  }

  @Test
  fun test02_zeroRelaxationStrengthsReproduceStage6UZeroAttenuationResponse() {
    val duct = makeThreeLayerDuct()
    val losslessModels = List(3) { AcousticAttenuationParameters.LOSSLESS }
    val config = DispersiveLayeredAcousticConfiguration.fromLayeredDuct(
      duct,
      duct.layers.map { AcousticRelaxationMaterial.lossless(it.densityKgPerM3, it.soundSpeedMPerS) },
    )
    val sweepParams = AcousticFrequencySweepParameters(50.0, 2000.0, 51, AcousticFrequencySpacing.LINEAR)
    val s6u = AcousticAttenuationAnalysis.sweep(duct, losslessModels, sweepParams, AcousticIncidenceDirection.FROM_RIGHT)
    val s6x = DispersiveLayeredAcousticAnalysis.sweep(config, sweepParams, AcousticIncidenceDirection.FROM_RIGHT)

    assertEquals(s6u.samples.size, s6x.samples.size)
    for (i in s6u.samples.indices) {
      val a = s6u.samples[i]
      val b = s6x.samples[i]
      assertEquals(a.reflectionCoefficient.real, b.reflectionCoefficient.real, 1e-13)
      assertEquals(a.reflectionCoefficient.imag, b.reflectionCoefficient.imag, 1e-13)
      assertEquals(a.transmissionCoefficient.real, b.transmissionCoefficient.real, 1e-13)
      assertEquals(a.transmissionCoefficient.imag, b.transmissionCoefficient.imag, 1e-13)
      assertEquals(a.energyReflection, b.energyReflection, 1e-13)
      assertEquals(a.energyTransmission, b.energyTransmission, 1e-13)
      assertEquals(a.energyAbsorption, b.energyAbsorption, 1e-12)
    }
  }

  @Test
  fun test03_singleDispersiveInteriorLayerProducesFrequencyDependentAttenuationAndPhaseVelocity() {
    val air = AcousticRelaxationMaterial.lossless(1.2, 340.0, label = "Air")
    val core = AcousticRelaxationMaterial.singleRelaxation(2.4, 380.0, 0.35, 1.0e-3, "RelaxCore")
    val config = DispersiveLayeredAcousticConfiguration(
      listOf(
        DispersiveAcousticLayer(air, 0.5, "LeftAir"),
        DispersiveAcousticLayer(core, 0.4, "Core"),
        DispersiveAcousticLayer(air, 0.5, "RightAir"),
      ),
    )

    val low = DispersiveLayeredAcousticAnalysis.evaluate(config, 10.0)
    val mid = DispersiveLayeredAcousticAnalysis.evaluate(config, 160.0)
    val high = DispersiveLayeredAcousticAnalysis.evaluate(config, 10_000.0)

    val cLow = low.layerSamples[1].phaseVelocityMPerS
    val cMid = mid.layerSamples[1].phaseVelocityMPerS
    val cHigh = high.layerSamples[1].phaseVelocityMPerS
    assertTrue("c_p must increase monotonically with frequency", cLow < cMid && cMid < cHigh)
    assertTrue(low.layerSamples[1].attenuationNpPerM < high.layerSamples[1].attenuationNpPerM)
    assertTrue(high.energyAbsorption > low.energyAbsorption)
    assertEquals(0.0, high.layerSamples[0].attenuationNpPerM, 0.0)
    assertEquals(340.0, high.layerSamples[0].phaseVelocityMPerS, 1e-13)
  }

  @Test
  fun test04_equalMaterialAdjacentLayersProduceNoArtificialInterfaceReflection() {
    val mat = AcousticRelaxationMaterial(
      densityKgPerM3 = 1.8,
      relaxedSoundSpeedMPerS = 360.0,
      mechanisms = listOf(
        AcousticRelaxationMechanism(0.15, 2.0e-3),
        AcousticRelaxationMechanism(0.25, 2.0e-4),
      ),
      label = "UniformDispersive",
    )
    val config = DispersiveLayeredAcousticConfiguration(
      listOf(
        DispersiveAcousticLayer(mat, 0.7, "L0"),
        DispersiveAcousticLayer(mat, 0.35, "L1"),
        DispersiveAcousticLayer(mat, 0.45, "L2"),
        DispersiveAcousticLayer(mat, 0.9, "L3"),
      ),
    )
    val f = 600.0
    val s = DispersiveLayeredAcousticAnalysis.evaluate(config, f)
    val m = AcousticRelaxationAnalysis.evaluate(mat, f)
    val totalLen = 0.35 + 0.45
    val expectedTp = complexExp(-m.attenuationNpPerM * totalLen, -m.wavenumber.real * totalLen)

    assertEquals(0.0, s.reflectionMagnitude, 1e-13)
    assertEquals(0.0, s.energyReflection, 1e-26)
    assertEquals(expectedTp.real, s.transmissionCoefficient.real, 1e-13)
    assertEquals(expectedTp.imag, s.transmissionCoefficient.imag, 1e-13)
    assertEquals(exp(-2.0 * m.attenuationNpPerM * totalLen), s.energyTransmission, 1e-13)
    assertEquals(0.0, s.incidentReflectedFluxCrossTerm, 1e-14)
    assertEquals(1.0 - exp(-2.0 * m.attenuationNpPerM * totalLen), s.energyAbsorption, 1e-13)
    assertEquals(s.energyAbsorption, s.interiorEnergyAbsorption, 1e-13)
  }

  @Test
  fun test05_twoThreeFourAndFiveLayerStacksPreserveCoherentInterference() {
    val air = AcousticRelaxationMaterial.lossless(1.2, 340.0, label = "Air")
    val foam = AcousticRelaxationMaterial.singleRelaxation(4.0, 420.0, 0.25, 1.0e-3, "Foam")
    val panel = AcousticRelaxationMaterial(
      densityKgPerM3 = 8.0,
      relaxedSoundSpeedMPerS = 560.0,
      mechanisms = listOf(
        AcousticRelaxationMechanism(0.1, 3.0e-3),
        AcousticRelaxationMechanism(0.2, 1.5e-4),
      ),
      label = "Panel",
    )
    val backing = AcousticRelaxationMaterial.lossless(2.0, 340.0, label = "Backing")

    // 2-layer stack: single interface between semi-infinite layers -> outer layer thicknesses ignored.
    val twoA = DispersiveLayeredAcousticConfiguration(
      listOf(DispersiveAcousticLayer(air, 0.1), DispersiveAcousticLayer(foam, 0.2)),
    )
    val twoB = DispersiveLayeredAcousticConfiguration(
      listOf(DispersiveAcousticLayer(air, 50.0), DispersiveAcousticLayer(foam, 120.0)),
    )
    val f = 550.0
    val s2a = DispersiveLayeredAcousticAnalysis.evaluate(twoA, f)
    val s2b = DispersiveLayeredAcousticAnalysis.evaluate(twoB, f)
    val zAir = AcousticRelaxationAnalysis.evaluate(air, f).characteristicImpedance
    val zFoam = AcousticRelaxationAnalysis.evaluate(foam, f).characteristicImpedance
    val expectedR = (zFoam - zAir) / (zFoam + zAir)
    val expectedT = (zFoam * 2.0) / (zAir + zFoam)
    assertEquals(s2a.reflectionCoefficient, s2b.reflectionCoefficient)
    assertEquals(s2a.transmissionCoefficient, s2b.transmissionCoefficient)
    assertEquals(expectedR.real, s2a.reflectionCoefficient.real, 1e-13)
    assertEquals(expectedR.imag, s2a.reflectionCoefficient.imag, 1e-13)
    assertEquals(expectedT.real, s2a.transmissionCoefficient.real, 1e-13)
    assertEquals(expectedT.imag, s2a.transmissionCoefficient.imag, 1e-13)
    assertEquals(0.0, s2a.energyAbsorption, 1e-13)

    // 3-layer stack: agrees with independent Airy/Fabry-Perot closed-form formula.
    val three = DispersiveLayeredAcousticConfiguration(
      listOf(
        DispersiveAcousticLayer(air, 0.5),
        DispersiveAcousticLayer(foam, 0.4),
        DispersiveAcousticLayer(backing, 0.5),
      ),
    )
    val s3 = DispersiveLayeredAcousticAnalysis.evaluate(three, f)
    val mFoam = AcousticRelaxationAnalysis.evaluate(foam, f)
    val zBack = AcousticRelaxationAnalysis.evaluate(backing, f).characteristicImpedance
    val (airyRp, airyTp) = independentSingleSlabAiry(zAir, zFoam, zBack, mFoam.wavenumber, 0.4)
    assertEquals(airyRp.real, s3.reflectionCoefficient.real, 1e-13)
    assertEquals(airyRp.imag, s3.reflectionCoefficient.imag, 1e-13)
    assertEquals(airyTp.real, s3.transmissionCoefficient.real, 1e-13)
    assertEquals(airyTp.imag, s3.transmissionCoefficient.imag, 1e-13)

    // 4-layer stack differs strongly from naive product of individual interface transmissions.
    val four = DispersiveLayeredAcousticConfiguration(
      listOf(
        DispersiveAcousticLayer(air, 0.5),
        DispersiveAcousticLayer(foam, 0.3),
        DispersiveAcousticLayer(panel, 0.25),
        DispersiveAcousticLayer(backing, 0.5),
      ),
    )
    var maxDiffFromNaive = 0.0
    for (freq in listOf(120.0, 280.0, 620.0, 1100.0)) {
      val s4 = DispersiveLayeredAcousticAnalysis.evaluate(four, freq)
      val r01 = (s4.layerSamples[1].characteristicImpedance - s4.layerSamples[0].characteristicImpedance) /
        (s4.layerSamples[1].characteristicImpedance + s4.layerSamples[0].characteristicImpedance)
      val r12 = (s4.layerSamples[2].characteristicImpedance - s4.layerSamples[1].characteristicImpedance) /
        (s4.layerSamples[2].characteristicImpedance + s4.layerSamples[1].characteristicImpedance)
      val r23 = (s4.layerSamples[3].characteristicImpedance - s4.layerSamples[2].characteristicImpedance) /
        (s4.layerSamples[3].characteristicImpedance + s4.layerSamples[2].characteristicImpedance)
      val naiveTe = (1.0 - r01.magnitudeSquared) * (1.0 - r12.magnitudeSquared) * (1.0 - r23.magnitudeSquared) *
        exp(-2.0 * (s4.layerSamples[1].attenuationNpPerM * 0.3 + s4.layerSamples[2].attenuationNpPerM * 0.25))
      maxDiffFromNaive = maxOf(maxDiffFromNaive, abs(s4.energyTransmission - naiveTe))
    }
    assertTrue("Coherent 4-layer response must differ from naive interface product", maxDiffFromNaive > 0.02)

    // 5-layer stack also works cleanly without an arbitrary 4-layer ceiling.
    val five = DispersiveLayeredAcousticConfiguration(
      listOf(
        DispersiveAcousticLayer(air, 0.5),
        DispersiveAcousticLayer(foam, 0.2),
        DispersiveAcousticLayer(panel, 0.15),
        DispersiveAcousticLayer(foam, 0.25),
        DispersiveAcousticLayer(backing, 0.5),
      ),
    )
    assertEquals(5, five.layerCount)
    assertEquals(3, five.interiorLayerCount)
    val s5 = DispersiveLayeredAcousticAnalysis.evaluate(five, 700.0)
    assertEquals(1.0, s5.energyReflection + s5.energyTransmission + s5.energyAbsorption, 1e-13)
    assertTrue(s5.energyAbsorption > 0.0)
  }

  @Test
  fun test06_agreesWithIndependentComplexImpedanceRecursion() {
    val air = AcousticRelaxationMaterial.singleRelaxation(1.2, 340.0, 0.05, 5e-4, "LossyAir")
    val foam = AcousticRelaxationMaterial.singleRelaxation(3.5, 400.0, 0.3, 1.2e-3, "Foam")
    val panel = AcousticRelaxationMaterial.singleRelaxation(7.5, 550.0, 0.18, 2.5e-4, "Panel")
    val gel = AcousticRelaxationMaterial.singleRelaxation(4.2, 390.0, 0.45, 8e-5, "Gel")
    val exit = AcousticRelaxationMaterial.singleRelaxation(2.2, 350.0, 0.08, 3e-4, "Exit")

    val config = DispersiveLayeredAcousticConfiguration(
      listOf(
        DispersiveAcousticLayer(air, 0.5),
        DispersiveAcousticLayer(foam, 0.3),
        DispersiveAcousticLayer(panel, 0.2),
        DispersiveAcousticLayer(gel, 0.15),
        DispersiveAcousticLayer(exit, 0.5),
      ),
    )

    for (dir in AcousticIncidenceDirection.entries) {
      for (f in listOf(0.0, 80.0, 350.0, 900.0, 2400.0)) {
        val actual = DispersiveLayeredAcousticAnalysis.evaluate(config, f, dir)
        val expectedRp = independentComplexImpedanceRecursionRp(config, f, dir)
        assertEquals(expectedRp.real, actual.reflectionCoefficient.real, 1e-12)
        assertEquals(expectedRp.imag, actual.reflectionCoefficient.imag, 1e-12)
        assertTrue(
          "Interior absorption must stay >= -1e-12 for passive stack with lossy outer media",
          actual.interiorEnergyAbsorption >= -1e-12,
        )
      }
    }
  }

  @Test
  fun test07_bothIncidenceDirectionsSymmetricAndAsymmetric() {
    val air = AcousticRelaxationMaterial.lossless(1.2, 340.0)
    val foam = AcousticRelaxationMaterial.singleRelaxation(4.0, 420.0, 0.25, 1.0e-3)
    val symmetric = DispersiveLayeredAcousticConfiguration(
      listOf(
        DispersiveAcousticLayer(air, 0.5),
        DispersiveAcousticLayer(foam, 0.35),
        DispersiveAcousticLayer(air, 0.5),
      ),
    )
    val sl = DispersiveLayeredAcousticAnalysis.evaluate(symmetric, 650.0, AcousticIncidenceDirection.FROM_LEFT)
    val sr = DispersiveLayeredAcousticAnalysis.evaluate(symmetric, 650.0, AcousticIncidenceDirection.FROM_RIGHT)
    assertEquals(sl.reflectionCoefficient.real, sr.reflectionCoefficient.real, 1e-13)
    assertEquals(sl.reflectionCoefficient.imag, sr.reflectionCoefficient.imag, 1e-13)
    assertEquals(sl.transmissionCoefficient.real, sr.transmissionCoefficient.real, 1e-13)
    assertEquals(sl.transmissionCoefficient.imag, sr.transmissionCoefficient.imag, 1e-13)
    assertEquals(sl.energyAbsorption, sr.energyAbsorption, 1e-13)

    // Asymmetric 4-layer stack: R_E and A_E differ by direction while T_E matches.
    val panel = AcousticRelaxationMaterial.singleRelaxation(8.0, 600.0, 0.15, 3e-4)
    val backing = AcousticRelaxationMaterial.lossless(2.4, 380.0)
    val asymmetric = DispersiveLayeredAcousticConfiguration(
      listOf(
        DispersiveAcousticLayer(air, 0.5),
        DispersiveAcousticLayer(foam, 0.3),
        DispersiveAcousticLayer(panel, 0.2),
        DispersiveAcousticLayer(backing, 0.5),
      ),
    )
    val left = DispersiveLayeredAcousticAnalysis.evaluate(asymmetric, 520.0, AcousticIncidenceDirection.FROM_LEFT)
    val right = DispersiveLayeredAcousticAnalysis.evaluate(asymmetric, 520.0, AcousticIncidenceDirection.FROM_RIGHT)
    assertEquals(left.energyTransmission, right.energyTransmission, 1e-12)
    assertTrue(abs(left.energyReflection - right.energyReflection) > 1e-3)
    assertTrue(abs(left.energyAbsorption - right.energyAbsorption) > 1e-3)
  }

  @Test
  fun test08_reciprocityAndComplexAdmittanceFluxRelations() {
    // General case: BOTH outer media are dispersive with DIFFERENT loss angles!
    val leftMat = AcousticRelaxationMaterial.singleRelaxation(1.2, 340.0, 0.2, 1.0e-3)
    val midMat = AcousticRelaxationMaterial.singleRelaxation(4.5, 450.0, 0.35, 3.0e-4)
    val rightMat = AcousticRelaxationMaterial.singleRelaxation(2.8, 390.0, 0.12, 4.0e-3)
    val config = DispersiveLayeredAcousticConfiguration(
      listOf(
        DispersiveAcousticLayer(leftMat, 0.5),
        DispersiveAcousticLayer(midMat, 0.25),
        DispersiveAcousticLayer(rightMat, 0.5),
      ),
    )
    val f = 500.0
    val l2r = DispersiveLayeredAcousticAnalysis.evaluate(config, f, AcousticIncidenceDirection.FROM_LEFT)
    val r2l = DispersiveLayeredAcousticAnalysis.evaluate(config, f, AcousticIncidenceDirection.FROM_RIGHT)

    val zL = l2r.layerSamples.first().characteristicImpedance
    val zR = l2r.layerSamples.last().characteristicImpedance
    // Universal complex reciprocity: t_{L->R} / Z_R* == t_{R->L} / Z_L*.
    val lhs = l2r.transmissionCoefficient / zR
    val rhs = r2l.transmissionCoefficient / zL
    assertEquals(lhs.real, rhs.real, 1e-13)
    assertEquals(lhs.imag, rhs.imag, 1e-13)

    // Verify real admittance G = Re(1 / Z*) directly matches sample values.
    val yL = ComplexNumber.ONE / zL
    val yR = ComplexNumber.ONE / zR
    assertEquals(yL.real, l2r.incidentConductance, 1e-15)
    assertEquals(yL.imag, l2r.incidentSusceptance, 1e-15)
    assertEquals(yR.real, l2r.transmittedConductance, 1e-15)

    // Verify exact T_E = (G_out / G_in) * |t|^2 and net-flux identity for lossy incident medium.
    assertEquals((yR.real / yL.real) * l2r.transmissionCoefficient.magnitudeSquared, l2r.energyTransmission, 1e-13)
    val expectedCross = 2.0 * (yL.imag / yL.real) * l2r.reflectionCoefficient.imag
    assertEquals(expectedCross, l2r.incidentReflectedFluxCrossTerm, 1e-14)
    assertTrue("Interior absorption must be strictly positive", l2r.interiorEnergyAbsorption > 0.0)
    assertEquals(
      1.0 - l2r.energyReflection + expectedCross - l2r.energyTransmission,
      l2r.interiorEnergyAbsorption,
      1e-14,
    )

    // 2-layer interface (lossy incident medium, lossless exit): interior absorption is identically 0,
    // while raw unclamped A_E = 1 - R_E - T_E equals -crossTerm (< 0) without throwing or clamping.
    val losslessExit = AcousticRelaxationMaterial.lossless(1.2, 340.0)
    val twoLossyIn = DispersiveLayeredAcousticConfiguration(
      listOf(DispersiveAcousticLayer(leftMat, 0.5), DispersiveAcousticLayer(losslessExit, 0.5)),
    )
    val sLossyIn = DispersiveLayeredAcousticAnalysis.evaluate(twoLossyIn, f)
    assertEquals(0.0, sLossyIn.interiorEnergyAbsorption, 1e-13)
    assertEquals(-sLossyIn.incidentReflectedFluxCrossTerm, sLossyIn.energyAbsorption, 1e-13)
    assertTrue("Expected raw unclamped negative A_E for lossy incident medium", sLossyIn.energyAbsorption < -1e-4)
  }

  @Test
  fun test09_energyBalanceAndPassiveAbsorptionValidationAcrossSweep() {
    val air = AcousticRelaxationMaterial.lossless(1.2, 340.0)
    val layer1 = AcousticRelaxationMaterial.singleRelaxation(3.0, 390.0, 0.25, 1.5e-3)
    val layer2 = AcousticRelaxationMaterial(
      densityKgPerM3 = 6.0,
      relaxedSoundSpeedMPerS = 500.0,
      mechanisms = listOf(
        AcousticRelaxationMechanism(0.15, 4.0e-3),
        AcousticRelaxationMechanism(0.4, 2.0e-4),
      ),
    )
    val out = AcousticRelaxationMaterial.lossless(2.0, 360.0)
    val config = DispersiveLayeredAcousticConfiguration(
      listOf(
        DispersiveAcousticLayer(air, 0.5),
        DispersiveAcousticLayer(layer1, 0.4),
        DispersiveAcousticLayer(layer2, 0.3),
        DispersiveAcousticLayer(out, 0.5),
      ),
    )

    val sweep = DispersiveLayeredAcousticAnalysis.sweep(
      config,
      AcousticFrequencySweepParameters(10.0, 10_000.0, 151, AcousticFrequencySpacing.LOGARITHMIC),
    )
    assertTrue(sweep.maxEnergyBalanceResidual < 1e-14)
    for (s in sweep.samples) {
      assertEquals(0.0, s.incidentReflectedFluxCrossTerm, 0.0)
      assertEquals(s.energyAbsorption, s.interiorEnergyAbsorption, 0.0)
      assertEquals(1.0, s.energyReflection + s.energyTransmission + s.energyAbsorption, 1e-14)
      assertTrue(s.energyReflection in 0.0..1.0)
      assertTrue(s.energyTransmission in 0.0..1.0)
      assertTrue("Passive dispersive interior must absorb strictly positive energy", s.energyAbsorption > 0.0)
    }
  }

  @Test
  fun test10_strongAttenuationAndThickLayersRemainNumericallyStable() {
    val air = AcousticRelaxationMaterial.lossless(1.2, 340.0)
    val heavyLoss = AcousticRelaxationMaterial.singleRelaxation(3.6, 400.0, 2.0, 1.0e-3)
    val exit = AcousticRelaxationMaterial.lossless(2.4, 380.0)

    // Thick slab (5000 m) at 5 kHz produces huge β ≈ 2405 >> 700 where cosh(β)/sinh(β) overflow Double.
    val config = DispersiveLayeredAcousticConfiguration(
      listOf(
        DispersiveAcousticLayer(air, 0.5),
        DispersiveAcousticLayer(heavyLoss, 5000.0),
        DispersiveAcousticLayer(exit, 0.5),
      ),
    )
    val f = 5_000.0
    val s = DispersiveLayeredAcousticAnalysis.evaluate(config, f)
    val mLoss = AcousticRelaxationAnalysis.evaluate(heavyLoss, f)
    val zAir = AcousticRelaxationAnalysis.evaluate(air, f).characteristicImpedance
    val expectedFrontRp = (mLoss.characteristicImpedance - zAir) / (mLoss.characteristicImpedance + zAir)
    assertTrue("Expected β > 700, got ${mLoss.attenuationNpPerM * 5000.0}", mLoss.attenuationNpPerM * 5000.0 > 700.0)

    assertTrue(s.reflectionCoefficient.isFinite())
    assertTrue(s.transmissionCoefficient.isFinite())
    assertEquals(expectedFrontRp.real, s.reflectionCoefficient.real, 1e-13)
    assertEquals(expectedFrontRp.imag, s.reflectionCoefficient.imag, 1e-13)
    assertEquals(0.0, s.transmissionMagnitude, 0.0)
    assertEquals(0.0, s.energyTransmission, 0.0)
    assertEquals(1.0 - expectedFrontRp.magnitudeSquared, s.energyAbsorption, 1e-13)
    assertEquals(1.0, s.energyReflection + s.energyTransmission + s.energyAbsorption, 1e-14)
  }

  @Test
  fun test11_extremeValidImpedanceContrastsRemainStable() {
    val soft = AcousticRelaxationMaterial.lossless(1.0, 1.0, label = "Soft")
    val ultraRigid = AcousticRelaxationMaterial.singleRelaxation(1.0e5, 1.0e5, 0.5, 1.0e-4, "UltraRigid") // |Z| ~ 1e10
    val config = DispersiveLayeredAcousticConfiguration(
      listOf(
        DispersiveAcousticLayer(soft, 1.0),
        DispersiveAcousticLayer(ultraRigid, 0.5),
        DispersiveAcousticLayer(soft, 1.0),
      ),
    )
    val s = DispersiveLayeredAcousticAnalysis.evaluate(config, 1000.0)
    assertTrue(s.reflectionCoefficient.isFinite())
    assertTrue(s.transmissionCoefficient.isFinite())
    assertTrue(s.energyReflection in 0.0..(1.0 + 1e-12))
    assertTrue(s.energyTransmission in 0.0..1.0)
    assertTrue(s.energyAbsorption >= -1e-12)
    assertEquals(1.0, s.energyReflection + s.energyTransmission + s.energyAbsorption, 1e-14)

    // Extreme 2-layer 1e150:1 mismatch in BOTH directions.
    val tiny = AcousticRelaxationMaterial.lossless(1.0, 1.0)
    val huge = AcousticRelaxationMaterial.lossless(1.0e75, 1.0e75)
    val extreme2 = DispersiveLayeredAcousticConfiguration(
      listOf(DispersiveAcousticLayer(tiny, 1.0), DispersiveAcousticLayer(huge, 1.0)),
    )
    val eL = DispersiveLayeredAcousticAnalysis.evaluate(extreme2, 500.0, AcousticIncidenceDirection.FROM_LEFT)
    val eR = DispersiveLayeredAcousticAnalysis.evaluate(extreme2, 500.0, AcousticIncidenceDirection.FROM_RIGHT)
    assertEquals(1.0, eL.reflectionCoefficient.real, 1e-12)
    assertEquals(-1.0, eR.reflectionCoefficient.real, 1e-12)
    assertEquals(1.0, eL.energyReflection + eL.energyTransmission + eL.energyAbsorption, 1e-12)
    assertEquals(1.0, eR.energyReflection + eR.energyTransmission + eR.energyAbsorption, 1e-12)
  }

  @Test
  fun test12_frequencySweepsAreDeterministicAndReuseWorkspace() {
    val air = AcousticRelaxationMaterial.lossless(1.2, 340.0)
    val core = AcousticRelaxationMaterial.singleRelaxation(3.2, 400.0, 0.28, 1.0e-3)
    val config = DispersiveLayeredAcousticConfiguration(
      listOf(
        DispersiveAcousticLayer(air, 0.5),
        DispersiveAcousticLayer(core, 0.35),
        DispersiveAcousticLayer(air, 0.5),
      ),
    )
    val params = AcousticFrequencySweepParameters(50.0, 4000.0, 61, AcousticFrequencySpacing.LOGARITHMIC)
    val r1 = DispersiveLayeredAcousticAnalysis.sweep(config, params)
    val r2 = DispersiveLayeredAcousticAnalysis.sweep(config, params)
    assertEquals(r1.samples, r2.samples)
    assertEquals(r1.maxTransmissionSample, r2.maxTransmissionSample)
    assertEquals(r1.minTransmissionSample, r2.minTransmissionSample)
    assertEquals(r1.maxAbsorptionSample, r2.maxAbsorptionSample)
    assertEquals(r1.maxEnergyBalanceResidual, r2.maxEnergyBalanceResidual, 0.0)

    val ws = DispersiveLayeredWorkspace(config.layerCount)
    for (sample in r1.samples) {
      assertEquals(sample, DispersiveLayeredAcousticAnalysis.evaluate(config, sample.frequencyHz, workspace = ws))
    }
  }

  @Test
  fun test13_invalidConfigurationsWorkspacesAndFrequenciesRejectedAtomically() {
    val air = AcousticRelaxationMaterial.lossless(1.2, 340.0)
    val core = AcousticRelaxationMaterial.singleRelaxation(3.2, 400.0, 0.28, 1.0e-3)

    // Invalid layer counts (< 2).
    assertThrowsIllegalArgument { DispersiveLayeredAcousticConfiguration(emptyList()) }
    assertThrowsIllegalArgument {
      DispersiveLayeredAcousticConfiguration(listOf(DispersiveAcousticLayer(air, 1.0)))
    }

    // Invalid thicknesses.
    for (badL in listOf(-0.01, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY)) {
      assertThrowsIllegalArgument { DispersiveAcousticLayer(air, badL) }
    }

    // Mismatched workspace layer count.
    val config = DispersiveLayeredAcousticConfiguration(
      listOf(
        DispersiveAcousticLayer(air, 0.5),
        DispersiveAcousticLayer(core, 0.3),
        DispersiveAcousticLayer(air, 0.5),
      ),
    )
    assertThrowsIllegalArgument {
      DispersiveLayeredAcousticAnalysis.evaluate(config, 500.0, workspace = DispersiveLayeredWorkspace(2))
    }

    // Mismatched duct bridge material count.
    assertThrowsIllegalArgument {
      DispersiveLayeredAcousticConfiguration.fromLayeredDuct(makeThreeLayerDuct(), listOf(air, core))
    }

    // Invalid frequencies rejected cleanly without mutating caller layer list.
    val mutableLayers = mutableListOf(
      DispersiveAcousticLayer(air, 0.5),
      DispersiveAcousticLayer(core, 0.3),
      DispersiveAcousticLayer(air, 0.5),
    )
    val guardedConfig = DispersiveLayeredAcousticConfiguration(mutableLayers)
    mutableLayers.clear()
    assertEquals(3, guardedConfig.layerCount)

    val baseline = DispersiveLayeredAcousticAnalysis.evaluate(guardedConfig, 500.0)
    for (badF in listOf(-1.0, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, Double.MAX_VALUE)) {
      assertThrowsIllegalArgument { DispersiveLayeredAcousticAnalysis.evaluate(guardedConfig, badF) }
    }
    assertEquals(baseline, DispersiveLayeredAcousticAnalysis.evaluate(guardedConfig, 500.0))
  }

  @Test
  fun test14_zeroThicknessAndLimitingConfigurationsBehaveCorrectly() {
    val air = AcousticRelaxationMaterial.lossless(1.2, 340.0)
    val lossyCore = AcousticRelaxationMaterial.singleRelaxation(4.0, 420.0, 0.5, 8.0e-4)
    val exit = AcousticRelaxationMaterial.lossless(2.4, 380.0)

    val directTwo = DispersiveLayeredAcousticConfiguration(
      listOf(DispersiveAcousticLayer(air, 0.5), DispersiveAcousticLayer(exit, 0.5)),
    )
    val zeroThickMiddle = DispersiveLayeredAcousticConfiguration(
      listOf(
        DispersiveAcousticLayer(air, 0.5),
        DispersiveAcousticLayer(lossyCore, 0.0),
        DispersiveAcousticLayer(exit, 0.5),
      ),
    )
    val sDirect = DispersiveLayeredAcousticAnalysis.evaluate(directTwo, 750.0)
    val sZero = DispersiveLayeredAcousticAnalysis.evaluate(zeroThickMiddle, 750.0)
    assertEquals(sDirect.reflectionCoefficient.real, sZero.reflectionCoefficient.real, 1e-14)
    assertEquals(sDirect.reflectionCoefficient.imag, sZero.reflectionCoefficient.imag, 1e-14)
    assertEquals(sDirect.transmissionCoefficient.real, sZero.transmissionCoefficient.real, 1e-14)
    assertEquals(sDirect.transmissionCoefficient.imag, sZero.transmissionCoefficient.imag, 1e-14)
    assertEquals(0.0, sZero.energyAbsorption, 1e-14)

    // DC limit (f = 0 Hz) reduces to exact relaxed real impedances (Z₀ = ρ c₀).
    val thickLossy = DispersiveLayeredAcousticConfiguration(
      listOf(
        DispersiveAcousticLayer(air, 0.5),
        DispersiveAcousticLayer(lossyCore, 10.0),
        DispersiveAcousticLayer(exit, 0.5),
      ),
    )
    val sDc = DispersiveLayeredAcousticAnalysis.evaluate(thickLossy, 0.0)
    val expectedDcR = (exit.relaxedCharacteristicImpedance - air.relaxedCharacteristicImpedance) /
      (exit.relaxedCharacteristicImpedance + air.relaxedCharacteristicImpedance)
    assertEquals(expectedDcR, sDc.reflectionCoefficient.real, 1e-14)
    assertEquals(0.0, sDc.reflectionCoefficient.imag, 0.0)
    assertEquals(0.0, sDc.energyAbsorption, 1e-14)
  }

  @Test
  fun test15_existingStage6T6U6WEnginesRemainConsistent() {
    val duct = makeThreeLayerDuct()
    val s6t = AcousticInterfaceAnalysis.evaluateLayeredTransmission(duct, 500.0)
    val s6u = AcousticAttenuationAnalysis.evaluate(duct, List(3) { AcousticAttenuationParameters.LOSSLESS }, 500.0)
    val s6w = AcousticRelaxationAnalysis.evaluate(
      AcousticRelaxationMaterial.singleRelaxation(1.2, 340.0, 0.25, 1.0e-3),
      500.0,
    )
    assertEquals(s6t.energyTransmission, s6u.energyTransmission, 1e-13)
    assertEquals(0.0, s6u.energyAbsorption, 1e-12)
    assertTrue(s6w.phaseVelocityMPerS > 340.0 && s6w.attenuationNpPerM > 0.0)
  }
}
