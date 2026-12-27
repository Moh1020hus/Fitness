package app.offlinefit

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.offlinefit.core.*
import kotlin.math.abs

/** The weigh-in nearest to a day, if there is one within four days. */
fun weightNear(d: AppData, day: Long) = d.weighIns.minByOrNull { abs(it.epochDay - day) }?.takeIf { abs(it.epochDay - day) <= 4 }?.kg

@Composable
fun CompareScreen(vm: FitViewModel) {
    var side by rememberSaveable { mutableStateOf(Side.entries.firstOrNull { s -> vm.photos.days.count { vm.photos.file(it, s).exists() } > 1 } ?: Side.FRONT) }
    var a by rememberSaveable { mutableStateOf<Long?>(null) }
    var b by rememberSaveable { mutableStateOf<Long?>(null) }
    var slide by rememberSaveable { mutableStateOf(false) }
    var picking by rememberSaveable { mutableStateOf<Int?>(null) }
    val days = remember(vm.photos.changes, side, vm.photos.days) { vm.photos.days.filter { vm.photos.file(it, side).exists() } }
    // The older one always comes first. A day without this side falls back to the first or the latest photo.
    val pair = listOf(a?.takeIf { it in days } ?: days.lastOrNull(), b?.takeIf { it in days } ?: days.firstOrNull())
    val old = pair.filterNotNull().minOrNull(); val new = pair.filterNotNull().maxOrNull()
    Page(t("Compare photos", "مقارنة الصور"), { vm.back() }) {
        Segments(Side.entries, side, { it.label }) { side = it }
        if (old == null || new == null || days.size < 2) Empty(Icons.Rounded.PhotoLibrary, t("Two photos of this side are needed", "يلزم صورتان من هذه الجهة"), t("Take the next one in the same place and light.", "التقط الصورة التالية في المكان والإضاءة نفسيهما."))
        else {
            Segments(listOf(false, true), slide, { if (it) t("Slider", "شريط التمرير") else t("Side by side", "جنبًا إلى جنب") }) { slide = it }
            if (slide) Slider(vm, old, new, side) else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf(old, new).forEach { Photo(vm, it, side, Modifier.weight(1f).aspectRatio(0.58f)) } }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf(old, new).forEachIndexed { i, day ->
                Column(Modifier.weight(1f).press { picking = i }.clip(CardShape).background(pal.card).padding(14.dp), Arrangement.spacedBy(3.dp)) {
                    Soft(if (i == 0) t("Before", "قبل") else t("After", "بعد"), style = Type.note)
                    Text(longDate(day), style = Type.head)
                    weightNear(vm.data, day)?.let { BigNumber(it.short(), kg) } ?: Soft(t("No weight noted", "لا يوجد وزن مسجل"))
                    Text(t("Change", "تغيير"), style = Type.sub, color = pal.accent)
                }
            } }
            val was = weightNear(vm.data, old); val now = weightNear(vm.data, new)
            Card { Text(t("${new - old} days between them", "بينهما ${new - old} يومًا"), style = Type.head); if (was != null && now != null) Soft(t("Weight changed by ${signed(now - was, 1)} kg", "تغيّر الوزن ${signed(now - was, 1)} كغ")) }
        }
    }
    picking?.let { i -> Sheet({ picking = null }) {
        Text(if (i == 0) t("Photo before", "الصورة قبل") else t("Photo after", "الصورة بعد"), style = Type.title)
        // Only photos on the right side of the other one can be picked.
        days.filter { if (i == 0) it < new!! else it > old!! }.chunked(3).forEach { row -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            row.forEach { day -> Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally) {
                Photo(vm, day, side, Modifier.fillMaxWidth().aspectRatio(0.72f)) { if (i == 0) { a = day; b = new } else { a = old; b = day }; picking = null }
                Text(longDate(day), style = Type.note, textAlign = TextAlign.Center); weightNear(vm.data, day)?.let { Soft("${it.short()} $kg", style = Type.note) }
            } }
            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
        } }
    } }
}

/** Both photos on top of each other; the line shows how much of each. */
@Composable
private fun Slider(vm: FitViewModel, old: Long, new: Long, side: Side) {
    var at by rememberSaveable { mutableFloatStateOf(0.5f) }
    BoxWithConstraints(Modifier.fillMaxWidth().aspectRatio(0.72f).clip(CardShape)
        .pointerInput(Unit) { detectTapGestures { at = (it.x / size.width).coerceIn(0f, 1f) } }
        .pointerInput(Unit) { detectHorizontalDragGestures { change, _ -> at = (change.position.x / size.width).coerceIn(0f, 1f) } }
        .semantics { contentDescription = t("Slider between before and after", "شريط بين قبل وبعد"); progressBarRangeInfo = ProgressBarRangeInfo(at, 0f..1f); setProgress { at = it.coerceIn(0f, 1f); true } }) {
        val rtl = Lang.arabic
        Photo(vm, if (rtl) old else new, side, Modifier.fillMaxSize())
        Photo(vm, if (rtl) new else old, side, Modifier.fillMaxSize().drawWithContent { clipRect(right = size.width * at) { this@drawWithContent.drawContent() } })
        // The line follows the finger, which is measured from the left in every language.
        Box(Modifier.fillMaxSize().drawWithContent { drawRect(Color.White, androidx.compose.ui.geometry.Offset(size.width * at - 1.5.dp.toPx(), 0f), androidx.compose.ui.geometry.Size(3.dp.toPx(), size.height)) })
        Box(Modifier.align(androidx.compose.ui.AbsoluteAlignment.CenterLeft).absoluteOffset(x = maxWidth * at - 20.dp).size(40.dp).clip(CircleShape).background(Color.White), Alignment.Center) { Icon(Icons.Rounded.UnfoldMore, null, Modifier.size(22.dp).graphicsLayerTurn(), tint = Color(0xFF202125)) }
        @Composable fun tag(text: String, where: Alignment) = Text(text, Modifier.align(where).padding(10.dp).clip(CircleShape).background(Color(0x99000000)).padding(horizontal = 10.dp, vertical = 4.dp), style = Type.note, color = Color.White)
        tag(shortDate(old), Alignment.BottomStart); tag(shortDate(new), Alignment.BottomEnd)
    }
}
private fun Modifier.graphicsLayerTurn() = this.then(Modifier.drawWithContent { drawContext.transform.rotate(90f, center); drawContent() })
