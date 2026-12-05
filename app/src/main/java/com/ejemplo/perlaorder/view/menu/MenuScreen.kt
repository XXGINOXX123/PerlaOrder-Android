package com.ejemplo.perlaorder.view.menu

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import com.ejemplo.perlaorder.data.network.RetrofitClient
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ejemplo.perlaorder.R
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import androidx.compose.ui.platform.LocalContext
import android.util.Log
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
    val pedidoAmpliar by viewModel.pedidoAmpliar.collectAsStateWithLifecycle()
    val listadoPedidos by viewModel.listadoPedidos.collectAsStateWithLifecycle()
    val confirmaciones by viewModel.confirmacionesMesero.collectAsStateWithLifecycle()
    val sesion by viewModel.sesion.collectAsStateWithLifecycle()
    var confirmarCierreSesion by remember { mutableStateOf(false) }
    var mostrarListadoPedidos by remember { mutableStateOf(false) }
    var vistaPrincipal by rememberSaveable { mutableStateOf("CLIENTE") }
    // El cliente solo consulta. El personal maneja una comanda por mesa desde su vista.
    var pantallaMesero by rememberSaveable { mutableStateOf("LISTADO") }
    var vistaPendiente by remember { mutableStateOf<String?>(null) }

    fun abrirVista(destino: String) {
        val permitido = when (destino) {
            "CLIENTE" -> true
            "ADMIN" -> viewModel.esAdministrador()
            else -> viewModel.haySesionAdministrativa()      // MESERO: ADMIN o COLABORADOR
        }
        if (permitido) {
            vistaPrincipal = destino
            mostrarListadoPedidos = false
            pantallaMesero = "LISTADO"
            if (destino == "MESERO") viewModel.actualizarListadoPedidos()
        } else {
            vistaPendiente = destino
            if (destino == "ADMIN" && viewModel.haySesionAdministrativa()) viewModel.solicitarAccesoAdministrador()
            else viewModel.solicitarAccesoAdministrativo()
        }
    }

    // Si la sesión se pierde (cierre manual o HTTP 401), se vuelve a la vista Cliente.
    LaunchedEffect(sesion) {
        if (sesion == null && vistaPrincipal != "CLIENTE") {
            vistaPrincipal = "CLIENTE"
            mostrarListadoPedidos = false
            pantallaMesero = "LISTADO"
        }
    }

    LaunchedEffect(state.mostrarLogin, state.enviandoLogin) {
        if (!state.mostrarLogin && !state.enviandoLogin && viewModel.haySesionAdministrativa()) {
            vistaPendiente?.let { pendiente ->
                vistaPendiente = null
                abrirVista(pendiente)
            }
        }
    }

    // Tras confirmar o ampliar, volvemos al panel de comandas: se ven todas las mesas.
    LaunchedEffect(confirmaciones) {
        if (confirmaciones > 0 && vistaPrincipal == "MESERO") {
            pantallaMesero = "LISTADO"
            viewModel.actualizarListadoPedidos()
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
            onPedido = { pantallaMesero = "CARRITO" },
            onPedidosAdministracion = {
                if (viewModel.haySesionAdministrativa()) {
                    mostrarListadoPedidos = true
                    viewModel.actualizarListadoPedidos()
                } else viewModel.solicitarAccesoAdministrativo()
            },
            cantidad = pedido.cantidadProductos,
            vistaPrincipal = vistaPrincipal,
            pantallaMesero = pantallaMesero,
            ampliandoId = pedidoAmpliar?.id,
            onCancelarPedido = {
                viewModel.cancelarPedidoMesero()
                pantallaMesero = "LISTADO"
                viewModel.actualizarListadoPedidos()
            },
            onCambiarVista = ::abrirVista,
            usuarioSesion = sesion?.usuario,
            onCerrarSesion = { confirmarCierreSesion = true }
        ) }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when {
                vistaPrincipal == "CLIENTE" -> {
                    CartaPlatos(
                        state, viewModel::seleccionarCategoria, viewModel::alternarDisponibilidad,
                        { platoEnEdicion = it }, viewModel::darDeBaja, viewModel::agregarAlCarrito,
                        Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 14.dp),
                        vistaCliente = true, permitirAgregar = false
                    )
                }
                vistaPrincipal == "MESERO" && pantallaMesero == "LISTADO" -> {
                    PedidosMeseroScreen(
                        estado = listadoPedidos,
                        onActualizar = viewModel::actualizarListadoPedidos,
                        onCambiarEstado = viewModel::cambiarEstadoPedido,
                        onNuevoPedido = {
                            viewModel.iniciarPedidoMesero()
                            pantallaMesero = "CARTA"
                        },
                        onAgregarExtra = { ticket ->
                            viewModel.elegirAmpliacion(ticket)
                            pantallaMesero = "CARTA"
                        }
                    )
                }
                vistaPrincipal == "MESERO" && pantallaMesero == "CARTA" -> {
                    CartaPlatos(
                        state, viewModel::seleccionarCategoria, viewModel::alternarDisponibilidad,
                        { platoEnEdicion = it }, viewModel::darDeBaja, viewModel::agregarAlCarrito,
                        Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 14.dp),
                        vistaCliente = true, permitirAgregar = true
                    )
                }
                vistaPrincipal == "MESERO" && pantallaMesero == "CARRITO" -> {
                    PedidoScreen(
                        pedido = pedido,
                        enviando = enviandoPedido,
                        confirmados = emptyList(),
                        ampliando = pedidoAmpliar,
                        soloTicket = false,
                        puedeAmpliarTicket = { true },
                        onAgregarMas = { },
                        onCancelarAmpliacion = {
                            viewModel.cancelarPedidoMesero()
                            pantallaMesero = "LISTADO"
                            viewModel.actualizarListadoPedidos()
                        },
                        onVolver = { pantallaMesero = "CARTA" },
                        onCantidad = viewModel::cambiarCantidad,
                        onConfirmar = viewModel::confirmarPedido
                    )
                }
                mostrarListadoPedidos -> {
                    PedidosAdministracionScreen(
                        listadoPedidos,
                        onVolver = { mostrarListadoPedidos = false },
                        onActualizar = viewModel::actualizarListadoPedidos
                    )
                }
                else -> Row(
                    Modifier.fillMaxSize().padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    FormularioPlato(state, viewModel::agregarPlato, Modifier.weight(0.35f))
                    CartaPlatos(
                        state, viewModel::seleccionarCategoria, viewModel::alternarDisponibilidad,
                        { platoEnEdicion = it }, viewModel::darDeBaja, viewModel::agregarAlCarrito,
                        Modifier.weight(0.65f).fillMaxHeight(),
                        vistaCliente = false, permitirAgregar = false
                    )
                }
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
            onGuardar = { nombre, precio, nuevaFoto, quitarFoto ->
                viewModel.editarPlato(plato, nombre, precio, nuevaFoto, quitarFoto)
            }
        )
    }

    if (confirmarCierreSesion) {
        val usuario = sesion?.usuario ?: "personal"
        val hayPedidoEnCurso = vistaPrincipal == "MESERO" && pantallaMesero != "LISTADO"
        AlertDialog(
            onDismissRequest = { confirmarCierreSesion = false },
            title = { Text("Cerrar sesión") },
            text = {
                Text(
                    if (hayPedidoEnCurso) "¿Cerrar la sesión de $usuario? Se descartará el pedido que estás armando."
                    else "¿Cerrar la sesión de $usuario? Para volver a Mesero o Administración tendrás que ingresar de nuevo."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmarCierreSesion = false
                    vistaPendiente = null
                    viewModel.cerrarSesion()            // LaunchedEffect(sesion) regresa a Cliente
                }) { Text("Cerrar sesión") }
            },
            dismissButton = {
                TextButton(onClick = { confirmarCierreSesion = false }) { Text("Cancelar") }
            }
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
    pantallaMesero: String,
    ampliandoId: Long?,
    onCancelarPedido: () -> Unit,
    onCambiarVista: (String) -> Unit,
    usuarioSesion: String?,
    onCerrarSesion: () -> Unit
) {
    Column {
        Surface(color = MaterialTheme.colorScheme.primary, contentColor = Color.White) {
            Column(
                Modifier.fillMaxWidth().statusBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("La Perla del Sabor", style = MaterialTheme.typography.headlineSmall)
                        Text(
                            when (vistaPrincipal) {
                                "CLIENTE" -> "Carta digital · Consulta nuestros platos"
                                "MESERO" -> when (pantallaMesero) {
                                    "CARTA" -> if (ampliandoId == null) "Mesero · Selecciona platos" else "Mesero · Adicional al pedido #$ampliandoId"
                                    "CARRITO" -> "Mesero · Confirma la comanda"
                                    else -> "Mesero · Comandas y estados"
                                }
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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (vistaPrincipal == "MESERO") {
                        if (pantallaMesero == "LISTADO") {
                            TextButton(onClick = onActualizarPedidos,
                                colors = ButtonDefaults.textButtonColors(contentColor = Color.White)) {
                                Text("↻ Actualizar pedidos")
                            }
                        } else {
                            if (pantallaMesero == "CARTA") {
                                TextButton(onClick = onActualizar,
                                    colors = ButtonDefaults.textButtonColors(contentColor = Color.White)) {
                                    Text("↻ Actualizar carta")
                                }
                                TextButton(onClick = onPedido,
                                    colors = ButtonDefaults.textButtonColors(contentColor = Color.White)) {
                                    Text("Mi pedido ($cantidad)")
                                }
                            }
                            TextButton(onClick = onCancelarPedido,
                                colors = ButtonDefaults.textButtonColors(contentColor = Color.White)) {
                                Text(if (ampliandoId == null) "Cancelar pedido" else "Cancelar extra")
                            }
                        }
                    } else {
                        TextButton(onClick = onActualizar,
                            colors = ButtonDefaults.textButtonColors(contentColor = Color.White)) {
                            Text("↻ Actualizar carta")
                        }
                        if (vistaPrincipal == "ADMIN") {
                            Spacer(Modifier.width(8.dp))
                            TextButton(onClick = onPedidosAdministracion,
                                colors = ButtonDefaults.textButtonColors(contentColor = Color.White)) {
                                Text("Pedidos")
                            }
                        }
                    }
                    // Solo el personal ve el cierre de sesión; la vista Cliente queda limpia.
                    if (usuarioSesion != null && vistaPrincipal != "CLIENTE") {
                        Spacer(Modifier.width(8.dp))
                        TextButton(onClick = onCerrarSesion,
                            colors = ButtonDefaults.textButtonColors(contentColor = Color.White)) {
                            Text("Cerrar sesión · $usuarioSesion")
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
    onGuardar: (String, String, String, Int?, Uri?) -> Boolean,
    modifier: Modifier
) {
    var nombre by remember { mutableStateOf("") }
    var descripcion by remember { mutableStateOf("") }
    var precio by remember { mutableStateOf("") }
    var fotoElegida by remember { mutableStateOf<Uri?>(null) }
    val seleccionarFoto = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        fotoElegida = uri
    }
    var categoriaElegida by remember { mutableStateOf<Int?>(null) }
    val categoriaId = categoriaElegida ?: state.categorias.firstOrNull()?.id

    // El formulario se limpia solo cuando el servidor confirma que registró el plato.
    LaunchedEffect(state.platosRegistrados) {
        if (state.platosRegistrados > 0) { nombre = ""; descripcion = ""; precio = ""; fotoElegida = null }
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
            OutlinedButton(onClick = { seleccionarFoto.launch("image/*") }) {
                Text(if (fotoElegida == null) "Seleccionar foto (opcional)" else "Cambiar foto")
            }
            Text("JPG, PNG o WebP · máximo 5 MB · se guarda en Ktor.",
                style = MaterialTheme.typography.bodySmall)
            if (fotoElegida != null) {
                VistaPreviaFotoElegida(fotoElegida, nombre.ifBlank { "Plato" })
                TextButton(onClick = { fotoElegida = null }) { Text("Quitar selección") }
            } else {
                FotoPlato(null, nombre.ifBlank { "Plato" }, Modifier.size(112.dp, 92.dp))
            }
            Text("Categoría")
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                state.categorias.forEach { c ->
                    ChipPerla(categoriaId == c.id, { categoriaElegida = c.id }, c.nombre)
                }
            }
            Button(
                onClick = { onGuardar(nombre, descripcion, precio, categoriaId, fotoElegida) },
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
    vistaCliente: Boolean,
    permitirAgregar: Boolean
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
                TarjetaPlato(plato, onAlternar, onEditar, onBaja, onAgregar, vistaCliente, permitirAgregar, state.revisionImagenes)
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
    vistaCliente: Boolean,
    permitirAgregar: Boolean,
    revisionImagenes: Int
) {
    Card(
        Modifier.fillMaxWidth().alpha(if (plato.agotado) 0.7f else 1f),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                FotoPlato(plato.imagenUrl, plato.nombre, Modifier.size(126.dp, 106.dp), revisionImagenes)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    Text(plato.nombre, style = MaterialTheme.typography.titleMedium)
                    if (plato.descripcion.isNotBlank()) Text(plato.descripcion, style = MaterialTheme.typography.bodyMedium)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.primaryContainer) {
                            Text(plato.precioCentimos.comoSoles(), Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        }
                        if (plato.agotado) Text("AGOTADO", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.weight(1f))
                        if (vistaCliente && permitirAgregar) {
                            Button(onClick = { onAgregar(plato) }, enabled = !plato.agotado && plato.activo) {
                                Text("+ Agregar al pedido")
                            }
                        }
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

/**
 * Para los platos de demostración con la URL original se usa su imagen local.
 * Para una URL personalizada se descarga la fotografía; si falla, se muestra el ícono
 * y el error se registra en Logcat, sin confundirlo con una foto anterior.
 */
@Composable
private fun FotoPlato(
    url: String?, nombre: String, modifier: Modifier = Modifier,
    revisionImagenes: Int = 0,
    mostrarDiagnostico: Boolean = false
) {
    val icono = painterResource(R.drawable.ic_plato_placeholder)
    val urlNormalizada = url?.trim()?.takeIf { it.isNotEmpty() }
    val urlParaCargar = RetrofitClient.direccionImagen(urlNormalizada)
    val fotoInicial = FotosDemo.fotoInicial(nombre, urlNormalizada)
    if (fotoInicial != null) {
        Image(
            painter = painterResource(fotoInicial),
            contentDescription = "Imagen de $nombre",
            modifier = modifier.clip(RoundedCornerShape(12.dp)),
            contentScale = ContentScale.Crop
        )
        return
    }

    val contexto = LocalContext.current
    val solicitud = remember(contexto, urlNormalizada, urlParaCargar, revisionImagenes) {
        ImageRequest.Builder(contexto)
            .data(urlParaCargar)
            .memoryCacheKey("${urlNormalizada.orEmpty()}#v$revisionImagenes")
            .diskCacheKey("${urlNormalizada.orEmpty()}#v$revisionImagenes")
            .build()
    }
    var errorImagen by remember(urlNormalizada, revisionImagenes) { mutableStateOf(false) }
    Box(modifier.clip(RoundedCornerShape(12.dp))) {
        AsyncImage(
            model = solicitud,
            contentDescription = "Imagen de $nombre",
            modifier = Modifier.fillMaxSize()
                .background(MaterialTheme.colorScheme.surfaceVariant),
            placeholder = icono,
            error = icono,
            fallback = icono,
            contentScale = ContentScale.Crop,
            onError = { resultado ->
                errorImagen = true
                Log.e("PerlaImagen", "No se pudo descargar '$nombre': $urlNormalizada", resultado.result.throwable)
            },
            onSuccess = { errorImagen = false }
        )
        if (mostrarDiagnostico && errorImagen) {
            Text(
                "URL no disponible",
                modifier = Modifier.align(Alignment.BottomCenter)
                    .background(MaterialTheme.colorScheme.errorContainer)
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onErrorContainer
            )
        }
    }
}

/** Vista previa de un archivo elegido en la tablet, todavía sin subirlo. */
@Composable
private fun VistaPreviaFotoElegida(uri: Uri?, nombre: String) {
    AsyncImage(
        model = uri,
        contentDescription = "Imagen seleccionada de $nombre",
        modifier = Modifier.size(112.dp, 92.dp).clip(RoundedCornerShape(12.dp)),
        error = painterResource(R.drawable.ic_plato_placeholder),
        contentScale = ContentScale.Crop
    )
}

@Composable
private fun DialogoEdicion(
    plato: Plato,
    onCerrar: () -> Unit,
    onGuardar: (String, String, Uri?, Boolean) -> String?
) {
    var nombre by remember { mutableStateOf(plato.nombre) }
    var precio by remember { mutableStateOf(plato.precioCentimos.comoSoles().removePrefix("S/ ")) }
    var fotoElegida by remember(plato.id) { mutableStateOf<Uri?>(null) }
    var quitarFoto by remember(plato.id) { mutableStateOf(false) }
    val seleccionarFoto = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            fotoElegida = uri
            quitarFoto = false
        }
    }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onCerrar,
        title = { Text("Editar plato") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(nombre, { nombre = it }, label = { Text("Nombre") }, singleLine = true)
                OutlinedTextField(precio, { precio = it }, label = { Text("Precio (S/)") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                OutlinedButton(onClick = { seleccionarFoto.launch("image/*") }) {
                    Text("Seleccionar o cambiar fotografía")
                }
                Text("Se sube a Ktor · JPG, PNG o WebP · hasta 5 MB.",
                    style = MaterialTheme.typography.bodySmall)
                if (fotoElegida != null) {
                    VistaPreviaFotoElegida(fotoElegida, nombre.ifBlank { "Plato" })
                } else if (quitarFoto) {
                    FotoPlato(null, nombre.ifBlank { "Plato" }, Modifier.size(112.dp, 92.dp))
                } else {
                    FotoPlato(plato.imagenUrl, nombre.ifBlank { "Plato" }, Modifier.size(112.dp, 92.dp))
                }
                TextButton(onClick = { fotoElegida = null; quitarFoto = true }) {
                    Text("Quitar fotografía")
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val resultado = onGuardar(nombre, precio, fotoElegida, quitarFoto)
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
                Text("Ingrese con una cuenta del personal. Administración permite gestionar la carta; Mesero permite registrar y atender pedidos.")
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