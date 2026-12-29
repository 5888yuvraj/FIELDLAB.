package com.example.physics.mechanics

import com.example.physics.foundations.PhysicalConstants
import com.example.physics.math.MathTolerances
import com.example.physics.math.Quadrature
import com.example.physics.math.QuadratureResult
import com.example.physics.math.Vec3

/**
 * Typed failure taxonomy for the FIELDLAB Classical Mechanics engine (EF-6A).
 *
 * All quantities use coherent **SI units** unless a method explicitly documents another convention:
 * length `m`, time `s`, mass `kg`, angle `rad`, velocity `m/s`, acceleration `m/s²`,
 * force `N`, momentum `kg·m/s`, impulse `N·s`, energy/work `J`, power `W`,
 * torque `N·m`, inertia `kg·m²`, angular velocity `rad/s`, angular acceleration `rad/s²`.
 */
sealed interface MechanicsFailure {
  data class InvalidInput(val detail: String) : MechanicsFailure
  data class NonFiniteInput(val detail: String) : MechanicsFailure
  data class NonFiniteOutput(val detail: String) : MechanicsFailure
  data class PhysicalConstraintViolation(val detail: String) : MechanicsFailure
  data class DegenerateGeometry(val detail: String) : MechanicsFailure
  data class NumericalFailure(val detail: String) : MechanicsFailure
}

/** Shared result wrapper for validated mechanics computations. */
sealed interface MechanicsResult<out T> {
  data class Ok<T>(val value: T) : MechanicsResult<T>
  data class Err(val failure: MechanicsFailure) : MechanicsResult<Nothing>
}

/** Marks whether a mechanics result comes from an exact closed-form expression or numerical approximation. */
enum class SolutionOrigin {
  EXACT_ANALYTICAL,
  NUMERICAL_APPROXIMATION,
}

/** Standard SI unit reference strings for mechanics quantities. */
object MechanicsUnits {
  const val LENGTH = "m"
  const val TIME = "s"
  const val MASS = "kg"
  const val ANGLE = "rad"
  const val VELOCITY = "m/s"
  const val ACCELERATION = "m/s^2"
  const val FORCE = "N"
  const val MOMENTUM = "kg*m/s"
  const val IMPULSE = "N*s"
  const val ENERGY = "J"
  const val POWER = "W"
  const val TORQUE = "N*m"
  const val INERTIA = "kg*m^2"
  const val ANGULAR_VELOCITY = "rad/s"
  const val ANGULAR_ACCELERATION = "rad/s^2"
  const val ANGULAR_MOMENTUM = "kg*m^2/s"
  const val DEFAULT_GRAVITY_M_S2: Double = PhysicalConstants.STANDARD_GRAVITY_G0
}

/**
 * Immutable 3D point-particle state `(t, r, v)` with mass `m > 0` in SI units.
 *
 * Right-handed Cartesian convention: `+X` right, `+Y` up (unless caller specifies otherwise), `+Z` out.
 */
data class ParticleState(
  val id: String = "particle",
  val massKg: Double,
  val positionM: Vec3,
  val velocityMPerS: Vec3,
  val timeS: Double = 0.0,
) {
  init {
    MathTolerances.requirePositive(massKg, "massKg")
    require(positionM.isFinite()) { "positionM must be finite" }
    require(velocityMPerS.isFinite()) { "velocityMPerS must be finite" }
    MathTolerances.requireFinite(timeS, "timeS")
  }

  /** Linear momentum `p = m v` (kg·m/s). */
  val momentumKgMPerS: Vec3 get() = velocityMPerS * massKg

  /** Speed `|v|` (m/s). */
  val speedMPerS: Double get() = velocityMPerS.magnitude()

  /** Translational kinetic energy `K = ½ m |v|²` (J). */
  val kineticEnergyJ: Double
    get() {
      val v = speedMPerS
      return 0.5 * massKg * v * v
    }

  /** Orbital angular momentum about [originM]: `L = (r - r₀) × p` (kg·m²/s). */
  fun angularMomentumAbout(originM: Vec3 = Vec3.ZERO): Vec3 =
    (positionM - originM).cross(momentumKgMPerS)
}

/** Named force contribution acting on a body (used for free-body analysis, M21–M24). */
data class ForceContribution(
  val label: String,
  val vectorN: Vec3,
  val isConservative: Boolean = false,
) {
  init {
    require(vectorN.isFinite()) { "Force vector '$label' must be finite" }
  }
}

/** Immutable collection of point particles representing a multi-body system (M50–M58). */
data class ParticleSystem(val particles: List<ParticleState>) {
  init {
    require(particles.isNotEmpty()) { "ParticleSystem must contain at least one particle" }
  }

  val totalMassKg: Double get() = particles.sumOf { it.massKg }
  val totalMomentumKgMPerS: Vec3 get() = particles.fold(Vec3.ZERO) { acc, p -> acc + p.momentumKgMPerS }
  val totalKineticEnergyJ: Double get() = particles.sumOf { it.kineticEnergyJ }
}

/** Centre-of-mass kinematics and König kinetic-energy decomposition (M58). */
data class CentreOfMassResult(
  val totalMassKg: Double,
  val positionM: Vec3,
  val velocityMPerS: Vec3,
  val totalMomentumKgMPerS: Vec3,
  val comFrameParticles: List<ParticleState>,
  val translationalKineticEnergyJ: Double,
  val internalKineticEnergyJ: Double,
  val totalKineticEnergyJ: Double,
  val konigResidualJ: Double,
)

/** Momentum, impulse, and centre-of-mass calculations (M50–M52, M58). */
object MomentumAndCom {
  /** Linear momentum `p = m v` (kg·m/s). */
  fun linearMomentum(massKg: Double, velocityMPerS: Vec3): MechanicsResult<Vec3> {
    if (!massKg.isFinite() || massKg <= 0.0 || !velocityMPerS.isFinite()) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("massKg must be > 0 and velocity finite"))
    }
    return MechanicsResult.Ok(velocityMPerS * massKg)
  }

  /** Constant-force impulse `J = F Δt` (N·s). */
  fun impulseConstantForce(forceN: Vec3, durationS: Double): MechanicsResult<Vec3> {
    if (!forceN.isFinite() || !durationS.isFinite() || durationS < 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("forceN must be finite and durationS >= 0"))
    }
    return MechanicsResult.Ok(forceN * durationS)
  }

  /** Variable-force impulse `J = ∫_{t1}^{t2} F(t) dt` (N·s) via adaptive Simpson quadrature. */
  fun impulseVariableForce(
    tStartS: Double,
    tEndS: Double,
    forceAtTime: (t: Double) -> Vec3,
    absTol: Double = 1e-10,
    relTol: Double = 1e-9,
  ): MechanicsResult<Vec3> {
    if (!tStartS.isFinite() || !tEndS.isFinite()) {
      return MechanicsResult.Err(MechanicsFailure.NonFiniteInput("Time bounds must be finite"))
    }
    fun integrateComponent(sel: (Vec3) -> Double): MechanicsResult<Double> {
      return when (
        val r = Quadrature.adaptiveSimpson({ t -> sel(forceAtTime(t)) }, tStartS, tEndS, absTol, relTol)
      ) {
        is QuadratureResult.Succeeded -> MechanicsResult.Ok(r.value)
        is QuadratureResult.Failed -> MechanicsResult.Err(MechanicsFailure.NumericalFailure("Impulse quadrature failed: ${r.failure}"))
      }
    }
    val jx = when (val r = integrateComponent { it.x }) { is MechanicsResult.Ok -> r.value; is MechanicsResult.Err -> return r }
    val jy = when (val r = integrateComponent { it.y }) { is MechanicsResult.Ok -> r.value; is MechanicsResult.Err -> return r }
    val jz = when (val r = integrateComponent { it.z }) { is MechanicsResult.Ok -> r.value; is MechanicsResult.Err -> return r }
    return MechanicsResult.Ok(Vec3(jx, jy, jz))
  }

  /** Average force `F_avg = J / Δt` (N). */
  fun averageForce(impulseNs: Vec3, durationS: Double): MechanicsResult<Vec3> {
    if (!impulseNs.isFinite() || !durationS.isFinite() || durationS <= 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("impulseNs must be finite and durationS > 0"))
    }
    return MechanicsResult.Ok(impulseNs / durationS)
  }

  /**
   * Computes centre-of-mass position, velocity, COM-frame transformed particles, and verifies
   * König's theorem: `K_total = ½ M |v_cm|² + K_internal`.
   */
  fun computeCentreOfMass(system: ParticleSystem): MechanicsResult<CentreOfMassResult> {
    val totalMass = system.totalMassKg
    if (!totalMass.isFinite() || totalMass <= 0.0) {
      return MechanicsResult.Err(MechanicsFailure.InvalidInput("Total mass must be finite and positive"))
    }
    var rSum = Vec3.ZERO
    var pSum = Vec3.ZERO
    for (p in system.particles) {
      rSum += p.positionM * p.massKg
      pSum += p.momentumKgMPerS
    }
    val rCom = rSum / totalMass
    val vCom = pSum / totalMass
    if (!rCom.isFinite() || !vCom.isFinite()) {
      return MechanicsResult.Err(MechanicsFailure.NonFiniteOutput("COM position or velocity overflowed"))
    }
    val comParticles = system.particles.map { p ->
      p.copy(positionM = p.positionM - rCom, velocityMPerS = p.velocityMPerS - vCom)
    }
    val vComMag = vCom.magnitude()
    val kTrans = 0.5 * totalMass * vComMag * vComMag
    val kInternal = comParticles.sumOf { it.kineticEnergyJ }
    val kTotal = system.totalKineticEnergyJ
    return MechanicsResult.Ok(
      CentreOfMassResult(
        totalMassKg = totalMass,
        positionM = rCom,
        velocityMPerS = vCom,
        totalMomentumKgMPerS = pSum,
        comFrameParticles = comParticles,
        translationalKineticEnergyJ = kTrans,
        internalKineticEnergyJ = kInternal,
        totalKineticEnergyJ = kTotal,
        konigResidualJ = kTotal - (kTrans + kInternal),
      ),
    )
  }
}
