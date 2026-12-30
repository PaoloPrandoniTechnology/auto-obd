package org.prandoni.autoobd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class PedaggiTest {
    private val varchi = File("src/main/assets/caselli.csv").useLines { Pedaggi.leggiVarchi(it) }
    private fun ped(ms: Long, e: String, u: String, euro: Double, s: String = "PED") = Addebito(ms, e, u, s, euro)
    private val tariffe = Pedaggi.tariffe(listOf(Fattura("1", "2026-11-01", "2026-09-28", "2026-10-27", listOf(
        ped(1, "MADDALONI", "CASERTA SUD BARRIERA", 1.1), ped(2, "CASERTA SUD BARRIERA", "MADDALONI", 1.2),
        ped(3, "DIREZIONE USCITA", "NAPOLI NORD BARRIERA", 0.8), ped(4, "DIREZIONE SUD", "NOCERA BARRIE", 3.5),
        ped(5, "PROVENIENZA APL", "Lazzate - Inter. A9/A36", 0.3), ped(6, "PROVENIENZA APL", "Inter. A9/A36 - Lazzate", -0.06, "SCN")), 0.0, 1.5)))

    /** Percorso dritto da ovest a est che passa sul punto: un punto ogni [passo] gradi (circa 170 m) e 5 s. */
    private fun verso(lat: Double, lon: Double, t: Long, passo: Double = 0.0022) =
        (-4..4).map { Punto(t + (it + 4) * 5000L, lat, lon + it * passo + passo / 2, 100.0) }

    @Test fun entrataEUscitaFannoUnPedaggio() {
        val p = verso(41.01919, 14.36130, 0) + verso(41.01765, 14.32385, 60_000)
        val s = Pedaggi.stima(Pedaggi.attraversati(p, varchi), tariffe)
        assertEquals(listOf("A30 Maddaloni → Caserta Sud-Marcianise"), s.map { it.tratta })
        assertEquals(1.2, s[0].euro!!, 0.0)                       // vale l'ultimo prezzo, in tutte e due le direzioni
    }

    @Test fun dalVivoComeAFineViaggio() {
        // come nel viaggio vero: un punto al secondo, quindi più fitto
        val p = verso(41.01919, 14.36130, 0, 0.0004) + verso(41.01765, 14.32385, 60_000, 0.0004) + verso(40.73658, 14.64144, 900_000, 0.0004)
        val d = Pedaggi.DalVivo(varchi, tariffe); val passati = p.mapNotNull { d.punto(it) }
        assertEquals(listOf("A30 Maddaloni" to null, "Caserta Sud-Marcianise" to 1.2, "Barriera Nocera" to 3.5), passati.map { it.nome to it.euro })
        assertTrue(passati[0].nota.startsWith("entrata") && "da A30 Maddaloni" in passati[1].nota)
        assertEquals(Pedaggi.stima(Pedaggi.attraversati(p, varchi), tariffe).sumOf { it.euro ?: 0.0 }, d.euro, 1e-9)
        val g = Pedaggi.dintorni(varchi, tariffe, varchi.first { it.nome == "A30 Maddaloni" }, 41.01765, 14.32385)
        val o = (0 until g.length()).map { g.getJSONObject(it) }.filter { it.getString("n") == "Caserta Sud-Marcianise" }
        assertEquals(listOf(1.2), o.map { it.getDouble("e") })
    }

    @Test fun barriereAperteEPortali() {
        val p = verso(40.73658, 14.64144, 0) + verso(45.67853, 9.04645, 200_000)
        assertEquals(listOf("Barriera Nocera" to 3.5, "Pedemontana A9–Lazzate" to 0.3),
            Pedaggi.stima(Pedaggi.attraversati(p, varchi), tariffe).map { it.tratta to it.euro })
    }

    @Test fun senzaPrezzoELontano() {
        assertEquals(null, Pedaggi.stima(Pedaggi.attraversati(verso(45.09442, 7.39391, 0), varchi), tariffe).single().euro)   // mai pagato
        assertTrue(Pedaggi.attraversati(verso(41.01919 - 0.0008, 14.36130, 0), varchi).isEmpty())                            // strada accanto, 89 m
        val buco = listOf(Punto(0, 41.01919, 14.35, 90.0), Punto(60_000, 41.01919, 14.37, 90.0))
        assertTrue(Pedaggi.attraversati(buco, varchi).isEmpty())                                                             // GPS perso per un minuto
    }

    @Test fun leggeLaRispostaDelServerEAbbinaAlViaggio() {
        val f = Pedaggi.leggiFatture("""{"registrata":"9","fatture":[{"numero":"9","data":"2026-11-01","dal":"2026-09-28","al":"2026-10-27","totale":3.0,
            "golf":[{"ms":1000000,"ms_entrata":900000,"entrata":"MILANO EST","uscita":"AGRATE","servizio":"PED","euro":1.7}],"altro":1.3,"mesi":{}}]}""")
        assertEquals("Milano Est → Agrate", f[0].golf[0].tratta)
        fun v(id: String, i: Long, e: Long) = ViaggioSalvato(id, i, e, 5.0, 60.0, 60.0, 0.0, 0, 0.1, null, 50.0, null, 2000.0, null, null, null, null)
        // il secondo viaggio riparte 2 minuti dopo: l'addebito resta solo al primo, non si conta due volte
        assertEquals(listOf("a"), Pedaggi.perViaggio(listOf(v("b", 1_200_000, 3_000_000), v("a", 500_000, 1_050_000)), f).keys.toList())
        assertTrue(Pedaggi.perViaggio(listOf(v("c", 2_000_000, 3_000_000)), f).isEmpty())
    }

    @Test fun distributori() {
        assertNull(Pedaggi.leggiDistributori("""{"fatture":[],"prezzi":[]}"""))
        assertNull(Pedaggi.leggiDistributori("""{"fatture":[],"distributori":{}}"""))
        val d = Pedaggi.leggiDistributori("""{"fatture":[],"distributori":{"media":13.36,"ignoti":1,"rifornimenti":{"1797520426992":"41800","5":"altro"},
            "elenco":[{"id":"41800","nome":"Pompa bianca","indirizzo":"Via Esempio 1","comune":"Roma","rifornimenti":1,"litri":23.91,
            "euro":44.14,"prezzo":1.846,"km":63,"km_l":13.36,"pieni":0,"km_l_pieno":null,"ultimo":1797520426992,"scarto":null}]}}""")!!
        val s = d.elenco.single()
        assertEquals(mapOf(1797520426992L to s), d.perRifornimento)   // id sconosciuto: saltato
        assertEquals("Pompa bianca, Roma", "${s.nome}, ${s.comune}")
        assertNull(s.lat); assertNull(s.oggiSelf); assertTrue(d.dopo.isEmpty()); assertNull(d.zona)     // dati della 2.44: niente di più
        val n = Pedaggi.leggiDistributori("""{"distributori":{"media":13.36,"ignoti":0,"rifornimenti":{"7":"41800"},"viaggi":{"7":[63,13.36],"9":[0,null]},
            "elenco":[{"id":"41800","nome":"Pompa bianca","indirizzo":"Via Esempio 1","comune":"Roma","lat":41.9,"lon":12.5,
            "gestore":"ESEMPIO SRL","tipo":"Stradale","rifornimenti":1,"km":63,"oggi":[1.846,null,"2026-12-17"]}],
            "zona":{"media":1.867,"italia":1.87,"data":"2026-12-20"}}}""")!!
        val q = n.elenco.single()
        assertEquals(41.9, q.lat!!, 1e-9); assertEquals("ESEMPIO SRL", q.gestore); assertEquals(1.846, q.oggiSelf!!, 1e-9)
        assertNull(q.oggiServito); assertEquals("2026-12-17", q.oggiGiorno)
        assertEquals(63.0 to 13.36, n.dopo[7L]); assertEquals(0.0 to null, n.dopo[9L])
        assertEquals(1.867, n.zona!!, 1e-9); assertEquals("2026-12-20", n.zonaGiorno)
        assertEquals(13.36, s.kmL!!, 1e-9); assertEquals(63.0, s.km, 1e-9); assertNull(s.scarto); assertNull(s.kmLPieno)
        assertEquals(1, d.ignoti); assertEquals(13.36, d.media!!, 1e-9)
    }

    @Test fun quandoRiscaricare() {
        val ora = 10 * 86_400_000L; val min = 60_000L
        val conD = """{"fatture":[],"prezzi":[[1,1.8]],"distributori":{"media":13.0,"ignoti":0,"rifornimenti":{"500":"A"},"viaggi":{},
            "elenco":[{"id":"A","nome":"Q8","indirizzo":"","comune":"Roma","rifornimenti":1,"km":10}]}}"""
        assertTrue(Pedaggi.daScaricare(null, 0, null, ora))                                                   // mai scaricato
        assertTrue(Pedaggi.daScaricare("""{"fatture":[],"prezzi":[[1,1.8]]}""", min, null, ora))           // dati di prima della 2.44
        assertTrue(!Pedaggi.daScaricare(conD, 10 * min, 500, ora))                                          // tutto a posto
        assertTrue(Pedaggi.daScaricare(conD.replace("\"viaggi\":{},", ""), 10 * min, 500, ora))             // dati di prima della 2.48
        assertTrue(Pedaggi.daScaricare(conD, 86_400_000L, 500, ora))                                        // vecchio di un giorno
        assertTrue(Pedaggi.daScaricare(conD, 5 * min, ora - 10 * min, ora))                                 // rifornimento nuovo da collegare
        assertTrue(!Pedaggi.daScaricare(conD, min, ora - 10 * min, ora))                                    // appena chiesto: si aspetta
        assertTrue(!Pedaggi.daScaricare(conD, 5 * min, ora - 3 * 86_400_000L, ora))                         // vecchio e senza distributore: basta
        assertTrue(!Pedaggi.daScaricare(conD, 5 * min, ora - 4 * 60 * min, ora))                            // di 4 ore fa: basta il giro di ogni giorno
        assertTrue(Pedaggi.daScaricare("non json", min, null, ora))
    }

    @Test fun costoDelViaggio() {
        val prezzi = Pedaggi.leggiPrezzi("""{"fatture":[],"prezzi":[[100,1.8],[200,2.0]]}""")
        val s = Pedaggi.stima(Pedaggi.attraversati(verso(41.01919, 14.36130, 0) + verso(41.01765, 14.32385, 60_000), varchi), tariffe)
        fun c(a: List<Addebito>, s: List<Stima>, fatturato: Boolean = false) = Costo.di(1.0, 250, a, s, fatturato, prezzi).testo
        assertEquals("2,00 € di benzina", c(emptyList(), emptyList()))
        assertEquals("~3,20 € (benzina 2,00 + pedaggi ~1,20)", c(emptyList(), s))
        assertEquals("3,30 € (benzina 2,00 + pedaggi 1,30)", c(listOf(ped(1, "A", "B", 1.3)), s, true))
        assertEquals("2,00 € di benzina", c(emptyList(), s, true))                 // la fattura c'è e non lo riporta
        assertEquals("2,00 € (benzina 2,00 + pedaggi casello senza prezzo)", Costo(2.0, 0.0, true, 1).testo)
        assertEquals("pedaggi ~1,20 € + casello senza prezzo", Costo(null, 1.2, false, 1).testo)        // l'euro col suo numero, non in fondo
    }

    @Test fun caselliSullaMappa() {
        val s = Pedaggi.stima(Pedaggi.attraversati(verso(41.01919, 14.36130, 0) + verso(41.01765, 14.32385, 60_000), varchi), tariffe)
        assertEquals(listOf("entrata", "~1,20 €"), Pedaggi.segnali(s, emptyList(), false).map { it.etichetta })
        val veri = Pedaggi.segnali(s, listOf(ped(s[0].ms + 60_000, "MADDALONI", "CASERTA SUD BARRIERA", 1.3)), true)
        assertEquals("1,30 €" to Esito.CONFERMATO, veri.last().let { it.etichetta to it.esito })
        assertEquals(Esito.NON_IN_FATTURA, Pedaggi.segnali(s, emptyList(), true).last().esito)
        val r = Pedaggi.righe(mapOf("viaggio" to "v"), s, 9)
        assertEquals(3, r.size)
        assertTrue(r[0].startsWith("casello,viaggio=v lat=") && "(entrata)" in r[0] && "euro" !in r[0])
        assertTrue(r[2].startsWith("pedaggio_stimato,viaggio=v euro=1.2"))
    }
}
