package com.pausa.android.core.storage.crypto

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.ProviderException
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Cifra payloads sensíveis com AES-GCM autenticado (SPEC §9, ADR-004).
 *
 * Formato de saída de [encrypt]: `[12-byte IV][ciphertext + tag GCM de 16 bytes]`.
 * O IV é gerado a cada chamada, portanto o mesmo plaintext nunca produz o mesmo payload.
 */
interface PayloadCipher {
    fun encrypt(plaintext: ByteArray): ByteArray

    fun decrypt(ciphertext: ByteArray): ByteArray
}

/**
 * Material criptografado indisponível ou ilegível.
 *
 * Nunca carrega plaintext nem trecho de conteúdo. [reason] distingue a causa para a UI
 * informar a perda de forma clara sem falhar silenciosamente.
 */
class KeyUnavailableException(
    val reason: Reason,
    message: String,
    cause: Throwable? = null,
) : IllegalStateException(message, cause) {
    enum class Reason {
        /** Chave invalidada de forma permanente pelo Android Keystore. Dados perdidos. */
        KEY_INVALIDATED,

        /** Chave ausente, inacessível ou falha genérica do provedor criptográfico. */
        KEY_UNAVAILABLE,

        /** Tag GCM não confere: conteúdo adulterado, truncado ou cifrado com outra chave. */
        AUTHENTICATION_FAILED,
    }
}

/** Chave AES-GCM não exportável, protegida pelo Android Keystore (produção). */
class AndroidKeystoreAesGcmCipher internal constructor(
    private val keyLoader: () -> SecretKey,
) : PayloadCipher {
    constructor(alias: String = DEFAULT_ALIAS) : this(
        keyLoader = { loadOrCreateKey(alias) },
    )

    @Volatile
    private var cachedKey: SecretKey? = null

    override fun encrypt(plaintext: ByteArray): ByteArray = withKey { key -> AesGcmFormat.seal(key, plaintext) }

    override fun decrypt(ciphertext: ByteArray): ByteArray = withKey { key -> AesGcmFormat.open(key, ciphertext) }

    private inline fun <T> withKey(operation: (SecretKey) -> T): T {
        val key = getOrLoadKey()
        return try {
            operation(key)
        } catch (e: KeyUnavailableException) {
            when (e.reason) {
                KeyUnavailableException.Reason.AUTHENTICATION_FAILED -> throw e
                KeyUnavailableException.Reason.KEY_INVALIDATED -> {
                    evictIfSame(key)
                    throw e
                }
                KeyUnavailableException.Reason.KEY_UNAVAILABLE -> {
                    evictIfSame(key)
                    val reloadedKey = getOrLoadKey()
                    try {
                        operation(reloadedKey)
                    } catch (retryError: KeyUnavailableException) {
                        if (retryError.reason != KeyUnavailableException.Reason.AUTHENTICATION_FAILED) {
                            evictIfSame(reloadedKey)
                        }
                        throw retryError
                    }
                }
            }
        }
    }

    private fun getOrLoadKey(): SecretKey {
        cachedKey?.let { return it }
        return synchronized(LOCK) {
            cachedKey ?: AesGcmFormat.mapKeyErrors { keyLoader() }.also { cachedKey = it }
        }
    }

    private fun evictIfSame(failedKey: SecretKey) {
        synchronized(LOCK) {
            if (cachedKey === failedKey) {
                cachedKey = null
            }
        }
    }

    companion object {
        const val DEFAULT_ALIAS = "pausa.payload.aes256gcm.v1"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private val LOCK = Any()

        private fun loadOrCreateKey(alias: String): SecretKey {
            val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            return (keyStore.getKey(alias, null) as? SecretKey) ?: createKey(alias)
        }

        private fun createKey(alias: String): SecretKey {
            val spec =
                KeyGenParameterSpec
                    .Builder(
                        alias,
                        KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                    ).setKeySize(AesGcmFormat.KEY_BITS)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setRandomizedEncryptionRequired(true)
                    .build()
            return KeyGenerator
                .getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
                .apply { init(spec) }
                .generateKey()
        }
    }
}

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

/** Operações AES-GCM compartilhadas pelas duas implementações. */
internal object AesGcmFormat {
    const val KEY_BITS = 256
    const val IV_BYTES = 12
    const val TAG_BITS = 128
    const val TAG_BYTES = TAG_BITS / 8
    const val OVERHEAD_BYTES = IV_BYTES + TAG_BYTES
    private const val TRANSFORMATION = "AES/GCM/NoPadding"

    fun seal(
        key: SecretKey,
        plaintext: ByteArray,
    ): ByteArray =
        mapKeyErrors {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, key)
            // No Keystore o IV é gerado pelo provedor (randomizado); em JCE também é aleatório de 96 bits.
            val iv = cipher.iv
            check(iv.size == IV_BYTES) { "IV GCM inesperado" }
            iv + cipher.doFinal(plaintext)
        }

    fun open(
        key: SecretKey,
        payload: ByteArray,
    ): ByteArray {
        if (payload.size < OVERHEAD_BYTES) {
            throw KeyUnavailableException(
                KeyUnavailableException.Reason.AUTHENTICATION_FAILED,
                "payload criptografado truncado (${payload.size} bytes)",
            )
        }
        val iv = payload.copyOfRange(0, IV_BYTES)
        val body = payload.copyOfRange(IV_BYTES, payload.size)
        return mapKeyErrors {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
            cipher.doFinal(body)
        }
    }

    /** Traduz falhas do provedor em [KeyUnavailableException] sem expor conteúdo. */
    inline fun <T> mapKeyErrors(block: () -> T): T =
        try {
            block()
        } catch (e: KeyPermanentlyInvalidatedException) {
            throw KeyUnavailableException(
                KeyUnavailableException.Reason.KEY_INVALIDATED,
                "chave do Keystore invalidada; material criptografado perdido",
                e,
            )
        } catch (e: AEADBadTagException) {
            throw KeyUnavailableException(
                KeyUnavailableException.Reason.AUTHENTICATION_FAILED,
                "autenticação AES-GCM falhou: conteúdo adulterado ou chave incorreta",
                e,
            )
        } catch (e: GeneralSecurityException) {
            throw KeyUnavailableException(
                KeyUnavailableException.Reason.KEY_UNAVAILABLE,
                "operação criptográfica indisponível",
                e,
            )
        } catch (e: ProviderException) {
            throw KeyUnavailableException(
                KeyUnavailableException.Reason.KEY_UNAVAILABLE,
                "provedor criptográfico indisponível",
                e,
            )
        }
}
