package com.pausa.android.core.storage.crypto

import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/**
 * Cifra com chave AES-256 mantida apenas em memória. Usada em testes unitários JVM,
 * onde o Android Keystore não está disponível. Não usar em produção.
 */
class InMemoryAesGcmCipher(
    private val key: SecretKey = generateKey(),
) : PayloadCipher {
    init {
        require(key.algorithm.equals("AES", ignoreCase = true)) { "chave deve ser AES" }
        val encoded = requireNotNull(key.encoded) { "chave AES precisa ser exportável em memória" }
        require(encoded.size * 8 == AesGcmFormat.KEY_BITS) { "chave deve ter 256 bits" }
    }

    override fun encrypt(plaintext: ByteArray): ByteArray = AesGcmFormat.seal(key, plaintext)

    override fun decrypt(ciphertext: ByteArray): ByteArray = AesGcmFormat.open(key, ciphertext)

    companion object {
        fun generateKey(): SecretKey = KeyGenerator.getInstance("AES").apply { init(AesGcmFormat.KEY_BITS) }.generateKey()
    }
}
