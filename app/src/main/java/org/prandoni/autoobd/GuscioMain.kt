package org.prandoni.autoobd

import android.content.AttributionSource
import android.os.Binder
import android.os.Bundle
import android.os.IBinder
import android.os.Looper
import android.os.Process
import android.util.Log
import java.io.File

/**
 * Il processo coi permessi del terminale (utente "shell"), avviato da Auto OBD stessa col debug wireless del telefono ([Avvio]):
 * fa il lavoro di [GuscioServizio] al posto dell'app Shizuku. Resta acceso fino al riavvio del telefono, anche se Auto OBD si chiude:
 * ogni volta che Auto OBD riparte le riconsegna il suo filo ([GuscioPorta]).
 */
object GuscioMain {
    private const val TAG = "AutoOBD-guscio"
    @Volatile private var vivo: IBinder? = null
    private val morta = java.util.concurrent.Semaphore(0)

    @JvmStatic fun main(a: Array<String>) {
        val pkg = a.getOrElse(0) { "org.prandoni.autoobd" }
        val versione = a.getOrElse(1) { "0" }.toIntOrNull() ?: 0
        Looper.prepareMainLooper()
        val s = GuscioServizio(); s.prepara()
        // restano anche dopo un riavvio: Auto OBD potrà riaccendere da sola il debug wireless.
        // Le autorizzazioni del debug che non si collegano scadono dopo 30 giorni (Android: 7; prima qui mai, anche quelle dei computer):
        // la nostra la rinnova AvvioJob, in carica sul Wi-Fi
        esegui("pm grant $pkg android.permission.WRITE_SECURE_SETTINGS")
        esegui("settings put global adb_allowed_connection_time ${30 * 86_400_000L}")
        Log.i(TAG, "avviato per $pkg, versione $versione")
        Thread({
            var dato = -1
            while (true) {
                val pid = pid(pkg)
                // consegnato: si aspetta l'avviso che Auto OBD è morta, invece di guardare i processi ogni 1,5 s per sempre
                if (pid > 0 && pid != dato) try { if (consegna(pkg, versione, s)) { dato = pid; Log.i(TAG, "consegnato a $pid"); if (vivo != null) morta.acquire() } } catch (e: Throwable) { Log.w(TAG, "consegna", e) }
                Thread.sleep(1500)
            }
        }, "consegna").apply { isDaemon = true }.start()
        Looper.loop()
    }

    private fun esegui(c: String) = try { ProcessBuilder("sh", "-c", c).redirectErrorStream(true).start().run { inputStream.readBytes(); waitFor() } } catch (_: Exception) { -1 }

    /** Il processo principale di Auto OBD, se c'è. */
    private fun pid(pkg: String): Int = File("/proc").listFiles { f -> f.name.all(Char::isDigit) }.orEmpty().firstOrNull { f ->
        try { File(f, "cmdline").readBytes().takeWhile { it != 0.toByte() }.toByteArray().decodeToString() == pkg } catch (_: Exception) { false }
    }?.name?.toInt() ?: -1

    /** Il filo passa ad Auto OBD tramite il suo [GuscioPorta]; quando Auto OBD muore, schermo e audio della radio si fermano. */
    private fun consegna(pkg: String, versione: Int, s: GuscioServizio): Boolean {
        val auth = "$pkg.guscio"
        val am = Class.forName("android.app.ActivityManager").getMethod("getService").invoke(null)!!
        val token = Binder()
        val holder = am.javaClass.getMethod("getContentProviderExternal", String::class.java, Int::class.javaPrimitiveType, IBinder::class.java, String::class.java)
            .invoke(am, auth, 0, token, null) ?: return false
        try {
            val p = holder.javaClass.getField("provider").get(holder) ?: return false
            val call = p.javaClass.methods.first { it.name == "call" && it.parameterTypes.size == 5 && it.parameterTypes[0] == AttributionSource::class.java }
            val r = call.invoke(p, AttributionSource.Builder(Process.myUid()).setPackageName("com.android.shell").build(), auth, "guscio", null,
                Bundle().apply { putBinder("b", s); putInt("versione", versione) }) as Bundle? ?: return false
            // tenuto in un campo: se Java lo butta via, l'avviso di morte va perso con lui
            vivo = r.getBinder("vivo")?.also { it.linkToDeath({ Log.i(TAG, "Auto OBD chiusa"); s.riposa(); morta.release() }, 0) }
            return true
        } finally {
            try { am.javaClass.getMethod("removeContentProviderExternalAsUser", String::class.java, IBinder::class.java, Int::class.javaPrimitiveType).invoke(am, auth, token, 0) } catch (_: Exception) {}
        }
    }
}
