package com.example.physics

import com.example.physics.wavepropagation.WavePropagationDirection
import com.example.physics.waves.DampingRegime
import com.example.physics.waves.DrivenNonlinearCi14Facade
import com.example.physics.waves.DuffingKindPreset
import com.example.physics.waves.OscillationSystemsCi14Facade
import com.example.physics.waves.SpringArrangementPreset
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Focused pure-JVM unit tests covering all 16 new CI-14 evaluations (W10-W12, W22-W26, W29-W35, W39). */
class OscillationCi14EngineTest {

  @Test
  fun w10_shmEnergy_conservesMechanicalEnergyAcrossTimeAndPosition() {
    val eval = OscillationSystemsCi14Facade.evaluateShmEnergy(
      massKg = 2.0,
      springConstantNPerM = 18.0,
      amplitudeM = 0.75,
      evalTimeS = 0.42,
    )
    val expectedTotal = 0.5 * 18.0 * 0.75 * 0.75
    assertEquals(expectedTotal, eval.maxEnergyJ, 1e-9)
    assertEquals(expectedTotal, eval.totalEnergyJ, 1e-9)
    assertEquals(eval.totalEnergyJ, eval.kineticEnergyJ + eval.potentialEnergyJ, 1e-9)
    eval.timeToKE.indices.forEach { idx ->
      val sum = eval.timeToKE[idx].second + eval.timeToPE[idx].second
      assertEquals(expectedTotal, sum, 1e-8)
      assertEquals(expectedTotal, eval.timeToTE[idx].second, 1e-8)
    }
    eval.xToPE.indices.forEach { idx ->
      assertEquals(expectedTotal, eval.xToPE[idx].second + eval.xToKE[idx].second, 1e-8)
    }
  }

  @Test
  fun w11_massSpringSystems_singleSeriesParallelMatchAnalyticalKeffAndPeriod() {
    val m = 2.0
    val k1 = 12.0
    val k2 = 24.0
    val single = OscillationSystemsCi14Facade.evaluateMassSpringSystem(SpringArrangementPreset.SINGLE, m, k1, k2)
    val series = OscillationSystemsCi14Facade.evaluateMassSpringSystem(SpringArrangementPreset.SERIES, m, k1, k2)
    val parallel = OscillationSystemsCi14Facade.evaluateMassSpringSystem(SpringArrangementPreset.PARALLEL, m, k1, k2)

    assertEquals(12.0, single.effectiveK, 1e-9)
    assertEquals(8.0, series.effectiveK, 1e-9)
    assertEquals(36.0, parallel.effectiveK, 1e-9)

    assertEquals(2.0 * PI * sqrt(m / 12.0), single.periodS, 1e-9)
    assertEquals(2.0 * PI * sqrt(m / 8.0), series.periodS, 1e-9)
    assertEquals(2.0 * PI * sqrt(m / 36.0), parallel.periodS, 1e-9)
    assertTrue(series.periodS > single.periodS && single.periodS > parallel.periodS)
  }

  @Test
  fun w12_verticalSpring_shiftsEquilibriumWithGButKeepsPeriodInvariant() {
    val earth = OscillationSystemsCi14Facade.evaluateVerticalSpring(massKg = 1.5, springConstantNPerM = 30.0, gravityMPerS2 = 9.81)
    val moon = OscillationSystemsCi14Facade.evaluateVerticalSpring(massKg = 1.5, springConstantNPerM = 30.0, gravityMPerS2 = 1.62)

    assertEquals(1.5 * 9.81 / 30.0, earth.staticExtensionM, 1e-9)
    assertEquals(1.5 * 1.62 / 30.0, moon.staticExtensionM, 1e-9)
    assertTrue(earth.staticExtensionM > moon.staticExtensionM)
    assertEquals(earth.periodS, moon.periodS, 1e-9)
    assertEquals(earth.periodHorizontalRefS, earth.periodS, 1e-9)
    assertEquals(-30.0 * earth.dispFromEquilibriumM, earth.netForceN, 1e-8)
  }

  @Test
  fun w22ToW24_dampedRegimes_classifyCorrectlyAndReportCharacteristicRoots() {
    val under = OscillationSystemsCi14Facade.evaluateDampedRegime(DampingRegime.UNDERDAMPED, zetaInput = 0.2)
    assertEquals(DampingRegime.UNDERDAMPED, under.regime)
    assertNull(under.slowRootPerS)
    assertNull(under.fastRootPerS)
    assertEquals(under.omega0RadPerS * sqrt(1.0 - 0.2 * 0.2), under.omegaDRadPerS, 1e-9)

    val crit = OscillationSystemsCi14Facade.evaluateDampedRegime(DampingRegime.CRITICALLY_DAMPED)
    assertEquals(DampingRegime.CRITICALLY_DAMPED, crit.regime)
    assertEquals(1.0, crit.zeta, 1e-9)
    assertEquals(-crit.omega0RadPerS, crit.slowRootPerS!!, 1e-9)
    assertEquals(-crit.omega0RadPerS, crit.fastRootPerS!!, 1e-9)

    val over = OscillationSystemsCi14Facade.evaluateDampedRegime(DampingRegime.OVERDAMPED, zetaInput = 2.0)
    assertEquals(DampingRegime.OVERDAMPED, over.regime)
    assertNotNull(over.slowRootPerS)
    assertNotNull(over.fastRootPerS)
    assertTrue(over.slowRootPerS!! < 0.0 && over.fastRootPerS!! < over.slowRootPerS!!)
    // Product of roots equals omega0^2
    assertEquals(over.omega0RadPerS * over.omega0RadPerS, over.slowRootPerS!! * over.fastRootPerS!!, 1e-8)
  }

  @Test
  fun w25_logDecrement_matchesFormulaAndRecoversZetaFromPeaks() {
    val eval = OscillationSystemsCi14Facade.evaluateLogDecrement(massKg = 1.0, springConstantNPerM = 16.0, zeta = 0.15)
    val expectedDelta = (2.0 * PI * 0.15) / sqrt(1.0 - 0.15 * 0.15)
    assertEquals(expectedDelta, eval.logDecrementDelta, 1e-9)
    assertEquals(0.15, eval.recoveredZetaFromPeaks, 1e-6)
    assertEquals(6, eval.peakPoints.size)
    assertTrue(eval.cyclesToHalfAmp > 0.0)
  }

  @Test
  fun w26_qualityFactor_matchesBandwidthAndEnergyLossConventions() {
    val z = 0.05
    val eval = OscillationSystemsCi14Facade.evaluateQualityFactor(massKg = 1.0, springConstantNPerM = 16.0, zeta = z)
    assertEquals(10.0, eval.qualityFactorQ, 1e-9)
    assertEquals(eval.omega0RadPerS / 10.0, eval.bandwidthDeltaOmega, 1e-9)
    assertTrue(eval.fractionalEnergyLossPerCycle > 0.0 && eval.fractionalEnergyLossPerCycle < 1.0)
    assertTrue(eval.resonanceBandwidthCurve.size >= 50)
  }

  @Test
  fun w29_resonanceCurves_shiftsPeakBelowOmega0ForLightDampingAndPeaksAtDcWhenOverCrit() {
    val light = DrivenNonlinearCi14Facade.evaluateResonanceCurves(massKg = 1.0, springConstantNPerM = 16.0, zeta = 0.25)
    val expectedResOmega = 4.0 * sqrt(1.0 - 2.0 * 0.25 * 0.25)
    assertNotNull(light.resonanceOmegaRadPerS)
    assertEquals(expectedResOmega, light.resonanceOmegaRadPerS!!, 1e-3)
    assertTrue(light.resonanceOmegaRadPerS!! < light.omega0RadPerS)

    val heavy = DrivenNonlinearCi14Facade.evaluateResonanceCurves(massKg = 1.0, springConstantNPerM = 16.0, zeta = 0.90)
    assertNull(heavy.resonanceOmegaRadPerS)
  }

  @Test
  fun w30_forcedPhaseDifference_crossesExactNinetyDegreesAtResonance() {
    val low = DrivenNonlinearCi14Facade.evaluateForcedPhaseDifference(driveRatio = 0.4)
    val atRes = DrivenNonlinearCi14Facade.evaluateForcedPhaseDifference(driveRatio = 1.0)
    val high = DrivenNonlinearCi14Facade.evaluateForcedPhaseDifference(driveRatio = 2.0)

    assertTrue(low.phaseLagDeg < 45.0)
    assertEquals(90.0, atRes.phaseLagDeg, 1e-6)
    assertTrue(high.phaseLagDeg > 135.0 && high.phaseLagDeg < 180.0)
  }

  @Test
  fun w31_mechanicalImpedance_minimizesMagnitudeAndMaximizesPowerAtOmega0() {
    val atRes = DrivenNonlinearCi14Facade.evaluateMechanicalImpedance(
      massKg = 1.0,
      springConstantNPerM = 16.0,
      dampingB = 2.0,
      driveOmegaRadPerS = 4.0,
      forceAmplitudeN = 12.0,
    )
    assertEquals(0.0, atRes.netReactance, 1e-9)
    assertEquals(2.0, atRes.impedanceMag, 1e-9)
    assertEquals(0.0, atRes.impedancePhaseDeg, 1e-9)
    assertEquals(6.0, atRes.velocityAmpMPerS, 1e-9)
    assertEquals(36.0, atRes.avgPowerW, 1e-9)

    val offRes = DrivenNonlinearCi14Facade.evaluateMechanicalImpedance(
      massKg = 1.0,
      springConstantNPerM = 16.0,
      dampingB = 2.0,
      driveOmegaRadPerS = 6.0,
      forceAmplitudeN = 12.0,
    )
    assertTrue(offRes.impedanceMag > atRes.impedanceMag)
    assertTrue(offRes.avgPowerW < atRes.avgPowerW)
  }

  @Test
  fun w32_parametricResonance_detectsPrimaryTongueInstabilityViaFloquetTrace() {
    val unstable = DrivenNonlinearCi14Facade.evaluateParametricResonance(
      omega0RadPerS = 2.0,
      pumpRatio = 2.0,
      modulationDepthH = 0.35,
      dampingZeta = 0.02,
    )
    val stable = DrivenNonlinearCi14Facade.evaluateParametricResonance(
      omega0RadPerS = 2.0,
      pumpRatio = 2.0,
      modulationDepthH = 0.0,
      dampingZeta = 0.05,
    )
    assertTrue(unstable.isUnstable)
    assertFalse(stable.isUnstable)
    assertTrue(unstable.stabilityGrid.any { it.third })
    assertTrue(unstable.stabilityGrid.any { !it.third })
  }

  @Test
  fun w33_nonlinearOscillations_shiftsPeriodHardeningShorterSofteningLongerWithLowEnergyDrift() {
    val hardening = DrivenNonlinearCi14Facade.evaluateNonlinearOscillation(omega0RadPerS = 2.0, betaCubic = 3.0, amplitudeM = 1.1)
    val softening = DrivenNonlinearCi14Facade.evaluateNonlinearOscillation(omega0RadPerS = 2.0, betaCubic = -0.8, amplitudeM = 1.1)

    assertTrue(hardening.estimatedNonlinearPeriodS < hardening.linearPeriodS)
    assertTrue(softening.estimatedNonlinearPeriodS > softening.linearPeriodS)
    assertTrue(hardening.energyDriftRel < 0.01)
    assertTrue(softening.energyDriftRel < 0.01)
  }

  @Test
  fun w34_duffingOscillator_producesBoundedResponsesAcrossAllPresets() {
    DuffingKindPreset.entries.forEach { preset ->
      val eval = DrivenNonlinearCi14Facade.evaluateDuffingOscillator(kind = preset)
      assertTrue(eval.peakDisplacement.isFinite() && eval.peakDisplacement > 0.0 && eval.peakDisplacement <= 4.0)
      assertTrue(eval.rmsDisplacement.isFinite() && eval.rmsDisplacement <= eval.peakDisplacement)
      assertTrue(eval.phasePortrait.isNotEmpty())
      assertTrue(eval.potentialCurve.isNotEmpty())
    }
  }

  @Test
  fun w35_chaoticOscillator_distinguishesPeriodicAndSensitiveRegimes() {
    val periodic = DrivenNonlinearCi14Facade.evaluateChaoticOscillator(driveGamma = 0.22)
    val chaotic = DrivenNonlinearCi14Facade.evaluateChaoticOscillator(driveGamma = 0.39)

    assertTrue(periodic.poincarePoints.isNotEmpty())
    assertTrue(chaotic.poincarePoints.isNotEmpty())
    assertTrue(chaotic.finalLogSeparation > periodic.finalLogSeparation)
    assertTrue(abs(chaotic.finalLogSeparation).isFinite())
    assertTrue(chaotic.scopeNote.contains("not a formal proof"))
  }

  @Test
  fun w39_progressiveWave_preservesWaveSpeedDirectionAndParticleSpeed() {
    val right = OscillationSystemsCi14Facade.evaluateProgressiveWave(
      amplitudeM = 0.6,
      wavelengthM = 4.0,
      frequencyHz = 0.5,
      direction = WavePropagationDirection.RIGHT,
      evalTimeS = 0.5,
      probe1XM = 1.0,
      probe2XM = 2.0,
    )
    val left = OscillationSystemsCi14Facade.evaluateProgressiveWave(
      amplitudeM = 0.6,
      wavelengthM = 4.0,
      frequencyHz = 0.5,
      direction = WavePropagationDirection.LEFT,
      evalTimeS = 0.5,
    )

    assertEquals(2.0, right.waveSpeedMPerS, 1e-9)
    assertEquals(2.0, right.signedVelocityMPerS, 1e-9)
    assertEquals(-2.0, left.signedVelocityMPerS, 1e-9)
    assertEquals(0.6 * 2.0 * PI * 0.5, right.maxParticleSpeedMPerS, 1e-9)
    assertEquals(PI / 2.0, abs(right.wrappedPhaseDiffRad), 1e-6)
  }
}
