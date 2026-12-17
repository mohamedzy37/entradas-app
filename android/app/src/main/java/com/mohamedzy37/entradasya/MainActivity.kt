package com.mohamedzy37.entradasya

import android.app.Application
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.mohamedzy37.entradasya.data.AlmacenCifrado
import com.mohamedzy37.entradasya.data.ApiClient
import com.mohamedzy37.entradasya.data.CookieRefresh
import com.mohamedzy37.entradasya.ui.App
import com.mohamedzy37.entradasya.ui.TemaEntradas

/** Crea un unico cliente de la API y prepara Firebase para toda la app. */
class EntradasApp : Application() {
    lateinit var api: ApiClient
        private set
    lateinit var preferencias: Preferencias
        private set

    override fun onCreate() {
        super.onCreate()
        preferencias = Preferencias(this)
        Notificaciones.crearCanal(this)
        Telemetria.iniciar(this, preferencias)
        api = ApiClient(
            BuildConfig.API_URL,
            CookieRefresh(AlmacenCifrado(this)),
            alErrorServidor = { Telemetria.error(it) },
        )
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as EntradasApp
        // Evento a abrir si se ha pulsado una notificacion de "nuevo evento".
        val slug = intent?.getStringExtra(EXTRA_SLUG)
        setContent {
            TemaEntradas { App(app.api, app.preferencias, slug) }
        }
    }

    companion object {
        const val EXTRA_SLUG = "slug"
    }
}
