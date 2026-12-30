package com.example.physics.metamaterials

import com.example.physics.foundations.ComplexMatrix
import com.example.physics.foundations.PhysicalConstants
import com.example.physics.math.Complex
import com.example.physics.math.Vec3
import com.example.physics.plasma.MhdParameters
import com.example.physics.plasma.PlasmaAndMhdEngine
import com.example.physics.plasma.PlasmaModelLevel
import com.example.physics.plasma.PlasmaParameters
import com.example.physics.plasma.PlasmaResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

class MetamaterialsAndPlasmaEnginesTest {

  private fun <T> unwrapMm(r: MetamaterialResult<T>): T = when (r) {
    is MetamaterialResult.Ok -> r.value
    is MetamaterialResult.Err -> throw AssertionError("Expected Ok, got Err(${r.failure})")
  }

  private fun <T> unwrapPl(r: PlasmaResult<T>): T = when (r) {
    is PlasmaResult.Ok -> r.value
    is PlasmaResult.Err -> throw AssertionError("Expected Ok, got Err(${r.failure})")
  }

  // -------------------------------------------------------------------------
  // MetamaterialsEngine tests (O86)
  // -------------------------------------------------------------------------

  @Test
  fun metamaterials_dpsEngDngAndNegativeIndexDistinctions() {
    val w = 2.0 * PI * 10e9

    // Lossless DPS glass (n = +1.5)
    val dps = unwrapMm(MetamaterialsEngine.analyzeConstitutivePoint(Complex.ofReal(2.25), Complex.ONE, w))
    assertEquals(MediaQuadrant.DPS, dps.quadrant)
    assertFalse(dps.satisfiesNegativeIndexCriterion)
    assertEquals(1.5, dps.refractiveIndex.re, 1e-12)
    assertEquals(0.0, dps.alphaNpPerM, 1e-12)
    assertEquals(+1, dps.wavevectorPoyntingAlignment)
    assertTrue(dps.phaseVelocityMps > 0.0)
    assertTrue(dps.isPassive)

    // ENG plasma below omega_p: epsilon negative alone is NOT negative-index propagation
    val eng = unwrapMm(MetamaterialsEngine.analyzeConstitutivePoint(Complex.ofReal(-2.0), Complex.ONE, w))
    assertEquals(MediaQuadrant.ENG, eng.quadrant)
    assertFalse(eng.satisfiesNegativeIndexCriterion)
    assertTrue(eng.alphaNpPerM > 0.0)
    assertEquals(0.0, eng.refractiveIndex.re, 1e-12)

    // Ideal Veselago DNG medium (eps = -1, mu = -1 => n = -1, eta = Z0, k·S < 0)
    val dng = unwrapMm(MetamaterialsEngine.analyzeConstitutivePoint(Complex.ofReal(-1.0), Complex.ofReal(-1.0), w))
    assertEquals(MediaQuadrant.DNG, dng.quadrant)
    assertTrue(dng.satisfiesNegativeIndexCriterion)
    assertEquals(-1.0, dng.refractiveIndex.re, 1e-12)
    assertEquals(PhysicalConstants.VACUUM_IMPEDANCE_Z0, dng.impedanceOhm.re, 1e-9)
    assertEquals(-1, dng.wavevectorPoyntingAlignment)
    assertTrue(dng.phaseVelocityMps < 0.0)

    // Drude + SRR left-handed band: positive group velocity while phase velocity < 0
    val drude = DrudeParams(omegaPRadPerS = 2.0 * w, gammaRadPerS = 0.02 * w)
    val srr = SplitRingPermeabilityParams(fillingFactorF = 0.56, omega0RadPerS = 0.8 * w, gammaRadPerS = 0.01 * w)
    val lh = unwrapMm(MetamaterialsEngine.analyzeDrudeSrrMedium(w, drude, srr))
    assertEquals(MediaQuadrant.DNG, lh.quadrant)
    assertTrue(lh.isPassive)
    assertTrue(lh.refractiveIndex.re < 0.0)
    assertTrue(lh.refractiveIndex.im < 0.0) // e^{+jωt} passive loss
    assertTrue(lh.phaseVelocityMps < 0.0)
    assertTrue("Expected positive group velocity in low-loss DNG passband, got ${lh.groupVelocityMps}", lh.groupVelocityMps!! > 0.0)

    // Negative refraction Snell's law: wavevector points back while energy moves forward (+z)
    val refr = unwrapMm(MetamaterialsEngine.negativeRefractionSnell(1.0, -1.5, PI / 6.0))
    assertTrue(refr.isNegativeRefraction)
    assertTrue(refr.refractedRayAngleRad!! < 0.0)
    assertTrue(refr.refractedPoyntingDir!!.z > 0.0)
    assertTrue(refr.refractedPoyntingDir!!.x < 0.0)
    assertTrue(refr.refractedWavevectorDir!!.z < 0.0)
  }

  @Test
  fun metamaterials_emtTmmAnisotropyGyrotropyAndKramersKronig() {
    val w = 2.0 * PI * 300e12 // lambda0 ~ 1 um
    val c = PhysicalConstants.SPEED_OF_LIGHT_C
    val lambda0 = 2.0 * PI * c / w

    // Subwavelength homogenization checks
    assertTrue(unwrapMm(MetamaterialsEngine.checkHomogenizationValidity(0.05 * lambda0, lambda0)).isHomogenizationValid)
    assertFalse(unwrapMm(MetamaterialsEngine.checkHomogenizationValidity(0.3 * lambda0, lambda0)).isHomogenizationValid)

    // Maxwell-Garnett dilute validity warning & Bruggeman symmetry
    val mgHigh = unwrapMm(MetamaterialsEngine.maxwellGarnett(Complex.ONE, Complex.ofReal(4.0), 0.5))
    assertFalse(mgHigh.withinTypicalValidityLimit)
    val br = unwrapMm(MetamaterialsEngine.bruggemanEffectivePermittivity(Complex.ofReal(2.0), Complex.ofReal(2.0), 0.4))
    assertEquals(2.0, br.epsEffective.re, 1e-12)

    // Hyperbolic metamaterial multilayer (metal + dielectric)
    val hmm = unwrapMm(
      MetamaterialsEngine.multilayerEffectiveMedium(
        eps1 = Complex(-10.0, -0.5),
        eps2 = Complex(4.0, 0.0),
        thickness1M = 10e-9,
        thickness2M = 20e-9,
        omegaRadPerS = w,
      ),
    )
    assertTrue(hmm.isHyperbolicCandidate) // eps_par < 0, eps_perp > 0
    assertTrue(hmm.homogenization.isHomogenizationValid)

    // TMM: Veselago matched DNG slab (eps = -1, mu = -1) has zero reflection (R = 0, T = 1)
    val veselago = unwrapMm(
      MetamaterialsEngine.layeredSlabTransferMatrix(
        layers = listOf(LayerSpec(0.3 * lambda0, Complex.ofReal(-1.0), Complex.ofReal(-1.0))),
        omegaRadPerS = w,
      ),
    )
    assertEquals(0.0, veselago.reflectanceR, 1e-12)
    assertEquals(1.0, veselago.transmittanceT, 1e-12)
    assertTrue(veselago.isPassiveConsistent)

    // TMM: Quarter-wave anti-reflection coating (n_c = sqrt(n_s) = 1.5 for n_s = 2.25)
    val nS = 2.25
    val dQw = (lambda0 / sqrt(nS)) / 4.0
    val arc = unwrapMm(
      MetamaterialsEngine.layeredSlabTransferMatrix(
        layers = listOf(LayerSpec(dQw, Complex.ofReal(nS), Complex.ONE)),
        omegaRadPerS = w,
        substrateImpedanceOhm = Complex.ofReal(PhysicalConstants.VACUUM_IMPEDANCE_Z0 / nS),
      ),
    )
    assertEquals(0.0, arc.reflectanceR, 1e-12)
    assertEquals(1.0, arc.transmittanceT, 1e-12)

    // Anisotropic gyrotropic Hermitian tensor eigenmodes via EF-4 HermitianEigenSolver
    val epsTensor = ComplexMatrix.fromRows(
      arrayOf(
        arrayOf(Complex.ofReal(4.0), Complex.ofImag(0.5), Complex.ZERO),
        arrayOf(Complex.ofImag(-0.5), Complex.ofReal(4.0), Complex.ZERO),
        arrayOf(Complex.ZERO, Complex.ZERO, Complex.ofReal(-2.0)),
      ),
    )
    val eig = unwrapMm(MetamaterialsEngine.anisotropicHermitianEigenmodes(epsTensor))
    val vals = eig.copyEigenvalues()
    assertEquals(-2.0, vals[0], 1e-10)
    assertEquals(3.5, vals[1], 1e-10)
    assertEquals(4.5, vals[2], 1e-10)
    assertTrue(eig.isBirefringent)
    assertTrue(eig.isIndefiniteOrHyperbolic)
    assertTrue(eig.isGyrotropic)
    assertTrue(eig.unitarityResidual < 1e-12)

    // Gyrotropic Faraday rotation matches sqrt(eps_d +/- g)
    val far = unwrapMm(MetamaterialsEngine.gyrotropicFaradayModes(Complex.ofReal(4.0), Complex.ofReal(0.5), w))
    assertEquals(sqrt(4.5), far.nPlus.re, 1e-12)
    assertEquals(sqrt(3.5), far.nMinus.re, 1e-12)

    // Passivity & Kramers-Kronig check on a causal Lorentz oscillator
    val lorentz = LorentzParams(omega0RadPerS = 5.0, omegaPRadPerS = 3.0, gammaRadPerS = 0.8, epsInfinity = 1.0)
    val nPts = 2001
    val omegas = DoubleArray(nPts) { 0.05 + it * (200.0 / (nPts - 1)) }
    val epsSamples = Array(nPts) { i -> unwrapMm(MetamaterialsEngine.lorentzPermittivity(omegas[i], lorentz)) }
    val kk = unwrapMm(MetamaterialsEngine.checkPassivityAndKramersKronig(omegas, epsSamples, epsInfinity = 1.0, probeIndex = 70))
    assertTrue(kk.allPassive)
    assertTrue("Expected KK relative residual < 0.05, got ${kk.kkRelativeResidual}", kk.kkRelativeResidual < 0.05)

    // Invalid inputs
    assertTrue(MetamaterialsEngine.drudePermittivity(-1.0, DrudeParams(1.0)) is MetamaterialResult.Err)
    assertTrue(MetamaterialsEngine.lorentzPermittivity(5.0, LorentzParams(5.0, 2.0, gammaRadPerS = 0.0)) is MetamaterialResult.Err)
  }

  // -------------------------------------------------------------------------
  // PlasmaAndMhdEngine tests (EM97–EM99)
  // -------------------------------------------------------------------------

  @Test
  fun plasma_scalesDriftsColdDielectricStixAndFluidWaves() {
    // Representative laboratory hydrogen plasma: n_e = 1e18 m^-3, T_e = 10 eV (~1.16045e5 K), B = 0.1 T
    val teK = 10.0 * PhysicalConstants.ELEMENTARY_CHARGE_E / PhysicalConstants.BOLTZMANN_CONSTANT_KB
    val params = PlasmaParameters(
      electronDensityM3 = 1e18,
      electronTempK = teK,
      ionTempK = teK * 0.1,
      bFieldMagT = 0.1,
      ionMassKg = PhysicalConstants.PROTON_MASS_KG,
    )
    val s = unwrapPl(PlasmaAndMhdEngine.computePlasmaScales(params))
    // Known textbook checks: lambda_De ~ 2.35e-5 m, f_pe ~ 8.98 GHz, omega_ce ~ 1.759e10 rad/s
    assertEquals(2.35e-5, s.electronDebyeLengthM, 0.05e-5)
    assertEquals(8.98e9, s.electronPlasmaFreqHz, 0.05e9)
    assertEquals(1.759e10, s.electronCyclotronFreqRadPerS, 0.01e10)
    assertTrue(s.isWeaklyCoupledPlasma)
    assertTrue(s.plasmaBeta!! < 1.0)
    assertTrue(s.alfvenSpeedMps!! > 1e6)

    // Guiding-center drifts: E x B matches E/B, gradB drift sign flips with charge
    val dPos = unwrapPl(
      PlasmaAndMhdEngine.guidingCenterDrifts(
        chargeC = PhysicalConstants.ELEMENTARY_CHARGE_E,
        massKg = PhysicalConstants.PROTON_MASS_KG,
        velocityMps = Vec3(1e5, 0.0, 2e4),
        bFieldT = Vec3(0.0, 0.0, 1.0),
        eFieldVPerM = Vec3(0.0, 100.0, 0.0),
        gradBPerM = Vec3(0.1, 0.0, 0.0),
        mirrorRatio = 4.0,
      ),
    )
    assertEquals(PlasmaModelLevel.SINGLE_PARTICLE, dPos.modelLevel)
    assertEquals(100.0, dPos.eCrossBDriftMps.x, 1e-10)
    assertEquals(PI / 6.0, dPos.mirrorLossConeAngleRad!!, 1e-12) // asin(1/sqrt(4)) = 30 deg
    val dNeg = unwrapPl(
      PlasmaAndMhdEngine.guidingCenterDrifts(
        chargeC = -PhysicalConstants.ELEMENTARY_CHARGE_E,
        massKg = PhysicalConstants.PROTON_MASS_KG,
        velocityMps = Vec3(1e5, 0.0, 2e4),
        bFieldT = Vec3(0.0, 0.0, 1.0),
        eFieldVPerM = Vec3(0.0, 100.0, 0.0),
        gradBPerM = Vec3(0.1, 0.0, 0.0),
      ),
    )
    // E x B is charge-independent; gradB drift flips sign
    assertEquals(dPos.eCrossBDriftMps.x, dNeg.eCrossBDriftMps.x, 1e-10)
    assertEquals(-dPos.gradBDriftMps.y, dNeg.gradBDriftMps.y, 1e-12)

    // Cold plasma cutoff below omega_pe and propagating above
    val cut = unwrapPl(PlasmaAndMhdEngine.unmagnetizedColdPlasmaDielectric(0.5 * s.electronPlasmaFreqRadPerS, s.electronPlasmaFreqRadPerS))
    assertTrue(cut.isCutoff)
    val prop = unwrapPl(PlasmaAndMhdEngine.unmagnetizedColdPlasmaDielectric(2.0 * s.electronPlasmaFreqRadPerS, s.electronPlasmaFreqRadPerS))
    assertFalse(prop.isCutoff)
    assertEquals(sqrt(0.75), prop.refractiveIndex.re, 1e-12)

    // Stix parameters identity: S = (R + L)/2, D = (R - L)/2, and high-freq limit -> 1
    val stix = unwrapPl(
      PlasmaAndMhdEngine.stixParameters(10.0 * s.electronPlasmaFreqRadPerS, 0.1, 1e18, PhysicalConstants.PROTON_MASS_KG),
    )
    assertEquals(0.5 * (stix.r + stix.l), stix.s, 1e-14)
    assertEquals(0.5 * (stix.r - stix.l), stix.d, 1e-14)
    assertTrue(stix.p in 0.98..1.0)
    // Cyclotron resonance pole rejected
    assertTrue(
      PlasmaAndMhdEngine.stixParameters(s.electronCyclotronFreqRadPerS, 0.1, 1e18, PhysicalConstants.PROTON_MASS_KG) is PlasmaResult.Err,
    )

    // Langmuir Bohm-Gross dispersion at k -> 0 reduces to omega_pe; v_p * v_g = gamma_e * v_te^2
    val lang = unwrapPl(PlasmaAndMhdEngine.langmuirWaveDispersion(500.0, 1e18, teK))
    assertTrue(lang.fluidApproximationValid)
    assertEquals(3.0 * s.electronThermalSpeedMps * s.electronThermalSpeedMps, lang.phaseVelocityMps * lang.groupVelocityMps, 1e5)

    // Ion-acoustic wave dispersion in low-k limit matches c_s
    val ia = unwrapPl(PlasmaAndMhdEngine.ionAcousticWaveDispersion(10.0, 1e18, teK, teK * 0.05, PhysicalConstants.PROTON_MASS_KG))
    assertTrue(ia.fluidApproximationValid)
    assertEquals(ia.omegaRadPerS / 10.0, ia.phaseVelocityMps, 1e-6)
  }

  @Test
  fun mhd_diagnosticsWaveSpeedsDiffusionAndAlfvenWave1D() {
    val diag = unwrapPl(
      PlasmaAndMhdEngine.computeMhdDiagnostics(
        MhdParameters(
          massDensityKgPerM3 = 1e-10,
          thermalPressurePa = 10.0,
          bFieldMagT = 0.01,
          characteristicLengthM = 1.0,
          characteristicSpeedMps = 1e4,
          electricalResistivityOhmM = 1e-5,
        ),
      ),
    )
    assertEquals(PlasmaModelLevel.RESISTIVE_MHD, diag.modelLevel)
    assertEquals(diag.resistiveDiffusionTimeS / diag.alfvenTimeS, diag.lundquistNumber, diag.lundquistNumber * 1e-12)
    assertTrue(diag.frozenInFluxValid) // Rm >> 100

    // MHD wave speeds: perpendicular fast mode = sqrt(vA^2 + cs^2), slow = 0
    val perp = unwrapPl(PlasmaAndMhdEngine.mhdWaveSpeeds(300.0, 400.0, PI / 2.0))
    assertEquals(500.0, perp.fastMagnetosonicSpeedMps, 1e-12)
    assertEquals(0.0, perp.slowMagnetosonicSpeedMps, 1e-12)
    assertEquals(0.0, perp.shearAlfvenPhaseSpeedMps, 1e-12)
    // Parallel propagation: fast = max(vA, cs), slow = min(vA, cs)
    val par = unwrapPl(PlasmaAndMhdEngine.mhdWaveSpeeds(300.0, 400.0, 0.0))
    assertEquals(400.0, par.fastMagnetosonicSpeedMps, 1e-12)
    assertEquals(300.0, par.slowMagnetosonicSpeedMps, 1e-12)

    // 1D resistive magnetic diffusion matches exact Fourier mode decay exp(-eta_m k^2 t)
    val l = 1.0
    val etaM = 0.05
    val nx = 51
    val dx = l / (nx - 1)
    val dt = 0.4 * dx * dx / etaM // r = 0.4 <= 0.5
    val steps = 80
    val diff = unwrapPl(
      PlasmaAndMhdEngine.solveMagneticDiffusion1D(
        lengthM = l,
        nx = nx,
        magneticDiffusivityM2PerS = etaM,
        steps = steps,
        dtS = dt,
        initialByT = { x -> sin(PI * x / l) },
      ),
    )
    assertEquals(0.0, diff.maxDivergenceB, 0.0)
    val by = diff.copyBy()
    val exactCenter = exp(-etaM * PI * PI * diff.finalTimeS)
    assertEquals(exactCenter, by[nx / 2], 5e-4)

    // Unstable diffusion rejected
    assertTrue(
      PlasmaAndMhdEngine.solveMagneticDiffusion1D(l, nx, etaM, 5, 0.6 * dx * dx / etaM, { sin(PI * it) }) is PlasmaResult.Err,
    )

    // 1D periodic ideal shear Alfvén wave: pure right-going wave (z- = 0) travels at v_A and conserves energy
    val rho = 1e-6
    val b0 = 0.01
    val mu0 = PhysicalConstants.VACUUM_PERMEABILITY_MU0
    val vA = b0 / sqrt(mu0 * rho)
    val nGrid = 100
    val dxA = l / nGrid
    val dtA = 0.5 * dxA / vA // CFL = 0.5
    val stepsA = 50 // travels 0.25 * L
    val wave = unwrapPl(
      PlasmaAndMhdEngine.simulateIdealAlfvenWave1D(
        lengthM = l,
        nx = nGrid,
        b0xT = b0,
        massDensityKgPerM3 = rho,
        steps = stepsA,
        dtS = dtA,
        initialVyMps = { x -> 1.0 * sin(2.0 * PI * x / l) },
        initialByT = { x -> -1.0 * sqrt(mu0 * rho) * sin(2.0 * PI * x / l) },
      ),
    )
    assertEquals(0.0, wave.maxDivergenceB, 0.0)
    assertTrue("Expected energy drift < 1%, got ${wave.energyDriftFraction}", wave.energyDriftFraction < 0.01)
    val xArr = wave.copyX()
    val vyArr = wave.copyVy()
    var maxErr = 0.0
    for (i in xArr.indices) {
      val exact = sin(2.0 * PI * (xArr[i] - vA * wave.finalTimeS) / l)
      maxErr = maxOf(maxErr, abs(vyArr[i] - exact))
    }
    assertTrue("Expected max Alfvén waveform error < 0.02, got $maxErr", maxErr < 0.02)

    // CFL violation rejected
    assertTrue(
      PlasmaAndMhdEngine.simulateIdealAlfvenWave1D(
        l, nGrid, b0, rho, 5, 1.2 * dxA / vA, { 0.0 }, { 0.0 },
      ) is PlasmaResult.Err,
    )
  }
}
