package com.example.physics.condensedmatter

import com.example.physics.foundations.PhysicalConstants
import com.example.physics.math.Vec3
import com.example.physics.statmech.SpatialDimension
import com.example.physics.statmech.StatMechResult
import com.example.physics.waves.PhononLatticeEngine
import com.example.physics.waves.PhononLatticeParameters
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sqrt

class CondensedMatterEngineTest {

  private fun <T> ok(r: CondensedMatterResult<T>): T = when (r) {
    is CondensedMatterResult.Ok -> r.value
    is CondensedMatterResult.Err -> error("Unexpected CondensedMatterResult.Err(${r.failure::class.simpleName}): ${r.failure.message}")
  }

  @Test
  fun reciprocalLatticeCrystalPackingPlaneSpacingAndBragg() {
    // FCC primitive vectors -> BCC reciprocal lattice, a_i · b_j = 2 pi delta_ij
    val a = 4.0e-10
    val a1 = Vec3(0.0, 0.5 * a, 0.5 * a)
    val a2 = Vec3(0.5 * a, 0.0, 0.5 * a)
    val a3 = Vec3(0.5 * a, 0.5 * a, 0.0)
    val rec = ok(CondensedMatterEngine.reciprocalLattice(a1, a2, a3))
    assertEquals(2.0 * PI, a1.dot(rec.b1), 1e-12)
    assertEquals(0.0, a1.dot(rec.b2), 1e-12)
    assertEquals(2.0 * PI, a2.dot(rec.b2), 1e-12)
    assertEquals(0.0, a2.dot(rec.b3), 1e-12)
    assertEquals((2.0 * PI).let { it * it * it }, rec.directCellVolumeM3 * rec.reciprocalCellVolumePerM3, 1e-10)

    // Cubic packing factors: SC < BCC < FCC
    val sc = ok(CondensedMatterEngine.cubicCrystalGeometry(CubicCrystalStructure.SIMPLE_CUBIC, a))
    val bcc = ok(CondensedMatterEngine.cubicCrystalGeometry(CubicCrystalStructure.BODY_CENTERED_CUBIC, a))
    val fcc = ok(CondensedMatterEngine.cubicCrystalGeometry(CubicCrystalStructure.FACE_CENTERED_CUBIC, a))
    val dia = ok(CondensedMatterEngine.cubicCrystalGeometry(CubicCrystalStructure.DIAMOND, a))
    assertEquals(PI / 6.0, sc.atomicPackingFactor, 1e-12)
    assertEquals(PI * sqrt(3.0) / 8.0, bcc.atomicPackingFactor, 1e-12)
    assertEquals(PI * sqrt(2.0) / 6.0, fcc.atomicPackingFactor, 1e-12)
    assertEquals(4, dia.coordinationNumber)

    // Plane spacing & Bragg angle
    val d111 = ok(CondensedMatterEngine.planeSpacingCubicM(a, 1, 1, 1))
    assertEquals(a / sqrt(3.0), d111, 1e-22)
    val theta = ok(CondensedMatterEngine.braggAngleRad(d111, 1.54e-10, 1))
    assertTrue(theta > 0.0 && theta < PI / 2.0)
    assertTrue(CondensedMatterEngine.braggAngleRad(1.0e-10, 5.0e-10, 1) is CondensedMatterResult.Err)

    // Coplanar vectors rejected
    assertTrue(CondensedMatterEngine.reciprocalLattice(Vec3(1.0, 0.0, 0.0), Vec3(2.0, 0.0, 0.0), Vec3(0.0, 1.0, 0.0)) is CondensedMatterResult.Err)
  }

  @Test
  fun phononReuseAndEinsteinDebyeHeatCapacityLimits() {
    val p = PhononLatticeParameters(mass1 = 3.0, mass2 = 1.0, springK = 1.5, qOverPi = 0.4)
    val direct = PhononLatticeEngine().analyze(p)
    val viaCm = CondensedMatterEngine.diatomicPhononDispersion(p)
    assertEquals(direct.omegaAcoustic, viaCm.omegaAcoustic, 1e-15)
    assertEquals(direct.omegaOptical, viaCm.omegaOptical, 1e-15)
    assertEquals(direct.gapWidth, viaCm.gapWidth, 1e-15)

    // 1D phonon DOS increases toward van Hove singularity & rejects >= omegaMax
    val gLow = ok(CondensedMatterEngine.monatomicPhononDos1D(1.0, 10.0))
    val gHigh = ok(CondensedMatterEngine.monatomicPhononDos1D(9.0, 10.0))
    assertTrue(gHigh > gLow)
    assertTrue(CondensedMatterEngine.monatomicPhononDos1D(10.0, 10.0) is CondensedMatterResult.Err)

    // Einstein & Debye approach Dulong-Petit 3R at high T
    val r3 = 3.0 * CondensedMatterEngine.MOLAR_GAS_CONSTANT_R
    val einHigh = ok(CondensedMatterEngine.einsteinHeatCapacityMolar(10_000.0, 300.0))
    val debHigh = ok(CondensedMatterEngine.debyeHeatCapacityMolar(10_000.0, 300.0))
    assertEquals(r3, einHigh.cvMolarJPerMolK, 1e-3 * r3)
    assertEquals(r3, debHigh.cvMolarJPerMolK, 1e-3 * r3)

    // Debye reproduces T^3 scaling at low T (C_V(2T) / C_V(T) = 8)
    val debLow1 = ok(CondensedMatterEngine.debyeHeatCapacityMolar(5.0, 400.0))
    val debLow2 = ok(CondensedMatterEngine.debyeHeatCapacityMolar(10.0, 400.0))
    assertEquals(8.0, debLow2.cvMolarJPerMolK / debLow1.cvMolarJPerMolK, 0.01)
    assertEquals(debLow1.lowTempLimitJPerMolK!!, debLow1.cvMolarJPerMolK, 1e-4 * debLow1.cvMolarJPerMolK)
  }

  @Test
  fun tightBindingFermiGasSemiconductorsTransportAndHall() {
    val a = 5.0e-10
    val eV = PhysicalConstants.ELECTRON_VOLT_IN_JOULES
    val t = 1.0 * eV

    // 1D tight-binding symmetry E(-k) = E(k), bandwidth 4t, v_g = 0 at k = 0 and pi/a
    val b0 = ok(CondensedMatterEngine.tightBinding1DMonatomic(0.0, a, 0.0, t))
    val bEdge = ok(CondensedMatterEngine.tightBinding1DMonatomic(PI / a, a, 0.0, t))
    val bPos = ok(CondensedMatterEngine.tightBinding1DMonatomic(0.7 / a, a, 0.0, t))
    val bNeg = ok(CondensedMatterEngine.tightBinding1DMonatomic(-0.7 / a, a, 0.0, t))
    assertEquals(bPos.energyJ, bNeg.energyJ, 1e-28)
    assertEquals(4.0 * t, bEdge.energyJ - b0.energyJ, 1e-28)
    assertEquals(0.0, b0.groupVelocityMps!!, 1e-12)
    assertTrue(b0.effectiveMassKg!! > 0.0 && bEdge.effectiveMassKg!! < 0.0)
    assertEquals(CondensedMatterModelTier.TOY_TIGHT_BINDING, b0.modelTier)

    // 1D diatomic gap at BZ boundary = |epsA - epsB|
    val di = ok(CondensedMatterEngine.tightBinding1DDiatomic(PI / a, a, 0.5 * eV, -0.5 * eV, t))
    assertEquals(1.0 * eV, di.secondaryBandEnergyJ!! - di.energyJ, 1e-28)

    // Graphene Dirac point K = (2 pi / (3 a_cc), 2 pi / (3 sqrt(3) a_cc)) has zero gap
    val acc = 1.42e-10
    val dirac = ok(
      CondensedMatterEngine.tightBindingGraphene(
        kxPerM = 2.0 * PI / (3.0 * acc),
        kyPerM = 2.0 * PI / (3.0 * sqrt(3.0) * acc),
        bondLengthM = acc,
        hoppingTJ = 2.7 * eV,
      ),
    )
    assertEquals(0.0, dirac.secondaryBandEnergyJ!! - dirac.energyJ, 1e-12 * eV)

    // Fermi-Dirac symmetry & EF-9 reuse
    assertEquals(0.5, CondensedMatterEngine.fermiDiracOccupation(eV, eV, 300.0), 1e-12)
    val fg = CondensedMatterEngine.freeElectronGas3D(8.5e28)
    assertTrue(fg is StatMechResult.Ok)
    assertEquals(7.0, (fg as StatMechResult.Ok).value.fermiEnergyJ / eV, 0.15)
    assertTrue(CondensedMatterEngine.freeElectronDos(eV, dimension = SpatialDimension.D3) is StatMechResult.Ok)

    // Intrinsic & extrinsic silicon-like semiconductor neutrality + mass action law
    val mE = PhysicalConstants.ELECTRON_MASS_KG
    val intr = ok(CondensedMatterEngine.intrinsicSemiconductor(1.12 * eV, 1.08 * mE, 0.56 * mE, 300.0))
    assertTrue(intr.intrinsicCarrierDensityM3 > 1e15 && intr.intrinsicCarrierDensityM3 < 1e17)
    val ext = ok(CondensedMatterEngine.extrinsicSemiconductor(intr.intrinsicCarrierDensityM3, 1.0e22, 0.0))
    assertEquals(1.0e22, ext.electronDensityM3, 1e15)
    assertTrue(ext.massActionCheckError < 1e-12)
    assertTrue(ext.majorityType.startsWith("n-type"))

    // Drude & signed Hall effect (electrons negative, holes positive)
    val drude = ok(CondensedMatterEngine.drudeTransport(8.5e28, mE, 2.5e-14))
    assertTrue(drude.conductivitySPerM > 1e7)
    val eCharge = PhysicalConstants.ELEMENTARY_CHARGE_E
    val hE = ok(CondensedMatterEngine.hallEffect(1.0e22, -eCharge, 0.5, 1.0e-3, 1.0e-4))
    val hH = ok(CondensedMatterEngine.hallEffect(1.0e22, +eCharge, 0.5, 1.0e-3, 1.0e-4))
    assertTrue(hE.hallCoefficientM3PerC < 0.0 && hE.hallVoltageV < 0.0)
    assertTrue(hH.hallCoefficientM3PerC > 0.0 && hH.hallVoltageV > 0.0)
    assertEquals(-hE.hallVoltageV, hH.hallVoltageV, 1e-18)

    // Wiedemann-Franz exact Lorenz match
    val wf = ok(CondensedMatterEngine.wiedemannFranzRatio(100.0, 100.0 * 300.0 * CondensedMatterEngine.LORENZ_NUMBER_L0, 300.0))
    assertEquals(1.0, wf, 1e-12)
    assertEquals(ElectronicMaterialClass.SEMICONDUCTOR, ok(CondensedMatterEngine.classifyMaterialByBandGapEv(1.12)))
  }

  @Test
  fun magnetismSuperconductivityAndIntegerQuantumHall() {
    // Curie-Weiss paramagnetic guard
    val chi = ok(CondensedMatterEngine.curieWeissSusceptibility(2.0, 300.0, 100.0))
    assertEquals(0.01, chi, 1e-12)
    assertTrue(CondensedMatterEngine.curieWeissSusceptibility(2.0, 100.0, 100.0) is CondensedMatterResult.Err)

    // Brillouin function low-field Curie limit & high-field saturation -> 1
    val bLow = ok(CondensedMatterEngine.brillouinParamagnetism(0.5, 2.0, 1e-3, 300.0))
    assertEquals(bLow.lowFieldCurieLimit, bLow.brillouinValue, 1e-6 * abs(bLow.lowFieldCurieLimit))
    val bSat = ok(CondensedMatterEngine.brillouinParamagnetism(0.5, 2.0, 50.0, 1.0))
    assertEquals(1.0, bSat.brillouinValue, 1e-6)

    // Pauli susceptibility positive
    assertTrue(ok(CondensedMatterEngine.pauliParamagneticSusceptibility(8.5e28)) > 0.0)

    // BCS weak-coupling gap & Type I / II classification
    val typeI = ok(CondensedMatterEngine.bcsSuperconductorDiagnostics(7.2, londonPenetrationDepthM = 40e-9, coherenceLengthM = 80e-9))
    val typeII = ok(CondensedMatterEngine.bcsSuperconductorDiagnostics(9.2, londonPenetrationDepthM = 80e-9, coherenceLengthM = 40e-9))
    assertEquals(SuperconductorType.TYPE_I, typeI.superconductorType)
    assertEquals(SuperconductorType.TYPE_II, typeII.superconductorType)
    assertNotNull(typeI.zeroTempGapEv)
    assertEquals(2.067833848e-15, typeI.fluxQuantumWb, 1e-22)

    // Integer QHE von Klitzing constant ~ 25812.807 ohm
    val qhe1 = ok(CondensedMatterEngine.integerQuantumHall(1))
    val qhe2 = ok(CondensedMatterEngine.integerQuantumHall(2))
    assertEquals(25_812.807_45, qhe1.vonKlitzingConstantOhm, 1e-3)
    assertEquals(0.5 * qhe1.hallResistanceOhm, qhe2.hallResistanceOhm, 1e-9)

    // Landau levels spacing = hbar * omega_c
    val ll0 = ok(CondensedMatterEngine.landauLevelEnergy(0, 10.0))
    val ll1 = ok(CondensedMatterEngine.landauLevelEnergy(1, 10.0))
    assertEquals(PhysicalConstants.REDUCED_PLANCK_HBAR * ll0.cyclotronFreqRadPerS, ll1.energyJ - ll0.energyJ, 1e-30)
  }
}
