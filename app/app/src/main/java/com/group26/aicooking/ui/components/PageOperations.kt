package com.group26.aicooking.ui.components

import androidx.compose.runtime.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

/** Activity-owned ViewModels need explicit page invalidation on navigation and recreation. */
@Composable
fun PageOperations(onEnter: () -> Unit, onLeave: () -> Unit) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val enter by rememberUpdatedState(onEnter)
    val leave by rememberUpdatedState(onLeave)
    DisposableEffect(lifecycle) {
        var active = false
        fun update() {
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) && !active) { active = true; enter() }
        }
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) update()
            if (event == Lifecycle.Event.ON_STOP && active) { active = false; leave() }
        }
        lifecycle.addObserver(observer); update()
        onDispose { lifecycle.removeObserver(observer); leave() }
    }
}

/** A previous route may dispose after the next route entered the shared ViewModel. */
@Composable
fun AiPageOperations(onEnter: () -> (() -> Unit)) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val enter by rememberUpdatedState(onEnter)
    DisposableEffect(lifecycle) {
        var release: (() -> Unit)? = null
        fun update() { if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) && release == null) release = enter() }
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) update()
            if (event == Lifecycle.Event.ON_STOP) { release?.invoke(); release = null }
        }
        lifecycle.addObserver(observer); update()
        onDispose { lifecycle.removeObserver(observer); release?.invoke() }
    }
}
