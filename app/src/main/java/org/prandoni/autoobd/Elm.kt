package org.prandoni.autoobd

/** Traduzione delle risposte testuali di un ELM327 (con ATE0 ATS0 ATH0). Nessuna dipendenza da Android: si prova in JVM. */
object Elm {
    private val ERRORI = listOf("NO DATA", "?", "STOPPED", "ERROR", "UNABLE", "BUFFER FULL", "NO RESPONSE").map { it.replace(" ", "") }   // le righe si confrontano già senza spazi

    /** Righe utili della risposta: senza prompt, spazi, "SEARCHING...", eco del comando ed errori. */
    fun righe(raw: String): List<String> = raw.replace(">", "").split('\r', '\n')
        .map { it.replace(" ", "").trim().uppercase() }
        .filter { r -> r.isNotEmpty() && !r.startsWith("SEARCHING") && ERRORI.none { r.contains(it) } }

    /** Dati esadecimali uniti: i messaggi multi-frame CAN ("0:..", "1:..") si concatenano, la riga di lunghezza si salta. */
    private fun esadecimale(raw: String): List<String> {
        val r = righe(raw)
        return if (r.any { ':' in it }) listOf(r.filter { ':' in it }.joinToString("") { it.substringAfter(':') })
        else r
    }

    private fun byte(hex: String): IntArray? =
        if (hex.length % 2 != 0 || hex.any { it !in "0123456789ABCDEF" }) null
        else IntArray(hex.length / 2) { hex.substring(it * 2, it * 2 + 2).toInt(16) }

    /** Byte di dati dopo "4X PP" (risposta a modo X, pid PP). Se rispondono più centraline, vale la prima. */
    fun dati(raw: String, modo: Int, pid: Int): IntArray? {
        val testa = "%02X%02X".format(0x40 + modo, pid)
        val riga = esadecimale(raw).firstOrNull { it.startsWith(testa) } ?: return null
        return byte(riga.substring(testa.length))
    }

    /** Valore fisico di un PID del modo 01 (formule SAE J1979). Null se mancano byte o il PID non è noto. */
    fun valore(pid: Int, d: IntArray): Double? {
        val a = d.getOrNull(0)?.toDouble() ?: return null
        val ab = d.getOrNull(1)?.let { a * 256 + it }
        return when (pid) {
            0x0C -> ab?.div(4)
            0x0D, 0x0B, 0x33 -> a
            // Pedale e farfalla danno la tensione del sensore (0–5 V), non la corsa: sulla Golf il pedale va da 38
            // (riposo, 0,75 V) a 205 (fondo, 4 V; il kickdown arriva a 224), la farfalla da 32 a 225. Misurato il 17/12/2026.
            0x49 -> corsa(a, 38.0, 205.0)
            0x11 -> corsa(a, 32.0, 225.0)
            // Carburante: la Golf manda i litri (A·100/255 = litri del serbatoio da 50 l), non la percentuale. Dopo il
            // rifornimento del 16/12 dava 33,7 "%" ≈ 2/3 di serbatoio, e il calo a ogni viaggio combacia col consumo stimato.
            0x2F -> (a * 200 / 255).coerceAtMost(100.0)
            0x04, 0x45, 0x4C -> a * 100 / 255
            0x23 -> ab?.div(10)                  // pressione benzina iniezione diretta: A·256+B ×10 kPa, in bar
            0x3C -> ab?.let { it / 10 - 40 }     // temperatura catalizzatore
            0x43 -> ab?.let { it * 100 / 255 }   // carico assoluto
            0x44 -> ab?.let { it * 2 / 65536 }   // lambda comandata
            0x14, 0x15 -> a / 200                // tensione sonde lambda (V)
            0x30 -> a
            0x05, 0x0F, 0x46, 0x5C -> a - 40
            0x10 -> ab?.div(100)
            0x42 -> ab?.div(1000)
            0x0E -> a / 2 - 64
            0x06, 0x07 -> (a - 128) * 100 / 128
            0x1F, 0x21, 0x31 -> ab
            else -> null
        }
    }

    private fun corsa(a: Double, zero: Double, pieno: Double) = ((a - zero) * 100 / (pieno - zero)).coerceIn(0.0, 100.0)

    /** PID supportati dalla maschera di 4 byte della risposta a 01<base> (base = 00, 20, 40, 60). */
    fun supportati(base: Int, d: IntArray): Set<Int> = buildSet {
        for (i in 0 until 32) if (d.getOrElse(i / 8) { 0 } and (0x80 shr (i % 8)) != 0) add(base + i + 1)
    }

    /** Numero di telaio dalla risposta a 0902. */
    fun vin(raw: String): String? {
        val hex = esadecimale(raw).firstOrNull { it.startsWith("4902") } ?: return null
        val b = byte(hex.substring(4).let { if (it.length % 2 == 0) it else it.dropLast(1) }) ?: return null
        val testo = b.filter { it in 0x30..0x5A }.map { it.toChar() }.joinToString("")
        return testo.takeLast(17).takeIf { it.length == 17 }
    }

    /** UDS: risposta positiva al servizio [sid] (sid + 0x40), non un rifiuto 7F. */
    fun udsOk(raw: String, sid: Int) = esadecimale(raw).any { it.startsWith("%02X".format(sid + 0x40)) }

    /**
     * Risposta UDS che comincia con [testa], lunga quanto dichiara la riga prima dei pezzi ("00F"): il resto è riempitivo del CAN.
     * Davanti può esserci un "occupata" (7F1921, ABS del 20/12/2026): preso per lunghezza, il riempitivo AAAAAA diventava un guasto.
     */
    private fun uds(raw: String, testa: String): String? {
        val r = righe(raw)
        val unito = if (r.any { ':' in it }) {
            val tutto = r.filter { ':' in it }.joinToString("") { it.substringAfter(':') }
            r.takeWhile { ':' !in it }.lastOrNull()?.toIntOrNull(16)?.let { tutto.take(it * 2) } ?: tutto
        } else r.firstOrNull { it.startsWith(testa) }
        return unito?.takeIf { it.startsWith(testa) }
    }

    /** UDS 22: testo del dato [did] ("F197"), null se la centralina non lo dà o non è un testo. */
    fun testoUds(raw: String, did: String): String? =
        uds(raw, "62$did")?.let { byte(it.substring(6)) }?.filter { it != 0 && it != 0xFF && it != 0xAA }
            ?.takeIf { b -> b.all { it in 0x20..0x7E } }?.joinToString("") { it.toChar().toString() }?.trim()?.replace(Regex(" +"), " ")?.ifEmpty { null }

    /**
     * UDS 19 02 (guasti per stato): coppie (codice, stato) come "328964": il numero VW dei 3 byte del codice
     * in decimale, lo stesso che mostrano VCDS e OBDeleven accanto alla descrizione. Nei messaggi lunghi la prima riga dice quanti
     * byte valgono: quelli dopo sono riempitivo del CAN e non devono diventare guasti finti. null = nessuna risposta 59 02.
     */
    fun guastiUds(raw: String): List<Pair<String, Int>>? {
        val hex = uds(raw, "5902") ?: return null
        val b = byte(hex.substring(6).let { it.take(it.length / 8 * 8) }) ?: return null   // dopo 59 02 e la maschera
        // numero VW a 24 bit in decimale, come lo mostra VCDS (0x082A14 = "535060 Databus U1123 00"): la lettera P/B/C/U
        // dei codici OBD qui non vale, il codice SAE sta solo nelle tabelle del costruttore (17/12/2026: uscivano "P0304" finti)
        return b.toList().chunked(4).map { (x, y, z, stato) -> (x shl 16 or (y shl 8) or z) to stato }
            .filter { (c, s) -> s != 0 && c != 0 }.map { (c, s) -> c.toString() to s }
    }

    /** Codice di rifiuto UDS ("7F sid NRC") per il servizio [sid], null se la risposta non è un rifiuto. */
    fun rifiuto(raw: String, sid: Int): Int? = esadecimale(raw).firstOrNull { it.startsWith("7F%02X".format(sid)) && it.length >= 6 }
        ?.substring(4, 6)?.toIntOrNull(16)

    /** Spiegazione in italiano dei rifiuti UDS più comuni. */
    fun spiegaRifiuto(nrc: Int): String = when (nrc) {
        0x11, 0x7F -> "servizio non accettato in questa sessione"
        0x12 -> "comando non previsto"
        0x13 -> "lunghezza sbagliata"
        0x22 -> "condizioni non adatte (quadro acceso e motore spento?)"
        0x31 -> "valore fuori campo"
        0x33 -> "serve un accesso protetto (codice di sicurezza)"
        0x78 -> "la centralina ci sta ancora lavorando"
        else -> "rifiuto %02X".format(nrc)
    }

    /** UDS 19 01: numero di guasti (59 01 disponibilità formato alto basso). */
    fun contaUds(raw: String): Int? = esadecimale(raw).firstOrNull { it.startsWith("5901") && it.length >= 12 }
        ?.let { it.substring(8, 12).toIntOrNull(16) }

    /** Codici di errore dalla risposta a 03 o 07 (primo byte 43/47). Su CAN il byte dopo è il numero di codici. */
    fun dtc(raw: String, can: Boolean): List<String>? {
        val hex = esadecimale(raw).firstOrNull { it.startsWith("43") || it.startsWith("47") } ?: return null
        val b = byte(hex.substring(2)) ?: return null
        val n = if (can) b.firstOrNull() ?: 0 else Int.MAX_VALUE
        val coppie = (if (can) b.drop(1) else b.toList()).chunked(2).filter { it.size == 2 && (it[0] or it[1]) != 0 }
        return coppie.take(n).map { (x, y) ->
            "PCBU"[x shr 6] + "%d%X%02X".format((x shr 4) and 3, x and 0xF, y)
        }
    }
}

/** Stima del consumo di benzina. */
object Consumo {
    private const val AFR = 14.7          // rapporto aria/benzina stechiometrico
    private const val DENSITA = 745.0     // g/l benzina
    private const val VE = 0.85           // rendimento volumetrico tipico (solo speed-density)

    /** lambda comandata (PID 44) da qui in su = iniezione tagliata (in rilascio la centralina dichiara 2,0) */
    const val TAGLIO = 1.9
    /** km/l mostrati quando non si brucia quasi niente (rilascio): "tanti", non infiniti */
    const val KML_MAX = 99.9

    /**
     * Litri all'ora. [lambda] è la lambda comandata: benzina = aria / (14,7 × λ); da [TAGLIO] in su a motore acceso
     * l'iniezione è chiusa e il consumo è zero. Senza lambda si usa λ = 1 (come fino alla 2.3).
     */
    fun litriOra(maf: Double?, map: Double?, iat: Double?, giri: Double?, cilindrataCc: Int, lambda: Double? = null): Double? {
        val aria = maf ?: if (map != null && iat != null && giri != null)
            // speed-density: moli/s = P·V·VE·(giri/120) / (R·T), × 28,97 g/mol
            map * cilindrataCc / 1000.0 * VE * (giri / 120) / (8.314 * (iat + 273.15)) * 28.97
        else return null
        if (lambda != null && lambda >= TAGLIO && (giri ?: 0.0) > 400) return 0.0
        val l = lambda?.takeIf { it in 0.6..TAGLIO } ?: 1.0
        return aria * 3600 / (AFR * l * DENSITA)
    }

    fun litri100(litriOra: Double?, kmh: Double?): Double? =
        if (litriOra == null || kmh == null || kmh < 5) null else litriOra / kmh * 100

    /** Km al litro istantanei: km/h ÷ l/h; da fermo non ha senso, in rilascio [KML_MAX]. */
    fun kmLitro(litriOra: Double?, kmh: Double?): Double? = when {
        litriOra == null || kmh == null || kmh < 5 -> null
        litriOra < 0.05 -> KML_MAX
        else -> minOf(kmh / litriOra, KML_MAX)
    }

    /** Km al litro di un viaggio (come il vecchio consumo medio, sotto 0,5 km non ha senso). */
    fun kmLitroMedio(km: Double, litri: Double): Double? = if (km > 0.5 && litri > 0.01) km / litri else null

    /** l/100 km → km/l, per i viaggi salvati (che restano in l/100 km). */
    fun daL100(l100: Double?): Double? = l100?.takeIf { it > 0 }?.let { 100 / it }
}
