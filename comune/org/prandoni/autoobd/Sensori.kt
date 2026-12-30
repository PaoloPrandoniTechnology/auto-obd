package org.prandoni.autoobd

/** Un sensore che si può mettere sulla plancia. [pid] = PID del modo 01 (null se calcolato o dal telefono). */
data class Sensore(val id: String, val nome: String, val unita: String, val min: Double, val max: Double,
                   val dec: Int = 0, val pid: Int? = null, val sino: Boolean = false)

object Sensori {
    // id = nome del campo che il servizio scrive (gli stessi di InfluxDB)
    val tutti = listOf(
        Sensore("velocita", "Velocità", "km/h", 0.0, 240.0, 0, 0x0D),
        Sensore("giri", "Giri motore", "giri", 0.0, 7000.0, 0, 0x0C),
        Sensore("turbo", "Pressione turbo", "bar", -1.0, 1.5, 2),
        Sensore("carico", "Carico motore", "%", 0.0, 100.0, 0, 0x04),
        Sensore("carico_assoluto", "Carico assoluto", "%", 0.0, 200.0, 0, 0x43),
        Sensore("pedale", "Pedale acceleratore", "%", 0.0, 100.0, 0, 0x49),
        Sensore("farfalla", "Farfalla", "%", 0.0, 100.0, 0, 0x11),
        Sensore("farfalla_comandata", "Farfalla comandata", "%", 0.0, 100.0, 0, 0x4C),
        Sensore("map", "Pressione collettore", "kPa", 0.0, 255.0, 0, 0x0B),
        Sensore("pressione_baro", "Pressione atmosferica", "kPa", 70.0, 110.0, 0, 0x33),
        Sensore("temp_liquido", "Temperatura liquido", "°C", 40.0, 130.0, 0, 0x05),
        Sensore("temp_aria", "Temperatura aria aspirata", "°C", -20.0, 80.0, 0, 0x0F),
        Sensore("temp_esterna", "Temperatura esterna", "°C", -20.0, 45.0, 0, 0x46),
        Sensore("temp_catalizzatore", "Temperatura catalizzatore", "°C", 0.0, 900.0, 0, 0x3C),
        Sensore("carburante", "Carburante", "%", 0.0, 100.0, 0, 0x2F),
        Sensore("tensione_ecu", "Tensione centralina", "V", 10.0, 15.5, 1, 0x42),
        Sensore("tensione_batteria", "Tensione batteria", "V", 10.0, 15.5, 1),
        Sensore("anticipo", "Anticipo accensione", "°", -20.0, 50.0, 0, 0x0E),
        Sensore("trim_breve", "Correzione breve", "%", -25.0, 25.0, 1, 0x06),
        Sensore("trim_lungo", "Correzione lunga", "%", -25.0, 25.0, 1, 0x07),
        Sensore("lambda", "Lambda comandata", "λ", 0.7, 1.3, 2, 0x44),
        Sensore("sonda1_v", "Sonda lambda 1", "V", 0.0, 1.3, 2, 0x14),
        Sensore("sonda2_v", "Sonda lambda 2", "V", 0.0, 1.3, 2, 0x15),
        Sensore("pressione_benzina", "Pressione benzina", "bar", 0.0, 200.0, 0, 0x23),
        Sensore("tempo_avvio", "Tempo dall'avvio", "s", 0.0, 7200.0, 0, 0x1F),
        Sensore("consumo_lh", "Consumo orario", "l/h", 0.0, 30.0, 1),
        Sensore("consumo_l100", "Consumo istantaneo", "l/100", 0.0, 30.0, 1),
        Sensore("consumo_medio", "Consumo medio viaggio", "l/100", 0.0, 20.0, 1),
        Sensore("km_l", "Km al litro", "km/l", 0.0, 30.0, 1),
        Sensore("km_l_medio", "Km al litro del viaggio", "km/l", 0.0, 30.0, 1),
        Sensore("km_viaggio", "Km del viaggio", "km", 0.0, 500.0, 1),
        Sensore("costo_viaggio", "Costo del viaggio", "€", 0.0, 100.0, 2),
        Sensore("durata_min", "Durata del viaggio", "min", 0.0, 300.0, 0),
        Sensore("motore_acceso_s", "Motore acceso da", "s", 0.0, 3600.0, 0),
        Sensore("motore_spento_s", "Motore spento da", "s", 0.0, 3600.0, 0),
        Sensore("vel_gps", "Velocità GPS", "km/h", 0.0, 240.0, 0),
        Sensore("batteria_telefono", "Batteria telefono", "%", 0.0, 100.0, 0),
        Sensore("spia", "Spia motore", "", 0.0, 1.0, 0, sino = true),
        Sensore("dongle", "Dongle collegato", "", 0.0, 1.0, 0, sino = true),
        Sensore("allarme", "Allarme attivo", "", 0.0, 1.0, 0, sino = true),
    )
    private val perId = tutti.associateBy { it.id }
    fun di(id: String) = perId[id]

    // sulla radio le scritte non scendono sotto 20: nei riquadri piccoli ci stanno solo nomi corti; unità e posizione dicono il resto
    private val brevi = mapOf("giri" to "Giri", "turbo" to "Turbo", "carico" to "Carico", "carico_assoluto" to "Carico ass.", "pedale" to "Pedale",
        "farfalla_comandata" to "Farfalla com.", "map" to "Collettore", "pressione_baro" to "Barometro", "temp_liquido" to "Liquido",
        "temp_aria" to "Aria aspirata", "temp_esterna" to "Esterna", "temp_catalizzatore" to "Catalizzatore", "tensione_ecu" to "Centralina",
        "tensione_batteria" to "Batteria", "anticipo" to "Anticipo", "trim_breve" to "Corr. breve", "trim_lungo" to "Corr. lunga",
        "sonda1_v" to "Sonda 1", "sonda2_v" to "Sonda 2", "pressione_benzina" to "Press. benzina", "tempo_avvio" to "Dall'avvio",
        "consumo_lh" to "Litri/ora", "consumo_l100" to "Consumo", "consumo_medio" to "Media viaggio", "km_l" to "Km/l",
        "km_l_medio" to "Km/l viaggio", "km_viaggio" to "Km viaggio", "costo_viaggio" to "Spesa viaggio", "durata_min" to "Durata",
        "motore_acceso_s" to "Motore acceso", "motore_spento_s" to "Motore spento", "vel_gps" to "Vel. GPS", "batteria_telefono" to "Telefono",
        "dongle" to "Dongle", "allarme" to "Allarme")
    /** Lo stesso sensore col nome corto, per i riquadri della radio. */
    fun breve(s: Sensore) = brevi[s.id]?.let { s.copy(nome = it) } ?: s

    /** Sensori utilizzabili: quelli della centralina solo se dichiarati supportati (se non si sa ancora, tutti). */
    fun disponibili(supportati: Set<Int>) = tutti.filter { it.pid == null || supportati.isEmpty() || it.pid in supportati }
}

/** Valori di un momento, quelli che la plancia disegna. */
data class Istante(val valori: Map<String, Double> = emptyMap(), val allarmi: Set<String> = emptySet(),
                   val ora: Long = 0, val inViaggio: Boolean = false)
