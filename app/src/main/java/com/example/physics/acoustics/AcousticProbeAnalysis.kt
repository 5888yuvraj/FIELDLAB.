package com.example.physics.acoustics

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Pure-Kotlin time-domain statistical analyzer for immutable [AcousticProbeTrace] recordings
 * and raw measurement arrays.
 */
object AcousticProbeAnalysis {

  fun analyze(trace: AcousticProbeTrace): AcousticProbeAnalysisResult =
    analyzeArrays(
      timesSeconds = trace.timesCopy(),
      pressuresPa = trace.pressuresCopy(),
      velocitiesMPerS = trace.velocitiesCopy(),
      intensitiesWPerM2 = trace.intensitiesCopy(),
    )

  /**
   * Computes time-domain summary statistics for equal-length finite measurement arrays.
   *
   * Rejects mismatched lengths, decreasing timestamps, and any non-finite (`NaN`/`Infinite`)
   * entry with [IllegalArgumentException]. Uses peak-scaled RMS and Neumaier compensated
   * summation to prevent overflow/underflow and reduce catastrophic cancellation.
   */
  fun analyzeArrays(
    timesSeconds: DoubleArray,
    pressuresPa: DoubleArray,
    velocitiesMPerS: DoubleArray,
    intensitiesWPerM2: DoubleArray,
  ): AcousticProbeAnalysisResult {
    val count = timesSeconds.size
    require(pressuresPa.size == count) {
      "pressuresPa size (${pressuresPa.size}) must match timesSeconds size ($count)"
    }
    require(velocitiesMPerS.size == count) {
      "velocitiesMPerS size (${velocitiesMPerS.size}) must match timesSeconds size ($count)"
    }
    require(intensitiesWPerM2.size == count) {
      "intensitiesWPerM2 size (${intensitiesWPerM2.size}) must match timesSeconds size ($count)"
    }
    if (count == 0) {
      return AcousticProbeAnalysisResult.Empty
    }

    var minP = Double.POSITIVE_INFINITY
    var maxP = Double.NEGATIVE_INFINITY
    var peakAbsP = 0.0

    var minU = Double.POSITIVE_INFINITY
    var maxU = Double.NEGATIVE_INFINITY
    var peakAbsU = 0.0

    var peakPosI = 0.0
    var peakNegI = 0.0

    var sumP = 0.0
    var compP = 0.0
    var sumI = 0.0
    var compI = 0.0

    var prevTime = Double.NEGATIVE_INFINITY
    for (i in 0 until count) {
      val t = timesSeconds[i]
      val p = pressuresPa[i]
      val u = velocitiesMPerS[i]
      val intensity = intensitiesWPerM2[i]

      require(t.isFinite()) { "timesSeconds[$i] must be finite, got $t" }
      require(i == 0 || t >= prevTime) {
        "timesSeconds must be non-decreasing at index $i: $t < $prevTime"
      }
      require(p.isFinite()) { "pressuresPa[$i] must be finite, got $p" }
      require(u.isFinite()) { "velocitiesMPerS[$i] must be finite, got $u" }
      require(intensity.isFinite()) { "intensitiesWPerM2[$i] must be finite, got $intensity" }
      prevTime = t

      if (p < minP) minP = p
      if (p > maxP) maxP = p
      val absP = abs(p)
      if (absP > peakAbsP) peakAbsP = absP

      val nextP = sumP + p
      compP += if (abs(sumP) >= abs(p)) (sumP - nextP) + p else (p - nextP) + sumP
      sumP = nextP

      if (u < minU) minU = u
      if (u > maxU) maxU = u
      val absU = abs(u)
      if (absU > peakAbsU) peakAbsU = absU

      val nextI = sumI + intensity
      compI += if (abs(sumI) >= abs(intensity)) (sumI - nextI) + intensity else (intensity - nextI) + sumI
      sumI = nextI

      if (intensity > peakPosI) peakPosI = intensity
      if (intensity < peakNegI) peakNegI = intensity
    }

    val firstTime = timesSeconds[0]
    val lastTime = timesSeconds[count - 1]
    val duration = max(0.0, lastTime - firstTime)

    val countD = count.toDouble()
    val meanP = stableMean(pressuresPa, sumP + compP, countD)
    val meanI = stableMean(intensitiesWPerM2, sumI + compI, countD)

    // Scale by peak magnitude to prevent overflow/underflow for very large or tiny traces.
    val rmsP = if (peakAbsP == 0.0) {
      0.0
    } else {
      var scaledSumSq = 0.0
      var scaledCompSq = 0.0
      for (i in 0 until count) {
        val ratio = pressuresPa[i] / peakAbsP
        val sq = ratio * ratio
        val next = scaledSumSq + sq
        scaledCompSq += if (abs(scaledSumSq) >= abs(sq)) (scaledSumSq - next) + sq else (sq - next) + scaledSumSq
        scaledSumSq = next
      }
      val totalSq = max(0.0, scaledSumSq + scaledCompSq)
      peakAbsP * sqrt(totalSq / countD)
    }

    return AcousticProbeAnalysisResult.Computed(
      AcousticProbeStatistics(
        sampleCount = count,
        firstTimeSeconds = firstTime,
        lastTimeSeconds = lastTime,
        durationSeconds = duration,
        minPressurePa = minP,
        maxPressurePa = maxP,
        peakAbsPressurePa = peakAbsP,
        meanPressurePa = meanP,
        rmsPressurePa = rmsP,
        minVelocityMPerS = minU,
        maxVelocityMPerS = maxU,
        peakAbsVelocityMPerS = peakAbsU,
        meanIntensityWPerM2 = meanI,
        peakPositiveIntensityWPerM2 = max(0.0, peakPosI),
        peakNegativeIntensityWPerM2 = min(0.0, peakNegI),
      ),
    )
  }

  private fun stableMean(values: DoubleArray, compensatedSum: Double, countD: Double): Double {
    val direct = compensatedSum / countD
    if (direct.isFinite()) {
      return if (direct == 0.0) 0.0 else direct
    }
    var sum = 0.0
    var comp = 0.0
    for (v in values) {
      val term = v / countD
      val next = sum + term
      comp += if (abs(sum) >= abs(term)) (sum - next) + term else (term - next) + sum
      sum = next
    }
    val scaled = sum + comp
    return if (scaled == 0.0) 0.0 else scaled
  }
}
