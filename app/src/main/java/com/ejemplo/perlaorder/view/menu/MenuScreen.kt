package com.ejemplo.perlaorder.view.menu

import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import kotlinx.coroutines.delay
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ejemplo.perlaorder.data.local.entity.Plato
import com.ejemplo.perlaorder.util.comoSoles
import com.ejemplo.perlaorder.view.theme.*
import com.ejemplo.perlaorder.viewmodel.EstadoOperacion
import com.ejemplo.perlaorder.viewmodel.MenuUiState
import com.ejemplo.perlaorder.viewmodel.MenuViewModel
import com.ejemplo.perlaorder.view.pedido.PedidoScreen
import com.ejemplo.perlaorder.view.pedido.PedidosAdministracionScreen
import com.ejemplo.perlaorder.view.pedido.PedidosMeseroScreen

/** Rojo del Snackbar de error de conexión (Actividad 09). */
private val RojoError = Color(0xFFB3261E)

/** Snackbar con un dato extra: si es de error se pinta de rojo y dura más para poder capturarlo. */
private class VisualesPerla(
    override val message: String,
    val esError: Boolean
) : SnackbarVisuals {
    override val actionLabel: String? = null
    override val withDismissAction: Boolean = esError
    override val duration: SnackbarDuration = if (esError) SnackbarDuration.Long else SnackbarDuration.Short
}

@Composable
fun MenuScreen(viewModel: MenuViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val pedido by viewModel.pedido.collectAsStateWithLifecycle()
    val enviandoPedido by viewModel.enviandoPedido.collectAsStateWithLifecycle()
    val mensajePedido by viewModel.mensajePedido.collectAsStateWithLifecycle()
    val misPedidos by viewModel.misPedidos.collectAsStateWithLifecycle()
    val pedidoAmpliar by viewModel.pedidoAmpliar.collectAsStateWithLifecycle()
    val listadoPedidos by viewModel.listadoPedidos.collectAsStateWithLifecycle()
    var mostrarListadoPedidos by remember { mutableStateOf(false) }
    var mostrarCarrito by remember { mutableStateOf(false) }
    var vistaPrincipal by rememberSaveable { mutableStateOf("CLIENTE") }
    var vistaPendiente by remember { mutableStateOf<String?>(null) }

    // Con una comanda activa, Cliente queda bloqueado en el ticket. Las opciones
    // de carta/carrito se habilitan SOLO al iniciar una ampliación desde ese ticket.
    val ticketSoloLectura = vistaPrincipal == "CLIENTE" &&
        misPedidos.isNotEmpty() && pedidoAmpliar == null

    // La sincronización de pago también puede dejar una mesa libre en caliente.
    // Evita que el carrito antiguo reaparezca si el último pedido pasa a PAGADO.
    LaunchedEffect(ticketSoloLectura) {
        if (ticketSoloLectura) mostrarCarrito = false
    }

    fun abrirVista(destino: String) {
        if (destino == "CLIENTE" || viewModel.haySesionAdministrativa()) {
            vistaPrincipal = destino
            mostrarCarrito = false
            mostrarListadoPedidos = false
            if (destino == "MESERO") viewModel.actualizarListadoPedidos()
        } else {
            // La tablet del cliente no debe permitir acceder a las comandas de otras mesas.
            vistaPendiente = destino
            viewModel.solicitarAccesoAdministrativo()
        }
    }

    // Tras un login válido, abre la sección de personal solicitada; al cancelar no cambia de vista.
    LaunchedEffect(state.mostrarLogin, state.enviandoLogin) {
        if (!state.mostrarLogin && !state.enviandoLogin && viewModel.haySesionAdministrativa()) {
            vistaPendiente?.let { pendiente ->
                vistaPendiente = null
                abrirVista(pendiente)
            }
        }
    }

    LaunchedEffect(vistaPrincipal, misPedidos.isNotEmpty(), pedidoAmpliar?.id) {
        // Mientras exista una comanda, se actualiza el estado también desde la
        // carta de adicionales, sin obligar al cliente a abrir «Mi pedido».
        if (vistaPrincipal == "CLIENTE" && (misPedidos.isNotEmpty() || pedidoAmpliar != null)) {
            while (true) {
                viewModel.actualizarMisPedidos()
                delay(10_000L)
            }
        }
    }
    val snackbarHostState = remember { SnackbarHostState() }
    var platoEnEdicion by remember { mutableStateOf<Plato?>(null) }
    LaunchedEffect(mensajePedido) {
        mensajePedido?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.consumirMensajePedido()
        }
    }

    // Estados Exito / Falla -> Snackbar (normal o rojo) y luego se vuelve a Inactivo.
    LaunchedEffect(state.operacion) {
        when (val op = state.operacion) {
            is EstadoOperacion.Exito -> snackbarHostState.showSnackbar(VisualesPerla(op.mensaje, esError = false))
            is EstadoOperacion.Falla -> snackbarHostState.showSnackbar(VisualesPerla(op.mensaje, esError = true))
            else -> return@LaunchedEffect
        }
        viewModel.operacionAtendida()
    }

    Scaffold(
        snackbarHost = {
            SnackbarHost(snackbarHostState) { datos ->
                val esError = (datos.visuals as? VisualesPerla)?.esError == true
                val contenedor = if (esError) RojoError else SnackbarDefaults.color
                val contenido = if (esError) Color.White else SnackbarDefaults.contentColor
                Snackbar(
                    snackbarData = datos,
                    containerColor = contenedor,
                    contentColor = contenido,
                    dismissActionContentColor = contenido
                )
            }
        },
        topBar = { Encabezado(
            onActualizar = viewModel::actualizarCarta,
            onActualizarPedidos = viewModel::actualizarListadoPedidos,
            onPedido = {
                if (!ticketSoloLectura) {
                    mostrarCarrito = true
                    mostrarListadoPedidos = false
                }
            },
            onPedidosAdministracion = {
                if (viewModel.haySesionAdministrativa()) {
                    mostrarCarrito = false
                    mostrarListadoPedidos = true
                    viewModel.actualizarListadoPedidos()
                } else viewModel.solicitarAccesoAdministrativo()
            },
            cantidad = pedido.cantidadProductos,
            vistaPrincipal = vistaPrincipal,
            ticketSoloLectura = ticketSoloLectura,
            ampliandoId = pedidoAmpliar?.id,
            onCancelarExtra = viewModel::cancelarAmpliacion,
            onCambiarVista = ::abrirVista
        ) }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            if (vistaPrincipal == "CLIENTE" && (ticketSoloLectura || mostrarCarrito)) {
                PedidoScreen(
                    pedido = pedido,
                    enviando = enviandoPedido,
                    confirmados = misPedidos,
                    ampliando = pedidoAmpliar,
                    soloTicket = ticketSoloLectura,
                    puedeAmpliarTicket = viewModel::puedeAmpliarTicket,
                    onAgregarMas = { ticket ->
                        viewModel.elegirAmpliacion(ticket)
                        mostrarCarrito = false
                    },
                    onCancelarAmpliacion = viewModel::cancelarAmpliacion,
                    onVolver = { mostrarCarrito = false },
                    onCantidad = viewModel::cambiarCantidad,
                    onConfirmar = viewModel::confirmarPedido
                )
            } else if (vistaPrincipal == "CLIENTE") {
                CartaPlatos(
                    state, viewModel::seleccionarCategoria, viewModel::alternarDisponibilidad,
                    { platoEnEdicion = it }, viewModel::darDeBaja, viewModel::agregarAlCarrito,
                    Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 14.dp),
                    vistaCliente = true
                )
            } else if (vistaPrincipal == "MESERO") {
                PedidosMeseroScreen(
                    estado = listadoPedidos,
                    onActualizar = viewModel::actualizarListadoPedidos,
                    onCambiarEstado = viewModel::cambiarEstadoPedido
                )
            } else if (mostrarListadoPedidos) {
                // Administración conserva la misma pantalla de lectura y filtros.
                PedidosAdministracionScreen(listadoPedidos,
                    onVolver = { mostrarListadoPedidos = false },
                    onActualizar = viewModel::actualizarListadoPedidos)
            } else Row(
                Modifier.fillMaxSize().padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                FormularioPlato(state, viewModel::agregarPlato, Modifier.weight(0.35f))
                CartaPlatos(
                    state, viewModel::seleccionarCategoria, viewModel::alternarDisponibilidad,
                    { platoEnEdicion = it }, viewModel::darDeBaja, viewModel::agregarAlCarrito,
                    Modifier.weight(0.65f).fillMaxHeight(),
                    vistaCliente = false
                )
            }
            // Estado Cargando -> indicador de progreso sobre toda la pantalla.
            val operacion = state.operacion
            if (operacion is EstadoOperacion.Cargando) IndicadorCarga(operacion.detalle)
        }
    }

    platoEnEdicion?.let { plato ->
        DialogoEdicion(
            plato = plato,
            onCerrar = { platoEnEdicion = null },
            onGuardar = { nombre, precio -> viewModel.editarPlato(plato, nombre, precio) }
        )
    }

    // Diálogo de acceso: aparece cuando se intenta guardar un plato sin sesión iniciada.
    if (state.mostrarLogin) {
        DialogoLogin(
            error = state.errorLogin,
            enviando = state.enviandoLogin,
            onCerrar = {
                vistaPendiente = null
                viewModel.cerrarLogin()
            },
            onIngresar = viewModel::iniciarSesion
        )
    }
}

@Composable
private fun Encabezado(
    onActualizar: () -> Unit,
    onActualizarPedidos: () -> Unit,
    onPedido: () -> Unit,
    onPedidosAdministracion: () -> Unit,
    cantidad: Int,
    vistaPrincipal: String,
    ticketSoloLectura: Boolean,
    ampliandoId: Long?,
    onCancelarExtra: () -> Unit,
    onCambiarVista: (String) -> Unit
) {
    Column {
        Surface(color = MaterialTheme.colorScheme.primary, contentColor = Color.White) {
            Column(
                Modifier.fillMaxWidth().statusBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                // Tres vistas principales con igual jerarquía visual.
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("La Perla del Sabor", style = MaterialTheme.typography.headlineSmall)
                        Text(
                            when (vistaPrincipal) {
                                "CLIENTE" -> when {
                                    ticketSoloLectura -> "Ticket activo · Consulta el estado de tu pedido"
                                    ampliandoId != null -> "Añadiendo productos al pedido #$ampliandoId"
                                    else -> "Carta digital · Haz tu pedido"
                                }
                                "MESERO" -> "Mesero · Seguimiento de comandas"
                                else -> "Administración · Gestión de carta"
                            },
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    listOf(
                        "CLIENTE" to "Cliente",
                        "MESERO" to "Mesero",
                        "ADMIN" to "Administración"
                    ).forEach { (clave, etiqueta) ->
                        if (vistaPrincipal == clave) {
                            Button(
                                onClick = { onCambiarVista(clave) },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = AmarilloMadera, contentColor = MarronMadera
                                )
                            ) { Text(etiqueta) }
                        } else {
                            OutlinedButton(
                                onClick = { onCambiarVista(clave) },
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
                            ) { Text(etiqueta) }
                        }
                    }
                }
                // Acciones secundarias según la vista. Administración no cambia su funcionamiento.
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    when {
                        vistaPrincipal == "MESERO" -> {
                            TextButton(onClick = onActualizarPedidos,
                                colors = ButtonDefaults.textButtonColors(contentColor = Color.White)) {
                                Text("↻ Actualizar pedidos")
                            }
                        }
                        vistaPrincipal == "CLIENTE" && ticketSoloLectura -> {
                            // Ticket como pantalla final: aquí no hay accesos para
                            // generar otra comanda ni para abrir un carrito nuevo.
                        }
                        else -> {
                            TextButton(onClick = onActualizar,
                                colors = ButtonDefaults.textButtonColors(contentColor = Color.White)) {
                                Text("↻ Actualizar carta")
                            }
                            Spacer(Modifier.width(8.dp))
                            TextButton(onClick = if (vistaPrincipal == "CLIENTE") onPedido else onPedidosAdministracion,
                                colors = ButtonDefaults.textButtonColors(contentColor = Color.White)) {
                                Text(if (vistaPrincipal == "CLIENTE") "Mi pedido ($cantidad)" else "Pedidos")
                            }
                            if (vistaPrincipal == "CLIENTE" && ampliandoId != null) {
                                Spacer(Modifier.width(8.dp))
                                TextButton(onClick = onCancelarExtra,
                                    colors = ButtonDefaults.textButtonColors(contentColor = Color.White)) {
                                    Text("Cancelar extra")
                                }
                            }
                        }
                    }
                }
            }
        }
        BandaAguayo()
    }
}

/** Capa semitransparente con CircularProgressIndicator mientras hay una petición al servidor. */
@Composable
private fun IndicadorCarga(detalle: String) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.35f))
            // Consume los toques para que no se pueda pulsar nada mientras se envía.
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {}
            ),
        contentAlignment = Alignment.Center
    ) {
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 6.dp)
        ) {
            Row(
                Modifier.padding(horizontal = 28.dp, vertical = 24.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                CircularProgressIndicator()
                Text(detalle, style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

/** Franja decorativa inspirada en los manteles de aguayo del local. */
@Composable
private fun BandaAguayo() {
    val colores = listOf(MoradoAguayo, MagentaAguayo, NaranjaAguayo, AmarilloMadera, TurquesaAguayo, VerdeLetrero)
    Row(Modifier.fillMaxWidth().height(8.dp).clearAndSetSemantics { }) {
        repeat(30) { i -> Box(Modifier.weight(1f).fillMaxHeight().background(colores[i % colores.size])) }
    }
}

@Composable
private fun ChipPerla(seleccionado: Boolean, onClick: () -> Unit, texto: String) {
    FilterChip(
        selected = seleccionado, onClick = onClick, label = { Text(texto) },
        modifier = Modifier.heightIn(min = 48.dp),
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.primary,
            selectedLabelColor = Color.White
        )
    )
}

@Composable
private fun FormularioPlato(
    state: MenuUiState,
    onGuardar: (String, String, String, Int?) -> Boolean,
    modifier: Modifier
) {
    var nombre by remember { mutableStateOf("") }
    var descripcion by remember { mutableStateOf("") }
    var precio by remember { mutableStateOf("") }
    var categoriaElegida by remember { mutableStateOf<Int?>(null) }
    val categoriaId = categoriaElegida ?: state.categorias.firstOrNull()?.id

    // El formulario se limpia solo cuando el servidor confirma que registró el plato.
    LaunchedEffect(state.platosRegistrados) {
        if (state.platosRegistrados > 0) { nombre = ""; descripcion = ""; precio = "" }
    }

    Card(
        modifier,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(
            Modifier.padding(16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Nuevo plato", style = MaterialTheme.typography.headlineSmall)
            OutlinedTextField(nombre, { nombre = it }, label = { Text("Nombre") },
                singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(descripcion, { descripcion = it }, label = { Text("Descripción") },
                modifier = Modifier.fillMaxWidth())
            OutlinedTextField(precio, { precio = it }, label = { Text("Precio (S/)") },
                singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth())
            Text("Categoría")
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                state.categorias.forEach { c ->
                    ChipPerla(categoriaId == c.id, { categoriaElegida = c.id }, c.nombre)
                }
            }
            Button(
                onClick = { onGuardar(nombre, descripcion, precio, categoriaId) },
                enabled = !state.cargando,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            ) {
                if (state.cargando) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = LocalContentColor.current
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Text(if (state.cargando) "Enviando..." else "Guardar plato")
            }
            state.mensajeError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    }
}

@Composable
private fun CartaPlatos(
    state: MenuUiState,
    onCategoria: (Int?) -> Unit,
    onAlternar: (Plato) -> Unit,
    onEditar: (Plato) -> Unit,
    onBaja: (Plato) -> Unit,
    onAgregar: (Plato) -> Unit,
    modifier: Modifier,
    vistaCliente: Boolean
) {
    Column(modifier) {
        Text(if (vistaCliente) "Nuestra carta" else "Carta", style = MaterialTheme.typography.headlineSmall)
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ChipPerla(state.categoriaSeleccionada == null, { onCategoria(null) }, "Todas")
            state.categorias.forEach { c ->
                ChipPerla(state.categoriaSeleccionada == c.id, { onCategoria(c.id) }, c.nombre)
            }
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(state.platos, key = { it.id }) { plato ->
                TarjetaPlato(plato, onAlternar, onEditar, onBaja, onAgregar, vistaCliente)
            }
        }
    }
}

@Composable
private fun TarjetaPlato(
    plato: Plato,
    onAlternar: (Plato) -> Unit,
    onEditar: (Plato) -> Unit,
    onBaja: (Plato) -> Unit,
    onAgregar: (Plato) -> Unit,
    vistaCliente: Boolean
) {
    Card(
        Modifier.fillMaxWidth().alpha(if (plato.agotado) 0.7f else 1f),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(plato.nombre, style = MaterialTheme.typography.titleMedium)
            if (plato.descripcion.isNotBlank()) Text(plato.descripcion, style = MaterialTheme.typography.bodyMedium)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.primaryContainer) {
                    Text(plato.precioCentimos.comoSoles(), Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
                }
                if (plato.agotado) Text("AGOTADO", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
                Spacer(Modifier.weight(1f))
                if (vistaCliente) {
                    Button(onClick = { onAgregar(plato) }, enabled = !plato.agotado && plato.activo) {
                        Text("+ Agregar al pedido")
                    }
                }
            }
            if (!vistaCliente) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    TextButton({ onAlternar(plato) }) { Text(if (plato.agotado) "Disponible" else "Agotado") }
                    TextButton({ onEditar(plato) }) { Text("Editar") }
                    TextButton({ onBaja(plato) }) { Text("Dar de baja") }
                }
            }
        }
    }
}

@Composable
private fun DialogoEdicion(
    plato: Plato,
    onCerrar: () -> Unit,
    onGuardar: (String, String) -> String?
) {
    var nombre by remember { mutableStateOf(plato.nombre) }
    var precio by remember { mutableStateOf(plato.precioCentimos.comoSoles().removePrefix("S/ ")) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onCerrar,
        title = { Text("Editar plato") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(nombre, { nombre = it }, label = { Text("Nombre") }, singleLine = true)
                OutlinedTextField(precio, { precio = it }, label = { Text("Precio (S/)") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val resultado = onGuardar(nombre, precio)
                    if (resultado == null) onCerrar() else error = resultado
                },
                modifier = Modifier.heightIn(min = 48.dp)
            ) { Text("Guardar cambios") }
        },
        dismissButton = { TextButton(onClick = onCerrar, modifier = Modifier.heightIn(min = 48.dp)) { Text("Cancelar") } }
    )
}

@Composable
private fun DialogoLogin(
    error: String?,
    enviando: Boolean,
    onCerrar: () -> Unit,
    onIngresar: (String, String) -> Unit
) {
    var usuario by remember { mutableStateOf("") }
    var contrasena by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onCerrar,
        title = { Text("Acceso del personal") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Para registrar platos en el servidor, inicie sesión como administrador.")
                OutlinedTextField(usuario, { usuario = it }, label = { Text("Usuario") }, singleLine = true)
                OutlinedTextField(contrasena, { contrasena = it }, label = { Text("Contraseña") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            Button(
                onClick = { onIngresar(usuario, contrasena) },
                enabled = !enviando,
                modifier = Modifier.heightIn(min = 48.dp)
            ) { Text(if (enviando) "Ingresando..." else "Iniciar sesión") }
        },
        dismissButton = { TextButton(onClick = onCerrar, modifier = Modifier.heightIn(min = 48.dp)) { Text("Cancelar") } }
    )
}