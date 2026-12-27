package app.offlinefit

import android.Manifest
import android.app.DatePickerDialog
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import app.offlinefit.core.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.roundToInt

val cm get() = t("cm", "سم")

/** The phone's own calendar, for days up to today. */
fun pickDay(c: Context, day: Long, latest: Long, onPick: (Long) -> Unit) {
    val d = LocalDate.ofEpochDay(day)
    DatePickerDialog(c, android.R.style.Theme_DeviceDefault_Dialog_Alert, { _, y, m, x -> onPick(minOf(latest, LocalDate.of(y, m + 1, x).toEpochDay())) }, d.year, d.monthValue - 1, d.dayOfMonth)
        .apply { datePicker.maxDate = LocalDate.ofEpochDay(latest).atTime(12, 0).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli() }.show()
}

// One number over time: chart, average and list. Used for weight, body fat and every measurement.

private enum class Span(val days: Int) {
    WEEK(7), MONTH(30), QUARTER(91), HALF(182), YEAR(365), ALL(100_000);
    val label get() = when (this) { WEEK -> t("1W", "أسبوع"); MONTH -> t("1M", "شهر"); QUARTER -> t("3M", "3 ش"); HALF -> t("6M", "6 ش"); YEAR -> t("1Y", "سنة"); ALL -> t("All", "الكل") }
}

@Composable
fun NumberHistory(vm: FitViewModel, name: String, points: List<WeighIn>, unit: String, trend: Boolean, range: ClosedFloatingPointRange<Double>, extra: @Composable () -> Unit = {}, onRemove: (Long) -> Unit, onSave: (Long, Double) -> Unit) {
    var span by rememberSaveable { mutableStateOf(Span.QUARTER) }
    var edit by remember { mutableStateOf<Long?>(null) }
    val shown = points.filter { it.epochDay > vm.today - span.days }
    Segments(Span.entries, span, { it.label }) { span = it }
    FitCard(name, null, onAdd = { edit = vm.today }, addLabel = t("Add for today", "إضافة لليوم")) {
        if (shown.isEmpty()) Soft(if (points.isEmpty()) t("Nothing saved yet. Tap the plus to begin.", "لا شيء محفوظ بعد. اضغط زائد للبدء.") else t("Nothing in this time.", "لا شيء في هذه المدة."), style = Type.body)
        else {
            Row(Modifier.fillMaxWidth()) {
                Column(Modifier.weight(1f)) { BigNumber(shown.last().kg.short(), unit); Soft(t("Latest", "الأحدث"), style = Type.note) }
                Column(Modifier.weight(1f)) { BigNumber(shown.map { it.kg }.average().short(), unit, pal.text); Soft(t("Average", "المتوسط"), style = Type.note) }
                Column(Modifier.weight(1f)) { BigNumber(if (shown.size > 1) signed(shown.last().kg - shown.first().kg) else "–", unit, pal.text); Soft(t("Difference", "الفرق"), style = Type.note) }
            }
            if (shown.size > 1) key(span) { if (trend) Lines(WeightTrend.smooth(shown), shown, unit) else Lines(shown, null, unit) } else Soft(t("Save it once more to see a chart.", "سجّل مرة أخرى لترى الرسم البياني."))
            if (trend && shown.size > 1) Soft(t("Line: trend. Dots: weigh-ins.", "الخط: الاتجاه. النقاط: القياسات."), style = Type.note)
        }
    }
    extra()
    points.reversed().take(200).groupBy { YearMonth.from(LocalDate.ofEpochDay(it.epochDay)) }.forEach { (m, list) ->
        Group("${monthName(m.monthValue)} ${m.year}") { list.forEachIndexed { i, w -> if (i > 0) Divider(); RowItem(dayName(w.epochDay, vm.today), sub = shortDate(w.epochDay), value = "${w.kg.short()} $unit", trail = { Icon(Icons.Rounded.Edit, t("Change", "تعديل"), Modifier.size(18.dp), tint = pal.soft) }) { edit = w.epochDay } } }
    }
    edit?.let { day -> NumberSheet(vm, name, unit, day, { d -> points.firstOrNull { it.epochDay == d }?.kg }, range, { edit = null }, onRemove, onSave) }
}

/** One value for one day, new or changed. */
@Composable
fun NumberSheet(vm: FitViewModel, name: String, unit: String, start: Long, at: (Long) -> Double?, range: ClosedFloatingPointRange<Double>, close: () -> Unit, onRemove: (Long) -> Unit, onSave: (Long, Double) -> Unit) = Sheet(close) {
    val context = LocalContext.current
    var day by rememberSaveable { mutableLongStateOf(start) }
    var text by rememberSaveable(day) { mutableStateOf(at(day)?.short().orEmpty()) }
    val v = text.num()
    Text(name, style = Type.title)
    Group(note = if (text.isNotEmpty() && (v == null || v !in range)) t("From ${range.start.short()} to ${range.endInclusive.short()} $unit.", "من ${range.start.short()} إلى ${range.endInclusive.short()} $unit.") else null) {
        RowItem(t("Day", "اليوم"), value = if (day == vm.today) t("Today", "اليوم") else longDate(day), chevron = true) { pickDay(context, day, vm.today) { day = it } }; Divider()
        NumberRow(name, text, unit, error = v != null && v !in range) { text = it }
    }
    MainButton(t("Save", "حفظ"), enabled = v != null && v in range) { onSave(day, v!!); vm.message = t("Saved", "تم الحفظ"); close() }
    if (at(day) != null) LinkButton(t("Remove", "إزالة"), Modifier.fillMaxWidth(), color = pal.red) { onRemove(day); close() }
}

@Composable
fun BodyFatScreen(vm: FitViewModel) {
    val d = vm.data
    val guess = d.currentProfile?.let { BodyFatEstimate.fromTape(it, d.sizes) }
    Page(t("Body fat", "دهون الجسم"), { vm.back() }) {
        NumberHistory(vm, t("Body fat", "دهون الجسم"), d.bodyFat.map { WeighIn(it.epochDay, it.percent) }, "%", false, 3.0..65.0, extra = {
            Card {
                Text(t("From a tape measure", "من شريط القياس"), style = Type.head)
                if (guess != null) {
                    BigNumber(guess.short(), "%")
                    Soft(t("Worked out from your neck${if (d.profile?.sex == Sex.FEMALE) ", waist and hips" else " and waist"}. It is usually within 3 to 4 points.", "محسوبة من قياسات ${if (d.profile?.sex == Sex.FEMALE) "الرقبة والخصر والورك" else "الرقبة والخصر"}، وتكون عادة ضمن 3 إلى 4 نقاط."))
                    if (d.bodyFat.lastOrNull()?.let { it.epochDay == vm.today && it.percent == guess } != true) MainButton(t("Save $guess% for today", "حفظ $guess% لليوم"), quiet = true) { vm.update { it.withBodyFat(BodyFat(vm.today, guess)) } }
                } else {
                    Soft(if (d.profile?.sex == Sex.FEMALE) t("Measure neck, waist and hips, and the app estimates your body fat.", "قِس الرقبة والخصر والورك ليقدّر التطبيق دهون جسمك.") else t("Measure neck and waist, and the app estimates your body fat.", "قِس الرقبة والخصر ليقدّر التطبيق دهون جسمك."))
                    CardLink(t("Go to measurements", "إلى القياسات")) { vm.open(Screen.Body) }
                }
            }
        }, onRemove = { day -> vm.update { x -> x.copy(bodyFat = x.bodyFat.filter { it.epochDay != day }) } }) { day, v -> vm.update { it.withBodyFat(BodyFat(day, v)) } }
    }
}

@Composable
fun SizeScreen(vm: FitViewModel, part: BodyPart) = Page(part.label, { vm.back() }) {
    NumberHistory(vm, part.label, vm.data.sizes.filter { it.part == part }.map { WeighIn(it.epochDay, it.cm) }, cm, false, 8.0..250.0, extra = { Soft(how(part), Modifier.padding(horizontal = 8.dp), Type.note) },
        onRemove = { day -> vm.update { x -> x.copy(sizes = x.sizes.filter { it.epochDay != day || it.part != part }) } }) { day, v -> vm.update { it.withSize(BodySize(day, part, v)) } }
}
private fun how(p: BodyPart) = when (p) {
    BodyPart.NECK -> t("Just below the voice box, tape straight.", "أسفل الحنجرة مباشرة مع إبقاء الشريط مستقيمًا.")
    BodyPart.WAIST -> t("At the height of the navel, after breathing out, without pulling the belly in.", "عند مستوى السرة بعد الزفير ودون شد البطن.")
    BodyPart.HIPS -> t("At the widest point.", "عند أعرض نقطة.")
    else -> t("Always at the same place and at the same time of day, with the tape snug but not tight.", "دائمًا في المكان نفسه والوقت نفسه من اليوم، والشريط ملامس دون شد.")
}

// All body numbers

@Composable
fun BodyScreen(vm: FitViewModel) {
    val d = vm.data
    Page(t("Body", "الجسم"), { vm.back() }) {
        Section(t("Weight and body fat", "الوزن ودهون الجسم"))
        BodyPair(vm)
        Section(t("Overview", "نظرة عامة"))
        Halves {
            HalfCard(t("Progress photos", "صور التقدم"), vm.photos.days.firstOrNull()?.let { longDate(it) }, "${vm.photos.days.size}", t("days", "أيام"), { vm.open(Screen.Photos) }) {
                val day = vm.photos.days.firstOrNull()
                if (day == null) Icon(Icons.Rounded.PhotoLibrary, null, Modifier.size(38.dp), tint = pal.soft) else Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { Side.entries.forEach { Photo(vm, day, it, Modifier.weight(1f).height(62.dp)) } }
            }
            val n = d.sizes.map { it.part }.distinct().size + (if (d.weighIns.isNotEmpty()) 1 else 0) + if (d.bodyFat.isNotEmpty()) 1 else 0
            HalfCard(t("Full body", "الجسم كاملًا"), t("All numbers together", "كل الأرقام معًا"), "$n", t("of ${BodyPart.entries.size + 2}", "من ${BodyPart.entries.size + 2}"), { vm.open(Screen.BodyOverview) }) { Icon(Icons.Rounded.Accessibility, null, Modifier.size(44.dp), tint = pal.accent) }
        }
        listOf(t("Upper body", "الجزء العلوي") to BodyPart.entries.subList(0, 5), t("Arms", "الذراعان") to BodyPart.entries.subList(5, 9), t("Legs", "الساقان") to BodyPart.entries.subList(9, 13)).forEach { (title, parts) ->
            Section(title)
            parts.chunked(2).forEach { two -> Halves {
                two.forEach { p ->
                    val list = d.sizes.filter { it.part == p }.takeLast(7).map { WeighIn(it.epochDay, it.cm) }
                    HalfCard(p.label, t("Last 7 entries", "آخر 7 قياسات"), list.lastOrNull()?.kg?.short() ?: "–", cm, { vm.open(Screen.SizePage(p)) }) { if (list.isNotEmpty()) Spark(list) }
                }
                if (two.size == 1) Spacer(Modifier.weight(1f))
            } }
        }
    }
}

@Composable
fun BodyPair(vm: FitViewModel) = Halves { WeightCard(vm); FatCard(vm) }

@Composable
fun RowScope.WeightCard(vm: FitViewModel) { val w = vm.data.weighIns.takeLast(7); HalfCard(t("Weight", "الوزن"), t("Last 7 entries", "آخر 7 قياسات"), (vm.data.currentProfile?.weightKg ?: 0.0).short(), kg, { vm.open(Screen.Weight) }) { if (w.isNotEmpty()) Spark(w) } }

@Composable
fun RowScope.FatCard(vm: FitViewModel) { val f = vm.data.bodyFat.takeLast(7).map { WeighIn(it.epochDay, it.percent) }; HalfCard(t("Body fat", "دهون الجسم"), t("Last 7 entries", "آخر 7 قياسات"), f.lastOrNull()?.kg?.short() ?: "–", "%", { vm.open(Screen.BodyFatPage) }) { if (f.isNotEmpty()) Spark(f) } }

@Composable
fun BodyOverviewScreen(vm: FitViewModel) {
    val d = vm.data
    data class Line(val name: String, val unit: String, val list: List<WeighIn>, val open: Screen)
    val all = listOf(Line(t("Weight", "الوزن"), kg, d.weighIns, Screen.Weight), Line(t("Body fat", "دهون الجسم"), "%", d.bodyFat.map { WeighIn(it.epochDay, it.percent) }, Screen.BodyFatPage)) +
        BodyPart.entries.map { p -> Line(p.label, cm, d.sizes.filter { it.part == p }.map { WeighIn(it.epochDay, it.cm) }, Screen.SizePage(p)) }
    Page(t("Full body", "الجسم كاملًا"), { vm.back() }) {
        val (known, open) = all.partition { it.list.isNotEmpty() }
        if (known.isNotEmpty()) Group(note = t("Under each name: the change since the first entry.", "تحت كل اسم: التغير منذ أول قياس.")) { known.forEachIndexed { i, x ->
            if (i > 0) Divider()
            RowItem(x.name, sub = if (x.list.size > 1) t("${signed(x.list.last().kg - x.list.first().kg)} ${x.unit} since ${longDate(x.list.first().epochDay)}", "${signed(x.list.last().kg - x.list.first().kg)} ${x.unit} منذ ${longDate(x.list.first().epochDay)}") else longDate(x.list.last().epochDay), value = "${x.list.last().kg.short()} ${x.unit}", chevron = true) { vm.open(x.open) }
        } }
        if (open.isNotEmpty()) Group(t("Not measured yet", "لم تُقس بعد")) { open.forEachIndexed { i, x -> if (i > 0) Divider(); RowItem(x.name, trail = { Icon(Icons.Rounded.Add, null, tint = pal.accent) }) { vm.open(x.open) } } }
    }
}

// Calendars for habits

@Composable
fun WeighDaysScreen(vm: FitViewModel) {
    val d = vm.data
    var edit by remember { mutableStateOf<Long?>(null) }
    Page(t("Weigh-in habit", "عادة قياس الوزن"), { vm.back() }, actions = { PlainButton(Icons.Rounded.ShowChart, t("Weight", "الوزن")) { vm.open(Screen.Weight) } }) {
        val today = d.weighIns.firstOrNull { it.epochDay == vm.today }
        HabitPage(vm, d.weighIns.map { it.epochDay }.toSet(), if (today != null) "${today.kg.short()} $kg" else "–", t("Today's weight", "وزن اليوم"), t("Tap a day to add or change its weight.", "اضغط على يوم لإضافة وزنه أو تعديله.")) { edit = it }
        MainButton(if (today == null) t("Weigh in", "سجّل الوزن") else t("Change today's weight", "تعديل وزن اليوم"), quiet = today != null) { edit = vm.today }
    }
    edit?.let { day -> WeightSheet(vm, day) { edit = null } }
}
@Composable
fun WeightSheet(vm: FitViewModel, day: Long, close: () -> Unit) = NumberSheet(vm, t("Weight", "الوزن"), kg, day, { x -> vm.data.weighIns.firstOrNull { it.epochDay == x }?.kg }, 30.0..300.0, close, { x -> removeWeight(vm, x) }) { x, v -> vm.update { it.withWeighIn(WeighIn(x, v)) } }
fun removeWeight(vm: FitViewModel, day: Long) = vm.update { x -> x.copy(weighIns = x.weighIns.filter { it.epochDay != day }) }

@Composable
fun FoodDaysScreen(vm: FitViewModel) = Page(t("Food log habit", "عادة تسجيل الطعام"), { vm.back() }) {
    val days = vm.data.entries.map { it.epochDay }.toSet()
    HabitPage(vm, days, vm.data.totals(vm.today).kcal.roundToInt().grouped(), t("kcal today", "سعرة اليوم"), t("Tap a day to open its food log.", "اضغط على يوم لفتح سجل طعامه.")) { vm.day = it; vm.open(Screen.Diary) }
}

@Composable
private fun HabitPage(vm: FitViewModel, days: Set<Long>, value: String, label: String, hint: String, onDay: (Long) -> Unit) {
    var year by rememberSaveable { mutableStateOf(false) }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        listOf(value to label, "${Habits.streak(days, vm.today)}" to t("days in a row", "أيام متتالية"), "${days.count { it in monday(vm.today)..vm.today }}/7" to t("this week", "هذا الأسبوع")).forEach { (v, l) ->
            Column(Modifier.weight(1f).clip(CardShape).background(pal.card).padding(vertical = 14.dp, horizontal = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) { Text(v, style = Type.title, color = pal.accent, maxLines = 1); Soft(l, style = Type.note, align = TextAlign.Center) }
        }
    }
    Segments(listOf(false, true), year, { if (it) t("Year", "السنة") else t("Month", "الشهر") }) { year = it }
    if (year) YearDots(vm, days) else Card { MonthDays(vm.today, vm.today, days, onDay) }
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(18.dp, Alignment.CenterHorizontally)) { Key(t("Logged", "مسجل"), pal.energy); Key(t("Missing", "ناقص"), pal.line) }
    if (!year) Soft(hint, Modifier.fillMaxWidth(), Type.note, TextAlign.Center)
}

/** One month as a grid that starts on Monday, with arrows to the months before. */
@Composable
fun MonthDays(start: Long, today: Long, marked: Set<Long>, onDay: (Long) -> Unit) {
    var month by remember { mutableStateOf(YearMonth.from(LocalDate.ofEpochDay(start))) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        PlainButton(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, t("Month before", "الشهر السابق")) { month = month.minusMonths(1) }
        Text("${monthName(month.monthValue)} ${month.year}", Modifier.weight(1f), style = Type.head, textAlign = TextAlign.Center)
        val last = month >= YearMonth.from(LocalDate.ofEpochDay(today))
        PlainButton(Icons.AutoMirrored.Rounded.KeyboardArrowRight, t("Month after", "الشهر التالي"), tint = if (last) pal.line else pal.text) { if (!last) month = month.plusMonths(1) }
    }
    Row { (1..7).forEach { Soft(letter(it), Modifier.weight(1f), Type.note, TextAlign.Center) } }
    val first = month.atDay(1).toEpochDay()
    val from = monday(first)
    (0 until (((first - from) + month.lengthOfMonth() + 6) / 7).toInt()).forEach { w -> Row {
        (0..6).forEach { i ->
            val day = from + w * 7 + i; val inside = YearMonth.from(LocalDate.ofEpochDay(day)) == month; val on = day in marked
            Box(Modifier.weight(1f).height(46.dp).then(if (inside && day <= today) Modifier.press { onDay(day) }.semantics { contentDescription = shortDate(day) + if (on) t(", logged", "، مسجل") else "" } else Modifier), Alignment.Center) {
                if (inside) Box(Modifier.size(36.dp).clip(CircleShape).background(if (on) pal.energy else Color.Transparent).then(if (day == today) Modifier.border(2.dp, pal.accent, CircleShape) else if (!on && day < today) Modifier.border(1.dp, pal.line, CircleShape) else Modifier), Alignment.Center) {
                    Text("${LocalDate.ofEpochDay(day).dayOfMonth}", style = Type.sub, color = if (on) (if (pal.dark) Color(0xFF202125) else Color.White) else if (day > today) pal.line else pal.text)
                }
            }
        }
    } }
}

@Composable
private fun YearDots(vm: FitViewModel, days: Set<Long>) {
    var year by rememberSaveable { mutableIntStateOf(vm.year) }
    val p = pal
    Card {
        Row(verticalAlignment = Alignment.CenterVertically) {
            PlainButton(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, t("Year before", "السنة السابقة")) { year-- }
            Text("$year", Modifier.weight(1f), style = Type.head, textAlign = TextAlign.Center)
            PlainButton(Icons.AutoMirrored.Rounded.KeyboardArrowRight, t("Year after", "السنة التالية"), tint = if (year >= vm.year) pal.line else pal.text) { if (year < vm.year) year++ }
        }
        (1..12).chunked(3).forEach { row -> Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) { row.forEach { m ->
            val month = YearMonth.of(year, m); val first = month.atDay(1).toEpochDay(); val lead = (first - monday(first)).toInt()
            val n = (0 until month.lengthOfMonth()).count { first + it in days }
            Column(Modifier.weight(1f).semantics(true) { contentDescription = t("${monthName(m)}: $n days", "${monthName(m)}: $n أيام") }, Arrangement.spacedBy(5.dp)) {
                Soft(monthName(m), Modifier.clearAndSetSemantics { }, Type.note, maxLines = 1)
                val rtl = Lang.arabic
                androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().aspectRatio(7f / 6f)) {
                    val s = size.width / 7
                    repeat(month.lengthOfMonth()) { i ->
                        val at = lead + i; val col = at % 7; val day = first + i
                        drawCircle(if (day in days) p.energy else if (day <= vm.today) p.line else p.fill, s * 0.36f, androidx.compose.ui.geometry.Offset(((if (rtl) 6 - col else col) + 0.5f) * s, (at / 7 + 0.5f) * s))
                    }
                }
            }
        } } }
        val all = days.count { LocalDate.ofEpochDay(it).year == year }
        Soft(t("$all days logged in $year", "$all يومًا مسجلًا في $year"), Modifier.fillMaxWidth(), Type.note, TextAlign.Center)
    }
}

// Progress photos

@Composable
fun Photo(vm: FitViewModel, day: Long, side: Side, modifier: Modifier, onTap: (() -> Unit)? = null) {
    val file = vm.photos.file(day, side)
    val change = vm.photos.changes
    val time = remember(file.path, change) { file.lastModified() }
    val picture by produceState<ImageBitmap?>(null, file.path, time, change) { value = if (time == 0L) null else withContext(Dispatchers.IO) { runCatching { BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = 2 })?.asImageBitmap() }.getOrNull() } }
    Box(modifier.then(if (onTap != null) Modifier.press(onClick = onTap) else Modifier).clip(RoundedCornerShape(8.dp)).background(pal.fill).semantics(true) { contentDescription = side.label + sep + longDate(day) }, Alignment.Center) {
        val p = picture
        if (p != null) Image(p, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) else Icon(if (onTap != null) Icons.Rounded.AddAPhoto else Icons.Rounded.Person, null, Modifier.size(26.dp), tint = pal.soft)
    }
}

@Composable
fun PhotosScreen(vm: FitViewModel) {
    val days = vm.photos.days
    var edit by rememberSaveable { mutableStateOf<Long?>(null) }
    var side by rememberSaveable { mutableStateOf(Side.FRONT) }
    Page(t("Progress photos", "صور التقدم"), { vm.back() }, actions = { PlainButton(Icons.Rounded.AddAPhoto, t("Add photos", "إضافة صور")) { edit = vm.today } }) {
        if (days.isEmpty()) {
            Empty(Icons.Rounded.PhotoCamera, t("No photos yet", "لا توجد صور بعد"), t("Take one from the front, the side and the back about once a month, in the same light.", "التقط صورة من الأمام والجانب والخلف مرة في الشهر تقريبًا وفي الإضاءة نفسها."))
            MainButton(t("Add photos", "إضافة صور"), icon = Icons.Rounded.AddAPhoto) { edit = vm.today }
        } else {
            val with = days.filter { vm.photos.file(it, side).exists() }
            if (days.size > 1) {
                Segments(Side.entries, side, { it.label }) { side = it }
                FitCard(t("Compare", "قارن"), if (with.size > 1) t("First and latest", "الأولى والأحدث") else null, onOpen = if (with.size > 1) ({ vm.open(Screen.Compare) }) else null) {
                    if (with.size > 1) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { listOf(with.last(), with.first()).forEach { day -> Column(Modifier.weight(1f), Arrangement.spacedBy(6.dp)) {
                        Photo(vm, day, side, Modifier.fillMaxWidth().aspectRatio(0.72f)); Text(longDate(day), style = Type.sub)
                        weightNear(vm.data, day)?.let { Soft("${it.short()} $kg", style = Type.note) }
                    } }; }.also { CardLink(t("Choose the dates", "اختر التواريخ")) { vm.open(Screen.Compare) } } else Soft(t("Two photos of this side are needed.", "يلزم صورتان من هذه الجهة."))
                }
            }
            days.forEach { day -> FitCard(dayName(day, vm.today), longDate(day), onOpen = { edit = day }) { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Side.entries.forEach { Photo(vm, day, it, Modifier.weight(1f).aspectRatio(0.75f)) } } } }
        }
        Soft(t("Photos stay inside this app on this phone. They do not appear in the gallery. Backups contain them, so switch on daily backups in your profile.", "تبقى الصور داخل هذا التطبيق على هذا الهاتف، ولا تظهر في المعرض. النسخ الاحتياطية تشملها، ففعّل النسخ اليومي من ملفك الشخصي."), Modifier.padding(horizontal = 8.dp), Type.note)
    }
    edit?.let { PhotoSheet(vm, it) { edit = null } }
}

@Composable
private fun PhotoSheet(vm: FitViewModel, start: Long, close: () -> Unit) = Sheet(close) {
    val context = LocalContext.current; val scope = rememberCoroutineScope()
    var day by rememberSaveable { mutableLongStateOf(start) }
    var side by rememberSaveable { mutableStateOf<Side?>(null) }
    val shot = remember { File(context.cacheDir, "shots").apply { mkdirs() }.resolve("shot.jpg") }
    fun keep(uri: Uri, at: Side) = scope.launch {
        runCatching { withContext(Dispatchers.IO) { loadPhoto(context, uri, 1600) }.let { b -> withContext(Dispatchers.IO) { vm.photos.save(day, at, b) } } }.onFailure { vm.message = t("This photo could not be read", "تعذرت قراءة هذه الصورة") }
        shot.delete()
    }
    val address = remember { FileProvider.getUriForFile(context, context.packageName + ".files", shot) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> val s = side; if (ok && s != null) keep(address, s) }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> val s = side; if (uri != null && s != null) keep(uri, s) }
    fun shoot() { runCatching { camera.launch(address) }.onFailure { vm.message = t("No camera app found", "لم يُعثر على تطبيق كاميرا") } }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) shoot() else vm.message = t("Allow the camera in the phone settings", "اسمح بالكاميرا في إعدادات الهاتف") }
    vm.photos.changes // Redraws when a photo was added
    Text(t("Progress photos", "صور التقدم"), style = Type.title)
    Group { RowItem(t("Day", "اليوم"), value = if (day == vm.today) t("Today", "اليوم") else longDate(day), chevron = true) { pickDay(context, day, vm.today) { day = it; side = null } } }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Side.entries.forEach { s -> Column(Modifier.weight(1f), Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) {
        Photo(vm, day, s, Modifier.fillMaxWidth().aspectRatio(0.7f).then(if (side == s) Modifier.border(2.dp, pal.accent, RoundedCornerShape(8.dp)) else Modifier)) { side = s }
        Text(s.label, style = Type.sub.copy(fontWeight = if (side == s) FontWeight.SemiBold else FontWeight.Medium), color = if (side == s) pal.accent else pal.text)
    } } }
    val s = side
    if (s == null) Soft(t("Tap a side first.", "اضغط على جهة أولًا."), Modifier.fillMaxWidth(), align = TextAlign.Center)
    else {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MainButton(t("Camera", "الكاميرا"), Modifier.weight(1f), icon = Icons.Rounded.PhotoCamera) { if (context.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) shoot() else ask.launch(Manifest.permission.CAMERA) }
            MainButton(t("Gallery", "المعرض"), Modifier.weight(1f), icon = Icons.Rounded.PhotoLibrary, quiet = true) { gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
        }
        if (vm.photos.file(day, s).exists()) LinkButton(t("Remove this photo", "إزالة هذه الصورة"), Modifier.fillMaxWidth(), color = pal.red) { vm.photos.delete(day, s) }
    }
    MainButton(t("Done", "تم"), quiet = true, onClick = close)
}
