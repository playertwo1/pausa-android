package com.pausa.android.core.asr

import com.pausa.android.core.domain.model.ModelInstallState
import com.pausa.android.core.domain.model.ModelManifest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class LocalModelRepositoryTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun verifyAndInstall_validFile_installsAtomicallyAndLeavesNoPartFile() =
        runTest {
            val modelsDir = tempFolder.newFolder("models")
            val sourceFile = createPayloadFile("tiny-valid.bin", "conteudo-modelo-pt-br-valido".repeat(100))
            val validSha = Sha256Verifier.computeSha256(sourceFile)
            val manifest =
                testManifest(
                    id = "whisper-tiny-pt-q5_1",
                    sha256 = validSha,
                    sizeBytes = sourceFile.length(),
                )

            val repo =
                LocalModelRepository(
                    modelsDir = modelsDir,
                    initialManifests = listOf(manifest),
                    freeSpaceProvider = { Long.MAX_VALUE },
                    minFreeMarginBytes = 0L,
                )

            val result = repo.verifyAndInstall(manifest, sourceFile.absolutePath)

            assertTrue("Instalação deveria ter sucesso", result.isSuccess)
            val installed = result.getOrThrow()
            assertEquals(ModelInstallState.INSTALLED, installed.installState)
            assertNotNull(installed.localPath)

            val targetFile = File(installed.localPath!!)
            assertTrue("Arquivo final deve existir", targetFile.isFile)
            assertEquals(sourceFile.length(), targetFile.length())
            assertFalse("Arquivo .part não deve permanecer após rename", File("${targetFile.absolutePath}.part").exists())
            assertTrue(repo.isModelInstalledAndVerified(manifest.id))
            assertEquals(targetFile.absolutePath, repo.getInstalledModelFile(manifest.id)?.absolutePath)
        }

    @Test
    fun verifyAndInstall_hashMismatch_rejectsDeletesPartAndMarksCorrupt() =
        runTest {
            val modelsDir = tempFolder.newFolder("models")
            val sourceFile = createPayloadFile("tiny-corrupt.bin", "dados-alterados-corrompidos")
            val wrongSha = "a".repeat(64)
            val manifest =
                testManifest(
                    id = "whisper-tiny-pt-q5_1",
                    sha256 = wrongSha,
                    sizeBytes = sourceFile.length(),
                )

            val repo =
                LocalModelRepository(
                    modelsDir = modelsDir,
                    initialManifests = listOf(manifest),
                    freeSpaceProvider = { Long.MAX_VALUE },
                    minFreeMarginBytes = 0L,
                )

            val result = repo.verifyAndInstall(manifest, sourceFile.absolutePath)

            assertTrue("Instalação com hash divergente deve falhar", result.isFailure)
            assertTrue(result.exceptionOrNull() is ModelVerificationException)

            val partFiles = modelsDir.listFiles { file -> file.name.endsWith(".part") }.orEmpty()
            assertTrue("Arquivo .part deve ser apagado após falha (AC05)", partFiles.isEmpty())

            val current = repo.observeManifests().first().first { it.id == manifest.id }
            assertEquals(ModelInstallState.CORRUPT, current.installState)
            assertNull(current.localPath)
            assertFalse(repo.isModelInstalledAndVerified(manifest.id))
            assertNull(repo.getInstalledModelFile(manifest.id))
        }

    @Test
    fun verifyAndInstall_urlOutsideAllowlist_rejected() =
        runTest {
            val modelsDir = tempFolder.newFolder("models")
            val sourceFile = createPayloadFile("tiny.bin", "payload")
            val validSha = Sha256Verifier.computeSha256(sourceFile)

            val disallowedUrls =
                listOf(
                    "http://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-tiny-q5_1.bin",
                    "https://evil.example.com/ggml-tiny-q5_1.bin",
                    "https://user:pass@huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-tiny-q5_1.bin",
                    "https://huggingface.co:8443/ggerganov/whisper.cpp/resolve/main/ggml-tiny-q5_1.bin",
                )

            val repo =
                LocalModelRepository(
                    modelsDir = modelsDir,
                    initialManifests = emptyList(),
                    freeSpaceProvider = { Long.MAX_VALUE },
                    minFreeMarginBytes = 0L,
                )

            for (badUrl in disallowedUrls) {
                val manifest =
                    testManifest(
                        id = "whisper-tiny-pt-q5_1",
                        sha256 = validSha,
                        sizeBytes = sourceFile.length(),
                        url = badUrl,
                    )
                val result = repo.verifyAndInstall(manifest, sourceFile.absolutePath)
                assertTrue("URL não permitida deve falhar: $badUrl", result.isFailure)
                assertTrue(
                    "Exceção esperada InvalidModelUrlException para $badUrl",
                    result.exceptionOrNull() is InvalidModelUrlException,
                )
            }
        }

    @Test
    fun removeModel_blockedWhileInUse_andAllowedAfterRelease() =
        runTest {
            val modelsDir = tempFolder.newFolder("models")
            val sourceFile = createPayloadFile("tiny-inuse.bin", "conteudo-em-uso")
            val validSha = Sha256Verifier.computeSha256(sourceFile)
            val manifest =
                testManifest(
                    id = "whisper-tiny-pt-q5_1",
                    sha256 = validSha,
                    sizeBytes = sourceFile.length(),
                )

            val repo =
                LocalModelRepository(
                    modelsDir = modelsDir,
                    initialManifests = listOf(manifest),
                    freeSpaceProvider = { Long.MAX_VALUE },
                    minFreeMarginBytes = 0L,
                )

            val installed = repo.verifyAndInstall(manifest, sourceFile.absolutePath).getOrThrow()
            val installedFile = File(installed.localPath!!)

            repo.setActiveInUseModelId(manifest.id)
            var thrown: Throwable? = null
            try {
                repo.removeModel(manifest.id)
            } catch (e: Throwable) {
                thrown = e
            }

            assertTrue("Remoção durante uso deve lançar ModelInUseException", thrown is ModelInUseException)
            assertTrue("Arquivo instalado deve permanecer intacto enquanto em uso", installedFile.exists())

            repo.setActiveInUseModelId(null)
            repo.removeModel(manifest.id)

            assertFalse("Arquivo instalado deve ser removido após liberar o modelo", installedFile.exists())
            val updated = repo.observeManifests().first().first { it.id == manifest.id }
            assertEquals(ModelInstallState.NOT_INSTALLED, updated.installState)
            assertNull(updated.localPath)
        }

    @Test
    fun verifyAndInstall_insufficientSpace_rejected() =
        runTest {
            val modelsDir = tempFolder.newFolder("models")
            val sourceFile = createPayloadFile("tiny-space.bin", "payload-maior-que-espaco")
            val validSha = Sha256Verifier.computeSha256(sourceFile)
            val manifest =
                testManifest(
                    id = "whisper-tiny-pt-q5_1",
                    sha256 = validSha,
                    sizeBytes = sourceFile.length(),
                )

            val repo =
                LocalModelRepository(
                    modelsDir = modelsDir,
                    initialManifests = listOf(manifest),
                    freeSpaceProvider = { 5L },
                    minFreeMarginBytes = 10L,
                )

            val result = repo.verifyAndInstall(manifest, sourceFile.absolutePath)
            assertTrue(result.isFailure)
            assertTrue(result.exceptionOrNull() is InsufficientStorageException)
        }

    @Test
    fun verifyAndInstall_englishOnlyModel_rejected() =
        runTest {
            val modelsDir = tempFolder.newFolder("models")
            val sourceFile = createPayloadFile("tiny-en.bin", "payload")
            val validSha = Sha256Verifier.computeSha256(sourceFile)
            val manifest =
                testManifest(
                    id = "whisper-tiny.en",
                    sha256 = validSha,
                    sizeBytes = sourceFile.length(),
                )

            val repo =
                LocalModelRepository(
                    modelsDir = modelsDir,
                    initialManifests = listOf(manifest),
                    freeSpaceProvider = { Long.MAX_VALUE },
                    minFreeMarginBytes = 0L,
                )

            val result = repo.verifyAndInstall(manifest, sourceFile.absolutePath)
            assertTrue(result.isFailure)
            assertTrue(result.exceptionOrNull() is ModelVerificationException)
        }

    @Test
    fun catalogJson_roundTrip_preservesManifests() {
        val originals = ModelManifestCatalog.defaultManifests()
        val serialized = ModelManifestCatalog.catalogToJson(originals)
        val parsed = ModelManifestCatalog.catalogFromJson(serialized)

        assertEquals(originals, parsed)
    }

    private fun createPayloadFile(
        name: String,
        content: String,
    ): File {
        val file = tempFolder.newFile(name)
        file.writeText(content, Charsets.UTF_8)
        return file
    }

    private fun testManifest(
        id: String,
        sha256: String,
        sizeBytes: Long,
        url: String = "https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-tiny-q5_1.bin",
    ) = ModelManifest(
        id = id,
        version = "1.0.0",
        architecture = "whisper-tiny-q5_1",
        languages = listOf("pt"),
        url = url,
        sha256 = sha256,
        sizeBytes = sizeBytes,
        license = "MIT",
        runtime = ModelManifestCatalog.RUNTIME_WHISPER_CPP,
    )
}
