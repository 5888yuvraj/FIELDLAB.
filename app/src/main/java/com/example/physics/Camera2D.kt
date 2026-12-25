package com.example.physics

import kotlin.math.min

/**
 * Axis-aligned world viewport bounds in meters.
 */
data class WorldBounds(
  val minX: Double,
  val maxX: Double,
  val minY: Double,
  val maxY: Double,
)

/**
 * Pure 2D camera mapping right-handed SI world meters (+X right, +Y up) to
 * canvas logical/CSS pixel coordinates (+X right, +Y down).
 *
 * Physics remains strictly in world coordinates. Zoom keeps the exact world position
 * beneath the anchor screen point stationary.
 */
class Camera2D(
  centerX: Double = 0.0,
  centerY: Double = 0.0,
  zoomPxPerMeter: Double = 450.0,
) {
  var centerX: Double = centerX
    private set
  var centerY: Double = centerY
    private set
  var zoom: Double = zoomPxPerMeter.coerceIn(MIN_ZOOM, MAX_ZOOM)
    private set

  var viewportWidth: Double = 1.0
    private set
  var viewportHeight: Double = 1.0
    private set
  var devicePixelRatio: Double = 1.0
    private set

  /**
   * Updates viewport dimensions in logical pixels and backing DPR ratio.
   * Preserves current camera world center and zoom scale.
   */
  fun setViewport(widthPx: Double, heightPx: Double, pixelRatio: Double = 1.0) {
    if (widthPx.isFinite() && widthPx > 0.0) viewportWidth = widthPx
    if (heightPx.isFinite() && heightPx > 0.0) viewportHeight = heightPx
    if (pixelRatio.isFinite() && pixelRatio > 0.0) devicePixelRatio = pixelRatio
  }

  /**
   * Fits a square world span of [spanMeters] into the smaller dimension of the viewport,
   * centered on `(targetX, targetY)`.
   */
  fun fitSpan(targetX: Double, targetY: Double, spanMeters: Double) {
    if (!targetX.isFinite() || !targetY.isFinite() || !spanMeters.isFinite() || spanMeters <= 0.0) {
      return
    }
    centerX = targetX
    centerY = targetY
    val minDim = min(viewportWidth, viewportHeight).coerceAtLeast(100.0)
    zoom = (minDim / spanMeters).coerceIn(MIN_ZOOM, MAX_ZOOM)
  }

  fun worldToScreen(wx: Double, wy: Double): Vec2 {
    val sx = (wx - centerX) * zoom + viewportWidth * 0.5
    val sy = -(wy - centerY) * zoom + viewportHeight * 0.5
    return Vec2(sx, sy)
  }

  fun screenToWorld(sx: Double, sy: Double): Vec2 {
    val wx = (sx - viewportWidth * 0.5) / zoom + centerX
    val wy = -(sy - viewportHeight * 0.5) / zoom + centerY
    return Vec2(wx, wy)
  }

  fun panByScreenDelta(dxPx: Double, dyPx: Double) {
    if (!dxPx.isFinite() || !dyPx.isFinite()) return
    centerX -= dxPx / zoom
    centerY += dyPx / zoom
  }

  /**
   * Zooms by [scaleFactor] while keeping the world point under screen point
   * `(anchorScreenX, anchorScreenY)` stationary.
   */
  fun zoomAtScreenPoint(scaleFactor: Double, anchorScreenX: Double, anchorScreenY: Double) {
    if (!scaleFactor.isFinite() || scaleFactor <= 0.0) return
    if (!anchorScreenX.isFinite() || !anchorScreenY.isFinite()) return

    val worldBefore = screenToWorld(anchorScreenX, anchorScreenY)
    val nextZoom = (zoom * scaleFactor).coerceIn(MIN_ZOOM, MAX_ZOOM)
    zoom = nextZoom

    // Re-anchor camera center so `worldBefore` still projects to `(anchorScreenX, anchorScreenY)`.
    centerX = worldBefore.x - (anchorScreenX - viewportWidth * 0.5) / zoom
    centerY = worldBefore.y + (anchorScreenY - viewportHeight * 0.5) / zoom
  }

  fun zoomAtCenter(scaleFactor: Double) {
    zoomAtScreenPoint(scaleFactor, viewportWidth * 0.5, viewportHeight * 0.5)
  }

  fun visibleWorldBounds(): WorldBounds {
    val topLeft = screenToWorld(0.0, 0.0)
    val bottomRight = screenToWorld(viewportWidth, viewportHeight)
    return WorldBounds(
      minX = topLeft.x,
      maxX = bottomRight.x,
      minY = bottomRight.y,
      maxY = topLeft.y,
    )
  }

  fun backingWidthPx(): Int = (viewportWidth * devicePixelRatio).toInt().coerceAtLeast(1)
  fun backingHeightPx(): Int = (viewportHeight * devicePixelRatio).toInt().coerceAtLeast(1)

  companion object {
    const val MIN_ZOOM = 25.0 // px/m
    const val MAX_ZOOM = 4000.0 // px/m
  }
}
