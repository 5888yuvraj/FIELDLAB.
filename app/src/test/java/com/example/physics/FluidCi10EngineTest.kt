package com.example.physics

import com.example.physics.fluids.BuoyancyRegime
import com.example.physics.fluids.DuctShapePreset
import com.example.physics.fluids.FloatingObjectPreset
import com.example.physics.fluids.FlowRegime
import com.example.physics.fluids.FluidConstants
import com.example.physics.fluids.FluidDynamicsFacade
import com.example.physics.fluids.FluidResult
import com.example.physics.fluids.FluidStaticsBuoyancyFacade
import com.example.physics.fluids.FluidSubstancePreset
import com.example.physics.fluids.ManometerKind
import com.example.physics.fluids.StreamlineFlowPreset
import com.example.physics.fluids.UnsteadyFieldPreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * Pure JVM unit tests for CI-10 facades:
 * - [FluidStaticsBuoyancyFacade] (`F9–F16`)
 * - [FluidDynamicsFacade] (`F17–F28`)
 */
class FluidCi10EngineTest {

  private fun <T> unwrap(res: FluidResult<T>): T = when (res) {
    is FluidResult.Ok -> res.value
    is FluidResult.Err -> throw AssertionError("Expected Ok but got Err(${res.failure})")
  }

  // ---- F9: Atmospheric pressure ----
  @Test
  fun f9_atmosphericPressure_matchesIsaSeaLevelTropopauseAndHydrostaticCheck() {
    val sea = unwrap(FluidStaticsBuoyancyFacade.evaluateAtmosphericPressure(altitudeM = 0.0))
    assertEquals(FluidConstants.ATM_PA, sea.absoluteAtmPressurePa, 1.0)
    assertEquals(288.15, sea.temperatureK, 1e-2)
    assertEquals(1.0, sea.pressureRatioP0, 1e-4)
    assertEquals(760.0, sea.pressureMmHg, 0.2)
    assertEquals(sea.absoluteAtmPressurePa, sea.hydrostaticCheckPa, 250.0)
    assertTrue(sea.layerLabel.contains("Troposphere"))

    val trop = unwrap(FluidStaticsBuoyancyFacade.evaluateAtmosphericPressure(altitudeM = 11_000.0))
    assertEquals(216.65, trop.temperatureK, 1e-2)
    assertEquals(22_632.0, trop.absoluteAtmPressurePa, 120.0)

    val strat = unwrap(FluidStaticsBuoyancyFacade.evaluateAtmosphericPressure(altitudeM = 16_000.0))
    assertTrue(strat.absoluteAtmPressurePa < trop.absoluteAtmPressurePa)
    assertEquals(216.65, strat.temperatureK, 1e-2)
    assertTrue(strat.layerLabel.contains("Stratosphere"))

    assertTrue(FluidStaticsBuoyancyFacade.evaluateAtmosphericPressure(altitudeM = -10.0) is FluidResult.Err)
    assertTrue(FluidStaticsBuoyancyFacade.evaluateAtmosphericPressure(altitudeM = 25_000.0) is FluidResult.Err)
  }

  // ---- F10: Manometers ----
  @Test
  fun f10_manometers_verifySignConventionsInclinedAndMultiFluid() {
    val pos = unwrap(FluidStaticsBuoyancyFacade.evaluateManometer(
      kind = ManometerKind.OPEN_U_TUBE,
      manometerFluid = FluidSubstancePreset.MERCURY,
      readingLengthM = 0.2,
    ))
    assertTrue(pos.deltaPPa > 0.0)
    assertTrue(pos.signInterpretation.contains("P_A > P_B"))
    assertEquals(FluidSubstancePreset.MERCURY.properties.densityKgM3 * FluidConstants.G0 * 0.2, pos.deltaPPa, 1e-2)

    val neg = unwrap(FluidStaticsBuoyancyFacade.evaluateManometer(
      kind = ManometerKind.OPEN_U_TUBE,
      manometerFluid = FluidSubstancePreset.MERCURY,
      readingLengthM = -0.15,
    ))
    assertTrue(neg.deltaPPa < 0.0)
    assertTrue(neg.signInterpretation.contains("P_A < P_B"))

    val inc = unwrap(FluidStaticsBuoyancyFacade.evaluateManometer(
      kind = ManometerKind.INCLINED_U_TUBE,
      manometerFluid = FluidSubstancePreset.FRESH_WATER,
      readingLengthM = 0.4,
      inclinationDeg = 30.0,
    ))
    assertEquals(0.2, inc.verticalHeadM, 1e-6)
    assertEquals(FluidSubstancePreset.FRESH_WATER.properties.densityKgM3 * FluidConstants.G0 * 0.2, inc.deltaPPa, 1e-2)

    val diff = unwrap(FluidStaticsBuoyancyFacade.evaluateManometer(
      kind = ManometerKind.DIFFERENTIAL_MULTI_FLUID,
      manometerFluid = FluidSubstancePreset.MERCURY,
      processFluid = FluidSubstancePreset.FRESH_WATER,
      readingLengthM = 0.25,
      processColumnOffsetM = 0.15,
    ))
    val expectedDiff = (FluidSubstancePreset.MERCURY.properties.densityKgM3 - FluidSubstancePreset.FRESH_WATER.properties.densityKgM3) * FluidConstants.G0 * 0.25
    assertEquals(expectedDiff, diff.deltaPPa, 1e-2)
  }

  // ---- F11–F14: Buoyancy, Archimedes, Floating/Sinking, Apparent Weight ----
  @Test
  fun f11ToF14_buoyancyArchimedesFlotationAndApparentWeight() {
    val arch = unwrap(FluidStaticsBuoyancyFacade.evaluateArchimedes(
      objectPreset = FloatingObjectPreset.ALUMINUM,
      fluidPreset = FluidSubstancePreset.FRESH_WATER,
      submergedFractionInput = 0.8,
    ))
    assertEquals(0.0, arch.buoyancyMinusDisplacedWeightN, 1e-6)
    assertEquals(0.0, arch.principleResidualPct, 1e-6)

    val ice = unwrap(FluidStaticsBuoyancyFacade.evaluateFloatingSinking(
      objectPreset = FloatingObjectPreset.ICE,
      fluidPreset = FluidSubstancePreset.FRESH_WATER,
    ))
    assertEquals(BuoyancyRegime.FLOATS, ice.base.regime)
    assertEquals(917.0 / FluidSubstancePreset.FRESH_WATER.properties.densityKgM3, ice.equilibriumDraftFraction, 1e-4)
    assertTrue(ice.initialAccelerationMPerS2 > 0.0)

    val neutral = unwrap(FluidStaticsBuoyancyFacade.evaluateFloatingSinking(
      objectPreset = FloatingObjectPreset.NEUTRAL_SUB,
      fluidPreset = FluidSubstancePreset.FRESH_WATER,
    ))
    assertEquals(BuoyancyRegime.NEUTRAL, neutral.base.regime)

    val steel = unwrap(FluidStaticsBuoyancyFacade.evaluateApparentWeight(
      objectPreset = FloatingObjectPreset.STEEL,
      fluidPreset = FluidSubstancePreset.FRESH_WATER,
      submergedFractionInput = 1.0,
    ))
    assertEquals(BuoyancyRegime.SINKS, steel.base.regime)
    assertEquals(steel.trueWeightN - steel.buoyantForceN, steel.apparentWeightN, 1e-6)
    assertTrue(steel.weightReductionPct > 10.0 && steel.weightReductionPct < 20.0)

    // Floating object clamped apparent weight == 0 on a resting scale
    val cork = unwrap(FluidStaticsBuoyancyFacade.evaluateApparentWeight(
      objectPreset = FloatingObjectPreset.CORK,
      fluidPreset = FluidSubstancePreset.FRESH_WATER,
      submergedFractionInput = 1.0,
    ))
    assertEquals(0.0, cork.apparentWeightN, 1e-9)
    assertTrue(cork.signedNetDownN < 0.0)
  }

  // ---- F15–F16: Centre of Buoyancy & Stability ----
  @Test
  fun f15AndF16_centreOfBuoyancyAndMetacentricStabilityWarnings() {
    val stable = unwrap(FluidStaticsBuoyancyFacade.evaluateFloatingStability(
      beamM = 4.0,
      hullDepthM = 2.0,
      draftM = 0.85,
      lengthM = 10.0,
      kgHeightM = 0.95,
      heelAngleDeg = 8.0,
    ))
    assertTrue(stable.base.stability.metacentricHeightGmM > 0.0)
    assertTrue(stable.rightingMomentNm > 0.0)
    assertTrue(stable.isSmallAngleValid)
    assertNull(stable.warningNote)
    assertEquals(0.425, stable.base.kbHeightM, 1e-6)
    assertTrue(stable.base.bLateralShiftM > 0.0)

    val largeAngle = unwrap(FluidStaticsBuoyancyFacade.evaluateFloatingStability(heelAngleDeg = 22.0))
    assertFalse(largeAngle.isSmallAngleValid)
    assertNotNull(largeAngle.warningNote)
    assertTrue(largeAngle.warningNote!!.contains("15°"))

    val unstable = unwrap(FluidStaticsBuoyancyFacade.evaluateFloatingStability(
      beamM = 2.0,
      hullDepthM = 3.0,
      draftM = 1.2,
      lengthM = 8.0,
      kgHeightM = 2.5,
      heelAngleDeg = 6.0,
    ))
    assertTrue(unstable.base.stability.metacentricHeightGmM < 0.0)
    assertTrue(unstable.rightingMomentNm < 0.0)
    assertNotNull(unstable.warningNote)
    assertTrue(unstable.warningNote!!.contains("Negative GM"))
  }

  // ---- F17–F20: Streamlines, Pathlines, Streaklines, Steady/Unsteady ----
  @Test
  fun f17ToF20_flowKinematicsAndSteadyCoincidence() {
    val streams = unwrap(FluidDynamicsFacade.evaluateStreamlines(preset = StreamlineFlowPreset.CYLINDER))
    assertTrue(streams.streamlines.size >= 6)
    assertNotNull(streams.obstacleRadiusM)
    assertTrue(streams.sampleVectors.isNotEmpty())

    val steadyPath = unwrap(FluidDynamicsFacade.evaluatePathlines(oscillationAmpV = 0.0))
    assertTrue(steadyPath.isSteady)
    val unsteadyPath = unwrap(FluidDynamicsFacade.evaluatePathlines(oscillationAmpV = 1.0))
    assertFalse(unsteadyPath.isSteady)
    assertTrue(unsteadyPath.pathlines.isNotEmpty())

    val steadyStreak = unwrap(FluidDynamicsFacade.evaluateStreaklines(oscillationAmpV = 0.0))
    assertTrue(steadyStreak.allThreeCoincide)
    // In steady uniform horizontal flow (ampV == 0), y stays 0 for all three loci.
    assertTrue(steadyStreak.streakline.all { abs(it.y) < 1e-6 })
    assertTrue(steadyStreak.referencePathline.all { abs(it.y) < 1e-6 })
    assertTrue(steadyStreak.instantStreamline.all { abs(it.y) < 1e-6 })

    val unsteadyStreak = unwrap(FluidDynamicsFacade.evaluateStreaklines(
      preset = UnsteadyFieldPreset.OSCILLATING_CROSSFLOW,
      oscillationAmpV = 1.1,
      currentTimeS = 3.2,
    ))
    assertFalse(unsteadyStreak.allThreeCoincide)
    val maxStreakY = unsteadyStreak.streakline.maxOf { abs(it.y) }
    assertTrue(maxStreakY > 0.1)

    val su = unwrap(FluidDynamicsFacade.evaluateSteadyUnsteady(
      preset = UnsteadyFieldPreset.TRAVELLING_WAVE,
      baseSpeedU = 1.5,
      ampV = 0.9,
      omegaRadS = 2.0,
      timeS = 0.0,
      probeX = 0.0,
    ))
    assertEquals(1.5, su.steadySpeedMPerS, 1e-6)
    assertEquals(1.8, su.localAccelY, 1e-6) // A * omega * cos(0)
    assertTrue(su.convectiveAccelY < 0.0)
  }

  // ---- F21–F24: Laminar, Turbulent, Compressible, Incompressible ----
  @Test
  fun f21ToF24_regimesAndCompressibilityThresholds() {
    val lam = unwrap(FluidDynamicsFacade.evaluateLaminarFlow(
      fluid = FluidSubstancePreset.GLYCERIN,
      pipeDiameterM = 0.04,
      meanVelocityMPerS = 0.8,
    ))
    assertEquals(FlowRegime.LAMINAR, lam.regime)
    assertTrue(lam.reynoldsNumber < 2300.0)
    assertEquals(1.6, lam.maxCenterlineSpeedMPerS, 1e-6)
    assertNull(lam.assumptionWarning)

    val lamInvalid = unwrap(FluidDynamicsFacade.evaluateLaminarFlow(
      fluid = FluidSubstancePreset.FRESH_WATER,
      pipeDiameterM = 0.1,
      meanVelocityMPerS = 3.0,
    ))
    assertTrue(lamInvalid.reynoldsNumber > 2300.0)
    assertNotNull(lamInvalid.assumptionWarning)

    val turb = unwrap(FluidDynamicsFacade.evaluateTurbulentFlow(
      fluid = FluidSubstancePreset.FRESH_WATER,
      pipeDiameterM = 0.08,
      meanVelocityMPerS = 2.2,
    ))
    assertEquals(FlowRegime.TURBULENT, turb.regime)
    assertTrue(turb.frictionFactor in 0.01..0.06)
    assertNull(turb.assumptionWarning)
    assertTrue(turb.scopeNote.contains("NOT validated DNS/LES/CFD"))

    val sub = unwrap(FluidDynamicsFacade.evaluateCompressibleFlow(mach = 0.6))
    assertNull(sub.normalShock)
    assertTrue(sub.regimeLabel.contains("SUBSONIC"))

    val sup = unwrap(FluidDynamicsFacade.evaluateCompressibleFlow(mach = 2.0))
    assertNotNull(sup.normalShock)
    assertTrue(sup.normalShock!!.m2 < 1.0)
    assertTrue(sup.normalShock!!.p2OverP1 > 1.0)

    val incOk = unwrap(FluidDynamicsFacade.evaluateIncompressibleFlow(fluid = FluidSubstancePreset.AIR, speedMPerS = 50.0))
    assertTrue(incOk.isIncompressibleValid)
    assertTrue(incOk.machNumber < 0.3)

    val incBad = unwrap(FluidDynamicsFacade.evaluateIncompressibleFlow(fluid = FluidSubstancePreset.AIR, speedMPerS = 220.0))
    assertFalse(incBad.isIncompressibleValid)
    assertNotNull(incBad.warningNote)
  }

  // ---- F25–F28: Continuity, Volume Flow Rate, Mass Flow Rate, Bernoulli ----
  @Test
  fun f25ToF28_conservationFlowRatesAndBernoulli() {
    val cont = unwrap(FluidDynamicsFacade.evaluateContinuity(
      area1M2 = 0.08,
      area2M2 = 0.02,
      velocity1MPerS = 1.5,
      density1KgM3 = 1.2,
      density2KgM3 = 2.4,
    ))
    assertEquals(3.0, cont.velocity2MPerS, 1e-6)
    assertEquals(0.0, cont.massResidualKgPerS, 1e-9)

    val qCirc = unwrap(FluidDynamicsFacade.evaluateVolumeFlowRate(
      ductShape = DuctShapePreset.CIRCULAR,
      dim1M = 0.2,
      meanVelocityMPerS = 2.0,
    ))
    assertEquals(qCirc.qM3PerS * 1_000.0, qCirc.qLPerS, 1e-6)
    assertEquals(qCirc.qM3PerS * 60_000.0, qCirc.qLPerMin, 1e-6)
    assertEquals(qCirc.qM3PerS * 3_600.0, qCirc.qM3PerHr, 1e-6)

    val mDot = unwrap(FluidDynamicsFacade.evaluateMassFlowRate(
      density1KgM3 = 1.2,
      area1M2 = 0.25,
      velocity1MPerS = 10.0,
      density2KgM3 = 2.4,
      area2M2 = 0.25,
    ))
    assertEquals(3.0, mDot.massFlowKgPerS, 1e-6)
    assertEquals(0.0, mDot.conservationResidualPct, 1e-6)
    assertEquals(mDot.q1M3PerS / 2.0, mDot.q2M3PerS, 1e-6)

    val bIdeal = unwrap(FluidDynamicsFacade.evaluateBernoulli(headLossM = 0.0))
    assertEquals(bIdeal.result.totalHead1M, bIdeal.result.totalHead2M, 1e-6)
    assertTrue(bIdeal.result.staticPressure2Pa < bIdeal.p1Pa)

    val bLoss = unwrap(FluidDynamicsFacade.evaluateBernoulli(headLossM = 2.0))
    assertEquals(bIdeal.result.totalHead1M - 2.0, bLoss.result.totalHead2M, 1e-6)
    assertNotNull(bLoss.warningNote)

    assertTrue(FluidDynamicsFacade.evaluateBernoulli(area1M2 = 0.0) is FluidResult.Err)
    assertTrue(FluidDynamicsFacade.evaluateBernoulli(headLossM = -1.0) is FluidResult.Err)
  }
}
