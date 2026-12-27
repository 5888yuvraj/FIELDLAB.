package com.example.physics.math

import kotlin.math.abs

/**
 * First-order ordinary differential equation system `dy/dt = f(t, y)`.
 *
 * Callers must write all [state] derivatives into [outDerivative] without retaining a reference
 * to [state] or [outDerivative] beyond the call. Solvers isolate [state] via a dedicated scratch
 * buffer before every invocation.
 */
fun interface OdeSystem {
  fun evaluate(t: Double, state: DoubleArray, outDerivative: DoubleArray)
}

/**
 * Velocity-independent second-order mechanical system `d²q/dt² = a(t, q)` compatible with
 * explicit symplectic integrators.
 *
 * Solvers isolate [position] via a dedicated scratch buffer before every invocation.
 */
fun interface SecondOrderSystem {
  fun evaluateAcceleration(t: Double, position: DoubleArray, outAcceleration: DoubleArray)
}

/**
 * Immutable first-order ODE state snapshot `(t, y)` with defensive array ownership.
 *
 * Negative zero timestamps (`-0.0`) are canonicalized to `+0.0`.
 */
class OdeState(
  t: Double,
  values: DoubleArray,
) {
  val t: Double = MathTolerances.canonicalizeZero(MathTolerances.requireFinite(t, "t"))
  private val data: DoubleArray = values.copyOf()

  init {
    require(data.isNotEmpty()) { "OdeState values must not be empty" }
  }

  val dimension: Int
    get() = data.size

  operator fun get(index: Int): Double = data[index]

  /** Returns a defensive copy of the state vector. */
  fun copyValues(): DoubleArray = data.copyOf()

  /** Copies the state vector into [target]. */
  fun copyValuesInto(target: DoubleArray) {
    require(target.size == data.size) {
      "target length (${target.size}) must match OdeState dimension (${data.size})"
    }
    data.copyInto(target)
  }

  /** Returns `true` iff [t] and every state component are finite. */
  fun isFinite(): Boolean {
    if (!t.isFinite()) return false
    for (v in data) {
      if (!v.isFinite()) return false
    }
    return true
  }

  override fun equals(other: Any?): Boolean {
    if (this === other) return true
    if (other !is OdeState) return false
    return t == other.t && data.contentEquals(other.data)
  }

  override fun hashCode(): Int {
    var result = t.hashCode()
    result = 31 * result + data.contentHashCode()
    return result
  }

  override fun toString(): String = "OdeState(t=$t, values=${data.contentToString()})"
}

/**
 * Immutable second-order mechanical state snapshot `(t, q, v)` with defensive array ownership.
 *
 * Negative zero timestamps (`-0.0`) are canonicalized to `+0.0`.
 */
class MechanicalState(
  t: Double,
  position: DoubleArray,
  velocity: DoubleArray,
) {
  val t: Double = MathTolerances.canonicalizeZero(MathTolerances.requireFinite(t, "t"))
  private val qData: DoubleArray = position.copyOf()
  private val vData: DoubleArray = velocity.copyOf()

  init {
    require(qData.isNotEmpty()) { "MechanicalState position must not be empty" }
    require(qData.size == vData.size) {
      "MechanicalState velocity length (${vData.size}) must match position length (${qData.size})"
    }
  }

  val dimension: Int
    get() = qData.size

  fun positionAt(index: Int): Double = qData[index]

  fun velocityAt(index: Int): Double = vData[index]

  /** Returns a defensive copy of the position vector `q`. */
  fun copyPosition(): DoubleArray = qData.copyOf()

  /** Returns a defensive copy of the velocity vector `v`. */
  fun copyVelocity(): DoubleArray = vData.copyOf()

  /** Copies the position vector `q` into [target]. */
  fun copyPositionInto(target: DoubleArray) {
    require(target.size == qData.size) {
      "target length (${target.size}) must match MechanicalState dimension (${qData.size})"
    }
    qData.copyInto(target)
  }

  /** Copies the velocity vector `v` into [target]. */
  fun copyVelocityInto(target: DoubleArray) {
    require(target.size == vData.size) {
      "target length (${target.size}) must match MechanicalState dimension (${vData.size})"
    }
    vData.copyInto(target)
  }

  /** Returns `true` iff [t], every position component, and every velocity component are finite. */
  fun isFinite(): Boolean {
    if (!t.isFinite()) return false
    for (q in qData) {
      if (!q.isFinite()) return false
    }
    for (v in vData) {
      if (!v.isFinite()) return false
    }
    return true
  }

  override fun equals(other: Any?): Boolean {
    if (this === other) return true
    if (other !is MechanicalState) return false
    return t == other.t && qData.contentEquals(other.qData) && vData.contentEquals(other.vData)
  }

  override fun hashCode(): Int {
    var result = t.hashCode()
    result = 31 * result + qData.contentHashCode()
    result = 31 * result + vData.contentHashCode()
    return result
  }

  override fun toString(): String =
    "MechanicalState(t=$t, q=${qData.contentToString()}, v=${vData.contentToString()})"
}

/**
 * Diagnostics reported by all ODE and symplectic integrators.
 *
 * All four step-size fields are **non-negative magnitudes** (`|h|`), equal to `+0.0` when
 * [acceptedSteps] is `0` (such as zero-span integrations).
 */
data class OdeStats(
  val acceptedSteps: Int,
  val rejectedSteps: Int,
  val rhsEvaluations: Long,
  val initialStepSizeUsed: Double,
  val lastStepSize: Double,
  val minAcceptedStepSize: Double,
  val maxAcceptedStepSize: Double,
  val lastEstimatedErrorNorm: Double? = null,
) {
  init {
    require(acceptedSteps >= 0) { "acceptedSteps must be >= 0, got $acceptedSteps" }
    require(rejectedSteps >= 0) { "rejectedSteps must be >= 0, got $rejectedSteps" }
    require(rhsEvaluations >= 0L) { "rhsEvaluations must be >= 0, got $rhsEvaluations" }
    MathTolerances.requireNonNegative(initialStepSizeUsed, "initialStepSizeUsed")
    MathTolerances.requireNonNegative(lastStepSize, "lastStepSize")
    MathTolerances.requireNonNegative(minAcceptedStepSize, "minAcceptedStepSize")
    MathTolerances.requireNonNegative(maxAcceptedStepSize, "maxAcceptedStepSize")
    if (lastEstimatedErrorNorm != null) {
      MathTolerances.requireNonNegative(lastEstimatedErrorNorm, "lastEstimatedErrorNorm")
    }
  }
}

/**
 * Immutable first-order ODE trajectory with deep defensive ownership of all timestamps and states.
 *
 * Raw internal arrays are never exposed.
 */
class OdeTrajectory(
  times: DoubleArray,
  states: Array<DoubleArray>,
) {
  private val timesData: DoubleArray = DoubleArray(times.size) { index ->
    MathTolerances.canonicalizeZero(MathTolerances.requireFinite(times[index], "times[$index]"))
  }
  private val statesData: Array<DoubleArray> = Array(states.size) { index -> states[index].copyOf() }

  init {
    require(timesData.isNotEmpty()) { "OdeTrajectory must contain at least one sample" }
    require(timesData.size == statesData.size) {
      "times length (${timesData.size}) must match states length (${statesData.size})"
    }
    val dim = statesData[0].size
    require(dim > 0) { "OdeTrajectory state dimension must be > 0" }
    for (i in 1 until statesData.size) {
      require(statesData[i].size == dim) {
        "states[$i] length (${statesData[i].size}) must match dimension ($dim)"
      }
    }
  }

  val sampleCount: Int
    get() = timesData.size

  val dimension: Int
    get() = statesData[0].size

  fun timeAt(index: Int): Double = timesData[index]

  /** Returns a defensive copy of all timestamps. */
  fun copyTimes(): DoubleArray = timesData.copyOf()

  /** Copies all timestamps into [target]. */
  fun copyTimesInto(target: DoubleArray) {
    require(target.size == timesData.size) {
      "target length (${target.size}) must match sampleCount (${timesData.size})"
    }
    timesData.copyInto(target)
  }

  /** Returns an immutable copy of the state at [index]. */
  fun stateAt(index: Int): OdeState = OdeState(timesData[index], statesData[index])

  /** Copies the state vector at [index] into [target]. */
  fun copyStateInto(index: Int, target: DoubleArray) {
    val row = statesData[index]
    require(target.size == row.size) {
      "target length (${target.size}) must match dimension (${row.size})"
    }
    row.copyInto(target)
  }

  /** Returns a defensive copy of state component [componentIndex] across all samples. */
  fun copyComponent(componentIndex: Int): DoubleArray {
    require(componentIndex in 0 until dimension) {
      "componentIndex ($componentIndex) out of bounds [0, $dimension)"
    }
    return DoubleArray(timesData.size) { i -> statesData[i][componentIndex] }
  }

  /** Returns the final sample as an [OdeState]. */
  fun finalState(): OdeState = stateAt(sampleCount - 1)

  override fun equals(other: Any?): Boolean {
    if (this === other) return true
    if (other !is OdeTrajectory) return false
    if (!timesData.contentEquals(other.timesData)) return false
    if (statesData.size != other.statesData.size) return false
    for (i in statesData.indices) {
      if (!statesData[i].contentEquals(other.statesData[i])) return false
    }
    return true
  }

  override fun hashCode(): Int {
    var result = timesData.contentHashCode()
    for (row in statesData) {
      result = 31 * result + row.contentHashCode()
    }
    return result
  }

  override fun toString(): String =
    "OdeTrajectory(sampleCount=$sampleCount, dimension=$dimension, t0=${timesData.first()}, tEnd=${timesData.last()})"
}

/**
 * Immutable second-order mechanical trajectory with deep defensive ownership of all arrays.
 *
 * Raw internal arrays are never exposed.
 */
class MechanicalTrajectory(
  times: DoubleArray,
  positions: Array<DoubleArray>,
  velocities: Array<DoubleArray>,
) {
  private val timesData: DoubleArray = DoubleArray(times.size) { index ->
    MathTolerances.canonicalizeZero(MathTolerances.requireFinite(times[index], "times[$index]"))
  }
  private val positionsData: Array<DoubleArray> = Array(positions.size) { index -> positions[index].copyOf() }
  private val velocitiesData: Array<DoubleArray> = Array(velocities.size) { index -> velocities[index].copyOf() }

  init {
    require(timesData.isNotEmpty()) { "MechanicalTrajectory must contain at least one sample" }
    require(timesData.size == positionsData.size && timesData.size == velocitiesData.size) {
      "times (${timesData.size}), positions (${positionsData.size}), and velocities (${velocitiesData.size}) lengths must match"
    }
    val dim = positionsData[0].size
    require(dim > 0) { "MechanicalTrajectory state dimension must be > 0" }
    for (i in positionsData.indices) {
      require(positionsData[i].size == dim) {
        "positions[$i] length (${positionsData[i].size}) must match dimension ($dim)"
      }
      require(velocitiesData[i].size == dim) {
        "velocities[$i] length (${velocitiesData[i].size}) must match dimension ($dim)"
      }
    }
  }

  val sampleCount: Int
    get() = timesData.size

  val dimension: Int
    get() = positionsData[0].size

  fun timeAt(index: Int): Double = timesData[index]

  /** Returns a defensive copy of all timestamps. */
  fun copyTimes(): DoubleArray = timesData.copyOf()

  /** Copies all timestamps into [target]. */
  fun copyTimesInto(target: DoubleArray) {
    require(target.size == timesData.size) {
      "target length (${target.size}) must match sampleCount (${timesData.size})"
    }
    timesData.copyInto(target)
  }

  /** Returns an immutable copy of the mechanical state at [index]. */
  fun stateAt(index: Int): MechanicalState =
    MechanicalState(timesData[index], positionsData[index], velocitiesData[index])

  /** Copies the position vector at [index] into [target]. */
  fun copyPositionInto(index: Int, target: DoubleArray) {
    val row = positionsData[index]
    require(target.size == row.size) {
      "target length (${target.size}) must match dimension (${row.size})"
    }
    row.copyInto(target)
  }

  /** Copies the velocity vector at [index] into [target]. */
  fun copyVelocityInto(index: Int, target: DoubleArray) {
    val row = velocitiesData[index]
    require(target.size == row.size) {
      "target length (${target.size}) must match dimension (${row.size})"
    }
    row.copyInto(target)
  }

  /** Returns the final sample as a [MechanicalState]. */
  fun finalState(): MechanicalState = stateAt(sampleCount - 1)

  override fun equals(other: Any?): Boolean {
    if (this === other) return true
    if (other !is MechanicalTrajectory) return false
    if (!timesData.contentEquals(other.timesData)) return false
    if (positionsData.size != other.positionsData.size) return false
    for (i in positionsData.indices) {
      if (!positionsData[i].contentEquals(other.positionsData[i])) return false
      if (!velocitiesData[i].contentEquals(other.velocitiesData[i])) return false
    }
    return true
  }

  override fun hashCode(): Int {
    var result = timesData.contentHashCode()
    for (i in positionsData.indices) {
      result = 31 * result + positionsData[i].contentHashCode()
      result = 31 * result + velocitiesData[i].contentHashCode()
    }
    return result
  }

  override fun toString(): String =
    "MechanicalTrajectory(sampleCount=$sampleCount, dimension=$dimension, t0=${timesData.first()}, tEnd=${timesData.last()})"
}

/** Configuration for fixed-step integrators. */
data class OdeStepConfig(
  val stepCount: Int,
  val recordTrajectory: Boolean = true,
) {
  init {
    require(stepCount >= 1) { "stepCount must be >= 1, got $stepCount" }
  }
}

/** Configuration for substepped fixed-step integrators backed by [StabilityDiagnostics.safeSubstepCount]. */
data class SubstepConfig(
  val outerStepCount: Int,
  val maxAdvancePerSubstep: Double,
  val maxSubstepsPerStep: Int = 1_000_000,
  val recordTrajectory: Boolean = true,
) {
  init {
    require(outerStepCount >= 1) { "outerStepCount must be >= 1, got $outerStepCount" }
    MathTolerances.requirePositive(maxAdvancePerSubstep, "maxAdvancePerSubstep")
    require(maxSubstepsPerStep >= 1) { "maxSubstepsPerStep must be >= 1, got $maxSubstepsPerStep" }
  }
}

/** Configuration for the adaptive Dormand–Prince 5(4) FSAL solver. */
data class AdaptiveOdeConfig(
  val absTol: Double = 1e-9,
  val relTol: Double = 1e-6,
  val initialStepSize: Double? = null,
  val minStepSize: Double = 0.0,
  val maxStepSize: Double = Double.MAX_VALUE,
  val safetyFactor: Double = 0.9,
  val minShrinkFactor: Double = 0.2,
  val maxGrowthFactor: Double = 5.0,
  val maxSteps: Int = 100_000,
  val maxAttempts: Int = 200_000,
  val recordTrajectory: Boolean = true,
  val buildDenseOutput: Boolean = false,
) {
  init {
    MathTolerances.requireNonNegative(absTol, "absTol")
    MathTolerances.requireNonNegative(relTol, "relTol")
    if (initialStepSize != null) {
      MathTolerances.requirePositive(initialStepSize, "initialStepSize")
    }
    MathTolerances.requireNonNegative(minStepSize, "minStepSize")
    MathTolerances.requirePositive(maxStepSize, "maxStepSize")
    require(minStepSize <= maxStepSize) {
      "minStepSize ($minStepSize) must be <= maxStepSize ($maxStepSize)"
    }
    require(safetyFactor.isFinite() && safetyFactor > 0.0 && safetyFactor < 1.0) {
      "safetyFactor must be in (0, 1), got $safetyFactor"
    }
    require(minShrinkFactor.isFinite() && minShrinkFactor > 0.0 && minShrinkFactor < 1.0) {
      "minShrinkFactor must be in (0, 1), got $minShrinkFactor"
    }
    require(maxGrowthFactor.isFinite() && maxGrowthFactor >= 1.0) {
      "maxGrowthFactor must be finite and >= 1.0, got $maxGrowthFactor"
    }
    require(maxSteps >= 1) { "maxSteps must be >= 1, got $maxSteps" }
    require(maxAttempts >= maxSteps) {
      "maxAttempts ($maxAttempts) must be >= maxSteps ($maxSteps)"
    }
  }
}

/**
 * Deeply immutable Hairer–Nørsett–Wanner order-4 `C¹` dense-output segment on `[tStart, tEnd]`
 * (or `[tEnd, tStart]` for backward integration).
 *
 * Every supplied coefficient and endpoint array is copied defensively at construction.
 */
class DenseOutputSegment(
  tStart: Double,
  tEnd: Double,
  r1: DoubleArray,
  r2: DoubleArray,
  r3: DoubleArray,
  r4: DoubleArray,
  r5: DoubleArray,
  yEnd: DoubleArray,
) {
  val tStart: Double = MathTolerances.canonicalizeZero(MathTolerances.requireFinite(tStart, "tStart"))
  val tEnd: Double = MathTolerances.canonicalizeZero(MathTolerances.requireFinite(tEnd, "tEnd"))

  private val r1Data: DoubleArray = r1.copyOf()
  private val r2Data: DoubleArray = r2.copyOf()
  private val r3Data: DoubleArray = r3.copyOf()
  private val r4Data: DoubleArray = r4.copyOf()
  private val r5Data: DoubleArray = r5.copyOf()
  private val yEndData: DoubleArray = yEnd.copyOf()

  init {
    require(this.tStart != this.tEnd) { "DenseOutputSegment requires tStart != tEnd, got ${this.tStart}" }
    val dim = r1Data.size
    require(dim > 0) { "DenseOutputSegment dimension must be > 0" }
    require(
      r2Data.size == dim &&
        r3Data.size == dim &&
        r4Data.size == dim &&
        r5Data.size == dim &&
        yEndData.size == dim,
    ) {
      "All DenseOutputSegment coefficient and endpoint arrays must share length $dim"
    }
  }

  val dimension: Int
    get() = r1Data.size

  val isForward: Boolean
    get() = tEnd > tStart

  val stepSize: Double
    get() = abs(tEnd - tStart)

  /** Returns `true` iff [t] is finite and inside this segment's closed time interval. */
  fun contains(t: Double): Boolean {
    if (!t.isFinite()) return false
    return if (isForward) t in tStart..tEnd else t in tEnd..tStart
  }

  /** Returns a defensive copy of the segment start state (`r1`). */
  fun copyStartState(): DoubleArray = r1Data.copyOf()

  /** Returns a defensive copy of the segment end state (`yEnd`). */
  fun copyEndState(): DoubleArray = yEndData.copyOf()

  /**
   * Evaluates the quartic dense-output polynomial at [t] directly into [out] with zero heap
   * allocations. Exact endpoints return stored `r1` / `yEnd` verbatim.
   */
  fun evaluateInto(t: Double, out: DoubleArray) {
    require(out.size == r1Data.size) {
      "out length (${out.size}) must match segment dimension (${r1Data.size})"
    }
    require(t.isFinite()) { "t must be finite, got $t" }
    val tNorm = MathTolerances.canonicalizeZero(t)
    require(contains(tNorm)) { "t=$tNorm is outside segment interval [$tStart, $tEnd]" }
    if (tNorm == tStart) {
      r1Data.copyInto(out)
      return
    }
    if (tNorm == tEnd) {
      yEndData.copyInto(out)
      return
    }
    val h = tEnd - tStart
    val theta = (tNorm - tStart) / h
    val theta1 = 1.0 - theta
    for (i in out.indices) {
      out[i] = r1Data[i] + theta * (r2Data[i] + theta1 * (r3Data[i] + theta * (r4Data[i] + theta1 * r5Data[i])))
    }
  }

  /** Safely evaluates this segment at [t] and returns a typed [AnalysisResult]. */
  fun evaluate(t: Double): AnalysisResult<OdeState> {
    if (!t.isFinite()) {
      return AnalysisResult.Err(AnalysisFailure.NonFiniteInput("Query time must be finite, got $t"))
    }
    val tNorm = MathTolerances.canonicalizeZero(t)
    if (!contains(tNorm)) {
      return AnalysisResult.Err(
        AnalysisFailure.DomainError("Query time $tNorm is outside segment interval [$tStart, $tEnd]"),
      )
    }
    val buffer = DoubleArray(r1Data.size)
    evaluateInto(tNorm, buffer)
    for (v in buffer) {
      if (!v.isFinite()) {
        return AnalysisResult.Err(
          AnalysisFailure.NonFiniteOutput("Dense output produced non-finite state at t=$tNorm"),
        )
      }
    }
    return AnalysisResult.Ok(OdeState(tNorm, buffer))
  }
}

/**
 * Deeply immutable piecewise continuous representation of an adaptive ODE solution over
 * `[tStart, tEnd]` (or `[tEnd, tStart]` for backward integration).
 */
class OdeDenseOutput(
  tStart: Double,
  tEnd: Double,
  anchorState: DoubleArray,
  segments: List<DenseOutputSegment>,
) {
  val tStart: Double = MathTolerances.canonicalizeZero(MathTolerances.requireFinite(tStart, "tStart"))
  val tEnd: Double = MathTolerances.canonicalizeZero(MathTolerances.requireFinite(tEnd, "tEnd"))

  private val anchorData: DoubleArray = anchorState.copyOf()
  private val segmentList: List<DenseOutputSegment> = segments.toList()

  init {
    require(anchorData.isNotEmpty()) { "OdeDenseOutput anchorState must not be empty" }
    val dim = anchorData.size
    if (this.tStart == this.tEnd) {
      require(segmentList.isEmpty()) { "Zero-span OdeDenseOutput must have zero segments" }
    } else {
      require(segmentList.isNotEmpty()) { "Non-zero-span OdeDenseOutput must contain at least one segment" }
      val forward = this.tEnd > this.tStart
      require(segmentList.first().tStart == this.tStart) {
        "First segment tStart (${segmentList.first().tStart}) must match tStart (${this.tStart})"
      }
      require(segmentList.last().tEnd == this.tEnd) {
        "Last segment tEnd (${segmentList.last().tEnd}) must match tEnd (${this.tEnd})"
      }
      for (i in segmentList.indices) {
        val seg = segmentList[i]
        require(seg.dimension == dim) {
          "Segment $i dimension (${seg.dimension}) must match anchor dimension ($dim)"
        }
        require(seg.isForward == forward) {
          "Segment $i direction (${seg.isForward}) must match overall direction ($forward)"
        }
        if (i > 0) {
          val prev = segmentList[i - 1]
          require(prev.tEnd == seg.tStart) {
            "Segments are not contiguous between index ${i - 1} (tEnd=${prev.tEnd}) and $i (tStart=${seg.tStart})"
          }
        }
      }
    }
  }

  val dimension: Int
    get() = anchorData.size

  val segmentCount: Int
    get() = segmentList.size

  val isZeroSpan: Boolean
    get() = tStart == tEnd

  val isForward: Boolean
    get() = tEnd >= tStart

  /** Returns the immutable [DenseOutputSegment] at [index]. */
  fun segmentAt(index: Int): DenseOutputSegment = segmentList[index]

  /** Returns a defensive copy of the anchor state at [tStart]. */
  fun copyAnchorState(): DoubleArray = anchorData.copyOf()

  /** Returns `true` iff [t] is finite and inside the closed integration interval. */
  fun contains(t: Double): Boolean {
    if (!t.isFinite()) return false
    return if (isForward) t in tStart..tEnd else t in tEnd..tStart
  }

  /** Evaluates the dense output at [t] directly into [out] without heap allocations. */
  fun evaluateInto(t: Double, out: DoubleArray) {
    require(out.size == anchorData.size) {
      "out length (${out.size}) must match dimension (${anchorData.size})"
    }
    require(t.isFinite()) { "Query time must be finite, got $t" }
    val tNorm = MathTolerances.canonicalizeZero(t)
    require(contains(tNorm)) { "Query time $tNorm is outside [$tStart, $tEnd]" }
    if (isZeroSpan) {
      anchorData.copyInto(out)
      return
    }
    val idx = findSegmentIndex(tNorm)
    segmentList[idx].evaluateInto(tNorm, out)
  }

  /** Safely evaluates the dense output at [t] and returns a typed [AnalysisResult]. */
  fun evaluate(t: Double): AnalysisResult<OdeState> {
    if (!t.isFinite()) {
      return AnalysisResult.Err(AnalysisFailure.NonFiniteInput("Query time must be finite, got $t"))
    }
    val tNorm = MathTolerances.canonicalizeZero(t)
    if (!contains(tNorm)) {
      return AnalysisResult.Err(
        AnalysisFailure.DomainError("Query time $tNorm is outside [$tStart, $tEnd]"),
      )
    }
    if (isZeroSpan) {
      for (v in anchorData) {
        if (!v.isFinite()) {
          return AnalysisResult.Err(
            AnalysisFailure.NonFiniteOutput("Dense output anchor state contains non-finite value"),
          )
        }
      }
      return AnalysisResult.Ok(OdeState(tNorm, anchorData))
    }
    return segmentList[findSegmentIndex(tNorm)].evaluate(tNorm)
  }

  /**
   * Samples the dense output at [queryTimes] with strict validation precedence:
   * 1. Empty array -> [AnalysisFailure.InvalidInput]
   * 2. Any non-finite time -> [AnalysisFailure.NonFiniteInput]
   * 3. Any time outside the closed interval -> [AnalysisFailure.DomainError]
   * 4. `size >= 2` on a zero-span solution or non-strictly-monotone / duplicate times -> [AnalysisFailure.InvalidInput]
   */
  fun sampleAt(queryTimes: DoubleArray): AnalysisResult<OdeTrajectory> {
    if (queryTimes.isEmpty()) {
      return AnalysisResult.Err(AnalysisFailure.InvalidInput("queryTimes must not be empty"))
    }
    for (i in queryTimes.indices) {
      if (!queryTimes[i].isFinite()) {
        return AnalysisResult.Err(
          AnalysisFailure.NonFiniteInput("queryTimes[$i] must be finite, got ${queryTimes[i]}"),
        )
      }
    }
    val normalized = DoubleArray(queryTimes.size) { i -> MathTolerances.canonicalizeZero(queryTimes[i]) }
    for (i in normalized.indices) {
      if (!contains(normalized[i])) {
        return AnalysisResult.Err(
          AnalysisFailure.DomainError("queryTimes[$i]=${normalized[i]} is outside [$tStart, $tEnd]"),
        )
      }
    }
    if (normalized.size >= 2) {
      if (isZeroSpan) {
        return AnalysisResult.Err(
          AnalysisFailure.InvalidInput("Zero-span dense output supports only a single query time"),
        )
      }
      for (i in 1 until normalized.size) {
        val prev = normalized[i - 1]
        val curr = normalized[i]
        val monotone = if (isForward) curr > prev else curr < prev
        if (!monotone) {
          return AnalysisResult.Err(
            AnalysisFailure.InvalidInput(
              "queryTimes must be strictly monotone in integration direction (index ${i - 1}=$prev, index $i=$curr)",
            ),
          )
        }
      }
    }

    val states = Array(normalized.size) { DoubleArray(dimension) }
    for (i in normalized.indices) {
      val t = normalized[i]
      if (isZeroSpan) {
        anchorData.copyInto(states[i])
      } else {
        segmentList[findSegmentIndex(t)].evaluateInto(t, states[i])
      }
      for (v in states[i]) {
        if (!v.isFinite()) {
          return AnalysisResult.Err(
            AnalysisFailure.NonFiniteOutput("Dense output produced non-finite value at t=$t"),
          )
        }
      }
    }
    return AnalysisResult.Ok(OdeTrajectory(normalized, states))
  }

  /**
   * Samples the dense output on a uniform grid of [sampleCount] points spanning `[tStart, tEnd]`.
   *
   * Zero-span solutions accept only `sampleCount == 1`. Non-zero-span solutions require
   * `sampleCount >= 2` and fail with [AnalysisFailure.LimitExceeded] if floating-point grid
   * spacing collapses.
   */
  fun sampleUniform(sampleCount: Int): AnalysisResult<OdeTrajectory> {
    if (isZeroSpan) {
      if (sampleCount != 1) {
        return AnalysisResult.Err(
          AnalysisFailure.InvalidInput("Zero-span dense output requires sampleCount == 1, got $sampleCount"),
        )
      }
      return sampleAt(doubleArrayOf(tStart))
    }
    if (sampleCount < 2) {
      return AnalysisResult.Err(
        AnalysisFailure.InvalidInput("sampleCount must be >= 2 for non-zero span, got $sampleCount"),
      )
    }
    val span = tEnd - tStart
    val denom = (sampleCount - 1).toDouble()
    val times = DoubleArray(sampleCount)
    times[0] = tStart
    times[sampleCount - 1] = tEnd
    for (i in 1 until sampleCount - 1) {
      val t = MathTolerances.canonicalizeZero(tStart + (i.toDouble() / denom) * span)
      // Guard against rounding outside the closed interval near tEnd.
      times[i] = if (isForward) t.coerceIn(tStart, tEnd) else t.coerceIn(tEnd, tStart)
    }
    for (i in 1 until sampleCount) {
      val ok = if (isForward) times[i] > times[i - 1] else times[i] < times[i - 1]
      if (!ok) {
        return AnalysisResult.Err(
          AnalysisFailure.LimitExceeded(
            "Uniform dense-output grid collapsed between indices ${i - 1} (${times[i - 1]}) and $i (${times[i]})",
          ),
        )
      }
    }
    return sampleAt(times)
  }

  private fun findSegmentIndex(t: Double): Int {
    if (t == tStart) return 0
    if (t == tEnd) return segmentList.lastIndex
    var lo = 0
    var hi = segmentList.lastIndex
    while (lo <= hi) {
      val mid = (lo + hi) ushr 1
      val seg = segmentList[mid]
      if (isForward) {
        when {
          t < seg.tStart -> hi = mid - 1
          t > seg.tEnd -> lo = mid + 1
          else -> return mid
        }
      } else {
        when {
          t > seg.tStart -> hi = mid - 1
          t < seg.tEnd -> lo = mid + 1
          else -> return mid
        }
      }
    }
    return segmentList.lastIndex
  }
}

/** Result returned by first-order ODE solvers. */
data class OdeIntegrationResult(
  val finalState: OdeState,
  val stats: OdeStats,
  val trajectory: OdeTrajectory? = null,
  val denseOutput: OdeDenseOutput? = null,
)

/** Result returned by second-order symplectic integrators. */
data class SymplecticIntegrationResult(
  val finalState: MechanicalState,
  val stats: OdeStats,
  val trajectory: MechanicalTrajectory? = null,
)

internal fun isAllFinite(values: DoubleArray): Boolean {
  for (v in values) {
    if (!v.isFinite()) return false
  }
  return true
}

internal fun validateOdeInputs(
  t0: Double,
  y0: DoubleArray,
  tEnd: Double,
): AnalysisResult<Pair<Double, Double>> {
  if (!t0.isFinite()) {
    return AnalysisResult.Err(AnalysisFailure.NonFiniteInput("t0 must be finite, got $t0"))
  }
  if (!tEnd.isFinite()) {
    return AnalysisResult.Err(AnalysisFailure.NonFiniteInput("tEnd must be finite, got $tEnd"))
  }
  if (y0.isEmpty()) {
    return AnalysisResult.Err(AnalysisFailure.InvalidInput("y0 must not be empty"))
  }
  for (i in y0.indices) {
    if (!y0[i].isFinite()) {
      return AnalysisResult.Err(AnalysisFailure.NonFiniteInput("y0[$i] must be finite, got ${y0[i]}"))
    }
  }
  return AnalysisResult.Ok(MathTolerances.canonicalizeZero(t0) to MathTolerances.canonicalizeZero(tEnd))
}
