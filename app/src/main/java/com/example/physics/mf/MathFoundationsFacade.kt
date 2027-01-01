package com.example.physics.mf

import com.example.physics.Vec2
import com.example.physics.foundations.PhysicalUnit
import com.example.physics.foundations.SiDimension
import com.example.physics.foundations.UnitConversionResult
import com.example.physics.foundations.UnitsConverter
import com.example.physics.math.AnalysisResult
import com.example.physics.math.CoordinateTransforms
import com.example.physics.math.CylindricalConversionResult
import com.example.physics.math.CylindricalCoord
import com.example.physics.math.ErrorPropagation
import com.example.physics.math.PolarConversionResult
import com.example.physics.math.PolarCoord
import com.example.physics.math.SphericalConversionResult
import com.example.physics.math.SphericalCoord
import com.example.physics.math.UncertainValue
import com.example.physics.math.Vec3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** Parameters for Group MF-A: Mathematical foundations (MF1–MF15). */
data class MathFoundationsParams(
  // Shared vectors A and B
  val ax: Double = 3.0,
  val ay: Double = 2.0,
  val az: Double = 1.0,
  val bx: Double = -1.5,
  val by: Double = 3.0,
  val bz: Double = 2.0,
  val scalarScale: Double = 1.5,
  val subtractVectors: Boolean = false,
  // Coordinates (MF6–MF10)
  val coordX: Double = 2.0,
  val coordY: Double = 1.5,
  val coordZ: Double = 2.5,
  val coordTransformMode: Int = 0, // 0=Cart->Sph, 1=Cart->Cyl, 2=Cart->Polar
  // Graphs & physical relationships (MF11)
  val relKind: Int = 0, // 0=Linear, 1=Quadratic, 2=Inverse, 3=Exponential
  val relGain: Double = 2.0,
  val relParam: Double = 1.0,
  // Dimensional analysis (MF12)
  val dimPresetIndex: Int = 0, // 0=Force (F=ma), 1=Energy (K=mv^2), 2=Pendulum T~L^a g^b, 3=Drag
  val dimMassExp: Int = 1,
  val dimLengthExp: Int = 1,
  val dimTimeExp: Int = -2,
  // SI units & conversions (MF13)
  val unitCategory: Int = 0, // 0=Length, 1=Mass, 2=Energy, 3=Pressure, 4=Temp, 5=Speed
  val unitValue: Double = 12.5,
  val unitFromIdx: Int = 0,
  val unitToIdx: Int = 1,
  // Significant figures (MF14)
  val sigFigValue: Double = 123.4567,
  val sigFigCount: Int = 3,
  // Measurement error & uncertainty (MF15)
  val measA: Double = 10.0,
  val uncA: Double = 0.25,
  val measB: Double = 2.5,
  val uncB: Double = 0.08,
  val uncOp: Int = 0, // 0=Add, 1=Sub, 2=Mul, 3=Div, 4=Power
  val uncExponent: Double = 2.0,
)

/**
 * Pure-Kotlin facade for Group MF-A (`MF1–MF15`), reusing [Vec3], [Vec2], [CoordinateTransforms],
 * [UnitsConverter], [SiDimension], and [ErrorPropagation].
 */
object MathFoundationsFacade {

  fun unitOptionsFor(category: Int): List<PhysicalUnit> = when (category.coerceIn(0, 5)) {
    0 -> listOf(UnitsConverter.METER, UnitsConverter.KILOMETER, UnitsConverter.CENTIMETER, UnitsConverter.MILLIMETER, UnitsConverter.NANOMETER, UnitsConverter.FOOT, UnitsConverter.MILE)
    1 -> listOf(UnitsConverter.KILOGRAM, UnitsConverter.GRAM, UnitsConverter.MILLIGRAM, UnitsConverter.TONNE, UnitsConverter.POUND, UnitsConverter.ATOMIC_MASS_UNIT)
    2 -> listOf(UnitsConverter.JOULE, UnitsConverter.KILOJOULE, UnitsConverter.CALORIE_TH, UnitsConverter.ELECTRON_VOLT, UnitsConverter.KILOWATT_HOUR)
    3 -> listOf(UnitsConverter.PASCAL, UnitsConverter.KILOPASCAL, UnitsConverter.BAR, UnitsConverter.ATMOSPHERE, UnitsConverter.TORR, UnitsConverter.PSI)
    4 -> listOf(UnitsConverter.KELVIN, UnitsConverter.CELSIUS, UnitsConverter.FAHRENHEIT, UnitsConverter.RANKINE)
    else -> listOf(UnitsConverter.M_PER_S, UnitsConverter.KM_PER_H, UnitsConverter.CM_PER_S, UnitsConverter.MPH, UnitsConverter.KNOT)
  }

  fun scalarsAndVectors(p: MathFoundationsParams): MathEvalOutput {
    val a = Vec3(p.ax, p.ay, p.az)
    val mag = a.magnitude()
    val scaled = a * p.scalarScale
    val unit = a.normalizedOrNull()
    val angleDeg = Math.toDegrees(atan2(a.y, a.x))
    return MathEvalOutput(
      equationReadout = "v = (${MathFmt.fixed(a.x, 2)}, ${MathFmt.fixed(a.y, 2)}, ${MathFmt.fixed(a.z, 2)})   |v| = √(x²+y²+z²)",
      primaryMetrics = listOf(
        MathMetric("Magnitude |v|", MathFmt.num(mag, 3), "m"),
        MathMetric("Scaled |k·v|", MathFmt.num(scaled.magnitude(), 3), "m"),
        MathMetric("In-plane θ", MathFmt.fixed(angleDeg, 1), "°"),
      ),
      detailMetrics = listOf(
        MathMetric("Unit vector v̂", unit?.let { "(${MathFmt.fixed(it.x, 3)}, ${MathFmt.fixed(it.y, 3)}, ${MathFmt.fixed(it.z, 3)})" } ?: "Undefined (|v|=0)"),
        MathMetric("Scalar factor k", MathFmt.fixed(p.scalarScale, 2)),
        MathMetric("k·v", "(${MathFmt.fixed(scaled.x, 2)}, ${MathFmt.fixed(scaled.y, 2)}, ${MathFmt.fixed(scaled.z, 2)})", "m"),
        MathMetric("Scalar analogy", "Speed |v| = ${MathFmt.num(mag, 3)} m/s vs velocity v", "non-directional"),
      ),
      visual = MathVisualPayload.VectorField2DPlot(
        title = "XY Projection of Vector v and Scalar Multiple k·v",
        xLabel = "x (m)",
        yLabel = "y (m)",
        xMin = -6.0,
        xMax = 6.0,
        yMin = -6.0,
        yMax = 6.0,
        gridN = 0,
        xs = DoubleArray(0),
        ys = DoubleArray(0),
        u = DoubleArray(0),
        v = DoubleArray(0),
        vectors = listOf(
          NamedVector2D("v", 0.0, 0.0, a.x, a.y, MathColorRole.PRIMARY),
          NamedVector2D("k·v", 0.0, 0.0, scaled.x, scaled.y, MathColorRole.SECONDARY),
        ),
      ),
      note = if (unit == null) "Zero vector has magnitude 0 and no unique unit direction v̂." else null,
      theorySummary = "Scalars carry only magnitude (e.g. mass, temperature), while vectors carry both magnitude and direction. Scaling by k multiplies magnitude by |k| and reverses direction if k < 0.",
      assumptions = "Right-handed Euclidean 3-space with standard L² norm.",
    )
  }

  fun vectorAddSub(p: MathFoundationsParams): MathEvalOutput {
    val a = Vec3(p.ax, p.ay, p.az)
    val b = Vec3(p.bx, p.by, p.bz)
    val r = if (p.subtractVectors) a - b else a + b
    val opSym = if (p.subtractVectors) "−" else "+"
    val bEff = if (p.subtractVectors) -b else b
    val extent = maxOf(4.0, abs(a.x) + abs(b.x), abs(a.y) + abs(b.y), abs(r.x), abs(r.y)) + 1.0
    val bound = extent.coerceAtMost(12.0)
    val triInequalityGap = (a.magnitude() + b.magnitude()) - r.magnitude()
    return MathEvalOutput(
      equationReadout = "R = A $opSym B = (${MathFmt.fixed(r.x, 2)}, ${MathFmt.fixed(r.y, 2)}, ${MathFmt.fixed(r.z, 2)})",
      primaryMetrics = listOf(
        MathMetric("Resultant |R|", MathFmt.num(r.magnitude(), 3), "m"),
        MathMetric("|A| + |B|", MathFmt.num(a.magnitude() + b.magnitude(), 3), "m"),
        MathMetric("θ(R) in XY", MathFmt.fixed(Math.toDegrees(atan2(r.y, r.x)), 1), "°"),
      ),
      detailMetrics = listOf(
        MathMetric("A", "(${MathFmt.fixed(a.x, 2)}, ${MathFmt.fixed(a.y, 2)}, ${MathFmt.fixed(a.z, 2)})", "m"),
        MathMetric(if (p.subtractVectors) "−B" else "B", "(${MathFmt.fixed(bEff.x, 2)}, ${MathFmt.fixed(bEff.y, 2)}, ${MathFmt.fixed(bEff.z, 2)})", "m"),
        MathMetric("Triangle slack", MathFmt.num(triInequalityGap, 4), "m"),
      ),
      visual = MathVisualPayload.VectorField2DPlot(
        title = "Tip-to-Tail Vector ${if (p.subtractVectors) "Subtraction (A − B)" else "Addition (A + B)"}",
        xLabel = "x (m)",
        yLabel = "y (m)",
        xMin = -bound,
        xMax = bound,
        yMin = -bound,
        yMax = bound,
        gridN = 0,
        xs = DoubleArray(0),
        ys = DoubleArray(0),
        u = DoubleArray(0),
        v = DoubleArray(0),
        vectors = listOf(
          NamedVector2D("A", 0.0, 0.0, a.x, a.y, MathColorRole.PRIMARY),
          NamedVector2D(if (p.subtractVectors) "−B" else "B", a.x, a.y, bEff.x, bEff.y, MathColorRole.SECONDARY),
          NamedVector2D("R", 0.0, 0.0, r.x, r.y, MathColorRole.WARNING),
        ),
      ),
      theorySummary = "Vector addition adds corresponding Cartesian components; subtraction adds the negated vector −B. The triangle inequality guarantees |A ± B| ≤ |A| + |B|.",
      assumptions = "XY plane projection shown; full 3D components are evaluated algebraically.",
    )
  }

  fun vectorComponents(p: MathFoundationsParams): MathEvalOutput {
    val a = Vec3(p.ax, p.ay, p.az)
    val mag = a.magnitude()
    val dirCosX = if (mag > 0) a.x / mag else 0.0
    val dirCosY = if (mag > 0) a.y / mag else 0.0
    val dirCosZ = if (mag > 0) a.z / mag else 0.0
    val cosSqSum = dirCosX * dirCosX + dirCosY * dirCosY + dirCosZ * dirCosZ
    val bound = (maxOf(4.0, abs(a.x), abs(a.y)) + 1.0).coerceAtMost(10.0)
    return MathEvalOutput(
      equationReadout = "A = ${MathFmt.fixed(a.x, 2)} î + ${MathFmt.fixed(a.y, 2)} ĵ + ${MathFmt.fixed(a.z, 2)} k̂",
      primaryMetrics = listOf(
        MathMetric("cos α (x)", MathFmt.fixed(dirCosX, 3)),
        MathMetric("cos β (y)", MathFmt.fixed(dirCosY, 3)),
        MathMetric("cos γ (z)", MathFmt.fixed(dirCosZ, 3)),
      ),
      detailMetrics = listOf(
        MathMetric("Magnitude |A|", MathFmt.num(mag, 4), "m"),
        MathMetric("Identity Σ cos²", MathFmt.fixed(cosSqSum, 6)),
        MathMetric("Angles (α, β, γ)", if (mag > 0) "${MathFmt.fixed(Math.toDegrees(acos(dirCosX.coerceIn(-1.0, 1.0))), 1)}°, ${MathFmt.fixed(Math.toDegrees(acos(dirCosY.coerceIn(-1.0, 1.0))), 1)}°, ${MathFmt.fixed(Math.toDegrees(acos(dirCosZ.coerceIn(-1.0, 1.0))), 1)}°" else "Undefined"),
      ),
      visual = MathVisualPayload.VectorField2DPlot(
        title = "Orthogonal Component Resolution in the XY Plane",
        xLabel = "x (m)",
        yLabel = "y (m)",
        xMin = -bound,
        xMax = bound,
        yMin = -bound,
        yMax = bound,
        gridN = 0,
        xs = DoubleArray(0),
        ys = DoubleArray(0),
        u = DoubleArray(0),
        v = DoubleArray(0),
        overlays = listOf(
          MathCurveOverlay(listOf(a.x, a.x), listOf(0.0, a.y), MathColorRole.MUTED, "A_y guide"),
          MathCurveOverlay(listOf(0.0, a.x), listOf(a.y, a.y), MathColorRole.MUTED, "A_x guide"),
        ),
        vectors = listOf(
          NamedVector2D("A_x", 0.0, 0.0, a.x, 0.0, MathColorRole.SECONDARY),
          NamedVector2D("A_y", 0.0, 0.0, 0.0, a.y, MathColorRole.TERTIARY),
          NamedVector2D("A", 0.0, 0.0, a.x, a.y, MathColorRole.PRIMARY),
        ),
      ),
      note = if (mag == 0.0) "Direction cosines are undefined for the zero vector." else null,
      theorySummary = "Every 3D vector resolves uniquely into mutually orthogonal components along î, ĵ, k̂. Direction cosines satisfy cos²α + cos²β + cos²γ = 1.",
      assumptions = "Orthonormal Cartesian basis (î, ĵ, k̂).",
    )
  }

  fun dotProduct(p: MathFoundationsParams): MathEvalOutput {
    val a = Vec3(p.ax, p.ay, p.az)
    val b = Vec3(p.bx, p.by, p.bz)
    val dot = a.dot(b)
    val magA = a.magnitude()
    val magB = b.magnitude()
    val cosTheta = if (magA > 0 && magB > 0) (dot / (magA * magB)).coerceIn(-1.0, 1.0) else null
    val angleDeg = cosTheta?.let { Math.toDegrees(acos(it)) }
    val projScalar = if (magB > 0) dot / magB else null
    val projVec = if (magB > 0) b * (dot / (magB * magB)) else Vec3.ZERO
    val bound = (maxOf(4.0, abs(a.x), abs(a.y), abs(b.x), abs(b.y)) + 1.0).coerceAtMost(10.0)
    return MathEvalOutput(
      equationReadout = "A · B = |A||B| cos θ = ${MathFmt.num(dot, 3)}",
      primaryMetrics = listOf(
        MathMetric("A · B", MathFmt.num(dot, 3), "m²"),
        MathMetric("Angle θ", angleDeg?.let { MathFmt.fixed(it, 1) } ?: "—", "°"),
        MathMetric("proj_B A", projScalar?.let { MathFmt.num(it, 3) } ?: "—", "m"),
      ),
      detailMetrics = listOf(
        MathMetric("cos θ", cosTheta?.let { MathFmt.fixed(it, 4) } ?: "Undefined"),
        MathMetric("Alignment", when {
          cosTheta == null -> "Zero vector"
          abs(cosTheta) < 1e-3 -> "Orthogonal"
          cosTheta > 0.999 -> "Parallel"
          cosTheta < -0.999 -> "Antiparallel"
          cosTheta > 0 -> "Acute (< 90°)"
          else -> "Obtuse (> 90°)"
        }),
        MathMetric("proj vector", "(${MathFmt.fixed(projVec.x, 2)}, ${MathFmt.fixed(projVec.y, 2)}, ${MathFmt.fixed(projVec.z, 2)})", "m"),
      ),
      visual = MathVisualPayload.VectorField2DPlot(
        title = "Vectors A, B and Projection of A onto B (XY slice)",
        xLabel = "x (m)",
        yLabel = "y (m)",
        xMin = -bound,
        xMax = bound,
        yMin = -bound,
        yMax = bound,
        gridN = 0,
        xs = DoubleArray(0),
        ys = DoubleArray(0),
        u = DoubleArray(0),
        v = DoubleArray(0),
        overlays = listOf(
          MathCurveOverlay(listOf(a.x, projVec.x), listOf(a.y, projVec.y), MathColorRole.MUTED, "⊥ drop"),
        ),
        vectors = listOf(
          NamedVector2D("A", 0.0, 0.0, a.x, a.y, MathColorRole.PRIMARY),
          NamedVector2D("B", 0.0, 0.0, b.x, b.y, MathColorRole.SECONDARY),
          NamedVector2D("proj", 0.0, 0.0, projVec.x, projVec.y, MathColorRole.WARNING),
        ),
      ),
      note = if (cosTheta == null) "Angle and projection are undefined when either vector is zero." else "3D dot product includes the z-component; XY projection shows horizontal alignment.",
      theorySummary = "The scalar (dot) product quantifies collinear overlap, defines orthogonality (A·B = 0), and computes mechanical work W = F·d.",
      assumptions = "Standard Euclidean inner product in ℝ³.",
    )
  }

  fun crossProduct(p: MathFoundationsParams): MathEvalOutput {
    val a = Vec3(p.ax, p.ay, p.az)
    val b = Vec3(p.bx, p.by, p.bz)
    val c = a.cross(b)
    val area = c.magnitude()
    val orthoA = c.dot(a)
    val orthoB = c.dot(b)
    val bound = (maxOf(4.0, abs(a.x), abs(a.y), abs(b.x), abs(b.y), abs(a.x + b.x), abs(a.y + b.y)) + 1.0).coerceAtMost(12.0)
    return MathEvalOutput(
      equationReadout = "A × B = (${MathFmt.fixed(c.x, 2)}, ${MathFmt.fixed(c.y, 2)}, ${MathFmt.fixed(c.z, 2)})",
      primaryMetrics = listOf(
        MathMetric("Area |A × B|", MathFmt.num(area, 3), "m²"),
        MathMetric("(A × B)_z", MathFmt.fixed(c.z, 3), "m²"),
        MathMetric("A·(A×B)", MathFmt.sci(orthoA, 2), "m³"),
      ),
      detailMetrics = listOf(
        MathMetric("B·(A×B)", MathFmt.sci(orthoB, 2), "m³"),
        MathMetric("Anticommutativity", "B × A = −(A × B)"),
        MathMetric("Right-hand sign", if (c.z >= 0) "+k̂ out of XY plane" else "−k̂ into XY plane"),
      ),
      visual = MathVisualPayload.VectorField2DPlot(
        title = "Parallelogram Spanned by A & B (Area = |A × B|)",
        xLabel = "x (m)",
        yLabel = "y (m)",
        xMin = -bound,
        xMax = bound,
        yMin = -bound,
        yMax = bound,
        gridN = 0,
        xs = DoubleArray(0),
        ys = DoubleArray(0),
        u = DoubleArray(0),
        v = DoubleArray(0),
        overlays = listOf(
          MathCurveOverlay(
            xs = listOf(0.0, a.x, a.x + b.x, b.x, 0.0),
            ys = listOf(0.0, a.y, a.y + b.y, b.y, 0.0),
            colorRole = MathColorRole.WARNING,
            label = "Parallelogram",
          ),
        ),
        vectors = listOf(
          NamedVector2D("A", 0.0, 0.0, a.x, a.y, MathColorRole.PRIMARY),
          NamedVector2D("B", 0.0, 0.0, b.x, b.y, MathColorRole.SECONDARY),
        ),
      ),
      theorySummary = "The cross product yields a pseudovector perpendicular to both A and B with magnitude |A||B|sin θ equal to the parallelogram area. It governs torque τ = r × F and Lorentz force qv × B.",
      assumptions = "Right-handed Cartesian coordinate convention.",
    )
  }

  fun cartesianCoords(p: MathFoundationsParams): MathEvalOutput {
    val pt = Vec3(p.coordX, p.coordY, p.coordZ)
    val octant = when {
      pt.x >= 0 && pt.y >= 0 && pt.z >= 0 -> "I (+, +, +)"
      pt.x < 0 && pt.y >= 0 && pt.z >= 0 -> "II (−, +, +)"
      pt.x < 0 && pt.y < 0 && pt.z >= 0 -> "III (−, −, +)"
      pt.x >= 0 && pt.y < 0 && pt.z >= 0 -> "IV (+, −, +)"
      pt.x >= 0 && pt.y >= 0 && pt.z < 0 -> "V (+, +, −)"
      pt.x < 0 && pt.y >= 0 && pt.z < 0 -> "VI (−, +, −)"
      pt.x < 0 && pt.y < 0 && pt.z < 0 -> "VII (−, −, −)"
      else -> "VIII (+, −, −)"
    }
    val dist = pt.magnitude()
    val bound = (maxOf(4.0, abs(pt.x), abs(pt.y)) + 1.0).coerceAtMost(10.0)
    return MathEvalOutput(
      equationReadout = "P = (x, y, z) = (${MathFmt.fixed(pt.x, 2)}, ${MathFmt.fixed(pt.y, 2)}, ${MathFmt.fixed(pt.z, 2)}) m",
      primaryMetrics = listOf(
        MathMetric("Radius |r|", MathFmt.num(dist, 3), "m"),
        MathMetric("XY dist ρ", MathFmt.num(sqrt(pt.x * pt.x + pt.y * pt.y), 3), "m"),
        MathMetric("Octant", octant),
      ),
      detailMetrics = listOf(
        MathMetric("Metric", "ds² = dx² + dy² + dz²"),
        MathMetric("Scale factors", "h_x = h_y = h_z = 1"),
        MathMetric("Jacobian |J|", "1.000 (everywhere non-singular)"),
      ),
      visual = MathVisualPayload.VectorField2DPlot(
        title = "Cartesian Position Vector P(x, y) in XY Plane",
        xLabel = "x (m)",
        yLabel = "y (m)",
        xMin = -bound,
        xMax = bound,
        yMin = -bound,
        yMax = bound,
        gridN = 0,
        xs = DoubleArray(0),
        ys = DoubleArray(0),
        u = DoubleArray(0),
        v = DoubleArray(0),
        overlays = listOf(
          MathCurveOverlay(listOf(pt.x, pt.x), listOf(0.0, pt.y), MathColorRole.MUTED, "y"),
          MathCurveOverlay(listOf(0.0, pt.x), listOf(pt.y, pt.y), MathColorRole.MUTED, "x"),
        ),
        vectors = listOf(NamedVector2D("r", 0.0, 0.0, pt.x, pt.y, MathColorRole.PRIMARY)),
      ),
      theorySummary = "Cartesian coordinates assign constant, mutually orthogonal unit basis vectors everywhere in space, yielding the simplest flat metric ds² = dx² + dy² + dz².",
      assumptions = "Uniform orthonormal grid with origin at (0, 0, 0).",
    )
  }

  fun polarCoords(p: MathFoundationsParams): MathEvalOutput {
    val pt2 = Vec2(p.coordX, p.coordY)
    val res = CoordinateTransforms.cartesianToPolar(pt2)
    val (r, theta, singularNote) = when (res) {
      is PolarConversionResult.Origin -> Triple(0.0, 0.0, "Origin singularity: angle θ is undefined at (0, 0).")
      is PolarConversionResult.Defined -> Triple(res.coord.r, res.coord.thetaRad, null)
    }
    val sf = CoordinateTransforms.polarScaleFactors(r)
    val circleXs = List(73) { i -> r * cos(2.0 * PI * i / 72.0) }
    val circleYs = List(73) { i -> r * sin(2.0 * PI * i / 72.0) }
    val bound = (maxOf(4.0, r) + 1.0).coerceAtMost(12.0)
    return MathEvalOutput(
      equationReadout = "(x, y) = (r cos θ, r sin θ)   |J| = r = ${MathFmt.num(sf.jacobianMagnitude, 3)}",
      primaryMetrics = listOf(
        MathMetric("Radius r", MathFmt.num(r, 3), "m"),
        MathMetric("Azimuth θ", if (res is PolarConversionResult.Origin) "Undefined" else MathFmt.fixed(Math.toDegrees(theta), 1), if (res is PolarConversionResult.Origin) "" else "°"),
        MathMetric("Jacobian r", MathFmt.num(sf.jacobianMagnitude, 3), "m"),
      ),
      detailMetrics = listOf(
        MathMetric("Scale h_r, h_θ", "${MathFmt.fixed(sf.hR, 1)}, ${MathFmt.num(sf.hTheta, 3)}"),
        MathMetric("dA = r dr dθ", "Singular at r = 0: ${sf.isSingular}"),
        MathMetric("θ (rad)", if (res is PolarConversionResult.Origin) "—" else MathFmt.fixed(theta, 4), "rad"),
      ),
      visual = MathVisualPayload.VectorField2DPlot(
        title = "Polar Coordinates (r, θ) with Constant-r Circle",
        xLabel = "x (m)",
        yLabel = "y (m)",
        xMin = -bound,
        xMax = bound,
        yMin = -bound,
        yMax = bound,
        gridN = 0,
        xs = DoubleArray(0),
        ys = DoubleArray(0),
        u = DoubleArray(0),
        v = DoubleArray(0),
        overlays = if (r > 0.0) listOf(MathCurveOverlay(circleXs, circleYs, MathColorRole.SECONDARY, "r = const")) else emptyList(),
        vectors = if (r > 0.0) {
          listOf(
            NamedVector2D("r", 0.0, 0.0, pt2.x, pt2.y, MathColorRole.PRIMARY),
            NamedVector2D("ê_r", pt2.x, pt2.y, cos(theta), sin(theta), MathColorRole.WARNING),
            NamedVector2D("ê_θ", pt2.x, pt2.y, -sin(theta), cos(theta), MathColorRole.TERTIARY),
          )
        } else {
          emptyList()
        },
      ),
      note = singularNote,
      theorySummary = "Plane polar coordinates parameterize ℝ² by radial distance r ≥ 0 and angle θ ∈ (−π, π]. The local orthonormal basis (ê_r, ê_θ) rotates with θ.",
      assumptions = "Right-handed planar convention with θ measured CCW from +x axis.",
    )
  }

  fun cylindricalCoords(p: MathFoundationsParams): MathEvalOutput {
    val pt = Vec3(p.coordX, p.coordY, p.coordZ)
    val res = CoordinateTransforms.cartesianToCylindrical(pt)
    val (rho, phi, singularNote) = when (res) {
      is CylindricalConversionResult.OnZAxis -> Triple(0.0, 0.0, "On z-axis (ρ = 0): azimuth φ is undefined.")
      is CylindricalConversionResult.Defined -> Triple(res.coord.rho, res.coord.phiRad, null)
    }
    val sf = CoordinateTransforms.cylindricalScaleFactors(rho)
    val circleXs = List(73) { i -> rho * cos(2.0 * PI * i / 72.0) }
    val circleYs = List(73) { i -> rho * sin(2.0 * PI * i / 72.0) }
    val bound = (maxOf(4.0, rho) + 1.0).coerceAtMost(12.0)
    return MathEvalOutput(
      equationReadout = "(ρ, φ, z) = (${MathFmt.num(rho, 3)}, ${if (rho == 0.0) "undef" else "${MathFmt.fixed(Math.toDegrees(phi), 1)}°"}, ${MathFmt.fixed(pt.z, 2)})",
      primaryMetrics = listOf(
        MathMetric("Radius ρ", MathFmt.num(rho, 3), "m"),
        MathMetric("Azimuth φ", if (rho == 0.0) "Undefined" else MathFmt.fixed(Math.toDegrees(phi), 1), if (rho == 0.0) "" else "°"),
        MathMetric("Height z", MathFmt.fixed(pt.z, 3), "m"),
      ),
      detailMetrics = listOf(
        MathMetric("Scale factors", "h_ρ=1, h_φ=${MathFmt.num(sf.hPhi, 3)}, h_z=1"),
        MathMetric("Volume element", "dV = ρ dρ dφ dz  (|J|=${MathFmt.num(sf.jacobianMagnitude, 3)})"),
        MathMetric("Singular?", sf.isSingular.toString()),
      ),
      visual = MathVisualPayload.VectorField2DPlot(
        title = "Cylindrical Cross-Section at z = ${MathFmt.fixed(pt.z, 2)} m",
        xLabel = "x (m)",
        yLabel = "y (m)",
        xMin = -bound,
        xMax = bound,
        yMin = -bound,
        yMax = bound,
        gridN = 0,
        xs = DoubleArray(0),
        ys = DoubleArray(0),
        u = DoubleArray(0),
        v = DoubleArray(0),
        overlays = if (rho > 0.0) listOf(MathCurveOverlay(circleXs, circleYs, MathColorRole.SECONDARY, "ρ = const")) else emptyList(),
        vectors = if (rho > 0.0) {
          listOf(
            NamedVector2D("ρ", 0.0, 0.0, pt.x, pt.y, MathColorRole.PRIMARY),
            NamedVector2D("ê_ρ", pt.x, pt.y, cos(phi), sin(phi), MathColorRole.WARNING),
            NamedVector2D("ê_φ", pt.x, pt.y, -sin(phi), cos(phi), MathColorRole.TERTIARY),
          )
        } else emptyList(),
      ),
      note = singularNote,
      theorySummary = "Cylindrical coordinates extend polar coordinates orthogonally along the z-axis — ideal for coaxial cables, solenoids, pipes, and axially symmetric potentials.",
      assumptions = "Right-handed triple (ê_ρ, ê_φ, ê_z) with ê_z = k̂.",
    )
  }

  fun sphericalCoords(p: MathFoundationsParams): MathEvalOutput {
    val pt = Vec3(p.coordX, p.coordY, p.coordZ)
    val res = CoordinateTransforms.cartesianToSpherical(pt)
    val (r, theta, phi, note) = when (res) {
      is SphericalConversionResult.Origin -> listOf(0.0, 0.0, 0.0, "Origin singularity (r = 0): θ and φ undefined.")
      is SphericalConversionResult.OnPolarAxis -> listOf(res.r, res.thetaRad, 0.0, "Polar axis (ρ = 0): azimuth φ is undefined.")
      is SphericalConversionResult.Defined -> listOf(res.coord.r, res.coord.thetaRad, res.coord.phiRad, null)
    }
    val rd = r as Double
    val td = theta as Double
    val phid = phi as Double
    val sf = CoordinateTransforms.sphericalScaleFactors(rd, td)
    val rho = rd * sin(td)
    val arcXs = List(37) { i -> rd * sin(PI * i / 36.0) }
    val arcZs = List(37) { i -> rd * cos(PI * i / 36.0) }
    val bound = (maxOf(4.0, rd) + 1.0).coerceAtMost(12.0)
    return MathEvalOutput(
      equationReadout = "ISO 80000-2: (r, θ_polar, φ_azim)   |J| = r² sin θ = ${MathFmt.num(sf.jacobianMagnitude, 3)}",
      primaryMetrics = listOf(
        MathMetric("Radius r", MathFmt.num(rd, 3), "m"),
        MathMetric("Polar θ", if (res is SphericalConversionResult.Origin) "Undefined" else MathFmt.fixed(Math.toDegrees(td), 1), if (res is SphericalConversionResult.Origin) "" else "°"),
        MathMetric("Azimuth φ", if (res !is SphericalConversionResult.Defined) "Undefined" else MathFmt.fixed(Math.toDegrees(phid), 1), if (res !is SphericalConversionResult.Defined) "" else "°"),
      ),
      detailMetrics = listOf(
        MathMetric("Scale h_r, h_θ, h_φ", "1, ${MathFmt.num(sf.hTheta, 2)}, ${MathFmt.num(sf.hPhi, 2)}"),
        MathMetric("Jacobian r² sin θ", MathFmt.num(sf.jacobianMagnitude, 4), "m²"),
        MathMetric("Singular?", sf.isSingular.toString()),
      ),
      visual = MathVisualPayload.VectorField2DPlot(
        title = "Meridional Slice (ρ vs z) showing Polar Angle θ from +z",
        xLabel = "ρ = r sin θ (m)",
        yLabel = "z = r cos θ (m)",
        xMin = -bound * 0.25,
        xMax = bound,
        yMin = -bound,
        yMax = bound,
        gridN = 0,
        xs = DoubleArray(0),
        ys = DoubleArray(0),
        u = DoubleArray(0),
        v = DoubleArray(0),
        overlays = if (rd > 0.0) listOf(MathCurveOverlay(arcXs, arcZs, MathColorRole.SECONDARY, "r = const")) else emptyList(),
        vectors = if (rd > 0.0) {
          listOf(
            NamedVector2D("r", 0.0, 0.0, rho, pt.z, MathColorRole.PRIMARY),
            NamedVector2D("ê_r", rho, pt.z, sin(td), cos(td), MathColorRole.WARNING),
            NamedVector2D("ê_θ", rho, pt.z, cos(td), -sin(td), MathColorRole.TERTIARY),
          )
        } else emptyList(),
      ),
      note = note as String?,
      theorySummary = "ISO 80000-2 physics convention uses θ ∈ [0, π] as the polar angle from +z and φ ∈ (−π, π] as the azimuthal angle from +x in the xy-plane.",
      assumptions = "Right-handed spherical frame (ê_r, ê_θ, ê_φ) with atan2(ρ, z) for polar precision.",
    )
  }

  fun coordinateTransforms(p: MathFoundationsParams): MathEvalOutput {
    val pt = Vec3(p.coordX, p.coordY, p.coordZ)
    val sphRes = CoordinateTransforms.cartesianToSpherical(pt)
    val cylRes = CoordinateTransforms.cartesianToCylindrical(pt)
    val polRes = CoordinateTransforms.cartesianToPolar(Vec2(pt.x, pt.y))
    val roundTripErr = when (sphRes) {
      is SphericalConversionResult.Defined -> (CoordinateTransforms.sphericalToCartesian(sphRes.coord) - pt).magnitude()
      is SphericalConversionResult.OnPolarAxis -> (CoordinateTransforms.sphericalToCartesian(SphericalCoord(sphRes.r, sphRes.thetaRad, 0.0)) - pt).magnitude()
      is SphericalConversionResult.Origin -> pt.magnitude()
    }
    val cylErr = when (cylRes) {
      is CylindricalConversionResult.Defined -> (CoordinateTransforms.cylindricalToCartesian(cylRes.coord) - pt).magnitude()
      is CylindricalConversionResult.OnZAxis -> (CoordinateTransforms.cylindricalToCartesian(CylindricalCoord(0.0, 0.0, cylRes.z)) - pt).magnitude()
    }
    val polErr = when (polRes) {
      is PolarConversionResult.Defined -> {
        val back = CoordinateTransforms.polarToCartesian(polRes.coord)
        sqrt((back.x - pt.x).pow(2) + (back.y - pt.y).pow(2))
      }
      is PolarConversionResult.Origin -> sqrt(pt.x * pt.x + pt.y * pt.y)
    }
    val (modeLabel, jacobian) = when (p.coordTransformMode.coerceIn(0, 2)) {
      0 -> "Cart ↔ Spherical" to when (sphRes) {
        is SphericalConversionResult.Defined -> CoordinateTransforms.sphericalScaleFactors(sphRes.coord).jacobianMagnitude
        is SphericalConversionResult.OnPolarAxis -> 0.0
        is SphericalConversionResult.Origin -> 0.0
      }
      1 -> "Cart ↔ Cylindrical" to when (cylRes) {
        is CylindricalConversionResult.Defined -> CoordinateTransforms.cylindricalScaleFactors(cylRes.coord).jacobianMagnitude
        is CylindricalConversionResult.OnZAxis -> 0.0
      }
      else -> "Cart ↔ Polar (XY)" to when (polRes) {
        is PolarConversionResult.Defined -> CoordinateTransforms.polarScaleFactors(polRes.coord).jacobianMagnitude
        is PolarConversionResult.Origin -> 0.0
      }
    }
    return MathEvalOutput(
      equationReadout = "$modeLabel   |Round-trip err| = ${MathFmt.sci(maxOf(roundTripErr, cylErr, polErr), 2)} m",
      primaryMetrics = listOf(
        MathMetric("Spherical err", MathFmt.sci(roundTripErr, 2), "m"),
        MathMetric("Cylindrical err", MathFmt.sci(cylErr, 2), "m"),
        MathMetric("Active |J|", MathFmt.num(jacobian, 3)),
      ),
      detailMetrics = listOf(
        MathMetric("Polar XY err", MathFmt.sci(polErr, 2), "m"),
        MathMetric("Cartesian", "(${MathFmt.fixed(pt.x, 2)}, ${MathFmt.fixed(pt.y, 2)}, ${MathFmt.fixed(pt.z, 2)})"),
        MathMetric("Cylindrical", when (cylRes) {
          is CylindricalConversionResult.Defined -> "(${MathFmt.fixed(cylRes.coord.rho, 2)}, ${MathFmt.fixed(Math.toDegrees(cylRes.coord.phiRad), 1)}°, ${MathFmt.fixed(cylRes.coord.z, 2)})"
          is CylindricalConversionResult.OnZAxis -> "(0, undef, ${MathFmt.fixed(cylRes.z, 2)})"
        }),
        MathMetric("Spherical", when (sphRes) {
          is SphericalConversionResult.Defined -> "(${MathFmt.fixed(sphRes.coord.r, 2)}, ${MathFmt.fixed(Math.toDegrees(sphRes.coord.thetaRad), 1)}°, ${MathFmt.fixed(Math.toDegrees(sphRes.coord.phiRad), 1)}°)"
          is SphericalConversionResult.OnPolarAxis -> "(${MathFmt.fixed(sphRes.r, 2)}, ${MathFmt.fixed(Math.toDegrees(sphRes.thetaRad), 1)}°, undef)"
          is SphericalConversionResult.Origin -> "(0, undef, undef)"
        }),
      ),
      visual = MathVisualPayload.BarChart(
        title = "Log₁₀ Round-Trip Residual Magnitude (exact ≈ −15)",
        xLabel = "Coordinate System",
        yLabel = "−log₁₀(err + 1e-16)",
        bars = listOf(
          MathBar("Polar", -kotlin.math.log10(polErr + 1e-16), MathColorRole.PRIMARY),
          MathBar("Cylindrical", -kotlin.math.log10(cylErr + 1e-16), MathColorRole.SECONDARY),
          MathBar("Spherical", -kotlin.math.log10(roundTripErr + 1e-16), MathColorRole.TERTIARY),
        ),
      ),
      theorySummary = "All forward and inverse coordinate maps preserve machine-precision round-trip fidelity except at coordinate singularities (origin or polar axis), where azimuth is intentionally flagged undefined.",
      assumptions = "Reuses CoordinateTransforms (ISO 80000-2 spherical convention).",
    )
  }

  fun graphsAndRelationships(p: MathFoundationsParams): MathEvalOutput {
    val xs = List(121) { i -> 0.1 + 4.9 * i / 120.0 }
    val (name, eq, fn, slopeLabel) = when (p.relKind.coerceIn(0, 3)) {
      0 -> listOf("Linear", "y = a·x + b", { x: Double -> p.relGain * x + p.relParam }, "Slope = ${MathFmt.fixed(p.relGain, 2)}")
      1 -> listOf("Quadratic", "y = a·x² + b", { x: Double -> p.relGain * x * x + p.relParam }, "y(2) = ${MathFmt.num(p.relGain * 4 + p.relParam, 3)}")
      2 -> listOf("Inverse", "y = a / (x + |b|)", { x: Double -> p.relGain / (x + abs(p.relParam)) }, "Hyperbolic decay")
      else -> listOf("Exponential", "y = a · exp(−|b|·x/2)", { x: Double -> p.relGain * kotlin.math.exp(-abs(p.relParam) * x * 0.5) }, "Half-life x½ = ${MathFmt.num(kotlin.math.ln(2.0) / (abs(p.relParam) * 0.5).coerceAtLeast(1e-6), 2)}")
    }
    @Suppress("UNCHECKED_CAST")
    val f = fn as (Double) -> Double
    val ys = xs.map(f)
    val xProbe = 2.0
    val yProbe = f(xProbe)
    val avgSlope = (f(3.0) - f(1.0)) / 2.0
    return MathEvalOutput(
      equationReadout = "$name: $eq   (a=${MathFmt.fixed(p.relGain, 2)}, b=${MathFmt.fixed(p.relParam, 2)})",
      primaryMetrics = listOf(
        MathMetric("y(x=2.0)", MathFmt.num(yProbe, 3)),
        MathMetric("Avg slope [1,3]", MathFmt.num(avgSlope, 3)),
        MathMetric("y(5.0)/y(1.0)", MathFmt.num(if (abs(f(1.0)) > 1e-12) f(5.0) / f(1.0) else Double.NaN, 3)),
      ),
      detailMetrics = listOf(
        MathMetric("Relationship", name as String),
        MathMetric("Key feature", slopeLabel as String),
        MathMetric("Range shown", "[${MathFmt.num(ys.minOrNull() ?: 0.0, 2)}, ${MathFmt.num(ys.maxOrNull() ?: 0.0, 2)}]"),
      ),
      visual = MathVisualPayload.LineChart(
        title = "Physical Scaling Law: $name",
        xLabel = "x (independent)",
        yLabel = "y (dependent)",
        series = listOf(MathSeries(name, xs, ys, MathColorRole.PRIMARY)),
        markers = listOf(MathMarker(xProbe, yProbe, "x=2")),
      ),
      theorySummary = "Identifying linear, quadratic, inverse, and exponential scaling laws directly from graph curvature, intercepts, and log-log slopes reveals underlying physical dynamics.",
      assumptions = "Sampled over x ∈ [0.1, 5.0] to avoid zero-division poles on inverse scaling.",
    )
  }

  fun dimensionalAnalysis(p: MathFoundationsParams): MathEvalOutput {
    val userDim = SiDimension(mass = p.dimMassExp, length = p.dimLengthExp, time = p.dimTimeExp)
    val (label, targetDim, lawNote) = when (p.dimPresetIndex.coerceIn(0, 3)) {
      0 -> Triple("Force (F = ma)", SiDimension.FORCE, "Target: M¹ L¹ T⁻² (N)")
      1 -> Triple("Energy (K = ½mv²)", SiDimension.ENERGY, "Target: M¹ L² T⁻² (J)")
      2 -> Triple("Period (T = 2π√(L/g))", SiDimension.TIME, "Target: T¹ (s)")
      else -> Triple("Pressure (P = F/A)", SiDimension.PRESSURE, "Target: M¹ L⁻¹ T⁻² (Pa)")
    }
    val match = userDim == targetDim
    return MathEvalOutput(
      equationReadout = "[LHS] = ${targetDim.format()}   vs   [RHS] = ${userDim.format()}",
      primaryMetrics = listOf(
        MathMetric("Status", if (match) "HOMOGENEOUS" else "MISMATCH"),
        MathMetric("Mass exp (M)", p.dimMassExp.toString()),
        MathMetric("L, T exps", "${p.dimLengthExp}, ${p.dimTimeExp}"),
      ),
      detailMetrics = listOf(
        MathMetric("Benchmark", label),
        MathMetric("Required", targetDim.format()),
        MathMetric("Difference", (userDim / targetDim).format()),
      ),
      visual = MathVisualPayload.BarChart(
        title = "SI Exponent Comparison: User [RHS] vs Target [LHS]",
        xLabel = "Base Dimension",
        yLabel = "Exponent",
        bars = listOf(
          MathBar("M (user)", p.dimMassExp.toDouble(), MathColorRole.PRIMARY),
          MathBar("M (req)", targetDim.mass.toDouble(), MathColorRole.SECONDARY),
          MathBar("L (user)", p.dimLengthExp.toDouble(), MathColorRole.PRIMARY),
          MathBar("L (req)", targetDim.length.toDouble(), MathColorRole.SECONDARY),
          MathBar("T (user)", p.dimTimeExp.toDouble(), MathColorRole.PRIMARY),
          MathBar("T (req)", targetDim.time.toDouble(), MathColorRole.SECONDARY),
        ),
      ),
      note = if (match) "Dimensionally consistent! Remember dimensionless constants (e.g. ½, 2π) are invisible to dimensional checks." else lawNote,
      theorySummary = "By the principle of dimensional homogeneity (Buckingham Π theorem), every physically valid equation equates quantities with identical SI base exponent vectors (M, L, T, I, Θ, N, J).",
      assumptions = "Reuses SiDimension exponent algebra.",
    )
  }

  fun siUnitsAndConversions(p: MathFoundationsParams): MathEvalOutput {
    val opts = unitOptionsFor(p.unitCategory)
    val fromUnit = opts[p.unitFromIdx.coerceIn(0, opts.lastIndex)]
    val toUnit = opts[p.unitToIdx.coerceIn(0, opts.lastIndex)]
    val res = UnitsConverter.tryConvert(p.unitValue, fromUnit, toUnit)
    return when (res) {
      is UnitConversionResult.Err -> MathEvalOutput(
        equationReadout = "${MathFmt.num(p.unitValue, 3)} ${fromUnit.symbol} → ${toUnit.symbol}  (INVALID)",
        primaryMetrics = listOf(MathMetric("Result", "Error"), MathMetric("From", fromUnit.symbol), MathMetric("To", toUnit.symbol)),
        detailMetrics = listOf(MathMetric("Failure", res.failure.toString())),
        visual = MathVisualPayload.BarChart("Conversion Error", "Unit", "Value", emptyList()),
        errorMessage = res.failure.toString(),
        theorySummary = "Conversions always route through coherent SI units and reject incompatible dimensions or unphysical temperatures (< 0 K).",
        assumptions = "Reuses UnitsConverter.",
      )
      is UnitConversionResult.Ok -> {
        val siUnit = opts.first()
        val siVal = fromUnit.toSi(p.unitValue)
        val bars = opts.take(5).mapIndexed { i, u ->
          MathBar(u.symbol, UnitsConverter.convert(p.unitValue, fromUnit, u), if (i == p.unitFromIdx) MathColorRole.SECONDARY else if (u == toUnit) MathColorRole.WARNING else MathColorRole.PRIMARY)
        }
        MathEvalOutput(
          equationReadout = "${MathFmt.num(p.unitValue, 4)} ${fromUnit.symbol} = ${MathFmt.num(res.value, 4)} ${toUnit.symbol}",
          primaryMetrics = listOf(
            MathMetric("Converted", MathFmt.num(res.value, 4), toUnit.symbol),
            MathMetric("SI Base", MathFmt.num(siVal, 4), siUnit.symbol),
            MathMetric("Dimension", fromUnit.dimension.format()),
          ),
          detailMetrics = listOf(
            MathMetric("Source", "${fromUnit.name} (${fromUnit.symbol})"),
            MathMetric("Target", "${toUnit.name} (${toUnit.symbol})"),
            MathMetric("Scale ratio", if (abs(p.unitValue) > 1e-15 && fromUnit !is PhysicalUnit.AffineUnit) MathFmt.sci(res.value / p.unitValue, 3) else "Affine offset"),
          ),
          visual = MathVisualPayload.BarChart(
            title = "Equivalent Magnitudes Across ${fromUnit.dimension.format()} Units",
            xLabel = "Unit",
            yLabel = "Numeric value",
            bars = bars,
          ),
          note = if (fromUnit.dimension == SiDimension.TEMPERATURE) "Absolute temperature conversion includes affine offset; ΔT intervals use scale only." else null,
          theorySummary = "All conversions pass strictly through coherent SI units via UnitsConverter (from.toSi → to.fromSi), preventing cumulative rounding and dimensional conflation.",
          assumptions = "Exact SI/CODATA factors defined in UnitsConverter.",
        )
      }
    }
  }

  fun significantFigures(p: MathFoundationsParams): MathEvalOutput {
    val n = p.sigFigCount.coerceIn(1, 8)
    val rounded = MathFmt.roundSigFigs(p.sigFigValue, n)
    val formatted = MathFmt.formatSigFigs(p.sigFigValue, n)
    val absErr = abs(rounded - p.sigFigValue)
    val relErrPct = if (p.sigFigValue != 0.0) 100.0 * absErr / abs(p.sigFigValue) else 0.0
    val counts = (1..7).toList()
    val relErrs = counts.map { k ->
      val r = MathFmt.roundSigFigs(p.sigFigValue, k)
      if (p.sigFigValue != 0.0) kotlin.math.log10(abs(r - p.sigFigValue) / abs(p.sigFigValue) + 1e-16) else -16.0
    }
    return MathEvalOutput(
      equationReadout = "${p.sigFigValue}  →  $formatted  ($n sig figs)",
      primaryMetrics = listOf(
        MathMetric("Rounded", formatted),
        MathMetric("Abs diff", MathFmt.sci(absErr, 2)),
        MathMetric("Rel error", MathFmt.num(relErrPct, 3), "%"),
      ),
      detailMetrics = listOf(
        MathMetric("Raw value", MathFmt.fixed(p.sigFigValue, 6)),
        MathMetric("Precision bound", "≈ ±${MathFmt.num(0.5 * 10.0.pow(-(n - 1)), 4)}×10^exp"),
        MathMetric("Multiplication rule", "Keep fewest sig figs"),
      ),
      visual = MathVisualPayload.LineChart(
        title = "Rounding Error vs Significant Figures",
        xLabel = "Significant figures (n)",
        yLabel = "log₁₀(relative error)",
        series = listOf(MathSeries("log₁₀(rel err)", counts.map { it.toDouble() }, relErrs, MathColorRole.PRIMARY)),
        markers = listOf(MathMarker(n.toDouble(), relErrs[n - 1], "n=$n")),
      ),
      theorySummary = "Significant figures encode the implied measurement resolution: adding/subtracting preserves decimal places, while multiplying/dividing preserves the smallest count of significant figures.",
      assumptions = "Standard round-half-to-nearest decimal rounding.",
    )
  }

  fun measurementErrors(p: MathFoundationsParams): MathEvalOutput {
    val op = p.uncOp.coerceIn(0, 4)
    val isUnary = op == 4
    val ua = UncertainValue(p.measA, abs(p.uncA))
    val ub = if (isUnary) null else UncertainValue(p.measB, abs(p.uncB))
    val res = when (op) {
      0 -> ErrorPropagation.add(ua, ub!!)
      1 -> ErrorPropagation.subtract(ua, ub!!)
      2 -> ErrorPropagation.multiply(ua, ub!!)
      3 -> ErrorPropagation.divide(ua, ub!!)
      else -> ErrorPropagation.power(ua, p.uncExponent)
    }
    val opLabel = when (op) {
      0 -> "A + B"
      1 -> "A − B"
      2 -> "A × B"
      3 -> "A / B"
      else -> "A^${MathFmt.fixed(p.uncExponent, 2)}"
    }
    return when (res) {
      is AnalysisResult.Err -> MathEvalOutput(
        equationReadout = "$opLabel  (domain error)",
        primaryMetrics = buildList {
          add(MathMetric("Result", "Error"))
          add(MathMetric("σ_A", MathFmt.num(ua.uncertainty, 3)))
          if (ub != null) add(MathMetric("σ_B", MathFmt.num(ub.uncertainty, 3)))
          else add(MathMetric("p", MathFmt.fixed(p.uncExponent, 2)))
        },
        detailMetrics = listOf(MathMetric("Reason", res.failure.toString())),
        visual = MathVisualPayload.BarChart("Invalid Operation", "Qty", "Value", emptyList()),
        errorMessage = res.failure.toString(),
        theorySummary = "Quadrature error propagation combines independent uncertainties via partial derivatives.",
        assumptions = "Reuses ErrorPropagation.",
      )
      is AnalysisResult.Ok -> {
        val v = res.value.value
        val s = res.value.rssUncertainty
        if (!v.isFinite() || !s.isFinite()) {
          return MathEvalOutput(
            equationReadout = "$opLabel  (non-finite result)",
            primaryMetrics = listOf(MathMetric("Result", "Invalid"), MathMetric("σ_A", MathFmt.num(ua.uncertainty, 3)), MathMetric("σ_f", MathFmt.num(s, 3))),
            detailMetrics = listOf(MathMetric("Reason", "Propagated value or uncertainty is non-finite.")),
            visual = MathVisualPayload.BarChart("Invalid Operation", "Qty", "Value", emptyList()),
            errorMessage = "Propagated uncertainty result is non-finite for $opLabel.",
            theorySummary = "Quadrature error propagation combines independent uncertainties via partial derivatives.",
            assumptions = "Reuses ErrorPropagation.",
          )
        }
        val zeroTol = 1e-15
        val relPctF = if (abs(v) > zeroTol) 100.0 * s / abs(v) else Double.NaN
        val relPctA = if (abs(ua.value) > zeroTol) 100.0 * ua.uncertainty / abs(ua.value) else Double.NaN
        val relPctB = if (ub != null && abs(ub.value) > zeroTol) 100.0 * ub.uncertainty / abs(ub.value) else Double.NaN
        val contribA = res.value.contributionsRss.getOrNull(0)?.let { if (it.isFinite()) abs(it) else Double.NaN } ?: Double.NaN
        val contribB = if (!isUnary) {
          res.value.contributionsRss.getOrNull(1)?.let { if (it.isFinite()) abs(it) else Double.NaN } ?: Double.NaN
        } else 0.0
        val dominantSource = when {
          isUnary -> if (contribA.isFinite() && contribA > 0.0) "A (unary)" else "None (σ_A = 0)"
          !contribA.isFinite() || !contribB.isFinite() -> "Undefined"
          contribA == 0.0 && contribB == 0.0 -> "None (σ = 0)"
          abs(contribA - contribB) <= 1e-12 * maxOf(contribA, contribB) -> "Tie (A = B)"
          contribA > contribB -> "A"
          else -> "B"
        }
        val relNote = buildList {
          if (!relPctA.isFinite()) add("σ_A/|A| undefined at A = 0")
          if (ub != null && !relPctB.isFinite()) add("σ_B/|B| undefined at B = 0")
          if (!relPctF.isFinite()) add("σ_f/|f| undefined at f = 0")
        }.takeIf { it.isNotEmpty() }?.joinToString("; ")
        val detailMetrics = buildList {
          val aRel = if (relPctA.isFinite()) "${MathFmt.num(relPctA, 2)}%" else "undefined"
          add(MathMetric("A ± σ_A", "${MathFmt.num(ua.value, 3)} ± ${MathFmt.num(ua.uncertainty, 3)} ($aRel)"))
          if (ub != null) {
            val bRel = if (relPctB.isFinite()) "${MathFmt.num(relPctB, 2)}%" else "undefined"
            add(MathMetric("B ± σ_B", "${MathFmt.num(ub.value, 3)} ± ${MathFmt.num(ub.uncertainty, 3)} ($bRel)"))
          } else {
            add(MathMetric("Exponent p", MathFmt.fixed(p.uncExponent, 2)))
          }
          add(MathMetric("RSS |∂f/∂A|σ_A", MathFmt.num(contribA, 4)))
          if (ub != null) add(MathMetric("RSS |∂f/∂B|σ_B", MathFmt.num(contribB, 4)))
          add(MathMetric("Dominant source", dominantSource))
        }
        val bars = buildList {
          add(MathBar("c_A", if (contribA.isFinite()) contribA else 0.0, MathColorRole.PRIMARY))
          if (ub != null) {
            add(MathBar("c_B", if (contribB.isFinite()) contribB else 0.0, MathColorRole.SECONDARY))
          }
          add(MathBar("σ_f", s, MathColorRole.WARNING))
        }
        MathEvalOutput(
          equationReadout = "$opLabel = ${MathFmt.num(v, 4)} ± ${MathFmt.num(s, 4)}",
          primaryMetrics = listOf(
            MathMetric("Value f", MathFmt.num(v, 4)),
            MathMetric("σ_f", MathFmt.num(s, 4)),
            MathMetric("Rel unc", if (relPctF.isFinite()) MathFmt.num(relPctF, 2) else "Undefined", if (relPctF.isFinite()) "%" else ""),
          ),
          detailMetrics = detailMetrics,
          visual = MathVisualPayload.BarChart(
            title = "Propagated RSS Uncertainty Contributions (|∂f/∂xᵢ|·σᵢ)",
            xLabel = "Contribution term",
            yLabel = "Uncertainty (units of f)",
            bars = bars,
          ),
          note = relNote,
          theorySummary = "For independent random errors, uncertainties add in quadrature: σ_f = √(Σ (∂f/∂xᵢ · σᵢ)²). Dominance is determined by each term's actual RSS contribution cᵢ = |∂f/∂xᵢ|·σᵢ, not raw operand relative uncertainty.",
          assumptions = "First-order uncorrelated Gaussian propagation via ErrorPropagation. Relative uncertainty σ/|x| is reported as Undefined when |x| ≤ 1e-15.",
        )
      }
    }
  }
}
