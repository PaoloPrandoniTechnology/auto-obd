package org.prandoni.autoobd

import java.util.Locale

/** Righe InfluxDB line protocol. I numeri sono sempre decimali (mai "i"), i testi tra virgolette. */
object Linea {
    private fun tag(s: String) = s.replace("\\", "\\\\").replace(",", "\\,").replace(" ", "\\ ").replace("=", "\\=")

    fun riga(misura: String, tag: Map<String, String>, campi: Map<String, Any?>, ms: Long): String? {
        val c = campi.mapNotNull { (k, v) ->
            when (v) {
                is Number -> v.toDouble().takeIf { it.isFinite() }?.let { "$k=${String.format(Locale.ROOT, "%s", it)}" }
                is String -> "$k=\"" + v.replace("\\", "\\\\").replace("\"", "\\\"").replace('\n', ' ') + "\""
                is Boolean -> "$k=${if (v) "1.0" else "0.0"}"
                else -> null
            }
        }
        if (c.isEmpty()) return null
        val t = tag.filterValues { it.isNotEmpty() }.entries.joinToString("") { ",${it.key}=${tag(it.value)}" }
        return "$misura$t ${c.joinToString(",")} $ms"
    }
}
