package com.myanitrack.core.network.jikan

import okhttp3.Interceptor
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import java.io.IOException
import java.net.UnknownHostException

/**
 * Jikan erisilemez oldugunda israrci olmayi birakir.
 *
 * Iki ayri kesinti bicimi var:
 *
 * - **Jikan ayakta ama MAL-a ulasamiyor:** onbelleginde olmayan her uc icin 504
 *   doner. Ust uste [FAILURE_THRESHOLD] 5xx yanitindan sonra devre acilir.
 * - **Jikan sunucusunun kendisine ulasilamiyor:** TCP baglantisi zaman asimina
 *   ugrar, hic HTTP yaniti gelmez. Her cagri baglanti zaman asimi kadar bekletir;
 *   bu yuzden daha dusuk bir esikle ([CONNECTION_FAILURE_THRESHOLD]) acilir.
 *
 * Devre acikken [CIRCUIT_OPEN_MS] boyunca istekler AGA HIC CIKMADAN 503 ile
 * doner; repository katmani bayat onbellege ya da MAL-a duser, kullanici bosuna
 * beklemez. Sure dolunca devre "yari acik" olur: ilk basarisiz cagri onu hemen
 * yeniden acar, tek bir basarili yanit ise tamamen kapatir.
 */
class JikanCircuitBreakerInterceptor(
    private val clock: () -> Long = { System.currentTimeMillis() },
) : Interceptor {

    private var consecutiveFailures = 0
    private var consecutiveConnectionFailures = 0
    private var openUntil = 0L
    private val lock = Any()

    override fun intercept(chain: Interceptor.Chain): Response {
        if (isOpen()) {
            return unavailableResponse(chain)
        }

        val response = try {
            chain.proceed(chain.request())
        } catch (io: IOException) {
            // Kullanici ekrandan ciktigi icin iptal edilen istek sunucu hakkinda bir
            // sey soylemez. DNS hatasi da cogunlukla cihazin cevrimdisi oldugunu
            // gosterir; o durumda "servis yanit vermiyor" demek yaniltici olur.
            if (!chain.call().isCanceled() && io !is UnknownHostException) {
                recordConnectionFailure()
            }
            throw io
        }
        recordOutcome(response.code)
        return response
    }

    internal fun isOpen(): Boolean = synchronized(lock) { clock() < openUntil }

    internal fun recordOutcome(code: Int) {
        synchronized(lock) {
            // Herhangi bir HTTP yaniti sunucuya ulasilabildigini gosterir.
            consecutiveConnectionFailures = 0
            // 429 (Too Many Requests) devreyi acmiyor; JikanRateLimitInterceptor
            // zaten bekletiyor. Devre sadece 5xx (sunucu coktuyse) hatalariyla acilir.
            if (code in UPSTREAM_FAILURE_CODES) {
                consecutiveFailures++
                if (consecutiveFailures >= FAILURE_THRESHOLD || isHalfOpen()) open()
            } else if (code == HTTP_OK || code == HTTP_NOT_FOUND) {
                // Basarili yanit veya kesin "yok" (404) devreyi kapatir.
                close()
            }
        }
    }

    /** Hic HTTP yaniti alinamadan biten cagri (baglanti reddi, zaman asimi...). */
    internal fun recordConnectionFailure() {
        synchronized(lock) {
            consecutiveConnectionFailures++
            if (consecutiveConnectionFailures >= CONNECTION_FAILURE_THRESHOLD || isHalfOpen()) open()
        }
    }

    /** Devre en az bir kez acildi, suresi doldu ama henuz basarili yanit gelmedi. */
    private fun isHalfOpen(): Boolean = openUntil != 0L && clock() >= openUntil

    private fun open() {
        openUntil = clock() + CIRCUIT_OPEN_MS
        consecutiveFailures = 0
        consecutiveConnectionFailures = 0
    }

    private fun close() {
        openUntil = 0L
        consecutiveFailures = 0
        consecutiveConnectionFailures = 0
    }

    private fun unavailableResponse(chain: Interceptor.Chain): Response = Response.Builder()
        .request(chain.request())
        .protocol(Protocol.HTTP_1_1)
        .code(HTTP_SERVICE_UNAVAILABLE)
        .message("Jikan unavailable (circuit open)")
        .body("".toResponseBody(null))
        .build()

    internal companion object {
        private val UPSTREAM_FAILURE_CODES = listOf(
            500, // Internal Server Error
            502, // Bad Gateway
            503, // Service Unavailable
            504  // Gateway Timeout
        )

        const val HTTP_OK = 200
        const val HTTP_NOT_FOUND = 404
        const val HTTP_SERVICE_UNAVAILABLE = 503

        /**
         * Ust uste kac hata sonrasi devre acilir.
         *
         * 3-ten 8-e cikarildi: Sayfa yuklenirken ayni anda bircok kaynak (karakterler,
         * staff, oneriler vb.) istenir. Jikan kisa bir sure 504 verirse 3 hata cok
         * cabuk birikir ve tum uygulamayi 1 dakika kilitler. 8 daha toleransli.
         */
        const val FAILURE_THRESHOLD = 8

        /**
         * Ust uste kac baglanti hatasi sonrasi devre acilir.
         *
         * 504 tek bir onbelleksiz uca ozgu olabilir; ama sunucuya hic
         * baglanilamiyorsa her uc ayni sekilde basarisiz olur ve her biri
         * kullaniciyi baglanti zaman asimi kadar bekletir. Bu yuzden esik daha dusuk.
         */
        const val CONNECTION_FAILURE_THRESHOLD = 3

        /** Devre ne kadar acik kalsin (ms). 60s -> 20s. */
        const val CIRCUIT_OPEN_MS = 20_000L
    }
}
