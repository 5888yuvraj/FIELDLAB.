package com.example.ui.waves

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.physics.waves.PolarizationIncidentKind
import com.example.ui.theme.GridMajorColor
import com.example.ui.theme.GridMinorColor
import com.example.ui.theme.LabAmberSoft
import com.example.ui.theme.LabBorderSubtle
import com.example.ui.theme.LabCanvasBg
import com.example.ui.theme.LabCoral
import com.example.ui.theme.LabCyan
import com.example.ui.theme.LabEmerald
import com.example.ui.theme.LabSurface
import com.example.ui.theme.LabSurfaceElevated
import com.example.ui.theme.LabTextMuted
import com.example.ui.theme.LabTextPrimary
import com.example.ui.theme.LabTextSecondary
import com.example.ui.theme.MonoReadoutStyle
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Animated 3D-style transverse field visualization:
 * - Left pane: oblique `+z` propagation wave showing orthogonal `Eₓ`, `Eᵧ`, and resultant `E` vectors.
 * - Right pane: end-on `x–y` plane tracing the exact tip trajectory (line, circle, ellipse, or unpolarized).
 */
@Composable
fun WavePolarization3DFieldCard(
  controller: WavePolarizationController,
  uiState: WavePolarizationUiState,
  modifier: Modifier = Modifier,
) {
  val contentDesc = stringResource(R.string.cd_w36_field_canvas)
  val dash = remember { PathEffect.dashPathEffect(floatArrayOf(6f, 5f), 0f) }
  val exPath = remember { Path() }
  val eyPath = remember { Path() }
  val tipPath = remember { Path() }
  val tracePath = remember { Path() }

  val trajectory = remember(
    uiState.incidentKind,
    uiState.amplitudeX,
    uiState.amplitudeY,
    uiState.phaseDiffDeg,
  ) {
    controller.engine.sampleTrajectory(96)
  }

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w36_field_canvas_card"),
  ) {
    Column(
      modifier = Modifier.padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = stringResource(R.string.w36_title_field),
          style = MaterialTheme.typography.titleSmall,
          color = LabTextPrimary,
          fontWeight = FontWeight.SemiBold,
        )
        Surface(
          shape = RoundedCornerShape(999.dp),
          color = LabSurfaceElevated,
          border = BorderStroke(1.dp, LabBorderSubtle),
        ) {
          Text(
            text = uiState.polarizationState.label,
            style = MonoReadoutStyle.copy(fontSize = 9.5.sp),
            color = LabCyan,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
          )
        }
      }

      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(205.dp)
          .clip(RoundedCornerShape(10.dp))
          .background(LabCanvasBg)
          .semantics { contentDescription = contentDesc }
          .testTag("w36_field_canvas"),
      ) {
        val tick = controller.canvasTick.longValue
        @Suppress("UNUSED_EXPRESSION")
        tick

        val w = size.width
        val h = size.height
        val splitX = w * 0.61f
        val p = controller.engine.parameters
        val t = controller.engine.timeSeconds
        val isUnpol = p.incidentKind == PolarizationIncidentKind.UNPOLARIZED

        // Divider between 3D view and x-y end-on trace
        drawLine(GridMajorColor.copy(alpha = 0.7f), Offset(splitX, 10f), Offset(splitX, h - 10f), strokeWidth = 1.2f, pathEffect = dash)

        // --- LEFT: oblique 3D propagation along +z ---
        val zStart = Offset(24.dp.toPx(), h * 0.56f)
        val zEnd = Offset(splitX - 24.dp.toPx(), h * 0.44f)
        val axisDx = zEnd.x - zStart.x
        val axisDy = zEnd.y - zStart.y
        val scale = h * 0.27f

        // Oblique +x basis vector (tilted slightly forward/down-right) and +y (vertical up)
        val xBasis = Offset(0.42f * scale, 0.24f * scale)
        val yBasis = Offset(0f, -scale)

        // +z propagation axis with arrowhead
        drawLine(GridMajorColor, zStart, zEnd, strokeWidth = 1.6f)
        drawLine(GridMajorColor, zEnd, Offset(zEnd.x - 8f, zEnd.y - 4f), strokeWidth = 1.6f)
        drawLine(GridMajorColor, zEnd, Offset(zEnd.x - 7f, zEnd.y + 6f), strokeWidth = 1.6f)

        val segments = 64
        val kSpan = 3.6 * PI // nearly 2 full wavelengths shown along +z
        exPath.reset()
        eyPath.reset()
        tipPath.reset()

        for (i in 0..segments) {
          val u = i.toFloat() / segments.toFloat()
          val base = Offset(zStart.x + axisDx * u, zStart.y + axisDy * u)
          val kz = u * kSpan
          val (exVal, eyVal) = if (isUnpol) {
            val pseudo = t * 5.0 + kz * 1.7 + sin(u * 19.0 + t * 3.1) * 2.2
            val a = 0.85 * sin(p.angularFrequencyRadPerS * t - kz)
            (a * cos(pseudo)) to (a * sin(pseudo))
          } else {
            val f = controller.engine.fieldAt(tSeconds = t, spatialPhaseRad = kz)
            f.ex to f.ey
          }
          val px = base.x + xBasis.x * exVal.toFloat()
          val py = base.y + xBasis.y * exVal.toFloat()
          val qx = base.x + yBasis.x * eyVal.toFloat()
          val qy = base.y + yBasis.y * eyVal.toFloat()
          val tx = base.x + xBasis.x * exVal.toFloat() + yBasis.x * eyVal.toFloat()
          val ty = base.y + xBasis.y * exVal.toFloat() + yBasis.y * eyVal.toFloat()

          if (i == 0) {
            exPath.moveTo(px, py)
            eyPath.moveTo(qx, qy)
            tipPath.moveTo(tx, ty)
          } else {
            exPath.lineTo(px, py)
            eyPath.lineTo(qx, qy)
            tipPath.lineTo(tx, ty)
          }

          if (i % 4 == 0) {
            drawLine(LabCyan.copy(alpha = 0.55f), base, Offset(tx, ty), strokeWidth = 1.5f)
            drawCircle(LabCyan.copy(alpha = 0.85f), radius = 2.1f, center = Offset(tx, ty))
          }
        }

        if (!isUnpol) {
          drawPath(exPath, LabAmberSoft.copy(alpha = 0.65f), style = Stroke(width = 1.5.dp.toPx()))
          drawPath(eyPath, LabEmerald.copy(alpha = 0.65f), style = Stroke(width = 1.5.dp.toPx()))
        }
        drawPath(tipPath, LabCyan, style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))

        // Highlight front-plane live E vector
        val frontSample = controller.engine.fieldAt(tSeconds = t, spatialPhaseRad = 0.0)
        val fEx = if (isUnpol) 0.8 * cos(t * 7.3) else frontSample.ex
        val fEy = if (isUnpol) 0.8 * sin(t * 7.3 + 0.9 * sin(t * 4.1)) else frontSample.ey
        val frontTip = Offset(
          zStart.x + xBasis.x * fEx.toFloat() + yBasis.x * fEy.toFloat(),
          zStart.y + xBasis.y * fEx.toFloat() + yBasis.y * fEy.toFloat(),
        )
        drawLine(LabCoral, zStart, frontTip, strokeWidth = 2.8.dp.toPx(), cap = StrokeCap.Round)
        drawCircle(LabCoral, radius = 3.8.dp.toPx(), center = frontTip)

        // --- RIGHT: synchronized x-y end-on trajectory plane ---
        val cx = splitX + (w - splitX) * 0.5f
        val cy = h * 0.5f
        val rMax = minOf((w - splitX) * 0.36f, h * 0.36f)

        drawCircle(GridMinorColor, radius = rMax, center = Offset(cx, cy), style = Stroke(width = 1f))
        drawLine(GridMajorColor, Offset(cx - rMax - 8f, cy), Offset(cx + rMax + 8f, cy), strokeWidth = 1f)
        drawLine(GridMajorColor, Offset(cx, cy - rMax - 8f), Offset(cx, cy + rMax + 8f), strokeWidth = 1f)

        if (isUnpol) {
          // Random-orientation spokes emphasizing unpolarized transverse oscillation
          for (s in 0 until 8) {
            val ang = s * (PI / 8.0) + t * 0.65
            val len = rMax * (0.65f + 0.25f * sin(t * 3.1 + s * 1.4).toFloat())
            drawLine(
              LabCyan.copy(alpha = 0.38f),
              Offset(cx - (cos(ang) * len).toFloat(), cy + (sin(ang) * len).toFloat()),
              Offset(cx + (cos(ang) * len).toFloat(), cy - (sin(ang) * len).toFloat()),
              strokeWidth = 1.6f,
              cap = StrokeCap.Round,
            )
          }
        } else {
          tracePath.reset()
          trajectory.forEachIndexed { idx, pt ->
            val px = cx + pt.ex.toFloat() * rMax
            val py = cy - pt.ey.toFloat() * rMax
            if (idx == 0) tracePath.moveTo(px, py) else tracePath.lineTo(px, py)
          }
          drawPath(tracePath, LabCyan.copy(alpha = 0.9f), style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))

          // Orthogonal component projections & live vector tip
          val tx = cx + fEx.toFloat() * rMax
          val ty = cy - fEy.toFloat() * rMax
          drawLine(LabAmberSoft.copy(alpha = 0.85f), Offset(cx, cy), Offset(tx, cy), strokeWidth = 2.dp.toPx())
          drawLine(LabEmerald.copy(alpha = 0.85f), Offset(cx, cy), Offset(cx, ty), strokeWidth = 2.dp.toPx())
          drawLine(GridMajorColor, Offset(tx, cy), Offset(tx, ty), strokeWidth = 1f, pathEffect = dash)
          drawLine(GridMajorColor, Offset(cx, ty), Offset(tx, ty), strokeWidth = 1f, pathEffect = dash)
          drawLine(LabCoral, Offset(cx, cy), Offset(tx, ty), strokeWidth = 2.6.dp.toPx(), cap = StrokeCap.Round)
          drawCircle(LabCoral, radius = 4.dp.toPx(), center = Offset(tx, ty))
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        W36LegendDot(LabCyan, "Total E (+z prop.)")
        W36LegendDot(LabAmberSoft, "Eₓ")
        W36LegendDot(LabEmerald, "Eᵧ")
        W36LegendDot(LabCoral, "Live tip")
      }
      Text(
        text = stringResource(R.string.w36_field_note),
        style = MaterialTheme.typography.bodySmall,
        color = LabTextMuted,
      )
    }
  }
}

/** Polarizer/analyzer transmission-axis diagram + Malus's law intensity curve over `0°..180°`. */
@Composable
fun WavePolarizationMalusCard(
  controller: WavePolarizationController,
  uiState: WavePolarizationUiState,
  modifier: Modifier = Modifier,
) {
  val contentDesc = stringResource(R.string.cd_w36_malus_canvas)
  val curvePath = remember { Path() }
  val fillPath = remember { Path() }
  val dash = remember { PathEffect.dashPathEffect(floatArrayOf(6f, 5f), 0f) }

  val curve = remember(
    uiState.incidentKind,
    uiState.amplitudeX,
    uiState.amplitudeY,
    uiState.phaseDiffDeg,
    uiState.polarizerAxisDeg,
  ) {
    controller.engine.sampleMalusCurve(91)
  }

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w36_malus_card"),
  ) {
    Column(
      modifier = Modifier.padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = stringResource(R.string.w36_title_malus),
          style = MaterialTheme.typography.titleSmall,
          color = LabTextPrimary,
          fontWeight = FontWeight.SemiBold,
        )
        Text(
          text = String.format(Locale.US, "I₂/I₀ = %.0f%%", uiState.polarizerResult.totalTransmissionFraction * 100.0),
          style = MonoReadoutStyle.copy(fontSize = 10.5.sp),
          color = LabEmerald,
        )
      }

      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(145.dp)
          .clip(RoundedCornerShape(10.dp))
          .background(LabCanvasBg)
          .semantics { contentDescription = contentDesc }
          .testTag("w36_malus_canvas"),
      ) {
        val w = size.width
        val h = size.height
        val leftW = w * 0.42f

        // --- LEFT: Polarizer 1 & Analyzer 2 orientation discs ---
        val rDisc = minOf(leftW * 0.21f, h * 0.30f)
        val c1 = Offset(leftW * 0.28f, h * 0.46f)
        val c2 = Offset(leftW * 0.72f, h * 0.46f)
        val polRad = uiState.polarizerAxisDeg * PI / 180.0
        val anaRad = uiState.analyzerAxisDeg * PI / 180.0

        drawCircle(LabSurfaceElevated, rDisc, c1)
        drawCircle(LabAmberSoft.copy(alpha = 0.85f), rDisc, c1, style = Stroke(width = 1.6.dp.toPx()))
        drawLine(
          LabAmberSoft,
          Offset(c1.x - (cos(polRad) * rDisc * 0.82).toFloat(), c1.y + (sin(polRad) * rDisc * 0.82).toFloat()),
          Offset(c1.x + (cos(polRad) * rDisc * 0.82).toFloat(), c1.y - (sin(polRad) * rDisc * 0.82).toFloat()),
          strokeWidth = 2.6.dp.toPx(),
          cap = StrokeCap.Round,
        )

        drawCircle(LabSurfaceElevated, rDisc, c2)
        drawCircle(LabCyan.copy(alpha = 0.85f), rDisc, c2, style = Stroke(width = 1.6.dp.toPx()))
        drawLine(
          LabCyan,
          Offset(c2.x - (cos(anaRad) * rDisc * 0.82).toFloat(), c2.y + (sin(anaRad) * rDisc * 0.82).toFloat()),
          Offset(c2.x + (cos(anaRad) * rDisc * 0.82).toFloat(), c2.y - (sin(anaRad) * rDisc * 0.82).toFloat()),
          strokeWidth = 2.6.dp.toPx(),
          cap = StrokeCap.Round,
        )

        // Transmission bars beneath discs (I₁/I₀ and I₂/I₀)
        val barTop = h * 0.80f
        val barH = 10.dp.toPx()
        val f1 = uiState.polarizerResult.polarizerTransmissionFraction.toFloat()
        val f2 = uiState.polarizerResult.totalTransmissionFraction.toFloat()
        drawRect(GridMinorColor, Offset(c1.x - rDisc, barTop), Size(rDisc * 2f, barH))
        drawRect(LabAmberSoft, Offset(c1.x - rDisc, barTop), Size(rDisc * 2f * f1, barH))
        drawRect(GridMinorColor, Offset(c2.x - rDisc, barTop), Size(rDisc * 2f, barH))
        drawRect(LabEmerald, Offset(c2.x - rDisc, barTop), Size(rDisc * 2f * f2, barH))

        // --- RIGHT: Malus curve I₂/I₀ vs analyzer angle θ₂ ---
        val padL = leftW + 10.dp.toPx()
        val padR = 12.dp.toPx()
        val padT = 14.dp.toPx()
        val padB = 18.dp.toPx()
        val plotW = w - padL - padR
        val plotH = h - padT - padB
        val baseY = padT + plotH

        for (i in 0..4) {
          val gy = padT + plotH * (i / 4f)
          drawLine(GridMinorColor, Offset(padL, gy), Offset(w - padR, gy), strokeWidth = 1f)
        }
        drawLine(GridMajorColor, Offset(padL, baseY), Offset(w - padR, baseY), strokeWidth = 1.2f)

        // I₀/2 reference line for unpolarized light
        if (uiState.incidentKind == PolarizationIncidentKind.UNPOLARIZED) {
          val halfY = baseY - 0.5f * plotH
          drawLine(LabAmberSoft.copy(alpha = 0.7f), Offset(padL, halfY), Offset(w - padR, halfY), strokeWidth = 1.3f, pathEffect = dash)
        }

        curvePath.reset()
        fillPath.reset()
        curve.forEachIndexed { idx, (deg, norm) ->
          val x = padL + (deg / 180.0).toFloat() * plotW
          val y = baseY - norm.toFloat().coerceIn(0f, 1f) * plotH
          if (idx == 0) {
            curvePath.moveTo(x, y)
            fillPath.moveTo(x, baseY)
            fillPath.lineTo(x, y)
          } else {
            curvePath.lineTo(x, y)
            fillPath.lineTo(x, y)
          }
        }
        fillPath.lineTo(w - padR, baseY)
        fillPath.close()
        drawPath(fillPath, LabCyan.copy(alpha = 0.16f))
        drawPath(curvePath, LabCyan, style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))

        // Live analyzer dot
        val curX = padL + (uiState.analyzerAxisDeg / 180.0).toFloat() * plotW
        val curY = baseY - uiState.polarizerResult.totalTransmissionFraction.toFloat().coerceIn(0f, 1f) * plotH
        drawLine(LabEmerald.copy(alpha = 0.6f), Offset(curX, baseY), Offset(curX, curY), strokeWidth = 1.3f, pathEffect = dash)
        drawCircle(LabEmerald, radius = 4.5.dp.toPx(), center = Offset(curX, curY))
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text("P₁=${uiState.polarizerAxisDeg.toInt()}° · A₂=${uiState.analyzerAxisDeg.toInt()}°", style = MonoReadoutStyle.copy(fontSize = 9.5.sp), color = LabTextMuted)
        Text("Δθ=${String.format(Locale.US, "%.0f°", uiState.polarizerResult.relativeAngleDeg)} · θ₂: 0° → 180°", style = MonoReadoutStyle.copy(fontSize = 9.5.sp), color = LabTextMuted)
      }
    }
  }
}

/** Brewster-angle reflection schematic showing s/p polarization and Fresnel reflectances. */
@Composable
fun WavePolarizationBrewsterCard(
  uiState: WavePolarizationUiState,
  modifier: Modifier = Modifier,
) {
  val contentDesc = stringResource(R.string.cd_w36_brewster_canvas)
  val dash = remember { PathEffect.dashPathEffect(floatArrayOf(6f, 5f), 0f) }
  val res = uiState.brewsterResult

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LabSurface,
    border = BorderStroke(1.dp, LabBorderSubtle),
    modifier = modifier.fillMaxWidth().testTag("w36_brewster_card"),
  ) {
    Column(
      modifier = Modifier.padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = stringResource(R.string.w36_title_brewster),
          style = MaterialTheme.typography.titleSmall,
          color = LabTextPrimary,
          fontWeight = FontWeight.SemiBold,
        )
        Text(
          text = when {
            res.isTotalInternalReflection -> "TIR!"
            res.isAtBrewsterAngle -> "θ_B · 100% s-pol"
            else -> String.format(Locale.US, "θ_B = %.1f°", res.brewsterAngleDeg)
          },
          style = MonoReadoutStyle.copy(fontSize = 10.sp),
          color = when {
            res.isTotalInternalReflection -> LabCoral
            res.isAtBrewsterAngle -> LabEmerald
            else -> LabAmberSoft
          },
        )
      }

      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(145.dp)
          .clip(RoundedCornerShape(10.dp))
          .background(LabCanvasBg)
          .semantics { contentDescription = contentDesc }
          .testTag("w36_brewster_canvas"),
      ) {
        val w = size.width
        val h = size.height
        val hitX = w * 0.42f
        val midY = h * 0.52f
        val rayLen = minOf(hitX * 0.85f, h * 0.46f)

        // Medium 2 shading (denser when n₂ > n₁)
        val mediumAlpha = ((uiState.refractiveIndex2 - 1.0) / 1.5).toFloat().coerceIn(0.06f, 0.28f)
        drawRect(LabCyan.copy(alpha = mediumAlpha), Offset(0f, midY), Size(w, h - midY))
        drawLine(LabTextMuted.copy(alpha = 0.7f), Offset(0f, midY), Offset(w, midY), strokeWidth = 1.6f)
        drawLine(GridMajorColor, Offset(hitX, 8f), Offset(hitX, h - 8f), strokeWidth = 1.2f, pathEffect = dash)

        val thetaI = res.incidentAngleRad
        val incStart = Offset(hitX - (sin(thetaI) * rayLen).toFloat(), midY - (cos(thetaI) * rayLen).toFloat())
        val refEnd = Offset(hitX + (sin(thetaI) * rayLen).toFloat(), midY - (cos(thetaI) * rayLen).toFloat())

        // Incident & reflected rays
        drawLine(LabCyan, incStart, Offset(hitX, midY), strokeWidth = 2.4.dp.toPx(), cap = StrokeCap.Round)
        drawLine(LabAmberSoft, Offset(hitX, midY), refEnd, strokeWidth = 2.2.dp.toPx(), cap = StrokeCap.Round)

        // s-polarization dots along reflected ray
        for (k in 1..3) {
          val f = k * 0.26f
          drawCircle(
            LabAmberSoft,
            radius = 2.8.dp.toPx(),
            center = Offset(hitX + (refEnd.x - hitX) * f, midY + (refEnd.y - midY) * f),
          )
        }

        // Transmitted ray + right-angle marker at Brewster's angle
        res.refractedAngleRad?.let { thetaT ->
          val trEnd = Offset(hitX + (sin(thetaT) * rayLen).toFloat(), midY + (cos(thetaT) * rayLen).toFloat())
          drawLine(LabEmerald, Offset(hitX, midY), trEnd, strokeWidth = 2.2.dp.toPx(), cap = StrokeCap.Round)
          if (res.isAtBrewsterAngle) {
            val m = 10.dp.toPx()
            val ur = Offset(sin(thetaI).toFloat(), -cos(thetaI).toFloat())
            val ut = Offset(sin(thetaT).toFloat(), cos(thetaT).toFloat())
            val p1 = Offset(hitX + ur.x * m, midY + ur.y * m)
            val p2 = Offset(p1.x + ut.x * m, p1.y + ut.y * m)
            val p3 = Offset(hitX + ut.x * m, midY + ut.y * m)
            drawLine(LabEmerald, p1, p2, strokeWidth = 1.6f)
            drawLine(LabEmerald, p2, p3, strokeWidth = 1.6f)
          }
        }

        // Mini R_s / R_p / DoP_R bars on right side
        val bx = w * 0.78f
        val bw = w * 0.17f
        val bh = 12.dp.toPx()
        drawRect(GridMinorColor, Offset(bx, h * 0.22f), Size(bw, bh))
        drawRect(LabAmberSoft, Offset(bx, h * 0.22f), Size(bw * res.reflectanceS.toFloat(), bh))
        drawRect(GridMinorColor, Offset(bx, h * 0.44f), Size(bw, bh))
        drawRect(LabCoral, Offset(bx, h * 0.44f), Size(bw * res.reflectanceP.toFloat(), bh))
        drawRect(GridMinorColor, Offset(bx, h * 0.66f), Size(bw, bh))
        drawRect(LabEmerald, Offset(bx, h * 0.66f), Size(bw * res.reflectedDegreeOfPolarization.toFloat(), bh))
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text("R_s=${String.format(Locale.US, "%.0f%%", res.reflectanceS * 100)} · R_p=${String.format(Locale.US, "%.1f%%", res.reflectanceP * 100)}", style = MonoReadoutStyle.copy(fontSize = 9.5.sp), color = LabTextSecondary)
        Text("DoP_R=${String.format(Locale.US, "%.0f%%", res.reflectedDegreeOfPolarization * 100)} (n₁=${String.format(Locale.US, "%.2f", uiState.refractiveIndex1)}, n₂=${String.format(Locale.US, "%.2f", uiState.refractiveIndex2)})", style = MonoReadoutStyle.copy(fontSize = 9.5.sp), color = LabEmerald)
      }
    }
  }
}

@Composable
private fun W36LegendDot(color: Color, label: String) {
  Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
    Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(color))
    Text(label, style = MaterialTheme.typography.labelSmall, color = LabTextSecondary, fontSize = 10.sp)
  }
}
