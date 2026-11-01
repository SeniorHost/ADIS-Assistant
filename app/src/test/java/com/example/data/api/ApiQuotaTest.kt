package com.example.data.api

import android.app.Application
import com.example.local.*
import kotlinx.coroutines.runBlocking
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28])
class ApiQuotaTest {
    @Test fun retryAfterSecondsStopsFurtherRequestsWithoutFallbackOrSleeping() = runBlocking {
        var now = 1700000000000L; var calls = 0
        val cooldown = ApiCooldown { now }
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            calls++
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(429).message("quota")
                .header("Retry-After", "120").body("private-provider-body".toResponseBody("application/json".toMediaType())).build()
        }.build()
        val api = GeminiManager({ "test-key-not-a-credential" }, { true }, client, "https://example.test/models", listOf("first", "second"), cooldown)
        assertTrue(api.processUserQuery("Último terremoto en Chile").isFailure)
        assertEquals(1, calls)
        assertTrue(api.processUserQuery("Otra consulta externa").exceptionOrNull()!!.message!!.contains("120"))
        assertEquals(1, calls)
        now += 119000
        assertTrue(api.processUserQuery("Hola").isFailure); assertEquals(1, calls)
        now += 1000
        api.processUserQuery("Hola"); assertEquals(2, calls)
    }
    @Test fun httpDateAndMalformedRetryAfterAreBoundedAndExplicit() {
        var now = Instant.parse("2026-01-01T12:00:00Z").toEpochMilli()
        val cooldown = ApiCooldown { now }
        val date = DateTimeFormatter.RFC_1123_DATE_TIME.format(Instant.ofEpochMilli(now + 90000).atZone(ZoneOffset.UTC))
        assertEquals(90L, cooldown.record429(date)); now += 90000; assertEquals(0L, cooldown.remainingSeconds())
        assertEquals(60L, cooldown.record429("invalid"))
    }
    @Test fun providerQuotaNeverPreventsLocalCommands() = runBlocking {
        val cooldown = ApiCooldown { 100000L }; cooldown.record429("3600")
        var local = 0; var provider = 0
        val boundary = LocalQueryBoundary(LocalCommandCoordinator(LocalActionExecutor { local++; LocalOutcome("Solicitud local") }))
        for (query in listOf("Abre WhatsApp", "Llama a Patrick", "Sube el volumen"))
            boundary.dispatch(query, {}, { provider++; error("Proveedor sin cuota") })
        assertEquals(3, local); assertEquals(0, provider); assertEquals(3600L, cooldown.remainingSeconds())
    }
    @Test fun differentHttpFailuresRemainDistinct() {
        assertNotEquals(OnlineQueryPolicy.httpError(401), OnlineQueryPolicy.httpError(429))
        assertNotEquals(OnlineQueryPolicy.httpError(403), OnlineQueryPolicy.httpError(503))
    }
}
