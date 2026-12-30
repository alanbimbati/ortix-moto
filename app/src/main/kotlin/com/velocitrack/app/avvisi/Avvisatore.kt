package com.velocitrack.app.avvisi

/** Che cosa mostrare nella fascia: il pericolo più vicino davanti e quanto manca. */
data class AvvisoVivo(val pericolo: Pericolo, val distanzaM: Int)

/** Esito di un passo: la fascia da mostrare (o niente) e se è il momento di suonare. */
data class Passo(val vivo: AvvisoVivo?, val suona: Boolean)

/**
 * Decide quando avvisare. Regole, tutte provate in AvvisatoreTest:
 * - conta solo ciò che sta entro [distanzaM] ed è davanti (entro [CONO] gradi dalla direzione di marcia);
 * - sotto [VELOCITA_MINIMA] km/h non si avvisa: fermi o a piedi non serve, e la direzione non è affidabile;
 * - ogni pericolo suona una volta sola per passaggio; torna a poter suonare quando ci si è allontanati;
 * - la propria segnalazione appena fatta tace finché non ci si è allontanati;
 * - la fascia resta finché il pericolo è davanti e sparisce appena lo si è superato.
 */
class Avvisatore {
    private val suonati = HashSet<String>()
    private val appenaSegnalati = HashSet<String>()

    /** Chi ha appena segnalato un posto di controllo è lì: non lo si avvisa finché non si è allontanato. */
    fun appenaSegnalato(id: String) { appenaSegnalati += id }

    fun passo(lat: Double, lon: Double, rottaGradi: Double?, kmh: Float, distanzaM: Int, pericoli: Collection<Pericolo>): Passo {
        // Chi si è allontanato può suonare di nuovo al prossimo passaggio.
        if (suonati.isNotEmpty()) {
            val vicini = pericoli.filter { it.id in suonati && Geo.distanzaM(lat, lon, it.lat, it.lon) <= distanzaM * 2.0 + 200 }.map { it.id }.toSet()
            suonati.retainAll(vicini)
        }
        if (appenaSegnalati.isNotEmpty()) {
            appenaSegnalati.retainAll(pericoli.filter { Geo.distanzaM(lat, lon, it.lat, it.lon) <= distanzaM * 2.0 + 200 }.map { it.id }.toSet())
        }
        if (rottaGradi == null || kmh < VELOCITA_MINIMA) return Passo(null, false)
        var scelto: Pericolo? = null
        var minima = Double.MAX_VALUE
        for (p in pericoli) {
            val d = Geo.distanzaM(lat, lon, p.lat, p.lon)
            if (d > distanzaM || d >= minima || p.id in appenaSegnalati) continue
            // Molto vicino la direzione verso il punto cambia in fretta: lì basta la distanza.
            if (d > 40 && Geo.scarto(rottaGradi, Geo.rottaGradi(lat, lon, p.lat, p.lon)) > CONO) continue
            scelto = p; minima = d
        }
        val p = scelto ?: return Passo(null, false)
        return Passo(AvvisoVivo(p, minima.toInt()), suonati.add(p.id))
    }

    fun azzera() { suonati.clear(); appenaSegnalati.clear() }

    companion object {
        const val CONO = 50.0
        const val VELOCITA_MINIMA = 15f
        val DISTANZE = listOf(300, 500, 1000)
        const val DISTANZA_PREDEFINITA = 500
    }
}
