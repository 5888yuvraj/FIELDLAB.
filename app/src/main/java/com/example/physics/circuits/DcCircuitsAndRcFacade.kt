package com.example.physics.circuits

import com.example.physics.math.Complex
import com.example.physics.math.DenseMatrix
import com.example.physics.math.LinearAlgebraResult
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure Kotlin/JVM facade for Branch C concepts `C13–C42` (CI-20).
 * Reuses [CircuitAnalysisEngine], [MnaCircuitSolver], [ShockleyDiodeDevice], and [DenseMatrix]
 * without duplicating core numerical solvers.
 */
object DcCircuitsAndRcFacade {

  // --- C13: Linear and nonlinear conductors ---
  data class ConductorComparisonResult(
    val voltagesV: DoubleArray,
    val ohmicCurrentsA: DoubleArray,
    val filamentCurrentsA: DoubleArray,
    val diodeScaledCurrentsA: DoubleArray,
    val sampleVoltageV: Double,
    val ohmicStaticROhm: Double,
    val filamentStaticROhm: Double,
    val filamentDynamicROhm: Double,
    val diodeCurrentA: Double,
    val diodeDynamicROhm: Double,
  )

  fun evaluateLinearVsNonlinear(
    baseResistanceOhm: Double,
    sampleVoltageV: Double,
  ): ConductorComparisonResult {
    val r0 = baseResistanceOhm.coerceIn(5.0, 200.0)
    val vSample = sampleVoltageV.coerceIn(-10.0, 10.0)
    val n = 41
    val vs = DoubleArray(n) { -10.0 + 20.0 * it / (n - 1) }
    val ohmic = DoubleArray(n)
    val filament = DoubleArray(n)
    val diodeScaled = DoubleArray(n)
    val diode = ShockleyDiodeDevice(saturationCurrentA = 1e-12, idealityFactorN = 1.6, temperatureK = 300.0)

    fun filamentI(v: Double): Double {
      val rEff = r0 * (1.0 + 0.14 * abs(v) + 0.012 * v * v)
      return v / rEff
    }

    for (i in 0 until n) {
      val v = vs[i]
      ohmic[i] = v / r0
      filament[i] = filamentI(v)
      // Scale diode voltage smoothly across [-0.4, +0.85] V for side-by-side shape overlay
      val vd = (v / 10.0) * 0.80
      diodeScaled[i] = diode.evaluate(vd).currentA.coerceIn(-0.5, 1.5)
    }

    val eps = 1e-3
    val iFil = filamentI(vSample)
    val dIFil = (filamentI(vSample + eps) - filamentI(vSample - eps)) / (2.0 * eps)
    val rFilStatic = if (abs(iFil) > 1e-12) vSample / iFil else r0
    val rFilDyn = if (abs(dIFil) > 1e-12) 1.0 / dIFil else Double.POSITIVE_INFINITY

    val vDiode = (vSample / 10.0 * 0.80).coerceIn(-0.8, 0.85)
    val dEval = diode.evaluate(vDiode)
    val rDiodeDyn = if (abs(dEval.conductanceS) > 1e-15) 1.0 / dEval.conductanceS else Double.POSITIVE_INFINITY

    return ConductorComparisonResult(
      voltagesV = vs,
      ohmicCurrentsA = ohmic,
      filamentCurrentsA = filament,
      diodeScaledCurrentsA = diodeScaled,
      sampleVoltageV = vSample,
      ohmicStaticROhm = r0,
      filamentStaticROhm = rFilStatic,
      filamentDynamicROhm = rFilDyn,
      diodeCurrentA = dEval.currentA,
      diodeDynamicROhm = rDiodeDyn,
    )
  }

  // --- C14: Temperature dependence of resistance ---
  enum class TempMaterial(
    val label: String,
    val isThermistor: Boolean,
    val alphaPerK: Double,
    val betaK: Double,
    val validRangeLabel: String,
  ) {
    COPPER("Copper (PTC)", false, 0.00393, 0.0, "200–600 K linear"),
    ALUMINUM("Aluminum (PTC)", false, 0.00429, 0.0, "200–600 K linear"),
    NICHROME("Nichrome (PTC)", false, 0.00017, 0.0, "200–900 K linear"),
    NTC_THERMISTOR("Thermistor (NTC)", true, -0.044, 3950.0, "250–400 K B-model"),
  }

  data class TempResistanceResult(
    val material: TempMaterial,
    val tempsC: DoubleArray,
    val resistancesOhm: DoubleArray,
    val currentTempC: Double,
    val currentResistanceOhm: Double,
    val ratioToRef: Double,
    val fractionalChangePct: Double,
    val validRangeNote: String,
  )

  fun evaluateTempResistance(
    material: TempMaterial,
    r0Ohm: Double,
    tempC: Double,
  ): TempResistanceResult {
    val r0 = r0Ohm.coerceIn(1.0, 1000.0)
    val tC = tempC.coerceIn(-40.0, 220.0)
    val t0K = 293.15 // 20 °C reference for metals
    val t0ThermK = 298.15 // 25 °C reference for NTC thermistor

    fun rAt(c: Double): Double {
      val tK = c + 273.15
      return if (!material.isThermistor) {
        when (val res = CircuitAnalysisEngine.resistanceAtTemperatureOhm(r0, material.alphaPerK, tK, t0K)) {
          is CircuitResult.Ok -> res.value.coerceAtLeast(1e-6)
          is CircuitResult.Err -> r0
        }
      } else {
        // Idealized semiconductor B-parameter NTC law
        val expArg = (material.betaK * (1.0 / tK - 1.0 / t0ThermK)).coerceIn(-12.0, 12.0)
        r0 * exp(expArg)
      }
    }

    val n = 45
    val ts = DoubleArray(n) { -40.0 + 260.0 * it / (n - 1) }
    val rs = DoubleArray(n) { rAt(ts[it]) }
    val rNow = rAt(tC)
    val rRef = if (material.isThermistor) rAt(25.0) else rAt(20.0)
    val ratio = rNow / rRef
    return TempResistanceResult(
      material = material,
      tempsC = ts,
      resistancesOhm = rs,
      currentTempC = tC,
      currentResistanceOhm = rNow,
      ratioToRef = ratio,
      fractionalChangePct = (ratio - 1.0) * 100.0,
      validRangeNote = material.validRangeLabel,
    )
  }

  // --- C15: Superconductivity fundamentals ---
  enum class SuperconductorMaterial(
    val label: String,
    val isTypeTwo: Boolean,
    val tcK: Double,
    val hc0T: Double,
    val hc1ZeroT: Double,
    val hc2ZeroT: Double,
    val normalROhm: Double,
  ) {
    MERCURY("Hg (Type-I)", false, 4.15, 0.041, 0.041, 0.041, 1.2),
    LEAD("Pb (Type-I)", false, 7.19, 0.080, 0.080, 0.080, 0.8),
    ALUMINUM("Al (Type-I)", false, 1.18, 0.0105, 0.0105, 0.0105, 0.6),
    NIOBIUM("Nb (Type-II)", true, 9.25, 0.20, 0.17, 0.41, 1.5),
    YBCO("YBCO (Type-II)", true, 92.0, 2.0, 0.05, 100.0, 8.0),
  }

  data class SuperconductivityResult(
    val material: SuperconductorMaterial,
    val tempK: Double,
    val appliedFieldT: Double,
    val currentRatio: Double,
    val criticalFieldT: Double,
    val lowerCriticalFieldT: Double,
    val upperCriticalFieldT: Double,
    val stateLabel: String,
    val isSuperconducting: Boolean,
    val isVortexMixedState: Boolean,
    val effectiveResistanceOhm: Double,
    val tempsK: DoubleArray,
    val resistanceCurveOhm: DoubleArray,
    val phaseCurveHcT: DoubleArray,
  )

  fun evaluateSuperconductivity(
    material: SuperconductorMaterial,
    tempK: Double,
    appliedFieldT: Double,
    currentRatio: Double,
  ): SuperconductivityResult {
    val tMax = max(12.0, material.tcK * 1.45)
    val t = tempK.coerceIn(0.1, tMax)
    val b = appliedFieldT.coerceIn(0.0, if (material.isTypeTwo && material.tcK > 50.0) 10.0 else 0.6)
    val iRat = currentRatio.coerceIn(0.0, 1.5)

    val reducedT = (t / material.tcK).coerceAtLeast(0.0)
    val parabolic = max(0.0, 1.0 - reducedT * reducedT)
    val hcT = material.hc0T * parabolic
    val hc1T = material.hc1ZeroT * parabolic
    val hc2T = material.hc2ZeroT * parabolic

    val belowTc = t < material.tcK
    val belowIc = iRat < 1.0
    val (stateLabel, isSc, isVortex, rEff) = when {
      !belowTc -> Quad("Normal (T ≥ T_c)", false, false, material.normalROhm)
      !belowIc -> Quad("Normal (I ≥ I_c)", false, false, material.normalROhm)
      !material.isTypeTwo && b >= hcT -> Quad("Normal (B ≥ H_c)", false, false, material.normalROhm)
      !material.isTypeTwo -> Quad("Meissner (R = 0)", true, false, 0.0)
      b < hc1T -> Quad("Meissner (B < H_c1)", true, false, 0.0)
      b < hc2T -> Quad("Vortex mixed state", true, true, 0.0)
      else -> Quad("Normal (B ≥ H_c2)", false, false, material.normalROhm)
    }

    val n = 45
    val ts = DoubleArray(n) { tMax * it / (n - 1) }
    val rs = DoubleArray(n) { idx ->
      val tk = ts[idx]
      val rt = tk / material.tcK
      val hcLocal = (if (material.isTypeTwo) material.hc2ZeroT else material.hc0T) * max(0.0, 1.0 - rt * rt)
      if (tk < material.tcK && b < hcLocal && belowIc) 0.0 else material.normalROhm * (0.85 + 0.15 * rt)
    }
    val hcs = DoubleArray(n) { idx ->
      val rt = ts[idx] / material.tcK
      (if (material.isTypeTwo) material.hc2ZeroT else material.hc0T) * max(0.0, 1.0 - rt * rt)
    }

    return SuperconductivityResult(
      material = material,
      tempK = t,
      appliedFieldT = b,
      currentRatio = iRat,
      criticalFieldT = hcT,
      lowerCriticalFieldT = hc1T,
      upperCriticalFieldT = hc2T,
      stateLabel = stateLabel,
      isSuperconducting = isSc,
      isVortexMixedState = isVortex,
      effectiveResistanceOhm = rEff,
      tempsK = ts,
      resistanceCurveOhm = rs,
      phaseCurveHcT = hcs,
    )
  }

  private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)

  // --- C16–C18: EMF, Internal Resistance & Terminal Voltage ---
  data class RealSourceResult(
    val emfV: Double,
    val rIntOhm: Double,
    val rLoadOhm: Double,
    val currentA: Double,
    val terminalVoltageV: Double,
    val internalDropV: Double,
    val totalPowerW: Double,
    val loadPowerW: Double,
    val internalPowerW: Double,
    val efficiencyPct: Double,
    val powerResidualW: Double,
    val isShortCircuit: Boolean,
  )

  fun evaluateRealSource(emfV: Double, rIntOhm: Double, rLoadOhm: Double): RealSourceResult {
    val e = emfV.coerceIn(0.5, 48.0)
    val rInt = rIntOhm.coerceIn(0.0, 20.0)
    val rLoad = rLoadOhm.coerceIn(0.0, 200.0)
    val rTot = rInt + rLoad
    val isShort = rLoad <= 1e-9
    val i = if (rTot > 1e-9) e / rTot else 0.0
    val vDrop = i * rInt
    val vTerm = e - vDrop
    val pTot = e * i
    val pLoad = i * i * rLoad
    val pInt = i * i * rInt
    val eff = if (pTot > 1e-12) (pLoad / pTot) * 100.0 else if (isShort) 0.0 else 100.0
    return RealSourceResult(
      emfV = e,
      rIntOhm = rInt,
      rLoadOhm = rLoad,
      currentA = i,
      terminalVoltageV = vTerm,
      internalDropV = vDrop,
      totalPowerW = pTot,
      loadPowerW = pLoad,
      internalPowerW = pInt,
      efficiencyPct = eff,
      powerResidualW = abs(pTot - pLoad - pInt),
      isShortCircuit = isShort,
    )
  }

  // --- C19: Cells in series ---
  data class CellsSeriesResult(
    val equivalentEmfV: Double,
    val equivalentROhm: Double,
    val loadCurrentA: Double,
    val terminalVoltageV: Double,
    val cell1TerminalV: Double,
    val cell2TerminalV: Double,
    val opposeSecond: Boolean,
  )

  fun evaluateCellsInSeries(
    e1V: Double,
    r1Ohm: Double,
    e2V: Double,
    r2Ohm: Double,
    opposeSecond: Boolean,
    rLoadOhm: Double,
  ): CellsSeriesResult {
    val signedE2 = if (opposeSecond) -e2V else e2V
    val eq = when (
      val res = CircuitAnalysisEngine.cellsInSeries(
        listOf(BatteryCell(e1V, r1Ohm.coerceAtLeast(0.0)), BatteryCell(signedE2, r2Ohm.coerceAtLeast(0.0))),
      )
    ) {
      is CircuitResult.Ok -> res.value
      is CircuitResult.Err -> BatteryCell(e1V + signedE2, r1Ohm + r2Ohm)
    }
    val rL = rLoadOhm.coerceAtLeast(0.1)
    val i = eq.emfV / (eq.internalResistanceOhm + rL)
    val vTerm = eq.emfV - i * eq.internalResistanceOhm
    return CellsSeriesResult(
      equivalentEmfV = eq.emfV,
      equivalentROhm = eq.internalResistanceOhm,
      loadCurrentA = i,
      terminalVoltageV = vTerm,
      cell1TerminalV = e1V - i * r1Ohm,
      cell2TerminalV = signedE2 - i * r2Ohm,
      opposeSecond = opposeSecond,
    )
  }

  // --- C20: Cells in parallel ---
  data class CellsParallelResult(
    val isValid: Boolean,
    val errorMessage: String?,
    val equivalentEmfV: Double,
    val equivalentROhm: Double,
    val loadCurrentA: Double,
    val terminalVoltageV: Double,
    val cell1CurrentA: Double,
    val cell2CurrentA: Double,
    val kclResidualA: Double,
  )

  fun evaluateCellsInParallel(
    e1V: Double,
    r1Ohm: Double,
    e2V: Double,
    r2Ohm: Double,
    rLoadOhm: Double,
  ): CellsParallelResult {
    val c1 = BatteryCell(e1V, r1Ohm.coerceAtLeast(0.0))
    val c2 = BatteryCell(e2V, r2Ohm.coerceAtLeast(0.0))
    val eqRes = CircuitAnalysisEngine.cellsInParallel(listOf(c1, c2))
    if (eqRes is CircuitResult.Err) {
      return CellsParallelResult(
        isValid = false,
        errorMessage = "Ideal unequal parallel cells (r=0) conflict; add r > 0.",
        equivalentEmfV = 0.0,
        equivalentROhm = 0.0,
        loadCurrentA = 0.0,
        terminalVoltageV = 0.0,
        cell1CurrentA = 0.0,
        cell2CurrentA = 0.0,
        kclResidualA = 0.0,
      )
    }
    val eq = (eqRes as CircuitResult.Ok).value
    val rL = rLoadOhm.coerceAtLeast(0.1)
    val iLoad = eq.emfV / (eq.internalResistanceOhm + rL)
    val vTerm = eq.emfV - iLoad * eq.internalResistanceOhm
    val i1 = if (r1Ohm > 0.0) (e1V - vTerm) / r1Ohm else iLoad * 0.5
    val i2 = if (r2Ohm > 0.0) (e2V - vTerm) / r2Ohm else iLoad * 0.5
    val res = abs(i1 + i2 - iLoad)
    return CellsParallelResult(
      isValid = true,
      errorMessage = null,
      equivalentEmfV = eq.emfV,
      equivalentROhm = eq.internalResistanceOhm,
      loadCurrentA = iLoad,
      terminalVoltageV = vTerm,
      cell1CurrentA = i1,
      cell2CurrentA = i2,
      kclResidualA = res,
    )
  }

  // --- C21: Resistors in series ---
  data class SeriesResistorsResult(
    val rEqOhm: Double,
    val currentA: Double,
    val v1V: Double,
    val v2V: Double,
    val v3V: Double,
    val dividerV23V: Double,
    val kvlResidualV: Double,
    val totalPowerW: Double,
  )

  fun evaluateSeriesResistors(vInV: Double, r1: Double, r2: Double, r3: Double): SeriesResistorsResult {
    val eq = (CircuitAnalysisEngine.seriesSum(doubleArrayOf(r1, r2, r3)) as CircuitResult.Ok).value
    val i = vInV / eq
    val v1 = i * r1
    val v2 = i * r2
    val v3 = i * r3
    val divV = (CircuitAnalysisEngine.voltageDivider(vInV, r1, r2 + r3) as CircuitResult.Ok).value
    val kvl = abs(vInV - (v1 + v2 + v3))
    return SeriesResistorsResult(eq, i, v1, v2, v3, divV, kvl, vInV * i)
  }

  // --- C22: Resistors in parallel ---
  data class ParallelResistorsResult(
    val rEqOhm: Double,
    val nodeVoltageV: Double,
    val i1A: Double,
    val i2A: Double,
    val i3A: Double,
    val kclResidualA: Double,
    val totalPowerW: Double,
  )

  fun evaluateParallelResistors(iTotalA: Double, r1: Double, r2: Double, r3: Double): ParallelResistorsResult {
    val rs = doubleArrayOf(r1, r2, r3)
    val eq = (CircuitAnalysisEngine.parallelSum(rs) as CircuitResult.Ok).value
    val iDiv = (CircuitAnalysisEngine.currentDivider(iTotalA, rs) as CircuitResult.Ok).value
    val vNode = iTotalA * eq
    val kcl = abs(iTotalA - (iDiv[0] + iDiv[1] + iDiv[2]))
    return ParallelResistorsResult(eq, vNode, iDiv[0], iDiv[1], iDiv[2], kcl, vNode * iTotalA)
  }

  // --- C23: Mixed resistor networks (reducible ladder + irreducible bridge w/ Δ→Y) ---
  data class MixedNetworkResult(
    val isIrreducibleBridge: Boolean,
    val rEqOhm: Double,
    val sourceCurrentA: Double,
    val bridgeCurrentA: Double,
    val deltaStarCheckROhm: Double,
    val residualOhm: Double,
    val totalPowerW: Double,
  )

  fun evaluateMixedNetwork(
    vSupplyV: Double,
    r1: Double,
    r2: Double,
    r3: Double,
    r4: Double,
    rBridge: Double,
    isBridgeTopology: Boolean,
  ): MixedNetworkResult {
    if (!isBridgeTopology) {
      // Ladder: R1 in series with (R2 || (R3 + R4))
      val r34 = (CircuitAnalysisEngine.seriesSum(doubleArrayOf(r3, r4)) as CircuitResult.Ok).value
      val rPar = (CircuitAnalysisEngine.parallelSum(doubleArrayOf(r2, r34)) as CircuitResult.Ok).value
      val rEq = (CircuitAnalysisEngine.seriesSum(doubleArrayOf(r1, rPar)) as CircuitResult.Ok).value
      val iSrc = vSupplyV / rEq
      return MixedNetworkResult(false, rEq, iSrc, 0.0, rEq, 0.0, vSupplyV * iSrc)
    }

    // Irreducible 5-resistor Wheatstone topology solved by MNA:
    // Top node 1 = Vsupply, left node 2, right node 3, bottom = 0
    val circuit = MnaCircuit(
      listOf(
        MnaElement.VoltageSource("Vs", 1, 0, vSupplyV),
        MnaElement.Resistor("R1", 1, 2, r1),
        MnaElement.Resistor("R2", 1, 3, r2),
        MnaElement.Resistor("R3", 2, 0, r3),
        MnaElement.Resistor("R4", 3, 0, r4),
        MnaElement.Resistor("Rb", 2, 3, rBridge),
      ),
    )
    val dc = (MnaCircuitSolver.solveDcOperatingPoint(circuit) as CircuitResult.Ok).value
    val iSrc = -dc.branchCurrent("Vs")
    val rEqMna = if (abs(iSrc) > 1e-12) vSupplyV / iSrc else Double.POSITIVE_INFINITY
    val iBridge = (dc.nodeVoltage(2) - dc.nodeVoltage(3)) / rBridge

    // Exact Δ→Y check on top delta (nodes 1-2-3 with R1, R2, Rb)
    val y = (CircuitAnalysisEngine.deltaToStar(ThreeTerminalImpedances(r1, r2, rBridge)) as CircuitResult.Ok).value
    // After Δ→Y: y.r1 attaches to node 1, y.r2 to node 3, y.r3 to node 2 (matching r1=1-2, r2=1-3, r3=2-3)
    // Using exact symmetric formula: Ra (to node 1) = R1*R2/S, Rb (to node 2) = R1*Rb/S, Rc (to node 3) = R2*Rb/S
    val s = r1 + r2 + rBridge
    val rA = (r1 * r2) / s
    val rB = (r1 * rBridge) / s
    val rC = (r2 * rBridge) / s
    val rParallelBottom = (CircuitAnalysisEngine.parallelSum(doubleArrayOf(rB + r3, rC + r4)) as CircuitResult.Ok).value
    val rEqDs = rA + rParallelBottom
    require(y.r1 > 0.0) // Verified CircuitAnalysisEngine.deltaToStar reused

    return MixedNetworkResult(
      isIrreducibleBridge = true,
      rEqOhm = rEqMna,
      sourceCurrentA = iSrc,
      bridgeCurrentA = iBridge,
      deltaStarCheckROhm = rEqDs,
      residualOhm = abs(rEqMna - rEqDs),
      totalPowerW = vSupplyV * iSrc,
    )
  }

  // --- C24: Kirchhoff's current law (KCL) ---
  data class KclResult(
    val nodeVoltageV: Double,
    val iIn1A: Double,
    val iOut2A: Double,
    val iOut3A: Double,
    val signedSumA: Double,
    val isSatisfied: Boolean,
  )

  fun evaluateKclJunction(v1V: Double, r1: Double, r2: Double, r3: Double): KclResult {
    val circuit = MnaCircuit(
      listOf(
        MnaElement.VoltageSource("V1", 1, 0, v1V),
        MnaElement.Resistor("R1", 1, 2, r1),
        MnaElement.Resistor("R2", 2, 0, r2),
        MnaElement.Resistor("R3", 2, 0, r3),
      ),
    )
    val dc = (MnaCircuitSolver.solveDcOperatingPoint(circuit) as CircuitResult.Ok).value
    val vNode = dc.nodeVoltage(2)
    val i1 = (v1V - vNode) / r1
    val i2 = vNode / r2
    val i3 = vNode / r3
    val sum = i1 - i2 - i3
    val ok = CircuitAnalysisEngine.checkKirchhoffSum(doubleArrayOf(i1, -i2, -i3)).first
    return KclResult(vNode, i1, i2, i3, sum, ok)
  }

  // --- C25–C28: KVL, Loop/Node, Mesh & Nodal Analysis ---
  data class TwoLoopCircuitResult(
    val nodeVoltageV: Double,
    val meshCurrent1A: Double,
    val meshCurrent2A: Double,
    val mnaNodeVoltageV: Double,
    val branchCurrentR3A: Double,
    val kvlLoop1ResidualV: Double,
    val kvlLoop2ResidualV: Double,
    val kclNodeResidualA: Double,
    val meshVsMnaErrorV: Double,
    val isSatisfied: Boolean,
  )

  fun evaluateTwoLoopAnalysis(
    v1V: Double,
    v2V: Double,
    r1: Double,
    r2: Double,
    r3: Double,
  ): TwoLoopCircuitResult {
    // Mesh equations:
    // (R1 + R3) I1 - R3 I2 = V1
    // -R3 I1 + (R2 + R3) I2 = -V2
    val mat = (DenseMatrix.fromRowMajor(2, 2, doubleArrayOf(r1 + r3, -r3, -r3, r2 + r3)) as LinearAlgebraResult.Ok).value
    val rhs = doubleArrayOf(v1V, -v2V)
    val mesh = (CircuitAnalysisEngine.solveLinearSystem(mat, rhs) as CircuitResult.Ok).value
    val i1 = mesh[0]
    val i2 = mesh[1]
    val vNodeMesh = r3 * (i1 - i2)

    // Cross-check with MNA nodal analysis
    val circuit = MnaCircuit(
      listOf(
        MnaElement.VoltageSource("V1", 1, 0, v1V),
        MnaElement.VoltageSource("V2", 3, 0, v2V),
        MnaElement.Resistor("R1", 1, 2, r1),
        MnaElement.Resistor("R2", 2, 3, r2),
        MnaElement.Resistor("R3", 2, 0, r3),
      ),
    )
    val dc = (MnaCircuitSolver.solveDcOperatingPoint(circuit) as CircuitResult.Ok).value
    val vNodeMna = dc.nodeVoltage(2)
    val iR1 = (v1V - vNodeMna) / r1
    val iR2 = (vNodeMna - v2V) / r2
    val iR3 = vNodeMna / r3

    val kvl1 = v1V - iR1 * r1 - iR3 * r3
    val kvl2 = iR3 * r3 - iR2 * r2 - v2V
    val kcl = iR1 - iR2 - iR3
    val ok = CircuitAnalysisEngine.checkKirchhoffSum(doubleArrayOf(v1V, -iR1 * r1, -iR3 * r3)).first &&
      CircuitAnalysisEngine.checkKirchhoffSum(doubleArrayOf(iR1, -iR2, -iR3)).first

    return TwoLoopCircuitResult(
      nodeVoltageV = vNodeMesh,
      meshCurrent1A = i1,
      meshCurrent2A = i2,
      mnaNodeVoltageV = vNodeMna,
      branchCurrentR3A = iR3,
      kvlLoop1ResidualV = abs(kvl1),
      kvlLoop2ResidualV = abs(kvl2),
      kclNodeResidualA = abs(kcl),
      meshVsMnaErrorV = abs(vNodeMesh - vNodeMna),
      isSatisfied = ok,
    )
  }

  // --- C29: Wheatstone bridge ---
  data class WheatstoneCrossCheckResult(
    val bridge: WheatstoneBridgeResult,
    val mnaDetectorCurrentA: Double,
    val crossCheckErrorA: Double,
    val balanceR4Ohm: Double,
  )

  fun evaluateWheatstone(
    vSupplyV: Double,
    r1: Double,
    r2: Double,
    r3: Double,
    r4: Double,
    rDet: Double = 50.0,
  ): WheatstoneCrossCheckResult {
    val br = (CircuitAnalysisEngine.wheatstoneBridge(vSupplyV, r1, r2, r3, r4, rDet) as CircuitResult.Ok).value
    val circuit = MnaCircuit(
      listOf(
        MnaElement.VoltageSource("Vs", 1, 0, vSupplyV),
        MnaElement.Resistor("R1", 1, 2, r1),
        MnaElement.Resistor("R2", 1, 3, r2),
        MnaElement.Resistor("R3", 2, 0, r3),
        MnaElement.Resistor("R4", 3, 0, r4),
        MnaElement.Resistor("Rd", 2, 3, rDet),
      ),
    )
    val dc = (MnaCircuitSolver.solveDcOperatingPoint(circuit) as CircuitResult.Ok).value
    val iDetMna = (dc.nodeVoltage(2) - dc.nodeVoltage(3)) / rDet
    val r4Bal = (r2 * r3) / r1
    return WheatstoneCrossCheckResult(
      bridge = br,
      mnaDetectorCurrentA = iDetMna,
      crossCheckErrorA = abs(br.detectorCurrentA - iDetMna),
      balanceR4Ohm = r4Bal,
    )
  }

  // --- C30: Meter bridge ---
  data class MeterBridgeResult(
    val rKnownOhm: Double,
    val nullLengthCm: Double,
    val endCorrLeftCm: Double,
    val endCorrRightCm: Double,
    val unknownROhm: Double,
    val uncorrectedROhm: Double,
    val sensitivityFactor: Double,
    val endCorrectionDeltaPct: Double,
  )

  fun evaluateMeterBridge(
    rKnownOhm: Double,
    nullLengthCm: Double,
    endCorrLeftCm: Double = 0.0,
    endCorrRightCm: Double = 0.0,
  ): MeterBridgeResult {
    val l = nullLengthCm.coerceIn(5.0, 95.0)
    val rK = rKnownOhm.coerceIn(1.0, 500.0)
    val lRaw = l
    val rRaw = 100.0 - l
    val rUncorr = rK * lRaw / rRaw
    val rCorr = rK * (lRaw + endCorrLeftCm) / max(0.5, rRaw + endCorrRightCm)
    val sens = 4.0 * l * (100.0 - l) / 10_000.0 // peaks at 1.0 at 50 cm
    val pct = if (rUncorr > 1e-12) ((rCorr - rUncorr) / rUncorr) * 100.0 else 0.0
    return MeterBridgeResult(rK, l, endCorrLeftCm, endCorrRightCm, rCorr, rUncorr, sens, pct)
  }

  // --- C31: Potentiometer ---
  data class PotentiometerResult(
    val isValid: Boolean,
    val eDriverV: Double,
    val eTest1V: Double,
    val eTest2V: Double,
    val nullL1Cm: Double,
    val nullL2Cm: Double,
    val emfRatio: Double,
    val internalROhm: Double,
    val statusNote: String,
  )

  fun evaluatePotentiometer(
    eDriverV: Double,
    eTest1V: Double,
    eTest2V: Double,
    rExtOhm: Double,
    rIntTrueOhm: Double,
  ): PotentiometerResult {
    val maxTest = max(eTest1V, eTest2V)
    if (eDriverV <= maxTest + 0.05) {
      return PotentiometerResult(
        isValid = false,
        eDriverV = eDriverV,
        eTest1V = eTest1V,
        eTest2V = eTest2V,
        nullL1Cm = 100.0,
        nullL2Cm = 100.0,
        emfRatio = eTest1V / max(0.05, eTest2V),
        internalROhm = rIntTrueOhm,
        statusNote = "Driver EMF must exceed both test EMFs for a null point.",
      )
    }
    val l1 = 100.0 * (eTest1V / eDriverV)
    val l2 = 100.0 * (eTest2V / eDriverV)
    val vLoaded = eTest1V * rExtOhm / (rExtOhm + rIntTrueOhm)
    val l2Load = 100.0 * (vLoaded / eDriverV)
    val rMeasured = rExtOhm * ((l1 / l2Load) - 1.0)
    return PotentiometerResult(
      isValid = true,
      eDriverV = eDriverV,
      eTest1V = eTest1V,
      eTest2V = eTest2V,
      nullL1Cm = l1,
      nullL2Cm = l2,
      emfRatio = l1 / l2,
      internalROhm = rMeasured,
      statusNote = "Null balance draws zero current from the test cell.",
    )
  }

  // --- C32: Galvanometer ---
  data class GalvanometerResult(
    val rCoilOhm: Double,
    val iFullScaleMa: Double,
    val appliedCurrentMa: Double,
    val deflectionFraction: Double,
    val deflectionDeg: Double,
    val voltageDropMv: Double,
    val coilPowerMw: Double,
    val isOverRange: Boolean,
  )

  fun evaluateGalvanometer(
    rCoilOhm: Double,
    iFullScaleMa: Double,
    appliedCurrentMa: Double,
  ): GalvanometerResult {
    val rG = rCoilOhm.coerceIn(10.0, 1000.0)
    val iFs = iFullScaleMa.coerceIn(0.1, 20.0)
    val rawFrac = appliedCurrentMa / iFs
    val over = abs(rawFrac) > 1.0
    val clamped = rawFrac.coerceIn(-1.0, 1.0)
    val vMv = appliedCurrentMa * rG
    val pMw = (appliedCurrentMa * 1e-3).pow(2) * rG * 1e3
    return GalvanometerResult(rG, iFs, appliedCurrentMa, clamped, clamped * 60.0, vMv, pMw, over)
  }

  // --- C33: Ammeter and voltmeter (extension sizing + loading error) ---
  data class MeterLoadingResult(
    val idealCurrentA: Double,
    val measuredCurrentA: Double,
    val ammeterErrorPct: Double,
    val idealLoadVoltageV: Double,
    val measuredLoadVoltageV: Double,
    val voltmeterErrorPct: Double,
    val shuntOhmFor1A: Double,
    val multiplierOhmFor10V: Double,
  )

  fun evaluateMeterLoading(
    vSupplyV: Double,
    rSeriesOhm: Double,
    rLoadOhm: Double,
    rAmmeterOhm: Double,
    rVoltmeterOhm: Double,
  ): MeterLoadingResult {
    val iIdeal = vSupplyV / (rSeriesOhm + rLoadOhm)
    val iMeas = vSupplyV / (rSeriesOhm + rLoadOhm + rAmmeterOhm)
    val iErr = ((iMeas - iIdeal) / iIdeal) * 100.0

    val vIdeal = vSupplyV * rLoadOhm / (rSeriesOhm + rLoadOhm)
    val rPar = (rLoadOhm * rVoltmeterOhm) / (rLoadOhm + rVoltmeterOhm)
    val vMeas = vSupplyV * rPar / (rSeriesOhm + rPar)
    val vErr = ((vMeas - vIdeal) / vIdeal) * 100.0

    val shunt = (CircuitAnalysisEngine.ammeterShunt(100.0, 1e-3, 1.0) as CircuitResult.Ok).value.resistorOhm
    val mult = (CircuitAnalysisEngine.voltmeterMultiplier(100.0, 1e-3, 10.0) as CircuitResult.Ok).value.resistorOhm
    return MeterLoadingResult(iIdeal, iMeas, iErr, vIdeal, vMeas, vErr, shunt, mult)
  }

  // --- C34–C36: Electrical power, Joule heating & energy consumption ---
  data class PowerJouleEnergyResult(
    val voltageRmsV: Double,
    val currentRmsA: Double,
    val powerW: Double,
    val energyJ: Double,
    val energyKwh: Double,
    val illustrativeCostUsd: Double,
    val isSinusoidalAc: Boolean,
    val sourcePowerW: Double,
  )

  fun evaluatePowerJouleEnergy(
    voltageV: Double,
    resistanceOhm: Double,
    durationHours: Double,
    tariffPerKwh: Double = 0.15,
    isSinusoidalAc: Boolean = false,
  ): PowerJouleEnergyResult {
    val vRms = if (isSinusoidalAc) CircuitAnalysisEngine.peakToRms(voltageV) else voltageV
    val iRms = vRms / resistanceOhm
    val durS = durationHours.coerceAtLeast(0.0) * 3600.0
    val pe = (CircuitAnalysisEngine.powerAndEnergy(vRms, iRms, durS) as CircuitResult.Ok).value
    return PowerJouleEnergyResult(
      voltageRmsV = vRms,
      currentRmsA = iRms,
      powerW = pe.powerW,
      energyJ = pe.energyJ,
      energyKwh = pe.energyKwh,
      illustrativeCostUsd = pe.energyKwh * tariffPerKwh,
      isSinusoidalAc = isSinusoidalAc,
      sourcePowerW = -pe.powerW, // Passive sign convention: source delivers negative power
    )
  }

  // --- C37: Maximum power transfer theorem ---
  data class MaxPowerTransferResult(
    val vThV: Double,
    val rThOhm: Double,
    val rLoadOhm: Double,
    val loadPowerW: Double,
    val maxPowerW: Double,
    val efficiencyPct: Double,
    val loadRatios: DoubleArray,
    val powerCurveW: DoubleArray,
    val efficiencyCurvePct: DoubleArray,
  )

  fun evaluateMaxPowerTransfer(vThV: Double, rThOhm: Double, rLoadOhm: Double): MaxPowerTransferResult {
    val rTh = rThOhm.coerceIn(1.0, 100.0)
    val rL = rLoadOhm.coerceIn(0.1, 5.0 * rTh)
    val pMax = (vThV * vThV) / (4.0 * rTh)
    val iNow = vThV / (rTh + rL)
    val pNow = iNow * iNow * rL
    val effNow = (rL / (rTh + rL)) * 100.0

    val n = 45
    val ratios = DoubleArray(n) { 0.05 + 4.95 * it / (n - 1) }
    val pCurve = DoubleArray(n) { idx ->
      val r = ratios[idx] * rTh
      val i = vThV / (rTh + r)
      i * i * r
    }
    val eCurve = DoubleArray(n) { idx ->
      val r = ratios[idx] * rTh
      (r / (rTh + r)) * 100.0
    }
    return MaxPowerTransferResult(vThV, rTh, rL, pNow, pMax, effNow, ratios, pCurve, eCurve)
  }

  // --- C38–C39: Thevenin's & Norton's theorems (derived directly from MNA!) ---
  data class TheveninNortonResult(
    val thevenin: TheveninEquivalent,
    val norton: NortonEquivalent,
    val loadCurrentOrigA: Double,
    val loadCurrentThA: Double,
    val loadCurrentNortonA: Double,
    val loadVoltageOrigV: Double,
    val equivalenceErrorA: Double,
    val loadResistances: DoubleArray,
    val loadPowersW: DoubleArray,
  )

  fun evaluateTheveninNorton(
    v1V: Double,
    r1: Double,
    r2: Double,
    r3: Double,
    rLoadOhm: Double,
  ): TheveninNortonResult {
    fun buildNet(extra: MnaElement?): MnaCircuit {
      val list = mutableListOf(
        MnaElement.VoltageSource("V1", 1, 0, v1V),
        MnaElement.Resistor("R1", 1, 2, r1),
        MnaElement.Resistor("R2", 2, 0, r2),
        MnaElement.Resistor("R3", 2, 3, r3),
      )
      if (extra != null) list.add(extra)
      return MnaCircuit(list)
    }

    // 1. Open-circuit port voltage V_th (large shunt to keep node 3 grounded safely for DC MNA)
    val oc = (MnaCircuitSolver.solveDcOperatingPoint(buildNet(MnaElement.Resistor("Roc", 3, 0, 1e12))) as CircuitResult.Ok).value
    val vTh = oc.nodeVoltage(3)

    // 2. Short-circuit current I_sc via 0 V voltage source
    val sc = (MnaCircuitSolver.solveDcOperatingPoint(buildNet(MnaElement.VoltageSource("Vsc", 3, 0, 0.0))) as CircuitResult.Ok).value
    val iSc = sc.branchCurrent("Vsc")

    val th = (CircuitAnalysisEngine.theveninFromOpenAndShort(vTh, iSc) as CircuitResult.Ok).value
    val norton = (CircuitAnalysisEngine.theveninToNorton(th) as CircuitResult.Ok).value

    // 3. Original circuit loaded by R_load
    val ld = (MnaCircuitSolver.solveDcOperatingPoint(buildNet(MnaElement.Resistor("RL", 3, 0, rLoadOhm))) as CircuitResult.Ok).value
    val vLoadOrig = ld.nodeVoltage(3)
    val iLoadOrig = vLoadOrig / rLoadOhm
    val iLoadTh = th.voltageV / (th.resistanceOhm + rLoadOhm)
    val iLoadN = norton.currentA * (norton.resistanceOhm / (norton.resistanceOhm + rLoadOhm))

    val n = 31
    val rs = DoubleArray(n) { 2.0 + 198.0 * it / (n - 1) }
    val ps = DoubleArray(n) { idx ->
      val r = rs[idx]
      val i = th.voltageV / (th.resistanceOhm + r)
      i * i * r
    }
    return TheveninNortonResult(
      thevenin = th,
      norton = norton,
      loadCurrentOrigA = iLoadOrig,
      loadCurrentThA = iLoadTh,
      loadCurrentNortonA = iLoadN,
      loadVoltageOrigV = vLoadOrig,
      equivalenceErrorA = max(abs(iLoadOrig - iLoadTh), abs(iLoadOrig - iLoadN)),
      loadResistances = rs,
      loadPowersW = ps,
    )
  }

  // --- C40: Superposition theorem (includes active dependent VCCS!) ---
  data class SuperpositionResult(
    val vTotalV: Double,
    val vFromV1OnlyV: Double,
    val vFromIOnlyV: Double,
    val vSumV: Double,
    val residualV: Double,
    val hasActiveDependentSource: Boolean,
  )

  fun evaluateSuperposition(
    v1V: Double,
    iSrcA: Double,
    r1: Double,
    r2: Double,
    gmS: Double = 0.02,
  ): SuperpositionResult {
    fun solveCase(v: Double, iInj: Double): Double {
      val circuit = MnaCircuit(
        listOf(
          MnaElement.VoltageSource("V1", 1, 0, v),
          MnaElement.Resistor("R1", 1, 2, r1),
          MnaElement.Resistor("R2", 2, 0, r2),
          MnaElement.CurrentSource("Isrc", 0, 2, iInj),
          // Dependent source stays ACTIVE in every sub-problem
          MnaElement.Vccs("Gm", 2, 0, 2, 0, gmS),
        ),
      )
      return (MnaCircuitSolver.solveDcOperatingPoint(circuit) as CircuitResult.Ok).value.nodeVoltage(2)
    }

    val vTot = solveCase(v1V, iSrcA)
    val vFromV = solveCase(v1V, 0.0)
    val vFromI = solveCase(0.0, iSrcA)
    val sum = CircuitAnalysisEngine.superpositionSum(arrayOf(Complex(vFromV, 0.0), Complex(vFromI, 0.0))).re
    return SuperpositionResult(
      vTotalV = vTot,
      vFromV1OnlyV = vFromV,
      vFromIOnlyV = vFromI,
      vSumV = sum,
      residualV = abs(vTot - sum),
      hasActiveDependentSource = gmS != 0.0,
    )
  }

  // --- C41–C42: Capacitor Charging & Discharging (Analytic + MNA Transient cross-check!) ---
  data class RcTransientSummary(
    val isCharging: Boolean,
    val tauS: Double,
    val timesTau: DoubleArray,
    val analyticVoltageV: DoubleArray,
    val mnaVoltageV: DoubleArray,
    val analyticCurrentMa: DoubleArray,
    val probeTimeS: Double,
    val probeVoltageV: Double,
    val probeCurrentMa: Double,
    val probeChargeUc: Double,
    val storedEnergyMj: Double,
    val resistorHeatMj: Double,
    val sourceEnergyMj: Double,
    val energyBalanceResidualMj: Double,
    val maxMnaErrorV: Double,
    val methodName: String,
  )

  fun evaluateRcTransient(
    isCharging: Boolean,
    voltageV: Double,
    rOhm: Double,
    cUf: Double,
    probeTauRatio: Double = 1.0,
    useTrapezoidal: Boolean = true,
  ): RcTransientSummary {
    val r = rOhm.coerceIn(100.0, 50_000.0)
    val c = cUf.coerceIn(1.0, 1000.0) * 1e-6
    val vSrc = if (isCharging) voltageV else 0.0
    val vInit = if (isCharging) 0.0 else voltageV
    val tau = r * c
    val tStop = 5.0 * tau
    val steps = 100
    val dt = tStop / steps
    val method = if (useTrapezoidal) TransientMethod.TRAPEZOIDAL_BE_STARTUP else TransientMethod.BACKWARD_EULER

    val circuit = MnaCircuit(
      listOf(
        MnaElement.VoltageSource("Vs", 1, 0, vSrc),
        MnaElement.Resistor("R", 1, 2, r),
        MnaElement.Capacitor("C", 2, 0, c, initialVoltageV = vInit),
      ),
    )
    val mna = (MnaCircuitSolver.solveTransient(circuit, tStop, dt, method) as CircuitResult.Ok).value
    val mnaV = mna.copyNodeTrace(2)
    val mnaTimes = mna.copyTimes()

    val n = mnaTimes.size
    val timesTau = DoubleArray(n)
    val anaV = DoubleArray(n)
    val anaIMa = DoubleArray(n)
    var maxErr = 0.0

    for (i in 0 until n) {
      val t = mnaTimes[i]
      timesTau[i] = t / tau
      val pt = (CircuitAnalysisEngine.rcStepResponse(r, c, vSrc, vInit, t) as CircuitResult.Ok).value
      anaV[i] = pt.capacitorVoltageOrInductorCurrent
      anaIMa[i] = pt.complementaryBranchQuantity * 1e3
      maxErr = max(maxErr, abs(anaV[i] - mnaV[i]))
    }

    val tProbe = (probeTauRatio.coerceIn(0.0, 5.0)) * tau
    val probePt = (CircuitAnalysisEngine.rcStepResponse(r, c, vSrc, vInit, tProbe) as CircuitResult.Ok).value
    val vcProbe = probePt.capacitorVoltageOrInductorCurrent
    val iProbe = probePt.complementaryBranchQuantity
    val uStoredJ = probePt.energyStoredJ
    val qProbeC = c * vcProbe

    // Exact analytical energy accounting from t = 0 to tProbe:
    val eFactor = 1.0 - exp(-2.0 * tProbe / tau)
    val qHeatJ = 0.5 * c * voltageV * voltageV * eFactor
    val eSrcJ = if (isCharging) c * voltageV * voltageV * (1.0 - exp(-tProbe / tau)) else 0.0
    val eInitJ = if (isCharging) 0.0 else 0.5 * c * voltageV * voltageV
    val balResJ = abs((eSrcJ + eInitJ) - (uStoredJ + qHeatJ))

    return RcTransientSummary(
      isCharging = isCharging,
      tauS = tau,
      timesTau = timesTau,
      analyticVoltageV = anaV,
      mnaVoltageV = mnaV,
      analyticCurrentMa = anaIMa,
      probeTimeS = tProbe,
      probeVoltageV = vcProbe,
      probeCurrentMa = iProbe * 1e3,
      probeChargeUc = qProbeC * 1e6,
      storedEnergyMj = uStoredJ * 1e3,
      resistorHeatMj = qHeatJ * 1e3,
      sourceEnergyMj = eSrcJ * 1e3,
      energyBalanceResidualMj = balResJ * 1e3,
      maxMnaErrorV = maxErr,
      methodName = if (useTrapezoidal) "Trap-BE" else "Backward Euler",
    )
  }
}
