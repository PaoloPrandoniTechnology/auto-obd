package org.prandoni.autoobd

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

enum class Tipo(val nome: String) { LANCETTA("Lancetta"), NUMERICO("Numerico"), BARRA("Barra"), GRAFICO("Grafico"), SPIA("Spia") }

/** Uno strumento sulla griglia: posizione e dimensione in celle ([Griglia.COLONNE] colonne). min/max/rosso null = predefiniti del sensore.
 *  [stile] null = quello della pagina. */
data class Strumento(val sensore: String, val tipo: Tipo, val x: Int, val y: Int, val w: Int, val h: Int,
                     val min: Double? = null, val max: Double? = null, val rossoDa: Double? = null, val dec: Int? = null,
                     val id: String = UUID.randomUUID().toString(), val stile: String? = null) {
    fun sovrappone(o: Strumento) = id != o.id && x < o.x + o.w && o.x < x + w && y < o.y + o.h && o.y < y + h
}

/** [stile] null = stile predefinito (Golf 7). */
data class Pagina(val nome: String, val strumenti: List<Strumento>, val id: String = UUID.randomUUID().toString(), val stile: String? = null)

object Griglia {
    /** 12 sul telefono in verticale; l'autoradio, larga, ne usa 24. */
    var COLONNE = 12
    /** Pagina intera senza scorrere (autoradio): le celle si adattano anche all'altezza. */
    var adattaAltezza = false
    const val MIN = 2

    /** Lo strumento sta nella griglia e non tocca gli altri. */
    fun valido(s: Strumento, altri: List<Strumento>) =
        s.x >= 0 && s.y >= 0 && s.w >= MIN && s.h >= MIN && s.x + s.w <= COLONNE && altri.none { s.sovrappone(it) }

    /** Primo posto libero (riga per riga) per uno strumento w×h. */
    fun libero(altri: List<Strumento>, w: Int, h: Int): Pair<Int, Int> {
        var y = 0
        while (true) {
            for (x in 0..COLONNE - w) {
                val prova = Strumento("", Tipo.NUMERICO, x, y, w, h, id = "nuovo")
                if (valido(prova, altri)) return x to y
            }
            y++
        }
    }

    /** Righe occupate (per l'altezza della pagina). */
    fun righe(l: List<Strumento>) = l.maxOfOrNull { it.y + it.h } ?: 0
}

/** Salvataggio della plancia in files/plancia.json. */
object Plance {
    private const val VERSIONE = 2   // 2 = 2.4, consumi in km/l

    fun aJson(pagine: List<Pagina>): String = JSONObject().put("versione", VERSIONE).put("pagine", JSONArray().apply {
        pagine.forEach { p ->
            put(JSONObject().put("id", p.id).put("nome", p.nome).putOpt("stile", p.stile).put("strumenti", JSONArray().apply {
                p.strumenti.forEach { s ->
                    put(JSONObject().put("id", s.id).put("sensore", s.sensore).put("tipo", s.tipo.name)
                        .put("x", s.x).put("y", s.y).put("w", s.w).put("h", s.h)
                        .putOpt("min", s.min).putOpt("max", s.max).putOpt("rossoDa", s.rossoDa).putOpt("dec", s.dec).putOpt("stile", s.stile))
                }
            }))
        }
    }).toString(1)

    fun daJson(t: String): List<Pagina> {
        val radice = JSONObject(t)
        val vecchia = radice.optInt("versione", 1) < 2       // pagine salvate prima della 2.4: l/100 → km/l
        val pa = radice.getJSONArray("pagine")
        return (0 until pa.length()).map { i ->
            val p = pa.getJSONObject(i)
            val sa = p.getJSONArray("strumenti")
            Pagina(p.getString("nome"), (0 until sa.length()).map { j ->
                val s = sa.getJSONObject(j)
                fun d(k: String) = if (s.has(k) && !s.isNull(k)) s.getDouble(k) else null
                val nome = s.getString("sensore")
                val cambia = vecchia && nome in Hud.IN_KML      // scala diversa: min/max/rosso tornano quelli del sensore
                Strumento(if (cambia) Hud.inKmLitro(nome) else nome, Tipo.valueOf(s.getString("tipo")), s.getInt("x"), s.getInt("y"),
                    s.getInt("w"), s.getInt("h"), if (cambia) null else d("min"), if (cambia) null else d("max"),
                    if (cambia) null else d("rossoDa"), d("dec")?.toInt(), s.getString("id"), s.optString("stile").ifEmpty { null })
            }, p.getString("id"), p.optString("stile").ifEmpty { null })
        }
    }

    fun leggi(dir: File, partenza: () -> List<Pagina> = ::partenza): List<Pagina> {
        val f = File(dir, "plancia.json")
        if (!f.exists()) return partenza()
        return try { daJson(f.readText()).ifEmpty { partenza() } }
        catch (e: Exception) { f.copyTo(File(dir, "plancia.rotto.json"), true); partenza() }
    }

    fun salva(dir: File, pagine: List<Pagina>) {
        val tmp = File(dir, "plancia.json.tmp")
        tmp.writeText(aJson(pagine)); tmp.renameTo(File(dir, "plancia.json"))
    }

    fun partenza() = listOf(
        Pagina("Guida", listOf(
            Strumento("velocita", Tipo.LANCETTA, 0, 0, 6, 6),
            Strumento("giri", Tipo.LANCETTA, 6, 0, 6, 6, rossoDa = 5500.0),
            Strumento("temp_liquido", Tipo.NUMERICO, 0, 6, 4, 3),
            Strumento("km_l", Tipo.NUMERICO, 4, 6, 4, 3),
            Strumento("km_viaggio", Tipo.NUMERICO, 8, 6, 4, 3),
            Strumento("carburante", Tipo.BARRA, 0, 9, 8, 2),
            Strumento("spia", Tipo.SPIA, 8, 9, 4, 2),
        )),
        Pagina("Motore", listOf(
            Strumento("turbo", Tipo.LANCETTA, 0, 0, 6, 6, rossoDa = 1.2),
            Strumento("carico", Tipo.LANCETTA, 6, 0, 6, 6),
            Strumento("pedale", Tipo.BARRA, 0, 6, 6, 2),
            Strumento("farfalla", Tipo.BARRA, 6, 6, 6, 2),
            Strumento("anticipo", Tipo.NUMERICO, 0, 8, 4, 3),
            Strumento("lambda", Tipo.NUMERICO, 4, 8, 4, 3),
            Strumento("pressione_benzina", Tipo.NUMERICO, 8, 8, 4, 3),
            Strumento("giri", Tipo.GRAFICO, 0, 11, 12, 3),
        )),
        Pagina("Diagnosi", listOf(
            Strumento("tensione_ecu", Tipo.LANCETTA, 0, 0, 6, 6),
            Strumento("temp_catalizzatore", Tipo.LANCETTA, 6, 0, 6, 6, rossoDa = 800.0),
            Strumento("temp_aria", Tipo.NUMERICO, 0, 6, 4, 3),
            Strumento("temp_esterna", Tipo.NUMERICO, 4, 6, 4, 3),
            Strumento("tensione_batteria", Tipo.NUMERICO, 8, 6, 4, 3),
            Strumento("trim_breve", Tipo.GRAFICO, 0, 9, 6, 3),
            Strumento("trim_lungo", Tipo.GRAFICO, 6, 9, 6, 3),
            Strumento("sonda1_v", Tipo.GRAFICO, 0, 12, 6, 3),
            Strumento("sonda2_v", Tipo.GRAFICO, 6, 12, 6, 3),
        )),
    )
}
