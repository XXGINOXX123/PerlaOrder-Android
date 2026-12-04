package com.ejemplo.perlaorder.data.network

import com.ejemplo.perlaorder.data.network.dto.*
import retrofit2.Response
import retrofit2.http.*

interface PerlaApiService {
    @GET("api/platos")                     // READ
    suspend fun obtenerPlatos(): Response<List<PlatoDto>>

    @POST("api/v1/auth/login")             // pedir el token
    suspend fun iniciarSesion(@Body credenciales: LoginRequest): Response<LoginResponse>

    @Multipart
    @POST("api/v1/imagenes")
    suspend fun subirFoto(
        @Header("Authorization") autorizacion: String,
        @Part foto: okhttp3.MultipartBody.Part
    ): Response<ImagenSubidaDto>

    @POST("api/v1/platos")                 // CREATE
    suspend fun crearPlato(@Header("Authorization") autorizacion: String, @Body plato: PlatoCrearRequest): Response<PlatoDto>

    @PUT("api/v1/platos/{id}")             // UPDATE
    suspend fun actualizarPlato(@Header("Authorization") autorizacion: String, @Path("id") id: Int, @Body plato: PlatoCrearRequest): Response<PlatoDto>

    @DELETE("api/v1/platos/{id}")          // DELETE (baja lógica)
    suspend fun darDeBajaPlato(@Header("Authorization") autorizacion: String, @Path("id") id: Int): Response<Unit>

    @POST("api/v1/pedidos")
    suspend fun registrarPedido(@Header("Authorization") autorizacion: String, @Body pedido: PedidoCrearDto): Response<PedidoDetalleDto>

    @GET("api/v1/pedidos/ticket/{clave}")
    suspend fun consultarTicket(@Path("clave") clave: String): Response<PedidoDetalleDto>

    @POST("api/v1/pedidos/{id}/ampliaciones")
    suspend fun ampliarPedido(@Header("Authorization") autorizacion: String, @Path("id") id: Long, @Body ampliacion: PedidoAmpliacionDto): Response<PedidoDetalleDto>

    // Solo personal autenticado: no exponer las comandas de otras mesas a los clientes.
    @GET("api/v1/pedidos")
    suspend fun listarPedidos(@Header("Authorization") autorizacion: String): Response<List<PedidoDetalleDto>>

    @PATCH("api/v1/pedidos/{id}/estado")
    suspend fun cambiarEstadoPedido(
        @Header("Authorization") autorizacion: String,
        @Path("id") id: Long,
        @Body cambio: CambiarEstadoPedidoDto
    ): Response<PedidoDetalleDto>

    @GET("api/v1/pedidos/estado/{clave}")
    suspend fun consultarEstadoPedido(@Path("clave") clave: String): Response<EstadoPedidoPublicoDto>

    @POST("api/comandas")                  // se integra en un sprint posterior
    suspend fun enviarComanda(@Body comanda: ComandaRequest): Response<Unit>
}