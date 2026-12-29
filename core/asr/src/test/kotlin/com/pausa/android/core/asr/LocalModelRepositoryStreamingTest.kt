package com.pausa.android.core.asr

import com.pausa.android.core.domain.model.ModelInstallState
import com.pausa.android.core.domain.model.ModelManifest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FilterInputStream
import java.io.InputStream
import java.security.MessageDigest

class LocalModelRepositoryStreamingTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `catalog manifests have audited 64-hex SHA-256 digests and clean MIT license`() {
        val hexRegex = Regex("^[0-9a-f]{64}$")
        val manifests = ModelManifestCatalog.defaultManifests()
        assertTrue(manifests.isNotEmpty())
        manifests.forEach { manifest ->
            assertTrue("Expected 64-hex sha256 for ${manifest.id}", hexRegex.matches(manifest.sha256))
            assertFalse("Must not be placeholder zeros for ${manifest.id}", manifest.sha256 == "0".repeat(64))
            assertEquals("MIT", manifest.license)
        }
    }

    @Test
    fun `streaming verifyAndInstall reads source in a single pass and installs atomically`() =
        runTest {
            val payload = ByteArray(128 * 1024) { (it % 251).toByte() }
            val expectedSha = sha256Hex(payload)
            val modelsDir = tempFolder.newFolder("models-single-pass")
            val manifest = testManifest(sizeBytes = payload.size.toLong(), sha256 = expectedSha)
            val repo =
                LocalModelRepository(
                    modelsDir = modelsDir,
                    initialManifests = listOf(manifest),
                    freeSpaceProvider = { payload.size.toLong() * 4L },
                    minFreeMarginBytes = 0L,
                )

            var bytesRead = 0L
            val progressEvents = mutableListOf<Float>()
            val result =
                repo.verifyAndInstall(
                    manifest = manifest,
                    openInputStream = {
                        CountingInputStream(ByteArrayInputStream(payload)) { delta ->
                            bytesRead += delta
                        }
                    },
                    expectedSizeBytes = payload.size.toLong(),
                    onProgress = { progressEvents += it },
                )

            assertTrue(result.isSuccess)
            val installed = result.getOrThrow()
            assertEquals(ModelInstallState.INSTALLED, installed.installState)
            assertEquals(payload.size.toLong(), bytesRead)
            assertTrue(progressEvents.isNotEmpty())
            assertEquals(1f, progressEvents.last(), 0.001f)
            assertTrue(File(requireNotNull(installed.localPath)).isFile)
            assertTrue(modelsDir.listFiles().orEmpty().none { it.name.endsWith(".part") })
        }

    @Test
    fun `streaming verifyAndInstall aborts oversized stream after maxBytes plus one without leaving part file`() =
        runTest {
            val expectedSize = 1024L
            val oversizedPayload = ByteArray(128 * 1024) { 7 }
            val modelsDir = tempFolder.newFolder("models-oversized")
            val manifest = testManifest(sizeBytes = expectedSize, sha256 = "a".repeat(64))
            val repo =
                LocalModelRepository(
                    modelsDir = modelsDir,
                    initialManifests = listOf(manifest),
                    freeSpaceProvider = { oversizedPayload.size.toLong() * 4L },
                    minFreeMarginBytes = 0L,
                )

            var bytesRead = 0L
            val result =
                repo.verifyAndInstall(
                    manifest = manifest,
                    openInputStream = {
                        CountingInputStream(ByteArrayInputStream(oversizedPayload)) { delta ->
                            bytesRead += delta
                        }
                    },
                    expectedSizeBytes = null,
                    onProgress = {},
                )

            assertTrue(result.isFailure)
            val error = result.exceptionOrNull() as ModelVerificationException
            assertEquals(ModelImportFailureReason.SIZE_MISMATCH, error.failureReason)
            assertTrue("Expected <= ${expectedSize + 1} bytes read, got $bytesRead", bytesRead <= expectedSize + 1L)
            assertFalse(File(modelsDir, "${manifest.id}.bin.part").exists())
            assertFalse(File(modelsDir, "${manifest.id}.bin").exists())
        }

    @Test
    fun `streaming verifyAndInstall rejects mismatched expectedSizeBytes before opening stream or creating part file`() =
        runTest {
            val modelsDir = tempFolder.newFolder("models-upfront-size")
            val manifest = testManifest(sizeBytes = 2048L, sha256 = "a".repeat(64))
            val repo =
                LocalModelRepository(
                    modelsDir = modelsDir,
                    initialManifests = listOf(manifest),
                    freeSpaceProvider = { 10_000_000L },
                    minFreeMarginBytes = 0L,
                )

            var streamOpened = false
            val result =
                repo.verifyAndInstall(
                    manifest = manifest,
                    openInputStream = {
                        streamOpened = true
                        ByteArrayInputStream(ByteArray(16))
                    },
                    expectedSizeBytes = 999L,
                    onProgress = {},
                )

            assertTrue(result.isFailure)
            val error = result.exceptionOrNull() as ModelVerificationException
            assertEquals(ModelImportFailureReason.SIZE_MISMATCH, error.failureReason)
            assertFalse(streamOpened)
            assertFalse(File(modelsDir, "${manifest.id}.bin.part").exists())
        }

    @Test
    fun `invalid candidate keeps previously installed model`() =
        runTest {
            val payload = ByteArray(1024) { 3 }
            val manifest = testManifest(sizeBytes = payload.size.toLong(), sha256 = sha256Hex(payload))
            val repo =
                LocalModelRepository(
                    modelsDir = tempFolder.newFolder("models-keep-installed"),
                    initialManifests = listOf(manifest),
                    freeSpaceProvider = { Long.MAX_VALUE },
                    minFreeMarginBytes = 0L,
                )
            val installed =
                repo
                    .verifyAndInstall(manifest, { ByteArrayInputStream(payload) }, payload.size.toLong(), {})
                    .getOrThrow()

            val wrongHash = ByteArray(1024) { 4 }
            val attempts =
                listOf(
                    repo.verifyAndInstall(manifest, { ByteArrayInputStream(wrongHash) }, 1024L, {}),
                    repo.verifyAndInstall(manifest, { ByteArrayInputStream(wrongHash) }, 5L, {}),
                    repo.verifyAndInstall(manifest, { ByteArrayInputStream(ByteArray(10)) }, null, {}),
                    repo.verifyAndInstall(manifest, { throw java.io.IOException("x") }, null, {}),
                )

            assertTrue(attempts.all { it.isFailure })
            assertEquals(installed, repo.observeManifests().first().single { it.id == manifest.id })
            assertTrue(File(requireNotNull(installed.localPath)).readBytes().contentEquals(payload))
        }

    @Test
    fun `cancellation during streaming import deletes partial file and restores state`() =
        runTest {
            val modelsDir = tempFolder.newFolder("models-cancel")
            val manifest = testManifest(sizeBytes = 64 * 1024L, sha256 = "a".repeat(64))
            val repo =
                LocalModelRepository(
                    modelsDir = modelsDir,
                    initialManifests = listOf(manifest),
                    freeSpaceProvider = { 10_000_000L },
                    minFreeMarginBytes = 0L,
                )

            val job =
                async {
                    repo.verifyAndInstall(
                        manifest = manifest,
                        openInputStream = {
                            object : InputStream() {
                                private var remaining = 64 * 1024

                                override fun read(): Int = if (remaining-- > 0) 1 else -1

                                override fun read(
                                    b: ByteArray,
                                    off: Int,
                                    len: Int,
                                ): Int {
                                    if (remaining <= 0) return -1
                                    Thread.sleep(25)
                                    val count = minOf(len, 1024, remaining)
                                    remaining -= count
                                    return count
                                }
                            }
                        },
                        expectedSizeBytes = 64 * 1024L,
                        onProgress = {},
                    )
                }

            delay(10)
            job.cancelAndJoin()
            assertTrue(job.isCancelled)
            assertFalse(File(modelsDir, "${manifest.id}.bin.part").exists())
            assertFalse(File(modelsDir, "${manifest.id}.bin").exists())
            try {
                job.await()
            } catch (_: CancellationException) {
                // expected
            }
        }

    private fun testManifest(
        sizeBytes: Long,
        sha256: String,
    ): ModelManifest =
        ModelManifest(
            id = "whisper-tiny-pt",
            version = "1.0.0",
            architecture = "Whisper tiny",
            languages = listOf("pt"),
            url = "https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-tiny.bin",
            sha256 = sha256,
            sizeBytes = sizeBytes,
            license = "MIT",
            runtime = "whisper.cpp",
            installState = ModelInstallState.NOT_INSTALLED,
        )

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest
            .getInstance("SHA-256")
            .digest(bytes)
            .joinToString("") { "%02x".format(it) }

    private class CountingInputStream(
        delegate: InputStream,
        private val onBytesRead: (Int) -> Unit,
    ) : FilterInputStream(delegate) {
        override fun read(): Int {
            val value = super.read()
            if (value >= 0) onBytesRead(1)
            return value
        }

        override fun read(
            b: ByteArray,
            off: Int,
            len: Int,
        ): Int {
            val count = super.read(b, off, len)
            if (count > 0) onBytesRead(count)
            return count
        }
    }
}
