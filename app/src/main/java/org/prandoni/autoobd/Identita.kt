package org.prandoni.autoobd

import java.time.LocalDate

/** Che auto è: quello che dicono il telaio e le centraline, senza chiedere niente a internet. */
object Identita {
    private const val ANNI = "ABCDEFGHJKLMNPRSTVWXY"   // decima cifra del telaio, A = 2010

    /** "Golf 7", anno modello e fabbrica. Nelle VW europee il telaio non dice motore, cambio né allestimento. */
    fun daTelaio(vin: String): List<Pair<String, String>> {
        if (vin.length != 17 || !vin.startsWith("WVW")) return emptyList()
        return listOfNotNull(
            if (vin.substring(6, 8) == "AU") "Modello" to "Volkswagen Golf 7" else null,
            ANNI.indexOf(vin[9]).takeIf { it >= 0 }?.let { "Anno modello" to "${2010 + it}" },
            when (vin[10]) { 'W' -> "Wolfsburg"; 'P' -> "Zwickau"; else -> null }?.let { "Fabbrica" to it })
    }

    /** I 1.4 TSI (EA211) montati sulla Golf 7. */
    private val MOTORI = mapOf("CMBA" to "1.4 TSI 122 CV (90 kW)", "CXSA" to "1.4 TSI 122 CV (90 kW)", "CPVA" to "1.4 TSI 122 CV (90 kW)",
        "CZCA" to "1.4 TSI 125 CV (92 kW)", "CHPA" to "1.4 TSI 140 CV (103 kW)", "CZDA" to "1.4 TSI 150 CV (110 kW)", "CZEA" to "1.4 TSI ACT 150 CV (110 kW)")

    /** [cambioMuto]: il DSG ha una centralina, il manuale no. */
    fun daCentraline(letti: Map<String, String>, cambioMuto: Boolean = false): List<Pair<String, String>> {
        val sigla = letti["Motore F1AD"]?.takeIf { Regex("[A-Z]{3,4}").matches(it) }
        return listOfNotNull(
            (sigla?.let { MOTORI[it] } ?: letti["Motore F197"])?.let { "Motore" to it },
            sigla?.let { "Sigla motore" to it },
            letti["Motore F187"]?.let { "Centralina motore" to it },
            (letti["Cambio F197"] ?: "manuale (dedotto)".takeIf { cambioMuto })?.let { "Cambio" to it },
            letti["Cambio F187"]?.let { "Centralina cambio" to it })
    }
}

/** Quello che nessuna centralina né sito può dire: (dato, dove trovarlo o cosa non torna). */
fun DatiAuto.daInserire(oggi: LocalDate): List<Pair<String, String>> {
    fun data(s: String?) = s?.trim()?.takeIf { DatiAuto.dataValida(it) }?.let(LocalDate::parse)
    fun scadenza(nome: String, s: String?, dove: String) = data(s).let {
        if (it == null) nome to dove else if (it < oggi) nome to "data passata: se l'hai rinnovata scrivi la nuova" else null }
    return listOfNotNull(
        if (kmTotali == null) "Contachilometri" to "sul cruscotto" else null,
        if (data(tagliandoData) == null) "Ultimo tagliando" to "fattura dell'officina" else null,
        if (tagliandoKm == null) "Km all'ultimo tagliando" to "fattura dell'officina" else null,
        if (tagliandoOgniKm == null && tagliandoOgniMesi == null) "Ogni quanto il tagliando" to "libretto di manutenzione" else null,
        scadenza("Scadenza revisione", revisione, "libretto di circolazione o Portale dell'Automobilista"),
        data(bollo).let { b -> if (b != null && b.dayOfMonth != b.lengthOfMonth()) "Scadenza bollo" to "di norma è l'ultimo giorno del mese: controlla su ACI o Regione"
            else scadenza("Scadenza bollo", bollo, "sito ACI o della Regione") },
        scadenza("Scadenza assicurazione", assicurazione, "polizza"),
        if (data(batteria) == null) "Batteria cambiata il" to "fattura, o la data stampata sulla batteria" else null)
}
