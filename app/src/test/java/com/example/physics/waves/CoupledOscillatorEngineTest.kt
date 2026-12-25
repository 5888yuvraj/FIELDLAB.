package com.example.physics.waves

import com.example.physics.FIXED_DT
import com.example.physics.MAX_INTERNAL_SUBSTEPS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

class CoupledOscillatorEngineTest {

  private fun assertThrowsIllegalArgument(block: () -> Unit) {
    var threw = false
    try {
      block()
    } catch (_: IllegalArgumentException) {
      threw = true
    }
    assertTrue("Expected IllegalArgumentException", threw)
  }

  private fun defaultSymmetric(kc: Double = 6.0): CoupledOscillatorParameters =
    CoupledOscillatorParameters(
      mass1 = 2.0,
      mass2 = 2.0,
      springConstant1 = 8.0,
      springConstant2 = 8.0,
      couplingConstant = kc,
      initialDisplacement1 = 0.5,
      initialDisplacement2 = 0.0,
      initialVelocity1 = 0.0,
      initialVelocity2 = 0.0,
    )

  private fun verifyGeneralizedEigenproblem(
    p: CoupledOscillatorParameters,
    analysis: NormalModeAnalysis,
    tol: Double,
  ) {
    val k11 = p.springConstant1 + p.couplingConstant
    val k22 = p.springConstant2 + p.couplingConstant
    val k12 = -p.couplingConstant
    for (mode in analysis.modes) {
      val phi1 = mode.eigenvector1
      val phi2 = mode.eigenvector2
      val lam = mode.eigenvalue
      val lhs1 = k11 * phi1 + k12 * phi2
      val lhs2 = k12 * phi1 + k22 * phi2
      val rhs1 = lam * p.mass1 * phi1
      val rhs2 = lam * p.mass2 * phi2
      val scale1 = max(1.0, abs(k11 * phi1) + abs(k12 * phi2) + abs(rhs1))
      val scale2 = max(1.0, abs(k12 * phi1) + abs(k22 * phi2) + abs(rhs2))
      assertTrue(
        "Mode ${mode.index} eq1 residual=${abs(lhs1 - rhs1) / scale1}",
        abs(lhs1 - rhs1) <= tol * scale1,
      )
      assertTrue(
        "Mode ${mode.index} eq2 residual=${abs(lhs2 - rhs2) / scale2}",
        abs(lhs2 - rhs2) <= tol * scale2,
      )
      assertEquals(sqrt(lam), mode.angularFrequency, 1e-14 * max(1.0, mode.angularFrequency))
      assertEquals(mode.angularFrequency / (2.0 * PI), mode.frequencyHz, 1e-14 * max(1.0, mode.frequencyHz))
      assertEquals((2.0 * PI) / mode.angularFrequency, mode.periodSeconds, 1e-14 * max(1.0, mode.periodSeconds))
    }
  }

  private fun verifyMassOrthonormality(
    p: CoupledOscillatorParameters,
    analysis: NormalModeAnalysis,
    tol: Double = 1e-14,
  ) {
    val m1 = p.mass1
    val m2 = p.mass2
    val v1 = analysis.mode1
    val v2 = analysis.mode2

    val n11 = m1 * v1.eigenvector1 * v1.eigenvector1 + m2 * v1.eigenvector2 * v1.eigenvector2
    val n22 = m1 * v2.eigenvector1 * v2.eigenvector1 + m2 * v2.eigenvector2 * v2.eigenvector2
    val n12 = m1 * v1.eigenvector1 * v2.eigenvector1 + m2 * v1.eigenvector2 * v2.eigenvector2

    assertEquals(1.0, n11, tol)
    assertEquals(1.0, n22, tol)
    assertEquals(0.0, n12, tol)

    val u11 = v1.massNormalizedVector1 * v1.massNormalizedVector1 +
      v1.massNormalizedVector2 * v1.massNormalizedVector2
    val u22 = v2.massNormalizedVector1 * v2.massNormalizedVector1 +
      v2.massNormalizedVector2 * v2.massNormalizedVector2
    val u12 = v1.massNormalizedVector1 * v2.massNormalizedVector1 +
      v1.massNormalizedVector2 * v2.massNormalizedVector2

    assertEquals(1.0, u11, tol)
    assertEquals(1.0, u22, tol)
    assertEquals(0.0, u12, tol)
  }

  @Test
  fun test01_parameterValidationAndInvalidNumericInputs() {
    // Invalid masses
    assertThrowsIllegalArgument { CoupledOscillatorParameters(0.0, 1.0, 1.0, 1.0, 0.5, 0.0, 0.0, 0.0, 0.0) }
    assertThrowsIllegalArgument { CoupledOscillatorParameters(-1.0, 1.0, 1.0, 1.0, 0.5, 0.0, 0.0, 0.0, 0.0) }
    assertThrowsIllegalArgument { CoupledOscillatorParameters(1.0, 0.0, 1.0, 1.0, 0.5, 0.0, 0.0, 0.0, 0.0) }
    assertThrowsIllegalArgument { CoupledOscillatorParameters(1.0, Double.NaN, 1.0, 1.0, 0.5, 0.0, 0.0, 0.0, 0.0) }
    assertThrowsIllegalArgument { CoupledOscillatorParameters(Double.POSITIVE_INFINITY, 1.0, 1.0, 1.0, 0.5, 0.0, 0.0, 0.0, 0.0) }

    // Invalid spring constants
    assertThrowsIllegalArgument { CoupledOscillatorParameters(1.0, 1.0, 0.0, 1.0, 0.5, 0.0, 0.0, 0.0, 0.0) }
    assertThrowsIllegalArgument { CoupledOscillatorParameters(1.0, 1.0, 1.0, -0.1, 0.5, 0.0, 0.0, 0.0, 0.0) }
    assertThrowsIllegalArgument { CoupledOscillatorParameters(1.0, 1.0, 1.0, 1.0, -0.01, 0.0, 0.0, 0.0, 0.0) }
    assertThrowsIllegalArgument { CoupledOscillatorParameters(1.0, 1.0, Double.NaN, 1.0, 0.5, 0.0, 0.0, 0.0, 0.0) }
    assertThrowsIllegalArgument { CoupledOscillatorParameters(1.0, 1.0, 1.0, Double.POSITIVE_INFINITY, 0.5, 0.0, 0.0, 0.0, 0.0) }
    assertThrowsIllegalArgument { CoupledOscillatorParameters(1.0, 1.0, 1.0, 1.0, Double.NaN, 0.0, 0.0, 0.0, 0.0) }
    assertThrowsIllegalArgument { CoupledOscillatorParameters(1.0, 1.0, 1.0, 1.0, Double.POSITIVE_INFINITY, 0.0, 0.0, 0.0, 0.0) }

    // Invalid initial kinematics
    assertThrowsIllegalArgument { CoupledOscillatorParameters(1.0, 1.0, 1.0, 1.0, 0.5, Double.NaN, 0.0, 0.0, 0.0) }
    assertThrowsIllegalArgument { CoupledOscillatorParameters(1.0, 1.0, 1.0, 1.0, 0.5, 0.0, Double.NEGATIVE_INFINITY, 0.0, 0.0) }
    assertThrowsIllegalArgument { CoupledOscillatorParameters(1.0, 1.0, 1.0, 1.0, 0.5, 0.0, 0.0, Double.POSITIVE_INFINITY, 0.0) }
    assertThrowsIllegalArgument { CoupledOscillatorParameters(1.0, 1.0, 1.0, 1.0, 0.5, 0.0, 0.0, 0.0, Double.NaN) }

    // Derived overflow checks
    assertThrowsIllegalArgument { CoupledOscillatorParameters(1e-300, 1.0, 1e300, 1.0, 0.0, 0.0, 0.0, 0.0, 0.0) }
    assertThrowsIllegalArgument { CoupledOscillatorParameters(1.0, 1.0, 1e308, 1.0, 1e308, 0.0, 0.0, 0.0, 0.0) }
    assertThrowsIllegalArgument { CoupledOscillatorParameters(1.0, 1.0, 1.0, 1.0, 1.0, 1e200, -1e200, 0.0, 0.0) }

    // Engine config validation
    val valid = defaultSymmetric()
    assertThrowsIllegalArgument { CoupledOscillatorEngine(valid, maxPhaseStep = 0.0) }
    assertThrowsIllegalArgument { CoupledOscillatorEngine(valid, maxPhaseStep = -0.1) }
    assertThrowsIllegalArgument { CoupledOscillatorEngine(valid, maxPhaseStep = Double.NaN) }
    assertThrowsIllegalArgument { CoupledOscillatorEngine(valid, maxInternalSubsteps = 0) }
    assertThrowsIllegalArgument { CoupledOscillatorEngine(valid, maxInternalSubsteps = -5) }
  }

  @Test
  fun test02_equationsOfMotionAndCouplingForceSigns() {
    val p = CoupledOscillatorParameters(
      mass1 = 2.0,
      mass2 = 4.0,
      springConstant1 = 10.0,
      springConstant2 = 12.0,
      couplingConstant = 6.0,
      initialDisplacement1 = 0.0,
      initialDisplacement2 = 0.5,
      initialVelocity1 = 0.0,
      initialVelocity2 = 0.0,
    )
    val engine = CoupledOscillatorEngine(p)

    // With x1 = 0, x2 = +0.5: coupling pulls m1 in +x direction, both k2 and kc pull m2 in -x direction.
    assertEquals(1.5, engine.acceleration1At(0.0, 0.5), 1e-15)    // (+6 * 0.5) / 2 = +1.5
    assertEquals(-2.25, engine.acceleration2At(0.0, 0.5), 1e-15)  // (-(12 + 6) * 0.5) / 4 = -2.25

    // Equal displacements eliminate coupling force (x1 - x2 = 0).
    assertEquals(-1.5, engine.acceleration1At(0.3, 0.3), 1e-15)   // -10 * 0.3 / 2 = -1.5
    assertEquals(-0.9, engine.acceleration2At(0.3, 0.3), 1e-15)   // -12 * 0.3 / 4 = -0.9

    // Opposite displacements maximize restoring coupling force.
    assertEquals(-2.2, engine.acceleration1At(0.2, -0.2), 1e-15)  // (-16*0.2 + 6*(-0.2))/2 = -2.2
    assertEquals(1.2, engine.acceleration2At(0.2, -0.2), 1e-15)   // (6*0.2 - 18*(-0.2))/4 = +1.2
  }

  @Test
  fun test03_symmetricSystemInPhaseAndOutOfPhaseNormalModes() {
    val m = 2.0
    val k = 8.0
    val kc = 6.0
    val p = defaultSymmetric(kc = kc)
    val engine = CoupledOscillatorEngine(p)

    val expectedOmega1 = sqrt(k / m)                 // sqrt(4) = 2.0 rad/s
    val expectedOmega2 = sqrt((k + 2.0 * kc) / m)    // sqrt(10) rad/s
    val expectedPhi = 1.0 / sqrt(2.0 * m)            // 0.5

    assertEquals(expectedOmega1, engine.mode1.angularFrequency, 1e-15)
    assertEquals(expectedOmega2, engine.mode2.angularFrequency, 1e-15)
    assertTrue(engine.mode1.angularFrequency < engine.mode2.angularFrequency)
    assertFalse(engine.normalModes.isDegenerate)

    // In-phase eigenvector proportional to [1, 1], deterministic positive sign convention.
    assertEquals(expectedPhi, engine.mode1.eigenvector1, 1e-15)
    assertEquals(expectedPhi, engine.mode1.eigenvector2, 1e-15)

    // Out-of-phase eigenvector proportional to [1, -1], deterministic positive first component.
    assertEquals(expectedPhi, engine.mode2.eigenvector1, 1e-15)
    assertEquals(-expectedPhi, engine.mode2.eigenvector2, 1e-15)

    verifyMassOrthonormality(p, engine.normalModes)
    verifyGeneralizedEigenproblem(p, engine.normalModes, tol = 1e-14)
  }

  @Test
  fun test04_unequalMassesAndSpringsIncludingStiffCoupling() {
    // General asymmetric system verified against closed-form characteristic polynomial roots.
    val p = CoupledOscillatorParameters(
      mass1 = 1.5,
      mass2 = 3.2,
      springConstant1 = 9.0,
      springConstant2 = 21.0,
      couplingConstant = 14.0,
      initialDisplacement1 = 0.2,
      initialDisplacement2 = -0.1,
      initialVelocity1 = 0.4,
      initialVelocity2 = -0.3,
    )
    val engine = CoupledOscillatorEngine(p)
    val modes = engine.normalModes

    // Check characteristic equation trace and determinant identities.
    val expectedTrace = (p.springConstant1 + p.couplingConstant) / p.mass1 +
      (p.springConstant2 + p.couplingConstant) / p.mass2
    val expectedDet = (p.springConstant1 * p.springConstant2 +
      p.couplingConstant * (p.springConstant1 + p.springConstant2)) / (p.mass1 * p.mass2)
    val actualTrace = modes.mode1.eigenvalue + modes.mode2.eigenvalue
    val actualDet = modes.mode1.eigenvalue * modes.mode2.eigenvalue

    assertEquals(expectedTrace, actualTrace, 1e-13 * expectedTrace)
    assertEquals(expectedDet, actualDet, 1e-13 * expectedDet)
    assertTrue(modes.mode1.angularFrequency < modes.mode2.angularFrequency)
    verifyMassOrthonormality(p, modes)
    verifyGeneralizedEigenproblem(p, modes, tol = 1e-14)

    // Stiff coupling regime (kc >> k1, k2) tests cancellation-free lower eigenvalue computation.
    val stiff = CoupledOscillatorParameters(
      mass1 = 2.0,
      mass2 = 3.0,
      springConstant1 = 5.0,
      springConstant2 = 7.0,
      couplingConstant = 1.0e8,
      initialDisplacement1 = 1e-3,
      initialDisplacement2 = 1e-3,
      initialVelocity1 = 0.0,
      initialVelocity2 = 0.0,
    )
    val stiffModes = stiff.normalModes
    // For kc -> infinity, both masses move rigidly: omega1 -> sqrt((k1 + k2) / (m1 + m2)) = sqrt(12 / 5).
    val rigidLimitOmega = sqrt((5.0 + 7.0) / (2.0 + 3.0))
    assertEquals(rigidLimitOmega, stiffModes.mode1.angularFrequency, 1e-6)
    verifyMassOrthonormality(stiff, stiffModes, tol = 1e-14)
    verifyGeneralizedEigenproblem(stiff, stiffModes, tol = 1e-13)
  }

  @Test
  fun test05_eigenvectorMassNormalizationAndOrthogonality() {
    val cases = listOf(
      CoupledOscillatorParameters(0.25, 4.0, 2.0, 100.0, 12.0, 0.1, -0.2, 0.3, -0.1),
      CoupledOscillatorParameters(10.0, 0.5, 50.0, 15.0, 1.0e-6, 0.5, 0.5, 0.0, 0.0),
      CoupledOscillatorParameters(1.0, 2.5, 6.0, 18.0, 0.0, 0.3, 0.4, 0.0, 0.0),
      CoupledOscillatorParameters(3.0, 3.0, 12.0, 12.0, 24.0, 0.1, 0.0, 0.0, 0.2),
    )
    for (p in cases) {
      verifyMassOrthonormality(p, p.normalModes, tol = 1e-14)
    }
  }

  @Test
  fun test06_eigenvectorsSatisfyGeneralizedEigenvalueEquation() {
    val cases = listOf(
      CoupledOscillatorParameters(1.2, 2.8, 7.5, 19.0, 5.5, 0.2, -0.15, 0.0, 0.0),
      CoupledOscillatorParameters(5.0, 5.0, 20.0, 20.0, 30.0, 0.1, 0.1, 0.0, 0.0),
      CoupledOscillatorParameters(0.8, 3.5, 3.0, 42.0, 1e-9, 0.1, 0.2, 0.0, 0.0),
      CoupledOscillatorParameters(1.0, 1.0, 9.0, 9.0, 1e-10, 0.1, 0.0, 0.0, 0.0),
    )
    for (p in cases) {
      verifyGeneralizedEigenproblem(p, p.normalModes, tol = 1e-13)
    }
  }

  @Test
  fun test07_zeroCouplingIndependentOscillatorLimit() {
    // Case A: a11 < a22
    val pA = CoupledOscillatorParameters(
      mass1 = 2.0,
      mass2 = 1.0,
      springConstant1 = 8.0,   // omega1 = 2.0
      springConstant2 = 16.0,  // omega2 = 4.0
      couplingConstant = 0.0,
      initialDisplacement1 = 0.4,
      initialDisplacement2 = -0.25,
      initialVelocity1 = -0.3,
      initialVelocity2 = 0.9,
    )
    val coupledA = CoupledOscillatorEngine(pA)
    val shm1 = OscillationEngine(ShmParameters(2.0, 8.0, 0.4, -0.3), OscillatorIntegratorType.VELOCITY_VERLET)
    val shm2 = OscillationEngine(ShmParameters(1.0, 16.0, -0.25, 0.9), OscillatorIntegratorType.VELOCITY_VERLET)

    assertEquals(2.0, coupledA.mode1.angularFrequency, 1e-15)
    assertEquals(4.0, coupledA.mode2.angularFrequency, 1e-15)
    assertEquals(1.0, coupledA.mode1.massNormalizedVector1, 0.0)
    assertEquals(0.0, coupledA.mode1.massNormalizedVector2, 0.0)
    assertEquals(0.0, coupledA.mode2.massNormalizedVector1, 0.0)
    assertEquals(1.0, coupledA.mode2.massNormalizedVector2, 0.0)

    // Compare step-by-step against two independent Stage 6B SHM engines using matching substep count.
    repeat(120) {
      val dt = 0.005 // maxOmega * dt = 0.02 <= 0.1 -> 1 substep in all engines
      assertTrue(coupledA.step(dt))
      assertTrue(shm1.step(dt))
      assertTrue(shm2.step(dt))
      assertEquals(shm1.displacement, coupledA.displacement1, 1e-15)
      assertEquals(shm1.velocity, coupledA.velocity1, 1e-15)
      assertEquals(shm2.displacement, coupledA.displacement2, 1e-15)
      assertEquals(shm2.velocity, coupledA.velocity2, 1e-15)
    }

    // Case B: a11 > a22 -> modes must still be sorted ascending.
    val pB = CoupledOscillatorParameters(
      mass1 = 1.0,
      mass2 = 2.0,
      springConstant1 = 25.0,  // omega = 5.0
      springConstant2 = 8.0,   // omega = 2.0
      couplingConstant = 0.0,
      initialDisplacement1 = 0.1,
      initialDisplacement2 = 0.2,
      initialVelocity1 = 0.0,
      initialVelocity2 = 0.0,
    )
    val modesB = pB.normalModes
    assertEquals(2.0, modesB.mode1.angularFrequency, 1e-15)
    assertEquals(5.0, modesB.mode2.angularFrequency, 1e-15)
    assertEquals(0.0, modesB.mode1.massNormalizedVector1, 0.0)
    assertEquals(1.0, modesB.mode1.massNormalizedVector2, 0.0)
    assertEquals(1.0, modesB.mode2.massNormalizedVector1, 0.0)
    assertEquals(0.0, modesB.mode2.massNormalizedVector2, 0.0)
  }

  @Test
  fun test08_deterministicBehaviorForRepeatedAndDegenerateEigenvalues() {
    // Different masses and springs tuned to identical uncoupled frequency: k1/m1 = k2/m2 = 9.0.
    val p = CoupledOscillatorParameters(
      mass1 = 1.5,
      mass2 = 3.0,
      springConstant1 = 13.5,
      springConstant2 = 27.0,
      couplingConstant = 0.0,
      initialDisplacement1 = 0.2,
      initialDisplacement2 = -0.5,
      initialVelocity1 = 0.1,
      initialVelocity2 = 0.4,
    )
    val first = p.normalModes
    val second = p.normalModes

    assertTrue(first.isDegenerate)
    assertEquals(first, second)
    assertEquals(3.0, first.mode1.angularFrequency, 1e-15)
    assertEquals(3.0, first.mode2.angularFrequency, 1e-15)
    assertEquals(1.0, first.mode1.massNormalizedVector1, 0.0)
    assertEquals(0.0, first.mode1.massNormalizedVector2, 0.0)
    assertEquals(0.0, first.mode2.massNormalizedVector1, 0.0)
    assertEquals(1.0, first.mode2.massNormalizedVector2, 0.0)
    verifyMassOrthonormality(p, first)
    verifyGeneralizedEigenproblem(p, first, tol = 1e-14)
  }

  @Test
  fun test09_modalDecompositionAndReconstructionOfInitialConditions() {
    val p = CoupledOscillatorParameters(
      mass1 = 1.8,
      mass2 = 2.7,
      springConstant1 = 11.0,
      springConstant2 = 17.5,
      couplingConstant = 6.5,
      initialDisplacement1 = 0.35,
      initialDisplacement2 = -0.42,
      initialVelocity1 = -0.8,
      initialVelocity2 = 1.15,
    )
    val engine = CoupledOscillatorEngine(p)
    val q0 = engine.initialModalCoordinates
    val (rx1, rx2) = engine.reconstructDisplacement(q0.q1, q0.q2)
    val (rv1, rv2) = engine.reconstructVelocity(q0.qDot1, q0.qDot2)

    assertEquals(p.initialDisplacement1, rx1, 1e-15)
    assertEquals(p.initialDisplacement2, rx2, 1e-15)
    assertEquals(p.initialVelocity1, rv1, 1e-15)
    assertEquals(p.initialVelocity2, rv2, 1e-15)

    // Pure mode-1 excitation must keep mode-2 amplitude identically near zero over time.
    val m1 = engine.mode1
    val pureMode1Params = CoupledOscillatorParameters(
      mass1 = p.mass1,
      mass2 = p.mass2,
      springConstant1 = p.springConstant1,
      springConstant2 = p.springConstant2,
      couplingConstant = p.couplingConstant,
      initialDisplacement1 = m1.eigenvector1 * 0.4,
      initialDisplacement2 = m1.eigenvector2 * 0.4,
      initialVelocity1 = m1.eigenvector1 * 0.1,
      initialVelocity2 = m1.eigenvector2 * 0.1,
    )
    val pureEngine = CoupledOscillatorEngine(pureMode1Params)
    assertEquals(0.4, pureEngine.initialModalCoordinates.q1, 1e-14)
    assertEquals(0.0, pureEngine.initialModalCoordinates.q2, 1e-14)
    assertEquals(0.1, pureEngine.initialModalCoordinates.qDot1, 1e-14)
    assertEquals(0.0, pureEngine.initialModalCoordinates.qDot2, 1e-14)

    val later = pureEngine.analyticalStateAt(2.73)
    assertEquals(0.0, later.modalCoordinates.q2, 1e-14)
    assertEquals(0.0, later.modalCoordinates.qDot2, 1e-14)
  }

  @Test
  fun test10_analyticalDisplacementAndVelocityAgreementAndExtremeTimes() {
    val p = CoupledOscillatorParameters(
      mass1 = 1.5,
      mass2 = 2.5,
      springConstant1 = 10.0,
      springConstant2 = 15.0,
      couplingConstant = 8.0,
      initialDisplacement1 = 0.25,
      initialDisplacement2 = -0.15,
      initialVelocity1 = 0.6,
      initialVelocity2 = -0.35,
    )
    val engine = CoupledOscillatorEngine(p)

    // Verify velocity is the exact time derivative of displacement via central finite difference.
    val h = 1e-7
    for (t in doubleArrayOf(0.001, 0.37, 1.85, 5.2)) {
      val s = engine.analyticalStateAt(t)
      val sp = engine.analyticalStateAt(t + h)
      val sm = engine.analyticalStateAt(t - h)
      val fdV1 = (sp.displacement1 - sm.displacement1) / (2.0 * h)
      val fdV2 = (sp.displacement2 - sm.displacement2) / (2.0 * h)
      assertEquals(fdV1, s.velocity1, 1e-7)
      assertEquals(fdV2, s.velocity2, 1e-7)

      // Analytical total energy must equal initial total energy to near machine precision.
      val e = computeEnergy(
        p.mass1, p.mass2, p.springConstant1, p.springConstant2, p.couplingConstant,
        s.displacement1, s.displacement2, s.velocity1, s.velocity2,
      )
      assertEquals(p.initialTotalEnergy, e.totalEnergy, 1e-13 * p.initialTotalEnergy)
    }

    // t = 0 reproduces initial conditions exactly.
    val s0 = engine.analyticalStateAt(0.0)
    assertEquals(p.initialDisplacement1, s0.displacement1, 1e-15)
    assertEquals(p.initialDisplacement2, s0.displacement2, 1e-15)
    assertEquals(p.initialVelocity1, s0.velocity1, 1e-15)
    assertEquals(p.initialVelocity2, s0.velocity2, 1e-15)

    // Very small omega * t (sinc Taylor branch) stays accurate and finite.
    val tinyP = CoupledOscillatorParameters(
      mass1 = 1e10,
      mass2 = 1e10,
      springConstant1 = 1e-6,
      springConstant2 = 1e-6,
      couplingConstant = 1e-7,
      initialDisplacement1 = 0.0,
      initialDisplacement2 = 0.0,
      initialVelocity1 = 0.5,
      initialVelocity2 = -0.25,
    )
    val tinyEngine = CoupledOscillatorEngine(tinyP)
    val sTiny = tinyEngine.analyticalStateAt(1e-2)
    assertEquals(0.005, sTiny.displacement1, 1e-15)
    assertEquals(-0.0025, sTiny.displacement2, 1e-15)

    // Large finite omega * t stays finite and bounded by energy.
    val sLarge = engine.analyticalStateAt(1.0e6)
    assertTrue(sLarge.displacement1.isFinite() && sLarge.displacement2.isFinite())
    assertTrue(sLarge.velocity1.isFinite() && sLarge.velocity2.isFinite())

    // Negative / non-finite times are rejected.
    assertThrowsIllegalArgument { engine.analyticalStateAt(-1e-6) }
    assertThrowsIllegalArgument { engine.analyticalStateAt(Double.NaN) }
    assertThrowsIllegalArgument { engine.analyticalStateAt(Double.POSITIVE_INFINITY) }
  }

  @Test
  fun test11_velocityVerletAgreementWithAnalyticalModalSolution() {
    val p = CoupledOscillatorParameters(
      mass1 = 1.2,
      mass2 = 2.4,
      springConstant1 = 12.0,
      springConstant2 = 18.0,
      couplingConstant = 9.0,
      initialDisplacement1 = 0.4,
      initialDisplacement2 = -0.2,
      initialVelocity1 = 0.3,
      initialVelocity2 = -0.5,
    )
    val engine = CoupledOscillatorEngine(p)

    var maxPosErr = 0.0
    var maxVelErr = 0.0
    val steps = 1200 // 5.0 s at 1/240 s
    for (i in 1..steps) {
      assertTrue(engine.step(FIXED_DT))
      val exact = engine.analyticalStateAt(i * FIXED_DT)
      val errX = max(abs(engine.displacement1 - exact.displacement1), abs(engine.displacement2 - exact.displacement2))
      val errV = max(abs(engine.velocity1 - exact.velocity1), abs(engine.velocity2 - exact.velocity2))
      if (errX > maxPosErr) maxPosErr = errX
      if (errV > maxVelErr) maxVelErr = errV
    }

    assertTrue("Max displacement error too large: $maxPosErr", maxPosErr < 1e-3)
    assertTrue("Max velocity error too large: $maxVelErr", maxVelErr < 4e-3)
  }

  @Test
  fun test12_secondOrderTimestepConvergence() {
    val p = CoupledOscillatorParameters(
      mass1 = 1.5,
      mass2 = 2.5,
      springConstant1 = 6.0,
      springConstant2 = 10.0,
      couplingConstant = 4.0,
      initialDisplacement1 = 0.5,
      initialDisplacement2 = -0.3,
      initialVelocity1 = 0.2,
      initialVelocity2 = 0.4,
    )
    val endTime = 2.0

    fun globalErrorForSteps(numSteps: Int): Double {
      val engine = CoupledOscillatorEngine(p)
      val dt = endTime / numSteps
      repeat(numSteps) {
        assertTrue(engine.step(dt))
        assertEquals(1, engine.lastSubsteps)
      }
      val exact = engine.analyticalStateAt(endTime)
      return abs(engine.displacement1 - exact.displacement1) +
        abs(engine.displacement2 - exact.displacement2) +
        abs(engine.velocity1 - exact.velocity1) +
        abs(engine.velocity2 - exact.velocity2)
    }

    // maxOmega ≈ 2.86 rad/s -> at 100 steps dt = 0.02 s, maxOmega*dt ≈ 0.057 <= 0.1 (1 substep).
    val err100 = globalErrorForSteps(100)
    val err200 = globalErrorForSteps(200)
    val err400 = globalErrorForSteps(400)

    val ratio1 = err100 / err200
    val ratio2 = err200 / err400

    assertTrue("Expected ~4x error reduction (100->200), got $ratio1", ratio1 in 3.8..4.2)
    assertTrue("Expected ~4x error reduction (200->400), got $ratio2", ratio2 in 3.8..4.2)
  }

  @Test
  fun test13_longDurationBoundedEnergyErrorWithoutSecularGrowth() {
    val p = CoupledOscillatorParameters(
      mass1 = 1.0,
      mass2 = 1.6,
      springConstant1 = 16.0,
      springConstant2 = 25.0,
      couplingConstant = 12.0,
      initialDisplacement1 = 0.6,
      initialDisplacement2 = -0.2,
      initialVelocity1 = 0.0,
      initialVelocity2 = 0.5,
    )
    val engine = CoupledOscillatorEngine(p)
    val e0 = engine.initialTotalEnergy
    val fastPeriod = engine.mode2.periodSeconds
    val dt = FIXED_DT
    val stepsPerFastPeriod = (fastPeriod / dt).toInt()
    val totalPeriods = 60
    val totalSteps = stepsPerFastPeriod * totalPeriods

    var maxRelErr = 0.0
    var earlyMaxRelErr = 0.0
    var lateMaxRelErr = 0.0

    for (step in 1..totalSteps) {
      assertTrue("Step $step failed", engine.step(dt))
      val e = engine.energy()
      assertTrue(e.isFinite())
      val relErr = abs(e.totalEnergy - e0) / e0
      if (relErr > maxRelErr) maxRelErr = relErr
      if (step <= 15 * stepsPerFastPeriod && relErr > earlyMaxRelErr) earlyMaxRelErr = relErr
      if (step > 45 * stepsPerFastPeriod && relErr > lateMaxRelErr) lateMaxRelErr = relErr
    }

    assertTrue("Energy oscillation exceeded bound: $maxRelErr", maxRelErr < 5e-4)
    assertTrue(
      "Unexpected secular energy growth: early=$earlyMaxRelErr, late=$lateMaxRelErr",
      lateMaxRelErr < earlyMaxRelErr * 1.1,
    )
  }

  @Test
  fun test14_weaklyCoupledEnergyTransferWhenOneMassStartsAtRest() {
    // Symmetric coupled pair with exact commensurable modes: ω₁ = 4 rad/s, ω₂ = 5 rad/s.
    // Complete energy transfer from mass 1 to mass 2 occurs at t_beat = π / (ω₂ - ω₁) = π s,
    // where x₁ = 0, v₁ = 0, x₂ = +0.5 m, v₂ = 0.
    val m = 1.0
    val k = 16.0
    val kc = 4.5
    val a = 0.5
    val p = CoupledOscillatorParameters(
      mass1 = m,
      mass2 = m,
      springConstant1 = k,
      springConstant2 = k,
      couplingConstant = kc,
      initialDisplacement1 = a,
      initialDisplacement2 = 0.0,
      initialVelocity1 = 0.0,
      initialVelocity2 = 0.0,
    )
    val engine = CoupledOscillatorEngine(p)
    val beatTransferTime = PI / (engine.mode2.angularFrequency - engine.mode1.angularFrequency)
    assertEquals(PI, beatTransferTime, 1e-14)

    val exactAtTransfer = engine.analyticalStateAt(beatTransferTime)
    assertEquals(0.0, exactAtTransfer.displacement1, 1e-14)
    assertEquals(0.0, exactAtTransfer.velocity1, 1e-14)
    assertEquals(a, exactAtTransfer.displacement2, 1e-14)
    assertEquals(0.0, exactAtTransfer.velocity2, 1e-14)

    // Verify numerical simulation also transfers majority of energy from mass 1 to mass 2.
    var time = 0.0
    val dt = 0.005
    while (time + dt <= beatTransferTime) {
      assertTrue(engine.step(dt))
      time += dt
    }
    val remaining = beatTransferTime - time
    if (remaining > 1e-12) assertTrue(engine.step(remaining))

    val e = engine.energy()
    val e1 = e.kineticEnergy1 + e.potentialEnergy1
    val e2 = e.kineticEnergy2 + e.potentialEnergy2
    val expectedMass2Energy = 0.5 * k * a * a
    val expectedCouplingEnergy = 0.5 * kc * a * a
    assertTrue("Expected mass 1 nearly drained: e1=$e1", e1 < 1e-5 * engine.initialTotalEnergy)
    assertEquals(expectedMass2Energy, e2, 1e-4)
    assertEquals(expectedCouplingEnergy, e.couplingPotentialEnergy, 1e-4)
    assertEquals(engine.initialTotalEnergy, e2 + e.couplingPotentialEnergy, 1e-4)
  }

  @Test
  fun test15_resetAndDeterministicExecution() {
    val p = CoupledOscillatorParameters(
      mass1 = 1.3,
      mass2 = 2.1,
      springConstant1 = 9.5,
      springConstant2 = 14.0,
      couplingConstant = 5.2,
      initialDisplacement1 = -0.3,
      initialDisplacement2 = 0.45,
      initialVelocity1 = 0.7,
      initialVelocity2 = -0.25,
    )
    val sequence = doubleArrayOf(0.002, FIXED_DT, 0.01, 0.0033, 1.0 / 120.0, 0.025)

    val a = CoupledOscillatorEngine(p)
    val b = CoupledOscillatorEngine(p)

    for (dt in sequence) {
      assertTrue(a.step(dt))
      assertTrue(b.step(dt))
      assertEquals(a.snapshot(), b.snapshot())
    }

    val firstSnapshot = a.snapshot()
    a.reset()
    assertEquals(p.initialDisplacement1, a.displacement1, 0.0)
    assertEquals(p.initialDisplacement2, a.displacement2, 0.0)
    assertEquals(p.initialVelocity1, a.velocity1, 0.0)
    assertEquals(p.initialVelocity2, a.velocity2, 0.0)
    assertEquals(0.0, a.simulationTime, 0.0)
    assertEquals(0L, a.stepCount)
    assertEquals(0, a.lastSubsteps)
    assertEquals(p.initialTotalEnergy, a.energy().totalEnergy, 0.0)

    for (dt in sequence) {
      assertTrue(a.step(dt))
    }
    assertEquals(firstSnapshot, a.snapshot())
  }

  @Test
  fun test16_substepLimitingMax256RejectionAndAtomicRollback() {
    // Symmetric pair with m=1, k=40_000, kc=0 => omega_max = 200 rad/s.
    // At dt = 1/240 s: omega_max * dt = 0.8333 => ceil(8.333) = 9 substeps.
    val stiff = CoupledOscillatorEngine(
      CoupledOscillatorParameters(1.0, 1.0, 40_000.0, 1.0, 0.0, 0.05, 0.0, 0.0, 0.0),
    )
    assertTrue(stiff.step(FIXED_DT))
    assertEquals(9, stiff.lastSubsteps)
    assertTrue(stiff.maxAngularFrequency * (FIXED_DT / stiff.lastSubsteps) <= MAX_OSCILLATION_PHASE_STEP)

    // Highest mode driven by coupling spring kc:
    // m1=m2=1, k1=k2=100, kc=31_200 => omega_2 = sqrt(62_500) = 250 rad/s.
    // dt = 0.1 s => omega_max * dt = 25.0 <= 25.6 (256 substeps cap).
    val withinCap = CoupledOscillatorEngine(
      CoupledOscillatorParameters(1.0, 1.0, 100.0, 100.0, 31_200.0, 0.01, -0.01, 0.0, 0.0),
    )
    assertEquals(250.0, withinCap.maxAngularFrequency, 1e-12)
    assertTrue(withinCap.step(0.1))
    assertTrue(withinCap.lastSubsteps <= MAX_INTERNAL_SUBSTEPS)
    assertTrue(withinCap.maxAngularFrequency * (0.1 / withinCap.lastSubsteps) <= MAX_OSCILLATION_PHASE_STEP)

    // Exceeds 256-substep cap: omega_2 = 257 rad/s, dt = 0.1 s => 25.7 > 25.6.
    val kcOver = (257.0 * 257.0 - 100.0) / 2.0
    val beyondCap = CoupledOscillatorEngine(
      CoupledOscillatorParameters(1.0, 1.0, 100.0, 100.0, kcOver, 0.01, -0.01, 0.05, -0.05),
    )
    repeat(5) { assertTrue(beyondCap.step(0.01)) }
    val baseline = beyondCap.snapshot()

    val badTimesteps = doubleArrayOf(0.0, -0.01, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, 0.1)
    for (badDt in badTimesteps) {
      assertFalse("Expected rejection for dt=$badDt", beyondCap.step(badDt))
      assertEquals("State mutated after rejected dt=$badDt", baseline, beyondCap.snapshot())
    }
  }

  @Test
  fun test17_rejectionOfNonFiniteIntermediateAndPostStepStates() {
    // Case A: Phase advance omega_max * dt overflows to Infinity.
    val hugeOmegaParams = CoupledOscillatorParameters(
      mass1 = 1.0,
      mass2 = 1.0,
      springConstant1 = 1e200,
      springConstant2 = 1e200,
      couplingConstant = 0.0,
      initialDisplacement1 = 1e-100,
      initialDisplacement2 = 0.0,
      initialVelocity1 = 0.0,
      initialVelocity2 = 0.0,
    )
    val hugeOmegaEngine = CoupledOscillatorEngine(hugeOmegaParams)
    val baseHuge = hugeOmegaEngine.snapshot()
    assertFalse(hugeOmegaEngine.step(1e250))
    assertEquals(baseHuge, hugeOmegaEngine.snapshot())

    // Analytical state also rejects overflowing phase product omega * t.
    assertThrowsIllegalArgument { hugeOmegaEngine.analyticalStateAt(1e250) }

    // Case B: Valid initial state just below Double.MAX_VALUE where Velocity Verlet's small positive
    // energy oscillation pushes post-step total energy past Double.MAX_VALUE (+Infinity).
    val xMax = sqrt(2.0) * sqrt(Double.MAX_VALUE * 0.99999)
    val nearOverflow = CoupledOscillatorParameters(
      mass1 = 1.0,
      mass2 = 1.0,
      springConstant1 = 1.0,
      springConstant2 = 1.0,
      couplingConstant = 0.0,
      initialDisplacement1 = xMax,
      initialDisplacement2 = 0.0,
      initialVelocity1 = 0.0,
      initialVelocity2 = 0.0,
    )
    assertTrue(nearOverflow.initialEnergy.isFinite())
    val nearEngine = CoupledOscillatorEngine(nearOverflow)
    val baseNear = nearEngine.snapshot()
    // Starting near zero crossing with pure velocity at peak energy causes Verlet's transient
    // overshoot (1.000025 * E0 at h = 0.1) to exceed Double.MAX_VALUE.
    val nearVelOverflow = CoupledOscillatorParameters(
      mass1 = 1.0,
      mass2 = 1.0,
      springConstant1 = 1.0,
      springConstant2 = 1.0,
      couplingConstant = 0.0,
      initialDisplacement1 = 0.0,
      initialDisplacement2 = 0.0,
      initialVelocity1 = xMax,
      initialVelocity2 = 0.0,
    )
    assertTrue(nearVelOverflow.initialEnergy.isFinite())
    val velOverflowEngine = CoupledOscillatorEngine(nearVelOverflow)
    val baseVel = velOverflowEngine.snapshot()
    assertFalse("Expected atomic rejection on post-step energy overflow", velOverflowEngine.step(0.1))
    assertEquals(baseVel, velOverflowEngine.snapshot())

    // Ensure the peak-displacement engine itself didn't corrupt state on any rejected large dt.
    assertFalse(nearEngine.step(100.0))
    assertEquals(baseNear, nearEngine.snapshot())
  }
}
