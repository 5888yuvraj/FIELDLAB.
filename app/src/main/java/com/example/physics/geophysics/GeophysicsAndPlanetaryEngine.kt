package com.example.physics.geophysics

import com.example.physics.electromagnetism.EmResult
import com.example.physics.electromagnetism.MagnetostaticsAndInductionEngine
import com.example.physics.foundations.PhysicalConstants
import com.example.physics.math.Vec3
import com.example.physics.orbits.OrbitResult
import com.example.physics.orbits.OrbitalMechanicsEngine
import com.example.physics.plasma.PlasmaAndMhdEngine
import com.example.physics.plasma.PlasmaParameters
import com.example.physics.plasma.PlasmaResult
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure Kotlin/JVM geophysics and planetary physics engine (`Branch A`, group **`A-C`**,
 * `A31–A45` educational scope; `INCOMPLETE_GROUPED_DESCRIPTIONS` per `DQI-002` —
 * no fabricated individual A concept IDs).
 *
 * Covers layered spherical interiors (`M(r), g(r), P(r), I/(MR²)`), idealized gravity anomalies,
 * centered axial geomagnetic dipole fields, comparative planetary bulk properties,
 * Chapman–Ferraro magnetopause standoff, and delegated ionospheric plasma diagnostics.
 *
 * Reuses EF-2 [PhysicalConstants], EF-7 [OrbitalMechanicsEngine],
 * EF-11 [MagnetostaticsAndInductionEngine], and EF-12 [PlasmaAndMhdEngine].
 * Seismic wave propagation (`P, S, Rayleigh`) remains in EF-8 `SeismicWavesEngine` (no duplication).
 *
 * Excludes full seismic inversion, tectonic/mantle convection solvers, dynamo MHD simulation,
 * Earth rotation Chandler-wobble geodesy, and mission-specific remote-sensing retrievals.
 */
object GeophysicsAndPlanetaryEngine {
  private val G = PhysicalConstants.GRAVITATIONAL_CONSTANT_G
  private val MU0 = PhysicalConstants.VACUUM_PERMEABILITY_MU0
  private val R_GAS = PhysicalConstants.MOLAR_GAS_CONSTANT_R
  private val PROTON_MASS = PhysicalConstants.PROTON_MASS_KG

  /** Nominal centered axial Earth dipole moment magnitude (`A·m²`). */
  const val EARTH_DIPOLE_MOMENT_AM2: Double = 7.77e22
  const val MPS2_TO_MGAL: Double = 1.0e5

  // ---- Layered spherical interior models (A31–A33, A37–A39) ----

  /** Validates concentric shells: non-empty, finite, strictly increasing `outerRadiusM > 0`, `densityKgM3 > 0`. */
  private fun validateShells(shells: List<SphericalShell>): GeophysicsFailure? {
    if (shells.isEmpty()) return GeophysicsFailure.InvalidInput("shells must not be empty")
    var prevR = 0.0
    for (s in shells) {
      if (!s.outerRadiusM.isFinite() || s.outerRadiusM <= prevR) {
        return GeophysicsFailure.InvalidInput("Shell '${s.name}' outerRadiusM (${s.outerRadiusM}) must be finite and > $prevR")
      }
      if (!s.densityKgM3.isFinite() || s.densityKgM3 <= 0.0) {
        return GeophysicsFailure.InvalidInput("Shell '${s.name}' densityKgM3 (${s.densityKgM3}) must be finite and > 0")
      }
      prevR = s.outerRadiusM
    }
    return null
  }

  /** Computes whole-body mass, bulk density, surface gravity, central pressure, and `I/(MR²)` for layered shells. */
  fun summarizeLayeredInterior(shells: List<SphericalShell>): GeophysicsResult<LayeredInteriorSummary> {
    validateShells(shells)?.let { return GeophysicsResult.Err(it) }
    var rPrev = 0.0
    var totalMass = 0.0
    var totalI = 0.0
    val rOuter = shells.last().outerRadiusM
    for (s in shells) {
      val rOut = s.outerRadiusM
      val dr3 = rOut.pow(3) - rPrev.pow(3)
      val dr5 = rOut.pow(5) - rPrev.pow(5)
      totalMass += (4.0 / 3.0) * PI * s.densityKgM3 * dr3
      totalI += (8.0 / 15.0) * PI * s.densityKgM3 * dr5
      rPrev = rOut
    }
    val rhoMean = totalMass / ((4.0 / 3.0) * PI * rOuter.pow(3))
    val gSurf = (G * totalMass) / (rOuter * rOuter)
    val pCenter = exactPressureAtRadius(shells, 0.0)
    val moiFactor = totalI / (totalMass * rOuter * rOuter)
    return GeophysicsResult.Ok(
      LayeredInteriorSummary(
        tier = GeophysicsModelTier.LAYERED_SPHERE_ANALYTICAL,
        outerRadiusM = rOuter,
        totalMassKg = totalMass,
        meanDensityKgM3 = rhoMean,
        surfaceGravityMps2 = gSurf,
        centralPressurePa = pCenter,
        momentOfInertiaKgM2 = totalI,
        momentOfInertiaFactor = moiFactor,
        shells = shells.toList(),
        scopeNote = "Idealized constant-density concentric spherical shells; excludes self-compression EOS and oblateness",
      ),
    )
  }

  /** Evaluates enclosed mass, density, gravity, and hydrostatic pressure at radius [radiusM] (interior or exterior). */
  fun sampleLayeredInterior(shells: List<SphericalShell>, radiusM: Double): GeophysicsResult<RadialInteriorSample> {
    validateShells(shells)?.let { return GeophysicsResult.Err(it) }
    if (!radiusM.isFinite() || radiusM < 0.0) {
      return errInvalid("radiusM must be finite and >= 0, got $radiusM")
    }
    val rOuter = shells.last().outerRadiusM
    var rPrev = 0.0
    var mEnc = 0.0
    var rhoHere = 0.0
    var layerName = "Exterior"
    var found = false
    for (s in shells) {
      if (radiusM <= s.outerRadiusM) {
        mEnc += (4.0 / 3.0) * PI * s.densityKgM3 * (radiusM.pow(3) - rPrev.pow(3))
        rhoHere = s.densityKgM3
        layerName = s.name
        found = true
        break
      }
      mEnc += (4.0 / 3.0) * PI * s.densityKgM3 * (s.outerRadiusM.pow(3) - rPrev.pow(3))
      rPrev = s.outerRadiusM
    }
    val g = when {
      radiusM == 0.0 -> 0.0
      !found -> (G * mEnc) / (radiusM * radiusM)
      else -> (G * mEnc) / (radiusM * radiusM)
    }
    val p = if (radiusM >= rOuter) 0.0 else exactPressureAtRadius(shells, radiusM)
    return GeophysicsResult.Ok(
      RadialInteriorSample(
        tier = GeophysicsModelTier.LAYERED_SPHERE_ANALYTICAL,
        radiusM = radiusM,
        enclosedMassKg = mEnc,
        densityKgM3 = rhoHere,
        gravityMps2 = g,
        hydrostaticPressurePa = p,
        layerName = layerName,
      ),
    )
  }

  /**
   * Exact analytical hydrostatic pressure `P(r) = ∫_r^R ρ(r') g(r') dr'` for constant-density shells.
   * Inside shell `[r_in, r_out]`, `g(r') = (4/3)π G ρ r' + G M_base / r'²`, where
   * `M_base = M(r_in) - (4/3)π ρ r_in³` (`0` for the innermost shell).
   */
  private fun exactPressureAtRadius(shells: List<SphericalShell>, rEval: Double): Double {
    var pressure = 0.0
    var rIn = 0.0
    var mEnclosedAtIn = 0.0
    for (s in shells) {
      val rOut = s.outerRadiusM
      val rho = s.densityKgM3
      if (rEval < rOut) {
        val a = maxOf(rEval, rIn)
        val b = rOut
        val mBase = mEnclosedAtIn - (4.0 / 3.0) * PI * rho * rIn.pow(3)
        pressure += (2.0 / 3.0) * PI * G * rho * rho * (b * b - a * a)
        if (abs(mBase) > 0.0 && a > 0.0) {
          pressure += G * rho * mBase * (1.0 / a - 1.0 / b)
        }
      }
      mEnclosedAtIn += (4.0 / 3.0) * PI * rho * (rOut.pow(3) - rIn.pow(3))
      rIn = rOut
    }
    return pressure
  }

  // ---- Gravity anomalies (A34–A36) ----

  /**
   * First-order free-air gravity correction `+2 g_0 h / R` added to measured gravity to reduce
   * an observation at elevation [elevationM] above mean radius [planetRadiusM] to the reference datum.
   */
  fun freeAirCorrection(
    elevationM: Double,
    surfaceGravityMps2: Double,
    planetRadiusM: Double,
  ): GeophysicsResult<GravityAnomalyResult> {
    if (!elevationM.isFinite() || !surfaceGravityMps2.isFinite() || surfaceGravityMps2 <= 0.0 ||
      !planetRadiusM.isFinite() || planetRadiusM <= 0.0
    ) {
      return errInvalid("Require finite elevationM, surfaceGravityMps2 > 0, and planetRadiusM > 0")
    }
    if (abs(elevationM) >= 0.1 * planetRadiusM) {
      return errDomain("|elevationM| must be < 10% of planetRadiusM for linear free-air expansion")
    }
    val dg = (2.0 * surfaceGravityMps2 * elevationM) / planetRadiusM
    return GeophysicsResult.Ok(
      GravityAnomalyResult(
        tier = GeophysicsModelTier.GRAVITY_ANOMALY_ANALYTICAL,
        modelName = "Free-air correction (+2 g0 h / R)",
        anomalyMps2 = dg,
        anomalyMgal = dg * MPS2_TO_MGAL,
        scopeNote = "First-order spherical free-air elevation reduction; positive for h > 0",
      ),
    )
  }

  /** Infinite horizontal Bouguer slab anomaly `Δg_B = 2π G ρ h` (sign follows [slabThicknessM]). */
  fun bouguerSlabAnomaly(densityKgM3: Double, slabThicknessM: Double): GeophysicsResult<GravityAnomalyResult> {
    if (!densityKgM3.isFinite() || densityKgM3 < 0.0 || !slabThicknessM.isFinite()) {
      return errInvalid("Require finite densityKgM3 >= 0 and finite slabThicknessM")
    }
    val dg = 2.0 * PI * G * densityKgM3 * slabThicknessM
    return GeophysicsResult.Ok(
      GravityAnomalyResult(
        tier = GeophysicsModelTier.GRAVITY_ANOMALY_ANALYTICAL,
        modelName = "Infinite Bouguer slab (2π G ρ h)",
        anomalyMps2 = dg,
        anomalyMgal = dg * MPS2_TO_MGAL,
        scopeNote = "Assumes laterally infinite uniform horizontal slab; excludes terrain curvature correction",
      ),
    )
  }

  /**
   * Vertical gravity anomaly `Δg_z(x) = G ΔM z_c / (x² + z_c²)^(3/2)` of a buried sphere of
   * excess mass `ΔM = (4/3)π a³ Δρ` at center depth [centerDepthM] and horizontal offset [horizontalOffsetM].
   */
  fun buriedSphereGravityAnomaly(
    sphereRadiusM: Double,
    densityContrastKgM3: Double,
    centerDepthM: Double,
    horizontalOffsetM: Double = 0.0,
  ): GeophysicsResult<GravityAnomalyResult> {
    if (!sphereRadiusM.isFinite() || sphereRadiusM <= 0.0 || !densityContrastKgM3.isFinite() ||
      !centerDepthM.isFinite() || centerDepthM <= sphereRadiusM || !horizontalOffsetM.isFinite()
    ) {
      return errInvalid("Require sphereRadiusM > 0, centerDepthM > sphereRadiusM (fully buried), and finite inputs")
    }
    val deltaM = (4.0 / 3.0) * PI * sphereRadiusM.pow(3) * densityContrastKgM3
    val denom = (horizontalOffsetM * horizontalOffsetM + centerDepthM * centerDepthM).pow(1.5)
    val dg = (G * deltaM * centerDepthM) / denom
    return GeophysicsResult.Ok(
      GravityAnomalyResult(
        tier = GeophysicsModelTier.GRAVITY_ANOMALY_ANALYTICAL,
        modelName = "Buried spherical mass anomaly",
        anomalyMps2 = dg,
        anomalyMgal = dg * MPS2_TO_MGAL,
        scopeNote = "Exact Newton exterior field of a uniform buried sphere (Gauss law equivalence)",
      ),
    )
  }

  // ---- Geomagnetic centered axial dipole (A31–A33) ----

  /**
   * Evaluates centered axial magnetic dipole components `(B_r, B_θ, |B|)`, magnetic inclination
   * `atan2(2 cos θ, sin θ)`, McIlwain `L`-shell, and delegates vector potential `A` (at `φ = 0`)
   * to EF-11 [MagnetostaticsAndInductionEngine.dipoleVectorPotential].
   */
  fun geomagneticDipoleField(
    radiusM: Double,
    colatitudeRad: Double,
    dipoleMomentAM2: Double = EARTH_DIPOLE_MOMENT_AM2,
    referenceRadiusM: Double = PlanetaryBody.EARTH.meanRadiusM,
  ): GeophysicsResult<DipoleFieldResult> {
    if (!radiusM.isFinite() || radiusM <= 0.0 || !colatitudeRad.isFinite() ||
      colatitudeRad < 0.0 || colatitudeRad > PI || !dipoleMomentAM2.isFinite() || dipoleMomentAM2 <= 0.0 ||
      !referenceRadiusM.isFinite() || referenceRadiusM <= 0.0
    ) {
      return errInvalid("Require r > 0, colatitude in [0, π], dipoleMomentAM2 > 0, and referenceRadiusM > 0")
    }
    val pref = (MU0 * dipoleMomentAM2) / (4.0 * PI * radiusM.pow(3))
    val c = cos(colatitudeRad)
    val s = sin(colatitudeRad)
    val bR = 2.0 * pref * c
    val bTh = pref * s
    val bMag = pref * sqrt(1.0 + 3.0 * c * c)
    val inc = atan2(2.0 * c, s)
    val lShell = if (abs(s) > 1e-12) (radiusM / referenceRadiusM) / (s * s) else null
    val obs = Vec3(radiusM * s, 0.0, radiusM * c)
    val vecA = when (val aRes = MagnetostaticsAndInductionEngine.dipoleVectorPotential(Vec3(0.0, 0.0, dipoleMomentAM2), obs)) {
      is EmResult.Ok -> aRes.value
      is EmResult.Err -> null
    }
    return GeophysicsResult.Ok(
      DipoleFieldResult(
        tier = GeophysicsModelTier.DIPOLE_MAGNETOSTATIC,
        radiusM = radiusM,
        colatitudeRad = colatitudeRad,
        bRadialT = bR,
        bThetaT = bTh,
        bMagnitudeT = bMag,
        inclinationRad = inc,
        mcIlwainLShell = lShell,
        vectorPotentialAtAzimuthZeroTm = vecA,
        scopeNote = "Centered axial +z dipole field; excludes tilt, nondipole IGRF terms, and external magnetospheric currents",
      ),
    )
  }

  // ---- Comparative planetology & basic atmospheric retention (A37–A39) ----

  /** Computes bulk planetary properties reusing EF-7 [OrbitalMechanicsEngine.escapeVelocityFromMass]. */
  fun comparePlanetaryBody(
    body: PlanetaryBody,
    speciesMolarMassKgPerMol: Double = body.referenceMeanMolarMassKgPerMol,
    exobaseTemperatureK: Double = body.referenceSurfaceTempK,
  ): GeophysicsResult<PlanetaryComparisonResult> {
    if (!body.massKg.isFinite() || body.massKg <= 0.0 || !body.meanRadiusM.isFinite() || body.meanRadiusM <= 0.0 ||
      !body.referenceSurfaceTempK.isFinite() || body.referenceSurfaceTempK <= 0.0 ||
      !body.referenceMeanMolarMassKgPerMol.isFinite() || body.referenceMeanMolarMassKgPerMol <= 0.0 ||
      !speciesMolarMassKgPerMol.isFinite() || speciesMolarMassKgPerMol <= 0.0 ||
      !exobaseTemperatureK.isFinite() || exobaseTemperatureK <= 0.0
    ) {
      return errInvalid("All planetary mass, radius, molar mass, and temperature inputs must be finite and > 0")
    }
    val vEsc = when (val r = OrbitalMechanicsEngine.escapeVelocityFromMass(body.massKg, body.meanRadiusM)) {
      is OrbitResult.Ok -> r.value
      is OrbitResult.Err -> return errInvalid("Escape speed failed: ${r.failure}")
    }
    val rhoBulk = body.massKg / ((4.0 / 3.0) * PI * body.meanRadiusM.pow(3))
    val gSurf = (G * body.massKg) / (body.meanRadiusM * body.meanRadiusM)
    val scaleH = (R_GAS * body.referenceSurfaceTempK) / (body.referenceMeanMolarMassKgPerMol * gSurf)
    // Jeans parameter λ_J = (G M m) / (R k_B T_exo) = (G M μ) / (R R_gas T_exo)
    val jeans = (G * body.massKg * speciesMolarMassKgPerMol) / (body.meanRadiusM * R_GAS * exobaseTemperatureK)
    return GeophysicsResult.Ok(
      PlanetaryComparisonResult(
        tier = GeophysicsModelTier.PLANETARY_BULK_COMPARATIVE,
        bodyName = body.name,
        bulkDensityKgM3 = rhoBulk,
        surfaceGravityMps2 = gSurf,
        escapeSpeedMps = vEsc,
        atmosphericScaleHeightM = scaleH,
        jeansParameterH = jeans,
        referenceMoIFactor = body.referenceMoIFactor,
        scopeNote = "Nominal bulk comparison; Jeans thermal parameter omits non-thermal escape and hydrodynamic blow-off",
      ),
    )
  }

  // ---- Magnetosphere Chapman–Ferraro standoff & EF-12 ionosphere delegation (A40–A42) ----

  /** Subsolar magnetopause standoff distance balancing solar-wind ram pressure against compressed dipole field. */
  fun magnetopauseStandoff(
    equatorialSurfaceFieldT: Double,
    planetRadiusM: Double,
    solarWindNumberDensityM3: Double,
    solarWindSpeedMps: Double,
    meanIonMassKg: Double = PROTON_MASS,
  ): GeophysicsResult<MagnetopauseResult> {
    if (!equatorialSurfaceFieldT.isFinite() || equatorialSurfaceFieldT <= 0.0 ||
      !planetRadiusM.isFinite() || planetRadiusM <= 0.0 ||
      !solarWindNumberDensityM3.isFinite() || solarWindNumberDensityM3 <= 0.0 ||
      !solarWindSpeedMps.isFinite() || solarWindSpeedMps <= 0.0 ||
      !meanIonMassKg.isFinite() || meanIonMassKg <= 0.0
    ) {
      return errInvalid("All magnetopause inputs must be finite and > 0")
    }
    val pRam = solarWindNumberDensityM3 * meanIonMassKg * solarWindSpeedMps * solarWindSpeedMps
    val rRatio = ((2.0 * equatorialSurfaceFieldT * equatorialSurfaceFieldT) / (MU0 * pRam)).pow(1.0 / 6.0)
    val rMp = rRatio * planetRadiusM
    val bAtStandoff = equatorialSurfaceFieldT / rRatio.pow(3)
    return GeophysicsResult.Ok(
      MagnetopauseResult(
        tier = GeophysicsModelTier.MAGNETOSPHERE_CHAPMAN_FERRARO,
        solarWindRamPressurePa = pRam,
        standoffDistanceM = rMp,
        standoffInPlanetaryRadii = rRatio,
        dipoleFieldAtStandoffUncompressedT = bAtStandoff,
        scopeNote = "Idealized planar-image Chapman–Ferraro balance (2 B_dipole)²/(2 μ0) = ρ v²; omits IMF reconnection/storms",
      ),
    )
  }

  /** Delegates ionospheric weakly coupled plasma scale diagnostics to EF-12 [PlasmaAndMhdEngine.computePlasmaScales]. */
  fun ionospherePlasmaDiagnostics(params: PlasmaParameters): GeophysicsResult<IonospherePlasmaResult> =
    when (val r = PlasmaAndMhdEngine.computePlasmaScales(params)) {
      is PlasmaResult.Ok -> GeophysicsResult.Ok(
        IonospherePlasmaResult(
          tier = GeophysicsModelTier.IONOSPHERE_PLASMA_DELEGATION,
          plasmaScales = r.value,
          scopeNote = "Delegated to EF-12 PlasmaAndMhdEngine; ignores neutral-collision damping in lower D/E regions",
        ),
      )
      is PlasmaResult.Err -> errInvalid("Ionospheric plasma diagnostics failed: ${r.failure}")
    }

  private fun errInvalid(msg: String): GeophysicsResult.Err = GeophysicsResult.Err(GeophysicsFailure.InvalidInput(msg))
  private fun errDomain(msg: String): GeophysicsResult.Err = GeophysicsResult.Err(GeophysicsFailure.OutOfValidityDomain(msg))
}
