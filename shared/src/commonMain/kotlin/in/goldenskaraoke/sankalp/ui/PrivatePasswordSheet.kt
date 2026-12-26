package `in`.goldenskaraoke.sankalp.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import `in`.goldenskaraoke.sankalp.platform.privateRandomBytes
import kotlinx.coroutines.delay

internal fun formatPrivatePassword(random: ByteArray): String {
    val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789!@#%+_-"
    check(alphabet.length == 64)
    return random.map { alphabet[it.toInt() and 63] }.joinToString("")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PrivatePasswordSheet(onDismiss: () -> Unit) {
    val p = LocalGoldyPalette.current
    var password by remember { mutableStateOf<String?>(null) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(password) {
        if (password != null) {
            delay(30_000)
            password = null
        }
    }
    ModalBottomSheet(containerColor = p.surface, onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(24.dp).navigationBarsPadding(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text("Private password", color = p.text, fontSize = 21.sp)
            Text("Check that nobody can see your screen. Goldy won’t save, copy or read your password aloud. It disappears after 30 seconds.", color = p.muted)
            if (failed) Text("Couldn’t create a password. Please try again.", color = p.danger)
            password?.let {
                Text(it.chunked(12).joinToString("\n"), color = p.text, fontSize = 23.sp,
                    fontFamily = FontFamily.Monospace, modifier = Modifier.clearAndSetSemantics { })
                Text("Use both lines without spaces.", color = p.muted)
            }
            SelectPill(if (password == null) "Generate and show" else "Hide", true, onClick = {
                password = if (password == null) {
                    failed = false
                    runCatching {
                        val random = privateRandomBytes(24)
                        try { formatPrivatePassword(random) } finally { random.fill(0) }
                    }.onFailure { failed = true }.getOrNull()
                } else null
            })
        }
    }
}
