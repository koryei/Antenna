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

    /** A screen whose content is arriving, until the element meant to have focus takes it or a button is pressed. */
    private var startingOver: String? = null

    fun buttonPressed() {
        pressed = true
        startingOver = null
    }

    /**
     * What has focus on [screen] is about to be replaced, as when "Try again" is pressed. The screen's
     * next default should take focus, as on a first visit.
     */
    fun startOver(screen: String) {
        last.remove(screen)
        restored.remove(screen)
        startingOver = screen
    }

    fun enter(screen: String) {
        restored.remove(screen)
        fallback = null
        // What had focus on the last screen is gone, and where the system drops it meanwhile is not a choice.
        startingOver = screen
    }

    fun record(screen: String, key: String) {
        if (!pressed || startingOver == screen) return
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
        if (claim) {
            restored.add(screen)
            startingOver = null
        }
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
