package app.offlinefit

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DirectionsWalk
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.offlinefit.core.*
import kotlin.math.abs
import kotlin.math.roundToInt

/** The upper part of the home page: up to four pages to swipe through. */
@Composable
fun TopPages(vm: FitViewModel, plan: WeightPlan) {
    val pages = homePages.inOrder(vm.data.homeOrder).map { it.first }.filter { it !in vm.data.hidden }
    if (pages.isEmpty()) return
    val state = rememberPagerState { pages.size }
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
        // All pages are kept ready, so that the height is that of the tallest and nothing jumps while swiping.
        HorizontalPager(state, Modifier.fillMaxWidth(), beyondViewportPageCount = 3, pageSpacing = 16.dp, verticalAlignment = Alignment.Top) { i ->
            when (pages.getOrNull(i)) { "p-rings" -> RingsPage(vm, plan); "p-week" -> WeekPage(vm, plan); "p-energy" -> EnergyPage(vm); "p-day" -> DayPage(vm, plan) }
        }
        if (pages.size > 1) Row(Modifier.fillMaxWidth().semantics { contentDescription = t("Page ${state.currentPage + 1} of ${pages.size}", "الصفحة ${state.currentPage + 1} من ${pages.size}") }, Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
            pages.indices.forEach { Box(Modifier.size(7.dp).clip(CircleShape).background(if (it == state.currentPage) pal.accent else pal.line)) }
        }
    }
}

@Composable
private fun RingsPage(vm: FitViewModel, plan: WeightPlan) {
    val day = vm.today; val sum = vm.data.totals(day); val steps = vm.steps.log[day].steps
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.press(shrink = false) { vm.diary(day) }) {
            TwoRings((sum.kcal / plan.targetKcal).toFloat(), steps / vm.data.stepGoal.toFloat(), 184.dp, 8.dp, 9.dp) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(sum.kcal.roundToInt().toString(), style = Type.huge.copy(fontSize = if (sum.kcal >= 1000) 44.sp else 54.sp), color = pal.energy, maxLines = 1)
                    Text(steps.toString(), style = Type.number, color = pal.steps, maxLines = 1)
                }
            }
        }
        Row(Modifier.padding(top = 18.dp), Arrangement.spacedBy(22.dp)) {
            Legend(Icons.Rounded.LocalFireDepartment, t("Calories", "السعرات"), pal.energy)
            Legend(Icons.AutoMirrored.Rounded.DirectionsWalk, t("Steps", "الخطوات"), pal.steps)
        }
        Row(Modifier.fillMaxWidth().padding(top = 26.dp, bottom = 6.dp)) {
            val left = plan.targetKcal - sum.kcal.roundToInt()
            Stat(abs(left).grouped(), if (left >= 0) t("kcal left", "سعرة متبقية") else t("kcal over", "سعرة زائدة"), Modifier.weight(1f)) { vm.diary(day) }
            Stat((plan.proteinG - sum.protein.roundToInt()).coerceAtLeast(0).toString(), t("g protein left", "غ بروتين متبقٍ"), Modifier.weight(1f)) { vm.diary(day) }
            Stat(vm.km(day).short(), t("km", "كم"), Modifier.weight(1f)) { vm.open(Screen.StepsPage) }
        }
    }
}

@Composable
private fun EatenOrLeft(left: Boolean, onPick: (Boolean) -> Unit) = Segments(listOf(false, true), left, { if (it) t("Remaining", "المتبقي") else t("Eaten", "المستهلك") }, back = pal.fill, onPick = onPick)

@Composable
private fun TopCard(title: String, onOpen: () -> Unit, content: @Composable ColumnScope.() -> Unit) = FitCard(title, onOpen = onOpen, content = content)

/** Monday to Sunday in four rows: calories, protein, fat and carbs. */
@Composable
private fun WeekPage(vm: FitViewModel, plan: WeightPlan) {
    var left by rememberSaveable { mutableStateOf(false) }
    val first = monday(vm.today); val days = (first..first + 6).toList()
    val sums = days.map { vm.data.totals(it) }; val plans = days.map { vm.planOn(it) ?: plan }
    TopCard(t("This week's nutrition", "تغذية هذا الأسبوع"), { vm.open(Screen.NutritionPage) }) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(Nutrient.KCAL, Nutrient.PROTEIN, Nutrient.FAT, Nutrient.CARBS).forEach { n ->
                val eaten = sums.sumOf { n.of(it) ?: 0.0 }; val all = plans.sumOf { n.target(it) ?: 0.0 }
                Row(Modifier.fillMaxWidth().semantics(true) { }, verticalAlignment = Alignment.CenterVertically) {
                    days.indices.forEach { i ->
                        val part = ((n.of(sums[i]) ?: 0.0) / (n.target(plans[i]) ?: 1.0).coerceAtLeast(1.0)).toFloat()
                        Box(Modifier.weight(1f), Alignment.Center) { Box(Modifier.size(15.dp, 34.dp).clip(RoundedCornerShape(4.dp)).background(n.color.copy(alpha = 0.16f)), Alignment.BottomCenter) { if (part > 0) Box(Modifier.fillMaxWidth().fillMaxHeight(part.coerceIn(0.06f, 1f)).background(n.color)) } }
                    }
                    Column(Modifier.width(92.dp), horizontalAlignment = Alignment.End) {
                        Text((if (left) all - eaten else eaten).roundToInt().grouped() + " " + n.unit, style = Type.sub.copy(fontWeight = FontWeight.SemiBold), maxLines = 1); Soft(n.label, style = Type.tiny, maxLines = 1)
                    }
                }
            }
            Row { days.indices.forEach { Text(letter(it + 1), Modifier.weight(1f), style = Type.note.copy(fontWeight = FontWeight.Bold), color = if (days[it] == vm.today) pal.text else pal.soft, textAlign = TextAlign.Center) }; Spacer(Modifier.width(92.dp)) }
        }
        EatenOrLeft(left) { left = it }
    }
}

/** What was eaten in 30 days against what was burned or planned. */
@Composable
private fun EnergyPage(vm: FitViewModel) {
    var plan by rememberSaveable { mutableStateOf(false) }
    val d = vm.data; val days = (vm.today - 29..vm.today).toList()
    val eaten = days.map { d.totals(it).kcal }
    val line = remember(d, plan, vm.today, vm.steps.log) { days.map { if (plan) (vm.planOn(it)?.targetKcal ?: 0).toDouble() else vm.plans.burn(it).kcal.toDouble() } }
    // Today is still going on, so it is drawn but not counted.
    val counted = days.indices.filter { eaten[it] > 0 && days[it] < vm.today }
    TopCard(t("Energy balance", "ميزان الطاقة"), { vm.open(if (plan) Screen.Calories else Screen.BurnPage) }) {
        val bar = pal.accent; val over = pal.orange; val base = pal.line; val rtl = Lang.arabic
        Canvas(Modifier.fillMaxWidth().height(104.dp).semantics { contentDescription = t("Calories eaten in 30 days", "السعرات المستهلكة في 30 يومًا") }) {
            val top = maxOf(eaten.max(), line.max()).coerceAtLeast(1.0) * 1.08; val slot = size.width / days.size
            fun y(v: Double) = (size.height - v / top * size.height).toFloat()
            eaten.forEachIndexed { i, v -> if (v > 0) drawRoundRect(bar, Offset(slot * i + slot * 0.16f, y(v)), Size(slot * 0.68f, size.height - y(v)), CornerRadius(3f)) }
            drawLine(base, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
            drawPath(Path().apply { line.forEachIndexed { i, v -> val x = slot * (i + 0.5f); if (i == 0) moveTo(x, y(v)) else lineTo(x, y(v)) } }, over, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        val a = if (counted.isEmpty()) null else counted.map { eaten[it] }.average().roundToInt(); val b = (if (counted.isEmpty()) line.last() else counted.map { line[it] }.average()).roundToInt()
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Part(a?.grouped() ?: "–", t("Eaten", "المستهلك"), bar); Soft("−", style = Type.title); Part(b.grouped(), if (plan) t("Target", "الهدف") else t("Burned", "المحروق"), over); Soft("=", style = Type.title); Part(a?.let { signed(it - b) } ?: "–", t("Difference", "الفرق"), null)
        }
        Segments(listOf(false, true), plan, { if (it) t("Against targets", "مقابل الأهداف") else t("Against burned", "مقابل المحروق") }) { plan = it }
    }
}
@Composable
private fun Part(value: String, label: String, color: androidx.compose.ui.graphics.Color?) = Column(horizontalAlignment = Alignment.CenterHorizontally) { Text(value, style = Type.title.copy(fontWeight = FontWeight.Normal), maxLines = 1); if (color != null) Key(label, color) else Soft(label, style = Type.note) }

/** Today as a half ring with the macros below it. */
@Composable
private fun DayPage(vm: FitViewModel, plan: WeightPlan) {
    var left by rememberSaveable { mutableStateOf(true) }
    val sum = vm.data.totals(vm.today)
    TopCard(t("Today's nutrition", "تغذية اليوم"), { vm.open(Screen.NutritionPage) }) {
        val color = pal.energy; val track = pal.energyTrack; val part = (sum.kcal / plan.targetKcal).toFloat().coerceIn(0f, 1f)
        Box(Modifier.fillMaxWidth().height(112.dp), Alignment.BottomCenter) {
            Canvas(Modifier.width(204.dp).fillMaxHeight()) {
                val w = 10.dp.toPx(); val s = Size(size.width - w, (size.height - w) * 2)
                drawArc(track, 180f, 180f, false, Offset(w / 2, w / 2), s, style = Stroke(w, cap = StrokeCap.Round))
                if (part > 0) drawArc(color, 180f, 180f * part, false, Offset(w / 2, w / 2), s, style = Stroke(w, cap = StrokeCap.Round))
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                val rest = plan.targetKcal - sum.kcal.roundToInt()
                Text((if (left) abs(rest) else sum.kcal.roundToInt()).grouped(), style = Type.number.copy(fontSize = 36.sp), color = color)
                Soft(if (!left) t("kcal eaten", "سعرة مستهلكة") else if (rest >= 0) t("kcal left", "سعرة متبقية") else t("kcal over", "سعرة زائدة"), style = Type.note)
                Soft(t("Target ${plan.targetKcal.grouped()}", "الهدف ${plan.targetKcal.grouped()}"), style = Type.note)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            listOf(Nutrient.PROTEIN to plan.proteinG, Nutrient.FAT to plan.fatG, Nutrient.CARBS to plan.carbsG).forEach { (n, goal) ->
                val now = n.of(sum) ?: 0.0
                Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
                    Key(n.label, n.color)
                    val rest = goal - now.roundToInt()
                    Text(if (left) (if (rest >= 0) t("$rest g left", "بقي $rest غ") else t("${-rest} g over", "زيادة ${-rest} غ")) else "${now.roundToInt()} / $goal $gram", style = Type.sub.copy(fontWeight = FontWeight.SemiBold), maxLines = 1)
                    Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(n.color.copy(alpha = 0.18f))) { if (now > 0) Box(Modifier.fillMaxWidth((now / goal.coerceAtLeast(1)).toFloat().coerceIn(0f, 1f)).fillMaxHeight().clip(CircleShape).background(n.color)) }
                }
            }
        }
        EatenOrLeft(left) { left = it }
    }
}

/** What the home page shows and in which order. */
@Composable
fun EditHomeScreen(vm: FitViewModel) {
    val d = vm.data
    fun toggle(id: String) = vm.update { it.copy(hidden = if (id in it.hidden) it.hidden - id else it.hidden + id) }
    @Composable fun Rows(all: List<Pair<String, String>>) {
        val list = all.inOrder(d.homeOrder)
        fun move(i: Int, by: Int) { val ids = list.map { it.first }.toMutableList(); if (i + by in ids.indices) { ids.add(i + by, ids.removeAt(i)); vm.update { x -> x.copy(homeOrder = ids + x.homeOrder.filter { it !in ids }) } } }
        list.forEachIndexed { i, (id, name) ->
            val on = id !in d.hidden
            if (i > 0) Divider()
            RowItem(name, color = if (on) pal.text else pal.soft, trail = {
                RoundButton(Icons.Rounded.KeyboardArrowUp, t("Up: $name", "أعلى: $name"), tint = if (i > 0) pal.accent else pal.line, size = 32.dp) { move(i, -1) }
                RoundButton(Icons.Rounded.KeyboardArrowDown, t("Down: $name", "أسفل: $name"), tint = if (i < list.lastIndex) pal.accent else pal.line, size = 32.dp) { move(i, 1) }
                Spacer(Modifier.width(4.dp))
                Switch(on, { toggle(id) }, Modifier.semantics { contentDescription = name }, colors = SwitchDefaults.colors(checkedThumbColor = pal.onAccent, checkedTrackColor = pal.accent, uncheckedThumbColor = pal.soft, uncheckedTrackColor = pal.fill, uncheckedBorderColor = pal.soft))
            })
            val parts = homeParts[id]
            if (on && parts != null) Chips(parts.map { it.second }, parts.filter { it.first !in d.hidden }.map { it.second }.toSet(), Modifier.padding(horizontal = 16.dp).padding(bottom = 8.dp)) { n -> toggle(parts.first { it.second == n }.first) }
        }
    }
    Page(t("Change the home page", "تعديل الصفحة الرئيسية"), { vm.back() }) {
        Group(t("Pages at the top", "الصفحات في الأعلى"), t("Swipe sideways on the home page to see them.", "اسحب جانبيًا في الصفحة الرئيسية لرؤيتها.")) { Rows(homePages) }
        Group(t("Cards", "البطاقات")) { Rows(homeCards) }
        if (d.homeOrder.isNotEmpty() || d.hidden.any { h -> homePages.any { it.first == h } || homeCards.any { it.first == h } || homeParts.values.flatten().any { it.first == h } }) LinkButton(t("Back to the first layout", "العودة إلى الترتيب الأصلي"), Modifier.fillMaxWidth()) {
            val own = (homePages + homeCards + homeParts.values.flatten()).map { it.first }.toSet(); vm.update { it.copy(homeOrder = emptyList(), hidden = it.hidden - own) }
        }
    }
}
