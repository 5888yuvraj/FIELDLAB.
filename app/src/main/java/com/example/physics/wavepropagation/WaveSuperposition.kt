package com.example.physics.wavepropagation

import kotlin.math.exp

/** Propagation direction of an individual traveling pulse along the 1D string axis. */
enum class WavePropagationDirection(val label: String, val symbol: String) {
  LEFT("Left", "←"),
  RIGHT("Right", "→"),
}

/**
 * Validated specification for a single traveling Gaussian pulse in SI units.
 *
 * Profile: `f(x) = A · exp(-(x - x₀)² / (2σ²))`, derivative: `f'(x) = -((x - x₀) / σ²) · f(x)`.
 * Initial velocity follows the exact d'Alembert traveling-wave relation:
 * - [WavePropagationDirection.RIGHT]: `v(x, 0) = -c · f'(x)`
 * - [WavePropagationDirection.LEFT]: `v(x, 0) = +c · f'(x)`
 *
 * Pure Kotlin: zero Android, AndroidX, or Compose dependencies.
 */
data class TravelingGaussianPulse(
  val amplitudeMeters: Double,
  val centerMeters: Double,
  val widthMeters: Double,
  val direction: WavePropagationDirection,
) {
  init {
    require(amplitudeMeters.isFinite()) {
      "amplitudeMeters must be finite (m), got $amplitudeMeters"
    }
    require(centerMeters.isFinite()) {
      "centerMeters must be finite (m), got $centerMeters"
    }
    require(widthMeters.isFinite() && widthMeters > 0.0) {
      "widthMeters must be finite and > 0 m, got $widthMeters"
    }
  }

  /**
   * Validates this pulse against the target string domain and spatial grid spacing `Δx`.
   */
  fun validateFor(parameters: WaveStringParameters) {
    val length = parameters.lengthMeters
    require(centerMeters > 0.0 && centerMeters < length) {
      "centerMeters ($centerMeters m) must lie strictly inside (0, $length m)"
    }
    val minWidth = MIN_PULSE_WIDTH_DX_RATIO * parameters.dx
    require(widthMeters >= minWidth) {
      "widthMeters ($widthMeters m) is under-resolved for dx=${parameters.dx} m (minimum $minWidth m)"
    }
    val c = parameters.waveSpeed
    require(c.isFinite() && c > 0.0) {
      "derived wave speed must be finite and > 0 m/s, got $c"
    }
  }

  /**
   * Builds a boundary-compatible [WaveInitialState] for this traveling Gaussian pulse using
   * method-of-images boundary completion:
   * - Fixed endpoint (`u = 0`): odd mirror image with opposite sign and opposite travel direction,
   *   enforcing exact `u = 0.0` and `v = 0.0` at the fixed wall.
   * - Free endpoint (`∂u/∂x = 0`): even mirror image with same sign and opposite travel direction,
   *   allowing genuine free-endpoint motion while satisfying `∂u/∂x = 0` and `∂v/∂x = 0`.
   *
   * Does not alter Stage 6L's `WaveInitialState.localizedGaussianPulse`.
   */
  fun toInitialState(parameters: WaveStringParameters): WaveInitialState {
    validateFor(parameters)

    val bc = parameters.boundaryConditions
    val n = parameters.gridPointCount
    val last = n - 1
    val dx = parameters.dx
    val length = parameters.lengthMeters
    val c = parameters.waveSpeed
    val invWidthSq = 1.0 / (widthMeters * widthMeters)
    val invTwoWidthSq = 0.5 * invWidthSq
    // dirSign = +1 for RIGHT (v = -c f'), -1 for LEFT (v = +c f').
    val dirSign = if (direction == WavePropagationDirection.RIGHT) 1.0 else -1.0

    val u = DoubleArray(n)
    val v = DoubleArray(n)

    val leftSign = if (bc.left == WaveEndCondition.FIXED) -1.0 else 1.0
    val rightSign = if (bc.right == WaveEndCondition.FIXED) -1.0 else 1.0

    for (i in 0 until n) {
      val x = i * dx

      // Primary traveling Gaussian centered at +centerMeters with travel direction dirSign.
      val dMain = x - centerMeters
      val fMain = amplitudeMeters * exp(-(dMain * dMain) * invTwoWidthSq)
      val fpMain = -dMain * invWidthSq * fMain
      var uVal = fMain
      var vVal = -dirSign * c * fpMain

      // Left boundary image centered at -centerMeters with opposite travel direction (-dirSign).
      val dLeft = x + centerMeters
      val fLeft = leftSign * amplitudeMeters * exp(-(dLeft * dLeft) * invTwoWidthSq)
      val fpLeft = -dLeft * invWidthSq * fLeft
      uVal += fLeft
      vVal += dirSign * c * fpLeft

      // Right boundary image centered at 2L - centerMeters with opposite travel direction (-dirSign).
      val dRight = x - (2.0 * length - centerMeters)
      val fRight = rightSign * amplitudeMeters * exp(-(dRight * dRight) * invTwoWidthSq)
      val fpRight = -dRight * invWidthSq * fRight
      uVal += fRight
      vVal += dirSign * c * fpRight

      require(uVal.isFinite() && vVal.isFinite()) {
        "Non-finite traveling pulse value at node $i (u=$uVal, v=$vVal)"
      }
      u[i] = uVal
      v[i] = vVal
    }

    if (bc.left == WaveEndCondition.FIXED) {
      u[0] = 0.0
      v[0] = 0.0
    }
    if (bc.right == WaveEndCondition.FIXED) {
      u[last] = 0.0
      v[last] = 0.0
    }

    val energy = computeWaveEnergy(
      linearDensityKgPerM = parameters.linearDensityKgPerM,
      tensionNewtons = parameters.tensionNewtons,
      dx = dx,
      displacement = u,
      velocity = v,
      boundaryConditions = bc,
    )
    require(energy.isFinite()) {
      "Initial mechanical energy overflowed for traveling Gaussian pulse: $energy"
    }

    return WaveInitialState(u, v, bc)
  }

  companion object {
    /** Minimum Gaussian width `σ` as a multiple of spatial grid spacing `Δx`. */
    const val MIN_PULSE_WIDTH_DX_RATIO: Double = 1.0
  }
}

/**
 * Pure Kotlin linear superposition utility combining `2..4` compatible [WaveInitialState] fields
 * into a single validated resultant initial state.
 */
object WaveSuperposition {
  const val MIN_COMPONENTS: Int = 2
  const val MAX_COMPONENTS: Int = 4

  /**
   * Combines [components] via pointwise algebraic addition of both displacement and velocity:
   * `u_total,i(0) = Σ u_j,i(0)`, `v_total,i(0) = Σ v_j,i(0)`.
   */
  fun combine(
    parameters: WaveStringParameters,
    components: List<WaveInitialState>,
  ): WaveInitialState {
    require(components.size in MIN_COMPONENTS..MAX_COMPONENTS) {
      "Component count must be in $MIN_COMPONENTS..$MAX_COMPONENTS, got ${components.size}"
    }

    val n = parameters.gridPointCount
    val bc = parameters.boundaryConditions

    for (j in components.indices) {
      val state = components[j]
      require(state.gridPointCount == n) {
        "Component $j gridPointCount (${state.gridPointCount}) does not match parameters ($n)"
      }
      require(state.boundaryConditions == bc) {
        "Component $j boundaryConditions (${state.boundaryConditions.label}) do not match parameters (${bc.label})"
      }
    }

    val uTotal = DoubleArray(n)
    val vTotal = DoubleArray(n)

    for (i in 0 until n) {
      var uSum = 0.0
      var vSum = 0.0
      for (j in components.indices) {
        val state = components[j]
        uSum += state.displacementAt(i)
        vSum += state.velocityAt(i)
        require(uSum.isFinite()) {
          "Non-finite displacement sum at node $i when adding component $j"
        }
        require(vSum.isFinite()) {
          "Non-finite velocity sum at node $i when adding component $j"
        }
      }
      uTotal[i] = uSum
      vTotal[i] = vSum
    }

    val last = n - 1
    if (bc.left == WaveEndCondition.FIXED) {
      uTotal[0] = 0.0
      vTotal[0] = 0.0
    }
    if (bc.right == WaveEndCondition.FIXED) {
      uTotal[last] = 0.0
      vTotal[last] = 0.0
    }

    val energy = computeWaveEnergy(
      linearDensityKgPerM = parameters.linearDensityKgPerM,
      tensionNewtons = parameters.tensionNewtons,
      dx = parameters.dx,
      displacement = uTotal,
      velocity = vTotal,
      boundaryConditions = bc,
    )
    require(energy.isFinite()) {
      "Resultant initial mechanical energy is non-finite: $energy"
    }

    return WaveInitialState(uTotal, vTotal, bc)
  }

  /** Vararg convenience overload delegating directly to [combine]. */
  fun combine(
    parameters: WaveStringParameters,
    vararg components: WaveInitialState,
  ): WaveInitialState = combine(parameters, components.toList())
}

/** Built-in Stage 6O wave interference experiment presets. */
enum class WaveInterferencePreset(val label: String) {
  CONSTRUCTIVE("Constructive"),
  DESTRUCTIVE("Destructive"),
  PARTIAL("Partial"),
  CUSTOM("Custom"),
}

/** Factory producing validated traveling pulse configurations for built-in interference presets. */
object WaveInterferencePresets {
  /**
   * Returns a default pulse configuration matching [preset] for [parameters].
   * All pulses are scaled safely inside `(0, L)` with widths respecting grid resolution.
   */
  fun pulsesFor(
    preset: WaveInterferencePreset,
    parameters: WaveStringParameters,
  ): List<TravelingGaussianPulse> {
    val len = parameters.lengthMeters
    val minSafeSigma = maxOf(0.05 * len, 1.5 * parameters.dx)
    val wideSigma = maxOf(0.06 * len, 1.8 * parameters.dx)
    val narrowSigma = maxOf(0.04 * len, 1.2 * parameters.dx)
    return when (preset) {
      WaveInterferencePreset.CONSTRUCTIVE -> listOf(
        TravelingGaussianPulse(
          amplitudeMeters = 0.04,
          centerMeters = 0.30 * len,
          widthMeters = minSafeSigma,
          direction = WavePropagationDirection.RIGHT,
        ),
        TravelingGaussianPulse(
          amplitudeMeters = 0.04,
          centerMeters = 0.70 * len,
          widthMeters = minSafeSigma,
          direction = WavePropagationDirection.LEFT,
        ),
      )

      WaveInterferencePreset.DESTRUCTIVE -> listOf(
        TravelingGaussianPulse(
          amplitudeMeters = 0.04,
          centerMeters = 0.30 * len,
          widthMeters = minSafeSigma,
          direction = WavePropagationDirection.RIGHT,
        ),
        TravelingGaussianPulse(
          amplitudeMeters = -0.04,
          centerMeters = 0.70 * len,
          widthMeters = minSafeSigma,
          direction = WavePropagationDirection.LEFT,
        ),
      )

      WaveInterferencePreset.PARTIAL -> listOf(
        TravelingGaussianPulse(
          amplitudeMeters = 0.05,
          centerMeters = 0.30 * len,
          widthMeters = wideSigma,
          direction = WavePropagationDirection.RIGHT,
        ),
        TravelingGaussianPulse(
          amplitudeMeters = -0.03,
          centerMeters = 0.70 * len,
          widthMeters = narrowSigma,
          direction = WavePropagationDirection.LEFT,
        ),
      )

      WaveInterferencePreset.CUSTOM -> listOf(
        TravelingGaussianPulse(
          amplitudeMeters = 0.04,
          centerMeters = 0.25 * len,
          widthMeters = minSafeSigma,
          direction = WavePropagationDirection.RIGHT,
        ),
        TravelingGaussianPulse(
          amplitudeMeters = 0.03,
          centerMeters = 0.75 * len,
          widthMeters = minSafeSigma,
          direction = WavePropagationDirection.LEFT,
        ),
      )
    }
  }
}
