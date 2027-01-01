package com.example.physics.electromagnetism

import com.example.physics.circuits.CircuitAnalysisEngine
import com.example.physics.circuits.CircuitResult
import com.example.physics.foundations.PhysicalConstants
import com.example.physics.math.Vec3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure Kotlin/JVM facade for Branch EM groups `EM-C` (`EM29–EM39`: currents & potentials)
 * and `EM-D` (`EM40–EM52`: electromagnetic induction, inductance, energy, braking, generators).
 *
 * Reuses [MagnetostaticsAndInductionEngine] and [CircuitAnalysisEngine.rlStepResponse].
 */
object CurrentFieldsAndInductionFacade {
  private const val MU0 = PhysicalConstants.VACUUM_PERMEABILITY_MU0

  // ---------------------------------------------------------------------------
  // EM-C: Biot–Savart, Ampère, wires, loops, solenoid, toroid, potentials
  // ---------------------------------------------------------------------------

  data class BiotSavartWireResult(
    val bFiniteVecT: Vec3,
    val bFiniteMt: Double,
    val bInfiniteMt: Double,
    val ratioToInfinite: Double,
    val rSweepCm: DoubleArray,
    val bFiniteCurveMt: DoubleArray,
    val bInfiniteCurveMt: DoubleArray,
  )

  /** `EM29`, `EM31`: Finite straight wire via [MagnetostaticsAndInductionEngine.biotSavartSegment] vs infinite wire. */
  fun evaluateStraightWire(currentA: Double, lengthM: Double, radialCm: Double, muR: Double = 1.0): EmResult<BiotSavartWireResult> {
    if (!currentA.isFinite() || !lengthM.isFinite() || lengthM <= 0.0 || !radialCm.isFinite() || radialCm <= 0.0 || !muR.isFinite() || muR <= 0.0) {
      return EmResult.Err(EmFailure.InvalidInput("Require positive length, radius, muR and finite current"))
    }
    val seg = CurrentSegment3D(Vec3(0.0, 0.0, -0.5 * lengthM), Vec3(0.0, 0.0, 0.5 * lengthM), currentA)
    val rM = radialCm * 1e-2
    val bFin = when (val res = MagnetostaticsAndInductionEngine.biotSavartSegment(seg, Vec3(rM, 0.0, 0.0), muR)) {
      is EmResult.Ok -> res.value
      is EmResult.Err -> return res
    }
    val bInf = when (val res = MagnetostaticsAndInductionEngine.infiniteWireB(currentA, rM, muR)) {
      is EmResult.Ok -> res.value
      is EmResult.Err -> return res
    }
    val n = 48
    val rs = DoubleArray(n) { 0.5 + it * 0.4 }
    val bfCurve = DoubleArray(n) { idx ->
      val rr = rs[idx] * 1e-2
      ((MagnetostaticsAndInductionEngine.biotSavartSegment(seg, Vec3(rr, 0.0, 0.0), muR) as? EmResult.Ok)?.value?.magnitude() ?: 0.0) * 1e3
    }
    val biCurve = DoubleArray(n) { idx ->
      val rr = rs[idx] * 1e-2
      ((MagnetostaticsAndInductionEngine.infiniteWireB(currentA, rr, muR) as? EmResult.Ok)?.value ?: 0.0) * 1e3
    }
    val bFinMag = bFin.magnitude()
    val ratio = if (abs(bInf) > 1e-18) bFinMag / abs(bInf) else 0.0
    return EmResult.Ok(BiotSavartWireResult(bFin, bFinMag * 1e3, abs(bInf) * 1e3, ratio, rs, bfCurve, biCurve))
  }

  data class AmpereCylindricalResult(
    val bAtProbeMt: Double,
    val enclosedCurrentA: Double,
    val circulationTm: Double,
    val rSweepCm: DoubleArray,
    val bCurveMt: DoubleArray,
    val isInsideWire: Boolean,
  )

  /** `EM30`: Ampère's circuital law inside & outside a uniform cylindrical conductor. */
  fun evaluateAmpereCylinder(currentA: Double, wireRadiusCm: Double, probeRadiusCm: Double, muR: Double = 1.0): EmResult<AmpereCylindricalResult> {
    if (!currentA.isFinite() || !wireRadiusCm.isFinite() || wireRadiusCm <= 0.0 || !probeRadiusCm.isFinite() || probeRadiusCm < 0.0 || !muR.isFinite() || muR <= 0.0) {
      return EmResult.Err(EmFailure.InvalidInput("Require positive wire radius, muR and non-negative probe radius"))
    }
    val aM = wireRadiusCm * 1e-2
    val rM = probeRadiusCm * 1e-2
    val bVal = when (val res = MagnetostaticsAndInductionEngine.cylindricalWireB(currentA, aM, rM, muR)) {
      is EmResult.Ok -> res.value
      is EmResult.Err -> return res
    }
    val iEnc = if (rM < aM) currentA * (rM / aM) * (rM / aM) else currentA
    val circulation = bVal * 2.0 * PI * rM
    val maxR = maxOf(wireRadiusCm * 4.0, probeRadiusCm * 1.4, 2.0)
    val n = 60
    val rs = DoubleArray(n) { it * maxR / (n - 1) }
    val bs = DoubleArray(n) { idx ->
      ((MagnetostaticsAndInductionEngine.cylindricalWireB(currentA, aM, rs[idx] * 1e-2, muR) as? EmResult.Ok)?.value ?: 0.0) * 1e3
    }
    return EmResult.Ok(AmpereCylindricalResult(bVal * 1e3, iEnc, circulation, rs, bs, rM < aM))
  }

  data class LoopFieldResult(
    val bCenterMt: Double,
    val bOnAxisMt: Double,
    val zSweepCm: DoubleArray,
    val bCurveMt: DoubleArray,
  )

  /** `EM32`, `EM33`: Circular loop center & on-axis field via [MagnetostaticsAndInductionEngine.circularLoopOnAxisB]. */
  fun evaluateCircularLoop(currentA: Double, loopRadiusCm: Double, zCm: Double, turns: Int, muR: Double = 1.0): EmResult<LoopFieldResult> {
    if (!currentA.isFinite() || !loopRadiusCm.isFinite() || loopRadiusCm <= 0.0 || !zCm.isFinite() || turns <= 0 || !muR.isFinite() || muR <= 0.0) {
      return EmResult.Err(EmFailure.InvalidInput("Invalid circular loop inputs"))
    }
    val rM = loopRadiusCm * 1e-2
    val b0 = when (val res = MagnetostaticsAndInductionEngine.circularLoopOnAxisB(currentA, rM, 0.0, turns, muR)) {
      is EmResult.Ok -> res.value
      is EmResult.Err -> return res
    }
    val bz = when (val res = MagnetostaticsAndInductionEngine.circularLoopOnAxisB(currentA, rM, zCm * 1e-2, turns, muR)) {
      is EmResult.Ok -> res.value
      is EmResult.Err -> return res
    }
    val span = maxOf(loopRadiusCm * 3.0, abs(zCm) * 1.4, 5.0)
    val n = 61
    val zs = DoubleArray(n) { -span + it * (2.0 * span / (n - 1)) }
    val bs = DoubleArray(n) { idx ->
      ((MagnetostaticsAndInductionEngine.circularLoopOnAxisB(currentA, rM, zs[idx] * 1e-2, turns, muR) as? EmResult.Ok)?.value ?: 0.0) * 1e3
    }
    return EmResult.Ok(LoopFieldResult(b0 * 1e3, bz * 1e3, zs, bs))
  }

  data class SolenoidResult(
    val bIdealMt: Double,
    val bFiniteCenterMt: Double,
    val bFiniteAtZMt: Double,
    val zSweepCm: DoubleArray,
    val bCurveMt: DoubleArray,
  )

  /** `EM34`: Finite vs ideal infinite solenoid via [MagnetostaticsAndInductionEngine.solenoidOnAxisB]. */
  fun evaluateSolenoid(turns: Int, currentA: Double, lengthCm: Double, radiusCm: Double, zCm: Double, muR: Double = 1.0): EmResult<SolenoidResult> {
    if (turns <= 0 || !currentA.isFinite() || lengthCm <= 0.0 || radiusCm <= 0.0 || !zCm.isFinite() || muR <= 0.0) {
      return EmResult.Err(EmFailure.InvalidInput("Invalid solenoid inputs"))
    }
    val lM = lengthCm * 1e-2
    val rM = radiusCm * 1e-2
    val nPerM = turns / lM
    val bIdeal = when (val res = MagnetostaticsAndInductionEngine.solenoidOnAxisB(nPerM, currentA, muR)) {
      is EmResult.Ok -> res.value
      is EmResult.Err -> return res
    }
    val bCtr = when (val res = MagnetostaticsAndInductionEngine.solenoidOnAxisB(nPerM, currentA, muR, lM, rM, 0.0)) {
      is EmResult.Ok -> res.value
      is EmResult.Err -> return res
    }
    val bZ = when (val res = MagnetostaticsAndInductionEngine.solenoidOnAxisB(nPerM, currentA, muR, lM, rM, zCm * 1e-2)) {
      is EmResult.Ok -> res.value
      is EmResult.Err -> return res
    }
    val span = maxOf(lengthCm * 0.9, abs(zCm) * 1.2)
    val n = 61
    val zs = DoubleArray(n) { -span + it * (2.0 * span / (n - 1)) }
    val bs = DoubleArray(n) { idx ->
      ((MagnetostaticsAndInductionEngine.solenoidOnAxisB(nPerM, currentA, muR, lM, rM, zs[idx] * 1e-2) as? EmResult.Ok)?.value ?: 0.0) * 1e3
    }
    return EmResult.Ok(SolenoidResult(bIdeal * 1e3, bCtr * 1e3, bZ * 1e3, zs, bs))
  }

  data class ToroidResult(
    val bInnerMt: Double,
    val bMeanMt: Double,
    val bOuterMt: Double,
    val rSweepCm: DoubleArray,
    val bCurveMt: DoubleArray,
  )

  /** `EM35`: Ideal toroid interior field `B(r) = μ₀ μ_r N I / (2π r)` via [MagnetostaticsAndInductionEngine.toroidInteriorB]. */
  fun evaluateToroid(turns: Int, currentA: Double, innerCm: Double, outerCm: Double, muR: Double = 1.0): EmResult<ToroidResult> {
    if (turns <= 0 || !currentA.isFinite() || innerCm <= 0.0 || outerCm <= innerCm || muR <= 0.0) {
      return EmResult.Err(EmFailure.InvalidInput("Require 0 < innerCm < outerCm, turns > 0, muR > 0"))
    }
    val bIn = (MagnetostaticsAndInductionEngine.toroidInteriorB(turns, currentA, innerCm * 1e-2, muR) as EmResult.Ok).value
    val bMean = (MagnetostaticsAndInductionEngine.toroidInteriorB(turns, currentA, 0.5 * (innerCm + outerCm) * 1e-2, muR) as EmResult.Ok).value
    val bOut = (MagnetostaticsAndInductionEngine.toroidInteriorB(turns, currentA, outerCm * 1e-2, muR) as EmResult.Ok).value
    val n = 48
    val rs = DoubleArray(n) { innerCm + it * (outerCm - innerCm) / (n - 1) }
    val bs = DoubleArray(n) { idx ->
      ((MagnetostaticsAndInductionEngine.toroidInteriorB(turns, currentA, rs[idx] * 1e-2, muR) as? EmResult.Ok)?.value ?: 0.0) * 1e3
    }
    return EmResult.Ok(ToroidResult(bIn * 1e3, bMean * 1e3, bOut * 1e3, rs, bs))
  }

  data class SuperpositionResult(
    val bWire1Mt: Double,
    val bWire2Mt: Double,
    val bNetMt: Double,
    val xSweepCm: DoubleArray,
    val bNetCurveMt: DoubleArray,
    val bSquareLoopCenterMt: Double,
    val bSquareLoopAtProbeMt: Double,
    val squareLoopCurveMt: DoubleArray,
  )

  data class SquareLoopResult(
    val bCenterMt: Double,
    val bAtZMt: Double,
    val bAnalyticalAtZMt: Double,
    val sideCm: Double,
    val probeZCm: Double,
    val zSweepCm: DoubleArray,
    val bCurveMt: DoubleArray,
  )

  /** `EM36`: Square current loop of side [sideCm] evaluated along axis `(0, 0, z)` via Biot–Savart polyline. */
  fun evaluateSquareLoop(
    currentA: Double,
    sideCm: Double,
    probeZCm: Double,
    muR: Double = 1.0,
  ): EmResult<SquareLoopResult> {
    if (!currentA.isFinite() || !sideCm.isFinite() || sideCm <= 0.5 ||
      !probeZCm.isFinite() || !muR.isFinite() || muR <= 0.0
    ) {
      return EmResult.Err(EmFailure.InvalidInput("Require sideCm > 0.5, muR > 0, and finite I, z"))
    }
    val sideM = sideCm * 1e-2
    val half = 0.5 * sideM
    val sqLoop = listOf(
      CurrentSegment3D(Vec3(-half, -half, 0.0), Vec3(half, -half, 0.0), currentA),
      CurrentSegment3D(Vec3(half, -half, 0.0), Vec3(half, half, 0.0), currentA),
      CurrentSegment3D(Vec3(half, half, 0.0), Vec3(-half, half, 0.0), currentA),
      CurrentSegment3D(Vec3(-half, half, 0.0), Vec3(-half, -half, 0.0), currentA),
    )
    val b0 = when (val r = MagnetostaticsAndInductionEngine.biotSavartPolyline(sqLoop, Vec3.ZERO, muR)) {
      is EmResult.Ok -> r.value.z * 1e3
      is EmResult.Err -> return r
    }
    val zM = probeZCm * 1e-2
    val bz = when (val r = MagnetostaticsAndInductionEngine.biotSavartPolyline(sqLoop, Vec3(0.0, 0.0, zM), muR)) {
      is EmResult.Ok -> r.value.z * 1e3
      is EmResult.Err -> return r
    }
    val bAnalytic = (MU0 * muR * currentA * sideM * sideM) /
      (2.0 * PI * (half * half + zM * zM) * sqrt(0.5 * sideM * sideM + zM * zM)) * 1e3
    val span = maxOf(sideCm * 1.6, abs(probeZCm) * 1.3, 10.0)
    val n = 61
    val zs = DoubleArray(n) { -span + it * (2.0 * span / (n - 1)) }
    val curve = DoubleArray(n) { idx ->
      val zm = zs[idx] * 1e-2
      ((MagnetostaticsAndInductionEngine.biotSavartPolyline(sqLoop, Vec3(0.0, 0.0, zm), muR) as? EmResult.Ok)?.value?.z ?: 0.0) * 1e3
    }
    return EmResult.Ok(SquareLoopResult(b0, bz, bAnalytic, sideCm, probeZCm, zs, curve))
  }

  /** `EM36`, `EM37`: Current distributions (square loop via polyline Biot–Savart) & two-wire superposition. */
  fun evaluateSuperposition(i1A: Double, i2A: Double, sepCm: Double, probeXCm: Double, muR: Double = 1.0): EmResult<SuperpositionResult> {
    if (!i1A.isFinite() || !i2A.isFinite() || !sepCm.isFinite() || sepCm <= 0.5 || !probeXCm.isFinite() || !muR.isFinite() || muR <= 0.0) {
      return EmResult.Err(EmFailure.InvalidInput("Invalid superposition inputs"))
    }
    val halfD = 0.5 * sepCm * 1e-2
    val zHalf = 5.0 // long straight segments approximating infinite parallel wires
    val seg1 = CurrentSegment3D(Vec3(-halfD, -zHalf, 0.0), Vec3(-halfD, zHalf, 0.0), i1A)
    val seg2 = CurrentSegment3D(Vec3(halfD, -zHalf, 0.0), Vec3(halfD, zHalf, 0.0), i2A)
    val probeX = (probeXCm * 1e-2).let { if (abs(abs(it) - halfD) < 2e-3) it + 3e-3 else it }
    val b1 = (MagnetostaticsAndInductionEngine.biotSavartSegment(seg1, Vec3(probeX, 0.0, 0.0), muR) as? EmResult.Ok)?.value ?: Vec3.ZERO
    val b2 = (MagnetostaticsAndInductionEngine.biotSavartSegment(seg2, Vec3(probeX, 0.0, 0.0), muR) as? EmResult.Ok)?.value ?: Vec3.ZERO
    val bNet = b1 + b2

    val a = halfD
    val sqLoop = listOf(
      CurrentSegment3D(Vec3(-a, -a, 0.0), Vec3(a, -a, 0.0), i1A),
      CurrentSegment3D(Vec3(a, -a, 0.0), Vec3(a, a, 0.0), i1A),
      CurrentSegment3D(Vec3(a, a, 0.0), Vec3(-a, a, 0.0), i1A),
      CurrentSegment3D(Vec3(-a, a, 0.0), Vec3(-a, -a, 0.0), i1A),
    )
    val bSq = (MagnetostaticsAndInductionEngine.biotSavartPolyline(sqLoop, Vec3.ZERO, muR) as? EmResult.Ok)?.value?.magnitude() ?: 0.0
    val bSqProbe = (MagnetostaticsAndInductionEngine.biotSavartPolyline(sqLoop, Vec3(0.0, 0.0, probeXCm * 1e-2), muR) as? EmResult.Ok)?.value?.z ?: 0.0

    val span = maxOf(sepCm * 1.1, abs(probeXCm) * 1.2)
    val n = 60
    val xs = DoubleArray(n) { -span + it * (2.0 * span / (n - 1)) }
    val bs = DoubleArray(n) { idx ->
      val xm = xs[idx] * 1e-2
      if (abs(abs(xm) - halfD) < 2.5e-3) 0.0
      else {
        val tot = ((MagnetostaticsAndInductionEngine.biotSavartPolyline(listOf(seg1, seg2), Vec3(xm, 0.0, 0.0), muR) as? EmResult.Ok)?.value?.z ?: 0.0) * 1e3
        tot.coerceIn(-2.0, 2.0)
      }
    }
    val sqCurve = DoubleArray(n) { idx ->
      val zm = xs[idx] * 1e-2
      ((MagnetostaticsAndInductionEngine.biotSavartPolyline(sqLoop, Vec3(0.0, 0.0, zm), muR) as? EmResult.Ok)?.value?.z ?: 0.0) * 1e3
    }
    return EmResult.Ok(SuperpositionResult(b1.z * 1e3, b2.z * 1e3, bNet.z * 1e3, xs, bs, bSq * 1e3, bSqProbe * 1e3, sqCurve))
  }

  data class PotentialsResult(
    val vectorPotentialAzUtM: Double,
    val dipoleAMagUtM: Double,
    val scalarPotentialA: Double,
    val solidAngleSr: Double,
    val rRefM: Double,
    val rSweepCm: DoubleArray,
    val aWireCurve: DoubleArray,
    val scalarCurve: DoubleArray,
    val zSweepCm: DoubleArray,
    val scalarZCurve: DoubleArray,
  )

  /** `EM38`, `EM39`: Magnetic vector potential (`A_z` wire + dipole `A`) and scalar potential `Φ_m = I Ω / (4π)` on loop axis. */
  fun evaluateMagneticPotentials(
    currentA: Double,
    radiusCm: Double,
    zCm: Double,
    momentAM2: Double,
    muR: Double = 1.0,
    rRefM: Double = 1.0,
  ): EmResult<PotentialsResult> {
    if (!currentA.isFinite() || !radiusCm.isFinite() || radiusCm <= 0.0 || !zCm.isFinite() ||
      !momentAM2.isFinite() || !muR.isFinite() || muR <= 0.0 || !rRefM.isFinite() || rRefM <= 0.0
    ) {
      return EmResult.Err(EmFailure.InvalidInput("Invalid magnetic potential inputs"))
    }
    val mu = MU0 * muR
    val rM = radiusCm * 1e-2
    val aWire = (mu * currentA / (2.0 * PI)) * ln(rRefM / rM)
    val dipoleA = when (val res = MagnetostaticsAndInductionEngine.dipoleVectorPotential(Vec3(0.0, 0.0, momentAM2), Vec3(rM, 0.0, 0.0), muR)) {
      is EmResult.Ok -> res.value.magnitude()
      is EmResult.Err -> return res
    }
    val zM = zCm * 1e-2
    val sign = if (zM >= 0.0) 1.0 else -1.0
    val solidAngle = 2.0 * PI * (1.0 - abs(zM) / hypot(rM, zM)) * sign
    val phiM = currentA * solidAngle / (4.0 * PI)

    val n = 50
    val rs = DoubleArray(n) { 0.5 + it * 0.4 }
    val aCurve = DoubleArray(n) { idx ->
      (mu * currentA / (2.0 * PI)) * ln(rRefM / (rs[idx] * 1e-2)) * 1e6
    }
    val sCurve = DoubleArray(n) { idx ->
      val zz = rs[idx] * 1e-2
      currentA * 0.5 * (1.0 - zz / hypot(rM, zz))
    }
    val zSpan = maxOf(radiusCm * 3.0, abs(zCm) * 1.25, 15.0)
    val m = 61
    val zs = DoubleArray(m) { -zSpan + it * (2.0 * zSpan / (m - 1)) }
    val szCurve = DoubleArray(m) { idx ->
      val zz = zs[idx] * 1e-2
      val sgn = if (zz >= 0.0) 1.0 else -1.0
      val om = 2.0 * PI * (1.0 - abs(zz) / hypot(rM, zz)) * sgn
      currentA * om / (4.0 * PI)
    }
    return EmResult.Ok(PotentialsResult(aWire * 1e6, dipoleA * 1e6, phiM, solidAngle, rRefM, rs, aCurve, sCurve, zs, szCurve))
  }

  // ---------------------------------------------------------------------------
  // EM-D: Faraday/Lenz, motional EMF, induced E, eddy, L, M, energy, RL, brake, gen
  // ---------------------------------------------------------------------------

  data class FaradayResult(
    val fluxMwb: Double,
    val dFluxDtWbPerS: Double,
    val inducedEmfV: Double,
    val opposesChange: Boolean,
    val tSweepS: DoubleArray,
    val emfCurveV: DoubleArray,
  )

  /** `EM40`, `EM41`, `EM42`: Electromagnetic induction, Faraday's law, and Lenz's opposing sign. */
  fun evaluateFaradayLenz(turns: Int, bMt: Double, areaCm2: Double, freqHz: Double, timeS: Double): EmResult<FaradayResult> {
    if (turns <= 0 || !bMt.isFinite() || areaCm2 <= 0.0 || freqHz <= 0.0 || !timeS.isFinite()) {
      return EmResult.Err(EmFailure.InvalidInput("Invalid Faraday-Lenz inputs"))
    }
    val bT = bMt * 1e-3
    val aM2 = areaCm2 * 1e-4
    val omega = 2.0 * PI * freqHz
    val flux = bT * aM2 * cos(omega * timeS)
    val dFluxDt = -bT * aM2 * omega * sin(omega * timeS)
    val emfRes = when (val res = MagnetostaticsAndInductionEngine.faradayInducedEmf(turns, dFluxDt)) {
      is EmResult.Ok -> res.value
      is EmResult.Err -> return res
    }
    val period = 1.0 / freqHz
    val n = 60
    val ts = DoubleArray(n) { it * period / (n - 1) }
    val es = DoubleArray(n) { idx ->
      val df = -bT * aM2 * omega * sin(omega * ts[idx])
      -turns * df
    }
    return EmResult.Ok(FaradayResult(flux * 1e3, dFluxDt, emfRes.emfV, emfRes.emfV * dFluxDt <= 0.0, ts, es))
  }

  data class MotionalAndInducedEResult(
    val motionalEmfV: Double,
    val railCurrentA: Double,
    val magneticDragN: Double,
    val powerW: Double,
    val inducedEFieldVPerM: Double,
    val rSweepCm: DoubleArray,
    val eCurveVPerM: DoubleArray,
    val vSweepMps: DoubleArray,
    val emfVsVCurveV: DoubleArray,
  )

  /** `EM43`, `EM44`: Motional EMF rail + concentric induced electric field `E_ind = -(r/2) dB/dt`. */
  fun evaluateMotionalAndInducedE(bMt: Double, speedMps: Double, railLenCm: Double, rLoadOhm: Double, dBdtTPerS: Double, loopRadiusCm: Double): EmResult<MotionalAndInducedEResult> {
    if (!bMt.isFinite() || !speedMps.isFinite() || railLenCm <= 0.0 || rLoadOhm <= 0.0 || !dBdtTPerS.isFinite() || loopRadiusCm <= 0.0) {
      return EmResult.Err(EmFailure.InvalidInput("Invalid motional/induced-E inputs"))
    }
    val bT = bMt * 1e-3
    val lM = railLenCm * 1e-2
    val emf = (MagnetostaticsAndInductionEngine.motionalEmf(Vec3(speedMps, 0.0, 0.0), Vec3(0.0, 0.0, bT), Vec3(0.0, lM, 0.0)) as EmResult.Ok).value
    val i = emf / rLoadOhm
    val fDrag = abs(i) * lM * abs(bT)
    val power = emf * i
    val rM = loopRadiusCm * 1e-2
    // Signed circulating field from Faraday's law: E_φ(r) = -(r/2) dB/dt
    val eInd = -0.5 * rM * dBdtTPerS
    val n = 40
    val rs = DoubleArray(n) { 0.5 + it * (maxOf(loopRadiusCm * 2.0, 10.0) - 0.5) / (n - 1) }
    val es = DoubleArray(n) { idx -> -0.5 * (rs[idx] * 1e-2) * dBdtTPerS }
    val maxV = maxOf(abs(speedMps) * 1.4, 25.0)
    val vs = DoubleArray(n) { it * maxV / (n - 1) }
    val emfVsV = DoubleArray(n) { idx -> abs(bT) * lM * vs[idx] }
    return EmResult.Ok(MotionalAndInducedEResult(abs(emf), abs(i), fDrag, power, eInd, rs, es, vs, emfVsV))
  }

  data class EddyBrakingResult(
    val brake: EddyCurrentBrakeResult,
    val tauS: Double,
    val tSweepS: DoubleArray,
    val speedCurveMps: DoubleArray,
  )

  /** `EM45`, `EM51`: Eddy currents & electromagnetic braking exponential coast-down. */
  fun evaluateEddyBraking(bMt: Double, speedMps: Double, thicknessMm: Double, patchAreaCm2: Double, massKg: Double = 1.0, conductivityMsPerM: Double = 35.0): EmResult<EddyBrakingResult> {
    if (!bMt.isFinite() || speedMps < 0.0 || thicknessMm <= 0.0 || patchAreaCm2 <= 0.0 || massKg <= 0.0 || conductivityMsPerM <= 0.0) {
      return EmResult.Err(EmFailure.InvalidInput("Invalid eddy braking inputs"))
    }
    val res = when (val r = MagnetostaticsAndInductionEngine.eddyCurrentBrake(
      conductivitySPerM = conductivityMsPerM * 1e6,
      thicknessM = thicknessMm * 1e-3,
      fieldAreaM2 = patchAreaCm2 * 1e-4,
      bMagT = bMt * 1e-3,
      speedMps = speedMps,
    )) {
      is EmResult.Ok -> r.value
      is EmResult.Err -> return r
    }
    val tau = if (res.dampingCoefficientNPerMps > 1e-12) massKg / res.dampingCoefficientNPerMps else 1e6
    val tEnd = (tau * 4.0).coerceIn(0.2, 20.0)
    val n = 60
    val ts = DoubleArray(n) { it * tEnd / (n - 1) }
    val vs = DoubleArray(n) { idx -> speedMps * exp(-ts[idx] / tau) }
    return EmResult.Ok(EddyBrakingResult(res, tau, ts, vs))
  }

  data class InductanceEnergyResult(
    val lSolenoidMh: Double,
    val lSecondaryMh: Double,
    val lCoaxUh: Double,
    val lToroidMh: Double,
    val mutualMh: Double,
    val maxMutualMh: Double,
    val storedEnergyJ: Double,
    val bFieldT: Double,
    val energyDensityJPerM3: Double,
    val iSweepA: DoubleArray,
    val energyCurveJ: DoubleArray,
    val turnsSweep: DoubleArray,
    val lSolSweepMh: DoubleArray,
    val kSweep: DoubleArray,
    val mVsKCurveMh: DoubleArray,
    val bSweepT: DoubleArray,
    val uDensityCurveJPerM3: DoubleArray,
  )

  /** `EM46`, `EM47`, `EM48`, `EM49`: Self/mutual inductance, stored energy `½LI²`, and energy density `u_B`. */
  fun evaluateInductanceAndEnergy(
    turns: Int,
    areaCm2: Double,
    lengthCm: Double,
    currentA: Double,
    couplingK: Double,
    muR: Double = 1.0,
    turns2: Int = turns,
    area2Cm2: Double = areaCm2,
    length2Cm: Double = lengthCm,
    bFieldOverrideT: Double? = null,
  ): EmResult<InductanceEnergyResult> {
    if (turns <= 0 || turns2 <= 0 || areaCm2 <= 0.0 || area2Cm2 <= 0.0 || lengthCm <= 0.0 || length2Cm <= 0.0 ||
      !currentA.isFinite() || couplingK !in 0.0..1.0 || muR <= 0.0 ||
      (bFieldOverrideT != null && (!bFieldOverrideT.isFinite() || bFieldOverrideT < 0.0))
    ) {
      return EmResult.Err(EmFailure.InvalidInput("Invalid inductance inputs"))
    }
    val aM2 = areaCm2 * 1e-4
    val lM = lengthCm * 1e-2
    val lSol = (MagnetostaticsAndInductionEngine.solenoidInductance(turns, aM2, lM, muR) as EmResult.Ok).value
    val lSec = (MagnetostaticsAndInductionEngine.solenoidInductance(turns2, area2Cm2 * 1e-4, length2Cm * 1e-2, muR) as EmResult.Ok).value
    val lCoax = (MagnetostaticsAndInductionEngine.coaxialInductance(0.002, 0.008, lM, muR) as EmResult.Ok).value
    val rIn = 0.03
    val rOut = 0.05
    val lTor = (MagnetostaticsAndInductionEngine.toroidInductance(turns, rIn, rOut, 0.02, muR) as EmResult.Ok).value
    val mut = (MagnetostaticsAndInductionEngine.mutualInductance(lSol, lSec, couplingK, currentA, currentA) as EmResult.Ok).value
    val mMax = sqrt(lSol * lSec)
    val uTotal = 0.5 * lSol * currentA * currentA
    val bUsed = bFieldOverrideT ?: abs(MU0 * muR * (turns / lM) * currentA)
    val uDens = (MagnetostaticsAndInductionEngine.magneticEnergyDensityJPerM3(bUsed, muR) as EmResult.Ok).value
    val maxI = maxOf(abs(currentA) * 1.5, 5.0)
    val n = 40
    val isA = DoubleArray(n) { it * maxI / (n - 1) }
    val es = DoubleArray(n) { idx -> 0.5 * lSol * isA[idx] * isA[idx] }
    val maxN = maxOf(turns * 1.5, 800.0)
    val ns = DoubleArray(n) { 20.0 + it * (maxN - 20.0) / (n - 1) }
    val lSweep = DoubleArray(n) { idx ->
      ((MagnetostaticsAndInductionEngine.solenoidInductance(ns[idx].toInt().coerceAtLeast(1), aM2, lM, muR) as? EmResult.Ok)?.value ?: 0.0) * 1e3
    }
    val ks = DoubleArray(n) { it / (n - 1).toDouble() }
    val mSweep = DoubleArray(n) { idx -> ks[idx] * mMax * 1e3 }
    val maxB = maxOf(bUsed * 1.5, 1.5)
    val bs = DoubleArray(n) { it * maxB / (n - 1) }
    val uDensCurve = DoubleArray(n) { idx ->
      ((MagnetostaticsAndInductionEngine.magneticEnergyDensityJPerM3(bs[idx], muR) as? EmResult.Ok)?.value) ?: 0.0
    }
    return EmResult.Ok(
      InductanceEnergyResult(
        lSolenoidMh = lSol * 1e3,
        lSecondaryMh = lSec * 1e3,
        lCoaxUh = lCoax * 1e6,
        lToroidMh = lTor * 1e3,
        mutualMh = mut.mutualInductanceH * 1e3,
        maxMutualMh = mMax * 1e3,
        storedEnergyJ = uTotal,
        bFieldT = bUsed,
        energyDensityJPerM3 = uDens,
        iSweepA = isA,
        energyCurveJ = es,
        turnsSweep = ns,
        lSolSweepMh = lSweep,
        kSweep = ks,
        mVsKCurveMh = mSweep,
        bSweepT = bs,
        uDensityCurveJPerM3 = uDensCurve,
      ),
    )
  }

  data class RlTransientResult(
    val tauMs: Double,
    val iSteadyA: Double,
    val iAtTauA: Double,
    val tSweepMs: DoubleArray,
    val currentCurveA: DoubleArray,
    val inductorVoltageCurveV: DoubleArray,
  )

  /** `EM50`: RL circuit induction transient reusing [CircuitAnalysisEngine.rlStepResponse]. */
  fun evaluateRlInduction(rOhm: Double, lMh: Double, vSourceV: Double): EmResult<RlTransientResult> {
    if (rOhm <= 0.0 || lMh <= 0.0 || !vSourceV.isFinite()) {
      return EmResult.Err(EmFailure.InvalidInput("Require R > 0, L > 0, finite V"))
    }
    val lH = lMh * 1e-3
    val pTau = when (val res = CircuitAnalysisEngine.rlStepResponse(rOhm, lH, vSourceV, 0.0, lH / rOhm)) {
      is CircuitResult.Ok -> res.value
      is CircuitResult.Err -> return EmResult.Err(EmFailure.InvalidInput("RL solver failed"))
    }
    val tauS = pTau.timeConstantS
    val n = 60
    val ts = DoubleArray(n) { it * 5.0 * tauS / (n - 1) }
    val isA = DoubleArray(n) { idx ->
      ((CircuitAnalysisEngine.rlStepResponse(rOhm, lH, vSourceV, 0.0, ts[idx]) as? CircuitResult.Ok)?.value?.capacitorVoltageOrInductorCurrent) ?: 0.0
    }
    val vs = DoubleArray(n) { idx ->
      ((CircuitAnalysisEngine.rlStepResponse(rOhm, lH, vSourceV, 0.0, ts[idx]) as? CircuitResult.Ok)?.value?.complementaryBranchQuantity) ?: 0.0
    }
    return EmResult.Ok(RlTransientResult(tauS * 1e3, vSourceV / rOhm, pTau.capacitorVoltageOrInductorCurrent, DoubleArray(n) { ts[it] * 1e3 }, isA, vs))
  }

  data class GeneratorResult(
    val peakEmfV: Double,
    val rmsEmfV: Double,
    val freqHz: Double,
    val tSweepMs: DoubleArray,
    val emfCurveV: DoubleArray,
  )

  /** `EM52`: Rotating-coil alternator/generator via [MagnetostaticsAndInductionEngine.generatorEmf]. */
  fun evaluateGenerator(turns: Int, bMt: Double, areaCm2: Double, rpm: Double): EmResult<GeneratorResult> {
    if (turns <= 0 || !bMt.isFinite() || bMt < 0.0 || !areaCm2.isFinite() || areaCm2 <= 0.0 ||
      !rpm.isFinite() || rpm < 0.0
    ) {
      return EmResult.Err(EmFailure.InvalidInput("Invalid generator inputs"))
    }
    val freq = rpm / 60.0
    val omega = 2.0 * PI * freq
    val bT = bMt * 1e-3
    val aM2 = areaCm2 * 1e-4
    val peak = turns * bT * aM2 * omega
    val n = 80
    if (freq == 0.0) {
      return EmResult.Ok(GeneratorResult(0.0, 0.0, 0.0, DoubleArray(n) { it * 100.0 / (n - 1) }, DoubleArray(n)))
    }
    val period = 2.0 / freq
    val ts = DoubleArray(n) { it * period / (n - 1) }
    val es = DoubleArray(n) { idx ->
      ((MagnetostaticsAndInductionEngine.generatorEmf(turns, bT, aM2, omega, ts[idx]) as? EmResult.Ok)?.value) ?: 0.0
    }
    return EmResult.Ok(GeneratorResult(peak, peak / sqrt(2.0), freq, DoubleArray(n) { ts[it] * 1e3 }, es))
  }
}
