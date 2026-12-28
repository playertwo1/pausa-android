package com.pausa.android

import android.content.Context
import com.pausa.android.core.asr.LocalModelRepository
import com.pausa.android.core.asr.WhisperCppSpeechRecognizer
import com.pausa.android.core.audio.AudioRecordSource
import com.pausa.android.core.audio.EnergyVoiceDetector
import com.pausa.android.core.audio.PcmAudioPlayer
import com.pausa.android.core.audio.SessionController
import com.pausa.android.core.domain.model.AudioPlaybackError
import com.pausa.android.core.domain.model.AudioPlaybackErrorReason
import com.pausa.android.core.domain.model.Interval
import com.pausa.android.core.domain.model.PcmLoadResult
import com.pausa.android.core.domain.port.AudioPlayer
import com.pausa.android.core.domain.port.Coach
import com.pausa.android.core.domain.port.GoalRepository
import com.pausa.android.core.domain.port.MetricsEngine
import com.pausa.android.core.domain.port.SessionExporter
import com.pausa.android.core.domain.port.SpeechRecognizer
import com.pausa.android.core.metrics.DeterministicMetricsEngine
import com.pausa.android.core.metrics.RuleBasedCoach
import com.pausa.android.core.storage.crypto.AndroidKeystoreAesGcmCipher
import com.pausa.android.core.storage.crypto.KeyUnavailableException
import com.pausa.android.core.storage.crypto.PayloadCipher
import com.pausa.android.core.storage.db.PausaDatabase
import com.pausa.android.core.storage.export.JsonSessionExporter
import com.pausa.android.core.storage.file.EncryptedPcmFileStore
import com.pausa.android.core.storage.preferences.DataStorePreferencesRepository
import com.pausa.android.core.storage.preferences.pausaPreferencesStore
import com.pausa.android.core.storage.repository.RoomGoalRepository
import com.pausa.android.core.storage.repository.RoomSessionRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileNotFoundException
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Contêiner de injeção de dependência manual (ADR-001).
 */
class AppContainer(
    context: Context,
) {
    private val appContext = context.applicationContext

    val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val database: PausaDatabase = PausaDatabase.create(appContext)
    val cipher: PayloadCipher = AndroidKeystoreAesGcmCipher()
    val audioStore: EncryptedPcmFileStore =
        EncryptedPcmFileStore(
            rootDir = File(appContext.filesDir, "private_audio"),
            cipher = cipher,
        )
    val sessionRepository: RoomSessionRepository =
        RoomSessionRepository(
            database = database,
            audioStore = audioStore,
            cipher = cipher,
        )
    val goalRepository: GoalRepository = RoomGoalRepository(database)
    val preferencesRepository: DataStorePreferencesRepository =
        DataStorePreferencesRepository(appContext.pausaPreferencesStore)
    val modelRepository: LocalModelRepository =
        LocalModelRepository(
            modelsDir = File(appContext.filesDir, "models"),
        )

    val metricsEngine: MetricsEngine = DeterministicMetricsEngine()
    val coach: Coach = RuleBasedCoach()
    val sessionExporter: SessionExporter = JsonSessionExporter()

    val pcmBuffer: PcmCaptureBuffer = PcmCaptureBuffer()

    val sessionController: SessionController =
        SessionController(
            scope = appScope,
            audioSourceFactory = { AudioRecordSource() },
            voiceDetector = EnergyVoiceDetector(),
            pcmChunkSink = { frame -> pcmBuffer.append(frame) },
        )

    // marginMs = 0L pois S09 (ReviewScreen / computePlaybackWindow) já aplica a margem de 2 s.
    val audioPlayer: AudioPlayer =
        PcmAudioPlayer(
            pcmProvider = { handle, startSample, sampleCount ->
                try {
                    val bytes =
                        audioStore.read(handle.path) { reader ->
                            val samples = reader.readSamples(startSample, sampleCount)
                            shortsToLittleEndianBytes(samples)
                        }
                    PcmLoadResult.Success(bytes)
                } catch (_: KeyUnavailableException) {
                    PcmLoadResult.Failure(
                        AudioPlaybackError(
                            reason = AudioPlaybackErrorReason.DECRYPTION_FAILED,
                            message = "Não foi possível descriptografar o áudio local neste aparelho.",
                        ),
                    )
                } catch (_: FileNotFoundException) {
                    PcmLoadResult.Failure(
                        AudioPlaybackError(
                            reason = AudioPlaybackErrorReason.FILE_MISSING,
                            message = "O arquivo de áudio local não foi encontrado neste aparelho.",
                        ),
                    )
                } catch (_: Throwable) {
                    PcmLoadResult.Failure(
                        AudioPlaybackError(
                            reason = AudioPlaybackErrorReason.CORRUPT_OR_EMPTY,
                            message = "Não foi possível ler o arquivo de áudio local. Ele pode estar corrompido.",
                        ),
                    )
                }
            },
            marginMs = 0L,
        )

    private val speechRecognizerFactory: (String, List<Interval>) -> SpeechRecognizer =
        { modelId, speechIntervals ->
            WhisperCppSpeechRecognizer(
                modelId = modelId,
                modelRepository = modelRepository,
                speechIntervalsProvider = { speechIntervals },
            )
        }

    @Volatile
    private var startupMaintenanceJob: Job? = null

    val sessionOrchestrator: SessionOrchestrator =
        SessionOrchestrator(
            scope = appScope,
            sessionController = sessionController,
            sessionRepository = sessionRepository,
            goalRepository = goalRepository,
            preferencesRepository = preferencesRepository,
            modelRepository = modelRepository,
            metricsEngine = metricsEngine,
            coach = coach,
            sessionExporter = sessionExporter,
            pcmBuffer = pcmBuffer,
            audioStore = audioStore,
            audioPlayer = audioPlayer,
            speechRecognizerFactory = speechRecognizerFactory,
            awaitStartupMaintenance = { startupMaintenanceJob?.join() },
        )

    /**
     * Executa limpeza de exclusões pendentes antes de qualquer nova captura e dispara o expurgo
     * de áudios expirados em paralelo para não atrasar a primeira gravação (AC08).
     */
    fun runStartupMaintenance() {
        startupMaintenanceJob =
            appScope.launch(Dispatchers.IO) {
                runCatching { sessionRepository.cleanupPendingDeletes() }
            }
        appScope.launch(Dispatchers.IO) {
            runCatching { sessionRepository.purgeExpiredAudio(System.currentTimeMillis()) }
        }
    }

    private fun shortsToLittleEndianBytes(samples: ShortArray): ByteArray {
        val buffer = ByteBuffer.allocate(samples.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (sample in samples) {
            buffer.putShort(sample)
        }
        return buffer.array()
    }
}
