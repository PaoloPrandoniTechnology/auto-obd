package org.prandoni.autoobd

/** Sessione con l'ELM327: inizializzazione, scoperta dei PID, letture. Comandi di lettura (modi 01, 03, 07, 09 e UDS 19 nelle centraline); l'unica scrittura è [cancellaErrori], a richiesta. */
class Obd(private val t: Trasporto, private val log: (String) -> Unit) {
    var can = false; private set
    private var suffisso = ""   // "1" = l'ELM risponde senza aspettare altre centraline (solo CAN, se il dongle lo capisce)
    var protocollo = ""; private set
    private var testata = "7DF"   // a chi vanno le domande del modo 01
    var supportati = emptySet<Int>(); private set
    /** Ultima risposta della centralina, in ms di un orologio che non salta (l'ora del telefono può cambiare di colpo). */
    @Volatile var ultimaRisposta = ora(); private set

    fun cmd(c: String, timeoutMs: Long = 2000): String? = t.comando(c, timeoutMs)

    private fun azzera() {
        if (cmd("ATZ", 4000).isNullOrBlank()) { Thread.sleep(1000); cmd("ATZ", 4000) }   // appena riacceso il quadro il dongle può non rispondere
        Thread.sleep(500)
        for (c in listOf("ATE0", "ATL0", "ATS0", "ATH0", "ATAT1")) cmd(c)
    }

    /**
     * A quadro spento, una volta per collegamento: protocollo già noto fissato, così [quadroAcceso] ha la risposta in un attimo
     * invece di cercare il protocollo per 15 s a ogni domanda.
     */
    fun prepara(salvato: String) { azzera(); cmd(if (salvato.isNotEmpty()) "ATSP$salvato" else "ATSP0"); fisso = salvato.isNotEmpty() }
    private var fisso = false

    /** La centralina risponde: col protocollo fisso a quadro spento l'ELM dice subito NO DATA o CAN ERROR. */
    fun quadroAcceso(): Boolean = Elm.dati(cmd("0100", if (fisso) 4000 else 15000) ?: "", 0x01, 0x00) != null

    /** [salvato] = protocollo trovato l'ultima volta ("6" ecc.), per agganciarsi più in fretta. */
    fun inizializza(salvato: String): Boolean {
        azzera()
        log("ELM: ${cmd("ATI")?.trim()}")
        cmd(if (salvato.isNotEmpty()) "ATSPA$salvato" else "ATSP0")
        var raw = ""
        var d: IntArray? = null
        for (i in 1..3) {   // la ricerca automatica del protocollo può durare oltre 10 s
            raw = cmd("0100", 15000) ?: ""
            d = Elm.dati(raw, 0x01, 0x00)
            if (d != null) break
            Thread.sleep(2000)
        }
        if (d == null) { log("la centralina non risponde a 0100: «${raw.trim()}»"); return false }
        ultimaRisposta = ora()
        protocollo = cmd("ATDPN")?.trim()?.removePrefix("A")?.take(1)?.takeIf { it in "123456789ABC" } ?: ""
        if (protocollo.isEmpty()) { log("il dongle non dice il protocollo: riprovo da capo"); return false }
        can = protocollo in listOf("6", "7", "8", "9")
        if (protocollo == "6" || protocollo == "8") {
            // CAN 11 bit: si interroga solo la centralina motore (7E0 → risponde 7E8), niente risposte doppie
            // (con il DSG rispondono motore 7E8 e cambio 7E9: la maschera dei PID deve essere quella del motore)
            cmd("ATSH7E0"); testata = "7E0"
            val motore = Elm.dati(cmd("0100", 3000) ?: "", 0x01, 0x00)
            if (motore != null) d = motore else { cmd("ATSH7DF"); testata = "7DF"; log("ATSH7E0 senza risposta, torno a 7DF") }
        }
        suffisso = if (can && Elm.dati(cmd("01001", 3000) ?: "", 0x01, 0x00) != null) "1" else ""
        if (can && suffisso.isEmpty()) log("il dongle non accetta il suffisso 1: letture un po' più lente")
        val s = Elm.supportati(0x00, d!!).toMutableSet()
        for (base in listOf(0x20, 0x40, 0x60)) {
            if (base !in s) break
            val c = "01%02X".format(base)
            (Elm.dati(cmd(c, 3000) ?: "", 0x01, base) ?: Elm.dati(cmd(c, 3000) ?: "", 0x01, base))?.let { s += Elm.supportati(base, it) }
        }
        supportati = s
        log("protocollo $protocollo (CAN=$can), PID supportati: " + s.sorted().joinToString(" ") { "%02X".format(it) })
        return true
    }

    /** Valore di un PID del modo 01, null se non risponde. Su CAN il suffisso "1" fa rispondere l'ELM senza attese. */
    fun leggi(pid: Int): Double? {
        val raw = cmd("01%02X".format(pid) + suffisso, 4000) ?: return null
        val d = Elm.dati(raw, 0x01, pid) ?: return null
        ultimaRisposta = ora()
        return Elm.valore(pid, d)
    }

    /** In sosta: la centralina è tornata a rispondere? (a quadro spento l'ELM dice UNABLE TO CONNECT in pochi secondi) */
    fun risponde(): Boolean = Elm.dati(cmd("0100", 8000) ?: "", 0x01, 0x00) != null

    fun vin(): String? = Elm.vin(cmd("0902", 5000) ?: "")

    /** Spia motore accesa e numero di codici (PID 01). */
    fun spia(): Pair<Boolean, Int>? = Elm.dati(cmd("0101") ?: "", 0x01, 0x01)?.firstOrNull()?.let { (it and 0x80 != 0) to (it and 0x7F) }

    fun codici(memorizzati: Boolean): List<String>? = Elm.dtc(cmd(if (memorizzati) "03" else "07", 4000) ?: "", can)

    /** Tensione della batteria misurata dal dongle sul pin 16 della presa OBD, corretta. */
    fun tensioneBatteria(): Double? = Batteria.daDongle(cmd("ATRV"))

    /** Un guasto in memoria in una centralina: [presente] = il guasto c'è adesso, altrimenti è solo memorizzato. */
    data class Guasto(val centralina: String, val codice: String, val presente: Boolean)

    /**
     * Fa [azione] con ogni centralina di [CENTRALINE] (UDS su CAN 11 bit), poi rimette l'ELM com'era per le letture.
     * Le risposte lunghe arrivano in più pezzi: l'ELM deve mandare il "continua" (flow control) all'indirizzo della
     * centralina, non a quello che calcola da solo (risposta − 8, giusto solo per il motore 7E8 → 7E0).
     * L'azione restituisce null se la centralina non c'è.
     */
    private fun <T> perCentralina(quali: Set<String>? = null, azione: (nome: String) -> T?): List<T> {
        val esiti = mutableListOf<T>()
        try {
            cmd("ATFCSD300000")                               // "continua", nessun blocco, nessuna attesa tra i pezzi
            for ((nome, dom, ris) in CENTRALINE) {
                if (quali != null && nome !in quali) continue
                cmd("ATSH$dom"); cmd("ATCRA$ris"); cmd("ATFCSH$dom"); cmd("ATFCSM1")
                azione(nome)?.let(esiti::add)
            }
        } finally {
            cmd("ATFCSM0"); cmd("ATAR"); cmd("ATSH$testata")
            ultimaRisposta = ora()        // il giro lungo non è quadro spento
        }
        return esiti
    }

    /**
     * Guasti della centralina già scelta (19 02, presenti o confermati); null = centralina assente o muta.
     * L'attesa dell'ELM si accorcia da sola dopo risposte veloci e taglia fuori chi è lento: l'airbag il 17/12/2026 ha risposto
     * 3 volte su 20, l'ABS dice "occupata" (0x21). Con [aFondo] chi tace si richiede con l'attesa massima (circa 1 s).
     */
    private fun guastiQui(nome: String, aFondo: Boolean): List<Guasto>? {
        fun chiedi() = cmd("190209", 6000)
        fun occupata(r: String) = Elm.guastiUds(r) == null && Elm.rifiuto(r, 0x19).let { it == 0x21 || it == 0x78 }
        var r = chiedi() ?: return null
        val lenta = aFondo && ("NO DATA" in r || occupata(r))
        if (lenta) { cmd("ATAT0"); cmd("ATSTFF") }
        try {
            if (lenta) r = chiedi() ?: return null
            if (Elm.guastiUds(r) == null && !occupata(r) && Elm.rifiuto(r, 0x19) != null) { cmd("1003", 3000); r = chiedi() ?: return null }   // alcune vogliono la sessione estesa
            for (i in 1..4) { if (!occupata(r) && !(lenta && i == 1 && "NO DATA" in r)) break; Thread.sleep(400L * i); r = chiedi() ?: return null }
        } finally { if (lenta) { cmd("ATST32"); cmd("ATAT1") } }
        val g = Elm.guastiUds(r) ?: run { if (Elm.righe(r).isNotEmpty()) log("$nome: lettura guasti «${r.trim()}»"); return null }
        if (g.isNotEmpty()) log("$nome: risposta guasti «${Elm.righe(r).joinToString(" ")}»")   // byte grezzi, per ricontrollare la decodifica
        return g.map { (codice, stato) -> Guasto(nome, codice, stato and 0x01 != 0) }
    }

    /** Esito del giro: guasti trovati e centraline che non hanno risposto (assenti sull'auto, o mute). */
    data class Lettura(val guasti: List<Guasto>, val risposte: Int, val mute: List<String>)

    /**
     * Legge i guasti di tutte le centraline (motore, airbag, ABS…); null se l'auto non è CAN a 11 bit.
     * A ogni viaggio si insiste solo con ABS e airbag (pochi secondi in cui la plancia sta ferma), con [aFondo] con tutte.
     */
    fun guasti(aFondo: Boolean = false): Lettura? {
        if (protocollo != "6") return null
        val mute = mutableListOf<String>()
        val lette = perCentralina { nome -> guastiQui(nome, aFondo || nome in SICUREZZA).also { if (it == null) mute += nome } }
        val tutti = lette.flatten()
        log("guasti: ${tutti.size} in ${lette.size} centraline" + tutti.joinToString("") { "\n  ${it.centralina} ${it.codice}" + if (it.presente) " presente" else "" })
        return Lettura(tutti, lette.size, mute)
    }

    /**
     * Chi sono motore e cambio (UDS 22, sola lettura); null se il motore non ha risposto nemmeno con un rifiuto: si ritenta al prossimo viaggio.
     * Le risposte grezze vanno nel diario: i codici VW non sono documentati e quelli del quadro (km, tagliando) sono da verificare.
     */
    fun identita(): Map<String, String>? {
        if (protocollo != "6") return null
        val letti = mutableMapOf<String, String>()
        var motore = false
        perCentralina(IDENTITA.keys) { nome ->
            for (did in IDENTITA.getValue(nome)) {
                val r = cmd("22$did", 4000) ?: continue
                if (nome == "Motore" && (Elm.udsOk(r, 0x22) || Elm.rifiuto(r, 0x22) != null)) motore = true
                log("$nome $did: «${Elm.righe(r).joinToString(" ")}»")
                Elm.testoUds(r, did)?.let { letti["$nome $did"] = it }
            }
        }
        return letti.takeIf { motore }
    }

    /**
     * Cancella la memoria guasti delle centraline che ne hanno (UDS 14 FF FF FF), poi rilegge.
     * Un guasto ancora presente la centralina lo rimette subito; l'airbag spesso spegne la spia solo al giro di quadro dopo.
     */
    fun cancellaErrori(): String {
        if (protocollo != "6") return "serve il CAN a 11 bit (protocollo $protocollo)"
        var risposte = 0
        val righe = perCentralina { nome ->
            val prima = guastiQui(nome, true) ?: return@perCentralina null
            risposte++
            if (prima.isEmpty()) return@perCentralina null
            var r = cmd("14FFFFFF", 8000) ?: ""
            if (!Elm.udsOk(r, 0x14) && Elm.rifiuto(r, 0x14) != 0x78) { cmd("1003", 3000); r = cmd("14FFFFFF", 8000) ?: "" }
            Thread.sleep(if (Elm.rifiuto(r, 0x14) == 0x78) 4000 else 1500)   // 78 = ci sta lavorando: la conferma arriva dopo
            val dopo = guastiQui(nome, true)
            val n = dopo?.size
            when {
                n != null && n < prima.size -> "$nome: ${prima.size} → $n" + if (n > 0) " (ancora presenti: ${dopo.joinToString { it.codice }})" else ""
                Elm.udsOk(r, 0x14) -> "$nome: ${prima.size} → ${n ?: "?"} (guasto ancora presente: ${prima.joinToString { it.codice }})"
                else -> "$nome: ${prima.size}, non cancellati: " + (Elm.rifiuto(r, 0x14)?.let(Elm::spiegaRifiuto) ?: "nessuna risposta «${r.trim()}»")
            }
        }
        if (righe.isEmpty()) return "nessun errore in $risposte centraline"
        return righe.joinToString("\n") + "\nSpegni e riaccendi il quadro: le spie dei guasti riparati si spengono."
    }

    companion object {
        /** Millisecondi da un orologio che non salta: per misurare le attese, non per scrivere l'ora. */
        fun ora() = System.nanoTime() / 1_000_000
        /** F1AD sigla motore, F197 nome del sistema, F187 numero del pezzo; nel quadro 2203 km, 2260 e 2261 tagliando (da altre VW, per ora solo nel diario). */
        private val IDENTITA = mapOf("Motore" to listOf("F1AD", "F197", "F187"), "Cambio" to listOf("F197", "F187"), "Quadro strumenti" to listOf("2203", "2260", "2261"))
        private val SICUREZZA = setOf("ABS/ESP", "Airbag")
        /** Centraline VW MQB (Golf 7): nome, CAN domanda, CAN risposta. Quelle che l'auto non ha non rispondono e si saltano. */
        val CENTRALINE = listOf(
            Triple("Motore", "7E0", "7E8"), Triple("Cambio", "7E1", "7E9"), Triple("ABS/ESP", "713", "77D"),
            Triple("Airbag", "715", "77F"), Triple("Quadro strumenti", "714", "77E"), Triple("Gateway", "710", "77A"),
            Triple("Elettronica centrale", "70E", "778"), Triple("Piantone sterzo", "70C", "776"), Triple("Servosterzo", "712", "77C"),
            Triple("Clima", "746", "7B0"), Triple("Sensori parcheggio", "70A", "774"), Triple("Radar distanza", "757", "7C1"),
            Triple("Infotainment", "773", "7DD"), Triple("Porta guidatore", "74A", "7B4"), Triple("Porta passeggero", "74B", "7B5"),
        )
    }
}
