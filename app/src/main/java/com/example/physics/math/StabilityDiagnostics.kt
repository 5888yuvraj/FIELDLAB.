package com.example.physics.math

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * Finite-sample classification of an iterative sequence under the deterministic precedence:
 * `NON_FINITE → INSUFFICIENT_DATA → DIVERGING → STAGNATING → OSCILLATING → CONVERGING_QUADRATIC → CONVERGING_SUPERLINEAR → CONVERGING_LINEAR → UNCLASSIFIED`.
 *
 * These labels describe observed finite-sample behavior only—they are **not** mathematical proofs
 * of asymptotic convergence or divergence.
 */
enum class ConvergenceBehavior {
  NON_FINITE,
  INSUFFICIENT_DATA,
  DIVERGING,
  STAGNATING,
  OSCILLATING,
  CONVERGING_QUADRATIC,
  CONVERGING_SUPERLINEAR,
  CONVERGING_LINEAR,
  UNCLASSIFIED,
}

/** Identifies which active signal drove sequence classification. */
enum class ActiveSignalKind {
  RESIDUALS,
  ITERATE_DIFFERENCES,
}

/** Immutable threshold and window configuration for [StabilityDiagnostics.analyzeSequence]. */
data class SequenceAnalysisConfig(
  val minSamples: Int = 3,
  val tailWindow: Int = 4,
  val stagnationRelTol: Double = 1e-12,
  val stagnationAbsTol: Double = 1e-15,
  val divergenceGrowthFactor: Double = 1.05,
  val oscillationFlipFractionMin: Double = 0.5,
  val quadraticOrderMin: Double = 1.85,
  val superlinearOrderMin: Double = 1.15,
  val linearOrderMin: Double = 0.7,
  val linearOrderMax: Double = 1.15,
  val residualFloorTol: Double = 1e-12,
) {
  init {
    require(minSamples >= 2) { "minSamples must be >= 2, got $minSamples" }
    require(tailWindow >= 2) { "tailWindow must be >= 2, got $tailWindow" }
    MathTolerances.requireNonNegative(stagnationRelTol, "stagnationRelTol")
    MathTolerances.requireNonNegative(stagnationAbsTol, "stagnationAbsTol")
    require(divergenceGrowthFactor.isFinite() && divergenceGrowthFactor > 1.0) {
      "divergenceGrowthFactor must be finite and > 1.0, got $divergenceGrowthFactor"
    }
    MathTolerances.requireInClosedRange(oscillationFlipFractionMin, 0.0, 1.0, "oscillationFlipFractionMin")
    require(quadraticOrderMin.isFinite() && quadraticOrderMin > superlinearOrderMin) {
      "quadraticOrderMin ($quadraticOrderMin) must be > superlinearOrderMin ($superlinearOrderMin)"
    }
    require(superlinearOrderMin.isFinite() && superlinearOrderMin >= linearOrderMax) {
      "superlinearOrderMin ($superlinearOrderMin) must be >= linearOrderMax ($linearOrderMax)"
    }
    require(linearOrderMin.isFinite() && linearOrderMin > 0.0 && linearOrderMax > linearOrderMin) {
      "Require 0 < linearOrderMin < linearOrderMax, got [$linearOrderMin, $linearOrderMax]"
    }
    MathTolerances.requireNonNegative(residualFloorTol, "residualFloorTol")
  }
}

/** Observed finite-sample sequence diagnostics. */
data class SequenceDiagnostics(
  val behavior: ConvergenceBehavior,
  val activeSignalKind: ActiveSignalKind,
  val sampleCount: Int,
  val activeSignalCount: Int,
  val observedOrder: Double?,
  val tailRatio: Double?,
  val signFlipFraction: Double?,
  val isResidualAtFloor: Boolean?,
  val caveat: String,
)

/** Qualitative regime of a real scalar amplification factor `G`. */
enum class AmplificationRegime {
  EXACT_ZERO,
  CONTRACTING,
  NEUTRAL,
  GROWING,
}

/**
 * Diagnostics for a real scalar amplification factor `G` iterated over `N >= 0` steps.
 *
 * Distinct underflow indicators:
 * - [willUnderflowAtN]: `G != 0 && N > 0 && N * ln(|G|) < ln(Double.MIN_NORMAL)` (enters subnormal range or below).
 * - [mayRoundToZero]: `G != 0 && N > 0 && N * ln(|G|) <= -1075 * ln(2)` (at or below half-minimum-subnormal under round-to-nearest-even).
 * - [underflowedToZero]: `G != 0 && N > 0 && projectedMagnitudeAtN == 0.0` (computed binary64 projection actually rounded to zero).
 *
 * Exact algebraic annihilation (`G == 0.0`) sets all three underflow indicators to `false`.
 */
data class AmplificationDiagnostics(
  val factor: Double,
  val absFactor: Double,
  val steps: Int,
  val regime: AmplificationRegime,
  val projectedMagnitudeAtN: Double,
  val logMagnitudeAtN: Double?,
  val isStable: Boolean,
  val willOverflowAtN: Boolean,
  val willUnderflowAtN: Boolean,
  val mayRoundToZero: Boolean,
  val underflowedToZero: Boolean,
)

/**
 * Pure-Kotlin stability, iterative sequence, scalar amplification, and dimensionless CFL/diffusion/
 * phase-advance diagnostics.
 *
 * Zero Android, Compose, or engine dependencies.
 */
object StabilityDiagnostics {

  /** `ln(Double.MIN_NORMAL)` (`≈ -708.3964185322641`), marking entry into IEEE-754 subnormals. */
  internal val LN_MIN_NORMAL: Double = ln(MathTolerances.MIN_NORMAL_DOUBLE)

  /** `-1075 * ln(2)` (`≈ -745.1332191019412`), exact halfway threshold for binary64 subnormal rounding under round-to-nearest-even. */
  internal val LN_HALF_MIN_SUBNORMAL: Double = -1075.0 * ErrorMetrics.LN_2

  private const val MAX_ULP_GUARD_STEPS: Int = 64

  private const val SEQUENCE_CAVEAT =
    "Classification reflects observed finite-sample behavior on the active signal only and is not a mathematical proof of convergence or divergence."

  /**
   * Classifies an iterative sequence using the deterministic precedence:
   * `NON_FINITE → INSUFFICIENT_DATA → DIVERGING → STAGNATING → OSCILLATING → CONVERGING_QUADRATIC → CONVERGING_SUPERLINEAR → CONVERGING_LINEAR → UNCLASSIFIED`.
   *
   * When [residuals] is supplied, the active signal is the residual sequence (signed for
   * oscillation detection, absolute for magnitude/order checks). Otherwise, the active signal is
   * the sequence of successive iterate differences `iterates[i + 1] - iterates[i]`.
   */
  fun analyzeSequence(
    iterates: DoubleArray,
    residuals: DoubleArray? = null,
    config: SequenceAnalysisConfig = SequenceAnalysisConfig(),
  ): AnalysisResult<SequenceDiagnostics> {
    if (iterates.isEmpty()) {
      return AnalysisResult.Err(AnalysisFailure.InvalidInput("iterates must not be empty"))
    }
    if (residuals != null && residuals.size != iterates.size) {
      return AnalysisResult.Err(
        AnalysisFailure.DimensionMismatch(
          "residuals length (${residuals.size}) must match iterates length (${iterates.size})",
        ),
      )
    }

    val signalKind = if (residuals != null) {
      ActiveSignalKind.RESIDUALS
    } else {
      ActiveSignalKind.ITERATE_DIFFERENCES
    }

    val hasNonFinite = iterates.any { !it.isFinite() } || (residuals != null && residuals.any { !it.isFinite() })
    if (hasNonFinite) {
      return AnalysisResult.Ok(
        SequenceDiagnostics(
          behavior = ConvergenceBehavior.NON_FINITE,
          activeSignalKind = signalKind,
          sampleCount = iterates.size,
          activeSignalCount = if (residuals != null) residuals.size else max(0, iterates.size - 1),
          observedOrder = null,
          tailRatio = null,
          signFlipFraction = null,
          isResidualAtFloor = null,
          caveat = SEQUENCE_CAVEAT,
        ),
      )
    }

    val signedSignal: DoubleArray = if (residuals != null) {
      residuals.copyOf()
    } else {
      DoubleArray(max(0, iterates.size - 1)) { i ->
        val d = iterates[i + 1] - iterates[i]
        if (!d.isFinite()) {
          return AnalysisResult.Ok(
            SequenceDiagnostics(
              behavior = ConvergenceBehavior.NON_FINITE,
              activeSignalKind = signalKind,
              sampleCount = iterates.size,
              activeSignalCount = iterates.size - 1,
              observedOrder = null,
              tailRatio = null,
              signFlipFraction = null,
              isResidualAtFloor = null,
              caveat = SEQUENCE_CAVEAT,
            ),
          )
        }
        d
      }
    }
    val absSignal = DoubleArray(signedSignal.size) { i -> abs(signedSignal[i]) }

    val tailLen = min(config.tailWindow, absSignal.size)
    val tailSigned = if (tailLen > 0) signedSignal.sliceArray((signedSignal.size - tailLen) until signedSignal.size) else DoubleArray(0)
    val tailAbs = if (tailLen > 0) absSignal.sliceArray((absSignal.size - tailLen) until absSignal.size) else DoubleArray(0)

    val isResidualAtFloor: Boolean? = if (residuals != null) {
      tailAbs.isNotEmpty() && tailAbs.all { it <= config.residualFloorTol }
    } else {
      null
    }

    if (absSignal.size < config.minSamples) {
      return AnalysisResult.Ok(
        SequenceDiagnostics(
          behavior = ConvergenceBehavior.INSUFFICIENT_DATA,
          activeSignalKind = signalKind,
          sampleCount = iterates.size,
          activeSignalCount = absSignal.size,
          observedOrder = null,
          tailRatio = null,
          signFlipFraction = null,
          isResidualAtFloor = isResidualAtFloor,
          caveat = SEQUENCE_CAVEAT,
        ),
      )
    }

    val signFlipFraction = computeSignFlipFraction(tailSigned)
    val tailRatio = computeLastRatio(tailAbs)
    val geoMeanRatio = computeGeometricMeanRatio(tailAbs)
    val observedOrder = computeObservedOrderFromPositiveEntries(absSignal)

    val tailMin = tailAbs.minOrNull() ?: 0.0
    val tailMax = tailAbs.maxOrNull() ?: 0.0
    val tailSpan = tailMax - tailMin
    val strictlyDecreasingTail = isStrictlyDecreasingPositive(tailAbs)
    val nonDecreasingTail = isNonDecreasing(tailAbs)

    val behavior = when {
      // 1. DIVERGING
      nonDecreasingTail && tailAbs.last() > tailAbs.first() * config.divergenceGrowthFactor ->
        ConvergenceBehavior.DIVERGING

      // 2. STAGNATING (zero/near-zero active signal or flat tail amplitude)
      tailAbs.all { it <= config.stagnationAbsTol } ||
        tailSpan <= max(config.stagnationAbsTol, config.stagnationRelTol * tailMax) ->
        ConvergenceBehavior.STAGNATING

      // 3. OSCILLATING (including damped alternating sequences)
      signFlipFraction != null && signFlipFraction >= config.oscillationFlipFractionMin ->
        ConvergenceBehavior.OSCILLATING

      // 4. CONVERGING_QUADRATIC
      strictlyDecreasingTail && observedOrder != null && observedOrder >= config.quadraticOrderMin ->
        ConvergenceBehavior.CONVERGING_QUADRATIC

      // 5. CONVERGING_SUPERLINEAR
      strictlyDecreasingTail && observedOrder != null && observedOrder >= config.superlinearOrderMin ->
        ConvergenceBehavior.CONVERGING_SUPERLINEAR

      // 6. CONVERGING_LINEAR
      strictlyDecreasingTail && (
        (observedOrder != null && observedOrder in config.linearOrderMin..config.linearOrderMax) ||
          (observedOrder == null && geoMeanRatio != null && geoMeanRatio < 1.0)
        ) -> ConvergenceBehavior.CONVERGING_LINEAR

      // 7. UNCLASSIFIED fallback (never misclassify irregular sequences as stagnating)
      else -> ConvergenceBehavior.UNCLASSIFIED
    }

    return AnalysisResult.Ok(
      SequenceDiagnostics(
        behavior = behavior,
        activeSignalKind = signalKind,
        sampleCount = iterates.size,
        activeSignalCount = absSignal.size,
        observedOrder = observedOrder?.let { MathTolerances.canonicalizeZero(it) },
        tailRatio = tailRatio?.let { MathTolerances.canonicalizeZero(it) },
        signFlipFraction = signFlipFraction?.let { MathTolerances.canonicalizeZero(it) },
        isResidualAtFloor = isResidualAtFloor,
        caveat = SEQUENCE_CAVEAT,
      ),
    )
  }

  /** Evaluates stability, overflow, subnormal-entry, round-to-zero, and actual rounding for a real scalar amplification factor `G` over `N` steps. */
  fun analyzeAmplification(factor: Double, steps: Int = 1): AnalysisResult<AmplificationDiagnostics> {
    if (!factor.isFinite()) {
      return AnalysisResult.Err(AnalysisFailure.NonFiniteInput("Amplification factor must be finite, got $factor"))
    }
    if (steps < 0) {
      return AnalysisResult.Err(AnalysisFailure.InvalidInput("steps must be >= 0, got $steps"))
    }
    val absG = MathTolerances.canonicalizeZero(abs(factor))
    val regime = when {
      absG == 0.0 -> AmplificationRegime.EXACT_ZERO
      absG < 1.0 -> AmplificationRegime.CONTRACTING
      absG == 1.0 -> AmplificationRegime.NEUTRAL
      else -> AmplificationRegime.GROWING
    }
    val isStable = absG <= 1.0

    if (steps == 0) {
      return AnalysisResult.Ok(
        AmplificationDiagnostics(
          factor = MathTolerances.canonicalizeZero(factor),
          absFactor = absG,
          steps = 0,
          regime = regime,
          projectedMagnitudeAtN = 1.0,
          logMagnitudeAtN = if (absG == 0.0) null else 0.0,
          isStable = isStable,
          willOverflowAtN = false,
          willUnderflowAtN = false,
          mayRoundToZero = false,
          underflowedToZero = false,
        ),
      )
    }

    if (absG == 0.0) {
      // Exact algebraic annihilation: never report as IEEE-754 underflow.
      return AnalysisResult.Ok(
        AmplificationDiagnostics(
          factor = 0.0,
          absFactor = 0.0,
          steps = steps,
          regime = AmplificationRegime.EXACT_ZERO,
          projectedMagnitudeAtN = 0.0,
          logMagnitudeAtN = null,
          isStable = true,
          willOverflowAtN = false,
          willUnderflowAtN = false,
          mayRoundToZero = false,
          underflowedToZero = false,
        ),
      )
    }

    val logMag = steps.toDouble() * ln(absG)
    val projected = absG.pow(steps.toDouble())
    val willOverflow = logMag > ErrorMetrics.LN_MAX_DOUBLE || projected.isInfinite()
    val willUnderflow = logMag < LN_MIN_NORMAL
    val mayRoundToZero = logMag <= LN_HALF_MIN_SUBNORMAL
    val underflowedToZero = projected == 0.0

    return AnalysisResult.Ok(
      AmplificationDiagnostics(
        factor = MathTolerances.canonicalizeZero(factor),
        absFactor = absG,
        steps = steps,
        regime = regime,
        projectedMagnitudeAtN = MathTolerances.canonicalizeZero(projected),
        logMagnitudeAtN = MathTolerances.canonicalizeZero(logMag),
        isStable = isStable,
        willOverflowAtN = willOverflow,
        willUnderflowAtN = willUnderflow,
        mayRoundToZero = mayRoundToZero,
        underflowedToZero = underflowedToZero,
      ),
    )
  }

  /** Computes the dimensionless Courant number `C = c * dt / dx` safely against intermediate overflow/underflow. */
  fun courantNumber(waveSpeed: Double, dt: Double, dx: Double): AnalysisResult<Double> {
    if (!waveSpeed.isFinite() || !dt.isFinite() || !dx.isFinite()) {
      return AnalysisResult.Err(AnalysisFailure.NonFiniteInput("courantNumber inputs must be finite"))
    }
    if (waveSpeed < 0.0) {
      return AnalysisResult.Err(AnalysisFailure.InvalidInput("waveSpeed must be >= 0.0, got $waveSpeed"))
    }
    if (dt < 0.0) {
      return AnalysisResult.Err(AnalysisFailure.InvalidInput("dt must be >= 0.0, got $dt"))
    }
    if (dx <= 0.0) {
      return AnalysisResult.Err(AnalysisFailure.InvalidInput("dx must be > 0.0, got $dx"))
    }
    if (waveSpeed == 0.0 || dt == 0.0) return AnalysisResult.Ok(0.0)

    val direct = (waveSpeed * dt) / dx
    if (direct.isFinite() && direct != 0.0) return AnalysisResult.Ok(MathTolerances.canonicalizeZero(direct))

    val alt1 = (waveSpeed / dx) * dt
    if (alt1.isFinite() && alt1 != 0.0) return AnalysisResult.Ok(MathTolerances.canonicalizeZero(alt1))

    val alt2 = (dt / dx) * waveSpeed
    if (alt2.isFinite() && alt2 != 0.0) return AnalysisResult.Ok(MathTolerances.canonicalizeZero(alt2))

    val lnVal = ln(waveSpeed) + ln(dt) - ln(dx)
    if (!lnVal.isFinite() || lnVal > ErrorMetrics.LN_MAX_DOUBLE) {
      return AnalysisResult.Err(
        AnalysisFailure.NonFiniteOutput("Courant number overflowed for waveSpeed=$waveSpeed, dt=$dt, dx=$dx"),
      )
    }
    val logRes = exp(lnVal)
    return if (logRes.isFinite()) {
      AnalysisResult.Ok(MathTolerances.canonicalizeZero(logRes))
    } else {
      AnalysisResult.Err(
        AnalysisFailure.NonFiniteOutput("Courant number overflowed for waveSpeed=$waveSpeed, dt=$dt, dx=$dx"),
      )
    }
  }

  /** Computes the dimensionless diffusion number `r = D * dt / dx²` without prematurely squaring `dx`. */
  fun diffusionNumber(diffusivity: Double, dt: Double, dx: Double): AnalysisResult<Double> {
    if (!diffusivity.isFinite() || !dt.isFinite() || !dx.isFinite()) {
      return AnalysisResult.Err(AnalysisFailure.NonFiniteInput("diffusionNumber inputs must be finite"))
    }
    if (diffusivity < 0.0) {
      return AnalysisResult.Err(AnalysisFailure.InvalidInput("diffusivity must be >= 0.0, got $diffusivity"))
    }
    if (dt < 0.0) {
      return AnalysisResult.Err(AnalysisFailure.InvalidInput("dt must be >= 0.0, got $dt"))
    }
    if (dx <= 0.0) {
      return AnalysisResult.Err(AnalysisFailure.InvalidInput("dx must be > 0.0, got $dx"))
    }
    if (diffusivity == 0.0 || dt == 0.0) return AnalysisResult.Ok(0.0)

    val sequential = ((diffusivity / dx) * dt) / dx
    if (sequential.isFinite() && sequential != 0.0) {
      return AnalysisResult.Ok(MathTolerances.canonicalizeZero(sequential))
    }

    val lnVal = ln(diffusivity) + ln(dt) - 2.0 * ln(dx)
    if (!lnVal.isFinite() || lnVal > ErrorMetrics.LN_MAX_DOUBLE) {
      return AnalysisResult.Err(
        AnalysisFailure.NonFiniteOutput("Diffusion number overflowed for D=$diffusivity, dt=$dt, dx=$dx"),
      )
    }
    val logRes = exp(lnVal)
    return if (logRes.isFinite()) {
      AnalysisResult.Ok(MathTolerances.canonicalizeZero(logRes))
    } else {
      AnalysisResult.Err(
        AnalysisFailure.NonFiniteOutput("Diffusion number overflowed for D=$diffusivity, dt=$dt, dx=$dx"),
      )
    }
  }

  /** Computes dimensionless phase advance `Δφ = ω * dt` (radians) with validation and overflow detection. */
  fun phaseAdvance(angularFrequency: Double, dt: Double): AnalysisResult<Double> {
    if (!angularFrequency.isFinite() || !dt.isFinite()) {
      return AnalysisResult.Err(AnalysisFailure.NonFiniteInput("phaseAdvance inputs must be finite"))
    }
    if (angularFrequency < 0.0) {
      return AnalysisResult.Err(AnalysisFailure.InvalidInput("angularFrequency must be >= 0.0, got $angularFrequency"))
    }
    if (dt < 0.0) {
      return AnalysisResult.Err(AnalysisFailure.InvalidInput("dt must be >= 0.0, got $dt"))
    }
    val prod = angularFrequency * dt
    return if (prod.isFinite()) {
      AnalysisResult.Ok(MathTolerances.canonicalizeZero(prod))
    } else {
      AnalysisResult.Err(AnalysisFailure.NonFiniteOutput("Phase advance overflowed for ω=$angularFrequency, dt=$dt"))
    }
  }

  /**
   * Computes the minimum integer substep count `n` such that `totalAdvance / n <= maxPerStep`.
   *
   * Validates bounds before `toInt()` conversion (preventing integer wraparound) and applies a
   * bounded 64-iteration one-ULP guard loop.
   */
  fun safeSubstepCount(
    totalAdvance: Double,
    maxPerStep: Double,
    maxSubsteps: Int = 1_000_000,
  ): AnalysisResult<Int> {
    if (!totalAdvance.isFinite() || !maxPerStep.isFinite()) {
      return AnalysisResult.Err(AnalysisFailure.NonFiniteInput("safeSubstepCount inputs must be finite"))
    }
    if (totalAdvance < 0.0) {
      return AnalysisResult.Err(AnalysisFailure.InvalidInput("totalAdvance must be >= 0.0, got $totalAdvance"))
    }
    if (maxPerStep <= 0.0) {
      return AnalysisResult.Err(AnalysisFailure.InvalidInput("maxPerStep must be > 0.0, got $maxPerStep"))
    }
    if (maxSubsteps < 1) {
      return AnalysisResult.Err(AnalysisFailure.InvalidInput("maxSubsteps must be >= 1, got $maxSubsteps"))
    }
    if (totalAdvance == 0.0) return AnalysisResult.Ok(0)

    val ratio = totalAdvance / maxPerStep
    if (!ratio.isFinite()) {
      return AnalysisResult.Err(
        AnalysisFailure.LimitExceeded("Substep ratio overflowed: $totalAdvance / $maxPerStep"),
      )
    }
    val rawCeil = ceil(ratio)
    if (!rawCeil.isFinite() || rawCeil > Int.MAX_VALUE.toDouble()) {
      return AnalysisResult.Err(
        AnalysisFailure.LimitExceeded("Required substep count ($rawCeil) exceeds Int.MAX_VALUE"),
      )
    }
    if (rawCeil > maxSubsteps.toDouble()) {
      return AnalysisResult.Err(
        AnalysisFailure.LimitExceeded("Required substep count ($rawCeil) exceeds maxSubsteps ($maxSubsteps)"),
      )
    }

    var count = rawCeil.toInt()
    if (count < 1) count = 1

    var guard = 0
    while (totalAdvance / count.toDouble() > maxPerStep) {
      guard++
      if (guard > MAX_ULP_GUARD_STEPS || count == Int.MAX_VALUE || count >= maxSubsteps) {
        return AnalysisResult.Err(
          AnalysisFailure.LimitExceeded(
            "Unable to satisfy totalAdvance/n <= maxPerStep within guard limit (count=$count, maxSubsteps=$maxSubsteps)",
          ),
        )
      }
      count++
    }
    return AnalysisResult.Ok(count)
  }

  private fun computeSignFlipFraction(tailSigned: DoubleArray): Double? {
    var flips = 0
    var pairs = 0
    for (i in 0 until tailSigned.size - 1) {
      val a = tailSigned[i]
      val b = tailSigned[i + 1]
      if (a != 0.0 && b != 0.0) {
        pairs++
        if ((a > 0.0 && b < 0.0) || (a < 0.0 && b > 0.0)) flips++
      }
    }
    return if (pairs == 0) null else flips.toDouble() / pairs.toDouble()
  }

  private fun computeLastRatio(tailAbs: DoubleArray): Double? {
    if (tailAbs.size < 2) return null
    val prev = tailAbs[tailAbs.size - 2]
    val curr = tailAbs.last()
    if (prev <= 0.0) return null
    val r = curr / prev
    return if (r.isFinite()) r else null
  }

  private fun computeGeometricMeanRatio(tailAbs: DoubleArray): Double? {
    if (tailAbs.size < 2) return null
    var sumLn = 0.0
    var count = 0
    for (i in 0 until tailAbs.size - 1) {
      val a = tailAbs[i]
      val b = tailAbs[i + 1]
      if (a > 0.0 && b > 0.0) {
        sumLn += ln(b) - ln(a)
        count++
      }
    }
    if (count == 0) return null
    val geo = exp(sumLn / count.toDouble())
    return if (geo.isFinite()) geo else null
  }

  private fun computeObservedOrderFromPositiveEntries(absSignal: DoubleArray): Double? {
    val positives = ArrayList<Double>(absSignal.size)
    for (v in absSignal) {
      if (v > 0.0 && v.isFinite()) positives.add(v)
    }
    if (positives.size < 3) return null
    val e0 = positives[positives.size - 3]
    val e1 = positives[positives.size - 2]
    val e2 = positives[positives.size - 1]
    val denom = ln(e1) - ln(e0)
    if (!denom.isFinite() || denom == 0.0) return null
    val num = ln(e2) - ln(e1)
    if (!num.isFinite()) return null
    val order = num / denom
    return if (order.isFinite()) order else null
  }

  private fun isStrictlyDecreasingPositive(values: DoubleArray): Boolean {
    if (values.size < 2) return false
    for (i in 0 until values.size - 1) {
      if (values[i] <= 0.0 || values[i + 1] >= values[i]) return false
    }
    return true
  }

  private fun isNonDecreasing(values: DoubleArray): Boolean {
    if (values.size < 2) return false
    for (i in 0 until values.size - 1) {
      if (values[i + 1] < values[i]) return false
    }
    return true
  }
}
