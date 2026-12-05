package com.ejemplo.perlaorder.data.network

import android.util.Log
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

object RetrofitClient {

    // 10.0.2.2 = el "localhost" de tu PC visto desde el EMULADOR.
    // En una tablet física se usa la IP de la PC en la Wi-Fi (ej. 192.168.1.50).
    private const val BASE_URL = "http://127.0.0.1:8080/"

    /** Convierte referencias internas de Ktor en URLs visibles desde esta tablet. */
    fun direccionImagen(valor: String?): String? {
        val ruta = valor?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return if (ruta.startsWith("/api/v1/imagenes/")) BASE_URL.trimEnd('/') + ruta else ruta
    }

    /** Etiqueta para filtrar en Logcat: tag:PerlaAPI */
    const val TAG_HTTP = "PerlaAPI"

    // Imprime en Logcat la petición y la respuesta completas (cabeceras + JSON).
    private val logging = HttpLoggingInterceptor { mensaje -> Log.d(TAG_HTTP, mensaje) }.apply {
        level = HttpLoggingInterceptor.Level.BODY
        redactHeader("Authorization")   // el token no se escribe en Logcat
    }

    private val okHttp = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)   // servidor apagado: falla rápido
        .readTimeout(10, TimeUnit.SECONDS)
        .addInterceptor(logging)
        .build()

    val api: PerlaApiService by lazy {
        Retrofit.Builder()
            .baseUrl(BASE_URL)
            .client(okHttp)
            .addConverterFactory(GsonConverterFactory.create())  // JSON <-> objetos Kotlin
            .build()
            .create(PerlaApiService::class.java)
    }
}