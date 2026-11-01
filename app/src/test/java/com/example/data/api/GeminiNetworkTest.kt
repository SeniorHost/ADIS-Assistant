package com.example.data.api

import android.app.Application
import com.example.data.model.ActionType
import com.example.data.model.IntentType
import kotlinx.coroutines.runBlocking
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28])
class GeminiNetworkTest {
    private fun manager(code: Int, body: String, connected: Boolean = true, inspect: (Request) -> Unit = {}): GeminiManager {
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            inspect(chain.request())
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(code).message("Test")
                .body(body.toResponseBody("application/json".toMediaType())).build()
        }.build()
        return GeminiManager({ "test-placeholder-not-a-credential" }, { connected }, client, "https://example.test/models", listOf("test-model"))
    }
    private fun answer(text: String) = JSONObject().put("candidates", org.json.JSONArray().put(JSONObject()
        .put("content", JSONObject().put("parts", org.json.JSONArray().put(JSONObject().put("text", text)))))).toString()

    @Test fun freshAnswerWithoutSourcesDoesNotExposeInventedResult() = runBlocking {
        var tools = false
        val result = manager(200, answer("El terremoto fue el 99 de enero de 2099"), inspect = { request ->
            val buffer = okio.Buffer(); request.body!!.writeTo(buffer)
            tools = JSONObject(buffer.readUtf8()).getJSONArray("tools").getJSONObject(0).has("google_search")
        }).processUserQuery("Cuál fue el último terremoto en Chile").getOrThrow()
        assertTrue(tools)
        assertTrue(result.respuesta.contains("No pude verificar"))
        assertFalse(result.respuesta.contains("2099"))
    }
    @Test fun groundedResponseIncludesOnlyProviderSupportedHttpsSources() = runBlocking {
        val json = JSONObject(answer("Consulta el registro oficial para el evento más reciente."))
        json.getJSONArray("candidates").getJSONObject(0).put("groundingMetadata", JSONObject()
            .put("groundingChunks", org.json.JSONArray().put(JSONObject().put("web", JSONObject().put("uri", "https://www.sismologia.cl/").put("title", "CSN"))))
            .put("groundingSupports", org.json.JSONArray().put(JSONObject().put("segment", JSONObject().put("text", "registro oficial")).put("groundingChunkIndices", org.json.JSONArray().put(0)))))
        val result = manager(200, json.toString()).processUserQuery("Último sismo en Chile").getOrThrow()
        assertTrue(result.respuesta.contains("Fuentes:"))
        assertTrue(result.respuesta.contains("https://www.sismologia.cl/"))
    }
    @Test fun rejectedKeyQuotaAndServerHaveDistinctSanitizedErrors() = runBlocking {
        for (code in listOf(401, 403, 429, 503)) {
            val result = manager(code, "sensitive-provider-body-with-secret").processUserQuery("Explica la gravedad")
            assertTrue(result.isFailure)
            val message = result.exceptionOrNull()!!.message!!
            assertTrue(message.contains("HTTP $code"))
            assertFalse(message.contains("secret"))
        }
    }
    @Test fun noValidatedNetworkDoesNotSendRequest() = runBlocking {
        var sent = false
        val result = manager(200, answer("Hola"), connected = false, inspect = { sent = true }).processUserQuery("Hola")
        assertTrue(result.isFailure); assertFalse(sent)
        assertTrue(result.exceptionOrNull()!!.message!!.contains("conexión"))
    }
    @Test fun providerCannotSelectPhoneActions() = runBlocking {
        val result = manager(200, answer("{\"tipo\":\"comando\",\"accion\":\"llamar\",\"contacto\":\"Patrick\"}"))
            .processUserQuery("Explica qué hace un asistente").getOrThrow()
        assertEquals(IntentType.PREGUNTA, result.tipo)
        assertEquals(ActionType.NINGUNA, result.accion)
    }
    @Test fun malformedAndEmptyResponsesAreExplicitFailures() = runBlocking {
        assertTrue(manager(200, "not-json").processUserQuery("Hola").isFailure)
        assertTrue(manager(200, answer("")).processUserQuery("Hola").isFailure)
    }
    @Test fun transportExceptionsNeverExposeRequestSecrets() = runBlocking {
        val client = OkHttpClient.Builder().addInterceptor { throw IOException("sensitive-secret") }.build()
        val result = GeminiManager({ "test-key" }, { true }, client, "https://example.test/models", listOf("test"))
            .processUserQuery("Hola")
        assertTrue(result.isFailure)
        assertFalse(result.exceptionOrNull()!!.message!!.contains("sensitive-secret"))
    }
    @Test fun freshnessIsRequiredForRecentEventsButNotTimelessQuestions() {
        assertTrue(OnlineQueryPolicy.needsFreshSources("¿Cuál fue el último terremoto en Chile?"))
        assertTrue(OnlineQueryPolicy.needsFreshSources("Precio del dólar hoy"))
        assertFalse(OnlineQueryPolicy.needsFreshSources("Explica la fotosíntesis"))
    }
    @Test fun currentQuestionsAndLocalMessageRequestsUseDifferentRoutes() {
        assertTrue(OnlineQueryPolicy.routeOnlineFirst("Qué dice el reporte del último terremoto en Chile"))
        assertFalse(OnlineQueryPolicy.routeOnlineFirst("Qué mensajes recibí hoy"))
        assertFalse(OnlineQueryPolicy.routeOnlineFirst("Manda a Patrick diciendo hoy hubo un terremoto"))
        assertFalse(OnlineQueryPolicy.routeOnlineFirst("Qué hora es"))
    }
    @Test fun speechLeavesClickableReferencesOnScreen() {
        val text = "Respuesta verificada.\n\nFuentes:\nCSN: https://www.sismologia.cl/"
        assertFalse(OnlineQueryPolicy.spokenAnswer(text).contains("https://"))
        assertTrue(OnlineQueryPolicy.spokenAnswer(text).contains("fuentes en pantalla"))
    }
    @Test fun timeoutsAreReportedWithoutLeakingRequestDetails() = runBlocking {
        val client = OkHttpClient.Builder().addInterceptor { throw java.net.SocketTimeoutException("secret") }.build()
        val result = GeminiManager({ "test-key" }, { true }, client, "https://example.test/models", listOf("test"))
            .processUserQuery("Hola")
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()!!.message!!.contains("tardó demasiado"))
        assertFalse(result.exceptionOrNull()!!.message!!.contains("secret"))
    }

    @Test fun localCommandHistoryNeverLeavesTheDeviceWithAnExternalQuestion() = runBlocking {
        var payload = ""
        val api = manager(200, answer("Respuesta"), inspect = { request ->
            val buffer = okio.Buffer(); request.body!!.writeTo(buffer); payload = buffer.readUtf8()
        })
        api.processUserQuery("Explica la gravedad", listOf(com.example.data.model.ChatMessage(sender = "user", text = "Llama a private-contact-local-only"))).getOrThrow()
        assertTrue(payload.contains("Explica la gravedad"))
        assertFalse(payload.contains("private-contact-local-only"))
    }

    @Test fun onlyExplicitExternalRequestsMayLeaveTheDevice() {
        for (text in listOf("Abre WhatsApp", "Haz llamada a Patrick", "Quiero mandar un SMS a Patrick", "Puedes llamar a Patrick", "Patrick Pérez", "Enciende la luz"))
            assertFalse(text, OnlineQueryPolicy.isExplicitExternalRequest(text))
        for (text in listOf("Cuándo fue el último terremoto en Chile", "Explica la gravedad", "Resume este texto", "Haz un resumen de la fotosíntesis"))
            assertTrue(text, OnlineQueryPolicy.isExplicitExternalRequest(text))
    }

}
