package com.example.physics.thermodynamics

import com.example.physics.foundations.PhysicalConstants
import com.example.physics.foundations.UnitsConverter
import com.example.physics.statmech.EnergyLevel
import com.example.physics.statmech.GrandCanonicalState
import com.example.physics.statmech.SpatialDimension
import com.example.physics.statmech.StatMechResult
import com.example.physics.statmech.StatisticalMechanicsEngine
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cosh
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ThermodynamicsAndStatMechTest {
  private val kb = PhysicalConstants.BOLTZMANN_CONSTANT_KB
  private val hbar = PhysicalConstants.REDUCED_PLANCK_HBAR
  private val rGas = PhysicalConstants.MOLAR_GAS_CONSTANT_R

  private fun <T> ok(res: ThermoResult<T>): T = when (res) {
    is ThermoResult.Ok -> res.value
    is ThermoResult.Err -> throw AssertionError("Unexpected ThermoFailure: ${res.failure}")
  }

  private fun <T> okS(res: StatMechResult<T>): T = when (res) {
    is StatMechResult.Ok -> res.value
    is StatMechResult.Err -> throw AssertionError("Unexpected StatMechFailure: ${res.failure}")
  }

  @Test
  fun thermalFundamentals_waterAnomalyCalorimetryClausiusStress() {
    val boilK = ok(ThermodynamicsEngine.convertTemperature(100.0, UnitsConverter.CELSIUS, UnitsConverter.KELVIN))
    assertEquals(373.15, boilK, 1e-12)
    assertTrue(ThermodynamicsEngine.convertTemperature(-300.0, UnitsConverter.CELSIUS, UnitsConverter.KELVIN) is ThermoResult.Err)
    assertTrue(ok(ThermodynamicsEngine.inThermalEquilibrium(300.0, 300.0 + 1e-8)))

    // Anomalous expansion of water: maximum density near 3.98 °C
    val rho0 = ok(ThermodynamicsEngine.waterDensityAt1AtmKgPerM3(0.0))
    val rho4 = ok(ThermodynamicsEngine.waterDensityAt1AtmKgPerM3(3.98))
    val rho10 = ok(ThermodynamicsEngine.waterDensityAt1AtmKgPerM3(10.0))
    assertTrue(rho4 > rho0 && rho4 > rho10)
    assertEquals(999.97, rho4, 0.02)

    val tEq = ok(
      ThermodynamicsEngine.calorimetryEquilibriumTempK(
        listOf(
          CalorimetryBody(massKg = 2.0, specificHeatJPerKgK = 4184.0, initialTempK = 350.0),
          CalorimetryBody(massKg = 2.0, specificHeatJPerKgK = 4184.0, initialTempK = 290.0),
        ),
      ),
    )
    assertEquals(320.0, tEq, 1e-12)

    val expL = ok(ThermodynamicsEngine.linearExpansion(10.0, 1.2e-5, 50.0))
    assertEquals(6.0e-3, expL.deltaMeasure, 1e-12)
    val stress = ok(ThermodynamicsEngine.thermalStress(200e9, 1.2e-5, 50.0, areaM2 = 1e-4))
    assertEquals(-120e6, stress.stressPa, 1.0)
    assertEquals(-12_000.0, stress.forceN!!, 1e-3)

    // Clausius-Clapeyron vapor pressure increases with temperature
    val p2 = ok(ThermodynamicsEngine.clausiusClapeyronPressurePa(101_325.0, 373.15, 383.15, 40_650.0))
    assertTrue(p2 > 101_325.0)
    val sLat = ok(ThermodynamicsEngine.phaseTransitionEntropyJPerK(1.0, 2.257e6, 373.15))
    assertEquals(2.257e6 / 373.15, sLat, 1e-6)
  }

  @Test
  fun heatTransfer_conductionConvectionRadiationAndHeatExchanger() {
    val wall = ok(
      ThermodynamicsEngine.seriesCompositeWall(
        layers = listOf(
          ThermalLayer(thicknessM = 0.1, conductivityWPerMK = 1.0, areaM2 = 2.0),
          ThermalLayer(thicknessM = 0.2, conductivityWPerMK = 0.5, areaM2 = 2.0),
        ),
        tHotK = 400.0,
        tColdK = 300.0,
      ),
    )
    assertEquals(0.25, wall.totalResistanceKPerW, 1e-12)
    assertEquals(400.0, wall.heatRateW, 1e-9)
    assertEquals(380.0, wall.interfaceTemperaturesK[1], 1e-9)

    val cyl = ok(ThermodynamicsEngine.cylindricalConduction(0.05, 0.10, 1.0, 0.2, 400.0, 300.0))
    assertTrue(cyl.heatRateW > 0.0)
    val sph = ok(ThermodynamicsEngine.sphericalConduction(0.05, 0.10, 0.2, 400.0, 300.0))
    assertTrue(sph.heatRateW > 0.0)
    assertEquals(0.04, ok(ThermodynamicsEngine.criticalInsulationRadiusM(0.2, 10.0, isSphere = true)), 1e-12)

    val forced = ok(ThermodynamicsEngine.forcedConvectionPipeDittusBoelter(2.0, 0.05, 998.0, 1e-3, 4184.0, 0.6))
    assertTrue(forced.reynolds!! > 10_000.0 && forced.nusselt > 10.0 && forced.convectionCoeffWPerM2K > 0.0)

    val natural = ok(ThermodynamicsEngine.naturalConvectionVerticalPlate(0.5, 20.0, 3.3e-3, 1.6e-5, 2.2e-5, 0.026))
    assertTrue(natural.rayleigh!! > 1e6 && natural.convectionCoeffWPerM2K > 0.0)

    val cool = ok(ThermodynamicsEngine.lumpedCooling(400.0, 300.0, 10.0, 50.0, 0.1, 1.0, 500.0, 400.0, 1e-4))
    assertTrue(cool.lumpedModelValid && cool.biotNumber < 0.1)
    assertEquals(300.0 + 100.0 * kotlin.math.exp(-10.0 / 100.0), cool.temperatureAtTimeK, 1e-10)

    val bb = ok(ThermodynamicsEngine.blackbodySummary(5778.0))
    assertEquals(5.015e-7, bb.peakWavelengthM, 5e-9)
    assertEquals(bb.radiationEnergyDensityJPerM3 / 3.0, bb.radiationPressurePa, 1e-12)
    val band = ok(ThermodynamicsEngine.blackbodyBandFraction(380e-9, 750e-9, 5778.0))
    assertTrue(band in 0.40..0.48)

    // Counter-flow heat exchanger outperforms parallel flow for identical U, A, C
    val counter = ok(ThermodynamicsEngine.heatExchangerAnalysis(500.0, 4.0, 2000.0, 2000.0, 370.0, 300.0, HeatExchangerFlow.COUNTER))
    val parallel = ok(ThermodynamicsEngine.heatExchangerAnalysis(500.0, 4.0, 2000.0, 2000.0, 370.0, 300.0, HeatExchangerFlow.PARALLEL))
    assertTrue(counter.effectiveness > parallel.effectiveness)
    assertEquals(counter.ntu / (1.0 + counter.ntu), counter.effectiveness, 1e-12)
  }

  @Test
  fun kineticTheoryAndRealGases_vdWCriticalAndVolumeInversion() {
    val mN2 = 0.0280134 / PhysicalConstants.AVOGADRO_CONSTANT_NA
    val kt = ok(ThermodynamicsEngine.kineticTheorySummary(mN2, 300.0, 101_325.0, 4.3e-19))
    assertTrue(kt.mostProbableSpeedMPerS < kt.meanSpeedMPerS && kt.meanSpeedMPerS < kt.rmsSpeedMPerS)
    assertEquals(1.5 * kb * 300.0, kt.meanMolecularKineticEnergyJ, 1e-32)
    assertTrue(kt.meanFreePathM!! > 0.0 && kt.collisionFrequencyHz!! > 1e8)

    val mix = ok(ThermodynamicsEngine.daltonMixture(listOf(GasComponent(1.0, "N2"), GasComponent(1.0, "O2")), 0.05, 300.0))
    assertEquals(0.5, mix.moleFractions[0], 1e-12)
    assertEquals(2.0 * rGas * ln(2.0), mix.mixingEntropyJPerK, 1e-12)

    val co2 = VanDerWaalsParams(aPaM6PerMol2 = 0.3640, bM3PerMol = 4.267e-5)
    val crit = ok(ThermodynamicsEngine.vanDerWaalsCriticalPoint(co2))
    assertEquals(3.0 / 8.0, crit.criticalCompressibilityZ, 1e-12)
    assertEquals(304.1, crit.criticalTempK, 1.0)

    val vmSolved = ok(ThermodynamicsEngine.vanDerWaalsMolarVolume(2.0e6, 400.0, co2))
    val pBack = ok(ThermodynamicsEngine.vanDerWaalsPressurePa(1.0, 400.0, vmSolved, co2))
    assertEquals(2.0e6, pBack, 1e-2)

    val jtIdeal = ok(ThermodynamicsEngine.jouleThomsonCoefficientVdW(0.025, 300.0, 2.5 * rGas, VanDerWaalsParams(0.0, 0.0)))
    assertEquals(0.0, jtIdeal, 1e-20)
    // Below inversion temperature -> cooling on throttling (μ_JT > 0); well above -> heating (μ_JT < 0)
    val jtCold = ok(ThermodynamicsEngine.jouleThomsonCoefficientVdW(0.01, 350.0, 3.5 * rGas, co2))
    val jtHot = ok(ThermodynamicsEngine.jouleThomsonCoefficientVdW(0.01, 3000.0, 3.5 * rGas, co2))
    assertTrue(jtCold > 0.0 && jtHot < 0.0)
  }

  @Test
  fun processesCyclesMaxwellAndSignConventions() {
    val gas = IdealGasSpec.MONATOMIC
    val isoT = ok(ThermodynamicsEngine.isothermalIdealGasProcess(1.0, 300.0, 0.01, 0.02))
    assertEquals(0.0, isoT.firstLawResidualJ, 1e-9)
    assertTrue(isoT.workBySystemJ > 0.0 && isoT.heatInJ > 0.0)

    val isoV = ok(ThermodynamicsEngine.isochoricIdealGasProcess(1.0, 0.01, 300.0, 450.0, gas))
    assertEquals(0.0, isoV.workBySystemJ, 1e-12)
    assertEquals(0.0, isoV.firstLawResidualJ, 1e-9)

    val isoP = ok(ThermodynamicsEngine.isobaricIdealGasProcess(1.0, 1e5, 300.0, 450.0, gas))
    assertEquals(0.0, isoP.firstLawResidualJ, 1e-9)
    assertEquals(isoP.deltaEnthalpyJ, isoP.heatInJ, 1e-9)

    val adiab = ok(ThermodynamicsEngine.adiabaticIdealGasProcess(1.0, 300.0, 0.01, 0.02, gas))
    assertEquals(0.0, adiab.heatInJ, 1e-12)
    assertEquals(0.0, adiab.deltaEntropySystemJPerK, 1e-12)
    assertEquals(0.0, adiab.firstLawResidualJ, 1e-9)

    val poly = ok(ThermodynamicsEngine.polytropicIdealGasProcess(1.0, 300.0, 0.01, 0.02, 1.3, gas))
    assertEquals(0.0, poly.firstLawResidualJ, 1e-9)

    val freeExp = ok(ThermodynamicsEngine.irreversibleFreeExpansion(1.0, 300.0, 0.01, 0.02))
    assertEquals(0.0, freeExp.heatInJ, 1e-12)
    assertEquals(0.0, freeExp.workBySystemJ, 1e-12)
    assertEquals(rGas * ln(2.0), freeExp.deltaEntropyUniverseJPerK, 1e-12)

    val carnot = ok(ThermodynamicsEngine.carnotCycle(600.0, 300.0, 1000.0))
    assertEquals(0.5, carnot.thermalEfficiency, 1e-12)
    assertEquals(1.0, carnot.copRefrigerator!!, 1e-12)
    assertEquals(2.0, carnot.copHeatPump!!, 1e-12)

    val otto = ok(ThermodynamicsEngine.ottoCycle(8.0, 300.0, 2000.0))
    assertTrue(otto.thermalEfficiency > 0.5 && otto.thermalEfficiency < otto.carnotUpperBoundEfficiency!!)
    val brayton = ok(ThermodynamicsEngine.braytonCycle(10.0, 300.0, 1500.0))
    assertTrue(brayton.thermalEfficiency > 0.4 && brayton.thermalEfficiency < brayton.carnotUpperBoundEfficiency!!)

    val state = ThermodynamicState(101_325.0, 0.0246, 300.0, 1.0)
    val maxwell = ok(ThermodynamicsEngine.verifyIdealGasMaxwellRelations(state, gas))
    assertTrue("Maxwell residual too large: ${maxwell.maxRelativeResidual}", maxwell.maxRelativeResidual < 1e-7)
  }

  @Test
  fun statMech_ensemblesQuantumStatisticsAndLogStability() {
    // Log-sum-exp handles huge shifts cleanly without overflow/underflow
    val huge = StatisticalMechanicsEngine.logSumExp(doubleArrayOf(1e6, 1e6 + ln(3.0)))
    assertEquals(1e6 + ln(4.0), huge, 1e-9)

    // Einstein solid microcanonical effective temperature
    val lnW = okS(StatisticalMechanicsEngine.einsteinSolidLnMultiplicity(10, 20))
    assertTrue(okS(StatisticalMechanicsEngine.boltzmannEntropyFromLnOmega(lnW)) > 0.0)
    assertTrue(okS(StatisticalMechanicsEngine.einsteinSolidMicrocanonicalTempK(100, 100, 1e-21)) > 0.0)

    // Discrete canonical ensemble: verify normalization and fluctuation relation Var(E) = k_B T^2 C_V
    val levels = listOf(EnergyLevel(0.0, 1.0), EnergyLevel(1e-21, 2.0), EnergyLevel(3e-21, 1.0))
    val canon = okS(StatisticalMechanicsEngine.canonicalEnsemble(levels, 200.0))
    assertEquals(1.0, canon.probabilities.sum(), 1e-12)
    assertEquals(kb * 200.0 * 200.0 * canon.heatCapacityCvJPerK, canon.energyVarianceJ2, 1e-48)

    // Quantum harmonic oscillator: zero-point energy at low T, Dulong-Petit C_V -> k_B at high T
    val omega = 1e13
    val qhoLow = okS(StatisticalMechanicsEngine.harmonicOscillator1D(omega, 1.0))
    val qhoHigh = okS(StatisticalMechanicsEngine.harmonicOscillator1D(omega, 1e5))
    assertEquals(0.5 * hbar * omega, qhoLow.meanEnergyJ, 1e-26)
    assertEquals(kb, qhoHigh.heatCapacityCvJPerK, 1e-4 * kb)

    // Grand canonical ensemble normalization & non-negative variance
    val gc = okS(
      StatisticalMechanicsEngine.grandCanonicalEnsemble(
        listOf(GrandCanonicalState(0.0, 0.0), GrandCanonicalState(1e-21, 1.0), GrandCanonicalState(2.2e-21, 2.0)),
        temperatureK = 300.0,
        chemicalPotentialJ = 0.5e-21,
      ),
    )
    assertEquals(1.0, gc.probabilities.sum(), 1e-12)
    assertTrue(gc.meanParticleNumber > 0.0 && gc.particleVariance > 0.0)

    // Chemical potential root-solving for fermions and bosons recovers exact target N
    val spec = listOf(EnergyLevel(0.0, 2.0), EnergyLevel(2e-21, 2.0), EnergyLevel(4e-21, 2.0))
    val muF = okS(StatisticalMechanicsEngine.solveDiscreteChemicalPotential(spec, 3.0, 300.0, isFermion = true))
    assertEquals(2e-21, muF, 1e-26) // Exact particle-hole symmetry midpoint!
    val muB = okS(StatisticalMechanicsEngine.solveDiscreteChemicalPotential(spec, 2.5, 300.0, isFermion = false))
    assertTrue(muB < 0.0)

    // Classical limit convergence: E - μ >> k_B T => n_FD ≈ n_BE ≈ n_MB
    val occ = okS(StatisticalMechanicsEngine.compareQuantumOccupancies(energyJ = 20.0 * kb * 300.0, chemicalPotentialJ = 0.0, temperatureK = 300.0))
    assertEquals(occ.boltzmannLimit, occ.fermiDirac, occ.boltzmannLimit * 1e-7)
    assertEquals(occ.boltzmannLimit, occ.boseEinstein!!, occ.boltzmannLimit * 1e-7)

    // Planck integral ∫_0^∞ x³/(e^x - 1) dx = π⁴ / 15
    val planckInt = okS(StatisticalMechanicsEngine.integratePlanckDimensionless(45.0))
    assertEquals(PI.pow(4) / 15.0, planckInt, 1e-7)

    // Degenerate Fermi gas identity P = (2/5) n E_F and 3D DOS scaling
    val fg = okS(StatisticalMechanicsEngine.degenerateFermiGas3D(1e29, temperatureK = 300.0))
    assertEquals(0.4 * fg.numberDensityM3 * fg.fermiEnergyJ, fg.degeneracyPressurePa, 1e-6 * fg.degeneracyPressurePa)
    assertTrue(fg.sommerfeldCvPerVolumeAtT!! > 0.0)
    val dos1 = okS(StatisticalMechanicsEngine.freeParticleDensityOfStates(1e-19, PhysicalConstants.ELECTRON_MASS_KG, 2.0, SpatialDimension.D3))
    val dos4 = okS(StatisticalMechanicsEngine.freeParticleDensityOfStates(4e-19, PhysicalConstants.ELECTRON_MASS_KG, 2.0, SpatialDimension.D3))
    assertEquals(2.0, dos4 / dos1, 1e-12)
  }

  @Test
  fun statMech_isingBrownianLangevinQuantumOttoInfoAndBridge() {
    // Mean-field Landau: below Tc spontaneous symmetry breaking, above Tc m = 0
    val lfLow = okS(StatisticalMechanicsEngine.landauMeanField(0.75, 1.0, a0 = 1.0, b = 1.0))
    val lfHigh = okS(StatisticalMechanicsEngine.landauMeanField(1.5, 1.0, a0 = 1.0, b = 1.0))
    assertEquals(sqrt(0.125), lfLow.equilibriumOrderParameter, 1e-12)
    assertEquals(0.0, lfHigh.equilibriumOrderParameter, 1e-12)

    // Exact 1D Ising h = 0 free energy f = -k_B T ln(2 cosh(βJ))
    val j = 1e-21
    val t = 200.0
    val i1 = okS(StatisticalMechanicsEngine.ising1DExact(j, 0.0, t))
    assertEquals(-kb * t * ln(2.0 * cosh(j / (kb * t))), i1.freeEnergyPerSpinJ, 1e-32)
    assertEquals(0.0, i1.magnetizationPerSpin, 1e-12)

    // Deterministic 2D Ising Metropolis reproducibility & ordered phase
    val r1 = okS(StatisticalMechanicsEngine.ising2DMetropolis(8, 1.5e-21, 100.0, equilibrationSweeps = 100, measurementSweeps = 100, seed = 123L))
    val r2 = okS(StatisticalMechanicsEngine.ising2DMetropolis(8, 1.5e-21, 100.0, equilibrationSweeps = 100, measurementSweeps = 100, seed = 123L))
    assertEquals(r1.meanEnergyPerSpinJ, r2.meanEnergyPerSpinJ, 0.0)
    assertTrue(r1.meanAbsMagnetizationPerSpin > 0.85)
    assertTrue(r1.equivalentLatticeGasDensity in 0.0..1.0)

    // Brownian FDT & Langevin OU velocity variance convergence
    val br = okS(StatisticalMechanicsEngine.brownianSummary(300.0, 1e-8, 2.0, dimensions = 3, particleMassKg = 1e-14))
    assertEquals(6.0 * br.diffusionCoeffM2PerS * 2.0, br.meanSquareDisplacementAtTM2, 1e-30)
    val lang = okS(StatisticalMechanicsEngine.simulateLangevin1D(1e-18, 1e-9, 300.0, 1e-10, 40_000, seed = 99L))
    assertTrue(abs(lang.sampleVelocityVarianceM2PerS2 - lang.theoreticalVelocityVarianceM2PerS2) / lang.theoreticalVelocityVarianceM2PerS2 < 0.15)

    // Quantum Otto engine obeys Carnot bound
    val qo = okS(StatisticalMechanicsEngine.twoLevelQuantumOtto(1e12, 2e12, 100.0, 400.0))
    assertEquals(0.5, qo.efficiency, 1e-12)
    assertTrue(qo.netWorkBySystemJ > 0.0 && qo.efficiency < qo.carnotUpperBound)

    // Information entropy, KL divergence & Landauer limit
    val hUniform = okS(StatisticalMechanicsEngine.shannonEntropyNats(doubleArrayOf(0.5, 0.5)))
    assertEquals(ln(2.0), hUniform, 1e-12)
    assertEquals(okS(StatisticalMechanicsEngine.landauerMinimumHeatJ(300.0)), 300.0 * okS(StatisticalMechanicsEngine.gibbsEntropyJPerK(doubleArrayOf(0.5, 0.5))), 1e-32)
    assertTrue(okS(StatisticalMechanicsEngine.klDivergenceNats(doubleArrayOf(0.7, 0.3), doubleArrayOf(0.5, 0.5))) > 0.0)
    assertTrue(okS(StatisticalMechanicsEngine.entropyProductionRate(doubleArrayOf(2.0, 3.0), doubleArrayOf(0.5, 0.4))) > 0.0)

    // Statistical-to-macroscopic ideal-gas bridge (Helium-4, 1 mol, 1 m³, 300 K)
    val bridge = okS(StatisticalMechanicsEngine.bridgeIdealGasToMacro(1.0, 0.0040026, 1.0, 300.0))
    assertTrue(bridge.statistical.isClassicalRegime)
    assertTrue(bridge.pressureRelativeError < 1e-12)
    assertTrue(bridge.energyRelativeError < 1e-12)
    assertTrue(bridge.helmholtzRelativeError < 1e-12)
    assertEquals(0.0, bridge.entropyDifferenceJPerK, 1e-12)
    assertNotNull(bridge.macroscopicPotentials)
    assertFalse(bridge.statistical.entropyJPerK.isNaN())
  }
}
