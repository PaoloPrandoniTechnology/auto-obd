package org.prandoni.autoobd

import android.app.NotificationManager
import android.content.Context
import androidx.car.app.connection.CarConnection
import androidx.car.app.notification.CarAppExtender
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.LiveData

/** Avvisi sul display di Android Auto. L'avviso "Vista 3D: tocca per aprire" non c'è più: la vista 3D in auto è stata tolta. */
object InAuto {
    private const val ID = 3

    /** Passati a un casello: in auto una striscia in alto per qualche secondo, sul telefono un avviso senza comparsa. */
    fun casello(ctx: Context, p: Passaggio) = try {
        val testo = listOfNotNull(p.euro?.let { "%.2f €".format(java.util.Locale.ITALY, it) }, p.nota).joinToString(" · ")
        ctx.getSystemService(NotificationManager::class.java).notify("casello", ID, NotificationCompat.Builder(ctx, "avvisi").setSmallIcon(R.drawable.avviso)
            .setContentTitle("Casello ${p.nome}").setContentText(testo).setTimeoutAfter(600_000).setSilent(true)
            .extend(CarAppExtender.Builder().setImportance(NotificationManagerCompat.IMPORTANCE_HIGH).build()).build())
    } catch (e: Exception) { Diario.scrivi(ctx, "avviso del casello non riuscito: $e") }
}

/**
 * Come [CarConnection].type, ma con un collegamento "instabile" ad Android Auto: quello della libreria resta aperto,
 * e quando Auto OBD spegne Android Auto Android chiuderebbe anche Auto OBD.
 */
class Proiettato(private val ctx: Context) : LiveData<Int>(CarConnection.CONNECTION_TYPE_NOT_CONNECTED) {
    private val cambiato = object : android.content.BroadcastReceiver() { override fun onReceive(c: Context, i: android.content.Intent) = chiedi() }
    private fun chiedi() { kotlin.concurrent.thread(name = "in-auto") {
        val t = try {
            ctx.contentResolver.acquireUnstableContentProviderClient("androidx.car.app.connection")?.use { c ->
                c.query(android.net.Uri.parse("content://androidx.car.app.connection"), arrayOf(CarConnection.CAR_CONNECTION_STATE), null, null, null)?.use { if (it.moveToFirst()) it.getInt(0) else null }
            }
        } catch (_: Exception) { null }       // Android Auto spento o assente
        postValue(t ?: CarConnection.CONNECTION_TYPE_NOT_CONNECTED)
    } }
    override fun onActive() { androidx.core.content.ContextCompat.registerReceiver(ctx, cambiato, android.content.IntentFilter(CarConnection.ACTION_CAR_CONNECTION_UPDATED), androidx.core.content.ContextCompat.RECEIVER_EXPORTED); chiedi() }
    override fun onInactive() = ctx.unregisterReceiver(cambiato)
}
