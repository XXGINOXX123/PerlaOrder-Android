package com.ejemplo.perlaorder.view.menu

import com.ejemplo.perlaorder.R

/**
 * Fotografía ilustrativa incluida en la app para la carta inicial del restaurante.
 *
 * - La URL exacta de Semilla.kt usa el recurso local: evita el HTTP 403 de Wikimedia
 *   y se ve sin conexión a Internet.
 * - Una URL personalizada por Administración se carga normalmente con Coil;
 *   si la descarga falla, se usa la foto local como respaldo para los platos demo.
 * - Si Administración deja la URL vacía, se muestra el ícono genérico, no la foto demo.
 * - Los platos nuevos conservan las reglas normales de Coil/ícono.
 */
internal object FotosDemo {
    private data class FotoDemo(val urlInicial: String, val drawable: Int)

    private val fotos = mapOf(
        "Papa rellena" to FotoDemo("https://commons.wikimedia.org/wiki/Special:FilePath/Papa_rellena_Queirolo.jpg?width=640", R.drawable.demo_papa_rellena),
        "Causa limeña" to FotoDemo("https://commons.wikimedia.org/wiki/Special:FilePath/Causa_lime%C3%B1a_2023.jpg?width=640", R.drawable.demo_causa_limena),
        "Papa a la huancaína" to FotoDemo("https://commons.wikimedia.org/wiki/Special:FilePath/Papa_a_la_huancaina.jpg?width=640", R.drawable.demo_papa_huancaina),
        "Ceviche clásico" to FotoDemo("https://commons.wikimedia.org/wiki/Special:FilePath/Ceviche_cl%C3%A1sico.jpg?width=640", R.drawable.demo_ceviche_clasico),
        "Anticuchos" to FotoDemo("https://commons.wikimedia.org/wiki/Special:FilePath/Anticuchos_peruanos.jpg?width=640", R.drawable.demo_anticuchos),
        "Ocopa arequipeña" to FotoDemo("https://commons.wikimedia.org/wiki/Special:FilePath/Ocopa_%28Peru%29.JPG?width=640", R.drawable.demo_ocopa_arequipena),
        "Lomo saltado" to FotoDemo("https://commons.wikimedia.org/wiki/Special:FilePath/Lomo_saltado%2C_a_Peruvian_dish.jpg?width=640", R.drawable.demo_lomo_saltado),
        "Ají de gallina" to FotoDemo("https://commons.wikimedia.org/wiki/Special:FilePath/Aj%C3%AD_de_gallina.jpg?width=640", R.drawable.demo_aji_gallina),
        "Arroz con pollo" to FotoDemo("https://commons.wikimedia.org/wiki/Special:FilePath/Arroz_con_pollo_peruano.jpg?width=640", R.drawable.demo_arroz_pollo),
        "Pollo a la brasa" to FotoDemo("https://commons.wikimedia.org/wiki/Special:FilePath/Un_cuarto_de_Pollo_a_la_Brasa.JPG?width=640", R.drawable.demo_pollo_brasa),
        "Arroz chaufa" to FotoDemo("https://commons.wikimedia.org/wiki/Special:FilePath/Arroz_chaufa.JPG?width=640", R.drawable.demo_arroz_chaufa),
        "Tallarines verdes" to FotoDemo("https://commons.wikimedia.org/wiki/Special:FilePath/Tallarines_verdes.jpg?width=640", R.drawable.demo_tallarines_verdes),
        "Chicha morada" to FotoDemo("https://commons.wikimedia.org/wiki/Special:FilePath/Chicha_morada.jpg?width=640", R.drawable.demo_chicha_morada),
        "Limonada" to FotoDemo("https://commons.wikimedia.org/wiki/Special:FilePath/Limonada.jpg?width=640", R.drawable.demo_limonada),
        "Refresco de maracuyá" to FotoDemo("https://commons.wikimedia.org/wiki/Special:FilePath/Maracuy%C3%A1_%28jugo_de_fruta_tropical%29.jpg?width=640", R.drawable.demo_maracuya),
        "Emoliente" to FotoDemo("https://commons.wikimedia.org/wiki/Special:FilePath/Emol.jpg?width=640", R.drawable.demo_emoliente),
        "Inca Kola" to FotoDemo("https://commons.wikimedia.org/wiki/Special:FilePath/Inca_Kola.jpg?width=640", R.drawable.demo_inca_kola),
        "Jugo de naranja" to FotoDemo("https://commons.wikimedia.org/wiki/Special:FilePath/Jugo_de_naranja_2.JPG?width=640", R.drawable.demo_jugo_naranja),
    )

    fun fotoInicial(nombre: String, url: String?): Int? {
        val foto = fotos[nombre.trim()] ?: return null
        return foto.drawable.takeIf { url?.trim() == foto.urlInicial }
    }

    fun respaldoSiHayUrl(nombre: String, url: String?): Int? =
        if (url.isNullOrBlank()) null else fotos[nombre.trim()]?.drawable
}
