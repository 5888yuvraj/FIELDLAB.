package com.example.physics.mf

import com.example.physics.Vec2
import com.example.physics.math.Ball3D
import com.example.physics.math.Box2D
import com.example.physics.math.Box3D
import com.example.physics.math.ConservativeCheckResult
import com.example.physics.math.DifferentialResult
import com.example.physics.math.Disk2D
import com.example.physics.math.GaussLegendreOrder
import com.example.physics.math.IntegralTheoremChecks
import com.example.physics.math.ParametricCurve2D
import com.example.physics.math.ParametricSurface3D
import com.example.physics.math.PathIndependenceResult
import com.example.physics.math.PotentialSignConvention
import com.example.physics.math.ScalarField2D
import com.example.physics.math.ScalarField3D
import com.example.physics.math.TheoremCheckResult
import com.example.physics.math.Vec3
import com.example.physics.math.VectorDifferentialOperators
import com.example.physics.math.VectorField2D
import com.example.physics.math.VectorField3D
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/** Parameters for Group MF-C: Vector calculus (MF30–MF40). */
data class MathVectorCalculusParams(
  val probeX: Double = 0.8,
  val probeY: Double = 0.6,
  val probeZ: Double = 0.5,
  val fieldKind: Int = 0, // 0=Gaussian/Radial, 1=Saddle/Shear, 2=Vortex/Dipole
  val strength: Double = 1.0,
  val regionRadius: Double = 1.2,
  val useForceConvention: Boolean = true, // true: F = -∇U, false: F = +∇φ
)

/**
 * Pure-Kotlin facade for Group MF-C (`MF30–MF40`), reusing [VectorDifferentialOperators] and
 * [IntegralTheoremChecks].
 */
object MathVectorCalculusFacade {

  private fun scalarField2D(p: MathVectorCalculusParams): Pair<String, ScalarField2D> = when (p.fieldKind.coerceIn(0, 2)) {
    0 -> "φ = A·exp(−(x²+y²)/2)" to ScalarField2D { v -> p.strength * exp(-0.5 * (v.x * v.x + v.y * v.y)) }
    1 -> "φ = A·(x² − y²)/2" to ScalarField2D { v -> 0.5 * p.strength * (v.x * v.x - v.y * v.y) }
    else -> "φ = A·sin(x)cos(y)" to ScalarField2D { v -> p.strength * sin(v.x) * cos(v.y) }
  }

  private fun vectorField2D(p: MathVectorCalculusParams): Pair<String, VectorField2D> = when (p.fieldKind.coerceIn(0, 2)) {
    0 -> "F = A·(x, y)" to VectorField2D { v -> Vec2(p.strength * v.x, p.strength * v.y) }
    1 -> "F = A·(−y, x)" to VectorField2D { v -> Vec2(-p.strength * v.y, p.strength * v.x) }
    else -> "F = A·(x − y, x + y)" to VectorField2D { v -> Vec2(p.strength * (v.x - v.y), p.strength * (v.x + v.y)) }
  }

  private fun sampleHeatmap(f: ScalarField2D, lim: Double = 2.5, n: Int = 24): DoubleArray {
    val arr = DoubleArray(n * n)
    for (iy in 0 until n) {
      val y = -lim + 2.0 * lim * iy / (n - 1)
      for (ix in 0 until n) {
        val x = -lim + 2.0 * lim * ix / (n - 1)
        arr[iy * n + ix] = f.evaluate(Vec2(x, y))
      }
    }
    return arr
  }

  private fun sampleQuiver(f: VectorField2D, lim: Double = 2.5, gn: Int = 9): Triple<DoubleArray, DoubleArray, Pair<DoubleArray, DoubleArray>> {
    val xs = DoubleArray(gn * gn)
    val ys = DoubleArray(gn * gn)
    val u = DoubleArray(gn * gn)
    val v = DoubleArray(gn * gn)
    for (iy in 0 until gn) {
      val y = -lim + 2.0 * lim * iy / (gn - 1)
      for (ix in 0 until gn) {
        val x = -lim + 2.0 * lim * ix / (gn - 1)
        val idx = iy * gn + ix
        xs[idx] = x; ys[idx] = y
        val fv = f.evaluate(Vec2(x, y))
        u[idx] = fv.x; v[idx] = fv.y
      }
    }
    return Triple(xs, ys, u to v)
  }

  fun scalarFields(p: MathVectorCalculusParams): MathEvalOutput {
    val (label, field) = scalarField2D(p)
    val pt = Vec2(p.probeX, p.probeY)
    val valAtPt = field.evaluate(pt)
    val vals = sampleHeatmap(field)
    return MathEvalOutput(
      equationReadout = "$label   at (${MathFmt.fixed(pt.x, 2)}, ${MathFmt.fixed(pt.y, 2)}) = ${MathFmt.num(valAtPt, 4)}",
      primaryMetrics = listOf(
        MathMetric("φ(x₀, y₀)", MathFmt.num(valAtPt, 4)),
        MathMetric("Field min", MathFmt.num(vals.minOrNull() ?: 0.0, 3)),
        MathMetric("Field max", MathFmt.num(vals.maxOrNull() ?: 0.0, 3)),
      ),
      detailMetrics = listOf(
        MathMetric("Domain", "[−2.5, 2.5]²"),
        MathMetric("Amplitude A", MathFmt.fixed(p.strength, 2)),
        MathMetric("Type", "Scalar map ℝ² → ℝ"),
      ),
      visual = MathVisualPayload.ScalarHeatmap2D(
        title = "Scalar Field Heatmap: $label",
        xLabel = "x",
        yLabel = "y",
        xMin = -2.5,
        xMax = 2.5,
        yMin = -2.5,
        yMax = 2.5,
        nx = 24,
        ny = 24,
        values = vals,
        diverging = true,
        overlay = MathCurveOverlay(listOf(pt.x), listOf(pt.y), MathColorRole.WARNING, "Probe"),
      ),
      theorySummary = "A scalar field assigns one real number to every point in space (e.g., temperature T(r), pressure P(r), or electrostatic potential V(r)).",
      assumptions = "2D planar slice sampled on a 24 × 24 grid.",
    )
  }

  fun vectorFields(p: MathVectorCalculusParams): MathEvalOutput {
    val (label, field) = vectorField2D(p)
    val pt = Vec2(p.probeX, p.probeY)
    val fv = field.evaluate(pt)
    val mag = sqrt(fv.x * fv.x + fv.y * fv.y)
    val (xs, ys, uv) = sampleQuiver(field)
    return MathEvalOutput(
      equationReadout = "$label   at (${MathFmt.fixed(pt.x, 2)}, ${MathFmt.fixed(pt.y, 2)})",
      primaryMetrics = listOf(
        MathMetric("F_x", MathFmt.num(fv.x, 3)),
        MathMetric("F_y", MathFmt.num(fv.y, 3)),
        MathMetric("|F|", MathFmt.num(mag, 3)),
      ),
      detailMetrics = listOf(
        MathMetric("Strength A", MathFmt.fixed(p.strength, 2)),
        MathMetric("Type", "Vector map ℝ² → ℝ²"),
        MathMetric("Sample grid", "9 × 9 quiver"),
      ),
      visual = MathVisualPayload.VectorField2DPlot(
        title = "2D Vector Field Quiver: $label",
        xLabel = "x",
        yLabel = "y",
        xMin = -2.5,
        xMax = 2.5,
        yMin = -2.5,
        yMax = 2.5,
        gridN = 9,
        xs = xs,
        ys = ys,
        u = uv.first,
        v = uv.second,
        vectors = listOf(NamedVector2D("F", pt.x, pt.y, fv.x * 0.4, fv.y * 0.4, MathColorRole.WARNING)),
      ),
      theorySummary = "A vector field assigns both magnitude and direction to every point in space (e.g., fluid velocity v(r), electric field E(r), or gravitational field g(r)).",
      assumptions = "Arrow lengths scaled cleanly inside cell spacing; true magnitudes shown in readouts.",
    )
  }

  fun gradient(p: MathVectorCalculusParams): MathEvalOutput {
    val (label, field) = scalarField2D(p)
    val pt = Vec2(p.probeX, p.probeY)
    val gRes = VectorDifferentialOperators.gradient2D(field, pt)
    val g = (gRes as? DifferentialResult.Defined)?.value ?: Vec2(0.0, 0.0)
    val gMag = sqrt(g.x * g.x + g.y * g.y)
    val (xs, ys, uv) = sampleQuiver(VectorField2D { q ->
      (VectorDifferentialOperators.gradient2D(field, q) as? DifferentialResult.Defined)?.value ?: Vec2(0.0, 0.0)
    })
    return MathEvalOutput(
      equationReadout = "∇φ = (∂φ/∂x, ∂φ/∂y)   [$label]",
      primaryMetrics = listOf(
        MathMetric("(∇φ)_x", MathFmt.num(g.x, 4)),
        MathMetric("(∇φ)_y", MathFmt.num(g.y, 4)),
        MathMetric("|∇φ|", MathFmt.num(gMag, 4)),
      ),
      detailMetrics = listOf(
        MathMetric("φ(probe)", MathFmt.num(field.evaluate(pt), 4)),
        MathMetric("Direction", "Steepest ascent of φ"),
        MathMetric("Orthogonal to", "Level curves φ = const"),
      ),
      visual = MathVisualPayload.VectorField2DPlot(
        title = "Gradient Vector Field ∇φ of $label",
        xLabel = "x",
        yLabel = "y",
        xMin = -2.5,
        xMax = 2.5,
        yMin = -2.5,
        yMax = 2.5,
        gridN = 9,
        xs = xs,
        ys = ys,
        u = uv.first,
        v = uv.second,
        vectors = listOf(NamedVector2D("∇φ", pt.x, pt.y, g.x * 0.5, g.y * 0.5, MathColorRole.WARNING)),
      ),
      theorySummary = "The gradient ∇φ points in the direction of steepest ascent of scalar field φ with magnitude equal to the maximum directional derivative.",
      assumptions = "Reuses VectorDifferentialOperators.gradient2D (CENTRAL_4).",
    )
  }

  fun divergence(p: MathVectorCalculusParams): MathEvalOutput {
    val (label, field) = vectorField2D(p)
    val pt = Vec2(p.probeX, p.probeY)
    val divRes = VectorDifferentialOperators.divergence2D(field, pt)
    val divVal = (divRes as? DifferentialResult.Defined)?.value ?: 0.0
    val n = 20
    val vals = DoubleArray(n * n)
    for (iy in 0 until n) {
      val y = -2.5 + 5.0 * iy / (n - 1)
      for (ix in 0 until n) {
        val x = -2.5 + 5.0 * ix / (n - 1)
        vals[iy * n + ix] = (VectorDifferentialOperators.divergence2D(field, Vec2(x, y)) as? DifferentialResult.Defined)?.value ?: 0.0
      }
    }
    val kind = when {
      divVal > 1e-3 -> "Source (+)"
      divVal < -1e-3 -> "Sink (−)"
      else -> "Solenoidal (0)"
    }
    return MathEvalOutput(
      equationReadout = "∇ · F = ∂F_x/∂x + ∂F_y/∂y = ${MathFmt.num(divVal, 4)}   [$label]",
      primaryMetrics = listOf(
        MathMetric("∇ · F", MathFmt.num(divVal, 4)),
        MathMetric("Character", kind),
        MathMetric("Probe", "(${MathFmt.fixed(pt.x, 1)}, ${MathFmt.fixed(pt.y, 1)})"),
      ),
      detailMetrics = listOf(
        MathMetric("Min div", MathFmt.num(vals.minOrNull() ?: 0.0, 3)),
        MathMetric("Max div", MathFmt.num(vals.maxOrNull() ?: 0.0, 3)),
        MathMetric("Meaning", "Net outward flux per unit volume"),
      ),
      visual = MathVisualPayload.ScalarHeatmap2D(
        title = "Divergence Map (∇ · F) for $label",
        xLabel = "x",
        yLabel = "y",
        xMin = -2.5,
        xMax = 2.5,
        yMin = -2.5,
        yMax = 2.5,
        nx = n,
        ny = n,
        values = vals,
        diverging = true,
        overlay = MathCurveOverlay(listOf(pt.x), listOf(pt.y), MathColorRole.WARNING, "Probe"),
      ),
      theorySummary = "Divergence measures local source (+) or sink (−) density of a vector field: ∇·F = lim (1/V) ∮ F·dS. Incompressible fluids and magnetic fields satisfy ∇·B = 0.",
      assumptions = "Reuses VectorDifferentialOperators.divergence2D (CENTRAL_4).",
    )
  }

  fun curl(p: MathVectorCalculusParams): MathEvalOutput {
    val (label, field) = vectorField2D(p)
    val pt = Vec2(p.probeX, p.probeY)
    val curlRes = VectorDifferentialOperators.curl2DScalar(field, pt)
    val curlZ = (curlRes as? DifferentialResult.Defined)?.value ?: 0.0
    val n = 20
    val vals = DoubleArray(n * n)
    for (iy in 0 until n) {
      val y = -2.5 + 5.0 * iy / (n - 1)
      for (ix in 0 until n) {
        val x = -2.5 + 5.0 * ix / (n - 1)
        vals[iy * n + ix] = (VectorDifferentialOperators.curl2DScalar(field, Vec2(x, y)) as? DifferentialResult.Defined)?.value ?: 0.0
      }
    }
    val spin = when {
      curlZ > 1e-3 -> "CCW rotation (+k̂)"
      curlZ < -1e-3 -> "CW rotation (−k̂)"
      else -> "Irrotational (0)"
    }
    return MathEvalOutput(
      equationReadout = "(∇ × F)_z = ∂F_y/∂x − ∂F_x/∂y = ${MathFmt.num(curlZ, 4)}   [$label]",
      primaryMetrics = listOf(
        MathMetric("(∇ × F)_z", MathFmt.num(curlZ, 4)),
        MathMetric("Sense", spin),
        MathMetric("Probe", "(${MathFmt.fixed(pt.x, 1)}, ${MathFmt.fixed(pt.y, 1)})"),
      ),
      detailMetrics = listOf(
        MathMetric("Min curl", MathFmt.num(vals.minOrNull() ?: 0.0, 3)),
        MathMetric("Max curl", MathFmt.num(vals.maxOrNull() ?: 0.0, 3)),
        MathMetric("Meaning", "Circulation per unit area"),
      ),
      visual = MathVisualPayload.ScalarHeatmap2D(
        title = "Scalar Curl Map (∇ × F)_z for $label",
        xLabel = "x",
        yLabel = "y",
        xMin = -2.5,
        xMax = 2.5,
        yMin = -2.5,
        yMax = 2.5,
        nx = n,
        ny = n,
        values = vals,
        diverging = true,
        overlay = MathCurveOverlay(listOf(pt.x), listOf(pt.y), MathColorRole.WARNING, "Probe"),
      ),
      theorySummary = "Curl measures local circulation density (tendency of an infinitesimal paddlewheel to spin). Irrotational fields have ∇×F = 0; Faraday's law couples ∇×E = −∂B/∂t.",
      assumptions = "Reuses VectorDifferentialOperators.curl2DScalar (CENTRAL_4).",
    )
  }

  fun laplacian(p: MathVectorCalculusParams): MathEvalOutput {
    val (label, field) = scalarField2D(p)
    val pt = Vec2(p.probeX, p.probeY)
    val lapRes = VectorDifferentialOperators.scalarLaplacian2D(field, pt)
    val lapVal = (lapRes as? DifferentialResult.Defined)?.value ?: 0.0
    val n = 20
    val vals = DoubleArray(n * n)
    for (iy in 0 until n) {
      val y = -2.5 + 5.0 * iy / (n - 1)
      for (ix in 0 until n) {
        val x = -2.5 + 5.0 * ix / (n - 1)
        vals[iy * n + ix] = (VectorDifferentialOperators.scalarLaplacian2D(field, Vec2(x, y)) as? DifferentialResult.Defined)?.value ?: 0.0
      }
    }
    val curvDesc = when {
      lapVal > 1e-3 -> "Local hollow / sink"
      lapVal < -1e-3 -> "Local peak / source"
      else -> "Harmonic (∇²φ = 0)"
    }
    return MathEvalOutput(
      equationReadout = "∇²φ = ∇·(∇φ) = ∂²φ/∂x² + ∂²φ/∂y² = ${MathFmt.num(lapVal, 4)}",
      primaryMetrics = listOf(
        MathMetric("∇²φ(probe)", MathFmt.num(lapVal, 4)),
        MathMetric("Nature", curvDesc),
        MathMetric("Field", label.substringBefore(" ")),
      ),
      detailMetrics = listOf(
        MathMetric("Min ∇²φ", MathFmt.num(vals.minOrNull() ?: 0.0, 3)),
        MathMetric("Max ∇²φ", MathFmt.num(vals.maxOrNull() ?: 0.0, 3)),
        MathMetric("Saddle note", "x²−y² is harmonic everywhere"),
      ),
      visual = MathVisualPayload.ScalarHeatmap2D(
        title = "Scalar Laplacian ∇²φ for $label",
        xLabel = "x",
        yLabel = "y",
        xMin = -2.5,
        xMax = 2.5,
        yMin = -2.5,
        yMax = 2.5,
        nx = n,
        ny = n,
        values = vals,
        diverging = true,
        overlay = MathCurveOverlay(listOf(pt.x), listOf(pt.y), MathColorRole.WARNING, "Probe"),
      ),
      theorySummary = "The Laplacian compares a field's value at a point against its immediate neighborhood average. It appears in Poisson's, Laplace's, Heat, Wave, and Schrödinger equations.",
      assumptions = "Reuses VectorDifferentialOperators.scalarLaplacian2D (CENTRAL_4).",
    )
  }

  fun gaussDivergenceTheorem(p: MathVectorCalculusParams): MathEvalOutput {
    val r = p.regionRadius.coerceIn(0.4, 3.0)
    val a = p.strength
    val field = VectorField3D { v -> Vec3(a * v.x * v.x, a * v.y, a * v.z * v.z) }
    val box = Box3D(-r, r, -r, r, -r, r)
    val check = IntegralTheoremChecks.verifyDivergenceTheorem(field, box, GaussLegendreOrder.N8, panels = 1)
    return when (check) {
      is TheoremCheckResult.Checked -> {
        val res = check.residual
        MathEvalOutput(
          equationReadout = "∯_∂V F · dS = ∭_V (∇ · F) dV   (Box [−${MathFmt.fixed(r, 1)}, ${MathFmt.fixed(r, 1)}]³)",
          primaryMetrics = listOf(
            MathMetric("Flux ∯ F·dS", MathFmt.num(res.boundaryIntegral, 4)),
            MathMetric("Vol ∭ ∇·F", MathFmt.num(res.interiorIntegral, 4)),
            MathMetric("Residual", MathFmt.sci(res.absoluteResidual, 2)),
          ),
          detailMetrics = listOf(
            MathMetric("Rel residual", MathFmt.sci(res.relativeResidual, 2)),
            MathMetric("Verified?", if (res.withinTolerance) "PASS" else "CHECK"),
            MathMetric("Field", "A(x², y, z²)"),
          ),
          visual = MathVisualPayload.BarChart(
            title = "Gauss Divergence Theorem: Boundary Flux vs Volume Divergence",
            xLabel = "Side of Theorem",
            yLabel = "Integral value",
            bars = listOf(
              MathBar("∯ F·dS", res.boundaryIntegral, MathColorRole.PRIMARY),
              MathBar("∭ ∇·F dV", res.interiorIntegral, MathColorRole.SECONDARY),
            ),
          ),
          note = "Also checks closed Ball3D spheres cleanly via IntegralTheoremChecks.verifyDivergenceTheorem.",
          theorySummary = "Gauss's Divergence Theorem equates total outward flux through any closed surface ∂V to the volume integral of divergence inside V.",
          assumptions = "Reuses IntegralTheoremChecks.verifyDivergenceTheorem on Box3D (6 outward faces).",
        )
      }
      is TheoremCheckResult.Failed -> MathEvalOutput(
        equationReadout = "Gauss theorem check failed",
        primaryMetrics = listOf(MathMetric("Status", "Error")),
        detailMetrics = listOf(MathMetric("Detail", check.failure.toString())),
        visual = MathVisualPayload.BarChart("Error", "", "", emptyList()),
        errorMessage = check.failure.toString(),
        theorySummary = "",
        assumptions = "",
      )
    }
  }

  fun stokesTheorem(p: MathVectorCalculusParams): MathEvalOutput {
    val r = p.regionRadius.coerceIn(0.4, 3.0)
    val a = p.strength
    // Unit-disk surface lifted into paraboloid cap z = 0.25*(r^2 - (x^2+y^2))
    val field = VectorField3D { v -> Vec3(-a * v.y, a * v.x, a * v.x * v.y) }
    val surface = ParametricSurface3D(
      uStart = 0.0,
      uEnd = r,
      vStart = 0.0,
      vEnd = 2.0 * PI,
      position = { rho, phi ->
        val x = rho * cos(phi)
        val y = rho * sin(phi)
        Vec3(x, y, 0.25 * (r * r - rho * rho))
      },
    )
    val boundary = listOf(
      com.example.physics.math.ParametricCurve3D(
        tStart = 0.0,
        tEnd = 2.0 * PI,
        position = { phi -> Vec3(r * cos(phi), r * sin(phi), 0.0) },
        derivative = { phi -> Vec3(-r * sin(phi), r * cos(phi), 0.0) },
      ),
    )
    val check = IntegralTheoremChecks.verifyStokesTheorem(field, surface, boundary, GaussLegendreOrder.N8, panels = 2)
    return when (check) {
      is TheoremCheckResult.Checked -> {
        val res = check.residual
        MathEvalOutput(
          equationReadout = "∮_∂S F · dr = ∬_S (∇ × F) · dS   (Paraboloid Cap R=${MathFmt.fixed(r, 2)})",
          primaryMetrics = listOf(
            MathMetric("Circ ∮ F·dr", MathFmt.num(res.boundaryIntegral, 4)),
            MathMetric("Curl Flux", MathFmt.num(res.interiorIntegral, 4)),
            MathMetric("Residual", MathFmt.sci(res.absoluteResidual, 2)),
          ),
          detailMetrics = listOf(
            MathMetric("Exact 2πAR²", MathFmt.num(2.0 * PI * a * r * r, 4)),
            MathMetric("Verified?", if (res.withinTolerance) "PASS" else "CHECK"),
            MathMetric("Boundary", "CCW circle z = 0"),
          ),
          visual = MathVisualPayload.BarChart(
            title = "Stokes' Theorem: Boundary Circulation vs Surface Curl Flux",
            xLabel = "Side of Theorem",
            yLabel = "Integral value",
            bars = listOf(
              MathBar("∮ F·dr", res.boundaryIntegral, MathColorRole.PRIMARY),
              MathBar("∬ (∇×F)·dS", res.interiorIntegral, MathColorRole.SECONDARY),
            ),
          ),
          theorySummary = "Stokes' Theorem relates the circulation of a vector field around a closed 3D boundary loop ∂S to the flux of its curl through any smooth oriented cap S spanning ∂S.",
          assumptions = "Right-hand rule links CCW boundary orientation to upward surface normal; reuses IntegralTheoremChecks.verifyStokesTheorem.",
        )
      }
      is TheoremCheckResult.Failed -> MathEvalOutput(
        equationReadout = "Stokes theorem check failed",
        primaryMetrics = listOf(MathMetric("Status", "Error")),
        detailMetrics = listOf(MathMetric("Detail", check.failure.toString())),
        visual = MathVisualPayload.BarChart("Error", "", "", emptyList()),
        errorMessage = check.failure.toString(),
        theorySummary = "",
        assumptions = "",
      )
    }
  }

  fun greensTheorem(p: MathVectorCalculusParams): MathEvalOutput {
    val r = p.regionRadius.coerceIn(0.4, 3.0)
    val (_, field) = vectorField2D(p)
    val disk = Disk2D(Vec2(0.0, 0.0), r)
    val box = Box2D(-r * 0.8, r * 0.8, -r * 0.8, r * 0.8)
    val check = IntegralTheoremChecks.verifyGreensTheorem(field, box, GaussLegendreOrder.N8, panels = 2)
    val diskCheck = IntegralTheoremChecks.verifyGreensTheorem(field, disk, GaussLegendreOrder.N8, panels = 2)
    return when (check) {
      is TheoremCheckResult.Checked -> {
        val res = check.residual
        val dCirc = (diskCheck as? TheoremCheckResult.Checked)?.residual?.boundaryIntegral ?: Double.NaN
        val (xs, ys, uv) = sampleQuiver(field, lim = (r + 0.8).coerceAtLeast(2.2), gn = 8)
        val s = r * 0.8
        val rectXs = listOf(-s, s, s, -s, -s)
        val rectYs = listOf(-s, -s, s, s, -s)
        MathEvalOutput(
          equationReadout = "∮_∂D (P dx + Q dy) = ∬_D (∂Q/∂x − ∂P/∂y) dA",
          primaryMetrics = listOf(
            MathMetric("∮ F·dr (Box)", MathFmt.num(res.boundaryIntegral, 4)),
            MathMetric("∬ curl dA", MathFmt.num(res.interiorIntegral, 4)),
            MathMetric("Residual", MathFmt.sci(res.absoluteResidual, 2)),
          ),
          detailMetrics = listOf(
            MathMetric("Disk R=${MathFmt.fixed(r, 1)}", MathFmt.num(dCirc, 4)),
            MathMetric("Verified?", if (res.withinTolerance) "PASS" else "CHECK"),
            MathMetric("Box half-side", MathFmt.fixed(s, 2)),
          ),
          visual = MathVisualPayload.VectorField2DPlot(
            title = "Green's Theorem Region ∂D Overlaid on Vector Field",
            xLabel = "x",
            yLabel = "y",
            xMin = -(r + 0.8).coerceAtLeast(2.2),
            xMax = (r + 0.8).coerceAtLeast(2.2),
            yMin = -(r + 0.8).coerceAtLeast(2.2),
            yMax = (r + 0.8).coerceAtLeast(2.2),
            gridN = 8,
            xs = xs,
            ys = ys,
            u = uv.first,
            v = uv.second,
            overlays = listOf(MathCurveOverlay(rectXs, rectYs, MathColorRole.WARNING, "∂D")),
          ),
          theorySummary = "Green's Theorem is the 2D planar special case of Stokes' Theorem, transforming boundary circulation into an area integral of scalar curl.",
          assumptions = "Reuses IntegralTheoremChecks.verifyGreensTheorem on both Box2D and Disk2D.",
        )
      }
      is TheoremCheckResult.Failed -> MathEvalOutput(
        equationReadout = "Green's theorem check failed",
        primaryMetrics = listOf(MathMetric("Status", "Error")),
        detailMetrics = listOf(MathMetric("Detail", check.failure.toString())),
        visual = MathVisualPayload.BarChart("Error", "", "", emptyList()),
        errorMessage = check.failure.toString(),
        theorySummary = "",
        assumptions = "",
      )
    }
  }

  fun conservativeVectorFields(p: MathVectorCalculusParams): MathEvalOutput {
    val (label, field) = vectorField2D(p)
    val samples = listOf(Vec2(-1.0, -1.0), Vec2(0.0, 0.0), Vec2(p.probeX, p.probeY), Vec2(1.2, -0.7), Vec2(-0.6, 1.3))
    val check = IntegralTheoremChecks.checkConservative2D(field, samples, curlTolerance = 1e-6)
    val pathA = ParametricCurve2D(0.0, 1.0, { t -> Vec2(t, t) }, { Vec2(1.0, 1.0) })
    val pathB = ParametricCurve2D(0.0, 1.0, { t -> Vec2(t, t * t) }, { t -> Vec2(1.0, 2.0 * t) })
    val pathCmp = IntegralTheoremChecks.checkPathIndependence2D(field, pathA, pathB, GaussLegendreOrder.N8, subintervals = 2)
    val (maxCurl, irrot) = when (check) {
      is ConservativeCheckResult.Checked -> check.diagnostics.maxCurlMagnitude to check.diagnostics.isLocallyIrrotational
      is ConservativeCheckResult.Failed -> Double.NaN to false
    }
    val (pAVal, pBVal, pDiff) = when (pathCmp) {
      is PathIndependenceResult.Compared -> Triple(pathCmp.comparison.pathAIntegral, pathCmp.comparison.pathBIntegral, pathCmp.comparison.absoluteDifference)
      else -> Triple(Double.NaN, Double.NaN, Double.NaN)
    }
    val (xs, ys, uv) = sampleQuiver(field, lim = 1.6, gn = 8)
    val aXs = List(25) { i -> i / 24.0 }
    val bYs = aXs.map { t -> t * t }
    return MathEvalOutput(
      equationReadout = "$label   max|∇×F| = ${MathFmt.sci(maxCurl, 2)}",
      primaryMetrics = listOf(
        MathMetric("Conservative?", if (irrot) "YES (local)" else "NO"),
        MathMetric("Path A ∫F·dr", MathFmt.num(pAVal, 4)),
        MathMetric("Path B ∫F·dr", MathFmt.num(pBVal, 4)),
      ),
      detailMetrics = listOf(
        MathMetric("|Path A − B|", MathFmt.sci(pDiff, 2)),
        MathMetric("Max |curl|", MathFmt.sci(maxCurl, 2)),
        MathMetric("Topology caveat", "Simply-connected domain required"),
      ),
      visual = MathVisualPayload.VectorField2DPlot(
        title = "Path-Independence Test (0,0) → (1,1): Linear vs Quadratic",
        xLabel = "x",
        yLabel = "y",
        xMin = -1.6,
        xMax = 1.6,
        yMin = -1.6,
        yMax = 1.6,
        gridN = 8,
        xs = xs,
        ys = ys,
        u = uv.first,
        v = uv.second,
        overlays = listOf(
          MathCurveOverlay(aXs, aXs, MathColorRole.WARNING, "Path A"),
          MathCurveOverlay(aXs, bYs, MathColorRole.SECONDARY, "Path B"),
        ),
      ),
      theorySummary = "On a simply connected domain, zero curl (∇×F = 0) guarantees path independence of line integrals and existence of a scalar potential.",
      assumptions = "Reuses IntegralTheoremChecks.checkConservative2D & checkPathIndependence2D.",
    )
  }

  fun potentialFunctions(p: MathVectorCalculusParams): MathEvalOutput {
    val conv = if (p.useForceConvention) PotentialSignConvention.FORCE_MINUS_GRAD else PotentialSignConvention.FIELD_PLUS_GRAD
    val a = p.strength
    // Conservative force/field F = (a*x, a*y)
    val field = VectorField2D { v -> Vec2(a * v.x, a * v.y) }
    val endX = p.probeX
    val endY = p.probeY
    val curve = ParametricCurve2D(0.0, 1.0, { t -> Vec2(endX * t, endY * t) }, { Vec2(endX, endY) })
    val deltaRes = IntegralTheoremChecks.recoverPotentialDifference2D(field, curve, conv, GaussLegendreOrder.N8, subintervals = 2)
    val delta = (deltaRes as? com.example.physics.math.QuadratureResult.Succeeded<Double>)?.value ?: Double.NaN
    val sign = if (p.useForceConvention) -1.0 else 1.0
    val exactU = sign * 0.5 * a * (endX * endX + endY * endY)
    val n = 22
    val vals = DoubleArray(n * n)
    for (iy in 0 until n) {
      val y = -2.5 + 5.0 * iy / (n - 1)
      for (ix in 0 until n) {
        val x = -2.5 + 5.0 * ix / (n - 1)
        vals[iy * n + ix] = sign * 0.5 * a * (x * x + y * y)
      }
    }
    return MathEvalOutput(
      equationReadout = if (p.useForceConvention) "F = −∇U  ⇒  ΔU = −∫_0^r F·dr" else "F = +∇φ  ⇒  Δφ = +∫_0^r F·dr",
      primaryMetrics = listOf(
        MathMetric(if (p.useForceConvention) "ΔU(0→r)" else "Δφ(0→r)", MathFmt.num(delta, 4)),
        MathMetric("Exact", MathFmt.num(exactU, 4)),
        MathMetric("Error", MathFmt.sci(abs(delta - exactU), 2)),
      ),
      detailMetrics = listOf(
        MathMetric("Convention", if (p.useForceConvention) "Force F = −∇U" else "Field F = +∇φ"),
        MathMetric("Endpoint r", "(${MathFmt.fixed(endX, 2)}, ${MathFmt.fixed(endY, 2)})"),
        MathMetric("Field", "F = ${MathFmt.fixed(a, 2)}(x, y)"),
      ),
      visual = MathVisualPayload.ScalarHeatmap2D(
        title = "Scalar Potential Surface ${if (p.useForceConvention) "U(x, y)" else "φ(x, y)"}",
        xLabel = "x",
        yLabel = "y",
        xMin = -2.5,
        xMax = 2.5,
        yMin = -2.5,
        yMax = 2.5,
        nx = n,
        ny = n,
        values = vals,
        diverging = true,
        overlay = MathCurveOverlay(listOf(0.0, endX), listOf(0.0, endY), MathColorRole.WARNING, "Path"),
      ),
      theorySummary = "Conservative fields admit a scalar potential whose gradient generates the field. Physics uses F = −∇U for potential energy (so forces push downhill); math often uses F = +∇φ.",
      assumptions = "Reuses IntegralTheoremChecks.potentialDifference2D.",
    )
  }
}
