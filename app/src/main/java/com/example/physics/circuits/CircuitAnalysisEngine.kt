package com.example.physics.circuits

import com.example.physics.foundations.ComplexLaResult
import com.example.physics.foundations.ComplexLuDecomposition
import com.example.physics.foundations.ComplexMatrix
import com.example.physics.math.Complex
import com.example.physics.math.DenseMatrix
import com.example.physics.math.HarmonicConvention
import com.example.physics.math.LinearAlgebraResult
import com.example.physics.math.LuDecomposition
import com.example.physics.math.Phasor
import com.example.physics.math.Phasors
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure Kotlin/JVM analytical circuit engine covering applicable Branch C competencies **C1–C118**
 * (DC fundamentals, passive networks, Kirchhoff/nodal/mesh, Thévenin/Norton/superposition,
 * RC/RL/RLC transients, sinusoidal phasors, AC power & PF correction, transformers/coupled
 * inductors, ideal rectifiers, two-port networks, passive filters, and balanced three-phase).
 *
 * Sign & phasor conventions: [CircuitConventions]. Reuses [Complex], [Phasor], [DenseMatrix],
 * [LuDecomposition], [ComplexMatrix], and [ComplexLuDecomposition].
 * For transfer-function pole/zero and Laplace-domain analysis (C103–C104, C109–C110), reuse
 * EF-3 `com.example.physics.foundations.LaplaceTransferEngine`.
 */
object CircuitAnalysisEngine {
  private val INV_SQRT2 = 1.0 / sqrt(2.0)
  private val SQRT2 = sqrt(2.0)
  private val SQRT3 = sqrt(3.0)

  // ---------------------------------------------------------------------------
  // Group C-A (C1–C14): Current, Drift, Resistance, Ohm's Law & Temperature
  // ---------------------------------------------------------------------------

  /** Computes current density `J = I / A`, drift velocity `v_d = J / (n q)`, and optional mobility `μ`. */
  fun driftSummary(
    currentA: Double,
    areaM2: Double,
    carrierDensityM3: Double,
    carrierChargeC: Double,
    conductivitySPerM: Double? = null,
  ): CircuitResult<DriftSummary> {
    if (!currentA.isFinite() || !areaM2.isFinite() || !carrierDensityM3.isFinite() || !carrierChargeC.isFinite()) {
      return CircuitResult.Err(CircuitFailure.NonFiniteInput("Inputs must be finite"))
    }
    if (areaM2 <= 0.0 || carrierDensityM3 <= 0.0 || carrierChargeC <= 0.0) {
      return CircuitResult.Err(CircuitFailure.InvalidInput("area, carrierDensity, and |carrierCharge| must be > 0"))
    }
    val j = currentA / areaM2
    val vd = j / (carrierDensityM3 * carrierChargeC)
    val mu = conductivitySPerM?.let { sig ->
      if (!sig.isFinite() || sig <= 0.0) return CircuitResult.Err(CircuitFailure.InvalidInput("conductivity must be > 0"))
      sig / (carrierDensityM3 * carrierChargeC)
    }
    val eField = conductivitySPerM?.let { j / it }
    return CircuitResult.Ok(DriftSummary(currentA, j, vd, mu, eField))
  }

  /** Resistance from geometry `R = ρ L / A` (C9–C10). */
  fun wireResistanceOhm(resistivityOhmM: Double, lengthM: Double, areaM2: Double): CircuitResult<Double> {
    if (!resistivityOhmM.isFinite() || !lengthM.isFinite() || !areaM2.isFinite()) {
      return CircuitResult.Err(CircuitFailure.NonFiniteInput("Inputs must be finite"))
    }
    if (resistivityOhmM < 0.0 || lengthM < 0.0 || areaM2 <= 0.0) {
      return CircuitResult.Err(CircuitFailure.InvalidInput("Require ρ >= 0, L >= 0, A > 0"))
    }
    return CircuitResult.Ok(resistivityOhmM * lengthM / areaM2)
  }

  /** Linear temperature dependence `R(T) = R₀ [1 + α (T - T₀)]` (C14). */
  fun resistanceAtTemperatureOhm(
    r0Ohm: Double,
    alphaPerK: Double,
    tK: Double,
    t0K: Double = 293.15,
  ): CircuitResult<Double> {
    if (!r0Ohm.isFinite() || !alphaPerK.isFinite() || !tK.isFinite() || !t0K.isFinite() || r0Ohm < 0.0) {
      return CircuitResult.Err(CircuitFailure.InvalidInput("Invalid temperature-resistance inputs"))
    }
    val r = r0Ohm * (1.0 + alphaPerK * (tK - t0K))
    if (r < 0.0) return CircuitResult.Err(CircuitFailure.InvalidInput("Linear model yielded negative resistance: $r"))
    return CircuitResult.Ok(r)
  }

  /** DC power & energy over duration `t` under passive sign convention (C34–C36). */
  fun powerAndEnergy(voltageV: Double, currentA: Double, durationS: Double): CircuitResult<PowerEnergyResult> {
    if (!voltageV.isFinite() || !currentA.isFinite() || !durationS.isFinite() || durationS < 0.0) {
      return CircuitResult.Err(CircuitFailure.InvalidInput("Finite V, I and durationS >= 0 required"))
    }
    val p = voltageV * currentA
    val eJ = p * durationS
    return CircuitResult.Ok(PowerEnergyResult(p, eJ, eJ / 3.6e6))
  }

  // ---------------------------------------------------------------------------
  // Group C-B (C16–C40): DC Circuits, Equivalents, Theorems & Nodal/Mesh
  // ---------------------------------------------------------------------------

  /** Equivalent cells in series (`E_eq = Σ E_i`, `r_eq = Σ r_i`, C19). */
  fun cellsInSeries(cells: List<BatteryCell>): CircuitResult<BatteryCell> {
    if (cells.isEmpty()) return CircuitResult.Err(CircuitFailure.InvalidInput("cells must not be empty"))
    return CircuitResult.Ok(BatteryCell(cells.sumOf { it.emfV }, cells.sumOf { it.internalResistanceOhm }))
  }

  /** Equivalent cells in parallel (general Millman theorem for unequal EMFs/resistances, C20). */
  fun cellsInParallel(cells: List<BatteryCell>): CircuitResult<BatteryCell> {
    if (cells.isEmpty()) return CircuitResult.Err(CircuitFailure.InvalidInput("cells must not be empty"))
    var gSum = 0.0
    var iSum = 0.0
    for (c in cells) {
      if (c.internalResistanceOhm <= 0.0) {
        return CircuitResult.Err(CircuitFailure.SingularNetwork("Ideal parallel cells (r=0) require equal EMFs; use MNA"))
      }
      val g = 1.0 / c.internalResistanceOhm
      gSum += g
      iSum += c.emfV * g
    }
    return CircuitResult.Ok(BatteryCell(iSum / gSum, 1.0 / gSum))
  }

  /** Series equivalent `Σ x_i` (resistors or inductors, C21). */
  fun seriesSum(values: DoubleArray): CircuitResult<Double> {
    if (values.isEmpty()) return CircuitResult.Err(CircuitFailure.InvalidInput("values must not be empty"))
    var s = 0.0
    for (v in values) {
      if (!v.isFinite() || v < 0.0) return CircuitResult.Err(CircuitFailure.InvalidInput("Component values must be finite and >= 0"))
      s += v
    }
    return CircuitResult.Ok(s)
  }

  /** Parallel equivalent `1 / Σ (1 / x_i)` (resistors, inductors, or series capacitors, C22). */
  fun parallelSum(values: DoubleArray): CircuitResult<Double> {
    if (values.isEmpty()) return CircuitResult.Err(CircuitFailure.InvalidInput("values must not be empty"))
    var inv = 0.0
    for (v in values) {
      if (!v.isFinite() || v < 0.0) return CircuitResult.Err(CircuitFailure.InvalidInput("Component values must be finite and >= 0"))
      if (v == 0.0) return CircuitResult.Ok(0.0)
      inv += 1.0 / v
    }
    return CircuitResult.Ok(1.0 / inv)
  }

  /** Loaded voltage divider output `V_out = V_in * (R2 || R_load) / (R1 + (R2 || R_load))`. */
  fun voltageDivider(vInV: Double, r1Ohm: Double, r2Ohm: Double, loadOhm: Double? = null): CircuitResult<Double> {
    if (!vInV.isFinite() || r1Ohm < 0.0 || r2Ohm < 0.0 || (loadOhm != null && loadOhm < 0.0)) {
      return CircuitResult.Err(CircuitFailure.InvalidInput("Invalid voltage divider inputs"))
    }
    val rBot = if (loadOhm == null) r2Ohm else when (val p = parallelSum(doubleArrayOf(r2Ohm, loadOhm))) {
      is CircuitResult.Ok -> p.value
      is CircuitResult.Err -> return p
    }
    val denom = r1Ohm + rBot
    if (denom <= 0.0) return CircuitResult.Err(CircuitFailure.SingularNetwork("Short-circuited divider (R1 + R2_eff = 0)"))
    return CircuitResult.Ok(vInV * rBot / denom)
  }

  /** Current divider branch current `I_branch = I_total * (R_eq / R_branch)`. */
  fun currentDivider(iTotalA: Double, branchResistorsOhm: DoubleArray): CircuitResult<DoubleArray> {
    if (!iTotalA.isFinite() || branchResistorsOhm.isEmpty()) {
      return CircuitResult.Err(CircuitFailure.InvalidInput("Invalid current divider inputs"))
    }
    val rEq = when (val r = parallelSum(branchResistorsOhm)) {
      is CircuitResult.Ok -> r.value
      is CircuitResult.Err -> return r
    }
    if (rEq == 0.0) {
      val zeroCount = branchResistorsOhm.count { it == 0.0 }
      return CircuitResult.Ok(DoubleArray(branchResistorsOhm.size) { if (branchResistorsOhm[it] == 0.0) iTotalA / zeroCount else 0.0 })
    }
    return CircuitResult.Ok(DoubleArray(branchResistorsOhm.size) { iTotalA * (rEq / branchResistorsOhm[it]) })
  }

  /** Star (Y) to Delta (Δ) transformation (`R_ab = (R1 R2 + R2 R3 + R3 R1) / R3`, etc.). */
  fun starToDelta(y: ThreeTerminalImpedances): CircuitResult<ThreeTerminalImpedances> {
    if (y.r1 <= 0.0 || y.r2 <= 0.0 || y.r3 <= 0.0) {
      return CircuitResult.Err(CircuitFailure.InvalidInput("Star resistances must be > 0"))
    }
    val num = y.r1 * y.r2 + y.r2 * y.r3 + y.r3 * y.r1
    return CircuitResult.Ok(ThreeTerminalImpedances(num / y.r3, num / y.r1, num / y.r2))
  }

  /** Delta (Δ) to Star (Y) transformation (`R1 = R_ab R_ca / Σ R`, etc.). */
  fun deltaToStar(d: ThreeTerminalImpedances): CircuitResult<ThreeTerminalImpedances> {
    if (d.r1 <= 0.0 || d.r2 <= 0.0 || d.r3 <= 0.0) {
      return CircuitResult.Err(CircuitFailure.InvalidInput("Delta resistances must be > 0"))
    }
    val sum = d.r1 + d.r2 + d.r3
    return CircuitResult.Ok(ThreeTerminalImpedances(d.r1 * d.r3 / sum, d.r1 * d.r2 / sum, d.r2 * d.r3 / sum))
  }

  /** Direct real nodal/mesh solver `A x = b` reusing [DenseMatrix] and [LuDecomposition] (C26–C28). */
  fun solveLinearSystem(matrixA: DenseMatrix, rhsB: DoubleArray): CircuitResult<DoubleArray> {
    if (!matrixA.isSquare || matrixA.rows != rhsB.size) {
      return CircuitResult.Err(CircuitFailure.InvalidInput("A must be square matching rhs length"))
    }
    val lu = when (val r = LuDecomposition.factorize(matrixA)) {
      is LinearAlgebraResult.Ok -> r.value
      is LinearAlgebraResult.Err -> return CircuitResult.Err(CircuitFailure.SingularNetwork(r.failure.toString()))
    }
    return when (val r = lu.solve(rhsB)) {
      is LinearAlgebraResult.Ok -> CircuitResult.Ok(r.value)
      is LinearAlgebraResult.Err -> CircuitResult.Err(CircuitFailure.SingularNetwork(r.failure.toString()))
    }
  }

  /** Direct complex nodal/mesh solver `A x = b` reusing [ComplexMatrix] and [ComplexLuDecomposition]. */
  fun solveComplexLinearSystem(matrixA: ComplexMatrix, rhsB: Array<Complex>): CircuitResult<Array<Complex>> {
    if (!matrixA.isSquare || matrixA.rows != rhsB.size) {
      return CircuitResult.Err(CircuitFailure.InvalidInput("A must be square matching rhs length"))
    }
    val lu = when (val r = ComplexLuDecomposition.factorize(matrixA)) {
      is ComplexLaResult.Ok -> r.value
      is ComplexLaResult.Err -> return CircuitResult.Err(CircuitFailure.SingularNetwork(r.failure.toString()))
    }
    return when (val r = lu.solve(rhsB)) {
      is ComplexLaResult.Ok -> CircuitResult.Ok(r.value)
      is ComplexLaResult.Err -> CircuitResult.Err(CircuitFailure.SingularNetwork(r.failure.toString()))
    }
  }

  /** Verifies KCL (`|Σ I| <= absTol + relTol * Σ |I|`) or KVL (`|Σ V| <= absTol + relTol * Σ |V|`, C24–C25). */
  fun checkKirchhoffSum(
    signedValues: DoubleArray,
    absTol: Double = 1e-10,
    relTol: Double = 1e-9,
  ): Pair<Boolean, Double> {
    var net = 0.0
    var scale = 0.0
    for (v in signedValues) {
      net += v
      scale += abs(v)
    }
    return Pair(abs(net) <= absTol + relTol * scale, net)
  }

  /** Thévenin equivalent & max power transfer (`P_max = V_th² / (4 R_th)`, C37–C38). */
  fun theveninFromOpenAndShort(vOpenV: Double, iShortA: Double): CircuitResult<TheveninEquivalent> {
    if (!vOpenV.isFinite() || !iShortA.isFinite() || iShortA == 0.0) {
      return CircuitResult.Err(CircuitFailure.InvalidInput("Require finite V_oc and nonzero I_sc"))
    }
    val rTh = vOpenV / iShortA
    if (rTh < 0.0) return CircuitResult.Err(CircuitFailure.InvalidInput("Negative Thévenin resistance not passive: $rTh"))
    val pMax = if (rTh == 0.0) Double.POSITIVE_INFINITY else (vOpenV * vOpenV) / (4.0 * rTh)
    return CircuitResult.Ok(TheveninEquivalent(vOpenV, rTh, pMax))
  }

  /** Converts Thévenin equivalent to Norton equivalent (`I_n = V_th / R_th`, C39). */
  fun theveninToNorton(th: TheveninEquivalent): CircuitResult<NortonEquivalent> {
    if (th.resistanceOhm <= 0.0) {
      return CircuitResult.Err(CircuitFailure.SingularNetwork("Ideal voltage source (R_th = 0) has no Norton equivalent"))
    }
    return CircuitResult.Ok(NortonEquivalent(th.voltageV / th.resistanceOhm, th.resistanceOhm))
  }

  /** Converts Norton equivalent to Thévenin equivalent (`V_th = I_n * R_n`, C39). */
  fun nortonToThevenin(n: NortonEquivalent): CircuitResult<TheveninEquivalent> {
    if (n.resistanceOhm < 0.0) return CircuitResult.Err(CircuitFailure.InvalidInput("R_n must be >= 0"))
    val vTh = n.currentA * n.resistanceOhm
    val pMax = if (n.resistanceOhm == 0.0) Double.POSITIVE_INFINITY else (vTh * vTh) / (4.0 * n.resistanceOhm)
    return CircuitResult.Ok(TheveninEquivalent(vTh, n.resistanceOhm, pMax))
  }

  /** Superposition sum of individual single-source linear responses (C40). */
  fun superpositionSum(contributions: Array<Complex>): Complex =
    contributions.fold(Complex.ZERO) { acc, z -> acc + z }

  /** Full Wheatstone bridge solution via Thévenin reduction across the detector terminals (C29). */
  fun wheatstoneBridge(
    vSupplyV: Double,
    r1Ohm: Double,
    r2Ohm: Double,
    r3Ohm: Double,
    r4Ohm: Double,
    rDetectorOhm: Double,
  ): CircuitResult<WheatstoneBridgeResult> {
    if (r1Ohm <= 0.0 || r2Ohm <= 0.0 || r3Ohm <= 0.0 || r4Ohm <= 0.0 || rDetectorOhm <= 0.0) {
      return CircuitResult.Err(CircuitFailure.InvalidInput("All bridge resistances must be > 0"))
    }
    // Left arm (R1 top, R2 bottom); right arm (R3 top, R4 bottom)
    val vLeft = vSupplyV * (r2Ohm / (r1Ohm + r2Ohm))
    val vRight = vSupplyV * (r4Ohm / (r3Ohm + r4Ohm))
    val vTh = vLeft - vRight
    val rTh = (r1Ohm * r2Ohm) / (r1Ohm + r2Ohm) + (r3Ohm * r4Ohm) / (r3Ohm + r4Ohm)
    val iDet = vTh / (rTh + rDetectorOhm)
    val balanced = abs(r1Ohm * r4Ohm - r2Ohm * r3Ohm) <= 1e-12 * max(r1Ohm * r4Ohm, r2Ohm * r3Ohm)
    return CircuitResult.Ok(WheatstoneBridgeResult(balanced, vTh, iDet, rTh))
  }

  /** Ammeter shunt resistor `R_s = R_m I_m / (I_full - I_m)` (C33). */
  fun ammeterShunt(rMeterOhm: Double, iMeterFullScaleA: Double, iTargetFullScaleA: Double): CircuitResult<MeterExtensionResult> {
    if (rMeterOhm <= 0.0 || iMeterFullScaleA <= 0.0 || iTargetFullScaleA <= iMeterFullScaleA) {
      return CircuitResult.Err(CircuitFailure.InvalidInput("Require R_m > 0 and I_target > I_m > 0"))
    }
    val rs = rMeterOhm * iMeterFullScaleA / (iTargetFullScaleA - iMeterFullScaleA)
    return CircuitResult.Ok(MeterExtensionResult(rs, iMeterFullScaleA, iTargetFullScaleA))
  }

  /** Voltmeter series multiplier resistor `R_mult = V_target / I_m - R_m` (C33). */
  fun voltmeterMultiplier(rMeterOhm: Double, iMeterFullScaleA: Double, vTargetFullScaleV: Double): CircuitResult<MeterExtensionResult> {
    if (rMeterOhm <= 0.0 || iMeterFullScaleA <= 0.0 || vTargetFullScaleV <= rMeterOhm * iMeterFullScaleA) {
      return CircuitResult.Err(CircuitFailure.InvalidInput("Target voltage must exceed full-scale meter drop"))
    }
    val rMult = (vTargetFullScaleV / iMeterFullScaleA) - rMeterOhm
    return CircuitResult.Ok(MeterExtensionResult(rMult, iMeterFullScaleA, vTargetFullScaleV))
  }

  // ---------------------------------------------------------------------------
  // Group C-C (C41–C52): First-Order RC/RL & Second-Order RLC Transients
  // ---------------------------------------------------------------------------

  /** Exact step response of a series RC circuit (`V_C(t) = V_s + (V₀ - V_s) e^{-t/RC}`, C41–C44). */
  fun rcStepResponse(
    rOhm: Double,
    cF: Double,
    vSourceV: Double,
    vInitialV: Double,
    tSeconds: Double,
  ): CircuitResult<FirstOrderTransientPoint> {
    if (rOhm <= 0.0 || cF <= 0.0 || tSeconds < 0.0) {
      return CircuitResult.Err(CircuitFailure.InvalidInput("Require R > 0, C > 0, t >= 0"))
    }
    val tau = rOhm * cF
    val e = exp(-tSeconds / tau)
    val vc = vSourceV + (vInitialV - vSourceV) * e
    val i = ((vSourceV - vInitialV) / rOhm) * e
    return CircuitResult.Ok(FirstOrderTransientPoint(tSeconds, vc, i, tau, 0.5 * cF * vc * vc))
  }

  /** Exact step response of a series RL circuit (`I_L(t) = V_s/R + (I₀ - V_s/R) e^{-Rt/L}`, C45–C46). */
  fun rlStepResponse(
    rOhm: Double,
    lH: Double,
    vSourceV: Double,
    iInitialA: Double,
    tSeconds: Double,
  ): CircuitResult<FirstOrderTransientPoint> {
    if (rOhm <= 0.0 || lH <= 0.0 || tSeconds < 0.0) {
      return CircuitResult.Err(CircuitFailure.InvalidInput("Require R > 0, L > 0, t >= 0"))
    }
    val tau = lH / rOhm
    val iFinal = vSourceV / rOhm
    val e = exp(-tSeconds / tau)
    val i = iFinal + (iInitialA - iFinal) * e
    val vl = (vSourceV - iInitialA * rOhm) * e
    return CircuitResult.Ok(FirstOrderTransientPoint(tSeconds, i, vl, tau, 0.5 * lH * i * i))
  }

  /**
   * Exact closed-form series RLC step/natural response for all damping regimes (C47–C52):
   * `L d²q/dt² + R dq/dt + q/C = V_s`, with initial `(i(0) = i0A, v_C(0) = vc0V)`.
   */
  fun seriesRlcStepResponse(
    rOhm: Double,
    lH: Double,
    cF: Double,
    vSourceV: Double,
    vc0V: Double,
    i0A: Double,
    tSeconds: Double,
  ): CircuitResult<RlcTransientSummary> {
    if (rOhm < 0.0 || lH <= 0.0 || cF <= 0.0 || tSeconds < 0.0) {
      return CircuitResult.Err(CircuitFailure.InvalidInput("Require R >= 0, L > 0, C > 0, t >= 0"))
    }
    val alpha = rOhm / (2.0 * lH)
    val omega0 = 1.0 / sqrt(lH * cF)
    val zeta = alpha / omega0
    val q = if (rOhm > 0.0) (1.0 / rOhm) * sqrt(lH / cF) else null
    val bw = 2.0 * alpha

    // v_C(0) - V_s = A0, dv_C/dt(0) = i0 / C
    val a0 = vc0V - vSourceV
    val dv0 = i0A / cF

    val regime: RlcDampingRegime
    val wd: Double?
    val vc: Double
    val i: Double

    when {
      rOhm == 0.0 -> {
        regime = RlcDampingRegime.UNDAMPED
        wd = omega0
        val c1 = a0
        val c2 = dv0 / omega0
        vc = vSourceV + c1 * cos(omega0 * tSeconds) + c2 * sin(omega0 * tSeconds)
        i = cF * (-c1 * omega0 * sin(omega0 * tSeconds) + c2 * omega0 * cos(omega0 * tSeconds))
      }
      abs(zeta - 1.0) <= 1e-9 -> {
        regime = RlcDampingRegime.CRITICALLY_DAMPED
        wd = null
        val c1 = a0
        val c2 = dv0 + alpha * a0
        val e = exp(-alpha * tSeconds)
        vc = vSourceV + (c1 + c2 * tSeconds) * e
        i = cF * (c2 - alpha * (c1 + c2 * tSeconds)) * e
      }
      zeta < 1.0 -> {
        regime = RlcDampingRegime.UNDERDAMPED
        val omegaD = omega0 * sqrt(1.0 - zeta * zeta)
        wd = omegaD
        val c1 = a0
        val c2 = (dv0 + alpha * a0) / omegaD
        val e = exp(-alpha * tSeconds)
        val ct = cos(omegaD * tSeconds)
        val st = sin(omegaD * tSeconds)
        val y = c1 * ct + c2 * st
        val dy = -c1 * omegaD * st + c2 * omegaD * ct
        vc = vSourceV + e * y
        i = cF * e * (dy - alpha * y)
      }
      else -> {
        regime = RlcDampingRegime.OVERDAMPED
        wd = null
        val beta = sqrt(alpha * alpha - omega0 * omega0)
        val s1 = -alpha + beta
        val s2 = -alpha - beta
        val c1 = (dv0 - s2 * a0) / (s1 - s2)
        val c2 = a0 - c1
        val e1 = exp(s1 * tSeconds)
        val e2 = exp(s2 * tSeconds)
        vc = vSourceV + c1 * e1 + c2 * e2
        i = cF * (c1 * s1 * e1 + c2 * s2 * e2)
      }
    }
    val vr = i * rOhm
    val vl = vSourceV - vr - vc
    return CircuitResult.Ok(
      RlcTransientSummary(regime, alpha, omega0, zeta, q, wd, bw, i, vc, vr, vl),
    )
  }

  // ---------------------------------------------------------------------------
  // Group C-D (C53–C75): Sinusoidal Phasors, Impedance, Power, Transformers
  // ---------------------------------------------------------------------------

  fun peakToRms(peak: Double): Double = peak * INV_SQRT2
  fun rmsToPeak(rms: Double): Double = rms * SQRT2

  /** Inductive impedance `Z_L = +j ω L` under `e^{+jωt}` engineering convention. */
  fun inductorImpedance(inductanceH: Double, omegaRadPerS: Double): Complex =
    Complex(0.0, omegaRadPerS * inductanceH)

  /** Capacitive impedance `Z_C = 1 / (j ω C) = -j / (ω C)` under `e^{+jωt}` engineering convention. */
  fun capacitorImpedance(capacitanceF: Double, omegaRadPerS: Double): CircuitResult<Complex> {
    if (capacitanceF <= 0.0 || omegaRadPerS <= 0.0) {
      return CircuitResult.Err(CircuitFailure.InvalidInput("Require C > 0 and ω > 0 for finite Z_C"))
    }
    return CircuitResult.Ok(Complex(0.0, -1.0 / (omegaRadPerS * capacitanceF)))
  }

  /** Series RLC impedance `Z = R + j (ωL - 1/(ωC))`. */
  fun seriesRlcImpedance(rOhm: Double, lH: Double, cF: Double, omegaRadPerS: Double): CircuitResult<Complex> {
    if (rOhm < 0.0 || lH < 0.0 || cF <= 0.0 || omegaRadPerS <= 0.0) {
      return CircuitResult.Err(CircuitFailure.InvalidInput("Invalid series RLC parameters"))
    }
    return CircuitResult.Ok(Complex(rOhm, omegaRadPerS * lH - 1.0 / (omegaRadPerS * cF)))
  }

  /** Parallel RLC impedance `1 / (1/R + j(ωC - 1/(ωL)))`. */
  fun parallelRlcImpedance(rOhm: Double, lH: Double, cF: Double, omegaRadPerS: Double): CircuitResult<Complex> {
    if (rOhm <= 0.0 || lH <= 0.0 || cF < 0.0 || omegaRadPerS <= 0.0) {
      return CircuitResult.Err(CircuitFailure.InvalidInput("Invalid parallel RLC parameters"))
    }
    val y = Complex(1.0 / rOhm, omegaRadPerS * cF - 1.0 / (omegaRadPerS * lH))
    return CircuitResult.Ok(y.reciprocal())
  }

  /** Series/parallel RLC resonance metrics (`f₀, Q, BW`, C66). */
  fun rlcResonance(rOhm: Double, lH: Double, cF: Double, isParallel: Boolean = false): CircuitResult<RlcResonanceSummary> {
    if (rOhm <= 0.0 || lH <= 0.0 || cF <= 0.0) {
      return CircuitResult.Err(CircuitFailure.InvalidInput("Require R, L, C > 0"))
    }
    val w0 = 1.0 / sqrt(lH * cF)
    val f0 = w0 / (2.0 * PI)
    val q = if (isParallel) rOhm * sqrt(cF / lH) else (1.0 / rOhm) * sqrt(lH / cF)
    val bwRad = w0 / q
    val bwHz = bwRad / (2.0 * PI)
    val fLow = f0 * (sqrt(1.0 + 1.0 / (4.0 * q * q)) - 1.0 / (2.0 * q))
    val fHigh = f0 * (sqrt(1.0 + 1.0 / (4.0 * q * q)) + 1.0 / (2.0 * q))
    return CircuitResult.Ok(RlcResonanceSummary(w0, f0, q, bwRad, bwHz, fLow, fHigh, rOhm))
  }

  /** Complex AC power decomposition from RMS phasors `S = V_rms * conj(I_rms)` (C67–C69). */
  fun acPowerFromRmsPhasors(vRms: Phasor, iRms: Phasor): AcPowerSummary {
    val vEng = vRms.convertConvention(CircuitConventions.PHASOR_CONVENTION).value
    val iEng = iRms.convertConvention(CircuitConventions.PHASOR_CONVENTION).value
    val s = vEng * iEng.conj()
    val sMag = s.abs()
    val pf = if (sMag == 0.0) 1.0 else (s.re / sMag).coerceIn(-1.0, 1.0)
    return AcPowerSummary(
      voltageRmsV = vEng.abs(),
      currentRmsA = iEng.abs(),
      voltagePeakV = rmsToPeak(vEng.abs()),
      currentPeakA = rmsToPeak(iEng.abs()),
      complexPowerVA = s,
      realPowerW = s.re,
      reactivePowerVar = s.im,
      apparentPowerVA = sMag,
      powerFactor = pf,
      phaseAngleRad = s.arg(),
      isLaggingInductive = s.im > 0.0,
    )
  }

  /** Parallel capacitor sizing to improve lagging power factor to [targetPf] (C70). */
  fun powerFactorCorrection(
    realPowerW: Double,
    voltageRmsV: Double,
    frequencyHz: Double,
    currentLaggingPf: Double,
    targetLaggingPf: Double,
  ): CircuitResult<PowerFactorCorrectionResult> {
    if (realPowerW <= 0.0 || voltageRmsV <= 0.0 || frequencyHz <= 0.0 ||
      currentLaggingPf !in 0.01..1.0 || targetLaggingPf !in currentLaggingPf..1.0
    ) {
      return CircuitResult.Err(CircuitFailure.InvalidInput("Require P, V, f > 0 and 0.01 <= pf_old <= pf_new <= 1.0"))
    }
    val tanOld = sqrt(1.0 - currentLaggingPf * currentLaggingPf) / currentLaggingPf
    val tanNew = sqrt(1.0 - targetLaggingPf * targetLaggingPf) / targetLaggingPf
    val qc = realPowerW * (tanOld - tanNew)
    val omega = 2.0 * PI * frequencyHz
    val cap = qc / (omega * voltageRmsV * voltageRmsV)
    return CircuitResult.Ok(
      PowerFactorCorrectionResult(
        originalPowerFactor = currentLaggingPf,
        targetPowerFactor = targetLaggingPf,
        requiredReactivePowerVar = qc,
        capacitanceF = cap,
        originalCurrentRmsA = realPowerW / (voltageRmsV * currentLaggingPf),
        correctedCurrentRmsA = realPowerW / (voltageRmsV * targetLaggingPf),
      ),
    )
  }

  /** Ideal transformer steady-state phasor solution and reflected primary impedance (C71). */
  fun idealTransformer(
    nPrimaryTurns: Double,
    nSecondaryTurns: Double,
    vPrimaryPhasor: Complex,
    zLoadOhm: Complex,
  ): CircuitResult<TransformerResult> {
    if (nPrimaryTurns <= 0.0 || nSecondaryTurns <= 0.0 || zLoadOhm.isZero) {
      return CircuitResult.Err(CircuitFailure.InvalidInput("Require positive turns and nonzero load impedance"))
    }
    val a = nSecondaryTurns / nPrimaryTurns // V2/V1 = a, I2/I1 = 1/a
    val v2 = vPrimaryPhasor * a
    val i2 = v2 / zLoadOhm
    val i1 = i2 * a
    val zReflected = zLoadOhm / (a * a)
    return CircuitResult.Ok(TransformerResult(a, v2, i1, i2, zReflected))
  }

  /** Coupled inductor mutual inductance `M = k√(L₁L₂)` and 2×2 impedance matrix (C72). */
  fun coupledInductors(
    l1H: Double,
    l2H: Double,
    couplingK: Double,
    omegaRadPerS: Double,
  ): CircuitResult<CoupledInductorsResult> {
    if (l1H <= 0.0 || l2H <= 0.0 || couplingK !in 0.0..1.0 || omegaRadPerS < 0.0) {
      return CircuitResult.Err(CircuitFailure.InvalidInput("Require L1,L2 > 0, k in [0,1], ω >= 0"))
    }
    val m = couplingK * sqrt(l1H * l2H)
    val mat = ComplexMatrix.fromRows(
      arrayOf(
        arrayOf(Complex(0.0, omegaRadPerS * l1H), Complex(0.0, omegaRadPerS * m)),
        arrayOf(Complex(0.0, omegaRadPerS * m), Complex(0.0, omegaRadPerS * l2H)),
      ),
    )
    return CircuitResult.Ok(CoupledInductorsResult(l1H, l2H, couplingK, m, l1H + l2H + 2.0 * m, max(0.0, l1H + l2H - 2.0 * m), mat))
  }

  /** Ideal half-wave or full-wave sinusoidal rectifier summary with optional RC smoothing estimate (C74–C75). */
  fun idealRectifierSummary(
    vPeakV: Double,
    frequencyHz: Double,
    isFullWave: Boolean = true,
    loadResistanceOhm: Double? = null,
    filterCapacitanceF: Double? = null,
  ): CircuitResult<RectifierSummary> {
    if (vPeakV <= 0.0 || frequencyHz <= 0.0) {
      return CircuitResult.Err(CircuitFailure.InvalidInput("vPeakV and frequencyHz must be > 0"))
    }
    val vdc = (if (isFullWave) 2.0 else 1.0) * vPeakV / PI
    val vrms = if (isFullWave) vPeakV * INV_SQRT2 else vPeakV * 0.5
    val ff = vrms / vdc
    val rf = sqrt((ff * ff - 1.0).coerceAtLeast(0.0))
    val ripple = if (loadResistanceOhm != null && filterCapacitanceF != null) {
      if (loadResistanceOhm <= 0.0 || filterCapacitanceF <= 0.0) {
        return CircuitResult.Err(CircuitFailure.InvalidInput("R_load and C_filter must be > 0"))
      }
      val fRipple = if (isFullWave) 2.0 * frequencyHz else frequencyHz
      vPeakV / (fRipple * loadResistanceOhm * filterCapacitanceF)
    } else null
    return CircuitResult.Ok(RectifierSummary(isFullWave, vPeakV, vdc, vrms, ff, rf, ripple))
  }

  // ---------------------------------------------------------------------------
  // Group C-F (C102, C105–C107, C114): Two-Port Networks, Filters & Three-Phase
  // ---------------------------------------------------------------------------

  /** Converts a Z two-port network to Y (`Y = Z⁻¹`). */
  fun twoPortZToY(zNet: TwoPortNetwork): CircuitResult<TwoPortNetwork> {
    if (zNet.type != TwoPortType.Z) return CircuitResult.Err(CircuitFailure.InvalidInput("Expected Z network"))
    val lu = when (val r = ComplexLuDecomposition.factorize(zNet.matrix)) {
      is ComplexLaResult.Ok -> r.value
      is ComplexLaResult.Err -> return CircuitResult.Err(CircuitFailure.SingularNetwork("Z matrix singular: ${r.failure}"))
    }
    return when (val r = lu.inverse()) {
      is ComplexLaResult.Ok -> CircuitResult.Ok(TwoPortNetwork(TwoPortType.Y, r.value, zNet.frequencyHz))
      is ComplexLaResult.Err -> CircuitResult.Err(CircuitFailure.SingularNetwork("Z inversion failed: ${r.failure}"))
    }
  }

  /** Converts a Z two-port network to transmission (ABCD) parameters (`V1 = A V2 - B I2`, `I1 = C V2 - D I2`). */
  fun twoPortZToAbcd(zNet: TwoPortNetwork): CircuitResult<TwoPortNetwork> {
    if (zNet.type != TwoPortType.Z) return CircuitResult.Err(CircuitFailure.InvalidInput("Expected Z network"))
    val z = zNet.matrix
    val z21 = z[1, 0]
    if (z21.isZero) return CircuitResult.Err(CircuitFailure.SingularNetwork("Z21 == 0; ABCD undefined"))
    val detZ = z[0, 0] * z[1, 1] - z[0, 1] * z21
    val abcd = ComplexMatrix.fromRows(
      arrayOf(
        arrayOf(z[0, 0] / z21, detZ / z21),
        arrayOf(Complex.ONE / z21, z[1, 1] / z21),
      ),
    )
    return CircuitResult.Ok(TwoPortNetwork(TwoPortType.ABCD, abcd, zNet.frequencyHz))
  }

  /** Cascades two ABCD two-port networks (`T_total = T_1 * T_2`). */
  fun cascadeTwoPorts(first: TwoPortNetwork, second: TwoPortNetwork): CircuitResult<TwoPortNetwork> {
    if (first.type != TwoPortType.ABCD || second.type != TwoPortType.ABCD) {
      return CircuitResult.Err(CircuitFailure.InvalidInput("Cascade requires both networks in ABCD form"))
    }
    if (abs(first.frequencyHz - second.frequencyHz) > 1e-9 * max(1.0, first.frequencyHz)) {
      return CircuitResult.Err(CircuitFailure.InvalidInput("Two-port frequencies must match"))
    }
    return CircuitResult.Ok(TwoPortNetwork(TwoPortType.ABCD, first.matrix * second.matrix, first.frequencyHz))
  }

  /** Evaluates a first-order passive RC low-pass or high-pass filter frequency response (C105–C107). */
  fun rcFilterResponse(
    rOhm: Double,
    cF: Double,
    frequencyHz: Double,
    highPass: Boolean = false,
  ): CircuitResult<FrequencyResponsePoint> {
    if (rOhm <= 0.0 || cF <= 0.0 || frequencyHz < 0.0) {
      return CircuitResult.Err(CircuitFailure.InvalidInput("Require R > 0, C > 0, f >= 0"))
    }
    val w = 2.0 * PI * frequencyHz
    val jwRC = Complex(0.0, w * rOhm * cF)
    val h = if (highPass) jwRC / (Complex.ONE + jwRC) else Complex.ONE / (Complex.ONE + jwRC)
    val mag = h.abs()
    val db = if (mag > 0.0) 20.0 * log10(mag) else Double.NEGATIVE_INFINITY
    return CircuitResult.Ok(FrequencyResponsePoint(frequencyHz, w, h, mag, db, h.arg()))
  }

  /** Balanced three-phase AC system solver (Wye or Delta load, positive ABC sequence, C114). */
  fun balancedThreePhase(
    connection: ThreePhaseConnection,
    lineVoltageRmsV: Double,
    perPhaseLoadImpedanceOhm: Complex,
  ): CircuitResult<ThreePhaseSummary> {
    if (lineVoltageRmsV <= 0.0 || perPhaseLoadImpedanceOhm.isZero || !perPhaseLoadImpedanceOhm.isFinite) {
      return CircuitResult.Err(CircuitFailure.InvalidInput("Require V_L > 0 and finite nonzero phase impedance"))
    }
    val vPhaseMag = if (connection == ThreePhaseConnection.WYE) lineVoltageRmsV / SQRT3 else lineVoltageRmsV
    val iPhaseMag = vPhaseMag / perPhaseLoadImpedanceOhm.abs()
    val iLineMag = if (connection == ThreePhaseConnection.WYE) iPhaseMag else iPhaseMag * SQRT3
    val phi = perPhaseLoadImpedanceOhm.arg()
    val pf = cos(phi)
    val sTot = SQRT3 * lineVoltageRmsV * iLineMag
    val pTot = sTot * pf
    val qTot = sTot * sin(phi)
    val conv = CircuitConventions.PHASOR_CONVENTION
    return CircuitResult.Ok(
      ThreePhaseSummary(
        connection = connection,
        lineVoltageRmsV = lineVoltageRmsV,
        phaseVoltageRmsV = vPhaseMag,
        lineCurrentRmsA = iLineMag,
        phaseCurrentRmsA = iPhaseMag,
        totalRealPowerW = pTot,
        totalReactivePowerVar = qTot,
        totalApparentPowerVA = sTot,
        powerFactor = pf,
        phaseVoltageA = Phasors.fromPolar(vPhaseMag, 0.0, conv),
        phaseVoltageB = Phasors.fromPolar(vPhaseMag, -2.0 * PI / 3.0, conv),
        phaseVoltageC = Phasors.fromPolar(vPhaseMag, 2.0 * PI / 3.0, conv),
      ),
    )
  }
}
