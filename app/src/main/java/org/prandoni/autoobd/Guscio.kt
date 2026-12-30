package org.prandoni.autoobd

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import rikka.shizuku.Shizuku
import java.util.concurrent.Executors

/**
 * Collegamento con [GuscioServizio], la parte che lavora coi permessi del terminale. La avvia Auto OBD stessa col debug wireless del
 * telefono ([Avvio], [GuscioMain]) e resta accesa fino al riavvio. L'app Shizuku resta solo come riserva, finché c'è sul telefono.
 */
object Guscio {
    const val SHIZUKU = "moe.shizuku.privileged.api"
    private val lavoro = Executors.newSingleThreadExecutor()
    private val rete = Executors.newSingleThreadExecutor()
    private val lock = Object()
    @Volatile private var servizio: IGuscio? = null
    /** Arrivato dal nostro avvio: non si chiude mai, si mette a riposo (riaccenderlo vorrebbe il Wi-Fi). */
    @Volatile private var nostro = false
    @Volatile private var primaVolta = true

    private val args = Shizuku.UserServiceArgs(ComponentName(BuildConfig.APPLICATION_ID, GuscioServizio::class.java.name))
        .daemon(false).processNameSuffix("guscio").version(BuildConfig.VERSION_CODE)
    private val filo = object : ServiceConnection {
        override fun onServiceConnected(n: ComponentName, b: IBinder) { if (!nostro) metti(IGuscio.Stub.asInterface(b)) }
        override fun onServiceDisconnected(n: ComponentName) { if (!nostro) servizio = null }
    }

    private fun metti(g: IGuscio) = synchronized(lock) { servizio = g; lock.notifyAll() }
    private fun vivo(g: IGuscio?) = g != null && try { g.asBinder().pingBinder() } catch (_: Exception) { false }

    /** La parte coi permessi avviata da noi si presenta ([GuscioPorta]); quella di Shizuku, se c'era, non serve più. */
    fun arrivato(ctx: Context, b: IBinder, versione: Int) {
        val prima = servizio; val eraShizuku = prima != null && !nostro
        nostro = true; metti(IGuscio.Stub.asInterface(b))
        b.linkToDeath({ if (servizio?.asBinder() === b) servizio = null }, 0)
        if (eraShizuku) try { Shizuku.unbindUserService(args, filo, true) } catch (_: Exception) {}
        val vecchia = versione != BuildConfig.VERSION_CODE
        Diario.scrivi(ctx, "permessi: pronti" + if (vecchia) " (della versione $versione: si rifà al primo Wi-Fi)" else "")
        if (vecchia) AvvioJob.programma(ctx, rifai = true)
        if (Avvio.abbinato(ctx)) AvvioJob.rinnovo(ctx)
        // app aggiornata a metà viaggio, o permessi morti a fine viaggio: l'hotspot acceso da noi resterebbe acceso in tasca
        val imp = Impostazioni(ctx)
        if (imp.hotspotNostro && RadioService.stato.value == "ferma" && !RadioService.inAuto(ctx, imp)) faiRete(ctx) { g ->
            if (g != null && RadioService.stato.value == "ferma" && g.hotspot(0).let { it.isEmpty() || it == GuscioServizio.GIA }) { imp.hotspotNostro = false; Diario.scrivi(ctx, "autoradio: hotspot rimasto acceso fuori dall'auto, spento") } }
    }

    /** Aspetta al massimo [ms] che la parte coi permessi ci sia. */
    fun aspetta(ms: Long): IGuscio? {
        val fine = System.currentTimeMillis() + ms
        synchronized(lock) {
            while (true) {
                servizio?.takeIf(::vivo)?.let { return it }
                val resta = fine - System.currentTimeMillis(); if (resta <= 0) return null
                lock.wait(resta)
            }
        }
    }

    fun installato(ctx: Context) = ctx.packageManager.getLaunchIntentForPackage(SHIZUKU) != null
    private fun shizukuAcceso() = try { Shizuku.pingBinder() } catch (_: Exception) { false }
    private fun shizukuPermesso() = try { Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED } catch (_: Exception) { false }
    private fun shizukuPronto(ctx: Context) = installato(ctx) && shizukuAcceso() && shizukuPermesso()

    /** Cosa manca, detto a chi legge; null se è tutto pronto o se la parte coi permessi può partire adesso. */
    fun manca(ctx: Context): String? = when {
        vivo(servizio) || shizukuPronto(ctx) -> null
        else -> Avvio.manca(ctx)
    }

    /** Pronta e già collegata: true solo se è la nostra (non quella di Shizuku). */
    fun nostra() = nostro && vivo(servizio)

    /** Quello già collegato, subito: per i tocchi. */
    fun pronto() = servizio

    /** Esegue [f] fuori dal thread principale, uno alla volta, con null se la parte coi permessi non c'è e non può partire. */
    fun fai(ctx: Context, f: (IGuscio?) -> Unit) = esegui(lavoro, ctx, f)
    /** Come [fai], ma in una fila a parte: accendere l'hotspot può durare 35 s, e schermo e audio della radio non devono aspettare dietro. */
    fun faiRete(ctx: Context, f: (IGuscio?) -> Unit) = esegui(rete, ctx, f)
    private fun esegui(e: java.util.concurrent.Executor, ctx: Context, f: (IGuscio?) -> Unit) = e.execute {
        val s = prendi(ctx)
        try { f(s) } catch (x: Exception) { Diario.scrivi(ctx, "permessi: $x") }
    }

    private fun prendi(ctx: Context): IGuscio? {
        servizio?.let { if (vivo(it)) return it }
        // appena partita l'app: se la parte coi permessi è già accesa, si presenta da sola entro un paio di secondi
        if (primaVolta) { primaVolta = false; if (Avvio.abbinato(ctx)) aspetta(3000)?.let { return it } }
        if (Avvio.avvia(ctx) == null) return servizio
        return shizuku(ctx)
    }

    /** Riserva: la parte coi permessi avviata dall'app Shizuku, se è installata, avviata e ci ha dato il permesso. */
    private fun shizuku(ctx: Context): IGuscio? {
        if (!installato(ctx)) return null
        repeat(20) { if (!shizukuAcceso()) Thread.sleep(250) }       // l'app è appena partita: Shizuku si presenta dopo un attimo
        if (!shizukuAcceso() || !shizukuPermesso()) return null
        nostro = false
        return try { Shizuku.bindUserService(args, filo); aspetta(12_000) } catch (e: Exception) { Diario.scrivi(ctx, "shizuku: servizio non partito: $e"); null }
    }

    /** Non serve più: schermo e audio della radio si spengono. Quella di Shizuku si chiude, la nostra resta accesa a riposo. */
    // prima finisce quello che è in fila per l'hotspot (lo spegnimento a fine viaggio), poi si lascia
    fun lascia() = rete.execute { lavoro.execute {
        val s = servizio ?: return@execute
        if (nostro) try { s.riposa() } catch (_: Exception) {}
        else { try { Shizuku.unbindUserService(args, filo, true) } catch (_: Exception) {}; servizio = null }
    } }

    /** Android Auto è spento finché si usa l'app Golf, e torna acceso quando si smette. */
    fun androidAuto(ctx: Context, imp: Impostazioni) {
        val spento = imp.radioAttiva
        if (spento == imp.aaSpenta) return
        fai(ctx) { g ->
            val e = g?.androidAuto(!spento) ?: "servono i permessi della radio"
            if (e.isEmpty()) imp.aaSpenta = spento
            Diario.scrivi(ctx, "autoradio: Android Auto ${if (spento) "spento" else "riacceso"}" + if (e.isEmpty()) "" else ": no, $e")
            if (RadioService.stato.value == "ferma") lascia()
        }
    }
}
