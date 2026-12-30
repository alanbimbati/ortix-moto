package com.velocitrack.app.parcheggio

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/**
 * Dove sta la moto. Ce n'è uno solo. «Tolto» è un dato come gli altri: così un dispositivo che ha ancora il
 * parcheggio vecchio non lo rimette in giro. Formato in docs/formato-dati.md.
 */
data class Parcheggio(
    val lat: Double,
    val lon: Double,
    /** Quando è stata parcheggiata. */
    val oraMs: Long,
    val precisioneM: Float? = null,
    val nota: String = "",
    /** Nome del file della foto accanto a `parcheggio.json`, o null. */
    val foto: String? = null,
    /** Ultimo cambio (salvataggio, nota, foto, tolto): fra due dispositivi vince il più recente. */
    val modificatoMs: Long = oraMs,
    val tolto: Boolean = false,
) {
    companion object {
        const val SOTTOCARTELLA = "parcheggio"
        const val FILE = "parcheggio.json"
        const val FORMATO = "ortix-moto-parcheggio"
        const val VERSIONE = 1
        const val NOTA_MASSIMA = 300
        private val FOTO = Regex("^foto-\\d{1,17}\\.jpg$")
        private val json = Json { ignoreUnknownKeys = true }

        fun nomeFoto(quandoMs: Long) = "foto-$quandoMs.jpg"
        fun fotoValida(nome: String) = FOTO.matches(nome)

        fun scrivi(p: Parcheggio, scrittoDa: String): ByteArray = (
            Json { prettyPrint = true }.encodeToString(
                JsonObject.serializer(),
                buildJsonObject {
                    put("formato", FORMATO)
                    put("versione", VERSIONE)
                    put("lat", p.lat)
                    put("lon", p.lon)
                    put("ora_ms", p.oraMs)
                    p.precisioneM?.takeIf { it.isFinite() }?.let { put("precisione_m", it) }
                    put("nota", p.nota.take(NOTA_MASSIMA))
                    p.foto?.let { put("foto", it) }
                    put("modificato_ms", p.modificatoMs)
                    put("tolto", p.tolto)
                    put("scritto_da", scrittoDa)
                },
            ) + "\n"
        ).toByteArray()

        /** Null se non è un file di parcheggio che questa versione sa leggere. */
        fun leggi(contenuto: ByteArray): Parcheggio? = try {
            val o = json.parseToJsonElement(contenuto.toString(Charsets.UTF_8)) as JsonObject
            fun primitivo(nome: String) = o[nome] as? JsonPrimitive
            val versione = primitivo("versione")?.intOrNull
            val lat = primitivo("lat")?.doubleOrNull
            val lon = primitivo("lon")?.doubleOrNull
            val ora = primitivo("ora_ms")?.longOrNull
            if (primitivo("formato")?.content != FORMATO || versione == null || versione > VERSIONE ||
                lat == null || lon == null || ora == null || lat !in -90.0..90.0 || lon !in -180.0..180.0
            ) null
            else Parcheggio(
                lat, lon, ora,
                precisioneM = primitivo("precisione_m")?.floatOrNull,
                nota = primitivo("nota")?.content.orEmpty().take(NOTA_MASSIMA),
                foto = primitivo("foto")?.content?.takeIf(::fotoValida),
                modificatoMs = primitivo("modificato_ms")?.longOrNull ?: ora,
                tolto = primitivo("tolto")?.booleanOrNull ?: false,
            )
        } catch (e: Exception) {
            null
        }

        /** Fra quello del telefono e quello della cartella vince il più recente; a parità resta quello del telefono. */
        fun piuRecente(telefono: Parcheggio?, cartella: Parcheggio?): Parcheggio? = when {
            telefono == null -> cartella
            cartella == null -> telefono
            cartella.modificatoMs > telefono.modificatoMs -> cartella
            else -> telefono
        }
    }
}
