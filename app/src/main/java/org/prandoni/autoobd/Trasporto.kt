package org.prandoni.autoobd

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothSocket
import android.content.Context
import java.io.IOException
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Nessun dongle: ogni domanda fallisce, così il viaggio va avanti col GPS e intanto lo cerca (pulsante dimenticato). */
object Muto : Trasporto {
    override fun comando(cmd: String, timeoutMs: Long): String? = throw IOException("dongle spento")
    override fun chiudi() {}
    override val nome = "nessuno"
}

/** Canale seriale verso l'ELM327: si scrive un comando, si legge fino al prompt '>'. */
interface Trasporto {
    fun comando(cmd: String, timeoutMs: Long): String?   // null = nessun prompt entro il tempo
    fun chiudi()
    val nome: String
}

/**
 * Una domanda alla volta. Se la risposta tarda (succede mentre l'autoradio scarica la rubrica via Bluetooth) prima della domanda dopo si
 * aspetta e si butta: il 20/12/2026 ogni risposta era finita alla domanda seguente, e il protocollo 6 era diventato "T".
 * L'ELM risponde sempre qualcosa, anche a quadro spento: se tace ancora, il collegamento è morto e va riaperto.
 */
abstract class Canale : Trasporto {
    private var inRitardo = false
    protected abstract fun manda(cmd: String)
    protected abstract fun aspetta(ms: Long): String?   // fino al prompt; null = non ancora, quello già arrivato resta da parte

    @Synchronized final override fun comando(cmd: String, timeoutMs: Long): String? {
        if (inRitardo) { aspetta(RITARDO) ?: throw IOException("il dongle non risponde"); inRitardo = false }
        manda(cmd)
        return aspetta(timeoutMs).also { inRitardo = it == null }
    }

    private companion object { const val RITARDO = 6000L }
}

@SuppressLint("MissingPermission")
class Spp private constructor(private val s: BluetoothSocket) : Canale() {
    override val nome = "Bluetooth classico"
    private val ricevuto = StringBuilder()
    @Volatile private var chiuso = false

    override fun manda(cmd: String) {
        val inp = s.inputStream
        while (inp.available() > 0) inp.read()                 // svuota avanzi del comando prima
        ricevuto.setLength(0)
        s.outputStream.write((cmd + "\r").toByteArray()); s.outputStream.flush()
    }

    override fun aspetta(ms: Long): String? {
        val inp = s.inputStream
        val fine = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < fine) {
            if (chiuso) throw IOException("dongle scollegato")
            if (inp.available() > 0) {
                val c = inp.read()
                if (c < 0) throw IOException("canale chiuso")
                if (c == '>'.code) return ricevuto.toString()
                ricevuto.append(c.toChar())
            } else Thread.sleep(5)
        }
        return null
    }

    override fun chiudi() { chiuso = true; try { s.close() } catch (_: IOException) {} }

    companion object {
        private val UUID_SPP: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")

        /** Prova il collegamento sicuro, poi quello "insecure" che molti cloni ELM327 vogliono. */
        fun apri(d: BluetoothDevice): Spp {
            var errore: IOException? = null
            for (crea in listOf(d::createRfcommSocketToServiceRecord, d::createInsecureRfcommSocketToServiceRecord)) {
                val s = crea(UUID_SPP)
                try { s.connect(); return Spp(s) } catch (e: IOException) { errore = e; try { s.close() } catch (_: IOException) {} }
            }
            throw errore!!
        }
    }
}

@SuppressLint("MissingPermission")
class Ble private constructor() : Canale() {
    override val nome = "BLE"
    private lateinit var gatt: BluetoothGatt
    private var scrivi: BluetoothGattCharacteristic? = null
    private val ricevuto = StringBuilder()
    private val lock = Object()
    private val pronto = CountDownLatch(1)
    @Volatile private var chiuso = false

    private val cb = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, stato: Int) {
            if (stato == BluetoothProfile.STATE_CONNECTED) g.discoverServices()
            else { chiuso = true; pronto.countDown(); synchronized(lock) { lock.notifyAll() } }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            val tutte = g.services.flatMap { it.characteristics }
            val NOTIFY = BluetoothGattCharacteristic.PROPERTY_NOTIFY
            val WRITE = BluetoothGattCharacteristic.PROPERTY_WRITE or BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE
            fun corto(c: BluetoothGattCharacteristic) = c.uuid.toString().substring(4, 8)
            // UUID noti dei dongle ELM327 BLE (FFF0, FFE0 stile HM-10, 18F0); altrimenti (es. Vgate con UUID a 128 bit)
            // una caratteristica che fa sia notify sia write, o notify + write dello stesso servizio
            val notifica = listOf("fff1", "ffe1", "2af0").firstNotNullOfOrNull { u -> tutte.firstOrNull { corto(it) == u } }
                ?: tutte.firstOrNull { it.properties and NOTIFY != 0 && it.properties and WRITE != 0 }
                ?: tutte.firstOrNull { c -> c.properties and NOTIFY != 0 && c.service.characteristics.any { it.properties and WRITE != 0 } }
            val w = listOf("fff2", "ffe1", "2af1").firstNotNullOfOrNull { u -> tutte.firstOrNull { corto(it) == u } }
                ?: notifica?.takeIf { it.properties and WRITE != 0 }
                ?: notifica?.service?.characteristics?.firstOrNull { it.properties and WRITE != 0 }
            if (notifica == null || w == null) { pronto.countDown(); return }
            scrivi = w
            g.setCharacteristicNotification(notifica, true)
            notifica.getDescriptor(UUID.fromString("00002902-0000-1000-8000-00805f9b34fb"))
                ?.let { g.writeDescriptor(it, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE) }
        }

        override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) = pronto.countDown()

        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) {
            synchronized(lock) { ricevuto.append(String(value, Charsets.US_ASCII)); lock.notifyAll() }
        }
    }

    override fun manda(cmd: String) {
        if (chiuso) throw IOException("BLE scollegato")
        val w = scrivi ?: throw IOException("BLE senza caratteristica di scrittura")
        synchronized(lock) { ricevuto.setLength(0) }
        val tipo = if (w.properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE != 0)
            BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE else BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
        gatt.writeCharacteristic(w, (cmd + "\r").toByteArray(), tipo)
    }

    override fun aspetta(ms: Long): String? {
        val fine = System.currentTimeMillis() + ms
        synchronized(lock) {
            while (true) {
                val i = ricevuto.indexOf(">")
                if (i >= 0) return ricevuto.substring(0, i)
                val resto = fine - System.currentTimeMillis()
                if (chiuso) throw IOException("BLE scollegato")
                if (resto <= 0) return null
                lock.wait(resto)
            }
        }
    }

    override fun chiudi() { chiuso = true; try { gatt.disconnect(); gatt.close() } catch (_: Exception) {} }

    companion object {
        fun apri(ctx: Context, d: BluetoothDevice): Ble {
            val b = Ble()
            b.gatt = d.connectGatt(ctx, false, b.cb, BluetoothDevice.TRANSPORT_LE)
            if (!b.pronto.await(15, TimeUnit.SECONDS) || b.chiuso || b.scrivi == null) {
                b.chiudi(); throw IOException("BLE: servizio seriale non trovato o dongle spento")
            }
            return b
        }
    }
}

/** Sceglie il trasporto: BLE se il dongle è stato scelto dalla ricerca BLE, altrimenti classico (i "dual mode" ripiegano su BLE). */
@SuppressLint("MissingPermission")
fun apriTrasporto(ctx: Context, d: BluetoothDevice, ble: Boolean): Trasporto =
    if (ble) Ble.apri(ctx, d)
    else try { Spp.apri(d) } catch (e: IOException) {
        if (d.type == BluetoothDevice.DEVICE_TYPE_DUAL) Ble.apri(ctx, d) else throw e
    }
