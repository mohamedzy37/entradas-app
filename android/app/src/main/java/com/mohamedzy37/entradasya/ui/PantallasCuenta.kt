package com.mohamedzy37.entradasya.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.mohamedzy37.entradasya.BuildConfig
import com.mohamedzy37.entradasya.Preferencias
import com.mohamedzy37.entradasya.Telemetria
import com.mohamedzy37.entradasya.data.ApiClient
import com.mohamedzy37.entradasya.data.ApiException
import com.mohamedzy37.entradasya.data.AuthSession
import com.mohamedzy37.entradasya.data.RegisterBody
import com.mohamedzy37.entradasya.data.User
import com.mohamedzy37.entradasya.data.Validacion
import kotlinx.coroutines.launch

@Composable
fun PantallaCuenta(
    api: ApiClient,
    usuario: User?,
    restaurando: Boolean,
    onSesion: (AuthSession) -> Unit,
    onSalir: (enTodos: Boolean) -> Unit,
    ajustes: @Composable () -> Unit = {},
) {
    when {
        restaurando -> Cargando("Recuperando tu sesión…")
        usuario == null -> PantallaAcceso(api, onSesion, ajustes)
        else -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp)) {
            Text(usuario.name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(usuario.email)
            Text(
                when (usuario.role) {
                    "ADMIN" -> "Administrador"
                    "MANAGER" -> "Gestor (puede validar entradas)"
                    else -> "Cliente"
                },
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.height(24.dp))
            Button(onClick = { onSalir(false) }, modifier = Modifier.fillMaxWidth()) {
                Text("Cerrar sesión")
            }
            OutlinedButton(onClick = { onSalir(true) }, modifier = Modifier.fillMaxWidth()) {
                Text("Cerrar sesión en todos los dispositivos")
            }
            Spacer(Modifier.height(24.dp))
            Text(
                "La sesión se guarda cifrada con el Android Keystore. " +
                    "Cerrar sesión en todos los dispositivos invalida también la web y otros móviles.",
                style = MaterialTheme.typography.bodySmall,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "Versión ${BuildConfig.VERSION_NAME} · API: ${BuildConfig.API_URL}",
                style = MaterialTheme.typography.bodySmall,
            )
            ajustes()
        }
    }
}

/** Consentimiento de Firebase (RGPD) y avisos push; se puede cambiar en cualquier momento. */
@Composable
fun AjustesPrivacidad(preferencias: Preferencias, onActivarAvisos: () -> Unit) {
    var estadisticas by remember { mutableStateOf(preferencias.consentimiento == true) }
    var avisos by remember { mutableStateOf(preferencias.avisos) }
    var token by remember { mutableStateOf<String?>(null) }
    val portapapeles = LocalClipboardManager.current

    HorizontalDivider(Modifier.padding(vertical = 16.dp))
    Text("Privacidad y avisos", style = MaterialTheme.typography.titleMedium)
    if (!Telemetria.activo) {
        Text("Firebase no está configurado en esta compilación.", style = MaterialTheme.typography.bodySmall)
        return
    }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text("Enviar estadísticas e informes de errores (Firebase)", modifier = Modifier.weight(1f))
        Switch(
            checked = estadisticas,
            onCheckedChange = {
                estadisticas = it
                preferencias.consentimiento = it
                Telemetria.aplicarConsentimiento(it)
            },
        )
    }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text("Avisos de nuevos eventos", modifier = Modifier.weight(1f))
        Switch(
            checked = avisos,
            onCheckedChange = {
                avisos = it
                preferencias.avisos = it
                Telemetria.aplicarAvisos(it)
                if (it) onActivarAvisos()
            },
        )
    }
    // Solo en la version de depuracion: token FCM para mandar una
    // notificacion de prueba a este movil desde la consola de Firebase.
    if (BuildConfig.DEBUG) {
        LaunchedEffect(Unit) { Telemetria.tokenPush { token = it } }
        token?.let { t ->
            Text("Token FCM (pruebas): ${t.take(20)}…", style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = { portapapeles.setText(AnnotatedString(t)) }) { Text("Copiar token FCM") }
        }
    }
}

/** Inicio de sesion y registro (con las mismas reglas de validacion que la API). */
@Composable
fun PantallaAcceso(api: ApiClient, onSesion: (AuthSession) -> Unit, ajustes: @Composable () -> Unit = {}) {
    var registro by rememberSaveable { mutableStateOf(false) }
    var nombre by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    // La contraseña no se guarda en el estado de la actividad.
    var password by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var enviando by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding().padding(24.dp),
    ) {
        Text(
            if (registro) "Crear cuenta" else "Iniciar sesión",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(16.dp))
        if (registro) {
            OutlinedTextField(
                value = nombre,
                onValueChange = { nombre = it.take(120) },
                label = { Text("Nombre") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        OutlinedTextField(
            value = email,
            onValueChange = { email = it.take(160) },
            label = { Text("Email") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = password,
            onValueChange = { password = it.take(100) },
            label = { Text("Contraseña") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            modifier = Modifier.fillMaxWidth(),
        )
        if (registro) {
            Text(
                "Mínimo 8 caracteres, con al menos una letra y un número.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
        MensajeError(error)
        Button(
            enabled = !enviando,
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            onClick = {
                error = Validacion.email(email)
                    ?: (if (registro) Validacion.nombre(nombre) else null)
                    ?: (if (registro) Validacion.password(password) else if (password.isEmpty()) "Introduce tu contraseña" else null)
                if (error == null) {
                    scope.launch {
                        enviando = true
                        try {
                            val sesion = if (registro) {
                                api.registrar(RegisterBody(nombre.trim(), email.trim().lowercase(), password))
                            } else {
                                api.login(email.trim().lowercase(), password)
                            }
                            password = ""
                            Telemetria.acceso(registro)
                            onSesion(sesion)
                        } catch (e: ApiException) {
                            error = e.message
                        } finally {
                            enviando = false
                        }
                    }
                }
            },
        ) { Text(if (enviando) "Conectando…" else if (registro) "Crear cuenta" else "Entrar") }
        TextButton(onClick = { registro = !registro; error = null }) {
            Text(if (registro) "¿Ya tienes cuenta? Inicia sesión" else "¿No tienes cuenta? Regístrate")
        }
        ajustes()
    }
}
