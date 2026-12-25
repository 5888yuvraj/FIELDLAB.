package com.example.physics.acoustics

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * Deterministic pure-JVM JUnit test suite for Stage 6Z:
 * Time-Domain Causal Acoustic Relaxation Engine.
 */
class RelaxationAcousticWaveEngineTest {

  private fun standardMaterial(
    rho: Double = 1.2,
    c0: Double = 340.0,
    mechanisms: List<AcousticRelaxationMechanism>,
  ) = AcousticRelaxationMaterial(
    densityKgPerM3 = rho,
    relaxedSoundSpeedMPerS = c0,
    mechanisms = mechanisms,
  )

  private fun standardDuct(
    lengthMeters: Double = 2.0,
    areaM2: Double = 0.04,
    cellCount: Int = 100,
    material: AcousticRelaxationMaterial,
    bc: AcousticBoundaryConditions = AcousticBoundaryConditions.RIGID_RIGID,
  ) = RelaxationAcousticDuctParameters(
    lengthMeters = lengthMeters,
    crossSectionAreaM2 = areaM2,
    cellCount = cellCount,
    material = material,
    boundaryConditions = bc,
  )

  @Test
  fun test01_zeroRelaxationReproducesStage6RLosslessPropagation() {
    val rho = 1.2
    val c0 = 340.0
    val losslessMat = AcousticRelaxationMaterial.lossless(rho, c0)
    val allBcs = listOf(
      AcousticBoundaryConditions.RIGID_RIGID,
      AcousticBoundaryConditions.OPEN_OPEN,
      AcousticBoundaryConditions.RIGID_OPEN,
      AcousticBoundaryConditions.OPEN_RIGID,
    )

    for (bc in allBcs) {
      val relaxDuct = standardDuct(lengthMeters = 2.0, cellCount = 80, material = losslessMat, bc = bc)
      val stage6RDuct = relaxDuct.toRelaxedLosslessDuct()
      val init6R = AcousticInitialState.gaussianPressurePulse(
        parameters = stage6RDuct,
        amplitudePa = 15.0,
        centerMeters = 0.8,
        widthMeters = 0.12,
        direction = AcousticPropagationDirection.RIGHT,
      )
      val initRelax = RelaxationAcousticInitialState.fromLosslessState(init6R, relaxDuct)

      val engine6R = AcousticWaveEngine(stage6RDuct, init6R)
      val engineRelax = RelaxationAcousticWaveEngine(relaxDuct, initRelax)

      val dt = 0.5 * stage6RDuct.maxStableSubstepDt
      repeat(120) {
        assertTrue(engine6R.step(dt))
        assertTrue(engineRelax.step(dt))
      }

      val p6R = engine6R.pressureCopy()
      val pR = engineRelax.pressureCopy()
      val u6R = engine6R.velocityCopy()
      val uR = engineRelax.velocityCopy()
      for (i in p6R.indices) {
        assertEquals("${bc.label} pressure mismatch at cell $i", p6R[i], pR[i], 1e-10)
      }
      for (j in u6R.indices) {
        assertEquals("${bc.label} velocity mismatch at face $j", u6R[j], uR[j], 1e-12)
      }
      assertEquals(engine6R.energy().totalEnergy, engineRelax.energy().storedTotalEnergy, 1e-12)
      assertEquals(engine6R.energy().kineticEnergy, engineRelax.energy().kineticEnergy, 1e-12)
      assertEquals(engine6R.energy().potentialEnergy, engineRelax.energy().strainEnergy, 1e-12)
    }
  }

  @Test
  fun test02_zeroRelaxationProducesZeroPhysicalDissipation() {
    val mat = standardMaterial(
      mechanisms = listOf(
        AcousticRelaxationMechanism(0.0, 1e-4),
        AcousticRelaxationMechanism(0.0, 5e-3),
      ),
    )
    val duct = standardDuct(cellCount = 60, material = mat)
    val init = RelaxationAcousticInitialState.gaussianPressurePulse(
      parameters = duct,
      amplitudePa = 20.0,
      centerMeters = 1.0,
      widthMeters = 0.12,
      direction = AcousticPropagationDirection.RIGHT,
    )
    val engine = RelaxationAcousticWaveEngine(duct, init)
    val dt = 0.8 * duct.maxStableSubstepDt
    repeat(150) {
      assertTrue(engine.step(dt))
    }

    val energy = engine.energy()
    assertEquals(0.0, energy.relaxationMemoryEnergy, 0.0)
    assertEquals(0.0, energy.cumulativeRelaxationDissipation, 0.0)
    assertEquals(0.0, engine.cumulativeRelaxationDissipation, 0.0)
    assertTrue(engine.dissipationRateDensityCopy().all { it == 0.0 })
    assertTrue(engine.memoryCopy(0).all { it == 0.0 })
    assertTrue(engine.memoryCopy(1).all { it == 0.0 })
  }

  @Test
  fun test03_singleMechanismProducesAttenuationAndDispersion() {
    val rho = 1.2
    val c0 = 340.0
    val lossyMat = standardMaterial(rho, c0, listOf(AcousticRelaxationMechanism(0.35, 3e-4)))
    val losslessMat = AcousticRelaxationMaterial.lossless(rho, c0)

    val lossyDuct = standardDuct(lengthMeters = 3.0, cellCount = 150, material = lossyMat)
    val losslessDuct = standardDuct(lengthMeters = 3.0, cellCount = 150, material = losslessMat)

    val initLossy = RelaxationAcousticInitialState.gaussianPressurePulse(
      parameters = lossyDuct,
      amplitudePa = 20.0,
      centerMeters = 0.7,
      widthMeters = 0.08,
      direction = AcousticPropagationDirection.RIGHT,
      useUnrelaxedImpedance = true,
    )
    val initLossless = RelaxationAcousticInitialState.gaussianPressurePulse(
      parameters = losslessDuct,
      amplitudePa = 20.0,
      centerMeters = 0.7,
      widthMeters = 0.08,
      direction = AcousticPropagationDirection.RIGHT,
      useUnrelaxedImpedance = true,
    )

    val lossyEngine = RelaxationAcousticWaveEngine(lossyDuct, initLossy)
    val losslessEngine = RelaxationAcousticWaveEngine(losslessDuct, initLossless)

    val dt = 0.6 * lossyDuct.maxStableSubstepDt
    val steps = 80
    repeat(steps) {
      assertTrue(lossyEngine.step(dt))
      assertTrue(losslessEngine.step(dt))
    }

    // Attenuation: peak pressure and stored energy drop strictly below lossless reference.
    assertTrue(lossyEngine.maxAbsPressure() < losslessEngine.maxAbsPressure() * 0.98)
    assertTrue(lossyEngine.energy().storedTotalEnergy < losslessEngine.energy().storedTotalEnergy * 0.98)
    assertTrue(lossyEngine.cumulativeRelaxationDissipation > 0.0)

    // Normal positive dispersion: energy centroid of the lossy pulse advances ahead of c0 pulse.
    val lossyCentroid = energyCentroidX(lossyDuct, lossyEngine.energyDensityCopy())
    val losslessCentroid = energyCentroidX(losslessDuct, losslessEngine.energyDensityCopy())
    assertTrue(
      "Expected positive dispersion (lossy centroid $lossyCentroid > lossless $losslessCentroid)",
      lossyCentroid > losslessCentroid,
    )
  }

  @Test
  fun test04_multipleMechanismsCombineCorrectly() {
    val m1 = AcousticRelaxationMechanism(0.15, 2e-4)
    val m2 = AcousticRelaxationMechanism(0.25, 1.5e-3)
    val combinedMat = standardMaterial(mechanisms = listOf(m1, m2))
    val duct = standardDuct(lengthMeters = 2.0, cellCount = 80, material = combinedMat)
    val init = RelaxationAcousticInitialState.gaussianPressurePulse(
      parameters = duct,
      amplitudePa = 10.0,
      centerMeters = 1.0,
      widthMeters = 0.1,
      direction = AcousticPropagationDirection.RIGHT,
    )
    val engine = RelaxationAcousticWaveEngine(duct, init)

    // Initial unrelaxed pressure equals K0 * (e + m1 + m2) = K_inf * e identically.
    val k0 = duct.relaxedBulkModulusPa
    for (i in 0 until duct.cellCount) {
      val expectedP = k0 * (engine.strainAt(i) + engine.memoryAt(0, i) + engine.memoryAt(1, i))
      assertEquals(expectedP, engine.pressureAt(i), 1e-10)
    }

    val dt = 0.5 * duct.maxStableSubstepDt
    repeat(60) { assertTrue(engine.step(dt)) }

    // Memory energy equals sum of individual mechanism energies.
    val cellVol = duct.cellVolumeM3
    var expectedMemE = 0.0
    for (i in 0 until duct.cellCount) {
      val v0 = engine.memoryAt(0, i)
      val v1 = engine.memoryAt(1, i)
      expectedMemE += 0.5 * k0 * cellVol * (v0 * v0 / m1.strength + v1 * v1 / m2.strength)
    }
    assertEquals(expectedMemE, engine.energy().relaxationMemoryEnergy, 1e-13)
    assertTrue(engine.memoryCopy(0).any { abs(it) > 0.0 })
    assertTrue(engine.memoryCopy(1).any { abs(it) > 0.0 })
  }

  @Test
  fun test05_relaxationMemoryDecaysExactlyAfterStrainStops() {
    val delta = 0.30
    val tau = 5e-4
    val mat = standardMaterial(mechanisms = listOf(AcousticRelaxationMechanism(delta, tau)))
    val duct = standardDuct(lengthMeters = 1.0, cellCount = 16, material = mat)
    val e0 = 1e-5
    val m0 = 0.4 * delta * e0
    val init = RelaxationAcousticInitialState.uniformStrainWithMemory(
      parameters = duct,
      strainValue = e0,
      memoryValues = doubleArrayOf(m0),
    )
    val engine = RelaxationAcousticWaveEngine(duct, init)
    val initEnergy = engine.energy()
    val initMemE = initEnergy.relaxationMemoryEnergy
    val initStrainE = initEnergy.strainEnergy

    // Uniform strain + rigid walls => zero pressure gradient => u == 0 and e == e0 forever.
    val dt = 0.5 * duct.maxStableSubstepDt
    repeat(120) {
      assertTrue(engine.step(dt))
    }

    val t = engine.simulationTime
    val expectedM = m0 * exp(-t / tau)
    for (i in 0 until duct.cellCount) {
      assertEquals(e0, engine.strainAt(i), 1e-15)
      assertEquals(expectedM, engine.memoryAt(0, i), 1e-15)
      val expectedP = duct.relaxedBulkModulusPa * (e0 + expectedM)
      assertEquals(expectedP, engine.pressureAt(i), 1e-9)
    }

    // Exact energy conservation: lost memory energy == exact cumulative relaxation dissipation!
    val finalEnergy = engine.energy()
    assertEquals(initStrainE, finalEnergy.strainEnergy, 1e-15)
    assertEquals(0.0, finalEnergy.kineticEnergy, 0.0)
    val expectedDiss = initMemE * (1.0 - exp(-2.0 * t / tau))
    assertEquals(expectedDiss, finalEnergy.cumulativeRelaxationDissipation, 1e-13)
    assertEquals(0.0, finalEnergy.energyBalanceResidual, 1e-13)
  }

  @Test
  fun test06_relaxationDissipationNonNegativeAndMonotonic() {
    val mat = standardMaterial(
      mechanisms = listOf(
        AcousticRelaxationMechanism(0.25, 3e-4),
        AcousticRelaxationMechanism(0.10, 1e-3),
      ),
    )
    val duct = standardDuct(lengthMeters = 2.5, cellCount = 100, material = mat)
    val init = RelaxationAcousticInitialState.gaussianPressurePulse(
      parameters = duct,
      amplitudePa = 18.0,
      centerMeters = 0.9,
      widthMeters = 0.1,
      direction = AcousticPropagationDirection.RIGHT,
    )
    val engine = RelaxationAcousticWaveEngine(duct, init)
    val dt = 0.7 * duct.maxStableSubstepDt

    var prevQ = 0.0
    repeat(200) {
      assertTrue(engine.step(dt))
      val q = engine.cumulativeRelaxationDissipation
      assertTrue("Dissipation must be non-negative: $q", q >= 0.0)
      assertTrue("Dissipation must be monotonic: $q < $prevQ", q >= prevQ)
      prevQ = q
    }
    assertTrue(prevQ > 0.0)
    val finalEnergy = engine.energy()
    assertTrue(abs(finalEnergy.relativeEnergyBalanceResidual) < 2e-3)
  }

  @Test
  fun test07_lowFrequencyBehaviorApproachesRelaxedSoundSpeedC0() {
    val rho = 1.2
    val c0 = 340.0
    // Very fast relaxation (tau = 1e-6 s) compared to fundamental mode period T0 ≈ 2*4/340 ≈ 0.0235 s
    // => omega0 * tau ≈ 2.7e-4 << 1 => wave propagates near relaxed sound speed c0 (NOT c_inf = 588.9 m/s).
    val mat = standardMaterial(rho, c0, listOf(AcousticRelaxationMechanism(2.0, 1e-6)))
    val duct = standardDuct(lengthMeters = 4.0, cellCount = 60, material = mat)
    val init = RelaxationAcousticInitialState.strainNormalMode(
      parameters = duct,
      modeNumber = 1,
      strainAmplitude = 1e-5,
      initializeUnrelaxedMemory = false,
    )
    val engine = RelaxationAcousticWaveEngine(duct, init)
    val dt = 0.5 * duct.maxStableSubstepDt

    val tRelaxedQuarter = 0.25 * (2.0 * duct.lengthMeters / c0)
    val targetSteps = (tRelaxedQuarter / dt).toInt()
    val measuredZeroCross = findFirstStrainZeroCrossing(engine, cellIndex = 0, dt = dt, maxSteps = (targetSteps * 1.4).toInt())
    val measuredPeriod = 4.0 * measuredZeroCross
    val measuredSpeed = (2.0 * duct.lengthMeters) / measuredPeriod
    assertEquals(c0, measuredSpeed, c0 * 0.03)
    assertTrue(measuredSpeed < 0.75 * duct.unrelaxedSoundSpeedMPerS)
  }

  @Test
  fun test08_highFrequencyBehaviorApproachesUnrelaxedSoundSpeedCInf() {
    val rho = 1.2
    val c0 = 340.0
    // Very slow relaxation (tau = 1.0 s) compared to mode period T_inf ≈ 0.008 s
    // => omega_inf * tau >> 1 => wave propagates at unrelaxed c_inf = c0 * sqrt(1 + 2.0).
    val mat = standardMaterial(rho, c0, listOf(AcousticRelaxationMechanism(2.0, 1.0)))
    val cInf = mat.unrelaxedSoundSpeedMPerS
    val duct = standardDuct(lengthMeters = 2.0, cellCount = 60, material = mat)
    val init = RelaxationAcousticInitialState.strainNormalMode(
      parameters = duct,
      modeNumber = 1,
      strainAmplitude = 1e-5,
      initializeUnrelaxedMemory = true,
    )
    val engine = RelaxationAcousticWaveEngine(duct, init)
    val dt = 0.5 * duct.maxStableSubstepDt

    val tInfQuarter = 0.25 * (2.0 * duct.lengthMeters / cInf)
    val measuredZeroCross = findFirstStrainZeroCrossing(engine, cellIndex = 0, dt = dt, maxSteps = ((tInfQuarter / dt) * 1.6).toInt())
    val measuredSpeed = (2.0 * duct.lengthMeters) / (4.0 * measuredZeroCross)
    assertEquals(cInf, measuredSpeed, cInf * 0.02)
    assertTrue(measuredSpeed > 1.5 * c0)
  }

  @Test
  fun test09_timeDomainConstitutiveResponseMatchesStage6WComplexBulkModulus() {
    val m1 = AcousticRelaxationMechanism(0.25, 4e-4)
    val m2 = AcousticRelaxationMechanism(0.15, 1.5e-3)
    val mat = standardMaterial(1.2, 340.0, listOf(m1, m2))
    val k0 = mat.relaxedBulkModulusPa
    val testFreqs = listOf(40.0, 200.0, 400.0, 1200.0, 4000.0)

    for (freqHz in testFreqs) {
      val omega = 2.0 * PI * freqHz
      val period = 1.0 / freqHz
      val stepsPerCycle = 1024
      val dt = period / stepsPerCycle
      val totalCycles = 20

      var mem1 = 0.0
      var mem2 = 0.0
      var prevE = 0.0
      var sinProj = 0.0
      var cosProj = 0.0
      val eAmp = 1e-5

      for (n in 1..(totalCycles * stepsPerCycle)) {
        val t = n * dt
        val curE = eAmp * sin(omega * t)
        val dE = curE - prevE
        mem1 = RelaxationAcousticWaveEngine.advanceConstitutiveMemory(m1.strength, m1.relaxationTimeSeconds, mem1, dE, dt)
        mem2 = RelaxationAcousticWaveEngine.advanceConstitutiveMemory(m2.strength, m2.relaxationTimeSeconds, mem2, dE, dt)
        prevE = curE

        if (n > (totalCycles - 1) * stepsPerCycle) {
          val pVal = k0 * (curE + mem1 + mem2)
          sinProj += pVal * sin(omega * t)
          cosProj += pVal * cos(omega * t)
        }
      }

      // Under e^{+jωt}: e(t) = Im(e_0 e^{jωt}) => p(t) = e_0 [Re(K*) sin(ωt) + Im(K*) cos(ωt)].
      val kRealMeasured = (2.0 / (stepsPerCycle * eAmp)) * sinProj
      val kImagMeasured = (2.0 / (stepsPerCycle * eAmp)) * cosProj
      val ref = AcousticRelaxationAnalysis.evaluate(mat, freqHz)

      assertEquals("Re(K*) mismatch at $freqHz Hz", ref.bulkModulus.real, kRealMeasured, ref.bulkModulus.real * 1e-3)
      assertEquals("Im(K*) mismatch at $freqHz Hz", ref.bulkModulus.imag, kImagMeasured, max(ref.bulkModulus.real * 1e-4, ref.bulkModulus.imag * 1e-3))
    }
  }

  @Test
  fun test10_numericalPropagationAgreesWithAnalyticalAttenuationAndPhase() {
    // Weak single relaxation where alpha * c_p closely predicts standing-mode decay rate.
    val rho = 1.2
    val c0 = 340.0
    val delta = 0.12
    val fTarget = 250.0
    val tau = 1.0 / (2.0 * PI * fTarget) // Peak attenuation right near fundamental mode
    val mat = standardMaterial(rho, c0, listOf(AcousticRelaxationMechanism(delta, tau)))

    val modeNum = 2
    val length = (modeNum * c0) / (2.0 * fTarget) // Mode 2 resonates right near fTarget!
    val duct = standardDuct(lengthMeters = length, cellCount = 120, material = mat)
    val init = RelaxationAcousticInitialState.strainNormalMode(
      parameters = duct,
      modeNumber = modeNum,
      strainAmplitude = 1e-5,
      initializeUnrelaxedMemory = true,
    )
    val engine = RelaxationAcousticWaveEngine(duct, init)

    val ref = AcousticRelaxationAnalysis.evaluate(mat, fTarget)
    val expectedGamma = ref.attenuationNpPerM * ref.phaseVelocityMPerS // Amplitude decay rate s^-1
    val expectedOmega = 2.0 * PI * (modeNum * ref.phaseVelocityMPerS) / (2.0 * length)

    val dt = 0.4 * duct.maxStableSubstepDt
    val totalTime = 4.0 / fTarget
    val totalSteps = (totalTime / dt).toInt()
    val peaks = ArrayList<Pair<Double, Double>>()
    var prevPrev = 0.0
    var prev = abs(engine.pressureAt(0))

    repeat(totalSteps) {
      assertTrue(engine.step(dt))
      val cur = abs(engine.pressureAt(0))
      if (it >= 2 && prev >= prevPrev && prev >= cur && prev > 0.1) {
        peaks.add((engine.simulationTime - dt) to prev)
      }
      prevPrev = prev
      prev = cur
    }

    assertTrue("Expected at least 5 half-cycle peaks, got ${peaks.size}", peaks.size >= 5)
    // Measure average half-period => oscillation angular frequency.
    val tSpan = peaks.last().first - peaks.first().first
    val halfCycles = peaks.size - 1
    val measuredOmega = (halfCycles * PI) / tSpan
    assertEquals("Phase angular frequency mismatch", expectedOmega, measuredOmega, expectedOmega * 0.05)

    // Measure amplitude decay rate from envelope peaks (skipping initial transient peak 0).
    val pStart = peaks[1]
    val pEnd = peaks.last()
    val measuredGamma = ln(pStart.second / pEnd.second) / (pEnd.first - pStart.first)
    assertEquals("Attenuation decay rate mismatch", expectedGamma, measuredGamma, expectedGamma * 0.12)
  }

  @Test
  fun test11_allFourBoundaryConfigurationsWorkCorrectly() {
    val mat = standardMaterial(mechanisms = listOf(AcousticRelaxationMechanism(0.2, 4e-4)))
    val bcs = listOf(
      AcousticBoundaryConditions.RIGID_RIGID,
      AcousticBoundaryConditions.OPEN_OPEN,
      AcousticBoundaryConditions.RIGID_OPEN,
      AcousticBoundaryConditions.OPEN_RIGID,
    )
    for (bc in bcs) {
      val duct = standardDuct(lengthMeters = 2.0, cellCount = 80, material = mat, bc = bc)
      val init = RelaxationAcousticInitialState.gaussianPressurePulse(
        parameters = duct,
        amplitudePa = 15.0,
        centerMeters = 1.0,
        widthMeters = 0.1,
        direction = AcousticPropagationDirection.RIGHT,
      )
      val engine = RelaxationAcousticWaveEngine(duct, init)
      val dt = 0.6 * duct.maxStableSubstepDt
      repeat(140) {
        assertTrue("${bc.label} step failed", engine.step(dt))
      }
      assertTrue("${bc.label} energy must be finite", engine.energy().isFinite())
      assertTrue("${bc.label} dissipation must be > 0", engine.cumulativeRelaxationDissipation > 0.0)
      assertTrue("${bc.label} balance residual must stay small", abs(engine.energy().relativeEnergyBalanceResidual) < 2e-3)
    }

    // Explicitly verify reflection polarity at right wall: rigid => +p, open => -p.
    val rigidDuct = standardDuct(lengthMeters = 2.0, cellCount = 100, material = AcousticRelaxationMaterial.lossless(1.2, 340.0), bc = AcousticBoundaryConditions.RIGID_RIGID)
    val openDuct = standardDuct(lengthMeters = 2.0, cellCount = 100, material = AcousticRelaxationMaterial.lossless(1.2, 340.0), bc = AcousticBoundaryConditions.RIGID_OPEN)
    val rigidEngine = RelaxationAcousticWaveEngine(
      rigidDuct,
      RelaxationAcousticInitialState.gaussianPressurePulse(rigidDuct, 20.0, 1.4, 0.08, AcousticPropagationDirection.RIGHT),
    )
    val openEngine = RelaxationAcousticWaveEngine(
      openDuct,
      RelaxationAcousticInitialState.gaussianPressurePulse(openDuct, 20.0, 1.4, 0.08, AcousticPropagationDirection.RIGHT),
    )
    val tReflect = 1.2 / 340.0
    val dt = 0.5 * rigidDuct.maxStableSubstepDt
    val nSteps = (tReflect / dt).toInt()
    repeat(nSteps) {
      assertTrue(rigidEngine.step(dt))
      assertTrue(openEngine.step(dt))
    }
    val rigidPeak = rigidEngine.pressureCopy().max()
    val openMin = openEngine.pressureCopy().min()
    assertTrue("Rigid reflection should be positive (got $rigidPeak)", rigidPeak > 10.0)
    assertTrue("Open reflection should invert negative (got $openMin)", openMin < -10.0)
  }

  @Test
  fun test12_rigidWallsEnforceExactZeroParticleVelocity() {
    val mat = standardMaterial(mechanisms = listOf(AcousticRelaxationMechanism(0.3, 3e-4)))
    val bcs = listOf(
      AcousticBoundaryConditions.RIGID_RIGID,
      AcousticBoundaryConditions.RIGID_OPEN,
      AcousticBoundaryConditions.OPEN_RIGID,
    )
    for (bc in bcs) {
      val duct = standardDuct(lengthMeters = 2.0, cellCount = 64, material = mat, bc = bc)
      val init = RelaxationAcousticInitialState.gaussianPressurePulse(duct, 25.0, 1.0, 0.1, AcousticPropagationDirection.RIGHT)
      val engine = RelaxationAcousticWaveEngine(duct, init)
      val dt = 0.7 * duct.maxStableSubstepDt
      repeat(100) {
        assertTrue(engine.step(dt))
        if (bc.left == AcousticEndCondition.RIGID_CLOSED) {
          assertEquals(0.0, engine.velocityAt(0), 0.0)
        }
        if (bc.right == AcousticEndCondition.RIGID_CLOSED) {
          assertEquals(0.0, engine.velocityAt(duct.cellCount), 0.0)
        }
      }
    }
  }

  @Test
  fun test13_openBoundariesTrackZeroIdealFluxAndPreserveReflectionEnergyBalance() {
    val mat = standardMaterial(mechanisms = listOf(AcousticRelaxationMechanism(0.15, 5e-4)))
    val duct = standardDuct(lengthMeters = 2.0, cellCount = 80, material = mat, bc = AcousticBoundaryConditions.OPEN_OPEN)
    val init = RelaxationAcousticInitialState.gaussianPressurePulse(duct, 20.0, 1.0, 0.1, AcousticPropagationDirection.RIGHT)
    val engine = RelaxationAcousticWaveEngine(duct, init)
    val dt = 0.5 * duct.maxStableSubstepDt

    var maxOpenVel = 0.0
    repeat(180) {
      assertTrue(engine.step(dt))
      maxOpenVel = max(maxOpenVel, max(abs(engine.velocityAt(0)), abs(engine.velocityAt(duct.cellCount))))
      val inten = engine.intensityCopy()
      assertEquals(0.0, inten[0], 0.0)
      assertEquals(0.0, inten[duct.cellCount], 0.0)
    }

    assertTrue("Open boundaries must permit nonzero particle velocity", maxOpenVel > 1e-3)
    assertEquals(
      "Ideal pressure-release boundary (p_face = 0, no radiation impedance) has zero net energy outflow",
      0.0,
      engine.cumulativeBoundaryEnergyOutflow,
      0.0,
    )
    assertTrue(abs(engine.energy().relativeEnergyBalanceResidual) < 2e-3)
  }

  @Test
  fun test14_cflCalculationsEnforceUnrelaxedSpeedCInf() {
    val rho = 1.2
    val c0 = 340.0
    // delta = 3.0 => c_inf = 2.0 * c0 = 680 m/s!
    val mat = standardMaterial(rho, c0, listOf(AcousticRelaxationMechanism(3.0, 5e-4)))
    assertEquals(2.0 * c0, mat.unrelaxedSoundSpeedMPerS, 1e-12)

    val duct = standardDuct(lengthMeters = 2.0, cellCount = 100, material = mat)
    val expectedMaxDt = (MAX_ACOUSTIC_COURANT_NUMBER * duct.dx) / mat.unrelaxedSoundSpeedMPerS
    assertEquals(expectedMaxDt, duct.maxStableSubstepDt, 1e-15)
    assertTrue(duct.maxStableSubstepDt < duct.toRelaxedLosslessDuct().maxStableSubstepDt)

    val init = RelaxationAcousticInitialState.gaussianPressurePulse(duct, 10.0, 1.0, 0.1, AcousticPropagationDirection.RIGHT)
    val engine = RelaxationAcousticWaveEngine(duct, init)

    // Choose dt safe for c0 (C0 = 0.7 <= 0.9) but UNSAFE for c_inf (C_inf = 1.4 > 0.9).
    val dtAboveCInf = (1.4 * duct.dx) / mat.unrelaxedSoundSpeedMPerS
    assertTrue((c0 * dtAboveCInf) / duct.dx < MAX_ACOUSTIC_COURANT_NUMBER)
    assertTrue(duct.unrelaxedCourantNumber(dtAboveCInf) > MAX_ACOUSTIC_COURANT_NUMBER)

    assertTrue(engine.step(dtAboveCInf))
    assertTrue("Must substep based on c_inf, got ${engine.lastSubsteps}", engine.lastSubsteps >= 2)
    assertTrue("Substep CFL must remain <= 0.9, got ${engine.lastCourantNumber}", engine.lastCourantNumber <= MAX_ACOUSTIC_COURANT_NUMBER)
  }

  @Test
  fun test15_strongRelaxationAndExtremeValidRelaxationTimesRemainStable() {
    val cases = listOf(
      listOf(AcousticRelaxationMechanism(10.0, 5e-4)), // Strong relaxation strength
      listOf(AcousticRelaxationMechanism(0.5, 1e-12)), // Ultra-stiff fast relaxation
      listOf(AcousticRelaxationMechanism(0.5, 1e6)),   // Ultra-slow frozen relaxation
      listOf(
        AcousticRelaxationMechanism(0.3, 1e-10),
        AcousticRelaxationMechanism(0.4, 5e-4),
        AcousticRelaxationMechanism(0.3, 1e2),
      ), // Multi-decade spread
    )

    for (mechs in cases) {
      val mat = standardMaterial(mechanisms = mechs)
      val duct = standardDuct(lengthMeters = 2.0, cellCount = 60, material = mat)
      val init = RelaxationAcousticInitialState.gaussianPressurePulse(duct, 15.0, 1.0, 0.1, AcousticPropagationDirection.RIGHT)
      val engine = RelaxationAcousticWaveEngine(duct, init)
      val dt = 0.8 * duct.maxStableSubstepDt
      var prevQ = 0.0
      repeat(100) {
        assertTrue(engine.step(dt))
        val e = engine.energy()
        assertTrue(e.isFinite())
        assertTrue(e.cumulativeRelaxationDissipation >= prevQ)
        prevQ = e.cumulativeRelaxationDissipation
        assertTrue(e.storedTotalEnergy <= e.initialTotalEnergy * 1.05)
      }
    }
  }

  @Test
  fun test16_invalidInputsAndOverflowRejectedAtomically() {
    val mat = standardMaterial(mechanisms = listOf(AcousticRelaxationMechanism(0.25, 4e-4)))
    val duct = standardDuct(lengthMeters = 2.0, cellCount = 40, material = mat)
    val init = RelaxationAcousticInitialState.gaussianPressurePulse(duct, 12.0, 1.0, 0.1, AcousticPropagationDirection.RIGHT)
    val engine = RelaxationAcousticWaveEngine(duct, init, maxInternalSubsteps = 8)

    assertTrue(engine.step(0.5 * duct.maxStableSubstepDt))
    val snapBefore = engine.snapshot()

    assertFalse(engine.step(0.0))
    assertFalse(engine.step(-1e-4))
    assertFalse(engine.step(Double.NaN))
    assertFalse(engine.step(Double.POSITIVE_INFINITY))
    // Requires > 8 internal substeps -> rejected atomically.
    assertFalse(engine.step(20.0 * duct.maxStableSubstepDt))

    assertEquals(snapBefore.timeSeconds, engine.simulationTime, 0.0)
    assertEquals(snapBefore.stepCount, engine.stepCount)
    assertEquals(snapBefore.lastSubsteps, engine.lastSubsteps)
    assertEquals(snapBefore.lastCourantNumber, engine.lastCourantNumber, 0.0)
    assertEquals(snapBefore.energy.cumulativeRelaxationDissipation, engine.cumulativeRelaxationDissipation, 0.0)
    assertArrayEquals(snapBefore.pressureCopy(), engine.pressureCopy(), 0.0)
    assertArrayEquals(snapBefore.strainCopy(), engine.strainCopy(), 0.0)
    assertArrayEquals(snapBefore.velocityCopy(), engine.velocityCopy(), 0.0)
    assertArrayEquals(snapBefore.memoryCopy(0), engine.memoryCopy(0), 0.0)

    // Invalid constructor preconditions must throw IllegalArgumentException.
    expectIllegalArgument {
      val zeroMat = AcousticRelaxationMaterial.lossless(1.2, 340.0)
      val zDuct = standardDuct(cellCount = 10, material = zeroMat)
      val badMem = RelaxationAcousticInitialState.uniformStrainWithMemory(zDuct, 1e-5, doubleArrayOf(1e-6))
      RelaxationAcousticWaveEngine(zDuct, badMem)
    }
    expectIllegalArgument {
      RelaxationAcousticInitialState(
        strain = DoubleArray(10),
        velocity = DoubleArray(11).also { it[0] = 0.5 },
        memoryVariables = arrayOf(DoubleArray(10)),
        boundaryConditions = AcousticBoundaryConditions.RIGID_RIGID,
      )
    }
  }

  @Test
  fun test17_repeatedRunsAndResetAreDeterministic() {
    val mat = standardMaterial(mechanisms = listOf(AcousticRelaxationMechanism(0.25, 3e-4), AcousticRelaxationMechanism(0.15, 9e-4)))
    val duct = standardDuct(lengthMeters = 2.0, cellCount = 60, material = mat)
    val init = RelaxationAcousticInitialState.gaussianPressurePulse(duct, 16.0, 0.9, 0.1, AcousticPropagationDirection.RIGHT)

    val e1 = RelaxationAcousticWaveEngine(duct, init)
    val e2 = RelaxationAcousticWaveEngine(duct, init)
    val dt = 0.65 * duct.maxStableSubstepDt
    repeat(80) {
      assertTrue(e1.step(dt))
      assertTrue(e2.step(dt))
    }

    assertArrayEquals(e1.pressureCopy(), e2.pressureCopy(), 0.0)
    assertArrayEquals(e1.strainCopy(), e2.strainCopy(), 0.0)
    assertArrayEquals(e1.velocityCopy(), e2.velocityCopy(), 0.0)
    assertArrayEquals(e1.memoryCopy(0), e2.memoryCopy(0), 0.0)
    assertArrayEquals(e1.memoryCopy(1), e2.memoryCopy(1), 0.0)
    assertEquals(e1.cumulativeRelaxationDissipation, e2.cumulativeRelaxationDissipation, 0.0)

    val savedP = e1.pressureCopy()
    val savedQ = e1.cumulativeRelaxationDissipation
    e1.reset()
    assertEquals(0.0, e1.simulationTime, 0.0)
    assertEquals(0L, e1.stepCount)
    assertEquals(0.0, e1.cumulativeRelaxationDissipation, 0.0)
    repeat(80) { assertTrue(e1.step(dt)) }
    assertArrayEquals(savedP, e1.pressureCopy(), 0.0)
    assertEquals(savedQ, e1.cumulativeRelaxationDissipation, 0.0)
  }

  @Test
  fun test18_energyBalanceResidualShrinksWithTimestepRefinementAndSnapshotsAreImmutable() {
    val mat = standardMaterial(mechanisms = listOf(AcousticRelaxationMechanism(0.3, 4e-4)))
    val duct = standardDuct(lengthMeters = 2.0, cellCount = 80, material = mat)
    val init = RelaxationAcousticInitialState.gaussianPressurePulse(duct, 15.0, 1.0, 0.1, AcousticPropagationDirection.RIGHT)

    val coarse = RelaxationAcousticWaveEngine(duct, init)
    val fine = RelaxationAcousticWaveEngine(duct, init)
    val totalTime = 40 * (0.6 * duct.maxStableSubstepDt)
    val dtCoarse = totalTime / 40.0
    val dtFine = totalTime / 160.0

    repeat(40) { assertTrue(coarse.step(dtCoarse)) }
    repeat(160) { assertTrue(fine.step(dtFine)) }

    val rCoarse = abs(coarse.energy().relativeEnergyBalanceResidual)
    val rFine = abs(fine.energy().relativeEnergyBalanceResidual)
    assertTrue("Expected finer dt residual ($rFine) < coarse residual ($rCoarse)", rFine < rCoarse)
    assertTrue("Physical dissipation must match closely across dt refinement",
      abs(coarse.cumulativeRelaxationDissipation - fine.cumulativeRelaxationDissipation) / fine.cumulativeRelaxationDissipation < 0.01,
    )

    // Snapshot immutability check.
    val snap = fine.snapshot()
    val snapP = snap.pressureCopy()
    val mutated = snap.pressureCopy()
    mutated[0] = 99999.0
    assertEquals(snapP[0], snap.pressureAt(0), 0.0)
  }

  private fun energyCentroidX(duct: RelaxationAcousticDuctParameters, density: DoubleArray): Double {
    var num = 0.0
    var den = 0.0
    for (i in density.indices) {
      num += duct.cellCenterPositionAt(i) * density[i]
      den += density[i]
    }
    return num / den
  }

  private fun findFirstStrainZeroCrossing(
    engine: RelaxationAcousticWaveEngine,
    cellIndex: Int,
    dt: Double,
    maxSteps: Int,
  ): Double {
    var prevT = engine.simulationTime
    var prevE = engine.strainAt(cellIndex)
    for (step in 1..maxSteps) {
      assertTrue(engine.step(dt))
      val curT = engine.simulationTime
      val curE = engine.strainAt(cellIndex)
      if (prevE > 0.0 && curE <= 0.0) {
        val frac = prevE / (prevE - curE)
        return prevT + frac * (curT - prevT)
      }
      prevT = curT
      prevE = curE
    }
    fail("Strain did not cross zero within $maxSteps steps")
    return 0.0
  }

  private fun expectIllegalArgument(block: () -> Unit) {
    try {
      block()
      fail("Expected IllegalArgumentException")
    } catch (_: IllegalArgumentException) {
      // Expected.
    }
  }
}
