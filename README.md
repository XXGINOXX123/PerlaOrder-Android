# PerlaOrder — Sistema POS & Carta Digital en Tablet (Offline-First)

![Kotlin](https://img.shields.io/badge/Kotlin-2.0+-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)
![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?style=for-the-badge&logo=jetpackcompose&logoColor=white)
![Architecture](https://img.shields.io/badge/Arquitectura-MVVM%20%2B%20UDF-success?style=for-the-badge)
![Room](https://img.shields.io/badge/SQLite-Room%202.8-3DDC84?style=for-the-badge&logo=sqlite&logoColor=white)
![Retrofit](https://img.shields.io/badge/API%20REST-Retrofit%203%20%2B%20Ktor-FF6F00?style=for-the-badge)

**PerlaOrder** es una aplicación nativa para Android diseñada para tablets en orientación horizontal (`sensorLandscape`), creada para digitalizar el catálogo gastronómico y la operación en salón del restaurante **La Perla del Sabor**.

---

## Problema de Negocio y Solución de Ingeniería

Los restaurantes MYPE con alta rotación en horarios punta enfrentan pérdidas operativas por el uso de cartas físicas desactualizadas, errores en la toma manual de comandas y caídas frecuentes de la red Wi-Fi del local.

**Solución implementada:**
* **Arquitectura Offline-First (Prioridad Local):** La base de datos local SQLite (**Room**) actúa como fuente única de verdad (*Single Source of Truth*). La carta permanece 100% operativa en menos de 3 segundos aun sin conexión al servidor.
* **Sincronización e Integración REST:** Consumo y operaciones CRUD conectadas a un backend local en **Ktor** mediante **Retrofit + OkHttp**, con tiempos de espera controlados (5 s) y manejo reactivo de estados de carga y errores de red.
* **Precisión Financiera:** Almacenamiento de importes en céntimos (`Long`) para eliminar errores de redondeo de punto flotante (`Double`) en el cálculo de pedidos.
* **Accesibilidad y Ergonomía en Mesa:** Cumplimiento de contraste **WCAG 2.1 AA**, tipografía mínima de `18sp`, áreas táctiles de `48x48dp` y redundancia textual (`AGOTADO`) para no depender exclusivamente del color.

---

## Arquitectura del Sistema (MVVM + Flujo Unidireccional)

```mermaid
graph TD
    UI["Capa UI (Jetpack Compose)<br/>MainActivity · MenuScreen"] -->|Eventos de usuario| VM["Capa ViewModel<br/>MenuViewModel · StateFlow#lt;MenuUiState#gt;"]
    VM -->|Estado observable| UI
    VM -->|Funciones suspend / Flow| REPO["Capa Repository<br/>MenuRepository (Fuente única de acceso)"]
    REPO -->|SQL parametrizado / Flow| ROOM["Datos Locales (Room SQLite)<br/>AppDatabase · PlatoDao · PedidoDao"]
    REPO -->|"HTTP REST JSON (Timeout 5s)"| RETROFIT["Datos Remotos (Retrofit + OkHttp)<br/>PerlaApiService · RetrofitClient"]
    RETROFIT <-->|LAN Local| KTOR["Servidor Backend REST<br/>Ktor 3 (Netty) + Exposed"]
```


## Funcionamiento del sistema

La aplicación cuenta con **tres vistas** que comparten la información del servidor Ktor:

| Vista | Acceso y funciones |
| --- | --- |
| **Cliente** | Consulta la carta digital, categorías, precios, descripciones, disponibilidad y fotografías. No crea ni modifica pedidos. |
| **Mesero** | Inicia sesión como personal autorizado, selecciona la mesa, arma y confirma comandas, añade productos al mismo pedido, distingue productos servidos y pendientes, y registra la entrega y el pago. |
| **Administración** | Gestiona la carta (crear, editar, **subir o quitar fotografías desde la tablet**, marcar agotados y dar de baja platos) y consulta pedidos por estado. |

### Flujo de atención

1. El **cliente** consulta la carta y solicita los platos al mesero.
2. El **mesero** entra a su vista, inicia sesión, pulsa **Tomar pedido**, selecciona los platos y abre **Mi pedido**.
3. Indica el **número de mesa** y confirma. Ktor valida disponibilidad y precios, registra la comanda en SQLite y devuelve el número de pedido.
4. La comanda aparece en **Mesero → Pedidos**, con filtros **Todos / Pendientes / Servidos / Pagados** y prioridad para los pedidos más antiguos.
5. Si solicitan algo más, el mesero usa **Agregar productos al pedido #N**. Los adicionales mantienen el mismo número y actualizan el total; los productos ya servidos no se vuelven a marcar como pendientes.
6. El mesero registra **Servido** cuando entrega los productos pendientes y **Pago completado** después de confirmar el cobro. Los pedidos pagados permanecen en el historial de Administración.

El servidor protege las operaciones de registro y ampliación de pedidos mediante una sesión del personal. **Pago completado no realiza un cobro electrónico**: registra que el restaurante recibió el pago.

## Requisitos

- **Android Studio** con el SDK configurado y un emulador Android (preferentemente una tablet en horizontal).
- **JDK 17 o superior** y Gradle Wrapper incluido en el repositorio (`gradlew.bat`).
- Windows con PowerShell para los comandos siguientes. En otros sistemas, utilizar `./gradlew` en lugar de `gradlew.bat`.
- Para subir fotografías nuevas es necesario que **Ktor esté encendido** y que la tablet tenga acceso al servidor local. Se admiten imágenes **JPG, PNG o WebP de hasta 5 MB**. Las fotografías del catálogo de demostración ya están incluidas en Android.

## Cómo iniciar PerlaOrder en Windows

Abrir **dos terminales PowerShell**, una para el servidor y otra para Android. Los comandos se ejecutan desde la raíz del repositorio, salvo donde se indique lo contrario.

### 1. Encender el servidor Ktor (terminal 1)

```powershell
cd "C:\ruta\a\PerlaOrder-Android\perlaorder-server"
.\gradlew.bat run
```

Dejar esa terminal abierta mientras se utiliza la aplicación. Verificar el servidor desde la **PC** en `http://localhost:8080/health`. Debe responder con `"estado":"ok"`.

- La base de datos del servidor se guarda, por defecto, en `perlaorder-server/data/perlaorder.db` (SQLite).
- En una **base nueva**, se inicializan el usuario administrador y los platos de demostración disponibles en la semilla del proyecto.
- Si `PERLA_ADMIN_PASSWORD` no está definida, la contraseña inicial se imprime **una sola vez** al crear el administrador. Los arranques posteriores **no** regeneran su contraseña.
- Opcionalmente, **antes de arrancar una base nueva**, puede definirse una contraseña inicial propia en la misma terminal:

```powershell
$env:PERLA_ADMIN_USER = "admin"
$env:PERLA_ADMIN_PASSWORD = "CAMBIA_ESTA_CLAVE_POR_UNA_SEGURA"
.\gradlew.bat run
```

> No subir contraseñas, archivos de base de datos ni archivos `.env` al repositorio. La contraseña configurada arriba es solo un marcador de ejemplo.

### 2. Ejecutar Android (terminal 2)

```powershell
cd "C:\ruta\a\PerlaOrder-Android"
.\gradlew.bat :app:assembleDebug
.\gradlew.bat :app:installDebug
```

Abrir PerlaOrder desde el emulador. También se puede seleccionar la configuración **app** y pulsar **Run ▶** en Android Studio. `assembleDebug` solo compila: para actualizar la aplicación instalada hace falta **Run** o `installDebug`.

En el emulador, Android se conecta a Ktor mediante `http://10.0.2.2:8080/` (dirección de la PC anfitriona vista desde el emulador). Para una tablet física en la misma red local debe configurarse la **IP LAN de la PC** en el cliente y comprobar los permisos del firewall; `localhost` y `10.0.2.2` no equivalen a esa dirección desde un dispositivo físico.

### 3. Actualizar la carta y probar el flujo

1. Abrir **Cliente** y revisar la carta por categorías.
2. Entrar a **Mesero**, autenticarse con una cuenta autorizada y pulsar **Tomar pedido**.
3. Añadir productos, abrir **Mi pedido**, elegir la mesa y confirmar.
4. Consultar la comanda en la lista de Mesero; marcar los productos como **Servidos**, añadir un extra si se solicita y registrar **Pago completado**.
5. En **Administración** comprobar que el pedido sigue disponible para consulta en los filtros correspondientes.

## Fotografías de platos y catálogo de demostración

### Subir una fotografía desde Administración

1. Iniciar el servidor Ktor y abrir PerlaOrder en la tablet o el emulador.
2. Ingresar a **Administración** con una cuenta autorizada.
3. En **Nuevo plato** o **Editar plato**, seleccionar **Seleccionar fotografía** (o **Cambiar fotografía**) y elegir un archivo de la galería o del selector de archivos de Android.
4. Comprobar la vista previa y pulsar **Guardar plato** o **Guardar cambios**.
5. La app envía el archivo a Ktor mediante `POST /api/v1/imagenes` (requiere rol `ADMIN`). Ktor comprueba el formato y el tamaño, lo guarda en `perlaorder-server/data/imagenes/` y devuelve una ruta como `/api/v1/imagenes/<archivo>.jpg`.
6. Al guardar el plato, SQLite registra **la ruta de la fotografía** en la columna `imagen_url`, no los bytes de la imagen. Cliente y Mesero pueden verla después de **Actualizar carta**.

Se admiten **JPG, PNG y WebP**, con tamaño máximo de **5 MB**. Para dejar un plato sin foto, utilizar **Quitar fotografía** en Editar plato. Si no tiene foto o el servidor no puede cargarla, se mostrará el ícono alternativo.

### ¿Dónde quedan guardadas las fotos?

```text
PerlaOrder-Android/
├── app/src/main/res/drawable-nodpi/    # 18 imágenes locales de demostración
└── perlaorder-server/data/
    ├── perlaorder.db                    # Datos de platos y ruta de sus fotografías
    └── imagenes/                        # Fotografías subidas por Administración
```

- **Carta inicial:** los 18 productos de demostración se crean desde la semilla del servidor, y sus imágenes locales forman parte de la aplicación Android. Un compañero que clone el proyecto y compile la app recibirá esos recursos.
- **Fotografías nuevas:** se guardan en el disco del servidor Ktor; **no se suben automáticamente a GitHub**. Para migrarlas a otro equipo hay que conservar tanto `perlaorder.db` como la carpeta `data/imagenes/`, o volver a cargar las fotos en ese servidor.
- **Sin conexión:** la carta guardada en Room y las fotos locales de demostración pueden mostrarse sin Internet. Las fotos nuevas alojadas en Ktor requieren acceso al servidor del restaurante para descargarse; no dependen de Wikimedia ni de servicios externos.
- **Respaldo:** realizar copias de `perlaorder-server/data/perlaorder.db` y `perlaorder-server/data/imagenes/` con Ktor detenido. No incluir contraseñas, bases de datos de producción ni fotografías privadas en commits.

## Pruebas y solución de problemas

```powershell
# Desde la carpeta perlaorder-server:
.\gradlew.bat test

# Desde la raíz de PerlaOrder-Android:
.\gradlew.bat :app:assembleDebug
```

- **Android no conecta:** comprobar que Ktor esté ejecutándose, que `/health` responda y que el emulador use `10.0.2.2:8080`.
- **La carta no refleja cambios:** pulsar **Actualizar carta** con el servidor en ejecución.
- **No se ven las fotos subidas:** comprobar que Ktor esté encendido, que la tablet acceda a `http://10.0.2.2:8080/` desde el emulador (o a la IP local de la PC desde una tablet física), que exista el archivo en `data/imagenes/` y pulsar **Actualizar carta**.
- **No se puede ingresar como personal:** utilizar la contraseña creada en el primer arranque; reiniciar Ktor no recupera ni cambia automáticamente una contraseña existente.
- **No aparece una modificación en Android:** volver a ejecutar **Run** o `:app:installDebug`.
- **Archivo en `build/generated/`:** no editarlo; es código generado automáticamente por Gradle/KSP/Room.

## Organización del repositorio

- `app/`: aplicación Android con Jetpack Compose, ViewModel, Room y Retrofit.
- `perlaorder-server/`: API REST Ktor, autenticación, SQLite y recepción de fotografías en `data/imagenes/`.
- `docs/`: documentación técnica y referencias del catálogo.
- `gradle/` y `gradlew.bat`: configuración y wrapper de Gradle.

> **Nota sobre los datos:** la carta se puede consultar desde la copia local de Room si el servidor está temporalmente desconectado. Para **crear, ampliar, atender o cerrar pedidos** es necesario disponer de conexión con Ktor.
