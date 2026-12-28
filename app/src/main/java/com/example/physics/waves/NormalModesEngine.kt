package com.example.physics.waves

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Validated parameters for W38 — Normal Modes (Curriculum W57). */
data class NormalModesParameters(
  val boundary: StandingBoundaryCondition = StandingBoundaryCondition.FIXED_FIXED,
  val lengthMeters: Double = DEFAULT_LENGTH_M,
  val waveSpeedMps: Double = DEFAULT_WAVE_SPEED_MPS,
  val linearDensityKgPerM: Double = DEFAULT_DENSITY_KG_PER_M,
  /** Modal displacement amplitudes `c₁..c₅` (meters) for mode order indices `1..5`. */
  val modalAmplitudesMeters: List<Double> = DEFAULT_AMPLITUDES,
) {
  init {
    require(lengthMeters.isFinite() && lengthMeters > 0.0) { "lengthMeters must be > 0" }
    require(waveSpeedMps.isFinite() && waveSpeedMps > 0.0) { "waveSpeedMps must be > 0" }
    require(linearDensityKgPerM.isFinite() && linearDensityKgPerM > 0.0) { "linearDensity must be > 0" }
    require(modalAmplitudesMeters.size == MODE_COUNT) {
      "modalAmplitudesMeters must contain exactly $MODE_COUNT entries"
    }
    require(modalAmplitudesMeters.all { it.isFinite() && it >= 0.0 }) {
      "All modal amplitudes must be finite and >= 0"
    }
  }

  companion object {
    const val MODE_COUNT = 5
    const val DEFAULT_LENGTH_M = 2.0
    const val DEFAULT_WAVE_SPEED_MPS = 4.0
    const val DEFAULT_DENSITY_KG_PER_M = 0.05
    val DEFAULT_AMPLITUDES = listOf(0.55, 0.25, 0.15, 0.0, 0.0)
  }
}

/** Eigenmode properties and exact orthogonal energy for one normal mode. */
data class NormalModeInfo(
  val orderIndex: Int,
  val harmonicNumber: Int,
  val wavelengthMeters: Double,
  val wavenumberRadPerM: Double,
  val frequencyHz: Double,
  val angularFreqRadPerS: Double,
  val amplitudeMeters: Double,
  val nodeCount: Int,
  val totalEnergyJoules: Double,
  val kineticEnergyJoules: Double,
  val potentialEnergyJoules: Double,
  val energyFraction: Double,
)

/** Complete multi-mode summary verifying orthogonality `E_total = Σ E_m`. */
data class NormalModesSummary(
  val modes: List<NormalModeInfo>,
  val totalEnergyJoules: Double,
  val totalKineticJoules: Double,
  val totalPotentialJoules: Double,
  val fundamentalFrequencyHz: Double,
  val dominantModeOrder: Int,
)

/**
 * Pure Kotlin/JVM physics engine for W38 — Normal Modes (Curriculum W57).
 *
 * Computes quantized eigenmodes and exact orthogonal superposition:
 * `y(x, t) = Σ c_m φ_m(x) cos(ω_m t)` with `E_m = ¼ μ L ω_m² c_m²`.
 */
class NormalModesEngine(
  initialParameters: NormalModesParameters = NormalModesParameters(),
) {
  var parameters: NormalModesParameters = initialParameters
    private set

  var timeSeconds: Double = 0.0
    private set

  fun updateParameters(next: NormalModesParameters) {
    parameters = next
  }

  fun advanceBy(dtSeconds: Double) {
    if (!dtSeconds.isFinite() || dtSeconds <= 0.0) return
    timeSeconds += dtSeconds
  }

  fun resetTime() {
    timeSeconds = 0.0
  }

  fun summarize(tSeconds: Double = timeSeconds): NormalModesSummary {
    val p = parameters
    val rawEnergies = DoubleArray(NormalModesParameters.MODE_COUNT)
    val rawInfos = ArrayList<NormalModeInfo>(NormalModesParameters.MODE_COUNT)

    for (idx in 0 until NormalModesParameters.MODE_COUNT) {
      val order = idx + 1
      val n = p.boundary.harmonicNumber(order)
      val lambda = p.boundary.wavelengthMeters(p.lengthMeters, order)
      val k = p.boundary.wavenumberRadPerM(p.lengthMeters, order)
      val freq = p.waveSpeedMps / lambda
      val omega = 2.0 * PI * freq
      val amp = p.modalAmplitudesMeters[idx]
      // Exact mode energy for sin/cos eigenfunctions on [0, L]: ∫ φ² dx = L / 2 -> E = ¼ μ L ω² c²
      val eTotal = 0.25 * p.linearDensityKgPerM * p.lengthMeters * omega * omega * amp * amp
      val sinTerm = sin(omega * tSeconds)
      val cosTerm = cos(omega * tSeconds)
      val ke = eTotal * sinTerm * sinTerm
      val pe = eTotal * cosTerm * cosTerm
      val nodeCount = when (p.boundary) {
        StandingBoundaryCondition.FIXED_FIXED -> n + 1
        StandingBoundaryCondition.FIXED_FREE -> (n + 1) / 2
        StandingBoundaryCondition.FREE_FREE -> n
      }
      rawEnergies[idx] = eTotal
      rawInfos.add(
        NormalModeInfo(
          orderIndex = order,
          harmonicNumber = n,
          wavelengthMeters = lambda,
          wavenumberRadPerM = k,
          frequencyHz = freq,
          angularFreqRadPerS = omega,
          amplitudeMeters = amp,
          nodeCount = nodeCount,
          totalEnergyJoules = eTotal,
          kineticEnergyJoules = ke,
          potentialEnergyJoules = pe,
          energyFraction = 0.0,
        ),
      )
    }

    val totalE = rawEnergies.sum()
    val totalK = rawInfos.sumOf { it.kineticEnergyJoules }
    val totalU = rawInfos.sumOf { it.potentialEnergyJoules }
    val finalModes = rawInfos.map { info ->
      info.copy(energyFraction = if (totalE > 0.0) info.totalEnergyJoules / totalE else 0.0)
    }
    val dominant = finalModes.maxByOrNull { it.totalEnergyJoules }?.orderIndex ?: 1

    return NormalModesSummary(
      modes = finalModes,
      totalEnergyJoules = totalE,
      totalKineticJoules = totalK,
      totalPotentialJoules = totalU,
      fundamentalFrequencyHz = finalModes.first().frequencyHz,
      dominantModeOrder = dominant,
    )
  }

  /** Instantaneous displacement of a single normal mode `orderIndex ∈ 1..5`. */
  fun modeDisplacementAt(orderIndex: Int, xMeters: Double, tSeconds: Double = timeSeconds): Double {
    val p = parameters
    val amp = p.modalAmplitudesMeters[orderIndex - 1]
    val omega = 2.0 * PI * p.waveSpeedMps / p.boundary.wavelengthMeters(p.lengthMeters, orderIndex)
    return amp * p.boundary.spatialShape(p.lengthMeters, orderIndex, xMeters) * cos(omega * tSeconds)
  }

  /** Instantaneous linear superposition `y(x, t) = Σ y_m(x, t)`. */
  fun totalDisplacementAt(xMeters: Double, tSeconds: Double = timeSeconds): Double {
    var sum = 0.0
    for (order in 1..NormalModesParameters.MODE_COUNT) {
      sum += modeDisplacementAt(order, xMeters, tSeconds)
    }
    return sum
  }
}
