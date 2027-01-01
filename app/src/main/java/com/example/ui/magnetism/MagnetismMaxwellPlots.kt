package com.example.ui.magnetism

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import com.example.physics.electromagnetism.AdvancedEmFacade
import com.example.physics.electromagnetism.EmDevicesAndMaxwellWavesFacade
import com.example.physics.electromagnetism.EmResult
import com.example.ui.electrostatics.drawBarPair
import com.example.ui.electrostatics.drawCurvePlot
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin

internal fun DrawScope.drawBoundaryInterface(
  a: MagnetismAdvState,
  accent: Color,
  warn: Color,
  success: Color,
  axis: Color,
) {
  val r = (AdvancedEmFacade.evaluateIndependentBoundary(
    epsR1 = a.bcEpsR1, epsR2 = a.bcEpsR2,
    e1NormVPerM = a.bcE1Norm, e1TangVPerM = a.bcE1Tang,
    e2NormVPerM = a.bcE2Norm, e2TangVPerM = a.bcE2Tang,
    sigmaFreeCPerM2 = a.bcSigmaNc * 1e-9,
    muR1 = a.bcMuR1, muR2 = a.bcMuR2,
    b1NormT = a.bcB1Norm, b1TangT = a.bcB1Tang,
    b2NormT = a.bcB2Norm, b2TangT = a.bcB2Tang,
    kFreeAPerM = a.bcKFree,
  ) as? EmResult.Ok)?.value ?: return

  val midY = size.height * 0.5f
  val cx = size.width * 0.5f
  val ok = if (a.bcElectricTab) r.electrostatic.satisfied else r.magnetostatic.satisfied
  // Draw medium 1 (bottom) and medium 2 (top) bands
  drawRect(accent.copy(alpha = 0.09f), Offset(0f, midY), Size(size.width, midY))
  drawRect(warn.copy(alpha = 0.09f), Offset(0f, 0f), Size(size.width, midY))
  drawLine(if (ok) success else warn, Offset(0f, midY), Offset(size.width, midY), 4f)
  drawLine(axis, Offset(cx, 12f), Offset(cx, size.height - 12f), 1.5f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f)))

  val v1x = if (a.bcElectricTab) a.bcE1Tang else a.bcB1Tang
  val v1y = if (a.bcElectricTab) a.bcE1Norm else a.bcB1Norm
  val v2x = if (a.bcElectricTab) a.bcE2Tang else a.bcB2Tang
  val v2y = if (a.bcElectricTab) a.bcE2Norm else a.bcB2Norm
  val maxMag = maxOf(kotlin.math.hypot(v1x, v1y), kotlin.math.hypot(v2x, v2y), 1e-9)
  val scale = (minOf(size.width, size.height) * 0.36f) / maxMag.toFloat()

  // Medium 1 vector ending at interface center (cx, midY)
  val p1Start = Offset(cx - (v1x * scale).toFloat(), midY + (v1y * scale).toFloat())
  val p2End = Offset(cx + (v2x * scale).toFloat(), midY - (v2y * scale).toFloat())
  drawLine(accent, p1Start, Offset(cx, midY), 5f)
  drawCircle(accent, 6f, p1Start)
  drawLine(if (ok) success else warn, Offset(cx, midY), p2End, 5f)
  drawCircle(if (ok) success else warn, 6f, p2End)
}

internal fun DrawScope.drawCavitySpectrum(
  a: MagnetismAdvState,
  accent: Color,
  warn: Color,
  axis: Color,
) {
  val r = (AdvancedEmFacade.evaluateCavitySpectrum(
    a.wgACm, a.wgBCm, a.wgDCm, a.modeM, a.modeN, a.modeP, a.wgEpsR,
  ) as? EmResult.Ok)?.value ?: return
  val modes = r.modes
  if (modes.isEmpty()) return
  val maxF = modes.maxOf { it.resonantFrequencyHz }.coerceAtLeast(1.0)
  val padX = size.width * 0.08f
  val baseY = size.height * 0.88f
  val usableW = size.width * 0.84f
  val usableH = size.height * 0.72f
  drawLine(axis, Offset(padX, baseY), Offset(padX + usableW, baseY), 2f)
  val slotW = usableW / modes.size.toFloat()
  val barW = (slotW * 0.62f).coerceAtLeast(6f)
  modes.forEachIndexed { idx, mode ->
    val h = (mode.resonantFrequencyHz / maxF).toFloat() * usableH
    val isActive = mode.m == r.active.m && mode.n == r.active.n && mode.p == r.active.p
    val x = padX + idx * slotW + (slotW - barW) * 0.5f
    drawRect(if (isActive) warn else accent.copy(alpha = 0.7f), Offset(x, baseY - h), Size(barW, h))
  }
}

internal fun DrawScope.drawPolarPattern(
  patternNorm: DoubleArray,
  angleDegSweep: DoubleArray,
  accent: Color,
  warn: Color,
  axis: Color,
  fillAlpha: Float = 0.22f,
) {
  val cx = size.width * 0.5f
  val cy = size.height * 0.5f
  val rad = minOf(size.width, size.height) * 0.4f
  drawCircle(axis.copy(alpha = 0.3f), rad, Offset(cx, cy), style = Stroke(1.5f))
  drawLine(axis, Offset(cx - rad * 1.1f, cy), Offset(cx + rad * 1.1f, cy), 1.5f)
  drawLine(axis, Offset(cx, cy - rad * 1.1f), Offset(cx, cy + rad * 1.1f), 1.5f)
  val path = Path()
  for (i in patternNorm.indices) {
    val th = angleDegSweep[i] * PI / 180.0
    val r = patternNorm[i].toFloat().coerceIn(0f, 1f) * rad
    val x = cx + r * cos(th).toFloat()
    val y = cy - r * sin(th).toFloat()
    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
  }
  path.close()
  drawPath(path, accent.copy(alpha = fillAlpha))
  drawPath(path, accent, style = Stroke(3.5f))
  drawCircle(warn, 5f, Offset(cx, cy))
}

internal fun DrawScope.drawMaxwellLawStage(
  mode: MagnetismMode,
  a: MagnetismAdvState,
  accent: Color,
  warn: Color,
  success: Color,
  secondary: Color,
  axis: Color,
) {
  when (mode) {
    MagnetismMode.GAUSS_ELECTRICITY -> {
      val r = (EmDevicesAndMaxwellWavesFacade.evaluateGaussElectricity(a.qEncNc, a.gaussRadiusCm, a.epsR) as? EmResult.Ok)?.value ?: return
      drawCurvePlot(r.rSweepCm.toList(), listOf(r.eFieldCurveVPerM.toList() to accent), axis, highlightX = a.gaussRadiusCm, highlightColor = warn)
    }
    MagnetismMode.GAUSS_MAGNETISM -> {
      val r = (EmDevicesAndMaxwellWavesFacade.evaluateGaussMagnetism(a.gaussDipoleM, a.gaussRadiusCm) as? EmResult.Ok)?.value ?: return
      drawCurvePlot(r.thetaSweepDeg.toList(), listOf(r.brCurveMt.toList() to accent), axis, highlightX = 90.0, highlightColor = success)
    }
    MagnetismMode.FARADAY_MAXWELL -> {
      val r = (EmDevicesAndMaxwellWavesFacade.evaluateFaradayMaxwell(a.maxwellLoopRadiusCm, a.dBdtTPerS) as? EmResult.Ok)?.value ?: return
      drawCurvePlot(r.rSweepCm.toList(), listOf(r.eCircCurveVPerM.toList() to accent), axis, highlightX = a.maxwellLoopRadiusCm, highlightColor = warn)
    }
    MagnetismMode.AMPERE_MAXWELL -> {
      val r = (EmDevicesAndMaxwellWavesFacade.evaluateAmpereMaxwell(a.iCondA, a.areaCm2, a.dBdtTPerS * 100.0, a.epsR, a.maxwellLoopRadiusCm) as? EmResult.Ok)?.value ?: return
      drawBarPair(
        listOf(abs(r.iConductionA), abs(r.iDisplacementA), abs(r.iTotalA)),
        listOf(accent, warn, success),
        axis,
      )
    }
    MagnetismMode.MAXWELLS_EQUATIONS -> {
      val r = (EmDevicesAndMaxwellWavesFacade.evaluateMaxwellSuite(
        plateAreaCm2 = a.areaCm2, dEdtKvPerMS = a.dBdtTPerS * 100.0, epsR = a.epsR,
        freqHz = a.freqHz.coerceAtLeast(10.0), dRhoDtCPerM3S = a.dRhoDt, divJAPerM3 = a.divJ,
        iConductionA = a.iCondA, dBdtTPerS = a.dBdtTPerS, qEncNc = a.qEncNc, radiusCm = a.maxwellLoopRadiusCm,
      ) as? EmResult.Ok)?.value ?: return
      drawBarPair(
        listOf(
          abs(r.gaussEResidual).coerceAtLeast(1e-12),
          abs(r.gaussBNetFluxWb).coerceAtLeast(1e-12),
          abs(r.faradayResidualV).coerceAtLeast(1e-12),
          abs(r.ampereMaxwellResidualTm).coerceAtLeast(1e-12),
          abs(r.continuityResidual).coerceAtLeast(1e-12),
        ).map { (log10(it) + 18.0).coerceAtLeast(0.5) },
        listOf(accent, success, warn, secondary, if (abs(r.continuityResidual) < 1e-6) success else warn),
        axis,
      )
    }
    MagnetismMode.EM_BOUNDARY_CONDITIONS -> drawBoundaryInterface(a, accent, warn, success, axis)
    MagnetismMode.WAVEGUIDES -> {
      val r = (AdvancedEmFacade.evaluateWaveguideDispersion(a.wgACm, a.wgBCm, a.wgFreqGhz, a.wgCircular, a.wgTe, a.modeM, a.modeN, a.wgEpsR) as? EmResult.Ok)?.value ?: return
      drawCurvePlot(
        r.freqSweepGhz.toList(),
        listOf(r.betaCurveRadPerM.toList() to accent, r.alphaCurveNpPerM.toList() to warn),
        axis,
        highlightX = a.wgFreqGhz,
        highlightColor = if (r.mode.isPropagating) success else warn,
      )
    }
    MagnetismMode.RESONANT_CAVITIES -> drawCavitySpectrum(a, accent, warn, axis)
    MagnetismMode.SKIN_EFFECT -> {
      val sigma = 10.0.pow(a.skinLogSigma)
      val r = (AdvancedEmFacade.evaluateSkinEffect(a.waveFreqMhz, sigma, a.skinMuR) as? EmResult.Ok)?.value ?: return
      val deltaMm = r.wave.skinDepthM * 1e3
      drawCurvePlot(r.depthSweepMm.toList(), listOf(r.attenuationProfile.toList() to accent), axis, highlightX = deltaMm, highlightColor = warn)
    }
    MagnetismMode.DIELECTRIC_LOSS -> {
      val r = (AdvancedEmFacade.evaluateDielectricLoss(a.waveFreqMhz, a.epsR, a.dielSigmaSPerM) as? EmResult.Ok)?.value ?: return
      drawCurvePlot(r.logFreqSweepHz.toList(), listOf(r.tanDeltaSweep.toList() to warn), axis, highlightX = log10(a.waveFreqMhz * 1e6), highlightColor = accent)
    }
    MagnetismMode.MAGNETIC_DISPERSION -> {
      val r = (AdvancedEmFacade.evaluateSkinDielectricDispersion(a.waveFreqMhz, 1.0, 0.0, a.muStatic, a.muRelaxFreqMhz) as? EmResult.Ok)?.value ?: return
      drawCurvePlot(r.logFreqSweep.toList(), listOf(r.curveA.toList() to accent, r.curveB.toList() to warn), axis, highlightX = log10(a.waveFreqMhz * 1e6), highlightColor = success)
    }
    MagnetismMode.MAGNETOHYDRODYNAMICS -> {
      val r = (AdvancedEmFacade.evaluateMhdFromDensity(a.logPlasmaDensity, a.plasmaBT, 10.0.pow(a.mhdPressureLogPa), a.mhdAngleDeg) as? EmResult.Ok)?.value ?: return
      drawCurvePlot(
        r.angleDeg.toList(),
        listOf(r.vFastKmps.toList() to accent, r.vAlfvenKmps.toList() to success, r.vSlowKmps.toList() to warn),
        axis,
        highlightX = a.mhdAngleDeg,
        highlightColor = secondary,
      )
    }
    MagnetismMode.ACCELERATING_CHARGE_RADIATION -> {
      val r = (AdvancedEmFacade.evaluateLarmorRadiation(a.larmorChargeE, a.larmorLogAccel) as? EmResult.Ok)?.value ?: return
      drawPolarPattern(r.angularPatternNorm, r.thetaDeg, accent, warn, axis)
    }
    MagnetismMode.SYNCHROTRON_RADIATION -> {
      val r = (AdvancedEmFacade.evaluateSynchrotronRadiation(a.synchGamma, a.synchBendRadiusM, a.synchChargeE) as? EmResult.Ok)?.value ?: return
      drawCurvePlot(r.thetaDeg.toList(), listOf(r.beamingPatternNorm.toList() to accent), axis, highlightX = 0.0, highlightColor = warn)
    }
    else -> Unit
  }
}

internal fun DrawScope.drawTensorMatrixWithLabels(
  matrix: Array<DoubleArray>,
  title: String,
  accent: Color,
  warn: Color,
  axis: Color,
) {
  val padTop = 36f
  val padLeft = 36f
  val padRight = 10f
  val padBottom = 10f
  val gridW = (size.width - padLeft - padRight).coerceAtLeast(40f)
  val gridH = (size.height - padTop - padBottom).coerceAtLeast(40f)
  val cw = gridW / 4f
  val ch = gridH / 4f
  val maxAbs = matrix.flatMap { it.toList() }.maxOfOrNull { abs(it) }?.coerceAtLeast(1e-9) ?: 1.0

  val headerPaint = android.graphics.Paint().apply {
    isAntiAlias = true
    color = android.graphics.Color.WHITE
    textSize = (minOf(cw, ch) * 0.28f).coerceIn(18f, 28f)
    textAlign = android.graphics.Paint.Align.CENTER
  }
  val titlePaint = android.graphics.Paint().apply {
    isAntiAlias = true
    color = android.graphics.Color.WHITE
    textSize = 24f
    textAlign = android.graphics.Paint.Align.LEFT
    isFakeBoldText = true
  }
  val cellPaint = android.graphics.Paint().apply {
    isAntiAlias = true
    color = android.graphics.Color.WHITE
    textSize = (minOf(cw, ch) * 0.22f).coerceIn(14f, 22f)
    textAlign = android.graphics.Paint.Align.CENTER
  }

  val nativeCanvas = drawContext.canvas.nativeCanvas
  nativeCanvas.drawText(title, padLeft, 24f, titlePaint)
  for (i in 0..3) {
    nativeCanvas.drawText("$i", padLeft + (i + 0.5f) * cw, padTop - 4f, headerPaint)
    nativeCanvas.drawText("$i", padLeft * 0.45f, padTop + (i + 0.5f) * ch + cellPaint.textSize * 0.35f, headerPaint)
  }
  for (row in 0..3) {
    for (col in 0..3) {
      val raw = matrix[row][col]
      val norm = (raw / maxAbs).toFloat()
      val bg = if (abs(raw) < 1e-12) axis.copy(alpha = 0.16f)
      else if (norm >= 0f) accent.copy(alpha = (0.18f + 0.65f * abs(norm)).coerceIn(0f, 0.85f))
      else warn.copy(alpha = (0.18f + 0.65f * abs(norm)).coerceIn(0f, 0.85f))
      val x0 = padLeft + col * cw + 2f
      val y0 = padTop + row * ch + 2f
      drawRect(bg, Offset(x0, y0), Size(cw - 4f, ch - 4f))
      val label = when {
        abs(raw) < 1e-9 -> "0"
        abs(raw) >= 100.0 || abs(raw) < 0.01 -> "%.1e".format(raw)
        else -> "%.2f".format(raw)
      }
      nativeCanvas.drawText(
        label,
        x0 + (cw - 4f) * 0.5f,
        y0 + (ch - 4f) * 0.5f + cellPaint.textSize * 0.35f,
        cellPaint,
      )
    }
  }
}

