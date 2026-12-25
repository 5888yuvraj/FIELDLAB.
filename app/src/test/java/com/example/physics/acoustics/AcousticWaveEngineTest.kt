package com.example.physics.acoustics

import com.example.physics.MAX_INTERNAL_SUBSTEPS
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure JVM JUnit 4 test suite covering all 50 Stage 6R requirements for the 1D linear acoustic
 * staggered-grid Velocity Verlet wave engine.
 */
class AcousticWaveEngineTest {

  private fun assertThrowsIllegalArgument(block: () -> Unit) {
    var threw = false
    try {
      block()
    } catch (_: IllegalArgumentException) {
      threw = true
    }
    assertTrue("Expected IllegalArgumentException", threw)
  }

  private fun airMedium(): AcousticMediumParameters =
    AcousticMediumParameters(densityKgPerM3 = 1.2, soundSpeedMPerS = 340.0)

  private fun customMedium(rho: Double = 1.5, c: Double = 300.0): AcousticMediumParameters =
    AcousticMediumParameters(densityKgPerM3 = rho, soundSpeedMPerS = c)

  private fun standardDuct(
    cellCount: Int = 100,
    lengthMeters: Double = 2.0,
    areaM2: Double = 0.04,
    medium: AcousticMediumParameters = customMedium(rho = 1.25, c = 320.0),
    boundaryConditions: AcousticBoundaryConditions = AcousticBoundaryConditions.RIGID_RIGID,
  ): AcousticDuctParameters = AcousticDuctParameters(
    lengthMeters = lengthMeters,
    crossSectionAreaM2 = areaM2,
    cellCount = cellCount,
    medium = medium,
    boundaryConditions = boundaryConditions,
  )

  private fun maxAbsDiff(a: DoubleArray, b: DoubleArray): Double {
    assertEquals(a.size, b.size)
    var best = 0.0
    for (i in a.indices) {
      best = max(best, abs(a[i] - b[i]))
    }
    return best
  }

  private fun centerOfAcousticEnergy(
    duct: AcousticDuctParameters,
    energyDensity: DoubleArray,
  ): Double {
    var weighted = 0.0
    var total = 0.0
    for (i in 0 until duct.cellCount) {
      val e = energyDensity[i]
      weighted += duct.cellCenterPositionAt(i) * e
      total += e
    }
    assertTrue("Total energy density must be > 0", total > 0.0)
    return weighted / total
  }

  // ---------------------------------------------------------------------------
  // Parameters and state (1–10)
  // ---------------------------------------------------------------------------

  @Test
  fun test01_spatialSpacingAndStaggeredPositions() {
    val duct = standardDuct(cellCount = 80, lengthMeters = 4.0)
    assertEquals(0.05, duct.dx, 1e-15)
    assertEquals(80, duct.cellCount)
    assertEquals(81, duct.faceCount)
    assertEquals(0.025, duct.cellCenterPositionAt(0), 1e-15)
    assertEquals(3.975, duct.cellCenterPositionAt(79), 1e-15)
    assertEquals(0.0, duct.facePositionAt(0), 1e-15)
    assertEquals(2.0, duct.facePositionAt(40), 1e-15)
    assertEquals(4.0, duct.facePositionAt(80), 1e-15)
    assertThrowsIllegalArgument { duct.cellCenterPositionAt(-1) }
    assertThrowsIllegalArgument { duct.cellCenterPositionAt(80) }
    assertThrowsIllegalArgument { duct.facePositionAt(-1) }
    assertThrowsIllegalArgument { duct.facePositionAt(81) }
  }

  @Test
  fun test02_bulkModulusCalculation() {
    val water = AcousticMediumParameters(densityKgPerM3 = 1000.0, soundSpeedMPerS = 1500.0)
    assertEquals(2.25e9, water.bulkModulusPa, 1e-3)
    val duct = standardDuct(medium = water)
    assertEquals(2.25e9, duct.bulkModulusPa, 1e-3)
    val engine = AcousticWaveEngine(duct, AcousticInitialState.equilibrium(duct))
    assertEquals(2.25e9, engine.bulkModulusPa, 1e-3)
  }

  @Test
  fun test03_characteristicAcousticImpedance() {
    val helium = AcousticMediumParameters(densityKgPerM3 = 0.164, soundSpeedMPerS = 972.0)
    assertEquals(0.164 * 972.0, helium.characteristicImpedance, 1e-12)
    val duct = standardDuct(medium = helium)
    assertEquals(helium.characteristicImpedance, duct.characteristicImpedance, 1e-12)
    val engine = AcousticWaveEngine(duct, AcousticInitialState.equilibrium(duct))
    assertEquals(helium.characteristicImpedance, engine.characteristicImpedance, 1e-12)
    assertEquals(972.0, engine.waveSpeed, 1e-12)
  }

  @Test
  fun test04_invalidDuctLengthAndAreaRejected() {
    val med = airMedium()
    assertThrowsIllegalArgument { AcousticDuctParameters(0.0, 0.1, 20, med) }
    assertThrowsIllegalArgument { AcousticDuctParameters(-2.0, 0.1, 20, med) }
    assertThrowsIllegalArgument { AcousticDuctParameters(Double.NaN, 0.1, 20, med) }
    assertThrowsIllegalArgument { AcousticDuctParameters(Double.POSITIVE_INFINITY, 0.1, 20, med) }

    assertThrowsIllegalArgument { AcousticDuctParameters(2.0, 0.0, 20, med) }
    assertThrowsIllegalArgument { AcousticDuctParameters(2.0, -0.05, 20, med) }
    assertThrowsIllegalArgument { AcousticDuctParameters(2.0, Double.NaN, 20, med) }
    assertThrowsIllegalArgument { AcousticDuctParameters(2.0, Double.POSITIVE_INFINITY, 20, med) }

    // Derived cell volume overflow and underflow
    assertThrowsIllegalArgument { AcousticDuctParameters(1e200, 1e200, 10, med) }
    assertThrowsIllegalArgument { AcousticDuctParameters(1e-324, 1.0, 10, med) }
  }

  @Test
  fun test05_invalidDensityAndSoundSpeedRejected() {
    assertThrowsIllegalArgument { AcousticMediumParameters(0.0, 340.0) }
    assertThrowsIllegalArgument { AcousticMediumParameters(-1.2, 340.0) }
    assertThrowsIllegalArgument { AcousticMediumParameters(Double.NaN, 340.0) }
    assertThrowsIllegalArgument { AcousticMediumParameters(Double.NEGATIVE_INFINITY, 340.0) }

    assertThrowsIllegalArgument { AcousticMediumParameters(1.2, 0.0) }
    assertThrowsIllegalArgument { AcousticMediumParameters(1.2, -10.0) }
    assertThrowsIllegalArgument { AcousticMediumParameters(1.2, Double.NaN) }
    assertThrowsIllegalArgument { AcousticMediumParameters(1.2, Double.POSITIVE_INFINITY) }

    // Derived impedance / bulk modulus overflow
    assertThrowsIllegalArgument { AcousticMediumParameters(1e200, 1e200) }
    assertThrowsIllegalArgument { AcousticMediumParameters(1.0, 1e200) }
  }

  @Test
  fun test06_gridSizeConstraints() {
    val med = airMedium()
    assertThrowsIllegalArgument { AcousticDuctParameters(1.0, 0.1, 0, med) }
    assertThrowsIllegalArgument { AcousticDuctParameters(1.0, 0.1, 1, med) }
    assertThrowsIllegalArgument { AcousticDuctParameters(1.0, 0.1, MIN_ACOUSTIC_CELLS - 1, med) }
    assertThrowsIllegalArgument { AcousticDuctParameters(1.0, 0.1, MAX_ACOUSTIC_CELLS + 1, med) }

    val minDuct = AcousticDuctParameters(1.0, 0.1, MIN_ACOUSTIC_CELLS, med)
    assertEquals(MIN_ACOUSTIC_CELLS, minDuct.cellCount)
    assertEquals(MIN_ACOUSTIC_CELLS + 1, minDuct.faceCount)

    val maxDuct = AcousticDuctParameters(1.0, 0.1, MAX_ACOUSTIC_CELLS, med)
    assertEquals(MAX_ACOUSTIC_CELLS, maxDuct.cellCount)
    assertEquals(MAX_ACOUSTIC_CELLS + 1, maxDuct.faceCount)

    // Invalid Courant number and substep cap on engine constructor
    val init = AcousticInitialState.equilibrium(minDuct)
    assertThrowsIllegalArgument { AcousticWaveEngine(minDuct, init, maxCourantNumber = 0.0) }
    assertThrowsIllegalArgument { AcousticWaveEngine(minDuct, init, maxCourantNumber = 0.91) }
    assertThrowsIllegalArgument { AcousticWaveEngine(minDuct, init, maxCourantNumber = Double.NaN) }
    assertThrowsIllegalArgument { AcousticWaveEngine(minDuct, init, maxInternalSubsteps = 0) }
  }

  @Test
  fun test07_incorrectPressureAndVelocityArrayLengthsRejected() {
    assertThrowsIllegalArgument {
      AcousticInitialState(DoubleArray(1), DoubleArray(2))
    }
    assertThrowsIllegalArgument {
      AcousticInitialState(DoubleArray(10), DoubleArray(10)) // missing extra face
    }
    assertThrowsIllegalArgument {
      AcousticInitialState(DoubleArray(10), DoubleArray(12))
    }

    val duct = standardDuct(cellCount = 12)
    val wrongInit = AcousticInitialState.equilibrium(10, duct.boundaryConditions)
    assertThrowsIllegalArgument { AcousticWaveEngine(duct, wrongInit) }
  }

  @Test
  fun test08_nanAndInfinityRejectedInInitialStateAndPulse() {
    val p = DoubleArray(8)
    val u = DoubleArray(9)
    p[3] = Double.NaN
    assertThrowsIllegalArgument { AcousticInitialState(p, u) }

    p[3] = Double.POSITIVE_INFINITY
    assertThrowsIllegalArgument { AcousticInitialState(p, u) }

    p[3] = 0.0
    u[4] = Double.NEGATIVE_INFINITY
    assertThrowsIllegalArgument { AcousticInitialState(p, u) }

    val duct = standardDuct(cellCount = 40)
    assertThrowsIllegalArgument {
      AcousticInitialState.gaussianPressurePulse(duct, Double.NaN, 1.0, 0.2, AcousticPropagationDirection.RIGHT)
    }
    assertThrowsIllegalArgument {
      AcousticInitialState.gaussianPressurePulse(duct, 10.0, 0.0, 0.2, AcousticPropagationDirection.RIGHT)
    }
    assertThrowsIllegalArgument {
      AcousticInitialState.gaussianPressurePulse(duct, 10.0, 2.0, 0.2, AcousticPropagationDirection.RIGHT)
    }
    assertThrowsIllegalArgument {
      AcousticInitialState.gaussianPressurePulse(duct, 10.0, 1.0, 0.0, AcousticPropagationDirection.RIGHT)
    }
    // Under-resolved pulse width < dx rejected
    assertThrowsIllegalArgument {
      AcousticInitialState.gaussianPressurePulse(duct, 10.0, 1.0, duct.dx * 0.5, AcousticPropagationDirection.RIGHT)
    }
  }

  @Test
  fun test09_defensiveArrayCopying() {
    val p = doubleArrayOf(1.0, 2.0, 3.0, 4.0)
    val u = doubleArrayOf(0.0, 0.1, -0.1, 0.05, 0.0)
    val state = AcousticInitialState(p, u, AcousticBoundaryConditions.RIGID_RIGID)

    p[1] = 999.0
    u[2] = -999.0
    assertEquals(2.0, state.pressureAt(1), 0.0)
    assertEquals(-0.1, state.velocityAt(2), 0.0)

    val pOut = state.pressureCopy()
    val uOut = state.velocityCopy()
    pOut[0] = -123.0
    uOut[1] = 456.0
    assertEquals(1.0, state.pressureAt(0), 0.0)
    assertEquals(0.1, state.velocityAt(1), 0.0)
  }

  @Test
  fun test10_equilibriumInitializationRemainsAtRest() {
    val duct = standardDuct(cellCount = 32, boundaryConditions = AcousticBoundaryConditions.OPEN_RIGID)
    val engine = AcousticWaveEngine(duct, AcousticInitialState.equilibrium(duct))

    assertTrue(engine.step(0.005))
    assertEquals(0.0, engine.maxAbsPressure(), 0.0)
    assertEquals(0.0, engine.maxAbsVelocity(), 0.0)
    assertEquals(0.0, engine.energy().totalEnergy, 0.0)
    assertEquals(0.005, engine.simulationTime, 1e-15)
  }

  // ---------------------------------------------------------------------------
  // Wave propagation (11–20)
  // ---------------------------------------------------------------------------

  @Test
  fun test11_rightTravelingPressurePulseMovesRight() {
    val duct = standardDuct(cellCount = 160, lengthMeters = 4.0)
    val x0 = 1.4
    val travelTime = 0.003 // c*t = 320 * 0.003 = 0.96 m -> expected center = 2.36 m
    val init = AcousticInitialState.gaussianPressurePulse(
      parameters = duct,
      amplitudePa = 20.0,
      centerMeters = x0,
      widthMeters = 0.14,
      direction = AcousticPropagationDirection.RIGHT,
    )
    val engine = AcousticWaveEngine(duct, init)
    assertTrue(engine.step(travelTime))

    val xExpected = x0 + duct.soundSpeedMPerS * travelTime
    val xCenter = centerOfAcousticEnergy(duct, engine.energyDensityCopy())
    assertEquals(xExpected, xCenter, 0.025)
  }

  @Test
  fun test12_leftTravelingPressurePulseMovesLeft() {
    val duct = standardDuct(cellCount = 160, lengthMeters = 4.0)
    val x0 = 2.6
    val travelTime = 0.003 // expected center = 2.6 - 0.96 = 1.64 m
    val init = AcousticInitialState.gaussianPressurePulse(
      parameters = duct,
      amplitudePa = 20.0,
      centerMeters = x0,
      widthMeters = 0.14,
      direction = AcousticPropagationDirection.LEFT,
    )
    val engine = AcousticWaveEngine(duct, init)
    assertTrue(engine.step(travelTime))

    val xExpected = x0 - duct.soundSpeedMPerS * travelTime
    val xCenter = centerOfAcousticEnergy(duct, engine.energyDensityCopy())
    assertEquals(xExpected, xCenter, 0.025)
  }

  @Test
  fun test13_pressureAndParticleVelocityPropagationAgreement() {
    val duct = standardDuct(cellCount = 200, lengthMeters = 4.0)
    val z0 = duct.characteristicImpedance
    val rightInit = AcousticInitialState.gaussianPressurePulse(
      duct, 15.0, 2.0, 0.15, AcousticPropagationDirection.RIGHT,
    )
    val engineR = AcousticWaveEngine(duct, rightInit)
    assertTrue(engineR.step(0.002))
    val pR = engineR.pressureCopy()
    val uR = engineR.velocityCopy()
    var maxErrR = 0.0
    for (j in 1 until duct.cellCount) {
      val pFace = 0.5 * (pR[j - 1] + pR[j])
      maxErrR = max(maxErrR, abs(uR[j] - pFace / z0))
    }
    assertTrue("Right wave should satisfy u ≈ +p'/Z0, got max err $maxErrR", maxErrR < 1.5e-3)

    val leftInit = AcousticInitialState.gaussianPressurePulse(
      duct, 15.0, 2.0, 0.15, AcousticPropagationDirection.LEFT,
    )
    val engineL = AcousticWaveEngine(duct, leftInit)
    assertTrue(engineL.step(0.002))
    val pL = engineL.pressureCopy()
    val uL = engineL.velocityCopy()
    var maxErrL = 0.0
    for (j in 1 until duct.cellCount) {
      val pFace = 0.5 * (pL[j - 1] + pL[j])
      maxErrL = max(maxErrL, abs(uL[j] + pFace / z0))
    }
    assertTrue("Left wave should satisfy u ≈ -p'/Z0, got max err $maxErrL", maxErrL < 1.5e-3)
  }

  @Test
  fun test14_discreteRigidRigidNormalModes() {
    val duct = standardDuct(cellCount = 16, boundaryConditions = AcousticBoundaryConditions.RIGID_RIGID)
    assertEquals(0..15, duct.validModeRange())
    val all = duct.allModes()
    assertEquals(16, all.size)
    assertTrue(all[0].isStaticUniformMode)
    for (n in 1..15) {
      val expectedQ = n * PI / 16.0
      val expectedOmega = (2.0 * duct.soundSpeedMPerS / duct.dx) * sin(expectedQ * 0.5)
      assertEquals(expectedQ, all[n].discreteWaveNumberRadPerCell, 1e-14)
      assertEquals(expectedOmega, all[n].angularFrequencyRadS, 1e-10)
      assertEquals(expectedOmega / (2.0 * PI), all[n].frequencyHz, 1e-10)
      assertEquals((2.0 * PI) / expectedOmega, all[n].periodSeconds!!, 1e-12)
      assertEquals(0.0, duct.discreteModeVelocityFactor(n, 0), 0.0)
      assertEquals(0.0, duct.discreteModeVelocityFactor(n, 16), 0.0)
      assertTrue(all[n].angularFrequencyRadS > all[n - 1].angularFrequencyRadS)
    }
  }

  @Test
  fun test15_discreteOpenOpenNormalModes() {
    val duct = standardDuct(cellCount = 16, boundaryConditions = AcousticBoundaryConditions.OPEN_OPEN)
    assertEquals(1..16, duct.validModeRange())
    assertThrowsIllegalArgument { duct.discreteModeAngularFrequency(0) }
    val all = duct.allModes()
    assertEquals(16, all.size)
    for (idx in all.indices) {
      val n = idx + 1
      val expectedQ = n * PI / 16.0
      val expectedOmega = (2.0 * duct.soundSpeedMPerS / duct.dx) * sin(expectedQ * 0.5)
      assertEquals(n, all[idx].modeNumber)
      assertFalse(all[idx].isStaticUniformMode)
      assertEquals(expectedQ, all[idx].discreteWaveNumberRadPerCell, 1e-14)
      assertEquals(expectedOmega, all[idx].angularFrequencyRadS, 1e-10)
      assertEquals(sin(expectedQ * 0.5), duct.discreteModePressureFactor(n, 0), 1e-14)
      assertEquals(1.0, duct.discreteModeVelocityFactor(n, 0), 1e-14)
    }
  }

  @Test
  fun test16_discreteRigidOpenNormalModes() {
    val duct = standardDuct(cellCount = 16, boundaryConditions = AcousticBoundaryConditions.RIGID_OPEN)
    assertEquals(1..16, duct.validModeRange())
    val all = duct.allModes()
    assertEquals(16, all.size)
    for (idx in all.indices) {
      val n = idx + 1
      val expectedQ = (n - 0.5) * PI / 16.0
      val expectedOmega = (2.0 * duct.soundSpeedMPerS / duct.dx) * sin(expectedQ * 0.5)
      assertEquals(expectedQ, all[idx].discreteWaveNumberRadPerCell, 1e-14)
      assertEquals(expectedOmega, all[idx].angularFrequencyRadS, 1e-10)
      assertEquals(0.0, duct.discreteModeVelocityFactor(n, 0), 0.0)
      assertEquals(cos(expectedQ * 0.5), duct.discreteModePressureFactor(n, 0), 1e-14)
    }
  }

  @Test
  fun test17_discreteOpenRigidNormalModes() {
    val duct = standardDuct(cellCount = 16, boundaryConditions = AcousticBoundaryConditions.OPEN_RIGID)
    assertEquals(1..16, duct.validModeRange())
    val all = duct.allModes()
    assertEquals(16, all.size)
    for (idx in all.indices) {
      val n = idx + 1
      val expectedQ = (n - 0.5) * PI / 16.0
      val expectedOmega = (2.0 * duct.soundSpeedMPerS / duct.dx) * sin(expectedQ * 0.5)
      assertEquals(expectedQ, all[idx].discreteWaveNumberRadPerCell, 1e-14)
      assertEquals(expectedOmega, all[idx].angularFrequencyRadS, 1e-10)
      assertEquals(0.0, duct.discreteModeVelocityFactor(n, 16), 0.0)
      assertEquals(sin(expectedQ * 0.5), duct.discreteModePressureFactor(n, 0), 1e-14)
    }
  }

  @Test
  fun test18_rigidRigidZeroFrequencyUniformPressureMode() {
    val duct = standardDuct(cellCount = 24, boundaryConditions = AcousticBoundaryConditions.RIGID_RIGID)
    val info = duct.describeMode(0)
    assertTrue(info.isStaticUniformMode)
    assertEquals(0.0, info.angularFrequencyRadS, 0.0)
    assertEquals(0.0, info.frequencyHz, 0.0)
    assertNull(info.periodSeconds)

    val p0 = 50.0
    val init = AcousticInitialState.pressureNormalMode(duct, modeNumber = 0, amplitudePa = p0)
    for (i in 0 until duct.cellCount) assertEquals(p0, init.pressureAt(i), 1e-14)
    for (j in 0..duct.cellCount) assertEquals(0.0, init.velocityAt(j), 0.0)

    val engine = AcousticWaveEngine(duct, init)
    repeat(10) { assertTrue(engine.step(0.002)) }
    for (i in 0 until duct.cellCount) assertEquals(p0, engine.pressureAt(i), 1e-12)
    for (j in 0..duct.cellCount) assertEquals(0.0, engine.velocityAt(j), 0.0)
  }

  @Test
  fun test19_numericalAgreementWithDiscreteAnalyticalModalEvolution() {
    val configs = listOf(
      AcousticBoundaryConditions.RIGID_RIGID to 2,
      AcousticBoundaryConditions.OPEN_OPEN to 2,
      AcousticBoundaryConditions.RIGID_OPEN to 2,
      AcousticBoundaryConditions.OPEN_RIGID to 3,
    )
    val amp = 12.0
    for ((bc, mode) in configs) {
      val duct = standardDuct(cellCount = 32, boundaryConditions = bc)
      val init = AcousticInitialState.pressureNormalMode(duct, modeNumber = mode, amplitudePa = amp)
      val engine = AcousticWaveEngine(duct, init)
      val period = duct.describeMode(mode).periodSeconds!!
      // Small fixed step yields very small O(h^2) phase error relative to exact semi-discrete ODE.
      val dt = period / 200.0
      repeat(75) { assertTrue(engine.step(dt)) }
      val t = engine.simulationTime

      var maxPErr = 0.0
      for (i in 0 until duct.cellCount) {
        val exactP = AcousticWaveEngine.semiDiscreteModePressure(duct, mode, amp, t, i)
        maxPErr = max(maxPErr, abs(engine.pressureAt(i) - exactP))
      }
      var maxUErr = 0.0
      for (j in 0..duct.cellCount) {
        val exactU = AcousticWaveEngine.semiDiscreteModeVelocity(duct, mode, amp, t, j)
        maxUErr = max(maxUErr, abs(engine.velocityAt(j) - exactU))
      }
      assertTrue("${bc.label} pressure error too large: $maxPErr", maxPErr / amp < 5e-4)
      assertTrue(
        "${bc.label} velocity error too large: $maxUErr",
        maxUErr / (amp / duct.characteristicImpedance) < 5e-4,
      )
    }
  }

  @Test
  fun test20_superpositionConsistencyForLinearAcousticSolver() {
    val duct = standardDuct(cellCount = 64, boundaryConditions = AcousticBoundaryConditions.RIGID_OPEN)
    val s1 = AcousticInitialState.gaussianPressurePulse(duct, 10.0, 0.7, 0.14, AcousticPropagationDirection.RIGHT)
    val s2 = AcousticInitialState.pressureNormalMode(duct, modeNumber = 3, amplitudePa = -6.0)
    val alpha = 1.4
    val beta = -0.75

    val pComb = DoubleArray(duct.cellCount) { alpha * s1.pressureAt(it) + beta * s2.pressureAt(it) }
    val uComb = DoubleArray(duct.faceCount) { alpha * s1.velocityAt(it) + beta * s2.velocityAt(it) }
    val sComb = AcousticInitialState(pComb, uComb, duct.boundaryConditions)

    val e1 = AcousticWaveEngine(duct, s1)
    val e2 = AcousticWaveEngine(duct, s2)
    val eComb = AcousticWaveEngine(duct, sComb)

    val dt = 0.004
    assertTrue(e1.step(dt))
    assertTrue(e2.step(dt))
    assertTrue(eComb.step(dt))

    val expectedP = DoubleArray(duct.cellCount) { alpha * e1.pressureAt(it) + beta * e2.pressureAt(it) }
    val expectedU = DoubleArray(duct.faceCount) { alpha * e1.velocityAt(it) + beta * e2.velocityAt(it) }

    assertTrue(maxAbsDiff(expectedP, eComb.pressureCopy()) < 1e-11)
    assertTrue(maxAbsDiff(expectedU, eComb.velocityCopy()) < 1e-13)
  }

  // ---------------------------------------------------------------------------
  // Boundary physics (21–27)
  // ---------------------------------------------------------------------------

  @Test
  fun test21_exactRigidEndpointParticleVelocity() {
    val duct = standardDuct(cellCount = 48, boundaryConditions = AcousticBoundaryConditions.RIGID_RIGID)
    val init = AcousticInitialState.gaussianPressurePulse(duct, 25.0, 0.35, 0.12, AcousticPropagationDirection.LEFT)
    val engine = AcousticWaveEngine(duct, init)
    repeat(30) {
      assertTrue(engine.step(0.0005))
      assertEquals(0.0, engine.velocityAt(0), 0.0)
      assertEquals(0.0, engine.velocityAt(duct.cellCount), 0.0)
    }

    // Reject nonzero rigid velocity at construction
    val badU = DoubleArray(duct.faceCount)
    badU[0] = 1e-6
    assertThrowsIllegalArgument {
      AcousticInitialState(DoubleArray(duct.cellCount), badU, AcousticBoundaryConditions.RIGID_RIGID)
    }
    badU[0] = 0.0
    badU[duct.cellCount] = -1e-6
    assertThrowsIllegalArgument {
      AcousticInitialState(DoubleArray(duct.cellCount), badU, AcousticBoundaryConditions.RIGID_RIGID)
    }
  }

  @Test
  fun test22_idealOpenEndPressureReleaseBehavior() {
    // Compare open-left ghost condition directly by verifying mode evolution where p(0)=0 by odd symmetry
    val duct = standardDuct(cellCount = 60, lengthMeters = 2.0, boundaryConditions = AcousticBoundaryConditions.OPEN_OPEN)
    val init = AcousticInitialState.pressureNormalMode(duct, modeNumber = 1, amplitudePa = 18.0)
    val engine = AcousticWaveEngine(duct, init)
    val period = duct.describeMode(1).periodSeconds!!
    assertTrue(engine.step(period * 0.25))
    // Near quarter period, pressure approaches 0 while open-end velocity reaches maximum magnitude
    val openEndU = abs(engine.velocityAt(0))
    val expectedU = 18.0 / duct.characteristicImpedance
    assertEquals(expectedU, openEndU, expectedU * 0.05)

    // Verify pressure-release reflection sign using pulse hitting x = 0: reflected peak is negative
    val pulseInit = AcousticInitialState.gaussianPressurePulse(
      duct, 30.0, 1.0, 0.12, AcousticPropagationDirection.LEFT,
    )
    val pulseEngine = AcousticWaveEngine(duct, pulseInit)
    // Travel time from x=1.0 to x=0 and back to x=1.0 is 2.0 / 320 = 0.00625 s
    val roundTrip = 2.0 * 1.0 / duct.soundSpeedMPerS
    val steps = 50
    repeat(steps) { assertTrue(pulseEngine.step(roundTrip / steps)) }
    val pMid = pulseEngine.pressureAt(duct.cellCount / 2)
    assertTrue("Expected inverted negative pressure after open-end reflection, got $pMid", pMid < -20.0)
  }

  @Test
  fun test23_rigidEndPressureReflectionNoInversion() {
    val duct = standardDuct(cellCount = 120, lengthMeters = 4.0, boundaryConditions = AcousticBoundaryConditions.RIGID_RIGID)
    val x0 = 3.0 // 1.0 m from right rigid wall
    val amp = 25.0
    val init = AcousticInitialState.gaussianPressurePulse(duct, amp, x0, 0.12, AcousticPropagationDirection.RIGHT)
    val engine = AcousticWaveEngine(duct, init)
    val reflectionReturnTime = (2.0 * (4.0 - x0)) / duct.soundSpeedMPerS // back at x0 = 3.0 m
    val steps = 40
    repeat(steps) { assertTrue(engine.step(reflectionReturnTime / steps)) }

    val idx = (x0 / duct.dx).toInt()
    val reflectedP = engine.pressureAt(idx)
    assertTrue("Rigid end must reflect positive pressure without inversion, got $reflectedP", reflectedP > 0.85 * amp)
    assertEquals(+1.0, AcousticEndCondition.RIGID_CLOSED.pressureReflectionCoefficient, 0.0)
  }

  @Test
  fun test24_openEndPressureReflectionWithInversion() {
    val duct = standardDuct(cellCount = 120, lengthMeters = 4.0, boundaryConditions = AcousticBoundaryConditions.RIGID_OPEN)
    val x0 = 3.0 // 1.0 m from right open wall
    val amp = 25.0
    val init = AcousticInitialState.gaussianPressurePulse(duct, amp, x0, 0.12, AcousticPropagationDirection.RIGHT)
    val engine = AcousticWaveEngine(duct, init)
    val reflectionReturnTime = (2.0 * (4.0 - x0)) / duct.soundSpeedMPerS
    val steps = 40
    repeat(steps) { assertTrue(engine.step(reflectionReturnTime / steps)) }

    val idx = (x0 / duct.dx).toInt()
    val reflectedP = engine.pressureAt(idx)
    assertTrue("Open end must invert reflected pressure, got $reflectedP", reflectedP < -0.85 * amp)
    assertEquals(-1.0, AcousticEndCondition.OPEN_PRESSURE_RELEASE.pressureReflectionCoefficient, 0.0)
  }

  @Test
  fun test25_particleVelocityReflectionSigns() {
    val ductRigid = standardDuct(cellCount = 120, lengthMeters = 4.0, boundaryConditions = AcousticBoundaryConditions.RIGID_RIGID)
    val ductOpen = standardDuct(cellCount = 120, lengthMeters = 4.0, boundaryConditions = AcousticBoundaryConditions.RIGID_OPEN)
    val x0 = 3.0
    val amp = 20.0
    val uAmp = amp / ductRigid.characteristicImpedance
    val tReturn = (2.0 * (4.0 - x0)) / ductRigid.soundSpeedMPerS
    val steps = 40

    val eRigid = AcousticWaveEngine(
      ductRigid,
      AcousticInitialState.gaussianPressurePulse(ductRigid, amp, x0, 0.12, AcousticPropagationDirection.RIGHT),
    )
    val eOpen = AcousticWaveEngine(
      ductOpen,
      AcousticInitialState.gaussianPressurePulse(ductOpen, amp, x0, 0.12, AcousticPropagationDirection.RIGHT),
    )
    repeat(steps) {
      assertTrue(eRigid.step(tReturn / steps))
      assertTrue(eOpen.step(tReturn / steps))
    }

    val faceIdx = (x0 / ductRigid.dx).toInt()
    // After reflecting from right wall, wave travels LEFT:
    // Rigid end: R_p=+1, R_u=-1 => p' > 0 and u < 0 (inverted relative to incident +u).
    assertTrue("Rigid reflection must invert u (< 0), got ${eRigid.velocityAt(faceIdx)}", eRigid.velocityAt(faceIdx) < -0.85 * uAmp)
    // Open end: R_p=-1, R_u=+1 => p' < 0 and u = (-p')/(-Z0) = +p_inc/Z0 > 0 (not inverted).
    assertTrue("Open reflection must preserve u sign (> 0), got ${eOpen.velocityAt(faceIdx)}", eOpen.velocityAt(faceIdx) > 0.85 * uAmp)
    assertEquals(-1.0, AcousticEndCondition.RIGID_CLOSED.velocityReflectionCoefficient, 0.0)
    assertEquals(+1.0, AcousticEndCondition.OPEN_PRESSURE_RELEASE.velocityReflectionCoefficient, 0.0)
  }

  @Test
  fun test26_reflectionUnderAllFourEndpointConfigurations() {
    val allConfigs = listOf(
      AcousticBoundaryConditions.RIGID_RIGID,
      AcousticBoundaryConditions.OPEN_OPEN,
      AcousticBoundaryConditions.RIGID_OPEN,
      AcousticBoundaryConditions.OPEN_RIGID,
    )
    val amp = 20.0
    val x0 = 2.0
    val length = 4.0
    // After one reflection from right end and return to x = 2.0 (distance = 4.0 m)
    val tOneRight = 4.0 / 320.0

    for (bc in allConfigs) {
      val duct = standardDuct(cellCount = 128, lengthMeters = length, boundaryConditions = bc)
      val init = AcousticInitialState.gaussianPressurePulse(duct, amp, x0, 0.14, AcousticPropagationDirection.RIGHT)
      val engine = AcousticWaveEngine(duct, init)
      val sub = 64
      repeat(sub) { assertTrue(engine.step(tOneRight / sub)) }

      val midCell = duct.cellCount / 2
      val pMid = engine.pressureAt(midCell)
      val expectedSign = bc.right.pressureReflectionCoefficient
      assertTrue(
        "${bc.label}: expected p sign $expectedSign after right reflection, got $pMid",
        pMid * expectedSign > 0.8 * amp,
      )
      if (bc.left == AcousticEndCondition.RIGID_CLOSED) {
        assertEquals(0.0, engine.velocityAt(0), 0.0)
      }
      if (bc.right == AcousticEndCondition.RIGID_CLOSED) {
        assertEquals(0.0, engine.velocityAt(duct.cellCount), 0.0)
      }
    }
  }

  @Test
  fun test27_noManualStateReversalAtBoundariesContinuousEvolution() {
    // At the instant the pulse reaches a rigid right wall, wall pressure doubles smoothly (~2 * A_p)
    // and velocity smoothly vanishes without discontinuous sign-flipping of the array.
    val duct = standardDuct(cellCount = 120, lengthMeters = 4.0, boundaryConditions = AcousticBoundaryConditions.RIGID_RIGID)
    val amp = 20.0
    val x0 = 3.2
    val init = AcousticInitialState.gaussianPressurePulse(duct, amp, x0, 0.14, AcousticPropagationDirection.RIGHT)
    val engine = AcousticWaveEngine(duct, init)

    val tImpact = (4.0 - x0) / duct.soundSpeedMPerS
    assertTrue(engine.step(tImpact))
    val wallPressure = engine.pressureAt(duct.cellCount - 1)
    assertTrue(
      "Pressure at rigid wall during impact should build toward ~2*A_p, got $wallPressure",
      wallPressure > 1.75 * amp && wallPressure < 2.08 * amp,
    )
    assertEquals(0.0, engine.velocityAt(duct.cellCount), 0.0)
  }

  // ---------------------------------------------------------------------------
  // Stability and numerical safety (28–37)
  // ---------------------------------------------------------------------------

  @Test
  fun test28_cflAutomaticSubstepping() {
    val duct = standardDuct(cellCount = 100, lengthMeters = 2.0) // dx = 0.02, c = 320
    val engine = AcousticWaveEngine(duct, AcousticInitialState.gaussianPressurePulse(duct, 10.0, 1.0, 0.1, AcousticPropagationDirection.RIGHT))
    val maxDt = duct.maxStableSubstepDt
    val requestedDt = maxDt * 4.25
    val expectedSubsteps = ceil(((duct.soundSpeedMPerS * requestedDt) / duct.dx) / MAX_ACOUSTIC_COURANT_NUMBER).toInt()

    assertTrue(engine.step(requestedDt))
    assertEquals(expectedSubsteps, engine.lastSubsteps)
    assertTrue(engine.lastSubsteps >= 5)
    assertTrue(engine.lastCourantNumber > 0.0 && engine.lastCourantNumber <= MAX_ACOUSTIC_COURANT_NUMBER)
  }

  @Test
  fun test29_courantNumberNeverExceedsPointNine() {
    val duct = standardDuct(cellCount = 80, lengthMeters = 2.0)
    val engine = AcousticWaveEngine(duct, AcousticInitialState.gaussianPressurePulse(duct, 12.0, 1.0, 0.12, AcousticPropagationDirection.RIGHT))
    val multipliers = doubleArrayOf(0.1, 0.899, 0.9, 1.0, 1.0001, 2.3, 17.7, 230.3)
    for (m in multipliers) {
      val dt = (duct.dx / duct.soundSpeedMPerS) * m
      assertTrue("Step with C_total=$m should succeed", engine.step(dt))
      assertTrue(
        "C_sub (${engine.lastCourantNumber}) exceeded $MAX_ACOUSTIC_COURANT_NUMBER",
        engine.lastCourantNumber <= MAX_ACOUSTIC_COURANT_NUMBER,
      )
    }
  }

  @Test
  fun test30_exactElapsedTimeTracking() {
    val duct = standardDuct(cellCount = 60)
    val engine = AcousticWaveEngine(duct, AcousticInitialState.equilibrium(duct))
    val dts = doubleArrayOf(0.0001, 0.0007, 0.0013, 0.0021)
    var expected = 0.0
    for (dt in dts) {
      assertTrue(engine.step(dt))
      expected += dt
    }
    assertEquals(expected, engine.simulationTime, 1e-15)
    assertEquals(dts.size.toLong(), engine.stepCount)
  }

  @Test
  fun test31_substepCap256Rejection() {
    val duct = standardDuct(cellCount = 64)
    val engine = AcousticWaveEngine(duct, AcousticInitialState.equilibrium(duct))
    val tooLargeDt = duct.maxStableSubstepDt * (MAX_INTERNAL_SUBSTEPS + 0.5)
    assertFalse(engine.step(tooLargeDt))
    assertEquals(0L, engine.stepCount)
    assertEquals(0.0, engine.simulationTime, 0.0)
    assertEquals(0, engine.lastSubsteps)
    assertEquals(0.0, engine.lastCourantNumber, 0.0)

    // Exactly at 256 substeps must still succeed.
    val exactCapDt = duct.maxStableSubstepDt * MAX_INTERNAL_SUBSTEPS
    assertTrue(engine.step(exactCapDt))
    assertEquals(MAX_INTERNAL_SUBSTEPS, engine.lastSubsteps)
  }

  @Test
  fun test32_atomicRollbackAfterRejectedSteps() {
    val duct = standardDuct(cellCount = 50, boundaryConditions = AcousticBoundaryConditions.OPEN_RIGID)
    val init = AcousticInitialState.gaussianPressurePulse(duct, 14.0, 1.0, 0.12, AcousticPropagationDirection.RIGHT)
    val engine = AcousticWaveEngine(duct, init)
    assertTrue(engine.step(0.0012))
    val before = engine.snapshot()

    val rejectedDts = doubleArrayOf(
      0.0,
      -0.001,
      Double.NaN,
      Double.POSITIVE_INFINITY,
      Double.MAX_VALUE,
      duct.maxStableSubstepDt * 300.0,
    )
    for (badDt in rejectedDts) {
      assertFalse("Expected rejection for dt=$badDt", engine.step(badDt))
      assertEquals(before, engine.snapshot())
    }
  }

  @Test
  fun test33_atomicRollbackAfterNonFiniteIntermediateState() {
    // Construct a duct with tiny dx so initial energy is finite, while (p1 - p0) / dx overflows to Infinity during Kick 1.
    val med = AcousticMediumParameters(densityKgPerM3 = 1.0, soundSpeedMPerS = 1.0)
    val duct = AcousticDuctParameters(
      lengthMeters = 4e-200,
      crossSectionAreaM2 = 1.0,
      cellCount = 4,
      medium = med,
      boundaryConditions = AcousticBoundaryConditions.RIGID_RIGID,
    )
    val p = doubleArrayOf(0.0, 1e150, 0.0, 0.0)
    val u = DoubleArray(5)
    val engine = AcousticWaveEngine(duct, AcousticInitialState(p, u, duct.boundaryConditions))
    val before = engine.snapshot()

    assertFalse(engine.step(duct.maxStableSubstepDt * 0.5))
    assertEquals(before, engine.snapshot())
  }

  @Test
  fun test34_resetRestoresInitialStateAndTelemetry() {
    val duct = standardDuct(cellCount = 48)
    val init = AcousticInitialState.gaussianPressurePulse(duct, 16.0, 0.9, 0.12, AcousticPropagationDirection.RIGHT)
    val engine = AcousticWaveEngine(duct, init)
    val initialSnap = engine.snapshot()

    repeat(10) { assertTrue(engine.step(0.0005)) }
    assertTrue(engine.simulationTime > 0.0)
    assertTrue(engine.stepCount > 0L)

    engine.reset()
    assertEquals(initialSnap, engine.snapshot())
  }

  @Test
  fun test35_deterministicExecution() {
    val duct = standardDuct(cellCount = 64, boundaryConditions = AcousticBoundaryConditions.RIGID_OPEN)
    val init = AcousticInitialState.gaussianPressurePulse(duct, 11.0, 0.8, 0.13, AcousticPropagationDirection.RIGHT)
    val a = AcousticWaveEngine(duct, init)
    val b = AcousticWaveEngine(duct, init)

    val schedule = doubleArrayOf(0.0003, 0.0011, 0.0007, 0.0022, 0.0005)
    for (dt in schedule) {
      assertTrue(a.step(dt))
      assertTrue(b.step(dt))
    }
    assertEquals(a.snapshot(), b.snapshot())
  }

  @Test
  fun test36_callerBufferSizeValidation() {
    val duct = standardDuct(cellCount = 16)
    val engine = AcousticWaveEngine(duct, AcousticInitialState.equilibrium(duct))

    assertThrowsIllegalArgument { engine.copyPressureInto(DoubleArray(15)) }
    assertThrowsIllegalArgument { engine.copyPressureInto(DoubleArray(17)) }
    assertThrowsIllegalArgument { engine.copyVelocityInto(DoubleArray(16)) }
    assertThrowsIllegalArgument { engine.copyVelocityInto(DoubleArray(18)) }
    assertThrowsIllegalArgument { engine.copyEnergyDensityInto(DoubleArray(15)) }
    assertThrowsIllegalArgument { engine.copyIntensityInto(DoubleArray(16)) }
    assertThrowsIllegalArgument { engine.copyPowerInto(DoubleArray(16)) }

    // Valid sizes succeed.
    engine.copyPressureInto(DoubleArray(16))
    engine.copyVelocityInto(DoubleArray(17))
    engine.copyEnergyDensityInto(DoubleArray(16))
    engine.copyIntensityInto(DoubleArray(17))
    engine.copyPowerInto(DoubleArray(17))
  }

  @Test
  fun test37_snapshotImmutability() {
    val duct = standardDuct(cellCount = 24)
    val init = AcousticInitialState.gaussianPressurePulse(duct, 20.0, 1.0, 0.15, AcousticPropagationDirection.RIGHT)
    val engine = AcousticWaveEngine(duct, init)
    val snap0 = engine.snapshot()

    val pMut = snap0.pressureCopy()
    val uMut = snap0.velocityCopy()
    val eMut = snap0.energyDensityCopy()
    val iMut = snap0.intensityCopy()
    pMut[5] = -9999.0
    uMut[5] = 9999.0
    eMut[5] = 9999.0
    iMut[5] = -9999.0

    assertTrue(engine.step(0.002))
    assertEquals(0.0, snap0.timeSeconds, 0.0)
    assertEquals(init.pressureAt(5), snap0.pressureAt(5), 0.0)
    assertEquals(init.velocityAt(5), snap0.velocityAt(5), 0.0)
    assertTrue(engine.snapshot().timeSeconds > 0.0)
    assertTrue(engine.pressureAt(5) != snap0.pressureAt(5))
  }

  // ---------------------------------------------------------------------------
  // Energy and intensity (38–50)
  // ---------------------------------------------------------------------------

  @Test
  fun test38_acousticKineticEnergyWeights() {
    val ductOpen = standardDuct(
      cellCount = 4,
      lengthMeters = 2.0, // dx = 0.5
      areaM2 = 0.2,
      medium = customMedium(rho = 2.0, c = 100.0),
      boundaryConditions = AcousticBoundaryConditions.OPEN_OPEN,
    )
    // Open ends have half-cell weight (0.5); interior faces have weight 1.0.
    val u = doubleArrayOf(3.0, 2.0, 1.0, 2.0, 3.0)
    val engine = AcousticWaveEngine(ductOpen, AcousticInitialState(DoubleArray(4), u, ductOpen.boundaryConditions))
    val expectedWeightedSum = 0.5 * 9.0 + 4.0 + 1.0 + 4.0 + 0.5 * 9.0 // 18.0
    val expectedKe = 0.2 * 0.5 * (2.0 / 2.0) * expectedWeightedSum
    assertEquals(expectedKe, engine.energy().kineticEnergy, 1e-13)
    assertEquals(0.0, engine.energy().potentialEnergy, 0.0)
  }

  @Test
  fun test39_compressionalPotentialEnergy() {
    val duct = standardDuct(
      cellCount = 4,
      lengthMeters = 2.0, // dx = 0.5
      areaM2 = 0.25,
      medium = customMedium(rho = 2.0, c = 100.0), // K = 20000
    )
    val p = doubleArrayOf(100.0, -200.0, 50.0, 0.0)
    val engine = AcousticWaveEngine(duct, AcousticInitialState(p, DoubleArray(5), duct.boundaryConditions))
    val expectedPe = 0.25 * 0.5 * (10000.0 + 40000.0 + 2500.0) / (2.0 * 20000.0)
    assertEquals(expectedPe, engine.energy().potentialEnergy, 1e-15)
    assertEquals(0.0, engine.energy().kineticEnergy, 0.0)
  }

  @Test
  fun test40_totalAcousticEnergyEqualsSum() {
    val duct = standardDuct(cellCount = 64, boundaryConditions = AcousticBoundaryConditions.OPEN_RIGID)
    val init = AcousticInitialState.gaussianPressurePulse(duct, 22.0, 1.0, 0.14, AcousticPropagationDirection.RIGHT)
    val engine = AcousticWaveEngine(duct, init)
    assertTrue(engine.step(0.001))
    val e = engine.energy()
    assertEquals(e.kineticEnergy + e.potentialEnergy, e.totalEnergy, 1e-15)
    assertTrue(e.totalEnergy > 0.0)
    assertTrue(e.isFinite())
  }

  @Test
  fun test41_spatialEnergyDensityIntegrationAgreement() {
    val allConfigs = listOf(
      AcousticBoundaryConditions.RIGID_RIGID,
      AcousticBoundaryConditions.OPEN_OPEN,
      AcousticBoundaryConditions.RIGID_OPEN,
      AcousticBoundaryConditions.OPEN_RIGID,
    )
    for (bc in allConfigs) {
      val duct = standardDuct(cellCount = 40, areaM2 = 0.12, boundaryConditions = bc)
      val init = AcousticInitialState.gaussianPressurePulse(duct, 18.0, 1.0, 0.16, AcousticPropagationDirection.RIGHT)
      val engine = AcousticWaveEngine(duct, init)
      assertTrue(engine.step(0.0025))
      val dens = engine.energyDensityCopy()
      var integrated = 0.0
      for (i in 0 until duct.cellCount) integrated += dens[i] * duct.cellVolumeM3
      val globalE = engine.energy().totalEnergy
      val relErr = abs(integrated - globalE) / globalE
      assertTrue("${bc.label}: density integration mismatch $relErr", relErr < 1e-12)
    }
  }

  @Test
  fun test42_energyUnitsAndCrossSectionalAreaScaling() {
    val d1 = standardDuct(cellCount = 40, areaM2 = 0.05)
    val d2 = standardDuct(cellCount = 40, areaM2 = 0.20) // 4× area
    val s1 = AcousticInitialState.gaussianPressurePulse(d1, 15.0, 1.0, 0.15, AcousticPropagationDirection.RIGHT)
    val s2 = AcousticInitialState.gaussianPressurePulse(d2, 15.0, 1.0, 0.15, AcousticPropagationDirection.RIGHT)
    val e1 = AcousticWaveEngine(d1, s1).energy()
    val e2 = AcousticWaveEngine(d2, s2).energy()
    assertEquals(4.0 * e1.potentialEnergy, e2.potentialEnergy, 1e-14)
    assertEquals(4.0 * e1.kineticEnergy, e2.kineticEnergy, 1e-14)
    assertEquals(4.0 * e1.totalEnergy, e2.totalEnergy, 1e-14)
  }

  @Test
  fun test43_intensitySignPositiveForRightTravelingWave() {
    val duct = standardDuct(cellCount = 120, lengthMeters = 4.0)
    val init = AcousticInitialState.gaussianPressurePulse(duct, 20.0, 2.0, 0.15, AcousticPropagationDirection.RIGHT)
    val engine = AcousticWaveEngine(duct, init)
    assertTrue(engine.step(0.001))
    val inten = engine.intensityCopy()
    val maxI = inten.maxOrNull()!!
    val minI = inten.minOrNull()!!
    assertTrue("Right wave should have strong positive intensity, got $maxI", maxI > 0.5)
    assertTrue("Right wave should not have large negative intensity, got $minI", minI >= -1e-3)
  }

  @Test
  fun test44_intensitySignNegativeForLeftTravelingWave() {
    val duct = standardDuct(cellCount = 120, lengthMeters = 4.0)
    val init = AcousticInitialState.gaussianPressurePulse(duct, 20.0, 2.0, 0.15, AcousticPropagationDirection.LEFT)
    val engine = AcousticWaveEngine(duct, init)
    assertTrue(engine.step(0.001))
    val inten = engine.intensityCopy()
    val minI = inten.minOrNull()!!
    val maxI = inten.maxOrNull()!!
    assertTrue("Left wave should have strong negative intensity, got $minI", minI < -0.5)
    assertTrue("Left wave should not have large positive intensity, got $maxI", maxI <= 1e-3)
  }

  @Test
  fun test45_totalPowerEqualsAreaTimesIntensity() {
    val duct = standardDuct(cellCount = 80, areaM2 = 0.075)
    val init = AcousticInitialState.gaussianPressurePulse(duct, 18.0, 1.0, 0.14, AcousticPropagationDirection.RIGHT)
    val engine = AcousticWaveEngine(duct, init)
    assertTrue(engine.step(0.0008))
    val inten = engine.intensityCopy()
    val power = engine.powerCopy()
    for (j in 0..duct.cellCount) {
      assertEquals(duct.crossSectionAreaM2 * inten[j], power[j], 1e-15)
    }
  }

  @Test
  fun test46_progressiveSinusoidalAverageIntensityAgreement() {
    val med = customMedium(rho = 1.2, c = 340.0)
    val duct = AcousticDuctParameters(
      lengthMeters = 4.0,
      crossSectionAreaM2 = 0.1,
      cellCount = 200,
      medium = med,
      boundaryConditions = AcousticBoundaryConditions.OPEN_OPEN,
    )
    val pPeak = 10.0
    val lambda = 1.0
    val k = 2.0 * PI / lambda
    val p = DoubleArray(duct.cellCount) { pPeak * sin(k * duct.cellCenterPositionAt(it)) }
    val u = DoubleArray(duct.faceCount) { (pPeak / med.characteristicImpedance) * sin(k * duct.facePositionAt(it)) }
    val engine = AcousticWaveEngine(
      duct,
      AcousticInitialState(p, u, AcousticBoundaryConditions.OPEN_OPEN),
    )

    val inten = engine.intensityCopy()
    var sumInterior = 0.0
    val count = duct.cellCount - 1
    for (j in 1 until duct.cellCount) sumInterior += inten[j]
    val spatialAvg = sumInterior / count
    val refAvg = AcousticWaveEngine.progressiveWaveAverageIntensity(med, pPeak, AcousticPropagationDirection.RIGHT)
    assertEquals(pPeak * pPeak / (2.0 * med.characteristicImpedance), refAvg, 1e-14)
    assertTrue(abs(spatialAvg - refAvg) / refAvg < 0.01)

    val refAvgLeft = AcousticWaveEngine.progressiveWaveAverageIntensity(med, pPeak, AcousticPropagationDirection.LEFT)
    assertEquals(-refAvg, refAvgLeft, 1e-14)
    assertEquals(duct.crossSectionAreaM2 * refAvg, AcousticWaveEngine.progressiveWaveAveragePower(duct, pPeak), 1e-14)
  }

  @Test
  fun test47_zeroStateEnergyAndIntensity() {
    val duct = standardDuct(cellCount = 20, boundaryConditions = AcousticBoundaryConditions.OPEN_OPEN)
    val engine = AcousticWaveEngine(duct, AcousticInitialState.equilibrium(duct))
    assertEquals(0.0, engine.energy().totalEnergy, 0.0)
    assertArrayEquals(DoubleArray(20), engine.energyDensityCopy(), 0.0)
    assertArrayEquals(DoubleArray(21), engine.intensityCopy(), 0.0)
    assertArrayEquals(DoubleArray(21), engine.powerCopy(), 0.0)
  }

  @Test
  fun test48_rigidRigidUniformPressureModeEnergy() {
    val duct = standardDuct(
      cellCount = 20,
      lengthMeters = 2.0,
      areaM2 = 0.1,
      medium = customMedium(rho = 1.25, c = 320.0),
      boundaryConditions = AcousticBoundaryConditions.RIGID_RIGID,
    )
    val p0 = 40.0
    val engine = AcousticWaveEngine(duct, AcousticInitialState.pressureNormalMode(duct, 0, p0))
    val expectedE = duct.totalVolumeM3 * p0 * p0 / (2.0 * duct.bulkModulusPa)
    assertEquals(0.0, engine.energy().kineticEnergy, 0.0)
    assertEquals(expectedE, engine.energy().potentialEnergy, 1e-15)
    assertEquals(expectedE, engine.energy().totalEnergy, 1e-15)
    assertArrayEquals(DoubleArray(duct.faceCount), engine.intensityCopy(), 0.0)
  }

  @Test
  fun test49_boundaryEnergyFluxConsistencyZeroNetFlux() {
    val configs = listOf(
      AcousticBoundaryConditions.RIGID_RIGID,
      AcousticBoundaryConditions.OPEN_OPEN,
      AcousticBoundaryConditions.RIGID_OPEN,
      AcousticBoundaryConditions.OPEN_RIGID,
    )
    for (bc in configs) {
      val duct = standardDuct(cellCount = 60, boundaryConditions = bc)
      val init = AcousticInitialState.gaussianPressurePulse(duct, 25.0, 1.0, 0.14, AcousticPropagationDirection.RIGHT)
      val engine = AcousticWaveEngine(duct, init)
      repeat(20) {
        assertTrue(engine.step(0.0005))
        val inten = engine.intensityCopy()
        val power = engine.powerCopy()
        assertEquals(0.0, inten[0], 0.0)
        assertEquals(0.0, inten[duct.cellCount], 0.0)
        assertEquals(0.0, power[0], 0.0)
        assertEquals(0.0, power[duct.cellCount], 0.0)
      }
    }
  }

  @Test
  fun test50_boundedEnergyErrorOverLongSimulationAllFourBoundaries() {
    val configs = listOf(
      AcousticBoundaryConditions.RIGID_RIGID,
      AcousticBoundaryConditions.OPEN_OPEN,
      AcousticBoundaryConditions.RIGID_OPEN,
      AcousticBoundaryConditions.OPEN_RIGID,
    )
    for (bc in configs) {
      val duct = standardDuct(cellCount = 64, lengthMeters = 2.0, boundaryConditions = bc)
      val init = AcousticInitialState.gaussianPressurePulse(duct, 20.0, 1.0, 0.14, AcousticPropagationDirection.RIGHT)
      val engine = AcousticWaveEngine(duct, init)
      val e0 = engine.initialTotalEnergy
      assertTrue(e0 > 0.0)

      val dt = duct.maxStableSubstepDt * 0.5
      var maxRelDrift = 0.0
      repeat(2500) {
        assertTrue(engine.step(dt))
        val relDrift = abs(engine.energy().totalEnergy - e0) / e0
        maxRelDrift = max(maxRelDrift, relDrift)
      }
      assertTrue(
        "${bc.label}: long-duration relative energy drift exceeded bound: $maxRelDrift",
        maxRelDrift < 0.02,
      )
      assertNotNull(engine.snapshot())
    }
  }
}
