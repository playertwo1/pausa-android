package com.pausa.android.core.asr

import kotlinx.coroutines.CancellationException
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.Locale

data class StreamCopySha256Result(
    val bytesCopied: Long,
    val sha256: String,
    val exceededMaxBytes: Boolean,
)

/**
 * Calcula e compara hashes SHA-256 em streaming, sem carregar o arquivo inteiro em RAM.
 */
object Sha256Verifier {
    private const val BUFFER_SIZE_BYTES = 64 * 1024
    private const val SHA256_HEX_LENGTH = 64
    private val HEX_DIGITS = "0123456789abcdef".toCharArray()
    private val HEX_REGEX = Regex("^[0-9a-f]{64}$")

    fun computeSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(BUFFER_SIZE_BYTES)
        FileInputStream(file).use { input ->
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return toLowerHex(digest.digest())
    }

    /**
     * Copia [input] para [output] em passagem única usando buffer de 64 KiB enquanto calcula SHA-256.
     * Interrompe imediatamente se o fluxo ultrapassar [maxBytes] (lendo no máximo `maxBytes + 1` bytes).
     */
    fun copyAndComputeSha256(
        input: InputStream,
        output: OutputStream,
        maxBytes: Long,
        onBytesCopied: (Long) -> Unit = {},
        isCancelled: () -> Boolean = { false },
    ): StreamCopySha256Result {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(BUFFER_SIZE_BYTES)
        var totalCopied = 0L

        while (true) {
            if (isCancelled()) {
                throw CancellationException("Importação cancelada pelo usuário.")
            }
            val remaining = maxBytes - totalCopied
            val maxRead =
                if (remaining >= buffer.size.toLong()) {
                    buffer.size
                } else {
                    (remaining + 1L).toInt().coerceAtMost(buffer.size)
                }
            val read = input.read(buffer, 0, maxRead)
            if (read <= 0) break

            if (totalCopied + read > maxBytes) {
                return StreamCopySha256Result(
                    bytesCopied = totalCopied + read,
                    sha256 = "",
                    exceededMaxBytes = true,
                )
            }

            output.write(buffer, 0, read)
            digest.update(buffer, 0, read)
            totalCopied += read
            onBytesCopied(totalCopied)
        }
        output.flush()
        return StreamCopySha256Result(
            bytesCopied = totalCopied,
            sha256 = toLowerHex(digest.digest()),
            exceededMaxBytes = false,
        )
    }

    fun isValidSha256Format(hex: String): Boolean = HEX_REGEX.matches(hex.trim().lowercase(Locale.ROOT))

    /**
     * Compara duas strings hexadecimais em tempo constante após normalização para lowercase.
     */
    fun constantTimeEquals(
        expectedHex: String,
        actualHex: String,
    ): Boolean {
        val normalizedExpected = expectedHex.trim().lowercase(Locale.ROOT)
        val normalizedActual = actualHex.trim().lowercase(Locale.ROOT)
        if (normalizedExpected.length != SHA256_HEX_LENGTH || normalizedActual.length != SHA256_HEX_LENGTH) {
            return false
        }
        return MessageDigest.isEqual(
            normalizedExpected.toByteArray(Charsets.US_ASCII),
            normalizedActual.toByteArray(Charsets.US_ASCII),
        )
    }

    fun matches(
        file: File,
        expectedSha256: String,
    ): Boolean {
        if (!isValidSha256Format(expectedSha256)) return false
        val actual = computeSha256(file)
        return constantTimeEquals(expectedSha256, actual)
    }

    private fun toLowerHex(bytes: ByteArray): String {
        val result = CharArray(bytes.size * 2)
        for (i in bytes.indices) {
            val value = bytes[i].toInt() and 0xFF
            result[i * 2] = HEX_DIGITS[value ushr 4]
            result[i * 2 + 1] = HEX_DIGITS[value and 0x0F]
        }
        return String(result)
    }
}
