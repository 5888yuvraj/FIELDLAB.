package com.example.physics.condensedmatter

import com.example.physics.foundations.PhysicalConstants
import com.example.physics.foundations.ThermalDistributions
import com.example.physics.math.Quadrature
import com.example.physics.math.QuadratureResult
import com.example.physics.math.Vec3
import com.example.physics.statmech.DegenerateFermiGasSummary
import com.example.physics.statmech.SpatialDimension
import com.example.physics.statmech.StatMechResult
import com.example.physics.statmech.StatisticalMechanicsEngine
import com.example.physics.waves.PeriodicMediaAnalysis
import com.example.physics.waves.PeriodicMediaEngine
import com.example.physics.waves.PeriodicMediaParameters
import com.example.physics.waves.PhononLatticeAnalysis
import com.example.physics.waves.PhononLatticeEngine
import com.example.physics.waves.PhononLatticeParameters
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.expm1
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * Pure Kotlin/JVM condensed-matter physics engine grounded in authoritative Branch Q group
 * **`Q-H`** (`Condensed matter and solid-state physics`, `Q106–Q120`, grouped outline per `DQI-001`).
 *
 * **Reuse & realism boundaries:**
 * - Delegates 1D diatomic phonon dispersion to accepted [PhononLatticeEngine] (W100) and 1D
 *   periodic-layer Floquet–Bloch wave analogues to accepted [PeriodicMediaEngine].
 * - Reuses EF-3 [ThermalDistributions.fermiDiracOccupancy], EF-9
 *   [StatisticalMechanicsEngine.degenerateFermiGas3D] & [StatisticalMechanicsEngine.freeParticleDensityOfStates],
 *   and EF-2 [Quadrature.adaptiveSimpson] & [PhysicalConstants].
 * - Tight-binding, effective-mass, Drude/Hall, and weak-coupling BCS helpers are **simplified
 *   analytical/toy models**—NOT DFT, ab initio band structures, Eliashberg solvers, fractional QHE,
 *   or topological invariant solvers.
 */
object CondensedMatterEngine {
  /** Exact ideal gas constant `R = N_A k_B` (J/(mol·K)). */
  val MOLAR_GAS_CONSTANT_R: Double =
    PhysicalConstants.AVOGADRO_CONSTANT_NA * PhysicalConstants.BOLTZMANN_CONSTANT_KB

  /** Exact Sommerfeld Lorenz number `L_0 = (π² / 3) (k_B / e)²` (W·Ω·K⁻²). */
  val LORENZ_NUMBER_L0: Double =
    (PI * PI / 3.0) * (PhysicalConstants.BOLTZMANN_CONSTANT_KB / PhysicalConstants.ELEMENTARY_CHARGE_E).pow(2)

  /** Magnetic flux quantum `Φ_0 = h / (2 e)` (Wb). */
  val FLUX_QUANTUM_PHI0_WB: Double =
    PhysicalConstants.PLANCK_CONSTANT_H / (2.0 * PhysicalConstants.ELEMENTARY_CHARGE_E)

  /** Exact SI von Klitzing resistance quantum `R_K = h / e²` (Ω). */
  val VON_KLITZING_RK_OHM: Double =
    PhysicalConstants.PLANCK_CONSTANT_H / (PhysicalConstants.ELEMENTARY_CHARGE_E * PhysicalConstants.ELEMENTARY_CHARGE_E)

  /** Weak-coupling BCS zero-temperature gap coefficient `π / e^γ ≈ 1.763878`. */
  private const val BCS_GAP_RATIO = 1.763_878

  private val phononDelegate = PhononLatticeEngine()
  private val periodicMediaDelegate = PeriodicMediaEngine()

  // -------------------------------------------------------------------------
  // Q106–Q108: Crystal Lattices, Reciprocal Lattice, Plane Spacing & Bragg
  // -------------------------------------------------------------------------

  /** Computes 3D reciprocal lattice vectors `b_i` satisfying `a_i · b_j = 2π δ_{ij}`. */
  fun reciprocalLattice(a1: Vec3, a2: Vec3, a3: Vec3): CondensedMatterResult<ReciprocalLatticeResult> {
    if (!a1.isFinite() || !a2.isFinite() || !a3.isFinite()) {
      return CondensedMatterResult.Err(CondensedMatterFailure.InvalidInput("Lattice vectors must be finite"))
    }
    val signedVol = a1.dot(a2.cross(a3))
    val vol = abs(signedVol)
    val scale = a1.magnitude() * a2.magnitude() * a3.magnitude()
    if (scale == 0.0 || vol <= 1e-12 * scale) {
      return CondensedMatterResult.Err(CondensedMatterFailure.DegenerateLattice("Lattice vectors are coplanar or zero"))
    }
    val factor = (2.0 * PI) / signedVol
    val b1 = a2.cross(a3) * factor
    val b2 = a3.cross(a1) * factor
    val b3 = a1.cross(a2) * factor
    val vRecip = abs(b1.dot(b2.cross(b3)))
    return CondensedMatterResult.Ok(
      ReciprocalLatticeResult(
        modelTier = CondensedMatterModelTier.EXACT_CRYSTAL_GEOMETRY,
        b1 = b1,
        b2 = b2,
        b3 = b3,
        directCellVolumeM3 = vol,
        reciprocalCellVolumePerM3 = vRecip,
      ),
    )
  }

  /** Hard-sphere packing factor, coordination number, and neighbor spacing for cubic crystals. */
  fun cubicCrystalGeometry(
    structure: CubicCrystalStructure,
    latticeConstantM: Double,
  ): CondensedMatterResult<CubicCrystalGeometryResult> {
    if (!latticeConstantM.isFinite() || latticeConstantM <= 0.0) {
      return CondensedMatterResult.Err(CondensedMatterFailure.InvalidInput("latticeConstantM must be finite and > 0"))
    }
    val (nn, r, apf) = when (structure) {
      CubicCrystalStructure.SIMPLE_CUBIC -> Triple(latticeConstantM, 0.5 * latticeConstantM, PI / 6.0)
      CubicCrystalStructure.BODY_CENTERED_CUBIC -> Triple(0.5 * sqrt(3.0) * latticeConstantM, 0.25 * sqrt(3.0) * latticeConstantM, PI * sqrt(3.0) / 8.0)
      CubicCrystalStructure.FACE_CENTERED_CUBIC -> Triple(0.5 * sqrt(2.0) * latticeConstantM, 0.25 * sqrt(2.0) * latticeConstantM, PI * sqrt(2.0) / 6.0)
      CubicCrystalStructure.DIAMOND -> Triple(0.25 * sqrt(3.0) * latticeConstantM, 0.125 * sqrt(3.0) * latticeConstantM, PI * sqrt(3.0) / 16.0)
    }
    val vol = latticeConstantM * latticeConstantM * latticeConstantM
    return CondensedMatterResult.Ok(
      CubicCrystalGeometryResult(
        modelTier = CondensedMatterModelTier.EXACT_CRYSTAL_GEOMETRY,
        structure = structure,
        latticeConstantM = latticeConstantM,
        nearestNeighborDistanceM = nn,
        atomicRadiusHardSphereM = r,
        atomicPackingFactor = apf,
        atomsPerConventionalCell = structure.atomsPerConventionalCell,
        coordinationNumber = structure.coordinationNumber,
        numberDensityAtomsPerM3 = structure.atomsPerConventionalCell / vol,
      ),
    )
  }

  /** Interplanar spacing `d_{hkl} = a / √(h² + k² + l²)` for cubic crystals. */
  fun planeSpacingCubicM(latticeConstantM: Double, h: Int, k: Int, l: Int): CondensedMatterResult<Double> {
    if (!latticeConstantM.isFinite() || latticeConstantM <= 0.0 || (h == 0 && k == 0 && l == 0)) {
      return CondensedMatterResult.Err(CondensedMatterFailure.InvalidInput("Require a > 0 and non-zero Miller indices (h,k,l)"))
    }
    val norm = sqrt((h * h + k * k + l * l).toDouble())
    return CondensedMatterResult.Ok(latticeConstantM / norm)
  }

  /** General interplanar spacing `d_{hkl} = 2π / |h b1 + k b2 + l b3|`. */
  fun planeSpacingGeneralM(b1: Vec3, b2: Vec3, b3: Vec3, h: Int, k: Int, l: Int): CondensedMatterResult<Double> {
    if (h == 0 && k == 0 && l == 0) {
      return CondensedMatterResult.Err(CondensedMatterFailure.InvalidInput("Miller indices (h,k,l) must not all be zero"))
    }
    val g = b1 * h.toDouble() + b2 * k.toDouble() + b3 * l.toDouble()
    val mag = g.magnitude()
    if (!mag.isFinite() || mag == 0.0) {
      return CondensedMatterResult.Err(CondensedMatterFailure.DegenerateLattice("Reciprocal vector G_hkl is zero or non-finite"))
    }
    return CondensedMatterResult.Ok(2.0 * PI / mag)
  }

  /** Bragg diffraction angle `θ = arcsin(n λ / (2 d))` in radians. */
  fun braggAngleRad(dSpacingM: Double, wavelengthM: Double, orderN: Int = 1): CondensedMatterResult<Double> {
    if (!dSpacingM.isFinite() || dSpacingM <= 0.0 || !wavelengthM.isFinite() || wavelengthM <= 0.0 || orderN < 1) {
      return CondensedMatterResult.Err(CondensedMatterFailure.InvalidInput("Require d > 0, wavelength > 0, orderN >= 1"))
    }
    val s = (orderN.toDouble() * wavelengthM) / (2.0 * dSpacingM)
    if (s > 1.0) {
      return CondensedMatterResult.Err(CondensedMatterFailure.OutOfValidityDomain("No diffraction order exists: n*lambda/(2d) = $s > 1"))
    }
    return CondensedMatterResult.Ok(asin(s))
  }

  /** First Brillouin zone boundary `k_BZ = π / a` for a 1D lattice constant `a`. */
  fun brillouinZone1DBoundaryPerM(latticeConstantM: Double): CondensedMatterResult<Double> {
    if (!latticeConstantM.isFinite() || latticeConstantM <= 0.0) {
      return CondensedMatterResult.Err(CondensedMatterFailure.InvalidInput("latticeConstantM must be finite and > 0"))
    }
    return CondensedMatterResult.Ok(PI / latticeConstantM)
  }

  // -------------------------------------------------------------------------
  // Phonons (reusing PhononLatticeEngine) & Einstein / Debye Heat Capacities
  // -------------------------------------------------------------------------

  /** Delegates 1D diatomic phonon dispersion analysis directly to accepted [PhononLatticeEngine]. */
  fun diatomicPhononDispersion(params: PhononLatticeParameters): PhononLatticeAnalysis =
    phononDelegate.analyze(params)

  /** Delegates 1D periodic-media Floquet–Bloch wave transfer analogue to accepted [PeriodicMediaEngine]. */
  fun periodicWaveBandAnalogue(params: PeriodicMediaParameters, samples: Int = 140): PeriodicMediaAnalysis =
    periodicMediaDelegate.analyze(params, samples)

  /** Exact 1D monatomic chain phonon density of states `g(ω) = (2 N / π) / √(ω_max² - ω²)`. */
  fun monatomicPhononDos1D(
    omegaRadPerS: Double,
    omegaMaxRadPerS: Double,
    unitCellsN: Double = 1.0,
  ): CondensedMatterResult<Double> {
    if (!omegaRadPerS.isFinite() || omegaRadPerS < 0.0 || !omegaMaxRadPerS.isFinite() || omegaMaxRadPerS <= 0.0 || unitCellsN <= 0.0) {
      return CondensedMatterResult.Err(CondensedMatterFailure.InvalidInput("Require 0 <= omega < omegaMax and unitCellsN > 0"))
    }
    if (omegaRadPerS >= omegaMaxRadPerS) {
      return CondensedMatterResult.Err(CondensedMatterFailure.OutOfValidityDomain("van Hove singularity or outside band: omega >= omegaMax"))
    }
    val denom = sqrt(omegaMaxRadPerS * omegaMaxRadPerS - omegaRadPerS * omegaRadPerS)
    return CondensedMatterResult.Ok((2.0 * unitCellsN / PI) / denom)
  }

  /** Molar heat capacity of the Einstein solid model `C_V = 3 R x² e^{-x} / (1 - e^{-x})²`. */
  fun einsteinHeatCapacityMolar(temperatureK: Double, einsteinTempK: Double): CondensedMatterResult<SolidHeatCapacityResult> {
    if (!temperatureK.isFinite() || temperatureK <= 0.0 || !einsteinTempK.isFinite() || einsteinTempK <= 0.0) {
      return CondensedMatterResult.Err(CondensedMatterFailure.InvalidInput("Require finite T > 0 and theta_E > 0"))
    }
    val x = einsteinTempK / temperatureK
    val dp = 3.0 * MOLAR_GAS_CONSTANT_R
    val cvOver3R = if (x > 700.0) {
      0.0
    } else if (x < 1e-4) {
      1.0 - (x * x) / 12.0
    } else {
      val oneMinusExpNeg = -expm1(-x)
      (x * x * exp(-x)) / (oneMinusExpNeg * oneMinusExpNeg)
    }
    return CondensedMatterResult.Ok(
      SolidHeatCapacityResult(
        modelTier = CondensedMatterModelTier.EINSTEIN_MODEL,
        temperatureK = temperatureK,
        characteristicTempK = einsteinTempK,
        cvMolarJPerMolK = dp * cvOver3R,
        cvOver3R = cvOver3R,
        dulongPetitLimitJPerMolK = dp,
        lowTempLimitJPerMolK = if (x > 700.0) 0.0 else dp * x * x * exp(-x),
        scopeNote = "Independent harmonic oscillators (exponential freeze-out; does not reproduce low-T T^3 law)",
      ),
    )
  }

  /**
   * Molar heat capacity of the 3D Debye solid model:
   * `C_V(T) = 9 R (T/θ_D)³ ∫_0^{θ_D/T} x⁴ e^{-x} / (1 - e^{-x})² dx`,
   * evaluated via EF-2 [Quadrature.adaptiveSimpson].
   */
  fun debyeHeatCapacityMolar(temperatureK: Double, debyeTempK: Double): CondensedMatterResult<SolidHeatCapacityResult> {
    if (!temperatureK.isFinite() || temperatureK <= 0.0 || !debyeTempK.isFinite() || debyeTempK <= 0.0) {
      return CondensedMatterResult.Err(CondensedMatterFailure.InvalidInput("Require finite T > 0 and theta_D > 0"))
    }
    val xD = debyeTempK / temperatureK
    val dp = 3.0 * MOLAR_GAS_CONSTANT_R
    val lowTLimit = (12.0 * PI.pow(4) / 5.0) * MOLAR_GAS_CONSTANT_R * (temperatureK / debyeTempK).pow(3)
    val cvOver3R = when {
      xD > 40.0 -> (4.0 * PI.pow(4) / 5.0) / (xD * xD * xD) // exact T^3 asymptotic (tail < 1e-12)
      xD < 1e-4 -> 1.0 - (xD * xD) / 20.0
      else -> {
        val integralRes = Quadrature.adaptiveSimpson(
          f = { x ->
            if (x < 1e-5) {
              x * x
            } else {
              val d = -expm1(-x)
              (x * x * x * x * exp(-x)) / (d * d)
            }
          },
          a = 0.0,
          b = xD,
          absTol = 1e-10,
          relTol = 1e-10,
        )
        when (integralRes) {
          is QuadratureResult.Succeeded -> 3.0 * integralRes.value / (xD * xD * xD)
          is QuadratureResult.Failed -> return CondensedMatterResult.Err(
            CondensedMatterFailure.ConvergenceFailure("Debye integral failed: ${integralRes.failure}"),
          )
        }
      }
    }
    return CondensedMatterResult.Ok(
      SolidHeatCapacityResult(
        modelTier = CondensedMatterModelTier.DEBYE_MODEL,
        temperatureK = temperatureK,
        characteristicTempK = debyeTempK,
        cvMolarJPerMolK = dp * cvOver3R,
        cvOver3R = cvOver3R,
        dulongPetitLimitJPerMolK = dp,
        lowTempLimitJPerMolK = lowTLimit,
        scopeNote = "3D Debye isotropic linear-dispersion approximation (reproduces T^3 and 3R Dulong–Petit limits)",
      ),
    )
  }

  // -------------------------------------------------------------------------
  // Q109–Q111: Toy Tight-Binding Band Models & Material Classification
  // -------------------------------------------------------------------------

  /** 1D nearest-neighbor monatomic tight-binding band `E(k) = ε_0 - 2t cos(ka)`. */
  fun tightBinding1DMonatomic(
    kPerM: Double,
    latticeConstantM: Double,
    onSiteEnergyJ: Double,
    hoppingTJ: Double,
  ): CondensedMatterResult<TightBindingBandResult> {
    if (!kPerM.isFinite() || !latticeConstantM.isFinite() || latticeConstantM <= 0.0 ||
      !onSiteEnergyJ.isFinite() || !hoppingTJ.isFinite()
    ) {
      return CondensedMatterResult.Err(CondensedMatterFailure.InvalidInput("Inputs must be finite with latticeConstantM > 0"))
    }
    val hbar = PhysicalConstants.REDUCED_PLANCK_HBAR
    val ka = kPerM * latticeConstantM
    val c = cos(ka)
    val s = sin(ka)
    val eJ = onSiteEnergyJ - 2.0 * hoppingTJ * c
    val vg = (2.0 * hoppingTJ * latticeConstantM / hbar) * s
    val mEff = if (abs(hoppingTJ * c) > 1e-30) {
      (hbar * hbar) / (2.0 * hoppingTJ * latticeConstantM * latticeConstantM * c)
    } else null
    return CondensedMatterResult.Ok(
      TightBindingBandResult(
        modelTier = CondensedMatterModelTier.TOY_TIGHT_BINDING,
        energyJ = eJ,
        energyEv = eJ / PhysicalConstants.ELECTRON_VOLT_IN_JOULES,
        groupVelocityMps = vg,
        effectiveMassKg = mEff,
        scopeNote = "Toy 1D nearest-neighbor single-orbital tight-binding model (not DFT/ab initio)",
      ),
    )
  }

  /** 1D diatomic tight-binding two-band chain with gap `|ε_A - ε_B|` at `k = ±π/a`. */
  fun tightBinding1DDiatomic(
    kPerM: Double,
    latticeConstantM: Double,
    onSiteAJ: Double,
    onSiteBJ: Double,
    hoppingTJ: Double,
  ): CondensedMatterResult<TightBindingBandResult> {
    if (!kPerM.isFinite() || !latticeConstantM.isFinite() || latticeConstantM <= 0.0 ||
      !onSiteAJ.isFinite() || !onSiteBJ.isFinite() || !hoppingTJ.isFinite()
    ) {
      return CondensedMatterResult.Err(CondensedMatterFailure.InvalidInput("Inputs must be finite with latticeConstantM > 0"))
    }
    val avg = 0.5 * (onSiteAJ + onSiteBJ)
    val halfDiff = 0.5 * (onSiteAJ - onSiteBJ)
    val cHalf = 2.0 * hoppingTJ * cos(0.5 * kPerM * latticeConstantM)
    val rad = sqrt(halfDiff * halfDiff + cHalf * cHalf)
    val eLower = avg - rad
    val eUpper = avg + rad
    return CondensedMatterResult.Ok(
      TightBindingBandResult(
        modelTier = CondensedMatterModelTier.TOY_TIGHT_BINDING,
        energyJ = eLower,
        energyEv = eLower / PhysicalConstants.ELECTRON_VOLT_IN_JOULES,
        secondaryBandEnergyJ = eUpper,
        bandGapJ = abs(onSiteAJ - onSiteBJ),
        scopeNote = "Toy 1D two-sublattice tight-binding chain; gap=|ε_A-ε_B| at BZ boundary",
      ),
    )
  }

  /** 2D square-lattice nearest-neighbor tight-binding band `E(kx, ky) = ε_0 - 2t (cos(kx a) + cos(ky a))`. */
  fun tightBinding2DSquare(
    kxPerM: Double,
    kyPerM: Double,
    latticeConstantM: Double,
    onSiteEnergyJ: Double,
    hoppingTJ: Double,
  ): CondensedMatterResult<TightBindingBandResult> {
    if (!kxPerM.isFinite() || !kyPerM.isFinite() || !latticeConstantM.isFinite() || latticeConstantM <= 0.0 ||
      !onSiteEnergyJ.isFinite() || !hoppingTJ.isFinite()
    ) {
      return CondensedMatterResult.Err(CondensedMatterFailure.InvalidInput("Inputs must be finite with latticeConstantM > 0"))
    }
    val eJ = onSiteEnergyJ - 2.0 * hoppingTJ * (cos(kxPerM * latticeConstantM) + cos(kyPerM * latticeConstantM))
    return CondensedMatterResult.Ok(
      TightBindingBandResult(
        modelTier = CondensedMatterModelTier.TOY_TIGHT_BINDING,
        energyJ = eJ,
        energyEv = eJ / PhysicalConstants.ELECTRON_VOLT_IN_JOULES,
        scopeNote = "Toy 2D square nearest-neighbor tight-binding model (bandwidth = 8|t|)",
      ),
    )
  }

  /** 2D honeycomb graphene nearest-neighbor π-band dispersion `E±(k) = ±t |f(k)|`. */
  fun tightBindingGraphene(
    kxPerM: Double,
    kyPerM: Double,
    bondLengthM: Double,
    hoppingTJ: Double,
  ): CondensedMatterResult<TightBindingBandResult> {
    if (!kxPerM.isFinite() || !kyPerM.isFinite() || !bondLengthM.isFinite() || bondLengthM <= 0.0 || !hoppingTJ.isFinite()) {
      return CondensedMatterResult.Err(CondensedMatterFailure.InvalidInput("Inputs must be finite with bondLengthM > 0"))
    }
    val s3 = sqrt(3.0)
    val c1 = cos(1.5 * kxPerM * bondLengthM)
    val c2 = cos(0.5 * s3 * kyPerM * bondLengthM)
    val absF = sqrt((1.0 + 4.0 * c1 * c2 + 4.0 * c2 * c2).coerceAtLeast(0.0))
    val ePos = abs(hoppingTJ) * absF
    val vFermi = 1.5 * abs(hoppingTJ) * bondLengthM / PhysicalConstants.REDUCED_PLANCK_HBAR
    return CondensedMatterResult.Ok(
      TightBindingBandResult(
        modelTier = CondensedMatterModelTier.TOY_TIGHT_BINDING,
        energyJ = -ePos,
        energyEv = -ePos / PhysicalConstants.ELECTRON_VOLT_IN_JOULES,
        secondaryBandEnergyJ = ePos,
        bandGapJ = 0.0,
        groupVelocityMps = vFermi,
        scopeNote = "Toy nearest-neighbor graphene π-band (zero gap at Dirac points K; groupVelocityMps reports Dirac v_F)",
      ),
    )
  }

  /** Heuristic classification of material electronic character from band gap (eV). */
  fun classifyMaterialByBandGapEv(bandGapEv: Double): CondensedMatterResult<ElectronicMaterialClass> {
    if (!bandGapEv.isFinite() || bandGapEv < 0.0) {
      return CondensedMatterResult.Err(CondensedMatterFailure.InvalidInput("bandGapEv must be finite and >= 0"))
    }
    val cls = when {
      bandGapEv == 0.0 -> ElectronicMaterialClass.SEMIMETAL_ZERO_GAP
      bandGapEv < 0.05 -> ElectronicMaterialClass.METAL
      bandGapEv <= 3.5 -> ElectronicMaterialClass.SEMICONDUCTOR
      else -> ElectronicMaterialClass.INSULATOR
    }
    return CondensedMatterResult.Ok(cls)
  }

  // -------------------------------------------------------------------------
  // Q112–Q114: Fermi Gas, DOS, Semiconductors, Drude Transport & Hall Effect
  // -------------------------------------------------------------------------

  /** Delegates Fermi–Dirac occupation directly to EF-3 [ThermalDistributions.fermiDiracOccupancy]. */
  fun fermiDiracOccupation(energyJ: Double, chemicalPotentialJ: Double, temperatureK: Double): Double =
    ThermalDistributions.fermiDiracOccupancy(energyJ, chemicalPotentialJ, temperatureK)

  /** Delegates 3D degenerate Fermi gas summary directly to EF-9 [StatisticalMechanicsEngine.degenerateFermiGas3D]. */
  fun freeElectronGas3D(
    numberDensityM3: Double,
    effectiveMassKg: Double = PhysicalConstants.ELECTRON_MASS_KG,
    temperatureK: Double? = null,
  ): StatMechResult<DegenerateFermiGasSummary> =
    StatisticalMechanicsEngine.degenerateFermiGas3D(numberDensityM3, effectiveMassKg, 2.0, temperatureK)

  /** Delegates free-particle density of states `g(E)` directly to EF-9 [StatisticalMechanicsEngine.freeParticleDensityOfStates]. */
  fun freeElectronDos(
    energyJ: Double,
    effectiveMassKg: Double = PhysicalConstants.ELECTRON_MASS_KG,
    dimension: SpatialDimension = SpatialDimension.D3,
  ): StatMechResult<Double> =
    StatisticalMechanicsEngine.freeParticleDensityOfStates(energyJ, effectiveMassKg, 2.0, dimension)

  /** Non-degenerate intrinsic semiconductor effective DOS (`N_c, N_v`) and carrier density `n_i`. */
  fun intrinsicSemiconductor(
    bandGapJ: Double,
    effMassElectronKg: Double,
    effMassHoleKg: Double,
    temperatureK: Double,
  ): CondensedMatterResult<IntrinsicSemiconductorResult> {
    if (!bandGapJ.isFinite() || bandGapJ <= 0.0 || effMassElectronKg <= 0.0 || effMassHoleKg <= 0.0 || temperatureK <= 0.0) {
      return CondensedMatterResult.Err(CondensedMatterFailure.InvalidInput("Require Eg, me*, mh*, T > 0"))
    }
    val kBT = PhysicalConstants.BOLTZMANN_CONSTANT_KB * temperatureK
    val hbar = PhysicalConstants.REDUCED_PLANCK_HBAR
    val pref = kBT / (2.0 * PI * hbar * hbar)
    val nc = 2.0 * (effMassElectronKg * pref).pow(1.5)
    val nv = 2.0 * (effMassHoleKg * pref).pow(1.5)
    val x = bandGapJ / (2.0 * kBT)
    val ni = if (x > 700.0) 0.0 else sqrt(nc * nv) * exp(-x)
    val efOffset = 0.75 * kBT * ln(effMassHoleKg / effMassElectronKg)
    return CondensedMatterResult.Ok(
      IntrinsicSemiconductorResult(
        modelTier = CondensedMatterModelTier.EFFECTIVE_MASS_APPROX,
        effectiveDosNcM3 = nc,
        effectiveDosNvM3 = nv,
        intrinsicCarrierDensityM3 = ni,
        intrinsicFermiOffsetFromMidGapJ = efOffset,
        scopeNote = "Non-degenerate Maxwell–Boltzmann parabolic band approximation (requires Eg >> k_B T)",
      ),
    )
  }

  /** Extrinsic semiconductor equilibrium `n, p` from full ionization neutrality `n - p = N_d - N_a`. */
  fun extrinsicSemiconductor(
    intrinsicDensityNiM3: Double,
    donorDensityNdM3: Double,
    acceptorDensityNaM3: Double,
  ): CondensedMatterResult<ExtrinsicCarrierResult> {
    if (!intrinsicDensityNiM3.isFinite() || intrinsicDensityNiM3 < 0.0 ||
      !donorDensityNdM3.isFinite() || donorDensityNdM3 < 0.0 ||
      !acceptorDensityNaM3.isFinite() || acceptorDensityNaM3 < 0.0
    ) {
      return CondensedMatterResult.Err(CondensedMatterFailure.InvalidInput("Carrier/dopant densities must be finite and >= 0"))
    }
    val net = donorDensityNdM3 - acceptorDensityNaM3
    val root = sqrt(0.25 * net * net + intrinsicDensityNiM3 * intrinsicDensityNiM3)
    val n: Double
    val p: Double
    if (net >= 0.0) {
      n = 0.5 * net + root
      p = if (n > 0.0) (intrinsicDensityNiM3 * intrinsicDensityNiM3) / n else 0.0
    } else {
      p = -0.5 * net + root
      n = if (p > 0.0) (intrinsicDensityNiM3 * intrinsicDensityNiM3) / p else 0.0
    }
    val ni2 = intrinsicDensityNiM3 * intrinsicDensityNiM3
    val err = if (ni2 > 0.0) abs(n * p - ni2) / ni2 else abs(n * p)
    val label = when {
      n > p * 1.01 -> "n-type (electrons)"
      p > n * 1.01 -> "p-type (holes)"
      else -> "intrinsic"
    }
    return CondensedMatterResult.Ok(
      ExtrinsicCarrierResult(
        modelTier = CondensedMatterModelTier.EFFECTIVE_MASS_APPROX,
        electronDensityM3 = n,
        holeDensityM3 = p,
        majorityType = label,
        massActionCheckError = err,
        scopeNote = "Non-degenerate mass-action neutrality assuming complete dopant ionization",
      ),
    )
  }

  /** Classical Drude free-carrier mobility, conductivity, and resistivity. */
  fun drudeTransport(
    carrierDensityM3: Double,
    effectiveMassKg: Double,
    relaxationTimeS: Double,
    chargeMagnitudeC: Double = PhysicalConstants.ELEMENTARY_CHARGE_E,
  ): CondensedMatterResult<DrudeTransportResult> {
    if (carrierDensityM3 < 0.0 || effectiveMassKg <= 0.0 || relaxationTimeS <= 0.0 || chargeMagnitudeC <= 0.0) {
      return CondensedMatterResult.Err(CondensedMatterFailure.InvalidInput("Require n >= 0 and m*, tau, |q| > 0"))
    }
    val mu = chargeMagnitudeC * relaxationTimeS / effectiveMassKg
    val sigma = carrierDensityM3 * chargeMagnitudeC * mu
    val rho = if (sigma > 0.0) 1.0 / sigma else Double.POSITIVE_INFINITY
    return CondensedMatterResult.Ok(
      DrudeTransportResult(
        modelTier = CondensedMatterModelTier.PHENOMENOLOGICAL_TRANSPORT,
        mobilityM2PerVS = mu,
        conductivitySPerM = sigma,
        resistivityOhmM = rho,
        scopeNote = "Classical single-band Drude constant-relaxation-time transport model",
      ),
    )
  }

  /** Signed classical single-carrier Hall coefficient `R_H = 1 / (n q)` and Hall voltage `V_H = I B / (n q t)`. */
  fun hallEffect(
    carrierDensityM3: Double,
    signedCarrierChargeC: Double,
    magneticFieldT: Double,
    currentA: Double,
    thicknessM: Double,
  ): CondensedMatterResult<HallEffectResult> {
    if (carrierDensityM3 <= 0.0 || signedCarrierChargeC == 0.0 || thicknessM <= 0.0 ||
      !magneticFieldT.isFinite() || !currentA.isFinite()
    ) {
      return CondensedMatterResult.Err(CondensedMatterFailure.InvalidInput("Require n > 0, q != 0, thickness > 0, finite B, I"))
    }
    val rH = 1.0 / (carrierDensityM3 * signedCarrierChargeC)
    val vH = rH * currentA * magneticFieldT / thicknessM
    val label = if (signedCarrierChargeC < 0.0) "electrons (negative R_H)" else "holes (positive R_H)"
    return CondensedMatterResult.Ok(
      HallEffectResult(
        modelTier = CondensedMatterModelTier.PHENOMENOLOGICAL_TRANSPORT,
        hallCoefficientM3PerC = rH,
        hallVoltageV = vH,
        carrierSignLabel = label,
        scopeNote = "Single-band classical Hall effect (two-band compensation omitted)",
      ),
    )
  }

  /** Evaluates Lorenz ratio `L = κ / (σ T)` relative to the Sommerfeld value `L_0`. */
  fun wiedemannFranzRatio(conductivitySPerM: Double, thermalConductivityWPerMK: Double, temperatureK: Double): CondensedMatterResult<Double> {
    if (conductivitySPerM <= 0.0 || thermalConductivityWPerMK < 0.0 || temperatureK <= 0.0) {
      return CondensedMatterResult.Err(CondensedMatterFailure.InvalidInput("Require sigma > 0, kappa >= 0, T > 0"))
    }
    val lObs = thermalConductivityWPerMK / (conductivitySPerM * temperatureK)
    return CondensedMatterResult.Ok(lObs / LORENZ_NUMBER_L0)
  }

  // -------------------------------------------------------------------------
  // Q115–Q120: Magnetism, Weak-Coupling BCS Superconductivity & Integer QHE
  // -------------------------------------------------------------------------

  /** Curie–Weiss paramagnetic susceptibility `χ = C / (T - θ_W)` for `T > θ_W`. */
  fun curieWeissSusceptibility(curieConstantK: Double, temperatureK: Double, weissTempK: Double = 0.0): CondensedMatterResult<Double> {
    if (!curieConstantK.isFinite() || curieConstantK <= 0.0 || !temperatureK.isFinite() || !weissTempK.isFinite()) {
      return CondensedMatterResult.Err(CondensedMatterFailure.InvalidInput("Require finite C > 0, T, and theta_W"))
    }
    if (temperatureK <= weissTempK) {
      return CondensedMatterResult.Err(CondensedMatterFailure.OutOfValidityDomain("Curie–Weiss paramagnetic phase requires T > theta_W"))
    }
    return CondensedMatterResult.Ok(curieConstantK / (temperatureK - weissTempK))
  }

  /** Exact Brillouin function `B_J(x)` for independent spin-`J` paramagnets. */
  fun brillouinParamagnetism(
    spinJ: Double,
    landeG: Double,
    bFieldT: Double,
    temperatureK: Double,
  ): CondensedMatterResult<BrillouinParamagnetismResult> {
    if (!spinJ.isFinite() || spinJ <= 0.0 || !landeG.isFinite() || landeG <= 0.0 || !bFieldT.isFinite() || temperatureK <= 0.0) {
      return CondensedMatterResult.Err(CondensedMatterFailure.InvalidInput("Require J, g, T > 0 and finite B"))
    }
    val x = (landeG * PhysicalConstants.BOHR_MAGNETON_MUB * spinJ * bFieldT) /
      (PhysicalConstants.BOLTZMANN_CONSTANT_KB * temperatureK)
    val lowField = ((spinJ + 1.0) / (3.0 * spinJ)) * x
    val bj = if (abs(x) < 1e-4) {
      lowField
    } else {
      val a = (2.0 * spinJ + 1.0) / (2.0 * spinJ)
      val b = 1.0 / (2.0 * spinJ)
      a / tanh(a * x) - b / tanh(b * x)
    }
    return CondensedMatterResult.Ok(
      BrillouinParamagnetismResult(
        modelTier = CondensedMatterModelTier.PARAMAGNETIC_MEAN_FIELD,
        dimensionlessX = x,
        brillouinValue = bj,
        fractionalMagnetization = bj,
        lowFieldCurieLimit = lowField,
      ),
    )
  }

  /** Pauli spin paramagnetic susceptibility `χ_P = (3/2) μ_0 n μ_B² / E_F` for a 3D electron gas. */
  fun pauliParamagneticSusceptibility(
    numberDensityM3: Double,
    effectiveMassKg: Double = PhysicalConstants.ELECTRON_MASS_KG,
  ): CondensedMatterResult<Double> {
    val fg = when (val r = StatisticalMechanicsEngine.degenerateFermiGas3D(numberDensityM3, effectiveMassKg, 2.0, null)) {
      is StatMechResult.Ok -> r.value
      is StatMechResult.Err -> return CondensedMatterResult.Err(CondensedMatterFailure.InvalidInput("Invalid Fermi gas input: ${r.failure}"))
    }
    val muB = PhysicalConstants.BOHR_MAGNETON_MUB
    val mu0 = PhysicalConstants.VACUUM_PERMEABILITY_MU0
    return CondensedMatterResult.Ok(1.5 * mu0 * numberDensityM3 * muB * muB / fg.fermiEnergyJ)
  }

  /** Introductory weak-coupling analytical BCS gap and Ginzburg–Landau Type I / II classification. */
  fun bcsSuperconductorDiagnostics(
    criticalTempK: Double,
    londonPenetrationDepthM: Double? = null,
    coherenceLengthM: Double? = null,
  ): CondensedMatterResult<BcsSuperconductorResult> {
    if (!criticalTempK.isFinite() || criticalTempK <= 0.0) {
      return CondensedMatterResult.Err(CondensedMatterFailure.InvalidInput("criticalTempK must be finite and > 0"))
    }
    val gapJ = BCS_GAP_RATIO * PhysicalConstants.BOLTZMANN_CONSTANT_KB * criticalTempK
    val kappa: Double?
    val type: SuperconductorType?
    if (londonPenetrationDepthM != null && coherenceLengthM != null) {
      if (londonPenetrationDepthM <= 0.0 || coherenceLengthM <= 0.0) {
        return CondensedMatterResult.Err(CondensedMatterFailure.InvalidInput("lambda_L and xi must be > 0"))
      }
      kappa = londonPenetrationDepthM / coherenceLengthM
      type = if (kappa < 1.0 / sqrt(2.0)) SuperconductorType.TYPE_I else SuperconductorType.TYPE_II
    } else {
      kappa = null
      type = null
    }
    return CondensedMatterResult.Ok(
      BcsSuperconductorResult(
        modelTier = CondensedMatterModelTier.BCS_WEAK_COUPLING,
        criticalTempK = criticalTempK,
        zeroTempGapJ = gapJ,
        zeroTempGapEv = gapJ / PhysicalConstants.ELECTRON_VOLT_IN_JOULES,
        fluxQuantumWb = FLUX_QUANTUM_PHI0_WB,
        ginzburgLandauKappa = kappa,
        superconductorType = type,
        scopeNote = "Introductory weak-coupling BCS Δ_0 ≈ 1.764 k_B T_c and GL κ=λ/ξ; not an Eliashberg/microscopic gap solver",
      ),
    )
  }

  /** 2D non-interacting Landau level energy `E_n = ℏ ω_c (n + 1/2)` and degeneracy `e |B| / h`. */
  fun landauLevelEnergy(
    n: Int,
    bFieldT: Double,
    effectiveMassKg: Double = PhysicalConstants.ELECTRON_MASS_KG,
  ): CondensedMatterResult<LandauLevelResult> {
    if (n < 0 || !bFieldT.isFinite() || abs(bFieldT) <= 0.0 || effectiveMassKg <= 0.0) {
      return CondensedMatterResult.Err(CondensedMatterFailure.InvalidInput("Require n >= 0, B != 0, m* > 0"))
    }
    val e = PhysicalConstants.ELEMENTARY_CHARGE_E
    val wc = e * abs(bFieldT) / effectiveMassKg
    val eJ = PhysicalConstants.REDUCED_PLANCK_HBAR * wc * (n.toDouble() + 0.5)
    val deg = e * abs(bFieldT) / PhysicalConstants.PLANCK_CONSTANT_H
    return CondensedMatterResult.Ok(
      LandauLevelResult(
        modelTier = CondensedMatterModelTier.INTEGER_QHE_NON_INTERACTING,
        n = n,
        cyclotronFreqRadPerS = wc,
        energyJ = eJ,
        energyEv = eJ / PhysicalConstants.ELECTRON_VOLT_IN_JOULES,
        degeneracyPerAreaMNeg2 = deg,
      ),
    )
  }

  /** Integer Quantum Hall conductance `σ_xy = ν e²/h` and resistance `R_xy = R_K / ν`. */
  fun integerQuantumHall(fillingFactorNu: Int): CondensedMatterResult<IntegerQuantumHallResult> {
    if (fillingFactorNu <= 0) {
      return CondensedMatterResult.Err(CondensedMatterFailure.InvalidInput("fillingFactorNu must be a positive integer"))
    }
    val rxy = VON_KLITZING_RK_OHM / fillingFactorNu.toDouble()
    return CondensedMatterResult.Ok(
      IntegerQuantumHallResult(
        modelTier = CondensedMatterModelTier.INTEGER_QHE_NON_INTERACTING,
        fillingFactorNu = fillingFactorNu,
        vonKlitzingConstantOhm = VON_KLITZING_RK_OHM,
        hallConductanceS = 1.0 / rxy,
        hallResistanceOhm = rxy,
        scopeNote = "Exact Integer QHE plateau quantization (fractional QHE and topological invariants deferred)",
      ),
    )
  }
}
