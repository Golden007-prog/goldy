package `in`.goldenskaraoke.sankalp.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import `in`.goldenskaraoke.sankalp.brain.OfflinePlans

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun OfflinePlannerSheet(onDismiss: () -> Unit) {
    val p = LocalGoldyPalette.current
    val focus = LocalFocusManager.current
    var tool by remember { mutableStateOf(OfflinePlans.tools[14]) }
    var quantity by remember(tool) { mutableStateOf("100") }
    var rate by remember(tool) { mutableStateOf(tool.rate(4).toString()) }
    val command = tool.command(quantity.toIntOrNull() ?: 0, rate.toIntOrNull() ?: 0)
    val result = remember(command) { OfflinePlans.evaluate(command) }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = p.surface,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text("Offline calculators", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = p.text, modifier = Modifier.weight(1f))
                SelectPill("Done", false, onClick = onDismiss)
            }
            val ordered = remember { listOf(OfflinePlans.tools[14]) + OfflinePlans.tools.filterIndexed { i, _ -> i != 14 } }
            var expanded by remember { mutableStateOf(false) }
            Box {
                SelectPill("${tool.title}  ▾", true, onClick = { focus.clearFocus(); expanded = true })
                DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false },
                    modifier = Modifier.heightIn(max = 320.dp)) {
                    ordered.forEach { option ->
                        DropdownMenuItem(text = { Text(option.title) }, onClick = { tool = option; expanded = false })
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                @Composable fun field(title: String, value: String, digits: Int, update: (String) -> Unit) {
                    OutlinedTextField(value,
                        onValueChange = { next ->
                            if (next.length <= digits && next.all { it.isDigit() }) {
                                update(next.map { it.digitToInt().digitToChar() }.joinToString(""))
                            }
                        }, modifier = Modifier.weight(1f), singleLine = true,
                        label = { Text(title, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        colors = goldyFieldColors())
                }
                field(tool.units.substringBeforeLast(" ").uppercase(), quantity, 6) { quantity = it }
                field(tool.rateUnit.uppercase(), rate, 5) { rate = it }
            }
            key(tool) {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    repeat(16) { slot ->
                        val v = tool.rate(slot).toString()
                        SelectPill(v, rate == v, onClick = { rate = v; focus.clearFocus() })
                    }
                }
            }
            Surface(color = p.surfaceSubtle, shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp)) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(result ?: "Enter two positive numbers.", color = p.text, fontWeight = FontWeight.Bold, fontSize = 18.sp,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                    if (result != null) Text("Try saying “$command”", color = p.muted, lineHeight = 20.sp)
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}
