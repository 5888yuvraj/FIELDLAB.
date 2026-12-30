package com.example.physics.nuclear

import com.example.physics.foundations.PhysicalConstants
import com.example.physics.foundations.SeededRng
import com.example.physics.foundations.SpecialFunctions
import com.example.physics.relativity.RelativityEngine
import com.example.physics.relativity.RelativityResult
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.expm1
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Pure Kotlin/JVM nuclear physics engine grounded strictly in authoritative Branch Q group
 * **`Q-F`** (`Nuclear physics`, `Q76–Q90`, grouped outline per `DQI-001` — no fabricated Q IDs).
 *
 * **Reuse & data-provenance boundaries:**
 * - Reuses EF-2 [PhysicalConstants] (CODATA 2022 masses/constants) and [SpecialFunctions.logFactorial],
 *   EF-3 [SeededRng.nextPoisson] for stochastic counting draws, and EF-13
 *   [RelativityEngine.fixedTargetThresholdEnergy] for reaction thresholds.
 * - **No fabricated nuclide table:** mass-defect, Q-value, decay, and reaction routines require
 *   explicit caller-supplied atomic/nuclear masses in `u` (or `kg`), or explicitly tag liquid-drop
 *   estimates as [NuclearModelTier.SEMF_LIQUID_DROP].
 * - Internal calculations use SI (`J`, `kg`, `m`, `s`, `Bq`, `Gy`, `Sv`); convenience MeV/Ci/fm/barn
 *   outputs are explicitly named.
 */
object NuclearPhysicsEngine {
  private val LN2: Double = ln(2.0)

  /** Exact conversion factor: 1 MeV in joules. */
  const val MEV_IN_JOULES: Double = 1.0e6 * PhysicalConstants.ELECTRON_VOLT_IN_JOULES

  /** CODATA 2022 atomic mass unit energy equivalent `1 u c²` in MeV (`≈ 931.49410372 MeV`). */
  val AMU_ENERGY_MEV: Double =
    (PhysicalConstants.ATOMIC_MASS_CONSTANT_KG * PhysicalConstants.SPEED_OF_LIGHT_C * PhysicalConstants.SPEED_OF_LIGHT_C) / MEV_IN_JOULES

  /** Exact conventional Curie in becquerels (`1 Ci = 3.7e10 Bq`). */
  const val CURIE_IN_BQ: Double = 3.7e10

  /** Exact barn in square meters (`1 b = 1e-28 m²`). */
  const val BARN_IN_M2: Double = 1.0e-28

  /** Reference neutral atomic masses for hydrogen-1 and helium-4 are derived from CODATA constituent estimates if caller omits them. */
  val PROTON_MASS_U: Double = PhysicalConstants.PROTON_MASS_KG / PhysicalConstants.ATOMIC_MASS_CONSTANT_KG
  val NEUTRON_MASS_U: Double = PhysicalConstants.NEUTRON_MASS_KG / PhysicalConstants.ATOMIC_MASS_CONSTANT_KG
  val ELECTRON_MASS_U: Double = PhysicalConstants.ELECTRON_MASS_KG / PhysicalConstants.ATOMIC_MASS_CONSTANT_KG
  val HYDROGEN_1_APPROX_U: Double = PROTON_MASS_U + ELECTRON_MASS_U - 13.605693e-6 / AMU_ENERGY_MEV

  /** Empirical nuclear radius constant `r_0 ≈ 1.2 fm` (typical range `1.2–1.25 fm`). */
  const val DEFAULT_R0_FM: Double = 1.20

  // -------------------------------------------------------------------------
  // Q76–Q78: Nuclide Classification, Radius, Binding Energy & SEMF
  // -------------------------------------------------------------------------

  /** Classifies relationship between two nuclides (isotope, isobar, isotone, same, unrelated). */
  fun classifyRelation(a: Nuclide, b: Nuclide): NuclideRelation = when {
    a.protonsZ == b.protonsZ && a.massNumberA == b.massNumberA -> NuclideRelation.SAME_NUCLIDE
    a.protonsZ == b.protonsZ -> NuclideRelation.ISOTOPE
    a.massNumberA == b.massNumberA -> NuclideRelation.ISOBAR
    a.neutronsN == b.neutronsN -> NuclideRelation.ISOTONE
    else -> NuclideRelation.UNRELATED
  }

  /** Empirical liquid-drop nuclear radius `R = r_0 A^{1/3}` and constant nuclear density estimate. */
  fun nuclearRadius(massNumberA: Int, r0Fm: Double = DEFAULT_R0_FM): NuclearResult<NuclearRadiusResult> {
    if (massNumberA < 1 || !r0Fm.isFinite() || r0Fm <= 0.0) {
      return NuclearResult.Err(NuclearFailure.InvalidInput("Require A >= 1 and finite r0Fm > 0"))
    }
    val rFm = r0Fm * massNumberA.toDouble().pow(1.0 / 3.0)
    val rM = rFm * 1.0e-15
    val volM3 = (4.0 / 3.0) * kotlin.math.PI * rM * rM * rM
    val approxMassKg = massNumberA.toDouble() * PhysicalConstants.ATOMIC_MASS_CONSTANT_KG
    val volFm3 = (4.0 / 3.0) * kotlin.math.PI * rFm * rFm * rFm
    return NuclearResult.Ok(
      NuclearRadiusResult(
        modelTier = NuclearModelTier.SEMF_LIQUID_DROP,
        radiusM = rM,
        radiusFm = rFm,
        volumeM3 = volM3,
        approximateMassDensityKgPerM3 = approxMassKg / volM3,
        nucleonNumberDensityPerFm3 = massNumberA.toDouble() / volFm3,
        scopeNote = "Empirical R = r_0 A^(1/3) scaling (r_0=$r0Fm fm); neglects halo/deformation/shell effects",
      ),
    )
  }

  /**
   * Computes nuclear mass defect and binding energy from an explicit **neutral atomic mass**
   * [atomicMassU] (in unified atomic mass units `u`).
   */
  fun bindingEnergyFromAtomicMass(
    nuclide: Nuclide,
    atomicMassU: Double,
    hydrogen1MassU: Double = HYDROGEN_1_APPROX_U,
  ): NuclearResult<BindingEnergyResult> {
    if (!atomicMassU.isFinite() || atomicMassU <= 0.0 || !hydrogen1MassU.isFinite() || hydrogen1MassU <= 0.0) {
      return NuclearResult.Err(NuclearFailure.InvalidInput("Atomic masses must be finite and > 0"))
    }
    val dmU = nuclide.protonsZ * hydrogen1MassU + nuclide.neutronsN * NEUTRON_MASS_U - atomicMassU
    val dmKg = dmU * PhysicalConstants.ATOMIC_MASS_CONSTANT_KG
    val bMev = dmU * AMU_ENERGY_MEV
    val bJ = bMev * MEV_IN_JOULES
    return NuclearResult.Ok(
      BindingEnergyResult(
        modelTier = NuclearModelTier.EXPLICIT_MASS_INPUT,
        massDefectKg = dmKg,
        massDefectU = dmU,
        bindingEnergyJ = bJ,
        bindingEnergyMev = bMev,
        bindingEnergyPerNucleonMev = bMev / nuclide.massNumberA.toDouble(),
        isBound = bMev > 0.0,
        scopeNote = "Computed from caller-supplied neutral atomic mass (atomic electron binding neglected ~10^-5 relative)",
      ),
    )
  }

  /** Bethe–Weizsäcker semi-empirical mass formula (SEMF) binding energy and beta-stability ridge. */
  fun semiEmpiricalMassFormula(
    nuclide: Nuclide,
    params: SemfParametersMev = SemfParametersMev(),
  ): NuclearResult<SemfResult> {
    val a = nuclide.massNumberA.toDouble()
    val z = nuclide.protonsZ.toDouble()
    val n = nuclide.neutronsN.toDouble()
    val vol = params.aV * a
    val surf = -params.aS * a.pow(2.0 / 3.0)
    val coul = if (nuclide.protonsZ <= 1) 0.0 else -params.aC * z * (z - 1.0) / a.pow(1.0 / 3.0)
    val asym = -params.aA * (a - 2.0 * z) * (a - 2.0 * z) / a
    val pair = when {
      nuclide.massNumberA % 2 != 0 -> 0.0
      nuclide.protonsZ % 2 == 0 -> params.aP / sqrt(a)
      else -> -params.aP / sqrt(a)
    }
    val bTot = vol + surf + coul + asym + pair
    val mPredU = nuclide.protonsZ * HYDROGEN_1_APPROX_U + n * NEUTRON_MASS_U - bTot / AMU_ENERGY_MEV
    val zStar = (2.0 * params.aA + params.aC / (2.0 * a.pow(1.0 / 3.0)))
      .let { denom -> (0.5 * a) / (1.0 + (params.aC / (4.0 * params.aA)) * a.pow(2.0 / 3.0)) }
    val warn = if (nuclide.massNumberA < 20) " (low-A caution: SEMF inaccurate for A < 20)" else ""
    return NuclearResult.Ok(
      SemfResult(
        modelTier = NuclearModelTier.SEMF_LIQUID_DROP,
        volumeTermMev = vol,
        surfaceTermMev = surf,
        coulombTermMev = coul,
        asymmetryTermMev = asym,
        pairingTermMev = pair,
        totalBindingEnergyMev = bTot,
        bindingEnergyPerNucleonMev = bTot / a,
        predictedAtomicMassU = mPredU,
        mostStableZForA = zStar,
        scopeNote = "${params.sourceNote}. Omits shell/magic-number structure and nuclear deformation$warn",
      ),
    )
  }

  // -------------------------------------------------------------------------
  // Q82–Q84: Alpha, Beta−, Beta+, Electron Capture & Gamma Decay Energetics
  // -------------------------------------------------------------------------

  /** Exact neutral-atomic-mass alpha decay Q-value `Q = (M_P - M_D - M_He4) c²` with recoil split. */
  fun alphaDecayQValue(
    parentA: Int,
    parentAtomicMassU: Double,
    daughterAtomicMassU: Double,
    he4AtomicMassU: Double,
  ): NuclearResult<DecayQValueResult> {
    if (parentA <= 4 || parentAtomicMassU <= 0.0 || daughterAtomicMassU <= 0.0 || he4AtomicMassU <= 0.0) {
      return NuclearResult.Err(NuclearFailure.InvalidInput("Require parentA > 4 and positive finite atomic masses"))
    }
    val qMev = (parentAtomicMassU - daughterAtomicMassU - he4AtomicMassU) * AMU_ENERGY_MEV
    val eAlpha = if (qMev > 0.0) qMev * (parentA - 4).toDouble() / parentA.toDouble() else null
    val eRec = if (qMev > 0.0 && eAlpha != null) qMev - eAlpha else null
    return NuclearResult.Ok(
      DecayQValueResult(
        modelTier = NuclearModelTier.EXPLICIT_MASS_INPUT,
        mode = NuclearDecayMode.ALPHA,
        qValueJ = qMev * MEV_IN_JOULES,
        qValueMev = qMev,
        energeticallyAllowed = qMev > 0.0,
        emittedParticleKineticEnergyMev = eAlpha,
        daughterRecoilEnergyMev = eRec,
        scopeNote = "Non-relativistic two-body recoil split from explicit neutral atomic masses",
      ),
    )
  }

  /** Exact neutral-atomic-mass beta-minus decay Q-value `Q = (M_P - M_D) c²`. */
  fun betaMinusQValue(parentAtomicMassU: Double, daughterAtomicMassU: Double): NuclearResult<DecayQValueResult> {
    if (!parentAtomicMassU.isFinite() || parentAtomicMassU <= 0.0 || !daughterAtomicMassU.isFinite() || daughterAtomicMassU <= 0.0) {
      return NuclearResult.Err(NuclearFailure.InvalidInput("Atomic masses must be finite and > 0"))
    }
    val qMev = (parentAtomicMassU - daughterAtomicMassU) * AMU_ENERGY_MEV
    return NuclearResult.Ok(
      DecayQValueResult(
        modelTier = NuclearModelTier.EXPLICIT_MASS_INPUT,
        mode = NuclearDecayMode.BETA_MINUS,
        qValueJ = qMev * MEV_IN_JOULES,
        qValueMev = qMev,
        energeticallyAllowed = qMev > 0.0,
        emittedParticleKineticEnergyMev = null, // shared continuously with antineutrino
        daughterRecoilEnergyMev = null,
        scopeNote = "Q-value is maximum electron endpoint kinetic energy (three-body spectrum shared with ν̄_e)",
      ),
    )
  }

  /** Exact neutral-atomic-mass positron-emission Q-value `Q = (M_P - M_D - 2 m_e) c²`. */
  fun betaPlusQValue(parentAtomicMassU: Double, daughterAtomicMassU: Double): NuclearResult<DecayQValueResult> {
    if (!parentAtomicMassU.isFinite() || parentAtomicMassU <= 0.0 || !daughterAtomicMassU.isFinite() || daughterAtomicMassU <= 0.0) {
      return NuclearResult.Err(NuclearFailure.InvalidInput("Atomic masses must be finite and > 0"))
    }
    val qMev = (parentAtomicMassU - daughterAtomicMassU - 2.0 * ELECTRON_MASS_U) * AMU_ENERGY_MEV
    return NuclearResult.Ok(
      DecayQValueResult(
        modelTier = NuclearModelTier.EXPLICIT_MASS_INPUT,
        mode = NuclearDecayMode.BETA_PLUS,
        qValueJ = qMev * MEV_IN_JOULES,
        qValueMev = qMev,
        energeticallyAllowed = qMev > 0.0,
        emittedParticleKineticEnergyMev = null,
        daughterRecoilEnergyMev = null,
        scopeNote = "Includes exact 2 m_e c² (≈1.022 MeV) atomic-mass positron threshold",
      ),
    )
  }

  /** Exact neutral-atomic-mass electron-capture Q-value `Q = (M_P - M_D) c²` (neglecting shell binding). */
  fun electronCaptureQValue(parentAtomicMassU: Double, daughterAtomicMassU: Double): NuclearResult<DecayQValueResult> {
    if (!parentAtomicMassU.isFinite() || parentAtomicMassU <= 0.0 || !daughterAtomicMassU.isFinite() || daughterAtomicMassU <= 0.0) {
      return NuclearResult.Err(NuclearFailure.InvalidInput("Atomic masses must be finite and > 0"))
    }
    val qMev = (parentAtomicMassU - daughterAtomicMassU) * AMU_ENERGY_MEV
    return NuclearResult.Ok(
      DecayQValueResult(
        modelTier = NuclearModelTier.EXPLICIT_MASS_INPUT,
        mode = NuclearDecayMode.ELECTRON_CAPTURE,
        qValueJ = qMev * MEV_IN_JOULES,
        qValueMev = qMev,
        energeticallyAllowed = qMev > 0.0,
        emittedParticleKineticEnergyMev = if (qMev > 0.0) qMev else null, // monoenergetic neutrino
        daughterRecoilEnergyMev = null,
        scopeNote = "Neglects atomic electron capture shell binding energy (keV scale)",
      ),
    )
  }

  /** Gamma transition photon energy accounting for exact relativistic nuclear recoil. */
  fun gammaTransition(transitionEnergyJ: Double, nucleusMassKg: Double): NuclearResult<GammaTransitionResult> {
    if (!transitionEnergyJ.isFinite() || transitionEnergyJ <= 0.0 || !nucleusMassKg.isFinite() || nucleusMassKg <= 0.0) {
      return NuclearResult.Err(NuclearFailure.InvalidInput("Require finite transitionEnergyJ > 0 and nucleusMassKg > 0"))
    }
    val mc2 = nucleusMassKg * PhysicalConstants.SPEED_OF_LIGHT_C * PhysicalConstants.SPEED_OF_LIGHT_C
    // Exact relativistic 2-body decay of excited state M* = M + ΔE/c² -> M + γ:
    // E_γ = ΔE (1 + ΔE / (2 M c²)) / (1 + ΔE / (M c²))
    val ratio = transitionEnergyJ / mc2
    val eGamma = transitionEnergyJ * (1.0 + 0.5 * ratio) / (1.0 + ratio)
    val eRecoil = transitionEnergyJ - eGamma
    val lambda = PhysicalConstants.PLANCK_CONSTANT_H * PhysicalConstants.SPEED_OF_LIGHT_C / eGamma
    return NuclearResult.Ok(
      GammaTransitionResult(
        modelTier = NuclearModelTier.EXACT_CONSERVATION_LAW,
        transitionEnergyJ = transitionEnergyJ,
        photonEnergyJ = eGamma,
        photonEnergyMev = eGamma / MEV_IN_JOULES,
        recoilEnergyEv = eRecoil / PhysicalConstants.ELECTRON_VOLT_IN_JOULES,
        wavelengthM = lambda,
      ),
    )
  }

  // -------------------------------------------------------------------------
  // Q79–Q81: Exponential Decay, Bateman Chains & Counting Statistics
  // -------------------------------------------------------------------------

  /** Exact exponential radioactive decay using cancellation-safe `expm1` for small `λ t`. */
  fun exponentialDecay(
    initialNucleiN0: Double,
    halfLifeS: Double,
    elapsedTimeS: Double,
  ): NuclearResult<RadioactiveDecayResult> {
    if (!initialNucleiN0.isFinite() || initialNucleiN0 < 0.0 || !halfLifeS.isFinite() || halfLifeS <= 0.0 ||
      !elapsedTimeS.isFinite() || elapsedTimeS < 0.0
    ) {
      return NuclearResult.Err(NuclearFailure.InvalidInput("Require N0 >= 0, halfLifeS > 0, elapsedTimeS >= 0"))
    }
    val lambda = LN2 / halfLifeS
    val meanLife = 1.0 / lambda
    val lt = lambda * elapsedTimeS
    val surv = if (lt > 745.0) 0.0 else exp(-lt)
    val decayedFrac = if (lt > 745.0) 1.0 else -expm1(-lt)
    val rem = initialNucleiN0 * surv
    val activity = lambda * rem
    return NuclearResult.Ok(
      RadioactiveDecayResult(
        modelTier = NuclearModelTier.EXPONENTIAL_DECAY_EXACT,
        decayConstantPerS = lambda,
        halfLifeS = halfLifeS,
        meanLifetimeS = meanLife,
        remainingNuclei = rem,
        decayedNuclei = initialNucleiN0 * decayedFrac,
        survivingFraction = surv,
        activityBq = activity,
        activityCuries = activity / CURIE_IN_BQ,
      ),
    )
  }

  /**
   * Solves a serial radioactive decay chain `1 -> 2 -> ... -> m` (last stage stable if
   * `decayConstantsPerS[m-1] == 0.0`) starting from `(N0, 0, ..., 0)`.
   *
   * Uses the exact **Bateman formula** when all active rates are distinct, and automatically
   * switches to the exact **equal-rate Erlang/Poisson limit** when all rates match within `1e-9`.
   */
  fun solveDecayChainBateman(
    initialParentN0: Double,
    decayConstantsPerS: DoubleArray,
    elapsedTimeS: Double,
  ): NuclearResult<DecayChainResult> {
    if (!initialParentN0.isFinite() || initialParentN0 < 0.0 || !elapsedTimeS.isFinite() || elapsedTimeS < 0.0) {
      return NuclearResult.Err(NuclearFailure.InvalidInput("Require N0 >= 0 and elapsedTimeS >= 0"))
    }
    val m = decayConstantsPerS.size
    if (m < 2) {
      return NuclearResult.Err(NuclearFailure.InvalidInput("Decay chain requires at least 2 stages (parent + daughter)"))
    }
    for (i in 0 until m) {
      val lam = decayConstantsPerS[i]
      if (!lam.isFinite() || lam < 0.0) {
        return NuclearResult.Err(NuclearFailure.InvalidInput("Decay constant at stage $i must be finite and >= 0"))
      }
      if (i < m - 1 && lam == 0.0) {
        return NuclearResult.Err(NuclearFailure.InvalidInput("Non-terminal stage $i must have decay constant > 0"))
      }
    }
    val pop = DoubleArray(m)
    val lastLam = decayConstantsPerS[m - 1]
    val firstLam = decayConstantsPerS[0]
    val allEqual = (0 until m - 1).all { abs(decayConstantsPerS[it] - firstLam) <= 1e-9 * max(1.0, firstLam) } &&
      (lastLam == 0.0 || abs(lastLam - firstLam) <= 1e-9 * max(1.0, firstLam))

    if (allEqual) {
      val lt = firstLam * elapsedTimeS
      var cumProb = 0.0
      for (n in 0 until m) {
        if (n == m - 1 && lastLam == 0.0) {
          pop[n] = initialParentN0 * max(0.0, 1.0 - cumProb)
        } else {
          val logP = n * ln(max(lt, 1e-300)) - lt - SpecialFunctions.logFactorial(n)
          val p = if (lt == 0.0) (if (n == 0) 1.0 else 0.0) else if (logP < -745.0) 0.0 else exp(logP)
          pop[n] = initialParentN0 * p
          cumProb += p
        }
      }
    } else {
      for (n in 0 until m) {
        if (n == m - 1 && lastLam == 0.0) {
          // Terminal stable daughter equals N0 - sum(active)
          var activeSum = 0.0
          for (j in 0 until m - 1) activeSum += pop[j]
          pop[n] = max(0.0, initialParentN0 - activeSum)
          continue
        }
        // Check distinctness among stages 0..n
        var prodLam = 1.0
        for (j in 0 until n) prodLam *= decayConstantsPerS[j]
        var sum = 0.0
        for (i in 0..n) {
          var denom = 1.0
          for (j in 0..n) {
            if (j != i) {
              val diff = decayConstantsPerS[j] - decayConstantsPerS[i]
              if (abs(diff) <= 1e-11 * max(1.0, abs(decayConstantsPerS[i]) + abs(decayConstantsPerS[j]))) {
                return NuclearResult.Err(
                  NuclearFailure.OutOfValidityDomain("Nearly degenerate decay constants at stages $i and $j; Bateman division ill-conditioned"),
                )
              }
              denom *= diff
            }
          }
          val lt = decayConstantsPerS[i] * elapsedTimeS
          val eTerm = if (lt > 745.0) 0.0 else exp(-lt)
          sum += eTerm / denom
        }
        pop[n] = max(0.0, initialParentN0 * prodLam * sum)
      }
    }
    val act = DoubleArray(m) { i -> pop[i] * decayConstantsPerS[i] }
    val totalPop = pop.sum()
    val consErr = if (initialParentN0 > 0.0) abs(totalPop - initialParentN0) / initialParentN0 else 0.0
    return NuclearResult.Ok(
      DecayChainResult(
        modelTier = NuclearModelTier.EXPONENTIAL_DECAY_EXACT,
        elapsedTimeS = elapsedTimeS,
        populations = pop,
        activitiesBq = act,
        totalNucleiConserved = totalPop,
        conservationError = consErr,
        usedEqualRateLimit = allEqual,
        scopeNote = if (allEqual) "Exact equal-rate Erlang/Poisson decay-chain limit" else "Exact Bateman analytical solution (distinct rates)",
      ),
    )
  }

  /**
   * Exact Poisson PMF `P(k; λ)` computed in log-space reusing EF-2 [SpecialFunctions.logFactorial].
   */
  fun poissonCountingPmf(countsK: Int, expectedLambda: Double): NuclearResult<Double> {
    if (countsK < 0 || !expectedLambda.isFinite() || expectedLambda < 0.0) {
      return NuclearResult.Err(NuclearFailure.InvalidInput("Require k >= 0 and finite lambda >= 0"))
    }
    if (expectedLambda == 0.0) return NuclearResult.Ok(if (countsK == 0) 1.0 else 0.0)
    val logP = countsK * ln(expectedLambda) - expectedLambda - SpecialFunctions.logFactorial(countsK)
    return NuclearResult.Ok(if (logP < -745.0) 0.0 else exp(logP))
  }

  /** Draws a deterministic Poisson sample reusing EF-3 [SeededRng.nextPoisson]. */
  fun samplePoissonCounts(expectedLambda: Double, seed: Long = 42L): NuclearResult<Int> {
    if (!expectedLambda.isFinite() || expectedLambda < 0.0 || expectedLambda > 1e9) {
      return NuclearResult.Err(NuclearFailure.InvalidInput("Require lambda in [0, 1e9]"))
    }
    return NuclearResult.Ok(SeededRng(seed).nextPoisson(expectedLambda))
  }

  /** Background-subtracted counting statistics and optional detector-efficiency activity estimate. */
  fun countingStatistics(
    grossCounts: Double,
    liveTimeS: Double,
    backgroundCounts: Double = 0.0,
    backgroundLiveTimeS: Double = liveTimeS,
    detectorEfficiency: Double? = null,
    branchingFraction: Double = 1.0,
  ): NuclearResult<CountingStatsResult> {
    if (grossCounts < 0.0 || liveTimeS <= 0.0 || backgroundCounts < 0.0 || backgroundLiveTimeS <= 0.0 ||
      branchingFraction <= 0.0 || branchingFraction > 1.0
    ) {
      return NuclearResult.Err(NuclearFailure.InvalidInput("Invalid counts, live times, or branching fraction"))
    }
    if (detectorEfficiency != null && (detectorEfficiency <= 0.0 || detectorEfficiency > 1.0)) {
      return NuclearResult.Err(NuclearFailure.InvalidInput("detectorEfficiency must be in (0, 1]"))
    }
    val scale = liveTimeS / backgroundLiveTimeS
    val bScaled = backgroundCounts * scale
    val net = grossCounts - bScaled
    val varNet = grossCounts + backgroundCounts * scale * scale
    val sigmaNet = sqrt(varNet)
    val netRate = net / liveTimeS
    val netRateUnc = sigmaNet / liveTimeS
    val act = detectorEfficiency?.let { eff -> netRate / (eff * branchingFraction) }
    val actUnc = detectorEfficiency?.let { eff -> netRateUnc / (eff * branchingFraction) }
    val rel = if (abs(net) > 0.0) sigmaNet / abs(net) else Double.POSITIVE_INFINITY
    return NuclearResult.Ok(
      CountingStatsResult(
        modelTier = NuclearModelTier.POISSON_COUNTING_STATS,
        grossCounts = grossCounts,
        backgroundCountsScaled = bScaled,
        netCounts = net,
        netCountUncertainty = sigmaNet,
        netRatePerS = netRate,
        netRateUncertaintyPerS = netRateUnc,
        inferredActivityBq = act,
        inferredActivityUncertaintyBq = actUnc,
        relativeUncertainty = rel,
      ),
    )
  }

  // -------------------------------------------------------------------------
  // Q85–Q90: Reactions, Thresholds, Reactor Factor, Attenuation & Dosimetry
  // -------------------------------------------------------------------------

  /**
   * Checks charge/nucleon conservation, computes reaction Q-value, and computes relativistic
   * fixed-target lab threshold energy reusing EF-13 [RelativityEngine.fixedTargetThresholdEnergy].
   */
  fun nuclearReaction(
    projectile: Nuclide,
    projectileMassU: Double,
    target: Nuclide,
    targetMassU: Double,
    products: List<Pair<Nuclide, Double>>,
  ): NuclearResult<NuclearReactionResult> {
    if (products.isEmpty() || projectileMassU <= 0.0 || targetMassU <= 0.0 || products.any { it.second <= 0.0 }) {
      return NuclearResult.Err(NuclearFailure.InvalidInput("Require positive masses and non-empty product list"))
    }
    val zOk = projectile.protonsZ + target.protonsZ == products.sumOf { it.first.protonsZ }
    val aOk = projectile.massNumberA + target.massNumberA == products.sumOf { it.first.massNumberA }
    val prodMassU = products.sumOf { it.second }
    val qMev = (projectileMassU + targetMassU - prodMassU) * AMU_ENERGY_MEV
    val uKg = PhysicalConstants.ATOMIC_MASS_CONSTANT_KG
    val thRes = RelativityEngine.fixedTargetThresholdEnergy(
      projectileMassKg = projectileMassU * uKg,
      targetMassKg = targetMassU * uKg,
      productTotalMassKg = prodMassU * uKg,
    )
    val kThJ = when (thRes) {
      is RelativityResult.Ok -> thRes.value.thresholdKineticEnergyJ
      is RelativityResult.Err -> return NuclearResult.Err(NuclearFailure.OutOfValidityDomain("Threshold calc failed: ${thRes.failure}"))
    }
    return NuclearResult.Ok(
      NuclearReactionResult(
        modelTier = NuclearModelTier.EXPLICIT_MASS_INPUT,
        chargeConserved = zOk,
        nucleonNumberConserved = aOk,
        qValueJ = qMev * MEV_IN_JOULES,
        qValueMev = qMev,
        isExothermic = qMev > 0.0,
        thresholdKineticEnergyLabJ = kThJ,
        thresholdKineticEnergyLabMev = kThJ / MEV_IN_JOULES,
        scopeNote = "Relativistic threshold via EF-13 RelativityEngine; Q-value from explicit caller masses",
      ),
    )
  }

  /** Simplified four-factor (plus non-leakage probability) reactor criticality factor `k_eff`. */
  fun fourFactorKeff(
    reproductionEta: Double,
    fastFissionEpsilon: Double,
    resonanceEscapeP: Double,
    thermalUtilizationF: Double,
    nonLeakageProbability: Double = 1.0,
  ): NuclearResult<Double> {
    if (reproductionEta <= 0.0 || fastFissionEpsilon < 1.0 ||
      resonanceEscapeP !in 0.0..1.0 || thermalUtilizationF !in 0.0..1.0 || nonLeakageProbability !in 0.0..1.0
    ) {
      return NuclearResult.Err(NuclearFailure.InvalidInput("Require eta > 0, epsilon >= 1, and p, f, P_NL in [0, 1]"))
    }
    return NuclearResult.Ok(reproductionEta * fastFissionEpsilon * resonanceEscapeP * thermalUtilizationF * nonLeakageProbability)
  }

  /** Macroscopic cross-section `Σ = n σ` and exponential Beer–Lambert attenuation over thickness `x`. */
  fun neutronAttenuation(
    numberDensityPerM3: Double,
    microscopicCrossSectionBarn: Double,
    thicknessM: Double,
  ): NuclearResult<AttenuationResult> {
    if (numberDensityPerM3 <= 0.0 || microscopicCrossSectionBarn <= 0.0 || thicknessM < 0.0) {
      return NuclearResult.Err(NuclearFailure.InvalidInput("Require n > 0, sigma_b > 0, thickness >= 0"))
    }
    val sigmaM = numberDensityPerM3 * microscopicCrossSectionBarn * BARN_IN_M2
    val mfp = 1.0 / sigmaM
    val hvl = LN2 * mfp
    val tx = sigmaM * thicknessM
    val trans = if (tx > 745.0) 0.0 else exp(-tx)
    val absFrac = if (tx > 745.0) 1.0 else -expm1(-tx)
    return NuclearResult.Ok(
      AttenuationResult(
        modelTier = NuclearModelTier.SIMPLIFIED_NEUTRON_TRANSPORT,
        macroscopicCrossSectionPerM = sigmaM,
        meanFreePathM = mfp,
        halfValueLayerM = hvl,
        transmittedFraction = trans,
        absorbedOrScatteredFraction = absFrac,
        scopeNote = "Monoenergetic narrow-beam attenuation; excludes buildup, scattering multiplicity & energy moderation",
      ),
    )
  }

  /** Definition-based absorbed (`Gy`), equivalent (`Sv`), and optional effective (`Sv`) dose. */
  fun radiationDose(
    depositedEnergyJ: Double,
    tissueMassKg: Double,
    radiationWeightingWR: Double = 1.0,
    tissueWeightingWT: Double? = null,
  ): NuclearResult<RadiationDoseResult> {
    if (depositedEnergyJ < 0.0 || tissueMassKg <= 0.0 || radiationWeightingWR <= 0.0) {
      return NuclearResult.Err(NuclearFailure.InvalidInput("Require E >= 0, mass > 0, w_R > 0"))
    }
    if (tissueWeightingWT != null && (tissueWeightingWT < 0.0 || tissueWeightingWT > 1.0)) {
      return NuclearResult.Err(NuclearFailure.InvalidInput("tissueWeightingWT must be in [0, 1]"))
    }
    val gy = depositedEnergyJ / tissueMassKg
    val sv = gy * radiationWeightingWR
    val eff = tissueWeightingWT?.let { sv * it }
    return NuclearResult.Ok(
      RadiationDoseResult(
        modelTier = NuclearModelTier.SIMPLIFIED_DOSIMETRY,
        absorbedDoseGy = gy,
        equivalentDoseSv = sv,
        effectiveDoseSv = eff,
        scopeNote = "ICRP-style definitions (Gy = J/kg, Sv = Gy * w_R); caller must supply justified weighting factors",
      ),
    )
  }
}
