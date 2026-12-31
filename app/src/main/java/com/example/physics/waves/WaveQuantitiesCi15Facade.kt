package com.example.physics.waves

import com.example.physics.wavepropagation.WavePropagationDirection
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.sqrt

// ---- DTOs & Presets for CI-15 Wave Speed (W40) & Wavelength and Frequency (W41) ----

enum class WaveMediumPreset(val label: String, val speedEquation: String) {
  TAUT_STRING("Taut String", "v = √(T / μ)"),
  SHALLOW_WATER("Shallow Water", "v = √(g h)"),
  DRY_AIR_SOUND("Dry Air (Ideal Gas)", "v = √(γ R T / M)"),
}

enum class WaveLockMode(val label: String) {
  FIXED_SPEED("Fixed v (λ ∝ 1/f)"),
  FIXED_WAVELENGTH("Fixed λ (v ∝ f)"),
  FIXED_FREQUENCY("Fixed f (v ∝ λ)"),
}

data class WaveMediumComparisonBar(
  val label: String,
  val speedMPerS: Double,
  val isSelected: Boolean,
)

data class WaveSpeedEval(
  val medium: WaveMediumPreset,
  val tensionN: Double,
  val linearDensityKgPerM: Double,
  val waterDepthM: Double,
  val temperatureC: Double,
  val waveSpeedMPerS: Double,
  val referenceFrequencyHz: Double,
  val wavelengthM: Double,
  val amplitudeM: Double,
  val maxParticleSpeedMPerS: Double,
  val travelDistanceM: Double,
  val travelTimeS: Double,
  val evalTimeS: Double,
  val trackedCrestXM: Double,
  val spatialProfile: List<Pair<Double, Double>>,
  val comparisonBars: List<WaveMediumComparisonBar>,
  val scopeNote: String,
)

data class WavelengthFrequencyEval(
  val lockMode: WaveLockMode,
  val frequencyHz: Double,
  val wavelengthM: Double,
  val waveSpeedMPerS: Double,
  val periodS: Double,
  val waveNumberRadPerM: Double,
  val angularFrequencyRadPerS: Double,
  val amplitudeM: Double,
  val maxParticleSpeedMPerS: Double,
  val cyclesInWindow: Double,
  val evalTimeS: Double,
  val trackedCrestXM: Double,
  val windowSpanM: Double,
  val spatialProfile: List<Pair<Double, Double>>,
  val particleHistory: List<Pair<Double, Double>>,
  val inverseCurveFreqToLambda: List<Pair<Double, Double>>,
  val scopeNote: String,
)

/**
 * Pure Kotlin/JVM facade completing CI-15 **`W40` (Wave speed)** and
 * **`W41` (Wavelength and frequency)**.
 * Reuses [WavePropagationEngine], [WavePropagationParameters], and [WavePropagationDirection]
 * directly with zero Android/Compose dependencies.
 */
object WaveQuantitiesCi15Facade {

  private const val G0 = 9.80665
  private const val R_GAS = 8.314462618
  private const val GAMMA_AIR = 1.4
  private const val MOLAR_MASS_AIR_KG_PER_MOL = 0.0289652

  // ---- W40: Wave speed ----
  fun evaluateWaveSpeed(
    medium: WaveMediumPreset = WaveMediumPreset.TAUT_STRING,
    tensionN: Double = 64.0,
    linearDensityKgPerM: Double = 0.25,
    waterDepthM: Double = 2.5,
    temperatureC: Double = 20.0,
    referenceFrequencyHz: Double = 2.0,
    amplitudeM: Double = 0.5,
    travelDistanceM: Double = 20.0,
    evalTimeS: Double = 0.25,
  ): WaveSpeedEval {
    val tension = tensionN.coerceIn(5.0, 250.0)
    val mu = linearDensityKgPerM.coerceIn(0.02, 2.0)
    val depth = waterDepthM.coerceIn(0.1, 20.0)
    val tempC = temperatureC.coerceIn(-40.0, 80.0)
    val tempK = tempC + 273.15
    val amp = amplitudeM.coerceIn(0.05, 1.5)
    val dist = travelDistanceM.coerceIn(1.0, 500.0)
    val tEval = evalTimeS.coerceIn(0.0, 4.0)

    val stringSpeed = sqrt(tension / mu)
    val waterSpeed = sqrt(G0 * depth)
    val airSpeed = sqrt(GAMMA_AIR * R_GAS * tempK / MOLAR_MASS_AIR_KG_PER_MOL)

    val v = when (medium) {
      WaveMediumPreset.TAUT_STRING -> stringSpeed
      WaveMediumPreset.SHALLOW_WATER -> waterSpeed
      WaveMediumPreset.DRY_AIR_SOUND -> airSpeed
    }
    // Keep reference wavelength readable on screen for both low-speed strings and ~343 m/s air.
    val effectiveFreq = when (medium) {
      WaveMediumPreset.DRY_AIR_SOUND -> referenceFrequencyHz.coerceIn(20.0, 500.0)
      else -> referenceFrequencyHz.coerceIn(0.25, 10.0)
    }
    val lambda = v / effectiveFreq
    val params = WavePropagationParameters(
      amplitudeM = amp,
      wavelengthM = lambda,
      frequencyHz = effectiveFreq,
      initialPhaseRad = 0.0,
      direction = WavePropagationDirection.RIGHT,
    )
    val engine = WavePropagationEngine(params)
    val xSpan = max(lambda * 2.5, 4.0)
    val profile = engine.sampleProfile(0.0, xSpan, sampleCount = 100, tSeconds = tEval)
    val crestX = engine.trackedCrestPosition(0.0, xSpan, tEval)
    val travelTime = engine.travelTimeForDistance(dist)

    val note = when (medium) {
      WaveMediumPreset.TAUT_STRING ->
        "Taut-string limit (small slope, ideal flexible wire): v = √(T/μ) depends on tension and mass density, not amplitude. Peak particle speed Aω is separate from crest speed v."
      WaveMediumPreset.SHALLOW_WATER ->
        "Shallow-water gravity-wave limit (λ ≫ h, non-dispersive): v = √(gh). Deeper water travels faster; finite-depth dispersion is covered in Surface Waves."
      WaveMediumPreset.DRY_AIR_SOUND ->
        "Ideal diatomic gas (γ = 1.40, M = 0.02897 kg/mol): v = √(γRT/M). At 20 °C, v ≈ 343.2 m/s. Uses WavePropagationEngine with travel time t = d/v."
    }

    return WaveSpeedEval(
      medium = medium,
      tensionN = tension,
      linearDensityKgPerM = mu,
      waterDepthM = depth,
      temperatureC = tempC,
      waveSpeedMPerS = v,
      referenceFrequencyHz = effectiveFreq,
      wavelengthM = lambda,
      amplitudeM = amp,
      maxParticleSpeedMPerS = params.maxParticleSpeedMPerS,
      travelDistanceM = dist,
      travelTimeS = travelTime,
      evalTimeS = tEval,
      trackedCrestXM = crestX,
      spatialProfile = profile.map { it.xM to it.yM },
      comparisonBars = listOf(
        WaveMediumComparisonBar("String", stringSpeed, medium == WaveMediumPreset.TAUT_STRING),
        WaveMediumComparisonBar("Shallow H₂O", waterSpeed, medium == WaveMediumPreset.SHALLOW_WATER),
        WaveMediumComparisonBar("Dry Air", airSpeed, medium == WaveMediumPreset.DRY_AIR_SOUND),
      ),
      scopeNote = note,
    )
  }

  // ---- W41: Wavelength and frequency ----
  fun evaluateWavelengthFrequency(
    lockMode: WaveLockMode = WaveLockMode.FIXED_SPEED,
    frequencyHz: Double = 1.0,
    wavelengthM: Double = 4.0,
    lockedSpeedMPerS: Double = 4.0,
    amplitudeM: Double = 0.7,
    evalTimeS: Double = 0.25,
    windowSpanM: Double = 10.0,
  ): WavelengthFrequencyEval {
    val span = windowSpanM.coerceIn(4.0, 20.0)
    val amp = amplitudeM.coerceIn(0.1, 1.5)
    val tEval = evalTimeS.coerceIn(0.0, 6.0)
    val vLocked = lockedSpeedMPerS.coerceIn(0.8, 12.0)

    val (f, lambda) = when (lockMode) {
      WaveLockMode.FIXED_SPEED -> {
        val fSafe = frequencyHz.coerceIn(0.25, 4.0)
        fSafe to (vLocked / fSafe)
      }
      WaveLockMode.FIXED_WAVELENGTH -> {
        val fSafe = frequencyHz.coerceIn(0.25, 4.0)
        val lSafe = wavelengthM.coerceIn(0.8, 10.0)
        fSafe to lSafe
      }
      WaveLockMode.FIXED_FREQUENCY -> {
        val fSafe = frequencyHz.coerceIn(0.25, 4.0)
        val lSafe = wavelengthM.coerceIn(0.8, 10.0)
        fSafe to lSafe
      }
    }

    val params = WavePropagationParameters(
      amplitudeM = amp,
      wavelengthM = lambda,
      frequencyHz = f,
      initialPhaseRad = 0.0,
      direction = WavePropagationDirection.RIGHT,
    )
    val engine = WavePropagationEngine(params)
    val profile = engine.sampleProfile(0.0, span, sampleCount = 120, tSeconds = tEval)
    val histWin = max(params.periodSeconds * 2.5, 2.0).coerceAtMost(8.0)
    val hist = engine.sampleParticleHistory(xM = 0.0, tStartSeconds = 0.0, tEndSeconds = histWin, sampleCount = 80)

    // Inverse curve λ(f) = v / f for the active wave speed so the operating point always lies on the curve.
    val vActive = params.waveSpeedMPerS
    val invCurve = (0..60).map { i ->
      val fi = 0.25 + 3.75 * i / 60.0
      fi to (vActive / fi).coerceAtMost(20.0)
    }

    val note = when (lockMode) {
      WaveLockMode.FIXED_SPEED ->
        "Fixed medium speed v = ${"%.2f".format(vActive)} m/s: doubling f halves λ (λ = v/f). Reuses WavePropagationEngine showing constant crest speed and inverse λ–f hyperbola."
      WaveLockMode.FIXED_WAVELENGTH ->
        "Fixed wavelength λ = ${"%.2f".format(lambda)} m: raising f increases wave speed v = fλ proportionally while spatial crest spacing stays unchanged."
      WaveLockMode.FIXED_FREQUENCY ->
        "Fixed source frequency f = ${"%.2f".format(f)} Hz (as across a medium boundary): changing medium speed stretches or compresses λ = v/f without changing period T = 1/f."
    }

    return WavelengthFrequencyEval(
      lockMode = lockMode,
      frequencyHz = f,
      wavelengthM = lambda,
      waveSpeedMPerS = vActive,
      periodS = params.periodSeconds,
      waveNumberRadPerM = params.waveNumberRadPerM,
      angularFrequencyRadPerS = params.angularFrequencyRadPerS,
      amplitudeM = amp,
      maxParticleSpeedMPerS = params.maxParticleSpeedMPerS,
      cyclesInWindow = span / lambda,
      evalTimeS = tEval,
      trackedCrestXM = engine.trackedCrestPosition(0.0, span, tEval),
      windowSpanM = span,
      spatialProfile = profile.map { it.xM to it.yM },
      particleHistory = hist.map { it.tSeconds to it.yM },
      inverseCurveFreqToLambda = invCurve,
      scopeNote = note,
    )
  }
}
