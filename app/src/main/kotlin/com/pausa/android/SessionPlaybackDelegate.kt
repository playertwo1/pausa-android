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
    fun togglePlayRange(
        detail: SessionDetail,
        window: PlaybackWindow,
    ) {
        val player = audioPlayer ?: return
        val asset = detail.audioAsset ?: return
        scope.launch {
            if (player.isPlaying.value) {
                player.pause()
            } else {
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
        scope.launch {
            audioPlayer?.stop()
        }
    }
}
