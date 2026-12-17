package com.mohamedzy37.entradasya

import com.mohamedzy37.entradasya.data.AlmacenEnMemoria
import com.mohamedzy37.entradasya.data.ApiClient
import com.mohamedzy37.entradasya.data.ApiException
import com.mohamedzy37.entradasya.data.CookieRefresh
import com.mohamedzy37.entradasya.data.PayBody
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

/**
 * Pruebas del cliente contra un servidor simulado (MockWebServer): sesion
 * stateless con access en memoria y refresh en cookie, reintento tras 401,
 * errores de la API y pagos rechazados.
 */
class ApiClientTest {

    private lateinit var servidor: MockWebServer
    private lateinit var almacen: AlmacenEnMemoria
    private lateinit var api: ApiClient

    @Before
    fun preparar() {
        servidor = MockWebServer()
        servidor.start()
        almacen = AlmacenEnMemoria()
        api = ApiClient(servidor.url("/api/").toString(), CookieRefresh(almacen))
    }

    @After
    fun terminar() {
        servidor.shutdown()
    }

    private fun sesion(token: String) = """
        {"data":{"user":{"id":"u1","email":"ana@ejemplo.com","name":"Ana","role":"CLIENT","isActive":true},
         "accessToken":"$token","tokenType":"Bearer","expiresIn":900,"refreshExpiresIn":604800}}
    """.trimIndent()

    private fun conCookie(cuerpo: String, valor: String) = MockResponse()
        .setBody(cuerpo)
        .addHeader("Set-Cookie", "refresh_token=$valor; Path=/api/auth; HttpOnly; SameSite=Strict; Max-Age=604800")

    private val pedidosVacios = """{"data":[]}"""

    @Test
    fun loginGuardaElAccessEnMemoriaYElRefreshCifradoEnElAlmacen() = runBlocking {
        servidor.enqueue(conCookie(sesion("access-1"), "refresh-1"))

        val s = api.login("ana@ejemplo.com", "clave1234")

        assertEquals("Ana", s.user.name)
        assertEquals("access-1", api.accessToken)
        assertTrue(api.cookies.haySesionGuardada())
        assertTrue(almacen.leer()!!.contains("refresh-1"))
        val peticion = servidor.takeRequest()
        assertEquals("/api/auth/login", peticion.path)
        assertTrue(peticion.body.readUtf8().contains("\"email\":\"ana@ejemplo.com\""))
    }

    @Test
    fun laCookieDelRefreshSoloViajaAApiAuth() = runBlocking {
        servidor.enqueue(conCookie(sesion("access-1"), "refresh-1"))
        servidor.enqueue(MockResponse().setBody(pedidosVacios))

        api.login("ana@ejemplo.com", "clave1234")
        api.misPedidos()

        servidor.takeRequest() // login
        val pedidos = servidor.takeRequest()
        assertEquals("/api/orders", pedidos.path)
        assertEquals("Bearer access-1", pedidos.getHeader("Authorization"))
        assertNull("El refresh no debe enviarse fuera de /api/auth", pedidos.getHeader("Cookie"))
    }

    @Test
    fun si401RenuevaElAccessUnaVezYRepite() = runBlocking {
        servidor.enqueue(conCookie(sesion("access-1"), "refresh-1"))
        servidor.enqueue(MockResponse().setResponseCode(401).setBody("""{"error":{"code":"UNAUTHORIZED","message":"Token invalido"}}"""))
        servidor.enqueue(conCookie(sesion("access-2"), "refresh-2"))
        servidor.enqueue(MockResponse().setBody(pedidosVacios))

        api.login("ana@ejemplo.com", "clave1234")
        val pedidos = api.misPedidos()

        assertTrue(pedidos.isEmpty())
        assertEquals("access-2", api.accessToken)
        servidor.takeRequest() // login
        servidor.takeRequest() // pedidos con access-1 -> 401
        val refresh = servidor.takeRequest()
        assertEquals("/api/auth/refresh", refresh.path)
        assertEquals("refresh_token=refresh-1", refresh.getHeader("Cookie"))
        assertEquals("Bearer access-2", servidor.takeRequest().getHeader("Authorization"))
        assertTrue(almacen.leer()!!.contains("refresh-2")) // el refresh rota
    }

    @Test
    fun siElRefreshYaNoValeSeBorraLaSesion() = runBlocking {
        servidor.enqueue(conCookie(sesion("access-1"), "refresh-1"))
        servidor.enqueue(MockResponse().setResponseCode(401))
        servidor.enqueue(
            MockResponse().setResponseCode(401)
                .addHeader("Set-Cookie", "refresh_token=; Path=/api/auth; Max-Age=0")
                .setBody("""{"error":{"code":"UNAUTHORIZED","message":"Refresh token invalido"}}"""),
        )

        api.login("ana@ejemplo.com", "clave1234")
        try {
            api.misPedidos()
            fail("Deberia lanzar ApiException")
        } catch (e: ApiException) {
            assertEquals(401, e.status)
        }
        assertNull(api.accessToken)
        assertFalse(api.cookies.haySesionGuardada())
        assertNull(almacen.leer())
    }

    @Test
    fun laSesionGuardadaSeRecuperaAlAbrirLaApp() = runBlocking {
        servidor.enqueue(conCookie(sesion("access-1"), "refresh-1"))
        api.login("ana@ejemplo.com", "clave1234")

        // Nueva instancia (app cerrada y abierta): solo queda el refresh cifrado.
        val otra = ApiClient(servidor.url("/api/").toString(), CookieRefresh(almacen))
        assertNull(otra.accessToken)
        servidor.enqueue(conCookie(sesion("access-2"), "refresh-2"))

        val restaurada = otra.refrescar()

        assertNotNull(restaurada)
        assertEquals("access-2", otra.accessToken)
    }

    @Test
    fun losErroresDeLaApiLleganConSuCodigoYMensaje() = runBlocking {
        servidor.enqueue(
            MockResponse().setResponseCode(409)
                .setBody("""{"error":{"code":"CONFLICT","message":"No quedan entradas suficientes"}}"""),
        )
        try {
            api.login("ana@ejemplo.com", "mala")
            fail("Deberia lanzar ApiException")
        } catch (e: ApiException) {
            assertEquals(409, e.status)
            assertEquals("CONFLICT", e.code)
            assertEquals("No quedan entradas suficientes", e.message)
        }
    }

    @Test
    fun losErrores5xxSeNotificanParaCrashlytics() = runBlocking {
        val notificados = mutableListOf<ApiException>()
        val conAviso = ApiClient(servidor.url("/api/").toString(), CookieRefresh(AlmacenEnMemoria()), alErrorServidor = { notificados.add(it) })
        servidor.enqueue(MockResponse().setResponseCode(503).setBody("""{"error":{"code":"INTERNAL_ERROR","message":"Servicio no disponible"}}"""))
        servidor.enqueue(MockResponse().setResponseCode(404).setBody("""{"error":{"code":"NOT_FOUND","message":"Evento no encontrado"}}"""))

        runCatching { conAviso.eventos(1, null, null) }
        runCatching { conAviso.evento("no-existe") }

        assertEquals(1, notificados.size) // el 404 no es un fallo del servidor
        assertEquals(503, notificados.first().status)
    }

    @Test
    fun sinServidorDevuelveErrorDeRed() = runBlocking {
        val apagado = MockWebServer()
        apagado.start()
        val url = apagado.url("/api/").toString()
        apagado.shutdown()
        val sinRed = ApiClient(url, CookieRefresh(AlmacenEnMemoria()))
        try {
            sinRed.eventos(1, null, null)
            fail("Deberia lanzar ApiException")
        } catch (e: ApiException) {
            assertEquals(0, e.status)
            assertEquals("NETWORK_ERROR", e.code)
        }
    }

    @Test
    fun pagoRechazado402DevuelveApprovedFalse() = runBlocking {
        servidor.enqueue(conCookie(sesion("access-1"), "refresh-1"))
        servidor.enqueue(
            MockResponse().setResponseCode(402).setBody(
                """
                {"approved":false,"data":{
                  "order":{"id":"o1","reference":"ORD-1","status":"PENDING",
                           "buyer":{"name":"Ana","email":"ana@ejemplo.com"},"total":"60,00 €",
                           "createdAt":"2026-12-17T10:00:00.000Z"},
                  "payment":{"id":"p1","status":"REJECTED","amount":"60,00 €","failureReason":"Tarjeta denegada"}}}
                """.trimIndent(),
            ),
        )
        api.login("ana@ejemplo.com", "clave1234")

        val r = api.pagar("ORD-1", PayBody("4000000000000002", "Ana", 12, 2028, "123"))

        assertFalse(r.approved)
        assertEquals("REJECTED", r.data.payment.status)
        assertEquals("PENDING", r.data.order.status)
    }

    @Test
    fun losIdentificadoresNoPuedenSalirseDeSuRuta() {
        assertEquals("admin", ApiClient.segmento("../admin"))
        assertEquals("ORD-ABC_1", ApiClient.segmento(" ORD-ABC_1 "))
        assertEquals("abc1", ApiClient.segmento("a/b?c=1"))
    }

    @Test
    fun laCookieSeSerializaYRecuperaIgual() {
        val almacenPrueba = AlmacenEnMemoria()
        val jar = CookieRefresh(almacenPrueba)
        val url = servidor.url("/api/auth/login")
        val cookie = okhttp3.Cookie.parse(
            url,
            "refresh_token=abc; Path=/api/auth; HttpOnly; Max-Age=3600",
        )!!
        jar.saveFromResponse(url, listOf(cookie))

        val recuperada = CookieRefresh(almacenPrueba)
        assertTrue(recuperada.haySesionGuardada())
        assertEquals(1, recuperada.loadForRequest(servidor.url("/api/auth/refresh")).size)
        assertEquals(0, recuperada.loadForRequest(servidor.url("/api/orders")).size)
    }
}
