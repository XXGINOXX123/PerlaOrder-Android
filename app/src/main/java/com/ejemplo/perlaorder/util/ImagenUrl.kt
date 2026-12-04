package com.ejemplo.perlaorder.util

import java.net.URI

/** URL de fotografía opcional. Se evita HTTP sin cifrar y URL de tamaño incompatible con SQLite. */
fun errorUrlImagen(url: String): String? {
    val valor = url.trim()
    if (valor.isEmpty()) return null  // Sin foto: se usará el ícono genérico.
    if (valor.length > 255) return "La URL de la imagen no puede superar 255 caracteres."
    val uri = runCatching { URI(valor) }.getOrNull()
    if (uri == null || !uri.scheme.equals("https", ignoreCase = true) ||
        uri.host.isNullOrBlank() || uri.userInfo != null
    ) return "Ingresa una URL HTTPS directa a una imagen (.jpg, .png o .webp)."
    return null
}
