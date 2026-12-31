package com.example.physics.electromagnetism

import com.example.physics.foundations.BoundaryCondition2D
import com.example.physics.foundations.BoundarySpec2D
import com.example.physics.foundations.Grid2D
import com.example.physics.foundations.PhysicalConstants
import com.example.physics.math.DenseMatrix
import com.example.physics.math.LinearAlgebraResult
import com.example.physics.math.LuDecomposition
import com.example.physics.math.Vec3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure Kotlin/JVM physics facade for CI-19 Electrostatics Completion (`E60–E77`).
 *
 * Reuses [ElectrostaticsFieldEngine], [PhysicalConstants], [Grid2D], [BoundarySpec2D],
 * [DenseMatrix], and [LuDecomposition]. Contains a genuine lightweight 2D P1 linear
 * triangular finite-element solver for `E77` (not a finite-difference proxy).
 */
object ElectrostaticsAdvancedFacade {

  enum class DielectricMode(val label: String) {
    FIXED_VOLTAGE("Fixed V (connected)"),
    FIXED_CHARGE("Fixed Q (isolated)"),
  }

  enum class BreakdownMaterial(
    val label: String,
    val relativePermittivity: Double,
    val nominalStrengthVPerM: Double,
  ) {
    DRY_AIR("Dry air", 1.0006, 3.0e6),
    GLASS("Glass", 5.0, 1.2e7),
    POLYETHYLENE("Polyethylene", 2.3, 2.0e7),
    TEFLON("Teflon (PTFE)", 2.1, 6.0e7),
    MICA("Mica", 6.0, 1.0e8),
  }

  enum class ImageGeometry(val label: String) {
    GROUNDED_PLANE("Grounded plane"),
    GROUNDED_SPHERE("Grounded sphere"),
  }

  enum class QuadrupoleLayout(val label: String) {
    LINEAR("Linear (+q, −2q, +q)"),
    SQUARE("Square (+q, −q, +q, −q)"),
  }

  enum class FemBenchmark(val label: String) {
    LINEAR_PATCH("Linear patch test"),
    SINUSOIDAL("sin(πx)sin(πy)"),
    PARALLEL_PLATE("Parallel plate"),
  }

  enum class EnergyMinScenario(val label: String) {
    FREE_CHARGE_1D("1D equilibrium charge"),
    CHARGE_SHARING("Two-cap charge share"),
  }

  // E60 — Capacitors in parallel
  data class ParallelCapsResult(
    val c1F: Double,
    val c2F: Double,
    val c3F: Double,
    val cEqF: Double,
    val voltageV: Double,
    val q1C: Double,
    val q2C: Double,
    val q3C: Double,
    val qTotalC: Double,
    val u1J: Double,
    val u2J: Double,
    val u3J: Double,
    val uSumJ: Double,
    val uEqJ: Double,
    val energyBalanceResidualJ: Double,
  )

  fun evaluateParallelCapacitors(
    c1Uf: Double,
    c2Uf: Double,
    c3Uf: Double,
    voltageV: Double,
  ): ParallelCapsResult {
    val c1 = c1Uf.coerceIn(0.5, 50.0) * 1e-6
    val c2 = c2Uf.coerceIn(0.5, 50.0) * 1e-6
    val c3 = c3Uf.coerceIn(0.5, 50.0) * 1e-6
    val v = voltageV.coerceIn(1.0, 200.0)
    val cEq = (ElectrostaticsFieldEngine.capacitorsParallel(doubleArrayOf(c1, c2, c3)) as EmResult.Ok).value
    val q1 = c1 * v
    val q2 = c2 * v
    val q3 = c3 * v
    val u1 = 0.5 * c1 * v * v
    val u2 = 0.5 * c2 * v * v
    val u3 = 0.5 * c3 * v * v
    val uSum = u1 + u2 + u3
    val uEq = 0.5 * cEq * v * v
    return ParallelCapsResult(
      c1F = c1,
      c2F = c2,
      c3F = c3,
      cEqF = cEq,
      voltageV = v,
      q1C = q1,
      q2C = q2,
      q3C = q3,
      qTotalC = q1 + q2 + q3,
      u1J = u1,
      u2J = u2,
      u3J = u3,
      uSumJ = uSum,
      uEqJ = uEq,
      energyBalanceResidualJ = abs(uSum - uEq),
    )
  }

  // E61 — Capacitors with dielectrics (full, partial insertion, and multilayer series)
  data class DielectricCapResult(
    val cVacF: Double,
    val cPartialF: Double,
    val cFullF: Double,
    val cSeriesTwoLayerF: Double,
    val voltageBeforeV: Double,
    val voltageAfterV: Double,
    val chargeBeforeC: Double,
    val chargeAfterC: Double,
    val fieldBeforeVPerM: Double,
    val fieldAfterVPerM: Double,
    val energyBeforeJ: Double,
    val energyAfterJ: Double,
    val insertionFraction: Double,
    val relativePermittivity: Double,
    val mode: DielectricMode,
  )

  fun evaluateDielectricCapacitor(
    areaCm2: Double,
    sepMm: Double,
    epsR: Double,
    voltageV: Double,
    insertionFraction: Double,
    mode: DielectricMode,
  ): DielectricCapResult {
    val area = areaCm2.coerceIn(10.0, 2000.0) * 1e-4
    val d = sepMm.coerceIn(0.2, 20.0) * 1e-3
    val er = epsR.coerceIn(1.0, 12.0)
    val f = insertionFraction.coerceIn(0.0, 1.0)
    val v0 = voltageV.coerceIn(1.0, 500.0)

    val vac = (ElectrostaticsFieldEngine.parallelPlateCapacitor(area, d, 1.0, v0) as EmResult.Ok).value
    val cVac = vac.capacitanceF
    val cFull = cVac * er
    // Parallel split for partial slab insertion covering fraction f of plate area
    val cPartial = cVac * ((1.0 - f) + f * er)
    // Multilayer series split (half air, half dielectric)
    val cSeries = (ElectrostaticsFieldEngine.multilayerParallelPlateCapacitor(
      area,
      listOf((d * 0.5) to 1.0, (d * 0.5) to er),
    ) as EmResult.Ok).value

    val q0 = cVac * v0
    val u0 = 0.5 * cVac * v0 * v0
    val e0 = v0 / d

    val qAfter: Double
    val vAfter: Double
    val uAfter: Double
    val eAfter: Double
    if (mode == DielectricMode.FIXED_VOLTAGE) {
      vAfter = v0
      qAfter = cPartial * v0
      uAfter = 0.5 * cPartial * v0 * v0
      eAfter = v0 / d
    } else {
      qAfter = q0
      vAfter = q0 / cPartial
      uAfter = 0.5 * q0 * q0 / cPartial
      eAfter = vAfter / d
    }

    return DielectricCapResult(
      cVacF = cVac,
      cPartialF = cPartial,
      cFullF = cFull,
      cSeriesTwoLayerF = cSeries,
      voltageBeforeV = v0,
      voltageAfterV = vAfter,
      chargeBeforeC = q0,
      chargeAfterC = qAfter,
      fieldBeforeVPerM = e0,
      fieldAfterVPerM = eAfter,
      energyBeforeJ = u0,
      energyAfterJ = uAfter,
      insertionFraction = f,
      relativePermittivity = er,
      mode = mode,
    )
  }

  // E62 — Energy stored in capacitors (3-way algebraic cross-check)
  data class CapEnergyResult(
    val capacitanceF: Double,
    val voltageV: Double,
    val chargeC: Double,
    val uFromCV2J: Double,
    val uFromQ2Over2CJ: Double,
    val uFromQVOver2J: Double,
    val maxDiscrepancyJ: Double,
  )

  fun evaluateCapEnergy(capacitanceUf: Double, voltageV: Double): CapEnergyResult {
    val c = capacitanceUf.coerceIn(0.5, 100.0) * 1e-6
    val v = voltageV.coerceIn(1.0, 200.0)
    val q = c * v
    val u1 = 0.5 * c * v * v
    val u2 = (q * q) / (2.0 * c)
    val u3 = 0.5 * q * v
    val diff = max(abs(u1 - u2), abs(u1 - u3))
    return CapEnergyResult(c, v, q, u1, u2, u3, diff)
  }

  // E63 — Energy density of electric fields
  data class EnergyDensityResult(
    val electricFieldVPerM: Double,
    val energyDensityJPerM3: Double,
    val volumeM3: Double,
    val totalEnergyJ: Double,
    val relativePermittivity: Double,
  )

  fun evaluateEnergyDensity(
    areaCm2: Double,
    sepMm: Double,
    voltageV: Double,
    epsR: Double,
  ): EnergyDensityResult {
    val area = areaCm2.coerceIn(10.0, 2000.0) * 1e-4
    val d = sepMm.coerceIn(0.2, 20.0) * 1e-3
    val er = epsR.coerceIn(1.0, 12.0)
    val v = voltageV.coerceIn(1.0, 500.0)
    val cap = (ElectrostaticsFieldEngine.parallelPlateCapacitor(area, d, er, v) as EmResult.Ok).value
    val eMag = cap.electricFieldVPerM ?: (v / d)
    val uDen = cap.energyDensityJPerM3 ?: 0.0
    val vol = area * d
    return EnergyDensityResult(
      electricFieldVPerM = eMag,
      energyDensityJPerM3 = uDen,
      volumeM3 = vol,
      totalEnergyJ = uDen * vol,
      relativePermittivity = er,
    )
  }

  // E64 — Electrostatic breakdown
  data class BreakdownResult(
    val material: BreakdownMaterial,
    val gapMm: Double,
    val appliedVoltageV: Double,
    val electricFieldVPerM: Double,
    val breakdownVoltageV: Double,
    val utilizationRatio: Double,
    val safetyFactor: Double,
    val breakdownExceeded: Boolean,
  )

  fun evaluateBreakdown(
    material: BreakdownMaterial,
    gapMm: Double,
    voltageKv: Double,
  ): BreakdownResult {
    val d = gapMm.coerceIn(0.1, 10.0) * 1e-3
    val v = voltageKv.coerceIn(0.5, 100.0) * 1e3
    val cap = (ElectrostaticsFieldEngine.parallelPlateCapacitor(
      plateAreaM2 = 0.01,
      separationM = d,
      relativePermittivity = material.relativePermittivity,
      voltageV = v,
      breakdownStrengthVPerM = material.nominalStrengthVPerM,
    ) as EmResult.Ok).value
    val e = cap.electricFieldVPerM ?: (v / d)
    val vBreak = material.nominalStrengthVPerM * d
    val ratio = e / material.nominalStrengthVPerM
    val safety = if (e > 0.0) material.nominalStrengthVPerM / e else Double.POSITIVE_INFINITY
    return BreakdownResult(
      material = material,
      gapMm = d * 1e3,
      appliedVoltageV = v,
      electricFieldVPerM = e,
      breakdownVoltageV = vBreak,
      utilizationRatio = ratio,
      safetyFactor = safety,
      breakdownExceeded = cap.breakdownExceeded ?: (e > material.nominalStrengthVPerM),
    )
  }

  // E65 — Method of images (plane & sphere)
  data class ImageResult(
    val geometry: ImageGeometry,
    val realChargeC: Double,
    val realPosX: Double,
    val imageChargeC: Double,
    val imagePosX: Double,
    val forceOnRealN: Double,
    val maxSurfacePotentialErrorV: Double,
    val samplePotentialsV: DoubleArray,
  )

  fun evaluateMethodOfImages(
    geometry: ImageGeometry,
    chargeNc: Double,
    distanceM: Double,
    sphereRadiusM: Double,
  ): ImageResult {
    val q = chargeNc.coerceIn(-40.0, 40.0).let { if (abs(it) < 0.5) 1.0 else it } * 1e-9
    val rSphere = sphereRadiusM.coerceIn(0.15, 0.7)
    val d = if (geometry == ImageGeometry.GROUNDED_SPHERE) {
      distanceM.coerceIn(rSphere + 0.15, 2.0)
    } else {
      distanceM.coerceIn(0.2, 2.0)
    }
    val real = PointCharge3D(q, Vec3(d, 0.0, 0.0))
    val res = if (geometry == ImageGeometry.GROUNDED_PLANE) {
      (ElectrostaticsFieldEngine.imageChargeGroundedPlane(real, Vec3.ZERO, Vec3(1.0, 0.0, 0.0)) as EmResult.Ok).value
    } else {
      (ElectrostaticsFieldEngine.imageChargeGroundedSphere(real, Vec3.ZERO, rSphere) as EmResult.Ok).value
    }
    val k = PhysicalConstants.COULOMB_CONSTANT_KE
    val qImg = res.imageChargeC
    val posImg = res.imagePositionM
    var maxErr = 0.0
    val samples = DoubleArray(11)
    for (i in 0..10) {
      val pt = if (geometry == ImageGeometry.GROUNDED_PLANE) {
        Vec3(0.0, -1.0 + 0.2 * i, 0.0)
      } else {
        val theta = PI * i / 10.0
        Vec3(rSphere * cos(theta), rSphere * sin(theta), 0.0)
      }
      val r1 = (pt - real.positionM).magnitude()
      val r2 = (pt - posImg).magnitude()
      val vSurf = k * (q / r1 + qImg / r2)
      samples[i] = vSurf
      maxErr = max(maxErr, abs(vSurf))
    }
    return ImageResult(
      geometry = geometry,
      realChargeC = q,
      realPosX = d,
      imageChargeC = qImg,
      imagePosX = posImg.x,
      forceOnRealN = res.forceOnRealChargeN.x,
      maxSurfacePotentialErrorV = maxErr,
      samplePotentialsV = samples,
    )
  }

  // E66 — Boundary conditions for electric fields
  data class BoundaryDemoResult(
    val result: ElectrostaticBoundaryResult,
    val theta1Deg: Double,
    val theta2Deg: Double,
    val epsR1: Double,
    val epsR2: Double,
    val sigmaFreeNcPerM2: Double,
  )

  fun evaluateBoundaryConditions(
    e1MagVPerM: Double,
    theta1Deg: Double,
    epsR1: Double,
    epsR2: Double,
    sigmaFreeNcPerM2: Double,
  ): BoundaryDemoResult {
    val e1Mag = e1MagVPerM.coerceIn(100.0, 5000.0)
    val er1 = epsR1.coerceIn(1.0, 10.0)
    val er2 = epsR2.coerceIn(1.0, 10.0)
    val th1Rad = Math.toRadians(theta1Deg.coerceIn(5.0, 80.0))
    val sigmaF = sigmaFreeNcPerM2.coerceIn(-20.0, 20.0) * 1e-9
    val eps0 = PhysicalConstants.VACUUM_PERMITTIVITY_EPS0

    val e1t = e1Mag * sin(th1Rad)
    val e1n = e1Mag * cos(th1Rad)
    val e2t = e1t // E_2t = E_1t
    val e2n = (eps0 * er1 * e1n + sigmaF) / (eps0 * er2) // D_2n - D_1n = sigma_free
    val theta2Deg = Math.toDegrees(kotlin.math.atan2(e2t, e2n))
    val e1 = Vec3(e1t, e1n, 0.0)
    val e2 = Vec3(e2t, e2n, 0.0)
    val verified = (ElectrostaticsFieldEngine.verifyBoundaryConditions(
      e1VPerM = e1,
      e2VPerM = e2,
      epsR1 = er1,
      epsR2 = er2,
      unitNormal1To2 = Vec3(0.0, 1.0, 0.0),
      freeSurfaceChargeCPerM2 = sigmaF,
    ) as EmResult.Ok).value
    return BoundaryDemoResult(verified, theta1Deg, theta2Deg, er1, er2, sigmaFreeNcPerM2)
  }

  // E67, E68, E69, E75, E76 — 2D finite-difference Poisson/Laplace solver wrapper
  data class FdBvpSummary(
    val nx: Int,
    val ny: Int,
    val potentialGrid: DoubleArray,
    val exGrid: DoubleArray,
    val eyGrid: DoubleArray,
    val maxPotentialV: Double,
    val minPotentialV: Double,
    val centerPotentialV: Double,
    val maxResidual: Double,
    val iterations: Int,
    val energyPerMeterJPerM: Double,
    val analyticErrorMaxV: Double?,
  )

  fun solveFiniteDifferenceBvp(
    n: Int,
    topVoltageV: Double,
    chargeDensityNcPerM3: Double,
    epsR: Double = 1.0,
    isLaplace: Boolean = false,
  ): FdBvpSummary {
    val size = n.coerceIn(7, 25)
    val grid = Grid2D(nx = size, ny = size, dx = 1.0 / (size - 1), dy = 1.0 / (size - 1))
    val vTop = topVoltageV.coerceIn(0.0, 200.0)
    val rho = if (isLaplace) 0.0 else chargeDensityNcPerM3.coerceIn(-50.0, 50.0) * 1e-9
    val boundaries = BoundarySpec2D(
      left = BoundaryCondition2D.Dirichlet.constant(0.0),
      right = BoundaryCondition2D.Dirichlet.constant(0.0),
      bottom = BoundaryCondition2D.Dirichlet.constant(0.0),
      top = BoundaryCondition2D.Dirichlet.constant(vTop),
    )
    val sol = (ElectrostaticsFieldEngine.solvePoisson2D(
      grid = grid,
      boundaries = boundaries,
      chargeDensityCPerM3 = { _, _ -> rho },
      relativePermittivity = epsR.coerceIn(1.0, 12.0),
    ) as EmResult.Ok).value
    val pot = sol.copyPotential()
    val minV = pot.minOrNull() ?: 0.0
    val maxV = pot.maxOrNull() ?: 0.0
    val mid = size / 2
    val centerV = sol.potentialAt(mid, mid)
    return FdBvpSummary(
      nx = size,
      ny = size,
      potentialGrid = pot,
      exGrid = sol.copyEx(),
      eyGrid = sol.copyEy(),
      maxPotentialV = maxV,
      minPotentialV = minV,
      centerPotentialV = centerV,
      maxResidual = sol.maxDiscreteResidual,
      iterations = sol.iterations,
      energyPerMeterJPerM = sol.electrostaticEnergyPerMeterJPerM,
      analyticErrorMaxV = null,
    )
  }

  // E75/E76 manufactured sinusoidal benchmark for verifiable FD convergence
  fun solveFdManufacturedSinusoidal(n: Int): FdBvpSummary {
    val size = n.coerceIn(7, 25)
    val grid = Grid2D(nx = size, ny = size, dx = 1.0 / (size - 1), dy = 1.0 / (size - 1))
    val eps0 = PhysicalConstants.VACUUM_PERMITTIVITY_EPS0
    val boundaries = BoundarySpec2D.allDirichlet(0.0)
    val sol = (ElectrostaticsFieldEngine.solvePoisson2D(
      grid = grid,
      boundaries = boundaries,
      chargeDensityCPerM3 = { x, y -> 2.0 * PI * PI * eps0 * sin(PI * x) * sin(PI * y) },
      relativePermittivity = 1.0,
    ) as EmResult.Ok).value
    val pot = sol.copyPotential()
    var maxErr = 0.0
    for (iy in 0 until size) {
      val y = grid.yAt(iy)
      for (ix in 0 until size) {
        val x = grid.xAt(ix)
        val exact = sin(PI * x) * sin(PI * y)
        maxErr = max(maxErr, abs(sol.potentialAt(ix, iy) - exact))
      }
    }
    val mid = size / 2
    return FdBvpSummary(
      nx = size,
      ny = size,
      potentialGrid = pot,
      exGrid = sol.copyEx(),
      eyGrid = sol.copyEy(),
      maxPotentialV = pot.maxOrNull() ?: 0.0,
      minPotentialV = pot.minOrNull() ?: 0.0,
      centerPotentialV = sol.potentialAt(mid, mid),
      maxResidual = sol.maxDiscreteResidual,
      iterations = sol.iterations,
      energyPerMeterJPerM = sol.electrostaticEnergyPerMeterJPerM,
      analyticErrorMaxV = maxErr,
    )
  }

  // E69 — Uniqueness theorem verification
  data class UniquenessResult(
    val sameBoundaryMaxDiffV: Double,
    val differentBoundaryMaxDiffV: Double,
    val harmonicDiffMaxV: Double,
    val centerV1: Double,
    val centerV2: Double,
    val v1Grid: DoubleArray,
    val v2Grid: DoubleArray,
    val nx: Int,
  )

  fun verifyUniqueness(topVoltageV: Double, perturbedTopDeltaV: Double): UniquenessResult {
    val n = 13
    val runA = solveFiniteDifferenceBvp(n, topVoltageV, chargeDensityNcPerM3 = 10.0, isLaplace = false)
    val runB = solveFiniteDifferenceBvp(n, topVoltageV, chargeDensityNcPerM3 = 10.0, isLaplace = false)
    val runPerturbed = solveFiniteDifferenceBvp(n, topVoltageV + perturbedTopDeltaV, chargeDensityNcPerM3 = 10.0, isLaplace = false)
    var maxSame = 0.0
    var maxDiff = 0.0
    for (i in runA.potentialGrid.indices) {
      maxSame = max(maxSame, abs(runA.potentialGrid[i] - runB.potentialGrid[i]))
      maxDiff = max(maxDiff, abs(runPerturbed.potentialGrid[i] - runA.potentialGrid[i]))
    }
    // Difference ΔV = V_A − V_B solves Laplace with zero BCs
    val zeroLaplace = solveFiniteDifferenceBvp(n, 0.0, chargeDensityNcPerM3 = 0.0, isLaplace = true)
    val harmonicMax = zeroLaplace.potentialGrid.maxOfOrNull { abs(it) } ?: 0.0
    return UniquenessResult(
      sameBoundaryMaxDiffV = maxSame,
      differentBoundaryMaxDiffV = maxDiff,
      harmonicDiffMaxV = harmonicMax,
      centerV1 = runA.centerPotentialV,
      centerV2 = runPerturbed.centerPotentialV,
      v1Grid = runA.potentialGrid,
      v2Grid = runPerturbed.potentialGrid,
      nx = n,
    )
  }

  // E70 — Multipole expansion
  data class MultipoleDemoResult(
    val exactPotentialV: Double,
    val monopoleV: Double,
    val dipoleV: Double,
    val quadrupoleV: Double,
    val sum012V: Double,
    val monoDipErrorV: Double,
    val quadErrorV: Double,
    val rOverA: Double,
    val totalChargeC: Double,
    val dipoleMomentCm: Double,
  )

  fun evaluateMultipoleDemo(
    qNc: Double,
    spacingCm: Double,
    rOverA: Double,
    angleDeg: Double,
  ): MultipoleDemoResult {
    val q = qNc.coerceIn(1.0, 20.0) * 1e-9
    val a = spacingCm.coerceIn(2.0, 20.0) * 1e-2
    val ratio = rOverA.coerceIn(2.0, 12.0)
    val r = a * ratio
    val theta = Math.toRadians(angleDeg.coerceIn(0.0, 180.0))
    val obs = Vec3(r * cos(theta), r * sin(theta), 0.0)
    val charges = listOf(
      PointCharge3D(1.5 * q, Vec3(a, 0.0, 0.0)),
      PointCharge3D(-0.5 * q, Vec3(-a, 0.0, 0.0)),
    )
    val k = PhysicalConstants.COULOMB_CONSTANT_KE
    val exact = charges.sumOf { k * it.chargeC / (obs - it.positionM).magnitude() }
    val mp = (ElectrostaticsFieldEngine.multipoleExpansion(charges, obs) as EmResult.Ok).value
    val v01 = mp.monopolePotentialV + mp.dipolePotentialV
    val v012 = mp.totalPotentialV
    return MultipoleDemoResult(
      exactPotentialV = exact,
      monopoleV = mp.monopolePotentialV,
      dipoleV = mp.dipolePotentialV,
      quadrupoleV = mp.quadrupolePotentialV,
      sum012V = v012,
      monoDipErrorV = abs(exact - v01),
      quadErrorV = abs(exact - v012),
      rOverA = ratio,
      totalChargeC = mp.totalChargeC,
      dipoleMomentCm = mp.dipoleMomentCm.magnitude(),
    )
  }

  // E71 — Electric quadrupoles
  data class QuadrupoleResult(
    val layout: QuadrupoleLayout,
    val totalChargeC: Double,
    val dipoleMagnitudeCm: Double,
    val qzzCm2: Double,
    val potentialAtRV: Double,
    val potentialAt2RV: Double,
    val decayRatio: Double,
    val angleProfile: DoubleArray,
  )

  fun evaluateQuadrupole(
    layout: QuadrupoleLayout,
    qNc: Double,
    spacingCm: Double,
    obsDistanceM: Double,
    angleDeg: Double,
  ): QuadrupoleResult {
    val q = qNc.coerceIn(1.0, 20.0) * 1e-9
    val a = spacingCm.coerceIn(2.0, 15.0) * 1e-2
    val r = obsDistanceM.coerceIn(max(0.5, a * 3.0), 3.0)
    val charges = if (layout == QuadrupoleLayout.LINEAR) {
      listOf(
        PointCharge3D(q, Vec3(0.0, 0.0, a)),
        PointCharge3D(-2.0 * q, Vec3.ZERO),
        PointCharge3D(q, Vec3(0.0, 0.0, -a)),
      )
    } else {
      listOf(
        PointCharge3D(q, Vec3(a, a, 0.0)),
        PointCharge3D(-q, Vec3(-a, a, 0.0)),
        PointCharge3D(q, Vec3(-a, -a, 0.0)),
        PointCharge3D(-q, Vec3(a, -a, 0.0)),
      )
    }
    val th = Math.toRadians(angleDeg.coerceIn(0.0, 180.0))
    val obs1 = if (layout == QuadrupoleLayout.LINEAR) Vec3(r * sin(th), 0.0, r * cos(th)) else Vec3(r * cos(th), r * sin(th), 0.0)
    val obs2 = obs1 * 2.0
    val mp1 = (ElectrostaticsFieldEngine.multipoleExpansion(charges, obs1) as EmResult.Ok).value
    val mp2 = (ElectrostaticsFieldEngine.multipoleExpansion(charges, obs2) as EmResult.Ok).value
    val profile = DoubleArray(37) { i ->
      val phi = PI * i / 18.0
      val p = if (layout == QuadrupoleLayout.LINEAR) Vec3(r * sin(phi), 0.0, r * cos(phi)) else Vec3(r * cos(phi), r * sin(phi), 0.0)
      (ElectrostaticsFieldEngine.multipoleExpansion(charges, p) as EmResult.Ok).value.quadrupolePotentialV
    }
    val ratio = if (abs(mp2.quadrupolePotentialV) > 1e-18) abs(mp1.quadrupolePotentialV / mp2.quadrupolePotentialV) else 8.0
    val qDiag = if (layout == QuadrupoleLayout.LINEAR) mp1.quadrupoleTensorCm2[2][2] else mp1.quadrupoleTensorCm2[0][1]
    return QuadrupoleResult(
      layout = layout,
      totalChargeC = mp1.totalChargeC,
      dipoleMagnitudeCm = mp1.dipoleMomentCm.magnitude(),
      qzzCm2 = qDiag,
      potentialAtRV = mp1.quadrupolePotentialV,
      potentialAt2RV = mp2.quadrupolePotentialV,
      decayRatio = ratio,
      angleProfile = profile,
    )
  }

  // E72 & E73 — Forces on conductors & electrostatic pressure
  data class ConductorForcePressureResult(
    val electricFieldVPerM: Double,
    val sigmaCPerM2: Double,
    val pressurePa: Double,
    val pressureFromFieldPa: Double,
    val forceOnPlateN: Double,
    val plateAreaM2: Double,
    val capacitanceF: Double,
    val energyJ: Double,
  )

  fun evaluateConductorForceAndPressure(
    areaCm2: Double,
    sepMm: Double,
    voltageV: Double,
    epsR: Double,
  ): ConductorForcePressureResult {
    val area = areaCm2.coerceIn(10.0, 2000.0) * 1e-4
    val d = sepMm.coerceIn(0.2, 20.0) * 1e-3
    val er = epsR.coerceIn(1.0, 12.0)
    val v = voltageV.coerceIn(1.0, 500.0)
    val eps = PhysicalConstants.VACUUM_PERMITTIVITY_EPS0 * er
    val cap = (ElectrostaticsFieldEngine.parallelPlateCapacitor(area, d, er, v) as EmResult.Ok).value
    val e = v / d
    val sigma = eps * e
    val pSigma = (ElectrostaticsFieldEngine.conductorElectrostaticPressurePa(sigma, er) as EmResult.Ok).value
    val pField = 0.5 * eps * e * e
    val force = pSigma * area
    return ConductorForcePressureResult(
      electricFieldVPerM = e,
      sigmaCPerM2 = sigma,
      pressurePa = pSigma,
      pressureFromFieldPa = pField,
      forceOnPlateN = force,
      plateAreaM2 = area,
      capacitanceF = cap.capacitanceF,
      energyJ = cap.energyJ ?: 0.0,
    )
  }

  // E74 — Electrostatic energy minimization (golden-section search + exact cross-check)
  data class EnergyMinResult(
    val scenario: EnergyMinScenario,
    val optimalParam: Double,
    val exactParam: Double,
    val minEnergyJ: Double,
    val gradientResidual: Double,
    val iterations: Int,
    val curveX: DoubleArray,
    val curveU: DoubleArray,
  )

  fun evaluateEnergyMinimization(
    scenario: EnergyMinScenario,
    ratio: Double,
    qTotalNc: Double,
  ): EnergyMinResult {
    val qTot = qTotalNc.coerceIn(2.0, 30.0) * 1e-9
    val r = ratio.coerceIn(0.25, 4.0)
    val k = PhysicalConstants.COULOMB_CONSTANT_KE
    val obj: (Double) -> Double
    val exact: Double
    val lo: Double
    val hi: Double
    if (scenario == EnergyMinScenario.FREE_CHARGE_1D) {
      // Movable +q0 at x in (0, 1) between q1 = qTot at x=0 and q2 = r*qTot at x=1
      val q1 = qTot
      val q2 = r * qTot
      val q0 = 1e-9
      lo = 0.05
      hi = 0.95
      obj = { x -> k * q0 * (q1 / x + q2 / (1.0 - x)) }
      exact = 1.0 / (1.0 + sqrt(r))
    } else {
      // Charge split q1 in (0, qTot) across C1 = 1 uF and C2 = r uF
      val c1 = 1e-6
      val c2 = r * 1e-6
      lo = 0.02 * qTot
      hi = 0.98 * qTot
      obj = { q1 -> 0.5 * q1 * q1 / c1 + 0.5 * (qTot - q1) * (qTot - q1) / c2 }
      exact = qTot * c1 / (c1 + c2)
    }

    // Golden-section minimization
    val phi = (sqrt(5.0) - 1.0) * 0.5
    var a = lo
    var b = hi
    var c = b - phi * (b - a)
    var d = a + phi * (b - a)
    var fc = obj(c)
    var fd = obj(d)
    var iter = 0
    val tol = 1e-9 * max(1e-18, hi - lo)
    while (iter < 60 && abs(b - a) > tol) {
      if (fc < fd) {
        b = d
        d = c
        fd = fc
        c = b - phi * (b - a)
        fc = obj(c)
      } else {
        a = c
        c = d
        fc = fd
        d = a + phi * (b - a)
        fd = obj(d)
      }
      iter++
    }
    val xOpt = 0.5 * (a + b)
    val h = 1e-6 * (hi - lo)
    val grad = (obj(xOpt + h) - obj(xOpt - h)) / (2.0 * h)
    val samples = 41
    val cx = DoubleArray(samples) { i -> lo + (hi - lo) * i / (samples - 1) }
    val cu = DoubleArray(samples) { i -> obj(cx[i]) }
    return EnergyMinResult(
      scenario = scenario,
      optimalParam = xOpt,
      exactParam = exact,
      minEnergyJ = obj(xOpt),
      gradientResidual = abs(grad),
      iterations = iter,
      curveX = cx,
      curveU = cu,
    )
  }

  // E77 — Genuine lightweight 2D P1 linear triangular Finite-Element Method (FEM)
  // Solves -∇² V = f = ρ / (ε₀ ε_r) on [0,1]² with exact Dirichlet boundary elimination
  // and EF-4 DenseMatrix + LuDecomposition.
  data class Fem2DSolution(
    val nNodesPerSide: Int,
    val totalNodes: Int,
    val freeNodes: Int,
    val triangleCount: Int,
    val meshH: Double,
    val potentialGrid: DoubleArray,
    val exGrid: DoubleArray,
    val eyGrid: DoubleArray,
    val energyPerMeterJPerM: Double,
    val maxErrorVsExactV: Double,
    val l2ErrorVsExactV: Double,
    val benchmark: FemBenchmark,
    val centerPotentialV: Double,
  )

  fun solveP1Fem2D(
    nNodesPerSide: Int,
    benchmark: FemBenchmark,
    topVoltageV: Double = 100.0,
    epsR: Double = 1.0,
  ): Fem2DSolution {
    val n = nNodesPerSide.coerceIn(3, 13)
    val h = 1.0 / (n - 1)
    val totalNodes = n * n
    val eps = PhysicalConstants.VACUUM_PERMITTIVITY_EPS0 * epsR.coerceIn(1.0, 12.0)
    val vTop = topVoltageV.coerceIn(1.0, 200.0)

    val exactFn: (Double, Double) -> Double = when (benchmark) {
      FemBenchmark.LINEAR_PATCH -> { x, y -> 40.0 * x + 60.0 * y + 10.0 }
      FemBenchmark.SINUSOIDAL -> { x, y -> vTop * sin(PI * x) * sin(PI * y) }
      FemBenchmark.PARALLEL_PLATE -> { _, y -> vTop * y }
    }
    val sourceFn: (Double, Double) -> Double = when (benchmark) {
      FemBenchmark.LINEAR_PATCH -> { _, _ -> 0.0 }
      FemBenchmark.SINUSOIDAL -> { x, y -> 2.0 * PI * PI * vTop * sin(PI * x) * sin(PI * y) }
      FemBenchmark.PARALLEL_PLATE -> { _, _ -> 0.0 }
    }

    fun nodeIdx(ix: Int, iy: Int) = iy * n + ix
    val xs = DoubleArray(totalNodes) { i -> (i % n) * h }
    val ys = DoubleArray(totalNodes) { i -> (i / n) * h }

    // Identify Dirichlet boundary nodes and free interior nodes
    val isDirichlet = BooleanArray(totalNodes)
    val freeMap = IntArray(totalNodes) { -1 }
    val dirichletVal = DoubleArray(totalNodes)
    var freeCount = 0
    for (iy in 0 until n) {
      for (ix in 0 until n) {
        val id = nodeIdx(ix, iy)
        val onBoundary = ix == 0 || ix == n - 1 || iy == 0 || iy == n - 1
        if (onBoundary) {
          isDirichlet[id] = true
          dirichletVal[id] = exactFn(xs[id], ys[id])
        } else {
          freeMap[id] = freeCount++
        }
      }
    }

    // Build structured P1 triangular mesh: 2 triangles per quad cell
    val triCount = 2 * (n - 1) * (n - 1)
    val triangles = Array(triCount) { IntArray(3) }
    var tIdx = 0
    for (iy in 0 until n - 1) {
      for (ix in 0 until n - 1) {
        val n00 = nodeIdx(ix, iy)
        val n10 = nodeIdx(ix + 1, iy)
        val n01 = nodeIdx(ix, iy + 1)
        val n11 = nodeIdx(ix + 1, iy + 1)
        triangles[tIdx++] = intArrayOf(n00, n10, n11)
        triangles[tIdx++] = intArrayOf(n00, n11, n01)
      }
    }

    // Assemble global reduced stiffness matrix K_ff and load vector b_f
    val kFlat = DoubleArray(freeCount * freeCount)
    val rhs = DoubleArray(freeCount)
    val b = DoubleArray(3)
    val c = DoubleArray(3)
    val fElem = DoubleArray(3)

    for (tri in triangles) {
      val i0 = tri[0]
      val i1 = tri[1]
      val i2 = tri[2]
      val x0 = xs[i0]; val y0 = ys[i0]
      val x1 = xs[i1]; val y1 = ys[i1]
      val x2 = xs[i2]; val y2 = ys[i2]
      val twoA = (x1 - x0) * (y2 - y0) - (x2 - x0) * (y1 - y0)
      val area = 0.5 * abs(twoA)
      if (area <= 0.0) continue

      // Linear P1 shape function gradient numerators: ∇N_i = (b_i, c_i) / (2A)
      b[0] = y1 - y2; c[0] = x2 - x1
      b[1] = y2 - y0; c[1] = x0 - x2
      b[2] = y0 - y1; c[2] = x1 - x0

      // 3-edge-midpoint quadrature (exact for quadratic polynomials)
      val f01 = sourceFn(0.5 * (x0 + x1), 0.5 * (y0 + y1))
      val f12 = sourceFn(0.5 * (x1 + x2), 0.5 * (y1 + y2))
      val f20 = sourceFn(0.5 * (x2 + x0), 0.5 * (y2 + y0))
      val wLoad = area / 6.0
      fElem[0] = wLoad * (f01 + f20)
      fElem[1] = wLoad * (f01 + f12)
      fElem[2] = wLoad * (f12 + f20)

      val inv4A = 1.0 / (4.0 * area)
      for (localI in 0..2) {
        val gI = tri[localI]
        val fI = freeMap[gI]
        if (fI < 0) continue
        rhs[fI] += fElem[localI]
        for (localJ in 0..2) {
          val gJ = tri[localJ]
          val kVal = (b[localI] * b[localJ] + c[localI] * c[localJ]) * inv4A
          val fJ = freeMap[gJ]
          if (fJ >= 0) {
            kFlat[fI * freeCount + fJ] += kVal
          } else {
            rhs[fI] -= kVal * dirichletVal[gJ]
          }
        }
      }
    }

    val potential = dirichletVal.copyOf()
    if (freeCount > 0) {
      val kMat = (DenseMatrix.fromRowMajor(freeCount, freeCount, kFlat) as LinearAlgebraResult.Ok).value
      val lu = (LuDecomposition.factorize(kMat) as LinearAlgebraResult.Ok).value
      val uFree = (lu.solve(rhs) as LinearAlgebraResult.Ok).value
      for (id in 0 until totalNodes) {
        val fi = freeMap[id]
        if (fi >= 0) potential[id] = uFree[fi]
      }
    }

    // Recover element-constant E = -∇V, accumulate energy U = ½ ε Σ A_e |E_e|², and average to nodes
    val exSum = DoubleArray(totalNodes)
    val eySum = DoubleArray(totalNodes)
    val areaWeight = DoubleArray(totalNodes)
    var energy = 0.0
    for (tri in triangles) {
      val i0 = tri[0]; val i1 = tri[1]; val i2 = tri[2]
      val x0 = xs[i0]; val y0 = ys[i0]
      val x1 = xs[i1]; val y1 = ys[i1]
      val x2 = xs[i2]; val y2 = ys[i2]
      val twoA = (x1 - x0) * (y2 - y0) - (x2 - x0) * (y1 - y0)
      val area = 0.5 * abs(twoA)
      val inv2A = 1.0 / twoA
      val dVdx = ((y1 - y2) * potential[i0] + (y2 - y0) * potential[i1] + (y0 - y1) * potential[i2]) * inv2A
      val dVdy = ((x2 - x1) * potential[i0] + (x0 - x2) * potential[i1] + (x1 - x0) * potential[i2]) * inv2A
      val exE = -dVdx
      val eyE = -dVdy
      energy += 0.5 * eps * area * (exE * exE + eyE * eyE)
      for (id in tri) {
        exSum[id] += exE * area
        eySum[id] += eyE * area
        areaWeight[id] += area
      }
    }
    val exNode = DoubleArray(totalNodes) { i -> if (areaWeight[i] > 0.0) exSum[i] / areaWeight[i] else 0.0 }
    val eyNode = DoubleArray(totalNodes) { i -> if (areaWeight[i] > 0.0) eySum[i] / areaWeight[i] else 0.0 }

    var maxErr = 0.0
    var sqSum = 0.0
    for (id in 0 until totalNodes) {
      val err = abs(potential[id] - exactFn(xs[id], ys[id]))
      maxErr = max(maxErr, err)
      sqSum += err * err
    }
    val l2Err = sqrt(sqSum / totalNodes)
    val mid = n / 2

    return Fem2DSolution(
      nNodesPerSide = n,
      totalNodes = totalNodes,
      freeNodes = freeCount,
      triangleCount = triCount,
      meshH = h,
      potentialGrid = potential,
      exGrid = exNode,
      eyGrid = eyNode,
      energyPerMeterJPerM = energy,
      maxErrorVsExactV = maxErr,
      l2ErrorVsExactV = l2Err,
      benchmark = benchmark,
      centerPotentialV = potential[nodeIdx(mid, mid)],
    )
  }

  fun formatSci(value: Double, digits: Int = 3): String {
    if (!value.isFinite()) return "—"
    if (value == 0.0) return "0"
    val a = abs(value)
    return if (a in 0.01..9999.0) {
      "%.${min(digits, 3)}f".format(value)
    } else {
      "%.${max(1, digits - 1)}e".format(value)
    }
  }
}
