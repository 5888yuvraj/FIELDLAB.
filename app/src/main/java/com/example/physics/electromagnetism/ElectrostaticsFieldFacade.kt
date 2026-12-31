package com.example.physics.electromagnetism

import com.example.physics.foundations.PhysicalConstants
import com.example.physics.math.Vec3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure Kotlin/JVM facade for Branch E, Group E-B (`E13–E14`, `E17–E29`; `E15` and `E16`
 * remain reused unchanged in the Electromagnetism sandbox).
 *
 * Strictly reuses [ElectrostaticsFieldEngine], [PhysicalConstants], and [Vec3].
 */
object ElectrostaticsFieldFacade {

  enum class FieldLinePreset(val label: String) {
    DIPOLE("Dipole (+q, −q)"),
    MONOPOLE("Single (+q)"),
    LIKE_PAIR("Like pair (+q, +q)"),
  }

  enum class DistributionKind(val label: String) {
    FINITE_LINE("Finite line"),
    RING("Charged ring"),
    DISC("Charged disc"),
    PLANE_SHEET("Plane sheet"),
  }

  data class FieldDefinitionSnapshot(
    val sourceChargeC: Double,
    val testChargeC: Double,
    val distanceM: Double,
    val forceN: Vec3,
    val electricFieldVPerM: Vec3,
    val fieldMagnitudeVPerM: Double,
    val forceOverQ0RatioVPerM: Double,
    val consistencyErrorPercent: Double,
  )

  data class FieldStrengthSnapshot(
    val sourceChargeC: Double,
    val distanceM: Double,
    val relativePermittivity: Double,
    val fieldMagnitudeVPerM: Double,
    val fieldAtHalfR: Double,
    val fieldAtDoubleR: Double,
    val curveRM: List<Double>,
    val curveEVPerM: List<Double>,
  )

  data class DipoleGeometrySnapshot(
    val chargeC: Double,
    val separationM: Double,
    val orientationDeg: Double,
    val momentVecCm: Vec3,
    val momentMagnitudeCm: Double,
    val posChargeM: Vec3,
    val negChargeM: Vec3,
    val sampleFieldAxialVPerM: Vec3,
    val sampleFieldEquatorialVPerM: Vec3,
  )

  data class DipoleFieldComparisonSnapshot(
    val chargeC: Double,
    val separationM: Double,
    val distanceM: Double,
    val isAxial: Boolean,
    val exactFieldVPerM: Double,
    val farFieldApproxVPerM: Double,
    val relativeErrorPercent: Double,
    val curveRByD: List<Double>,
    val curveExact: List<Double>,
    val curveFarField: List<Double>,
  )

  data class DipoleUniformFieldSnapshot(
    val dipoleMomentCm: Double,
    val fieldStrengthVPerM: Double,
    val angleDeg: Double,
    val torqueNm: Vec3,
    val torqueMagnitudeNm: Double,
    val potentialEnergyJ: Double,
    val netForceN: Vec3,
    val equilibriumState: String,
    val anglesDeg: List<Double>,
    val torqueCurveNm: List<Double>,
    val energyCurveJ: List<Double>,
  )

  data class LineChargeFieldSnapshot(
    val lengthM: Double,
    val linearDensityCPerM: Double,
    val radialDistanceM: Double,
    val finiteFieldVPerM: Double,
    val infiniteFieldVPerM: Double,
    val relativeDiffPercent: Double,
    val profileRM: List<Double>,
    val profileFinite: List<Double>,
    val profileInfinite: List<Double>,
  )

  data class RingFieldSnapshot(
    val totalChargeC: Double,
    val radiusM: Double,
    val zM: Double,
    val ezVPerM: Double,
    val peakZM: Double,
    val peakFieldVPerM: Double,
    val pointChargeLimitVPerM: Double,
    val profileZM: List<Double>,
    val profileEz: List<Double>,
  )

  data class DiscFieldSnapshot(
    val surfaceDensityCPerM2: Double,
    val radiusM: Double,
    val zM: Double,
    val ezVPerM: Double,
    val infiniteSheetLimitVPerM: Double,
    val ratioToSheet: Double,
    val profileZM: List<Double>,
    val profileEz: List<Double>,
  )

  data class PlaneSheetFieldSnapshot(
    val surfaceDensityCPerM2: Double,
    val zM: Double,
    val relativePermittivity: Double,
    val ezVPerM: Double,
    val fieldMagnitudeVPerM: Double,
    val profileZM: List<Double>,
    val profileEz: List<Double>,
  )

  data class ContinuousComparisonSnapshot(
    val activeKind: DistributionKind,
    val zM: Double,
    val finiteLineE: Double,
    val ringE: Double,
    val discE: Double,
    val sheetE: Double,
    val profileZM: List<Double>,
    val lineCurve: List<Double>,
    val ringCurve: List<Double>,
    val discCurve: List<Double>,
    val sheetCurve: List<Double>,
  )

  data class FieldLinesSnapshot(
    val preset: FieldLinePreset,
    val charges: List<PointCharge3D>,
    val streamlines: List<List<Pair<Double, Double>>>,
    val sampleVectors: List<Pair<Pair<Double, Double>, Pair<Double, Double>>>,
    val probePosM: Pair<Double, Double>,
    val probeFieldVPerM: Vec3,
  )

  data class ElectricFluxSnapshot(
    val fieldMagnitudeVPerM: Double,
    val areaM2: Double,
    val angleDeg: Double,
    val analyticFluxNm2PerC: Double,
    val patchSumFluxNm2PerC: Double,
    val residualNm2PerC: Double,
    val anglesDeg: List<Double>,
    val fluxCurve: List<Double>,
  )

  data class GaussLawSnapshot(
    val enclosedChargeC: Double,
    val outsideChargeC: Double,
    val sphereRadiusM: Double,
    val relativePermittivity: Double,
    val analyticFluxNm2PerC: Double,
    val numericalIntegralFluxNm2PerC: Double,
    val relativeErrorPercent: Double,
    val fieldOnSphereVPerM: Double,
    val solidSphereProfileR: List<Double>,
    val solidSphereE: List<Double>,
  )

  // E13 — Electric field definition E = F / q0
  fun evaluateFieldDefinition(
    sourceChargeNc: Double,
    testChargeNc: Double,
    distanceM: Double,
  ): FieldDefinitionSnapshot {
    val qSrc = sourceChargeNc.coerceIn(-40.0, 40.0) * 1e-9
    val qTest = testChargeNc.coerceIn(0.5, 20.0) * 1e-9
    val r = distanceM.coerceIn(0.2, 2.5)
    val src = PointCharge3D(qSrc, Vec3.ZERO)
    val obs = Vec3(r, 0.0, 0.0)
    val target = PointCharge3D(qTest, obs)
    val fVec = when (val res = ElectrostaticsFieldEngine.coulombForce(src, target)) {
      is EmResult.Ok -> res.value
      is EmResult.Err -> Vec3.ZERO
    }
    val eVec = when (val res = ElectrostaticsFieldEngine.electricFieldAt(listOf(src), obs)) {
      is EmResult.Ok -> res.value
      is EmResult.Err -> Vec3.ZERO
    }
    val ratio = fVec.x / qTest
    val eMag = eVec.magnitude()
    val errPct = if (abs(eVec.x) > 1e-18) abs(ratio - eVec.x) / abs(eVec.x) * 100.0 else 0.0
    return FieldDefinitionSnapshot(
      sourceChargeC = qSrc,
      testChargeC = qTest,
      distanceM = r,
      forceN = fVec,
      electricFieldVPerM = eVec,
      fieldMagnitudeVPerM = eMag,
      forceOverQ0RatioVPerM = ratio,
      consistencyErrorPercent = errPct,
    )
  }

  // E14 — Electric field strength
  fun evaluateFieldStrength(
    sourceChargeNc: Double,
    distanceM: Double,
    relativePermittivity: Double = 1.0,
  ): FieldStrengthSnapshot {
    val qSrc = sourceChargeNc.coerceIn(-50.0, 50.0) * 1e-9
    val r = distanceM.coerceIn(0.15, 2.5)
    val er = relativePermittivity.coerceIn(1.0, 81.0)
    fun magAt(dist: Double): Double = when (
      val res = ElectrostaticsFieldEngine.electricFieldAt(
        charges = listOf(PointCharge3D(qSrc, Vec3.ZERO)),
        observationM = Vec3(dist, 0.0, 0.0),
        relativePermittivity = er,
      )
    ) {
      is EmResult.Ok -> res.value.magnitude()
      is EmResult.Err -> 0.0
    }
    val rs = List(36) { i -> 0.15 + i * (2.35 / 35.0) }
    val es = rs.map(::magAt)
    return FieldStrengthSnapshot(
      sourceChargeC = qSrc,
      distanceM = r,
      relativePermittivity = er,
      fieldMagnitudeVPerM = magAt(r),
      fieldAtHalfR = magAt(max(0.05, r * 0.5)),
      fieldAtDoubleR = magAt(r * 2.0),
      curveRM = rs,
      curveEVPerM = es,
    )
  }

  // E17 & E19 — Electric dipoles & dipole moment
  fun evaluateDipoleGeometry(
    chargeNc: Double,
    separationCm: Double,
    orientationDeg: Double,
  ): DipoleGeometrySnapshot {
    val q = chargeNc.coerceIn(0.5, 40.0) * 1e-9
    val d = separationCm.coerceIn(2.0, 40.0) * 1e-2
    val theta = Math.toRadians(orientationDeg.coerceIn(-180.0, 180.0))
    val dir = Vec3(cos(theta), sin(theta), 0.0)
    val pos = dir * (0.5 * d)
    val neg = dir * (-0.5 * d)
    val pVec = dir * (q * d)
    val sampleR = max(0.5, d * 3.0)
    val perp = Vec3(-sin(theta), cos(theta), 0.0)
    val charges = listOf(PointCharge3D(q, pos), PointCharge3D(-q, neg))
    val eAxial = when (val res = ElectrostaticsFieldEngine.electricFieldAt(charges, dir * sampleR)) {
      is EmResult.Ok -> res.value
      is EmResult.Err -> Vec3.ZERO
    }
    val eEq = when (val res = ElectrostaticsFieldEngine.electricFieldAt(charges, perp * sampleR)) {
      is EmResult.Ok -> res.value
      is EmResult.Err -> Vec3.ZERO
    }
    return DipoleGeometrySnapshot(
      chargeC = q,
      separationM = d,
      orientationDeg = orientationDeg,
      momentVecCm = pVec,
      momentMagnitudeCm = pVec.magnitude(),
      posChargeM = pos,
      negChargeM = neg,
      sampleFieldAxialVPerM = eAxial,
      sampleFieldEquatorialVPerM = eEq,
    )
  }

  // E18 — Electric field of a dipole (exact two-charge vs point-dipole far-field)
  fun evaluateDipoleField(
    chargeNc: Double,
    separationCm: Double,
    distanceOverD: Double,
    isAxial: Boolean,
  ): DipoleFieldComparisonSnapshot {
    val q = chargeNc.coerceIn(0.5, 40.0) * 1e-9
    val d = separationCm.coerceIn(2.0, 30.0) * 1e-2
    val rRatio = distanceOverD.coerceIn(1.2, 8.0)
    val r = rRatio * d
    val p = ElectricDipole3D(Vec3(q * d, 0.0, 0.0), Vec3.ZERO)
    val charges = listOf(
      PointCharge3D(q, Vec3(0.5 * d, 0.0, 0.0)),
      PointCharge3D(-q, Vec3(-0.5 * d, 0.0, 0.0)),
    )
    fun exactAt(dist: Double): Double {
      val obs = if (isAxial) Vec3(dist, 0.0, 0.0) else Vec3(0.0, dist, 0.0)
      return when (val res = ElectrostaticsFieldEngine.electricFieldAt(charges, obs)) {
        is EmResult.Ok -> res.value.magnitude()
        is EmResult.Err -> 0.0
      }
    }
    fun farAt(dist: Double): Double {
      val obs = if (isAxial) Vec3(dist, 0.0, 0.0) else Vec3(0.0, dist, 0.0)
      return when (val res = ElectrostaticsFieldEngine.dipoleElectricField(p, obs)) {
        is EmResult.Ok -> res.value.magnitude()
        is EmResult.Err -> 0.0
      }
    }
    val exVal = exactAt(r)
    val farVal = farAt(r)
    val errPct = if (exVal > 1e-18) abs(farVal - exVal) / exVal * 100.0 else 0.0
    val ratios = List(35) { i -> 1.2 + i * (6.8 / 34.0) }
    return DipoleFieldComparisonSnapshot(
      chargeC = q,
      separationM = d,
      distanceM = r,
      isAxial = isAxial,
      exactFieldVPerM = exVal,
      farFieldApproxVPerM = farVal,
      relativeErrorPercent = errPct,
      curveRByD = ratios,
      curveExact = ratios.map { exactAt(it * d) },
      curveFarField = ratios.map { farAt(it * d) },
    )
  }

  // E20 & E21 — Dipole in uniform electric field & torque τ = p × E, U = −p · E
  fun evaluateDipoleUniformField(
    momentNcm: Double,
    fieldVPerM: Double,
    angleDeg: Double,
  ): DipoleUniformFieldSnapshot {
    val pMag = momentNcm.coerceIn(0.5, 20.0) * 1e-9
    val eMag = fieldVPerM.coerceIn(50.0, 2000.0)
    val aDeg = angleDeg.coerceIn(-180.0, 180.0)
    val theta = Math.toRadians(aDeg)
    val pVec = Vec3(pMag * cos(theta), pMag * sin(theta), 0.0)
    val eVec = Vec3(eMag, 0.0, 0.0)
    val res = when (val r = ElectrostaticsFieldEngine.dipoleInteraction(ElectricDipole3D(pVec), eVec)) {
      is EmResult.Ok -> r.value
      is EmResult.Err -> DipoleInteractionResult(Vec3.ZERO, 0.0, Vec3.ZERO)
    }
    val eqLabel = when {
      abs(aDeg) < 2.0 -> "Stable equilibrium (θ = 0°, U min)"
      abs(abs(aDeg) - 180.0) < 2.0 -> "Unstable equilibrium (θ = 180°, U max)"
      abs(abs(aDeg) - 90.0) < 2.0 -> "Maximum torque (θ = ±90°)"
      abs(aDeg) < 90.0 -> "Restoring torque toward 0°"
      else -> "Large torque rotating toward 0°"
    }
    val angles = List(73) { i -> -180.0 + i * 5.0 }
    val torques = angles.map { deg ->
      val th = Math.toRadians(deg)
      // τ_z = -p E sin θ for E along +x
      -pMag * eMag * sin(th)
    }
    val energies = angles.map { deg -> -pMag * eMag * cos(Math.toRadians(deg)) }
    return DipoleUniformFieldSnapshot(
      dipoleMomentCm = pMag,
      fieldStrengthVPerM = eMag,
      angleDeg = aDeg,
      torqueNm = res.torqueNm,
      torqueMagnitudeNm = res.torqueNm.magnitude(),
      potentialEnergyJ = res.potentialEnergyJ,
      netForceN = Vec3.ZERO,
      equilibriumState = eqLabel,
      anglesDeg = angles,
      torqueCurveNm = torques,
      energyCurveJ = energies,
    )
  }

  // E22 — Electric field due to a line charge
  fun evaluateLineChargeField(
    lengthM: Double,
    linearDensityNcPerM: Double,
    radialDistanceM: Double,
  ): LineChargeFieldSnapshot {
    val l = lengthM.coerceIn(0.4, 6.0)
    val lambda = linearDensityNcPerM.coerceIn(-30.0, 30.0) * 1e-9
    val r = radialDistanceM.coerceIn(0.1, 2.5)
    fun finiteAt(dist: Double): Double = when (
      val res = ElectrostaticsFieldEngine.lineChargeField1D(
        xStartM = -0.5 * l,
        xEndM = 0.5 * l,
        observationM = Vec3(0.0, dist, 0.0),
        lambdaCPerM = { lambda },
        absTol = 1e-5,
        relTol = 1e-6,
      )
    ) {
      is EmResult.Ok -> res.value.y
      is EmResult.Err -> 0.0
    }
    fun infAt(dist: Double): Double = when (val res = ElectrostaticsFieldEngine.infiniteLineFieldMagnitude(lambda, dist)) {
      is EmResult.Ok -> res.value
      is EmResult.Err -> 0.0
    }
    val fVal = finiteAt(r)
    val iVal = infAt(r)
    val errPct = if (abs(iVal) > 1e-18) abs(fVal - iVal) / abs(iVal) * 100.0 else 0.0
    val rs = List(30) { i -> 0.1 + i * (2.4 / 29.0) }
    return LineChargeFieldSnapshot(
      lengthM = l,
      linearDensityCPerM = lambda,
      radialDistanceM = r,
      finiteFieldVPerM = fVal,
      infiniteFieldVPerM = iVal,
      relativeDiffPercent = errPct,
      profileRM = rs,
      profileFinite = rs.map { abs(finiteAt(it)) },
      profileInfinite = rs.map { abs(infAt(it)) },
    )
  }

  // E23 — Electric field due to a charged ring
  fun evaluateRingField(
    totalChargeNc: Double,
    radiusM: Double,
    zM: Double,
  ): RingFieldSnapshot {
    val q = totalChargeNc.coerceIn(-50.0, 50.0) * 1e-9
    val rRing = radiusM.coerceIn(0.15, 2.0)
    val z = zM.coerceIn(-3.0, 3.0)
    fun ezAt(zz: Double): Double = when (val res = ElectrostaticsFieldEngine.chargedRingOnAxisField(q, rRing, zz)) {
      is EmResult.Ok -> res.value
      is EmResult.Err -> 0.0
    }
    val zPeak = rRing / sqrt(2.0)
    val ePeak = ezAt(zPeak)
    val pointLimit = if (abs(z) > 0.05) {
      PhysicalConstants.COULOMB_CONSTANT_KE * q / (z * z) * (if (z >= 0.0) 1.0 else -1.0)
    } else 0.0
    val zs = List(61) { i -> -3.0 + i * 0.1 }
    return RingFieldSnapshot(
      totalChargeC = q,
      radiusM = rRing,
      zM = z,
      ezVPerM = ezAt(z),
      peakZM = zPeak,
      peakFieldVPerM = ePeak,
      pointChargeLimitVPerM = pointLimit,
      profileZM = zs,
      profileEz = zs.map(::ezAt),
    )
  }

  // E24 — Electric field due to a charged disc
  fun evaluateDiscField(
    sigmaNcPerM2: Double,
    radiusM: Double,
    zM: Double,
  ): DiscFieldSnapshot {
    val sigma = sigmaNcPerM2.coerceIn(-60.0, 60.0) * 1e-9
    val rDisc = radiusM.coerceIn(0.15, 2.5)
    val z = zM.coerceIn(-2.5, 2.5)
    fun ezAt(zz: Double): Double = when (val res = ElectrostaticsFieldEngine.chargedDiscOnAxisField(sigma, rDisc, zz)) {
      is EmResult.Ok -> res.value
      is EmResult.Err -> 0.0
    }
    val sheet = when (val res = ElectrostaticsFieldEngine.infiniteSheetFieldMagnitude(sigma)) {
      is EmResult.Ok -> res.value
      is EmResult.Err -> 0.0
    }
    val ez = ezAt(z)
    val ratio = if (abs(sheet) > 1e-18) abs(ez / sheet) else 0.0
    val zs = List(51) { i -> -2.5 + i * 0.1 }
    return DiscFieldSnapshot(
      surfaceDensityCPerM2 = sigma,
      radiusM = rDisc,
      zM = z,
      ezVPerM = ez,
      infiniteSheetLimitVPerM = sheet,
      ratioToSheet = ratio,
      profileZM = zs,
      profileEz = zs.map(::ezAt),
    )
  }

  // E25 — Electric field due to an infinite plane sheet
  fun evaluatePlaneSheetField(
    sigmaNcPerM2: Double,
    zM: Double,
    relativePermittivity: Double = 1.0,
  ): PlaneSheetFieldSnapshot {
    val sigma = sigmaNcPerM2.coerceIn(-60.0, 60.0) * 1e-9
    val z = zM.coerceIn(-2.5, 2.5)
    val er = relativePermittivity.coerceIn(1.0, 20.0)
    val eMagSigned = when (val res = ElectrostaticsFieldEngine.infiniteSheetFieldMagnitude(sigma, er)) {
      is EmResult.Ok -> res.value
      is EmResult.Err -> 0.0
    }
    val ez = when {
      z > 0.0 -> eMagSigned
      z < 0.0 -> -eMagSigned
      else -> 0.0
    }
    val zs = List(51) { i -> -2.5 + i * 0.1 }
    val prof = zs.map { zz ->
      when {
        zz > 0.0 -> eMagSigned
        zz < 0.0 -> -eMagSigned
        else -> 0.0
      }
    }
    return PlaneSheetFieldSnapshot(
      surfaceDensityCPerM2 = sigma,
      zM = z,
      relativePermittivity = er,
      ezVPerM = ez,
      fieldMagnitudeVPerM = abs(eMagSigned),
      profileZM = zs,
      profileEz = prof,
    )
  }

  // E26 — Electric field due to continuous distributions (normalized comparison)
  fun evaluateContinuousComparison(
    activeKind: DistributionKind,
    totalChargeNc: Double,
    scaleM: Double,
    zM: Double,
  ): ContinuousComparisonSnapshot {
    val q = totalChargeNc.coerceIn(1.0, 50.0) * 1e-9
    val r = scaleM.coerceIn(0.25, 2.0)
    val z = zM.coerceIn(0.15, 2.5)
    val lambda = q / (2.0 * r)
    val sigma = q / (PI * r * r)
    fun lineAt(zz: Double): Double = when (
      val res = ElectrostaticsFieldEngine.lineChargeField1D(-r, r, Vec3(0.0, zz, 0.0), { lambda }, absTol = 1e-5, relTol = 1e-6)
    ) {
      is EmResult.Ok -> abs(res.value.y)
      is EmResult.Err -> 0.0
    }
    fun ringAt(zz: Double): Double = when (val res = ElectrostaticsFieldEngine.chargedRingOnAxisField(q, r, zz)) {
      is EmResult.Ok -> abs(res.value)
      is EmResult.Err -> 0.0
    }
    fun discAt(zz: Double): Double = when (val res = ElectrostaticsFieldEngine.chargedDiscOnAxisField(sigma, r, zz)) {
      is EmResult.Ok -> abs(res.value)
      is EmResult.Err -> 0.0
    }
    val sheet = when (val res = ElectrostaticsFieldEngine.infiniteSheetFieldMagnitude(sigma)) {
      is EmResult.Ok -> abs(res.value)
      is EmResult.Err -> 0.0
    }
    val zs = List(25) { i -> 0.15 + i * (2.35 / 24.0) }
    return ContinuousComparisonSnapshot(
      activeKind = activeKind,
      zM = z,
      finiteLineE = lineAt(z),
      ringE = ringAt(z),
      discE = discAt(z),
      sheetE = sheet,
      profileZM = zs,
      lineCurve = zs.map(::lineAt),
      ringCurve = zs.map(::ringAt),
      discCurve = zs.map(::discAt),
      sheetCurve = zs.map { sheet },
    )
  }

  // E27 — Electric field lines (bounded RK2 streamline tracer in 2D z=0 plane)
  fun evaluateFieldLines(
    preset: FieldLinePreset,
    chargeScaleNc: Double,
    probeXM: Double,
    probeYM: Double,
  ): FieldLinesSnapshot {
    val q = chargeScaleNc.coerceIn(1.0, 25.0) * 1e-9
    val charges = when (preset) {
      FieldLinePreset.DIPOLE -> listOf(
        PointCharge3D(+q, Vec3(-0.45, 0.0, 0.0)),
        PointCharge3D(-q, Vec3(+0.45, 0.0, 0.0)),
      )
      FieldLinePreset.MONOPOLE -> listOf(
        PointCharge3D(+q, Vec3.ZERO),
      )
      FieldLinePreset.LIKE_PAIR -> listOf(
        PointCharge3D(+q, Vec3(-0.45, 0.0, 0.0)),
        PointCharge3D(+q, Vec3(+0.45, 0.0, 0.0)),
      )
    }

    fun fieldUnit(x: Double, y: Double): Pair<Double, Double>? {
      val e = when (val res = ElectrostaticsFieldEngine.electricFieldAt(charges, Vec3(x, y, 0.0), minDistanceM = 0.04)) {
        is EmResult.Ok -> res.value
        is EmResult.Err -> return null
      }
      val m = sqrt(e.x * e.x + e.y * e.y)
      if (!m.isFinite() || m < 1e-6) return null
      return (e.x / m) to (e.y / m)
    }

    val lines = mutableListOf<List<Pair<Double, Double>>>()
    val seedCount = 10
    val stepDs = 0.045
    val maxSteps = 95
    val bound = 1.45
    charges.filter { it.chargeC > 0.0 }.forEach { src ->
      for (k in 0 until seedCount) {
        val ang = 2.0 * PI * k / seedCount + 0.12
        var x = src.positionM.x + 0.09 * cos(ang)
        var y = src.positionM.y + 0.09 * sin(ang)
        val pts = mutableListOf(x to y)
        for (s in 0 until maxSteps) {
          val u1 = fieldUnit(x, y) ?: break
          val mx = x + 0.5 * stepDs * u1.first
          val my = y + 0.5 * stepDs * u1.second
          val u2 = fieldUnit(mx, my) ?: break
          val nx = x + stepDs * u2.first
          val ny = y + stepDs * u2.second
          if (abs(nx) > bound || abs(ny) > bound) break
          // Stop if entering a negative sink charge core
          val nearSink = charges.any { c ->
            c.chargeC < 0.0 && sqrt((nx - c.positionM.x) * (nx - c.positionM.x) + (ny - c.positionM.y) * (ny - c.positionM.y)) < 0.08
          }
          pts.add(nx to ny)
          if (nearSink) break
          x = nx
          y = ny
        }
        if (pts.size >= 2) lines.add(pts)
      }
    }

    val vectors = mutableListOf<Pair<Pair<Double, Double>, Pair<Double, Double>>>()
    for (gx in -3..3) {
      for (gy in -2..2) {
        val x = gx * 0.35
        val y = gy * 0.38
        val tooClose = charges.any { c ->
          sqrt((x - c.positionM.x) * (x - c.positionM.x) + (y - c.positionM.y) * (y - c.positionM.y)) < 0.16
        }
        if (!tooClose) {
          fieldUnit(x, y)?.let { u -> vectors.add((x to y) to u) }
        }
      }
    }

    val px = probeXM.coerceIn(-1.2, 1.2)
    val py = probeYM.coerceIn(-0.9, 0.9)
    val pField = when (val res = ElectrostaticsFieldEngine.electricFieldAt(charges, Vec3(px, py, 0.0), minDistanceM = 0.06)) {
      is EmResult.Ok -> res.value
      is EmResult.Err -> Vec3.ZERO
    }
    return FieldLinesSnapshot(
      preset = preset,
      charges = charges,
      streamlines = lines,
      sampleVectors = vectors,
      probePosM = px to py,
      probeFieldVPerM = pField,
    )
  }

  // E28 — Electric flux Φ_E = E · A = E A cos θ
  fun evaluateElectricFlux(
    fieldVPerM: Double,
    areaM2: Double,
    angleDeg: Double,
  ): ElectricFluxSnapshot {
    val e = fieldVPerM.coerceIn(0.0, 2000.0)
    val a = areaM2.coerceIn(0.1, 4.0)
    val deg = angleDeg.coerceIn(0.0, 180.0)
    val theta = Math.toRadians(deg)
    val analytic = e * a * cos(theta)
    // Numerical verification via 8x8 uniform patch summation on planar surface
    val n = 8
    val da = a / (n * n)
    var patchSum = 0.0
    val eVec = Vec3(e, 0.0, 0.0)
    val nHat = Vec3(cos(theta), sin(theta), 0.0)
    repeat(n * n) {
      patchSum += eVec.dot(nHat) * da
    }
    val angles = List(37) { i -> i * 5.0 }
    val curve = angles.map { d -> e * a * cos(Math.toRadians(d)) }
    return ElectricFluxSnapshot(
      fieldMagnitudeVPerM = e,
      areaM2 = a,
      angleDeg = deg,
      analyticFluxNm2PerC = analytic,
      patchSumFluxNm2PerC = patchSum,
      residualNm2PerC = patchSum - analytic,
      anglesDeg = angles,
      fluxCurve = curve,
    )
  }

  // E29 — Gauss's law: ∮ E · dA = Q_enc / (ε₀ ε_r)
  fun evaluateGaussLaw(
    enclosedChargeNc: Double,
    outsideChargeNc: Double,
    sphereRadiusM: Double,
    relativePermittivity: Double = 1.0,
  ): GaussLawSnapshot {
    val qEnc = enclosedChargeNc.coerceIn(-40.0, 40.0) * 1e-9
    val qOut = outsideChargeNc.coerceIn(-40.0, 40.0) * 1e-9
    val rSphere = sphereRadiusM.coerceIn(0.3, 2.0)
    val er = relativePermittivity.coerceIn(1.0, 20.0)
    val analyticFlux = when (val res = ElectrostaticsFieldEngine.gaussFlux(qEnc, er)) {
      is EmResult.Ok -> res.value
      is EmResult.Err -> 0.0
    }
    // Midpoint spherical quadrature verifying both enclosed charge and zero flux from outside charge
    val charges = listOf(
      PointCharge3D(qEnc, Vec3(0.08 * rSphere, -0.05 * rSphere, 0.0)),
      PointCharge3D(qOut, Vec3(rSphere + 0.65, 0.0, 0.0)),
    )
    val nTheta = 24
    val nPhi = 36
    val dTheta = PI / nTheta
    val dPhi = (2.0 * PI) / nPhi
    var numFlux = 0.0
    for (it in 0 until nTheta) {
      val theta = (it + 0.5) * dTheta
      val sinT = sin(theta)
      val cosT = cos(theta)
      val da = rSphere * rSphere * sinT * dTheta * dPhi
      for (ip in 0 until nPhi) {
        val phi = (ip + 0.5) * dPhi
        val nHat = Vec3(sinT * cos(phi), sinT * sin(phi), cosT)
        val pt = nHat * rSphere
        val eVec = when (val res = ElectrostaticsFieldEngine.electricFieldAt(charges, pt, er)) {
          is EmResult.Ok -> res.value
          is EmResult.Err -> Vec3.ZERO
        }
        numFlux += eVec.dot(nHat) * da
      }
    }
    val errPct = if (abs(analyticFlux) > 1e-12) abs(numFlux - analyticFlux) / abs(analyticFlux) * 100.0 else abs(numFlux)
    val eSphere = when (
      val res = ElectrostaticsFieldEngine.uniformSphereFieldMagnitude(qEnc, rSphere, rSphere, isHollowShell = false, relativePermittivity = er)
    ) {
      is EmResult.Ok -> abs(res.value)
      is EmResult.Err -> 0.0
    }
    val ratios = List(33) { i -> i * 0.1 } // 0 .. 3.2 R
    val prof = ratios.map { ratio ->
      when (
        val res = ElectrostaticsFieldEngine.uniformSphereFieldMagnitude(
          totalChargeC = qEnc,
          sphereRadiusM = rSphere,
          rM = ratio * rSphere,
          isHollowShell = false,
          relativePermittivity = er,
        )
      ) {
        is EmResult.Ok -> abs(res.value)
        is EmResult.Err -> 0.0
      }
    }
    return GaussLawSnapshot(
      enclosedChargeC = qEnc,
      outsideChargeC = qOut,
      sphereRadiusM = rSphere,
      relativePermittivity = er,
      analyticFluxNm2PerC = analyticFlux,
      numericalIntegralFluxNm2PerC = numFlux,
      relativeErrorPercent = errPct,
      fieldOnSphereVPerM = eSphere,
      solidSphereProfileR = ratios,
      solidSphereE = prof,
    )
  }
}
