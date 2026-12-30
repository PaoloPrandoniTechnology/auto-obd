package org.prandoni.autoobd

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import android.os.Process

/** Da qui la parte coi permessi ([GuscioMain]) consegna il suo filo ad Auto OBD. Accetta solo il terminale del telefono. */
class GuscioPorta : ContentProvider() {
    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        val chi = Binder.getCallingUid()
        if (method != "guscio" || (chi != Process.SHELL_UID && chi != Process.ROOT_UID)) return null
        val b = extras?.getBinder("b") ?: return null
        Guscio.arrivato(context!!, b, extras.getInt("versione"))
        return Bundle().apply { putBinder("vivo", VIVO) }
    }

    override fun onCreate() = true
    override fun query(u: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?): Cursor? = null
    override fun getType(u: Uri): String? = null
    override fun insert(u: Uri, v: ContentValues?): Uri? = null
    override fun delete(u: Uri, s: String?, a: Array<out String>?) = 0
    override fun update(u: Uri, v: ContentValues?, s: String?, a: Array<out String>?) = 0

    companion object {
        /** Se Auto OBD muore, la parte coi permessi lo sa da qui e spegne schermo e audio della radio. */
        private val VIVO = Binder()
    }
}
