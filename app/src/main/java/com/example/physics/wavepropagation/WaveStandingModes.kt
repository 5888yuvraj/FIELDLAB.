package com.example.physics.wavepropagation

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** Classification distinguishing oscillatory standing modes from rigid-body translation. */
enum class WaveModeClassification(val label: String) {
  OSCILLATORY_HARMONIC("Oscillatory Harmonic"),
  RIGID_TRANSLATION("Rigid Translation"),
}

/** Spatial location of a permanent node or antinode derived from the sampled discrete mode shape. */
data class WaveFeaturePoint(
  val positionMeters: Double,
  val nearestGridIndex: Int,
  val isExactGridPoint: Boolean,
)

/**
 * Analytical and discrete metadata for a single boundary-aware normal mode of the 1D string,
 * reusing Stage 6N's exact [WaveStringParameters] formulas without modification.
 */
data class WaveStandingModeSpec(
  val modeNumber: Int,
  val boundaryConditions: WaveBoundaryConditions,
  val classification: WaveModeClassification,
  val discreteWaveNumberRadPerNode: Double,
  val discreteAngularFrequencyRadS: Double,
  val discreteFrequencyHz: Double,
  val continuousFrequencyHz: Double,
  val periodSeconds: Double,
  val relativeFrequencyDeviation: Double,
  val effectiveMassKg: Double,
  val maxAbsRawShape: Double,
  val nodes: List<WaveFeaturePoint>,
  val antinodes: List<WaveFeaturePoint>,
)

/**
 * Per-mode result of mass-weighted discrete modal decomposition for an arbitrary string state.
 */
data class WaveModeDecompositionEntry(
  val modeNumber: Int,
  val classification: WaveModeClassification,
  val discreteAngularFrequencyRadS: Double,
  val discreteFrequencyHz: Double,
  val continuousFrequencyHz: Double,
  val relativeFrequencyDeviation: Double,
  val effectiveMassKg: Double,
  val displacementCoefficient: Double,
  val velocityCoefficient: Double,
  val normalizedDisplacementAmplitude: Double,
  val modalEnergyJoules: Double,
  val energyPercent: Double,
) {
  /**
   * Evaluates the exact analytical modal coordinate `q_p(t)`:
   * - Oscillatory mode (`ω_p > 0`): `q_p(0) cos(ω_p t) + (q̇_p(0) / ω_p) sin(ω_p t)`
   * - Rigid translation (`ω_0 = 0`): `q_0(0) + q̇_0(0) t` (no division by zero).
   */
  fun evaluateCoordinateAt(timeSeconds: Double): Double {
    require(timeSeconds.isFinite() && timeSeconds >= 0.0) {
      "timeSeconds must be finite and >= 0, got $timeSeconds"
    }
    return if (classification == WaveModeClassification.RIGID_TRANSLATION || discreteAngularFrequencyRadS == 0.0) {
      displacementCoefficient + velocityCoefficient * timeSeconds
    } else {
      val omega = discreteAngularFrequencyRadS
      displacementCoefficient * cos(omega * timeSeconds) +
        (velocityCoefficient / omega) * sin(omega * timeSeconds)
    }
  }
}

/**
 * Complete result of decomposing an arbitrary string displacement/velocity state across every
 * independent normal mode of [parameters].
 */
data class WaveModalAnalysisResult(
  val boundaryConditions: WaveBoundaryConditions,
  val gridPointCount: Int,
  val modeCount: Int,
  val totalEnergyJoules: Double,
  val modalEnergySumJoules: Double,
  val relativeEnergyResidual: Double,
  val entries: List<WaveModeDecompositionEntry>,
  val dominantModeNumber: Int,
  val capturedTimeSeconds: Double,
) {
  /** Returns the decomposition entry for [modeNumber], or `null` if outside range. */
  fun entryForMode(modeNumber: Int): WaveModeDecompositionEntry? =
    entries.firstOrNull { it.modeNumber == modeNumber }
}

/**
 * Pure Kotlin standing-wave catalog, pure-mode state builder, and O(N)-memory mass-weighted
 * modal analyzer built strictly on top of Stage 6N's boundary-aware mode definitions.
 *
 * Zero Android, AndroidX, or Compose dependencies.
 */
object WaveStandingModes {

  /** Number of independent physical normal modes for [parameters] under its boundary conditions. */
  fun modeCount(parameters: WaveStringParameters): Int {
    val range = parameters.validModeRange()
    return range.last - range.first + 1
  }

  /**
   * Ideal continuous-string reference frequency `f_p^continuous` (Hz):
   * - Fixed–Fixed & Free–Free (`p ≥ 1`): `p c / (2L)`
   * - Free–Free (`p = 0`): `0.0` (rigid translation)
   * - Fixed–Free & Free–Fixed: `(p − ½) c / (2L)`
   */
  fun continuousFrequencyHz(
    parameters: WaveStringParameters,
    modeNumber: Int,
  ): Double {
    val range = parameters.validModeRange()
    require(modeNumber in range) {
      "modeNumber must be in $range for ${parameters.boundaryConditions.label}, got $modeNumber"
    }
    val bc = parameters.boundaryConditions
    if (bc.left == WaveEndCondition.FREE && bc.right == WaveEndCondition.FREE && modeNumber == 0) {
      return 0.0
    }
    val effectiveHarmonic = if (bc.left == bc.right) {
      modeNumber.toDouble()
    } else {
      modeNumber - 0.5
    }
    return (effectiveHarmonic * parameters.waveSpeed) / (2.0 * parameters.lengthMeters)
  }

  /** Discrete mass weight `w_i`: `0` fixed end, `0.5` free end, `1.0` interior node. */
  fun massWeightAt(
    parameters: WaveStringParameters,
    index: Int,
  ): Double {
    val last = parameters.segmentCount
    return when (index) {
      0 -> if (parameters.boundaryConditions.left == WaveEndCondition.FREE) 0.5 else 0.0
      last -> if (parameters.boundaryConditions.right == WaveEndCondition.FREE) 0.5 else 0.0
      else -> 1.0
    }
  }

  /** Evaluates the raw (unnormalized) discrete mode shape `φ_i^(p)` for mode [modeNumber]. */
  fun modeShapeCopy(
    parameters: WaveStringParameters,
    modeNumber: Int,
  ): DoubleArray {
    val range = parameters.validModeRange()
    require(modeNumber in range) {
      "modeNumber must be in $range for ${parameters.boundaryConditions.label}, got $modeNumber"
    }
    val n = parameters.gridPointCount
    val shape = DoubleArray(n)
    fillModeShape(parameters, modeNumber, shape)
    return shape
  }

  /**
   * Evaluates the discrete mode shape normalized so `max_i |φ̂_i^(p)| = 1.0`.
   */
  fun normalizedModeShapeCopy(
    parameters: WaveStringParameters,
    modeNumber: Int,
  ): DoubleArray {
    val shape = modeShapeCopy(parameters, modeNumber)
    var maxAbs = 0.0
    for (i in shape.indices) {
      val v = abs(shape[i])
      if (v > maxAbs) maxAbs = v
    }
    if (maxAbs > 0.0) {
      val inv = 1.0 / maxAbs
      for (i in shape.indices) shape[i] *= inv
    }
    return shape
  }

  /**
   * Computes the mass-weighted discrete inner product:
   * `<a, b>_M = μ · Δx · Σ w_i · a_i · b_i`.
   */
  fun massWeightedInnerProduct(
    parameters: WaveStringParameters,
    a: DoubleArray,
    b: DoubleArray,
  ): Double {
    val n = parameters.gridPointCount
    require(a.size == n && b.size == n) {
      "Arrays must match gridPointCount ($n), got ${a.size} and ${b.size}"
    }
    val bc = parameters.boundaryConditions
    val last = n - 1
    var sum = 0.0
    val wLeft = bc.leftKineticWeight
    if (wLeft > 0.0) sum += wLeft * a[0] * b[0]
    for (i in 1 until last) {
      sum += a[i] * b[i]
    }
    val wRight = bc.rightKineticWeight
    if (wRight > 0.0) sum += wRight * a[last] * b[last]
    val result = parameters.linearDensityKgPerM * parameters.dx * sum
    require(result.isFinite()) { "Non-finite mass-weighted inner product: $result" }
    return result
  }

  /** Computes effective modal mass `M_p = <φ_p, φ_p>_M` (kg) using O(1) extra memory. */
  fun modalEffectiveMass(
    parameters: WaveStringParameters,
    modeNumber: Int,
  ): Double {
    val range = parameters.validModeRange()
    require(modeNumber in range) {
      "modeNumber must be in $range for ${parameters.boundaryConditions.label}, got $modeNumber"
    }
    val n = parameters.gridPointCount
    val last = n - 1
    val bc = parameters.boundaryConditions
    val qp = parameters.discreteModeWaveNumber(modeNumber)
    val leftFixed = bc.left == WaveEndCondition.FIXED

    var sumSq = 0.0
    if (bc.leftKineticWeight > 0.0) {
      val s0 = if (leftFixed) 0.0 else 1.0
      sumSq += bc.leftKineticWeight * s0 * s0
    }
    for (i in 1 until last) {
      val phi = if (leftFixed) sin(qp * i) else cos(qp * i)
      sumSq += phi * phi
    }
    if (bc.rightKineticWeight > 0.0) {
      val sLast = if (leftFixed) sin(qp * last) else cos(qp * last)
      sumSq += bc.rightKineticWeight * sLast * sLast
    }
    return parameters.linearDensityKgPerM * parameters.dx * sumSq
  }

  /** Builds complete metadata, frequencies, dispersion, nodes, and antinodes for [modeNumber]. */
  fun describeMode(
    parameters: WaveStringParameters,
    modeNumber: Int,
  ): WaveStandingModeSpec {
    val range = parameters.validModeRange()
    require(modeNumber in range) {
      "modeNumber must be in $range for ${parameters.boundaryConditions.label}, got $modeNumber"
    }
    val bc = parameters.boundaryConditions
    val isZeroMode = bc.left == WaveEndCondition.FREE && bc.right == WaveEndCondition.FREE && modeNumber == 0
    val qp = parameters.discreteModeWaveNumber(modeNumber)
    val omega = parameters.discreteModeAngularFrequency(modeNumber)
    val freqHz = omega / (2.0 * PI)
    val contFreqHz = continuousFrequencyHz(parameters, modeNumber)
    val period = if (omega > 0.0) (2.0 * PI) / omega else Double.POSITIVE_INFINITY
    val relDev = if (contFreqHz > 0.0) (freqHz - contFreqHz) / contFreqHz else 0.0

    val shape = DoubleArray(parameters.gridPointCount)
    fillModeShape(parameters, modeNumber, shape)

    var maxAbs = 0.0
    for (i in shape.indices) {
      val v = abs(shape[i])
      if (v > maxAbs) maxAbs = v
    }

    val effMass = modalEffectiveMass(parameters, modeNumber)
    val nodes = if (isZeroMode) emptyList() else findNodesFromShape(parameters, shape, maxAbs)
    val antinodes = if (isZeroMode) emptyList() else findAntinodesFromShape(parameters, shape, maxAbs)

    return WaveStandingModeSpec(
      modeNumber = modeNumber,
      boundaryConditions = bc,
      classification = if (isZeroMode) WaveModeClassification.RIGID_TRANSLATION else WaveModeClassification.OSCILLATORY_HARMONIC,
      discreteWaveNumberRadPerNode = qp,
      discreteAngularFrequencyRadS = omega,
      discreteFrequencyHz = freqHz,
      continuousFrequencyHz = contFreqHz,
      periodSeconds = period,
      relativeFrequencyDeviation = relDev,
      effectiveMassKg = effMass,
      maxAbsRawShape = maxAbs,
      nodes = nodes,
      antinodes = antinodes,
    )
  }

  /**
   * Builds a pure-mode [WaveInitialState] from the normalized discrete eigenvector (`max|φ̂| = 1`):
   * `u_i(0) = displacementAmplitudeMeters · φ̂_i^(p)`,
   * `v_i(0) = initialModalVelocityMetersPerSec · φ̂_i^(p)`.
   */
  fun buildPureModeInitialState(
    parameters: WaveStringParameters,
    modeNumber: Int,
    displacementAmplitudeMeters: Double,
    initialModalVelocityMetersPerSec: Double = 0.0,
  ): WaveInitialState {
    val range = parameters.validModeRange()
    require(modeNumber in range) {
      "modeNumber must be in $range for ${parameters.boundaryConditions.label}, got $modeNumber"
    }
    require(displacementAmplitudeMeters.isFinite()) {
      "displacementAmplitudeMeters must be finite (m), got $displacementAmplitudeMeters"
    }
    require(initialModalVelocityMetersPerSec.isFinite()) {
      "initialModalVelocityMetersPerSec must be finite (m/s), got $initialModalVelocityMetersPerSec"
    }

    val n = parameters.gridPointCount
    val u = DoubleArray(n)
    val v = DoubleArray(n)
    fillModeShape(parameters, modeNumber, u)

    var maxAbs = 0.0
    for (i in 0 until n) {
      val a = abs(u[i])
      if (a > maxAbs) maxAbs = a
    }
    require(maxAbs > 0.0 && maxAbs.isFinite()) {
      "Mode $modeNumber produced degenerate shape (maxAbs=$maxAbs)"
    }
    val invMax = 1.0 / maxAbs
    for (i in 0 until n) {
      val phiNorm = u[i] * invMax
      u[i] = displacementAmplitudeMeters * phiNorm
      v[i] = initialModalVelocityMetersPerSec * phiNorm
    }
    if (parameters.boundaryConditions.left == WaveEndCondition.FIXED) {
      u[0] = 0.0
      v[0] = 0.0
    }
    if (parameters.boundaryConditions.right == WaveEndCondition.FIXED) {
      u[n - 1] = 0.0
      v[n - 1] = 0.0
    }

    val energy = computeWaveEnergy(
      linearDensityKgPerM = parameters.linearDensityKgPerM,
      tensionNewtons = parameters.tensionNewtons,
      dx = parameters.dx,
      displacement = u,
      velocity = v,
      boundaryConditions = parameters.boundaryConditions,
    )
    require(energy.isFinite()) {
      "Non-finite mechanical energy for pure mode $modeNumber: $energy"
    }
    return WaveInitialState(u, v, parameters.boundaryConditions)
  }

  /**
   * Decomposes arbitrary displacement [displacement] and velocity [velocity] fields across every
   * independent discrete normal mode using **strictly O(N) memory** (never allocates an `N × N`
   * eigenvector matrix).
   *
   * Uses a two-variable angle recurrence with periodic exact refresh every 64 nodes to keep
   * floating-point precision near machine epsilon even at `N = 4096`.
   */
  fun analyzeState(
    parameters: WaveStringParameters,
    displacement: DoubleArray,
    velocity: DoubleArray,
    capturedTimeSeconds: Double = 0.0,
  ): WaveModalAnalysisResult {
    val n = parameters.gridPointCount
    require(displacement.size == n) {
      "displacement length (${displacement.size}) must match gridPointCount ($n)"
    }
    require(velocity.size == n) {
      "velocity length (${velocity.size}) must match gridPointCount ($n)"
    }
    require(capturedTimeSeconds.isFinite() && capturedTimeSeconds >= 0.0) {
      "capturedTimeSeconds must be finite and >= 0, got $capturedTimeSeconds"
    }
    val bc = parameters.boundaryConditions
    val last = n - 1
    for (i in 0 until n) {
      require(displacement[i].isFinite()) {
        "displacement at index $i must be finite, got ${displacement[i]}"
      }
      require(velocity[i].isFinite()) {
        "velocity at index $i must be finite, got ${velocity[i]}"
      }
    }

    // Independent total discrete mechanical energy from Stage 6N.
    val totalEnergy = computeWaveEnergy(
      linearDensityKgPerM = parameters.linearDensityKgPerM,
      tensionNewtons = parameters.tensionNewtons,
      dx = parameters.dx,
      displacement = displacement,
      velocity = velocity,
      boundaryConditions = bc,
    )
    require(totalEnergy.isFinite()) {
      "Total mechanical energy is non-finite: $totalEnergy"
    }
    val totalE = totalEnergy.totalEnergy
    val muDx = parameters.linearDensityKgPerM * parameters.dx
    val wLeft = bc.leftKineticWeight
    val wRight = bc.rightKineticWeight
    val leftFixed = bc.left == WaveEndCondition.FIXED
    val range = parameters.validModeRange()
    val count = range.last - range.first + 1
    val entries = ArrayList<WaveModeDecompositionEntry>(count)

    var energySum = 0.0
    var dominantMode = range.first
    var dominantEnergy = -1.0

    for (p in range) {
      val isZeroMode = bc.left == WaveEndCondition.FREE && bc.right == WaveEndCondition.FREE && p == 0
      val qp = parameters.discreteModeWaveNumber(p)
      val omega = parameters.discreteModeAngularFrequency(p)
      val freqHz = omega / (2.0 * PI)
      val contFreqHz = continuousFrequencyHz(parameters, p)
      val relDev = if (contFreqHz > 0.0) (freqHz - contFreqHz) / contFreqHz else 0.0

      var sumNormSq = 0.0
      var sumU = 0.0
      var sumV = 0.0
      var maxAbsPhi = 0.0

      if (isZeroMode) {
        maxAbsPhi = 1.0
        if (wLeft > 0.0) {
          sumNormSq += wLeft
          sumU += wLeft * displacement[0]
          sumV += wLeft * velocity[0]
        }
        for (i in 1 until last) {
          sumNormSq += 1.0
          sumU += displacement[i]
          sumV += velocity[i]
        }
        if (wRight > 0.0) {
          sumNormSq += wRight
          sumU += wRight * displacement[last]
          sumV += wRight * velocity[last]
        }
      } else {
        val cosQ = cos(qp)
        val sinQ = sin(qp)
        var cVal = 1.0
        var sVal = 0.0

        // i = 0
        val phi0 = if (leftFixed) 0.0 else 1.0
        if (abs(phi0) > maxAbsPhi) maxAbsPhi = abs(phi0)
        if (wLeft > 0.0) {
          sumNormSq += wLeft * phi0 * phi0
          sumU += wLeft * phi0 * displacement[0]
          sumV += wLeft * phi0 * velocity[0]
        }

        // Interior i = 1..last-1 with periodic exact trigonometric refresh every 64 nodes
        for (i in 1 until last) {
          if ((i and 63) == 0) {
            val ang = qp * i
            cVal = cos(ang)
            sVal = sin(ang)
          } else {
            val nextC = cVal * cosQ - sVal * sinQ
            val nextS = sVal * cosQ + cVal * sinQ
            cVal = nextC
            sVal = nextS
          }
          val phi = if (leftFixed) sVal else cVal
          val absPhi = abs(phi)
          if (absPhi > maxAbsPhi) maxAbsPhi = absPhi
          sumNormSq += phi * phi
          sumU += phi * displacement[i]
          sumV += phi * velocity[i]
        }

        // i = last
        val phiLast = if (bc.right == WaveEndCondition.FIXED) {
          0.0
        } else if (leftFixed) {
          sin(qp * last)
        } else {
          cos(qp * last)
        }
        val absLast = abs(phiLast)
        if (absLast > maxAbsPhi) maxAbsPhi = absLast
        if (wRight > 0.0) {
          sumNormSq += wRight * phiLast * phiLast
          sumU += wRight * phiLast * displacement[last]
          sumV += wRight * phiLast * velocity[last]
        }
      }

      val effMass = muDx * sumNormSq
      val qCoeff = if (sumNormSq > 0.0) sumU / sumNormSq else 0.0
      val qDotCoeff = if (sumNormSq > 0.0) sumV / sumNormSq else 0.0
      val modalE = if (isZeroMode) {
        0.5 * effMass * (qDotCoeff * qDotCoeff)
      } else {
        0.5 * effMass * (qDotCoeff * qDotCoeff + omega * omega * qCoeff * qCoeff)
      }
      require(modalE.isFinite()) { "Non-finite modal energy for mode $p: $modalE" }

      energySum += modalE
      val pct = if (totalE > 0.0) (modalE / totalE) * 100.0 else 0.0
      require(pct.isFinite()) { "Non-finite modal energy percentage for mode $p: $pct" }

      if (modalE > dominantEnergy) {
        dominantEnergy = modalE
        dominantMode = p
      }

      entries.add(
        WaveModeDecompositionEntry(
          modeNumber = p,
          classification = if (isZeroMode) WaveModeClassification.RIGID_TRANSLATION else WaveModeClassification.OSCILLATORY_HARMONIC,
          discreteAngularFrequencyRadS = omega,
          discreteFrequencyHz = freqHz,
          continuousFrequencyHz = contFreqHz,
          relativeFrequencyDeviation = relDev,
          effectiveMassKg = effMass,
          displacementCoefficient = qCoeff,
          velocityCoefficient = qDotCoeff,
          normalizedDisplacementAmplitude = qCoeff * maxAbsPhi,
          modalEnergyJoules = modalE,
          energyPercent = pct,
        ),
      )
    }

    val relResidual = if (totalE > 0.0) abs(energySum - totalE) / totalE else abs(energySum)

    return WaveModalAnalysisResult(
      boundaryConditions = bc,
      gridPointCount = n,
      modeCount = count,
      totalEnergyJoules = totalE,
      modalEnergySumJoules = energySum,
      relativeEnergyResidual = relResidual,
      entries = entries,
      dominantModeNumber = dominantMode,
      capturedTimeSeconds = capturedTimeSeconds,
    )
  }

  /**
   * Reconstructs displacement and velocity fields from a [WaveModalAnalysisResult] at
   * `t = timeSeconds` (relative to the captured analysis state) using strictly O(N) memory.
   */
  fun reconstructFields(
    parameters: WaveStringParameters,
    analysis: WaveModalAnalysisResult,
    timeSeconds: Double = 0.0,
    outDisplacement: DoubleArray = DoubleArray(parameters.gridPointCount),
    outVelocity: DoubleArray = DoubleArray(parameters.gridPointCount),
  ): Pair<DoubleArray, DoubleArray> {
    val n = parameters.gridPointCount
    require(outDisplacement.size == n && outVelocity.size == n) {
      "Output arrays must match gridPointCount ($n)"
    }
    require(timeSeconds.isFinite() && timeSeconds >= 0.0) {
      "timeSeconds must be finite and >= 0, got $timeSeconds"
    }
    outDisplacement.fill(0.0)
    outVelocity.fill(0.0)

    val bc = parameters.boundaryConditions
    val leftFixed = bc.left == WaveEndCondition.FIXED
    val last = n - 1

    for (entry in analysis.entries) {
      val qT = entry.evaluateCoordinateAt(timeSeconds)
      val qDotT = if (entry.classification == WaveModeClassification.RIGID_TRANSLATION || entry.discreteAngularFrequencyRadS == 0.0) {
        entry.velocityCoefficient
      } else {
        val omega = entry.discreteAngularFrequencyRadS
        -entry.displacementCoefficient * omega * sin(omega * timeSeconds) +
          entry.velocityCoefficient * cos(omega * timeSeconds)
      }
      if (qT == 0.0 && qDotT == 0.0) continue

      val qp = parameters.discreteModeWaveNumber(entry.modeNumber)
      for (i in 0 until n) {
        val phi = when {
          i == 0 && bc.left == WaveEndCondition.FIXED -> 0.0
          i == last && bc.right == WaveEndCondition.FIXED -> 0.0
          leftFixed -> sin(qp * i)
          else -> cos(qp * i)
        }
        outDisplacement[i] += qT * phi
        outVelocity[i] += qDotT * phi
      }
    }
    return Pair(outDisplacement, outVelocity)
  }

  private fun fillModeShape(
    parameters: WaveStringParameters,
    modeNumber: Int,
    target: DoubleArray,
  ) {
    val n = parameters.gridPointCount
    for (i in 0 until n) {
      target[i] = parameters.discreteModeSpatialFactor(modeNumber, i)
    }
  }

  private fun findNodesFromShape(
    parameters: WaveStringParameters,
    shape: DoubleArray,
    maxAbs: Double,
  ): List<WaveFeaturePoint> {
    if (maxAbs <= 0.0) return emptyList()
    val n = parameters.gridPointCount
    val dx = parameters.dx
    val tol = 1e-10 * maxAbs
    val minSeparation = 0.25 * dx
    val nodes = ArrayList<WaveFeaturePoint>()

    fun addUnique(pos: Double, idx: Int, exact: Boolean) {
      if (nodes.isNotEmpty() && abs(pos - nodes.last().positionMeters) < minSeparation) {
        return
      }
      nodes.add(WaveFeaturePoint(positionMeters = pos, nearestGridIndex = idx, isExactGridPoint = exact))
    }

    for (i in 0 until n) {
      val vi = shape[i]
      if (abs(vi) <= tol) {
        addUnique(i * dx, i, exact = true)
      } else if (i < n - 1) {
        val vn = shape[i + 1]
        if (abs(vn) > tol && ((vi > 0.0 && vn < 0.0) || (vi < 0.0 && vn > 0.0))) {
          val frac = abs(vi) / (abs(vi) + abs(vn))
          val pos = (i + frac) * dx
          val nearest = if (frac < 0.5) i else i + 1
          addUnique(pos, nearest, exact = false)
        }
      }
    }
    return nodes
  }

  private fun findAntinodesFromShape(
    parameters: WaveStringParameters,
    shape: DoubleArray,
    maxAbs: Double,
  ): List<WaveFeaturePoint> {
    if (maxAbs <= 0.0) return emptyList()
    val n = parameters.gridPointCount
    val dx = parameters.dx
    val tol = 1e-10 * maxAbs
    val bc = parameters.boundaryConditions
    val antinodes = ArrayList<WaveFeaturePoint>()

    if (bc.left == WaveEndCondition.FREE && abs(shape[0]) > tol && abs(shape[0]) >= abs(shape[1]) - tol) {
      antinodes.add(WaveFeaturePoint(positionMeters = 0.0, nearestGridIndex = 0, isExactGridPoint = true))
    }

    var i = 1
    while (i < n - 1) {
      val cur = abs(shape[i])
      if (cur > tol && cur >= abs(shape[i - 1]) - tol) {
        var j = i
        while (j < n - 1 && abs(abs(shape[j + 1]) - cur) <= tol) {
          j++
        }
        val rightVal = if (j < n - 1) abs(shape[j + 1]) else -1.0
        val strictlyHigherRight = j < n - 1 && cur > rightVal + tol
        val strictlyHigherLeft = cur > abs(shape[i - 1]) + tol
        if (strictlyHigherLeft && strictlyHigherRight) {
          val midPos = ((i + j) * 0.5) * dx
          val isExact = (i == j)
          antinodes.add(
            WaveFeaturePoint(
              positionMeters = midPos,
              nearestGridIndex = (i + j) / 2,
              isExactGridPoint = isExact,
            ),
          )
        }
        i = j + 1
      } else {
        i++
      }
    }

    val last = n - 1
    if (bc.right == WaveEndCondition.FREE && abs(shape[last]) > tol && abs(shape[last]) >= abs(shape[last - 1]) - tol) {
      antinodes.add(WaveFeaturePoint(positionMeters = parameters.lengthMeters, nearestGridIndex = last, isExactGridPoint = true))
    }

    return antinodes
  }
}
