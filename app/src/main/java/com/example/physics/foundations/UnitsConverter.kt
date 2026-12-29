package com.example.physics.foundations

import kotlin.math.PI
import kotlin.math.log10
import kotlin.math.pow

/**
 * Dimensional exponents in the seven SI base dimensions (`L, M, T, I, Θ, N, J`) plus an explicit
 * tag bit for plane/solid angles so angular quantities are not accidentally conflated with plain
 * dimensionless scalars during unit conversion.
 */
data class SiDimension(
  val length: Int = 0,
  val mass: Int = 0,
  val time: Int = 0,
  val current: Int = 0,
  val temperature: Int = 0,
  val amount: Int = 0,
  val luminousIntensity: Int = 0,
  val angle: Int = 0,
  val solidAngle: Int = 0,
) {
  val isDimensionless: Boolean
    get() = length == 0 && mass == 0 && time == 0 && current == 0 &&
      temperature == 0 && amount == 0 && luminousIntensity == 0 &&
      angle == 0 && solidAngle == 0

  /** Returns the product dimension `this * other`. */
  operator fun times(other: SiDimension): SiDimension = SiDimension(
    length = length + other.length,
    mass = mass + other.mass,
    time = time + other.time,
    current = current + other.current,
    temperature = temperature + other.temperature,
    amount = amount + other.amount,
    luminousIntensity = luminousIntensity + other.luminousIntensity,
    angle = angle + other.angle,
    solidAngle = solidAngle + other.solidAngle,
  )

  /** Returns the quotient dimension `this / other`. */
  operator fun div(other: SiDimension): SiDimension = SiDimension(
    length = length - other.length,
    mass = mass - other.mass,
    time = time - other.time,
    current = current - other.current,
    temperature = temperature - other.temperature,
    amount = amount - other.amount,
    luminousIntensity = luminousIntensity - other.luminousIntensity,
    angle = angle - other.angle,
    solidAngle = solidAngle - other.solidAngle,
  )

  /** Raises every dimensional exponent to integer power [exponent]. */
  fun pow(exponent: Int): SiDimension = SiDimension(
    length = length * exponent,
    mass = mass * exponent,
    time = time * exponent,
    current = current * exponent,
    temperature = temperature * exponent,
    amount = amount * exponent,
    luminousIntensity = luminousIntensity * exponent,
    angle = angle * exponent,
    solidAngle = solidAngle * exponent,
  )

  /** Human-readable dimensional formula (e.g. `L¹ M¹ T⁻²`). */
  fun format(): String {
    val parts = buildList {
      fun addPart(sym: String, exp: Int) {
        if (exp != 0) add(if (exp == 1) sym else "$sym^$exp")
      }
      addPart("L", length)
      addPart("M", mass)
      addPart("T", time)
      addPart("I", current)
      addPart("Θ", temperature)
      addPart("N", amount)
      addPart("J", luminousIntensity)
      addPart("rad", angle)
      addPart("sr", solidAngle)
    }
    return if (parts.isEmpty()) "1" else parts.joinToString("·")
  }

  companion object {
    val DIMENSIONLESS = SiDimension()
    val LENGTH = SiDimension(length = 1)
    val AREA = SiDimension(length = 2)
    val VOLUME = SiDimension(length = 3)
    val WAVENUMBER = SiDimension(length = -1)
    val TIME = SiDimension(time = 1)
    val FREQUENCY = SiDimension(time = -1)
    val MASS = SiDimension(mass = 1)
    val DENSITY = SiDimension(mass = 1, length = -3)
    val VELOCITY = SiDimension(length = 1, time = -1)
    val ACCELERATION = SiDimension(length = 1, time = -2)
    val MOMENTUM = SiDimension(mass = 1, length = 1, time = -1)
    val FORCE = SiDimension(mass = 1, length = 1, time = -2)
    val ENERGY = SiDimension(mass = 1, length = 2, time = -2)
    val ANGULAR_MOMENTUM = SiDimension(mass = 1, length = 2, time = -1)
    val INERTIA = SiDimension(mass = 1, length = 2)
    val POWER = SiDimension(mass = 1, length = 2, time = -3)
    val PRESSURE = SiDimension(mass = 1, length = -1, time = -2)
    val DYNAMIC_VISCOSITY = SiDimension(mass = 1, length = -1, time = -1)
    val KINEMATIC_VISCOSITY = SiDimension(length = 2, time = -1)
    val ANGLE = SiDimension(angle = 1)
    val SOLID_ANGLE = SiDimension(solidAngle = 1)
    val CURRENT = SiDimension(current = 1)
    val CHARGE = SiDimension(current = 1, time = 1)
    val VOLTAGE = SiDimension(mass = 1, length = 2, time = -3, current = -1)
    val ELECTRIC_FIELD = SiDimension(mass = 1, length = 1, time = -3, current = -1)
    val RESISTANCE = SiDimension(mass = 1, length = 2, time = -3, current = -2)
    val CONDUCTANCE = SiDimension(mass = -1, length = -2, time = 3, current = 2)
    val CAPACITANCE = SiDimension(mass = -1, length = -2, time = 4, current = 2)
    val INDUCTANCE = SiDimension(mass = 1, length = 2, time = -2, current = -2)
    val MAGNETIC_FLUX = SiDimension(mass = 1, length = 2, time = -2, current = -1)
    val MAGNETIC_FIELD = SiDimension(mass = 1, time = -2, current = -1)
    val TEMPERATURE = SiDimension(temperature = 1)
    val ENTROPY = SiDimension(mass = 1, length = 2, time = -2, temperature = -1)
    val SPECIFIC_HEAT = SiDimension(length = 2, time = -2, temperature = -1)
    val THERMAL_CONDUCTIVITY = SiDimension(mass = 1, length = 1, time = -3, temperature = -1)
    val AMOUNT = SiDimension(amount = 1)
  }
}

/**
 * Typed unit definition mapped to its coherent SI equivalent.
 *
 * All conversions go strictly through SI (`from.toSi(value) -> to.fromSi(siValue)`).
 * Affine temperature units (°C, °F) override [toSi] / [fromSi] with exact offset arithmetic and
 * intentionally cannot be used as multiplicative scale factors for temperature intervals; use
 * [UnitsConverter.convertTemperatureInterval] for `ΔT`.
 */
sealed class PhysicalUnit(
  val symbol: String,
  val name: String,
  val dimension: SiDimension,
) {
  abstract fun toSi(value: Double): Double
  abstract fun fromSi(siValue: Double): Double

  /** Linear multiplicative unit satisfying `value_SI = value * factorToSi`. */
  class LinearUnit(
    symbol: String,
    name: String,
    dimension: SiDimension,
    val factorToSi: Double,
  ) : PhysicalUnit(symbol, name, dimension) {
    init {
      require(factorToSi.isFinite() && factorToSi > 0.0) {
        "Unit $symbol factorToSi must be finite and > 0, got $factorToSi"
      }
    }

    override fun toSi(value: Double): Double = value * factorToSi
    override fun fromSi(siValue: Double): Double = siValue / factorToSi
  }

  /** Affine unit satisfying `value_SI = (value + offsetBeforeScale) * scaleToSi`. */
  class AffineUnit(
    symbol: String,
    name: String,
    dimension: SiDimension,
    val scaleToSi: Double,
    val offsetBeforeScale: Double,
  ) : PhysicalUnit(symbol, name, dimension) {
    init {
      require(scaleToSi.isFinite() && scaleToSi > 0.0) {
        "Unit $symbol scaleToSi must be finite and > 0, got $scaleToSi"
      }
      require(offsetBeforeScale.isFinite()) {
        "Unit $symbol offsetBeforeScale must be finite, got $offsetBeforeScale"
      }
    }

    override fun toSi(value: Double): Double = (value + offsetBeforeScale) * scaleToSi
    override fun fromSi(siValue: Double): Double = (siValue / scaleToSi) - offsetBeforeScale
  }
}

/** Explicit failure taxonomy for safe unit conversions. */
sealed interface UnitConversionFailure {
  data class DimensionMismatch(
    val from: PhysicalUnit,
    val to: PhysicalUnit,
  ) : UnitConversionFailure {
    override fun toString(): String =
      "Cannot convert ${from.symbol} [${from.dimension.format()}] to ${to.symbol} [${to.dimension.format()}]"
  }

  data class NonFiniteInput(val value: Double, val unit: PhysicalUnit) : UnitConversionFailure
  data class NonFiniteOutput(val value: Double, val from: PhysicalUnit, val to: PhysicalUnit) : UnitConversionFailure
  data class UnphysicalTemperature(val kelvin: Double) : UnitConversionFailure
}

/** Result wrapper returned by checked unit conversion routines. */
sealed interface UnitConversionResult<out T> {
  data class Ok<T>(val value: T) : UnitConversionResult<T>
  data class Err(val failure: UnitConversionFailure) : UnitConversionResult<Nothing>
}

/**
 * Pure-Kotlin unit conversion catalog covering mechanical, electrical, thermal, optical, and
 * atomic-physics units with strict dimensional checking.
 *
 * Design rules:
 * - Zero implicit conversions between distinct physical dimensions (e.g., `ENERGY` ↔ `FREQUENCY`,
 *   `ENERGY` ↔ `WAVELENGTH`, or `ANGLE` ↔ `DIMENSIONLESS`).
 * - Physical correspondence conversions (such as photon `E = hc/λ` or thermal `E = k_B T`) are
 *   provided only as explicitly named helper functions.
 * - Affine temperature conversions reject absolute temperatures below `0 K` (with a small
 *   floating-point grace band of `1e-12 K` so exact `-273.15 °C -> 0 K` succeeds).
 */
object UnitsConverter {
  private const val ABSOLUTE_ZERO_TOLERANCE_K = 1e-12

  // --- Length ---
  val METER = PhysicalUnit.LinearUnit("m", "meter", SiDimension.LENGTH, 1.0)
  val KILOMETER = PhysicalUnit.LinearUnit("km", "kilometer", SiDimension.LENGTH, 1e3)
  val CENTIMETER = PhysicalUnit.LinearUnit("cm", "centimeter", SiDimension.LENGTH, 1e-2)
  val MILLIMETER = PhysicalUnit.LinearUnit("mm", "millimeter", SiDimension.LENGTH, 1e-3)
  val MICROMETER = PhysicalUnit.LinearUnit("µm", "micrometer", SiDimension.LENGTH, 1e-6)
  val NANOMETER = PhysicalUnit.LinearUnit("nm", "nanometer", SiDimension.LENGTH, 1e-9)
  val PICOMETER = PhysicalUnit.LinearUnit("pm", "picometer", SiDimension.LENGTH, 1e-12)
  val FEMTOMETER = PhysicalUnit.LinearUnit("fm", "femtometer", SiDimension.LENGTH, 1e-15)
  val ANGSTROM = PhysicalUnit.LinearUnit("Å", "angstrom", SiDimension.LENGTH, 1e-10)
  val BOHR_RADIUS = PhysicalUnit.LinearUnit("a₀", "Bohr radius", SiDimension.LENGTH, PhysicalConstants.BOHR_RADIUS_A0)
  val INCH = PhysicalUnit.LinearUnit("in", "inch", SiDimension.LENGTH, 0.0254)
  val FOOT = PhysicalUnit.LinearUnit("ft", "foot", SiDimension.LENGTH, 0.3048)
  val MILE = PhysicalUnit.LinearUnit("mi", "international mile", SiDimension.LENGTH, 1609.344)
  val ASTRONOMICAL_UNIT = PhysicalUnit.LinearUnit("au", "astronomical unit", SiDimension.LENGTH, 149_597_870_700.0)
  val LIGHT_YEAR = PhysicalUnit.LinearUnit("ly", "Julian light-year", SiDimension.LENGTH, PhysicalConstants.SPEED_OF_LIGHT_C * 365.25 * 86_400.0)
  val PARSEC = PhysicalUnit.LinearUnit("pc", "parsec", SiDimension.LENGTH, 149_597_870_700.0 * (648_000.0 / PI))

  // --- Area & Volume ---
  val SQUARE_METER = PhysicalUnit.LinearUnit("m²", "square meter", SiDimension.AREA, 1.0)
  val SQUARE_CENTIMETER = PhysicalUnit.LinearUnit("cm²", "square centimeter", SiDimension.AREA, 1e-4)
  val SQUARE_MILLIMETER = PhysicalUnit.LinearUnit("mm²", "square millimeter", SiDimension.AREA, 1e-6)
  val BARN = PhysicalUnit.LinearUnit("b", "barn", SiDimension.AREA, 1e-28)
  val CUBIC_METER = PhysicalUnit.LinearUnit("m³", "cubic meter", SiDimension.VOLUME, 1.0)
  val LITER = PhysicalUnit.LinearUnit("L", "liter", SiDimension.VOLUME, 1e-3)
  val MILLILITER = PhysicalUnit.LinearUnit("mL", "milliliter", SiDimension.VOLUME, 1e-6)

  // --- Wavenumber ---
  val INV_METER = PhysicalUnit.LinearUnit("m⁻¹", "inverse meter", SiDimension.WAVENUMBER, 1.0)
  val INV_CENTIMETER = PhysicalUnit.LinearUnit("cm⁻¹", "inverse centimeter", SiDimension.WAVENUMBER, 100.0)

  // --- Time & Frequency ---
  val SECOND = PhysicalUnit.LinearUnit("s", "second", SiDimension.TIME, 1.0)
  val MILLISECOND = PhysicalUnit.LinearUnit("ms", "millisecond", SiDimension.TIME, 1e-3)
  val MICROSECOND = PhysicalUnit.LinearUnit("µs", "microsecond", SiDimension.TIME, 1e-6)
  val NANOSECOND = PhysicalUnit.LinearUnit("ns", "nanosecond", SiDimension.TIME, 1e-9)
  val PICOSECOND = PhysicalUnit.LinearUnit("ps", "picosecond", SiDimension.TIME, 1e-12)
  val FEMTOSECOND = PhysicalUnit.LinearUnit("fs", "femtosecond", SiDimension.TIME, 1e-15)
  val MINUTE = PhysicalUnit.LinearUnit("min", "minute", SiDimension.TIME, 60.0)
  val HOUR = PhysicalUnit.LinearUnit("h", "hour", SiDimension.TIME, 3600.0)
  val DAY = PhysicalUnit.LinearUnit("d", "day", SiDimension.TIME, 86_400.0)
  val JULIAN_YEAR = PhysicalUnit.LinearUnit("yr", "Julian year", SiDimension.TIME, 365.25 * 86_400.0)

  val HERTZ = PhysicalUnit.LinearUnit("Hz", "hertz", SiDimension.FREQUENCY, 1.0)
  val KILOHERTZ = PhysicalUnit.LinearUnit("kHz", "kilohertz", SiDimension.FREQUENCY, 1e3)
  val MEGAHERTZ = PhysicalUnit.LinearUnit("MHz", "megahertz", SiDimension.FREQUENCY, 1e6)
  val GIGAHERTZ = PhysicalUnit.LinearUnit("GHz", "gigahertz", SiDimension.FREQUENCY, 1e9)
  val TERAHERTZ = PhysicalUnit.LinearUnit("THz", "terahertz", SiDimension.FREQUENCY, 1e12)

  // --- Mass & Density ---
  val KILOGRAM = PhysicalUnit.LinearUnit("kg", "kilogram", SiDimension.MASS, 1.0)
  val GRAM = PhysicalUnit.LinearUnit("g", "gram", SiDimension.MASS, 1e-3)
  val MILLIGRAM = PhysicalUnit.LinearUnit("mg", "milligram", SiDimension.MASS, 1e-6)
  val TONNE = PhysicalUnit.LinearUnit("t", "metric tonne", SiDimension.MASS, 1e3)
  val POUND = PhysicalUnit.LinearUnit("lb", "avoirdupois pound", SiDimension.MASS, 0.453_592_37)
  val ATOMIC_MASS_UNIT = PhysicalUnit.LinearUnit("u", "unified atomic mass unit", SiDimension.MASS, PhysicalConstants.ATOMIC_MASS_CONSTANT_KG)
  val ELECTRON_MASS_UNIT = PhysicalUnit.LinearUnit("m_e", "electron mass", SiDimension.MASS, PhysicalConstants.ELECTRON_MASS_KG)
  val EV_OVER_C2 = PhysicalUnit.LinearUnit("eV/c²", "electron-volt per c²", SiDimension.MASS, PhysicalConstants.ELECTRON_VOLT_IN_JOULES / (PhysicalConstants.SPEED_OF_LIGHT_C * PhysicalConstants.SPEED_OF_LIGHT_C))
  val MEV_OVER_C2 = PhysicalUnit.LinearUnit("MeV/c²", "megaelectron-volt per c²", SiDimension.MASS, 1e6 * PhysicalConstants.ELECTRON_VOLT_IN_JOULES / (PhysicalConstants.SPEED_OF_LIGHT_C * PhysicalConstants.SPEED_OF_LIGHT_C))
  val GEV_OVER_C2 = PhysicalUnit.LinearUnit("GeV/c²", "gigaelectron-volt per c²", SiDimension.MASS, 1e9 * PhysicalConstants.ELECTRON_VOLT_IN_JOULES / (PhysicalConstants.SPEED_OF_LIGHT_C * PhysicalConstants.SPEED_OF_LIGHT_C))

  val KG_PER_M3 = PhysicalUnit.LinearUnit("kg/m³", "kilogram per cubic meter", SiDimension.DENSITY, 1.0)
  val G_PER_CM3 = PhysicalUnit.LinearUnit("g/cm³", "gram per cubic centimeter", SiDimension.DENSITY, 1e3)

  // --- Mechanics ---
  val M_PER_S = PhysicalUnit.LinearUnit("m/s", "meter per second", SiDimension.VELOCITY, 1.0)
  val KM_PER_H = PhysicalUnit.LinearUnit("km/h", "kilometer per hour", SiDimension.VELOCITY, 1.0 / 3.6)
  val CM_PER_S = PhysicalUnit.LinearUnit("cm/s", "centimeter per second", SiDimension.VELOCITY, 1e-2)
  val MPH = PhysicalUnit.LinearUnit("mph", "mile per hour", SiDimension.VELOCITY, 0.447_04)
  val KNOT = PhysicalUnit.LinearUnit("kn", "knot", SiDimension.VELOCITY, 1852.0 / 3600.0)

  val NEWTON = PhysicalUnit.LinearUnit("N", "newton", SiDimension.FORCE, 1.0)
  val MILLINEWTON = PhysicalUnit.LinearUnit("mN", "millinewton", SiDimension.FORCE, 1e-3)
  val KILONEWTON = PhysicalUnit.LinearUnit("kN", "kilonewton", SiDimension.FORCE, 1e3)
  val DYNE = PhysicalUnit.LinearUnit("dyn", "dyne", SiDimension.FORCE, 1e-5)
  val POUND_FORCE = PhysicalUnit.LinearUnit("lbf", "pound-force", SiDimension.FORCE, 0.453_592_37 * PhysicalConstants.STANDARD_GRAVITY_G0)

  val JOULE = PhysicalUnit.LinearUnit("J", "joule", SiDimension.ENERGY, 1.0)
  val MILLIJOULE = PhysicalUnit.LinearUnit("mJ", "millijoule", SiDimension.ENERGY, 1e-3)
  val KILOJOULE = PhysicalUnit.LinearUnit("kJ", "kilojoule", SiDimension.ENERGY, 1e3)
  val MEGAJOULE = PhysicalUnit.LinearUnit("MJ", "megajoule", SiDimension.ENERGY, 1e6)
  val ERG = PhysicalUnit.LinearUnit("erg", "erg", SiDimension.ENERGY, 1e-7)
  val CALORIE_TH = PhysicalUnit.LinearUnit("cal", "thermochemical calorie", SiDimension.ENERGY, 4.184)
  val KILOCALORIE_TH = PhysicalUnit.LinearUnit("kcal", "thermochemical kilocalorie", SiDimension.ENERGY, 4184.0)
  val WATT_HOUR = PhysicalUnit.LinearUnit("Wh", "watt-hour", SiDimension.ENERGY, 3600.0)
  val KILOWATT_HOUR = PhysicalUnit.LinearUnit("kWh", "kilowatt-hour", SiDimension.ENERGY, 3.6e6)
  val ELECTRON_VOLT = PhysicalUnit.LinearUnit("eV", "electron-volt", SiDimension.ENERGY, PhysicalConstants.ELECTRON_VOLT_IN_JOULES)
  val MILLI_EV = PhysicalUnit.LinearUnit("meV", "millielectron-volt", SiDimension.ENERGY, 1e-3 * PhysicalConstants.ELECTRON_VOLT_IN_JOULES)
  val KILO_EV = PhysicalUnit.LinearUnit("keV", "kiloelectron-volt", SiDimension.ENERGY, 1e3 * PhysicalConstants.ELECTRON_VOLT_IN_JOULES)
  val MEGA_EV = PhysicalUnit.LinearUnit("MeV", "megaelectron-volt", SiDimension.ENERGY, 1e6 * PhysicalConstants.ELECTRON_VOLT_IN_JOULES)
  val GIGA_EV = PhysicalUnit.LinearUnit("GeV", "gigaelectron-volt", SiDimension.ENERGY, 1e9 * PhysicalConstants.ELECTRON_VOLT_IN_JOULES)
  val TERA_EV = PhysicalUnit.LinearUnit("TeV", "teraelectron-volt", SiDimension.ENERGY, 1e12 * PhysicalConstants.ELECTRON_VOLT_IN_JOULES)
  val HARTREE = PhysicalUnit.LinearUnit("E_h", "hartree", SiDimension.ENERGY, PhysicalConstants.HARTREE_ENERGY_J)
  val RYDBERG = PhysicalUnit.LinearUnit("Ry", "rydberg energy", SiDimension.ENERGY, 0.5 * PhysicalConstants.HARTREE_ENERGY_J)

  val WATT = PhysicalUnit.LinearUnit("W", "watt", SiDimension.POWER, 1.0)
  val MILLIWATT = PhysicalUnit.LinearUnit("mW", "milliwatt", SiDimension.POWER, 1e-3)
  val MICROWATT = PhysicalUnit.LinearUnit("µW", "microwatt", SiDimension.POWER, 1e-6)
  val KILOWATT = PhysicalUnit.LinearUnit("kW", "kilowatt", SiDimension.POWER, 1e3)
  val MEGAWATT = PhysicalUnit.LinearUnit("MW", "megawatt", SiDimension.POWER, 1e6)
  val HORSEPOWER_MECH = PhysicalUnit.LinearUnit("hp", "mechanical horsepower", SiDimension.POWER, 745.699_871_582_270_2)

  val PASCAL = PhysicalUnit.LinearUnit("Pa", "pascal", SiDimension.PRESSURE, 1.0)
  val KILOPASCAL = PhysicalUnit.LinearUnit("kPa", "kilopascal", SiDimension.PRESSURE, 1e3)
  val MEGAPASCAL = PhysicalUnit.LinearUnit("MPa", "megapascal", SiDimension.PRESSURE, 1e6)
  val BAR = PhysicalUnit.LinearUnit("bar", "bar", SiDimension.PRESSURE, 1e5)
  val MILLIBAR = PhysicalUnit.LinearUnit("mbar", "millibar", SiDimension.PRESSURE, 100.0)
  val ATMOSPHERE = PhysicalUnit.LinearUnit("atm", "standard atmosphere", SiDimension.PRESSURE, PhysicalConstants.STANDARD_ATMOSPHERE_ATM)
  val TORR = PhysicalUnit.LinearUnit("Torr", "torr", SiDimension.PRESSURE, PhysicalConstants.STANDARD_ATMOSPHERE_ATM / 760.0)
  val PSI = PhysicalUnit.LinearUnit("psi", "pound per square inch", SiDimension.PRESSURE, (0.453_592_37 * PhysicalConstants.STANDARD_GRAVITY_G0) / (0.0254 * 0.0254))

  val PA_SECOND = PhysicalUnit.LinearUnit("Pa·s", "pascal-second", SiDimension.DYNAMIC_VISCOSITY, 1.0)
  val CENTIPOISE = PhysicalUnit.LinearUnit("cP", "centipoise", SiDimension.DYNAMIC_VISCOSITY, 1e-3)
  val M2_PER_S = PhysicalUnit.LinearUnit("m²/s", "square meter per second", SiDimension.KINEMATIC_VISCOSITY, 1.0)
  val CENTISTOKES = PhysicalUnit.LinearUnit("cSt", "centistokes", SiDimension.KINEMATIC_VISCOSITY, 1e-6)

  // --- Angle ---
  val RADIAN = PhysicalUnit.LinearUnit("rad", "radian", SiDimension.ANGLE, 1.0)
  val MILLIRADIAN = PhysicalUnit.LinearUnit("mrad", "milliradian", SiDimension.ANGLE, 1e-3)
  val DEGREE = PhysicalUnit.LinearUnit("°", "degree", SiDimension.ANGLE, PI / 180.0)
  val ARCMINUTE = PhysicalUnit.LinearUnit("′", "arcminute", SiDimension.ANGLE, PI / (180.0 * 60.0))
  val ARCSECOND = PhysicalUnit.LinearUnit("″", "arcsecond", SiDimension.ANGLE, PI / (180.0 * 3600.0))
  val REVOLUTION = PhysicalUnit.LinearUnit("rev", "revolution", SiDimension.ANGLE, 2.0 * PI)
  val STERADIAN = PhysicalUnit.LinearUnit("sr", "steradian", SiDimension.SOLID_ANGLE, 1.0)

  // --- Electromagnetism ---
  val COULOMB = PhysicalUnit.LinearUnit("C", "coulomb", SiDimension.CHARGE, 1.0)
  val MILLICOULOMB = PhysicalUnit.LinearUnit("mC", "millicoulomb", SiDimension.CHARGE, 1e-3)
  val MICROCOULOMB = PhysicalUnit.LinearUnit("µC", "microcoulomb", SiDimension.CHARGE, 1e-6)
  val NANOCOULOMB = PhysicalUnit.LinearUnit("nC", "nanocoulomb", SiDimension.CHARGE, 1e-9)
  val PICOCOULOMB = PhysicalUnit.LinearUnit("pC", "picocoulomb", SiDimension.CHARGE, 1e-12)
  val ELEMENTARY_CHARGE = PhysicalUnit.LinearUnit("e", "elementary charge", SiDimension.CHARGE, PhysicalConstants.ELEMENTARY_CHARGE_E)

  val AMPERE = PhysicalUnit.LinearUnit("A", "ampere", SiDimension.CURRENT, 1.0)
  val MILLIAMPERE = PhysicalUnit.LinearUnit("mA", "milliampere", SiDimension.CURRENT, 1e-3)
  val MICROAMPERE = PhysicalUnit.LinearUnit("µA", "microampere", SiDimension.CURRENT, 1e-6)
  val NANOAMPERE = PhysicalUnit.LinearUnit("nA", "nanoampere", SiDimension.CURRENT, 1e-9)

  val VOLT = PhysicalUnit.LinearUnit("V", "volt", SiDimension.VOLTAGE, 1.0)
  val MILLIVOLT = PhysicalUnit.LinearUnit("mV", "millivolt", SiDimension.VOLTAGE, 1e-3)
  val KILOVOLT = PhysicalUnit.LinearUnit("kV", "kilovolt", SiDimension.VOLTAGE, 1e3)
  val MEGAVOLT = PhysicalUnit.LinearUnit("MV", "megavolt", SiDimension.VOLTAGE, 1e6)

  val OHM = PhysicalUnit.LinearUnit("Ω", "ohm", SiDimension.RESISTANCE, 1.0)
  val KILOOHM = PhysicalUnit.LinearUnit("kΩ", "kiloohm", SiDimension.RESISTANCE, 1e3)
  val MEGAOHM = PhysicalUnit.LinearUnit("MΩ", "megaohm", SiDimension.RESISTANCE, 1e6)

  val SIEMENS = PhysicalUnit.LinearUnit("S", "siemens", SiDimension.CONDUCTANCE, 1.0)

  val FARAD = PhysicalUnit.LinearUnit("F", "farad", SiDimension.CAPACITANCE, 1.0)
  val MILLIFARAD = PhysicalUnit.LinearUnit("mF", "millifarad", SiDimension.CAPACITANCE, 1e-3)
  val MICROFARAD = PhysicalUnit.LinearUnit("µF", "microfarad", SiDimension.CAPACITANCE, 1e-6)
  val NANOFARAD = PhysicalUnit.LinearUnit("nF", "nanofarad", SiDimension.CAPACITANCE, 1e-9)
  val PICOFARAD = PhysicalUnit.LinearUnit("pF", "picofarad", SiDimension.CAPACITANCE, 1e-12)

  val HENRY = PhysicalUnit.LinearUnit("H", "henry", SiDimension.INDUCTANCE, 1.0)
  val MILLIHENRY = PhysicalUnit.LinearUnit("mH", "millihenry", SiDimension.INDUCTANCE, 1e-3)
  val MICROHENRY = PhysicalUnit.LinearUnit("µH", "microhenry", SiDimension.INDUCTANCE, 1e-6)
  val NANOHENRY = PhysicalUnit.LinearUnit("nH", "nanohenry", SiDimension.INDUCTANCE, 1e-9)

  val TESLA = PhysicalUnit.LinearUnit("T", "tesla", SiDimension.MAGNETIC_FIELD, 1.0)
  val MILLITESLA = PhysicalUnit.LinearUnit("mT", "millitesla", SiDimension.MAGNETIC_FIELD, 1e-3)
  val MICROTESLA = PhysicalUnit.LinearUnit("µT", "microtesla", SiDimension.MAGNETIC_FIELD, 1e-6)
  val NANOTESLA = PhysicalUnit.LinearUnit("nT", "nanotesla", SiDimension.MAGNETIC_FIELD, 1e-9)
  val GAUSS = PhysicalUnit.LinearUnit("G", "gauss", SiDimension.MAGNETIC_FIELD, 1e-4)

  val WEBER = PhysicalUnit.LinearUnit("Wb", "weber", SiDimension.MAGNETIC_FLUX, 1.0)
  val VOLT_PER_METER = PhysicalUnit.LinearUnit("V/m", "volt per meter", SiDimension.ELECTRIC_FIELD, 1.0)
  val KV_PER_CM = PhysicalUnit.LinearUnit("kV/cm", "kilovolt per centimeter", SiDimension.ELECTRIC_FIELD, 1e5)

  // --- Temperature (absolute affine units) ---
  val KELVIN = PhysicalUnit.AffineUnit("K", "kelvin", SiDimension.TEMPERATURE, 1.0, 0.0)
  val CELSIUS = PhysicalUnit.AffineUnit("°C", "degree Celsius", SiDimension.TEMPERATURE, 1.0, 273.15)
  val FAHRENHEIT = PhysicalUnit.AffineUnit("°F", "degree Fahrenheit", SiDimension.TEMPERATURE, 5.0 / 9.0, 459.67)
  val RANKINE = PhysicalUnit.AffineUnit("°R", "degree Rankine", SiDimension.TEMPERATURE, 5.0 / 9.0, 0.0)

  // --- Thermal properties ---
  val J_PER_KG_K = PhysicalUnit.LinearUnit("J/(kg·K)", "joule per kilogram-kelvin", SiDimension.SPECIFIC_HEAT, 1.0)
  val CAL_PER_G_K = PhysicalUnit.LinearUnit("cal/(g·K)", "calorie per gram-kelvin", SiDimension.SPECIFIC_HEAT, 4184.0)
  val W_PER_M_K = PhysicalUnit.LinearUnit("W/(m·K)", "watt per meter-kelvin", SiDimension.THERMAL_CONDUCTIVITY, 1.0)

  val MOLE = PhysicalUnit.LinearUnit("mol", "mole", SiDimension.AMOUNT, 1.0)
  val MILLIMOLE = PhysicalUnit.LinearUnit("mmol", "millimole", SiDimension.AMOUNT, 1e-3)

  /**
   * Checked conversion from [from] to [to]. Returns [UnitConversionResult.Err] if input is
   * non-finite, dimensions are incompatible, an absolute temperature falls below `0 K`, or output
   * overflows.
   */
  fun tryConvert(value: Double, from: PhysicalUnit, to: PhysicalUnit): UnitConversionResult<Double> {
    if (!value.isFinite()) {
      return UnitConversionResult.Err(UnitConversionFailure.NonFiniteInput(value, from))
    }
    if (from.dimension != to.dimension) {
      return UnitConversionResult.Err(UnitConversionFailure.DimensionMismatch(from, to))
    }
    val si = from.toSi(value)
    if (!si.isFinite()) {
      return UnitConversionResult.Err(UnitConversionFailure.NonFiniteOutput(si, from, to))
    }
    if (from.dimension == SiDimension.TEMPERATURE && si < -ABSOLUTE_ZERO_TOLERANCE_K) {
      return UnitConversionResult.Err(UnitConversionFailure.UnphysicalTemperature(si))
    }
    val clampedSi = if (from.dimension == SiDimension.TEMPERATURE && si < 0.0) 0.0 else si
    val result = to.fromSi(clampedSi)
    if (!result.isFinite()) {
      return UnitConversionResult.Err(UnitConversionFailure.NonFiniteOutput(result, from, to))
    }
    val canonical = if (result == 0.0) 0.0 else result
    return UnitConversionResult.Ok(canonical)
  }

  /**
   * Converts [value] from [from] to [to], throwing [IllegalArgumentException] on dimensional
   * mismatch, non-finite input/output, or absolute temperatures below `0 K`.
   */
  fun convert(value: Double, from: PhysicalUnit, to: PhysicalUnit): Double =
    when (val res = tryConvert(value, from, to)) {
      is UnitConversionResult.Ok -> res.value
      is UnitConversionResult.Err -> throw IllegalArgumentException(res.failure.toString())
    }

  /**
   * Converts a temperature **interval** (`ΔT`, ignoring affine zero-point offsets).
   * Example: `1 °C` interval = `1 K` = `1.8 °F` = `1.8 °R`.
   */
  fun convertTemperatureInterval(
    delta: Double,
    from: PhysicalUnit.AffineUnit,
    to: PhysicalUnit.AffineUnit,
  ): Double {
    require(delta.isFinite()) { "Temperature interval must be finite, got $delta" }
    require(from.dimension == SiDimension.TEMPERATURE && to.dimension == SiDimension.TEMPERATURE) {
      "Both units must have temperature dimension"
    }
    val result = (delta * from.scaleToSi) / to.scaleToSi
    require(result.isFinite()) { "Temperature interval conversion overflowed" }
    return if (result == 0.0) 0.0 else result
  }

  // ---------------------------------------------------------------------------
  // Explicit physical-law correspondences (never performed implicitly)
  // ---------------------------------------------------------------------------

  /** Photon energy in joules `E = hc / λ` from vacuum wavelength in meters (`λ > 0`). */
  fun photonEnergyJFromWavelengthM(wavelengthM: Double): Double {
    require(wavelengthM.isFinite() && wavelengthM > 0.0) { "wavelengthM must be finite and > 0" }
    return (PhysicalConstants.PLANCK_CONSTANT_H * PhysicalConstants.SPEED_OF_LIGHT_C) / wavelengthM
  }

  /** Vacuum wavelength in meters `λ = hc / E` from photon energy in joules (`E > 0`). */
  fun wavelengthMFromPhotonEnergyJ(energyJ: Double): Double {
    require(energyJ.isFinite() && energyJ > 0.0) { "energyJ must be finite and > 0" }
    return (PhysicalConstants.PLANCK_CONSTANT_H * PhysicalConstants.SPEED_OF_LIGHT_C) / energyJ
  }

  /** Photon energy in eV from vacuum wavelength in nm (`λ > 0`). */
  fun photonEnergyEvFromWavelengthNm(wavelengthNm: Double): Double =
    convert(photonEnergyJFromWavelengthM(wavelengthNm * 1e-9), JOULE, ELECTRON_VOLT)

  /** Vacuum wavelength in nm from photon energy in eV (`E > 0`). */
  fun wavelengthNmFromPhotonEnergyEv(energyEv: Double): Double =
    wavelengthMFromPhotonEnergyJ(convert(energyEv, ELECTRON_VOLT, JOULE)) * 1e9

  /** Photon energy in joules `E = hν` from frequency in Hz (`ν >= 0`). */
  fun photonEnergyJFromFrequencyHz(frequencyHz: Double): Double {
    require(frequencyHz.isFinite() && frequencyHz >= 0.0) { "frequencyHz must be finite and >= 0" }
    return PhysicalConstants.PLANCK_CONSTANT_H * frequencyHz
  }

  /** Photon frequency in Hz `ν = E / h` from energy in joules (`E >= 0`). */
  fun frequencyHzFromPhotonEnergyJ(energyJ: Double): Double {
    require(energyJ.isFinite() && energyJ >= 0.0) { "energyJ must be finite and >= 0" }
    return energyJ / PhysicalConstants.PLANCK_CONSTANT_H
  }

  /** Spectroscopic wavenumber in `cm⁻¹` (`1 / λ_cm`) from vacuum wavelength in nm (`λ > 0`). */
  fun wavenumberInvCmFromWavelengthNm(wavelengthNm: Double): Double {
    require(wavelengthNm.isFinite() && wavelengthNm > 0.0) { "wavelengthNm must be finite and > 0" }
    return 1e7 / wavelengthNm
  }

  /** Vacuum wavelength in nm from spectroscopic wavenumber in `cm⁻¹` (`ν̃ > 0`). */
  fun wavelengthNmFromWavenumberInvCm(wavenumberInvCm: Double): Double {
    require(wavenumberInvCm.isFinite() && wavenumberInvCm > 0.0) { "wavenumberInvCm must be finite and > 0" }
    return 1e7 / wavenumberInvCm
  }

  /** Thermal energy equivalent `k_B T` in joules (`T >= 0 K`). */
  fun thermalEnergyJFromTemperatureK(temperatureK: Double): Double {
    require(temperatureK.isFinite() && temperatureK >= 0.0) { "temperatureK must be finite and >= 0" }
    return PhysicalConstants.BOLTZMANN_CONSTANT_KB * temperatureK
  }

  /** Equivalent temperature `E / k_B` in kelvin (`E >= 0 J`). */
  fun temperatureKFromThermalEnergyJ(energyJ: Double): Double {
    require(energyJ.isFinite() && energyJ >= 0.0) { "energyJ must be finite and >= 0" }
    return energyJ / PhysicalConstants.BOLTZMANN_CONSTANT_KB
  }

  /** Thermal energy equivalent `k_B T` in eV (`T >= 0 K`). */
  fun thermalEnergyEvFromTemperatureK(temperatureK: Double): Double =
    convert(thermalEnergyJFromTemperatureK(temperatureK), JOULE, ELECTRON_VOLT)

  /** Converts power ratio `P / P₀ > 0` to decibels `10 log₁₀(P / P₀)`. */
  fun decibelsFromPowerRatio(powerRatio: Double): Double {
    require(powerRatio.isFinite() && powerRatio > 0.0) { "powerRatio must be finite and > 0" }
    return 10.0 * log10(powerRatio)
  }

  /** Converts decibels to power ratio `10^(dB / 10)`. */
  fun powerRatioFromDecibels(db: Double): Double {
    require(db.isFinite()) { "db must be finite" }
    return 10.0.pow(db / 10.0)
  }

  /** Converts amplitude ratio `A / A₀ > 0` to decibels `20 log₁₀(A / A₀)`. */
  fun decibelsFromAmplitudeRatio(amplitudeRatio: Double): Double {
    require(amplitudeRatio.isFinite() && amplitudeRatio > 0.0) { "amplitudeRatio must be finite and > 0" }
    return 20.0 * log10(amplitudeRatio)
  }
}
