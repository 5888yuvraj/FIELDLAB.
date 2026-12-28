package com.example.physics.waves

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Shared boundary conditions for 1D standing waves, normal modes, and harmonic series
 * (W37 / W56, W38 / W57, W39 / W58).
 *
 * Conventions on `x ∈ [0, L]`:
 * - [FIXED_FIXED]: `y(0) = y(L) = 0`, all positive integers `n = 1, 2, 3, ...`, `λ_n = 2L / n`.
 * - [FIXED_FREE]: `y(0) = 0, ∂y/∂x(L) = 0`, odd harmonics `n = 2m − 1`, `λ_m = 4L / n`.
 * - [FREE_FREE]: `∂y/∂x(0) = ∂y/∂x(L) = 0`, all positive integers `n = 1, 2, 3, ...`, `λ_n = 2L / n`.
 */
enum class StandingBoundaryCondition(
  val label: String,
  val shortLabel: String,
  val supportsEvenHarmonics: Boolean,
) {
  FIXED_FIXED("Fixed–Fixed", "Fix–Fix", supportsEvenHarmonics = true),
  FIXED_FREE("Fixed–Free", "Fix–Free", supportsEvenHarmonics = false),
  FREE_FREE("Free–Free", "Free–Free", supportsEvenHarmonics = true);

  /** Converts 1-based mode order index `m` to the physical harmonic integer `n`. */
  fun harmonicNumber(orderIndex: Int): Int {
    require(orderIndex >= 1) { "orderIndex must be >= 1, got $orderIndex" }
    return if (this == FIXED_FREE) 2 * orderIndex - 1 else orderIndex
  }

  /** Exact wavelength `λ_m` (meters) for 1-based mode order index `m`. */
  fun wavelengthMeters(lengthMeters: Double, orderIndex: Int): Double {
    require(lengthMeters.isFinite() && lengthMeters > 0.0) {
      "lengthMeters must be finite and > 0, got $lengthMeters"
    }
    val n = harmonicNumber(orderIndex)
    return if (this == FIXED_FREE) 4.0 * lengthMeters / n else 2.0 * lengthMeters / n
  }

  /** Exact angular wavenumber `k_m = 2π / λ_m` (rad/m). */
  fun wavenumberRadPerM(lengthMeters: Double, orderIndex: Int): Double =
    2.0 * PI / wavelengthMeters(lengthMeters, orderIndex)

  /** Unit-amplitude spatial eigenfunction `φ_m(x)` evaluated at `xMeters ∈ [0, L]`. */
  fun spatialShape(lengthMeters: Double, orderIndex: Int, xMeters: Double): Double {
    val k = wavenumberRadPerM(lengthMeters, orderIndex)
    return when (this) {
      FIXED_FIXED, FIXED_FREE -> sin(k * xMeters)
      FREE_FREE -> cos(k * xMeters)
    }
  }
}

/** Validated parameters for W37 — Nodes and Antinodes (Curriculum W56). */
data class NodesAntinodesParameters(
  val boundary: StandingBoundaryCondition = StandingBoundaryCondition.FIXED_FIXED,
  val lengthMeters: Double = DEFAULT_LENGTH_M,
  val waveSpeedMps: Double = DEFAULT_WAVE_SPEED_MPS,
  /** 1-based mode order index (`m = 1..6`). */
  val orderIndex: Int = DEFAULT_ORDER_INDEX,
  val amplitudeMeters: Double = DEFAULT_AMPLITUDE_M,
  /** Normalized probe position `x / L ∈ [0, 1]`. */
  val probeFraction: Double = DEFAULT_PROBE_FRACTION,
) {
  init {
    require(lengthMeters.isFinite() && lengthMeters > 0.0) { "lengthMeters must be > 0" }
    require(waveSpeedMps.isFinite() && waveSpeedMps > 0.0) { "waveSpeedMps must be > 0" }
    require(orderIndex in 1..MAX_ORDER_INDEX) { "orderIndex must be in 1..$MAX_ORDER_INDEX" }
    require(amplitudeMeters.isFinite() && amplitudeMeters >= 0.0) { "amplitudeMeters must be >= 0" }
    require(probeFraction.isFinite() && probeFraction in 0.0..1.0) { "probeFraction must be in 0..1" }
  }

  companion object {
    const val DEFAULT_LENGTH_M = 2.0
    const val DEFAULT_WAVE_SPEED_MPS = 4.0
    const val DEFAULT_ORDER_INDEX = 3
    const val DEFAULT_AMPLITUDE_M = 0.8
    const val DEFAULT_PROBE_FRACTION = 0.25
    const val MAX_ORDER_INDEX = 6
  }
}

/** Snapshot of probe measurements along the standing wave at time `t`. */
data class StandingWaveProbeReadout(
  val xMeters: Double,
  val envelopeAmplitudeMeters: Double,
  val displacementMeters: Double,
  val velocityMps: Double,
  val nearestNodeDistanceMeters: Double,
  val nearestAntinodeDistanceMeters: Double,
  val isAtNode: Boolean,
  val isAtAntinode: Boolean,
  /** Relative phase of the local standing-wave lobe (`0°` or `180°` vs. first positive lobe). */
  val lobePhaseDeg: Double,
)

/** Summary geometry of nodes and antinodes for the active standing-wave mode. */
data class NodesAntinodesAnalysis(
  val harmonicNumber: Int,
  val wavelengthMeters: Double,
  val frequencyHz: Double,
  val angularFreqRadPerS: Double,
  val nodePositionsMeters: List<Double>,
  val antinodePositionsMeters: List<Double>,
  val nodeToNodeSpacingMeters: Double,
  val nodeToAntinodeSpacingMeters: Double,
)

/**
 * Pure Kotlin/JVM physics engine for W37 — Nodes and Antinodes (Curriculum W56).
 */
class NodesAntinodesEngine(
  initialParameters: NodesAntinodesParameters = NodesAntinodesParameters(),
) {
  var parameters: NodesAntinodesParameters = initialParameters
    private set

  var timeSeconds: Double = 0.0
    private set

  fun updateParameters(next: NodesAntinodesParameters) {
    parameters = next
  }

  fun advanceBy(dtSeconds: Double) {
    if (!dtSeconds.isFinite() || dtSeconds <= 0.0) return
    timeSeconds += dtSeconds
  }

  fun resetTime() {
    timeSeconds = 0.0
  }

  fun analyze(): NodesAntinodesAnalysis {
    val p = parameters
    val n = p.boundary.harmonicNumber(p.orderIndex)
    val lambda = p.boundary.wavelengthMeters(p.lengthMeters, p.orderIndex)
    val freq = p.waveSpeedMps / lambda
    val omega = 2.0 * PI * freq

    val nodes = when (p.boundary) {
      StandingBoundaryCondition.FIXED_FIXED ->
        (0..n).map { j -> j * p.lengthMeters / n }
      StandingBoundaryCondition.FIXED_FREE ->
        (0..(n - 1) / 2).map { j -> (2 * j) * p.lengthMeters / n }
      StandingBoundaryCondition.FREE_FREE ->
        (0 until n).map { j -> (2 * j + 1) * p.lengthMeters / (2.0 * n) }
    }

    val antinodes = when (p.boundary) {
      StandingBoundaryCondition.FIXED_FIXED ->
        (0 until n).map { j -> (2 * j + 1) * p.lengthMeters / (2.0 * n) }
      StandingBoundaryCondition.FIXED_FREE ->
        (0..(n - 1) / 2).map { j -> (2 * j + 1) * p.lengthMeters / n }
      StandingBoundaryCondition.FREE_FREE ->
        (0..n).map { j -> j * p.lengthMeters / n }
    }

    return NodesAntinodesAnalysis(
      harmonicNumber = n,
      wavelengthMeters = lambda,
      frequencyHz = freq,
      angularFreqRadPerS = omega,
      nodePositionsMeters = nodes,
      antinodePositionsMeters = antinodes,
      nodeToNodeSpacingMeters = lambda / 2.0,
      nodeToAntinodeSpacingMeters = lambda / 4.0,
    )
  }

  fun displacementAt(xMeters: Double, tSeconds: Double = timeSeconds): Double {
    val p = parameters
    val omega = 2.0 * PI * p.waveSpeedMps / p.boundary.wavelengthMeters(p.lengthMeters, p.orderIndex)
    return p.amplitudeMeters * p.boundary.spatialShape(p.lengthMeters, p.orderIndex, xMeters) * cos(omega * tSeconds)
  }

  fun envelopeAt(xMeters: Double): Double {
    val p = parameters
    return p.amplitudeMeters * abs(p.boundary.spatialShape(p.lengthMeters, p.orderIndex, xMeters))
  }

  fun evaluateProbe(tSeconds: Double = timeSeconds): StandingWaveProbeReadout {
    val p = parameters
    val info = analyze()
    val x = p.probeFraction * p.lengthMeters
    val shape = p.boundary.spatialShape(p.lengthMeters, p.orderIndex, x)
    val y = p.amplitudeMeters * shape * cos(info.angularFreqRadPerS * tSeconds)
    val v = -p.amplitudeMeters * info.angularFreqRadPerS * shape * sin(info.angularFreqRadPerS * tSeconds)
    val env = p.amplitudeMeters * abs(shape)

    val nearestNode = info.nodePositionsMeters.minOf { abs(x - it) }
    val nearestAnti = info.antinodePositionsMeters.minOf { abs(x - it) }
    val tol = p.lengthMeters * 0.025
    val lobePhase = if (shape < -1e-9) 180.0 else 0.0

    return StandingWaveProbeReadout(
      xMeters = x,
      envelopeAmplitudeMeters = env,
      displacementMeters = y,
      velocityMps = v,
      nearestNodeDistanceMeters = nearestNode,
      nearestAntinodeDistanceMeters = nearestAnti,
      isAtNode = nearestNode <= tol,
      isAtAntinode = nearestAnti <= tol,
      lobePhaseDeg = lobePhase,
    )
  }
}
