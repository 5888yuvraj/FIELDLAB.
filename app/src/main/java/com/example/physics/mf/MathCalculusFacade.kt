package com.example.physics.mf

import com.example.physics.Vec2
import com.example.physics.foundations.BoundaryCondition2D
import com.example.physics.foundations.BoundarySpec2D
import com.example.physics.foundations.Grid2D
import com.example.physics.foundations.Heat2DSolver
import com.example.physics.foundations.Poisson2DSolver
import com.example.physics.foundations.SparseResult
import com.example.physics.math.AnalysisResult
import com.example.physics.math.Axis2D
import com.example.physics.math.Box3D
import com.example.physics.math.DerivativeScheme
import com.example.physics.math.ExplicitRkMethod
import com.example.physics.math.ExplicitRungeKutta
import com.example.physics.math.FdBoundaryCondition
import com.example.physics.math.FdBvpConfig
import com.example.physics.math.FdBvpProblem
import com.example.physics.math.FdBvpResult
import com.example.physics.math.FdBvpSolver
import com.example.physics.math.FdGrid
import com.example.physics.math.FiniteDifference
import com.example.physics.math.GaussLegendreOrder
import com.example.physics.math.OdeStepConfig
import com.example.physics.math.OdeSystem
import com.example.physics.math.ParametricCurve2D
import com.example.physics.math.ParametricSurface3D
import com.example.physics.math.Quadrature
import com.example.physics.math.QuadratureResult
import com.example.physics.math.ScalarField3D
import com.example.physics.math.Vec3
import com.example.physics.math.VectorField2D
import com.example.physics.math.VectorIntegrals
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/** Parameters for Group MF-B: Calculus for physics (MF16–MF29). */
data class MathCalculusParams(
  // Limits & differentiation (MF16–MF18)
  val x0: Double = 1.0,
  val y0: Double = 0.8,
  val limitKind: Int = 0, // 0=sin(x)/x, 1=(x^2-1)/(x-1), 2=Step jump at 0
  val diffKind: Int = 0, // 0=sin(kx), 1=x^3-kx, 2=exp(-kx/2)
  val diffK: Double = 1.5,
  // Integration (MF19–MF20)
  val intLower: Double = 0.0,
  val intUpper: Double = 3.0,
  val intFuncKind: Int = 0, // 0=sin(x)+1, 1=x^2, 2=exp(-x)
  val multIntUpperX: Double = 2.0,
  val multIntUpperY: Double = 2.0,
  // Line/Surface/Volume integrals (MF21–MF23)
  val lineRadius: Double = 1.5,
  val lineNonConservative: Boolean = true,
  val surfRadius: Double = 1.2,
  val volSide: Double = 2.0,
  // ODEs (MF24–MF26, MF29)
  val odeRate: Double = 0.6,
  val odeInitY: Double = 2.0,
  val odeInitV: Double = 0.0,
  val odeDamping: Double = 0.25,
  val odeOmega: Double = 2.0,
  val odeTEnd: Double = 8.0,
  val odeSteps: Int = 80,
  // PDEs (MF27)
  val pdeMode: Int = 0, // 0=2D Heat diffusion, 1=2D Poisson potential
  val pdeDiffusivity: Double = 0.15,
  val pdeTimeSteps: Int = 18,
  // BVP / Boundary conditions (MF28)
  val bcLeftVal: Double = 0.0,
  val bcRightVal: Double = 1.0,
  val bcKind: Int = 0, // 0=Dirichlet-Dirichlet, 1=Dirichlet-Neumann, 2=Robin-Dirichlet
)

/**
 * Pure-Kotlin facade for Group MF-B (`MF16–MF29`), reusing [FiniteDifference], [Quadrature],
 * [VectorIntegrals], [ExplicitRungeKutta], [FdBvpSolver], [Heat2DSolver], and [Poisson2DSolver].
 */
object MathCalculusFacade {

  fun limitsAndContinuity(p: MathCalculusParams): MathEvalOutput {
    val (name, targetX, fn, analyticLimit, continuous) = when (p.limitKind.coerceIn(0, 2)) {
      0 -> listOf("sin(x)/x at x=0", 0.0, { x: Double -> if (abs(x) < 1e-12) Double.NaN else sin(x) / x }, 1.0, false)
      1 -> listOf("(x²−1)/(x−1) at x=1", 1.0, { x: Double -> if (abs(x - 1.0) < 1e-12) Double.NaN else (x * x - 1.0) / (x - 1.0) }, 2.0, false)
      else -> listOf("Heaviside jump at x=0", 0.0, { x: Double -> if (x < 0.0) 0.0 else 1.0 }, Double.NaN, false)
    }
    @Suppress("UNCHECKED_CAST")
    val f = fn as (Double) -> Double
    val tx = targetX as Double
    val eps = 1e-4
    val leftLim = f(tx - eps)
    val rightLim = f(tx + eps)
    val jump = abs(rightLim - leftLim)
    val limExists = jump < 1e-2
    val xs = List(121) { i -> tx - 3.0 + 6.0 * i / 120.0 }
    val ys = xs.map { x -> if (abs(x - tx) < 1e-3 && p.limitKind == 2) Double.NaN else f(x) }
    return MathEvalOutput(
      equationReadout = "$name:   lim⁻ = ${MathFmt.num(leftLim, 4)},  lim⁺ = ${MathFmt.num(rightLim, 4)}",
      primaryMetrics = listOf(
        MathMetric("Left lim", MathFmt.num(leftLim, 4)),
        MathMetric("Right lim", MathFmt.num(rightLim, 4)),
        MathMetric("Limit", if (limExists) MathFmt.num(analyticLimit as Double, 4) else "DNE (jump)"),
      ),
      detailMetrics = listOf(
        MathMetric("Jump |L⁺ − L⁻|", MathFmt.sci(jump, 2)),
        MathMetric("Continuity", if (continuous as Boolean) "Continuous" else if (limExists) "Removable hole" else "Jump discontinuity"),
        MathMetric("Probe offset ε", "1.0e−4"),
      ),
      visual = MathVisualPayload.LineChart(
        title = "One-Sided Approach Around x₀ = ${MathFmt.fixed(tx, 1)}",
        xLabel = "x",
        yLabel = "f(x)",
        series = listOf(MathSeries(name as String, xs, ys, MathColorRole.PRIMARY)),
        markers = listOf(
          MathMarker(tx - 0.15, f(tx - 0.15), "L⁻", MathColorRole.SECONDARY),
          MathMarker(tx + 0.15, f(tx + 0.15), "L⁺", MathColorRole.WARNING),
        ),
      ),
      note = if (!limExists) "Left and right limits disagree, so the two-sided limit does not exist." else "Removable singularity: both one-sided limits converge to the same finite value.",
      theorySummary = "A limit lim_{x→x₀} f(x) = L exists iff both left- and right-hand limits equal L. Continuity additionally requires f(x₀) to be defined and equal to L.",
      assumptions = "Evaluated numerically at x₀ ± ε (ε = 10⁻⁴); exact hole excluded from curve plotting.",
    )
  }

  fun differentiation(p: MathCalculusParams): MathEvalOutput {
    val k = p.diffK
    val (name, f, dfExact, d2fExact) = when (p.diffKind.coerceIn(0, 2)) {
      0 -> listOf("sin(kx)", { x: Double -> sin(k * x) }, { x: Double -> k * cos(k * x) }, { x: Double -> -k * k * sin(k * x) })
      1 -> listOf("x³ − kx", { x: Double -> x * x * x - k * x }, { x: Double -> 3.0 * x * x - k }, { x: Double -> 6.0 * x })
      else -> listOf("exp(−kx/2)", { x: Double -> exp(-k * x * 0.5) }, { x: Double -> -0.5 * k * exp(-k * x * 0.5) }, { x: Double -> 0.25 * k * k * exp(-k * x * 0.5) })
    }
    @Suppress("UNCHECKED_CAST")
    val fn = f as (Double) -> Double
    @Suppress("UNCHECKED_CAST")
    val dfe = dfExact as (Double) -> Double
    @Suppress("UNCHECKED_CAST")
    val d2fe = d2fExact as (Double) -> Double
    val x0 = p.x0
    val dfNum = FiniteDifference.firstDerivative(fn, x0, scheme = DerivativeScheme.CENTRAL_4) ?: Double.NaN
    val d2fNum = FiniteDifference.secondDerivative(fn, x0, scheme = DerivativeScheme.CENTRAL_4) ?: Double.NaN
    val err1 = abs(dfNum - dfe(x0))
    val xs = List(101) { i -> -2.0 + 5.0 * i / 100.0 }
    val ys = xs.map(fn)
    val tangentYs = xs.map { x -> fn(x0) + dfNum * (x - x0) }
    val dfYs = xs.map { x -> FiniteDifference.firstDerivative(fn, x, scheme = DerivativeScheme.CENTRAL_4) ?: Double.NaN }
    return MathEvalOutput(
      equationReadout = "f(x) = $name   f′(x₀=${MathFmt.fixed(x0, 2)}) = ${MathFmt.num(dfNum, 4)}",
      primaryMetrics = listOf(
        MathMetric("f′(x₀)", MathFmt.num(dfNum, 4)),
        MathMetric("f″(x₀)", MathFmt.num(d2fNum, 4)),
        MathMetric("|Num − Exact|", MathFmt.sci(err1, 2)),
      ),
      detailMetrics = listOf(
        MathMetric("f(x₀)", MathFmt.num(fn(x0), 4)),
        MathMetric("Exact f″(x₀)", MathFmt.num(d2fe(x0), 4)),
        MathMetric("Stencil", "4th-order central (O(h⁴))"),
      ),
      visual = MathVisualPayload.LineChart(
        title = "Function f(x), Tangent Line at x₀, and Derivative f′(x)",
        xLabel = "x",
        yLabel = "y",
        series = listOf(
          MathSeries("f(x)", xs, ys, MathColorRole.PRIMARY),
          MathSeries("f′(x)", xs, dfYs, MathColorRole.SECONDARY),
          MathSeries("Tangent", xs, tangentYs, MathColorRole.WARNING, dashed = true),
        ),
        markers = listOf(MathMarker(x0, fn(x0), "x₀")),
      ),
      theorySummary = "The derivative f′(x₀) gives the instantaneous rate of change (tangent slope), while f″(x₀) measures curvature/concavity. Computed using FiniteDifference CENTRAL_4.",
      assumptions = "Smooth C⁴ integrand on [−2, 3]; exact reference shown for truncation check.",
    )
  }

  fun partialDifferentiation(p: MathCalculusParams): MathEvalOutput {
    val f: (Vec2) -> Double = { v -> sin(v.x) * cos(v.y) + 0.15 * (v.x * v.x - v.y * v.y) }
    val pt = Vec2(p.x0, p.y0)
    val fx = FiniteDifference.partialX(f, pt, scheme = DerivativeScheme.CENTRAL_4) ?: Double.NaN
    val fy = FiniteDifference.partialY(f, pt, scheme = DerivativeScheme.CENTRAL_4) ?: Double.NaN
    val fxy = FiniteDifference.secondPartial(f, pt, Axis2D.X, Axis2D.Y, scheme = DerivativeScheme.CENTRAL_4) ?: Double.NaN
    val exactFx = cos(pt.x) * cos(pt.y) + 0.3 * pt.x
    val exactFy = -sin(pt.x) * sin(pt.y) - 0.3 * pt.y
    val exactFxy = -cos(pt.x) * sin(pt.y)
    val nx = 24
    val values = DoubleArray(nx * nx)
    for (iy in 0 until nx) {
      val y = -2.5 + 5.0 * iy / (nx - 1)
      for (ix in 0 until nx) {
        val x = -2.5 + 5.0 * ix / (nx - 1)
        values[iy * nx + ix] = f(Vec2(x, y))
      }
    }
    return MathEvalOutput(
      equationReadout = "f(x,y) = sin(x)cos(y) + 0.15(x²−y²)   at (${MathFmt.fixed(pt.x, 2)}, ${MathFmt.fixed(pt.y, 2)})",
      primaryMetrics = listOf(
        MathMetric("∂f/∂x", MathFmt.num(fx, 4)),
        MathMetric("∂f/∂y", MathFmt.num(fy, 4)),
        MathMetric("∂²f/∂x∂y", MathFmt.num(fxy, 4)),
      ),
      detailMetrics = listOf(
        MathMetric("Err ∂f/∂x", MathFmt.sci(abs(fx - exactFx), 2)),
        MathMetric("Err ∂f/∂y", MathFmt.sci(abs(fy - exactFy), 2)),
        MathMetric("Err ∂²f/∂x∂y", MathFmt.sci(abs(fxy - exactFxy), 2)),
        MathMetric("Clairaut check", "f_xy = f_yx (smooth C²)"),
      ),
      visual = MathVisualPayload.ScalarHeatmap2D(
        title = "Surface f(x, y) Over [−2.5, 2.5]²",
        xLabel = "x",
        yLabel = "y",
        xMin = -2.5,
        xMax = 2.5,
        yMin = -2.5,
        yMax = 2.5,
        nx = nx,
        ny = nx,
        values = values,
        diverging = true,
        overlay = MathCurveOverlay(listOf(pt.x), listOf(pt.y), MathColorRole.WARNING, "(x₀,y₀)"),
      ),
      theorySummary = "Partial derivatives hold all other independent variables constant to isolate directional sensitivity along each coordinate axis. By Schwarz/Clairaut's theorem, mixed partials commute for C² functions.",
      assumptions = "Evaluated via FiniteDifference.partialX/partialY/mixedPartialXY (CENTRAL_4).",
    )
  }

  fun integration(p: MathCalculusParams): MathEvalOutput {
    val a = p.intLower
    val b = p.intUpper
    if (a > b) {
      return MathEvalOutput(
        equationReadout = "∫[$a, $b] f(x) dx  (invalid bounds)",
        primaryMetrics = listOf(MathMetric("Status", "Error"), MathMetric("a", MathFmt.fixed(a, 2)), MathMetric("b", MathFmt.fixed(b, 2))),
        detailMetrics = emptyList(),
        visual = MathVisualPayload.LineChart("Invalid Integration Bounds", "x", "f(x)", emptyList()),
        errorMessage = "Lower bound a must be ≤ upper bound b.",
        theorySummary = "Definite integration requires ordered bounds [a, b] (reversing bounds negates the integral).",
        assumptions = "Reuses Quadrature.adaptiveSimpson.",
      )
    }
    val (name, fn, exact) = when (p.intFuncKind.coerceIn(0, 2)) {
      0 -> Triple("sin(x) + 1", { x: Double -> sin(x) + 1.0 }, (-cos(b) + b) - (-cos(a) + a))
      1 -> Triple("x²", { x: Double -> x * x }, (b * b * b - a * a * a) / 3.0)
      else -> Triple("exp(−x)", { x: Double -> exp(-x) }, exp(-a) - exp(-b))
    }
    val glRes = Quadrature.gaussLegendre(fn, a, b, GaussLegendreOrder.N8, subintervals = 4)
    val glVal = (glRes as? QuadratureResult.Succeeded)?.value ?: Double.NaN
    val simpRes = Quadrature.adaptiveSimpson(fn, a, b, absTol = 1e-9, relTol = 1e-8)
    val simpVal = (simpRes as? QuadratureResult.Succeeded)?.value ?: Double.NaN
    val evals = (simpRes as? QuadratureResult.Succeeded)?.evaluationCount ?: 0
    val xs = List(101) { i -> a + (b - a) * i / 100.0 }
    val ys = xs.map(fn)
    return MathEvalOutput(
      equationReadout = "∫[${MathFmt.fixed(a, 2)}, ${MathFmt.fixed(b, 2)}] ($name) dx = ${MathFmt.num(glVal, 5)}",
      primaryMetrics = listOf(
        MathMetric("Integral", MathFmt.num(glVal, 5)),
        MathMetric("Abs error", MathFmt.sci(abs(glVal - exact), 2)),
        MathMetric("Simpson evals", evals.toString()),
      ),
      detailMetrics = listOf(
        MathMetric("Exact analytic", MathFmt.num(exact, 6)),
        MathMetric("Adaptive Simpson", MathFmt.num(simpVal, 6)),
        MathMetric("Mean value f̄", if (b > a) MathFmt.num(glVal / (b - a), 4) else "—"),
      ),
      visual = MathVisualPayload.LineChart(
        title = "Signed Area Under $name on [${MathFmt.fixed(a, 2)}, ${MathFmt.fixed(b, 2)}]",
        xLabel = "x",
        yLabel = "f(x)",
        series = listOf(MathSeries(name, xs, ys, MathColorRole.PRIMARY, fillToZero = true)),
      ),
      theorySummary = "Definite integrals accumulate signed area (and physical quantities like work, impulse, or total charge). Reuses Quadrature Gauss–Legendre N8 and Adaptive Simpson.",
      assumptions = "Smooth integrand over closed finite interval [a, b].",
    )
  }

  fun multipleIntegration(p: MathCalculusParams): MathEvalOutput {
    val lx = p.multIntUpperX.coerceAtLeast(0.2)
    val ly = p.multIntUpperY.coerceAtLeast(0.2)
    val fn: (Double, Double) -> Double = { x, y -> x * y + 0.5 * x * x }
    val numRes = Quadrature.integrate2D(fn, 0.0, lx, 0.0, ly, GaussLegendreOrder.N8, xPanels = 2, yPanels = 2)
    val numVal = (numRes as? QuadratureResult.Succeeded)?.value ?: Double.NaN
    val exact = 0.25 * lx * lx * ly * ly + (lx * lx * lx / 6.0) * ly
    val nx = 22
    val values = DoubleArray(nx * nx)
    for (iy in 0 until nx) {
      val y = ly * iy / (nx - 1)
      for (ix in 0 until nx) {
        val x = lx * ix / (nx - 1)
        values[iy * nx + ix] = fn(x, y)
      }
    }
    return MathEvalOutput(
      equationReadout = "∬_[0,${MathFmt.fixed(lx, 1)}]×[0,${MathFmt.fixed(ly, 1)}] (xy + ½x²) dx dy = ${MathFmt.num(numVal, 5)}",
      primaryMetrics = listOf(
        MathMetric("∬ f dA", MathFmt.num(numVal, 5)),
        MathMetric("Area", MathFmt.num(lx * ly, 3)),
        MathMetric("Error", MathFmt.sci(abs(numVal - exact), 2)),
      ),
      detailMetrics = listOf(
        MathMetric("Exact value", MathFmt.num(exact, 6)),
        MathMetric("Avg density", MathFmt.num(numVal / (lx * ly), 4)),
        MathMetric("Evaluations", ((numRes as? QuadratureResult.Succeeded)?.evaluationCount ?: 0).toString()),
      ),
      visual = MathVisualPayload.ScalarHeatmap2D(
        title = "Integrand Density ρ(x, y) = xy + ½x²",
        xLabel = "x",
        yLabel = "y",
        xMin = 0.0,
        xMax = lx,
        yMin = 0.0,
        yMax = ly,
        nx = nx,
        ny = nx,
        values = values,
        diverging = false,
      ),
      theorySummary = "By Fubini's theorem, double integrals over rectangular domains split into iterated 1D integrals, evaluated here via tensor-product Gauss–Legendre quadrature.",
      assumptions = "Continuous integrand on [0, Lx] × [0, Ly].",
    )
  }

  fun lineIntegrals(p: MathCalculusParams): MathEvalOutput {
    val r = p.lineRadius.coerceIn(0.3, 4.0)
    val curve = ParametricCurve2D(
      tStart = 0.0,
      tEnd = 2.0 * PI,
      position = { t -> Vec2(r * cos(t), r * sin(t)) },
      derivative = { t -> Vec2(-r * sin(t), r * cos(t)) },
    )
    val field = if (p.lineNonConservative) {
      VectorField2D { v -> Vec2(-v.y, v.x) }
    } else {
      VectorField2D { v -> Vec2(v.x, v.y) }
    }
    val circRes = VectorIntegrals.vectorLineIntegral2D(field, curve, GaussLegendreOrder.N12, subintervals = 4)
    val arcRes = VectorIntegrals.scalarLineIntegral2D({ 1.0 }, curve, GaussLegendreOrder.N12, subintervals = 4)
    val circ = (circRes as? QuadratureResult.Succeeded)?.value ?: Double.NaN
    val arcLen = (arcRes as? QuadratureResult.Succeeded)?.value ?: Double.NaN
    val expected = if (p.lineNonConservative) 2.0 * PI * r * r else 0.0
    val gn = 9
    val xs = DoubleArray(gn * gn)
    val ys = DoubleArray(gn * gn)
    val u = DoubleArray(gn * gn)
    val v = DoubleArray(gn * gn)
    val lim = (r + 1.0).coerceAtLeast(2.5)
    for (iy in 0 until gn) {
      val y = -lim + 2.0 * lim * iy / (gn - 1)
      for (ix in 0 until gn) {
        val x = -lim + 2.0 * lim * ix / (gn - 1)
        val idx = iy * gn + ix
        xs[idx] = x; ys[idx] = y
        val fv = field.evaluate(Vec2(x, y))
        u[idx] = fv.x; v[idx] = fv.y
      }
    }
    val loopXs = List(73) { i -> r * cos(2.0 * PI * i / 72.0) }
    val loopYs = List(73) { i -> r * sin(2.0 * PI * i / 72.0) }
    return MathEvalOutput(
      equationReadout = "∮_C F · dr = ${MathFmt.num(circ, 4)}   (${if (p.lineNonConservative) "F = (−y, x)" else "F = (x, y)"})",
      primaryMetrics = listOf(
        MathMetric("Circulation", MathFmt.num(circ, 4)),
        MathMetric("Exact value", MathFmt.num(expected, 4)),
        MathMetric("Arc length", MathFmt.num(arcLen, 4)),
      ),
      detailMetrics = listOf(
        MathMetric("Residual", MathFmt.sci(abs(circ - expected), 2)),
        MathMetric("Path", "CCW circle R = ${MathFmt.fixed(r, 2)}"),
        MathMetric("2πR check", MathFmt.num(2.0 * PI * r, 4)),
      ),
      visual = MathVisualPayload.VectorField2DPlot(
        title = "Vector Field & Closed Integration Loop C",
        xLabel = "x",
        yLabel = "y",
        xMin = -lim,
        xMax = lim,
        yMin = -lim,
        yMax = lim,
        gridN = gn,
        xs = xs,
        ys = ys,
        u = u,
        v = v,
        overlays = listOf(MathCurveOverlay(loopXs, loopYs, MathColorRole.WARNING, "C")),
      ),
      theorySummary = "Work/circulation line integrals sum tangential field projection F·dr along a curve C. For the rotational field (−y, x), ∮ F·dr = 2πR²; for the conservative radial field (x, y), ∮ F·dr = 0.",
      assumptions = "Reuses VectorIntegrals.vectorLineIntegral2D & scalarLineIntegral2D.",
    )
  }

  fun surfaceIntegrals(p: MathCalculusParams): MathEvalOutput {
    val r = p.surfRadius.coerceIn(0.3, 4.0)
    // Hemisphere z >= 0
    val hemi = ParametricSurface3D(
      uStart = 0.0,
      uEnd = PI * 0.5,
      vStart = 0.0,
      vEnd = 2.0 * PI,
      position = { theta, phi -> Vec3(r * sin(theta) * cos(phi), r * sin(theta) * sin(phi), r * cos(theta)) },
    )
    val areaRes = VectorIntegrals.scalarSurfaceIntegral3D({ 1.0 }, hemi, GaussLegendreOrder.N8, uPanels = 2, vPanels = 4)
    val fluxRes = VectorIntegrals.fluxIntegral3D({ pt -> Vec3(pt.x, pt.y, pt.z) }, hemi, GaussLegendreOrder.N8, uPanels = 2, vPanels = 4)
    val area = (areaRes as? QuadratureResult.Succeeded)?.value ?: Double.NaN
    val flux = (fluxRes as? QuadratureResult.Succeeded)?.value ?: Double.NaN
    val exactArea = 2.0 * PI * r * r
    val exactFlux = 2.0 * PI * r * r * r
    val nx = 22
    val values = DoubleArray(nx * nx)
    for (iy in 0 until nx) {
      val phi = 2.0 * PI * iy / (nx - 1)
      for (ix in 0 until nx) {
        val theta = (PI * 0.5) * ix / (nx - 1)
        // Normal flux density for F = r is r^3 sin(theta)
        values[iy * nx + ix] = r * r * r * sin(theta)
      }
    }
    return MathEvalOutput(
      equationReadout = "Hemisphere R=${MathFmt.fixed(r, 2)}:   ∬ dS = ${MathFmt.num(area, 4)},   ∬ r·dS = ${MathFmt.num(flux, 4)}",
      primaryMetrics = listOf(
        MathMetric("Area ∬ dS", MathFmt.num(area, 4), "m²"),
        MathMetric("Flux ∬ r·dS", MathFmt.num(flux, 4), "m³"),
        MathMetric("Flux err", MathFmt.sci(abs(flux - exactFlux), 2)),
      ),
      detailMetrics = listOf(
        MathMetric("Exact 2πR²", MathFmt.num(exactArea, 5)),
        MathMetric("Exact 2πR³", MathFmt.num(exactFlux, 5)),
        MathMetric("Area err", MathFmt.sci(abs(area - exactArea), 2)),
      ),
      visual = MathVisualPayload.ScalarHeatmap2D(
        title = "Surface Flux Density R³ sin θ over (θ, φ)",
        xLabel = "Polar θ (rad)",
        yLabel = "Azimuth φ (rad)",
        xMin = 0.0,
        xMax = PI * 0.5,
        yMin = 0.0,
        yMax = 2.0 * PI,
        nx = nx,
        ny = nx,
        values = values,
        diverging = false,
      ),
      theorySummary = "Surface integrals integrate scalar density using |r_u × r_v| du dv or oriented vector flux using (r_u × r_v) du dv, foundational to Gauss's law and radiative flux.",
      assumptions = "Upper hemisphere outward normal; reuses VectorIntegrals.scalarSurfaceIntegral3D & fluxIntegral3D.",
    )
  }

  fun volumeIntegrals(p: MathCalculusParams): MathEvalOutput {
    val a = p.volSide.coerceIn(0.4, 4.0)
    val box = Box3D(0.0, a, 0.0, a, 0.0, a)
    val rhoField = ScalarField3D { pt -> 1.0 + pt.x + 0.5 * pt.y + 0.25 * pt.z }
    val massRes = VectorIntegrals.volumeIntegralCartesian(rhoField, box, GaussLegendreOrder.N8, 1, 1, 1)
    val mass = (massRes as? QuadratureResult.Succeeded)?.value ?: Double.NaN
    val vol = a * a * a
    val exactMass = vol * (1.0 + 0.5 * a + 0.25 * a + 0.125 * a)
    val nx = 20
    val values = DoubleArray(nx * nx)
    for (iy in 0 until nx) {
      val y = a * iy / (nx - 1)
      for (ix in 0 until nx) {
        val x = a * ix / (nx - 1)
        values[iy * nx + ix] = rhoField.evaluate(Vec3(x, y, a * 0.5))
      }
    }
    return MathEvalOutput(
      equationReadout = "M = ∭_[0,L]³ (1 + x + 0.5y + 0.25z) dV = ${MathFmt.num(mass, 4)}",
      primaryMetrics = listOf(
        MathMetric("Total Mass M", MathFmt.num(mass, 4), "kg"),
        MathMetric("Volume L³", MathFmt.num(vol, 3), "m³"),
        MathMetric("Error", MathFmt.sci(abs(mass - exactMass), 2)),
      ),
      detailMetrics = listOf(
        MathMetric("Mean ρ̄", MathFmt.num(mass / vol, 4), "kg/m³"),
        MathMetric("Exact M", MathFmt.num(exactMass, 5), "kg"),
        MathMetric("Cube side L", MathFmt.fixed(a, 2), "m"),
      ),
      visual = MathVisualPayload.ScalarHeatmap2D(
        title = "Mid-Plane Density Slice ρ(x, y, z = L/2)",
        xLabel = "x (m)",
        yLabel = "y (m)",
        xMin = 0.0,
        xMax = a,
        yMin = 0.0,
        yMax = a,
        nx = nx,
        ny = nx,
        values = values,
        diverging = false,
      ),
      theorySummary = "Triple volume integrals sum spatially varying densities (mass, charge, energy) over 3D regions via dV = dx dy dz (Cartesian), ρ dρ dφ dz (cylindrical), or r² sin θ dr dθ dφ (spherical).",
      assumptions = "Reuses VectorIntegrals.volumeIntegralCartesian.",
    )
  }

  fun ordinaryDifferentialEquations(p: MathCalculusParams): MathEvalOutput {
    // Direction field + trajectory for dy/dt = -k y + 0.5 sin(t)
    val k = p.odeRate.coerceAtLeast(0.05)
    val sys = OdeSystem { t, y, dydt -> dydt[0] = -k * y[0] + 0.5 * sin(t) }
    val sol = ExplicitRungeKutta.solve(sys, 0.0, doubleArrayOf(p.odeInitY), p.odeTEnd, ExplicitRkMethod.RK4, OdeStepConfig(p.odeSteps))
    val traj = (sol as? AnalysisResult.Ok)?.value?.trajectory
    val ts = traj?.let { t -> List(t.sampleCount) { i -> t.timeAt(i) } } ?: emptyList()
    val ys = traj?.let { t -> List(t.sampleCount) { i -> t.stateAt(i)[0] } } ?: emptyList()
    val gn = 9
    val xsG = DoubleArray(gn * gn)
    val ysG = DoubleArray(gn * gn)
    val uG = DoubleArray(gn * gn)
    val vG = DoubleArray(gn * gn)
    val yMin = -2.5
    val yMax = maxOf(3.0, p.odeInitY + 0.5)
    for (iy in 0 until gn) {
      val y = yMin + (yMax - yMin) * iy / (gn - 1)
      for (ix in 0 until gn) {
        val t = p.odeTEnd * ix / (gn - 1)
        val idx = iy * gn + ix
        xsG[idx] = t; ysG[idx] = y
        val slope = -k * y + 0.5 * sin(t)
        uG[idx] = 1.0
        vG[idx] = slope
      }
    }
    return MathEvalOutput(
      equationReadout = "dy/dt = −${MathFmt.fixed(k, 2)}y + 0.5 sin(t),   y(0) = ${MathFmt.fixed(p.odeInitY, 2)}",
      primaryMetrics = listOf(
        MathMetric("y(T)", ys.lastOrNull()?.let { MathFmt.num(it, 4) } ?: "—"),
        MathMetric("T_end", MathFmt.fixed(p.odeTEnd, 1), "s"),
        MathMetric("RK4 steps", p.odeSteps.toString()),
      ),
      detailMetrics = listOf(
        MathMetric("Order", "1st-order non-autonomous ODE"),
        MathMetric("RHS evals", ((sol as? AnalysisResult.Ok)?.value?.stats?.rhsEvaluations ?: 0L).toString()),
        MathMetric("Peak |y|", MathFmt.num(ys.maxOfOrNull { abs(it) } ?: 0.0, 3)),
      ),
      visual = MathVisualPayload.VectorField2DPlot(
        title = "Slope Field dy/dt with Integral Curve y(t)",
        xLabel = "t (s)",
        yLabel = "y(t)",
        xMin = 0.0,
        xMax = p.odeTEnd,
        yMin = yMin,
        yMax = yMax,
        gridN = gn,
        xs = xsG,
        ys = ysG,
        u = uG,
        v = vG,
        overlays = listOf(MathCurveOverlay(ts, ys, MathColorRole.WARNING, "y(t)")),
        equalAspect = false,
      ),
      theorySummary = "An ODE relates a function of a single independent variable (typically time t) to its derivatives. The slope field visualizes tangent directions at every (t, y) point.",
      assumptions = "Reuses ExplicitRungeKutta.solve (RK4).",
    )
  }

  fun firstOrderOde(p: MathCalculusParams): MathEvalOutput {
    val k = p.odeRate.coerceAtLeast(0.05)
    val y0 = p.odeInitY
    val tEnd = p.odeTEnd.coerceAtLeast(0.5)
    val sys = OdeSystem { _, y, dydt -> dydt[0] = -k * y[0] }
    val sol = ExplicitRungeKutta.solve(sys, 0.0, doubleArrayOf(y0), tEnd, ExplicitRkMethod.RK4, OdeStepConfig(p.odeSteps))
    val traj = (sol as? AnalysisResult.Ok)?.value?.trajectory
    val ts = traj?.let { t -> List(t.sampleCount) { i -> t.timeAt(i) } } ?: emptyList()
    val ys = traj?.let { t -> List(t.sampleCount) { i -> t.stateAt(i)[0] } } ?: emptyList()
    val exactYs = ts.map { t -> y0 * exp(-k * t) }
    val maxErr = ts.indices.maxOfOrNull { i -> abs(ys[i] - exactYs[i]) } ?: 0.0
    val tau = 1.0 / k
    val tHalf = kotlin.math.ln(2.0) / k
    return MathEvalOutput(
      equationReadout = "dy/dt = −k·y  ⇒  y(t) = y₀ e^(−kt)   (τ = ${MathFmt.num(tau, 3)} s)",
      primaryMetrics = listOf(
        MathMetric("Time const τ", MathFmt.num(tau, 3), "s"),
        MathMetric("Half-life t½", MathFmt.num(tHalf, 3), "s"),
        MathMetric("Max |err|", MathFmt.sci(maxErr, 2)),
      ),
      detailMetrics = listOf(
        MathMetric("y(τ)/y₀", MathFmt.fixed(exp(-1.0), 4)),
        MathMetric("y(T_end)", ys.lastOrNull()?.let { MathFmt.num(it, 4) } ?: "—"),
        MathMetric("Method", "Explicit RK4 vs Analytic"),
      ),
      visual = MathVisualPayload.LineChart(
        title = "First-Order Relaxation / Decay (RK4 vs Exact)",
        xLabel = "t (s)",
        yLabel = "y(t)",
        series = listOf(
          MathSeries("RK4", ts, ys, MathColorRole.PRIMARY),
          MathSeries("Exact", ts, exactYs, MathColorRole.SECONDARY, dashed = true),
        ),
        markers = listOf(MathMarker(tau, y0 * exp(-1.0), "τ")),
      ),
      theorySummary = "Linear first-order decay governs RC discharge, radioactive decay, and Newton cooling. After one time constant τ = 1/k, the state falls to 1/e ≈ 36.8% of y₀.",
      assumptions = "Reuses ExplicitRungeKutta.solve (RK4).",
    )
  }

  fun secondOrderOde(p: MathCalculusParams): MathEvalOutput {
    val zeta = p.odeDamping.coerceAtLeast(0.0)
    val wn = p.odeOmega.coerceAtLeast(0.2)
    val sys = OdeSystem { _, y, dydt ->
      dydt[0] = y[1]
      dydt[1] = -2.0 * zeta * wn * y[1] - wn * wn * y[0]
    }
    val sol = ExplicitRungeKutta.solve(sys, 0.0, doubleArrayOf(p.odeInitY, p.odeInitV), p.odeTEnd, ExplicitRkMethod.RK4, OdeStepConfig(maxOf(80, p.odeSteps)))
    val traj = (sol as? AnalysisResult.Ok)?.value?.trajectory
    val ts = traj?.let { t -> List(t.sampleCount) { i -> t.timeAt(i) } } ?: emptyList()
    val xs = traj?.let { t -> List(t.sampleCount) { i -> t.stateAt(i)[0] } } ?: emptyList()
    val vs = traj?.let { t -> List(t.sampleCount) { i -> t.stateAt(i)[1] } } ?: emptyList()
    val regime = when {
      zeta == 0.0 -> "Undamped"
      zeta < 0.999 -> "Underdamped"
      zeta <= 1.001 -> "Critically damped"
      else -> "Overdamped"
    }
    val wd = if (zeta < 1.0) wn * sqrt(1.0 - zeta * zeta) else 0.0
    return MathEvalOutput(
      equationReadout = "y″ + 2ζω_n y′ + ω_n² y = 0   ($regime)",
      primaryMetrics = listOf(
        MathMetric("Regime", regime),
        MathMetric("ω_d", MathFmt.num(wd, 3), "rad/s"),
        MathMetric("y(T_end)", xs.lastOrNull()?.let { MathFmt.num(it, 3) } ?: "—"),
      ),
      detailMetrics = listOf(
        MathMetric("ζ (damping)", MathFmt.fixed(zeta, 3)),
        MathMetric("ω_n (natural)", MathFmt.fixed(wn, 3), "rad/s"),
        MathMetric("v(T_end)", vs.lastOrNull()?.let { MathFmt.num(it, 3) } ?: "—"),
      ),
      visual = MathVisualPayload.LineChart(
        title = "Second-Order Oscillator Response y(t) & y′(t)",
        xLabel = "t (s)",
        yLabel = "Amplitude",
        series = listOf(
          MathSeries("y(t)", ts, xs, MathColorRole.PRIMARY),
          MathSeries("v(t)", ts, vs, MathColorRole.SECONDARY, dashed = true),
        ),
      ),
      theorySummary = "Second-order linear ODEs model mechanical oscillators and RLC circuits via first-order state-space reduction (y, y′). Damping ratio ζ partitions behavior into under-, critically, and overdamped regimes.",
      assumptions = "Reuses ExplicitRungeKutta.solve (RK4).",
    )
  }

  fun partialDifferentialEquations(p: MathCalculusParams): MathEvalOutput {
    val grid = Grid2D(nx = 17, ny = 17, dx = 1.0 / 16.0, dy = 1.0 / 16.0, x0 = 0.0, y0 = 0.0)
    return if (p.pdeMode == 0) {
      val bcs = BoundarySpec2D.allDirichlet(0.0)
      val alpha = p.pdeDiffusivity.coerceIn(0.02, 0.5)
      val dt = 0.01
      val steps = p.pdeTimeSteps.coerceIn(1, 60)
      val ic: (Double, Double) -> Double = { x, y -> sin(PI * x) * sin(PI * y) }
      val res = Heat2DSolver.solve(grid, alpha, bcs, ic, dt, steps)
      if (res is SparseResult.Ok) {
        val sol = res.value
        val tFinal = dt * steps
        val exactPeak = exp(-2.0 * PI * PI * alpha * tFinal)
        val midIdx = grid.index(8, 8)
        val numPeak = sol.copyFinalField()[midIdx]
        MathEvalOutput(
          equationReadout = "∂u/∂t = α ∇²u   (Crank–Nicolson, t = ${MathFmt.fixed(tFinal, 2)} s)",
          primaryMetrics = listOf(
            MathMetric("Peak u(½,½)", MathFmt.num(numPeak, 4)),
            MathMetric("Analytic peak", MathFmt.num(exactPeak, 4)),
            MathMetric("Error", MathFmt.sci(abs(numPeak - exactPeak), 2)),
          ),
          detailMetrics = listOf(
            MathMetric("Diffusivity α", MathFmt.fixed(alpha, 3), "m²/s"),
            MathMetric("Grid", "17 × 17 FV"),
            MathMetric("Time steps", "$steps (dt=$dt s)"),
          ),
          visual = MathVisualPayload.ScalarHeatmap2D(
            title = "2D Heat Equation u(x, y, t=${MathFmt.fixed(tFinal, 2)})",
            xLabel = "x (m)",
            yLabel = "y (m)",
            xMin = 0.0,
            xMax = 1.0,
            yMin = 0.0,
            yMax = 1.0,
            nx = grid.nx,
            ny = grid.ny,
            values = sol.copyFinalField(),
            diverging = false,
          ),
          theorySummary = "The parabolic 2D heat equation smooths thermal gradients exponentially with eigenmode decay exp(−2π²αt). Solved unconditionally stably via finite-volume Crank–Nicolson.",
          assumptions = "Reuses Heat2DSolver (PdeGrid2D).",
        )
      } else {
        MathEvalOutput("Heat PDE failed", emptyList(), emptyList(), MathVisualPayload.BarChart("Error", "", "", emptyList()), errorMessage = "Heat2DSolver failed: $res", theorySummary = "", assumptions = "")
      }
    } else {
      val bcs = BoundarySpec2D(
        left = BoundaryCondition2D.Dirichlet.constant(0.0),
        right = BoundaryCondition2D.Dirichlet.constant(1.0),
        bottom = BoundaryCondition2D.Dirichlet.constant(0.0),
        top = BoundaryCondition2D.Dirichlet.constant(0.0),
      )
      val res = Poisson2DSolver.solveLaplace(grid, bcs)
      if (res is SparseResult.Ok) {
        val field = res.value.copyField()
        MathEvalOutput(
          equationReadout = "∇²u = 0   (Elliptic Laplace BVP, u_right = 1)",
          primaryMetrics = listOf(
            MathMetric("Center u(½,½)", MathFmt.num(field[grid.index(8, 8)], 4)),
            MathMetric("Max u", MathFmt.num(field.maxOrNull() ?: 0.0, 3)),
            MathMetric("Grid", "17 × 17 FV"),
          ),
          detailMetrics = listOf(
            MathMetric("Left/Top/Bot", "Dirichlet u = 0"),
            MathMetric("Right", "Dirichlet u = 1"),
            MathMetric("Maximum principle", "0 ≤ u ≤ 1 holds inside"),
          ),
          visual = MathVisualPayload.ScalarHeatmap2D(
            title = "2D Laplace Steady-State Field u(x, y)",
            xLabel = "x (m)",
            yLabel = "y (m)",
            xMin = 0.0,
            xMax = 1.0,
            yMin = 0.0,
            yMax = 1.0,
            nx = grid.nx,
            ny = grid.ny,
            values = field,
            diverging = false,
          ),
          theorySummary = "The elliptic Laplace equation ∇²u = 0 governs steady-state conduction and electrostatic potentials, satisfying the extremum principle with no interior local maxima or minima.",
          assumptions = "Reuses Poisson2DSolver.solveLaplace (PdeGrid2D).",
        )
      } else {
        MathEvalOutput("Laplace PDE failed", emptyList(), emptyList(), MathVisualPayload.BarChart("Error", "", "", emptyList()), errorMessage = "Poisson2DSolver failed: $res", theorySummary = "", assumptions = "")
      }
    }
  }

  fun boundaryConditions(p: MathCalculusParams): MathEvalOutput {
    val leftBc: FdBoundaryCondition
    val rightBc: FdBoundaryCondition
    val bcDesc: String
    when (p.bcKind.coerceIn(0, 2)) {
      0 -> {
        leftBc = FdBoundaryCondition.Dirichlet(p.bcLeftVal)
        rightBc = FdBoundaryCondition.Dirichlet(p.bcRightVal)
        bcDesc = "Dirichlet–Dirichlet"
      }
      1 -> {
        leftBc = FdBoundaryCondition.Dirichlet(p.bcLeftVal)
        rightBc = FdBoundaryCondition.Neumann(p.bcRightVal)
        bcDesc = "Dirichlet–Neumann"
      }
      else -> {
        leftBc = FdBoundaryCondition.Robin(alpha = 1.0, beta = -0.5, rhs = p.bcLeftVal)
        rightBc = FdBoundaryCondition.Dirichlet(p.bcRightVal)
        bcDesc = "Robin–Dirichlet"
      }
    }
    // Solve y'' = -1 (uniformly loaded beam / internal heat generation) on [0, 1]
    val problem = FdBvpProblem.Linear(
      grid = FdGrid.Uniform(0.0, 1.0, nodeCount = 51),
      leftBc = leftBc,
      rightBc = rightBc,
      p = { 0.0 },
      q = { 0.0 },
      rhs = { -2.0 },
    )
    return when (val res = FdBvpSolver.solve(problem, FdBvpConfig(nodeCount = 51))) {
      is FdBvpResult.Ok -> {
        val sol = res.solution
        val xs = sol.copyX().toList()
        val ys = sol.copyY().toList()
        MathEvalOutput(
          equationReadout = "y″ = −2 on [0,1]   ($bcDesc)",
          primaryMetrics = listOf(
            MathMetric("y(0)", MathFmt.num(ys.first(), 4)),
            MathMetric("y(1)", MathFmt.num(ys.last(), 4)),
            MathMetric("Peak y", MathFmt.num(ys.maxOrNull() ?: 0.0, 4)),
          ),
          detailMetrics = listOf(
            MathMetric("Max residual", MathFmt.sci(sol.diagnostics.residualInfNorm, 2)),
            MathMetric("Nodes", xs.size.toString()),
            MathMetric("Solve mode", sol.diagnostics.linearSolveMode.name),
          ),
          visual = MathVisualPayload.LineChart(
            title = "1D BVP Solution Under $bcDesc Conditions",
            xLabel = "x",
            yLabel = "y(x)",
            series = listOf(MathSeries("y(x)", xs, ys, MathColorRole.PRIMARY)),
            markers = listOf(
              MathMarker(xs.first(), ys.first(), "BC_L", MathColorRole.SECONDARY),
              MathMarker(xs.last(), ys.last(), "BC_R", MathColorRole.WARNING),
            ),
          ),
          theorySummary = "Boundary conditions constrain differential equations at domain edges: Dirichlet fixes values (y), Neumann fixes flux/slope (y′), and Robin couples both (αy + βy′ = g).",
          assumptions = "Reuses FdBvpSolver (equilibrated pivoted tridiagonal solve).",
        )
      }
      is FdBvpResult.Err -> MathEvalOutput(
        equationReadout = "BVP failed ($bcDesc)",
        primaryMetrics = listOf(MathMetric("Status", "Error")),
        detailMetrics = listOf(MathMetric("Detail", res.failure.toString())),
        visual = MathVisualPayload.LineChart("BVP Error", "x", "y", emptyList()),
        errorMessage = res.failure.toString(),
        theorySummary = "",
        assumptions = "Reuses FdBvpSolver.",
      )
    }
  }

  fun initialValueProblems(p: MathCalculusParams): MathEvalOutput {
    val y0 = p.odeInitY
    val tEnd = p.odeTEnd.coerceAtLeast(1.0)
    val k = p.odeRate.coerceAtLeast(0.1)
    val sys = OdeSystem { _, y, dydt -> dydt[0] = -k * y[0] }
    val eulerSol = ExplicitRungeKutta.solve(sys, 0.0, doubleArrayOf(y0), tEnd, ExplicitRkMethod.EULER, OdeStepConfig(20))
    val rk4Sol = ExplicitRungeKutta.solve(sys, 0.0, doubleArrayOf(y0), tEnd, ExplicitRkMethod.RK4, OdeStepConfig(20))
    val tE = (eulerSol as? AnalysisResult.Ok)?.value?.trajectory
    val tR = (rk4Sol as? AnalysisResult.Ok)?.value?.trajectory
    val ts = tR?.let { List(it.sampleCount) { i -> it.timeAt(i) } } ?: emptyList()
    val yEuler = tE?.let { List(it.sampleCount) { i -> it.stateAt(i)[0] } } ?: emptyList()
    val yRk4 = tR?.let { List(it.sampleCount) { i -> it.stateAt(i)[0] } } ?: emptyList()
    val yExact = ts.map { t -> y0 * exp(-k * t) }
    val eErr = ts.indices.maxOfOrNull { i -> abs(yEuler[i] - yExact[i]) } ?: 0.0
    val rErr = ts.indices.maxOfOrNull { i -> abs(yRk4[i] - yExact[i]) } ?: 0.0
    return MathEvalOutput(
      equationReadout = "IVP: y′ = −${MathFmt.fixed(k, 2)}y,  y(0) = ${MathFmt.fixed(y0, 2)}   (20 steps)",
      primaryMetrics = listOf(
        MathMetric("Euler max err", MathFmt.sci(eErr, 2)),
        MathMetric("RK4 max err", MathFmt.sci(rErr, 2)),
        MathMetric("Ratio E/RK4", if (rErr > 1e-16) MathFmt.num(eErr / rErr, 0) else ">1e10", "×"),
      ),
      detailMetrics = listOf(
        MathMetric("Step size h", MathFmt.fixed(tEnd / 20.0, 3), "s"),
        MathMetric("Unique solution?", "Yes (Lipschitz constant = k)"),
        MathMetric("Initial state", "y(0) = ${MathFmt.fixed(y0, 2)}"),
      ),
      visual = MathVisualPayload.LineChart(
        title = "IVP Solver Accuracy Comparison (Euler vs RK4 vs Exact)",
        xLabel = "t (s)",
        yLabel = "y(t)",
        series = listOf(
          MathSeries("Euler (O(h))", ts, yEuler, MathColorRole.WARNING, dashed = true),
          MathSeries("RK4 (O(h⁴))", ts, yRk4, MathColorRole.PRIMARY),
          MathSeries("Exact", ts, yExact, MathColorRole.SECONDARY, dashed = true),
        ),
        markers = listOf(MathMarker(0.0, y0, "IVP y₀")),
      ),
      theorySummary = "By the Picard–Lindelöf theorem, Lipschitz-continuous ODEs admit a unique trajectory from each initial state y(t₀) = y₀. Comparing Euler and RK4 highlights local/global truncation order.",
      assumptions = "Reuses ExplicitRungeKutta (EULER and RK4) with fixed N = 20 steps.",
    )
  }
}
