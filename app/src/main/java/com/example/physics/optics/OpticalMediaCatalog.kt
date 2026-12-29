package com.example.physics.optics

/** Fundamental SI constants and reference optical media for geometrical optics calculations. */
object OpticalMediaCatalog {
  /** Exact SI speed of light in vacuum (m/s). */
  const val SPEED_OF_LIGHT_M_PER_S: Double = 299_792_458.0

  data class OpticalMedium(
    val id: String,
    val label: String,
    val refractiveIndex: Double,
    val description: String,
  )

  val VACUUM = OpticalMedium(
    id = "vacuum",
    label = "Vacuum",
    refractiveIndex = 1.000,
    description = "Reference medium with n = 1.000",
  )

  val AIR = OpticalMedium(
    id = "air",
    label = "Air",
    refractiveIndex = 1.0003,
    description = "Dry air at STP (589 nm)",
  )

  val WATER = OpticalMedium(
    id = "water",
    label = "Water",
    refractiveIndex = 1.333,
    description = "Pure water at 20 °C (589 nm)",
  )

  val FUSED_SILICA = OpticalMedium(
    id = "fused_silica",
    label = "Fused Silica",
    refractiveIndex = 1.458,
    description = "Low-dispersion optical silica",
  )

  val CROWN_GLASS = OpticalMedium(
    id = "crown_glass",
    label = "Crown Glass",
    refractiveIndex = 1.520,
    description = "Standard borosilicate crown (BK7)",
  )

  val FLINT_GLASS = OpticalMedium(
    id = "flint_glass",
    label = "Flint Glass",
    refractiveIndex = 1.620,
    description = "High-index optical flint glass",
  )

  val DIAMOND = OpticalMedium(
    id = "diamond",
    label = "Diamond",
    refractiveIndex = 2.417,
    description = "Crystalline carbon (589 nm)",
  )

  val presets: List<OpticalMedium> = listOf(
    VACUUM,
    AIR,
    WATER,
    FUSED_SILICA,
    CROWN_GLASS,
    FLINT_GLASS,
    DIAMOND,
  )
}
