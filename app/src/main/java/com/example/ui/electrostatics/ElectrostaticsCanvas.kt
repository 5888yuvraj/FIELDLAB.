package com.example.ui.electrostatics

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
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.physics.electromagnetism.ElectrostaticsChargeFacade
import com.example.physics.electromagnetism.ElectrostaticsFieldFacade
import com.example.ui.designsystem.LabTokens
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

private val POS_COLOR = Color(0xFFFB7185) // coral red for +q
private val NEG_COLOR = Color(0xFF60A5FA) // sky blue for −q
private val NEU_COLOR = Color(0xFF94A3B8) // slate for neutral

@Composable
fun ElectrostaticsStageCanvas(
  mode: ElectrostaticsMode,
  uiState: ElectrostaticsUiState,
  accentColor: Color,
  contentDescription: String,
  modifier: Modifier = Modifier,
) {
  val colors = LabTokens.colors
  val gridColor = colors.borderSubtle.copy(alpha = 0.35f)
  val axisColor = colors.textMuted.copy(alpha = 0.55f)
  val warnColor = colors.warning
  val secondaryCurveColor = colors.branches.optics
  val tertiaryCurveColor = colors.branches.acoustics
  val successColor = colors.success

  Canvas(
    modifier = modifier
      .fillMaxSize()
      .clip(RoundedCornerShape(10.dp))
      .background(colors.surfaceContainer.copy(alpha = 0.45f))
      .border(1.dp, colors.borderSubtle.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
      .semantics { this.contentDescription = contentDescription },
  ) {
    drawSubtleGrid(gridColor)

    when (mode) {
      ElectrostaticsMode.ELECTRIC_CHARGE -> {
        val snap = ElectrostaticsChargeFacade.evaluateCharge(uiState.chargeNc)
        val c = Offset(size.width * 0.5f, size.height * 0.5f)
        val radius = min(size.width, size.height) * 0.14f
        val qColor = chargeColor(snap.chargeC)
        if (abs(snap.chargeC) > 1e-18) {
          val sign = if (snap.chargeC > 0) 1f else -1f
          for (i in 0 until 12) {
            val ang = (2.0 * PI * i / 12.0).toFloat()
            val p1 = Offset(c.x + cos(ang) * radius * 1.15f, c.y + sin(ang) * radius * 1.15f)
            val p2 = Offset(c.x + cos(ang) * radius * 2.5f, c.y + sin(ang) * radius * 2.5f)
            drawArrow(
              start = if (sign > 0) p1 else p2,
              end = if (sign > 0) p2 else p1,
              color = accentColor.copy(alpha = 0.78f),
              strokeWidth = 3f,
            )
          }
        }
        drawChargeDisc(c, radius, snap.chargeC, qColor)
      }

      ElectrostaticsMode.POSITIVE_NEGATIVE -> {
        val snap = ElectrostaticsChargeFacade.evaluatePolarityInteraction(uiState.q1Nc, uiState.q2Nc, uiState.distanceM)
        val cy = size.height * 0.5f
        val span = (uiState.distanceM / 2.6).coerceIn(0.2, 0.8).toFloat() * size.width * 0.62f
        val p1 = Offset(size.width * 0.5f - span * 0.5f, cy)
        val p2 = Offset(size.width * 0.5f + span * 0.5f, cy)
        val r = min(size.width, size.height) * 0.085f
        drawLine(axisColor, p1, p2, strokeWidth = 2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f)))
        if (snap.forceMagnitudeN > 1e-18) {
          val fLen = (size.width * 0.14f).coerceAtLeast(38f)
          val dir = if (snap.isAttractive) 1f else -1f
          drawArrow(p1 + Offset(dir * r * 1.1f, 0f), p1 + Offset(dir * (r * 1.1f + fLen * 0.75f), 0f), successColor, 4.5f)
          drawArrow(p2 - Offset(dir * r * 1.1f, 0f), p2 - Offset(dir * (r * 1.1f + fLen * 0.75f), 0f), successColor, 4.5f)
        }
        drawChargeDisc(p1, r, snap.q1C, chargeColor(snap.q1C))
        drawChargeDisc(p2, r, snap.q2C, chargeColor(snap.q2C))
      }

      ElectrostaticsMode.CHARGE_CONSERVATION -> {
        val snap = ElectrostaticsChargeFacade.evaluateConservation(uiState.q1Nc, uiState.q2Nc, uiState.transferNc)
        drawBarPair(
          values = listOf(snap.q1BeforeC, snap.q2BeforeC, snap.q1AfterC, snap.q2AfterC),
          barColors = listOf(chargeColor(snap.q1BeforeC), chargeColor(snap.q2BeforeC), accentColor, secondaryCurveColor),
          axisColor = axisColor,
        )
      }

      ElectrostaticsMode.CHARGE_QUANTIZATION -> {
        val snap = ElectrostaticsChargeFacade.evaluateQuantization(uiState.quantMultE)
        val cy = size.height * 0.52f
        val left = size.width * 0.1f
        val right = size.width * 0.9f
        drawLine(axisColor, Offset(left, cy), Offset(right, cy), strokeWidth = 2.5f)
        val minN = snap.result.nearestIntegerCount - 2
        val maxN = snap.result.nearestIntegerCount + 2
        val span = (maxN - minN).toFloat().coerceAtLeast(1f)
        for (k in minN..maxN) {
          val x = left + ((k - minN) / span) * (right - left)
          drawLine(accentColor.copy(alpha = 0.6f), Offset(x, cy - 26f), Offset(x, cy + 26f), strokeWidth = 3f)
          drawCircle(accentColor.copy(alpha = 0.3f), radius = 10f, center = Offset(x, cy))
        }
        val markerX = left + (((snap.result.elementaryCountExact - minN) / span).toFloat().coerceIn(0f, 1f)) * (right - left)
        val markerColor = if (snap.result.isQuantized) successColor else warnColor
        drawCircle(markerColor, radius = 14f, center = Offset(markerX, cy))
        drawCircle(Color.White.copy(alpha = 0.9f), radius = 5f, center = Offset(markerX, cy))
      }

      ElectrostaticsMode.CONDUCTORS_INSULATORS -> {
        val snap = ElectrostaticsChargeFacade.evaluateMaterial(uiState.material)
        val pad = size.width * 0.1f
        val barH = 38f
        val cy = size.height * 0.48f
        val trackW = size.width - 2 * pad
        drawRect(colors.surface, Offset(pad, cy - barH / 2), Size(trackW, barH))
        drawRect(NEG_COLOR.copy(alpha = 0.35f), Offset(pad, cy - barH / 2), Size(trackW * 0.46f, barH))
        drawRect(warnColor.copy(alpha = 0.35f), Offset(pad + trackW * 0.46f, cy - barH / 2), Size(trackW * 0.34f, barH))
        drawRect(successColor.copy(alpha = 0.4f), Offset(pad + trackW * 0.8f, cy - barH / 2), Size(trackW * 0.2f, barH))
        val mx = pad + trackW * snap.barFraction.toFloat()
        drawLine(accentColor, Offset(mx, cy - barH), Offset(mx, cy + barH), strokeWidth = 5f, cap = StrokeCap.Round)
        drawCircle(accentColor, radius = 9f, center = Offset(mx, cy))
      }

      ElectrostaticsMode.CHARGING_FRICTION -> {
        val snap = ElectrostaticsChargeFacade.evaluateFriction(uiState.frictionPair, uiState.frictionStrokes)
        val cy = size.height * 0.5f
        val r = min(size.width, size.height) * 0.13f
        val left = Offset(size.width * 0.30f, cy)
        val right = Offset(size.width * 0.70f, cy)
        if (snap.strokes > 0) {
          drawArrow(left + Offset(r * 1.15f, -12f), right - Offset(r * 1.15f, 12f), NEG_COLOR, 4f)
        }
        drawChargeDisc(left, r, snap.chargeAC, chargeColor(snap.chargeAC))
        drawChargeDisc(right, r, snap.chargeBC, chargeColor(snap.chargeBC))
      }

      ElectrostaticsMode.CHARGING_CONDUCTION -> {
        val snap = ElectrostaticsChargeFacade.evaluateConduction(uiState.q1Nc, uiState.q2Nc, uiState.condR1Cm, uiState.condR2Cm)
        val cy = size.height * 0.5f
        val scale = min(size.width, size.height) * 0.0085f
        val r1 = (uiState.condR1Cm.toFloat() * scale).coerceIn(22f, 70f)
        val r2 = (uiState.condR2Cm.toFloat() * scale).coerceIn(22f, 70f)
        val c1 = Offset(size.width * 0.30f, cy)
        val c2 = Offset(size.width * 0.70f, cy)
        drawLine(accentColor.copy(alpha = 0.75f), c1, c2, strokeWidth = 5f)
        drawChargeDisc(c1, r1, snap.q1AfterC, chargeColor(snap.q1AfterC))
        drawChargeDisc(c2, r2, snap.q2AfterC, chargeColor(snap.q2AfterC))
      }

      ElectrostaticsMode.CHARGING_INDUCTION -> {
        val snap = ElectrostaticsChargeFacade.evaluateInduction(uiState.inductionStep, uiState.rodChargeNc)
        val cy = size.height * 0.5f
        val sc = Offset(size.width * 0.56f, cy)
        val r = min(size.width, size.height) * 0.19f
        if (snap.rodPresent) {
          drawRoundRect(
            color = chargeColor(snap.rodChargeC),
            topLeft = Offset(size.width * 0.14f, cy - r * 0.3f),
            size = Size(size.width * 0.16f, r * 0.6f),
          )
        }
        drawCircle(colors.surface, r, sc)
        drawCircle(accentColor, r, sc, style = Stroke(width = 4f))
        if (abs(snap.nearSideInducedC) > 1e-18) {
          drawChargeDisc(Offset(sc.x - r * 0.58f, cy), r * 0.22f, snap.nearSideInducedC, chargeColor(snap.nearSideInducedC))
        }
        if (abs(snap.farSideInducedC) > 1e-18) {
          drawChargeDisc(Offset(sc.x + r * 0.58f, cy), r * 0.22f, snap.farSideInducedC, chargeColor(snap.farSideInducedC))
        }
        if (snap.grounded) {
          val gx = sc.x + r
          drawLine(successColor, Offset(gx, cy), Offset(gx + 48f, cy), strokeWidth = 4f)
          drawLine(successColor, Offset(gx + 48f, cy), Offset(gx + 48f, cy + 56f), strokeWidth = 4f)
          drawLine(successColor, Offset(gx + 28f, cy + 56f), Offset(gx + 68f, cy + 56f), strokeWidth = 4f)
          drawLine(successColor, Offset(gx + 36f, cy + 68f), Offset(gx + 60f, cy + 68f), strokeWidth = 3f)
        }
      }

      ElectrostaticsMode.ELECTROSTATIC_EQUILIBRIUM -> {
        val snap = ElectrostaticsChargeFacade.evaluateEquilibrium(uiState.chargeNc, uiState.sphereRadiusCm)
        drawCurvePlot(
          xs = snap.profileRadiiRatio,
          series = listOf(snap.profileFieldVPerM to accentColor),
          axisColor = axisColor,
          highlightX = 1.0,
          highlightColor = warnColor,
        )
      }

      ElectrostaticsMode.COULOMBS_LAW -> {
        val snap = ElectrostaticsChargeFacade.evaluateCoulombLaw(uiState.q1Nc, uiState.q2Nc, uiState.distanceM, uiState.relativePermittivity)
        drawCurvePlot(
          xs = snap.curveRM,
          series = listOf(snap.curveForceN to accentColor),
          axisColor = axisColor,
          highlightX = snap.distanceM,
          highlightColor = successColor,
        )
      }

      ElectrostaticsMode.SUPERPOSITION_FORCES -> {
        val snap = ElectrostaticsChargeFacade.evaluateSuperposition(uiState.q1Nc, uiState.q2Nc, uiState.q3Nc, uiState.testChargeNc, uiState.probeXM, uiState.probeYM.coerceAtMost(0.4))
        fun toPx(x: Double, y: Double): Offset = Offset(
          x = (size.width * 0.5 + x * size.width * 0.34).toFloat(),
          y = (size.height * 0.5 - y * size.height * 0.38).toFloat(),
        )
        val tPt = toPx(snap.target.positionM.x, snap.target.positionM.y)
        val maxF = max(1e-12, max(snap.netMagnitudeN, snap.individualForcesN.maxOfOrNull { it.magnitude() } ?: 0.0))
        val vecScale = min(size.width, size.height) * 0.28 / maxF
        snap.individualForcesN.forEach { fv ->
          if (fv.magnitude() > 1e-18) {
            drawArrow(tPt, Offset((tPt.x + fv.x * vecScale).toFloat(), (tPt.y - fv.y * vecScale).toFloat()), secondaryCurveColor.copy(alpha = 0.72f), 3f)
          }
        }
        if (snap.netMagnitudeN > 1e-18) {
          drawArrow(tPt, Offset((tPt.x + snap.netForceN.x * vecScale).toFloat(), (tPt.y - snap.netForceN.y * vecScale).toFloat()), accentColor, 5.5f)
        }
        snap.sources.forEach { src ->
          drawChargeDisc(toPx(src.positionM.x, src.positionM.y), 18f, src.chargeC, chargeColor(src.chargeC))
        }
        drawChargeDisc(tPt, 14f, snap.target.chargeC, successColor)
      }

      ElectrostaticsMode.CONTINUOUS_CHARGE_DIST -> {
        val snap = ElectrostaticsChargeFacade.evaluateContinuousForce(uiState.lineLengthM, uiState.chargeNc, uiState.testChargeNc, uiState.probeXM, uiState.probeYM)
        drawCurvePlot(
          xs = snap.profileYM,
          series = listOf(snap.profileForceN to accentColor),
          axisColor = axisColor,
          highlightX = snap.probePosM.y,
          highlightColor = warnColor,
        )
      }

      ElectrostaticsMode.ELECTRIC_FIELD -> {
        val snap = ElectrostaticsFieldFacade.evaluateFieldDefinition(uiState.chargeNc, uiState.testChargeNc, uiState.distanceM)
        val cy = size.height * 0.5f
        val src = Offset(size.width * 0.28f, cy)
        val obs = Offset(size.width * (0.38f + (uiState.distanceM / 2.6).toFloat() * 0.42f), cy)
        drawLine(axisColor, src, obs, strokeWidth = 2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f)))
        val dir = if (snap.electricFieldVPerM.x >= 0) 1f else -1f
        drawArrow(obs, obs + Offset(dir * 72f, 0f), accentColor, 5f)
        drawArrow(obs + Offset(0f, 18f), obs + Offset(dir * (18f + (uiState.testChargeNc / 20.0).toFloat() * 68f), 18f), successColor, 4f)
        drawChargeDisc(src, 26f, snap.sourceChargeC, chargeColor(snap.sourceChargeC))
        drawCircle(successColor, 10f, obs)
      }

      ElectrostaticsMode.ELECTRIC_FIELD_STRENGTH -> {
        val snap = ElectrostaticsFieldFacade.evaluateFieldStrength(uiState.chargeNc, uiState.distanceM, uiState.relativePermittivity)
        drawCurvePlot(
          xs = snap.curveRM,
          series = listOf(snap.curveEVPerM to accentColor),
          axisColor = axisColor,
          highlightX = snap.distanceM,
          highlightColor = successColor,
        )
      }

      ElectrostaticsMode.ELECTRIC_DIPOLES,
      ElectrostaticsMode.DIPOLE_MOMENT -> {
        val snap = ElectrostaticsFieldFacade.evaluateDipoleGeometry(uiState.dipoleChargeNc, uiState.dipoleSepCm, uiState.dipoleOrientationDeg)
        val c = Offset(size.width * 0.5f, size.height * 0.5f)
        val th = Math.toRadians(snap.orientationDeg)
        val arm = min(size.width, size.height) * 0.24f
        val pPos = Offset(c.x + (cos(th) * arm).toFloat(), c.y - (sin(th) * arm).toFloat())
        val pNeg = Offset(c.x - (cos(th) * arm).toFloat(), c.y + (sin(th) * arm).toFloat())
        drawLine(axisColor, pNeg, pPos, strokeWidth = 3f)
        drawArrow(pNeg, pPos, accentColor, 5.5f)
        drawChargeDisc(pNeg, 20f, -snap.chargeC, NEG_COLOR)
        drawChargeDisc(pPos, 20f, snap.chargeC, POS_COLOR)
      }

      ElectrostaticsMode.DIPOLE_FIELD -> {
        val snap = ElectrostaticsFieldFacade.evaluateDipoleField(uiState.dipoleChargeNc, uiState.dipoleSepCm, uiState.dipoleDistanceOverD, uiState.dipoleIsAxial)
        drawCurvePlot(
          xs = snap.curveRByD,
          series = listOf(snap.curveExact to accentColor, snap.curveFarField to warnColor),
          axisColor = axisColor,
          highlightX = uiState.dipoleDistanceOverD,
          highlightColor = successColor,
        )
      }

      ElectrostaticsMode.DIPOLE_UNIFORM_FIELD,
      ElectrostaticsMode.DIPOLE_TORQUE -> {
        val snap = ElectrostaticsFieldFacade.evaluateDipoleUniformField(uiState.dipoleChargeNc * 0.5, uiState.uniformFieldVPerM, uiState.dipoleOrientationDeg)
        if (mode == ElectrostaticsMode.DIPOLE_TORQUE) {
          drawCurvePlot(
            xs = snap.anglesDeg,
            series = listOf(snap.torqueCurveNm to accentColor),
            axisColor = axisColor,
            highlightX = snap.angleDeg,
            highlightColor = warnColor,
          )
        } else {
          drawCurvePlot(
            xs = snap.anglesDeg,
            series = listOf(snap.energyCurveJ to secondaryCurveColor),
            axisColor = axisColor,
            highlightX = snap.angleDeg,
            highlightColor = successColor,
          )
        }
      }

      ElectrostaticsMode.LINE_CHARGE_FIELD -> {
        val snap = ElectrostaticsFieldFacade.evaluateLineChargeField(uiState.lineLengthM, uiState.linearDensityNcPerM, uiState.distanceM)
        drawCurvePlot(
          xs = snap.profileRM,
          series = listOf(snap.profileFinite to accentColor, snap.profileInfinite to warnColor),
          axisColor = axisColor,
          highlightX = snap.radialDistanceM,
          highlightColor = successColor,
        )
      }

      ElectrostaticsMode.CHARGED_RING_FIELD -> {
        val snap = ElectrostaticsFieldFacade.evaluateRingField(uiState.chargeNc, uiState.distRadiusM, uiState.zM)
        drawCurvePlot(
          xs = snap.profileZM,
          series = listOf(snap.profileEz to accentColor),
          axisColor = axisColor,
          highlightX = snap.zM,
          highlightColor = successColor,
        )
      }

      ElectrostaticsMode.CHARGED_DISC_FIELD -> {
        val snap = ElectrostaticsFieldFacade.evaluateDiscField(uiState.surfaceSigmaNcPerM2, uiState.distRadiusM, uiState.zM)
        drawCurvePlot(
          xs = snap.profileZM,
          series = listOf(snap.profileEz to accentColor),
          axisColor = axisColor,
          highlightX = snap.zM,
          highlightColor = successColor,
        )
      }

      ElectrostaticsMode.PLANE_SHEET_FIELD -> {
        val snap = ElectrostaticsFieldFacade.evaluatePlaneSheetField(uiState.surfaceSigmaNcPerM2, uiState.zM, uiState.relativePermittivity)
        drawCurvePlot(
          xs = snap.profileZM,
          series = listOf(snap.profileEz to accentColor),
          axisColor = axisColor,
          highlightX = snap.zM,
          highlightColor = warnColor,
        )
      }

      ElectrostaticsMode.CONTINUOUS_DISTRIBUTIONS_FIELD -> {
        val snap = ElectrostaticsFieldFacade.evaluateContinuousComparison(
          uiState.activeDistribution,
          abs(uiState.chargeNc).coerceAtLeast(1.0),
          uiState.distRadiusM,
          abs(uiState.zM).coerceAtLeast(0.15),
        )
        drawCurvePlot(
          xs = snap.profileZM,
          series = listOf(
            snap.lineCurve to secondaryCurveColor,
            snap.ringCurve to accentColor,
            snap.discCurve to successColor,
            snap.sheetCurve to tertiaryCurveColor,
          ),
          axisColor = axisColor,
          highlightX = snap.zM,
          highlightColor = warnColor,
        )
      }

      ElectrostaticsMode.ELECTRIC_FIELD_LINES -> {
        val snap = ElectrostaticsFieldFacade.evaluateFieldLines(uiState.fieldLinePreset, abs(uiState.chargeNc).coerceAtLeast(1.0), uiState.probeXM, uiState.probeYM)
        fun toPx(x: Double, y: Double): Offset = Offset(
          x = (size.width * 0.5 + (x / 1.55) * size.width * 0.48).toFloat(),
          y = (size.height * 0.5 - (y / 1.45) * size.height * 0.46).toFloat(),
        )
        snap.streamlines.forEach { pts ->
          val path = Path()
          pts.forEachIndexed { idx, (x, y) ->
            val p = toPx(x, y)
            if (idx == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
          }
          drawPath(path, accentColor.copy(alpha = 0.72f), style = Stroke(width = 2.6f, cap = StrokeCap.Round))
        }
        snap.charges.forEach { c ->
          drawChargeDisc(toPx(c.positionM.x, c.positionM.y), 18f, c.chargeC, chargeColor(c.chargeC))
        }
        val probePx = toPx(snap.probePosM.first, snap.probePosM.second)
        drawCircle(successColor, 8f, probePx)
      }

      ElectrostaticsMode.ELECTRIC_FLUX -> {
        val snap = ElectrostaticsFieldFacade.evaluateElectricFlux(uiState.uniformFieldVPerM, uiState.fluxAreaM2, uiState.fluxAngleDeg)
        drawCurvePlot(
          xs = snap.anglesDeg,
          series = listOf(snap.fluxCurve to accentColor),
          axisColor = axisColor,
          highlightX = snap.angleDeg,
          highlightColor = successColor,
        )
      }

      ElectrostaticsMode.GAUSS_LAW -> {
        val snap = ElectrostaticsFieldFacade.evaluateGaussLaw(uiState.gaussEncNc, uiState.gaussOutNc, uiState.gaussRadiusM, uiState.relativePermittivity)
        drawCurvePlot(
          xs = snap.solidSphereProfileR,
          series = listOf(snap.solidSphereE to accentColor),
          axisColor = axisColor,
          highlightX = 1.0,
          highlightColor = warnColor,
        )
      }

      else -> drawCi18Stage(
        mode = mode,
        uiState = uiState,
        accentColor = accentColor,
        secondaryCurveColor = secondaryCurveColor,
        tertiaryCurveColor = tertiaryCurveColor,
        successColor = successColor,
        warnColor = warnColor,
        axisColor = axisColor,
        surfaceColor = colors.surface,
      )
    }
  }
}

private fun chargeColor(q: Double): Color = when {
  abs(q) < 1e-18 -> NEU_COLOR
  q > 0.0 -> POS_COLOR
  else -> NEG_COLOR
}

internal fun DrawScope.drawSubtleGrid(color: Color) {
  val cols = 8
  val rows = 6
  for (i in 1 until cols) {
    val x = size.width * i / cols
    drawLine(color, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
  }
  for (j in 1 until rows) {
    val y = size.height * j / rows
    drawLine(color, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
  }
}

internal fun DrawScope.drawChargeDisc(center: Offset, radius: Float, q: Double, color: Color) {
  drawCircle(color.copy(alpha = 0.25f), radius = radius * 1.35f, center = center)
  drawCircle(color, radius = radius, center = center)
  val bar = radius * 0.45f
  drawLine(Color.White, Offset(center.x - bar, center.y), Offset(center.x + bar, center.y), strokeWidth = 3.5f, cap = StrokeCap.Round)
  if (q > 1e-18) {
    drawLine(Color.White, Offset(center.x, center.y - bar), Offset(center.x, center.y + bar), strokeWidth = 3.5f, cap = StrokeCap.Round)
  }
}

internal fun DrawScope.drawArrow(start: Offset, end: Offset, color: Color, strokeWidth: Float) {
  drawLine(color, start, end, strokeWidth = strokeWidth, cap = StrokeCap.Round)
  val dx = end.x - start.x
  val dy = end.y - start.y
  val len = kotlin.math.sqrt(dx * dx + dy * dy)
  if (len < 1f) return
  val ux = dx / len
  val uy = dy / len
  val head = min(16f, len * 0.35f)
  val left = Offset(end.x - head * ux + head * 0.45f * uy, end.y - head * uy - head * 0.45f * ux)
  val right = Offset(end.x - head * ux - head * 0.45f * uy, end.y - head * uy + head * 0.45f * ux)
  drawLine(color, end, left, strokeWidth = strokeWidth, cap = StrokeCap.Round)
  drawLine(color, end, right, strokeWidth = strokeWidth, cap = StrokeCap.Round)
}

internal fun DrawScope.drawBarPair(values: List<Double>, barColors: List<Color>, axisColor: Color) {
  val padX = size.width * 0.1f
  val midY = size.height * 0.55f
  val maxAbs = max(1e-12, values.maxOfOrNull { abs(it) } ?: 1.0)
  val slotW = (size.width - 2 * padX) / values.size
  drawLine(axisColor, Offset(padX, midY), Offset(size.width - padX, midY), strokeWidth = 2f)
  values.forEachIndexed { idx, v ->
    val h = ((v / maxAbs) * size.height * 0.35).toFloat()
    val x = padX + idx * slotW + slotW * 0.18f
    val w = slotW * 0.64f
    val top = if (h >= 0) midY - h else midY
    drawRect(barColors.getOrElse(idx) { NEU_COLOR }, Offset(x, top), Size(w, abs(h).coerceAtLeast(3f)))
  }
}

internal fun DrawScope.drawCurvePlot(
  xs: List<Double>,
  series: List<Pair<List<Double>, Color>>,
  axisColor: Color,
  highlightX: Double? = null,
  highlightColor: Color = Color.Yellow,
) {
  if (xs.size < 2) return
  val padL = size.width * 0.09f
  val padR = size.width * 0.06f
  val padT = size.height * 0.1f
  val padB = size.height * 0.12f
  val w = size.width - padL - padR
  val h = size.height - padT - padB
  val minX = xs.minOrNull() ?: 0.0
  val maxX = xs.maxOrNull() ?: 1.0
  val spanX = max(1e-9, maxX - minX)
  val allY = series.flatMap { it.first }
  val minY = min(0.0, allY.minOrNull() ?: 0.0)
  val maxY = max(1e-9, max(0.0, allY.maxOrNull() ?: 1.0))
  val spanY = max(1e-9, maxY - minY)

  fun px(x: Double, y: Double): Offset = Offset(
    x = (padL + ((x - minX) / spanX) * w).toFloat(),
    y = (padT + h - ((y - minY) / spanY) * h).toFloat(),
  )

  val zeroY = px(minX, 0.0).y
  drawLine(axisColor, Offset(padL, zeroY), Offset(padL + w, zeroY), strokeWidth = 2f)
  drawLine(axisColor, Offset(padL, padT), Offset(padL, padT + h), strokeWidth = 2f)

  series.forEach { (ys, color) ->
    val path = Path()
    val count = min(xs.size, ys.size)
    for (i in 0 until count) {
      val pt = px(xs[i], ys[i])
      if (i == 0) path.moveTo(pt.x, pt.y) else path.lineTo(pt.x, pt.y)
    }
    drawPath(path, color, style = Stroke(width = 4f, cap = StrokeCap.Round))
  }

  if (highlightX != null && highlightX in minX..maxX) {
    val hx = px(highlightX, 0.0).x
    drawLine(highlightColor.copy(alpha = 0.7f), Offset(hx, padT), Offset(hx, padT + h), strokeWidth = 2.5f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f)))
    series.firstOrNull()?.first?.let { primary ->
      val idx = xs.indices.minByOrNull { abs(xs[it] - highlightX) } ?: 0
      val pt = px(xs[idx], primary.getOrElse(idx) { 0.0 })
      drawCircle(highlightColor, radius = 8f, center = pt)
    }
  }
}
