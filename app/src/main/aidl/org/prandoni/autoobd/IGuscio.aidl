package org.prandoni.autoobd;

import android.os.ParcelFileDescriptor;

/** Quello che Auto OBD fa coi permessi del terminale (GuscioServizio). I testi di ritorno sono "" se è andata, se no il motivo. */
interface IGuscio {
    void destroy() = 16777114;      // numero fisso, lo chiama Shizuku
    /** Schermo per la radio: ogni pezzo esce preceduto dalla lunghezza. */
    ParcelFileDescriptor schermo(int larghezza, int altezza, int dpi) = 1;
    void schermoVia() = 2;
    String apri(String attivita) = 3;
    /** Punti: identificativo, x e y in decimillesimi dello schermo, uno dopo l'altro. */
    oneway void tocco(int azione, in int[] punti) = 4;
    oneway void tasto(int codice) = 5;
    ParcelFileDescriptor audio() = 6;
    void audioVia() = 7;
    /** 0 spento, 1 acceso a 2,4 GHz, 2 acceso a 5 GHz. */
    String hotspot(int banda) = 8;
    String androidAuto(boolean su) = 9;
    /** Nessuna app visibile sullo schermo della radio. */
    boolean vuoto() = 10;
    /** Col telefono addormentato Android non disegna le app sullo schermo della radio. Resta bloccato. */
    void svegliati() = 11;
    /** Butta lo schermo della radio: il prossimo nasce nuovo. */
    void schermoNuovo() = 12;
    /** Com'è messo lo schermo della radio, per il diario. */
    String stato() = 13;
    /** App aperte sullo schermo della radio, una per riga, quella davanti per prima: "numero pacchetto". */
    String aperte() = 14;
    void chiudi(int numero) = 15;
    /** Con la radio collegata il telefono non dorme mai, col pannello spento: le app sulla radio non si fermano e il telefono non si blocca. */
    void tieniSveglio(boolean su) = 16;
    /** HUD aperto sul telefono: il pannello deve restare acceso, si riflette sul parabrezza. */
    void hud(boolean su) = 17;
    /** Tutto spento, ma il processo resta: lo usa il nostro avvio, che senza Wi-Fi non potrebbe riaccenderlo. */
    void riposa() = 18;
}
