package com.paregi.animetv

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.input.key.KeyEvent

internal class EscapeBackRegistry {
    class Entry(var onBack: () -> Unit)

    private val entries = mutableListOf<Entry>()

    fun register(entry: Entry) {
        entries += entry
    }

    fun unregister(entry: Entry) {
        entries.removeAll { it === entry }
    }

    fun hasActive(): Boolean = entries.isNotEmpty()

    fun dispatch(): Boolean {
        val top = entries.lastOrNull() ?: return false
        top.onBack()
        return true
    }
}

private val LocalEscapeBackRegistry = staticCompositionLocalOf<EscapeBackRegistry?> { null }

@Composable
internal fun ProvideEscapeBackRegistry(
    registry: EscapeBackRegistry,
    content: @Composable () -> Unit
) {
    CompositionLocalProvider(LocalEscapeBackRegistry provides registry, content = content)
}

@Composable
internal fun RegisterEscapeHandler(enabled: Boolean, onBack: () -> Unit) {
    val registry = LocalEscapeBackRegistry.current ?: return
    val entry = remember { EscapeBackRegistry.Entry(onBack) }
    SideEffect { entry.onBack = onBack }
    DisposableEffect(registry, enabled) {
        if (enabled) {
            registry.register(entry)
            onDispose { registry.unregister(entry) }
        } else {
            onDispose {}
        }
    }
}

internal expect fun KeyEvent.isRepeatKeyDown(): Boolean

@Composable
expect fun PlatformBackHandler(enabled: Boolean, onBack: () -> Unit)
