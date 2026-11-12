package com.ejemplo.perlaorder.data.network.dto

/** Pedido validado y guardado por Ktor. Los precios y los totales provienen del servidor. */
data class PedidoDetalleDto(
    val id: Long,
    val mesa: Int,
    val estado: String,
    val totalCentimos: Long,
    val creadoEn: Long,
    val actualizadoEn: Long,
    val items: List<PedidoLineaDetalleDto>
)

data class PedidoLineaDetalleDto(
    val platoId: Int,
    val nombrePlato: String,
    val precioUnitarioCentimos: Long,
    val cantidad: Int,
    val indicaciones: String,
    val subtotalCentimos: Long,
    val servido: Boolean = false,
    val ronda: Int = 1
)

/** Estado público mínimo de la comanda; no expone datos personales ni otros pedidos. */
data class EstadoPedidoPublicoDto(val id: Long, val estado: String)

data class CambiarEstadoPedidoDto(val estado: String)
