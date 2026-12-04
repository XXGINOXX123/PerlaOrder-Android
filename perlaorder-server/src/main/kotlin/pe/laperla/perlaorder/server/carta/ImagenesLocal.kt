package pe.laperla.perlaorder.server.carta

import pe.laperla.perlaorder.server.comun.NoEncontradoException
import pe.laperla.perlaorder.server.comun.ValidacionException
import java.nio.file.Files
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.UUID

/** Almacén local: los bytes se guardan en data/imagenes, jamás en SQLite ni en Git. */
class ImagenesLocal(private val directorio: Path) {
    companion object {
        const val LIMITE_BYTES = 5 * 1024 * 1024
        private val NOMBRE_SEGURO = Regex("[0-9a-f]{32}\\.(jpg|png|webp)")
    }

    fun guardar(bytes: ByteArray): String {
        if (bytes.isEmpty() || bytes.size > LIMITE_BYTES) {
            throw ValidacionException("imagen", "La imagen debe pesar entre 1 byte y 5 MB.")
        }
        val extension = extensionValidada(bytes)
        Files.createDirectories(directorio)
        val nombre = UUID.randomUUID().toString().replace("-", "") + "." + extension
        val temporal = Files.createTempFile(directorio, "subida-", ".tmp")
        try {
            Files.write(temporal, bytes)
            try {
                Files.move(temporal, directorio.resolve(nombre), StandardCopyOption.ATOMIC_MOVE)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(temporal, directorio.resolve(nombre))
            }
        } finally {
            Files.deleteIfExists(temporal)
        }
        return "/api/v1/imagenes/$nombre"
    }

    fun buscar(nombre: String): Path {
        if (!NOMBRE_SEGURO.matches(nombre)) throw NoEncontradoException("Imagen no encontrada.")
        val archivo = directorio.resolve(nombre)
        if (!Files.isRegularFile(archivo)) throw NoEncontradoException("Imagen no encontrada.")
        return archivo
    }

    private fun extensionValidada(datos: ByteArray): String {
        fun coincide(pos: Int, vararg valores: Int) =
            datos.size >= pos + valores.size && valores.indices.all { i ->
                (datos[pos + i].toInt() and 0xff) == valores[i]
            }
        return when {
            coincide(0, 0xff, 0xd8, 0xff) -> "jpg"
            coincide(0, 0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a) -> "png"
            coincide(0, 0x52, 0x49, 0x46, 0x46) && coincide(8, 0x57, 0x45, 0x42, 0x50) -> "webp"
            else -> throw ValidacionException("imagen", "Solo se admiten fotos JPG, PNG o WebP válidas.")
        }
    }
}
