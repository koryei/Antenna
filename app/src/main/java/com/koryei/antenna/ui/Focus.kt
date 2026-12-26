package com.koryei.antenna.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged

/**
 * Remembers what was focused on each screen, so Back returns to the same tile. One instance lives
 * for the app's lifetime; [screen] says which screen's memory is in use.
 */
class FocusMemory {
    private val last = HashMap<String, String>()
    private val restored = HashSet<String>()
    private var fallback: FocusRequester? = null

    /**
     * Whether a button has been pressed yet. When the app opens, the system puts focus on the first
     * thing it finds, the bar. That was nobody's choice, so it must not outrank the screen's default.
     */
    private var pressed = false

    fun buttonPressed() {
        pressed = true
    }

    fun enter(screen: String) {
        restored.remove(screen)
        fallback = null
    }

    fun record(screen: String, key: String) {
        if (!pressed) return
        last[screen] = key
        restored.add(screen)
    }

    fun offerFallback(requester: FocusRequester) {
        fallback = requester
    }

    /** If the remembered element is gone, for instance a finished film, use the screen's default. */
    fun settle(screen: String) {
        if (screen !in restored) fallback?.let { runCatching { it.requestFocus() } }
    }

    /** True once, for the element that should take focus when the screen appears. */
    fun claims(screen: String, key: String, isDefault: Boolean): Boolean {
        if (screen in restored) return false
        val wanted = last[screen]
        val claim = if (wanted == null) isDefault else wanted == key
        if (claim) restored.add(screen)
        return claim
    }
}

val LocalFocusMemory = compositionLocalOf { FocusMemory() }
val LocalScreenKey = compositionLocalOf { "" }

/** Marks a focusable element so it can take focus back. [isDefault] wins on a first visit. */
@Composable
fun Modifier.restorable(key: String, isDefault: Boolean = false): Modifier {
    val memory = LocalFocusMemory.current
    val screen = LocalScreenKey.current
    val requester = remember { FocusRequester() }
    val claim = remember(key) { memory.claims(screen, key, isDefault) }
    if (isDefault) memory.offerFallback(requester)
    if (claim) {
        LaunchedEffect(key) {
            withFrameNanos {} // Lazy items can take focus only after their first layout.
            runCatching { requester.requestFocus() }
        }
    }
    return focusRequester(requester).onFocusChanged { if (it.isFocused) memory.record(screen, key) }
}
