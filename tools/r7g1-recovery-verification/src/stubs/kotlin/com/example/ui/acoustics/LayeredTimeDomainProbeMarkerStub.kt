package com.example.ui.acoustics

/**
 * Minimal pure-JVM stub data class solely so the two unused overlay-mapping extension functions
 * (`toProbeMarker()` and `toProbeMarkers()`) in `LayeredTimeDomainController.kt` compile without
 * pulling in the Jetpack Compose file `LayeredTimeDomainVisualization.kt`.
 *
 * Never instantiated or exercised by coordinator, session, recorder, analysis, physics, or
 * recovery verification tests.
 */
data class LayeredTimeDomainProbeMarker(
  val id: String,
  val label: String,
  val positionMeters: Double,
  val enabled: Boolean,
  val resolutionStatus: LayeredTimeDomainProbeResolutionStatus =
    LayeredTimeDomainProbeResolutionStatus.BOUND,
  val regionIndex: Int? = null,
  val regionLabel: String? = null,
  val isReferenceBuffer: Boolean? = null,
  val isAtMaterialInterface: Boolean = false,
  val interfaceIndex: Int? = null,
  val isAtLeftDomainBoundary: Boolean = false,
  val isAtRightDomainBoundary: Boolean = false,
  val isReboundDisabled: Boolean = false,
) {
  val isBound: Boolean get() = resolutionStatus == LayeredTimeDomainProbeResolutionStatus.BOUND
}
