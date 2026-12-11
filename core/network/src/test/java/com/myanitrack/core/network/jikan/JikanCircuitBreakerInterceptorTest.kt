package com.myanitrack.core.network.jikan

import io.mockk.every
import io.mockk.mockk
import okhttp3.Call
import okhttp3.Interceptor
import okhttp3.Request
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/**
 * Devre kesici.
 *
 * Kritik davranis: devre YALNIZCA Jikan gercekten erisilemez oldugunda acilmali.
 * Cok erken acilirsa calisabilecek ekranlar da hata gosterir - ki ilk surumde
 * tam olarak bu oluyordu, cunku yeniden denemeler ayri hata sayiliyordu.
 */
class JikanCircuitBreakerInterceptorTest {

    private class FakeClock(var now: Long = 0L)

    private fun breaker(clock: FakeClock) =
        JikanCircuitBreakerInterceptor(clock = { clock.now })

    @Test
    @DisplayName("Ust uste uc basarisiz cagri devreyi acar")
    fun `opens after repeated failures`() {
        val subject = breaker(FakeClock())

        repeat(JikanCircuitBreakerInterceptor.FAILURE_THRESHOLD) { subject.recordOutcome(504) }

        assertTrue(subject.isOpen())
    }

    @Test
    @DisplayName("Esik altinda kalan hatalar devreyi acmaz")
    fun `stays closed below threshold`() {
        val subject = breaker(FakeClock())

        repeat(JikanCircuitBreakerInterceptor.FAILURE_THRESHOLD - 1) { subject.recordOutcome(504) }

        assertFalse(subject.isOpen())
    }

    @Test
    @DisplayName("Araya giren basarili yanit sayaci sifirlar")
    fun `success resets the failure count`() {
        val subject = breaker(FakeClock())

        subject.recordOutcome(504)
        subject.recordOutcome(504)
        subject.recordOutcome(200)
        subject.recordOutcome(504)
        subject.recordOutcome(504)

        assertFalse(subject.isOpen(), "Sayac sifirlandigi icin devre kapali kalmaliydi")
    }

    @Test
    @DisplayName("Calisan bir uc, basarisiz onyuklemenin devreyi acmasini engeller")
    fun `working endpoint keeps the circuit closed`() {
        // Gercek senaryo: /top sayfa 1 calisiyor, sayfa 2 onyuklemesi 504 aliyor.
        // Bu, uygulamanin geri kalanini kilitlememeli.
        val subject = breaker(FakeClock())

        subject.recordOutcome(200)
        subject.recordOutcome(504)
        subject.recordOutcome(200)
        subject.recordOutcome(504)

        assertFalse(subject.isOpen())
    }

    @Test
    @DisplayName("Basarili yanit acik devreyi kapatir")
    fun `success closes an open circuit`() {
        val subject = breaker(FakeClock())

        repeat(JikanCircuitBreakerInterceptor.FAILURE_THRESHOLD) { subject.recordOutcome(504) }
        assertTrue(subject.isOpen())

        subject.recordOutcome(200)

        assertFalse(subject.isOpen(), "Servis dondugunde devre kapanmaliydi")
    }

    @Test
    @DisplayName("Devre sure dolunca kendiliginden kapanir")
    fun `circuit closes after the timeout`() {
        val clock = FakeClock()
        val subject = breaker(clock)

        repeat(JikanCircuitBreakerInterceptor.FAILURE_THRESHOLD) { subject.recordOutcome(504) }
        assertTrue(subject.isOpen())

        clock.now += JikanCircuitBreakerInterceptor.CIRCUIT_OPEN_MS + 1

        assertFalse(subject.isOpen())
    }

    @Test
    @DisplayName("429 hiz sinirlayici tarafindan yonetilir, 503 devresini acmaz")
    fun `rate limit responses do not open the server failure breaker`() {
        val subject = breaker(FakeClock())

        repeat(JikanCircuitBreakerInterceptor.FAILURE_THRESHOLD) { subject.recordOutcome(429) }

        assertFalse(subject.isOpen())
    }

    @Test
    @DisplayName("Istemci hatalari (404) devreyi acmaz")
    fun `client errors do not open the breaker`() {
        val subject = breaker(FakeClock())

        repeat(5) { subject.recordOutcome(404) }

        assertFalse(subject.isOpen(), "404 sunucu sorunu degil; devre acilmamali")
    }

    private fun failingChain(error: IOException, canceled: Boolean = false): Interceptor.Chain {
        val call = mockk<Call> { every { isCanceled() } returns canceled }
        return mockk {
            every { request() } returns Request.Builder().url("https://api.jikan.moe/v4/anime/1/full").build()
            every { call() } returns call
            every { proceed(any()) } throws error
        }
    }

    @Test
    @DisplayName("Sunucuya hic baglanilamazsa devre dusuk esikte acilir")
    fun `connection failures open the circuit`() {
        val subject = breaker(FakeClock())

        repeat(JikanCircuitBreakerInterceptor.CONNECTION_FAILURE_THRESHOLD) {
            assertThrows<SocketTimeoutException> {
                subject.intercept(failingChain(SocketTimeoutException("connect timed out")))
            }
        }

        assertTrue(subject.isOpen(), "Erisilemeyen sunucu her ekrani bekletmemeli")
    }

    @Test
    @DisplayName("Devre aciliyken istek aga cikmadan 503 ile doner")
    fun `open circuit short-circuits without touching the network`() {
        val subject = breaker(FakeClock())
        repeat(JikanCircuitBreakerInterceptor.CONNECTION_FAILURE_THRESHOLD) {
            subject.recordConnectionFailure()
        }
        val chain = failingChain(ConnectException("should not be called"))

        val response = subject.intercept(chain)

        assertEquals(JikanCircuitBreakerInterceptor.HTTP_SERVICE_UNAVAILABLE, response.code)
    }

    @Test
    @DisplayName("Iptal edilen istekler baglanti hatasi sayilmaz")
    fun `canceled calls are not counted`() {
        val subject = breaker(FakeClock())

        repeat(JikanCircuitBreakerInterceptor.CONNECTION_FAILURE_THRESHOLD + 2) {
            assertThrows<IOException> {
                subject.intercept(failingChain(IOException("Canceled"), canceled = true))
            }
        }

        assertFalse(subject.isOpen(), "Ekrandan cikmak Jikan-i kapali ilan etmemeli")
    }

    @Test
    @DisplayName("DNS hatasi (cevrimdisi cihaz) devreyi acmaz")
    fun `dns failures do not open the circuit`() {
        val subject = breaker(FakeClock())

        repeat(JikanCircuitBreakerInterceptor.CONNECTION_FAILURE_THRESHOLD + 2) {
            assertThrows<UnknownHostException> {
                subject.intercept(failingChain(UnknownHostException("api.jikan.moe")))
            }
        }

        assertFalse(subject.isOpen())
    }

    @Test
    @DisplayName("Arada gelen HTTP yaniti baglanti hatasi sayacini sifirlar")
    fun `any http response resets connection failures`() {
        val subject = breaker(FakeClock())

        repeat(JikanCircuitBreakerInterceptor.CONNECTION_FAILURE_THRESHOLD - 1) {
            subject.recordConnectionFailure()
        }
        subject.recordOutcome(429)
        subject.recordConnectionFailure()

        assertFalse(subject.isOpen())
    }

    @Test
    @DisplayName("Sure dolduktan sonraki ilk hata devreyi hemen yeniden acar")
    fun `half open circuit reopens on the first failure`() {
        val clock = FakeClock()
        val subject = breaker(clock)
        repeat(JikanCircuitBreakerInterceptor.CONNECTION_FAILURE_THRESHOLD) {
            subject.recordConnectionFailure()
        }
        clock.now += JikanCircuitBreakerInterceptor.CIRCUIT_OPEN_MS + 1
        assertFalse(subject.isOpen())

        subject.recordConnectionFailure()

        assertTrue(subject.isOpen(), "Kesinti surerken yine her ekran 3 kez beklememeli")
    }

    @Test
    @DisplayName("Yari acik devre 5xx ile de yeniden acilir, basariyla tamamen kapanir")
    fun `half open circuit reopens on server error and closes on success`() {
        val clock = FakeClock()
        val subject = breaker(clock)
        repeat(JikanCircuitBreakerInterceptor.FAILURE_THRESHOLD) { subject.recordOutcome(504) }
        clock.now += JikanCircuitBreakerInterceptor.CIRCUIT_OPEN_MS + 1

        subject.recordOutcome(504)
        assertTrue(subject.isOpen())

        clock.now += JikanCircuitBreakerInterceptor.CIRCUIT_OPEN_MS + 1
        subject.recordOutcome(200)
        subject.recordOutcome(504)

        assertFalse(subject.isOpen(), "Basarili yanittan sonra tek 504 devreyi acmamali")
    }
}
