package com.example.physics.statmech

import com.example.physics.thermodynamics.ThermodynamicPotentials

/** Explicit failure taxonomy for [StatisticalMechanicsEngine]. */
sealed interface StatMechFailure {
  data class InvalidInput(val detail: String) : StatMechFailure
  data class NonFiniteInput(val detail: String) : StatMechFailure
  data class NonFiniteOutput(val detail: String) : StatMechFailure
  data class UnphysicalState(val detail: String) : StatMechFailure
  data class ConvergenceFailure(val detail: String) : StatMechFailure
}

/** Checked result wrapper returned by [StatisticalMechanicsEngine]. */
sealed interface StatMechResult<out T> {
  data class Ok<T>(val value: T) : StatMechResult<T>
  data class Err(val failure: StatMechFailure) : StatMechResult<Nothing>
}

/** Discrete energy level with degeneracy `g_i >= 1`. */
data class EnergyLevel(
  val energyJ: Double,
  val degeneracy: Double = 1.0,
) {
  init {
    require(energyJ.isFinite()) { "energyJ must be finite, got $energyJ" }
    require(degeneracy.isFinite() && degeneracy > 0.0) { "degeneracy must be finite and > 0, got $degeneracy" }
  }
}

/** Canonical ensemble thermodynamic observables computed in log-space for overflow safety. */
data class CanonicalEnsembleResult(
  val temperatureK: Double,
  val betaPerJ: Double,
  val lnPartitionFunction: Double,
  val probabilities: DoubleArray,
  val meanEnergyJ: Double,
  val energyVarianceJ2: Double,
  val energyStdDevJ: Double,
  val helmholtzFreeEnergyJ: Double,
  val entropyJPerK: Double,
  val heatCapacityCvJPerK: Double,
)

/** Grand canonical ensemble observables for a discrete spectrum of `(E_i, N_i, g_i)` microstates. */
data class GrandCanonicalState(
  val energyJ: Double,
  val particleCount: Double,
  val degeneracy: Double = 1.0,
)

data class GrandCanonicalResult(
  val temperatureK: Double,
  val chemicalPotentialJ: Double,
  val lnGrandPartitionFunction: Double,
  val grandPotentialJ: Double,
  val meanParticleNumber: Double,
  val particleVariance: Double,
  val meanEnergyJ: Double,
  val entropyJPerK: Double,
  val probabilities: DoubleArray,
)

/** Monatomic ideal-gas statistical mechanics (Sackur–Tetrode & quantum degeneracy diagnostics). */
data class IdealGasStatMechResult(
  val temperatureK: Double,
  val volumeM3: Double,
  val particleCount: Double,
  val thermalDeBroglieWavelengthM: Double,
  val quantumConcentrationM3: Double,
  val degeneracyParameter: Double,
  val isClassicalRegime: Boolean,
  val lnPartitionFunction: Double,
  val internalEnergyJ: Double,
  val helmholtzFreeEnergyJ: Double,
  val entropyJPerK: Double,
  val pressurePa: Double,
  val chemicalPotentialJ: Double,
  val heatCapacityCvJPerK: Double,
  val heatCapacityCpJPerK: Double,
)

/** One-way bridge comparing statistical mechanics against macroscopic [ThermodynamicsEngine]. */
data class StatToMacroBridgeReport(
  val statistical: IdealGasStatMechResult,
  val macroscopicPotentials: ThermodynamicPotentials,
  val pressureRelativeError: Double,
  val energyRelativeError: Double,
  val helmholtzRelativeError: Double,
  val entropyDifferenceJPerK: Double,
)

/** Quantum statistical occupancy comparison (`n_FD`, `n_BE`, `n_MB`) at a single `(E, μ, T)`. */
data class QuantumOccupancyComparison(
  val energyJ: Double,
  val chemicalPotentialJ: Double,
  val temperatureK: Double,
  val boltzmannLimit: Double,
  val fermiDirac: Double,
  val boseEinstein: Double?,
)

/** Spatial dimensionality for free-particle density of states `g(E)` (T105). */
enum class SpatialDimension {
  D1,
  D2,
  D3,
}

/** Zero-temperature degenerate Fermi gas properties (T88, T105). */
data class DegenerateFermiGasSummary(
  val numberDensityM3: Double,
  val fermiWavevectorPerM: Double,
  val fermiEnergyJ: Double,
  val fermiTemperatureK: Double,
  val fermiVelocityMPerS: Double,
  val groundStateEnergyDensityJPerM3: Double,
  val degeneracyPressurePa: Double,
  val sommerfeldCvPerVolumeAtT: Double?,
)

/** Exact 1D Ising chain transfer-matrix result per spin (T96). */
data class Ising1DResult(
  val freeEnergyPerSpinJ: Double,
  val magnetizationPerSpin: Double,
  val correlationLengthSites: Double,
)

/** 2D square-lattice Ising Monte Carlo (Metropolis) summary + lattice-gas mapping (T96–T97). */
data class Ising2DMonteCarloResult(
  val latticeSizeL: Int,
  val meanEnergyPerSpinJ: Double,
  val meanMagnetizationPerSpin: Double,
  val meanAbsMagnetizationPerSpin: Double,
  val specificHeatPerSpinJPerK: Double,
  val susceptibilityPerSpinPerJ: Double,
  val equivalentLatticeGasDensity: Double,
  val sweepsMeasured: Int,
  val finalSpins: IntArray = IntArray(0),
)

/** Brownian motion & Langevin / fluctuation-dissipation theorem summary (T98–T100). */
data class BrownianSummary(
  val temperatureK: Double,
  val frictionCoeffKgPerS: Double,
  val diffusionCoeffM2PerS: Double,
  val momentumRelaxationTimeS: Double?,
  val meanSquareDisplacementAtTM2: Double,
  val thermalVelocityRmsMPerS: Double?,
)

/** Trajectory produced by deterministic 1D Ornstein–Uhlenbeck / Langevin simulation (T99–T100). */
data class LangevinTrajectoryResult(
  val finalTimeS: Double,
  val positionsM: DoubleArray,
  val velocitiesMPerS: DoubleArray,
  val sampleMeanVelocityMPerS: Double,
  val sampleVelocityVarianceM2PerS2: Double,
  val theoreticalVelocityVarianceM2PerS2: Double,
)

/** Mean-field Landau free energy and critical exponents summary (T94–T95). */
data class LandauCriticalSummary(
  val temperatureK: Double,
  val criticalTempK: Double,
  val equilibriumOrderParameter: Double,
  val freeEnergyAtMinimumJ: Double,
  val susceptibility: Double,
  val exponentAlpha: Double = 0.0,
  val exponentBeta: Double = 0.5,
  val exponentGamma: Double = 1.0,
  val exponentDelta: Double = 3.0,
)

/** Microscopic two-level quantum Otto engine cycle statistics (T102). */
data class QuantumOttoResult(
  val heatInJ: Double,
  val heatOutJ: Double,
  val netWorkBySystemJ: Double,
  val efficiency: Double,
  val carnotUpperBound: Double,
)
