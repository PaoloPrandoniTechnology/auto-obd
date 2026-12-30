package org.prandoni.autoobd

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import java.util.Locale

/** Sintesi vocale: motore Google (voci neurali, più naturali) se installato, se no quello del telefono. */
object Voce {
    private const val GOOGLE = "com.google.android.tts"

    /** [pronta] riceve la voce già impostata in italiano, o null se l'italiano non c'è. */
    fun crea(ctx: Context, pronta: (TextToSpeech?) -> Unit): TextToSpeech {
        lateinit var t: TextToSpeech
        t = TextToSpeech(ctx, { st -> pronta(if (st == TextToSpeech.SUCCESS && imposta(ctx, t)) t else null) }, GOOGLE)
        return t
    }

    /** Voci italiane installate, prima le migliori. */
    fun italiane(t: TextToSpeech): List<Voice> = t.voices.orEmpty()
        .filter { it.locale.language == "it" && TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features }
        .sortedWith(compareBy({ it.isNetworkConnectionRequired }, { -it.quality }, { it.name }))

    /** Come appare nel menu: "it-it-x-itb-local · qualità alta". */
    fun etichetta(v: Voice) = v.name + " · qualità " + when {
        v.quality >= Voice.QUALITY_VERY_HIGH -> "molto alta"; v.quality >= Voice.QUALITY_HIGH -> "alta"
        v.quality >= Voice.QUALITY_NORMAL -> "normale"; else -> "bassa" } + if (v.isNetworkConnectionRequired) " · serve internet" else ""

    /** La voce scelta nelle impostazioni; se non c'è, la migliore senza rete (in auto la linea va e viene). Si richiama prima di ogni frase. */
    fun imposta(ctx: Context, t: TextToSpeech): Boolean {
        val l = italiane(t)
        val v = l.firstOrNull { it.name == Impostazioni(ctx).voceNome } ?: l.firstOrNull()
        if (v == null || t.setVoice(v) != TextToSpeech.SUCCESS) { if (t.setLanguage(Locale.ITALIAN) < 0) return false }
        return true
    }
}

/** Gli allarmi detti come li direbbe una persona seduta accanto. */
object Frasi {
    private val UNITA = mapOf("°C" to "gradi", "V" to "volt", "%" to "per cento", "km/h" to "chilometri all'ora", "giri" to "giri",
        "l/100" to "litri ogni cento chilometri", "km/l" to "chilometri con un litro", "l/h" to "litri all'ora", "km" to "chilometri",
        "kPa" to "chilopascal", "s" to "secondi", "min" to "minuti", "bar" to "bar", "°" to "gradi")

    private fun n(v: Double, dec: Int) = "%.${dec}f".format(Locale.ITALY, v)

    fun di(a: Allarme, valore: Double?): String {
        val s = Sensori.di(a.sensore)
        val x = if (valore != null && s != null && !s.sino) n(valore, s.dec) else null
        return when (a.id) {
            "liquido" -> "Attenzione, il motore si sta scaldando troppo" + (x?.let { ": il liquido è a $it gradi" } ?: "") +
                ". Se puoi, accosta e lascialo raffreddare."
            "carica" -> "La batteria non si sta caricando" + (x?.let { ", è a $it volt" } ?: "") + ". Fai controllare l'alternatore appena puoi."
            "scarica" -> "La batteria è un po' scarica" + (x?.let { ", siamo a $it volt" } ?: "") + ". Meglio fare un giro lungo per ricaricarla."
            "spia" -> "Si è accesa la spia del motore. Quando sei fermo, guarda i codici di errore nell'app."
            "freddo" -> "Vacci piano con i giri, il motore è ancora freddo."
            "riserva" -> "Sei in riserva" + (x?.let { ", è rimasto il $it per cento di benzina" } ?: "") + ". Fermati a fare il pieno appena puoi."
            else -> "Attenzione: ${a.nome.replaceFirstChar { it.lowercase() }}" +
                (x?.let { ", siamo a $it ${UNITA[s!!.unita] ?: s.unita}" } ?: "") + "."
        }
    }
}
