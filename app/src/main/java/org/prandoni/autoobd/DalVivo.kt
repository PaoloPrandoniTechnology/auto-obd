package org.prandoni.autoobd

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Valori dal vivo che il servizio pubblica una volta al secondo per la plancia. */
object DalVivo {
    private val _stato = MutableStateFlow(Istante())
    val stato: StateFlow<Istante> = _stato
    fun pubblica(i: Istante) { _stato.value = i }
    fun azzera() { _stato.value = Istante(); passaggio.value = null }

    /** Ultimo casello attraversato nel viaggio in corso. */
    val passaggio = MutableStateFlow<Passaggio?>(null)
}
