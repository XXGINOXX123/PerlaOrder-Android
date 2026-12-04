package com.ejemplo.perlaorder.view.pedido

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ejemplo.perlaorder.data.network.dto.PedidoDetalleDto
import com.ejemplo.perlaorder.data.network.dto.PedidoLineaDetalleDto
import com.ejemplo.perlaorder.util.comoSoles
import com.ejemplo.perlaorder.view.theme.*
import com.ejemplo.perlaorder.viewmodel.EstadoListadoPedidos
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Pedidos de TODAS las mesas: Ktor exige una sesión de ADMIN o COLABORADOR. */
@Composable
fun PedidosMeseroScreen(
    estado: EstadoListadoPedidos,
    onActualizar: () -> Unit,
    onCambiarEstado: (Long, String) -> Unit,
    onNuevoPedido: () -> Unit,
    onAgregarExtra: (PedidoDetalleDto) -> Unit
) {
    var filtro by rememberSaveable { mutableStateOf("PENDIENTES") }
    var pagoPorConfirmar by remember { mutableStateOf<PedidoDetalleDto?>(null) }
    val pedidosVisibles = estado.pedidos
        .filter { pedido ->
            when (filtro) {
                "PENDIENTES" -> pedido.estado in listOf("PENDIENTE", "EN_PREPARACION", "LISTO")
                "SERVIDOS" -> pedido.estado == "ENTREGADO"
                "PAGADOS" -> pedido.estado == "PAGADO"
                else -> true
            }
        }
        .sortedWith(compareBy<PedidoDetalleDto> { it.creadoEn }.thenBy { it.id })

    Surface(Modifier.fillMaxSize(), color = CremaAdobe) {
        Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Pedidos · Mesero", style = MaterialTheme.typography.headlineSmall,
                        color = MarronMadera)
                }
                Button(onClick = onNuevoPedido, enabled = estado.cambiandoId == null) {
                    Text("+ Tomar pedido")
                }
                Spacer(Modifier.width(8.dp))
                OutlinedButton(
                    onClick = onActualizar,
                    enabled = !estado.cargando && estado.cambiandoId == null
                ) { Text("Actualizar pedidos") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    "TODOS" to "Todos",
                    "PENDIENTES" to "Pendientes",
                    "SERVIDOS" to "Servidos",
                    "PAGADOS" to "Pagados"
                ).forEach { (clave, etiqueta) ->
                    FilterChip(
                        selected = filtro == clave,
                        onClick = { filtro = clave },
                        label = { Text(etiqueta) }
                    )
                }
            }
            if (estado.cargando) LinearProgressIndicator(Modifier.fillMaxWidth())
            estado.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            if (!estado.cargando && pedidosVisibles.isEmpty() && estado.error == null) {
                Text("No hay pedidos para este filtro.", color = MarronMadera)
            }
            LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(pedidosVisibles, key = { it.id }) { pedido ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = androidx.compose.ui.graphics.Color.White)
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    "Pedido #${pedido.id} · Mesa ${pedido.mesa}",
                                    modifier = Modifier.weight(1f),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold, color = MarronMadera
                                )
                                Surface(
                                    color = if (pedido.estado == "ENTREGADO")
                                        VerdeLetrero.copy(alpha = 0.12f)
                                    else AmarilloMadera.copy(alpha = 0.22f),
                                    shape = RoundedCornerShape(50)
                                ) {
                                    Text(
                                        when (pedido.estado) {
                                            "ENTREGADO" -> "SERVIDO"
                                            "EN_PREPARACION" -> "EN PREPARACIÓN"
                                            else -> pedido.estado.replace('_', ' ')
                                        },
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MarronMadera
                                    )
                                }
                            }
                            Text(
                                SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault())
                                    .format(Date(pedido.creadoEn)),
                                style = MaterialTheme.typography.bodySmall, color = MarronMadera
                            )
                            HorizontalDivider(color = LilaClaro)
                            val porEntregar = pedido.items.filterNot { it.servido }
                            val yaServidos = pedido.items.filter { it.servido }
                            if (porEntregar.isNotEmpty()) {
                                Text("POR ENTREGAR · ${porEntregar.sumOf { it.cantidad }} unidades",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold, color = MoradoAguayo)
                                porEntregar.forEach { linea -> LineaComandaMesero(linea) }
                            }
                            if (yaServidos.isNotEmpty()) {
                                Text("YA SERVIDOS · No volver a entregar",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold, color = VerdeLetrero)
                                yaServidos.forEach { linea -> LineaComandaMesero(linea) }
                            }
                            HorizontalDivider(color = LilaClaro)
                            if (pedido.estado == "PENDIENTE" || pedido.estado == "ENTREGADO") {
                                OutlinedButton(
                                    onClick = { onAgregarExtra(pedido) },
                                    enabled = estado.cambiandoId == null && !estado.cargando
                                ) { Text("+ Agregar productos al pedido #${pedido.id}") }
                            }
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text("Total: ${pedido.totalCentimos.comoSoles()}",
                                    modifier = Modifier.weight(1f),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold, color = MarronMadera)
                                when (pedido.estado) {
                                    "PENDIENTE", "EN_PREPARACION", "LISTO" -> Button(
                                        onClick = { onCambiarEstado(pedido.id, pedido.estado) },
                                        enabled = estado.cambiandoId == null && !estado.cargando
                                    ) {
                                        Text(if (estado.cambiandoId == pedido.id) "Guardando..." else "Marcar por entregar como servido")
                                    }
                                    "ENTREGADO" -> Button(
                                        onClick = { pagoPorConfirmar = pedido },
                                        enabled = estado.cambiandoId == null && !estado.cargando
                                    ) {
                                        Text(if (estado.cambiandoId == pedido.id) "Guardando..." else "Pago completado")
                                    }
                                    // PAGADO y CANCELADO son estados finales: solo lectura.
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    pagoPorConfirmar?.let { pedido ->
        AlertDialog(
            onDismissRequest = { pagoPorConfirmar = null },
            title = { Text("Confirmar pago") },
            text = { Text("¿Confirmas que recibiste el pago del pedido #${pedido.id}, mesa ${pedido.mesa}? Este cambio no se puede deshacer.") },
            confirmButton = {
                TextButton(onClick = {
                    pagoPorConfirmar = null
                    onCambiarEstado(pedido.id, pedido.estado)
                }) { Text("Sí, pago completado") }
            },
            dismissButton = {
                TextButton(onClick = { pagoPorConfirmar = null }) { Text("Cancelar") }
            }
        )
    }
}

/** Separación visible para que el mesero NO vuelva a servir platos de rondas anteriores. */
@Composable
private fun LineaComandaMesero(linea: PedidoLineaDetalleDto) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("${linea.cantidad} × ${linea.nombrePlato}", color = MarronMadera)
            Text(
                if (linea.ronda.coerceAtLeast(1) > 1)
                    "ADICIONAL #${linea.ronda - 1} · ${if (linea.servido) "Servido" else "Pendiente"}"
                else if (linea.servido) "Pedido original · Servido" else "Pedido original · Pendiente",
                color = if (linea.servido) VerdeLetrero else MoradoAguayo,
                style = MaterialTheme.typography.labelSmall
            )
            if (linea.indicaciones.isNotBlank()) {
                Text("Nota: ${linea.indicaciones}",
                    style = MaterialTheme.typography.bodySmall, color = MarronMadera)
            }
        }
        Text(linea.subtotalCentimos.comoSoles(), color = MarronMadera)
    }
}
