package com.example.ui.electronics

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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.physics.circuits.AnalogElectronicsFacade
import com.example.physics.circuits.CircuitResult
import com.example.physics.circuits.DigitalAndSensorsFacade
import com.example.physics.circuits.GeneratorsAndRectifiersFacade
import com.example.physics.circuits.NetworkFoundationsFacade
import com.example.physics.circuits.SemiconductorsAndDiodesFacade
import com.example.ui.designsystem.LabTokens
import com.example.ui.electrostatics.drawBarPair
import com.example.ui.electrostatics.drawCurvePlot
import com.example.ui.electrostatics.drawSubtleGrid
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.sin

@Composable
fun ElectronicsStageCanvas(
  mode: ElectronicsMode,
  s: ElectronicsUiState,
  accentColor: Color,
  contentDescription: String,
  modifier: Modifier = Modifier,
) {
  val colors = LabTokens.colors
  val gridColor = colors.borderSubtle.copy(alpha = 0.35f)
  val axisColor = colors.textMuted.copy(alpha = 0.55f)
  val warnColor = colors.warning
  val successColor = colors.success
  val secondaryColor = colors.branches.electromagnetism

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
      ElectronicsMode.SEMICONDUCTOR_FUNDAMENTALS -> {
        val r = (SemiconductorsAndDiodesFacade.evaluateBandGap(s.bandGapEv, s.tempK) as? CircuitResult.Ok)?.value ?: return@Canvas
        // Draw conduction/valence bands + Fermi occupancy curve overlay
        drawCurvePlot(r.energyAxisEv.toList(), listOf(r.fermiOccupancy.toList() to accentColor), axisColor)
        val midY = size.height * 0.5f
        val gapPx = (r.bandGapEv / 6.0).coerceIn(0.0, 0.72).toFloat() * size.height * 0.42f
        drawLine(successColor.copy(alpha = 0.55f), Offset(0f, midY - gapPx), Offset(size.width, midY - gapPx), 3f)
        drawLine(secondaryColor.copy(alpha = 0.55f), Offset(0f, midY + gapPx), Offset(size.width, midY + gapPx), 3f)
      }
      ElectronicsMode.INTRINSIC_SEMICONDUCTORS -> {
        val r = (SemiconductorsAndDiodesFacade.evaluateIntrinsic(s.semiMaterial, s.tempK) as? CircuitResult.Ok)?.value ?: return@Canvas
        drawCurvePlot(r.tempsK.toList(), listOf(r.log10Ni.toList() to accentColor), axisColor, highlightX = s.tempK, highlightColor = warnColor)
      }
      ElectronicsMode.EXTRINSIC_SEMICONDUCTORS,
      ElectronicsMode.P_TYPE_N_TYPE -> {
        val r = (SemiconductorsAndDiodesFacade.evaluateExtrinsic(s.semiMaterial, s.tempK, s.log10Nd, s.log10Na) as? CircuitResult.Ok)?.value ?: return@Canvas
        val vals = listOf(r.electronNM3, r.holePM3, r.niM3, max(1.0, r.donorNdM3 + r.acceptorNaM3))
          .map { log10(max(1.0, it)) }
        drawBarPair(vals, listOf(accentColor, warnColor, successColor, secondaryColor), axisColor)
      }
      ElectronicsMode.PN_JUNCTION -> {
        val r = (SemiconductorsAndDiodesFacade.evaluatePnJunction(s.pnLog10Na, s.pnLog10Nd, s.pnBiasV, s.tempK) as? CircuitResult.Ok)?.value ?: return@Canvas
        val eScaled = r.eFieldKVPerCm.map { it / max(1.0, r.peakElectricFieldKVPerCm) * r.barrierV }
        drawCurvePlot(r.positionsUm.toList(), listOf(r.potentialV.toList() to accentColor, eScaled to warnColor), axisColor, highlightX = 0.0, highlightColor = successColor)
      }
      ElectronicsMode.DIODES -> {
        val r = (SemiconductorsAndDiodesFacade.evaluateDiodeCurve(s.diodeIsPa, s.diodeN, s.tempK, s.diodeProbeV) as? CircuitResult.Ok)?.value ?: return@Canvas
        drawCurvePlot(r.voltagesV.toList(), listOf(r.practicalCurrentMa.toList() to accentColor, r.idealThresholdCurrentMa.toList() to secondaryColor.copy(alpha = 0.6f)), axisColor, highlightX = s.diodeProbeV, highlightColor = warnColor)
      }
      ElectronicsMode.ZENER_DIODES -> {
        val r = (SemiconductorsAndDiodesFacade.evaluateZenerRegulator(s.zenerVinV, s.zenerVzV, s.zenerRsOhm, s.zenerRlOhm) as? CircuitResult.Ok)?.value ?: return@Canvas
        drawCurvePlot(r.vInSweepV.toList(), listOf(r.vOutSweepV.toList() to (if (r.isOverPower) warnColor else accentColor), List(r.vInSweepV.size) { r.vZenerV } to successColor.copy(alpha = 0.6f)), axisColor, highlightX = s.zenerVinV, highlightColor = warnColor)
      }
      ElectronicsMode.LEDS -> {
        val r = (SemiconductorsAndDiodesFacade.evaluateLed(s.ledColor, s.ledVsV, s.ledTargetMa) as? CircuitResult.Ok)?.value ?: return@Canvas
        val ledC = Color(r.led.hexColor)
        drawCurvePlot(r.voltagesV.toList(), listOf(r.currentsMa.toList() to ledC), axisColor, highlightX = r.forwardVoltageAtOpV, highlightColor = if (r.isOverCurrent) warnColor else successColor)
      }
      ElectronicsMode.PHOTODIODES -> {
        val r = (SemiconductorsAndDiodesFacade.evaluatePhotodiode(s.pdIrradiance, s.pdWavelengthNm, s.pdBiasV) as? CircuitResult.Ok)?.value ?: return@Canvas
        drawCurvePlot(r.voltagesV.toList(), listOf(r.darkCurveMa.toList() to secondaryColor.copy(alpha = 0.6f), r.illuminatedCurveMa.toList() to accentColor), axisColor, highlightX = s.pdBiasV, highlightColor = warnColor)
      }
      ElectronicsMode.RECTIFIER_CIRCUITS -> {
        val hw = (GeneratorsAndRectifiersFacade.evaluateRectifier(GeneratorsAndRectifiersFacade.RectifierTopology.HALF_WAVE, s.rectVpV, 60.0, s.rectLoadOhm) as? CircuitResult.Ok)?.value ?: return@Canvas
        val ct = (GeneratorsAndRectifiersFacade.evaluateRectifier(GeneratorsAndRectifiersFacade.RectifierTopology.CENTER_TAP, s.rectVpV, 60.0, s.rectLoadOhm) as? CircuitResult.Ok)?.value ?: return@Canvas
        val br = (GeneratorsAndRectifiersFacade.evaluateRectifier(GeneratorsAndRectifiersFacade.RectifierTopology.BRIDGE, s.rectVpV, 60.0, s.rectLoadOhm) as? CircuitResult.Ok)?.value ?: return@Canvas
        drawBarPair(listOf(hw.vDcV, ct.vDcV, br.vDcV), listOf(secondaryColor, successColor, accentColor), axisColor)
      }
      ElectronicsMode.BJT -> {
        val r = (AnalogElectronicsFacade.evaluateBjt(s.bjtPolarity, 12.0, s.bjtVceV, s.bjtIbUa, s.bjtBeta) as? CircuitResult.Ok)?.value ?: return@Canvas
        drawCurvePlot(r.vceAxisV.toList(), listOf(r.icCurve1Ma.toList() to secondaryColor.copy(alpha = 0.55f), r.icCurve2Ma.toList() to accentColor, r.icCurve3Ma.toList() to successColor.copy(alpha = 0.7f)), axisColor, highlightX = r.vceV, highlightColor = warnColor)
      }
      ElectronicsMode.TRANSISTOR_BIASING -> {
        val r = (AnalogElectronicsFacade.evaluateBjtBias(s.biasType, 12.0, s.biasRcOhm, s.biasReOhm, s.biasRbKOhm * 1e3, 10_000.0, s.bjtBeta) as? CircuitResult.Ok)?.value ?: return@Canvas
        drawCurvePlot(r.vceLoadLineV.toList(), listOf(r.icLoadLineMa.toList() to accentColor), axisColor, highlightX = r.vceqV, highlightColor = warnColor)
      }
      ElectronicsMode.TRANSISTOR_AMPLIFIERS -> {
        val r = (AnalogElectronicsFacade.evaluateAmplifier(s.ampTopo, 2.0, s.bjtBeta, s.biasRcOhm, s.biasReOhm, 10_000.0, s.ampVinMv) as? CircuitResult.Ok)?.value ?: return@Canvas
        drawCurvePlot(r.freqsHz.map { log10(it) }, listOf(r.magDb.toList() to accentColor), axisColor)
      }
      ElectronicsMode.FET -> {
        val r = (AnalogElectronicsFacade.evaluateFet(s.fetType, s.fetVgsV, s.fetVdsV) as? CircuitResult.Ok)?.value ?: return@Canvas
        drawCurvePlot(r.vdsAxisV.toList(), listOf(r.idCurveMa.toList() to accentColor), axisColor, highlightX = r.vdsV, highlightColor = warnColor)
      }
      ElectronicsMode.MOSFETS -> {
        val r = (AnalogElectronicsFacade.evaluateMosfet(s.mosMode, s.mosVgsV, s.mosVdsV, s.mosVthV) as? CircuitResult.Ok)?.value ?: return@Canvas
        drawCurvePlot(r.vdsAxisV.toList(), listOf(r.idCurveMa.toList() to accentColor, r.idHalfVgsMa.toList() to secondaryColor.copy(alpha = 0.6f)), axisColor, highlightX = s.mosVdsV, highlightColor = warnColor)
      }
      ElectronicsMode.OP_AMPS -> {
        val r = (AnalogElectronicsFacade.evaluateOpAmp(s.opAmpTopo, s.opAmpVin1V, s.opAmpVin2V, s.opAmpRinKOhm * 1e3, s.opAmpRfKOhm * 1e3, s.opAmpRailV) as? CircuitResult.Ok)?.value ?: return@Canvas
        drawCurvePlot(r.vinSweepV.toList(), listOf(r.voutSweepV.toList() to accentColor), axisColor, highlightX = s.opAmpVin1V, highlightColor = warnColor)
      }
      ElectronicsMode.COMPARATORS -> {
        val r = (AnalogElectronicsFacade.evaluateComparator(s.compInverting, s.compHysteresis, 0.0, 0.6, s.compNoiseV) as? CircuitResult.Ok)?.value ?: return@Canvas
        drawCurvePlot(r.timesMs.toList(), listOf(r.vInNoisyV.toList() to secondaryColor.copy(alpha = 0.65f), r.vOutV.toList() to accentColor), axisColor)
      }
      ElectronicsMode.OSCILLATORS -> {
        val r = (AnalogElectronicsFacade.evaluateOscillator(s.oscType, s.oscRKOhm, s.oscCNf, 10.0, s.oscGain) as? CircuitResult.Ok)?.value ?: return@Canvas
        drawCurvePlot(r.timesMs.toList(), listOf(r.vOutV.toList() to accentColor, r.envelopeV.toList() to warnColor.copy(alpha = 0.6f)), axisColor)
      }
      ElectronicsMode.LOGIC_GATES -> {
        val r = DigitalAndSensorsFacade.evaluateLogicGate(s.gateType, s.gateA, s.gateB, s.gateDelayNs)
        drawCurvePlot(r.timeNs.toList(), listOf(r.waveOut.toList() to accentColor), axisColor)
      }
      ElectronicsMode.FLIP_FLOPS -> {
        val r = DigitalAndSensorsFacade.evaluateFlipFlop(s.ffType, s.ffIn1, s.ffIn2, s.ffQPrev)
        val xs = r.clockEdges.map { it.toDouble() }
        drawCurvePlot(xs, listOf(r.seqQ.map { it.toDouble() } to accentColor, r.seqIn1.map { it * 0.45 + 1.2 } to secondaryColor.copy(alpha = 0.65f)), axisColor)
      }
      ElectronicsMode.DIGITAL_COUNTERS -> {
        val r = DigitalAndSensorsFacade.evaluateCounter(s.ctrSync, s.ctrUp, s.ctrMod, s.ctrEnable, s.ctrReset)
        val xs = List(r.states.size) { it.toDouble() }
        drawCurvePlot(xs, listOf(r.states.map { it.toDouble() } to accentColor, r.bitTraces[0].map { it.toDouble() * 3.0 } to successColor.copy(alpha = 0.7f)), axisColor)
      }
      ElectronicsMode.ADC -> {
        val r = (DigitalAndSensorsFacade.evaluateAdc(s.adcBits, 5.0, s.adcSigHz, s.adcSampleHz, s.adcProbeV) as? CircuitResult.Ok)?.value ?: return@Canvas
        drawCurvePlot(r.timesMs.toList(), listOf(r.analogWaveV.toList() to secondaryColor.copy(alpha = 0.6f)), axisColor)
        val tMax = max(1e-3, r.timesMs.last())
        for (i in r.sampledTimesMs.indices) {
          val px = (r.sampledTimesMs[i] / tMax * size.width * 0.84 + size.width * 0.08).toFloat()
          val py = (size.height * 0.88 - r.sampledV[i] / 5.0 * size.height * 0.76).toFloat()
          drawCircle(if (r.isAliased) warnColor else accentColor, 6f, Offset(px, py))
        }
      }
      ElectronicsMode.DAC -> {
        val r = (DigitalAndSensorsFacade.evaluateDac(s.dacTopo, s.dacBits, 5.0, s.dacCode) as? CircuitResult.Ok)?.value ?: return@Canvas
        drawCurvePlot(r.codes.toList(), listOf(r.staircaseV.toList() to accentColor), axisColor, highlightX = r.code.toDouble(), highlightColor = warnColor)
      }
      ElectronicsMode.IC_FUNDAMENTALS -> {
        val r = DigitalAndSensorsFacade.evaluateIcFundamentals(s.icCat, s.icLogT, s.icVdd, s.icClockMhz, s.icAmbientC, 45.0)
        // Draw 4 functional blocks + thermal bar indicator
        val boxW = size.width * 0.19f
        val boxH = size.height * 0.28f
        val cy = size.height * 0.36f
        r.blockLabels.indices.forEach { i ->
          val bx = size.width * (0.06f + i * 0.23f)
          drawRect(accentColor.copy(alpha = 0.2f), Offset(bx, cy - boxH * 0.5f), Size(boxW, boxH))
          drawRect(accentColor, Offset(bx, cy - boxH * 0.5f), Size(boxW, boxH), style = Stroke(3f))
          if (i < 3) drawLine(successColor, Offset(bx + boxW, cy), Offset(bx + size.width * 0.23f, cy), 4f)
        }
        val thermalFrac = (r.junctionC / 150.0).coerceIn(0.05, 1.0).toFloat()
        val barTop = size.height * 0.72f
        val barW = size.width * 0.86f
        drawRect(colors.surface.copy(alpha = 0.7f), Offset(size.width * 0.07f, barTop), Size(barW, 24f))
        drawRect(if (r.isOverTemp) warnColor else successColor, Offset(size.width * 0.07f, barTop), Size(barW * thermalFrac, 24f))
      }
      ElectronicsMode.SENSORS_TRANSDUCERS -> {
        val r = DigitalAndSensorsFacade.evaluateSensor(s.sensorType, s.sensorFrac, s.sensorNlPct, 1.5, s.sensorTauMs)
        drawCurvePlot(r.inputs.toList(), listOf(r.idealCurve.toList() to secondaryColor.copy(alpha = 0.55f), r.forwardCurve.toList() to accentColor, r.reverseCurve.toList() to warnColor), axisColor, highlightX = r.inputValue, highlightColor = successColor)
      }
      ElectronicsMode.NETWORK_GRAPH_THEORY -> {
        val r = (NetworkFoundationsFacade.analyzeGraphTopology(s.graphTopo) as? CircuitResult.Ok)?.value ?: return@Canvas
        val n = r.nodesN
        val cx = size.width * 0.5f
        val cy = size.height * 0.5f
        val rad = minOf(size.width, size.height) * 0.34f
        val pts = (0 until n).map { i ->
          val ang = -PI * 0.5 + 2.0 * PI * i / n
          Offset(cx + (rad * cos(ang)).toFloat(), cy + (rad * sin(ang)).toFloat())
        }
        val treeSet = r.treeEdgeIndices.toSet()
        r.topology.edges.forEachIndexed { eIdx, (u, v) ->
          val isTree = eIdx in treeSet
          drawLine(if (isTree) accentColor else warnColor, pts[u], pts[v], if (isTree) 6f else 3f)
        }
        pts.forEach { p ->
          drawCircle(successColor, 14f, p)
          drawCircle(colors.surface, 8f, p)
        }
      }
      ElectronicsMode.TWO_PORT_NETWORKS -> {
        val r = (NetworkFoundationsFacade.evaluateTwoPort(s.twoPortPreset, s.tpR1, s.tpR2, s.tpR3, 1.0, s.tpFreqHz, 50.0, s.tpLoadOhm) as? CircuitResult.Ok)?.value ?: return@Canvas
        val z = r.zMatrix
        val vals = listOf(z[0, 0].abs(), z[0, 1].abs(), z[1, 0].abs(), z[1, 1].abs())
        drawBarPair(vals, listOf(accentColor, warnColor, successColor, secondaryColor), axisColor)
      }
      else -> drawCi23Stage(mode, s, accentColor, warnColor, successColor, secondaryColor, axisColor)
    }
  }
}
