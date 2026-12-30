package org.prandoni.autoobd.ui

import androidx.compose.ui.graphics.Color

/** Forma della lancetta. */
enum class Ago { SOTTILE, LARGO, CODINO, BASTONE, FRECCIA, NESSUNO }

/** Disegno di fondo del quadrante. */
enum class Decoro { NESSUNO, GUILLOCHE, CARBONIO, SPAZZOLATO, GRIGLIA }

/** Caratteri di sistema (nomi Android): l'aspetto dei numeri cambia molto da uno all'altro. */
enum class Carattere(val famiglia: String) {
    NORMALE("sans-serif"), STRETTO("sans-serif-condensed"), NERO("sans-serif-black"), SOTTILE("sans-serif-light"),
    GRAZIE("serif"), MACCHINA("monospace"), MEDIO("sans-serif-medium"),
    APP("sans-serif")                     // il carattere dell'app che mostra la plancia (Inter sull'autoradio), se l'ha dato
}

/**
 * Uno stile vale per tutti i tipi di strumento: lancetta (quadrante completo), numerico, barra, grafico, spia.
 * Liste di colori = sfumature (dal centro al bordo per il quadrante, dall'alto in basso per la scheda).
 */
data class Stile(
    val id: String, val nome: String, val descrizione: String,
    val scheda: List<Color>, val bordo: Color,
    val quadrante: List<Color>, val cornice: List<Color> = emptyList(),   // cornice vuota = niente anello metallico
    val quadrata: Boolean = false,                                          // cassa quadrata con viti (strumenti d'aereo)
    val tacche: Color, val numeri: Color, val testo: Color, val tenue: Color,
    val accento: Color, val rosso: Color, val perno: Color,
    val ago: Ago = Ago.SOTTILE, val carattere: Carattere = Carattere.NORMALE,
    val corsivo: Boolean = false, val grassetto: Boolean = false,
    val scia: Boolean = false,             // arco colorato che segue la lancetta
    val bande: Boolean = false,            // archi verde/giallo come gli strumenti d'aereo
    val bagliore: Boolean = false,         // lancetta e cifre luminose
    val vetro: Float = 0.08f,              // riflesso del vetro (0 = niente)
    val decoro: Decoro = Decoro.NESSUNO,
    val anello: Color? = null,             // filetto colorato dentro la cornice
    val numeroCentrale: Boolean = false,   // valore grande al centro (stili digitali)
    val segmenti: Int = 0,                 // barre a tacche luminose (0 = barra continua)
    val riempi: Color? = null,             // colore delle barre se diverso dall'accento
    val maiuscolo: Boolean = true,         // nomi degli strumenti in maiuscolo
) {
    val barra get() = riempi ?: accento
}

private fun c(v: Long) = Color(v)

object Stili {
    const val PREDEFINITO = "golf7"

    val tutti = listOf(
        Stile("golf7", "Volkswagen Golf 7", "Come il quadro della Golf: nero, cromo satinato, lancetta rossa luminosa",
            scheda = listOf(c(0xFF16191D), c(0xFF0B0D10)), bordo = c(0xFF2A2E33),
            quadrante = listOf(c(0xFF1A1D21), c(0xFF050506)), cornice = listOf(c(0xFFF4F6F8), c(0xFF9AA3AD), c(0xFFE3E7EB), c(0xFF5C636B)),
            tacche = c(0xFFFAFAFA), numeri = Color.White, testo = Color.White, tenue = c(0xFF9AA0A6),
            accento = c(0xFFFF3B2F), rosso = c(0xFFFF2A1F), perno = c(0xFF0C0D0F), carattere = Carattere.STRETTO,
            bagliore = true, segmenti = 12, riempi = c(0xFFE8ECEF)),
        Stile("gti", "Golf GTI", "Quadrante grafite con filetto rosso GTI e numeri bianchi",
            scheda = listOf(c(0xFF1C1D20), c(0xFF0D0E10)), bordo = c(0xFF3A1A1C),
            quadrante = listOf(c(0xFF2C2E32), c(0xFF0E0F11)), cornice = listOf(c(0xFFE6E8EA), c(0xFF8A9096), c(0xFFD5D9DD), c(0xFF4A4F55)),
            anello = c(0xFFD0102E), tacche = Color.White, numeri = Color.White, testo = Color.White, tenue = c(0xFFB0B4B9),
            accento = c(0xFFE4002B), rosso = c(0xFFFF1F3D), perno = c(0xFF1A1A1C), carattere = Carattere.STRETTO, grassetto = true,
            bagliore = true, segmenti = 12),
        Stile("vwdigitale", "VW Active Info", "Il quadro digitale Volkswagen: blu, scia luminosa, lancetta sottile",
            scheda = listOf(c(0xFF0B1522), c(0xFF03070D)), bordo = c(0xFF163150),
            quadrante = listOf(c(0xFF0E1D31), c(0xFF02050A)),
            tacche = c(0xFF7FB3FF), numeri = c(0xFFD6E6FF), testo = Color.White, tenue = c(0xFF6F8FB8),
            accento = c(0xFF3D8BFF), rosso = c(0xFFFF4D5E), perno = c(0xFF0A1424), carattere = Carattere.SOTTILE,
            scia = true, bagliore = true, vetro = 0f, segmenti = 20),
        Stile("aereo", "Aeronautico", "Strumento di bordo: cassa quadrata con viti, archi verde/giallo/rosso",
            scheda = listOf(c(0xFF262824), c(0xFF121310)), bordo = c(0xFF3A3D38),
            quadrante = listOf(c(0xFF151515), c(0xFF070707)), cornice = listOf(c(0xFF3A3D38), c(0xFF151613)), quadrata = true,
            tacche = c(0xFFF4F4F0), numeri = c(0xFFF4F4F0), testo = c(0xFFF4F4F0), tenue = c(0xFFBDBDB5),
            accento = c(0xFFF7F7F2), rosso = c(0xFFE5322A), perno = c(0xFF1C1C1C), ago = Ago.LARGO, carattere = Carattere.NERO,
            bande = true, vetro = 0.06f, riempi = c(0xFF2FBF4A)),
        Stile("notte", "Cabina notturna", "Tutto illuminato di rosso, come gli strumenti di notte in cabina",
            scheda = listOf(c(0xFF120606), c(0xFF050202)), bordo = c(0xFF3A1010),
            quadrante = listOf(c(0xFF140707), c(0xFF030101)), cornice = listOf(c(0xFF3B3B3B), c(0xFF151515)),
            tacche = c(0xFFFF4A3A), numeri = c(0xFFFF5A44), testo = c(0xFFFF6A50), tenue = c(0xFFA0362A),
            accento = c(0xFFFF8060), rosso = c(0xFFFFD24A), perno = c(0xFF1A0505), ago = Ago.BASTONE, carattere = Carattere.MEDIO,
            bagliore = true, vetro = 0.04f, segmenti = 16),
        Stile("lusso", "Lusso avorio", "Come un orologio di pregio: avorio guilloché, numeri con grazie, lancetta blu",
            scheda = listOf(c(0xFF2A2118), c(0xFF120E0A)), bordo = c(0xFF5A4A33),
            quadrante = listOf(c(0xFFFBF6EA), c(0xFFEFE5CF), c(0xFFD9CBA9)), cornice = listOf(Color.White, c(0xFFB8BEC4), c(0xFFFAFAFA), c(0xFF8D949B)),
            tacche = c(0xFF1D1A16), numeri = c(0xFF1D1A16), testo = c(0xFFF3E9D2), tenue = c(0xFFB9A77C),
            accento = c(0xFF1C3F8F), rosso = c(0xFFA3241C), perno = c(0xFF1C3F8F), ago = Ago.FRECCIA, carattere = Carattere.GRAZIE,
            decoro = Decoro.GUILLOCHE, vetro = 0.22f, riempi = c(0xFFC9B88F)),
        Stile("crono", "Cronografo", "Quadrante bianco da orologio sportivo, tacche nere fitte, lancetta rossa",
            scheda = listOf(c(0xFF22262A), c(0xFF0F1113)), bordo = c(0xFF464C52),
            quadrante = listOf(Color.White, c(0xFFE6E8EA)), cornice = listOf(c(0xFFDADDE0), c(0xFF6E757C), c(0xFFF2F3F4), c(0xFF50565C)),
            tacche = c(0xFF111111), numeri = c(0xFF111111), testo = Color.White, tenue = c(0xFF9AA1A8),
            accento = c(0xFFD7261E), rosso = c(0xFFD7261E), perno = c(0xFF111111), carattere = Carattere.MEDIO, vetro = 0.18f),
        Stile("inglese", "Classica inglese", "Verde corsa inglese, numeri crema, cornice cromata",
            scheda = listOf(c(0xFF14241C), c(0xFF07100B)), bordo = c(0xFF2C4A3A),
            quadrante = listOf(c(0xFF14523A), c(0xFF082A1D)), cornice = listOf(Color.White, c(0xFFA9B0B6), c(0xFFF0F2F3), c(0xFF6B7279)),
            tacche = c(0xFFEFE6CF), numeri = c(0xFFEFE6CF), testo = c(0xFFEFE6CF), tenue = c(0xFF9FB8A6),
            accento = c(0xFFEFE6CF), rosso = c(0xFFE0533A), perno = c(0xFF0A1F16), ago = Ago.BASTONE, carattere = Carattere.GRAZIE, vetro = 0.15f),
        Stile("sportivo", "Sportivo carbonio", "Fibra di carbonio, numeri corsivi, scia rossa che segue la lancetta",
            scheda = listOf(c(0xFF181818), c(0xFF060606)), bordo = c(0xFF333333),
            quadrante = listOf(c(0xFF1F1F1F), c(0xFF141414)), cornice = listOf(c(0xFFD7DBE0), c(0xFF70767D), c(0xFFC5CAD0)),
            tacche = Color.White, numeri = Color.White, testo = Color.White, tenue = c(0xFFA8A8A8),
            accento = c(0xFFFF2A12), rosso = c(0xFFFF2A12), perno = c(0xFF5A5F64), carattere = Carattere.NERO, corsivo = true,
            scia = true, bagliore = true, decoro = Decoro.CARBONIO, vetro = 0.07f, segmenti = 14),
        Stile("corsa", "Contagiri giallo", "Quadrante giallo da auto da corsa, numeri neri, lancetta rossa",
            scheda = listOf(c(0xFF1A1A1A), c(0xFF0A0A0A)), bordo = c(0xFF3D3D3D),
            quadrante = listOf(c(0xFFFFDC4A), c(0xFFE5B400)), cornice = listOf(c(0xFF2B2B2B), c(0xFF0D0D0D)),
            tacche = c(0xFF111111), numeri = c(0xFF111111), testo = c(0xFFFFD43A), tenue = c(0xFFB59A2A),
            accento = c(0xFFD10000), rosso = c(0xFFD10000), perno = c(0xFF111111), ago = Ago.CODINO, carattere = Carattere.NERO,
            vetro = 0.12f, riempi = c(0xFFFFD43A), segmenti = 10),
        Stile("pista", "Pista arancio", "Nero opaco con lancetta e scia arancioni, numeri stretti",
            scheda = listOf(c(0xFF141414), c(0xFF080808)), bordo = c(0xFF2F2A26),
            quadrante = listOf(c(0xFF1A1A1A), c(0xFF0A0A0A)), cornice = listOf(c(0xFF4A4A4A), c(0xFF1A1A1A)),
            anello = c(0xFFFF7A00), tacche = Color.White, numeri = Color.White, testo = Color.White, tenue = c(0xFF9A9A9A),
            accento = c(0xFFFF7A00), rosso = c(0xFFFF2D2D), perno = c(0xFF222222), carattere = Carattere.STRETTO, grassetto = true,
            scia = true, vetro = 0.05f, segmenti = 16),
        Stile("retro", "Retrò anni '70", "Come i primi Maggiolini e Golf: numeri crema, lancetta arancione con codino",
            scheda = listOf(c(0xFF1D1A14), c(0xFF0C0B08)), bordo = c(0xFF3A372F),
            quadrante = listOf(c(0xFF1D1C19), c(0xFF0A0A09)), cornice = listOf(c(0xFF2B2A26), c(0xFF0D0D0C)),
            tacche = c(0xFFEFE6CF), numeri = c(0xFFEFE6CF), testo = c(0xFFEFE6CF), tenue = c(0xFFA89F87),
            accento = c(0xFFF0742A), rosso = c(0xFFE0621F), perno = c(0xFF141414), ago = Ago.CODINO, carattere = Carattere.MEDIO, vetro = 0.12f),
        Stile("nautico", "Nautico ottone", "Cornice d'ottone, quadrante blu marina, numeri crema",
            scheda = listOf(c(0xFF14202E), c(0xFF070D15)), bordo = c(0xFF6B5420),
            quadrante = listOf(c(0xFF173159), c(0xFF0A1830)), cornice = listOf(c(0xFFF7E08A), c(0xFFA07A2A), c(0xFFF2D27A), c(0xFF6B4E16)),
            tacche = c(0xFFF3EBD3), numeri = c(0xFFF3EBD3), testo = c(0xFFF3EBD3), tenue = c(0xFFC9A85A),
            accento = c(0xFFE8C766), rosso = c(0xFFE0533A), perno = c(0xFFA07A2A), ago = Ago.FRECCIA, carattere = Carattere.GRAZIE, vetro = 0.16f),
        Stile("radica", "Radica e avorio", "Ammiraglia d'epoca: plancia in legno, quadrante crema, lancetta nera",
            scheda = listOf(c(0xFF6A4326), c(0xFF3A2112), c(0xFF5A3720)), bordo = c(0xFF8A5E36),
            quadrante = listOf(c(0xFFFFF8E8), c(0xFFEADBB8)), cornice = listOf(Color.White, c(0xFFAAB0B5), c(0xFFF4F5F6), c(0xFF73797F)),
            tacche = c(0xFF1A1612), numeri = c(0xFF1A1612), testo = c(0xFFFFF1D6), tenue = c(0xFFD9B98E),
            accento = c(0xFF1A1612), rosso = c(0xFFB3261E), perno = c(0xFF1A1612), ago = Ago.BASTONE, carattere = Carattere.GRAZIE,
            vetro = 0.2f, riempi = c(0xFFEADBB8)),
        Stile("titanio", "Titanio", "Metallo spazzolato grigio, numeri neri, lancetta arancione",
            scheda = listOf(c(0xFF2C3034), c(0xFF15181B)), bordo = c(0xFF50565C),
            quadrante = listOf(c(0xFFB9BEC3), c(0xFF6E747A)), cornice = listOf(c(0xFF3A3E42), c(0xFF15181B)),
            tacche = c(0xFF101214), numeri = c(0xFF101214), testo = c(0xFFE8EBEE), tenue = c(0xFF9EA5AC),
            accento = c(0xFFFF6A00), rosso = c(0xFFD7261E), perno = c(0xFF202326), ago = Ago.LARGO, carattere = Carattere.STRETTO, grassetto = true,
            decoro = Decoro.SPAZZOLATO, vetro = 0.1f, segmenti = 10),
        Stile("minimal", "Bianco minimal", "Chiaro e pulito, da leggere bene di giorno",
            scheda = listOf(c(0xFFF4F6F8), c(0xFFE3E7EB)), bordo = c(0xFFC9D0D6),
            quadrante = listOf(Color.White, c(0xFFF0F2F4)),
            tacche = c(0xFF5A6570), numeri = c(0xFF2A333C), testo = c(0xFF111820), tenue = c(0xFF6A7682),
            accento = c(0xFF1565C0), rosso = c(0xFFD32F2F), perno = c(0xFF111820), carattere = Carattere.SOTTILE, scia = true, vetro = 0f),
        Stile("radio", "Autoradio notte", "Come l'app dell'autoradio: blu notte, arco azzurro, numero grande al centro",
            scheda = listOf(c(0xFF0B1626), c(0xFF0B1626)), bordo = c(0xFF16263D),
            quadrante = listOf(c(0xFF0B1626), c(0xFF0B1626)),
            tacche = c(0xFF2C3E58), numeri = c(0xFF9BACC4), testo = c(0xFFEEF3FA), tenue = c(0xFF9BACC4),
            accento = c(0xFF00B0F0), rosso = c(0xFFFF5A4F), perno = c(0xFF0B1626), ago = Ago.NESSUNO, carattere = Carattere.APP,
            scia = true, vetro = 0f, numeroCentrale = true, maiuscolo = false),
        Stile("radiochiaro", "Autoradio giorno", "Come l'app dell'autoradio di giorno: bianco, arco blu, numero grande al centro",
            scheda = listOf(c(0xFFF3F6FA), c(0xFFF3F6FA)), bordo = c(0xFFDFE7F1),
            quadrante = listOf(c(0xFFF3F6FA), c(0xFFF3F6FA)),
            tacche = c(0xFFC3CEDC), numeri = c(0xFF465876), testo = c(0xFF001E50), tenue = c(0xFF465876),
            accento = c(0xFF0072BC), rosso = c(0xFFC3261C), perno = c(0xFFF3F6FA), ago = Ago.NESSUNO, carattere = Carattere.APP,
            scia = true, vetro = 0f, numeroCentrale = true, maiuscolo = false),
        Stile("moderno", "Moderno", "Digitale e pulito: arco che si riempie e numero grande al centro",
            scheda = listOf(c(0xFF18222D), c(0xFF131A22)), bordo = c(0xFF26323F),
            quadrante = listOf(c(0xFF18222D), c(0xFF131A22)),
            tacche = c(0xFF4A5868), numeri = c(0xFF93A1B0), testo = c(0xFFEEF2F6), tenue = c(0xFF8B98A5),
            accento = c(0xFF5B9DFF), rosso = c(0xFFF87171), perno = c(0xFF18222D), ago = Ago.NESSUNO,
            scia = true, vetro = 0f, numeroCentrale = true),
        Stile("neon", "Neon", "Notte in città: viola scuro, cifre ciano e fucsia luminose",
            scheda = listOf(c(0xFF140A22), c(0xFF07030D)), bordo = c(0xFF3D1E66),
            quadrante = listOf(c(0xFF1A0D2E), c(0xFF06020C)),
            anello = c(0xFFFF2BD6), tacche = c(0xFF35E7FF), numeri = c(0xFF8AF3FF), testo = c(0xFF8AF3FF), tenue = c(0xFFB06BD9),
            accento = c(0xFFFF2BD6), rosso = c(0xFFFFE14D), perno = c(0xFF1A0D2E), carattere = Carattere.MACCHINA,
            scia = true, bagliore = true, vetro = 0f, segmenti = 24),
        Stile("fosforo", "Fosforo verde", "Vecchio schermo radar: verde luminoso su nero, griglia",
            scheda = listOf(c(0xFF041006), c(0xFF010402)), bordo = c(0xFF0F3A16),
            quadrante = listOf(c(0xFF06180A), c(0xFF010402)), cornice = listOf(c(0xFF2A2F2B), c(0xFF0D100E)),
            tacche = c(0xFF39FF6A), numeri = c(0xFF5CFF86), testo = c(0xFF6BFF92), tenue = c(0xFF1F9A40),
            accento = c(0xFF39FF6A), rosso = c(0xFFFFE14D), perno = c(0xFF06180A), carattere = Carattere.MACCHINA,
            bagliore = true, decoro = Decoro.GRIGLIA, vetro = 0.05f, segmenti = 20),
        Stile("lcd", "LCD anni '80", "Cifre ambra a cristalli liquidi, numero grande al centro, barre a tacche",
            scheda = listOf(c(0xFF1A1206), c(0xFF0B0702)), bordo = c(0xFF4A3410),
            quadrante = listOf(c(0xFF1E1507), c(0xFF0A0602)), cornice = listOf(c(0xFF3A3530), c(0xFF151210)),
            tacche = c(0xFFFFB000), numeri = c(0xFFFFC040), testo = c(0xFFFFB000), tenue = c(0xFF9A6A10),
            accento = c(0xFFFFB000), rosso = c(0xFFFF4A1A), perno = c(0xFF1E1507), ago = Ago.NESSUNO, carattere = Carattere.MACCHINA,
            scia = true, bagliore = true, vetro = 0.04f, numeroCentrale = true, segmenti = 20),
    )

    private val perId = tutti.associateBy { it.id }
    /** L'autoradio usa di suo lo stile con i suoi colori. */
    var perRadio = false
    fun di(id: String?): Stile = perId[id] ?: perId.getValue(if (perRadio) (if (C.chiaro) "radiochiaro" else "radio") else if (C.chiaro) "minimal" else PREDEFINITO)
}
