package com.example.physics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

class PhysicsEngineTest {

  @Test
  fun test01_coulombFieldMagnitudeAndDirection() {
    val eps = 0.05
    val engine = PhysicsEngine(softeningEpsilon = eps)
    val q = 2.0e-9
    engine.addPointCharge(PointCharge("q1", 0.0, 0.0, q))

    val x = 0.4
    val y = 0.3
    val r2 = x * x + y * y
    val soft2 = r2 + eps * eps
    val expectedEx = COULOMB_K * q * x / (soft2 * sqrt(soft2))
    val expectedEy = COULOMB_K * q * y / (soft2 * sqrt(soft2))
    val expectedV = COULOMB_K * q / sqrt(soft2)

    val sample = engine.computeFieldAt(x, y)
    assertEquals(expectedEx, sample.ex, 1e-6)
    assertEquals(expectedEy, sample.ey, 1e-6)
    assertEquals(expectedV, sample.potential, 1e-6)
    assertEquals(0.0, sample.bz, 0.0)
    // Positive charge pushes field radially outward
    assertTrue(sample.ex > 0.0 && sample.ey > 0.0)
  }

  @Test
  fun test02_electricFieldSuperposition() {
    val engine = PhysicsEngine(softeningEpsilon = 0.05)
    // Equal and opposite symmetric dipole: at origin, Ey = 0, potential = 0, Ex = 2 * Ex_single
    val q = 1.0e-9
    val d = 0.25
    engine.addPointCharge(PointCharge("q_pos", -d, 0.0, q))
    engine.addPointCharge(PointCharge("q_neg", d, 0.0, -q))

    val origin = engine.computeFieldAt(0.0, 0.0)
    assertTrue(origin.ex > 0.0)
    assertEquals(0.0, origin.ey, 1e-12)
    assertEquals(0.0, origin.potential, 1e-12)

    // Overlapping uniform E-field regions superpose linearly
    engine.addElectricFieldRegion(UniformElectricFieldRegion("e1", -1.0, -1.0, 2.0, 2.0, 1.5, -0.5))
    engine.addElectricFieldRegion(UniformElectricFieldRegion("e2", -0.5, -0.5, 1.0, 1.0, -0.5, 2.0))
    val combined = engine.computeFieldAt(0.0, 0.0)
    assertEquals(origin.ex + 1.0, combined.ex, 1e-9)
    assertEquals(origin.ey + 1.5, combined.ey, 1e-9)
  }

  @Test
  fun test03_softenedPointChargeSingularityHandling() {
    val eps = 0.08
    val engine = PhysicsEngine(softeningEpsilon = eps)
    val q = 5.0e-9
    engine.addPointCharge(PointCharge("q1", 0.1, -0.2, q))

    val atCharge = engine.computeFieldAt(0.1, -0.2)
    assertTrue(atCharge.isFinite())
    assertEquals(0.0, atCharge.ex, 1e-12)
    assertEquals(0.0, atCharge.ey, 1e-12)
    assertEquals(COULOMB_K * q / eps, atCharge.potential, 1e-6)
  }

  @Test
  fun test04_uniformElectricFieldEvaluation() {
    val engine = PhysicsEngine()
    engine.addElectricFieldRegion(UniformElectricFieldRegion("e1", -1.0, -0.5, 2.0, 1.0, 3.0, -4.0))

    val center = engine.computeFieldAt(0.0, 0.0)
    assertEquals(3.0, center.ex, 1e-12)
    assertEquals(-4.0, center.ey, 1e-12)
    assertEquals(0.0, center.potential, 1e-12) // anchored at region center

    val inside = engine.computeFieldAt(0.5, 0.25)
    assertEquals(3.0, inside.ex, 1e-12)
    assertEquals(-4.0, inside.ey, 1e-12)
    assertEquals(-(3.0 * 0.5 + (-4.0) * 0.25), inside.potential, 1e-12)

    val outside = engine.computeFieldAt(1.5, 0.0)
    assertEquals(0.0, outside.ex, 1e-12)
    assertEquals(0.0, outside.ey, 1e-12)
    assertEquals(0.0, outside.potential, 1e-12)
  }

  @Test
  fun test05_uniformMagneticFieldEvaluationAndSuperposition() {
    val engine = PhysicsEngine()
    engine.addMagneticFieldRegion(UniformMagneticFieldRegion("b1", -1.0, -1.0, 2.0, 2.0, 0.6))
    engine.addMagneticFieldRegion(UniformMagneticFieldRegion("b2", -0.2, -0.2, 0.4, 0.4, -0.2))

    assertEquals(0.4, engine.computeFieldAt(0.0, 0.0).bz, 1e-12)
    assertEquals(0.6, engine.computeFieldAt(0.5, 0.5).bz, 1e-12)
    assertEquals(0.0, engine.computeFieldAt(2.0, 0.0).bz, 1e-12)
  }

  @Test
  fun test06_lorentzForceDirection2DCrossProduct() {
    val engine = PhysicsEngine()
    val field = FieldSample(ex = 2.0, ey = -3.0, bz = 0.5, potential = 0.0)
    val q = 4.0
    val vx = 6.0
    val vy = -2.0

    // Fx = q * (Ex + vy * Bz) = 4 * (2 + (-2)*0.5) = 4 * 1 = 4
    // Fy = q * (Ey - vx * Bz) = 4 * (-3 - 6*0.5) = 4 * (-6) = -24
    val force = engine.computeLorentzForce(q, vx, vy, field)
    assertEquals(4.0, force.x, 1e-12)
    assertEquals(-24.0, force.y, 1e-12)

    // Verify pure magnetic right-hand rule: +q moving +x in +Bz feels -y force
    val magOnly = FieldSample(0.0, 0.0, 1.0, 0.0)
    val fMag = engine.computeLorentzForce(1.0, 2.0, 0.0, magOnly)
    assertEquals(0.0, fMag.x, 1e-12)
    assertEquals(-2.0, fMag.y, 1e-12)
  }

  @Test
  fun test07_and_08_borisMagneticOnlySpeedAndKineticEnergyConservation() {
    val engine = PhysicsEngine(integratorType = IntegratorType.BORIS)
    engine.addMagneticFieldRegion(UniformMagneticFieldRegion("b", -5.0, -5.0, 10.0, 10.0, 0.75))
    val p = DynamicParticle("p", 0.0, 0.0, 3.0, -1.5, q = 2e-6, m = 1e-8, colorArgb = 0xFFFFFFFF)
    engine.addParticle(p)

    val initialSpeed = p.speed()
    val initialKE = p.kineticEnergy()

    repeat(2000) { engine.step(FIXED_DT) }

    val speedRelErr = abs(p.speed() - initialSpeed) / initialSpeed
    val keRelErr = abs(p.kineticEnergy() - initialKE) / initialKE

    assertTrue("Speed relative error too large: $speedRelErr", speedRelErr < 1e-12)
    assertTrue("KE relative error too large: $keRelErr", keRelErr < 1e-12)
    assertTrue("Boris should automatically subdivide for high Bz", engine.lastMaxSubsteps > 1)
  }

  @Test
  fun test09_rk4IntermediateStagesAndFourthOrderAccuracy() {
    val engine = PhysicsEngine(integratorType = IntegratorType.RK4)
    engine.addMagneticFieldRegion(UniformMagneticFieldRegion("b", -5.0, -5.0, 10.0, 10.0, 0.2))
    val q = 1e-6
    val m = 1e-8
    val bz = 0.2
    val omega = q * bz / m
    val v0 = 2.0
    val r = v0 / omega
    val p = DynamicParticle("p", 0.0, r, v0, 0.0, q = q, m = m, colorArgb = 0xFFFFFFFF)
    engine.addParticle(p)

    engine.resetDerivativeCounter()
    engine.step(FIXED_DT)
    // Genuine RK4 performs exactly 4 intermediate field/derivative evaluations per substep
    assertEquals(4L * engine.lastMaxSubsteps, engine.derivativeEvaluationCount)

    // Compare against exact analytical cyclotron trajectory after 0.5 s
    val totalSteps = 120
    repeat(totalSteps - 1) { engine.step(FIXED_DT) }
    val t = totalSteps * FIXED_DT
    val exactX = r * sin(omega * t)
    val exactY = r * cos(omega * t)
    val posErr = hypot(p.x - exactX, p.y - exactY)
    assertTrue("RK4 trajectory error too large: $posErr", posErr < 1e-5)
  }

  @Test
  fun test10_fixedTimestepAccumulatorRefreshRateIndependence() {
    fun runAtHz(hz: Double, totalSeconds: Double): Vec2 {
      val engine = PhysicsEngine(integratorType = IntegratorType.BORIS)
      Presets.load(engine, PresetId.CYCLOTRON_ORBIT)
      val ctrl = SimulationController(engine)
      val dtFrame = 1.0 / hz
      val frames = (totalSeconds * hz).toInt()
      repeat(frames) { ctrl.advance(dtFrame) }
      val p = engine.particles.first()
      return Vec2(p.x, p.y)
    }

    val p60 = runAtHz(60.0, 1.0)
    val p90 = runAtHz(90.0, 1.0)
    val p120 = runAtHz(120.0, 1.0)

    // 1.0 s is exact integer multiple of 1/240 s; 60 Hz & 120 Hz match exactly; 90 Hz within 1 sub-frame.
    assertEquals(p60.x, p120.x, 1e-12)
    assertEquals(p60.y, p120.y, 1e-12)
    assertEquals(p60.x, p90.x, 1e-3)
    assertEquals(p60.y, p90.y, 1e-3)
  }

  @Test
  fun test11_frameDeltaClampingAndSpiralOfDeathPrevention() {
    val engine = PhysicsEngine()
    Presets.load(engine, PresetId.CYCLOTRON_ORBIT)
    val ctrl = SimulationController(engine, maxFrameDeltaSeconds = 0.050, maxCatchUpSteps = 24)

    // Simulate a 10-second browser/app tab stall
    val executed = ctrl.advance(10.0)
    // Clamped to 0.050s -> floor(0.050 / (1/240)) = 12 steps (NOT 2400 steps!)
    assertEquals(12, executed)
    assertEquals(12L, engine.stepCount)

    // Visibility loss resets pending accumulator cleanly
    ctrl.advance(0.002) // leaves partial accumulator
    assertTrue(ctrl.accumulator > 0.0)
    ctrl.onVisibilityLost()
    assertEquals(0.0, ctrl.accumulator, 0.0)

    // Force catch-up cap with extreme time scale and max frame delta
    ctrl.timeScale = 3.0 // 3.0 * 0.050 = 0.150s => 36 steps requested, capped at 24
    val capped = ctrl.advance(0.050)
    assertEquals(24, capped)
    assertTrue("Excess backlog should be dropped", ctrl.totalDroppedTimeSeconds > 0.0)
  }

  @Test
  fun test12_timeScaleBehavior() {
    val eSlow = PhysicsEngine()
    val eFast = PhysicsEngine()
    Presets.load(eSlow, PresetId.CYCLOTRON_ORBIT)
    Presets.load(eFast, PresetId.CYCLOTRON_ORBIT)

    val cSlow = SimulationController(eSlow).apply { timeScale = 0.5 }
    val cFast = SimulationController(eFast).apply { timeScale = 2.0 }

    repeat(10) {
      cSlow.advance(1.0 / 60.0)
      cFast.advance(1.0 / 60.0)
    }

    assertEquals(eSlow.stepCount * 4L, eFast.stepCount)
    // Clamping bounds enforced: [0.1, 3.0]
    cSlow.timeScale = 0.001
    assertEquals(0.1, cSlow.timeScale, 1e-12)
    cFast.timeScale = 50.0
    assertEquals(3.0, cFast.timeScale, 1e-12)
  }

  @Test
  fun test13_cameraWorldScreenRoundTripAndZoomInvariance() {
    val cam = Camera2D(centerX = 0.25, centerY = -0.15, zoomPxPerMeter = 420.0)
    cam.setViewport(1080.0, 1920.0, 2.75)

    val originalWorld = Vec2(-0.37, 0.82)
    val screen = cam.worldToScreen(originalWorld.x, originalWorld.y)
    val roundTrip = cam.screenToWorld(screen.x, screen.y)

    assertEquals(originalWorld.x, roundTrip.x, 1e-12)
    assertEquals(originalWorld.y, roundTrip.y, 1e-12)

    // Cursor-centered zoom keeps the world coordinate beneath the anchor stationary
    val anchorX = 312.0
    val anchorY = 740.0
    val beforeZoomWorld = cam.screenToWorld(anchorX, anchorY)
    cam.zoomAtScreenPoint(1.85, anchorX, anchorY)
    val afterZoomWorld = cam.screenToWorld(anchorX, anchorY)

    assertEquals(beforeZoomWorld.x, afterZoomWorld.x, 1e-12)
    assertEquals(beforeZoomWorld.y, afterZoomWorld.y, 1e-12)
  }

  @Test
  fun test14_particleValidityAndInvalidInputRejection() {
    val engine = PhysicsEngine()
    assertFalse(engine.addParticle(DynamicParticle("zero_m", 0.0, 0.0, 1.0, 0.0, 1e-6, 0.0, 0xFFFFFFFF)))
    assertFalse(engine.addParticle(DynamicParticle("neg_m", 0.0, 0.0, 1.0, 0.0, 1e-6, -1e-8, 0xFFFFFFFF)))
    assertFalse(engine.addParticle(DynamicParticle("nan_x", Double.NaN, 0.0, 1.0, 0.0, 1e-6, 1e-8, 0xFFFFFFFF)))
    assertFalse(engine.addParticle(DynamicParticle("inf_v", 0.0, 0.0, Double.POSITIVE_INFINITY, 0.0, 1e-6, 1e-8, 0xFFFFFFFF)))
    assertFalse(engine.addPointCharge(PointCharge("nan_q", 0.0, 0.0, Double.NaN)))
    assertFalse(engine.addElectricFieldRegion(UniformElectricFieldRegion("bad_e", 0.0, 0.0, 1.0, 1.0, Double.NaN, 0.0)))
    assertFalse(engine.addMagneticFieldRegion(UniformMagneticFieldRegion("zero_w", 0.0, 0.0, 0.0, 1.0, 0.5)))

    assertEquals(0, engine.totalObjectCount())
  }

  @Test
  fun test15_cyclotronPresetInitialConditions() {
    val engine = PhysicsEngine()
    Presets.load(engine, PresetId.CYCLOTRON_ORBIT)

    assertEquals(1, engine.magneticFieldRegions.size)
    assertEquals(0, engine.electricFieldRegions.size)
    assertEquals(0, engine.pointCharges.size)
    assertEquals(1, engine.particles.size)

    val b = engine.magneticFieldRegions.first()
    val p = engine.particles.first()
    assertEquals(0.2, b.bz, 1e-12)
    assertEquals(1e-6, p.q, 1e-18)
    assertEquals(1e-8, p.m, 1e-18)
    assertEquals(2.0, p.speed(), 1e-12)
    assertEquals(0.1, Presets.CYCLOTRON_RADIUS, 1e-12)
    assertEquals(0.1, hypot(p.x, p.y), 1e-12)
  }

  @Test
  fun test16_velocitySelectorPresetAndZeroTransverseAcceleration() {
    val engine = PhysicsEngine(integratorType = IntegratorType.BORIS)
    Presets.load(engine, PresetId.VELOCITY_SELECTOR)

    assertEquals(1, engine.electricFieldRegions.size)
    assertEquals(1, engine.magneticFieldRegions.size)
    assertEquals(3, engine.particles.size)

    val slow = engine.particles.first { it.id == "p_slow" }
    val matched = engine.particles.first { it.id == "p_matched" }
    val fast = engine.particles.first { it.id == "p_fast" }

    val aSlow = engine.computeAcceleration(slow)
    val aMatched = engine.computeAcceleration(matched)
    val aFast = engine.computeAcceleration(fast)

    assertEquals(0.0, aMatched.y, 1e-12)
    assertEquals(0.0, aMatched.x, 1e-12)
    assertTrue("Slower particle must deflect +Y", aSlow.y > 0.0)
    assertTrue("Faster particle must deflect -Y", aFast.y < 0.0)

    // Evolve for 0.6 s and confirm trajectories separate cleanly
    repeat((0.6 / FIXED_DT).toInt()) { engine.step(FIXED_DT) }
    assertTrue("Matched particle stays on y = 0: ${matched.y}", abs(matched.y) < 1e-12)
    assertTrue("Slow particle deflected upward: ${slow.y}", slow.y > 0.05)
    assertTrue("Fast particle deflected downward: ${fast.y}", fast.y < -0.05)
  }

  @Test
  fun test17_electricDipoleSlingshotPreset() {
    val engine = PhysicsEngine(integratorType = IntegratorType.BORIS)
    Presets.load(engine, PresetId.ELECTRIC_DIPOLE_SLINGSHOT)

    assertEquals(2, engine.pointCharges.size)
    assertTrue(engine.pointCharges.any { it.q > 0.0 })
    assertTrue(engine.pointCharges.any { it.q < 0.0 })
    assertEquals(1, engine.particles.size)

    val p = engine.particles.first()
    val startVy = p.vy
    val initialForce = engine.computeNetForce(p)
    assertTrue("Test particle must experience nonzero Coulomb force", initialForce.magnitude() > 0.0)

    repeat(120) { engine.step(FIXED_DT) }
    assertTrue(p.active && p.isValidState())
    assertTrue("Dipole field must bend particle trajectory", abs(p.vy - startVy) > 0.02)
  }

  @Test
  fun mandatoryRegression_cyclotron20RevolutionsBorisStability() {
    val engine = PhysicsEngine(integratorType = IntegratorType.BORIS)
    Presets.load(engine, PresetId.CYCLOTRON_ORBIT)

    val p = engine.particles.first()
    val omega = abs(p.q * Presets.CYCLOTRON_BZ / p.m) // 20 rad/s
    val period = (2.0 * Math.PI) / omega // ~0.314159 s
    val totalTime = 20.0 * period
    val totalSteps = ceil(totalTime / FIXED_DT).toInt()

    val initialKE = p.kineticEnergy()
    val theoreticalRadius = p.m * p.speed() / abs(p.q * Presets.CYCLOTRON_BZ)
    val initialRadius = hypot(p.x, p.y)

    var maxRelKeDeviation = 0.0
    var maxRadiusDeviation = 0.0

    for (step in 1..totalSteps) {
      engine.step(FIXED_DT)
      assertTrue("Particle became inactive at step $step", p.active)
      assertTrue("Particle state became non-finite at step $step", p.isValidState())

      val relKeErr = abs(p.kineticEnergy() - initialKE) / initialKE
      if (relKeErr > maxRelKeDeviation) maxRelKeDeviation = relKeErr

      val radErr = abs(hypot(p.x, p.y) - theoreticalRadius) / theoreticalRadius
      if (radErr > maxRadiusDeviation) maxRadiusDeviation = radErr
    }

    val finalKE = p.kineticEnergy()
    val finalRelKeErr = abs(finalKE - initialKE) / initialKE
    val simulatedFinalRadius = hypot(p.x, p.y)

    // Strict floating-point conservation tolerance for Boris pure magnetic motion
    assertEquals(initialRadius, theoreticalRadius, 1e-12)
    assertTrue(
      "Final KE relative error exceeded tolerance: $finalRelKeErr (init=$initialKE, final=$finalKE)",
      finalRelKeErr < 1e-11,
    )
    assertTrue(
      "Max KE relative deviation over 20 revolutions exceeded tolerance: $maxRelKeDeviation",
      maxRelKeDeviation < 1e-11,
    )
    assertTrue(
      "Orbit radius drifted over 20 revolutions: maxRel=$maxRadiusDeviation (final=$simulatedFinalRadius, theory=$theoreticalRadius)",
      maxRadiusDeviation < 1e-10,
    )
  }

  @Test
  fun test_magneticSubstepLimiterEnforcesMaxPhaseAngle() {
    val engine = PhysicsEngine(integratorType = IntegratorType.BORIS)
    // Strong B field: omega = (1e-6 * 2.0) / 1e-8 = 200 rad/s
    // omega * (1/240) = 0.8333 rad => requires ceil(0.8333 / 0.1) = 9 substeps
    engine.addMagneticFieldRegion(UniformMagneticFieldRegion("b_strong", -2.0, -2.0, 4.0, 4.0, 2.0))
    val p = DynamicParticle("p", 0.0, 0.0, 1.0, 0.0, q = 1e-6, m = 1e-8, colorArgb = 0xFFFFFFFF)
    engine.addParticle(p)

    engine.step(FIXED_DT)
    val expectedOmegaDt = 200.0 * FIXED_DT
    val actualPhasePerSub = expectedOmegaDt / engine.lastMaxSubsteps
    assertTrue("Substep phase $actualPhasePerSub exceeds 0.1 rad", actualPhasePerSub <= MAX_MAGNETIC_PHASE_STEP)
    assertNotNull(engine.particles.firstOrNull())
  }

  @Test
  fun test_hitTesterWorksAtMultipleZoomLevels() {
    val engine = PhysicsEngine()
    engine.addPointCharge(PointCharge("c1", 0.12, -0.05, 1e-9))
    val cam = Camera2D(0.0, 0.0, 300.0)
    cam.setViewport(800.0, 800.0)

    val s1 = cam.worldToScreen(0.12, -0.05)
    assertEquals("c1", HitTester.hitTest(engine, cam, s1.x + 12.0, s1.y)?.id)

    cam.zoomAtCenter(3.5)
    val s2 = cam.worldToScreen(0.12, -0.05)
    assertEquals("c1", HitTester.hitTest(engine, cam, s2.x - 10.0, s2.y + 8.0)?.id)
  }
}
