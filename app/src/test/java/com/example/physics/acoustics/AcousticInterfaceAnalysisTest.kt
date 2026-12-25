package com.example.physics.acoustics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.sqrt

class AcousticInterfaceAnalysisTest {

  private fun assertThrowsIllegalArgument(block: () -> Unit) {
    var threw = false
    try {
      block()
    } catch (_: IllegalArgumentException) {
      threw = true
    }
    assertTrue("Expected IllegalArgumentException", threw)
  }

  @Test
  fun test01_singleInterfaceCoefficientsAndEnergyConservation() {
    val res = AcousticInterfaceAnalysis.analyzeImpedances(408.0, 1224.0) // Z2 / Z1 = 3
    assertEquals(0.5, res.pressureReflection, 1e-15)
    assertEquals(1.5, res.pressureTransmission, 1e-15)
    assertEquals(-0.5, res.velocityReflection, 1e-15)
    assertEquals(0.5, res.velocityTransmission, 1e-15)
    assertEquals(0.25, res.energyReflection, 1e-15)
    assertEquals(0.75, res.energyTransmission, 1e-15)
    assertEquals(0.0, res.energyBalanceResidual, 1e-15)

    // Explicitly verify T_E != T_p^2 when Z1 != Z2!
    val tpSq = res.pressureTransmission * res.pressureTransmission
    assertTrue("T_E must differ from T_p^2 when Z1 != Z2", abs(res.energyTransmission - tpSq) > 1.0)
  }

  @Test
  fun test02_equalImpedanceAndExtremeMismatchAndSmallMismatch() {
    // Equal impedances -> zero reflection, unity transmission.
    val eq = AcousticInterfaceAnalysis.analyzeImpedances(408.0, 408.0)
    assertEquals(0.0, eq.pressureReflection, 0.0)
    assertEquals(1.0, eq.pressureTransmission, 1e-15)
    assertEquals(0.0, eq.velocityReflection, 0.0)
    assertEquals(1.0, eq.velocityTransmission, 1e-15)
    assertEquals(0.0, eq.energyReflection, 0.0)
    assertEquals(1.0, eq.energyTransmission, 1e-15)

    // Extreme mismatch (overflow-safe even at 1e150:1).
    val huge = AcousticInterfaceAnalysis.analyzeImpedances(1.0, 1e150)
    assertTrue(huge.pressureReflection.isFinite())
    assertTrue(huge.energyTransmission.isFinite())
    assertEquals(1.0, huge.pressureReflection, 1e-14)
    assertEquals(2.0, huge.pressureTransmission, 1e-14)
    assertEquals(0.0, huge.energyBalanceResidual, 1e-14)

    // Very small mismatch.
    val tiny = AcousticInterfaceAnalysis.analyzeImpedances(1000.0, 1000.0 + 1e-8)
    assertTrue(abs(tiny.pressureReflection) > 0.0)
    assertEquals(0.0, tiny.energyBalanceResidual, 1e-15)
  }

  @Test
  fun test03_incidenceFromBothDirections() {
    val params = LayeredAcousticDuctParameters(
      lengthMeters = 2.0,
      crossSectionAreaM2 = 0.04,
      cellCount = 80,
      layers = listOf(
        AcousticLayer(40, 1.2, 340.0, "Air"),
        AcousticLayer(40, 1000.0, 1500.0, "Water"),
      ),
    )
    val left = AcousticInterfaceAnalysis.analyzeInterface(params, 0, AcousticIncidenceDirection.FROM_LEFT)
    val right = AcousticInterfaceAnalysis.analyzeInterface(params, 0, AcousticIncidenceDirection.FROM_RIGHT)

    assertEquals(-left.pressureReflection, right.pressureReflection, 1e-15)
    assertEquals(-left.velocityReflection, right.velocityReflection, 1e-15)
    assertEquals(left.energyReflection, right.energyReflection, 1e-15)
    assertEquals(left.energyTransmission, right.energyTransmission, 1e-15)
    assertEquals(0.0, left.energyBalanceResidual, 1e-15)
    assertEquals(0.0, right.energyBalanceResidual, 1e-15)
  }

  @Test
  fun test04_twoLayerFrequencyResponseIsFlatAndMatchesSingleInterface() {
    val params = LayeredAcousticDuctParameters(
      lengthMeters = 2.0,
      crossSectionAreaM2 = 0.04,
      cellCount = 80,
      layers = listOf(
        AcousticLayer(40, 1.2, 340.0, "Air"),
        AcousticLayer(40, 4.8, 340.0, "Dense Gas"),
      ),
    )
    val single = AcousticInterfaceAnalysis.analyzeInterface(params, 0, AcousticIncidenceDirection.FROM_LEFT)
    for (f in listOf(0.0, 50.0, 250.0, 1000.0, 5000.0)) {
      val sample = AcousticInterfaceAnalysis.evaluateLayeredTransmission(params, f)
      assertEquals(abs(single.pressureReflection), sample.reflectionMagnitude, 1e-14)
      assertEquals(abs(single.pressureTransmission), sample.transmissionMagnitude, 1e-14)
      assertEquals(single.energyReflection, sample.energyReflection, 1e-14)
      assertEquals(single.energyTransmission, sample.energyTransmission, 1e-14)
      assertEquals(0.0, sample.energyBalanceResidual, 1e-14)
    }
  }

  @Test
  fun test05_threeLayerQuarterWaveTransformerAndHalfWaveTransparency() {
    // Quarter-wave impedance matching: Z1 = sqrt(Z0 * Z2).
    val z0 = 400.0
    val z2 = 1600.0
    val z1 = sqrt(z0 * z2) // 800.0
    val c1 = 400.0
    val l1 = 0.5 // Quarter-wave frequency: f_qw = c1 / (4 * L1) = 200 Hz.
    val paramsQw = LayeredAcousticDuctParameters(
      lengthMeters = 1.5,
      crossSectionAreaM2 = 0.04,
      cellCount = 60,
      layers = listOf(
        AcousticLayer(20, 1.0, 400.0, "Z0"),
        AcousticLayer(20, z1 / c1, c1, "Matcher"),
        AcousticLayer(20, 4.0, 400.0, "Z2"),
      ),
    )
    assertEquals(l1, paramsQw.layerLengthMeters(1), 1e-15)
    val atQw = AcousticInterfaceAnalysis.evaluateLayeredTransmission(paramsQw, 200.0)
    assertEquals(0.0, atQw.energyReflection, 1e-12)
    assertEquals(1.0, atQw.energyTransmission, 1e-12)
    assertEquals(0.0, atQw.energyBalanceResidual, 1e-14)

    // Fabry-Perot half-wave transparency (identical outer media Z0 = Z2, slab thickness L1 = 0.5 m, c1 = 500 m/s).
    // Half-wave frequency: f_hw = c1 / (2 * L1) = 500 Hz -> T_E = 1.0.
    val paramsFp = LayeredAcousticDuctParameters(
      lengthMeters = 1.5,
      crossSectionAreaM2 = 0.04,
      cellCount = 60,
      layers = listOf(
        AcousticLayer(20, 1.2, 340.0, "Air"),
        AcousticLayer(20, 6.0, 500.0, "Slab"),
        AcousticLayer(20, 1.2, 340.0, "Air"),
      ),
    )
    val atHw = AcousticInterfaceAnalysis.evaluateLayeredTransmission(paramsFp, 500.0)
    assertEquals(1.0, atHw.energyTransmission, 1e-12)
    assertEquals(0.0, atHw.energyReflection, 1e-12)

    // Naive product of individual interface T_E values must NOT equal resonant layered transmission.
    val t01 = AcousticInterfaceAnalysis.analyzeInterface(paramsFp, 0).energyTransmission
    val t12 = AcousticInterfaceAnalysis.analyzeInterface(paramsFp, 1).energyTransmission
    assertTrue("Multiple reflections must differ from naive product", abs(atHw.energyTransmission - t01 * t12) > 0.2)
  }

  @Test
  fun test06_transferMatrixAgreesWithImpedanceRecursionAcross2_3_4Layers() {
    val configs = listOf(
      LayeredAcousticDuctParameters(
        2.0, 0.04, 80,
        listOf(AcousticLayer(40, 1.2, 340.0), AcousticLayer(40, 1000.0, 1500.0)),
      ),
      LayeredAcousticDuctParameters(
        3.0, 0.04, 90,
        listOf(AcousticLayer(30, 1.2, 340.0), AcousticLayer(30, 1000.0, 1500.0), AcousticLayer(30, 1.2, 340.0)),
      ),
      LayeredAcousticDuctParameters(
        4.0, 0.04, 100,
        listOf(
          AcousticLayer(25, 1.2, 340.0),
          AcousticLayer(25, 4.5, 600.0),
          AcousticLayer(25, 0.5, 900.0),
          AcousticLayer(25, 8.0, 420.0),
        ),
      ),
    )
    val testFreqs = listOf(0.0, 75.0, 150.0, 300.0, 500.0, 750.0, 1250.0, 2000.0)
    for (params in configs) {
      for (f in testFreqs) {
        val tm = AcousticInterfaceAnalysis.evaluateLayeredTransmission(params, f)
        val recRp = AcousticInterfaceAnalysis.evaluateLayeredReflectionByImpedanceRecursion(params, f)
        assertEquals("Re(Rp) mismatch at f=$f", recRp.real, tm.reflectionCoefficient.real, 1e-11)
        assertEquals("Im(Rp) mismatch at f=$f", recRp.imag, tm.reflectionCoefficient.imag, 1e-11)
        assertEquals("Energy conservation at f=$f", 0.0, tm.energyBalanceResidual, 1e-11)
      }
    }
  }

  @Test
  fun test07_frequencySweepValidationAndSampledExtrema() {
    assertThrowsIllegalArgument {
      AcousticFrequencySweepParameters(0.0, 500.0, 50, AcousticFrequencySpacing.LOGARITHMIC)
    }
    assertThrowsIllegalArgument {
      AcousticFrequencySweepParameters(-10.0, 500.0, 50, AcousticFrequencySpacing.LINEAR)
    }
    assertThrowsIllegalArgument {
      AcousticFrequencySweepParameters(500.0, 500.0, 50, AcousticFrequencySpacing.LINEAR)
    }
    assertThrowsIllegalArgument {
      AcousticFrequencySweepParameters(10.0, 500.0, 1, AcousticFrequencySpacing.LINEAR)
    }
    assertThrowsIllegalArgument {
      AcousticFrequencySweepParameters(10.0, 500.0, MAX_ACOUSTIC_SWEEP_SAMPLES + 1, AcousticFrequencySpacing.LINEAR)
    }

    val params = LayeredAcousticDuctParameters(
      lengthMeters = 3.0,
      crossSectionAreaM2 = 0.04,
      cellCount = 90,
      layers = listOf(
        AcousticLayer(30, 1.2, 340.0, "Air"),
        AcousticLayer(30, 6.0, 500.0, "Slab"), // L=1.0 m -> half-wave at 250 Hz, 500 Hz, 750 Hz
        AcousticLayer(30, 1.2, 340.0, "Air"),
      ),
    )
    val sweepLin = AcousticInterfaceAnalysis.sweepLayeredTransmission(
      params,
      AcousticFrequencySweepParameters(50.0, 900.0, 171, AcousticFrequencySpacing.LINEAR),
    )
    assertEquals(171, sweepLin.samples.size)
    assertTrue(sweepLin.maxEnergyBalanceResidual < 1e-12)
    assertTrue("Expected sampled maxima near 250/500/750 Hz", sweepLin.sampledMaximaFrequenciesHz.size >= 2)
    assertTrue("Expected sampled minima between resonances", sweepLin.sampledMinimaFrequenciesHz.size >= 2)

    val sweepLog = AcousticInterfaceAnalysis.sweepLayeredTransmission(
      params,
      AcousticFrequencySweepParameters(20.0, 2000.0, 100, AcousticFrequencySpacing.LOGARITHMIC),
    )
    assertEquals(100, sweepLog.samples.size)
    assertEquals(20.0, sweepLog.samples.first().frequencyHz, 1e-12)
    assertEquals(2000.0, sweepLog.samples.last().frequencyHz, 1e-9)
    assertTrue(sweepLog.maxEnergyBalanceResidual < 1e-12)
  }
}
