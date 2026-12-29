package com.example.ui.optics

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.physics.optics.LightSourceStatistics
import com.example.physics.optics.OpticalTrappingParams
import com.example.physics.optics.OpticalTrappingResult
import com.example.physics.optics.PhotonStatisticsParams
import com.example.physics.optics.PhotonStatisticsResult
import com.example.physics.optics.QuantumOpticsParams
import com.example.physics.optics.QuantumOpticsResult
import com.example.physics.optics.SinglePhotonInterferenceParams
import com.example.physics.optics.SinglePhotonInterferenceResult
import com.example.physics.optics.TrappedBeadPreset
import com.example.ui.designsystem.LabBranchId
import com.example.ui.designsystem.LabPresetChip
import com.example.ui.designsystem.LabSurface
import com.example.ui.designsystem.LabSurfaceTone
import com.example.ui.designsystem.LabTokens
import kotlin.math.PI
import kotlin.math.abs

// ==================== O81: Quantum Optics Fundamentals ====================
@Composable
internal fun QuantumOpticsStage(params: QuantumOpticsParams, result: QuantumOpticsResult, modifier: Modifier = Modifier) {
  val colors = LabTokens.colors
  val gridColor = colors.divider.copy(alpha = 0.4f)
  val wlColor = wavelengthToRgbColor(params.wavelengthNm.coerceIn(380.0, 750.0))

  LabSurface(
    tone = LabSurfaceTone.CONTAINER,
    contentPadding = PaddingValues(LabTokens.spacing.xs),
    testTag = "o81_quantum_optics_content",
    modifier = modifier.fillMaxWidth(),
  ) {
    Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(205.dp)
          .clip(LabTokens.shapes.control)
          .background(colors.canvasBg)
          .semantics {
            contentDescription = "Quantum harmonic oscillator ladder E_n=(n+1/2)hbar omega with photon energy ${fmtOpt(result.photonEnergyEv, 2)} eV."
          },
      ) {
        drawOpticalGrid(gridColor)
        val padX = 48f
        val baseY = size.height - 26f
        val stepH = (size.height - 52f) / 6f
        val halfStep = stepH * 0.5f

        // Zero-point ground state E_0 = 1/2 hν
        drawLine(colors.info, Offset(padX, baseY - halfStep), Offset(size.width - padX, baseY - halfStep), 3f)
        for (n in 1..5) {
          val y = baseY - (n + 0.5f) * stepH
          drawLine(wlColor.copy(alpha = 0.85f), Offset(padX, y), Offset(size.width - padX, y), 2.5f)
        }
        // Transition arrow showing single quantum hν
        val ax = size.width * 0.5f
        val yLow = baseY - 1.5f * stepH
        val yHigh = baseY - 2.5f * stepH
        drawLine(colors.warning, Offset(ax, yLow), Offset(ax, yHigh), 3.4f, cap = StrokeCap.Round)
        drawCircle(colors.warning, 6f, Offset(ax, yHigh))
      }
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        LegendDot("Zero-point ½hν", colors.info)
        LegendDot("Fock levels |n⟩", wlColor)
        LegendDot("hν = ${fmtOpt(result.photonEnergyEv, 2)} eV", colors.warning)
      }
    }
  }
}

@Composable
internal fun QuantumOpticsControls(params: QuantumOpticsParams, controller: QuantumOpticsController) {
  Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
    OpticsSliderControl("Wavelength λ", "${fmtOpt(params.wavelengthNm, 0)} nm", params.wavelengthNm.toFloat(), 200f..2000f, { controller.setWavelength(it.toDouble()) }, "o81_wavelength_slider")
    OpticsSliderControl("Optical power", "${fmtOpt(params.opticalPowerMw, 2)} mW", params.opticalPowerMw.toFloat(), 0.01f..100f, { controller.setPower(it.toDouble()) }, "o81_power_slider")
    OpticsSliderControl("Gate window Δt", "${fmtOpt(params.gateWindowNs, 1)} ns", params.gateWindowNs.toFloat(), 0.1f..1000f, { controller.setGateNs(it.toDouble()) }, "o81_gate_slider")
  }
}

// ==================== O82: Photon Statistics ====================
@Composable
internal fun PhotonStatisticsStage(result: PhotonStatisticsResult, modifier: Modifier = Modifier) {
  val colors = LabTokens.colors
  val gridColor = colors.divider.copy(alpha = 0.4f)
  val barColor = when (result.source) {
    LightSourceStatistics.COHERENT_LASER -> colors.info
    LightSourceStatistics.THERMAL_CHAOTIC -> colors.error
    LightSourceStatistics.SUB_POISSONIAN -> colors.success
  }

  LabSurface(
    tone = LabSurfaceTone.CONTAINER,
    contentPadding = PaddingValues(LabTokens.spacing.xs),
    testTag = "o82_photon_stats_content",
    modifier = modifier.fillMaxWidth(),
  ) {
    Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(210.dp)
          .clip(LabTokens.shapes.control)
          .background(colors.canvasBg)
          .semantics {
            contentDescription = "${result.source.label} photon probability histogram, g2(0)=${fmtOpt(result.g2Zero, 2)}."
          },
      ) {
        drawOpticalGrid(gridColor)
        val pad = 18f
        val plotW = size.width - pad * 2f
        val plotH = size.height - pad * 2f
        val baseY = pad + plotH
        val maxP = (result.probabilities.maxOrNull() ?: 0.5).coerceAtLeast(0.15).toFloat()
        val slot = plotW / result.probabilities.size
        result.probabilities.forEachIndexed { idx, p ->
          val h = (p.toFloat() / maxP).coerceIn(0f, 1f) * plotH * 0.9f
          drawRect(barColor, Offset(pad + idx * slot + 2f, baseY - h), Size((slot - 4f).coerceAtLeast(2f), h))
        }
      }
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        LegendDot(result.source.label, barColor)
        LegendDot("g⁽²⁾(0) = ${fmtOpt(result.g2Zero, 2)}", colors.warning)
      }
    }
  }
}

@Composable
internal fun PhotonStatisticsControls(params: PhotonStatisticsParams, controller: PhotonStatisticsController) {
  val accent = LabTokens.colors.branches.accentFor(LabBranchId.OPTICS)
  Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
    Row(
      modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
      horizontalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs),
    ) {
      LightSourceStatistics.entries.forEach { s ->
        LabPresetChip(
          label = s.label,
          selected = params.source == s,
          onClick = { controller.setSource(s) },
          accentColor = accent,
          testTag = "o82_source_${s.name.lowercase()}",
        )
      }
    }
    OpticsSliderControl("Mean ⟨n⟩", fmtOpt(params.meanPhotonNumber, 1), params.meanPhotonNumber.toFloat(), 0.5f..10f, { controller.setMean(it.toDouble()) }, "o82_mean_slider")
  }
}

// ==================== O83: Single-Photon Interference ====================
@Composable
internal fun SinglePhotonStage(params: SinglePhotonInterferenceParams, result: SinglePhotonInterferenceResult, modifier: Modifier = Modifier) {
  val colors = LabTokens.colors
  val gridColor = colors.divider.copy(alpha = 0.4f)

  LabSurface(
    tone = LabSurfaceTone.CONTAINER,
    contentPadding = PaddingValues(LabTokens.spacing.xs),
    testTag = "o83_single_photon_content",
    modifier = modifier.fillMaxWidth(),
  ) {
    Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(210.dp)
          .clip(LabTokens.shapes.control)
          .background(colors.canvasBg)
          .semantics {
            contentDescription = "Single-photon Mach-Zehnder interference curve, visibility ${fmtOpt(result.visibility, 2)}, P(D1)=${fmtOpt(result.probDetector1 * 100.0, 1)} percent."
          },
      ) {
        drawOpticalGrid(gridColor)
        val pad = 18f
        val plotW = size.width - pad * 2f
        val plotH = size.height - pad * 2f
        val baseY = pad + plotH
        val maxPhi = (2.0 * PI).toFloat()
        fun toX(phi: Float) = pad + ((phi + maxPhi) / (2f * maxPhi)) * plotW
        fun toY(p: Float) = baseY - p.coerceIn(0f, 1f) * plotH * 0.9f

        val p1Path = Path(); val p2Path = Path()
        result.fringeCurve.forEachIndexed { idx, (phi, p1) ->
          val x = toX(phi.toFloat())
          val y1 = toY(p1.toFloat())
          val y2 = toY((1.0 - p1).toFloat())
          if (idx == 0) { p1Path.moveTo(x, y1); p2Path.moveTo(x, y2) }
          else { p1Path.lineTo(x, y1); p2Path.lineTo(x, y2) }
        }
        drawPath(p1Path, colors.info, style = Stroke(3.2f, cap = StrokeCap.Round))
        drawPath(p2Path, colors.warning, style = Stroke(2.2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 5f))))
        drawCircle(colors.info, 7f, Offset(toX(params.phaseShiftRad.toFloat()), toY(result.probDetector1.toFloat())))
      }
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        LegendDot("P(D₁) (${fmtOpt(result.probDetector1 * 100.0, 0)}%)", colors.info)
        LegendDot("P(D₂) (${fmtOpt(result.probDetector2 * 100.0, 0)}%)", colors.warning)
        LegendDot("V = ${fmtOpt(result.visibility, 2)}", colors.success)
      }
    }
  }
}

@Composable
internal fun SinglePhotonControls(params: SinglePhotonInterferenceParams, controller: SinglePhotonInterferenceController) {
  Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
    OpticsSliderControl("Phase shift φ", "${fmtOpt(params.phaseShiftRad / PI, 2)} π rad", params.phaseShiftRad.toFloat(), (-2f * PI).toFloat()..(2f * PI).toFloat(), { controller.setPhase(it.toDouble()) }, "o83_phase_slider")
    OpticsSliderControl("Which-path info D", fmtOpt(params.whichPathStrength, 2), params.whichPathStrength.toFloat(), 0f..1f, { controller.setWhichPath(it.toDouble()) }, "o83_which_path_slider")
    OpticsSliderControl("BS transmission T", "${fmtOpt(params.pathSplitRatio * 100.0, 0)}%", params.pathSplitRatio.toFloat(), 0.1f..0.9f, { controller.setSplitRatio(it.toDouble()) }, "o83_split_slider")
  }
}

// ==================== O84: Optical Trapping ====================
@Composable
internal fun OpticalTrappingStage(result: OpticalTrappingResult, modifier: Modifier = Modifier) {
  val colors = LabTokens.colors
  val gridColor = colors.divider.copy(alpha = 0.4f)
  val statusColor = if (result.isStablyTrapped) colors.success else colors.error

  LabSurface(
    tone = LabSurfaceTone.CONTAINER,
    contentPadding = PaddingValues(LabTokens.spacing.xs),
    testTag = "o84_optical_trapping_content",
    modifier = modifier.fillMaxWidth(),
  ) {
    Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
      Canvas(
        modifier = Modifier
          .fillMaxWidth()
          .height(210.dp)
          .clip(LabTokens.shapes.control)
          .background(colors.canvasBg)
          .semantics {
            contentDescription = "Optical tweezers axial net force curve, stability ratio ${fmtOpt(result.stabilityRatio, 1)}, ${if (result.isStablyTrapped) "stable" else "unstable"}."
          },
      ) {
        drawOpticalGrid(gridColor)
        val pad = 18f
        val plotW = size.width - pad * 2f
        val cy = size.height * 0.5f
        val maxF = (result.forceProfile.maxOfOrNull { abs(it.second) } ?: 1.0).coerceAtLeast(1e-6).toFloat()
        val scaleY = (size.height * 0.38f) / maxF

        drawLine(colors.textSecondary, Offset(pad, cy), Offset(size.width - pad, cy), 1.5f)
        drawLine(colors.textMuted, Offset(size.width * 0.5f, pad), Offset(size.width * 0.5f, size.height - pad), 1.3f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 5f)))

        val path = Path()
        result.forceProfile.forEachIndexed { idx, (_, fPn) ->
          val x = pad + idx.toFloat() / result.forceProfile.lastIndex * plotW
          val y = cy - fPn.toFloat() * scaleY
          if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, statusColor, style = Stroke(3.2f, cap = StrokeCap.Round))
      }
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        LegendDot("Net axial force F(z)", statusColor)
        LegendDot("F_grad/F_scat = ${fmtOpt(result.stabilityRatio, 1)}×", colors.warning)
      }
    }
  }
}

@Composable
internal fun OpticalTrappingControls(params: OpticalTrappingParams, controller: OpticalTrappingController) {
  val accent = LabTokens.colors.branches.accentFor(LabBranchId.OPTICS)
  Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
    Row(
      modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
      horizontalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs),
    ) {
      TrappedBeadPreset.entries.forEach { b ->
        LabPresetChip(
          label = b.label,
          selected = params.bead == b,
          onClick = { controller.setBead(b) },
          accentColor = accent,
          testTag = "o84_bead_${b.name.lowercase()}",
        )
      }
    }
    OpticsSliderControl("Bead radius a", "${fmtOpt(params.beadRadiusNm, 0)} nm", params.beadRadiusNm.toFloat(), 15f..180f, { controller.setRadius(it.toDouble()) }, "o84_radius_slider")
    OpticsSliderControl("Laser power", "${fmtOpt(params.laserPowerMw, 0)} mW", params.laserPowerMw.toFloat(), 5f..500f, { controller.setPower(it.toDouble()) }, "o84_power_slider")
    OpticsSliderControl("Objective NA", fmtOpt(params.objectiveNa, 2), params.objectiveNa.toFloat(), 0.4f..1.45f, { controller.setNa(it.toDouble()) }, "o84_na_slider")
  }
}
