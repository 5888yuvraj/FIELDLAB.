package com.example.physics.electromagnetism

import com.example.physics.foundations.PhysicalConstants
import com.example.physics.math.Vec3
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToLong

/**
 * Pure Kotlin/JVM facade for Branch E, Group E-A (`E1–E12`): electric charge, polarity,
 * conservation, quantization, material charging mechanisms, electrostatic equilibrium,
 * Coulomb's law, superposition, and continuous 1D charge distributions.
 *
 * Strictly reuses [ElectrostaticsFieldEngine] and [PhysicalConstants] (2019 SI / CODATA 2022).
 */
object ElectrostaticsChargeFacade {

  enum class MaterialClass(val label: String, val typicalSigmaSPerM: Double, val relativePermittivity: Double) {
    SILVER("Silver (conductor)", 6.3e7, 1.0),
    COPPER("Copper (conductor)", 5.96e7, 1.0),
    ALUMINUM("Aluminum (conductor)", 3.77e7, 1.0),
    SILICON("Silicon (semiconductor)", 1.56e-3, 11.7),
    DEIONIZED_WATER("Deionized water", 5.5e-6, 80.1),
    GLASS("Glass (insulator)", 1.0e-12, 6.0),
    RUBBER("Rubber (insulator)", 1.0e-14, 2.8),
    TEFLON("PTFE / Teflon (insulator)", 1.0e-16, 2.1),
  }

  enum class TriboelectricPair(
    val materialA: String,
    val materialB: String,
    val nCPerStroke: Double,
    val note: String,
  ) {
    GLASS_SILK(
      "Glass",
      "Silk",
      12.0,
      "Glass tends to lose electrons (+); silk gains electrons (−). Magnitude is illustrative.",
    ),
    FUR_EBONITE(
      "Fur",
      "Ebonite",
      18.0,
      "Fur tends to lose electrons (+); ebonite gains electrons (−). Magnitude is illustrative.",
    ),
    WOOL_AMBER(
      "Wool",
      "Amber",
      15.0,
      "Wool tends to lose electrons (+); amber gains electrons (−). Magnitude is illustrative.",
    ),
    HAIR_BALLOON(
      "Dry hair",
      "Latex balloon",
      9.0,
      "Hair tends to lose electrons (+); balloon gains electrons (−). Humidity reduces transfer.",
    ),
  }

  data class ElectricChargeSnapshot(
    val chargeC: Double,
    val electronEquivalentCount: Double,
    val nearestIntegerElectrons: Long,
    val polarityLabel: String,
    val massShiftKg: Double,
    val eFieldAt1mNPerC: Double,
  )

  data class PolarityInteractionSnapshot(
    val q1C: Double,
    val q2C: Double,
    val distanceM: Double,
    val forceMagnitudeN: Double,
    val signedForceOn2N: Double,
    val interactionLabel: String,
    val isAttractive: Boolean,
  )

  data class ChargeConservationSnapshot(
    val q1BeforeC: Double,
    val q2BeforeC: Double,
    val transferC: Double,
    val q1AfterC: Double,
    val q2AfterC: Double,
    val totalBeforeC: Double,
    val totalAfterC: Double,
    val residualC: Double,
    val conserved: Boolean,
  )

  data class QuantizationSnapshot(
    val requestedChargeC: Double,
    val result: ChargeQuantizationResult,
    val packetValuesC: List<Pair<Long, Double>>,
  )

  data class MaterialClassificationSnapshot(
    val material: MaterialClass,
    val conductivitySPerM: Double,
    val log10Conductivity: Double,
    val resistivityOhmM: Double,
    val classification: String,
    val chargeRelaxationEstimateS: Double,
    val barFraction: Double,
  )

  data class FrictionChargingSnapshot(
    val pair: TriboelectricPair,
    val strokes: Int,
    val transferredChargeC: Double,
    val chargeAC: Double,
    val chargeBC: Double,
    val electronsTransferred: Long,
    val netChargeC: Double,
  )

  data class ConductionSharingSnapshot(
    val q1BeforeC: Double,
    val q2BeforeC: Double,
    val r1M: Double,
    val r2M: Double,
    val totalChargeC: Double,
    val q1AfterC: Double,
    val q2AfterC: Double,
    val commonPotentialV: Double,
    val sigma1AfterCPerM2: Double,
    val sigma2AfterCPerM2: Double,
    val residualC: Double,
  )

  data class InductionSequenceSnapshot(
    val step: Int,
    val stepTitle: String,
    val stepDescription: String,
    val rodChargeC: Double,
    val nearSideInducedC: Double,
    val farSideInducedC: Double,
    val netSphereChargeC: Double,
    val grounded: Boolean,
    val rodPresent: Boolean,
  )

  data class EquilibriumSnapshot(
    val radiusM: Double,
    val totalChargeC: Double,
    val surfaceChargeDensityCPerM2: Double,
    val surfaceFieldVPerM: Double,
    val interiorFieldVPerM: Double,
    val surfacePotentialV: Double,
    val electrostaticPressurePa: Double,
    val profileRadiiRatio: List<Double>,
    val profileFieldVPerM: List<Double>,
  )

  data class CoulombLawSnapshot(
    val q1C: Double,
    val q2C: Double,
    val distanceM: Double,
    val relativePermittivity: Double,
    val forceVectorN: Vec3,
    val forceMagnitudeN: Double,
    val signedForceN: Double,
    val forceAtHalfR: Double,
    val forceAtDoubleR: Double,
    val curveRM: List<Double>,
    val curveForceN: List<Double>,
  )

  data class SuperpositionSnapshot(
    val sources: List<PointCharge3D>,
    val target: PointCharge3D,
    val individualForcesN: List<Vec3>,
    val netForceN: Vec3,
    val netMagnitudeN: Double,
    val netAngleDeg: Double,
    val relativePermittivity: Double,
  )

  data class ContinuousForceSnapshot(
    val lengthM: Double,
    val totalLineChargeC: Double,
    val linearDensityCPerM: Double,
    val testChargeC: Double,
    val probePosM: Vec3,
    val electricFieldVPerM: Vec3,
    val forceN: Vec3,
    val forceMagnitudeN: Double,
    val infiniteLineApproxForceN: Double,
    val relativeDiffPercent: Double,
    val profileYM: List<Double>,
    val profileForceN: List<Double>,
  )

  // E1 — Electric charge
  fun evaluateCharge(chargeNc: Double): ElectricChargeSnapshot {
    val q = chargeNc.coerceIn(-100.0, 100.0) * 1e-9
    val e = PhysicalConstants.ELEMENTARY_CHARGE_E
    val nExact = q / e
    val nInt = nExact.roundToLong()
    val polarity = when {
      abs(q) < 1e-18 -> "Neutral (Q = 0)"
      q > 0.0 -> "Positive (+Q, electron deficit)"
      else -> "Negative (−Q, electron excess)"
    }
    // Excess electrons add mass; deficit removes electron mass.
    val massShiftKg = -(q / e) * PhysicalConstants.ELECTRON_MASS_KG
    val e1m = when (val res = ElectrostaticsFieldEngine.electricFieldAt(listOf(PointCharge3D(q, Vec3.ZERO)), Vec3.UNIT_X)) {
      is EmResult.Ok -> res.value.x
      is EmResult.Err -> 0.0
    }
    return ElectricChargeSnapshot(
      chargeC = q,
      electronEquivalentCount = nExact,
      nearestIntegerElectrons = nInt,
      polarityLabel = polarity,
      massShiftKg = massShiftKg,
      eFieldAt1mNPerC = e1m,
    )
  }

  // E2 — Positive and negative charges
  fun evaluatePolarityInteraction(q1Nc: Double, q2Nc: Double, distanceM: Double): PolarityInteractionSnapshot {
    val q1 = q1Nc.coerceIn(-50.0, 50.0) * 1e-9
    val q2 = q2Nc.coerceIn(-50.0, 50.0) * 1e-9
    val r = distanceM.coerceIn(0.15, 2.5)
    val fVec = when (
      val res = ElectrostaticsFieldEngine.coulombForce(
        source = PointCharge3D(q1, Vec3.ZERO),
        target = PointCharge3D(q2, Vec3(r, 0.0, 0.0)),
      )
    ) {
      is EmResult.Ok -> res.value
      is EmResult.Err -> Vec3.ZERO
    }
    val signedFx = fVec.x
    val mag = fVec.magnitude()
    val product = q1 * q2
    val (label, attractive) = when {
      abs(product) < 1e-24 -> "Zero electrostatic force" to false
      product < 0.0 -> "Unlike charges attract" to true
      else -> "Like charges repel" to false
    }
    return PolarityInteractionSnapshot(
      q1C = q1,
      q2C = q2,
      distanceM = r,
      forceMagnitudeN = mag,
      signedForceOn2N = signedFx,
      interactionLabel = label,
      isAttractive = attractive,
    )
  }

  // E3 — Conservation of electric charge
  fun evaluateConservation(q1BeforeNc: Double, q2BeforeNc: Double, transferNc: Double): ChargeConservationSnapshot {
    val q1 = q1BeforeNc.coerceIn(-50.0, 50.0) * 1e-9
    val q2 = q2BeforeNc.coerceIn(-50.0, 50.0) * 1e-9
    val dq = transferNc.coerceIn(-30.0, 30.0) * 1e-9
    val q1After = q1 - dq
    val q2After = q2 + dq
    val totalBefore = when (
      val res = ElectrostaticsFieldEngine.netCharge(listOf(PointCharge3D(q1, Vec3.ZERO), PointCharge3D(q2, Vec3.UNIT_X)))
    ) {
      is EmResult.Ok -> res.value
      is EmResult.Err -> q1 + q2
    }
    val totalAfter = when (
      val res = ElectrostaticsFieldEngine.netCharge(listOf(PointCharge3D(q1After, Vec3.ZERO), PointCharge3D(q2After, Vec3.UNIT_X)))
    ) {
      is EmResult.Ok -> res.value
      is EmResult.Err -> q1After + q2After
    }
    val residual = totalAfter - totalBefore
    return ChargeConservationSnapshot(
      q1BeforeC = q1,
      q2BeforeC = q2,
      transferC = dq,
      q1AfterC = q1After,
      q2AfterC = q2After,
      totalBeforeC = totalBefore,
      totalAfterC = totalAfter,
      residualC = residual,
      conserved = abs(residual) <= 1e-18,
    )
  }

  // E4 — Quantization of charge
  fun evaluateQuantization(multiplierOfE: Double): QuantizationSnapshot {
    val safeMult = multiplierOfE.coerceIn(-10.0, 10.0)
    val e = PhysicalConstants.ELEMENTARY_CHARGE_E
    val q = safeMult * e
    val result = when (val res = ElectrostaticsFieldEngine.checkChargeQuantization(q, toleranceFractionOfE = 1e-3)) {
      is EmResult.Ok -> res.value
      is EmResult.Err -> ChargeQuantizationResult(q, safeMult, safeMult.roundToLong(), 0.0, false)
    }
    val n = result.nearestIntegerCount
    val packets = ((n - 2)..(n + 2)).map { k -> k to (k * e) }
    return QuantizationSnapshot(
      requestedChargeC = q,
      result = result,
      packetValuesC = packets,
    )
  }

  // E5 — Conductors and insulators
  fun evaluateMaterial(material: MaterialClass, customLogSigma: Double? = null): MaterialClassificationSnapshot {
    val logSigma = (customLogSigma ?: log10(material.typicalSigmaSPerM)).coerceIn(-18.0, 8.0)
    val sigma = 10.0.pow(logSigma)
    val rho = 1.0 / sigma
    val classification = when {
      logSigma >= 3.0 -> "Conductor (mobile charge carriers)"
      logSigma >= -6.0 -> "Semiconductor / weak conductor"
      else -> "Insulator (bound charges)"
    }
    val eps = PhysicalConstants.VACUUM_PERMITTIVITY_EPS0 * material.relativePermittivity
    val tau = eps / sigma
    val barFraction = ((logSigma + 18.0) / 26.0).coerceIn(0.02, 1.0)
    return MaterialClassificationSnapshot(
      material = material,
      conductivitySPerM = sigma,
      log10Conductivity = logSigma,
      resistivityOhmM = rho,
      classification = classification,
      chargeRelaxationEstimateS = tau,
      barFraction = barFraction,
    )
  }

  // E6 — Charging by friction (illustrative triboelectric series)
  fun evaluateFriction(pair: TriboelectricPair, strokes: Int): FrictionChargingSnapshot {
    val safeStrokes = strokes.coerceIn(0, 20)
    val qTransfer = pair.nCPerStroke * safeStrokes * 1e-9
    val nElectrons = (qTransfer / PhysicalConstants.ELEMENTARY_CHARGE_E).roundToLong()
    return FrictionChargingSnapshot(
      pair = pair,
      strokes = safeStrokes,
      transferredChargeC = qTransfer,
      chargeAC = +qTransfer,
      chargeBC = -qTransfer,
      electronsTransferred = nElectrons,
      netChargeC = (+qTransfer) + (-qTransfer),
    )
  }

  // E7 — Charging by conduction (idealized isolated conducting spheres connected by thin wire)
  fun evaluateConduction(
    q1BeforeNc: Double,
    q2BeforeNc: Double,
    r1Cm: Double,
    r2Cm: Double,
  ): ConductionSharingSnapshot {
    val q1 = q1BeforeNc.coerceIn(-40.0, 40.0) * 1e-9
    val q2 = q2BeforeNc.coerceIn(-40.0, 40.0) * 1e-9
    val r1 = r1Cm.coerceIn(1.0, 20.0) * 1e-2
    val r2 = r2Cm.coerceIn(1.0, 20.0) * 1e-2
    val qTotal = q1 + q2
    val q1After = qTotal * (r1 / (r1 + r2))
    val q2After = qTotal * (r2 / (r1 + r2))
    val vCommon = PhysicalConstants.COULOMB_CONSTANT_KE * qTotal / (r1 + r2)
    val area1 = 4.0 * kotlin.math.PI * r1 * r1
    val area2 = 4.0 * kotlin.math.PI * r2 * r2
    return ConductionSharingSnapshot(
      q1BeforeC = q1,
      q2BeforeC = q2,
      r1M = r1,
      r2M = r2,
      totalChargeC = qTotal,
      q1AfterC = q1After,
      q2AfterC = q2After,
      commonPotentialV = vCommon,
      sigma1AfterCPerM2 = q1After / area1,
      sigma2AfterCPerM2 = q2After / area2,
      residualC = (q1After + q2After) - qTotal,
    )
  }

  // E8 — Charging by induction (4-step idealized sequence)
  fun evaluateInduction(step: Int, rodChargeNc: Double): InductionSequenceSnapshot {
    val qRod = rodChargeNc.coerceIn(-40.0, 40.0) * 1e-9
    val inducedFactor = 0.65 // qualitative electrostatic coupling coefficient (< 1 for finite separation)
    val qInd = -qRod * inducedFactor
    return when (step.coerceIn(1, 4)) {
      1 -> InductionSequenceSnapshot(
        step = 1,
        stepTitle = "1. Bring rod close",
        stepDescription = "Opposite sign charge gathers on the near face; equal like charge moves to the far face. Net charge stays zero.",
        rodChargeC = qRod,
        nearSideInducedC = qInd,
        farSideInducedC = -qInd,
        netSphereChargeC = 0.0,
        grounded = false,
        rodPresent = true,
      )
      2 -> InductionSequenceSnapshot(
        step = 2,
        stepTitle = "2. Connect ground",
        stepDescription = "Ground neutralizes the repelled far-side charge while the rod holds the bound opposite charge on the near face.",
        rodChargeC = qRod,
        nearSideInducedC = qInd,
        farSideInducedC = 0.0,
        netSphereChargeC = qInd,
        grounded = true,
        rodPresent = true,
      )
      3 -> InductionSequenceSnapshot(
        step = 3,
        stepTitle = "3. Disconnect ground",
        stepDescription = "Removing the ground traps the net induced charge (opposite to the rod) on the isolated conductor.",
        rodChargeC = qRod,
        nearSideInducedC = qInd,
        farSideInducedC = 0.0,
        netSphereChargeC = qInd,
        grounded = false,
        rodPresent = true,
      )
      else -> InductionSequenceSnapshot(
        step = 4,
        stepTitle = "4. Withdraw rod",
        stepDescription = "With the rod gone, the trapped opposite charge spreads uniformly over the isolated conducting sphere.",
        rodChargeC = 0.0,
        nearSideInducedC = 0.5 * qInd,
        farSideInducedC = 0.5 * qInd,
        netSphereChargeC = qInd,
        grounded = false,
        rodPresent = false,
      )
    }
  }

  // E9 — Electrostatic equilibrium (conducting sphere / hollow shell)
  fun evaluateEquilibrium(totalChargeNc: Double, radiusCm: Double): EquilibriumSnapshot {
    val q = totalChargeNc.coerceIn(-40.0, 40.0) * 1e-9
    val rSphere = radiusCm.coerceIn(2.0, 30.0) * 1e-2
    val area = 4.0 * kotlin.math.PI * rSphere * rSphere
    val sigma = q / area
    val eps0 = PhysicalConstants.VACUUM_PERMITTIVITY_EPS0
    val eSurface = sigma / eps0
    val vSurface = PhysicalConstants.COULOMB_CONSTANT_KE * q / rSphere
    val pressure = when (val res = ElectrostaticsFieldEngine.conductorElectrostaticPressurePa(sigma)) {
      is EmResult.Ok -> res.value
      is EmResult.Err -> 0.0
    }
    val ratios = List(41) { i -> i * 0.08 } // 0 .. 3.2 R
    val profile = ratios.map { ratio ->
      val r = ratio * rSphere
      when (val res = ElectrostaticsFieldEngine.uniformSphereFieldMagnitude(q, rSphere, r, isHollowShell = true)) {
        is EmResult.Ok -> res.value
        is EmResult.Err -> 0.0
      }
    }
    return EquilibriumSnapshot(
      radiusM = rSphere,
      totalChargeC = q,
      surfaceChargeDensityCPerM2 = sigma,
      surfaceFieldVPerM = eSurface,
      interiorFieldVPerM = 0.0,
      surfacePotentialV = vSurface,
      electrostaticPressurePa = pressure,
      profileRadiiRatio = ratios,
      profileFieldVPerM = profile,
    )
  }

  // E10 — Coulomb's law
  fun evaluateCoulombLaw(
    q1Nc: Double,
    q2Nc: Double,
    distanceM: Double,
    relativePermittivity: Double = 1.0,
  ): CoulombLawSnapshot {
    val q1 = q1Nc.coerceIn(-40.0, 40.0) * 1e-9
    val q2 = q2Nc.coerceIn(-40.0, 40.0) * 1e-9
    val r = distanceM.coerceIn(0.15, 2.5)
    val er = relativePermittivity.coerceIn(1.0, 81.0)
    val fVec = when (
      val res = ElectrostaticsFieldEngine.coulombForce(
        source = PointCharge3D(q1, Vec3.ZERO),
        target = PointCharge3D(q2, Vec3(r, 0.0, 0.0)),
        relativePermittivity = er,
      )
    ) {
      is EmResult.Ok -> res.value
      is EmResult.Err -> Vec3.ZERO
    }
    fun magAt(dist: Double): Double = when (
      val res = ElectrostaticsFieldEngine.coulombForce(
        source = PointCharge3D(q1, Vec3.ZERO),
        target = PointCharge3D(q2, Vec3(dist, 0.0, 0.0)),
        relativePermittivity = er,
      )
    ) {
      is EmResult.Ok -> res.value.magnitude()
      is EmResult.Err -> 0.0
    }
    val rs = List(36) { i -> 0.2 + i * (2.3 / 35.0) }
    val fs = rs.map(::magAt)
    return CoulombLawSnapshot(
      q1C = q1,
      q2C = q2,
      distanceM = r,
      relativePermittivity = er,
      forceVectorN = fVec,
      forceMagnitudeN = fVec.magnitude(),
      signedForceN = fVec.x,
      forceAtHalfR = magAt(max(0.05, r * 0.5)),
      forceAtDoubleR = magAt(r * 2.0),
      curveRM = rs,
      curveForceN = fs,
    )
  }

  // E11 — Principle of superposition of electric forces
  fun evaluateSuperposition(
    q1Nc: Double,
    q2Nc: Double,
    q3Nc: Double,
    targetChargeNc: Double,
    targetXM: Double,
    targetYM: Double,
    relativePermittivity: Double = 1.0,
  ): SuperpositionSnapshot {
    val er = relativePermittivity.coerceIn(1.0, 81.0)
    val sources = listOf(
      PointCharge3D(q1Nc.coerceIn(-40.0, 40.0) * 1e-9, Vec3(-0.7, -0.35, 0.0)),
      PointCharge3D(q2Nc.coerceIn(-40.0, 40.0) * 1e-9, Vec3(0.7, -0.35, 0.0)),
      PointCharge3D(q3Nc.coerceIn(-40.0, 40.0) * 1e-9, Vec3(0.0, 0.65, 0.0)),
    )
    // Guard against landing directly on a source charge
    val tx = targetXM.coerceIn(-1.2, 1.2)
    val ty = targetYM.coerceIn(-1.0, 1.0)
    val target = PointCharge3D(targetChargeNc.coerceIn(-20.0, 20.0) * 1e-9, Vec3(tx, ty, 0.0))
    val individual = sources.map { src ->
      when (val res = ElectrostaticsFieldEngine.coulombForce(src, target, er, minDistanceM = 0.08)) {
        is EmResult.Ok -> res.value
        is EmResult.Err -> Vec3.ZERO
      }
    }
    val net = when (val res = ElectrostaticsFieldEngine.netCoulombForce(sources, target, er, minDistanceM = 0.08)) {
      is EmResult.Ok -> res.value
      is EmResult.Err -> individual.fold(Vec3.ZERO) { acc, v -> acc + v }
    }
    val angle = Math.toDegrees(kotlin.math.atan2(net.y, net.x))
    return SuperpositionSnapshot(
      sources = sources,
      target = target,
      individualForcesN = individual,
      netForceN = net,
      netMagnitudeN = net.magnitude(),
      netAngleDeg = angle,
      relativePermittivity = er,
    )
  }

  // E12 — Continuous charge distributions (finite uniform line segment force on test charge q0)
  fun evaluateContinuousForce(
    lengthM: Double,
    totalLineChargeNc: Double,
    testChargeNc: Double,
    probeXM: Double,
    probeYM: Double,
  ): ContinuousForceSnapshot {
    val l = lengthM.coerceIn(0.4, 4.0)
    val qTot = totalLineChargeNc.coerceIn(-50.0, 50.0) * 1e-9
    val lambda = qTot / l
    val q0 = testChargeNc.coerceIn(-20.0, 20.0) * 1e-9
    val xObs = probeXM.coerceIn(-1.5, 1.5)
    val yObs = probeYM.coerceIn(0.15, 2.0)
    val obs = Vec3(xObs, yObs, 0.0)
    val eVec = when (
      val res = ElectrostaticsFieldEngine.lineChargeField1D(
        xStartM = -0.5 * l,
        xEndM = 0.5 * l,
        observationM = obs,
        lambdaCPerM = { lambda },
        absTol = 1e-6,
        relTol = 1e-7,
      )
    ) {
      is EmResult.Ok -> res.value
      is EmResult.Err -> Vec3.ZERO
    }
    val force = eVec * q0
    val infEMag = when (val res = ElectrostaticsFieldEngine.infiniteLineFieldMagnitude(lambda, yObs)) {
      is EmResult.Ok -> abs(res.value)
      is EmResult.Err -> 0.0
    }
    val infFMag = infEMag * abs(q0)
    val fMag = force.magnitude()
    val relDiff = if (infFMag > 1e-18) abs(fMag - infFMag) / infFMag * 100.0 else 0.0
    val ys = List(25) { i -> 0.15 + i * (1.85 / 24.0) }
    val profF = ys.map { yy ->
      val ev = when (
        val res = ElectrostaticsFieldEngine.lineChargeField1D(
          xStartM = -0.5 * l,
          xEndM = 0.5 * l,
          observationM = Vec3(0.0, yy, 0.0),
          lambdaCPerM = { lambda },
          absTol = 1e-5,
          relTol = 1e-6,
        )
      ) {
        is EmResult.Ok -> res.value
        is EmResult.Err -> Vec3.ZERO
      }
      (ev * q0).magnitude()
    }
    return ContinuousForceSnapshot(
      lengthM = l,
      totalLineChargeC = qTot,
      linearDensityCPerM = lambda,
      testChargeC = q0,
      probePosM = obs,
      electricFieldVPerM = eVec,
      forceN = force,
      forceMagnitudeN = fMag,
      infiniteLineApproxForceN = infFMag,
      relativeDiffPercent = relDiff,
      profileYM = ys,
      profileForceN = profF,
    )
  }

  /** Helper formatting signed or unsigned numbers into compact engineering notation. */
  fun formatSci(value: Double, digits: Int = 2): String {
    if (!value.isFinite()) return "—"
    val a = abs(value)
    if (a == 0.0) return "0"
    if (a in 1e-2..9999.0) {
      return "%.${min(digits, 3)}f".format(value)
    }
    return "%.${digits}e".format(value)
  }
}
