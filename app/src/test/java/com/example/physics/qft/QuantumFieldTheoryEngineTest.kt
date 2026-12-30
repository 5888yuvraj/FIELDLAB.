package com.example.physics.qft

import com.example.physics.foundations.FourVector
import com.example.physics.foundations.PhysicalConstants
import com.example.physics.math.Complex
import com.example.physics.math.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sqrt

class QuantumFieldTheoryEngineTest {

  @Test
  fun naturalUnitConversionsAreConsistent() {
    assertEquals(197.32698, QuantumFieldTheoryEngine.HBAR_C_MEV_FM, 1e-4)
    val meGeV = QuantumFieldTheoryEngine.massKgToGeV(PhysicalConstants.ELECTRON_MASS_KG).getOrThrow()
    assertEquals(0.00051099895, meGeV, 1e-9)
    val backKg = QuantumFieldTheoryEngine.gevToMassKg(meGeV).getOrThrow()
    assertEquals(PhysicalConstants.ELECTRON_MASS_KG, backKg, 1e-42)

    val lenM = 1.0e-15 // 1 fm
    val lenInvGeV = QuantumFieldTheoryEngine.lengthMeterToInvGeV(lenM).getOrThrow()
    assertEquals(1.0 / 0.19732698, lenInvGeV, 1e-5)
    assertEquals(lenM, QuantumFieldTheoryEngine.invGeVToLengthMeter(lenInvGeV).getOrThrow(), 1e-29)
  }

  @Test
  fun classicalScalarFieldEulerLagrangeStressEnergyAndNoetherHold() {
    val m = 1.5
    val kVec = Vec3(2.0, -0.5, 1.0)
    val omega = hypot(m, kVec.magnitude())
    val dPhi = FourVector(omega * 0.7, -kVec.x * 0.7, -kVec.y * 0.7, -kVec.z * 0.7)
    val diag = QuantumFieldTheoryEngine.realScalarFieldDiagnostics(m, phi = 0.8, partialLowerDPhi = dPhi, lambdaQuartic = 0.3).getOrThrow()
    assertEquals(dPhi.x0, diag.canonicalMomentumPi, 1e-12)
    assertEquals(diag.hamiltonianDensity, diag.stressEnergyTensor[0][0], 1e-12)
    assertTrue(diag.hamiltonianDensity >= 0.0)
    val t = diag.copyStressEnergy()
    for (mu in 0..3) {
      for (nu in 0..3) {
        assertEquals(t[mu][nu], t[nu][mu], 1e-12)
      }
    }

    // On-shell vs off-shell Euler–Lagrange check
    val x = FourVector(0.4, 0.2, -0.1, 0.3)
    val onShell = QuantumFieldTheoryEngine.checkRealScalarPlaneWaveEulerLagrange(m, omega, kVec, 2.0, x).getOrThrow()
    assertTrue(onShell.isOnShell)
    assertTrue(onShell.eulerLagrangeResidual < 1e-12)
    assertTrue(onShell.stressEnergyDivergenceNorm < 1e-12)

    val offShell = QuantumFieldTheoryEngine.checkRealScalarPlaneWaveEulerLagrange(m, omega * 1.4, kVec, 2.0, x).getOrThrow()
    assertFalse(offShell.isOnShell)
    assertTrue(offShell.eulerLagrangeResidual > 0.1)

    // Complex scalar global U(1) Noether current conservation
    val noether = QuantumFieldTheoryEngine.complexScalarNoetherCurrent(m, omega, kVec, Complex(1.5, -0.5)).getOrThrow()
    assertTrue(noether.isConserved)
    assertEquals(2.0 * 2.5 * omega, noether.noetherCurrent.x0, 1e-12)
    assertEquals(0.0, noether.lagrangianDensity, 1e-12)
  }

  @Test
  fun bosonicAndFermionicFockSpaceAlgebrasHold() {
    val bosAlg = QuantumFieldTheoryEngine.verifyBosonicCommutation(dimension = 10).getOrThrow()
    assertTrue(bosAlg.isValid)
    assertTrue(bosAlg.maxInteriorError < 1e-12)
    assertEquals(10.0, bosAlg.truncationBoundaryError, 1e-12) // -[a,a†]_{9,9} = 9 -> | -9 - 1 | = 10

    var bState = QuantumFieldTheoryEngine.bosonicFockState(intArrayOf(1, 0)).getOrThrow()
    bState = QuantumFieldTheoryEngine.createBoson(bState, 0).getOrThrow()
    assertEquals(2, bState.occupationOf(0))
    assertEquals(sqrt(2.0), bState.coefficient.re, 1e-12)
    val eNorm = QuantumFieldTheoryEngine.bosonicNormalOrderedEnergy(bState, doubleArrayOf(3.0, 5.0)).getOrThrow()
    assertEquals(6.0, eNorm, 1e-12)
    bState = QuantumFieldTheoryEngine.annihilateBoson(bState, 1).getOrThrow()
    assertEquals(0.0, bState.normSquared(), 1e-12)

    val ferAlg = QuantumFieldTheoryEngine.verifyFermionicCar(numModes = 4).getOrThrow()
    assertTrue(ferAlg.isValid)
    assertTrue(ferAlg.maxInteriorError < 1e-12)
    assertEquals(0.0, ferAlg.truncationBoundaryError, 1e-12)

    // Fermionic antisymmetry: c†_0 c†_1 |00⟩ = - c†_1 c†_0 |00⟩ and Pauli exclusion
    val vac = QuantumFieldTheoryEngine.fermionicFockState(intArrayOf(0, 0)).getOrThrow()
    val s01 = QuantumFieldTheoryEngine.createFermion(QuantumFieldTheoryEngine.createFermion(vac, 1).getOrThrow(), 0).getOrThrow()
    val s10 = QuantumFieldTheoryEngine.createFermion(QuantumFieldTheoryEngine.createFermion(vac, 0).getOrThrow(), 1).getOrThrow()
    assertEquals(1.0, s01.coefficient.re, 1e-12)
    assertEquals(-1.0, s10.coefficient.re, 1e-12)
    val pauli = QuantumFieldTheoryEngine.createFermion(s01, 0).getOrThrow()
    assertEquals(0.0, pauli.normSquared(), 1e-12)
  }

  @Test
  fun freeScalarPropagatorsAndGreenFunctionBenchmarksHold() {
    val p = FourVector(2.0, 0.5, 0.0, 0.0)
    val m = 1.0
    val df = QuantumFieldTheoryEngine.scalarFeynmanPropagator(p, m, epsilonGeV2 = 1e-6).getOrThrow()
    val expectedDenom = (p.intervalSquared() - m * m)
    assertEquals(1.0 / expectedDenom, df.value.im, 1e-6)

    // Retarded and advanced propagators are complex conjugates for real p
    val dR = QuantumFieldTheoryEngine.scalarRetardedAdvancedPropagator(p, m, retarded = true, epsilonGeV = 1e-4).getOrThrow()
    val dA = QuantumFieldTheoryEngine.scalarRetardedAdvancedPropagator(p, m, retarded = false, epsilonGeV = 1e-4).getOrThrow()
    assertTrue((dR.value - dA.value.conj()).abs() < 1e-12)

    // 3D static Yukawa Green function: (-∇² + m²) G_3D(r) = 0 for r > 0 and massless Coulomb limit
    val r = 0.8
    val h = 1e-4
    val gC = QuantumFieldTheoryEngine.scalarYukawaGreen3D(m, r).getOrThrow().value.re
    val gP = QuantumFieldTheoryEngine.scalarYukawaGreen3D(m, r + h).getOrThrow().value.re
    val gM = QuantumFieldTheoryEngine.scalarYukawaGreen3D(m, r - h).getOrThrow().value.re
    val laplacian = ((gP - 2.0 * gC + gM) / (h * h)) + (2.0 / r) * ((gP - gM) / (2.0 * h))
    assertEquals(0.0, -laplacian + m * m * gC, 1e-6)
    val coulomb = QuantumFieldTheoryEngine.scalarYukawaGreen3D(0.0, r).getOrThrow().value.re
    assertEquals(1.0 / (4.0 * PI * r), coulomb, 1e-12)

    // 4D Euclidean propagator m K1(mr)/(4π²r) approaches 1/(4π²r²) as mr -> 0+
    val smallM = 1e-4
    val gE = QuantumFieldTheoryEngine.scalarEuclideanPropagator4D(smallM, 1.0).getOrThrow().value.re
    val gEMassless = QuantumFieldTheoryEngine.scalarEuclideanPropagator4D(0.0, 1.0).getOrThrow().value.re
    assertEquals(gEMassless, gE, 1e-4)
  }

  @Test
  fun treeLevelPhi4DimensionalAnalysisAndU1GaugeCovarianceHold() {
    val scat = QuantumFieldTheoryEngine.phi4TreeLevelScattering(couplingLambda = 0.2, mandelstamSGeV2 = 100.0).getOrThrow()
    assertEquals(-0.2, scat.invariantAmplitudeM.re, 1e-12)
    assertEquals(0.04 / (32.0 * PI * 100.0), scat.totalCrossSectionInvGeV2, 1e-12)

    // Dimensional power counting in d=4
    val phi4 = QuantumFieldTheoryEngine.operatorMassDimension(4, numScalars = 4, numFermions = 0, numGaugeFields = 0).getOrThrow()
    assertEquals(0.0, phi4.couplingMassDimension, 1e-12)
    val fourFermi = QuantumFieldTheoryEngine.operatorMassDimension(4, numScalars = 0, numFermions = 4, numGaugeFields = 0).getOrThrow()
    assertEquals(-2.0, fourFermi.couplingMassDimension, 1e-12)
    val phi3 = QuantumFieldTheoryEngine.operatorMassDimension(4, numScalars = 3, numFermions = 0, numGaugeFields = 0).getOrThrow()
    assertEquals(1.0, phi3.couplingMassDimension, 1e-12)

    // Introductory 1-loop beta benchmarks
    val bQed = QuantumFieldTheoryEngine.qedOneLoopBetaBenchmark(0.3).getOrThrow()
    assertEquals(0.027 / (12.0 * PI * PI), bQed, 1e-12)
    val bPhi4 = QuantumFieldTheoryEngine.phi4OneLoopBetaBenchmark(0.2).getOrThrow()
    assertEquals(0.12 / (16.0 * PI * PI), bPhi4, 1e-12)

    // Local abelian U(1) gauge covariance check
    val gauge = QuantumFieldTheoryEngine.verifyAbelianU1GaugeCovariance(
      chargeQ = 1.0,
      phi = Complex(0.8, -0.3),
      partialPhi = arrayOf(Complex(0.2, 0.1), Complex(-0.4, 0.3), Complex(0.0, -0.2), Complex(0.5, 0.0)),
      gaugePotentialA = FourVector(0.3, -0.1, 0.2, 0.4),
      gaugePhaseAlpha = 1.1,
      partialAlpha = FourVector(0.5, -0.2, 0.3, -0.1),
    ).getOrThrow()
    assertTrue(gauge.isGaugeCovariant)
    assertTrue(gauge.covarianceErrorNorm < 1e-12)
    assertTrue(gauge.lagrangianInvarianceError < 1e-12)
  }

  @Test
  fun modeSpaceMatrixAndDomainLimitsRejectInvalidRequests() {
    assertTrue(QuantumFieldTheoryEngine.bosonicAnnihilationMatrix(QuantumFieldTheoryEngine.MAX_SINGLE_MODE_DIM + 1) is QftResult.Err)
    assertTrue(QuantumFieldTheoryEngine.fermionicAnnihilationMatrix(0, QuantumFieldTheoryEngine.MAX_FERMIONIC_MODES + 1) is QftResult.Err)
    assertTrue(QuantumFieldTheoryEngine.bosonicFockState(IntArray(QuantumFieldTheoryEngine.MAX_BOSONIC_MODES + 1)) is QftResult.Err)
    assertTrue(QuantumFieldTheoryEngine.bosonicFockState(intArrayOf(QuantumFieldTheoryEngine.MAX_OCCUPATION_PER_MODE + 1)) is QftResult.Err)
    assertTrue(QuantumFieldTheoryEngine.fermionicFockState(intArrayOf(2)) is QftResult.Err)
    assertTrue(QuantumFieldTheoryEngine.phi4TreeLevelScattering(0.2, mandelstamSGeV2 = 3.0, scalarMassGeV = 1.0) is QftResult.Err)
    assertTrue(QuantumFieldTheoryEngine.kleinGordonMode(0.0, Vec3.ZERO) is QftResult.Err)
  }
}
