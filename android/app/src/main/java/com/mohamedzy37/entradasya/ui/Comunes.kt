package com.mohamedzy37.entradasya.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.mohamedzy37.entradasya.data.ApiException
import java.text.NumberFormat
import java.util.Currency
import java.util.Locale

val Azul = Color(0xFF1E3A8A)

private val Esquema = lightColorScheme(
    primary = Azul,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDBEAFE),
    onPrimaryContainer = Azul,
    secondary = Color(0xFFB45309),
    error = Color(0xFFB91C1C),
)

@Composable
fun TemaEntradas(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Esquema, content = content)
}

/** Mensaje legible de un error (los de la API ya vienen en español). */
fun mensajeDe(e: Throwable): String = (e as? ApiException)?.message ?: "Ha ocurrido un error inesperado"

fun euros(centimos: Int): String {
    val formato = NumberFormat.getCurrencyInstance(Locale.forLanguageTag("es-ES"))
    formato.currency = Currency.getInstance("EUR")
    return formato.format(centimos / 100.0)
}

@Composable
fun Cargando(texto: String = "Cargando…") {
    Column(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        CircularProgressIndicator()
        Spacer(Modifier.height(16.dp))
        Text(texto, textAlign = TextAlign.Center)
    }
}

@Composable
fun ErrorReintentar(mensaje: String, onReintentar: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(mensaje, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
        Spacer(Modifier.height(16.dp))
        Button(onClick = onReintentar) { Text("Reintentar") }
    }
}

@Composable
fun MensajeError(mensaje: String?) {
    if (mensaje != null) {
        Text(
            mensaje,
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(vertical = 8.dp),
        )
    }
}

/** Codigo QR de una entrada (lo lee el validador en la puerta). */
@Composable
fun CodigoQr(texto: String, modifier: Modifier = Modifier) {
    val imagen = remember(texto) { generarQr(texto, 480) }
    Image(bitmap = imagen, contentDescription = "Código QR de la entrada $texto", modifier = modifier)
}

fun generarQr(texto: String, tam: Int): ImageBitmap {
    val matriz = QRCodeWriter().encode(texto, BarcodeFormat.QR_CODE, tam, tam, mapOf(EncodeHintType.MARGIN to 1))
    val pixeles = IntArray(tam * tam) { i ->
        if (matriz.get(i % tam, i / tam)) android.graphics.Color.BLACK else android.graphics.Color.WHITE
    }
    return Bitmap.createBitmap(pixeles, tam, tam, Bitmap.Config.ARGB_8888).asImageBitmap()
}
