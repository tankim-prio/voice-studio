package io.github.tankimprio.audioproduction.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Wraps a loaded value so "still loading" (null) differs from "loaded, but the item is gone" (Loaded(null)). */
data class Loaded<T>(val value: T)

/** Collects [flow] (created once per [key]) and returns null until the first value arrives. */
@Composable
fun <T> rememberLoaded(key: Any?, flow: () -> Flow<T>): Loaded<T>? {
    val source = remember(key) { flow().map { Loaded(it) } }
    return source.collectAsStateWithLifecycle(initialValue = null).value
}
