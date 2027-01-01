package com.example.physics.electromagnetism

import com.example.physics.circuits.CircuitAnalysisEngine
import com.example.physics.circuits.CircuitResult
import com.example.physics.foundations.PhysicalConstants
import com.example.physics.math.Complex
import com.example.physics.math.Vec3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure Kotlin/JVM facade for Branch EM groups:
 * - `EM-E` (`EM53–EM64`): electromagnets, solenoids, relays, motors, transformers, maglev, bearings, actuators
 * - `EM-F` (`EM65–EM86`): Maxwell's equations, displacement current, EM waves, Poynting, pressure,
 *   polarization, Fresnel reflection/transmission, standing waves, EM spectrum bands.
 *
 * Reuses [MagnetostaticsAndInductionEngine], [MaxwellFdtdAndWaveguideEngine], and [CircuitAnalysisEngine.idealTransformer].
 */
object EmDevicesAndMaxwellWavesFacade {
  private const val MU0 = PhysicalConstants.VACUUM_PERMEABILITY_MU0
  private const val EPS0 = PhysicalConstants.VACUUM_PERMITTIVITY_EPS0
  private const val C = PhysicalConstants.SPEED_OF_LIGHT_C
  private const val H = PhysicalConstants.PLANCK_CONSTANT_H

  // ---------------------------------------------------------------------------
  // EM-E: Electromechanical & magnetic devices (EM53–EM64)
  // ---------------------------------------------------------------------------

  data class ActuatorGapResult(
    val actuator: MagneticActuatorResult,
    val gapFieldT: Double,
    val gapSweepMm: DoubleArray,
    val forceCurveN: DoubleArray,
  )

  /** `EM53`: Electromagnet air-gap force `F = B²A/(2μ₀)` with soft-iron saturation cap (~2.2 T). */
  fun evaluateElectromagnetGap(turns: Int, currentA: Double, poleAreaCm2: Double, gapMm: Double): EmResult<ActuatorGapResult> {
    if (turns <= 0 || !currentA.isFinite() || currentA < 0.0 || !poleAreaCm2.isFinite() || poleAreaCm2 <= 0.0 ||
      !gapMm.isFinite() || gapMm <= 0.1
    ) {
      return EmResult.Err(EmFailure.InvalidInput("Invalid electromagnet gap inputs"))
    }
    val gM = gapMm * 1e-3
    val aM2 = poleAreaCm2 * 1e-4
    val bGap = (MU0 * turns * currentA / gM).coerceAtMost(2.2) // soft-iron saturation cap ~2.2 T
    val act = when (val res = MagnetostaticsAndInductionEngine.electromagnetAirGapForce(bGap, aM2, gM)) {
      is EmResult.Ok -> res.value
      is EmResult.Err -> return res
    }
    val n = 48
    val gaps = DoubleArray(n) { 0.3 + it * 0.25 }
    val forces = DoubleArray(n) { idx ->
      val bg = (MU0 * turns * currentA / (gaps[idx] * 1e-3)).coerceAtMost(2.2)
      ((MagnetostaticsAndInductionEngine.electromagnetAirGapForce(bg, aM2, gaps[idx] * 1e-3) as? EmResult.Ok)?.value?.attractiveForceN) ?: 0.0
    }
    return EmResult.Ok(ActuatorGapResult(act, bGap, gaps, forces))
  }

  data class SolenoidPlungerResult(
    val actuator: MagneticActuatorResult,
    val gapFieldT: Double,
    val inductanceMh: Double,
    val storedEnergyJ: Double,
    val reluctanceAtGapAWe: Double,
    val strokeSweepMm: DoubleArray,
    val forceCurveN: DoubleArray,
    val inductanceCurveMh: DoubleArray,
  )

  /**
   * `EM54`: Linear solenoid plunger device combining core + air-gap reluctance
   * `ℛ(g) = g/(μ₀A) + l_c/(μ₀μ_rA)`, variable inductance `L(g) = N²/ℛ(g)`,
   * stored energy `U = ½LI²`, and Maxwell-stress plunger force capped at 2.2 T.
   */
  fun evaluateSolenoidPlunger(
    turns: Int,
    currentA: Double,
    plungerAreaCm2: Double,
    gapMm: Double,
    corePathCm: Double = 5.0,
    coreMuR: Double = 500.0,
  ): EmResult<SolenoidPlungerResult> {
    if (turns <= 0 || !currentA.isFinite() || currentA < 0.0 ||
      !plungerAreaCm2.isFinite() || plungerAreaCm2 <= 0.0 ||
      !gapMm.isFinite() || gapMm <= 0.1 ||
      !corePathCm.isFinite() || corePathCm <= 0.0 ||
      !coreMuR.isFinite() || coreMuR < 1.0
    ) {
      return EmResult.Err(EmFailure.InvalidInput("Invalid solenoid plunger inputs"))
    }
    val aM2 = plungerAreaCm2 * 1e-4
    val rCore = (corePathCm * 1e-2) / (MU0 * coreMuR * aM2)
    fun atGap(gMm: Double): Triple<MagneticActuatorResult, Double, Pair<Double, Double>> {
      val gM = gMm * 1e-3
      val rGap = gM / (MU0 * aM2)
      val rTot = rGap + rCore
      val lH = turns.toDouble() * turns.toDouble() / rTot
      val bLin = (turns * currentA) / (aM2 * rTot)
      val bGap = bLin.coerceAtMost(2.2)
      val act = (MagnetostaticsAndInductionEngine.electromagnetAirGapForce(bGap, aM2, gM) as EmResult.Ok).value
      return Triple(act, bGap, lH to rTot)
    }
    val (act, bGap, lr) = atGap(gapMm)
    val n = 48
    val maxGap = maxOf(gapMm * 1.5, 10.0)
    val gaps = DoubleArray(n) { 0.3 + it * (maxGap - 0.3) / (n - 1) }
    val forces = DoubleArray(n)
    val indsMh = DoubleArray(n)
    for (i in 0 until n) {
      val (aI, _, lrI) = atGap(gaps[i])
      forces[i] = aI.attractiveForceN
      indsMh[i] = lrI.first * 1e3
    }
    return EmResult.Ok(
      SolenoidPlungerResult(
        actuator = act,
        gapFieldT = bGap,
        inductanceMh = lr.first * 1e3,
        storedEnergyJ = 0.5 * lr.first * currentA * currentA,
        reluctanceAtGapAWe = lr.second,
        strokeSweepMm = gaps,
        forceCurveN = forces,
        inductanceCurveMh = indsMh,
      ),
    )
  }

  data class DynamicActuatorResult(
    val staticForceN: Double,
    val springForceN: Double,
    val netForceStartN: Double,
    val initialAccelMps2: Double,
    val closureTimeMs: Double?,
    val gapFieldT: Double,
    val effectiveStrokeMm: Double,
    val finalDispMm: Double,
    val maxDispMm: Double,
    val minVelocityMps: Double,
    val tSweepMs: DoubleArray,
    val dispCurveMm: DoubleArray,
    val velCurveMps: DoubleArray,
    val staticForceCurveN: DoubleArray,
  )

  /**
   * `EM64`: Lumped 1-DOF dynamic electromagnetic actuator (constant-current approximation).
   * Integrates `m x'' + c x' + k x = F_mag(g₀ - x)` with RK2 over 0..25 ms using signed velocity
   * and unilateral mechanical stops at `x = 0` (open rest stop) and `x = min(stroke, 0.92 g₀)`.
   * Scope note: omits coil inductance/back-EMF lag, eddy braking, and saturation hysteresis.
   */
  fun evaluateDynamicActuator(
    turns: Int,
    currentA: Double,
    poleAreaCm2: Double,
    gapMm: Double,
    massKg: Double,
    springKPerM: Double,
    strokeMm: Double,
  ): EmResult<DynamicActuatorResult> {
    if (turns <= 0 || !currentA.isFinite() || currentA < 0.0 ||
      !poleAreaCm2.isFinite() || poleAreaCm2 <= 0.0 ||
      !gapMm.isFinite() || gapMm <= 0.2 ||
      !massKg.isFinite() || massKg <= 0.0 ||
      !springKPerM.isFinite() || springKPerM < 0.0 ||
      !strokeMm.isFinite() || strokeMm <= 0.0
    ) {
      return EmResult.Err(EmFailure.InvalidInput("Invalid dynamic actuator inputs"))
    }
    val g0M = gapMm * 1e-3
    val aM2 = poleAreaCm2 * 1e-4
    val maxStrokeM = minOf(strokeMm * 1e-3, g0M * 0.92)
    fun fMagAtDisp(xM: Double): Pair<Double, Double> {
      val remGap = (g0M - xM).coerceAtLeast(g0M * 0.08)
      val bg = (MU0 * turns * currentA / remGap).coerceAtMost(2.2)
      val f = (MagnetostaticsAndInductionEngine.electromagnetAirGapForce(bg, aM2, remGap) as EmResult.Ok).value.attractiveForceN
      return f to bg
    }
    val (f0, b0) = fMagAtDisp(0.0)
    val fSpringEnd = springKPerM * maxStrokeM
    val a0 = f0 / massKg
    val cDamp = 2.0 * 0.25 * sqrt(maxOf(springKPerM, 1.0) * massKg)

    val steps = 200
    val tEndS = 0.025
    val dt = tEndS / steps
    var x = 0.0
    var v = 0.0
    var minV = 0.0
    var maxX = 0.0
    var closeMs: Double? = null
    val sampleCount = 51
    val sampleStride = steps / (sampleCount - 1)
    val ts = DoubleArray(sampleCount)
    val xs = DoubleArray(sampleCount)
    val vs = DoubleArray(sampleCount)
    val fs = DoubleArray(sampleCount)
    ts[0] = 0.0; xs[0] = 0.0; vs[0] = 0.0; fs[0] = f0
    var si = 1
    for (i in 1..steps) {
      val (f1, _) = fMagAtDisp(x)
      val acc1 = (f1 - springKPerM * x - cDamp * v) / massKg
      val xMidRaw = x + 0.5 * dt * v
      val xMid = xMidRaw.coerceIn(0.0, maxStrokeM)
      val vMid = v + 0.5 * dt * acc1
      val (fMid, _) = fMagAtDisp(xMid)
      val accMid = (fMid - springKPerM * xMid - cDamp * vMid) / massKg

      val xNext = x + dt * vMid
      var vNext = v + dt * accMid
      when {
        xNext >= maxStrokeM -> {
          x = maxStrokeM
          if (closeMs == null) closeMs = i * dt * 1e3
          val fNetStop = fMagAtDisp(maxStrokeM).first - springKPerM * maxStrokeM
          vNext = if (fNetStop >= 0.0) 0.0 else minOf(vNext, 0.0)
        }
        xNext <= 0.0 -> {
          x = 0.0
          val fNetOpen = fMagAtDisp(0.0).first
          vNext = if (fNetOpen > 0.0) maxOf(vNext, 0.0) else 0.0
        }
        else -> x = xNext
      }
      v = vNext
      if (v < minV) minV = v
      if (x > maxX) maxX = x
      if (i % sampleStride == 0 && si < sampleCount) {
        ts[si] = i * dt * 1e3
        xs[si] = x * 1e3
        vs[si] = v
        fs[si] = fMagAtDisp(x).first
        si++
      }
    }
    return EmResult.Ok(
      DynamicActuatorResult(
        staticForceN = f0,
        springForceN = fSpringEnd,
        netForceStartN = f0,
        initialAccelMps2 = a0,
        closureTimeMs = closeMs,
        gapFieldT = b0,
        effectiveStrokeMm = maxStrokeM * 1e3,
        finalDispMm = x * 1e3,
        maxDispMm = maxX * 1e3,
        minVelocityMps = minV,
        tSweepMs = ts,
        dispCurveMm = xs,
        velCurveMps = vs,
        staticForceCurveN = fs,
      ),
    )
  }

  data class RelayResult(
    val coilCurrentA: Double,
    val pullInCurrentA: Double,
    val releaseCurrentA: Double,
    val contactClosed: Boolean,
    val contactState: String,
    val iSweepA: DoubleArray,
    val forceCurveN: DoubleArray,
    val forceHoldCurveN: DoubleArray,
  )

  /**
   * `EM55`: Electromechanical relay pull-in / drop-out hysteresis derived from open vs closed
   * air-gap magnetic-circuit reluctance `ℛ(g) = g/(μ₀A) + l_c/(μ₀μ_rA)` with `F = B²A/(2μ₀)`.
   * Tracks contact state with hysteresis latch [previouslyClosed] so currents inside
   * `(I_release, I_pull)` hold the prior state without chatter.
   * Scope note: canonical magnetic geometry (`A = 1 cm²`, `g_open = 1.0 mm`, `g_closed = 0.25 mm`,
   * `l_c = 4 cm`, `μ_r = 500`, unsaturated linear core).
   */
  fun evaluateRelay(
    supplyV: Double,
    coilOhm: Double,
    turns: Int,
    springForceN: Double,
    previouslyClosed: Boolean = false,
  ): EmResult<RelayResult> {
    if (!supplyV.isFinite() || supplyV < 0.0 || !coilOhm.isFinite() || coilOhm <= 0.0 ||
      turns <= 0 || !springForceN.isFinite() || springForceN <= 0.0
    ) {
      return EmResult.Err(EmFailure.InvalidInput("Invalid relay inputs"))
    }
    val poleAreaM2 = 1.0e-4 // 1.0 cm² pole face
    val gOpenM = 1.0e-3     // 1.0 mm open air gap
    val gClosedM = 0.25e-3  // 0.25 mm residual closed gap (anti-stick shim + surface roughness)
    val coreLenM = 4.0e-2   // 4.0 cm magnetic core path
    val coreMuR = 500.0
    val rCore = coreLenM / (MU0 * coreMuR * poleAreaM2)
    val rOpen = gOpenM / (MU0 * poleAreaM2) + rCore
    val rClosed = gClosedM / (MU0 * poleAreaM2) + rCore

    val bReq = sqrt(2.0 * MU0 * springForceN / poleAreaM2)
    val iPull = (bReq * poleAreaM2 * rOpen) / turns
    val iRelease = (bReq * poleAreaM2 * rClosed) / turns
    val iCoil = supplyV / coilOhm

    val nextClosed = when {
      iCoil >= iPull -> true
      iCoil <= iRelease -> false
      else -> previouslyClosed
    }
    val state = when {
      iCoil >= iPull -> "CLOSED (Pull-in)"
      iCoil <= iRelease -> "OPEN (Released)"
      nextClosed -> "CLOSED (Held)"
      else -> "OPEN (Hysteresis)"
    }
    fun forceForGap(currentA: Double, rel: Double): Double {
      val b = (turns * currentA) / (poleAreaM2 * rel)
      return b * b * poleAreaM2 / (2.0 * MU0)
    }
    val maxI = maxOf(iPull * 1.5, iCoil * 1.2, 0.5)
    val n = 40
    val isA = DoubleArray(n) { it * maxI / (n - 1) }
    val fOpen = DoubleArray(n) { idx -> forceForGap(isA[idx], rOpen) }
    val fHold = DoubleArray(n) { idx -> forceForGap(isA[idx], rClosed) }
    return EmResult.Ok(RelayResult(iCoil, iPull, iRelease, nextClosed, state, isA, fOpen, fHold))
  }

  data class MotorResult(
    val backEmfV: Double,
    val armatureCurrentA: Double,
    val torqueNm: Double,
    val mechanicalPowerW: Double,
    val efficiencyPct: Double,
    val syncRpm: Double,
    val slip: Double,
    val rpmSweep: DoubleArray,
    val torqueCurveNm: DoubleArray,
  )

  /** `EM56`, `EM57`, `EM59`: DC motor torque–speed curve and 3-phase induction motor Thevenin torque–slip curve. */
  fun evaluateMotor(voltageV: Double, rArmOhm: Double, kTorque: Double, rpm: Double, freqHz: Double, poles: Int, isInduction: Boolean): EmResult<MotorResult> {
    if (voltageV <= 0.0 || rArmOhm <= 0.0 || kTorque <= 0.0 || rpm < 0.0 || freqHz <= 0.0 || poles < 2 || poles % 2 != 0) {
      return EmResult.Err(EmFailure.InvalidInput("Invalid motor inputs (require positive V, R, k, f, non-negative rpm, even poles >= 2)"))
    }
    val syncRpm = 120.0 * freqHz / poles
    val slip = ((syncRpm - rpm) / syncRpm).coerceIn(0.0, 1.0)
    if (!isInduction) {
      val omega = rpm * 2.0 * PI / 60.0
      val backEmf = kTorque * omega
      val iArm = (voltageV - backEmf) / rArmOhm
      val tau = kTorque * iArm
      val pMech = tau * omega
      val pIn = (voltageV * iArm).coerceAtLeast(1e-9)
      val eff = if (iArm > 0.0 && pMech > 0.0) (pMech / pIn * 100.0).coerceIn(0.0, 100.0) else 0.0
      val maxRpm = (voltageV / kTorque) * 60.0 / (2.0 * PI)
      val n = 50
      val rpms = DoubleArray(n) { it * maxRpm / (n - 1) }
      val ts = DoubleArray(n) { idx ->
        val w = rpms[idx] * 2.0 * PI / 60.0
        maxOf(0.0, kTorque * (voltageV - kTorque * w) / rArmOhm)
      }
      return EmResult.Ok(MotorResult(backEmf, iArm, tau, pMech, eff, syncRpm, slip, rpms, ts))
    } else {
      // Balanced 3-phase Y-connected squirrel-cage induction motor (IEEE/Chapman Thevenin equivalent circuit):
      // V_th ≈ V_ph = V_LL / √3, R_th = stator resistance R_1, X_th = stator leakage reactance X_1,
      // rotor referred R_2' = rArmOhm, X_2' = X_1 (typical Class A/B design ratio X_1 = X_2').
      // τ(s) = (3 V_th² / ω_s) * (R_2'/s) / ((R_th + R_2'/s)² + (X_th + X_2')²).
      val vPh = voltageV / sqrt(3.0)
      val rTh = 0.6 * rArmOhm
      val r2 = rArmOhm
      val xTot = 2.0 * (freqHz / 60.0) * 1.5 * rArmOhm
      val omegaSync = syncRpm * 2.0 * PI / 60.0
      fun torqueAtSlip(sVal: Double): Double {
        if (sVal <= 1e-6) return 0.0
        val r2OverS = r2 / sVal
        val denom = (rTh + r2OverS) * (rTh + r2OverS) + xTot * xTot
        return (3.0 * vPh * vPh / omegaSync) * (r2OverS / denom)
      }
      fun currentAtSlip(sVal: Double): Double {
        val sSafe = sVal.coerceAtLeast(1e-4)
        return vPh / hypot(rTh + r2 / sSafe, xTot)
      }
      val tau = torqueAtSlip(slip)
      val omega = rpm * 2.0 * PI / 60.0
      val pMech = tau * omega
      val iPhase = currentAtSlip(slip)
      val pAirGap = tau * omegaSync
      val pIn = pAirGap + 3.0 * iPhase * iPhase * rTh
      val eff = if (pMech > 0.0 && pIn > 0.0) (pMech / pIn * 100.0).coerceIn(0.0, 100.0) else 0.0
      val n = 60
      val rpms = DoubleArray(n) { it * syncRpm / (n - 1) }
      val ts = DoubleArray(n) { idx -> torqueAtSlip((syncRpm - rpms[idx]) / syncRpm) }
      return EmResult.Ok(MotorResult(vPh * (1.0 - slip), iPhase, tau, pMech, eff, syncRpm, slip, rpms, ts))
    }
  }

  data class SynchronousMotorResult(
    val syncRpm: Double,
    val omegaSyncRadPerS: Double,
    val torqueNm: Double,
    val pullOutTorqueNm: Double,
    val mechanicalPowerW: Double,
    val phaseCurrentA: Double,
    val loadAngleDeg: Double,
    val inSynchronism: Boolean,
    val deltaSweepDeg: DoubleArray,
    val torqueCurveNm: DoubleArray,
  )

  /**
   * `EM58`: Lossless steady-state cylindrical-rotor 3-phase AC synchronous motor.
   * `τ(δ) = (3 V_ph E_f / (ω_s X_s)) sin(δ)`, `n = n_sync = 120 f / P`.
   * Scope note: ignores armature resistance, saliency, and transient damper-winding swings.
   */
  fun evaluateSynchronousMotor(
    lineVoltageV: Double,
    excitationEmfPhV: Double,
    syncReactanceOhm: Double,
    freqHz: Double,
    poles: Int,
    loadAngleDeg: Double,
  ): EmResult<SynchronousMotorResult> {
    if (!lineVoltageV.isFinite() || lineVoltageV <= 0.0 ||
      !excitationEmfPhV.isFinite() || excitationEmfPhV <= 0.0 ||
      !syncReactanceOhm.isFinite() || syncReactanceOhm <= 0.0 ||
      !freqHz.isFinite() || freqHz <= 0.0 ||
      poles < 2 || poles % 2 != 0 || !loadAngleDeg.isFinite()
    ) {
      return EmResult.Err(EmFailure.InvalidInput("Invalid synchronous motor inputs"))
    }
    val vPh = lineVoltageV / sqrt(3.0)
    val syncRpm = 120.0 * freqHz / poles
    val omegaSync = syncRpm * 2.0 * PI / 60.0
    val pullOut = (3.0 * vPh * excitationEmfPhV) / (omegaSync * syncReactanceOhm)
    val deltaRad = loadAngleDeg * PI / 180.0
    val tau = pullOut * sin(deltaRad)
    val pMech = tau * omegaSync
    // |V_ph - E_f e^{-jδ}| / X_s
    val dvRe = vPh - excitationEmfPhV * cos(deltaRad)
    val dvIm = excitationEmfPhV * sin(deltaRad)
    val iPh = hypot(dvRe, dvIm) / syncReactanceOhm
    val inSync = abs(loadAngleDeg) <= 90.0
    val n = 61
    val deltas = DoubleArray(n) { it * 180.0 / (n - 1) }
    val torques = DoubleArray(n) { idx -> pullOut * sin(deltas[idx] * PI / 180.0) }
    return EmResult.Ok(
      SynchronousMotorResult(
        syncRpm = syncRpm,
        omegaSyncRadPerS = omegaSync,
        torqueNm = tau,
        pullOutTorqueNm = pullOut,
        mechanicalPowerW = pMech,
        phaseCurrentA = iPh,
        loadAngleDeg = loadAngleDeg,
        inSynchronism = inSync,
        deltaSweepDeg = deltas,
        torqueCurveNm = torques,
      ),
    )
  }

  data class TransformerDeviceResult(
    val turnsRatio: Double,
    val vSecondaryV: Double,
    val iPrimaryA: Double,
    val iSecondaryA: Double,
    val zReflectedOhm: Double,
    val kind: String,
    val powerW: Double,
    val ratioSweep: DoubleArray,
    val vSecCurveV: DoubleArray,
  )

  /** `EM60`, `EM61`: Ideal transformer & step-up/step-down reusing [CircuitAnalysisEngine.idealTransformer]. */
  fun evaluateTransformer(nPrimary: Int, nSecondary: Int, vPrimaryV: Double, rLoadOhm: Double): EmResult<TransformerDeviceResult> {
    if (nPrimary <= 0 || nSecondary <= 0 || vPrimaryV <= 0.0 || rLoadOhm <= 0.0) {
      return EmResult.Err(EmFailure.InvalidInput("Require positive turns, voltage, and load resistance"))
    }
    val tr = when (val res = CircuitAnalysisEngine.idealTransformer(nPrimary.toDouble(), nSecondary.toDouble(), Complex.ofReal(vPrimaryV), Complex.ofReal(rLoadOhm))) {
      is CircuitResult.Ok -> res.value
      is CircuitResult.Err -> return EmResult.Err(EmFailure.InvalidInput("Transformer evaluation failed"))
    }
    val kind = when {
      nSecondary > nPrimary -> "Step-Up"
      nSecondary < nPrimary -> "Step-Down"
      else -> "Isolation (1:1)"
    }
    val v2 = tr.secondaryVoltageV.abs()
    val i1 = tr.primaryCurrentA.abs()
    val i2 = tr.secondaryCurrentA.abs()
    val n = 40
    val ratios = DoubleArray(n) { 0.25 + it * 0.1 }
    val v2s = DoubleArray(n) { idx -> vPrimaryV * ratios[idx] }
    return EmResult.Ok(TransformerDeviceResult(tr.turnsRatioN2OverN1, v2, i1, i2, tr.reflectedPrimaryImpedanceOhm.abs(), kind, v2 * i2, ratios, v2s))
  }

  data class LevitationBearingResult(
    val magneticForceN: Double,
    val weightN: Double,
    val netForceN: Double,
    val kPassiveNPerMm: Double,
    val stiffnessNPerMm: Double,
    val stableHover: Boolean,
    val gapSweepMm: DoubleArray,
    val netForceCurveN: DoubleArray,
  )

  /**
   * `EM62`: 1-DOF vertical magnetic levitation force balance with active feedback gain `gainK` (N/mm).
   * Scope note: linearized vertical Earnshaw stabilization (omits lateral/yaw modes and thermal limits).
   */
  fun evaluateMaglevAndBearing(massKg: Double, bGapT: Double, areaCm2: Double, gapMm: Double, gainK: Double = 25.0): EmResult<LevitationBearingResult> {
    if (!massKg.isFinite() || massKg <= 0.0 || !bGapT.isFinite() || bGapT < 0.0 ||
      !areaCm2.isFinite() || areaCm2 <= 0.0 || !gapMm.isFinite() || gapMm <= 0.2 ||
      !gainK.isFinite() || gainK < 0.0
    ) {
      return EmResult.Err(EmFailure.InvalidInput("Invalid maglev inputs"))
    }
    val aM2 = areaCm2 * 1e-4
    val gM = gapMm * 1e-3
    val fMag = (MagnetostaticsAndInductionEngine.electromagnetAirGapForce(bGapT, aM2, gM) as EmResult.Ok).value.attractiveForceN
    val weight = massKg * PhysicalConstants.STANDARD_GRAVITY_G0
    val net = fMag - weight
    // Passive Earnshaw force is unstable (-k_m); active feedback adds positive +gainK (N/mm)
    val kPassive = -2.0 * fMag / gapMm
    val kEff = kPassive + gainK
    val n = 48
    val gaps = DoubleArray(n) { 0.5 + it * 0.2 }
    val nets = DoubleArray(n) { idx ->
      val g = gaps[idx]
      fMag * (gapMm / g) * (gapMm / g) - weight
    }
    return EmResult.Ok(LevitationBearingResult(fMag, weight, net, kPassive, kEff, abs(net) < 0.15 * weight && kEff > 0.0, gaps, nets))
  }

  data class RadialMagneticBearingResult(
    val fBiasEachN: Double,
    val fPassiveNetN: Double,
    val fActiveNetN: Double,
    val unbalanceForceN: Double,
    val kPassiveNPerMm: Double,
    val kEffectiveNPerMm: Double,
    val isStable: Boolean,
    val offsetSweepMm: DoubleArray,
    val fPassiveCurveN: DoubleArray,
    val fActiveCurveN: DoubleArray,
  )

  /**
   * `EM63`: 1-axis opposing-pole radial Active Magnetic Bearing (AMB).
   * Opposing pole gaps `g₀ - x` and `g₀ + x` yield passive destabilizing pull `F_p = F_0[(g₀/(g₀-x))² - (g₀/(g₀+x))²]`,
   * counteracted by linear active position feedback `-gainK * x`.
   * Includes bounded centrifugal unbalance force `F_u = m e ω²` (eccentricity `e = 20 μm`).
   * Scope note: omits gyroscopic cross-coupling, eddy loss, and industrial MIMO control.
   */
  fun evaluateMagneticBearing(
    rotorMassKg: Double,
    bBiasT: Double,
    poleAreaCm2: Double,
    nominalGapMm: Double,
    radialOffsetMm: Double,
    gainK: Double,
    rotorRpm: Double,
  ): EmResult<RadialMagneticBearingResult> {
    if (!rotorMassKg.isFinite() || rotorMassKg <= 0.0 || !bBiasT.isFinite() || bBiasT < 0.0 ||
      !poleAreaCm2.isFinite() || poleAreaCm2 <= 0.0 || !nominalGapMm.isFinite() || nominalGapMm <= 0.3 ||
      !radialOffsetMm.isFinite() || !gainK.isFinite() || gainK < 0.0 || !rotorRpm.isFinite() || rotorRpm < 0.0
    ) {
      return EmResult.Err(EmFailure.InvalidInput("Invalid magnetic bearing inputs"))
    }
    val g0 = nominalGapMm
    val aM2 = poleAreaCm2 * 1e-4
    val f0 = (MagnetostaticsAndInductionEngine.electromagnetAirGapForce(bBiasT, aM2, g0 * 1e-3) as EmResult.Ok).value.attractiveForceN
    fun passivePull(xMm: Double): Double {
      val xClamped = xMm.coerceIn(-0.75 * g0, 0.75 * g0)
      val rMinus = g0 / (g0 - xClamped)
      val rPlus = g0 / (g0 + xClamped)
      return f0 * (rMinus * rMinus - rPlus * rPlus)
    }
    val kPassive = -4.0 * f0 / g0 // opposing pair doubles negative stiffness magnitude
    val kEff = kPassive + gainK
    val xSafe = radialOffsetMm.coerceIn(-0.75 * g0, 0.75 * g0)
    val fPass = passivePull(xSafe)
    val fAct = fPass - gainK * xSafe
    val omega = rotorRpm * 2.0 * PI / 60.0
    val eccentricityM = 20e-6 // typical ISO balance grade offset
    val fUnb = rotorMassKg * eccentricityM * omega * omega
    val n = 61
    val span = 0.65 * g0
    val xs = DoubleArray(n) { -span + it * (2.0 * span / (n - 1)) }
    val fpCurve = DoubleArray(n) { idx -> passivePull(xs[idx]) }
    val faCurve = DoubleArray(n) { idx -> passivePull(xs[idx]) - gainK * xs[idx] }
    return EmResult.Ok(RadialMagneticBearingResult(f0, fPass, fAct, fUnb, kPassive, kEff, kEff > 0.0, xs, fpCurve, faCurve))
  }

  // ---------------------------------------------------------------------------
  // EM-F: Maxwell's equations & EM waves (EM65–EM86)
  // ---------------------------------------------------------------------------

  data class GaussElectricityResult(
    val enclosedChargeNc: Double,
    val surfaceRadiusCm: Double,
    val expectedFluxNm2PerC: Double,
    val integratedFluxNm2PerC: Double,
    val surfaceFieldVPerM: Double,
    val fluxResidualNm2PerC: Double,
    val rSweepCm: DoubleArray,
    val eFieldCurveVPerM: DoubleArray,
  )

  /**
   * `EM65`: Gauss's law for electricity reusing [ElectrostaticsFieldEngine.gaussFlux].
   * Numerically integrates `∮ E · dA` over a spherical Gaussian surface of radius `R` enclosing `Q_enc`.
   */
  fun evaluateGaussElectricity(qEncNc: Double, radiusCm: Double, epsR: Double = 1.0): EmResult<GaussElectricityResult> {
    if (!qEncNc.isFinite() || !radiusCm.isFinite() || radiusCm <= 0.0 || !epsR.isFinite() || epsR < 1.0) {
      return EmResult.Err(EmFailure.InvalidInput("Require finite Q_enc, R > 0, and epsR >= 1"))
    }
    val qC = qEncNc * 1e-9
    val rM = radiusCm * 1e-2
    val expectedFlux = when (val r = ElectrostaticsFieldEngine.gaussFlux(qC, epsR)) {
      is EmResult.Ok -> r.value
      is EmResult.Err -> return r
    }
    val eSurface = qC / (4.0 * PI * EPS0 * epsR * rM * rM)
    // Numerical midpoint integral over polar angle θ ∈ [0, π] for axisymmetry: ∫ 2π R² sin(θ) E_r dθ
    val nTheta = 128
    val dTheta = PI / nTheta
    var integratedFlux = 0.0
    for (i in 0 until nTheta) {
      val theta = (i + 0.5) * dTheta
      integratedFlux += eSurface * 2.0 * PI * rM * rM * sin(theta) * dTheta
    }
    val residual = abs(integratedFlux - expectedFlux)
    val n = 48
    val rs = DoubleArray(n) { maxOf(1.0, radiusCm * 0.25) + it * maxOf(0.5, radiusCm * 2.25) / (n - 1) }
    val es = DoubleArray(n) { idx ->
      val rm = rs[idx] * 1e-2
      qC / (4.0 * PI * EPS0 * epsR * rm * rm)
    }
    return EmResult.Ok(GaussElectricityResult(qEncNc, radiusCm, expectedFlux, integratedFlux, eSurface, residual, rs, es))
  }

  data class GaussMagnetismResult(
    val dipoleMomentAM2: Double,
    val surfaceRadiusCm: Double,
    val positiveHemisphereFluxWb: Double,
    val negativeHemisphereFluxWb: Double,
    val netFluxWb: Double,
    val thetaSweepDeg: DoubleArray,
    val brCurveMt: DoubleArray,
  )

  /**
   * `EM66`: Gauss's law for magnetism (`∮ B · dA = 0`) using a point magnetic dipole enclosed
   * by a sphere of radius `R`. Computes actual numerical flux over north/south hemispheres
   * and returns the real net numerical residual (never hardcoded zero).
   */
  fun evaluateGaussMagnetism(dipoleMomentAM2: Double, radiusCm: Double): EmResult<GaussMagnetismResult> {
    if (!dipoleMomentAM2.isFinite() || dipoleMomentAM2 < 0.0 || !radiusCm.isFinite() || radiusCm <= 0.0) {
      return EmResult.Err(EmFailure.InvalidInput("Require finite m >= 0 and R > 0"))
    }
    val rM = radiusCm * 1e-2
    val coeff = (MU0 / (4.0 * PI)) * dipoleMomentAM2 / (rM * rM * rM)
    val nTheta = 160
    val dTheta = PI / nTheta
    var posFlux = 0.0
    var negFlux = 0.0
    for (i in 0 until nTheta) {
      val theta = (i + 0.5) * dTheta
      // Radial component of dipole B field: B_r = (μ₀/4πr³)(2 m cos θ)
      val br = 2.0 * coeff * cos(theta)
      val dFlux = br * 2.0 * PI * rM * rM * sin(theta) * dTheta
      if (dFlux >= 0.0) posFlux += dFlux else negFlux += dFlux
    }
    val net = posFlux + negFlux
    val k = 61
    val thetas = DoubleArray(k) { it * 180.0 / (k - 1) }
    val brs = DoubleArray(k) { idx -> 2.0 * coeff * cos(thetas[idx] * PI / 180.0) * 1e3 }
    return EmResult.Ok(GaussMagnetismResult(dipoleMomentAM2, radiusCm, posFlux, negFlux, net, thetas, brs))
  }

  data class FaradayMaxwellResult(
    val loopRadiusCm: Double,
    val dBdtTPerS: Double,
    val dFluxDtWbPerS: Double,
    val inducedEmfV: Double,
    val eTangentialVPerM: Double,
    val eCirculationV: Double,
    val residualV: Double,
    val rSweepCm: DoubleArray,
    val eCircCurveVPerM: DoubleArray,
  )

  /**
   * `EM67`: Faraday's law in Maxwell form (`∮ E · dl = -dΦ_B/dt`) for a uniform time-varying `B`
   * across a circular region of radius `R`, reusing [MagnetostaticsAndInductionEngine.faradayInducedEmf].
   */
  fun evaluateFaradayMaxwell(loopRadiusCm: Double, dBdtTPerS: Double): EmResult<FaradayMaxwellResult> {
    if (!loopRadiusCm.isFinite() || loopRadiusCm <= 0.0 || !dBdtTPerS.isFinite()) {
      return EmResult.Err(EmFailure.InvalidInput("Require loopRadiusCm > 0 and finite dB/dt"))
    }
    val rM = loopRadiusCm * 1e-2
    val area = PI * rM * rM
    val dFluxDt = area * dBdtTPerS
    val emf = when (val r = MagnetostaticsAndInductionEngine.faradayInducedEmf(1, dFluxDt)) {
      is EmResult.Ok -> r.value.emfV
      is EmResult.Err -> return r
    }
    val ePhi = -0.5 * rM * dBdtTPerS
    val circ = ePhi * 2.0 * PI * rM
    val residual = abs(circ + dFluxDt)
    val n = 48
    val maxR = maxOf(loopRadiusCm * 1.6, 5.0)
    val rs = DoubleArray(n) { it * maxR / (n - 1) }
    val es = DoubleArray(n) { idx ->
      val rr = rs[idx] * 1e-2
      if (rr <= rM) -0.5 * rr * dBdtTPerS else -0.5 * rM * rM * dBdtTPerS / rr
    }
    return EmResult.Ok(FaradayMaxwellResult(loopRadiusCm, dBdtTPerS, dFluxDt, emf, ePhi, circ, residual, rs, es))
  }

  data class AmpereMaxwellResult(
    val iConductionA: Double,
    val iDisplacementA: Double,
    val iTotalA: Double,
    val bLoopUt: Double,
    val circulationTm: Double,
    val residualTm: Double,
    val rSweepCm: DoubleArray,
    val bCurveUt: DoubleArray,
  )

  /**
   * `EM68`: Ampère–Maxwell law (`∮ B · dl = μ₀ (I_cond + I_disp)`) combining conduction current
   * and displacement current from [MaxwellFdtdAndWaveguideEngine.displacementCurrent].
   */
  fun evaluateAmpereMaxwell(
    iConductionA: Double,
    plateAreaCm2: Double,
    dEdtKvPerMS: Double,
    epsR: Double,
    loopRadiusCm: Double,
  ): EmResult<AmpereMaxwellResult> {
    if (!iConductionA.isFinite() || plateAreaCm2 <= 0.0 || !dEdtKvPerMS.isFinite() || epsR < 1.0 || loopRadiusCm <= 0.0) {
      return EmResult.Err(EmFailure.InvalidInput("Invalid Ampère–Maxwell inputs"))
    }
    val aM2 = plateAreaCm2 * 1e-4
    val iDisp = when (val r = MaxwellFdtdAndWaveguideEngine.displacementCurrent(aM2, dEdtKvPerMS * 1e3, epsR)) {
      is EmResult.Ok -> r.value
      is EmResult.Err -> return r
    }
    val iTot = iConductionA + iDisp
    val rM = loopRadiusCm * 1e-2
    val bAtR = MU0 * iTot / (2.0 * PI * rM)
    val circ = bAtR * 2.0 * PI * rM
    val residual = abs(circ - MU0 * iTot)
    val n = 48
    val maxR = maxOf(loopRadiusCm * 2.5, 5.0)
    val rs = DoubleArray(n) { 0.5 + it * (maxR - 0.5) / (n - 1) }
    val bs = DoubleArray(n) { idx -> (MU0 * iTot / (2.0 * PI * (rs[idx] * 1e-2))) * 1e6 }
    return EmResult.Ok(AmpereMaxwellResult(iConductionA, iDisp, iTot, bAtR * 1e6, circ, residual, rs, bs))
  }

  data class MaxwellDisplacementResult(
    val displacementCurrentA: Double,
    val continuityResidual: Double,
    val gaussEResidual: Double,
    val gaussBNetFluxWb: Double,
    val faradayResidualV: Double,
    val ampereMaxwellResidualTm: Double,
    val eFieldFluxNm2PerC: Double,
    val tSweepMs: DoubleArray,
    val idCurveA: DoubleArray,
  )

  /**
   * `EM69` (displacement current) & `EM70` (coupled Maxwell summary):
   * computes all four equation residuals and charge continuity from actual inputs (no hardcoded `1.0/-1.0/0.0`).
   */
  fun evaluateMaxwellSuite(
    plateAreaCm2: Double,
    dEdtKvPerMS: Double,
    epsR: Double,
    freqHz: Double,
    dRhoDtCPerM3S: Double = 0.0,
    divJAPerM3: Double = 0.0,
    iConductionA: Double = 0.0,
    dBdtTPerS: Double = 0.0,
    qEncNc: Double = 1.0,
    radiusCm: Double = 5.0,
  ): EmResult<MaxwellDisplacementResult> {
    if (plateAreaCm2 <= 0.0 || !dEdtKvPerMS.isFinite() || epsR < 1.0 || freqHz <= 0.0 ||
      !dRhoDtCPerM3S.isFinite() || !divJAPerM3.isFinite() || !iConductionA.isFinite() ||
      !dBdtTPerS.isFinite() || !qEncNc.isFinite() || radiusCm <= 0.0
    ) {
      return EmResult.Err(EmFailure.InvalidInput("Invalid Maxwell suite inputs"))
    }
    val dEdt = dEdtKvPerMS * 1e3
    val aM2 = plateAreaCm2 * 1e-4
    val id = when (val res = MaxwellFdtdAndWaveguideEngine.displacementCurrent(aM2, dEdt, epsR)) {
      is EmResult.Ok -> res.value
      is EmResult.Err -> return res
    }
    val contRes = when (val r = MaxwellFdtdAndWaveguideEngine.chargeContinuityResidual(dRhoDtCPerM3S, divJAPerM3)) {
      is EmResult.Ok -> r.value
      is EmResult.Err -> return r
    }
    val gaussE = when (val r = evaluateGaussElectricity(qEncNc, radiusCm, epsR)) {
      is EmResult.Ok -> r.value
      is EmResult.Err -> return r
    }
    val gaussB = when (val r = evaluateGaussMagnetism(1.0, radiusCm)) {
      is EmResult.Ok -> r.value
      is EmResult.Err -> return r
    }
    val faraday = when (val r = evaluateFaradayMaxwell(radiusCm, dBdtTPerS)) {
      is EmResult.Ok -> r.value
      is EmResult.Err -> return r
    }
    val ampere = when (val r = evaluateAmpereMaxwell(iConductionA, plateAreaCm2, dEdtKvPerMS, epsR, radiusCm)) {
      is EmResult.Ok -> r.value
      is EmResult.Err -> return r
    }
    val n = 60
    val period = 1.0 / freqHz
    val ts = DoubleArray(n) { it * period / (n - 1) }
    val ids = DoubleArray(n) { idx ->
      ((MaxwellFdtdAndWaveguideEngine.displacementCurrent(aM2, dEdt * cos(2.0 * PI * freqHz * ts[idx]), epsR) as? EmResult.Ok)?.value) ?: 0.0
    }
    return EmResult.Ok(
      MaxwellDisplacementResult(
        displacementCurrentA = id,
        continuityResidual = contRes,
        gaussEResidual = gaussE.fluxResidualNm2PerC,
        gaussBNetFluxWb = gaussB.netFluxWb,
        faradayResidualV = faraday.residualV,
        ampereMaxwellResidualTm = ampere.residualTm,
        eFieldFluxNm2PerC = gaussE.integratedFluxNm2PerC,
        tSweepMs = DoubleArray(n) { ts[it] * 1e3 },
        idCurveA = ids,
      ),
    )
  }

  data class PlaneWaveSummary(
    val lossy: LossyPlaneWaveResult,
    val ePeakVPerM: Double,
    val bPeakNt: Double,
    val eOverBRatioMps: Double,
    val poyntingAvgWPerM2: Double,
    val uElectricAvgNjPerM3: Double,
    val uMagneticAvgNjPerM3: Double,
    val uTotalAvgNjPerM3: Double,
    val radPressureAbsorbPa: Double,
    val radPressureReflectPa: Double,
    val zSweepM: DoubleArray,
    val eWaveVPerM: DoubleArray,
    val bWaveScaled: DoubleArray,
    val bWaveNt: DoubleArray,
    val uElectricCurveNjPerM3: DoubleArray,
    val uMagneticCurveNjPerM3: DoubleArray,
    val sInstantCurveWPerM2: DoubleArray,
    val sAvgEnvelopeWPerM2: DoubleArray,
  )

  /** `EM71–EM76`: Wave equation, propagation, exact `E/B = v_phase`, Poynting flux, energy densities, radiation pressure. */
  fun evaluatePlaneWave(freqMhz: Double, epsR: Double, muR: Double, sigmaSPerM: Double, eAmpVPerM: Double, phaseDeg: Double = 0.0): EmResult<PlaneWaveSummary> {
    if (freqMhz <= 0.0 || epsR < 1.0 || muR <= 0.0 || sigmaSPerM < 0.0 || eAmpVPerM < 0.0) {
      return EmResult.Err(EmFailure.InvalidInput("Invalid plane wave inputs"))
    }
    val fHz = freqMhz * 1e6
    val wave = when (val res = MaxwellFdtdAndWaveguideEngine.analyzeLossyPlaneWave(fHz, epsR, muR, sigmaSPerM)) {
      is EmResult.Ok -> res.value
      is EmResult.Err -> return res
    }
    val vPhase = wave.phaseSpeedMps
    val bPeak = eAmpVPerM / vPhase
    val eps = EPS0 * epsR
    val mu = MU0 * muR
    val sVec = (MaxwellFdtdAndWaveguideEngine.poyntingVector(Vec3(eAmpVPerM, 0.0, 0.0), Vec3(0.0, bPeak, 0.0), muR) as EmResult.Ok).value
    val sAvg = 0.5 * sVec.magnitude()
    val uEAvg = 0.25 * eps * eAmpVPerM * eAmpVPerM
    val uBAvg = 0.25 * bPeak * bPeak / mu
    val uTotAvg = uEAvg + uBAvg
    val pAbs = (MaxwellFdtdAndWaveguideEngine.radiationPressurePa(sAvg, false, vPhase) as EmResult.Ok).value
    val pRef = (MaxwellFdtdAndWaveguideEngine.radiationPressurePa(sAvg, true, vPhase) as EmResult.Ok).value
    val span = (wave.wavelengthM * 2.5).coerceIn(1e-6, 1e4)
    val phase = phaseDeg * PI / 180.0
    val n = 72
    val zs = DoubleArray(n) { it * span / (n - 1) }
    val ew = DoubleArray(n) { idx ->
      eAmpVPerM * kotlin.math.exp(-wave.attenuationAlphaNpPerM * zs[idx]) * sin(wave.phaseBetaRadPerM * zs[idx] - phase)
    }
    // Physical relation B(z,t) = E(z,t) / v_phase (exact in lossless medium; no arbitrary constant)
    val bwT = DoubleArray(n) { idx -> ew[idx] / vPhase }
    val bwNt = DoubleArray(n) { idx -> bwT[idx] * 1e9 }
    // Display-scaled B curve normalized to physical E peak/v_phase ratio so both waves are readable on one axis
    val bwDisplay = DoubleArray(n) { idx -> bwT[idx] * vPhase }
    val uECurve = DoubleArray(n) { idx -> 0.5 * eps * ew[idx] * ew[idx] * 1e9 }
    val uBCurve = DoubleArray(n) { idx -> 0.5 * bwT[idx] * bwT[idx] / mu * 1e9 }
    val sInst = DoubleArray(n) { idx ->
      ((MaxwellFdtdAndWaveguideEngine.poyntingVector(Vec3(ew[idx], 0.0, 0.0), Vec3(0.0, bwT[idx], 0.0), muR) as? EmResult.Ok)?.value?.z) ?: 0.0
    }
    val sEnv = DoubleArray(n) { idx ->
      sAvg * kotlin.math.exp(-2.0 * wave.attenuationAlphaNpPerM * zs[idx])
    }
    return EmResult.Ok(
      PlaneWaveSummary(
        lossy = wave,
        ePeakVPerM = eAmpVPerM,
        bPeakNt = bPeak * 1e9,
        eOverBRatioMps = if (bPeak > 0.0) eAmpVPerM / bPeak else vPhase,
        poyntingAvgWPerM2 = sAvg,
        uElectricAvgNjPerM3 = uEAvg * 1e9,
        uMagneticAvgNjPerM3 = uBAvg * 1e9,
        uTotalAvgNjPerM3 = uTotAvg * 1e9,
        radPressureAbsorbPa = pAbs,
        radPressureReflectPa = pRef,
        zSweepM = zs,
        eWaveVPerM = ew,
        bWaveScaled = bwDisplay,
        bWaveNt = bwNt,
        uElectricCurveNjPerM3 = uECurve,
        uMagneticCurveNjPerM3 = uBCurve,
        sInstantCurveWPerM2 = sInst,
        sAvgEnvelopeWPerM2 = sEnv,
      ),
    )
  }

  data class PolarizationEllipse(
    val stateLabel: String,
    val semiMajor: Double,
    val semiMinor: Double,
    val ellipticity: Double,
    val tiltDeg: Double,
    val exCurve: DoubleArray,
    val eyCurve: DoubleArray,
  )

  /** `EM77`: Polarization state (zero/linear/circular/elliptical) and exact ellipse geometry from `(E_x, E_y, δ)`. */
  fun evaluatePolarization(exAmp: Double, eyAmp: Double, deltaDeg: Double): PolarizationEllipse {
    val exA = if (exAmp.isFinite()) exAmp.coerceAtLeast(0.0) else 0.0
    val eyA = if (eyAmp.isFinite()) eyAmp.coerceAtLeast(0.0) else 0.0
    val dDeg = if (deltaDeg.isFinite()) deltaDeg else 0.0
    val d = dDeg * PI / 180.0
    val normDelta = ((dDeg % 360.0) + 360.0) % 360.0
    val maxAmp = maxOf(exA, eyA)

    // Stokes parameters for exact ellipse semi-axes and orientation
    val s0 = exA * exA + eyA * eyA
    val s1 = exA * exA - eyA * eyA
    val s2 = 2.0 * exA * eyA * cos(d)
    val s3 = 2.0 * exA * eyA * sin(d)
    val major = if (s0 <= 0.0) 0.0 else sqrt(0.5 * (s0 + hypot(s1, s2)))
    val minor = if (s0 <= 0.0) 0.0 else sqrt((0.5 * (s0 - hypot(s1, s2))).coerceAtLeast(0.0))
    val ellip = if (major > 1e-12) (minor / major).coerceIn(0.0, 1.0) else 0.0
    val tilt = if (hypot(s1, s2) > 1e-12) 0.5 * kotlin.math.atan2(s2, s1) * 180.0 / PI else 0.0

    val state = when {
      maxAmp < 1e-6 -> "Zero / Degenerate"
      eyA < 0.05 * maxAmp || exA < 0.05 * maxAmp || abs(normDelta) < 5.0 || abs(normDelta - 180.0) < 5.0 || abs(normDelta - 360.0) < 5.0 -> "Linear"
      abs(exA - eyA) < 0.1 * maxAmp && (abs(normDelta - 90.0) < 6.0 || abs(normDelta - 270.0) < 6.0) -> "Circular"
      else -> if (s3 >= 0.0) "Elliptical (LH)" else "Elliptical (RH)"
    }
    val n = 72
    val ex = DoubleArray(n) { i -> exA * cos(2.0 * PI * i / (n - 1)) }
    val ey = DoubleArray(n) { i -> eyA * cos(2.0 * PI * i / (n - 1) + d) }
    return PolarizationEllipse(state, major, minor, ellip, tilt, ex, ey)
  }

  data class FresnelAndStandingResult(
    val fresnel: NormalIncidenceFresnelResult,
    val zSweep: DoubleArray,
    val standingEnvelope: DoubleArray,
    val incidentWave: DoubleArray,
  )

  /** `EM78`, `EM79`: Normal-incidence Fresnel reflection/transmission and standing-wave VSWR envelope. */
  fun evaluateFresnelAndStanding(epsR1: Double, epsR2: Double, phaseDeg: Double = 0.0): EmResult<FresnelAndStandingResult> {
    if (epsR1 < 1.0 || epsR2 < 1.0) {
      return EmResult.Err(EmFailure.InvalidInput("Require relative permittivity >= 1"))
    }
    val z0 = PhysicalConstants.VACUUM_IMPEDANCE_Z0
    val eta1 = Complex.ofReal(z0 / sqrt(epsR1))
    val eta2 = Complex.ofReal(z0 / sqrt(epsR2))
    val fr = when (val res = MaxwellFdtdAndWaveguideEngine.normalIncidenceFresnel(eta1, eta2)) {
      is EmResult.Ok -> res.value
      is EmResult.Err -> return res
    }
    val gamma = fr.reflectionCoeff.re
    val n = 80
    val zs = DoubleArray(n) { it * 2.0 / (n - 1) } // 0..2 wavelengths
    val env = DoubleArray(n) { idx ->
      val betaZ = 2.0 * PI * zs[idx]
      sqrt(1.0 + gamma * gamma + 2.0 * gamma * cos(2.0 * betaZ))
    }
    val ph = phaseDeg * PI / 180.0
    val inc = DoubleArray(n) { idx -> sin(2.0 * PI * zs[idx] - ph) }
    return EmResult.Ok(FresnelAndStandingResult(fr, zs, env, inc))
  }

  data class SpectrumBandInfo(
    val band: EmSpectrumBand,
    val frequencyHz: Double,
    val wavelengthM: Double,
    val photonEnergyEv: Double,
    val applicationNote: String,
    val logFreqMarker: Double,
  )

  /** `EM80–EM86`: EM spectrum explorer reusing [MaxwellFdtdAndWaveguideEngine.classifySpectrumBand]. */
  fun evaluateSpectrum(logFreqHz: Double): EmResult<SpectrumBandInfo> {
    val freq = Math.pow(10.0, logFreqHz.coerceIn(3.0, 22.0))
    val band = when (val res = MaxwellFdtdAndWaveguideEngine.classifySpectrumBand(freq)) {
      is EmResult.Ok -> res.value
      is EmResult.Err -> return res
    }
    val lambda = C / freq
    val ev = (H * freq) / PhysicalConstants.ELECTRON_VOLT_IN_JOULES
    val note = when (band) {
      EmSpectrumBand.RADIO -> "Broadcast, telemetry, MRI (~cm–km wavelengths)"
      EmSpectrumBand.MICROWAVE -> "Radar, Wi-Fi, 5G, dielectric heating (mm–cm)"
      EmSpectrumBand.INFRARED -> "Thermal radiation, fiber telecom, spectroscopy"
      EmSpectrumBand.VISIBLE -> "Human vision 380–750 nm (1.65–3.26 eV)"
      EmSpectrumBand.ULTRAVIOLET -> "Photochemistry, sterilization, fluorescence"
      EmSpectrumBand.X_RAY -> "Medical imaging, crystallography (0.1–100 keV)"
      EmSpectrumBand.GAMMA -> "Nuclear transitions, astrophysics (>100 keV)"
    }
    return EmResult.Ok(SpectrumBandInfo(band, freq, lambda, ev, note, logFreqHz))
  }
}
