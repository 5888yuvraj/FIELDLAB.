package com.example.physics.mechanics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.sin
import kotlin.math.sqrt

class NewtonianDynamicsLabEngineTest {

  private fun <T> MechanicsResult<T>.requireOk(): T =
    when (this) {
      is MechanicsResult.Ok -> value
      is MechanicsResult.Err -> throw AssertionError("Expected Ok, got Err: $failure")
    }

  private fun DynamicsLabSnapshot.metric(label: String): Double =
    metrics.first { it.label == label }.value

  @Test
  fun m21_firstLaw_equilibriumAndUnbalancedAndValidation() {
    val eq = NewtonianDynamicsLabEngine.evaluateFirstLaw(
      NewtonLawsParams(massKg = 5.0, appliedForceN = 20.0, opposingForceN = 20.0, initialVelMPerS = 4.0),
    ).requireOk()
    assertEquals("EQUILIBRIUM (ΣF = 0)", eq.regimeLabel)
    assertEquals(0.0, eq.metric("Net Force ΣFx"), 1e-9)
    assertEquals(0.0, eq.metric("Accel a_x"), 1e-9)
    assertEquals(4.0, eq.metric("Initial v₀"), 1e-9)
    assertTrue(eq.edgeNote!!.contains("Dynamic equilibrium"))

    val unbal = NewtonianDynamicsLabEngine.evaluateFirstLaw(
      NewtonLawsParams(massKg = 4.0, appliedForceN = 26.0, opposingForceN = 10.0, initialVelMPerS = 0.0),
    ).requireOk()
    assertEquals("ACCELERATING", unbal.regimeLabel)
    assertEquals(16.0, unbal.metric("Net Force ΣFx"), 1e-9)
    assertEquals(4.0, unbal.metric("Accel a_x"), 1e-9)
    assertEquals(-16.0, unbal.metric("Balancing F_eq"), 1e-9)

    assertTrue(NewtonianDynamicsLabEngine.evaluateFirstLaw(NewtonLawsParams(massKg = 0.0)) is MechanicsResult.Err)
    assertTrue(NewtonianDynamicsLabEngine.evaluateFirstLaw(NewtonLawsParams(massKg = Double.NaN)) is MechanicsResult.Err)
    assertTrue(NewtonianDynamicsLabEngine.evaluateFirstLaw(NewtonLawsParams(gravityMPerS2 = -9.8)) is MechanicsResult.Err)
  }

  @Test
  fun m22_secondLaw_angledForceConstrainedAndLiftoff() {
    val m = 5.0
    val g = 10.0
    val f = 20.0
    val thetaDeg = 30.0
    val res = NewtonianDynamicsLabEngine.evaluateSecondLaw(
      NewtonLawsParams(
        massKg = m,
        appliedForceN = f,
        appliedAngleDeg = thetaDeg,
        opposingForceN = 5.0,
        initialVelMPerS = 2.0,
        gravityMPerS2 = g,
        tProbeS = 3.0,
      ),
    ).requireOk()
    val expectedAx = (f * cos(thetaDeg * PI / 180.0) - 5.0) / m
    val expectedVx = 2.0 + expectedAx * 3.0
    assertEquals("CONSTRAINED 1D", res.regimeLabel)
    assertEquals(expectedAx, res.metric("a_x"), 1e-9)
    assertEquals(0.0, res.metric("a_y"), 1e-9)
    assertEquals(expectedVx, res.metric("v_x(t_probe)"), 1e-9)
    assertEquals(m * expectedVx, res.metric("Momentum p_x"), 1e-9)

    val liftoff = NewtonianDynamicsLabEngine.evaluateSecondLaw(
      NewtonLawsParams(massKg = 2.0, appliedForceN = 40.0, appliedAngleDeg = 90.0, opposingForceN = 0.0, gravityMPerS2 = 10.0),
    ).requireOk()
    assertEquals("LIFTOFF (a_y > 0)", liftoff.regimeLabel)
    assertEquals(10.0, liftoff.metric("a_y"), 1e-9)

    assertTrue(NewtonianDynamicsLabEngine.evaluateSecondLaw(NewtonLawsParams(massKg = -1.0)) is MechanicsResult.Err)
    assertTrue(NewtonianDynamicsLabEngine.evaluateSecondLaw(NewtonLawsParams(appliedForceN = Double.POSITIVE_INFINITY)) is MechanicsResult.Err)
  }

  @Test
  fun m23_thirdLaw_equalOppositeForcesAndMomentumConservation() {
    val res = NewtonianDynamicsLabEngine.evaluateThirdLaw(
      NewtonLawsParams(massKg = 2.0, massBKg = 8.0, appliedForceN = 16.0),
    ).requireOk()
    assertEquals(16.0, res.metric("F_{A on B}"), 1e-9)
    assertEquals(-16.0, res.metric("F_{B on A}"), 1e-9)
    assertEquals(0.0, res.metric("Pair Sum"), 1e-9)
    assertEquals(-8.0, res.metric("Accel a_A"), 1e-9)
    assertEquals(2.0, res.metric("Accel a_B"), 1e-9)
    assertEquals(4.0, res.metric("|a_A/a_B| = m_B/m_A"), 1e-9)

    assertTrue(NewtonianDynamicsLabEngine.evaluateThirdLaw(NewtonLawsParams(massKg = Double.NaN, massBKg = 5.0)) is MechanicsResult.Err)
    assertTrue(NewtonianDynamicsLabEngine.evaluateThirdLaw(NewtonLawsParams(massKg = 5.0, massBKg = 0.0)) is MechanicsResult.Err)
    assertTrue(NewtonianDynamicsLabEngine.evaluateThirdLaw(NewtonLawsParams(appliedForceN = Double.NaN)) is MechanicsResult.Err)
  }

  @Test
  fun m24_freeBodyDiagram_vectorDecompositionAndEquilibrant() {
    val res = NewtonianDynamicsLabEngine.evaluateFreeBodyDiagram(
      NewtonLawsParams(massKg = 10.0, appliedForceN = 50.0, appliedAngleDeg = 0.0, opposingForceN = 20.0, gravityMPerS2 = 9.81),
    ).requireOk()
    assertEquals("DYNAMIC FBD", res.regimeLabel)
    assertEquals(30.0, res.metric("ΣF_x"), 1e-9)
    assertEquals(0.0, res.metric("ΣF_y"), 1e-9)
    assertEquals(98.1, res.metric("Normal N"), 1e-9)
    assertEquals(30.0, res.metric("Equilibrant |F_eq|"), 1e-9)
    assertEquals(3.0, res.metric("Accel |a|"), 1e-9)

    assertTrue(NewtonianDynamicsLabEngine.evaluateFreeBodyDiagram(NewtonLawsParams(massKg = Double.NaN)) is MechanicsResult.Err)
    assertTrue(NewtonianDynamicsLabEngine.evaluateFreeBodyDiagram(NewtonLawsParams(gravityMPerS2 = -1.0)) is MechanicsResult.Err)
  }

  @Test
  fun m25_normalReaction_allScenariosNetForceAndValidation() {
    // Angled push/pull on horizontal surface: netFy = 0 when supported, netFx = F cos θ
    val angled = NewtonianDynamicsLabEngine.evaluateNormalReaction(
      ContactTensionParams(
        massKg = 10.0,
        appliedForceN = 40.0,
        angleDeg = 30.0,
        gravityMPerS2 = 10.0,
        normalScenario = NormalScenario.HORIZONTAL_ANGLED_FORCE,
      ),
    ).requireOk()
    assertEquals(80.0, angled.metric("Normal N"), 1e-9)
    val angledDiagram = angled.visual as DynamicsVisualPayload.VectorDiagram
    assertEquals(40.0 * cos(PI / 6.0), angledDiagram.netFx, 1e-9)
    assertEquals(0.0, angledDiagram.netFy, 1e-9)

    // Liftoff clamps normal to 0 and keeps netFy > 0
    val liftoff = NewtonianDynamicsLabEngine.evaluateNormalReaction(
      ContactTensionParams(
        massKg = 2.0,
        appliedForceN = 50.0,
        angleDeg = 90.0,
        gravityMPerS2 = 10.0,
        normalScenario = NormalScenario.HORIZONTAL_ANGLED_FORCE,
      ),
    ).requireOk()
    assertEquals(0.0, liftoff.metric("Normal N"), 1e-9)
    assertEquals("LIFTOFF (N = 0)", liftoff.regimeLabel)
    assertEquals(30.0, (liftoff.visual as DynamicsVisualPayload.VectorDiagram).netFy, 1e-9)

    // Elevator weightless limit
    val freeFall = NewtonianDynamicsLabEngine.evaluateNormalReaction(
      ContactTensionParams(massKg = 10.0, gravityMPerS2 = 9.81, elevatorAccelMPerS2 = -9.81, normalScenario = NormalScenario.ELEVATOR),
    ).requireOk()
    assertEquals(0.0, freeFall.metric("Normal N"), 1e-9)
    assertEquals("WEIGHTLESS (a ≤ −g)", freeFall.regimeLabel)

    // Incline scenario: N = mg cos θ, and out-of-range angle is safely handled & reported
    val incline = NewtonianDynamicsLabEngine.evaluateNormalReaction(
      ContactTensionParams(massKg = 10.0, angleDeg = 60.0, gravityMPerS2 = 10.0, normalScenario = NormalScenario.INCLINE),
    ).requireOk()
    assertEquals(50.0, incline.metric("Normal N = mg cos θ"), 1e-9)
    assertEquals(100.0 * sin(PI / 3.0), incline.metric("Parallel mg sin θ"), 1e-9)

    val inclineClamped = NewtonianDynamicsLabEngine.evaluateNormalReaction(
      ContactTensionParams(massKg = 10.0, angleDeg = 120.0, gravityMPerS2 = 10.0, normalScenario = NormalScenario.INCLINE),
    ).requireOk()
    assertEquals(0.0, inclineClamped.metric("Normal N = mg cos θ"), 1e-9)
    assertNotNull(inclineClamped.edgeNote)
    assertTrue(inclineClamped.edgeNote!!.contains("clamped"))

    // Validation & NaN rejection (previously bypassed <= 0 checks and risked unsafe cast)
    assertTrue(NewtonianDynamicsLabEngine.evaluateNormalReaction(ContactTensionParams(massKg = Double.NaN, normalScenario = NormalScenario.INCLINE)) is MechanicsResult.Err)
    assertTrue(NewtonianDynamicsLabEngine.evaluateNormalReaction(ContactTensionParams(gravityMPerS2 = Double.NaN, normalScenario = NormalScenario.INCLINE)) is MechanicsResult.Err)
    assertTrue(NewtonianDynamicsLabEngine.evaluateNormalReaction(ContactTensionParams(angleDeg = Double.POSITIVE_INFINITY, normalScenario = NormalScenario.INCLINE)) is MechanicsResult.Err)
  }

  @Test
  fun m26_tension_verticalCableAndSymmetricTwinRopes() {
    val taut = NewtonianDynamicsLabEngine.evaluateTension(
      ContactTensionParams(massKg = 5.0, gravityMPerS2 = 10.0, elevatorAccelMPerS2 = 2.0, tensionScenario = TensionScenario.VERTICAL_ELEVATOR),
    ).requireOk()
    assertEquals(60.0, taut.metric("Tension T"), 1e-9)
    assertEquals("TAUT CABLE", taut.regimeLabel)

    val slack = NewtonianDynamicsLabEngine.evaluateTension(
      ContactTensionParams(massKg = 5.0, gravityMPerS2 = 10.0, elevatorAccelMPerS2 = -12.0, tensionScenario = TensionScenario.VERTICAL_ELEVATOR),
    ).requireOk()
    assertEquals(0.0, slack.metric("Tension T"), 1e-9)
    assertEquals("SLACK CABLE (T = 0)", slack.regimeLabel)

    val twin = NewtonianDynamicsLabEngine.evaluateTension(
      ContactTensionParams(massKg = 10.0, gravityMPerS2 = 10.0, angleDeg = 30.0, tensionScenario = TensionScenario.TWIN_ROPES),
    ).requireOk()
    // 2 * T * sin(30°) = 100 => T = 100 N
    assertEquals(100.0, twin.metric("Each Rope T"), 1e-9)
    assertEquals(50.0, twin.metric("Vertical T_y"), 1e-9)

    assertTrue(NewtonianDynamicsLabEngine.evaluateTension(ContactTensionParams(massKg = Double.NaN)) is MechanicsResult.Err)
    assertTrue(NewtonianDynamicsLabEngine.evaluateTension(ContactTensionParams(gravityMPerS2 = 0.0)) is MechanicsResult.Err)
  }

  @Test
  fun m27_staticFriction_holdAndBreakawayAndValidation() {
    val hold = NewtonianDynamicsLabEngine.evaluateStaticFriction(
      FrictionInclineParams(massKg = 10.0, gravityMPerS2 = 10.0, muStatic = 0.5, muKinetic = 0.3, appliedForceN = 35.0),
    ).requireOk()
    assertEquals("STATIC HOLD", hold.regimeLabel)
    assertEquals(35.0, hold.metric("Friction |f|"), 1e-9)
    assertEquals(50.0, hold.metric("f_s,max = μ_s N"), 1e-9)
    assertEquals(15.0, hold.metric("Breakaway Margin"), 1e-9)

    val slip = NewtonianDynamicsLabEngine.evaluateStaticFriction(
      FrictionInclineParams(massKg = 10.0, gravityMPerS2 = 10.0, muStatic = 0.5, muKinetic = 0.3, appliedForceN = 60.0),
    ).requireOk()
    assertEquals("SLIPPING (KINETIC)", slip.regimeLabel)
    assertEquals(30.0, slip.metric("Friction |f|"), 1e-9)
    assertEquals(30.0, slip.metric("Net Force"), 1e-9)

    assertTrue(NewtonianDynamicsLabEngine.evaluateStaticFriction(FrictionInclineParams(massKg = 0.0)) is MechanicsResult.Err)
    assertTrue(NewtonianDynamicsLabEngine.evaluateStaticFriction(FrictionInclineParams(muKinetic = -0.1)) is MechanicsResult.Err)
    assertTrue(NewtonianDynamicsLabEngine.evaluateStaticFriction(FrictionInclineParams(appliedForceN = Double.NaN)) is MechanicsResult.Err)
  }

  @Test
  fun m28_kineticFriction_signedDirectionStoppingDistanceAndValidation() {
    // Sliding +x, coasting (F = 0) with v0 = 10 m/s, m = 4 kg, g = 10, mu_k = 0.25 => f_k = 10 N, a = -2.5 m/s², d = 20 m
    val coastPos = NewtonianDynamicsLabEngine.evaluateKineticFriction(
      FrictionInclineParams(massKg = 4.0, gravityMPerS2 = 10.0, muStatic = 0.4, muKinetic = 0.25, appliedForceN = 0.0, initialSpeedMPerS = 10.0),
    ).requireOk()
    assertEquals("DECELERATING", coastPos.regimeLabel)
    assertEquals(-10.0, coastPos.metric("Net F_x"), 1e-9)
    assertEquals(-2.5, coastPos.metric("Accel a_x"), 1e-9)
    assertEquals(20.0, coastPos.metric("Stop Dist v²/2|a|"), 1e-9)

    // Sliding -x (v0 = -10 m/s): friction points +x (+10 N), decelerates to rest in 20 m
    val coastNeg = NewtonianDynamicsLabEngine.evaluateKineticFriction(
      FrictionInclineParams(massKg = 4.0, gravityMPerS2 = 10.0, muStatic = 0.4, muKinetic = 0.25, appliedForceN = 0.0, initialSpeedMPerS = -10.0),
    ).requireOk()
    assertEquals("DECELERATING", coastNeg.regimeLabel)
    assertEquals(10.0, coastNeg.metric("Net F_x"), 1e-9)
    assertEquals(2.5, coastNeg.metric("Accel a_x"), 1e-9)
    assertEquals(20.0, coastNeg.metric("Stop Dist v²/2|a|"), 1e-9)

    // Validation
    assertTrue(NewtonianDynamicsLabEngine.evaluateKineticFriction(FrictionInclineParams(massKg = 0.0)) is MechanicsResult.Err)
    assertTrue(NewtonianDynamicsLabEngine.evaluateKineticFriction(FrictionInclineParams(massKg = Double.NaN)) is MechanicsResult.Err)
    assertTrue(NewtonianDynamicsLabEngine.evaluateKineticFriction(FrictionInclineParams(gravityMPerS2 = -9.8)) is MechanicsResult.Err)
    assertTrue(NewtonianDynamicsLabEngine.evaluateKineticFriction(FrictionInclineParams(muKinetic = -0.2)) is MechanicsResult.Err)
  }

  @Test
  fun m29_rollingFriction_stoppingRatioAndValidation() {
    val res = NewtonianDynamicsLabEngine.evaluateRollingFriction(
      FrictionInclineParams(massKg = 10.0, gravityMPerS2 = 10.0, rollingCoeff = 0.02, muKinetic = 0.4, initialSpeedMPerS = 8.0),
    ).requireOk()
    // F_rr = 2 N (a = 0.2 m/s² => d = 64/0.4 = 160 m); F_k = 40 N (a = 4 m/s² => d = 64/8 = 8 m)
    assertEquals(2.0, res.metric("Rolling F_rr"), 1e-9)
    assertEquals(40.0, res.metric("Sliding f_k"), 1e-9)
    assertEquals(0.05, res.metric("Roll Ratio C_rr/μ_k"), 1e-9)
    assertEquals(160.0, res.metric("Roll Coast Dist"), 1e-9)
    assertEquals(8.0, res.metric("Slide Stop Dist"), 1e-9)

    assertTrue(NewtonianDynamicsLabEngine.evaluateRollingFriction(FrictionInclineParams(massKg = 0.0)) is MechanicsResult.Err)
    assertTrue(NewtonianDynamicsLabEngine.evaluateRollingFriction(FrictionInclineParams(gravityMPerS2 = 0.0)) is MechanicsResult.Err)
    assertTrue(NewtonianDynamicsLabEngine.evaluateRollingFriction(FrictionInclineParams(rollingCoeff = -0.01)) is MechanicsResult.Err)
    assertTrue(NewtonianDynamicsLabEngine.evaluateRollingFriction(FrictionInclineParams(initialSpeedMPerS = -5.0)) is MechanicsResult.Err)
  }

  @Test
  fun m30_inclinedPlane_reposeAngleAndSlidingAccel() {
    val thetaDeg = 30.0
    val m = 4.0
    val g = 10.0
    val muS = 0.4
    val muK = 0.25
    val res = NewtonianDynamicsLabEngine.evaluateInclinedPlane(
      FrictionInclineParams(massKg = m, gravityMPerS2 = g, muStatic = muS, muKinetic = muK, inclineAngleDeg = thetaDeg, appliedForceN = 0.0),
    ).requireOk()
    // tan(30°) ≈ 0.577 > mu_s = 0.4 => slides
    val expectedA = g * (sin(PI / 6.0) - muK * cos(PI / 6.0))
    assertEquals("SLIDING", res.regimeLabel)
    assertEquals(expectedA, res.metric("a_down"), 1e-9)
    assertEquals(atan(muS) * 180.0 / PI, res.metric("Crit. Angle θ_c"), 1e-9)
    val diagram = res.visual as DynamicsVisualPayload.InclinedPlaneDiagram
    assertTrue(diagram.frictionUpN > 0.0)

    assertTrue(NewtonianDynamicsLabEngine.evaluateInclinedPlane(FrictionInclineParams(massKg = Double.NaN)) is MechanicsResult.Err)
    assertTrue(NewtonianDynamicsLabEngine.evaluateInclinedPlane(FrictionInclineParams(muStatic = -0.1)) is MechanicsResult.Err)
  }

  @Test
  fun m31_connectedBodies_positiveAndNegativeAppliedForceFrictionSymmetry() {
    val base = ConnectedPulleyParams(m1Kg = 6.0, m2Kg = 4.0, muStatic = 0.25, muKinetic = 0.2, gravityMPerS2 = 10.0)
    // Total mass M = 10 kg; f_s,max = 25 N; f_k = 20 N
    val pos = NewtonianDynamicsLabEngine.evaluateConnectedBodies(base.copy(appliedForceN = 100.0)).requireOk()
    assertEquals("COUPLED ACCEL", pos.regimeLabel)
    assertEquals(8.0, pos.metric("System Accel a"), 1e-9)
    assertEquals(40.0, pos.metric("Link Force / T"), 1e-9)
    assertEquals(20.0, pos.metric("Total Friction"), 1e-9)

    // Negative applied force (-100 N): kinetic friction must act in +x (+20 N total, +8 N on m2),
    // yielding a = -8 m/s² and signed link force on m2 = m2*a - f2 = 4*(-8) - 8 = -40 N (exact mirror!).
    val neg = NewtonianDynamicsLabEngine.evaluateConnectedBodies(base.copy(appliedForceN = -100.0)).requireOk()
    assertEquals("COUPLED ACCEL", neg.regimeLabel)
    assertEquals(-8.0, neg.metric("System Accel a"), 1e-9)
    assertEquals(-40.0, neg.metric("Link Force / T"), 1e-9)
    assertEquals(20.0, neg.metric("Total Friction"), 1e-9)
    assertEquals(40.0, (neg.visual as DynamicsVisualPayload.PulleyDiagram).tensionN, 1e-9)
    assertNotNull(neg.edgeNote)

    // Static negative hold (-15 N)
    val staticNeg = NewtonianDynamicsLabEngine.evaluateConnectedBodies(base.copy(appliedForceN = -15.0)).requireOk()
    assertEquals("LOCKED STATIC", staticNeg.regimeLabel)
    assertEquals(0.0, staticNeg.metric("System Accel a"), 1e-9)
    assertEquals(-6.0, staticNeg.metric("Link Force / T"), 1e-9)

    // Validation
    assertTrue(NewtonianDynamicsLabEngine.evaluateConnectedBodies(base.copy(m1Kg = Double.NaN)) is MechanicsResult.Err)
    assertTrue(NewtonianDynamicsLabEngine.evaluateConnectedBodies(base.copy(gravityMPerS2 = 0.0)) is MechanicsResult.Err)
    assertTrue(NewtonianDynamicsLabEngine.evaluateConnectedBodies(base.copy(muKinetic = -0.1)) is MechanicsResult.Err)
  }

  @Test
  fun m32_pulleySystem_atwoodAndTablePulleyAnalytics() {
    val balanced = NewtonianDynamicsLabEngine.evaluatePulleySystem(
      ConnectedPulleyParams(m1Kg = 5.0, m2Kg = 5.0, pulleyType = PulleySystemType.ATWOOD, gravityMPerS2 = 10.0),
    ).requireOk()
    assertEquals(0.0, balanced.metric("Accel a"), 1e-9)
    assertEquals(50.0, balanced.metric("Tension T"), 1e-9)
    assertEquals(100.0, balanced.metric("Pulley Load"), 1e-9)

    val atwood = NewtonianDynamicsLabEngine.evaluatePulleySystem(
      ConnectedPulleyParams(m1Kg = 6.0, m2Kg = 4.0, pulleyType = PulleySystemType.ATWOOD, gravityMPerS2 = 10.0),
    ).requireOk()
    assertEquals(2.0, atwood.metric("Accel a"), 1e-9)
    assertEquals(48.0, atwood.metric("Tension T"), 1e-9)

    val table = NewtonianDynamicsLabEngine.evaluatePulleySystem(
      ConnectedPulleyParams(m1Kg = 6.0, m2Kg = 4.0, muStatic = 0.3, muKinetic = 0.2, pulleyType = PulleySystemType.TABLE_PULLEY, gravityMPerS2 = 10.0),
    ).requireOk()
    // Driving = 40 N > f_s,max = 18 N => slides with f_k = 12 N, a = (40-12)/10 = 2.8, T = 4*(10-2.8) = 28.8
    assertEquals(2.8, table.metric("Accel a"), 1e-9)
    assertEquals(28.8, table.metric("Tension T"), 1e-9)
    assertEquals(28.8 * sqrt(2.0), table.metric("Pulley Load"), 1e-9)

    // Invalid friction coefficients propagate error for TABLE_PULLEY
    assertTrue(
      NewtonianDynamicsLabEngine.evaluatePulleySystem(
        ConnectedPulleyParams(pulleyType = PulleySystemType.TABLE_PULLEY, muStatic = 0.2, muKinetic = 0.5),
      ) is MechanicsResult.Err,
    )
    assertTrue(
      NewtonianDynamicsLabEngine.evaluatePulleySystem(
        ConnectedPulleyParams(pulleyType = PulleySystemType.TABLE_PULLEY, muKinetic = -0.1),
      ) is MechanicsResult.Err,
    )
  }

  @Test
  fun m33_centripetalForce_turnBankSkidAndValidation() {
    val grip = NewtonianDynamicsLabEngine.evaluateCentripetalForce(
      FramesForcesParams(massKg = 4.0, radiusM = 10.0, speedMPerS = 5.0, muAvailable = 0.5, gravityMPerS2 = 10.0),
    ).requireOk()
    assertEquals(10.0, grip.metric("Centripetal F_c"), 1e-9)
    assertEquals(0.25, grip.metric("Required μ_min"), 1e-9)
    assertEquals(sqrt(50.0), grip.metric("Max Safe Speed"), 1e-9)
    assertEquals(atan(0.25) * 180.0 / PI, grip.metric("Ideal Bank θ"), 1e-9)
    assertEquals("GRIP MAINTAINED", grip.regimeLabel)

    val skidNegSpeed = NewtonianDynamicsLabEngine.evaluateCentripetalForce(
      FramesForcesParams(massKg = 4.0, radiusM = 10.0, speedMPerS = -10.0, muAvailable = 0.5, gravityMPerS2 = 10.0),
    ).requireOk()
    assertEquals("SKID RISK (v > v_max)", skidNegSpeed.regimeLabel)

    assertTrue(NewtonianDynamicsLabEngine.evaluateCentripetalForce(FramesForcesParams(gravityMPerS2 = 0.0)) is MechanicsResult.Err)
    assertTrue(NewtonianDynamicsLabEngine.evaluateCentripetalForce(FramesForcesParams(muAvailable = -0.2)) is MechanicsResult.Err)
    assertTrue(NewtonianDynamicsLabEngine.evaluateCentripetalForce(FramesForcesParams(radiusM = -5.0)) is MechanicsResult.Err)
  }

  @Test
  fun m34_centrifugalForce_magnitudeAndValidation() {
    val res = NewtonianDynamicsLabEngine.evaluateCentrifugalForce(
      FramesForcesParams(massKg = 3.0, radiusM = 4.0, omegaZRadPerS = 2.0, gravityMPerS2 = 10.0),
    ).requireOk()
    // F_cf = m ω² r = 3 * 4 * 4 = 48 N; v = ωr = 8 m/s; equivG = 16/10 = 1.6 g
    assertEquals(48.0, res.metric("Centrifugal |F_cf|"), 1e-9)
    assertEquals(48.0, res.metric("Inward F_c (real)"), 1e-9)
    assertEquals(8.0, res.metric("Tangential v = ωr"), 1e-9)
    assertEquals(1.6, res.metric("Artificial g (ω²r/g)"), 1e-9)

    assertTrue(NewtonianDynamicsLabEngine.evaluateCentrifugalForce(FramesForcesParams(radiusM = 0.0)) is MechanicsResult.Err)
    assertTrue(NewtonianDynamicsLabEngine.evaluateCentrifugalForce(FramesForcesParams(radiusM = -2.0)) is MechanicsResult.Err)
    assertTrue(NewtonianDynamicsLabEngine.evaluateCentrifugalForce(FramesForcesParams(gravityMPerS2 = 0.0)) is MechanicsResult.Err)
    assertTrue(NewtonianDynamicsLabEngine.evaluateCentrifugalForce(FramesForcesParams(omegaZRadPerS = Double.NaN)) is MechanicsResult.Err)
  }

  @Test
  fun m35_nonInertialFrame_effectiveGravityAndSignedPlumbTilt() {
    val g = MechanicsUnits.DEFAULT_GRAVITY_M_S2
    // Standard horizontal acceleration case: a_x = 3 m/s², a_y = 0, g = 9.80665 m/s²
    val pos = NewtonianDynamicsLabEngine.evaluateNonInertialFrame(
      FramesForcesParams(massKg = 4.0, frameAccelXMPerS2 = 3.0, frameAccelYMPerS2 = 0.0, gravityMPerS2 = g),
    ).requireOk()
    val expectedTiltDeg = atan2(3.0, g) * 180.0 / PI // ≈ 17.0085°
    assertEquals(expectedTiltDeg, pos.metric("Plumb Tilt"), 1e-6)
    assertEquals(hypot(3.0, g), pos.metric("g_eff = |W_eff|/m"), 1e-6)
    assertEquals(-12.0, pos.metric("Pseudo F_x"), 1e-9)
    assertEquals(expectedTiltDeg, (pos.visual as DynamicsVisualPayload.RotatingFrameDiagram).plumbTiltDeg, 1e-6)

    // Opposite horizontal acceleration gives exact opposite sign
    val neg = NewtonianDynamicsLabEngine.evaluateNonInertialFrame(
      FramesForcesParams(massKg = 4.0, frameAccelXMPerS2 = -3.0, frameAccelYMPerS2 = 0.0, gravityMPerS2 = g),
    ).requireOk()
    assertEquals(-expectedTiltDeg, neg.metric("Plumb Tilt"), 1e-6)

    // Reversed effective gravity (a_y < -g) must NOT clamp denominator
    val inverted = NewtonianDynamicsLabEngine.evaluateNonInertialFrame(
      FramesForcesParams(massKg = 2.0, frameAccelXMPerS2 = 3.0, frameAccelYMPerS2 = -15.0, gravityMPerS2 = g),
    ).requireOk()
    assertEquals(atan2(3.0, g - 15.0) * 180.0 / PI, inverted.metric("Plumb Tilt"), 1e-6)
    assertTrue(inverted.metric("Plumb Tilt") > 90.0)
    assertNotNull(inverted.edgeNote)

    // Free-fall frame limit (a_x = 0, a_y = -g)
    val freeFall = NewtonianDynamicsLabEngine.evaluateNonInertialFrame(
      FramesForcesParams(massKg = 2.0, frameAccelXMPerS2 = 0.0, frameAccelYMPerS2 = -g, gravityMPerS2 = g),
    ).requireOk()
    assertEquals(0.0, freeFall.metric("g_eff = |W_eff|/m"), 1e-9)
    assertEquals(0.0, freeFall.metric("Plumb Tilt"), 1e-9)

    // Validation
    assertTrue(NewtonianDynamicsLabEngine.evaluateNonInertialFrame(FramesForcesParams(gravityMPerS2 = 0.0)) is MechanicsResult.Err)
    assertTrue(NewtonianDynamicsLabEngine.evaluateNonInertialFrame(FramesForcesParams(gravityMPerS2 = Double.NaN)) is MechanicsResult.Err)
    assertTrue(NewtonianDynamicsLabEngine.evaluateNonInertialFrame(FramesForcesParams(massKg = -2.0)) is MechanicsResult.Err)
  }

  @Test
  fun m36_pseudoForces_allFourComponentsMatchAnalyticalCrossProducts() {
    val m = 2.0
    val r = Pair(3.0, 1.0)
    val v = Pair(1.5, -2.0)
    val aF = Pair(1.0, 2.0)
    val wz = 2.0
    val az = 0.5
    val res = NewtonianDynamicsLabEngine.evaluatePseudoForces(
      FramesForcesParams(
        massKg = m,
        posXM = r.first,
        posYM = r.second,
        velXMPerS = v.first,
        velYMPerS = v.second,
        frameAccelXMPerS2 = aF.first,
        frameAccelYMPerS2 = aF.second,
        omegaZRadPerS = wz,
        alphaZRadPerS2 = az,
      ),
    ).requireOk()
    assertEquals(m * hypot(aF.first, aF.second), res.metric("Translational"), 1e-9)
    assertEquals(2.0 * m * abs(wz) * hypot(v.first, v.second), res.metric("Coriolis"), 1e-9)
    assertEquals(m * wz * wz * hypot(r.first, r.second), res.metric("Centrifugal"), 1e-9)
    assertEquals(m * abs(az) * hypot(r.first, r.second), res.metric("Euler"), 1e-9)

    val diagram = res.visual as DynamicsVisualPayload.RotatingFrameDiagram
    val totalFx = diagram.arrows.sumOf { it.fx }
    val totalFy = diagram.arrows.sumOf { it.fy }
    assertEquals(hypot(totalFx, totalFy), res.metric("Total |F_pseudo|"), 1e-9)
  }

  @Test
  fun m37_variableForce_impulseMatchesMomentumChangeAcrossAllLaws() {
    // 1. Hooke spring: F = -kx, analytical Δp = -m ω x0 sin(ω T)
    val m = 2.0
    val k = 20.0
    val x0 = 1.5
    val duration = 6.0
    val omega = sqrt(k / m)
    val exactDeltaP = -m * omega * x0 * sin(omega * duration)
    val spring = NewtonianDynamicsLabEngine.evaluateVariableForce(
      VariableForceParams(law = VariableForceLaw.HOOKE_SPRING, massKg = m, forceScale = k, x0M = x0, v0MPerS = 0.0, durationS = duration),
    ).requireOk()
    assertEquals(exactDeltaP, spring.metric("Δp = mΔv"), 1e-4)
    assertEquals(exactDeltaP, spring.metric("Impulse ∫F dt"), 1e-3)
    assertEquals(spring.metric("Δp = mΔv"), spring.metric("Impulse ∫F dt"), 1e-3)
    assertTrue(spring.metric("Energy Drift") < 1e-5)

    // 2. Damped pulse: analytical integral of F0 * exp(-t/tau) * sin(w*t) dt from 0 to T
    val f0 = 15.0
    val tau = 2.0
    val freq = 0.5
    val w = 2.0 * PI * freq
    val invTau = 1.0 / tau
    val antideriv = { t: Double -> f0 * exp(-t * invTau) * (-invTau * sin(w * t) - w * cos(w * t)) / (invTau * invTau + w * w) }
    val exactPulseImpulse = antideriv(4.0) - antideriv(0.0)
    val pulse = NewtonianDynamicsLabEngine.evaluateVariableForce(
      VariableForceParams(law = VariableForceLaw.DAMPED_PULSE, massKg = 3.0, forceScale = f0, decayTauS = tau, pulseFreqHz = freq, durationS = 4.0),
    ).requireOk()
    assertEquals(exactPulseImpulse, pulse.metric("Impulse ∫F dt"), 1e-5)
    assertEquals(exactPulseImpulse, pulse.metric("Δp = mΔv"), 1e-4)

    // 3. Repulsive inverse-square force stays in conservative region (r.x >= 1.5 > -0.15)
    val invSq = NewtonianDynamicsLabEngine.evaluateVariableForce(
      VariableForceParams(law = VariableForceLaw.INVERSE_SQUARE, massKg = 2.0, forceScale = 12.0, x0M = 1.5, v0MPerS = 0.0, durationS = 3.0),
    ).requireOk()
    assertEquals(invSq.metric("Δp = mΔv"), invSq.metric("Impulse ∫F dt"), 1e-3)
    assertTrue(invSq.metric("Energy Drift") < 1e-5)

    // Invalid inputs
    assertTrue(NewtonianDynamicsLabEngine.evaluateVariableForce(VariableForceParams(massKg = 0.0)) is MechanicsResult.Err)
    assertTrue(NewtonianDynamicsLabEngine.evaluateVariableForce(VariableForceParams(durationS = -1.0)) is MechanicsResult.Err)
    assertTrue(NewtonianDynamicsLabEngine.evaluateVariableForce(VariableForceParams(law = VariableForceLaw.DAMPED_PULSE, decayTauS = 0.0)) is MechanicsResult.Err)
  }

  @Test
  fun m38_dragForces_scalingCrossoverAndValidation() {
    val res = NewtonianDynamicsLabEngine.evaluateDragForces(
      DragResistanceParams(massKg = 2.0, linearCoeffNsPerM = 1.2, quadraticCoeffKgPerM = 0.08, speedMPerS = 15.0, gravityMPerS2 = 10.0),
    ).requireOk()
    // Crossover v* = 1.2 / 0.08 = 15.0 m/s -> linear and quadratic drag equal exactly 18 N
    assertEquals(15.0, res.metric("Crossover b/k"), 1e-9)
    assertEquals(18.0, res.metric("Linear F = bv"), 1e-9)
    assertEquals(18.0, res.metric("Quad F = kv²"), 1e-9)
    assertEquals(270.0, res.metric("Drag Power kv³"), 1e-9)

    assertTrue(NewtonianDynamicsLabEngine.evaluateDragForces(DragResistanceParams(speedMPerS = -1.0)) is MechanicsResult.Err)
    assertTrue(NewtonianDynamicsLabEngine.evaluateDragForces(DragResistanceParams(gravityMPerS2 = 0.0)) is MechanicsResult.Err)
    assertTrue(NewtonianDynamicsLabEngine.evaluateDragForces(DragResistanceParams(linearCoeffNsPerM = Double.NaN)) is MechanicsResult.Err)
  }

  @Test
  fun m39_terminalVelocity_limitsTimesAndSafeErrorPropagation() {
    val res = NewtonianDynamicsLabEngine.evaluateTerminalVelocity(
      DragResistanceParams(massKg = 2.0, linearCoeffNsPerM = 1.0, quadraticCoeffKgPerM = 0.08, gravityMPerS2 = 10.0, durationS = 8.0),
    ).requireOk()
    assertEquals(20.0, res.metric("v_t (linear)"), 1e-9)
    assertEquals(sqrt(250.0), res.metric("v_t (quad)"), 1e-9)
    assertEquals(2.0 * ln(10.0), res.metric("t₉₀% (lin)"), 1e-9)

    // Invalid inputs return Err instead of throwing ClassCastException
    assertTrue(NewtonianDynamicsLabEngine.evaluateTerminalVelocity(DragResistanceParams(durationS = 0.0)) is MechanicsResult.Err)
    assertTrue(NewtonianDynamicsLabEngine.evaluateTerminalVelocity(DragResistanceParams(durationS = -5.0)) is MechanicsResult.Err)
    assertTrue(NewtonianDynamicsLabEngine.evaluateTerminalVelocity(DragResistanceParams(tProbeS = -1.0)) is MechanicsResult.Err)
    assertTrue(NewtonianDynamicsLabEngine.evaluateTerminalVelocity(DragResistanceParams(massKg = -2.0)) is MechanicsResult.Err)
  }

  @Test
  fun m40_motionUnderResistance_linearQuadraticAndCombinedDrag() {
    val m = 2.0
    val g = 10.0
    val b = 1.2
    val k = 0.08
    val tProbe = 3.0

    val lin = NewtonianDynamicsLabEngine.evaluateMotionUnderResistance(
      DragResistanceParams(law = DragLawMode.LINEAR, massKg = m, linearCoeffNsPerM = b, quadraticCoeffKgPerM = 0.0, gravityMPerS2 = g, durationS = 6.0, tProbeS = tProbe),
    ).requireOk()
    assertEquals(SolutionOrigin.EXACT_ANALYTICAL, lin.origin)
    val expectedLinVt = m * g / b
    val tau = m / b
    val expectedLinY = expectedLinVt * (tProbe - tau * (1.0 - exp(-tProbe / tau)))
    assertEquals(expectedLinVt, lin.metric("Terminal v_t"), 1e-9)
    assertEquals(expectedLinY, lin.metric("Drop y(t)"), 1e-6)
    assertTrue(lin.metric("Drag Lag Δy") > 0.0)

    val quad = NewtonianDynamicsLabEngine.evaluateMotionUnderResistance(
      DragResistanceParams(law = DragLawMode.QUADRATIC, massKg = m, linearCoeffNsPerM = 0.0, quadraticCoeffKgPerM = k, gravityMPerS2 = g, durationS = 6.0, tProbeS = tProbe),
    ).requireOk()
    assertEquals(SolutionOrigin.EXACT_ANALYTICAL, quad.origin)
    val expectedQuadVt = sqrt(m * g / k)
    assertEquals(expectedQuadVt, quad.metric("Terminal v_t"), 1e-9)

    // Combined drag mode MUST include BOTH linear (bv) and quadratic (k|v|v) contributions
    val both = NewtonianDynamicsLabEngine.evaluateMotionUnderResistance(
      DragResistanceParams(law = DragLawMode.BOTH, massKg = m, linearCoeffNsPerM = b, quadraticCoeffKgPerM = k, gravityMPerS2 = g, durationS = 6.0, tProbeS = tProbe),
    ).requireOk()
    assertEquals(SolutionOrigin.NUMERICAL_APPROXIMATION, both.origin)
    val expectedCombinedVt = (2.0 * m * g) / (b + sqrt(b * b + 4.0 * k * m * g))
    assertEquals(expectedCombinedVt, both.metric("Terminal v_t"), 1e-9)
    // Verify k*vt^2 + b*vt == m*g
    assertEquals(m * g, k * expectedCombinedVt * expectedCombinedVt + b * expectedCombinedVt, 1e-9)
    // Combined drag falls strictly slower & shorter than BOTH pure linear and pure quadratic drag!
    assertTrue(both.metric("Terminal v_t") < lin.metric("Terminal v_t"))
    assertTrue(both.metric("Terminal v_t") < quad.metric("Terminal v_t"))
    assertTrue(both.metric("Drop y(t)") < lin.metric("Drop y(t)"))
    assertTrue(both.metric("Drop y(t)") < quad.metric("Drop y(t)"))
    assertFalse(abs(both.metric("Drop y(t)") - quad.metric("Drop y(t)")) < 1.0)
    // Verify probe acceleration satisfies a = g - (bv + kv²)/m
    val vBoth = both.metric("Speed v(t)")
    assertEquals(g - (b * vBoth + k * vBoth * vBoth) / m, both.metric("Accel a(t)"), 1e-9)
    assertTrue(both.metric("Drop y(t)") < both.metric("Vacuum y_vac(t)"))

    // Validation & safe error propagation (no ClassCastException)
    assertTrue(NewtonianDynamicsLabEngine.evaluateMotionUnderResistance(DragResistanceParams(law = DragLawMode.BOTH, linearCoeffNsPerM = 0.0)) is MechanicsResult.Err)
    assertTrue(NewtonianDynamicsLabEngine.evaluateMotionUnderResistance(DragResistanceParams(law = DragLawMode.BOTH, quadraticCoeffKgPerM = 0.0)) is MechanicsResult.Err)
    assertTrue(NewtonianDynamicsLabEngine.evaluateMotionUnderResistance(DragResistanceParams(massKg = Double.NaN)) is MechanicsResult.Err)
    assertTrue(NewtonianDynamicsLabEngine.evaluateMotionUnderResistance(DragResistanceParams(gravityMPerS2 = -9.8)) is MechanicsResult.Err)
    assertTrue(NewtonianDynamicsLabEngine.evaluateMotionUnderResistance(DragResistanceParams(durationS = 0.0)) is MechanicsResult.Err)
    assertTrue(NewtonianDynamicsLabEngine.evaluateMotionUnderResistance(DragResistanceParams(v0DownMPerS = Double.NaN)) is MechanicsResult.Err)
  }
}
