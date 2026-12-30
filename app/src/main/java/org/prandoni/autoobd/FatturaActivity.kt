package org.prandoni.autoobd

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import java.text.SimpleDateFormat
import java.util.Locale

/**
 * Dal lettore PDF: Condividi → Auto OBD. Manda le fatture UnipolMove a casa e mostra il risultato in una finestrella
 * sopra il lettore; alla chiusura si torna dov'era.
 */
class FatturaActivity : Activity() {
    private var finestra: AlertDialog? = null

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        val uri = when (intent.action) {
            Intent.ACTION_SEND -> listOfNotNull(intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java))
            Intent.ACTION_SEND_MULTIPLE -> intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java) ?: emptyList()
            else -> emptyList()
        }.filter { it.scheme == "content" }
        if (uri.isEmpty()) mostra("Nessun PDF", "Dal lettore PDF usa Condividi e scegli Auto OBD.") else manda(uri)
    }

    override fun onDestroy() { finestra?.setOnDismissListener(null); finestra?.dismiss(); super.onDestroy() }

    private fun mostra(titolo: String, testo: String, chiudibile: Boolean = true, riprova: (() -> Unit)? = null) {
        if (isFinishing || isDestroyed) return
        finestra?.setOnDismissListener(null); finestra?.dismiss()
        val d = AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(titolo).setMessage(testo).setCancelable(chiudibile)
            .apply {
                if (chiudibile) setPositiveButton("Chiudi", null)
                if (riprova != null) setNeutralButton("Riprova") { _, _ -> finestra?.setOnDismissListener(null); riprova() }
            }.create()
        d.setOnDismissListener { finish() }
        d.show()
        finestra = d
    }

    private fun manda(uri: List<Uri>) {
        mostra(if (uri.size == 1) "Leggo la fattura…" else "Leggo ${uri.size} fatture…", "Va a casa, pochi secondi.", chiudibile = false)
        Thread {
            val daRifare = ArrayList<Uri>()
            val esiti = uri.map { u ->
                try {
                    racconta(Pedaggi.manda(applicationContext, leggi(u)))
                } catch (e: Pedaggi.Rifiutata) { "$NO Non registrata: ${e.message}."
                } catch (e: TroppoGrande) { "$NO File troppo grande: non sembra una fattura."
                } catch (e: Exception) {
                    Diario.scrivi(applicationContext, "fattura non mandata: $e")
                    daRifare += u
                    if (e is java.net.SocketTimeoutException) "$NO Casa non ha risposto in tempo: forse l'ha registrata lo stesso. Riprova: mandarla due volte non crea doppioni."
                    else "$NO Non riuscito (${e.message}). Controlla la rete e riprova: mandarla due volte non crea doppioni."
                }
            }
            runOnUiThread {
                mostra(if (esiti.none { it.startsWith(NO) }) "Pedaggi registrati" else "Controlla", esiti.joinToString("\n\n"),
                    riprova = if (daRifare.isEmpty()) null else ({ manda(daRifare) }))
            }
        }.start()
    }

    private class TroppoGrande : Exception()
    private companion object { const val NO = "Errore." }      // testo, non simboli: su Samsung ✓ e ✕ diventano emoji colorate

    private fun leggi(u: Uri): ByteArray = contentResolver.openInputStream(u)!!.use { f ->
        val max = 5 * 1024 * 1024       // come il ricevitore
        f.readNBytes(max + 1).also { if (it.size > max) throw TroppoGrande() }
    }

    private fun racconta(f: Fattura): String {
        fun g(d: String) = try { SimpleDateFormat("d MMM yyyy", Locale.ITALY).format(SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).parse(d)!!) } catch (e: Exception) { d }
        fun e(x: Double) = "%.2f €".format(Locale.ITALY, x)
        if (f.dal.isEmpty()) return "Fattura ${f.numero} registrata a casa. Nel telefono arriva al prossimo aggiornamento."
        return "Passaggi dal ${g(f.dal)} al ${g(f.al)}\nGolf: ${e(f.totaleGolf)}, ${f.golf.size} addebiti\nCanone e servizi: ${e(f.canone)}" +
            if (f.altraAuto > 0) "\nAltra auto, a parte: ${e(f.altraAuto)}" else ""
    }
}
