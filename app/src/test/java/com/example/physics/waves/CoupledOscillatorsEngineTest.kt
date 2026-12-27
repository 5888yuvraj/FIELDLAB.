package com.example.physics.waves

import kotlin.math.abs
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class CoupledOscillatorsEngineTest {

  @Test
  fun equalSystemNormalModesHaveExactSymmetricAndAntisymmetricShapes() {
    val params = CoupledOscillatorsParameters.equalSymmetric(
      massKg = 1.0,
      wallSpringNPerM = 16.0,
      couplingSpringNPerM = 4.5,
      initialX1M = 0.6,
      initialX2M = 0.0,
    )
    val eigen = CoupledOscillatorsEngine.solveEigenmodes(params)

    // Expected: ω₁ = √(k₁/m) = 4.0, ω₂ = √((k₁ + 2k₂)/m) = √25 = 5.0 rad/s
    assertEquals(4.0, eigen.mode1.angularFrequencyRadPerS, 1e-12)
    assertEquals(5.0, eigen.mode2.angularFrequencyRadPerS, 1e-12)
    assertTrue("Mode 1 must be symmetric (in phase)", eigen.mode1.isInPhase)
    assertTrue("Mode 2 must be antisymmetric (out of phase)", eigen.mode2.isOutOfPhase)
    assertEquals(1.0, eigen.mode1.displacementRatio!!, 1e-12)
    assertEquals(-1.0, eigen.mode2.displacementRatio!!, 1e-12)
    assertEquals(CoupledModeExcitation.SUPERPOSITION, eigen.excitation)
    assertNotNull(eigen.relativePhaseRad)
  }

  @Test
  fun asymmetricSystemEigenfrequenciesSatisfyGeneralizedEigenEquation() {
    val params = CoupledOscillatorsParameters.asymmetric()
    val eigen = CoupledOscillatorsEngine.solveEigenmodes(params)

    // Check K φ = λ M φ for both modes
    val k11 = params.spring1NPerM + params.spring2NPerM
    val k12 = -params.spring2NPerM
    val k22 = params.spring2NPerM + params.spring3NPerM

    for (mode in listOf(eigen.mode1, eigen.mode2)) {
      val lhs1 = k11 * mode.phi1 + k12 * mode.phi2
      val lhs2 = k12 * mode.phi1 + k22 * mode.phi2
      val rhs1 = mode.eigenvalue * params.mass1Kg * mode.phi1
      val rhs2 = mode.eigenvalue * params.mass2Kg * mode.phi2
      assertEquals(rhs1, lhs1, 1e-11)
      assertEquals(rhs2, lhs2, 1e-11)
      // Mass normalization φᵀ M φ = 1
      val norm = params.mass1Kg * mode.phi1 * mode.phi1 + params.mass2Kg * mode.phi2 * mode.phi2
      assertEquals(1.0, norm, 1e-11)
    }

    // Mass orthogonality φ₁ᵀ M φ₂ = 0
    val ortho = params.mass1Kg * eigen.mode1.phi1 * eigen.mode2.phi1 +
      params.mass2Kg * eigen.mode1.phi2 * eigen.mode2.phi2
    assertEquals(0.0, ortho, 1e-11)
    assertTrue(eigen.mode1.angularFrequencyRadPerS < eigen.mode2.angularFrequencyRadPerS)
  }

  @Test
  fun pureModesPreserveExactShapeAndShowNullRelativePhase() {
    val base = CoupledOscillatorsParameters.asymmetric()
    for (modeIndex in listOf(1, 2)) {
      val pureParams = CoupledOscillatorsParameters.pureMode(base, modeIndex = modeIndex, peakDisplacementM = 0.5)
      val engine = CoupledOscillatorsEngine(pureParams)
      val expectedExcitation = if (modeIndex == 1) CoupledModeExcitation.PURE_MODE_1 else CoupledModeExcitation.PURE_MODE_2
      assertEquals(expectedExcitation, engine.normalModes.excitation)
      assertNull("Pure mode must not report a meaningful inter-mode relative phase", engine.normalModes.relativePhaseRad)

      val ratio = if (modeIndex == 1) engine.normalModes.mode1.displacementRatio!! else engine.normalModes.mode2.displacementRatio!!
      repeat(200) {
        assertTrue(engine.step(0.015))
        val snap = engine.snapshot()
        // Both masses maintain exact eigenvector ratio x₂ = ratio * x₁ throughout motion.
        assertEquals(ratio * snap.x1M, snap.x2M, 1e-4)
        // Unexcited mode coordinate stays near zero.
        val unexcitedQ = if (modeIndex == 1) abs(snap.q2) else abs(snap.q1)
        assertTrue("Unexcited modal coordinate drifted: $unexcitedQ", unexcitedQ < 1e-10)
      }
    }
  }

  @Test
  fun numericalSuperpositionMatchesAnalyticalModalSolutionAndConservesEnergy() {
    val params = CoupledOscillatorsParameters.equalSymmetric(
      massKg = 1.0,
      wallSpringNPerM = 16.0,
      couplingSpringNPerM = 4.5,
      initialX1M = 0.6,
      initialX2M = 0.0,
    )
    val engine = CoupledOscillatorsEngine(params)
    val e0 = engine.snapshot().energy.totalEnergy
    val modalEnergySum = engine.normalModes.mode1.modalEnergyJ + engine.normalModes.mode2.modalEnergyJ
    assertEquals(e0, modalEnergySum, 1e-12)

    var maxPosErr = 0.0
    var maxRelDrift = 0.0
    val period1 = engine.normalModes.mode1.periodSeconds

    while (engine.simulationTimeSeconds < 8.0 * period1) {
      assertTrue(engine.step(0.01))
      val snap = engine.snapshot()
      maxPosErr = maxOf(maxPosErr, snap.positionErrorM)
      maxRelDrift = maxOf(maxRelDrift, abs(snap.energyDriftJ) / e0)
    }
    assertTrue("Expected position error < 1e-3 m, got $maxPosErr", maxPosErr < 1e-3)
    assertTrue("Expected relative energy drift < 5e-4, got $maxRelDrift", maxRelDrift < 5e-4)
  }

  @Test
  fun weaklyCoupledSystemExhibitsEnergyExchangeBetweenOscillators() {
    val params = CoupledOscillatorsParameters.equalSymmetric(
      massKg = 1.0,
      wallSpringNPerM = 16.0,
      couplingSpringNPerM = 4.5,
      initialX1M = 0.6,
      initialX2M = 0.0,
    )
    val engine = CoupledOscillatorsEngine(params)
    val e0 = engine.snapshot().energy.totalEnergy
    var maxOsc2Fraction = 0.0
    var minOsc1Fraction = 1.0

    repeat(400) { // 4.0 s covers beat transfer at t = π ≈ 3.14 s
      assertTrue(engine.step(0.01))
      val snap = engine.snapshot()
      val f1 = snap.oscillator1LocalEnergyJ / e0
      val f2 = snap.oscillator2LocalEnergyJ / e0
      minOsc1Fraction = minOf(minOsc1Fraction, f1)
      maxOsc2Fraction = maxOf(maxOsc2Fraction, f2)
    }
    assertTrue("Expected oscillator 2 to absorb > 80% energy during beat transfer, got $maxOsc2Fraction", maxOsc2Fraction > 0.80)
    assertTrue("Expected oscillator 1 to drop < 15% energy during beat transfer, got $minOsc1Fraction", minOsc1Fraction < 0.15)
  }

  @Test
  fun massAndSpringScalingFollowSqrtKOverM() {
    val base = CoupledOscillatorsParameters.equalSymmetric(massKg = 1.0, wallSpringNPerM = 10.0, couplingSpringNPerM = 4.0)
    val quadM = base.copy(mass1Kg = 4.0, mass2Kg = 4.0)
    val quadK = base.copy(spring1NPerM = 40.0, spring2NPerM = 16.0, spring3NPerM = 40.0)

    val eBase = CoupledOscillatorsEngine.solveEigenmodes(base)
    val eQuadM = CoupledOscillatorsEngine.solveEigenmodes(quadM)
    val eQuadK = CoupledOscillatorsEngine.solveEigenmodes(quadK)

    assertEquals(0.5 * eBase.mode1.angularFrequencyRadPerS, eQuadM.mode1.angularFrequencyRadPerS, 1e-12)
    assertEquals(0.5 * eBase.mode2.angularFrequencyRadPerS, eQuadM.mode2.angularFrequencyRadPerS, 1e-12)
    assertEquals(2.0 * eBase.mode1.angularFrequencyRadPerS, eQuadK.mode1.angularFrequencyRadPerS, 1e-12)
    assertEquals(2.0 * eBase.mode2.angularFrequencyRadPerS, eQuadK.mode2.angularFrequencyRadPerS, 1e-12)

    // Decoupled limit k₂ = 0 recovers independent frequencies √(k₁/m₁) and √(k₃/m₂).
    val decoupled = CoupledOscillatorsParameters(
      mass1Kg = 1.0,
      mass2Kg = 4.0,
      spring1NPerM = 9.0,
      spring2NPerM = 0.0,
      spring3NPerM = 16.0,
    )
    val eDec = CoupledOscillatorsEngine.solveEigenmodes(decoupled)
    assertEquals(sqrt(16.0 / 4.0), eDec.mode1.angularFrequencyRadPerS, 1e-12) // 2.0 rad/s
    assertEquals(sqrt(9.0 / 1.0), eDec.mode2.angularFrequencyRadPerS, 1e-12) // 3.0 rad/s
  }

  @Test
  fun determinismAndInvalidInputsAreEnforced() {
    val params = CoupledOscillatorsParameters.asymmetric()
    val a = CoupledOscillatorsEngine(params)
    val b = CoupledOscillatorsEngine(params)
    repeat(100) {
      assertTrue(a.step(0.012))
      assertTrue(b.step(0.012))
      assertEquals(a.displacement1M, b.displacement1M, 0.0)
      assertEquals(a.displacement2M, b.displacement2M, 0.0)
      assertEquals(a.velocity1MPerS, b.velocity1MPerS, 0.0)
      assertEquals(a.velocity2MPerS, b.velocity2MPerS, 0.0)
    }

    val invalidCases = listOf(
      { CoupledOscillatorsParameters(mass1Kg = 0.0) },
      { CoupledOscillatorsParameters(mass2Kg = -1.0) },
      { CoupledOscillatorsParameters(spring1NPerM = 0.0) },
      { CoupledOscillatorsParameters(spring2NPerM = -0.5) },
      { CoupledOscillatorsParameters(spring3NPerM = Double.NaN) },
      { CoupledOscillatorsParameters(initialX1M = Double.POSITIVE_INFINITY) },
      { CoupledOscillatorsParameters(initialV2MPerS = Double.NaN) },
    )
    for ((idx, block) in invalidCases.withIndex()) {
      try {
        block()
        fail("Expected IllegalArgumentException for invalid case #$idx")
      } catch (_: IllegalArgumentException) {
        // Expected
      }
    }

    val before = a.snapshot()
    assertFalse(a.step(0.0))
    assertFalse(a.step(-0.01))
    assertFalse(a.step(Double.NaN))
    val after = a.snapshot()
    assertEquals(before.timeSeconds, after.timeSeconds, 0.0)
    assertEquals(before.x1M, after.x1M, 0.0)
    assertEquals(before.x2M, after.x2M, 0.0)
  }
}
