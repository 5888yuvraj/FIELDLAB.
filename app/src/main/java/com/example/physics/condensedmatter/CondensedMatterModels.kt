package com.example.physics.condensedmatter

import com.example.physics.math.Vec3

/**
 * Explicit model, approximation, and realism tier for [CondensedMatterEngine] outputs.
 *
 * Grounded in authoritative Branch Q group **`Q-H`** (`Condensed matter and solid-state physics`,
 * `Q106–Q120`, grouped outline per `DQI-001`). Toy tight-binding and simplified analytical models
 * are explicitly distinguished from DFT / ab initio or full many-body calculations.
 */
enum class CondensedMatterModelTier(val label: String) {
  EXACT_CRYSTAL_GEOMETRY("Exact Bravais / reciprocal lattice geometry"),
  ANALYTICAL_BENCHMARK("Exact closed-form analytical benchmark"),
  DEBYE_MODEL("Debye isotropic continuum phonon heat capacity model"),
  EINSTEIN_MODEL("Einstein independent-oscillator phonon heat capacity model"),
  TOY_TIGHT_BINDING("Simplified nearest-neighbor tight-binding model (not DFT/ab initio)"),
  EFFECTIVE_MASS_APPROX("Parabolic effective-mass band approximation"),
  PHENOMENOLOGICAL_TRANSPORT("Classical Drude / Hall transport model"),
  PARAMAGNETIC_MEAN_FIELD("Curie–Weiss / Brillouin / Pauli independent-spin model"),
  BCS_WEAK_COUPLING("Introductory weak-coupling analytical BCS / Ginzburg–Landau ratios"),
  INTEGER_QHE_NON_INTERACTING("Non-interacting 2D Landau level / Integer Quantum Hall model"),
}

/** Standard cubic crystal Bravais/basis structures. */
enum class CubicCrystalStructure(
  val label: String,
  val atomsPerConventionalCell: Int,
  val coordinationNumber: Int,
) {
  SIMPLE_CUBIC("Simple Cubic (SC)", 1, 6),
  BODY_CENTERED_CUBIC("Body-Centered Cubic (BCC)", 2, 8),
  FACE_CENTERED_CUBIC("Face-Centered Cubic (FCC)", 4, 12),
  DIAMOND("Diamond Cubic", 8, 4),
}

/** Broad electronic band-gap material classification. */
enum class ElectronicMaterialClass {
  METAL,
  SEMIMETAL_ZERO_GAP,
  SEMICONDUCTOR,
  INSULATOR,
}

/** Superconductor Ginzburg–Landau magnetic-response classification. */
enum class SuperconductorType {
  TYPE_I,
  TYPE_II,
}

/** Typed failure reasons for [CondensedMatterEngine]. */
sealed class CondensedMatterFailure(val message: String) {
  class InvalidInput(message: String) : CondensedMatterFailure(message)
  class DegenerateLattice(message: String) : CondensedMatterFailure(message)
  class OutOfValidityDomain(message: String) : CondensedMatterFailure(message)
  class ConvergenceFailure(message: String) : CondensedMatterFailure(message)
}

/** Explicit typed result wrapper matching EF-2–EF-14 conventions. */
sealed class CondensedMatterResult<out T> {
  data class Ok<T>(val value: T) : CondensedMatterResult<T>()
  data class Err(val failure: CondensedMatterFailure) : CondensedMatterResult<Nothing>()

  fun getOrNull(): T? = (this as? Ok)?.value
  fun getOrThrow(): T = when (this) {
    is Ok -> value
    is Err -> error("CondensedMatterResult.Err(${failure::class.simpleName}): ${failure.message}")
  }
}

/** 3D direct and reciprocal lattice vectors with unit-cell volumes. */
data class ReciprocalLatticeResult(
  val modelTier: CondensedMatterModelTier,
  val b1: Vec3,
  val b2: Vec3,
  val b3: Vec3,
  val directCellVolumeM3: Double,
  val reciprocalCellVolumePerM3: Double,
)

/** Geometry, packing fraction, coordination, and atomic radius for a cubic crystal. */
data class CubicCrystalGeometryResult(
  val modelTier: CondensedMatterModelTier,
  val structure: CubicCrystalStructure,
  val latticeConstantM: Double,
  val nearestNeighborDistanceM: Double,
  val atomicRadiusHardSphereM: Double,
  val atomicPackingFactor: Double,
  val atomsPerConventionalCell: Int,
  val coordinationNumber: Int,
  val numberDensityAtomsPerM3: Double,
)

/** Solid heat capacity evaluation (Einstein or Debye) with limiting benchmarks. */
data class SolidHeatCapacityResult(
  val modelTier: CondensedMatterModelTier,
  val temperatureK: Double,
  val characteristicTempK: Double,
  val cvMolarJPerMolK: Double,
  val cvOver3R: Double,
  val dulongPetitLimitJPerMolK: Double,
  val lowTempLimitJPerMolK: Double?,
  val scopeNote: String,
)

/** Tight-binding electronic dispersion evaluation at wavevector `k`. */
data class TightBindingBandResult(
  val modelTier: CondensedMatterModelTier,
  val energyJ: Double,
  val energyEv: Double,
  val secondaryBandEnergyJ: Double? = null,
  val bandGapJ: Double? = null,
  val groupVelocityMps: Double? = null,
  val effectiveMassKg: Double? = null,
  val scopeNote: String,
)

/** Intrinsic semiconductor carrier concentrations and Fermi level offset. */
data class IntrinsicSemiconductorResult(
  val modelTier: CondensedMatterModelTier,
  val effectiveDosNcM3: Double,
  val effectiveDosNvM3: Double,
  val intrinsicCarrierDensityM3: Double,
  val intrinsicFermiOffsetFromMidGapJ: Double,
  val scopeNote: String,
)

/** Extrinsic semiconductor equilibrium carrier densities under full ionization. */
data class ExtrinsicCarrierResult(
  val modelTier: CondensedMatterModelTier,
  val electronDensityM3: Double,
  val holeDensityM3: Double,
  val majorityType: String,
  val massActionCheckError: Double,
  val scopeNote: String,
)

/** Drude free-carrier transport summary. */
data class DrudeTransportResult(
  val modelTier: CondensedMatterModelTier,
  val mobilityM2PerVS: Double,
  val conductivitySPerM: Double,
  val resistivityOhmM: Double,
  val scopeNote: String,
)

/** Classical signed Hall effect summary. */
data class HallEffectResult(
  val modelTier: CondensedMatterModelTier,
  val hallCoefficientM3PerC: Double,
  val hallVoltageV: Double,
  val carrierSignLabel: String,
  val scopeNote: String,
)

/** Brillouin independent-spin paramagnetism summary. */
data class BrillouinParamagnetismResult(
  val modelTier: CondensedMatterModelTier,
  val dimensionlessX: Double,
  val brillouinValue: Double,
  val fractionalMagnetization: Double,
  val lowFieldCurieLimit: Double,
)

/** Introductory weak-coupling analytical BCS & Ginzburg–Landau superconductor diagnostics. */
data class BcsSuperconductorResult(
  val modelTier: CondensedMatterModelTier,
  val criticalTempK: Double,
  val zeroTempGapJ: Double,
  val zeroTempGapEv: Double,
  val fluxQuantumWb: Double,
  val ginzburgLandauKappa: Double?,
  val superconductorType: SuperconductorType?,
  val scopeNote: String,
)

/** 2D non-interacting Landau level and degeneracy summary. */
data class LandauLevelResult(
  val modelTier: CondensedMatterModelTier,
  val n: Int,
  val cyclotronFreqRadPerS: Double,
  val energyJ: Double,
  val energyEv: Double,
  val degeneracyPerAreaMNeg2: Double,
)

/** Integer Quantum Hall quantized conductance and resistance summary. */
data class IntegerQuantumHallResult(
  val modelTier: CondensedMatterModelTier,
  val fillingFactorNu: Int,
  val vonKlitzingConstantOhm: Double,
  val hallConductanceS: Double,
  val hallResistanceOhm: Double,
  val scopeNote: String,
)
