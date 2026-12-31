package com.example.ui.gravitation

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import com.example.physics.gravitation.*
import com.example.physics.math.Vec3
import com.example.physics.mechanics.LabMetricValue
import com.example.physics.mechanics.MechanicsResult
import com.example.physics.mechanics.SolutionOrigin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.Locale

@Immutable
data class UniversalLawParams(
  val m1LogKg: Double = 6.0,
  val m2LogKg: Double = 4.0,
  val distanceM: Double = 10.0,
) {
  val m1Kg: Double get() = Math.pow(10.0, m1LogKg)
  val m2Kg: Double get() = Math.pow(10.0, m2LogKg)
}

@Immutable
data class TwoBodyForceParams(
  val m1LogKg: Double = 8.0,
  val m2LogKg: Double = 5.0,
  val body1XM: Double = -3.0,
  val body1YM: Double = -1.0,
  val body2XM: Double = 3.5,
  val body2YM: Double = 1.5,
) {
  val m1Kg: Double get() = Math.pow(10.0, m1LogKg)
  val m2Kg: Double get() = Math.pow(10.0, m2LogKg)
}

@Immutable
data class GravityFieldParams(
  val source1LogKg: Double = 11.0,
  val source1XM: Double = -2.5,
  val source1YM: Double = 0.0,
  val binaryEnabled: Boolean = true,
  val source2LogKg: Double = 10.7,
  val source2XM: Double = 3.0,
  val source2YM: Double = 0.0,
  val probeXM: Double = 0.5,
  val probeYM: Double = 3.5,
) {
  val source1MassKg: Double get() = Math.pow(10.0, source1LogKg)
  val source2MassKg: Double get() = Math.pow(10.0, source2LogKg)
}

@Immutable
data class GravitationUiState(
  val universalParams: UniversalLawParams = UniversalLawParams(),
  val twoBodyParams: TwoBodyForceParams = TwoBodyForceParams(),
  val fieldParams: GravityFieldParams = GravityFieldParams(),
  val fieldStrengthParams: FieldStrengthParams = FieldStrengthParams(),
  val potentialParams: PotentialParams = PotentialParams(),
  val potentialEnergyParams: PotentialEnergyParams = PotentialEnergyParams(),
  val fieldLinesParams: FieldLinesParams = FieldLinesParams(),
  val superpositionParams: SuperpositionParams = SuperpositionParams(),
  val gravityAccelParams: GravityAccelParams = GravityAccelParams(),
  val altitudeParams: AltitudeParams = AltitudeParams(),
  val depthParams: DepthParams = DepthParams(),
  val latitudeParams: LatitudeParams = LatitudeParams(),
  val shieldingParams: ShieldingParams = ShieldingParams(),
  val spherePotentialParams: SphereQueryParams = SphereQueryParams(),
  val sphereFieldParams: SphereQueryParams = SphereQueryParams(),
  val keplerFirstParams: KeplerFirstParams = KeplerFirstParams(),
  val keplerSecondParams: KeplerSecondParams = KeplerSecondParams(),
  val keplerThirdParams: KeplerThirdParams = KeplerThirdParams(),
  val circularOrbitParams: CircularOrbitParams = CircularOrbitParams(),
  val ellipticalOrbitParams: EllipticalOrbitParams = EllipticalOrbitParams(),
  val orbitalVelocityParams: OrbitalVelocityParams = OrbitalVelocityParams(),
  val orbitalPeriodParams: OrbitalPeriodParams = OrbitalPeriodParams(),
  val geostationaryParams: GeostationaryParams = GeostationaryParams(),
  val polarParams: PolarSatelliteParams = PolarSatelliteParams(),
  val leoParams: LeoParams = LeoParams(),
  val meoParams: MeoParams = MeoParams(),
  val geosyncParams: GeosynchronousParams = GeosynchronousParams(),
  val escapeVelParams: EscapeVelocityParams = EscapeVelocityParams(),
  val escapeEnergyParams: EscapeEnergyParams = EscapeEnergyParams(),
  val orbitalEnergyParams: OrbitalEnergyParams = OrbitalEnergyParams(),
  val transferParams: TransferOrbitParams = TransferOrbitParams(),
  val hohmannParams: HohmannParams = HohmannParams(),
  val inclinationParams: InclinationParams = InclinationParams(),
  val eccentricityParams: EccentricityParams = EccentricityParams(),
  val perturbationParams: PerturbationParams = PerturbationParams(),
  val tidalParams: TidalForcesParams = TidalForcesParams(),
  val rocheParams: RocheLimitParams = RocheLimitParams(),
  val hillParams: HillSphereParams = HillSphereParams(),
  val lagrangeParams: LagrangePointsParams = LagrangePointsParams(),
  val slingshotParams: SlingshotParams = SlingshotParams(),
  val twoBodyProblemParams: TwoBodyProblemParams = TwoBodyProblemParams(),
  val threeBodyParams: ThreeBodyParams = ThreeBodyParams(),
  val cr3bpParams: Cr3bpParams = Cr3bpParams(),
  val chaosParams: ChaosOrbitParams = ChaosOrbitParams(),
  val precessionParams: OrbitPrecessionParams = OrbitPrecessionParams(),
  val nBodyParams: NBodySimParams = NBodySimParams(),
  val barycenterParams: BarycenterParams = BarycenterParams(),
  val binaryStarParams: BinaryStarParams = BinaryStarParams(),
  val starClusterParams: StarClusterParams = StarClusterParams(),
  val galacticParams: GalacticRotationParams = GalacticRotationParams(),
  val grParams: GrFundamentalsParams = GrFundamentalsParams(),
  val curvedParams: CurvedSpacetimeParams = CurvedSpacetimeParams(),
  val timeDilationParams: GravTimeDilationParams = GravTimeDilationParams(),
  val lensingParams: GravLensingParams = GravLensingParams(),
  val schwarzschildParams: SchwarzschildParams = SchwarzschildParams(),
  val blackHoleParams: BlackHoleParams = BlackHoleParams(),
  val eventHorizonParams: EventHorizonParams = EventHorizonParams(),
  val neutronStarParams: NeutronStarParams = NeutronStarParams(),
  val gravWaveParams: GravWaveParams = GravWaveParams(),
  val cosmologyParams: CosmologyParamsUi = CosmologyParamsUi(),
  val darkEnergyParams: DarkEnergyParams = DarkEnergyParams(),
  val solarSystemParams: SolarSystemParams = SolarSystemParams(),
  val planetaryParams: PlanetaryMotionParams = PlanetaryMotionParams(),
  val moonParams: MoonMotionParams = MoonMotionParams(),
  val eclipseParams: EclipseParams = EclipseParams(),
  val tidalLockingParams: TidalLockingParams = TidalLockingParams(),
  val smallBodyParams: SmallBodyParams = SmallBodyParams(),
  val meteorParams: MeteorParams = MeteorParams(),
  val spacecraftParams: SpacecraftParams = SpacecraftParams(),
  val rocketParams: RocketPropulsionParams = RocketPropulsionParams(),
  val multiStageParams: MultiStageParams = MultiStageParams(),
  val interplanetaryParams: InterplanetaryParams = InterplanetaryParams(),
  val reentryParams: ReentryParams = ReentryParams(),
  val debrisParams: SpaceDebrisParams = SpaceDebrisParams(),
  val playbackPhase: Double = 1.0,
)

sealed interface GravitationVisualPayload {
  data class Universal(val eval: UniversalGravitationEval) : GravitationVisualPayload
  data class TwoBody(val eval: TwoBodyGravityEval) : GravitationVisualPayload
  data class Field(val eval: GravitationalFieldEval) : GravitationVisualPayload
  data class FieldStrength(val eval: FieldStrengthEval) : GravitationVisualPayload
  data class Potential(val eval: GravityPotentialEval) : GravitationVisualPayload
  data class PotentialEnergy(val eval: PotentialEnergyEval) : GravitationVisualPayload
  data class FieldLines(val eval: FieldLinesEval) : GravitationVisualPayload
  data class Superposition(val eval: FieldSuperpositionEval) : GravitationVisualPayload
  data class GravityAccel(val eval: GravitationalAccelerationEval) : GravitationVisualPayload
  data class Altitude(val eval: AltitudeGravityEval) : GravitationVisualPayload
  data class Depth(val eval: DepthGravityEval) : GravitationVisualPayload
  data class Latitude(val eval: LatitudeGravityEval) : GravitationVisualPayload
  data class Shielding(val eval: ShieldingMisconceptionEval) : GravitationVisualPayload
  data class SpherePotential(val eval: SphericalPotentialEval) : GravitationVisualPayload
  data class SphereField(val eval: UniformSphereFieldEval) : GravitationVisualPayload
  data class KeplerFirst(val eval: KeplerFirstEval) : GravitationVisualPayload
  data class KeplerSecond(val eval: KeplerSecondEval) : GravitationVisualPayload
  data class KeplerThird(val eval: KeplerThirdEval) : GravitationVisualPayload
  data class CircularOrbit(val eval: CircularOrbitEval) : GravitationVisualPayload
  data class EllipticalOrbit(val eval: EllipticalOrbitEval) : GravitationVisualPayload
  data class OrbitalVelocity(val eval: OrbitalVelocityEval) : GravitationVisualPayload
  data class OrbitalPeriod(val eval: OrbitalPeriodEval) : GravitationVisualPayload
  data class Geostationary(val eval: GeostationaryEval) : GravitationVisualPayload
  data class PolarSatellite(val eval: PolarSatelliteEval, val phase: Double) : GravitationVisualPayload
  data class OrbitRegime(val eval: OrbitRegimeEval) : GravitationVisualPayload
  data class Geosynchronous(val eval: GeosynchronousEval, val phase: Double) : GravitationVisualPayload
  data class EscapeVelocity(val eval: EscapeVelocityEval) : GravitationVisualPayload
  data class EscapeEnergy(val eval: EscapeEnergyEval) : GravitationVisualPayload
  data class OrbitalEnergy(val eval: OrbitalEnergyEval) : GravitationVisualPayload
  data class TransferOrbit(val eval: TransferOrbitEval, val phase: Double) : GravitationVisualPayload
  data class HohmannTransfer(val eval: HohmannEval, val phase: Double) : GravitationVisualPayload
  data class Inclination(val eval: InclinationEval) : GravitationVisualPayload
  data class Eccentricity(val eval: EccentricityEval) : GravitationVisualPayload
  data class Perturbation(val eval: PerturbationEval, val phase: Double) : GravitationVisualPayload
  data class TidalForces(val eval: TidalForcesEval) : GravitationVisualPayload
  data class RocheLimit(val eval: RocheLimitEval) : GravitationVisualPayload
  data class HillSphere(val eval: HillSphereEval) : GravitationVisualPayload
  data class LagrangePoints(val eval: LagrangePointsEval) : GravitationVisualPayload
  data class Slingshot(val eval: SlingshotEval) : GravitationVisualPayload
  data class TwoBodyProblem(val eval: TwoBodyProblemEval) : GravitationVisualPayload
  data class ThreeBodyProblem(val eval: ThreeBodyEval) : GravitationVisualPayload
  data class Cr3bp(val eval: Cr3bpEval) : GravitationVisualPayload
  data class ChaoticOrbits(val eval: ChaoticOrbitEval, val phase: Double) : GravitationVisualPayload
  data class OrbitPrecession(val eval: OrbitPrecessionEval) : GravitationVisualPayload
  data class NBodySim(val eval: NBodySimEval) : GravitationVisualPayload
  data class Barycenter(val eval: BarycenterEval) : GravitationVisualPayload
  data class BinaryStar(val eval: BinaryStarEval) : GravitationVisualPayload
  data class StarCluster(val eval: StarClusterEval) : GravitationVisualPayload
  data class GalacticRotation(val eval: GalacticRotationEval, val isDarkMatterFocus: Boolean) : GravitationVisualPayload
  data class GrFundamentals(val eval: GrFundamentalsEval) : GravitationVisualPayload
  data class CurvedSpacetime(val eval: CurvedSpacetimeEval) : GravitationVisualPayload
  data class GravTimeDilation(val eval: GravTimeDilationEval) : GravitationVisualPayload
  data class GravLensing(val eval: GravLensingEval) : GravitationVisualPayload
  data class SchwarzschildRadius(val eval: SchwarzschildRadiusEval) : GravitationVisualPayload
  data class BlackHole(val eval: BlackHoleEval) : GravitationVisualPayload
  data class EventHorizon(val eval: EventHorizonEval) : GravitationVisualPayload
  data class NeutronStar(val eval: NeutronStarEval) : GravitationVisualPayload
  data class GravWave(val eval: GravWaveEval) : GravitationVisualPayload
  data class CosmologyExpansion(val eval: CosmologyExpansionEval) : GravitationVisualPayload
  data class DarkEnergyCompare(val eval: DarkEnergyCompareEval) : GravitationVisualPayload
  data class SolarSystem(val eval: SolarSystemEval) : GravitationVisualPayload
  data class PlanetaryMotion(val eval: PlanetaryMotionEval) : GravitationVisualPayload
  data class MoonMotion(val eval: MoonMotionEval) : GravitationVisualPayload
  data class Eclipse(val eval: EclipseEval) : GravitationVisualPayload
  data class TidalLocking(val eval: TidalLockingEval) : GravitationVisualPayload
  data class SmallBody(val eval: SmallBodyEval) : GravitationVisualPayload
  data class MeteorTrajectory(val eval: MeteorTrajectoryEval) : GravitationVisualPayload
  data class SpacecraftTrajectory(val eval: SpacecraftTrajectoryEval) : GravitationVisualPayload
  data class RocketPropulsion(val eval: RocketPropulsionEval) : GravitationVisualPayload
  data class MultiStageRocket(val eval: MultiStageRocketEval) : GravitationVisualPayload
  data class Interplanetary(val eval: InterplanetaryEval) : GravitationVisualPayload
  data class Reentry(val eval: ReentryEval) : GravitationVisualPayload
  data class SpaceDebris(val eval: SpaceDebrisEval) : GravitationVisualPayload
}

@Immutable
data class GravitationDisplaySnapshot(
  val payload: GravitationVisualPayload? = null,
  val metrics: List<LabMetricValue> = emptyList(),
  val formattedMetrics: List<Triple<String, String, String>> = emptyList(),
  val regimeLabel: String = "READY",
  val interpretation: String = "",
  val edgeNote: String? = null,
  val origin: SolutionOrigin = SolutionOrigin.EXACT_ANALYTICAL,
  val errorMessage: String? = null,
)

/**
 * Pure Kotlin/AndroidX ViewModel driving Branch `G` (`G1–G63`) strictly via [GravitationLabEngine].
 */
class GravitationViewModel : ViewModel() {

  private val _uiState = MutableStateFlow(GravitationUiState())
  val uiState: StateFlow<GravitationUiState> = _uiState.asStateFlow()

  fun evaluate(mode: GravitationMode, state: GravitationUiState): GravitationDisplaySnapshot = when (mode) {
    GravitationMode.UNIVERSAL_LAW -> evalUniversal(state.universalParams)
    GravitationMode.TWO_BODY_FORCE -> evalTwoBody(state.twoBodyParams)
    GravitationMode.GRAVITATIONAL_FIELD -> evalField(state.fieldParams)
    GravitationMode.FIELD_STRENGTH,
    GravitationMode.GRAVITATIONAL_POTENTIAL,
    GravitationMode.POTENTIAL_ENERGY,
    GravitationMode.FIELD_LINES,
    GravitationMode.FIELD_SUPERPOSITION,
    GravitationMode.GRAVITATIONAL_ACCELERATION,
    GravitationMode.ALTITUDE_VARIATION,
    GravitationMode.DEPTH_VARIATION,
    GravitationMode.LATITUDE_VARIATION,
    GravitationMode.SHIELDING_MISCONCEPTIONS,
    GravitationMode.SPHERICAL_POTENTIAL,
    GravitationMode.UNIFORM_SPHERE_FIELD,
    GravitationMode.KEPLER_FIRST,
    GravitationMode.KEPLER_SECOND,
    GravitationMode.KEPLER_THIRD,
    GravitationMode.CIRCULAR_ORBITS,
    GravitationMode.ELLIPTICAL_ORBITS,
    GravitationMode.ORBITAL_VELOCITY,
    GravitationMode.ORBITAL_PERIOD,
    GravitationMode.GEOSTATIONARY_SATELLITES -> GravitationExtendedEvaluator.evaluate(mode, state)
    GravitationMode.POLAR_SATELLITES,
    GravitationMode.LOW_EARTH_ORBIT,
    GravitationMode.MEDIUM_EARTH_ORBIT,
    GravitationMode.GEOSYNCHRONOUS_ORBITS,
    GravitationMode.ESCAPE_VELOCITY,
    GravitationMode.ESCAPE_ENERGY,
    GravitationMode.ORBITAL_ENERGY,
    GravitationMode.TRANSFER_ORBITS,
    GravitationMode.HOHMANN_TRANSFERS,
    GravitationMode.ORBITAL_INCLINATION,
    GravitationMode.ORBITAL_ECCENTRICITY,
    GravitationMode.ORBITAL_PERTURBATIONS,
    GravitationMode.TIDAL_FORCES,
    GravitationMode.ROCHE_LIMIT,
    GravitationMode.HILL_SPHERE,
    GravitationMode.LAGRANGE_POINTS,
    GravitationMode.GRAVITATIONAL_SLINGSHOT,
    GravitationMode.TWO_BODY_PROBLEM,
    GravitationMode.THREE_BODY_PROBLEM,
    GravitationMode.RESTRICTED_THREE_BODY -> GravitationCelestialEvaluator.evaluate(mode, state)
    GravitationMode.CHAOTIC_ORBITAL_DYNAMICS,
    GravitationMode.ORBIT_PRECESSION,
    GravitationMode.NBODY_SIMULATION,
    GravitationMode.BARYCENTRES,
    GravitationMode.BINARY_STAR_SYSTEMS,
    GravitationMode.STAR_CLUSTERS,
    GravitationMode.GALACTIC_ROTATION,
    GravitationMode.GENERAL_RELATIVITY_FUNDAMENTALS,
    GravitationMode.CURVED_SPACETIME,
    GravitationMode.GRAVITATIONAL_TIME_DILATION,
    GravitationMode.GRAVITATIONAL_LENSING,
    GravitationMode.SCHWARZSCHILD_RADIUS,
    GravitationMode.BLACK_HOLES,
    GravitationMode.EVENT_HORIZONS,
    GravitationMode.NEUTRON_STARS,
    GravitationMode.GRAVITATIONAL_WAVES,
    GravitationMode.COSMOLOGICAL_EXPANSION,
    GravitationMode.DARK_MATTER_EFFECTS,
    GravitationMode.DARK_ENERGY_EXPANSION,
    GravitationMode.SOLAR_SYSTEM_DYNAMICS -> GravitationCi8Evaluator.evaluate(mode, state)
    else -> GravitationCi9Evaluator.evaluate(mode, state)
  }

  private fun evalUniversal(p: UniversalLawParams): GravitationDisplaySnapshot {
    val eval = when (val r = GravitationLabEngine.evaluateUniversalGravitation(p.m1Kg, p.m2Kg, p.distanceM)) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return errSnapshot(r.failure.toString())
    }
    return GravitationDisplaySnapshot(
      payload = GravitationVisualPayload.Universal(eval),
      formattedMetrics = listOf(
        Triple("Force F(r)", gravFmt(eval.forceMagN), "N"),
        Triple("Force F(2r)", gravFmt(eval.doubledDistanceForceN), "N"),
        Triple("Ratio F(r)/F(2r)", String.format(Locale.US, "%.3f", eval.inverseSquareRatio), ""),
        Triple("G (CODATA)", String.format(Locale.US, "%.4e", eval.gConstant), "SI"),
      ),
      regimeLabel = "INVERSE-SQUARE",
      interpretation = "Doubling the separation distance r reduces gravitational attraction by a factor of 4.",
      edgeNote = eval.scopeNote,
      origin = eval.origin,
    )
  }

  private fun evalTwoBody(p: TwoBodyForceParams): GravitationDisplaySnapshot {
    val eval = when (val r = GravitationLabEngine.evaluateTwoBodyForce(p.m1Kg, Vec3(p.body1XM, p.body1YM, 0.0), p.m2Kg, Vec3(p.body2XM, p.body2YM, 0.0))) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return errSnapshot(r.failure.toString())
    }
    return GravitationDisplaySnapshot(
      payload = GravitationVisualPayload.TwoBody(eval),
      formattedMetrics = listOf(
        Triple("|F₁→₂| = |F₂→₁|", gravFmt(eval.forceMagnitudeN), "N"),
        Triple("Separation r", String.format(Locale.US, "%.2f", eval.separationM), "m"),
        Triple("Potential U", gravFmt(eval.potentialEnergyJ), "J"),
        Triple("v_circ / v_esc", "${gravFmt(eval.circularOrbitSpeedMPerS)} / ${gravFmt(eval.escapeSpeedMPerS)}", "m/s"),
        Triple("3rd-law residual", String.format(Locale.US, "%.2e", eval.thirdLawResidualN), "N"),
      ),
      regimeLabel = "MUTUAL PAIR",
      interpretation = "Equal-and-opposite attractive forces act along the line joining both bodies with U = −Gm₁m₂/r.",
      edgeNote = eval.scopeNote,
      origin = eval.origin,
    )
  }

  private fun evalField(p: GravityFieldParams): GravitationDisplaySnapshot {
    val eval = when (
      val r = GravitationLabEngine.evaluateGravitationalField(
        source1MassKg = p.source1MassKg,
        source1PosM = Vec3(p.source1XM, p.source1YM, 0.0),
        probePosM = Vec3(p.probeXM, p.probeYM, 0.0),
        source2MassKg = if (p.binaryEnabled) p.source2MassKg else null,
        source2PosM = if (p.binaryEnabled) Vec3(p.source2XM, p.source2YM, 0.0) else null,
        gridExtentM = 8.0,
        gridCount = 7,
      )
    ) {
      is MechanicsResult.Ok -> r.value
      is MechanicsResult.Err -> return errSnapshot(r.failure.toString())
    }
    return GravitationDisplaySnapshot(
      payload = GravitationVisualPayload.Field(eval),
      formattedMetrics = listOf(
        Triple("|g| at probe", gravFmt(eval.fieldMagnitudeMPerS2), "m/s²"),
        Triple("gₓ", gravFmt(eval.fieldAtProbe.x), "m/s²"),
        Triple("gᵧ", gravFmt(eval.fieldAtProbe.y), "m/s²"),
        Triple("Potential Φ", gravFmt(eval.potentialAtProbeJPerKg), "J/kg"),
      ),
      regimeLabel = if (p.binaryEnabled) "BINARY FIELD" else "MONOPOLE FIELD",
      interpretation = "Each source contributes gᵢ = −GMᵢ r̂ᵢ/rᵢ² independently; net field is their vector superposition.",
      edgeNote = eval.scopeNote,
      origin = eval.origin,
    )
  }

  private fun errSnapshot(msg: String) = GravitationDisplaySnapshot(regimeLabel = "INVALID INPUT", errorMessage = msg)

  fun updateUniversal(t: (UniversalLawParams) -> UniversalLawParams) = _uiState.update { s ->
    val n = t(s.universalParams)
    s.copy(universalParams = n.copy(m1LogKg = n.m1LogKg.coerceIn(1.0, 14.0), m2LogKg = n.m2LogKg.coerceIn(1.0, 14.0), distanceM = n.distanceM.coerceIn(1.0, 50.0)))
  }
  fun updateTwoBody(t: (TwoBodyForceParams) -> TwoBodyForceParams) = _uiState.update { s ->
    val n = t(s.twoBodyParams)
    s.copy(twoBodyParams = n.copy(m1LogKg = n.m1LogKg.coerceIn(2.0, 14.0), m2LogKg = n.m2LogKg.coerceIn(2.0, 14.0), body1XM = n.body1XM.coerceIn(-7.0, 7.0), body1YM = n.body1YM.coerceIn(-5.0, 5.0), body2XM = n.body2XM.coerceIn(-7.0, 7.0), body2YM = n.body2YM.coerceIn(-5.0, 5.0)))
  }
  fun updateField(t: (GravityFieldParams) -> GravityFieldParams) = _uiState.update { s ->
    val n = t(s.fieldParams)
    s.copy(fieldParams = n.copy(source1LogKg = n.source1LogKg.coerceIn(6.0, 14.0), source2LogKg = n.source2LogKg.coerceIn(6.0, 14.0), probeXM = n.probeXM.coerceIn(-7.0, 7.0), probeYM = n.probeYM.coerceIn(-6.0, 6.0)))
  }
  fun updateFieldStrength(t: (FieldStrengthParams) -> FieldStrengthParams) = _uiState.update { it.copy(fieldStrengthParams = t(it.fieldStrengthParams)) }
  fun updatePotential(t: (PotentialParams) -> PotentialParams) = _uiState.update { it.copy(potentialParams = t(it.potentialParams)) }
  fun updatePotentialEnergy(t: (PotentialEnergyParams) -> PotentialEnergyParams) = _uiState.update { it.copy(potentialEnergyParams = t(it.potentialEnergyParams)) }
  fun updateFieldLines(t: (FieldLinesParams) -> FieldLinesParams) = _uiState.update { it.copy(fieldLinesParams = t(it.fieldLinesParams)) }
  fun updateSuperposition(t: (SuperpositionParams) -> SuperpositionParams) = _uiState.update { it.copy(superpositionParams = t(it.superpositionParams)) }
  fun updateGravityAccel(t: (GravityAccelParams) -> GravityAccelParams) = _uiState.update { it.copy(gravityAccelParams = t(it.gravityAccelParams)) }
  fun updateAltitude(t: (AltitudeParams) -> AltitudeParams) = _uiState.update { it.copy(altitudeParams = t(it.altitudeParams)) }
  fun updateDepth(t: (DepthParams) -> DepthParams) = _uiState.update { it.copy(depthParams = t(it.depthParams)) }
  fun updateLatitude(t: (LatitudeParams) -> LatitudeParams) = _uiState.update { it.copy(latitudeParams = t(it.latitudeParams)) }
  fun updateShielding(t: (ShieldingParams) -> ShieldingParams) = _uiState.update { it.copy(shieldingParams = t(it.shieldingParams)) }
  fun updateSpherePotential(t: (SphereQueryParams) -> SphereQueryParams) = _uiState.update { it.copy(spherePotentialParams = t(it.spherePotentialParams)) }
  fun updateSphereField(t: (SphereQueryParams) -> SphereQueryParams) = _uiState.update { it.copy(sphereFieldParams = t(it.sphereFieldParams)) }
  fun updateKeplerFirst(t: (KeplerFirstParams) -> KeplerFirstParams) = _uiState.update { it.copy(keplerFirstParams = t(it.keplerFirstParams)) }
  fun updateKeplerSecond(t: (KeplerSecondParams) -> KeplerSecondParams) = _uiState.update { it.copy(keplerSecondParams = t(it.keplerSecondParams)) }
  fun updateKeplerThird(t: (KeplerThirdParams) -> KeplerThirdParams) = _uiState.update { it.copy(keplerThirdParams = t(it.keplerThirdParams)) }
  fun updateCircularOrbit(t: (CircularOrbitParams) -> CircularOrbitParams) = _uiState.update { it.copy(circularOrbitParams = t(it.circularOrbitParams)) }
  fun updateEllipticalOrbit(t: (EllipticalOrbitParams) -> EllipticalOrbitParams) = _uiState.update { it.copy(ellipticalOrbitParams = t(it.ellipticalOrbitParams)) }
  fun updateOrbitalVelocity(t: (OrbitalVelocityParams) -> OrbitalVelocityParams) = _uiState.update { it.copy(orbitalVelocityParams = t(it.orbitalVelocityParams)) }
  fun updateOrbitalPeriod(t: (OrbitalPeriodParams) -> OrbitalPeriodParams) = _uiState.update { it.copy(orbitalPeriodParams = t(it.orbitalPeriodParams)) }
  fun updateGeostationary(t: (GeostationaryParams) -> GeostationaryParams) = _uiState.update { it.copy(geostationaryParams = t(it.geostationaryParams)) }
  fun updatePolar(t: (PolarSatelliteParams) -> PolarSatelliteParams) = _uiState.update { it.copy(polarParams = t(it.polarParams)) }
  fun updateLeo(t: (LeoParams) -> LeoParams) = _uiState.update { it.copy(leoParams = t(it.leoParams)) }
  fun updateMeo(t: (MeoParams) -> MeoParams) = _uiState.update { it.copy(meoParams = t(it.meoParams)) }
  fun updateGeosync(t: (GeosynchronousParams) -> GeosynchronousParams) = _uiState.update { it.copy(geosyncParams = t(it.geosyncParams)) }
  fun updateEscapeVel(t: (EscapeVelocityParams) -> EscapeVelocityParams) = _uiState.update { it.copy(escapeVelParams = t(it.escapeVelParams)) }
  fun updateEscapeEnergy(t: (EscapeEnergyParams) -> EscapeEnergyParams) = _uiState.update { it.copy(escapeEnergyParams = t(it.escapeEnergyParams)) }
  fun updateOrbitalEnergy(t: (OrbitalEnergyParams) -> OrbitalEnergyParams) = _uiState.update { it.copy(orbitalEnergyParams = t(it.orbitalEnergyParams)) }
  fun updateTransfer(t: (TransferOrbitParams) -> TransferOrbitParams) = _uiState.update { it.copy(transferParams = t(it.transferParams)) }
  fun updateHohmann(t: (HohmannParams) -> HohmannParams) = _uiState.update { it.copy(hohmannParams = t(it.hohmannParams)) }
  fun updateInclination(t: (InclinationParams) -> InclinationParams) = _uiState.update { it.copy(inclinationParams = t(it.inclinationParams)) }
  fun updateEccentricity(t: (EccentricityParams) -> EccentricityParams) = _uiState.update { it.copy(eccentricityParams = t(it.eccentricityParams)) }
  fun updatePerturbation(t: (PerturbationParams) -> PerturbationParams) = _uiState.update { it.copy(perturbationParams = t(it.perturbationParams)) }
  fun updateTidal(t: (TidalForcesParams) -> TidalForcesParams) = _uiState.update { it.copy(tidalParams = t(it.tidalParams)) }
  fun updateRoche(t: (RocheLimitParams) -> RocheLimitParams) = _uiState.update { it.copy(rocheParams = t(it.rocheParams)) }
  fun updateHill(t: (HillSphereParams) -> HillSphereParams) = _uiState.update { it.copy(hillParams = t(it.hillParams)) }
  fun updateLagrange(t: (LagrangePointsParams) -> LagrangePointsParams) = _uiState.update { it.copy(lagrangeParams = t(it.lagrangeParams)) }
  fun updateSlingshot(t: (SlingshotParams) -> SlingshotParams) = _uiState.update { it.copy(slingshotParams = t(it.slingshotParams)) }
  fun updateTwoBodyProblem(t: (TwoBodyProblemParams) -> TwoBodyProblemParams) = _uiState.update { it.copy(twoBodyProblemParams = t(it.twoBodyProblemParams)) }
  fun updateThreeBody(t: (ThreeBodyParams) -> ThreeBodyParams) = _uiState.update { it.copy(threeBodyParams = t(it.threeBodyParams)) }
  fun updateCr3bp(t: (Cr3bpParams) -> Cr3bpParams) = _uiState.update { it.copy(cr3bpParams = t(it.cr3bpParams)) }
  fun updateChaos(t: (ChaosOrbitParams) -> ChaosOrbitParams) = _uiState.update { it.copy(chaosParams = t(it.chaosParams)) }
  fun updatePrecession(t: (OrbitPrecessionParams) -> OrbitPrecessionParams) = _uiState.update { it.copy(precessionParams = t(it.precessionParams)) }
  fun updateNBody(t: (NBodySimParams) -> NBodySimParams) = _uiState.update { it.copy(nBodyParams = t(it.nBodyParams)) }
  fun updateBarycenter(t: (BarycenterParams) -> BarycenterParams) = _uiState.update { it.copy(barycenterParams = t(it.barycenterParams)) }
  fun updateBinaryStar(t: (BinaryStarParams) -> BinaryStarParams) = _uiState.update { it.copy(binaryStarParams = t(it.binaryStarParams)) }
  fun updateStarCluster(t: (StarClusterParams) -> StarClusterParams) = _uiState.update { it.copy(starClusterParams = t(it.starClusterParams)) }
  fun updateGalactic(t: (GalacticRotationParams) -> GalacticRotationParams) = _uiState.update { it.copy(galacticParams = t(it.galacticParams)) }
  fun updateGrFundamentals(t: (GrFundamentalsParams) -> GrFundamentalsParams) = _uiState.update { it.copy(grParams = t(it.grParams)) }
  fun updateCurvedSpacetime(t: (CurvedSpacetimeParams) -> CurvedSpacetimeParams) = _uiState.update { it.copy(curvedParams = t(it.curvedParams)) }
  fun updateTimeDilation(t: (GravTimeDilationParams) -> GravTimeDilationParams) = _uiState.update { it.copy(timeDilationParams = t(it.timeDilationParams)) }
  fun updateLensing(t: (GravLensingParams) -> GravLensingParams) = _uiState.update { it.copy(lensingParams = t(it.lensingParams)) }
  fun updateSchwarzschild(t: (SchwarzschildParams) -> SchwarzschildParams) = _uiState.update { it.copy(schwarzschildParams = t(it.schwarzschildParams)) }
  fun updateBlackHole(t: (BlackHoleParams) -> BlackHoleParams) = _uiState.update { it.copy(blackHoleParams = t(it.blackHoleParams)) }
  fun updateEventHorizon(t: (EventHorizonParams) -> EventHorizonParams) = _uiState.update { it.copy(eventHorizonParams = t(it.eventHorizonParams)) }
  fun updateNeutronStar(t: (NeutronStarParams) -> NeutronStarParams) = _uiState.update { it.copy(neutronStarParams = t(it.neutronStarParams)) }
  fun updateGravWave(t: (GravWaveParams) -> GravWaveParams) = _uiState.update { it.copy(gravWaveParams = t(it.gravWaveParams)) }
  fun updateCosmology(t: (CosmologyParamsUi) -> CosmologyParamsUi) = _uiState.update { it.copy(cosmologyParams = t(it.cosmologyParams)) }
  fun updateDarkEnergy(t: (DarkEnergyParams) -> DarkEnergyParams) = _uiState.update { it.copy(darkEnergyParams = t(it.darkEnergyParams)) }
  fun updateSolarSystem(t: (SolarSystemParams) -> SolarSystemParams) = _uiState.update { it.copy(solarSystemParams = t(it.solarSystemParams)) }
  fun updatePlanetary(t: (PlanetaryMotionParams) -> PlanetaryMotionParams) = _uiState.update { it.copy(planetaryParams = t(it.planetaryParams)) }
  fun updateMoon(t: (MoonMotionParams) -> MoonMotionParams) = _uiState.update { it.copy(moonParams = t(it.moonParams)) }
  fun updateEclipse(t: (EclipseParams) -> EclipseParams) = _uiState.update { it.copy(eclipseParams = t(it.eclipseParams)) }
  fun updateTidalLocking(t: (TidalLockingParams) -> TidalLockingParams) = _uiState.update { it.copy(tidalLockingParams = t(it.tidalLockingParams)) }
  fun updateSmallBody(t: (SmallBodyParams) -> SmallBodyParams) = _uiState.update { it.copy(smallBodyParams = t(it.smallBodyParams)) }
  fun updateMeteor(t: (MeteorParams) -> MeteorParams) = _uiState.update { it.copy(meteorParams = t(it.meteorParams)) }
  fun updateSpacecraft(t: (SpacecraftParams) -> SpacecraftParams) = _uiState.update { it.copy(spacecraftParams = t(it.spacecraftParams)) }
  fun updateRocket(t: (RocketPropulsionParams) -> RocketPropulsionParams) = _uiState.update { it.copy(rocketParams = t(it.rocketParams)) }
  fun updateMultiStage(t: (MultiStageParams) -> MultiStageParams) = _uiState.update { it.copy(multiStageParams = t(it.multiStageParams)) }
  fun updateInterplanetary(t: (InterplanetaryParams) -> InterplanetaryParams) = _uiState.update { it.copy(interplanetaryParams = t(it.interplanetaryParams)) }
  fun updateReentry(t: (ReentryParams) -> ReentryParams) = _uiState.update { it.copy(reentryParams = t(it.reentryParams)) }
  fun updateDebris(t: (SpaceDebrisParams) -> SpaceDebrisParams) = _uiState.update { it.copy(debrisParams = t(it.debrisParams)) }
  fun setPlaybackPhase(phase: Double) = _uiState.update { it.copy(playbackPhase = phase.coerceIn(0.0, 1.0)) }

  fun resetMode(mode: GravitationMode) {
    val d = GravitationUiState()
    _uiState.update { s ->
      when (mode) {
        GravitationMode.UNIVERSAL_LAW -> s.copy(universalParams = d.universalParams)
        GravitationMode.TWO_BODY_FORCE -> s.copy(twoBodyParams = d.twoBodyParams)
        GravitationMode.GRAVITATIONAL_FIELD -> s.copy(fieldParams = d.fieldParams)
        GravitationMode.FIELD_STRENGTH -> s.copy(fieldStrengthParams = d.fieldStrengthParams)
        GravitationMode.GRAVITATIONAL_POTENTIAL -> s.copy(potentialParams = d.potentialParams)
        GravitationMode.POTENTIAL_ENERGY -> s.copy(potentialEnergyParams = d.potentialEnergyParams)
        GravitationMode.FIELD_LINES -> s.copy(fieldLinesParams = d.fieldLinesParams)
        GravitationMode.FIELD_SUPERPOSITION -> s.copy(superpositionParams = d.superpositionParams)
        GravitationMode.GRAVITATIONAL_ACCELERATION -> s.copy(gravityAccelParams = d.gravityAccelParams)
        GravitationMode.ALTITUDE_VARIATION -> s.copy(altitudeParams = d.altitudeParams)
        GravitationMode.DEPTH_VARIATION -> s.copy(depthParams = d.depthParams)
        GravitationMode.LATITUDE_VARIATION -> s.copy(latitudeParams = d.latitudeParams)
        GravitationMode.SHIELDING_MISCONCEPTIONS -> s.copy(shieldingParams = d.shieldingParams)
        GravitationMode.SPHERICAL_POTENTIAL -> s.copy(spherePotentialParams = d.spherePotentialParams)
        GravitationMode.UNIFORM_SPHERE_FIELD -> s.copy(sphereFieldParams = d.sphereFieldParams)
        GravitationMode.KEPLER_FIRST -> s.copy(keplerFirstParams = d.keplerFirstParams)
        GravitationMode.KEPLER_SECOND -> s.copy(keplerSecondParams = d.keplerSecondParams)
        GravitationMode.KEPLER_THIRD -> s.copy(keplerThirdParams = d.keplerThirdParams)
        GravitationMode.CIRCULAR_ORBITS -> s.copy(circularOrbitParams = d.circularOrbitParams)
        GravitationMode.ELLIPTICAL_ORBITS -> s.copy(ellipticalOrbitParams = d.ellipticalOrbitParams)
        GravitationMode.ORBITAL_VELOCITY -> s.copy(orbitalVelocityParams = d.orbitalVelocityParams)
        GravitationMode.ORBITAL_PERIOD -> s.copy(orbitalPeriodParams = d.orbitalPeriodParams)
        GravitationMode.GEOSTATIONARY_SATELLITES -> s.copy(geostationaryParams = d.geostationaryParams)
        GravitationMode.POLAR_SATELLITES -> s.copy(polarParams = d.polarParams, playbackPhase = 1.0)
        GravitationMode.LOW_EARTH_ORBIT -> s.copy(leoParams = d.leoParams)
        GravitationMode.MEDIUM_EARTH_ORBIT -> s.copy(meoParams = d.meoParams)
        GravitationMode.GEOSYNCHRONOUS_ORBITS -> s.copy(geosyncParams = d.geosyncParams, playbackPhase = 1.0)
        GravitationMode.ESCAPE_VELOCITY -> s.copy(escapeVelParams = d.escapeVelParams)
        GravitationMode.ESCAPE_ENERGY -> s.copy(escapeEnergyParams = d.escapeEnergyParams)
        GravitationMode.ORBITAL_ENERGY -> s.copy(orbitalEnergyParams = d.orbitalEnergyParams)
        GravitationMode.TRANSFER_ORBITS -> s.copy(transferParams = d.transferParams, playbackPhase = 1.0)
        GravitationMode.HOHMANN_TRANSFERS -> s.copy(hohmannParams = d.hohmannParams, playbackPhase = 1.0)
        GravitationMode.ORBITAL_INCLINATION -> s.copy(inclinationParams = d.inclinationParams)
        GravitationMode.ORBITAL_ECCENTRICITY -> s.copy(eccentricityParams = d.eccentricityParams)
        GravitationMode.ORBITAL_PERTURBATIONS -> s.copy(perturbationParams = d.perturbationParams, playbackPhase = 1.0)
        GravitationMode.TIDAL_FORCES -> s.copy(tidalParams = d.tidalParams)
        GravitationMode.ROCHE_LIMIT -> s.copy(rocheParams = d.rocheParams)
        GravitationMode.HILL_SPHERE -> s.copy(hillParams = d.hillParams)
        GravitationMode.LAGRANGE_POINTS -> s.copy(lagrangeParams = d.lagrangeParams)
        GravitationMode.GRAVITATIONAL_SLINGSHOT -> s.copy(slingshotParams = d.slingshotParams)
        GravitationMode.TWO_BODY_PROBLEM -> s.copy(twoBodyProblemParams = d.twoBodyProblemParams, playbackPhase = 1.0)
        GravitationMode.THREE_BODY_PROBLEM -> s.copy(threeBodyParams = d.threeBodyParams, playbackPhase = 1.0)
        GravitationMode.RESTRICTED_THREE_BODY -> s.copy(cr3bpParams = d.cr3bpParams, playbackPhase = 1.0)
        GravitationMode.CHAOTIC_ORBITAL_DYNAMICS -> s.copy(chaosParams = d.chaosParams, playbackPhase = 1.0)
        GravitationMode.ORBIT_PRECESSION -> s.copy(precessionParams = d.precessionParams)
        GravitationMode.NBODY_SIMULATION -> s.copy(nBodyParams = d.nBodyParams, playbackPhase = 1.0)
        GravitationMode.BARYCENTRES -> s.copy(barycenterParams = d.barycenterParams)
        GravitationMode.BINARY_STAR_SYSTEMS -> s.copy(binaryStarParams = d.binaryStarParams, playbackPhase = 1.0)
        GravitationMode.STAR_CLUSTERS -> s.copy(starClusterParams = d.starClusterParams, playbackPhase = 1.0)
        GravitationMode.GALACTIC_ROTATION -> s.copy(galacticParams = d.galacticParams)
        GravitationMode.GENERAL_RELATIVITY_FUNDAMENTALS -> s.copy(grParams = d.grParams)
        GravitationMode.CURVED_SPACETIME -> s.copy(curvedParams = d.curvedParams)
        GravitationMode.GRAVITATIONAL_TIME_DILATION -> s.copy(timeDilationParams = d.timeDilationParams)
        GravitationMode.GRAVITATIONAL_LENSING -> s.copy(lensingParams = d.lensingParams)
        GravitationMode.SCHWARZSCHILD_RADIUS -> s.copy(schwarzschildParams = d.schwarzschildParams)
        GravitationMode.BLACK_HOLES -> s.copy(blackHoleParams = d.blackHoleParams)
        GravitationMode.EVENT_HORIZONS -> s.copy(eventHorizonParams = d.eventHorizonParams)
        GravitationMode.NEUTRON_STARS -> s.copy(neutronStarParams = d.neutronStarParams)
        GravitationMode.GRAVITATIONAL_WAVES -> s.copy(gravWaveParams = d.gravWaveParams, playbackPhase = 1.0)
        GravitationMode.COSMOLOGICAL_EXPANSION -> s.copy(cosmologyParams = d.cosmologyParams)
        GravitationMode.DARK_MATTER_EFFECTS -> s.copy(galacticParams = d.galacticParams)
        GravitationMode.DARK_ENERGY_EXPANSION -> s.copy(darkEnergyParams = d.darkEnergyParams)
        GravitationMode.SOLAR_SYSTEM_DYNAMICS -> s.copy(solarSystemParams = d.solarSystemParams, playbackPhase = 1.0)
        GravitationMode.PLANETARY_MOTION -> s.copy(planetaryParams = d.planetaryParams, playbackPhase = 1.0)
        GravitationMode.MOON_SATELLITE_MOTION -> s.copy(moonParams = d.moonParams, playbackPhase = 1.0)
        GravitationMode.LUNAR_SOLAR_ECLIPSES -> s.copy(eclipseParams = d.eclipseParams)
        GravitationMode.TIDES_TIDAL_LOCKING -> s.copy(tidalLockingParams = d.tidalLockingParams)
        GravitationMode.COMETS_ASTEROIDS -> s.copy(smallBodyParams = d.smallBodyParams, playbackPhase = 1.0)
        GravitationMode.METEOR_TRAJECTORIES -> s.copy(meteorParams = d.meteorParams)
        GravitationMode.SPACECRAFT_TRAJECTORIES -> s.copy(spacecraftParams = d.spacecraftParams, playbackPhase = 1.0)
        GravitationMode.ROCKET_PROPULSION -> s.copy(rocketParams = d.rocketParams)
        GravitationMode.MULTI_STAGE_ROCKETS -> s.copy(multiStageParams = d.multiStageParams)
        GravitationMode.INTERPLANETARY_TRAJECTORIES -> s.copy(interplanetaryParams = d.interplanetaryParams, playbackPhase = 1.0)
        GravitationMode.REENTRY_DYNAMICS -> s.copy(reentryParams = d.reentryParams)
        GravitationMode.SPACE_DEBRIS_COLLISION -> s.copy(debrisParams = d.debrisParams, playbackPhase = 1.0)
      }
    }
  }
}
