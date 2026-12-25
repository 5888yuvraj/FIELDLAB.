package com.example.physics.acoustics

/**
 * Lifecycle state of an [AcousticProbeRecorder].
 */
enum class AcousticRecorderState {
  STOPPED,
  RECORDING,
  PAUSED,
}

/**
 * Outcome status returned by [AcousticProbeRecorder.record].
 */
enum class AcousticRecordStatus {
  RECORDED,
  IGNORED_NOT_RECORDING,
  IGNORED_NO_ACTIVE_PROBES,
  SKIPPED_MIN_INTERVAL,
  REJECTED_STALE_TIMESTAMP,
  REJECTED_NON_MONOTONIC_TIMESTAMP,
  REJECTED_INVALID_INPUT,
  REJECTED_NON_FINITE_MEASUREMENT,
}

/**
 * Pressure evaluation rule applied at a probe's resolved spatial coordinate.
 *
 * - [INTERIOR_LINEAR]: linear interpolation between bracketing cell centers.
 * - [INTERFACE_DISTANCE_WEIGHTED]: cell-width weighted interpolation across a material interface,
 *   matching Stage 7A `p_face = (dx_R * p_L + dx_L * p_R) / (dx_L + dx_R)`.
 * - [RIGID_ZERO_GRADIENT]: zero-gradient rigid-wall pressure (`p_face = p_0` or `p_{N-1}`).
 * - [OPEN_ZERO_PRESSURE]: ideal pressure-release open end (`p_face = 0`).
 * - [RADIATING_CHARACTERISTIC_FACE]: local first-order characteristic radiating termination
 *   (`p_face(0) = -Z_rad,L * u_0`, `p_face(L) = +Z_rad,R * u_N`).
 */
enum class AcousticBoundaryPressureRule {
  INTERIOR_LINEAR,
  INTERFACE_DISTANCE_WEIGHTED,
  RIGID_ZERO_GRADIENT,
  OPEN_ZERO_PRESSURE,
  RADIATING_CHARACTERISTIC_FACE,
}

/**
 * Immutable result describing the outcome of attempting to record one simulation snapshot.
 */
data class AcousticRecordResult(
  val status: AcousticRecordStatus,
  val recordedProbeCount: Int = 0,
  val message: String? = null,
) {
  val recorded: Boolean
    get() = status == AcousticRecordStatus.RECORDED
}

/**
 * Immutable single-timestamp measurement sample returned by [AcousticProbeTrace.sampleAt].
 */
data class AcousticProbeSample(
  val timeSeconds: Double,
  val pressurePa: Double,
  val velocityMPerS: Double,
  val intensityWPerM2: Double,
)

/**
 * Validated, immutable configuration for a single spatial acoustic probe.
 */
data class AcousticProbeConfig(
  val id: String,
  val label: String,
  val positionMeters: Double,
  val enabled: Boolean = true,
) {
  init {
    require(id.isNotBlank()) { "Probe id must not be blank" }
    require(label.isNotBlank()) { "Probe label must not be blank" }
    require(positionMeters.isFinite()) {
      "Probe '$id' positionMeters must be finite, got $positionMeters"
    }
  }
}

/**
 * Immutable spatial classification of a probe coordinate within a
 * [LayeredRelaxationDuctParameters] computational domain.
 */
data class AcousticProbeLocation(
  val positionMeters: Double,
  val regionIndex: Int,
  val regionLabel: String,
  val isReferenceBuffer: Boolean,
  val isAtMaterialInterface: Boolean,
  val interfaceIndex: Int? = null,
  val isAtLeftDomainBoundary: Boolean = false,
  val isAtRightDomainBoundary: Boolean = false,
  val localCoordinateInRegionMeters: Double = 0.0,
)

/**
 * Precomputed staggered-grid interpolation weights and boundary/interface rules for a probe.
 */
data class ResolvedAcousticProbeGeometry(
  val location: AcousticProbeLocation,
  val pressureLeftCellIndex: Int,
  val pressureRightCellIndex: Int,
  val pressureRightWeight: Double,
  val velocityLeftFaceIndex: Int,
  val velocityRightFaceIndex: Int,
  val velocityRightWeight: Double,
  val pressureBoundaryRule: AcousticBoundaryPressureRule = AcousticBoundaryPressureRule.INTERIOR_LINEAR,
  val pressureLeftDxMeters: Double = 0.0,
  val pressureRightDxMeters: Double = 0.0,
)

/**
 * Immutable, defensively copied time-series trace exported from an [AcousticProbeRecorder].
 */
class AcousticProbeTrace(
  val probe: AcousticProbeConfig,
  val location: AcousticProbeLocation?,
  val capacity: Int,
  val totalRecordedCount: Long,
  val overwrittenCount: Long,
  timesSeconds: DoubleArray,
  pressuresPa: DoubleArray,
  velocitiesMPerS: DoubleArray,
  intensitiesWPerM2: DoubleArray,
) {
  private val timesData: DoubleArray = timesSeconds.copyOf()
  private val pressuresData: DoubleArray = pressuresPa.copyOf()
  private val velocitiesData: DoubleArray = velocitiesMPerS.copyOf()
  private val intensitiesData: DoubleArray = intensitiesWPerM2.copyOf()

  init {
    require(capacity >= 1) { "capacity must be >= 1, got $capacity" }
    require(totalRecordedCount >= 0L) {
      "totalRecordedCount must be >= 0, got $totalRecordedCount"
    }
    require(overwrittenCount >= 0L) { "overwrittenCount must be >= 0, got $overwrittenCount" }
    val size = timesData.size
    require(pressuresData.size == size) {
      "pressuresPa size (${pressuresData.size}) must match timesSeconds size ($size)"
    }
    require(velocitiesData.size == size) {
      "velocitiesMPerS size (${velocitiesData.size}) must match timesSeconds size ($size)"
    }
    require(intensitiesData.size == size) {
      "intensitiesWPerM2 size (${intensitiesData.size}) must match timesSeconds size ($size)"
    }
    require(size <= capacity) { "sample count ($size) must not exceed capacity ($capacity)" }
  }

  val sampleCount: Int get() = timesData.size
  val isEmpty: Boolean get() = timesData.isEmpty()

  fun timeAt(index: Int): Double {
    checkIndex(index)
    return timesData[index]
  }

  fun pressureAt(index: Int): Double {
    checkIndex(index)
    return pressuresData[index]
  }

  fun velocityAt(index: Int): Double {
    checkIndex(index)
    return velocitiesData[index]
  }

  fun intensityAt(index: Int): Double {
    checkIndex(index)
    return intensitiesData[index]
  }

  fun sampleAt(index: Int): AcousticProbeSample {
    checkIndex(index)
    return AcousticProbeSample(
      timeSeconds = timesData[index],
      pressurePa = pressuresData[index],
      velocityMPerS = velocitiesData[index],
      intensityWPerM2 = intensitiesData[index],
    )
  }

  fun timesCopy(): DoubleArray = timesData.copyOf()
  fun pressuresCopy(): DoubleArray = pressuresData.copyOf()
  fun velocitiesCopy(): DoubleArray = velocitiesData.copyOf()
  fun intensitiesCopy(): DoubleArray = intensitiesData.copyOf()

  private fun checkIndex(index: Int) {
    require(index in 0 until sampleCount) { "index $index out of bounds for $sampleCount" }
  }

  override fun equals(other: Any?): Boolean {
    if (this === other) return true
    if (other !is AcousticProbeTrace) return false
    return probe == other.probe &&
      location == other.location &&
      capacity == other.capacity &&
      totalRecordedCount == other.totalRecordedCount &&
      overwrittenCount == other.overwrittenCount &&
      timesData.contentEquals(other.timesData) &&
      pressuresData.contentEquals(other.pressuresData) &&
      velocitiesData.contentEquals(other.velocitiesData) &&
      intensitiesData.contentEquals(other.intensitiesData)
  }

  override fun hashCode(): Int {
    var result = probe.hashCode()
    result = 31 * result + (location?.hashCode() ?: 0)
    result = 31 * result + capacity
    result = 31 * result + totalRecordedCount.hashCode()
    result = 31 * result + overwrittenCount.hashCode()
    result = 31 * result + timesData.contentHashCode()
    result = 31 * result + pressuresData.contentHashCode()
    result = 31 * result + velocitiesData.contentHashCode()
    result = 31 * result + intensitiesData.contentHashCode()
    return result
  }

  override fun toString(): String =
    "AcousticProbeTrace(probe=${probe.id}, sampleCount=$sampleCount, capacity=$capacity, " +
      "totalRecordedCount=$totalRecordedCount, overwrittenCount=$overwrittenCount)"
}

/**
 * Time-domain statistical summary computed from an [AcousticProbeTrace].
 */
data class AcousticProbeStatistics(
  val sampleCount: Int,
  val firstTimeSeconds: Double,
  val lastTimeSeconds: Double,
  val durationSeconds: Double,
  val minPressurePa: Double,
  val maxPressurePa: Double,
  val peakAbsPressurePa: Double,
  val meanPressurePa: Double,
  val rmsPressurePa: Double,
  val minVelocityMPerS: Double,
  val maxVelocityMPerS: Double,
  val peakAbsVelocityMPerS: Double,
  val meanIntensityWPerM2: Double,
  val peakPositiveIntensityWPerM2: Double,
  val peakNegativeIntensityWPerM2: Double,
)

/**
 * Sealed result returned by [AcousticProbeAnalysis.analyze].
 */
sealed interface AcousticProbeAnalysisResult {
  data object Empty : AcousticProbeAnalysisResult
  data class Computed(val statistics: AcousticProbeStatistics) : AcousticProbeAnalysisResult
}
