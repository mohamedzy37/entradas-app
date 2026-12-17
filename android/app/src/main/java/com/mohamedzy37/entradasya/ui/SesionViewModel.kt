package com.mohamedzy37.entradasya.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mohamedzy37.entradasya.Telemetria
import com.mohamedzy37.entradasya.data.ApiClient
import com.mohamedzy37.entradasya.data.ApiException
import com.mohamedzy37.entradasya.data.AuthSession
import com.mohamedzy37.entradasya.data.User
import kotlinx.coroutines.launch

/** Usuario con sesion iniciada, compartido por todas las pantallas. */
class SesionViewModel(private val api: ApiClient) : ViewModel() {

    var usuario by mutableStateOf<User?>(null)
        private set

    /** true mientras se intenta recuperar la sesion guardada al abrir la app. */
    var restaurando by mutableStateOf(api.cookies.haySesionGuardada())
        private set

    init {
        if (restaurando) {
            viewModelScope.launch {
                try {
                    usuario = api.refrescar()?.user
                    Telemetria.usuario(usuario?.id)
                } catch (e: ApiException) {
                    usuario = null // Sin conexion: se podra iniciar sesion mas tarde.
                } finally {
                    restaurando = false
                }
            }
        }
    }

    fun entrar(sesion: AuthSession) {
        usuario = sesion.user
        Telemetria.usuario(sesion.user.id)
    }

    /** La API ha dicho que la sesion ya no vale (401 tras intentar renovarla). */
    fun sesionCaducada() {
        api.cerrarSesionLocal()
        usuario = null
        Telemetria.usuario(null)
    }

    fun salir(enTodos: Boolean) {
        viewModelScope.launch {
            try {
                if (enTodos) api.cerrarSesionEnTodos() else api.cerrarSesion()
            } catch (e: ApiException) {
                api.cerrarSesionLocal()
            } finally {
                usuario = null
                Telemetria.usuario(null)
            }
        }
    }
}
