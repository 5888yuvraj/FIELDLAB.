package com.example.ui.mechanics

import androidx.annotation.StringRes
import com.example.R

/** Topic filters inside the Mechanics (`M-A` Kinematics) Precision Bench workspace. */
enum class MechanicsModeGroup(@param:StringRes val labelRes: Int) {
  ALL(R.string.mech_group_all),
  LINEAR(R.string.mech_group_linear),
  GRAPHS(R.string.mech_group_graphs),
  MULTI_D(R.string.mech_group_multi_d),
  PROJECTILES(R.string.mech_group_projectiles),
  CIRCULAR_POLAR(R.string.mech_group_circular_polar),
}

/** Right-docked (tablet) or modal-sheet (compact) inspector tabs. */
enum class MechanicsInspectorTab(@param:StringRes val labelRes: Int) {
  CONTROLS(R.string.mech_tab_controls),
  MEASUREMENTS(R.string.mech_tab_measurements),
  THEORY(R.string.mech_tab_theory),
}

/** Interactive presets offered for key Kinematics concepts. */
enum class MechanicsPreset(val label: String) {
  // M1
  UNIDIRECTIONAL("Straight"),
  OUT_AND_BACK("Reversal"),
  CLOSED_LOOP("Closed Loop"),
  // M10
  ZERO_DRIFT("Zero Drift"),
  STRAIGHT_AIM("Straight Aim"),
  DOWNSTREAM("Downstream"),
  // M14–M16
  EARTH_G("Earth 9.81"),
  MOON_G("Moon 1.62"),
  MARS_G("Mars 3.72"),
  ANGLE_45("45° Max Range"),
}

/**
 * Authoritative enum covering all 20 concepts in Branch `M`, Group **`M-A` — Kinematics**
 * (`M1–M20`) backed by [com.example.physics.mechanics.KinematicsLabEngine].
 */
enum class MechanicsMode(
  val curriculumId: String,
  val group: MechanicsModeGroup,
  @param:StringRes val titleRes: Int,
  @param:StringRes val shortLabelRes: Int,
  @param:StringRes val summaryRes: Int,
  val engineName: String,
  val formula: String,
  val assumptions: String,
  val searchKeywords: String,
) {
  DISTANCE_DISPLACEMENT(
    curriculumId = "M1",
    group = MechanicsModeGroup.LINEAR,
    titleRes = R.string.mech_m1_title,
    shortLabelRes = R.string.mech_m1_short,
    summaryRes = R.string.mech_m1_summary,
    engineName = "KinematicsLabEngine",
    formula = "d = Σ|Δsᵢ|,  Δr = r_f − r₀,  d ≥ |Δr|",
    assumptions = "Piecewise straight segments in 2D plane; scalar path length vs vector net change.",
    searchKeywords = "distance displacement path length scalar vector closed loop m1",
  ),
  SPEED_VELOCITY(
    curriculumId = "M2",
    group = MechanicsModeGroup.LINEAR,
    titleRes = R.string.mech_m2_title,
    shortLabelRes = R.string.mech_m2_short,
    summaryRes = R.string.mech_m2_summary,
    engineName = "KinematicsLabEngine",
    formula = "v = dx/dt,  v_avg = Δx/Δt,  s_avg = d/Δt",
    assumptions = "1D rectilinear motion; smooth differentiable trajectory.",
    searchKeywords = "speed velocity instantaneous average secant tangent m2",
  ),
  ACCELERATION(
    curriculumId = "M3",
    group = MechanicsModeGroup.LINEAR,
    titleRes = R.string.mech_m3_title,
    shortLabelRes = R.string.mech_m3_short,
    summaryRes = R.string.mech_m3_summary,
    engineName = "KinematicsLabEngine",
    formula = "a(t) = dv/dt = a₀ + j t,  speeding up ⇔ a·v > 0",
    assumptions = "1D motion with optional constant jerk j = da/dt.",
    searchKeywords = "acceleration jerk speeding slowing deceleration m3",
  ),
  UNIFORM_MOTION(
    curriculumId = "M4",
    group = MechanicsModeGroup.LINEAR,
    titleRes = R.string.mech_m4_title,
    shortLabelRes = R.string.mech_m4_short,
    summaryRes = R.string.mech_m4_summary,
    engineName = "Kinematics",
    formula = "x(t) = x₀ + v t,  a = 0",
    assumptions = "Constant velocity along a straight line; zero net force regime.",
    searchKeywords = "uniform motion constant velocity zero acceleration linear m4",
  ),
  NON_UNIFORM_MOTION(
    curriculumId = "M5",
    group = MechanicsModeGroup.LINEAR,
    titleRes = R.string.mech_m5_title,
    shortLabelRes = R.string.mech_m5_short,
    summaryRes = R.string.mech_m5_summary,
    engineName = "Kinematics",
    formula = "x(t) = x₀ + v₀t + A sin(2πf t)",
    assumptions = "Smoothly varying velocity with turning points; constant-a SUVAT does not apply.",
    searchKeywords = "non-uniform variable velocity oscillation turning point m5",
  ),
  POSITION_TIME_GRAPH(
    curriculumId = "M6",
    group = MechanicsModeGroup.GRAPHS,
    titleRes = R.string.mech_m6_title,
    shortLabelRes = R.string.mech_m6_short,
    summaryRes = R.string.mech_m6_summary,
    engineName = "Kinematics",
    formula = "slope(x–t) = dx/dt = v,  concavity = sign(a)",
    assumptions = "Constant acceleration parabola; tangent matches instantaneous velocity.",
    searchKeywords = "position time graph xt slope tangent secant concavity m6",
  ),
  VELOCITY_TIME_GRAPH(
    curriculumId = "M7",
    group = MechanicsModeGroup.GRAPHS,
    titleRes = R.string.mech_m7_title,
    shortLabelRes = R.string.mech_m7_short,
    summaryRes = R.string.mech_m7_summary,
    engineName = "Quadrature.adaptiveSimpson",
    formula = "Δx = ∫ v(t) dt,  d = ∫ |v(t)| dt,  slope = a",
    assumptions = "Adaptive Simpson quadrature over sampled 1D velocity curve.",
    searchKeywords = "velocity time graph vt area integral displacement distance m7",
  ),
  ACCELERATION_TIME_GRAPH(
    curriculumId = "M8",
    group = MechanicsModeGroup.GRAPHS,
    titleRes = R.string.mech_m8_title,
    shortLabelRes = R.string.mech_m8_short,
    summaryRes = R.string.mech_m8_summary,
    engineName = "Quadrature.adaptiveSimpson",
    formula = "Δv = ∫ a(t) dt,  v(t) = v₀ + Δv",
    assumptions = "Initial velocity v₀ is required in addition to area under a(t).",
    searchKeywords = "acceleration time graph at area integral delta v m8",
  ),
  EQUATIONS_OF_MOTION(
    curriculumId = "M9",
    group = MechanicsModeGroup.LINEAR,
    titleRes = R.string.mech_m9_title,
    shortLabelRes = R.string.mech_m9_short,
    summaryRes = R.string.mech_m9_summary,
    engineName = "Kinematics.uniformAcceleration",
    formula = "v = v₀+at,  Δx = v₀t+½at²,  v² = v₀²+2aΔx",
    assumptions = "Strictly valid only when acceleration a is constant across the full interval.",
    searchKeywords = "suvat equations of motion constant acceleration kinematics m9",
  ),
  RELATIVE_MOTION(
    curriculumId = "M10",
    group = MechanicsModeGroup.MULTI_D,
    titleRes = R.string.mech_m10_title,
    shortLabelRes = R.string.mech_m10_short,
    summaryRes = R.string.mech_m10_summary,
    engineName = "Kinematics.relativeVector",
    formula = "v_{A/G} = v_{A/F} + v_{F/G}",
    assumptions = "Galilean frame addition (speeds ≪ c) in a uniform steady river current.",
    searchKeywords = "relative motion galilean river swimmer boat drift frame m10",
  ),
  MOTION_1D(
    curriculumId = "M11",
    group = MechanicsModeGroup.LINEAR,
    titleRes = R.string.mech_m11_title,
    shortLabelRes = R.string.mech_m11_short,
    summaryRes = R.string.mech_m11_summary,
    engineName = "Kinematics",
    formula = "y(t) = y₀ + v₀t − ½gt²,  a_y = −g",
    assumptions = "1D vertical free fall in vacuum with g = 9.80665 m/s².",
    searchKeywords = "one dimensional 1d vertical free fall gravity apex m11",
  ),
  MOTION_2D(
    curriculumId = "M12",
    group = MechanicsModeGroup.MULTI_D,
    titleRes = R.string.mech_m12_title,
    shortLabelRes = R.string.mech_m12_short,
    summaryRes = R.string.mech_m12_summary,
    engineName = "Kinematics.uniformAcceleration",
    formula = "r(t) = r₀ + v₀t + ½at²,  a = a_∥ t̂ + a_⊥ n̂",
    assumptions = "Independent x and y constant-acceleration motion in a plane.",
    searchKeywords = "two dimensional 2d vector acceleration tangential normal m12",
  ),
  MOTION_3D(
    curriculumId = "M13",
    group = MechanicsModeGroup.MULTI_D,
    titleRes = R.string.mech_m13_title,
    shortLabelRes = R.string.mech_m13_short,
    summaryRes = R.string.mech_m13_summary,
    engineName = "Kinematics.sampleParametricTrajectory",
    formula = "r(t) = (R cos ωt, R sin ωt, v_z t)",
    assumptions = "Isometric projection of a 3D circular helix with xy ground shadow.",
    searchKeywords = "three dimensional 3d helix parametric space curve projection m13",
  ),
  PROJECTILE_MOTION(
    curriculumId = "M14",
    group = MechanicsModeGroup.PROJECTILES,
    titleRes = R.string.mech_m14_title,
    shortLabelRes = R.string.mech_m14_short,
    summaryRes = R.string.mech_m14_summary,
    engineName = "Kinematics.projectileWithQuadraticDrag",
    formula = "m a = m g − k|v|v  (vs ideal a = g)",
    assumptions = "Compares exact vacuum parabola with Dormand–Prince 5(4) quadratic air drag.",
    searchKeywords = "projectile motion trajectory vacuum quadratic air drag rk45 m14",
  ),
  HORIZONTAL_PROJECTILE(
    curriculumId = "M15",
    group = MechanicsModeGroup.PROJECTILES,
    titleRes = R.string.mech_m15_title,
    shortLabelRes = R.string.mech_m15_short,
    summaryRes = R.string.mech_m15_summary,
    engineName = "Kinematics.projectileVacuum",
    formula = "t = √(2h/g),  x = v₀ t,  θ = 0°",
    assumptions = "Elevated cliff launch in vacuum; flight time depends solely on height h.",
    searchKeywords = "horizontal projectile cliff height drop range vacuum m15",
  ),
  OBLIQUE_PROJECTILE(
    curriculumId = "M16",
    group = MechanicsModeGroup.PROJECTILES,
    titleRes = R.string.mech_m16_title,
    shortLabelRes = R.string.mech_m16_short,
    summaryRes = R.string.mech_m16_summary,
    engineName = "Kinematics.projectileVacuum",
    formula = "R = v₀² sin(2θ)/g,  H = v₀² sin²θ/(2g)",
    assumptions = "Level ground vacuum launch shows exact θ and 90°−θ equal-range symmetry.",
    searchKeywords = "oblique projectile angle range complementary symmetry max height m16",
  ),
  CIRCULAR_MOTION(
    curriculumId = "M17",
    group = MechanicsModeGroup.CIRCULAR_POLAR,
    titleRes = R.string.mech_m17_title,
    shortLabelRes = R.string.mech_m17_short,
    summaryRes = R.string.mech_m17_summary,
    engineName = "Kinematics.circularMotion",
    formula = "s = rθ,  v = rω,  a_c = ω²r,  a_t = rα",
    assumptions = "Planar fixed-radius circular path with constant angular acceleration α.",
    searchKeywords = "circular motion angular speed radius arc length centripetal m17",
  ),
  UNIFORM_CIRCULAR_MOTION(
    curriculumId = "M18",
    group = MechanicsModeGroup.CIRCULAR_POLAR,
    titleRes = R.string.mech_m18_title,
    shortLabelRes = R.string.mech_m18_short,
    summaryRes = R.string.mech_m18_summary,
    engineName = "Kinematics.circularMotion",
    formula = "α = 0,  a_t = 0,  |a| = a_c = v²/r = ω²r",
    assumptions = "Constant angular rate ω; acceleration points strictly toward center.",
    searchKeywords = "uniform circular motion ucm centripetal period frequency m18",
  ),
  NON_UNIFORM_CIRCULAR_MOTION(
    curriculumId = "M19",
    group = MechanicsModeGroup.CIRCULAR_POLAR,
    titleRes = R.string.mech_m19_title,
    shortLabelRes = R.string.mech_m19_short,
    summaryRes = R.string.mech_m19_summary,
    engineName = "Kinematics.circularMotion",
    formula = "a = (−ω²r) r̂ + (αr) θ̂,  |a| = √(a_c² + a_t²)",
    assumptions = "Fixed radius with nonzero α; net acceleration tilts off the radial line.",
    searchKeywords = "non-uniform circular motion tangential centripetal lag angle m19",
  ),
  POLAR_COORDINATES(
    curriculumId = "M20",
    group = MechanicsModeGroup.CIRCULAR_POLAR,
    titleRes = R.string.mech_m20_title,
    shortLabelRes = R.string.mech_m20_short,
    summaryRes = R.string.mech_m20_summary,
    engineName = "Kinematics.polarKinematics",
    formula = "a_r = r̈ − rθ̇²,  a_θ = rθ̈ + 2ṙθ̇",
    assumptions = "Rotating polar unit basis (r̂, θ̂); basis becomes singular as r → 0.",
    searchKeywords = "polar coordinates coriolis centripetal radial transverse spiral m20",
  ),
  ;

  companion object {
    fun filterModes(group: MechanicsModeGroup, query: String): List<MechanicsMode> {
      val q = query.trim().lowercase()
      return entries.filter { mode ->
        val matchesGroup = group == MechanicsModeGroup.ALL || mode.group == group
        val matchesQuery = q.isEmpty() ||
          mode.curriculumId.lowercase().contains(q) ||
          mode.searchKeywords.contains(q) ||
          mode.engineName.lowercase().contains(q)
        matchesGroup && matchesQuery
      }
    }
  }
}
