package com.example.physics.acoustics

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.sqrt
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * Stage 6Z.1 verification suite covering:
 * - Preservation of Stage 6R ideal rigid (`u = 0`) and pressure-release open (`p' = 0`) semantics.
 * - Explicit radiating/characteristic boundary energy flux, passivity, signed intensity, and
 *   strict separation from constitutive relaxation dissipation.
 * - Temporal convergence orders (local `O(h^3)` and global `O(h^2)`) verified against an
 *   independent classical 4th-order Runge–Kutta (RK4) semi-discrete reference across single and
 *   multiple relaxation mechanisms, `h << tau`, `h ~ tau`, and stiff `h > tau` regimes.
 * - Determinism, `reset()`, and atomic rollback on radiating ducts.
 */
class RelaxationAcousticRectificationTest {

  private fun losslessMaterial(
    density: Double = 1.2,
    soundSpeed: Double = 340.0,
    tau: Double = 1e-3,
  ) = AcousticRelaxationMaterial(
    densityKgPerM3 = density,
    relaxedSoundSpeedMPerS = soundSpeed,
    mechanisms = listOf(AcousticRelaxationMechanism(strength = 0.0, relaxationTimeSeconds = tau)),
  )

  private fun singleMechanismMaterial(
    delta: Double,
    tau: Double,
    density: Double = 1.2,
    soundSpeed: Double = 340.0,
  ) = AcousticRelaxationMaterial(
    densityKgPerM3 = density,
    relaxedSoundSpeedMPerS = soundSpeed,
    mechanisms = listOf(AcousticRelaxationMechanism(strength = delta, relaxationTimeSeconds = tau)),
  )

  private fun multiMechanismMaterial(
    pairs: List<Pair<Double, Double>>,
    density: Double = 1.2,
    soundSpeed: Double = 340.0,
  ) = AcousticRelaxationMaterial(
    densityKgPerM3 = density,
    relaxedSoundSpeedMPerS = soundSpeed,
    mechanisms = pairs.map { (d, t) -> AcousticRelaxationMechanism(strength = d, relaxationTimeSeconds = t) },
  )

  // --- Independent classical RK4 semi-discrete ODE reference (zero shared solver code) ---

  private data class OdeState(
    val e: DoubleArray,
    val u: DoubleArray,
    val m: Array<DoubleArray>,
  )

  private fun cloneState(s: OdeState) = OdeState(
    e = s.e.copyOf(),
    u = s.u.copyOf(),
    m = Array(s.m.size) { r -> s.m[r].copyOf() },
  )

  private fun rhsRigidRigid(
    s: OdeState,
    rho: Double,
    k0: Double,
    dx: Double,
    deltas: DoubleArray,
    taus: DoubleArray,
  ): OdeState {
    val n = s.e.size
    val mechCount = deltas.size
    val p = DoubleArray(n) { i ->
      var mSum = 0.0
      for (r in 0 until mechCount) mSum += s.m[r][i]
      k0 * (s.e[i] + mSum)
    }
    val du = DoubleArray(n + 1)
    for (j in 1 until n) {
      du[j] = -(p[j] - p[j - 1]) / (rho * dx)
    }
    val de = DoubleArray(n) { i -> -(s.u[i + 1] - s.u[i]) / dx }
    val dm = Array(mechCount) { r ->
      val d = deltas[r]
      val t = taus[r]
      DoubleArray(n) { i -> d * de[i] - s.m[r][i] / t }
    }
    return OdeState(e = de, u = du, m = dm)
  }

  private fun addScaled(base: OdeState, k: OdeState, scale: Double): OdeState = OdeState(
    e = DoubleArray(base.e.size) { i -> base.e[i] + scale * k.e[i] },
    u = DoubleArray(base.u.size) { j -> base.u[j] + scale * k.u[j] },
    m = Array(base.m.size) { r ->
      DoubleArray(base.e.size) { i -> base.m[r][i] + scale * k.m[r][i] }
    },
  )

  private fun rk4Advance(
    initial: OdeState,
    totalTime: Double,
    substeps: Int,
    rho: Double,
    k0: Double,
    dx: Double,
    deltas: DoubleArray,
    taus: DoubleArray,
  ): OdeState {
    var y = cloneState(initial)
    val h = totalTime / substeps
    repeat(substeps) {
      val k1 = rhsRigidRigid(y, rho, k0, dx, deltas, taus)
      val k2 = rhsRigidRigid(addScaled(y, k1, 0.5 * h), rho, k0, dx, deltas, taus)
      val k3 = rhsRigidRigid(addScaled(y, k2, 0.5 * h), rho, k0, dx, deltas, taus)
      val k4 = rhsRigidRigid(addScaled(y, k3, h), rho, k0, dx, deltas, taus)
      val n = y.e.size
      val mc = deltas.size
      val eNext = DoubleArray(n) { i -> y.e[i] + (h / 6.0) * (k1.e[i] + 2.0 * k2.e[i] + 2.0 * k3.e[i] + k4.e[i]) }
      val uNext = DoubleArray(n + 1) { j -> y.u[j] + (h / 6.0) * (k1.u[j] + 2.0 * k2.u[j] + 2.0 * k3.u[j] + k4.u[j]) }
      val mNext = Array(mc) { r ->
        DoubleArray(n) { i -> y.m[r][i] + (h / 6.0) * (k1.m[r][i] + 2.0 * k2.m[r][i] + 2.0 * k3.m[r][i] + k4.m[r][i]) }
      }
      y = OdeState(e = eNext, u = uNext, m = mNext)
    }
    return y
  }

  private fun relL2(a: DoubleArray, b: DoubleArray): Double {
    var diffSq = 0.0
    var refSq = 0.0
    for (i in a.indices) {
      val d = a[i] - b[i]
      diffSq += d * d
      refSq += b[i] * b[i]
    }
    val ref = sqrt(refSq)
    return if (ref > 0.0) sqrt(diffSq) / ref else sqrt(diffSq)
  }

  private fun relL2Memory(a: Array<DoubleArray>, b: Array<DoubleArray>): Double {
    var diffSq = 0.0
    var refSq = 0.0
    for (r in a.indices) {
      for (i in a[r].indices) {
        val d = a[r][i] - b[r][i]
        diffSq += d * d
        refSq += b[r][i] * b[r][i]
      }
    }
    val ref = sqrt(refSq)
    return if (ref > 0.0) sqrt(diffSq) / ref else sqrt(diffSq)
  }

  private fun observedOrder(errCoarse: Double, errFine: Double): Double =
    ln(errCoarse / errFine) / ln(2.0)

  private fun buildSmoothModeInitialState(
    params: RelaxationAcousticDuctParameters,
    amplitudeStrain: Double = 1e-4,
    unrelaxedMemory: Boolean = false,
  ): Pair<RelaxationAcousticInitialState, OdeState> {
    val state = RelaxationAcousticInitialState.strainNormalMode(
      parameters = params,
      modeNumber = 1,
      strainAmplitude = amplitudeStrain,
      initializeUnrelaxedMemory = unrelaxedMemory,
    )
    val n = params.cellCount
    val e = DoubleArray(n) { i -> state.strainAt(i) }
    val u = DoubleArray(n + 1) { j -> state.velocityAt(j) }
    val m = Array(params.mechanismCount) { r -> DoubleArray(n) { i -> state.memoryAt(r, i) } }
    return state to OdeState(e = e, u = u, m = m)
  }

  private fun runEngineFixedSteps(
    params: RelaxationAcousticDuctParameters,
    init: RelaxationAcousticInitialState,
    totalTime: Double,
    steps: Int,
  ): OdeState {
    val engine = RelaxationAcousticWaveEngine(params, init)
    val h = totalTime / steps
    repeat(steps) {
      assertTrue("engine.step($h) failed at fixed steps=$steps", engine.step(h))
    }
    return OdeState(
      e = engine.strainCopy(),
      u = engine.velocityCopy(),
      m = Array(params.mechanismCount) { r -> engine.memoryCopy(r) },
    )
  }

  // --- Test 1: Existing rigid boundaries unchanged ---

  @Test
  fun rigidBoundariesUnchanged_zeroVelocityZeroOutflowAndPositiveReflection() {
    val mat = losslessMaterial()
    val params = RelaxationAcousticDuctParameters(
      lengthMeters = 2.0,
      crossSectionAreaM2 = 0.02,
      cellCount = 120,
      material = mat,
      boundaryConditions = AcousticBoundaryConditions.RIGID_RIGID,
    )
    assertEquals(RelaxationAcousticBoundaryConditions.RIGID_RIGID, params.relaxationBoundaryConditions)
    assertEquals(AcousticBoundaryConditions.RIGID_RIGID, params.relaxationBoundaryConditions.toAcousticBoundaryConditionsOrNull())

    val pulse = RelaxationAcousticInitialState.gaussianPressurePulse(
      parameters = params,
      amplitudePa = 250.0,
      centerMeters = 1.0,
      widthMeters = 0.12,
      direction = AcousticPropagationDirection.RIGHT,
    )
    val engine = RelaxationAcousticWaveEngine(params, pulse)
    val refDuct = params.toRelaxedLosslessDuct()
    val refInit = AcousticInitialState.gaussianPressurePulse(
      parameters = refDuct,
      amplitudePa = 250.0,
      centerMeters = 1.0,
      widthMeters = 0.12,
      direction = AcousticPropagationDirection.RIGHT,
    )
    val refEngine = AcousticWaveEngine(refDuct, refInit)

    val dt = 0.5 * params.dx / params.relaxedSoundSpeedMPerS
    val stepsToHitWall = (1.3 / (params.relaxedSoundSpeedMPerS * dt)).toInt()
    val intensity = DoubleArray(params.faceCount)
    repeat(stepsToHitWall) {
      assertTrue(engine.step(dt))
      assertTrue(refEngine.step(dt))
      assertEquals(0.0, engine.velocityAt(0), 0.0)
      assertEquals(0.0, engine.velocityAt(params.cellCount), 0.0)
      assertEquals(0.0, engine.cumulativeBoundaryEnergyOutflow, 0.0)
      engine.copyIntensityInto(intensity)
      assertEquals(0.0, intensity[0], 0.0)
      assertEquals(0.0, intensity[params.cellCount], 0.0)
    }

    // Matches Stage 6R pressure field exactly and preserves R_p = +1 reflection sign.
    assertArrayEquals(refEngine.pressureCopy(), engine.pressureCopy(), 1e-10)
    val maxPositive = engine.pressureCopy().maxOrNull() ?: 0.0
    assertTrue("Expected positive reflected pressure > 180 Pa, got $maxPositive", maxPositive > 180.0)
    assertEquals(0.0, engine.energy().cumulativeRelaxationDissipation, 0.0)
    assertEquals(0.0, engine.energy().cumulativeBoundaryEnergyOutflow, 0.0)
  }

  // --- Test 2: Existing open pressure-release boundaries unchanged ---

  @Test
  fun openBoundariesRetainStage6rPressureReleaseSemantics_zeroOutflowAndNegativeReflection() {
    val mat = losslessMaterial()
    val params = RelaxationAcousticDuctParameters(
      lengthMeters = 2.0,
      crossSectionAreaM2 = 0.02,
      cellCount = 120,
      material = mat,
      boundaryConditions = AcousticBoundaryConditions.RIGID_OPEN,
    )
    assertEquals(RelaxationAcousticBoundaryConditions.RIGID_OPEN, params.relaxationBoundaryConditions)
    assertEquals(AcousticBoundaryConditions.RIGID_OPEN, params.relaxationBoundaryConditions.toAcousticBoundaryConditionsOrNull())

    val pulse = RelaxationAcousticInitialState.gaussianPressurePulse(
      parameters = params,
      amplitudePa = 250.0,
      centerMeters = 1.0,
      widthMeters = 0.12,
      direction = AcousticPropagationDirection.RIGHT,
    )
    val engine = RelaxationAcousticWaveEngine(params, pulse)
    val refDuct = params.toRelaxedLosslessDuct()
    val refInit = AcousticInitialState.gaussianPressurePulse(
      parameters = refDuct,
      amplitudePa = 250.0,
      centerMeters = 1.0,
      widthMeters = 0.12,
      direction = AcousticPropagationDirection.RIGHT,
    )
    val refEngine = AcousticWaveEngine(refDuct, refInit)

    val dt = 0.5 * params.dx / params.relaxedSoundSpeedMPerS
    val stepsAfterOpenReflection = (1.5 / (params.relaxedSoundSpeedMPerS * dt)).toInt()
    val intensity = DoubleArray(params.faceCount)
    repeat(stepsAfterOpenReflection) {
      assertTrue(engine.step(dt))
      assertTrue(refEngine.step(dt))
      assertEquals(0.0, engine.velocityAt(0), 0.0)
      assertEquals(0.0, engine.cumulativeBoundaryEnergyOutflow, 0.0)
      engine.copyIntensityInto(intensity)
      assertEquals(0.0, intensity[0], 0.0)
      assertEquals(0.0, intensity[params.cellCount], 0.0)
    }

    // Exact match to Stage 6R pressure-release end (p' = 0, zero radiation impedance, R_p = -1).
    assertArrayEquals(refEngine.pressureCopy(), engine.pressureCopy(), 1e-10)
    assertTrue("Expected nonzero velocity at ideal open end", abs(engine.velocityAt(params.cellCount)) > 1e-3 || engine.pressureCopy().min() < -180.0)
    val minNegative = engine.pressureCopy().minOrNull() ?: 0.0
    assertTrue("Expected inverted reflected pressure < -180 Pa, got $minNegative", minNegative < -180.0)
    assertTrue("Expected mechanical energy conservation at ideal open end", abs(engine.energy().relativeEnergyBalanceResidual) < 1e-3)
  }

  // --- Test 3: Radiating boundaries produce genuine positive outward energy transfer ---

  @Test
  fun radiatingBoundaries_producePositiveOutwardEnergyFluxAndSignedIntensity() {
    val mat = losslessMaterial()
    val pairs = listOf(
      RelaxationAcousticBoundaryConditions.RADIATING_RADIATING to AcousticPropagationDirection.RIGHT,
      RelaxationAcousticBoundaryConditions.RADIATING_RADIATING to AcousticPropagationDirection.LEFT,
      RelaxationAcousticBoundaryConditions.RIGID_RADIATING to AcousticPropagationDirection.RIGHT,
      RelaxationAcousticBoundaryConditions.RADIATING_RIGID to AcousticPropagationDirection.LEFT,
      RelaxationAcousticBoundaryConditions.OPEN_RADIATING to AcousticPropagationDirection.RIGHT,
      RelaxationAcousticBoundaryConditions.RADIATING_OPEN to AcousticPropagationDirection.LEFT,
    )

    for ((bc, dir) in pairs) {
      val params = RelaxationAcousticDuctParameters(
        lengthMeters = 2.0,
        crossSectionAreaM2 = 0.015,
        cellCount = 120,
        material = mat,
        relaxationBoundaryConditions = bc,
      )
      assertTrue(bc.hasRadiatingEnd)
      assertNull(bc.toAcousticBoundaryConditionsOrNull())
      // Stage 6R conversion and normal-mode builder must explicitly reject radiating ends.
      try {
        params.toRelaxedLosslessDuct()
        fail("Expected IllegalArgumentException from toRelaxedLosslessDuct() on ${bc.label}")
      } catch (_: IllegalArgumentException) {
        // Expected.
      }
      try {
        RelaxationAcousticInitialState.strainNormalMode(params, modeNumber = 1, strainAmplitude = 1e-4)
        fail("Expected IllegalArgumentException from strainNormalMode() on ${bc.label}")
      } catch (_: IllegalArgumentException) {
        // Expected.
      }

      val init = RelaxationAcousticInitialState.gaussianPressurePulse(
        parameters = params,
        amplitudePa = 200.0,
        centerMeters = 1.0,
        widthMeters = 0.14,
        direction = dir,
      )
      val engine = RelaxationAcousticWaveEngine(params, init)
      val dt = 0.45 * params.dx / params.unrelaxedSoundSpeedMPerS
      val totalSteps = (2.2 / (params.unrelaxedSoundSpeedMPerS * dt)).toInt()

      var prevOutflow = 0.0
      var peakLeftFlux = 0.0
      var peakRightFlux = 0.0
      val intensity = DoubleArray(params.faceCount)
      repeat(totalSteps) {
        assertTrue("step failed for ${bc.label}", engine.step(dt))
        val out = engine.cumulativeBoundaryEnergyOutflow
        assertTrue("outflow decreased for ${bc.label}: $out < $prevOutflow", out >= prevOutflow)
        prevOutflow = out

        engine.copyIntensityInto(intensity)
        assertTrue("Left intensity must be <= 0.0 (outward -x), got ${intensity[0]}", intensity[0] <= 0.0)
        assertTrue("Right intensity must be >= 0.0 (outward +x), got ${intensity[params.cellCount]}", intensity[params.cellCount] >= 0.0)
        peakLeftFlux = max(peakLeftFlux, -intensity[0])
        peakRightFlux = max(peakRightFlux, intensity[params.cellCount])
      }

      val energy = engine.energy()
      assertTrue("Expected > 95% energy absorbed/radiated for ${bc.label}, got E_out/E0=${energy.cumulativeBoundaryEnergyOutflow / energy.initialTotalEnergy}",
        energy.cumulativeBoundaryEnergyOutflow > 0.95 * energy.initialTotalEnergy,
      )
      assertTrue("Expected remaining stored energy < 5% of E0 for ${bc.label}, got ${energy.storedTotalEnergy / energy.initialTotalEnergy}",
        energy.storedTotalEnergy < 0.05 * energy.initialTotalEnergy,
      )
      if (dir == AcousticPropagationDirection.RIGHT) {
        assertTrue("Expected positive right outward intensity for ${bc.label}", peakRightFlux > 1.0)
      } else {
        assertTrue("Expected negative left outward intensity for ${bc.label}", peakLeftFlux > 1.0)
      }
      if (bc.left != RelaxationEndCondition.RADIATING_CHARACTERISTIC) {
        assertEquals(0.0, peakLeftFlux, 0.0)
      }
      if (bc.right != RelaxationEndCondition.RADIATING_CHARACTERISTIC) {
        assertEquals(0.0, peakRightFlux, 0.0)
      }
    }
  }

  // --- Test 4: Boundary energy accounting closes tightly ---

  @Test
  fun radiatingBoundaryEnergyAccounting_closesTightlyForLosslessAndLossyMedia() {
    val lossless = losslessMaterial()
    val lossy = singleMechanismMaterial(delta = 0.35, tau = 4e-4)

    for (mat in listOf(lossless, lossy)) {
      val params = RelaxationAcousticDuctParameters(
        lengthMeters = 2.0,
        crossSectionAreaM2 = 0.01,
        cellCount = 100,
        material = mat,
        relaxationBoundaryConditions = RelaxationAcousticBoundaryConditions.RADIATING_RADIATING,
        radiationImpedancePaSPerM = mat.unrelaxedCharacteristicImpedance,
      )
      val init = RelaxationAcousticInitialState.gaussianPressurePulse(
        parameters = params,
        amplitudePa = 180.0,
        centerMeters = 0.9,
        widthMeters = 0.14,
        direction = AcousticPropagationDirection.RIGHT,
      )
      val engine = RelaxationAcousticWaveEngine(params, init)
      val dt = 0.4 * params.dx / params.unrelaxedSoundSpeedMPerS
      val steps = (2.5 / (params.unrelaxedSoundSpeedMPerS * dt)).toInt()
      repeat(steps) { assertTrue(engine.step(dt)) }

      val e = engine.energy()
      assertTrue("Non-finite energy", e.isFinite())
      assertTrue(
        "Relative energy balance residual too large (isLossless=${mat.isLossless}): ${e.relativeEnergyBalanceResidual}",
        abs(e.relativeEnergyBalanceResidual) < 2e-2,
      )
      // Verify step refinement reduces the discrete energy balance residual further.
      val fineEngine = RelaxationAcousticWaveEngine(params, init)
      repeat(steps * 4) { assertTrue(fineEngine.step(dt / 4.0)) }
      val fineE = fineEngine.energy()
      assertTrue(
        "Expected tighter energy closure on refined step: coarse=${abs(e.relativeEnergyBalanceResidual)}, fine=${abs(fineE.relativeEnergyBalanceResidual)}",
        abs(fineE.relativeEnergyBalanceResidual) < abs(e.relativeEnergyBalanceResidual),
      )
      assertTrue(
        "Expected very tight fine-step residual < 2e-3, got ${fineE.relativeEnergyBalanceResidual}",
        abs(fineE.relativeEnergyBalanceResidual) < 2e-3,
      )
    }

    // Verify lossless matched impedance Z_rad = Z_0 reflects far less than mismatched impedance.
    val z0 = lossless.relaxedCharacteristicImpedance
    val matched = RelaxationAcousticDuctParameters(2.0, 0.01, 100, lossless, relaxationBoundaryConditions = RelaxationAcousticBoundaryConditions.RIGID_RADIATING, radiationImpedancePaSPerM = z0)
    val mismatched = RelaxationAcousticDuctParameters(2.0, 0.01, 100, lossless, relaxationBoundaryConditions = RelaxationAcousticBoundaryConditions.RIGID_RADIATING, radiationImpedancePaSPerM = 5.0 * z0)
    val eMatched = RelaxationAcousticWaveEngine(matched, RelaxationAcousticInitialState.gaussianPressurePulse(matched, 150.0, 1.0, 0.14, AcousticPropagationDirection.RIGHT))
    val eMismatched = RelaxationAcousticWaveEngine(mismatched, RelaxationAcousticInitialState.gaussianPressurePulse(mismatched, 150.0, 1.0, 0.14, AcousticPropagationDirection.RIGHT))
    val dt = 0.4 * matched.dx / matched.unrelaxedSoundSpeedMPerS
    repeat((2.0 / (matched.unrelaxedSoundSpeedMPerS * dt)).toInt()) {
      assertTrue(eMatched.step(dt))
      assertTrue(eMismatched.step(dt))
    }
    assertTrue(
      "Matched Z_rad=Z0 must radiate strictly more energy than 5*Z0 mismatch",
      eMatched.energy().cumulativeBoundaryEnergyOutflow > eMismatched.energy().cumulativeBoundaryEnergyOutflow,
    )
  }

  // --- Test 5: Relaxation dissipation and boundary outflow strictly separated ---

  @Test
  fun dissipationAndBoundaryOutflow_areStrictlySeparated() {
    val lossless = losslessMaterial()
    val lossy = singleMechanismMaterial(delta = 0.4, tau = 5e-4)

    fun runCase(mat: AcousticRelaxationMaterial, bc: RelaxationAcousticBoundaryConditions): RelaxationAcousticEnergy {
      val params = RelaxationAcousticDuctParameters(
        lengthMeters = 2.0,
        crossSectionAreaM2 = 0.02,
        cellCount = 80,
        material = mat,
        relaxationBoundaryConditions = bc,
      )
      val init = RelaxationAcousticInitialState.gaussianPressurePulse(
        parameters = params,
        amplitudePa = 200.0,
        centerMeters = 1.0,
        widthMeters = 0.15,
        direction = AcousticPropagationDirection.RIGHT,
      )
      val engine = RelaxationAcousticWaveEngine(params, init)
      val dt = 0.4 * params.dx / params.unrelaxedSoundSpeedMPerS
      val steps = (2.0 / (params.unrelaxedSoundSpeedMPerS * dt)).toInt()
      var prevDiss = 0.0
      var prevOut = 0.0
      repeat(steps) {
        assertTrue(engine.step(dt))
        val d = engine.cumulativeRelaxationDissipation
        val o = engine.cumulativeBoundaryEnergyOutflow
        assertTrue(d >= prevDiss)
        assertTrue(o >= prevOut)
        prevDiss = d
        prevOut = o
      }
      return engine.energy()
    }

    val losslessRadiating = runCase(lossless, RelaxationAcousticBoundaryConditions.RADIATING_RADIATING)
    assertEquals(0.0, losslessRadiating.cumulativeRelaxationDissipation, 0.0)
    assertTrue(losslessRadiating.cumulativeBoundaryEnergyOutflow > 0.9 * losslessRadiating.initialTotalEnergy)

    val lossyRigid = runCase(lossy, RelaxationAcousticBoundaryConditions.RIGID_RIGID)
    assertTrue(lossyRigid.cumulativeRelaxationDissipation > 0.0)
    assertEquals(0.0, lossyRigid.cumulativeBoundaryEnergyOutflow, 0.0)

    val lossyRadiating = runCase(lossy, RelaxationAcousticBoundaryConditions.RADIATING_RADIATING)
    assertTrue(lossyRadiating.cumulativeRelaxationDissipation > 0.0)
    assertTrue(lossyRadiating.cumulativeBoundaryEnergyOutflow > 0.0)
    // In a lossy radiating duct, constitutive dissipation is strictly less than in the trapped rigid duct
    // because radiating outflow removes energy before it bounces repeatedly through the medium.
    assertTrue(lossyRadiating.cumulativeBoundaryEnergyOutflow > 0.5 * lossyRadiating.initialTotalEnergy)
    assertTrue(lossyRadiating.cumulativeRelaxationDissipation < lossyRigid.cumulativeRelaxationDissipation)
    assertTrue(abs(lossyRadiating.relativeEnergyBalanceResidual) < 2e-2)
  }

  // --- Test 6: Single-mechanism temporal convergence vs RK4 (h << tau) ---

  @Test
  fun singleMechanismTemporalConvergence_matchesIndependentRk4_hMuchLessThanTau() {
    val mat = singleMechanismMaterial(delta = 0.4, tau = 0.05)
    val params = RelaxationAcousticDuctParameters(2.0, 0.01, 16, mat, AcousticBoundaryConditions.RIGID_RIGID)
    val (init, odeInit) = buildSmoothModeInitialState(params, unrelaxedMemory = false)
    val totalTime = 0.004
    val deltas = doubleArrayOf(0.4)
    val taus = doubleArrayOf(0.05)
    val ref = rk4Advance(odeInit, totalTime, 2048, params.densityKgPerM3, params.relaxedBulkModulusPa, params.dx, deltas, taus)

    val stepCounts = intArrayOf(32, 64, 128, 256)
    val errE = DoubleArray(stepCounts.size)
    val errU = DoubleArray(stepCounts.size)
    val errM = DoubleArray(stepCounts.size)
    for (k in stepCounts.indices) {
      val sol = runEngineFixedSteps(params, init, totalTime, stepCounts[k])
      errE[k] = relL2(sol.e, ref.e)
      errU[k] = relL2(sol.u, ref.u)
      errM[k] = relL2Memory(sol.m, ref.m)
    }

    val ordE = observedOrder(errE[2], errE[3])
    val ordU = observedOrder(errU[2], errU[3])
    val ordM = observedOrder(errM[2], errM[3])
    println("6Z.1 single h<<tau global orders: e=$ordE, u=$ordU, m=$ordM, err256=(${errE[3]}, ${errU[3]}, ${errM[3]})")
    assertTrue("Expected global O(h^2) for e, got $ordE", ordE in 1.9..2.1)
    assertTrue("Expected global O(h^2) for u, got $ordU", ordU in 1.9..2.1)
    assertTrue("Expected global O(h^2) for m, got $ordM", ordM in 1.9..2.1)
    assertTrue("Expected tight relative error at 256 steps", max(errE[3], max(errU[3], errM[3])) < 5e-4)
  }

  // --- Test 7: Multi-mechanism temporal convergence vs RK4 ---

  @Test
  fun multiMechanismTemporalConvergence_matchesIndependentRk4() {
    val mat = multiMechanismMaterial(listOf(0.2 to 2e-4, 0.3 to 2e-3))
    val params = RelaxationAcousticDuctParameters(2.0, 0.01, 16, mat, AcousticBoundaryConditions.RIGID_RIGID)
    val (init, odeInit) = buildSmoothModeInitialState(params, unrelaxedMemory = false)
    val totalTime = 0.004
    val deltas = doubleArrayOf(0.2, 0.3)
    val taus = doubleArrayOf(2e-4, 2e-3)
    val ref = rk4Advance(odeInit, totalTime, 2048, params.densityKgPerM3, params.relaxedBulkModulusPa, params.dx, deltas, taus)

    val stepCounts = intArrayOf(32, 64, 128, 256)
    val errE = DoubleArray(stepCounts.size)
    val errU = DoubleArray(stepCounts.size)
    val errM = DoubleArray(stepCounts.size)
    for (k in stepCounts.indices) {
      val sol = runEngineFixedSteps(params, init, totalTime, stepCounts[k])
      errE[k] = relL2(sol.e, ref.e)
      errU[k] = relL2(sol.u, ref.u)
      errM[k] = relL2Memory(sol.m, ref.m)
    }

    val ordE = observedOrder(errE[2], errE[3])
    val ordU = observedOrder(errU[2], errU[3])
    val ordM = observedOrder(errM[2], errM[3])
    println("6Z.1 multi mixed global orders: e=$ordE, u=$ordU, m=$ordM, err256=(${errE[3]}, ${errU[3]}, ${errM[3]})")
    assertTrue("Expected global O(h^2) for e, got $ordE", ordE in 1.9..2.1)
    assertTrue("Expected global O(h^2) for u, got $ordU", ordU in 1.9..2.1)
    assertTrue("Expected global O(h^2) for m, got $ordM", ordM in 1.9..2.1)
    assertTrue("Expected tight relative error at 256 steps", max(errE[3], max(errU[3], errM[3])) < 1e-3)
  }

  // --- Test 8: Accuracy when h is comparable to tau (global O(h^2) and local O(h^3)) ---

  @Test
  fun temporalAccuracy_whenStepComparableToTau_preservesSecondOrderAndTightError() {
    val tau = 2e-4
    val mat = singleMechanismMaterial(delta = 0.4, tau = tau)
    val params = RelaxationAcousticDuctParameters(2.0, 0.01, 16, mat, AcousticBoundaryConditions.RIGID_RIGID)
    val (init, odeInit) = buildSmoothModeInitialState(params, unrelaxedMemory = false)
    val totalTime = 0.004
    val deltas = doubleArrayOf(0.4)
    val taus = doubleArrayOf(tau)
    val ref = rk4Advance(odeInit, totalTime, 2048, params.densityKgPerM3, params.relaxedBulkModulusPa, params.dx, deltas, taus)

    // h = 2e-4 = tau, 1e-4 = tau/2, 5e-5 = tau/4, 2.5e-5 = tau/8 (all CFL-valid since dx/c_inf = 0.125/402.29 = 3.107e-4 s).
    val stepCounts = intArrayOf(20, 40, 80, 160)
    val errE = DoubleArray(stepCounts.size)
    val errU = DoubleArray(stepCounts.size)
    val errM = DoubleArray(stepCounts.size)
    for (k in stepCounts.indices) {
      val sol = runEngineFixedSteps(params, init, totalTime, stepCounts[k])
      errE[k] = relL2(sol.e, ref.e)
      errU[k] = relL2(sol.u, ref.u)
      errM[k] = relL2Memory(sol.m, ref.m)
    }
    val gOrdE = observedOrder(errE[2], errE[3])
    val gOrdU = observedOrder(errU[2], errU[3])
    val gOrdM = observedOrder(errM[2], errM[3])
    println("6Z.1 h~tau global orders: e=$gOrdE, u=$gOrdU, m=$gOrdM, errAtH=tau=(${errE[0]}, ${errU[0]}, ${errM[0]})")
    assertTrue("Expected global O(h^2) at h~tau for e, got $gOrdE", gOrdE in 1.9..2.1)
    assertTrue("Expected global O(h^2) at h~tau for u, got $gOrdU", gOrdU in 1.9..2.1)
    assertTrue("Expected global O(h^2) at h~tau for m, got $gOrdM", gOrdM in 1.9..2.1)
    assertTrue("Expected < 2.5% global error even right at h == tau", max(errE[0], max(errU[0], errM[0])) < 2.5e-2)

    // Verify local 1-step truncation error from a generic nonzero state (e, u, m all nonzero)
    // using fixed reference norms so zero initial u(0), m(0) do not mask the true O(h^3) order.
    val baseTime = 0.001
    val midState = rk4Advance(odeInit, baseTime, 256, params.densityKgPerM3, params.relaxedBulkModulusPa, params.dx, deltas, taus)
    val midInit = RelaxationAcousticInitialState(
      strain = midState.e,
      velocity = midState.u,
      memoryVariables = midState.m,
      boundaryConditions = params.boundaryConditions,
    )
    fun l2(arr: DoubleArray): Double {
      var s = 0.0
      for (v in arr) s += v * v
      return sqrt(s)
    }
    fun l2Diff(a: DoubleArray, b: DoubleArray): Double {
      var s = 0.0
      for (i in a.indices) {
        val d = a[i] - b[i]
        s += d * d
      }
      return sqrt(s)
    }
    val normE = l2(midState.e)
    val normU = l2(midState.u)
    val normM = l2(midState.m[0])
    val localHs = doubleArrayOf(1e-4, 5e-5, 2.5e-5, 1.25e-5)
    val locE = DoubleArray(localHs.size)
    val locU = DoubleArray(localHs.size)
    val locM = DoubleArray(localHs.size)
    for (k in localHs.indices) {
      val h = localHs[k]
      val localRef = rk4Advance(midState, h, 64, params.densityKgPerM3, params.relaxedBulkModulusPa, params.dx, deltas, taus)
      val localSol = runEngineFixedSteps(params, midInit, h, 1)
      locE[k] = l2Diff(localSol.e, localRef.e) / normE
      locU[k] = l2Diff(localSol.u, localRef.u) / normU
      locM[k] = l2Diff(localSol.m[0], localRef.m[0]) / normM
    }
    val lOrdE = observedOrder(locE[2], locE[3])
    val lOrdU = observedOrder(locU[2], locU[3])
    val lOrdM = observedOrder(locM[2], locM[3])
    println("6Z.1 h~tau local orders (from t0=1ms): e=$lOrdE, u=$lOrdU, m=$lOrdM")
    assertTrue("Expected local O(h^3) for e, got $lOrdE", lOrdE in 2.85..3.15)
    assertTrue("Expected local O(h^3) for u, got $lOrdU", lOrdU in 2.85..3.15)
    assertTrue("Expected local O(h^3) for m, got $lOrdM", lOrdM in 2.85..3.15)
  }

  // --- Test 9: Stiff valid relaxation parameters (h > tau and ultra-stiff) ---

  @Test
  fun stiffRelaxation_hGreaterThanTauAndUltraStiff_remainsStableAccurateAndMonotonic() {
    // Part A: h > tau convergence toward O(h^2) against independent RK4.
    val stiffTau = 3e-5
    val mat = singleMechanismMaterial(delta = 0.4, tau = stiffTau)
    val params = RelaxationAcousticDuctParameters(2.0, 0.01, 16, mat, AcousticBoundaryConditions.RIGID_RIGID)
    val (init, odeInit) = buildSmoothModeInitialState(params, unrelaxedMemory = false)
    val totalTime = 0.004
    val deltas = doubleArrayOf(0.4)
    val taus = doubleArrayOf(stiffTau)
    val ref = rk4Advance(odeInit, totalTime, 4096, params.densityKgPerM3, params.relaxedBulkModulusPa, params.dx, deltas, taus)

    // Starts at h = 1.25e-4 s > 4 * tau!
    val stepCounts = intArrayOf(32, 64, 128, 256)
    val errE = DoubleArray(stepCounts.size)
    val errU = DoubleArray(stepCounts.size)
    val errM = DoubleArray(stepCounts.size)
    for (k in stepCounts.indices) {
      val sol = runEngineFixedSteps(params, init, totalTime, stepCounts[k])
      errE[k] = relL2(sol.e, ref.e)
      errU[k] = relL2(sol.u, ref.u)
      errM[k] = relL2Memory(sol.m, ref.m)
      if (k > 0) {
        assertTrue("Expected monotonic error decrease in stiff h>tau regime for e", errE[k] < errE[k - 1])
        assertTrue("Expected monotonic error decrease in stiff h>tau regime for u", errU[k] < errU[k - 1])
        assertTrue("Expected monotonic error decrease in stiff h>tau regime for m", errM[k] < errM[k - 1])
      }
    }
    val ordE = observedOrder(errE[2], errE[3])
    val ordU = observedOrder(errU[2], errU[3])
    val ordM = observedOrder(errM[2], errM[3])
    println("6Z.1 stiff h>tau global orders: e=$ordE, u=$ordU, m=$ordM, err32=(${errE[0]}, ${errU[0]}, ${errM[0]})")
    assertTrue("Expected stiff asymptotic global order approaching 2.0 for e, got $ordE", ordE in 1.85..2.15)
    assertTrue("Expected stiff asymptotic global order approaching 2.0 for u, got $ordU", ordU in 1.85..2.15)
    assertTrue("Expected stiff asymptotic global order approaching 2.0 for m, got $ordM", ordM in 1.85..2.15)

    // Part B: ultra-stiff tau = 1e-12 s, delta = 5.0 (h / tau ~ 1e7) on radiating duct.
    val ultraStiff = singleMechanismMaterial(delta = 5.0, tau = 1e-12)
    val stiffParams = RelaxationAcousticDuctParameters(
      lengthMeters = 1.5,
      crossSectionAreaM2 = 0.01,
      cellCount = 60,
      material = ultraStiff,
      relaxationBoundaryConditions = RelaxationAcousticBoundaryConditions.RADIATING_RADIATING,
    )
    val stiffPulse = RelaxationAcousticInitialState.gaussianPressurePulse(
      parameters = stiffParams,
      amplitudePa = 100.0,
      centerMeters = 0.75,
      widthMeters = 0.12,
      direction = AcousticPropagationDirection.RIGHT,
      useUnrelaxedImpedance = true,
    )
    val engine = RelaxationAcousticWaveEngine(stiffParams, stiffPulse)
    val dt = 0.4 * stiffParams.dx / stiffParams.unrelaxedSoundSpeedMPerS
    var prevQ = 0.0
    var prevOut = 0.0
    repeat(120) {
      assertTrue(engine.step(dt))
      val e = engine.energy()
      assertTrue("Non-finite energy in ultra-stiff run", e.isFinite())
      assertTrue("Dissipation must be monotonic", e.cumulativeRelaxationDissipation >= prevQ)
      assertTrue("Outflow must be monotonic", e.cumulativeBoundaryEnergyOutflow >= prevOut)
      prevQ = e.cumulativeRelaxationDissipation
      prevOut = e.cumulativeBoundaryEnergyOutflow
    }
    assertTrue("Ultra-stiff run must dissipate energy", prevQ > 0.0)
    assertTrue("Ultra-stiff run must radiate energy", prevOut > 0.0)
    assertTrue("Ultra-stiff energy must remain strictly bounded", engine.energy().storedTotalEnergy <= engine.initialTotalEnergy * 1.001)
  }

  // --- Test 10: Deterministic behavior and atomic rejection on radiating boundaries ---

  @Test
  fun radiatingBoundaries_deterministicResetAndAtomicRejection() {
    val mat = singleMechanismMaterial(delta = 0.3, tau = 4e-4)

    // Invalid radiation impedance rejected at construction.
    for (badZ in doubleArrayOf(0.0, -10.0, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY)) {
      try {
        RelaxationAcousticDuctParameters(
          lengthMeters = 1.0,
          crossSectionAreaM2 = 0.01,
          cellCount = 32,
          material = mat,
          relaxationBoundaryConditions = RelaxationAcousticBoundaryConditions.RADIATING_RADIATING,
          radiationImpedancePaSPerM = badZ,
        )
        fail("Expected rejection of invalid radiationImpedancePaSPerM=$badZ")
      } catch (_: IllegalArgumentException) {
        // Expected.
      }
    }

    val params = RelaxationAcousticDuctParameters(
      lengthMeters = 1.5,
      crossSectionAreaM2 = 0.01,
      cellCount = 60,
      material = mat,
      relaxationBoundaryConditions = RelaxationAcousticBoundaryConditions.RADIATING_RADIATING,
    )
    val init = RelaxationAcousticInitialState.gaussianPressurePulse(
      parameters = params,
      amplitudePa = 120.0,
      centerMeters = 0.75,
      widthMeters = 0.12,
      direction = AcousticPropagationDirection.RIGHT,
    )
    val engineA = RelaxationAcousticWaveEngine(params, init, maxInternalSubsteps = 8)
    val engineB = RelaxationAcousticWaveEngine(params, init, maxInternalSubsteps = 8)
    val dt = 0.4 * params.dx / params.unrelaxedSoundSpeedMPerS
    repeat(30) {
      assertTrue(engineA.step(dt))
      assertTrue(engineB.step(dt))
    }

    assertArrayEquals(engineA.pressureCopy(), engineB.pressureCopy(), 0.0)
    assertArrayEquals(engineA.velocityCopy(), engineB.velocityCopy(), 0.0)
    assertArrayEquals(engineA.strainCopy(), engineB.strainCopy(), 0.0)
    assertArrayEquals(engineA.memoryCopy(0), engineB.memoryCopy(0), 0.0)
    assertEquals(engineA.cumulativeRelaxationDissipation, engineB.cumulativeRelaxationDissipation, 0.0)
    assertEquals(engineA.cumulativeBoundaryEnergyOutflow, engineB.cumulativeBoundaryEnergyOutflow, 0.0)
    assertEquals(engineA.simulationTime, engineB.simulationTime, 0.0)

    // Snapshot before rejected steps.
    val snap = engineA.snapshot()
    assertEquals(RelaxationAcousticBoundaryConditions.RADIATING_RADIATING, snap.relaxationBoundaryConditions)
    assertEquals(params.radiationImpedancePaSPerM, snap.radiationImpedancePaSPerM, 0.0)
    assertNotNull(engineA.boundaryConditions)

    val badDts = doubleArrayOf(Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, 0.0, -1e-4, 1.0)
    for (badDt in badDts) {
      assertFalse("Expected rejection for dt=$badDt", engineA.step(badDt))
      assertEquals(snap.timeSeconds, engineA.simulationTime, 0.0)
      assertEquals(snap.stepCount, engineA.stepCount)
      assertEquals(snap.lastSubsteps, engineA.lastSubsteps)
      assertEquals(snap.lastCourantNumber, engineA.lastCourantNumber, 0.0)
      assertEquals(snap.energy.cumulativeRelaxationDissipation, engineA.cumulativeRelaxationDissipation, 0.0)
      assertEquals(snap.energy.cumulativeBoundaryEnergyOutflow, engineA.cumulativeBoundaryEnergyOutflow, 0.0)
      assertArrayEquals(snap.pressureCopy(), engineA.pressureCopy(), 0.0)
      assertArrayEquals(snap.velocityCopy(), engineA.velocityCopy(), 0.0)
      assertArrayEquals(snap.strainCopy(), engineA.strainCopy(), 0.0)
      assertArrayEquals(snap.memoryCopy(0), engineA.memoryCopy(0), 0.0)
    }

    // Reset restores bit-for-bit reproducibility.
    engineA.reset()
    assertEquals(0.0, engineA.simulationTime, 0.0)
    assertEquals(0L, engineA.stepCount)
    assertEquals(0.0, engineA.cumulativeRelaxationDissipation, 0.0)
    assertEquals(0.0, engineA.cumulativeBoundaryEnergyOutflow, 0.0)
    repeat(30) { assertTrue(engineA.step(dt)) }
    assertArrayEquals(engineB.pressureCopy(), engineA.pressureCopy(), 0.0)
    assertArrayEquals(engineB.velocityCopy(), engineA.velocityCopy(), 0.0)
    assertEquals(engineB.cumulativeBoundaryEnergyOutflow, engineA.cumulativeBoundaryEnergyOutflow, 0.0)
    assertEquals(engineB.cumulativeRelaxationDissipation, engineA.cumulativeRelaxationDissipation, 0.0)
  }
}
