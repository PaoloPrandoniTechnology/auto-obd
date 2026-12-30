package org.prandoni.autoobd.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

/** Colori dell'app: nero pieno, grigi neutri, un solo accento. Verde, ambra e rosso solo per dire uno stato. [chiaro] lo usa solo l'autoradio, di giorno. */
object C {
    var chiaro by mutableStateOf(false)
    private fun di(scuro: Long, giorno: Long) = Color(if (chiaro) giorno else scuro)
    val fondo get() = di(0xFF000000, 0xFFF3F6FA)
    val scheda get() = di(0xFF1C1C1E, 0xFFFFFFFF)
    val schedaAlta get() = di(0xFF2C2C2E, 0xFFDFE7F1)
    val bordo get() = di(0xFF38383A, 0xFFC3CEDC)
    val testo get() = di(0xFFFFFFFF, 0xFF001E50)
    val tenue get() = di(0xFF9A9AA0, 0xFF465876)
    val azzurro get() = di(0xFF0A84FF, 0xFF0062B8)
    val verde get() = di(0xFF30D158, 0xFF0B7548)
    val ambra get() = di(0xFFFF9F0A, 0xFF9A5B00)
    val rosso get() = di(0xFFFF453A, 0xFFC3261C)
    val grigio get() = di(0xFF636366, 0xFF8A97A8)
    val indaco = Color(0xFF5E5CE6)
    val ottanio = Color(0xFF40A8C4)
}

/** Cifre a larghezza fissa: i numeri non "ballano" mentre cambiano. */
val Cifre = TextStyle(fontFeatureSettings = "tnum", fontWeight = FontWeight.SemiBold, letterSpacing = (-0.02).em)

private fun testo(dim: Int, peso: FontWeight = FontWeight.Normal) =
    TextStyle(fontSize = dim.sp, fontWeight = peso, letterSpacing = (-0.01).em, lineHeight = 1.3.em)

@Composable
fun Tema(contenuto: @Composable () -> Unit) = MaterialTheme(
    colorScheme = (if (C.chiaro) lightColorScheme() else darkColorScheme()).copy(
        primary = C.azzurro, onPrimary = Color.White, secondary = C.ambra, error = C.rosso,
        background = C.fondo, onBackground = C.testo, surface = C.fondo, onSurface = C.testo,
        surfaceVariant = C.scheda, onSurfaceVariant = C.tenue, surfaceContainer = C.schedaAlta,
        surfaceContainerHigh = C.scheda, secondaryContainer = C.azzurro.copy(alpha = 0.22f), onSecondaryContainer = C.azzurro,
        surfaceContainerHighest = C.schedaAlta, outline = C.bordo, outlineVariant = C.bordo,
    ),
    typography = Typography(
        headlineSmall = testo(20, FontWeight.SemiBold), titleLarge = testo(22, FontWeight.Bold),
        bodyLarge = testo(17), bodyMedium = testo(15), bodySmall = testo(13),
        labelLarge = testo(16, FontWeight.Medium), labelMedium = testo(12, FontWeight.Medium), labelSmall = testo(13, FontWeight.Medium),
    ),
    shapes = Shapes(extraSmall = RoundedCornerShape(14.dp), small = RoundedCornerShape(10.dp), extraLarge = RoundedCornerShape(26.dp)),
    content = contenuto,
)
