package com.ejemplo.perlaorder.view.pedido

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ejemplo.perlaorder.model.ResumenPedido
import com.ejemplo.perlaorder.data.network.dto.PedidoDetalleDto
import com.ejemplo.perlaorder.data.network.dto.PedidoLineaDetalleDto
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import com.ejemplo.perlaorder.util.comoSoles
import com.ejemplo.perlaorder.view.theme.*

@Composable
fun PedidoScreen(
    pedido: ResumenPedido,
    enviando: Boolean,
    confirmados: List<PedidoDetalleDto>,
    ampliando: PedidoDetalleDto?,
    soloTicket: Boolean,
    onAgregarMas: (PedidoDetalleDto) -> Unit,
    puedeAmpliarTicket: (Long) -> Boolean,
    onCancelarAmpliacion: () -> Unit,
    onVolver: () -> Unit,
    onCantidad: (Long, Int) -> Unit,
    onConfirmar: (Int) -> Unit
) {
    var mesaTexto by remember { mutableStateOf("") }
    LaunchedEffect(ampliando?.id) {
        if (ampliando != null) mesaTexto = ampliando.mesa.toString()
    }
    val mesa = if (ampliando != null) ampliando.mesa else mesaTexto.toIntOrNull()
    val mesaValida = mesa != null && mesa in 1..20

    Surface(modifier = Modifier.fillMaxSize(), color = CremaAdobe) {
        Column(
            modifier = Modifier.fillMaxSize().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = if (soloTicket) "Ticket" else "Comanda del mesero",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MarronMadera,
                    modifier = Modifier.weight(1f)
                )
                if (!soloTicket) {
                    if (ampliando != null) {
                        TextButton(onClick = onCancelarAmpliacion) {
                            Text("Cancelar extra", color = MoradoAguayo)
                        }
                    }
                    TextButton(onClick = onVolver) {
                        Text("Volver a la carta", color = MoradoAguayo)
                    }
                }
            }

            if (soloTicket) {
                if (confirmados.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("Tu mesa está lista para hacer un pedido nuevo.", color = MarronMadera)
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(confirmados, key = { "ticket_${it.id}" }) { registrado ->
                            TicketPedidoCliente(registrado, onAgregarMas = onAgregarMas,
                                puedeAmpliar = puedeAmpliarTicket(registrado.id))
                        }
                    }
                }
            } else {
            Card(
                modifier = Modifier.fillMaxWidth().weight(1f),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = androidx.compose.ui.graphics.Color.White)
            ) {
                Column(
                    modifier = Modifier.fillMaxSize().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        if (ampliando == null) "Platos seleccionados" else "Productos adicionales · Pedido #${ampliando.id}",
                        style = MaterialTheme.typography.titleMedium,
                        color = MarronMadera,
                        fontWeight = FontWeight.Bold
                    )
                    HorizontalDivider(color = LilaClaro)

                    if (pedido.lineas.isEmpty()) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text("La comanda está vacía. Selecciona platos desde la carta.", color = MarronMadera)
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            items(pedido.lineas, key = { it.itemId }) { linea ->
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1.8f)) {
                                        Text(
                                            linea.nombre,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MarronMadera,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            "${linea.precioUnitarioCentimos.comoSoles()} por unidad",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MarronMadera
                                        )
                                    }

                                    Row(
                                        modifier = Modifier.weight(1.15f),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        OutlinedButton(
                                            onClick = { onCantidad(linea.itemId, linea.cantidad - 1) },
                                            enabled = !enviando,
                                            modifier = Modifier.size(36.dp),
                                            contentPadding = PaddingValues(0.dp),
                                            shape = RoundedCornerShape(10.dp)
                                        ) { Text("−") }
                                        Text("${linea.cantidad}", color = MarronMadera)
                                        OutlinedButton(
                                            onClick = { onCantidad(linea.itemId, linea.cantidad + 1) },
                                            enabled = !enviando && linea.cantidad < 20,
                                            modifier = Modifier.size(36.dp),
                                            contentPadding = PaddingValues(0.dp),
                                            shape = RoundedCornerShape(10.dp)
                                        ) { Text("+") }
                                    }

                                    Text(
                                        (linea.precioUnitarioCentimos * linea.cantidad).comoSoles(),
                                        modifier = Modifier.weight(0.9f),
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = MoradoAguayo,
                                        maxLines = 1
                                    )
                                    IconButton(
                                        onClick = { onCantidad(linea.itemId, 0) },
                                        enabled = !enviando,
                                        modifier = Modifier.size(40.dp)
                                    ) {
                                        Text("✕", color = RojoLetrero, fontWeight = FontWeight.Bold)
                                    }
                                }
                                HorizontalDivider(color = LilaClaro)
                            }
                        }
                    }
                }
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = androidx.compose.ui.graphics.Color.White)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        OutlinedTextField(
                            value = mesaTexto,
                            enabled = ampliando == null,
                            onValueChange = { mesaTexto = it.filter(Char::isDigit).take(2) },
                            label = { Text("Número de mesa") },
                            singleLine = true,
                            isError = mesaTexto.isNotBlank() && !mesaValida,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1.05f),
                            shape = RoundedCornerShape(12.dp)
                        )
                        Column(modifier = Modifier.weight(0.8f)) {
                            Text("Total", style = MaterialTheme.typography.bodySmall, color = MarronMadera)
                            Text(
                                pedido.totalCentimos.comoSoles(),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = MarronMadera,
                                maxLines = 1
                            )
                        }
                        Button(
                            onClick = { mesa?.let(onConfirmar) },
                            enabled = pedido.lineas.isNotEmpty() && !enviando && mesaValida,
                            modifier = Modifier.weight(1.15f).height(50.dp),
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = MoradoAguayo)
                        ) {
                            Text(
                                when {
                                    enviando -> "Confirmando..."
                                    ampliando != null -> "Agregar al pedido #${ampliando.id}"
                                    else -> "Confirmar pedido"
                                },
                                maxLines = 1,
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                    if (ampliando != null) {
                        Text("Solo se añadirán estos productos al ticket #${ampliando.id}. " +
                            "Al confirmar volverás al mismo ticket con el nuevo total.",
                            style = MaterialTheme.typography.bodySmall, color = MarronMadera)
                    }
                    Text(
                        "Confirma la mesa antes de guardar. El cobro se registra desde Mesero.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MarronMadera
                    )
                }
            }
            } // fin del pedido en curso
        }
    }

}

/** Comprobante de la mesa: solo lectura. El pago y la entrega los registra el personal. */
@Composable
private fun TicketPedidoCliente(
    registrado: PedidoDetalleDto,
    onAgregarMas: (PedidoDetalleDto) -> Unit,
    puedeAmpliar: Boolean
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        border = BorderStroke(1.dp, LilaClaro)
    ) {
        Column(Modifier.fillMaxWidth()) {
            Box(Modifier.fillMaxWidth().height(6.dp).background(MoradoAguayo))
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.Top) {
                    Column(Modifier.weight(1f)) {
                        Text("LA PERLA DEL SABOR", style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold, color = MarronMadera)
                        Text("TICKET DE PEDIDO", style = MaterialTheme.typography.labelMedium,
                            color = MoradoAguayo)
                    }
                    Surface(
                        color = when (registrado.estado) {
                            "ENTREGADO" -> VerdeLetrero.copy(alpha = 0.12f)
                            else -> AmarilloMadera.copy(alpha = 0.22f)
                        },
                        shape = RoundedCornerShape(50)
                    ) {
                        Text(
                            text = when (registrado.estado) {
                                "ENTREGADO" -> "SERVIDO"
                                "EN_PREPARACION" -> "EN PREPARACIÓN"
                                "LISTO" -> "LISTO"
                                "CANCELADO" -> "CANCELADO"
                                else -> "PENDIENTE"
                            },
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            fontWeight = FontWeight.Bold,
                            color = MarronMadera,
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
                SeparadorTicket()
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Pedido N.º #${registrado.id}", fontWeight = FontWeight.Bold, color = MarronMadera)
                    Text("MESA ${registrado.mesa}", fontWeight = FontWeight.Bold, color = MoradoAguayo)
                }
                Text(
                    SimpleDateFormat("dd/MM/yyyy · HH:mm", Locale.getDefault()).format(Date(registrado.creadoEn)),
                    color = MarronMadera, style = MaterialTheme.typography.bodySmall
                )
                SeparadorTicket()
                Row(Modifier.fillMaxWidth()) {
                    Text("CANT. / PLATO", modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.labelMedium, color = MarronMadera)
                    Text("SUBTOTAL", style = MaterialTheme.typography.labelMedium, color = MarronMadera)
                }
                // Separamos el pedido inicial de cada ronda adicional.
                // Una línea servida nunca vuelve a mostrarse como pendiente.
                registrado.items.groupBy { it.ronda.coerceAtLeast(1) }
                    .toSortedMap().forEach { (ronda, lineas) ->
                        val etiqueta = if (ronda == 1) "PEDIDO ORIGINAL" else "ADICIONAL #${ronda - 1}"
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(etiqueta, modifier = Modifier.weight(1f),
                                fontWeight = FontWeight.Bold, color = MoradoAguayo,
                                style = MaterialTheme.typography.labelLarge)
                            Text(if (lineas.all { it.servido }) "SERVIDO" else "POR ENTREGAR",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (lineas.all { it.servido }) VerdeLetrero else MarronMadera)
                        }
                        lineas.forEach { linea ->
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                                    Text("${linea.cantidad} × ${linea.nombrePlato}",
                                        modifier = Modifier.weight(1f), color = MarronMadera)
                                    Text(linea.subtotalCentimos.comoSoles(),
                                        fontWeight = FontWeight.SemiBold, color = MarronMadera)
                                }
                                Text(if (linea.servido) "✓ Servido" else "Pendiente de entrega",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (linea.servido) VerdeLetrero else MoradoAguayo)
                                if (linea.indicaciones.isNotBlank()) {
                                    Text("Nota: ${linea.indicaciones}",
                                        style = MaterialTheme.typography.bodySmall, color = MarronMadera)
                                }
                            }
                        }
                        HorizontalDivider(color = LilaClaro)
                    }
                SeparadorTicket()
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("TOTAL", modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold, color = MarronMadera)
                    Text(registrado.totalCentimos.comoSoles(),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold, color = MoradoAguayo)
                }
                if (registrado.estado == "PENDIENTE" || registrado.estado == "ENTREGADO") {
                    if (puedeAmpliar) {
                        Button(onClick = { onAgregarMas(registrado) }, modifier = Modifier.fillMaxWidth()) {
                            Text("+ Agregar más productos a este pedido")
                        }
                    } else {
                        Text(
                            "Ticket antiguo: fue creado antes de habilitar las ampliaciones y no tiene su clave privada. " +
                                "Para proteger la mesa, no permite añadir productos desde Cliente. " +
                                "Solicita al personal cerrar este ticket y empieza uno nuevo.",
                            style = MaterialTheme.typography.bodySmall, color = MarronMadera
                        )
                    }
                }
                Text("El pago se realiza con el personal del restaurante.",
                    style = MaterialTheme.typography.bodySmall, color = MarronMadera)
            }
        }
    }
}

@Composable
private fun SeparadorTicket() {
    Canvas(Modifier.fillMaxWidth().height(1.dp)) {
        drawLine(
            color = LilaClaro,
            start = Offset(0f, size.height / 2),
            end = Offset(size.width, size.height / 2),
            strokeWidth = 1.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))
        )
    }
}
