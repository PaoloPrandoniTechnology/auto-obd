package org.prandoni.autoobd.ui

import androidx.compose.material3.ProvideTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import org.prandoni.autoobd.DatiAuto
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

// I mattoni dell'app: elenchi raggruppati su nero, niente bordi, titoli grandi. Le schede usano questi, non Material a nudo.

val Tondo = RoundedCornerShape(20.dp)
val Rientro = 16.dp

fun Modifier.scheda() = fillMaxWidth().padding(horizontal = Rientro).clip(Tondo).background(C.scheda)

/** Titolo grande in cima a una schermata. */
@Composable
fun Titolone(t: String, m: Modifier = Modifier) = Text(t, m.padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 8.dp),
    color = C.testo, fontSize = 32.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.025).em, lineHeight = 1.15.em)

/** Titoletto sopra un gruppo. */
@Composable
fun Titoletto(t: String) = Text(t, Modifier.padding(start = 20.dp, end = 20.dp, top = 26.dp, bottom = 10.dp), color = C.testo,
    fontSize = 20.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.015).em)

/** Titoletto e scheda con dentro testo e comandi. */
@Composable
fun Sezione(titolo: String, contenuto: @Composable ColumnScope.() -> Unit) = Column(Modifier.fillMaxWidth()) {
    Titoletto(titolo)
    Column(Modifier.scheda().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = contenuto)
}

/** Gruppo di voci separate da righe sottili ([Linea]). */
@Composable
fun Gruppo(titolo: String, contenuto: @Composable ColumnScope.() -> Unit) = Column(Modifier.fillMaxWidth()) {
    Titoletto(titolo)
    Column(Modifier.scheda(), content = contenuto)
}

@Composable
fun Linea(rientro: Int = 60) = HorizontalDivider(Modifier.padding(start = rientro.dp), thickness = 0.5.dp, color = C.bordo)

/** Una voce dell'elenco: icona bianca su tessera colorata, titolo, valore sotto, freccia se apre qualcosa. */
@Composable
fun RigaVoce(icona: ImageVector, colore: Color, titolo: String, sotto: String? = null, onClick: (() -> Unit)? = null) =
    Row(Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
        .heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(30.dp).background(colore, RoundedCornerShape(8.dp)), contentAlignment = Alignment.Center) {
            Icon(icona, null, Modifier.size(19.dp), tint = Color.White)
        }
        Column(Modifier.weight(1f).padding(start = 14.dp, end = 8.dp)) {
            Text(titolo, color = C.testo, fontSize = 17.sp)
            sotto?.let { Text(it, color = C.tenue, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis) }
        }
        if (onClick != null) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(20.dp), tint = C.grigio)
    }

/** Etichetta a sinistra, valore a destra. */
@Composable
fun RigaValore(etichetta: String, valore: String, colore: Color = C.testo, sotto: String? = null) =
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(etichetta, color = C.testo, fontSize = 16.sp)
            sotto?.let { Text(it, color = C.tenue, fontSize = 13.sp) }
        }
        Text(valore, style = Cifre, color = colore, fontSize = 16.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.End)
    }

@Composable
fun Nota(t: String, m: Modifier = Modifier) = Text(t, m, color = C.tenue, fontSize = 14.sp)

@Composable
fun Levetta(acceso: Boolean, cambia: (Boolean) -> Unit) = Switch(acceso, cambia, thumbContent = { Spacer(Modifier.size(SwitchDefaults.IconSize)) },
    colors = SwitchDefaults.colors(checkedTrackColor = C.verde, checkedThumbColor = Color.White, checkedBorderColor = Color.Transparent,
        uncheckedTrackColor = C.bordo, uncheckedThumbColor = Color.White, uncheckedBorderColor = Color.Transparent))

/** Riga con interruttore dentro una [Sezione]. */
@Composable
fun Interruttore(titolo: String, sotto: String, acceso: Boolean, cambia: (Boolean) -> Unit) =
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) { Text(titolo, fontSize = 16.sp); Text(sotto, color = C.tenue, fontSize = 13.sp) }
        Levetta(acceso, cambia)
    }

/** Scelta fra poche voci affiancate. */
@Composable
fun Segmenti(voci: List<String>, scelta: Int, m: Modifier = Modifier, scegli: (Int) -> Unit) =
    Row(m.background(C.schedaAlta, RoundedCornerShape(11.dp)).padding(2.dp)) {
        voci.forEachIndexed { i, v ->
            Text(v, Modifier.weight(1f).clip(RoundedCornerShape(9.dp)).background(if (i == scelta) C.grigio else Color.Transparent)
                .selectable(i == scelta, role = Role.RadioButton) { scegli(i) }.padding(horizontal = 6.dp, vertical = 9.dp),
                color = C.testo, fontSize = 14.sp, textAlign = TextAlign.Center, maxLines = 1,
                fontWeight = if (i == scelta) FontWeight.SemiBold else FontWeight.Normal)
        }
    }

@Composable
private fun RowScope.Dentro(testo: String, icona: ImageVector?) {
    icona?.let { Icon(it, null, Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)) }
    Text(testo, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
}

/** Azione principale della schermata. */
@Composable
fun Pulsante(testo: String, m: Modifier = Modifier.fillMaxWidth(), icona: ImageVector? = null, onClick: () -> Unit) =
    Button(onClick, m.heightIn(min = 50.dp), shape = RoundedCornerShape(14.dp)) { Dentro(testo, icona) }

/** Azione secondaria. */
@Composable
fun PulsanteTenue(testo: String, m: Modifier = Modifier.fillMaxWidth(), icona: ImageVector? = null, colore: Color = C.azzurro, onClick: () -> Unit) =
    Button(onClick, m.heightIn(min = 50.dp), shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(containerColor = C.schedaAlta, contentColor = colore)) { Dentro(testo, icona) }

/** "Mostra …" / "Nascondi …": apre e chiude un pezzo di scheda. */
@Composable
fun Apri(testo: String, onClick: () -> Unit) = Text(testo, Modifier.clickable(role = Role.Button, onClick = onClick).padding(vertical = 8.dp), color = C.azzurro, fontSize = 15.sp)

private val dataLunga = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ITALY)

/** Una data: si tocca e si sceglie dal calendario. Dentro resta AAAA-MM-GG, vuota se non c'è. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CampoData(valore: String, cambia: (String) -> Unit, etichetta: String) {
    var apri by remember { mutableStateOf(false) }
    val giorno = valore.trim().takeIf { DatiAuto.dataValida(it) }?.let(LocalDate::parse)
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { apri = true }.background(C.schedaAlta).heightIn(min = 52.dp)
        .padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(etichetta, Modifier.weight(1f), color = C.testo, fontSize = 16.sp)
        Text(giorno?.format(dataLunga) ?: "Scegli", color = if (giorno == null) C.azzurro else C.tenue, fontSize = 16.sp)
    }
    if (apri) {
        val s = rememberDatePickerState((giorno ?: LocalDate.now()).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
        DatePickerDialog({ apri = false }, confirmButton = {
            TextButton({ s.selectedDateMillis?.let { cambia(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toString()) }; apri = false }) { Text("Scegli") }
        }, dismissButton = { Row {
            if (giorno != null) TextButton({ cambia(""); apri = false }) { Text("Togli la data", color = C.rosso) }
            TextButton({ apri = false }) { Text("Annulla") }
        } },
            colors = DatePickerDefaults.colors(containerColor = C.scheda)) { DatePicker(s, colors = DatePickerDefaults.colors(containerColor = C.scheda), showModeToggle = false) }
    }
}
