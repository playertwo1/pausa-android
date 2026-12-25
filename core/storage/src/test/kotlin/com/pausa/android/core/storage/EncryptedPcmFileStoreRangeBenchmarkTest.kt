package com.pausa.android.core.storage

import com.pausa.android.core.storage.crypto.InMemoryAesGcmCipher
import com.pausa.android.core.storage.crypto.PayloadCipher
import com.pausa.android.core.storage.file.EncryptedPcmFileStore
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicInteger

/**
 * Regression benchmark and decrypt-count test for range-bounded PCM snippet reads.
 *
 * Compares full-file reads (previous behavior) against bounded `readSamples(startSample, count)`
 * for a 4-second snippet (64,000 samples at 16 kHz) on 5-minute and 30-minute recordings.
 */
class EncryptedPcmFileStoreRangeBenchmarkTest {
    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun `5-minute and 30-minute snippet reads stay bounded to 10 or fewer decrypt calls`() {
        val fiveMin = runBenchmark(durationMinutes = 5)
        val thirtyMin = runBenchmark(durationMinutes = 30)

        // Bounded decrypt calls: <= 10 chunks regardless of recording length
        // (1 LAST-chunk validation on open + 8 or 9 overlapping 8,192-sample chunks for 64,000 samples).
        assertTrue(
            "Expected 5-min range decrypt calls <= 10, got ${fiveMin.afterDecryptCalls}",
            fiveMin.afterDecryptCalls <= 10,
        )
        assertTrue(
            "Expected 30-min range decrypt calls <= 10, got ${thirtyMin.afterDecryptCalls}",
            thirtyMin.afterDecryptCalls <= 10,
        )

        // Full-file reads scale linearly with recording duration.
        assertTrue(
            "Expected 5-min full decrypt calls > 500, got ${fiveMin.beforeDecryptCalls}",
            fiveMin.beforeDecryptCalls > 500,
        )
        assertTrue(
            "Expected 30-min full decrypt calls > 3000, got ${thirtyMin.beforeDecryptCalls}",
            thirtyMin.beforeDecryptCalls > 3_000,
        )

        // Allocated PCM payload bytes (ShortArray + ByteArray) stay constant at 256 KB for 4s snippet.
        val expectedSnippetBytes = SNIPPET_SAMPLES.toLong() * 4L // 2 bytes/short + 2 bytes/PCM byte
        assertEquals(expectedSnippetBytes, fiveMin.afterAllocatedBytes)
        assertEquals(expectedSnippetBytes, thirtyMin.afterAllocatedBytes)
        assertTrue(fiveMin.afterAllocatedBytes < fiveMin.beforeAllocatedBytes / 50)
        assertTrue(thirtyMin.afterAllocatedBytes < thirtyMin.beforeAllocatedBytes / 400)
    }

    private fun runBenchmark(durationMinutes: Int): BenchmarkResult {
        val totalSamples = durationMinutes.toLong() * 60L * SAMPLE_RATE
        val startSample = totalSamples / 2L // Middle of the recording
        val countingCipher = CountingPayloadCipher(InMemoryAesGcmCipher())
        val root = File(tmp.root, "audio_${durationMinutes}m")
        val store =
            EncryptedPcmFileStore(
                rootDir = root,
                cipher = countingCipher,
                chunkSamples = EncryptedPcmFileStore.DEFAULT_CHUNK_SAMPLES,
            )
        val path = store.newRelativePath()

        // Write synthetic recording in chunk-sized batches to avoid huge temporary allocations.
        val batch = ShortArray(EncryptedPcmFileStore.DEFAULT_CHUNK_SAMPLES)
        store.write(path) { sink ->
            var written = 0L
            while (written < totalSamples) {
                val n = minOf(batch.size.toLong(), totalSamples - written).toInt()
                for (i in 0 until n) {
                    batch[i] = ((written + i) % 32_000L - 16_000L).toShort()
                }
                sink.append(if (n == batch.size) batch else batch.copyOf(n))
                written += n
            }
        }

        // BEFORE: read full file (0L..reader.numSamples) and convert all samples to little-endian bytes.
        countingCipher.resetDecryptCount()
        val beforeStartNs = System.nanoTime()
        var beforeAllocatedBytes = 0L
        val beforeSliceBytes =
            store.read(path) { reader ->
                val allSamples = reader.readSamples(0L, reader.numSamples.toInt())
                val allBytes = shortsToLittleEndianBytes(allSamples)
                beforeAllocatedBytes = allSamples.size.toLong() * 2L + allBytes.size.toLong()
                val startByte = (startSample * 2L).toInt()
                val endByte = ((startSample + SNIPPET_SAMPLES) * 2L).toInt()
                allBytes.copyOfRange(startByte, endByte)
            }
        val beforeWallMs = (System.nanoTime() - beforeStartNs) / 1_000_000.0
        val beforeDecryptCalls = countingCipher.decryptCalls.get()

        // AFTER: read only the requested 4-second snippet range and convert only those samples.
        countingCipher.resetDecryptCount()
        val afterStartNs = System.nanoTime()
        var afterAllocatedBytes = 0L
        val afterBytes =
            store.read(path) { reader ->
                val snippetSamples = reader.readSamples(startSample, SNIPPET_SAMPLES)
                val snippetBytes = shortsToLittleEndianBytes(snippetSamples)
                afterAllocatedBytes = snippetSamples.size.toLong() * 2L + snippetBytes.size.toLong()
                snippetBytes
            }
        val afterWallMs = (System.nanoTime() - afterStartNs) / 1_000_000.0
        val afterDecryptCalls = countingCipher.decryptCalls.get()

        assertArrayEquals(beforeSliceBytes, afterBytes)

        println(
            "Benchmark (${durationMinutes}m, $totalSamples samples, 4s snippet = $SNIPPET_SAMPLES samples): " +
                "BEFORE[decrypts=$beforeDecryptCalls, allocatedBytes=$beforeAllocatedBytes, wallMs=${"%.2f".format(beforeWallMs)}] vs " +
                "AFTER[decrypts=$afterDecryptCalls, allocatedBytes=$afterAllocatedBytes, wallMs=${"%.2f".format(afterWallMs)}]",
        )

        return BenchmarkResult(
            beforeDecryptCalls = beforeDecryptCalls,
            afterDecryptCalls = afterDecryptCalls,
            beforeAllocatedBytes = beforeAllocatedBytes,
            afterAllocatedBytes = afterAllocatedBytes,
            beforeWallMs = beforeWallMs,
            afterWallMs = afterWallMs,
        )
    }

    private fun shortsToLittleEndianBytes(samples: ShortArray): ByteArray {
        val buffer = ByteBuffer.allocate(samples.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (sample in samples) {
            buffer.putShort(sample)
        }
        return buffer.array()
    }

    private class CountingPayloadCipher(
        private val delegate: PayloadCipher,
    ) : PayloadCipher {
        val decryptCalls = AtomicInteger(0)

        fun resetDecryptCount() {
            decryptCalls.set(0)
        }

        override fun encrypt(plaintext: ByteArray): ByteArray = delegate.encrypt(plaintext)

        override fun decrypt(ciphertext: ByteArray): ByteArray {
            decryptCalls.incrementAndGet()
            return delegate.decrypt(ciphertext)
        }
    }

    private data class BenchmarkResult(
        val beforeDecryptCalls: Int,
        val afterDecryptCalls: Int,
        val beforeAllocatedBytes: Long,
        val afterAllocatedBytes: Long,
        val beforeWallMs: Double,
        val afterWallMs: Double,
    )

    private companion object {
        const val SAMPLE_RATE = 16_000
        const val SNIPPET_SAMPLES = 64_000 // 4 seconds at 16 kHz
    }
}
