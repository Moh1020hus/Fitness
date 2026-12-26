package app.offlinefit

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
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
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt

private fun date(day: Long): String = LocalDate.ofEpochDay(day).format(DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH))

@Composable
fun ProgressScreen(vm: FitViewModel) {
    val d = vm.data
    val plan = vm.plan ?: return
    Page("Progress") {
        WeightPanel(vm, plan)
        val days = (vm.today - 13..vm.today).toList()
        val kcal = days.map { d.totals(it).kcal }
        Panel {
            Text("Calories, last 14 days", style = MaterialTheme.typography.titleMedium)
            val logged = kcal.filter { it > 0 }
            if (logged.isEmpty()) Muted("Log some food to see this.") else {
                Muted("Average ${logged.average().roundToInt().grouped()} kcal on ${logged.size} logged days")
                Bars(days, kcal, plan.targetKcal.toDouble())
            }
        }
        Panel {
            Text("Training", style = MaterialTheme.typography.titleMedium)
            if (d.workouts.isEmpty()) Muted("Finish a workout to see this.") else {
                val week = d.workouts.count { it.epochDay > vm.today - 7 }
                Text("$week workouts in the last 7 days, ${d.workouts.size} in total")
                Records(d.workouts)
                HorizontalDivider()
                d.workouts.takeLast(8).reversed().forEach { w ->
                    Text("${date(w.epochDay)}: ${w.dayName}")
                    Muted("${w.setCount} sets, ${w.durationMin} min" + if (w.volumeKg > 0) ", ${w.volumeKg.roundToInt().grouped()} kg lifted" else "")
                }
            }
        }
    }
}

@Composable
private fun Records(workouts: List<Workout>) {
    val done = workouts.flatMap { it.exercises }.map { it.exerciseId }.distinct().mapNotNull { ExerciseLibrary[it] }
    var picked by rememberSaveable { mutableStateOf<String?>(null) }
    fun series(id: String) = workouts.sortedBy { it.epochDay }.mapNotNull { w ->
        w.exercises.firstOrNull { it.exerciseId == id }?.sets?.mapNotNull(Progression::oneRepMax)?.maxOrNull()?.let { WeighIn(w.epochDay, it) }
    }.groupBy { it.epochDay }.map { (_, s) -> s.maxBy { it.kg } }
    val lifts = done.filter { series(it.id).isNotEmpty() }
    if (lifts.isEmpty()) return
    val id = picked ?: lifts.maxBy { series(it.id).size }.id
    Text("Estimated best single lift")
    Choices(lifts, lifts.firstOrNull { it.id == id }, { it.name }) { picked = it.id }
    val s = series(id)
    Text("${s.maxOf { it.kg }.short()} kg", style = MaterialTheme.typography.headlineSmall)
    if (s.size > 1) Lines(s, null, "kg")
}

@Composable
private fun WeightPanel(vm: FitViewModel, plan: WeightPlan) {
    val d = vm.data
    var text by rememberSaveable { mutableStateOf("") }
    var all by rememberSaveable { mutableStateOf(false) }
    Panel {
        Text("Weight", style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            NumberField("Today, kg", text, { text = it }, Modifier.weight(1f))
            val kg = text.num()?.takeIf { it in 30.0..300.0 }
            Button({ vm.update { it.withWeighIn(WeighIn(vm.today, kg!!)) }; text = "" }, enabled = kg != null) { Text("Save") }
        }
        if (d.weighIns.size > 1) {
            Muted("Line: trend. Dots: weigh-ins.")
            Lines(WeightTrend.smooth(d.weighIns), d.weighIns, "kg")
        }
        val rate = WeightTrend.kgPerWeek(d.weighIns, vm.today)
        if (rate == null) Muted("Weigh in at least 4 times over 2 weeks and the app checks whether your plan works.")
        else {
            Text("Last 4 weeks: ${"%+.2f".format(Locale.US, rate)} kg a week. Plan: ${"%+.2f".format(Locale.US, plan.weeklyChangeKg)}.")
            val fix = WeightTrend.suggestedAdjustment(rate, plan.weeklyChangeKg)
            val profile = d.profile
            if (fix == null) Muted("You are on track.")
            else if (profile != null) {
                Text("Eating ${abs(fix)} kcal ${if (fix > 0) "more" else "less"} a day should bring you back on plan.")
                OutlinedButton({ vm.update { it.copy(profile = profile.copy(kcalAdjustment = (profile.kcalAdjustment + fix).coerceIn(-600, 600))) }; vm.message = "Daily target updated" }) { Text("Change my target") }
            }
        }
        if (d.weighIns.isNotEmpty()) TextButton({ all = !all }) { Text(if (all) "Hide the list" else "Show all weigh-ins") }
        if (all) d.weighIns.reversed().forEach { w ->
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text("${date(w.epochDay)}   ${w.kg.short()} kg")
                IconButton({ vm.update { it.copy(weighIns = it.weighIns - w) } }) { Icon(Icons.Default.Delete, "Remove ${date(w.epochDay)}") }
            }
        }
    }
}

// Charts. Series blue and its dark step come from a palette checked for colour blindness.

@Composable private fun series() = if (isSystemInDarkTheme()) Color(0xFF338CED) else Color(0xFF257DE0)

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
    val color = series(); val ink = MaterialTheme.colorScheme.onSurfaceVariant; val grid = MaterialTheme.colorScheme.surfaceContainerHighest; val surface = MaterialTheme.colorScheme.surfaceContainerLow
    val measure = rememberTextMeasurer(); val style = MaterialTheme.typography.labelSmall.copy(color = ink)
    var touch by remember(line.size) { mutableStateOf<Float?>(null) }
    val every = line + dots.orEmpty()
    val t = ticks(every.minOf { it.kg }, every.maxOf { it.kg })
    val x0 = line.first().epochDay; val span = (line.last().epochDay - x0).coerceAtLeast(1).toFloat()
    val left = with(androidx.compose.ui.platform.LocalDensity.current) { (t.maxOf { measure.measure(it.short(), style).size.width } + 8.dp.toPx()) }
    var width by remember { mutableFloatStateOf(0f) }
    val at = touch?.let { x -> line.indices.minByOrNull { i -> abs(left + (line[i].epochDay - x0) / span * (width - left - 12) - x) } } ?: line.lastIndex
    Text("${date(line[at].epochDay)}: ${line[at].kg.short()} $unit" + (dots?.firstOrNull { it.epochDay == line[at].epochDay }?.let { ", weighed ${it.kg.short()}" } ?: ""), style = MaterialTheme.typography.bodyMedium)
    Canvas(Modifier.fillMaxWidth().height(170.dp).scrub { touch = it }.semantics { contentDescription = "Chart from ${line.first().kg.short()} to ${line.last().kg.short()} $unit" }) {
        width = size.width
        val bottom = size.height - 20.dp.toPx(); val top = 8.dp.toPx()
        fun x(w: WeighIn) = left + (w.epochDay - x0) / span * (size.width - left - 12)
        fun y(v: Double) = (bottom - (v - t.first()) / (t.last() - t.first()) * (bottom - top)).toFloat()
        t.forEach { v ->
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
    val color = series(); val ink = MaterialTheme.colorScheme.onSurfaceVariant; val grid = MaterialTheme.colorScheme.surfaceContainerHighest
    val measure = rememberTextMeasurer(); val style = MaterialTheme.typography.labelSmall.copy(color = ink)
    var touch by remember { mutableStateOf<Float?>(null) }
    var width by remember { mutableFloatStateOf(1f) }
    val t = ticks(0.0, maxOf(target, values.max()))
    val left = with(androidx.compose.ui.platform.LocalDensity.current) { (t.maxOf { measure.measure(it.roundToInt().grouped(), style).size.width } + 8.dp.toPx()) }
    val at = touch?.let { ((it - left) / ((width - left) / days.size)).toInt().coerceIn(days.indices) } ?: days.lastIndex
    Text("${date(days[at])}: ${values[at].roundToInt().grouped()} kcal", style = MaterialTheme.typography.bodyMedium)
    Canvas(Modifier.fillMaxWidth().height(170.dp).scrub { touch = it }.semantics { contentDescription = "Calories per day against a target of ${target.roundToInt()}" }) {
        width = size.width
        val bottom = size.height - 20.dp.toPx(); val top = 14.dp.toPx(); val slot = (size.width - left) / days.size; val bar = minOf(24.dp.toPx(), slot * 0.7f)
        fun y(v: Double) = (bottom - v / t.last() * (bottom - top)).toFloat()
        t.forEach { v ->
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
        val m = measure.measure("Target ${target.roundToInt().grouped()}", style); drawText(m, topLeft = Offset(size.width - m.size.width, y(target) - m.size.height - 1.dp.toPx()))
        drawText(measure.measure(date(days.first()), style), topLeft = Offset(left, bottom + 4.dp.toPx()))
        measure.measure(date(days.last()), style).let { drawText(it, topLeft = Offset(size.width - it.size.width, bottom + 4.dp.toPx())) }
    }
}
