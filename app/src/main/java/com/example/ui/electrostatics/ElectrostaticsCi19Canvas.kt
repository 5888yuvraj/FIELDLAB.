package com.example.ui.electrostatics

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import com.example.physics.electromagnetism.ElectrostaticsAdvancedFacade
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

internal fun DrawScope.drawCi19Stage(
  mode: ElectrostaticsMode,
  uiState: ElectrostaticsUiState,
  accentColor: Color,
  secondaryCurveColor: Color,
  tertiaryCurveColor: Color,
  successColor: Color,
  warnColor: Color,
  axisColor: Color,
  surfaceColor: Color,
) {
  when (mode) {
    ElectrostaticsMode.CAPACITORS_PARALLEL -> {
      val r = ElectrostaticsAdvancedFacade.evaluateParallelCapacitors(
        uiState.c1Uf, uiState.c2Uf, uiState.c3Uf, uiState.capVoltageV,
      )
      drawBarPair(
        values = listOf(r.q1C * 1e6, r.q2C * 1e6, r.q3C * 1e6, r.qTotalC * 1e6),
        barColors = listOf(accentColor, secondaryCurveColor, tertiaryCurveColor, successColor),
        axisColor = axisColor,
      )
    }

    ElectrostaticsMode.CAPACITORS_DIELECTRICS -> {
      val r = ElectrostaticsAdvancedFacade.evaluateDielectricCapacitor(
        uiState.capAreaCm2, uiState.capSepMm, uiState.relativePermittivity,
        uiState.capVoltageV, uiState.dielectricInsertion, uiState.dielectricMode,
      )
      val left = size.width * 0.16f
      val right = size.width * 0.84f
      val w = right - left
      val topY = size.height * 0.28f
      val botY = size.height * 0.72f
      drawRect(surfaceColor, Offset(left, topY - 18f), Size(w, 18f))
      drawRect(accentColor, Offset(left, topY - 18f), Size(w, 18f), style = Stroke(2.5f))
      drawRect(surfaceColor, Offset(left, botY), Size(w, 18f))
      drawRect(secondaryCurveColor, Offset(left, botY), Size(w, 18f), style = Stroke(2.5f))
      val slabW = (w * r.insertionFraction).toFloat()
      if (slabW > 2f) {
        drawRect(tertiaryCurveColor.copy(alpha = 0.45f), Offset(left, topY + 4f), Size(slabW, botY - topY - 8f))
        drawRect(tertiaryCurveColor, Offset(left, topY + 4f), Size(slabW, botY - topY - 8f), style = Stroke(2.5f))
      }
      for (i in 1..6) {
        val x = left + w * i / 7f
        drawArrow(Offset(x, topY + 12f), Offset(x, botY - 12f), successColor.copy(alpha = 0.8f), 2.5f)
      }
    }

    ElectrostaticsMode.CAPACITOR_ENERGY -> {
      val xs = (0..24).map { it * uiState.capVoltageV / 24.0 }
      val ys = xs.map { v -> 0.5 * (uiState.c1Uf * 1e-6) * v * v * 1e3 }
      drawCurvePlot(xs, listOf(ys to accentColor), axisColor, highlightX = uiState.capVoltageV, highlightColor = successColor)
    }

    ElectrostaticsMode.FIELD_ENERGY_DENSITY,
    ElectrostaticsMode.CONDUCTOR_FORCES,
    ElectrostaticsMode.ELECTROSTATIC_PRESSURE -> {
      val r = ElectrostaticsAdvancedFacade.evaluateConductorForceAndPressure(
        uiState.capAreaCm2, uiState.capSepMm, uiState.capVoltageV, uiState.relativePermittivity,
      )
      val xs = (1..24).map { it * 20.0 }
      val ys = xs.map { v ->
        val e = v / (uiState.capSepMm * 1e-3)
        0.5 * 8.854e-12 * uiState.relativePermittivity * e * e
      }
      drawCurvePlot(xs, listOf(ys to accentColor), axisColor, highlightX = uiState.capVoltageV, highlightColor = if (r.pressurePa > 0) warnColor else successColor)
    }

    ElectrostaticsMode.ELECTROSTATIC_BREAKDOWN -> {
      val r = ElectrostaticsAdvancedFacade.evaluateBreakdown(
        uiState.breakdownMaterial, uiState.capSepMm, uiState.breakdownKv,
      )
      val cx = size.width * 0.5f
      val halfW = size.width * 0.34f
      val topY = size.height * 0.25f
      val botY = size.height * 0.75f
      val barColor = if (r.breakdownExceeded) warnColor else successColor
      drawLine(axisColor, Offset(cx - halfW, topY), Offset(cx + halfW, topY), strokeWidth = 10f)
      drawLine(axisColor, Offset(cx - halfW, botY), Offset(cx + halfW, botY), strokeWidth = 10f)
      val fillFrac = r.utilizationRatio.coerceIn(0.0, 1.0).toFloat()
      val gaugeW = size.width * 0.58f
      val gLeft = (size.width - gaugeW) * 0.5f
      val gY = size.height * 0.46f
      drawRect(surfaceColor, Offset(gLeft, gY), Size(gaugeW, 34f))
      drawRect(barColor.copy(alpha = 0.8f), Offset(gLeft, gY), Size(gaugeW * fillFrac, 34f))
      drawRect(axisColor, Offset(gLeft, gY), Size(gaugeW, 34f), style = Stroke(2f))
      if (r.breakdownExceeded) {
        val spark = Path().apply {
          moveTo(cx, topY + 6f)
          lineTo(cx - 22f, size.height * 0.38f)
          lineTo(cx + 18f, size.height * 0.5f)
          lineTo(cx - 16f, size.height * 0.62f)
          lineTo(cx, botY - 6f)
        }
        drawPath(spark, warnColor, style = Stroke(width = 5f))
      }
    }

    ElectrostaticsMode.METHOD_OF_IMAGES -> {
      val r = ElectrostaticsAdvancedFacade.evaluateMethodOfImages(
        uiState.imageGeometry, uiState.chargeNc, uiState.distanceM, uiState.sphereRadiusCm * 0.01,
      )
      val c = Offset(size.width * 0.5f, size.height * 0.5f)
      val scale = min(size.width, size.height) * 0.22f
      if (r.geometry == ElectrostaticsAdvancedFacade.ImageGeometry.GROUNDED_PLANE) {
        drawLine(successColor, Offset(c.x, size.height * 0.1f), Offset(c.x, size.height * 0.9f), strokeWidth = 6f)
      } else {
        val radPx = (uiState.sphereRadiusCm * 0.01).toFloat() * scale
        drawCircle(surfaceColor, radPx, c)
        drawCircle(successColor, radPx, c, style = Stroke(4f))
      }
      val realPx = Offset(c.x + r.realPosX.toFloat() * scale, c.y)
      val imgPx = Offset(c.x + r.imagePosX.toFloat() * scale, c.y)
      drawLine(axisColor, imgPx, realPx, strokeWidth = 2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f)))
      drawChargeDisc(realPx, 22f, r.realChargeC, if (r.realChargeC >= 0) Color(0xFFFB7185) else Color(0xFF60A5FA))
      drawChargeDisc(imgPx, 18f, r.imageChargeC, (if (r.imageChargeC >= 0) Color(0xFFFB7185) else Color(0xFF60A5FA)).copy(alpha = 0.65f))
    }

    ElectrostaticsMode.BOUNDARY_CONDITIONS -> {
      val r = ElectrostaticsAdvancedFacade.evaluateBoundaryConditions(
        uiState.appliedFieldVPerM, uiState.boundaryAngleDeg, uiState.epsR1, uiState.epsR2, uiState.sigmaFreeNcPerM2,
      )
      val midY = size.height * 0.5f
      val midX = size.width * 0.5f
      drawRect(accentColor.copy(alpha = 0.12f), Offset(0f, 0f), Size(size.width, midY))
      drawRect(secondaryCurveColor.copy(alpha = 0.12f), Offset(0f, midY), Size(size.width, midY))
      drawLine(axisColor, Offset(0f, midY), Offset(size.width, midY), strokeWidth = 4f)
      val th1 = Math.toRadians(r.theta1Deg)
      val th2 = Math.toRadians(r.theta2Deg)
      val len = min(size.width, size.height) * 0.34f
      val pStart = Offset(midX - (sin(th1) * len).toFloat(), midY + (cos(th1) * len).toFloat())
      val pMid = Offset(midX, midY)
      val pEnd = Offset(midX + (sin(th2) * len).toFloat(), midY - (cos(th2) * len).toFloat())
      drawArrow(pStart, pMid, accentColor, 5f)
      drawArrow(pMid, pEnd, tertiaryCurveColor, 5f)
    }

    ElectrostaticsMode.POISSONS_EQUATION,
    ElectrostaticsMode.LAPLACES_EQUATION -> {
      val r = ElectrostaticsAdvancedFacade.solveFiniteDifferenceBvp(
        uiState.bvpGridN, uiState.wallPotentialV, uiState.bvpChargeNcPerM3,
        uiState.relativePermittivity, isLaplace = mode == ElectrostaticsMode.LAPLACES_EQUATION,
      )
      drawScalarHeatmap(r.potentialGrid, r.nx, r.ny, accentColor, secondaryCurveColor)
    }

    ElectrostaticsMode.UNIQUENESS_THEOREM -> {
      val r = ElectrostaticsAdvancedFacade.verifyUniqueness(uiState.wallPotentialV, uiState.perturbedDeltaV)
      val diffGrid = DoubleArray(r.v1Grid.size) { i -> abs(r.v2Grid[i] - r.v1Grid[i]) }
      drawScalarHeatmap(diffGrid, r.nx, r.nx, tertiaryCurveColor, warnColor)
    }

    ElectrostaticsMode.MULTIPOLE_EXPANSION -> {
      val ratios = (2..12).map { it.toDouble() }
      val errMonoDip = ratios.map { rv ->
        ElectrostaticsAdvancedFacade.evaluateMultipoleDemo(abs(uiState.chargeNc).coerceAtLeast(1.0), uiState.dipoleSepCm, rv, uiState.dipolePotAngleDeg).monoDipErrorV
      }
      val errQuad = ratios.map { rv ->
        ElectrostaticsAdvancedFacade.evaluateMultipoleDemo(abs(uiState.chargeNc).coerceAtLeast(1.0), uiState.dipoleSepCm, rv, uiState.dipolePotAngleDeg).quadErrorV
      }
      drawCurvePlot(
        xs = ratios,
        series = listOf(errMonoDip to warnColor, errQuad to successColor),
        axisColor = axisColor,
        highlightX = uiState.multipoleROverA,
        highlightColor = accentColor,
      )
    }

    ElectrostaticsMode.ELECTRIC_QUADRUPOLES -> {
      val r = ElectrostaticsAdvancedFacade.evaluateQuadrupole(
        uiState.quadrupoleLayout, abs(uiState.chargeNc).coerceAtLeast(1.0),
        uiState.dipoleSepCm, uiState.distanceM, uiState.dipolePotAngleDeg,
      )
      val cx = size.width * 0.5f
      val cy = size.height * 0.5f
      val maxVal = r.angleProfile.maxOfOrNull { abs(it) }?.coerceAtLeast(1e-12) ?: 1.0
      val maxRad = min(size.width, size.height) * 0.36f
      val posPath = Path()
      val negPath = Path()
      var posStarted = false
      var negStarted = false
      for (i in r.angleProfile.indices) {
        val phi = PI * i / 18.0
        val v = r.angleProfile[i]
        val rad = (abs(v) / maxVal * maxRad).toFloat()
        val pt = Offset(cx + (cos(phi) * rad).toFloat(), cy - (sin(phi) * rad).toFloat())
        if (v >= 0.0) {
          if (!posStarted) { posPath.moveTo(cx, cy); posStarted = true }
          posPath.lineTo(pt.x, pt.y)
        } else {
          if (!negStarted) { negPath.moveTo(cx, cy); negStarted = true }
          negPath.lineTo(pt.x, pt.y)
        }
      }
      drawCircle(axisColor.copy(alpha = 0.35f), maxRad, Offset(cx, cy), style = Stroke(1.5f))
      drawPath(posPath, Color(0xFFFB7185), style = Stroke(4f))
      drawPath(negPath, Color(0xFF60A5FA), style = Stroke(4f))
    }

    ElectrostaticsMode.ENERGY_MINIMIZATION -> {
      val r = ElectrostaticsAdvancedFacade.evaluateEnergyMinimization(
        uiState.energyMinScenario, uiState.energyMinRatio, abs(uiState.chargeNc).coerceAtLeast(2.0),
      )
      drawCurvePlot(
        xs = r.curveX.toList(),
        series = listOf(r.curveU.map { it * 1e9 } to accentColor),
        axisColor = axisColor,
        highlightX = r.optimalParam,
        highlightColor = successColor,
      )
    }

    ElectrostaticsMode.NUMERICAL_SOLUTIONS,
    ElectrostaticsMode.FD_ELECTROSTATICS -> {
      val r = ElectrostaticsAdvancedFacade.solveFdManufacturedSinusoidal(uiState.bvpGridN)
      drawScalarHeatmap(r.potentialGrid, r.nx, r.ny, accentColor, successColor)
    }

    ElectrostaticsMode.FEM_ELECTROSTATICS -> {
      val r = ElectrostaticsAdvancedFacade.solveP1Fem2D(uiState.femNodes, uiState.femBenchmark, uiState.wallPotentialV)
      drawFemTriMeshHeatmap(r.potentialGrid, r.nNodesPerSide, accentColor, tertiaryCurveColor, axisColor)
    }

    else -> Unit
  }
}

private fun DrawScope.drawScalarHeatmap(
  grid: DoubleArray,
  nx: Int,
  ny: Int,
  lowColor: Color,
  highColor: Color,
) {
  val pad = min(size.width, size.height) * 0.08f
  val side = min(size.width - pad * 2f, size.height - pad * 2f)
  val left = (size.width - side) * 0.5f
  val top = (size.height - side) * 0.5f
  val minV = grid.minOrNull() ?: 0.0
  val maxV = grid.maxOrNull() ?: 1.0
  val span = max(1e-12, maxV - minV)
  val cellW = side / max(1, nx - 1)
  val cellH = side / max(1, ny - 1)
  for (iy in 0 until ny - 1) {
    for (ix in 0 until nx - 1) {
      val v = 0.25 * (
        grid[iy * nx + ix] + grid[iy * nx + ix + 1] +
          grid[(iy + 1) * nx + ix] + grid[(iy + 1) * nx + ix + 1]
        )
      val t = ((v - minV) / span).coerceIn(0.0, 1.0).toFloat()
      val c = lerpColor(lowColor.copy(alpha = 0.25f), highColor.copy(alpha = 0.92f), t)
      drawRect(c, Offset(left + ix * cellW, top + (ny - 2 - iy) * cellH), Size(cellW + 1f, cellH + 1f))
    }
  }
  drawRect(Color.White.copy(alpha = 0.35f), Offset(left, top), Size(side, side), style = Stroke(2f))
}

private fun DrawScope.drawFemTriMeshHeatmap(
  grid: DoubleArray,
  n: Int,
  lowColor: Color,
  highColor: Color,
  wireColor: Color,
) {
  val pad = min(size.width, size.height) * 0.08f
  val side = min(size.width - pad * 2f, size.height - pad * 2f)
  val left = (size.width - side) * 0.5f
  val top = (size.height - side) * 0.5f
  val minV = grid.minOrNull() ?: 0.0
  val maxV = grid.maxOrNull() ?: 1.0
  val span = max(1e-12, maxV - minV)
  val step = side / max(1, n - 1)

  fun pt(ix: Int, iy: Int) = Offset(left + ix * step, top + (n - 1 - iy) * step)
  fun fillTri(i0: Int, i1: Int, i2: Int, p0: Offset, p1: Offset, p2: Offset) {
    val avg = (grid[i0] + grid[i1] + grid[i2]) / 3.0
    val t = ((avg - minV) / span).coerceIn(0.0, 1.0).toFloat()
    val path = Path().apply {
      moveTo(p0.x, p0.y); lineTo(p1.x, p1.y); lineTo(p2.x, p2.y); close()
    }
    drawPath(path, lerpColor(lowColor.copy(alpha = 0.25f), highColor.copy(alpha = 0.9f), t))
    drawPath(path, wireColor.copy(alpha = 0.45f), style = Stroke(1.2f))
  }

  for (iy in 0 until n - 1) {
    for (ix in 0 until n - 1) {
      val i00 = iy * n + ix
      val i10 = iy * n + ix + 1
      val i01 = (iy + 1) * n + ix
      val i11 = (iy + 1) * n + ix + 1
      val p00 = pt(ix, iy); val p10 = pt(ix + 1, iy)
      val p01 = pt(ix, iy + 1); val p11 = pt(ix + 1, iy + 1)
      fillTri(i00, i10, i11, p00, p10, p11)
      fillTri(i00, i11, i01, p00, p11, p01)
    }
  }
}

private fun lerpColor(a: Color, b: Color, t: Float): Color = Color(
  red = a.red + (b.red - a.red) * t,
  green = a.green + (b.green - a.green) * t,
  blue = a.blue + (b.blue - a.blue) * t,
  alpha = a.alpha + (b.alpha - a.alpha) * t,
)
