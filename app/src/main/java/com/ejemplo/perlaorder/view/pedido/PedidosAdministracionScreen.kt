package com.ejemplo.perlaorder.view.pedido

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ejemplo.perlaorder.data.network.dto.PedidoDetalleDto
import com.ejemplo.perlaorder.util.comoSoles
import com.ejemplo.perlaorder.view.theme.CremaAdobe
import com.ejemplo.perlaorder.view.theme.MarronMadera
import com.ejemplo.perlaorder.viewmodel.EstadoListadoPedidos
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Vista de Administración: únicamente consulta, filtros y actualización de listado. */
@Composable
fun PedidosAdministracionScreen(
    estado: EstadoListadoPedidos,
    onVolver: () -> Unit,
    onActualizar: () -> Unit
) {
    var filtroSeleccionado by rememberSaveable { mutableStateOf("TODOS") }

    // FIFO: el pedido más antiguo se atiende primero.
    val pedidosVisibles = estado.pedidos
        .filter { pedido ->
            when (filtroSeleccionado) {
                "PENDIENTES" -> pedido.estado in listOf("PENDIENTE", "EN_PREPARACION", "LISTO")
                "SERVIDOS" -> pedido.estado == "ENTREGADO"
                "PAGADOS" -> pedido.estado == "PAGADO"
                else -> true
            }
        }
        .sortedWith(compareBy<PedidoDetalleDto> { it.creadoEn }.thenBy { it.id })

    Surface(modifier = Modifier.fillMaxSize(), color = CremaAdobe) {
        Column(
            modifier = Modifier.fillMaxSize().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Pedidos registrados", style = MaterialTheme.typography.headlineSmall,
                    color = MarronMadera, modifier = Modifier.weight(1f))
                OutlinedButton(onClick = onActualizar, enabled = !estado.cargando) {
                    Text("Actualizar pedidos")
                }
                TextButton(onClick = onVolver) { Text("Volver a Administración") }
            }
            // Filtros de estado, debajo del título y antes de las comandas.
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    "TODOS" to "Todos",
                    "PENDIENTES" to "Pendientes",
                    "SERVIDOS" to "Servidos",
                    "PAGADOS" to "Pagados"
                ).forEach { (clave, etiqueta) ->
                    FilterChip(
                        selected = filtroSeleccionado == clave,
                        onClick = { filtroSeleccionado = clave },
                        label = { Text(etiqueta) }
                    )
                }
            }
            if (estado.cargando) LinearProgressIndicator(Modifier.fillMaxWidth())
            estado.error?.let { error ->
                Text(error, color = MaterialTheme.colorScheme.error)
            }
            if (!estado.cargando && pedidosVisibles.isEmpty() && estado.error == null) {
                Text("No hay pedidos en este estado.", color = MarronMadera)
            }
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(pedidosVisibles, key = { it.id }) { pedido ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Column(Modifier.fillMaxWidth().padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Pedido #${pedido.id} · Mesa ${pedido.mesa}",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.weight(1f))
                                Text(
                                    when (pedido.estado) {
                                        "ENTREGADO" -> "SERVIDO"
                                        "EN_PREPARACION" -> "EN PREPARACIÓN"
                                        else -> pedido.estado.replace('_', ' ')
                                    },
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                            Text("Fecha: ${fechaLegible(pedido.creadoEn)}",
                                style = MaterialTheme.typography.bodySmall)
                            HorizontalDivider()
                            pedido.items.forEach { linea ->
                                Text("${linea.cantidad} × ${linea.nombrePlato} · ${linea.subtotalCentimos.comoSoles()}")
                                if (linea.indicaciones.isNotBlank()) {
                                    Text("Nota: ${linea.indicaciones}",
                                        style = MaterialTheme.typography.bodySmall)
                                }
                            }
                            Text("Total: ${pedido.totalCentimos.comoSoles()}",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

private fun fechaLegible(timestamp: Long): String =
    SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(Date(timestamp))
