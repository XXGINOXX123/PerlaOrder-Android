# Carta demo de PerlaOrder con imágenes

Esta carta es de **demostración académica**. Los precios nuevos son sugeridos, no son precios oficiales del restaurante.
La versión original de 7 platos mantiene sus precios y descripciones. Se añaden 11 platos nuevos.
Las fotografías se consultan desde **Wikimedia Commons** (no se almacena el archivo de imagen en SQLite).

| Categoría | Plato | Precio demo | URL directa para la app | Fuente y licencia |
|---|---|---:|---|---|
| Entradas | Papa rellena | S/ 8.00 | `https://commons.wikimedia.org/wiki/Special:FilePath/Papa_rellena_Queirolo.jpg?width=640` | [Archivo de Wikimedia Commons](https://commons.wikimedia.org/wiki/File:Papa_rellena_Queirolo.jpg) |
| Entradas | Causa limeña | S/ 12.00 | `https://commons.wikimedia.org/wiki/Special:FilePath/Causa_lime%C3%B1a_2023.jpg?width=640` | [Archivo de Wikimedia Commons](https://commons.wikimedia.org/wiki/File:Causa_lime%C3%B1a_2023.jpg) |
| Fondos | Lomo saltado | S/ 28.00 | `https://commons.wikimedia.org/wiki/Special:FilePath/Lomo_saltado%2C_a_Peruvian_dish.jpg?width=640` | [Archivo de Wikimedia Commons](https://commons.wikimedia.org/wiki/File:Lomo_saltado%2C_a_Peruvian_dish.jpg) |
| Fondos | Ají de gallina | S/ 22.00 | `https://commons.wikimedia.org/wiki/Special:FilePath/Aj%C3%AD_de_gallina.jpg?width=640` | [Archivo de Wikimedia Commons](https://commons.wikimedia.org/wiki/File:Aj%C3%AD_de_gallina.jpg) |
| Fondos | Arroz con pollo | S/ 36.00 | `https://commons.wikimedia.org/wiki/Special:FilePath/Arroz_con_pollo_peruano.jpg?width=640` | [Archivo de Wikimedia Commons](https://commons.wikimedia.org/wiki/File:Arroz_con_pollo_peruano.jpg) |
| Bebidas | Chicha morada | S/ 6.00 | `https://commons.wikimedia.org/wiki/Special:FilePath/Chicha_morada.jpg?width=640` | [Archivo de Wikimedia Commons](https://commons.wikimedia.org/wiki/File:Chicha_morada.jpg) |
| Bebidas | Limonada | S/ 12.00 | `https://commons.wikimedia.org/wiki/Special:FilePath/Limonada.jpg?width=640` | [Archivo de Wikimedia Commons](https://commons.wikimedia.org/wiki/File:Limonada.jpg) |
| Entradas | Papa a la huancaína | S/ 14.00 | `https://commons.wikimedia.org/wiki/Special:FilePath/Papa_a_la_huancaina.jpg?width=640` | [Archivo de Wikimedia Commons](https://commons.wikimedia.org/wiki/File:Papa_a_la_huancaina.jpg) |
| Entradas | Ceviche clásico | S/ 29.00 | `https://commons.wikimedia.org/wiki/Special:FilePath/Ceviche_cl%C3%A1sico.jpg?width=640` | [Archivo de Wikimedia Commons](https://commons.wikimedia.org/wiki/File:Ceviche_cl%C3%A1sico.jpg) |
| Entradas | Anticuchos | S/ 22.00 | `https://commons.wikimedia.org/wiki/Special:FilePath/Anticuchos_peruanos.jpg?width=640` | [Archivo de Wikimedia Commons](https://commons.wikimedia.org/wiki/File:Anticuchos_peruanos.jpg) |
| Entradas | Ocopa arequipeña | S/ 16.00 | `https://commons.wikimedia.org/wiki/Special:FilePath/Ocopa_%28Peru%29.JPG?width=640` | [Archivo de Wikimedia Commons](https://commons.wikimedia.org/wiki/File:Ocopa_%28Peru%29.JPG) |
| Fondos | Pollo a la brasa | S/ 26.00 | `https://commons.wikimedia.org/wiki/Special:FilePath/Un_cuarto_de_Pollo_a_la_Brasa.JPG?width=640` | [Archivo de Wikimedia Commons](https://commons.wikimedia.org/wiki/File:Un_cuarto_de_Pollo_a_la_Brasa.JPG) |
| Fondos | Arroz chaufa | S/ 25.00 | `https://commons.wikimedia.org/wiki/Special:FilePath/Arroz_chaufa.JPG?width=640` | [Archivo de Wikimedia Commons](https://commons.wikimedia.org/wiki/File:Arroz_chaufa.JPG) |
| Fondos | Tallarines verdes | S/ 24.00 | `https://commons.wikimedia.org/wiki/Special:FilePath/Tallarines_verdes.jpg?width=640` | [Archivo de Wikimedia Commons](https://commons.wikimedia.org/wiki/File:Tallarines_verdes.jpg) |
| Bebidas | Refresco de maracuyá | S/ 8.00 | `https://commons.wikimedia.org/wiki/Special:FilePath/Maracuy%C3%A1_%28jugo_de_fruta_tropical%29.jpg?width=640` | [Archivo de Wikimedia Commons](https://commons.wikimedia.org/wiki/File:Maracuy%C3%A1_%28jugo_de_fruta_tropical%29.jpg) |
| Bebidas | Emoliente | S/ 7.00 | `https://commons.wikimedia.org/wiki/Special:FilePath/Emol.jpg?width=640` | [Archivo de Wikimedia Commons](https://commons.wikimedia.org/wiki/File:Emol.jpg) |
| Bebidas | Inca Kola | S/ 7.00 | `https://commons.wikimedia.org/wiki/Special:FilePath/Inca_Kola.jpg?width=640` | [Archivo de Wikimedia Commons](https://commons.wikimedia.org/wiki/File:Inca_Kola.jpg) |
| Bebidas | Jugo de naranja | S/ 9.00 | `https://commons.wikimedia.org/wiki/Special:FilePath/Jugo_de_naranja_2.JPG?width=640` | [Archivo de Wikimedia Commons](https://commons.wikimedia.org/wiki/File:Jugo_de_naranja_2.JPG) |

## Comportamiento de la inicialización

- En una base nueva se crea la carta de ejemplo con 18 platos.
- En una base existente que aún no tenga aplicada esta mejora, se completa la URL **solo si estaba vacía** y se añaden los platos de ejemplo que falten por nombre.
- Se registra `version_carta_demo` para que el proceso no se repita: una foto retirada por el administrador no volverá a aparecer en el siguiente reinicio.
- No se borran ni se modifican pedidos, usuarios, contraseñas, precios editados, disponibilidad ni bajas lógicas.
- Después de iniciar Ktor, usa «Actualizar carta» en Android para sincronizar las imágenes.
- Si Wikimedia Commons no responde o no hay conexión a internet, Coil muestra el ícono de imagen. La foto depende de la disponibilidad del sitio tercero.
- Cada imagen tiene sus propias condiciones de licencia: **revisar autor y licencia en el enlace de origen** y proporcionar atribución antes de publicar la app o reutilizar las fotografías comercialmente.

## Arranque

En la raíz `perlaorder-server`: `./gradlew.bat test` y `./gradlew.bat run` (en PowerShell, `\.\gradlew.bat`).
Al iniciar, la consola escribe `Carta de ejemplo preparada` si se aplicó por primera vez.
En Android, pulsa «Actualizar carta» y verifica Entradas, Fondos y Bebidas.
