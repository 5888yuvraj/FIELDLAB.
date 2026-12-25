package com.example.physics.acoustics

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Stage 7A.2 spatial convergence and frequency-domain cross-model verification suite for
 * [LayeredRelaxationWaveEngine] against exact analytical solutions, refined self-references, and
 * Stage 6X [DispersiveLayeredAcousticAnalysis].
 *
 * Pure JVM / pure Kotlin (no Android, Compose, or network dependencies).
 */
class LayeredRelaxationConvergenceTest {

  private fun lossless(rho: Double, c0: Double, label: String = "") =
    AcousticRelaxationMaterial.lossless(rho, c0, referenceRelaxationTimeSeconds = 1e-3, label = label)

  private fun singleRelax(rho: Double, c0: Double, delta: Double, tau: Double, label: String = "") =
    AcousticRelaxationMaterial.singleRelaxation(rho, c0, delta, tau, label = label)

  private fun wrapAngleRad(angle: Double): Double {
    var a = angle
    while (a > PI) a -= 2.0 * PI
    while (a <= -PI) a += 2.0 * PI
    return a
  }

  private fun order(eCoarse: Double, eFine: Double): Double =
    if (eCoarse > 0.0 && eFine > 0.0) ln(eCoarse / eFine) / ln(2.0) else Double.NaN

  private data class FieldErrors(
    val pL2: Double,
    val pLinf: Double,
    val uL2: Double,
    val uLinf: Double,
  )

  private data class ScatteringResult(
    val r: ComplexNumber,
    val t: ComplexNumber,
    val rEnergy: Double,
    val tEnergy: Double,
    val aEnergy: Double,
    val engineEnergyResidual: Double,
    val residualStoredRatio: Double,
  )

  private fun toneBurst(
    params: LayeredRelaxationDuctParameters,
    amplitudePa: Double,
    centerMeters: Double,
    sigmaMeters: Double,
    frequencyHz: Double,
    direction: AcousticPropagationDirection,
    sourceRegionIndex: Int,
  ): LayeredRelaxationInitialState {
    val src = params.regions[sourceRegionIndex]
    val mat = src.material
    val sample = AcousticRelaxationAnalysis.evaluate(mat, frequencyHz)
    val kRe = sample.wavenumber.real
    val zMag = sample.characteristicImpedance.magnitude
    val k0 = mat.relaxedBulkModulusPa
    val mNorm = sample.normalizedModulus
    val eAmp = amplitudePa / (k0 * mNorm.magnitude)
    val phiP = mNorm.phaseRad
    val phiZ = sample.characteristicImpedance.phaseRad
    val invTwoSigmaSq = 1.0 / (2.0 * sigmaMeters * sigmaMeters)
    val omega = 2.0 * PI * frequencyHz

    val n = params.cellCount
    val e = DoubleArray(n)
    val m = Array(n) { i ->
      DoubleArray(params.regions[params.regionIndexForCell(i)].material.mechanismCount)
    }
    for (i in src.startCellIndex until src.endCellExclusive) {
      val d = params.cellCenterPositionAt(i) - centerMeters
      val env = exp(-(d * d) * invTwoSigmaSq)
      val phase = -direction.sign * kRe * d - phiP
      e[i] = eAmp * env * cos(phase)
      val row = m[i]
      for (k in row.indices) {
        val delta = mat.strengthAt(k)
        val tau = mat.relaxationTimeAt(k)
        if (delta == 0.0) continue
        val wt = omega * tau
        val hRe = (wt * wt) / (1.0 + wt * wt)
        val hIm = wt / (1.0 + wt * wt)
        row[k] = delta * eAmp * env * (hRe * cos(phase) - hIm * sin(phase))
      }
    }
    val u = DoubleArray(n + 1)
    for (j in src.startCellIndex..src.endCellExclusive) {
      val d = params.facePositionAt(j) - centerMeters
      val env = exp(-(d * d) * invTwoSigmaSq)
      val phase = -direction.sign * kRe * d - phiZ
      u[j] = (direction.sign * amplitudePa / zMag) * env * cos(phase)
    }
    return LayeredRelaxationInitialState(params, e, u, m)
  }

  /**
   * Computes exact single-frequency complex reflection `r(ω)` and transmission `t(ω)` coefficients
   * (amplitude and phase) via co-located characteristic `(p, u)` DFT decomposition on either side
   * of the interior stack under FieldLab's `e^{+jωt}`, forward `e^{-jkx}` convention.
   */
  private fun measureComplexScattering(
    params: LayeredRelaxationDuctParameters,
    frequencyHz: Double,
    incidenceDirection: AcousticIncidenceDirection,
    sigmaMeters: Double,
    totalDurationSeconds: Double,
    cflScale: Double = 0.4,
    fixedDtSeconds: Double? = null,
    probeOffsetMeters: Double = 0.08,
  ): ScatteringResult {
    val fromLeft = incidenceDirection == AcousticIncidenceDirection.FROM_LEFT
    val leftMat = params.leftReference.material
    val rightMat = params.rightReference.material
    val cL = leftMat.relaxedSoundSpeedMPerS
    val zL = leftMat.relaxedCharacteristicImpedance
    val cR = rightMat.relaxedSoundSpeedMPerS
    val zR = rightMat.relaxedCharacteristicImpedance
    val omega = 2.0 * PI * frequencyHz
    val kL = omega / cL
    val kR = omega / cR

    val leftReg = params.regions.first()
    val rightReg = params.regions.last()
    val xLeftIface = leftReg.endMeters
    val xRightIface = rightReg.startMeters

    // Pick interior probe faces strictly inside the left and right lossless buffers.
    val leftCellsFromIface = max(2, (probeOffsetMeters / leftReg.dxMeters).toInt())
    val rightCellsFromIface = max(2, (probeOffsetMeters / rightReg.dxMeters).toInt())
    val faceL = leftReg.endCellExclusive - leftCellsFromIface
    val faceR = rightReg.startCellIndex + rightCellsFromIface
    val deltaL = xLeftIface - params.facePositionAt(faceL)
    val deltaR = params.facePositionAt(faceR) - xRightIface

    val srcIdx = if (fromLeft) 0 else params.regionCount - 1
    // Place pulse center safely inside buffer while maximizing distance to the DFT probe (>6σ).
    val srcCenter = if (fromLeft) {
      minOf(0.5 * leftReg.lengthMeters, 0.55)
    } else {
      maxOf(rightReg.startMeters + 0.5 * rightReg.lengthMeters, rightReg.endMeters - 0.55)
    }
    val propDir = if (fromLeft) AcousticPropagationDirection.RIGHT else AcousticPropagationDirection.LEFT

    val init = toneBurst(
      params = params,
      amplitudePa = 100.0,
      centerMeters = srcCenter,
      sigmaMeters = sigmaMeters,
      frequencyHz = frequencyHz,
      direction = propDir,
      sourceRegionIndex = srcIdx,
    )
    val engine = LayeredRelaxationWaveEngine(params, init)

    val rawDt = fixedDtSeconds ?: (cflScale * params.minDxMeters / params.maxUnrelaxedSoundSpeedMPerS)
    val steps = ceil(totalDurationSeconds / rawDt).toInt()
    val dt = totalDurationSeconds / steps

    var pLRe = 0.0; var pLIm = 0.0
    var uLRe = 0.0; var uLIm = 0.0
    var pRRe = 0.0; var pRIm = 0.0
    var uRRe = 0.0; var uRIm = 0.0

    fun accumulate(stepIndex: Int) {
      val weight = if (stepIndex == 0 || stepIndex == steps) 0.5 else 1.0
      val t = engine.simulationTime
      val c = cos(omega * t) * weight
      val s = -sin(omega * t) * weight // e^{-jωt} extracts e^{+jωt} phasor
      val pL = 0.5 * (engine.pressureAt(faceL - 1) + engine.pressureAt(faceL))
      val uL = engine.velocityAt(faceL)
      val pR = 0.5 * (engine.pressureAt(faceR - 1) + engine.pressureAt(faceR))
      val uR = engine.velocityAt(faceR)
      pLRe += pL * c; pLIm += pL * s
      uLRe += uL * c; uLIm += uL * s
      pRRe += pR * c; pRIm += pR * s
      uRRe += uR * c; uRIm += uR * s
    }

    accumulate(0)
    for (s in 1..steps) {
      assertTrue("step failed at s=$s, dt=$dt", engine.step(dt))
      accumulate(s)
    }

    val pL = ComplexNumber(pLRe, pLIm)
    val uL = ComplexNumber(uLRe, uLIm)
    val pR = ComplexNumber(pRRe, pRIm)
    val uR = ComplexNumber(uRRe, uRIm)

    val rComplex: ComplexNumber
    val tComplex: ComplexNumber
    val rE: Double
    val tE: Double
    if (fromLeft) {
      val pIncAtProbe = (pL + uL * zL) * 0.5
      val pRefAtProbe = (pL - uL * zL) * 0.5
      val pTransAtProbe = (pR + uR * zR) * 0.5
      val pInc = pIncAtProbe * ComplexNumber(cos(kL * deltaL), -sin(kL * deltaL))
      val pRef = pRefAtProbe * ComplexNumber(cos(kL * deltaL), sin(kL * deltaL))
      val pTrans = pTransAtProbe * ComplexNumber(cos(kR * deltaR), sin(kR * deltaR))
      rComplex = pRef / pInc
      tComplex = pTrans / pInc
      rE = rComplex.magnitudeSquared
      tE = (zL / zR) * tComplex.magnitudeSquared
    } else {
      val pIncAtProbe = (pR - uR * zR) * 0.5
      val pRefAtProbe = (pR + uR * zR) * 0.5
      val pTransAtProbe = (pL - uL * zL) * 0.5
      val pInc = pIncAtProbe * ComplexNumber(cos(kR * deltaR), -sin(kR * deltaR))
      val pRef = pRefAtProbe * ComplexNumber(cos(kR * deltaR), sin(kR * deltaR))
      val pTrans = pTransAtProbe * ComplexNumber(cos(kL * deltaL), sin(kL * deltaL))
      rComplex = pRef / pInc
      tComplex = pTrans / pInc
      rE = rComplex.magnitudeSquared
      tE = (zR / zL) * tComplex.magnitudeSquared
    }
    val e = engine.energy()
    return ScatteringResult(
      r = rComplex,
      t = tComplex,
      rEnergy = rE,
      tEnergy = tE,
      aEnergy = 1.0 - rE - tE,
      engineEnergyResidual = abs(e.relativeEnergyBalanceResidual),
      residualStoredRatio = e.storedTotalEnergy / e.initialTotalEnergy,
    )
  }

  // --- 1. Energy balance: skew-adjointness (fixed dt & lossless) vs constant CFL ---

  @Test
  fun energyBalance_skewAdjointnessAndConstantCflConvergence() {
    val air = lossless(1.2, 340.0)
    val denseLossless = lossless(2.4, 380.0)
    val coreRelax = singleRelax(2.4, 380.0, delta = 0.4, tau = 3e-4)
    val tEnd = 0.004

    fun runEnergy(mat: AcousticRelaxationMaterial, targetDx: Double, fixedDt: Double?, cfl: Double): Double {
      val params = LayeredRelaxationDuctParameters.fromTargetGridSpacing(
        leftReference = LayeredRelaxationReferenceBuffer(air, 0.9),
        interiorLayers = listOf(LayeredRelaxationInteriorLayer(mat, 0.37)),
        rightReference = LayeredRelaxationReferenceBuffer(air, 0.9),
        crossSectionAreaM2 = 0.01,
        targetDxMeters = targetDx,
        boundaryConditions = RelaxationAcousticBoundaryConditions.RIGID_RIGID,
      )
      val init = LayeredRelaxationInitialState.rightTravelingGaussianPulse(params, 120.0, 0.45, 0.08)
      val engine = LayeredRelaxationWaveEngine(params, init)
      val rawDt = fixedDt ?: (cfl * params.minDxMeters / params.maxUnrelaxedSoundSpeedMPerS)
      val steps = ceil(tEnd / rawDt).toInt()
      val dt = tEnd / steps
      repeat(steps) { assertTrue(engine.step(dt)) }
      return abs(engine.energy().relativeEnergyBalanceResidual)
    }

    val dxs = listOf(0.04, 0.02, 0.01, 0.005)
    val losslessRes = dxs.map { runEnergy(denseLossless, it, fixedDt = null, cfl = 0.4) }
    val losslessFixedDtRes = dxs.map { runEnergy(denseLossless, it, fixedDt = 2.5e-6, cfl = 0.4) }
    val fixedDtRes = dxs.map { runEnergy(coreRelax, it, fixedDt = 2.5e-6, cfl = 0.4) }
    val cflRes = dxs.map { runEnergy(coreRelax, it, fixedDt = null, cfl = 0.4) }

    println("=== 7A.2 Energy-Balance Residual Decomposition ===")
    println("Lossless heterogeneous (CFL=0.4):   " + dxs.zip(losslessRes).joinToString { "dx=${it.first}->${it.second}" })
    println("Lossless fixed dt=2.5us:            " + dxs.zip(losslessFixedDtRes).joinToString { "dx=${it.first}->${it.second}" })
    val losslessOrders = (0 until losslessRes.size - 1).map { order(losslessRes[it], losslessRes[it + 1]) }
    println("Lossless const CFL orders:          " + losslessOrders.joinToString { "%.4f".format(it) })
    println("Relaxing fixed dt=2.5us:            " + dxs.zip(fixedDtRes).joinToString { "dx=${it.first}->${it.second}" })
    println("Relaxing const CFL=0.4 (dt~dx):     " + dxs.zip(cflRes).joinToString { "dx=${it.first}->${it.second}" })
    val orders = (0 until cflRes.size - 1).map { order(cflRes[it], cflRes[it + 1]) }
    println("Relaxing const CFL orders:          " + orders.joinToString { "%.4f".format(it) })

    // Skew-adjoint spatial operator has zero semi-discrete energy drift; observed lossless residual
    // is strictly the bounded O(dt^2) Velocity Verlet shadow-Hamiltonian oscillation.
    for (i in 0 until losslessRes.size - 1) {
      assertTrue("Expected monotonic lossless Verlet O(dt^2) reduction: $losslessRes", losslessRes[i + 1] < losslessRes[i])
    }
    assertTrue("Expected ~O(dt^2) lossless energy oscillation order, got ${losslessOrders.last()}", losslessOrders.last() in 1.8..2.2)
    // Fixed small dt stays locked near the temporal error floor (does not scale down as dx^2).
    assertTrue("Expected fixed-dt relaxing energy residual bounded by small floor, got $fixedDtRes", fixedDtRes.all { it < 1e-6 })
    // Scaling dt with dx at constant CFL recovers O(dt^2) = O(dx^2) energy-balance convergence.
    for (i in 0 until cflRes.size - 1) {
      assertTrue("Expected monotonic energy residual reduction at constant CFL: $cflRes", cflRes[i + 1] < cflRes[i])
    }
    assertTrue(
      "Expected ~O(h^2) energy-balance order at constant CFL, got last order=${orders.last()}",
      orders.last() in 1.8..2.2,
    )
  }

  // --- 2. Spatial solution convergence vs exact analytical Fresnel solution ---

  @Test
  fun spatialConvergence_singleInterfaceAnalyticalFresnel_fixedDtAndConstantCfl() {
    val rho1 = 1.2; val c1 = 340.0
    val rho2 = 3.6; val c2 = 510.0 // Z1=408, Z2=1836 (4.5x impedance, 1.5x speed)
    val left = lossless(rho1, c1, "Left")
    val right = lossless(rho2, c2, "Right")
    val z1 = rho1 * c1
    val z2 = rho2 * c2
    val rCoeff = (z2 - z1) / (z2 + z1)
    val tCoeff = (2.0 * z2) / (z2 + z1)

    val lLeft = 1.8
    val lRight = 1.8
    val x0 = 0.9
    val sigma = 0.12
    val amp = 100.0
    val tEnd = (1.15 / c1) // Peak has crossed x_I = 1.8, cleanly split into reflected & transmitted pulses.
    val tauI = (lLeft - x0) / c1
    val invTwoSigmaSq = 1.0 / (2.0 * sigma * sigma)

    fun exactP(x: Double, t: Double): Double {
      return if (x < lLeft) {
        val incArg = x - x0 - c1 * t
        val refArg = 2.0 * lLeft - x - x0 - c1 * t
        amp * exp(-incArg * incArg * invTwoSigmaSq) + rCoeff * amp * exp(-refArg * refArg * invTwoSigmaSq)
      } else {
        val s = t - tauI - (x - lLeft) / c2
        val arg = c1 * s
        tCoeff * amp * exp(-arg * arg * invTwoSigmaSq)
      }
    }

    fun exactU(x: Double, t: Double): Double {
      return if (x < lLeft) {
        val incArg = x - x0 - c1 * t
        val refArg = 2.0 * lLeft - x - x0 - c1 * t
        (amp / z1) * exp(-incArg * incArg * invTwoSigmaSq) - (rCoeff * amp / z1) * exp(-refArg * refArg * invTwoSigmaSq)
      } else {
        val s = t - tauI - (x - lLeft) / c2
        val arg = c1 * s
        (tCoeff * amp / z2) * exp(-arg * arg * invTwoSigmaSq)
      }
    }

    fun runCase(cellsLeft: Int, cellsRight: Int, fixedDt: Double?, cfl: Double): FieldErrors {
      val params = LayeredRelaxationDuctParameters(
        leftReference = LayeredRelaxationReferenceBuffer(left, lLeft),
        interiorLayers = emptyList(),
        rightReference = LayeredRelaxationReferenceBuffer(right, lRight),
        crossSectionAreaM2 = 0.01,
        leftBufferCellCount = cellsLeft,
        interiorLayerCellCounts = emptyList(),
        rightBufferCellCount = cellsRight,
        boundaryConditions = RelaxationAcousticBoundaryConditions.RADIATING_RADIATING,
      )
      val init = LayeredRelaxationInitialState.rightTravelingGaussianPulse(params, amp, x0, sigma)
      val engine = LayeredRelaxationWaveEngine(params, init)
      val rawDt = fixedDt ?: (cfl * params.minDxMeters / params.maxUnrelaxedSoundSpeedMPerS)
      val steps = ceil(tEnd / rawDt).toInt()
      val dt = tEnd / steps
      repeat(steps) { assertTrue(engine.step(dt)) }
      val t = engine.simulationTime

      var pErrSq = 0.0; var pMax = 0.0; var pRefSq = 0.0
      for (i in 0 until params.cellCount) {
        val x = params.cellCenterPositionAt(i)
        val dxI = params.cellDxAt(i)
        val ex = exactP(x, t)
        val err = abs(engine.pressureAt(i) - ex)
        pErrSq += err * err * dxI
        pRefSq += ex * ex * dxI
        if (err > pMax) pMax = err
      }
      var uErrSq = 0.0; var uMax = 0.0; var uRefSq = 0.0
      for (j in 0 until params.faceCount) {
        val x = params.facePositionAt(j)
        val w = if (j == 0) 0.5 * params.cellDxAt(0)
        else if (j == params.cellCount) 0.5 * params.cellDxAt(params.cellCount - 1)
        else 0.5 * (params.cellDxAt(j - 1) + params.cellDxAt(j))
        val ex = exactU(x, t)
        val err = abs(engine.velocityAt(j) - ex)
        uErrSq += err * err * w
        uRefSq += ex * ex * w
        if (err > uMax) uMax = err
      }
      return FieldErrors(
        pL2 = sqrt(pErrSq / pRefSq),
        pLinf = pMax / amp,
        uL2 = sqrt(uErrSq / uRefSq),
        uLinf = uMax / (amp / z1),
      )
    }

    val factors = listOf(1, 2, 4, 8)
    val baseN = 45 // dx = 0.04, 0.02, 0.01, 0.005 m
    // Fixed tiny dt (CFL = 0.102 on finest mesh dx=0.005, c=510) isolates pure spatial error!
    val tinyDt = 1.0e-6

    val uniformFixedDt = factors.map { runCase(baseN * it, baseN * it, fixedDt = tinyDt, cfl = 0.4) }
    val uniformCfl = factors.map { runCase(baseN * it, baseN * it, fixedDt = null, cfl = 0.4) }
    // Piecewise-uniform grid: dx_R = 1.5 * dx_L (different cell spacing across the interface!).
    val pwFixedDt = factors.map { runCase(baseN * it, (baseN * 2 / 3) * it, fixedDt = tinyDt, cfl = 0.4) }

    fun printTable(title: String, rows: List<FieldErrors>) {
      println("=== $title ===")
      for (i in rows.indices) {
        val r = rows[i]
        val dx = lLeft / (baseN * factors[i])
        val ordP = if (i > 0) " ordL2=%.3f ordLinf=%.3f".format(order(rows[i - 1].pL2, r.pL2), order(rows[i - 1].pLinf, r.pLinf)) else ""
        val ordU = if (i > 0) " ordU=%.3f".format(order(rows[i - 1].uL2, r.uL2)) else ""
        println("  dx=%.4f: pL2=%.4e pLinf=%.4e uL2=%.4e uLinf=%.4e%s%s".format(dx, r.pL2, r.pLinf, r.uL2, r.uLinf, ordP, ordU))
      }
    }

    printTable("7A.2 Analytical Single-Interface (Uniform, fixed dt=1us)", uniformFixedDt)
    printTable("7A.2 Analytical Single-Interface (Uniform, const CFL=0.4)", uniformCfl)
    printTable("7A.2 Analytical Single-Interface (Piecewise-uniform dxR=1.5*dxL, fixed dt=1us)", pwFixedDt)

    for (rows in listOf(uniformFixedDt, uniformCfl, pwFixedDt)) {
      for (i in 0 until rows.size - 1) {
        assertTrue("Expected monotonic L2 pressure error reduction: $rows", rows[i + 1].pL2 < rows[i].pL2)
        assertTrue("Expected monotonic L2 velocity error reduction: $rows", rows[i + 1].uL2 < rows[i].uL2)
      }
      val pOrder = order(rows[rows.size - 2].pL2, rows.last().pL2)
      val uOrder = order(rows[rows.size - 2].uL2, rows.last().uL2)
      assertTrue("Expected ~O(dx^2) global L2 pressure convergence, got $pOrder", pOrder in 1.85..2.15)
      assertTrue("Expected ~O(dx^2) global L2 velocity convergence, got $uOrder", uOrder in 1.85..2.15)
      assertTrue("Expected fine-grid pL2 < 5e-3, got ${rows.last().pL2}", rows.last().pL2 < 5e-3)
    }
  }

  // --- 3. Spatial convergence of relaxing piecewise-uniform 3-layer stack vs fine reference ---

  @Test
  fun spatialConvergence_relaxingPiecewiseUniformStack_vsRefinedReference() {
    val air = lossless(1.2, 340.0, "Air")
    val core = AcousticRelaxationMaterial(
      densityKgPerM3 = 2.4,
      relaxedSoundSpeedMPerS = 380.0,
      mechanisms = listOf(
        AcousticRelaxationMechanism(0.25, 2e-4),
        AcousticRelaxationMechanism(0.15, 7e-4),
      ),
      label = "Core2Mech",
    )
    val exit = lossless(1.8, 400.0, "Exit")

    val lL = 0.8
    val lC = 0.36
    val lR = 0.8
    // Non-equal cell widths across regions (dx_L = 0.04/f, dx_C = 0.036/f, dx_R = 0.032/f at base).
    val nLBase = 20
    val nCBase = 10
    val nRBase = 25
    val tEnd = 0.0032
    val x0 = 0.40
    val sigma = 0.075
    val amp = 120.0

    fun buildParams(factor: Int): LayeredRelaxationDuctParameters = LayeredRelaxationDuctParameters(
      leftReference = LayeredRelaxationReferenceBuffer(air, lL, "Air"),
      interiorLayers = listOf(LayeredRelaxationInteriorLayer(core, lC, "Core2Mech")),
      rightReference = LayeredRelaxationReferenceBuffer(exit, lR, "Exit"),
      crossSectionAreaM2 = 0.01,
      leftBufferCellCount = nLBase * factor,
      interiorLayerCellCounts = listOf(nCBase * factor),
      rightBufferCellCount = nRBase * factor,
      boundaryConditions = RelaxationAcousticBoundaryConditions.RADIATING_RADIATING,
    )

    fun runSim(factor: Int, fixedDt: Double?, cfl: Double): Pair<LayeredRelaxationDuctParameters, LayeredRelaxationSnapshot> {
      val params = buildParams(factor)
      val init = LayeredRelaxationInitialState.rightTravelingGaussianPulse(params, amp, x0, sigma)
      val engine = LayeredRelaxationWaveEngine(params, init)
      val rawDt = fixedDt ?: (cfl * params.minDxMeters / params.maxUnrelaxedSoundSpeedMPerS)
      val steps = ceil(tEnd / rawDt).toInt()
      val dt = tEnd / steps
      repeat(steps) { assertTrue(engine.step(dt)) }
      return params to engine.snapshot()
    }

    val refFactor = 16 // Total cells = 16 * 55 = 880, minDx = 0.002 m
    val refParamsPreview = buildParams(refFactor)
    val refDt = 0.4 * refParamsPreview.minDxMeters / refParamsPreview.maxUnrelaxedSoundSpeedMPerS
    val (refParams, refSnap) = runSim(refFactor, fixedDt = refDt, cfl = 0.4)

    fun errorsVsRef(factor: Int, fixedDt: Double?, cfl: Double): FieldErrors {
      val (p, s) = runSim(factor, fixedDt, cfl)
      val ratio = refFactor / factor

      // Exact finite-volume cell-averaged pressure from the aligned fine reference.
      var pErrSq = 0.0; var pMax = 0.0; var pRefSq = 0.0
      for (i in 0 until p.cellCount) {
        val dxI = p.cellDxAt(i)
        var avg = 0.0
        for (m in 0 until ratio) {
          avg += refSnap.pressureAt(i * ratio + m)
        }
        avg /= ratio
        val err = abs(s.pressureAt(i) - avg)
        pErrSq += err * err * dxI
        pRefSq += avg * avg * dxI
        if (err > pMax) pMax = err
      }

      // Exact co-located velocity face comparison (coarse faces are exact subsets of fine faces).
      var uErrSq = 0.0; var uMax = 0.0; var uRefSq = 0.0
      for (j in 0 until p.faceCount) {
        val w = if (j == 0) 0.5 * p.cellDxAt(0)
        else if (j == p.cellCount) 0.5 * p.cellDxAt(p.cellCount - 1)
        else 0.5 * (p.cellDxAt(j - 1) + p.cellDxAt(j))
        val ex = refSnap.velocityAt(j * ratio)
        val err = abs(s.velocityAt(j) - ex)
        uErrSq += err * err * w
        uRefSq += ex * ex * w
        if (err > uMax) uMax = err
      }
      assertEquals(refParams.totalComputationalLengthMeters, p.totalComputationalLengthMeters, 1e-12)
      return FieldErrors(
        pL2 = sqrt(pErrSq / pRefSq),
        pLinf = pMax / amp,
        uL2 = sqrt(uErrSq / uRefSq),
        uLinf = uMax / (amp / air.relaxedCharacteristicImpedance),
      )
    }

    val factors = listOf(1, 2, 4, 8)
    val fixedRows = factors.map { errorsVsRef(it, fixedDt = refDt, cfl = 0.4) }
    val cflRows = factors.map { errorsVsRef(it, fixedDt = null, cfl = 0.4) }

    println("=== 7A.2 Relaxing Piecewise-Uniform 3-Layer vs Fine Ref (f=16, fixed dt=%.3eus) ===".format(refDt * 1e6))
    for (i in factors.indices) {
      val r = fixedRows[i]
      val ordP = if (i > 0) " ordP=%.3f ordU=%.3f".format(order(fixedRows[i - 1].pL2, r.pL2), order(fixedRows[i - 1].uL2, r.uL2)) else ""
      println("  f=%d (minDx=%.4f): pL2=%.4e pLinf=%.4e uL2=%.4e uLinf=%.4e%s".format(
        factors[i], 0.032 / factors[i], r.pL2, r.pLinf, r.uL2, r.uLinf, ordP,
      ))
    }
    println("=== 7A.2 Relaxing Piecewise-Uniform 3-Layer vs Fine Ref (f=16, const CFL=0.4) ===")
    for (i in factors.indices) {
      val r = cflRows[i]
      val ordP = if (i > 0) " ordP=%.3f ordU=%.3f".format(order(cflRows[i - 1].pL2, r.pL2), order(cflRows[i - 1].uL2, r.uL2)) else ""
      println("  f=%d (minDx=%.4f): pL2=%.4e pLinf=%.4e uL2=%.4e uLinf=%.4e%s".format(
        factors[i], 0.032 / factors[i], r.pL2, r.pLinf, r.uL2, r.uLinf, ordP,
      ))
    }

    for (rows in listOf(fixedRows, cflRows)) {
      for (i in 0 until rows.size - 1) {
        assertTrue("Expected monotonic L2 pressure convergence: $rows", rows[i + 1].pL2 < rows[i].pL2)
        assertTrue("Expected monotonic L2 velocity convergence: $rows", rows[i + 1].uL2 < rows[i].uL2)
      }
      // Compare f=2 -> f=4 (well away from the reference self-convergence factor of f=8 vs f=16).
      val pOrderMid = order(rows[1].pL2, rows[2].pL2)
      val uOrderMid = order(rows[1].uL2, rows[2].uL2)
      assertTrue("Expected ~O(dx^2) mid-refinement L2 pressure order, got $pOrderMid", pOrderMid in 1.7..2.4)
      assertTrue("Expected ~O(dx^2) mid-refinement L2 velocity order, got $uOrderMid", uOrderMid in 1.7..2.4)
      assertTrue("Expected f=8 fine pL2 < 5e-3, got ${rows.last().pL2}", rows.last().pL2 < 5e-3)
    }
  }

  // --- 4. Frequency-domain cross-validation: 2-, 3-, and 4-layer complex r, t, phase, R/T/A, both directions ---

  @Test
  fun frequencyDomainCrossValidation_twoThreeAndFourLayer_bothDirections() {
    val air = lossless(1.2, 340.0, "Air")
    val denseLossless = lossless(3.6, 480.0, "DenseLossless")
    val foam = singleRelax(2.4, 320.0, delta = 0.25, tau = 2e-4, label = "Foam")
    val rubber2Mech = AcousticRelaxationMaterial(
      densityKgPerM3 = 3.6,
      relaxedSoundSpeedMPerS = 380.0,
      mechanisms = listOf(
        AcousticRelaxationMechanism(0.20, 1.5e-4),
        AcousticRelaxationMechanism(0.15, 6e-4),
      ),
      label = "Rubber2Mech",
    )
    val rightExit = lossless(1.8, 340.0, "RightExit")

    data class CaseSpec(
      val name: String,
      val leftMat: AcousticRelaxationMaterial,
      val interiors: List<LayeredRelaxationInteriorLayer>,
      val rightMat: AcousticRelaxationMaterial,
      val frequencyHz: Double,
      val durationSec: Double,
      val targetDxList: List<Double>,
      val maxFinalAmpErr: Double,
      val maxFinalPhaseErrRad: Double,
      val maxFinalEnergyErr: Double,
    )

    val cases = listOf(
      CaseSpec(
        name = "2-layer",
        leftMat = air,
        interiors = emptyList(),
        rightMat = denseLossless,
        frequencyHz = 600.0,
        durationSec = 0.014,
        targetDxList = listOf(0.04, 0.02, 0.01, 0.005),
        maxFinalAmpErr = 2.0e-3,
        maxFinalPhaseErrRad = 5e-3,
        maxFinalEnergyErr = 2.0e-3,
      ),
      CaseSpec(
        name = "3-layer",
        leftMat = air,
        interiors = listOf(LayeredRelaxationInteriorLayer(foam, 0.14, "Foam")),
        rightMat = air,
        frequencyHz = 800.0,
        durationSec = 0.018,
        targetDxList = listOf(0.04, 0.02, 0.01, 0.005),
        maxFinalAmpErr = 3.0e-3,
        maxFinalPhaseErrRad = 8e-3,
        maxFinalEnergyErr = 3.0e-3,
      ),
      CaseSpec(
        name = "4-layer",
        leftMat = air,
        interiors = listOf(
          LayeredRelaxationInteriorLayer(foam, 0.14, "Foam"),
          LayeredRelaxationInteriorLayer(rubber2Mech, 0.19, "Rubber2Mech"),
        ),
        rightMat = rightExit,
        frequencyHz = 700.0,
        durationSec = 0.022,
        targetDxList = listOf(0.04, 0.02, 0.01, 0.005),
        maxFinalAmpErr = 4.0e-3,
        maxFinalPhaseErrRad = 1.2e-2,
        maxFinalEnergyErr = 4.0e-3,
      ),
    )

    // With srcCenter = 0.55 m, bufLen = 1.6 m, sigma = 0.14 m, probe = 1.52 m:
    // probe distance from center = 0.97 m = 6.93σ -> initial tail exp(-6.93^2/2) = 3.7e-11.
    val bufLen = 1.6
    val sigma = 0.14

    for (spec in cases) {
      val fineTByDir = mutableMapOf<AcousticIncidenceDirection, Double>()
      for (dir in listOf(AcousticIncidenceDirection.FROM_LEFT, AcousticIncidenceDirection.FROM_RIGHT)) {
        println("=== 7A.2 FD Cross-Val: ${spec.name} $dir (${spec.frequencyHz} Hz, T=${spec.durationSec * 1e3} ms) ===")
        val rErrs = ArrayList<Double>()
        val tErrs = ArrayList<Double>()
        val rPhErrs = ArrayList<Double>()
        val tPhErrs = ArrayList<Double>()
        val rEErrs = ArrayList<Double>()
        val tEErrs = ArrayList<Double>()
        val aEErrs = ArrayList<Double>()
        var lastTe = 0.0

        for ((idx, dxTarget) in spec.targetDxList.withIndex()) {
          val params = LayeredRelaxationDuctParameters.fromTargetGridSpacing(
            leftReference = LayeredRelaxationReferenceBuffer(spec.leftMat, bufLen),
            interiorLayers = spec.interiors,
            rightReference = LayeredRelaxationReferenceBuffer(spec.rightMat, bufLen),
            crossSectionAreaM2 = 0.01,
            targetDxMeters = dxTarget,
            minCellsPerRegion = 4,
            boundaryConditions = RelaxationAcousticBoundaryConditions.RADIATING_RADIATING,
          )
          val fd = DispersiveLayeredAcousticAnalysis.evaluate(
            params.toDispersiveLayeredConfiguration(spec.name),
            spec.frequencyHz,
            dir,
          )
          val td = measureComplexScattering(
            params = params,
            frequencyHz = spec.frequencyHz,
            incidenceDirection = dir,
            sigmaMeters = sigma,
            totalDurationSeconds = spec.durationSec,
            cflScale = 0.4,
            probeOffsetMeters = 0.08,
          )

          val rErr = (td.r - fd.reflectionCoefficient).magnitude
          val tErr = (td.t - fd.transmissionCoefficient).magnitude
          val rPhErr = abs(wrapAngleRad(td.r.phaseRad - fd.reflectionPhaseRad))
          val tPhErr = abs(wrapAngleRad(td.t.phaseRad - fd.transmissionPhaseRad))
          val rEErr = abs(td.rEnergy - fd.energyReflection)
          val tEErr = abs(td.tEnergy - fd.energyTransmission)
          val aEErr = abs(td.aEnergy - fd.energyAbsorption)

          rErrs.add(rErr); tErrs.add(tErr)
          rPhErrs.add(rPhErr); tPhErrs.add(tPhErr)
          rEErrs.add(rEErr); tEErrs.add(tEErr); aEErrs.add(aEErr)
          lastTe = td.tEnergy

          val ordStr = if (idx > 0) {
            " ordR=%.2f ordT=%.2f".format(order(rErrs[idx - 1], rErr), order(tErrs[idx - 1], tErr))
          } else ""
          println(
            "  dx=%.3f (N=%d): |dr|=%.3e |dt|=%.3e dPhR=%.3e dPhT=%.3e |dRE|=%.3e |dTE|=%.3e |dAE|=%.3e eRes=%.2e stored=%.2e%s".format(
              dxTarget, params.cellCount, rErr, tErr, rPhErr, tPhErr, rEErr, tEErr, aEErr,
              td.engineEnergyResidual, td.residualStoredRatio, ordStr,
            ),
          )
        }

        fineTByDir[dir] = lastTe
        // Verify clear refinement trend from coarsest to finest mesh.
        assertTrue("${spec.name} $dir |dr| did not improve strongly: $rErrs", rErrs.last() < rErrs.first() * 0.1)
        assertTrue("${spec.name} $dir |dt| did not improve strongly: $tErrs", tErrs.last() < tErrs.first() * 0.1)
        // Verify tight final cross-model tolerances (amplitude, phase, energy).
        assertTrue("${spec.name} $dir fine |dr|=${rErrs.last()} > ${spec.maxFinalAmpErr}", rErrs.last() < spec.maxFinalAmpErr)
        assertTrue("${spec.name} $dir fine |dt|=${tErrs.last()} > ${spec.maxFinalAmpErr}", tErrs.last() < spec.maxFinalAmpErr)
        assertTrue("${spec.name} $dir fine dPhR=${rPhErrs.last()} > ${spec.maxFinalPhaseErrRad}", rPhErrs.last() < spec.maxFinalPhaseErrRad)
        assertTrue("${spec.name} $dir fine dPhT=${tPhErrs.last()} > ${spec.maxFinalPhaseErrRad}", tPhErrs.last() < spec.maxFinalPhaseErrRad)
        assertTrue("${spec.name} $dir fine |dRE|=${rEErrs.last()} > ${spec.maxFinalEnergyErr}", rEErrs.last() < spec.maxFinalEnergyErr)
        assertTrue("${spec.name} $dir fine |dTE|=${tEErrs.last()} > ${spec.maxFinalEnergyErr}", tEErrs.last() < spec.maxFinalEnergyErr)
        assertTrue("${spec.name} $dir fine |dAE|=${aEErrs.last()} > ${spec.maxFinalEnergyErr}", aEErrs.last() < spec.maxFinalEnergyErr)

        // Verify observed convergence order on the refined steps (dx=0.02->0.01->0.005).
        val ordRLast = order(rErrs[rErrs.size - 2], rErrs.last())
        val ordTLast = order(tErrs[tErrs.size - 2], tErrs.last())
        assertTrue("${spec.name} $dir expected >=1.5 order for |dr|, got $ordRLast", ordRLast >= 1.5)
        assertTrue("${spec.name} $dir expected >=1.5 order for |dt|, got $ordTLast", ordTLast >= 1.5)
      }

      // Bidirectional reciprocity check: T_E(FROM_LEFT) == T_E(FROM_RIGHT) within O(dx^2) error scale.
      val tL = checkNotNull(fineTByDir[AcousticIncidenceDirection.FROM_LEFT])
      val tR = checkNotNull(fineTByDir[AcousticIncidenceDirection.FROM_RIGHT])
      val recipErr = abs(tL - tR)
      println("  ${spec.name} reciprocity |T_E,LR - T_E,RL| = $recipErr")
      assertTrue("${spec.name} reciprocity error too large: $recipErr", recipErr < 1e-3)
    }
  }

  // --- 5. Dispersive 2-layer interface (relaxing right half-space) vs Stage 6X before echo ---

  @Test
  fun frequencyDomainCrossValidation_twoLayerDispersiveInterface_beforeEcho() {
    val air = lossless(1.2, 340.0, "Air")
    val relaxHalfSpace = singleRelax(2.4, 340.0, delta = 0.25, tau = 2e-4, label = "RelaxHalf")
    val freqHz = 800.0
    val fdConfig = DispersiveLayeredAcousticConfiguration(
      listOf(
        DispersiveAcousticLayer(air, 1.0, "Air"),
        DispersiveAcousticLayer(relaxHalfSpace, 1.0, "RelaxHalf"),
      ),
      label = "Dispersive2Layer",
    )
    val fd = DispersiveLayeredAcousticAnalysis.evaluate(fdConfig, freqHz, AcousticIncidenceDirection.FROM_LEFT)

    // Choose right buffer long enough that the transmitted pulse never returns to the interface
    // within T = 0.010 s (srcCenter = 0.55 m, iface = 1.6 m, right wall = 4.2 m).
    val bufL = 1.6
    val bufR = 2.6
    val sigma = 0.14
    val duration = 0.010
    val omega = 2.0 * PI * freqHz
    val kL = omega / air.relaxedSoundSpeedMPerS
    val zL = air.relaxedCharacteristicImpedance
    val refR = AcousticRelaxationAnalysis.evaluate(relaxHalfSpace, freqHz)

    val rErrs = ArrayList<Double>()
    val tErrs = ArrayList<Double>()
    val rPhErrs = ArrayList<Double>()
    val tPhErrs = ArrayList<Double>()

    println("=== 7A.2 FD Cross-Val: 2-layer dispersive interface (800 Hz, echo-free T=8 ms) ===")
    for ((idx, dxTarget) in listOf(0.04, 0.02, 0.01, 0.005).withIndex()) {
      val params = LayeredRelaxationDuctParameters.fromTargetGridSpacing(
        leftReference = LayeredRelaxationReferenceBuffer(air, bufL),
        interiorLayers = emptyList(),
        rightReference = LayeredRelaxationReferenceBuffer(relaxHalfSpace, bufR),
        crossSectionAreaM2 = 0.01,
        targetDxMeters = dxTarget,
        boundaryConditions = RelaxationAcousticBoundaryConditions.RADIATING_RADIATING,
      )
      val leftReg = params.regions[0]
      val rightReg = params.regions[1]
      val xIface = leftReg.endMeters
      val faceL = leftReg.endCellExclusive - max(2, (0.08 / leftReg.dxMeters).toInt())
      val cellR = rightReg.startCellIndex + max(2, (0.12 / rightReg.dxMeters).toInt())
      val deltaL = xIface - params.facePositionAt(faceL)
      val deltaR = params.cellCenterPositionAt(cellR) - xIface

      val init = toneBurst(params, 100.0, 0.55, sigma, freqHz, AcousticPropagationDirection.RIGHT, 0)
      val engine = LayeredRelaxationWaveEngine(params, init)
      val rawDt = 0.4 * params.minDxMeters / params.maxUnrelaxedSoundSpeedMPerS
      val steps = ceil(duration / rawDt).toInt()
      val dt = duration / steps

      var pLRe = 0.0; var pLIm = 0.0; var uLRe = 0.0; var uLIm = 0.0
      var pRRe = 0.0; var pRIm = 0.0
      fun accum(stepIdx: Int) {
        val w = if (stepIdx == 0 || stepIdx == steps) 0.5 else 1.0
        val t = engine.simulationTime
        val c = cos(omega * t) * w
        val s = -sin(omega * t) * w
        val pL = 0.5 * (engine.pressureAt(faceL - 1) + engine.pressureAt(faceL))
        val uL = engine.velocityAt(faceL)
        val pR = engine.pressureAt(cellR)
        pLRe += pL * c; pLIm += pL * s
        uLRe += uL * c; uLIm += uL * s
        pRRe += pR * c; pRIm += pR * s
      }
      accum(0)
      for (s in 1..steps) {
        assertTrue(engine.step(dt))
        accum(s)
      }

      val pL = ComplexNumber(pLRe, pLIm)
      val uL = ComplexNumber(uLRe, uLIm)
      val pR = ComplexNumber(pRRe, pRIm)
      val pInc = ((pL + uL * zL) * 0.5) * ComplexNumber(cos(kL * deltaL), -sin(kL * deltaL))
      val pRef = ((pL - uL * zL) * 0.5) * ComplexNumber(cos(kL * deltaL), sin(kL * deltaL))
      // Propagate back across complex k* = beta - j*alpha: e^{+j k* deltaR} = e^{+alpha deltaR} e^{+j beta deltaR}.
      val betaR = refR.wavenumber.real * deltaR
      val attFactor = exp(refR.attenuationNpPerM * deltaR)
      val pTrans = pR * ComplexNumber(attFactor * cos(betaR), attFactor * sin(betaR))
      val rTd = pRef / pInc
      val tTd = pTrans / pInc

      val rErr = (rTd - fd.reflectionCoefficient).magnitude
      val tErr = (tTd - fd.transmissionCoefficient).magnitude
      val rPhErr = abs(wrapAngleRad(rTd.phaseRad - fd.reflectionPhaseRad))
      val tPhErr = abs(wrapAngleRad(tTd.phaseRad - fd.transmissionPhaseRad))
      rErrs.add(rErr); tErrs.add(tErr); rPhErrs.add(rPhErr); tPhErrs.add(tPhErr)
      val ordStr = if (idx > 0) " ordR=%.2f ordT=%.2f".format(order(rErrs[idx - 1], rErr), order(tErrs[idx - 1], tErr)) else ""
      println("  dx=%.3f (N=%d): |dr|=%.3e |dt|=%.3e dPhR=%.3e dPhT=%.3e%s".format(dxTarget, params.cellCount, rErr, tErr, rPhErr, tPhErr, ordStr))
    }

    assertTrue("Expected |dr| refinement improvement: $rErrs", rErrs.last() < rErrs.first() * 0.1)
    assertTrue("Expected |dt| refinement improvement: $tErrs", tErrs.last() < tErrs.first() * 0.1)
    assertTrue("Expected fine |dr| < 3e-3, got ${rErrs.last()}", rErrs.last() < 3e-3)
    assertTrue("Expected fine |dt| < 3e-3, got ${tErrs.last()}", tErrs.last() < 3e-3)
    assertTrue("Expected fine dPhR < 1e-2 rad, got ${rPhErrs.last()}", rPhErrs.last() < 1e-2)
    assertTrue("Expected fine dPhT < 1e-2 rad, got ${tPhErrs.last()}", tPhErrs.last() < 1e-2)
    assertTrue("Expected >=1.5 order for |dr|, got ${order(rErrs[2], rErrs[3])}", order(rErrs[2], rErrs[3]) >= 1.5)
    assertTrue("Expected >=1.5 order for |dt|, got ${order(tErrs[2], tErrs[3])}", order(tErrs[2], tErrs[3]) >= 1.5)
  }
}
