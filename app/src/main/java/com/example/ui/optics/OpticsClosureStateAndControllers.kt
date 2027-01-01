package com.example.ui.optics

import androidx.compose.runtime.Immutable
import com.example.physics.optics.BrewsterParams
import com.example.physics.optics.BrewsterResult
import com.example.physics.optics.BrewstersLawEngine
import com.example.physics.optics.DiffractionApertureEngine
import com.example.physics.optics.DiffractionApertureParams
import com.example.physics.optics.DiffractionApertureResult
import com.example.physics.optics.DispersionRelResult
import com.example.physics.optics.DispersionRelationsEngine
import com.example.physics.optics.DispersiveGlass
import com.example.physics.optics.DoubleSlitDiffParams
import com.example.physics.optics.DoubleSlitDiffResult
import com.example.physics.optics.DoubleSlitDiffractionEngine
import com.example.physics.optics.EllipticalPolParams
import com.example.physics.optics.EllipticalPolResult
import com.example.physics.optics.EllipticalPolarizationEngine
import com.example.physics.optics.EmLightParams
import com.example.physics.optics.EmLightResult
import com.example.physics.optics.EmNatureOfLightEngine
import com.example.physics.optics.FermatRefractionParams
import com.example.physics.optics.FermatRefractionResult
import com.example.physics.optics.InterferenceParams
import com.example.physics.optics.InterferenceResult
import com.example.physics.optics.InterferenceSuperpositionEngine
import com.example.physics.optics.LensAberrationsEngine
import com.example.physics.optics.LensAberrationsParams
import com.example.physics.optics.LensAberrationsResult
import com.example.physics.optics.LightSourcePreset
import com.example.physics.optics.MagnificationEngine
import com.example.physics.optics.MagnificationParams
import com.example.physics.optics.MagnificationResult
import com.example.physics.optics.MalusLawEngine
import com.example.physics.optics.MalusParams
import com.example.physics.optics.MalusResult
import com.example.physics.optics.MetamaterialsLabEngine
import com.example.physics.optics.MetamaterialsLabParams
import com.example.physics.optics.MetamaterialsLabResult
import com.example.physics.optics.NatureOfLightEngine
import com.example.physics.optics.NatureOfLightParams
import com.example.physics.optics.NatureOfLightResult
import com.example.physics.optics.OpticalCoherenceEngine
import com.example.physics.optics.OpticalCoherenceParams
import com.example.physics.optics.OpticalCoherenceResult
import com.example.physics.optics.OpticalIndexMedium
import com.example.physics.optics.OpticalScatteringEngine
import com.example.physics.optics.OpticalScatteringParams
import com.example.physics.optics.OpticalScatteringResult
import com.example.physics.optics.PhotonicCrystalEngine
import com.example.physics.optics.PhotonicCrystalParams
import com.example.physics.optics.PhotonicCrystalResult
import com.example.physics.optics.PolarizationKind
import com.example.physics.optics.PolarizationOverviewResult
import com.example.physics.optics.PolarizationStateEngine
import com.example.physics.optics.PrismGlassPreset
import com.example.physics.optics.RectilinearMode
import com.example.physics.optics.RectilinearParams
import com.example.physics.optics.RectilinearPropagationEngine
import com.example.physics.optics.RectilinearResult
import com.example.physics.optics.ReflectionTypesEngine
import com.example.physics.optics.ReflectionTypesParams
import com.example.physics.optics.ReflectionTypesResult
import com.example.physics.optics.RefractingTelescopeEngine
import com.example.physics.optics.RefractingTelescopeParams
import com.example.physics.optics.RefractingTelescopeResult
import com.example.physics.optics.RefractionBoundaryEngine
import com.example.physics.optics.RefractiveIndexEngine
import com.example.physics.optics.RefractiveIndexParams
import com.example.physics.optics.RefractiveIndexResult
import com.example.physics.optics.RefractorType
import com.example.physics.optics.SingleSlitDiffractionEngine
import com.example.physics.optics.SingleSlitParams
import com.example.physics.optics.SingleSlitResult
import com.example.physics.optics.SpecificMirrorFacade
import com.example.physics.optics.SpecificMirrorResult
import com.example.physics.optics.SpeedOfLightEngine
import com.example.physics.optics.SpeedOfLightParams
import com.example.physics.optics.SpeedOfLightResult
import com.example.physics.optics.SphericalMirrorGeoParams
import com.example.physics.optics.SphericalMirrorGeoResult
import com.example.physics.optics.SphericalMirrorGeometryEngine
import com.example.physics.optics.SphericalMirrorType
import com.example.ui.designsystem.LabStatusKind
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.PI

/** Isolated interactive parameter state for the 27 Branch O closure concepts. */
@Immutable
data class OpticsClosureState(
  // O1
  val o1WavelengthNm: Double = 550.0,
  val o1Intensity: Double = 100.0,
  // O2
  val o2Mode: RectilinearMode = RectilinearMode.SHADOW,
  val o2SourceCm: Double = 6.0,
  val o2MaskCm: Double = 4.0,
  val o2SourceToMaskCm: Double = 40.0,
  val o2ScreenCm: Double = 60.0,
  // O3
  val o3Teeth: Int = 720,
  val o3RevPerS: Double = 12.6,
  val o3MediumIndex: Double = 1.0,
  // O4
  val o4IncidenceDeg: Double = 35.0,
  val o4RoughnessDeg: Double = 2.0,
  // O7
  val o7Type: SphericalMirrorType = SphericalMirrorType.CONCAVE,
  val o7RadiusCm: Double = 60.0,
  val o7ApertureCm: Double = 14.0,
  // O8
  val o8FocalM: Double = 0.50,
  val o8ObjectDistM: Double = 1.30,
  // O9
  val o9FocalM: Double = 0.50,
  val o9ObjectDistM: Double = 1.20,
  val o9ApertureM: Double = SpecificMirrorFacade.DEFAULT_CONVEX_APERTURE_M,
  // O11
  val o11FocalCm: Double = 25.0,
  val o11ObjectCm: Double = 45.0,
  // O12
  val o12N1: Double = 1.00,
  val o12N2: Double = 1.52,
  val o12AngleDeg: Double = 42.0,
  // O13
  val o13Medium: OpticalIndexMedium = OpticalIndexMedium.CROWN_GLASS,
  val o13WavelengthNm: Double = 589.0,
  // O20
  val o20RadiusNm: Double = 35.0,
  val o20WavelengthNm: Double = 520.0,
  val o20Index: Double = 1.50,
  // O27
  val o27Glass: PrismGlassPreset = PrismGlassPreset.CROWN_BK7,
  val o27FocalCm: Double = 10.0,
  val o27ApertureMm: Double = 36.0,
  val o27FieldMm: Double = 12.0,
  // O32
  val o32Type: RefractorType = RefractorType.KEPLERIAN,
  val o32FoMm: Double = 800.0,
  val o32FeMm: Double = 25.0,
  val o32ApertureMm: Double = 90.0,
  // O41
  val o41I1: Double = 1.0,
  val o41I2: Double = 1.0,
  val o41PhaseDeg: Double = 60.0,
  // O48
  val o48ApertureMm: Double = 0.45,
  val o48WavelengthNm: Double = 550.0,
  val o48DistanceM: Double = 0.40,
  // O51
  val o51SlitMm: Double = 0.12,
  val o51WavelengthNm: Double = 550.0,
  val o51DistanceM: Double = 1.5,
  // O52
  val o52SlitMm: Double = 0.08,
  val o52SepMm: Double = 0.32,
  // O56
  val o56Kind: PolarizationKind = PolarizationKind.LINEAR,
  val o56AngleDeg: Double = 30.0,
  // O57
  val o57AnalyzerDeg: Double = 35.0,
  val o57UseMiddle: Boolean = false,
  val o57MiddleDeg: Double = 45.0,
  // O58
  val o58N2: Double = 1.52,
  val o58AngleDeg: Double = 56.7,
  // O62
  val o62Ex: Double = 1.0,
  val o62Ey: Double = 0.7,
  val o62DeltaDeg: Double = 90.0,
  // O63
  val o63EField: Double = 120.0,
  val o63Index: Double = 1.0,
  // O64 & O65
  val o64Glass: DispersiveGlass = DispersiveGlass.BK7,
  val o64WavelengthNm: Double = 589.0,
  val o65Glass: DispersiveGlass = DispersiveGlass.SF11,
  val o65WavelengthNm: Double = 589.0,
  // O66
  val o66Preset: LightSourcePreset = LightSourcePreset.FILTERED_LED,
  val o66SourceMm: Double = 0.8,
  val o66DistanceM: Double = 1.0,
  val o66SlitMm: Double = 0.4,
  // O85
  val o85NHigh: Double = 2.15,
  val o85CenterNm: Double = 600.0,
  val o85Periods: Int = 8,
  // O86
  val o86FreqRatio: Double = 0.55,
  val o86AngleDeg: Double = 35.0,
)

class OpticsClosureController {
  private val _state = MutableStateFlow(OpticsClosureState())
  val state: StateFlow<OpticsClosureState> = _state.asStateFlow()

  fun update(transform: (OpticsClosureState) -> OpticsClosureState) {
    _state.value = transform(_state.value)
  }

  fun reset() {
    _state.value = OpticsClosureState()
  }
}

internal fun OpticsClosureState.isClosureMode(mode: OpticsMode): Boolean =
  mode in OpticsMode.CLOSURE_MODES

internal fun OpticsClosureState.evalO1(): NatureOfLightResult =
  NatureOfLightEngine.solve(NatureOfLightParams(o1WavelengthNm, o1Intensity))

internal fun OpticsClosureState.evalO2(): RectilinearResult =
  RectilinearPropagationEngine.solve(RectilinearParams(o2Mode, o2SourceCm, o2MaskCm, o2SourceToMaskCm, o2ScreenCm))

internal fun OpticsClosureState.evalO3(): SpeedOfLightResult =
  SpeedOfLightEngine.solve(SpeedOfLightParams(o3Teeth, o3RevPerS, 8.63, o3MediumIndex))

internal fun OpticsClosureState.evalO4(): ReflectionTypesResult =
  ReflectionTypesEngine.solve(ReflectionTypesParams(o4IncidenceDeg, o4RoughnessDeg))

internal fun OpticsClosureState.evalO7(): SphericalMirrorGeoResult =
  SphericalMirrorGeometryEngine.solve(SphericalMirrorGeoParams(o7Type, o7RadiusCm, o7ApertureCm))

internal fun OpticsClosureState.evalO8(): SpecificMirrorResult =
  SpecificMirrorFacade.solveConcave(o8FocalM, o8ObjectDistM)

internal fun OpticsClosureState.evalO9(): SpecificMirrorResult =
  SpecificMirrorFacade.solveConvex(o9FocalM, o9ObjectDistM, apertureDiameterM = o9ApertureM)

internal fun OpticsClosureState.evalO11(): MagnificationResult =
  MagnificationEngine.solve(MagnificationParams(o11FocalCm, o11ObjectCm))

internal fun OpticsClosureState.evalO12(): FermatRefractionResult =
  RefractionBoundaryEngine.solve(FermatRefractionParams(o12N1, o12N2, o12AngleDeg))

internal fun OpticsClosureState.evalO13(): RefractiveIndexResult =
  RefractiveIndexEngine.solve(RefractiveIndexParams(o13Medium, OpticalIndexMedium.WATER, o13WavelengthNm))

internal fun OpticsClosureState.evalO20(): OpticalScatteringResult =
  OpticalScatteringEngine.solve(OpticalScatteringParams(o20RadiusNm, o20WavelengthNm, o20Index))

internal fun OpticsClosureState.evalO27(): LensAberrationsResult =
  LensAberrationsEngine.solve(LensAberrationsParams(o27FocalCm, o27ApertureMm, o27FieldMm, o27Glass))

internal fun OpticsClosureState.evalO32(): RefractingTelescopeResult =
  RefractingTelescopeEngine.solve(RefractingTelescopeParams(o32Type, o32FoMm, o32FeMm, o32ApertureMm))

internal fun OpticsClosureState.evalO41(): InterferenceResult =
  InterferenceSuperpositionEngine.solve(InterferenceParams(o41I1, o41I2, o41PhaseDeg))

internal fun OpticsClosureState.evalO48(): DiffractionApertureResult =
  DiffractionApertureEngine.solve(DiffractionApertureParams(o48ApertureMm, o48WavelengthNm, o48DistanceM))

internal fun OpticsClosureState.evalO51(): SingleSlitResult =
  SingleSlitDiffractionEngine.solve(SingleSlitParams(o51SlitMm, o51WavelengthNm, o51DistanceM))

internal fun OpticsClosureState.evalO52(): DoubleSlitDiffResult =
  DoubleSlitDiffractionEngine.solve(DoubleSlitDiffParams(o52SlitMm, o52SepMm))

internal fun OpticsClosureState.evalO56(): PolarizationOverviewResult =
  PolarizationStateEngine.solve(o56Kind, o56AngleDeg)

internal fun OpticsClosureState.evalO57(): MalusResult =
  MalusLawEngine.solve(MalusParams(o57AnalyzerDeg, o57UseMiddle, o57MiddleDeg))

internal fun OpticsClosureState.evalO58(): BrewsterResult =
  BrewstersLawEngine.solve(BrewsterParams(1.0, o58N2, o58AngleDeg))

internal fun OpticsClosureState.evalO62(): EllipticalPolResult =
  EllipticalPolarizationEngine.solve(EllipticalPolParams(o62Ex, o62Ey, o62DeltaDeg))

internal fun OpticsClosureState.evalO63(): EmLightResult =
  EmNatureOfLightEngine.solve(EmLightParams(o63EField, o63Index))

internal fun OpticsClosureState.evalO64(): DispersionRelResult =
  DispersionRelationsEngine.solve(o64Glass, o64WavelengthNm)

internal fun OpticsClosureState.evalO65(): DispersionRelResult =
  DispersionRelationsEngine.solve(o65Glass, o65WavelengthNm)

internal fun OpticsClosureState.evalO66(): OpticalCoherenceResult =
  OpticalCoherenceEngine.solve(OpticalCoherenceParams(o66Preset, o66SourceMm, o66DistanceM, o66SlitMm))

internal fun OpticsClosureState.evalO85(): PhotonicCrystalResult =
  PhotonicCrystalEngine.solve(PhotonicCrystalParams(1.46, o85NHigh, o85CenterNm, o85Periods))

internal fun OpticsClosureState.evalO86(): MetamaterialsLabResult? =
  MetamaterialsLabEngine.solve(MetamaterialsLabParams(o86FreqRatio, o86AngleDeg))

internal fun buildClosureSnapshot(mode: OpticsMode, s: OpticsClosureState): OpticsInspectorSnapshot {
  val (status, kind, items) = when (mode) {
    OpticsMode.NATURE_OF_LIGHT -> {
      val r = s.evalO1()
      Triple(r.bandLabel, LabStatusKind.READY, listOf(
        OpticsMetricItem("Frequency ν", fmtOpt(r.frequencyThz, 1), "THz"),
        OpticsMetricItem("Photon E", fmtOpt(r.photonEnergyEv, 2), "eV"),
        OpticsMetricItem("Momentum p", fmtOpt(r.photonMomentumKgMps * 1e27, 2), "×10⁻²⁷ kg·m/s"),
        OpticsMetricItem("Photon flux", fmtOpt(r.photonFluxPerM2S * 1e-20, 2), "×10²⁰ /m²·s"),
        OpticsMetricItem("Cycles / 1500 nm", fmtOpt(r.visibleCycles, 2), ""),
      ))
    }
    OpticsMode.RECTILINEAR_PROPAGATION -> {
      val r = s.evalO2()
      val modeItems = if (r.mode == RectilinearMode.SHADOW) {
        listOf(
          OpticsMetricItem("Umbra U", fmtOpt(r.umbraDiameterCm, 2), "cm"),
          OpticsMetricItem("Penumbra P", fmtOpt(r.penumbraDiameterCm, 2), "cm"),
          OpticsMetricItem("Umbra present?", if (r.hasUmbraOnScreen) "Yes" else "No (antumbra)", ""),
        )
      } else {
        listOf(
          OpticsMetricItem("Pinhole m", fmtOpt(r.magnification, 2), "×"),
          OpticsMetricItem("Geometric blur", fmtOpt(r.geometricBlurCm, 2), "cm"),
          OpticsMetricItem("Image size", fmtOpt(s.o2SourceCm * kotlin.math.abs(r.magnification), 2), "cm"),
        )
      }
      Triple(r.mode.label, LabStatusKind.READY, modeItems)
    }
    OpticsMode.SPEED_OF_LIGHT -> {
      val r = s.evalO3()
      Triple("FIZEAU", LabStatusKind.READY, listOf(
        OpticsMetricItem("v = c/n", fmtOpt(r.mediumSpeedMps * 1e-8, 3), "×10⁸ m/s"),
        OpticsMetricItem("c_meas", fmtOpt(r.fizeauMeasuredMps * 1e-8, 3), "×10⁸ m/s"),
        OpticsMetricItem("Error", fmtOpt(r.fractionalErrorPercent, 2), "%"),
        OpticsMetricItem("Exact f_rev", fmtOpt(r.fizeauExactRevPerS, 2), "rev/s"),
        OpticsMetricItem("Round-trip τ", fmtOpt(r.roundTripTimeUs, 2), "µs"),
      ))
    }
    OpticsMode.REFLECTION_OF_LIGHT -> {
      val r = s.evalO4()
      Triple(r.regimeLabel, LabStatusKind.READY, listOf(
        OpticsMetricItem("θᵣ = θᵢ", fmtOpt(r.baseReflection.reflectionAngleDeg, 1), "°"),
        OpticsMetricItem("Specular frac", fmtOpt(r.specularFraction * 100.0, 1), "%"),
        OpticsMetricItem("Slope σ", fmtOpt(r.surfaceRoughnessDeg, 1), "°"),
        OpticsMetricItem("Deviation δ", fmtOpt(r.baseReflection.deviationAngleDeg, 1), "°"),
        OpticsMetricItem("Lobe ∫dθ", fmtOpt(r.integratedLobeSum, 3), ""),
      ))
    }
    OpticsMode.SPHERICAL_MIRRORS -> {
      val r = s.evalO7()
      Triple(r.mirrorType.name, LabStatusKind.READY, listOf(
        OpticsMetricItem("Paraxial f", fmtOpt(r.paraxialFocalCm, 1), "cm"),
        OpticsMetricItem("Marginal f_m", fmtOpt(r.marginalFocusCm, 1), "cm"),
        OpticsMetricItem("Sagitta s", fmtOpt(r.sagittaCm, 2), "cm"),
        OpticsMetricItem("LSA", fmtOpt(r.longitudinalErrorCm, 2), "cm"),
        OpticsMetricItem("Eff. aperture y", fmtOpt(r.effectiveApertureCm, 1), "cm"),
      ))
    }
    OpticsMode.CONCAVE_MIRRORS -> {
      val r = s.evalO8()
      Triple(r.zoneLabel, LabStatusKind.READY, listOf(
        OpticsMetricItem("Image dᵢ", r.mirror.imageDistanceSignedM?.let { fmtOpt(it * 100.0, 1) } ?: "∞", "cm"),
        OpticsMetricItem("Mag m", r.mirror.magnification?.let { fmtOpt(it, 2) } ?: "∞", "×"),
        OpticsMetricItem("Focal f", fmtOpt(r.mirror.signedFocalLengthM * 100.0, 1), "cm"),
        OpticsMetricItem("Real?", if (r.mirror.isReal) "Yes" else "Virtual", ""),
      ))
    }
    OpticsMode.CONVEX_MIRRORS -> {
      val r = s.evalO9()
      Triple("VIRTUAL · DIM.", LabStatusKind.INFO, listOf(
        OpticsMetricItem("Image dᵢ", r.mirror.imageDistanceSignedM?.let { fmtOpt(it * 100.0, 1) } ?: "—", "cm"),
        OpticsMetricItem("Mag m", r.mirror.magnification?.let { fmtOpt(it, 2) } ?: "—", "×"),
        OpticsMetricItem("FOV gain", fmtOpt(r.fieldOfViewDeg, 1), "°"),
        OpticsMetricItem("Mirror Ø a", fmtOpt(r.mirrorApertureM, 2), "m"),
        OpticsMetricItem("Focal f", fmtOpt(r.mirror.signedFocalLengthM * 100.0, 1), "cm"),
      ))
    }
    OpticsMode.MAGNIFICATION -> {
      val r = s.evalO11()
      Triple(r.regimeLabel, LabStatusKind.READY, listOf(
        OpticsMetricItem("Lateral m_T", r.lateralMagnification?.let { fmtOpt(it, 2) } ?: "∞", "×"),
        OpticsMetricItem("Longit. m_L", r.longitudinalMagnification?.let { fmtOpt(it, 2) } ?: "∞", "×"),
        OpticsMetricItem("Ang. relaxed", fmtOpt(r.angularMagnificationRelaxed, 2), "×"),
        OpticsMetricItem("Ang. near pt", fmtOpt(r.angularMagnificationNearPoint, 2), "×"),
        OpticsMetricItem("Image dᵢ", r.imageDistanceCm?.let { fmtOpt(it, 1) } ?: "∞", "cm"),
      ))
    }
    OpticsMode.REFRACTION_OF_LIGHT -> {
      val r = s.evalO12()
      if (r.isTotalInternalReflection) {
        Triple("TOTAL INT. REFL.", LabStatusKind.WARNING, listOf(
          OpticsMetricItem("θ₂ (Snell)", "TIR", ""),
          OpticsMetricItem("Critical θ_c", r.criticalAngleDeg?.let { fmtOpt(it, 1) } ?: "—", "°"),
          OpticsMetricItem("Reflectance", "100.0", "%"),
          OpticsMetricItem("θ₁", fmtOpt(r.snell.incidenceAngleDeg, 1), "°"),
        ))
      } else {
        Triple(r.snell.regime.name, LabStatusKind.READY, listOf(
          OpticsMetricItem("θ₂ (Snell)", r.snell.refractedAngleDeg?.let { fmtOpt(it, 1) } ?: "—", "°"),
          OpticsMetricItem("Min OPL", r.minimumOplUnits?.let { fmtOpt(it, 3) } ?: "—", "units"),
          OpticsMetricItem("Opt x/L", r.optimalInterceptNorm?.let { fmtOpt(it, 3) } ?: "—", ""),
          OpticsMetricItem("Reflectance", fmtOpt(r.snell.fresnelReflectance * 100.0, 1), "%"),
          OpticsMetricItem("Critical θ_c", r.criticalAngleDeg?.let { fmtOpt(it, 1) } ?: "None", "°"),
        ))
      }
    }
    OpticsMode.REFRACTIVE_INDEX -> {
      val r = s.evalO13()
      Triple(s.o13Medium.label, LabStatusKind.READY, listOf(
        OpticsMetricItem("Absolute n", fmtOpt(r.absoluteIndex, 4), ""),
        OpticsMetricItem("Rel n/n_w", fmtOpt(r.relativeIndex, 3), ""),
        OpticsMetricItem("λ in medium", fmtOpt(r.wavelengthInMediumNm, 1), "nm"),
        OpticsMetricItem("v = c/n", fmtOpt(r.phaseSpeedMps * 1e-8, 3), "×10⁸ m/s"),
      ))
    }
    OpticsMode.SCATTERING_OF_LIGHT -> {
      val r = s.evalO20()
      Triple(r.regimeLabel, LabStatusKind.READY, listOf(
        OpticsMetricItem("Size x", fmtOpt(r.sizeParameterX, 3), ""),
        OpticsMetricItem("Q_sca (Mie)", fmtOpt(r.qScaExactMie, 4), ""),
        OpticsMetricItem("Q_Rayleigh", fmtOpt(r.qRayleigh, 4), ""),
        OpticsMetricItem("Asym g", fmtOpt(r.asymmetryG, 3), ""),
      ))
    }
    OpticsMode.LENS_ABERRATIONS -> {
      val r = s.evalO27()
      Triple(r.glass.name, LabStatusKind.READY, listOf(
        OpticsMetricItem("Chrom Δf", fmtOpt(r.chromatic.longitudinalSpreadMm, 2), "mm"),
        OpticsMetricItem("Sph. LSA", fmtOpt(r.spherical.longitudinalSaMm, 2), "mm"),
        OpticsMetricItem("Petzval sag", fmtOpt(r.petzvalSagMm, 2), "mm"),
        OpticsMetricItem("RMS spot", fmtOpt(r.combinedSpotUm, 1), "µm"),
        OpticsMetricItem("Index n_d", fmtOpt(r.indexNd, 3), ""),
      ))
    }
    OpticsMode.REFRACTING_TELESCOPES -> {
      val r = s.evalO32()
      Triple(if (r.isErect) "ERECT" else "INVERTED", LabStatusKind.READY, listOf(
        OpticsMetricItem("Ang. mag M", fmtOpt(r.angularMagnification, 1), "×"),
        OpticsMetricItem("Tube L", fmtOpt(r.tubeLengthMm, 0), "mm"),
        OpticsMetricItem("Exit pupil", fmtOpt(r.exitPupilMm, 2), "mm"),
        OpticsMetricItem("Rayleigh θ", fmtOpt(r.baseKeplerian.rayleighLimitArcsec, 2), "″"),
        OpticsMetricItem("Aperture D", fmtOpt(r.objectiveDiameterMm, 0), "mm"),
      ))
    }
    OpticsMode.INTERFERENCE_OF_LIGHT -> {
      val r = s.evalO41()
      Triple(r.conditionLabel, LabStatusKind.READY, listOf(
        OpticsMetricItem("I(δ)", fmtOpt(r.iResultant, 2), ""),
        OpticsMetricItem("Visibility V", fmtOpt(r.visibility, 3), ""),
        OpticsMetricItem("I_max", fmtOpt(r.iMax, 2), ""),
        OpticsMetricItem("I_min", fmtOpt(r.iMin, 2), ""),
      ))
    }
    OpticsMode.DIFFRACTION_OF_LIGHT -> {
      val r = s.evalO48()
      Triple(r.regimeLabel, LabStatusKind.READY, listOf(
        OpticsMetricItem("Fresnel N_F", fmtOpt(r.fresnel.fresnelNumber, 3), ""),
        OpticsMetricItem("Spread λ/a", fmtOpt(r.spreadAngleDeg, 2), "°"),
        OpticsMetricItem("Fraun. L_min", fmtOpt(r.fraunhofer.fraunhoferMinDistanceM, 2), "m"),
        OpticsMetricItem("Active model", if (r.isNearFieldActive) "Fresnel" else "Fraunhofer", ""),
      ))
    }
    OpticsMode.SINGLE_SLIT_DIFFRACTION -> {
      val r = s.evalO51()
      Triple("FRAUNHOFER", LabStatusKind.READY, listOf(
        OpticsMetricItem("1st min θ₁", fmtOpt(r.firstMinAngleDeg, 2), "°"),
        OpticsMetricItem("Central w", fmtOpt(r.centralWidthMm, 1), "mm"),
        OpticsMetricItem("2nd max/I₀", fmtOpt(r.firstSecondaryRatio * 100.0, 2), "%"),
      ))
    }
    OpticsMode.DOUBLE_SLIT_DIFFRACTION -> {
      val r = s.evalO52()
      Triple("ENVELOPE × YDSE", LabStatusKind.READY, listOf(
        OpticsMetricItem("Ratio d/a", fmtOpt(r.dOverARatio, 2), ""),
        OpticsMetricItem("Missing ord", r.missingOrderLabel, ""),
        OpticsMetricItem("Slit a", fmtOpt(s.o52SlitMm, 2), "mm"),
      ))
    }
    OpticsMode.POLARIZATION_OF_LIGHT -> {
      val r = s.evalO56()
      Triple(r.kind.label, LabStatusKind.READY, listOf(
        OpticsMetricItem("DoP", fmtOpt(r.degreeOfPolarization, 2), ""),
        OpticsMetricItem("T_pol (θ)", fmtOpt(r.polarizerTransmission * 100.0, 1), "%"),
        OpticsMetricItem("S₁ / S₃", "${fmtOpt(r.s1, 2)} / ${fmtOpt(r.s3, 2)}", ""),
      ))
    }
    OpticsMode.MALUS_LAW -> {
      val r = s.evalO57()
      Triple(if (s.o57UseMiddle) "3-SHEET" else "2-SHEET", LabStatusKind.READY, listOf(
        OpticsMetricItem("I / I₀", fmtOpt(r.transmittedFraction * 100.0, 1), "%"),
        OpticsMetricItem("E / E₀", fmtOpt(r.transmittedAmplitudeRatio, 3), ""),
        OpticsMetricItem("|θ−90°|", fmtOpt(r.extinctionOffsetDeg, 1), "°"),
      ))
    }
    OpticsMode.BREWSTERS_LAW -> {
      val r = s.evalO58()
      Triple("DoLP ${fmtOpt(r.dolpReflected * 100.0, 0)}%", LabStatusKind.READY, listOf(
        OpticsMetricItem("Brewster θ_B", fmtOpt(r.brewsterAngleDeg, 2), "°"),
        OpticsMetricItem("R_s", fmtOpt(r.rS * 100.0, 2), "%"),
        OpticsMetricItem("R_p", fmtOpt(r.rP * 100.0, 3), "%"),
        OpticsMetricItem("θ_B + θ_t", fmtOpt(r.brewsterAngleDeg + r.refractedAtBrewsterDeg, 1), "°"),
      ))
    }
    OpticsMode.CIRCULAR_ELLIPTICAL_POL -> {
      val r = s.evalO62()
      Triple(r.stateLabel, LabStatusKind.READY, listOf(
        OpticsMetricItem("S₁ / S₂ / S₃", "${fmtOpt(r.s1Norm, 2)}/${fmtOpt(r.s2Norm, 2)}/${fmtOpt(r.s3Norm, 2)}", ""),
        OpticsMetricItem("Tilt ψ", fmtOpt(r.tiltDeg, 1), "°"),
        OpticsMetricItem("Ellip. χ", fmtOpt(r.ellipticityDeg, 1), "°"),
      ))
    }
    OpticsMode.EM_NATURE_OF_LIGHT -> {
      val r = s.evalO63()
      Triple("MAXWELL WAVE", LabStatusKind.READY, listOf(
        OpticsMetricItem("Impedance η", fmtOpt(r.waveImpedanceOhm, 1), "Ω"),
        OpticsMetricItem("B₀", fmtOpt(r.bFieldNT, 1), "nT"),
        OpticsMetricItem("⟨S⟩", fmtOpt(r.poyntingIrWPerM2, 2), "W/m²"),
        OpticsMetricItem("P_rad (refl)", fmtOpt(r.radiationPressurePaRefl * 1e9, 2), "nPa"),
        OpticsMetricItem("Speed v", fmtOpt(r.mediumSpeedMps * 1e-8, 3), "×10⁸ m/s"),
      ))
    }
    OpticsMode.DISPERSION_RELATIONS -> {
      val r = s.evalO64()
      Triple(s.o64Glass.label, LabStatusKind.READY, listOf(
        OpticsMetricItem("n(λ)", fmtOpt(r.indexN, 4), ""),
        OpticsMetricItem("dn/dλ", fmtOpt(r.dnDLambdaPerUm, 3), "µm⁻¹"),
        OpticsMetricItem("GVD β₂", fmtOpt(r.gvdFs2PerMm, 1), "fs²/mm"),
      ))
    }
    OpticsMode.GROUP_PHASE_VELOCITY -> {
      val r = s.evalO65()
      Triple(s.o65Glass.label, LabStatusKind.READY, listOf(
        OpticsMetricItem("v_p / c", fmtOpt(r.phaseVelocityRatioC, 4), ""),
        OpticsMetricItem("v_g / c", fmtOpt(r.groupVelocityRatioC, 4), ""),
        OpticsMetricItem("Group n_g", fmtOpt(r.groupIndexNg, 4), ""),
      ))
    }
    OpticsMode.OPTICAL_COHERENCE -> {
      val r = s.evalO66()
      Triple(s.o66Preset.label, LabStatusKind.READY, listOf(
        OpticsMetricItem("L_c (temp)", fmtOpt(r.temporal.coherenceLengthUm, 1), "µm"),
        OpticsMetricItem("w_coh (spat)", fmtOpt(r.spatialCoherenceWidthMm, 2), "mm"),
        OpticsMetricItem("|γ₁₂(d)|", fmtOpt(r.spatialGamma12, 3), ""),
      ))
    }
    OpticsMode.PHOTONIC_CRYSTALS -> {
      val r = s.evalO85()
      Triple("1D BRAGG TMM", LabStatusKind.READY, listOf(
        OpticsMetricItem("λ_Bragg", fmtOpt(r.braggWavelengthNm, 0), "nm"),
        OpticsMetricItem("Gap Δω/ω₀", fmtOpt(r.fractionalGapWidth * 100.0, 1), "%"),
        OpticsMetricItem("Peak R", fmtOpt(r.peakReflectance * 100.0, 1), "%"),
        OpticsMetricItem("Stop-band", "${fmtOpt(r.gapBandRangeNm.first, 0)}–${fmtOpt(r.gapBandRangeNm.second, 0)}", "nm"),
      ))
    }
    OpticsMode.METAMATERIALS_NRI -> {
      val r = s.evalO86()
      if (r == null) {
        Triple("INVALID", LabStatusKind.WARNING, emptyList())
      } else {
        Triple(r.response.quadrant.name, LabStatusKind.READY, listOf(
          OpticsMetricItem("n' (real)", fmtOpt(r.response.refractiveIndex.re, 3), ""),
          OpticsMetricItem("ε' / μ'", "${fmtOpt(r.response.epsR.re, 2)} / ${fmtOpt(r.response.muR.re, 2)}", ""),
          OpticsMetricItem("Refracted θ₂", r.snell.refractedRayAngleRad?.let { fmtOpt(it * 180.0 / PI, 1) } ?: "TIR", "°"),
          OpticsMetricItem("k·S < 0?", if (r.response.wavevectorPoyntingAlignment < 0) "Yes (DNG)" else "No", ""),
          OpticsMetricItem("a / λ₀", "${fmtOpt(r.homogenization.sizeToWavelengthRatio, 3)} (${if (r.homogenization.isHomogenizationValid) "valid" else "EMT?"})", ""),
        ))
      }
    }
    else -> Triple("READY", LabStatusKind.READY, emptyList())
  }
  return OpticsInspectorSnapshot(
    mode = mode,
    statusLabel = status,
    statusKind = kind,
    readouts = items,
    formula = mode.formula,
    assumptions = mode.assumptions,
  )
}
