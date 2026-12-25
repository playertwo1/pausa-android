package com.pausa.android.core.storage

import com.pausa.android.core.storage.crypto.AesGcmFormat
import com.pausa.android.core.storage.crypto.AndroidKeystoreAesGcmCipher
import com.pausa.android.core.storage.crypto.InMemoryAesGcmCipher
import com.pausa.android.core.storage.crypto.KeyUnavailableException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.ProviderException
import java.util.concurrent.Callable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.locks.LockSupport
import javax.crypto.SecretKey

class AndroidKeystoreAesGcmCipherTest {
    @Test
    fun `keyLoader e chamado apenas uma vez em 1500 operacoes de encrypt e decrypt`() {
        val loadCount = AtomicInteger(0)
        val key = InMemoryAesGcmCipher.generateKey()
        val cipher =
            AndroidKeystoreAesGcmCipher {
                loadCount.incrementAndGet()
                key
            }

        repeat(750) { index ->
            val plaintext = "token-$index".toByteArray()
            val ciphertext = cipher.encrypt(plaintext)
            assertArrayEquals(plaintext, cipher.decrypt(ciphertext))
        }

        assertEquals(1, loadCount.get())
    }

    @Test
    fun `threads concorrentes no cold start compartilham uma unica chamada a keyLoader`() {
        val loadCount = AtomicInteger(0)
        val key = InMemoryAesGcmCipher.generateKey()
        val cipher =
            AndroidKeystoreAesGcmCipher {
                loadCount.incrementAndGet()
                Thread.sleep(25)
                key
            }

        val workerCount = 16
        val ready = CountDownLatch(workerCount)
        val start = CountDownLatch(1)
        val executor = Executors.newFixedThreadPool(workerCount)

        try {
            val futures =
                (0 until workerCount).map { workerId ->
                    executor.submit(
                        Callable {
                            ready.countDown()
                            assertTrue(start.await(5, TimeUnit.SECONDS))
                            repeat(20) { iteration ->
                                val plaintext = "worker-$workerId-iter-$iteration".toByteArray()
                                val ciphertext = cipher.encrypt(plaintext)
                                assertArrayEquals(plaintext, cipher.decrypt(ciphertext))
                            }
                        },
                    )
                }

            assertTrue(ready.await(5, TimeUnit.SECONDS))
            start.countDown()
            futures.forEach { it.get(15, TimeUnit.SECONDS) }
        } finally {
            executor.shutdownNow()
        }

        assertEquals(1, loadCount.get())
    }

    @Test
    fun `AUTHENTICATION_FAILED mantem a chave em cache sem recarregar`() {
        val loadCount = AtomicInteger(0)
        val key = InMemoryAesGcmCipher.generateKey()
        val cipher =
            AndroidKeystoreAesGcmCipher {
                loadCount.incrementAndGet()
                key
            }

        val plaintext = "transcricao confidencial".toByteArray()
        val validCiphertext = cipher.encrypt(plaintext)
        assertEquals(1, loadCount.get())

        val tampered =
            validCiphertext.copyOf().apply {
                this[lastIndex] = (this[lastIndex].toInt() xor 0x01).toByte()
            }
        val tamperedError =
            assertThrows(KeyUnavailableException::class.java) {
                cipher.decrypt(tampered)
            }
        assertEquals(KeyUnavailableException.Reason.AUTHENTICATION_FAILED, tamperedError.reason)

        val truncatedError =
            assertThrows(KeyUnavailableException::class.java) {
                cipher.decrypt(ByteArray(10))
            }
        assertEquals(KeyUnavailableException.Reason.AUTHENTICATION_FAILED, truncatedError.reason)

        assertArrayEquals(plaintext, cipher.decrypt(validCiphertext))
        assertArrayEquals(plaintext, cipher.decrypt(cipher.encrypt(plaintext)))
        assertEquals(1, loadCount.get())
    }

    @Test
    fun `KEY_INVALIDATED remove chave do cache e relanca sem tentar novamente`() {
        val loadCount = AtomicInteger(0)
        val rawKey = InMemoryAesGcmCipher.generateKey()
        val firstHandle = FaultySecretKey(rawKey)
        val secondHandle = FaultySecretKey(rawKey)
        val handles = ArrayDeque(listOf(firstHandle, secondHandle))

        val cipher =
            AndroidKeystoreAesGcmCipher {
                loadCount.incrementAndGet()
                handles.removeFirst()
            }

        val plaintext = "segmento inicial".toByteArray()
        assertArrayEquals(plaintext, cipher.decrypt(cipher.encrypt(plaintext)))
        assertEquals(1, loadCount.get())

        firstHandle.failure = {
            KeyUnavailableException(
                KeyUnavailableException.Reason.KEY_INVALIDATED,
                "chave invalidada pelo teste",
            )
        }

        val error =
            assertThrows(KeyUnavailableException::class.java) {
                cipher.encrypt(plaintext)
            }
        assertEquals(KeyUnavailableException.Reason.KEY_INVALIDATED, error.reason)
        assertEquals("nao deve tentar recarregar automaticamente em KEY_INVALIDATED", 1, loadCount.get())

        val recoveredCiphertext = cipher.encrypt(plaintext)
        assertArrayEquals(plaintext, cipher.decrypt(recoveredCiphertext))
        assertEquals("proxima chamada deve recarregar apos eviccao", 2, loadCount.get())
    }

    @Test
    fun `KEY_UNAVAILABLE em handle em cache recarrega uma vez e recupera encrypt e decrypt`() {
        val loadCount = AtomicInteger(0)
        val rawKey = InMemoryAesGcmCipher.generateKey()
        val handle1 = FaultySecretKey(rawKey)
        val handle2 = FaultySecretKey(rawKey)
        val handle3 = FaultySecretKey(rawKey)
        val handles = ArrayDeque(listOf(handle1, handle2, handle3))

        val cipher =
            AndroidKeystoreAesGcmCipher {
                loadCount.incrementAndGet()
                handles.removeFirst()
            }

        val plaintext = "audio pcm chunk".toByteArray()
        val ciphertext = cipher.encrypt(plaintext)
        assertEquals(1, loadCount.get())

        // Simula reinicio do daemon do Keystore: handle1 passa a lancar ProviderException em decrypt.
        handle1.failure = { ProviderException("keystore daemon restarted") }
        assertArrayEquals(plaintext, cipher.decrypt(ciphertext))
        assertEquals(2, loadCount.get())

        // Chamada quente subsequente usa handle2 em cache.
        assertArrayEquals(plaintext, cipher.decrypt(cipher.encrypt(plaintext)))
        assertEquals(2, loadCount.get())

        // Simula novo stale handle em encrypt.
        handle2.failure = { ProviderException("keystore handle stale") }
        val newCiphertext = cipher.encrypt(plaintext)
        assertArrayEquals(plaintext, cipher.decrypt(newCiphertext))
        assertEquals(3, loadCount.get())
    }

    @Test
    fun `KEY_UNAVAILABLE persistente tenta recarregar apenas uma vez e relanca`() {
        val loadCount = AtomicInteger(0)
        val rawKey = InMemoryAesGcmCipher.generateKey()
        val broken1 = FaultySecretKey(rawKey) { ProviderException("falha 1") }
        val broken2 = FaultySecretKey(rawKey) { ProviderException("falha 2") }
        val healthy3 = FaultySecretKey(rawKey)
        val handles = ArrayDeque(listOf(broken1, broken2, healthy3))

        val cipher =
            AndroidKeystoreAesGcmCipher {
                loadCount.incrementAndGet()
                handles.removeFirst()
            }

        val error =
            assertThrows(KeyUnavailableException::class.java) {
                cipher.encrypt("payload".toByteArray())
            }
        assertEquals(KeyUnavailableException.Reason.KEY_UNAVAILABLE, error.reason)
        assertEquals("deve tentar apenas carga inicial + 1 recarga", 2, loadCount.get())

        // handle2 que falhou no retry tambem deve ter sido removido do cache.
        val recovered = cipher.encrypt("payload".toByteArray())
        assertArrayEquals("payload".toByteArray(), cipher.decrypt(recovered))
        assertEquals(3, loadCount.get())
    }

    @Test
    fun `benchmark 1337 operacoes com atraso simulado de Keystore reduz latencia com cache`() {
        val totalOperations = 1_337
        val simulatedLookupDelayNs = 500_000L // 0,5 ms por IPC simulado de Keystore
        val key = InMemoryAesGcmCipher.generateKey()
        val samplePayload = ByteArray(256) { it.toByte() }
        val preEncrypted = AesGcmFormat.seal(key, samplePayload)

        val uncachedLoads = AtomicInteger(0)

        fun uncachedLookup(): SecretKey {
            uncachedLoads.incrementAndGet()
            LockSupport.parkNanos(simulatedLookupDelayNs)
            return key
        }

        // Aquecimento leve da JVM/JCE antes das medicoes.
        repeat(50) {
            AesGcmFormat.open(key, AesGcmFormat.seal(key, samplePayload))
        }

        val uncachedStartNs = System.nanoTime()
        repeat(totalOperations) { index ->
            val loaded = uncachedLookup()
            if (index % 2 == 0) {
                AesGcmFormat.seal(loaded, samplePayload)
            } else {
                AesGcmFormat.open(loaded, preEncrypted)
            }
        }
        val uncachedElapsedNs = System.nanoTime() - uncachedStartNs

        val cachedLoads = AtomicInteger(0)
        val cachedCipher =
            AndroidKeystoreAesGcmCipher {
                cachedLoads.incrementAndGet()
                LockSupport.parkNanos(simulatedLookupDelayNs)
                key
            }

        val cachedStartNs = System.nanoTime()
        repeat(totalOperations) { index ->
            if (index % 2 == 0) {
                cachedCipher.encrypt(samplePayload)
            } else {
                cachedCipher.decrypt(preEncrypted)
            }
        }
        val cachedElapsedNs = System.nanoTime() - cachedStartNs

        val uncachedMs = uncachedElapsedNs / 1_000_000.0
        val cachedMs = cachedElapsedNs / 1_000_000.0
        val speedup = uncachedElapsedNs.toDouble() / cachedElapsedNs.coerceAtLeast(1L).toDouble()
        println(
            "AndroidKeystoreAesGcmCipher benchmark ($totalOperations ops, 0.5ms simulated IPC): " +
                "uncached=${"%.2f".format(uncachedMs)}ms (${uncachedLoads.get()} loads), " +
                "cached=${"%.2f".format(cachedMs)}ms (${cachedLoads.get()} load), " +
                "speedup=${"%.1f".format(speedup)}x",
        )

        assertEquals(totalOperations, uncachedLoads.get())
        assertEquals(1, cachedLoads.get())
        assertTrue(
            "caminho em cache (${"%.2f".format(cachedMs)}ms) deveria ser mais rapido que sem cache (${"%.2f".format(uncachedMs)}ms)",
            cachedElapsedNs < uncachedElapsedNs,
        )
    }

    private class FaultySecretKey(
        private val delegate: SecretKey,
        @Volatile var failure: (() -> RuntimeException)? = null,
    ) : SecretKey {
        override fun getAlgorithm(): String = delegate.algorithm

        override fun getFormat(): String = delegate.format

        override fun getEncoded(): ByteArray {
            failure?.let { throw it() }
            return delegate.encoded
        }
    }
}
