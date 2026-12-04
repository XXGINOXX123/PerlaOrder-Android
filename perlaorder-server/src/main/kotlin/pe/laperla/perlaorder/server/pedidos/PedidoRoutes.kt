package pe.laperla.perlaorder.server.pedidos

import io.ktor.http.HttpStatusCode
import io.ktor.server.auth.authenticate
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.patch
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import pe.laperla.perlaorder.server.comun.ValidacionException
import pe.laperla.perlaorder.server.db.EstadoPedido
import pe.laperla.perlaorder.server.db.Rol
import pe.laperla.perlaorder.server.plugins.AUTH_PERSONAL
import pe.laperla.perlaorder.server.plugins.usuarioCon

fun Route.rutasDePedidos(pedidos: PedidoRepository) {
    route("/pedidos") {
        // No requiere sesión; la clave UUID aleatoria del pedido actúa como secreto de consulta.
        // Solo devuelve id y estado, nunca información de otras mesas.
        get("/estado/{clave}") {
            val clave = call.parameters["clave"].orEmpty()
            call.respond(pedidos.consultarEstado(clave))
        }

        // Token de lectura: UUID privado generado en la propia tablet de la mesa.
        get("/ticket/{clave}") {
            call.respond(pedidos.consultarTicket(call.parameters["clave"].orEmpty()))
        }
        authenticate(AUTH_PERSONAL) {
            // El comensal solo consulta la carta. El personal registra las comandas.
            post {
                call.usuarioCon(Rol.ADMIN, Rol.COLABORADOR)
                val resultado = pedidos.registrar(call.receive<PedidoCrearRequest>())
                call.respond(if (resultado.creado) HttpStatusCode.Created else HttpStatusCode.OK, resultado.pedido)
            }
            post("/{id}/ampliaciones") {
                call.usuarioCon(Rol.ADMIN, Rol.COLABORADOR)
                val pedidoId = call.parameters["id"]?.toLongOrNull()
                    ?: throw ValidacionException("id", "Pedido inválido.")
                call.respond(pedidos.ampliar(pedidoId, call.receive<PedidoAmpliacionRequest>(), autorizadoPersonal = true))
            }
            get {
                call.usuarioCon(Rol.ADMIN, Rol.COLABORADOR)
                val estado = call.request.queryParameters["estado"]?.let { texto ->
                    EstadoPedido.entries.firstOrNull { it.name == texto.uppercase() }
                        ?: throw ValidacionException("estado", "Estado de pedido desconocido: $texto.")
                }
                call.respond(pedidos.listar(estado))
            }
            patch("/{id}/estado") {
                call.usuarioCon(Rol.ADMIN, Rol.COLABORADOR)
                val pedidoId = call.parameters["id"]?.toLongOrNull()
                    ?: throw ValidacionException("id", "El identificador del pedido no es válido.")
                call.respond(pedidos.cambiarEstado(pedidoId, call.receive<EstadoPedidoRequest>().estado))
            }
        }
    }
}
