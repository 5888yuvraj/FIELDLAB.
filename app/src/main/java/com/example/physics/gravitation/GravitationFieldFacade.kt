package com.example.physics.gravitation

import com.example.physics.math.Vec3
import com.example.physics.mechanics.MechanicsFailure
import com.example.physics.mechanics.MechanicsResult
import com.example.physics.mechanics.NewtonianGravitation
import com.example.physics.mechanics.SolutionOrigin
import com.example.physics.orbits.OrbitalConstants
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

// ---- Result DTOs for G4–G15 ----

data class FieldStrengthEval(
  val sourceMassKg: Double,
  val distanceM: Double,
  val fieldVector: Vec3,
  val magnitudeMPerS2: Double,
  val doubledDistanceMagMPerS2: Double,
  val unitDirection: Vec3,
  val radialCurve: List<Pair<Double, Double>>, // (rM, |g(r)|)
  val scopeNote: String,
  val origin: SolutionOrigin = SolutionOrigin.EXACT_ANALYTICAL,
)

data class GravityPotentialEval(
  val source1MassKg: Double,
  val distance1M: Double,
  val source2MassKg: Double?,
  val distance2M: Double?,
  val potentialJPerKg: Double,
  val fieldRadialFromGradient: Double, // -dΦ/dr numerical check
  val fieldRadialExact: Double, // -GM/r^2
  val gradientCheckError: Double,
  val escapeSpeedMPerS: Double,
  val wellCurve: List<Pair<Double, Double>>, // (rM, Φ(r))
  val scopeNote: String,
  val origin: SolutionOrigin = SolutionOrigin.EXACT_ANALYTICAL,
)

data class PotentialEnergyEval(
  val m1Kg: Double,
  val m2Kg: Double,
  val r1M: Double,
  val r2M: Double,
  val u1J: Double,
  val u2J: Double,
  val deltaUJ: Double,
  val nearSurfaceApproxDeltaUJ: Double,
  val curve: List<Pair<Double, Double>>, // (rM, U(r))
  val scopeNote: String,
  val origin: SolutionOrigin = SolutionOrigin.EXACT_ANALYTICAL,
)

data class FieldStreamline(
  val pointsM: List<Pair<Double, Double>>,
)

data class FieldLinesEval(
  val source1MassKg: Double,
  val source1PosM: Vec3,
  val source2MassKg: Double?,
  val source2PosM: Vec3?,
  val streamlines: List<FieldStreamline>,
  val saddlePointM: Pair<Double, Double>?,
  val scopeNote: String,
  val origin: SolutionOrigin = SolutionOrigin.NUMERICAL_APPROXIMATION,
)

data class FieldSourceSpec(
  val label: String,
  val massKg: Double,
  val positionM: Vec3,
  val contribution: Vec3,
)

data class FieldSuperpositionEval(
  val sources: List<FieldSourceSpec>,
  val probePosM: Vec3,
  val netField: Vec3,
  val netMagnitudeMPerS2: Double,
  val scalarMagnitudeSumMPerS2: Double,
  val potentialNetJPerKg: Double,
  val nullPointXM: Double?,
  val scopeNote: String,
  val origin: SolutionOrigin = SolutionOrigin.EXACT_ANALYTICAL,
)

data class GravitationalAccelerationEval(
  val body: GravityBodyPreset,
  val testMassKg: Double,
  val surfaceGravityMPerS2: Double,
  val forceOnTestMassN: Double,
  val accelerationMPerS2: Double,
  val fallDurationS: Double,
  val finalSpeedMPerS: Double,
  val dropDistanceM: Double,
  val speedCurve: List<Pair<Double, Double>>, // (tS, v)
  val distanceCurve: List<Pair<Double, Double>>, // (tS, y)
  val scopeNote: String,
  val origin: SolutionOrigin = SolutionOrigin.EXACT_ANALYTICAL,
)

data class AltitudeGravityEval(
  val body: GravityBodyPreset,
  val altitudeKm: Double,
  val surfaceGMPerS2: Double,
  val exactGMPerS2: Double,
  val linearApproxGMPerS2: Double,
  val fractionalGravity: Double,
  val approxRelativeError: Double,
  val exactCurve: List<Pair<Double, Double>>, // (altKm, g)
  val linearCurve: List<Pair<Double, Double>>,
  val scopeNote: String,
  val origin: SolutionOrigin = SolutionOrigin.EXACT_ANALYTICAL,
)

data class DepthGravityEval(
  val earthRadiusKm: Double,
  val depthKm: Double,
  val surfaceGMPerS2: Double,
  val uniformSphereGMPerS2: Double,
  val twoLayerGMPerS2: Double,
  val coreRadiusKm: Double,
  val uniformCurve: List<Pair<Double, Double>>, // (depthKm, g)
  val twoLayerCurve: List<Pair<Double, Double>>,
  val scopeNote: String,
  val origin: SolutionOrigin = SolutionOrigin.EXACT_ANALYTICAL,
)

data class LatitudeGravityEval(
  val latitudeDeg: Double,
  val equatorGMPerS2: Double,
  val poleGMPerS2: Double,
  val centrifugalReductionMPerS2: Double,
  val sphericalRotatingGMPerS2: Double,
  val ellipsoidReferenceGMPerS2: Double,
  val plumbDeflectionArcmin: Double,
  val sphericalCurve: List<Pair<Double, Double>>, // (latDeg, g)
  val ellipsoidCurve: List<Pair<Double, Double>>,
  val scopeNote: String,
  val origin: SolutionOrigin = SolutionOrigin.EXACT_ANALYTICAL,
)

data class ShieldingMisconceptionEval(
  val sourceMassKg: Double,
  val sourcePosM: Vec3,
  val barrierEnabled: Boolean,
  val barrierMassKg: Double,
  val barrierPosM: Vec3,
  val probePosM: Vec3,
  val gWithoutBarrier: Vec3,
  val gBarrierOnly: Vec3,
  val gWithBarrier: Vec3,
  val deltaMagnitudeMPerS2: Double,
  val shellInternalSelfFieldMPerS2: Double,
  val externalFieldInsideShellMPerS2: Double,
  val scopeNote: String,
  val origin: SolutionOrigin = SolutionOrigin.EXACT_ANALYTICAL,
)

data class SphericalPotentialEval(
  val massKg: Double,
  val radiusM: Double,
  val queryRadiusM: Double,
  val solidPotentialJPerKg: Double,
  val shellPotentialJPerKg: Double,
  val surfacePotentialJPerKg: Double,
  val centerSolidPotentialJPerKg: Double,
  val boundaryContinuityError: Double,
  val solidCurve: List<Pair<Double, Double>>, // (r/R, Φ / |Φ_R|)
  val shellCurve: List<Pair<Double, Double>>,
  val scopeNote: String,
  val origin: SolutionOrigin = SolutionOrigin.EXACT_ANALYTICAL,
)

data class UniformSphereFieldEval(
  val massKg: Double,
  val radiusM: Double,
  val queryRadiusM: Double,
  val solidFieldMPerS2: Double,
  val shellFieldMPerS2: Double,
  val surfaceFieldMPerS2: Double,
  val enclosedMassFraction: Double,
  val continuityErrorAtSurface: Double,
  val solidCurve: List<Pair<Double, Double>>, // (r/R, g / g_R)
  val shellCurve: List<Pair<Double, Double>>,
  val scopeNote: String,
  val origin: SolutionOrigin = SolutionOrigin.EXACT_ANALYTICAL,
)

/**
 * Thin stateless facade for Gravitation **`G4–G15`** (`GROUP G-A: Fundamentals of gravitation`).
 * Strictly reuses [NewtonianGravitation] and [OrbitalConstants] while keeping all equations,
 * numerical checks, and limiting-case guards out of UI code.
 */
object GravitationFieldFacade {

  private const val G: Double = OrbitalConstants.G

  // ---- G4: Gravitational field strength ----
  fun evaluateFieldStrength(
    sourceMassKg: Double,
    distanceM: Double,
  ): MechanicsResult<FieldStrengthEval> {
    if (!sourceMassKg.isFinite() || sourceMassKg <= 0.0 || !distanceM.isFinite() || distanceM <= 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("sourceMassKg and distanceM must be finite and > 0"))
    }
    val gVec = when (val r = NewtonianGravitation.fieldAt(sourceMassKg, Vec3.ZERO, Vec3(distanceM, 0.0, 0.0))) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val g2Vec = when (val r = NewtonianGravitation.fieldAt(sourceMassKg, Vec3.ZERO, Vec3(2.0 * distanceM, 0.0, 0.0))) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val mag = gVec.magnitude()
    val curve = (0..32).map { i ->
      val r = distanceM * (0.4 + 3.0 * i / 32.0)
      val gm = (NewtonianGravitation.fieldAt(sourceMassKg, Vec3.ZERO, Vec3(r, 0.0, 0.0)) as MechanicsResult.Ok).value.magnitude()
      r to gm
    }
    return MechanicsResult.Ok(
      FieldStrengthEval(
        sourceMassKg = sourceMassKg,
        distanceM = distanceM,
        fieldVector = gVec,
        magnitudeMPerS2 = mag,
        doubledDistanceMagMPerS2 = g2Vec.magnitude(),
        unitDirection = if (mag > 0.0) gVec / mag else Vec3.ZERO,
        radialCurve = curve,
        scopeNote = "Gravitational field strength g = F/m₀ = −GM r̂/r² (N/kg ≡ m/s²), directed strictly toward the source mass.",
      ),
    )
  }

  // ---- G5: Gravitational potential ----
  fun evaluatePotential(
    source1MassKg: Double,
    distance1M: Double,
    source2MassKg: Double? = null,
    distance2M: Double? = null,
  ): MechanicsResult<GravityPotentialEval> {
    if (!source1MassKg.isFinite() || source1MassKg <= 0.0 || !distance1M.isFinite() || distance1M <= 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("source1MassKg and distance1M must be finite and > 0"))
    }
    val phi1 = when (val r = NewtonianGravitation.potential(source1MassKg, distance1M)) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val phi2 = if (source2MassKg != null && distance2M != null) {
      if (!source2MassKg.isFinite() || source2MassKg <= 0.0 || !distance2M.isFinite() || distance2M <= 0.0) {
        return MechanicsResult.Err(MechanicsFailure.InvalidInput("source2MassKg and distance2M must be finite and > 0"))
      }
      when (val r = NewtonianGravitation.potential(source2MassKg, distance2M)) {
        is MechanicsResult.Ok -> r.value
        is MechanicsResult.Err -> return r
      }
    } else 0.0

    // Finite-difference check: g_r = -dΦ/dr for source 1
    val h = distance1M * 1e-5
    val phiPlus = (NewtonianGravitation.potential(source1MassKg, distance1M + h) as MechanicsResult.Ok).value
    val phiMinus = (NewtonianGravitation.potential(source1MassKg, distance1M - h) as MechanicsResult.Ok).value
    val gradField = -(phiPlus - phiMinus) / (2.0 * h)
    val exactField = (NewtonianGravitation.fieldAt(source1MassKg, Vec3.ZERO, Vec3(distance1M, 0.0, 0.0)) as MechanicsResult.Ok).value.x
    val vEsc = sqrt(maxOf(0.0, -2.0 * (phi1 + phi2)))

    val curve = (0..32).map { i ->
      val r = distance1M * (0.35 + 3.15 * i / 32.0)
      val p = (NewtonianGravitation.potential(source1MassKg, r) as MechanicsResult.Ok).value
      r to p
    }
    return MechanicsResult.Ok(
      GravityPotentialEval(
        source1MassKg = source1MassKg,
        distance1M = distance1M,
        source2MassKg = source2MassKg,
        distance2M = distance2M,
        potentialJPerKg = phi1 + phi2,
        fieldRadialFromGradient = gradField,
        fieldRadialExact = exactField,
        gradientCheckError = abs(gradField - exactField),
        escapeSpeedMPerS = vEsc,
        wellCurve = curve,
        scopeNote = "Sign convention: Φ(∞) = 0, so Φ(r) = −GM/r < 0 (work per unit mass from ∞ to r). Finite-difference −dΦ/dr matches radial field g_r.",
      ),
    )
  }

  // ---- G6: Gravitational potential energy ----
  fun evaluatePotentialEnergy(
    m1Kg: Double,
    m2Kg: Double,
    r1M: Double,
    r2M: Double,
  ): MechanicsResult<PotentialEnergyEval> {
    if (!m1Kg.isFinite() || m1Kg <= 0.0 || !m2Kg.isFinite() || m2Kg <= 0.0 ||
      !r1M.isFinite() || r1M <= 0.0 || !r2M.isFinite() || r2M <= 0.0
    ) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Masses and radii must be finite and > 0"))
    }
    val u1 = when (val r = NewtonianGravitation.potentialEnergy(m1Kg, m2Kg, r1M)) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val u2 = when (val r = NewtonianGravitation.potentialEnergy(m1Kg, m2Kg, r2M)) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val g1 = (G * m1Kg) / (r1M * r1M)
    val approxDeltaU = m2Kg * g1 * (r2M - r1M)
    val rMin = minOf(r1M, r2M) * 0.65
    val rMax = maxOf(r1M, r2M) * 1.45
    val curve = (0..32).map { i ->
      val r = rMin + (rMax - rMin) * i / 32.0
      val u = (NewtonianGravitation.potentialEnergy(m1Kg, m2Kg, r) as MechanicsResult.Ok).value
      r to u
    }
    return MechanicsResult.Ok(
      PotentialEnergyEval(
        m1Kg = m1Kg,
        m2Kg = m2Kg,
        r1M = r1M,
        r2M = r2M,
        u1J = u1,
        u2J = u2,
        deltaUJ = u2 - u1,
        nearSurfaceApproxDeltaUJ = approxDeltaU,
        curve = curve,
        scopeNote = "Exact U(r) = −Gm₁m₂/r with U(∞) = 0. External work ΔU = U(r₂) − U(r₁); linear m₂g₁Δr matches only when |Δr| ≪ r₁.",
      ),
    )
  }

  // ---- G7: Gravitational field lines (RK2-integrated from NewtonianGravitation.fieldAt) ----
  fun evaluateFieldLines(
    source1MassKg: Double,
    source1PosM: Vec3,
    source2MassKg: Double? = null,
    source2PosM: Vec3? = null,
    extentM: Double = 8.0,
    seedCountPerSource: Int = 12,
  ): MechanicsResult<FieldLinesEval> {
    if (!source1MassKg.isFinite() || source1MassKg <= 0.0 || !extentM.isFinite() || extentM <= 0.0 || seedCountPerSource < 4) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Invalid field-line parameters"))
    }
    if (source2MassKg != null && (!source2MassKg.isFinite() || source2MassKg <= 0.0)) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("source2MassKg must be > 0"))
    }
    fun fieldUnit(pt: Vec3): Vec3? {
      val g1 = (NewtonianGravitation.fieldAt(source1MassKg, source1PosM, pt, softeningM = 0.05) as? MechanicsResult.Ok)?.value ?: return null
      val g2 = if (source2MassKg != null && source2PosM != null) {
        (NewtonianGravitation.fieldAt(source2MassKg, source2PosM, pt, softeningM = 0.05) as? MechanicsResult.Ok)?.value ?: return null
      } else Vec3.ZERO
      val net = g1 + g2
      val m = net.magnitude()
      return if (m > 1e-18 && m.isFinite()) net / m else null
    }

    // Integrate backward from outer source-sink boundary (outward direction -ĝ) so streamlines
    // terminate cleanly on every gravitational sink and curve accurately near saddles.
    fun traceFrom(seed: Vec3): FieldStreamline {
      val pts = ArrayList<Pair<Double, Double>>(70)
      var cur = seed
      pts.add(cur.x to cur.y)
      val step = extentM * 0.025
      for (i in 0 until 80) {
        val k1 = fieldUnit(cur) ?: break
        val mid = cur - k1 * (0.5 * step)
        val k2 = fieldUnit(mid) ?: break
        cur -= k2 * step
        pts.add(cur.x to cur.y)
        if (abs(cur.x) > extentM * 1.15 || abs(cur.y) > extentM * 1.15) break
        if (source2PosM != null && cur.distanceTo(source2PosM) < 0.35) break
      }
      return FieldStreamline(pts)
    }

    val lines = mutableListOf<FieldStreamline>()
    val rSeed = 0.55
    for (i in 0 until seedCountPerSource) {
      val th = 2.0 * PI * i / seedCountPerSource + 0.07
      lines.add(traceFrom(source1PosM + Vec3(rSeed * cos(th), rSeed * sin(th), 0.0)))
    }
    if (source2MassKg != null && source2PosM != null) {
      val n2 = maxOf(6, (seedCountPerSource * sqrt(source2MassKg / source1MassKg)).toInt().coerceIn(6, 16))
      for (i in 0 until n2) {
        val th = 2.0 * PI * i / n2 + 0.11
        val seed = source2PosM + Vec3(rSeed * cos(th), rSeed * sin(th), 0.0)
        if (seed.distanceTo(source1PosM) > 0.7) {
          lines.add(traceFrom(seed))
        }
      }
    }

    val saddle = if (source2MassKg != null && source2PosM != null) {
      val d = (source2PosM - source1PosM).magnitude()
      if (d > 1e-6) {
        val frac = sqrt(source1MassKg) / (sqrt(source1MassKg) + sqrt(source2MassKg))
        val sp = source1PosM + (source2PosM - source1PosM) * frac
        sp.x to sp.y
      } else null
    } else null

    return MechanicsResult.Ok(
      FieldLinesEval(
        source1MassKg = source1MassKg,
        source1PosM = source1PosM,
        source2MassKg = source2MassKg,
        source2PosM = source2PosM,
        streamlines = lines,
        saddlePointM = saddle,
        scopeNote = "Streamlines numerically integrated (RK2) directly from NewtonianGravitation.fieldAt; arrowheads point strictly inward toward masses (field sinks). No decorative curves.",
      ),
    )
  }

  // ---- G8: Superposition of gravitational fields ----
  fun evaluateFieldSuperposition(
    sourcesInput: List<Triple<String, Double, Vec3>>,
    probePosM: Vec3,
  ): MechanicsResult<FieldSuperpositionEval> {
    if (sourcesInput.isEmpty()) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("At least one gravitational source is required"))
    }
    var gNet = Vec3.ZERO
    var scalarSum = 0.0
    var phiNet = 0.0
    val specs = mutableListOf<FieldSourceSpec>()
    for ((label, mass, pos) in sourcesInput) {
      if (!mass.isFinite() || mass <= 0.0) {
        return MechanicsResult.Err(MechanicsFailure.InvalidInput("Source '$label' mass must be finite and > 0"))
      }
      val gi = when (val r = NewtonianGravitation.fieldAt(mass, pos, probePosM)) {
        is MechanicsResult.Ok -> r.value
        is MechanicsResult.Err -> return r
      }
      val dist = (probePosM - pos).magnitude()
      val phi = when (val r = NewtonianGravitation.potential(mass, dist)) {
        is MechanicsResult.Ok -> r.value
        is MechanicsResult.Err -> return r
      }
      gNet += gi
      scalarSum += gi.magnitude()
      phiNet += phi
      specs.add(FieldSourceSpec(label, mass, pos, gi))
    }
    val nullX = if (sourcesInput.size == 2) {
      val (_, m1, p1) = sourcesInput[0]
      val (_, m2, p2) = sourcesInput[1]
      val frac = sqrt(m1) / (sqrt(m1) + sqrt(m2))
      p1.x + (p2.x - p1.x) * frac
    } else null
    return MechanicsResult.Ok(
      FieldSuperpositionEval(
        sources = specs,
        probePosM = probePosM,
        netField = gNet,
        netMagnitudeMPerS2 = gNet.magnitude(),
        scalarMagnitudeSumMPerS2 = scalarSum,
        potentialNetJPerKg = phiNet,
        nullPointXM = nullX,
        scopeNote = "Linear vector superposition g_net = Σ gᵢ and scalar superposition Φ_net = Σ Φᵢ. Vector cancellation makes |g_net| ≤ Σ|gᵢ|.",
      ),
    )
  }

  // ---- G9: Gravitational acceleration ----
  fun evaluateGravitationalAcceleration(
    body: GravityBodyPreset,
    testMassKg: Double,
    fallDurationS: Double,
  ): MechanicsResult<GravitationalAccelerationEval> {
    if (!testMassKg.isFinite() || testMassKg <= 0.0 || !fallDurationS.isFinite() || fallDurationS <= 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Test mass and fall duration must be finite and > 0"))
    }
    val massKg = body.mu / G
    val gVec = when (val r = NewtonianGravitation.fieldAt(massKg, Vec3.ZERO, Vec3(body.radiusM, 0.0, 0.0))) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val g0 = gVec.magnitude()
    val fTest = testMassKg * g0
    val accel = fTest / testMassKg
    val speedCurve = (0..24).map { i ->
      val t = fallDurationS * i / 24.0
      t to (g0 * t)
    }
    val distCurve = (0..24).map { i ->
      val t = fallDurationS * i / 24.0
      t to (0.5 * g0 * t * t)
    }
    return MechanicsResult.Ok(
      GravitationalAccelerationEval(
        body = body,
        testMassKg = testMassKg,
        surfaceGravityMPerS2 = g0,
        forceOnTestMassN = fTest,
        accelerationMPerS2 = accel,
        fallDurationS = fallDurationS,
        finalSpeedMPerS = g0 * fallDurationS,
        dropDistanceM = 0.5 * g0 * fallDurationS * fallDurationS,
        speedCurve = speedCurve,
        distanceCurve = distCurve,
        scopeNote = "Equivalence principle: a = F/m = GM/R² = g₀ independent of test mass m. Free-fall curves neglect drag and assume drop distance ≪ R.",
      ),
    )
  }

  // ---- G10: Variation of gravity with altitude ----
  fun evaluateAltitudeGravity(
    body: GravityBodyPreset,
    altitudeKm: Double,
  ): MechanicsResult<AltitudeGravityEval> {
    if (!altitudeKm.isFinite() || altitudeKm < 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Altitude must be finite and >= 0 km"))
    }
    val r0 = body.radiusM
    val g0 = body.mu / (r0 * r0)
    val hM = altitudeKm * 1000.0
    val exact = body.mu / ((r0 + hM) * (r0 + hM))
    val linear = g0 * (1.0 - 2.0 * hM / r0)
    val relErr = abs(linear - exact) / maxOf(1e-30, exact)
    val hMaxKm = maxOf(altitudeKm * 1.4, (r0 / 1000.0) * 0.45)
    val exactCurve = (0..32).map { i ->
      val hk = hMaxKm * i / 32.0
      val hm = hk * 1000.0
      hk to (body.mu / ((r0 + hm) * (r0 + hm)))
    }
    val linearCurve = (0..32).map { i ->
      val hk = hMaxKm * i / 32.0
      hk to (g0 * (1.0 - 2.0 * hk * 1000.0 / r0))
    }
    return MechanicsResult.Ok(
      AltitudeGravityEval(
        body = body,
        altitudeKm = altitudeKm,
        surfaceGMPerS2 = g0,
        exactGMPerS2 = exact,
        linearApproxGMPerS2 = linear,
        fractionalGravity = exact / g0,
        approxRelativeError = relErr,
        exactCurve = exactCurve,
        linearCurve = linearCurve,
        scopeNote = "Exact spherical inverse-square g(h) = g₀/(1+h/R)² vs low-altitude linear approximation g₀(1−2h/R). Neglects rotation and oblateness.",
      ),
    )
  }

  // ---- G11: Variation of gravity with depth ----
  fun evaluateDepthGravity(
    depthKm: Double,
    coreDensityRatio: Double = 2.4,
  ): MechanicsResult<DepthGravityEval> {
    val rE = OrbitalConstants.EARTH_EQUATORIAL_RADIUS_M
    val rKm = rE / 1000.0
    if (!depthKm.isFinite() || depthKm < 0.0 || depthKm > rKm) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Depth must be in [0, ${String.format("%.0f", rKm)}] km"))
    }
    if (!coreDensityRatio.isFinite() || coreDensityRatio < 1.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Core-to-mantle density ratio must be >= 1.0"))
    }
    val g0 = OrbitalConstants.GM_EARTH / (rE * rE)
    val mTotal = OrbitalConstants.GM_EARTH / G
    val rCoreFrac = 0.546 // ~3,480 km core-mantle boundary
    // Normalize 2-layer densities so total mass matches Earth exactly
    val fVolCore = rCoreFrac * rCoreFrac * rCoreFrac
    val rhoMantle = (mTotal / ((4.0 / 3.0) * PI * rE * rE * rE)) / (coreDensityRatio * fVolCore + (1.0 - fVolCore))
    val rhoCore = rhoMantle * coreDensityRatio

    fun gTwoLayer(rM: Double): Double {
      if (rM <= 0.0) return 0.0
      val rCoreM = rE * rCoreFrac
      val mEnc = if (rM <= rCoreM) {
        (4.0 / 3.0) * PI * rM * rM * rM * rhoCore
      } else {
        (4.0 / 3.0) * PI * rCoreM * rCoreM * rCoreM * rhoCore +
          (4.0 / 3.0) * PI * (rM * rM * rM - rCoreM * rCoreM * rCoreM) * rhoMantle
      }
      return (G * mEnc) / (rM * rM)
    }

    val rQuery = ((rKm - depthKm).coerceAtLeast(0.0)) * 1000.0
    val gUnif = g0 * (rQuery / rE)
    val g2L = gTwoLayer(rQuery)
    val unifCurve = (0..32).map { i ->
      val dk = rKm * i / 32.0
      dk to (g0 * (1.0 - dk / rKm))
    }
    val twoCurve = (0..32).map { i ->
      val dk = rKm * i / 32.0
      val rm = (rKm - dk) * 1000.0
      dk to gTwoLayer(rm)
    }
    return MechanicsResult.Ok(
      DepthGravityEval(
        earthRadiusKm = rKm,
        depthKm = depthKm,
        surfaceGMPerS2 = g0,
        uniformSphereGMPerS2 = gUnif,
        twoLayerGMPerS2 = g2L,
        coreRadiusKm = rKm * rCoreFrac,
        uniformCurve = unifCurve,
        twoLayerCurve = twoCurve,
        scopeNote = "Compares uniform-density g(d) = g₀(1−d/R) against an idealized 2-layer core/mantle model (r_CMB ≈ 3,480 km). Real Earth density follows PREM.",
      ),
    )
  }

  // ---- G12: Variation of gravity with latitude ----
  fun evaluateLatitudeGravity(
    latitudeDeg: Double,
    rotationScale: Double = 1.0,
  ): MechanicsResult<LatitudeGravityEval> {
    if (!latitudeDeg.isFinite() || latitudeDeg !in -90.0..90.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Latitude must be in [-90°, 90°]"))
    }
    if (!rotationScale.isFinite() || rotationScale !in 0.0..3.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Rotation scale must be in [0, 3]"))
    }
    val rE = OrbitalConstants.EARTH_EQUATORIAL_RADIUS_M
    val gPure = OrbitalConstants.GM_EARTH / (rE * rE)
    val omega = OrbitalConstants.EARTH_ROTATION_RATE_RAD_S * rotationScale
    val gEqRef = 9.780327 // WGS84/IGF reference equatorial gravity
    val beta = 0.0053024
    val beta1 = 0.0000058

    fun gSpherical(latDeg: Double): Pair<Double, Double> {
      val phi = latDeg * PI / 180.0
      val c = cos(phi); val s = sin(phi)
      val ac = omega * omega * rE * c
      val gRad = gPure - ac * c
      val gTan = ac * s
      val gMag = sqrt(gRad * gRad + gTan * gTan)
      val deflArcmin = atan2(gTan, gRad) * (180.0 / PI) * 60.0
      return gMag to deflArcmin
    }

    fun gEllipsoid(latDeg: Double): Double {
      val phi = latDeg * PI / 180.0
      val s = sin(phi); val s2 = sin(2.0 * phi)
      // Scale only centrifugal contribution approximately when user varies ω
      val base = gEqRef * (1.0 + beta * s * s - beta1 * s2 * s2)
      val dCent = (omega * omega - OrbitalConstants.EARTH_ROTATION_RATE_RAD_S * OrbitalConstants.EARTH_ROTATION_RATE_RAD_S) * rE * cos(phi) * cos(phi)
      return base - dCent
    }

    val (gSph, defl) = gSpherical(latitudeDeg)
    val phi = latitudeDeg * PI / 180.0
    val centRed = omega * omega * rE * cos(phi) * cos(phi)
    val sCurve = (0..30).map { i ->
      val ld = 90.0 * i / 30.0
      ld to gSpherical(ld).first
    }
    val eCurve = (0..30).map { i ->
      val ld = 90.0 * i / 30.0
      ld to gEllipsoid(ld)
    }
    return MechanicsResult.Ok(
      LatitudeGravityEval(
        latitudeDeg = latitudeDeg,
        equatorGMPerS2 = gSpherical(0.0).first,
        poleGMPerS2 = gSpherical(90.0).first,
        centrifugalReductionMPerS2 = centRed,
        sphericalRotatingGMPerS2 = gSph,
        ellipsoidReferenceGMPerS2 = gEllipsoid(latitudeDeg),
        plumbDeflectionArcmin = defl,
        sphericalCurve = sCurve,
        ellipsoidCurve = eCurve,
        scopeNote = "Spherical rotating model g_eff = |g − ω×(ω×r)| vs WGS84/IGF oblate ellipsoid reference. Centrifugal force accounts for ~66% of Earth's pole-equator Δg; oblateness ~34%.",
      ),
    )
  }

  // ---- G13: Gravitational shielding misconceptions ----
  fun evaluateShieldingMisconception(
    sourceMassKg: Double,
    barrierEnabled: Boolean,
    barrierMassKg: Double,
    probeXM: Double,
  ): MechanicsResult<ShieldingMisconceptionEval> {
    if (!sourceMassKg.isFinite() || sourceMassKg <= 0.0 || !barrierMassKg.isFinite() || barrierMassKg <= 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Source and barrier masses must be > 0"))
    }
    val srcPos = Vec3(-5.0, 0.0, 0.0)
    val barPos = Vec3(0.0, 0.0, 0.0)
    val probePos = Vec3(probeXM.coerceIn(1.5, 7.0), 0.0, 0.0)
    val gNo = when (val r = NewtonianGravitation.fieldAt(sourceMassKg, srcPos, probePos)) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return r
    }
    val gBar = if (barrierEnabled) {
      when (val r = NewtonianGravitation.fieldAt(barrierMassKg, barPos, probePos)) {
        is MechanicsResult.Ok -> r.value
        is MechanicsResult.Err -> return r
      }
    } else Vec3.ZERO
    val gWith = gNo + gBar
    return MechanicsResult.Ok(
      ShieldingMisconceptionEval(
        sourceMassKg = sourceMassKg,
        sourcePosM = srcPos,
        barrierEnabled = barrierEnabled,
        barrierMassKg = barrierMassKg,
        barrierPosM = barPos,
        probePosM = probePos,
        gWithoutBarrier = gNo,
        gBarrierOnly = gBar,
        gWithBarrier = gWith,
        deltaMagnitudeMPerS2 = gWith.magnitude() - gNo.magnitude(),
        shellInternalSelfFieldMPerS2 = 0.0,
        externalFieldInsideShellMPerS2 = gNo.magnitude(),
        scopeNote = "NO gravitational shielding exists in Newtonian gravity: mass is always positive, so inserting a barrier ADDS to the attractive field (Δ|g| ≥ 0). A hollow shell cancels only its OWN interior field, never external sources.",
      ),
    )
  }

  // ---- G14: Gravitational potential of spherical bodies ----
  fun evaluateSphericalPotential(
    massKg: Double,
    radiusM: Double,
    queryRatioR: Double,
  ): MechanicsResult<SphericalPotentialEval> {
    if (!massKg.isFinite() || massKg <= 0.0 || !radiusM.isFinite() || radiusM <= 0.0 ||
      !queryRatioR.isFinite() || queryRatioR < 0.0
    ) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Mass > 0, radius > 0, and query r/R >= 0 required"))
    }
    val phiR = -(G * massKg) / radiusM
    val absPhiR = abs(phiR)
    val rM = queryRatioR * radiusM

    fun solidPhi(r: Double): Double = if (r >= radiusM) {
      -(G * massKg) / r
    } else {
      val x = r / radiusM
      0.5 * phiR * (3.0 - x * x)
    }

    fun shellPhi(r: Double): Double = if (r >= radiusM) {
      -(G * massKg) / r
    } else {
      phiR
    }

    val eps = radiusM * 1e-9
    val contErr = abs(solidPhi(radiusM - eps) - solidPhi(radiusM + eps))
    val sCurve = (0..40).map { i ->
      val xr = 3.0 * i / 40.0
      xr to (solidPhi(xr * radiusM) / absPhiR)
    }
    val shCurve = (0..40).map { i ->
      val xr = 3.0 * i / 40.0
      xr to (shellPhi(xr * radiusM) / absPhiR)
    }
    return MechanicsResult.Ok(
      SphericalPotentialEval(
        massKg = massKg,
        radiusM = radiusM,
        queryRadiusM = rM,
        solidPotentialJPerKg = solidPhi(rM),
        shellPotentialJPerKg = shellPhi(rM),
        surfacePotentialJPerKg = phiR,
        centerSolidPotentialJPerKg = 1.5 * phiR,
        boundaryContinuityError = contErr,
        solidCurve = sCurve,
        shellCurve = shCurve,
        scopeNote = "Uniform solid sphere Φ_in = −(GM/2R)(3 − r²/R²), Φ(0) = 1.5 Φ(R); hollow shell Φ_in = −GM/R (constant). Both equal −GM/r continuously for r ≥ R.",
      ),
    )
  }

  // ---- G15: Gravitational field inside and outside a uniform sphere ----
  fun evaluateUniformSphereField(
    massKg: Double,
    radiusM: Double,
    queryRatioR: Double,
  ): MechanicsResult<UniformSphereFieldEval> {
    if (!massKg.isFinite() || massKg <= 0.0 || !radiusM.isFinite() || radiusM <= 0.0 ||
      !queryRatioR.isFinite() || queryRatioR < 0.0
    ) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Mass > 0, radius > 0, and query r/R >= 0 required"))
    }
    val gR = (G * massKg) / (radiusM * radiusM)
    val rM = queryRatioR * radiusM

    fun solidG(r: Double): Double = if (r >= radiusM) {
      (G * massKg) / (r * r)
    } else {
      (G * massKg * r) / (radiusM * radiusM * radiusM)
    }

    fun shellG(r: Double): Double = if (r >= radiusM) {
      (G * massKg) / (r * r)
    } else {
      0.0
    }

    val eps = radiusM * 1e-9
    val contErr = abs(solidG(radiusM - eps) - solidG(radiusM + eps))
    val encFrac = if (queryRatioR >= 1.0) 1.0 else queryRatioR * queryRatioR * queryRatioR
    val sCurve = (0..40).map { i ->
      val xr = 3.0 * i / 40.0
      xr to (solidG(xr * radiusM) / gR)
    }
    val shCurve = (0..40).map { i ->
      val xr = 3.0 * i / 40.0
      xr to (shellG(xr * radiusM) / gR)
    }
    return MechanicsResult.Ok(
      UniformSphereFieldEval(
        massKg = massKg,
        radiusM = radiusM,
        queryRadiusM = rM,
        solidFieldMPerS2 = solidG(rM),
        shellFieldMPerS2 = shellG(rM),
        surfaceFieldMPerS2 = gR,
        enclosedMassFraction = encFrac,
        continuityErrorAtSurface = contErr,
        solidCurve = sCurve,
        shellCurve = shCurve,
        scopeNote = "By Newton's shell theorem, uniform solid sphere g_in = GMr/R³ grows linearly to g_R at r = R, then decays as GM/r². Thin shell has g = 0 inside with surface jump g_R.",
      ),
    )
  }
}
