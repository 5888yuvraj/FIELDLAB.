package com.example.ui.electrostatics

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import com.example.physics.electromagnetism.ElectrostaticsConductorsCapsFacade
import com.example.physics.electromagnetism.ElectrostaticsGaussPotentialFacade
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

internal fun DrawScope.drawCi18Stage(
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
    ElectrostaticsMode.GAUSS_APPLICATIONS -> {
      val snap = ElectrostaticsGaussPotentialFacade.evaluateGaussApplication(
        uiState.gaussSymmetry,
        uiState.chargeNc,
        uiState.distanceM,
        uiState.relativePermittivity,
      )
      drawCurvePlot(
        xs = snap.curveDistM,
        series = listOf(snap.curveE to accentColor),
        axisColor = axisColor,
        highlightX = snap.distanceM,
        highlightColor = successColor,
      )
    }

    ElectrostaticsMode.SPHERICAL_DISTRIBUTIONS -> {
      val snap = ElectrostaticsGaussPotentialFacade.evaluateSphericalDistribution(
        uiState.sphereProfile,
        uiState.chargeNc,
        uiState.distRadiusM,
        uiState.rOverR,
      )
      drawCurvePlot(
        xs = snap.curveRByR,
        series = listOf(snap.curveE to accentColor, snap.curveV to secondaryCurveColor),
        axisColor = axisColor,
        highlightX = uiState.rOverR,
        highlightColor = warnColor,
      )
    }

    ElectrostaticsMode.CYLINDRICAL_DISTRIBUTIONS -> {
      val snap = ElectrostaticsGaussPotentialFacade.evaluateCylindricalDistribution(
        uiState.cylIsHollow,
        uiState.linearDensityNcPerM,
        uiState.distRadiusM,
        uiState.rOverR,
      )
      drawCurvePlot(
        xs = snap.curveRByR,
        series = listOf(snap.curveE to accentColor),
        axisColor = axisColor,
        highlightX = uiState.rOverR,
        highlightColor = successColor,
      )
    }

    ElectrostaticsMode.INFINITE_PLANE_DISTRIBUTIONS -> {
      val snap = ElectrostaticsGaussPotentialFacade.evaluatePlaneDistribution(
        uiState.planeConfig,
        uiState.surfaceSigmaNcPerM2,
        0.55,
        uiState.zM,
      )
      drawCurvePlot(
        xs = snap.curveZM,
        series = listOf(snap.curveEz to accentColor),
        axisColor = axisColor,
        highlightX = snap.probeZM,
        highlightColor = warnColor,
      )
    }

    ElectrostaticsMode.ELECTRIC_POTENTIAL,
    ElectrostaticsMode.POINT_CHARGE_POTENTIAL -> {
      val ref = if (mode == ElectrostaticsMode.POINT_CHARGE_POTENTIAL) uiState.refRadiusM else null
      val snap = ElectrostaticsGaussPotentialFacade.evaluatePointPotential(uiState.chargeNc, uiState.distanceM, ref)
      drawCurvePlot(
        xs = snap.curveRM,
        series = listOf(snap.curveV to accentColor),
        axisColor = axisColor,
        highlightX = snap.distanceM,
        highlightColor = successColor,
      )
    }

    ElectrostaticsMode.POTENTIAL_DIFFERENCE,
    ElectrostaticsMode.ELECTRIC_POTENTIAL_ENERGY,
    ElectrostaticsMode.WORK_BY_ELECTRIC_FIELD -> {
      val snap = ElectrostaticsGaussPotentialFacade.evaluatePotentialDiffAndWork(
        uiState.chargeNc,
        uiState.testChargeNc,
        uiState.rAM,
        uiState.rBM,
      )
      drawBarPair(
        values = listOf(snap.uAJ, snap.uBJ, snap.workByFieldJ, snap.workByExternalAgentJ),
        barColors = listOf(accentColor, secondaryCurveColor, successColor, warnColor),
        axisColor = axisColor,
      )
    }

    ElectrostaticsMode.MULTIPLE_CHARGES_POTENTIAL -> {
      val snap = ElectrostaticsGaussPotentialFacade.evaluateMultiChargePotential(
        uiState.q1Nc,
        uiState.q2Nc,
        uiState.q3Nc,
        uiState.probeXM,
      )
      drawCurvePlot(
        xs = snap.lineX,
        series = listOf(snap.lineV to accentColor),
        axisColor = axisColor,
        highlightX = uiState.probeXM,
        highlightColor = successColor,
      )
    }

    ElectrostaticsMode.CONTINUOUS_POTENTIAL -> {
      val snap = ElectrostaticsGaussPotentialFacade.evaluateContinuousPotential(
        uiState.potentialDistKind,
        uiState.chargeNc,
        uiState.distRadiusM,
        abs(uiState.zM).coerceAtLeast(0.15),
      )
      drawCurvePlot(
        xs = snap.profileZM,
        series = listOf(snap.profileV to accentColor),
        axisColor = axisColor,
        highlightX = snap.zM,
        highlightColor = warnColor,
      )
    }

    ElectrostaticsMode.DIPOLE_POTENTIAL -> {
      val snap = ElectrostaticsGaussPotentialFacade.evaluateDipolePotential(
        uiState.dipoleChargeNc,
        uiState.dipoleSepCm,
        uiState.dipoleDistanceOverD,
        uiState.dipolePotAngleDeg,
      )
      drawCurvePlot(
        xs = snap.curveRByD,
        series = listOf(snap.curveExact to accentColor, snap.curveFar to warnColor),
        axisColor = axisColor,
        highlightX = uiState.dipoleDistanceOverD,
        highlightColor = successColor,
      )
    }

    ElectrostaticsMode.EQUIPOTENTIAL_SURFACES -> {
      val snap = ElectrostaticsGaussPotentialFacade.evaluateEquipotentialGrid(
        uiState.equipotentialIsDipole,
        abs(uiState.chargeNc).coerceAtLeast(1.0),
      )
      val cellW = size.width / snap.nx
      val cellH = size.height / snap.ny
      val maxAbs = max(1e-6, max(abs(snap.vMinClamped), abs(snap.vMaxClamped)))
      for (iy in 0 until snap.ny) {
        for (ix in 0 until snap.nx) {
          val v = snap.potentialGrid[iy * snap.nx + ix]
          val norm = (v / maxAbs).toFloat().coerceIn(-1f, 1f)
          val c = if (norm >= 0f) {
            Color(0xFFFB7185).copy(alpha = 0.14f + 0.62f * norm)
          } else {
            Color(0xFF60A5FA).copy(alpha = 0.14f + 0.62f * (-norm))
          }
          drawRect(c, Offset(ix * cellW, (snap.ny - 1 - iy) * cellH), Size(cellW + 1f, cellH + 1f))
          // Highlight subtle contour bands where potential crosses discrete levels
          val band = abs((v / maxAbs) * 6.0)
          if (abs(band - kotlin.math.round(band)) < 0.08) {
            drawRect(Color.White.copy(alpha = 0.16f), Offset(ix * cellW, (snap.ny - 1 - iy) * cellH), Size(cellW, cellH))
          }
        }
      }
      snap.charges.forEach { ch ->
        val px = (((ch.positionM.x - snap.minX) / (snap.maxX - snap.minX)) * size.width).toFloat()
        val py = ((1.0 - (ch.positionM.y - snap.minY) / (snap.maxY - snap.minY)) * size.height).toFloat()
        drawChargeDisc(Offset(px, py), 16f, ch.chargeC, if (ch.chargeC >= 0) Color(0xFFFB7185) else Color(0xFF60A5FA))
      }
    }

    ElectrostaticsMode.FIELD_POTENTIAL_RELATION -> {
      val xProbe = abs(uiState.probeXM).coerceAtLeast(0.25)
      val snap = ElectrostaticsGaussPotentialFacade.evaluateFieldPotentialRelation(uiState.chargeNc, xProbe)
      drawCurvePlot(
        xs = snap.curveX,
        series = listOf(snap.curveV to secondaryCurveColor, snap.curveEx to accentColor),
        axisColor = axisColor,
        highlightX = xProbe,
        highlightColor = successColor,
      )
    }

    ElectrostaticsMode.SYSTEM_POTENTIAL_ENERGY -> {
      val snap = ElectrostaticsGaussPotentialFacade.evaluateSystemEnergy(uiState.q1Nc, uiState.q2Nc, uiState.q3Nc, uiState.sideM)
      drawBarPair(
        values = snap.pairEnergiesJ + listOf(snap.totalEnergyJ),
        barColors = listOf(secondaryCurveColor, tertiaryCurveColor, accentColor, if (snap.isBoundSystem) successColor else warnColor),
        axisColor = axisColor,
      )
    }

    ElectrostaticsMode.CONDUCTORS_EQUILIBRIUM_PROPS,
    ElectrostaticsMode.CONDUCTOR_CHARGE_DIST -> {
      val snap = ElectrostaticsConductorsCapsFacade.evaluateConductorDistribution(uiState.chargeNc, uiState.condR1Cm, uiState.condR2Cm)
      val cy = size.height * 0.5f
      val scale = min(size.width, size.height) * 0.0085f
      val r1 = (uiState.condR1Cm.toFloat() * scale).coerceIn(20f, 68f)
      val r2 = (uiState.condR2Cm.toFloat() * scale).coerceIn(20f, 68f)
      val c1 = Offset(size.width * 0.30f, cy)
      val c2 = Offset(size.width * 0.70f, cy)
      drawLine(accentColor.copy(alpha = 0.75f), c1, c2, strokeWidth = 4f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 6f)))
      drawChargeDisc(c1, r1, snap.q1C, if (snap.q1C >= 0) Color(0xFFFB7185) else Color(0xFF60A5FA))
      drawChargeDisc(c2, r2, snap.q2C, if (snap.q2C >= 0) Color(0xFFFB7185) else Color(0xFF60A5FA))
    }

    ElectrostaticsMode.ELECTROSTATIC_SHIELDING,
    ElectrostaticsMode.FARADAY_CAGE -> {
      val ap = if (mode == ElectrostaticsMode.FARADAY_CAGE) uiState.condApertureFraction else 0.0
      val snap = ElectrostaticsConductorsCapsFacade.evaluateShieldingCavity(uiState.wallPotentialV, ap)
      val n = snap.gridNx
      val pad = min(size.width, size.height) * 0.1f
      val boxSize = min(size.width, size.height) - 2 * pad
      val startX = (size.width - boxSize) * 0.5f
      val startY = (size.height - boxSize) * 0.5f
      val cell = boxSize / n
      val norm = (abs(snap.wallPotentialV) / 200.0).toFloat().coerceIn(0.15f, 1f)
      val fillCol = if (snap.wallPotentialV >= 0) Color(0xFFFB7185).copy(alpha = 0.25f + 0.45f * norm) else Color(0xFF60A5FA).copy(alpha = 0.25f + 0.45f * norm)
      for (iy in 0 until n) {
        for (ix in 0 until n) {
          drawRect(fillCol, Offset(startX + ix * cell, startY + iy * cell), Size(cell + 0.5f, cell + 0.5f))
        }
      }
      drawRect(accentColor, Offset(startX, startY), Size(boxSize, boxSize), style = Stroke(width = 6f))
      if (ap > 0.02) {
        val gapH = (boxSize * ap.toFloat()).coerceIn(8f, boxSize * 0.4f)
        drawLine(surfaceColor, Offset(startX + boxSize, startY + (boxSize - gapH) * 0.5f), Offset(startX + boxSize, startY + (boxSize + gapH) * 0.5f), strokeWidth = 10f)
      }
    }

    ElectrostaticsMode.ELECTROSTATIC_INDUCTION -> {
      val snap = ElectrostaticsConductorsCapsFacade.evaluateGroundedPlaneInduction(uiState.chargeNc, uiState.distanceM)
      drawCurvePlot(
        xs = snap.radialPosM,
        series = listOf(snap.sigmaInducedCPerM2 to accentColor),
        axisColor = axisColor,
        highlightX = 0.0,
        highlightColor = warnColor,
      )
    }

    ElectrostaticsMode.DIELECTRIC_MATERIALS,
    ElectrostaticsMode.DIELECTRIC_POLARIZATION,
    ElectrostaticsMode.ELECTRIC_SUSCEPTIBILITY,
    ElectrostaticsMode.PERMITTIVITY -> {
      val snap = ElectrostaticsConductorsCapsFacade.evaluateDielectric(uiState.dielectricMaterial, uiState.appliedFieldVPerM)
      drawCurvePlot(
        xs = snap.curveEVPerM,
        series = listOf(snap.curveD to accentColor, snap.curveP to secondaryCurveColor),
        axisColor = axisColor,
        highlightX = snap.appliedFieldVPerM / snap.material.epsR,
        highlightColor = successColor,
      )
    }

    ElectrostaticsMode.CAPACITANCE,
    ElectrostaticsMode.PARALLEL_PLATE_CAP -> {
      val snap = ElectrostaticsConductorsCapsFacade.evaluateParallelPlate(
        uiState.capAreaCm2,
        uiState.capSepMm,
        uiState.relativePermittivity,
        uiState.capVoltageV,
      )
      drawCurvePlot(
        xs = snap.sweepVoltagesV,
        series = listOf(snap.sweepChargesC to accentColor),
        axisColor = axisColor,
        highlightX = snap.voltageV,
        highlightColor = successColor,
      )
    }

    ElectrostaticsMode.CYLINDRICAL_CAP -> {
      val snap = ElectrostaticsConductorsCapsFacade.evaluateCylindricalCap(
        uiState.capInnerMm,
        uiState.capOuterMm,
        uiState.capLengthM,
        uiState.relativePermittivity,
        uiState.capVoltageV,
      )
      drawCurvePlot(
        xs = snap.profileRM,
        series = listOf(snap.profileE to accentColor),
        axisColor = axisColor,
        highlightX = snap.innerRadiusM,
        highlightColor = warnColor,
      )
    }

    ElectrostaticsMode.SPHERICAL_CAP -> {
      val snap = ElectrostaticsConductorsCapsFacade.evaluateSphericalCap(
        uiState.capSphereInnerCm,
        uiState.capSphereOuterCm,
        uiState.relativePermittivity,
        uiState.capVoltageV,
      )
      val c = Offset(size.width * 0.5f, size.height * 0.5f)
      val rOuter = min(size.width, size.height) * 0.36f
      val ratio = (snap.innerRadiusM / snap.outerRadiusM).toFloat().coerceIn(0.15f, 0.85f)
      val rInner = rOuter * ratio
      drawCircle(accentColor.copy(alpha = 0.14f), rOuter, c)
      drawCircle(secondaryCurveColor, rOuter, c, style = Stroke(width = 5f))
      drawCircle(accentColor.copy(alpha = 0.3f), rInner, c)
      drawCircle(accentColor, rInner, c, style = Stroke(width = 5f))
      for (i in 0 until 8) {
        val ang = i * (Math.PI / 4.0)
        val p1 = Offset(c.x + (kotlin.math.cos(ang) * rInner * 1.08f).toFloat(), c.y + (kotlin.math.sin(ang) * rInner * 1.08f).toFloat())
        val p2 = Offset(c.x + (kotlin.math.cos(ang) * rOuter * 0.94f).toFloat(), c.y + (kotlin.math.sin(ang) * rOuter * 0.94f).toFloat())
        drawArrow(p1, p2, successColor.copy(alpha = 0.8f), 2.5f)
      }
    }

    ElectrostaticsMode.CAPACITORS_SERIES -> {
      val snap = ElectrostaticsConductorsCapsFacade.evaluateSeriesCapacitors(
        uiState.c1Uf,
        uiState.c2Uf,
        uiState.c3Uf,
        uiState.capVoltageV,
      )
      drawBarPair(
        values = snap.voltagesV.toList() + listOf(snap.totalVoltageV),
        barColors = listOf(accentColor, secondaryCurveColor, tertiaryCurveColor, successColor),
        axisColor = axisColor,
      )
    }

    else -> drawCi19Stage(
      mode, uiState, accentColor, secondaryCurveColor, tertiaryCurveColor,
      successColor, warnColor, axisColor, surfaceColor,
    )
  }
}
