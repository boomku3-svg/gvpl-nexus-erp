package com.example.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import kotlinx.coroutines.delay

object DebounceDefaults {
    const val SEARCH_DEBOUNCE_MS = 280L
}

fun clampDebounceMillis(delayMillis: Long): Long {
    return when {
        delayMillis <= 0L -> 0L
        delayMillis > 2000L -> 2000L
        else -> delayMillis
    }
}

/**
 * Debounces rapid Compose text-input values (default 280ms) inside a lifecycle-aware
 * produceState coroutine so prior delay jobs cancel automatically on keystrokes or disposal.
 */
@Composable
fun <T> rememberDebouncedValue(
    value: T,
    delayMillis: Long = DebounceDefaults.SEARCH_DEBOUNCE_MS
): State<T> {
    val safeDelay = clampDebounceMillis(delayMillis)
    return produceState(initialValue = value, key1 = value, key2 = safeDelay) {
        if (safeDelay == 0L) {
            this.value = value
        } else {
            delay(safeDelay)
            this.value = value
        }
    }
}
