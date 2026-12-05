package com.ejemplo.perlaorder.repository

import android.util.Log
import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import com.ejemplo.perlaorder.data.local.SemillaCarta
import com.ejemplo.perlaorder.data.local.HistorialPedidosLocal
import com.ejemplo.perlaorder.data.local.dao.*
import com.ejemplo.perlaorder.data.local.entity.*
import com.ejemplo.perlaorder.data.network.PerlaApiService
import com.ejemplo.perlaorder.data.network.dto.*
import com.ejemplo.perlaorder.model.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.withLock
import retrofit2.Response
import java.io.IOException

private const val TAG = "MenuRepository"

/** El servidor respondió, pero con un código de error (ej. 500). */
class ErrorHttp(val codigo: Int) : Exception("El servidor respondió HTTP $codigo")

/** No hay sesión del personal, o el servidor rechazó el token (HTTP 401). */
class SesionRequerida : Exception("Se requiere iniciar sesión")

/** Quién inició sesión. [rol] es el que devuelve Ktor: "ADMIN" o "COLABORADOR" (mesero). */
data class SesionPersonal(val usuario: String, val rol: String) {
    val esAdministrador: Boolean get() = rol == "ADMIN"
}

class MenuRepository(
    private val platoDao: PlatoDao,
    private val pedidoDao: PedidoDao,
    private val api: PerlaApiService,
    private val historialPedidosLocal: HistorialPedidosLocal,
    private val contexto: Context
) {
    private val cerrojoPedido = kotlinx.coroutines.sync.Mutex()

    suspend fun agregarAlPedido(plato: Plato) = cerrojoPedido.withLock {
        require(plato.activo && !plato.agotado) { "El plato no está disponible." }
        val anterior = pedidoDao.buscarPorPlato(plato.id)
        if (anterior == null) pedidoDao.insertar(PedidoItem(platoId = plato.id, cantidad = 1))
        else if (anterior.cantidad < 20) pedidoDao.actualizarCantidad(anterior.id, anterior.cantidad + 1)
    }

    suspend fun vaciarPedido() = cerrojoPedido.withLock { pedidoDao.vaciar() }

    suspend fun confirmarPedido(mesa: Int, lineas: List<LineaPedido>, clave: String): Result<Long> {
        return try {
            require(mesa in 1..20) { "Seleccione una mesa válida (1 a 20)." }
            require(lineas.isNotEmpty()) { "El carrito está vacío." }
            val solicitud = PedidoCrearDto(clave, mesa, lineas.map {
                PedidoLineaCrearDto(it.platoId, it.cantidad, it.indicaciones)
            })
            val respuesta = llamarConSesion("POST /api/v1/pedidos") { autorizacion ->
                api.registrarPedido(autorizacion, solicitud)
            }.getOrElse { return Result.failure(it) }
            if (!respuesta.isSuccessful || respuesta.body() == null)
                Result.failure(ErrorHttp(respuesta.code()))
            else {
                val confirmado = respuesta.body()!!
                // Conserva en este dispositivo solo los pedidos realmente confirmados por Ktor.
                historialPedidosLocal.guardar(confirmado, clave)
                // Limpia el pedido en curso únicamente tras recibir la confirmación.
                cerrojoPedido.withLock { pedidoDao.vaciar() }
                Result.success(confirmado.id)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun pedidoActivoDeEstaTablet(mesa: Int): PedidoDetalleDto? = historialPedidosLocal.activo(mesa)

    fun puedeAmpliarTicket(id: Long): Boolean = historialPedidosLocal.claveDe(id) != null

    /** Agrega nuevas líneas al mismo id, autenticado con la clave privada del ticket. */
    suspend fun ampliarPedido(id: Long, lineas: List<LineaPedido>, claveOperacion: String): Result<Long> {
        return try {
            require(lineas.isNotEmpty()) { "Selecciona productos para agregar." }
            val respuesta = llamarConSesion("POST /api/v1/pedidos/$id/ampliaciones") { autorizacion ->
                api.ampliarPedido(autorizacion, id, PedidoAmpliacionDto("", claveOperacion,
                    lineas.map { PedidoLineaCrearDto(it.platoId, it.cantidad, it.indicaciones) }))
            }.getOrElse { return Result.failure(it) }
            if (!respuesta.isSuccessful || respuesta.body() == null) {
                Result.failure(ErrorHttp(respuesta.code()))
            } else {
                val actualizado = respuesta.body()!!
                historialPedidosLocal.actualizarTicket(actualizado)
                cerrojoPedido.withLock { pedidoDao.vaciar() }
                Result.success(actualizado.id)
            }
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { Result.failure(e) }
    }

    // Los pagados desaparecen de «Mi pedido», pero conservamos el recibo local.
    fun pedidosDelCliente(): List<PedidoDetalleDto> = historialPedidosLocal.obtener()
        .filterNot { it.estado == "PAGADO" || it.estado == "CANCELADO" }

    /** Actualiza el comprobante de este dispositivo tras una respuesta confirmada por Ktor. */
    fun actualizarEstadoLocal(id: Long, estado: String) {
        historialPedidosLocal.actualizarEstado(id, estado)
    }

    suspend fun actualizarEstadosCliente() {
        // La clave solo existe para pedidos creados con esta versión; los anteriores
        // permanecen con su último estado local conocido.
        historialPedidosLocal.obtener().filterNot { it.estado == "PAGADO" }.forEach { pedido ->
            val clave = historialPedidosLocal.claveDe(pedido.id) ?: return@forEach
            try {
                val respuesta = api.consultarTicket(clave)
                if (respuesta.isSuccessful) {
                    respuesta.body()?.takeIf { it.id == pedido.id }?.let {
                        historialPedidosLocal.actualizarTicket(it)
                        if (it.estado == "PAGADO") cerrojoPedido.withLock { pedidoDao.vaciar() }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Sin Wi-Fi, se conserva el estado anterior y se reintenta después.
            }
        }
    }

    suspend fun cambiarEstadoPedido(id: Long, nuevoEstado: String): Result<PedidoDetalleDto> {
        val respuesta = llamarConSesion("PATCH /api/v1/pedidos/$id/estado") { autorizacion ->
            api.cambiarEstadoPedido(autorizacion, id, CambiarEstadoPedidoDto(nuevoEstado))
        }.getOrElse { return Result.failure(it) }
        return respuesta.body()?.let { Result.success(it) }
            ?: Result.failure(IllegalStateException("No se recibió el pedido actualizado."))
    }

    /** Listado global para Administración: Ktor exige el token del personal. */
    suspend fun listarPedidosAdministracion(): Result<List<PedidoDetalleDto>> {
        val respuesta = llamarConSesion("GET /api/v1/pedidos") { autorizacion ->
            api.listarPedidos(autorizacion)
        }.getOrElse { return Result.failure(it) }
        val pedidos = respuesta.body()
            ?: return Result.failure(IllegalStateException("No se recibieron datos de pedidos."))
        return Result.success(pedidos.sortedWith(compareBy<PedidoDetalleDto> { it.creadoEn }.thenBy { it.id }))
    }

    val categorias: Flow<List<Categoria>> = platoDao.observarCategorias()
    val platosActivos: Flow<List<Plato>> = platoDao.observarPlatosActivos()
    val lineasPedido: Flow<List<LineaPedido>> = pedidoDao.observarLineas()

    fun platosDe(categoriaId: Int): Flow<List<Plato>> = platoDao.observarPlatosPorCategoria(categoriaId)

    /**
     * Primer arranque: carga la carta semilla para que la app funcione sin red.
     * Luego intenta traer la carta del servidor; si falla, se queda con la local.
     */
    suspend fun prepararCarta() {
        if (platoDao.contarPlatos() == 0) {
            platoDao.guardarCategorias(SemillaCarta.categorias)
            platoDao.guardarPlatos(SemillaCarta.platos)
        }
        sincronizarCarta()
    }

    // ---- CRUD local de platos ----
    suspend fun agregarPlato(plato: Plato): Long = platoDao.insertar(plato)
    suspend fun actualizarPlato(plato: Plato) = platoDao.actualizar(plato)
    suspend fun darDeBaja(platoId: Int) = platoDao.darDeBaja(platoId)
    suspend fun eliminarDefinitivo(plato: Plato) = platoDao.eliminar(plato)

    // ---- Consumo de la API REST: GET /api/platos (Actividad 08) ----
    /** Devuelve la cantidad de platos recibidos, o el motivo del fallo. */
    suspend fun sincronizarCarta(): Result<Int> {
        return try {
            val respuesta = api.obtenerPlatos()                       // llamada suspendida
            if (respuesta.isSuccessful) {                             // HTTP 200
                val platos = respuesta.body().orEmpty().map { it.aEntidad() }
                platoDao.guardarPlatos(platos)                        // @Upsert: inserta o actualiza
                Log.i(TAG, "GET /api/platos -> HTTP ${respuesta.code()}: ${platos.size} platos guardados en Room")
                Result.success(platos.size)
            } else {                                                  // HTTP 500 u otro error
                Log.e(TAG, "GET /api/platos -> HTTP ${respuesta.code()} (error del servidor)")
                Result.failure(ErrorHttp(respuesta.code()))
            }
        } catch (e: IOException) {
            // Servidor apagado, IP o puerto incorrectos, Wi-Fi caída o tiempo agotado.
            Log.e(TAG, "GET /api/platos -> sin conexión: ${e.message}")
            Result.failure(e)
        } catch (e: CancellationException) {
            throw e   // nunca se "traga" la cancelación de una corrutina
        } catch (e: Exception) {
            // JSON con formato inesperado o error al guardar en Room.
            Log.e(TAG, "GET /api/platos -> error inesperado", e)
            Result.failure(e)
        }
    }

    // ---- Sesión del personal: POST /api/v1/auth/login ----
    /** El token vive solo en memoria: al cerrar la app hay que volver a iniciar sesión. */
    @Volatile
    private var tokenSesion: String? = null

    val haySesion: Boolean get() = tokenSesion != null

    private val _sesion = MutableStateFlow<SesionPersonal?>(null)
    /** Sesión observable por la UI (muestra «Cerrar sesión» y decide el acceso a Administración). */
    val sesion: StateFlow<SesionPersonal?> = _sesion.asStateFlow()

    /**
     * Cierre de sesión local. El JWT es sin estado (Ktor no guarda sesiones), así que basta
     * con olvidar el token: sin él la app ya no puede llamar a rutas protegidas.
     */
    fun cerrarSesion() {
        val usuario = _sesion.value?.usuario
        descartarSesion()
        Log.i(TAG, "Sesión cerrada por el usuario${usuario?.let { " ($it)" } ?: ""}")
    }

    private fun descartarSesion() {
        tokenSesion = null
        _sesion.value = null
    }

    suspend fun iniciarSesion(usuario: String, contrasena: String): Result<Unit> {
        return try {
            val respuesta = api.iniciarSesion(LoginRequest(usuario, contrasena))
            val sesion = respuesta.body()
            if (respuesta.isSuccessful && sesion != null) {           // HTTP 200
                tokenSesion = sesion.token
                _sesion.value = SesionPersonal(sesion.usuario, sesion.rol)
                // Nunca se escribe el token ni la contraseña en el log.
                Log.i(TAG, "POST /api/v1/auth/login -> HTTP ${respuesta.code()}: sesión iniciada como ${sesion.usuario} (${sesion.rol})")
                Result.success(Unit)
            } else {                                                  // 401 credenciales, 429 bloqueo
                Log.e(TAG, "POST /api/v1/auth/login -> HTTP ${respuesta.code()}")
                Result.failure(ErrorHttp(respuesta.code()))
            }
        } catch (e: IOException) {
            Log.e(TAG, "POST /api/v1/auth/login -> sin conexión: ${e.message}")
            Result.failure(e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "POST /api/v1/auth/login -> error inesperado", e)
            Result.failure(e)
        }
    }

    /** Selecciona un archivo de la galería y lo envía SOLO a nuestro servidor Ktor. */
    suspend fun subirFoto(uri: Uri): Result<String> {
        val bytes = try {
            withContext(Dispatchers.IO) {
                contexto.contentResolver.openInputStream(uri)?.use { flujo ->
                    val salida = java.io.ByteArrayOutputStream()
                    val buffer = ByteArray(8192)
                    while (true) {
                        val leidos = flujo.read(buffer)
                        if (leidos < 0) break
                        if (salida.size() + leidos > 5 * 1024 * 1024) {
                            throw IllegalArgumentException("La imagen supera 5 MB.")
                        }
                        salida.write(buffer, 0, leidos)
                    }
                    salida.toByteArray()
                } ?: throw IllegalArgumentException("No se pudo abrir la fotografía seleccionada.")
            }
        } catch (e: CancellationException) { throw e }
          catch (e: Exception) { return Result.failure(e) }
        if (bytes.isEmpty()) return Result.failure(IllegalArgumentException("La imagen está vacía."))

        // El servidor comprueba el formato real por cabecera, no confía en el nombre.
        val tipo = contexto.contentResolver.getType(uri).orEmpty().lowercase()
        val permitido = tipo in setOf("image/jpeg", "image/png", "image/webp", "image/jpg")
        if (!permitido) return Result.failure(IllegalArgumentException("Elige una imagen JPG, PNG o WebP."))
        val cuerpo = bytes.toRequestBody(tipo.toMediaType())
        val parte = MultipartBody.Part.createFormData("foto", "plato", cuerpo)
        val respuesta = llamarConSesion("POST /api/v1/imagenes") { autorizacion ->
            api.subirFoto(autorizacion, parte)
        }.getOrElse { return Result.failure(it) }
        return respuesta.body()?.ruta?.let { Result.success(it) }
            ?: Result.failure(IllegalStateException("El servidor no devolvió la ruta de la fotografía."))
    }

    // ---- Alta de platos en el servidor: POST /api/v1/platos ----
    /**
     * Envía el plato al servidor y guarda en Room la versión que el servidor devuelve,
     * con el id que él asignó. Así tablet y servidor nunca usan ids distintos.
     */
    suspend fun registrarPlatoEnServidor(plato: Plato): Result<Plato> {
        val token = tokenSesion ?: return Result.failure(SesionRequerida())
        val solicitud = PlatoCrearRequest(
            categoriaId = plato.categoriaId,
            nombre = plato.nombre,
            precioCentimos = plato.precioCentimos,
            descripcion = plato.descripcion,
            ingredientes = plato.ingredientes,
            alergenos = plato.alergenos,
            porcion = plato.porcion,
            imagenUrl = plato.imagenUrl
        )
        return try {
            val respuesta = api.crearPlato("Bearer $token", solicitud)
            val creado = respuesta.body()
            when {
                respuesta.isSuccessful && creado != null -> {         // HTTP 201
                    val entidad = creado.aEntidad()
                    platoDao.guardarPlatos(listOf(entidad))           // @Upsert con el id del servidor
                    Log.i(TAG, "POST /api/v1/platos -> HTTP ${respuesta.code()}: plato ${entidad.id} guardado en Room")
                    Result.success(entidad)
                }
                respuesta.code() == 401 -> {                          // token vencido o servidor reiniciado
                    descartarSesion()
                    Log.e(TAG, "POST /api/v1/platos -> HTTP 401 (sesión inválida o vencida)")
                    Result.failure(SesionRequerida())
                }
                else -> {                                             // 403 rol, 422 validación, 500...
                    Log.e(TAG, "POST /api/v1/platos -> HTTP ${respuesta.code()}")
                    Result.failure(ErrorHttp(respuesta.code()))
                }
            }
        } catch (e: IOException) {
            Log.e(TAG, "POST /api/v1/platos -> sin conexión: ${e.message}")
            Result.failure(e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "POST /api/v1/platos -> error inesperado", e)
            Result.failure(e)
        }
    }

    // ---- Actividad 09: edición y baja en el servidor (PUT / DELETE) ----

    /**
     * PUT /api/v1/platos/{id}. Room se actualiza SOLO si el servidor confirma (2xx).
     * Si el servidor no devuelve cuerpo (204), se guarda el plato enviado.
     */
    suspend fun actualizarPlatoEnServidor(plato: Plato): Result<Plato> {
        val respuesta = llamarConSesion("PUT /api/v1/platos/${plato.id}") { autorizacion ->
            api.actualizarPlato(autorizacion, plato.id, plato.aSolicitud())
        }.getOrElse { return Result.failure(it) }
        val entidad = respuesta.body()?.aEntidad() ?: plato
        platoDao.guardarPlatos(listOf(entidad))                       // @Upsert
        return Result.success(entidad)
    }

    /** DELETE /api/v1/platos/{id} (baja lógica). Room marca activo = 0 solo si el servidor confirma. */
    suspend fun darDeBajaEnServidor(platoId: Int): Result<Unit> {
        llamarConSesion("DELETE /api/v1/platos/$platoId") { autorizacion ->
            api.darDeBajaPlato(autorizacion, platoId)
        }.onFailure { return Result.failure(it) }
        platoDao.darDeBaja(platoId)
        return Result.success(Unit)
    }

    /**
     * Ejecuta una llamada autenticada y traduce el resultado:
     *  - 2xx            -> Result.success(respuesta)
     *  - 401            -> SesionRequerida (y se descarta el token)
     *  - otro código    -> ErrorHttp(código)
     *  - sin red / falla -> la excepción (IOException = servidor apagado, Wi-Fi caída, tiempo agotado)
     */
    private suspend fun <T> llamarConSesion(
        etiqueta: String,
        llamada: suspend (autorizacion: String) -> Response<T>
    ): Result<Response<T>> {
        val token = tokenSesion ?: return Result.failure(SesionRequerida())
        return try {
            val respuesta = llamada("Bearer $token")
            when {
                respuesta.isSuccessful -> {
                    Log.i(TAG, "$etiqueta -> HTTP ${respuesta.code()}")
                    Result.success(respuesta)
                }
                respuesta.code() == 401 -> {
                    descartarSesion()
                    Log.e(TAG, "$etiqueta -> HTTP 401 (sesión inválida o vencida)")
                    Result.failure(SesionRequerida())
                }
                else -> {
                    Log.e(TAG, "$etiqueta -> HTTP ${respuesta.code()}")
                    Result.failure(ErrorHttp(respuesta.code()))
                }
            }
        } catch (e: IOException) {
            Log.e(TAG, "$etiqueta -> sin conexión: ${e.message}")
            Result.failure(e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "$etiqueta -> error inesperado", e)
            Result.failure(e)
        }
    }

    private fun Plato.aSolicitud() = PlatoCrearRequest(
        categoriaId = categoriaId,
        nombre = nombre,
        precioCentimos = precioCentimos,
        descripcion = descripcion,
        ingredientes = ingredientes,
        alergenos = alergenos,
        porcion = porcion,
        // El servidor interpreta "" como quitar la foto; null significa conservar en PUT.
        imagenUrl = imagenUrl ?: ""
    )

    // ---- Pedido (se usará en sprints posteriores) ----
    suspend fun agregarAlPedido(plato: Plato, cantidad: Int, indicaciones: String) {
        require(!plato.agotado) { "Plato agotado" }
        pedidoDao.insertar(PedidoItem(platoId = plato.id, cantidad = cantidad, indicacionesEspeciales = indicaciones.trim()))
    }

    suspend fun cambiarCantidad(itemId: Long, nuevaCantidad: Int) {
        if (nuevaCantidad <= 0) pedidoDao.eliminar(itemId) else pedidoDao.actualizarCantidad(itemId, nuevaCantidad.coerceAtMost(20))
    }

    suspend fun enviarComanda(comandaId: String, mesa: Int, lineas: List<LineaPedido>): Result<Unit> {
        val request = ComandaRequest(
            comandaId, mesa,
            lineas.map { ComandaItemDto(it.platoId, it.nombre, it.cantidad, it.precioUnitarioCentimos, it.indicaciones) },
            CalculadoraPedido.total(lineas), System.currentTimeMillis()
        )
        return try {
            val res = api.enviarComanda(request)
            if (res.isSuccessful) { pedidoDao.vaciar(); Result.success(Unit) }
            else Result.failure(Exception("Error en servidor"))
        } catch (e: IOException) { Result.failure(e) }
    }
}