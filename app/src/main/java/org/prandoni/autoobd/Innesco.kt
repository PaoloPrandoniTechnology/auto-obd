package org.prandoni.autoobd

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Il telefono si è collegato a un dispositivo Bluetooth: se è l'autoradio, parte il viaggio. */
class Innesco : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val d = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java) ?: return
        val imp = Impostazioni(ctx)
        if (d.address != imp.autoradio) {
            // un'altra auto (un noleggio): Android Auto, spento per la Golf, torna acceso; al prossimo collegamento con la Golf si rispegne
            val c = try { d.bluetoothClass?.deviceClass } catch (_: SecurityException) { null }
            if (imp.aaSpenta && (c == BluetoothClass.Device.AUDIO_VIDEO_CAR_AUDIO || c == BluetoothClass.Device.AUDIO_VIDEO_HANDSFREE))
                Guscio.fai(ctx) { g -> if (g?.androidAuto(true) == "") { imp.aaSpenta = false; Diario.scrivi(ctx, "autoradio: Android Auto riacceso, collegato a un'altra auto") } }
            return
        }
        if (imp.radioAttiva) try { RadioService.avvia(ctx, "collegato all'autoradio") } catch (e: Exception) { Diario.scrivi(ctx, "autoradio: servizio non avviato: $e") }
        if (ViaggioService.attivo) return
        try {
            ViaggioService.avvia(ctx, "collegato all'autoradio ${imp.autoradioNome}")
        } catch (e: Exception) {
            // Android ha bloccato l'avvio dal background: un tocco sulla notifica lo avvia (gesto dell'utente = consentito)
            Diario.scrivi(ctx, "avvio automatico bloccato da Android: $e")
            ViaggioService.canali(ctx)
            val avvia = PendingIntent.getForegroundService(ctx, 3,
                Intent(ctx, ViaggioService::class.java).setAction(ViaggioService.AVVIA).putExtra("motivo", "tocco sulla notifica"),
                PendingIntent.FLAG_IMMUTABLE)
            ctx.getSystemService(NotificationManager::class.java).notify(2, Notification.Builder(ctx, "avvisi")
                .setSmallIcon(R.drawable.avviso).setContentTitle("Sei in auto?")
                .setContentText("Tocca per avviare la registrazione OBD").setContentIntent(avvia).setAutoCancel(true).build())
        }
        Coda.programma(ctx)   // porta a casa anche il registro di questo evento
    }
}
