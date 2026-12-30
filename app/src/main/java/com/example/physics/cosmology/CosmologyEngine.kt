package com.example.physics.cosmology

import com.example.physics.astrophysics.AstroConstants
import com.example.physics.foundations.PhysicalConstants
import com.example.physics.math.AdaptiveOdeConfig
import com.example.physics.math.AdaptiveOdeSolver
import com.example.physics.math.AnalysisResult
import com.example.physics.math.OdeSystem
import com.example.physics.math.Quadrature
import com.example.physics.math.QuadratureResult
import com.example.physics.statmech.StatMechResult
import com.example.physics.statmech.StatisticalMechanicsEngine
import com.example.physics.thermodynamics.ThermoResult
import com.example.physics.thermodynamics.ThermodynamicsEngine
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sinh
import kotlin.math.sqrt

/**
 * Pure Kotlin/JVM homogeneous isotropic FLRW cosmology engine (`Branch A`, group **`A-A`**,
 * `A10–A12` & `A13–A15` educational scope; `INCOMPLETE_GROUPED_DESCRIPTIONS` per `DQI-002` —
 * no fabricated individual A concept IDs).
 *
 * Covers background FLRW metric relations (`ds² = c² dt² - a²[dr²/(1-kr²) + r² dΩ²]`),
 * Friedmann equations, Hubble evolution, comoving/transverse/angular-diameter/luminosity
 * distances, distance modulus, Etherington reciprocity, cosmic age/lookback integrals,
 * numerical `a(t)` expansion-history integration, and equilibrium CMB thermodynamics.
 *
 * Excludes linear/nonlinear perturbation theory, Boltzmann hierarchies (`CMB C_ℓ`),
 * inflation dynamics, `N`-body structure formation, and dynamic dark energy `w(a)`.
 */
object CosmologyEngine {
  private val G = PhysicalConstants.GRAVITATIONAL_CONSTANT_G
  private val C_M_S = PhysicalConstants.SPEED_OF_LIGHT_C
  private val C_KM_S = C_M_S / 1000.0
  private val ZETA_3 = 1.202_056_903_159_594_2
  private val KB = PhysicalConstants.BOLTZMANN_CONSTANT_KB
  private val HBAR = PhysicalConstants.REDUCED_PLANCK_HBAR

  /** Tolerance below which `|Ω_k|` is treated as spatially flat to avoid `sin/sinh(0)/0` cancellation. */
  private const val FLATNESS_EPS = 1e-10

  // ---- Redshift / scale factor / Hubble conversions ----

  /** Scale factor `a = 1 / (1 + z)` for `z > -1`. */
  fun scaleFactorFromRedshift(z: Double): CosmologyResult<Double> {
    if (!z.isFinite() || z <= -1.0) {
      return errInvalid("Redshift z must be finite and > -1, got $z")
    }
    return CosmologyResult.Ok(1.0 / (1.0 + z))
  }

  /** Redshift `z = 1 / a - 1` for `a > 0`. */
  fun redshiftFromScaleFactor(a: Double): CosmologyResult<Double> {
    if (!a.isFinite() || a <= 0.0) {
      return errInvalid("Scale factor a must be finite and > 0, got $a")
    }
    return CosmologyResult.Ok(1.0 / a - 1.0)
  }

  /** Converts Hubble constant from `km/s/Mpc` to SI `s⁻¹`. */
  fun hubblePerS(h0KmSPerMpc: Double): CosmologyResult<Double> {
    if (!h0KmSPerMpc.isFinite() || h0KmSPerMpc <= 0.0) {
      return errInvalid("H0 must be finite and > 0 km/s/Mpc, got $h0KmSPerMpc")
    }
    return CosmologyResult.Ok((h0KmSPerMpc * 1000.0) / AstroConstants.MEGAPARSEC_M)
  }

  /** Hubble distance `D_H = c / H_0` in Mpc. */
  fun hubbleDistanceMpc(h0KmSPerMpc: Double): CosmologyResult<Double> {
    if (!h0KmSPerMpc.isFinite() || h0KmSPerMpc <= 0.0) {
      return errInvalid("H0 must be finite and > 0 km/s/Mpc, got $h0KmSPerMpc")
    }
    return CosmologyResult.Ok(C_KM_S / h0KmSPerMpc)
  }

  /** Hubble time `t_H = 1 / H_0` in Gyr. */
  fun hubbleTimeGyr(h0KmSPerMpc: Double): CosmologyResult<Double> {
    val hSec = when (val r = hubblePerS(h0KmSPerMpc)) {
      is CosmologyResult.Ok -> r.value
      is CosmologyResult.Err -> return r
    }
    return CosmologyResult.Ok((1.0 / hSec) / AstroConstants.GYR_S)
  }

  /** Critical mass density `ρ_c = 3 H² / (8π G)` in `kg/m³` for Hubble rate in `km/s/Mpc`. */
  fun criticalDensityKgPerM3(hKmSPerMpc: Double): CosmologyResult<Double> {
    val hSec = when (val r = hubblePerS(hKmSPerMpc)) {
      is CosmologyResult.Ok -> r.value
      is CosmologyResult.Err -> return r
    }
    return CosmologyResult.Ok((3.0 * hSec * hSec) / (8.0 * PI * G))
  }

  // ---- Friedmann equations & expansion diagnostics ----

  /** `E²(z) = Ω_r (1+z)⁴ + Ω_m (1+z)³ + Ω_k (1+z)² + Ω_Λ`. */
  private fun eSquaredOfOnePlusZ(params: CosmologyParams, opz: Double): Double {
    val opz2 = opz * opz
    val opz3 = opz2 * opz
    val opz4 = opz2 * opz2
    return params.omegaR * opz4 + params.omegaM * opz3 + params.omegaK * opz2 + params.omegaLambda
  }

  /** Polynomial `P(a) = a⁴ E²(a) = Ω_r + Ω_m a + Ω_k a² + Ω_Λ a⁴` (finite at `a = 0`). */
  private fun pOfA(params: CosmologyParams, a: Double): Double {
    val a2 = a * a
    return params.omegaR + params.omegaM * a + params.omegaK * a2 + params.omegaLambda * a2 * a2
  }

  /** Validates finite cosmology parameters with physical non-negative matter/radiation densities. */
  fun validateParams(params: CosmologyParams): CosmologyFailure? {
    if (!params.h0KmSPerMpc.isFinite() || params.h0KmSPerMpc <= 0.0) {
      return CosmologyFailure.InvalidInput("h0KmSPerMpc must be finite and > 0, got ${params.h0KmSPerMpc}")
    }
    if (!params.omegaM.isFinite() || params.omegaM < 0.0) {
      return CosmologyFailure.InvalidInput("omegaM must be finite and >= 0, got ${params.omegaM}")
    }
    if (!params.omegaR.isFinite() || params.omegaR < 0.0) {
      return CosmologyFailure.InvalidInput("omegaR must be finite and >= 0, got ${params.omegaR}")
    }
    if (!params.omegaLambda.isFinite()) {
      return CosmologyFailure.InvalidInput("omegaLambda must be finite, got ${params.omegaLambda}")
    }
    if (!params.tCmb0K.isFinite() || params.tCmb0K <= 0.0) {
      return CosmologyFailure.InvalidInput("tCmb0K must be finite and > 0, got ${params.tCmb0K}")
    }
    return null
  }

  /** Dimensionless Hubble parameter `E(z) = H(z) / H_0`. */
  fun dimensionlessHubbleE(params: CosmologyParams, z: Double): CosmologyResult<Double> {
    validateParams(params)?.let { return CosmologyResult.Err(it) }
    if (!z.isFinite() || z <= -1.0) {
      return errInvalid("Redshift z must be finite and > -1, got $z")
    }
    val e2 = eSquaredOfOnePlusZ(params, 1.0 + z)
    if (!e2.isFinite() || e2 <= 0.0) {
      return errDomain("E²(z=$z) = $e2 <= 0: non-expanding/turnaround/forbidden FLRW state")
    }
    return CosmologyResult.Ok(sqrt(e2))
  }

  /** Hubble parameter `H(z) = H_0 E(z)` in `km/s/Mpc`. */
  fun hubbleParameterKmSPerMpc(params: CosmologyParams, z: Double): CosmologyResult<Double> {
    val e = when (val r = dimensionlessHubbleE(params, z)) {
      is CosmologyResult.Ok -> r.value
      is CosmologyResult.Err -> return r
    }
    return CosmologyResult.Ok(params.h0KmSPerMpc * e)
  }

  /** Hubble parameter `H(z)` in SI `s⁻¹`. */
  fun hubbleParameterPerS(params: CosmologyParams, z: Double): CosmologyResult<Double> {
    val hKm = when (val r = hubbleParameterKmSPerMpc(params, z)) {
      is CosmologyResult.Ok -> r.value
      is CosmologyResult.Err -> return r
    }
    return hubblePerS(hKm)
  }

  /** Deceleration parameter `q(z) = [Ω_r (1+z)⁴ + (1/2) Ω_m (1+z)³ - Ω_Λ] / E²(z)`. */
  fun decelerationParameterQ(params: CosmologyParams, z: Double): CosmologyResult<Double> {
    validateParams(params)?.let { return CosmologyResult.Err(it) }
    if (!z.isFinite() || z <= -1.0) {
      return errInvalid("Redshift z must be finite and > -1, got $z")
    }
    val opz = 1.0 + z
    val opz2 = opz * opz
    val e2 = eSquaredOfOnePlusZ(params, opz)
    if (!e2.isFinite() || e2 <= 0.0) {
      return errDomain("E²(z=$z) = $e2 <= 0: deceleration parameter undefined")
    }
    val num = params.omegaR * opz2 * opz2 + 0.5 * params.omegaM * opz2 * opz - params.omegaLambda
    return CosmologyResult.Ok(num / e2)
  }

  /** Full Friedmann equation diagnostics and effective density fractions at scale factor `a`. */
  fun friedmannDiagnostics(params: CosmologyParams, a: Double): CosmologyResult<FriedmannDiagnostics> {
    validateParams(params)?.let { return CosmologyResult.Err(it) }
    if (!a.isFinite() || a <= 0.0) {
      return errInvalid("Scale factor a must be finite and > 0, got $a")
    }
    val z = 1.0 / a - 1.0
    val opz = 1.0 / a
    val opz2 = opz * opz
    val e2 = eSquaredOfOnePlusZ(params, opz)
    if (!e2.isFinite() || e2 <= 0.0) {
      return errDomain("E²(a=$a) = $e2 <= 0: turnaround/forbidden FLRW state")
    }
    val e = sqrt(e2)
    val hKm = params.h0KmSPerMpc * e
    val hSec = (hKm * 1000.0) / AstroConstants.MEGAPARSEC_M
    val rhoC = (3.0 * hSec * hSec) / (8.0 * PI * G)
    val q = (params.omegaR * opz2 * opz2 + 0.5 * params.omegaM * opz2 * opz - params.omegaLambda) / e2
    val omEff = (params.omegaM * opz2 * opz) / e2
    val orEff = (params.omegaR * opz2 * opz2) / e2
    val okEff = (params.omegaK * opz2) / e2
    val olEff = params.omegaLambda / e2
    val residual = (omEff + orEff + okEff + olEff) - 1.0
    return CosmologyResult.Ok(
      FriedmannDiagnostics(
        tier = CosmologyModelTier.FLRW_ANALYTICAL,
        scaleFactorA = a,
        redshiftZ = z,
        dimensionlessHubbleE = e,
        hubblePerS = hSec,
        hubbleKmSPerMpc = hKm,
        criticalDensityKgPerM3 = rhoC,
        decelerationParameterQ = q,
        firstFriedmannResidual = residual,
        omegaMEffective = omEff,
        omegaREffective = orEff,
        omegaKEffective = okEff,
        omegaLambdaEffective = olEff,
      ),
    )
  }

  // ---- Cosmological distances (comoving, transverse, angular-diameter, luminosity) ----

  /** Line-of-sight comoving distance `D_C(z) = D_H ∫_0^z dz' / E(z')` in Mpc. */
  fun comovingDistanceMpc(
    params: CosmologyParams,
    z: Double,
    absTol: Double = 1e-10,
    relTol: Double = 1e-10,
  ): CosmologyResult<Double> {
    validateParams(params)?.let { return CosmologyResult.Err(it) }
    if (!z.isFinite() || z < 0.0) {
      return errInvalid("Redshift z must be finite and >= 0 for comovingDistanceMpc, got $z")
    }
    if (z == 0.0) return CosmologyResult.Ok(0.0)
    // Verify no turnaround/forbidden zone in [0, z]
    if (!hasPositiveESquaredOnZ(params, 0.0, z)) {
      return errDomain("E²(z') <= 0 encountered on [0, $z]: non-monotonic/bouncing cosmology")
    }
    val dH = C_KM_S / params.h0KmSPerMpc
    var domainViolated = false
    val q = Quadrature.adaptiveSimpson(
      f = { zp ->
        val e2 = eSquaredOfOnePlusZ(params, 1.0 + zp)
        if (!e2.isFinite() || e2 <= 0.0) {
          domainViolated = true
          Double.NaN
        } else {
          1.0 / sqrt(e2)
        }
      },
      a = 0.0,
      b = z,
      absTol = absTol,
      relTol = relTol,
    )
    if (domainViolated) {
      return errDomain("E²(z') <= 0 encountered during comoving distance quadrature on [0, $z]")
    }
    return when (q) {
      is QuadratureResult.Succeeded -> CosmologyResult.Ok(dH * q.value)
      is QuadratureResult.Failed -> CosmologyResult.Err(CosmologyFailure.NumericalFailure("Comoving distance quadrature failed: ${q.failure}"))
    }
  }

  /**
   * Computes `D_C`, `D_M` (transverse comoving), `D_A` (angular-diameter), `D_L` (luminosity),
   * distance modulus `μ = 5 log10(D_L / 10 pc)`, and Etherington reciprocity `D_L / ((1+z)² D_A)`.
   */
  fun distancesAtRedshift(
    params: CosmologyParams,
    z: Double,
    absTol: Double = 1e-10,
    relTol: Double = 1e-10,
  ): CosmologyResult<CosmologyDistancesResult> {
    val dC = when (val r = comovingDistanceMpc(params, z, absTol, relTol)) {
      is CosmologyResult.Ok -> r.value
      is CosmologyResult.Err -> return r
    }
    val dH = C_KM_S / params.h0KmSPerMpc
    val ok = params.omegaK
    val (dM, curvatureType) = when {
      abs(ok) <= FLATNESS_EPS -> dC to "Flat (Ω_k ≈ 0)"
      ok > 0.0 -> {
        val sqrtOk = sqrt(ok)
        (dH / sqrtOk) * sinh(sqrtOk * dC / dH) to "Open (Ω_k > 0)"
      }
      else -> {
        val sqrtAbsOk = sqrt(-ok)
        (dH / sqrtAbsOk) * sin(sqrtAbsOk * dC / dH) to "Closed (Ω_k < 0)"
      }
    }
    val opz = 1.0 + z
    val dA = dM / opz
    val dL = dM * opz
    val distMod = if (dL > 0.0) 5.0 * log10(dL * 1e6 / 10.0) else null
    val reciprocity = if (dA > 0.0) dL / (opz * opz * dA) else null
    return CosmologyResult.Ok(
      CosmologyDistancesResult(
        tier = CosmologyModelTier.FLRW_QUADRATURE,
        redshiftZ = z,
        scaleFactorA = 1.0 / opz,
        comovingDistanceMpc = dC,
        transverseComovingDistanceMpc = dM,
        angularDiameterDistanceMpc = dA,
        luminosityDistanceMpc = dL,
        distanceModulusMag = distMod,
        etheringtonReciprocityRatio = reciprocity,
        curvatureType = curvatureType,
        scopeNote = "Homogeneous isotropic FLRW metric distance; constant-w=-1 dark energy only",
      ),
    )
  }

  // ---- Cosmic age & lookback time ----

  /**
   * Computes cosmic age `t(a)` from `a = 0` to `aMax` in Gyr via smooth substitution `a = u²`,
   * eliminating the `√a` derivative singularity in matter-only cosmologies:
   * `t(aMax) = t_H ∫_0^{√aMax} [2 u³ / √(Ω_r + Ω_m u² + Ω_k u⁴ + Ω_Λ u⁸)] du`.
   */
  private fun cosmicAgeToScaleFactorGyr(
    params: CosmologyParams,
    aMax: Double,
    absTol: Double,
    relTol: Double,
  ): CosmologyResult<Double> {
    if (params.omegaR == 0.0 && params.omegaM == 0.0 && abs(params.omegaK) <= FLATNESS_EPS) {
      return errDomain("Pure de Sitter universe (Ω_r = Ω_m = Ω_k = 0) has infinite age as a -> 0")
    }
    if (!hasPositivePOnA(params, 1e-6 * aMax, aMax)) {
      return errDomain("P(a) = a⁴ E²(a) <= 0 on (0, $aMax]: loitering/bouncing cosmology has no Big Bang singularity in this interval")
    }
    val tH = when (val r = hubbleTimeGyr(params.h0KmSPerMpc)) {
      is CosmologyResult.Ok -> r.value
      is CosmologyResult.Err -> return r
    }
    val uMax = sqrt(aMax)
    var domainViolated = false
    val q = Quadrature.adaptiveSimpson(
      f = { u ->
        if (u == 0.0) {
          0.0
        } else {
          val u2 = u * u
          val u4 = u2 * u2
          val p = params.omegaR + params.omegaM * u2 + params.omegaK * u4 + params.omegaLambda * u4 * u4
          if (!p.isFinite() || p <= 0.0) {
            domainViolated = true
            Double.NaN
          } else {
            (2.0 * u * u2) / sqrt(p)
          }
        }
      },
      a = 0.0,
      b = uMax,
      absTol = absTol,
      relTol = relTol,
    )
    if (domainViolated) {
      return errDomain("P(a) <= 0 encountered during cosmic-time integration on (0, $aMax]")
    }
    return when (q) {
      is QuadratureResult.Succeeded -> CosmologyResult.Ok(tH * q.value)
      is QuadratureResult.Failed -> CosmologyResult.Err(CosmologyFailure.NumericalFailure("Cosmic age quadrature failed: ${q.failure}"))
    }
  }

  /** Present age of the universe `t_0` in Gyr. */
  fun ageOfUniverseGyr(
    params: CosmologyParams,
    absTol: Double = 1e-10,
    relTol: Double = 1e-10,
  ): CosmologyResult<Double> {
    validateParams(params)?.let { return CosmologyResult.Err(it) }
    return cosmicAgeToScaleFactorGyr(params, 1.0, absTol, relTol)
  }

  /** Lookback time `t_L(z) = t_H ∫_{1/(1+z)}^1 [a / √P(a)] da` in Gyr (finite even for de Sitter). */
  fun lookbackTimeGyr(
    params: CosmologyParams,
    z: Double,
    absTol: Double = 1e-10,
    relTol: Double = 1e-10,
  ): CosmologyResult<Double> {
    validateParams(params)?.let { return CosmologyResult.Err(it) }
    if (!z.isFinite() || z < 0.0) {
      return errInvalid("Redshift z must be finite and >= 0 for lookbackTimeGyr, got $z")
    }
    if (z == 0.0) return CosmologyResult.Ok(0.0)
    val aLow = 1.0 / (1.0 + z)
    if (!hasPositivePOnA(params, aLow, 1.0)) {
      return errDomain("P(a) <= 0 on [$aLow, 1.0]: non-monotonic/turnaround cosmology")
    }
    val tH = when (val r = hubbleTimeGyr(params.h0KmSPerMpc)) {
      is CosmologyResult.Ok -> r.value
      is CosmologyResult.Err -> return r
    }
    var domainViolated = false
    val q = Quadrature.adaptiveSimpson(
      f = { a ->
        val p = pOfA(params, a)
        if (!p.isFinite() || p <= 0.0) {
          domainViolated = true
          Double.NaN
        } else {
          a / sqrt(p)
        }
      },
      a = aLow,
      b = 1.0,
      absTol = absTol,
      relTol = relTol,
    )
    if (domainViolated) {
      return errDomain("P(a) <= 0 encountered during lookback-time quadrature on [$aLow, 1.0]")
    }
    return when (q) {
      is QuadratureResult.Succeeded -> CosmologyResult.Ok(tH * q.value)
      is QuadratureResult.Failed -> CosmologyResult.Err(CosmologyFailure.NumericalFailure("Lookback-time quadrature failed: ${q.failure}"))
    }
  }

  /** Combined cosmic age and lookback-time summary at redshift `z`. */
  fun cosmicTimeSummary(
    params: CosmologyParams,
    z: Double,
    absTol: Double = 1e-10,
    relTol: Double = 1e-10,
  ): CosmologyResult<CosmicTimeResult> {
    validateParams(params)?.let { return CosmologyResult.Err(it) }
    if (!z.isFinite() || z < 0.0) {
      return errInvalid("Redshift z must be finite and >= 0, got $z")
    }
    val tH = when (val r = hubbleTimeGyr(params.h0KmSPerMpc)) {
      is CosmologyResult.Ok -> r.value
      is CosmologyResult.Err -> return r
    }
    val t0 = when (val r = cosmicAgeToScaleFactorGyr(params, 1.0, absTol, relTol)) {
      is CosmologyResult.Ok -> r.value
      is CosmologyResult.Err -> return r
    }
    val tL = when (val r = lookbackTimeGyr(params, z, absTol, relTol)) {
      is CosmologyResult.Ok -> r.value
      is CosmologyResult.Err -> return r
    }
    return CosmologyResult.Ok(
      CosmicTimeResult(
        tier = CosmologyModelTier.FLRW_QUADRATURE,
        redshiftZ = z,
        scaleFactorA = 1.0 / (1.0 + z),
        hubbleTimeGyr = tH,
        ageAtZ0Gyr = t0,
        ageAtZGyr = t0 - tL,
        lookbackTimeGyr = tL,
        scopeNote = "FLRW proper-time integration using smooth a=u² substitution; constant w=-1",
      ),
    )
  }

  // ---- Numerical expansion history a(t) via EF-5 AdaptiveOdeSolver ----

  /**
   * Integrates the forward Friedmann expansion ODE `da/dt = (1/t_H) * √(P(a)) / a` in Gyr
   * from `tStartGyr` to `tEndGyr` starting at `aStart > 0`.
   */
  fun integrateExpansionHistory(
    params: CosmologyParams,
    aStart: Double,
    tStartGyr: Double,
    tEndGyr: Double,
    absTol: Double = 1e-10,
    relTol: Double = 1e-8,
  ): CosmologyResult<ExpansionHistoryResult> {
    validateParams(params)?.let { return CosmologyResult.Err(it) }
    if (!aStart.isFinite() || aStart <= 0.0 || !tStartGyr.isFinite() || !tEndGyr.isFinite() || tEndGyr <= tStartGyr) {
      return errInvalid("Require finite aStart > 0 and tEndGyr > tStartGyr")
    }
    val tH = when (val r = hubbleTimeGyr(params.h0KmSPerMpc)) {
      is CosmologyResult.Ok -> r.value
      is CosmologyResult.Err -> return r
    }
    if (pOfA(params, aStart) <= 0.0) {
      return errDomain("P(aStart=$aStart) <= 0: cannot start expanding integration from forbidden state")
    }
    val invTH = 1.0 / tH
    val ode = OdeSystem { _, y, out ->
      val a = y[0]
      val p = pOfA(params, a)
      out[0] = if (a <= 0.0 || p <= 0.0) Double.NaN else invTH * sqrt(p) / a
    }
    val cfg = AdaptiveOdeConfig(absTol = absTol, relTol = relTol, maxStepSize = (tEndGyr - tStartGyr) / 20.0)
    val sol = when (val r = AdaptiveOdeSolver.solve(ode, tStartGyr, doubleArrayOf(aStart), tEndGyr, cfg)) {
      is AnalysisResult.Ok -> r.value
      is AnalysisResult.Err -> return CosmologyResult.Err(CosmologyFailure.NumericalFailure("Expansion ODE failed: ${r.failure}"))
    }
    val traj = sol.trajectory ?: return CosmologyResult.Err(CosmologyFailure.NumericalFailure("Expansion trajectory missing"))
    val n = traj.sampleCount
    val times = traj.copyTimes()
    val aVals = DoubleArray(n) { i -> traj.stateAt(i).copyValues()[0] }
    val hVals = DoubleArray(n) { i ->
      val a = aVals[i]
      val p = pOfA(params, a)
      if (a > 0.0 && p >= 0.0) params.h0KmSPerMpc * sqrt(p) / (a * a) else Double.NaN
    }
    return CosmologyResult.Ok(
      ExpansionHistoryResult(
        tier = CosmologyModelTier.FLRW_ODE_EXPANSION,
        params = params,
        timesGyr = times,
        scaleFactors = aVals,
        hubbleKmSPerMpc = hVals,
        scopeNote = "Forward expanding branch integrated via Dormand–Prince 5(4); does not evolve past turnaround (P(a) <= 0)",
      ),
    )
  }

  // ---- CMB equilibrium blackbody state at redshift z (EF-9 delegation) ----

  /**
   * Computes equilibrium CMB photon-bath properties at redshift `z` with `T(z) = T_0 (1 + z)`,
   * delegating photon energy density and blackbody peak/pressure calculations to EF-9 engines.
   */
  fun cmbAtRedshift(params: CosmologyParams, z: Double): CosmologyResult<CmbRedshiftState> {
    validateParams(params)?.let { return CosmologyResult.Err(it) }
    if (!z.isFinite() || z <= -1.0) {
      return errInvalid("Redshift z must be finite and > -1, got $z")
    }
    val tempK = params.tCmb0K * (1.0 + z)
    val uGamma = when (val r = StatisticalMechanicsEngine.photonGasEnergyDensityJPerM3(tempK)) {
      is StatMechResult.Ok -> r.value
      is StatMechResult.Err -> return errInvalid("Photon gas energy density failed: ${r.failure}")
    }
    val bb = when (val r = ThermodynamicsEngine.blackbodySummary(tempK)) {
      is ThermoResult.Ok -> r.value
      is ThermoResult.Err -> return errInvalid("Blackbody summary failed: ${r.failure}")
    }
    // n_γ = (2 ζ(3) / π²) * (k_B T / (ℏ c))³
    val factor = (KB * tempK) / (HBAR * C_M_S)
    val nGamma = (2.0 * ZETA_3 / (PI * PI)) * factor * factor * factor
    return CosmologyResult.Ok(
      CmbRedshiftState(
        tier = CosmologyModelTier.CMB_BLACKBODY_DELEGATION,
        redshiftZ = z,
        temperatureK = tempK,
        energyDensityJPerM3 = uGamma,
        photonNumberDensityPerM3 = nGamma,
        blackbody = bb,
        scopeNote = "Ideal adiabatic equilibrium Planck spectrum T(z) = T0(1+z); excludes spectral distortions and anisotropies",
      ),
    )
  }

  // ---- Helpers ----

  private fun hasPositiveESquaredOnZ(params: CosmologyParams, zLow: Double, zHigh: Double, samples: Int = 128): Boolean {
    for (i in 0..samples) {
      val z = zLow + (zHigh - zLow) * (i.toDouble() / samples)
      val e2 = eSquaredOfOnePlusZ(params, 1.0 + z)
      if (!e2.isFinite() || e2 <= 0.0) return false
    }
    return true
  }

  private fun hasPositivePOnA(params: CosmologyParams, aLow: Double, aHigh: Double, samples: Int = 128): Boolean {
    for (i in 0..samples) {
      val a = aLow + (aHigh - aLow) * (i.toDouble() / samples)
      val p = pOfA(params, a)
      if (!p.isFinite() || p <= 0.0) return false
    }
    return true
  }

  private fun errInvalid(msg: String): CosmologyResult.Err = CosmologyResult.Err(CosmologyFailure.InvalidInput(msg))
  private fun errDomain(msg: String): CosmologyResult.Err = CosmologyResult.Err(CosmologyFailure.OutOfValidityDomain(msg))
}
