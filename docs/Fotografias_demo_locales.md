# Fotografías de demostración de PerlaOrder

Las 18 fotografías ilustrativas de la carta inicial vienen incluidas en
`app/src/main/res/drawable-nodpi/demo_*.webp` para que sean visibles en el emulador
sin depender de los redireccionamientos de Wikimedia Commons (HTTP 403).

## Comportamiento

- **URL inicial de Semilla.kt:** se utiliza la imagen local incluida en la app.
  El enlace original permanece en la base de datos para no modificar datos previos.
- **URL distinta escrita por Administración:** Coil intenta descargar esa foto.
  Si falla, en los platos del catálogo inicial se muestra su imagen local.
- **URL vacía o NULL:** aparece el ícono de imagen predeterminado.
- **Platos nuevos:** se usa la URL indicada; si falta o no carga, el ícono de imagen.

Las imágenes locales son ilustraciones originales generadas para la demostración;
no son fotografías oficiales del restaurante ni fotografías tomadas de Wikimedia.
Se mantienen los 18 nombres, precios, categorías y las funciones existentes de
alta, edición, baja lógica y manejo de pedidos.

El parche no modifica `Semilla.kt`, Ktor ni la base de datos. No es necesario
reiniciar el servidor para instalar las fotos; basta recompilar e instalar Android.
