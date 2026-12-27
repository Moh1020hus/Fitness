package app.offlinefit

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.Text
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import app.offlinefit.core.*
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt

private fun date(day: Long) = shortDate(day)

@Composable
fun ProgressScreen(vm: FitViewModel) {
    val d = vm.data
    val plan = vm.plan ?: return
    Page(t("Progress", "التقدم")) {
        val week = d.workouts.count { it.epochDay > vm.today - 7 }
        val days = (vm.today - 13..vm.today).toList()
        val kcal = days.map { d.totals(it).kcal }
        val logged = kcal.filter { it > 0 }
        Row(Modifier.height(IntrinsicSize.Max), Arrangement.spacedBy(12.dp)) {
            Tile(t("Workouts in 7 days", "تمارين في 7 أيام"), "$week", pal.energy, Modifier.weight(1f).fillMaxHeight())
            Tile(t("Days with food logged", "أيام سجلت فيها الطعام"), t("${logged.size} of 14", "${logged.size} من 14"), pal.carbs, Modifier.weight(1f).fillMaxHeight())
            Tile(t("Current weight", "الوزن الحالي"), "${(d.currentProfile?.weightKg ?: 0.0).short()} ${t("kg", "كغ")}", pal.fat, Modifier.weight(1f).fillMaxHeight())
        }
        WeightPanel(vm, plan)
        Card {
            Text(t("Calories, last 14 days", "السعرات في آخر 14 يومًا"), style = Type.head)
            if (logged.isEmpty()) Soft(t("Log some food to see this.", "سجّل بعض الطعام لترى هذا.")) else {
                Soft(t("Average ${logged.average().roundToInt().grouped()} kcal on logged days", "المعدل ${logged.average().roundToInt().grouped()} سعرة في الأيام المسجلة"))
                Bars(days, kcal, plan.targetKcal.toDouble())
            }
        }
        if (d.workouts.isEmpty()) Card { Text(t("Training", "التدريب"), style = Type.head); Soft(t("Finish a workout to see your records.", "أنهِ تمرينًا لترى أرقامك.")) } else {
            Records(d.workouts)
            var open by remember { mutableStateOf<Workout?>(null) }
            Group(t("Workouts", "التمارين"), t("${d.workouts.size} in total", "المجموع ${d.workouts.size}")) {
                d.workouts.takeLast(12).reversed().forEachIndexed { i, w ->
                    if (i > 0) Divider()
                    RowItem(w.label, sub = t("${w.setCount} sets, ${w.durationMin} min", "${w.setCount} مجموعات، ${w.durationMin} دقيقة") + if (w.volumeKg > 0) t(", ${w.volumeKg.roundToInt().grouped()} kg lifted", "، رفعت ${w.volumeKg.roundToInt().grouped()} كغ") else "", value = date(w.epochDay), chevron = true) { open = w }
                }
            }
            open?.let { w ->
                Sheet({ open = null }) {
                    Column { Text(w.label, style = Type.title); Soft(date(w.epochDay)) }
                    Group { w.exercises.forEachIndexed { i, x -> if (i > 0) Divider(); RowItem(ExerciseLibrary[x.exerciseId]?.name ?: x.exerciseId, sub = x.sets.joinToString(if (Lang.arabic) "، " else ", ") { s -> (if (s.weightKg > 0) "${s.weightKg.short()} ${t("kg", "كغ")} × " else "") + s.amount }) } }
                    LinkButton(t("Delete this workout", "حذف هذا التمرين"), Modifier.fillMaxWidth(), color = pal.red) { vm.update { it.copy(workouts = it.workouts - w) }; open = null }
                }
            }
        }
        Spacer(Modifier.height(70.dp))
    }
}

@Composable
private fun Tile(label: String, value: String, color: Color, modifier: Modifier) = Column(modifier.clip(RoundedCornerShape(22.dp)).background(pal.card).padding(14.dp), Arrangement.SpaceBetween) {
    Box(Modifier.size(22.dp, 4.dp).clip(RoundedCornerShape(2.dp)).background(color)); Spacer(Modifier.height(8.dp))
    Text(value, style = Type.title.copy(fontSize = 20.sp), maxLines = 1); Soft(label, style = Type.note)
}

@Composable
private fun Records(workouts: List<Workout>) {
    val done = workouts.flatMap { it.exercises }.map { it.exerciseId }.distinct().mapNotNull { ExerciseLibrary[it] }
    var picked by rememberSaveable { mutableStateOf<String?>(null) }
    fun best(id: String, of: (SetLog) -> Double?) = workouts.sortedBy { it.epochDay }.mapNotNull { w ->
        w.exercises.firstOrNull { it.exerciseId == id }?.sets?.mapNotNull(of)?.maxOrNull()?.let { WeighIn(w.epochDay, it) }
    }.groupBy { it.epochDay }.map { (_, s) -> s.maxBy { it.kg } }
    fun weights(id: String) = best(id, Progression::oneRepMax)
    if (done.isEmpty()) return
    val e = done.firstOrNull { it.id == picked } ?: done.maxBy { x -> workouts.count { w -> w.exercises.any { it.exerciseId == x.id } } }
    // Exercises without weight, such as pull-ups, are followed by their longest set.
    val loaded = weights(e.id).isNotEmpty()
    val s = if (loaded) weights(e.id) else best(e.id) { it.amount.toDouble() }
    val unit = if (loaded) t("kg", "كغ") else when (e.measure) { Measure.REPS -> t("reps", "تكرارات"); Measure.SECONDS -> t("seconds", "ثوانٍ"); Measure.MINUTES -> t("minutes", "دقائق") }
    Card {
        Text(t("Records", "أفضل الأرقام"), style = Type.head)
        Chips(done.map { it.name }, setOf(e.name)) { n -> picked = done.first { it.name == n }.id }
        Column { Soft(if (loaded) t("Estimated best single lift", "أفضل رفعة واحدة تقديرية") else t("Best set", "أفضل مجموعة"), style = Type.note); Text("${s.maxOf { it.kg }.short()} $unit", style = Type.number) }
        if (s.size > 1) Lines(s, null, unit) else Soft(t("Do it once more to see a chart.", "كرره مرة أخرى لترى الرسم البياني."))
    }
}

@Composable
private fun WeightPanel(vm: FitViewModel, plan: WeightPlan) {
    val d = vm.data
    var text by rememberSaveable { mutableStateOf("") }
    var all by rememberSaveable { mutableStateOf(false) }
    val kg = text.num()?.takeIf { it in 30.0..300.0 }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Group(t("Weight", "الوزن")) {
            NumberRow(t("Today", "اليوم"), text, t("kg", "كغ")) { text = it }
            MainButton(t("Save weight", "حفظ الوزن"), Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp), enabled = kg != null, quiet = true) { vm.update { it.withWeighIn(WeighIn(vm.today, kg!!)) }; text = "" }
        }
        Card {
            if (d.weighIns.size > 1) {
                Lines(WeightTrend.smooth(d.weighIns), d.weighIns, t("kg", "كغ"))
                Soft(t("Line: trend. Dots: weigh-ins.", "الخط: الاتجاه. النقاط: القياسات."), style = Type.note)
            }
            val rate = WeightTrend.kgPerWeek(d.weighIns, vm.today)
            if (rate == null) Soft(t("Weigh in at least 4 times over 2 weeks and the app checks whether your plan works.", "سجّل وزنك 4 مرات على الأقل خلال أسبوعين ليتحقق التطبيق من نجاح خطتك."))
            else {
                val real = "%+.2f".format(Locale.US, rate); val want = "%+.2f".format(Locale.US, plan.weeklyChangeKg)
                Text(t("Last 4 weeks: $real kg a week. Plan: $want.", "آخر 4 أسابيع: \u200e$real\u200e كغ في الأسبوع. الخطة: \u200e$want\u200e."))
                val fix = WeightTrend.suggestedAdjustment(rate, plan.weeklyChangeKg)
                val profile = d.profile
                if (fix == null) Soft(t("You are on track.", "أنت على المسار الصحيح."))
                else if (profile != null) {
                    Soft(if (fix > 0) t("Eating ${abs(fix)} kcal more a day should bring you back on plan.", "زيادة ${abs(fix)} سعرة يوميًا تعيدك إلى الخطة.") else t("Eating ${abs(fix)} kcal less a day should bring you back on plan.", "تقليل ${abs(fix)} سعرة يوميًا يعيدك إلى الخطة."))
                    MainButton(t("Change my target", "تعديل هدفي"), quiet = true) { vm.update { it.copy(profile = profile.copy(kcalAdjustment = (profile.kcalAdjustment + fix).coerceIn(-600, 600))) }; vm.message = t("Daily target updated", "تم تحديث الهدف اليومي") }
                }
            }
            if (d.weighIns.isNotEmpty()) LinkButton(if (all) t("Hide the list", "إخفاء القائمة") else t("Show all weigh-ins", "عرض كل القياسات")) { all = !all }
        }
        if (all) Group { d.weighIns.reversed().forEachIndexed { i, w ->
            if (i > 0) Divider()
            RowItem(date(w.epochDay), value = "${w.kg.short()} ${t("kg", "كغ")}", trail = { RoundButton(Icons.Rounded.DeleteOutline, t("Remove ${date(w.epochDay)}", "إزالة ${date(w.epochDay)}"), tint = pal.red, size = 30.dp) { vm.update { it.copy(weighIns = it.weighIns - w) } } })
        } }
    }
}

// Charts. Series blue and its dark step come from a palette checked for colour blindness.

@Composable private fun series() = if (pal.dark) Color(0xFF338CED) else Color(0xFF257DE0)

private fun ticks(lo: Double, hi: Double): List<Double> {
    val raw = (hi - lo).coerceAtLeast(1e-6) / 3
    val mag = 10.0.pow(floor(log10(raw)))
    val step = listOf(1.0, 2.0, 5.0, 10.0).first { it * mag >= raw } * mag
    return generateSequence(floor(lo / step) * step) { it + step }.takeWhile { it < hi + step }.toList().let { t -> if (t.size < 2) listOf(t[0], t[0] + step) else t }
}

private fun Modifier.scrub(onX: (Float?) -> Unit) = pointerInput(Unit) {
    awaitEachGesture {
        onX(awaitFirstDown(requireUnconsumed = false).position.x)
        while (true) { val e = awaitPointerEvent(); if (e.changes.none { it.pressed }) break; onX(e.changes.first().position.x) }
    }
}

@Composable
private fun Lines(line: List<WeighIn>, dots: List<WeighIn>?, unit: String) {
    val color = series(); val ink = pal.soft; val grid = pal.line; val surface = pal.card
    val measure = rememberTextMeasurer(); val style = Type.tiny.copy(color = ink)
    var touch by remember(line.size) { mutableStateOf<Float?>(null) }
    val every = line + dots.orEmpty()
    val steps = ticks(every.minOf { it.kg }, every.maxOf { it.kg })
    val x0 = line.first().epochDay; val span = (line.last().epochDay - x0).coerceAtLeast(1).toFloat()
    val left = with(androidx.compose.ui.platform.LocalDensity.current) { (steps.maxOf { measure.measure(it.short(), style).size.width } + 8.dp.toPx()) }
    var width by remember { mutableFloatStateOf(0f) }
    val at = touch?.let { x -> line.indices.minByOrNull { i -> abs(left + (line[i].epochDay - x0) / span * (width - left - 12) - x) } } ?: line.lastIndex
    Text("${date(line[at].epochDay)}: ${line[at].kg.short()} $unit" + (dots?.firstOrNull { it.epochDay == line[at].epochDay }?.let { t(", weighed ${it.kg.short()}", "، القياس ${it.kg.short()}") } ?: ""), style = Type.sub.copy(fontWeight = FontWeight.SemiBold))
    Canvas(Modifier.fillMaxWidth().height(170.dp).scrub { touch = it }.semantics { contentDescription = t("Chart from ${line.first().kg.short()} to ${line.last().kg.short()} $unit", "رسم من ${line.first().kg.short()} إلى ${line.last().kg.short()} $unit") }) {
        width = size.width
        val bottom = size.height - 20.dp.toPx(); val top = 8.dp.toPx()
        fun x(w: WeighIn) = left + (w.epochDay - x0) / span * (size.width - left - 12)
        fun y(v: Double) = (bottom - (v - steps.first()) / (steps.last() - steps.first()) * (bottom - top)).toFloat()
        steps.forEach { v ->
            drawLine(grid, Offset(left, y(v)), Offset(size.width, y(v)), 1.dp.toPx())
            val m = measure.measure(v.short(), style); drawText(m, topLeft = Offset(0f, y(v) - m.size.height / 2))
        }
        drawText(measure.measure(date(x0), style), topLeft = Offset(left, bottom + 4.dp.toPx()))
        measure.measure(date(line.last().epochDay), style).let { if (line.size > 1) drawText(it, topLeft = Offset(size.width - it.size.width, bottom + 4.dp.toPx())) }
        dots?.forEach { drawCircle(ink.copy(alpha = 0.45f), 3.dp.toPx(), Offset(x(it), y(it.kg))) }
        val path = Path().apply { line.forEachIndexed { i, w -> if (i == 0) moveTo(x(w), y(w.kg)) else lineTo(x(w), y(w.kg)) } }
        drawPath(path, color, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        val p = Offset(x(line[at]), y(line[at].kg))
        if (touch != null) drawLine(ink, Offset(p.x, top), Offset(p.x, bottom), 1.dp.toPx())
        drawCircle(surface, 6.dp.toPx(), p); drawCircle(color, 4.dp.toPx(), p)
    }
}

@Composable
private fun Bars(days: List<Long>, values: List<Double>, target: Double) {
    val color = series(); val ink = pal.soft; val grid = pal.line
    val measure = rememberTextMeasurer(); val style = Type.tiny.copy(color = ink)
    var touch by remember { mutableStateOf<Float?>(null) }
    var width by remember { mutableFloatStateOf(1f) }
    val targetText = t("Target ${target.roundToInt().grouped()}", "الهدف ${target.roundToInt().grouped()}")
    val steps = ticks(0.0, maxOf(target, values.max()))
    val left = with(androidx.compose.ui.platform.LocalDensity.current) { (steps.maxOf { measure.measure(it.roundToInt().grouped(), style).size.width } + 8.dp.toPx()) }
    val at = touch?.let { ((it - left) / ((width - left) / days.size)).toInt().coerceIn(days.indices) } ?: days.lastIndex
    Text("${date(days[at])}: ${values[at].roundToInt().grouped()} $kcalUnit", style = Type.sub.copy(fontWeight = FontWeight.SemiBold))
    Canvas(Modifier.fillMaxWidth().height(170.dp).scrub { touch = it }.semantics { contentDescription = t("Calories per day against a target of ${target.roundToInt()}", "السعرات يوميًا مقابل هدف ${target.roundToInt()}") }) {
        width = size.width
        val bottom = size.height - 20.dp.toPx(); val top = 14.dp.toPx(); val slot = (size.width - left) / days.size; val bar = minOf(24.dp.toPx(), slot * 0.7f)
        fun y(v: Double) = (bottom - v / steps.last() * (bottom - top)).toFloat()
        steps.forEach { v ->
            drawLine(grid, Offset(left, y(v)), Offset(size.width, y(v)), 1.dp.toPx())
            val m = measure.measure(v.roundToInt().grouped(), style); drawText(m, topLeft = Offset(0f, y(v) - m.size.height / 2))
        }
        values.forEachIndexed { i, v ->
            if (v > 0) {
                val x = left + slot * i + (slot - bar) / 2; val r = CornerRadius(4.dp.toPx())
                drawPath(Path().apply { addRoundRect(RoundRect(androidx.compose.ui.geometry.Rect(Offset(x, y(v)), Size(bar, bottom - y(v))), topLeft = r, topRight = r)) }, color.copy(alpha = if (touch == null || i == at) 1f else 0.45f))
            }
        }
        drawLine(ink, Offset(left, y(target)), Offset(size.width, y(target)), 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx())))
        val m = measure.measure(targetText, style); drawText(m, topLeft = Offset(size.width - m.size.width, y(target) - m.size.height - 1.dp.toPx()))
        drawText(measure.measure(date(days.first()), style), topLeft = Offset(left, bottom + 4.dp.toPx()))
        measure.measure(date(days.last()), style).let { drawText(it, topLeft = Offset(size.width - it.size.width, bottom + 4.dp.toPx())) }
    }
}
