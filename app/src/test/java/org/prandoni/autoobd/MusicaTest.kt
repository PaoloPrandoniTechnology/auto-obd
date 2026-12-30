package org.prandoni.autoobd

import org.junit.Assert.*
import org.junit.Test

class MusicaTest {
    private data class S(val p: String, val suona: Boolean)
    private fun scegli(ultima: String, vararg l: S) = MusicaConti.scegli(l.toList(), S::suona, S::p, ultima)?.p

    @Test fun `comanda chi suona, poi l'ultima usata in auto, poi la prima`() {
        assertEquals("b", scegli("a", S("a", false), S("b", true)))
        assertEquals("b", scegli("b", S("a", false), S("b", false)))
        assertEquals("a", scegli("x", S("a", false), S("b", false)))
        assertNull(scegli("a"))
    }

    @Test fun `all'accensione la fissa vince sull'ultima, spenta non parte niente`() {
        assertEquals("spotify", MusicaConti.daAvviare(true, "spotify", "tunein"))
        assertEquals("tunein", MusicaConti.daAvviare(true, "", "tunein"))
        assertNull(MusicaConti.daAvviare(true, "", "")); assertNull(MusicaConti.daAvviare(false, "spotify", "tunein"))
    }

    @Test fun `app aperte solo sullo schermo della radio, quella davanti per prima`() {
        val t = """RootTask id=1 bounds=[0,0][1080,2340] displayId=0 userId=0
  taskId=9: com.sec.android.app.launcher/com.sec.android.app.launcher.Launcher bounds=[0,0][1080,2340] userId=0 visible=true
RootTask id=812 bounds=[0,0][1440,640] displayId=12 userId=0
  taskId=812: com.google.android.youtube/com.google.android.youtube.app.Home bounds=[0,0][1440,640] userId=0 visible=true
RootTask id=810 bounds=[0,0][1440,640] displayId=12 userId=0
  taskId=810: com.waze/com.waze.MainActivity bounds=[0,0][1440,640] userId=0 visible=false"""
        assertEquals(listOf(812 to "com.google.android.youtube", 810 to "com.waze"), AppAperte.leggi(t, 12))
        assertEquals(emptyList<Any>(), AppAperte.leggi(t, 1))
    }
}
