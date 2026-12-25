package com.example.physics

import kotlin.math.hypot

sealed interface HitTarget {
  val id: String
  val label: String

  data class Particle(override val id: String, override val label: String) : HitTarget
  data class Charge(override val id: String, override val label: String) : HitTarget
  data class EFieldZone(override val id: String, override val label: String) : HitTarget
  data class BFieldZone(override val id: String, override val label: String) : HitTarget
}

/**
 * Zoom-aware hit testing using screen-pixel tolerances mapped to world coordinates.
 * Priority: Particles > Point Charges > Electric Regions > Magnetic Regions.
 */
object HitTester {
  fun hitTest(
    engine: PhysicsEngine,
    camera: Camera2D,
    screenX: Double,
    screenY: Double,
    pointRadiusPx: Double = 28.0,
  ): HitTarget? {
    val world = camera.screenToWorld(screenX, screenY)
    val worldTol = pointRadiusPx / camera.zoom

    var bestParticle: DynamicParticle? = null
    var bestParticleDist = worldTol
    for (p in engine.particles) {
      if (!p.active) continue
      val d = hypot(p.x - world.x, p.y - world.y)
      if (d <= bestParticleDist) {
        bestParticleDist = d
        bestParticle = p
      }
    }
    if (bestParticle != null) {
      val sign = if (bestParticle.q >= 0.0) "+" else "-"
      return HitTarget.Particle(bestParticle.id, "Particle ($sign)")
    }

    var bestCharge: PointCharge? = null
    var bestChargeDist = worldTol
    for (c in engine.pointCharges) {
      val d = hypot(c.x - world.x, c.y - world.y)
      if (d <= bestChargeDist) {
        bestChargeDist = d
        bestCharge = c
      }
    }
    if (bestCharge != null) {
      val sign = if (bestCharge.q >= 0.0) "+" else "-"
      return HitTarget.Charge(bestCharge.id, "Charge ($sign)")
    }

    // Iterate top-most region first (reverse insertion order)
    for (i in engine.electricFieldRegions.lastIndex downTo 0) {
      val r = engine.electricFieldRegions[i]
      if (r.contains(world.x, world.y)) {
        return HitTarget.EFieldZone(r.id, "E-Field Zone")
      }
    }
    for (i in engine.magneticFieldRegions.lastIndex downTo 0) {
      val r = engine.magneticFieldRegions[i]
      if (r.contains(world.x, world.y)) {
        val dir = if (r.bz >= 0.0) "+Bz" else "-Bz"
        return HitTarget.BFieldZone(r.id, "B-Field Zone ($dir)")
      }
    }

    return null
  }
}
