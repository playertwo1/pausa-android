package com.pausa.android.core.storage

import com.pausa.android.core.storage.crypto.InMemoryAesGcmCipher
import com.pausa.android.core.storage.crypto.KeyUnavailableException
import com.pausa.android.core.storage.file.EncryptedPcmFileStore
import com.pausa.android.core.storage.file.PrivateFileCorruptedException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.ByteBuffer

class EncryptedPcmFileStoreTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private lateinit var root: File
    private lateinit var store: EncryptedPcmFileStore

    @Before
    fun setUp() {
        root = File(tmp.root, "private_audio")
        store = EncryptedPcmFileStore(root, InMemoryAesGcmCipher(), chunkSamples = 1000)
    }

    @Test
    fun `roundtrip multi chunk com escrita em fatias e leitura em intervalo que cruza chunks`() {
        val samples = ShortArray(3500) { (it * 7 % 30000 - 15000).toShort() }
        val path = store.newRelativePath()

        val written =
            store.write(path) { sink ->
                sink.append(samples.copyOfRange(0, 1234))
                sink.append(samples.copyOfRange(1234, 3500))
            }

        assertEquals(3500L, written.numSamples)
        assertTrue(written.sizeBytes > 0)
        store.read(path) { reader ->
            assertEquals(4, reader.chunkCount)
            assertEquals(3500L, reader.numSamples)
            assertArrayEquals(samples, reader.readSamples(0, 3500))
            assertArrayEquals(samples.copyOfRange(950, 2050), reader.readSamples(950, 1100))
        }
    }

    @Test
    fun `total multiplo do chunk termina com chunk final vazio marcado como LAST`() {
        val path = store.newRelativePath()
        store.write(path) { it.append(ShortArray(2000) { 5 }) }

        store.read(path) { reader ->
            assertEquals(3, reader.chunkCount)
            assertEquals(0, reader.readChunk(2).size)
            assertEquals(2000L, reader.numSamples)
        }
    }

    @Test
    fun `gravacao vazia gera arquivo valido`() {
        val path = store.newRelativePath()

        val written = store.write(path) { }

        assertEquals(0L, written.numSamples)
        store.read(path) { reader ->
            assertEquals(1, reader.chunkCount)
            assertEquals(0, reader.readSamples(0, 10).size)
        }
    }

    @Test
    fun `falha dentro do bloco remove o temporario e nao cria arquivo final`() {
        val path = store.newRelativePath()

        assertThrows(IllegalStateException::class.java) {
            store.write(path) {
                it.append(ShortArray(10))
                error("falha simulada no meio da captura")
            }
        }

        assertFalse(store.exists(path))
        assertEquals(0, root.listFiles()?.size ?: 0)
    }

    @Test
    fun `adulteracao de byte no corpo de um chunk e detectada na leitura`() {
        val path = store.newRelativePath()
        store.write(path) { it.append(ShortArray(2500) { 9 }) }
        val file = File(root, path)
        val bytes = file.readBytes()
        bytes[bytes.size / 2] = (bytes[bytes.size / 2].toInt() xor 0x40).toByte()
        file.writeBytes(bytes)

        assertThrows(KeyUnavailableException::class.java) {
            store.read(path) { it.readSamples(0, 2500) }
        }
    }

    @Test
    fun `truncamento parcial de registro e detectado ao abrir`() {
        val path = store.newRelativePath()
        store.write(path) { it.append(ShortArray(2500) { 3 }) }
        val file = File(root, path)
        file.writeBytes(file.readBytes().copyOf(file.length().toInt() - 5))

        assertThrows(PrivateFileCorruptedException::class.java) { store.read(path) { } }
    }

    @Test
    fun `truncamento em fronteira de chunk e detectado pela flag final ausente`() {
        val path = store.newRelativePath()
        store.write(path) { it.append(ShortArray(2500) { 3 }) }
        val file = File(root, path)
        val bytes = file.readBytes()
        val firstRecordLength = ByteBuffer.wrap(bytes, 0, 4).int
        file.writeBytes(bytes.copyOf(4 + firstRecordLength))

        assertThrows(PrivateFileCorruptedException::class.java) { store.read(path) { } }
    }

    @Test
    fun `deleteFile remove o arquivo e aceita arquivo ausente`() {
        val path = store.newRelativePath()
        store.write(path) { it.append(ShortArray(10)) }

        assertTrue(store.deleteFile(path))
        assertFalse(store.exists(path))
        assertTrue(store.deleteFile(path))
    }

    @Test
    fun `caminhos fora do diretorio privado sao rejeitados`() {
        assertThrows(IllegalArgumentException::class.java) { store.exists("../segredo.pcme") }
        assertThrows(IllegalArgumentException::class.java) { store.exists("sub/a.pcme") }
        assertThrows(IllegalArgumentException::class.java) {
            store.write("../fora.pcme") { }
        }
    }

    @Test
    fun `sweepOrphans remove orfaos e temporarios e preserva arquivos ativos`() {
        val active = store.newRelativePath()
        store.write(active) { it.append(ShortArray(5)) }
        File(root, "orfao.pcme").writeBytes(byteArrayOf(1, 2, 3))
        File(root, "interrompido.pcme.part").writeBytes(byteArrayOf(4))

        val removed = store.sweepOrphans(setOf(active))

        assertEquals(2, removed)
        assertTrue(store.exists(active))
        assertFalse(File(root, "orfao.pcme").exists())
        assertFalse(File(root, "interrompido.pcme.part").exists())
    }
}
