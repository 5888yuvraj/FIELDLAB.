package com.example.physics.relativity

import com.example.physics.foundations.EmFieldTensor
import com.example.physics.foundations.FourMomentum
import com.example.physics.foundations.FourVector
import com.example.physics.foundations.IntervalClassification
import com.example.physics.foundations.LorentzBoost
import com.example.physics.foundations.PhysicalConstants
import com.example.physics.math.Vec3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.cosh
import kotlin.math.ln1p
import kotlin.math.sinh
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * Pure Kotlin/JVM special-relativity and introductory analytical general-relativity engine
 * covering authoritative Branch Q group **`Q-A`** (`Q1–Q12`, grouped outline per `DQI-001`) and
 * applicable Branch G topics **`G51–G57`**.
 *
 * **Reuse & sign conventions:**
 * - Minkowski metric signature **`(+1, -1, -1, -1)`** and contravariant four-vectors
 *   `x^μ = (c t, x, y, z)`, `p^μ = (E/c, p_x, p_y, p_z)` reused directly from EF-2
 *   [FourVector], [LorentzBoost], [FourMomentum], and [EmFieldTensor].
 * - Intro GR methods evaluate **exact static Schwarzschild** exterior formulas or explicitly
 *   flagged **weak-field** approximations (`r_s / r << 1`); this is **not** a numerical GR solver.
 * - Deferred Branch G topics: `G58` (neutron stars/TOV), `G59` (gravitational wave waveforms),
 *   `G60` (FLRW cosmological expansion), `G61` (dark matter), `G62` (dark energy).
 */
object RelativityEngine {
  private const val WEAK_FIELD_THRESHOLD = 0.01

  private fun isFourVectorFinite(v: FourVector): Boolean =
    v.x0.isFinite() && v.x1.isFinite() && v.x2.isFinite() && v.x3.isFinite()

  // -------------------------------------------------------------------------
  // Special Relativity (Q-A: Q1–Q12)
  // -------------------------------------------------------------------------

  /** Classical Galilean event transformation `(t', r') = (t, r - v t)` for `v << c` comparison. */
  fun galileanTransform(timeS: Double, positionM: Vec3, frameVelocityMps: Vec3): RelativityResult<Pair<Double, Vec3>> {
    if (!timeS.isFinite() || !positionM.isFinite() || !frameVelocityMps.isFinite()) {
      return RelativityResult.Err(RelativityFailure.InvalidInput("Inputs must be finite"))
    }
    return RelativityResult.Ok(timeS to (positionM - frameVelocityMps * timeS))
  }

  /** Transforms a spacetime event four-vector via EF-2 [LorentzBoost]. */
  fun transformEvent(event: FourVector, boost: LorentzBoost): RelativityResult<FourVector> {
    if (!isFourVectorFinite(event)) {
      return RelativityResult.Err(RelativityFailure.InvalidInput("Spacetime event must be finite"))
    }
    return RelativityResult.Ok(boost.apply(event))
  }

  /** Computes invariant spacetime interval `Δs²`, classification, proper time `Δτ`, or proper distance `Δσ`. */
  fun analyzeInterval(eventA: FourVector, eventB: FourVector): RelativityResult<SpacetimeIntervalAnalysis> {
    if (!isFourVectorFinite(eventA) || !isFourVectorFinite(eventB)) {
      return RelativityResult.Err(RelativityFailure.InvalidInput("Events must be finite"))
    }
    val delta = eventB - eventA
    val ds2 = delta.intervalSquared()
    val cls = delta.classify()
    val c = PhysicalConstants.SPEED_OF_LIGHT_C
    val properT = if (ds2 >= 0.0 && cls != IntervalClassification.SPACELIKE) sqrt(maxOf(0.0, ds2)) / c else null
    val properD = if (ds2 <= 0.0 && cls != IntervalClassification.TIMELIKE) sqrt(maxOf(0.0, -ds2)) else null
    return RelativityResult.Ok(
      SpacetimeIntervalAnalysis(
        modelTier = RelativityModelTier.SPECIAL_RELATIVITY,
        delta = delta,
        intervalSquaredM2 = ds2,
        classification = cls,
        properTimeS = properT,
        properDistanceM = properD,
      ),
    )
  }

  /**
   * Computes Lorentz factor `γ`, cancellation-safe `γ - 1`, rapidity `φ`, dilated time, and
   * contracted length for dimensionless speed `|β| < 1`.
   */
  fun timeDilationAndLengthContraction(
    properTimeS: Double,
    properLengthM: Double,
    beta: Double,
  ): RelativityResult<TimeDilationLengthContractionResult> {
    if (!properTimeS.isFinite() || properTimeS < 0.0 || !properLengthM.isFinite() || properLengthM < 0.0 || !beta.isFinite()) {
      return RelativityResult.Err(RelativityFailure.InvalidInput("Require non-negative finite time, length, and finite beta"))
    }
    val absB = abs(beta)
    if (absB >= 1.0) {
      return RelativityResult.Err(RelativityFailure.Superluminal("Require |beta| < 1, got $beta"))
    }
    val b2 = beta * beta
    val oneMinusB2 = (1.0 - absB) * (1.0 + absB)
    val invGamma = sqrt(oneMinusB2)
    val gamma = 1.0 / invGamma
    // Cancellation-resistant gamma - 1 = b^2 / (sqrt(1-b^2) * (1 + sqrt(1-b^2)))
    val gammaMinusOne = b2 / (invGamma * (1.0 + invGamma))
    val rapidity = 0.5 * (ln1p(beta) - ln1p(-beta))
    return RelativityResult.Ok(
      TimeDilationLengthContractionResult(
        modelTier = RelativityModelTier.SPECIAL_RELATIVITY,
        beta = beta,
        gamma = gamma,
        gammaMinusOne = gammaMinusOne,
        rapidity = rapidity,
        dilatedTimeS = properTimeS * gamma,
        contractedLengthM = properLengthM * invGamma,
      ),
    )
  }

  /** Relativity of simultaneity offset `Δt' = -γ β Δx / c` for two events simultaneous in frame `S`. */
  fun relativityOfSimultaneityDeltaT(deltaXM: Double, beta: Double): RelativityResult<Double> {
    if (!deltaXM.isFinite() || !beta.isFinite()) {
      return RelativityResult.Err(RelativityFailure.InvalidInput("Inputs must be finite"))
    }
    if (abs(beta) >= 1.0) {
      return RelativityResult.Err(RelativityFailure.Superluminal("Require |beta| < 1"))
    }
    val gamma = 1.0 / sqrt((1.0 - beta) * (1.0 + beta))
    return RelativityResult.Ok(-gamma * beta * deltaXM / PhysicalConstants.SPEED_OF_LIGHT_C)
  }

  /** Exact 3D relativistic velocity addition transforming `u` from frame `S` into frame `S'` moving at `v`. */
  fun velocityAddition(uMps: Vec3, frameVelocityMps: Vec3): RelativityResult<Vec3> {
    if (!uMps.isFinite() || !frameVelocityMps.isFinite()) {
      return RelativityResult.Err(RelativityFailure.InvalidInput("Velocities must be finite"))
    }
    val c = PhysicalConstants.SPEED_OF_LIGHT_C
    val bu = uMps / c
    val bv = frameVelocityMps / c
    val bv2 = bv.magnitudeSquared()
    if (bv2 >= 1.0) {
      return RelativityResult.Err(RelativityFailure.Superluminal("Frame speed must satisfy |v| < c"))
    }
    if (bu.magnitudeSquared() > 1.0 + 1e-12) {
      return RelativityResult.Err(RelativityFailure.Superluminal("Object speed must satisfy |u| <= c"))
    }
    if (bv2 == 0.0) return RelativityResult.Ok(uMps)
    val bDot = bu.dot(bv)
    val denom = 1.0 - bDot
    if (denom <= 0.0) {
      return RelativityResult.Err(RelativityFailure.Superluminal("Denominator 1 - u·v/c² <= 0"))
    }
    val invGamma = sqrt(1.0 - bv2)
    val uPar = bv * ((bDot / bv2) - 1.0)
    val uPerp = bu - bv * (bDot / bv2)
    val buPrime = (uPar + uPerp * invGamma) / denom
    return RelativityResult.Ok(buPrime * c)
  }

  /** Converts rapidity `φ` to velocity ratio `β = tanh φ`. */
  fun betaFromRapidity(rapidity: Double): RelativityResult<Double> {
    if (!rapidity.isFinite()) return RelativityResult.Err(RelativityFailure.InvalidInput("rapidity must be finite"))
    return RelativityResult.Ok(tanh(rapidity))
  }

  /** Converts velocity ratio `|β| < 1` to rapidity `φ = artanh(β)` using cancellation-safe `ln1p`. */
  fun rapidityFromBeta(beta: Double): RelativityResult<Double> {
    if (!beta.isFinite()) return RelativityResult.Err(RelativityFailure.InvalidInput("beta must be finite"))
    if (abs(beta) >= 1.0) return RelativityResult.Err(RelativityFailure.Superluminal("Require |beta| < 1"))
    return RelativityResult.Ok(0.5 * (ln1p(beta) - ln1p(-beta)))
  }

  /** Two-body total four-momentum, invariant mass `M_inv`, CM energy `√s`, and CM boost `β_CM`. */
  fun twoBodyCollision(p1: FourVector, p2: FourVector): RelativityResult<TwoBodyCollisionResult> {
    if (!isFourVectorFinite(p1) || !isFourVectorFinite(p2)) {
      return RelativityResult.Err(RelativityFailure.InvalidInput("Four-momenta must be finite"))
    }
    val pTot = p1 + p2
    if (pTot.x0 <= 0.0) {
      return RelativityResult.Err(RelativityFailure.InvalidInput("Total energy component p0 must be > 0"))
    }
    val mInv = FourMomentum.invariantMassKg(pTot)
    val c = PhysicalConstants.SPEED_OF_LIGHT_C
    val cmE = mInv * c * c
    val betaCm = pTot.spatial / pTot.x0
    return RelativityResult.Ok(
      TwoBodyCollisionResult(
        modelTier = RelativityModelTier.SPECIAL_RELATIVITY,
        totalFourMomentum = pTot,
        invariantMassKg = mInv,
        cmEnergyJ = cmE,
        cmBoostBeta = betaCm,
      ),
    )
  }

  /** Exact fixed-target reaction threshold energy for `m₁ + m₂ → Σ m_prod`. */
  fun fixedTargetThresholdEnergy(
    projectileMassKg: Double,
    targetMassKg: Double,
    productTotalMassKg: Double,
  ): RelativityResult<ThresholdEnergyResult> {
    if (!projectileMassKg.isFinite() || projectileMassKg < 0.0 ||
      !targetMassKg.isFinite() || targetMassKg <= 0.0 ||
      !productTotalMassKg.isFinite() || productTotalMassKg < 0.0
    ) {
      return RelativityResult.Err(RelativityFailure.InvalidInput("Require m_proj, m_prod >= 0 and m_target > 0"))
    }
    val c = PhysicalConstants.SPEED_OF_LIGHT_C
    val c2 = c * c
    val eTh = (productTotalMassKg * productTotalMassKg - projectileMassKg * projectileMassKg - targetMassKg * targetMassKg) *
      c2 / (2.0 * targetMassKg)
    val eMin = projectileMassKg * c2
    val eTotal = maxOf(eMin, eTh)
    val kTh = eTotal - eMin
    val pTh = sqrt(maxOf(0.0, eTotal * eTotal - eMin * eMin)) / c
    return RelativityResult.Ok(
      ThresholdEnergyResult(
        modelTier = RelativityModelTier.SPECIAL_RELATIVITY,
        thresholdTotalEnergyJ = eTotal,
        thresholdKineticEnergyJ = kTh,
        thresholdMomentumKgMps = pTh,
      ),
    )
  }

  /** Exact two-body decay `M → m₁ + m₂` kinematics in the parent rest frame (emitted along `±unitDir`). */
  fun twoBodyDecay(
    parentMassKg: Double,
    daughter1MassKg: Double,
    daughter2MassKg: Double,
    emissionDir: Vec3 = Vec3(1.0, 0.0, 0.0),
  ): RelativityResult<TwoBodyDecayResult> {
    if (!parentMassKg.isFinite() || parentMassKg <= 0.0 ||
      !daughter1MassKg.isFinite() || daughter1MassKg < 0.0 ||
      !daughter2MassKg.isFinite() || daughter2MassKg < 0.0
    ) {
      return RelativityResult.Err(RelativityFailure.InvalidInput("Require M > 0 and m1, m2 >= 0"))
    }
    if (daughter1MassKg + daughter2MassKg > parentMassKg) {
      return RelativityResult.Err(RelativityFailure.OutOfValidityDomain("Kinematically forbidden: m1 + m2 > M"))
    }
    val dir = emissionDir.normalizedOrNull()
      ?: return RelativityResult.Err(RelativityFailure.InvalidInput("emissionDir must be finite and non-zero"))
    val c = PhysicalConstants.SPEED_OF_LIGHT_C
    val c2 = c * c
    val m2 = parentMassKg * parentMassKg
    val m12 = daughter1MassKg * daughter1MassKg
    val m22 = daughter2MassKg * daughter2MassKg
    val e1 = (m2 + m12 - m22) * c2 / (2.0 * parentMassKg)
    val e2 = (m2 + m22 - m12) * c2 / (2.0 * parentMassKg)
    val kallen = (m2 - (daughter1MassKg + daughter2MassKg) * (daughter1MassKg + daughter2MassKg)) *
      (m2 - (daughter1MassKg - daughter2MassKg) * (daughter1MassKg - daughter2MassKg))
    val pMag = sqrt(maxOf(0.0, kallen)) * c / (2.0 * parentMassKg)
    val p1 = FourMomentum.fromMassAndMomentum(daughter1MassKg, dir * pMag)
    val p2 = FourMomentum.fromMassAndMomentum(daughter2MassKg, -dir * pMag)
    return RelativityResult.Ok(
      TwoBodyDecayResult(
        modelTier = RelativityModelTier.SPECIAL_RELATIVITY,
        daughter1FourMomentum = p1,
        daughter2FourMomentum = p2,
        daughter1EnergyJ = e1,
        daughter2EnergyJ = e2,
        momentumMagnitudeKgMps = pMag,
      ),
    )
  }

  /**
   * Relativistic Doppler shift, aberration, and beaming factor for a source moving at `β` relative
   * to the observer, where [angleFromVelocityRad] is `0` when the source moves **directly toward**
   * the observer (`θ = 0` → blueshift, `θ = π/2` → transverse redshift, `θ = π` → receding redshift).
   */
  fun dopplerAndAberration(
    sourceFreqHz: Double,
    beta: Double,
    angleFromVelocityRad: Double,
  ): RelativityResult<DopplerAndAberrationResult> {
    if (!sourceFreqHz.isFinite() || sourceFreqHz <= 0.0 || !beta.isFinite() || !angleFromVelocityRad.isFinite()) {
      return RelativityResult.Err(RelativityFailure.InvalidInput("Require sourceFreqHz > 0 and finite beta, angle"))
    }
    if (abs(beta) >= 1.0) {
      return RelativityResult.Err(RelativityFailure.Superluminal("Require |beta| < 1"))
    }
    val gamma = 1.0 / sqrt((1.0 - beta) * (1.0 + beta))
    val cosT = cos(angleFromVelocityRad)
    val delta = 1.0 / (gamma * (1.0 - beta * cosT))
    val obsFreq = sourceFreqHz * delta
    val z = (1.0 / delta) - 1.0
    val cosObs = ((cosT - beta) / (1.0 - beta * cosT)).coerceIn(-1.0, 1.0)
    return RelativityResult.Ok(
      DopplerAndAberrationResult(
        modelTier = RelativityModelTier.SPECIAL_RELATIVITY,
        sourceFreqHz = sourceFreqHz,
        observedFreqHz = obsFreq,
        frequencyRatio = delta,
        dopplerFactorDelta = delta,
        redshiftZ = z,
        observedAngleRad = acos(cosObs),
      ),
    )
  }

  /** Boosts `(E, B)` to a frame moving at [boostVelocityMps] by reusing EF-2 [EmFieldTensor]. */
  fun boostEmFields(
    eFieldVPerM: Vec3,
    bFieldT: Vec3,
    boostVelocityMps: Vec3,
  ): RelativityResult<BoostedEmFieldsResult> {
    if (!eFieldVPerM.isFinite() || !bFieldT.isFinite() || !boostVelocityMps.isFinite()) {
      return RelativityResult.Err(RelativityFailure.InvalidInput("Fields and boost velocity must be finite"))
    }
    val c = PhysicalConstants.SPEED_OF_LIGHT_C
    if (boostVelocityMps.magnitudeSquared() >= c * c) {
      return RelativityResult.Err(RelativityFailure.Superluminal("Boost velocity must satisfy |v| < c"))
    }
    val boost = LorentzBoost.fromVelocity(boostVelocityMps)
    val transformed = EmFieldTensor.fromFields(eFieldVPerM, bFieldT).boost(boost)
    return RelativityResult.Ok(
      BoostedEmFieldsResult(
        modelTier = RelativityModelTier.SPECIAL_RELATIVITY,
        ePrimeVPerM = transformed.electricFieldVPerM(),
        bPrimeT = transformed.magneticFieldTesla(),
        invariantB2MinusE2OverC2 = transformed.invariantB2MinusE2OverC2(),
        invariantEDotB = transformed.invariantEDotB(),
      ),
    )
  }

  /** Exact 1D hyperbolic motion under constant proper acceleration `a`. */
  fun constantProperAcceleration(properAccelMps2: Double, properTimeS: Double): RelativityResult<HyperbolicMotionResult> {
    if (!properAccelMps2.isFinite() || !properTimeS.isFinite()) {
      return RelativityResult.Err(RelativityFailure.InvalidInput("Inputs must be finite"))
    }
    if (properAccelMps2 == 0.0) {
      return RelativityResult.Ok(
        HyperbolicMotionResult(
          modelTier = RelativityModelTier.SPECIAL_RELATIVITY,
          properTimeS = properTimeS,
          coordinateTimeS = properTimeS,
          positionM = 0.0,
          velocityMps = 0.0,
          gamma = 1.0,
          coordinateAccelerationMps2 = 0.0,
        ),
      )
    }
    val c = PhysicalConstants.SPEED_OF_LIGHT_C
    val phi = properAccelMps2 * properTimeS / c
    val tCoord = (c / properAccelMps2) * sinh(phi)
    // Cancellation-safe cosh(phi) - 1 = 2 sinh^2(phi/2)
    val sHalf = sinh(0.5 * phi)
    val x = (c * c / properAccelMps2) * (2.0 * sHalf * sHalf)
    val v = c * tanh(phi)
    val gamma = cosh(phi)
    val aCoord = properAccelMps2 / (gamma * gamma * gamma)
    return RelativityResult.Ok(
      HyperbolicMotionResult(
        modelTier = RelativityModelTier.SPECIAL_RELATIVITY,
        properTimeS = properTimeS,
        coordinateTimeS = tCoord,
        positionM = x,
        velocityMps = v,
        gamma = gamma,
        coordinateAccelerationMps2 = aCoord,
      ),
    )
  }

  /** Compton wavelength shift `Δλ = λ_C (1 - cos θ)` (electron scattering bridge to `Q29–Q31`). */
  fun comptonWavelengthShiftM(scatteringAngleRad: Double): RelativityResult<Double> {
    if (!scatteringAngleRad.isFinite()) {
      return RelativityResult.Err(RelativityFailure.InvalidInput("scatteringAngleRad must be finite"))
    }
    val oneMinusCos = 2.0 * kotlin.math.sin(0.5 * scatteringAngleRad) * kotlin.math.sin(0.5 * scatteringAngleRad)
    return RelativityResult.Ok(PhysicalConstants.ELECTRON_COMPTON_WAVELENGTH_M * oneMinusCos)
  }

  // -------------------------------------------------------------------------
  // Introductory Analytical General Relativity (G51–G57)
  // -------------------------------------------------------------------------

  /** Exact Schwarzschild characteristic radii, surface gravity, and Hawking temperature. */
  fun schwarzschildDiagnostics(massKg: Double): RelativityResult<SchwarzschildDiagnosticsResult> {
    if (!massKg.isFinite() || massKg <= 0.0) {
      return RelativityResult.Err(RelativityFailure.InvalidInput("massKg must be finite and > 0"))
    }
    val g = PhysicalConstants.GRAVITATIONAL_CONSTANT_G
    val c = PhysicalConstants.SPEED_OF_LIGHT_C
    val hbar = PhysicalConstants.REDUCED_PLANCK_HBAR
    val kb = PhysicalConstants.BOLTZMANN_CONSTANT_KB
    val rs = 2.0 * g * massKg / (c * c)
    val kappa = c * c * c * c / (4.0 * g * massKg)
    val tH = hbar * c * c * c / (8.0 * PI * g * massKg * kb)
    return RelativityResult.Ok(
      SchwarzschildDiagnosticsResult(
        modelTier = RelativityModelTier.SCHWARZSCHILD_EXACT,
        massKg = massKg,
        schwarzschildRadiusM = rs,
        photonSphereRadiusM = 1.5 * rs,
        iscoRadiusM = 3.0 * rs,
        surfaceGravityMps2 = kappa,
        hawkingTemperatureK = tH,
      ),
    )
  }

  /**
   * Exact exterior Schwarzschild line element `ds²` (`+---` signature):
   * `ds² = (1 - r_s/r) c² dt² - (1 - r_s/r)⁻¹ dr² - r² (dθ² + sin²θ dφ²)`.
   */
  fun schwarzschildMetricIntervalSquared(
    massKg: Double,
    rM: Double,
    dtS: Double,
    drM: Double,
    dThetaRad: Double = 0.0,
    dPhiRad: Double = 0.0,
    thetaRad: Double = PI / 2.0,
  ): RelativityResult<Double> {
    if (!massKg.isFinite() || massKg <= 0.0 || !rM.isFinite() || rM <= 0.0 ||
      !dtS.isFinite() || !drM.isFinite() || !dThetaRad.isFinite() || !dPhiRad.isFinite() || !thetaRad.isFinite()
    ) {
      return RelativityResult.Err(RelativityFailure.InvalidInput("Metric inputs must be finite with M, r > 0"))
    }
    val c = PhysicalConstants.SPEED_OF_LIGHT_C
    val rs = 2.0 * PhysicalConstants.GRAVITATIONAL_CONSTANT_G * massKg / (c * c)
    if (rM <= rs) {
      return RelativityResult.Err(
        RelativityFailure.HorizonOrSingularity("Exterior Schwarzschild coordinates require r > r_s ($rM <= $rs m)"),
      )
    }
    val f = 1.0 - rs / rM
    val sinT = kotlin.math.sin(thetaRad)
    val angular = dThetaRad * dThetaRad + sinT * sinT * dPhiRad * dPhiRad
    val cdt = c * dtS
    return RelativityResult.Ok(f * cdt * cdt - (drM * drM) / f - rM * rM * angular)
  }

  /**
   * Exact static Schwarzschild gravitational time dilation and redshift between emitter radius
   * [rEmitterM] and observer radius [rObserverM] (pass `Double.POSITIVE_INFINITY` for distant observer).
   */
  fun gravitationalTimeDilationAndRedshift(
    massKg: Double,
    rEmitterM: Double,
    rObserverM: Double = Double.POSITIVE_INFINITY,
  ): RelativityResult<GravitationalRedshiftResult> {
    if (!massKg.isFinite() || massKg <= 0.0 || !rEmitterM.isFinite() || rEmitterM <= 0.0 ||
      rObserverM.isNaN() || rObserverM <= 0.0
    ) {
      return RelativityResult.Err(RelativityFailure.InvalidInput("Require M > 0, finite rEmitter > 0, rObserver > 0"))
    }
    val c = PhysicalConstants.SPEED_OF_LIGHT_C
    val rs = 2.0 * PhysicalConstants.GRAVITATIONAL_CONSTANT_G * massKg / (c * c)
    if (rEmitterM <= rs || (rObserverM.isFinite() && rObserverM <= rs)) {
      return RelativityResult.Err(
        RelativityFailure.HorizonOrSingularity("Static clock radii must lie strictly outside event horizon r_s = $rs m"),
      )
    }
    val fEmit = 1.0 - rs / rEmitterM
    val fObs = if (rObserverM.isInfinite()) 1.0 else 1.0 - rs / rObserverM
    val tauRatio = sqrt(fObs / fEmit)
    val freqRatio = 1.0 / tauRatio
    val zExact = tauRatio - 1.0
    val invRObs = if (rObserverM.isInfinite()) 0.0 else 1.0 / rObserverM
    val zWeak = 0.5 * rs * (1.0 / rEmitterM - invRObs)
    val weakOk = (rs / rEmitterM) < WEAK_FIELD_THRESHOLD && (rs * invRObs) < WEAK_FIELD_THRESHOLD
    return RelativityResult.Ok(
      GravitationalRedshiftResult(
        modelTier = RelativityModelTier.SCHWARZSCHILD_EXACT,
        tauObserverOverTauEmitter = tauRatio,
        observedOverEmittedFreq = freqRatio,
        redshiftZ = zExact,
        weakFieldApproxZ = zWeak,
        weakFieldValid = weakOk,
      ),
    )
  }

  /** Weak-field gravitational light deflection `α = 4 G M / (c² b)` and optional Einstein ring angle `θ_E`. */
  fun gravitationalLensing(
    massKg: Double,
    impactParameterM: Double,
    distanceObserverToLensM: Double? = null,
    distanceLensToSourceM: Double? = null,
  ): RelativityResult<GravitationalLensingResult> {
    if (!massKg.isFinite() || massKg <= 0.0 || !impactParameterM.isFinite() || impactParameterM <= 0.0) {
      return RelativityResult.Err(RelativityFailure.InvalidInput("Require finite M > 0 and impactParameterM > 0"))
    }
    val c = PhysicalConstants.SPEED_OF_LIGHT_C
    val rs = 2.0 * PhysicalConstants.GRAVITATIONAL_CONSTANT_G * massKg / (c * c)
    if (impactParameterM <= 1.5 * rs) {
      return RelativityResult.Err(
        RelativityFailure.HorizonOrSingularity("Weak-field lensing invalid at/inside photon sphere (b <= 1.5 r_s)"),
      )
    }
    val alpha = 2.0 * rs / impactParameterM
    val thetaE = if (distanceObserverToLensM != null && distanceLensToSourceM != null &&
      distanceObserverToLensM.isFinite() && distanceObserverToLensM > 0.0 &&
      distanceLensToSourceM.isFinite() && distanceLensToSourceM > 0.0
    ) {
      val dS = distanceObserverToLensM + distanceLensToSourceM
      sqrt(2.0 * rs * (distanceLensToSourceM / (distanceObserverToLensM * dS)))
    } else {
      null
    }
    val ratio = rs / impactParameterM
    return RelativityResult.Ok(
      GravitationalLensingResult(
        modelTier = RelativityModelTier.WEAK_FIELD_GR,
        deflectionAngleRad = alpha,
        einsteinRadiusRad = thetaE,
        rSchwarzschildOverImpact = ratio,
        weakFieldValid = ratio < WEAK_FIELD_THRESHOLD,
      ),
    )
  }
}
