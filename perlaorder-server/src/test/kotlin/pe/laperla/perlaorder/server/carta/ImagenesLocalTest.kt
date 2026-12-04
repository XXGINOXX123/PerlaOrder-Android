package pe.laperla.perlaorder.server.carta

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import pe.laperla.perlaorder.server.comun.NoEncontradoException
import pe.laperla.perlaorder.server.comun.ValidacionException
import java.nio.file.Files

class ImagenesLocalTest {
    @Test
    fun `guarda jpg con ruta interna y no permite recorrer carpetas`() {
        val carpeta = Files.createTempDirectory("perla-test-fotos")
        try {
            val servicio = ImagenesLocal(carpeta)
            val bytes = byteArrayOf(0xff.toByte(), 0xd8.toByte(), 0xff.toByte(), 0xe0.toByte(), 0)
            val ruta = servicio.guardar(bytes)
            assertTrue(ruta.matches(Regex("/api/v1/imagenes/[0-9a-f]{32}\\.jpg")))
            assertEquals(bytes.toList(), Files.readAllBytes(servicio.buscar(ruta.substringAfterLast('/'))).toList())
            assertFailsWith<NoEncontradoException> { servicio.buscar("../config.properties") }
        } finally {
            Files.list(carpeta).use { files -> files.forEach { Files.deleteIfExists(it) } }
            Files.deleteIfExists(carpeta)
        }
    }

    @Test
    fun `rechaza archivos no imagen y archivos mayores a 5 MB`() {
        val carpeta = Files.createTempDirectory("perla-test-rechazos")
        try {
            val servicio = ImagenesLocal(carpeta)
            assertFailsWith<ValidacionException> { servicio.guardar("no soy imagen".toByteArray()) }
            assertFailsWith<ValidacionException> { servicio.guardar(ByteArray(ImagenesLocal.LIMITE_BYTES + 1)) }
        } finally {
            Files.deleteIfExists(carpeta)
        }
    }
}
