package com.example.physics.electromagnetism

import com.example.physics.foundations.PhysicalConstants
import com.example.physics.math.Quadrature
import com.example.physics.math.QuadratureResult
import com.example.physics.math.Vec3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure Kotlin/JVM facade for CI-18 Electrostatics concepts `E30–E43` and `E45`
 * (`E44` remains reused unchanged in the Electromagnetism particle sandbox).
 *
 * Strictly reuses [ElectrostaticsFieldEngine], [PhysicalConstants], [Quadrature], and [Vec3].
 */
object ElectrostaticsGaussPotentialFacade {

  enum class GaussSymmetry(val label: String, val gaussianSurface: String) {
    SPHERICAL("Spherical", "Concentric sphere (A = 4πr²)"),
    CYLINDRICAL("Cylindrical", "Coaxial cylinder (A = 2πrL)"),
    PLANAR("Planar", "Gaussian pillbox (A = 2A_cap)"),
  }

  enum class SphereProfile(val label: String) {
    SOLID_UNIFORM("Solid uniform"),
    HOLLOW_SHELL("Hollow shell"),
    LINEAR_RADIAL("Non-uniform ρ∝r"),
  }

  enum class PlaneConfig(val label: String) {
    SINGLE_SHEET("Single sheet"),
    CONDUCTING_SLAB("Conducting slab"),
    OPPOSITE_SHEETS("Opposite pair (+σ, −σ)"),
    SAME_SHEETS("Same pair (+σ, +σ)"),
  }

  enum class PotentialDistKind(val label: String) {
    RING("Charged ring"),
    DISC("Charged disc"),
    FINITE_LINE("Finite line"),
  }

  data class GaussApplicationSnapshot(
    val symmetry: GaussSymmetry,
    val sourceMagnitude: Double,
    val distanceM: Double,
    val relativePermittivity: Double,
    val enclosedChargeC: Double,
    val gaussianAreaM2: Double,
    val totalFluxNm2PerC: Double,
    val fieldMagnitudeVPerM: Double,
    val curveDistM: List<Double>,
    val curveE: List<Double>,
  )

  data class SphericalDistSnapshot(
    val profile: SphereProfile,
    val totalChargeC: Double,
    val radiusM: Double,
    val rM: Double,
    val fieldVPerM: Double,
    val potentialV: Double,
    val surfaceFieldVPerM: Double,
    val surfacePotentialV: Double,
    val curveRByR: List<Double>,
    val curveE: List<Double>,
    val curveV: List<Double>,
  )

  data class CylindricalDistSnapshot(
    val isHollowConductor: Boolean,
    val linearDensityCPerM: Double,
    val radiusM: Double,
    val rM: Double,
    val fieldVPerM: Double,
    val surfaceFieldVPerM: Double,
    val deltaVFromSurfaceV: Double,
    val curveRByR: List<Double>,
    val curveE: List<Double>,
  )

  data class PlaneDistSnapshot(
    val config: PlaneConfig,
    val sigmaCPerM2: Double,
    val halfGapM: Double,
    val probeZM: Double,
    val ezAtProbeVPerM: Double,
    val eLeftVPerM: Double,
    val eMidVPerM: Double,
    val eRightVPerM: Double,
    val curveZM: List<Double>,
    val curveEz: List<Double>,
  )

  data class PotentialPointSnapshot(
    val sourceChargeC: Double,
    val distanceM: Double,
    val referenceRM: Double,
    val potentialV: Double,
    val fieldVPerM: Double,
    val curveRM: List<Double>,
    val curveV: List<Double>,
  )

  data class PotentialDiffEnergySnapshot(
    val sourceChargeC: Double,
    val testChargeC: Double,
    val rAM: Double,
    val rBM: Double,
    val vAV: Double,
    val vBV: Double,
    val deltaVV: Double,
    val uAJ: Double,
    val uBJ: Double,
    val workByFieldJ: Double,
    val workByExternalAgentJ: Double,
  )

  data class MultiChargePotentialSnapshot(
    val charges: List<PointCharge3D>,
    val probeM: Vec3,
    val potentialV: Double,
    val electricFieldVPerM: Vec3,
    val lineX: List<Double>,
    val lineV: List<Double>,
  )

  data class ContinuousPotentialSnapshot(
    val kind: PotentialDistKind,
    val totalChargeC: Double,
    val scaleM: Double,
    val zM: Double,
    val potentialV: Double,
    val ezFromAnalyticOrQuadVPerM: Double,
    val pointChargeLimitV: Double,
    val profileZM: List<Double>,
    val profileV: List<Double>,
  )

  data class DipolePotentialSnapshot(
    val chargeC: Double,
    val separationM: Double,
    val rOverD: Double,
    val angleDeg: Double,
    val exactPotentialV: Double,
    val farFieldPotentialV: Double,
    val relativeErrorPercent: Double,
    val curveRByD: List<Double>,
    val curveExact: List<Double>,
    val curveFar: List<Double>,
  )

  data class EquipotentialGridSnapshot(
    val nx: Int,
    val ny: Int,
    val minX: Double,
    val maxX: Double,
    val minY: Double,
    val maxY: Double,
    val charges: List<PointCharge3D>,
    val potentialGrid: DoubleArray,
    val vMinClamped: Double,
    val vMaxClamped: Double,
  )

  data class FieldPotentialGradientSnapshot(
    val sourceChargeC: Double,
    val probeM: Vec3,
    val analyticEVPerM: Vec3,
    val numericGradEVPerM: Vec3,
    val relativeErrorPercent: Double,
    val curveX: List<Double>,
    val curveV: List<Double>,
    val curveEx: List<Double>,
  )

  data class SystemEnergySnapshot(
    val charges: List<PointCharge3D>,
    val pairCount: Int,
    val pairEnergiesJ: List<Double>,
    val totalEnergyJ: Double,
    val isBoundSystem: Boolean,
  )

  // E30 — Applications of Gauss's law
  fun evaluateGaussApplication(
    symmetry: GaussSymmetry,
    sourceNc: Double,
    distanceM: Double,
    relativePermittivity: Double = 1.0,
  ): GaussApplicationSnapshot {
    val qSrc = sourceNc.coerceIn(-50.0, 50.0) * 1e-9
    val r = distanceM.coerceIn(0.2, 2.5)
    val er = relativePermittivity.coerceIn(1.0, 12.0)
    val area: Double
    val eMag: Double
    val qEnc: Double
    val curveR = List(30) { i -> 0.2 + i * (2.3 / 29.0) }
    val curveE: List<Double>
    when (symmetry) {
      GaussSymmetry.SPHERICAL -> {
        qEnc = qSrc
        area = 4.0 * PI * r * r
        eMag = when (val res = ElectrostaticsFieldEngine.uniformSphereFieldMagnitude(qSrc, 0.05, r, false, er)) {
          is EmResult.Ok -> res.value
          is EmResult.Err -> 0.0
        }
        curveE = curveR.map { d ->
          when (val res = ElectrostaticsFieldEngine.uniformSphereFieldMagnitude(qSrc, 0.05, d, false, er)) {
            is EmResult.Ok -> abs(res.value)
            is EmResult.Err -> 0.0
          }
        }
      }
      GaussSymmetry.CYLINDRICAL -> {
        // Per unit length L = 1 m
        qEnc = qSrc
        area = 2.0 * PI * r * 1.0
        eMag = when (val res = ElectrostaticsFieldEngine.infiniteLineFieldMagnitude(qSrc, r, er)) {
          is EmResult.Ok -> res.value
          is EmResult.Err -> 0.0
        }
        curveE = curveR.map { d ->
          when (val res = ElectrostaticsFieldEngine.infiniteLineFieldMagnitude(qSrc, d, er)) {
            is EmResult.Ok -> abs(res.value)
            is EmResult.Err -> 0.0
          }
        }
      }
      GaussSymmetry.PLANAR -> {
        // Per unit pillbox cap area A_cap = 1 m^2
        qEnc = qSrc
        area = 2.0
        eMag = when (val res = ElectrostaticsFieldEngine.infiniteSheetFieldMagnitude(qSrc, er)) {
          is EmResult.Ok -> res.value
          is EmResult.Err -> 0.0
        }
        curveE = curveR.map { abs(eMag) }
      }
    }
    val flux = when (val res = ElectrostaticsFieldEngine.gaussFlux(qEnc, er)) {
      is EmResult.Ok -> res.value
      is EmResult.Err -> 0.0
    }
    return GaussApplicationSnapshot(
      symmetry = symmetry,
      sourceMagnitude = qSrc,
      distanceM = r,
      relativePermittivity = er,
      enclosedChargeC = qEnc,
      gaussianAreaM2 = area,
      totalFluxNm2PerC = flux,
      fieldMagnitudeVPerM = eMag,
      curveDistM = curveR,
      curveE = curveE,
    )
  }

  // E31 — Spherical charge distributions (solid uniform, hollow shell, non-uniform rho = rho0 * r / R)
  fun evaluateSphericalDistribution(
    profile: SphereProfile,
    totalChargeNc: Double,
    radiusM: Double,
    rOverR: Double,
  ): SphericalDistSnapshot {
    val q = totalChargeNc.coerceIn(-40.0, 40.0) * 1e-9
    val capR = radiusM.coerceIn(0.2, 2.0)
    val ratio = rOverR.coerceIn(0.05, 3.0)
    val r = ratio * capR
    val k = PhysicalConstants.COULOMB_CONSTANT_KE

    fun eAt(rad: Double): Double = when (profile) {
      SphereProfile.SOLID_UNIFORM -> when (val res = ElectrostaticsFieldEngine.uniformSphereFieldMagnitude(q, capR, rad, false)) {
        is EmResult.Ok -> res.value
        is EmResult.Err -> 0.0
      }
      SphereProfile.HOLLOW_SHELL -> when (val res = ElectrostaticsFieldEngine.uniformSphereFieldMagnitude(q, capR, rad, true)) {
        is EmResult.Ok -> res.value
        is EmResult.Err -> 0.0
      }
      SphereProfile.LINEAR_RADIAL -> {
        // rho(r) = rho0 (r/R), Q_enc(r) = Q (r/R)^4 -> E = kQ r^2 / R^4 inside, kQ/r^2 outside
        if (rad >= capR) k * q / (rad * rad)
        else k * q * (rad * rad) / (capR * capR * capR * capR)
      }
    }

    fun vAt(rad: Double): Double = when (profile) {
      SphereProfile.SOLID_UNIFORM -> {
        if (rad >= capR) k * q / rad
        else (k * q / (2.0 * capR)) * (3.0 - (rad * rad) / (capR * capR))
      }
      SphereProfile.HOLLOW_SHELL -> {
        if (rad >= capR) k * q / rad else k * q / capR
      }
      SphereProfile.LINEAR_RADIAL -> {
        // Integral from r to R of kQ u^2/R^4 du = (kQ/(3R))(1 - (r/R)^3) + kQ/R
        if (rad >= capR) k * q / rad
        else (k * q / (3.0 * capR)) * (4.0 - (rad * rad * rad) / (capR * capR * capR))
      }
    }

    val ratios = List(41) { i -> i * 0.075 } // 0 .. 3.0 R
    return SphericalDistSnapshot(
      profile = profile,
      totalChargeC = q,
      radiusM = capR,
      rM = r,
      fieldVPerM = eAt(r),
      potentialV = vAt(r),
      surfaceFieldVPerM = eAt(capR),
      surfacePotentialV = vAt(capR),
      curveRByR = ratios,
      curveE = ratios.map { eAt(it * capR) },
      curveV = ratios.map { vAt(it * capR) },
    )
  }

  // E32 — Cylindrical charge distributions
  fun evaluateCylindricalDistribution(
    isHollowConductor: Boolean,
    lambdaNcPerM: Double,
    radiusM: Double,
    rOverR: Double,
  ): CylindricalDistSnapshot {
    val lambda = lambdaNcPerM.coerceIn(-40.0, 40.0) * 1e-9
    val capR = radiusM.coerceIn(0.1, 1.5)
    val ratio = rOverR.coerceIn(0.05, 3.5)
    val r = ratio * capR
    val eps0 = PhysicalConstants.VACUUM_PERMITTIVITY_EPS0
    val eSurf = lambda / (2.0 * PI * eps0 * capR)

    fun eAt(rad: Double): Double = when {
      rad >= capR -> when (val res = ElectrostaticsFieldEngine.infiniteLineFieldMagnitude(lambda, rad)) {
        is EmResult.Ok -> res.value
        is EmResult.Err -> 0.0
      }
      isHollowConductor -> 0.0
      else -> lambda * rad / (2.0 * PI * eps0 * capR * capR)
    }

    // V(r) - V(R)
    val dv = when {
      r >= capR -> -(lambda / (2.0 * PI * eps0)) * ln(r / capR)
      isHollowConductor -> 0.0
      else -> (lambda / (4.0 * PI * eps0)) * (1.0 - (r * r) / (capR * capR))
    }

    val ratios = List(41) { i -> 0.05 + i * (3.45 / 40.0) }
    return CylindricalDistSnapshot(
      isHollowConductor = isHollowConductor,
      linearDensityCPerM = lambda,
      radiusM = capR,
      rM = r,
      fieldVPerM = eAt(r),
      surfaceFieldVPerM = eSurf,
      deltaVFromSurfaceV = dv,
      curveRByR = ratios,
      curveE = ratios.map { eAt(it * capR) },
    )
  }

  // E33 — Infinite plane charge distributions
  fun evaluatePlaneDistribution(
    config: PlaneConfig,
    sigmaNcPerM2: Double,
    halfGapM: Double,
    probeZM: Double,
  ): PlaneDistSnapshot {
    val sigma = sigmaNcPerM2.coerceIn(-50.0, 50.0) * 1e-9
    val gap = halfGapM.coerceIn(0.2, 1.2)
    val z = probeZM.coerceIn(-2.0, 2.0)
    val eSheet = when (val res = ElectrostaticsFieldEngine.infiniteSheetFieldMagnitude(sigma)) {
      is EmResult.Ok -> res.value
      is EmResult.Err -> 0.0
    }
    fun ezAt(zz: Double): Double = when (config) {
      PlaneConfig.SINGLE_SHEET -> when {
        zz > 0.0 -> eSheet
        zz < 0.0 -> -eSheet
        else -> 0.0
      }
      PlaneConfig.CONDUCTING_SLAB -> when {
        zz > gap -> 2.0 * eSheet
        zz < -gap -> -2.0 * eSheet
        else -> 0.0
      }
      PlaneConfig.OPPOSITE_SHEETS -> when {
        zz > -gap && zz < gap -> 2.0 * eSheet
        else -> 0.0
      }
      PlaneConfig.SAME_SHEETS -> when {
        zz > gap -> 2.0 * eSheet
        zz < -gap -> -2.0 * eSheet
        else -> 0.0
      }
    }
    val zs = List(61) { i -> -2.0 + i * (4.0 / 60.0) }
    return PlaneDistSnapshot(
      config = config,
      sigmaCPerM2 = sigma,
      halfGapM = gap,
      probeZM = z,
      ezAtProbeVPerM = ezAt(z),
      eLeftVPerM = ezAt(-gap - 0.5),
      eMidVPerM = ezAt(0.0),
      eRightVPerM = ezAt(gap + 0.5),
      curveZM = zs,
      curveEz = zs.map(::ezAt),
    )
  }

  // E34 & E37 — Electric potential & point-charge potential
  fun evaluatePointPotential(
    sourceNc: Double,
    distanceM: Double,
    referenceRM: Double? = null,
  ): PotentialPointSnapshot {
    val q = sourceNc.coerceIn(-40.0, 40.0) * 1e-9
    val r = distanceM.coerceIn(0.2, 2.5)
    val charges = listOf(PointCharge3D(q, Vec3.ZERO))
    val vInf = when (val res = ElectrostaticsFieldEngine.electricPotentialAt(charges, Vec3(r, 0.0, 0.0))) {
      is EmResult.Ok -> res.value
      is EmResult.Err -> 0.0
    }
    val vRef = referenceRM?.let { rr ->
      when (val res = ElectrostaticsFieldEngine.electricPotentialAt(charges, Vec3(rr.coerceIn(0.5, 5.0), 0.0, 0.0))) {
        is EmResult.Ok -> res.value
        is EmResult.Err -> 0.0
      }
    } ?: 0.0
    val eMag = when (val res = ElectrostaticsFieldEngine.electricFieldAt(charges, Vec3(r, 0.0, 0.0))) {
      is EmResult.Ok -> res.value.x
      is EmResult.Err -> 0.0
    }
    val rs = List(36) { i -> 0.2 + i * (2.3 / 35.0) }
    val vs = rs.map { dist ->
      when (val res = ElectrostaticsFieldEngine.electricPotentialAt(charges, Vec3(dist, 0.0, 0.0))) {
        is EmResult.Ok -> res.value - vRef
        is EmResult.Err -> 0.0
      }
    }
    return PotentialPointSnapshot(
      sourceChargeC = q,
      distanceM = r,
      referenceRM = referenceRM ?: Double.POSITIVE_INFINITY,
      potentialV = vInf - vRef,
      fieldVPerM = eMag,
      curveRM = rs,
      curveV = vs,
    )
  }

  // E35, E36, E43 — Potential difference, potential energy & work
  fun evaluatePotentialDiffAndWork(
    sourceNc: Double,
    testChargeNc: Double,
    rAM: Double,
    rBM: Double,
  ): PotentialDiffEnergySnapshot {
    val qSrc = sourceNc.coerceIn(-40.0, 40.0) * 1e-9
    val qTest = testChargeNc.coerceIn(-20.0, 20.0) * 1e-9
    val a = rAM.coerceIn(0.2, 2.5)
    val b = rBM.coerceIn(0.2, 2.5)
    val charges = listOf(PointCharge3D(qSrc, Vec3.ZERO))
    val vA = when (val res = ElectrostaticsFieldEngine.electricPotentialAt(charges, Vec3(a, 0.0, 0.0))) {
      is EmResult.Ok -> res.value
      is EmResult.Err -> 0.0
    }
    val vB = when (val res = ElectrostaticsFieldEngine.electricPotentialAt(charges, Vec3(b, 0.0, 0.0))) {
      is EmResult.Ok -> res.value
      is EmResult.Err -> 0.0
    }
    val wField = when (val res = ElectrostaticsFieldEngine.electrostaticWork(qTest, vA, vB)) {
      is EmResult.Ok -> res.value
      is EmResult.Err -> 0.0
    }
    return PotentialDiffEnergySnapshot(
      sourceChargeC = qSrc,
      testChargeC = qTest,
      rAM = a,
      rBM = b,
      vAV = vA,
      vBV = vB,
      deltaVV = vB - vA,
      uAJ = qTest * vA,
      uBJ = qTest * vB,
      workByFieldJ = wField,
      workByExternalAgentJ = -wField,
    )
  }

  // E38 — Potential due to multiple charges
  fun evaluateMultiChargePotential(
    q1Nc: Double,
    q2Nc: Double,
    q3Nc: Double,
    probeXM: Double,
  ): MultiChargePotentialSnapshot {
    val charges = listOf(
      PointCharge3D(q1Nc.coerceIn(-30.0, 30.0) * 1e-9, Vec3(-0.7, 0.0, 0.0)),
      PointCharge3D(q2Nc.coerceIn(-30.0, 30.0) * 1e-9, Vec3(0.7, 0.0, 0.0)),
      PointCharge3D(q3Nc.coerceIn(-30.0, 30.0) * 1e-9, Vec3(0.0, 0.6, 0.0)),
    )
    val obs = Vec3(probeXM.coerceIn(-1.4, 1.4), 0.2, 0.0)
    val v = when (val res = ElectrostaticsFieldEngine.electricPotentialAt(charges, obs, minDistanceM = 0.08)) {
      is EmResult.Ok -> res.value
      is EmResult.Err -> 0.0
    }
    val e = when (val res = ElectrostaticsFieldEngine.electricFieldAt(charges, obs, minDistanceM = 0.08)) {
      is EmResult.Ok -> res.value
      is EmResult.Err -> Vec3.ZERO
    }
    val xs = List(45) { i -> -1.4 + i * (2.8 / 44.0) }
    val vs = xs.map { xx ->
      when (val res = ElectrostaticsFieldEngine.electricPotentialAt(charges, Vec3(xx, 0.2, 0.0), minDistanceM = 0.12)) {
        is EmResult.Ok -> res.value.coerceIn(-2500.0, 2500.0)
        is EmResult.Err -> 0.0
      }
    }
    return MultiChargePotentialSnapshot(charges, obs, v, e, xs, vs)
  }

  // E39 — Potential due to continuous charge distributions
  fun evaluateContinuousPotential(
    kind: PotentialDistKind,
    totalChargeNc: Double,
    scaleM: Double,
    zM: Double,
  ): ContinuousPotentialSnapshot {
    val q = totalChargeNc.coerceIn(-40.0, 40.0) * 1e-9
    val r = scaleM.coerceIn(0.2, 2.0)
    val z = zM.coerceIn(0.15, 2.8)
    val k = PhysicalConstants.COULOMB_CONSTANT_KE
    val eps0 = PhysicalConstants.VACUUM_PERMITTIVITY_EPS0
    val sigma = q / (PI * r * r)
    val lambda = q / (2.0 * r)

    fun vAt(zz: Double): Double = when (kind) {
      PotentialDistKind.RING -> k * q / sqrt(r * r + zz * zz)
      PotentialDistKind.DISC -> (sigma / (2.0 * eps0)) * (sqrt(r * r + zz * zz) - abs(zz))
      PotentialDistKind.FINITE_LINE -> {
        when (val res = Quadrature.adaptiveSimpson(
          f = { x -> k * lambda / sqrt(x * x + zz * zz) },
          a = -r,
          b = r,
          absTol = 1e-5,
          relTol = 1e-6,
        )) {
          is QuadratureResult.Succeeded -> res.value
          is QuadratureResult.Failed -> 0.0
        }
      }
    }

    val ez = when (kind) {
      PotentialDistKind.RING -> when (val res = ElectrostaticsFieldEngine.chargedRingOnAxisField(q, r, z)) {
        is EmResult.Ok -> res.value
        is EmResult.Err -> 0.0
      }
      PotentialDistKind.DISC -> when (val res = ElectrostaticsFieldEngine.chargedDiscOnAxisField(sigma, r, z)) {
        is EmResult.Ok -> res.value
        is EmResult.Err -> 0.0
      }
      PotentialDistKind.FINITE_LINE -> when (val res = ElectrostaticsFieldEngine.lineChargeField1D(-r, r, Vec3(0.0, z, 0.0), { lambda }, absTol = 1e-5, relTol = 1e-6)) {
        is EmResult.Ok -> res.value.y
        is EmResult.Err -> 0.0
      }
    }

    val zs = List(31) { i -> 0.15 + i * (2.65 / 30.0) }
    return ContinuousPotentialSnapshot(
      kind = kind,
      totalChargeC = q,
      scaleM = r,
      zM = z,
      potentialV = vAt(z),
      ezFromAnalyticOrQuadVPerM = ez,
      pointChargeLimitV = k * q / z,
      profileZM = zs,
      profileV = zs.map(::vAt),
    )
  }

  // E40 — Potential due to an electric dipole
  fun evaluateDipolePotential(
    chargeNc: Double,
    separationCm: Double,
    rOverD: Double,
    angleDeg: Double,
  ): DipolePotentialSnapshot {
    val q = chargeNc.coerceIn(1.0, 35.0) * 1e-9
    val d = separationCm.coerceIn(2.0, 30.0) * 1e-2
    val ratio = rOverD.coerceIn(1.2, 8.0)
    val theta = Math.toRadians(angleDeg.coerceIn(0.0, 180.0))
    val charges = listOf(
      PointCharge3D(q, Vec3(0.5 * d, 0.0, 0.0)),
      PointCharge3D(-q, Vec3(-0.5 * d, 0.0, 0.0)),
    )
    val dipole = ElectricDipole3D(Vec3(q * d, 0.0, 0.0), Vec3.ZERO)
    fun exactAt(rr: Double): Double = when (
      val res = ElectrostaticsFieldEngine.electricPotentialAt(charges, Vec3(rr * cos(theta), rr * sin(theta), 0.0))
    ) {
      is EmResult.Ok -> res.value
      is EmResult.Err -> 0.0
    }
    fun farAt(rr: Double): Double = when (
      val res = ElectrostaticsFieldEngine.dipolePotential(dipole, Vec3(rr * cos(theta), rr * sin(theta), 0.0))
    ) {
      is EmResult.Ok -> res.value
      is EmResult.Err -> 0.0
    }
    val ex = exactAt(ratio * d)
    val fa = farAt(ratio * d)
    val errPct = if (abs(ex) > 1e-9) abs(fa - ex) / abs(ex) * 100.0 else 0.0
    val ratios = List(31) { i -> 1.2 + i * (6.8 / 30.0) }
    return DipolePotentialSnapshot(
      chargeC = q,
      separationM = d,
      rOverD = ratio,
      angleDeg = angleDeg,
      exactPotentialV = ex,
      farFieldPotentialV = fa,
      relativeErrorPercent = errPct,
      curveRByD = ratios,
      curveExact = ratios.map { exactAt(it * d) },
      curveFar = ratios.map { farAt(it * d) },
    )
  }

  // E41 — Equipotential surfaces (2D dipole or monopole slice)
  fun evaluateEquipotentialGrid(isDipole: Boolean, chargeNc: Double): EquipotentialGridSnapshot {
    val q = chargeNc.coerceIn(1.0, 25.0) * 1e-9
    val charges = if (isDipole) {
      listOf(PointCharge3D(+q, Vec3(-0.45, 0.0, 0.0)), PointCharge3D(-q, Vec3(0.45, 0.0, 0.0)))
    } else {
      listOf(PointCharge3D(+q, Vec3.ZERO))
    }
    val nx = 26
    val ny = 20
    val minX = -1.2
    val maxX = 1.2
    val minY = -0.9
    val maxY = 0.9
    val grid = DoubleArray(nx * ny)
    val clamp = 1000.0
    var vMin = Double.POSITIVE_INFINITY
    var vMax = Double.NEGATIVE_INFINITY
    for (iy in 0 until ny) {
      val y = minY + iy * (maxY - minY) / (ny - 1)
      for (ix in 0 until nx) {
        val x = minX + ix * (maxX - minX) / (nx - 1)
        val v = when (val res = ElectrostaticsFieldEngine.electricPotentialAt(charges, Vec3(x, y, 0.0), minDistanceM = 0.14)) {
          is EmResult.Ok -> res.value.coerceIn(-clamp, clamp)
          is EmResult.Err -> 0.0
        }
        grid[iy * nx + ix] = v
        if (v < vMin) vMin = v
        if (v > vMax) vMax = v
      }
    }
    return EquipotentialGridSnapshot(nx, ny, minX, maxX, minY, maxY, charges, grid, vMin, vMax)
  }

  // E42 — Relationship between electric field and potential (E = -∇V)
  fun evaluateFieldPotentialRelation(sourceNc: Double, xM: Double): FieldPotentialGradientSnapshot {
    val q = sourceNc.coerceIn(-40.0, 40.0) * 1e-9
    val x = max(0.2, abs(xM.coerceIn(0.2, 2.4)))
    val charges = listOf(PointCharge3D(q, Vec3.ZERO))
    val obs = Vec3(x, 0.0, 0.0)
    val eAnalytic = when (val res = ElectrostaticsFieldEngine.electricFieldAt(charges, obs)) {
      is EmResult.Ok -> res.value
      is EmResult.Err -> Vec3.ZERO
    }
    val eNumeric = when (
      val res = ElectrostaticsFieldEngine.fieldFromPotentialGradient(obs, stepM = 1e-4) { pt ->
        when (val v = ElectrostaticsFieldEngine.electricPotentialAt(charges, pt)) {
          is EmResult.Ok -> v.value
          is EmResult.Err -> 0.0
        }
      }
    ) {
      is EmResult.Ok -> res.value
      is EmResult.Err -> Vec3.ZERO
    }
    val errPct = if (eAnalytic.magnitude() > 1e-12) {
      (eNumeric - eAnalytic).magnitude() / eAnalytic.magnitude() * 100.0
    } else 0.0
    val xs = List(30) { i -> 0.25 + i * (2.15 / 29.0) }
    return FieldPotentialGradientSnapshot(
      sourceChargeC = q,
      probeM = obs,
      analyticEVPerM = eAnalytic,
      numericGradEVPerM = eNumeric,
      relativeErrorPercent = errPct,
      curveX = xs,
      curveV = xs.map { xx ->
        when (val v = ElectrostaticsFieldEngine.electricPotentialAt(charges, Vec3(xx, 0.0, 0.0))) {
          is EmResult.Ok -> v.value
          is EmResult.Err -> 0.0
        }
      },
      curveEx = xs.map { xx ->
        when (val e = ElectrostaticsFieldEngine.electricFieldAt(charges, Vec3(xx, 0.0, 0.0))) {
          is EmResult.Ok -> e.value.x
          is EmResult.Err -> 0.0
        }
      },
    )
  }

  // E45 — Electrostatic potential energy of charge systems (pairwise without double-counting)
  fun evaluateSystemEnergy(q1Nc: Double, q2Nc: Double, q3Nc: Double, sideM: Double): SystemEnergySnapshot {
    val s = sideM.coerceIn(0.2, 2.0)
    val charges = listOf(
      PointCharge3D(q1Nc.coerceIn(-30.0, 30.0) * 1e-9, Vec3(-0.5 * s, 0.0, 0.0)),
      PointCharge3D(q2Nc.coerceIn(-30.0, 30.0) * 1e-9, Vec3(0.5 * s, 0.0, 0.0)),
      PointCharge3D(q3Nc.coerceIn(-30.0, 30.0) * 1e-9, Vec3(0.0, s * sqrt(3.0) * 0.5, 0.0)),
    )
    val k = PhysicalConstants.COULOMB_CONSTANT_KE
    val pairEnergies = mutableListOf<Double>()
    for (i in charges.indices) {
      for (j in i + 1 until charges.size) {
        val r = (charges[j].positionM - charges[i].positionM).magnitude()
        pairEnergies.add(k * charges[i].chargeC * charges[j].chargeC / r)
      }
    }
    val total = when (val res = ElectrostaticsFieldEngine.systemPotentialEnergy(charges)) {
      is EmResult.Ok -> res.value
      is EmResult.Err -> pairEnergies.sum()
    }
    return SystemEnergySnapshot(
      charges = charges,
      pairCount = pairEnergies.size,
      pairEnergiesJ = pairEnergies,
      totalEnergyJ = total,
      isBoundSystem = total < 0.0,
    )
  }
}
