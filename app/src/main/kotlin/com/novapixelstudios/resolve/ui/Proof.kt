package com.novapixelstudios.resolve.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.novapixelstudios.resolve.Route
import com.novapixelstudios.resolve.data.Aim
import com.novapixelstudios.resolve.data.Backups
import com.novapixelstudios.resolve.design.Card
import com.novapixelstudios.resolve.design.Headline
import com.novapixelstudios.resolve.design.Icons
import com.novapixelstudios.resolve.design.Label
import com.novapixelstudios.resolve.design.LocalLook
import com.novapixelstudios.resolve.design.Pill
import com.novapixelstudios.resolve.design.RoundButton
import com.novapixelstudios.resolve.design.Small
import com.novapixelstudios.resolve.design.SoftPill
import com.novapixelstudios.resolve.design.Txt
import com.novapixelstudios.resolve.design.Type
import com.novapixelstudios.resolve.design.press
import com.novapixelstudios.resolve.design.type
import com.novapixelstudios.resolve.planner.Counts
import com.novapixelstudios.resolve.planner.Feel
import com.novapixelstudios.resolve.planner.Item
import com.novapixelstudios.resolve.planner.PaceState
import com.novapixelstudios.resolve.planner.Proof
import com.novapixelstudios.resolve.planner.ProofKind
import com.novapixelstudios.resolve.planner.Say
import java.io.File
import java.nio.ByteBuffer
import kotlin.math.ceil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Records what shows a must was done: a number, how it felt, a note or a photo, and what it moved. */
@Composable
fun ProofPage(id: Long) {
    val shell = LocalShell.current
    val look = LocalLook.current
    val context = LocalContext.current
    val item by remember(id) { shell.store.item(id) }.live(null)
    val saved by remember(id) { shell.store.proof(id) }.live(null)
    val it = item ?: return
    val step = shell.stepOf(it)
    val aim = shell.aimOf(it)
    val asksNumber = step?.proof == ProofKind.NUMBER || step?.counts == Counts.LOGGED_NUMBER
    val unit = step?.proofUnit ?: if (step?.counts == Counts.LOGGED_NUMBER) aim?.target?.unit else null

    var number by remember(id) { mutableDoubleStateOf(Double.NaN) }
    var feel by remember(id) { mutableStateOf<Feel?>(null) }
    var note by remember(id) { mutableStateOf<String?>(null) }
    var photo by remember(id) { mutableStateOf<String?>(null) }
    LaunchedEffect(saved, asksNumber) {
        saved?.let { p -> if (number.isNaN()) number = p.number ?: Double.NaN; feel = feel ?: p.feel; note = note ?: p.note; photo = photo ?: p.photo }
        if (asksNumber && number.isNaN()) number = guess(it.title)
    }
    val choose = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) shell.act { photo = keepPhoto(context, uri) ?: photo }
    }
    val finishes = step?.counts == Counts.WHEN_FINISHED && !step.finished
    var finished by remember(id) { mutableStateOf(false) }
    val times = it.startedAt?.let { from -> "${Say.time(shell.graph.now.localAt(from).toLocalTime())} to ${Say.time(shell.graph.now.localAt(it.answeredAt ?: from).toLocalTime())}" }

    // Closing the day goes on with the next card. From anywhere else it is back to today.
    fun leave() {
        if (shell.nav.stack.any { page -> page is Route.Answer }) return shell.nav.back()
        shell.act {
            shell.nav.start(Route.Today)
            shell.resolvedIfOver(it.day)
        }
    }
    Page(gap = 18.dp, foot = {
        Pill("Keep it", Modifier.fillMaxWidth()) {
            shell.act {
                shell.store.keep(Proof(id, number.takeUnless { n -> n.isNaN() }, unit, note?.trim()?.takeIf { n -> n.isNotEmpty() }, photo, feel))
                if (finished) shell.store.finish(step!!.id)
                shell.tick()
                leave()
            }
        }
    }) {
        BackBar(times ?: Say.near(it.day, shell.today).replaceFirstChar { c -> c.uppercase() }, onBack = { leave() })
        Headline("${it.title},", "done")
        if (asksNumber) NumberCard(number, unit, it, onChange = { n -> number = n; shell.tick() })
        else if (it.tookMinutes != null) Card(radius = 32.dp, padding = PaddingValues(20.dp)) {
            Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally) {
                Txt(Say.minutes(it.tookMinutes!!), type(46, 300, 1.05f, -.04f))
                Small("planned ${Say.minutes(it.minutes)}", size = 15)
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Label("How did it feel?")
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                for ((f, text) in listOf(Feel.EASY to "Easy", Feel.RIGHT to "Right", Feel.HARD to "Hard")) {
                    val (wash, ink) = when (f) { Feel.EASY -> look.limeWash to look.limeInk; Feel.RIGHT -> look.violetWash to look.violetInk; Feel.HARD -> look.emberWash to look.emberInk }
                    val on = feel == f
                    Box(
                        Modifier.weight(1f).press(role = Role.RadioButton, state = if (on) "Chosen" else null) { feel = if (on) null else f; shell.tick() }
                            .heightIn(min = 52.dp).clip(CircleShape).background(wash).then(if (on) Modifier.border(1.75.dp, ink, CircleShape) else Modifier), Alignment.Center,
                    ) { Txt(text, type(16, 550), color = ink) }
                }
            }
        }
        if (note != null) NoteField(note!!, "What happened?") { n -> note = n }
        photo?.let { name -> Photo(context.filesDir, name) }
        if (note == null || photo == null) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            if (note == null) SoftPill("Add a note", Modifier.weight(1f), Icons.Pencil) { note = "" }
            if (photo == null) SoftPill("Add a photo", Modifier.weight(1f), Icons.Camera) { choose.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
        }
        if (finishes) Row(
            Modifier.press(role = Role.Checkbox, state = if (finished) "Yes" else "No") { finished = !finished; shell.tick() }.fillMaxWidth().heightIn(min = 60.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f).padding(start = 4.dp)) { Txt("Is “${step.title}” finished?", Type.title); Small("It then counts for ${aim?.target?.title ?: "your goal"}") }
            com.novapixelstudios.resolve.design.Switch(finished)
        }
        if (aim != null) Moved(aim, shell)
    }
}

/** The first number in the words of the item is a good guess for what was done: "Run 5 km" starts at 5. */
private fun guess(title: String): Double = Regex("\\d+(?:[.,]\\d+)?").find(title)?.value?.replace(',', '.')?.toDoubleOrNull() ?: 1.0

@Composable
private fun NumberCard(number: Double, unit: String?, item: Item, onChange: (Double) -> Unit) {
    val look = LocalLook.current
    val n = if (number.isNaN()) 0.0 else number
    val by = if (n < 20) .1 else 1.0
    val whole = unit in setOf("pages", "times", "calls", "words")
    val stepBy = if (whole) 1.0 else by
    Card(radius = 32.dp, padding = PaddingValues(horizontal = 18.dp, vertical = 22.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            RoundButton(Icons.Minus, "Less", size = 56.dp) { onChange(((n - stepBy).coerceAtLeast(0.0) * 10).let(Math::round) / 10.0) }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Txt(Say.number(n), type(66, 300, 1f, -.045f, figures = true))
                Small(listOfNotNull(unit, item.tookMinutes?.let { "in ${Say.minutes(it)}" }).joinToString(" "), size = 15)
            }
            RoundButton(Icons.Plus, "More", size = 56.dp, ink = look.ink) { onChange(((n + stepBy) * 10).let(Math::round) / 10.0) }
        }
    }
}

/** What this one item did for its goal. */
@Composable
private fun Moved(aim: Aim, shell: Shell) {
    val look = LocalLook.current
    val pace = aim.pace(shell.today)
    val total = aim.target.amount
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Label("What it moved")
        Card(padding = PaddingValues(18.dp), gap = 14.dp) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Txt(aim.goal.title, Type.title, Modifier.weight(1f), lines = 1)
                Small("${Say.number(aim.done)} of ${Say.number(total)} ${aim.target.unit}", size = 15)
            }
            if (total <= 60 && total % 1.0 == 0.0) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(if (total > 40) 2.dp else 3.dp)) {
                val done = aim.done.toInt()
                repeat(total.toInt()) { i -> Box(Modifier.weight(1f).height(22.dp).clip(RoundedCornerShape(3.dp)).background(if (i == done - 1) look.ember else if (i < done) look.lime else look.track)) }
            } else com.novapixelstudios.resolve.design.Bar((aim.done / total).toFloat(), look.lime, height = 10.dp)
            Small(
                when {
                    pace.state == PaceState.LANDED -> "The target is reached."
                    pace.weeksLeft <= 0 -> "The quarter is over."
                    pace.needed >= 1 -> "${Say.count(ceil(pace.needed - 1e-9).toInt())} a week from here keeps the date."
                    else -> "${Say.perWeek(pace.needed).replaceFirstChar { it.uppercase() }} keeps the date."
                },
            )
        }
    }
}

@Composable
private fun Photo(files: File, name: String) {
    val picture by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, name) {
        value = withContext(Dispatchers.IO) { BitmapFactory.decodeFile(File(files, "photos/$name").path)?.asImageBitmap() }
    }
    picture?.let { Image(it, "Photo kept as proof", Modifier.fillMaxWidth().aspectRatio((it.width.toFloat() / it.height).coerceIn(.8f, 2.4f)).clip(RoundedCornerShape(26.dp)).background(Color.Black), contentScale = ContentScale.Crop) }
}

/** The longest side of a photo that is kept. Bigger than a screen only makes a backup bigger. */
private const val SIDE = 1600

/** Copies a picked picture into the app, and gives its name. */
private suspend fun keepPhoto(context: Context, uri: Uri): String? = withContext(Dispatchers.IO) {
    runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()
}?.let { keepPhoto(context, it) }

/** Keeps a picture, upright and no bigger than a screen, and gives its name. */
internal suspend fun keepPhoto(context: Context, bytes: ByteArray): String? = withContext(Dispatchers.IO) {
    runCatching {
        val picture = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(bytes))) { decoder, info, _ ->
                val scale = SIDE / maxOf(info.size.width, info.size.height).toFloat()
                if (scale < 1) decoder.setTargetSize((info.size.width * scale).toInt(), (info.size.height * scale).toInt())
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        } else upright(bytes)
        val name = "proof-${System.currentTimeMillis()}.jpg"
        File(Backups.photoFolder(context).apply { mkdirs() }, name).outputStream().use { picture.compress(Bitmap.CompressFormat.JPEG, 82, it) }
        name
    }.getOrNull()
}

/** Before Android 9 nothing turned a photo by itself, and most cameras only write down which way is up. */
@SuppressLint("ExifInterface")
private fun upright(bytes: ByteArray): Bitmap {
    val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, size)
    var less = 1
    while (maxOf(size.outWidth, size.outHeight) / (less * 2) >= SIDE) less *= 2
    val picture = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = less })
    val turn = when (ExifInterface(bytes.inputStream()).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
        ExifInterface.ORIENTATION_ROTATE_90 -> 90f
        ExifInterface.ORIENTATION_ROTATE_180 -> 180f
        ExifInterface.ORIENTATION_ROTATE_270 -> 270f
        else -> return picture
    }
    return Bitmap.createBitmap(picture, 0, 0, picture.width, picture.height, Matrix().apply { postRotate(turn) }, true)
}
