package com.lumina.captions.util

import android.net.Uri
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** One-shot bridge from ACTION_SEND share intents (MainActivity) to the Video tab. */
object ImportBus {
    private val _uri = MutableStateFlow<Uri?>(null)
    val uri: StateFlow<Uri?> = _uri.asStateFlow()

    fun offer(uri: Uri) {
        _uri.value = uri
    }

    fun consume() {
        _uri.value = null
    }
}
