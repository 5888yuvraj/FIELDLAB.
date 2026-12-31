package com.example.physics

import com.example.physics.fluids.*
import org.junit.Assert.*
import org.junit.Test

class FluidFundamentalsEngineTest {

  @Test
  fun f1_statesOfMatter_distinguishesSolidFromFluid() {
    val solid = (FluidFundamentalsFacade.evaluateStatesOfMatter(MatterSamplePreset.STEEL_SOLID) as FluidResult.Ok).value
    val water = (FluidFundamentalsFacade.evaluateStatesOfMatter(MatterSamplePreset.WATER_LIQUID, shearRateSInv = 100.0) as FluidResult.Ok).value
    val air = (FluidFundamentalsFacade.evaluateStatesOfMatter(MatterSamplePreset.AIR_GAS) as FluidResult.Ok).value
    assertFalse(solid.preset.isFluid)
    assertTrue(water.preset.isFluid)
    assertTrue(water.fluidShearStressPa > 0.0)
    assertTrue(air.compressibilityPerPa > water.compressibilityPerPa)
    assertTrue(FluidFundamentalsFacade.evaluateStatesOfMatter(shearRateSInv = -5.0) is FluidResult.Err)
  }

  @Test
  fun f2_density_siValueAndConversions() {
    val e = (FluidFundamentalsFacade.evaluateDensity(massKg = 2.7, volumeM3 = 0.001, stratified = false) as FluidResult.Ok).value
    assertEquals(2700.0, e.densityKgM3, 1e-6)
    assertEquals(2.7, e.densityGPerCm3, 1e-6)
    assertEquals(168.555, e.densityLbPerFt3, 0.05)
    assertTrue(FluidFundamentalsFacade.evaluateDensity(volumeM3 = 0.0) is FluidResult.Err)
    assertTrue(FluidFundamentalsFacade.evaluateDensity(massKg = -1.0) is FluidResult.Err)
  }

  @Test
  fun f3_relativeDensity_predictsFlotationAndRejectsNonPositive() {
    val oak = (FluidFundamentalsFacade.evaluateRelativeDensity(750.0, 1000.0) as FluidResult.Ok).value
    assertEquals(0.75, oak.relativeDensity, 1e-6)
    assertTrue(oak.floatsInReference)
    assertEquals(0.75, oak.submergedFractionIfFloating!!, 1e-6)

    val iron = (FluidFundamentalsFacade.evaluateRelativeDensity(7874.0, 1000.0) as FluidResult.Ok).value
    assertFalse(iron.floatsInReference)
    assertNull(iron.submergedFractionIfFloating)
    assertTrue(FluidFundamentalsFacade.evaluateRelativeDensity(0.0, 1000.0) is FluidResult.Err)
  }

  @Test
  fun f4_pressure_separatesGaugeAndAbsoluteAndUnitConversions() {
    val e = (FluidFundamentalsFacade.evaluatePressure(1000.0, 0.01) as FluidResult.Ok).value
    assertEquals(100_000.0, e.gaugePressurePa, 1e-4)
    assertEquals(100.0, e.pressureKPa, 1e-4)
    assertEquals(1.0, e.pressureBar, 1e-4)
    assertEquals(FluidConstants.ATM_PA + 100_000.0, e.absolutePressurePa, 1e-3)
    assertTrue(FluidFundamentalsFacade.evaluatePressure(100.0, 0.0) is FluidResult.Err)
  }

  @Test
  fun f5_hydrostaticPressure_singleAndMultiLayerReuseEf8() {
    val single = (FluidFundamentalsFacade.evaluateHydrostaticPressure(FluidSubstancePreset.FRESH_WATER, 10.0, 10.0) as FluidResult.Ok).value
    val ef8Ref = (FluidMechanicsEngine.hydrostaticPressure(FluidConstants.WATER_DENSITY_20C_KG_M3, 10.0) as FluidResult.Ok).value
    assertEquals(ef8Ref, single.absolutePressureAtQueryPa, 1e-6)

    val multi = (FluidFundamentalsFacade.evaluateHydrostaticPressure(
      layer1 = FluidSubstancePreset.OLIVE_OIL,
      layer1DepthM = 2.0,
      queryDepthM = 5.0,
      layer2 = FluidSubstancePreset.FRESH_WATER,
      layer2DepthM = 4.0,
    ) as FluidResult.Ok).value
    assertEquals(2, multi.layers.size)
    assertTrue(multi.gaugePressureAtQueryPa > multi.layers[0].bottomGaugePa)
  }

  @Test
  fun f6_pressureWithDepth_matchesF5Directly() {
    val comp = (FluidFundamentalsFacade.evaluatePressureWithDepth(
      FluidSubstancePreset.FRESH_WATER,
      FluidSubstancePreset.SEAWATER,
      maxDepthM = 20.0,
      queryDepthM = 10.0,
    ) as FluidResult.Ok).value
    val f5Fresh = (FluidFundamentalsFacade.evaluateHydrostaticPressure(FluidSubstancePreset.FRESH_WATER, 20.0, 10.0) as FluidResult.Ok).value
    assertEquals(f5Fresh.gaugePressureAtQueryPa, comp.primary.gaugePressureAtQueryPa, 1e-9)
    assertTrue(comp.secondary.gaugePressureAtQueryPa > comp.primary.gaugePressureAtQueryPa)
    assertTrue(comp.ratioAtQuery > 1.0)
  }

  @Test
  fun f7_pascalsLaw_conservesVolumeAndMatchesEf8() {
    val e = (FluidFundamentalsFacade.evaluatePascalLaw(250.0, 0.01, 0.10, 0.20, 1.0) as FluidResult.Ok).value
    assertEquals(25_000.0, e.transmittedPressurePa, 1e-6)
    assertEquals(2_500.0, e.idealOutputForceN, 1e-6)
    assertEquals(0.02, e.outputDisplacementM, 1e-9)
    assertEquals(0.0, e.volumeConservationErrorM3, 1e-12)
    assertTrue(FluidFundamentalsFacade.evaluatePascalLaw(efficiency = 0.2) is FluidResult.Err)
  }

  @Test
  fun f8_hydraulicPress_reusesF7AndTracksWorkConservation() {
    val press = (FluidFundamentalsFacade.evaluateHydraulicPress(300.0, 0.01, 0.20, 0.15, 4, 0.90) as FluidResult.Ok).value
    val f7 = (FluidFundamentalsFacade.evaluatePascalLaw(300.0, 0.01, 0.20, 0.15, 0.90) as FluidResult.Ok).value
    assertEquals(f7.actualOutputForceN, press.base.actualOutputForceN, 1e-9)
    assertEquals(20.0, press.base.idealMechanicalAdvantage, 1e-9)
    assertEquals(18.0, press.actualMechanicalAdvantage, 1e-9)
    assertEquals(press.totalInputWorkJ * 0.90, press.totalUsefulOutputWorkJ, 1e-6)
    assertTrue(press.energyLossJ > 0.0)
    assertTrue(FluidFundamentalsFacade.evaluateHydraulicPress(strokeCount = 0) is FluidResult.Err)
  }
}
