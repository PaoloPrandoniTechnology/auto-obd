package org.prandoni.autoobd.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// I mattoni che servono anche alla plancia sull'autoradio: compilati nelle due app.

val Intero by lazy { androidx.compose.ui.graphics.vector.ImageVector.Builder("intero", 24.dp, 24.dp, 24f, 24f)
    .addPath(androidx.compose.ui.graphics.vector.PathParser().parsePathString("M7,14H5v5h5v-2H7v-3zM5,10h2V7h3V5H5v5zM17,17h-3v2h5v-5h-2v3zM14,5v2h3v3h2V5h-5z").toNodes(), fill = androidx.compose.ui.graphics.SolidColor(Color.White)).build() }

/** Pulsante piccolo a capsula, per le barre. */
@Composable
fun Capsula(testo: String, colore: Color = C.azzurro, onClick: () -> Unit) = Text(testo, Modifier.clip(CircleShape).background(colore.copy(alpha = 0.18f))
    .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp), color = colore, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)

@Composable
fun CampoTesto(valore: String, cambia: (String) -> Unit, etichetta: String, m: Modifier = Modifier.fillMaxWidth(), tastiera: KeyboardOptions = KeyboardOptions.Default,
               errore: Boolean = false, suggerimento: String? = null, aspetto: VisualTransformation = VisualTransformation.None) =
    TextField(valore, cambia, m, label = { Text(etichetta, maxLines = 1, overflow = TextOverflow.Ellipsis) }, singleLine = true, isError = errore,
        placeholder = suggerimento?.let { { Text(it, color = C.tenue) } }, keyboardOptions = tastiera, visualTransformation = aspetto,
        shape = RoundedCornerShape(12.dp), colors = TextFieldDefaults.colors(focusedContainerColor = C.schedaAlta, unfocusedContainerColor = C.schedaAlta,
            errorContainerColor = C.schedaAlta, focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
            errorIndicatorColor = C.rosso, unfocusedLabelColor = C.tenue))

val Numeri = KeyboardOptions(keyboardType = KeyboardType.Decimal)

/** HUD e strumenti sono disegnati sui caratteri predefiniti di Material: qui dentro restano quelli. */
@Composable
fun ComeStrumenti(contenuto: @Composable () -> Unit) =
    ProvideTextStyle(TextStyle(fontSize = 16.sp, lineHeight = 24.sp, letterSpacing = 0.5.sp), contenuto)
