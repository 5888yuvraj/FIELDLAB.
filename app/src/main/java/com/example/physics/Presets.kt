package com.example.physics

/**
 * Factory for the three built-in Stage 1 simulation presets.
 */
data class PresetConfig(
  val id: PresetId,
  val recommendedCenterX: Double,
  val recommendedCenterY: Double,
  val recommendedSpanMeters: Double,
  val defaultShowEGrid: Boolean,
  val defaultShowVelocity: Boolean,
  val defaultShowForce: Boolean,
)

object Presets {

  const val CYCLOTRON_Q = 1e-6 // C
  const val CYCLOTRON_M = 1e-8 // kg
  const val CYCLOTRON_BZ = 0.2 // T (+out of screen)
  const val CYCLOTRON_SPEED = 2.0 // m/s
  // Theoretical gyroradius: r = m * v / |q * Bz| = 0.10 m
  const val CYCLOTRON_RADIUS = (CYCLOTRON_M * CYCLOTRON_SPEED) / (CYCLOTRON_Q * CYCLOTRON_BZ)

  const val SELECTOR_Q = 1e-7 // C
  const val SELECTOR_M = 1e-8 // kg
  const val SELECTOR_EY = 0.08 // V/m (+Y up)
  const val SELECTOR_BZ = 0.08 // T (+Z out of screen)
  // Matched speed: v0 = E / B = 1.0 m/s
  const val SELECTOR_V0 = SELECTOR_EY / SELECTOR_BZ

  fun load(engine: PhysicsEngine, presetId: PresetId): PresetConfig {
    engine.clearAll()
    engine.softeningEpsilon = DEFAULT_SOFTENING_EPSILON

    return when (presetId) {
      PresetId.CYCLOTRON_ORBIT -> {
        engine.addMagneticFieldRegion(
          UniformMagneticFieldRegion(
            id = "b_cyclotron",
            x = -0.25,
            y = -0.25,
            width = 0.50,
            height = 0.50,
            bz = CYCLOTRON_BZ,
          )
        )
        // Start at (0, +r) with velocity (+v, 0); Lorentz force points in -Y toward origin.
        engine.addParticle(
          DynamicParticle(
            id = "p_cyclotron",
            x = 0.0,
            y = CYCLOTRON_RADIUS,
            vx = CYCLOTRON_SPEED,
            vy = 0.0,
            q = CYCLOTRON_Q,
            m = CYCLOTRON_M,
            colorArgb = 0xFF22D3EE,
            trailCapacity = engine.maxTrailLength,
          )
        )
        PresetConfig(
          id = presetId,
          recommendedCenterX = 0.0,
          recommendedCenterY = 0.0,
          recommendedSpanMeters = 0.58,
          defaultShowEGrid = false,
          defaultShowVelocity = true,
          defaultShowForce = true,
        )
      }

      PresetId.VELOCITY_SELECTOR -> {
        // Crossed uniform E (+Y) and B (+Z out of screen) chamber.
        engine.addElectricFieldRegion(
          UniformElectricFieldRegion(
            id = "e_selector",
            x = -0.60,
            y = -0.40,
            width = 1.20,
            height = 0.80,
            ex = 0.0,
            ey = SELECTOR_EY,
          )
        )
        engine.addMagneticFieldRegion(
          UniformMagneticFieldRegion(
            id = "b_selector",
            x = -0.60,
            y = -0.40,
            width = 1.20,
            height = 0.80,
            bz = SELECTOR_BZ,
          )
        )
        // Three positively charged particles moving initially along +X: 0.5*v0, 1.0*v0, 1.5*v0
        engine.addParticle(
          DynamicParticle(
            id = "p_slow",
            x = -0.54,
            y = 0.0,
            vx = 0.5 * SELECTOR_V0,
            vy = 0.0,
            q = SELECTOR_Q,
            m = SELECTOR_M,
            colorArgb = 0xFFFB7185, // Coral: slower -> deflects +Y (up)
            trailCapacity = engine.maxTrailLength,
          )
        )
        engine.addParticle(
          DynamicParticle(
            id = "p_matched",
            x = -0.54,
            y = 0.0,
            vx = 1.0 * SELECTOR_V0,
            vy = 0.0,
            q = SELECTOR_Q,
            m = SELECTOR_M,
            colorArgb = 0xFF34D399, // Emerald: matched -> straight
            trailCapacity = engine.maxTrailLength,
          )
        )
        engine.addParticle(
          DynamicParticle(
            id = "p_fast",
            x = -0.54,
            y = 0.0,
            vx = 1.5 * SELECTOR_V0,
            vy = 0.0,
            q = SELECTOR_Q,
            m = SELECTOR_M,
            colorArgb = 0xFF60A5FA, // Blue: faster -> deflects -Y (down)
            trailCapacity = engine.maxTrailLength,
          )
        )
        PresetConfig(
          id = presetId,
          recommendedCenterX = 0.0,
          recommendedCenterY = 0.0,
          recommendedSpanMeters = 1.40,
          defaultShowEGrid = true,
          defaultShowVelocity = true,
          defaultShowForce = false,
        )
      }

      PresetId.ELECTRIC_DIPOLE_SLINGSHOT -> {
        engine.softeningEpsilon = 0.07
        engine.addPointCharge(
          PointCharge(
            id = "q_pos",
            x = -0.22,
            y = 0.0,
            q = 5.0e-11,
          )
        )
        engine.addPointCharge(
          PointCharge(
            id = "q_neg",
            x = 0.22,
            y = 0.0,
            q = -5.0e-11,
          )
        )
        // Negatively charged test particle slingshotting through the dipole Coulomb field
        engine.addParticle(
          DynamicParticle(
            id = "p_test",
            x = -0.54,
            y = 0.22,
            vx = 0.65,
            vy = -0.06,
            q = -1.2e-9,
            m = 1.0e-8,
            colorArgb = 0xFFFBBF24,
            trailCapacity = engine.maxTrailLength,
          )
        )
        PresetConfig(
          id = presetId,
          recommendedCenterX = 0.0,
          recommendedCenterY = 0.0,
          recommendedSpanMeters = 1.30,
          defaultShowEGrid = true,
          defaultShowVelocity = true,
          defaultShowForce = true,
        )
      }
    }
  }
}
