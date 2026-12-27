package com.pausa.android.core.storage

import com.pausa.android.core.storage.crypto.InMemoryAesGcmCipher
import com.pausa.android.core.storage.crypto.KeyUnavailableException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.SecureRandom
import javax.crypto.spec.SecretKeySpec

class AesGcmChunkEncryptionTest {
    private val cipher = InMemoryAesGcmCipher()
    private val random = SecureRandom()

    @Test
    fun `roundtrip de multiplos chunks devolve cada plaintext intacto`() {
        val chunks =
            listOf(0, 1, 15, 16, 17, 4096, 8192).map { size ->
                ByteArray(size) { random.nextInt(256).toByte() }
            }

        val sealed = chunks.map { cipher.encrypt(it) }

        sealed.zip(chunks).forEach { (payload, plain) ->
            assertArrayEquals(plain, cipher.decrypt(payload))
        }
    }

    @Test
    fun `payload tem IV de 12 bytes seguido de ciphertext e tag de 16 bytes`() {
        val sealed = cipher.encrypt(ByteArray(100))

        assertEquals(12 + 100 + 16, sealed.size)
    }

    @Test
    fun `mesmo plaintext gera nonces distintos e ciphertexts distintos`() {
        val plain = "mesmo conteudo".toByteArray()

        val first = cipher.encrypt(plain)
        val second = cipher.encrypt(plain)

        assertFalse(first.copyOfRange(0, 12).contentEquals(second.copyOfRange(0, 12)))
        assertFalse(first.contentEquals(second))
    }

    @Test
    fun `adulteracao de qualquer byte falha com AUTHENTICATION_FAILED`() {
        val sealed = cipher.encrypt("transcricao sensivel".toByteArray())

        for (i in sealed.indices) {
            val tampered = sealed.copyOf()
            tampered[i] = (tampered[i].toInt() xor 0x01).toByte()

            val error = assertThrows(KeyUnavailableException::class.java) { cipher.decrypt(tampered) }

            assertEquals(KeyUnavailableException.Reason.AUTHENTICATION_FAILED, error.reason)
        }
    }

    @Test
    fun `payload truncado abaixo do minimo falha sem decifrar`() {
        val error =
            assertThrows(KeyUnavailableException::class.java) {
                cipher.decrypt(ByteArray(20))
            }

        assertEquals(KeyUnavailableException.Reason.AUTHENTICATION_FAILED, error.reason)
    }

    @Test
    fun `chave diferente nao decifra o payload`() {
        val sealed = cipher.encrypt("conteudo".toByteArray())
        val other = InMemoryAesGcmCipher()

        assertThrows(KeyUnavailableException::class.java) { other.decrypt(sealed) }
    }

    @Test
    fun `mensagem de erro nao expoe plaintext`() {
        val secret = "frase privada do usuario"
        val sealed = cipher.encrypt(secret.toByteArray())
        sealed[sealed.lastIndex] = (sealed[sealed.lastIndex].toInt() xor 0x01).toByte()

        val error = assertThrows(KeyUnavailableException::class.java) { cipher.decrypt(sealed) }

        assertFalse(error.message.orEmpty().contains("frase"))
    }

    @Test
    fun `chave de tamanho diferente de 256 bits e rejeitada`() {
        assertThrows(IllegalArgumentException::class.java) {
            InMemoryAesGcmCipher(SecretKeySpec(ByteArray(16) { 1 }, "AES"))
        }
    }

    @Test
    fun `chave de 256 bits funciona e produz payload legivel`() {
        val key = SecretKeySpec(ByteArray(32) { it.toByte() }, "AES")
        val keyed = InMemoryAesGcmCipher(key)
        val plain = "ok".toByteArray()

        assertTrue(keyed.decrypt(keyed.encrypt(plain)).contentEquals(plain))
    }
}
