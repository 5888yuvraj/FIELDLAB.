package com.example.physics.acoustics

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.sqrt

/**
 * Pure Kotlin standalone engine evaluating the causal generalized multi-relaxation bulk-modulus
 * model for linear 1D acoustics.
 *
 * **Conventions (consistent with FieldLab Stages 6R–6U):**
 * - Time-harmonic dependence: `e^{+j ω t}`
 * - Forward-propagating plane wave: `e^{-j k* x}` with `k*(ω) = ω / c_p(ω) − j α(ω)`
 * - Angular frequency: `ω = 2π f` (`f >= 0 Hz`)
 *
 * **Governing equations:**
 * ```
 * K₀      = ρ · c₀²
 * m(ω)    = 1 + Σᵢ Δᵢ · [ (ωτᵢ)² / (1 + (ωτᵢ)²) + j (ωτᵢ) / (1 + (ωτᵢ)²) ]
 * K*(ω)   = K₀ · m(ω)
 * Z*(ω)   = √(ρ · K*(ω)) = Z₀ · √m(ω)
 * k*(ω)   = ω · √(ρ / K*(ω)) = (ω / c₀) / √m(ω)
 * α(ω)    = −Im(k*(ω))
 * c_p(ω)  = ω / Re(k*(ω))     (exact limit c₀ at f = 0 Hz)
 * ```
 *
 * **Numerical method & branch selection:**
 * - For each mechanism with `ωτᵢ`:
 *   - Overflow in `ωτᵢ` is prevented by detecting `τᵢ >= 1 && ω > Double.MAX_VALUE / τᵢ` and
 *     evaluating the exact asymptotic branch `Re = 1`, `Im = (1/ω)/τᵢ`.
 *   - For finite `x = ωτᵢ > 1`, the reciprocal form `u = 1/x`, `Re = 1/(1 + u²)`,
 *     `Im = u/(1 + u²)` prevents overflow in `x²`.
 *   - For `0 ≤ x ≤ 1`, the direct form `Re = x²/(1 + x²)`, `Im = x/(1 + x²)` is used.
 * - Because passive mechanisms (`Δᵢ >= 0`, `τᵢ > 0`) place `m(ω)` strictly in the closed first
 *   quadrant (`Re(m) >= 1`, `Im(m) >= 0`), the principal square root `s = s_r + j s_i = √m`
 *   satisfies `s_r >= 1 > 0` and `0 <= s_i < s_r`:
 *   - `s_r = √((|m| + m_r) / 2)` (overflow-safe scaling for extreme `|m|`)
 *   - `s_i = 0.5 · (m_i / s_r)` (cancellation-free even for arbitrarily small `m_i`)
 * - The impedance `Z* = Z₀ · (s_r + j s_i)` guarantees `Re(Z*) > 0` and `Im(Z*) >= 0` without
 *   forming the potentially overflowing product `ρ · K*`.
 * - The reciprocal `q = 1 / s` uses Smith's ratio form `r = s_i / s_r ∈ [0, 1)`,
 *   `d = s_r + s_i · r >= 1`, `q_r = 1 / d > 0`, `q_i = −r / d <= 0`, guaranteeing `Re(k*) > 0`,
 *   `Im(k*) <= 0`, and `α = −Im(k*) >= 0` for all representable positive frequencies.
 * - Non-representable overflows or underflows (e.g., `Re(k*)` underflowing to `0.0` at positive
 *   frequency, or `c_p`, `Z*`, `K*` becoming non-finite) throw [IllegalArgumentException] rather
 *   than silently clamping.
 *
 * **Causal link (attenuation & dispersion):**
 * Unlike Stage 6U's phenomenological power-law model (constant real `c` and `Z`), each Debye
 * relaxation term has a single pole at `ω = +j / τᵢ` (upper half-plane under `e^{+jωt}`), so
 * `K*(ω)` is analytic in the closed lower half-plane and obeys subtracted Kramers–Kronig
 * dispersion relations. Attenuation (`α > 0`) and normal phase-velocity dispersion (`c₀ < c_p < c_∞`)
 * are therefore inextricably coupled.
 *
 * **Integration status:** Standalone Stage 6W engine; not yet wired into the layered
 * transfer-matrix solver (`AcousticInterfaceAnalysis`).
 */
object AcousticRelaxationAnalysis {

  private const val TWO_PI: Double = 2.0 * PI
  private const val MAX_FREQUENCY_FOR_OMEGA: Double = Double.MAX_VALUE / TWO_PI

  /**
   * Evaluates the causal multi-relaxation acoustic response of [material] at [frequencyHz] and
   * returns an immutable [AcousticRelaxationSample].
   */
  fun evaluate(
    material: AcousticRelaxationMaterial,
    frequencyHz: Double,
  ): AcousticRelaxationSample {
    val buffer = AcousticRelaxationResultBuffer()
    evaluateInto(material, frequencyHz, buffer)
    return buffer.toSample()
  }

  /**
   * Evaluates the causal multi-relaxation acoustic response of [material] at [frequencyHz]
   * directly into caller-provided [out], performing **zero heap allocations**.
   *
   * On invalid input or non-representable derived result, throws [IllegalArgumentException]
   * before mutating [out].
   */
  fun evaluateInto(
    material: AcousticRelaxationMaterial,
    frequencyHz: Double,
    out: AcousticRelaxationResultBuffer,
  ) {
    require(frequencyHz.isFinite() && frequencyHz >= 0.0) {
      "frequencyHz must be finite and >= 0 Hz, got $frequencyHz"
    }
    require(frequencyHz <= MAX_FREQUENCY_FOR_OMEGA) {
      "frequencyHz ($frequencyHz Hz) causes angular frequency omega = 2*pi*f to overflow Double"
    }

    val omega = if (frequencyHz == 0.0) 0.0 else TWO_PI * frequencyHz
    require(omega.isFinite() && omega >= 0.0) {
      "derived angular frequency omega must be finite and >= 0 rad/s, got $omega"
    }

    val count = material.mechanismCount
    var sumRe = 0.0
    var sumIm = 0.0

    if (omega > 0.0) {
      for (i in 0 until count) {
        val delta = material.strengthAt(i)
        if (delta == 0.0) continue
        val tau = material.relaxationTimeAt(i)

        val termRe: Double
        val termIm: Double
        if (tau >= 1.0 && omega > Double.MAX_VALUE / tau) {
          // ωτ exceeds Double.MAX_VALUE: exact limit Re -> 1, Im -> 1 / (ωτ).
          termRe = 1.0
          termIm = (1.0 / omega) / tau
        } else {
          val x = omega * tau
          if (x == 0.0) {
            // Product underflowed below smallest positive Double subnormal.
            termRe = 0.0
            termIm = 0.0
          } else if (x > 1.0) {
            // Reciprocal form prevents overflow of x^2 for large representable x.
            val u = 1.0 / x
            val invDenom = 1.0 / (1.0 + u * u)
            termRe = invDenom
            termIm = u * invDenom
          } else {
            val invDenom = 1.0 / (1.0 + x * x)
            termRe = (x * x) * invDenom
            termIm = x * invDenom
          }
        }

        val dRe = delta * termRe
        val dIm = delta * termIm
        require(dRe.isFinite() && dIm.isFinite() && dRe >= 0.0 && dIm >= 0.0) {
          "relaxation contribution overflowed or became invalid for mechanism $i at f=$frequencyHz Hz"
        }
        sumRe += dRe
        sumIm += dIm
        require(sumRe.isFinite() && sumIm.isFinite()) {
          "accumulated normalized modulus overflowed at mechanism $i (f=$frequencyHz Hz)"
        }
      }
    }

    val mRe = 1.0 + sumRe
    val mIm = if (sumIm == 0.0) 0.0 else sumIm
    require(mRe.isFinite() && mRe >= 1.0 && mIm.isFinite() && mIm >= 0.0) {
      "normalized complex modulus m(ω) = ($mRe, $mIm) is invalid at f=$frequencyHz Hz"
    }

    val k0 = material.relaxedBulkModulusPa
    val kReal = k0 * mRe
    val kImag = if (mIm == 0.0) 0.0 else k0 * mIm
    require(kReal.isFinite() && kReal > 0.0 && kImag.isFinite() && kImag >= 0.0) {
      "complex bulk modulus K*(ω) = ($kReal, $kImag) Pa is not representable at f=$frequencyHz Hz"
    }

    // Principal first-quadrant square root s = sqrt(m) with Re(s) >= 1 and 0 <= Im(s) < Re(s).
    val sR: Double
    val sI: Double
    if (mIm == 0.0) {
      sR = sqrt(mRe)
      sI = 0.0
    } else {
      val absM = hypot(mRe, mIm)
      require(absM.isFinite() && absM >= mRe) {
        "normalized modulus magnitude |m(ω)| is not representable at f=$frequencyHz Hz: $absM"
      }
      sR = if (absM <= Double.MAX_VALUE * 0.5) {
        sqrt(0.5 * (absM + mRe))
      } else {
        sqrt(0.5 * absM + 0.5 * mRe)
      }
      // Cancellation-free imaginary component: sR >= 1 always, so 0.5 * (mIm / sR) never overflows.
      sI = 0.5 * (mIm / sR)
    }
    require(sR.isFinite() && sR >= 1.0 && sI.isFinite() && sI >= 0.0) {
      "square-root branch s = sqrt(m) = ($sR, $sI) is invalid at f=$frequencyHz Hz"
    }

    val z0 = material.relaxedCharacteristicImpedance
    val zReal = z0 * sR
    val zImag = if (sI == 0.0) 0.0 else z0 * sI
    require(zReal.isFinite() && zReal > 0.0 && zImag.isFinite() && zImag >= 0.0) {
      "complex characteristic impedance Z*(ω) = ($zReal, $zImag) Pa·s/m is not representable at f=$frequencyHz Hz"
    }

    val c0 = material.relaxedSoundSpeedMPerS
    val kWaveReal: Double
    val kWaveImag: Double
    val attenuation: Double
    val phaseVelocity: Double

    if (omega == 0.0) {
      kWaveReal = 0.0
      kWaveImag = 0.0
      attenuation = 0.0
      phaseVelocity = c0
    } else {
      val k0Wave = omega / c0
      require(k0Wave.isFinite() && k0Wave > 0.0) {
        "reference wavenumber ω / c₀ = $k0Wave rad/m is not representable at f=$frequencyHz Hz"
      }

      // Overflow-safe reciprocal q = 1 / s = (1 / d) - j (r / d), where r = sI / sR ∈ [0, 1).
      val r = sI / sR
      val d = sR + sI * r
      require(r.isFinite() && r >= 0.0 && d.isFinite() && d >= 1.0) {
        "reciprocal square-root factor became invalid at f=$frequencyHz Hz (r=$r, d=$d)"
      }
      val qR = 1.0 / d
      val qI = if (r == 0.0) 0.0 else -(r / d)
      require(qR.isFinite() && qR > 0.0 && qI.isFinite() && qI <= 0.0) {
        "reciprocal square-root q = ($qR, $qI) is invalid at f=$frequencyHz Hz"
      }

      kWaveReal = k0Wave * qR
      require(kWaveReal.isFinite() && kWaveReal > 0.0) {
        "derived Re(k*) = $kWaveReal rad/m is not representable (> 0) at f=$frequencyHz Hz"
      }

      val rawImag = k0Wave * qI
      require(rawImag.isFinite() && rawImag <= 0.0) {
        "derived Im(k*) = $rawImag rad/m is invalid (must be <= 0) at f=$frequencyHz Hz"
      }
      kWaveImag = if (rawImag == 0.0) 0.0 else rawImag

      val rawAlpha = if (kWaveImag == 0.0) 0.0 else -kWaveImag
      require(rawAlpha.isFinite() && rawAlpha >= 0.0) {
        "derived attenuation α = -Im(k*) = $rawAlpha Np/m is invalid at f=$frequencyHz Hz"
      }
      attenuation = rawAlpha

      phaseVelocity = omega / kWaveReal
      require(phaseVelocity.isFinite() && phaseVelocity > 0.0) {
        "derived phase velocity c_p = ω / Re(k*) = $phaseVelocity m/s is not representable at f=$frequencyHz Hz"
      }
    }

    // Commit atomically only after every derived value passes validation.
    out.frequencyHz = frequencyHz
    out.angularFrequencyRadS = omega
    out.normalizedModulusReal = mRe
    out.normalizedModulusImag = mIm
    out.bulkModulusReal = kReal
    out.bulkModulusImag = kImag
    out.impedanceReal = zReal
    out.impedanceImag = zImag
    out.wavenumberReal = kWaveReal
    out.wavenumberImag = kWaveImag
    out.attenuationNpPerM = attenuation
    out.phaseVelocityMPerS = phaseVelocity
  }

  /**
   * Executes a deterministic frequency sweep over [sweepParameters], reusing a single
   * [AcousticRelaxationResultBuffer] across all frequency points.
   */
  fun sweep(
    material: AcousticRelaxationMaterial,
    sweepParameters: AcousticFrequencySweepParameters,
  ): AcousticRelaxationSweepResult {
    val count = sweepParameters.sampleCount
    val fMin = sweepParameters.minFrequencyHz
    val fMax = sweepParameters.maxFrequencyHz
    val isLog = sweepParameters.spacing == AcousticFrequencySpacing.LOGARITHMIC
    val logMin = if (isLog) ln(fMin) else 0.0
    val logSpan = if (isLog) ln(fMax) - logMin else 0.0

    val buffer = AcousticRelaxationResultBuffer()
    val samples = ArrayList<AcousticRelaxationSample>(count)
    for (k in 0 until count) {
      val f = when {
        k == 0 -> fMin
        k == count - 1 -> fMax
        isLog -> exp(logMin + (k.toDouble() / (count - 1).toDouble()) * logSpan)
        else -> fMin + (k.toDouble() / (count - 1).toDouble()) * (fMax - fMin)
      }
      evaluateInto(material, f, buffer)
      samples.add(buffer.toSample())
    }
    return AcousticRelaxationSweepResult(
      material = material,
      sweepParameters = sweepParameters,
      samples = samples,
    )
  }
}
