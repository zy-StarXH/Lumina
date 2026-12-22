package com.lumina.captions.util

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** One-shot navigation requests from notification taps / activity intents to the Compose host. */
object NavigationBus {
    private val _destination = MutableStateFlow<String?>(null)
    val destination: StateFlow<String?> = _destination.asStateFlow()

    fun request(route: String) {
        _destination.value = route
    }

    fun consume() {
        _destination.value = null
    }
}
