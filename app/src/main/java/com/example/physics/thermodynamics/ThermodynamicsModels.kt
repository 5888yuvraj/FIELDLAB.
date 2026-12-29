package com.example.physics.thermodynamics

/**
 * Explicit heat and work sign convention adopted across the entire FIELDLAB thermodynamics engine
 * (`com.example.physics.thermodynamics`):
 *
 * - **First Law:** `ΔU = Q - W`
 *   - `Q > 0`: heat transferred **into** the thermodynamic system.
 *   - `W > 0`: work performed **by** the system on its surroundings (quasi-static `W = ∫ P dV`).
 * - **Units:** Coherent SI throughout (`K`, `Pa`, `m³`, `J`, `J/K`, `mol`, `kg`, `W`, `m`, `s`).
 * - **Absolute Temperature:** Strictly `T > 0 K` unless an API explicitly permits `T = 0 K`.
 * - **Approximation Labels:** Every model explicitly documents whether it assumes an ideal gas,
 *   van der Waals real gas, incompressible solid/liquid, or textbook empirical correlation.
 */
object ThermodynamicsConventions {
  const val FIRST_LAW_FORMULA: String = "DeltaU = Q - W (Q > 0 into system, W > 0 done by system)"
  const val SYSTEM_UNITS: String = "Coherent SI (K, Pa, m^3, J, J/K, mol, kg, W, m, s)"
}

/** Explicit failure taxonomy for [ThermodynamicsEngine]. */
sealed interface ThermoFailure {
  data class InvalidInput(val detail: String) : ThermoFailure
  data class NonFiniteInput(val detail: String) : ThermoFailure
  data class NonFiniteOutput(val detail: String) : ThermoFailure
  data class UnphysicalState(val detail: String) : ThermoFailure
  data class ConvergenceFailure(val detail: String) : ThermoFailure
}

/** Checked result wrapper returned by [ThermodynamicsEngine]. */
sealed interface ThermoResult<out T> {
  data class Ok<T>(val value: T) : ThermoResult<T>
  data class Err(val failure: ThermoFailure) : ThermoResult<Nothing>
}

/** Equilibrium macrostate of a simple compressible substance (`P, V, T, n`). */
data class ThermodynamicState(
  val pressurePa: Double,
  val volumeM3: Double,
  val temperatureK: Double,
  val moles: Double,
)

/** Calorically perfect ideal-gas specification (`C_V`, `C_P`, `γ`, `f`). */
data class IdealGasSpec(
  val degreesOfFreedom: Double,
  val molarMassKgPerMol: Double? = null,
) {
  init {
    require(degreesOfFreedom.isFinite() && degreesOfFreedom >= 3.0) {
      "degreesOfFreedom must be finite and >= 3.0, got $degreesOfFreedom"
    }
    if (molarMassKgPerMol != null) {
      require(molarMassKgPerMol.isFinite() && molarMassKgPerMol > 0.0) {
        "molarMassKgPerMol must be finite and > 0, got $molarMassKgPerMol"
      }
    }
  }

  /** Adiabatic index `γ = C_P / C_V = 1 + 2 / f`. */
  val gamma: Double get() = 1.0 + 2.0 / degreesOfFreedom

  companion object {
    val MONATOMIC: IdealGasSpec = IdealGasSpec(3.0)
    val DIATOMIC_RIGID: IdealGasSpec = IdealGasSpec(5.0)
    val POLYATOMIC_NONLINEAR: IdealGasSpec = IdealGasSpec(6.0)
  }
}

/** Van der Waals real-gas parameters: `(P + a n² / V²)(V - n b) = n R T`. */
data class VanDerWaalsParams(
  val aPaM6PerMol2: Double,
  val bM3PerMol: Double,
) {
  init {
    require(aPaM6PerMol2.isFinite() && aPaM6PerMol2 >= 0.0) {
      "a must be finite and >= 0, got $aPaM6PerMol2"
    }
    require(bM3PerMol.isFinite() && bM3PerMol >= 0.0) {
      "b must be finite and >= 0, got $bM3PerMol"
    }
  }
}

/** Critical constants and Boyle temperature for a van der Waals fluid. */
data class VanDerWaalsCriticalPoint(
  val criticalTempK: Double,
  val criticalPressurePa: Double,
  val criticalMolarVolumeM3PerMol: Double,
  val criticalCompressibilityZ: Double,
  val boyleTempK: Double,
  val maxInversionTempK: Double,
)

/** Thermal expansion result (linear `ΔL`, area `ΔA`, or volume `ΔV`). */
data class ThermalExpansionResult(
  val initialMeasure: Double,
  val deltaMeasure: Double,
  val finalMeasure: Double,
  val fractionalChange: Double,
)

/** Thermal stress result for a constrained linear elastic bar (`σ = -E α ΔT`). */
data class ThermalStressResult(
  val stressPa: Double,
  val forceN: Double?,
  val unconstrainedStrain: Double,
)

/** Component in a multi-substance calorimetry energy balance (no phase change). */
data class CalorimetryBody(
  val massKg: Double,
  val specificHeatJPerKgK: Double,
  val initialTempK: Double,
)

/** Result of a quasi-static thermodynamic process (`ΔU = Q - W`). */
data class ProcessResult(
  val name: String,
  val initialState: ThermodynamicState,
  val finalState: ThermodynamicState,
  val heatInJ: Double,
  val workBySystemJ: Double,
  val deltaInternalEnergyJ: Double,
  val deltaEnthalpyJ: Double,
  val deltaEntropySystemJPerK: Double,
  val deltaEntropySurroundingsJPerK: Double,
  val deltaEntropyUniverseJPerK: Double,
  val signConvention: String = ThermodynamicsConventions.FIRST_LAW_FORMULA,
) {
  /** First-law closure residual `ΔU - (Q - W)` in joules. */
  val firstLawResidualJ: Double get() = deltaInternalEnergyJ - (heatInJ - workBySystemJ)
}

/** Sampled `(V, P)` curve for a P–V diagram process leg. */
data class PvCurve(
  val label: String,
  val volumesM3: DoubleArray,
  val pressuresPa: DoubleArray,
  val temperaturesK: DoubleArray,
)

/** Thermodynamic cycle performance summary (heat engine, refrigerator, or heat pump). */
data class CyclePerformance(
  val cycleName: String,
  val heatInJ: Double,
  val heatRejectedJ: Double,
  val netWorkBySystemJ: Double,
  val thermalEfficiency: Double,
  val carnotUpperBoundEfficiency: Double?,
  val copRefrigerator: Double?,
  val copHeatPump: Double?,
  val entropyGeneratedJPerK: Double,
  val signConvention: String = ThermodynamicsConventions.FIRST_LAW_FORMULA,
)

/** Full set of thermodynamic potentials `(U, H, F, G)` at a reference state. */
data class ThermodynamicPotentials(
  val internalEnergyJ: Double,
  val enthalpyJ: Double,
  val helmholtzFreeEnergyJ: Double,
  val gibbsFreeEnergyJ: Double,
  val entropyJPerK: Double,
  val temperatureK: Double,
  val pressurePa: Double,
  val volumeM3: Double,
)

/** Numerical verification of the four Maxwell relations for a differentiable EOS/potential model. */
data class MaxwellRelationsCheck(
  val dTdVAtS: Double,
  val negDPdSAtV: Double,
  val dSdVAtT: Double,
  val dPdTAtV: Double,
  val dSdPAtT: Double,
  val negDVdTAtP: Double,
  val dTdPAtS: Double,
  val dVdSAtP: Double,
  val maxRelativeResidual: Double,
)

/** Heat conduction layer for composite planar wall or resistance network calculations. */
data class ThermalLayer(
  val thicknessM: Double,
  val conductivityWPerMK: Double,
  val areaM2: Double,
)

/** Result of a steady 1D heat transfer calculation through a resistance network. */
data class ConductionResult(
  val heatRateW: Double,
  val heatFluxWPerM2: Double?,
  val totalResistanceKPerW: Double,
  val interfaceTemperaturesK: DoubleArray = DoubleArray(0),
)

/** Lumped-capacitance transient cooling summary (Newton's law of cooling). */
data class LumpedCoolingResult(
  val temperatureAtTimeK: Double,
  val timeConstantS: Double,
  val biotNumber: Double,
  val lumpedModelValid: Boolean,
)

/** Blackbody radiation summary combining Stefan–Boltzmann, Wien, and band emission. */
data class BlackbodySummary(
  val temperatureK: Double,
  val emissivePowerWPerM2: Double,
  val peakWavelengthM: Double,
  val peakFrequencyHz: Double,
  val radiationEnergyDensityJPerM3: Double,
  val radiationPressurePa: Double,
)

/** Convection dimensionless numbers (`Re`, `Pr`, `Gr`, `Ra`, `Nu`, `h`). */
data class ConvectionNumbers(
  val reynolds: Double?,
  val prandtl: Double,
  val grashof: Double?,
  val rayleigh: Double?,
  val nusselt: Double,
  val convectionCoeffWPerM2K: Double,
)

/** Heat exchanger flow arrangement for LMTD and effectiveness–NTU calculations. */
enum class HeatExchangerFlow {
  PARALLEL,
  COUNTER,
}

/** Heat exchanger thermal performance result. */
data class HeatExchangerResult(
  val heatTransferRateW: Double,
  val logMeanTempDiffK: Double,
  val ntu: Double,
  val effectiveness: Double,
  val capacityRatioC: Double,
)

/** Kinetic-theory summary for an ideal gas molecular species. */
data class KineticTheorySummary(
  val temperatureK: Double,
  val pressurePa: Double,
  val numberDensityM3: Double,
  val meanMolecularKineticEnergyJ: Double,
  val mostProbableSpeedMPerS: Double,
  val meanSpeedMPerS: Double,
  val rmsSpeedMPerS: Double,
  val meanFreePathM: Double?,
  val collisionFrequencyHz: Double?,
)

/** Partial pressure component for Dalton's law mixtures. */
data class GasComponent(
  val moles: Double,
  val label: String = "",
)

/** Mixture summary under Dalton's law of partial pressures. */
data class GasMixtureResult(
  val totalMoles: Double,
  val totalPressurePa: Double,
  val moleFractions: DoubleArray,
  val partialPressuresPa: DoubleArray,
  val mixingEntropyJPerK: Double,
)
