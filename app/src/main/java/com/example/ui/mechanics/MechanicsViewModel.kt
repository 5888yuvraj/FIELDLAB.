package com.example.ui.mechanics

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import com.example.physics.mechanics.CircularLabParams
import com.example.physics.mechanics.CircularSnapshot
import com.example.physics.mechanics.ConnectedPulleyParams
import com.example.physics.mechanics.ContactTensionParams
import com.example.physics.mechanics.DistanceDisplacementParams
import com.example.physics.mechanics.DragLawMode
import com.example.physics.mechanics.DragResistanceParams
import com.example.physics.mechanics.DynamicsLabSnapshot
import com.example.physics.mechanics.FramesForcesParams
import com.example.physics.mechanics.FrictionInclineParams
import com.example.physics.mechanics.KinematicsLabEngine
import com.example.physics.mechanics.LabMetricValue
import com.example.physics.mechanics.LinearKinematicsParams
import com.example.physics.mechanics.MechanicsResult
import com.example.physics.mechanics.MotionSnapshot
import com.example.physics.mechanics.MultiDKinematicsParams
import com.example.physics.mechanics.NewtonLawsParams
import com.example.physics.mechanics.NewtonianDynamicsLabEngine
import com.example.physics.mechanics.NormalScenario
import com.example.physics.mechanics.PolarLabParams
import com.example.physics.mechanics.PolarSnapshot
import com.example.physics.mechanics.ProjectileLabParams
import com.example.physics.mechanics.PulleySystemType
import com.example.physics.mechanics.RelativeMotionParams
import com.example.physics.mechanics.SolutionOrigin
import com.example.physics.mechanics.TensionScenario
import com.example.physics.mechanics.VariableForceLaw
import com.example.physics.mechanics.VariableForceParams
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.math.PI
import kotlin.math.asin

/** Unified render payload produced for the active [MechanicsMode]. */
@Immutable
data class MechanicsDisplaySnapshot(
  val motion: MotionSnapshot? = null,
  val circular: CircularSnapshot? = null,
  val polar: PolarSnapshot? = null,
  val dynamics: DynamicsLabSnapshot? = null,
  val workEnergy: WorkEnergyLabSnapshot? = null,
  val rotational: RotationalLabSnapshot? = null,
  val extended: ExtendedMechanicsLabSnapshot? = null,
  val metrics: List<LabMetricValue> = emptyList(),
  val regimeLabel: String = "READY",
  val interpretation: String = "",
  val edgeNote: String? = null,
  val stageBadgeLabel: String? = null,
  val origin: SolutionOrigin = SolutionOrigin.EXACT_ANALYTICAL,
  val tProbeS: Double = 0.0,
  val tMaxS: Double = 10.0,
  val errorMessage: String? = null,
)

/** Focused scenario presets for `M21–M40` Newtonian Dynamics concepts. */
enum class DynamicsPreset(val label: String) {
  STATIC_EQ("Static ΣF=0"),
  DYNAMIC_EQ("Dynamic v=4"),
  UNBALANCED("Unbalanced"),
  PULL_POSITIVE("Pull +35 N"),
  PUSH_NEGATIVE("Push −35 N"),
  LOCKED_STATIC("Static Hold"),
  HORIZONTAL_ACCEL("aₓ = 3 m/s²"),
  FREE_FALL_FRAME("Free Fall (−g)"),
  INVERTED_GRAVITY("aᵧ = −15 m/s²"),
  FAST_LAUNCH("v₀ > vₜ"),
  DROP_FROM_REST("From Rest"),
}

/** Complete immutable state for the Mechanics (`M-A` Kinematics & `M-B` Newtonian Dynamics) workspace. */
@Immutable
data class MechanicsUiState(
  // M-A Kinematics (M1–M20)
  val distanceParams: DistanceDisplacementParams = DistanceDisplacementParams(),
  val linearParams: LinearKinematicsParams = LinearKinematicsParams(),
  val freeFallParams: LinearKinematicsParams = LinearKinematicsParams(
    x0M = 12.0,
    v0MPerS = 18.0,
    accelMPerS2 = -9.80665,
    tMaxS = 4.5,
    tProbeS = 1.84,
  ),
  val relativeParams: RelativeMotionParams = RelativeMotionParams(),
  val multiDParams: MultiDKinematicsParams = MultiDKinematicsParams(),
  val projectileParams: ProjectileLabParams = ProjectileLabParams(),
  val horizontalProjectileParams: ProjectileLabParams = ProjectileLabParams(
    launchSpeedMPerS = 18.0,
    launchAngleDeg = 0.0,
    launchHeightM = 25.0,
    compareDrag = false,
    compareComplementary = false,
  ),
  val circularParams: CircularLabParams = CircularLabParams(),
  val polarParams: PolarLabParams = PolarLabParams(),
  // M-B Newtonian Dynamics (M21–M40) — strictly isolated per concept
  val firstLawParams: NewtonLawsParams = NewtonLawsParams(
    appliedForceN = 15.0,
    opposingForceN = 15.0,
    initialVelMPerS = 0.0,
  ),
  val secondLawParams: NewtonLawsParams = NewtonLawsParams(),
  val thirdLawParams: NewtonLawsParams = NewtonLawsParams(
    massKg = 4.0,
    massBKg = 10.0,
    appliedForceN = 28.0,
  ),
  val fbdParams: NewtonLawsParams = NewtonLawsParams(
    massKg = 6.0,
    appliedForceN = 36.0,
    appliedAngleDeg = 32.0,
    opposingForceN = 12.0,
  ),
  val normalReactionParams: ContactTensionParams = ContactTensionParams(
    normalScenario = NormalScenario.HORIZONTAL_ANGLED_FORCE,
  ),
  val tensionParams: ContactTensionParams = ContactTensionParams(
    tensionScenario = TensionScenario.VERTICAL_ELEVATOR,
    angleDeg = 30.0,
  ),
  val staticFrictionParams: FrictionInclineParams = FrictionInclineParams(
    massKg = 8.0,
    muStatic = 0.50,
    muKinetic = 0.35,
    appliedForceN = 25.0,
  ),
  val kineticFrictionParams: FrictionInclineParams = FrictionInclineParams(
    massKg = 8.0,
    muStatic = 0.50,
    muKinetic = 0.35,
    appliedForceN = 12.0,
    initialSpeedMPerS = 8.0,
  ),
  val rollingFrictionParams: FrictionInclineParams = FrictionInclineParams(
    massKg = 10.0,
    muStatic = 0.50,
    muKinetic = 0.45,
    rollingCoeff = 0.02,
    initialSpeedMPerS = 10.0,
  ),
  val inclinedPlaneParams: FrictionInclineParams = FrictionInclineParams(
    massKg = 8.0,
    muStatic = 0.45,
    muKinetic = 0.32,
    inclineAngleDeg = 28.0,
    appliedForceN = 0.0,
  ),
  val connectedBodiesParams: ConnectedPulleyParams = ConnectedPulleyParams(
    m1Kg = 6.0,
    m2Kg = 4.0,
    appliedForceN = 35.0,
    muStatic = 0.25,
    muKinetic = 0.18,
  ),
  val pulleySystemParams: ConnectedPulleyParams = ConnectedPulleyParams(
    m1Kg = 6.0,
    m2Kg = 4.0,
    muStatic = 0.25,
    muKinetic = 0.18,
    pulleyType = PulleySystemType.ATWOOD,
  ),
  val centripetalParams: FramesForcesParams = FramesForcesParams(
    massKg = 4.0,
    radiusM = 6.0,
    speedMPerS = 5.5,
    muAvailable = 0.65,
    tProbeS = 0.5,
    tMaxS = 6.0,
  ),
  val centrifugalParams: FramesForcesParams = FramesForcesParams(
    massKg = 4.0,
    radiusM = 5.0,
    omegaZRadPerS = 1.6,
    tProbeS = 0.5,
    tMaxS = 6.0,
  ),
  val nonInertialParams: FramesForcesParams = FramesForcesParams(
    massKg = 5.0,
    frameAccelXMPerS2 = 3.0,
    frameAccelYMPerS2 = 0.0,
  ),
  val pseudoForcesParams: FramesForcesParams = FramesForcesParams(
    massKg = 4.0,
    frameAccelXMPerS2 = 2.0,
    frameAccelYMPerS2 = 0.0,
    omegaZRadPerS = 1.6,
    alphaZRadPerS2 = 0.6,
    posXM = 3.0,
    posYM = 1.0,
    velXMPerS = 1.5,
    velYMPerS = -2.0,
  ),
  val variableForceParams: VariableForceParams = VariableForceParams(),
  val dragForcesParams: DragResistanceParams = DragResistanceParams(),
  val terminalVelocityParams: DragResistanceParams = DragResistanceParams(),
  val resistanceMotionParams: DragResistanceParams = DragResistanceParams(),
  // M-C Work, Energy & Momentum (M41–M55) — strictly isolated per concept
  val constantWorkParams: ConstantWorkParams = ConstantWorkParams(),
  val variableWorkParams: VariableWorkParams = VariableWorkParams(),
  val kineticEnergyParams: KineticEnergyParams = KineticEnergyParams(),
  val potentialEnergyParams: PotentialEnergyParams = PotentialEnergyParams(),
  val conservativeForcesParams: ConservativeForcesParams = ConservativeForcesParams(),
  val dissipativeForcesParams: DissipativeForcesParams = DissipativeForcesParams(),
  val workEnergyTheoremParams: WorkEnergyTheoremParams = WorkEnergyTheoremParams(),
  val energyConservationParams: EnergyConservationParams = EnergyConservationParams(),
  val powerParams: PowerParams = PowerParams(),
  val linearMomentumParams: LinearMomentumParams = LinearMomentumParams(),
  val impulseParams: ImpulseParams = ImpulseParams(),
  val momentumBalanceParams: MomentumBalanceParams = MomentumBalanceParams(),
  val elasticCollisionParams: CollisionLabParams = CollisionLabParams(restitution = 1.0),
  val inelasticCollisionParams: CollisionLabParams = CollisionLabParams(restitution = 0.65),
  val perfectlyInelasticCollisionParams: CollisionLabParams = CollisionLabParams(restitution = 0.0),
  // M56–M58 & M-D Rotational Mechanics (M59–M75) — strictly isolated per concept
  val collision2DParams: Collision2DParams = Collision2DParams(),
  val recoilParams: RecoilParams = RecoilParams(),
  val centreOfMassParams: CentreOfMassParams = CentreOfMassParams(),
  val angularDispParams: AngularKinematicsParams = AngularKinematicsParams(),
  val angularVelParams: AngularKinematicsParams = AngularKinematicsParams(initialOmegaRadPerS = 2.0, alphaRadPerS2 = 1.0),
  val angularAccelParams: AngularKinematicsParams = AngularKinematicsParams(profile = AngularAccelProfile.SINUSOIDAL, alphaRadPerS2 = 1.6),
  val torqueParams: TorqueLabParams = TorqueLabParams(),
  val inertiaParams: InertiaLabParams = InertiaLabParams(),
  val gyrationParams: InertiaLabParams = InertiaLabParams(preset = com.example.physics.mechanics.InertiaShapePreset.THIN_DISK),
  val angularMomentumParams: AngularMomentumParams = AngularMomentumParams(),
  val angularConservationParams: AngularMomentumConservationParams = AngularMomentumConservationParams(),
  val rotationalEnergyParams: RotationalEnergyParams = RotationalEnergyParams(),
  val rotationalWorkPowerParams: RotationalWorkPowerParams = RotationalWorkPowerParams(),
  val rollingInclineParams: RollingInclineParams = RollingInclineParams(),
  val rollingSlipParams: RollingSlipParams = RollingSlipParams(),
  val equilibriumParams: RotationalEquilibriumParams = RotationalEquilibriumParams(),
  val parallelAxisParams: ParallelAxisParams = ParallelAxisParams(),
  val perpendicularAxisParams: PerpendicularAxisParams = PerpendicularAxisParams(),
  val gyroscopeParams: GyroscopeParams = GyroscopeParams(),
  val symmetricTopParams: SymmetricTopParams = SymmetricTopParams(),
  // M-E Advanced Classical Mechanics (M76–M92) — strictly isolated per concept
  val coupledMassParams: CoupledMassParams = CoupledMassParams(),
  val coupledPendulumParams: CoupledPendulumParams = CoupledPendulumParams(),
  val simplePendulumParams: SimplePendulumParams = SimplePendulumParams(),
  val physicalPendulumParams: PhysicalPendulumParams = PhysicalPendulumParams(),
  val compoundPendulumParams: PhysicalPendulumParams = PhysicalPendulumParams(comOffsetFrac = 0.32),
  val elasticDeformationParams: ElasticDeformationParams = ElasticDeformationParams(),
  val stressStrainParams: StressStrainParams = StressStrainParams(),
  val youngsModulusParams: YoungsModulusParams = YoungsModulusParams(),
  val bulkModulusParams: BulkModulusParams = BulkModulusParams(),
  val shearModulusParams: ShearModulusParams = ShearModulusParams(),
  val hookesLawParams: HookesLawParams = HookesLawParams(),
  val lagrangianParams: LagrangianLabParams = LagrangianLabParams(),
  val hamiltonianParams: HamiltonianLabParams = HamiltonianLabParams(),
  val generalizedCoordsParams: GeneralizedCoordsParams = GeneralizedCoordsParams(),
  val leastActionParams: LeastActionParams = LeastActionParams(),
  val symmetryParams: SymmetryLabParams = SymmetryLabParams(),
  val rigidBodyParams: RigidBodyDynamicsParams = RigidBodyDynamicsParams(),
)

/**
 * Pure Kotlin/AndroidX ViewModel driving all 92 concepts (`M1–M92`) in the Mechanics workspace
 * via [KinematicsLabEngine], [NewtonianDynamicsLabEngine], [WorkEnergyMomentumLabEngine],
 * [com.example.physics.mechanics.RotationalMechanicsLabEngine], and
 * [com.example.physics.mechanics.AdvancedMechanicsLabEngine].
 */
class MechanicsWorkspaceViewModel : ViewModel() {

  private val _uiState = MutableStateFlow(MechanicsUiState())
  val uiState: StateFlow<MechanicsUiState> = _uiState.asStateFlow()

  fun evaluate(mode: MechanicsMode, state: MechanicsUiState): MechanicsDisplaySnapshot {
    return when (mode) {
      MechanicsMode.DISTANCE_DISPLACEMENT ->
        wrapMotion(KinematicsLabEngine.evaluateDistanceDisplacement(state.distanceParams))

      MechanicsMode.SPEED_VELOCITY,
      MechanicsMode.ACCELERATION,
      MechanicsMode.UNIFORM_MOTION,
      MechanicsMode.NON_UNIFORM_MOTION,
      MechanicsMode.POSITION_TIME_GRAPH,
      MechanicsMode.VELOCITY_TIME_GRAPH,
      MechanicsMode.ACCELERATION_TIME_GRAPH,
      MechanicsMode.EQUATIONS_OF_MOTION,
      -> wrapMotion(KinematicsLabEngine.evaluateLinearMotion(mode.curriculumId, state.linearParams))

      MechanicsMode.MOTION_1D ->
        wrapMotion(KinematicsLabEngine.evaluateLinearMotion("M11", state.freeFallParams))

      MechanicsMode.RELATIVE_MOTION ->
        wrapMotion(KinematicsLabEngine.evaluateRelativeMotion(state.relativeParams))

      MechanicsMode.MOTION_2D,
      MechanicsMode.MOTION_3D,
      -> wrapMotion(KinematicsLabEngine.evaluateMultiDMotion(mode.curriculumId, state.multiDParams))

      MechanicsMode.PROJECTILE_MOTION,
      MechanicsMode.OBLIQUE_PROJECTILE,
      -> wrapMotion(KinematicsLabEngine.evaluateProjectile(mode.curriculumId, state.projectileParams))

      MechanicsMode.HORIZONTAL_PROJECTILE ->
        wrapMotion(KinematicsLabEngine.evaluateProjectile("M15", state.horizontalProjectileParams))

      MechanicsMode.CIRCULAR_MOTION,
      MechanicsMode.UNIFORM_CIRCULAR_MOTION,
      MechanicsMode.NON_UNIFORM_CIRCULAR_MOTION,
      -> wrapCircular(KinematicsLabEngine.evaluateCircular(mode.curriculumId, state.circularParams))

      MechanicsMode.POLAR_COORDINATES ->
        wrapPolar(KinematicsLabEngine.evaluatePolar(state.polarParams))

      // M-B Newtonian Dynamics (M21–M40)
      MechanicsMode.NEWTON_FIRST_LAW ->
        wrapDynamics(NewtonianDynamicsLabEngine.evaluateFirstLaw(state.firstLawParams))
      MechanicsMode.NEWTON_SECOND_LAW ->
        wrapDynamics(NewtonianDynamicsLabEngine.evaluateSecondLaw(state.secondLawParams))
      MechanicsMode.NEWTON_THIRD_LAW ->
        wrapDynamics(NewtonianDynamicsLabEngine.evaluateThirdLaw(state.thirdLawParams))
      MechanicsMode.FREE_BODY_DIAGRAMS ->
        wrapDynamics(NewtonianDynamicsLabEngine.evaluateFreeBodyDiagram(state.fbdParams))
      MechanicsMode.NORMAL_REACTION ->
        wrapDynamics(NewtonianDynamicsLabEngine.evaluateNormalReaction(state.normalReactionParams))
      MechanicsMode.TENSION ->
        wrapDynamics(NewtonianDynamicsLabEngine.evaluateTension(state.tensionParams))
      MechanicsMode.STATIC_FRICTION ->
        wrapDynamics(NewtonianDynamicsLabEngine.evaluateStaticFriction(state.staticFrictionParams))
      MechanicsMode.KINETIC_FRICTION ->
        wrapDynamics(NewtonianDynamicsLabEngine.evaluateKineticFriction(state.kineticFrictionParams))
      MechanicsMode.ROLLING_FRICTION ->
        wrapDynamics(NewtonianDynamicsLabEngine.evaluateRollingFriction(state.rollingFrictionParams))
      MechanicsMode.INCLINED_PLANES ->
        wrapDynamics(NewtonianDynamicsLabEngine.evaluateInclinedPlane(state.inclinedPlaneParams))
      MechanicsMode.CONNECTED_BODIES ->
        wrapDynamics(NewtonianDynamicsLabEngine.evaluateConnectedBodies(state.connectedBodiesParams))
      MechanicsMode.PULLEY_SYSTEMS ->
        wrapDynamics(NewtonianDynamicsLabEngine.evaluatePulleySystem(state.pulleySystemParams))
      MechanicsMode.CENTRIPETAL_FORCE ->
        wrapDynamics(NewtonianDynamicsLabEngine.evaluateCentripetalForce(state.centripetalParams))
      MechanicsMode.CENTRIFUGAL_FORCE ->
        wrapDynamics(NewtonianDynamicsLabEngine.evaluateCentrifugalForce(state.centrifugalParams))
      MechanicsMode.NON_INERTIAL_FRAMES ->
        wrapDynamics(NewtonianDynamicsLabEngine.evaluateNonInertialFrame(state.nonInertialParams))
      MechanicsMode.PSEUDO_FORCES ->
        wrapDynamics(NewtonianDynamicsLabEngine.evaluatePseudoForces(state.pseudoForcesParams))
      MechanicsMode.VARIABLE_FORCES ->
        wrapDynamics(NewtonianDynamicsLabEngine.evaluateVariableForce(state.variableForceParams))
      MechanicsMode.DRAG_FORCES ->
        wrapDynamics(NewtonianDynamicsLabEngine.evaluateDragForces(state.dragForcesParams))
      MechanicsMode.TERMINAL_VELOCITY ->
        wrapDynamics(NewtonianDynamicsLabEngine.evaluateTerminalVelocity(state.terminalVelocityParams))
      MechanicsMode.MOTION_UNDER_RESISTANCE ->
        wrapDynamics(
          result = NewtonianDynamicsLabEngine.evaluateMotionUnderResistance(state.resistanceMotionParams),
          stageBadgeLabel = when (state.resistanceMotionParams.law) {
            DragLawMode.LINEAR -> "Linear: −bv"
            DragLawMode.QUADRATIC -> "Quadratic: −k|v|v"
            DragLawMode.BOTH -> "Combined: −(bv + k|v|v)"
          },
        )

      // M-C Work, Energy & Momentum (M41–M55)
      MechanicsMode.WORK_CONSTANT_FORCE ->
        wrapWorkEnergy(WorkEnergySnapshotBuilder.evaluateConstantWork(state.constantWorkParams))
      MechanicsMode.WORK_VARIABLE_FORCE ->
        wrapWorkEnergy(WorkEnergySnapshotBuilder.evaluateVariableWork(state.variableWorkParams))
      MechanicsMode.KINETIC_ENERGY ->
        wrapWorkEnergy(WorkEnergySnapshotBuilder.evaluateKineticEnergy(state.kineticEnergyParams))
      MechanicsMode.POTENTIAL_ENERGY ->
        wrapWorkEnergy(WorkEnergySnapshotBuilder.evaluatePotentialEnergy(state.potentialEnergyParams))
      MechanicsMode.CONSERVATIVE_FORCES ->
        wrapWorkEnergy(WorkEnergySnapshotBuilder.evaluateConservativeForces(state.conservativeForcesParams))
      MechanicsMode.NON_CONSERVATIVE_FORCES ->
        wrapWorkEnergy(WorkEnergySnapshotBuilder.evaluateDissipativeForces(state.dissipativeForcesParams))
      MechanicsMode.WORK_ENERGY_THEOREM ->
        wrapWorkEnergy(WorkEnergySnapshotBuilder.evaluateWorkEnergyTheorem(state.workEnergyTheoremParams))
      MechanicsMode.CONSERVATION_MECHANICAL_ENERGY ->
        wrapWorkEnergy(WorkEnergySnapshotBuilder.evaluateConservation(state.energyConservationParams))
      MechanicsMode.POWER ->
        wrapWorkEnergy(WorkEnergySnapshotBuilder.evaluatePower(state.powerParams))
      MechanicsMode.LINEAR_MOMENTUM ->
        wrapWorkEnergy(WorkEnergySnapshotBuilder.evaluateLinearMomentum(state.linearMomentumParams))
      MechanicsMode.IMPULSE ->
        wrapWorkEnergy(WorkEnergySnapshotBuilder.evaluateImpulse(state.impulseParams))
      MechanicsMode.CONSERVATION_MOMENTUM ->
        wrapWorkEnergy(WorkEnergySnapshotBuilder.evaluateMomentumBalance(state.momentumBalanceParams))
      MechanicsMode.ELASTIC_COLLISIONS ->
        wrapWorkEnergy(WorkEnergySnapshotBuilder.evaluateCollision(mode, state.elasticCollisionParams))
      MechanicsMode.INELASTIC_COLLISIONS ->
        wrapWorkEnergy(WorkEnergySnapshotBuilder.evaluateCollision(mode, state.inelasticCollisionParams))
      MechanicsMode.PERFECTLY_INELASTIC_COLLISIONS ->
        wrapWorkEnergy(WorkEnergySnapshotBuilder.evaluateCollision(mode, state.perfectlyInelasticCollisionParams))

      // M56–M58 & M-D Rotational Mechanics (M59–M75)
      MechanicsMode.COLLISIONS_2D ->
        wrapRotational(RotationalSnapshotBuilder.evaluateCollision2D(state.collision2DParams))
      MechanicsMode.EXPLOSIONS_RECOIL ->
        wrapRotational(RotationalSnapshotBuilder.evaluateRecoil(state.recoilParams))
      MechanicsMode.CENTRE_OF_MASS ->
        wrapRotational(RotationalSnapshotBuilder.evaluateCentreOfMass(state.centreOfMassParams))
      MechanicsMode.ANGULAR_DISPLACEMENT ->
        wrapRotational(RotationalSnapshotBuilder.evaluateAngularKinematics(mode, state.angularDispParams))
      MechanicsMode.ANGULAR_VELOCITY ->
        wrapRotational(RotationalSnapshotBuilder.evaluateAngularKinematics(mode, state.angularVelParams))
      MechanicsMode.ANGULAR_ACCELERATION ->
        wrapRotational(RotationalSnapshotBuilder.evaluateAngularKinematics(mode, state.angularAccelParams))
      MechanicsMode.TORQUE ->
        wrapRotational(RotationalSnapshotBuilder.evaluateTorque(state.torqueParams))
      MechanicsMode.MOMENT_OF_INERTIA ->
        wrapRotational(RotationalSnapshotBuilder.evaluateInertia(mode, state.inertiaParams))
      MechanicsMode.RADIUS_OF_GYRATION ->
        wrapRotational(RotationalSnapshotBuilder.evaluateInertia(mode, state.gyrationParams))
      MechanicsMode.ANGULAR_MOMENTUM ->
        wrapRotational(RotationalSnapshotBuilder.evaluateAngularMomentum(state.angularMomentumParams))
      MechanicsMode.CONSERVATION_ANGULAR_MOMENTUM ->
        wrapRotational(RotationalSnapshotBuilder.evaluateAngularConservation(state.angularConservationParams))
      MechanicsMode.ROTATIONAL_KINETIC_ENERGY ->
        wrapRotational(RotationalSnapshotBuilder.evaluateRotationalEnergy(state.rotationalEnergyParams))
      MechanicsMode.ROTATIONAL_WORK_POWER ->
        wrapRotational(RotationalSnapshotBuilder.evaluateRotationalWorkPower(state.rotationalWorkPowerParams))
      MechanicsMode.ROLLING_WITHOUT_SLIPPING ->
        wrapRotational(RotationalSnapshotBuilder.evaluateRollingWithoutSlipping(state.rollingInclineParams))
      MechanicsMode.ROLLING_WITH_SLIPPING ->
        wrapRotational(RotationalSnapshotBuilder.evaluateRollingWithSlipping(state.rollingSlipParams))
      MechanicsMode.ROTATIONAL_EQUILIBRIUM ->
        wrapRotational(RotationalSnapshotBuilder.evaluateEquilibrium(state.equilibriumParams))
      MechanicsMode.PARALLEL_AXIS_THEOREM ->
        wrapRotational(RotationalSnapshotBuilder.evaluateParallelAxis(state.parallelAxisParams))
      MechanicsMode.PERPENDICULAR_AXIS_THEOREM ->
        wrapRotational(RotationalSnapshotBuilder.evaluatePerpendicularAxis(state.perpendicularAxisParams))
      MechanicsMode.GYROSCOPIC_MOTION ->
        wrapRotational(RotationalSnapshotBuilder.evaluateGyroscope(state.gyroscopeParams))
      MechanicsMode.PRECESSION_NUTATION ->
        wrapRotational(RotationalSnapshotBuilder.evaluateSymmetricTop(state.symmetricTopParams))

      // M-E Advanced Classical Mechanics (M76–M92)
      MechanicsMode.COUPLED_MECHANICAL_SYSTEMS ->
        wrapExtended(ExtendedMechanicsSnapshotBuilder.evaluateCoupledMass(state.coupledMassParams))
      MechanicsMode.COUPLED_PENDULUMS ->
        wrapExtended(ExtendedMechanicsSnapshotBuilder.evaluateCoupledPendulums(state.coupledPendulumParams))
      MechanicsMode.SIMPLE_PENDULUM ->
        wrapExtended(ExtendedMechanicsSnapshotBuilder.evaluateSimplePendulum(state.simplePendulumParams))
      MechanicsMode.PHYSICAL_PENDULUM ->
        wrapExtended(ExtendedMechanicsSnapshotBuilder.evaluatePhysicalOrCompoundPendulum(state.physicalPendulumParams, isCompound = false))
      MechanicsMode.COMPOUND_PENDULUM ->
        wrapExtended(ExtendedMechanicsSnapshotBuilder.evaluatePhysicalOrCompoundPendulum(state.compoundPendulumParams, isCompound = true))
      MechanicsMode.ELASTICITY_DEFORMATION ->
        wrapExtended(ExtendedMechanicsSnapshotBuilder.evaluateElasticity(state.elasticDeformationParams))
      MechanicsMode.STRESS_STRAIN ->
        wrapExtended(ExtendedMechanicsSnapshotBuilder.evaluateStressStrain(state.stressStrainParams))
      MechanicsMode.YOUNGS_MODULUS ->
        wrapExtended(ExtendedMechanicsSnapshotBuilder.evaluateYoungsModulus(state.youngsModulusParams))
      MechanicsMode.BULK_MODULUS ->
        wrapExtended(ExtendedMechanicsSnapshotBuilder.evaluateBulkModulus(state.bulkModulusParams))
      MechanicsMode.SHEAR_MODULUS ->
        wrapExtended(ExtendedMechanicsSnapshotBuilder.evaluateShearModulus(state.shearModulusParams))
      MechanicsMode.HOOKES_LAW ->
        wrapExtended(ExtendedMechanicsSnapshotBuilder.evaluateHookesLaw(state.hookesLawParams))
      MechanicsMode.LAGRANGIAN_MECHANICS ->
        wrapExtended(ExtendedMechanicsSnapshotBuilder.evaluateLagrangian(state.lagrangianParams))
      MechanicsMode.HAMILTONIAN_MECHANICS ->
        wrapExtended(ExtendedMechanicsSnapshotBuilder.evaluateHamiltonian(state.hamiltonianParams))
      MechanicsMode.GENERALIZED_COORDINATES ->
        wrapExtended(ExtendedMechanicsSnapshotBuilder.evaluateGeneralizedCoords(state.generalizedCoordsParams))
      MechanicsMode.PRINCIPLE_OF_LEAST_ACTION ->
        wrapExtended(ExtendedMechanicsSnapshotBuilder.evaluateLeastAction(state.leastActionParams))
      MechanicsMode.CONSERVATION_LAWS_SYMMETRIES ->
        wrapExtended(ExtendedMechanicsSnapshotBuilder.evaluateSymmetry(state.symmetryParams))
      MechanicsMode.RIGID_BODY_DYNAMICS ->
        wrapExtended(ExtendedMechanicsSnapshotBuilder.evaluateRigidBody(state.rigidBodyParams))
    }
  }

  fun updateDistance(transform: (DistanceDisplacementParams) -> DistanceDisplacementParams) {
    _uiState.update { state ->
      val next = transform(state.distanceParams)
      state.copy(
        distanceParams = next.copy(
          outDistanceM = next.outDistanceM.coerceIn(0.0, 200.0),
          returnDistanceM = next.returnDistanceM.coerceIn(0.0, 200.0),
          lateralOffsetM = next.lateralOffsetM.coerceIn(-120.0, 120.0),
          durationS = next.durationS.coerceIn(1.0, 60.0),
        ),
      )
    }
  }

  fun updateLinear(transform: (LinearKinematicsParams) -> LinearKinematicsParams) {
    _uiState.update { state ->
      val next = transform(state.linearParams)
      val tMax = next.tMaxS.coerceIn(2.0, 20.0)
      state.copy(
        linearParams = next.copy(
          x0M = next.x0M.coerceIn(-50.0, 50.0),
          v0MPerS = next.v0MPerS.coerceIn(-20.0, 20.0),
          accelMPerS2 = next.accelMPerS2.coerceIn(-10.0, 10.0),
          jerkMPerS3 = next.jerkMPerS3.coerceIn(-2.0, 2.0),
          waveAmpM = next.waveAmpM.coerceIn(0.0, 30.0),
          waveFreqHz = next.waveFreqHz.coerceIn(0.05, 1.0),
          tMaxS = tMax,
          tProbeS = next.tProbeS.coerceIn(0.0, tMax),
        ),
      )
    }
  }

  fun updateFreeFall(transform: (LinearKinematicsParams) -> LinearKinematicsParams) {
    _uiState.update { state ->
      val next = transform(state.freeFallParams)
      val tMax = next.tMaxS.coerceIn(1.5, 12.0)
      state.copy(
        freeFallParams = next.copy(
          x0M = next.x0M.coerceIn(0.0, 80.0),
          v0MPerS = next.v0MPerS.coerceIn(-25.0, 35.0),
          tMaxS = tMax,
          tProbeS = next.tProbeS.coerceIn(0.0, tMax),
        ),
      )
    }
  }

  fun updateRelative(transform: (RelativeMotionParams) -> RelativeMotionParams) {
    _uiState.update { state ->
      val next = transform(state.relativeParams)
      val tMax = next.tMaxS.coerceIn(2.0, 40.0)
      state.copy(
        relativeParams = next.copy(
          bodySpeedMPerS = next.bodySpeedMPerS.coerceIn(0.5, 20.0),
          bodyAngleDeg = next.bodyAngleDeg.coerceIn(0.0, 180.0),
          frameSpeedMPerS = next.frameSpeedMPerS.coerceIn(0.0, 15.0),
          frameAngleDeg = next.frameAngleDeg.coerceIn(-90.0, 90.0),
          riverWidthM = next.riverWidthM.coerceIn(10.0, 150.0),
          tMaxS = tMax,
          tProbeS = next.tProbeS.coerceIn(0.0, tMax),
        ),
      )
    }
  }

  fun updateMultiD(transform: (MultiDKinematicsParams) -> MultiDKinematicsParams) {
    _uiState.update { state ->
      val next = transform(state.multiDParams)
      val tMax = next.tMaxS.coerceIn(2.0, 16.0)
      state.copy(
        multiDParams = next.copy(
          v0XMPerS = next.v0XMPerS.coerceIn(-20.0, 20.0),
          v0YMPerS = next.v0YMPerS.coerceIn(-20.0, 20.0),
          aXMPerS2 = next.aXMPerS2.coerceIn(-8.0, 8.0),
          aYMPerS2 = next.aYMPerS2.coerceIn(-8.0, 8.0),
          helixRadiusM = next.helixRadiusM.coerceIn(1.0, 12.0),
          helixOmegaRadPerS = next.helixOmegaRadPerS.coerceIn(0.2, 4.0),
          helixVzMPerS = next.helixVzMPerS.coerceIn(-6.0, 6.0),
          tMaxS = tMax,
          tProbeS = next.tProbeS.coerceIn(0.0, tMax),
        ),
      )
    }
  }

  fun updateProjectile(
    isHorizontal: Boolean,
    transform: (ProjectileLabParams) -> ProjectileLabParams,
  ) {
    _uiState.update { state ->
      val base = if (isHorizontal) state.horizontalProjectileParams else state.projectileParams
      val next = transform(base)
      val clamped = next.copy(
        launchSpeedMPerS = next.launchSpeedMPerS.coerceIn(2.0, 60.0),
        launchAngleDeg = if (isHorizontal) 0.0 else next.launchAngleDeg.coerceIn(5.0, 85.0),
        launchHeightM = if (isHorizontal) next.launchHeightM.coerceIn(2.0, 100.0) else next.launchHeightM.coerceIn(0.0, 60.0),
        gravityMPerS2 = next.gravityMPerS2.coerceIn(1.0, 25.0),
        massKg = next.massKg.coerceIn(0.2, 20.0),
        quadraticDragCoeffKgPerM = next.quadraticDragCoeffKgPerM.coerceIn(0.0, 0.25),
        tProbeFraction = next.tProbeFraction.coerceIn(0.0, 1.0),
      )
      if (isHorizontal) {
        state.copy(horizontalProjectileParams = clamped)
      } else {
        state.copy(projectileParams = clamped)
      }
    }
  }

  fun updateCircular(transform: (CircularLabParams) -> CircularLabParams) {
    _uiState.update { state ->
      val next = transform(state.circularParams)
      val tMax = next.tMaxS.coerceIn(2.0, 16.0)
      state.copy(
        circularParams = next.copy(
          radiusM = next.radiusM.coerceIn(1.0, 12.0),
          omega0RadPerS = next.omega0RadPerS.coerceIn(-4.0, 4.0),
          alphaRadPerS2 = next.alphaRadPerS2.coerceIn(-2.0, 2.0),
          tMaxS = tMax,
          tProbeS = next.tProbeS.coerceIn(0.0, tMax),
        ),
      )
    }
  }

  fun updatePolar(transform: (PolarLabParams) -> PolarLabParams) {
    _uiState.update { state ->
      val next = transform(state.polarParams)
      val tMax = next.tMaxS.coerceIn(2.0, 12.0)
      state.copy(
        polarParams = next.copy(
          r0M = next.r0M.coerceIn(0.0, 8.0),
          rDotMPerS = next.rDotMPerS.coerceIn(-2.5, 3.0),
          rDDotMPerS2 = next.rDDotMPerS2.coerceIn(-1.5, 1.5),
          thetaDotRadPerS = next.thetaDotRadPerS.coerceIn(-3.0, 3.0),
          thetaDDotRadPerS2 = next.thetaDDotRadPerS2.coerceIn(-1.5, 1.5),
          tMaxS = tMax,
          tProbeS = next.tProbeS.coerceIn(0.0, tMax),
        ),
      )
    }
  }

  /** Updates the active probe fraction `[0, 1]` used by playback and the time scrubber. */
  fun setProbeFraction(mode: MechanicsMode, fraction: Float) {
    val f = fraction.toDouble().coerceIn(0.0, 1.0)
    when (mode) {
      MechanicsMode.DISTANCE_DISPLACEMENT -> Unit
      MechanicsMode.SPEED_VELOCITY,
      MechanicsMode.ACCELERATION,
      MechanicsMode.UNIFORM_MOTION,
      MechanicsMode.NON_UNIFORM_MOTION,
      MechanicsMode.POSITION_TIME_GRAPH,
      MechanicsMode.VELOCITY_TIME_GRAPH,
      MechanicsMode.ACCELERATION_TIME_GRAPH,
      MechanicsMode.EQUATIONS_OF_MOTION,
      -> updateLinear { it.copy(tProbeS = f * it.tMaxS) }

      MechanicsMode.MOTION_1D -> updateFreeFall { it.copy(tProbeS = f * it.tMaxS) }
      MechanicsMode.RELATIVE_MOTION -> updateRelative { it.copy(tProbeS = f * it.tMaxS) }
      MechanicsMode.MOTION_2D,
      MechanicsMode.MOTION_3D,
      -> updateMultiD { it.copy(tProbeS = f * it.tMaxS) }

      MechanicsMode.PROJECTILE_MOTION,
      MechanicsMode.OBLIQUE_PROJECTILE,
      -> updateProjectile(isHorizontal = false) { it.copy(tProbeFraction = f) }

      MechanicsMode.HORIZONTAL_PROJECTILE ->
        updateProjectile(isHorizontal = true) { it.copy(tProbeFraction = f) }

      MechanicsMode.CIRCULAR_MOTION,
      MechanicsMode.UNIFORM_CIRCULAR_MOTION,
      MechanicsMode.NON_UNIFORM_CIRCULAR_MOTION,
      -> updateCircular { it.copy(tProbeS = f * it.tMaxS) }

      MechanicsMode.POLAR_COORDINATES -> updatePolar { it.copy(tProbeS = f * it.tMaxS) }
      MechanicsMode.CENTRIPETAL_FORCE -> updateCentripetal { it.copy(tProbeS = f * it.tMaxS) }
      MechanicsMode.CENTRIFUGAL_FORCE -> updateCentrifugal { it.copy(tProbeS = f * it.tMaxS) }
      MechanicsMode.VARIABLE_FORCES -> updateVariableForce { it.copy(tProbeS = f * it.durationS) }
      MechanicsMode.TERMINAL_VELOCITY -> updateTerminalVelocity { it.copy(tProbeS = f * it.durationS) }
      MechanicsMode.MOTION_UNDER_RESISTANCE -> updateResistanceMotion { it.copy(tProbeS = f * it.durationS) }
      MechanicsMode.CONSERVATION_MECHANICAL_ENERGY -> updateEnergyConservation { it.copy(tProbeS = f * it.durationS) }
      MechanicsMode.IMPULSE -> updateImpulse { it.copy(tProbeS = f * it.durationS) }
      MechanicsMode.ELASTIC_COLLISIONS -> updateElasticCollision { it.copy(tProbeS = f * it.tMaxS) }
      MechanicsMode.INELASTIC_COLLISIONS -> updateInelasticCollision { it.copy(tProbeS = f * it.tMaxS) }
      MechanicsMode.PERFECTLY_INELASTIC_COLLISIONS -> updatePerfectlyInelasticCollision { it.copy(tProbeS = f * it.tMaxS) }
      MechanicsMode.COLLISIONS_2D -> updateCollision2D { it.copy(tProbeS = f * it.tMaxS) }
      MechanicsMode.EXPLOSIONS_RECOIL -> updateRecoil { it.copy(tProbeS = f * it.tMaxS) }
      MechanicsMode.ANGULAR_DISPLACEMENT -> updateAngularDisp { it.copy(tProbeS = f * it.durationS) }
      MechanicsMode.ANGULAR_VELOCITY -> updateAngularVel { it.copy(tProbeS = f * it.durationS) }
      MechanicsMode.ANGULAR_ACCELERATION -> updateAngularAccel { it.copy(tProbeS = f * it.durationS) }
      MechanicsMode.CONSERVATION_ANGULAR_MOMENTUM -> updateAngularConservation { it.copy(tProbeS = f * it.durationS) }
      MechanicsMode.ROLLING_WITHOUT_SLIPPING -> updateRollingIncline { it.copy(tProbeS = f * 3.0) }
      MechanicsMode.ROLLING_WITH_SLIPPING -> updateRollingSlip { it.copy(tProbeS = f * it.durationS) }
      MechanicsMode.GYROSCOPIC_MOTION -> updateGyroscope { it.copy(tProbeS = f * it.durationS) }
      MechanicsMode.PRECESSION_NUTATION -> updateSymmetricTop { it.copy(tProbeS = f * it.durationS) }
      MechanicsMode.COUPLED_MECHANICAL_SYSTEMS -> updateCoupledMass { it.copy(tProbeS = f * it.durationS) }
      MechanicsMode.COUPLED_PENDULUMS -> updateCoupledPendulum { it.copy(tProbeS = f * it.durationS) }
      MechanicsMode.SIMPLE_PENDULUM -> updateSimplePendulum { it.copy(tProbeS = f * it.durationS) }
      MechanicsMode.PHYSICAL_PENDULUM -> updatePhysicalPendulum { it.copy(tProbeS = f * it.durationS) }
      MechanicsMode.COMPOUND_PENDULUM -> updateCompoundPendulum { it.copy(tProbeS = f * it.durationS) }
      MechanicsMode.LAGRANGIAN_MECHANICS -> updateLagrangian { it.copy(tProbeS = f * it.durationS) }
      MechanicsMode.HAMILTONIAN_MECHANICS -> updateHamiltonian { it.copy(tProbeS = f * it.durationS) }
      MechanicsMode.CONSERVATION_LAWS_SYMMETRIES -> updateSymmetry { it.copy(tProbeS = f * it.durationS) }
      MechanicsMode.RIGID_BODY_DYNAMICS -> updateRigidBody { it.copy(tProbeS = f * it.durationS) }
      else -> Unit
    }
  }

  // --- M-B Newtonian Dynamics per-concept updaters ---

  private fun clampNewtonLaws(next: NewtonLawsParams): NewtonLawsParams = next.copy(
    massKg = next.massKg.coerceIn(0.5, 50.0),
    massBKg = next.massBKg.coerceIn(0.5, 50.0),
    appliedForceN = next.appliedForceN.coerceIn(-120.0, 120.0),
    appliedAngleDeg = next.appliedAngleDeg.coerceIn(0.0, 90.0),
    opposingForceN = next.opposingForceN.coerceIn(0.0, 120.0),
    initialVelMPerS = next.initialVelMPerS.coerceIn(-20.0, 20.0),
    gravityMPerS2 = next.gravityMPerS2.coerceIn(0.5, 25.0),
    tMaxS = next.tMaxS.coerceIn(1.0, 20.0),
    tProbeS = next.tProbeS.coerceIn(0.0, next.tMaxS.coerceIn(1.0, 20.0)),
  )

  fun updateFirstLaw(transform: (NewtonLawsParams) -> NewtonLawsParams) {
    _uiState.update { it.copy(firstLawParams = clampNewtonLaws(transform(it.firstLawParams))) }
  }

  fun updateSecondLaw(transform: (NewtonLawsParams) -> NewtonLawsParams) {
    _uiState.update { it.copy(secondLawParams = clampNewtonLaws(transform(it.secondLawParams))) }
  }

  fun updateThirdLaw(transform: (NewtonLawsParams) -> NewtonLawsParams) {
    _uiState.update { it.copy(thirdLawParams = clampNewtonLaws(transform(it.thirdLawParams))) }
  }

  fun updateFbd(transform: (NewtonLawsParams) -> NewtonLawsParams) {
    _uiState.update { it.copy(fbdParams = clampNewtonLaws(transform(it.fbdParams))) }
  }

  private fun clampContactTension(next: ContactTensionParams): ContactTensionParams = next.copy(
    massKg = next.massKg.coerceIn(0.5, 60.0),
    appliedForceN = next.appliedForceN.coerceIn(0.0, 250.0),
    angleDeg = next.angleDeg.coerceIn(5.0, 89.0),
    elevatorAccelMPerS2 = next.elevatorAccelMPerS2.coerceIn(-15.0, 15.0),
    gravityMPerS2 = next.gravityMPerS2.coerceIn(0.5, 25.0),
  )

  fun updateNormalReaction(transform: (ContactTensionParams) -> ContactTensionParams) {
    _uiState.update { it.copy(normalReactionParams = clampContactTension(transform(it.normalReactionParams))) }
  }

  fun updateTension(transform: (ContactTensionParams) -> ContactTensionParams) {
    _uiState.update { it.copy(tensionParams = clampContactTension(transform(it.tensionParams))) }
  }

  private fun clampFrictionIncline(next: FrictionInclineParams): FrictionInclineParams = next.copy(
    massKg = next.massKg.coerceIn(0.5, 50.0),
    muStatic = next.muStatic.coerceIn(0.0, 1.2),
    muKinetic = next.muKinetic.coerceIn(0.0, 1.2),
    rollingCoeff = next.rollingCoeff.coerceIn(0.002, 0.25),
    appliedForceN = next.appliedForceN.coerceIn(-120.0, 120.0),
    initialSpeedMPerS = next.initialSpeedMPerS.coerceIn(-25.0, 25.0),
    inclineAngleDeg = next.inclineAngleDeg.coerceIn(0.0, 89.0),
    gravityMPerS2 = next.gravityMPerS2.coerceIn(0.5, 25.0),
  )

  fun updateStaticFriction(transform: (FrictionInclineParams) -> FrictionInclineParams) {
    _uiState.update { it.copy(staticFrictionParams = clampFrictionIncline(transform(it.staticFrictionParams))) }
  }

  fun updateKineticFriction(transform: (FrictionInclineParams) -> FrictionInclineParams) {
    _uiState.update { it.copy(kineticFrictionParams = clampFrictionIncline(transform(it.kineticFrictionParams))) }
  }

  fun updateRollingFriction(transform: (FrictionInclineParams) -> FrictionInclineParams) {
    _uiState.update {
      val clamped = clampFrictionIncline(transform(it.rollingFrictionParams))
      it.copy(rollingFrictionParams = clamped.copy(initialSpeedMPerS = clamped.initialSpeedMPerS.coerceAtLeast(0.0)))
    }
  }

  fun updateInclinedPlane(transform: (FrictionInclineParams) -> FrictionInclineParams) {
    _uiState.update { it.copy(inclinedPlaneParams = clampFrictionIncline(transform(it.inclinedPlaneParams))) }
  }

  private fun clampConnectedPulley(next: ConnectedPulleyParams): ConnectedPulleyParams = next.copy(
    m1Kg = next.m1Kg.coerceIn(0.5, 40.0),
    m2Kg = next.m2Kg.coerceIn(0.5, 40.0),
    appliedForceN = next.appliedForceN.coerceIn(-120.0, 120.0),
    muStatic = next.muStatic.coerceIn(0.0, 1.0),
    muKinetic = next.muKinetic.coerceIn(0.0, 1.0),
    gravityMPerS2 = next.gravityMPerS2.coerceIn(0.5, 25.0),
  )

  fun updateConnectedBodies(transform: (ConnectedPulleyParams) -> ConnectedPulleyParams) {
    _uiState.update { it.copy(connectedBodiesParams = clampConnectedPulley(transform(it.connectedBodiesParams))) }
  }

  fun updatePulleySystem(transform: (ConnectedPulleyParams) -> ConnectedPulleyParams) {
    _uiState.update { it.copy(pulleySystemParams = clampConnectedPulley(transform(it.pulleySystemParams))) }
  }

  private fun clampFramesForces(next: FramesForcesParams): FramesForcesParams {
    val tMax = next.tMaxS.coerceIn(2.0, 16.0)
    return next.copy(
      massKg = next.massKg.coerceIn(0.5, 40.0),
      radiusM = next.radiusM.coerceIn(1.0, 20.0),
      speedMPerS = next.speedMPerS.coerceIn(0.5, 25.0),
      muAvailable = next.muAvailable.coerceIn(0.05, 1.5),
      frameAccelXMPerS2 = next.frameAccelXMPerS2.coerceIn(-20.0, 20.0),
      frameAccelYMPerS2 = next.frameAccelYMPerS2.coerceIn(-20.0, 20.0),
      omegaZRadPerS = next.omegaZRadPerS.coerceIn(-5.0, 5.0),
      alphaZRadPerS2 = next.alphaZRadPerS2.coerceIn(-3.0, 3.0),
      posXM = next.posXM.coerceIn(-6.0, 6.0),
      posYM = next.posYM.coerceIn(-6.0, 6.0),
      velXMPerS = next.velXMPerS.coerceIn(-6.0, 6.0),
      velYMPerS = next.velYMPerS.coerceIn(-6.0, 6.0),
      gravityMPerS2 = next.gravityMPerS2.coerceIn(0.5, 25.0),
      tMaxS = tMax,
      tProbeS = next.tProbeS.coerceIn(0.0, tMax),
    )
  }

  fun updateCentripetal(transform: (FramesForcesParams) -> FramesForcesParams) {
    _uiState.update { it.copy(centripetalParams = clampFramesForces(transform(it.centripetalParams))) }
  }

  fun updateCentrifugal(transform: (FramesForcesParams) -> FramesForcesParams) {
    _uiState.update { it.copy(centrifugalParams = clampFramesForces(transform(it.centrifugalParams))) }
  }

  fun updateNonInertial(transform: (FramesForcesParams) -> FramesForcesParams) {
    _uiState.update { it.copy(nonInertialParams = clampFramesForces(transform(it.nonInertialParams))) }
  }

  fun updatePseudoForces(transform: (FramesForcesParams) -> FramesForcesParams) {
    _uiState.update { it.copy(pseudoForcesParams = clampFramesForces(transform(it.pseudoForcesParams))) }
  }

  fun updateVariableForce(transform: (VariableForceParams) -> VariableForceParams) {
    _uiState.update { state ->
      val next = transform(state.variableForceParams)
      val duration = next.durationS.coerceIn(2.0, 14.0)
      state.copy(
        variableForceParams = next.copy(
          massKg = next.massKg.coerceIn(0.2, 20.0),
          forceScale = next.forceScale.coerceIn(2.0, 60.0),
          x0M = next.x0M.coerceIn(-3.0, 4.0),
          v0MPerS = next.v0MPerS.coerceIn(-8.0, 8.0),
          decayTauS = next.decayTauS.coerceIn(0.5, 8.0),
          pulseFreqHz = next.pulseFreqHz.coerceIn(0.1, 2.5),
          durationS = duration,
          tProbeS = next.tProbeS.coerceIn(0.0, duration),
        ),
      )
    }
  }

  private fun clampDragParams(next: DragResistanceParams): DragResistanceParams {
    val duration = next.durationS.coerceIn(2.0, 20.0)
    return next.copy(
      massKg = next.massKg.coerceIn(0.2, 40.0),
      linearCoeffNsPerM = next.linearCoeffNsPerM.coerceIn(0.05, 8.0),
      quadraticCoeffKgPerM = next.quadraticCoeffKgPerM.coerceIn(0.005, 1.0),
      speedMPerS = next.speedMPerS.coerceIn(0.0, 45.0),
      v0DownMPerS = next.v0DownMPerS.coerceIn(0.0, 45.0),
      gravityMPerS2 = next.gravityMPerS2.coerceIn(0.5, 25.0),
      durationS = duration,
      tProbeS = next.tProbeS.coerceIn(0.0, duration),
    )
  }

  fun updateDragForces(transform: (DragResistanceParams) -> DragResistanceParams) {
    _uiState.update { it.copy(dragForcesParams = clampDragParams(transform(it.dragForcesParams))) }
  }

  fun updateTerminalVelocity(transform: (DragResistanceParams) -> DragResistanceParams) {
    _uiState.update { it.copy(terminalVelocityParams = clampDragParams(transform(it.terminalVelocityParams))) }
  }

  fun updateResistanceMotion(transform: (DragResistanceParams) -> DragResistanceParams) {
    _uiState.update { it.copy(resistanceMotionParams = clampDragParams(transform(it.resistanceMotionParams))) }
  }

  // --- M-C Work, Energy & Momentum per-concept updaters ---

  fun updateConstantWork(transform: (ConstantWorkParams) -> ConstantWorkParams) {
    _uiState.update { state ->
      val next = transform(state.constantWorkParams)
      state.copy(
        constantWorkParams = next.copy(
          forceMagN = next.forceMagN.coerceIn(0.0, 120.0),
          displacementM = next.displacementM.coerceIn(0.0, 40.0),
          angleDeg = next.angleDeg.coerceIn(0.0, 180.0),
        ),
      )
    }
  }

  fun updateVariableWork(transform: (VariableWorkParams) -> VariableWorkParams) {
    _uiState.update { state ->
      val next = transform(state.variableWorkParams)
      val xStart = next.xStartM.coerceIn(-4.0, 4.0)
      val xEnd = next.xEndM.coerceIn(-4.0, 6.0)
      state.copy(
        variableWorkParams = next.copy(
          scaleN = next.scaleN.coerceIn(1.0, 40.0),
          xStartM = xStart,
          xEndM = xEnd,
          subintervals = next.subintervals.coerceIn(1, 32),
        ),
      )
    }
  }

  fun updateKineticEnergy(transform: (KineticEnergyParams) -> KineticEnergyParams) {
    _uiState.update { state ->
      val next = transform(state.kineticEnergyParams)
      state.copy(
        kineticEnergyParams = next.copy(
          massKg = next.massKg.coerceIn(0.5, 40.0),
          initialSpeedMPerS = next.initialSpeedMPerS.coerceIn(0.0, 30.0),
          finalSpeedMPerS = next.finalSpeedMPerS.coerceIn(0.0, 30.0),
        ),
      )
    }
  }

  fun updatePotentialEnergy(transform: (PotentialEnergyParams) -> PotentialEnergyParams) {
    _uiState.update { state ->
      val next = transform(state.potentialEnergyParams)
      state.copy(
        potentialEnergyParams = next.copy(
          massKg = next.massKg.coerceIn(0.5, 50.0),
          heightM = next.heightM.coerceIn(-15.0, 50.0),
          springKNPerM = next.springKNPerM.coerceIn(5.0, 300.0),
          springXM = next.springXM.coerceIn(-2.5, 2.5),
          orbitRadiusEarthRadii = next.orbitRadiusEarthRadii.coerceIn(1.0, 6.0),
        ),
      )
    }
  }

  fun updateConservativeForces(transform: (ConservativeForcesParams) -> ConservativeForcesParams) {
    _uiState.update { state ->
      val next = transform(state.conservativeForcesParams)
      state.copy(conservativeForcesParams = next.copy(pathBend = next.pathBend.coerceIn(-2.0, 2.0)))
    }
  }

  fun updateDissipativeForces(transform: (DissipativeForcesParams) -> DissipativeForcesParams) {
    _uiState.update { state ->
      val next = transform(state.dissipativeForcesParams)
      state.copy(
        dissipativeForcesParams = next.copy(
          massKg = next.massKg.coerceIn(0.5, 30.0),
          muStatic = next.muStatic.coerceIn(0.0, 1.2),
          muKinetic = next.muKinetic.coerceIn(0.0, 1.2),
          appliedForceN = next.appliedForceN.coerceIn(-100.0, 100.0),
          displacementM = next.displacementM.coerceIn(-20.0, 20.0),
          dragB = next.dragB.coerceIn(0.2, 8.0),
          initialSpeedMPerS = next.initialSpeedMPerS.coerceIn(0.5, 20.0),
          durationS = next.durationS.coerceIn(0.5, 5.0),
          sampleStepS = next.sampleStepS.coerceIn(0.01, 0.25),
        ),
      )
    }
  }

  fun updateWorkEnergyTheorem(transform: (WorkEnergyTheoremParams) -> WorkEnergyTheoremParams) {
    _uiState.update { state ->
      val next = transform(state.workEnergyTheoremParams)
      state.copy(
        workEnergyTheoremParams = next.copy(
          initialKineticJ = next.initialKineticJ.coerceIn(0.0, 200.0),
          finalKineticJ = next.finalKineticJ.coerceIn(0.0, 200.0),
          initialPotentialJ = next.initialPotentialJ.coerceIn(-100.0, 200.0),
          finalPotentialJ = next.finalPotentialJ.coerceIn(-100.0, 200.0),
          nonConservativeWorkJ = next.nonConservativeWorkJ.coerceIn(-150.0, 150.0),
          toleranceJ = next.toleranceJ.coerceIn(0.01, 10.0),
        ),
      )
    }
  }

  fun updateEnergyConservation(transform: (EnergyConservationParams) -> EnergyConservationParams) {
    _uiState.update { state ->
      val next = transform(state.energyConservationParams)
      val dur = next.durationS.coerceIn(2.0, 15.0)
      state.copy(
        energyConservationParams = next.copy(
          massKg = next.massKg.coerceIn(0.5, 20.0),
          springKNPerM = next.springKNPerM.coerceIn(1.0, 40.0),
          amplitudeM = next.amplitudeM.coerceIn(0.2, 4.0),
          durationS = dur,
          symplecticSteps = next.symplecticSteps.coerceIn(20, 400),
          tProbeS = next.tProbeS.coerceIn(0.0, dur),
        ),
      )
    }
  }

  fun updatePower(transform: (PowerParams) -> PowerParams) {
    _uiState.update { state ->
      val next = transform(state.powerParams)
      state.copy(
        powerParams = next.copy(
          forceN = next.forceN.coerceIn(0.0, 120.0),
          velocityMPerS = next.velocityMPerS.coerceIn(0.0, 30.0),
          angleDeg = next.angleDeg.coerceIn(0.0, 180.0),
          workJ = next.workJ.coerceIn(-1000.0, 2000.0),
          durationS = next.durationS.coerceIn(0.5, 30.0),
          usefulOutputJ = next.usefulOutputJ.coerceIn(-300.0, 1200.0),
          totalInputJ = next.totalInputJ.coerceIn(50.0, 1200.0),
        ),
      )
    }
  }

  fun updateLinearMomentum(transform: (LinearMomentumParams) -> LinearMomentumParams) {
    _uiState.update { state ->
      val next = transform(state.linearMomentumParams)
      state.copy(
        linearMomentumParams = next.copy(
          m1Kg = next.m1Kg.coerceIn(0.5, 25.0),
          v1XMPerS = next.v1XMPerS.coerceIn(-10.0, 10.0),
          v1YMPerS = next.v1YMPerS.coerceIn(-10.0, 10.0),
          m2Kg = next.m2Kg.coerceIn(0.5, 25.0),
          v2XMPerS = next.v2XMPerS.coerceIn(-10.0, 10.0),
          v2YMPerS = next.v2YMPerS.coerceIn(-10.0, 10.0),
        ),
      )
    }
  }

  fun updateImpulse(transform: (ImpulseParams) -> ImpulseParams) {
    _uiState.update { state ->
      val next = transform(state.impulseParams)
      val dur = next.durationS.coerceIn(0.5, 6.0)
      state.copy(
        impulseParams = next.copy(
          forceAmpN = next.forceAmpN.coerceIn(-40.0, 40.0),
          durationS = dur,
          frequencyHz = next.frequencyHz.coerceIn(0.25, 3.0),
          tProbeS = next.tProbeS.coerceIn(0.0, dur),
        ),
      )
    }
  }

  fun updateMomentumBalance(transform: (MomentumBalanceParams) -> MomentumBalanceParams) {
    _uiState.update { state ->
      val next = transform(state.momentumBalanceParams)
      state.copy(
        momentumBalanceParams = next.copy(
          initialPx = next.initialPx.coerceIn(-20.0, 20.0),
          initialPy = next.initialPy.coerceIn(-20.0, 20.0),
          externalJx = next.externalJx.coerceIn(-20.0, 20.0),
          externalJy = next.externalJy.coerceIn(-20.0, 20.0),
          finalPx = next.finalPx.coerceIn(-30.0, 30.0),
          finalPy = next.finalPy.coerceIn(-30.0, 30.0),
          tolerance = next.tolerance.coerceIn(0.01, 5.0),
        ),
      )
    }
  }

  private fun clampCollision(next: CollisionLabParams, fixedRestitution: Double?): CollisionLabParams {
    val tMax = next.tMaxS.coerceIn(2.0, 8.0)
    return next.copy(
      m1Kg = next.m1Kg.coerceIn(0.5, 25.0),
      v1BeforeMPerS = next.v1BeforeMPerS.coerceIn(-12.0, 12.0),
      m2Kg = next.m2Kg.coerceIn(0.5, 25.0),
      v2BeforeMPerS = next.v2BeforeMPerS.coerceIn(-12.0, 12.0),
      restitution = fixedRestitution ?: next.restitution.coerceIn(0.05, 0.95),
      tMaxS = tMax,
      tProbeS = next.tProbeS.coerceIn(0.0, tMax),
    )
  }

  fun updateElasticCollision(transform: (CollisionLabParams) -> CollisionLabParams) {
    _uiState.update { it.copy(elasticCollisionParams = clampCollision(transform(it.elasticCollisionParams), 1.0)) }
  }

  fun updateInelasticCollision(transform: (CollisionLabParams) -> CollisionLabParams) {
    _uiState.update { it.copy(inelasticCollisionParams = clampCollision(transform(it.inelasticCollisionParams), null)) }
  }

  fun updatePerfectlyInelasticCollision(transform: (CollisionLabParams) -> CollisionLabParams) {
    _uiState.update { it.copy(perfectlyInelasticCollisionParams = clampCollision(transform(it.perfectlyInelasticCollisionParams), 0.0)) }
  }

  // --- M56–M58 & M-D Rotational Mechanics per-concept updaters ---

  fun updateCollision2D(transform: (Collision2DParams) -> Collision2DParams) {
    _uiState.update { state ->
      val n = transform(state.collision2DParams)
      val r1 = n.radius1M.coerceIn(0.2, 1.2)
      val r2 = n.radius2M.coerceIn(0.2, 1.2)
      val maxB = (r1 + r2 - 0.05).coerceAtLeast(0.05)
      val tMax = n.tMaxS.coerceIn(1.5, 6.0)
      state.copy(
        collision2DParams = n.copy(
          m1Kg = n.m1Kg.coerceIn(0.5, 20.0),
          v1SpeedMPerS = n.v1SpeedMPerS.coerceIn(0.5, 12.0),
          radius1M = r1,
          m2Kg = n.m2Kg.coerceIn(0.5, 20.0),
          v2XMPerS = n.v2XMPerS.coerceIn(-6.0, 6.0),
          v2YMPerS = n.v2YMPerS.coerceIn(-6.0, 6.0),
          radius2M = r2,
          impactParameterM = n.impactParameterM.coerceIn(-maxB, maxB),
          restitution = n.restitution.coerceIn(0.0, 1.0),
          tMaxS = tMax,
          tProbeS = n.tProbeS.coerceIn(0.0, tMax),
        ),
      )
    }
  }

  fun updateRecoil(transform: (RecoilParams) -> RecoilParams) {
    _uiState.update { state ->
      val n = transform(state.recoilParams)
      val tMax = n.tMaxS.coerceIn(1.5, 6.0)
      state.copy(
        recoilParams = n.copy(
          m1Kg = n.m1Kg.coerceIn(0.5, 20.0),
          m2Kg = n.m2Kg.coerceIn(0.5, 20.0),
          releasedEnergyJ = n.releasedEnergyJ.coerceIn(0.0, 120.0),
          angleDeg = n.angleDeg.coerceIn(-90.0, 90.0),
          parentVxMPerS = n.parentVxMPerS.coerceIn(-6.0, 6.0),
          parentVyMPerS = n.parentVyMPerS.coerceIn(-4.0, 4.0),
          tMaxS = tMax,
          tProbeS = n.tProbeS.coerceIn(0.0, tMax),
        ),
      )
    }
  }

  fun updateCentreOfMass(transform: (CentreOfMassParams) -> CentreOfMassParams) {
    _uiState.update { state ->
      val n = transform(state.centreOfMassParams)
      state.copy(
        centreOfMassParams = n.copy(
          m1Kg = n.m1Kg.coerceIn(0.5, 15.0),
          x1M = n.x1M.coerceIn(-4.0, 4.0),
          y1M = n.y1M.coerceIn(-3.0, 3.0),
          m2Kg = n.m2Kg.coerceIn(0.5, 15.0),
          x2M = n.x2M.coerceIn(-4.0, 4.0),
          y2M = n.y2M.coerceIn(-3.0, 3.0),
          m3Kg = n.m3Kg.coerceIn(0.5, 15.0),
          x3M = n.x3M.coerceIn(-4.0, 4.0),
          y3M = n.y3M.coerceIn(-3.0, 3.0),
          extForceXN = n.extForceXN.coerceIn(-40.0, 40.0),
        ),
      )
    }
  }

  private fun clampAngular(n: AngularKinematicsParams): AngularKinematicsParams {
    val dur = n.durationS.coerceIn(1.0, 12.0)
    return n.copy(
      initialThetaDeg = n.initialThetaDeg.coerceIn(-180.0, 180.0),
      initialOmegaRadPerS = n.initialOmegaRadPerS.coerceIn(-6.0, 6.0),
      alphaRadPerS2 = n.alphaRadPerS2.coerceIn(-4.0, 4.0),
      radiusM = n.radiusM.coerceIn(0.4, 3.0),
      durationS = dur,
      tProbeS = n.tProbeS.coerceIn(0.0, dur),
    )
  }

  fun updateAngularDisp(transform: (AngularKinematicsParams) -> AngularKinematicsParams) {
    _uiState.update { it.copy(angularDispParams = clampAngular(transform(it.angularDispParams))) }
  }

  fun updateAngularVel(transform: (AngularKinematicsParams) -> AngularKinematicsParams) {
    _uiState.update { it.copy(angularVelParams = clampAngular(transform(it.angularVelParams))) }
  }

  fun updateAngularAccel(transform: (AngularKinematicsParams) -> AngularKinematicsParams) {
    _uiState.update { it.copy(angularAccelParams = clampAngular(transform(it.angularAccelParams))) }
  }

  fun updateTorque(transform: (TorqueLabParams) -> TorqueLabParams) {
    _uiState.update { state ->
      val n = transform(state.torqueParams)
      state.copy(
        torqueParams = n.copy(
          leverArmM = n.leverArmM.coerceIn(0.3, 4.0),
          forceN = n.forceN.coerceIn(0.0, 80.0),
          angleDeg = n.angleDeg.coerceIn(0.0, 180.0),
          impulseDurationS = n.impulseDurationS.coerceIn(0.1, 4.0),
        ),
      )
    }
  }

  private fun clampInertia(n: InertiaLabParams): InertiaLabParams = n.copy(
    massKg = n.massKg.coerceIn(0.5, 25.0),
    radiusM = n.radiusM.coerceIn(0.2, 2.0),
    innerRadiusM = n.innerRadiusM.coerceIn(0.0, (n.radiusM - 0.05).coerceAtLeast(0.0)),
    lengthM = n.lengthM.coerceIn(0.3, 4.0),
    widthM = n.widthM.coerceIn(0.3, 3.0),
    heightM = n.heightM.coerceIn(0.2, 3.0),
  )

  fun updateInertia(transform: (InertiaLabParams) -> InertiaLabParams) {
    _uiState.update { it.copy(inertiaParams = clampInertia(transform(it.inertiaParams))) }
  }

  fun updateGyration(transform: (InertiaLabParams) -> InertiaLabParams) {
    _uiState.update { it.copy(gyrationParams = clampInertia(transform(it.gyrationParams))) }
  }

  fun updateAngularMomentum(transform: (AngularMomentumParams) -> AngularMomentumParams) {
    _uiState.update { state ->
      val n = transform(state.angularMomentumParams)
      state.copy(
        angularMomentumParams = n.copy(
          massKg = n.massKg.coerceIn(0.5, 20.0),
          radiusM = n.radiusM.coerceIn(0.3, 3.5),
          speedMPerS = n.speedMPerS.coerceIn(0.0, 10.0),
          angleDeg = n.angleDeg.coerceIn(0.0, 180.0),
          omegaZRadPerS = n.omegaZRadPerS.coerceIn(-10.0, 10.0),
        ),
      )
    }
  }

  fun updateAngularConservation(transform: (AngularMomentumConservationParams) -> AngularMomentumConservationParams) {
    _uiState.update { state ->
      val n = transform(state.angularConservationParams)
      val dur = n.durationS.coerceIn(1.0, 6.0)
      state.copy(
        angularConservationParams = n.copy(
          massKg = n.massKg.coerceIn(0.5, 15.0),
          omegaX = n.omegaX.coerceIn(-4.0, 4.0),
          omegaY = n.omegaY.coerceIn(-4.0, 4.0),
          omegaZ = n.omegaZ.coerceIn(-4.0, 4.0),
          durationS = dur,
          tProbeS = n.tProbeS.coerceIn(0.0, dur),
        ),
      )
    }
  }

  fun updateRotationalEnergy(transform: (RotationalEnergyParams) -> RotationalEnergyParams) {
    _uiState.update { state ->
      val n = transform(state.rotationalEnergyParams)
      state.copy(
        rotationalEnergyParams = n.copy(
          massKg = n.massKg.coerceIn(0.5, 20.0),
          radiusM = n.radiusM.coerceIn(0.2, 2.0),
          omegaRadPerS = n.omegaRadPerS.coerceIn(0.0, 16.0),
          comSpeedMPerS = n.comSpeedMPerS.coerceIn(0.0, 12.0),
        ),
      )
    }
  }

  fun updateRotationalWorkPower(transform: (RotationalWorkPowerParams) -> RotationalWorkPowerParams) {
    _uiState.update { state ->
      val n = transform(state.rotationalWorkPowerParams)
      state.copy(
        rotationalWorkPowerParams = n.copy(
          torqueNm = n.torqueNm.coerceIn(-30.0, 30.0),
          deltaThetaRad = n.deltaThetaRad.coerceIn(0.2, 2.0 * PI),
          omegaRadPerS = n.omegaRadPerS.coerceIn(-12.0, 12.0),
          durationS = n.durationS.coerceIn(0.5, 10.0),
        ),
      )
    }
  }

  fun updateRollingIncline(transform: (RollingInclineParams) -> RollingInclineParams) {
    _uiState.update { state ->
      val n = transform(state.rollingInclineParams)
      state.copy(
        rollingInclineParams = n.copy(
          massKg = n.massKg.coerceIn(0.5, 20.0),
          radiusM = n.radiusM.coerceIn(0.15, 1.2),
          angleDeg = n.angleDeg.coerceIn(5.0, 60.0),
          muStatic = n.muStatic.coerceIn(0.02, 1.0),
          travelDistanceM = n.travelDistanceM.coerceIn(1.0, 10.0),
          tProbeS = n.tProbeS.coerceIn(0.0, 4.0),
        ),
      )
    }
  }

  fun updateRollingSlip(transform: (RollingSlipParams) -> RollingSlipParams) {
    _uiState.update { state ->
      val n = transform(state.rollingSlipParams)
      val dur = n.durationS.coerceIn(0.8, 5.0)
      val muS = n.muStatic.coerceIn(0.04, 1.0)
      val muK = n.muKinetic.coerceIn(0.02, muS)
      state.copy(
        rollingSlipParams = n.copy(
          massKg = n.massKg.coerceIn(0.5, 20.0),
          radiusM = n.radiusM.coerceIn(0.15, 1.0),
          angleDeg = n.angleDeg.coerceIn(5.0, 60.0),
          muStatic = muS,
          muKinetic = muK,
          v0MPerS = n.v0MPerS.coerceIn(1.0, 12.0),
          omega0RadPerS = n.omega0RadPerS.coerceIn(-8.0, 8.0),
          durationS = dur,
          tProbeS = n.tProbeS.coerceIn(0.0, dur),
        ),
      )
    }
  }

  fun updateEquilibrium(transform: (RotationalEquilibriumParams) -> RotationalEquilibriumParams) {
    _uiState.update { state ->
      val n = transform(state.equilibriumParams)
      val len = n.beamLengthM.coerceIn(2.0, 10.0)
      state.copy(
        equilibriumParams = n.copy(
          beamLengthM = len,
          load1PosM = n.load1PosM.coerceIn(0.2, len - 0.2),
          load1N = n.load1N.coerceIn(0.0, 300.0),
          load2PosM = n.load2PosM.coerceIn(0.2, len - 0.2),
          load2N = n.load2N.coerceIn(0.0, 300.0),
          torqueArmM = n.torqueArmM.coerceIn(0.5, 4.0),
          leftForceN = n.leftForceN.coerceIn(0.0, 120.0),
          rightForceN = n.rightForceN.coerceIn(0.0, 120.0),
        ),
      )
    }
  }

  fun updateParallelAxis(transform: (ParallelAxisParams) -> ParallelAxisParams) {
    _uiState.update { state ->
      val n = transform(state.parallelAxisParams)
      state.copy(
        parallelAxisParams = n.copy(
          massKg = n.massKg.coerceIn(0.5, 20.0),
          radiusM = n.radiusM.coerceIn(0.2, 1.8),
          lengthM = n.lengthM.coerceIn(0.5, 4.0),
          shiftXM = n.shiftXM.coerceIn(-2.0, 2.0),
          shiftYM = n.shiftYM.coerceIn(-2.0, 2.0),
        ),
      )
    }
  }

  fun updatePerpendicularAxis(transform: (PerpendicularAxisParams) -> PerpendicularAxisParams) {
    _uiState.update { state ->
      val n = transform(state.perpendicularAxisParams)
      state.copy(
        perpendicularAxisParams = n.copy(
          massKg = n.massKg.coerceIn(0.5, 20.0),
          radiusM = n.radiusM.coerceIn(0.2, 2.0),
          lengthM = n.lengthM.coerceIn(0.4, 3.0),
          widthM = n.widthM.coerceIn(0.4, 3.0),
        ),
      )
    }
  }

  fun updateGyroscope(transform: (GyroscopeParams) -> GyroscopeParams) {
    _uiState.update { state ->
      val n = transform(state.gyroscopeParams)
      val dur = n.durationS.coerceIn(1.0, 8.0)
      state.copy(
        gyroscopeParams = n.copy(
          spinInertiaKgM2 = n.spinInertiaKgM2.coerceIn(0.01, 0.3),
          transverseInertiaKgM2 = n.transverseInertiaKgM2.coerceIn(0.01, 0.4),
          spinRateRadPerS = n.spinRateRadPerS.coerceIn(2.0, 180.0),
          torqueNm = n.torqueNm.coerceIn(0.0, 8.0),
          durationS = dur,
          tProbeS = n.tProbeS.coerceIn(0.0, dur),
        ),
      )
    }
  }

  fun updateSymmetricTop(transform: (SymmetricTopParams) -> SymmetricTopParams) {
    _uiState.update { state ->
      val n = transform(state.symmetricTopParams)
      val dur = n.durationS.coerceIn(0.8, 5.0)
      state.copy(
        symmetricTopParams = n.copy(
          massKg = n.massKg.coerceIn(0.1, 3.0),
          pivotToComM = n.pivotToComM.coerceIn(0.04, 0.4),
          transverseI1KgM2 = n.transverseI1KgM2.coerceIn(0.002, 0.08),
          spinI3KgM2 = n.spinI3KgM2.coerceIn(0.001, 0.05),
          initialThetaDeg = n.initialThetaDeg.coerceIn(10.0, 130.0),
          initialSpinOmega3 = n.initialSpinOmega3.coerceIn(8.0, 140.0),
          initialPhiDot = n.initialPhiDot.coerceIn(-4.0, 4.0),
          durationS = dur,
          tProbeS = n.tProbeS.coerceIn(0.0, dur),
        ),
      )
    }
  }

  // --- M-E Advanced Classical Mechanics (M76–M92) per-concept updaters ---

  fun updateCoupledMass(transform: (CoupledMassParams) -> CoupledMassParams) {
    _uiState.update { state ->
      val n = transform(state.coupledMassParams)
      val dur = n.durationS.coerceIn(2.0, 20.0)
      state.copy(
        coupledMassParams = n.copy(
          m1Kg = n.m1Kg.coerceIn(0.4, 4.0),
          m2Kg = n.m2Kg.coerceIn(0.4, 4.0),
          k1NPerM = n.k1NPerM.coerceIn(2.0, 40.0),
          kCouplingNPerM = n.kCouplingNPerM.coerceIn(0.0, 20.0),
          k3NPerM = n.k3NPerM.coerceIn(2.0, 40.0),
          x1InitM = n.x1InitM.coerceIn(-1.0, 1.0),
          x2InitM = n.x2InitM.coerceIn(-1.0, 1.0),
          durationS = dur,
          tProbeS = n.tProbeS.coerceIn(0.0, dur),
        ),
      )
    }
  }

  fun updateCoupledPendulum(transform: (CoupledPendulumParams) -> CoupledPendulumParams) {
    _uiState.update { state ->
      val n = transform(state.coupledPendulumParams)
      val dur = n.durationS.coerceIn(2.0, 20.0)
      state.copy(
        coupledPendulumParams = n.copy(
          m1Kg = n.m1Kg.coerceIn(0.3, 5.0),
          m2Kg = n.m2Kg.coerceIn(0.3, 5.0),
          l1M = n.l1M.coerceIn(0.5, 2.5),
          l2M = n.l2M.coerceIn(0.5, 2.5),
          couplingK = n.couplingK.coerceIn(0.0, 12.0),
          theta1Deg = n.theta1Deg.coerceIn(-25.0, 25.0),
          theta2Deg = n.theta2Deg.coerceIn(-25.0, 25.0),
          durationS = dur,
          tProbeS = n.tProbeS.coerceIn(0.0, dur),
        ),
      )
    }
  }

  fun updateSimplePendulum(transform: (SimplePendulumParams) -> SimplePendulumParams) {
    _uiState.update { state ->
      val n = transform(state.simplePendulumParams)
      val dur = n.durationS.coerceIn(2.0, 15.0)
      state.copy(
        simplePendulumParams = n.copy(
          lengthM = n.lengthM.coerceIn(0.3, 4.0),
          massKg = n.massKg.coerceIn(0.2, 10.0),
          gravityMps2 = n.gravityMps2.coerceIn(1.6, 25.0),
          initialAngleDeg = n.initialAngleDeg.coerceIn(5.0, 160.0),
          durationS = dur,
          tProbeS = n.tProbeS.coerceIn(0.0, dur),
        ),
      )
    }
  }

  private fun clampPhysicalPendulum(n: PhysicalPendulumParams): PhysicalPendulumParams {
    val dur = n.durationS.coerceIn(2.0, 15.0)
    return n.copy(
      massKg = n.massKg.coerceIn(0.3, 10.0),
      dimensionM = n.dimensionM.coerceIn(0.5, 3.0),
      comOffsetFrac = n.comOffsetFrac.coerceIn(0.1, 0.5),
      initialAngleDeg = n.initialAngleDeg.coerceIn(5.0, 140.0),
      durationS = dur,
      tProbeS = n.tProbeS.coerceIn(0.0, dur),
    )
  }

  fun updatePhysicalPendulum(transform: (PhysicalPendulumParams) -> PhysicalPendulumParams) {
    _uiState.update { it.copy(physicalPendulumParams = clampPhysicalPendulum(transform(it.physicalPendulumParams))) }
  }

  fun updateCompoundPendulum(transform: (PhysicalPendulumParams) -> PhysicalPendulumParams) {
    _uiState.update { it.copy(compoundPendulumParams = clampPhysicalPendulum(transform(it.compoundPendulumParams))) }
  }

  fun updateElasticity(transform: (ElasticDeformationParams) -> ElasticDeformationParams) {
    _uiState.update { state ->
      val n = transform(state.elasticDeformationParams)
      state.copy(
        elasticDeformationParams = n.copy(
          youngGPa = n.youngGPa.coerceIn(10.0, 400.0),
          poissonRatio = n.poissonRatio.coerceIn(-0.5, 0.48),
          lengthM = n.lengthM.coerceIn(0.5, 6.0),
          widthCm = n.widthCm.coerceIn(1.0, 20.0),
          heightCm = n.heightCm.coerceIn(1.0, 25.0),
          loadKN = n.loadKN.coerceIn(1.0, 50.0),
          deltaTK = n.deltaTK.coerceIn(-40.0, 120.0),
        ),
      )
    }
  }

  fun updateStressStrain(transform: (StressStrainParams) -> StressStrainParams) {
    _uiState.update { state ->
      val n = transform(state.stressStrainParams)
      state.copy(
        stressStrainParams = n.copy(
          youngGPa = n.youngGPa.coerceIn(10.0, 400.0),
          poissonRatio = n.poissonRatio.coerceIn(-0.5, 0.48),
          sxxMPa = n.sxxMPa.coerceIn(-200.0, 300.0),
          syyMPa = n.syyMPa.coerceIn(-200.0, 300.0),
          szzMPa = n.szzMPa.coerceIn(-200.0, 300.0),
          sxyMPa = n.sxyMPa.coerceIn(-150.0, 150.0),
        ),
      )
    }
  }

  fun updateYoungsModulus(transform: (YoungsModulusParams) -> YoungsModulusParams) {
    _uiState.update { state ->
      val n = transform(state.youngsModulusParams)
      state.copy(
        youngsModulusParams = n.copy(
          youngGPa = n.youngGPa.coerceIn(10.0, 400.0),
          poissonRatio = n.poissonRatio.coerceIn(-0.5, 0.48),
          lengthM = n.lengthM.coerceIn(0.3, 5.0),
          areaCm2 = n.areaCm2.coerceIn(0.5, 10.0),
          forceKN = n.forceKN.coerceIn(-80.0, 120.0),
        ),
      )
    }
  }

  fun updateBulkModulus(transform: (BulkModulusParams) -> BulkModulusParams) {
    _uiState.update { state ->
      val n = transform(state.bulkModulusParams)
      state.copy(
        bulkModulusParams = n.copy(
          youngGPa = n.youngGPa.coerceIn(10.0, 400.0),
          poissonRatio = n.poissonRatio.coerceIn(-0.5, 0.48),
          volumeL = n.volumeL.coerceIn(1.0, 50.0),
          deltaPMPa = n.deltaPMPa.coerceIn(1.0, 200.0),
        ),
      )
    }
  }

  fun updateShearModulus(transform: (ShearModulusParams) -> ShearModulusParams) {
    _uiState.update { state ->
      val n = transform(state.shearModulusParams)
      val ro = n.outerRadiusCm.coerceIn(1.5, 8.0)
      val ri = n.innerRadiusCm.coerceIn(0.0, (ro - 0.3).coerceAtLeast(0.0))
      state.copy(
        shearModulusParams = n.copy(
          youngGPa = n.youngGPa.coerceIn(20.0, 400.0),
          poissonRatio = n.poissonRatio.coerceIn(-0.5, 0.48),
          outerRadiusCm = ro,
          innerRadiusCm = ri,
          lengthM = n.lengthM.coerceIn(0.3, 4.0),
          torqueNm = n.torqueNm.coerceIn(-800.0, 800.0),
        ),
      )
    }
  }

  fun updateHookesLaw(transform: (HookesLawParams) -> HookesLawParams) {
    _uiState.update { state ->
      val n = transform(state.hookesLawParams)
      state.copy(
        hookesLawParams = n.copy(
          youngGPa = n.youngGPa.coerceIn(20.0, 400.0),
          poissonRatio = n.poissonRatio.coerceIn(-0.5, 0.48),
          exxMilli = n.exxMilli.coerceIn(-3.0, 3.0),
          eyyMilli = n.eyyMilli.coerceIn(-3.0, 3.0),
          ezzMilli = n.ezzMilli.coerceIn(-3.0, 3.0),
          gammaXYMilli = n.gammaXYMilli.coerceIn(-3.0, 3.0),
        ),
      )
    }
  }

  fun updateLagrangian(transform: (LagrangianLabParams) -> LagrangianLabParams) {
    _uiState.update { state ->
      val n = transform(state.lagrangianParams)
      val dur = n.durationS.coerceIn(2.0, 12.0)
      state.copy(
        lagrangianParams = n.copy(
          massKg = n.massKg.coerceIn(0.4, 5.0),
          lengthOrK = n.lengthOrK.coerceIn(0.5, 8.0),
          initialQ = n.initialQ.coerceIn(-1.5, 1.5),
          initialQDot = n.initialQDot.coerceIn(-3.0, 3.0),
          durationS = dur,
          tProbeS = n.tProbeS.coerceIn(0.0, dur),
        ),
      )
    }
  }

  fun updateHamiltonian(transform: (HamiltonianLabParams) -> HamiltonianLabParams) {
    _uiState.update { state ->
      val n = transform(state.hamiltonianParams)
      val dur = n.durationS.coerceIn(2.0, 12.0)
      state.copy(
        hamiltonianParams = n.copy(
          massKg = n.massKg.coerceIn(0.4, 5.0),
          stiffnessOrL = n.stiffnessOrL.coerceIn(0.5, 12.0),
          q0 = n.q0.coerceIn(-1.8, 1.8),
          p0 = n.p0.coerceIn(-2.5, 2.5),
          durationS = dur,
          tProbeS = n.tProbeS.coerceIn(0.0, dur),
        ),
      )
    }
  }

  fun updateGeneralizedCoords(transform: (GeneralizedCoordsParams) -> GeneralizedCoordsParams) {
    _uiState.update { state ->
      val n = transform(state.generalizedCoordsParams)
      state.copy(
        generalizedCoordsParams = n.copy(
          massKg = n.massKg.coerceIn(0.5, 10.0),
          radiusM = n.radiusM.coerceIn(0.4, 4.0),
          phiDeg = n.phiDeg.coerceIn(0.0, 360.0),
          atwoodM1Kg = n.atwoodM1Kg.coerceIn(0.5, 8.0),
          atwoodM2Kg = n.atwoodM2Kg.coerceIn(0.5, 8.0),
        ),
      )
    }
  }

  fun updateLeastAction(transform: (LeastActionParams) -> LeastActionParams) {
    _uiState.update { state ->
      val n = transform(state.leastActionParams)
      state.copy(
        leastActionParams = n.copy(
          massKg = n.massKg.coerceIn(0.4, 5.0),
          gOrK = n.gOrK.coerceIn(1.0, 20.0),
          durationS = n.durationS.coerceIn(0.8, 5.0),
          epsilon = n.epsilon.coerceIn(0.01, 0.3),
          harmonicK = n.harmonicK.coerceIn(1, 4),
        ),
      )
    }
  }

  fun updateSymmetry(transform: (SymmetryLabParams) -> SymmetryLabParams) {
    _uiState.update { state ->
      val n = transform(state.symmetryParams)
      val dur = n.durationS.coerceIn(2.0, 12.0)
      state.copy(
        symmetryParams = n.copy(
          massKg = n.massKg.coerceIn(0.5, 6.0),
          r0M = n.r0M.coerceIn(0.8, 3.5),
          vPhi0MPerS = n.vPhi0MPerS.coerceIn(0.8, 3.5),
          centralKappa = n.centralKappa.coerceIn(1.0, 10.0),
          durationS = dur,
          tProbeS = n.tProbeS.coerceIn(0.0, dur),
        ),
      )
    }
  }

  fun updateRigidBody(transform: (RigidBodyDynamicsParams) -> RigidBodyDynamicsParams) {
    _uiState.update { state ->
      val n = transform(state.rigidBodyParams)
      val dur = n.durationS.coerceIn(1.5, 8.0)
      state.copy(
        rigidBodyParams = n.copy(
          massKg = n.massKg.coerceIn(0.5, 10.0),
          dimX = n.dimX.coerceIn(0.3, 3.0),
          dimY = n.dimY.coerceIn(0.3, 3.0),
          dimZ = n.dimZ.coerceIn(0.3, 3.0),
          omegaX = n.omegaX.coerceIn(-4.0, 4.0),
          omegaY = n.omegaY.coerceIn(-4.0, 4.0),
          omegaZ = n.omegaZ.coerceIn(-4.0, 4.0),
          torqueZNm = n.torqueZNm.coerceIn(-3.0, 3.0),
          durationS = dur,
          tProbeS = n.tProbeS.coerceIn(0.0, dur),
        ),
      )
    }
  }

  fun applyEfficiencyPreset(preset: EfficiencyPreset) {
    when (preset) {
      EfficiencyPreset.CONVENTIONAL -> updatePower { it.copy(usefulOutputJ = 450.0, totalInputJ = 600.0) }
      EfficiencyPreset.IDEAL -> updatePower { it.copy(usefulOutputJ = 600.0, totalInputJ = 600.0) }
      EfficiencyPreset.NEGATIVE -> updatePower { it.copy(usefulOutputJ = -90.0, totalInputJ = 600.0) }
      EfficiencyPreset.OVER_UNITY -> updatePower { it.copy(usefulOutputJ = 810.0, totalInputJ = 600.0) }
    }
  }

  fun applyDynamicsPreset(mode: MechanicsMode, preset: DynamicsPreset) {
    when (mode) {
      MechanicsMode.NEWTON_FIRST_LAW -> when (preset) {
        DynamicsPreset.STATIC_EQ -> updateFirstLaw { it.copy(appliedForceN = 15.0, opposingForceN = 15.0, initialVelMPerS = 0.0) }
        DynamicsPreset.DYNAMIC_EQ -> updateFirstLaw { it.copy(appliedForceN = 15.0, opposingForceN = 15.0, initialVelMPerS = 4.0) }
        DynamicsPreset.UNBALANCED -> updateFirstLaw { it.copy(appliedForceN = 30.0, opposingForceN = 10.0, initialVelMPerS = 0.0) }
        else -> Unit
      }
      MechanicsMode.CONNECTED_BODIES -> when (preset) {
        DynamicsPreset.PULL_POSITIVE -> updateConnectedBodies { it.copy(appliedForceN = 35.0) }
        DynamicsPreset.PUSH_NEGATIVE -> updateConnectedBodies { it.copy(appliedForceN = -35.0) }
        DynamicsPreset.LOCKED_STATIC -> updateConnectedBodies { it.copy(appliedForceN = 12.0, muStatic = 0.35, muKinetic = 0.25) }
        else -> Unit
      }
      MechanicsMode.NON_INERTIAL_FRAMES -> when (preset) {
        DynamicsPreset.HORIZONTAL_ACCEL -> updateNonInertial { it.copy(frameAccelXMPerS2 = 3.0, frameAccelYMPerS2 = 0.0) }
        DynamicsPreset.FREE_FALL_FRAME -> updateNonInertial { it.copy(frameAccelXMPerS2 = 0.0, frameAccelYMPerS2 = -it.gravityMPerS2) }
        DynamicsPreset.INVERTED_GRAVITY -> updateNonInertial { it.copy(frameAccelXMPerS2 = 3.0, frameAccelYMPerS2 = -15.0) }
        else -> Unit
      }
      MechanicsMode.MOTION_UNDER_RESISTANCE -> when (preset) {
        DynamicsPreset.FAST_LAUNCH -> updateResistanceMotion { it.copy(v0DownMPerS = 30.0) }
        DynamicsPreset.DROP_FROM_REST -> updateResistanceMotion { it.copy(v0DownMPerS = 0.0) }
        else -> Unit
      }
      else -> Unit
    }
  }

  fun applyPreset(mode: MechanicsMode, preset: MechanicsPreset) {
    when (preset) {
      MechanicsPreset.UNIDIRECTIONAL ->
        updateDistance { it.copy(outDistanceM = 80.0, returnDistanceM = 0.0, lateralOffsetM = 0.0) }
      MechanicsPreset.OUT_AND_BACK ->
        updateDistance { it.copy(outDistanceM = 60.0, returnDistanceM = 35.0, lateralOffsetM = 0.0) }
      MechanicsPreset.CLOSED_LOOP ->
        updateDistance { it.copy(outDistanceM = 50.0, returnDistanceM = 50.0, lateralOffsetM = 0.0) }
      MechanicsPreset.ZERO_DRIFT -> updateRelative { p ->
        val ratio = (p.frameSpeedMPerS / p.bodySpeedMPerS.coerceAtLeast(0.5)).coerceIn(0.0, 0.99)
        val angleDeg = 90.0 + asin(ratio) * 180.0 / PI
        p.copy(bodyAngleDeg = angleDeg, frameAngleDeg = 0.0)
      }
      MechanicsPreset.STRAIGHT_AIM ->
        updateRelative { it.copy(bodyAngleDeg = 90.0, frameAngleDeg = 0.0) }
      MechanicsPreset.DOWNSTREAM ->
        updateRelative { it.copy(bodyAngleDeg = 45.0, frameAngleDeg = 0.0) }
      MechanicsPreset.EARTH_G ->
        updateProjectile(isHorizontal = mode == MechanicsMode.HORIZONTAL_PROJECTILE) {
          it.copy(gravityMPerS2 = 9.80665)
        }
      MechanicsPreset.MOON_G ->
        updateProjectile(isHorizontal = mode == MechanicsMode.HORIZONTAL_PROJECTILE) {
          it.copy(gravityMPerS2 = 1.62)
        }
      MechanicsPreset.MARS_G ->
        updateProjectile(isHorizontal = mode == MechanicsMode.HORIZONTAL_PROJECTILE) {
          it.copy(gravityMPerS2 = 3.72)
        }
      MechanicsPreset.ANGLE_45 ->
        updateProjectile(isHorizontal = false) { it.copy(launchAngleDeg = 45.0, launchHeightM = 0.0) }
    }
  }

  fun resetMode(mode: MechanicsMode) {
    val defaults = MechanicsUiState()
    _uiState.update { state ->
      when (mode) {
        MechanicsMode.DISTANCE_DISPLACEMENT -> state.copy(distanceParams = defaults.distanceParams)
        MechanicsMode.SPEED_VELOCITY,
        MechanicsMode.ACCELERATION,
        MechanicsMode.UNIFORM_MOTION,
        MechanicsMode.NON_UNIFORM_MOTION,
        MechanicsMode.POSITION_TIME_GRAPH,
        MechanicsMode.VELOCITY_TIME_GRAPH,
        MechanicsMode.ACCELERATION_TIME_GRAPH,
        MechanicsMode.EQUATIONS_OF_MOTION,
        -> state.copy(linearParams = defaults.linearParams)
        MechanicsMode.MOTION_1D -> state.copy(freeFallParams = defaults.freeFallParams)
        MechanicsMode.RELATIVE_MOTION -> state.copy(relativeParams = defaults.relativeParams)
        MechanicsMode.MOTION_2D,
        MechanicsMode.MOTION_3D,
        -> state.copy(multiDParams = defaults.multiDParams)
        MechanicsMode.PROJECTILE_MOTION,
        MechanicsMode.OBLIQUE_PROJECTILE,
        -> state.copy(projectileParams = defaults.projectileParams)
        MechanicsMode.HORIZONTAL_PROJECTILE ->
          state.copy(horizontalProjectileParams = defaults.horizontalProjectileParams)
        MechanicsMode.CIRCULAR_MOTION,
        MechanicsMode.UNIFORM_CIRCULAR_MOTION,
        MechanicsMode.NON_UNIFORM_CIRCULAR_MOTION,
        -> state.copy(circularParams = defaults.circularParams)
        MechanicsMode.POLAR_COORDINATES -> state.copy(polarParams = defaults.polarParams)
        MechanicsMode.NEWTON_FIRST_LAW -> state.copy(firstLawParams = defaults.firstLawParams)
        MechanicsMode.NEWTON_SECOND_LAW -> state.copy(secondLawParams = defaults.secondLawParams)
        MechanicsMode.NEWTON_THIRD_LAW -> state.copy(thirdLawParams = defaults.thirdLawParams)
        MechanicsMode.FREE_BODY_DIAGRAMS -> state.copy(fbdParams = defaults.fbdParams)
        MechanicsMode.NORMAL_REACTION -> state.copy(normalReactionParams = defaults.normalReactionParams)
        MechanicsMode.TENSION -> state.copy(tensionParams = defaults.tensionParams)
        MechanicsMode.STATIC_FRICTION -> state.copy(staticFrictionParams = defaults.staticFrictionParams)
        MechanicsMode.KINETIC_FRICTION -> state.copy(kineticFrictionParams = defaults.kineticFrictionParams)
        MechanicsMode.ROLLING_FRICTION -> state.copy(rollingFrictionParams = defaults.rollingFrictionParams)
        MechanicsMode.INCLINED_PLANES -> state.copy(inclinedPlaneParams = defaults.inclinedPlaneParams)
        MechanicsMode.CONNECTED_BODIES -> state.copy(connectedBodiesParams = defaults.connectedBodiesParams)
        MechanicsMode.PULLEY_SYSTEMS -> state.copy(pulleySystemParams = defaults.pulleySystemParams)
        MechanicsMode.CENTRIPETAL_FORCE -> state.copy(centripetalParams = defaults.centripetalParams)
        MechanicsMode.CENTRIFUGAL_FORCE -> state.copy(centrifugalParams = defaults.centrifugalParams)
        MechanicsMode.NON_INERTIAL_FRAMES -> state.copy(nonInertialParams = defaults.nonInertialParams)
        MechanicsMode.PSEUDO_FORCES -> state.copy(pseudoForcesParams = defaults.pseudoForcesParams)
        MechanicsMode.VARIABLE_FORCES -> state.copy(variableForceParams = defaults.variableForceParams)
        MechanicsMode.DRAG_FORCES -> state.copy(dragForcesParams = defaults.dragForcesParams)
        MechanicsMode.TERMINAL_VELOCITY -> state.copy(terminalVelocityParams = defaults.terminalVelocityParams)
        MechanicsMode.MOTION_UNDER_RESISTANCE -> state.copy(resistanceMotionParams = defaults.resistanceMotionParams)
        MechanicsMode.WORK_CONSTANT_FORCE -> state.copy(constantWorkParams = defaults.constantWorkParams)
        MechanicsMode.WORK_VARIABLE_FORCE -> state.copy(variableWorkParams = defaults.variableWorkParams)
        MechanicsMode.KINETIC_ENERGY -> state.copy(kineticEnergyParams = defaults.kineticEnergyParams)
        MechanicsMode.POTENTIAL_ENERGY -> state.copy(potentialEnergyParams = defaults.potentialEnergyParams)
        MechanicsMode.CONSERVATIVE_FORCES -> state.copy(conservativeForcesParams = defaults.conservativeForcesParams)
        MechanicsMode.NON_CONSERVATIVE_FORCES -> state.copy(dissipativeForcesParams = defaults.dissipativeForcesParams)
        MechanicsMode.WORK_ENERGY_THEOREM -> state.copy(workEnergyTheoremParams = defaults.workEnergyTheoremParams)
        MechanicsMode.CONSERVATION_MECHANICAL_ENERGY -> state.copy(energyConservationParams = defaults.energyConservationParams)
        MechanicsMode.POWER -> state.copy(powerParams = defaults.powerParams)
        MechanicsMode.LINEAR_MOMENTUM -> state.copy(linearMomentumParams = defaults.linearMomentumParams)
        MechanicsMode.IMPULSE -> state.copy(impulseParams = defaults.impulseParams)
        MechanicsMode.CONSERVATION_MOMENTUM -> state.copy(momentumBalanceParams = defaults.momentumBalanceParams)
        MechanicsMode.ELASTIC_COLLISIONS -> state.copy(elasticCollisionParams = defaults.elasticCollisionParams)
        MechanicsMode.INELASTIC_COLLISIONS -> state.copy(inelasticCollisionParams = defaults.inelasticCollisionParams)
        MechanicsMode.PERFECTLY_INELASTIC_COLLISIONS -> state.copy(perfectlyInelasticCollisionParams = defaults.perfectlyInelasticCollisionParams)
        MechanicsMode.COLLISIONS_2D -> state.copy(collision2DParams = defaults.collision2DParams)
        MechanicsMode.EXPLOSIONS_RECOIL -> state.copy(recoilParams = defaults.recoilParams)
        MechanicsMode.CENTRE_OF_MASS -> state.copy(centreOfMassParams = defaults.centreOfMassParams)
        MechanicsMode.ANGULAR_DISPLACEMENT -> state.copy(angularDispParams = defaults.angularDispParams)
        MechanicsMode.ANGULAR_VELOCITY -> state.copy(angularVelParams = defaults.angularVelParams)
        MechanicsMode.ANGULAR_ACCELERATION -> state.copy(angularAccelParams = defaults.angularAccelParams)
        MechanicsMode.TORQUE -> state.copy(torqueParams = defaults.torqueParams)
        MechanicsMode.MOMENT_OF_INERTIA -> state.copy(inertiaParams = defaults.inertiaParams)
        MechanicsMode.RADIUS_OF_GYRATION -> state.copy(gyrationParams = defaults.gyrationParams)
        MechanicsMode.ANGULAR_MOMENTUM -> state.copy(angularMomentumParams = defaults.angularMomentumParams)
        MechanicsMode.CONSERVATION_ANGULAR_MOMENTUM -> state.copy(angularConservationParams = defaults.angularConservationParams)
        MechanicsMode.ROTATIONAL_KINETIC_ENERGY -> state.copy(rotationalEnergyParams = defaults.rotationalEnergyParams)
        MechanicsMode.ROTATIONAL_WORK_POWER -> state.copy(rotationalWorkPowerParams = defaults.rotationalWorkPowerParams)
        MechanicsMode.ROLLING_WITHOUT_SLIPPING -> state.copy(rollingInclineParams = defaults.rollingInclineParams)
        MechanicsMode.ROLLING_WITH_SLIPPING -> state.copy(rollingSlipParams = defaults.rollingSlipParams)
        MechanicsMode.ROTATIONAL_EQUILIBRIUM -> state.copy(equilibriumParams = defaults.equilibriumParams)
        MechanicsMode.PARALLEL_AXIS_THEOREM -> state.copy(parallelAxisParams = defaults.parallelAxisParams)
        MechanicsMode.PERPENDICULAR_AXIS_THEOREM -> state.copy(perpendicularAxisParams = defaults.perpendicularAxisParams)
        MechanicsMode.GYROSCOPIC_MOTION -> state.copy(gyroscopeParams = defaults.gyroscopeParams)
        MechanicsMode.PRECESSION_NUTATION -> state.copy(symmetricTopParams = defaults.symmetricTopParams)
        MechanicsMode.COUPLED_MECHANICAL_SYSTEMS -> state.copy(coupledMassParams = defaults.coupledMassParams)
        MechanicsMode.COUPLED_PENDULUMS -> state.copy(coupledPendulumParams = defaults.coupledPendulumParams)
        MechanicsMode.SIMPLE_PENDULUM -> state.copy(simplePendulumParams = defaults.simplePendulumParams)
        MechanicsMode.PHYSICAL_PENDULUM -> state.copy(physicalPendulumParams = defaults.physicalPendulumParams)
        MechanicsMode.COMPOUND_PENDULUM -> state.copy(compoundPendulumParams = defaults.compoundPendulumParams)
        MechanicsMode.ELASTICITY_DEFORMATION -> state.copy(elasticDeformationParams = defaults.elasticDeformationParams)
        MechanicsMode.STRESS_STRAIN -> state.copy(stressStrainParams = defaults.stressStrainParams)
        MechanicsMode.YOUNGS_MODULUS -> state.copy(youngsModulusParams = defaults.youngsModulusParams)
        MechanicsMode.BULK_MODULUS -> state.copy(bulkModulusParams = defaults.bulkModulusParams)
        MechanicsMode.SHEAR_MODULUS -> state.copy(shearModulusParams = defaults.shearModulusParams)
        MechanicsMode.HOOKES_LAW -> state.copy(hookesLawParams = defaults.hookesLawParams)
        MechanicsMode.LAGRANGIAN_MECHANICS -> state.copy(lagrangianParams = defaults.lagrangianParams)
        MechanicsMode.HAMILTONIAN_MECHANICS -> state.copy(hamiltonianParams = defaults.hamiltonianParams)
        MechanicsMode.GENERALIZED_COORDINATES -> state.copy(generalizedCoordsParams = defaults.generalizedCoordsParams)
        MechanicsMode.PRINCIPLE_OF_LEAST_ACTION -> state.copy(leastActionParams = defaults.leastActionParams)
        MechanicsMode.CONSERVATION_LAWS_SYMMETRIES -> state.copy(symmetryParams = defaults.symmetryParams)
        MechanicsMode.RIGID_BODY_DYNAMICS -> state.copy(rigidBodyParams = defaults.rigidBodyParams)
      }
    }
  }

  private fun wrapMotion(result: MechanicsResult<MotionSnapshot>): MechanicsDisplaySnapshot =
    when (result) {
      is MechanicsResult.Ok -> MechanicsDisplaySnapshot(
        motion = result.value,
        metrics = result.value.metrics,
        regimeLabel = result.value.regimeLabel,
        interpretation = result.value.interpretation,
        edgeNote = result.value.edgeNote,
        origin = result.value.origin,
        tProbeS = result.value.tProbeS,
        tMaxS = result.value.tMaxS,
      )
      is MechanicsResult.Err -> MechanicsDisplaySnapshot(
        regimeLabel = "INVALID INPUT",
        errorMessage = result.failure.toString(),
      )
    }

  private fun wrapCircular(result: MechanicsResult<CircularSnapshot>): MechanicsDisplaySnapshot =
    when (result) {
      is MechanicsResult.Ok -> MechanicsDisplaySnapshot(
        circular = result.value,
        metrics = result.value.metrics,
        regimeLabel = if (result.value.polar.transverseAccelerationMPerS2 == 0.0) "UNIFORM CIRCULAR" else "NON-UNIFORM CIRCULAR",
        interpretation = result.value.interpretation,
        edgeNote = result.value.edgeNote,
        tProbeS = result.value.tProbeS,
        tMaxS = result.value.tMaxS,
      )
      is MechanicsResult.Err -> MechanicsDisplaySnapshot(
        regimeLabel = "INVALID INPUT",
        errorMessage = result.failure.toString(),
      )
    }

  private fun wrapPolar(result: MechanicsResult<PolarSnapshot>): MechanicsDisplaySnapshot =
    when (result) {
      is MechanicsResult.Ok -> MechanicsDisplaySnapshot(
        polar = result.value,
        metrics = result.value.metrics,
        regimeLabel = "POLAR (r, θ)",
        interpretation = result.value.interpretation,
        edgeNote = result.value.edgeNote,
        tProbeS = result.value.tProbeS,
        tMaxS = result.value.tMaxS,
      )
      is MechanicsResult.Err -> MechanicsDisplaySnapshot(
        regimeLabel = "INVALID INPUT",
        errorMessage = result.failure.toString(),
      )
    }

  private fun wrapDynamics(
    result: MechanicsResult<DynamicsLabSnapshot>,
    stageBadgeLabel: String? = null,
  ): MechanicsDisplaySnapshot =
    when (result) {
      is MechanicsResult.Ok -> MechanicsDisplaySnapshot(
        dynamics = result.value,
        metrics = result.value.metrics,
        regimeLabel = result.value.regimeLabel,
        interpretation = result.value.interpretation,
        edgeNote = result.value.edgeNote,
        stageBadgeLabel = stageBadgeLabel,
        origin = result.value.origin,
        tProbeS = result.value.tProbeS,
        tMaxS = result.value.tMaxS,
      )
      is MechanicsResult.Err -> MechanicsDisplaySnapshot(
        regimeLabel = "INVALID INPUT",
        stageBadgeLabel = stageBadgeLabel,
        errorMessage = result.failure.toString(),
      )
    }

  private fun wrapWorkEnergy(result: MechanicsResult<WorkEnergyLabSnapshot>): MechanicsDisplaySnapshot =
    when (result) {
      is MechanicsResult.Ok -> MechanicsDisplaySnapshot(
        workEnergy = result.value,
        metrics = result.value.metrics,
        regimeLabel = result.value.regimeLabel,
        interpretation = result.value.interpretation,
        edgeNote = result.value.edgeNote,
        stageBadgeLabel = result.value.stageBadgeLabel,
        origin = result.value.origin,
        tProbeS = result.value.tProbeS,
        tMaxS = result.value.tMaxS,
      )
      is MechanicsResult.Err -> MechanicsDisplaySnapshot(
        regimeLabel = "INVALID INPUT",
        errorMessage = result.failure.toString(),
      )
    }

  private fun wrapRotational(result: MechanicsResult<RotationalLabSnapshot>): MechanicsDisplaySnapshot =
    when (result) {
      is MechanicsResult.Ok -> MechanicsDisplaySnapshot(
        rotational = result.value,
        metrics = result.value.metrics,
        regimeLabel = result.value.regimeLabel,
        interpretation = result.value.interpretation,
        edgeNote = result.value.edgeNote,
        stageBadgeLabel = result.value.stageBadgeLabel,
        origin = result.value.origin,
        tProbeS = result.value.tProbeS,
        tMaxS = result.value.tMaxS,
      )
      is MechanicsResult.Err -> MechanicsDisplaySnapshot(
        regimeLabel = "INVALID INPUT",
        errorMessage = result.failure.toString(),
      )
    }

  private fun wrapExtended(result: MechanicsResult<ExtendedMechanicsLabSnapshot>): MechanicsDisplaySnapshot =
    when (result) {
      is MechanicsResult.Ok -> MechanicsDisplaySnapshot(
        extended = result.value,
        metrics = result.value.metrics,
        regimeLabel = result.value.regimeLabel,
        interpretation = result.value.interpretation,
        edgeNote = result.value.edgeNote,
        stageBadgeLabel = result.value.stageBadgeLabel,
        origin = result.value.origin,
        tProbeS = result.value.tProbeS,
        tMaxS = result.value.tMaxS,
      )
      is MechanicsResult.Err -> MechanicsDisplaySnapshot(
        regimeLabel = "INVALID INPUT",
        errorMessage = result.failure.toString(),
      )
    }
}
