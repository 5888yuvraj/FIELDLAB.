package com.example.ui.magnetism

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.physics.electromagnetism.EmResult
import com.example.physics.electromagnetism.MagnetismFacade
import com.example.physics.electromagnetism.MagnetismFacade.MagneticSample
import com.example.ui.designsystem.LabTokens
import com.example.ui.electrostatics.drawBarPair
import com.example.ui.electrostatics.drawCurvePlot
import com.example.ui.electrostatics.drawSubtleGrid
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun MagnetismStageCanvas(
  mode: MagnetismMode,
  s: MagnetismUiState,
  accentColor: Color,
  contentDescription: String,
  modifier: Modifier = Modifier,
) {
  val colors = LabTokens.colors
  val gridColor = colors.borderSubtle.copy(alpha = 0.35f)
  val axisColor = colors.textMuted.copy(alpha = 0.55f)
  val warnColor = colors.warning
  val successColor = colors.success
  val secondaryColor = colors.branches.circuits

  Canvas(
    modifier = modifier
      .fillMaxSize()
      .clip(RoundedCornerShape(10.dp))
      .background(colors.surfaceContainer.copy(alpha = 0.45f))
      .border(1.dp, colors.borderSubtle.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
      .semantics { this.contentDescription = contentDescription },
  ) {
    drawSubtleGrid(gridColor)
    val cx = size.width * 0.5f
    val cy = size.height * 0.5f
    val rad = minOf(size.width, size.height) * 0.42f

    when (mode) {
      MagnetismMode.MAGNETIC_FIELDS, MagnetismMode.MAGNETIC_FIELD_STRENGTH -> {
        val spacing = size.width / 7f
        val rows = 5
        for (i in 1..6) {
          for (j in 1..rows) {
            val y = size.height * j / (rows + 1f)
            val x = spacing * i
            val len = (18f + (s.bMt / 100.0).coerceIn(0.1, 1.5).toFloat() * 18f)
            drawLine(accentColor, Offset(x - len * 0.5f, y), Offset(x + len * 0.5f, y), 3.5f)
            drawCircle(successColor, 4.5f, Offset(x + len * 0.5f, y))
          }
        }
      }
      MagnetismMode.MAGNETIC_FLUX -> {
        val r = (MagnetismFacade.evaluateFlux(s.bMt, s.areaCm2, s.angleDeg) as? EmResult.Ok)?.value ?: return@Canvas
        drawCurvePlot(r.anglesDeg.toList(), listOf(r.fluxCurveMwb.toList() to accentColor), axisColor, highlightX = s.angleDeg, highlightColor = warnColor)
      }
      MagnetismMode.MAGNETIC_FIELD_LINES -> {
        val loops = MagnetismFacade.evaluateDipoleFieldLines(5)
        loops.forEach { loop ->
          val p = Path()
          loop.xs.indices.forEach { i ->
            val x = cx + (loop.xs[i] * rad).toFloat()
            val y = cy - (loop.ys[i] * rad).toFloat()
            if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
          }
          drawPath(p, accentColor.copy(alpha = 0.8f), style = Stroke(3f))
        }
        drawRect(warnColor, Offset(cx - 22f, cy - 34f), Size(44f, 34f))
        drawRect(secondaryColor, Offset(cx - 22f, cy), Size(44f, 34f))
      }
      MagnetismMode.MAGNETIC_POLES -> {
        val r = (MagnetismFacade.evaluatePoleForce(s.poleStrength, s.poleStrength, s.sepCm, s.likePoles) as? EmResult.Ok)?.value ?: return@Canvas
        drawCurvePlot(r.distanceSweepCm.toList(), listOf(r.forceSweepMn.toList() to (if (r.attractive) successColor else warnColor)), axisColor, highlightX = s.sepCm, highlightColor = accentColor)
      }
      MagnetismMode.MAGNETIC_DIPOLES -> {
        val r = (MagnetismFacade.evaluateDipoleField(s.momentAM2, s.sepCm) as? EmResult.Ok)?.value ?: return@Canvas
        drawCurvePlot(r.rAxisM.map { it * 100.0 }, listOf(r.bOnAxisCurveUt.toList() to accentColor, r.bEquatorialCurveUt.toList() to warnColor), axisColor, highlightX = s.sepCm, highlightColor = successColor)
      }
      MagnetismMode.BAR_MAGNET_FIELD -> {
        val r = (MagnetismFacade.evaluateBarMagnet(s.barLenCm, s.barRadCm, s.barMKApm, s.barProbeZCm) as? EmResult.Ok)?.value ?: return@Canvas
        drawCurvePlot(r.zAxisCm.toList(), listOf(r.bExactMt.toList() to accentColor, r.bDipoleMt.toList() to warnColor.copy(alpha = 0.75f)), axisColor, highlightX = s.barProbeZCm, highlightColor = successColor)
      }
      MagnetismMode.EARTH_MAGNETIC_FIELD -> {
        val r = (MagnetismFacade.evaluateEarthField(s.latitudeDeg) as? EmResult.Ok)?.value ?: return@Canvas
        drawCurvePlot(r.latSweepDeg.toList(), listOf(r.dipSweepDeg.toList() to accentColor), axisColor, highlightX = s.latitudeDeg, highlightColor = warnColor)
      }
      MagnetismMode.MAGNETIC_MATERIALS, MagnetismMode.DIAMAGNETISM, MagnetismMode.PARAMAGNETISM, MagnetismMode.FERROMAGNETISM -> {
        val smp = when (mode) {
          MagnetismMode.DIAMAGNETISM -> MagneticSample.BISMUTH
          MagnetismMode.PARAMAGNETISM -> MagneticSample.PLATINUM
          MagnetismMode.FERROMAGNETISM -> MagneticSample.SOFT_IRON
          else -> s.sample
        }
        val r = (MagnetismFacade.evaluateMaterial(smp, s.hAPerM, s.tempK) as? EmResult.Ok)?.value ?: return@Canvas
        drawCurvePlot(r.tempsK.toList(), listOf(r.chiCurve.toList() to accentColor), axisColor, highlightX = s.tempK, highlightColor = warnColor)
      }
      MagnetismMode.MAGNETIC_DOMAINS -> {
        val r = MagnetismFacade.evaluateDomains(s.hAPerM)
        drawCurvePlot(r.hSweep.toList(), listOf(r.mFracSweep.toList() to accentColor), axisColor, highlightX = s.hAPerM, highlightColor = successColor)
      }
      MagnetismMode.MAGNETIC_HYSTERESIS -> {
        val r = (MagnetismFacade.evaluateHysteresis(s.hAPerM.coerceAtLeast(s.hcAPerM * 1.5), s.hcAPerM, s.bSatT) as? EmResult.Ok)?.value ?: return@Canvas
        val path = Path()
        val hScale = (size.width * 0.42f) / r.hPeakAPerM.toFloat()
        val bScale = (size.height * 0.4f) / r.bSatT.toFloat()
        r.hForward.indices.forEach { i ->
          val x = cx + r.hForward[i].toFloat() * hScale
          val y = cy - r.bForward[i].toFloat() * bScale
          if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        r.hReverse.indices.forEach { i ->
          val x = cx + r.hReverse[i].toFloat() * hScale
          val y = cy - r.bReverse[i].toFloat() * bScale
          path.lineTo(x, y)
        }
        path.close()
        drawLine(axisColor, Offset(0f, cy), Offset(size.width, cy), 2f)
        drawLine(axisColor, Offset(cx, 0f), Offset(cx, size.height), 2f)
        drawPath(path, accentColor.copy(alpha = 0.22f))
        drawPath(path, accentColor, style = Stroke(4f))
      }
      MagnetismMode.MAGNETIC_FORCE_MOVING_CHARGES, MagnetismMode.MOTION_UNIFORM_B, MagnetismMode.HELICAL_MOTION -> {
        val r = (MagnetismFacade.evaluateChargedMotion(s.bMt, s.speedKmps, if (mode == MagnetismMode.MOTION_UNIFORM_B) 90.0 else s.pitchDeg, s.isProton) as? EmResult.Ok)?.value ?: return@Canvas
        val p = Path()
        if (mode == MagnetismMode.HELICAL_MOTION) {
          val maxZ = r.zs.maxOrNull()?.coerceAtLeast(1e-12) ?: 1.0
          val maxR = r.motion.larmorRadiusM.coerceAtLeast(1e-12)
          r.xs.indices.forEach { i ->
            val x = size.width * 0.1f + (r.zs[i] / maxZ).toFloat() * size.width * 0.8f
            val y = cy - (r.ys[i] / maxR).toFloat() * size.height * 0.34f
            if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
          }
        } else {
          val maxR = r.motion.larmorRadiusM.coerceAtLeast(1e-12)
          r.xs.indices.forEach { i ->
            val x = cx + (r.xs[i] / maxR).toFloat() * rad * 0.85f
            val y = cy - (r.ys[i] / maxR).toFloat() * rad * 0.85f
            if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
          }
        }
        drawPath(p, accentColor, style = Stroke(4f))
      }
      MagnetismMode.MASS_SPECTROMETER -> {
        val r = (MagnetismFacade.evaluateMassSpectrometer(s.bMt, s.accelV, s.massU) as? EmResult.Ok)?.value ?: return@Canvas
        drawBarPair(r.isotopeRadiiCm.toList(), listOf(accentColor, warnColor, successColor, secondaryColor), axisColor)
      }
      MagnetismMode.CYCLOTRON -> {
        val r = (MagnetismFacade.evaluateCyclotron(s.cycBT, s.cycDeeKv, s.cycRadiusCm) as? EmResult.Ok)?.value ?: return@Canvas
        drawCircle(secondaryColor.copy(alpha = 0.25f), rad, Offset(cx, cy), style = Stroke(4f))
        val p = Path()
        val sc = rad / r.maxRadiusM.toFloat()
        r.xs.indices.forEach { i ->
          val x = cx + r.xs[i].toFloat() * sc
          val y = cy - r.ys[i].toFloat() * sc
          if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
        }
        drawPath(p, accentColor, style = Stroke(3.5f))
      }
      MagnetismMode.FORCE_ON_WIRES, MagnetismMode.FORCE_PARALLEL_CURRENTS -> {
        val r = (MagnetismFacade.evaluateWireForces(s.wireI1A, s.wireI2A, s.wireLenM, s.bMt, s.sepCm, s.angleDeg) as? EmResult.Ok)?.value ?: return@Canvas
        drawCurvePlot(r.separationsCm.toList(), listOf(r.forcePerMSweepMn.toList() to (if (r.attractive) successColor else warnColor)), axisColor, highlightX = s.sepCm, highlightColor = accentColor)
      }
      MagnetismMode.MAGNETIC_MOMENT, MagnetismMode.TORQUE_CURRENT_LOOP, MagnetismMode.DIPOLE_IN_FIELD -> {
        val angs = (0..180).map { it * 2.0 }
        val uCurve = angs.map { a -> -cos(a * PI / 180.0) }
        val tCurve = angs.map { a -> sin(a * PI / 180.0) }
        drawCurvePlot(angs, listOf(uCurve to accentColor, tCurve to warnColor), axisColor, highlightX = s.angleDeg, highlightColor = successColor)
      }
      else -> drawAdvStage(mode, s, accentColor, warnColor, successColor, secondaryColor, axisColor)
    }
  }
}
