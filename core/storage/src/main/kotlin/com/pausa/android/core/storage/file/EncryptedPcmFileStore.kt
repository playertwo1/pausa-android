package com.pausa.android.core.storage.file

import com.pausa.android.core.storage.crypto.AesGcmFormat
import com.pausa.android.core.storage.crypto.PayloadCipher
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID

/**
 * Áudio PCM16 mono/estéreo intercalado criptografado em chunks autenticados (SPEC §9, ADR-004).
 *
 * Formato do arquivo, repetido para cada chunk em sequência:
 * `[4-byte payloadLen BE][12-byte IV][ciphertext + tag]`, onde o payload cifrado contém
 * `[4-byte chunkIndex BE][1-byte flags][PCM16 little-endian]`.
 *
 * O índice e a flag `LAST` dentro do plaintext impedem reordenação, duplicação e truncamento
 * silencioso de chunks dentro do mesmo arquivo. Escritas vão para `*.part` e só são
 * renomeadas após `fsync`, então um crash nunca deixa um arquivo final incompleto.
 *
 * Todos os caminhos são relativos a [rootDir] (diretório privado `filesDir/private_audio/`).
 */
class EncryptedPcmFileStore(
    private val rootDir: File,
    private val cipher: PayloadCipher,
    private val chunkSamples: Int = DEFAULT_CHUNK_SAMPLES,
) {
    init {
        require(chunkSamples in 1..MAX_CHUNK_SAMPLES) { "chunkSamples fora do intervalo: $chunkSamples" }
    }

    /** Gera um caminho relativo único e não identificável pelo usuário. */
    fun newRelativePath(): String = "${UUID.randomUUID()}$EXTENSION"

    /**
     * Grava um arquivo novo de forma atômica. [block] recebe um [PcmSink] para anexar amostras.
     * Em falha, o temporário é removido em `finally` e nenhum arquivo final é criado.
     */
    fun write(
        relativePath: String,
        block: (PcmSink) -> Unit,
    ): WrittenPcm {
        val target = resolve(relativePath)
        val temp = File(target.parentFile, target.name + TEMP_SUFFIX)
        target.parentFile?.mkdirs()
        var committed = false
        try {
            val written =
                FileOutputStream(temp).use { fos ->
                    val sink = PcmSink(BufferedOutputStream(fos), cipher, chunkSamples)
                    block(sink)
                    sink.finish().also { fos.fd.sync() }
                }
            Files.move(temp.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE)
            committed = true
            return written
        } finally {
            if (!committed) temp.delete()
        }
    }

    /**
     * Abre um arquivo para leitura descriptografando somente os chunks necessários.
     * Valida a estrutura inteira ao abrir (sequência de índices, flag final e truncamento).
     */
    fun <R> read(
        relativePath: String,
        block: (PcmReader) -> R,
    ): R {
        val file = resolve(relativePath)
        if (!file.isFile) throw FileNotFoundException("áudio privado ausente")
        RandomAccessFile(file, "r").use { raf ->
            return block(PcmReader.open(raf, cipher))
        }
    }

    fun exists(relativePath: String): Boolean = resolve(relativePath).isFile

    /**
     * Remove o arquivo e seu temporário. Retorna `true` quando nenhum dos dois existe mais.
     * Idempotente: chamar com arquivo ausente retorna `true`.
     */
    fun deleteFile(relativePath: String): Boolean {
        val target = resolve(relativePath)
        val temp = File(target.parentFile, target.name + TEMP_SUFFIX)
        target.delete()
        temp.delete()
        return !target.exists() && !temp.exists()
    }

    /**
     * Remove arquivos do diretório privado que não estão em [activePaths], além de qualquer
     * temporário `*.part`. Retorna a quantidade removida. Deve rodar na inicialização, antes de
     * qualquer captura, porque um arquivo recém-escrito ainda sem linha no banco seria removido.
     */
    fun sweepOrphans(activePaths: Set<String>): Int {
        val files = rootDir.canonicalFile.listFiles() ?: return 0
        var removed = 0
        for (file in files) {
            if (!file.isFile) continue
            val orphan = file.name.endsWith(TEMP_SUFFIX) || file.name !in activePaths
            if (orphan && file.delete()) removed++
        }
        return removed
    }

    /** Aceita somente filhos diretos de [rootDir]; rejeita traversal e subdiretórios. */
    private fun resolve(relativePath: String): File {
        require(relativePath.isNotBlank()) { "caminho vazio" }
        val root = rootDir.canonicalFile
        val candidate = File(root, relativePath).canonicalFile
        require(candidate.parentFile == root) { "caminho fora do diretório privado de áudio" }
        return candidate
    }

    companion object {
        const val DEFAULT_CHUNK_SAMPLES = 8192
        const val MAX_CHUNK_SAMPLES = 1 shl 20
        const val EXTENSION = ".pcme"
        const val TEMP_SUFFIX = ".part"
    }
}

data class WrittenPcm(
    val numSamples: Long,
    val sizeBytes: Long,
)

/** Escritor de amostras. Só é utilizável dentro do bloco de [EncryptedPcmFileStore.write]. */
class PcmSink internal constructor(
    private val out: OutputStream,
    private val cipher: PayloadCipher,
    private val chunkSamples: Int,
) {
    private val pending = ShortArray(chunkSamples)
    private var pendingCount = 0
    private var chunkIndex = 0
    private var totalSamples = 0L
    private var bytesWritten = 0L
    private var finished = false

    fun append(samples: ShortArray) {
        check(!finished) { "sink já finalizado" }
        var offset = 0
        while (offset < samples.size) {
            val n = minOf(chunkSamples - pendingCount, samples.size - offset)
            System.arraycopy(samples, offset, pending, pendingCount, n)
            pendingCount += n
            offset += n
            totalSamples += n
            if (pendingCount == chunkSamples) flushChunk(last = false)
        }
    }

    internal fun finish(): WrittenPcm {
        check(!finished) { "sink já finalizado" }
        // Sempre existe exatamente um chunk LAST, mesmo que vazio.
        flushChunk(last = true)
        out.flush()
        finished = true
        return WrittenPcm(numSamples = totalSamples, sizeBytes = bytesWritten)
    }

    private fun flushChunk(last: Boolean) {
        val plain = ByteBuffer.allocate(HEADER_BYTES + pendingCount * 2)
        plain.putInt(chunkIndex)
        plain.put(if (last) FLAG_LAST else 0)
        plain.order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until pendingCount) plain.putShort(pending[i])

        val payload = cipher.encrypt(plain.array())
        val length = ByteBuffer.allocate(LENGTH_BYTES).putInt(payload.size).array()
        out.write(length)
        out.write(payload)
        bytesWritten += LENGTH_BYTES + payload.size
        chunkIndex++
        pendingCount = 0
    }

    private companion object {
        const val LENGTH_BYTES = 4
        const val HEADER_BYTES = 5
        const val FLAG_LAST: Byte = 1
    }
}

/** Leitor com acesso por intervalo de amostras. Descriptografa apenas os chunks solicitados. */
class PcmReader private constructor(
    private val raf: RandomAccessFile,
    private val cipher: PayloadCipher,
    private val payloadOffsets: LongArray,
    private val payloadLengths: IntArray,
    private val chunkStartSamples: LongArray,
) {
    val chunkCount: Int get() = payloadOffsets.size
    val numSamples: Long get() = chunkStartSamples.last()

    /** Descriptografa e devolve as amostras do chunk [index]. */
    fun readChunk(index: Int): ShortArray {
        require(index in 0 until chunkCount) { "chunk fora do intervalo: $index" }
        val payload = ByteArray(payloadLengths[index])
        raf.seek(payloadOffsets[index])
        raf.readFully(payload)
        val plain = cipher.decrypt(payload)
        if (plain.size < HEADER_BYTES || (plain.size - HEADER_BYTES) % 2 != 0) {
            throw PrivateFileCorruptedException("chunk com tamanho inválido")
        }
        val buffer = ByteBuffer.wrap(plain)
        val storedIndex = buffer.int
        val flags = buffer.get()
        val isLast = (flags.toInt() and FLAG_LAST.toInt()) != 0
        if (storedIndex != index || isLast != (index == chunkCount - 1)) {
            throw PrivateFileCorruptedException("sequência de chunks inconsistente")
        }
        buffer.order(ByteOrder.LITTLE_ENDIAN)
        val samples = ShortArray((plain.size - HEADER_BYTES) / 2)
        for (i in samples.indices) samples[i] = buffer.short
        return samples
    }

    /** Lê até [count] amostras a partir de [startSample], cruzando chunks quando necessário. */
    fun readSamples(
        startSample: Long,
        count: Int,
    ): ShortArray {
        require(startSample >= 0 && count >= 0) { "intervalo inválido" }
        val end = minOf(startSample + count, numSamples)
        if (end <= startSample) return ShortArray(0)
        val result = ShortArray((end - startSample).toInt())
        var chunk = chunkIndexOf(startSample)
        while (chunk < chunkCount && chunkStartSamples[chunk] < end) {
            val samples = readChunk(chunk)
            val chunkStart = chunkStartSamples[chunk]
            val from = maxOf(startSample, chunkStart) - chunkStart
            val to = minOf(end, chunkStartSamples[chunk + 1]) - chunkStart
            System.arraycopy(
                samples,
                from.toInt(),
                result,
                (chunkStart + from - startSample).toInt(),
                (to - from).toInt(),
            )
            chunk++
        }
        return result
    }

    private fun chunkIndexOf(sample: Long): Int {
        var low = 0
        var high = chunkCount - 1
        while (low < high) {
            val mid = (low + high + 1) ushr 1
            if (chunkStartSamples[mid] <= sample) low = mid else high = mid - 1
        }
        return low
    }

    companion object {
        private const val LENGTH_BYTES = 4
        private const val HEADER_BYTES = 5
        private const val FLAG_LAST: Byte = 1
        private const val MIN_PAYLOAD = AesGcmFormat.OVERHEAD_BYTES + HEADER_BYTES

        /** Varre os tamanhos de registro sem descriptografar, então o custo é proporcional ao número de chunks. */
        internal fun open(
            raf: RandomAccessFile,
            cipher: PayloadCipher,
        ): PcmReader {
            val offsets = ArrayList<Long>()
            val lengths = ArrayList<Int>()
            val starts = ArrayList<Long>()
            var position = 0L
            var samples = 0L
            val fileLength = raf.length()
            while (position < fileLength) {
                if (fileLength - position < LENGTH_BYTES) throw truncated()
                raf.seek(position)
                val payloadLength = raf.readInt()
                val payloadStart = position + LENGTH_BYTES
                if (payloadLength < MIN_PAYLOAD || payloadStart + payloadLength > fileLength) throw truncated()
                val plainSamples = (payloadLength - AesGcmFormat.OVERHEAD_BYTES - HEADER_BYTES) / 2
                if ((payloadLength - AesGcmFormat.OVERHEAD_BYTES - HEADER_BYTES) % 2 != 0) {
                    throw PrivateFileCorruptedException("registro com tamanho inválido")
                }
                offsets.add(payloadStart)
                lengths.add(payloadLength)
                starts.add(samples)
                samples += plainSamples
                position = payloadStart + payloadLength
            }
            if (offsets.isEmpty()) throw truncated()
            starts.add(samples)
            val reader =
                PcmReader(
                    raf = raf,
                    cipher = cipher,
                    payloadOffsets = offsets.toLongArray(),
                    payloadLengths = lengths.toIntArray(),
                    chunkStartSamples = starts.toLongArray(),
                )
            // Valida a flag LAST e a sequência do último chunk: detecta truncamento em fronteira de chunk.
            reader.readChunk(reader.chunkCount - 1)
            return reader
        }

        private fun truncated() = PrivateFileCorruptedException("arquivo de áudio truncado ou vazio")
    }
}

/** Estrutura do arquivo de áudio inválida (truncado, reordenado ou sem chunk final). */
class PrivateFileCorruptedException(
    message: String,
) : IllegalStateException(message)
