package com.example.physics.acoustics

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure Kotlin coherent frequency-domain solver for dispersive, attenuating multilayer 1D acoustic
 * stacks composed of Stage 6W [AcousticRelaxationMaterial] layers.
 *
 * **Conventions (matching Stages 6R–6W):**
 * - Time-harmonic dependence: `e^{+j ω t}`
 * - Forward propagation factor: `e^{-j k* x}` with `k*(ω) = ω / c_p(ω) − j α(ω)` (`Im(k*) <= 0`)
 * - Layer `0` and layer `M − 1` act as semi-infinite reference media (no finite thickness used in
 *   propagation). Layers `1 .. M − 2` retain their exact physical thicknesses `L_i >= 0`.
 * - Every layer's complex properties `(K*, Z*, k*, α, c_p)` are computed exclusively by reusing
 *   [AcousticRelaxationAnalysis.evaluateInto] (no duplicated relaxation math).
 *
 * **Numerical method:**
 * Uses a normalized backward transfer matrix scaled by the real geometric-mean reference impedance
 * `Z_ref = √|Z_in*| · √|Z_out*|`:
 * - Relative complex impedances `z_i = Z_i* / Z_ref` and admittances `y_i = 1 / z_i` are computed
 *   via overflow-safe complex division (Smith's formula).
 * - Across each interior layer `i` with `θ_i = Re(k_i*) L_i` and `β_i = α_i L_i >= 0`, the factor
 *   `e^{β_i}` is factored analytically out of `cos(θ_i − j β_i)` and `sin(θ_i − j β_i)` using
 *   `e^{-2 β_i}` and accumulated into `logScale`, preventing overflow for arbitrarily thick or
 *   strongly attenuating layers.
 * - Both the initial exit state and every updated state vector `(p, v)` are renormalized when
 *   their norm leaves `[1e-6, 1e6]`, preventing overflow/underflow across extreme impedance contrasts.
 * - Transmitted amplitude `t` and energy transmission `T_E = (G_out / G_in) |t|²` use log-domain
 *   scaling whenever `|logScale|` or `G_out / G_in` leaves comfortable linear ranges.
 *
 * **Energy-flux accounting:**
 * Characteristic admittance is `Y* = 1 / Z* = G + j B` with `G = Re(1 / Z*) > 0` and `B = Im(1 / Z*) <= 0`.
 * - `R_E = |r|²`
 * - `T_E = (G_out / G_in) · |t|²`
 * - `A_E = 1 − R_E − T_E` (returned raw, never clamped)
 * - Exact incident/reflected flux cross-term (zero whenever the incident outer medium is lossless):
 *   `cross = 2 (B_in / G_in) Im(r)`
 * - Exact interior dissipation fraction (always `>= 0` for any passive stack):
 *   `interiorA_E = (1 − R_E + cross) − T_E`
 * Physically invalid negative `interiorA_E < -MAX_NEGATIVE_ABSORPTION_TOLERANCE` is rejected by
 * throwing [IllegalArgumentException]. For lossless incident media (`B_in == 0`), this enforces
 * `A_E >= -MAX_NEGATIVE_ABSORPTION_TOLERANCE` identically.
 */
object DispersiveLayeredAcousticAnalysis {

  private const val TWO_PI: Double = 2.0 * PI
  private const val RENORM_HIGH: Double = 1e6
  private const val RENORM_LOW: Double = 1e-6
  private const val LOG_SCALE_DIRECT_LIMIT: Double = 600.0

  /**
   * Evaluates steady-state reflection, transmission, energy accounting, and per-layer material
   * properties for [configuration] at [frequencyHz] and [incidenceDirection].
   */
  fun evaluate(
    configuration: DispersiveLayeredAcousticConfiguration,
    frequencyHz: Double,
    incidenceDirection: AcousticIncidenceDirection = AcousticIncidenceDirection.FROM_LEFT,
    workspace: DispersiveLayeredWorkspace = DispersiveLayeredWorkspace(configuration.layerCount),
  ): DispersiveLayeredFrequencySample {
    require(workspace.layerCount == configuration.layerCount) {
      "workspace layerCount (${workspace.layerCount}) must match configuration (${configuration.layerCount})"
    }
    return evaluateWithWorkspace(configuration, frequencyHz, incidenceDirection, workspace)
  }

  /**
   * Executes a deterministic frequency sweep across [sweepParameters], reusing a single
   * [DispersiveLayeredWorkspace] across all frequency points to avoid repeated material-buffer
   * allocations.
   *
   * Rejects invalid inputs or non-representable states atomically by throwing
   * [IllegalArgumentException] before returning any partial result.
   */
  fun sweep(
    configuration: DispersiveLayeredAcousticConfiguration,
    sweepParameters: AcousticFrequencySweepParameters,
    incidenceDirection: AcousticIncidenceDirection = AcousticIncidenceDirection.FROM_LEFT,
  ): DispersiveLayeredSweepResult {
    val count = sweepParameters.sampleCount
    val fMin = sweepParameters.minFrequencyHz
    val fMax = sweepParameters.maxFrequencyHz
    val isLog = sweepParameters.spacing == AcousticFrequencySpacing.LOGARITHMIC
    val logMin = if (isLog) ln(fMin) else 0.0
    val logSpan = if (isLog) ln(fMax) - logMin else 0.0

    val workspace = DispersiveLayeredWorkspace(configuration.layerCount)
    val samples = ArrayList<DispersiveLayeredFrequencySample>(count)
    var maxTrans: DispersiveLayeredFrequencySample? = null
    var minTrans: DispersiveLayeredFrequencySample? = null
    var maxAbsorb: DispersiveLayeredFrequencySample? = null
    var maxResidual = 0.0

    for (k in 0 until count) {
      val f = when {
        k == 0 -> fMin
        k == count - 1 -> fMax
        isLog -> exp(logMin + (k.toDouble() / (count - 1).toDouble()) * logSpan)
        else -> fMin + (k.toDouble() / (count - 1).toDouble()) * (fMax - fMin)
      }
      val sample = evaluateWithWorkspace(configuration, f, incidenceDirection, workspace)
      samples.add(sample)
      if (maxTrans == null || sample.transmissionMagnitude > maxTrans.transmissionMagnitude) {
        maxTrans = sample
      }
      if (minTrans == null || sample.transmissionMagnitude < minTrans.transmissionMagnitude) {
        minTrans = sample
      }
      if (maxAbsorb == null || sample.energyAbsorption > maxAbsorb.energyAbsorption) {
        maxAbsorb = sample
      }
      val absRes = abs(sample.energyBalanceResidual)
      if (absRes > maxResidual) maxResidual = absRes
    }

    return DispersiveLayeredSweepResult(
      configuration = configuration,
      sweepParameters = sweepParameters,
      incidenceDirection = incidenceDirection,
      samples = samples,
      maxTransmissionSample = checkNotNull(maxTrans),
      minTransmissionSample = checkNotNull(minTrans),
      maxAbsorptionSample = checkNotNull(maxAbsorb),
      maxEnergyBalanceResidual = maxResidual,
    )
  }

  private fun evaluateWithWorkspace(
    configuration: DispersiveLayeredAcousticConfiguration,
    frequencyHz: Double,
    incidenceDirection: AcousticIncidenceDirection,
    workspace: DispersiveLayeredWorkspace,
  ): DispersiveLayeredFrequencySample {
    require(frequencyHz.isFinite() && frequencyHz >= 0.0) {
      "frequencyHz must be finite and >= 0 Hz, got $frequencyHz"
    }

    val layers = configuration.layers
    val layerCount = layers.size
    val buffers = workspace.materialBuffers

    // Evaluate every layer through Stage 6W without duplicating relaxation physics.
    for (i in 0 until layerCount) {
      AcousticRelaxationAnalysis.evaluateInto(layers[i].material, frequencyHz, buffers[i])
    }

    val omega = if (frequencyHz == 0.0) 0.0 else TWO_PI * frequencyHz
    require(omega.isFinite() && omega >= 0.0) {
      "angular frequency omega must be finite and >= 0 rad/s, got $omega"
    }

    val fromRight = incidenceDirection == AcousticIncidenceDirection.FROM_RIGHT
    val inIdx = if (fromRight) layerCount - 1 else 0
    val outIdx = if (fromRight) 0 else layerCount - 1
    val inBuf = buffers[inIdx]
    val outBuf = buffers[outIdx]

    val zInR = inBuf.impedanceReal
    val zInI = inBuf.impedanceImag
    val zOutR = outBuf.impedanceReal
    val zOutI = outBuf.impedanceImag

    val zInMag = hypot(zInR, zInI)
    val zOutMag = hypot(zOutR, zOutI)
    require(zInMag.isFinite() && zInMag > 0.0 && zOutMag.isFinite() && zOutMag > 0.0) {
      "outer characteristic impedance magnitudes must be finite and > 0 at f=$frequencyHz Hz"
    }

    // Real characteristic admittances Y* = 1 / Z* = G + j B (overflow-safe Smith's formula).
    val yIn = safeReciprocal(zInR, zInI)
    val yOut = safeReciprocal(zOutR, zOutI)
    val gIn = yIn.real
    val bIn = if (yIn.imag == 0.0) 0.0 else yIn.imag
    val gOut = yOut.real
    require(gIn.isFinite() && gIn > 0.0 && bIn.isFinite() && bIn <= 0.0 && gOut.isFinite() && gOut > 0.0) {
      "outer characteristic admittances invalid at f=$frequencyHz Hz (Y_in=$yIn, Y_out=$yOut)"
    }

    // Overflow-safe real reference impedance Z_ref = sqrt(|Z_in*|) * sqrt(|Z_out*|).
    val zRef = sqrt(zInMag) * sqrt(zOutMag)
    require(zRef.isFinite() && zRef > 0.0) {
      "reference impedance Z_ref = $zRef is not representable at f=$frequencyHz Hz"
    }

    // Normalized outer impedances and admittances: z = Z* / Z_ref, y = 1 / z = Z_ref * Y*.
    val zInRelR = zInR / zRef
    val zInRelI = zInI / zRef
    val yOutRelR = yOut.real * zRef
    val yOutRelI = yOut.imag * zRef
    require(
      zInRelR.isFinite() && zInRelI.isFinite() && yOutRelR.isFinite() && yOutRelI.isFinite(),
    ) {
      "normalized outer impedance/admittance overflowed at f=$frequencyHz Hz"
    }

    // Exit state at the transmitted boundary: p_t = 1 + 0j, v_t = Z_ref * u_t = y_out_rel.
    var pR = 1.0
    var pI = 0.0
    var vR = yOutRelR
    var vI = yOutRelI
    var logScale = 0.0

    val initNorm = max(hypot(pR, pI), hypot(vR, vI))
    require(initNorm.isFinite() && initNorm > 0.0) {
      "initial transfer-matrix exit state is invalid at f=$frequencyHz Hz"
    }
    if (initNorm > RENORM_HIGH || initNorm < RENORM_LOW) {
      pR /= initNorm
      pI /= initNorm
      vR /= initNorm
      vI /= initNorm
      logScale += ln(initNorm)
    }

    // Backward propagation across finite interior layers (1 .. M-2).
    val interiorCount = layerCount - 2
    for (step in 0 until interiorCount) {
      val i = if (fromRight) 1 + step else layerCount - 2 - step
      val lengthI = layers[i].thicknessMeters
      if (lengthI == 0.0 || omega == 0.0) {
        // Zero-thickness layer or exact DC limit acts as an exact identity transfer matrix.
        continue
      }

      val buf = buffers[i]
      val theta = buf.wavenumberReal * lengthI
      val beta = buf.attenuationNpPerM * lengthI
      require(theta.isFinite() && theta >= 0.0) {
        "phase angle theta = Re(k*) * L overflowed at layer $i (f=$frequencyHz Hz): $theta"
      }
      require(beta.isFinite() && beta >= 0.0) {
        "attenuation-length product beta = alpha * L overflowed at layer $i (f=$frequencyHz Hz): $beta"
      }

      val cosTheta = cos(theta)
      val sinTheta = sin(theta)

      // Exact overflow-safe factorization of exp(beta) from cos(theta - j*beta) and sin(theta - j*beta).
      val cSr: Double
      val cSi: Double
      val sSr: Double
      val sSi: Double
      if (beta == 0.0) {
        cSr = cosTheta
        cSi = 0.0
        sSr = sinTheta
        sSi = 0.0
      } else {
        val e2 = exp(-2.0 * beta)
        val cp = 0.5 * (1.0 + e2)
        val cm = 0.5 * (1.0 - e2)
        cSr = cosTheta * cp
        cSi = sinTheta * cm
        sSr = sinTheta * cp
        sSi = -cosTheta * cm
        logScale += beta
      }

      // Dimensionless complex impedance z_i = Z_i* / Z_ref and admittance y_i = Z_ref / Z_i*.
      val zRelR = buf.impedanceReal / zRef
      val zRelI = buf.impedanceImag / zRef
      require(zRelR.isFinite() && zRelI.isFinite()) {
        "normalized layer impedance overflowed at layer $i (f=$frequencyHz Hz)"
      }
      val yRel = safeReciprocal(zRelR, zRelI)
      val yRelR = yRel.real
      val yRelI = yRel.imag
      require(yRelR.isFinite() && yRelI.isFinite()) {
        "normalized layer admittance overflowed at layer $i (f=$frequencyHz Hz)"
      }

      // Matrix terms under e^{+j ω t}:
      //   p_L = c_s * p_R + (j * z_i * s_s) * v_R
      //   v_L = (j * y_i * s_s) * p_R + c_s * v_R
      // Note j * s_s = (-sSi) + j * sSr.
      val jsR = -sSi
      val jsI = sSr
      val zJsR = zRelR * jsR - zRelI * jsI
      val zJsI = zRelR * jsI + zRelI * jsR
      val yJsR = yRelR * jsR - yRelI * jsI
      val yJsI = yRelR * jsI + yRelI * jsR

      val nextPR = (cSr * pR - cSi * pI) + (zJsR * vR - zJsI * vI)
      val nextPI = (cSr * pI + cSi * pR) + (zJsR * vI + zJsI * vR)
      val nextVR = (cSr * vR - cSi * vI) + (yJsR * pR - yJsI * pI)
      val nextVI = (cSr * vI + cSi * vR) + (yJsR * pI + yJsI * pR)

      val norm = max(hypot(nextPR, nextPI), hypot(nextVR, nextVI))
      require(norm.isFinite() && norm > 0.0) {
        "transfer-matrix state became invalid at layer $i (f=$frequencyHz Hz)"
      }
      if (norm > RENORM_HIGH || norm < RENORM_LOW) {
        pR = nextPR / norm
        pI = nextPI / norm
        vR = nextVR / norm
        vI = nextVI / norm
        logScale += ln(norm)
      } else {
        pR = nextPR
        pI = nextPI
        vR = nextVR
        vI = nextVI
      }
    }

    // Incident/reflected wave decomposition at the entrance interface:
    //   p_inc = 0.5 * (p_0 + z_in_rel * v_0)
    //   p_ref = 0.5 * (p_0 - z_in_rel * v_0)
    val zvR = zInRelR * vR - zInRelI * vI
    val zvI = zInRelR * vI + zInRelI * vR
    val pInc = ComplexNumber(0.5 * (pR + zvR), 0.5 * (pI + zvI))
    val pRef = ComplexNumber(0.5 * (pR - zvR), 0.5 * (pI - zvI))
    require(pInc.isFinite() && pRef.isFinite()) {
      "wave decomposition produced non-finite values at f=$frequencyHz Hz"
    }
    require(pInc.magnitude > 0.0) {
      "incident wave amplitude vanished identically at f=$frequencyHz Hz"
    }

    val rp = pRef / pInc
    require(rp.isFinite()) {
      "complex reflection coefficient became non-finite at f=$frequencyHz Hz"
    }

    // Transmission coefficient t = exp(-logScale) / pInc with overflow-safe log-domain fallback.
    val invPInc = ComplexNumber.ONE / pInc
    require(invPInc.isFinite()) {
      "reciprocal incident amplitude 1 / p_inc became non-finite at f=$frequencyHz Hz"
    }
    val invPIncMag = invPInc.magnitude
    val tp: ComplexNumber = if (logScale >= -LOG_SCALE_DIRECT_LIMIT && logScale <= LOG_SCALE_DIRECT_LIMIT) {
      val scale = exp(-logScale)
      ComplexNumber(invPInc.real * scale, invPInc.imag * scale)
    } else if (invPIncMag == 0.0) {
      ComplexNumber.ZERO
    } else {
      val tpMag = exp(ln(invPIncMag) - logScale)
      require(tpMag.isFinite()) {
        "transmission coefficient magnitude overflowed at f=$frequencyHz Hz"
      }
      if (tpMag == 0.0) {
        ComplexNumber.ZERO
      } else {
        val ratio = tpMag / invPIncMag
        ComplexNumber(invPInc.real * ratio, invPInc.imag * ratio)
      }
    }
    require(tp.isFinite()) {
      "complex transmission coefficient became non-finite at f=$frequencyHz Hz"
    }

    // Energy fractions using real characteristic admittance G = Re(1 / Z*).
    val rE = rp.magnitudeSquared
    val gRatio = gOut / gIn
    val tE = if (invPIncMag == 0.0) {
      0.0
    } else if (gRatio.isFinite() && gRatio > 1e-200 && gRatio < 1e200 &&
      logScale >= -LOG_SCALE_DIRECT_LIMIT && logScale <= LOG_SCALE_DIRECT_LIMIT
    ) {
      val scaled = sqrt(gRatio) * tp.magnitude
      scaled * scaled
    } else {
      exp(ln(gOut) - ln(gIn) + 2.0 * (ln(invPIncMag) - logScale))
    }

    val aE = 1.0 - rE - tE
    val crossTerm = if (bIn == 0.0 || rp.imag == 0.0) 0.0 else 2.0 * (bIn / gIn) * rp.imag
    val interiorAE = (1.0 - rE + crossTerm) - tE

    require(rE.isFinite() && tE.isFinite() && aE.isFinite() && crossTerm.isFinite() && interiorAE.isFinite()) {
      "energy fractions became non-finite at f=$frequencyHz Hz"
    }
    require(rE >= 0.0 && tE >= 0.0) {
      "energy reflection ($rE) and transmission ($tE) must be >= 0 at f=$frequencyHz Hz"
    }
    require(interiorAE >= -MAX_NEGATIVE_ABSORPTION_TOLERANCE) {
      "physically invalid negative interior energy absorption ($interiorAE) exceeds tolerance " +
        "(-$MAX_NEGATIVE_ABSORPTION_TOLERANCE) at f=$frequencyHz Hz (R_E=$rE, T_E=$tE, A_E=$aE, cross=$crossTerm)"
    }

    val residual = (rE + tE + aE) - 1.0
    val layerSamples = ArrayList<DispersiveLayerMaterialSample>(layerCount)
    for (i in 0 until layerCount) {
      val b = buffers[i]
      layerSamples.add(
        DispersiveLayerMaterialSample(
          layerIndex = i,
          label = layers[i].displayLabel(i),
          bulkModulus = ComplexNumber(b.bulkModulusReal, b.bulkModulusImag),
          characteristicImpedance = ComplexNumber(b.impedanceReal, b.impedanceImag),
          wavenumber = ComplexNumber(b.wavenumberReal, b.wavenumberImag),
          attenuationNpPerM = b.attenuationNpPerM,
          phaseVelocityMPerS = b.phaseVelocityMPerS,
        ),
      )
    }

    return DispersiveLayeredFrequencySample(
      frequencyHz = frequencyHz,
      angularFrequencyRadS = omega,
      incidenceDirection = incidenceDirection,
      reflectionCoefficient = rp,
      transmissionCoefficient = tp,
      reflectionMagnitude = rp.magnitude,
      reflectionPhaseRad = rp.phaseRad,
      transmissionMagnitude = tp.magnitude,
      transmissionPhaseRad = tp.phaseRad,
      incidentConductance = gIn,
      incidentSusceptance = bIn,
      transmittedConductance = gOut,
      energyReflection = if (rE == 0.0) 0.0 else rE,
      energyTransmission = if (tE == 0.0) 0.0 else tE,
      energyAbsorption = if (aE == 0.0) 0.0 else aE,
      incidentReflectedFluxCrossTerm = if (crossTerm == 0.0) 0.0 else crossTerm,
      interiorEnergyAbsorption = if (interiorAE == 0.0) 0.0 else interiorAE,
      energyBalanceResidual = if (residual == 0.0) 0.0 else residual,
      layerSamples = layerSamples,
    )
  }

  /** Overflow-safe complex reciprocal `1 / (c + j d)` using Smith's formula. */
  private fun safeReciprocal(c: Double, d: Double): ComplexNumber {
    if (abs(c) >= abs(d)) {
      val r = d / c
      val denom = c + d * r
      return ComplexNumber(1.0 / denom, -r / denom)
    } else {
      val r = c / d
      val denom = c * r + d
      return ComplexNumber(r / denom, -1.0 / denom)
    }
  }
}
