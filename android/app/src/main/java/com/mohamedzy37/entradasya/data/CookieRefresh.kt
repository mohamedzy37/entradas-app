package com.mohamedzy37.entradasya.data

import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl

/**
 * Gestor de cookies que solo conoce la cookie del refresh token.
 *
 * OkHttp respeta los atributos que pone el backend: `Path=/api/auth` (la cookie
 * solo viaja a las rutas de autenticacion) y `Secure` (solo por HTTPS). La
 * cookie se guarda cifrada en el [AlmacenSesion] para que la sesion sobreviva
 * al cerrar la app, como en el navegador. Cualquier otra cookie se ignora.
 */
class CookieRefresh(private val almacen: AlmacenSesion) : CookieJar {

    @Volatile
    private var cookie: Cookie? = null

    init {
        cookie = almacen.leer()?.let { desserializar(it) }
    }

    @Synchronized
    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        val nueva = cookies.lastOrNull { it.name == NOMBRE } ?: return
        if (nueva.value.isEmpty() || nueva.expiresAt <= System.currentTimeMillis()) {
            borrar() // El backend borra la cookie (logout o refresh invalido).
        } else {
            cookie = nueva
            almacen.guardar(serializar(nueva))
        }
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        val actual = cookie ?: return emptyList()
        if (actual.expiresAt <= System.currentTimeMillis()) {
            borrar()
            return emptyList()
        }
        return if (actual.matches(url)) listOf(actual) else emptyList()
    }

    fun haySesionGuardada(): Boolean = cookie?.let { it.expiresAt > System.currentTimeMillis() } == true

    @Synchronized
    fun borrar() {
        cookie = null
        almacen.guardar(null)
    }

    companion object {
        const val NOMBRE = "refresh_token"
        private const val SEP = "\t"

        fun serializar(c: Cookie): String = listOf(
            c.name, c.value, c.expiresAt.toString(), c.domain, c.path,
            c.secure.toString(), c.httpOnly.toString(), c.hostOnly.toString(),
        ).joinToString(SEP)

        fun desserializar(texto: String): Cookie? {
            val p = texto.split(SEP)
            if (p.size != 8) return null
            return try {
                Cookie.Builder()
                    .name(p[0])
                    .value(p[1])
                    .expiresAt(p[2].toLong())
                    .path(p[4])
                    .apply {
                        if (p[7].toBoolean()) hostOnlyDomain(p[3]) else domain(p[3])
                        if (p[5].toBoolean()) secure()
                        if (p[6].toBoolean()) httpOnly()
                    }
                    .build()
            } catch (ignorada: Exception) {
                null
            }
        }
    }
}
