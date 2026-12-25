package com.example.physics

import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** Coulomb's constant in SI units (N·m²/C²). */
const val COULOMB_K = 8.9875517923e9

/** Default softening radius in meters to avoid Coulomb singularities. */
const val DEFAULT_SOFTENING_EPSILON = 0.08

/** Fixed outer physics timestep: 1/240 s. */
const val FIXED_DT = 1.0 / 240.0

/** Maximum allowed magnetic cyclotron phase rotation per internal substep (radians). */
const val MAX_MAGNETIC_PHASE_STEP = 0.1

/** Hard cap on internal magnetic substeps per outer step to keep runtime bounded. */
const val MAX_INTERNAL_SUBSTEPS = 256

/** Maximum number of dynamic particles allowed simultaneously. */
const val MAX_PARTICLES = 128

enum class IntegratorType(val label: String, val shortLabel: String) {
  BORIS("Boris Pusher", "BORIS"),
  RK4("Runge-Kutta 4", "RK4"),
}

enum class PresetId(val displayName: String) {
  CYCLOTRON_ORBIT("Cyclotron Orbit"),
  VELOCITY_SELECTOR("Velocity Selector"),
  ELECTRIC_DIPOLE_SLINGSHOT("Dipole Slingshot"),
}

enum class InteractionTool(val shortLabel: String) {
  SELECT_MOVE("Select"),
  LAUNCH_PARTICLE("Launch"),
  PLACE_POS_CHARGE("+Q"),
  PLACE_NEG_CHARGE("-Q"),
  DRAW_E_FIELD("E-Zone"),
  DRAW_B_FIELD("B-Zone"),
  DELETE("Delete"),
}

data class Vec2(val x: Double, val y: Double) {
  fun magnitude(): Double = hypot(x, y)
  fun isFinite(): Boolean = x.isFinite() && y.isFinite()
}

/**
 * Combined electromagnetic field sample at a world coordinate (meters).
 * Units: Ex/Ey in V/m, Bz in T (+out of screen, -into screen), potential in V.
 */
data class FieldSample(
  val ex: Double,
  val ey: Double,
  val bz: Double,
  val potential: Double,
) {
  val electricMagnitude: Double get() = hypot(ex, ey)
  fun isFinite(): Boolean = ex.isFinite() && ey.isFinite() && bz.isFinite() && potential.isFinite()

  companion object {
    val ZERO = FieldSample(0.0, 0.0, 0.0, 0.0)
  }
}

data class PointCharge(
  val id: String,
  val x: Double,
  val y: Double,
  val q: Double,
) {
  fun isValid(): Boolean = x.isFinite() && y.isFinite() && q.isFinite()
}

/**
 * Axis-aligned rectangular region generating a uniform electric field via superposition.
 *
 * Boundary & potential note: A discontinuous piecewise-constant rectangular E-field has
 * nonzero curl along its edges, so it does NOT possess a globally conservative scalar potential.
 * Inside the region, [PhysicsEngine.computeFieldAt] adds a local linear reference approximation
 * `V_local = -(Ex * (x - cx) + Ey * (y - cy))` anchored at the region center `(cx, cy)`.
 * Outside the region boundary, both the field contribution and local potential term are zero.
 */
data class UniformElectricFieldRegion(
  val id: String,
  val x: Double,
  val y: Double,
  val width: Double,
  val height: Double,
  val ex: Double,
  val ey: Double,
) {
  val left: Double get() = min(x, x + width)
  val right: Double get() = max(x, x + width)
  val bottom: Double get() = min(y, y + height)
  val top: Double get() = max(y, y + height)
  val centerX: Double get() = 0.5 * (left + right)
  val centerY: Double get() = 0.5 * (bottom + top)

  fun contains(px: Double, py: Double): Boolean =
    px in left..right && py in bottom..top

  fun normalized(): UniformElectricFieldRegion = copy(
    x = left,
    y = bottom,
    width = right - left,
    height = top - bottom,
  )

  fun isValid(): Boolean =
    x.isFinite() && y.isFinite() && width.isFinite() && height.isFinite() &&
      ex.isFinite() && ey.isFinite()
}

/**
 * Axis-aligned rectangular region generating a uniform magnetic field along +Z/-Z.
 * Positive Bz points out of the screen (+z); negative Bz points into the screen (-z).
 * Overlapping regions combine via linear superposition.
 */
data class UniformMagneticFieldRegion(
  val id: String,
  val x: Double,
  val y: Double,
  val width: Double,
  val height: Double,
  val bz: Double,
) {
  val left: Double get() = min(x, x + width)
  val right: Double get() = max(x, x + width)
  val bottom: Double get() = min(y, y + height)
  val top: Double get() = max(y, y + height)
  val centerX: Double get() = 0.5 * (left + right)
  val centerY: Double get() = 0.5 * (bottom + top)

  fun contains(px: Double, py: Double): Boolean =
    px in left..right && py in bottom..top

  fun normalized(): UniformMagneticFieldRegion = copy(
    x = left,
    y = bottom,
    width = right - left,
    height = top - bottom,
  )

  fun isValid(): Boolean =
    x.isFinite() && y.isFinite() && width.isFinite() && height.isFinite() && bz.isFinite()
}

/**
 * Zero-allocation bounded circular buffer storing particle trail coordinates in world meters.
 */
class TrailBuffer(capacity: Int = 480) {
  private var maxCap: Int = capacity.coerceIn(1, 2000)
  private var xs: DoubleArray = DoubleArray(maxCap)
  private var ys: DoubleArray = DoubleArray(maxCap)
  private var head: Int = 0
  private var count: Int = 0

  val size: Int get() = count
  val capacity: Int get() = maxCap

  fun add(x: Double, y: Double) {
    if (!x.isFinite() || !y.isFinite()) return
    val idx = (head + count) % maxCap
    if (count < maxCap) {
      xs[idx] = x
      ys[idx] = y
      count++
    } else {
      xs[head] = x
      ys[head] = y
      head = (head + 1) % maxCap
    }
  }

  fun clear() {
    head = 0
    count = 0
  }

  fun resize(newCapacity: Int) {
    val target = newCapacity.coerceIn(1, 2000)
    if (target == maxCap) return
    val newXs = DoubleArray(target)
    val newYs = DoubleArray(target)
    val keep = min(count, target)
    val startOffset = count - keep
    for (i in 0 until keep) {
      val oldIdx = (head + startOffset + i) % maxCap
      newXs[i] = xs[oldIdx]
      newYs[i] = ys[oldIdx]
    }
    xs = newXs
    ys = newYs
    maxCap = target
    head = 0
    count = keep
  }

  /** Oldest-to-newest coordinate access without allocations. */
  fun xAt(logicalIndex: Int): Double = xs[(head + logicalIndex) % maxCap]
  fun yAt(logicalIndex: Int): Double = ys[(head + logicalIndex) % maxCap]

  fun toList(): List<Vec2> = List(count) { i -> Vec2(xAt(i), yAt(i)) }
}

/**
 * Dynamic charged particle evolved by the Lorentz force.
 * Units: x,y (m), vx,vy (m/s), q (C), m (kg > 0).
 */
class DynamicParticle(
  val id: String,
  var x: Double,
  var y: Double,
  var vx: Double,
  var vy: Double,
  val q: Double,
  val m: Double,
  val colorArgb: Long,
  var active: Boolean = true,
  trailCapacity: Int = 480,
) {
  val trail: TrailBuffer = TrailBuffer(trailCapacity)

  init {
    if (isValidState()) {
      trail.add(x, y)
    } else {
      active = false
    }
  }

  fun speed(): Double = hypot(vx, vy)

  fun kineticEnergy(): Double = if (m.isFinite() && m > 0.0 && vx.isFinite() && vy.isFinite()) {
    0.5 * m * (vx * vx + vy * vy)
  } else {
    0.0
  }

  fun isValidParameters(): Boolean = q.isFinite() && m.isFinite() && m > 0.0

  fun isValidState(): Boolean =
    isValidParameters() && x.isFinite() && y.isFinite() && vx.isFinite() && vy.isFinite()
}

data class ForceEvaluation(
  val fx: Double,
  val fy: Double,
  val ax: Double,
  val ay: Double,
  val field: FieldSample,
)

data class SimulationSnapshot(
  val simulationTime: Double,
  val stepCount: Long,
  val activeParticleCount: Int,
  val totalObjectCount: Int,
  val selectedParticleId: String?,
  val selectedParticleKE: Double?,
  val selectedParticleSpeed: Double?,
  val selectedParticleCharge: Double?,
  val selectedObjectLabel: String?,
  val integrator: IntegratorType,
  val lastSubstepsMax: Int,
  val totalKineticEnergy: Double,
)
