package com.example.physics.foundations

import com.example.physics.math.DenseMatrix
import com.example.physics.math.LinearAlgebraResult
import com.example.physics.math.Vec3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RelativityTensorEngineTest {

  private fun assertThrowsIae(block: () -> Unit) {
    try {
      block()
      throw AssertionError("Expected IllegalArgumentException but none was thrown")
    } catch (_: IllegalArgumentException) {
      // Expected
    }
  }

  private fun assertVec3Close(expected: Vec3, actual: Vec3, tol: Double, msg: String = "") {
    assertEquals("$msg x", expected.x, actual.x, tol)
    assertEquals("$msg y", expected.y, actual.y, tol)
    assertEquals("$msg z", expected.z, actual.z, tol)
  }

  private fun assertRelClose(expected: Double, actual: Double, relTol: Double, msg: String = "") {
    val tol = maxOf(relTol * abs(expected), 1e-12)
    assertEquals(msg, expected, actual, tol)
  }

  @Test
  fun minkowskiMetricAndFourVectors_classifyIntervalsAndPreserveNorms() {
    val etaPlus = RelativityTensorEngine.minkowskiMetric(MetricSignature.TIMELIKE_PLUS)
    val etaMinus = RelativityTensorEngine.minkowskiMetric(MetricSignature.SPACELIKE_PLUS)
    assertEquals(1.0, etaPlus[0, 0], 0.0)
    assertEquals(-1.0, etaPlus[1, 1], 0.0)
    assertEquals(-1.0, etaMinus[0, 0], 0.0)
    assertEquals(1.0, etaMinus[1, 1], 0.0)

    val timelike = FourVector(5.0, 3.0, 0.0, 0.0)
    assertEquals(16.0, timelike.intervalSquared(), 1e-14)
    assertEquals(IntervalClassification.TIMELIKE, timelike.classify())

    val lightlike = FourVector(5.0, 3.0, 4.0, 0.0)
    assertEquals(0.0, lightlike.intervalSquared(), 1e-14)
    assertEquals(IntervalClassification.LIGHTLIKE, lightlike.classify())

    val spacelike = FourVector(1.0, 3.0, 4.0, 0.0)
    assertEquals(-24.0, spacelike.intervalSquared(), 1e-14)
    assertEquals(IntervalClassification.SPACELIKE, spacelike.classify())
  }

  @Test
  fun lorentzBoost_roundTripsPreservesMetricAndMatchesTimeDilation() {
    val boost = LorentzBoost.fromBeta(Vec3(0.6, -0.3, 0.2))
    assertTrue(boost.preservesMetric(1e-12))

    val event = FourVector(10.0, -2.5, 4.0, 1.5)
    val primed = boost.apply(event)
    assertRelClose(event.intervalSquared(), primed.intervalSquared(), 1e-12, "invariant interval")

    val roundTrip = boost.inverse().apply(primed)
    assertEquals(event.x0, roundTrip.x0, 1e-12)
    assertEquals(event.x1, roundTrip.x1, 1e-12)
    assertEquals(event.x2, roundTrip.x2, 1e-12)
    assertEquals(event.x3, roundTrip.x3, 1e-12)

    // Collinear time dilation: rest clock at origin Δx = 0, Δt = 1 s, β = 0.8 => γ = 5/3
    val xBoost = LorentzBoost.fromBeta(Vec3(0.8, 0.0, 0.0))
    val clockEvent = FourVector.fromPosition(1.0, Vec3.ZERO)
    val clockPrimed = xBoost.apply(clockEvent)
    assertRelClose((5.0 / 3.0) * PhysicalConstants.SPEED_OF_LIGHT_C, clockPrimed.x0, 1e-12)

    // Non-collinear boost composition still preserves Minkowski metric (includes Wigner rotation)
    val boost2 = LorentzBoost.fromBeta(Vec3(0.0, 0.7, 0.1))
    val composed = boost.compose(boost2)
    assertTrue(RelativityTensorEngine.isLorentzMatrix(composed, 1e-11))

    // Relativistic velocity addition matches rapidity addition along +x
    val b1 = LorentzBoost.fromRapidity(0.7, Vec3.UNIT_X)
    val b2 = LorentzBoost.fromRapidity(0.5, Vec3.UNIT_X)
    val combined = RelativityTensorEngine.addVelocities(b1.velocityMPerS, b2.inverse())
    val expected = LorentzBoost.fromRapidity(1.2, Vec3.UNIT_X).velocityMPerS
    assertVec3Close(expected, combined, 1e-3, "rapidity addition")

    assertThrowsIae { LorentzBoost.fromBeta(Vec3(1.0, 0.0, 0.0)) }
    assertThrowsIae { LorentzBoost.fromBeta(Vec3(0.8, 0.8, 0.0)) }
  }

  @Test
  fun fourMomentum_preservesMassShellAndHandlesPhotonsAndLowSpeed() {
    val c = PhysicalConstants.SPEED_OF_LIGHT_C
    val m = PhysicalConstants.ELECTRON_MASS_KG
    val v = Vec3(0.5 * c, 0.4 * c, -0.3 * c)
    val p = FourMomentum.fromMassAndVelocity(m, v)
    assertRelClose(m, FourMomentum.invariantMassKg(p), 1e-12, "rest mass")
    assertVec3Close(v, FourMomentum.velocity3MPerS(p), 1e-4, "velocity round-trip")

    val pBoosted = LorentzBoost.fromBeta(Vec3(-0.3, 0.5, 0.1)).apply(p)
    assertRelClose(m, FourMomentum.invariantMassKg(pBoosted), 1e-12, "boosted invariant mass")

    // Photon Doppler shift check: heading +x, observer moving +x at β = 0.6 => sqrt((1-β)/(1+β)) = 0.5
    val photon = FourMomentum.photon(2.0e-19, Vec3.UNIT_X)
    assertEquals(0.0, FourMomentum.invariantMassKg(photon), 1e-30)
    val dopplerBoost = LorentzBoost.fromBeta(Vec3(0.6, 0.0, 0.0))
    val photonPrimed = dopplerBoost.apply(photon)
    assertRelClose(1.0e-19, FourMomentum.totalEnergyJ(photonPrimed), 1e-12, "Doppler redshift")

    // Low-velocity kinetic energy matches 0.5 m v^2 without cancellation
    val slowV = Vec3(10.0, 0.0, 0.0)
    val slowP = FourMomentum.fromMassAndVelocity(1.0, slowV)
    assertRelClose(50.0, FourMomentum.kineticEnergyJ(slowP), 1e-7, "classical KE limit")
  }

  @Test
  fun emFieldTensor_preservesInvariantsAndMatchesLorentzTransformAndForce() {
    val c = PhysicalConstants.SPEED_OF_LIGHT_C
    val e = Vec3(1.2e5, -3.4e4, 5.6e4)
    val b = Vec3(-0.4, 0.85, 0.15)
    val tensor = EmFieldTensor.fromFields(e, b)

    assertVec3Close(e, tensor.electricFieldVPerM(), 1e-9, "E round-trip")
    assertVec3Close(b, tensor.magneticFieldTesla(), 1e-12, "B round-trip")
    assertRelClose(
      2.0 * tensor.invariantB2MinusE2OverC2(),
      tensor.invariantContractFF(),
      1e-12,
      "F_uv F^uv = 2(B^2 - E^2/c^2)",
    )

    val boost = LorentzBoost.fromBeta(Vec3(0.5, -0.4, 0.3))
    val boosted = tensor.boost(boost)
    assertRelClose(tensor.invariantB2MinusE2OverC2(), boosted.invariantB2MinusE2OverC2(), 1e-11, "I1 invariant")
    assertRelClose(tensor.invariantEDotB(), boosted.invariantEDotB(), 1e-11, "I2 invariant")

    // Special case: pure E_y = c boosted along +x gives B'_z = -γ β (E_y / c) = -γ β
    val pureE = EmFieldTensor.fromFields(Vec3(0.0, c, 0.0), Vec3.ZERO)
    val bx = LorentzBoost.fromBeta(Vec3(0.6, 0.0, 0.0)) // gamma = 1.25
    val pureEBoosted = pureE.boost(bx)
    assertRelClose(-1.25 * 0.6 * 1.0, pureEBoosted.magneticFieldTesla().z, 1e-12, "B'_z from boost")
    assertRelClose(1.25 * c, pureEBoosted.electricFieldVPerM().y, 1e-11, "E'_y from boost")

    // Covariant Lorentz four-force matches γ q (E + v × B) and γ q (E · v) / c
    val q = PhysicalConstants.ELEMENTARY_CHARGE_E
    val v = Vec3(0.2 * c, -0.3 * c, 0.1 * c)
    val g = LorentzBoost.fromVelocity(v).gamma
    val u = FourVector(g * c, g * v.x, g * v.y, g * v.z)
    val kForce = tensor.lorentzFourForce(q, u)
    val f3 = (e + v.cross(b)) * (g * q)
    assertRelClose(g * q * e.dot(v) / c, kForce.x0, 1e-11, "K^0 power component")
    assertRelClose(f3.x, kForce.x1, 1e-11, "K^1 force")
    assertRelClose(f3.y, kForce.x2, 1e-11, "K^2 force")
    assertRelClose(f3.z, kForce.x3, 1e-11, "K^3 force")
  }

  @Test
  fun inertiaTensor_satisfiesSteinerRotationInvariantsAndDiagonalization() {
    // Thin rod of mass 3, length 2 about center -> I_xx = I_yy = 1, I_zz = 0
    val rod = InertiaTensor.thinRod(massKg = 3.0, lengthM = 2.0)
    assertRelClose(1.0, rod.matrix[0, 0], 1e-14)
    assertRelClose(0.0, rod.matrix[2, 2], 1e-14)

    // Parallel axis shift to one end (d = (0, 0, 1)) -> I_xx = I_yy = 1 + 3*1 = 4 = ML^2/3
    val rodAtEnd = rod.parallelAxisShift(totalMassKg = 3.0, offsetFromComM = Vec3(0.0, 0.0, 1.0))
    assertRelClose(4.0, rodAtEnd.matrix[0, 0], 1e-14)
    assertRelClose(4.0, rodAtEnd.matrix[1, 1], 1e-14)
    assertRelClose(0.0, rodAtEnd.matrix[2, 2], 1e-14)

    // Point-mass asymmetric body
    val body = InertiaTensor.fromPointMasses(
      listOf(
        1.5 to Vec3(1.0, 2.0, -0.5),
        2.0 to Vec3(-0.5, 1.0, 1.5),
        1.0 to Vec3(0.0, -1.5, 1.0),
      ),
    )
    val qRot = Quaternion.fromEulerAngles(0.7, -0.4, 1.1, EulerOrder.ZYX)
    val rotated = body.rotate(qRot)
    assertRelClose(body.trace(), rotated.trace(), 1e-12, "trace invariant")
    assertRelClose(body.determinant(), rotated.determinant(), 1e-11, "det invariant")

    val omega = Vec3(2.0, -1.0, 3.0)
    val omegaRot = qRot.rotate(omega)
    assertRelClose(body.rotationalKineticEnergyJ(omega), rotated.rotationalKineticEnergyJ(omegaRot), 1e-12)
    assertVec3Close(qRot.rotate(body.angularMomentum(omega)), rotated.angularMomentum(omegaRot), 1e-11)

    // Principal axes diagonalize the tensor with right-handed det = +1
    val principal = body.principalMomentsAndAxes()
    val r = principal.principalAxes
    assertRelClose(1.0, RelativityTensorEngine.det3x3(r), 1e-12, "det(R)=+1")
    val diag = (r.transpose().multiply(body.matrix) as LinearAlgebraResult.Ok).value
      .let { (it.multiply(r) as LinearAlgebraResult.Ok).value }
    assertRelClose(principal.momentsKgM2.x, diag[0, 0], 1e-12)
    assertRelClose(principal.momentsKgM2.y, diag[1, 1], 1e-12)
    assertRelClose(principal.momentsKgM2.z, diag[2, 2], 1e-12)
    assertEquals(0.0, diag[0, 1], 1e-12)
    assertEquals(0.0, diag[0, 2], 1e-12)
    assertEquals(0.0, diag[1, 2], 1e-12)
  }

  @Test
  fun quaternionAndEulerConversions_areConsistentIncludingPiAndGimbalLock() {
    val i = Quaternion(0.0, 1.0, 0.0, 0.0)
    val j = Quaternion(0.0, 0.0, 1.0, 0.0)
    val k = Quaternion(0.0, 0.0, 0.0, 1.0)
    assertEquals(Quaternion(-1.0, 0.0, 0.0, 0.0), i * i)
    assertEquals(Quaternion(-1.0, 0.0, 0.0, 0.0), j * j)
    assertEquals(Quaternion(-1.0, 0.0, 0.0, 0.0), k * k)
    assertEquals(Quaternion(-1.0, 0.0, 0.0, 0.0), i * j * k)

    // 180-degree rotations around multiple axes (tests Shepperd's method branches)
    for (axis in listOf(Vec3.UNIT_X, Vec3.UNIT_Y, Vec3.UNIT_Z, Vec3(1.0, 1.0, 1.0))) {
      val q = Quaternion.fromAxisAngle(axis, PI)
      val r = q.toRotationMatrix()
      val recovered = Quaternion.fromRotationMatrix(r)
      assertRelClose(1.0, abs(q.dot(recovered)), 1e-12, "Shepperd pi recovery for $axis")
    }

    // Quaternion rotation agrees with matrix rotation
    val q = Quaternion.fromAxisAngle(Vec3(1.0, -2.0, 3.0), 1.23)
    val v = Vec3(0.5, -1.2, 2.7)
    val mat = q.toRotationMatrix()
    val vMat = (mat.multiplyVector(doubleArrayOf(v.x, v.y, v.z)) as LinearAlgebraResult.Ok).value
    assertVec3Close(Vec3(vMat[0], vMat[1], vMat[2]), q.rotate(v), 1e-12)

    // SLERP midpoint of 0 and 90° around Z is 45° around Z
    val qMid = Quaternion.IDENTITY.slerp(Quaternion.fromAxisAngle(Vec3.UNIT_Z, PI * 0.5), 0.5)
    assertRelClose(1.0, abs(qMid.dot(Quaternion.fromAxisAngle(Vec3.UNIT_Z, PI * 0.25))), 1e-12)

    // Euler round-trips for all three conventions (comparing resulting SO(3) rotation)
    for (order in EulerOrder.values()) {
      val qOrig = Quaternion.fromEulerAngles(0.5, 0.8, -0.3, order)
      val euler = qOrig.toEulerAngles(order)
      val qRec = Quaternion.fromEulerAngles(euler.alphaRad, euler.betaRad, euler.gammaRad, order)
      assertRelClose(1.0, abs(qOrig.dot(qRec)), 1e-12, "Euler round-trip $order")
    }

    // Gimbal lock case (pitch = +π/2 in ZYX) still reconstructs exact rotation
    val qLock = Quaternion.fromEulerAngles(0.4, PI * 0.5, -0.2, EulerOrder.ZYX)
    val eLock = qLock.toEulerAngles(EulerOrder.ZYX)
    val qLockRec = Quaternion.fromEulerAngles(eLock.alphaRad, eLock.betaRad, eLock.gammaRad, EulerOrder.ZYX)
    assertRelClose(1.0, abs(qLock.dot(qLockRec)), 1e-12, "Gimbal lock ZYX")

    assertThrowsIae { Quaternion.fromAxisAngle(Vec3.ZERO, 1.0) }
    assertThrowsIae { Quaternion(0.0, 0.0, 0.0, 0.0).normalized() }
  }
}
