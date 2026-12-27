package com.example.physics.waves

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class WaveEquationEngineTest {

  @Test
  fun cflUnstableConfig_isFlaggedAndRejectedWithoutCorruptingState() {
    val unstable = WaveEquationConfig.travelingGaussian(cflFactor = 1.25, gridSegments = 80)
    assertFalse(unstable.isCflStable)
    assertTrue(unstable.courantNumber > 1.0)

    val engine = WaveEquationEngine(unstable)
    val initialSnap = engine.snapshot()
    val status = engine.step()
    assertEquals(WaveEquationStepStatus.REJECTED_CFL_UNSTABLE, status)
    assertEquals(0L, engine.stepCount)
    assertEquals(0.0, engine.timeSeconds, 0.0)
    assertEquals(initialSnap.numericalDisplacementM.toList(), engine.snapshot().numericalDisplacementM.toList())
  }

  @Test
  fun magicCourantOne_matchesExactStandingWaveAndHasZeroDispersionGrowth() {
    // At r = c Δt / Δx = 1.0 with v₀ = 0 (standing wave), the 2nd-order startup equals cos(kΔx) = cos(ωΔt),
    // yielding machine-precision exact nodal values on every subsequent CTCS step.
    val standingCfg = WaveEquationConfig.standingWave(cflFactor = 1.0, gridSegments = 64)
    assertTrue(standingCfg.isCflStable)
    assertEquals(1.0, standingCfg.courantNumber, 1e-12)
    assertTrue(standingCfg.hasAnalyticalReference)

    val standingEngine = WaveEquationEngine(standingCfg)
    repeat(40) {
      assertEquals(WaveEquationStepStatus.ADVANCED, standingEngine.step())
    }
    val standingSnap = standingEngine.snapshot()
    assertTrue(standingSnap.errorMetrics.hasReference)
    assertEquals(0.0, standingSnap.errorMetrics.maxAbsErrorM, 1e-12)
    assertEquals(0.0, standingSnap.errorMetrics.rmseM, 1e-12)

    // With v₀ ≠ 0 (traveling sine), the Taylor u¹ startup introduces a small O(Δt³) error that does not grow with dispersion.
    val sineEngine = WaveEquationEngine(WaveEquationConfig.sinusoidalTraveling(cflFactor = 1.0, gridSegments = 64))
    repeat(10) { assertEquals(WaveEquationStepStatus.ADVANCED, sineEngine.step()) }
    val errAt10 = sineEngine.snapshot().errorMetrics.maxAbsErrorM
    repeat(90) { assertEquals(WaveEquationStepStatus.ADVANCED, sineEngine.step()) }
    val errAt100 = sineEngine.snapshot().errorMetrics.maxAbsErrorM
    assertTrue("Expected small startup error (< 0.01), got $errAt100", errAt100 < 0.01)
    assertTrue("Expected no dispersive error growth at r=1 ($errAt100 vs $errAt10)", errAt100 <= errAt10 * 1.05 + 1e-6)
  }

  @Test
  fun gridRefinement_convergesTowardAnalyticalStandingWave() {
    // Compare coarse vs fine grid at identical physical time t = 0.8 s, r = 0.5.
    val coarseCfg = WaveEquationConfig.standingWave(cflFactor = 0.5, gridSegments = 20)
    val fineCfg = WaveEquationConfig.standingWave(cflFactor = 0.5, gridSegments = 80)

    val coarse = WaveEquationEngine(coarseCfg)
    val fine = WaveEquationEngine(fineCfg)

    // For c = 2, L = 8, r = 0.5: coarse dx = 0.4 -> dt = 0.1 (8 steps = 0.8 s), fine dx = 0.1 -> dt = 0.025 (32 steps = 0.8 s)
    repeat(8) { assertEquals(WaveEquationStepStatus.ADVANCED, coarse.step()) }
    repeat(32) { assertEquals(WaveEquationStepStatus.ADVANCED, fine.step()) }

    assertEquals(coarse.timeSeconds, fine.timeSeconds, 1e-12)
    val coarseErr = coarse.snapshot().errorMetrics.rmseM
    val fineErr = fine.snapshot().errorMetrics.rmseM
    assertTrue("Expected fine grid error ($fineErr) < coarse grid error ($coarseErr)", fineErr < coarseErr * 0.25)
  }

  @Test
  fun boundaryConditions_enforceFixedEndpointsAndPeriodicWrap() {
    val fixedEngine = WaveEquationEngine(WaveEquationConfig.fixedEndString(cflFactor = 0.8, gridSegments = 60))
    repeat(50) { assertEquals(WaveEquationStepStatus.ADVANCED, fixedEngine.step()) }
    val fixedSnap = fixedEngine.snapshot()
    assertEquals(0.0, fixedSnap.numericalDisplacementM.first(), 0.0)
    assertEquals(0.0, fixedSnap.numericalDisplacementM.last(), 0.0)
    assertTrue(fixedSnap.errorMetrics.rmseM < 0.02)

    val periodicEngine = WaveEquationEngine(WaveEquationConfig.periodicWave(cflFactor = 0.9, gridSegments = 80))
    repeat(40) { assertEquals(WaveEquationStepStatus.ADVANCED, periodicEngine.step()) }
    val perSnap = periodicEngine.snapshot()
    assertNotNull(perSnap.analyticalDisplacementM)
    assertTrue(perSnap.errorMetrics.rmseM < 0.02)
  }

  @Test
  fun mismatchingBoundaryAndTravelingSine_reportsNoAnalyticalReference() {
    val cfg = WaveEquationConfig.sinusoidalTraveling().copy(boundary = WaveEquationBoundary.FIXED)
    assertFalse(cfg.hasAnalyticalReference)
    val engine = WaveEquationEngine(cfg)
    assertNull(engine.evaluateAnalytical(2.0, 0.0))
    assertFalse(engine.snapshot().errorMetrics.hasReference)
  }

  @Test
  fun energyRemainsBoundedAndEvolutionIsDeterministic() {
    val cfg = WaveEquationConfig.standingWave(cflFactor = 0.8, gridSegments = 64)
    val e1 = WaveEquationEngine(cfg)
    val e2 = WaveEquationEngine(cfg)
    val e0 = e1.computeEnergy().totalEnergy
    assertTrue(e0 > 0.0)

    repeat(120) {
      assertEquals(WaveEquationStepStatus.ADVANCED, e1.step())
      assertEquals(WaveEquationStepStatus.ADVANCED, e2.step())
      val drift = abs(e1.computeEnergy().relativeDrift)
      assertTrue("Unexpectedly large energy drift: $drift", drift < 0.08)
    }

    assertEquals(e1.timeSeconds, e2.timeSeconds, 0.0)
    assertEquals(e1.snapshot().numericalDisplacementM.toList(), e2.snapshot().numericalDisplacementM.toList())
  }

  @Test
  fun invalidConfigurations_throwIllegalArgumentException() {
    val badBuilders = listOf(
      { WaveEquationConfig(domainLengthM = 0.0) },
      { WaveEquationConfig(waveSpeedMPerS = -2.0) },
      { WaveEquationConfig(gridSegments = 4) },
      { WaveEquationConfig(timeStepSeconds = Double.NaN) },
      { WaveEquationConfig(amplitudeM = -1.0) },
      { WaveEquationConfig(pulseWidthM = 0.0) },
      { WaveEquationConfig(harmonicNumber = 0) },
    )
    for (build in badBuilders) {
      var threw = false
      try {
        build()
      } catch (_: IllegalArgumentException) {
        threw = true
      }
      assertTrue("Expected IllegalArgumentException", threw)
    }
  }
}
