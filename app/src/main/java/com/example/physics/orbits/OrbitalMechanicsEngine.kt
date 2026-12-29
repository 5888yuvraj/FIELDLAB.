package com.example.physics.orbits

import com.example.physics.math.MathTolerances
import com.example.physics.math.ScalarRootConfig
import com.example.physics.math.ScalarRootFinder
import com.example.physics.math.ScalarRootResult
import com.example.physics.math.Vec3
import com.example.physics.mechanics.MechanicsResult
import com.example.physics.mechanics.NewtonianGravitation
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.asinh
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.atanh
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.cosh
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sinh
import kotlin.math.sqrt
import kotlin.math.tan
import kotlin.math.tanh

/**
 * Pure Kotlin/JVM analytical and Keplerian Orbital Mechanics engine (EF-7).
 *
 * Covers Branch G competencies `G16–G22`, `G23–G27` (regime classification), `G28–G34`, `G40`,
 * `G41`, and `G73` (patched-conic hyperbolic excess/`C₃`).
 *
 * All inputs and outputs use coherent **SI units** (`m`, `s`, `kg`, `rad`, `m/s`, `m³/s²`)
 * with right-handed inertial Cartesian coordinates.
 */
object OrbitalMechanicsEngine {

  // ---------------------------------------------------------------------------
  // 1. Fundamental two-body quantities & Kepler's three laws (G16–G22, G28–G30)
  // ---------------------------------------------------------------------------

  /** Standard gravitational parameter `μ = G M` (m³/s²). */
  fun standardGravitationalParameter(massKg: Double, gConstant: Double = OrbitalConstants.G): OrbitResult<Double> {
    if (!massKg.isFinite() || massKg <= 0.0 || !gConstant.isFinite() || gConstant <= 0.0) {
      return OrbitResult.Err(OrbitFailure.InvalidInput("massKg and gConstant must be finite and > 0"))
    }
    val mu = gConstant * massKg
    return if (mu.isFinite() && mu > 0.0) OrbitResult.Ok(mu)
    else OrbitResult.Err(OrbitFailure.NonFiniteOutput("Standard gravitational parameter overflowed"))
  }

  /** Mutual two-body gravitational parameter `μ = G (m₁ + m₂)` (m³/s²). */
  fun twoBodyMu(m1Kg: Double, m2Kg: Double, gConstant: Double = OrbitalConstants.G): OrbitResult<Double> {
    if (!m1Kg.isFinite() || m1Kg <= 0.0 || !m2Kg.isFinite() || m2Kg < 0.0 || !gConstant.isFinite() || gConstant <= 0.0) {
      return OrbitResult.Err(OrbitFailure.InvalidInput("m1Kg > 0, m2Kg >= 0, gConstant > 0 required"))
    }
    val mu = gConstant * (m1Kg + m2Kg)
    return if (mu.isFinite() && mu > 0.0) OrbitResult.Ok(mu)
    else OrbitResult.Err(OrbitFailure.NonFiniteOutput("Two-body μ overflowed"))
  }

  /** Two-body reduced mass `μ_red = m₁ m₂ / (m₁ + m₂)` (kg). */
  fun reducedMass(m1Kg: Double, m2Kg: Double): OrbitResult<Double> {
    if (!m1Kg.isFinite() || m1Kg <= 0.0 || !m2Kg.isFinite() || m2Kg <= 0.0) {
      return OrbitResult.Err(OrbitFailure.InvalidInput("m1Kg and m2Kg must be finite and > 0"))
    }
    val sum = m1Kg + m2Kg
    if (!sum.isFinite() || sum <= 0.0) {
      return OrbitResult.Err(OrbitFailure.NonFiniteOutput("Total mass overflowed"))
    }
    return OrbitResult.Ok((m1Kg / sum) * m2Kg)
  }

  /** Specific orbital energy `ε = ½ v² - μ / r` (J/kg = m²/s²). */
  fun specificOrbitalEnergy(rM: Double, vMPerS: Double, mu: Double): OrbitResult<Double> {
    validateMu(mu)?.let { return it }
    if (!rM.isFinite() || rM <= 0.0 || !vMPerS.isFinite() || vMPerS < 0.0) {
      return OrbitResult.Err(OrbitFailure.InvalidInput("rM > 0 and vMPerS >= 0 required"))
    }
    val eps = 0.5 * vMPerS * vMPerS - mu / rM
    return if (eps.isFinite()) OrbitResult.Ok(eps)
    else OrbitResult.Err(OrbitFailure.NonFiniteOutput("Specific energy overflowed"))
  }

  /** Specific angular momentum vector `h = r × v` (m²/s). */
  fun specificAngularMomentum(positionM: Vec3, velocityMPerS: Vec3): OrbitResult<Vec3> {
    if (!positionM.isFinite() || !velocityMPerS.isFinite()) {
      return OrbitResult.Err(OrbitFailure.NonFiniteInput("Position and velocity vectors must be finite"))
    }
    val h = positionM.cross(velocityMPerS)
    return if (h.isFinite()) OrbitResult.Ok(h)
    else OrbitResult.Err(OrbitFailure.NonFiniteOutput("Specific angular momentum overflowed"))
  }

  /** Constant areal velocity `dA/dt = |r × v| / 2` (m²/s), Kepler's second law (G17). */
  fun arealVelocity(positionM: Vec3, velocityMPerS: Vec3): OrbitResult<Double> =
    when (val h = specificAngularMomentum(positionM, velocityMPerS)) {
      is OrbitResult.Ok -> OrbitResult.Ok(0.5 * h.value.magnitude())
      is OrbitResult.Err -> h
    }

  /**
   * Vis-viva speed `v = √(μ (2/r - 1/a))` (m/s).
   * Pass `semiMajorAxisM = Double.POSITIVE_INFINITY` for parabolic orbits, or `< 0` for hyperbolic.
   */
  fun visVivaSpeed(rM: Double, semiMajorAxisM: Double, mu: Double): OrbitResult<Double> {
    validateMu(mu)?.let { return it }
    if (!rM.isFinite() || rM <= 0.0) {
      return OrbitResult.Err(OrbitFailure.InvalidInput("rM must be finite and > 0"))
    }
    if (semiMajorAxisM.isNaN() || semiMajorAxisM == 0.0) {
      return OrbitResult.Err(OrbitFailure.InvalidInput("semiMajorAxisM must be non-zero (use +∞ for parabolic)"))
    }
    val invA = if (semiMajorAxisM.isInfinite()) 0.0 else 1.0 / semiMajorAxisM
    val v2 = mu * (2.0 / rM - invA)
    if (!v2.isFinite()) {
      return OrbitResult.Err(OrbitFailure.NonFiniteOutput("Vis-viva speed squared overflowed"))
    }
    if (v2 < 0.0) {
      // Allow tiny negative rounding right at apoapsis/periapsis boundary? Reject material violations.
      return if (v2 > -1e-12 * mu / rM) OrbitResult.Ok(0.0)
      else OrbitResult.Err(
        OrbitFailure.InvalidInput("Radius r=$rM m is unreachable for semi-major axis a=$semiMajorAxisM m (v²=$v2)"),
      )
    }
    return OrbitResult.Ok(sqrt(v2))
  }

  /** Orbital period `T = 2π √(a³ / μ)` (s) for bound orbits (`a > 0`), Kepler's third law (G18, G22). */
  fun orbitalPeriod(semiMajorAxisM: Double, mu: Double): OrbitResult<Double> {
    validateMu(mu)?.let { return it }
    if (!semiMajorAxisM.isFinite() || semiMajorAxisM <= 0.0) {
      return OrbitResult.Err(
        OrbitFailure.UnsupportedOrbitType("Orbital period is only defined for finite bound orbits (a > 0), got $semiMajorAxisM"),
      )
    }
    val period = MathTolerances.TWO_PI * sqrt((semiMajorAxisM / mu) * semiMajorAxisM * semiMajorAxisM)
    return if (period.isFinite() && period > 0.0) OrbitResult.Ok(period)
    else OrbitResult.Err(OrbitFailure.NonFiniteOutput("Orbital period overflowed"))
  }

  /** Semi-major axis `a = (μ (T / 2π)²)^(1/3)` (m) from period [periodS] (Kepler's third law). */
  fun semiMajorAxisFromPeriod(periodS: Double, mu: Double): OrbitResult<Double> {
    validateMu(mu)?.let { return it }
    if (!periodS.isFinite() || periodS <= 0.0) {
      return OrbitResult.Err(OrbitFailure.InvalidInput("periodS must be finite and > 0"))
    }
    val tOverTwoPi = periodS / MathTolerances.TWO_PI
    val a = cbrt(mu * tOverTwoPi * tOverTwoPi)
    return if (a.isFinite() && a > 0.0) OrbitResult.Ok(a)
    else OrbitResult.Err(OrbitFailure.NonFiniteOutput("Semi-major axis overflowed"))
  }

  /** Polar conic equation `r(ν) = p / (1 + e cos ν)` (m), Kepler's first law (G16). */
  fun conicRadius(semiLatusRectumM: Double, eccentricity: Double, trueAnomalyRad: Double): OrbitResult<Double> {
    if (!semiLatusRectumM.isFinite() || semiLatusRectumM <= 0.0 || !eccentricity.isFinite() || eccentricity < 0.0 || !trueAnomalyRad.isFinite()) {
      return OrbitResult.Err(OrbitFailure.InvalidInput("Invalid conic parameters (p > 0, e >= 0, ν finite)"))
    }
    val denom = 1.0 + eccentricity * cos(trueAnomalyRad)
    if (denom <= 0.0) {
      return OrbitResult.Err(
        OrbitFailure.UnsupportedOrbitType("True anomaly $trueAnomalyRad rad lies beyond hyperbolic/parabolic asymptote (1 + e cos ν = $denom)"),
      )
    }
    val r = semiLatusRectumM / denom
    return if (r.isFinite()) OrbitResult.Ok(r)
    else OrbitResult.Err(OrbitFailure.NonFiniteOutput("Conic radius overflowed"))
  }

  /** Circular orbit speed `v = √(μ / r)` (m/s) directly from `μ` (G19, G21). */
  fun circularOrbitSpeed(radiusM: Double, mu: Double): OrbitResult<Double> {
    validateMu(mu)?.let { return it }
    if (!radiusM.isFinite() || radiusM <= 0.0) {
      return OrbitResult.Err(OrbitFailure.InvalidInput("radiusM must be finite and > 0"))
    }
    val v = sqrt(mu / radiusM)
    return if (v.isFinite()) OrbitResult.Ok(v) else OrbitResult.Err(OrbitFailure.NonFiniteOutput("Speed overflowed"))
  }

  /** Circular orbit `(speedMPerS, periodS)` reusing EF-6A [NewtonianGravitation.circularOrbit]. */
  fun circularOrbitFromMass(centralMassKg: Double, radiusM: Double): OrbitResult<Pair<Double, Double>> =
    when (val r = NewtonianGravitation.circularOrbit(centralMassKg, radiusM)) {
      is MechanicsResult.Ok -> OrbitResult.Ok(r.value)
      is MechanicsResult.Err -> OrbitResult.Err(OrbitFailure.InvalidInput(r.failure.toString()))
    }

  /** Escape velocity `v_esc = √(2 μ / r)` (m/s) directly from `μ` (G28). */
  fun escapeVelocity(radiusM: Double, mu: Double): OrbitResult<Double> {
    validateMu(mu)?.let { return it }
    if (!radiusM.isFinite() || radiusM <= 0.0) {
      return OrbitResult.Err(OrbitFailure.InvalidInput("radiusM must be finite and > 0"))
    }
    return OrbitResult.Ok(sqrt((2.0 * mu) / radiusM))
  }

  /** Escape velocity (m/s) reusing EF-6A [NewtonianGravitation.escapeSpeed]. */
  fun escapeVelocityFromMass(centralMassKg: Double, radiusM: Double): OrbitResult<Double> =
    when (val r = NewtonianGravitation.escapeSpeed(centralMassKg, radiusM)) {
      is MechanicsResult.Ok -> OrbitResult.Ok(r.value)
      is MechanicsResult.Err -> OrbitResult.Err(OrbitFailure.InvalidInput(r.failure.toString()))
    }

  /** Minimum specific escape energy `μ / r` (J/kg) required from radius [radiusM] to reach `r = ∞` (G29). */
  fun specificEscapeEnergy(radiusM: Double, mu: Double): OrbitResult<Double> {
    validateMu(mu)?.let { return it }
    if (!radiusM.isFinite() || radiusM <= 0.0) {
      return OrbitResult.Err(OrbitFailure.InvalidInput("radiusM must be finite and > 0"))
    }
    return OrbitResult.Ok(mu / radiusM)
  }

  /** Flight-path angle `γ = atan2(r·v, |r × v|) ∈ [-π/2, π/2]` (rad) from Cartesian state. */
  fun flightPathAngle(positionM: Vec3, velocityMPerS: Vec3): OrbitResult<Double> {
    if (!positionM.isFinite() || !velocityMPerS.isFinite()) {
      return OrbitResult.Err(OrbitFailure.NonFiniteInput("State vectors must be finite"))
    }
    val rMag = positionM.magnitude()
    val vMag = velocityMPerS.magnitude()
    if (rMag == 0.0 || vMag == 0.0) {
      return OrbitResult.Err(OrbitFailure.DegenerateGeometry("Zero position or velocity magnitude"))
    }
    val hMag = positionM.cross(velocityMPerS).magnitude()
    val rDotV = positionM.dot(velocityMPerS)
    return OrbitResult.Ok(MathTolerances.canonicalizeZero(atan2(rDotV, hMag)))
  }

  /** Flight-path angle `γ = atan2(e sin ν, 1 + e cos ν)` (rad) from `(e, ν)`. */
  fun flightPathAngleFromElements(eccentricity: Double, trueAnomalyRad: Double): OrbitResult<Double> {
    if (!eccentricity.isFinite() || eccentricity < 0.0 || !trueAnomalyRad.isFinite()) {
      return OrbitResult.Err(OrbitFailure.InvalidInput("eccentricity >= 0 and finite trueAnomalyRad required"))
    }
    val denom = 1.0 + eccentricity * cos(trueAnomalyRad)
    if (denom <= 0.0) {
      return OrbitResult.Err(OrbitFailure.UnsupportedOrbitType("True anomaly beyond asymptote"))
    }
    return OrbitResult.Ok(MathTolerances.canonicalizeZero(atan2(eccentricity * sin(trueAnomalyRad), denom)))
  }

  /** Geostationary / synchronous orbital radius `r_GEO = (μ / ω²)^(1/3)` (m) (G23, G27). */
  fun geostationaryRadius(
    mu: Double = OrbitalConstants.GM_EARTH,
    rotationRateRadPerS: Double = OrbitalConstants.EARTH_ROTATION_RATE_RAD_S,
  ): OrbitResult<Double> {
    validateMu(mu)?.let { return it }
    if (!rotationRateRadPerS.isFinite() || rotationRateRadPerS <= 0.0) {
      return OrbitResult.Err(OrbitFailure.InvalidInput("rotationRateRadPerS must be finite and > 0"))
    }
    return OrbitResult.Ok(cbrt(mu / (rotationRateRadPerS * rotationRateRadPerS)))
  }

  /** Classifies an Earth-centered orbit into standard regimes (`G23–G27`). */
  fun classifyEarthOrbitRegime(
    periapsisAltitudeM: Double,
    apoapsisAltitudeM: Double?,
    eccentricity: Double,
    inclinationRad: Double,
  ): OrbitResult<EarthOrbitRegime> {
    if (!periapsisAltitudeM.isFinite() || !eccentricity.isFinite() || eccentricity < 0.0 || !inclinationRad.isFinite()) {
      return OrbitResult.Err(OrbitFailure.InvalidInput("Invalid Earth orbit classification inputs"))
    }
    if (apoapsisAltitudeM == null || eccentricity >= 1.0) return OrbitResult.Ok(EarthOrbitRegime.ESCAPE)
    if (!apoapsisAltitudeM.isFinite() || apoapsisAltitudeM < periapsisAltitudeM) {
      return OrbitResult.Err(OrbitFailure.InvalidInput("apoapsisAltitudeM must be >= periapsisAltitudeM"))
    }
    if (periapsisAltitudeM < 160_000.0) return OrbitResult.Ok(EarthOrbitRegime.SUBORBITAL)

    val rMean = OrbitalConstants.EARTH_EQUATORIAL_RADIUS_M + 0.5 * (periapsisAltitudeM + apoapsisAltitudeM)
    val rGeo = (geostationaryRadius() as OrbitResult.Ok).value
    val incDeg = MathTolerances.radiansToDegrees(inclinationRad)
    val isPolar = incDeg in 80.0..100.0
    val nearGeoRadius = abs(rMean - rGeo) <= 250_000.0
    val nearCircular = eccentricity <= 0.02

    return when {
      nearGeoRadius && nearCircular && incDeg <= 2.0 -> OrbitResult.Ok(EarthOrbitRegime.GEO)
      nearGeoRadius && nearCircular -> OrbitResult.Ok(EarthOrbitRegime.GSO)
      apoapsisAltitudeM <= 2_000_000.0 && isPolar -> OrbitResult.Ok(EarthOrbitRegime.POLAR_LEO)
      apoapsisAltitudeM <= 2_000_000.0 -> OrbitResult.Ok(EarthOrbitRegime.LEO)
      eccentricity >= 0.25 -> OrbitResult.Ok(EarthOrbitRegime.HEO)
      else -> OrbitResult.Ok(EarthOrbitRegime.MEO)
    }
  }

  /** Classifies conic orbit type from eccentricity and angular momentum. */
  fun classifyOrbit(
    eccentricity: Double,
    specificAngularMomentumM2PerS: Double,
    radiusM: Double,
    speedMPerS: Double,
    tolerances: OrbitalTolerances = OrbitalTolerances(),
  ): OrbitType {
    val hScale = radiusM * speedMPerS
    if (hScale > 0.0 && specificAngularMomentumM2PerS <= tolerances.angularMomentumRelTol * hScale) {
      return OrbitType.RECTILINEAR
    }
    return when {
      eccentricity <= tolerances.eccentricityTol -> OrbitType.CIRCULAR
      abs(eccentricity - 1.0) <= tolerances.nearParabolicTol -> OrbitType.PARABOLIC
      eccentricity < 1.0 -> OrbitType.ELLIPTICAL
      else -> OrbitType.HYPERBOLIC
    }
  }

  // ---------------------------------------------------------------------------
  // 2. Anomaly conversions & Kepler equation solvers (G20, G34)
  // ---------------------------------------------------------------------------

  /** Solves elliptic Kepler's equation `M = E - e sin E` for `e ∈ [0, 1)` via safeguarded Newton. */
  fun solveEllipticKepler(
    meanAnomalyRad: Double,
    eccentricity: Double,
    tolerances: OrbitalTolerances = OrbitalTolerances(),
  ): OrbitResult<Double> {
    if (!meanAnomalyRad.isFinite() || !eccentricity.isFinite()) {
      return OrbitResult.Err(OrbitFailure.NonFiniteInput("Mean anomaly and eccentricity must be finite"))
    }
    if (eccentricity < 0.0 || eccentricity >= 1.0) {
      return OrbitResult.Err(
        OrbitFailure.InvalidInput("Elliptic Kepler solver requires 0 <= e < 1, got $eccentricity"),
      )
    }
    val mNorm = MathTolerances.normalizeAzimuthRad(meanAnomalyRad)
    if (eccentricity == 0.0 || mNorm == 0.0 || abs(mNorm) == PI) {
      return OrbitResult.Ok(MathTolerances.normalizeAngleZeroToTwoPiRad(mNorm))
    }
    val sign = if (mNorm < 0.0) -1.0 else 1.0
    val mPos = abs(mNorm)
    val guess = if (eccentricity > 0.8) PI else min(mPos + 0.5 * eccentricity * sin(mPos), PI)
    val config = ScalarRootConfig(
      xAbsTol = tolerances.keplerAbsTolRad,
      xRelTol = 4.0 * MathTolerances.MACHINE_EPSILON_DOUBLE,
      residualAbsTol = tolerances.keplerAbsTolRad,
      maxIterations = tolerances.keplerMaxIterations,
      maxEvaluations = tolerances.keplerMaxIterations * 2 + 10,
    )
    val res = ScalarRootFinder.safeguardedNewton(
      f = { eAng -> eAng - eccentricity * sin(eAng) - mPos },
      df = { eAng -> 1.0 - eccentricity * cos(eAng) },
      a = 0.0,
      b = PI,
      config = config,
      initialGuess = guess,
    )
    return when (res) {
      is ScalarRootResult.Ok -> OrbitResult.Ok(
        MathTolerances.normalizeAngleZeroToTwoPiRad(sign * res.value.candidate.x),
      )
      is ScalarRootResult.Err -> OrbitResult.Err(
        OrbitFailure.ConvergenceFailure("Elliptic Kepler solve failed for M=$meanAnomalyRad, e=$eccentricity: ${res.failure}"),
      )
    }
  }

  /** Solves hyperbolic Kepler's equation `M_h = e sinh H - H` for `e > 1` via safeguarded Newton. */
  fun solveHyperbolicKepler(
    meanAnomalyRad: Double,
    eccentricity: Double,
    tolerances: OrbitalTolerances = OrbitalTolerances(),
  ): OrbitResult<Double> {
    if (!meanAnomalyRad.isFinite() || !eccentricity.isFinite()) {
      return OrbitResult.Err(OrbitFailure.NonFiniteInput("Mean anomaly and eccentricity must be finite"))
    }
    if (eccentricity <= 1.0) {
      return OrbitResult.Err(
        OrbitFailure.InvalidInput("Hyperbolic Kepler solver requires e > 1, got $eccentricity"),
      )
    }
    if (meanAnomalyRad == 0.0) return OrbitResult.Ok(0.0)
    val sign = if (meanAnomalyRad < 0.0) -1.0 else 1.0
    val mPos = abs(meanAnomalyRad)
    val fPos = { h: Double -> eccentricity * sinh(h) - h - mPos }
    val dfPos = { h: Double -> eccentricity * cosh(h) - 1.0 }

    // Safe upper bracket using monotonic growth of e*sinh(H) - H.
    var hHigh = if (mPos > 10.0) {
      max(1.0, ln((2.0 * mPos) / eccentricity) + 1.0)
    } else {
      max(1.0, asinh(mPos / max(eccentricity - 1.0, 1e-6)) + 0.5)
    }
    var expandCount = 0
    while (expandCount < 60) {
      val fh = fPos(hHigh)
      if (!fh.isFinite()) {
        return OrbitResult.Err(
          OrbitFailure.ConvergenceFailure("Hyperbolic Kepler bracket overflowed at H=$hHigh for M_h=$meanAnomalyRad, e=$eccentricity"),
        )
      }
      if (fh >= 0.0) break
      hHigh *= 1.5
      expandCount++
    }
    val fhFinal = fPos(hHigh)
    if (!fhFinal.isFinite() || fhFinal < 0.0) {
      return OrbitResult.Err(
        OrbitFailure.ConvergenceFailure("Failed to bracket hyperbolic Kepler root for M_h=$meanAnomalyRad, e=$eccentricity"),
      )
    }
    val initialGuess = min(hHigh * 0.5, if (mPos > 10.0) ln((2.0 * mPos) / eccentricity) else mPos / (eccentricity - 1.0))
      .coerceIn(0.0, hHigh)
    val config = ScalarRootConfig(
      xAbsTol = tolerances.keplerAbsTolRad,
      xRelTol = 4.0 * MathTolerances.MACHINE_EPSILON_DOUBLE,
      residualAbsTol = tolerances.keplerAbsTolRad * max(1.0, mPos),
      maxIterations = tolerances.keplerMaxIterations,
      maxEvaluations = tolerances.keplerMaxIterations * 2 + 10,
    )
    return when (val res = ScalarRootFinder.safeguardedNewton(fPos, dfPos, 0.0, hHigh, config, initialGuess)) {
      is ScalarRootResult.Ok -> OrbitResult.Ok(MathTolerances.canonicalizeZero(sign * res.value.candidate.x))
      is ScalarRootResult.Err -> OrbitResult.Err(
        OrbitFailure.ConvergenceFailure("Hyperbolic Kepler solve failed: ${res.failure}"),
      )
    }
  }

  /**
   * Closed-form exact solution of Barker's parabolic equation:
   * `M_p = ½ (D + D³/3)` where `D = tan(ν/2)` and `M_p = √(μ / (2 q³)) (t - t_p)`.
   * Returns true anomaly `ν ∈ (-π, π)`.
   */
  fun solveParabolicBarker(parabolicMeanAnomaly: Double): OrbitResult<Double> {
    if (!parabolicMeanAnomaly.isFinite()) {
      return OrbitResult.Err(OrbitFailure.NonFiniteInput("parabolicMeanAnomaly must be finite"))
    }
    if (parabolicMeanAnomaly == 0.0) return OrbitResult.Ok(0.0)
    val sign = if (parabolicMeanAnomaly < 0.0) -1.0 else 1.0
    val b = 3.0 * abs(parabolicMeanAnomaly)
    // Exact Cardano-hyperbolic real root of D^3 + 3D - 2B = 0 avoiding cancellation for B > 0.
    val w = cbrt(b + sqrt(b * b + 1.0))
    val d = sign * (w - 1.0 / w)
    val nu = 2.0 * atan(d)
    return if (nu.isFinite()) OrbitResult.Ok(MathTolerances.canonicalizeZero(nu))
    else OrbitResult.Err(OrbitFailure.NonFiniteOutput("Parabolic Barker solution overflowed"))
  }

  fun meanAnomalyFromEccentric(eccentricAnomalyRad: Double, eccentricity: Double): OrbitResult<Double> {
    if (!eccentricAnomalyRad.isFinite() || !eccentricity.isFinite() || eccentricity < 0.0 || eccentricity >= 1.0) {
      return OrbitResult.Err(OrbitFailure.InvalidInput("Requires finite E and 0 <= e < 1"))
    }
    return OrbitResult.Ok(MathTolerances.canonicalizeZero(eccentricAnomalyRad - eccentricity * sin(eccentricAnomalyRad)))
  }

  fun meanAnomalyFromHyperbolic(hyperbolicAnomalyRad: Double, eccentricity: Double): OrbitResult<Double> {
    if (!hyperbolicAnomalyRad.isFinite() || !eccentricity.isFinite() || eccentricity <= 1.0) {
      return OrbitResult.Err(OrbitFailure.InvalidInput("Requires finite H and e > 1"))
    }
    val m = eccentricity * sinh(hyperbolicAnomalyRad) - hyperbolicAnomalyRad
    return if (m.isFinite()) OrbitResult.Ok(MathTolerances.canonicalizeZero(m))
    else OrbitResult.Err(OrbitFailure.NonFiniteOutput("Hyperbolic mean anomaly overflowed"))
  }

  fun meanAnomalyFromParabolicTrueAnomaly(trueAnomalyRad: Double): OrbitResult<Double> {
    if (!trueAnomalyRad.isFinite() || abs(trueAnomalyRad) >= PI) {
      return OrbitResult.Err(OrbitFailure.InvalidInput("Parabolic true anomaly must lie strictly inside (-π, π)"))
    }
    val d = tan(0.5 * trueAnomalyRad)
    val m = 0.5 * (d + (d * d * d) / 3.0)
    return if (m.isFinite()) OrbitResult.Ok(MathTolerances.canonicalizeZero(m))
    else OrbitResult.Err(OrbitFailure.NonFiniteOutput("Parabolic mean anomaly overflowed"))
  }

  /** Converts eccentric anomaly `E` to true anomaly `ν ∈ [0, 2π)` for `0 <= e < 1`. */
  fun eccentricToTrueAnomaly(eccentricAnomalyRad: Double, eccentricity: Double): OrbitResult<Double> {
    if (!eccentricAnomalyRad.isFinite() || !eccentricity.isFinite() || eccentricity < 0.0 || eccentricity >= 1.0) {
      return OrbitResult.Err(OrbitFailure.InvalidInput("Requires finite E and 0 <= e < 1"))
    }
    val nu = 2.0 * atan2(sqrt(1.0 + eccentricity) * sin(0.5 * eccentricAnomalyRad), sqrt(1.0 - eccentricity) * cos(0.5 * eccentricAnomalyRad))
    return OrbitResult.Ok(MathTolerances.normalizeAngleZeroToTwoPiRad(nu))
  }

  /** Converts true anomaly `ν` to eccentric anomaly `E ∈ [0, 2π)` for `0 <= e < 1`. */
  fun trueToEccentricAnomaly(trueAnomalyRad: Double, eccentricity: Double): OrbitResult<Double> {
    if (!trueAnomalyRad.isFinite() || !eccentricity.isFinite() || eccentricity < 0.0 || eccentricity >= 1.0) {
      return OrbitResult.Err(OrbitFailure.InvalidInput("Requires finite ν and 0 <= e < 1"))
    }
    val eAng = 2.0 * atan2(sqrt(1.0 - eccentricity) * sin(0.5 * trueAnomalyRad), sqrt(1.0 + eccentricity) * cos(0.5 * trueAnomalyRad))
    return OrbitResult.Ok(MathTolerances.normalizeAngleZeroToTwoPiRad(eAng))
  }

  /** Converts hyperbolic anomaly `H` to true anomaly `ν ∈ (-π, π)` for `e > 1`. */
  fun hyperbolicToTrueAnomaly(hyperbolicAnomalyRad: Double, eccentricity: Double): OrbitResult<Double> {
    if (!hyperbolicAnomalyRad.isFinite() || !eccentricity.isFinite() || eccentricity <= 1.0) {
      return OrbitResult.Err(OrbitFailure.InvalidInput("Requires finite H and e > 1"))
    }
    val nu = 2.0 * atan(sqrt((eccentricity + 1.0) / (eccentricity - 1.0)) * tanh(0.5 * hyperbolicAnomalyRad))
    return OrbitResult.Ok(MathTolerances.canonicalizeZero(nu))
  }

  /** Converts true anomaly `ν` (strictly inside asymptotes) to hyperbolic anomaly `H` for `e > 1`. */
  fun trueToHyperbolicAnomaly(trueAnomalyRad: Double, eccentricity: Double): OrbitResult<Double> {
    if (!trueAnomalyRad.isFinite() || !eccentricity.isFinite() || eccentricity <= 1.0) {
      return OrbitResult.Err(OrbitFailure.InvalidInput("Requires finite ν and e > 1"))
    }
    val nuNorm = MathTolerances.normalizeAzimuthRad(trueAnomalyRad)
    val nuMax = acos(-1.0 / eccentricity)
    if (abs(nuNorm) >= nuMax) {
      return OrbitResult.Err(
        OrbitFailure.UnsupportedOrbitType("True anomaly $nuNorm rad exceeds hyperbolic asymptote ±$nuMax rad"),
      )
    }
    val arg = sqrt((eccentricity - 1.0) / (eccentricity + 1.0)) * tan(0.5 * nuNorm)
    if (abs(arg) >= 1.0) {
      return OrbitResult.Err(OrbitFailure.UnsupportedOrbitType("True anomaly lies on or beyond hyperbolic asymptote"))
    }
    return OrbitResult.Ok(MathTolerances.canonicalizeZero(2.0 * atanh(arg)))
  }

  /** Converts mean anomaly `M` directly to true anomaly `ν` across elliptic, parabolic, and hyperbolic conics. */
  fun meanToTrueAnomaly(
    meanAnomalyRad: Double,
    eccentricity: Double,
    tolerances: OrbitalTolerances = OrbitalTolerances(),
  ): OrbitResult<Double> {
    if (!meanAnomalyRad.isFinite() || !eccentricity.isFinite() || eccentricity < 0.0) {
      return OrbitResult.Err(OrbitFailure.InvalidInput("Requires finite M and e >= 0"))
    }
    return when {
      eccentricity < 1.0 && abs(eccentricity - 1.0) > tolerances.nearParabolicTol -> {
        val eAng = when (val r = solveEllipticKepler(meanAnomalyRad, eccentricity, tolerances)) {
          is OrbitResult.Ok -> r.value
          is OrbitResult.Err -> return r
        }
        eccentricToTrueAnomaly(eAng, eccentricity)
      }
      abs(eccentricity - 1.0) <= tolerances.nearParabolicTol -> solveParabolicBarker(meanAnomalyRad)
      else -> {
        val hAng = when (val r = solveHyperbolicKepler(meanAnomalyRad, eccentricity, tolerances)) {
          is OrbitResult.Ok -> r.value
          is OrbitResult.Err -> return r
        }
        hyperbolicToTrueAnomaly(hAng, eccentricity)
      }
    }
  }

  // ---------------------------------------------------------------------------
  // 3. State vector <-> Classical orbital elements (G16, G20, G33, G34)
  // ---------------------------------------------------------------------------

  /**
   * Converts an inertial Cartesian [StateVector] to [ClassicalOrbitalElements].
   * Explicitly nulls undefined angles and populates [OrbitSingularity] flags for circular,
   * equatorial, and near-parabolic trajectories while preserving well-defined longitudes
   * (`u`, `ϖ`, `l`) so round-trips remain exact.
   */
  fun stateToElements(
    state: StateVector,
    mu: Double,
    tolerances: OrbitalTolerances = OrbitalTolerances(),
  ): OrbitResult<ClassicalOrbitalElements> {
    validateMu(mu)?.let { return it }
    if (!state.isFinite()) {
      return OrbitResult.Err(OrbitFailure.NonFiniteInput("StateVector must be finite"))
    }
    val rVec = state.positionM
    val vVec = state.velocityMPerS
    val r = rVec.magnitude()
    val v = vVec.magnitude()
    if (r <= 0.0 || !r.isFinite()) {
      return OrbitResult.Err(OrbitFailure.DegenerateGeometry("Zero or non-finite position magnitude"))
    }
    val hVec = rVec.cross(vVec)
    val h = hVec.magnitude()
    if (h <= tolerances.angularMomentumRelTol * r * v) {
      return OrbitResult.Err(
        OrbitFailure.DegenerateGeometry("Rectilinear/radial trajectory (|h|=$h m²/s) has no classical conic elements"),
      )
    }

    val p = (h * h) / mu
    val energy = 0.5 * v * v - mu / r
    val nVec = Vec3.UNIT_Z.cross(hVec) // k × h
    val n = nVec.magnitude()
    val rDotV = rVec.dot(vVec)
    val eVec = (rVec * (v * v - mu / r) - vVec * rDotV) / mu
    val e = eVec.magnitude()

    val inc = acos((hVec.z / h).coerceIn(-1.0, 1.0))
    val isCircular = e <= tolerances.eccentricityTol
    val isEquatorial = inc <= tolerances.inclinationTolRad || (PI - inc) <= tolerances.inclinationTolRad
    val isNearParabolic = abs(e - 1.0) <= tolerances.nearParabolicTol

    val singularities = LinkedHashSet<OrbitSingularity>()
    if (isCircular) singularities.add(OrbitSingularity.CIRCULAR)
    if (isEquatorial) singularities.add(OrbitSingularity.EQUATORIAL)
    if (isNearParabolic && !isCircular) singularities.add(OrbitSingularity.NEAR_PARABOLIC)

    val orbitType = when {
      isCircular -> OrbitType.CIRCULAR
      isNearParabolic -> OrbitType.PARABOLIC
      e < 1.0 -> OrbitType.ELLIPTICAL
      else -> OrbitType.HYPERBOLIC
    }

    val a = if (orbitType == OrbitType.PARABOLIC) Double.POSITIVE_INFINITY else -mu / (2.0 * energy)
    val periapsis = p / (1.0 + e)
    val apoapsis = if (orbitType == OrbitType.CIRCULAR || orbitType == OrbitType.ELLIPTICAL) {
      p / (1.0 - e)
    } else {
      null
    }
    val period = if (a.isFinite() && a > 0.0) {
      MathTolerances.TWO_PI * sqrt((a / mu) * a * a)
    } else {
      null
    }
    val meanMotion = if (period != null && period > 0.0) MathTolerances.TWO_PI / period else null

    // Signed equatorial angles using safe atan2/acos formulas.
    val raan: Double?
    val argPeriapsis: Double?
    val trueAnomaly: Double?
    val argLatitude: Double?
    val lonPeriapsis: Double?
    val trueLongitude: Double?

    if (!isEquatorial && !isCircular) {
      raan = MathTolerances.normalizeAngleZeroToTwoPiRad(atan2(nVec.y, nVec.x))
      val nUnit = nVec / n
      val hUnit = hVec / h
      val eUnit = eVec / e
      argPeriapsis = MathTolerances.normalizeAngleZeroToTwoPiRad(
        atan2(hUnit.dot(nUnit.cross(eUnit)), nUnit.dot(eUnit)),
      )
      trueAnomaly = MathTolerances.normalizeAngleZeroToTwoPiRad(
        atan2(hUnit.dot(eUnit.cross(rVec / r)), eUnit.dot(rVec / r)),
      )
      argLatitude = null
      lonPeriapsis = null
      trueLongitude = null
    } else if (!isEquatorial && isCircular) {
      raan = MathTolerances.normalizeAngleZeroToTwoPiRad(atan2(nVec.y, nVec.x))
      argPeriapsis = null
      trueAnomaly = null
      val nUnit = nVec / n
      val hUnit = hVec / h
      argLatitude = MathTolerances.normalizeAngleZeroToTwoPiRad(
        atan2(hUnit.dot(nUnit.cross(rVec / r)), nUnit.dot(rVec / r)),
      )
      lonPeriapsis = null
      trueLongitude = null
    } else if (isEquatorial && !isCircular) {
      raan = null
      argPeriapsis = null
      val hUnit = hVec / h
      val eUnit = eVec / e
      trueAnomaly = MathTolerances.normalizeAngleZeroToTwoPiRad(
        atan2(hUnit.dot(eUnit.cross(rVec / r)), eUnit.dot(rVec / r)),
      )
      argLatitude = null
      lonPeriapsis = MathTolerances.normalizeAngleZeroToTwoPiRad(atan2(eVec.y, eVec.x))
      trueLongitude = null
    } else {
      // Circular AND equatorial (prograde or retrograde).
      raan = null
      argPeriapsis = null
      trueAnomaly = null
      argLatitude = null
      lonPeriapsis = null
      trueLongitude = MathTolerances.normalizeAngleZeroToTwoPiRad(atan2(rVec.y, rVec.x))
    }

    return OrbitResult.Ok(
      ClassicalOrbitalElements(
        semiMajorAxisM = if (orbitType == OrbitType.PARABOLIC) Double.POSITIVE_INFINITY else a,
        semiLatusRectumM = p,
        eccentricity = if (isCircular) 0.0 else e,
        inclinationRad = inc,
        raanRad = raan,
        argPeriapsisRad = argPeriapsis,
        trueAnomalyRad = trueAnomaly,
        argLatitudeRad = argLatitude,
        longitudePeriapsisRad = lonPeriapsis,
        trueLongitudeRad = trueLongitude,
        orbitType = orbitType,
        singularities = singularities.toSet(),
        periapsisM = periapsis,
        apoapsisM = apoapsis,
        specificEnergyJPerKg = energy,
        specificAngularMomentumM2PerS = h,
        periodS = period,
        meanMotionRadPerS = meanMotion,
        epochS = state.epochS,
      ),
    )
  }

  /**
   * Converts [ClassicalOrbitalElements] back to an inertial Cartesian [StateVector], cleanly
   * resolving circular, equatorial, and parabolic representations using the well-defined
   * alternative longitudes (`u`, `ϖ`, `l`) when classical angles are `null`.
   */
  fun elementsToState(elements: ClassicalOrbitalElements, mu: Double): OrbitResult<StateVector> {
    validateMu(mu)?.let { return it }
    if (elements.orbitType == OrbitType.RECTILINEAR) {
      return OrbitResult.Err(OrbitFailure.UnsupportedOrbitType("Cannot convert rectilinear orbit via Keplerian angles"))
    }
    val p = elements.semiLatusRectumM
    val e = elements.eccentricity
    val inc = elements.inclinationRad
    if (!p.isFinite() || p <= 0.0 || !e.isFinite() || e < 0.0 || !inc.isFinite()) {
      return OrbitResult.Err(OrbitFailure.InvalidInput("Elements require p > 0, e >= 0, and finite inclination"))
    }

    val raanEff: Double
    val argPEff: Double
    val nuEff: Double
    when {
      elements.raanRad != null && elements.argPeriapsisRad != null && elements.trueAnomalyRad != null -> {
        raanEff = elements.raanRad
        argPEff = elements.argPeriapsisRad
        nuEff = elements.trueAnomalyRad
      }
      elements.raanRad != null && elements.argLatitudeRad != null -> {
        raanEff = elements.raanRad
        argPEff = 0.0
        nuEff = elements.argLatitudeRad
      }
      elements.longitudePeriapsisRad != null && elements.trueAnomalyRad != null -> {
        raanEff = 0.0
        // For retrograde equatorial orbits (i ≈ π), longitude of periapsis convention differs by sign of ω.
        argPEff = if (inc > 0.5 * PI) -elements.longitudePeriapsisRad else elements.longitudePeriapsisRad
        nuEff = elements.trueAnomalyRad
      }
      elements.trueLongitudeRad != null -> {
        raanEff = 0.0
        argPEff = 0.0
        nuEff = if (inc > 0.5 * PI) -elements.trueLongitudeRad else elements.trueLongitudeRad
      }
      else -> return OrbitResult.Err(
        OrbitFailure.SingularElements("Incomplete orbital angles for state reconstruction"),
      )
    }

    val denom = 1.0 + e * cos(nuEff)
    if (denom <= 0.0) {
      return OrbitResult.Err(OrbitFailure.UnsupportedOrbitType("True anomaly $nuEff rad exceeds orbit asymptote"))
    }
    val rMag = p / denom
    val rPq = Vec3(rMag * cos(nuEff), rMag * sin(nuEff), 0.0)
    val sqrtMuOverP = sqrt(mu / p)
    val vPq = Vec3(-sqrtMuOverP * sin(nuEff), sqrtMuOverP * (e + cos(nuEff)), 0.0)

    // Active rotation R_z(Ω) R_x(i) R_z(ω) from perifocal (PQW) to inertial (ECI) frame.
    val cO = cos(raanEff); val sO = sin(raanEff)
    val ci = cos(inc); val si = sin(inc)
    val cw = cos(argPEff); val sw = sin(argPEff)

    val pUnit = Vec3(cO * cw - sO * sw * ci, sO * cw + cO * sw * ci, sw * si)
    val qUnit = Vec3(-cO * sw - sO * cw * ci, -sO * sw + cO * cw * ci, cw * si)

    val pos = pUnit * rPq.x + qUnit * rPq.y
    val vel = pUnit * vPq.x + qUnit * vPq.y
    if (!pos.isFinite() || !vel.isFinite()) {
      return OrbitResult.Err(OrbitFailure.NonFiniteOutput("State reconstruction produced non-finite values"))
    }
    return OrbitResult.Ok(StateVector(pos, vel, elements.epochS))
  }

  /**
   * Analytically propagates Keplerian [elements] forward or backward by [dtS] seconds using
   * exact anomaly conversion (elliptic, circular, parabolic Barker, or hyperbolic).
   */
  fun propagateKeplerian(
    elements: ClassicalOrbitalElements,
    dtS: Double,
    mu: Double,
    tolerances: OrbitalTolerances = OrbitalTolerances(),
  ): OrbitResult<StateVector> {
    validateMu(mu)?.let { return it }
    if (!dtS.isFinite()) return OrbitResult.Err(OrbitFailure.NonFiniteInput("dtS must be finite"))
    if (dtS == 0.0) return elementsToState(elements, mu)

    val e = elements.eccentricity
    val p = elements.semiLatusRectumM
    val newEpoch = elements.epochS + dtS
    val updated = when (elements.orbitType) {
      OrbitType.CIRCULAR -> {
        val n = sqrt(mu / (p * p * p))
        when {
          elements.argLatitudeRad != null -> elements.copy(
            argLatitudeRad = MathTolerances.normalizeAngleZeroToTwoPiRad(elements.argLatitudeRad + n * dtS),
            epochS = newEpoch,
          )
          elements.trueLongitudeRad != null -> {
            val sign = if (elements.inclinationRad > 0.5 * PI) -1.0 else 1.0
            elements.copy(
              trueLongitudeRad = MathTolerances.normalizeAngleZeroToTwoPiRad(elements.trueLongitudeRad + sign * n * dtS),
              epochS = newEpoch,
            )
          }
          else -> return OrbitResult.Err(OrbitFailure.SingularElements("Circular orbit lacks argument of latitude or true longitude"))
        }
      }
      OrbitType.ELLIPTICAL -> {
        val nu0 = elements.trueAnomalyRad
          ?: return OrbitResult.Err(OrbitFailure.SingularElements("Elliptical orbit requires trueAnomalyRad"))
        val a = elements.semiMajorAxisM
        val n = sqrt(mu / (a * a * a))
        val e0 = (trueToEccentricAnomaly(nu0, e) as? OrbitResult.Ok)?.value
          ?: return OrbitResult.Err(OrbitFailure.NumericalFailure("Failed true→eccentric conversion"))
        val m0 = (meanAnomalyFromEccentric(e0, e) as? OrbitResult.Ok)?.value
          ?: return OrbitResult.Err(OrbitFailure.NumericalFailure("Failed eccentric→mean conversion"))
        val m1 = m0 + n * dtS
        val nu1 = when (val r = meanToTrueAnomaly(m1, e, tolerances)) {
          is OrbitResult.Ok -> r.value
          is OrbitResult.Err -> return r
        }
        elements.copy(trueAnomalyRad = nu1, epochS = newEpoch)
      }
      OrbitType.PARABOLIC -> {
        val nu0 = elements.trueAnomalyRad
          ?: return OrbitResult.Err(OrbitFailure.SingularElements("Parabolic orbit requires trueAnomalyRad"))
        val q = elements.periapsisM
        val m0 = when (val r = meanAnomalyFromParabolicTrueAnomaly(MathTolerances.normalizeAzimuthRad(nu0))) {
          is OrbitResult.Ok -> r.value
          is OrbitResult.Err -> return r
        }
        val nParabolic = sqrt(mu / (2.0 * q * q * q))
        val nu1 = when (val r = solveParabolicBarker(m0 + nParabolic * dtS)) {
          is OrbitResult.Ok -> r.value
          is OrbitResult.Err -> return r
        }
        elements.copy(trueAnomalyRad = MathTolerances.normalizeAngleZeroToTwoPiRad(nu1), epochS = newEpoch)
      }
      OrbitType.HYPERBOLIC -> {
        val nu0 = elements.trueAnomalyRad
          ?: return OrbitResult.Err(OrbitFailure.SingularElements("Hyperbolic orbit requires trueAnomalyRad"))
        val aAbs = abs(elements.semiMajorAxisM)
        val nH = sqrt(mu / (aAbs * aAbs * aAbs))
        val h0 = when (val r = trueToHyperbolicAnomaly(nu0, e)) {
          is OrbitResult.Ok -> r.value
          is OrbitResult.Err -> return r
        }
        val m0 = when (val r = meanAnomalyFromHyperbolic(h0, e)) {
          is OrbitResult.Ok -> r.value
          is OrbitResult.Err -> return r
        }
        val nu1 = when (val r = meanToTrueAnomaly(m0 + nH * dtS, e, tolerances)) {
          is OrbitResult.Ok -> r.value
          is OrbitResult.Err -> return r
        }
        elements.copy(trueAnomalyRad = MathTolerances.normalizeAngleZeroToTwoPiRad(nu1), epochS = newEpoch)
      }
      OrbitType.RECTILINEAR -> return OrbitResult.Err(OrbitFailure.UnsupportedOrbitType("Rectilinear Keplerian propagation unsupported"))
    }
    return elementsToState(updated, mu)
  }

  // ---------------------------------------------------------------------------
  // 4. Orbital transfers, plane changes & patched-conic flybys (G31–G33, G40, G73)
  // ---------------------------------------------------------------------------

  /** Two-impulse coplanar Hohmann transfer between circular radii [r1M] and [r2M] (raising or lowering). */
  fun hohmannTransfer(r1M: Double, r2M: Double, mu: Double): OrbitResult<HohmannTransferResult> {
    validateMu(mu)?.let { return it }
    if (!r1M.isFinite() || r1M <= 0.0 || !r2M.isFinite() || r2M <= 0.0) {
      return OrbitResult.Err(OrbitFailure.InvalidInput("r1M and r2M must be finite and > 0"))
    }
    val v1 = sqrt(mu / r1M)
    val v2 = sqrt(mu / r2M)
    val aT = 0.5 * (r1M + r2M)
    val eT = abs(r2M - r1M) / (r1M + r2M)
    val vT1 = sqrt(mu * (2.0 / r1M - 1.0 / aT))
    val vT2 = sqrt(mu * (2.0 / r2M - 1.0 / aT))
    val dv1 = vT1 - v1
    val dv2 = v2 - vT2
    val tof = PI * sqrt((aT / mu) * aT * aT)
    val n2 = sqrt(mu / (r2M * r2M * r2M))
    val phase = MathTolerances.normalizeAzimuthRad(PI - n2 * tof)
    return OrbitResult.Ok(
      HohmannTransferResult(
        r1M = r1M,
        r2M = r2M,
        v1CircularMPerS = v1,
        v2CircularMPerS = v2,
        vTransferPeriapsisOrStartMPerS = vT1,
        vTransferApoapsisOrEndMPerS = vT2,
        deltaV1MPerS = dv1,
        deltaV2MPerS = dv2,
        totalDeltaVMPerS = abs(dv1) + abs(dv2),
        transferSemiMajorAxisM = aT,
        transferEccentricity = eT,
        transferTimeS = tof,
        requiredPhaseAngleRad = phase,
      ),
    )
  }

  /** Three-impulse bi-elliptic transfer via intermediate apoapsis radius [rIntermediateM]. */
  fun biEllipticTransfer(
    r1M: Double,
    r2M: Double,
    rIntermediateM: Double,
    mu: Double,
  ): OrbitResult<BiEllipticTransferResult> {
    validateMu(mu)?.let { return it }
    if (!r1M.isFinite() || r1M <= 0.0 || !r2M.isFinite() || r2M <= 0.0 || !rIntermediateM.isFinite() || rIntermediateM < max(r1M, r2M)) {
      return OrbitResult.Err(OrbitFailure.InvalidInput("Requires 0 < r1, r2 <= rIntermediate"))
    }
    val hohmann = when (val r = hohmannTransfer(r1M, r2M, mu)) {
      is OrbitResult.Ok -> r.value
      is OrbitResult.Err -> return r
    }
    val v1 = sqrt(mu / r1M)
    val v2 = sqrt(mu / r2M)
    val a1 = 0.5 * (r1M + rIntermediateM)
    val a2 = 0.5 * (rIntermediateM + r2M)
    val dv1 = sqrt(mu * (2.0 / r1M - 1.0 / a1)) - v1
    val dv2 = sqrt(mu * (2.0 / rIntermediateM - 1.0 / a2)) - sqrt(mu * (2.0 / rIntermediateM - 1.0 / a1))
    val dv3 = v2 - sqrt(mu * (2.0 / r2M - 1.0 / a2))
    val totalDv = abs(dv1) + abs(dv2) + abs(dv3)
    val tof = PI * (sqrt((a1 / mu) * a1 * a1) + sqrt((a2 / mu) * a2 * a2))
    return OrbitResult.Ok(
      BiEllipticTransferResult(
        r1M = r1M,
        r2M = r2M,
        rIntermediateM = rIntermediateM,
        deltaV1MPerS = dv1,
        deltaV2MPerS = dv2,
        deltaV3MPerS = dv3,
        totalDeltaVMPerS = totalDv,
        transferTimeS = tof,
        hohmannComparisonTotalDeltaVMPerS = hohmann.totalDeltaVMPerS,
        isLowerDeltaVThanHohmann = totalDv < hohmann.totalDeltaVMPerS,
      ),
    )
  }

  /** Simple constant-speed inclination change `Δv = 2 v sin(|Δi| / 2)` (m/s). */
  fun planeChangeDeltaV(speedMPerS: Double, deltaInclinationRad: Double): OrbitResult<PlaneChangeResult> {
    if (!speedMPerS.isFinite() || speedMPerS < 0.0 || !deltaInclinationRad.isFinite()) {
      return OrbitResult.Err(OrbitFailure.InvalidInput("speedMPerS >= 0 and finite deltaInclinationRad required"))
    }
    val dv = 2.0 * speedMPerS * sin(0.5 * abs(deltaInclinationRad))
    return OrbitResult.Ok(PlaneChangeResult(speedMPerS, deltaInclinationRad, dv))
  }

  /**
   * Combined Hohmann transfer + plane change split between departure burn ([firstBurnFraction])
   * and arrival burn (`1 - firstBurnFraction`) via the law of cosines.
   * For raising orbits (`r2 > r1`), setting `firstBurnFraction = 0.0` (all at apoapsis) is near-optimal.
   */
  fun combinedHohmannPlaneChange(
    r1M: Double,
    r2M: Double,
    deltaInclinationRad: Double,
    mu: Double,
    firstBurnFraction: Double = 0.0,
  ): OrbitResult<CombinedTransferResult> {
    if (!deltaInclinationRad.isFinite() || !firstBurnFraction.isFinite() || firstBurnFraction !in 0.0..1.0) {
      return OrbitResult.Err(OrbitFailure.InvalidInput("deltaInclinationRad finite and firstBurnFraction in [0, 1] required"))
    }
    val h = when (val r = hohmannTransfer(r1M, r2M, mu)) {
      is OrbitResult.Ok -> r.value
      is OrbitResult.Err -> return r
    }
    val di1 = abs(deltaInclinationRad) * firstBurnFraction
    val di2 = abs(deltaInclinationRad) * (1.0 - firstBurnFraction)
    val dv1 = lawOfCosinesDeltaV(h.v1CircularMPerS, h.vTransferPeriapsisOrStartMPerS, di1)
    val dv2 = lawOfCosinesDeltaV(h.vTransferApoapsisOrEndMPerS, h.v2CircularMPerS, di2)
    return OrbitResult.Ok(
      CombinedTransferResult(
        baseHohmann = h,
        totalDeltaInclinationRad = deltaInclinationRad,
        burn1PlaneChangeRad = di1,
        burn2PlaneChangeRad = di2,
        deltaV1MPerS = dv1,
        deltaV2MPerS = dv2,
        totalDeltaVMPerS = dv1 + dv2,
      ),
    )
  }

  /** Hyperbolic excess speed `v_∞`, characteristic energy `C₃ = v_∞²`, and turning angle `δ`. */
  fun hyperbolicExcessAndC3(
    periapsisM: Double,
    periapsisSpeedMPerS: Double,
    mu: Double,
  ): OrbitResult<HyperbolicExcessResult> {
    validateMu(mu)?.let { return it }
    if (!periapsisM.isFinite() || periapsisM <= 0.0 || !periapsisSpeedMPerS.isFinite() || periapsisSpeedMPerS < 0.0) {
      return OrbitResult.Err(OrbitFailure.InvalidInput("periapsisM > 0 and periapsisSpeedMPerS >= 0 required"))
    }
    val vEsc = sqrt((2.0 * mu) / periapsisM)
    val c3 = periapsisSpeedMPerS * periapsisSpeedMPerS - vEsc * vEsc
    if (c3 < 0.0) {
      return OrbitResult.Err(
        OrbitFailure.UnsupportedOrbitType("Periapsis speed $periapsisSpeedMPerS m/s is below escape speed $vEsc m/s"),
      )
    }
    val vInf = sqrt(c3)
    val e = 1.0 + (periapsisM * c3) / mu
    val turning = 2.0 * asin((1.0 / e).coerceIn(0.0, 1.0))
    return OrbitResult.Ok(
      HyperbolicExcessResult(
        periapsisM = periapsisM,
        periapsisSpeedMPerS = periapsisSpeedMPerS,
        escapeSpeedAtPeriapsisMPerS = vEsc,
        vInfinityMPerS = vInf,
        characteristicEnergyC3M2PerS2 = c3,
        eccentricity = e,
        turningAngleRad = turning,
      ),
    )
  }

  /**
   * Patched-conic gravitational slingshot / hyperbolic flyby in the orbital plane spanned by
   * `v_∞,in` and [orbitNormal] (G40). Rotates `v_∞,in` by `±δ` where `δ = 2 arcsin(1/e)`.
   */
  fun gravityAssistFlyby(
    vSpacecraftInHelioMPerS: Vec3,
    vPlanetHelioMPerS: Vec3,
    periapsisM: Double,
    planetMu: Double,
    bendDirectionNormal: Vec3 = Vec3.UNIT_Z,
  ): OrbitResult<FlybyResult> {
    validateMu(planetMu)?.let { return it }
    if (!vSpacecraftInHelioMPerS.isFinite() || !vPlanetHelioMPerS.isFinite() || !periapsisM.isFinite() || periapsisM <= 0.0) {
      return OrbitResult.Err(OrbitFailure.InvalidInput("Finite velocities and periapsisM > 0 required"))
    }
    val n = bendDirectionNormal.normalizedOrNull()
      ?: return OrbitResult.Err(OrbitFailure.DegenerateGeometry("bendDirectionNormal must be non-zero"))
    val vInfIn = vSpacecraftInHelioMPerS - vPlanetHelioMPerS
    val vInfMag = vInfIn.magnitude()
    if (vInfMag == 0.0) {
      return OrbitResult.Err(OrbitFailure.DegenerateGeometry("Zero incoming hyperbolic excess velocity"))
    }
    val e = 1.0 + (periapsisM * vInfMag * vInfMag) / planetMu
    val delta = 2.0 * asin((1.0 / e).coerceIn(0.0, 1.0))
    // Rodrigues rotation around unit normal `n` by angle `delta`.
    val c = cos(delta); val s = sin(delta)
    val vInfOut = vInfIn * c + n.cross(vInfIn) * s + n * (n.dot(vInfIn) * (1.0 - c))
    val vOutHelio = vPlanetHelioMPerS + vInfOut
    val dv = (vOutHelio - vSpacecraftInHelioMPerS).magnitude()
    val dEps = 0.5 * (vOutHelio.magnitudeSquared() - vSpacecraftInHelioMPerS.magnitudeSquared())
    return OrbitResult.Ok(
      FlybyResult(
        vInfInHelioMPerS = vInfIn,
        vInfOutHelioMPerS = vInfOut,
        vSpacecraftOutHelioMPerS = vOutHelio,
        vInfMagnitudeMPerS = vInfMag,
        eccentricity = e,
        turningAngleRad = delta,
        heliocentricDeltaVMPerS = dv,
        specificHeliocentricEnergyChangeJPerKg = dEps,
      ),
    )
  }

  /** Computes relative geometry between [target] and [chaser] in inertial and target RSW/LVLH frames. */
  fun relativeOrbitGeometry(target: StateVector, chaser: StateVector): OrbitResult<RelativeOrbitGeometry> {
    if (!target.isFinite() || !chaser.isFinite()) {
      return OrbitResult.Err(OrbitFailure.NonFiniteInput("Target and chaser states must be finite"))
    }
    val rUnit = target.positionM.normalizedOrNull()
      ?: return OrbitResult.Err(OrbitFailure.DegenerateGeometry("Target position magnitude is zero"))
    val wUnit = target.positionM.cross(target.velocityMPerS).normalizedOrNull()
      ?: return OrbitResult.Err(OrbitFailure.DegenerateGeometry("Target angular momentum is zero"))
    val sUnit = wUnit.cross(rUnit)

    val relPos = chaser.positionM - target.positionM
    val relVel = chaser.velocityMPerS - target.velocityMPerS
    val range = relPos.magnitude()
    val rangeRate = if (range > 0.0) relPos.dot(relVel) / range else 0.0
    val relPosRsw = Vec3(relPos.dot(rUnit), relPos.dot(sUnit), relPos.dot(wUnit))
    val relVelRsw = Vec3(relVel.dot(rUnit), relVel.dot(sUnit), relVel.dot(wUnit))
    return OrbitResult.Ok(RelativeOrbitGeometry(relPos, relVel, range, rangeRate, relPosRsw, relVelRsw))
  }

  /** Synodic period `T_syn = 1 / |1/T₁ - 1/T₂|` (s) for two coplanar orbital periods. */
  fun synodicPeriod(period1S: Double, period2S: Double): OrbitResult<Double> {
    if (!period1S.isFinite() || period1S <= 0.0 || !period2S.isFinite() || period2S <= 0.0) {
      return OrbitResult.Err(OrbitFailure.InvalidInput("Periods must be finite and > 0"))
    }
    val diff = abs(1.0 / period1S - 1.0 / period2S)
    if (diff == 0.0) {
      return OrbitResult.Err(OrbitFailure.DegenerateGeometry("Equal orbital periods yield infinite synodic period"))
    }
    return OrbitResult.Ok(1.0 / diff)
  }

  private fun lawOfCosinesDeltaV(vA: Double, vB: Double, angleRad: Double): Double =
    sqrt(max(0.0, vA * vA + vB * vB - 2.0 * vA * vB * cos(angleRad)))

  private fun validateMu(mu: Double): OrbitResult.Err? =
    if (!mu.isFinite() || mu <= 0.0) {
      OrbitResult.Err(OrbitFailure.InvalidInput("Gravitational parameter μ must be finite and > 0, got $mu"))
    } else null
}
