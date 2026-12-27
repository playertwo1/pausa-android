package com.pausa.android

import com.pausa.android.core.domain.model.AudioHandle
import com.pausa.android.core.domain.model.SessionDetail
import com.pausa.android.core.domain.port.AudioPlayer
import com.pausa.android.feature.report.PlaybackWindow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

internal class SessionPlaybackDelegate(
    private val scope: CoroutineScope,
    private val audioPlayer: AudioPlayer?,
) {
    @Volatile
    private var activeAssetId: String? = null

    @Volatile
    private var activeWindow: PlaybackWindow? = null

    fun togglePlayRange(
        detail: SessionDetail,
        window: PlaybackWindow,
    ) {
        val player = audioPlayer ?: return
        val asset = detail.audioAsset ?: return
        scope.launch {
            val isSameWindow = activeAssetId == asset.id && activeWindow == window
            if (player.isPlaying.value && isSameWindow) {
                player.pause()
            } else {
                if (player.isPlaying.value) {
                    player.stop()
                }
                activeAssetId = asset.id
                activeWindow = window
                val handle =
                    AudioHandle(
                        assetId = asset.id,
                        path = asset.privateRelativePath,
                        sampleRate = asset.sampleRate,
                        channels = asset.channels,
                        numSamples = asset.numSamples,
                        encrypted = asset.encrypted,
                    )
                player.playRange(handle, window.startMs, window.endMs)
            }
        }
    }

    fun stopPlayback() {
        activeAssetId = null
        activeWindow = null
        scope.launch {
            audioPlayer?.stop()
        }
    }
}
