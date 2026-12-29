package com.example.physics.fluids

import com.example.physics.Vec2
import com.example.physics.foundations.BoundaryCondition2D
import com.example.physics.foundations.BoundarySpec2D
import com.example.physics.foundations.Grid2D
import com.example.physics.foundations.IterativeSolverConfig
import com.example.physics.foundations.NeumannGaugeMode
import com.example.physics.foundations.Poisson2DSolver
import com.example.physics.foundations.SparseResult
import com.example.physics.math.AdaptiveOdeConfig
import com.example.physics.math.AdaptiveOdeSolver
import com.example.physics.math.AnalysisResult
import com.example.physics.math.OdeSystem
import com.example.physics.math.Quadrature
import com.example.physics.math.QuadratureResult
import com.example.physics.math.StabilityDiagnostics
import com.example.physics.math.dot
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

// ---------------------------------------------------------------------------
// Analytical 2D potential flow models (F17–F19, F60–F66)
// ---------------------------------------------------------------------------

/** Elementary 2D incompressible, irrotational (inviscid) potential flow element. */
sealed interface ElementaryFlow2D {
  /** Uniform stream of speed [speedMPerS] directed at angle [angleRad] from `+X`. */
  data class UniformFlow(val speedMPerS: Double, val angleRad: Double = 0.0) : ElementaryFlow2D

  /** 2D line source (`strengthM2PerS > 0`) or sink (`< 0`), volume flux per unit depth (m²/s). */
  data class SourceOrSink(val strengthM2PerS: Double, val center: Vec2 = Vec2(0.0, 0.0)) : ElementaryFlow2D

  /** 2D irrotational free vortex with counter-clockwise circulation [circulationM2PerS] (`Γ`, m²/s). */
  data class FreeVortex(val circulationM2PerS: Double, val center: Vec2 = Vec2(0.0, 0.0)) : ElementaryFlow2D

  /** 2D doublet of strength `κ = 2π U R²` (m³/s) oriented at [angleRad] from `+X`. */
  data class Doublet(val strengthM3PerS: Double, val center: Vec2 = Vec2(0.0, 0.0), val angleRad: Double = 0.0) : ElementaryFlow2D
}

/**
 * Superposition of elementary 2D potential flows.
 *
 * **Model caveat:** Potential flow assumes inviscid, incompressible, irrotational flow. It does
 * **not** capture viscous boundary layers, wall shear, skin friction, or flow separation.
 */
class PotentialFlowField2D(elements: List<ElementaryFlow2D>) {
  val elements: List<ElementaryFlow2D> = elements.toList()

  init {
    require(this.elements.isNotEmpty()) { "PotentialFlowField2D requires at least one element" }
  }

  /** Evaluates `(φ, ψ, u, v, |v|, optional p)` at [point], returning [FluidFailure.SingularityEncountered] at source/vortex/doublet cores. */
  fun evaluate(
    point: Vec2,
    singularityTolM: Double = 1e-12,
    densityKgM3: Double? = null,
    referencePressurePa: Double? = null,
    referenceSpeedMPerS: Double? = null,
  ): FluidResult<PotentialFlowSample2D> {
    if (!point.isFinite()) return FluidResult.Err(FluidFailure.NonFiniteInput("point must be finite"))
    var phi = 0.0
    var psi = 0.0
    var u = 0.0
    var v = 0.0
    val invTwoPi = 1.0 / (2.0 * PI)

    for (el in elements) {
      when (el) {
        is ElementaryFlow2D.UniformFlow -> {
          val ux = el.speedMPerS * cos(el.angleRad)
          val uy = el.speedMPerS * sin(el.angleRad)
          phi += ux * point.x + uy * point.y
          psi += ux * point.y - uy * point.x
          u += ux
          v += uy
        }
        is ElementaryFlow2D.SourceOrSink -> {
          val dx = point.x - el.center.x
          val dy = point.y - el.center.y
          val r2 = dx * dx + dy * dy
          if (r2 <= singularityTolM * singularityTolM) {
            return FluidResult.Err(FluidFailure.SingularityEncountered("Point $point hits source/sink core at ${el.center}"))
          }
          val r = sqrt(r2)
          val k = el.strengthM2PerS * invTwoPi
          phi += k * ln(r)
          psi += k * atan2(dy, dx)
          u += k * dx / r2
          v += k * dy / r2
        }
        is ElementaryFlow2D.FreeVortex -> {
          val dx = point.x - el.center.x
          val dy = point.y - el.center.y
          val r2 = dx * dx + dy * dy
          if (r2 <= singularityTolM * singularityTolM) {
            return FluidResult.Err(FluidFailure.SingularityEncountered("Point $point hits vortex core at ${el.center}"))
          }
          val r = sqrt(r2)
          val k = el.circulationM2PerS * invTwoPi
          phi += k * atan2(dy, dx)
          psi += -k * ln(r)
          u += -k * dy / r2
          v += k * dx / r2
        }
        is ElementaryFlow2D.Doublet -> {
          val dx = point.x - el.center.x
          val dy = point.y - el.center.y
          val r2 = dx * dx + dy * dy
          if (r2 <= singularityTolM * singularityTolM) {
            return FluidResult.Err(FluidFailure.SingularityEncountered("Point $point hits doublet core at ${el.center}"))
          }
          val ca = cos(el.angleRad); val sa = sin(el.angleRad)
          val xr = dx * ca + dy * sa
          val yr = -dx * sa + dy * ca
          val k = el.strengthM3PerS * invTwoPi
          val r4 = r2 * r2
          phi += k * xr / r2
          psi += -k * yr / r2
          val ur = k * (yr * yr - xr * xr) / r4
          val vr = -k * (2.0 * xr * yr) / r4
          u += ur * ca - vr * sa
          v += ur * sa + vr * ca
        }
      }
    }
    val vel = Vec2(u, v)
    val speed = hypot(u, v)
    val p = if (densityKgM3 != null && referencePressurePa != null && referenceSpeedMPerS != null) {
      referencePressurePa + 0.5 * densityKgM3 * (referenceSpeedMPerS * referenceSpeedMPerS - speed * speed)
    } else null
    return FluidResult.Ok(PotentialFlowSample2D(point, phi, psi, vel, speed, p))
  }
}

// ---------------------------------------------------------------------------
// Structured 2D CFD result types (F34, F74)
// ---------------------------------------------------------------------------

/** Result of a 2D steady Laplace solve for velocity potential `φ` or stream function `ψ`. */
class LaplaceFlow2DSolution internal constructor(
  val grid: Grid2D,
  val isPotentialField: Boolean,
  private val scalarFieldData: DoubleArray,
  private val uData: DoubleArray,
  private val vData: DoubleArray,
  val maxInteriorDivergence: Double,
  val maxInteriorVorticity: Double,
  val solverIterations: Int,
  val solverRelativeResidual: Double,
) {
  fun scalarAt(ix: Int, iy: Int): Double = scalarFieldData[grid.index(ix, iy)]
  fun uAt(ix: Int, iy: Int): Double = uData[grid.index(ix, iy)]
  fun vAt(ix: Int, iy: Int): Double = vData[grid.index(ix, iy)]
  fun copyScalarField(): DoubleArray = scalarFieldData.copyOf()
  fun copyU(): DoubleArray = uData.copyOf()
  fun copyV(): DoubleArray = vData.copyOf()
}

/** Configuration for the 2D incompressible viscous lid-driven cavity solver (`ω–ψ` formulation). */
data class LidDrivenCavityConfig(
  val grid: Grid2D = Grid2D(nx = 21, ny = 21, dx = 0.05, dy = 0.05),
  val lidVelocityMPerS: Double = 1.0,
  val densityKgM3: Double = 1.0,
  val dynamicViscosityPaS: Double = 0.01,
  val maxTimeSteps: Int = 6_000,
  val steadyTolDeltaOmega: Double = 1e-4,
  val stabilitySafetyFactor: Double = 0.4,
  val poissonSolverConfig: IterativeSolverConfig = IterativeSolverConfig(absTol = 1e-9, relTol = 1e-8, maxIterations = 5_000),
  val computePressureField: Boolean = true,
  val recordHistoryStride: Int = 25,
) {
  init {
    require(lidVelocityMPerS.isFinite() && lidVelocityMPerS != 0.0) { "lidVelocityMPerS must be finite and non-zero" }
    require(densityKgM3.isFinite() && densityKgM3 > 0.0) { "densityKgM3 must be finite and > 0" }
    require(dynamicViscosityPaS.isFinite() && dynamicViscosityPaS > 0.0) { "dynamicViscosityPaS must be finite and > 0" }
    require(maxTimeSteps >= 1) { "maxTimeSteps must be >= 1" }
    require(steadyTolDeltaOmega.isFinite() && steadyTolDeltaOmega > 0.0) { "steadyTolDeltaOmega must be > 0" }
    require(stabilitySafetyFactor.isFinite() && stabilitySafetyFactor in 0.01..0.9) { "stabilitySafetyFactor must be in [0.01, 0.9]" }
    require(recordHistoryStride >= 1) { "recordHistoryStride must be >= 1" }
  }

  val kinematicViscosityM2PerS: Double get() = dynamicViscosityPaS / densityKgM3
  val reynoldsNumber: Double get() = abs(lidVelocityMPerS) * grid.lx / kinematicViscosityM2PerS
}

/** Complete validated result of the 2D incompressible lid-driven cavity Navier–Stokes solve. */
class LidDrivenCavitySolution internal constructor(
  val config: LidDrivenCavityConfig,
  val reynoldsNumber: Double,
  val converged: Boolean,
  val timeStepsTaken: Int,
  val finalTimeS: Double,
  val lastTimeStepDtS: Double,
  val maxAbsDeltaOmega: Double,
  val maxAbsDivergence: Double,
  val netBoundaryMassFlux: Double,
  val minStreamFunction: Double,
  val primaryVortexCenter: Vec2,
  val lastPoissonRelativeResidual: Double,
  val finalCourantNumber: Double,
  val finalDiffusionNumber: Double,
  private val psiData: DoubleArray,
  private val omegaData: DoubleArray,
  private val uData: DoubleArray,
  private val vData: DoubleArray,
  private val pressureData: DoubleArray?,
  private val deltaOmegaHistoryData: DoubleArray,
) {
  fun psiAt(ix: Int, iy: Int): Double = psiData[config.grid.index(ix, iy)]
  fun omegaAt(ix: Int, iy: Int): Double = omegaData[config.grid.index(ix, iy)]
  fun uAt(ix: Int, iy: Int): Double = uData[config.grid.index(ix, iy)]
  fun vAt(ix: Int, iy: Int): Double = vData[config.grid.index(ix, iy)]
  fun pressureAt(ix: Int, iy: Int): Double? = pressureData?.get(config.grid.index(ix, iy))
  fun copyPsi(): DoubleArray = psiData.copyOf()
  fun copyOmega(): DoubleArray = omegaData.copyOf()
  fun copyU(): DoubleArray = uData.copyOf()
  fun copyV(): DoubleArray = vData.copyOf()
  fun copyPressure(): DoubleArray? = pressureData?.copyOf()
  fun copyDeltaOmegaHistory(): DoubleArray = deltaOmegaHistoryData.copyOf()
}

/**
 * Pure Kotlin/JVM Potential Flow & 2D Incompressible CFD engine (EF-8).
 *
 * Clearly separates:
 * 1. **Analytical inviscid potential flow** (`F17–F19`, `F60–F66`): superposition of elementary
 *    flows, circulation, vorticity diagnostics, stagnation points, cylinder/Magnus lift, streamline tracing.
 * 2. **Structured 2D numerical solvers** (`F34`, `F74`) built directly on EF-5's [Grid2D],
 *    [Poisson2DSolver], and [StabilityDiagnostics]: steady Laplace `φ`/`ψ` flow and a validated
 *    incompressible viscous Navier–Stokes (`ω–ψ`) lid-driven cavity benchmark.
 */
object PotentialFlowAndCfdEngine {

  // ---------------------------------------------------------------------------
  // 1. Analytical potential flow, circulation, vorticity, lift & streamlines
  // ---------------------------------------------------------------------------

  /** Builds inviscid flow around a circular cylinder of radius [radiusM] with counter-clockwise circulation `Γ`. */
  fun cylinderFlow(
    radiusM: Double,
    freeStreamSpeedMPerS: Double,
    circulationCcwM2PerS: Double = 0.0,
    center: Vec2 = Vec2(0.0, 0.0),
  ): FluidResult<PotentialFlowField2D> {
    if (!radiusM.isFinite() || radiusM <= 0.0 || !freeStreamSpeedMPerS.isFinite() || !circulationCcwM2PerS.isFinite() || !center.isFinite()) {
      return FluidResult.Err(FluidFailure.InvalidInput("Positive radius and finite speed/circulation/center required"))
    }
    val kappa = 2.0 * PI * freeStreamSpeedMPerS * radiusM * radiusM
    val list = mutableListOf<ElementaryFlow2D>(
      ElementaryFlow2D.UniformFlow(freeStreamSpeedMPerS, 0.0),
      ElementaryFlow2D.Doublet(kappa, center, 0.0),
    )
    if (circulationCcwM2PerS != 0.0) {
      list.add(ElementaryFlow2D.FreeVortex(circulationCcwM2PerS, center))
    }
    return FluidResult.Ok(PotentialFlowField2D(list))
  }

  /** Kutta–Joukowski / Magnus lift per unit span `L' = ρ U_∞ Γ_cw` (N/m) (F64–F66). */
  fun kuttaJoukowskiLiftPerUnitDepth(
    densityKgM3: Double,
    freeStreamSpeedMPerS: Double,
    clockwiseCirculationM2PerS: Double,
  ): FluidResult<Double> {
    if (!densityKgM3.isFinite() || densityKgM3 <= 0.0 || !freeStreamSpeedMPerS.isFinite() || !clockwiseCirculationM2PerS.isFinite()) {
      return FluidResult.Err(FluidFailure.InvalidInput("Positive density and finite speed/circulation required"))
    }
    return FluidResult.Ok(densityKgM3 * freeStreamSpeedMPerS * clockwiseCirculationM2PerS)
  }

  /** Aerodynamic lift and drag forces from coefficients `C_L`, `C_D` and planform area [areaM2] (F64, F66). */
  fun liftAndDrag(
    densityKgM3: Double,
    speedMPerS: Double,
    areaM2: Double,
    cl: Double,
    cd: Double,
  ): FluidResult<LiftDragResult> {
    if (!densityKgM3.isFinite() || densityKgM3 <= 0.0 || !speedMPerS.isFinite() || !areaM2.isFinite() || areaM2 <= 0.0 || !cl.isFinite() || !cd.isFinite()) {
      return FluidResult.Err(FluidFailure.InvalidInput("Positive density/area and finite speed/coefficients required"))
    }
    val q = 0.5 * densityKgM3 * speedMPerS * speedMPerS
    val lift = q * areaM2 * cl
    val drag = q * areaM2 * cd
    val lOverD = if (drag != 0.0) lift / drag else null
    return FluidResult.Ok(LiftDragResult(lift, drag, hypot(lift, drag), lOverD))
  }

  /**
   * Computes discrete counter-clockwise circulation `Γ = ∮ v · ds` around a circle of [radiusM]
   * centered at [center] using adaptive Simpson quadrature.
   */
  fun circulationAroundCircle(
    field: PotentialFlowField2D,
    center: Vec2,
    radiusM: Double,
  ): FluidResult<Double> {
    if (!center.isFinite() || !radiusM.isFinite() || radiusM <= 0.0) {
      return FluidResult.Err(FluidFailure.InvalidInput("Finite center and radiusM > 0 required"))
    }
    val res = Quadrature.adaptiveSimpson(
      f = { theta ->
        val p = Vec2(center.x + radiusM * cos(theta), center.y + radiusM * sin(theta))
        val s = (field.evaluate(p) as? FluidResult.Ok)?.value
          ?: return@adaptiveSimpson Double.NaN
        val tangent = Vec2(-radiusM * sin(theta), radiusM * cos(theta))
        s.velocity.dot(tangent)
      },
      a = 0.0,
      b = 2.0 * PI,
      absTol = 1e-8,
      relTol = 1e-7,
    )
    return when (res) {
      is QuadratureResult.Succeeded -> FluidResult.Ok(res.value)
      is QuadratureResult.Failed -> FluidResult.Err(FluidFailure.NumericalFailure("Circulation integral failed: ${res.failure}"))
    }
  }

  /** Central-difference 2D vorticity `ω_z = ∂v/∂x - ∂u/∂y` (s⁻¹) at [point] (F60, F62). */
  fun estimateVorticityZ(field: PotentialFlowField2D, point: Vec2, stepM: Double = 1e-5): FluidResult<Double> {
    if (!point.isFinite() || !stepM.isFinite() || stepM <= 0.0) {
      return FluidResult.Err(FluidFailure.InvalidInput("Finite point and stepM > 0 required"))
    }
    val xp = when (val r = field.evaluate(Vec2(point.x + stepM, point.y))) { is FluidResult.Ok -> r.value; is FluidResult.Err -> return r }
    val xm = when (val r = field.evaluate(Vec2(point.x - stepM, point.y))) { is FluidResult.Ok -> r.value; is FluidResult.Err -> return r }
    val yp = when (val r = field.evaluate(Vec2(point.x, point.y + stepM))) { is FluidResult.Ok -> r.value; is FluidResult.Err -> return r }
    val ym = when (val r = field.evaluate(Vec2(point.x, point.y - stepM))) { is FluidResult.Ok -> r.value; is FluidResult.Err -> return r }
    val dvdx = (xp.velocity.y - xm.velocity.y) / (2.0 * stepM)
    val dudy = (yp.velocity.x - ym.velocity.x) / (2.0 * stepM)
    return FluidResult.Ok(dvdx - dudy)
  }

  /** Traces a 2D streamline `dr/ds = v(r)` from [startPoint] using adaptive Dormand–Prince 5(4) (F17). */
  fun traceStreamline(
    field: PotentialFlowField2D,
    startPoint: Vec2,
    tEnd: Double,
    config: AdaptiveOdeConfig = AdaptiveOdeConfig(absTol = 1e-7, relTol = 1e-6, recordTrajectory = true),
  ): FluidResult<List<Vec2>> {
    if (!startPoint.isFinite() || !tEnd.isFinite()) {
      return FluidResult.Err(FluidFailure.NonFiniteInput("startPoint and tEnd must be finite"))
    }
    val sys = OdeSystem { _, y, dy ->
      val sample = field.evaluate(Vec2(y[0], y[1]))
      when (sample) {
        is FluidResult.Ok -> { dy[0] = sample.value.velocity.x; dy[1] = sample.value.velocity.y }
        is FluidResult.Err -> { dy[0] = Double.NaN; dy[1] = Double.NaN }
      }
    }
    val res = AdaptiveOdeSolver.solve(sys, 0.0, doubleArrayOf(startPoint.x, startPoint.y), tEnd, config.copy(recordTrajectory = true))
    return when (res) {
      is AnalysisResult.Ok -> {
        val traj = res.value.trajectory!!
        FluidResult.Ok(List(traj.sampleCount) { i -> val s = traj.stateAt(i); Vec2(s[0], s[1]) })
      }
      is AnalysisResult.Err -> FluidResult.Err(FluidFailure.NumericalFailure("Streamline trace failed: ${res.failure}"))
    }
  }

  /** Analytical stagnation point(s) of a lifting cylinder (`r = R`, `|Γ| <= 4π U R`). */
  fun cylinderStagnationPoints(
    radiusM: Double,
    freeStreamSpeedMPerS: Double,
    circulationCcwM2PerS: Double = 0.0,
    center: Vec2 = Vec2(0.0, 0.0),
  ): FluidResult<List<Vec2>> {
    if (!radiusM.isFinite() || radiusM <= 0.0 || !freeStreamSpeedMPerS.isFinite() || freeStreamSpeedMPerS == 0.0) {
      return FluidResult.Err(FluidFailure.InvalidInput("Positive radius and non-zero speed required"))
    }
    val ratio = circulationCcwM2PerS / (4.0 * PI * freeStreamSpeedMPerS * radiusM)
    return if (abs(ratio) <= 1.0) {
      val sinTheta = ratio
      val cosMag = sqrt(max(0.0, 1.0 - sinTheta * sinTheta))
      val p1 = Vec2(center.x - radiusM * cosMag, center.y + radiusM * sinTheta)
      val p2 = Vec2(center.x + radiusM * cosMag, center.y + radiusM * sinTheta)
      FluidResult.Ok(if (cosMag < 1e-12) listOf(p1) else listOf(p1, p2))
    } else {
      // Single detached stagnation point off the cylinder surface along x = center.x.
      val rRatio = abs(ratio) + sqrt(ratio * ratio - 1.0)
      val ySign = if (ratio > 0.0) 1.0 else -1.0
      FluidResult.Ok(listOf(Vec2(center.x, center.y + ySign * radiusM * rRatio)))
    }
  }

  // ---------------------------------------------------------------------------
  // 2. Numerical 2D Laplace potential/stream-function flow via EF-5 Poisson2DSolver
  // ---------------------------------------------------------------------------

  /** Solves `∇² φ = 0` on [grid] via EF-5 [Poisson2DSolver] and extracts `(u = ∂φ/∂x, v = ∂φ/∂y)`. */
  fun solvePotentialLaplace2D(
    grid: Grid2D,
    boundaries: BoundarySpec2D,
    solverConfig: IterativeSolverConfig = IterativeSolverConfig(absTol = 1e-11, relTol = 1e-10, maxIterations = 10_000),
  ): FluidResult<LaplaceFlow2DSolution> = solveLaplaceFlow(grid, boundaries, isPotential = true, solverConfig)

  /** Solves `∇² ψ = 0` on [grid] via EF-5 [Poisson2DSolver] and extracts `(u = ∂ψ/∂y, v = -∂ψ/∂x)`. */
  fun solveStreamFunctionLaplace2D(
    grid: Grid2D,
    boundaries: BoundarySpec2D,
    solverConfig: IterativeSolverConfig = IterativeSolverConfig(absTol = 1e-11, relTol = 1e-10, maxIterations = 10_000),
  ): FluidResult<LaplaceFlow2DSolution> = solveLaplaceFlow(grid, boundaries, isPotential = false, solverConfig)

  private fun solveLaplaceFlow(
    grid: Grid2D,
    boundaries: BoundarySpec2D,
    isPotential: Boolean,
    solverConfig: IterativeSolverConfig,
  ): FluidResult<LaplaceFlow2DSolution> {
    val sol = when (val r = Poisson2DSolver.solveLaplace(grid, boundaries, solverConfig)) {
      is SparseResult.Ok -> r.value
      is SparseResult.Err -> return FluidResult.Err(FluidFailure.NumericalFailure("Laplace solve failed: ${r.failure}"))
    }
    val f = sol.copyField()
    val u = DoubleArray(grid.nodeCount)
    val v = DoubleArray(grid.nodeCount)
    recoverVelocityFromScalar(grid, f, isPotential, u, v)
    val (maxDiv, maxVort) = interiorDivAndVort(grid, u, v)
    return FluidResult.Ok(
      LaplaceFlow2DSolution(
        grid = grid,
        isPotentialField = isPotential,
        scalarFieldData = f,
        uData = u,
        vData = v,
        maxInteriorDivergence = maxDiv,
        maxInteriorVorticity = maxVort,
        solverIterations = sol.solveResult.iterations,
        solverRelativeResidual = sol.solveResult.relativeResidual,
      ),
    )
  }

  // ---------------------------------------------------------------------------
  // 3. Validated 2D incompressible viscous Navier–Stokes (ω–ψ) lid-driven cavity (F34, F74)
  // ---------------------------------------------------------------------------

  /**
   * Solves the steady-state 2D incompressible viscous Navier–Stokes equations in a rectangular
   * lid-driven cavity using the vorticity–streamfunction (`ω–ψ`) formulation:
   * - Streamfunction Poisson step: `-∇² ψ = ω` solved every step via EF-5 [Poisson2DSolver]
   *   (symmetric positive-definite CSR matrix + Jacobi-preconditioned Conjugate Gradient).
   * - Wall no-slip vorticity via Thom's formula (`ψ = 0` on all walls → exact impermeability).
   * - Vorticity transport advanced with first-order upwind advection + central diffusion, with
   *   explicit time step bounded by [StabilityDiagnostics] diffusion and CFL criteria.
   * - Optional pressure recovery via pure-Neumann Poisson equation `-∇² p = 2 ρ (ψ_xy² - ψ_xx ψ_yy)`.
   */
  fun solveLidDrivenCavity2D(config: LidDrivenCavityConfig): FluidResult<LidDrivenCavitySolution> {
    val g = config.grid
    val nx = g.nx; val ny = g.ny; val n = g.nodeCount
    val dx = g.dx; val dy = g.dy
    val dx2 = dx * dx; val dy2 = dy * dy
    val nu = config.kinematicViscosityM2PerS
    val uLid = config.lidVelocityMPerS

    val zeroDirichlet = BoundarySpec2D.allDirichlet(0.0)
    var psi = DoubleArray(n)
    val omega = DoubleArray(n)
    val omegaNew = DoubleArray(n)
    val u = DoubleArray(n)
    val v = DoubleArray(n)
    val history = mutableListOf<Double>()

    val dtDiff = 1.0 / (2.0 * nu * (1.0 / dx2 + 1.0 / dy2))
    var t = 0.0
    var lastDt = 0.0
    var lastRes = 0.0
    var maxDelta = Double.POSITIVE_INFINITY
    var step = 0
    var converged = false

    while (step < config.maxTimeSteps) {
      step++

      // 1. Update no-slip wall vorticity (Thom's formula) using previous interior streamfunction.
      for (ix in 0 until nx) {
        omega[g.index(ix, 0)] = -2.0 * psi[g.index(ix, 1)] / dy2
        omega[g.index(ix, ny - 1)] = -2.0 * psi[g.index(ix, ny - 2)] / dy2 - 2.0 * uLid / dy
      }
      for (iy in 0 until ny) {
        omega[g.index(0, iy)] = -2.0 * psi[g.index(1, iy)] / dx2
        omega[g.index(nx - 1, iy)] = -2.0 * psi[g.index(nx - 2, iy)] / dx2
      }

      // 2. Compute velocity field from ψ (central difference interior, exact wall no-slip).
      recoverCavityVelocity(g, psi, uLid, u, v)
      var uMax = abs(uLid)
      var vMax = 0.0
      for (i in 0 until n) {
        uMax = max(uMax, abs(u[i]))
        vMax = max(vMax, abs(v[i]))
      }
      val dtAdv = min(dx / max(uMax, 1e-12), dy / max(vMax, 1e-12))
      val dt = config.stabilitySafetyFactor * min(dtDiff, dtAdv)
      if (!dt.isFinite() || dt <= 0.0) {
        return FluidResult.Err(FluidFailure.StabilityViolation("Invalid stable time step dt=$dt"))
      }
      lastDt = dt

      // 3. Advance interior vorticity (first-order upwind advection + central diffusion).
      omega.copyInto(omegaNew)
      maxDelta = 0.0
      for (iy in 1 until ny - 1) {
        for (ix in 1 until nx - 1) {
          val idx = g.index(ix, iy)
          val wC = omega[idx]
          val wE = omega[g.index(ix + 1, iy)]
          val wW = omega[g.index(ix - 1, iy)]
          val wN = omega[g.index(ix, iy + 1)]
          val wS = omega[g.index(ix, iy - 1)]
          val ux = u[idx]; val vy = v[idx]
          val dwdx = if (ux >= 0.0) (wC - wW) / dx else (wE - wC) / dx
          val dwdy = if (vy >= 0.0) (wC - wS) / dy else (wN - wC) / dy
          val lap = (wE - 2.0 * wC + wW) / dx2 + (wN - 2.0 * wC + wS) / dy2
          val wNext = wC + dt * (nu * lap - ux * dwdx - vy * dwdy)
          if (!wNext.isFinite()) {
            return FluidResult.Err(FluidFailure.NonFiniteOutput("Vorticity diverged at step $step, node ($ix, $iy)"))
          }
          omegaNew[idx] = wNext
          maxDelta = max(maxDelta, abs(wNext - wC) / dt)
        }
      }
      omegaNew.copyInto(omega)

      // 4. Solve -∇² ψ = ω via EF-5 Poisson2DSolver (exact SPD CSR + Jacobi CG).
      val psiSolve = Poisson2DSolver.solve(
        grid = g,
        boundaries = zeroDirichlet,
        source = { x, y ->
          val ix = ((x - g.x0) / dx).let { Math.round(it).toInt().coerceIn(0, nx - 1) }
          val iy = ((y - g.y0) / dy).let { Math.round(it).toInt().coerceIn(0, ny - 1) }
          omega[g.index(ix, iy)]
        },
        solverConfig = config.poissonSolverConfig,
      )
      when (psiSolve) {
        is SparseResult.Ok -> {
          psi = psiSolve.value.copyField()
          lastRes = psiSolve.value.solveResult.relativeResidual
        }
        is SparseResult.Err -> return FluidResult.Err(
          FluidFailure.ConvergenceFailure("Streamfunction Poisson solve failed at step $step: ${psiSolve.failure}"),
        )
      }

      t += dt
      if (step == 1 || step % config.recordHistoryStride == 0) history.add(maxDelta)
      if (step >= 20 && maxDelta < config.steadyTolDeltaOmega) {
        converged = true
        break
      }
    }

    // Final consistent wall vorticity + velocity recovery + diagnostics.
    for (ix in 0 until nx) {
      omega[g.index(ix, 0)] = -2.0 * psi[g.index(ix, 1)] / dy2
      omega[g.index(ix, ny - 1)] = -2.0 * psi[g.index(ix, ny - 2)] / dy2 - 2.0 * uLid / dy
    }
    for (iy in 0 until ny) {
      omega[g.index(0, iy)] = -2.0 * psi[g.index(1, iy)] / dx2
      omega[g.index(nx - 1, iy)] = -2.0 * psi[g.index(nx - 2, iy)] / dx2
    }
    recoverCavityVelocity(g, psi, uLid, u, v)

    var maxUFinal = abs(uLid); var maxVFinal = 0.0
    var minPsi = 0.0; var vortexCenter = Vec2(0.5 * g.lx, 0.5 * g.ly)
    for (iy in 0 until ny) {
      for (ix in 0 until nx) {
        val idx = g.index(ix, iy)
        maxUFinal = max(maxUFinal, abs(u[idx]))
        maxVFinal = max(maxVFinal, abs(v[idx]))
        if (psi[idx] < minPsi) {
          minPsi = psi[idx]
          vortexCenter = Vec2(g.xAt(ix), g.yAt(iy))
        }
      }
    }

    val (maxDiv, _) = interiorDivAndVort(g, u, v)
    // Net normal mass flux across all four solid walls (should be 0.0).
    var netFlux = 0.0
    for (ix in 0 until nx) {
      val wx = if (ix == 0 || ix == nx - 1) 0.5 * dx else dx
      netFlux += (v[g.index(ix, ny - 1)] - v[g.index(ix, 0)]) * wx
    }
    for (iy in 0 until ny) {
      val wy = if (iy == 0 || iy == ny - 1) 0.5 * dy else dy
      netFlux += (u[g.index(nx - 1, iy)] - u[g.index(0, iy)]) * wy
    }

    val cflX = (StabilityDiagnostics.courantNumber(maxUFinal, lastDt, dx) as? AnalysisResult.Ok)?.value ?: Double.NaN
    val cflY = (StabilityDiagnostics.courantNumber(maxVFinal, lastDt, dy) as? AnalysisResult.Ok)?.value ?: Double.NaN
    val cfl = max(cflX, cflY)
    val diffX = (StabilityDiagnostics.diffusionNumber(nu, lastDt, dx) as? AnalysisResult.Ok)?.value ?: Double.NaN
    val diffY = (StabilityDiagnostics.diffusionNumber(nu, lastDt, dy) as? AnalysisResult.Ok)?.value ?: Double.NaN
    val diffNum = diffX + diffY

    val pressure: DoubleArray? = if (config.computePressureField) {
      val pSrc = DoubleArray(n)
      for (iy in 1 until ny - 1) {
        for (ix in 1 until nx - 1) {
          val pxx = (psi[g.index(ix + 1, iy)] - 2.0 * psi[g.index(ix, iy)] + psi[g.index(ix - 1, iy)]) / dx2
          val pyy = (psi[g.index(ix, iy + 1)] - 2.0 * psi[g.index(ix, iy)] + psi[g.index(ix, iy - 1)]) / dy2
          val pxy = (psi[g.index(ix + 1, iy + 1)] - psi[g.index(ix + 1, iy - 1)] -
            psi[g.index(ix - 1, iy + 1)] + psi[g.index(ix - 1, iy - 1)]) / (4.0 * dx * dy)
          pSrc[g.index(ix, iy)] = 2.0 * config.densityKgM3 * (pxy * pxy - pxx * pyy)
        }
      }
      // Subtract mean to guarantee pure-Neumann discrete Gauss compatibility.
      val meanSrc = g.integrate(pSrc) / (g.lx * g.ly)
      for (i in 0 until n) pSrc[i] -= meanSrc
      val pRes = Poisson2DSolver.solve(
        grid = g,
        boundaries = BoundarySpec2D.allInsulatedNeumann(),
        source = { x, y ->
          val ix = ((x - g.x0) / dx).let { Math.round(it).toInt().coerceIn(0, nx - 1) }
          val iy = ((y - g.y0) / dy).let { Math.round(it).toInt().coerceIn(0, ny - 1) }
          pSrc[g.index(ix, iy)]
        },
        solverConfig = config.poissonSolverConfig,
        gaugeMode = NeumannGaugeMode.ZERO_MEAN,
        pureNeumannCompatibilityTol = 1e-2,
      )
      (pRes as? SparseResult.Ok)?.value?.copyField()
    } else null

    return FluidResult.Ok(
      LidDrivenCavitySolution(
        config = config,
        reynoldsNumber = config.reynoldsNumber,
        converged = converged,
        timeStepsTaken = step,
        finalTimeS = t,
        lastTimeStepDtS = lastDt,
        maxAbsDeltaOmega = maxDelta,
        maxAbsDivergence = maxDiv,
        netBoundaryMassFlux = netFlux,
        minStreamFunction = minPsi,
        primaryVortexCenter = vortexCenter,
        lastPoissonRelativeResidual = lastRes,
        finalCourantNumber = cfl,
        finalDiffusionNumber = diffNum,
        psiData = psi,
        omegaData = omega,
        uData = u,
        vData = v,
        pressureData = pressure,
        deltaOmegaHistoryData = history.toDoubleArray(),
      ),
    )
  }

  // ---------------------------------------------------------------------------
  // Internal finite-difference helpers
  // ---------------------------------------------------------------------------

  private fun recoverVelocityFromScalar(
    grid: Grid2D,
    field: DoubleArray,
    isPotential: Boolean,
    uOut: DoubleArray,
    vOut: DoubleArray,
  ) {
    val nx = grid.nx; val ny = grid.ny
    val dx = grid.dx; val dy = grid.dy
    for (iy in 0 until ny) {
      for (ix in 0 until nx) {
        val dfdx = when (ix) {
          0 -> (-3.0 * field[grid.index(0, iy)] + 4.0 * field[grid.index(1, iy)] - field[grid.index(2, iy)]) / (2.0 * dx)
          nx - 1 -> (3.0 * field[grid.index(nx - 1, iy)] - 4.0 * field[grid.index(nx - 2, iy)] + field[grid.index(nx - 3, iy)]) / (2.0 * dx)
          else -> (field[grid.index(ix + 1, iy)] - field[grid.index(ix - 1, iy)]) / (2.0 * dx)
        }
        val dfdy = when (iy) {
          0 -> (-3.0 * field[grid.index(ix, 0)] + 4.0 * field[grid.index(ix, 1)] - field[grid.index(ix, 2)]) / (2.0 * dy)
          ny - 1 -> (3.0 * field[grid.index(ix, ny - 1)] - 4.0 * field[grid.index(ix, ny - 2)] + field[grid.index(ix, ny - 3)]) / (2.0 * dy)
          else -> (field[grid.index(ix, iy + 1)] - field[grid.index(ix, iy - 1)]) / (2.0 * dy)
        }
        val idx = grid.index(ix, iy)
        if (isPotential) { uOut[idx] = dfdx; vOut[idx] = dfdy }
        else { uOut[idx] = dfdy; vOut[idx] = -dfdx }
      }
    }
  }

  private fun recoverCavityVelocity(
    grid: Grid2D,
    psi: DoubleArray,
    uLid: Double,
    uOut: DoubleArray,
    vOut: DoubleArray,
  ) {
    val nx = grid.nx; val ny = grid.ny
    val dx = grid.dx; val dy = grid.dy
    uOut.fill(0.0); vOut.fill(0.0)
    for (iy in 1 until ny - 1) {
      for (ix in 1 until nx - 1) {
        val idx = grid.index(ix, iy)
        uOut[idx] = (psi[grid.index(ix, iy + 1)] - psi[grid.index(ix, iy - 1)]) / (2.0 * dy)
        vOut[idx] = -(psi[grid.index(ix + 1, iy)] - psi[grid.index(ix - 1, iy)]) / (2.0 * dx)
      }
    }
    for (ix in 0 until nx) uOut[grid.index(ix, ny - 1)] = uLid
  }

  private fun interiorDivAndVort(grid: Grid2D, u: DoubleArray, v: DoubleArray): Pair<Double, Double> {
    var maxDiv = 0.0
    var maxVort = 0.0
    val inv2Dx = 1.0 / (2.0 * grid.dx)
    val inv2Dy = 1.0 / (2.0 * grid.dy)
    for (iy in 1 until grid.ny - 1) {
      for (ix in 1 until grid.nx - 1) {
        val dudx = (u[grid.index(ix + 1, iy)] - u[grid.index(ix - 1, iy)]) * inv2Dx
        val dvdy = (v[grid.index(ix, iy + 1)] - v[grid.index(ix, iy - 1)]) * inv2Dy
        val dvdx = (v[grid.index(ix + 1, iy)] - v[grid.index(ix - 1, iy)]) * inv2Dx
        val dudy = (u[grid.index(ix, iy + 1)] - u[grid.index(ix, iy - 1)]) * inv2Dy
        maxDiv = max(maxDiv, abs(dudx + dvdy))
        maxVort = max(maxVort, abs(dvdx - dudy))
      }
    }
    return maxDiv to maxVort
  }
}
