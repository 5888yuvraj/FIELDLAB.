package com.example.physics

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Pure, deterministic 2D electromagnetism simulation engine in SI units.
 *
 * Zero React, Android, or rendering dependencies. Ready for future background worker isolation.
 *
 * Conventions:
 * - Right-handed 2D plane: +X right, +Y up, +Z out of screen.
 * - Magnetic field B = (0, 0, Bz): positive Bz points out of screen, negative Bz into screen.
 * - 2D Lorentz force: F = q * (E + v x B) = (q * (Ex + vy * Bz), q * (Ey - vx * Bz)).
 */
class PhysicsEngine(
  softeningEpsilon: Double = DEFAULT_SOFTENING_EPSILON,
  var integratorType: IntegratorType = IntegratorType.BORIS,
  maxTrailLength: Int = 480,
) {
  var softeningEpsilon: Double = validateEpsilon(softeningEpsilon)
    set(value) {
      field = validateEpsilon(value)
    }

  var maxTrailLength: Int = maxTrailLength.coerceIn(10, 2000)
    set(value) {
      val clamped = value.coerceIn(10, 2000)
      field = clamped
      for (p in particlesInternal) {
        p.trail.resize(clamped)
      }
    }

  private val pointChargesInternal = mutableListOf<PointCharge>()
  private val electricRegionsInternal = mutableListOf<UniformElectricFieldRegion>()
  private val magneticRegionsInternal = mutableListOf<UniformMagneticFieldRegion>()
  private val particlesInternal = mutableListOf<DynamicParticle>()

  val pointCharges: List<PointCharge> get() = pointChargesInternal
  val electricFieldRegions: List<UniformElectricFieldRegion> get() = electricRegionsInternal
  val magneticFieldRegions: List<UniformMagneticFieldRegion> get() = magneticRegionsInternal
  val particles: List<DynamicParticle> get() = particlesInternal

  var simulationTime: Double = 0.0
    private set

  var stepCount: Long = 0L
    private set

  var lastMaxSubsteps: Int = 1
    private set

  private var idCounter: Int = 1

  /** Optional instrumentation hook mainly useful for verifying RK4 stage evaluations in tests. */
  var derivativeEvaluationCount: Long = 0L
    private set

  fun resetDerivativeCounter() {
    derivativeEvaluationCount = 0L
  }

  fun nextId(prefix: String): String = "${prefix}_${idCounter++}"

  // region Scene Mutation

  fun clearAll() {
    pointChargesInternal.clear()
    electricRegionsInternal.clear()
    magneticRegionsInternal.clear()
    particlesInternal.clear()
    simulationTime = 0.0
    stepCount = 0L
    lastMaxSubsteps = 1
    derivativeEvaluationCount = 0L
  }

  fun addPointCharge(charge: PointCharge): Boolean {
    if (!charge.isValid()) return false
    pointChargesInternal.add(charge)
    return true
  }

  fun addElectricFieldRegion(region: UniformElectricFieldRegion): Boolean {
    if (!region.isValid()) return false
    val norm = region.normalized()
    if (norm.width <= 0.0 || norm.height <= 0.0) return false
    electricRegionsInternal.add(norm)
    return true
  }

  fun addMagneticFieldRegion(region: UniformMagneticFieldRegion): Boolean {
    if (!region.isValid()) return false
    val norm = region.normalized()
    if (norm.width <= 0.0 || norm.height <= 0.0) return false
    magneticRegionsInternal.add(norm)
    return true
  }

  fun addParticle(particle: DynamicParticle): Boolean {
    if (!particle.isValidState()) return false
    if (particlesInternal.size >= MAX_PARTICLES) return false
    particle.trail.resize(maxTrailLength)
    particlesInternal.add(particle)
    return true
  }

  fun movePointCharge(id: String, newX: Double, newY: Double): Boolean {
    if (!newX.isFinite() || !newY.isFinite()) return false
    val idx = pointChargesInternal.indexOfFirst { it.id == id }
    if (idx < 0) return false
    pointChargesInternal[idx] = pointChargesInternal[idx].copy(x = newX, y = newY)
    return true
  }

  fun moveElectricFieldRegion(id: String, newX: Double, newY: Double): Boolean {
    if (!newX.isFinite() || !newY.isFinite()) return false
    val idx = electricRegionsInternal.indexOfFirst { it.id == id }
    if (idx < 0) return false
    electricRegionsInternal[idx] = electricRegionsInternal[idx].copy(x = newX, y = newY)
    return true
  }

  fun moveMagneticFieldRegion(id: String, newX: Double, newY: Double): Boolean {
    if (!newX.isFinite() || !newY.isFinite()) return false
    val idx = magneticRegionsInternal.indexOfFirst { it.id == id }
    if (idx < 0) return false
    magneticRegionsInternal[idx] = magneticRegionsInternal[idx].copy(x = newX, y = newY)
    return true
  }

  fun moveParticle(id: String, newX: Double, newY: Double, clearTrail: Boolean = false): Boolean {
    if (!newX.isFinite() || !newY.isFinite()) return false
    val p = particlesInternal.firstOrNull { it.id == id } ?: return false
    p.x = newX
    p.y = newY
    if (clearTrail) {
      p.trail.clear()
      p.trail.add(newX, newY)
    }
    return true
  }

  fun removeParticle(id: String): Boolean = particlesInternal.removeAll { it.id == id }

  fun removeObjectById(id: String): Boolean {
    if (particlesInternal.removeAll { it.id == id }) return true
    if (pointChargesInternal.removeAll { it.id == id }) return true
    if (electricRegionsInternal.removeAll { it.id == id }) return true
    if (magneticRegionsInternal.removeAll { it.id == id }) return true
    return false
  }

  fun clearTrails() {
    for (p in particlesInternal) {
      p.trail.clear()
      if (p.active && p.isValidState()) {
        p.trail.add(p.x, p.y)
      }
    }
  }

  fun totalObjectCount(): Int =
    pointChargesInternal.size +
      electricRegionsInternal.size +
      magneticRegionsInternal.size +
      particlesInternal.size

  fun activeParticleCount(): Int = particlesInternal.count { it.active }

  fun totalKineticEnergy(): Double =
    particlesInternal.sumOf { if (it.active) it.kineticEnergy() else 0.0 }

  // endregion

  // region Field & Force Evaluation

  /**
   * Computes superposed electromagnetic field and softened potential at `(x, y)`.
   *
   * Note on rectangular uniform E-field regions: because a discontinuous field box is not
   * globally conservative, only a local linear reference term anchored at each region's center
   * is added while `(x, y)` lies inside that region.
   */
  fun computeFieldAt(x: Double, y: Double): FieldSample {
    if (!x.isFinite() || !y.isFinite()) return FieldSample.ZERO

    var ex = 0.0
    var ey = 0.0
    var bz = 0.0
    var potential = 0.0

    val eps2 = softeningEpsilon * softeningEpsilon

    for (i in pointChargesInternal.indices) {
      val c = pointChargesInternal[i]
      if (!c.isValid()) continue
      val dx = x - c.x
      val dy = y - c.y
      val r2 = dx * dx + dy * dy
      val soft2 = r2 + eps2
      val softSqrt = sqrt(soft2)
      if (softSqrt <= 0.0 || !softSqrt.isFinite()) continue
      val kq = COULOMB_K * c.q
      val invSoft3 = 1.0 / (soft2 * softSqrt)
      ex += kq * dx * invSoft3
      ey += kq * dy * invSoft3
      potential += kq / softSqrt
    }

    for (i in electricRegionsInternal.indices) {
      val r = electricRegionsInternal[i]
      if (!r.isValid()) continue
      if (r.contains(x, y)) {
        ex += r.ex
        ey += r.ey
        // Documented local linear potential approximation referenced to the region center.
        potential += -(r.ex * (x - r.centerX) + r.ey * (y - r.centerY))
      }
    }

    for (i in magneticRegionsInternal.indices) {
      val r = magneticRegionsInternal[i]
      if (!r.isValid()) continue
      if (r.contains(x, y)) {
        bz += r.bz
      }
    }

    return if (ex.isFinite() && ey.isFinite() && bz.isFinite() && potential.isFinite()) {
      FieldSample(ex = ex, ey = ey, bz = bz, potential = potential)
    } else {
      FieldSample.ZERO
    }
  }

  /**
   * 2D Lorentz force:
   * Fx = q * (Ex + vy * Bz)
   * Fy = q * (Ey - vx * Bz)
   */
  fun computeLorentzForce(q: Double, vx: Double, vy: Double, field: FieldSample): Vec2 {
    if (!q.isFinite() || !vx.isFinite() || !vy.isFinite() || !field.isFinite()) {
      return Vec2(0.0, 0.0)
    }
    val fx = q * (field.ex + vy * field.bz)
    val fy = q * (field.ey - vx * field.bz)
    return if (fx.isFinite() && fy.isFinite()) Vec2(fx, fy) else Vec2(0.0, 0.0)
  }

  fun computeNetForce(particle: DynamicParticle): Vec2 {
    if (!particle.isValidState()) return Vec2(0.0, 0.0)
    return computeLorentzForce(
      q = particle.q,
      vx = particle.vx,
      vy = particle.vy,
      field = computeFieldAt(particle.x, particle.y),
    )
  }

  fun computeAcceleration(particle: DynamicParticle): Vec2 {
    if (!particle.isValidState()) return Vec2(0.0, 0.0)
    val f = computeNetForce(particle)
    val ax = f.x / particle.m
    val ay = f.y / particle.m
    return if (ax.isFinite() && ay.isFinite()) Vec2(ax, ay) else Vec2(0.0, 0.0)
  }

  fun computeKineticEnergy(particle: DynamicParticle): Double = particle.kineticEnergy()

  fun computeElectricPotentialAt(x: Double, y: Double): Double = computeFieldAt(x, y).potential

  fun computeFieldMagnitude(ex: Double, ey: Double): Double =
    if (ex.isFinite() && ey.isFinite()) hypot(ex, ey) else 0.0

  fun computeForceAndField(particle: DynamicParticle): ForceEvaluation {
    if (!particle.isValidState()) {
      return ForceEvaluation(0.0, 0.0, 0.0, 0.0, FieldSample.ZERO)
    }
    val field = computeFieldAt(particle.x, particle.y)
    val force = computeLorentzForce(particle.q, particle.vx, particle.vy, field)
    val ax = force.x / particle.m
    val ay = force.y / particle.m
    return if (ax.isFinite() && ay.isFinite()) {
      ForceEvaluation(force.x, force.y, ax, ay, field)
    } else {
      ForceEvaluation(0.0, 0.0, 0.0, 0.0, field)
    }
  }

  // endregion

  // region Numerical Integration

  /**
   * Advances all active particles deterministically by outer timestep [dt] (seconds).
   * Automatically subdivides each particle step so magnetic phase advance
   * `omega * dtSub <= 0.1` radians.
   */
  fun step(dt: Double = FIXED_DT) {
    if (!dt.isFinite() || dt <= 0.0) return

    var stepMaxSubsteps = 1

    for (i in particlesInternal.indices) {
      val p = particlesInternal[i]
      if (!p.active) continue
      if (!p.isValidState()) {
        p.active = false
        continue
      }

      val localField = computeFieldAt(p.x, p.y)
      val maxCandidateBz = estimateMaxBzAlongStep(p, localField.bz, dt)
      val omega = abs(p.q * maxCandidateBz / p.m)
      val requiredSubsteps = if (omega.isFinite() && omega * dt > MAX_MAGNETIC_PHASE_STEP) {
        ceil((omega * dt) / MAX_MAGNETIC_PHASE_STEP).toInt().coerceIn(1, MAX_INTERNAL_SUBSTEPS)
      } else {
        1
      }
      if (requiredSubsteps > stepMaxSubsteps) stepMaxSubsteps = requiredSubsteps

      val dtSub = dt / requiredSubsteps
      var valid = true
      for (s in 0 until requiredSubsteps) {
        valid = when (integratorType) {
          IntegratorType.BORIS -> integrateBorisSubstep(p, dtSub)
          IntegratorType.RK4 -> integrateRK4Substep(p, dtSub)
        }
        if (!valid) break
      }

      if (!valid || !p.isValidState()) {
        p.active = false
      } else {
        p.trail.add(p.x, p.y)
      }
    }

    lastMaxSubsteps = stepMaxSubsteps
    simulationTime += dt
    stepCount++
  }

  /**
   * Computes a conservative upper bound on |Bz| that a particle could encounter during [dt],
   * preventing large magnetic phase jumps when crossing into a strong B-field region boundary.
   */
  private fun estimateMaxBzAlongStep(p: DynamicParticle, localBz: Double, dt: Double): Double {
    var maxBz = abs(localBz)
    if (magneticRegionsInternal.isEmpty()) return maxBz
    val travelMargin = max(p.speed() * dt * 1.5, 0.02)
    val minX = p.x - travelMargin
    val maxX = p.x + travelMargin
    val minY = p.y - travelMargin
    val maxY = p.y + travelMargin

    var sumOverlapping = 0.0
    for (i in magneticRegionsInternal.indices) {
      val r = magneticRegionsInternal[i]
      if (!r.isValid()) continue
      val intersects = r.right >= minX && r.left <= maxX && r.top >= minY && r.bottom <= maxY
      if (intersects) {
        sumOverlapping += abs(r.bz)
      }
    }
    return max(maxBz, sumOverlapping)
  }

  /**
   * Boris pusher for 2D charged-particle motion in (Ex, Ey, Bz):
   * 1. First electric half-kick: v- = v_n + (q/m) * E * (dt/2)
   * 2. Exact magnetic rotation:  t = (q*Bz/m)*(dt/2), s = 2t/(1+t^2)
   *    v' = v- + v- x t;  v+ = v- + v' x s
   *    Preserves |v+| == |v-| identically (exact speed/KE conservation when E = 0).
   * 3. Second electric half-kick: v_{n+1} = v+ + (q/m) * E * (dt/2)
   * 4. Time-centered position update: x_{n+1} = x_n + 0.5 * (v_n + v_{n+1}) * dt
   *
   * Note: For uniform B with E = 0, the chord update `0.5 * (v_n + v_{n+1}) * dt`
   * places every state exactly on the analytical gyroradius circle `R = m*v/|q*Bz|`.
   */
  private fun integrateBorisSubstep(p: DynamicParticle, dt: Double): Boolean {
    val halfDt = 0.5 * dt
    val qOverM = p.q / p.m
    if (!qOverM.isFinite()) return false

    // Sample fields at the time-centered midpoint estimate for spatial accuracy.
    val midX = p.x + p.vx * halfDt
    val midY = p.y + p.vy * halfDt
    val field = computeFieldAt(midX, midY)
    if (!field.isFinite()) return false

    val halfKickX = qOverM * field.ex * halfDt
    val halfKickY = qOverM * field.ey * halfDt

    // 1. Electric half-kick
    val vMinusX = p.vx + halfKickX
    val vMinusY = p.vy + halfKickY

    // 2. Magnetic rotation (2D cross product v x (0, 0, tz) = (vy*tz, -vx*tz))
    val tz = qOverM * field.bz * halfDt
    val sz = (2.0 * tz) / (1.0 + tz * tz)

    val vPrimeX = vMinusX + vMinusY * tz
    val vPrimeY = vMinusY - vMinusX * tz

    val vPlusX = vMinusX + vPrimeY * sz
    val vPlusY = vMinusY - vPrimeX * sz

    // 3. Second electric half-kick
    val vNextX = vPlusX + halfKickX
    val vNextY = vPlusY + halfKickY

    // 4. Time-centered position update
    val xNext = p.x + 0.5 * (p.vx + vNextX) * dt
    val yNext = p.y + 0.5 * (p.vy + vNextY) * dt

    if (!xNext.isFinite() || !yNext.isFinite() || !vNextX.isFinite() || !vNextY.isFinite()) {
      return false
    }

    p.x = xNext
    p.y = yNext
    p.vx = vNextX
    p.vy = vNextY
    return true
  }

  /**
   * Classic 4-stage Fourth-Order Runge-Kutta integrator for Lorentz motion.
   * Evaluates fields and acceleration at all four intermediate stages.
   */
  private fun integrateRK4Substep(p: DynamicParticle, dt: Double): Boolean {
    val qOverM = p.q / p.m
    if (!qOverM.isFinite()) return false

    val x0 = p.x
    val y0 = p.y
    val vx0 = p.vx
    val vy0 = p.vy

    // Stage 1
    val f1 = computeFieldAt(x0, y0)
    derivativeEvaluationCount++
    if (!f1.isFinite()) return false
    val k1x = vx0
    val k1y = vy0
    val k1vx = qOverM * (f1.ex + vy0 * f1.bz)
    val k1vy = qOverM * (f1.ey - vx0 * f1.bz)

    // Stage 2
    val halfDt = 0.5 * dt
    val x2 = x0 + halfDt * k1x
    val y2 = y0 + halfDt * k1y
    val vx2 = vx0 + halfDt * k1vx
    val vy2 = vy0 + halfDt * k1vy
    val f2 = computeFieldAt(x2, y2)
    derivativeEvaluationCount++
    if (!f2.isFinite()) return false
    val k2x = vx2
    val k2y = vy2
    val k2vx = qOverM * (f2.ex + vy2 * f2.bz)
    val k2vy = qOverM * (f2.ey - vx2 * f2.bz)

    // Stage 3
    val x3 = x0 + halfDt * k2x
    val y3 = y0 + halfDt * k2y
    val vx3 = vx0 + halfDt * k2vx
    val vy3 = vy0 + halfDt * k2vy
    val f3 = computeFieldAt(x3, y3)
    derivativeEvaluationCount++
    if (!f3.isFinite()) return false
    val k3x = vx3
    val k3y = vy3
    val k3vx = qOverM * (f3.ex + vy3 * f3.bz)
    val k3vy = qOverM * (f3.ey - vx3 * f3.bz)

    // Stage 4
    val x4 = x0 + dt * k3x
    val y4 = y0 + dt * k3y
    val vx4 = vx0 + dt * k3vx
    val vy4 = vy0 + dt * k3vy
    val f4 = computeFieldAt(x4, y4)
    derivativeEvaluationCount++
    if (!f4.isFinite()) return false
    val k4x = vx4
    val k4y = vy4
    val k4vx = qOverM * (f4.ex + vy4 * f4.bz)
    val k4vy = qOverM * (f4.ey - vx4 * f4.bz)

    val sixthDt = dt / 6.0
    val xNext = x0 + sixthDt * (k1x + 2.0 * k2x + 2.0 * k3x + k4x)
    val yNext = y0 + sixthDt * (k1y + 2.0 * k2y + 2.0 * k3y + k4y)
    val vxNext = vx0 + sixthDt * (k1vx + 2.0 * k2vx + 2.0 * k3vx + k4vx)
    val vyNext = vy0 + sixthDt * (k1vy + 2.0 * k2vy + 2.0 * k3vy + k4vy)

    if (!xNext.isFinite() || !yNext.isFinite() || !vxNext.isFinite() || !vyNext.isFinite()) {
      return false
    }

    p.x = xNext
    p.y = yNext
    p.vx = vxNext
    p.vy = vyNext
    return true
  }

  // endregion

  private fun validateEpsilon(value: Double): Double =
    if (value.isFinite() && value > 1e-6) value else DEFAULT_SOFTENING_EPSILON
}
