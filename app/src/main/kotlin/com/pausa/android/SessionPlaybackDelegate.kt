package com.pausa.android

import com.pausa.android.core.domain.model.AudioHandle
import com.pausa.android.core.domain.model.SessionDetail
import com.pausa.android.core.domain.port.AudioPlayer
import com.pausa.android.feature.report.PlaybackWindow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal class SessionPlaybackDelegate(
    private val scope: CoroutineScope,
    private val audioPlayer: AudioPlayer?,
) {
    @Volatile
    private var activeAssetId: String? = null

    @Volatile
    private var activeWindow: PlaybackWindow? = null

    private val jobLock = Any()
    private var activePlaybackJob: Job? = null

    fun togglePlayRange(
        detail: SessionDetail,
        window: PlaybackWindow,
    ) {
        val player = audioPlayer ?: return
        val asset = detail.audioAsset ?: return
        val nextJob: Job
        synchronized(jobLock) {
            val wasPlaying = player.isPlaying.value
            val isSameWindow = activeAssetId == asset.id && activeWindow == window
            val shouldPause = wasPlaying && isSameWindow
            if (!shouldPause) {
                activeAssetId = asset.id
                activeWindow = window
            }
            activePlaybackJob?.cancel()
            nextJob =
                scope.launch(start = CoroutineStart.LAZY) {
                    if (shouldPause) {
                        player.pause()
                    } else {
                        if (wasPlaying) {
                            player.stop()
                        }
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
            activePlaybackJob = nextJob
        }
        nextJob.start()
    }

    fun stopPlayback() {
        val player = audioPlayer
        val nextJob: Job?
        synchronized(jobLock) {
            activeAssetId = null
            activeWindow = null
            activePlaybackJob?.cancel()
            nextJob =
                player?.let {
                    scope.launch(start = CoroutineStart.LAZY) {
                        it.stop()
                    }
                }
            activePlaybackJob = nextJob
        }
        nextJob?.start()
    }
}
