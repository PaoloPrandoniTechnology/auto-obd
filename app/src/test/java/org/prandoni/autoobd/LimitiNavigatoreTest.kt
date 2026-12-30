package org.prandoni.autoobd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LimitiNavigatoreTest {
    @Test(expected = java.io.IOException::class) fun serverSovraccaricoNonVuolDireNessunaStrada() {
        Limiti.leggi("""{"elements":[],"remark":"runtime error: Query timed out"}""")
    }

    @Test fun limitiDaOpenStreetMap() {
        assertEquals(50, Limiti.limite("50")); assertEquals(48, Limiti.limite("30 mph"))
        assertEquals(50, Limiti.limite("IT:urban")); assertEquals(90, Limiti.limite("IT:rural")); assertEquals(130, Limiti.limite("IT:motorway"))
        assertNull(Limiti.limite("none")); assertNull(Limiti.limite("signals")); assertNull(Limiti.limite(""))
    }

    // via est-ovest a 50 e via nord-sud a 30 che si incrociano in (45.0, 9.0)
    private val json = """{"elements":[
        {"tags":{"highway":"primary","maxspeed":"50"},"geometry":[{"lat":45.0,"lon":8.99},{"lat":45.0,"lon":9.01}]},
        {"tags":{"highway":"residential","maxspeed":"30"},"geometry":[{"lat":44.99,"lon":9.0},{"lat":45.01,"lon":9.0}]},
        {"tags":{"highway":"motorway"},"geometry":[{"lat":46.0,"lon":9.0},{"lat":46.01,"lon":9.0}]}]}"""

    @Test fun abbinaLaStradaGiusta() {
        val l = Limiti.leggi(json)
        assertEquals(130, Limiti.limiteDi(l[2], l, 46.0, 9.0))                   // autostrada senza cartello: 130
        assertEquals(50, Limiti.abbina(l, 45.00005, 9.0003, 90f)?.limite)         // vicino all'incrocio, verso est
        assertEquals(30, Limiti.abbina(l, 45.0003, 9.00005, 180f)?.limite)        // verso sud sull'altra
        assertEquals(50, Limiti.abbina(l, 45.0001, 9.005, null)?.limite)          // da fermo vale la più vicina
        assertNull(Limiti.abbina(l, 45.001, 9.005, 90f))                          // 110 m dalla strada: niente
        assertNull(Limiti.abbina(l, 45.00005, 9.005, 0f))                         // strada storta rispetto alla marcia
    }

    @Test fun limiteDiLeggeQuandoOsmNonLoDice() {
        fun via(tipo: String, lat: Double, lim: Int? = null) = Limiti.Strada(lim, listOf(lat to 9.0, lat to 9.001), tipo)
        val citta = listOf(via("residential", 45.0), via("residential", 45.0005), via("residential", 45.001))
        assertEquals(50, Limiti.limiteDi(via("residential", 47.0), emptyList(), 47.0, 9.0))   // via residenziale: centro abitato
        assertEquals(50, Limiti.limiteDi(via("secondary", 45.0), citta, 45.0, 9.0))            // provinciale in paese
        assertEquals(90, Limiti.limiteDi(via("secondary", 46.0), citta, 46.0, 9.0))            // la stessa in campagna
        assertEquals(110, Limiti.limiteDi(via("trunk", 46.0), emptyList(), 46.0, 9.0))
        assertEquals(30, Limiti.limiteDi(via("residential", 45.0, 30), citta, 45.0, 9.0))      // il cartello OSM vince
    }

    @Test fun categoriaScrittaAParte() {     // casi veri della zona (17/12): niente maxspeed ma maxspeed:type
        val l = Limiti.leggi("""{"elements":[
            {"tags":{"highway":"tertiary","maxspeed:type":"IT:urban"},"geometry":[{"lat":45.0,"lon":9.0},{"lat":45.0,"lon":9.01}]},
            {"tags":{"highway":"tertiary","maxspeed":"70","source:maxspeed":"IT:urban"},"geometry":[{"lat":45.0,"lon":9.0},{"lat":45.0,"lon":9.01}]},
            {"tags":{"highway":"tertiary","source:maxspeed":"sign"},"geometry":[{"lat":45.0,"lon":9.0},{"lat":45.0,"lon":9.01}]}]}""")
        assertEquals(50, l[0].limite); assertEquals(70, l[1].limite); assertNull(l[2].limite)
    }

    @Test fun aOverpassSoloLaZonaNonLaPosizione() {
        val z = Limiti.zona(45.06789, 7.68312)
        assertEquals("45.057,7.677,45.073,7.693", Limiti.riquadro(z))                  // angoli fissi della griglia, con 300 m di bordo
        assertEquals(z, Limiti.zona(45.0612, 7.6871))                                   // ogni punto della zona chiede lo stesso
        assertTrue(z != Limiti.zona(45.07001, 7.68312))
        assertEquals("-33.873,151.207,-33.857,151.223", Limiti.riquadro(Limiti.zona(-33.865, 151.215)))   // anche sotto lo zero
    }

    @Test fun eccesso() {
        assertFalse(Hud.eccesso(51.0, 50)); assertTrue(Hud.eccesso(52.0, 50))
        assertFalse(Hud.eccesso(null, 50)); assertFalse(Hud.eccesso(80.0, null))
    }

    @Test fun barraDellaSvolta() {
        var s = Navigatore.conInizio(null, Svolta(Direzione.DESTRA, 600))
        assertEquals(1f, s.barra()!!, 0.001f)
        s = Navigatore.conInizio(s, Svolta(Direzione.DESTRA, 150))
        assertEquals(0.25f, s.barra()!!, 0.001f)                               // 150 su 600
        s = Navigatore.conInizio(s, Svolta(Direzione.SINISTRA, 400))           // manovra dopo: si riparte
        assertEquals(1f, s.barra()!!, 0.001f)
        s = Navigatore.conInizio(null, Svolta(Direzione.DRITTO, 5000))
        assertEquals(1f, s.barra()!!, 0.001f)                                  // lontana: piena finché non mancano 1000 m
        assertEquals(0.5f, Navigatore.conInizio(s, Svolta(Direzione.DRITTO, 500)).barra()!!, 0.001f)
        assertNull(Svolta(Direzione.DRITTO, null).barra())
    }

    @Test fun manovreDalleNotifiche() {
        assertEquals(Svolta(Direzione.DESTRA, 300), Navigatore.leggi("300 m · Svolta a destra in Via Roma · Arrivo previsto alle 15:30"))
        assertEquals(Svolta(Direzione.LEGG_SINISTRA, 1200), Navigatore.leggi("1,2 km · Mantieni la sinistra"))
        assertEquals(Direzione.ROTONDA, Navigatore.leggi("Alla rotonda prendi la 2ª uscita")?.direzione)
        assertEquals(listOf(2, 3, 1, 4, null), listOf("120 m · Alla rotonda prendi la 2ª uscita", "Alla rotonda, prendi la terza uscita", "Alla rotonda prendi la 1a uscita",
            "At the roundabout, take the 4th exit", "Alla rotonda svolta a destra").map { Navigatore.leggi(it)?.uscita })
        assertEquals(null, Navigatore.leggi("300 m · Prendi l'uscita 2 verso Milano")?.uscita)
        assertEquals(Direzione.INVERSIONE, Navigatore.leggi("Tra 50 m fai inversione a U")?.direzione)
        assertEquals(Direzione.ARRIVO, Navigatore.leggi("Sei arrivato a destinazione")?.direzione)
        assertEquals(Svolta(Direzione.DRITTO, null), Navigatore.leggi("Procedi verso Via Stelvio · Arrivo: 17:13"))   // vera, 16/12
        assertEquals(Svolta(Direzione.DRITTO, null), Navigatore.leggi("0 m · Procedi verso Via Stelvio"))
        assertEquals(Svolta(Direzione.DRITTO, 350), Navigatore.leggi("350\u00A0m · Continua su V. Filippo Turati · Arrivo: 17:03"))   // vera
        assertNull(Navigatore.leggi("Google Maps è in esecuzione"))
        assertNull(Navigatore.leggi("Waze · In funzione. Clicca per aprire."))       // vera, durante la navigazione
        assertEquals("340 m", Navigatore.distanza(347)); assertEquals("1,5 km", Navigatore.distanza(1500))
    }
}
