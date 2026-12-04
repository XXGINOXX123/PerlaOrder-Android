package pe.laperla.perlaorder.server.pedidos

import kotlinx.serialization.Serializable
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.jdbc.batchInsert
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import pe.laperla.perlaorder.server.comun.ConflictoException
import pe.laperla.perlaorder.server.comun.NoEncontradoException
import pe.laperla.perlaorder.server.comun.validar
import pe.laperla.perlaorder.server.db.BaseDeDatos
import pe.laperla.perlaorder.server.db.EstadosLineasPedido
import pe.laperla.perlaorder.server.db.AmpliacionesPedido
import pe.laperla.perlaorder.server.db.RondasLineasPedido
import pe.laperla.perlaorder.server.db.EstadoPedido
import pe.laperla.perlaorder.server.db.PedidoItems
import pe.laperla.perlaorder.server.db.Pedidos
import pe.laperla.perlaorder.server.db.Platos
import java.time.Clock
import java.util.UUID

@Serializable
data class PedidoItemRequest(val platoId: Int, val cantidad: Int, val indicaciones: String = "")

/**
 * La tablet envía únicamente identificadores y cantidades. Nombres, precios y total los
 * determina el servidor: un cliente alterado no puede fijar su propio precio.
 */
@Serializable
data class PedidoCrearRequest(
    val claveIdempotencia: String,
    val mesa: Int,
    val items: List<PedidoItemRequest>,
)

@Serializable
data class PedidoItemDto(
    val platoId: Int,
    val nombrePlato: String,
    val precioUnitarioCentimos: Long,
    val cantidad: Int,
    val indicaciones: String,
    val subtotalCentimos: Long,
    val servido: Boolean = false,
    val ronda: Int = 1, // 1=pedido original; 2+=adicionales
)

@Serializable
data class PedidoDto(
    val id: Long,
    val mesa: Int,
    val estado: EstadoPedido,
    val totalCentimos: Long,
    val creadoEn: Long,
    val actualizadoEn: Long,
    val items: List<PedidoItemDto>,
)

/** La tablet debe conocer la clave privada del pedido y crear una clave por cada ronda. */
@Serializable
data class PedidoAmpliacionRequest(
    val clavePedido: String,
    val claveOperacion: String,
    val items: List<PedidoItemRequest>,
)

@Serializable
data class EstadoPedidoRequest(val estado: EstadoPedido)

@Serializable
data class EstadoPedidoPublicoDto(val id: Long, val estado: EstadoPedido)

/** [creado] = false indica que la clave ya existía y se devuelve el pedido original. */
data class PedidoRegistrado(val pedido: PedidoDto, val creado: Boolean)

class PedidoRepository(
    private val bd: BaseDeDatos,
    private val reloj: Clock,
    private val numeroDeMesas: Int,
) {

    /**
     * Registra el pedido de una mesa de forma idempotente.
     *
     * Con Wi-Fi inestable es normal que la tablet no reciba la respuesta y reintente. La
     * clave generada en la tablet (un UUID por cada intento de «Confirmar pedido»)
     * permite reconocer el reenvío y devolver el pedido ya creado en lugar de mandar dos
     * comandas a cocina.
     */
    suspend fun registrar(solicitud: PedidoCrearRequest): PedidoRegistrado {
        validar {
            exigir(esUuid(solicitud.claveIdempotencia), "claveIdempotencia") { "La clave del pedido no es válida." }
            exigir(solicitud.mesa in 1..numeroDeMesas, "mesa") { "El número de mesa debe estar entre 1 y $numeroDeMesas." }
            exigir(solicitud.items.isNotEmpty(), "items") { "El pedido no tiene platos." }
            exigir(solicitud.items.size <= MAX_LINEAS, "items") { "El pedido supera las $MAX_LINEAS líneas." }
            exigir(solicitud.items.all { it.cantidad in 1..MAX_CANTIDAD }, "items") {
                "La cantidad de cada plato debe estar entre 1 y $MAX_CANTIDAD."
            }
            exigir(solicitud.items.all { it.indicaciones.length <= 200 }, "items") {
                "Las indicaciones no pueden superar los 200 caracteres."
            }
        }

        return bd.escribir {
            Pedidos.selectAll()
                .where { Pedidos.claveIdempotencia eq solicitud.claveIdempotencia }
                .singleOrNull()
                ?.let { return@escribir PedidoRegistrado(aPedidoDto(it), creado = false) }

            // Una sola comanda abierta por mesa. Los extras se añaden al pedido anterior.
            if (Pedidos.selectAll().where { Pedidos.mesa eq solicitud.mesa }.any { fila ->
                    fila[Pedidos.estado] != EstadoPedido.PAGADO && fila[Pedidos.estado] != EstadoPedido.CANCELADO
                }) {
                throw ConflictoException("MESA_OCUPADA", "Esta mesa ya tiene un pedido activo. Añade los productos a su ticket.")
            }
            val idsSolicitados = solicitud.items.map { it.platoId }.distinct()
            val platos = Platos.selectAll()
                .where { Platos.id inList idsSolicitados }
                .associateBy { it[Platos.id] }

            // La carta de la tablet puede estar desactualizada: se revalida contra el estado real.
            val noDisponibles = idsSolicitados.filter { id ->
                val plato = platos[id]
                plato == null || !plato[Platos.activo] || plato[Platos.agotado]
            }
            if (noDisponibles.isNotEmpty()) {
                throw ConflictoException(
                    codigo = "PLATOS_NO_DISPONIBLES",
                    mensaje = "Algunos platos ya no están disponibles. Actualiza la carta y revisa tu pedido.",
                    detalles = mapOf("platoIds" to noDisponibles.joinToString(",")),
                )
            }

            val total = solicitud.items.sumOf { platos.getValue(it.platoId)[Platos.precioCentimos] * it.cantidad }
            val ahora = reloj.millis()
            val nuevoId = Pedidos.insert {
                it[claveIdempotencia] = solicitud.claveIdempotencia
                it[mesa] = solicitud.mesa
                it[estado] = EstadoPedido.PENDIENTE
                it[totalCentimos] = total
                it[creadoEn] = ahora
                it[actualizadoEn] = ahora
            } get Pedidos.id

            PedidoItems.batchInsert(solicitud.items, shouldReturnGeneratedValues = false) { item ->
                val plato = platos.getValue(item.platoId)
                this[PedidoItems.pedidoId] = nuevoId
                this[PedidoItems.platoId] = item.platoId
                this[PedidoItems.nombrePlato] = plato[Platos.nombre]
                this[PedidoItems.precioUnitarioCentimos] = plato[Platos.precioCentimos]
                this[PedidoItems.cantidad] = item.cantidad
                this[PedidoItems.indicaciones] = item.indicaciones.trim()
            }

            // Se marca explícitamente el estado inicial de todas las líneas.
            inicializarEstados(nuevoId, servidoPorDefecto = false)
            PedidoRegistrado(pedidoPorId(nuevoId), creado = true)
        }
    }

    /** Devuelve solo el ticket de esta tablet. La clave UUID es privada y no se registra en logs. */
    suspend fun consultarTicket(clave: String): PedidoDto = bd.leer {
        val pedido = buscarPorClavePrivada(clave)
        aPedidoDto(pedido)
    }

    /** Añade una ronda al mismo pedido, sin repetir la operación tras un timeout o reintento. */
    suspend fun ampliar(pedidoId: Long, solicitud: PedidoAmpliacionRequest, autorizadoPersonal: Boolean = false): PedidoDto {
        validar {
            if (!autorizadoPersonal) exigir(esUuid(solicitud.clavePedido), "clavePedido") { "La clave del pedido no es válida." }
            exigir(esUuid(solicitud.claveOperacion), "claveOperacion") { "La clave de la ampliación no es válida." }
            exigir(solicitud.items.isNotEmpty() && solicitud.items.size <= MAX_LINEAS, "items") { "Cantidad de líneas inválida." }
            exigir(solicitud.items.all { it.cantidad in 1..MAX_CANTIDAD && it.indicaciones.length <= 200 }, "items") { "Cantidad o indicaciones inválidas." }
        }
        return bd.escribir {
            val fila = if (autorizadoPersonal) {
                Pedidos.selectAll().where { Pedidos.id eq pedidoId }.singleOrNull()
                    ?: throw NoEncontradoException("No existe el pedido.")
            } else buscarPorClavePrivada(solicitud.clavePedido)
            if (fila[Pedidos.id] != pedidoId) throw NoEncontradoException("No existe el pedido.")
            AmpliacionesPedido.selectAll().where { AmpliacionesPedido.clave eq solicitud.claveOperacion }
                .singleOrNull()?.let { anterior ->
                    if (anterior[AmpliacionesPedido.pedidoId] != pedidoId) {
                        throw ConflictoException("CLAVE_REUTILIZADA", "Clave de ampliación usada para otro pedido.")
                    }
                    return@escribir pedidoPorId(pedidoId)
                }
            val actual = fila[Pedidos.estado]
            if (actual == EstadoPedido.PAGADO || actual == EstadoPedido.CANCELADO) {
                throw ConflictoException("PEDIDO_CERRADO", "No puedes añadir productos a un pedido pagado o cancelado.")
            }
            val ids = solicitud.items.map { it.platoId }.distinct()
            val platos = Platos.selectAll().where { Platos.id inList ids }.associateBy { it[Platos.id] }
            if (ids.any { id -> platos[id] == null || !platos.getValue(id)[Platos.activo] || platos.getValue(id)[Platos.agotado] }) {
                throw ConflictoException("PLATOS_NO_DISPONIBLES", "Uno o más platos ya no están disponibles. Actualiza la carta.")
            }
            // Se permiten extras únicamente en PENDIENTE o ENTREGADO (Servido).
            if (actual != EstadoPedido.PENDIENTE && actual != EstadoPedido.ENTREGADO) {
                throw ConflictoException(
                    "AMPLIACION_NO_PERMITIDA",
                    "Solo puedes añadir productos a pedidos pendientes o servidos."
                )
            }
            // Las líneas ya servidas NO se vuelven a entregar cuando hay más productos.
            inicializarEstados(pedidoId, servidoPorDefecto = actual == EstadoPedido.ENTREGADO)
            val numeroNuevaRonda = AmpliacionesPedido.selectAll()
                .where { AmpliacionesPedido.pedidoId eq pedidoId }.count().toInt() + 2
            val actualCantidad = PedidoItems.selectAll().where { PedidoItems.pedidoId eq pedidoId }.count()
            if (actualCantidad + solicitud.items.size > MAX_LINEAS) {
                throw ConflictoException("DEMASIADAS_LINEAS", "El pedido supera las $MAX_LINEAS líneas.")
            }
            val extra = solicitud.items.sumOf { linea -> platos.getValue(linea.platoId)[Platos.precioCentimos] * linea.cantidad }
            val ahora = reloj.millis()
            // El UUID se almacena dentro de la misma transacción que las nuevas líneas.
            AmpliacionesPedido.insert {
                it[AmpliacionesPedido.clave] = solicitud.claveOperacion
                it[AmpliacionesPedido.pedidoId] = pedidoId
                it[AmpliacionesPedido.creadoEn] = ahora
            }
            solicitud.items.forEach { linea ->
                val plato = platos.getValue(linea.platoId)
                val itemId = PedidoItems.insert {
                    it[PedidoItems.pedidoId] = pedidoId
                    it[PedidoItems.platoId] = linea.platoId
                    it[PedidoItems.nombrePlato] = plato[Platos.nombre]
                    it[PedidoItems.precioUnitarioCentimos] = plato[Platos.precioCentimos]
                    it[PedidoItems.cantidad] = linea.cantidad
                    it[PedidoItems.indicaciones] = linea.indicaciones.trim()
                } get PedidoItems.id
                EstadosLineasPedido.insert {
                    it[EstadosLineasPedido.itemId] = itemId
                    it[EstadosLineasPedido.servido] = false
                }
                RondasLineasPedido.insert {
                    it[RondasLineasPedido.itemId] = itemId
                    it[RondasLineasPedido.ronda] = numeroNuevaRonda
                }
            }
            Pedidos.update({ Pedidos.id eq pedidoId }) {
                it[Pedidos.estado] = EstadoPedido.PENDIENTE
                it[Pedidos.totalCentimos] = Math.addExact(fila[Pedidos.totalCentimos], extra)
                it[Pedidos.actualizadoEn] = ahora
            }
            pedidoPorId(pedidoId)
        }
    }

    /** Asigna estado a líneas previas a esta mejora, sin modificar las tablas existentes. */
    private fun inicializarEstados(pedidoId: Long, servidoPorDefecto: Boolean) {
        val itemIds = PedidoItems.selectAll().where { PedidoItems.pedidoId eq pedidoId }
            .map { it[PedidoItems.id] }
        if (itemIds.isEmpty()) return
        val registrados = EstadosLineasPedido.selectAll()
            .where { EstadosLineasPedido.itemId inList itemIds }
            .map { it[EstadosLineasPedido.itemId] }.toSet()
        itemIds.filterNot { it in registrados }.forEach { id ->
            EstadosLineasPedido.insert {
                it[EstadosLineasPedido.itemId] = id
                it[EstadosLineasPedido.servido] = servidoPorDefecto
            }
        }
    }

    private fun buscarPorClavePrivada(clave: String): ResultRow {
        if (!esUuid(clave)) throw NoEncontradoException("No existe el pedido.")
        return Pedidos.selectAll().where { Pedidos.claveIdempotencia eq clave }.singleOrNull()
            ?: throw NoEncontradoException("No existe el pedido.")
    }

    /** Consulta pública limitada: solo la tablet que conserva el UUID privado puede leer el estado. */
    suspend fun consultarEstado(clave: String): EstadoPedidoPublicoDto = bd.leer {
        if (!esUuid(clave)) throw NoEncontradoException("No existe el pedido.")
        val fila = Pedidos.selectAll().where { Pedidos.claveIdempotencia eq clave }.singleOrNull()
            ?: throw NoEncontradoException("No existe el pedido.")
        EstadoPedidoPublicoDto(fila[Pedidos.id], fila[Pedidos.estado])
    }

    /** Comandas para Administración, de la más antigua a la más reciente (FIFO). */
    suspend fun listar(estado: EstadoPedido?): List<PedidoDto> = bd.leer {
        val consulta = if (estado != null) {
            Pedidos.selectAll().where { Pedidos.estado eq estado }
        } else {
            Pedidos.selectAll()
        }
        aPedidosDto(consulta.orderBy(Pedidos.creadoEn, SortOrder.ASC).toList())
    }

    suspend fun cambiarEstado(pedidoId: Long, nuevo: EstadoPedido): PedidoDto = bd.escribir {
        val fila = Pedidos.selectAll().where { Pedidos.id eq pedidoId }.singleOrNull()
            ?: throw NoEncontradoException("No existe el pedido $pedidoId.")
        val actual = fila[Pedidos.estado]
        if (actual == nuevo) return@escribir aPedidoDto(fila)

        if (nuevo !in transicionesPermitidas.getValue(actual)) {
            throw ConflictoException(
                codigo = "TRANSICION_INVALIDA",
                mensaje = "Un pedido en estado $actual no puede pasar a $nuevo.",
            )
        }
        if (nuevo == EstadoPedido.ENTREGADO) {
            inicializarEstados(pedidoId, servidoPorDefecto = false)
            val lineas = PedidoItems.selectAll().where { PedidoItems.pedidoId eq pedidoId }.map { it[PedidoItems.id] }
            if (lineas.isNotEmpty()) EstadosLineasPedido.update({ EstadosLineasPedido.itemId inList lineas }) {
                it[EstadosLineasPedido.servido] = true
            }
        }
        Pedidos.update({ Pedidos.id eq pedidoId }) {
            it[estado] = nuevo
            it[actualizadoEn] = reloj.millis()
        }
        pedidoPorId(pedidoId)
    }

    private fun pedidoPorId(pedidoId: Long): PedidoDto =
        aPedidoDto(Pedidos.selectAll().where { Pedidos.id eq pedidoId }.single())

    private fun aPedidoDto(fila: ResultRow): PedidoDto = aPedidosDto(listOf(fila)).single()

    /**
     * Arma los pedidos con sus líneas usando dos consultas en total (pedidos + todas sus
     * líneas), en vez de una consulta adicional por cada pedido (problema N+1).
     */
    private fun aPedidosDto(filas: List<ResultRow>): List<PedidoDto> {
        if (filas.isEmpty()) return emptyList()

        val todasLasLineas = PedidoItems.selectAll()
            .where { PedidoItems.pedidoId inList filas.map { it[Pedidos.id] } }
            .orderBy(PedidoItems.id, SortOrder.ASC).toList()
        val rondasPorItem = if (todasLasLineas.isEmpty()) emptyMap() else
            RondasLineasPedido.selectAll()
                .where { RondasLineasPedido.itemId inList todasLasLineas.map { it[PedidoItems.id] } }
                .associate { it[RondasLineasPedido.itemId] to it[RondasLineasPedido.ronda] }
        val servidoPorItem = if (todasLasLineas.isEmpty()) emptyMap() else
            EstadosLineasPedido.selectAll()
                .where { EstadosLineasPedido.itemId inList todasLasLineas.map { it[PedidoItems.id] } }
                .associate { it[EstadosLineasPedido.itemId] to it[EstadosLineasPedido.servido] }
        val lineasPorPedido = todasLasLineas
            .groupBy(
                keySelector = { it[PedidoItems.pedidoId] },
                valueTransform = {
                    PedidoItemDto(
                        platoId = it[PedidoItems.platoId],
                        nombrePlato = it[PedidoItems.nombrePlato],
                        precioUnitarioCentimos = it[PedidoItems.precioUnitarioCentimos],
                        cantidad = it[PedidoItems.cantidad],
                        indicaciones = it[PedidoItems.indicaciones],
                        subtotalCentimos = it[PedidoItems.precioUnitarioCentimos] * it[PedidoItems.cantidad],
                        servido = servidoPorItem[it[PedidoItems.id]] ?: (filas.firstOrNull { fila ->
                            fila[Pedidos.id] == it[PedidoItems.pedidoId]
                        }?.get(Pedidos.estado) in listOf(EstadoPedido.ENTREGADO, EstadoPedido.PAGADO)),
                        ronda = rondasPorItem[it[PedidoItems.id]] ?: 1,
                    )
                },
            )

        return filas.map { fila ->
            PedidoDto(
                id = fila[Pedidos.id],
                mesa = fila[Pedidos.mesa],
                estado = fila[Pedidos.estado],
                totalCentimos = fila[Pedidos.totalCentimos],
                creadoEn = fila[Pedidos.creadoEn],
                actualizadoEn = fila[Pedidos.actualizadoEn],
                items = lineasPorPedido[fila[Pedidos.id]].orEmpty(),
            )
        }
    }

    private fun esUuid(texto: String): Boolean =
        texto.length == 36 && runCatching { UUID.fromString(texto) }.isSuccess

    private companion object {
        const val MAX_LINEAS = 50
        const val MAX_CANTIDAD = 20

        // Máquina de estados explícita: el flujo de cocina solo avanza, y cancelar deja de
        // ser posible una vez que el plato está listo.
        val transicionesPermitidas: Map<EstadoPedido, Set<EstadoPedido>> = mapOf(
            EstadoPedido.PENDIENTE to setOf(EstadoPedido.EN_PREPARACION, EstadoPedido.ENTREGADO, EstadoPedido.CANCELADO),
            EstadoPedido.EN_PREPARACION to setOf(EstadoPedido.LISTO, EstadoPedido.ENTREGADO, EstadoPedido.CANCELADO),
            EstadoPedido.LISTO to setOf(EstadoPedido.ENTREGADO),
            EstadoPedido.ENTREGADO to setOf(EstadoPedido.PAGADO),
            EstadoPedido.PAGADO to emptySet(),
            EstadoPedido.CANCELADO to emptySet(),
        )
    }
}
