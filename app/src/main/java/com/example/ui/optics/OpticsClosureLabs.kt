package com.example.ui.optics

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.physics.optics.DiffractionApertureEngine
import com.example.physics.optics.DispersiveGlass
import com.example.physics.optics.LightSourcePreset
import com.example.physics.optics.OpticalIndexMedium
import com.example.physics.optics.PolarizationKind
import com.example.physics.optics.PrismGlassPreset
import com.example.physics.optics.RectilinearMode
import com.example.physics.optics.RefractorType
import com.example.physics.optics.SphericalMirrorGeometryEngine
import com.example.physics.optics.SphericalMirrorType
import com.example.ui.designsystem.LabBranchId
import com.example.ui.designsystem.LabPresetChip
import com.example.ui.designsystem.LabSurface
import com.example.ui.designsystem.LabSurfaceTone
import com.example.ui.designsystem.LabTokens
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** Material 3 slider matching the Optics Precision Bench inspector control style. */
@Composable
private fun LabParameterSlider(
  label: String,
  value: Double,
  range: ClosedFloatingPointRange<Double>,
  unit: String,
  accent: Color,
  onValueChange: (Double) -> Unit,
  testTag: String,
) {
  val colors = LabTokens.colors
  Column(modifier = Modifier.fillMaxWidth()) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Text(label, style = LabTokens.typography.label, color = colors.textSecondary)
      val formatted = if (unit.isEmpty()) fmtOpt(value, 2) else "${fmtOpt(value, 2)} $unit"
      Text(formatted, style = LabTokens.typography.telemetryCompact, color = colors.textPrimary)
    }
    Slider(
      value = value.toFloat().coerceIn(range.start.toFloat(), range.endInclusive.toFloat()),
      onValueChange = { onValueChange(it.toDouble()) },
      valueRange = range.start.toFloat()..range.endInclusive.toFloat(),
      colors = SliderDefaults.colors(
        thumbColor = accent,
        activeTrackColor = accent,
        inactiveTrackColor = colors.borderSubtle,
      ),
      modifier = Modifier
        .fillMaxWidth()
        .testTag(testTag),
    )
  }
}

/** Clean multi-purpose Canvas curve plot with physical bounds labels and disconnected branch paths. */
@Composable
internal fun OpticsCurveCanvas(
  title: String,
  series: List<Pair<List<Pair<Double, Double>>, Color>>,
  testTag: String,
  highlightX: Double? = null,
  referenceY: Double? = null,
  zeroLine: Boolean = false,
  xAxisNote: String? = null,
  heightDp: Int = 200,
) {
  val colors = LabTokens.colors
  val accent = colors.branches.accentFor(LabBranchId.OPTICS)
  LabSurface(
    tone = LabSurfaceTone.BASE,
    testTag = testTag,
    modifier = Modifier.fillMaxWidth(),
  ) {
    Text(
      text = title,
      style = LabTokens.typography.microLabel,
      color = colors.textMuted,
      modifier = Modifier.padding(bottom = 6.dp),
    )
    Canvas(
      modifier = Modifier
        .fillMaxWidth()
        .height(heightDp.dp),
    ) {
      val allPts = series.flatMap { it.first }
      if (allPts.isEmpty()) return@Canvas
      val xMin = allPts.minOf { it.first }
      val xMax = allPts.maxOf { it.first }.let { if (abs(it - xMin) < 1e-9) xMin + 1.0 else it }
      var yMin = allPts.minOf { it.second }
      var yMax = allPts.maxOf { it.second }
      if (referenceY != null) {
        yMin = minOf(yMin, referenceY)
        yMax = maxOf(yMax, referenceY)
      }
      if (abs(yMax - yMin) < 1e-9) yMax = yMin + 1.0
      val pad = 16.dp.toPx()
      val w = (size.width - 2f * pad).coerceAtLeast(1f)
      val h = (size.height - 2f * pad).coerceAtLeast(1f)
      fun px(x: Double): Float = pad + (((x - xMin) / (xMax - xMin)) * w).toFloat()
      fun py(y: Double): Float = pad + ((1.0 - (y - yMin) / (yMax - yMin)) * h).toFloat()

      if (zeroLine && yMin < 0.0 && yMax > 0.0) {
        val zy = py(0.0)
        drawLine(colors.borderSubtle, Offset(pad, zy), Offset(size.width - pad, zy), strokeWidth = 1.5f)
      }
      if (referenceY != null && referenceY in yMin..yMax) {
        val ry = py(referenceY)
        drawLine(
          color = colors.textMuted,
          start = Offset(pad, ry),
          end = Offset(size.width - pad, ry),
          strokeWidth = 2f,
          pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f)),
        )
      }
      drawLine(colors.divider, Offset(pad, size.height - pad), Offset(size.width - pad, size.height - pad), strokeWidth = 1f)
      drawLine(colors.divider, Offset(pad, pad), Offset(pad, size.height - pad), strokeWidth = 1f)

      // Each series entry draws an independent Path, keeping asymptote branches cleanly separated.
      series.forEach { (pts, col) ->
        if (pts.size < 2) return@forEach
        val path = Path()
        pts.forEachIndexed { idx, p ->
          val x = px(p.first)
          val y = py(p.second)
          if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, color = col, style = Stroke(width = 3.5f))
      }

      if (highlightX != null && highlightX in xMin..xMax) {
        val hx = px(highlightX)
        drawLine(accent.copy(alpha = 0.7f), Offset(hx, pad), Offset(hx, size.height - pad), strokeWidth = 2f)
      }
    }
    if (xAxisNote != null) {
      Text(
        text = xAxisNote,
        style = LabTokens.typography.microLabel,
        color = colors.textMuted,
        modifier = Modifier.padding(top = 4.dp),
      )
    }
  }
}

/** 2D parametric polarization ellipse with optional dashed linear analyzer axis at θ_pol. */
@Composable
internal fun OpticsEllipseCanvas(
  title: String,
  points: List<Pair<Double, Double>>,
  testTag: String,
  analyzerAngleDeg: Double? = null,
) {
  val colors = LabTokens.colors
  val accent = colors.branches.accentFor(LabBranchId.OPTICS)
  val secondary = colors.branches.accentFor(LabBranchId.ELECTROMAGNETISM)
  LabSurface(
    tone = LabSurfaceTone.BASE,
    testTag = testTag,
    modifier = Modifier.fillMaxWidth(),
  ) {
    Text(title, style = LabTokens.typography.microLabel, color = colors.textMuted, modifier = Modifier.padding(bottom = 6.dp))
    Canvas(
      modifier = Modifier
        .fillMaxWidth()
        .height(210.dp),
    ) {
      val cx = size.width * 0.5f
      val cy = size.height * 0.5f
      val r = (minOf(size.width, size.height) * 0.38f)
      drawLine(colors.divider, Offset(cx - r * 1.15f, cy), Offset(cx + r * 1.15f, cy), strokeWidth = 1.5f)
      drawLine(colors.divider, Offset(cx, cy - r * 1.15f), Offset(cx, cy + r * 1.15f), strokeWidth = 1.5f)
      if (analyzerAngleDeg != null) {
        val rad = analyzerAngleDeg * PI / 180.0
        val dx = (cos(rad) * r * 1.1).toFloat()
        val dy = (-sin(rad) * r * 1.1).toFloat()
        drawLine(
          color = secondary,
          start = Offset(cx - dx, cy - dy),
          end = Offset(cx + dx, cy + dy),
          strokeWidth = 2.5f,
          pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f)),
        )
      }
      if (points.size >= 2) {
        val maxA = points.maxOf { maxOf(abs(it.first), abs(it.second)) }.coerceAtLeast(0.1)
        val path = Path()
        points.forEachIndexed { i, (x, y) ->
          val sx = cx + (x / maxA * r).toFloat()
          val sy = cy - (y / maxA * r).toFloat()
          if (i == 0) path.moveTo(sx, sy) else path.lineTo(sx, sy)
        }
        drawPath(path, accent, style = Stroke(width = 4f))
        val p0 = points.first()
        drawCircle(accent, radius = 6f, center = Offset(cx + (p0.first / maxA * r).toFloat(), cy - (p0.second / maxA * r).toFloat()))
      }
    }
  }
}

/** Physically honest isotropic orientation ensemble for unpolarized light (DoP = 0). */
@Composable
internal fun OpticsUnpolarizedCanvas(
  analyzerAngleDeg: Double,
  testTag: String,
) {
  val colors = LabTokens.colors
  val accent = colors.branches.accentFor(LabBranchId.OPTICS)
  val secondary = colors.branches.accentFor(LabBranchId.ELECTROMAGNETISM)
  LabSurface(
    tone = LabSurfaceTone.BASE,
    testTag = testTag,
    modifier = Modifier.fillMaxWidth(),
  ) {
    Text(
      text = "Unpolarized — isotropic equal-weight E-field orientations (DoP = 0) vs analyzer ${fmtOpt(analyzerAngleDeg, 0)}°",
      style = LabTokens.typography.microLabel,
      color = colors.textMuted,
      modifier = Modifier.padding(bottom = 6.dp),
    )
    Canvas(
      modifier = Modifier
        .fillMaxWidth()
        .height(210.dp),
    ) {
      val cx = size.width * 0.5f
      val cy = size.height * 0.5f
      val r = (minOf(size.width, size.height) * 0.36f)
      drawCircle(colors.borderSubtle, radius = r, center = Offset(cx, cy), style = Stroke(width = 1.5f))
      for (k in 0 until 12) {
        val ang = k * PI / 12.0
        val dx = (cos(ang) * r * 0.92).toFloat()
        val dy = (-sin(ang) * r * 0.92).toFloat()
        drawLine(accent.copy(alpha = 0.65f), Offset(cx - dx, cy - dy), Offset(cx + dx, cy + dy), strokeWidth = 2.5f)
      }
      val rad = analyzerAngleDeg * PI / 180.0
      val adx = (cos(rad) * r * 1.15).toFloat()
      val ady = (-sin(rad) * r * 1.15).toFloat()
      drawLine(
        color = secondary,
        start = Offset(cx - adx, cy - ady),
        end = Offset(cx + adx, cy + ady),
        strokeWidth = 3f,
        pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f)),
      )
      drawCircle(accent, radius = 4f, center = Offset(cx, cy))
    }
  }
}

/** Projected 3D orthogonal E (vertical y) and B (isometric z) plane EM wave scaled by E₀ and n. */
@Composable
internal fun OpticsEmWaveCanvas(
  eFieldVPerM: Double,
  mediumIndex: Double,
  bFieldNT: Double,
  testTag: String,
) {
  val colors = LabTokens.colors
  val accent = colors.branches.accentFor(LabBranchId.OPTICS)
  val secondary = colors.branches.accentFor(LabBranchId.ELECTROMAGNETISM)
  LabSurface(
    tone = LabSurfaceTone.BASE,
    testTag = testTag,
    modifier = Modifier.fillMaxWidth(),
  ) {
    Text(
      text = "Orthogonal E (y, accent) ⊥ B (z, sec) along k (x) — E₀=${fmtOpt(eFieldVPerM, 0)} V/m, B₀=${fmtOpt(bFieldNT, 0)} nT, n=${fmtOpt(mediumIndex, 2)}",
      style = LabTokens.typography.microLabel,
      color = colors.textMuted,
      modifier = Modifier.padding(bottom = 6.dp),
    )
    Canvas(
      modifier = Modifier
        .fillMaxWidth()
        .height(210.dp),
    ) {
      val pad = 22.dp.toPx()
      val w = (size.width - 2f * pad).coerceAtLeast(1f)
      val cy = size.height * 0.5f
      val maxAmpPx = size.height * 0.34f
      val eNorm = (eFieldVPerM / 1000.0).coerceIn(0.18, 0.95)
      val bNorm = (eNorm * mediumIndex * 0.45).coerceIn(0.12, 0.95)
      val cycles = 2.0 * mediumIndex // λ = λ₀ / n visibly compresses wavelength in denser media.

      // Propagation axis k (+x)
      drawLine(colors.divider, Offset(pad, cy), Offset(size.width - pad, cy), strokeWidth = 2f)
      // Vertical E axis arrow
      drawLine(accent.copy(alpha = 0.5f), Offset(pad, cy - maxAmpPx), Offset(pad, cy + maxAmpPx), strokeWidth = 1.5f)

      val ePath = Path()
      val bPath = Path()
      val steps = 100
      val zSkewX = 0.52f
      val zSkewY = 0.36f
      for (i in 0..steps) {
        val u = i / steps.toDouble()
        val xBase = pad + (u * w).toFloat()
        val s = sin(2.0 * PI * cycles * u)
        val ey = (cy - s * eNorm * maxAmpPx).toFloat()
        val bx = xBase + (s * bNorm * maxAmpPx * zSkewX).toFloat()
        val by = cy + (s * bNorm * maxAmpPx * zSkewY).toFloat()
        if (i == 0) {
          ePath.moveTo(xBase, ey)
          bPath.moveTo(bx, by)
        } else {
          ePath.lineTo(xBase, ey)
          bPath.lineTo(bx, by)
        }
        if (i % 5 == 0) {
          drawLine(accent.copy(alpha = 0.35f), Offset(xBase, cy), Offset(xBase, ey), strokeWidth = 1.2f)
          drawLine(secondary.copy(alpha = 0.35f), Offset(xBase, cy), Offset(bx, by), strokeWidth = 1.2f)
        }
      }
      drawPath(ePath, color = accent, style = Stroke(width = 3.5f))
      drawPath(bPath, color = secondary, style = Stroke(width = 3.5f))
    }
    Text(
      text = "Scale: B₀/E₀ = n/c (wave cycles scale ∝ n since λ = λ₀/n; E₀ normalized to 1000 V/m)",
      style = LabTokens.typography.microLabel,
      color = colors.textMuted,
      modifier = Modifier.padding(top = 4.dp),
    )
  }
}

/** Dispatches the Canvas visual stage for all 27 Branch O closure modes. */
@Composable
internal fun OpticsClosureStage(mode: OpticsMode, s: OpticsClosureState) {
  val colors = LabTokens.colors
  val accent = colors.branches.accentFor(LabBranchId.OPTICS)
  val secondary = colors.branches.accentFor(LabBranchId.ELECTROMAGNETISM)
  val tertiary = colors.branches.accentFor(LabBranchId.OSCILLATIONS_WAVES)
  val tag = "optics_closure_stage_${mode.curriculumId.lowercase()}"

  when (mode) {
    OpticsMode.NATURE_OF_LIGHT -> {
      val r = s.evalO1()
      OpticsCurveCanvas(
        title = "EM wave in fixed ${fmtOpt(r.windowWavelengthNm, 0)} nm window (N = ${fmtOpt(r.visibleCycles, 2)} cycles, λ = ${fmtOpt(r.wavelengthNm, 0)} nm)",
        series = listOf(r.waveSample.mapIndexed { i, v -> (i.toDouble() / (r.waveSample.size - 1) * r.windowWavelengthNm) to v } to accent),
        testTag = tag,
        zeroLine = true,
        xAxisNote = "x: 0 to ${fmtOpt(r.windowWavelengthNm, 0)} nm (scaled monotonically as N = 1500/λ)",
      )
    }
    OpticsMode.RECTILINEAR_PROPAGATION -> {
      val r = s.evalO2()
      OpticsCurveCanvas(
        title = "${r.mode.label} transverse irradiance profile",
        series = listOf(r.intensityProfileCm to accent),
        testTag = tag,
        zeroLine = false,
        xAxisNote = "Screen y: −${fmtOpt(r.halfSpanCm, 1)} cm to +${fmtOpt(r.halfSpanCm, 1)} cm (u = ${fmtOpt(s.o2SourceToMaskCm, 0)} cm)",
      )
    }
    OpticsMode.SPEED_OF_LIGHT -> {
      val r = s.evalO3()
      Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
        OpticsCurveCanvas(
          title = "Fizeau c_meas = 4Nd f_rev vs exact c (×10⁸ m/s) — N=${s.o3Teeth}, d=8.63 km",
          series = listOf(r.fizeauSweepCurve to secondary),
          testTag = tag,
          highlightX = s.o3RevPerS,
          referenceY = r.exactSpeedMps * 1e-8,
          xAxisNote = "Wheel speed f_rev: 4–30 rev/s (exact first eclipse at ${fmtOpt(r.fizeauExactRevPerS, 2)} rev/s)",
          heightDp = 150,
        )
        OpticsCurveCanvas(
          title = "Medium phase speed v(n) = c / n (×10⁸ m/s)",
          series = listOf(r.mediumSpeedCurve to accent),
          testTag = "${tag}_medium",
          highlightX = s.o3MediumIndex,
          xAxisNote = "Refractive index n: 1.0–2.6",
          heightDp = 130,
        )
      }
    }
    OpticsMode.REFLECTION_OF_LIGHT -> {
      val r = s.evalO4()
      OpticsCurveCanvas(
        title = "Area-normalized angular lobe p(θ) — ${r.regimeLabel} (∫p dθ = ${fmtOpt(r.integratedLobeSum, 2)})",
        series = listOf(r.scatteredLobeDeg to accent),
        testTag = tag,
        highlightX = s.o4IncidenceDeg,
        xAxisNote = "Reflected angle θ: −80° to +80° (qualitative 1D heuristic blend)",
      )
    }
    OpticsMode.SPHERICAL_MIRRORS -> {
      val r = s.evalO7()
      OpticsCurveCanvas(
        title = "Mirror profile sagitta s(y) — R = ${fmtOpt(r.radiusOfCurvatureCm, 0)} cm, y_eff = ${fmtOpt(r.effectiveApertureCm, 1)} cm",
        series = listOf(r.profileCurveCm to accent),
        testTag = tag,
        highlightX = r.effectiveApertureCm,
        zeroLine = true,
        xAxisNote = "Aperture radius y: 0 to ${fmtOpt(r.effectiveApertureCm, 1)} cm (max allowed 0.65R = ${fmtOpt(r.maxAllowedApertureCm, 1)} cm)",
      )
    }
    OpticsMode.CONCAVE_MIRRORS -> {
      val r = s.evalO8()
      OpticsCurveCanvas(
        title = "Concave mirror dᵢ(dₒ) [cm] — ${r.zoneLabel} (branches split at dₒ = f)",
        series = listOf(r.diVirtualBranchCm to secondary, r.diRealBranchCm to accent),
        testTag = tag,
        highlightX = s.o8ObjectDistM * 100.0,
        zeroLine = true,
        xAxisNote = "dₒ: virtual inside F (secondary) | real outside F (accent), asymptote at ${fmtOpt(s.o8FocalM * 100.0, 0)} cm",
      )
    }
    OpticsMode.CONVEX_MIRRORS -> {
      val r = s.evalO9()
      OpticsCurveCanvas(
        title = "Convex mirror virtual dᵢ(dₒ) [cm] — FOV ${fmtOpt(r.fieldOfViewDeg, 0)}° (Ø=${fmtOpt(r.mirrorApertureM, 2)} m)",
        series = listOf(r.diCurveCm to secondary),
        testTag = tag,
        highlightX = s.o9ObjectDistM * 100.0,
        xAxisNote = "Object distance dₒ: 15–310 cm (always virtual & diminished)",
      )
    }
    OpticsMode.MAGNIFICATION -> {
      val r = s.evalO11()
      OpticsCurveCanvas(
        title = "Lateral magnification m_T(dₒ) for f = ${fmtOpt(s.o11FocalCm, 0)} cm (split at dₒ = f)",
        series = listOf(r.virtualBranchCurve to secondary, r.realBranchCurve to accent),
        testTag = tag,
        highlightX = s.o11ObjectCm,
        zeroLine = true,
        xAxisNote = "dₒ: virtual upright dₒ < f (secondary) | real inverted dₒ > f (accent)",
      )
    }
    OpticsMode.REFRACTION_OF_LIGHT -> {
      val r = s.evalO12()
      if (r.isTotalInternalReflection) {
        LabSurface(tone = LabSurfaceTone.BASE, testTag = tag, modifier = Modifier.fillMaxWidth()) {
          Text("Total Internal Reflection (no transmitted ray)", style = LabTokens.typography.cardTitle, color = colors.textPrimary)
          Text(
            text = "n₁ = ${fmtOpt(r.snell.n1, 2)} > n₂ = ${fmtOpt(r.snell.n2, 2)} and θ₁ = ${fmtOpt(r.snell.incidenceAngleDeg, 1)}° exceeds critical angle θ_c = ${r.criticalAngleDeg?.let { fmtOpt(it, 1) } ?: "—"}°. Fermat refracted-ray OPL curve is omitted rather than fabricated.",
            style = LabTokens.typography.bodySecondary,
            color = colors.textSecondary,
            modifier = Modifier.padding(top = 6.dp),
          )
        }
      } else {
        OpticsCurveCanvas(
          title = "Fermat optical path length OPL(x/L) — minimum at Snell intercept",
          series = listOf(r.oplCurve to accent),
          testTag = tag,
          highlightX = r.optimalInterceptNorm,
          xAxisNote = "Normalized boundary intercept x/L: 0 to 1",
        )
      }
    }
    OpticsMode.REFRACTIVE_INDEX -> {
      val r = s.evalO13()
      OpticsCurveCanvas(
        title = "Cauchy dispersion n(λ) — ${s.o13Medium.label}",
        series = listOf(r.dispersionCurve to accent),
        testTag = tag,
        highlightX = s.o13WavelengthNm,
      )
    }
    OpticsMode.SCATTERING_OF_LIGHT -> {
      val r = s.evalO20()
      OpticsCurveCanvas(
        title = "Exact Lorenz–Mie Q_sca(λ) spectrum — ${r.regimeLabel}",
        series = listOf(r.spectrumBlueToRed to accent),
        testTag = tag,
        highlightX = s.o20WavelengthNm,
      )
    }
    OpticsMode.LENS_ABERRATIONS -> {
      val r = s.evalO27()
      OpticsCurveCanvas(
        title = "Transverse blur vs zone height y [µm]: SA (accent), Chrom (sec), Petzval (tert) — ${r.glass.name}",
        series = listOf(
          r.sphericalBlurVsApertureUm to accent,
          r.chromaticBlurVsApertureUm to secondary,
          r.petzvalDefocusVsApertureUm to tertiary,
        ),
        testTag = tag,
        xAxisNote = "Aperture zone y: 0 to ${fmtOpt(s.o27ApertureMm * 0.5, 1)} mm (field h = ${fmtOpt(s.o27FieldMm, 1)} mm, RMS = ${fmtOpt(r.combinedSpotUm, 0)} µm)",
      )
    }
    OpticsMode.REFRACTING_TELESCOPES -> {
      val r = s.evalO32()
      OpticsCurveCanvas(
        title = "${r.type.label} signed M(f_e) — L = ${fmtOpt(r.tubeLengthMm, 0)} mm, D = ${fmtOpt(r.objectiveDiameterMm, 0)} mm",
        series = listOf(r.signedMagCurve to if (r.isErect) secondary else accent),
        testTag = tag,
        highlightX = s.o32FeMm,
        zeroLine = true,
        xAxisNote = "Eyepiece focal length f_e: 10–60 mm (Keplerian < 0 inverted, Galilean > 0 erect)",
      )
    }
    OpticsMode.INTERFERENCE_OF_LIGHT -> {
      val r = s.evalO41()
      OpticsCurveCanvas(
        title = "Two-beam interference I(δ)/I_max — V = ${fmtOpt(r.visibility, 2)}",
        series = listOf(r.phaseCurve to accent),
        testTag = tag,
        highlightX = s.o41PhaseDeg,
      )
    }
    OpticsMode.DIFFRACTION_OF_LIGHT -> {
      val r = s.evalO48()
      val plotTitle = if (r.isNearFieldActive) {
        "Fresnel near-field profile (N_F = ${fmtOpt(r.fresnel.fresnelNumber, 2)} > 0.5, a = ${fmtOpt(r.effectiveApertureMm, 2)} mm)"
      } else {
        "Fraunhofer far-field sinc² profile (N_F = ${fmtOpt(r.fresnel.fresnelNumber, 3)}, a = ${fmtOpt(r.effectiveApertureMm, 2)} mm)"
      }
      val xNote = if (r.isNearFieldActive) {
        "Position x: −${fmtOpt(r.effectiveApertureMm, 2)} to +${fmtOpt(r.effectiveApertureMm, 2)} mm"
      } else {
        "Diffraction angle θ around central lobe (L = ${fmtOpt(r.effectiveDistanceM, 2)} m, λ = ${fmtOpt(r.effectiveWavelengthNm, 0)} nm)"
      }
      OpticsCurveCanvas(
        title = plotTitle,
        series = listOf(r.activeProfile to if (r.isNearFieldActive) secondary else accent),
        testTag = tag,
        xAxisNote = xNote,
      )
    }
    OpticsMode.SINGLE_SLIT_DIFFRACTION -> {
      val r = s.evalO51()
      OpticsCurveCanvas(
        title = "Single-slit sinc²(θ) — θ₁ = ${fmtOpt(r.firstMinAngleDeg, 2)}°, W = ${fmtOpt(r.centralWidthMm, 1)} mm",
        series = listOf(r.profile to accent),
        testTag = tag,
        zeroLine = true,
        xAxisNote = "Angle θ: −${fmtOpt(r.angularWindowDeg, 1)}° to +${fmtOpt(r.angularWindowDeg, 1)}° (fixed window so a and λ visibly resize lobe)",
      )
    }
    OpticsMode.DOUBLE_SLIT_DIFFRACTION -> {
      val r = s.evalO52()
      OpticsCurveCanvas(
        title = "Double-slit cos²(δ/2) × sinc²(β) envelope (d/a = ${fmtOpt(r.dOverARatio, 2)})",
        series = listOf(r.profile to accent, r.envelope to secondary.copy(alpha = 0.65f)),
        testTag = tag,
      )
    }
    OpticsMode.POLARIZATION_OF_LIGHT -> {
      val r = s.evalO56()
      if (r.kind == PolarizationKind.UNPOLARIZED) {
        OpticsUnpolarizedCanvas(analyzerAngleDeg = r.analyzerAngleDeg, testTag = tag)
      } else {
        OpticsEllipseCanvas(
          title = "${r.kind.label} vs analyzer axis θ=${fmtOpt(r.analyzerAngleDeg, 0)}° (T = ${fmtOpt(r.polarizerTransmission * 100.0, 1)}%)",
          points = r.locusPoints,
          testTag = tag,
          analyzerAngleDeg = r.analyzerAngleDeg,
        )
      }
    }
    OpticsMode.MALUS_LAW -> {
      val r = s.evalO57()
      OpticsCurveCanvas(
        title = "Malus transmission I(θ)/I₀ — ${fmtOpt(r.transmittedFraction * 100.0, 1)}%",
        series = listOf(r.curve to accent),
        testTag = tag,
        highlightX = s.o57AnalyzerDeg,
      )
    }
    OpticsMode.BREWSTERS_LAW -> {
      val r = s.evalO58()
      OpticsCurveCanvas(
        title = "Fresnel R_s (primary) & R_p (zero at θ_B = ${fmtOpt(r.brewsterAngleDeg, 1)}°)",
        series = listOf(r.rsCurve to accent, r.rpCurve to secondary),
        testTag = tag,
        highlightX = s.o58AngleDeg,
      )
    }
    OpticsMode.CIRCULAR_ELLIPTICAL_POL -> {
      val r = s.evalO62()
      OpticsEllipseCanvas("Polarization ellipse — ${r.stateLabel} (χ = ${fmtOpt(r.ellipticityDeg, 1)}°)", r.ellipsePoints, tag)
    }
    OpticsMode.EM_NATURE_OF_LIGHT -> {
      val r = s.evalO63()
      OpticsEmWaveCanvas(
        eFieldVPerM = r.eFieldVPerM,
        mediumIndex = r.mediumIndex,
        bFieldNT = r.bFieldNT,
        testTag = tag,
      )
    }
    OpticsMode.DISPERSION_RELATIONS -> {
      val r = s.evalO64()
      OpticsCurveCanvas(
        title = "Sellmeier dispersion n(λ) — ${s.o64Glass.label}",
        series = listOf(r.indexCurve to accent),
        testTag = tag,
        highlightX = s.o64WavelengthNm,
      )
    }
    OpticsMode.GROUP_PHASE_VELOCITY -> {
      val r = s.evalO65()
      OpticsCurveCanvas(
        title = "${s.o65Glass.label}: v_p/c (accent) vs v_g/c (secondary) — n=${fmtOpt(r.indexN, 3)}, n_g=${fmtOpt(r.groupIndexNg, 3)}",
        series = listOf(r.phaseVelocityCurve to accent, r.groupVelocityCurve to secondary),
        testTag = tag,
        highlightX = s.o65WavelengthNm,
        xAxisNote = "Wavelength λ: 400–1500 nm (v_g < v_p in normal dispersion)",
      )
    }
    OpticsMode.OPTICAL_COHERENCE -> {
      val r = s.evalO66()
      Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
        OpticsCurveCanvas(
          title = "Temporal |γ(Δs)| — ${s.o66Preset.label} (L_c = ${fmtOpt(r.temporal.coherenceLengthUm, 1)} µm)",
          series = listOf(r.temporalCurveUm to secondary),
          testTag = "${tag}_temporal",
          xAxisNote = "Optical path difference Δs (µm)",
          heightDp = 135,
        )
        OpticsCurveCanvas(
          title = "Spatial Van Cittert–Zernike |γ₁₂(d)| — first zero w_coh = ${fmtOpt(r.spatialCoherenceWidthMm, 2)} mm",
          series = listOf(r.spatialCurve to accent),
          testTag = tag,
          highlightX = s.o66SlitMm,
          xAxisNote = "Slit separation d (mm) — R = ${fmtOpt(s.o66DistanceM, 1)} m, λ = 550 nm",
          heightDp = 155,
        )
      }
    }
    OpticsMode.PHOTONIC_CRYSTALS -> {
      val r = s.evalO85()
      OpticsCurveCanvas(
        title = "1D Bragg photonic crystal TMM R(λ) — Δω/ω₀ = ${fmtOpt(r.fractionalGapWidth * 100.0, 1)}%",
        series = listOf(r.reflectanceSpectrum to accent),
        testTag = tag,
        highlightX = r.braggWavelengthNm,
      )
    }
    OpticsMode.METAMATERIALS_NRI -> {
      val r = s.evalO86()
      if (r != null) {
        OpticsCurveCanvas(
          title = "Drude+SRR ε'(ω) (accent), μ'(ω) (sec), n'(ω) (tert) — ${r.response.quadrant.name}",
          series = listOf(r.epsCurve to accent, r.muCurve to secondary, r.nRealCurve to tertiary),
          testTag = tag,
          highlightX = s.o86FreqRatio,
          zeroLine = true,
        )
      }
    }
    else -> Unit
  }
}

/** Dedicated interactive parameter controls for all 27 Branch O closure modes. */
@Composable
internal fun OpticsClosureControls(
  mode: OpticsMode,
  s: OpticsClosureState,
  controller: OpticsClosureController,
) {
  val accent = LabTokens.colors.branches.accentFor(LabBranchId.OPTICS)
  Column(verticalArrangement = Arrangement.spacedBy(LabTokens.spacing.xs)) {
    when (mode) {
      OpticsMode.NATURE_OF_LIGHT -> {
        LabParameterSlider("Wavelength λ", s.o1WavelengthNm, 150.0..1500.0, "nm", accent, { controller.update { st -> st.copy(o1WavelengthNm = it) } }, testTag = "o1_lambda")
        LabParameterSlider("Intensity I", s.o1Intensity, 1.0..1000.0, "W/m²", accent, { controller.update { st -> st.copy(o1Intensity = it) } }, testTag = "o1_intensity")
      }
      OpticsMode.RECTILINEAR_PROPAGATION -> {
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          RectilinearMode.entries.forEach { m ->
            LabPresetChip(m.label, s.o2Mode == m, { controller.update { st -> st.copy(o2Mode = m) } }, accentColor = accent, testTag = "o2_mode_${m.name.lowercase()}")
          }
        }
        LabParameterSlider("Source size S", s.o2SourceCm, 0.5..14.0, "cm", accent, { controller.update { st -> st.copy(o2SourceCm = it) } }, testTag = "o2_source")
        LabParameterSlider("Mask/hole D", s.o2MaskCm, 0.5..12.0, "cm", accent, { controller.update { st -> st.copy(o2MaskCm = it) } }, testTag = "o2_mask")
        LabParameterSlider("Source→Mask u", s.o2SourceToMaskCm, 15.0..90.0, "cm", accent, { controller.update { st -> st.copy(o2SourceToMaskCm = it) } }, testTag = "o2_u")
        LabParameterSlider("Screen v", s.o2ScreenCm, 15.0..110.0, "cm", accent, { controller.update { st -> st.copy(o2ScreenCm = it) } }, testTag = "o2_screen")
      }
      OpticsMode.SPEED_OF_LIGHT -> {
        LabParameterSlider("Wheel speed f", s.o3RevPerS, 4.0..30.0, "rev/s", accent, { controller.update { st -> st.copy(o3RevPerS = it) } }, testTag = "o3_frev")
        LabParameterSlider("Medium n", s.o3MediumIndex, 1.0..2.5, "", accent, { controller.update { st -> st.copy(o3MediumIndex = it) } }, testTag = "o3_n")
      }
      OpticsMode.REFLECTION_OF_LIGHT -> {
        LabParameterSlider("Incidence θᵢ", s.o4IncidenceDeg, 0.0..80.0, "°", accent, { controller.update { st -> st.copy(o4IncidenceDeg = it) } }, testTag = "o4_theta")
        LabParameterSlider("Roughness σ", s.o4RoughnessDeg, 0.5..40.0, "°", accent, { controller.update { st -> st.copy(o4RoughnessDeg = it) } }, testTag = "o4_sigma")
      }
      OpticsMode.SPHERICAL_MIRRORS -> {
        val maxAp = SphericalMirrorGeometryEngine.maxApertureForRadius(s.o7RadiusCm)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          SphericalMirrorType.entries.forEach { t ->
            LabPresetChip(t.name, s.o7Type == t, { controller.update { st -> st.copy(o7Type = t) } }, accentColor = accent, testTag = "o7_type_${t.name.lowercase()}")
          }
        }
        LabParameterSlider("Radius R", s.o7RadiusCm, SphericalMirrorGeometryEngine.MIN_RADIUS_CM..140.0, "cm", accent, {
          val nextMax = SphericalMirrorGeometryEngine.maxApertureForRadius(it)
          controller.update { st -> st.copy(o7RadiusCm = it, o7ApertureCm = st.o7ApertureCm.coerceAtMost(nextMax)) }
        }, testTag = "o7_radius")
        LabParameterSlider("Aperture y", s.o7ApertureCm.coerceIn(SphericalMirrorGeometryEngine.MIN_APERTURE_CM, maxAp), SphericalMirrorGeometryEngine.MIN_APERTURE_CM..maxAp, "cm", accent, {
          controller.update { st -> st.copy(o7ApertureCm = it) }
        }, testTag = "o7_aperture")
      }
      OpticsMode.CONCAVE_MIRRORS -> {
        LabParameterSlider("Focal length f", s.o8FocalM, 0.25..1.2, "m", accent, { controller.update { st -> st.copy(o8FocalM = it) } }, testTag = "o8_f")
        LabParameterSlider("Object dist dₒ", s.o8ObjectDistM, 0.15..2.8, "m", accent, { controller.update { st -> st.copy(o8ObjectDistM = it) } }, testTag = "o8_do")
      }
      OpticsMode.CONVEX_MIRRORS -> {
        LabParameterSlider("Focal |f|", s.o9FocalM, 0.25..1.2, "m", accent, { controller.update { st -> st.copy(o9FocalM = it) } }, testTag = "o9_f")
        LabParameterSlider("Object dist dₒ", s.o9ObjectDistM, 0.15..2.8, "m", accent, { controller.update { st -> st.copy(o9ObjectDistM = it) } }, testTag = "o9_do")
        LabParameterSlider("Mirror Ø a", s.o9ApertureM, 0.15..1.00, "m", accent, { controller.update { st -> st.copy(o9ApertureM = it) } }, testTag = "o9_aperture")
      }
      OpticsMode.MAGNIFICATION -> {
        LabParameterSlider("Focal length f", s.o11FocalCm, 8.0..80.0, "cm", accent, { controller.update { st -> st.copy(o11FocalCm = it) } }, testTag = "o11_f")
        LabParameterSlider("Object dₒ", s.o11ObjectCm, 10.0..160.0, "cm", accent, { controller.update { st -> st.copy(o11ObjectCm = it) } }, testTag = "o11_do")
      }
      OpticsMode.REFRACTION_OF_LIGHT -> {
        LabParameterSlider("Medium n₁", s.o12N1, 1.0..2.4, "", accent, { controller.update { st -> st.copy(o12N1 = it) } }, testTag = "o12_n1")
        LabParameterSlider("Medium n₂", s.o12N2, 1.0..2.4, "", accent, { controller.update { st -> st.copy(o12N2 = it) } }, testTag = "o12_n2")
        LabParameterSlider("Incidence θ₁", s.o12AngleDeg, 0.0..78.0, "°", accent, { controller.update { st -> st.copy(o12AngleDeg = it) } }, testTag = "o12_theta")
      }
      OpticsMode.REFRACTIVE_INDEX -> {
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          OpticalIndexMedium.entries.forEach { m ->
            LabPresetChip(m.label, s.o13Medium == m, { controller.update { st -> st.copy(o13Medium = m) } }, accentColor = accent, testTag = "o13_med_${m.name.lowercase()}")
          }
        }
        LabParameterSlider("Wavelength λ", s.o13WavelengthNm, 380.0..750.0, "nm", accent, { controller.update { st -> st.copy(o13WavelengthNm = it) } }, testTag = "o13_lambda")
      }
      OpticsMode.SCATTERING_OF_LIGHT -> {
        LabParameterSlider("Radius a", s.o20RadiusNm, 10.0..600.0, "nm", accent, { controller.update { st -> st.copy(o20RadiusNm = it) } }, testTag = "o20_a")
        LabParameterSlider("Wavelength λ", s.o20WavelengthNm, 380.0..740.0, "nm", accent, { controller.update { st -> st.copy(o20WavelengthNm = it) } }, testTag = "o20_lambda")
        LabParameterSlider("Index m", s.o20Index, 1.1..2.1, "", accent, { controller.update { st -> st.copy(o20Index = it) } }, testTag = "o20_m")
      }
      OpticsMode.LENS_ABERRATIONS -> {
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          PrismGlassPreset.entries.forEach { g ->
            LabPresetChip(g.name.replace('_', ' '), s.o27Glass == g, { controller.update { st -> st.copy(o27Glass = g) } }, accentColor = accent, testTag = "o27_glass_${g.name.lowercase()}")
          }
        }
        LabParameterSlider("Focal f", s.o27FocalCm, 10.0..30.0, "cm", accent, { controller.update { st -> st.copy(o27FocalCm = it) } }, testTag = "o27_f")
        LabParameterSlider("Aperture D", s.o27ApertureMm, 12.0..70.0, "mm", accent, { controller.update { st -> st.copy(o27ApertureMm = it) } }, testTag = "o27_d")
        LabParameterSlider("Field h", s.o27FieldMm, 0.0..24.0, "mm", accent, { controller.update { st -> st.copy(o27FieldMm = it) } }, testTag = "o27_h")
      }
      OpticsMode.REFRACTING_TELESCOPES -> {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          RefractorType.entries.forEach { t ->
            LabPresetChip(t.label, s.o32Type == t, { controller.update { st -> st.copy(o32Type = t) } }, accentColor = accent, testTag = "o32_type_${t.name.lowercase()}")
          }
        }
        LabParameterSlider("Objective f_o", s.o32FoMm, 400.0..1800.0, "mm", accent, { controller.update { st -> st.copy(o32FoMm = it) } }, testTag = "o32_fo")
        LabParameterSlider("Eyepiece f_e", s.o32FeMm, 10.0..55.0, "mm", accent, { controller.update { st -> st.copy(o32FeMm = it) } }, testTag = "o32_fe")
        LabParameterSlider("Aperture D", s.o32ApertureMm, 40.0..250.0, "mm", accent, { controller.update { st -> st.copy(o32ApertureMm = it) } }, testTag = "o32_d")
      }
      OpticsMode.INTERFERENCE_OF_LIGHT -> {
        LabParameterSlider("Phase δ", s.o41PhaseDeg, -180.0..180.0, "°", accent, { controller.update { st -> st.copy(o41PhaseDeg = it) } }, testTag = "o41_delta")
        LabParameterSlider("I₂ / I₁", s.o41I2, 0.1..3.0, "", accent, { controller.update { st -> st.copy(o41I2 = it) } }, testTag = "o41_i2")
      }
      OpticsMode.DIFFRACTION_OF_LIGHT -> {
        LabParameterSlider("Aperture a", s.o48ApertureMm, DiffractionApertureEngine.MIN_APERTURE_MM..DiffractionApertureEngine.MAX_APERTURE_MM, "mm", accent, { controller.update { st -> st.copy(o48ApertureMm = it) } }, testTag = "o48_a")
        LabParameterSlider("Screen L", s.o48DistanceM, DiffractionApertureEngine.MIN_DISTANCE_M..DiffractionApertureEngine.MAX_DISTANCE_M, "m", accent, { controller.update { st -> st.copy(o48DistanceM = it) } }, testTag = "o48_l")
        LabParameterSlider("Wavelength λ", s.o48WavelengthNm, DiffractionApertureEngine.MIN_WAVELENGTH_NM..DiffractionApertureEngine.MAX_WAVELENGTH_NM, "nm", accent, { controller.update { st -> st.copy(o48WavelengthNm = it) } }, testTag = "o48_lambda")
      }
      OpticsMode.SINGLE_SLIT_DIFFRACTION -> {
        LabParameterSlider("Slit width a", s.o51SlitMm, 0.04..0.5, "mm", accent, { controller.update { st -> st.copy(o51SlitMm = it) } }, testTag = "o51_a")
        LabParameterSlider("Wavelength λ", s.o51WavelengthNm, 380.0..740.0, "nm", accent, { controller.update { st -> st.copy(o51WavelengthNm = it) } }, testTag = "o51_lambda")
        LabParameterSlider("Screen L", s.o51DistanceM, 0.4..4.0, "m", accent, { controller.update { st -> st.copy(o51DistanceM = it) } }, testTag = "o51_l")
      }
      OpticsMode.DOUBLE_SLIT_DIFFRACTION -> {
        LabParameterSlider("Slit width a", s.o52SlitMm, 0.04..0.2, "mm", accent, { controller.update { st -> st.copy(o52SlitMm = it) } }, testTag = "o52_a")
        LabParameterSlider("Separation d", s.o52SepMm, 0.12..0.9, "mm", accent, { controller.update { st -> st.copy(o52SepMm = it) } }, testTag = "o52_d")
      }
      OpticsMode.POLARIZATION_OF_LIGHT -> {
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          PolarizationKind.entries.forEach { k ->
            LabPresetChip(k.label, s.o56Kind == k, { controller.update { st -> st.copy(o56Kind = k) } }, accentColor = accent, testTag = "o56_kind_${k.name.lowercase()}")
          }
        }
        LabParameterSlider("Analyzer θ_pol", s.o56AngleDeg, 0.0..180.0, "°", accent, { controller.update { st -> st.copy(o56AngleDeg = it) } }, testTag = "o56_angle")
      }
      OpticsMode.MALUS_LAW -> {
        LabParameterSlider("Analyzer θ", s.o57AnalyzerDeg, 0.0..180.0, "°", accent, { controller.update { st -> st.copy(o57AnalyzerDeg = it) } }, testTag = "o57_theta")
        LabPresetChip(if (s.o57UseMiddle) "Middle sheet: ON" else "Middle sheet: OFF", s.o57UseMiddle, { controller.update { st -> st.copy(o57UseMiddle = !st.o57UseMiddle) } }, accentColor = accent, testTag = "o57_middle_toggle")
        if (s.o57UseMiddle) {
          LabParameterSlider("Middle sheet φ", s.o57MiddleDeg, 0.0..180.0, "°", accent, { controller.update { st -> st.copy(o57MiddleDeg = it) } }, testTag = "o57_phi")
        }
      }
      OpticsMode.BREWSTERS_LAW -> {
        LabParameterSlider("Index n₂", s.o58N2, 1.1..2.4, "", accent, { controller.update { st -> st.copy(o58N2 = it) } }, testTag = "o58_n2")
        LabParameterSlider("Incidence θ₁", s.o58AngleDeg, 0.0..85.0, "°", accent, { controller.update { st -> st.copy(o58AngleDeg = it) } }, testTag = "o58_theta")
      }
      OpticsMode.CIRCULAR_ELLIPTICAL_POL -> {
        LabParameterSlider("E_y amplitude", s.o62Ey, 0.0..1.4, "", accent, { controller.update { st -> st.copy(o62Ey = it) } }, testTag = "o62_ey")
        LabParameterSlider("Phase δ", s.o62DeltaDeg, -180.0..180.0, "°", accent, { controller.update { st -> st.copy(o62DeltaDeg = it) } }, testTag = "o62_delta")
      }
      OpticsMode.EM_NATURE_OF_LIGHT -> {
        LabParameterSlider("Field E₀", s.o63EField, 10.0..1000.0, "V/m", accent, { controller.update { st -> st.copy(o63EField = it) } }, testTag = "o63_e0")
        LabParameterSlider("Medium n", s.o63Index, 1.0..2.4, "", accent, { controller.update { st -> st.copy(o63Index = it) } }, testTag = "o63_n")
      }
      OpticsMode.DISPERSION_RELATIONS -> {
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          DispersiveGlass.entries.forEach { g ->
            LabPresetChip(g.label, s.o64Glass == g, { controller.update { st -> st.copy(o64Glass = g) } }, accentColor = accent, testTag = "o64_glass_${g.name.lowercase()}")
          }
        }
        LabParameterSlider("Wavelength λ", s.o64WavelengthNm, 400.0..1500.0, "nm", accent, { controller.update { st -> st.copy(o64WavelengthNm = it) } }, testTag = "o64_lambda")
      }
      OpticsMode.GROUP_PHASE_VELOCITY -> {
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          DispersiveGlass.entries.forEach { g ->
            LabPresetChip(g.label, s.o65Glass == g, { controller.update { st -> st.copy(o65Glass = g) } }, accentColor = accent, testTag = "o65_glass_${g.name.lowercase()}")
          }
        }
        LabParameterSlider("Wavelength λ", s.o65WavelengthNm, 400.0..1500.0, "nm", accent, { controller.update { st -> st.copy(o65WavelengthNm = it) } }, testTag = "o65_lambda")
      }
      OpticsMode.OPTICAL_COHERENCE -> {
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          LightSourcePreset.entries.forEach { p ->
            LabPresetChip(p.label, s.o66Preset == p, { controller.update { st -> st.copy(o66Preset = p) } }, accentColor = accent, testTag = "o66_src_${p.name.lowercase()}")
          }
        }
        LabParameterSlider("Source Ø S", s.o66SourceMm, 0.2..3.0, "mm", accent, { controller.update { st -> st.copy(o66SourceMm = it) } }, testTag = "o66_s")
        LabParameterSlider("Distance R", s.o66DistanceM, 0.2..4.0, "m", accent, { controller.update { st -> st.copy(o66DistanceM = it) } }, testTag = "o66_r")
        LabParameterSlider("Slit sep d", s.o66SlitMm, 0.05..2.0, "mm", accent, { controller.update { st -> st.copy(o66SlitMm = it) } }, testTag = "o66_d")
      }
      OpticsMode.PHOTONIC_CRYSTALS -> {
        LabParameterSlider("High index n₂", s.o85NHigh, 1.6..3.4, "", accent, { controller.update { st -> st.copy(o85NHigh = it) } }, testTag = "o85_n2")
        LabParameterSlider("λ_Bragg", s.o85CenterNm, 450.0..900.0, "nm", accent, { controller.update { st -> st.copy(o85CenterNm = it) } }, testTag = "o85_lam")
        LabParameterSlider("Periods N", s.o85Periods.toDouble(), 2.0..14.0, "", accent, { controller.update { st -> st.copy(o85Periods = it.toInt()) } }, testTag = "o85_periods")
      }
      OpticsMode.METAMATERIALS_NRI -> {
        LabParameterSlider("ω / ω_p", s.o86FreqRatio, 0.25..1.35, "", accent, { controller.update { st -> st.copy(o86FreqRatio = it) } }, testTag = "o86_ratio")
        LabParameterSlider("Incidence θ₁", s.o86AngleDeg, 0.0..70.0, "°", accent, { controller.update { st -> st.copy(o86AngleDeg = it) } }, testTag = "o86_angle")
      }
      else -> Unit
    }
    OutlinedButton(
      onClick = { controller.reset() },
      modifier = Modifier
        .fillMaxWidth()
        .heightIn(min = 48.dp)
        .testTag("optics_closure_reset_button"),
    ) {
      Text("Reset parameters")
    }
  }
}
