package com.example.physics.medical

import com.example.physics.nuclear.NuclearPhysicsEngine
import com.example.physics.nuclear.NuclearResult
import com.example.physics.waves.BeyondAudibleAcousticsEngine
import com.example.physics.waves.UltrasoundParameters
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.sin

/**
 * Pure Kotlin/JVM medical physics engine (`Branch A`, group **`A-E`**, `A61–A75` educational scope;
 * `INCOMPLETE_GROUPED_DESCRIPTIONS` per `DQI-002` — no fabricated individual A concept IDs).
 *
 * Covers monochromatic CT Beer–Lambert attenuation & Hounsfield units, analytical MRI `T1/T2`
 * relaxation (SE & SPGR with Ernst angle), ultrasound impedance reflection/transmission &
 * blood-flow Doppler shifts, and bounded PET/SPECT coincidence/collimator counting models.
 *
 * Reuses EF-8 [BeyondAudibleAcousticsEngine] and EF-15 [NuclearPhysicsEngine]
 * (`exponentialDecay`, `countingStatistics`). Radiation dosimetry remains in EF-15
 * `NuclearPhysicsEngine.radiationDose`.
 *
 * Strictly educational physical models — NOT clinical diagnostic, image reconstruction,
 * or treatment-planning software.
 */
object MedicalPhysicsEngine {
  /** Nominal diagnostic X-ray linear attenuation of water near ~60–70 keV (`m⁻¹`). */
  const val DEFAULT_WATER_MU_PER_M: Double = 19.5
  const val DEFAULT_AIR_MU_PER_M: Double = 0.02

  // ---- CT attenuation & Hounsfield Units (A61–A63) ----

  /** Computes 1D monochromatic Beer–Lambert ray attenuation `I = I_0 exp(-Σ μ_i L_i)`. */
  fun ctRayAttenuation(
    incidentIntensity: Double,
    segments: List<TissueSegment>,
  ): MedicalResult<CtAttenuationResult> {
    if (!incidentIntensity.isFinite() || incidentIntensity <= 0.0 || segments.isEmpty()) {
      return errInvalid("Require finite incidentIntensity > 0 and non-empty tissue segments")
    }
    var lineIntegral = 0.0
    for (seg in segments) {
      if (!seg.thicknessM.isFinite() || seg.thicknessM < 0.0 ||
        !seg.linearAttenuationPerM.isFinite() || seg.linearAttenuationPerM < 0.0
      ) {
        return errInvalid("Segment '${seg.label}' thickness and μ must be finite and >= 0")
      }
      lineIntegral += seg.linearAttenuationPerM * seg.thicknessM
    }
    val trans = exp(-lineIntegral)
    val iOut = incidentIntensity * trans
    return MedicalResult.Ok(
      CtAttenuationResult(
        tier = MedicalModelTier.CT_BEER_LAMBERT_1D,
        incidentIntensity = incidentIntensity,
        transmittedIntensity = iOut,
        transmissionFraction = trans,
        lineIntegralMuDs = lineIntegral,
        scopeNote = "Monochromatic 1D ray sum; excludes beam hardening, Compton scatter, and CT reconstruction (FBP/iterative)",
      ),
    )
  }

  /** Hounsfield Unit `HU = 1000 * (μ - μ_water) / (μ_water - μ_air)`. */
  fun hounsfieldUnits(
    muTissuePerM: Double,
    muWaterPerM: Double = DEFAULT_WATER_MU_PER_M,
    muAirPerM: Double = DEFAULT_AIR_MU_PER_M,
  ): MedicalResult<Double> {
    if (!muTissuePerM.isFinite() || muTissuePerM < 0.0 ||
      !muWaterPerM.isFinite() || muWaterPerM <= 0.0 ||
      !muAirPerM.isFinite() || muAirPerM < 0.0 || muWaterPerM <= muAirPerM
    ) {
      return errInvalid("Require finite μ_tissue >= 0, μ_air >= 0, and μ_water > μ_air")
    }
    return MedicalResult.Ok(1000.0 * (muTissuePerM - muWaterPerM) / (muWaterPerM - muAirPerM))
  }

  /** Inverse Hounsfield conversion `μ = μ_water + (HU / 1000) * (μ_water - μ_air)`. */
  fun attenuationFromHounsfield(
    hu: Double,
    muWaterPerM: Double = DEFAULT_WATER_MU_PER_M,
    muAirPerM: Double = DEFAULT_AIR_MU_PER_M,
  ): MedicalResult<Double> {
    if (!hu.isFinite() || !muWaterPerM.isFinite() || muWaterPerM <= 0.0 ||
      !muAirPerM.isFinite() || muAirPerM < 0.0 || muWaterPerM <= muAirPerM
    ) {
      return errInvalid("Require finite HU, μ_air >= 0, and μ_water > μ_air")
    }
    val mu = muWaterPerM + (hu / 1000.0) * (muWaterPerM - muAirPerM)
    if (mu < 0.0) return errDomain("HU ($hu) yields negative linear attenuation ($mu m⁻¹)")
    return MedicalResult.Ok(mu)
  }

  // ---- MRI T1/T2 relaxation & sequence signals (A64–A66) ----

  /** Longitudinal magnetization recovery `M_z(t) / M_0 = 1 - (1 - m_z0) exp(-t / T_1)`. */
  fun mriLongitudinalRecovery(tS: Double, t1S: Double, initialMzFraction: Double = 0.0): MedicalResult<Double> {
    if (!tS.isFinite() || tS < 0.0 || !t1S.isFinite() || t1S <= 0.0 ||
      !initialMzFraction.isFinite() || initialMzFraction < -1.0 || initialMzFraction > 1.0
    ) {
      return errInvalid("Require t >= 0, T1 > 0, and initialMzFraction in [-1, 1]")
    }
    return MedicalResult.Ok(1.0 - (1.0 - initialMzFraction) * exp(-tS / t1S))
  }

  /** Transverse magnetization decay `M_xy(t) / M_0 = m_xy0 exp(-t / T_2)`. */
  fun mriTransverseDecay(tS: Double, t2S: Double, initialMxyFraction: Double = 1.0): MedicalResult<Double> {
    if (!tS.isFinite() || tS < 0.0 || !t2S.isFinite() || t2S <= 0.0 ||
      !initialMxyFraction.isFinite() || initialMxyFraction < 0.0 || initialMxyFraction > 1.0
    ) {
      return errInvalid("Require t >= 0, T2 > 0, and initialMxyFraction in [0, 1]")
    }
    return MedicalResult.Ok(initialMxyFraction * exp(-tS / t2S))
  }

  /** Spin-echo analytical signal `S / M_0 = (1 - exp(-TR / T_1)) exp(-TE / T_2)`. */
  fun mriSpinEchoSignal(trS: Double, teS: Double, t1S: Double, t2S: Double): MedicalResult<MriSignalResult> {
    if (!trS.isFinite() || trS <= 0.0 || !teS.isFinite() || teS < 0.0 ||
      !t1S.isFinite() || t1S <= 0.0 || !t2S.isFinite() || t2S <= 0.0 || t2S > t1S
    ) {
      return errInvalid("Require TR > 0, TE >= 0, and 0 < T2 <= T1")
    }
    val mz = 1.0 - exp(-trS / t1S)
    val t2f = exp(-teS / t2S)
    return MedicalResult.Ok(
      MriSignalResult(
        tier = MedicalModelTier.MRI_BLOCH_ANALYTICAL,
        sequenceName = "Spin Echo (SE)",
        signalNormalized = mz * t2f,
        longitudinalFractionBeforeExcitation = mz,
        transverseDecayFactor = t2f,
        ernstAngleRad = null,
        scopeNote = "Idealized 90°–180° SE Bloch equation (ignores finite pulse widths, off-resonance, and TE << TR correction)",
      ),
    )
  }

  /** Spoiled gradient-echo (`SPGR`) steady-state signal with exact Ernst angle `acos(exp(-TR / T_1))`. */
  fun mriSpoiledGradientEchoSignal(
    trS: Double,
    teS: Double,
    t1S: Double,
    t2StarS: Double,
    flipAngleRad: Double,
  ): MedicalResult<MriSignalResult> {
    if (!trS.isFinite() || trS <= 0.0 || !teS.isFinite() || teS < 0.0 ||
      !t1S.isFinite() || t1S <= 0.0 || !t2StarS.isFinite() || t2StarS <= 0.0 || t2StarS > t1S ||
      !flipAngleRad.isFinite() || flipAngleRad < 0.0 || flipAngleRad > PI
    ) {
      return errInvalid("Require TR > 0, TE >= 0, 0 < T2* <= T1, and flipAngleRad in [0, π]")
    }
    val e1 = exp(-trS / t1S)
    val mzSteady = (1.0 - e1) / (1.0 - cos(flipAngleRad) * e1)
    val t2f = exp(-teS / t2StarS)
    val sig = sin(flipAngleRad) * mzSteady * t2f
    val ernst = acos(e1)
    return MedicalResult.Ok(
      MriSignalResult(
        tier = MedicalModelTier.MRI_BLOCH_ANALYTICAL,
        sequenceName = "Spoiled Gradient Echo (SPGR)",
        signalNormalized = sig,
        longitudinalFractionBeforeExcitation = mzSteady,
        transverseDecayFactor = t2f,
        ernstAngleRad = ernst,
        scopeNote = "Ideal RF-spoiled steady-state FLASH/SPGR; excludes k-space sampling, B1 inhomogeneity, and flow/diffusion",
      ),
    )
  }

  // ---- Medical ultrasound impedance, EF-8 delegation & Doppler (A64–A66) ----

  /** Normal-incidence acoustic impedance reflection and transmission (`R + T == 1`). */
  fun acousticImpedanceInterface(z1Rayl: Double, z2Rayl: Double): MedicalResult<AcousticInterfaceResult> {
    if (!z1Rayl.isFinite() || z1Rayl <= 0.0 || !z2Rayl.isFinite() || z2Rayl <= 0.0) {
      return errInvalid("Acoustic impedances z1Rayl and z2Rayl must be finite and > 0")
    }
    val rAmp = (z2Rayl - z1Rayl) / (z2Rayl + z1Rayl)
    val rInt = rAmp * rAmp
    val tInt = (4.0 * z1Rayl * z2Rayl) / ((z1Rayl + z2Rayl) * (z1Rayl + z2Rayl))
    val db = if (rInt > 0.0) 10.0 * log10(rInt) else null
    return MedicalResult.Ok(
      AcousticInterfaceResult(
        tier = MedicalModelTier.ULTRASOUND_IMPEDANCE_DOPPLER,
        impedance1Rayl = z1Rayl,
        impedance2Rayl = z2Rayl,
        amplitudeReflectionR = rAmp,
        intensityReflectionR = rInt,
        intensityTransmissionT = tInt,
        conservationResidual = abs((rInt + tInt) - 1.0),
        echoStrengthDb = db,
        scopeNote = "Planar normal-incidence lossless interface; excludes oblique refraction and speckle",
      ),
    )
  }

  /** Delegates preset tissue ultrasound echo/attenuation analysis to EF-8 [BeyondAudibleAcousticsEngine]. */
  fun analyzePresetUltrasound(params: UltrasoundParameters): MedicalResult<UltrasoundPresetResult> =
    MedicalResult.Ok(
      UltrasoundPresetResult(
        tier = MedicalModelTier.ULTRASOUND_IMPEDANCE_DOPPLER,
        analysis = BeyondAudibleAcousticsEngine().analyzeUltrasound(params),
        scopeNote = "Delegated to EF-8 BeyondAudibleAcousticsEngine preset tissue model",
      ),
    )

  /** Pulse-echo blood-flow Doppler frequency shift `Δf = 2 f_0 v cos θ / c` (stationary transducer). */
  fun dopplerFrequencyShift(
    transmittedFreqHz: Double,
    scattererSpeedMps: Double,
    beamFlowAngleRad: Double,
    soundSpeedMps: Double = 1_540.0,
  ): MedicalResult<DopplerShiftResult> {
    if (!transmittedFreqHz.isFinite() || transmittedFreqHz <= 0.0 ||
      !scattererSpeedMps.isFinite() || !beamFlowAngleRad.isFinite() ||
      !soundSpeedMps.isFinite() || soundSpeedMps <= 0.0
    ) {
      return errInvalid("Require finite f0 > 0, c > 0, speed, and beam-flow angle")
    }
    if (abs(scattererSpeedMps) >= 0.1 * soundSpeedMps) {
      return errDomain("|scattererSpeedMps| must be < 10% of soundSpeedMps for low-Mach pulse-echo approximation")
    }
    val df = (2.0 * transmittedFreqHz * scattererSpeedMps * cos(beamFlowAngleRad)) / soundSpeedMps
    return MedicalResult.Ok(
      DopplerShiftResult(
        tier = MedicalModelTier.ULTRASOUND_IMPEDANCE_DOPPLER,
        transmittedFreqHz = transmittedFreqHz,
        soundSpeedMps = soundSpeedMps,
        scattererSpeedMps = scattererSpeedMps,
        beamFlowAngleRad = beamFlowAngleRad,
        frequencyShiftHz = df,
        receivedFreqHz = transmittedFreqHz + df,
        scopeNote = "Low-Mach narrowband pulse-echo Doppler (positive v approaches transducer); excludes spectral broadening",
      ),
    )
  }

  /** Inverts pulse-echo Doppler shift to recover scatterer speed `v = c Δf / (2 f_0 cos θ)`. */
  fun velocityFromDopplerShift(
    transmittedFreqHz: Double,
    frequencyShiftHz: Double,
    beamFlowAngleRad: Double,
    soundSpeedMps: Double = 1_540.0,
  ): MedicalResult<Double> {
    if (!transmittedFreqHz.isFinite() || transmittedFreqHz <= 0.0 ||
      !frequencyShiftHz.isFinite() || !beamFlowAngleRad.isFinite() ||
      !soundSpeedMps.isFinite() || soundSpeedMps <= 0.0
    ) {
      return errInvalid("Require finite f0 > 0, c > 0, Δf, and angle")
    }
    val c = cos(beamFlowAngleRad)
    if (abs(c) < 1e-6) {
      return errDomain("Perpendicular beam-flow angle (cos θ ≈ 0): Doppler velocity inversion is singular")
    }
    return MedicalResult.Ok((soundSpeedMps * frequencyShiftHz) / (2.0 * transmittedFreqHz * c))
  }

  // ---- Nuclear medicine: PET coincidence & SPECT collimator (A67–A69, EF-15 delegation) ----

  /**
   * Bounded PET coincidence counting model delegating radioactive decay to EF-15
   * [NuclearPhysicsEngine.exponentialDecay].
   */
  fun petCoincidenceRates(
    initialActivityBq: Double,
    halfLifeS: Double,
    elapsedTimeS: Double,
    positronBranchingFraction: Double = 0.967,
    geometricEfficiency: Double = 0.05,
    detectorEfficiency: Double = 0.8,
    lorLineIntegralMuDs: Double = 2.0,
    coincidenceWindowS: Double = 4.5e-9,
    singlesRate1PerS: Double = 0.0,
    singlesRate2PerS: Double = 0.0,
    scatterRatePerS: Double = 0.0,
  ): MedicalResult<PetCoincidenceResult> {
    if (!initialActivityBq.isFinite() || initialActivityBq < 0.0 ||
      !halfLifeS.isFinite() || halfLifeS <= 0.0 || !elapsedTimeS.isFinite() || elapsedTimeS < 0.0 ||
      !positronBranchingFraction.isFinite() || positronBranchingFraction !in 0.0..1.0 ||
      !geometricEfficiency.isFinite() || geometricEfficiency !in 0.0..1.0 ||
      !detectorEfficiency.isFinite() || detectorEfficiency !in 0.0..1.0 ||
      !lorLineIntegralMuDs.isFinite() || lorLineIntegralMuDs < 0.0 ||
      !coincidenceWindowS.isFinite() || coincidenceWindowS < 0.0 ||
      !singlesRate1PerS.isFinite() || singlesRate1PerS < 0.0 ||
      !singlesRate2PerS.isFinite() || singlesRate2PerS < 0.0 ||
      !scatterRatePerS.isFinite() || scatterRatePerS < 0.0
    ) {
      return errInvalid("Require valid non-negative rates/times, halfLifeS > 0, and efficiencies/fractions in [0, 1]")
    }
    val lambda = ln(2.0) / halfLifeS
    val n0 = if (initialActivityBq > 0.0) initialActivityBq / lambda else 0.0
    val decay = when (val r = NuclearPhysicsEngine.exponentialDecay(n0, halfLifeS, elapsedTimeS)) {
      is NuclearResult.Ok -> r.value
      is NuclearResult.Err -> return errInvalid("Decay delegation failed: ${r.failure.message}")
    }
    val actScan = decay.activityBq
    val af = exp(-lorLineIntegralMuDs)
    val rTrue = actScan * positronBranchingFraction * geometricEfficiency * detectorEfficiency * detectorEfficiency * af
    val rRand = 2.0 * coincidenceWindowS * singlesRate1PerS * singlesRate2PerS
    val denom = rTrue + scatterRatePerS + rRand
    val necr = if (denom > 0.0) (rTrue * rTrue) / denom else 0.0
    val randToTrue = if (rTrue > 0.0) rRand / rTrue else null
    return MedicalResult.Ok(
      PetCoincidenceResult(
        tier = MedicalModelTier.PET_COINCIDENCE_FOUNDATION,
        activityAtScanBq = actScan,
        lorAttenuationFactor = af,
        trueCoincidenceRatePerS = rTrue,
        randomCoincidenceRatePerS = rRand,
        noiseEquivalentCountRatePerS = necr,
        randomToTrueRatio = randToTrue,
        scopeNote = "Idealized single-LOR PET coincidence model using smoothed-randoms NECR; excludes dead-time and TOF reconstruction",
      ),
    )
  }

  /**
   * Bounded SPECT parallel-hole collimator sensitivity (Anger approximation) and Poisson counting
   * statistics delegated to EF-15 [NuclearPhysicsEngine.countingStatistics].
   */
  fun spectProjectionCounts(
    activityBq: Double,
    acquisitionTimeS: Double,
    holeDiameterM: Double,
    holeLengthM: Double,
    septalThicknessM: Double,
    detectorEfficiency: Double = 0.9,
    gammaBranchingFraction: Double = 0.89,
    attenuationLineIntegralMuDs: Double = 0.0,
    backgroundCounts: Double = 0.0,
    holeGeometryConstantK: Double = 0.24,
  ): MedicalResult<SpectProjectionResult> {
    if (!activityBq.isFinite() || activityBq < 0.0 ||
      !acquisitionTimeS.isFinite() || acquisitionTimeS <= 0.0 ||
      !holeDiameterM.isFinite() || holeDiameterM <= 0.0 ||
      !holeLengthM.isFinite() || holeLengthM <= 0.0 ||
      !septalThicknessM.isFinite() || septalThicknessM < 0.0 ||
      !detectorEfficiency.isFinite() || detectorEfficiency !in 0.0..1.0 ||
      !gammaBranchingFraction.isFinite() || gammaBranchingFraction !in 0.0..1.0 ||
      !attenuationLineIntegralMuDs.isFinite() || attenuationLineIntegralMuDs < 0.0 ||
      !backgroundCounts.isFinite() || backgroundCounts < 0.0 ||
      !holeGeometryConstantK.isFinite() || holeGeometryConstantK <= 0.0
    ) {
      return errInvalid("Require valid SPECT geometry, positive acquisitionTimeS, and efficiencies in [0, 1]")
    }
    val factor = holeGeometryConstantK * (holeDiameterM * holeDiameterM) / (holeLengthM * (holeDiameterM + septalThicknessM))
    val gColl = factor * factor
    val af = exp(-attenuationLineIntegralMuDs)
    val expectedNet = activityBq * gammaBranchingFraction * gColl * detectorEfficiency * af * acquisitionTimeS
    val gross = expectedNet + backgroundCounts
    val stats = when (
      val r = NuclearPhysicsEngine.countingStatistics(
        grossCounts = gross,
        liveTimeS = acquisitionTimeS,
        backgroundCounts = backgroundCounts,
        backgroundLiveTimeS = acquisitionTimeS,
        detectorEfficiency = gColl * detectorEfficiency * af,
        branchingFraction = gammaBranchingFraction,
      )
    ) {
      is NuclearResult.Ok -> r.value
      is NuclearResult.Err -> return errInvalid("SPECT counting stats failed: ${r.failure.message}")
    }
    return MedicalResult.Ok(
      SpectProjectionResult(
        tier = MedicalModelTier.SPECT_COLLIMATOR_FOUNDATION,
        geometricEfficiency = gColl,
        attenuationFactor = af,
        expectedCounts = expectedNet,
        countingStats = stats,
        scopeNote = "Idealized parallel-hole Anger sensitivity; omits septal penetration, depth-dependent blur, and tomographic reconstruction",
      ),
    )
  }

  private fun errInvalid(msg: String): MedicalResult.Err = MedicalResult.Err(MedicalFailure.InvalidInput(msg))
  private fun errDomain(msg: String): MedicalResult.Err = MedicalResult.Err(MedicalFailure.OutOfValidityDomain(msg))
}
