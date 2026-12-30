package com.velocitrack.app.avvisi

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/**
 * Un posto di controllo segnalato a mano. Sono segnalazioni di chi usa questa cartella, non dati in tempo
 * reale di altri utenti. Ogni segnalazione è un file: due dispositivi non scrivono mai lo stesso.
 */
data class Segnalazione(
    /** Anche nome del file, senza estensione: istante e quattro caratteri a caso. */
    val id: String,
    val lat: Double,
    val lon: Double,
    val creataMs: Long,
    val scadeMs: Long,
    /** Tolta a mano prima della scadenza: vale per tutti i dispositivi. */
    val tolta: Boolean = false,
) {
    fun attiva(adessoMs: Long) = !tolta && adessoMs < scadeMs

    companion object {
        const val SOTTOCARTELLA = "segnalazioni"
        const val ESTENSIONE = ".json"
        const val FORMATO = "ortix-moto-segnalazione"
        const val VERSIONE = 1
        const val TIPO = "posto_di_controllo"
        const val DURATA_MS = 2 * 60 * 60 * 1000L
        /** Dopo la scadenza il file resta ancora un po', così un «tolta» arriva a tutti prima di sparire. */
        const val PULIZIA_MS = 60 * 60 * 1000L
        private val ID = Regex("^\\d{10,17}-[a-z0-9]{4}$")
        private val json = Json { ignoreUnknownKeys = true }

        fun idValido(id: String) = ID.matches(id)

        fun nuova(lat: Double, lon: Double, adessoMs: Long, caso: String): Segnalazione =
            Segnalazione("$adessoMs-$caso", lat, lon, adessoMs, adessoMs + DURATA_MS)

        fun scrivi(s: Segnalazione, scrittoDa: String): ByteArray = (
            json.encodeToString(
                JsonObject.serializer(),
                buildJsonObject {
                    put("formato", FORMATO)
                    put("versione", VERSIONE)
                    put("tipo", TIPO)
                    put("lat", s.lat)
                    put("lon", s.lon)
                    put("creata_ms", s.creataMs)
                    put("scade_ms", s.scadeMs)
                    put("tolta", s.tolta)
                    put("scritto_da", scrittoDa)
                },
            ) + "\n"
        ).toByteArray()

        fun leggi(id: String, contenuto: ByteArray): Segnalazione? = try {
            val o = json.parseToJsonElement(contenuto.toString(Charsets.UTF_8)) as JsonObject
            fun primitivo(nome: String) = o[nome] as? JsonPrimitive
            val versione = primitivo("versione")?.intOrNull
            val lat = primitivo("lat")?.doubleOrNull
            val lon = primitivo("lon")?.doubleOrNull
            val creata = primitivo("creata_ms")?.longOrNull
            val scade = primitivo("scade_ms")?.longOrNull
            if (!idValido(id) || primitivo("formato")?.content != FORMATO || versione == null || versione > VERSIONE ||
                lat == null || lon == null || creata == null || scade == null || lat !in -90.0..90.0 || lon !in -180.0..180.0
            ) null
            // Una scadenza più lunga del previsto (orologio sbagliato, file ritoccato) viene accorciata.
            else Segnalazione(id, lat, lon, creata, minOf(scade, creata + DURATA_MS), primitivo("tolta")?.booleanOrNull ?: false)
        } catch (e: Exception) {
            null
        }

        /**
         * Unisce telefono e cartella. Torna l'elenco da tenere, i file da scrivere e quelli da eliminare.
         * Una segnalazione tolta da una parte è tolta per tutti; scaduta da più di [PULIZIA_MS] sparisce.
         */
        fun unisci(telefono: List<Segnalazione>, cartella: List<Segnalazione>, adessoMs: Long): Unite {
            val nellaCartella = cartella.associateBy { it.id }
            val tutte = LinkedHashMap<String, Segnalazione>()
            for (s in telefono + cartella) {
                val gia = tutte[s.id]
                tutte[s.id] = if (gia == null) s else gia.copy(tolta = gia.tolta || s.tolta)
            }
            val tenute = ArrayList<Segnalazione>(); val daScrivere = ArrayList<Segnalazione>(); val daEliminare = ArrayList<String>()
            for (s in tutte.values) {
                // Anche una creata «nel futuro» da un orologio sbagliato finisce: conta la sua scadenza.
                if (adessoMs >= s.scadeMs + PULIZIA_MS) {
                    if (s.id in nellaCartella) daEliminare += s.id
                    continue
                }
                tenute += s
                if (nellaCartella[s.id] != s) daScrivere += s
            }
            return Unite(tenute.sortedByDescending { it.creataMs }, daScrivere, daEliminare)
        }
    }

    data class Unite(val tenute: List<Segnalazione>, val daScrivere: List<Segnalazione>, val daEliminare: List<String>)
}
