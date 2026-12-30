package com.example.physics.fusion

import com.example.physics.foundations.PhysicalConstants
import com.example.physics.plasma.MhdParameters
import com.example.physics.plasma.PlasmaAndMhdEngine
import com.example.physics.plasma.PlasmaParameters
import com.example.physics.plasma.PlasmaResult
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cbrt
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Pure Kotlin/JVM fusion engineering engine (`Branch A`, group **`A-B`**, `A19–A21, A25–A27`
 * educational scope; `INCOMPLETE_GROUPED_DESCRIPTIONS` per `DQI-002` — no fabricated A IDs).
 *
 * Covers exact reaction energetics & energy partition, Bosch–Hale (1992) D-T reactivity and
 * caller-supplied reactivity rate calculations, 0D power balance (Lawson, triple product,
 * bremsstrahlung, `Q_plasma`, `Q_eng`), and tokamak/stellarator magnetic confinement diagnostics
 * delegating beta & magnetic pressure to EF-12 [PlasmaAndMhdEngine.computeMhdDiagnostics].
 *
 * Excludes full 2D/3D MHD equilibrium (Grad–Shafranov), gyrokinetic transport, neutronics,
 * and reactor engineering optimization.
 */
object FusionEngineeringEngine {
  private val E_CHARGE = PhysicalConstants.ELEMENTARY_CHARGE_E
  private val MU0 = PhysicalConstants.VACUUM_PERMEABILITY_MU0
  private val MEV_TO_J = 1.0e6 * E_CHARGE
  private val KEV_TO_J = 1.0e3 * E_CHARGE
  private val DEUTERIUM_MASS_KG = 2.01355 * PhysicalConstants.ATOMIC_MASS_CONSTANT_KG

  /** Approximate classical hydrogenic bremsstrahlung coefficient `P_brem = C_B Z_eff n_e² √T_keV` (W·m³·keV⁻¹/²). */
  private const val BREMSSTRAHLUNG_COEFF = 5.35e-37

  // ---- Reaction energetics & energy partition ----

  /** Exact non-relativistic two-body Q-value energy partition between charged and neutral products. */
  fun reactionEnergetics(reaction: FusionReaction): FusionResult<FusionEnergeticsResult> {
    val q = reaction.qValueMeV
    val (chargedMeV, neutronMeV) = if (!reaction.hasNeutron) {
      q to 0.0
    } else {
      val mSum = reaction.chargedProductMassU + reaction.neutralProductMassU
      val eCharged = q * (reaction.neutralProductMassU / mSum)
      val eNeutron = q * (reaction.chargedProductMassU / mSum)
      eCharged to eNeutron
    }
    return FusionResult.Ok(
      FusionEnergeticsResult(
        tier = FusionModelTier.EXACT_REACTION_KINEMATICS,
        reaction = reaction,
        qValueMeV = q,
        qValueJ = q * MEV_TO_J,
        chargedEnergyMeV = chargedMeV,
        neutronEnergyMeV = neutronMeV,
        chargedFraction = chargedMeV / q,
        scopeNote = if (reaction == FusionReaction.P_B11) {
          "Three-body all-charged final state (no neutron); total Q assigned to charged products"
        } else {
          "Exact two-body non-relativistic momentum conservation partition from nominal Q-value"
        },
      ),
    )
  }

  // ---- Reactivity & reaction-rate calculations ----

  /**
   * Bosch–Hale (1992, *Nuclear Fusion* 32, 611) Maxwellian reactivity `⟨σv⟩` for **`D-T`**
   * in `m³/s`, valid over **`0.2 <= T_keV <= 100.0`**.
   */
  fun boschHaleDtReactivityM3PerS(temperatureKeV: Double): FusionResult<Double> {
    if (!temperatureKeV.isFinite() || temperatureKeV < 0.2 || temperatureKeV > 100.0) {
      return errDomain("Bosch–Hale D-T parameterization is valid only for T in [0.2, 100.0] keV, got $temperatureKeV")
    }
    val t = temperatureKeV
    val bG = 34.3827
    val mrc2 = 1_124_656.0
    val c1 = 1.17302e-9
    val c2 = 1.51361e-2
    val c3 = 7.51886e-2
    val c4 = 4.60643e-3
    val c5 = 1.35000e-2
    val c6 = -1.06750e-4
    val c7 = 1.36600e-5
    val num = t * (c2 + t * (c4 + t * c6))
    val den = 1.0 + t * (c3 + t * (c5 + t * c7))
    val theta = t / (1.0 - num / den)
    if (!theta.isFinite() || theta <= 0.0) return errNum("Invalid Bosch–Hale effective temperature theta=$theta")
    val xi = cbrt((bG * bG) / (4.0 * theta))
    val sigVcm3S = c1 * theta * sqrt(xi / (mrc2 * t * t * t)) * exp(-3.0 * xi)
    return FusionResult.Ok(sigVcm3S * 1.0e-6) // cm³/s -> m³/s
  }

  /**
   * Computes volumetric reaction rate and power densities for a Maxwellian fuel mix.
   * For `D-T`, uses Bosch–Hale automatically when [suppliedSigmaVM3PerS] is `null`.
   */
  fun fusionRateAndPowerDensity(
    reaction: FusionReaction,
    temperatureKeV: Double,
    reactant1DensityM3: Double,
    reactant2DensityM3: Double,
    suppliedSigmaVM3PerS: Double? = null,
  ): FusionResult<FusionReactivityResult> {
    if (!temperatureKeV.isFinite() || temperatureKeV <= 0.0 ||
      !reactant1DensityM3.isFinite() || reactant1DensityM3 < 0.0 ||
      !reactant2DensityM3.isFinite() || reactant2DensityM3 < 0.0
    ) {
      return errInvalid("Require finite T > 0 keV and non-negative reactant densities")
    }
    val (sigV, tier, note) = if (suppliedSigmaVM3PerS != null) {
      if (!suppliedSigmaVM3PerS.isFinite() || suppliedSigmaVM3PerS < 0.0) {
        return errInvalid("suppliedSigmaVM3PerS must be finite and >= 0")
      }
      Triple(suppliedSigmaVM3PerS, FusionModelTier.ZERO_D_POWER_BALANCE, "Caller-supplied Maxwellian reactivity ⟨σv⟩")
    } else if (reaction == FusionReaction.DT) {
      when (val r = boschHaleDtReactivityM3PerS(temperatureKeV)) {
        is FusionResult.Ok -> Triple(r.value, FusionModelTier.EMPIRICAL_BOSCH_HALE, "Bosch–Hale (1992) D-T reactivity, valid 0.2–100 keV")
        is FusionResult.Err -> return r
      }
    } else {
      return errInvalid("Built-in reactivity parameterization provided for D-T only; supply ⟨σv⟩ for ${reaction.name}")
    }
    val rate = if (reaction.requiresIdenticalReactants) {
      0.5 * reactant1DensityM3 * reactant1DensityM3 * sigV
    } else {
      reactant1DensityM3 * reactant2DensityM3 * sigV
    }
    val en = reactionEnergetics(reaction).getOrThrow()
    val pFus = rate * en.qValueJ
    val pAlpha = pFus * en.chargedFraction
    val pNeutron = pFus - pAlpha
    return FusionResult.Ok(
      FusionReactivityResult(tier, reaction, temperatureKeV, sigV, rate, pFus, pAlpha, pNeutron, note),
    )
  }

  // ---- 0D Lawson criterion, triple product & power balance ----

  /**
   * Evaluates 0D steady-state power balance for a 50/50 `D-T` plasma (`n_D = n_T = n_e / 2`):
   * - `W = 3 n_e k_B T V` (electrons + ions, `T_e = T_i = T`)
   * - `P_loss = W / τ_E`
   * - `P_aux = max(0, P_loss - P_α)` (steady state with `P_brem` reported explicitly; option to include separately)
   * - `Q_plasma = P_fus / P_aux` (`null` if ignited `P_α >= P_loss`)
   * - `Q_eng = η_th * (P_fus + P_aux) / P_aux - 1` (net electrical gain over recirculating heating power)
   */
  fun zeroDPowerBalance(
    electronDensityM3: Double,
    temperatureKeV: Double,
    energyConfinementTimeS: Double,
    plasmaVolumeM3: Double,
    zEffective: Double = 1.0,
    thermalConversionEfficiency: Double = 0.4,
    includeBremsstrahlungInLoss: Boolean = false,
  ): FusionResult<FusionPowerBalanceResult> {
    if (!electronDensityM3.isFinite() || electronDensityM3 <= 0.0 ||
      !temperatureKeV.isFinite() || temperatureKeV <= 0.0 ||
      !energyConfinementTimeS.isFinite() || energyConfinementTimeS <= 0.0 ||
      !plasmaVolumeM3.isFinite() || plasmaVolumeM3 <= 0.0 ||
      !zEffective.isFinite() || zEffective < 1.0 ||
      !thermalConversionEfficiency.isFinite() || thermalConversionEfficiency !in 0.0..1.0
    ) {
      return errInvalid("Require finite positive n_e, T_keV, tau_E, volume, Z_eff >= 1, and η_th in [0, 1]")
    }
    val rateRes = when (
      val r = fusionRateAndPowerDensity(FusionReaction.DT, temperatureKeV, 0.5 * electronDensityM3, 0.5 * electronDensityM3)
    ) {
      is FusionResult.Ok -> r.value
      is FusionResult.Err -> return r
    }
    // W = (3/2) (n_e + n_i) k_B T V = 3 n_e k_B T V for equal T_e = T_i and Z_eff ≈ 1 hydrogenic fuel
    val storedW = 3.0 * electronDensityM3 * (temperatureKeV * KEV_TO_J) * plasmaVolumeM3
    val pLoss = storedW / energyConfinementTimeS
    val pBrem = BREMSSTRAHLUNG_COEFF * zEffective * electronDensityM3 * electronDensityM3 * sqrt(temperatureKeV) * plasmaVolumeM3
    val pFus = rateRes.fusionPowerDensityWPerM3 * plasmaVolumeM3
    val pAlpha = rateRes.alphaPowerDensityWPerM3 * plasmaVolumeM3
    val pNeut = rateRes.neutronPowerDensityWPerM3 * plasmaVolumeM3
    val totalNeed = if (includeBremsstrahlungInLoss) pLoss + pBrem else pLoss
    val pAux = maxOf(0.0, totalNeed - pAlpha)
    val ignited = pAlpha >= totalNeed
    val qPlasma = if (pAux > 0.0) pFus / pAux else null
    val qEng = if (pAux > 0.0) (thermalConversionEfficiency * (pFus + pAux)) / pAux - 1.0 else null
    val nTau = electronDensityM3 * energyConfinementTimeS
    val nTauT = nTau * temperatureKeV
    val warn = if (includeBremsstrahlungInLoss && pBrem > pAlpha) {
      "Bremsstrahlung radiation loss exceeds alpha heating at this temperature/Z_eff"
    } else if (zEffective > 2.5) {
      "High Z_eff invalidates pure n_D = n_T = n_e / 2 fuel-dilution assumption"
    } else null
    return FusionResult.Ok(
      FusionPowerBalanceResult(
        tier = FusionModelTier.ZERO_D_POWER_BALANCE,
        storedThermalEnergyJ = storedW,
        energyConfinementTimeS = energyConfinementTimeS,
        lossPowerW = pLoss,
        bremsstrahlungPowerW = pBrem,
        fusionPowerW = pFus,
        alphaHeatingPowerW = pAlpha,
        neutronPowerW = pNeut,
        requiredAuxHeatingW = pAux,
        plasmaGainQ = qPlasma,
        engineeringGainQ = qEng,
        lawsonNTauM3S = nTau,
        tripleProductNTauTKeV = nTauT,
        isIgnited = ignited,
        isScientificBreakeven = ignited || (qPlasma != null && qPlasma >= 1.0),
        warning = warn,
        scopeNote = "0D uniform T_e=T_i 50/50 D-T model; omits profile peaking, fuel dilution, impurity line radiation, and blanket gain",
      ),
    )
  }

  // ---- Magnetic confinement & tokamak/stellarator diagnostics (EF-12 delegation) ----

  /**
   * Computes magnetic pressure & plasma beta via EF-12 [PlasmaAndMhdEngine.computeMhdDiagnostics],
   * plus cylindrical tokamak safety factor `q_a` and Greenwald density limit when `plasmaCurrentA`
   * is supplied.
   */
  fun magneticConfinementDiagnostics(
    concept: ConfinementConcept,
    electronDensityM3: Double,
    temperatureKeV: Double,
    toroidalFieldT: Double,
    minorRadiusM: Double,
    majorRadiusM: Double,
    plasmaCurrentA: Double? = null,
    meanIonMassKg: Double = 2.5 * PhysicalConstants.ATOMIC_MASS_CONSTANT_KG,
  ): FusionResult<MagneticConfinementResult> {
    if (!electronDensityM3.isFinite() || electronDensityM3 <= 0.0 ||
      !temperatureKeV.isFinite() || temperatureKeV <= 0.0 ||
      !toroidalFieldT.isFinite() || toroidalFieldT <= 0.0 ||
      !minorRadiusM.isFinite() || minorRadiusM <= 0.0 ||
      !majorRadiusM.isFinite() || majorRadiusM <= minorRadiusM ||
      !meanIonMassKg.isFinite() || meanIonMassKg <= 0.0
    ) {
      return errInvalid("Require positive finite n_e, T_keV, B_T, minorRadiusM < majorRadiusM, and ion mass")
    }
    val pThermal = 2.0 * electronDensityM3 * (temperatureKeV * KEV_TO_J)
    val rhoMass = electronDensityM3 * meanIonMassKg
    val mhdParams = MhdParameters(
      massDensityKgPerM3 = rhoMass,
      thermalPressurePa = pThermal,
      bFieldMagT = toroidalFieldT,
      characteristicLengthM = minorRadiusM,
      characteristicSpeedMps = 1.0e5,
      electricalResistivityOhmM = 1.0e-8,
    )
    val mhd = when (val r = PlasmaAndMhdEngine.computeMhdDiagnostics(mhdParams)) {
      is PlasmaResult.Ok -> r.value
      is PlasmaResult.Err -> return errInvalid("EF-12 MHD diagnostics failed: ${r.failure}")
    }
    val (qCyl, nG, fG, kinkWarn) = if (concept == ConfinementConcept.TOKAMAK && plasmaCurrentA != null) {
      if (!plasmaCurrentA.isFinite() || plasmaCurrentA <= 0.0) {
        return errInvalid("plasmaCurrentA must be finite and > 0 for tokamak diagnostics")
      }
      val qa = (2.0 * PI * minorRadiusM * minorRadiusM * toroidalFieldT) / (MU0 * majorRadiusM * plasmaCurrentA)
      val iMa = plasmaCurrentA / 1.0e6
      val greenwald = (iMa / (PI * minorRadiusM * minorRadiusM)) * 1.0e20
      val frac = electronDensityM3 / greenwald
      Quadruple(qa, greenwald, frac, qa < 2.0)
    } else {
      Quadruple(null, null, null, false)
    }
    val note = when (concept) {
      ConfinementConcept.TOKAMAK ->
        "Axisymmetric tokamak: simpler coil geometry & strong confinement, requires driven plasma current (disruption risk; circular q_a >= 2 target omits D-shape elongation)"
      ConfinementConcept.STELLARATOR ->
        "3D stellarator: intrinsically steady-state with no net plasma current or disruptions; requires complex non-planar external coils"
    }
    return FusionResult.Ok(
      MagneticConfinementResult(
        tier = FusionModelTier.MAGNETIC_CONFINEMENT_EDUCATIONAL,
        concept = concept,
        mhdDiagnostics = mhd,
        cylindricalSafetyFactorQa = qCyl,
        greenwaldDensityLimitM3 = nG,
        greenwaldFraction = fG,
        kinkStabilityWarning = kinkWarn,
        configurationTradeoffNote = note,
      ),
    )
  }

  private data class Quadruple<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

  private fun errInvalid(msg: String): FusionResult.Err = FusionResult.Err(FusionFailure.InvalidInput(msg))
  private fun errDomain(msg: String): FusionResult.Err = FusionResult.Err(FusionFailure.OutOfValidityDomain(msg))
  private fun errNum(msg: String): FusionResult.Err = FusionResult.Err(FusionFailure.NumericalFailure(msg))
}
