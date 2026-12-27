package com.example.physics.math

import kotlin.math.cos
import kotlin.math.sin

/**
 * Explicit time-harmonic phasor sign convention.
 *
 * Core [Complex] arithmetic is strictly convention-neutral; only explicit phasor helpers interpret
 * this convention.
 */
enum class HarmonicConvention(
  val timeSign: Int,
  val forwardSpaceSign: Int,
) {
  /** Physics / quantum / optics convention: `x(t) = Re{ X * e^{-i ω t} }`, forward wave `e^{+i k x}`. */
  PHYSICS_E_MINUS_I_OMEGA_T(timeSign = -1, forwardSpaceSign = 1),

  /**
   * Engineering / AC / FIELDLAB acoustics convention: `x(t) = Re{ X * e^{+j ω t} }`, forward wave
   * `e^{-j k x}` (matches `acoustics.ComplexNumber` without altering or silently reinterpreting it).
   */
  ENGINEERING_E_PLUS_J_OMEGA_T(timeSign = 1, forwardSpaceSign = -1),
}

/**
 * Immutable complex phasor carrying an explicit [HarmonicConvention].
 *
 * Real signal evaluation is defined as `Re{ value * exp(i * convention.timeSign * omegaRadS * tSeconds) }`.
 */
data class Phasor(
  val value: Complex,
  val convention: HarmonicConvention,
) {
  /** Phasor magnitude `|value|` (overflow/underflow-safe via `hypot`). */
  val magnitude: Double get() = value.abs()

  /** Phasor phase angle `arg(value)` in `[-π, +π]` radians. */
  val phaseRad: Double get() = value.arg()

  /**
   * Evaluates the real time-domain signal `Re{ value * exp(i * s * omegaRadS * tSeconds) }`, where
   * `s = convention.timeSign`.
   */
  fun evaluateReal(omegaRadS: Double, tSeconds: Double): Double {
    val angle = convention.timeSign.toDouble() * omegaRadS * tSeconds
    return value.re * cos(angle) - value.im * sin(angle)
  }

  /**
   * Converts this phasor to [target] convention while preserving [evaluateReal] identically:
   * switching sign conventions conjugates [value] because `Re{ z } = Re{ conj(z) }`.
   */
  fun convertConvention(target: HarmonicConvention): Phasor =
    if (convention == target) this else Phasor(value.conj(), target)
}

/** Factory and checked conversion helpers for [Phasor]. */
object Phasors {
  /** Constructs a [Phasor] from polar form using an explicit [convention]. */
  fun fromPolar(
    magnitude: Double,
    phaseRad: Double,
    convention: HarmonicConvention,
  ): Phasor = Phasor(Complex.fromPolar(magnitude, phaseRad), convention)

  /** Checked polar construction rejecting negative or non-finite inputs. */
  fun tryFromPolar(
    magnitude: Double,
    phaseRad: Double,
    convention: HarmonicConvention,
  ): ComplexResult<Phasor> = when (val c = ComplexFunctions.tryFromPolar(magnitude, phaseRad)) {
    is ComplexResult.Err -> c
    is ComplexResult.Ok -> ComplexResult.Ok(Phasor(c.value, convention))
  }

  /**
   * Constructs a [Phasor] representing `amplitude * cos(omega * t + phaseRad)` under [convention].
   *
   * - Under [HarmonicConvention.ENGINEERING_E_PLUS_J_OMEGA_T] (`e^{+jωt}`): `X = amplitude * e^{+j * phaseRad}`.
   * - Under [HarmonicConvention.PHYSICS_E_MINUS_I_OMEGA_T] (`e^{-iωt}`): `X = amplitude * e^{-i * phaseRad}`.
   */
  fun tryFromCosine(
    amplitude: Double,
    phaseRad: Double,
    convention: HarmonicConvention,
  ): ComplexResult<Phasor> {
    if (!amplitude.isFinite() || !phaseRad.isFinite()) {
      return ComplexResult.Err(
        ComplexFailure.NonFiniteInput("amplitude ($amplitude) and phaseRad ($phaseRad) must be finite"),
      )
    }
    if (amplitude < 0.0) {
      return ComplexResult.Err(
        ComplexFailure.InvalidInput("amplitude must be >= 0.0, got $amplitude"),
      )
    }
    val signedPhase = convention.timeSign.toDouble() * phaseRad
    return ComplexResult.Ok(Phasor(Complex.fromPolar(amplitude, signedPhase), convention))
  }
}
