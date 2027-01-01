package com.example.physics.circuits

import com.example.physics.math.Complex
import com.example.physics.math.Phasors
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure Kotlin/JVM facade for Branch C concepts `C43–C72` (CI-21).
 * Reuses [CircuitAnalysisEngine], [MnaCircuitSolver], [Complex], and [Phasors]
 * under the explicit `e^{+jωt}` engineering convention and Passive Sign Convention.
 *
 * All `C43–C72` evaluators return checked [CircuitResult] values with explicit finite/domain
 * validation, no unchecked `as CircuitResult.Ok` casts, and MNA cross-checks where applicable.
 */
object AcAndTransientsFacade {

  private const val TWO_PI = 2.0 * PI
  private const val MAX_ABS_VOLTAGE_OR_CURRENT = 1e6

  private fun validateFinite(name: String, value: Double): CircuitFailure? =
    if (!value.isFinite()) CircuitFailure.NonFiniteInput("$name must be finite") else null

  private fun validatePositiveBounded(
    name: String,
    value: Double,
    min: Double,
    max: Double,
  ): CircuitFailure? {
    validateFinite(name, value)?.let { return it }
    if (value <= 0.0 || value < min || value > max) {
      return CircuitFailure.InvalidInput("$name must be in [$min, $max] (got $value)")
    }
    return null
  }

  private fun validateFiniteBounded(
    name: String,
    value: Double,
    min: Double,
    max: Double,
  ): CircuitFailure? {
    validateFinite(name, value)?.let { return it }
    if (value < min || value > max) {
      return CircuitFailure.InvalidInput("$name must be in [$min, $max] (got $value)")
    }
    return null
  }

  /** Human-readable description of a [CircuitFailure] for readouts and diagnostics. */
  fun describeFailure(failure: CircuitFailure): String = when (failure) {
    is CircuitFailure.InvalidInput -> failure.detail
    is CircuitFailure.NonFiniteInput -> failure.detail
    is CircuitFailure.NonFiniteOutput -> failure.detail
    is CircuitFailure.SingularNetwork -> failure.detail
    is CircuitFailure.InvalidTopology -> failure.detail
    is CircuitFailure.ConvergenceFailure -> failure.detail
  }

  // --- C43–C44: RC circuits (series & parallel) + time constant ---
  data class RcCircuitSummary(
    val isParallel: Boolean,
    val tauS: Double,
    val timesTau: DoubleArray,
    val analyticVcV: DoubleArray,
    val mnaVcV: DoubleArray,
    val probeTimeS: Double,
    val probeVcV: Double,
    val probeCurrentMa: Double,
    val initialVcV: Double,
    val finalVcV: Double,
    val pctCompleteAtProbe: Double,
    val maxMnaErrorV: Double,
  )

  /**
   * Evaluates a first-order series voltage-step or parallel current-step RC circuit
   * cross-checked against [MnaCircuitSolver.solveTransient].
   *
   * Assumptions: ideal linear lumped `R > 0` and `C > 0` with constant DC source over `[0, 5τ]`.
   * For parallel mode, [sourceValue] is the injected DC current `I_s` in mA.
   */
  fun evaluateRcCircuit(
    isParallel: Boolean,
    rOhm: Double,
    cUf: Double,
    sourceValue: Double, // V_s (V) for series, I_s (mA) for parallel
    vInitialV: Double,
    probeTau: Double,
  ): CircuitResult<RcCircuitSummary> {
    validatePositiveBounded("rOhm", rOhm, 1.0, 1e8)?.let { return CircuitResult.Err(it) }
    validatePositiveBounded("cUf", cUf, 1e-6, 1e6)?.let { return CircuitResult.Err(it) }
    validateFiniteBounded("sourceValue", sourceValue, -MAX_ABS_VOLTAGE_OR_CURRENT, MAX_ABS_VOLTAGE_OR_CURRENT)?.let { return CircuitResult.Err(it) }
    validateFiniteBounded("vInitialV", vInitialV, -MAX_ABS_VOLTAGE_OR_CURRENT, MAX_ABS_VOLTAGE_OR_CURRENT)?.let { return CircuitResult.Err(it) }
    validateFiniteBounded("probeTau", probeTau, 0.0, 20.0)?.let { return CircuitResult.Err(it) }

    val r = rOhm
    val c = cUf * 1e-6
    val tau = r * c
    if (!tau.isFinite() || tau <= 0.0) {
      return CircuitResult.Err(CircuitFailure.NonFiniteOutput("RC time constant τ is not positive finite"))
    }
    val tStop = 5.0 * tau
    val steps = 80
    val dt = tStop / steps

    val vFinal = if (isParallel) (sourceValue * 1e-3) * r else sourceValue
    if (!vFinal.isFinite()) {
      return CircuitResult.Err(CircuitFailure.NonFiniteOutput("Steady-state RC voltage is non-finite"))
    }
    val circuit = if (isParallel) {
      MnaCircuit(
        listOf(
          MnaElement.CurrentSource("Is", 0, 1, sourceValue * 1e-3),
          MnaElement.Resistor("R", 1, 0, r),
          MnaElement.Capacitor("C", 1, 0, c, initialVoltageV = vInitialV),
        ),
      )
    } else {
      MnaCircuit(
        listOf(
          MnaElement.VoltageSource("Vs", 1, 0, sourceValue),
          MnaElement.Resistor("R", 1, 2, r),
          MnaElement.Capacitor("C", 2, 0, c, initialVoltageV = vInitialV),
        ),
      )
    }
    val probeNode = if (isParallel) 1 else 2
    val mna = when (val res = MnaCircuitSolver.solveTransient(circuit, tStop, dt, TransientMethod.TRAPEZOIDAL_BE_STARTUP)) {
      is CircuitResult.Ok -> res.value
      is CircuitResult.Err -> return res
    }
    val mnaTimes = mna.copyTimes()
    val mnaV = mna.copyNodeTrace(probeNode)
    val count = minOf(mnaTimes.size, mnaV.size)
    val timesTau = DoubleArray(count)
    val anaV = DoubleArray(count)
    var maxErr = 0.0
    for (i in 0 until count) {
      val t = mnaTimes[i]
      timesTau[i] = t / tau
      val pt = when (val res = CircuitAnalysisEngine.rcStepResponse(r, c, vFinal, vInitialV, t)) {
        is CircuitResult.Ok -> res.value
        is CircuitResult.Err -> return res
      }
      anaV[i] = pt.capacitorVoltageOrInductorCurrent
      maxErr = max(maxErr, abs(anaV[i] - mnaV[i]))
    }

    val tProbe = probeTau * tau
    val probePt = when (val res = CircuitAnalysisEngine.rcStepResponse(r, c, vFinal, vInitialV, tProbe)) {
      is CircuitResult.Ok -> res.value
      is CircuitResult.Err -> return res
    }
    val deltaTotal = vFinal - vInitialV
    val pct = if (abs(deltaTotal) > 1e-9) {
      ((probePt.capacitorVoltageOrInductorCurrent - vInitialV) / deltaTotal) * 100.0
    } else {
      100.0
    }
    val mnaAligned = if (mnaV.size == count) mnaV else mnaV.copyOf(count)
    return CircuitResult.Ok(
      RcCircuitSummary(
        isParallel = isParallel,
        tauS = tau,
        timesTau = timesTau,
        analyticVcV = anaV,
        mnaVcV = mnaAligned,
        probeTimeS = tProbe,
        probeVcV = probePt.capacitorVoltageOrInductorCurrent,
        probeCurrentMa = probePt.complementaryBranchQuantity * 1e3,
        initialVcV = vInitialV,
        finalVcV = vFinal,
        pctCompleteAtProbe = pct,
        maxMnaErrorV = maxErr,
      ),
    )
  }

  // --- C45–C46: RL circuits + time constant ---
  data class RlCircuitSummary(
    val tauS: Double,
    val timesTau: DoubleArray,
    val analyticIA: DoubleArray,
    val mnaIA: DoubleArray,
    val analyticVlV: DoubleArray,
    val probeTimeS: Double,
    val probeIA: Double,
    val probeVlV: Double,
    val storedEnergyMj: Double,
    val initialIA: Double,
    val finalIA: Double,
    val maxMnaErrorA: Double,
  )

  /**
   * Evaluates a first-order series RL step/natural circuit cross-checked against
   * [MnaCircuitSolver.solveTransient].
   *
   * Assumptions: ideal linear lumped `R > 0` and `L > 0` with constant DC voltage step over `[0, 5τ]`.
   */
  fun evaluateRlCircuit(
    rOhm: Double,
    lMh: Double,
    vSourceV: Double,
    iInitialA: Double,
    probeTau: Double,
  ): CircuitResult<RlCircuitSummary> {
    validatePositiveBounded("rOhm", rOhm, 0.1, 1e6)?.let { return CircuitResult.Err(it) }
    validatePositiveBounded("lMh", lMh, 1e-4, 1e6)?.let { return CircuitResult.Err(it) }
    validateFiniteBounded("vSourceV", vSourceV, -MAX_ABS_VOLTAGE_OR_CURRENT, MAX_ABS_VOLTAGE_OR_CURRENT)?.let { return CircuitResult.Err(it) }
    validateFiniteBounded("iInitialA", iInitialA, -MAX_ABS_VOLTAGE_OR_CURRENT, MAX_ABS_VOLTAGE_OR_CURRENT)?.let { return CircuitResult.Err(it) }
    validateFiniteBounded("probeTau", probeTau, 0.0, 20.0)?.let { return CircuitResult.Err(it) }

    val r = rOhm
    val l = lMh * 1e-3
    val tau = l / r
    if (!tau.isFinite() || tau <= 0.0) {
      return CircuitResult.Err(CircuitFailure.NonFiniteOutput("RL time constant τ is not positive finite"))
    }
    val tStop = 5.0 * tau
    val steps = 80
    val dt = tStop / steps

    val circuit = MnaCircuit(
      listOf(
        MnaElement.VoltageSource("Vs", 1, 0, vSourceV),
        MnaElement.Resistor("R", 1, 2, r),
        MnaElement.Inductor("L", 2, 0, l, initialCurrentA = iInitialA),
      ),
    )
    val mna = when (val res = MnaCircuitSolver.solveTransient(circuit, tStop, dt, TransientMethod.TRAPEZOIDAL_BE_STARTUP)) {
      is CircuitResult.Ok -> res.value
      is CircuitResult.Err -> return res
    }
    val mnaTimes = mna.copyTimes()
    val mnaI = mna.copyBranchTrace("L")
    val count = minOf(mnaTimes.size, mnaI.size)
    val timesTau = DoubleArray(count)
    val anaI = DoubleArray(count)
    val anaVl = DoubleArray(count)
    var maxErr = 0.0
    for (i in 0 until count) {
      val t = mnaTimes[i]
      timesTau[i] = t / tau
      val pt = when (val res = CircuitAnalysisEngine.rlStepResponse(r, l, vSourceV, iInitialA, t)) {
        is CircuitResult.Ok -> res.value
        is CircuitResult.Err -> return res
      }
      anaI[i] = pt.capacitorVoltageOrInductorCurrent
      anaVl[i] = pt.complementaryBranchQuantity
      maxErr = max(maxErr, abs(anaI[i] - mnaI[i]))
    }

    val tProbe = probeTau * tau
    val p = when (val res = CircuitAnalysisEngine.rlStepResponse(r, l, vSourceV, iInitialA, tProbe)) {
      is CircuitResult.Ok -> res.value
      is CircuitResult.Err -> return res
    }
    val mnaAligned = if (mnaI.size == count) mnaI else mnaI.copyOf(count)
    return CircuitResult.Ok(
      RlCircuitSummary(
        tauS = tau,
        timesTau = timesTau,
        analyticIA = anaI,
        mnaIA = mnaAligned,
        analyticVlV = anaVl,
        probeTimeS = tProbe,
        probeIA = p.capacitorVoltageOrInductorCurrent,
        probeVlV = p.complementaryBranchQuantity,
        storedEnergyMj = p.energyStoredJ * 1e3,
        initialIA = iInitialA,
        finalIA = vSourceV / r,
        maxMnaErrorA = maxErr,
      ),
    )
  }

  // --- C47: Ideal LC oscillations ---
  data class LcOscillationSummary(
    val resonantFreqHz: Double,
    val periodMs: Double,
    val timesMs: DoubleArray,
    val vcV: DoubleArray,
    val electricEnergyMj: DoubleArray,
    val magneticEnergyMj: DoubleArray,
    val probeTimeMs: Double,
    val probeVcV: Double,
    val probeIMa: Double,
    val totalEnergyMj: Double,
    val maxEnergyDriftMj: Double,
  )

  /**
   * Evaluates an ideal lossless LC tank (`R = 0`) over two oscillation periods.
   * Reuses [CircuitAnalysisEngine.seriesRlcStepResponse] with `R = 0`.
   */
  fun evaluateLcOscillation(
    lMh: Double,
    cUf: Double,
    vc0V: Double,
    i0Ma: Double = 0.0,
    probeFraction: Double = 0.25,
  ): CircuitResult<LcOscillationSummary> {
    validatePositiveBounded("lMh", lMh, 1e-3, 1e5)?.let { return CircuitResult.Err(it) }
    validatePositiveBounded("cUf", cUf, 1e-4, 1e5)?.let { return CircuitResult.Err(it) }
    validateFiniteBounded("vc0V", vc0V, -MAX_ABS_VOLTAGE_OR_CURRENT, MAX_ABS_VOLTAGE_OR_CURRENT)?.let { return CircuitResult.Err(it) }
    validateFiniteBounded("i0Ma", i0Ma, -MAX_ABS_VOLTAGE_OR_CURRENT, MAX_ABS_VOLTAGE_OR_CURRENT)?.let { return CircuitResult.Err(it) }
    validateFiniteBounded("probeFraction", probeFraction, 0.0, 1.0)?.let { return CircuitResult.Err(it) }

    val l = lMh * 1e-3
    val c = cUf * 1e-6
    val i0 = i0Ma * 1e-3
    val w0 = 1.0 / sqrt(l * c)
    if (!w0.isFinite() || w0 <= 0.0) {
      return CircuitResult.Err(CircuitFailure.NonFiniteOutput("LC resonant angular frequency is not positive finite"))
    }
    val f0 = w0 / TWO_PI
    val period = 1.0 / f0
    val tStop = 2.0 * period
    val n = 120
    val timesMs = DoubleArray(n)
    val vcArr = DoubleArray(n)
    val uE = DoubleArray(n)
    val uM = DoubleArray(n)
    val e0 = 0.5 * c * vc0V * vc0V + 0.5 * l * i0 * i0
    var maxDrift = 0.0

    for (idx in 0 until n) {
      val t = tStop * idx / (n - 1)
      timesMs[idx] = t * 1e3
      val pt = when (val res = CircuitAnalysisEngine.seriesRlcStepResponse(0.0, l, c, 0.0, vc0V, i0, t)) {
        is CircuitResult.Ok -> res.value
        is CircuitResult.Err -> return res
      }
      vcArr[idx] = pt.capacitorVoltageAtTV
      val ue = 0.5 * c * pt.capacitorVoltageAtTV * pt.capacitorVoltageAtTV
      val um = 0.5 * l * pt.currentAtTA * pt.currentAtTA
      uE[idx] = ue * 1e3
      uM[idx] = um * 1e3
      maxDrift = max(maxDrift, abs((ue + um) - e0))
    }

    val tProbe = probeFraction * tStop
    val pp = when (val res = CircuitAnalysisEngine.seriesRlcStepResponse(0.0, l, c, 0.0, vc0V, i0, tProbe)) {
      is CircuitResult.Ok -> res.value
      is CircuitResult.Err -> return res
    }
    return CircuitResult.Ok(
      LcOscillationSummary(
        resonantFreqHz = f0,
        periodMs = period * 1e3,
        timesMs = timesMs,
        vcV = vcArr,
        electricEnergyMj = uE,
        magneticEnergyMj = uM,
        probeTimeMs = tProbe * 1e3,
        probeVcV = pp.capacitorVoltageAtTV,
        probeIMa = pp.currentAtTA * 1e3,
        totalEnergyMj = e0 * 1e3,
        maxEnergyDriftMj = maxDrift * 1e3,
      ),
    )
  }

  // --- C48–C50, C52: Series & Parallel RLC second-order transients ---
  data class RlcSecondOrderSummary(
    val isParallel: Boolean,
    val isStepResponse: Boolean,
    val regime: RlcDampingRegime,
    val alphaNeperPerS: Double,
    val omega0RadPerS: Double,
    val dampedOmegaRadPerS: Double?,
    val zeta: Double,
    val qualityFactorQ: Double?,
    val logDecrement: Double?,
    val timesMs: DoubleArray,
    val responseCurve: DoubleArray, // V_C(t)
    val complementaryCurve: DoubleArray, // I_L(t) in mA
    val mnaComparisonV: DoubleArray,
    val maxMnaErrorV: Double,
  )

  /**
   * Evaluates second-order series or parallel RLC transient behavior cross-checked against
   * [MnaCircuitSolver.solveTransient].
   *
   * - **Series (`isParallel = false`):**
   *   - `stepMode = true`: DC voltage step `V_s = vSourceOrInitV` with `V_C(0) = 0, I_L(0) = 0`.
   *   - `stepMode = false`: source-free natural decay from `V_C(0) = vSourceOrInitV, I_L(0) = 0`.
   * - **Parallel (`isParallel = true`):**
   *   - `stepMode = true`: DC current step `I_s = vSourceOrInitV / R` with `V(0) = 0, I_L(0) = 0`
   *     so `dV/dt(0) = I_s / C`, `V(∞) = 0`, and `I_L(∞) = I_s`.
   *   - `stepMode = false`: source-free natural decay from `V(0) = vSourceOrInitV, I_L(0) = 0`
   *     so `dV/dt(0) = -V(0) / (RC)`.
   */
  fun evaluateRlcTransient(
    isParallel: Boolean,
    rOhm: Double,
    lMh: Double,
    cUf: Double,
    vSourceOrInitV: Double,
    stepMode: Boolean = true,
  ): CircuitResult<RlcSecondOrderSummary> {
    validatePositiveBounded("rOhm", rOhm, 0.1, 1e6)?.let { return CircuitResult.Err(it) }
    validatePositiveBounded("lMh", lMh, 1e-3, 1e5)?.let { return CircuitResult.Err(it) }
    validatePositiveBounded("cUf", cUf, 1e-4, 1e5)?.let { return CircuitResult.Err(it) }
    validateFiniteBounded("vSourceOrInitV", vSourceOrInitV, -MAX_ABS_VOLTAGE_OR_CURRENT, MAX_ABS_VOLTAGE_OR_CURRENT)?.let { return CircuitResult.Err(it) }

    val r = rOhm
    val l = lMh * 1e-3
    val c = cUf * 1e-6
    val w0 = 1.0 / sqrt(l * c)
    if (!w0.isFinite() || w0 <= 0.0) {
      return CircuitResult.Err(CircuitFailure.NonFiniteOutput("RLC natural frequency is not positive finite"))
    }
    val period = TWO_PI / w0
    val alpha = if (isParallel) 1.0 / (2.0 * r * c) else r / (2.0 * l)
    val zeta = alpha / w0
    val q = if (isParallel) r * sqrt(c / l) else (1.0 / r) * sqrt(l / c)
    val logDec = if (zeta < 1.0 - 1e-6) TWO_PI * zeta / sqrt(1.0 - zeta * zeta) else null

    val slowTau = if (zeta > 1.0 + 1e-6) {
      val slowPoleMag = alpha - sqrt(alpha * alpha - w0 * w0)
      if (slowPoleMag > 1e-9) 1.0 / slowPoleMag else 4.0 * period
    } else if (alpha > 1e-9) {
      1.0 / alpha
    } else {
      4.0 * period
    }
    val tStop = minOf(max(3.5 * period, 5.0 * slowTau), 12.0 * period)
    val steps = 320
    val dt = tStop / steps
    val timesMs = DoubleArray(steps + 1)
    val vcCurve = DoubleArray(steps + 1)
    val iCurveMa = DoubleArray(steps + 1)

    val regime: RlcDampingRegime
    val wd: Double?

    if (!isParallel) {
      val vSrc = if (stepMode) vSourceOrInitV else 0.0
      val v0 = if (stepMode) 0.0 else vSourceOrInitV
      val s0 = when (val res = CircuitAnalysisEngine.seriesRlcStepResponse(r, l, c, vSrc, v0, 0.0, 0.0)) {
        is CircuitResult.Ok -> res.value
        is CircuitResult.Err -> return res
      }
      regime = s0.regime
      wd = s0.dampedFreqRadPerS
      for (k in 0..steps) {
        val t = tStop * k / steps
        timesMs[k] = t * 1e3
        val pt = when (val res = CircuitAnalysisEngine.seriesRlcStepResponse(r, l, c, vSrc, v0, 0.0, t)) {
          is CircuitResult.Ok -> res.value
          is CircuitResult.Err -> return res
        }
        vcCurve[k] = pt.capacitorVoltageAtTV
        iCurveMa[k] = pt.currentAtTA * 1e3
      }
      val mnaCircuit = MnaCircuit(
        listOf(
          MnaElement.VoltageSource("Vs", 1, 0, vSrc),
          MnaElement.Resistor("R", 1, 2, r),
          MnaElement.Inductor("L", 2, 3, l, initialCurrentA = 0.0),
          MnaElement.Capacitor("C", 3, 0, c, initialVoltageV = v0),
        ),
      )
      val mna = when (val res = MnaCircuitSolver.solveTransient(mnaCircuit, tStop, dt, TransientMethod.TRAPEZOIDAL_BE_STARTUP)) {
        is CircuitResult.Ok -> res.value
        is CircuitResult.Err -> return res
      }
      val mnaV = mna.copyNodeTrace(3)
      val count = minOf(steps + 1, mnaV.size)
      var maxErr = 0.0
      for (k in 0 until count) maxErr = max(maxErr, abs(vcCurve[k] - mnaV[k]))
      val mnaAligned = if (mnaV.size == count) mnaV else mnaV.copyOf(count)
      return CircuitResult.Ok(
        RlcSecondOrderSummary(false, stepMode, regime, alpha, w0, wd, zeta, q, logDec, timesMs.copyOf(count), vcCurve.copyOf(count), iCurveMa.copyOf(count), mnaAligned, maxErr),
      )
    } else {
      val iStepA = if (stepMode) vSourceOrInitV / r else 0.0
      val vInit = if (stepMode) 0.0 else vSourceOrInitV
      val dv0 = if (stepMode) iStepA / c else -vInit / (r * c)
      regime = when {
        abs(zeta - 1.0) <= 1e-6 -> RlcDampingRegime.CRITICALLY_DAMPED
        zeta < 1.0 -> RlcDampingRegime.UNDERDAMPED
        else -> RlcDampingRegime.OVERDAMPED
      }
      wd = if (regime == RlcDampingRegime.UNDERDAMPED) w0 * sqrt(1.0 - zeta * zeta) else null
      for (k in 0..steps) {
        val t = tStop * k / steps
        timesMs[k] = t * 1e3
        val v: Double
        val dv: Double
        when (regime) {
          RlcDampingRegime.CRITICALLY_DAMPED -> {
            val c1 = vInit
            val c2 = dv0 + alpha * vInit
            val e = exp(-alpha * t)
            v = (c1 + c2 * t) * e
            dv = (c2 - alpha * (c1 + c2 * t)) * e
          }
          RlcDampingRegime.UNDERDAMPED -> {
            val omegaD = wd!!
            val c1 = vInit
            val c2 = (dv0 + alpha * vInit) / omegaD
            val e = exp(-alpha * t)
            val ct = cos(omegaD * t)
            val st = sin(omegaD * t)
            val y = c1 * ct + c2 * st
            val dy = -c1 * omegaD * st + c2 * omegaD * ct
            v = e * y
            dv = e * (dy - alpha * y)
          }
          else -> {
            val beta = sqrt(alpha * alpha - w0 * w0)
            val s1 = -alpha + beta
            val s2 = -alpha - beta
            val c1 = (dv0 - s2 * vInit) / (s1 - s2)
            val c2 = vInit - c1
            val e1 = exp(s1 * t)
            val e2 = exp(s2 * t)
            v = c1 * e1 + c2 * e2
            dv = c1 * s1 * e1 + c2 * s2 * e2
          }
        }
        vcCurve[k] = v
        // By KCL: I_L(t) = I_s - V(t)/R - C*dV/dt
        iCurveMa[k] = (iStepA - v / r - c * dv) * 1e3
      }
      val elements = buildList {
        if (stepMode) add(MnaElement.CurrentSource("Is", 0, 1, iStepA))
        add(MnaElement.Resistor("R", 1, 0, r))
        add(MnaElement.Inductor("L", 1, 0, l, initialCurrentA = 0.0))
        add(MnaElement.Capacitor("C", 1, 0, c, initialVoltageV = vInit))
      }
      val mnaCircuit = MnaCircuit(elements)
      val mna = when (val res = MnaCircuitSolver.solveTransient(mnaCircuit, tStop, dt, TransientMethod.TRAPEZOIDAL_BE_STARTUP)) {
        is CircuitResult.Ok -> res.value
        is CircuitResult.Err -> return res
      }
      val mnaV = mna.copyNodeTrace(1)
      val count = minOf(steps + 1, mnaV.size)
      var maxErr = 0.0
      for (k in 0 until count) maxErr = max(maxErr, abs(vcCurve[k] - mnaV[k]))
      val mnaAligned = if (mnaV.size == count) mnaV else mnaV.copyOf(count)
      return CircuitResult.Ok(
        RlcSecondOrderSummary(true, stepMode, regime, alpha, w0, wd, zeta, q, logDec, timesMs.copyOf(count), vcCurve.copyOf(count), iCurveMa.copyOf(count), mnaAligned, maxErr),
      )
    }
  }

  // --- C51: First-order piecewise-constant pulse response (RC or RL) ---
  data class FirstOrderPulseResult(
    val isRl: Boolean,
    val tauS: Double,
    val pulseWidthTau: Double,
    val timesTau: DoubleArray,
    val stateValues: DoubleArray, // V_C (V) for RC, I_L (A) for RL
    val valueAtEdge: Double,
    val finalValue: Double,
    val edgeDiscontinuity: Double,
    val isContinuousAcrossEdge: Boolean,
  )

  /**
   * Evaluates a piecewise-constant rectangular pulse of duration `pulseWidthTau * τ`
   * driving an RC (`reactiveScaled` = C in µF) or RL (`reactiveScaled` = L in mH) circuit.
   *
   * Computes left- and right-hand state limits across the falling switching edge to verify
   * continuity of `V_C(t)` or `I_L(t)` numerically rather than assuming it.
   */
  fun evaluateFirstOrderPulse(
    isRl: Boolean,
    rOhm: Double,
    reactiveScaled: Double, // C in µF for RC, L in mH for RL
    amplitude: Double,
    pulseWidthTau: Double,
  ): CircuitResult<FirstOrderPulseResult> {
    validatePositiveBounded("rOhm", rOhm, 0.1, 1e6)?.let { return CircuitResult.Err(it) }
    validatePositiveBounded(if (isRl) "lMh" else "cUf", reactiveScaled, 1e-6, 1e6)?.let { return CircuitResult.Err(it) }
    validateFiniteBounded("amplitude", amplitude, -MAX_ABS_VOLTAGE_OR_CURRENT, MAX_ABS_VOLTAGE_OR_CURRENT)?.let { return CircuitResult.Err(it) }
    validatePositiveBounded("pulseWidthTau", pulseWidthTau, 0.05, 15.0)?.let { return CircuitResult.Err(it) }

    val r = rOhm
    val reactiveSi = if (isRl) reactiveScaled * 1e-3 else reactiveScaled * 1e-6
    val tau = if (isRl) reactiveSi / r else r * reactiveSi
    if (!tau.isFinite() || tau <= 0.0) {
      return CircuitResult.Err(CircuitFailure.NonFiniteOutput("First-order time constant τ is not positive finite"))
    }
    val pw = pulseWidthTau
    val tEdge = pw * tau
    val tStop = max(5.0, pw + 3.5) * tau
    val n = 100
    val timesTau = DoubleArray(n)
    val values = DoubleArray(n)

    fun evalStep(vSrc: Double, init: Double, t: Double): CircuitResult<Double> {
      val res = if (isRl) {
        CircuitAnalysisEngine.rlStepResponse(r, reactiveSi, vSrc, init, t)
      } else {
        CircuitAnalysisEngine.rcStepResponse(r, reactiveSi, vSrc, init, t)
      }
      return when (res) {
        is CircuitResult.Ok -> CircuitResult.Ok(res.value.capacitorVoltageOrInductorCurrent)
        is CircuitResult.Err -> res
      }
    }

    val edgeLeft = when (val res = evalStep(amplitude, 0.0, tEdge)) {
      is CircuitResult.Ok -> res.value
      is CircuitResult.Err -> return res
    }
    val edgeRight = when (val res = evalStep(0.0, edgeLeft, 0.0)) {
      is CircuitResult.Ok -> res.value
      is CircuitResult.Err -> return res
    }
    val eps = 1e-6 * tau
    val nearMinus = when (val res = evalStep(amplitude, 0.0, max(0.0, tEdge - eps))) {
      is CircuitResult.Ok -> res.value
      is CircuitResult.Err -> return res
    }
    val nearPlus = when (val res = evalStep(0.0, edgeLeft, eps)) {
      is CircuitResult.Ok -> res.value
      is CircuitResult.Err -> return res
    }
    val scale = max(1.0, abs(if (isRl) amplitude / r else amplitude))
    val edgeDiscontinuity = max(abs(edgeRight - edgeLeft), abs(nearPlus - nearMinus))
    val isContinuous = edgeDiscontinuity <= 1e-4 * scale

    for (i in 0 until n) {
      val t = tStop * i / (n - 1)
      timesTau[i] = t / tau
      values[i] = if (t <= tEdge) {
        when (val res = evalStep(amplitude, 0.0, t)) {
          is CircuitResult.Ok -> res.value
          is CircuitResult.Err -> return res
        }
      } else {
        when (val res = evalStep(0.0, edgeLeft, t - tEdge)) {
          is CircuitResult.Ok -> res.value
          is CircuitResult.Err -> return res
        }
      }
    }
    return CircuitResult.Ok(
      FirstOrderPulseResult(
        isRl = isRl,
        tauS = tau,
        pulseWidthTau = pw,
        timesTau = timesTau,
        stateValues = values,
        valueAtEdge = edgeLeft,
        finalValue = values.last(),
        edgeDiscontinuity = edgeDiscontinuity,
        isContinuousAcrossEdge = isContinuous,
      ),
    )
  }

  // --- C53–C56: AC Fundamentals, Sinusoids, Peak/RMS & Frequency/Phase ---
  data class SinusoidalAcSummary(
    val frequencyHz: Double,
    val periodMs: Double,
    val omegaRadPerS: Double,
    val timeShiftMs: Double,
    val vPeakV: Double,
    val vPeakToPeakV: Double,
    val vAcRmsV: Double,
    val vRmsV: Double,
    val vFullCycleAvgV: Double,
    val vHalfCycleRectAvgV: Double,
    val iPeakA: Double,
    val iRmsA: Double,
    val phaseDeg: Double,
    val phaseRelationshipLabel: String,
    val timesMs: DoubleArray,
    val voltageTraceV: DoubleArray,
    val currentTraceScaledV: DoubleArray,
  )

  /**
   * Evaluates sinusoidal voltage `v(t) = V_dc + V_p sin(ωt)` and current `i(t) = I_p sin(ωt - φ)`.
   * Peak inputs ([vPeakV], [iPeakA]) are strictly peak amplitudes; RMS uses `V_p/√2` for the AC
   * component and `√(V_dc² + V_p²/2)` for the total waveform.
   *
   * [vHalfCycleRectAvgV] is the exact full-wave rectified mean `(1/T) ∫₀ᵀ |V_dc + V_p sin(ωt)| dt`
   * evaluated numerically over one full cycle (reduces to `2 V_p / π` when `V_dc = 0`).
   */
  fun evaluateSinusoidalAc(
    vPeakV: Double,
    iPeakA: Double,
    frequencyHz: Double,
    phaseDeg: Double,
    dcOffsetV: Double = 0.0,
  ): CircuitResult<SinusoidalAcSummary> {
    validateFiniteBounded("vPeakV", vPeakV, 0.0, MAX_ABS_VOLTAGE_OR_CURRENT)?.let { return CircuitResult.Err(it) }
    validateFiniteBounded("iPeakA", iPeakA, 0.0, MAX_ABS_VOLTAGE_OR_CURRENT)?.let { return CircuitResult.Err(it) }
    validatePositiveBounded("frequencyHz", frequencyHz, 1e-3, 1e6)?.let { return CircuitResult.Err(it) }
    validateFiniteBounded("phaseDeg", phaseDeg, -360.0, 360.0)?.let { return CircuitResult.Err(it) }
    validateFiniteBounded("dcOffsetV", dcOffsetV, -MAX_ABS_VOLTAGE_OR_CURRENT, MAX_ABS_VOLTAGE_OR_CURRENT)?.let { return CircuitResult.Err(it) }

    val w = TWO_PI * frequencyHz
    val tPer = 1.0 / frequencyHz
    val phiRad = phaseDeg * PI / 180.0
    val vAcRms = CircuitAnalysisEngine.peakToRms(vPeakV)
    val vRms = sqrt(dcOffsetV * dcOffsetV + vAcRms * vAcRms)
    val iRms = CircuitAnalysisEngine.peakToRms(iPeakA)
    val timeShiftMs = (phaseDeg / 360.0) * tPer * 1e3

    // Exact full-wave rectified average over one period using composite trapezoidal rule on periodic integrand.
    val quadN = 512
    var rectSum = 0.0
    for (k in 0 until quadN) {
      val theta = TWO_PI * k / quadN
      rectSum += abs(dcOffsetV + vPeakV * sin(theta))
    }
    val rectAvg = rectSum / quadN

    if (!w.isFinite() || !vRms.isFinite() || !iRms.isFinite() || !rectAvg.isFinite()) {
      return CircuitResult.Err(CircuitFailure.NonFiniteOutput("Sinusoidal AC output is non-finite"))
    }

    val rel = when {
      abs(phaseDeg) < 0.5 -> "In phase"
      phaseDeg > 0.0 -> "V leads I by %.0f°".format(phaseDeg)
      else -> "I leads V by %.0f°".format(-phaseDeg)
    }

    val n = 96
    val ts = DoubleArray(n)
    val vs = DoubleArray(n)
    val isScaled = DoubleArray(n)
    val refAmp = if (vPeakV > 1e-6) vPeakV else max(1.0, abs(dcOffsetV))
    val scale = if (iPeakA > 1e-6) (refAmp * 0.75) / iPeakA else 1.0
    for (k in 0 until n) {
      val t = 2.0 * tPer * k / (n - 1)
      ts[k] = t * 1e3
      vs[k] = dcOffsetV + vPeakV * sin(w * t)
      isScaled[k] = iPeakA * sin(w * t - phiRad) * scale
    }
    return CircuitResult.Ok(
      SinusoidalAcSummary(
        frequencyHz = frequencyHz,
        periodMs = tPer * 1e3,
        omegaRadPerS = w,
        timeShiftMs = timeShiftMs,
        vPeakV = vPeakV,
        vPeakToPeakV = 2.0 * vPeakV,
        vAcRmsV = vAcRms,
        vRmsV = vRms,
        vFullCycleAvgV = dcOffsetV,
        vHalfCycleRectAvgV = rectAvg,
        iPeakA = iPeakA,
        iRmsA = iRms,
        phaseDeg = phaseDeg,
        phaseRelationshipLabel = rel,
        timesMs = ts,
        voltageTraceV = vs,
        currentTraceScaledV = isScaled,
      ),
    )
  }

  // --- C57–C61: AC through R, C, L & Reactances ---
  enum class AcComponentType(val label: String) {
    RESISTOR("Resistor (R)"),
    CAPACITOR("Capacitor (C)"),
    INDUCTOR("Inductor (L)"),
  }

  data class SingleComponentAcResult(
    val component: AcComponentType,
    val frequencyHz: Double,
    val vRmsV: Double,
    val vPeakV: Double,
    val impedance: Complex,
    val magnitudeOhm: Double,
    val reactanceOhm: Double,
    val phaseDeg: Double,
    val iRmsA: Double,
    val iPeakA: Double,
    val avgPowerW: Double,
    val phaseRelation: String,
    val freqsHz: DoubleArray,
    val zMagSweepOhm: DoubleArray,
    val timesMs: DoubleArray,
    val vWave: DoubleArray,
    val iWaveScaled: DoubleArray,
  )

  /**
   * Evaluates steady-state AC excitation of an ideal single element (`R`, `C`, or `L`) under
   * the `e^{+jωt}` convention and Passive Sign Convention using strictly RMS voltage input.
   */
  fun evaluateSingleComponentAc(
    component: AcComponentType,
    vRmsV: Double,
    frequencyHz: Double,
    rOhm: Double,
    cUf: Double,
    lMh: Double,
  ): CircuitResult<SingleComponentAcResult> {
    validateFiniteBounded("vRmsV", vRmsV, 0.0, MAX_ABS_VOLTAGE_OR_CURRENT)?.let { return CircuitResult.Err(it) }
    validatePositiveBounded("frequencyHz", frequencyHz, 1e-3, 1e6)?.let { return CircuitResult.Err(it) }
    when (component) {
      AcComponentType.RESISTOR -> validatePositiveBounded("rOhm", rOhm, 1e-3, 1e8)?.let { return CircuitResult.Err(it) }
      AcComponentType.CAPACITOR -> validatePositiveBounded("cUf", cUf, 1e-6, 1e6)?.let { return CircuitResult.Err(it) }
      AcComponentType.INDUCTOR -> validatePositiveBounded("lMh", lMh, 1e-6, 1e6)?.let { return CircuitResult.Err(it) }
    }

    val w = TWO_PI * frequencyHz
    val z = when (component) {
      AcComponentType.RESISTOR -> Complex(rOhm, 0.0)
      AcComponentType.CAPACITOR -> when (val res = CircuitAnalysisEngine.capacitorImpedance(cUf * 1e-6, w)) {
        is CircuitResult.Ok -> res.value
        is CircuitResult.Err -> return res
      }
      AcComponentType.INDUCTOR -> CircuitAnalysisEngine.inductorImpedance(lMh * 1e-3, w)
    }
    val zMag = z.abs()
    if (!zMag.isFinite() || zMag <= 0.0) {
      return CircuitResult.Err(CircuitFailure.NonFiniteOutput("Component impedance magnitude is not positive finite"))
    }
    val iRms = vRmsV / zMag
    val vPeak = CircuitAnalysisEngine.rmsToPeak(vRmsV)
    val iPeak = CircuitAnalysisEngine.rmsToPeak(iRms)
    val phaseDeg = z.arg() * 180.0 / PI
    val avgPower = if (component == AcComponentType.RESISTOR) vRmsV * iRms else 0.0
    if (!iRms.isFinite() || !phaseDeg.isFinite() || !avgPower.isFinite()) {
      return CircuitResult.Err(CircuitFailure.NonFiniteOutput("Single-component AC output is non-finite"))
    }

    val rel = when (component) {
      AcComponentType.RESISTOR -> "In phase (φ = 0°)"
      AcComponentType.CAPACITOR -> "I leads V by 90° (φ = −90°)"
      AcComponentType.INDUCTOR -> "V leads I by 90° (φ = +90°)"
    }

    val fMin = if (frequencyHz in 10.0..2000.0) 10.0 else frequencyHz * 0.2
    val fMax = if (frequencyHz in 10.0..2000.0) 2000.0 else frequencyHz * 5.0
    val logMin = log10(fMin)
    val logMax = log10(fMax)
    val nf = 48
    val freqs = DoubleArray(nf)
    val zSweep = DoubleArray(nf)
    for (k in 0 until nf) {
      val fk = 10.0.pow(logMin + (logMax - logMin) * k / (nf - 1))
      freqs[k] = fk
      val wk = TWO_PI * fk
      val zk = when (component) {
        AcComponentType.RESISTOR -> rOhm
        AcComponentType.CAPACITOR -> 1.0 / (wk * cUf * 1e-6)
        AcComponentType.INDUCTOR -> wk * lMh * 1e-3
      }
      zSweep[k] = zk
    }

    val nw = 72
    val tPer = 1.0 / frequencyHz
    val ts = DoubleArray(nw)
    val vs = DoubleArray(nw)
    val isS = DoubleArray(nw)
    val phiRad = z.arg()
    for (k in 0 until nw) {
      val t = 1.5 * tPer * k / (nw - 1)
      ts[k] = t * 1e3
      vs[k] = sin(w * t)
      isS[k] = 0.8 * sin(w * t - phiRad)
    }
    return CircuitResult.Ok(
      SingleComponentAcResult(
        component = component,
        frequencyHz = frequencyHz,
        vRmsV = vRmsV,
        vPeakV = vPeak,
        impedance = z,
        magnitudeOhm = zMag,
        reactanceOhm = z.im,
        phaseDeg = phaseDeg,
        iRmsA = iRms,
        iPeakA = iPeak,
        avgPowerW = avgPower,
        phaseRelation = rel,
        freqsHz = freqs,
        zMagSweepOhm = zSweep,
        timesMs = ts,
        vWave = vs,
        iWaveScaled = isS,
      ),
    )
  }

  // --- C62–C63: Complex Impedance & Phasors (cross-checked with MNA solveAc!) ---
  data class ImpedancePhasorResult(
    val isParallel: Boolean,
    val vRmsV: Double,
    val frequencyHz: Double,
    val impedance: Complex,
    val admittance: Complex,
    val magnitudeOhm: Double,
    val phaseDeg: Double,
    val sourceCurrentRms: Complex,
    val phasorArrows: List<Pair<String, Complex>>,
    val mnaErrorA: Double,
  )

  /**
   * Evaluates complex impedance, admittance, RMS source current, and branch phasors for a series
   * or parallel RLC network under `e^{+jωt}` convention, cross-checked against [MnaCircuitSolver.solveAc].
   */
  fun evaluateImpedanceAndPhasors(
    isParallel: Boolean,
    vRmsV: Double,
    frequencyHz: Double,
    rOhm: Double,
    lMh: Double,
    cUf: Double,
  ): CircuitResult<ImpedancePhasorResult> {
    validateFiniteBounded("vRmsV", vRmsV, 0.0, MAX_ABS_VOLTAGE_OR_CURRENT)?.let { return CircuitResult.Err(it) }
    validatePositiveBounded("frequencyHz", frequencyHz, 1e-3, 1e6)?.let { return CircuitResult.Err(it) }
    validatePositiveBounded("rOhm", rOhm, 1e-3, 1e8)?.let { return CircuitResult.Err(it) }
    validatePositiveBounded("lMh", lMh, 1e-6, 1e6)?.let { return CircuitResult.Err(it) }
    validatePositiveBounded("cUf", cUf, 1e-6, 1e6)?.let { return CircuitResult.Err(it) }

    val r = rOhm
    val l = lMh * 1e-3
    val c = cUf * 1e-6
    val w = TWO_PI * frequencyHz
    val z = when (
      val res = if (isParallel) {
        CircuitAnalysisEngine.parallelRlcImpedance(r, l, c, w)
      } else {
        CircuitAnalysisEngine.seriesRlcImpedance(r, l, c, w)
      }
    ) {
      is CircuitResult.Ok -> res.value
      is CircuitResult.Err -> return res
    }
    val zMag = z.abs()
    if (!zMag.isFinite() || zMag <= 0.0) {
      return CircuitResult.Err(CircuitFailure.SingularNetwork("Equivalent RLC impedance is zero or non-finite"))
    }
    val y = z.reciprocal()
    val vPhasor = Complex(vRmsV, 0.0)
    val iPhasor = vPhasor / z
    val zc = when (val res = CircuitAnalysisEngine.capacitorImpedance(c, w)) {
      is CircuitResult.Ok -> res.value
      is CircuitResult.Err -> return res
    }
    val zl = CircuitAnalysisEngine.inductorImpedance(l, w)

    val arrows = if (!isParallel) {
      listOf(
        "V_R" to iPhasor * r,
        "V_L" to iPhasor * zl,
        "V_C" to iPhasor * zc,
        "V_tot" to vPhasor,
      )
    } else {
      listOf(
        "I_R" to vPhasor / r,
        "I_L" to vPhasor / zl,
        "I_C" to vPhasor / zc,
        "I_tot" to iPhasor,
      )
    }

    val mnaCircuit = if (isParallel) {
      MnaCircuit(
        listOf(
          MnaElement.VoltageSource("Vs", 1, 0, 0.0, acPhasorV = vPhasor),
          MnaElement.Resistor("R", 1, 0, r),
          MnaElement.Inductor("L", 1, 0, l),
          MnaElement.Capacitor("C", 1, 0, c),
        ),
      )
    } else {
      MnaCircuit(
        listOf(
          MnaElement.VoltageSource("Vs", 1, 0, 0.0, acPhasorV = vPhasor),
          MnaElement.Resistor("R", 1, 2, r),
          MnaElement.Inductor("L", 2, 3, l),
          MnaElement.Capacitor("C", 3, 0, c),
        ),
      )
    }
    val ac = when (val res = MnaCircuitSolver.solveAc(mnaCircuit, frequencyHz)) {
      is CircuitResult.Ok -> res.value
      is CircuitResult.Err -> return res
    }
    val iMna = ac.branchCurrent("Vs") * -1.0
    val err = (iMna - iPhasor).abs()
    if (!err.isFinite() || !y.re.isFinite() || !y.im.isFinite() || !iPhasor.abs().isFinite()) {
      return CircuitResult.Err(CircuitFailure.NonFiniteOutput("Impedance/phasor calculation produced non-finite output"))
    }

    return CircuitResult.Ok(
      ImpedancePhasorResult(isParallel, vRmsV, frequencyHz, z, y, zMag, z.arg() * 180.0 / PI, iPhasor, arrows, err),
    )
  }

  // --- C64–C66: Series / Parallel RLC AC Response & Resonance ---
  data class RlcResonanceSweepResult(
    val isParallel: Boolean,
    val vRmsV: Double,
    val resonance: RlcResonanceSummary,
    val operatingFreqHz: Double,
    val isWithinSweepWindow: Boolean,
    val isAtResonance: Boolean,
    val operatingZMagOhm: Double,
    val operatingPhaseDeg: Double,
    val operatingCurrentA: Double,
    val sweepMinHz: Double,
    val sweepMaxHz: Double,
    val sweepFreqsHz: DoubleArray,
    val sweepZMagOhm: DoubleArray,
    val sweepCurrentA: DoubleArray,
    val sweepPhaseDeg: DoubleArray,
  )

  /**
   * Evaluates series or parallel RLC AC steady-state response and log-frequency resonance sweep.
   *
   * [operatingFreqHz] is validated directly and **never silently clamped**; if it falls outside
   * `[f₀ * sweepMinRatio, f₀ * sweepMaxRatio]`, [isWithinSweepWindow] is `false` while operating
   * metrics remain exact at the requested frequency.
   */
  fun evaluateRlcResonanceSweep(
    isParallel: Boolean,
    vRmsV: Double,
    rOhm: Double,
    lMh: Double,
    cUf: Double,
    operatingFreqHz: Double,
    sweepMinRatio: Double = 0.2,
    sweepMaxRatio: Double = 4.0,
  ): CircuitResult<RlcResonanceSweepResult> {
    validateFiniteBounded("vRmsV", vRmsV, 0.0, MAX_ABS_VOLTAGE_OR_CURRENT)?.let { return CircuitResult.Err(it) }
    validatePositiveBounded("rOhm", rOhm, 1e-3, 1e8)?.let { return CircuitResult.Err(it) }
    validatePositiveBounded("lMh", lMh, 1e-6, 1e6)?.let { return CircuitResult.Err(it) }
    validatePositiveBounded("cUf", cUf, 1e-6, 1e6)?.let { return CircuitResult.Err(it) }
    validatePositiveBounded("operatingFreqHz", operatingFreqHz, 1e-3, 1e6)?.let { return CircuitResult.Err(it) }
    validatePositiveBounded("sweepMinRatio", sweepMinRatio, 0.01, 0.99)?.let { return CircuitResult.Err(it) }
    validatePositiveBounded("sweepMaxRatio", sweepMaxRatio, 1.01, 100.0)?.let { return CircuitResult.Err(it) }

    val r = rOhm
    val l = lMh * 1e-3
    val c = cUf * 1e-6
    val res = when (val rRes = CircuitAnalysisEngine.rlcResonance(r, l, c, isParallel)) {
      is CircuitResult.Ok -> rRes.value
      is CircuitResult.Err -> return rRes
    }
    if (!res.resonantFreqHz.isFinite() || res.resonantFreqHz <= 0.0) {
      return CircuitResult.Err(CircuitFailure.NonFiniteOutput("RLC resonant frequency is not positive finite"))
    }
    val zOp = when (
      val zRes = if (isParallel) {
        CircuitAnalysisEngine.parallelRlcImpedance(r, l, c, TWO_PI * operatingFreqHz)
      } else {
        CircuitAnalysisEngine.seriesRlcImpedance(r, l, c, TWO_PI * operatingFreqHz)
      }
    ) {
      is CircuitResult.Ok -> zRes.value
      is CircuitResult.Err -> return zRes
    }
    val zOpMag = zOp.abs()
    if (!zOpMag.isFinite() || zOpMag <= 0.0) {
      return CircuitResult.Err(CircuitFailure.NonFiniteOutput("Operating RLC impedance is not positive finite"))
    }

    val sweepMinHz = res.resonantFreqHz * sweepMinRatio
    val sweepMaxHz = res.resonantFreqHz * sweepMaxRatio
    val withinWindow = operatingFreqHz in sweepMinHz..sweepMaxHz
    val atResonance = abs(operatingFreqHz - res.resonantFreqHz) <= 0.01 * res.resonantFreqHz

    val n = 61
    val fLogMin = log10(sweepMinHz)
    val fLogMax = log10(sweepMaxHz)
    val freqs = DoubleArray(n)
    val zs = DoubleArray(n)
    val currs = DoubleArray(n)
    val phases = DoubleArray(n)
    for (k in 0 until n) {
      val fk = 10.0.pow(fLogMin + (fLogMax - fLogMin) * k / (n - 1))
      freqs[k] = fk
      val zk = when (
        val zRes = if (isParallel) {
          CircuitAnalysisEngine.parallelRlcImpedance(r, l, c, TWO_PI * fk)
        } else {
          CircuitAnalysisEngine.seriesRlcImpedance(r, l, c, TWO_PI * fk)
        }
      ) {
        is CircuitResult.Ok -> zRes.value
        is CircuitResult.Err -> return zRes
      }
      val zkMag = zk.abs()
      if (!zkMag.isFinite() || zkMag <= 0.0) {
        return CircuitResult.Err(CircuitFailure.NonFiniteOutput("Sweep impedance became non-finite at f=$fk Hz"))
      }
      zs[k] = zkMag
      currs[k] = vRmsV / zkMag
      phases[k] = zk.arg() * 180.0 / PI
    }
    return CircuitResult.Ok(
      RlcResonanceSweepResult(
        isParallel = isParallel,
        vRmsV = vRmsV,
        resonance = res,
        operatingFreqHz = operatingFreqHz,
        isWithinSweepWindow = withinWindow,
        isAtResonance = atResonance,
        operatingZMagOhm = zOpMag,
        operatingPhaseDeg = zOp.arg() * 180.0 / PI,
        operatingCurrentA = vRmsV / zOpMag,
        sweepMinHz = sweepMinHz,
        sweepMaxHz = sweepMaxHz,
        sweepFreqsHz = freqs,
        sweepZMagOhm = zs,
        sweepCurrentA = currs,
        sweepPhaseDeg = phases,
      ),
    )
  }

  // --- C67–C70: AC Power, Power Factor, Power Triangle & PFC ---
  data class AcPowerAndPfcResult(
    val power: AcPowerSummary,
    val pfc: PowerFactorCorrectionResult?,
    val correctedReactivePowerVar: Double?,
    val frequencyHz: Double,
    val timesMs: DoubleArray,
    val instantPowerW: DoubleArray,
    val statusNote: String,
  )

  /**
   * Evaluates instantaneous and average AC power, power factor, complex power triangle (`P, Q, S`),
   * and optional shunt-capacitor power factor correction using strictly RMS quantities.
   *
   * Sign convention: `+phaseDeg` = lagging (inductive load, `Q > 0`); `-phaseDeg` = leading
   * (capacitive load, `Q < 0`). Purely reactive loads (`|φ| = 90°`) produce `P ≈ 0` with no artificial clamp.
   */
  fun evaluateAcPowerAndPfc(
    vRmsV: Double,
    iRmsA: Double,
    phaseDeg: Double, // + = lagging (inductive load), - = leading (capacitive load)
    frequencyHz: Double,
    targetLaggingPf: Double = 0.95,
  ): CircuitResult<AcPowerAndPfcResult> {
    validateFiniteBounded("vRmsV", vRmsV, 0.0, MAX_ABS_VOLTAGE_OR_CURRENT)?.let { return CircuitResult.Err(it) }
    validateFiniteBounded("iRmsA", iRmsA, 0.0, MAX_ABS_VOLTAGE_OR_CURRENT)?.let { return CircuitResult.Err(it) }
    validateFiniteBounded("phaseDeg", phaseDeg, -90.0, 90.0)?.let { return CircuitResult.Err(it) }
    validatePositiveBounded("frequencyHz", frequencyHz, 1e-3, 1e6)?.let { return CircuitResult.Err(it) }
    validatePositiveBounded("targetLaggingPf", targetLaggingPf, 0.05, 1.0)?.let { return CircuitResult.Err(it) }

    val conv = CircuitConventions.PHASOR_CONVENTION
    val vPh = Phasors.fromPolar(vRmsV, 0.0, conv)
    val iPh = Phasors.fromPolar(iRmsA, -phaseDeg * PI / 180.0, conv)
    val pwr = CircuitAnalysisEngine.acPowerFromRmsPhasors(vPh, iPh)
    if (!pwr.realPowerW.isFinite() || !pwr.reactivePowerVar.isFinite() || !pwr.apparentPowerVA.isFinite()) {
      return CircuitResult.Err(CircuitFailure.NonFiniteOutput("AC power calculation produced non-finite output"))
    }

    val pfc = if (
      pwr.apparentPowerVA > 1e-9 &&
      pwr.isLaggingInductive &&
      pwr.realPowerW > 1e-6 &&
      pwr.powerFactor >= 0.01 &&
      pwr.powerFactor < targetLaggingPf
    ) {
      when (val r = CircuitAnalysisEngine.powerFactorCorrection(pwr.realPowerW, vRmsV, frequencyHz, pwr.powerFactor, targetLaggingPf)) {
        is CircuitResult.Ok -> r.value
        is CircuitResult.Err -> return r
      }
    } else null

    val correctedQ = pfc?.let { pwr.reactivePowerVar - it.requiredReactivePowerVar }

    val w = TWO_PI * frequencyHz
    val tPer = 1.0 / frequencyHz
    val n = 72
    val ts = DoubleArray(n)
    val ps = DoubleArray(n)
    val vp = pwr.voltagePeakV
    val ip = pwr.currentPeakA
    val phiRad = phaseDeg * PI / 180.0
    for (k in 0 until n) {
      val t = 2.0 * tPer * k / (n - 1)
      ts[k] = t * 1e3
      ps[k] = vp * sin(w * t) * ip * sin(w * t - phiRad)
    }

    val note = when {
      pwr.apparentPowerVA <= 1e-9 -> "Zero apparent power (V_rms or I_rms is zero)."
      abs(pwr.realPowerW) <= 1e-6 * max(1.0, pwr.apparentPowerVA) ->
        if (pwr.reactivePowerVar >= 0.0) "Purely inductive reactive load (P ≈ 0 W, Q > 0)."
        else "Purely capacitive reactive load (P ≈ 0 W, Q < 0)."
      pfc != null -> "Lagging (inductive) load: Q > 0; ideal shunt C cuts source I_rms."
      pwr.reactivePowerVar > 1e-6 -> "Lagging (inductive) load already meets or exceeds target PF."
      pwr.reactivePowerVar < -1e-6 -> "Leading (capacitive) load: Q < 0."
      else -> "Unity power factor (purely resistive)."
    }
    return CircuitResult.Ok(AcPowerAndPfcResult(pwr, pfc, correctedQ, frequencyHz, ts, ps, note))
  }

  // --- C71: Transformers (Ideal + Practical Equivalent with R_c || jX_m excitation branch) ---
  data class TransformerEvalResult(
    val isPractical: Boolean,
    val turnsRatio: Double,
    val vPrimaryRmsV: Double,
    val vSecondaryRmsV: Double,
    val iPrimaryRmsA: Double,
    val iSecondaryRmsA: Double,
    val iCoreRmsA: Double,
    val iMagRmsA: Double,
    val reflectedZOhm: Double,
    val inputPowerW: Double,
    val outputPowerW: Double,
    val qMagVar: Double,
    val rWindingOhm: Double,
    val xLeakOhm: Double,
    val rCoreOhm: Double,
    val xMagOhm: Double,
    val efficiencyPct: Double,
    val voltageRegulationPct: Double,
  )

  /**
   * Evaluates either an ideal lossless transformer (`V₂/V₁ = N₂/N₁`, `Z_ref = R_L / a²`) or an
   * illustrative practical primary-referred equivalent circuit consisting of:
   * - Parallel excitation branch `Y_exc = 1/R_c + 1/(j X_m)` representing core loss (`R_c`)
   *   and magnetizing reactance (`X_m`).
   * - Series winding impedance `Z_w = R_w + j X_l` in series with reflected load `R_L / a²`.
   *
   * This simplified lumped model does not represent saturation, hysteresis harmonics, or frequency-
   * dependent eddy-current/skin effects.
   */
  fun evaluateTransformer(
    isPractical: Boolean,
    n1: Double,
    n2: Double,
    vPrimaryRmsV: Double,
    rLoadOhm: Double,
    rWindingOhm: Double = 2.0,
    xLeakOhm: Double = 3.0,
    rCoreOhm: Double = 1500.0,
    xMagOhm: Double = 800.0,
  ): CircuitResult<TransformerEvalResult> {
    validatePositiveBounded("n1", n1, 1.0, 1e5)?.let { return CircuitResult.Err(it) }
    validatePositiveBounded("n2", n2, 1.0, 1e5)?.let { return CircuitResult.Err(it) }
    validateFiniteBounded("vPrimaryRmsV", vPrimaryRmsV, 0.0, MAX_ABS_VOLTAGE_OR_CURRENT)?.let { return CircuitResult.Err(it) }
    validatePositiveBounded("rLoadOhm", rLoadOhm, 0.01, 1e7)?.let { return CircuitResult.Err(it) }
    validateFiniteBounded("rWindingOhm", rWindingOhm, 0.0, 1e5)?.let { return CircuitResult.Err(it) }
    validateFiniteBounded("xLeakOhm", xLeakOhm, 0.0, 1e5)?.let { return CircuitResult.Err(it) }
    validatePositiveBounded("rCoreOhm", rCoreOhm, 1.0, 1e8)?.let { return CircuitResult.Err(it) }
    validatePositiveBounded("xMagOhm", xMagOhm, 1.0, 1e8)?.let { return CircuitResult.Err(it) }

    val a = n2 / n1
    if (!a.isFinite() || a <= 0.0) {
      return CircuitResult.Err(CircuitFailure.NonFiniteOutput("Transformer turns ratio a = N₂/N₁ is not positive finite"))
    }
    if (!isPractical) {
      val res = when (
        val r = CircuitAnalysisEngine.idealTransformer(n1, n2, Complex(vPrimaryRmsV, 0.0), Complex(rLoadOhm, 0.0))
      ) {
        is CircuitResult.Ok -> r.value
        is CircuitResult.Err -> return r
      }
      val v2 = res.secondaryVoltageV.abs()
      val i1 = res.primaryCurrentA.abs()
      val i2 = res.secondaryCurrentA.abs()
      val pOut = v2 * i2
      val zRef = res.reflectedPrimaryImpedanceOhm.abs()
      if (!v2.isFinite() || !i1.isFinite() || !i2.isFinite() || !pOut.isFinite() || !zRef.isFinite()) {
        return CircuitResult.Err(CircuitFailure.NonFiniteOutput("Ideal transformer output is non-finite"))
      }
      return CircuitResult.Ok(
        TransformerEvalResult(
          isPractical = false,
          turnsRatio = a,
          vPrimaryRmsV = vPrimaryRmsV,
          vSecondaryRmsV = v2,
          iPrimaryRmsA = i1,
          iSecondaryRmsA = i2,
          iCoreRmsA = 0.0,
          iMagRmsA = 0.0,
          reflectedZOhm = zRef,
          inputPowerW = pOut,
          outputPowerW = pOut,
          qMagVar = 0.0,
          rWindingOhm = 0.0,
          xLeakOhm = 0.0,
          rCoreOhm = Double.POSITIVE_INFINITY,
          xMagOhm = Double.POSITIVE_INFINITY,
          efficiencyPct = 100.0,
          voltageRegulationPct = 0.0,
        ),
      )
    }

    // Practical equivalent: parallel excitation branch (R_c || j X_m) + series (R_w + j X_l) + R_L/a²
    val v1Ph = Complex(vPrimaryRmsV, 0.0)
    val zLoadRef = Complex(rLoadOhm / (a * a), 0.0)
    val zSeries = Complex(rWindingOhm, xLeakOhm)
    val zLoadBranch = zSeries + zLoadRef
    val i1Load = v1Ph / zLoadBranch
    val yCore = Complex(1.0 / rCoreOhm, 0.0)
    val yMag = Complex(0.0, -1.0 / xMagOhm) // 1 / (j X_m) = -j / X_m
    val iCorePh = v1Ph * yCore
    val iMagPh = v1Ph * yMag
    val i1 = i1Load + iCorePh + iMagPh

    val v2Ref = i1Load * zLoadRef
    val v2 = v2Ref.abs() * a
    val i2 = v2 / rLoadOhm
    val pOut = i2 * i2 * rLoadOhm
    val sIn = v1Ph * i1.conj()
    val pIn = sIn.re
    val qMag = (vPrimaryRmsV * vPrimaryRmsV) / xMagOhm
    val efficiencyPct = if (pIn > 1e-12) ((pOut / pIn) * 100.0).coerceIn(0.0, 100.0) else 0.0
    val v2NoLoad = vPrimaryRmsV * a
    val vReg = if (v2 > 1e-12) ((v2NoLoad - v2) / v2) * 100.0 else 0.0

    if (!v2.isFinite() || !i1.abs().isFinite() || !pIn.isFinite() || !pOut.isFinite() || !vReg.isFinite()) {
      return CircuitResult.Err(CircuitFailure.NonFiniteOutput("Practical transformer output is non-finite"))
    }
    return CircuitResult.Ok(
      TransformerEvalResult(
        isPractical = true,
        turnsRatio = a,
        vPrimaryRmsV = vPrimaryRmsV,
        vSecondaryRmsV = v2,
        iPrimaryRmsA = i1.abs(),
        iSecondaryRmsA = i2,
        iCoreRmsA = iCorePh.abs(),
        iMagRmsA = iMagPh.abs(),
        reflectedZOhm = zLoadBranch.abs(),
        inputPowerW = pIn,
        outputPowerW = pOut,
        qMagVar = qMag,
        rWindingOhm = rWindingOhm,
        xLeakOhm = xLeakOhm,
        rCoreOhm = rCoreOhm,
        xMagOhm = xMagOhm,
        efficiencyPct = efficiencyPct,
        voltageRegulationPct = vReg,
      ),
    )
  }

  // --- C72: Mutual induction & coupled coils (with passivity/energy check) ---
  data class MutualInductionResult(
    val coupled: CoupledInductorsResult,
    val isAiding: Boolean,
    val frequencyHz: Double,
    val i1PeakA: Double,
    val i1RmsA: Double,
    val effectiveSeriesH: Double,
    val inducedEmf2PeakV: Double,
    val inducedEmf2RmsV: Double,
    val signedInducedEmf2PhasorV: Complex,
    val fluxLinkagePeakWb: Double,
    val minQuadraticEnergyJ: Double,
    val isPassiveAndStable: Boolean,
  )

  /**
   * Evaluates magnetically coupled inductors (`M = k √(L₁ L₂)`, `L_eq = L₁ + L₂ ± 2M`) under
   * dot convention: when [isAiding] is `true`, mutual flux adds (`+jωM I₁`); when `false`,
   * mutual flux opposes (`−jωM I₁`).
   *
   * Checks energy passivity `det(L) = L₁ L₂ − M² ≥ 0` and computes the minimum stored quadratic
   * magnetic energy for the supplied primary peak current [i1PeakA] minimized over secondary
   * current `I₂ = ∓(M / L₂) I₁`.
   */
  fun evaluateMutualInduction(
    l1Mh: Double,
    l2Mh: Double,
    couplingK: Double,
    frequencyHz: Double,
    i1PeakA: Double,
    isAiding: Boolean,
  ): CircuitResult<MutualInductionResult> {
    validatePositiveBounded("l1Mh", l1Mh, 1e-3, 1e5)?.let { return CircuitResult.Err(it) }
    validatePositiveBounded("l2Mh", l2Mh, 1e-3, 1e5)?.let { return CircuitResult.Err(it) }
    validateFiniteBounded("couplingK", couplingK, 0.0, 1.0)?.let { return CircuitResult.Err(it) }
    validatePositiveBounded("frequencyHz", frequencyHz, 1e-3, 1e6)?.let { return CircuitResult.Err(it) }
    validateFiniteBounded("i1PeakA", i1PeakA, 0.0, MAX_ABS_VOLTAGE_OR_CURRENT)?.let { return CircuitResult.Err(it) }

    val l1 = l1Mh * 1e-3
    val l2 = l2Mh * 1e-3
    val w = TWO_PI * frequencyHz
    val c = when (val res = CircuitAnalysisEngine.coupledInductors(l1, l2, couplingK, w)) {
      is CircuitResult.Ok -> res.value
      is CircuitResult.Err -> return res
    }
    val m = c.mutualInductanceH
    val lEq = if (isAiding) c.seriesAidingH else c.seriesOpposingH
    val i1Rms = CircuitAnalysisEngine.peakToRms(i1PeakA)
    val sign = if (isAiding) 1.0 else -1.0
    val e2Peak = m * w * i1PeakA
    val e2Rms = m * w * i1Rms
    val e2Phasor = Complex(0.0, sign * e2Peak)
    val fluxLinkage = m * i1PeakA

    // Energy passivity check: U = 1/2 (L1 I1^2 + L2 I2^2 ± 2 M I1 I2) >= 0 <=> det(L) = L1*L2 - M^2 >= 0
    val detL = l1 * l2 - m * m
    val passive = detL >= -1e-18
    // Minimum quadratic energy for the supplied I1 = i1PeakA over worst-case I2 = ∓ (M/L2) * i1PeakA
    val i2Worst = -sign * (m / l2) * i1PeakA
    val minU = 0.5 * (l1 * i1PeakA * i1PeakA + l2 * i2Worst * i2Worst + 2.0 * sign * m * i1PeakA * i2Worst)

    if (!lEq.isFinite() || !e2Peak.isFinite() || !minU.isFinite()) {
      return CircuitResult.Err(CircuitFailure.NonFiniteOutput("Mutual induction output is non-finite"))
    }
    return CircuitResult.Ok(
      MutualInductionResult(
        coupled = c,
        isAiding = isAiding,
        frequencyHz = frequencyHz,
        i1PeakA = i1PeakA,
        i1RmsA = i1Rms,
        effectiveSeriesH = lEq,
        inducedEmf2PeakV = e2Peak,
        inducedEmf2RmsV = e2Rms,
        signedInducedEmf2PhasorV = e2Phasor,
        fluxLinkagePeakWb = fluxLinkage,
        minQuadraticEnergyJ = max(0.0, minU),
        isPassiveAndStable = passive,
      ),
    )
  }
}
