package com.example.physics.relativity

import com.example.physics.foundations.FourVector
import com.example.physics.foundations.IntervalClassification
import com.example.physics.math.Vec3

/** Typed failure taxonomy for [RelativityEngine]. */
sealed interface RelativityFailure {
  data class InvalidInput(val detail: String) : RelativityFailure
  data class Superluminal(val detail: String) : RelativityFailure
  data class HorizonOrSingularity(val detail: String) : RelativityFailure
  data class OutOfValidityDomain(val detail: String) : RelativityFailure
}

/** Explicit typed outcome for all fallible EF-13 relativity operations. */
sealed interface RelativityResult<out T> {
  data class Ok<T>(val value: T) : RelativityResult<T>
  data class Err(val failure: RelativityFailure) : RelativityResult<Nothing>
}

/** Explicit tier identifying exact SR vs exact Schwarzschild GR vs weak-field GR approximations. */
enum class RelativityModelTier(val label: String) {
  GALILEAN_CLASSICAL("Classical Galilean approximation (v << c)"),
  SPECIAL_RELATIVITY("Exact special relativity (flat Minkowski spacetime, (+,-,-,-))"),
  SCHWARZSCHILD_EXACT("Exact static spherically symmetric Schwarzschild metric (vacuum, non-rotating)"),
  WEAK_FIELD_GR("Weak-field general relativity approximation (r_s / r << 1)"),
}

/** Invariant spacetime-interval analysis between two events. */
data class SpacetimeIntervalAnalysis(
  val modelTier: RelativityModelTier,
  val delta: FourVector,
  val intervalSquaredM2: Double,
  val classification: IntervalClassification,
  val properTimeS: Double?,
  val properDistanceM: Double?,
)

/** Time-dilation, length-contraction, Lorentz factor, and cancellation-safe `γ - 1`. */
data class TimeDilationLengthContractionResult(
  val modelTier: RelativityModelTier,
  val beta: Double,
  val gamma: Double,
  val gammaMinusOne: Double,
  val rapidity: Double,
  val dilatedTimeS: Double,
  val contractedLengthM: Double,
)

/** Relativistic Doppler shift, aberration, and beaming summary. */
data class DopplerAndAberrationResult(
  val modelTier: RelativityModelTier,
  val sourceFreqHz: Double,
  val observedFreqHz: Double,
  val frequencyRatio: Double,
  val dopplerFactorDelta: Double,
  val redshiftZ: Double,
  val observedAngleRad: Double,
)

/** Two-body collision / invariant-mass center-of-momentum analysis. */
data class TwoBodyCollisionResult(
  val modelTier: RelativityModelTier,
  val totalFourMomentum: FourVector,
  val invariantMassKg: Double,
  val cmEnergyJ: Double,
  val cmBoostBeta: Vec3,
)

/** Fixed-target reaction threshold energy result. */
data class ThresholdEnergyResult(
  val modelTier: RelativityModelTier,
  val thresholdTotalEnergyJ: Double,
  val thresholdKineticEnergyJ: Double,
  val thresholdMomentumKgMps: Double,
)

/** Exact two-body decay kinematics in the parent rest frame. */
data class TwoBodyDecayResult(
  val modelTier: RelativityModelTier,
  val daughter1FourMomentum: FourVector,
  val daughter2FourMomentum: FourVector,
  val daughter1EnergyJ: Double,
  val daughter2EnergyJ: Double,
  val momentumMagnitudeKgMps: Double,
)

/** Boosted electromagnetic fields and Lorentz invariants reusing EF-2 `EmFieldTensor`. */
data class BoostedEmFieldsResult(
  val modelTier: RelativityModelTier,
  val ePrimeVPerM: Vec3,
  val bPrimeT: Vec3,
  val invariantB2MinusE2OverC2: Double,
  val invariantEDotB: Double,
)

/** Relativistic hyperbolic motion under constant proper acceleration `a`. */
data class HyperbolicMotionResult(
  val modelTier: RelativityModelTier,
  val properTimeS: Double,
  val coordinateTimeS: Double,
  val positionM: Double,
  val velocityMps: Double,
  val gamma: Double,
  val coordinateAccelerationMps2: Double,
)

/** Exact exterior Schwarzschild black-hole characteristic scales. */
data class SchwarzschildDiagnosticsResult(
  val modelTier: RelativityModelTier,
  val massKg: Double,
  val schwarzschildRadiusM: Double,
  val photonSphereRadiusM: Double,
  val iscoRadiusM: Double,
  val surfaceGravityMps2: Double,
  val hawkingTemperatureK: Double,
)

/** Exact static Schwarzschild gravitational time dilation and redshift. */
data class GravitationalRedshiftResult(
  val modelTier: RelativityModelTier,
  val tauObserverOverTauEmitter: Double,
  val observedOverEmittedFreq: Double,
  val redshiftZ: Double,
  val weakFieldApproxZ: Double,
  val weakFieldValid: Boolean,
)

/** Weak-field Schwarzschild gravitational lensing summary. */
data class GravitationalLensingResult(
  val modelTier: RelativityModelTier,
  val deflectionAngleRad: Double,
  val einsteinRadiusRad: Double?,
  val rSchwarzschildOverImpact: Double,
  val weakFieldValid: Boolean,
)
