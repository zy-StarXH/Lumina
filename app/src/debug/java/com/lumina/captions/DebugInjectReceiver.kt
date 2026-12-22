package com.lumina.captions

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.lumina.captions.realtime.RealtimeCaptionService

/**
 * Debug-build-only hook used by emulator verification (`adb shell am broadcast`).
 * Feeds a synthetic finalized speech chunk into the real realtime pipeline, so the demo
 * ASR → translation → state bus → overlay/UI path can be exercised without host audio.
 */
class DebugInjectReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context?, intent: Intent?) {
        if (intent?.action == ACTION_INJECT) {
            RealtimeCaptionService.debugChunkInjector?.invoke()
        }
    }

    companion object {
        const val ACTION_INJECT = "com.lumina.captions.DEBUG_INJECT_CHUNK"
    }
}
