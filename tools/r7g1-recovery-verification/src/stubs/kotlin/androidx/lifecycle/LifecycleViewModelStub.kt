package androidx.lifecycle

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * Minimal pure-JVM stub solely so the unused `LayeredTimeDomainViewModel` wrapper class at the
 * bottom of `LayeredTimeDomainController.kt` compiles offline without Android `.aar` artifacts.
 *
 * Never instantiated or exercised by any R7G.1-R recovery verification test.
 */
abstract class ViewModel {
  internal val stubScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)

  protected open fun onCleared() = Unit
}

/**
 * Minimal pure-JVM `viewModelScope` stub paired strictly with [ViewModel].
 */
val ViewModel.viewModelScope: CoroutineScope
  get() = stubScope
