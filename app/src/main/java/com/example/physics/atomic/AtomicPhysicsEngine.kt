package com.example.physics.atomic

import com.example.physics.math.Complex
import com.example.physics.foundations.PhysicalConstants
import com.example.physics.foundations.SpecialFunctions
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure Kotlin/JVM atomic physics engine covering authoritative Branch Q group **`Q-B`**
 * (`Atomic physics and atomic structure`, `Q13–Q25`, grouped outline per `DQI-001`).
 *
 * **Reuse & scope boundaries:**
 * - Reuses EF-2 [PhysicalConstants] (CODATA 2022 values & uncertainties) and
 *   [SpecialFunctions] (`associatedLaguerreL`, `sphericalHarmonic`, `logFactorial`).
 * - Exact bound-state formulas apply strictly to **single-electron (hydrogenic)** atoms with
 *   non-relativistic kinematics plus leading `O((Zα)^4)` Dirac–Pauli fine structure; they are
 *   explicitly flagged as **not** exact for many-electron atoms.
 * - Equilibrium two-level populations bridge cleanly to `optics/LaserPhysicsEngine` without
 *   duplicating laser rate equations or cavity physics.
 */
object AtomicPhysicsEngine {
  /** Electron spin g-factor (CODATA 2022 magnitude). */
  const val ELECTRON_G_S: Double = 2.002_319_304_360_92

  /** Benchmark hydrogen `1s` ground-state hyperfine splitting frequency (`21 cm` line, Hz). */
  const val HYDROGEN_21CM_FREQ_HZ: Double = 1_420_405_751.768

  private const val HYDROGENIC_SCOPE_NOTE =
    "Exact for non-relativistic single-electron (hydrogenic) atoms only; not exact for multi-electron atoms"

  private const val Z_ALPHA_PERTURBATION_LIMIT = 0.5

  private val SUBSHELL_LETTERS = charArrayOf('s', 'p', 'd', 'f', 'g', 'h', 'i')

  // -------------------------------------------------------------------------
  // Rutherford Scattering & Bohr/Hydrogenic Energy Levels (Q13–Q18)
  // -------------------------------------------------------------------------

  /**
   * Classical non-relativistic Rutherford differential Coulomb scattering cross section
   * `dσ/dΩ = (z₁ z₂ k_e e² / (4 E_k))² / sin⁴(θ/2)` for scattering angle `θ ∈ (0, π]`.
   */
  fun rutherfordDifferentialCrossSection(
    projectileZ1: Int,
    targetZ2: Int,
    kineticEnergyJ: Double,
    scatteringAngleRad: Double,
  ): AtomicResult<RutherfordScatteringResult> {
    if (projectileZ1 <= 0 || targetZ2 <= 0) {
      return AtomicResult.Err(AtomicFailure.InvalidInput("Atomic numbers z1, z2 must be positive integers"))
    }
    if (!kineticEnergyJ.isFinite() || kineticEnergyJ <= 0.0) {
      return AtomicResult.Err(AtomicFailure.InvalidInput("kineticEnergyJ must be finite and > 0"))
    }
    if (!scatteringAngleRad.isFinite() || scatteringAngleRad <= 0.0 || scatteringAngleRad > PI) {
      return AtomicResult.Err(AtomicFailure.InvalidInput("scatteringAngleRad must be in (0, pi]"))
    }
    val e = PhysicalConstants.ELEMENTARY_CHARGE_E
    val ke = PhysicalConstants.COULOMB_CONSTANT_KE
    val dClosest = projectileZ1.toDouble() * targetZ2.toDouble() * ke * e * e / kineticEnergyJ
    val sinHalf = sin(0.5 * scatteringAngleRad)
    val factor = dClosest / (4.0 * sinHalf * sinHalf)
    return AtomicResult.Ok(
      RutherfordScatteringResult(
        modelTier = AtomicModelTier.RUTHERFORD_CLASSICAL,
        distanceOfClosestApproachHeadOnM = dClosest,
        differentialCrossSectionM2PerSr = factor * factor,
        scatteringAngleRad = scatteringAngleRad,
        scopeNote = "Classical point-nucleus Coulomb scattering; invalid when d_closest approaches nuclear radius",
      ),
    )
  }

  /**
   * Computes hydrogenic energy level `E_n` with optional finite nuclear mass [nuclearMassKg]
   * (`null` uses infinite nuclear mass limit `μ = m_e`).
   */
  fun hydrogenicEnergyLevel(
    n: Int,
    atomicNumberZ: Int = 1,
    nuclearMassKg: Double? = null,
  ): AtomicResult<HydrogenicEnergyLevelResult> {
    if (n < 1 || atomicNumberZ < 1) {
      return AtomicResult.Err(AtomicFailure.InvalidQuantumNumbers("Require n >= 1 and Z >= 1"))
    }
    val mu = reducedElectronMassKg(nuclearMassKg)
      ?: return AtomicResult.Err(AtomicFailure.InvalidInput("nuclearMassKg must be finite and > 0"))
    val mE = PhysicalConstants.ELECTRON_MASS_KG
    val c = PhysicalConstants.SPEED_OF_LIGHT_C
    val h = PhysicalConstants.PLANCK_CONSTANT_H
    val rM = PhysicalConstants.RYDBERG_CONSTANT_RINF * (mu / mE)
    val z2 = atomicNumberZ.toDouble() * atomicNumberZ.toDouble()
    val bindingJ = h * c * rM * z2 / (n.toDouble() * n.toDouble())
    val energyJ = -bindingJ
    val eEv = PhysicalConstants.ELECTRON_VOLT_IN_JOULES
    val aMu = PhysicalConstants.BOHR_RADIUS_A0 * (mE / mu)
    val rN = (n.toDouble() * n.toDouble()) * aMu / atomicNumberZ.toDouble()
    val beta = atomicNumberZ.toDouble() * PhysicalConstants.FINE_STRUCTURE_ALPHA / n.toDouble()
    val note = if (beta > 0.2) {
      "$HYDROGENIC_SCOPE_NOTE. Warning: v/c = ${"%.3f".format(beta)} requires relativistic Dirac theory"
    } else {
      HYDROGENIC_SCOPE_NOTE
    }
    return AtomicResult.Ok(
      HydrogenicEnergyLevelResult(
        modelTier = AtomicModelTier.BOHR_REDUCED_MASS,
        n = n,
        atomicNumberZ = atomicNumberZ,
        reducedMassKg = mu,
        effectiveBohrRadiusM = aMu,
        energyJ = energyJ,
        energyEv = energyJ / eEv,
        bindingEnergyEv = bindingJ / eEv,
        orbitalRadiusM = rN,
        orbitalSpeedMps = beta * c,
        beta = beta,
        totalDegeneracyWithSpin = 2 * n * n,
        scopeNote = note,
      ),
    )
  }

  /**
   * Computes emission/absorption photon properties for a hydrogenic transition between
   * `nUpper` and `nLower` (`nUpper > nLower >= 1`), propagating CODATA `R_∞` uncertainty.
   */
  fun atomicTransition(
    nUpper: Int,
    nLower: Int,
    atomicNumberZ: Int = 1,
    nuclearMassKg: Double? = null,
    upperFineStructureJ: Double? = null,
    lowerFineStructureJ: Double? = null,
  ): AtomicResult<AtomicTransitionResult> {
    if (nLower < 1 || nUpper <= nLower || atomicNumberZ < 1) {
      return AtomicResult.Err(AtomicFailure.InvalidQuantumNumbers("Require Z >= 1 and nUpper > nLower >= 1"))
    }
    val upperLevel = hydrogenicEnergyLevel(nUpper, atomicNumberZ, nuclearMassKg)
    val lowerLevel = hydrogenicEnergyLevel(nLower, atomicNumberZ, nuclearMassKg)
    if (upperLevel is AtomicResult.Err) return upperLevel
    if (lowerLevel is AtomicResult.Err) return lowerLevel
    val u = (upperLevel as AtomicResult.Ok).value
    val lo = (lowerLevel as AtomicResult.Ok).value

    val eEv = PhysicalConstants.ELECTRON_VOLT_IN_JOULES
    var deltaEJ = u.energyJ - lo.energyJ
    var usedFs = false
    if (upperFineStructureJ != null && lowerFineStructureJ != null) {
      val fsU = fineStructureCorrection(nUpper, l = (upperFineStructureJ - 0.5).toInt().coerceAtLeast(0), j = upperFineStructureJ, atomicNumberZ = atomicNumberZ)
      val fsL = fineStructureCorrection(nLower, l = (lowerFineStructureJ - 0.5).toInt().coerceAtLeast(0), j = lowerFineStructureJ, atomicNumberZ = atomicNumberZ)
      if (fsU is AtomicResult.Ok && fsL is AtomicResult.Ok) {
        deltaEJ += (fsU.value.totalShiftEv - fsL.value.totalShiftEv) * eEv
        usedFs = true
      } else {
        return AtomicResult.Err(AtomicFailure.InvalidQuantumNumbers("Invalid fine-structure j values for transition"))
      }
    }
    if (deltaEJ <= 0.0) {
      return AtomicResult.Err(AtomicFailure.OutOfValidityDomain("Transition energy must remain positive"))
    }
    val relUncRinf = PhysicalConstants.RYDBERG_CONSTANT_RINF_UNC / PhysicalConstants.RYDBERG_CONSTANT_RINF
    val uncJ = deltaEJ * relUncRinf
    val h = PhysicalConstants.PLANCK_CONSTANT_H
    val c = PhysicalConstants.SPEED_OF_LIGHT_C
    val freqHz = deltaEJ / h
    val lambdaM = c / freqHz
    val series = if (atomicNumberZ == 1) {
      when (nLower) {
        1 -> "Lyman"
        2 -> "Balmer"
        3 -> "Paschen"
        4 -> "Brackett"
        5 -> "Pfund"
        6 -> "Humphreys"
        else -> "Hydrogen (nLower=$nLower)"
      }
    } else {
      "Hydrogenic Z=$atomicNumberZ (nLower=$nLower)"
    }
    return AtomicResult.Ok(
      AtomicTransitionResult(
        modelTier = if (usedFs) AtomicModelTier.DIRAC_PAULI_FINE_STRUCTURE else AtomicModelTier.BOHR_REDUCED_MASS,
        nUpper = nUpper,
        nLower = nLower,
        atomicNumberZ = atomicNumberZ,
        photonEnergyJ = deltaEJ,
        photonEnergyUncertaintyJ = uncJ,
        photonEnergyEv = deltaEJ / eEv,
        photonEnergyUncertaintyEv = uncJ / eEv,
        frequencyHz = freqHz,
        wavelengthM = lambdaM,
        wavelengthNm = lambdaM * 1e9,
        wavenumberPerM = 1.0 / lambdaM,
        spectralSeries = series,
        includesFineStructure = usedFs,
        scopeNote = "$HYDROGENIC_SCOPE_NOTE. Uncertainty propagated from CODATA R_∞ (neglects nuclear mass uncertainty)",
      ),
    )
  }

  // -------------------------------------------------------------------------
  // Quantum Numbers, Selection Rules, Wavefunctions & Aufbau (Q19–Q21)
  // -------------------------------------------------------------------------

  /** Checks electric-dipole (E1) selection rules between two single-electron states. */
  fun checkElectricDipoleSelectionRule(
    initial: AtomicQuantumNumbers,
    final: AtomicQuantumNumbers,
  ): AtomicResult<SelectionRuleCheckResult> {
    if (!initial.isValid() || !final.isValid()) {
      return AtomicResult.Err(AtomicFailure.InvalidQuantumNumbers("Invalid initial or final quantum numbers"))
    }
    val dL = final.l - initial.l
    val dML = final.mL - initial.mL
    val dMS = final.mS - initial.mS
    val parityChanges = ((initial.l + final.l) % 2) != 0
    val dJ = if (initial.j != null && final.j != null) final.j - initial.j else null
    val lOk = abs(dL) == 1
    val mLOk = abs(dML) <= 1
    val mSOk = abs(dMS) < 1e-9
    val jOk = if (dJ != null) {
      abs(dJ) <= 1.0 + 1e-9 && !(initial.j == 0.0 && final.j == 0.0)
    } else {
      true
    }
    val allowed = lOk && mLOk && mSOk && jOk && parityChanges
    val reasons = mutableListOf<String>()
    if (!lOk) reasons.add("Δl=$dL (require ±1)")
    if (!mLOk) reasons.add("Δm_l=$dML (require 0 or ±1)")
    if (!mSOk) reasons.add("Δm_s=$dMS (require 0)")
    if (!jOk) reasons.add("Δj=$dJ (require 0 or ±1, 0 ↛ 0)")
    return AtomicResult.Ok(
      SelectionRuleCheckResult(
        allowedE1 = allowed,
        deltaL = dL,
        deltaML = dML,
        deltaMS = dMS,
        deltaJ = dJ,
        parityChanges = parityChanges,
        reason = if (allowed) "E1 electric-dipole allowed" else "E1 forbidden: ${reasons.joinToString("; ")}",
      ),
    )
  }

  /**
   * Normalized hydrogenic radial wavefunction `R_{nl}(r)` (units `m^{-3/2}`) reusing EF-2
   * [SpecialFunctions.associatedLaguerreL] and [SpecialFunctions.logFactorial].
   */
  fun hydrogenicRadialWavefunction(
    n: Int,
    l: Int,
    rM: Double,
    atomicNumberZ: Int = 1,
    nuclearMassKg: Double? = null,
  ): AtomicResult<Double> {
    if (n < 1 || l < 0 || l >= n || atomicNumberZ < 1) {
      return AtomicResult.Err(AtomicFailure.InvalidQuantumNumbers("Require Z >= 1, n >= 1, 0 <= l < n"))
    }
    if (!rM.isFinite() || rM < 0.0) {
      return AtomicResult.Err(AtomicFailure.InvalidInput("Radius rM must be finite and >= 0"))
    }
    val mu = reducedElectronMassKg(nuclearMassKg)
      ?: return AtomicResult.Err(AtomicFailure.InvalidInput("nuclearMassKg must be finite and > 0"))
    val aMu = PhysicalConstants.BOHR_RADIUS_A0 * (PhysicalConstants.ELECTRON_MASS_KG / mu)
    val scale = (2.0 * atomicNumberZ.toDouble()) / (n.toDouble() * aMu)
    val rho = scale * rM
    val logNorm = 1.5 * ln(scale) + 0.5 * (
      SpecialFunctions.logFactorial(n - l - 1) -
        ln(2.0 * n.toDouble()) -
        SpecialFunctions.logFactorial(n + l)
      )
    val lag = SpecialFunctions.associatedLaguerreL(n - l - 1, (2 * l + 1).toDouble(), rho)
    val rhoPowL = if (l == 0) 1.0 else rho.pow(l)
    return AtomicResult.Ok(exp(logNorm - 0.5 * rho) * rhoPowL * lag)
  }

  /** Radial probability density `P_{nl}(r) = r² |R_{nl}(r)|²` (units `m^{-1}`). */
  fun hydrogenicRadialProbabilityDensity(
    n: Int,
    l: Int,
    rM: Double,
    atomicNumberZ: Int = 1,
    nuclearMassKg: Double? = null,
  ): AtomicResult<Double> {
    val rad = hydrogenicRadialWavefunction(n, l, rM, atomicNumberZ, nuclearMassKg)
    return when (rad) {
      is AtomicResult.Err -> rad
      is AtomicResult.Ok -> AtomicResult.Ok(rM * rM * rad.value * rad.value)
    }
  }

  /** Full complex hydrogenic orbital `ψ_{nlm}(r, θ, φ) = R_{nl}(r) Y_l^m(θ, φ)`. */
  fun hydrogenicWavefunction(
    quantumNumbers: AtomicQuantumNumbers,
    rM: Double,
    thetaRad: Double,
    phiRad: Double,
    atomicNumberZ: Int = 1,
    nuclearMassKg: Double? = null,
  ): AtomicResult<HydrogenicWavefunctionResult> {
    if (!quantumNumbers.isValid() || atomicNumberZ < 1) {
      return AtomicResult.Err(AtomicFailure.InvalidQuantumNumbers("Invalid quantum numbers or Z < 1"))
    }
    if (!rM.isFinite() || rM < 0.0 || !thetaRad.isFinite() || thetaRad !in 0.0..PI || !phiRad.isFinite()) {
      return AtomicResult.Err(AtomicFailure.InvalidInput("Require finite r >= 0, theta in [0, pi], and finite phi"))
    }
    val radRes = hydrogenicRadialWavefunction(quantumNumbers.n, quantumNumbers.l, rM, atomicNumberZ, nuclearMassKg)
    if (radRes is AtomicResult.Err) return radRes
    val rVal = (radRes as AtomicResult.Ok).value
    val yVal = SpecialFunctions.sphericalHarmonic(quantumNumbers.l, quantumNumbers.mL, thetaRad, phiRad)
    val psi = Complex(rVal * yVal.re, rVal * yVal.im)
    val absPsi2 = psi.re * psi.re + psi.im * psi.im
    return AtomicResult.Ok(
      HydrogenicWavefunctionResult(
        modelTier = AtomicModelTier.SCHRODINGER_HYDROGENIC,
        radialValueMNeg3Halves = rVal,
        sphericalHarmonicValue = yVal,
        psiMNeg3Halves = psi,
        probabilityDensityPerM3 = absPsi2,
        radialProbabilityDensityPerM = rM * rM * rVal * rVal,
        scopeNote = HYDROGENIC_SCOPE_NOTE,
      ),
    )
  }

  /** Idealized Madelung `(n + l, n)` Aufbau electron configuration for neutral atoms (`Z = 1..118`). */
  fun electronConfigurationAufbau(atomicNumberZ: Int): AtomicResult<ElectronConfigurationResult> {
    if (atomicNumberZ !in 1..118) {
      return AtomicResult.Err(AtomicFailure.InvalidInput("Require neutral atom Z in 1..118"))
    }
    val orderedSubshells = mutableListOf<Pair<Int, Int>>()
    for (n in 1..8) {
      for (l in 0 until minOf(n, 4)) {
        if (n + l <= 8) orderedSubshells.add(n to l)
      }
    }
    orderedSubshells.sortWith(compareBy({ it.first + it.second }, { it.first }))
    var remaining = atomicNumberZ
    val filled = mutableListOf<SubshellOccupancy>()
    for ((n, l) in orderedSubshells) {
      if (remaining <= 0) break
      val cap = 2 * (2 * l + 1)
      val count = minOf(remaining, cap)
      val label = "$n${SUBSHELL_LETTERS.getOrElse(l) { '?' }}"
      filled.add(SubshellOccupancy(n = n, l = l, label = label, electrons = count))
      remaining -= count
    }
    return AtomicResult.Ok(
      ElectronConfigurationResult(
        modelTier = AtomicModelTier.AUFBAU_IDEALIZED,
        atomicNumberZ = atomicNumberZ,
        notation = filled.joinToString(" ") { "${it.label}${it.electrons}" },
        subshells = filled,
        scopeNote = "Idealized Madelung (n+l, n) Aufbau rule; does not include exchange exceptions (e.g., Cr, Cu, Pd, Ag, Au)",
      ),
    )
  }

  // -------------------------------------------------------------------------
  // Fine Structure, Hyperfine, Zeeman & Stark Effects (Q22–Q25)
  // -------------------------------------------------------------------------

  /** Leading `O((Zα)^4)` Dirac–Pauli fine-structure correction for hydrogenic `(n, l, j)`. */
  fun fineStructureCorrection(
    n: Int,
    l: Int,
    j: Double,
    atomicNumberZ: Int = 1,
    nuclearMassKg: Double? = null,
  ): AtomicResult<FineStructureResult> {
    if (n < 1 || l < 0 || l >= n || atomicNumberZ < 1) {
      return AtomicResult.Err(AtomicFailure.InvalidQuantumNumbers("Require Z >= 1, n >= 1, 0 <= l < n"))
    }
    val validJ = if (l == 0) abs(j - 0.5) <= 1e-9 else (abs(j - (l - 0.5)) <= 1e-9 || abs(j - (l + 0.5)) <= 1e-9)
    if (!j.isFinite() || !validJ) {
      return AtomicResult.Err(AtomicFailure.InvalidQuantumNumbers("Invalid j=$j for l=$l"))
    }
    val base = hydrogenicEnergyLevel(n, atomicNumberZ, nuclearMassKg)
    if (base is AtomicResult.Err) return base
    val e0Ev = (base as AtomicResult.Ok).value.energyEv
    val absE0Ev = abs(e0Ev)
    val zAlpha = atomicNumberZ.toDouble() * PhysicalConstants.FINE_STRUCTURE_ALPHA
    val zAlpha2 = zAlpha * zAlpha
    val nD = n.toDouble()
    val totalEv = -absE0Ev * (zAlpha2 / (nD * nD)) * (nD / (j + 0.5) - 0.75)
    val soEv = if (l == 0) {
      0.0
    } else {
      val lD = l.toDouble()
      val dot = j * (j + 1.0) - lD * (lD + 1.0) - 0.75
      absE0Ev * zAlpha2 * dot / (2.0 * nD * lD * (lD + 0.5) * (lD + 1.0))
    }
    val relKinDarwinEv = totalEv - soEv
    val totalHz = totalEv * PhysicalConstants.ELECTRON_VOLT_IN_JOULES / PhysicalConstants.PLANCK_CONSTANT_H
    val validPert = zAlpha < Z_ALPHA_PERTURBATION_LIMIT
    return AtomicResult.Ok(
      FineStructureResult(
        modelTier = AtomicModelTier.DIRAC_PAULI_FINE_STRUCTURE,
        n = n,
        l = l,
        j = j,
        atomicNumberZ = atomicNumberZ,
        unperturbedEnergyEv = e0Ev,
        relativisticKineticAndDarwinEv = relKinDarwinEv,
        spinOrbitEv = soEv,
        totalShiftEv = totalEv,
        totalShiftHz = totalHz,
        zAlpha = zAlpha,
        perturbationValid = validPert,
        scopeNote = if (validPert) {
          "Leading O((Zα)^4) Dirac–Pauli shift (excludes Lamb shift & hyperfine)"
        } else {
          "Warning: Zα=${"%.3f".format(zAlpha)} >= $Z_ALPHA_PERTURBATION_LIMIT; perturbative expansion breaks down"
        },
      ),
    )
  }

  /** Benchmark hydrogen `1s` ground-state hyperfine splitting (`21 cm` transition). */
  fun hydrogenGroundStateHyperfine(): HyperfineSplittingResult {
    val freq = HYDROGEN_21CM_FREQ_HZ
    val dEJ = PhysicalConstants.PLANCK_CONSTANT_H * freq
    val dEEv = dEJ / PhysicalConstants.ELECTRON_VOLT_IN_JOULES
    val lambdaM = PhysicalConstants.SPEED_OF_LIGHT_C / freq
    return HyperfineSplittingResult(
      modelTier = AtomicModelTier.HYPERFINE_H_21CM,
      energyShiftJ = dEJ,
      energyShiftEv = dEEv,
      frequencyHz = freq,
      wavelengthM = lambdaM,
      scopeNote = "Hydrogen 1s (F=1 -> F=0) magnetic-dipole hyperfine benchmark transition",
    )
  }

  /** General magnetic-dipole hyperfine energy shift `ΔE_hf = (A/2) [F(F+1) - I(I+1) - J(J+1)]`. */
  fun hyperfineSplitting(
    hyperfineConstantAJ: Double,
    nuclearSpinI: Double,
    totalElectronJ: Double,
    totalAtomicF: Double,
  ): AtomicResult<HyperfineSplittingResult> {
    if (!hyperfineConstantAJ.isFinite() || !nuclearSpinI.isFinite() || nuclearSpinI < 0.0 ||
      !totalElectronJ.isFinite() || totalElectronJ < 0.0 || !totalAtomicF.isFinite()
    ) {
      return AtomicResult.Err(AtomicFailure.InvalidInput("Inputs must be finite with I, J >= 0"))
    }
    val fMin = abs(nuclearSpinI - totalElectronJ)
    val fMax = nuclearSpinI + totalElectronJ
    if (totalAtomicF < fMin - 1e-9 || totalAtomicF > fMax + 1e-9) {
      return AtomicResult.Err(AtomicFailure.InvalidQuantumNumbers("Require F in [|I-J|, I+J] = [$fMin, $fMax]"))
    }
    val k = totalAtomicF * (totalAtomicF + 1.0) -
      nuclearSpinI * (nuclearSpinI + 1.0) -
      totalElectronJ * (totalElectronJ + 1.0)
    val dEJ = 0.5 * hyperfineConstantAJ * k
    val freqHz = dEJ / PhysicalConstants.PLANCK_CONSTANT_H
    val lambda = if (abs(freqHz) > 0.0) PhysicalConstants.SPEED_OF_LIGHT_C / abs(freqHz) else null
    return AtomicResult.Ok(
      HyperfineSplittingResult(
        modelTier = AtomicModelTier.HYPERFINE_GENERAL,
        energyShiftJ = dEJ,
        energyShiftEv = dEJ / PhysicalConstants.ELECTRON_VOLT_IN_JOULES,
        frequencyHz = freqHz,
        wavelengthM = lambda,
        scopeNote = "First-order magnetic-dipole hyperfine interaction (neglects electric quadrupole B term)",
      ),
    )
  }

  /**
   * Computes weak-field anomalous Zeeman or strong-field Paschen–Back energy shift.
   *
   * When [forcePaschenBack] is `false` and [fineStructureScaleJ] is provided, selects weak-field
   * when `μ_B |B| < 0.1 ΔE_fs` and strong-field when `μ_B |B| > 10 ΔE_fs` (flagging intermediate
   * crossover explicitly).
   */
  fun zeemanEffect(
    l: Int,
    s: Double,
    j: Double,
    mJ: Double,
    bFieldT: Double,
    mL: Int = 0,
    mS: Double = s,
    fineStructureScaleJ: Double? = null,
    forcePaschenBack: Boolean = false,
    gS: Double = ELECTRON_G_S,
  ): AtomicResult<ZeemanEffectResult> {
    if (l < 0 || !s.isFinite() || s < 0.0 || !j.isFinite() || j < 0.0 ||
      !mJ.isFinite() || abs(mJ) > j + 1e-9 || !bFieldT.isFinite() || !gS.isFinite()
    ) {
      return AtomicResult.Err(AtomicFailure.InvalidQuantumNumbers("Invalid angular momentum or magnetic field inputs"))
    }
    if (j < abs(l - s) - 1e-9 || j > l + s + 1e-9) {
      return AtomicResult.Err(AtomicFailure.InvalidQuantumNumbers("Require j in [|l-s|, l+s]"))
    }
    val gJ = if (j == 0.0) {
      0.0
    } else {
      1.0 + (gS - 1.0) * (j * (j + 1.0) + s * (s + 1.0) - l.toDouble() * (l + 1.0)) / (2.0 * j * (j + 1.0))
    }
    val muBB = PhysicalConstants.BOHR_MAGNETON_MUB * bFieldT
    val absMuBB = abs(muBB)
    val regime = when {
      forcePaschenBack -> ZeemanRegime.STRONG_FIELD_PASCHEN_BACK
      fineStructureScaleJ != null && fineStructureScaleJ > 0.0 -> when {
        absMuBB < 0.1 * fineStructureScaleJ -> ZeemanRegime.WEAK_FIELD_ANOMALOUS
        absMuBB > 10.0 * fineStructureScaleJ -> ZeemanRegime.STRONG_FIELD_PASCHEN_BACK
        else -> ZeemanRegime.INTERMEDIATE_CROSSOVER
      }
      else -> ZeemanRegime.WEAK_FIELD_ANOMALOUS
    }
    val useStrong = regime == ZeemanRegime.STRONG_FIELD_PASCHEN_BACK
    if (useStrong && (abs(mL) > l || abs(mS) > s + 1e-9)) {
      return AtomicResult.Err(AtomicFailure.InvalidQuantumNumbers("Require |mL| <= l and |mS| <= s for Paschen–Back"))
    }
    val shiftJ = if (useStrong) muBB * (mL.toDouble() + gS * mS) else muBB * gJ * mJ
    val note = when (regime) {
      ZeemanRegime.WEAK_FIELD_ANOMALOUS -> "First-order weak-field anomalous Zeeman (μ_B B << ΔE_fs)"
      ZeemanRegime.STRONG_FIELD_PASCHEN_BACK -> "Strong-field Paschen–Back limit (μ_B B >> ΔE_fs)"
      ZeemanRegime.INTERMEDIATE_CROSSOVER ->
        "Intermediate crossover (0.1 ΔE_fs <= μ_B B <= 10 ΔE_fs); returned weak-field estimate, exact diagonalization required"
    }
    return AtomicResult.Ok(
      ZeemanEffectResult(
        modelTier = if (useStrong) AtomicModelTier.PASCHEN_BACK_STRONG_FIELD else AtomicModelTier.ZEEMAN_WEAK_FIELD,
        regime = regime,
        landeGJ = gJ,
        energyShiftJ = shiftJ,
        energyShiftEv = shiftJ / PhysicalConstants.ELECTRON_VOLT_IN_JOULES,
        frequencyShiftHz = shiftJ / PhysicalConstants.PLANCK_CONSTANT_H,
        bohrMagnetonTimesBJ = muBB,
        scopeNote = note,
      ),
    )
  }

  /**
   * Computes ground-state (`n = 1`) quadratic Stark shift or excited-state (`n >= 2`) linear
   * Stark shift using parabolic quantum numbers `(n1, n2)` for a hydrogenic atom.
   */
  fun starkEffect(
    n: Int,
    electricFieldVPerM: Double,
    atomicNumberZ: Int = 1,
    n1: Int = 0,
    n2: Int = 0,
    mAbs: Int = 0,
  ): AtomicResult<StarkEffectResult> {
    if (n < 1 || atomicNumberZ < 1) {
      return AtomicResult.Err(AtomicFailure.InvalidQuantumNumbers("Require n >= 1 and Z >= 1"))
    }
    if (!electricFieldVPerM.isFinite()) {
      return AtomicResult.Err(AtomicFailure.InvalidInput("electricFieldVPerM must be finite"))
    }
    val e = PhysicalConstants.ELEMENTARY_CHARGE_E
    val a0 = PhysicalConstants.BOHR_RADIUS_A0
    val zD = atomicNumberZ.toDouble()
    return if (n == 1) {
      val alpha0 = 4.5 * (4.0 * PI * PhysicalConstants.VACUUM_PERMITTIVITY_EPS0) * (a0 * a0 * a0) / (zD.pow(4))
      val shiftJ = -0.5 * alpha0 * electricFieldVPerM * electricFieldVPerM
      AtomicResult.Ok(
        StarkEffectResult(
          modelTier = AtomicModelTier.STARK_QUADRATIC,
          atomicNumberZ = atomicNumberZ,
          n = 1,
          energyShiftJ = shiftJ,
          energyShiftEv = shiftJ / e,
          frequencyShiftHz = shiftJ / PhysicalConstants.PLANCK_CONSTANT_H,
          polarizabilitySI = alpha0,
          scopeNote = "Exact hydrogenic 1s second-order quadratic Stark shift (α_0 = 9/2 · 4πε₀ a₀³ / Z⁴)",
        ),
      )
    } else {
      if (n1 < 0 || n2 < 0 || mAbs < 0 || n1 + n2 + mAbs != n - 1) {
        return AtomicResult.Err(
          AtomicFailure.InvalidQuantumNumbers("Parabolic quantum numbers require n1,n2,mAbs >= 0 and n1+n2+mAbs = n-1"),
        )
      }
      val shiftJ = 1.5 * (n.toDouble() / zD) * (n1 - n2).toDouble() * e * a0 * electricFieldVPerM
      AtomicResult.Ok(
        StarkEffectResult(
          modelTier = AtomicModelTier.STARK_LINEAR,
          atomicNumberZ = atomicNumberZ,
          n = n,
          energyShiftJ = shiftJ,
          energyShiftEv = shiftJ / e,
          frequencyShiftHz = shiftJ / PhysicalConstants.PLANCK_CONSTANT_H,
          polarizabilitySI = null,
          scopeNote = "First-order hydrogenic linear Stark shift (neglects fine structure; requires e a₀ n E >> ΔE_fs)",
        ),
      )
    }
  }

  /** Thermal equilibrium two-level population ratio bridging to `optics/LaserPhysicsEngine`. */
  fun boltzmannTwoLevelPopulation(
    energyGapJ: Double,
    temperatureK: Double,
    gUpper: Double = 1.0,
    gLower: Double = 1.0,
  ): AtomicResult<BoltzmannPopulationResult> {
    if (!energyGapJ.isFinite() || energyGapJ < 0.0 || !temperatureK.isFinite() || temperatureK <= 0.0 ||
      !gUpper.isFinite() || gUpper <= 0.0 || !gLower.isFinite() || gLower <= 0.0
    ) {
      return AtomicResult.Err(AtomicFailure.InvalidInput("Require finite energyGap >= 0, T > 0, and gUpper, gLower > 0"))
    }
    val x = energyGapJ / (PhysicalConstants.BOLTZMANN_CONSTANT_KB * temperatureK)
    val ratio = if (x > 700.0) 0.0 else (gUpper / gLower) * exp(-x)
    val pLower = 1.0 / (1.0 + ratio)
    val pUpper = ratio * pLower
    return AtomicResult.Ok(
      BoltzmannPopulationResult(
        modelTier = AtomicModelTier.BOLTZMANN_EQUILIBRIUM,
        upperOverLowerRatio = ratio,
        lowerFraction = pLower,
        upperFraction = pUpper,
        temperatureK = temperatureK,
      ),
    )
  }

  private fun reducedElectronMassKg(nuclearMassKg: Double?): Double? {
    val mE = PhysicalConstants.ELECTRON_MASS_KG
    if (nuclearMassKg == null) return mE
    if (!nuclearMassKg.isFinite() || nuclearMassKg <= 0.0) return null
    return (mE * nuclearMassKg) / (mE + nuclearMassKg)
  }
}
