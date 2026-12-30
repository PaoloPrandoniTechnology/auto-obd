package org.prandoni.autoobd

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.PersistableBundle

/**
 * Dopo un riavvio del telefono (o un aggiornamento dell'app) la parte coi permessi va riaccesa: il sistema chiama questo lavoro appena
 * c'è un Wi-Fi, anche a schermo spento, e [Avvio] fa il resto. Così, riavviato di notte a casa, la mattina in auto è già tutto pronto.
 */
class AvvioJob : JobService() {
    override fun onStartJob(p: JobParameters): Boolean {
        if (p.jobId == RINNOVO) { Thread { Avvio.rinnova(this); jobFinished(p, false) }.start(); return true }
        val rifai = p.extras.getBoolean("rifai")
        Thread {
            val e = if (!rifai && Guscio.nostra()) null else if (!Avvio.abbinato(this)) "da abbinare" else Avvio.avvia(this, subito = true)
            if (e != null) Diario.scrivi(this, "permessi: al Wi-Fi non partiti: $e")
            // da rifare solo per i motivi che passano da soli (rete che cambia, conferma della rete ancora da dare)
            jobFinished(p, e != null && e != "da abbinare" && !e.startsWith("l'abbinamento"))
        }.start()
        return true
    }

    override fun onStopJob(p: JobParameters) = true

    companion object {
        private const val RINNOVO = 3
        /** Ogni 3 giorni, in carica su un Wi-Fi senza limiti: l'autorizzazione del debug wireless non scade ([Avvio.rinnova]). */
        fun rinnovo(ctx: Context) = ctx.getSystemService(JobScheduler::class.java).run {
            if (getPendingJob(RINNOVO) == null) schedule(JobInfo.Builder(RINNOVO, ComponentName(ctx, AvvioJob::class.java)).setPeriodic(3 * 86_400_000L)
                .setRequiresCharging(true).setRequiredNetworkType(JobInfo.NETWORK_TYPE_UNMETERED).setPersisted(true).build())
        }

        fun programma(ctx: Context, rifai: Boolean = false) {
            ctx.getSystemService(JobScheduler::class.java).schedule(JobInfo.Builder(2, ComponentName(ctx, AvvioJob::class.java))
                .setRequiredNetwork(NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                    .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).build())     // anche il Wi-Fi della radio, senza internet
                .setExtras(PersistableBundle().apply { putBoolean("rifai", rifai) })
                .setBackoffCriteria(60_000, JobInfo.BACKOFF_POLICY_LINEAR)
                .build())
        }
    }
}

/**
 * Telefono riavviato o app aggiornata: si programma il riavvio della parte coi permessi; se si è in auto riparte il viaggio (che riprende
 * quello salvato), se no un viaggio rimasto aperto da troppo si chiude.
 */
class AvvioRicevitore : BroadcastReceiver() {
    override fun onReceive(ctx: Context, i: Intent) {
        if (i.action != Intent.ACTION_BOOT_COMPLETED && i.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val aggiornata = i.action == Intent.ACTION_MY_PACKAGE_REPLACED
        Orologio.decidiPresto(ctx)
        if (Avvio.abbinato(ctx)) AvvioJob.programma(ctx, rifai = aggiornata)
        if (!ViaggioService.seInAuto(ctx, if (aggiornata) "app aggiornata" else "telefono riavviato")) {
            val r = goAsync(); Thread { try { ViaggioService.chiudiVecchio(ctx) } finally { r.finish() } }.start()
        }
    }
}
