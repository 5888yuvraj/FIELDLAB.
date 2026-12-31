package com.example.physics.waves

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Pure Kotlin/JVM physics facade for CI-16 gap completion (`W70`, `W84`, `W96`).
 *
 * Strictly reuses existing accepted engines with zero duplicated solvers:
 * - `W70` Acoustic beats: reuses [BeatsEngine] + [SoundPressureMedium.AIR_20C]
 * - `W84` Acoustic interference: reuses [WaveInterferenceEngine] + [DecibelScaleEngine] + [SoundPressureMedium.AIR_20C]
 * - `W96` Mechanical wave dispersion: reuses [GroupVelocityEngine]
 */
object AcousticWaveQuantitiesCi16Facade {

  const val SPEED_OF_SOUND_AIR_20C_MPS = 343.2

  // --- W70: Beats in sound ---

  data class AcousticBeatsEval(
    val frequency1Hz: Double,
    val frequency2Hz: Double,
    val carrierFrequencyHz: Double,
    val beatFrequencyHz: Double,
    val beatPeriodS: Double?,
    val modulationDepth: Double,
    val wavelengthAvgM: Double,
    val regimeLabel: String,
    val psychoacousticNote: String,
    val envelopeMaxNorm: Double,
    val envelopeMinNorm: Double,
    val windowDurationS: Double,
    val resultantWave: List<Pair<Double, Double>>,
    val upperEnvelope: List<Pair<Double, Double>>,
    val lowerEnvelope: List<Pair<Double, Double>>,
    val wave1Visual: List<Pair<Double, Double>>,
    val scopeNote: String,
  )

  /**
   * Evaluates audible two-tone acoustic beats using [BeatsEngine].
   * Visualizes a modulated carrier time window so both the envelope and rapid carrier stay legible;
   * no audio synthesis or playback is performed.
   */
  fun evaluateAcousticBeats(
    frequency1Hz: Double = 440.0,
    frequency2Hz: Double = 444.0,
    amplitude1Norm: Double = 1.0,
    amplitude2Norm: Double = 1.0,
    phaseOffsetDeg: Double = 0.0,
  ): AcousticBeatsEval {
    val f1 = frequency1Hz.coerceIn(100.0, 1200.0)
    val f2 = frequency2Hz.coerceIn(100.0, 1200.0)
    val a1 = amplitude1Norm.coerceIn(0.1, 1.5)
    val a2 = amplitude2Norm.coerceIn(0.1, 1.5)
    val phase2Rad = phaseOffsetDeg.coerceIn(-180.0, 180.0) * PI / 180.0

    val params = BeatsParameters(
      amplitude1M = a1,
      amplitude2M = a2,
      frequency1Hz = f1,
      frequency2Hz = f2,
      phase1Rad = 0.0,
      phase2Rad = phase2Rad,
    )
    val engine = BeatsEngine(params)
    val analysis = engine.analysis
    val fBeat = analysis.beatFrequencyHz
    val fAvg = analysis.carrierFrequencyHz
    val speed = SoundPressureMedium.AIR_20C.speedMps

    val windowS = when {
      analysis.regime == BeatsRegime.IDENTICAL_FREQUENCY -> (4.0 / max(fAvg, 1.0)).coerceIn(0.005, 0.05)
      fBeat < 1.0 -> (1.5 / max(fBeat, 0.25)).coerceAtMost(2.5)
      fBeat <= 20.0 -> (2.0 / fBeat).coerceIn(0.1, 2.0)
      else -> (3.0 / fBeat).coerceIn(0.02, 0.25)
    }

    val rawSamples = engine.sampleWindow(
      tStartSeconds = 0.0,
      tEndSeconds = windowS,
      sampleCount = 260,
    )

    // When carrier cycles exceed visual pixel resolution, show a scaled visual carrier frequency
    // inside the exact physical envelope so the envelope and modulation stay legible.
    val carrierCyclesInWindow = fAvg * windowS
    val useDisplayCarrier = carrierCyclesInWindow > 22.0
    val displayCarrierRatio = if (useDisplayCarrier) 18.0 / carrierCyclesInWindow else 1.0

    val resCurve = ArrayList<Pair<Double, Double>>(rawSamples.size)
    val upperEnv = ArrayList<Pair<Double, Double>>(rawSamples.size)
    val lowerEnv = ArrayList<Pair<Double, Double>>(rawSamples.size)
    val w1Curve = ArrayList<Pair<Double, Double>>(rawSamples.size)

    for (s in rawSamples) {
      val t = s.timeSeconds
      upperEnv.add(t to s.envelopeAmplitudeM)
      lowerEnv.add(t to -s.envelopeAmplitudeM)
      if (useDisplayCarrier) {
        val omegaDisp = 2.0 * PI * fAvg * displayCarrierRatio
        val deltaW = 2.0 * PI * (f1 - f2)
        val envArg = 0.5 * (deltaW * t - phase2Rad)
        val carrierVal = kotlin.math.cos(omegaDisp * t + 0.5 * phase2Rad)
        resCurve.add(t to (s.envelopeAmplitudeM * carrierVal))
        w1Curve.add(t to (a1 * kotlin.math.cos(omegaDisp * t + envArg)))
      } else {
        resCurve.add(t to s.resultantM)
        w1Curve.add(t to s.x1M)
      }
    }

    val (regimeLabel, psychoNote) = when {
      analysis.regime == BeatsRegime.IDENTICAL_FREQUENCY ->
        "UNISON · NO BEATS" to "Identical frequencies yield a steady tone whose constant amplitude depends on phase Δφ."
      fBeat <= 15.0 ->
        "AUDIBLE BEATS" to "Loudness rises and falls smoothly at f_beat = |f₁ − f₂| around pitch f_avg."
      fBeat <= 60.0 ->
        "ROUGHNESS ZONE" to "Above ~15 Hz the modulation blurs into perceptual acoustic roughness rather than distinct beats."
      else ->
        "SEPARATED TONES" to "Large |f₁ − f₂| exceeds the critical band; ears resolve two distinct pitches."
    }

    val carrierNote = if (useDisplayCarrier) {
      "Envelope is plotted at exact SI time t; carrier ripples are down-scaled for clarity (exact f_avg = ${"%.1f".format(fAvg)} Hz)."
    } else {
      "Waveform and amplitude envelope plotted at exact SI time t (f_avg = ${"%.1f".format(fAvg)} Hz)."
    }

    return AcousticBeatsEval(
      frequency1Hz = f1,
      frequency2Hz = f2,
      carrierFrequencyHz = fAvg,
      beatFrequencyHz = fBeat,
      beatPeriodS = analysis.beatPeriodSeconds,
      modulationDepth = analysis.modulationDepth,
      wavelengthAvgM = speed / fAvg,
      regimeLabel = regimeLabel,
      psychoacousticNote = psychoNote,
      envelopeMaxNorm = analysis.envelopeMaxM,
      envelopeMinNorm = analysis.envelopeMinM,
      windowDurationS = windowS,
      resultantWave = resCurve,
      upperEnvelope = upperEnv,
      lowerEnvelope = lowerEnv,
      wave1Visual = w1Curve,
      scopeNote = "$carrierNote Offline analytical model (BeatsEngine); no audio playback.",
    )
  }

  // --- W84: Acoustic interference ---

  data class AcousticInterferenceEval(
    val frequencyHz: Double,
    val wavelengthM: Double,
    val separationM: Double,
    val relativePhaseDeg: Double,
    val isCoherent: Boolean,
    val singleSpeakerSplDb: Double,
    val probeXM: Double,
    val probeYM: Double,
    val r1M: Double,
    val r2M: Double,
    val pathDifferenceM: Double,
    val phaseDifferenceDeg: Double,
    val classificationLabel: String,
    val coherentSplDb: Double,
    val incoherentSplDb: Double,
    val interferenceGainDb: Double,
    val intensityWPerM2: Double,
    val incoherentIntensityWPerM2: Double,
    val fringeSpacingM: Double?,
    val constructiveCount: Int,
    val destructiveCount: Int,
    val angleDegToSplDb: List<Pair<Double, Double>>,
    val angleDegToIncoherentDb: List<Pair<Double, Double>>,
    val scopeNote: String,
  )

  /**
   * Evaluates two-speaker acoustic interference in 20 °C dry air reusing [WaveInterferenceEngine]
   * and [DecibelScaleEngine]. Distinguishes physical intensity (W/m²), SPL (dB re 20 µPa),
   * and perceived loudness (psychoacoustic, ~+10 dB ≈ roughly twice as loud).
   */
  fun evaluateAcousticInterference(
    frequencyHz: Double = 686.4,
    separationM: Double = 1.50,
    relativePhaseDeg: Double = 0.0,
    isCoherent: Boolean = true,
    singleSpeakerSplDb: Double = 70.0,
    probeXM: Double = 6.0,
    probeYM: Double = 0.0,
    screenDistanceM: Double = 10.0,
  ): AcousticInterferenceEval {
    val air = SoundPressureMedium.AIR_20C
    val f = frequencyHz.coerceIn(100.0, 2000.0)
    val lambda = air.speedMps / f
    val d = separationM.coerceIn(0.25, 4.0)
    val spl0 = singleSpeakerSplDb.coerceIn(40.0, 100.0)
    val px = probeXM.coerceIn(1.5, 16.0)
    val py = probeYM.coerceIn(-8.0, 8.0)

    val pRef = air.refPressurePa
    val iRef = 1.0e-12
    val iSingle = iRef * 10.0.pow(spl0 / 10.0)
    val pRmsSingle = pRef * 10.0.pow(spl0 / 20.0)

    val params = WaveInterferenceParameters(
      wavelengthM = lambda,
      sourceSeparationM = d,
      screenDistanceM = screenDistanceM.coerceAtLeast(3.0),
      amplitude1M = pRmsSingle,
      amplitude2M = pRmsSingle,
      relativePhaseDeg = relativePhaseDeg.coerceIn(-180.0, 180.0),
      frequencyHz = f,
      observationXM = px,
      observationYM = py,
      isCoherent = isCoherent,
    )
    val wiEngine = WaveInterferenceEngine(params)
    val dbEngine = DecibelScaleEngine()
    val point = wiEngine.evaluatePoint(px, py)

    val iIncoherent = 2.0 * iSingle
    val splIncoherent = dbEngine.addIncoherentLevelsDb(spl0, spl0)
    val ratioToSingle = if (pRmsSingle > 0.0) {
      (point.resultantAmplitudeM / pRmsSingle).let { it * it }
    } else 0.0
    val iCoherent = (iSingle * ratioToSingle).coerceAtLeast(1e-18)
    val splCoherent = (spl0 + 10.0 * log10((iCoherent / iSingle).coerceAtLeast(1e-6))).coerceAtLeast(0.0)
    val gainDb = splCoherent - splIncoherent

    val profile = wiEngine.sampleFarFieldProfile(sampleCount = 151)
    val splCurve = profile.map { sample ->
      val deg = sample.angleRad * 180.0 / PI
      val ampRatioSq = if (pRmsSingle > 0.0) sample.intensity / (pRmsSingle * pRmsSingle) else 0.0
      val db = (spl0 + 10.0 * log10(ampRatioSq.coerceAtLeast(1e-6))).coerceIn(0.0, 130.0)
      deg to db
    }
    val incLine = profile.map { sample ->
      (sample.angleRad * 180.0 / PI) to splIncoherent
    }

    val classificationLabel = when {
      !isCoherent -> "INCOHERENT (+3.0 dB)"
      point.classification == InterferenceClassification.CONSTRUCTIVE -> "CONSTRUCTIVE (+6.0 dB max)"
      point.classification == InterferenceClassification.DESTRUCTIVE -> "DESTRUCTIVE (NULL ZONE)"
      else -> "PARTIAL INTERFERENCE"
    }

    return AcousticInterferenceEval(
      frequencyHz = f,
      wavelengthM = lambda,
      separationM = d,
      relativePhaseDeg = relativePhaseDeg.coerceIn(-180.0, 180.0),
      isCoherent = isCoherent,
      singleSpeakerSplDb = spl0,
      probeXM = px,
      probeYM = py,
      r1M = point.r1M,
      r2M = point.r2M,
      pathDifferenceM = point.pathDifferenceM,
      phaseDifferenceDeg = point.wrappedPhaseDifferenceRad * 180.0 / PI,
      classificationLabel = classificationLabel,
      coherentSplDb = splCoherent,
      incoherentSplDb = splIncoherent,
      interferenceGainDb = gainDb,
      intensityWPerM2 = iCoherent,
      incoherentIntensityWPerM2 = iIncoherent,
      fringeSpacingM = params.smallAngleFringeSpacingM,
      constructiveCount = wiEngine.constructiveAnglesRad().size,
      destructiveCount = wiEngine.destructiveAnglesRad().size,
      angleDegToSplDb = splCurve,
      angleDegToIncoherentDb = incLine,
      scopeNote = "Dry air 20 °C (c = 343.2 m/s, p_ref = 20 µPa) via WaveInterferenceEngine + DecibelScaleEngine. Physical intensity (W/m²) and SPL (dB) differ from perceived loudness (+10 dB ≈ 2× loudness). No room reflections included.",
    )
  }

  // --- W96: Mechanical wave dispersion ---

  data class MechanicalDispersionEval(
    val model: DispersionModel,
    val probeKRadPerM: Double,
    val omegaRadPerS: Double,
    val wavelengthM: Double,
    val phaseVelocityMps: Double,
    val groupVelocityMps: Double,
    val secantGroupVelocityMps: Double,
    val ratioVgOverVp: Double,
    val regime: DispersionRegime,
    val omegaCurve: List<Pair<Double, Double>>,
    val vpCurve: List<Pair<Double, Double>>,
    val vgCurve: List<Pair<Double, Double>>,
    val linearRefCurve: List<Pair<Double, Double>>,
    val scopeNote: String,
  )

  /**
   * Evaluates mechanical wave dispersion relations (`ω(k)`, `v_p(k) = ω/k`, `v_g(k) = dω/dk`)
   * strictly reusing [GroupVelocityEngine]. Distinct from optical Cauchy glass dispersion (W62).
   */
  fun evaluateMechanicalDispersion(
    model: DispersionModel = DispersionModel.STIFF_STRING,
    probeKRadPerM: Double = 2.0,
    stiffnessAlphaM2: Double = 0.20,
    baseSpeedMps: Double = 2.5,
  ): MechanicalDispersionEval {
    val kProbe = probeKRadPerM.coerceIn(0.25, 5.5)
    val alpha = stiffnessAlphaM2.coerceIn(0.0, 0.8)
    val c = baseSpeedMps.coerceIn(0.8, 6.0)

    val params = GroupVelocityParameters(
      model = model,
      wavenumberK = kProbe,
      deltaK = 0.15,
      baseSpeedC = c,
      stiffnessAlpha = alpha,
    )
    val engine = GroupVelocityEngine(params)
    val analysis = engine.analyze()

    val kMax = 6.0
    val count = 120
    val omegaCurve = ArrayList<Pair<Double, Double>>(count)
    val vpCurve = ArrayList<Pair<Double, Double>>(count)
    val vgCurve = ArrayList<Pair<Double, Double>>(count)
    val linearRef = ArrayList<Pair<Double, Double>>(count)
    val refSlope = if (model == DispersionModel.DEEP_WATER) {
      sqrt(params.gravityG / kProbe)
    } else {
      c
    }

    for (i in 0 until count) {
      val k = 0.25 + (kMax - 0.25) * (i.toDouble() / (count - 1).toDouble())
      val w = engine.omegaAt(k)
      val vp = w / k
      val vg = engine.groupVelocityAt(k)
      omegaCurve.add(k to w)
      vpCurve.add(k to vp)
      vgCurve.add(k to vg)
      linearRef.add(k to (refSlope * k))
    }

    val modelDesc = when (model) {
      DispersionModel.NON_DISPERSIVE -> "Ideal nondispersive medium: ω = ck so v_p = v_g = c for all k."
      DispersionModel.STIFF_STRING -> "Euler–Bernoulli stiff string: ω = ck√(1 + αk²) yields anomalous dispersion (v_g > v_p) as bending stiffness dominates high k."
      DispersionModel.DEEP_WATER -> "Deep-water gravity wave: ω = √(gk) yields normal dispersion (v_g = ½ v_p < v_p); long swells outrun short ripples."
      DispersionModel.WAVEGUIDE -> "Elastic/Klein–Gordon waveguide: ω = √(c²k² + ω_c²) yields normal dispersion with v_p·v_g = c² and cutoff ω_c."
      DispersionModel.BACKWARD_ENVELOPE -> "Illustrative negative-curvature branch ω = ω₀ − bk² where energy envelope moves opposite to carrier crests (v_g < 0 < v_p)."
    }

    return MechanicalDispersionEval(
      model = model,
      probeKRadPerM = kProbe,
      omegaRadPerS = analysis.omegaRadPerS,
      wavelengthM = analysis.wavelengthMeters,
      phaseVelocityMps = analysis.phaseVelocityMps,
      groupVelocityMps = analysis.groupVelocityMps,
      secantGroupVelocityMps = analysis.secantGroupVelocityMps,
      ratioVgOverVp = analysis.ratioVgOverVp,
      regime = analysis.regime,
      omegaCurve = omegaCurve,
      vpCurve = vpCurve,
      vgCurve = vgCurve,
      linearRefCurve = linearRef,
      scopeNote = "$modelDesc Computed via GroupVelocityEngine; distinct from optical Cauchy dispersion (W62).",
    )
  }
}
