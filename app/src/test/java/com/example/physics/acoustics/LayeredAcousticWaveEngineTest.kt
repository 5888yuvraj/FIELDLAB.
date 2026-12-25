package com.example.physics.acoustics

import com.example.physics.MAX_INTERNAL_SUBSTEPS
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class LayeredAcousticWaveEngineTest {

  private fun assertThrowsIllegalArgument(block: () -> Unit) {
    var threw = false
    try {
      block()
    } catch (_: IllegalArgumentException) {
      threw = true
    }
    assertTrue("Expected IllegalArgumentException", threw)
  }

  private fun twoLayerDuct(
    rho1: Double = 1.2,
    c1: Double = 340.0,
    n1: Int = 160,
    rho2: Double = 4.8,
    c2: Double = 340.0,
    n2: Int = 160,
    length: Double = 4.0,
    area: Double = 0.04,
    bc: AcousticBoundaryConditions = AcousticBoundaryConditions.RIGID_RIGID,
  ): LayeredAcousticDuctParameters = LayeredAcousticDuctParameters(
    lengthMeters = length,
    crossSectionAreaM2 = area,
    cellCount = n1 + n2,
    layers = listOf(
      AcousticLayer(n1, rho1, c1, "Medium 1"),
      AcousticLayer(n2, rho2, c2, "Medium 2"),
    ),
    boundaryConditions = bc,
  )

  @Test
  fun test01_materialAndLayerValidationAndDefensiveCopies() {
    assertThrowsIllegalArgument { AcousticLayer(0, 1.2, 340.0) }
    assertThrowsIllegalArgument { AcousticLayer(10, 0.0, 340.0) }
    assertThrowsIllegalArgument { AcousticLayer(10, -1.2, 340.0) }
    assertThrowsIllegalArgument { AcousticLayer(10, Double.NaN, 340.0) }
    assertThrowsIllegalArgument { AcousticLayer(10, 1.2, Double.POSITIVE_INFINITY) }
    assertThrowsIllegalArgument { AcousticLayer(10, 1e200, 1e200) } // K and Z overflow
    assertThrowsIllegalArgument { AcousticLayer(10, 1e160, 1e100) } // K overflows

    // Layer count bounds (2..4) and exact sum == N.
    assertThrowsIllegalArgument {
      LayeredAcousticDuctParameters(1.0, 0.04, 20, listOf(AcousticLayer(20, 1.2, 340.0)))
    }
    assertThrowsIllegalArgument {
      LayeredAcousticDuctParameters(
        1.0, 0.04, 20,
        List(5) { AcousticLayer(4, 1.2, 340.0) },
      )
    }
    assertThrowsIllegalArgument {
      LayeredAcousticDuctParameters(
        1.0, 0.04, 20,
        listOf(AcousticLayer(8, 1.2, 340.0), AcousticLayer(10, 2.0, 500.0)),
      )
    }
    assertThrowsIllegalArgument {
      LayeredAcousticDuctParameters(Double.NaN, 0.04, 20, listOf(AcousticLayer(10, 1.2, 340.0), AcousticLayer(10, 2.0, 500.0)))
    }
    assertThrowsIllegalArgument {
      LayeredAcousticDuctParameters(1.0, -0.01, 20, listOf(AcousticLayer(10, 1.2, 340.0), AcousticLayer(10, 2.0, 500.0)))
    }

    // Defensive copying of layer list.
    val mutableLayers = mutableListOf(
      AcousticLayer(10, 1.2, 340.0, "A"),
      AcousticLayer(10, 2.4, 510.0, "B"),
    )
    val params = LayeredAcousticDuctParameters(2.0, 0.04, 20, mutableLayers)
    mutableLayers.add(AcousticLayer(5, 3.0, 600.0, "C"))
    assertEquals(2, params.layerCount)
    assertEquals(1, params.interfaces.size)
    assertEquals(1.0, params.interfaces[0].positionMeters, 1e-15)
    assertEquals(10, params.interfaces[0].faceIndex)

    // Mutating returned arrays must not alter internal engine state.
    val engine = LayeredAcousticWaveEngine(params, LayeredAcousticInitialState.equilibrium(params))
    val pCopy = engine.pressureCopy()
    pCopy[0] = 999.0
    assertEquals(0.0, engine.pressureAt(0), 0.0)
    val rhoCopy = engine.faceDensityCopy()
    rhoCopy[10] = -1.0
    assertEquals(1.8, params.faceDensityAt(10), 1e-15)
  }

  @Test
  fun test02_effectiveFaceDensityAndInterfacePositionsFor2_3_4Layers() {
    val layers2 = listOf(AcousticLayer(10, 1.0, 300.0, "L1"), AcousticLayer(30, 3.0, 600.0, "L2"))
    val p2 = LayeredAcousticDuctParameters(4.0, 0.02, 40, layers2)
    assertEquals(1, p2.interfaces.size)
    assertEquals(1.0, p2.interfaces[0].positionMeters, 1e-15)
    assertEquals(2.0, p2.faceDensityAt(10), 1e-15) // arithmetic average (1.0 + 3.0)/2

    val layers3 = listOf(
      AcousticLayer(10, 1.2, 340.0, "L1"),
      AcousticLayer(15, 2.4, 480.0, "L2"),
      AcousticLayer(15, 0.6, 960.0, "L3"),
    )
    val p3 = LayeredAcousticDuctParameters(4.0, 0.02, 40, layers3)
    assertEquals(2, p3.interfaces.size)
    assertEquals(1.0, p3.interfaces[0].positionMeters, 1e-15)
    assertEquals(2.5, p3.interfaces[1].positionMeters, 1e-15)
    assertEquals(1.8, p3.faceDensityAt(10), 1e-15)
    assertEquals(1.5, p3.faceDensityAt(25), 1e-15)

    val layers4 = listOf(
      AcousticLayer(8, 1.0, 300.0),
      AcousticLayer(12, 5.0, 400.0),
      AcousticLayer(10, 2.0, 500.0),
      AcousticLayer(10, 6.0, 600.0),
    )
    val p4 = LayeredAcousticDuctParameters(4.0, 0.02, 40, layers4)
    assertEquals(3, p4.interfaces.size)
    assertEquals(0.8, p4.interfaces[0].positionMeters, 1e-15)
    assertEquals(2.0, p4.interfaces[1].positionMeters, 1e-15)
    assertEquals(3.0, p4.interfaces[2].positionMeters, 1e-15)
    assertEquals(3.0, p4.faceDensityAt(8), 1e-15)
    assertEquals(3.5, p4.faceDensityAt(20), 1e-15)
    assertEquals(4.0, p4.faceDensityAt(30), 1e-15)
    assertEquals(600.0, p4.maxSoundSpeedMPerS, 1e-15)
  }

  @Test
  fun test03_equalMediumMatchesUniformStage6REngine() {
    val uniformParams = AcousticDuctParameters(
      lengthMeters = 2.0,
      crossSectionAreaM2 = 0.04,
      cellCount = 80,
      medium = AcousticMediumParameters(1.2, 340.0),
      boundaryConditions = AcousticBoundaryConditions.RIGID_OPEN,
    )
    val layeredParams = LayeredAcousticDuctParameters(
      lengthMeters = 2.0,
      crossSectionAreaM2 = 0.04,
      cellCount = 80,
      layers = listOf(
        AcousticLayer(25, 1.2, 340.0),
        AcousticLayer(30, 1.2, 340.0),
        AcousticLayer(25, 1.2, 340.0),
      ),
      boundaryConditions = AcousticBoundaryConditions.RIGID_OPEN,
    )
    val uniformInit = AcousticInitialState.gaussianPressurePulse(
      uniformParams, 20.0, 0.30, 0.07, AcousticPropagationDirection.RIGHT,
    )
    val layeredInit = LayeredAcousticInitialState.gaussianPressurePulse(
      layeredParams, 20.0, 0.30, 0.07, AcousticPropagationDirection.RIGHT, sourceLayerIndex = 0,
    )

    val uniformEngine = AcousticWaveEngine(uniformParams, uniformInit)
    val layeredEngine = LayeredAcousticWaveEngine(layeredParams, layeredInit)

    val dt = 0.0005
    repeat(10) {
      assertTrue(uniformEngine.step(dt))
      assertTrue(layeredEngine.step(dt))
    }

    assertArrayEquals(uniformEngine.pressureCopy(), layeredEngine.pressureCopy(), 1e-11)
    assertArrayEquals(uniformEngine.velocityCopy(), layeredEngine.velocityCopy(), 1e-11)
    assertEquals(uniformEngine.energy().totalEnergy, layeredEngine.energy().totalEnergy, 1e-12)
  }

  @Test
  fun test04_singleInterfaceScatteringMatchesAnalyticalReflectionTransmissionAndPower() {
    // Medium 1: Z1 = 1.2 * 340 = 408; Medium 2: Z2 = 3.6 * 340 = 1224 (ratio 3:1).
    val params = twoLayerDuct(rho1 = 1.2, c1 = 340.0, n1 = 200, rho2 = 3.6, c2 = 340.0, n2 = 200, length = 4.0)
    val init = LayeredAcousticInitialState.gaussianPressurePulse(
      parameters = params,
      amplitudePa = 20.0,
      centerMeters = 1.2,
      widthMeters = 0.08,
      direction = AcousticPropagationDirection.RIGHT,
      sourceLayerIndex = 0,
    )
    val engine = LayeredAcousticWaveEngine(params, init)
    val e0 = engine.energy().totalEnergy

    // Advance until incident pulse has completely split into reflected (left) and transmitted (right) pulses.
    // Interface is at x = 2.0 m; pulse starts at x = 1.2 m (distance 0.8 m); at c = 340 m/s, t = 0.0044 s -> 1.50 m traveled.
    val dt = 0.0002
    repeat(22) { assertTrue(engine.step(dt)) }

    val p = engine.pressureCopy()
    val u = engine.velocityCopy()
    val eDens = engine.energyDensityCopy()
    val dx = params.dx
    val area = params.crossSectionAreaM2

    var maxRefP = 0.0
    var maxTransP = 0.0
    var maxRefU = 0.0
    var maxTransU = 0.0
    var eRef = 0.0
    var eTrans = 0.0
    for (i in 0 until 200) {
      if (abs(p[i]) > abs(maxRefP)) maxRefP = p[i]
      if (abs(u[i]) > abs(maxRefU)) maxRefU = u[i]
      eRef += area * dx * eDens[i]
    }
    for (i in 200 until 400) {
      if (abs(p[i]) > abs(maxTransP)) maxTransP = p[i]
      if (abs(u[i]) > abs(maxTransU)) maxTransU = u[i]
      eTrans += area * dx * eDens[i]
    }

    val expected = AcousticInterfaceAnalysis.analyzeInterface(params, 0, AcousticIncidenceDirection.FROM_LEFT)
    // Z2/Z1 = 3 -> Rp = +0.5, Tp = +1.5, RE = 0.25, TE = 0.75.
    assertEquals(expected.pressureReflection, maxRefP / 20.0, 0.02)
    assertEquals(expected.pressureTransmission, maxTransP / 20.0, 0.02)
    assertEquals(expected.energyReflection, eRef / e0, 0.01)
    assertEquals(expected.energyTransmission, eTrans / e0, 0.01)

    // Verify velocity reflection inverted relative to incident u0 = 20 / Z1.
    val uInc = 20.0 / params.layers[0].characteristicImpedance
    assertEquals(expected.velocityReflection, maxRefU / uInc, 0.02)
    assertEquals(expected.velocityTransmission, maxTransU / uInc, 0.02)

    // Total energy conservation across scattering.
    assertEquals(e0, engine.energy().totalEnergy, e0 * 5e-4)
    assertEquals(e0, eRef + eTrans, e0 * 5e-4)
  }

  @Test
  fun test05_singleInterfaceSoftBoundaryInvertsPressureAndLeftTravelWorks() {
    // High impedance -> low impedance (Z2 < Z1): pressure reflects inverted (Rp < 0).
    val params = twoLayerDuct(rho1 = 4.0, c1 = 400.0, n1 = 180, rho2 = 1.0, c2 = 400.0, n2 = 180, length = 3.6)
    val init = LayeredAcousticInitialState.gaussianPressurePulse(
      parameters = params,
      amplitudePa = 20.0,
      centerMeters = 2.5,
      widthMeters = 0.08,
      direction = AcousticPropagationDirection.LEFT,
      sourceLayerIndex = 1,
    )
    val engine = LayeredAcousticWaveEngine(params, init)
    val e0 = engine.energy().totalEnergy

    // Pulse travels LEFT from layer 1 (Z=400) into layer 0 (Z=1600): Rp = +0.6, Tp = +1.6.
    repeat(18) { assertTrue(engine.step(0.0002)) }

    val p = engine.pressureCopy()
    var peakLeft = 0.0
    var peakRight = 0.0
    for (i in 0 until 180) if (abs(p[i]) > abs(peakLeft)) peakLeft = p[i]
    for (i in 180 until 360) if (abs(p[i]) > abs(peakRight)) peakRight = p[i]

    val expected = AcousticInterfaceAnalysis.analyzeInterface(params, 0, AcousticIncidenceDirection.FROM_RIGHT)
    assertEquals(expected.pressureTransmission, peakLeft / 20.0, 0.025)
    assertEquals(expected.pressureReflection, peakRight / 20.0, 0.025)
    assertEquals(e0, engine.energy().totalEnergy, e0 * 5e-4)
  }

  @Test
  fun test06_equalImpedanceDifferentRhoAndCSuppressesReflection() {
    // Z1 = 1.0 * 400 = 400, Z2 = 2.0 * 200 = 400 -> equal impedance despite different ρ and c!
    val params = twoLayerDuct(rho1 = 1.0, c1 = 400.0, n1 = 200, rho2 = 2.0, c2 = 200.0, n2 = 200, length = 4.0)
    val init = LayeredAcousticInitialState.gaussianPressurePulse(
      parameters = params,
      amplitudePa = 10.0,
      centerMeters = 1.2,
      widthMeters = 0.08,
      direction = AcousticPropagationDirection.RIGHT,
      sourceLayerIndex = 0,
    )
    val engine = LayeredAcousticWaveEngine(params, init)
    val e0 = engine.energy().totalEnergy

    // At t = 0.0040 s, incident wave has crossed x=2.0 m completely into medium 2 (speed 200 m/s).
    repeat(20) { assertTrue(engine.step(0.0002)) }

    val eDens = engine.energyDensityCopy()
    val vol = params.crossSectionAreaM2 * params.dx
    var eLeft = 0.0
    var eRight = 0.0
    for (i in 0 until 200) eLeft += vol * eDens[i]
    for (i in 200 until 400) eRight += vol * eDens[i]

    // Nearly zero reflected energy, nearly 100% transmitted.
    assertTrue("Reflected energy fraction should be negligible, got ${eLeft / e0}", eLeft / e0 < 0.005)
    assertTrue("Transmitted energy fraction should be ~1.0, got ${eRight / e0}", eRight / e0 > 0.995)
  }

  @Test
  fun test07_threeAndFourLayerMultipleReflectionsAndEnergyDensityIntegration() {
    val p3 = LayeredAcousticDuctParameters(
      lengthMeters = 3.0,
      crossSectionAreaM2 = 0.05,
      cellCount = 240,
      layers = listOf(
        AcousticLayer(80, 1.2, 340.0, "Air"),
        AcousticLayer(80, 4.8, 500.0, "Slab"),
        AcousticLayer(80, 1.2, 340.0, "Air"),
      ),
      boundaryConditions = AcousticBoundaryConditions.OPEN_OPEN,
    )
    val init3 = LayeredAcousticInitialState.gaussianPressurePulse(
      p3, 15.0, 0.50, 0.06, AcousticPropagationDirection.RIGHT, sourceLayerIndex = 0,
    )
    val e3 = LayeredAcousticWaveEngine(p3, init3)
    val e0 = e3.energy().totalEnergy
    repeat(30) { assertTrue(e3.step(0.0002)) }

    // Energy density integral must match total energy across interfaces and open ends.
    val dens3 = e3.energyDensityCopy()
    var sumDens3 = 0.0
    for (v in dens3) sumDens3 += p3.crossSectionAreaM2 * p3.dx * v
    assertEquals(e3.energy().totalEnergy, sumDens3, e0 * 1e-12)
    assertEquals(e0, e3.energy().totalEnergy, e0 * 1e-3)

    // After multiple internal reflections, energy is distributed across all 3 layers.
    var l0 = 0.0; var l1 = 0.0; var l2 = 0.0
    for (i in 0 until 80) l0 += dens3[i]
    for (i in 80 until 160) l1 += dens3[i]
    for (i in 160 until 240) l2 += dens3[i]
    assertTrue("Expected nonzero energy in layer 0", l0 > 0.0)
    assertTrue("Expected nonzero energy in layer 1", l1 > 0.0)
    assertTrue("Expected nonzero energy in layer 2", l2 > 0.0)

    // 4-layer duct check.
    val p4 = LayeredAcousticDuctParameters(
      lengthMeters = 4.0,
      crossSectionAreaM2 = 0.04,
      cellCount = 240,
      layers = listOf(
        AcousticLayer(60, 1.0, 300.0, "A"),
        AcousticLayer(60, 3.0, 450.0, "B"),
        AcousticLayer(60, 1.5, 600.0, "C"),
        AcousticLayer(60, 4.0, 350.0, "D"),
      ),
      boundaryConditions = AcousticBoundaryConditions.RIGID_OPEN,
    )
    val init4 = LayeredAcousticInitialState.gaussianPressurePulse(
      p4, 12.0, 0.50, 0.06, AcousticPropagationDirection.RIGHT, sourceLayerIndex = 0,
    )
    val e4 = LayeredAcousticWaveEngine(p4, init4)
    val e4Init = e4.energy().totalEnergy
    repeat(30) { assertTrue(e4.step(0.0002)) }
    val dens4 = e4.energyDensityCopy()
    var sum4 = 0.0
    for (v in dens4) sum4 += p4.crossSectionAreaM2 * p4.dx * v
    assertEquals(e4.energy().totalEnergy, sum4, e4Init * 1e-12)
    assertEquals(e4Init, e4.energy().totalEnergy, e4Init * 1e-3)
  }

  @Test
  fun test08_allFourOuterBoundaryConditionsAndInterfaceContinuity() {
    val allBcs = listOf(
      AcousticBoundaryConditions.RIGID_RIGID,
      AcousticBoundaryConditions.OPEN_OPEN,
      AcousticBoundaryConditions.RIGID_OPEN,
      AcousticBoundaryConditions.OPEN_RIGID,
    )
    for (bc in allBcs) {
      val params = twoLayerDuct(rho1 = 1.2, c1 = 340.0, n1 = 60, rho2 = 3.6, c2 = 680.0, n2 = 60, length = 2.0, bc = bc)
      val init = LayeredAcousticInitialState.gaussianPressurePulse(
        params, 10.0, 0.50, 0.05, AcousticPropagationDirection.RIGHT, sourceLayerIndex = 0,
      )
      val engine = LayeredAcousticWaveEngine(params, init)
      val e0 = engine.energy().totalEnergy
      repeat(15) { assertTrue(engine.step(0.0002)) }

      if (bc.left == AcousticEndCondition.RIGID_CLOSED) {
        assertEquals(0.0, engine.velocityAt(0), 0.0)
      }
      if (bc.right == AcousticEndCondition.RIGID_CLOSED) {
        assertEquals(0.0, engine.velocityAt(params.cellCount), 0.0)
      }
      val inten = engine.intensityCopy()
      assertEquals(0.0, inten[0], 0.0)
      assertEquals(0.0, inten[params.cellCount], 0.0)

      val power = engine.powerCopy()
      for (j in 0 until params.faceCount) {
        assertEquals(params.crossSectionAreaM2 * inten[j], power[j], 1e-15)
      }

      val dens = engine.energyDensityCopy()
      var sumE = 0.0
      for (v in dens) sumE += params.crossSectionAreaM2 * params.dx * v
      assertEquals(engine.energy().totalEnergy, sumE, e0 * 1e-12)
      assertEquals(e0, engine.energy().totalEnergy, e0 * 2e-3)
    }
  }

  @Test
  fun test09_cflSubsteppingAtomicRollbackResetAndDeterminism() {
    val params = twoLayerDuct(rho1 = 1.2, c1 = 340.0, n1 = 40, rho2 = 2.4, c2 = 1200.0, n2 = 40, length = 2.0)
    // c_max must govern CFL (1200 m/s, not 340 m/s).
    val expectedMaxDt = (MAX_ACOUSTIC_COURANT_NUMBER * params.dx) / 1200.0
    assertEquals(expectedMaxDt, params.maxStableSubstepDt, 1e-15)

    val init = LayeredAcousticInitialState.gaussianPressurePulse(
      params, 20.0, 0.50, 0.06, AcousticPropagationDirection.RIGHT, sourceLayerIndex = 0,
    )
    val engine = LayeredAcousticWaveEngine(params, init)

    // Substepping triggers automatically when dt > maxStableSubstepDt.
    assertTrue(engine.step(expectedMaxDt * 5.0))
    assertTrue(engine.lastSubsteps >= 5)
    assertTrue(engine.lastCourantNumber <= MAX_ACOUSTIC_COURANT_NUMBER)

    // Invalid timesteps and >256 substeps roll back atomically without partial mutation.
    val snapBefore = engine.snapshot()
    assertFalse(engine.step(0.0))
    assertFalse(engine.step(-1e-4))
    assertFalse(engine.step(Double.NaN))
    assertFalse(engine.step(Double.POSITIVE_INFINITY))
    assertFalse(engine.step(expectedMaxDt * (MAX_INTERNAL_SUBSTEPS + 10.0)))
    assertEquals(snapBefore, engine.snapshot())

    // Determinism across two identical engines.
    val eA = LayeredAcousticWaveEngine(params, init)
    val eB = LayeredAcousticWaveEngine(params, init)
    repeat(12) {
      assertTrue(eA.step(0.0001))
      assertTrue(eB.step(0.0001))
    }
    assertEquals(eA.snapshot(), eB.snapshot())

    // Reset restores initial state identically.
    eA.reset()
    assertEquals(0.0, eA.simulationTime, 0.0)
    assertEquals(0L, eA.stepCount)
    assertEquals(0, eA.lastSubsteps)
    assertEquals(0.0, eA.lastCourantNumber, 0.0)
    assertArrayEquals(init.pressureCopy(), eA.pressureCopy(), 0.0)
    assertArrayEquals(init.velocityCopy(), eA.velocityCopy(), 0.0)
  }

  @Test
  fun test10_pulseMustLieWithinSelectedSourceLayer() {
    val params = twoLayerDuct(rho1 = 1.2, c1 = 340.0, n1 = 40, rho2 = 2.4, c2 = 500.0, n2 = 40, length = 2.0)
    // Interface at 1.0 m; center at 0.90 m with σ = 0.08 m exceeds layer 0 boundary.
    assertThrowsIllegalArgument {
      LayeredAcousticInitialState.gaussianPressurePulse(
        params, 10.0, 0.90, 0.08, AcousticPropagationDirection.RIGHT, sourceLayerIndex = 0,
      )
    }
    // Center outside source layer 1.
    assertThrowsIllegalArgument {
      LayeredAcousticInitialState.gaussianPressurePulse(
        params, 10.0, 0.50, 0.05, AcousticPropagationDirection.LEFT, sourceLayerIndex = 1,
      )
    }
    // Width smaller than dx rejected.
    assertThrowsIllegalArgument {
      LayeredAcousticInitialState.gaussianPressurePulse(
        params, 10.0, 0.50, params.dx * 0.5, AcousticPropagationDirection.RIGHT, sourceLayerIndex = 0,
      )
    }
    // Out-of-range source layer rejected.
    assertThrowsIllegalArgument {
      LayeredAcousticInitialState.gaussianPressurePulse(
        params, 10.0, 0.50, 0.05, AcousticPropagationDirection.RIGHT, sourceLayerIndex = 2,
      )
    }
  }
}
