package com.example.physics.math

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Adaptive Dormand–Prince 5(4) FSAL embedded Runge–Kutta solver with Hairer–Nørsett–Wanner
 * order-4 `C¹` dense output (`rcont` formulation).
 *
 * Evaluation count contracts (`tEnd != t0`):
 * - Explicit [AdaptiveOdeConfig.initialStepSize]: `1 + 6 * (acceptedSteps + rejectedSteps)`
 * - Automatic initial step selection (`null`): `2 + 6 * (acceptedSteps + rejectedSteps)`
 * - Zero-span (`tEnd == t0` after `-0.0 -> +0.0` canonicalization): `0`
 *
 * Design guarantees:
 * - Zero Android, Compose, or domain-engine dependencies.
 * - Preallocated scratch buffers with callback isolation before every RHS invocation.
 * - Four-way error classification distinguishing non-finite callback outputs, non-finite
 *   intermediate/candidate states, overflowed error estimates (treated as `errNorm = +Infinity`),
 *   and finite zero-scale errors (treated as `errNorm = +Infinity`).
 */
object AdaptiveOdeSolver {
  // Dormand–Prince 5(4) nodes
  private const val C2 = 1.0 / 5.0
  private const val C3 = 3.0 / 10.0
  private const val C4 = 4.0 / 5.0
  private const val C5 = 8.0 / 9.0

  // Butcher matrix a_{ij}
  private const val A21 = 1.0 / 5.0

  private const val A31 = 3.0 / 40.0
  private const val A32 = 9.0 / 40.0

  private const val A41 = 44.0 / 45.0
  private const val A42 = -56.0 / 15.0
  private const val A43 = 32.0 / 9.0

  private const val A51 = 19372.0 / 6561.0
  private const val A52 = -25360.0 / 2187.0
  private const val A53 = 64448.0 / 6561.0
  private const val A54 = -212.0 / 729.0

  private const val A61 = 9017.0 / 3168.0
  private const val A62 = -355.0 / 33.0
  private const val A63 = 46732.0 / 5247.0
  private const val A64 = 49.0 / 176.0
  private const val A65 = -5103.0 / 18656.0

  // 5th-order weights b_j (FSAL: a_{7j} == b_j, b_2 = b_7 = 0)
  private const val B1 = 35.0 / 384.0
  private const val B3 = 500.0 / 1113.0
  private const val B4 = 125.0 / 192.0
  private const val B5 = -2187.0 / 6784.0
  private const val B6 = 11.0 / 84.0

  // Embedded error weights e_j = b_j - bHat_j (e_2 = 0)
  private const val E1 = 71.0 / 57600.0
  private const val E3 = -71.0 / 16695.0
  private const val E4 = 71.0 / 1920.0
  private const val E5 = -17253.0 / 339200.0
  private const val E6 = 22.0 / 525.0
  private const val E7 = -1.0 / 40.0

  // Hairer–Nørsett–Wanner dense-output coefficients d_j (d_2 = 0)
  private const val D1 = -12715105075.0 / 11282082432.0
  private const val D3 = 87487479700.0 / 32700410799.0
  private const val D4 = -10690763975.0 / 1880347072.0
  private const val D5 = 701980252875.0 / 199316789632.0
  private const val D6 = -1453857185.0 / 822651844.0
  private const val D7 = 69997945.0 / 29380423.0

  /**
   * Integrates `dy/dt = system(t, y)` from `(t0, y0)` to `tEnd` using adaptive step-size control
   * with Dormand–Prince 5(4).
   */
  fun solve(
    system: OdeSystem,
    t0: Double,
    y0: DoubleArray,
    tEnd: Double,
    config: AdaptiveOdeConfig = AdaptiveOdeConfig(),
  ): AnalysisResult<OdeIntegrationResult> {
    val (t0Norm, tEndNorm) = when (val v = validateOdeInputs(t0, y0, tEnd)) {
      is AnalysisResult.Err -> return v
      is AnalysisResult.Ok -> v.value
    }

    val dim = y0.size
    if (tEndNorm == t0Norm) {
      val finalState = OdeState(t0Norm, y0)
      val trajectory = if (config.recordTrajectory) {
        OdeTrajectory(doubleArrayOf(t0Norm), arrayOf(y0))
      } else {
        null
      }
      val dense = if (config.buildDenseOutput) {
        OdeDenseOutput(t0Norm, tEndNorm, y0, emptyList())
      } else {
        null
      }
      val stats = OdeStats(
        acceptedSteps = 0,
        rejectedSteps = 0,
        rhsEvaluations = 0L,
        initialStepSizeUsed = 0.0,
        lastStepSize = 0.0,
        minAcceptedStepSize = 0.0,
        maxAcceptedStepSize = 0.0,
        lastEstimatedErrorNorm = null,
      )
      return AnalysisResult.Ok(OdeIntegrationResult(finalState, stats, trajectory, dense))
    }

    val span = tEndNorm - t0Norm
    if (!span.isFinite()) {
      return AnalysisResult.Err(
        AnalysisFailure.NonFiniteOutput("Time span (tEnd - t0) overflowed: $tEndNorm - $t0Norm"),
      )
    }
    val absSpan = abs(span)
    val dir = if (span > 0.0) 1.0 else -1.0

    val callbackIn = DoubleArray(dim)
    var y = y0.copyOf()
    var y5 = DoubleArray(dim)
    val stage = DoubleArray(dim)
    var k1 = DoubleArray(dim)
    val k2 = DoubleArray(dim)
    val k3 = DoubleArray(dim)
    val k4 = DoubleArray(dim)
    val k5 = DoubleArray(dim)
    val k6 = DoubleArray(dim)
    var k7 = DoubleArray(dim)
    val err = DoubleArray(dim)

    val r2 = if (config.buildDenseOutput) DoubleArray(dim) else null
    val r3 = if (config.buildDenseOutput) DoubleArray(dim) else null
    val r4 = if (config.buildDenseOutput) DoubleArray(dim) else null
    val r5 = if (config.buildDenseOutput) DoubleArray(dim) else null

    val recordedTimes = if (config.recordTrajectory) ArrayList<Double>() else null
    val recordedStates = if (config.recordTrajectory) ArrayList<DoubleArray>() else null
    if (recordedTimes != null && recordedStates != null) {
      recordedTimes.add(t0Norm)
      recordedStates.add(y.copyOf())
    }
    val segments = if (config.buildDenseOutput) ArrayList<DenseOutputSegment>() else null

    var evals = 0L
    // Initial FSAL derivative k1 = f(t0Norm, y0)
    evalIsolated(system, t0Norm, y, callbackIn, k1)?.let { return AnalysisResult.Err(it) }
    evals++

    var hMag: Double
    if (config.initialStepSize != null) {
      hMag = config.initialStepSize.coerceIn(config.minStepSize, config.maxStepSize)
      if (hMag > absSpan) hMag = absSpan
    } else {
      val probeResult = selectInitialStepSize(
        system = system,
        t0 = t0Norm,
        y0 = y,
        k1 = k1,
        dir = dir,
        absSpan = absSpan,
        callbackIn = callbackIn,
        stage = stage,
        kProbe = k2,
        config = config,
      )
      evals++
      when (probeResult) {
        is AnalysisResult.Err -> return probeResult
        is AnalysisResult.Ok -> hMag = probeResult.value
      }
    }

    if (!hMag.isFinite() || hMag <= 0.0) {
      return AnalysisResult.Err(
        AnalysisFailure.LimitExceeded("Initial step size is invalid or underflowed: $hMag"),
      )
    }

    var tCurr = t0Norm
    var h = dir * hMag
    var acceptedSteps = 0
    var rejectedSteps = 0
    var attempts = 0
    var prevRejected = false
    var initialStepMag = 0.0
    var lastStepMag = 0.0
    var minStepMag = Double.POSITIVE_INFINITY
    var maxStepMag = 0.0
    var lastErrNorm: Double? = null

    while (true) {
      if (attempts >= config.maxAttempts) {
        return AnalysisResult.Err(
          AnalysisFailure.LimitExceeded(
            "Exceeded maxAttempts (${config.maxAttempts}) at t=$tCurr (accepted=$acceptedSteps, rejected=$rejectedSteps)",
          ),
        )
      }
      if (acceptedSteps >= config.maxSteps) {
        return AnalysisResult.Err(
          AnalysisFailure.LimitExceeded(
            "Exceeded maxSteps (${config.maxSteps}) at t=$tCurr (rejected=$rejectedSteps)",
          ),
        )
      }

      val hMin = max(
        config.minStepSize,
        16.0 * MathTolerances.MACHINE_EPSILON_DOUBLE * max(max(abs(tCurr), abs(tEndNorm)), 1.0),
      )

      var isFinalAttempt = false
      var tNext = MathTolerances.canonicalizeZero(tCurr + h)
      if (!tNext.isFinite() || dir * (tEndNorm - tNext) <= 0.0) {
        tNext = tEndNorm
        h = tEndNorm - tCurr
        isFinalAttempt = true
      }
      if (!h.isFinite() || h * dir <= 0.0) {
        return AnalysisResult.Err(
          AnalysisFailure.LimitExceeded("Adaptive step collapsed at t=$tCurr (tNext=$tNext, h=$h)"),
        )
      }

      attempts++

      // Stage 2
      for (i in 0 until dim) {
        val v = y[i] + h * (A21 * k1[i])
        if (!v.isFinite()) {
          return AnalysisResult.Err(AnalysisFailure.NonFiniteOutput("DP5 stage 2 state overflowed at t=$tCurr, i=$i"))
        }
        stage[i] = v
      }
      evalIsolated(system, tCurr + C2 * h, stage, callbackIn, k2)?.let { return AnalysisResult.Err(it) }
      evals++

      // Stage 3
      for (i in 0 until dim) {
        val v = y[i] + h * (A31 * k1[i] + A32 * k2[i])
        if (!v.isFinite()) {
          return AnalysisResult.Err(AnalysisFailure.NonFiniteOutput("DP5 stage 3 state overflowed at t=$tCurr, i=$i"))
        }
        stage[i] = v
      }
      evalIsolated(system, tCurr + C3 * h, stage, callbackIn, k3)?.let { return AnalysisResult.Err(it) }
      evals++

      // Stage 4
      for (i in 0 until dim) {
        val v = y[i] + h * (A41 * k1[i] + A42 * k2[i] + A43 * k3[i])
        if (!v.isFinite()) {
          return AnalysisResult.Err(AnalysisFailure.NonFiniteOutput("DP5 stage 4 state overflowed at t=$tCurr, i=$i"))
        }
        stage[i] = v
      }
      evalIsolated(system, tCurr + C4 * h, stage, callbackIn, k4)?.let { return AnalysisResult.Err(it) }
      evals++

      // Stage 5
      for (i in 0 until dim) {
        val v = y[i] + h * (A51 * k1[i] + A52 * k2[i] + A53 * k3[i] + A54 * k4[i])
        if (!v.isFinite()) {
          return AnalysisResult.Err(AnalysisFailure.NonFiniteOutput("DP5 stage 5 state overflowed at t=$tCurr, i=$i"))
        }
        stage[i] = v
      }
      evalIsolated(system, tCurr + C5 * h, stage, callbackIn, k5)?.let { return AnalysisResult.Err(it) }
      evals++

      // Stage 6
      for (i in 0 until dim) {
        val v = y[i] + h * (A61 * k1[i] + A62 * k2[i] + A63 * k3[i] + A64 * k4[i] + A65 * k5[i])
        if (!v.isFinite()) {
          return AnalysisResult.Err(AnalysisFailure.NonFiniteOutput("DP5 stage 6 state overflowed at t=$tCurr, i=$i"))
        }
        stage[i] = v
      }
      evalIsolated(system, tNext, stage, callbackIn, k6)?.let { return AnalysisResult.Err(it) }
      evals++

      // 5th-order candidate y5 in fixed forward summation order (b2 = b7 = 0)
      for (i in 0 until dim) {
        val v = y[i] + h * (B1 * k1[i] + B3 * k3[i] + B4 * k4[i] + B5 * k5[i] + B6 * k6[i])
        if (!v.isFinite()) {
          return AnalysisResult.Err(AnalysisFailure.NonFiniteOutput("DP5 candidate state overflowed at t=$tCurr, i=$i"))
        }
        y5[i] = v
      }

      // Stage 7 (FSAL: evaluated at (tNext, y5))
      evalIsolated(system, tNext, y5, callbackIn, k7)?.let { return AnalysisResult.Err(it) }
      evals++

      // Overflow-safe embedded error estimate err[i] = h * Σ e_j * k_j[i]
      var estimatorOverflow = false
      for (i in 0 until dim) {
        var kMax = abs(k1[i])
        kMax = max(kMax, abs(k3[i]))
        kMax = max(kMax, abs(k4[i]))
        kMax = max(kMax, abs(k5[i]))
        kMax = max(kMax, abs(k6[i]))
        kMax = max(kMax, abs(k7[i]))
        if (kMax == 0.0) {
          err[i] = 0.0
        } else {
          val scaledSum =
            E1 * (k1[i] / kMax) +
              E3 * (k3[i] / kMax) +
              E4 * (k4[i] / kMax) +
              E5 * (k5[i] / kMax) +
              E6 * (k6[i] / kMax) +
              E7 * (k7[i] / kMax)
          val kScaled = kMax * scaledSum
          val eVal = h * kScaled
          if (!kScaled.isFinite() || !eVal.isFinite()) {
            estimatorOverflow = true
            err[i] = Double.POSITIVE_INFINITY
          } else {
            err[i] = eVal
          }
        }
      }

      val errNorm = if (estimatorOverflow) {
        Double.POSITIVE_INFINITY
      } else {
        scaledRmsErrorNorm(y, y5, err, config.absTol, config.relTol)
      }

      if (errNorm <= 1.0) {
        // Accept step. Build dense output BEFORE swapping k1 <-> k7.
        if (segments != null && r2 != null && r3 != null && r4 != null && r5 != null) {
          for (i in 0 until dim) {
            val yDiff = y5[i] - y[i]
            val bspl = h * k1[i] - yDiff
            val c4 = yDiff - h * k7[i] - bspl
            val c5 = h * (
              D1 * k1[i] +
                D3 * k3[i] +
                D4 * k4[i] +
                D5 * k5[i] +
                D6 * k6[i] +
                D7 * k7[i]
              )
            if (!yDiff.isFinite() || !bspl.isFinite() || !c4.isFinite() || !c5.isFinite()) {
              return AnalysisResult.Err(
                AnalysisFailure.NonFiniteOutput("Dense output coefficient overflowed at t=$tCurr, i=$i"),
              )
            }
            r2[i] = yDiff
            r3[i] = bspl
            r4[i] = c4
            r5[i] = c5
          }
          segments.add(
            DenseOutputSegment(
              tStart = tCurr,
              tEnd = tNext,
              r1 = y,
              r2 = r2,
              r3 = r3,
              r4 = r4,
              r5 = r5,
              yEnd = y5,
            ),
          )
        }

        val acceptedMag = abs(h)
        if (acceptedSteps == 0) initialStepMag = acceptedMag
        lastStepMag = acceptedMag
        if (acceptedMag < minStepMag) minStepMag = acceptedMag
        if (acceptedMag > maxStepMag) maxStepMag = acceptedMag
        lastErrNorm = MathTolerances.canonicalizeZero(errNorm)

        // FSAL swap: y <- y5, k1 <- k7
        val tmpY = y
        y = y5
        y5 = tmpY
        val tmpK = k1
        k1 = k7
        k7 = tmpK

        acceptedSteps++
        tCurr = tNext

        if (recordedTimes != null && recordedStates != null) {
          recordedTimes.add(tCurr)
          recordedStates.add(y.copyOf())
        }

        if (isFinalAttempt || tCurr == tEndNorm) {
          break
        }

        var factor = if (errNorm == 0.0) {
          config.maxGrowthFactor
        } else {
          (config.safetyFactor * errNorm.pow(-0.2)).coerceIn(config.minShrinkFactor, config.maxGrowthFactor)
        }
        if (prevRejected) {
          factor = min(factor, 1.0)
        }
        prevRejected = false
        var nextMag = acceptedMag * factor
        if (!nextMag.isFinite()) nextMag = config.maxStepSize
        nextMag = nextMag.coerceIn(config.minStepSize, config.maxStepSize)
        h = dir * nextMag
      } else {
        // Reject step. Keep tCurr, y, and k1 unchanged; discard k7.
        rejectedSteps++
        prevRejected = true
        isFinalAttempt = false

        var factor = if (!errNorm.isFinite()) {
          config.minShrinkFactor
        } else {
          (config.safetyFactor * errNorm.pow(-0.2)).coerceIn(config.minShrinkFactor, 1.0)
        }
        factor = min(factor, 1.0)
        val nextMag = abs(h) * factor
        if (!nextMag.isFinite() || nextMag == 0.0 || nextMag < hMin) {
          return AnalysisResult.Err(
            AnalysisFailure.LimitExceeded(
              "Adaptive step size shrunk below minimum threshold (hMin=$hMin, proposed=$nextMag, errNorm=$errNorm) at t=$tCurr",
            ),
          )
        }
        val probeNext = MathTolerances.canonicalizeZero(tCurr + dir * nextMag)
        if (probeNext == tCurr) {
          return AnalysisResult.Err(
            AnalysisFailure.LimitExceeded(
              "Adaptive step size reached floating-point spacing floor at t=$tCurr (proposed=$nextMag)",
            ),
          )
        }
        h = dir * nextMag
      }
    }

    val finalState = OdeState(tEndNorm, y)
    val trajectory = if (recordedTimes != null && recordedStates != null) {
      OdeTrajectory(recordedTimes.toDoubleArray(), recordedStates.toTypedArray())
    } else {
      null
    }
    val denseOutput = if (segments != null) {
      OdeDenseOutput(t0Norm, tEndNorm, y0, segments)
    } else {
      null
    }
    val stats = OdeStats(
      acceptedSteps = acceptedSteps,
      rejectedSteps = rejectedSteps,
      rhsEvaluations = evals,
      initialStepSizeUsed = MathTolerances.canonicalizeZero(initialStepMag),
      lastStepSize = MathTolerances.canonicalizeZero(lastStepMag),
      minAcceptedStepSize = MathTolerances.canonicalizeZero(minStepMag),
      maxAcceptedStepSize = MathTolerances.canonicalizeZero(maxStepMag),
      lastEstimatedErrorNorm = lastErrNorm,
    )
    return AnalysisResult.Ok(OdeIntegrationResult(finalState, stats, trajectory, denseOutput))
  }

  /**
   * Computes the scaled RMS error norm `sqrt((1/n) * Σ (|err[i]| / sc[i])^2)` with
   * `sc[i] = absTol + relTol * max(|y[i]|, |yNext[i]|)`.
   *
   * Zero-scale handling:
   * - `sc[i] == 0.0 && err[i] == 0.0` contributes `0.0`.
   * - `sc[i] == 0.0 && err[i] != 0.0` returns [Double.POSITIVE_INFINITY].
   * - Non-finite `err[i]` or ratio overflow returns [Double.POSITIVE_INFINITY].
   */
  internal fun scaledRmsErrorNorm(
    y: DoubleArray,
    yNext: DoubleArray,
    err: DoubleArray,
    absTol: Double,
    relTol: Double,
  ): Double {
    val n = y.size
    if (n == 0) return 0.0

    var rMax = 0.0
    var ratios: DoubleArray? = null
    for (i in 0 until n) {
      val eAbs = abs(err[i])
      if (!eAbs.isFinite()) return Double.POSITIVE_INFINITY
      val yMax = max(abs(y[i]), abs(yNext[i]))
      val scale = absTol + relTol * yMax
      val r = when {
        !scale.isFinite() -> {
          if (yMax == 0.0) return Double.POSITIVE_INFINITY
          val q = (eAbs / yMax) / (absTol / yMax + relTol)
          if (!q.isFinite()) return Double.POSITIVE_INFINITY else q
        }
        scale == 0.0 -> {
          if (eAbs == 0.0) 0.0 else return Double.POSITIVE_INFINITY
        }
        else -> {
          val q = eAbs / scale
          if (!q.isFinite()) return Double.POSITIVE_INFINITY else q
        }
      }
      if (r > rMax) rMax = r
      if (r > 0.0) {
        if (ratios == null) ratios = DoubleArray(n)
        ratios[i] = r
      }
    }

    if (rMax == 0.0) return 0.0
    if (!rMax.isFinite()) return Double.POSITIVE_INFINITY
    val arr = ratios ?: return 0.0
    var sumSq = 0.0
    for (i in 0 until n) {
      val s = arr[i] / rMax
      sumSq += s * s
    }
    val rms = rMax * sqrt(sumSq / n.toDouble())
    return if (rms.isFinite()) rms else Double.POSITIVE_INFINITY
  }

  private fun selectInitialStepSize(
    system: OdeSystem,
    t0: Double,
    y0: DoubleArray,
    k1: DoubleArray,
    dir: Double,
    absSpan: Double,
    callbackIn: DoubleArray,
    stage: DoubleArray,
    kProbe: DoubleArray,
    config: AdaptiveOdeConfig,
  ): AnalysisResult<Double> {
    val n = y0.size
    val d0 = scaledVectorRms(y0, y0, config.absTol, config.relTol)
    val d1 = scaledVectorRms(k1, y0, config.absTol, config.relTol)

    val h0Raw = if (!d0.isFinite() || !d1.isFinite() || d0 < 1e-5 || d1 < 1e-5) {
      1e-6
    } else {
      0.01 * (d0 / d1)
    }
    val h0Floor = min(1e-12, config.maxStepSize)
    val h0 = min(h0Raw.coerceIn(h0Floor, config.maxStepSize), absSpan)
    val hSigned = dir * h0

    for (i in 0 until n) {
      val v = y0[i] + hSigned * k1[i]
      if (!v.isFinite()) {
        return AnalysisResult.Err(
          AnalysisFailure.NonFiniteOutput("Initial step-size probe state overflowed at t=$t0, i=$i"),
        )
      }
      stage[i] = v
    }

    evalIsolated(system, t0 + hSigned, stage, callbackIn, kProbe)?.let { return AnalysisResult.Err(it) }

    var d2Max = 0.0
    var d2SumSq = 0.0
    val d2Ratios = DoubleArray(n)
    var d2Overflow = false
    for (i in 0 until n) {
      val diff = abs(kProbe[i] - k1[i])
      val yAbs = abs(y0[i])
      val scale = config.absTol + config.relTol * yAbs
      val r = when {
        !diff.isFinite() || !scale.isFinite() -> Double.POSITIVE_INFINITY
        scale == 0.0 -> if (diff == 0.0) 0.0 else Double.POSITIVE_INFINITY
        else -> diff / scale
      }
      if (!r.isFinite()) {
        d2Overflow = true
        break
      }
      d2Ratios[i] = r
      if (r > d2Max) d2Max = r
    }
    val d2 = if (d2Overflow) {
      Double.POSITIVE_INFINITY
    } else if (d2Max == 0.0) {
      0.0
    } else {
      for (i in 0 until n) {
        val s = d2Ratios[i] / d2Max
        d2SumSq += s * s
      }
      (d2Max * sqrt(d2SumSq / n.toDouble())) / h0
    }

    val maxD = max(d1, d2)
    val h1 = when {
      !maxD.isFinite() -> h0 * 0.1
      maxD <= 1e-15 -> max(1e-6, h0 * 1e-3)
      else -> (0.01 / maxD).pow(0.2)
    }

    var hSelected = min(100.0 * h0, h1)
    if (!hSelected.isFinite() || hSelected <= 0.0) hSelected = h0
    hSelected = hSelected.coerceIn(config.minStepSize, config.maxStepSize)
    if (hSelected > absSpan) hSelected = absSpan
    return AnalysisResult.Ok(hSelected)
  }

  private fun scaledVectorRms(
    vec: DoubleArray,
    ref: DoubleArray,
    absTol: Double,
    relTol: Double,
  ): Double {
    val n = vec.size
    var rMax = 0.0
    val ratios = DoubleArray(n)
    for (i in 0 until n) {
      val vAbs = abs(vec[i])
      val refAbs = abs(ref[i])
      val scale = absTol + relTol * refAbs
      val r = when {
        !vAbs.isFinite() || !scale.isFinite() -> return Double.POSITIVE_INFINITY
        scale == 0.0 -> if (vAbs == 0.0) 0.0 else return Double.POSITIVE_INFINITY
        else -> vAbs / scale
      }
      if (!r.isFinite()) return Double.POSITIVE_INFINITY
      ratios[i] = r
      if (r > rMax) rMax = r
    }
    if (rMax == 0.0) return 0.0
    var sumSq = 0.0
    for (i in 0 until n) {
      val s = ratios[i] / rMax
      sumSq += s * s
    }
    val rms = rMax * sqrt(sumSq / n.toDouble())
    return if (rms.isFinite()) rms else Double.POSITIVE_INFINITY
  }

  private fun evalIsolated(
    system: OdeSystem,
    t: Double,
    sourceState: DoubleArray,
    callbackIn: DoubleArray,
    outDerivative: DoubleArray,
  ): AnalysisFailure? {
    sourceState.copyInto(callbackIn)
    system.evaluate(t, callbackIn, outDerivative)
    for (i in outDerivative.indices) {
      if (!outDerivative[i].isFinite()) {
        return AnalysisFailure.NonFiniteOutput(
          "RHS returned non-finite derivative at t=$t, index=$i: ${outDerivative[i]}",
        )
      }
    }
    return null
  }
}
