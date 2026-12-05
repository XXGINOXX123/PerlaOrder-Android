# Escribe las 3 versiones correctas del servidor (credenciales de admin y mesero).
# Ejecutar desde la carpeta perlaorder-server:
#   powershell -ExecutionPolicy Bypass -File .\aplicar-credenciales-servidor.ps1
$ErrorActionPreference = 'Stop'
$raiz = $PSScriptRoot
$paquete = Join-Path $raiz 'src\main\kotlin\pe\laperla\perlaorder\server'
if (-not (Test-Path -LiteralPath $paquete)) {
    Write-Host "No encuentro $paquete. Copia este script en la carpeta perlaorder-server y vuelve a ejecutarlo." -ForegroundColor Red
    exit 1
}
$respaldo = Join-Path $raiz ('respaldo_credenciales_' + (Get-Date -Format 'yyyyMMdd_HHmmss'))
New-Item -ItemType Directory -Path $respaldo | Out-Null
$utf8 = New-Object System.Text.UTF8Encoding($false)

function Escribir([string]$relativa, [string]$contenido) {
    $destino = Join-Path $paquete $relativa
    if (Test-Path -LiteralPath $destino) { Copy-Item -LiteralPath $destino -Destination $respaldo }
    $texto = $contenido -replace "`r?`n", "`r`n"
    [System.IO.File]::WriteAllText($destino, $texto, $utf8)
    Write-Host "  OK  $relativa"
}
Escribir 'db\Semilla.kt' @'
package pe.laperla.perlaorder.server.db

import at.favre.lib.crypto.bcrypt.BCrypt
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.neq
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import org.slf4j.LoggerFactory
import pe.laperla.perlaorder.server.auth.COSTO_BCRYPT
import pe.laperla.perlaorder.server.config.AdminInicial
import pe.laperla.perlaorder.server.config.MeseroInicial
import java.security.SecureRandom
import java.time.Clock
import java.util.UUID

/**
 * Carta de demostración del restaurante. Se aplica una sola vez por base de datos,
 * incluso si ya existían los siete platos anteriores, y conserva las ediciones del administrador.
 * No se toca pedidos, usuarios, contraseñas ni los indicadores de baja/disponibilidad.
 */
object Semilla {
    private val log = LoggerFactory.getLogger(Semilla::class.java)
    private const val LONGITUD_MINIMA_CONTRASENA = 8
    private const val LONGITUD_MAXIMA_USUARIO = 40

    private data class PlatoSemilla(
        val categoriaId: Int,
        val nombre: String,
        val descripcion: String,
        val ingredientes: String,
        val alergenos: String,
        val porcion: String,
        val precioCentimos: Long,
        val imagenUrl: String,
    )

    suspend fun aplicar(
        bd: BaseDeDatos,
        admin: AdminInicial,
        reloj: Clock,
        mesero: MeseroInicial? = null,
    ) = bd.escribir {
        val ahora = reloj.millis()

        if (Sincronizacion.selectAll().empty()) {
            Sincronizacion.insert {
                it[id] = 1
                it[servidorId] = UUID.randomUUID().toString()
                it[revision] = 1L
            }
        }

        if (Categorias.selectAll().empty()) {
            listOf(1 to "Entradas", 2 to "Fondos", 3 to "Bebidas").forEach { (idCategoria, nombreCategoria) ->
                Categorias.insert {
                    it[id] = idCategoria
                    it[nombre] = nombreCategoria
                    it[orden] = idCategoria
                    it[revision] = 1L
                }
            }
        }

        // El marcador evita que el siguiente reinicio restaure URLs que Administración
        // quitó deliberadamente o vuelva a agregar platos dados de baja.
        if (VersionCartaDemo.selectAll().empty()) {
            val existentes = Platos.selectAll().toList()
            val revisionActual = Sincronizacion.selectAll().where { Sincronizacion.id eq 1 }
                .single()[Sincronizacion.revision]
            val nuevaRevision = revisionActual + 1L
            var cambios = 0

            cartaInicial.forEach { plato ->
                val previo = existentes.firstOrNull { fila ->
                    fila[Platos.nombre].trim().equals(plato.nombre, ignoreCase = true)
                }
                if (previo == null) {
                    Platos.insert {
                        it[categoriaId] = plato.categoriaId
                        it[nombre] = plato.nombre
                        it[descripcion] = plato.descripcion
                        it[ingredientes] = plato.ingredientes
                        it[alergenos] = plato.alergenos
                        it[porcion] = plato.porcion
                        it[precioCentimos] = plato.precioCentimos
                        it[imagenUrl] = plato.imagenUrl
                        it[revision] = nuevaRevision
                        it[actualizadoEn] = ahora
                    }
                    cambios++
                } else if (previo[Platos.imagenUrl].isNullOrBlank()) {
                    // Completa solamente la foto que falta; mantiene precio, categoría,
                    // descripción y las opciones activo/agotado de los platos existentes.
                    Platos.update({ Platos.id eq previo[Platos.id] }) { fila ->
                        fila[imagenUrl] = plato.imagenUrl
                        fila[revision] = nuevaRevision
                        fila[actualizadoEn] = ahora
                    }
                    cambios++
                }
            }

            if (cambios > 0) {
                Sincronizacion.update({ Sincronizacion.id eq 1 }) {
                    it[revision] = nuevaRevision
                }
            }
            VersionCartaDemo.insert {
                it[id] = 1
                it[version] = 1
            }
            log.info("Carta de ejemplo preparada: {} altas o fotografías completadas", cambios)
        }

        // Migración v2: restaura SOLO la imagen ilustrativa de maracuyá que se
        // sustituyó durante las pruebas de enlaces externos. No toca los archivos
        // nuevos subidos a Ktor ni vuelve a aplicarse en los siguientes arranques.
        val versionDemo = VersionCartaDemo.selectAll().singleOrNull()
        if (versionDemo != null && versionDemo[VersionCartaDemo.version] < 2) {
            val fila = Platos.selectAll().firstOrNull {
                it[Platos.nombre].trim().equals("Refresco de maracuyá", ignoreCase = true)
            }
            val urlOriginal = cartaInicial.first { it.nombre == "Refresco de maracuyá" }.imagenUrl
            if (fila != null && fila[Platos.imagenUrl] != urlOriginal &&
                !fila[Platos.imagenUrl].orEmpty().startsWith("/api/v1/imagenes/")) {
                val revisionActual = Sincronizacion.selectAll().where { Sincronizacion.id eq 1 }
                    .single()[Sincronizacion.revision]
                val nuevaRevision = revisionActual + 1L
                Platos.update({ Platos.id eq fila[Platos.id] }) { registro ->
                    registro[imagenUrl] = urlOriginal
                    registro[revision] = nuevaRevision
                    registro[actualizadoEn] = ahora
                }
                Sincronizacion.update({ Sincronizacion.id eq 1 }) { it[revision] = nuevaRevision }
                log.info("Fotografía predeterminada de maracuyá restaurada (una sola vez)")
            }
            VersionCartaDemo.update({ VersionCartaDemo.id eq 1 }) { it[version] = 2 }
        }

        // Las variables de entorno son la fuente de verdad de las cuentas del personal:
        // si la contraseña está definida, se aplica en cada arranque (crea o restablece).
        val claveAdmin = admin.contrasena
        if (claveAdmin != null) {
            fijarCuenta(admin.usuario, claveAdmin, Rol.ADMIN)
        } else if (Usuarios.selectAll().where { Usuarios.rol eq Rol.ADMIN }.empty()) {
            val temporal = contrasenaAleatoria()
            // Única vez que una contraseña aparece en claro: es temporal y debe cambiarse.
            log.warn("Administrador inicial creado -> usuario: {}  contraseña temporal: {}", admin.usuario, temporal)
            fijarCuenta(admin.usuario, temporal, Rol.ADMIN)
        }

        mesero?.let { fijarCuenta(it.usuario, it.contrasena, Rol.COLABORADOR) }
    }

    /**
     * Crea la cuenta o, si ya existe, le asigna la nueva contraseña, la reactiva y limpia el
     * bloqueo por intentos fallidos (RN-07). Las demás cuentas del mismo rol se desactivan
     * en lugar de borrarse, porque historial_cambios las referencia (RN-06).
     */
    private fun fijarCuenta(nombre: String, contrasena: String, rolDeCuenta: Rol) {
        val usuarioNormalizado = nombre.trim().lowercase()
        require(usuarioNormalizado.isNotEmpty() && usuarioNormalizado.length <= LONGITUD_MAXIMA_USUARIO) {
            "El usuario $rolDeCuenta debe tener entre 1 y $LONGITUD_MAXIMA_USUARIO caracteres."
        }
        require(contrasena.length >= LONGITUD_MINIMA_CONTRASENA) {
            "La contraseña de '$usuarioNormalizado' debe tener al menos $LONGITUD_MINIMA_CONTRASENA caracteres."
        }
        val hash = BCrypt.withDefaults().hashToString(COSTO_BCRYPT, contrasena.toCharArray())

        val existente = Usuarios.selectAll().where { Usuarios.usuario eq usuarioNormalizado }.singleOrNull()
        if (existente == null) {
            Usuarios.insert {
                it[Usuarios.usuario] = usuarioNormalizado
                it[Usuarios.hashContrasena] = hash
                it[Usuarios.rol] = rolDeCuenta
            }
        } else {
            Usuarios.update({ Usuarios.id eq existente[Usuarios.id] }) {
                it[Usuarios.hashContrasena] = hash
                it[Usuarios.rol] = rolDeCuenta
                it[Usuarios.activo] = true
                it[Usuarios.intentosFallidos] = 0
                it[Usuarios.bloqueadoHasta] = null
            }
        }

        val desactivadas = Usuarios.update({
            (Usuarios.rol eq rolDeCuenta) and (Usuarios.usuario neq usuarioNormalizado) and (Usuarios.activo eq true)
        }) {
            it[Usuarios.activo] = false
        }
        if (desactivadas > 0) {
            log.warn("Se desactivaron {} cuenta(s) anteriores con rol {}.", desactivadas, rolDeCuenta)
        }
        log.info("Credenciales aplicadas -> usuario: {}  rol: {}", usuarioNormalizado, rolDeCuenta)
    }

    private fun contrasenaAleatoria(): String {
        val alfabeto = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnpqrstuvwxyz23456789"
        val azar = SecureRandom()
        return (1..14).map { alfabeto[azar.nextInt(alfabeto.length)] }.joinToString("")
    }

    // Imágenes reales de Wikimedia Commons; atribuciones en docs/Carta_Demo_Imagenes.md.
    // Precios ilustrativos: los originales se conservaron sin cambios.
    private val cartaInicial = listOf(
        PlatoSemilla(1, "Papa rellena", "Papa prensada rellena de carne, dorada al momento.", "Papa, carne molida, cebolla, huevo, aceituna", "Huevo", "Personal", 800L, "https://commons.wikimedia.org/wiki/Special:FilePath/Papa_rellena_Queirolo.jpg?width=640"),
        PlatoSemilla(1, "Causa limeña", "Causa de papa amarilla con pollo y palta.", "Papa amarilla, pollo, palta, mayonesa, limón", "Huevo", "Personal", 1200L, "https://commons.wikimedia.org/wiki/Special:FilePath/Causa_lime%C3%B1a_2023.jpg?width=640"),
        PlatoSemilla(2, "Lomo saltado", "Lomo fino salteado al wok con papas fritas y arroz.", "Lomo de res, cebolla, tomate, sillao, papa, arroz", "Soya", "Personal", 2800L, "https://commons.wikimedia.org/wiki/Special:FilePath/Lomo_saltado%2C_a_Peruvian_dish.jpg?width=640"),
        PlatoSemilla(2, "Ají de gallina", "Gallina deshilachada en crema de ají amarillo.", "Gallina, ají amarillo, pan, leche, pecanas, arroz", "Lácteos, gluten, frutos secos", "Personal", 2200L, "https://commons.wikimedia.org/wiki/Special:FilePath/Aj%C3%AD_de_gallina.jpg?width=640"),
        PlatoSemilla(2, "Arroz con pollo", "Arroz verde con culantro, pollo y salsa criolla.", "Arroz, pollo, culantro, arveja, zanahoria", "", "Para compartir", 3600L, "https://commons.wikimedia.org/wiki/Special:FilePath/Arroz_con_pollo_peruano.jpg?width=640"),
        PlatoSemilla(3, "Chicha morada", "Bebida de maíz morado preparada en casa.", "Maíz morado, piña, canela, limón", "", "Vaso 400 ml", 600L, "https://commons.wikimedia.org/wiki/Special:FilePath/Chicha_morada.jpg?width=640"),
        PlatoSemilla(3, "Limonada", "Limonada fresca del día.", "Limón, agua, azúcar", "", "Jarra 1 L", 1200L, "https://commons.wikimedia.org/wiki/Special:FilePath/Limonada.jpg?width=640"),
        PlatoSemilla(1, "Papa a la huancaína", "Papas sancochadas con crema de ají amarillo y queso.", "Papa, queso fresco, ají amarillo, leche, galletas", "Lácteos, gluten", "Porción", 1400L, "https://commons.wikimedia.org/wiki/Special:FilePath/Papa_a_la_huancaina.jpg?width=640"),
        PlatoSemilla(1, "Ceviche clásico", "Pescado fresco marinado con limón y cebolla.", "Pescado, limón, cebolla, ají, camote, choclo", "Pescado", "Personal", 2900L, "https://commons.wikimedia.org/wiki/Special:FilePath/Ceviche_cl%C3%A1sico.jpg?width=640"),
        PlatoSemilla(1, "Anticuchos", "Brochetas de corazón de res con papa y choclo.", "Corazón de res, ají panca, papa, choclo", "", "2 palitos", 2200L, "https://commons.wikimedia.org/wiki/Special:FilePath/Anticuchos_peruanos.jpg?width=640"),
        PlatoSemilla(1, "Ocopa arequipeña", "Papas con salsa de huacatay, maní y queso.", "Papa, huacatay, maní, queso fresco, ají", "Maní, lácteos", "Porción", 1600L, "https://commons.wikimedia.org/wiki/Special:FilePath/Ocopa_%28Peru%29.JPG?width=640"),
        PlatoSemilla(2, "Pollo a la brasa", "Cuarto de pollo asado con papas fritas y ensalada.", "Pollo, papa, lechuga, tomate, especias", "", "1/4 de pollo", 2600L, "https://commons.wikimedia.org/wiki/Special:FilePath/Un_cuarto_de_Pollo_a_la_Brasa.JPG?width=640"),
        PlatoSemilla(2, "Arroz chaufa", "Arroz salteado al estilo chifa con huevo y cebolla china.", "Arroz, huevo, pollo, sillao, cebolla china", "Huevo, soya", "Personal", 2500L, "https://commons.wikimedia.org/wiki/Special:FilePath/Arroz_chaufa.JPG?width=640"),
        PlatoSemilla(2, "Tallarines verdes", "Pasta con salsa de albahaca y espinaca, acompañada de papa.", "Fideos, albahaca, espinaca, queso, leche", "Gluten, lácteos", "Personal", 2400L, "https://commons.wikimedia.org/wiki/Special:FilePath/Tallarines_verdes.jpg?width=640"),
        PlatoSemilla(3, "Refresco de maracuyá", "Bebida refrescante de maracuyá.", "Maracuyá, agua, azúcar", "", "Vaso 400 ml", 800L, "https://commons.wikimedia.org/wiki/Special:FilePath/Maracuy%C3%A1_%28jugo_de_fruta_tropical%29.jpg?width=640"),
        PlatoSemilla(3, "Emoliente", "Infusión tradicional peruana con hierbas y limón.", "Cebada, linaza, hierbas, limón", "", "Vaso 400 ml", 700L, "https://commons.wikimedia.org/wiki/Special:FilePath/Emol.jpg?width=640"),
        PlatoSemilla(3, "Inca Kola", "Gaseosa amarilla peruana.", "Bebida gasificada", "", "Botella 500 ml", 700L, "https://commons.wikimedia.org/wiki/Special:FilePath/Inca_Kola.jpg?width=640"),
        PlatoSemilla(3, "Jugo de naranja", "Jugo natural de naranja recién exprimida.", "Naranja", "", "Vaso 400 ml", 900L, "https://commons.wikimedia.org/wiki/Special:FilePath/Jugo_de_naranja_2.JPG?width=640"),
    )
}
'@
Escribir 'config\AppConfig.kt' @'
package pe.laperla.perlaorder.server.config

import org.slf4j.LoggerFactory
import java.security.SecureRandom
import java.util.Base64
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours

/**
 * Configuración inmutable del servidor. Se construye una sola vez en el arranque y se
 * inyecta por parámetro: ninguna clase lee variables de entorno por su cuenta, de modo
 * que las pruebas pueden levantar el servidor con valores propios.
 */
data class AppConfig(
    val host: String,
    val puerto: Int,
    val rutaBaseDeDatos: String,
    val jwt: JwtConfig,
    val adminInicial: AdminInicial,
    val numeroDeMesas: Int,
    /** Cuenta del mesero (rol COLABORADOR); null si PERLA_MESERO_PASSWORD no está definida. */
    val meseroInicial: MeseroInicial? = null,
) {
    companion object {
        private val log = LoggerFactory.getLogger(AppConfig::class.java)
        private const val LONGITUD_MINIMA_SECRETO = 32

        fun desdeEntorno(env: Map<String, String> = System.getenv()): AppConfig {
            fun valor(clave: String): String? = env[clave]?.trim()?.takeIf { it.isNotEmpty() }

            val secreto = valor("PERLA_JWT_SECRET")?.also {
                require(it.length >= LONGITUD_MINIMA_SECRETO) {
                    "PERLA_JWT_SECRET debe tener al menos $LONGITUD_MINIMA_SECRETO caracteres."
                }
            } ?: secretoAleatorio().also {
                log.warn(
                    "PERLA_JWT_SECRET no está definido: se usa un secreto aleatorio. " +
                        "Las sesiones del personal se invalidarán al reiniciar el servidor."
                )
            }

            return AppConfig(
                host = valor("PERLA_HOST") ?: "0.0.0.0",
                puerto = valor("PERLA_PORT")?.toIntOrNull() ?: 8080,
                rutaBaseDeDatos = valor("PERLA_DB_PATH") ?: "data/perlaorder.db",
                jwt = JwtConfig(secreto = secreto),
                adminInicial = AdminInicial(
                    usuario = valor("PERLA_ADMIN_USER") ?: "admin",
                    contrasena = valor("PERLA_ADMIN_PASSWORD"),
                ),
                numeroDeMesas = valor("PERLA_MESAS")?.toIntOrNull()?.takeIf { it > 0 } ?: 20,
                meseroInicial = valor("PERLA_MESERO_PASSWORD")?.let { clave ->
                    MeseroInicial(usuario = valor("PERLA_MESERO_USER") ?: "mesero", contrasena = clave)
                },
            )
        }

        private fun secretoAleatorio(): String {
            val bytes = ByteArray(48).also { SecureRandom().nextBytes(it) }
            return Base64.getEncoder().encodeToString(bytes)
        }
    }
}

data class JwtConfig(
    val secreto: String,
    val emisor: String = "perlaorder-server",
    val audiencia: String = "perlaorder-app",
    /** Un turno de trabajo: el personal inicia sesión una vez por jornada. */
    val vigencia: Duration = 8.hours,
) {
    // Evita que el secreto termine en un log por un toString() accidental.
    override fun toString(): String = "JwtConfig(emisor=$emisor, audiencia=$audiencia, vigencia=$vigencia)"
}

data class AdminInicial(val usuario: String, val contrasena: String?) {
    override fun toString(): String = "AdminInicial(usuario=$usuario)"
}

data class MeseroInicial(val usuario: String, val contrasena: String) {
    override fun toString(): String = "MeseroInicial(usuario=$usuario)"
}
'@
Escribir 'Application.kt' @'
package pe.laperla.perlaorder.server

import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.ktor.server.plugins.calllogging.CallLogging
import io.ktor.server.response.respond
import io.ktor.server.routing.get
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.Serializable
import pe.laperla.perlaorder.server.auth.AuthService
import pe.laperla.perlaorder.server.auth.rutasDeAutenticacion
import pe.laperla.perlaorder.server.carta.CartaRepository
import pe.laperla.perlaorder.server.carta.ImagenesLocal
import java.nio.file.Paths
import pe.laperla.perlaorder.server.carta.rutaCatalogoDePlatos
import pe.laperla.perlaorder.server.carta.rutasDeCarta
import pe.laperla.perlaorder.server.config.AppConfig
import pe.laperla.perlaorder.server.db.BaseDeDatos
import pe.laperla.perlaorder.server.db.Semilla
import pe.laperla.perlaorder.server.pedidos.PedidoRepository
import pe.laperla.perlaorder.server.pedidos.rutasDePedidos
import pe.laperla.perlaorder.server.plugins.configurarManejoDeErrores
import pe.laperla.perlaorder.server.plugins.configurarSeguridad
import pe.laperla.perlaorder.server.plugins.configurarSerializacion
import java.time.Clock

@Serializable
data class EstadoServidor(val estado: String, val horaServidor: Long)

fun main() {
    val config = AppConfig.desdeEntorno()
    // Variable con tipo explícito: embeddedServer tiene una variante suspendida y otra no.
    val modulo: Application.() -> Unit = { modulo(config) }
    embeddedServer(Netty, port = config.puerto, host = config.host, module = modulo).start(wait = true)
}

/**
 * Raíz de composición del servidor, equivalente a PerlaOrderApp en la app: aquí se crean
 * las dependencias y se entregan por constructor. Sin contenedor de inyección: con este
 * tamaño, el cableado manual se lee de arriba abajo y falla en compilación, no en ejecución.
 *
 * [reloj] se inyecta para que las pruebas controlen el tiempo (bloqueo de cinco minutos).
 */
fun Application.modulo(config: AppConfig, reloj: Clock = Clock.systemUTC()) {
    val bd = BaseDeDatos.conectar(config.rutaBaseDeDatos)
    // Única espera bloqueante, y ocurre antes de aceptar tráfico.
    runBlocking { Semilla.aplicar(bd, config.adminInicial, reloj, config.meseroInicial) }

    val carta = CartaRepository(bd, reloj)
    val imagenes = ImagenesLocal(Paths.get(config.rutaBaseDeDatos).toAbsolutePath().parent.resolve("imagenes"))
    val pedidos = PedidoRepository(bd, reloj, config.numeroDeMesas)
    val auth = AuthService(bd, config.jwt, reloj)

    install(CallLogging)
    configurarSerializacion()
    configurarManejoDeErrores()
    configurarSeguridad(config.jwt)

    routing {
        // Sin autenticación: la app lo usa para saber si el servidor del local responde.
        get("/health") {
            call.respond(EstadoServidor(estado = "ok", horaServidor = reloj.millis()))
        }
        // Actividad 08: catálogo de platos para el cliente Retrofit de la app (GET /api/platos).
        route("/api") {
            rutaCatalogoDePlatos(carta)
        }
        // Prefijo versionado: un cambio incompatible irá en /api/v2 sin romper tablets
        // que aún no se actualizaron.
        route("/api/v1") {
            rutasDeAutenticacion(auth)
            rutasDeCarta(carta, imagenes)
            rutasDePedidos(pedidos)
        }
    }
}
'@

$duplicados = Get-ChildItem -LiteralPath $paquete -Recurse -Filter '*.kt' | Where-Object { $_.Name -match '\(\d+\)\.kt$' }
foreach ($d in $duplicados) {
    Move-Item -LiteralPath $d.FullName -Destination $respaldo
    Write-Host "  Duplicado movido al respaldo: $($d.Name)" -ForegroundColor Yellow
}
Write-Host ""
Write-Host "Listo. Archivos anteriores guardados en: $respaldo" -ForegroundColor Green
Write-Host "Ahora ejecuta: .\gradlew.bat run"
