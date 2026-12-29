package com.example.physics.orbits

import com.example.physics.foundations.PhysicalConstants
import com.example.physics.math.AdaptiveOdeConfig
import com.example.physics.math.AdaptiveOdeSolver
import com.example.physics.math.AnalysisResult
import com.example.physics.math.MechanicalState
import com.example.physics.math.OdeStats
import com.example.physics.math.OdeStepConfig
import com.example.physics.math.OdeSystem
import com.example.physics.math.ScalarRootConfig
import com.example.physics.math.ScalarRootFinder
import com.example.physics.math.ScalarRootResult
import com.example.physics.math.SecondOrderSystem
import com.example.physics.math.SymplecticIntegrators
import com.example.physics.math.SymplecticMethod
import com.example.physics.math.Vec3
import com.example.physics.mechanics.MechanicsResult
import com.example.physics.mechanics.NewtonianGravitation
import kotlin.math.abs
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.sqrt

/** Immutable state and optional oblateness metadata for a celestial body (SI units). */
data class CelestialBody(
  val id: String,
  val massKg: Double,
  val positionM: Vec3,
  val velocityMPerS: Vec3,
  val radiusM: Double = 0.0,
  val j2: Double = 0.0,
  val equatorialRadiusM: Double = radiusM,
  val spinAxisUnit: Vec3 = Vec3.UNIT_Z,
) {
  init {
    require(id.isNotBlank()) { "CelestialBody id must not be blank" }
    require(massKg.isFinite() && massKg >= 0.0) { "massKg must be finite and >= 0 (0 = test particle), got $massKg" }
    require(positionM.isFinite() && velocityMPerS.isFinite()) { "Position and velocity must be finite" }
    require(radiusM.isFinite() && radiusM >= 0.0) { "radiusM must be finite and >= 0" }
    require(j2.isFinite()) { "j2 must be finite" }
    require(equatorialRadiusM.isFinite() && equatorialRadiusM >= 0.0) { "equatorialRadiusM must be >= 0" }
    require(spinAxisUnit.isFinite() && spinAxisUnit.magnitude() > 0.0) { "spinAxisUnit must be finite and non-zero" }
  }

  val linearMomentumKgMPerS: Vec3 get() = velocityMPerS * massKg
  val kineticEnergyJ: Double get() = 0.5 * massKg * velocityMPerS.magnitudeSquared()
}

/** Configuration governing gravitational force calculation and close-encounter handling. */
data class GravityConfig(
  val gConstant: Double = OrbitalConstants.G,
  /** Plummer gravitational softening length `ε >= 0` (m): denominator uses `(r² + ε²)^(3/2)`. */
  val softeningM: Double = 0.0,
  /** Flags a close encounter when `r < factor * (R_i + R_j)` (disabled if `0.0`). */
  val closeEncounterMinRadiusFactor: Double = 0.0,
  /** Flags a close encounter when `r < closeEncounterAbsDistanceM` (disabled if `0.0`). */
  val closeEncounterAbsDistanceM: Double = 0.0,
  /** If `true`, propagation aborts with [OrbitFailure.CloseEncounter] at the first detected violation. */
  val abortOnCloseEncounter: Boolean = false,
) {
  init {
    require(gConstant.isFinite() && gConstant > 0.0) { "gConstant must be finite and > 0" }
    require(softeningM.isFinite() && softeningM >= 0.0) { "softeningM must be finite and >= 0" }
    require(closeEncounterMinRadiusFactor.isFinite() && closeEncounterMinRadiusFactor >= 0.0) {
      "closeEncounterMinRadiusFactor must be >= 0"
    }
    require(closeEncounterAbsDistanceM.isFinite() && closeEncounterAbsDistanceM >= 0.0) {
      "closeEncounterAbsDistanceM must be >= 0"
    }
  }
}

/**
 * Modular gravitational/perturbation force model plug-in for N-body propagation.
 *
 * Implementations must be stateless/pure with respect to hidden global state so propagators remain
 * deterministic and thread-safe.
 */
interface ForceModel {
  val name: String
  val isConservative: Boolean get() = false
  val isVelocityIndependent: Boolean get() = true

  fun accelerationOn(
    bodyIndex: Int,
    timeS: Double,
    bodies: List<CelestialBody>,
    config: GravityConfig,
  ): OrbitResult<Vec3>

  /** Optional conservative potential energy contribution of the whole system (J). */
  fun systemPotentialEnergyJ(
    timeS: Double,
    bodies: List<CelestialBody>,
    config: GravityConfig,
  ): OrbitResult<Double>? = null
}

/** Standard Newtonian (optionally Plummer-softened) N-body mutual gravitation model (G1–G2, G46). */
object NewtonianNBodyForceModel : ForceModel {
  override val name: String = "NewtonianNBody"
  override val isConservative: Boolean = true
  override val isVelocityIndependent: Boolean = true

  override fun accelerationOn(
    bodyIndex: Int,
    timeS: Double,
    bodies: List<CelestialBody>,
    config: GravityConfig,
  ): OrbitResult<Vec3> {
    if (bodyIndex !in bodies.indices) {
      return OrbitResult.Err(OrbitFailure.InvalidInput("bodyIndex $bodyIndex out of bounds"))
    }
    val target = bodies[bodyIndex]
    val useSharedForce = config.gConstant == PhysicalConstants.GRAVITATIONAL_CONSTANT_G && target.massKg > 0.0
    var acc = Vec3.ZERO
    for (j in bodies.indices) {
      if (j == bodyIndex) continue
      val source = bodies[j]
      if (source.massKg == 0.0) continue
      if (useSharedForce) {
        when (val f = NewtonianGravitation.forceOnBody2(source.massKg, source.positionM, target.massKg, target.positionM, config.softeningM)) {
          is MechanicsResult.Ok -> acc += f.value / target.massKg
          is MechanicsResult.Err -> return OrbitResult.Err(
            OrbitFailure.DegenerateGeometry("Close/zero separation between '${target.id}' and '${source.id}': ${f.failure}"),
          )
        }
      } else {
        val d = source.positionM - target.positionM
        val r2 = d.magnitudeSquared() + config.softeningM * config.softeningM
        if (r2 == 0.0 || !r2.isFinite()) {
          return OrbitResult.Err(
            OrbitFailure.DegenerateGeometry("Zero or non-finite separation between '${target.id}' and '${source.id}'"),
          )
        }
        val r = sqrt(r2)
        acc += d * ((config.gConstant * source.massKg) / (r2 * r))
      }
    }
    return if (acc.isFinite()) OrbitResult.Ok(acc)
    else OrbitResult.Err(OrbitFailure.NonFiniteOutput("Acceleration overflowed for '${target.id}'"))
  }

  override fun systemPotentialEnergyJ(
    timeS: Double,
    bodies: List<CelestialBody>,
    config: GravityConfig,
  ): OrbitResult<Double> {
    val useShared = config.gConstant == PhysicalConstants.GRAVITATIONAL_CONSTANT_G && config.softeningM == 0.0
    var u = 0.0
    for (i in bodies.indices) {
      val bi = bodies[i]
      if (bi.massKg == 0.0) continue
      for (j in i + 1 until bodies.size) {
        val bj = bodies[j]
        if (bj.massKg == 0.0) continue
        if (useShared) {
          val dist = bi.positionM.distanceTo(bj.positionM)
          when (val r = NewtonianGravitation.potentialEnergy(bi.massKg, bj.massKg, dist)) {
            is MechanicsResult.Ok -> u += r.value
            is MechanicsResult.Err -> return OrbitResult.Err(
              OrbitFailure.DegenerateGeometry("Potential singularity between '${bi.id}' and '${bj.id}'"),
            )
          }
        } else {
          val d = bj.positionM - bi.positionM
          val r2 = d.magnitudeSquared() + config.softeningM * config.softeningM
          if (r2 == 0.0 || !r2.isFinite()) {
            return OrbitResult.Err(OrbitFailure.DegenerateGeometry("Potential singularity between '${bi.id}' and '${bj.id}'"))
          }
          u += -(config.gConstant * bi.massKg * bj.massKg) / sqrt(r2)
        }
      }
    }
    return if (u.isFinite()) OrbitResult.Ok(u)
    else OrbitResult.Err(OrbitFailure.NonFiniteOutput("Total potential energy overflowed"))
  }
}

/**
 * Zonal harmonic `J₂` oblateness perturbation due to [centralBodyIndex] (G35, G45).
 * Includes optional Newton third-law back-reaction on the central body for momentum/energy conservation.
 */
class J2OblatenessForceModel(
  val centralBodyIndex: Int = 0,
  val includeReactionOnCentral: Boolean = true,
) : ForceModel {
  override val name: String = "J2Oblateness(central=$centralBodyIndex)"
  override val isConservative: Boolean = true
  override val isVelocityIndependent: Boolean = true

  override fun accelerationOn(
    bodyIndex: Int,
    timeS: Double,
    bodies: List<CelestialBody>,
    config: GravityConfig,
  ): OrbitResult<Vec3> {
    if (centralBodyIndex !in bodies.indices || bodyIndex !in bodies.indices) {
      return OrbitResult.Err(OrbitFailure.InvalidInput("Body index out of bounds"))
    }
    val central = bodies[centralBodyIndex]
    if (central.j2 == 0.0 || central.equatorialRadiusM == 0.0 || central.massKg == 0.0) {
      return OrbitResult.Ok(Vec3.ZERO)
    }
    val u = central.spinAxisUnit.normalizedOrNull()
      ?: return OrbitResult.Err(OrbitFailure.DegenerateGeometry("Central body spin axis is zero"))
    val mu = config.gConstant * central.massKg

    if (bodyIndex != centralBodyIndex) {
      return j2AccelFromRelative(bodies[bodyIndex].positionM - central.positionM, mu, central.j2, central.equatorialRadiusM, u)
    }
    if (!includeReactionOnCentral) return OrbitResult.Ok(Vec3.ZERO)

    var reaction = Vec3.ZERO
    for (j in bodies.indices) {
      if (j == centralBodyIndex || bodies[j].massKg == 0.0) continue
      val aJ = when (val r = j2AccelFromRelative(bodies[j].positionM - central.positionM, mu, central.j2, central.equatorialRadiusM, u)) {
        is OrbitResult.Ok -> r.value
        is OrbitResult.Err -> return r
      }
      reaction -= aJ * (bodies[j].massKg / central.massKg)
    }
    return OrbitResult.Ok(reaction)
  }

  override fun systemPotentialEnergyJ(
    timeS: Double,
    bodies: List<CelestialBody>,
    config: GravityConfig,
  ): OrbitResult<Double> {
    if (centralBodyIndex !in bodies.indices) return OrbitResult.Ok(0.0)
    val central = bodies[centralBodyIndex]
    if (central.j2 == 0.0 || central.equatorialRadiusM == 0.0 || central.massKg == 0.0) return OrbitResult.Ok(0.0)
    val u = central.spinAxisUnit.normalizedOrNull()
      ?: return OrbitResult.Err(OrbitFailure.DegenerateGeometry("Central body spin axis is zero"))
    val mu = config.gConstant * central.massKg
    val re2 = central.equatorialRadiusM * central.equatorialRadiusM
    var uSum = 0.0
    for (j in bodies.indices) {
      if (j == centralBodyIndex || bodies[j].massKg == 0.0) continue
      val rRel = bodies[j].positionM - central.positionM
      val r = rRel.magnitude()
      if (r == 0.0 || !r.isFinite()) {
        return OrbitResult.Err(OrbitFailure.DegenerateGeometry("Zero separation in J2 potential"))
      }
      val sinPhi = rRel.dot(u) / r
      uSum += 0.5 * (mu * bodies[j].massKg * central.j2 * re2 / (r * r * r)) * (3.0 * sinPhi * sinPhi - 1.0)
    }
    return OrbitResult.Ok(uSum)
  }

  private fun j2AccelFromRelative(
    rRel: Vec3,
    mu: Double,
    j2: Double,
    re: Double,
    u: Vec3,
  ): OrbitResult<Vec3> {
    val r2 = rRel.magnitudeSquared()
    if (r2 == 0.0 || !r2.isFinite()) {
      return OrbitResult.Err(OrbitFailure.DegenerateGeometry("Zero or non-finite separation in J2 acceleration"))
    }
    val r = sqrt(r2)
    val z = rRel.dot(u)
    val zr2 = (z * z) / r2
    val r5 = r2 * r2 * r
    val factor = -1.5 * mu * j2 * re * re / r5
    val a = (rRel * (1.0 - 5.0 * zr2) + u * (2.0 * z)) * factor
    return if (a.isFinite()) OrbitResult.Ok(a)
    else OrbitResult.Err(OrbitFailure.NonFiniteOutput("J2 acceleration overflowed"))
  }
}

/**
 * Direct + indirect third-body tidal perturbation relative to [centralBodyIndex] (G35).
 * `a_3rd(i) = G m_p [ (r_p - r_i)/|r_p - r_i|³ - (r_p - r_c)/|r_p - r_c|³ ]`.
 */
class ThirdBodyPerturbationModel(
  val centralBodyIndex: Int = 0,
  val perturberMassKg: Double,
  val perturberPositionAt: (timeS: Double) -> Vec3,
) : ForceModel {
  init {
    require(perturberMassKg.isFinite() && perturberMassKg >= 0.0) { "perturberMassKg must be >= 0" }
  }

  override val name: String = "ThirdBodyPerturbation"
  override val isConservative: Boolean = false
  override val isVelocityIndependent: Boolean = true

  override fun accelerationOn(
    bodyIndex: Int,
    timeS: Double,
    bodies: List<CelestialBody>,
    config: GravityConfig,
  ): OrbitResult<Vec3> {
    if (centralBodyIndex !in bodies.indices || bodyIndex !in bodies.indices) {
      return OrbitResult.Err(OrbitFailure.InvalidInput("Body index out of bounds"))
    }
    if (bodyIndex == centralBodyIndex || perturberMassKg == 0.0) return OrbitResult.Ok(Vec3.ZERO)
    val rP = perturberPositionAt(timeS)
    if (!rP.isFinite()) return OrbitResult.Err(OrbitFailure.NonFiniteOutput("Third-body position is non-finite"))
    val dSat = rP - bodies[bodyIndex].positionM
    val dCen = rP - bodies[centralBodyIndex].positionM
    val rSat2 = dSat.magnitudeSquared() + config.softeningM * config.softeningM
    val rCen2 = dCen.magnitudeSquared() + config.softeningM * config.softeningM
    if (rSat2 == 0.0 || rCen2 == 0.0 || !rSat2.isFinite() || !rCen2.isFinite()) {
      return OrbitResult.Err(OrbitFailure.DegenerateGeometry("Zero separation to third-body perturber"))
    }
    val gMp = config.gConstant * perturberMassKg
    val a = dSat * (gMp / (rSat2 * sqrt(rSat2))) - dCen * (gMp / (rCen2 * sqrt(rCen2)))
    return if (a.isFinite()) OrbitResult.Ok(a)
    else OrbitResult.Err(OrbitFailure.NonFiniteOutput("Third-body acceleration overflowed"))
  }
}

/** Composes multiple modular [ForceModel] terms by linear superposition. */
class CompositeForceModel(models: List<ForceModel>) : ForceModel {
  private val modelList: List<ForceModel> = models.toList()

  init {
    require(modelList.isNotEmpty()) { "CompositeForceModel requires at least one ForceModel" }
  }

  override val name: String = modelList.joinToString("+") { it.name }
  override val isConservative: Boolean get() = modelList.all { it.isConservative }
  override val isVelocityIndependent: Boolean get() = modelList.all { it.isVelocityIndependent }

  override fun accelerationOn(
    bodyIndex: Int,
    timeS: Double,
    bodies: List<CelestialBody>,
    config: GravityConfig,
  ): OrbitResult<Vec3> {
    var total = Vec3.ZERO
    for (m in modelList) {
      when (val r = m.accelerationOn(bodyIndex, timeS, bodies, config)) {
        is OrbitResult.Ok -> total += r.value
        is OrbitResult.Err -> return r
      }
    }
    return if (total.isFinite()) OrbitResult.Ok(total)
    else OrbitResult.Err(OrbitFailure.NonFiniteOutput("Composite acceleration overflowed"))
  }

  override fun systemPotentialEnergyJ(
    timeS: Double,
    bodies: List<CelestialBody>,
    config: GravityConfig,
  ): OrbitResult<Double>? {
    if (!isConservative) return null
    var sum = 0.0
    for (m in modelList) {
      val term = m.systemPotentialEnergyJ(timeS, bodies, config) ?: return null
      when (term) {
        is OrbitResult.Ok -> sum += term.value
        is OrbitResult.Err -> return term
      }
    }
    return OrbitResult.Ok(sum)
  }
}

/** Barycenter summary and bodies shifted into the center-of-mass frame (G47). */
data class BarycenterSummary(
  val totalMassKg: Double,
  val positionM: Vec3,
  val velocityMPerS: Vec3,
  val bodiesInBarycentricFrame: List<CelestialBody>,
)

/** Recorded close-encounter event between two bodies. */
data class CloseEncounterEvent(
  val timeS: Double,
  val bodyAId: String,
  val bodyBId: String,
  val separationM: Double,
  val thresholdM: Double,
)

/** Conservation diagnostics over a propagated N-body trajectory. */
data class ConservationDiagnostics(
  val isPotentialExact: Boolean,
  val initialTotalEnergyJ: Double?,
  val finalTotalEnergyJ: Double?,
  val maxAbsEnergyErrorJ: Double?,
  val maxRelEnergyError: Double?,
  val initialLinearMomentum: Vec3,
  val finalLinearMomentum: Vec3,
  val maxLinearMomentumErrorKgMPerS: Double,
  val initialAngularMomentum: Vec3,
  val finalAngularMomentum: Vec3,
  val maxAngularMomentumErrorKgM2PerS: Double,
)

/** Single immutable snapshot of an N-body simulation state and invariants. */
data class NBodySnapshot(
  val timeS: Double,
  val bodies: List<CelestialBody>,
  val kineticEnergyJ: Double,
  val potentialEnergyJ: Double?,
  val totalEnergyJ: Double?,
  val linearMomentumKgMPerS: Vec3,
  val angularMomentumKgM2PerS: Vec3,
)

/** Integrator choices for N-body propagation (honestly distinguishes non-symplectic vs symplectic). */
enum class NBodyPropagationMethod(val isSymplectic: Boolean) {
  /** High-order adaptive Dormand–Prince 5(4). **Not symplectic.** */
  ADAPTIVE_DOPRI5(isSymplectic = false),

  /** 2nd-order Velocity Verlet (Störmer–Verlet) fixed-step symplectic integrator. */
  SYMPLECTIC_VELOCITY_VERLET(isSymplectic = true),

  /** 4th-order Yoshida KDK fixed-step symplectic integrator. */
  SYMPLECTIC_YOSHIDA_4(isSymplectic = true),
}

/** Complete deterministic result of an N-body simulation. */
data class NBodySimulationResult(
  val method: NBodyPropagationMethod,
  val isSymplectic: Boolean,
  val snapshots: List<NBodySnapshot>,
  val conservation: ConservationDiagnostics,
  val closeEncounters: List<CloseEncounterEvent>,
  val odeStats: OdeStats,
  val warningNotes: List<String>,
)

/** Secular `J₂` orbital element precession rates (rad/s) (G45). */
data class J2SecularRates(
  val raanDotRadPerS: Double,
  val argPeriapsisDotRadPerS: Double,
  val meanAnomalyPerturbationDotRadPerS: Double,
)

/** Dimensionless Circular Restricted Three-Body Problem (CR3BP) system (G43). */
data class Cr3bpSystem(
  val m1Kg: Double,
  val m2Kg: Double,
  val separationM: Double,
  val gConstant: Double = OrbitalConstants.G,
) {
  init {
    require(m1Kg.isFinite() && m1Kg > 0.0 && m2Kg.isFinite() && m2Kg > 0.0 && m1Kg >= m2Kg) {
      "CR3BP requires m1Kg >= m2Kg > 0"
    }
    require(separationM.isFinite() && separationM > 0.0 && gConstant.isFinite() && gConstant > 0.0) {
      "separationM and gConstant must be finite and > 0"
    }
  }

  val massRatioMu: Double = m2Kg / (m1Kg + m2Kg)
  val meanMotionRadPerS: Double = sqrt((gConstant * (m1Kg + m2Kg)) / (separationM * separationM * separationM))
  val characteristicTimeS: Double = 1.0 / meanMotionRadPerS
}

/** All five Lagrange equilibrium points in the dimensionless CR3BP rotating synodic frame (G39, G43). */
data class Cr3bpLagrangePoints(
  val muStar: Double,
  val l1: Vec3,
  val l2: Vec3,
  val l3: Vec3,
  val l4: Vec3,
  val l5: Vec3,
)

/** Result of a dimensionless CR3BP trajectory propagation. */
data class Cr3bpTrajectoryResult(
  val timesDim: DoubleArray,
  val positionsDim: List<Vec3>,
  val velocitiesDim: List<Vec3>,
  val jacobiConstants: DoubleArray,
  val maxAbsJacobiError: Double,
  val odeStats: OdeStats,
)

/**
 * Pure Kotlin/JVM numerical Celestial Mechanics engine (EF-7).
 *
 * Covers Branch G competencies `G35–G39`, `G41–G48`, and `G63–G65` (N-body solar/planetary/lunar
 * propagation, perturbations, barycenters, CR3BP, Lagrange points, Roche/Hill/tidal limits, and
 * finite-time divergence diagnostics).
 */
object CelestialMechanicsEngine {

  // ---------------------------------------------------------------------------
  // 1. Barycenter, momenta, energies & binary reduction (G47, G48)
  // ---------------------------------------------------------------------------

  /** Computes barycenter `(R_cm, V_cm)` and returns all bodies shifted into the barycentric frame. */
  fun computeBarycenter(bodies: List<CelestialBody>): OrbitResult<BarycenterSummary> {
    if (bodies.isEmpty()) return OrbitResult.Err(OrbitFailure.InvalidInput("bodies must not be empty"))
    val totalMass = bodies.sumOf { it.massKg }
    if (!totalMass.isFinite() || totalMass <= 0.0) {
      return OrbitResult.Err(OrbitFailure.InvalidInput("Total system mass must be finite and > 0"))
    }
    var rSum = Vec3.ZERO
    var pSum = Vec3.ZERO
    for (b in bodies) {
      rSum += b.positionM * b.massKg
      pSum += b.linearMomentumKgMPerS
    }
    val rCom = rSum / totalMass
    val vCom = pSum / totalMass
    if (!rCom.isFinite() || !vCom.isFinite()) {
      return OrbitResult.Err(OrbitFailure.NonFiniteOutput("Barycenter overflowed"))
    }
    val shifted = bodies.map { b -> b.copy(positionM = b.positionM - rCom, velocityMPerS = b.velocityMPerS - vCom) }
    return OrbitResult.Ok(BarycenterSummary(totalMass, rCom, vCom, shifted))
  }

  /** Total linear momentum `P = Σ m_i v_i` (kg·m/s). */
  fun totalLinearMomentum(bodies: List<CelestialBody>): Vec3 =
    bodies.fold(Vec3.ZERO) { acc, b -> acc + b.linearMomentumKgMPerS }

  /** Total angular momentum about [originM]: `L = Σ (r_i - r₀) × (m_i v_i)` (kg·m²/s). */
  fun totalAngularMomentum(bodies: List<CelestialBody>, originM: Vec3 = Vec3.ZERO): Vec3 =
    bodies.fold(Vec3.ZERO) { acc, b -> acc + (b.positionM - originM).cross(b.linearMomentumKgMPerS) }

  /** Total kinetic energy `K = Σ ½ m_i |v_i|²` (J). */
  fun totalKineticEnergy(bodies: List<CelestialBody>): Double = bodies.sumOf { it.kineticEnergyJ }

  /** Maps a binary relative orbit state `(r = r₂ - r₁, v = v₂ - v₁)` to barycentric `(star1, star2)` bodies (G48). */
  fun binaryStarBarycentricBodies(
    m1Kg: Double,
    m2Kg: Double,
    relativeState: StateVector,
    id1: String = "primary",
    id2: String = "secondary",
  ): OrbitResult<Pair<CelestialBody, CelestialBody>> {
    if (!m1Kg.isFinite() || m1Kg <= 0.0 || !m2Kg.isFinite() || m2Kg <= 0.0 || !relativeState.isFinite()) {
      return OrbitResult.Err(OrbitFailure.InvalidInput("Positive masses and finite relativeState required"))
    }
    val mTot = m1Kg + m2Kg
    val f1 = -m2Kg / mTot
    val f2 = m1Kg / mTot
    return OrbitResult.Ok(
      Pair(
        CelestialBody(id1, m1Kg, relativeState.positionM * f1, relativeState.velocityMPerS * f1),
        CelestialBody(id2, m2Kg, relativeState.positionM * f2, relativeState.velocityMPerS * f2),
      ),
    )
  }

  // ---------------------------------------------------------------------------
  // 2. Modular N-body propagation (adaptive DOPRI5 vs symplectic Verlet/Yoshida4)
  // ---------------------------------------------------------------------------

  /**
   * Propagates an N-body system under a modular [forceModel] from [tStartS] to [tEndS].
   *
   * - Use [NBodyPropagationMethod.ADAPTIVE_DOPRI5] for adaptive error control (non-symplectic).
   * - Use [NBodyPropagationMethod.SYMPLECTIC_VELOCITY_VERLET] or
   *   [NBodyPropagationMethod.SYMPLECTIC_YOSHIDA_4] for long-term Hamiltonian phase-space fidelity
   *   with fixed step count [symplecticSteps] (requires `forceModel.isVelocityIndependent`).
   */
  fun propagateNBody(
    initialBodies: List<CelestialBody>,
    tStartS: Double,
    tEndS: Double,
    method: NBodyPropagationMethod = NBodyPropagationMethod.SYMPLECTIC_YOSHIDA_4,
    forceModel: ForceModel = NewtonianNBodyForceModel,
    gravityConfig: GravityConfig = GravityConfig(),
    adaptiveConfig: AdaptiveOdeConfig = AdaptiveOdeConfig(absTol = 1e-6, relTol = 1e-9, recordTrajectory = true),
    symplecticSteps: Int = 1_000,
    maxRecordedSnapshots: Int = 500,
  ): OrbitResult<NBodySimulationResult> {
    if (initialBodies.isEmpty()) {
      return OrbitResult.Err(OrbitFailure.InvalidInput("initialBodies must not be empty"))
    }
    if (!tStartS.isFinite() || !tEndS.isFinite()) {
      return OrbitResult.Err(OrbitFailure.NonFiniteInput("Start and end times must be finite"))
    }
    if (method.isSymplectic) {
      if (!forceModel.isVelocityIndependent) {
        return OrbitResult.Err(
          OrbitFailure.InvalidInput("Symplectic method $method requires a velocity-independent ForceModel"),
        )
      }
      if (symplecticSteps < 1) {
        return OrbitResult.Err(OrbitFailure.InvalidInput("symplecticSteps must be >= 1"))
      }
    }

    val template = initialBodies.toList()
    val n = template.size
    val warnings = mutableListOf<String>()
    if (!forceModel.isConservative) {
      warnings.add("ForceModel '${forceModel.name}' is non-conservative; total energy diagnostics omitted.")
    }
    if (!method.isSymplectic) {
      warnings.add("Method $method is non-symplectic; secular energy drift can accumulate over many orbits.")
    }

    // Check initial close encounters before starting integration.
    val initialEncounters = detectCloseEncounters(tStartS, template, gravityConfig)
    if (gravityConfig.abortOnCloseEncounter && initialEncounters.isNotEmpty()) {
      val e = initialEncounters.first()
      return OrbitResult.Err(
        OrbitFailure.CloseEncounter(e.timeS, e.bodyAId, e.bodyBId, e.separationM, e.thresholdM, "Close encounter at t=${e.timeS} s"),
      )
    }

    var localAbortFailure: OrbitFailure? = null

    fun evalAllAccelerations(t: Double, bodiesNow: List<CelestialBody>, outAcc: Array<Vec3>): Boolean {
      if (gravityConfig.abortOnCloseEncounter) {
        val enc = detectCloseEncounters(t, bodiesNow, gravityConfig)
        if (enc.isNotEmpty()) {
          val e = enc.first()
          localAbortFailure = OrbitFailure.CloseEncounter(
            e.timeS, e.bodyAId, e.bodyBId, e.separationM, e.thresholdM,
            "Close encounter between '${e.bodyAId}' and '${e.bodyBId}' at t=${e.timeS} s (r=${e.separationM} m < ${e.thresholdM} m)",
          )
          return false
        }
      }
      for (i in 0 until n) {
        when (val r = forceModel.accelerationOn(i, t, bodiesNow, gravityConfig)) {
          is OrbitResult.Ok -> outAcc[i] = r.value
          is OrbitResult.Err -> {
            localAbortFailure = r.failure
            return false
          }
        }
      }
      return true
    }

    val rawSnapshots = mutableListOf<Pair<Double, List<CelestialBody>>>()
    val stats: OdeStats
    val accScratch = Array(n) { Vec3.ZERO }

    if (method.isSymplectic) {
      val symMethod = if (method == NBodyPropagationMethod.SYMPLECTIC_YOSHIDA_4) {
        SymplecticMethod.YOSHIDA_4
      } else {
        SymplecticMethod.VELOCITY_VERLET
      }
      val q0 = DoubleArray(3 * n)
      val v0 = DoubleArray(3 * n)
      for (i in 0 until n) {
        val p = template[i].positionM; val v = template[i].velocityMPerS
        q0[3 * i] = p.x; q0[3 * i + 1] = p.y; q0[3 * i + 2] = p.z
        v0[3 * i] = v.x; v0[3 * i + 1] = v.y; v0[3 * i + 2] = v.z
      }
      val system = SecondOrderSystem { t, q, outA ->
        val current = List(n) { i ->
          template[i].copy(positionM = Vec3(q[3 * i], q[3 * i + 1], q[3 * i + 2]), velocityMPerS = Vec3.ZERO)
        }
        if (!evalAllAccelerations(t, current, accScratch)) {
          outA.fill(Double.NaN)
        } else {
          for (i in 0 until n) {
            outA[3 * i] = accScratch[i].x
            outA[3 * i + 1] = accScratch[i].y
            outA[3 * i + 2] = accScratch[i].z
          }
        }
      }
      val res = SymplecticIntegrators.solve(
        system = system,
        initialState = MechanicalState(tStartS, q0, v0),
        tEnd = tEndS,
        method = symMethod,
        config = OdeStepConfig(stepCount = symplecticSteps, recordTrajectory = true),
      )
      val ok = when (res) {
        is AnalysisResult.Ok -> res.value
        is AnalysisResult.Err -> {
          localAbortFailure?.let { return OrbitResult.Err(it) }
          return OrbitResult.Err(OrbitFailure.NumericalFailure("Symplectic propagation failed: ${res.failure}"))
        }
      }
      stats = ok.stats
      val traj = ok.trajectory!!
      val stride = max(1, (traj.sampleCount - 1) / max(1, maxRecordedSnapshots - 1))
      for (k in 0 until traj.sampleCount) {
        if (k == 0 || k == traj.sampleCount - 1 || k % stride == 0) {
          val st = traj.stateAt(k)
          val bodiesK = List(n) { i ->
            template[i].copy(
              positionM = Vec3(st.positionAt(3 * i), st.positionAt(3 * i + 1), st.positionAt(3 * i + 2)),
              velocityMPerS = Vec3(st.velocityAt(3 * i), st.velocityAt(3 * i + 1), st.velocityAt(3 * i + 2)),
            )
          }
          rawSnapshots.add(st.t to bodiesK)
        }
      }
    } else {
      val y0 = DoubleArray(6 * n)
      for (i in 0 until n) {
        val p = template[i].positionM; val v = template[i].velocityMPerS
        val o = 6 * i
        y0[o] = p.x; y0[o + 1] = p.y; y0[o + 2] = p.z
        y0[o + 3] = v.x; y0[o + 4] = v.y; y0[o + 5] = v.z
      }
      val odeSys = OdeSystem { t, y, dy ->
        val current = List(n) { i ->
          val o = 6 * i
          template[i].copy(
            positionM = Vec3(y[o], y[o + 1], y[o + 2]),
            velocityMPerS = Vec3(y[o + 3], y[o + 4], y[o + 5]),
          )
        }
        if (!evalAllAccelerations(t, current, accScratch)) {
          dy.fill(Double.NaN)
        } else {
          for (i in 0 until n) {
            val o = 6 * i
            dy[o] = y[o + 3]; dy[o + 1] = y[o + 4]; dy[o + 2] = y[o + 5]
            dy[o + 3] = accScratch[i].x; dy[o + 4] = accScratch[i].y; dy[o + 5] = accScratch[i].z
          }
        }
      }
      val cfg = adaptiveConfig.copy(recordTrajectory = true)
      val res = AdaptiveOdeSolver.solve(odeSys, tStartS, y0, tEndS, cfg)
      val ok = when (res) {
        is AnalysisResult.Ok -> res.value
        is AnalysisResult.Err -> {
          localAbortFailure?.let { return OrbitResult.Err(it) }
          return OrbitResult.Err(OrbitFailure.NumericalFailure("Adaptive ODE propagation failed: ${res.failure}"))
        }
      }
      stats = ok.stats
      val traj = ok.trajectory!!
      val stride = max(1, (traj.sampleCount - 1) / max(1, maxRecordedSnapshots - 1))
      for (k in 0 until traj.sampleCount) {
        if (k == 0 || k == traj.sampleCount - 1 || k % stride == 0) {
          val st = traj.stateAt(k)
          val bodiesK = List(n) { i ->
            val o = 6 * i
            template[i].copy(
              positionM = Vec3(st[o], st[o + 1], st[o + 2]),
              velocityMPerS = Vec3(st[o + 3], st[o + 4], st[o + 5]),
            )
          }
          rawSnapshots.add(st.t to bodiesK)
        }
      }
    }

    val encounters = mutableListOf<CloseEncounterEvent>()
    val snapshots = mutableListOf<NBodySnapshot>()
    for ((t, bList) in rawSnapshots) {
      encounters.addAll(detectCloseEncounters(t, bList, gravityConfig))
      val ke = totalKineticEnergy(bList)
      val peRes = if (forceModel.isConservative) forceModel.systemPotentialEnergyJ(t, bList, gravityConfig) else null
      val pe = when (peRes) {
        is OrbitResult.Ok -> peRes.value
        is OrbitResult.Err -> null
        null -> null
      }
      val eTot = if (pe != null) ke + pe else null
      snapshots.add(
        NBodySnapshot(
          timeS = t,
          bodies = bList,
          kineticEnergyJ = ke,
          potentialEnergyJ = pe,
          totalEnergyJ = eTot,
          linearMomentumKgMPerS = totalLinearMomentum(bList),
          angularMomentumKgM2PerS = totalAngularMomentum(bList),
        ),
      )
    }

    val conservation = buildConservationDiagnostics(snapshots, forceModel.isConservative)
    return OrbitResult.Ok(
      NBodySimulationResult(
        method = method,
        isSymplectic = method.isSymplectic,
        snapshots = snapshots,
        conservation = conservation,
        closeEncounters = encounters,
        odeStats = stats,
        warningNotes = warnings.toList(),
      ),
    )
  }

  /** Computes a finite-time two-trajectory separation divergence rate `ln(|Δx(t)| / |Δx(0)|) / Δt` (s⁻¹) (G44). */
  fun estimateFiniteTimeDivergenceRate(
    bodiesA: List<CelestialBody>,
    bodiesB: List<CelestialBody>,
    tEndS: Double,
    method: NBodyPropagationMethod = NBodyPropagationMethod.SYMPLECTIC_YOSHIDA_4,
    symplecticSteps: Int = 1_000,
    gravityConfig: GravityConfig = GravityConfig(),
  ): OrbitResult<Double> {
    if (bodiesA.size != bodiesB.size || bodiesA.isEmpty() || !tEndS.isFinite() || tEndS <= 0.0) {
      return OrbitResult.Err(OrbitFailure.InvalidInput("Matching non-empty body lists and tEndS > 0 required"))
    }
    val d0 = stateDistance(bodiesA, bodiesB)
    if (d0 <= 0.0 || !d0.isFinite()) {
      return OrbitResult.Err(OrbitFailure.DegenerateGeometry("Initial trajectory separation must be strictly positive"))
    }
    val simA = when (val r = propagateNBody(bodiesA, 0.0, tEndS, method, NewtonianNBodyForceModel, gravityConfig, symplecticSteps = symplecticSteps)) {
      is OrbitResult.Ok -> r.value
      is OrbitResult.Err -> return r
    }
    val simB = when (val r = propagateNBody(bodiesB, 0.0, tEndS, method, NewtonianNBodyForceModel, gravityConfig, symplecticSteps = symplecticSteps)) {
      is OrbitResult.Ok -> r.value
      is OrbitResult.Err -> return r
    }
    val dEnd = stateDistance(simA.snapshots.last().bodies, simB.snapshots.last().bodies)
    if (dEnd <= 0.0 || !dEnd.isFinite()) {
      return OrbitResult.Err(OrbitFailure.NumericalFailure("Final trajectory separation is non-positive or non-finite"))
    }
    return OrbitResult.Ok(ln(dEnd / d0) / tEndS)
  }

  // ---------------------------------------------------------------------------
  // 3. CR3BP, Lagrange points, Roche limit, Hill sphere, tides & J2 secular rates
  // ---------------------------------------------------------------------------

  /** Dimensionless CR3BP effective potential `Ω(x, y, z) = ½(x² + y²) + (1 - μ*) / r₁ + μ* / r₂`. */
  fun cr3bpEffectivePotential(posDim: Vec3, muStar: Double): OrbitResult<Double> {
    if (!posDim.isFinite() || !muStar.isFinite() || muStar <= 0.0 || muStar > 0.5) {
      return OrbitResult.Err(OrbitFailure.InvalidInput("Requires finite posDim and 0 < muStar <= 0.5"))
    }
    val r1 = Vec3(posDim.x + muStar, posDim.y, posDim.z).magnitude()
    val r2 = Vec3(posDim.x - (1.0 - muStar), posDim.y, posDim.z).magnitude()
    if (r1 == 0.0 || r2 == 0.0) {
      return OrbitResult.Err(OrbitFailure.DegenerateGeometry("Position coincides with a CR3BP primary singularity"))
    }
    return OrbitResult.Ok(0.5 * (posDim.x * posDim.x + posDim.y * posDim.y) + (1.0 - muStar) / r1 + muStar / r2)
  }

  /** Dimensionless CR3BP Jacobi constant `C_J = 2Ω - |v|²` (strictly conserved integral). */
  fun cr3bpJacobiConstant(posDim: Vec3, velDim: Vec3, muStar: Double): OrbitResult<Double> {
    if (!velDim.isFinite()) return OrbitResult.Err(OrbitFailure.NonFiniteInput("velDim must be finite"))
    val omega = when (val r = cr3bpEffectivePotential(posDim, muStar)) {
      is OrbitResult.Ok -> r.value
      is OrbitResult.Err -> return r
    }
    return OrbitResult.Ok(2.0 * omega - velDim.magnitudeSquared())
  }

  /** Dimensionless CR3BP synodic acceleration including Coriolis (`2 y'`, `-2 x'`) and centrifugal terms. */
  fun cr3bpAcceleration(posDim: Vec3, velDim: Vec3, muStar: Double): OrbitResult<Vec3> {
    if (!posDim.isFinite() || !velDim.isFinite() || !muStar.isFinite() || muStar <= 0.0 || muStar > 0.5) {
      return OrbitResult.Err(OrbitFailure.InvalidInput("Requires finite state and 0 < muStar <= 0.5"))
    }
    val dx1 = posDim.x + muStar
    val dx2 = posDim.x - (1.0 - muStar)
    val r1Sq = dx1 * dx1 + posDim.y * posDim.y + posDim.z * posDim.z
    val r2Sq = dx2 * dx2 + posDim.y * posDim.y + posDim.z * posDim.z
    if (r1Sq == 0.0 || r2Sq == 0.0) {
      return OrbitResult.Err(OrbitFailure.DegenerateGeometry("CR3BP state coincides with a primary"))
    }
    val r1Cube = r1Sq * sqrt(r1Sq)
    val r2Cube = r2Sq * sqrt(r2Sq)
    val ax = 2.0 * velDim.y + posDim.x - (1.0 - muStar) * dx1 / r1Cube - muStar * dx2 / r2Cube
    val ay = -2.0 * velDim.x + posDim.y - (1.0 - muStar) * posDim.y / r1Cube - muStar * posDim.y / r2Cube
    val az = -(1.0 - muStar) * posDim.z / r1Cube - muStar * posDim.z / r2Cube
    return OrbitResult.Ok(Vec3(ax, ay, az))
  }

  /**
   * Computes all five Lagrange equilibrium points (`L₁–L₅`) in the dimensionless CR3BP synodic frame
   * by solving `∂Ω/∂x(x, 0, 0) = 0` via [ScalarRootFinder.brent] on each collinear interval (G39, G43).
   */
  fun computeLagrangePoints(muStar: Double): OrbitResult<Cr3bpLagrangePoints> {
    if (!muStar.isFinite() || muStar <= 0.0 || muStar > 0.5) {
      return OrbitResult.Err(OrbitFailure.InvalidInput("muStar must be in (0, 0.5], got $muStar"))
    }
    val oneMinusMu = 1.0 - muStar
    fun dOmegaDx(x: Double): Double {
      val d1 = x + muStar
      val d2 = x - oneMinusMu
      return x - oneMinusMu * d1 / abs(d1 * d1 * d1) - muStar * d2 / abs(d2 * d2 * d2)
    }
    val rootCfg = ScalarRootConfig(xAbsTol = 1e-13, xRelTol = 1e-13, maxIterations = 200, maxEvaluations = 400)
    val eps = 1e-7 * max(cbrt(muStar / 3.0), 1e-6)

    // L1 in (-mu*, 1 - mu*)
    val l1x = when (val r = ScalarRootFinder.brent(::dOmegaDx, -muStar + eps, oneMinusMu - eps, rootCfg)) {
      is ScalarRootResult.Ok -> r.value.candidate.x
      is ScalarRootResult.Err -> return OrbitResult.Err(OrbitFailure.ConvergenceFailure("L1 solve failed: ${r.failure}"))
    }
    // L2 in (1 - mu*, 2.5)
    val l2x = when (val r = ScalarRootFinder.brent(::dOmegaDx, oneMinusMu + eps, 2.5, rootCfg)) {
      is ScalarRootResult.Ok -> r.value.candidate.x
      is ScalarRootResult.Err -> return OrbitResult.Err(OrbitFailure.ConvergenceFailure("L2 solve failed: ${r.failure}"))
    }
    // L3 in (-2.5, -mu*)
    val l3x = when (val r = ScalarRootFinder.brent(::dOmegaDx, -2.5, -muStar - eps, rootCfg)) {
      is ScalarRootResult.Ok -> r.value.candidate.x
      is ScalarRootResult.Err -> return OrbitResult.Err(OrbitFailure.ConvergenceFailure("L3 solve failed: ${r.failure}"))
    }
    val yEq = 0.5 * sqrt(3.0)
    return OrbitResult.Ok(
      Cr3bpLagrangePoints(
        muStar = muStar,
        l1 = Vec3(l1x, 0.0, 0.0),
        l2 = Vec3(l2x, 0.0, 0.0),
        l3 = Vec3(l3x, 0.0, 0.0),
        l4 = Vec3(0.5 - muStar, yEq, 0.0),
        l5 = Vec3(0.5 - muStar, -yEq, 0.0),
      ),
    )
  }

  /** Propagates a dimensionless CR3BP trajectory using adaptive Dormand–Prince 5(4) (non-symplectic). */
  fun propagateCr3bp(
    pos0Dim: Vec3,
    vel0Dim: Vec3,
    muStar: Double,
    tEndDim: Double,
    config: AdaptiveOdeConfig = AdaptiveOdeConfig(absTol = 1e-11, relTol = 1e-10, recordTrajectory = true),
  ): OrbitResult<Cr3bpTrajectoryResult> {
    if (!pos0Dim.isFinite() || !vel0Dim.isFinite() || !muStar.isFinite() || muStar <= 0.0 || muStar > 0.5 || !tEndDim.isFinite()) {
      return OrbitResult.Err(OrbitFailure.InvalidInput("Invalid CR3BP propagation inputs"))
    }
    var localAbort: OrbitFailure? = null
    val sys = OdeSystem { _, y, dy ->
      val p = Vec3(y[0], y[1], y[2])
      val v = Vec3(y[3], y[4], y[5])
      when (val a = cr3bpAcceleration(p, v, muStar)) {
        is OrbitResult.Ok -> {
          dy[0] = v.x; dy[1] = v.y; dy[2] = v.z
          dy[3] = a.value.x; dy[4] = a.value.y; dy[5] = a.value.z
        }
        is OrbitResult.Err -> {
          localAbort = a.failure
          dy.fill(Double.NaN)
        }
      }
    }
    val res = AdaptiveOdeSolver.solve(
      system = sys,
      t0 = 0.0,
      y0 = doubleArrayOf(pos0Dim.x, pos0Dim.y, pos0Dim.z, vel0Dim.x, vel0Dim.y, vel0Dim.z),
      tEnd = tEndDim,
      config = config.copy(recordTrajectory = true),
    )
    val ok = when (res) {
      is AnalysisResult.Ok -> res.value
      is AnalysisResult.Err -> {
        localAbort?.let { return OrbitResult.Err(it) }
        return OrbitResult.Err(OrbitFailure.NumericalFailure("CR3BP solve failed: ${res.failure}"))
      }
    }
    val traj = ok.trajectory!!
    val positions = mutableListOf<Vec3>()
    val velocities = mutableListOf<Vec3>()
    val jacobis = DoubleArray(traj.sampleCount)
    var maxErr = 0.0
    for (k in 0 until traj.sampleCount) {
      val st = traj.stateAt(k)
      val p = Vec3(st[0], st[1], st[2])
      val v = Vec3(st[3], st[4], st[5])
      positions.add(p)
      velocities.add(v)
      val cj = when (val r = cr3bpJacobiConstant(p, v, muStar)) {
        is OrbitResult.Ok -> r.value
        is OrbitResult.Err -> return r
      }
      jacobis[k] = cj
      maxErr = max(maxErr, abs(cj - jacobis[0]))
    }
    return OrbitResult.Ok(Cr3bpTrajectoryResult(traj.copyTimes(), positions, velocities, jacobis, maxErr, ok.stats))
  }

  /** Leading-order differential tidal acceleration `Δa_tidal = 2 G M R / d³` (m/s²) (G36). */
  fun tidalAccelerationGradient(
    primaryMassKg: Double,
    distanceM: Double,
    bodyRadiusM: Double,
    gConstant: Double = OrbitalConstants.G,
  ): OrbitResult<Double> {
    if (!primaryMassKg.isFinite() || primaryMassKg <= 0.0 || !distanceM.isFinite() || distanceM <= 0.0 || !bodyRadiusM.isFinite() || bodyRadiusM < 0.0) {
      return OrbitResult.Err(OrbitFailure.InvalidInput("Invalid tidal acceleration inputs"))
    }
    return OrbitResult.Ok((2.0 * gConstant * primaryMassKg * bodyRadiusM) / (distanceM * distanceM * distanceM))
  }

  /** Rigid-body Roche limit `d = R_p (2 ρ_p / ρ_s)^(1/3)` (m) (G37). */
  fun rocheLimitRigid(primaryRadiusM: Double, primaryDensityKgM3: Double, satelliteDensityKgM3: Double): OrbitResult<Double> {
    if (!primaryRadiusM.isFinite() || primaryRadiusM <= 0.0 || !primaryDensityKgM3.isFinite() || primaryDensityKgM3 <= 0.0 || !satelliteDensityKgM3.isFinite() || satelliteDensityKgM3 <= 0.0) {
      return OrbitResult.Err(OrbitFailure.InvalidInput("Positive radius and densities required"))
    }
    return OrbitResult.Ok(primaryRadiusM * cbrt((2.0 * primaryDensityKgM3) / satelliteDensityKgM3))
  }

  /** Fluid-body Roche limit `d ≈ 2.44 R_p (ρ_p / ρ_s)^(1/3)` (m) (G37). */
  fun rocheLimitFluid(primaryRadiusM: Double, primaryDensityKgM3: Double, satelliteDensityKgM3: Double): OrbitResult<Double> {
    if (!primaryRadiusM.isFinite() || primaryRadiusM <= 0.0 || !primaryDensityKgM3.isFinite() || primaryDensityKgM3 <= 0.0 || !satelliteDensityKgM3.isFinite() || satelliteDensityKgM3 <= 0.0) {
      return OrbitResult.Err(OrbitFailure.InvalidInput("Positive radius and densities required"))
    }
    return OrbitResult.Ok(2.44 * primaryRadiusM * cbrt(primaryDensityKgM3 / satelliteDensityKgM3))
  }

  /** Approximate Hill sphere radius at periapsis: `r_H = a (1 - e) (m / (3 M))^(1/3)` (m) (G38). */
  fun hillSphereRadius(
    semiMajorAxisM: Double,
    eccentricity: Double,
    primaryMassKg: Double,
    secondaryMassKg: Double,
  ): OrbitResult<Double> {
    if (!semiMajorAxisM.isFinite() || semiMajorAxisM <= 0.0 || !eccentricity.isFinite() || eccentricity !in 0.0..<1.0 ||
      !primaryMassKg.isFinite() || primaryMassKg <= 0.0 || !secondaryMassKg.isFinite() || secondaryMassKg <= 0.0
    ) {
      return OrbitResult.Err(OrbitFailure.InvalidInput("Invalid Hill sphere inputs"))
    }
    return OrbitResult.Ok(semiMajorAxisM * (1.0 - eccentricity) * cbrt(secondaryMassKg / (3.0 * primaryMassKg)))
  }

  /**
   * First-order secular `J₂` precession rates `(dΩ/dt, dω/dt, ΔdM/dt)` in rad/s (G45).
   * Predicts westward nodal regression for prograde orbits and zero apsidal drift at critical
   * inclination `cos²i = 1/5` (`≈ 63.43°`).
   */
  fun j2SecularRates(
    semiMajorAxisM: Double,
    eccentricity: Double,
    inclinationRad: Double,
    mu: Double = OrbitalConstants.GM_EARTH,
    equatorialRadiusM: Double = OrbitalConstants.EARTH_EQUATORIAL_RADIUS_M,
    j2: Double = OrbitalConstants.EARTH_J2,
  ): OrbitResult<J2SecularRates> {
    if (!semiMajorAxisM.isFinite() || semiMajorAxisM <= 0.0 || !eccentricity.isFinite() || eccentricity !in 0.0..<1.0 ||
      !inclinationRad.isFinite() || !mu.isFinite() || mu <= 0.0 || !equatorialRadiusM.isFinite() || equatorialRadiusM <= 0.0 || !j2.isFinite()
    ) {
      return OrbitResult.Err(OrbitFailure.InvalidInput("Invalid J2 secular rate inputs"))
    }
    val oneMinusE2 = 1.0 - eccentricity * eccentricity
    val p = semiMajorAxisM * oneMinusE2
    val n = sqrt(mu / (semiMajorAxisM * semiMajorAxisM * semiMajorAxisM))
    val reOverP = equatorialRadiusM / p
    val factor = 0.75 * j2 * reOverP * reOverP * n
    val cosI = cos(inclinationRad)
    val cos2I = cosI * cosI
    return OrbitResult.Ok(
      J2SecularRates(
        raanDotRadPerS = -2.0 * factor * cosI,
        argPeriapsisDotRadPerS = factor * (5.0 * cos2I - 1.0),
        meanAnomalyPerturbationDotRadPerS = factor * sqrt(oneMinusE2) * (3.0 * cos2I - 1.0),
      ),
    )
  }

  // ---------------------------------------------------------------------------
  // Internal helpers
  // ---------------------------------------------------------------------------

  private fun detectCloseEncounters(
    timeS: Double,
    bodies: List<CelestialBody>,
    config: GravityConfig,
  ): List<CloseEncounterEvent> {
    if (config.closeEncounterAbsDistanceM == 0.0 && config.closeEncounterMinRadiusFactor == 0.0) return emptyList()
    val events = mutableListOf<CloseEncounterEvent>()
    for (i in bodies.indices) {
      for (j in i + 1 until bodies.size) {
        val bi = bodies[i]; val bj = bodies[j]
        val radiusThresh = config.closeEncounterMinRadiusFactor * (bi.radiusM + bj.radiusM)
        val thresh = max(config.closeEncounterAbsDistanceM, radiusThresh)
        if (thresh <= 0.0) continue
        val dist = bi.positionM.distanceTo(bj.positionM)
        if (dist < thresh) {
          events.add(CloseEncounterEvent(timeS, bi.id, bj.id, dist, thresh))
        }
      }
    }
    return events
  }

  private fun buildConservationDiagnostics(
    snapshots: List<NBodySnapshot>,
    conservative: Boolean,
  ): ConservationDiagnostics {
    val first = snapshots.first()
    val last = snapshots.last()
    val e0 = if (conservative) first.totalEnergyJ else null
    val eEnd = if (conservative) last.totalEnergyJ else null
    var maxAbsE: Double? = if (e0 != null) 0.0 else null
    var maxRelE: Double? = if (e0 != null) 0.0 else null
    var maxPErr = 0.0
    var maxLErr = 0.0

    for (s in snapshots) {
      if (e0 != null && s.totalEnergyJ != null) {
        val err = abs(s.totalEnergyJ - e0)
        maxAbsE = max(maxAbsE ?: 0.0, err)
        val rel = if (abs(e0) > 0.0) err / abs(e0) else err
        maxRelE = max(maxRelE ?: 0.0, rel)
      }
      maxPErr = max(maxPErr, (s.linearMomentumKgMPerS - first.linearMomentumKgMPerS).magnitude())
      maxLErr = max(maxLErr, (s.angularMomentumKgM2PerS - first.angularMomentumKgM2PerS).magnitude())
    }
    return ConservationDiagnostics(
      isPotentialExact = conservative && e0 != null,
      initialTotalEnergyJ = e0,
      finalTotalEnergyJ = eEnd,
      maxAbsEnergyErrorJ = maxAbsE,
      maxRelEnergyError = maxRelE,
      initialLinearMomentum = first.linearMomentumKgMPerS,
      finalLinearMomentum = last.linearMomentumKgMPerS,
      maxLinearMomentumErrorKgMPerS = maxPErr,
      initialAngularMomentum = first.angularMomentumKgM2PerS,
      finalAngularMomentum = last.angularMomentumKgM2PerS,
      maxAngularMomentumErrorKgM2PerS = maxLErr,
    )
  }

  private fun stateDistance(a: List<CelestialBody>, b: List<CelestialBody>): Double {
    var sumSq = 0.0
    for (i in a.indices) {
      val dr = a[i].positionM - b[i].positionM
      sumSq += dr.magnitudeSquared()
    }
    return sqrt(sumSq)
  }
}
