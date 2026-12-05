package com.ejemplo.perlaorder.viewmodel

import androidx.lifecycle.ViewModel
import android.net.Uri
import androidx.lifecycle.viewModelScope
import com.ejemplo.perlaorder.data.local.entity.*
import com.ejemplo.perlaorder.data.network.dto.PedidoDetalleDto
import com.ejemplo.perlaorder.repository.ErrorHttp
import com.ejemplo.perlaorder.repository.MenuRepository
import com.ejemplo.perlaorder.repository.SesionPersonal
import com.ejemplo.perlaorder.repository.SesionRequerida
import com.ejemplo.perlaorder.util.ValidadorPlato
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import com.ejemplo.perlaorder.model.*
import java.util.UUID

/**
 * SOLO PARA TOMAR LA CAPTURA DEL ESTADO DE CARGA (Actividad 09).
 * El servidor local responde en milisegundos y el indicador casi no se ve.
 * Para la captura: cambiar a 3000L, ejecutar, capturar y VOLVER A 0L antes del commit final.
 */
private const val RETARDO_CAPTURA_MS = 0L

/**
 * Estado de cualquier operación contra el servidor (alta, edición, baja, actualizar carta).
 *
 *   Inactivo -> Cargando -> Exito | Falla -> (la pantalla muestra el Snackbar) -> Inactivo
 */
sealed interface EstadoOperacion {
    /** No hay operación en curso ni mensaje pendiente de mostrar. */
    data object Inactivo : EstadoOperacion

    /** Hay una petición en vuelo: la pantalla muestra CircularProgressIndicator. */
    data class Cargando(val detalle: String) : EstadoOperacion

    /** El servidor confirmó: la pantalla muestra un Snackbar normal. */
    data class Exito(val mensaje: String) : EstadoOperacion

    /** Falla de conexión o respuesta de error: la pantalla muestra un Snackbar rojo. */
    data class Falla(val mensaje: String) : EstadoOperacion
}

data class MenuUiState(
    val categorias: List<Categoria> = emptyList(),
    val platos: List<Plato> = emptyList(),
    val categoriaSeleccionada: Int? = null,   // null = "Todas"
    val mensajeError: String? = null,         // error de validación del formulario (no de red)
    val operacion: EstadoOperacion = EstadoOperacion.Inactivo,
    val mostrarLogin: Boolean = false,        // true = se muestra el diálogo «Acceso del personal»
    val errorLogin: String? = null,
    val enviandoLogin: Boolean = false,       // true = el inicio de sesión está en curso
    val platosRegistrados: Int = 0,           // sube en 1 por cada alta exitosa; la UI limpia el formulario
    val revisionImagenes: Int = 0            // invalida el caché al refrescar la carta o guardar un plato
) {
    val cargando: Boolean get() = operacion is EstadoOperacion.Cargando
}

data class EstadoListadoPedidos(
    val pedidos: List<PedidoDetalleDto> = emptyList(),
    val cargando: Boolean = false,
    val error: String? = null,
    val cambiandoId: Long? = null
)

/** Estado del diálogo de acceso y del contador de altas. */
private data class EstadoGestion(
    val mostrarLogin: Boolean = false,
    val errorLogin: String? = null,
    val enviandoLogin: Boolean = false,
    val platosRegistrados: Int = 0
)

class MenuViewModel(private val repositorio: MenuRepository) : ViewModel() {

    private val categoriaSeleccionada = MutableStateFlow<Int?>(null)
    private val mensajeError = MutableStateFlow<String?>(null)
    private val operacion = MutableStateFlow<EstadoOperacion>(EstadoOperacion.Inactivo)
    private val gestion = MutableStateFlow(EstadoGestion())
    private val revisionImagenes = MutableStateFlow(0)

    val uiState: StateFlow<MenuUiState> = combine(
        repositorio.categorias, repositorio.platosActivos,
        categoriaSeleccionada, mensajeError, operacion
    ) { categorias, platos, seleccion, error, op ->
        MenuUiState(
            categorias = categorias,
            platos = if (seleccion == null) platos else platos.filter { it.categoriaId == seleccion },
            categoriaSeleccionada = seleccion,
            mensajeError = error,
            operacion = op
        )
    }.combine(gestion) { estado, g ->
        estado.copy(
            mostrarLogin = g.mostrarLogin,
            errorLogin = g.errorLogin,
            enviandoLogin = g.enviandoLogin,
            platosRegistrados = g.platosRegistrados
        )
    }.combine(revisionImagenes) { estado, revision ->
        estado.copy(revisionImagenes = revision)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MenuUiState())

    val pedido: StateFlow<ResumenPedido> = repositorio.lineasPedido
        .map { CalculadoraPedido.resumir(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ResumenPedido())
    private val _enviandoPedido = MutableStateFlow(false)
    val enviandoPedido: StateFlow<Boolean> = _enviandoPedido.asStateFlow()
    private val _mensajePedido = MutableStateFlow<String?>(null)
    val mensajePedido: StateFlow<String?> = _mensajePedido.asStateFlow()
    private var clavePedido: String? = null
    private val _pedidoAmpliar = MutableStateFlow<PedidoDetalleDto?>(null)
    val pedidoAmpliar: StateFlow<PedidoDetalleDto?> = _pedidoAmpliar.asStateFlow()

    private val _confirmacionesMesero = MutableStateFlow(0)
    val confirmacionesMesero: StateFlow<Int> = _confirmacionesMesero.asStateFlow()

    fun puedeAmpliarTicket(id: Long): Boolean = repositorio.haySesion

    fun iniciarPedidoMesero() {
        if (!repositorio.haySesion) { solicitarAccesoAdministrativo(); return }
        _pedidoAmpliar.value = null
        clavePedido = null
        viewModelScope.launch { repositorio.vaciarPedido() }
    }

    fun cancelarPedidoMesero() {
        _pedidoAmpliar.value = null
        clavePedido = null
        viewModelScope.launch { repositorio.vaciarPedido() }
    }

    fun elegirAmpliacion(ticket: PedidoDetalleDto) {
        if (ticket.estado != "PENDIENTE" && ticket.estado != "ENTREGADO") {
            _mensajePedido.value = "Solo se agregan productos a pedidos pendientes o servidos."
            return
        }
        if (!repositorio.haySesion) {
            _mensajePedido.value = "Inicia sesión como mesero antes de agregar productos."
            solicitarAccesoAdministrativo()
            return
        }
        _pedidoAmpliar.value = ticket
        clavePedido = null
        viewModelScope.launch { repositorio.vaciarPedido() }
    }
    fun cancelarAmpliacion() {
        _pedidoAmpliar.value = null
        clavePedido = null
        viewModelScope.launch { repositorio.vaciarPedido() }
    }

    private val _misPedidos = MutableStateFlow(repositorio.pedidosDelCliente())
    val misPedidos: StateFlow<List<PedidoDetalleDto>> = _misPedidos.asStateFlow()

    private val _listadoPedidos = MutableStateFlow(EstadoListadoPedidos())
    val listadoPedidos: StateFlow<EstadoListadoPedidos> = _listadoPedidos.asStateFlow()

    fun actualizarMisPedidos() {
        viewModelScope.launch {
            repositorio.actualizarEstadosCliente()
            _misPedidos.value = repositorio.pedidosDelCliente()
            _pedidoAmpliar.value?.let { ticket ->
                if (_misPedidos.value.none { it.id == ticket.id }) _pedidoAmpliar.value = null
            }
        }
    }

    /** Gestión desde Cliente -> Mi pedido; el servidor valida JWT y permisos. */
    fun cambiarEstadoPedido(id: Long, estadoActual: String) {
        if (_listadoPedidos.value.cambiandoId != null) return
        if (!repositorio.haySesion) {
            _mensajePedido.value = "Inicie sesión como personal para cambiar el estado del pedido."
            solicitarAccesoAdministrativo()
            return
        }
        val nuevo = when (estadoActual) {
            "PENDIENTE", "EN_PREPARACION", "LISTO" -> "ENTREGADO"
            "ENTREGADO" -> "PAGADO"
            else -> return
        }
        _listadoPedidos.value = _listadoPedidos.value.copy(cambiandoId = id, error = null)
        viewModelScope.launch {
            repositorio.cambiarEstadoPedido(id, nuevo)
                .onSuccess { actualizado ->
                    // Actualiza inmediatamente el pedido de esta tablet.
                    // PAGADO desaparece de «Mi pedido» pero sigue en Ktor y Administración.
                    val errorLocal = runCatching {
                        repositorio.actualizarEstadoLocal(id, actualizado.estado)
                    }.exceptionOrNull()
                    _misPedidos.value = repositorio.pedidosDelCliente()
                    _listadoPedidos.value = _listadoPedidos.value.copy(
                        pedidos = _listadoPedidos.value.pedidos.map {
                            if (it.id == id) actualizado else it
                        }, cambiandoId = null
                    )
                    if (errorLocal != null) {
                        _mensajePedido.value = "Ktor guardó el estado, pero no se actualizó la copia local. Reintente la sincronización."
                    }
                }
                .onFailure { e ->
                    if (e is SesionRequerida) solicitarAccesoAdministrativo()
                    val mensaje = "No se pudo actualizar el pedido #$id: ${e.message}"
                    _listadoPedidos.value = _listadoPedidos.value.copy(
                        cambiandoId = null,
                        error = mensaje
                    )
                    _mensajePedido.value = mensaje
                }
        }
    }

    fun actualizarListadoPedidos() {
        if (_listadoPedidos.value.cargando || _listadoPedidos.value.cambiandoId != null) return
        if (!repositorio.haySesion) {
            solicitarAccesoAdministrativo()
            return
        }
        _listadoPedidos.value = _listadoPedidos.value.copy(cargando = true, error = null)
        viewModelScope.launch {
            repositorio.listarPedidosAdministracion()
                .onSuccess { pedidos -> _listadoPedidos.value = EstadoListadoPedidos(pedidos = pedidos) }
                .onFailure { error ->
                    if (error is SesionRequerida) solicitarAccesoAdministrativo()
                    _listadoPedidos.value = _listadoPedidos.value.copy(
                        cargando = false,
                        error = when (error) {
                            is SesionRequerida -> "Su sesión venció. Vuelva a ingresar a Administración."
                            is ErrorHttp -> "No se pudieron consultar los pedidos (HTTP ${error.codigo})."
                            else -> "No se pudo conectar con Ktor. Revise el servidor y vuelva a intentar."
                        }
                    )
                }
        }
    }

    fun consumirMensajePedido() { _mensajePedido.value = null }
    fun agregarAlCarrito(plato: Plato) = viewModelScope.launch {
        if (!repositorio.haySesion) {
            _mensajePedido.value = "Solo el personal puede registrar pedidos."
            return@launch
        }
        runCatching { repositorio.agregarAlPedido(plato) }
            .onSuccess { clavePedido = null }
            .onFailure { _mensajePedido.value = it.message ?: "No se pudo agregar el plato." }
    }
    fun cambiarCantidad(itemId: Long, nuevaCantidad: Int) = viewModelScope.launch {
        repositorio.cambiarCantidad(itemId, nuevaCantidad)
        clavePedido = null
    }
    fun confirmarPedido(mesa: Int) {
        if (_enviandoPedido.value) return
        if (!repositorio.haySesion) {
            _mensajePedido.value = "Inicia sesión como mesero para confirmar una comanda."
            solicitarAccesoAdministrativo()
            return
        }
        val lineas = pedido.value.lineas
        if (lineas.isEmpty()) { _mensajePedido.value = "El carrito está vacío."; return }
        if (mesa !in 1..20) { _mensajePedido.value = "La mesa debe estar entre 1 y 20."; return }
        val ampliacion = _pedidoAmpliar.value
        if (ampliacion != null && ampliacion.mesa != mesa) {
            _mensajePedido.value = "La ampliación corresponde a la mesa ${ampliacion.mesa}."
            return
        }
        val clave = clavePedido ?: UUID.randomUUID().toString().also { clavePedido = it }
        _enviandoPedido.value = true
        viewModelScope.launch {
            val resultado = if (ampliacion == null) repositorio.confirmarPedido(mesa, lineas, clave)
                else repositorio.ampliarPedido(ampliacion.id, lineas, clave)
            resultado
                .onSuccess { id ->
                    clavePedido = null
                    _pedidoAmpliar.value = null
                    _misPedidos.value = repositorio.pedidosDelCliente()
                    _mensajePedido.value = if (ampliacion == null) "Pedido #$id confirmado correctamente."
                        else "Productos agregados al pedido #$id. Total actualizado."
                    _confirmacionesMesero.value += 1
                }
                .onFailure { e ->
                    _mensajePedido.value = "No se pudo confirmar el pedido: ${e.message}. Puede reintentar."
                }
            _enviandoPedido.value = false
        }
    }

    init { viewModelScope.launch { repositorio.prepararCarta() } }

    fun seleccionarCategoria(id: Int?) { categoriaSeleccionada.value = id }

    /** La pantalla ya mostró el Snackbar de Exito/Falla: vuelve a Inactivo. */
    fun operacionAtendida() {
        if (operacion.value is EstadoOperacion.Exito || operacion.value is EstadoOperacion.Falla) {
            operacion.value = EstadoOperacion.Inactivo
        }
    }

    /**
     * Único punto donde una operación de red pasa por los tres estados:
     * Cargando (mientras dura la petición) y luego Exito o Falla (lo que devuelva [bloque]).
     */
    private fun ejecutar(detalle: String, bloque: suspend () -> EstadoOperacion) {
        if (operacion.value is EstadoOperacion.Cargando) return   // evita doble toque
        operacion.value = EstadoOperacion.Cargando(detalle)
        viewModelScope.launch {
            delay(RETARDO_CAPTURA_MS)                              // 0 ms salvo para la captura
            operacion.value = bloque()
        }
    }

    /** Convierte la excepción del repositorio en un mensaje para el usuario. */
    private fun falla(error: Throwable, accion: String): EstadoOperacion.Falla {
        val mensaje = when {
            error is SesionRequerida -> {
                gestion.update { it.copy(mostrarLogin = true, errorLogin = null) }
                "La sesión venció. Inicie sesión nuevamente."
            }
            error is ErrorHttp && error.codigo == 403 -> "Su usuario no tiene permiso para $accion."
            error is ErrorHttp && error.codigo == 404 -> "El plato no existe en el servidor (HTTP 404). Pulse «Actualizar carta»."
            error is ErrorHttp && error.codigo == 422 && accion.contains("imagen") -> "Imagen rechazada: use JPG, PNG o WebP de menos de 5 MB."
            error is ErrorHttp && error.codigo == 422 -> "El servidor rechazó los datos del plato. Revise el nombre (máximo 80 caracteres) y el precio."
            error is IllegalArgumentException -> error.message ?: "Imagen no válida."
            error is ErrorHttp -> "El servidor respondió con error (HTTP ${error.codigo}). No se pudo $accion."
            else -> "Sin conexión con el servidor del restaurante. No se pudo $accion."
        }
        return EstadoOperacion.Falla(mensaje)
    }

    // ---- READ: GET /api/platos ----
    fun actualizarCarta() {
        ejecutar("Actualizando carta...") {
            repositorio.sincronizarCarta().fold(
                onSuccess = { cantidad ->
                    revisionImagenes.value += 1
                    EstadoOperacion.Exito("Carta actualizada desde el servidor: $cantidad platos recibidos.")
                },
                onFailure = { error ->
                    EstadoOperacion.Falla(
                        if (error is ErrorHttp)
                            "El servidor respondió con error (HTTP ${error.codigo}). Se muestra la última carta guardada."
                        else
                            "Sin conexión con el servidor del restaurante. Se muestra la última carta guardada en el dispositivo."
                    )
                }
            )
        }
    }

    // ---- Sesión del personal ----
    fun haySesionAdministrativa(): Boolean = repositorio.haySesion

    /** Sesión actual del personal (null = nadie ha iniciado sesión). */
    val sesion: StateFlow<SesionPersonal?> = repositorio.sesion

    /** Administración exige rol ADMIN; el mesero (COLABORADOR) solo entra a su vista. */
    fun esAdministrador(): Boolean = repositorio.sesion.value?.esAdministrador == true

    fun solicitarAccesoAdministrativo() {
        gestion.update { it.copy(mostrarLogin = true, errorLogin = null) }
    }

    /** El mesero intentó abrir Administración: se pide una cuenta de administrador. */
    fun solicitarAccesoAdministrador() {
        gestion.update {
            it.copy(mostrarLogin = true, errorLogin = "Administración requiere una cuenta de administrador.")
        }
    }

    /**
     * Cierra la sesión del mesero o del administrador: descarta el token, el pedido que el
     * mesero estaba armando y el listado de pedidos (datos del personal que no debe ver el cliente).
     */
    fun cerrarSesion() {
        repositorio.cerrarSesion()
        _pedidoAmpliar.value = null
        clavePedido = null
        _listadoPedidos.value = EstadoListadoPedidos()
        gestion.update { it.copy(mostrarLogin = false, errorLogin = null, enviandoLogin = false) }
        viewModelScope.launch { repositorio.vaciarPedido() }
        operacion.value = EstadoOperacion.Exito("Sesión cerrada.")
    }

    fun cerrarLogin() { gestion.update { it.copy(mostrarLogin = false, errorLogin = null) } }

    fun iniciarSesion(usuario: String, contrasena: String) {
        if (usuario.isBlank() || contrasena.isEmpty()) {
            gestion.update { it.copy(errorLogin = "Ingrese su usuario y su contraseña.") }
            return
        }
        gestion.update { it.copy(enviandoLogin = true, errorLogin = null) }
        viewModelScope.launch {
            repositorio.iniciarSesion(usuario.trim(), contrasena)
                .onSuccess {
                    gestion.update { it.copy(enviandoLogin = false, mostrarLogin = false, errorLogin = null) }
                    val sesion = repositorio.sesion.value
                    operacion.value = EstadoOperacion.Exito(
                        if (sesion != null && sesion.esAdministrador)
                            "Sesión iniciada como ${sesion.usuario}. Ya puede guardar, editar o dar de baja platos en el servidor."
                        else
                            "Sesión iniciada como ${sesion?.usuario ?: "mesero"}."
                    )
                }
                .onFailure { error ->
                    val mensaje = when {
                        error is ErrorHttp && error.codigo == 401 -> "Usuario o contraseña incorrectos."
                        error is ErrorHttp && error.codigo == 429 -> "Demasiados intentos fallidos. Espere unos minutos y vuelva a intentar."
                        error is ErrorHttp -> "El servidor respondió con error (HTTP ${error.codigo})."
                        else -> "Sin conexión con el servidor del restaurante."
                    }
                    gestion.update { it.copy(enviandoLogin = false, errorLogin = mensaje) }
                }
        }
    }

    // ---- CREATE: POST /api/v1/platos ----
    /**
     * Registra el plato en el servidor.
     * Retorna true si pasó las validaciones y la petición se envió.
     * El formulario se limpia cuando el servidor confirma el alta (platosRegistrados aumenta).
     */
    fun agregarPlato(nombre: String, descripcion: String, precioTexto: String, categoriaId: Int?, imagenSeleccionada: Uri?): Boolean {
        ValidadorPlato.errorNombre(nombre)?.let { mensajeError.value = it; return false }
        val precio = ValidadorPlato.precioACentimos(precioTexto)
        if (precio.isFailure) { mensajeError.value = precio.exceptionOrNull()?.message; return false }
        if (categoriaId == null) { mensajeError.value = "Seleccione una categoría."; return false }
        mensajeError.value = null

        // El servidor solo acepta altas de un administrador con sesión iniciada.
        if (!repositorio.haySesion) {
            gestion.update { it.copy(mostrarLogin = true, errorLogin = null) }
            return false
        }
        if (operacion.value is EstadoOperacion.Cargando) return false

        val plato = Plato(
            categoriaId = categoriaId,
            nombre = nombre.trim(),
            descripcion = descripcion.trim().ifBlank { "Sin descripción" },
            ingredientes = "Por definir",
            alergenos = "Por confirmar",
            porcion = "Personal",
            precioCentimos = precio.getOrThrow(),
            imagenUrl = null
        )
        ejecutar("Guardando plato...") {
            val rutaFoto = if (imagenSeleccionada != null) {
                repositorio.subirFoto(imagenSeleccionada)
                    .getOrElse { return@ejecutar falla(it, "subir la imagen") }
            } else null
            repositorio.registrarPlatoEnServidor(plato.copy(imagenUrl = rutaFoto)).fold(
                onSuccess = { creado ->
                    revisionImagenes.value += 1
                    gestion.update { it.copy(platosRegistrados = it.platosRegistrados + 1) }
                    EstadoOperacion.Exito("Plato «${creado.nombre}» registrado en el servidor.")
                },
                onFailure = { error -> falla(error, "registrar el plato") }
            )
        }
        return true
    }

    // ---- UPDATE: PUT /api/v1/platos/{id} ----
    /** Retorna el mensaje de error de validación, o null si la petición se envió. */
    fun editarPlato(plato: Plato, nombre: String, precioTexto: String, nuevaFoto: Uri?, quitarFoto: Boolean): String? {
        ValidadorPlato.errorNombre(nombre)?.let { return it }
        val precio = ValidadorPlato.precioACentimos(precioTexto)
        if (precio.isFailure) return precio.exceptionOrNull()?.message
        if (!repositorio.haySesion) {
            gestion.update { it.copy(mostrarLogin = true, errorLogin = null) }
            return "Inicie sesión como administrador para guardar los cambios."
        }
        if (operacion.value is EstadoOperacion.Cargando) return "Espere a que termine la operación en curso."

        val editado = plato.copy(
            nombre = nombre.trim(),
            precioCentimos = precio.getOrThrow(),
            imagenUrl = if (quitarFoto) null else plato.imagenUrl
        )
        ejecutar("Guardando cambios...") {
            val rutaFoto = if (nuevaFoto != null) {
                repositorio.subirFoto(nuevaFoto)
                    .getOrElse { return@ejecutar falla(it, "subir la imagen") }
            } else null
            val aGuardar = if (rutaFoto != null) editado.copy(imagenUrl = rutaFoto) else editado
            repositorio.actualizarPlatoEnServidor(aGuardar).fold(
                onSuccess = { actualizado ->
                    revisionImagenes.value += 1
                    EstadoOperacion.Exito("Plato «${actualizado.nombre}» actualizado en el servidor.")
                },
                onFailure = { error -> falla(error, "guardar los cambios") }
            )
        }
        return null
    }

    /** "Marcar agotado" sigue siendo local: el PATCH de disponibilidad no forma parte de la Actividad 09. */
    fun alternarDisponibilidad(plato: Plato) {
        viewModelScope.launch { repositorio.actualizarPlato(plato.copy(agotado = !plato.agotado)) }
    }

    // ---- DELETE: DELETE /api/v1/platos/{id} ----
    /** Se elimina el plato segun el id */
    fun darDeBaja(plato: Plato) {
        if (!repositorio.haySesion) {
            gestion.update { it.copy(mostrarLogin = true, errorLogin = null) }
            return
        }
        ejecutar("Dando de baja el plato...") {
            repositorio.darDeBajaEnServidor(plato.id).fold(
                onSuccess = { EstadoOperacion.Exito("Plato «${plato.nombre}» dado de baja en el servidor.") },
                onFailure = { error -> falla(error, "dar de baja el plato") }
            )
        }
    }
}