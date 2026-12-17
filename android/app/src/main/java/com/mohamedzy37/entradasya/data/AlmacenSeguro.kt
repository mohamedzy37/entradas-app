package com.mohamedzy37.entradasya.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Donde se guarda el texto (cifrado) de la sesion. Interfaz para poder probarlo. */
interface AlmacenSesion {
    fun guardar(valor: String?)
    fun leer(): String?
}

/** Almacen en memoria: se usa en las pruebas unitarias. */
class AlmacenEnMemoria : AlmacenSesion {
    private var valor: String? = null
    override fun guardar(valor: String?) {
        this.valor = valor
    }
    override fun leer(): String? = valor
}

/**
 * Guarda la cookie del refresh token cifrada con AES-256-GCM.
 *
 * La clave se genera dentro del Android Keystore y no se puede exportar: aunque
 * alguien copie el fichero de preferencias (copia de seguridad, root...), sin
 * la clave del dispositivo no puede descifrar el token. El access token nunca
 * se guarda: vive solo en memoria, igual que en la web.
 */
class AlmacenCifrado(context: Context) : AlmacenSesion {

    private val prefs = context.getSharedPreferences("sesion", Context.MODE_PRIVATE)

    override fun guardar(valor: String?) {
        if (valor == null) {
            prefs.edit().remove(CLAVE).apply()
            return
        }
        val cipher = Cipher.getInstance(TRANSFORMACION)
        cipher.init(Cipher.ENCRYPT_MODE, clave())
        val cifrado = cipher.doFinal(valor.toByteArray(Charsets.UTF_8))
        val datos = cipher.iv + cifrado
        prefs.edit().putString(CLAVE, Base64.encodeToString(datos, Base64.NO_WRAP)).apply()
    }

    override fun leer(): String? {
        val texto = prefs.getString(CLAVE, null) ?: return null
        return try {
            val datos = Base64.decode(texto, Base64.NO_WRAP)
            val iv = datos.copyOfRange(0, IV_BYTES)
            val cifrado = datos.copyOfRange(IV_BYTES, datos.size)
            val cipher = Cipher.getInstance(TRANSFORMACION)
            cipher.init(Cipher.DECRYPT_MODE, clave(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(cifrado), Charsets.UTF_8)
        } catch (ignorada: Exception) {
            // Datos manipulados o clave perdida: se descarta la sesion.
            guardar(null)
            null
        }
    }

    private fun clave(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val generador = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generador.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return generador.generateKey()
    }

    private companion object {
        const val ALIAS = "entradasya-sesion"
        const val CLAVE = "refresh"
        const val TRANSFORMACION = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
    }
}
