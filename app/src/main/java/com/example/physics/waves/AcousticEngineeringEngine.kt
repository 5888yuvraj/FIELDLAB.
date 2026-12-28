package com.example.physics.waves

import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sqrt

/** Common architectural barrier materials for W62 (`W85`: Noise & Sound Insulation). */
enum class BarrierMaterial(
  val label: String,
  val surfaceDensityKgM2: Double,
  val defaultLeakageTlDb: Double = 0.0,
) {
  DRYWALL("Drywall (13 mm)", 10.0),
  SINGLE_GLASS("Glass (6 mm)", 15.0),
  DOUBLE_GLAZED("Double Glass", 30.0),
  BRICK("Brick Wall (110 mm)", 200.0),
  CONCRETE("Concrete (150 mm)", 360.0),
}

/** Parameters for Mass-Law and composite-wall transmission loss (`W85`). */
data class SoundInsulationParameters(
  val material: BarrierMaterial = BarrierMaterial.BRICK,
  val frequencyHz: Double = 500.0,
  /** Fraction of wall area occupied by a weaker opening/gap (0..0.30). */
  val openingAreaFraction: Double = 0.02,
  /** Transmission loss of the opening/weak link in dB (0 = open air gap, 20 = door/window). */
  val openingTlDb: Double = 5.0,
  val outsideLevelDb: Double = 85.0,
) {
  init {
    require(frequencyHz.isFinite() && frequencyHz in 63.0..8000.0) { "f out of range" }
    require(openingAreaFraction.isFinite() && openingAreaFraction in 0.0..0.40) { "fraction out of range" }
    require(openingTlDb.isFinite() && openingTlDb in 0.0..50.0) { "opening TL out of range" }
    require(outsideLevelDb.isFinite() && outsideLevelDb in 20.0..140.0) { "outside dB out of range" }
  }
}

data class SoundInsulationAnalysis(
  val wallMassLawTlDb: Double,
  val compositeTlDb: Double,
  val weakLinkPenaltyDb: Double,
  val insideLevelDb: Double,
  val transmissionFraction: Double,
  val perceivedLoudnessReductionRatio: Double,
)

/** Room mode classification for W63 (`W86`: Architectural Acoustics). */
enum class RoomModeKind(val label: String) {
  AXIAL("Axial"),
  TANGENTIAL("Tangential"),
  OBLIQUE("Oblique"),
}

data class RoomEigenMode(
  val nx: Int,
  val ny: Int,
  val nz: Int,
  val frequencyHz: Double,
  val kind: RoomModeKind,
)

/** Named room presets for W63 (`W86`: Architectural Acoustics). */
enum class ArchitecturalRoomPreset(
  val label: String,
  val lengthM: Double,
  val widthM: Double,
  val heightM: Double,
  val rt60Seconds: Double,
) {
  CUBE_POOR("Cube 4×4×4 m (Bad)", 4.0, 4.0, 4.0, 0.70),
  GOLDEN_STUDIO("Studio 6.4×4.8×3.2 m", 6.4, 4.8, 3.2, 0.35),
  CLASSROOM("Classroom 10×7×3.5 m", 10.0, 7.0, 3.5, 0.65),
  RECITAL_HALL("Recital 22×14×9 m", 22.0, 14.0, 9.0, 1.35),
  CONCERT_HALL("Hall 42×22×17 m", 42.0, 22.0, 17.0, 2.00),
}

data class ArchitecturalAcousticsParameters(
  val lengthM: Double = 6.4,
  val widthM: Double = 4.8,
  val heightM: Double = 3.2,
  val rt60Seconds: Double = 0.45,
  val sourceDirectivityQ: Double = 2.0,
  val listenerDistanceM: Double = 3.0,
  val soundSpeedMps: Double = 343.0,
) {
  init {
    require(lengthM.isFinite() && lengthM >= 2.0) { "L >= 2" }
    require(widthM.isFinite() && widthM >= 2.0) { "W >= 2" }
    require(heightM.isFinite() && heightM >= 2.0) { "H >= 2" }
    require(rt60Seconds.isFinite() && rt60Seconds > 0.05) { "RT60 > 0.05" }
  }
}

data class ArchitecturalAcousticsAnalysis(
  val volumeM3: Double,
  /** Schroeder crossover frequency `f_S = 2000 √(RT60 / V)` separating modal vs. diffuse fields. */
  val schroederFrequencyHz: Double,
  /** Critical distance `d_c = 0.057 √(Q V / RT60)` where direct equals reverberant energy. */
  val criticalDistanceM: Double,
  val directMinusReverbDb: Double,
  val inDirectField: Boolean,
  val lowestModes: List<RoomEigenMode>,
  val degeneratePairsCount: Int,
)

/**
 * Pure Kotlin/JVM physics engine shared by W62 (`W85`: Noise & Sound Insulation)
 * and W63 (`W86`: Architectural Acoustics).
 */
class AcousticEngineeringEngine {

  /** Standard random-incidence Mass Law: `TL = 20 log₁₀(m·f) − 47` dB (SI: kg/m², Hz). */
  fun massLawTlDb(surfaceDensityKgM2: Double, frequencyHz: Double): Double {
    return (20.0 * log10((surfaceDensityKgM2 * frequencyHz).coerceAtLeast(1.0)) - 47.0).coerceAtLeast(0.0)
  }

  fun analyzeInsulation(params: SoundInsulationParameters): SoundInsulationAnalysis {
    val wallTl = massLawTlDb(params.material.surfaceDensityKgM2, params.frequencyHz)
    val fGap = params.openingAreaFraction.coerceIn(0.0, 0.40)
    val fWall = 1.0 - fGap
    val tauWall = 10.0.pow(-wallTl / 10.0)
    val tauGap = 10.0.pow(-params.openingTlDb / 10.0)
    val tauEff = (fWall * tauWall + fGap * tauGap).coerceIn(1e-9, 1.0)
    val compTl = (-10.0 * log10(tauEff)).coerceAtLeast(0.0)
    val penalty = (wallTl - compTl).coerceAtLeast(0.0)
    val insideDb = (params.outsideLevelDb - compTl).coerceAtLeast(0.0)
    // Approximate perceived loudness drop factor: −10 dB ≈ 0.5× loudness.
    val loudnessFactor = 2.0.pow(-compTl / 10.0)

    return SoundInsulationAnalysis(
      wallMassLawTlDb = wallTl,
      compositeTlDb = compTl,
      weakLinkPenaltyDb = penalty,
      insideLevelDb = insideDb,
      transmissionFraction = tauEff,
      perceivedLoudnessReductionRatio = loudnessFactor,
    )
  }

  fun analyzeArchitectural(params: ArchitecturalAcousticsParameters, maxOrder: Int = 3): ArchitecturalAcousticsAnalysis {
    val v = params.lengthM * params.widthM * params.heightM
    val fS = 2000.0 * sqrt(params.rt60Seconds / v)
    val dc = 0.057 * sqrt(params.sourceDirectivityQ * v / params.rt60Seconds)
    // Direct vs reverberant energy ratio scales as (d_c / r)^2.
    val r = params.listenerDistanceM.coerceAtLeast(0.2)
    val drDb = 20.0 * log10((dc / r).coerceAtLeast(1e-4))

    val modes = ArrayList<RoomEigenMode>()
    val cHalf = params.soundSpeedMps * 0.5
    for (nx in 0..maxOrder) {
      for (ny in 0..maxOrder) {
        for (nz in 0..maxOrder) {
          if (nx == 0 && ny == 0 && nz == 0) continue
          val f = cHalf * sqrt(
            (nx / params.lengthM).pow(2) +
              (ny / params.widthM).pow(2) +
              (nz / params.heightM).pow(2),
          )
          val nonZero = (if (nx > 0) 1 else 0) + (if (ny > 0) 1 else 0) + (if (nz > 0) 1 else 0)
          val kind = when (nonZero) {
            1 -> RoomModeKind.AXIAL
            2 -> RoomModeKind.TANGENTIAL
            else -> RoomModeKind.OBLIQUE
          }
          modes.add(RoomEigenMode(nx, ny, nz, f, kind))
        }
      }
    }
    modes.sortBy { it.frequencyHz }
    val lowest = modes.take(18)

    var degenerateCount = 0
    for (i in 0 until lowest.size - 1) {
      if (abs(lowest[i + 1].frequencyHz - lowest[i].frequencyHz) < 1.0) {
        degenerateCount++
      }
    }

    return ArchitecturalAcousticsAnalysis(
      volumeM3 = v,
      schroederFrequencyHz = fS,
      criticalDistanceM = dc,
      directMinusReverbDb = drDb,
      inDirectField = r < dc,
      lowestModes = lowest,
      degeneratePairsCount = degenerateCount,
    )
  }
}
