package app.offlinefit

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.offlinefit.core.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

private val arabicMonths = listOf("يناير", "فبراير", "مارس", "أبريل", "مايو", "يونيو", "يوليو", "أغسطس", "سبتمبر", "أكتوبر", "نوفمبر", "ديسمبر")
fun shortDate(day: Long): String = LocalDate.ofEpochDay(day).let { if (Lang.arabic) "${it.dayOfMonth} ${arabicMonths[it.monthValue - 1]}" else it.format(DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)) }
fun longDate(day: Long): String = shortDate(day) + LocalDate.ofEpochDay(day).year.let { if (it == LocalDate.now().year) "" else " $it" }
fun monthName(m: Int): String = if (Lang.arabic) arabicMonths[m - 1] else java.time.Month.of(m).getDisplayName(java.time.format.TextStyle.FULL, Locale.ENGLISH)
fun dayName(day: Long, today: Long): String = when (day) {
    today -> t("Today", "اليوم"); today - 1 -> t("Yesterday", "أمس"); today + 1 -> t("Tomorrow", "غدًا")
    else -> LocalDate.ofEpochDay(day).dayOfWeek.value.let { d -> t(listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")[d - 1], listOf("الاثنين", "الثلاثاء", "الأربعاء", "الخميس", "الجمعة", "السبت", "الأحد")[d - 1]) }
}

fun mealColor(m: Meal, p: Palette) = when (m) { Meal.BREAKFAST -> p.fat; Meal.LUNCH -> p.energy; Meal.DINNER -> p.carbs; Meal.SNACK -> p.protein }
fun mealIcon(m: Meal) = when (m) { Meal.BREAKFAST -> Icons.Rounded.WbSunny; Meal.LUNCH -> Icons.Rounded.LunchDining; Meal.DINNER -> Icons.Rounded.NightsStay; Meal.SNACK -> Icons.Rounded.Cookie }

/** The user's own photo of a food, or its first letter. */
@Composable
fun FoodPicture(vm: FitViewModel, foodId: String?, name: String, size: Dp = 44.dp) {
    val picture by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, foodId, vm.data.history.size) {
        value = foodId?.let { id -> withContext(Dispatchers.IO) { vm.picture(id).takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path)?.asImageBitmap() } } }
    }
    val shape = CircleShape
    val p = picture
    if (p != null) Image(p, null, Modifier.size(size).clip(shape), contentScale = ContentScale.Crop)
    else {
        val c = listOf(pal.energy, pal.protein, pal.carbs, pal.fat)[(name.hashCode() and 0xfff) % 4]
        Box(Modifier.size(size).clip(shape).background(c.copy(alpha = 0.18f)), Alignment.Center) { Text(name.trim().take(1).uppercase(), style = Type.head.copy(fontSize = (size.value * 0.42f).sp)) }
    }
}

/** The food log of one day, along the hours or by meals. */
@Composable
fun DiaryScreen(vm: FitViewModel) {
    val day = vm.day
    val plan = vm.planOn(day) ?: return
    val entries = vm.data.on(day)
    val sum = entries.map { it.nutrients }.total()
    val suggestions = remember(day, vm.data, vm.shuffles.toMap(), Lang.arabic) { if (day >= vm.today) vm.suggestions(day) else emptyList() }
    var idea by remember { mutableStateOf<MealSuggestion?>(null) }
    var entry by remember { mutableStateOf<FoodEntry?>(null) }
    var calendar by remember { mutableStateOf(false) }
    // An hour that was tapped but not used must not stick to the next food.
    LaunchedEffect(day) { vm.at = null }
    fun add(meal: Meal, minute: Int?) { vm.at = minute; vm.open(Screen.AddFood(meal, day)) }

    Page(dayName(day, vm.today), { vm.back() }, above = longDate(day), actions = {
        PlainButton(Icons.Rounded.CalendarMonth, t("Choose a day", "اختر يومًا")) { calendar = true }
        PlainButton(Icons.Rounded.History, t("Food history", "سجل الأطعمة")) { vm.open(Screen.History) }
    }, bottom = {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).press { add(vm.mealNow(), null) }.clip(CircleShape).background(pal.fill).height(48.dp).padding(horizontal = 16.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { Icon(Icons.Rounded.Search, null, Modifier.size(20.dp), tint = pal.soft); Soft(t("Search food", "ابحث عن طعام"), style = Type.body, maxLines = 1) }
            RoundButton(Icons.Rounded.QrCodeScanner, t("Barcode or label", "باركود أو ملصق"), size = 44.dp) { vm.open(Screen.Scan(ScanMode.PACK, vm.mealNow(), day)) }
            RoundButton(Icons.Rounded.CameraAlt, t("Photo of food", "صورة طعام"), size = 44.dp) { vm.open(Screen.Scan(ScanMode.FOOD, vm.mealNow(), day)) }
        }
    }) {
        WeekStrip(vm, day)
        Card {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                listOf(Nutrient.KCAL, Nutrient.PROTEIN, Nutrient.FAT, Nutrient.CARBS).forEach { n ->
                    val now = n.of(sum) ?: 0.0; val goal = n.target(plan) ?: 1.0
                    Column(Modifier.weight(1f), Arrangement.spacedBy(5.dp)) {
                        Soft(when (n) { Nutrient.KCAL -> kcalUnit; Nutrient.CARBS -> t("Carbs", "كارب"); else -> n.label }, style = Type.note, maxLines = 1)
                        Text(now.roundToInt().grouped(), style = Type.head, maxLines = 1)
                        Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(n.color.copy(alpha = 0.18f))) { if (now > 0) Box(Modifier.fillMaxWidth((now / goal).toFloat().coerceIn(0f, 1f)).fillMaxHeight().clip(CircleShape).background(n.color)) }
                        Soft("/ ${goal.roundToInt().grouped()}", style = Type.tiny, maxLines = 1)
                    }
                }
            }
            val left = plan.targetKcal - sum.kcal.roundToInt()
            Soft((if (left >= 0) t("${left.grouped()} kcal left", "بقي ${left.grouped()} سعرة") else t("${(-left).grouped()} kcal over", "زيادة ${(-left).grouped()} سعرة")) + if (vm.data.followActivity) t(", ${vm.burned(day)} burned by moving", "، وأحرقت ${vm.burned(day)} بالحركة") else "", style = Type.note)
        }
        Segments(listOf(true, false), vm.data.foodByHour, { if (it) t("Hours", "الساعات") else t("Meals", "الوجبات") }) { h -> vm.update { it.copy(foodByHour = h) } }
        if (vm.data.foodByHour) {
            HourLog(vm, day, entries, { add(vm.mealAt(it, day), it) }) { entry = it }
            suggestions.firstOrNull { it.meal == vm.mealNow() || day != vm.today }?.let { s -> Group { SuggestionRows(vm, s, day) { idea = s } } }
        } else {
            for (meal in vm.mealsOn(day)) {
                val name = vm.data.mealName(meal, day)
                val list = entries.filter { it.meal == meal }
                Group {
                    RowItem(
                        name, lead = { Badge(mealIcon(meal), mealColor(meal, pal), 40.dp) },
                        sub = if (list.isEmpty()) null else "${list.sumOf { it.nutrients.kcal }.roundToInt().grouped()} $kcalUnit",
                        trail = { RoundButton(Icons.Rounded.Add, t("Add to $name", "أضف إلى $name")) { add(meal, null) } },
                    )
                    list.forEach { e ->
                        Divider()
                        RowItem(e.label, sub = entryAmount(e), value = e.nutrients.kcal.roundToInt().grouped(), lead = { FoodPicture(vm, e.foodId, e.label, 38.dp) }) { entry = e }
                    }
                    val foods = list.mapNotNull { e -> e.grams?.let { g -> (vm.data.history.firstOrNull { it.food.id == e.foodId }?.food ?: e.foodId?.let { vm.foods[it] })?.let { MealItem(it, g) } } }
                    if (foods.size > 1) { Divider(); RowItem(t("Save as a meal", "حفظ كوجبة"), color = pal.accent) { vm.open(newMeal(foods)) } }
                    suggestions.firstOrNull { it.meal == meal }?.let { s -> Divider(); SuggestionRows(vm, s, day) { idea = s } }
                }
            }
            if (day >= vm.today) Soft(t("Suggestions fit what is left of your plan today and prefer foods you already eat.", "الاقتراحات تناسب ما تبقى من خطتك اليوم وتفضّل الأطعمة التي تأكلها."), Modifier.padding(horizontal = 16.dp), Type.note, TextAlign.Center)
        }
    }
    idea?.let { s -> IdeaSheet(vm, s, day) { idea = null } }
    entry?.let { e -> EntrySheet(vm, e) { entry = null } }
    if (calendar) Sheet({ calendar = false }) {
        Card { MonthDays(day, vm.today, vm.data.entries.map { it.epochDay }.toSet()) { vm.day = it; calendar = false } }
        MainButton(t("Today", "اليوم"), quiet = true) { vm.day = vm.today; calendar = false }
    }
}

@Composable
private fun SuggestionRows(vm: FitViewModel, s: MealSuggestion, day: Long, open: () -> Unit) {
    val n = s.idea.nutrients
    Column(Modifier.fillMaxWidth().press(shrink = false, onClick = open).padding(start = 16.dp, end = 16.dp, top = 12.dp)) {
        Text(if (s.planned) t("From your week of meals", "من وجبات أسبوعك") else if (s.fromHistory) t("Suggestion from your foods", "اقتراح من أطعمتك") else t("Suggestion", "اقتراح"), style = Type.note.copy(fontWeight = FontWeight.SemiBold), color = pal.accent)
        Text(s.idea.name, style = Type.head)
        Soft(t("${n.kcal.roundToInt()} kcal, ${n.protein.roundToInt()} g protein", "${n.kcal.roundToInt()} سعرة، ${n.protein.roundToInt()} غ بروتين"))
    }
    Row(Modifier.padding(horizontal = 16.dp).padding(bottom = 6.dp), Arrangement.spacedBy(8.dp)) {
        Pill(t("Add", "أضف"), icon = Icons.Rounded.Add) { vm.logIdea(s.meal, day, s.idea) }
        Pill(t("Another", "غيره"), icon = Icons.Rounded.Refresh) { vm.shuffles[day to s.meal] = (vm.shuffles[day to s.meal] ?: 0) + 1 }
    }
}

/** The week of the open day. Each ring shows how much of its calories were eaten. */
@Composable
private fun WeekStrip(vm: FitViewModel, day: Long) = Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    val first = monday(day)
    PlainButton(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, t("Week before", "الأسبوع السابق"), Modifier.width(30.dp)) { vm.day = day - 7 }
    (first..first + 6).forEach { x ->
        val on = x == day; val target = vm.planOn(x)?.targetKcal ?: 2000
        Column(Modifier.weight(1f).press { vm.day = x }.semantics(true) { selected = on; contentDescription = "${dayName(x, vm.today)}$sep${shortDate(x)}" }.clip(RoundedCornerShape(12.dp)).background(if (on) pal.fill else androidx.compose.ui.graphics.Color.Transparent).padding(vertical = 8.dp), Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) {
            Text(letter((x - first).toInt() + 1), style = Type.note.copy(fontWeight = FontWeight.Bold), color = if (x == vm.today) pal.accent else pal.soft)
            Ring((vm.data.totals(x).kcal / target).toFloat(), pal.energy, Modifier.size(34.dp), 3.dp, pal.energyTrack) { Text("${LocalDate.ofEpochDay(x).dayOfMonth}", style = Type.note, color = pal.text) }
        }
    }
    PlainButton(Icons.AutoMirrored.Rounded.KeyboardArrowRight, t("Week after", "الأسبوع التالي"), Modifier.width(30.dp)) { vm.day = day + 7 }
}

fun clockText(minute: Int) = "%02d:%02d".format(Locale.US, minute / 60, minute % 60)

@Composable
private fun HourLog(vm: FitViewModel, day: Long, entries: List<FoodEntry>, onAdd: (Int) -> Unit, onOpen: (FoodEntry) -> Unit) {
    val timed = entries.map { it to it.time() }.sortedBy { it.second }
    val now = if (day == vm.today) java.time.LocalTime.now().hour else -1
    val hours = (minOf(if (vm.data.fasting?.covers(day) == true) 4 else 7, timed.firstOrNull()?.let { it.second / 60 } ?: 7, if (now >= 0) now else 7)..maxOf(21, timed.lastOrNull()?.let { it.second / 60 } ?: 21, now)).toList()
    Column(Modifier.fillMaxWidth().clip(CardShape).background(pal.card).padding(vertical = 6.dp)) {
        hours.forEach { h ->
            val here = timed.filter { it.second / 60 == h }
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 14.dp, end = 6.dp)) {
                Text(clockText(h * 60), Modifier.width(48.dp).padding(top = 14.dp), style = Type.note, color = if (h == now) pal.accent else pal.soft)
                Column(Modifier.weight(1f)) {
                    if (h == now || h != hours.first()) Box(Modifier.fillMaxWidth().padding(end = 8.dp).height(if (h == now) 2.dp else 0.7.dp).background(if (h == now) pal.accent else pal.line))
                    here.forEach { (e, m) ->
                        Row(Modifier.fillMaxWidth().press(shrink = false) { onOpen(e) }.padding(vertical = 8.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                            FoodPicture(vm, e.foodId, e.label, 34.dp)
                            Column(Modifier.weight(1f)) { Text(e.label, style = Type.body, maxLines = 2, overflow = TextOverflow.Ellipsis); Soft(listOf(clockText(m), entryAmount(e)).filter { it.isNotBlank() }.joinToString(sep), style = Type.note, maxLines = 1) }
                            Soft(e.nutrients.kcal.roundToInt().grouped(), style = Type.body)
                        }
                    }
                }
                PlainButton(Icons.Rounded.Add, t("Add at ${clockText(h * 60)}", "أضف في ${clockText(h * 60)}"), tint = if (h == now) pal.accent else pal.soft, size = 20.dp) { onAdd(if (h == now) java.time.LocalTime.now().let { it.hour * 60 + it.minute } else h * 60) }
            }
        }
    }
}

@Composable
private fun IdeaSheet(vm: FitViewModel, s: MealSuggestion, day: Long, close: () -> Unit) = Sheet(close) {
    val name = vm.data.mealName(s.meal, day)
    Column { Soft(name, style = Type.note.copy(fontWeight = FontWeight.SemiBold)); Text(s.idea.name, style = Type.title) }
    NutrientTiles(s.idea.nutrients)
    Group(t("What goes in", "المكونات")) {
        s.idea.items.forEachIndexed { i, x -> if (i > 0) Divider(); RowItem(x.food.label, value = "${x.grams.short()} $gram", lead = { FoodPicture(vm, x.food.id, x.food.label, 34.dp) }) }
    }
    MainButton(t("Add to $name", "أضف إلى $name")) { vm.logIdea(s.meal, day, s.idea); close() }
    Soft(t("Weights are for the food as eaten, cooked where it says so.", "الأوزان للطعام كما يؤكل، أي بعد الطبخ."), Modifier.fillMaxWidth(), Type.note, TextAlign.Center)
}

@Composable
private fun EntrySheet(vm: FitViewModel, e: FoodEntry, close: () -> Unit) {
    val food = vm.data.history.firstOrNull { it.food.id == e.foodId }?.food ?: e.foodId?.let { vm.foods[it] }
    val grams = e.grams
    val context = androidx.compose.ui.platform.LocalContext.current
    var minute by rememberSaveable { mutableIntStateOf(e.time()) }
    val time = @Composable { Group { RowItem(t("Time", "الوقت"), value = clockText(minute), chevron = true) { android.app.TimePickerDialog(context, android.R.style.Theme_DeviceDefault_Dialog_Alert, { _, h, m -> minute = h * 60 + m; if (grams == null || food == null) vm.update { d -> d.copy(entries = d.entries.map { if (it.id == e.id) it.copy(minute = minute) else it }) } }, minute / 60, minute % 60, true).show() } } }
    if (food != null && grams != null) FoodSheet(
        vm, food, grams, e.meal, t("Save", "حفظ"), close,
        time = time, extra = { LinkButton(t("Remove", "إزالة"), Modifier.fillMaxWidth(), color = pal.red) { vm.update { d -> d.copy(entries = d.entries.filter { it.id != e.id }) }; close() } },
    ) { g, m -> vm.update { d -> d.copy(entries = d.entries.map { if (it.id == e.id) it.copy(meal = m, minute = minute, grams = g, amount = "${g.short()} g", nutrients = food.forGrams(g)) else it }) } }
    else Sheet(close) {
        Text(e.label, style = Type.title); Soft(entryAmount(e)); NutrientTiles(e.nutrients); time()
        MainButton(t("Remove", "إزالة"), quiet = true, color = pal.red) { vm.update { d -> d.copy(entries = d.entries.filter { it.id != e.id }) }; close() }
    }
}

@Composable
fun NutrientTiles(n: Nutrients) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(Triple(t("Calories", "سعرات"), n.kcal.roundToInt().grouped(), pal.energy), Triple(t("Protein", "بروتين"), "${n.protein.short()} $gram", pal.protein),
            Triple(t("Carbs", "كارب"), "${n.carbs.short()} $gram", pal.carbs), Triple(t("Fat", "دهون"), "${n.fat.short()} $gram", pal.fat)).forEach { (label, value, c) ->
            Column(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(12.dp)).background(pal.card).padding(horizontal = 6.dp, vertical = 12.dp), Arrangement.spacedBy(3.dp), Alignment.CenterHorizontally) {
                Box(Modifier.size(22.dp, 4.dp).clip(RoundedCornerShape(2.dp)).background(c)); Text(value, style = Type.head, maxLines = 1); Soft(label, style = Type.note, maxLines = 1)
            }
        }
    }
    val more = listOfNotNull(n.sugar?.let { t("Sugar", "سكر") to "${it.short()} $gram" }, n.satFat?.let { t("Saturated fat", "دهون مشبعة") to "${it.short()} $gram" }, n.fiber?.let { t("Fibre", "ألياف") to "${it.short()} $gram" },
        n.sodiumMg?.let { t("Salt", "ملح") to "${(it / 400).let { s -> "%.2f".format(Locale.US, s) }} $gram" })
    if (more.isNotEmpty()) Soft(more.joinToString(if (Lang.arabic) "، " else ", ") { "${it.first} ${it.second}" }, Modifier.fillMaxWidth(), Type.note, TextAlign.Center)
}

private fun portionName(p: Portion) = if (p.label == FoodDatabase.MEDIUM) t("Medium", "متوسطة") else if (p.label == SERVING) t("Serving", "حصة") else if (p.label == ProductList.PACKAGE) t("Whole package", "العبوة كاملة") else p.label
const val SERVING = "1 serving"

/** Labels without any weight are kept per serving: the food's 100 g stand for one serving. */
private const val BY_SERVING = "us-"
private fun byServing(id: String?) = id?.startsWith(BY_SERVING) == true
private fun entryAmount(e: FoodEntry) = e.grams?.let { amountText(e.foodId, it) } ?: if (e.source == Source.MEAL) servingsText(e.amount.toDoubleOrNull() ?: 1.0) else e.amount
fun amountText(foodId: String?, grams: Double) = if (byServing(foodId)) t("${(grams / 100).short()} servings", "${(grams / 100).short()} حصة") else "${grams.short()} $gram"
fun densityText(f: Food) = f.per100.kcal.roundToInt().let { if (byServing(f.id)) t("$it kcal in one serving", "$it سعرة في الحصة") else t("$it kcal in 100 g", "$it سعرة في 100 غ") }

/** Amount, meal and nutrition of one food, then add it. */
@Composable
fun FoodSheet(
    vm: FitViewModel, food: Food, start: Double, meal: Meal, button: String, close: () -> Unit, top: (@Composable () -> Unit)? = null, extra: (@Composable () -> Unit)? = null, time: (@Composable () -> Unit)? = null, onDone: (Double, Meal) -> Unit,
) = Amounts(vm, food, start, meal, button, close, top, extra, time, onDone)

/** The same for a part of a meal, which has no time of day of its own. */
@Composable
fun AmountSheet(vm: FitViewModel, food: Food, start: Double, button: String, close: () -> Unit, onDone: (Double) -> Unit) = Amounts(vm, food, start, null, button, close, null, null, null) { g, _ -> onDone(g) }

@Composable
private fun Amounts(
    vm: FitViewModel, food: Food, start: Double, meal: Meal?, button: String, close: () -> Unit, top: (@Composable () -> Unit)?, extra: (@Composable () -> Unit)?, time: (@Composable () -> Unit)?, onDone: (Double, Meal) -> Unit,
) = Sheet(close) {
    val unit = if (byServing(food.id)) 100.0 else 1.0
    var grams by rememberSaveable(food.id) { mutableStateOf((start / unit).short()) }
    var at by rememberSaveable { mutableStateOf(meal ?: Meal.SNACK) }
    val g = (grams.num() ?: 0.0) * unit
    top?.invoke()
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        FoodPicture(vm, food.id, food.label, 60.dp)
        Column(Modifier.weight(1f)) { Text(food.label, style = Type.title, maxLines = 3, overflow = TextOverflow.Ellipsis); Soft(densityText(food)) }
    }
    if (food.doubtful) Card { Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Icon(Icons.Rounded.Warning, null, Modifier.size(22.dp), tint = pal.orange); Text(t("These values do not add up. Compare them with the package.", "هذه القيم غير متناسقة. قارنها مع العبوة."), Modifier.weight(1f), style = Type.sub) } }
    NutrientTiles(food.forGrams(g))
    Group {
        if (unit > 1) NumberRow(t("Servings", "الحصص"), grams) { grams = it } else NumberRow(t("Amount", "الكمية"), grams, gram) { grams = it }
        val medium = food.portions.firstOrNull { it.label == FoodDatabase.MEDIUM }?.grams
        val portions = if (medium != null) listOf(t("Small", "صغيرة") to medium * 0.65, t("Medium", "متوسطة") to medium, t("Large", "كبيرة") to medium * 1.45) else food.portions.map { portionName(it) to it.grams }
        val own = Portions.usual(vm.data, food.id, meal); val ownName = t("Your usual", "المعتاد")
        val all = (listOfNotNull(own?.let { ownName to it }) + portions.take(4) + (t("100 g", "100 غ") to 100.0)).distinctBy { it.second }
        if (unit == 1.0) Chips(all.map { it.first }, all.filter { kotlin.math.abs(it.second - g) < 0.6 }.map { it.first }.toSet(), Modifier.padding(horizontal = 16.dp).padding(bottom = 10.dp)) { name -> grams = all.first { it.first == name }.second.let { if (it > 20 && name != ownName) (it / 5).roundToInt() * 5.0 else it }.short() }
    }
    if (meal != null) Segments(vm.mealsOn(vm.day), at, { vm.data.mealName(it, vm.day) }) { at = it }
    time?.invoke()
    MainButton(button, enabled = g > 0) { onDone(g, at); close() }
    extra?.invoke()
}

@Composable
fun AddFoodScreen(vm: FitViewModel, meal: Meal, day: Long) {
    var query by rememberSaveable { mutableStateOf("") }
    var picked by remember { mutableStateOf<Pair<Food, Double>?>(null) }
    var own by remember { mutableStateOf(false) }
    val results = foundFoods(vm, query); val packed = foundProducts(vm, query)
    val mine = vm.data.history.filter { matches(it.food, query) }
    Page(vm.data.mealName(meal, day), { vm.back() }, above = t("Add food", "إضافة طعام")) {
        TextRow(t("Search food", "ابحث عن طعام"), query, search = true) { query = it }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            BigAction(Icons.Rounded.CameraAlt, t("Photo of food", "صورة طعام"), pal.protein, Modifier.weight(1f)) { vm.open(Screen.Scan(ScanMode.FOOD, meal, day)) }
            BigAction(Icons.Rounded.QrCodeScanner, t("Barcode or label", "باركود أو ملصق"), pal.carbs, Modifier.weight(1f)) { vm.open(Screen.Scan(ScanMode.PACK, meal, day)) }
            BigAction(Icons.Rounded.Edit, t("Type it in", "إدخال يدوي"), pal.fat, Modifier.weight(1f)) { own = true }
        }
        val meals = vm.data.savedMeals.filter { query.isBlank() || plainArabic(it.name.lowercase()).contains(plainArabic(query.trim().lowercase())) }
        if (meals.isNotEmpty()) Group(t("My meals", "وجباتي"), trailing = { LinkButton(t("All", "الكل")) { vm.open(Screen.Meals) } }) { meals.take(4).forEachIndexed { i, m -> if (i > 0) Divider(72.dp); MealRow(vm, m, meal, day) { vm.diary(day) } } }
        else if (query.isBlank()) Group { RowItem(t("Make a meal or recipe", "أنشئ وجبة أو وصفة"), sub = t("Put foods together once, add them with one tap", "اجمع الأطعمة مرة واحدة وأضفها بلمسة"), lead = { Badge(Icons.Rounded.RamenDining, pal.energy, 40.dp) }, chevron = true) { vm.day = day; vm.open(newMeal()) } }
        if (mine.isNotEmpty()) Group(if (query.isBlank()) t("Your foods", "أطعمتك") else t("From your foods", "من أطعمتك"), trailing = { if (query.isBlank() && mine.size > 8) LinkButton(t("All", "الكل")) { vm.open(Screen.History) } }) {
            mine.take(if (query.isBlank()) 8 else 4).forEachIndexed { i, h -> if (i > 0) Divider(72.dp); HistoryRow(vm, h, { vm.log(meal, day, h.food, h.grams, h.source) }) { picked = h.food to vm.usual(h.food, meal) } }
        }
        if (query.isBlank()) {
            Group { RowItem(t("Week of meals", "وجبات الأسبوع"), sub = t("Planned for you, with a shopping list", "مخططة لك مع قائمة تسوق"), lead = { Badge(Icons.Rounded.CalendarMonth, pal.steps, 40.dp) }, chevron = true) { vm.open(Screen.WeekMeals) } }
            if (mine.isEmpty()) Empty(Icons.Rounded.History, t("Your foods will show here", "ستظهر أطعمتك هنا"), t("Everything you scan, photograph or add can be added again with one tap.", "كل ما تمسحه أو تصوره أو تضيفه يمكنك إضافته مجددًا بلمسة واحدة."))
        } else {
            if (results.isNotEmpty()) Group(t("Food list", "قائمة الأطعمة")) {
                results.take(if (packed.isEmpty()) 50 else 12).forEachIndexed { i, f -> if (i > 0) Divider(); RowItem(f.label, sub = densityText(f), chevron = true) { picked = f to vm.usual(f, meal) } }
            }
            if (packed.isNotEmpty()) Group(t("Products", "منتجات"), t("Product data: Open Food Facts", "بيانات المنتجات: Open Food Facts")) {
                packed.forEachIndexed { i, f -> if (i > 0) Divider(); RowItem(f.label, sub = densityText(f), chevron = true) { picked = f to vm.usual(f, meal) } }
            }
            if (mine.isEmpty() && results.isEmpty() && packed.isEmpty()) Empty(Icons.Rounded.SearchOff, t("Nothing found", "لا نتائج"), t("Try a shorter word, or type the values in.", "جرّب كلمة أقصر أو أدخل القيم يدويًا."))
        }
    }
    picked?.let { (f, g) -> FoodSheet(vm, f, g, meal, t("Add", "أضف"), { picked = null }) { grams, m -> vm.log(m, day, f, grams, Source.SEARCH); vm.diary(day) } }
    if (own) ValuesSheet(vm, null, "", close = { own = false }) { food, g, src -> own = false; vm.log(meal, day, food, g, src); vm.diary(day) }
}

fun matches(f: Food, q: String) = q.isBlank() || plainArabic("${f.name} ${f.nameAr.orEmpty()}".lowercase()).contains(plainArabic(q.trim().lowercase()))

@Composable
private fun BigAction(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String, color: androidx.compose.ui.graphics.Color, modifier: Modifier, onClick: () -> Unit) =
    Column(modifier.press(onClick = onClick).clip(RoundedCornerShape(12.dp)).background(pal.card).heightIn(min = 104.dp).padding(horizontal = 8.dp, vertical = 14.dp), Arrangement.spacedBy(9.dp), Alignment.CenterHorizontally) {
        Badge(icon, color, 40.dp); Text(text, style = Type.note.copy(fontWeight = FontWeight.SemiBold), textAlign = TextAlign.Center, maxLines = 2)
    }

@Composable
private fun HistoryRow(vm: FitViewModel, h: HistoryItem, onAdd: () -> Unit, onOpen: () -> Unit) = RowItem(
    h.food.label, sub = "${amountText(h.food.id, h.grams)}${if (Lang.arabic) "،" else ","} ${h.food.forGrams(h.grams).kcal.roundToInt()} $kcalUnit", lead = { FoodPicture(vm, h.food.id, h.food.label) },
    trail = { RoundButton(Icons.Rounded.Add, t("Add ${h.food.label}", "أضف ${h.food.label}"), onClick = onAdd) }, onClick = onOpen,
)

private enum class Shown { ALL, LABELS, PHOTOS }

@Composable
fun HistoryScreen(vm: FitViewModel) {
    var shown by rememberSaveable { mutableStateOf(Shown.ALL) }
    var query by rememberSaveable { mutableStateOf("") }
    var open by remember { mutableStateOf<HistoryItem?>(null) }
    val list = vm.data.history.filter { matches(it.food, query) && when (shown) { Shown.ALL -> true; Shown.LABELS -> it.source == Source.LABEL || it.source == Source.BARCODE; Shown.PHOTOS -> it.source == Source.PHOTO } }
    Page(t("Food history", "سجل الأطعمة"), { vm.back() }) {
        TextRow(t("Search your foods", "ابحث في أطعمتك"), query, search = true) { query = it }
        Segments(Shown.entries, shown, { when (it) { Shown.ALL -> t("All", "الكل"); Shown.LABELS -> t("Packages", "عبوات"); Shown.PHOTOS -> t("Photos", "صور") } }) { shown = it }
        if (list.isEmpty()) Empty(Icons.Rounded.History, t("Nothing here yet", "لا شيء هنا بعد"), t("Foods you scan, photograph or add are kept here.", "الأطعمة التي تمسحها أو تصورها أو تضيفها تُحفظ هنا."))
        list.take(200).groupBy { h -> if (h.lastUsed == 0L) t("Earlier", "سابقًا") else java.time.Instant.ofEpochMilli(h.lastUsed).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toEpochDay().let { d -> if (d >= vm.today - 1) dayName(d, vm.today) else shortDate(d) } }
            .forEach { (day, items) -> Group(day) { items.forEachIndexed { i, h -> if (i > 0) Divider(72.dp); HistoryRow(vm, h, { vm.log(vm.mealNow(), vm.today, h.food, h.grams, h.source) }) { open = h } } } }
    }
    open?.let { h ->
        FoodSheet(vm, h.food, h.grams, vm.mealNow(), t("Add to today", "أضف إلى اليوم"), { open = null }, extra = {
            LinkButton(t("Delete from history", "حذف من السجل"), Modifier.fillMaxWidth(), color = pal.red) { vm.picture(h.food.id).delete(); vm.update { d -> d.copy(history = d.history.filter { it.food.id != h.food.id }) }; open = null }
        }) { g, m -> vm.log(m, vm.today, h.food, g, h.source) }
    }
}

/** Values of a scanned label, to check, name and save. Also used for typing a food in by hand, with [read] null. */
@Composable
fun ValuesSheet(vm: FitViewModel, read: LabelResult?, name0: String, barcode: String? = null, close: () -> Unit, onAdd: (Food, Double, Source) -> Unit) {
    // A label that was read stays in the history even when it is not eaten now.
    var unsaved by remember { mutableStateOf<Pair<Food, Double>?>(null) }
    Sheet({ unsaved?.let { (f, g) -> vm.remember(f, Source.LABEL, g) }; close() }) { Values(vm, read, name0, barcode, { unsaved = it }, onAdd) }
}

@Composable
private fun ColumnScope.Values(vm: FitViewModel, read: LabelResult?, name0: String, barcode: String?, onChange: (Pair<Food, Double>?) -> Unit, onAdd: (Food, Double, Source) -> Unit) {
    val per100 = read?.normalisedPer100()
    val shown = per100 ?: read?.perServing
    val serving = read?.servingGrams
    fun s(x: Double?) = x?.short().orEmpty()
    var name by rememberSaveable { mutableStateOf(name0) }
    var kcal by rememberSaveable { mutableStateOf(s(shown?.kcal?.takeIf { it > 0 })) }
    fun ok(vararg word: String) = read == null || read.missing.none { it in word }
    var protein by rememberSaveable { mutableStateOf(if (ok("protein", "البروتين")) s(shown?.protein) else "") }
    var carbs by rememberSaveable { mutableStateOf(if (ok("carbs", "الكربوهيدرات")) s(shown?.carbs) else "") }
    var fat by rememberSaveable { mutableStateOf(if (ok("fat", "الدهون")) s(shown?.fat) else "") }
    var amount by rememberSaveable { mutableStateOf(s(serving ?: 100.0)) }
    // A label with values per serving but no serving weight: the amount is counted in servings.
    val perServingOnly = read != null && per100 == null
    val title = if (read == null) t("Your own food", "طعامك الخاص") else t("Check the label", "تحقق من الملصق")
    Column { Text(title, style = Type.title); if (read != null) Soft(t("Compare the numbers with the package before you save.", "قارن الأرقام مع العبوة قبل الحفظ.")) }
    if (read != null && (read.missing.isNotEmpty() || read.warnings.isNotEmpty())) Card {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(Icons.Rounded.Warning, null, Modifier.size(22.dp), tint = pal.orange)
            Text((listOfNotNull(read.missing.takeIf { it.isNotEmpty() }?.let { t("Not found: ${it.joinToString(", ")}. Please type it in.", "لم يُعثر على: ${it.joinToString("، ")}. يرجى إدخالها.") }) + read.warnings).joinToString(" "), style = Type.sub)
        }
    }
    Group { TextRow(t("Name, such as Skyr", "الاسم، مثل زبادي"), name) { name = it } }
    Group(if (perServingOnly) t("In one serving", "في الحصة الواحدة") else t("In 100 g", "في 100 غ")) {
        NumberRow(t("Calories", "السعرات"), kcal, kcalUnit) { kcal = it }; Divider()
        NumberRow(t("Protein", "البروتين"), protein, gram) { protein = it }; Divider()
        NumberRow(t("Carbs", "الكربوهيدرات"), carbs, gram) { carbs = it }; Divider()
        NumberRow(t("Fat", "الدهون"), fat, gram) { fat = it }
    }
    var servings by rememberSaveable { mutableStateOf("1") }
    Group(t("How much did you eat?", "كم أكلت؟")) { if (perServingOnly) NumberRow(t("Servings", "الحصص"), servings) { servings = it } else NumberRow(t("Amount", "الكمية"), amount, gram) { amount = it } }
    val k = kcal.num()
    val g = if (perServingOnly) (servings.num() ?: 0.0) * 100 else amount.num() ?: 0.0
    // With its barcode, the food is found again the next time the package is scanned.
    val id = rememberSaveable { barcode?.takeIf { !perServingOnly }?.let { ProductList.idOf(it) } ?: ((if (perServingOnly) BY_SERVING else "u-") + System.currentTimeMillis()) }
    val food = if (k == null || g <= 0) null else Food(
        id, name.trim().ifEmpty { (if (read == null) t("Own food", "طعام خاص") else t("Scanned food", "طعام ممسوح")) + " " + shortDate(vm.today) },
        (shown ?: Nutrients()).copy(kcal = k, protein = protein.num() ?: 0.0, carbs = carbs.num() ?: 0.0, fat = fat.num() ?: 0.0),
        listOfNotNull(serving?.takeIf { !perServingOnly }?.let { Portion(SERVING, it) }),
    )
    LaunchedEffect(food, g) { onChange(if (read != null && food != null) food to g else null) }
    MainButton(t("Save and add", "حفظ وإضافة"), enabled = food != null) { onAdd(food!!, g, if (read == null) Source.MANUAL else Source.LABEL) }
}
