package com.mohamedzy37.entradasya.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.mohamedzy37.entradasya.Telemetria
import com.mohamedzy37.entradasya.data.ApiClient
import com.mohamedzy37.entradasya.data.ApiException
import com.mohamedzy37.entradasya.data.Formato
import com.mohamedzy37.entradasya.data.TicketLookup
import kotlinx.coroutines.launch

/**
 * Validacion de entradas en la puerta (roles MANAGER y ADMIN). La pestaña solo
 * aparece para esos roles, pero quien lo comprueba de verdad es el backend.
 */
@Composable
fun PantallaValidar(api: ApiClient, onSesionCaducada: () -> Unit) {
    var codigo by remember { mutableStateOf("") }
    var entrada by remember { mutableStateOf<TicketLookup?>(null) }
    var mensaje by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var trabajando by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun ejecutar(accion: suspend () -> TicketLookup, exito: String?) {
        scope.launch {
            trabajando = true
            error = null
            mensaje = null
            try {
                entrada = accion()
                mensaje = exito
                if (exito != null) Telemetria.validacion()
            } catch (e: ApiException) {
                if (e.status == 401) onSesionCaducada()
                error = e.message
            } finally {
                trabajando = false
            }
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding().padding(16.dp)) {
        Text("Introduce el código de la entrada (está debajo del QR).")
        OutlinedTextField(
            value = codigo,
            onValueChange = { codigo = it.uppercase().filter { c -> c.isLetterOrDigit() || c == '-' }.take(40) },
            label = { Text("Código de la entrada") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Characters,
                imeAction = ImeAction.Search,
            ),
            keyboardActions = KeyboardActions(onSearch = { ejecutar({ api.entrada(codigo) }, null) }),
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        )
        Button(
            enabled = codigo.isNotBlank() && !trabajando,
            onClick = { ejecutar({ api.entrada(codigo) }, null) },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Buscar entrada") }

        mensaje?.let {
            Text(it, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 12.dp))
        }
        MensajeError(error)

        entrada?.let { e ->
            Card(Modifier.fillMaxWidth().padding(top = 12.dp)) {
                Column(Modifier.padding(16.dp)) {
                    Text(e.event.title, style = MaterialTheme.typography.titleMedium)
                    Text(Formato.fecha(e.event.startAt))
                    Text("${e.event.venue.name} · ${e.ticketType.name}")
                    if (e.holderName != null) Text("Titular: ${e.holderName}")
                    Text("Pedido ${e.orderReference}", fontFamily = FontFamily.Monospace)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        Formato.estadoEntrada(e.status) + (e.usedAt?.let { " · ${Formato.fecha(it)}" } ?: ""),
                        style = MaterialTheme.typography.titleMedium,
                        color = if (e.status == "VALID") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                    )
                    if (e.status == "VALID") {
                        Button(
                            enabled = !trabajando,
                            onClick = { ejecutar({ api.validarEntrada(e.code) }, "Entrada validada: puede pasar.") },
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        ) { Text("Validar entrada") }
                    }
                }
            }
        }
    }
}
