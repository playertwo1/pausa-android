package com.pausa.android.core.asr

/**
 * Ponte JNI para o runtime nativo `whisper.cpp` (`libpausa_whisper.so`).
 *
 * O carregamento é protegido contra ausência do artefato nativo (ex.: builds sem NDK/CMake).
 */
object WhisperNativeBridge {
    const val NATIVE_LIBRARY_NAME: String = "pausa_whisper"

    val isNativeLibraryLoaded: Boolean =
        try {
            System.loadLibrary(NATIVE_LIBRARY_NAME)
            true
        } catch (_: UnsatisfiedLinkError) {
            false
        }

    external fun nativeInit(
        modelPath: String,
        numThreads: Int,
    ): Long

    external fun nativeTranscribe(
        handle: Long,
        audioPath: String,
        language: String,
        startMs: Long,
        endMs: Long,
    ): String

    external fun nativeAbort(handle: Long)

    external fun nativeFree(handle: Long)
}
