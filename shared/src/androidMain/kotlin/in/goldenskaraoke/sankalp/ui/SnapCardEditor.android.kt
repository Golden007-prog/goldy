package `in`.goldenskaraoke.sankalp.ui

import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.os.SystemClock
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import `in`.goldenskaraoke.sankalp.SnapCardProvider
import `in`.goldenskaraoke.sankalp.brain.*
import `in`.goldenskaraoke.sankalp.platform.AndroidBridgeHolder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.datetime.Clock
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import java.io.ByteArrayOutputStream
import kotlin.math.cos
import kotlin.math.sin

private class RenderedCard(val image: Bitmap, val png: ByteArray)

private fun today() = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date

@Composable
internal actual fun SnapCardEditor(owner: String, person: SnapStreak, onBack: () -> Unit) {
    val p = LocalGoldyPalette.current
    val focus = LocalFocusManager.current
    val view = LocalView.current
    var style by remember { mutableStateOf(SnapDesign.Orbit) }
    var light by remember { mutableStateOf(p.isLight) }
    var caption by remember { mutableStateOf("Glad we kept in touch.") }
    var include by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf<SnapCard?>(null) }
    var rendered by remember { mutableStateOf<RenderedCard?>(null) }
    var note by remember { mutableStateOf("") }
    var lastShare by remember { mutableLongStateOf(-2000L) }

    fun edit() {
        note = ""
        rendered = null
        preview = null
    }
    val card = preview
    LaunchedEffect(card) {
        if (card == null) return@LaunchedEffect
        try {
            rendered = withContext(Dispatchers.Default) { render(card) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            note = "Couldn’t prepare this card. Try a shorter message."
        }
    }
    DisposableEffect(rendered) {
        val visible = rendered
        onDispose { visible?.png?.fill(0) }
    }
    Column(Modifier.fillMaxWidth().imePadding().navigationBarsPadding().padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (card == null) "Design a card" else "Card preview",
                Modifier.weight(1f), fontWeight = FontWeight.Bold, fontSize = 23.sp, lineHeight = 28.sp, color = p.text)
            TextButton(onClick = { if (card == null) onBack() else edit() }) {
                Text(if (card == null) "Back" else "Edit", color = p.text, fontSize = 16.sp)
            }
        }
        key(card) {
            Column(Modifier.weight(1f, false).fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                val ready = rendered
                if (card == null) {
                    Text("Choose a design for your check-in count. Your nickname stays off the card unless you include it.",
                        color = p.muted, fontSize = 15.sp, lineHeight = 22.sp)
                    for (item in SnapDesign.entries) {
                        Row(Modifier.fillMaxWidth().semantics { selected = style == item }
                            .goldyClick { style = item }.heightIn(min = 48.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = item == style, onClick = null)
                            Spacer(Modifier.width(12.dp))
                            Text(item.label, color = p.text, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                        }
                        HorizontalDivider(color = p.border)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("White background", Modifier.weight(1f), color = p.text, fontSize = 16.sp)
                        Switch(checked = light, onCheckedChange = { light = it })
                    }
                    OutlinedTextField(value = caption, onValueChange = { if (it.length <= SnapCard.MAX_LENGTH) caption = it },
                        modifier = Modifier.fillMaxWidth(), maxLines = 3, label = { Text("Message") },
                        supportingText = { Text(caption.length.toString() + " / " + SnapCard.MAX_LENGTH) },
                        colors = goldyFieldColors(), shape = RoundedCornerShape(16.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Include “" + person.nickname + "”", Modifier.weight(1f), color = p.text, fontSize = 16.sp)
                        Switch(checked = include, onCheckedChange = { include = it })
                    }
                    val design = SnapCard.create(person, today(), caption, style, light, include)
                    if (design == null) Text(if (person.count(today()) == 0) "Check in before creating a card."
                        else "Leave private details, codes and links off the card.",
                        color = p.muted, fontSize = 15.sp, lineHeight = 21.sp)
                    CardAction("Preview card", design != null) {
                        focus.clearFocus()
                        preview = design
                    }
                } else if (ready != null) {
                    Image(ready.image.asImageBitmap(), contentDescription = card.description,
                        modifier = Modifier.align(Alignment.CenterHorizontally).widthIn(max = 300.dp).fillMaxWidth().aspectRatio(0.8f))
                    Text("Only this image will be shared. Choose the app and recipient yourself.",
                        color = p.muted, fontSize = 15.sp, lineHeight = 21.sp)
                    CardAction("Open share sheet", true) {
                        val now = SystemClock.elapsedRealtime()
                        val activity = AndroidBridgeHolder.host?.getContext() as? Activity
                        if (now - lastShare >= 1500L && rendered === ready && preview === card &&
                            activity != null && view.hasWindowFocus() && !activity.isFinishing && !activity.isDestroyed) {
                            lastShare = now
                            note = if (share(activity, owner, person, card, ready)) ""
                            else "Couldn’t share this preview. Check your account and streak, then try again."
                        }
                    }
                } else if (note.isBlank()) {
                    Text("Preparing your preview…", color = p.muted)
                }
                if (note.isNotBlank()) Text(note, color = p.text, fontSize = 16.sp, lineHeight = 22.sp)
            }
        }
    }
}

@Composable
private fun CardAction(label: String, enabled: Boolean, action: () -> Unit) {
    val p = LocalGoldyPalette.current
    Button(onClick = action, enabled = enabled, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
        colors = ButtonDefaults.buttonColors(containerColor = p.ink, contentColor = p.onInk,
            disabledContainerColor = p.surfaceSubtle, disabledContentColor = p.muted)) {
        Text(label, fontSize = 17.sp)
    }
}

/** Shares the exact preview bytes. No direct target, text payload, saved file or contact lookup. */
private fun share(activity: Activity, owner: String, person: SnapStreak, card: SnapCard, rendered: RenderedCard): Boolean =
    runCatching {
        val prefs = activity.getSharedPreferences("goldy_v3_prefs", Context.MODE_PRIVATE)
        val latest = SnapListStore(owner, { key, fallback -> prefs.getString(key, fallback) ?: fallback },
            { _, _ -> error("Read only") }).load()?.people?.singleOrNull { it.id == person.id }
        if (latest != person || person.count(today()) != card.days || !SnapCardProvider.unlocked(activity)) return false
        val uri = SnapCardProvider.publish(activity, owner, rendered.png)
        try {
            val stream = ClipData.newUri(activity.contentResolver, "Streak card", uri)
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                clipData = stream
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            activity.startActivity(Intent.createChooser(send, "Share streak card").apply {
                clipData = stream
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            })
            true
        } catch (_: Exception) {
            SnapCardProvider.release(activity, uri)
            false
        }
    }.getOrDefault(false)

/** Fixed 4:5 print canvas. Multilingual captions wrap and fit instead of being clipped or ellipsized. */
private fun render(card: SnapCard): RenderedCard {
    val paper = 0xfffafafa.toInt()
    val black = 0xff050505.toInt()
    val ink = if (card.light) black else paper
    val image = Bitmap.createBitmap(1080, 1350, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(image)
    canvas.drawColor(if (card.light) paper else black)
    val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = ink }

    fun line(text: String, center: Float, size: Float, width: Float, bold: Boolean = true, outline: Boolean = false) {
        paint.reset()
        paint.isAntiAlias = true
        paint.color = ink
        paint.typeface = Typeface.create(if (bold) "sans-serif-black" else "sans-serif-medium", Typeface.NORMAL)
        paint.textSize = size
        val measured = paint.measureText(text)
        if (measured > width) paint.textSize *= width / measured
        paint.textAlign = Paint.Align.CENTER
        paint.style = if (outline) Paint.Style.STROKE else Paint.Style.FILL
        paint.strokeWidth = 3f
        if (outline) paint.alpha = 105
        canvas.drawText(text, 540f, center - (paint.ascent() + paint.descent()) / 2f, paint)
    }

    fun paragraph(text: String, center: Float, start: Int, limit: Int) {
        for (font in start downTo 20 step 2) {
            val type = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = ink
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                textSize = font.toFloat()
            }
            val layout = StaticLayout.Builder.obtain(text, 0, text.length, type, 888)
                .setAlignment(Layout.Alignment.ALIGN_CENTER).setIncludePad(true).build()
            if (layout.height > limit) continue
            canvas.save()
            canvas.translate(96f, center - layout.height / 2f)
            layout.draw(canvas)
            canvas.restore()
            return
        }
        error("Caption cannot fit")
    }

    val number = card.days.toString()
    paint.strokeWidth = 3f
    canvas.drawLine(84f, 155f, 996f, 155f, paint)
    canvas.drawLine(84f, 1000f, 996f, 1000f, paint)
    line("G O L D Y    /    C H E C K - I N", 100f, 29f, 870f, bold = false)
    when (card.style) {
        SnapDesign.Orbit -> {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 3f
            canvas.drawCircle(540f, 575f, 325f, paint)
            for (tick in 0 until 84) {
                val angle = tick * Math.PI * 2.0 / 84
                val x = cos(angle).toFloat()
                val y = sin(angle).toFloat()
                val end = if (tick % 7 == 0) 383f else 363f
                paint.strokeWidth = if (tick % 7 == 0) 5f else 2f
                canvas.drawLine(540f + x * 340, 575f + y * 340, 540f + x * end, 575f + y * end, paint)
            }
            line(number, 526f, 274f, 552f)
            line(card.unit, 720f, 47f, 410f, bold = false)
        }
        SnapDesign.Dots -> {
            line(number, 337f, 268f, 866f)
            line(card.unit, 511f, 43f, 700f, bold = false)
            for (i in 0 until 28) {
                paint.style = if (i < card.days) Paint.Style.FILL else Paint.Style.STROKE
                paint.strokeWidth = 3f
                canvas.drawCircle(144f + (i % 7) * 132f, 627f + (i / 7) * 98f, 32f, paint)
            }
        }
        SnapDesign.Poster -> {
            line(number, 307f, 250f, 875f, outline = true)
            line(number, 514f, 250f, 875f)
            line(number, 721f, 250f, 875f, outline = true)
            line(card.unit, 915f, 82f, 680f)
        }
    }
    if (card.name != null) paragraph(card.name, 1066f, 36, 100)
    if (card.caption.isNotEmpty()) paragraph(card.caption, if (card.name == null) 1165f else 1212f,
        54, if (card.name == null) 250 else 188)
    val output = ByteArrayOutputStream()
    check(image.compress(Bitmap.CompressFormat.PNG, 100, output))
    return RenderedCard(image, output.toByteArray())
}
