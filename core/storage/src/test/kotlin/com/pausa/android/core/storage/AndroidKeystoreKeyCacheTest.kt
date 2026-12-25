package com.pausa.android.core.storage

import com.pausa.android.core.storage.crypto.AndroidKeystoreAesGcmCipher
import com.pausa.android.core.storage.crypto.InMemoryAesGcmCipher
import com.pausa.android.core.storage.crypto.KeyUnavailableException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.security.GeneralSecurityException
import java.util.concurrent.Callable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

class AndroidKeystoreKeyCacheTest {

    @Test
    fun `carrega SecretKey apenas uma vez entre multiplas chamadas de encrypt e decrypt`() {
        val key = InMemoryAesGcmCipher.generateKey()
        val loadCount = AtomicInteger(0)
        val cipher = AndroidKeystoreAesGcmCipher(
            alias = "test.cached.alias",
            keyLoader = {
                loadCount.incrementAndGet()
                key
            },
        )

        repeat(10) { idx ->
            val plain = "palavra-$idx".toByteArray()
            val sealed = cipher.encrypt(plain)
            assertArrayEquals(plain, cipher.decrypt(sealed))
        }

        assertEquals(1, loadCount.get())
    }

    @Test
    fun `double-checked locking carrega SecretKey apenas uma vez sob concorrencia`() {
        val key = InMemoryAesGcmCipher.generateKey()
        val loadCount = AtomicInteger(0)
        val cipher = AndroidKeystoreAesGcmCipher(
            alias = "test.concurrent.alias",
            keyLoader = {
                loadCount.incrementAndGet()
                Thread.sleep(20)
                key
            },
        )

        val threads = 8
        val startLatch = CountDownLatch(1)
        val executor = Executors.newFixedThreadPool(threads)
        try {
            val tasks = (0 until threads).map { idx ->
                Callable {
                    startLatch.await()
                    val plain = "token-$idx".toByteArray()
                    val sealed = cipher.encrypt(plain)
                    assertArrayEquals(plain, cipher.decrypt(sealed))
                }
            }
            val futures = tasks.map { executor.submit(it) }
            startLatch.countDown()
            futures.forEach { it.get() }
        } finally {
            executor.shutdownNow()
        }

        assertEquals(1, loadCount.get())
    }

    @Test
    fun `limpa cache quando ocorre KeyUnavailableException e recarrega na chamada seguinte`() {
        val firstKey = InMemoryAesGcmCipher.generateKey()
        val secondKey = InMemoryAesGcmCipher.generateKey()
        val currentKey = AtomicReference(firstKey)
        val loadCount = AtomicInteger(0)
        val cipher = AndroidKeystoreAesGcmCipher(
            alias = "test.invalidation.alias",
            keyLoader = {
                loadCount.incrementAndGet()
                currentKey.get()
            },
        )

        val sealed = cipher.encrypt("conteudo".toByteArray())
        assertEquals(1, loadCount.get())

        // Adulterar payload dispara KeyUnavailableException (AUTHENTICATION_FAILED) e invalida o cache.
        val tampered = sealed.copyOf().apply { this[lastIndex] = (this[lastIndex].toInt() xor 0x01).toByte() }
        val error = assertThrows(KeyUnavailableException::class.java) { cipher.decrypt(tampered) }
        assertEquals(KeyUnavailableException.Reason.AUTHENTICATION_FAILED, error.reason)

        // Próxima chamada recarrega a chave do provedor.
        currentKey.set(secondKey)
        val newPlain = "novo-conteudo".toByteArray()
        val newSealed = cipher.encrypt(newPlain)
        assertArrayEquals(newPlain, cipher.decrypt(newSealed))
        assertEquals(2, loadCount.get())
    }

    @Test
    fun `falha do provedor no keyLoader nao deixa cache corrompido e permite recuperacao`() {
        val key = InMemoryAesGcmCipher.generateKey()
        val attempts = AtomicInteger(0)
        val cipher = AndroidKeystoreAesGcmCipher(
            alias = "test.retry.alias",
            keyLoader = {
                if (attempts.incrementAndGet() == 1) {
                    throw GeneralSecurityException("keystore temporariamente indisponivel")
                }
                key
            },
        )

        val error = assertThrows(KeyUnavailableException::class.java) {
            cipher.encrypt("teste".toByteArray())
        }
        assertEquals(KeyUnavailableException.Reason.KEY_UNAVAILABLE, error.reason)

        val plain = "recuperado".toByteArray()
        val sealed = cipher.encrypt(plain)
        assertArrayEquals(plain, cipher.decrypt(sealed))
        assertEquals(2, attempts.get())
    }
}
