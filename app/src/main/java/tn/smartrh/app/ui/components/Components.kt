@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package tn.smartrh.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

val Navy = Color(0xFF0D3B66)
val Accent = Color(0xFFF4A259)
val Ok = Color(0xFF2E7D32)
val Danger = Color(0xFFC62828)
val Warn = Color(0xFFEF6C00)

@Composable
fun Section(title: String, modifier: Modifier = Modifier, actions: @Composable RowScope.() -> Unit = {}, content: @Composable ColumnScope.() -> Unit) {
    Card(modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFFF7F9FC))) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, fontWeight = FontWeight.Bold, color = Navy, fontSize = 16.sp, modifier = Modifier.weight(1f))
                actions()
            }
            Spacer(Modifier.height(6.dp))
            content()
        }
    }
}

@Composable
fun KeyValue(label: String, value: String, bold: Boolean = false, color: Color = Color.Unspecified) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(label, Modifier.weight(1f), color = Color.DarkGray, fontSize = 14.sp)
        Text(value, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal, color = color, fontSize = 14.sp, textAlign = TextAlign.End)
    }
}

@Composable
fun Field(label: String, value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier, number: Boolean = false, password: Boolean = false, singleLine: Boolean = true) {
    OutlinedTextField(
        value = value, onValueChange = onChange, label = { Text(label) }, singleLine = singleLine,
        modifier = modifier.fillMaxWidth().padding(vertical = 3.dp),
        keyboardOptions = KeyboardOptions(keyboardType = when { password -> KeyboardType.Password; number -> KeyboardType.Decimal; else -> KeyboardType.Text }),
        visualTransformation = if (password) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
    )
}

@Composable
fun <T> Dropdown(label: String, options: List<T>, selected: T?, toText: (T) -> String, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    Box(modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.weight(1f)) {
                Text(label, fontSize = 11.sp, color = Color.Gray)
                Text(selected?.let(toText) ?: "— choisir —", maxLines = 1)
            }
            Icon(Icons.Filled.KeyboardArrowDown, contentDescription = null)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { o -> DropdownMenuItem(text = { Text(toText(o)) }, onClick = { onSelect(o); open = false }) }
        }
    }
}

private val FR = Locale.FRANCE
fun monthLabel(m: YearMonth) = m.month.getDisplayName(TextStyle.FULL, FR).replaceFirstChar { it.uppercase() } + " " + m.year

@Composable
fun MonthSelector(month: YearMonth, onChange: (YearMonth) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        IconButton(onClick = { onChange(month.minusMonths(1)) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Mois précédent") }
        Text(monthLabel(month), fontWeight = FontWeight.Bold, fontSize = 17.sp, modifier = Modifier.width(180.dp), textAlign = TextAlign.Center)
        IconButton(onClick = { onChange(month.plusMonths(1)) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Mois suivant") }
    }
}

@Composable
fun Badge(text: String, color: Color) {
    Text(text, color = Color.White, fontSize = 11.sp, modifier = Modifier.background(color, RoundedCornerShape(8.dp)).padding(horizontal = 6.dp, vertical = 2.dp))
}

@Composable
fun ConfirmDialog(title: String, text: String, onConfirm: () -> Unit, onDismiss: () -> Unit, confirmLabel: String = "Confirmer") {
    AlertDialog(onDismissRequest = onDismiss, title = { Text(title) }, text = { Text(text) },
        confirmButton = { Button(onClick = { onConfirm(); onDismiss() }) { Text(confirmLabel) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } })
}

@Composable
fun FormDialog(title: String, onDismiss: () -> Unit, onSave: () -> Unit, saveLabel: String = "Enregistrer", content: @Composable ColumnScope.() -> Unit) {
    AlertDialog(onDismissRequest = onDismiss, title = { Text(title) },
        text = { Column(Modifier.verticalScroll(rememberScrollState())) { content() } },
        confirmButton = { Button(onClick = onSave) { Text(saveLabel) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } })
}

@Composable
fun Tile(title: String, subtitle: String, color: Color = Navy, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Card(modifier.padding(6.dp).clickable(onClick = onClick), colors = CardDefaults.cardColors(containerColor = color)) {
        Column(Modifier.padding(12.dp).fillMaxWidth()) {
            Text(title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            Text(subtitle, color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp, maxLines = 2)
        }
    }
}

@Composable
fun BarList(rows: List<Pair<String, BigDecimal>>, format: (BigDecimal) -> String) {
    val max = rows.maxOfOrNull { it.second.abs() }?.takeIf { it.signum() > 0 } ?: BigDecimal.ONE
    rows.forEach { (k, v) ->
        Column(Modifier.padding(vertical = 3.dp)) {
            Row { Text(k, Modifier.weight(1f), fontSize = 13.sp); Text(format(v), fontSize = 13.sp, fontWeight = FontWeight.Bold) }
            Box(Modifier.fillMaxWidth().height(8.dp).background(Color(0xFFE3E8EF), RoundedCornerShape(4.dp))) {
                Box(Modifier.fillMaxWidth((v.abs().toFloat() / max.toFloat()).coerceIn(0.02f, 1f)).height(8.dp).background(Navy, RoundedCornerShape(4.dp)))
            }
        }
    }
}

@Composable
fun Hint(text: String, color: Color = Color.Gray) = Text(text, color = color, fontSize = 12.sp, modifier = Modifier.padding(vertical = 2.dp))

@Composable
fun SmallButton(text: String, enabled: Boolean = true, onClick: () -> Unit) =
    OutlinedButton(onClick = onClick, enabled = enabled, modifier = Modifier.padding(end = 6.dp, top = 2.dp)) { Text(text, fontSize = 13.sp) }

@Composable
fun Dot(color: Color) = Box(Modifier.size(10.dp).background(color, RoundedCornerShape(5.dp)))

fun parseDate(s: String): LocalDate? = runCatching { LocalDate.parse(s.trim()) }.getOrNull()
fun parseAmount(s: String): BigDecimal? = runCatching { BigDecimal(s.trim().replace(" ", "").replace(',', '.')) }.getOrNull()
fun colorOf(hex: String): Color = runCatching { Color(android.graphics.Color.parseColor(hex)) }.getOrDefault(Color.Gray)
