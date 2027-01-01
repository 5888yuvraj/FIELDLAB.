package com.example.physics.electromagnetism

import com.example.physics.foundations.PhysicalConstants
import com.example.physics.math.Vec3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * Pure-JVM facade covering Branch EM Group `EM-A` (`EM1–EM15`) and the remaining Group `EM-B`
 * concepts (`EM17, EM18, EM20, EM23–EM28`) while reusing [MagnetostaticsAndInductionEngine] and
 * [PhysicalConstants].
 *
 * All calculations use SI units unless explicitly labeled in field names.
 */
object MagnetismFacade {

  private const val MU0 = PhysicalConstants.VACUUM_PERMEABILITY_MU0
  private const val MU0_OVER_4PI = MU0 / (4.0 * PI)

  data class FieldProbeResult(
    val bFieldT: Vec3,
    val bMagnitudeT: Double,
    val hMagnitudeAPerM: Double,
    val energyDensityJPerM3: Double,
  )

  data class FluxResult(
    val fluxWb: Double,
    val fluxMwb: Double,
    val angleDeg: Double,
    val effectiveAreaM2: Double,
    val anglesDeg: DoubleArray,
    val fluxCurveMwb: DoubleArray,
  )

  data class DipoleFieldResult(
    val momentAM2: Double,
    val bOnAxisT: Double,
    val bEquatorialT: Double,
    val rAxisM: DoubleArray,
    val bOnAxisCurveUt: DoubleArray,
    val bEquatorialCurveUt: DoubleArray,
  )

  data class FieldLineLoop(
    val xs: DoubleArray,
    val ys: DoubleArray,
  )

  data class PoleInteractionResult(
    val forceN: Double,
    val attractive: Boolean,
    val separationCm: Double,
    val distanceSweepCm: DoubleArray,
    val forceSweepMn: DoubleArray,
  )

  data class BarMagnetResult(
    val bAxisT: Double,
    val bFarDipoleT: Double,
    val relativeErrorPct: Double,
    val zAxisCm: DoubleArray,
    val bExactMt: DoubleArray,
    val bDipoleMt: DoubleArray,
  )

  data class EarthFieldResult(
    val latitudeDeg: Double,
    val totalFieldUt: Double,
    val horizontalUt: Double,
    val verticalUt: Double,
    val inclinationDeg: Double,
    val declinationDeg: Double,
    val latSweepDeg: DoubleArray,
    val dipSweepDeg: DoubleArray,
  )

  enum class MagneticSample(val label: String, val chiM: Double, val curieK: Double?) {
    BISMUTH("Bismuth (Dia)", -1.66e-4, null),
    COPPER("Copper (Dia)", -9.6e-6, null),
    ALUMINUM("Aluminum (Para)", 2.2e-5, null),
    PLATINUM("Platinum (Para)", 2.6e-4, null),
    SOFT_IRON("Soft Iron (Ferro)", 4000.0, 1043.0),
    NICKEL("Nickel (Ferro)", 600.0, 627.0),
  }

  data class MaterialTempResult(
    val response: MagneticMaterialResponse,
    val tempK: Double,
    val effectiveChi: Double,
    val isAboveCurie: Boolean,
    val tempsK: DoubleArray,
    val chiCurve: DoubleArray,
  )

  data class DomainStateResult(
    val appliedHAPerM: Double,
    val alignedFraction: Double,
    val magnetizationFraction: Double,
    val hSweep: DoubleArray,
    val mFracSweep: DoubleArray,
  )

  data class HysteresisLoopResult(
    val hPeakAPerM: Double,
    val bSatT: Double,
    val remanenceBrT: Double,
    val coercivityHcAPerM: Double,
    val coreLossJPerM3Cycle: Double,
    val hForward: DoubleArray,
    val bForward: DoubleArray,
    val hReverse: DoubleArray,
    val bReverse: DoubleArray,
  )

  data class ChargedMotionResult(
    val motion: CyclotronMotionResult,
    val forceN: Double,
    val kineticEnergyEv: Double,
    val xs: DoubleArray,
    val ys: DoubleArray,
    val zs: DoubleArray,
  )

  data class MassSpecResult(
    val massToChargeKgPerC: Double,
    val massU: Double,
    val bendRadiusM: Double,
    val entrySpeedMps: Double,
    val isotopeRadiiCm: DoubleArray,
    val isotopeLabels: List<String>,
  )

  data class CyclotronLabResult(
    val freqMhz: Double,
    val periodNs: Double,
    val maxRadiusM: Double,
    val finalEnergyMev: Double,
    val orbitCount: Int,
    val xs: DoubleArray,
    val ys: DoubleArray,
  )

  data class WireForceResult(
    val forceVecN: Vec3,
    val forceMagN: Double,
    val parallelForcePerM: Double,
    val attractive: Boolean,
    val separationsCm: DoubleArray,
    val forcePerMSweepMn: DoubleArray,
  )

  /** EM1–EM2 — Magnetic field B, auxiliary strength H, and energy density. */
  fun evaluateFieldAndStrength(bMt: Double, muR: Double): EmResult<FieldProbeResult> {
    if (!bMt.isFinite() || bMt < 0.0 || !muR.isFinite() || muR <= 0.0) {
      return EmResult.Err(EmFailure.InvalidInput("Require B >= 0 and muR > 0"))
    }
    val bT = bMt * 1e-3
    val h = bT / (MU0 * muR)
    val u = 0.5 * bT * h
    return EmResult.Ok(FieldProbeResult(Vec3(0.0, 0.0, bT), bT, h, u))
  }

  /** EM3 — Magnetic flux Φ_B = B · A using [MagnetostaticsAndInductionEngine.magneticFlux]. */
  fun evaluateFlux(bMt: Double, areaCm2: Double, angleDeg: Double): EmResult<FluxResult> {
    if (bMt < 0.0 || areaCm2 <= 0.0) return EmResult.Err(EmFailure.InvalidInput("Require B >= 0, A > 0"))
    val bT = bMt * 1e-3
    val aM2 = areaCm2 * 1e-4
    val rad = angleDeg * PI / 180.0
    val phi = when (val r = MagnetostaticsAndInductionEngine.magneticFlux(Vec3(0.0, 0.0, bT), Vec3(aM2 * sin(rad), 0.0, aM2 * cos(rad)))) {
      is EmResult.Ok -> r.value
      is EmResult.Err -> return r
    }
    val degs = DoubleArray(91) { it * 2.0 }
    val curve = DoubleArray(91) { (bT * aM2 * cos(degs[it] * PI / 180.0)) * 1e3 }
    return EmResult.Ok(FluxResult(phi, phi * 1e3, angleDeg, aM2 * abs(cos(rad)), degs, curve))
  }

  /** EM4 — Dipole magnetic field lines r = r_eq sin²(θ) forming closed ∇·B = 0 loops. */
  fun evaluateDipoleFieldLines(shellCount: Int = 5): List<FieldLineLoop> {
    val shells = shellCount.coerceIn(2, 8)
    val loops = mutableListOf<FieldLineLoop>()
    for (s in 1..shells) {
      val rEq = 0.25 + 0.14 * s
      val pts = 72
      for (sign in listOf(1.0, -1.0)) {
        val xs = DoubleArray(pts)
        val ys = DoubleArray(pts)
        for (i in 0 until pts) {
          val th = PI * i / (pts - 1)
          val r = rEq * sin(th) * sin(th)
          xs[i] = sign * r * sin(th)
          ys[i] = r * cos(th)
        }
        loops.add(FieldLineLoop(xs, ys))
      }
    }
    return loops
  }

  /** EM5 — Idealized magnetic pole force law (educational dipole-end analogy; notes no monopoles). */
  fun evaluatePoleForce(p1: Double, p2: Double, separationCm: Double, likePoles: Boolean): EmResult<PoleInteractionResult> {
    if (p1 <= 0.0 || p2 <= 0.0 || separationCm <= 0.5) {
      return EmResult.Err(EmFailure.InvalidInput("Require positive pole strengths and separation > 0.5 cm"))
    }
    val d = separationCm * 1e-2
    val fMag = MU0_OVER_4PI * p1 * p2 / (d * d)
    val sweep = DoubleArray(40) { 1.0 + 19.0 * it / 39.0 }
    val fSweep = DoubleArray(40) {
      val r = sweep[it] * 1e-2
      (MU0_OVER_4PI * p1 * p2 / (r * r)) * 1e3
    }
    return EmResult.Ok(PoleInteractionResult(if (likePoles) fMag else -fMag, !likePoles, separationCm, sweep, fSweep))
  }

  /** EM6–EM7 — Magnetic dipole field on-axis vs equatorial + far-field 1/r³ falloff. */
  fun evaluateDipoleField(momentAM2: Double, distanceCm: Double): EmResult<DipoleFieldResult> {
    if (momentAM2 <= 0.0 || distanceCm <= 0.5) {
      return EmResult.Err(EmFailure.InvalidInput("Require m > 0 and r > 0.5 cm"))
    }
    val r = distanceCm * 1e-2
    val bAxis = 2.0 * MU0_OVER_4PI * momentAM2 / (r * r * r)
    val bEq = MU0_OVER_4PI * momentAM2 / (r * r * r)
    val rs = DoubleArray(50) { 0.02 + 0.18 * it / 49.0 }
    val axisCurve = DoubleArray(50) { (2.0 * MU0_OVER_4PI * momentAM2 / (rs[it] * rs[it] * rs[it])) * 1e6 }
    val eqCurve = DoubleArray(50) { (MU0_OVER_4PI * momentAM2 / (rs[it] * rs[it] * rs[it])) * 1e6 }
    return EmResult.Ok(DipoleFieldResult(momentAM2, bAxis, bEq, rs, axisCurve, eqCurve))
  }

  /** EM8 — Finite cylindrical bar magnet (equivalent surface-current solenoid) vs far-field dipole. */
  fun evaluateBarMagnet(lengthCm: Double, radiusCm: Double, magnetizationKApm: Double, probeZCm: Double): EmResult<BarMagnetResult> {
    if (lengthCm <= 0.5 || radiusCm <= 0.1 || magnetizationKApm <= 0.0 || probeZCm <= lengthCm * 0.5) {
      return EmResult.Err(EmFailure.InvalidInput("Probe must lie outside the bar magnet ends"))
    }
    val l = lengthCm * 1e-2
    val a = radiusCm * 1e-2
    val m = magnetizationKApm * 1e3
    val dipoleMoment = m * PI * a * a * l
    fun exactAxis(z: Double): Double {
      val zp = z + l * 0.5
      val zm = z - l * 0.5
      return 0.5 * MU0 * m * (zp / sqrt(zp * zp + a * a) - zm / sqrt(zm * zm + a * a))
    }
    val z = probeZCm * 1e-2
    val bEx = exactAxis(z)
    val bDip = 2.0 * MU0_OVER_4PI * dipoleMoment / (z * z * z)
    val relErr = abs(bEx - bDip) / maxOf(1e-12, bEx) * 100.0
    val zSweep = DoubleArray(50) { lengthCm * 0.55 + (lengthCm * 3.0) * it / 49.0 }
    val bExCurve = DoubleArray(50) { exactAxis(zSweep[it] * 1e-2) * 1e3 }
    val bDipCurve = DoubleArray(50) {
      val zs = zSweep[it] * 1e-2
      (2.0 * MU0_OVER_4PI * dipoleMoment / (zs * zs * zs)) * 1e3
    }
    return EmResult.Ok(BarMagnetResult(bEx, bDip, relErr, zSweep, bExCurve, bDipCurve))
  }

  /** EM9 — Geocentric dipole approximation for Earth's magnetic field (dip angle tan I = 2 tan λ). */
  fun evaluateEarthField(latitudeDeg: Double, declinationDeg: Double = 8.0): EmResult<EarthFieldResult> {
    if (latitudeDeg !in -89.0..89.0) return EmResult.Err(EmFailure.InvalidInput("Latitude must be in [-89°, 89°]"))
    val latRad = latitudeDeg * PI / 180.0
    val bEqUt = 31.2
    val bTot = bEqUt * sqrt(1.0 + 3.0 * sin(latRad) * sin(latRad))
    val dipRad = atan(2.0 * sin(latRad) / cos(latRad))
    val bH = bTot * cos(dipRad)
    val bV = bTot * sin(dipRad)
    val lats = DoubleArray(61) { -85.0 + 170.0 * it / 60.0 }
    val dips = DoubleArray(61) { atan(2.0 * sin(lats[it] * PI / 180.0) / cos(lats[it] * PI / 180.0)) * 180.0 / PI }
    return EmResult.Ok(EarthFieldResult(latitudeDeg, bTot, bH, bV, dipRad * 180.0 / PI, declinationDeg, lats, dips))
  }

  /** EM10–EM13 — Magnetic materials, diamagnetism, Curie paramagnetism & Curie–Weiss ferromagnetism. */
  fun evaluateMaterial(sample: MagneticSample, hAPerM: Double, tempK: Double): EmResult<MaterialTempResult> {
    if (hAPerM < 0.0 || tempK <= 10.0) return EmResult.Err(EmFailure.InvalidInput("Require H >= 0 and T > 10 K"))
    val tc = sample.curieK
    val isAbove = tc != null && tempK > tc
    val effChi = when {
      sample.chiM < 0.0 -> sample.chiM // Diamagnetism nearly temperature-independent
      tc == null -> sample.chiM * (300.0 / tempK) // Curie law χ = C / T
      tempK > tc -> 1200.0 / maxOf(5.0, tempK - tc) // Curie–Weiss above T_C
      else -> sample.chiM * (1.0 - 0.5 * (tempK / tc) * (tempK / tc)) // Below T_C ferromagnetic
    }.coerceAtLeast(-0.999)
    val resp = when (val r = MagnetostaticsAndInductionEngine.magneticMaterialResponse(Vec3(hAPerM, 0.0, 0.0), effChi)) {
      is EmResult.Ok -> r.value
      is EmResult.Err -> return r
    }
    val temps = DoubleArray(50) { 100.0 + 1200.0 * it / 49.0 }
    val curve = DoubleArray(50) { i ->
      val t = temps[i]
      when {
        sample.chiM < 0.0 -> sample.chiM * 1e4
        tc == null -> sample.chiM * (300.0 / t) * 1e4
        t > tc -> (1200.0 / maxOf(10.0, t - tc)).coerceAtMost(200.0)
        else -> (sample.chiM * (1.0 - 0.5 * (t / tc) * (t / tc)) / 20.0).coerceAtMost(250.0)
      }
    }
    return EmResult.Ok(MaterialTempResult(resp, tempK, effChi, isAbove, temps, curve))
  }

  /** EM14 — Educational Weiss domain alignment model under applied H field. */
  fun evaluateDomains(hAPerM: Double, hSatAPerM: Double = 4000.0): DomainStateResult {
    val mFrac = tanh(hAPerM / maxOf(100.0, hSatAPerM * 0.35))
    val aligned = 0.5 * (1.0 + mFrac)
    val hs = DoubleArray(60) { -hSatAPerM + 2.0 * hSatAPerM * it / 59.0 }
    val ms = DoubleArray(60) { tanh(hs[it] / maxOf(100.0, hSatAPerM * 0.35)) }
    return DomainStateResult(hAPerM, aligned, mFrac, hs, ms)
  }

  /** EM15 — Parametric B–H hysteresis loop with remanence B_r, coercivity H_c & core loss area. */
  fun evaluateHysteresis(hPeakAPerM: Double, coercivityHc: Double, bSatT: Double): EmResult<HysteresisLoopResult> {
    if (hPeakAPerM <= 0.0 || coercivityHc <= 0.0 || bSatT <= 0.0) {
      return EmResult.Err(EmFailure.InvalidInput("Require positive H_peak, H_c, B_sat"))
    }
    val n = 60
    val hs = hPeakAPerM.coerceAtLeast(coercivityHc * 1.2)
    val scale = hs * 0.38
    val hFwd = DoubleArray(n) { -hs + 2.0 * hs * it / (n - 1) }
    val bFwd = DoubleArray(n) { bSatT * tanh((hFwd[it] - coercivityHc) / scale) }
    val hRev = DoubleArray(n) { hs - 2.0 * hs * it / (n - 1) }
    val bRev = DoubleArray(n) { bSatT * tanh((hRev[it] + coercivityHc) / scale) }
    // Shoelace area ∮ H dB = core hysteresis energy loss per unit volume per cycle (J/m³)
    var area = 0.0
    for (i in 1 until n) {
      area += 0.5 * (bRev[i] + bRev[i - 1] - bFwd[i] - bFwd[i - 1]) * abs(hFwd[i] - hFwd[i - 1])
    }
    val br = bSatT * tanh(coercivityHc / scale)
    return EmResult.Ok(HysteresisLoopResult(hs, bSatT, br, coercivityHc, area, hFwd, bFwd, hRev, bRev))
  }

  /** EM17, EM18, EM20 — Charged particle Lorentz force, circular & helical motion via [MagnetostaticsAndInductionEngine]. */
  fun evaluateChargedMotion(
    bMt: Double,
    speedKmps: Double,
    pitchDeg: Double,
    isProton: Boolean = false,
  ): EmResult<ChargedMotionResult> {
    if (bMt <= 0.0 || speedKmps <= 0.0 || pitchDeg !in 0.0..90.0) {
      return EmResult.Err(EmFailure.InvalidInput("Require B > 0, v > 0, pitchDeg in [0, 90]"))
    }
    val q = if (isProton) PhysicalConstants.ELEMENTARY_CHARGE_E else -PhysicalConstants.ELEMENTARY_CHARGE_E
    val m = if (isProton) PhysicalConstants.PROTON_MASS_KG else PhysicalConstants.ELECTRON_MASS_KG
    val v = speedKmps * 1e3
    val pRad = pitchDeg * PI / 180.0
    val vVec = Vec3(v * cos(pRad), 0.0, v * sin(pRad))
    val bVec = Vec3(0.0, 0.0, bMt * 1e-3)
    val motion = when (val r = MagnetostaticsAndInductionEngine.cyclotronMotion(q, m, vVec, bVec)) {
      is EmResult.Ok -> r.value
      is EmResult.Err -> return r
    }
    val force = when (val r = MagnetostaticsAndInductionEngine.lorentzForce(q, vVec, Vec3.ZERO, bVec)) {
      is EmResult.Ok -> r.value.magnitude()
      is EmResult.Err -> return r
    }
    val n = 120
    val xs = DoubleArray(n)
    val ys = DoubleArray(n)
    val zs = DoubleArray(n)
    val sign = if (q > 0) -1.0 else 1.0
    for (i in 0 until n) {
      val th = 4.0 * PI * i / (n - 1)
      xs[i] = motion.larmorRadiusM * cos(th)
      ys[i] = sign * motion.larmorRadiusM * sin(th)
      zs[i] = motion.vParallelMps * (motion.periodS * (th / (2.0 * PI)))
    }
    val keEv = 0.5 * m * v * v / PhysicalConstants.ELEMENTARY_CHARGE_E
    return EmResult.Ok(ChargedMotionResult(motion, force, keEv, xs, ys, zs))
  }

  /** EM23 — Bainbridge / magnetic mass spectrometer reusing [MagnetostaticsAndInductionEngine.massSpectrometerMassToCharge]. */
  fun evaluateMassSpectrometer(bMt: Double, accelV: Double, massU: Double): EmResult<MassSpecResult> {
    if (bMt <= 0.0 || accelV <= 0.0 || massU <= 0.5) return EmResult.Err(EmFailure.InvalidInput("Require B, V > 0, m > 0.5 u"))
    val bT = bMt * 1e-3
    val q = PhysicalConstants.ELEMENTARY_CHARGE_E
    val uKg = PhysicalConstants.ATOMIC_MASS_CONSTANT_KG
    val mKg = massU * uKg
    val speed = sqrt(2.0 * q * accelV / mKg)
    val rM = mKg * speed / (q * bT)
    val mq = when (val res = MagnetostaticsAndInductionEngine.massSpectrometerMassToCharge(rM, bT, accelV)) {
      is EmResult.Ok -> res.value
      is EmResult.Err -> return res
    }
    val isotopes = listOf("¹²C" to 12.0, "¹⁴N" to 14.0, "¹⁶O" to 16.0, "²³Na" to 23.0)
    val radiiCm = DoubleArray(isotopes.size) { idx ->
      val mk = isotopes[idx].second * uKg
      (sqrt(2.0 * mk * accelV / q) / bT) * 100.0
    }
    return EmResult.Ok(MassSpecResult(mq, massU, rM, speed, radiiCm, isotopes.map { it.first }))
  }

  /** EM24 — Non-relativistic proton cyclotron spiral acceleration. */
  fun evaluateCyclotron(bT: Double, deeVoltageKv: Double, maxRadiusCm: Double): EmResult<CyclotronLabResult> {
    if (bT <= 0.0 || deeVoltageKv <= 0.0 || maxRadiusCm <= 2.0) return EmResult.Err(EmFailure.InvalidInput("Invalid cyclotron params"))
    val q = PhysicalConstants.ELEMENTARY_CHARGE_E
    val m = PhysicalConstants.PROTON_MASS_KG
    val omega = q * bT / m
    val freqMhz = omega / (2.0 * PI) * 1e-6
    val periodNs = (2.0 * PI / omega) * 1e9
    val rMax = maxRadiusCm * 1e-2
    val vMax = q * bT * rMax / m
    val eMaxJ = 0.5 * m * vMax * vMax
    val eMaxMev = eMaxJ / (q * 1e6)
    val deltaEPerOrbit = 2.0 * q * (deeVoltageKv * 1e3)
    val orbits = (eMaxJ / maxOf(1e-20, deltaEPerOrbit)).toInt().coerceIn(1, 5000)
    val n = 160
    val xs = DoubleArray(n)
    val ys = DoubleArray(n)
    val turnsToDraw = minOf(8, orbits).toDouble()
    for (i in 0 until n) {
      val f = i.toDouble() / (n - 1)
      val r = rMax * sqrt(f)
      val th = 2.0 * PI * turnsToDraw * f
      xs[i] = r * cos(th)
      ys[i] = r * sin(th)
    }
    return EmResult.Ok(CyclotronLabResult(freqMhz, periodNs, rMax, eMaxMev, orbits, xs, ys))
  }

  /** EM25–EM26 — Wire force F = I(L×B) and parallel wire force/length. */
  fun evaluateWireForces(i1A: Double, i2A: Double, lengthM: Double, bMt: Double, sepCm: Double, angleDeg: Double): EmResult<WireForceResult> {
    if (lengthM <= 0.0 || sepCm <= 0.5) return EmResult.Err(EmFailure.InvalidInput("Require L > 0 and separation > 0.5 cm"))
    val ang = angleDeg * PI / 180.0
    val fVec = when (val r = MagnetostaticsAndInductionEngine.wireForceInUniformB(i1A, Vec3(lengthM * cos(ang), lengthM * sin(ang), 0.0), Vec3(0.0, bMt * 1e-3, 0.0))) {
      is EmResult.Ok -> r.value
      is EmResult.Err -> return r
    }
    val fPar = when (val r = MagnetostaticsAndInductionEngine.parallelWireForcePerLength(i1A, i2A, sepCm * 1e-2)) {
      is EmResult.Ok -> r.value
      is EmResult.Err -> return r
    }
    val seps = DoubleArray(40) { 1.0 + 19.0 * it / 39.0 }
    val sweep = DoubleArray(40) { (MU0 * abs(i1A * i2A) / (2.0 * PI * seps[it] * 1e-2)) * 1e3 }
    return EmResult.Ok(WireForceResult(fVec, fVec.magnitude(), fPar, fPar >= 0.0, seps, sweep))
  }

  /** EM27–EM28 — Torque τ = m × B and potential energy U = -m · B on a current loop/dipole. */
  fun evaluateLoopTorque(turns: Int, currentA: Double, areaCm2: Double, bMt: Double, angleDeg: Double): EmResult<MagneticDipoleResult> {
    val rad = angleDeg * PI / 180.0
    val aM2 = areaCm2 * 1e-4
    return MagnetostaticsAndInductionEngine.magneticDipoleInField(
      turns = turns.coerceAtLeast(1),
      currentA = currentA,
      areaVectorM2 = Vec3(aM2 * sin(rad), 0.0, aM2 * cos(rad)),
      bFieldT = Vec3(0.0, 0.0, bMt * 1e-3),
    )
  }
}
