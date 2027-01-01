package com.example.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.example.curriculum.CurriculumLaunchTarget

/**
 * Type-safe top-level destinations for the FieldLab root app shell.
 * Keeps screen-specific ViewModels and state scoped strictly to the active branch composition.
 */
@Immutable
sealed interface FieldLabRoute {
  val key: String

  data object Home : FieldLabRoute {
    override val key: String = "home"
  }

  data object Electromagnetism : FieldLabRoute {
    override val key: String = "electromagnetism"
  }

  data object Oscillations : FieldLabRoute {
    override val key: String = "oscillations"
  }

  data object Acoustics : FieldLabRoute {
    override val key: String = "acoustics"
  }

  data object Optics : FieldLabRoute {
    override val key: String = "optics"
  }

  data object Mechanics : FieldLabRoute {
    override val key: String = "mechanics"
  }

  data object Gravitation : FieldLabRoute {
    override val key: String = "gravitation"
  }

  data object Fluids : FieldLabRoute {
    override val key: String = "fluids"
  }

  data object Electrostatics : FieldLabRoute {
    override val key: String = "electrostatics"
  }

  data object CurrentElectricity : FieldLabRoute {
    override val key: String = "current"
  }

  data object Electronics : FieldLabRoute {
    override val key: String = "electronics"
  }

  data object Magnetism : FieldLabRoute {
    override val key: String = "magnetism"
  }

  data object Thermal : FieldLabRoute {
    override val key: String = "thermal"
  }

  data object MathFoundations : FieldLabRoute {
    override val key: String = "math_foundations"
  }

  data class Curriculum(
    val branchCode: String? = null,
    val groupCode: String? = null,
  ) : FieldLabRoute {
    override val key: String = when {
      branchCode != null && groupCode != null -> "curriculum:$branchCode:$groupCode"
      branchCode != null -> "curriculum:$branchCode"
      else -> "curriculum"
    }
  }

  companion object {
    val all: List<FieldLabRoute> = listOf(
      Home,
      Electromagnetism,
      Magnetism,
      Electrostatics,
      CurrentElectricity,
      Electronics,
      Oscillations,
      Acoustics,
      Optics,
      Mechanics,
      Gravitation,
      Fluids,
      Thermal,
      MathFoundations,
      Curriculum(),
    )

    fun fromKey(key: String?): FieldLabRoute = when {
      key == Electromagnetism.key -> Electromagnetism
      key == Magnetism.key -> Magnetism
      key == Electrostatics.key -> Electrostatics
      key == CurrentElectricity.key -> CurrentElectricity
      key == Electronics.key -> Electronics
      key == Oscillations.key -> Oscillations
      key == Acoustics.key -> Acoustics
      key == Optics.key -> Optics
      key == Mechanics.key -> Mechanics
      key == Gravitation.key -> Gravitation
      key == Fluids.key -> Fluids
      key == Thermal.key -> Thermal
      key == MathFoundations.key -> MathFoundations
      key == "curriculum" -> Curriculum()
      key != null && key.startsWith("curriculum:") -> {
        val parts = key.split(":")
        val branch = parts.getOrNull(1)?.takeIf { it.isNotBlank() }
        val group = parts.getOrNull(2)?.takeIf { it.isNotBlank() }
        Curriculum(branchCode = branch, groupCode = group)
      }
      else -> Home
    }
  }
}

/**
 * Active one-shot launch payload accompanying a top-of-stack workbench route when opened from
 * a verified READY curriculum concept.
 */
@Immutable
data class PendingWorkbenchLaunch(
  val target: CurriculumLaunchTarget,
  val launchKey: String,
)

/**
 * Lightweight, zero-dependency navigation back stack for top-level FieldLab destinations.
 *
 * Guarantees:
 * - Stack is never empty ([FieldLabRoute.Home] acts as the root anchor).
 * - Duplicate consecutive pushes to the same destination are ignored.
 * - Navigating to [FieldLabRoute.Home] collapses the stack cleanly to `[Home]`.
 * - [pop] returns strictly to the previous destination in the stack.
 * - Exact curriculum launches attach a typed [CurriculumLaunchTarget] to the active workbench
 *   destination without duplicating stack entries.
 */
class FieldLabBackStack(
  initialEntries: List<FieldLabRoute> = listOf(FieldLabRoute.Home),
  initialLaunchTarget: CurriculumLaunchTarget? = null,
  initialLaunchNonce: Long = 0L,
) {
  private val entries = mutableStateListOf<FieldLabRoute>().apply {
    val normalized = initialEntries.ifEmpty { listOf(FieldLabRoute.Home) }
    normalized.forEach { route ->
      if (isEmpty() || last() != route) {
        add(route)
      }
    }
  }

  private var launchNonce by mutableLongStateOf(initialLaunchNonce)
  private var activeLaunchState by mutableStateOf(
    initialLaunchTarget?.takeIf { it.route == entries.last() }?.let { target ->
      PendingWorkbenchLaunch(target = target, launchKey = "${target.key}#$initialLaunchNonce")
    },
  )

  val current: FieldLabRoute
    get() = entries.last()

  /** Typed launch payload for the current top-of-stack destination, if launched from Curriculum. */
  val activeLaunch: PendingWorkbenchLaunch?
    get() = activeLaunchState?.takeIf { it.target.route == current }

  val canPop: Boolean
    get() = entries.size > 1

  val size: Int
    get() = entries.size

  fun snapshot(): List<FieldLabRoute> = entries.toList()

  /**
   * Navigates to [route] with default workspace state (clears any previous curriculum launch target).
   * Returns `true` if the active destination changed, or `false` if already at [route].
   */
  fun navigateTo(route: FieldLabRoute): Boolean {
    if (current == route) return false
    if (route == FieldLabRoute.Home) {
      returnHome()
      return true
    }
    activeLaunchState = null
    entries.add(route)
    return true
  }

  /**
   * Navigates to the workbench required by [target] and attaches [target] as a typed launch
   * request. Repeated launches to the same destination + target do NOT create duplicate entries.
   */
  fun navigateToTarget(target: CurriculumLaunchTarget): Boolean {
    val targetRoute = target.route
    val currentLaunch = activeLaunch
    if (current == targetRoute && currentLaunch?.target == target) {
      return false
    }
    launchNonce += 1L
    val payload = PendingWorkbenchLaunch(target = target, launchKey = "${target.key}#$launchNonce")
    activeLaunchState = payload
    if (current != targetRoute) {
      entries.add(targetRoute)
    }
    return true
  }

  /**
   * Safely navigates using a serialized target key. Invalid keys are ignored without crashing.
   */
  fun navigateToTargetKey(rawKey: String?): Boolean {
    val parsed = CurriculumLaunchTarget.fromKey(rawKey) ?: return false
    return navigateToTarget(parsed)
  }

  /**
   * Pops the current destination and returns to the previous entry.
   * Returns `true` if popped, or `false` if already at the root entry.
   */
  fun pop(): Boolean {
    if (entries.size <= 1) return false
    entries.removeAt(entries.lastIndex)
    if (activeLaunchState?.target?.route != current) {
      activeLaunchState = null
    }
    return true
  }

  /** Resets the stack cleanly to `[FieldLabRoute.Home]`. */
  fun returnHome() {
    activeLaunchState = null
    if (entries.size == 1 && entries[0] == FieldLabRoute.Home) return
    entries.clear()
    entries.add(FieldLabRoute.Home)
  }

  companion object {
    private const val META_PREFIX = "__launch__:"

    fun withInitial(initialRoute: FieldLabRoute): FieldLabBackStack =
      if (initialRoute == FieldLabRoute.Home) {
        FieldLabBackStack(listOf(FieldLabRoute.Home))
      } else {
        FieldLabBackStack(listOf(FieldLabRoute.Home, initialRoute))
      }

    val Saver: Saver<FieldLabBackStack, ArrayList<String>> = Saver(
      save = { stack ->
        ArrayList<String>().apply {
          stack.snapshot().forEach { add(it.key) }
          if (stack.launchNonce > 0L || stack.activeLaunch != null) {
            add("$META_PREFIX${stack.launchNonce}|${stack.activeLaunch?.target?.key.orEmpty()}")
          }
        }
      },
      restore = { saved ->
        var launchTarget: CurriculumLaunchTarget? = null
        var launchNonce = 0L
        val routes = ArrayList<FieldLabRoute>()
        saved.forEach { entry ->
          if (entry.startsWith(META_PREFIX)) {
            val payload = entry.removePrefix(META_PREFIX)
            val sep = payload.indexOf('|')
            if (sep > 0) {
              launchNonce = payload.substring(0, sep).toLongOrNull() ?: 0L
              val targetKey = payload.substring(sep + 1)
              launchTarget = if (targetKey.isNotEmpty()) {
                CurriculumLaunchTarget.fromKey(targetKey)
              } else {
                null
              }
            }
          } else {
            routes.add(FieldLabRoute.fromKey(entry))
          }
        }
        FieldLabBackStack(
          initialEntries = routes,
          initialLaunchTarget = launchTarget,
          initialLaunchNonce = launchNonce,
        )
      },
    )
  }
}

@Composable
fun rememberFieldLabBackStack(
  initialRoute: FieldLabRoute = FieldLabRoute.Home,
): FieldLabBackStack = rememberSaveable(initialRoute, saver = FieldLabBackStack.Saver) {
  FieldLabBackStack.withInitial(initialRoute)
}
