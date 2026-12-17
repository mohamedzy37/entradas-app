package com.mohamedzy37.entradasya.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Cliente de la API de EntradasYa.
 *
 * Sesion igual que en la web, sin estado en el servidor:
 * - access token (JWT, 15 min): solo en memoria, en la cabecera Authorization;
 * - refresh token: cookie HttpOnly gestionada por [CookieRefresh], que solo se
 *   envia a /api/auth y se guarda cifrada con el Android Keystore.
 * Si una peticion devuelve 401, se renueva el access token una vez y se repite.
 */
class ApiClient(
    baseUrl: String,
    val cookies: CookieRefresh,
    cliente: OkHttpClient? = null,
    /** Se llama con los errores 5xx del servidor (se envian a Crashlytics). */
    private val alErrorServidor: (ApiException) -> Unit = {},
) {
    private val base: HttpUrl = (if (baseUrl.endsWith("/")) baseUrl else "$baseUrl/").toHttpUrl()

    private val http: OkHttpClient = (cliente?.newBuilder() ?: OkHttpClient.Builder())
        .cookieJar(cookies)
        // Render (plan gratuito) puede tardar en despertar el backend.
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .build()

    @Volatile
    var accessToken: String? = null
        private set

    private val mutexRefresh = Mutex()

    // --- Autenticacion -----------------------------------------------------------

    suspend fun login(email: String, password: String): AuthSession =
        sesion("auth/login", json.encodeToString(LoginBody.serializer(), LoginBody(email, password)))

    suspend fun registrar(body: RegisterBody): AuthSession =
        sesion("auth/register", json.encodeToString(RegisterBody.serializer(), body))

    /** Renueva el access token con la cookie del refresh (el refresh tambien rota). */
    suspend fun refrescar(): AuthSession? = mutexRefresh.withLock {
        if (!cookies.haySesionGuardada()) return@withLock null
        try {
            sesion("auth/refresh", "")
        } catch (e: ApiException) {
            if (e.status == 401 || e.status == 403) {
                cerrarSesionLocal()
                null
            } else {
                throw e
            }
        }
    }

    suspend fun yo(): User = peticion("auth/me", DataResponse.serializer(UserWrapper.serializer())).data.user

    /** Cierra la sesion en este dispositivo (el backend borra la cookie). */
    suspend fun cerrarSesion() {
        try {
            ejecutar(construir("auth/logout", "POST", vacio()), autenticada = false).close()
        } catch (ignorada: ApiException) {
            // Sin conexion: la sesion local se borra igualmente.
        } finally {
            cerrarSesionLocal()
        }
    }

    /** Invalida la sesion en todos los dispositivos (sube token_version). */
    suspend fun cerrarSesionEnTodos() {
        try {
            peticionSinCuerpo("auth/logout-all", "POST")
        } finally {
            cerrarSesionLocal()
        }
    }

    fun cerrarSesionLocal() {
        accessToken = null
        cookies.borrar()
    }

    // --- Catalogo -------------------------------------------------------------------

    suspend fun eventos(pagina: Int, tipo: String?, busqueda: String?): ListResponse<EventSummary> {
        val url = url("events").newBuilder()
            .addQueryParameter("page", pagina.toString())
            .addQueryParameter("limit", "20")
            .addQueryParameter("sort", "date_asc")
            .apply {
                if (!tipo.isNullOrBlank()) addQueryParameter("type", tipo)
                if (!busqueda.isNullOrBlank()) addQueryParameter("q", busqueda.trim())
            }
            .build()
        val request = Request.Builder().url(url).get().build()
        return leer(ejecutar(request, autenticada = false), ListResponse.serializer(EventSummary.serializer()))
    }

    suspend fun evento(slug: String): EventDetail =
        peticion("events/${segmento(slug)}", DataResponse.serializer(EventDetail.serializer()), autenticada = false).data

    // --- Pedidos --------------------------------------------------------------------

    suspend fun misPedidos(): List<Order> =
        peticion("orders", DataResponse.serializer(ListSerializer(Order.serializer()))).data

    suspend fun pedido(referencia: String): Order =
        peticion("orders/${segmento(referencia)}", DataResponse.serializer(Order.serializer())).data

    suspend fun crearPedido(body: CreateOrderBody): Order = peticion(
        "orders",
        DataResponse.serializer(Order.serializer()),
        metodo = "POST",
        cuerpo = json.encodeToString(CreateOrderBody.serializer(), body),
    ).data

    /** Paga un pedido. Si el banco rechaza la tarjeta (402) devuelve approved=false. */
    suspend fun pagar(referencia: String, body: PayBody): PayResponse {
        val request = construir(
            "orders/${segmento(referencia)}/pay",
            "POST",
            json.encodeToString(PayBody.serializer(), body).toRequestBody(JSON),
        )
        val response = ejecutarConReintento(request)
        if (response.code == 402) {
            return response.use { json.decodeFromString(PayResponse.serializer(), it.body?.string().orEmpty()) }
        }
        return leer(response, PayResponse.serializer())
    }

    suspend fun cancelarPedido(referencia: String): Order = peticion(
        "orders/${segmento(referencia)}/cancel",
        DataResponse.serializer(Order.serializer()),
        metodo = "POST",
        cuerpo = "",
    ).data

    // --- Entradas (validacion en la puerta, MANAGER y ADMIN) -------------------------

    suspend fun entrada(codigo: String): TicketLookup =
        peticion("tickets/${segmento(codigo)}", DataResponse.serializer(TicketLookup.serializer())).data

    suspend fun validarEntrada(codigo: String): TicketLookup = peticion(
        "tickets/${segmento(codigo)}/check-in",
        DataResponse.serializer(TicketLookup.serializer()),
        metodo = "POST",
        cuerpo = "",
    ).data

    // --- Infraestructura -----------------------------------------------------------

    private suspend fun sesion(ruta: String, cuerpo: String): AuthSession {
        val request = construir(ruta, "POST", cuerpo.toRequestBody(JSON))
        val sesion = leer(ejecutar(request, autenticada = false), DataResponse.serializer(AuthSession.serializer())).data
        accessToken = sesion.accessToken
        return sesion
    }

    private suspend fun <T> peticion(
        ruta: String,
        serializer: KSerializer<T>,
        metodo: String = "GET",
        cuerpo: String? = null,
        autenticada: Boolean = true,
    ): T {
        val request = construir(ruta, metodo, cuerpo?.toRequestBody(JSON))
        val response = if (autenticada) ejecutarConReintento(request) else ejecutar(request, autenticada = false)
        return leer(response, serializer)
    }

    private suspend fun peticionSinCuerpo(ruta: String, metodo: String) {
        val response = ejecutarConReintento(construir(ruta, metodo, vacio()))
        response.use {
            if (!it.isSuccessful) throw errorDe(it)
        }
    }

    /** Peticion con el access token; si responde 401 se refresca una vez y se repite. */
    private suspend fun ejecutarConReintento(request: Request): Response {
        if (accessToken == null) refrescar()
        val response = ejecutar(request, autenticada = true)
        if (response.code != 401) return response
        response.close()
        refrescar() ?: throw ApiException(401, "UNAUTHORIZED", "Tu sesion ha caducado. Vuelve a iniciar sesion.")
        return ejecutar(request, autenticada = true)
    }

    private suspend fun ejecutar(request: Request, autenticada: Boolean): Response = withContext(Dispatchers.IO) {
        val conToken = if (autenticada && accessToken != null) {
            request.newBuilder().header("Authorization", "Bearer $accessToken").build()
        } else {
            request
        }
        try {
            http.newCall(conToken).execute()
        } catch (ignorada: IOException) {
            throw ApiException(0, "NETWORK_ERROR", "No se pudo conectar con el servidor. Revisa tu conexion.")
        }
    }

    private fun <T> leer(response: Response, serializer: KSerializer<T>): T = response.use {
        if (!it.isSuccessful) {
            val error = errorDe(it)
            if (error.status >= 500) alErrorServidor(error)
            throw error
        }
        json.decodeFromString(serializer, it.body?.string().orEmpty())
    }

    private fun construir(ruta: String, metodo: String, cuerpo: RequestBody?): Request =
        Request.Builder().url(url(ruta)).method(metodo, if (metodo == "GET") null else cuerpo ?: vacio()).build()

    private fun url(ruta: String): HttpUrl = base.resolve(ruta) ?: throw IllegalArgumentException("Ruta invalida: $ruta")

    private fun vacio(): RequestBody = "".toRequestBody(JSON)

    companion object {
        private val JSON = "application/json; charset=utf-8".toMediaType()

        val json = Json {
            ignoreUnknownKeys = true
            coerceInputValues = true
            explicitNulls = false
        }

        /** Codifica un valor para usarlo como un unico segmento de la URL. */
        fun segmento(valor: String): String =
            valor.trim().filter { it.isLetterOrDigit() || it == '-' || it == '_' }

        fun errorDe(response: Response): ApiException {
            val texto = response.body?.string().orEmpty()
            val detalle = try {
                json.decodeFromString(ApiErrorBody.serializer(), texto).error
            } catch (ignorada: Exception) {
                null
            }
            return ApiException(
                response.code,
                detalle?.code ?: "HTTP_${response.code}",
                detalle?.message ?: "Error ${response.code} del servidor",
            )
        }
    }
}
