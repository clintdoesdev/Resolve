package com.novapixelstudios.resolve.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.novapixelstudios.resolve.design.Field
import com.novapixelstudios.resolve.design.Icons
import com.novapixelstudios.resolve.design.LocalLook
import com.novapixelstudios.resolve.design.Pill
import com.novapixelstudios.resolve.design.Sheet
import com.novapixelstudios.resolve.design.Small
import com.novapixelstudios.resolve.design.Txt
import com.novapixelstudios.resolve.design.Type
import com.novapixelstudios.resolve.design.surface
import com.novapixelstudios.resolve.design.type
import com.novapixelstudios.resolve.planner.Item
import com.novapixelstudios.resolve.planner.Part
import com.novapixelstudios.resolve.planner.Routine
import com.novapixelstudios.resolve.planner.Say

/** Keeps parts while another page is open, the way they are kept in the database. */
val PartsSaver = Saver<List<Part>, String>({ Routine.write(it).orEmpty() }, { Routine.read(it) })

/** Opens the small things an item is made of. */
@Composable
fun PartsField(parts: List<Part>, onClick: () -> Unit) =
    Field(Icons.Steps, "Parts", Modifier.fillMaxWidth(), value = if (parts.isEmpty()) "None" else "${Say.things(parts.size, "part")}, ${Say.minutes(Routine.minutes(parts))}", arrow = true, onClick = onClick)

/** A few small things back to back, typed one a line. The timer then goes from one to the next by itself. */
@Composable
fun PartsSheet(parts: List<Part>, onClose: () -> Unit, onDone: (List<Part>) -> Unit) {
    var text by rememberSaveable { mutableStateOf(Routine.text(Routine.fresh(parts))) }
    val typed = remember(text) { Routine.typed(text) }
    Sheet(onClose, "One thing after another") {
        NoteField(text, "Water and stretch 5\nRead ten pages 10\nShower 5") { text = it }
        if (typed.isEmpty()) Small("One thing a line, with its minutes. The timer goes from one to the next by itself.", size = 15)
        else Column { typed.forEachIndexed { i, part -> PartRow(i, part) } }
        Pill(if (typed.isEmpty()) "No parts" else "Use them, ${Say.minutes(Routine.minutes(typed))}", Modifier.fillMaxWidth()) { onDone(typed) }
    }
}

@Composable
private fun PartRow(i: Int, part: Part) {
    val look = LocalLook.current
    Row(Modifier.fillMaxWidth().heightIn(min = 46.dp).padding(horizontal = 4.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        Box(Modifier.size(30.dp).surface(CircleShape, look.card2, shade = false), Alignment.Center) { Txt("${i + 1}", type(14, 540, 1f, figures = true)) }
        Txt(part.title, Type.title, Modifier.weight(1f), lines = 2)
        Small(Say.minutes(part.minutes), size = 15, figures = true)
    }
}

/** The parts as arcs around the glass: lime behind, the light of the quarter now, and the track ahead. */
@Composable
fun PartsRing(item: Item, ms: Long, radius: Float) {
    val look = LocalLook.current
    val total = Routine.minutes(item.parts).coerceAtLeast(1)
    val spot = item.spot(ms)
    val on = spot?.index ?: item.parts.size
    Canvas(Modifier.size(((radius + 26) * 2).dp)) {
        val r = (radius + 17).dp.toPx()
        val box = Size(r * 2, r * 2)
        val at = Offset(center.x - r, center.y - r)
        val stroke = Stroke(6.dp.toPx(), cap = StrokeCap.Round)
        // Round ends reach over the end of an arc, so the gap has to hold two of them.
        val gap = if (item.parts.size == 1) 0f else Math.toDegrees(11.0.dp.toPx() / r.toDouble()).toFloat()
        var from = -90f
        item.parts.forEachIndexed { i, part ->
            val sweep = part.minutes * 360f / total
            val long = (sweep - gap).coerceAtLeast(.5f)
            drawArc(look.track, from + gap / 2, long, false, at, box, style = stroke)
            val part1 = if (i < on) 1f else if (i == on) spot!!.passed else 0f
            if (part1 > .005f) drawArc(if (i < on) look.lime else look.ember, from + gap / 2, long * part1, false, at, box, style = stroke)
            from += sweep
        }
    }
}
