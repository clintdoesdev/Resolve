package com.novapixelstudios.resolve.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.novapixelstudios.resolve.Route
import com.novapixelstudios.resolve.design.Card
import com.novapixelstudios.resolve.design.Headline
import com.novapixelstudios.resolve.design.ItemRow
import com.novapixelstudios.resolve.design.LocalLook
import com.novapixelstudios.resolve.design.Pill
import com.novapixelstudios.resolve.design.SlideBar
import com.novapixelstudios.resolve.design.Small
import com.novapixelstudios.resolve.design.Sound
import com.novapixelstudios.resolve.design.Txt
import com.novapixelstudios.resolve.design.type
import com.novapixelstudios.resolve.planner.Rules
import com.novapixelstudios.resolve.planner.Say

/** Makes today smaller, honestly: one slider decides how much stays. */
@Composable
fun RoughPage() {
    val shell = LocalShell.current
    val look = LocalLook.current
    val today = shell.today
    val items by remember(today) { shell.store.items(today) }.live(null)
    val order = items?.let(Rules::keepOrder) ?: return
    val total = order.size
    var keep by remember(total) { mutableIntStateOf(minOf(2, (total - 1).coerceAtLeast(1))) }
    val to = remember(today) { generateSequence(today.plusDays(1)) { it.plusDays(1) }.first { !shell.settings.hours.restsOn(it) } }
    val go = total - keep
    val name = Say.weekday(to)

    Page(gap = 16.dp, foot = {
        Pill(if (go == 0) "Keep today as it is" else "Move ${Say.count(go).lowercase()} to $name", Modifier.fillMaxWidth(), enabled = total > 0) {
            shell.act {
                if (go > 0) {
                    shell.store.shrink(today, keep, to)
                    shell.sound.play(Sound.MOVED)
                    shell.say("Today is smaller now")
                }
                shell.nav.start(Route.Today)
            }
        }
    }) {
        BackBar("Rough day")
        Headline(if (keep == total) "Keep all ${Say.count(total).lowercase()}." else "Keep ${Say.count(keep).lowercase()}.", if (go == 0) "Nothing moves." else "Move ${Say.count(go).lowercase()}.")
        if (total > 1) Card(padding = PaddingValues(start = 18.dp, end = 18.dp, top = 20.dp, bottom = 14.dp), gap = 10.dp) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Txt(Say.minutes(order.take(keep).sumOf { it.minutes }), type(20, 560, figures = true))
                Small("was ${Say.minutes(order.sumOf { it.minutes })}", figures = true)
            }
            SlideBar(keep, 1..total step 1, "How many stay today", color = look.ember, knob = 32.dp, say = { "$it of $total stay" }) { keep = it; shell.sound.tick(.7f) }
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            order.forEachIndexed { i, item ->
                val stays = i < keep
                ItemRow(null, item.title, shell.under(item).let { if (item.must) it else Say.minutes(item.minutes) }, quiet = !stays, plain = !stays, end = {
                    Txt(if (stays) "Today" else Say.shortDay(to).substringBefore(' '), type(14, 560), color = if (stays) look.limeInk else look.violetInk)
                })
            }
        }
    }
}
