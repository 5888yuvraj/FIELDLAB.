package com.example.physics.electromagnetism

import com.example.physics.foundations.PhysicalConstants
import com.example.physics.math.Quadrature
import com.example.physics.math.QuadratureResult
import com.example.physics.math.Vec3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure Kotlin/JVM magnetostatics and electromagnetic induction engine covering applicable
 * Branch EM groups `EM-A` through `EM-E` (`EM1–EM64`).
 *
 * All inputs and outputs use SI units. Reuses [PhysicalConstants], [Vec3], and
 * [Quadrature.adaptiveSimpson].
 *
 * Conventions & reuse notes:
 * - Interface normal `n̂` points from medium 1 into medium 2: `B_1n = B_2n`, `n̂ × (H_2 - H_1) = K_free`.
 * - Faraday–Lenz sign convention: `ε = -N dΦ_B/dt`.
 * - For RL/RLC transient networks, coupled-inductor circuits, and ideal transformer network
 *   simulation, compose with EF-10 `com.example.physics.circuits` (`CircuitAnalysisEngine` /
 *   `MnaCircuitSolver`) rather than duplicating circuit solvers here.
 * - For 2D time-domain charged-particle trajectory pushing (Boris/RK4), reuse existing
 *   `com.example.physics.PhysicsEngine`.
 */
object MagnetostaticsAndInductionEngine {
  private const val MIN_DIST_DEFAULT = 1e-12

  // -------------------------------------------------------------------------
  // EM-A: Magnetic flux, dipoles, magnetic materials (EM1–EM15)
  // -------------------------------------------------------------------------

  /** Magnetic flux `Φ_B = B · A` (Wb). */
  fun magneticFlux(bFieldT: Vec3, areaVectorM2: Vec3): EmResult<Double> {
    if (!bFieldT.isFinite() || !areaVectorM2.isFinite()) {
      return EmResult.Err(EmFailure.InvalidInput("bFieldT and areaVectorM2 must be finite"))
    }
    return EmResult.Ok(bFieldT.dot(areaVectorM2))
  }

  /** Magnetic dipole moment `m = N I A`, torque `τ = m × B`, and potential energy `U = -m · B`. */
  fun magneticDipoleInField(
    turns: Int,
    currentA: Double,
    areaVectorM2: Vec3,
    bFieldT: Vec3,
  ): EmResult<MagneticDipoleResult> {
    if (turns <= 0 || !currentA.isFinite() || !areaVectorM2.isFinite() || !bFieldT.isFinite()) {
      return EmResult.Err(EmFailure.InvalidInput("Require turns > 0 and finite current, area, and B field"))
    }
    val m = areaVectorM2 * (turns * currentA)
    return EmResult.Ok(
      MagneticDipoleResult(
        momentAM2 = m,
        torqueNm = m.cross(bFieldT),
        potentialEnergyJ = -m.dot(bFieldT),
      ),
    )
  }

  /** Linear isotropic magnetic material response: `M = χ_m H`, `B = μ₀ (1 + χ_m) H`, `u = ½ B · H`. */
  fun magneticMaterialResponse(
    hFieldAPerM: Vec3,
    susceptibilityChiM: Double,
  ): EmResult<MagneticMaterialResponse> {
    if (!hFieldAPerM.isFinite() || !susceptibilityChiM.isFinite() || susceptibilityChiM <= -1.0) {
      return EmResult.Err(EmFailure.InvalidInput("Require finite H and susceptibilityChiM > -1.0"))
    }
    val muR = 1.0 + susceptibilityChiM
    val mu = PhysicalConstants.VACUUM_PERMEABILITY_MU0 * muR
    val magnetization = hFieldAPerM * susceptibilityChiM
    val b = hFieldAPerM * mu
    val matClass = when {
      susceptibilityChiM < 0.0 -> MagneticMaterialClass.DIAMAGNETIC
      susceptibilityChiM > 10.0 -> MagneticMaterialClass.FERROMAGNETIC
      else -> MagneticMaterialClass.PARAMAGNETIC
    }
    val u = 0.5 * b.dot(hFieldAPerM)
    return EmResult.Ok(
      MagneticMaterialResponse(
        hFieldAPerM = hFieldAPerM,
        magnetizationAPerM = magnetization,
        bFieldT = b,
        relativePermeability = muR,
        susceptibility = susceptibilityChiM,
        materialClass = matClass,
        energyDensityJPerM3 = u,
      ),
    )
  }

  /**
   * Verifies magnetostatic boundary conditions across a planar interface (`n̂` from 1 → 2):
   * - `B_1n = B_2n`
   * - `n̂ × (H_2 - H_1) = K_free`
   */
  fun verifyBoundaryConditions(
    b1T: Vec3,
    b2T: Vec3,
    muR1: Double,
    muR2: Double,
    unitNormal1To2: Vec3,
    freeSurfaceCurrentAPerM: Vec3 = Vec3.ZERO,
    tol: Double = 1e-6,
  ): EmResult<MagneticBoundaryResult> {
    if (!muR1.isFinite() || muR1 <= 0.0 || !muR2.isFinite() || muR2 <= 0.0) {
      return EmResult.Err(EmFailure.InvalidInput("Relative permeabilities must be finite and > 0"))
    }
    val n = unitNormal1To2.normalizedOrNull()
      ?: return EmResult.Err(EmFailure.InvalidInput("unitNormal1To2 must be finite and non-zero"))
    if (!b1T.isFinite() || !b2T.isFinite() || !freeSurfaceCurrentAPerM.isFinite() || !tol.isFinite() || tol <= 0.0) {
      return EmResult.Err(EmFailure.InvalidInput("Fields, surface current, and tol must be finite"))
    }
    val mu0 = PhysicalConstants.VACUUM_PERMEABILITY_MU0
    val b1n = b1T.dot(n)
    val b2n = b2T.dot(n)
    val h1 = b1T / (mu0 * muR1)
    val h2 = b2T / (mu0 * muR2)
    val h1t = h1 - n * h1.dot(n)
    val h2t = h2 - n * h2.dot(n)
    val normalRes = abs(b2n - b1n)
    val tangJump = n.cross(h2 - h1) - freeSurfaceCurrentAPerM
    val tangRes = tangJump.magnitude()
    val bScale = max(1e-12, max(b1T.magnitude(), b2T.magnitude()))
    val hScale = max(1e-6, max(h1.magnitude(), max(h2.magnitude(), freeSurfaceCurrentAPerM.magnitude())))
    val ok = normalRes <= tol * bScale && tangRes <= tol * hScale
    return EmResult.Ok(
      MagneticBoundaryResult(
        b1NormalT = b1n,
        b2NormalT = b2n,
        h1TangentialAPerM = h1t,
        h2TangentialAPerM = h2t,
        normalBResidualT = normalRes,
        tangentialHResidualAPerM = tangRes,
        satisfied = ok,
      ),
    )
  }

  // -------------------------------------------------------------------------
  // EM-B: Lorentz force, cyclotron/helical motion, wire forces (EM16–EM28)
  // -------------------------------------------------------------------------

  /** Full 3D Lorentz force `F = q (E + v × B)`. */
  fun lorentzForce(chargeC: Double, velocityMps: Vec3, eFieldVPerM: Vec3, bFieldT: Vec3): EmResult<Vec3> {
    if (!chargeC.isFinite() || !velocityMps.isFinite() || !eFieldVPerM.isFinite() || !bFieldT.isFinite()) {
      return EmResult.Err(EmFailure.InvalidInput("Lorentz force inputs must be finite"))
    }
    return EmResult.Ok((eFieldVPerM + velocityMps.cross(bFieldT)) * chargeC)
  }

  /**
   * Cyclotron / helical motion parameters for a non-relativistic particle of charge `q` and mass `m`
   * in uniform `B` (plus optional `E×B` drift when [eFieldVPerM] is provided).
   */
  fun cyclotronMotion(
    chargeC: Double,
    massKg: Double,
    velocityMps: Vec3,
    bFieldT: Vec3,
    eFieldVPerM: Vec3? = null,
  ): EmResult<CyclotronMotionResult> {
    if (!chargeC.isFinite() || chargeC == 0.0 || !massKg.isFinite() || massKg <= 0.0 ||
      !velocityMps.isFinite() || !bFieldT.isFinite() || (eFieldVPerM != null && !eFieldVPerM.isFinite())
    ) {
      return EmResult.Err(EmFailure.InvalidInput("Require finite non-zero charge, mass > 0, and finite fields"))
    }
    val bMag = bFieldT.magnitude()
    if (bMag <= 0.0) {
      return EmResult.Err(EmFailure.Singularity("Magnetic field magnitude must be > 0 for cyclotron motion"))
    }
    val bHat = bFieldT / bMag
    val vPar = velocityMps.dot(bHat)
    val vPerpVec = velocityMps - bHat * vPar
    val vPerp = vPerpVec.magnitude()
    val omegaC = abs(chargeC) * bMag / massKg
    val freq = omegaC / (2.0 * PI)
    val period = 2.0 * PI / omegaC
    val radius = massKg * vPerp / (abs(chargeC) * bMag)
    val pitch = abs(vPar) * period
    val drift = eFieldVPerM?.let { it.cross(bFieldT) / (bMag * bMag) }
    return EmResult.Ok(
      CyclotronMotionResult(
        cyclotronFrequencyRadPerS = omegaC,
        frequencyHz = freq,
        periodS = period,
        larmorRadiusM = radius,
        vParallelMps = vPar,
        vPerpMps = vPerp,
        pitchM = pitch,
        driftVelocityMps = drift,
      ),
    )
  }

  /** Crossed-field velocity selector speed `v = E / B`. */
  fun velocitySelectorSpeed(eMagVPerM: Double, bMagT: Double): EmResult<Double> {
    if (!eMagVPerM.isFinite() || eMagVPerM < 0.0 || !bMagT.isFinite() || bMagT <= 0.0) {
      return EmResult.Err(EmFailure.InvalidInput("Require E >= 0 and B > 0"))
    }
    return EmResult.Ok(eMagVPerM / bMagT)
  }

  /** Mass spectrometer mass-to-charge ratio `m / q = r² B² / (2 V_acc)` (for acceleration from rest). */
  fun massSpectrometerMassToCharge(
    bendRadiusM: Double,
    bMagT: Double,
    acceleratingVoltageV: Double,
  ): EmResult<Double> {
    if (!bendRadiusM.isFinite() || bendRadiusM <= 0.0 || !bMagT.isFinite() || bMagT <= 0.0 ||
      !acceleratingVoltageV.isFinite() || acceleratingVoltageV <= 0.0
    ) {
      return EmResult.Err(EmFailure.InvalidInput("Require r, B, V_acc > 0"))
    }
    return EmResult.Ok(bendRadiusM * bendRadiusM * bMagT * bMagT / (2.0 * acceleratingVoltageV))
  }

  /** Force on a straight current-carrying segment in uniform `B`: `F = I (L × B)`. */
  fun wireForceInUniformB(currentA: Double, lengthVectorM: Vec3, bFieldT: Vec3): EmResult<Vec3> {
    if (!currentA.isFinite() || !lengthVectorM.isFinite() || !bFieldT.isFinite()) {
      return EmResult.Err(EmFailure.InvalidInput("Inputs must be finite"))
    }
    return EmResult.Ok(lengthVectorM.cross(bFieldT) * currentA)
  }

  /**
   * Force per unit length between two long parallel wires (positive = attractive for parallel
   * currents, negative = repulsive for antiparallel currents).
   */
  fun parallelWireForcePerLength(
    current1A: Double,
    current2A: Double,
    separationM: Double,
    relativePermeability: Double = 1.0,
  ): EmResult<Double> {
    val muErr = validateMuR(relativePermeability)
    if (muErr != null) return muErr
    if (!current1A.isFinite() || !current2A.isFinite() || !separationM.isFinite() || separationM <= 0.0) {
      return EmResult.Err(EmFailure.InvalidInput("Require finite currents and separationM > 0"))
    }
    val mu = PhysicalConstants.VACUUM_PERMEABILITY_MU0 * relativePermeability
    return EmResult.Ok(mu * current1A * current2A / (2.0 * PI * separationM))
  }

  // -------------------------------------------------------------------------
  // EM-C: Biot–Savart, Ampère's law, vector potential A (EM29–EM39)
  // -------------------------------------------------------------------------

  /**
   * Exact Biot–Savart magnetic field `B(r)` from a finite straight current segment
   * carrying `I` from `segment.startM` to `segment.endM`.
   */
  fun biotSavartSegment(
    segment: CurrentSegment3D,
    observationM: Vec3,
    relativePermeability: Double = 1.0,
    minDistanceM: Double = MIN_DIST_DEFAULT,
  ): EmResult<Vec3> {
    val muErr = validateMuR(relativePermeability)
    if (muErr != null) return muErr
    if (!segment.currentA.isFinite() || !segment.startM.isFinite() || !segment.endM.isFinite() || !observationM.isFinite()) {
      return EmResult.Err(EmFailure.InvalidInput("Segment and observation must be finite"))
    }
    val lVec = segment.endM - segment.startM
    val lLen = lVec.magnitude()
    if (lLen <= 0.0) return EmResult.Ok(Vec3.ZERO)
    val lHat = lVec / lLen
    val r1 = observationM - segment.startM
    val r2 = observationM - segment.endM
    val r1Cross = lHat.cross(r1)
    val perp = r1Cross.magnitude()
    if (!perp.isFinite() || perp < minDistanceM) {
      return EmResult.Err(EmFailure.Singularity("Observation point lies on the wire axis (perp=$perp m)"))
    }
    val cosTheta1 = lHat.dot(r1) / r1.magnitude()
    val cosTheta2 = lHat.dot(r2) / r2.magnitude()
    val mu = PhysicalConstants.VACUUM_PERMEABILITY_MU0 * relativePermeability
    val bMag = (mu * segment.currentA / (4.0 * PI * perp)) * (cosTheta1 - cosTheta2)
    val dir = r1Cross / perp
    return EmResult.Ok(dir * bMag)
  }

  /** Biot–Savart superposition over a collection of straight current segments (e.g., polygonal loop). */
  fun biotSavartPolyline(
    segments: List<CurrentSegment3D>,
    observationM: Vec3,
    relativePermeability: Double = 1.0,
    minDistanceM: Double = MIN_DIST_DEFAULT,
  ): EmResult<Vec3> {
    val muErr = validateMuR(relativePermeability)
    if (muErr != null) return muErr
    var total = Vec3.ZERO
    for (seg in segments) {
      when (val b = biotSavartSegment(seg, observationM, relativePermeability, minDistanceM)) {
        is EmResult.Ok -> total += b.value
        is EmResult.Err -> return b
      }
    }
    return EmResult.Ok(total)
  }

  /**
   * General parametric Biot–Savart integration along `r'(t), t ∈ [tMin, tMax]` via
   * [Quadrature.adaptiveSimpson].
   */
  fun biotSavartCurve(
    currentA: Double,
    tMin: Double,
    tMax: Double,
    position: (t: Double) -> Vec3,
    tangent: (t: Double) -> Vec3,
    observationM: Vec3,
    relativePermeability: Double = 1.0,
    absTol: Double = 1e-12,
    relTol: Double = 1e-9,
  ): EmResult<Vec3> {
    val muErr = validateMuR(relativePermeability)
    if (muErr != null) return muErr
    if (!currentA.isFinite() || !tMin.isFinite() || !tMax.isFinite() || !observationM.isFinite()) {
      return EmResult.Err(EmFailure.InvalidInput("Curve parameters and observation must be finite"))
    }
    val coeff = PhysicalConstants.VACUUM_PERMEABILITY_MU0 * relativePermeability * currentA / (4.0 * PI)

    fun integrateAxis(selector: (Vec3) -> Double): EmResult<Double> {
      val res = Quadrature.adaptiveSimpson(
        f = { t ->
          val rVec = observationM - position(t)
          val r = rVec.magnitude()
          if (r < MIN_DIST_DEFAULT) Double.NaN
          else selector(tangent(t).cross(rVec) * (coeff / (r * r * r)))
        },
        a = tMin,
        b = tMax,
        absTol = absTol,
        relTol = relTol,
      )
      return when (res) {
        is QuadratureResult.Succeeded -> EmResult.Ok(res.value)
        is QuadratureResult.Failed -> EmResult.Err(EmFailure.NonConvergent("Biot-Savart quadrature failed: ${res.failure}"))
      }
    }

    val bx = when (val r = integrateAxis { it.x }) {
      is EmResult.Ok -> r.value
      is EmResult.Err -> return r
    }
    val by = when (val r = integrateAxis { it.y }) {
      is EmResult.Ok -> r.value
      is EmResult.Err -> return r
    }
    val bz = when (val r = integrateAxis { it.z }) {
      is EmResult.Ok -> r.value
      is EmResult.Err -> return r
    }
    return EmResult.Ok(Vec3(bx, by, bz))
  }

  /** Magnetic field magnitude of an infinite straight wire carrying `I` at radial distance `r`. */
  fun infiniteWireB(
    currentA: Double,
    radialDistanceM: Double,
    relativePermeability: Double = 1.0,
  ): EmResult<Double> {
    val muErr = validateMuR(relativePermeability)
    if (muErr != null) return muErr
    if (!currentA.isFinite() || !radialDistanceM.isFinite() || radialDistanceM <= 0.0) {
      return EmResult.Err(EmFailure.InvalidInput("Require finite I and radialDistanceM > 0"))
    }
    val mu = PhysicalConstants.VACUUM_PERMEABILITY_MU0 * relativePermeability
    return EmResult.Ok(mu * currentA / (2.0 * PI * radialDistanceM))
  }

  /** Magnetic field inside/outside a uniform cylindrical conductor of radius `R` carrying total current `I`. */
  fun cylindricalWireB(
    currentA: Double,
    wireRadiusM: Double,
    rM: Double,
    relativePermeability: Double = 1.0,
  ): EmResult<Double> {
    val muErr = validateMuR(relativePermeability)
    if (muErr != null) return muErr
    if (!currentA.isFinite() || !wireRadiusM.isFinite() || wireRadiusM <= 0.0 || !rM.isFinite() || rM < 0.0) {
      return EmResult.Err(EmFailure.InvalidInput("Require finite I, wireRadiusM > 0, rM >= 0"))
    }
    val mu = PhysicalConstants.VACUUM_PERMEABILITY_MU0 * relativePermeability
    val b = if (rM < wireRadiusM) {
      mu * currentA * rM / (2.0 * PI * wireRadiusM * wireRadiusM)
    } else {
      mu * currentA / (2.0 * PI * rM)
    }
    return EmResult.Ok(b)
  }

  /** On-axis magnetic field `B_z` of a circular loop of radius `R`, `N` turns, and current `I`. */
  fun circularLoopOnAxisB(
    currentA: Double,
    loopRadiusM: Double,
    zM: Double,
    turns: Int = 1,
    relativePermeability: Double = 1.0,
  ): EmResult<Double> {
    val muErr = validateMuR(relativePermeability)
    if (muErr != null) return muErr
    if (turns <= 0 || !currentA.isFinite() || !loopRadiusM.isFinite() || loopRadiusM <= 0.0 || !zM.isFinite()) {
      return EmResult.Err(EmFailure.InvalidInput("Require turns > 0, finite I, z, and loopRadiusM > 0"))
    }
    val mu = PhysicalConstants.VACUUM_PERMEABILITY_MU0 * relativePermeability
    return EmResult.Ok(mu * turns * currentA * loopRadiusM * loopRadiusM / (2.0 * (loopRadiusM * loopRadiusM + zM * zM).pow(1.5)))
  }

  /**
   * Axial magnetic field of a solenoid:
   * - If [lengthM] and [radiusM] are null: ideal infinite solenoid `B = μ₀ μ_r n I`.
   * - Otherwise: exact finite-solenoid formula at axial offset [zFromCenterM].
   */
  fun solenoidOnAxisB(
    turnsPerMeter: Double,
    currentA: Double,
    relativePermeability: Double = 1.0,
    lengthM: Double? = null,
    radiusM: Double? = null,
    zFromCenterM: Double = 0.0,
  ): EmResult<Double> {
    val muErr = validateMuR(relativePermeability)
    if (muErr != null) return muErr
    if (!turnsPerMeter.isFinite() || turnsPerMeter <= 0.0 || !currentA.isFinite() || !zFromCenterM.isFinite()) {
      return EmResult.Err(EmFailure.InvalidInput("Require turnsPerMeter > 0 and finite I, zFromCenterM"))
    }
    val mu = PhysicalConstants.VACUUM_PERMEABILITY_MU0 * relativePermeability
    if (lengthM == null || radiusM == null) {
      return EmResult.Ok(mu * turnsPerMeter * currentA)
    }
    if (!lengthM.isFinite() || lengthM <= 0.0 || !radiusM.isFinite() || radiusM <= 0.0) {
      return EmResult.Err(EmFailure.InvalidInput("Finite solenoid requires lengthM > 0 and radiusM > 0"))
    }
    val z1 = zFromCenterM + 0.5 * lengthM
    val z2 = zFromCenterM - 0.5 * lengthM
    val cos1 = z1 / sqrt(z1 * z1 + radiusM * radiusM)
    val cos2 = z2 / sqrt(z2 * z2 + radiusM * radiusM)
    return EmResult.Ok(0.5 * mu * turnsPerMeter * currentA * (cos1 - cos2))
  }

  /** Magnetic field inside an ideal toroid `B = μ₀ μ_r N I / (2 π r)`. */
  fun toroidInteriorB(
    turns: Int,
    currentA: Double,
    radialDistanceM: Double,
    relativePermeability: Double = 1.0,
  ): EmResult<Double> {
    val muErr = validateMuR(relativePermeability)
    if (muErr != null) return muErr
    if (turns <= 0 || !currentA.isFinite() || !radialDistanceM.isFinite() || radialDistanceM <= 0.0) {
      return EmResult.Err(EmFailure.InvalidInput("Require turns > 0, finite I, and radialDistanceM > 0"))
    }
    val mu = PhysicalConstants.VACUUM_PERMEABILITY_MU0 * relativePermeability
    return EmResult.Ok(mu * turns * currentA / (2.0 * PI * radialDistanceM))
  }

  /** Magnetic vector potential of a point dipole: `A = (μ₀ μ_r / 4π) (m × r̂) / r²`. */
  fun dipoleVectorPotential(
    momentAM2: Vec3,
    observationM: Vec3,
    relativePermeability: Double = 1.0,
    minDistanceM: Double = MIN_DIST_DEFAULT,
  ): EmResult<Vec3> {
    val muErr = validateMuR(relativePermeability)
    if (muErr != null) return muErr
    val r = observationM.magnitude()
    if (!r.isFinite() || r < minDistanceM || !momentAM2.isFinite()) {
      return EmResult.Err(EmFailure.Singularity("Invalid dipole vector potential evaluation at r=$r m"))
    }
    val coeff = PhysicalConstants.VACUUM_PERMEABILITY_MU0 * relativePermeability / (4.0 * PI)
    return EmResult.Ok(momentAM2.cross(observationM) * (coeff / (r * r * r)))
  }

  // -------------------------------------------------------------------------
  // EM-D: Faraday/Lenz, motional EMF, inductance, energy, generator (EM40–EM52)
  // -------------------------------------------------------------------------

  /** Faraday–Lenz law `ε = -N dΦ_B/dt`. */
  fun faradayInducedEmf(turns: Int, dFluxDtWbPerS: Double): EmResult<InducedEmfResult> {
    if (turns <= 0 || !dFluxDtWbPerS.isFinite()) {
      return EmResult.Err(EmFailure.InvalidInput("Require turns > 0 and finite dFluxDtWbPerS"))
    }
    return EmResult.Ok(InducedEmfResult(turns, dFluxDtWbPerS, -turns * dFluxDtWbPerS))
  }

  /** Motional EMF along a straight conductor moving at `v` in `B`: `ε = (v × B) · L`. */
  fun motionalEmf(velocityMps: Vec3, bFieldT: Vec3, lengthVectorM: Vec3): EmResult<Double> {
    if (!velocityMps.isFinite() || !bFieldT.isFinite() || !lengthVectorM.isFinite()) {
      return EmResult.Err(EmFailure.InvalidInput("Motional EMF inputs must be finite"))
    }
    return EmResult.Ok(velocityMps.cross(bFieldT).dot(lengthVectorM))
  }

  /** Simple rotating-coil AC generator EMF `ε(t) = N B A ω sin(ω t)`. */
  fun generatorEmf(
    turns: Int,
    bMagT: Double,
    coilAreaM2: Double,
    omegaRadPerS: Double,
    timeS: Double,
  ): EmResult<Double> {
    if (turns <= 0 || !bMagT.isFinite() || !coilAreaM2.isFinite() || coilAreaM2 <= 0.0 ||
      !omegaRadPerS.isFinite() || !timeS.isFinite()
    ) {
      return EmResult.Err(EmFailure.InvalidInput("Require turns > 0, coilAreaM2 > 0, and finite inputs"))
    }
    return EmResult.Ok(turns * bMagT * coilAreaM2 * omegaRadPerS * sin(omegaRadPerS * timeS))
  }

  /**
   * Simplified eddy-current magnetic braking estimate for a thin conducting plate of conductivity
   * `σ`, thickness `t`, and active field patch area `A` moving at speed `v` perpendicular to `B`:
   * `P = σ t A B² v²`, `F_drag = σ t A B² v`.
   */
  fun eddyCurrentBrake(
    conductivitySPerM: Double,
    thicknessM: Double,
    fieldAreaM2: Double,
    bMagT: Double,
    speedMps: Double,
  ): EmResult<EddyCurrentBrakeResult> {
    if (!conductivitySPerM.isFinite() || conductivitySPerM <= 0.0 ||
      !thicknessM.isFinite() || thicknessM <= 0.0 ||
      !fieldAreaM2.isFinite() || fieldAreaM2 <= 0.0 ||
      !bMagT.isFinite() || !speedMps.isFinite()
    ) {
      return EmResult.Err(EmFailure.InvalidInput("Require positive σ, t, A and finite B, speed"))
    }
    val damping = conductivitySPerM * thicknessM * fieldAreaM2 * bMagT * bMagT
    val force = damping * speedMps
    val power = force * speedMps
    return EmResult.Ok(EddyCurrentBrakeResult(power, force, damping))
  }

  /** Ideal solenoid self-inductance `L = μ₀ μ_r N² A / l`. */
  fun solenoidInductance(
    turns: Int,
    areaM2: Double,
    lengthM: Double,
    relativePermeability: Double = 1.0,
  ): EmResult<Double> {
    val muErr = validateMuR(relativePermeability)
    if (muErr != null) return muErr
    if (turns <= 0 || !areaM2.isFinite() || areaM2 <= 0.0 || !lengthM.isFinite() || lengthM <= 0.0) {
      return EmResult.Err(EmFailure.InvalidInput("Require turns > 0, areaM2 > 0, lengthM > 0"))
    }
    val mu = PhysicalConstants.VACUUM_PERMEABILITY_MU0 * relativePermeability
    return EmResult.Ok(mu * turns.toDouble() * turns.toDouble() * areaM2 / lengthM)
  }

  /** Coaxial cable self-inductance `L = (μ₀ μ_r l / 2π) ln(b / a)` (external flux). */
  fun coaxialInductance(
    innerRadiusM: Double,
    outerRadiusM: Double,
    lengthM: Double,
    relativePermeability: Double = 1.0,
  ): EmResult<Double> {
    val muErr = validateMuR(relativePermeability)
    if (muErr != null) return muErr
    if (!innerRadiusM.isFinite() || !outerRadiusM.isFinite() || !lengthM.isFinite() ||
      innerRadiusM <= 0.0 || outerRadiusM <= innerRadiusM || lengthM <= 0.0
    ) {
      return EmResult.Err(EmFailure.InvalidInput("Require 0 < innerRadiusM < outerRadiusM and lengthM > 0"))
    }
    val mu = PhysicalConstants.VACUUM_PERMEABILITY_MU0 * relativePermeability
    return EmResult.Ok((mu * lengthM / (2.0 * PI)) * ln(outerRadiusM / innerRadiusM))
  }

  /** Rectangular-cross-section toroid self-inductance `L = (μ₀ μ_r N² h / 2π) ln(b / a)`. */
  fun toroidInductance(
    turns: Int,
    innerRadiusM: Double,
    outerRadiusM: Double,
    heightM: Double,
    relativePermeability: Double = 1.0,
  ): EmResult<Double> {
    val muErr = validateMuR(relativePermeability)
    if (muErr != null) return muErr
    if (turns <= 0 || !innerRadiusM.isFinite() || !outerRadiusM.isFinite() || !heightM.isFinite() ||
      innerRadiusM <= 0.0 || outerRadiusM <= innerRadiusM || heightM <= 0.0
    ) {
      return EmResult.Err(EmFailure.InvalidInput("Require turns > 0, 0 < a < b, and heightM > 0"))
    }
    val mu = PhysicalConstants.VACUUM_PERMEABILITY_MU0 * relativePermeability
    return EmResult.Ok((mu * turns.toDouble() * turns.toDouble() * heightM / (2.0 * PI)) * ln(outerRadiusM / innerRadiusM))
  }

  /** Mutual inductance `M = k √(L₁ L₂)` and optional coupled stored energy (dot-convention aiding `+`). */
  fun mutualInductance(
    l1H: Double,
    l2H: Double,
    couplingK: Double,
    i1A: Double? = null,
    i2A: Double? = null,
  ): EmResult<MutualInductanceResult> {
    if (!l1H.isFinite() || l1H <= 0.0 || !l2H.isFinite() || l2H <= 0.0 || !couplingK.isFinite() || couplingK !in 0.0..1.0) {
      return EmResult.Err(EmFailure.InvalidInput("Require L1, L2 > 0 and couplingK in [0, 1]"))
    }
    val m = couplingK * sqrt(l1H * l2H)
    val energy = if (i1A != null && i2A != null && i1A.isFinite() && i2A.isFinite()) {
      0.5 * l1H * i1A * i1A + 0.5 * l2H * i2A * i2A + m * i1A * i2A
    } else {
      null
    }
    return EmResult.Ok(MutualInductanceResult(m, couplingK, energy))
  }

  /** Magnetic energy density `u_m = B² / (2 μ₀ μ_r)`. */
  fun magneticEnergyDensityJPerM3(bMagT: Double, relativePermeability: Double = 1.0): EmResult<Double> {
    val muErr = validateMuR(relativePermeability)
    if (muErr != null) return muErr
    if (!bMagT.isFinite()) return EmResult.Err(EmFailure.InvalidInput("bMagT must be finite"))
    val mu = PhysicalConstants.VACUUM_PERMEABILITY_MU0 * relativePermeability
    return EmResult.Ok(bMagT * bMagT / (2.0 * mu))
  }

  // -------------------------------------------------------------------------
  // EM-E: Electromagnet / actuator force (EM53–EM64, analytical subset)
  // -------------------------------------------------------------------------

  /** Ideal air-gap electromagnet attractive force `F = B² A / (2 μ₀)` and gap energy. */
  fun electromagnetAirGapForce(
    bGapT: Double,
    poleAreaM2: Double,
    gapLengthM: Double,
  ): EmResult<MagneticActuatorResult> {
    if (!bGapT.isFinite() || !poleAreaM2.isFinite() || poleAreaM2 <= 0.0 || !gapLengthM.isFinite() || gapLengthM <= 0.0) {
      return EmResult.Err(EmFailure.InvalidInput("Require finite B, poleAreaM2 > 0, gapLengthM > 0"))
    }
    val pressure = bGapT * bGapT / (2.0 * PhysicalConstants.VACUUM_PERMEABILITY_MU0)
    val force = pressure * poleAreaM2
    val energy = pressure * poleAreaM2 * gapLengthM
    return EmResult.Ok(MagneticActuatorResult(bGapT, pressure, force, energy))
  }

  private fun validateMuR(relativePermeability: Double): EmResult.Err? =
    if (!relativePermeability.isFinite() || relativePermeability <= 0.0) {
      EmResult.Err(EmFailure.InvalidInput("relativePermeability must be finite and > 0, got $relativePermeability"))
    } else {
      null
    }
}
