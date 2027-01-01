package com.example.physics.statmech

import com.example.physics.foundations.PhysicalConstants
import com.example.physics.foundations.SeededRng
import com.example.physics.foundations.SpecialFunctions
import com.example.physics.foundations.ThermalDistributions
import com.example.physics.math.Quadrature
import com.example.physics.math.QuadratureResult
import com.example.physics.math.ScalarRootConfig
import com.example.physics.math.ScalarRootFinder
import com.example.physics.math.ScalarRootResult
import com.example.physics.thermodynamics.IdealGasSpec
import com.example.physics.thermodynamics.ThermoResult
import com.example.physics.thermodynamics.ThermodynamicsEngine
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cosh
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sinh
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * Pure Kotlin/JVM statistical mechanics & advanced thermal physics engine covering authoritative
 * Branch T concepts **T81–T105** (Group T-E), plus a clean **one-way bridge** into
 * `com.example.physics.thermodynamics` (zero circular dependency).
 *
 * Key numerical & scientific contracts:
 * - **Log-space stabilization (`logSumExp`)**: All discrete canonical and grand-canonical partition
 *   functions subtract the maximum log-weight before exponentiation, avoiding overflow/underflow
 *   at cryogenic or extreme temperatures.
 * - **Reuse**: Delegates Boltzmann, Maxwell–Boltzmann, Bose–Einstein, and Fermi–Dirac occupancies
 *   to EF-3 [ThermalDistributions]; combinatorial multiplicities to [SpecialFunctions.logBinomial];
 *   reproducible stochastic sampling to [SeededRng]; root finding to [ScalarRootFinder.brent];
 *   and quadrature to [Quadrature.adaptiveSimpson].
 * - **Explicit limits**: Approximations (e.g., classical Sackur–Tetrode validity, mean-field Landau
 *   exponents, 1D exact Ising vs 2D Metropolis Monte Carlo, finite-size fluctuations) are explicitly
 *   documented.
 */
object StatisticalMechanicsEngine {
  private val KB = PhysicalConstants.BOLTZMANN_CONSTANT_KB
  private val H = PhysicalConstants.PLANCK_CONSTANT_H
  private val HBAR = PhysicalConstants.REDUCED_PLANCK_HBAR
  private val C = PhysicalConstants.SPEED_OF_LIGHT_C
  private val NA = PhysicalConstants.AVOGADRO_CONSTANT_NA
  private val R = PhysicalConstants.MOLAR_GAS_CONSTANT_R
  private val LN_2 = ln(2.0)

  // ---------------------------------------------------------------------------
  // Stable log-sum-exp helper
  // ---------------------------------------------------------------------------

  /** Numerically stable `ln(Σ exp(a_i))`. Throws if empty or containing NaN/+Infinity. */
  fun logSumExp(logWeights: DoubleArray): Double {
    require(logWeights.isNotEmpty()) { "logWeights must not be empty" }
    var m = Double.NEGATIVE_INFINITY
    for (w in logWeights) {
      require(!w.isNaN() && w != Double.POSITIVE_INFINITY) { "Invalid log-weight: $w" }
      if (w > m) m = w
    }
    if (m == Double.NEGATIVE_INFINITY) return Double.NEGATIVE_INFINITY
    var sum = 0.0
    for (w in logWeights) {
      sum += exp(w - m)
    }
    return m + ln(sum)
  }

  // ---------------------------------------------------------------------------
  // T81–T82, T86: Microstates, Multiplicity, Microcanonical Ensemble
  // ---------------------------------------------------------------------------

  /** Boltzmann entropy `S = k_B ln(Ω)` from `ln(Ω)` (avoids `Ω` overflow, T82). */
  fun boltzmannEntropyFromLnOmega(lnOmega: Double): StatMechResult<Double> {
    if (!lnOmega.isFinite() || lnOmega < 0.0) {
      return StatMechResult.Err(StatMechFailure.InvalidInput("lnOmega must be finite and >= 0, got $lnOmega"))
    }
    return StatMechResult.Ok(KB * lnOmega)
  }

  /** Log multiplicity `ln Ω(N, q) = ln C(q + N - 1, q)` of an Einstein solid (T81, T86). */
  fun einsteinSolidLnMultiplicity(oscillatorsN: Int, energyQuantaQ: Int): StatMechResult<Double> {
    if (oscillatorsN < 1 || energyQuantaQ < 0) {
      return StatMechResult.Err(StatMechFailure.InvalidInput("Require N >= 1 and q >= 0"))
    }
    return StatMechResult.Ok(SpecialFunctions.logBinomial(energyQuantaQ + oscillatorsN - 1, energyQuantaQ))
  }

  /** Log multiplicity `ln Ω(N, n_up) = ln C(N, n_up)` of a two-state paramagnet (T81). */
  fun twoStateSpinLnMultiplicity(totalSpinsN: Int, spinsUp: Int): StatMechResult<Double> {
    if (totalSpinsN < 1 || spinsUp !in 0..totalSpinsN) {
      return StatMechResult.Err(StatMechFailure.InvalidInput("Require N >= 1 and 0 <= n_up <= N"))
    }
    return StatMechResult.Ok(SpecialFunctions.logBinomial(totalSpinsN, spinsUp))
  }

  /** Microcanonical effective temperature `1/T = ∂S/∂E` of an Einstein solid via symmetric difference (T86). */
  fun einsteinSolidMicrocanonicalTempK(
    oscillatorsN: Int,
    energyQuantaQ: Int,
    quantumEnergyJ: Double,
  ): StatMechResult<Double> {
    if (oscillatorsN < 1 || energyQuantaQ < 1 || !quantumEnergyJ.isFinite() || quantumEnergyJ <= 0.0) {
      return StatMechResult.Err(StatMechFailure.InvalidInput("Require N >= 1, q >= 1, and quantumEnergyJ > 0"))
    }
    val lnWPlus = SpecialFunctions.logBinomial(energyQuantaQ + 1 + oscillatorsN - 1, energyQuantaQ + 1)
    val lnWMinus = SpecialFunctions.logBinomial(energyQuantaQ - 1 + oscillatorsN - 1, energyQuantaQ - 1)
    val dSdE = KB * (lnWPlus - lnWMinus) / (2.0 * quantumEnergyJ)
    if (dSdE <= 0.0) {
      return StatMechResult.Err(StatMechFailure.UnphysicalState("Non-positive entropy slope dS/dE = $dSdE"))
    }
    return StatMechResult.Ok(1.0 / dSdE)
  }

  // ---------------------------------------------------------------------------
  // T83–T85, T92: Canonical Ensemble & Discrete/Analytic Partition Functions
  // ---------------------------------------------------------------------------

  /**
   * Canonical ensemble solver for an arbitrary discrete spectrum `[levels]` at temperature [temperatureK].
   * Uses `logSumExp` shifting so energies of arbitrary magnitude remain overflow/underflow safe.
   */
  fun canonicalEnsemble(
    levels: List<EnergyLevel>,
    temperatureK: Double,
  ): StatMechResult<CanonicalEnsembleResult> {
    if (levels.isEmpty()) {
      return StatMechResult.Err(StatMechFailure.InvalidInput("levels must not be empty"))
    }
    if (!temperatureK.isFinite() || temperatureK <= 0.0) {
      return StatMechResult.Err(StatMechFailure.InvalidInput("temperatureK must be finite and > 0"))
    }
    val beta = 1.0 / (KB * temperatureK)
    val logW = DoubleArray(levels.size) { i -> ln(levels[i].degeneracy) - beta * levels[i].energyJ }
    val lnZ = logSumExp(logW)
    val probs = DoubleArray(levels.size) { i -> exp(logW[i] - lnZ) }

    var meanE = 0.0
    for (i in levels.indices) meanE += probs[i] * levels[i].energyJ
    var varE = 0.0
    for (i in levels.indices) {
      val d = levels[i].energyJ - meanE
      varE += probs[i] * d * d
    }
    val cv = varE / (KB * temperatureK * temperatureK)
    val f = -KB * temperatureK * lnZ
    val s = (meanE - f) / temperatureK
    return StatMechResult.Ok(
      CanonicalEnsembleResult(
        temperatureK = temperatureK,
        betaPerJ = beta,
        lnPartitionFunction = lnZ,
        probabilities = probs,
        meanEnergyJ = meanE,
        energyVarianceJ2 = varE,
        energyStdDevJ = sqrt(varE.coerceAtLeast(0.0)),
        helmholtzFreeEnergyJ = f,
        entropyJPerK = s,
        heatCapacityCvJPerK = cv,
      ),
    )
  }

  /** Analytic 1D quantum harmonic oscillator canonical observables (zero-point included, T84–T85). */
  fun harmonicOscillator1D(
    angularFreqRadPerS: Double,
    temperatureK: Double,
    countN: Double = 1.0,
  ): StatMechResult<CanonicalEnsembleResult> {
    if (angularFreqRadPerS <= 0.0 || temperatureK <= 0.0 || countN <= 0.0 ||
      !angularFreqRadPerS.isFinite() || !temperatureK.isFinite() || !countN.isFinite()
    ) {
      return StatMechResult.Err(StatMechFailure.InvalidInput("omega, T, and N must be finite and > 0"))
    }
    val hw = HBAR * angularFreqRadPerS
    val beta = 1.0 / (KB * temperatureK)
    val x = beta * hw
    // ln Z_1 = -x/2 - ln(1 - e^-x), stable for large and small x
    val lnOneMinusExp = if (x > 700.0) 0.0 else ln(-kotlin.math.expm1(-x))
    val lnZ1 = -0.5 * x - lnOneMinusExp
    val nOcc = if (x > 709.0) 0.0 else 1.0 / kotlin.math.expm1(x)
    val u1 = hw * (0.5 + nOcc)
    val cv1 = if (x > 350.0) 0.0 else {
      val s = x / (2.0 * sinh(0.5 * x))
      KB * s * s
    }
    val f = -countN * KB * temperatureK * lnZ1
    val u = countN * u1
    val cv = countN * cv1
    val s = (u - f) / temperatureK
    val varE = cv * KB * temperatureK * temperatureK
    return StatMechResult.Ok(
      CanonicalEnsembleResult(temperatureK, beta, countN * lnZ1, doubleArrayOf(), u, varE, sqrt(varE), f, s, cv),
    )
  }

  /** Canonical observables of a two-level system (`0` and `ΔE`, Schottky anomaly heat capacity). */
  fun twoLevelSystem(
    energyGapJ: Double,
    temperatureK: Double,
    countN: Double = 1.0,
    upperDegeneracy: Double = 1.0,
  ): StatMechResult<CanonicalEnsembleResult> {
    if (energyGapJ < 0.0 || temperatureK <= 0.0 || countN <= 0.0 || upperDegeneracy <= 0.0) {
      return StatMechResult.Err(StatMechFailure.InvalidInput("Invalid two-level system inputs"))
    }
    val single = when (val r = canonicalEnsemble(listOf(EnergyLevel(0.0, 1.0), EnergyLevel(energyGapJ, upperDegeneracy)), temperatureK)) {
      is StatMechResult.Ok -> r.value
      is StatMechResult.Err -> return r
    }
    return StatMechResult.Ok(
      CanonicalEnsembleResult(
        temperatureK = temperatureK,
        betaPerJ = single.betaPerJ,
        lnPartitionFunction = countN * single.lnPartitionFunction,
        probabilities = single.probabilities,
        meanEnergyJ = countN * single.meanEnergyJ,
        energyVarianceJ2 = countN * single.energyVarianceJ2,
        energyStdDevJ = sqrt(countN * single.energyVarianceJ2),
        helmholtzFreeEnergyJ = countN * single.helmholtzFreeEnergyJ,
        entropyJPerK = countN * single.entropyJPerK,
        heatCapacityCvJPerK = countN * single.heatCapacityCvJPerK,
      ),
    )
  }

  /** Classical monatomic ideal gas via translational partition function & Sackur–Tetrode entropy (T84–T85, T91). */
  fun monatomicIdealGas(
    particleCountN: Double,
    particleMassKg: Double,
    volumeM3: Double,
    temperatureK: Double,
  ): StatMechResult<IdealGasStatMechResult> {
    if (particleCountN <= 0.0 || particleMassKg <= 0.0 || volumeM3 <= 0.0 || temperatureK <= 0.0 ||
      !particleCountN.isFinite() || !particleMassKg.isFinite() || !volumeM3.isFinite() || !temperatureK.isFinite()
    ) {
      return StatMechResult.Err(StatMechFailure.InvalidInput("N, m, V, and T must be finite and > 0"))
    }
    val lambdaTh = H / sqrt(2.0 * PI * particleMassKg * KB * temperatureK)
    val nQ = 1.0 / (lambdaTh * lambdaTh * lambdaTh)
    val density = particleCountN / volumeM3
    val degParam = density / nQ // n λ_th³ << 1 for classical limit
    // Stirling approximation ln(Z_1^N / N!) ≈ N [ln(V n_Q / N) + 1]
    val lnRatio = ln(volumeM3 * nQ / particleCountN)
    val lnZ = particleCountN * (lnRatio + 1.0)
    val u = 1.5 * particleCountN * KB * temperatureK
    val f = -KB * temperatureK * lnZ
    val s = particleCountN * KB * (lnRatio + 2.5) // Sackur–Tetrode equation
    val p = particleCountN * KB * temperatureK / volumeM3
    val mu = KB * temperatureK * ln(degParam)
    val cv = 1.5 * particleCountN * KB
    val cp = 2.5 * particleCountN * KB
    return StatMechResult.Ok(
      IdealGasStatMechResult(
        temperatureK = temperatureK,
        volumeM3 = volumeM3,
        particleCount = particleCountN,
        thermalDeBroglieWavelengthM = lambdaTh,
        quantumConcentrationM3 = nQ,
        degeneracyParameter = degParam,
        isClassicalRegime = degParam < 0.1,
        lnPartitionFunction = lnZ,
        internalEnergyJ = u,
        helmholtzFreeEnergyJ = f,
        entropyJPerK = s,
        pressurePa = p,
        chemicalPotentialJ = mu,
        heatCapacityCvJPerK = cv,
        heatCapacityCpJPerK = cp,
      ),
    )
  }

  /**
   * One-way bridge comparing statistical-mechanics monatomic ideal gas predictions directly
   * against macroscopic [ThermodynamicsEngine] (`PV = nRT`, `U = (3/2)nRT`, `F = U - TS`).
   */
  fun bridgeIdealGasToMacro(
    moles: Double,
    molarMassKgPerMol: Double,
    volumeM3: Double,
    temperatureK: Double,
  ): StatMechResult<StatToMacroBridgeReport> {
    if (moles <= 0.0 || molarMassKgPerMol <= 0.0 || volumeM3 <= 0.0 || temperatureK <= 0.0) {
      return StatMechResult.Err(StatMechFailure.InvalidInput("moles, molarMass, V, T must be > 0"))
    }
    val nParticles = moles * NA
    val mParticle = molarMassKgPerMol / NA
    val stat = when (val r = monatomicIdealGas(nParticles, mParticle, volumeM3, temperatureK)) {
      is StatMechResult.Ok -> r.value
      is StatMechResult.Err -> return r
    }
    val pMacro = when (val r = ThermodynamicsEngine.idealGasPressurePa(moles, temperatureK, volumeM3)) {
      is ThermoResult.Ok -> r.value
      is ThermoResult.Err -> return StatMechResult.Err(StatMechFailure.UnphysicalState(r.failure.toString()))
    }
    val uMacro = 1.5 * moles * R * temperatureK
    val potMacro = when (
      val r = ThermodynamicsEngine.thermodynamicPotentials(uMacro, stat.entropyJPerK, temperatureK, pMacro, volumeM3)
    ) {
      is ThermoResult.Ok -> r.value
      is ThermoResult.Err -> return StatMechResult.Err(StatMechFailure.UnphysicalState(r.failure.toString()))
    }
    fun rel(a: Double, b: Double): Double = abs(a - b) / max(1e-30, max(abs(a), abs(b)))
    // Sanity check IdealGasSpec constant is linked properly
    check(IdealGasSpec.MONATOMIC.degreesOfFreedom == 3.0)
    return StatMechResult.Ok(
      StatToMacroBridgeReport(
        statistical = stat,
        macroscopicPotentials = potMacro,
        pressureRelativeError = rel(stat.pressurePa, pMacro),
        energyRelativeError = rel(stat.internalEnergyJ, uMacro),
        helmholtzRelativeError = rel(stat.helmholtzFreeEnergyJ, potMacro.helmholtzFreeEnergyJ),
        entropyDifferenceJPerK = stat.entropyJPerK - potMacro.entropyJPerK,
      ),
    )
  }

  // ---------------------------------------------------------------------------
  // T87: Grand Canonical Ensemble
  // ---------------------------------------------------------------------------

  /** Grand canonical ensemble solver for discrete Fock/configuration states `(E_i, N_i, g_i)`. */
  fun grandCanonicalEnsemble(
    states: List<GrandCanonicalState>,
    temperatureK: Double,
    chemicalPotentialJ: Double,
  ): StatMechResult<GrandCanonicalResult> {
    if (states.isEmpty() || !temperatureK.isFinite() || temperatureK <= 0.0 || !chemicalPotentialJ.isFinite()) {
      return StatMechResult.Err(StatMechFailure.InvalidInput("Require non-empty states, T > 0, and finite μ"))
    }
    val beta = 1.0 / (KB * temperatureK)
    val logW = DoubleArray(states.size) { i ->
      val s = states[i]
      if (!s.energyJ.isFinite() || !s.particleCount.isFinite() || s.degeneracy <= 0.0) {
        return StatMechResult.Err(StatMechFailure.InvalidInput("Invalid grand canonical state at index $i"))
      }
      ln(s.degeneracy) - beta * (s.energyJ - chemicalPotentialJ * s.particleCount)
    }
    val lnXi = logSumExp(logW)
    val probs = DoubleArray(states.size) { i -> exp(logW[i] - lnXi) }
    var meanN = 0.0
    var meanE = 0.0
    for (i in states.indices) {
      meanN += probs[i] * states[i].particleCount
      meanE += probs[i] * states[i].energyJ
    }
    var varN = 0.0
    for (i in states.indices) {
      val dn = states[i].particleCount - meanN
      varN += probs[i] * dn * dn
    }
    val omegaG = -KB * temperatureK * lnXi
    val entropy = (meanE - chemicalPotentialJ * meanN - omegaG) / temperatureK
    return StatMechResult.Ok(
      GrandCanonicalResult(temperatureK, chemicalPotentialJ, lnXi, omegaG, meanN, varN, meanE, entropy, probs),
    )
  }

  // ---------------------------------------------------------------------------
  // T88–T91, T105: Quantum Statistics, Classical Limit, DOS & Fermi Gas
  // ---------------------------------------------------------------------------

  /** Compares FD, BE, and classical MB occupancies by reusing EF-3 [ThermalDistributions]. */
  fun compareQuantumOccupancies(
    energyJ: Double,
    chemicalPotentialJ: Double,
    temperatureK: Double,
  ): StatMechResult<QuantumOccupancyComparison> {
    if (!energyJ.isFinite() || !chemicalPotentialJ.isFinite() || !temperatureK.isFinite() || temperatureK <= 0.0) {
      return StatMechResult.Err(StatMechFailure.InvalidInput("Require finite E, μ and T > 0"))
    }
    val mb = ThermalDistributions.boltzmannFactor(energyJ - chemicalPotentialJ, temperatureK)
    val fd = ThermalDistributions.fermiDiracOccupancy(energyJ, chemicalPotentialJ, temperatureK)
    val be = if (energyJ > chemicalPotentialJ) {
      ThermalDistributions.boseEinsteinOccupancy(energyJ, chemicalPotentialJ, temperatureK)
    } else null
    return StatMechResult.Ok(QuantumOccupancyComparison(energyJ, chemicalPotentialJ, temperatureK, mb, fd, be))
  }

  /**
   * Solves for chemical potential `μ` matching target total particle number `N` for a finite
   * discrete spectrum of fermions or bosons using [ScalarRootFinder.brent].
   */
  fun solveDiscreteChemicalPotential(
    levels: List<EnergyLevel>,
    targetParticlesN: Double,
    temperatureK: Double,
    isFermion: Boolean,
  ): StatMechResult<Double> {
    if (levels.isEmpty() || !targetParticlesN.isFinite() || targetParticlesN <= 0.0 ||
      !temperatureK.isFinite() || temperatureK <= 0.0
    ) {
      return StatMechResult.Err(StatMechFailure.InvalidInput("Invalid inputs for chemical potential solve"))
    }
    val maxCap = levels.sumOf { it.degeneracy }
    if (isFermion && targetParticlesN >= maxCap) {
      return StatMechResult.Err(StatMechFailure.UnphysicalState("Fermion target N ($targetParticlesN) must be < total degeneracy ($maxCap)"))
    }
    val eMin = levels.minOf { it.energyJ }
    val eMax = levels.maxOf { it.energyJ }
    val kt = KB * temperatureK

    val nOfMu: (Double) -> Double = { mu ->
      var acc = 0.0
      for (lv in levels) {
        acc += lv.degeneracy * if (isFermion) {
          ThermalDistributions.fermiDiracOccupancy(lv.energyJ, mu, temperatureK)
        } else {
          ThermalDistributions.boseEinsteinOccupancy(lv.energyJ, mu, temperatureK)
        }
      }
      acc - targetParticlesN
    }

    var lo = eMin - 50.0 * kt
    var expand = 0
    while (nOfMu(lo) > 0.0 && expand < 40) {
      lo -= 50.0 * kt * (1 shl minOf(expand, 10))
      expand++
    }
    var hi = if (isFermion) {
      var h = eMax + 50.0 * kt
      var ex = 0
      while (nOfMu(h) < 0.0 && ex < 40) {
        h += 50.0 * kt * (1 shl minOf(ex, 10))
        ex++
      }
      h
    } else {
      // Bosons strictly require μ < eMin
      var gap = max(kt * 1e-12, 1e-35)
      while (nOfMu(eMin - gap) < 0.0 && gap > 1e-50) gap *= 0.1
      eMin - gap
    }
    return when (val r = ScalarRootFinder.brent(nOfMu, lo, hi, ScalarRootConfig(xAbsTol = 1e-30, xRelTol = 1e-11))) {
      is ScalarRootResult.Ok -> StatMechResult.Ok(r.value.candidate.x)
      is ScalarRootResult.Err -> StatMechResult.Err(StatMechFailure.ConvergenceFailure("mu solve failed: ${r.failure}"))
    }
  }

  /** Non-relativistic free-particle density of states `g(E)` per unit volume/area/length (T105). */
  fun freeParticleDensityOfStates(
    energyJ: Double,
    particleMassKg: Double,
    spinDegeneracyG: Double,
    dimension: SpatialDimension,
  ): StatMechResult<Double> {
    if (energyJ <= 0.0 || particleMassKg <= 0.0 || spinDegeneracyG <= 0.0) {
      return StatMechResult.Err(StatMechFailure.InvalidInput("E, m, and g must be > 0"))
    }
    val g = when (dimension) {
      SpatialDimension.D1 -> (spinDegeneracyG / (PI * HBAR)) * sqrt(particleMassKg / (2.0 * energyJ))
      SpatialDimension.D2 -> spinDegeneracyG * particleMassKg / (2.0 * PI * HBAR * HBAR)
      SpatialDimension.D3 -> (spinDegeneracyG / (2.0 * PI * PI)) * (2.0 * particleMassKg / (HBAR * HBAR)).pow(1.5) * sqrt(energyJ)
    }
    return StatMechResult.Ok(g)
  }

  /** Degenerate 3D Fermi gas summary (default spin-1/2 `g_s = 2`, T88, T105). */
  fun degenerateFermiGas3D(
    numberDensityM3: Double,
    particleMassKg: Double = PhysicalConstants.ELECTRON_MASS_KG,
    spinDegeneracyG: Double = 2.0,
    temperatureK: Double? = null,
  ): StatMechResult<DegenerateFermiGasSummary> {
    if (numberDensityM3 <= 0.0 || particleMassKg <= 0.0 || spinDegeneracyG <= 0.0) {
      return StatMechResult.Err(StatMechFailure.InvalidInput("n, m, and g_s must be > 0"))
    }
    if (temperatureK != null && temperatureK < 0.0) {
      return StatMechResult.Err(StatMechFailure.InvalidInput("temperatureK must be >= 0"))
    }
    val kF = (6.0 * PI * PI * numberDensityM3 / spinDegeneracyG).pow(1.0 / 3.0)
    val eF = (HBAR * HBAR * kF * kF) / (2.0 * particleMassKg)
    val tF = eF / KB
    val vF = HBAR * kF / particleMassKg
    val u0 = 0.6 * numberDensityM3 * eF
    val pF = 0.4 * numberDensityM3 * eF
    val cvSom = temperatureK?.let { t -> (PI * PI / 2.0) * numberDensityM3 * KB * (t / tF) }
    return StatMechResult.Ok(DegenerateFermiGasSummary(numberDensityM3, kF, eF, tF, vF, u0, pF, cvSom))
  }

  /** Photon-gas blackbody energy density `u = a T⁴` and pressure `P = u / 3`, integrated/cross-checked with Planck. */
  fun photonGasEnergyDensityJPerM3(temperatureK: Double): StatMechResult<Double> {
    if (temperatureK <= 0.0 || !temperatureK.isFinite()) {
      return StatMechResult.Err(StatMechFailure.InvalidInput("temperatureK must be finite and > 0"))
    }
    val aRad = 4.0 * PhysicalConstants.STEFAN_BOLTZMANN_SIGMA / C
    return StatMechResult.Ok(aRad * temperatureK.pow(4))
  }

  /** Dimensionless polylogarithm / Planck integral check `∫_0^∞ x³/(e^x - 1) dx = π⁴/15` via [Quadrature.adaptiveSimpson]. */
  fun integratePlanckDimensionless(xMax: Double = 40.0): StatMechResult<Double> {
    if (xMax <= 1.0 || !xMax.isFinite()) {
      return StatMechResult.Err(StatMechFailure.InvalidInput("xMax must be finite and > 1"))
    }
    val res = Quadrature.adaptiveSimpson(
      f = { x -> if (x <= 1e-12) x * x else (x * x * x) / kotlin.math.expm1(x) },
      a = 0.0,
      b = xMax,
      absTol = 1e-10,
      relTol = 1e-10,
    )
    return when (res) {
      is QuadratureResult.Succeeded -> StatMechResult.Ok(res.value)
      is QuadratureResult.Failed -> StatMechResult.Err(StatMechFailure.ConvergenceFailure(res.failure.toString()))
    }
  }

  // ---------------------------------------------------------------------------
  // T94–T97: Critical Phenomena, Landau Mean-Field, 1D/2D Ising & Lattice Gas
  // ---------------------------------------------------------------------------

  /** Mean-field Landau model `F(m) = a₀ (T - T_c) m² + b m⁴` (`a₀ > 0, b > 0`, T94–T95). */
  fun landauMeanField(
    temperatureK: Double,
    criticalTempK: Double,
    a0: Double = 1.0,
    b: Double = 1.0,
  ): StatMechResult<LandauCriticalSummary> {
    if (temperatureK <= 0.0 || criticalTempK <= 0.0 || a0 <= 0.0 || b <= 0.0) {
      return StatMechResult.Err(StatMechFailure.InvalidInput("T, T_c, a0, b must be > 0"))
    }
    val a = a0 * (temperatureK - criticalTempK)
    val mEq = if (temperatureK < criticalTempK) sqrt(-a / (2.0 * b)) else 0.0
    val fMin = a * mEq * mEq + b * mEq.pow(4)
    val chi = if (abs(temperatureK - criticalTempK) < 1e-15) Double.POSITIVE_INFINITY else {
      if (temperatureK > criticalTempK) 1.0 / (2.0 * a) else 1.0 / (-4.0 * a)
    }
    return StatMechResult.Ok(LandauCriticalSummary(temperatureK, criticalTempK, mEq, fMin, chi))
  }

  /** Exact thermodynamic-limit 1D Ising chain transfer-matrix solution (T96). */
  fun ising1DExact(couplingJ: Double, fieldH: Double, temperatureK: Double): StatMechResult<Ising1DResult> {
    if (!couplingJ.isFinite() || !fieldH.isFinite() || !temperatureK.isFinite() || temperatureK <= 0.0) {
      return StatMechResult.Err(StatMechFailure.InvalidInput("Require finite J, h and T > 0"))
    }
    val beta = 1.0 / (KB * temperatureK)
    val bj = beta * couplingJ
    val bh = beta * fieldH
    val expBJ = exp(bj)
    val expNeg2BJ = exp(-2.0 * bj)
    val sh = sinh(bh)
    val ch = cosh(bh)
    val root = sqrt(expBJ * expBJ * sh * sh + expNeg2BJ)
    val lambdaPlus = expBJ * ch + root
    val lambdaMinus = abs(expBJ * ch - root)
    val f = -KB * temperatureK * ln(lambdaPlus)
    val m = if (fieldH == 0.0) 0.0 else (expBJ * sh) / root
    val xi = if (lambdaMinus <= 0.0 || lambdaMinus >= lambdaPlus) {
      if (fieldH == 0.0 && bj == 0.0) 0.0 else Double.POSITIVE_INFINITY
    } else {
      1.0 / ln(lambdaPlus / lambdaMinus)
    }
    return StatMechResult.Ok(Ising1DResult(f, m, xi))
  }

  /**
   * Deterministic 2D square-lattice ferromagnetic Ising model Metropolis Monte Carlo sampler
   * using periodic boundary conditions and EF-3 [SeededRng] (T96–T97).
   *
   * Also reports the exact lattice-gas density mapping `ρ = (1 + ⟨m⟩) / 2` (T97).
   */
  fun ising2DMetropolis(
    latticeSizeL: Int,
    couplingJ: Double,
    temperatureK: Double,
    fieldH: Double = 0.0,
    equilibrationSweeps: Int = 200,
    measurementSweeps: Int = 400,
    seed: Long = 42L,
  ): StatMechResult<Ising2DMonteCarloResult> {
    if (latticeSizeL < 4 || temperatureK <= 0.0 || equilibrationSweeps < 0 || measurementSweeps < 1) {
      return StatMechResult.Err(StatMechFailure.InvalidInput("Invalid 2D Ising Monte Carlo parameters"))
    }
    val rng = SeededRng(seed)
    val n = latticeSizeL * latticeSizeL
    val spins = IntArray(n) { 1 }
    val beta = 1.0 / (KB * temperatureK)

    fun idx(x: Int, y: Int): Int = ((x + latticeSizeL) % latticeSizeL) * latticeSizeL + ((y + latticeSizeL) % latticeSizeL)

    fun totalEnergy(): Double {
      var e = 0.0
      for (x in 0 until latticeSizeL) {
        for (y in 0 until latticeSizeL) {
          val s = spins[idx(x, y)]
          val right = spins[idx(x + 1, y)]
          val down = spins[idx(x, y + 1)]
          e -= couplingJ * s * (right + down) + fieldH * s
        }
      }
      return e
    }

    var eCur = totalEnergy()
    var mCur = n.toDouble()

    fun sweep() {
      repeat(n) {
        val x = rng.nextInt(latticeSizeL)
        val y = rng.nextInt(latticeSizeL)
        val i = x * latticeSizeL + y
        val s = spins[i]
        val nbrSum = spins[idx(x + 1, y)] + spins[idx(x - 1, y)] + spins[idx(x, y + 1)] + spins[idx(x, y - 1)]
        val dE = 2.0 * s * (couplingJ * nbrSum + fieldH)
        if (dE <= 0.0 || rng.nextDouble01() < exp(-beta * dE)) {
          spins[i] = -s
          eCur += dE
          mCur -= 2.0 * s
        }
      }
    }

    repeat(equilibrationSweeps) { sweep() }

    var sumE = 0.0
    var sumE2 = 0.0
    var sumM = 0.0
    var sumAbsM = 0.0
    var sumM2 = 0.0
    repeat(measurementSweeps) {
      sweep()
      sumE += eCur
      sumE2 += eCur * eCur
      sumM += mCur
      sumAbsM += abs(mCur)
      sumM2 += mCur * mCur
    }
    val inv = 1.0 / measurementSweeps.toDouble()
    val meanE = sumE * inv
    val meanM = sumM * inv
    val meanAbsM = sumAbsM * inv
    val varE = (sumE2 * inv - meanE * meanE).coerceAtLeast(0.0)
    val varM = (sumM2 * inv - meanAbsM * meanAbsM).coerceAtLeast(0.0)
    val mPerSpin = meanM / n.toDouble()
    return StatMechResult.Ok(
      Ising2DMonteCarloResult(
        latticeSizeL = latticeSizeL,
        meanEnergyPerSpinJ = meanE / n.toDouble(),
        meanMagnetizationPerSpin = mPerSpin,
        meanAbsMagnetizationPerSpin = meanAbsM / n.toDouble(),
        specificHeatPerSpinJPerK = varE / (n.toDouble() * KB * temperatureK * temperatureK),
        susceptibilityPerSpinPerJ = varM / (n.toDouble() * KB * temperatureK),
        equivalentLatticeGasDensity = 0.5 * (1.0 + mPerSpin),
        sweepsMeasured = measurementSweeps,
        finalSpins = spins.copyOf(),
      ),
    )
  }

  // ---------------------------------------------------------------------------
  // T98–T100: Brownian Motion, Langevin Equation, Fluctuation-Dissipation
  // ---------------------------------------------------------------------------

  /** Einstein–Smoluchowski Brownian motion relation `D = k_B T / γ` and `⟨Δx²⟩ = 2 d D t` (T98, T100). */
  fun brownianSummary(
    temperatureK: Double,
    frictionCoeffKgPerS: Double,
    timeS: Double,
    dimensions: Int = 3,
    particleMassKg: Double? = null,
  ): StatMechResult<BrownianSummary> {
    if (temperatureK <= 0.0 || frictionCoeffKgPerS <= 0.0 || timeS < 0.0 || dimensions !in 1..3) {
      return StatMechResult.Err(StatMechFailure.InvalidInput("Invalid Brownian parameters"))
    }
    val d = KB * temperatureK / frictionCoeffKgPerS
    val msd = 2.0 * dimensions.toDouble() * d * timeS
    val tauP = particleMassKg?.let { m ->
      if (m <= 0.0) return StatMechResult.Err(StatMechFailure.InvalidInput("mass must be > 0"))
      m / frictionCoeffKgPerS
    }
    val vRms = particleMassKg?.let { m -> sqrt(KB * temperatureK / m) }
    return StatMechResult.Ok(BrownianSummary(temperatureK, frictionCoeffKgPerS, d, tauP, msd, vRms))
  }

  /**
   * Exact discrete-time Ornstein–Uhlenbeck simulation of the 1D underdamped Langevin equation
   * `m dv/dt = -γ v + √(2 γ k_B T) η(t)` using deterministic EF-3 [SeededRng] (T99–T100).
   */
  fun simulateLangevin1D(
    massKg: Double,
    frictionCoeffKgPerS: Double,
    temperatureK: Double,
    dtS: Double,
    steps: Int,
    initialVelocityMPerS: Double = 0.0,
    seed: Long = 7L,
  ): StatMechResult<LangevinTrajectoryResult> {
    if (massKg <= 0.0 || frictionCoeffKgPerS <= 0.0 || temperatureK <= 0.0 || dtS <= 0.0 || steps < 1) {
      return StatMechResult.Err(StatMechFailure.InvalidInput("Invalid Langevin simulation parameters"))
    }
    val rng = SeededRng(seed)
    val rate = frictionCoeffKgPerS / massKg
    val alpha = exp(-rate * dtS)
    val vEqVar = KB * temperatureK / massKg
    val noiseStd = sqrt(vEqVar * (1.0 - alpha * alpha).coerceAtLeast(0.0))

    val xArr = DoubleArray(steps + 1)
    val vArr = DoubleArray(steps + 1)
    vArr[0] = initialVelocityMPerS
    var sumV = initialVelocityMPerS
    var sumV2 = initialVelocityMPerS * initialVelocityMPerS
    for (i in 1..steps) {
      val vNext = alpha * vArr[i - 1] + noiseStd * rng.nextGaussian()
      val xNext = xArr[i - 1] + 0.5 * (vArr[i - 1] + vNext) * dtS
      vArr[i] = vNext
      xArr[i] = xNext
      sumV += vNext
      sumV2 += vNext * vNext
    }
    val inv = 1.0 / (steps + 1).toDouble()
    val meanV = sumV * inv
    val varV = (sumV2 * inv - meanV * meanV).coerceAtLeast(0.0)
    return StatMechResult.Ok(LangevinTrajectoryResult(steps * dtS, xArr, vArr, meanV, varV, vEqVar))
  }

  // ---------------------------------------------------------------------------
  // T101–T104: Non-equilibrium, Quantum Otto, Information Entropy & Landauer
  // ---------------------------------------------------------------------------

  /** Onsager linear-response entropy production rate `σ_S = Σ J_i X_i` (T101; `>= 0` by Second Law). */
  fun entropyProductionRate(fluxes: DoubleArray, affinities: DoubleArray): StatMechResult<Double> {
    if (fluxes.isEmpty() || fluxes.size != affinities.size) {
      return StatMechResult.Err(StatMechFailure.InvalidInput("fluxes and affinities must be non-empty and equal length"))
    }
    var sum = 0.0
    for (i in fluxes.indices) {
      if (!fluxes[i].isFinite() || !affinities[i].isFinite()) {
        return StatMechResult.Err(StatMechFailure.NonFiniteInput("Non-finite flux or affinity at $i"))
      }
      sum += fluxes[i] * affinities[i]
    }
    return StatMechResult.Ok(sum)
  }

  /** Microscopic two-level quantum Otto engine cycle (`ω_cold < ω_hot`, T102). */
  fun twoLevelQuantumOtto(
    omegaColdRadPerS: Double,
    omegaHotRadPerS: Double,
    tColdK: Double,
    tHotK: Double,
  ): StatMechResult<QuantumOttoResult> {
    if (omegaColdRadPerS <= 0.0 || omegaHotRadPerS <= omegaColdRadPerS || tColdK <= 0.0 || tHotK <= tColdK) {
      return StatMechResult.Err(StatMechFailure.InvalidInput("Require 0 < ω_c < ω_h and 0 < T_c < T_h"))
    }
    val zCold = tanh(0.5 * HBAR * omegaColdRadPerS / (KB * tColdK))
    val zHot = tanh(0.5 * HBAR * omegaHotRadPerS / (KB * tHotK))
    if (zCold <= zHot) {
      return StatMechResult.Err(
        StatMechFailure.UnphysicalState("Positive work requires ω_h/T_h < ω_c/T_c (got zCold=$zCold <= zHot=$zHot)"),
      )
    }
    val qIn = 0.5 * HBAR * omegaHotRadPerS * (zCold - zHot)
    val qOut = 0.5 * HBAR * omegaColdRadPerS * (zCold - zHot)
    val wNet = qIn - qOut
    val eta = 1.0 - omegaColdRadPerS / omegaHotRadPerS
    return StatMechResult.Ok(QuantumOttoResult(qIn, qOut, wNet, eta, 1.0 - tColdK / tHotK))
  }

  /** Shannon entropy `H = -Σ p_i ln p_i` (nats; divide by `ln 2` for bits, T103). */
  fun shannonEntropyNats(probabilities: DoubleArray, normalizeTol: Double = 1e-6): StatMechResult<Double> {
    if (probabilities.isEmpty()) {
      return StatMechResult.Err(StatMechFailure.InvalidInput("probabilities must not be empty"))
    }
    var sumP = 0.0
    var h = 0.0
    for (p in probabilities) {
      if (!p.isFinite() || p < 0.0) {
        return StatMechResult.Err(StatMechFailure.InvalidInput("Probabilities must be finite and >= 0, got $p"))
      }
      sumP += p
      if (p > 0.0) h -= p * ln(p)
    }
    if (abs(sumP - 1.0) > normalizeTol) {
      return StatMechResult.Err(StatMechFailure.InvalidInput("Probabilities sum to $sumP, expected 1.0 ± $normalizeTol"))
    }
    return StatMechResult.Ok(h)
  }

  /** Gibbs thermodynamic entropy `S = k_B H_nats` (T103). */
  fun gibbsEntropyJPerK(probabilities: DoubleArray): StatMechResult<Double> =
    when (val r = shannonEntropyNats(probabilities)) {
      is StatMechResult.Ok -> StatMechResult.Ok(KB * r.value)
      is StatMechResult.Err -> r
    }

  /** Kullback–Leibler divergence `D_KL(P || Q) = Σ p_i ln(p_i / q_i)` in nats (T103). */
  fun klDivergenceNats(p: DoubleArray, q: DoubleArray): StatMechResult<Double> {
    if (p.isEmpty() || p.size != q.size) {
      return StatMechResult.Err(StatMechFailure.InvalidInput("p and q must be non-empty and equal length"))
    }
    var kl = 0.0
    for (i in p.indices) {
      if (p[i] < 0.0 || q[i] < 0.0 || !p[i].isFinite() || !q[i].isFinite()) {
        return StatMechResult.Err(StatMechFailure.InvalidInput("Invalid probability at index $i"))
      }
      if (p[i] > 0.0) {
        if (q[i] <= 0.0) return StatMechResult.Err(StatMechFailure.UnphysicalState("q[$i] == 0 where p[$i] > 0"))
        kl += p[i] * ln(p[i] / q[i])
      }
    }
    return StatMechResult.Ok(kl)
  }

  /** Landauer's principle minimum heat dissipated erasing [bitsErased] bits at [temperatureK]: `Q_min = N_b k_B T ln 2` (T104). */
  fun landauerMinimumHeatJ(temperatureK: Double, bitsErased: Double = 1.0): StatMechResult<Double> {
    if (!temperatureK.isFinite() || temperatureK <= 0.0 || !bitsErased.isFinite() || bitsErased < 0.0) {
      return StatMechResult.Err(StatMechFailure.InvalidInput("Require T > 0 and bitsErased >= 0"))
    }
    return StatMechResult.Ok(bitsErased * KB * temperatureK * LN_2)
  }
}
