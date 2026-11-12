package com.ejemplo.perlaorder.data.local

import android.content.Context
import com.ejemplo.perlaorder.data.network.dto.PedidoDetalleDto
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

/**
 * Comprobantes de pedidos confirmados EN ESTA TABLET.
 * No ofrece acceso a otros clientes ni consulta del estado en vivo.
 * Conserva hasta 50 comprobantes en SharedPreferences.
 */
class HistorialPedidosLocal(context: Context) {
    private val preferencias = context.getSharedPreferences("historial_pedidos_cliente", Context.MODE_PRIVATE)
    private val gson = Gson()
    private val tipo = object : TypeToken<List<PedidoDetalleDto>>() {}.type

    fun obtener(): List<PedidoDetalleDto> = runCatching {
        val json = preferencias.getString("pedidos_confirmados", null) ?: return@runCatching emptyList()
        gson.fromJson<List<PedidoDetalleDto>>(json, tipo).orEmpty()
            .sortedWith(compareByDescending<PedidoDetalleDto> { it.creadoEn }.thenByDescending { it.id })
    }.getOrDefault(emptyList())

    fun claveDe(id: Long): String? = preferencias.getString("clave_$id", null)

    fun activo(mesa: Int): PedidoDetalleDto? = obtener().firstOrNull { it.mesa == mesa &&
        it.estado != "PAGADO" && it.estado != "CANCELADO" }

    fun actualizarTicket(pedido: PedidoDetalleDto) {
        val pedidos = obtener()
        if (pedidos.none { it.id == pedido.id }) return
        val actualizados = pedidos.map { if (it.id == pedido.id) pedido else it }
        check(preferencias.edit().putString("pedidos_confirmados", gson.toJson(actualizados)).commit()) {
            "No fue posible actualizar el ticket de la mesa."
        }
    }

    fun actualizarEstado(id: Long, estado: String) {
        val anteriores = obtener()
        if (anteriores.none { it.id == id }) return
        val nuevos = anteriores.map { if (it.id == id) it.copy(estado = estado) else it }
        check(preferencias.edit().putString("pedidos_confirmados", gson.toJson(nuevos)).commit()) {
            "No fue posible guardar el estado actualizado."
        }
    }

    fun guardar(pedido: PedidoDetalleDto, clave: String) {
        val actualizados = (listOf(pedido) + obtener().filterNot { it.id == pedido.id })
            .sortedWith(compareByDescending<PedidoDetalleDto> { it.creadoEn }.thenByDescending { it.id })
            .take(50)
        check(preferencias.edit()
            .putString("pedidos_confirmados", gson.toJson(actualizados))
            .putString("clave_${pedido.id}", clave).commit()) {
            "No fue posible guardar el comprobante local del pedido."
        }
    }
}
