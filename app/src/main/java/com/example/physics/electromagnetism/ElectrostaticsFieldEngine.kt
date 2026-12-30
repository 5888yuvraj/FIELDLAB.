package com.example.physics.electromagnetism

import com.example.physics.foundations.BoundarySpec2D
import com.example.physics.foundations.Grid2D
import com.example.physics.foundations.IterativeSolverConfig
import com.example.physics.foundations.NeumannGaugeMode
import com.example.physics.foundations.PhysicalConstants
import com.example.physics.foundations.Poisson2DSolver
import com.example.physics.foundations.SparseResult
import com.example.physics.foundations.SpecialFunctions
import com.example.physics.math.Quadrature
import com.example.physics.math.QuadratureResult
import com.example.physics.math.Vec3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToLong
import kotlin.math.sqrt

/**
 * Pure Kotlin/JVM electrostatics engine covering applicable Branch E curriculum (`E1–E77`).
 *
 * All inputs and outputs use SI units unless explicitly suffixed otherwise.
 * Reuses [PhysicalConstants], [SpecialFunctions.legendreP], [Quadrature.adaptiveSimpson], and
 * EF-5 [Poisson2DSolver] (no duplicate PDE solver implementation).
 *
 * Sign conventions:
 * - Electrostatic potential gradient: `E = -∇V`.
 * - Interface normal `n̂` points from medium 1 into medium 2 (`D_2n - D_1n = σ_free`).
 * - Poisson sign convention passed to EF-5 [Poisson2DSolver]: `-∇² V = ρ / (ε₀ ε_r)`.
 *
 * Scope notes:
 * - 2D electrostatic BVPs (`E75–E76`) are solved via finite-volume FD discretization in EF-5
 *   [Poisson2DSolver]; finite-element meshing (`E77`) is deferred outside this engine's scope.
 * - Uniqueness theorem (`E69`) and energy minimization (`E74`) are conceptual/variational
 *   properties validated numerically via BVP solutions rather than standalone symbolic proofs.
 */
object ElectrostaticsFieldEngine {
  private const val MIN_RADIUS_DEFAULT = 1e-12

  // -------------------------------------------------------------------------
  // E-A: Charge, conservation, quantization, Coulomb's law (E1–E12)
  // -------------------------------------------------------------------------

  /** Checks electric charge quantization `q = n e` against [PhysicalConstants.ELEMENTARY_CHARGE_E]. */
  fun checkChargeQuantization(
    chargeC: Double,
    toleranceFractionOfE: Double = 1e-4,
  ): EmResult<ChargeQuantizationResult> {
    if (!chargeC.isFinite()) return EmResult.Err(EmFailure.InvalidInput("chargeC must be finite"))
    if (!toleranceFractionOfE.isFinite() || toleranceFractionOfE <= 0.0 || toleranceFractionOfE >= 0.5) {
      return EmResult.Err(EmFailure.InvalidInput("toleranceFractionOfE must be in (0, 0.5)"))
    }
    val e = PhysicalConstants.ELEMENTARY_CHARGE_E
    val exact = chargeC / e
    val nearest = exact.roundToLong()
    val residual = chargeC - nearest * e
    val isQuantized = abs(residual) <= toleranceFractionOfE * e
    return EmResult.Ok(
      ChargeQuantizationResult(
        chargeC = chargeC,
        elementaryCountExact = exact,
        nearestIntegerCount = nearest,
        residualC = residual,
        isQuantized = isQuantized,
      ),
    )
  }

  /** Total net charge `Q = Σ q_i` (charge conservation helper). */
  fun netCharge(charges: List<PointCharge3D>): EmResult<Double> {
    var sum = 0.0
    for (c in charges) {
      if (!c.chargeC.isFinite() || !c.positionM.isFinite()) {
        return EmResult.Err(EmFailure.InvalidInput("All charges and positions must be finite"))
      }
      sum += c.chargeC
    }
    return EmResult.Ok(sum)
  }

  /** Coulomb force exerted ON [target] BY [source] in a homogeneous isotropic medium `ε_r`. */
  fun coulombForce(
    source: PointCharge3D,
    target: PointCharge3D,
    relativePermittivity: Double = 1.0,
    minDistanceM: Double = MIN_RADIUS_DEFAULT,
  ): EmResult<Vec3> {
    val erErr = validateEpsR(relativePermittivity)
    if (erErr != null) return erErr
    if (!source.chargeC.isFinite() || !target.chargeC.isFinite() ||
      !source.positionM.isFinite() || !target.positionM.isFinite()
    ) {
      return EmResult.Err(EmFailure.InvalidInput("Charge values and positions must be finite"))
    }
    val rVec = target.positionM - source.positionM
    val r = rVec.magnitude()
    if (!r.isFinite() || r < minDistanceM) {
      return EmResult.Err(EmFailure.Singularity("Coincident charges: r=$r < $minDistanceM m"))
    }
    val k = PhysicalConstants.COULOMB_CONSTANT_KE / relativePermittivity
    val scale = k * source.chargeC * target.chargeC / (r * r * r)
    return EmResult.Ok(rVec * scale)
  }

  /** Superposition of Coulomb forces ON [target] from all [sources]. */
  fun netCoulombForce(
    sources: List<PointCharge3D>,
    target: PointCharge3D,
    relativePermittivity: Double = 1.0,
    minDistanceM: Double = MIN_RADIUS_DEFAULT,
  ): EmResult<Vec3> {
    val erErr = validateEpsR(relativePermittivity)
    if (erErr != null) return erErr
    var total = Vec3.ZERO
    for (src in sources) {
      when (val f = coulombForce(src, target, relativePermittivity, minDistanceM)) {
        is EmResult.Ok -> total += f.value
        is EmResult.Err -> return f
      }
    }
    return EmResult.Ok(total)
  }

  // -------------------------------------------------------------------------
  // E-B: Electric field, dipoles, continuous distributions, Gauss's law (E13–E33)
  // -------------------------------------------------------------------------

  /** Electric field `E(r)` produced by a discrete collection of point charges. */
  fun electricFieldAt(
    charges: List<PointCharge3D>,
    observationM: Vec3,
    relativePermittivity: Double = 1.0,
    minDistanceM: Double = MIN_RADIUS_DEFAULT,
  ): EmResult<Vec3> {
    val erErr = validateEpsR(relativePermittivity)
    if (erErr != null) return erErr
    if (!observationM.isFinite()) {
      return EmResult.Err(EmFailure.InvalidInput("observationM must be finite"))
    }
    val k = PhysicalConstants.COULOMB_CONSTANT_KE / relativePermittivity
    var e = Vec3.ZERO
    for (c in charges) {
      if (!c.chargeC.isFinite() || !c.positionM.isFinite()) {
        return EmResult.Err(EmFailure.InvalidInput("Charge values and positions must be finite"))
      }
      val rVec = observationM - c.positionM
      val r = rVec.magnitude()
      if (!r.isFinite() || r < minDistanceM) {
        return EmResult.Err(EmFailure.Singularity("Field point coincides with charge: r=$r m"))
      }
      e += rVec * (k * c.chargeC / (r * r * r))
    }
    return EmResult.Ok(e)
  }

  /**
   * Electric field of a point dipole `p` at position `dipole.positionM`:
   * `E = (k / r³) [3 (p · r̂) r̂ - p]`.
   */
  fun dipoleElectricField(
    dipole: ElectricDipole3D,
    observationM: Vec3,
    relativePermittivity: Double = 1.0,
    minDistanceM: Double = MIN_RADIUS_DEFAULT,
  ): EmResult<Vec3> {
    val erErr = validateEpsR(relativePermittivity)
    if (erErr != null) return erErr
    if (!dipole.momentCm.isFinite() || !dipole.positionM.isFinite() || !observationM.isFinite()) {
      return EmResult.Err(EmFailure.InvalidInput("Dipole and observation vectors must be finite"))
    }
    val rVec = observationM - dipole.positionM
    val r = rVec.magnitude()
    if (!r.isFinite() || r < minDistanceM) {
      return EmResult.Err(EmFailure.Singularity("Observation coincides with dipole: r=$r m"))
    }
    val rHat = rVec / r
    val pDotR = dipole.momentCm.dot(rHat)
    val k = PhysicalConstants.COULOMB_CONSTANT_KE / relativePermittivity
    return EmResult.Ok((rHat * (3.0 * pDotR) - dipole.momentCm) * (k / (r * r * r)))
  }

  /** Dipole torque `τ = p × E`, potential energy `U = -p · E`, and optional force `F = (p·∇)E`. */
  fun dipoleInteraction(
    dipole: ElectricDipole3D,
    electricFieldVPerM: Vec3,
    fieldGradientActionOnP: Vec3? = null,
  ): EmResult<DipoleInteractionResult> {
    if (!dipole.momentCm.isFinite() || !electricFieldVPerM.isFinite() ||
      (fieldGradientActionOnP != null && !fieldGradientActionOnP.isFinite())
    ) {
      return EmResult.Err(EmFailure.InvalidInput("Dipole interaction inputs must be finite"))
    }
    val torque = dipole.momentCm.cross(electricFieldVPerM)
    val energy = -dipole.momentCm.dot(electricFieldVPerM)
    return EmResult.Ok(DipoleInteractionResult(torque, energy, fieldGradientActionOnP))
  }

  /** Electric flux `Φ_E = Q_enc / (ε₀ ε_r)` from Gauss's law. */
  fun gaussFlux(enclosedChargeC: Double, relativePermittivity: Double = 1.0): EmResult<Double> {
    val erErr = validateEpsR(relativePermittivity)
    if (erErr != null) return erErr
    if (!enclosedChargeC.isFinite()) {
      return EmResult.Err(EmFailure.InvalidInput("enclosedChargeC must be finite"))
    }
    return EmResult.Ok(enclosedChargeC / (PhysicalConstants.VACUUM_PERMITTIVITY_EPS0 * relativePermittivity))
  }

  /** Radial electric field magnitude of a uniformly charged sphere (solid or hollow shell). */
  fun uniformSphereFieldMagnitude(
    totalChargeC: Double,
    sphereRadiusM: Double,
    rM: Double,
    isHollowShell: Boolean,
    relativePermittivity: Double = 1.0,
  ): EmResult<Double> {
    val erErr = validateEpsR(relativePermittivity)
    if (erErr != null) return erErr
    if (!totalChargeC.isFinite() || !sphereRadiusM.isFinite() || sphereRadiusM <= 0.0 || !rM.isFinite() || rM < 0.0) {
      return EmResult.Err(EmFailure.InvalidInput("Require finite charge, sphereRadiusM > 0, rM >= 0"))
    }
    val k = PhysicalConstants.COULOMB_CONSTANT_KE / relativePermittivity
    val eMag = when {
      rM >= sphereRadiusM -> k * totalChargeC / (rM * rM)
      isHollowShell -> 0.0
      else -> k * totalChargeC * rM / (sphereRadiusM * sphereRadiusM * sphereRadiusM)
    }
    return EmResult.Ok(eMag)
  }

  /** Electric field magnitude of an infinite uniformly charged line (`λ`, C/m) at radial distance `r`. */
  fun infiniteLineFieldMagnitude(
    linearChargeDensityCPerM: Double,
    radialDistanceM: Double,
    relativePermittivity: Double = 1.0,
  ): EmResult<Double> {
    val erErr = validateEpsR(relativePermittivity)
    if (erErr != null) return erErr
    if (!linearChargeDensityCPerM.isFinite() || !radialDistanceM.isFinite() || radialDistanceM <= 0.0) {
      return EmResult.Err(EmFailure.InvalidInput("Require finite λ and radialDistanceM > 0"))
    }
    val eps = PhysicalConstants.VACUUM_PERMITTIVITY_EPS0 * relativePermittivity
    return EmResult.Ok(linearChargeDensityCPerM / (2.0 * PI * eps * radialDistanceM))
  }

  /** Electric field of an infinite uniformly charged plane sheet (`σ`, C/m²). */
  fun infiniteSheetFieldMagnitude(
    surfaceChargeDensityCPerM2: Double,
    relativePermittivity: Double = 1.0,
  ): EmResult<Double> {
    val erErr = validateEpsR(relativePermittivity)
    if (erErr != null) return erErr
    if (!surfaceChargeDensityCPerM2.isFinite()) {
      return EmResult.Err(EmFailure.InvalidInput("surfaceChargeDensityCPerM2 must be finite"))
    }
    val eps = PhysicalConstants.VACUUM_PERMITTIVITY_EPS0 * relativePermittivity
    return EmResult.Ok(surfaceChargeDensityCPerM2 / (2.0 * eps))
  }

  /** On-axis electric field `E_z` of a uniformly charged ring of radius `R` and total charge `Q`. */
  fun chargedRingOnAxisField(
    totalChargeC: Double,
    ringRadiusM: Double,
    zM: Double,
    relativePermittivity: Double = 1.0,
  ): EmResult<Double> {
    val erErr = validateEpsR(relativePermittivity)
    if (erErr != null) return erErr
    if (!totalChargeC.isFinite() || !ringRadiusM.isFinite() || ringRadiusM <= 0.0 || !zM.isFinite()) {
      return EmResult.Err(EmFailure.InvalidInput("Require finite Q, z, and ringRadiusM > 0"))
    }
    val k = PhysicalConstants.COULOMB_CONSTANT_KE / relativePermittivity
    val denom = (ringRadiusM * ringRadiusM + zM * zM).pow(1.5)
    return EmResult.Ok(k * totalChargeC * zM / denom)
  }

  /** On-axis electric field `E_z` of a uniformly charged disc of radius `R` and surface density `σ`. */
  fun chargedDiscOnAxisField(
    surfaceChargeDensityCPerM2: Double,
    discRadiusM: Double,
    zM: Double,
    relativePermittivity: Double = 1.0,
  ): EmResult<Double> {
    val erErr = validateEpsR(relativePermittivity)
    if (erErr != null) return erErr
    if (!surfaceChargeDensityCPerM2.isFinite() || !discRadiusM.isFinite() || discRadiusM <= 0.0 || !zM.isFinite()) {
      return EmResult.Err(EmFailure.InvalidInput("Require finite σ, z, and discRadiusM > 0"))
    }
    if (zM == 0.0) return EmResult.Ok(0.0)
    val eps = PhysicalConstants.VACUUM_PERMITTIVITY_EPS0 * relativePermittivity
    val sign = if (zM > 0.0) 1.0 else -1.0
    val ez = (surfaceChargeDensityCPerM2 / (2.0 * eps)) * sign * (1.0 - abs(zM) / sqrt(discRadiusM * discRadiusM + zM * zM))
    return EmResult.Ok(ez)
  }

  /**
   * General 1D line-charge electric field via [Quadrature.adaptiveSimpson] for a straight segment
   * lying along the x-axis from `xStartM` to `xEndM` with arbitrary linear density `λ(x)`.
   */
  fun lineChargeField1D(
    xStartM: Double,
    xEndM: Double,
    observationM: Vec3,
    lambdaCPerM: (x: Double) -> Double,
    relativePermittivity: Double = 1.0,
    absTol: Double = 1e-10,
    relTol: Double = 1e-10,
  ): EmResult<Vec3> {
    val erErr = validateEpsR(relativePermittivity)
    if (erErr != null) return erErr
    if (!xStartM.isFinite() || !xEndM.isFinite() || !observationM.isFinite()) {
      return EmResult.Err(EmFailure.InvalidInput("Segment bounds and observation must be finite"))
    }
    val k = PhysicalConstants.COULOMB_CONSTANT_KE / relativePermittivity
    val minX = minOf(xStartM, xEndM)
    val maxX = maxOf(xStartM, xEndM)
    if (abs(observationM.y) < MIN_RADIUS_DEFAULT && abs(observationM.z) < MIN_RADIUS_DEFAULT &&
      observationM.x in minX..maxX
    ) {
      return EmResult.Err(EmFailure.Singularity("Observation point lies on the charged segment"))
    }

    fun integrateComp(comp: (dx: Double, dy: Double, dz: Double, r3: Double) -> Double): EmResult<Double> {
      val res = Quadrature.adaptiveSimpson(
        f = { x ->
          val dx = observationM.x - x
          val dy = observationM.y
          val dz = observationM.z
          val r2 = dx * dx + dy * dy + dz * dz
          val r3 = r2 * sqrt(r2)
          k * lambdaCPerM(x) * comp(dx, dy, dz, r3)
        },
        a = xStartM,
        b = xEndM,
        absTol = absTol,
        relTol = relTol,
      )
      return when (res) {
        is QuadratureResult.Succeeded -> EmResult.Ok(res.value)
        is QuadratureResult.Failed -> EmResult.Err(EmFailure.NonConvergent("Quadrature failed: ${res.failure}"))
      }
    }

    val ex = when (val r = integrateComp { dx, _, _, r3 -> dx / r3 }) {
      is EmResult.Ok -> r.value
      is EmResult.Err -> return r
    }
    val ey = when (val r = integrateComp { _, dy, _, r3 -> dy / r3 }) {
      is EmResult.Ok -> r.value
      is EmResult.Err -> return r
    }
    val ez = when (val r = integrateComp { _, _, dz, r3 -> dz / r3 }) {
      is EmResult.Ok -> r.value
      is EmResult.Err -> return r
    }
    return EmResult.Ok(Vec3(ex, ey, ez))
  }

  // -------------------------------------------------------------------------
  // E-C: Electric potential, potential energy, gradient E = -∇V (E34–E45)
  // -------------------------------------------------------------------------

  /** Electrostatic potential `V(r)` (zero at infinity) from a set of point charges. */
  fun electricPotentialAt(
    charges: List<PointCharge3D>,
    observationM: Vec3,
    relativePermittivity: Double = 1.0,
    minDistanceM: Double = MIN_RADIUS_DEFAULT,
  ): EmResult<Double> {
    val erErr = validateEpsR(relativePermittivity)
    if (erErr != null) return erErr
    if (!observationM.isFinite()) {
      return EmResult.Err(EmFailure.InvalidInput("observationM must be finite"))
    }
    val k = PhysicalConstants.COULOMB_CONSTANT_KE / relativePermittivity
    var v = 0.0
    for (c in charges) {
      if (!c.chargeC.isFinite() || !c.positionM.isFinite()) {
        return EmResult.Err(EmFailure.InvalidInput("Charge values and positions must be finite"))
      }
      val r = (observationM - c.positionM).magnitude()
      if (!r.isFinite() || r < minDistanceM) {
        return EmResult.Err(EmFailure.Singularity("Potential point coincides with charge: r=$r m"))
      }
      v += k * c.chargeC / r
    }
    return EmResult.Ok(v)
  }

  /** Electrostatic potential of a point dipole `V = k (p · r̂) / r²`. */
  fun dipolePotential(
    dipole: ElectricDipole3D,
    observationM: Vec3,
    relativePermittivity: Double = 1.0,
    minDistanceM: Double = MIN_RADIUS_DEFAULT,
  ): EmResult<Double> {
    val erErr = validateEpsR(relativePermittivity)
    if (erErr != null) return erErr
    val rVec = observationM - dipole.positionM
    val r = rVec.magnitude()
    if (!r.isFinite() || r < minDistanceM) {
      return EmResult.Err(EmFailure.Singularity("Observation coincides with dipole"))
    }
    val k = PhysicalConstants.COULOMB_CONSTANT_KE / relativePermittivity
    return EmResult.Ok(k * dipole.momentCm.dot(rVec) / (r * r * r))
  }

  /** Total electrostatic assembly potential energy `U = Σ_{i<j} k q_i q_j / r_ij`. */
  fun systemPotentialEnergy(
    charges: List<PointCharge3D>,
    relativePermittivity: Double = 1.0,
    minDistanceM: Double = MIN_RADIUS_DEFAULT,
  ): EmResult<Double> {
    val erErr = validateEpsR(relativePermittivity)
    if (erErr != null) return erErr
    val k = PhysicalConstants.COULOMB_CONSTANT_KE / relativePermittivity
    var energy = 0.0
    for (i in charges.indices) {
      for (j in i + 1 until charges.size) {
        val r = (charges[j].positionM - charges[i].positionM).magnitude()
        if (!r.isFinite() || r < minDistanceM) {
          return EmResult.Err(EmFailure.Singularity("Coincident charges ($i, $j): r=$r m"))
        }
        energy += k * charges[i].chargeC * charges[j].chargeC / r
      }
    }
    return EmResult.Ok(energy)
  }

  /** Recovers `E = -∇V` at [pointM] via second-order central finite differences. */
  fun fieldFromPotentialGradient(
    pointM: Vec3,
    stepM: Double = 1e-5,
    potentialFn: (Vec3) -> Double,
  ): EmResult<Vec3> {
    if (!pointM.isFinite() || !stepM.isFinite() || stepM <= 0.0) {
      return EmResult.Err(EmFailure.InvalidInput("Require finite pointM and stepM > 0"))
    }
    val h = stepM
    val vxP = potentialFn(Vec3(pointM.x + h, pointM.y, pointM.z))
    val vxM = potentialFn(Vec3(pointM.x - h, pointM.y, pointM.z))
    val vyP = potentialFn(Vec3(pointM.x, pointM.y + h, pointM.z))
    val vyM = potentialFn(Vec3(pointM.x, pointM.y - h, pointM.z))
    val vzP = potentialFn(Vec3(pointM.x, pointM.y, pointM.z + h))
    val vzM = potentialFn(Vec3(pointM.x, pointM.y, pointM.z - h))
    val e = Vec3(-(vxP - vxM) / (2.0 * h), -(vyP - vyM) / (2.0 * h), -(vzP - vzM) / (2.0 * h))
    if (!e.isFinite()) return EmResult.Err(EmFailure.Singularity("Non-finite potential gradient at $pointM"))
    return EmResult.Ok(e)
  }

  /** Work done by an electrostatic field moving charge `q` from `V_a` to `V_b`: `W = q (V_a - V_b)`. */
  fun electrostaticWork(chargeC: Double, vInitialV: Double, vFinalV: Double): EmResult<Double> {
    if (!chargeC.isFinite() || !vInitialV.isFinite() || !vFinalV.isFinite()) {
      return EmResult.Err(EmFailure.InvalidInput("Inputs must be finite"))
    }
    return EmResult.Ok(chargeC * (vInitialV - vFinalV))
  }

  // -------------------------------------------------------------------------
  // E-D: Dielectrics, capacitance, energy density & breakdown (E46–E64)
  // -------------------------------------------------------------------------

  /** Linear isotropic dielectric response `P = ε₀ χ_e E`, `D = ε₀ ε_r E`, `u = ½ E·D`. */
  fun dielectricResponse(
    electricFieldVPerM: Vec3,
    relativePermittivity: Double,
    breakdownStrengthVPerM: Double? = null,
  ): EmResult<DielectricResponseResult> {
    val erErr = validateEpsR(relativePermittivity)
    if (erErr != null) return erErr
    if (!electricFieldVPerM.isFinite()) {
      return EmResult.Err(EmFailure.InvalidInput("electricFieldVPerM must be finite"))
    }
    if (breakdownStrengthVPerM != null && (!breakdownStrengthVPerM.isFinite() || breakdownStrengthVPerM <= 0.0)) {
      return EmResult.Err(EmFailure.InvalidInput("breakdownStrengthVPerM must be finite and > 0"))
    }
    val eps0 = PhysicalConstants.VACUUM_PERMITTIVITY_EPS0
    val chi = relativePermittivity - 1.0
    val eps = eps0 * relativePermittivity
    val polarization = electricFieldVPerM * (eps0 * chi)
    val displacement = electricFieldVPerM * eps
    val u = 0.5 * eps * electricFieldVPerM.magnitudeSquared()
    val breakdown = breakdownStrengthVPerM?.let { electricFieldVPerM.magnitude() > it }
    return EmResult.Ok(
      DielectricResponseResult(
        electricFieldVPerM = electricFieldVPerM,
        relativePermittivity = relativePermittivity,
        susceptibility = chi,
        permittivityFPerM = eps,
        polarizationCPerM2 = polarization,
        displacementCPerM2 = displacement,
        energyDensityJPerM3 = u,
        breakdownExceeded = breakdown,
      ),
    )
  }

  /** Parallel-plate capacitor `C = ε₀ ε_r A / d` with optional voltage/breakdown diagnostics. */
  fun parallelPlateCapacitor(
    plateAreaM2: Double,
    separationM: Double,
    relativePermittivity: Double = 1.0,
    voltageV: Double? = null,
    breakdownStrengthVPerM: Double? = null,
  ): EmResult<CapacitorResult> {
    val erErr = validateEpsR(relativePermittivity)
    if (erErr != null) return erErr
    if (!plateAreaM2.isFinite() || plateAreaM2 <= 0.0 || !separationM.isFinite() || separationM <= 0.0) {
      return EmResult.Err(EmFailure.InvalidInput("Require plateAreaM2 > 0 and separationM > 0"))
    }
    if (voltageV != null && !voltageV.isFinite()) {
      return EmResult.Err(EmFailure.InvalidInput("voltageV must be finite"))
    }
    if (breakdownStrengthVPerM != null && (!breakdownStrengthVPerM.isFinite() || breakdownStrengthVPerM <= 0.0)) {
      return EmResult.Err(EmFailure.InvalidInput("breakdownStrengthVPerM must be finite and > 0"))
    }
    val eps = PhysicalConstants.VACUUM_PERMITTIVITY_EPS0 * relativePermittivity
    val c = eps * plateAreaM2 / separationM
    val q = voltageV?.let { c * it }
    val u = voltageV?.let { 0.5 * c * it * it }
    val eMag = voltageV?.let { abs(it) / separationM }
    val uDensity = eMag?.let { 0.5 * eps * it * it }
    val breakdown = if (eMag != null && breakdownStrengthVPerM != null) eMag > breakdownStrengthVPerM else null
    return EmResult.Ok(
      CapacitorResult(
        capacitanceF = c,
        chargeC = q,
        voltageV = voltageV,
        energyJ = u,
        electricFieldVPerM = eMag,
        energyDensityJPerM3 = uDensity,
        electrostaticPressurePa = uDensity,
        breakdownExceeded = breakdown,
      ),
    )
  }

  /**
   * Series multilayer parallel-plate capacitor where each layer is `(thicknessM, relativePermittivity)`.
   */
  fun multilayerParallelPlateCapacitor(
    plateAreaM2: Double,
    layers: List<Pair<Double, Double>>,
  ): EmResult<Double> {
    if (!plateAreaM2.isFinite() || plateAreaM2 <= 0.0 || layers.isEmpty()) {
      return EmResult.Err(EmFailure.InvalidInput("Require plateAreaM2 > 0 and non-empty layers"))
    }
    var invSum = 0.0
    for ((d, er) in layers) {
      if (!d.isFinite() || d <= 0.0 || !er.isFinite() || er < 1.0) {
        return EmResult.Err(EmFailure.InvalidInput("Each layer requires thickness > 0 and epsR >= 1"))
      }
      invSum += d / er
    }
    return EmResult.Ok(PhysicalConstants.VACUUM_PERMITTIVITY_EPS0 * plateAreaM2 / invSum)
  }

  /** Coaxial cylindrical capacitor `C = 2 π ε₀ ε_r L / ln(b / a)`. */
  fun cylindricalCapacitor(
    innerRadiusM: Double,
    outerRadiusM: Double,
    lengthM: Double,
    relativePermittivity: Double = 1.0,
    voltageV: Double? = null,
  ): EmResult<CapacitorResult> {
    val erErr = validateEpsR(relativePermittivity)
    if (erErr != null) return erErr
    if (!innerRadiusM.isFinite() || !outerRadiusM.isFinite() || !lengthM.isFinite() ||
      innerRadiusM <= 0.0 || outerRadiusM <= innerRadiusM || lengthM <= 0.0
    ) {
      return EmResult.Err(EmFailure.InvalidInput("Require 0 < innerRadiusM < outerRadiusM and lengthM > 0"))
    }
    val eps = PhysicalConstants.VACUUM_PERMITTIVITY_EPS0 * relativePermittivity
    val c = 2.0 * PI * eps * lengthM / ln(outerRadiusM / innerRadiusM)
    val q = voltageV?.let { c * it }
    val u = voltageV?.let { 0.5 * c * it * it }
    val eMax = voltageV?.let { abs(it) / (innerRadiusM * ln(outerRadiusM / innerRadiusM)) }
    val uDensityMax = eMax?.let { 0.5 * eps * it * it }
    return EmResult.Ok(
      CapacitorResult(
        capacitanceF = c,
        chargeC = q,
        voltageV = voltageV,
        energyJ = u,
        electricFieldVPerM = eMax,
        energyDensityJPerM3 = uDensityMax,
        electrostaticPressurePa = uDensityMax,
      ),
    )
  }

  /** Concentric spherical capacitor `C = 4 π ε₀ ε_r a b / (b - a)`. */
  fun sphericalCapacitor(
    innerRadiusM: Double,
    outerRadiusM: Double,
    relativePermittivity: Double = 1.0,
    voltageV: Double? = null,
  ): EmResult<CapacitorResult> {
    val erErr = validateEpsR(relativePermittivity)
    if (erErr != null) return erErr
    if (!innerRadiusM.isFinite() || !outerRadiusM.isFinite() || innerRadiusM <= 0.0 || outerRadiusM <= innerRadiusM) {
      return EmResult.Err(EmFailure.InvalidInput("Require 0 < innerRadiusM < outerRadiusM"))
    }
    val eps = PhysicalConstants.VACUUM_PERMITTIVITY_EPS0 * relativePermittivity
    val c = 4.0 * PI * eps * innerRadiusM * outerRadiusM / (outerRadiusM - innerRadiusM)
    val q = voltageV?.let { c * it }
    val u = voltageV?.let { 0.5 * c * it * it }
    return EmResult.Ok(CapacitorResult(capacitanceF = c, chargeC = q, voltageV = voltageV, energyJ = u))
  }

  /** Equivalent capacitance for capacitors in series (`1/C_eq = Σ 1/C_i`). */
  fun capacitorsSeries(capacitancesF: DoubleArray): EmResult<Double> {
    if (capacitancesF.isEmpty()) return EmResult.Err(EmFailure.InvalidInput("Empty capacitance array"))
    var invSum = 0.0
    for (c in capacitancesF) {
      if (!c.isFinite() || c <= 0.0) return EmResult.Err(EmFailure.InvalidInput("Capacitances must be finite and > 0"))
      invSum += 1.0 / c
    }
    return EmResult.Ok(1.0 / invSum)
  }

  /** Equivalent capacitance for capacitors in parallel (`C_eq = Σ C_i`). */
  fun capacitorsParallel(capacitancesF: DoubleArray): EmResult<Double> {
    if (capacitancesF.isEmpty()) return EmResult.Err(EmFailure.InvalidInput("Empty capacitance array"))
    var sum = 0.0
    for (c in capacitancesF) {
      if (!c.isFinite() || c < 0.0) return EmResult.Err(EmFailure.InvalidInput("Capacitances must be finite and >= 0"))
      sum += c
    }
    return EmResult.Ok(sum)
  }

  /** Electrostatic pressure on a charged conductor surface `P = σ² / (2 ε) = ½ ε E²`. */
  fun conductorElectrostaticPressurePa(
    surfaceChargeDensityCPerM2: Double,
    relativePermittivity: Double = 1.0,
  ): EmResult<Double> {
    val erErr = validateEpsR(relativePermittivity)
    if (erErr != null) return erErr
    if (!surfaceChargeDensityCPerM2.isFinite()) {
      return EmResult.Err(EmFailure.InvalidInput("surfaceChargeDensityCPerM2 must be finite"))
    }
    val eps = PhysicalConstants.VACUUM_PERMITTIVITY_EPS0 * relativePermittivity
    return EmResult.Ok(surfaceChargeDensityCPerM2 * surfaceChargeDensityCPerM2 / (2.0 * eps))
  }

  // -------------------------------------------------------------------------
  // E-E: Images, boundary conditions, multipoles, 2D Poisson BVP (E65–E77)
  // -------------------------------------------------------------------------

  /** Method of images for a point charge near an infinite grounded conducting plane. */
  fun imageChargeGroundedPlane(
    charge: PointCharge3D,
    planePointM: Vec3,
    planeUnitNormal: Vec3,
    relativePermittivity: Double = 1.0,
  ): EmResult<ImageChargeResult> {
    val erErr = validateEpsR(relativePermittivity)
    if (erErr != null) return erErr
    val n = planeUnitNormal.normalizedOrNull()
      ?: return EmResult.Err(EmFailure.InvalidInput("planeUnitNormal must be finite and non-zero"))
    val d = (charge.positionM - planePointM).dot(n)
    if (abs(d) < MIN_RADIUS_DEFAULT) {
      return EmResult.Err(EmFailure.Singularity("Point charge lies on the conducting plane"))
    }
    val qImg = -charge.chargeC
    val posImg = charge.positionM - n * (2.0 * d)
    val force = when (val f = coulombForce(PointCharge3D(qImg, posImg), charge, relativePermittivity)) {
      is EmResult.Ok -> f.value
      is EmResult.Err -> return f
    }
    return EmResult.Ok(
      ImageChargeResult(
        imageChargeC = qImg,
        imagePositionM = posImg,
        forceOnRealChargeN = force,
        inducedSurfaceChargeTotalC = qImg,
      ),
    )
  }

  /** Method of images for a point charge outside a grounded conducting sphere of radius `R`. */
  fun imageChargeGroundedSphere(
    charge: PointCharge3D,
    sphereCenterM: Vec3,
    sphereRadiusM: Double,
    relativePermittivity: Double = 1.0,
  ): EmResult<ImageChargeResult> {
    val erErr = validateEpsR(relativePermittivity)
    if (erErr != null) return erErr
    if (!sphereRadiusM.isFinite() || sphereRadiusM <= 0.0 || !sphereCenterM.isFinite()) {
      return EmResult.Err(EmFailure.InvalidInput("Require finite center and sphereRadiusM > 0"))
    }
    val rel = charge.positionM - sphereCenterM
    val r = rel.magnitude()
    if (!r.isFinite() || r <= sphereRadiusM) {
      return EmResult.Err(EmFailure.InvalidInput("Point charge must lie strictly outside grounded sphere (r=$r <= R=$sphereRadiusM)"))
    }
    val qImg = -charge.chargeC * (sphereRadiusM / r)
    val scale = (sphereRadiusM * sphereRadiusM) / (r * r)
    val posImg = sphereCenterM + rel * scale
    val force = when (val f = coulombForce(PointCharge3D(qImg, posImg), charge, relativePermittivity)) {
      is EmResult.Ok -> f.value
      is EmResult.Err -> return f
    }
    return EmResult.Ok(
      ImageChargeResult(
        imageChargeC = qImg,
        imagePositionM = posImg,
        forceOnRealChargeN = force,
        inducedSurfaceChargeTotalC = qImg,
      ),
    )
  }

  /**
   * Verifies electrostatic interface boundary conditions across a planar dielectric boundary
   * with unit normal [unitNormal1To2] pointing from medium 1 into medium 2:
   * - `E_1t = E_2t`
   * - `D_2n - D_1n = σ_free`
   */
  fun verifyBoundaryConditions(
    e1VPerM: Vec3,
    e2VPerM: Vec3,
    epsR1: Double,
    epsR2: Double,
    unitNormal1To2: Vec3,
    freeSurfaceChargeCPerM2: Double = 0.0,
    tol: Double = 1e-6,
  ): EmResult<ElectrostaticBoundaryResult> {
    if (!epsR1.isFinite() || epsR1 < 1.0 || !epsR2.isFinite() || epsR2 < 1.0) {
      return EmResult.Err(EmFailure.InvalidInput("Relative permittivities must be >= 1"))
    }
    val n = unitNormal1To2.normalizedOrNull()
      ?: return EmResult.Err(EmFailure.InvalidInput("unitNormal1To2 must be finite and non-zero"))
    if (!e1VPerM.isFinite() || !e2VPerM.isFinite() || !freeSurfaceChargeCPerM2.isFinite() || !tol.isFinite() || tol <= 0.0) {
      return EmResult.Err(EmFailure.InvalidInput("Fields, charge density, and tol must be finite"))
    }
    val eps0 = PhysicalConstants.VACUUM_PERMITTIVITY_EPS0
    val e1n = e1VPerM.dot(n)
    val e2n = e2VPerM.dot(n)
    val e1t = e1VPerM - n * e1n
    val e2t = e2VPerM - n * e2n
    val d1n = eps0 * epsR1 * e1n
    val d2n = eps0 * epsR2 * e2n
    val tRes = (e2t - e1t).magnitude()
    val dRes = abs((d2n - d1n) - freeSurfaceChargeCPerM2)
    val p1n = eps0 * (epsR1 - 1.0) * e1n
    val p2n = eps0 * (epsR2 - 1.0) * e2n
    val sigmaBound = p1n - p2n
    val eScale = max(1.0, max(e1VPerM.magnitude(), e2VPerM.magnitude()))
    val dScale = max(eps0 * eScale, abs(freeSurfaceChargeCPerM2))
    val ok = tRes <= tol * eScale && dRes <= tol * dScale
    return EmResult.Ok(
      ElectrostaticBoundaryResult(
        e1NormalVPerM = e1n,
        e2NormalVPerM = e2n,
        e1TangentialVPerM = e1t,
        e2TangentialVPerM = e2t,
        d1NormalCPerM2 = d1n,
        d2NormalCPerM2 = d2n,
        tangentialResidualVPerM = tRes,
        normalDisplacementResidualCPerM2 = dRes,
        polarizationSurfaceChargeCPerM2 = sigmaBound,
        satisfied = ok,
      ),
    )
  }

  /**
   * Multipole expansion of a discrete charge distribution about the origin up to quadrupole
   * order (`l = 0, 1, 2`), evaluated at [observationM].
   */
  fun multipoleExpansion(
    charges: List<PointCharge3D>,
    observationM: Vec3,
    relativePermittivity: Double = 1.0,
  ): EmResult<MultipoleExpansionResult> {
    val erErr = validateEpsR(relativePermittivity)
    if (erErr != null) return erErr
    val r = observationM.magnitude()
    if (!r.isFinite() || r <= 0.0) {
      return EmResult.Err(EmFailure.Singularity("observationM must be finite and non-zero"))
    }
    var qTotal = 0.0
    var p = Vec3.ZERO
    val quad = Array(3) { DoubleArray(3) }
    for (c in charges) {
      if (!c.chargeC.isFinite() || !c.positionM.isFinite()) {
        return EmResult.Err(EmFailure.InvalidInput("Charges and positions must be finite"))
      }
      val ri = c.positionM
      val ri2 = ri.magnitudeSquared()
      qTotal += c.chargeC
      p += ri * c.chargeC
      val comps = doubleArrayOf(ri.x, ri.y, ri.z)
      for (a in 0..2) {
        for (b in 0..2) {
          val delta = if (a == b) 1.0 else 0.0
          quad[a][b] += c.chargeC * (3.0 * comps[a] * comps[b] - ri2 * delta)
        }
      }
    }
    val k = PhysicalConstants.COULOMB_CONSTANT_KE / relativePermittivity
    val rHat = observationM / r
    val rh = doubleArrayOf(rHat.x, rHat.y, rHat.z)
    var rQr = 0.0
    for (a in 0..2) for (b in 0..2) rQr += rh[a] * quad[a][b] * rh[b]

    val vMono = k * qTotal / r
    val vDip = k * p.dot(rHat) / (r * r)
    val vQuad = k * 0.5 * rQr / (r * r * r)
    return EmResult.Ok(
      MultipoleExpansionResult(
        totalChargeC = qTotal,
        dipoleMomentCm = p,
        quadrupoleTensorCm2 = quad,
        monopolePotentialV = vMono,
        dipolePotentialV = vDip,
        quadrupolePotentialV = vQuad,
        totalPotentialV = vMono + vDip + vQuad,
      ),
    )
  }

  /**
   * Evaluates an axisymmetric Legendre multipole expansion `V(r, θ) = k Σ_l (q_l / r^{l+1}) P_l(cos θ)`
   * reusing [SpecialFunctions.legendreP].
   */
  fun axisymmetricMultipolePotential(
    moments: DoubleArray,
    rM: Double,
    cosTheta: Double,
    relativePermittivity: Double = 1.0,
  ): EmResult<Double> {
    val erErr = validateEpsR(relativePermittivity)
    if (erErr != null) return erErr
    if (!rM.isFinite() || rM <= 0.0 || !cosTheta.isFinite() || cosTheta !in -1.0..1.0) {
      return EmResult.Err(EmFailure.InvalidInput("Require rM > 0 and cosTheta in [-1, 1]"))
    }
    val k = PhysicalConstants.COULOMB_CONSTANT_KE / relativePermittivity
    var sum = 0.0
    var rPow = rM
    for (l in moments.indices) {
      if (!moments[l].isFinite()) return EmResult.Err(EmFailure.InvalidInput("Multipole moments must be finite"))
      sum += (moments[l] / rPow) * SpecialFunctions.legendreP(l, cosTheta)
      rPow *= rM
    }
    return EmResult.Ok(k * sum)
  }

  /**
   * Solves the 2D electrostatic Poisson/Laplace BVP `∇² V = -ρ / (ε₀ ε_r)` by delegating directly
   * to EF-5 [Poisson2DSolver] (which solves `-∇² V = f` with `f = ρ / (ε₀ ε_r)`), then recovers
   * `E = -∇V` with second-order finite differences (central interior, one-sided boundary) and
   * computes electrostatic energy per unit length `½ ∫∫ ε |E|² dA`.
   */
  fun solvePoisson2D(
    grid: Grid2D,
    boundaries: BoundarySpec2D,
    chargeDensityCPerM3: (x: Double, y: Double) -> Double = { _, _ -> 0.0 },
    relativePermittivity: Double = 1.0,
    solverConfig: IterativeSolverConfig = IterativeSolverConfig(absTol = 1e-11, relTol = 1e-10, maxIterations = 10_000),
    gaugeMode: NeumannGaugeMode = NeumannGaugeMode.ZERO_MEAN,
  ): EmResult<ElectrostaticBvp2DSolution> {
    val erErr = validateEpsR(relativePermittivity)
    if (erErr != null) return erErr
    val eps = PhysicalConstants.VACUUM_PERMITTIVITY_EPS0 * relativePermittivity
    val sol = when (
      val res = Poisson2DSolver.solve(
        grid = grid,
        boundaries = boundaries,
        source = { x, y -> chargeDensityCPerM3(x, y) / eps },
        solverConfig = solverConfig,
        gaugeMode = gaugeMode,
      )
    ) {
      is SparseResult.Ok -> res.value
      is SparseResult.Err -> return EmResult.Err(EmFailure.SparseSolverError(res.failure))
    }

    val nx = grid.nx
    val ny = grid.ny
    val dx = grid.dx
    val dy = grid.dy
    val phi = sol.copyField()
    val ex = DoubleArray(grid.nodeCount)
    val ey = DoubleArray(grid.nodeCount)
    val eSq = DoubleArray(grid.nodeCount)

    for (iy in 0 until ny) {
      for (ix in 0 until nx) {
        val dVdx = when (ix) {
          0 -> (-3.0 * phi[grid.index(0, iy)] + 4.0 * phi[grid.index(1, iy)] - phi[grid.index(2, iy)]) / (2.0 * dx)
          nx - 1 -> (3.0 * phi[grid.index(nx - 1, iy)] - 4.0 * phi[grid.index(nx - 2, iy)] + phi[grid.index(nx - 3, iy)]) / (2.0 * dx)
          else -> (phi[grid.index(ix + 1, iy)] - phi[grid.index(ix - 1, iy)]) / (2.0 * dx)
        }
        val dVdy = when (iy) {
          0 -> (-3.0 * phi[grid.index(ix, 0)] + 4.0 * phi[grid.index(ix, 1)] - phi[grid.index(ix, 2)]) / (2.0 * dy)
          ny - 1 -> (3.0 * phi[grid.index(ix, ny - 1)] - 4.0 * phi[grid.index(ix, ny - 2)] + phi[grid.index(ix, ny - 3)]) / (2.0 * dy)
          else -> (phi[grid.index(ix, iy + 1)] - phi[grid.index(ix, iy - 1)]) / (2.0 * dy)
        }
        val idx = grid.index(ix, iy)
        ex[idx] = -dVdx
        ey[idx] = -dVdy
        eSq[idx] = ex[idx] * ex[idx] + ey[idx] * ey[idx]
      }
    }

    val energyPerM = 0.5 * eps * grid.integrate(eSq)
    return EmResult.Ok(
      ElectrostaticBvp2DSolution(
        grid = grid,
        boundaries = boundaries,
        relativePermittivity = relativePermittivity,
        potentialData = phi,
        exData = ex,
        eyData = ey,
        maxDiscreteResidual = sol.maxDiscreteResidual,
        iterations = sol.solveResult.iterations,
        electrostaticEnergyPerMeterJPerM = energyPerM,
      ),
    )
  }

  private fun validateEpsR(relativePermittivity: Double): EmResult.Err? =
    if (!relativePermittivity.isFinite() || relativePermittivity < 1.0) {
      EmResult.Err(EmFailure.InvalidInput("relativePermittivity must be finite and >= 1.0, got $relativePermittivity"))
    } else {
      null
    }
}
