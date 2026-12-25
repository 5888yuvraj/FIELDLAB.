package com.example.ui

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.example.physics.Camera2D
import com.example.physics.HitTarget
import com.example.physics.HitTester
import com.example.physics.InteractionTool
import com.example.physics.PointCharge
import com.example.physics.UniformElectricFieldRegion
import com.example.physics.UniformMagneticFieldRegion
import com.example.physics.Vec2
import com.example.ui.theme.AxisXColor
import com.example.ui.theme.AxisYColor
import com.example.ui.theme.BFieldInBorder
import com.example.ui.theme.BFieldInFill
import com.example.ui.theme.BFieldOutBorder
import com.example.ui.theme.BFieldOutFill
import com.example.ui.theme.ChargeNegativeColor
import com.example.ui.theme.ChargePositiveColor
import com.example.ui.theme.EFieldZoneBorder
import com.example.ui.theme.EFieldZoneFill
import com.example.ui.theme.ForceVectorColor
import com.example.ui.theme.GridMajorColor
import com.example.ui.theme.GridMinorColor
import com.example.ui.theme.LabCanvasBg
import com.example.ui.theme.LabCyan
import com.example.ui.theme.LabTextMuted
import com.example.ui.theme.LabTextPrimary
import com.example.ui.theme.VelocityVectorColor
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

private data class SlingshotPreview(
  val startWorld: Vec2,
  val currentWorld: Vec2,
  val launchVelocity: Vec2,
)

private data class RectPreview(
  val startWorld: Vec2,
  val currentWorld: Vec2,
  val isElectric: Boolean,
)

/**
 * Interactive high-DPI Compose Canvas rendering the live electromagnetism simulation.
 *
 * Reads [SandboxViewModel.canvasTick] strictly inside the draw block so animation frames
 * only invalidate canvas drawing and never recompose parent UI chrome.
 */
@Composable
fun SandboxCanvas(
  viewModel: SandboxViewModel,
  activeTool: InteractionTool,
  showEFieldGrid: Boolean,
  showVelocityVectors: Boolean,
  showForceVectors: Boolean,
  eGridSpacingPx: Float,
  launchPositiveCharge: Boolean,
  bZonePositiveOut: Boolean,
  eZoneStrength: Double,
  bZoneStrength: Double,
  pointChargeMagnitude: Double,
  contentDesc: String,
  modifier: Modifier = Modifier,
) {
  val density = LocalDensity.current.density
  val engine = viewModel.engine
  val camera = viewModel.camera

  var slingshot by remember { mutableStateOf<SlingshotPreview?>(null) }
  var rectPreview by remember { mutableStateOf<RectPreview?>(null) }

  // Reusable Paint objects so drawing performs zero allocations per frame.
  val labelPaint = remember(density) {
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = 0xCC94A3B8.toInt()
      textSize = 10f * density
      typeface = Typeface.MONOSPACE
    }
  }
  val symbolPaint = remember(density) {
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = 0xFFFFFFFF.toInt()
      textSize = 13f * density
      textAlign = Paint.Align.CENTER
      typeface = Typeface.DEFAULT_BOLD
    }
  }

  val dashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f) }

  Canvas(
    modifier = modifier
      .fillMaxSize()
      .background(LabCanvasBg)
      .testTag("sandbox_canvas")
      .semantics { contentDescription = contentDesc }
      .onSizeChanged { intSize ->
        viewModel.onCanvasViewportChanged(
          widthPx = intSize.width.toDouble(),
          heightPx = intSize.height.toDouble(),
          density = density.toDouble(),
        )
      }
      .pointerInput(activeTool, launchPositiveCharge, bZonePositiveOut, eZoneStrength, bZoneStrength, pointChargeMagnitude) {
        awaitPointerEventScope {
          var draggingTarget: HitTarget? = null
          var dragWorldOffset = Vec2(0.0, 0.0)
          var isPanning = false
          var lastPanScreen = Offset.Zero
          var prevPinchDist = 0f
          var prevPinchCentroid = Offset.Zero
          var launchStartWorld: Vec2? = null
          var rectStartWorld: Vec2? = null
          var activePointerId: Long? = null

          while (true) {
            val event = awaitPointerEvent()
            val pressed = event.changes.filter { it.pressed }

            // Multi-touch pinch zoom + two-finger pan works in EVERY tool mode.
            if (pressed.size >= 2) {
              // Cancel single-pointer creation previews cleanly.
              if (slingshot != null) slingshot = null
              if (rectPreview != null) rectPreview = null
              launchStartWorld = null
              rectStartWorld = null
              draggingTarget = null
              isPanning = false

              val p0 = pressed[0].position
              val p1 = pressed[1].position
              val centroid = Offset((p0.x + p1.x) * 0.5f, (p0.y + p1.y) * 0.5f)
              val dist = hypot((p1.x - p0.x).toDouble(), (p1.y - p0.y).toDouble()).toFloat()

              if (prevPinchDist > 1f) {
                val dx = centroid.x - prevPinchCentroid.x
                val dy = centroid.y - prevPinchCentroid.y
                camera.panByScreenDelta(dx.toDouble(), dy.toDouble())
                val factor = (dist / prevPinchDist).toDouble()
                if (factor.isFinite() && factor > 0.2 && factor < 5.0) {
                  camera.zoomAtScreenPoint(factor, centroid.x.toDouble(), centroid.y.toDouble())
                }
                viewModel.bumpCanvas()
              }
              prevPinchDist = dist
              prevPinchCentroid = centroid
              pressed.forEach { it.consume() }
              continue
            } else {
              prevPinchDist = 0f
            }

            // Mouse wheel zoom support (tablets / desktop / ChromeOS)
            if (event.type == PointerEventType.Scroll && event.changes.isNotEmpty()) {
              val c = event.changes.first()
              val scrollY = c.scrollDelta.y
              if (scrollY != 0f) {
                val factor = if (scrollY < 0f) 1.12 else 0.89
                camera.zoomAtScreenPoint(factor, c.position.x.toDouble(), c.position.y.toDouble())
                viewModel.bumpCanvas()
                c.consume()
              }
              continue
            }

            val change = event.changes.firstOrNull() ?: continue

            when (event.type) {
              PointerEventType.Press -> {
                if (pressed.size == 1) {
                  activePointerId = change.id.value
                  val sx = change.position.x.toDouble()
                  val sy = change.position.y.toDouble()
                  val world = camera.screenToWorld(sx, sy)

                  when (activeTool) {
                    InteractionTool.SELECT_MOVE -> {
                      val hit = HitTester.hitTest(engine, camera, sx, sy)
                      viewModel.selectTarget(hit)
                      if (hit != null) {
                        draggingTarget = hit
                        val anchor = when (hit) {
                          is HitTarget.Particle -> engine.particles.firstOrNull { it.id == hit.id }?.let { Vec2(it.x, it.y) }
                          is HitTarget.Charge -> engine.pointCharges.firstOrNull { it.id == hit.id }?.let { Vec2(it.x, it.y) }
                          is HitTarget.EFieldZone -> engine.electricFieldRegions.firstOrNull { it.id == hit.id }?.let { Vec2(it.x, it.y) }
                          is HitTarget.BFieldZone -> engine.magneticFieldRegions.firstOrNull { it.id == hit.id }?.let { Vec2(it.x, it.y) }
                        }
                        if (anchor != null) {
                          dragWorldOffset = Vec2(anchor.x - world.x, anchor.y - world.y)
                        }
                      } else {
                        isPanning = true
                        lastPanScreen = change.position
                      }
                    }

                    InteractionTool.LAUNCH_PARTICLE -> {
                      launchStartWorld = world
                      slingshot = SlingshotPreview(world, world, Vec2(0.0, 0.0))
                      viewModel.bumpCanvas()
                    }

                    InteractionTool.PLACE_POS_CHARGE -> {
                      val id = engine.nextId("q")
                      if (engine.addPointCharge(PointCharge(id, world.x, world.y, pointChargeMagnitude))) {
                        viewModel.selectTarget(HitTarget.Charge(id, "Charge (+)"))
                        viewModel.onSceneMutated()
                      }
                    }

                    InteractionTool.PLACE_NEG_CHARGE -> {
                      val id = engine.nextId("q")
                      if (engine.addPointCharge(PointCharge(id, world.x, world.y, -pointChargeMagnitude))) {
                        viewModel.selectTarget(HitTarget.Charge(id, "Charge (−)"))
                        viewModel.onSceneMutated()
                      }
                    }

                    InteractionTool.DRAW_E_FIELD -> {
                      rectStartWorld = world
                      rectPreview = RectPreview(world, world, isElectric = true)
                      viewModel.bumpCanvas()
                    }

                    InteractionTool.DRAW_B_FIELD -> {
                      rectStartWorld = world
                      rectPreview = RectPreview(world, world, isElectric = false)
                      viewModel.bumpCanvas()
                    }

                    InteractionTool.DELETE -> {
                      val hit = HitTester.hitTest(engine, camera, sx, sy)
                      if (hit != null && engine.removeObjectById(hit.id)) {
                        if (viewModel.selectedTarget?.id == hit.id) {
                          viewModel.selectTarget(null)
                        }
                        viewModel.onSceneMutated()
                      }
                    }
                  }
                  change.consume()
                }
              }

              PointerEventType.Move -> {
                if (activePointerId != change.id.value) continue
                val sx = change.position.x.toDouble()
                val sy = change.position.y.toDouble()
                val world = camera.screenToWorld(sx, sy)

                when {
                  draggingTarget != null -> {
                    val nx = world.x + dragWorldOffset.x
                    val ny = world.y + dragWorldOffset.y
                    when (val t = draggingTarget) {
                      is HitTarget.Particle -> engine.moveParticle(t.id, nx, ny, clearTrail = true)
                      is HitTarget.Charge -> engine.movePointCharge(t.id, nx, ny)
                      is HitTarget.EFieldZone -> engine.moveElectricFieldRegion(t.id, nx, ny)
                      is HitTarget.BFieldZone -> engine.moveMagneticFieldRegion(t.id, nx, ny)
                    }
                    viewModel.bumpCanvas()
                    change.consume()
                  }

                  isPanning -> {
                    val dx = change.position.x - lastPanScreen.x
                    val dy = change.position.y - lastPanScreen.y
                    lastPanScreen = change.position
                    camera.panByScreenDelta(dx.toDouble(), dy.toDouble())
                    viewModel.bumpCanvas()
                    change.consume()
                  }

                  launchStartWorld != null -> {
                    val start = launchStartWorld
                    // Drag vector directly determines launch direction & magnitude (scaled cleanly).
                    val velScale = 3.2
                    val vx = (world.x - start.x) * velScale
                    val vy = (world.y - start.y) * velScale
                    slingshot = SlingshotPreview(start, world, Vec2(vx, vy))
                    viewModel.bumpCanvas()
                    change.consume()
                  }

                  rectStartWorld != null -> {
                    val start = rectStartWorld
                    rectPreview = RectPreview(
                      startWorld = start,
                      currentWorld = world,
                      isElectric = activeTool == InteractionTool.DRAW_E_FIELD,
                    )
                    viewModel.bumpCanvas()
                    change.consume()
                  }
                }
              }

              PointerEventType.Release -> {
                if (activePointerId == change.id.value) {
                  launchStartWorld?.let { start ->
                    val current = slingshot?.currentWorld ?: start
                    val velScale = 3.2
                    var vx = (current.x - start.x) * velScale
                    var vy = (current.y - start.y) * velScale
                    if (hypot(vx, vy) < 0.05) {
                      vx = 1.0
                      vy = 0.0
                    }
                    viewModel.launchParticle(start.x, start.y, vx, vy)
                    launchStartWorld = null
                    slingshot = null
                  }

                  rectStartWorld?.let { start ->
                    val preview = rectPreview
                    if (preview != null) {
                      val w = abs(preview.currentWorld.x - start.x)
                      val h = abs(preview.currentWorld.y - start.y)
                      val minSize = 18.0 / camera.zoom
                      if (w > minSize && h > minSize) {
                        val x0 = min(start.x, preview.currentWorld.x)
                        val y0 = min(start.y, preview.currentWorld.y)
                        if (preview.isElectric) {
                          val id = engine.nextId("e")
                          engine.addElectricFieldRegion(
                            UniformElectricFieldRegion(id, x0, y0, w, h, 0.0, eZoneStrength)
                          )
                          viewModel.selectTarget(HitTarget.EFieldZone(id, "E-Field Zone"))
                        } else {
                          val bz = if (bZonePositiveOut) bZoneStrength else -bZoneStrength
                          val id = engine.nextId("b")
                          engine.addMagneticFieldRegion(
                            UniformMagneticFieldRegion(id, x0, y0, w, h, bz)
                          )
                          viewModel.selectTarget(
                            HitTarget.BFieldZone(id, if (bz >= 0) "B-Field Zone (+Bz)" else "B-Field Zone (−Bz)")
                          )
                        }
                        viewModel.onSceneMutated()
                      }
                    }
                    rectStartWorld = null
                    rectPreview = null
                  }

                  if (draggingTarget != null) {
                    draggingTarget = null
                    viewModel.publishTelemetryNow()
                  }
                  isPanning = false
                  activePointerId = null
                  change.consume()
                }
              }

              else -> Unit
            }
          }
        }
      },
  ) {
    // Reading canvasTick ONLY here invalidates DrawScope without recomposing Compose UI tree.
    val _frameTick = viewModel.canvasTick.longValue
    if (_frameTick < 0L) return@Canvas

    val w = size.width.toDouble()
    val h = size.height.toDouble()
    camera.setViewport(w, h, density.toDouble())

    // 1. Subtle radial instrument backdrop
    drawRect(
      brush = Brush.radialGradient(
        colors = listOf(Color(0xFF0E1728), LabCanvasBg),
        center = Offset(size.width * 0.5f, size.height * 0.5f),
        radius = max(size.width, size.height) * 0.72f,
      )
    )

    // 2. Adaptive coordinate grid & axes
    drawCoordinateGrid(camera, labelPaint)

    // 3. Magnetic field regions (dots ⊙ for +Bz, crosses × for -Bz)
    val selectedId = viewModel.selectedTarget?.id
    for (r in engine.magneticFieldRegions) {
      drawMagneticFieldRegion(r, camera, density, dashEffect, labelPaint, r.id == selectedId)
    }

    // 4. Electric field regions
    for (r in engine.electricFieldRegions) {
      drawElectricFieldRegion(r, camera, density, dashEffect, labelPaint, r.id == selectedId)
    }

    // 5. Electric field vector grid (logarithmic magnitude color mapping)
    if (showEFieldGrid) {
      drawElectricFieldVectorGrid(
        engine = engine,
        camera = camera,
        spacingPx = eGridSpacingPx * density,
        density = density,
      )
    }

    // 6. Particle motion trails
    for (p in engine.particles) {
      if (!p.active && p.trail.size < 2) continue
      drawParticleTrail(p, camera, density)
    }

    // 7. Point charges
    for (c in engine.pointCharges) {
      drawPointCharge(c, camera, density, symbolPaint, c.id == selectedId)
    }

    // 8. Dynamic particles & optional velocity / Lorentz force vectors
    for (p in engine.particles) {
      if (!p.active) continue
      drawParticle(
        p = p,
        engine = engine,
        camera = camera,
        density = density,
        symbolPaint = symbolPaint,
        isSelected = p.id == selectedId,
        showVelocity = showVelocityVectors,
        showForce = showForceVectors,
      )
    }

    // 9. Active drag/slingshot previews
    slingshot?.let { drawSlingshotPreview(it, camera, density, labelPaint) }
    rectPreview?.let { drawRectPreview(it, camera, dashEffect, density) }

    // 10. Corner scale bar showing real SI meters/cm
    drawScaleBar(camera, density, labelPaint)
  }
}

private fun DrawScope.drawCoordinateGrid(camera: Camera2D, labelPaint: Paint) {
  val bounds = camera.visibleWorldBounds()
  val targetWorldStep = 80.0 / camera.zoom
  val exp = floor(log10(targetWorldStep.coerceAtLeast(1e-6)))
  val base = 10.0.pow(exp)
  val frac = targetWorldStep / base
  val majorStep = when {
    frac < 1.5 -> base
    frac < 3.5 -> 2.0 * base
    frac < 7.5 -> 5.0 * base
    else -> 10.0 * base
  }
  val minorStep = majorStep * 0.5

  // Minor grid
  var x = floor(bounds.minX / minorStep) * minorStep
  var count = 0
  while (x <= bounds.maxX && count < 80) {
    val sx = camera.worldToScreen(x, 0.0).x.toFloat()
    drawLine(GridMinorColor, Offset(sx, 0f), Offset(sx, size.height), strokeWidth = 1f)
    x += minorStep
    count++
  }
  var y = floor(bounds.minY / minorStep) * minorStep
  count = 0
  while (y <= bounds.maxY && count < 80) {
    val sy = camera.worldToScreen(0.0, y).y.toFloat()
    drawLine(GridMinorColor, Offset(0f, sy), Offset(size.width, sy), strokeWidth = 1f)
    y += minorStep
    count++
  }

  // Major grid
  x = floor(bounds.minX / majorStep) * majorStep
  count = 0
  while (x <= bounds.maxX && count < 40) {
    val sx = camera.worldToScreen(x, 0.0).x.toFloat()
    drawLine(GridMajorColor, Offset(sx, 0f), Offset(sx, size.height), strokeWidth = 1.2f)
    x += majorStep
    count++
  }
  y = floor(bounds.minY / majorStep) * majorStep
  count = 0
  while (y <= bounds.maxY && count < 40) {
    val sy = camera.worldToScreen(0.0, y).y.toFloat()
    drawLine(GridMajorColor, Offset(0f, sy), Offset(size.width, sy), strokeWidth = 1.2f)
    y += majorStep
    count++
  }

  // Origin axes
  val origin = camera.worldToScreen(0.0, 0.0)
  val ox = origin.x.toFloat()
  val oy = origin.y.toFloat()
  if (oy in 0f..size.height) {
    drawLine(AxisXColor, Offset(0f, oy), Offset(size.width, oy), strokeWidth = 1.8f)
    drawContext.canvas.nativeCanvas.drawText("+x", size.width - 28f, oy - 8f, labelPaint)
  }
  if (ox in 0f..size.width) {
    drawLine(AxisYColor, Offset(ox, 0f), Offset(ox, size.height), strokeWidth = 1.8f)
    drawContext.canvas.nativeCanvas.drawText("+y", ox + 8f, 44f, labelPaint)
  }
}

private fun DrawScope.drawMagneticFieldRegion(
  region: UniformMagneticFieldRegion,
  camera: Camera2D,
  density: Float,
  dashEffect: PathEffect,
  labelPaint: Paint,
  isSelected: Boolean,
) {
  val topLeft = camera.worldToScreen(region.left, region.top)
  val bottomRight = camera.worldToScreen(region.right, region.bottom)
  val leftPx = topLeft.x.toFloat()
  val topPx = topLeft.y.toFloat()
  val widthPx = (bottomRight.x - topLeft.x).toFloat()
  val heightPx = (bottomRight.y - topLeft.y).toFloat()
  if (widthPx < 2f || heightPx < 2f) return

  val isOut = region.bz >= 0.0
  val fillColor = if (isOut) BFieldOutFill else BFieldInFill
  val borderColor = if (isSelected) LabCyan else if (isOut) BFieldOutBorder else BFieldInBorder

  drawRect(fillColor, Offset(leftPx, topPx), Size(widthPx, heightPx))

  // Clip-aware conventional notation symbols (⊙ for +Bz out of screen, × for -Bz into screen)
  val spacing = (36f * density).coerceAtLeast(24f)
  val visLeft = max(leftPx + spacing * 0.5f, spacing * 0.5f)
  val visRight = min(leftPx + widthPx - spacing * 0.5f, size.width)
  val visTop = max(topPx + spacing * 0.5f, spacing * 0.5f)
  val visBottom = min(topPx + heightPx - spacing * 0.5f, size.height)

  val symColor = borderColor.copy(alpha = 0.55f)
  val radius = 5.5f * density
  var py = topPx + spacing * 0.5f
  var rowCount = 0
  while (py < visBottom && rowCount < 32) {
    if (py >= visTop) {
      var px = leftPx + spacing * 0.5f
      var colCount = 0
      while (px < visRight && colCount < 32) {
        if (px >= visLeft) {
          drawCircle(symColor, radius = radius, center = Offset(px, py), style = Stroke(1.2f * density))
          if (isOut) {
            drawCircle(symColor, radius = 1.9f * density, center = Offset(px, py))
          } else {
            val d = radius * 0.62f
            drawLine(symColor, Offset(px - d, py - d), Offset(px + d, py + d), strokeWidth = 1.3f * density)
            drawLine(symColor, Offset(px - d, py + d), Offset(px + d, py - d), strokeWidth = 1.3f * density)
          }
        }
        px += spacing
        colCount++
      }
    }
    py += spacing
    rowCount++
  }

  drawRect(
    color = borderColor.copy(alpha = if (isSelected) 0.95f else 0.65f),
    topLeft = Offset(leftPx, topPx),
    size = Size(widthPx, heightPx),
    style = Stroke(width = if (isSelected) 2.5f * density else 1.4f * density, pathEffect = dashEffect),
  )

  val badge = if (isOut) {
    "B = +${Formatters.formatScientific(region.bz, 2)} T ⊙"
  } else {
    "B = ${Formatters.formatScientific(region.bz, 2)} T ×"
  }
  drawContext.canvas.nativeCanvas.drawText(badge, leftPx + 8f * density, topPx + 16f * density, labelPaint)
}

private fun DrawScope.drawElectricFieldRegion(
  region: UniformElectricFieldRegion,
  camera: Camera2D,
  density: Float,
  dashEffect: PathEffect,
  labelPaint: Paint,
  isSelected: Boolean,
) {
  val topLeft = camera.worldToScreen(region.left, region.top)
  val bottomRight = camera.worldToScreen(region.right, region.bottom)
  val leftPx = topLeft.x.toFloat()
  val topPx = topLeft.y.toFloat()
  val widthPx = (bottomRight.x - topLeft.x).toFloat()
  val heightPx = (bottomRight.y - topLeft.y).toFloat()
  if (widthPx < 2f || heightPx < 2f) return

  val borderColor = if (isSelected) LabCyan else EFieldZoneBorder
  drawRect(EFieldZoneFill, Offset(leftPx, topPx), Size(widthPx, heightPx))
  drawRect(
    color = borderColor.copy(alpha = if (isSelected) 0.95f else 0.7f),
    topLeft = Offset(leftPx, topPx),
    size = Size(widthPx, heightPx),
    style = Stroke(width = if (isSelected) 2.5f * density else 1.5f * density, pathEffect = dashEffect),
  )

  val mag = hypot(region.ex, region.ey)
  val badge = "E = ${Formatters.formatScientific(mag, 2)} V/m"
  drawContext.canvas.nativeCanvas.drawText(
    badge,
    leftPx + 8f * density,
    topPx + heightPx - 8f * density,
    labelPaint,
  )
}

private fun DrawScope.drawElectricFieldVectorGrid(
  engine: com.example.physics.PhysicsEngine,
  camera: Camera2D,
  spacingPx: Float,
  density: Float,
) {
  val step = spacingPx.coerceAtLeast(30f * density)
  val cols = (size.width / step).toInt().coerceIn(1, 28)
  val rows = (size.height / step).toInt().coerceIn(1, 28)
  val adjustedStepX = size.width / cols
  val adjustedStepY = size.height / rows
  val arrowLen = min(adjustedStepX, adjustedStepY) * 0.40f

  for (row in 0 until rows) {
    val sy = (row + 0.5f) * adjustedStepY
    for (col in 0 until cols) {
      val sx = (col + 0.5f) * adjustedStepX
      val world = camera.screenToWorld(sx.toDouble(), sy.toDouble())
      val field = engine.computeFieldAt(world.x, world.y)
      val mag = field.electricMagnitude
      if (mag < 1e-6 || !mag.isFinite()) continue

      val nx = (field.ex / mag).toFloat()
      val ny = -(field.ey / mag).toFloat() // invert Y for screen coordinates

      // Logarithmic magnitude mapping to scientific color ramp (slate/cyan -> amber -> coral)
      val norm = (log10(1.0 + mag / 0.15) / 3.0).coerceIn(0.0, 1.0).toFloat()
      val arrowColor = mapFieldMagnitudeColor(norm)

      val half = arrowLen * 0.5f
      val start = Offset(sx - nx * half, sy - ny * half)
      val end = Offset(sx + nx * half, sy + ny * half)
      drawArrow(start, end, arrowColor, strokeWidth = 1.4f * density, headLen = 5f * density)
    }
  }
}

private fun mapFieldMagnitudeColor(t: Float): Color {
  return when {
    t < 0.35f -> lerpColor(Color(0x6638BDF8), Color(0xBB22D3EE), t / 0.35f)
    t < 0.70f -> lerpColor(Color(0xBB22D3EE), Color(0xDDFBBF24), (t - 0.35f) / 0.35f)
    else -> lerpColor(Color(0xDDFBBF24), Color(0xEEFB7185), (t - 0.70f) / 0.30f)
  }
}

private fun lerpColor(a: Color, b: Color, t: Float): Color {
  val c = t.coerceIn(0f, 1f)
  return Color(
    red = a.red + (b.red - a.red) * c,
    green = a.green + (b.green - a.green) * c,
    blue = a.blue + (b.blue - a.blue) * c,
    alpha = a.alpha + (b.alpha - a.alpha) * c,
  )
}

private fun DrawScope.drawParticleTrail(
  p: com.example.physics.DynamicParticle,
  camera: Camera2D,
  density: Float,
) {
  val count = p.trail.size
  if (count < 2) return
  val baseColor = Color(p.colorArgb)
  val stride = if (count > 260) 2 else 1
  var prev = camera.worldToScreen(p.trail.xAt(0), p.trail.yAt(0))
  var i = stride
  while (i < count) {
    val curr = camera.worldToScreen(p.trail.xAt(i), p.trail.yAt(i))
    val fraction = i.toFloat() / count.toFloat()
    val alpha = (0.08f + 0.85f * fraction * fraction)
    drawLine(
      color = baseColor.copy(alpha = alpha),
      start = Offset(prev.x.toFloat(), prev.y.toFloat()),
      end = Offset(curr.x.toFloat(), curr.y.toFloat()),
      strokeWidth = (1.1f + 1.8f * fraction) * density,
      cap = StrokeCap.Round,
    )
    prev = curr
    i += stride
  }
  // Always connect to latest particle position
  val last = camera.worldToScreen(p.x, p.y)
  drawLine(
    color = baseColor.copy(alpha = 0.95f),
    start = Offset(prev.x.toFloat(), prev.y.toFloat()),
    end = Offset(last.x.toFloat(), last.y.toFloat()),
    strokeWidth = 2.8f * density,
    cap = StrokeCap.Round,
  )
}

private fun DrawScope.drawPointCharge(
  charge: PointCharge,
  camera: Camera2D,
  density: Float,
  symbolPaint: Paint,
  isSelected: Boolean,
) {
  val pos = camera.worldToScreen(charge.x, charge.y)
  val center = Offset(pos.x.toFloat(), pos.y.toFloat())
  if (center.x < -60f || center.x > size.width + 60f || center.y < -60f || center.y > size.height + 60f) {
    return
  }
  val isPos = charge.q >= 0.0
  val coreColor = if (isPos) ChargePositiveColor else ChargeNegativeColor
  val radius = 14f * density

  // Soft electrostatic glow
  drawCircle(
    brush = Brush.radialGradient(
      colors = listOf(coreColor.copy(alpha = 0.45f), Color.Transparent),
      center = center,
      radius = radius * 2.4f,
    ),
    radius = radius * 2.4f,
    center = center,
  )

  if (isSelected) {
    drawCircle(
      color = LabCyan,
      radius = radius + 6f * density,
      center = center,
      style = Stroke(width = 2.2f * density),
    )
  }

  drawCircle(coreColor, radius = radius, center = center)
  drawCircle(Color.White.copy(alpha = 0.65f), radius = radius, center = center, style = Stroke(1.3f * density))

  symbolPaint.color = 0xFF06101B.toInt()
  symbolPaint.textSize = 15f * density
  val textY = center.y - (symbolPaint.descent() + symbolPaint.ascent()) * 0.5f
  drawContext.canvas.nativeCanvas.drawText(if (isPos) "+" else "−", center.x, textY, symbolPaint)
}

private fun DrawScope.drawParticle(
  p: com.example.physics.DynamicParticle,
  engine: com.example.physics.PhysicsEngine,
  camera: Camera2D,
  density: Float,
  symbolPaint: Paint,
  isSelected: Boolean,
  showVelocity: Boolean,
  showForce: Boolean,
) {
  val pos = camera.worldToScreen(p.x, p.y)
  val center = Offset(pos.x.toFloat(), pos.y.toFloat())
  val coreColor = Color(p.colorArgb)
  val radius = 8.5f * density

  // Velocity vector (from actual simulation velocity)
  if (showVelocity) {
    val speed = p.speed()
    if (speed > 1e-4) {
      val lenPx = (24.0 + 18.0 * speed).coerceIn(22.0, 74.0) * density
      val end = Offset(
        (center.x + (p.vx / speed) * lenPx).toFloat(),
        (center.y - (p.vy / speed) * lenPx).toFloat(),
      )
      drawArrow(center, end, VelocityVectorColor, strokeWidth = 2.0f * density, headLen = 7f * density)
    }
  }

  // Net Lorentz force vector (from actual engine Lorentz calculation)
  if (showForce) {
    val force = engine.computeNetForce(p)
    val fMag = force.magnitude()
    if (fMag > 1e-12) {
      // Logarithmic visual scaling so tiny & huge forces remain legible without misleading sign.
      val accelMag = fMag / p.m
      val lenPx = (20.0 + 16.0 * log10(1.0 + accelMag)).coerceIn(18.0, 72.0) * density
      val end = Offset(
        (center.x + (force.x / fMag) * lenPx).toFloat(),
        (center.y - (force.y / fMag) * lenPx).toFloat(),
      )
      drawArrow(center, end, ForceVectorColor, strokeWidth = 2.0f * density, headLen = 7f * density)
    }
  }

  // Glow halo
  drawCircle(
    brush = Brush.radialGradient(
      colors = listOf(coreColor.copy(alpha = 0.65f), Color.Transparent),
      center = center,
      radius = radius * 2.8f,
    ),
    radius = radius * 2.8f,
    center = center,
  )

  if (isSelected) {
    drawCircle(
      color = LabTextPrimary,
      radius = radius + 6f * density,
      center = center,
      style = Stroke(width = 2.0f * density),
    )
  }

  drawCircle(coreColor, radius = radius, center = center)
  drawCircle(Color.White, radius = radius * 0.38f, center = center)

  // Charge polarity badge above particle
  symbolPaint.color = 0xFFE6EDF7.toInt()
  symbolPaint.textSize = 10f * density
  drawContext.canvas.nativeCanvas.drawText(
    if (p.q >= 0.0) "+" else "−",
    center.x + radius * 1.15f,
    center.y - radius * 0.7f,
    symbolPaint,
  )
}

private fun DrawScope.drawSlingshotPreview(
  preview: SlingshotPreview,
  camera: Camera2D,
  density: Float,
  labelPaint: Paint,
) {
  val start = camera.worldToScreen(preview.startWorld.x, preview.startWorld.y)
  val end = camera.worldToScreen(preview.currentWorld.x, preview.currentWorld.y)
  val sOff = Offset(start.x.toFloat(), start.y.toFloat())
  val eOff = Offset(end.x.toFloat(), end.y.toFloat())

  drawCircle(LabCyan.copy(alpha = 0.35f), radius = 14f * density, center = sOff)
  drawCircle(LabCyan, radius = 6f * density, center = sOff)
  if ((eOff - sOff).getDistance() > 6f) {
    drawArrow(sOff, eOff, LabCyan, strokeWidth = 2.6f * density, headLen = 10f * density)
    val speed = preview.launchVelocity.magnitude()
    drawContext.canvas.nativeCanvas.drawText(
      "v = ${Formatters.formatScientific(speed, 2)} m/s",
      eOff.x + 10f * density,
      eOff.y - 8f * density,
      labelPaint,
    )
  }
}

private fun DrawScope.drawRectPreview(
  preview: RectPreview,
  camera: Camera2D,
  dashEffect: PathEffect,
  density: Float,
) {
  val a = camera.worldToScreen(preview.startWorld.x, preview.startWorld.y)
  val b = camera.worldToScreen(preview.currentWorld.x, preview.currentWorld.y)
  val left = min(a.x, b.x).toFloat()
  val top = min(a.y, b.y).toFloat()
  val width = abs(b.x - a.x).toFloat()
  val height = abs(b.y - a.y).toFloat()
  val fill = if (preview.isElectric) EFieldZoneFill else BFieldOutFill
  val border = if (preview.isElectric) EFieldZoneBorder else BFieldOutBorder

  drawRoundRect(
    color = fill,
    topLeft = Offset(left, top),
    size = Size(width, height),
    cornerRadius = CornerRadius(4f * density),
  )
  drawRoundRect(
    color = border,
    topLeft = Offset(left, top),
    size = Size(width, height),
    cornerRadius = CornerRadius(4f * density),
    style = Stroke(width = 2f * density, pathEffect = dashEffect),
  )
}

private fun DrawScope.drawScaleBar(camera: Camera2D, density: Float, labelPaint: Paint) {
  val desiredPx = 72.0 * density
  val rawMeters = desiredPx / camera.zoom
  val exp = floor(log10(rawMeters.coerceAtLeast(1e-6)))
  val base = 10.0.pow(exp)
  val frac = rawMeters / base
  val niceMeters = when {
    frac < 1.5 -> base
    frac < 3.5 -> 2.0 * base
    frac < 7.5 -> 5.0 * base
    else -> 10.0 * base
  }
  val barPx = (niceMeters * camera.zoom).toFloat()
  val x0 = 16f * density
  val y0 = size.height - 16f * density
  drawLine(LabTextMuted, Offset(x0, y0), Offset(x0 + barPx, y0), strokeWidth = 2f * density)
  drawLine(LabTextMuted, Offset(x0, y0 - 4f * density), Offset(x0, y0 + 4f * density), strokeWidth = 1.6f * density)
  drawLine(
    LabTextMuted,
    Offset(x0 + barPx, y0 - 4f * density),
    Offset(x0 + barPx, y0 + 4f * density),
    strokeWidth = 1.6f * density,
  )
  drawContext.canvas.nativeCanvas.drawText(
    Formatters.formatDistance(niceMeters),
    x0,
    y0 - 7f * density,
    labelPaint,
  )
}

private fun DrawScope.drawArrow(
  start: Offset,
  end: Offset,
  color: Color,
  strokeWidth: Float,
  headLen: Float,
) {
  drawLine(color = color, start = start, end = end, strokeWidth = strokeWidth, cap = StrokeCap.Round)
  val angle = atan2((end.y - start.y).toDouble(), (end.x - start.x).toDouble())
  val wingAngle = 0.52
  val p1 = Offset(
    (end.x - headLen * cos(angle - wingAngle)).toFloat(),
    (end.y - headLen * sin(angle - wingAngle)).toFloat(),
  )
  val p2 = Offset(
    (end.x - headLen * cos(angle + wingAngle)).toFloat(),
    (end.y - headLen * sin(angle + wingAngle)).toFloat(),
  )
  val path = Path().apply {
    moveTo(end.x, end.y)
    lineTo(p1.x, p1.y)
    lineTo(p2.x, p2.y)
    close()
  }
  drawPath(path, color = color)
}
