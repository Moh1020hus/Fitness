package app.offlinefit

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Icon
import androidx.compose.ui.platform.LocalContext
import androidx.health.connect.client.PermissionController
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.rounded.*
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

private val spans = listOf(7, 14, 30)

/** What was eaten, by day, against the plan. */
@Composable
fun CaloriesScreen(vm: FitViewModel) {
    val d = vm.data
    val plan = vm.plan ?: return
    var span by rememberSaveable { mutableIntStateOf(14) }
    val days = (vm.today - span + 1..vm.today).toList()
    val totals = days.map { d.totals(it) }
    val logged = totals.filter { it.kcal > 0 }
    Page(t("Calories", "السعرات"), { vm.back() }, actions = { PlainButton(Icons.Rounded.Restaurant, t("Food today", "طعام اليوم")) { vm.diary(vm.today) } }) {
        Segments(spans, span, { t("$it days", "$it يومًا") }) { span = it }
        FitCard(t("Calories eaten", "السعرات المستهلكة"), t("Last $span days", "آخر $span يومًا")) {
            if (logged.isEmpty()) Soft(t("Log some food to see this.", "سجّل بعض الطعام لترى هذا.")) else {
                Column { BigNumber(logged.map { it.kcal }.average().roundToInt().grouped(), kcalUnit); Soft(t("Average on ${logged.size} logged days", "المعدل في ${logged.size} أيام مسجلة"), style = Type.note) }
                key(span) { Bars(days, totals.map { it.kcal }, plan.targetKcal.toDouble(), kcalUnit) }
            }
        }
        if (logged.isNotEmpty()) {
            FitCard(t("Protein", "البروتين"), t("Last $span days", "آخر $span يومًا")) {
                Column { BigNumber(logged.map { it.protein }.average().roundToInt().toString(), gram); Soft(t("Average on logged days", "المعدل في الأيام المسجلة"), style = Type.note) }
                key(span) { Bars(days, totals.map { it.protein }, plan.proteinG.toDouble(), gram) }
            }
            Group(t("Average a day", "المعدل اليومي")) {
                RowItem(t("Carbs", "الكربوهيدرات"), value = "${logged.map { it.carbs }.average().roundToInt()} / ${plan.carbsG} $gram"); Divider()
                RowItem(t("Fat", "الدهون"), value = "${logged.map { it.fat }.average().roundToInt()} / ${plan.fatG} $gram")
            }
        }
        val good = days.indices.count { reached(totals[it].kcal, vm.planOn(days[it])?.targetKcal ?: plan.targetKcal) }
        Soft(t("Goal reached on $good of $span days. A day counts when you eat between 85 and 110 percent of its target.", "تحقق الهدف في $good من $span يومًا. يُحتسب اليوم إذا أكلت بين 85 و110 بالمئة من هدفه."), Modifier.padding(horizontal = 16.dp), Type.note)
    }
}

/** Steps, and where they come from. */
@Composable
fun StepsScreen(vm: FitViewModel) {
    val d = vm.data; val context = LocalContext.current
    var span by rememberSaveable { mutableIntStateOf(7) }
    val days = (vm.today - span + 1..vm.today).toList()
    val steps = days.map { vm.steps.log[it].steps.toDouble() }
    var phone by remember { mutableStateOf(mayCount(context) && vm.steps.hasSensor) }
    var watch by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { watch = vm.steps.mayRead() }
    fun connected() { vm.update { it.copy(followActivity = true) }; vm.message = t("Steps are connected", "تم ربط الخطوات") }
    val askPhone = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) { phone = vm.steps.listen(); if (phone) connected() } else vm.message = t("Allow physical activity in the phone settings", "اسمح بالنشاط البدني في إعدادات الهاتف") }
    val askWatch = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) { granted -> watch = Steps.NEEDED.first() in granted; if (watch) { connected(); vm.viewModelScope.launch { vm.steps.sync() } } }
    Page(t("Steps", "الخطوات"), { vm.back() }) {
        val today = vm.steps.log[vm.today]
        Box(Modifier.fillMaxWidth(), Alignment.Center) {
            Ring(today.steps / d.stepGoal.toFloat(), pal.steps, Modifier.size(170.dp), 8.dp, pal.stepsTrack) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) { Text(today.steps.grouped(), style = Type.huge.copy(fontSize = 40.sp), color = pal.steps); Soft(t("of ${d.stepGoal.grouped()}", "من ${d.stepGoal.grouped()}")) }
            }
        }
        if (phone || watch) {
            Segments(spans, span, { t("$it days", "$it يومًا") }) { span = it }
            FitCard(t("Steps", "الخطوات"), t("Last $span days", "آخر $span يومًا")) {
                Column { Text((steps.filter { it > 0 }.ifEmpty { listOf(0.0) }.average().roundToInt()).grouped(), style = Type.number, color = pal.accent); Soft(t("Average a day", "المعدل اليومي"), style = Type.note) }
                key(span) { Bars(days, steps, d.stepGoal.toDouble(), t("steps", "خطوة")) }
            }
            Group { RowItem(t("Distance today", "المسافة اليوم"), value = "${vm.km(vm.today).short()} ${t("km", "كم")}"); Divider(); RowItem(t("Burned by moving today", "ما أحرقته بالحركة اليوم"), value = "${vm.burned(vm.today)} $kcalUnit") }
        }
        Group(t("Where steps come from", "مصدر الخطوات"), t("If both are on, the higher number of the day counts, so nothing is counted twice.", "إذا كان كلاهما مفعلًا يُحتسب العدد الأعلى في اليوم، فلا يُحسب شيء مرتين.")) {
            RowItem(t("This phone", "هذا الهاتف"), sub = if (!vm.steps.hasSensor) t("This phone has no step sensor", "لا يوجد مستشعر خطوات في هذا الهاتف") else if (phone) t("Counting, also when the app is closed", "يعدّ حتى عندما يكون التطبيق مغلقًا") else t("Counts while you carry it", "يعدّ أثناء حمله"), lead = { Badge(Icons.Rounded.PhoneAndroid, pal.steps) },
                trail = { if (phone) Icon(Icons.Rounded.CheckCircle, t("On", "مفعل"), tint = pal.energy) else if (vm.steps.hasSensor) Pill(t("Connect", "ربط")) { if (Build.VERSION.SDK_INT >= 29) askPhone.launch(Manifest.permission.ACTIVITY_RECOGNITION) else { phone = vm.steps.listen(); if (phone) connected() } } })
            Divider(68.dp)
            RowItem(t("Watch or band", "ساعة أو سوار"), sub = if (vm.steps.shares) t("Through Health Connect, which most watch apps can write to", "عبر Health Connect الذي تدعمه معظم تطبيقات الساعات") else t("Needs Health Connect, which this phone does not have", "يحتاج إلى Health Connect غير الموجود على هذا الهاتف"), lead = { Badge(Icons.Rounded.Watch, pal.steps) },
                trail = { if (watch) Icon(Icons.Rounded.CheckCircle, t("On", "مفعل"), tint = pal.energy) else if (vm.steps.shares) Pill(t("Connect", "ربط")) { runCatching { askWatch.launch(Steps.NEEDED.toSet()) } } })
        }
        Group(note = t("The daily target starts lower in the morning and grows with every step and workout. Switched off, it uses the activity level from your details.", "يبدأ الهدف اليومي أقل في الصباح ويزداد مع كل خطوة وتمرين. عند إيقافه يُستخدم مستوى النشاط من بياناتك.")) {
            SwitchRow(t("Match calories to my activity", "ضبط السعرات حسب نشاطي"), null, d.followActivity) { on -> vm.update { it.copy(followActivity = on) } }
            Divider()
            RowItem(t("Goal a day", "الهدف اليومي"), trail = { Stepper(d.stepGoal.grouped(), t("Fewer steps", "خطوات أقل"), t("More steps", "خطوات أكثر"), { vm.update { it.copy(stepGoal = (it.stepGoal - 500).coerceAtLeast(1000)) } }, { vm.update { it.copy(stepGoal = (it.stepGoal + 500).coerceAtMost(40_000)) } }) })
        }
    }
}

@Composable
fun WeightScreen(vm: FitViewModel) = Page(t("Weight", "الوزن"), { vm.back() }) { vm.plan?.let { WeightPanel(vm, it) } }

/** Finished workouts and best lifts. */
@Composable
fun WorkoutsScreen(vm: FitViewModel) {
    val d = vm.data
    var open by remember { mutableStateOf<Workout?>(null) }
    Page(t("Workouts", "التمارين"), { vm.back() }) {
        if (d.workouts.isEmpty()) Empty(Icons.Rounded.FitnessCenter, t("No workouts yet", "لا توجد تمارين بعد"), t("Finish a workout to see your records.", "أنهِ تمرينًا لترى أرقامك.")) else {
            // Minutes, week by week
            val day = vm.today; val monday = day - (java.time.LocalDate.ofEpochDay(day).dayOfWeek.value - 1)
            val weeks = (7 downTo 0).map { monday - it * 7L }
            FitCard(t("Minutes a week", "الدقائق في الأسبوع"), t("Last 8 weeks", "آخر 8 أسابيع")) { Bars(weeks, weeks.map { w -> d.workouts.filter { it.epochDay in w..w + 6 }.sumOf { it.durationMin }.toDouble() }, null, t("min", "دقيقة")) }
            Records(d.workouts)
            Group(t("${d.workouts.size} workouts", "${d.workouts.size} تمارين")) {
                d.workouts.takeLast(30).reversed().forEachIndexed { i, w ->
                    if (i > 0) Divider()
                    RowItem(w.label, sub = t("${setsText(w.setCount)}, ${w.durationMin} min", "${w.setCount} مجموعات، ${w.durationMin} دقيقة") + if (w.volumeKg > 0) t(", ${w.volumeKg.roundToInt().grouped()} kg lifted", "، رفعت ${w.volumeKg.roundToInt().grouped()} كغ") else "", value = date(w.epochDay), chevron = true) { open = w }
                }
            }
        }
    }
    open?.let { w ->
        Sheet({ open = null }) {
            Column { Text(w.label, style = Type.title); Soft(date(w.epochDay)) }
            Group { w.exercises.forEachIndexed { i, x -> if (i > 0) Divider(); RowItem(ExerciseLibrary[x.exerciseId]?.name ?: x.exerciseId, sub = x.sets.joinToString(if (Lang.arabic) "، " else ", ") { s -> (if (s.weightKg > 0) "${s.weightKg.short()} ${t("kg", "كغ")} × " else "") + s.amount }, lead = { ExerciseLibrary[x.exerciseId]?.let { MoveBadge(it) } }) } }
            LinkButton(t("Delete this workout", "حذف هذا التمرين"), Modifier.fillMaxWidth(), color = pal.red) { vm.update { it.copy(workouts = it.workouts - w) }; open = null }
        }
    }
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
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Group {
            NumberRow(t("Today", "اليوم"), text, t("kg", "كغ")) { text = it }
            MainButton(t("Save weight", "حفظ الوزن"), Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp), enabled = kg != null, quiet = true) { vm.update { it.withWeighIn(WeighIn(vm.today, kg!!)) }; text = ""; vm.message = t("Weight saved", "تم حفظ الوزن") }
        }
        FitCard(t("Trend", "الاتجاه"), t("Line: trend. Dots: weigh-ins.", "الخط: الاتجاه. النقاط: القياسات.")) {
            if (d.weighIns.size > 1) {
                Lines(WeightTrend.smooth(d.weighIns), d.weighIns, t("kg", "كغ"))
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

// Charts

@Composable private fun series() = pal.accent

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
private fun Bars(days: List<Long>, values: List<Double>, target: Double?, unit: String) {
    val color = series(); val ink = pal.soft; val grid = pal.line; val surface = pal.card
    val measure = rememberTextMeasurer(); val style = Type.tiny.copy(color = ink)
    var touch by remember { mutableStateOf<Float?>(null) }
    var width by remember { mutableFloatStateOf(1f) }
    val targetText = target?.let { t("Target ${it.roundToInt().grouped()}", "الهدف ${it.roundToInt().grouped()}") }
    val steps = ticks(0.0, maxOf(target ?: 1.0, values.max()))
    val left = with(androidx.compose.ui.platform.LocalDensity.current) { (steps.maxOf { measure.measure(it.roundToInt().grouped(), style).size.width } + 8.dp.toPx()) }
    val at = touch?.let { ((it - left) / ((width - left) / days.size)).toInt().coerceIn(days.indices) } ?: days.lastIndex
    Text("${date(days[at])}: ${values[at].roundToInt().grouped()} $unit", style = Type.sub.copy(fontWeight = FontWeight.SemiBold))
    Canvas(Modifier.fillMaxWidth().height(170.dp).scrub { touch = it }.semantics { contentDescription = (targetText?.let { "$it. " } ?: "") + "${date(days.last())}: ${values.last().roundToInt()} $unit" }) {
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
        if (target != null) {
            drawLine(ink, Offset(left, y(target)), Offset(size.width, y(target)), 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx())))
            // The words sit on a patch of the card, so that bars behind them do not make them hard to read.
            val m = measure.measure(targetText!!, style); val at0 = Offset(size.width - m.size.width, y(target) - m.size.height - 3.dp.toPx())
            drawRoundRect(surface.copy(alpha = 0.85f), at0 - Offset(6f, 2f), Size(m.size.width + 6f, m.size.height + 4f), CornerRadius(6f)); drawText(m, topLeft = at0)
        }
        drawText(measure.measure(date(days.first()), style), topLeft = Offset(left, bottom + 4.dp.toPx()))
        measure.measure(date(days.last()), style).let { drawText(it, topLeft = Offset(size.width - it.size.width, bottom + 4.dp.toPx())) }
    }
}
