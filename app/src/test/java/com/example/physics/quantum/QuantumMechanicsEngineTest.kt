package com.example.physics.quantum

import com.example.physics.foundations.ComplexMatrix
import com.example.physics.foundations.ComplexMatrixOps
import com.example.physics.foundations.PhysicalConstants
import com.example.physics.foundations.QuantumOperators
import com.example.physics.math.Complex
import com.example.physics.math.Quadrature
import com.example.physics.math.QuadratureResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sqrt

class QuantumMechanicsEngineTest {

  private fun <T> ok(r: QuantumResult<T>): T = when (r) {
    is QuantumResult.Ok -> r.value
    is QuantumResult.Err -> error("Unexpected QuantumResult.Err(${r.failure::class.simpleName}): ${r.failure.message}")
  }

  @Test
  fun infiniteWellAndHarmonicOscillatorAnalyticalBenchmarks() {
    val l = 1.0e-9
    val m = PhysicalConstants.ELECTRON_MASS_KG
    val e1 = ok(QuantumMechanicsEngine.infiniteWellLevel(1, l, m))
    val e2 = ok(QuantumMechanicsEngine.infiniteWellLevel(2, l, m))
    val e3 = ok(QuantumMechanicsEngine.infiniteWellLevel(3, l, m))
    assertEquals(QuantumModelTier.ANALYTICAL_EXACT, e1.modelTier)
    assertEquals(4.0, e2.energyJ / e1.energyJ, 1e-12)
    assertEquals(9.0, e3.energyJ / e1.energyJ, 1e-12)
    assertEquals(0.0, ok(QuantumMechanicsEngine.infiniteWellWavefunction(1, 0.0, l)), 0.0)
    assertEquals(0.0, ok(QuantumMechanicsEngine.infiniteWellWavefunction(2, 0.5 * l, l)), 1e-6)

    // Harmonic oscillator equal spacing & Hermite normalization
    val omega = 1.0e15
    val ho0 = ok(QuantumMechanicsEngine.harmonicOscillatorLevel(0, omega))
    val ho1 = ok(QuantumMechanicsEngine.harmonicOscillatorLevel(1, omega))
    val ho2 = ok(QuantumMechanicsEngine.harmonicOscillatorLevel(2, omega))
    val spacing = PhysicalConstants.REDUCED_PLANCK_HBAR * omega
    assertEquals(0.5 * spacing, ho0.energyJ, 1e-12 * spacing)
    assertEquals(spacing, ho1.energyJ - ho0.energyJ, 1e-12 * spacing)
    assertEquals(spacing, ho2.energyJ - ho1.energyJ, 1e-12 * spacing)

    val x0 = sqrt(PhysicalConstants.REDUCED_PLANCK_HBAR / (m * omega))
    val normRes = Quadrature.adaptiveSimpson(
      f = { x ->
        val p = ok(QuantumMechanicsEngine.harmonicOscillatorWavefunction(2, x, omega, m))
        p * p
      },
      a = -10.0 * x0,
      b = 10.0 * x0,
      absTol = 1e-8,
      relTol = 1e-8,
    )
    assertTrue(normRes is QuadratureResult.Succeeded)
    assertEquals(1.0, (normRes as QuadratureResult.Succeeded).value, 1e-6)

    // De Broglie & photoelectric edge
    val lambda = ok(QuantumMechanicsEngine.deBroglieWavelengthM(m * 1.0e6))
    assertEquals(PhysicalConstants.PLANCK_CONSTANT_H / (m * 1.0e6), lambda, 1e-22)
    assertEquals(0.0, ok(QuantumMechanicsEngine.photoelectricMaxKineticEnergyJ(1e14, 5.0 * PhysicalConstants.ELECTRON_VOLT_IN_JOULES)), 0.0)
  }

  @Test
  fun finiteWellBarrierTunnelingAndStepScattering() {
    val m = PhysicalConstants.ELECTRON_MASS_KG
    val eV = PhysicalConstants.ELECTRON_VOLT_IN_JOULES

    // Deep finite well ground state approaches infinite well from below
    val l = 1.0e-9
    val eInf1 = ok(QuantumMechanicsEngine.infiniteWellLevel(1, l, m)).energyJ
    val vDeep = 100.0 * eV
    val fw = ok(QuantumMechanicsEngine.solveFiniteWellBoundStates(l, vDeep, m))
    assertTrue(fw.count >= 4)
    val eFw1AboveBottom = fw.copyEnergiesJ()[0] + vDeep
    assertTrue(fw.isEvenParity(0))
    assertFalse(fw.isEvenParity(1))
    assertTrue(eFw1AboveBottom < eInf1 && eFw1AboveBottom > 0.7 * eInf1)

    // Barrier tunnelling decays exponentially with width, conserves T + R = 1
    val e = 2.0 * eV
    val v0 = 5.0 * eV
    val tThin = ok(QuantumMechanicsEngine.barrier1DScattering(e, v0, 0.2e-9, m))
    val tThick = ok(QuantumMechanicsEngine.barrier1DScattering(e, v0, 0.6e-9, m))
    assertTrue(tThin.isTunnelingRegime && tThick.isTunnelingRegime)
    assertTrue(tThick.transmissionCoefficient < tThin.transmissionCoefficient)
    assertTrue(tThin.conservationError < 1e-14)

    // Exact E == V0 limit & free limit
    val tEq = ok(QuantumMechanicsEngine.barrier1DScattering(v0, v0, 0.2e-9, m))
    assertTrue(tEq.transmissionCoefficient in 0.0..1.0)
    assertEquals(1.0, ok(QuantumMechanicsEngine.barrier1DScattering(e, 0.0, 1.0e-9, m)).transmissionCoefficient, 1e-15)

    // Step scattering: total reflection for E <= V0, partial for E > V0
    assertEquals(0.0, ok(QuantumMechanicsEngine.stepPotential1DScattering(2.0 * eV, 3.0 * eV)).transmissionCoefficient, 0.0)
    val stepOver = ok(QuantumMechanicsEngine.stepPotential1DScattering(4.0 * eV, 3.0 * eV))
    assertTrue(stepOver.transmissionCoefficient > 0.0 && stepOver.conservationError < 1e-14)
  }

  @Test
  fun stationary1DFiniteDifferenceDiagnosticsAndGridConvergence() {
    val l = 1.0e-9
    val m = PhysicalConstants.ELECTRON_MASS_KG
    val e1Exact = ok(QuantumMechanicsEngine.infiniteWellLevel(1, l, m)).energyJ
    val e2Exact = ok(QuantumMechanicsEngine.infiniteWellLevel(2, l, m)).energyJ

    val coarse = ok(
      QuantumMechanicsEngine.solveStationary1D(
        xMinM = 0.0, xMaxM = l, numGridPoints = 32, massKg = m,
        potential = { 0.0 }, numStates = 3,
      ),
    )
    val fine = ok(
      QuantumMechanicsEngine.solveStationary1D(
        xMinM = 0.0, xMaxM = l, numGridPoints = 82, massKg = m,
        potential = { 0.0 }, numStates = 3,
      ),
    )
    assertEquals(QuantumModelTier.NUMERICAL_FD_1D, fine.modelTier)
    assertTrue("Residual too large: ${fine.maxResidualRelative}", fine.maxResidualRelative < 1e-11)
    assertTrue("Normalization error too large: ${fine.maxNormError}", fine.maxNormError < 1e-11)
    assertTrue("Orthogonality error too large: ${fine.maxOrthogonalityError}", fine.maxOrthogonalityError < 1e-11)

    val errCoarse = abs(coarse.copyEigenvaluesJ()[0] - e1Exact) / e1Exact
    val errFine = abs(fine.copyEigenvaluesJ()[0] - e1Exact) / e1Exact
    assertTrue("Expected grid convergence (coarse=$errCoarse, fine=$errFine)", errFine < errCoarse * 0.25)
    assertEquals(e2Exact, fine.copyEigenvaluesJ()[1], 0.01 * e2Exact)

    // Harmonic oscillator numerical check
    val omega = 5.0e14
    val x0 = sqrt(PhysicalConstants.REDUCED_PLANCK_HBAR / (m * omega))
    val hoNum = ok(
      QuantumMechanicsEngine.solveStationary1D(
        xMinM = -7.0 * x0, xMaxM = 7.0 * x0, numGridPoints = 80, massKg = m,
        potential = { x -> 0.5 * m * omega * omega * x * x }, numStates = 3,
      ),
    )
    val eHo0 = ok(QuantumMechanicsEngine.harmonicOscillatorLevel(0, omega)).energyJ
    val eHo1 = ok(QuantumMechanicsEngine.harmonicOscillatorLevel(1, omega)).energyJ
    assertEquals(eHo0, hoNum.copyEigenvaluesJ()[0], 0.01 * eHo0)
    assertEquals(eHo1, hoNum.copyEigenvaluesJ()[1], 0.01 * eHo1)

    // Order limit guard
    val over = QuantumMechanicsEngine.solveStationary1D(0.0, l, 600, m, { 0.0 })
    assertTrue(over is QuantumResult.Err && over.failure is QuantumFailure.LimitExceeded)
  }

  @Test
  fun wavePacket1DCrankNicolsonConservesNormAndMovesRight() {
    // Dimensionless units (hbar = 1, m = 1) for crisp stability check
    val xMin = -10.0
    val xMax = 14.0
    val nPts = 121
    val x0 = -3.0
    val sigma = 1.0
    val k0 = 3.0
    val res = ok(
      QuantumMechanicsEngine.evolveWavePacket1DCrankNicolson(
        xMinM = xMin,
        xMaxM = xMax,
        numGridPoints = nPts,
        massKg = 1.0,
        potential = { 0.0 },
        initialPsi = { x -> QuantumMechanicsEngine.gaussianWavePacket1D(x, x0, sigma, k0) },
        dtS = 0.02,
        steps = 40,
        hbar = 1.0,
        splitXM = 0.0,
      ),
    )
    assertTrue(res.isUnitaryWithinTolerance)
    assertTrue(res.maxNormDrift < 1e-6)
    assertTrue(res.initialDiagnostics.satisfiesHeisenberg)
    assertTrue(res.finalDiagnostics.expectedPositionM > res.initialDiagnostics.expectedPositionM + 1.5)
    assertEquals(res.initialExpectedEnergyJ, res.finalExpectedEnergyJ, 0.01 * abs(res.initialExpectedEnergyJ))
    assertNotNull(res.transmittedProbability)
  }

  @Test
  fun angularMomentumSpinDensityMatrixEntanglementAndPerturbation() {
    // Spin-1/2 commutators: [Sx, Sy] = i Sz and S^2 = (3/4) I
    val sHalf = ok(QuantumMechanicsEngine.angularMomentumOperators(0.5, hbar = 1.0))
    val comm = ComplexMatrixOps.commutator(sHalf.jx, sHalf.jy)
    assertTrue(comm.isApproxEqual(sHalf.jz.scale(Complex.I), 1e-12, 1e-12))
    assertTrue(sHalf.jSquared.isApproxEqual(ComplexMatrix.identity(2).scale(0.75), 1e-12, 1e-12))

    // Robertson uncertainty on |+z>: sigma_Sx * sigma_Sy = 1/4 = (1/2) |<[Sx, Sy]>|
    val up = arrayOf(Complex.ONE, Complex.ZERO)
    val unc = ok(QuantumMechanicsEngine.robertsonUncertainty(up, sHalf.jx, sHalf.jy))
    assertTrue(unc.satisfied)
    assertEquals(0.25, unc.product, 1e-12)
    assertEquals(0.25, unc.commutatorBound, 1e-12)

    // Born measurement of Sx on |+z>: outcomes ±0.5 with p = 0.5 each
    val meas = ok(QuantumMechanicsEngine.measureObservable(up, sHalf.jx))
    assertEquals(0.0, meas.expectationValue, 1e-12)
    assertEquals(2, meas.outcomes.size)
    assertEquals(0.5, meas.outcomes[0].probability, 1e-12)
    assertEquals(0.5, meas.outcomes[1].probability, 1e-12)

    // Coupled two spin-1/2 singlet has S^2 = 0; triplet has S^2 = 2
    val coupled = QuantumMechanicsEngine.twoSpinHalfCoupledBasis()
    assertEquals(0.0, ComplexMatrixOps.expectationValue(coupled.copySinglet(), coupled.totalSpinSquared).re, 1e-12)
    assertEquals(2.0, ComplexMatrixOps.expectationValue(coupled.copyTripletZero(), coupled.totalSpinSquared).re, 1e-12)

    // Bell state |Φ+> density matrix, partial trace = I/2, entropy = 1 bit, concurrence = 1
    val s = 1.0 / sqrt(2.0)
    val bell = arrayOf(Complex(s, 0.0), Complex.ZERO, Complex.ZERO, Complex(s, 0.0))
    val rhoBell = ok(QuantumMechanicsEngine.densityMatrixFromPureState(bell))
    val an = ok(QuantumMechanicsEngine.analyzeDensityMatrix(rhoBell))
    assertTrue(an.isPure)
    assertEquals(0.0, an.vonNeumannEntropyBits, 1e-10)
    val ent = ok(QuantumMechanicsEngine.bipartiteEntanglementDiagnostics(rhoBell, 2, 2))
    assertEquals(0.5, ent.purityA, 1e-10)
    assertEquals(1.0, ent.entanglementEntropyBits, 1e-6)
    assertEquals(1.0, ent.concurrenceTwoQubit!!, 1e-5)
    assertTrue(ent.isMaximallyEntangledEstimate)

    // Pauli exclusion rejects identical fermions
    assertTrue(QuantumMechanicsEngine.symmetrizeTwoParticleState(up, up, isBoson = false) is QuantumResult.Err)
    val sym = ok(QuantumMechanicsEngine.symmetrizeTwoParticleState(up, up, isBoson = true))
    assertEquals(1.0, ComplexMatrixOps.stateNorm(sym), 1e-12)

    // Non-degenerate 2-level perturbation check: H0 = diag(0, E), V = g * sigma_x
    // Exact ground energy = E/2 - sqrt((E/2)^2 + g^2) ~ -g^2/E
    val eGap = 10.0
    val g = 0.2
    val pert = ok(
      QuantumMechanicsEngine.nonDegeneratePerturbation(
        unperturbedEnergiesJ = doubleArrayOf(0.0, eGap),
        unperturbedBasis = ComplexMatrix.identity(2),
        perturbationV = QuantumOperators.PAULI_X.scale(g),
        targetIndex = 0,
      ),
    )
    assertTrue(pert.perturbationValid)
    assertEquals(0.0, pert.firstOrderShiftJ, 1e-12)
    assertEquals(-(g * g) / eGap, pert.secondOrderShiftJ, 1e-12)

    // Rabi resonance pi-pulse: P_2(pi / Omega) = 1
    val omegaR = 2.0e6
    val rabi = ok(QuantumMechanicsEngine.rabiOscillationTwoLevel(0.0, omegaR, PI / omegaR))
    assertEquals(1.0, rabi.excitedPopulation, 1e-12)

    // Fermi golden rule sanity
    val rate = ok(QuantumMechanicsEngine.fermiGoldenRuleRate(1e-22, 1e20, hbar = 1.0))
    assertEquals(2.0 * PI * 1e-24, rate, 1e-34)

    // Qubit T1/T2 rejects unphysical T2 > 2*T1 and preserves trace/positivity when valid
    assertTrue(QuantumMechanicsEngine.applyQubitDecoherenceT1T2(ComplexMatrix.identity(2).scale(0.5), 1.0, 1.0, 3.0) is QuantumResult.Err)
    val rhoPlus = ok(QuantumMechanicsEngine.densityMatrixFromPureState(arrayOf(Complex(s, 0.0), Complex(s, 0.0))))
    val decayed = ok(QuantumMechanicsEngine.applyQubitDecoherenceT1T2(rhoPlus, 1.0, 2.0, 1.0))
    assertTrue(QuantumOperators.checkDensityMatrix(decayed).isValid)
    assertTrue(decayed[0, 1].abs() < rhoPlus[0, 1].abs())
  }
}
