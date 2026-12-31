package com.example.physics.electromagnetism

import com.example.physics.foundations.BoundarySpec2D
import com.example.physics.foundations.Grid2D
import com.example.physics.foundations.IterativeSolverConfig
import com.example.physics.foundations.PhysicalConstants
import com.example.physics.math.Vec3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.pow

/**
 * Pure Kotlin/JVM facade for CI-18 Electrostatics concepts `E46–E59` (Group E-D first 14 concepts:
 * conductors, shielding, induction, dielectrics, polarization, susceptibility, permittivity,
 * and capacitance through series networks).
 *
 * Strictly reuses [ElectrostaticsFieldEngine] (including EF-5 `solvePoisson2D`) and [PhysicalConstants].
 */
object ElectrostaticsConductorsCapsFacade {

  enum class DielectricMaterial(val label: String, val epsR: Double, val note: String) {
    VACUUM("Vacuum", 1.0, "Reference free space (χ_e = 0)."),
    AIR("Dry air", 1.0006, "Weakly polarizable gas at 1 atm."),
    TEFLON("PTFE / Teflon", 2.1, "Nonpolar low-loss polymer."),
    POLYETHYLENE("Polyethylene", 2.3, "Nonpolar insulator used in coax cables."),
    GLASS("Soda-lime glass", 6.0, "Typical ionic/electronic polarizable solid."),
    MICA("Mica", 7.0, "High-breakdown layered mineral dielectric."),
    WATER("Deionized water", 80.1, "Strong polar molecules (static low-frequency value)."),
  }

  data class ConductorDistributionSnapshot(
    val totalChargeC: Double,
    val r1M: Double,
    val r2M: Double,
    val q1C: Double,
    val q2C: Double,
    val sigma1CPerM2: Double,
    val sigma2CPerM2: Double,
    val e1SurfaceVPerM: Double,
    val e2SurfaceVPerM: Double,
    val sigmaRatio: Double,
    val commonPotentialV: Double,
  )

  data class ShieldingCavitySnapshot(
    val wallPotentialV: Double,
    val gridNx: Int,
    val gridNy: Int,
    val centerPotentialV: Double,
    val maxInteriorDeviationV: Double,
    val maxInteriorFieldVPerM: Double,
    val iterations: Int,
    val potentialGrid: DoubleArray,
    val leakageFractionEstimate: Double,
  )

  data class GroundedPlaneInductionSnapshot(
    val chargeC: Double,
    val heightM: Double,
    val imageChargeResult: ImageChargeResult,
    val radialPosM: List<Double>,
    val sigmaInducedCPerM2: List<Double>,
  )

  data class DielectricSnapshot(
    val material: DielectricMaterial,
    val appliedFieldVPerM: Double,
    val response: DielectricResponseResult,
    val boundSurfaceChargeCPerM2: Double,
    val reducedFieldInSlabVPerM: Double,
    val curveEVPerM: List<Double>,
    val curveP: List<Double>,
    val curveD: List<Double>,
  )

  data class CapacitanceBasicsSnapshot(
    val areaM2: Double,
    val separationM: Double,
    val relativePermittivity: Double,
    val voltageV: Double,
    val capacitanceF: Double,
    val chargeC: Double,
    val energyJ: Double,
    val sweepVoltagesV: List<Double>,
    val sweepChargesC: List<Double>,
  )

  data class CylindricalCapSnapshot(
    val innerRadiusM: Double,
    val outerRadiusM: Double,
    val lengthM: Double,
    val relativePermittivity: Double,
    val voltageV: Double,
    val result: CapacitorResult,
    val profileRM: List<Double>,
    val profileE: List<Double>,
  )

  data class SphericalCapSnapshot(
    val innerRadiusM: Double,
    val outerRadiusM: Double,
    val relativePermittivity: Double,
    val voltageV: Double,
    val result: CapacitorResult,
    val isolatedInnerSphereF: Double,
  )

  data class SeriesCapsSnapshot(
    val capacitancesF: DoubleArray,
    val totalVoltageV: Double,
    val equivalentF: Double,
    val commonChargeC: Double,
    val voltagesV: DoubleArray,
    val energiesJ: DoubleArray,
    val totalEnergyJ: Double,
    val energyFromEqJ: Double,
  )

  // E46 & E47 — Conductors in equilibrium & curvature-driven surface charge distribution
  fun evaluateConductorDistribution(totalChargeNc: Double, r1Cm: Double, r2Cm: Double): ConductorDistributionSnapshot {
    val qTot = totalChargeNc.coerceIn(-50.0, 50.0) * 1e-9
    val r1 = r1Cm.coerceIn(1.0, 20.0) * 1e-2
    val r2 = r2Cm.coerceIn(1.0, 20.0) * 1e-2
    val q1 = qTot * (r1 / (r1 + r2))
    val q2 = qTot * (r2 / (r1 + r2))
    val eps0 = PhysicalConstants.VACUUM_PERMITTIVITY_EPS0
    val sigma1 = q1 / (4.0 * PI * r1 * r1)
    val sigma2 = q2 / (4.0 * PI * r2 * r2)
    val vCommon = PhysicalConstants.COULOMB_CONSTANT_KE * qTot / (r1 + r2)
    val ratio = if (abs(sigma2) > 1e-18) abs(sigma1 / sigma2) else 1.0
    return ConductorDistributionSnapshot(
      totalChargeC = qTot,
      r1M = r1,
      r2M = r2,
      q1C = q1,
      q2C = q2,
      sigma1CPerM2 = sigma1,
      sigma2CPerM2 = sigma2,
      e1SurfaceVPerM = sigma1 / eps0,
      e2SurfaceVPerM = sigma2 / eps0,
      sigmaRatio = ratio,
      commonPotentialV = vCommon,
    )
  }

  // E48 & E49 — Electrostatic shielding & Faraday cage (via EF-5 Poisson2DSolver)
  fun evaluateShieldingCavity(wallPotentialV: Double, apertureFraction: Double = 0.0): ShieldingCavitySnapshot {
    val vWall = wallPotentialV.coerceIn(-200.0, 200.0)
    val ap = apertureFraction.coerceIn(0.0, 0.5)
    val n = 15
    val grid = Grid2D(nx = n, ny = n, dx = 0.1, dy = 0.1)
    val boundaries = BoundarySpec2D.allDirichlet(vWall)
    val sol = ElectrostaticsFieldEngine.solvePoisson2D(
      grid = grid,
      boundaries = boundaries,
      chargeDensityCPerM3 = { _, _ -> 0.0 },
      relativePermittivity = 1.0,
      solverConfig = IterativeSolverConfig(absTol = 1e-9, relTol = 1e-9, maxIterations = 2000),
    )
    return when (sol) {
      is EmResult.Ok -> {
        val bvp = sol.value
        val phi = bvp.copyPotential()
        val ex = bvp.copyEx()
        val ey = bvp.copyEy()
        var maxDev = 0.0
        var maxE = 0.0
        for (iy in 1 until n - 1) {
          for (ix in 1 until n - 1) {
            val idx = grid.index(ix, iy)
            maxDev = max(maxDev, abs(phi[idx] - vWall))
            maxE = max(maxE, kotlin.math.sqrt(ex[idx] * ex[idx] + ey[idx] * ey[idx]))
          }
        }
        // Illustrative exponential aperture attenuation heuristic for open-mesh Faraday cages
        val leakage = if (ap <= 0.001) 0.0 else (ap * ap * 0.85).coerceIn(0.0, 0.25)
        ShieldingCavitySnapshot(
          wallPotentialV = vWall,
          gridNx = n,
          gridNy = n,
          centerPotentialV = bvp.potentialAt(n / 2, n / 2),
          maxInteriorDeviationV = maxDev,
          maxInteriorFieldVPerM = maxE,
          iterations = bvp.iterations,
          potentialGrid = phi,
          leakageFractionEstimate = leakage,
        )
      }
      is EmResult.Err -> ShieldingCavitySnapshot(vWall, n, n, vWall, 0.0, 0.0, 0, DoubleArray(n * n) { vWall }, 0.0)
    }
  }

  // E50 — Electrostatic induction near a grounded conducting plane (method of images)
  fun evaluateGroundedPlaneInduction(chargeNc: Double, heightM: Double): GroundedPlaneInductionSnapshot {
    val q = chargeNc.coerceIn(-40.0, 40.0) * 1e-9
    val d = heightM.coerceIn(0.2, 2.0)
    val res = when (
      val r = ElectrostaticsFieldEngine.imageChargeGroundedPlane(
        charge = PointCharge3D(q, Vec3(0.0, d, 0.0)),
        planePointM = Vec3.ZERO,
        planeUnitNormal = Vec3.UNIT_Y,
      )
    ) {
      is EmResult.Ok -> r.value
      is EmResult.Err -> ImageChargeResult(-q, Vec3(0.0, -d, 0.0), Vec3.ZERO, -q)
    }
    val rs = List(31) { i -> -1.5 + i * 0.1 }
    val sigmas = rs.map { x -> -q * d / (2.0 * PI * (x * x + d * d).pow(1.5)) }
    return GroundedPlaneInductionSnapshot(q, d, res, rs, sigmas)
  }

  // E51, E52, E53, E54 — Dielectric materials, polarization, susceptibility & permittivity
  fun evaluateDielectric(material: DielectricMaterial, appliedFieldVPerM: Double): DielectricSnapshot {
    val eApp = appliedFieldVPerM.coerceIn(0.0, 5000.0)
    val eInSlab = eApp / material.epsR
    val resp = when (val r = ElectrostaticsFieldEngine.dielectricResponse(Vec3(eInSlab, 0.0, 0.0), material.epsR)) {
      is EmResult.Ok -> r.value
      is EmResult.Err -> DielectricResponseResult(Vec3.ZERO, material.epsR, material.epsR - 1.0, PhysicalConstants.VACUUM_PERMITTIVITY_EPS0 * material.epsR, Vec3.ZERO, Vec3.ZERO, 0.0, null)
    }
    val es = List(25) { i -> i * (5000.0 / 24.0) }
    val eps0 = PhysicalConstants.VACUUM_PERMITTIVITY_EPS0
    return DielectricSnapshot(
      material = material,
      appliedFieldVPerM = eApp,
      response = resp,
      boundSurfaceChargeCPerM2 = resp.polarizationCPerM2.x,
      reducedFieldInSlabVPerM = eInSlab,
      curveEVPerM = es,
      curveP = es.map { eps0 * (material.epsR - 1.0) * it },
      curveD = es.map { eps0 * material.epsR * it },
    )
  }

  // E55 & E56 — Capacitance & Parallel-plate capacitors
  fun evaluateParallelPlate(
    areaCm2: Double,
    separationMm: Double,
    relativePermittivity: Double,
    voltageV: Double,
  ): CapacitanceBasicsSnapshot {
    val area = areaCm2.coerceIn(10.0, 2000.0) * 1e-4
    val d = separationMm.coerceIn(0.2, 20.0) * 1e-3
    val er = relativePermittivity.coerceIn(1.0, 20.0)
    val v = voltageV.coerceIn(0.0, 200.0)
    val cap = when (val r = ElectrostaticsFieldEngine.parallelPlateCapacitor(area, d, er, v)) {
      is EmResult.Ok -> r.value
      is EmResult.Err -> CapacitorResult(0.0, 0.0, v, 0.0)
    }
    val vs = List(21) { i -> i * 10.0 }
    return CapacitanceBasicsSnapshot(
      areaM2 = area,
      separationM = d,
      relativePermittivity = er,
      voltageV = v,
      capacitanceF = cap.capacitanceF,
      chargeC = cap.chargeC ?: (cap.capacitanceF * v),
      energyJ = cap.energyJ ?: (0.5 * cap.capacitanceF * v * v),
      sweepVoltagesV = vs,
      sweepChargesC = vs.map { cap.capacitanceF * it },
    )
  }

  // E57 — Cylindrical (coaxial) capacitor
  fun evaluateCylindricalCap(
    innerMm: Double,
    outerMm: Double,
    lengthM: Double,
    relativePermittivity: Double,
    voltageV: Double,
  ): CylindricalCapSnapshot {
    val a = innerMm.coerceIn(1.0, 15.0) * 1e-3
    val b = max(outerMm * 1e-3, a + 2e-3).coerceAtMost(60e-3)
    val l = lengthM.coerceIn(0.1, 3.0)
    val er = relativePermittivity.coerceIn(1.0, 15.0)
    val v = voltageV.coerceIn(0.0, 200.0)
    val res = when (val r = ElectrostaticsFieldEngine.cylindricalCapacitor(a, b, l, er, v)) {
      is EmResult.Ok -> r.value
      is EmResult.Err -> CapacitorResult(0.0, 0.0, v, 0.0)
    }
    val lnBA = kotlin.math.ln(b / a)
    val rs = List(31) { i -> a + i * (b - a) / 30.0 }
    return CylindricalCapSnapshot(
      innerRadiusM = a,
      outerRadiusM = b,
      lengthM = l,
      relativePermittivity = er,
      voltageV = v,
      result = res,
      profileRM = rs,
      profileE = rs.map { rad -> v / (rad * lnBA) },
    )
  }

  // E58 — Spherical capacitor (+ isolated-sphere limit)
  fun evaluateSphericalCap(
    innerCm: Double,
    outerCm: Double,
    relativePermittivity: Double,
    voltageV: Double,
  ): SphericalCapSnapshot {
    val a = innerCm.coerceIn(1.0, 15.0) * 1e-2
    val b = max(outerCm * 1e-2, a + 1e-2).coerceAtMost(40e-2)
    val er = relativePermittivity.coerceIn(1.0, 15.0)
    val v = voltageV.coerceIn(0.0, 200.0)
    val res = when (val r = ElectrostaticsFieldEngine.sphericalCapacitor(a, b, er, v)) {
      is EmResult.Ok -> r.value
      is EmResult.Err -> CapacitorResult(0.0, 0.0, v, 0.0)
    }
    val isolated = 4.0 * PI * PhysicalConstants.VACUUM_PERMITTIVITY_EPS0 * er * a
    return SphericalCapSnapshot(a, b, er, v, res, isolated)
  }

  // E59 — Capacitors in series
  fun evaluateSeriesCapacitors(
    c1Uf: Double,
    c2Uf: Double,
    c3Uf: Double,
    totalVoltageV: Double,
  ): SeriesCapsSnapshot {
    val caps = doubleArrayOf(
      c1Uf.coerceIn(0.5, 50.0) * 1e-6,
      c2Uf.coerceIn(0.5, 50.0) * 1e-6,
      c3Uf.coerceIn(0.5, 50.0) * 1e-6,
    )
    val vTot = totalVoltageV.coerceIn(0.0, 100.0)
    val cEq = when (val r = ElectrostaticsFieldEngine.capacitorsSeries(caps)) {
      is EmResult.Ok -> r.value
      is EmResult.Err -> 0.0
    }
    val q = cEq * vTot
    val vs = DoubleArray(caps.size) { i -> q / caps[i] }
    val es = DoubleArray(caps.size) { i -> 0.5 * caps[i] * vs[i] * vs[i] }
    return SeriesCapsSnapshot(
      capacitancesF = caps,
      totalVoltageV = vTot,
      equivalentF = cEq,
      commonChargeC = q,
      voltagesV = vs,
      energiesJ = es,
      totalEnergyJ = es.sum(),
      energyFromEqJ = 0.5 * cEq * vTot * vTot,
    )
  }
}
