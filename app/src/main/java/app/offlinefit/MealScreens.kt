package app.offlinefit

import android.Manifest
import android.app.TimePickerDialog
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.offlinefit.core.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

fun kcalText(n: Nutrients) = t("${n.kcal.roundToInt()} kcal, ${n.protein.roundToInt()} g protein", "${n.kcal.roundToInt()} سعرة، ${n.protein.roundToInt()} غ بروتين")
fun servingsText(n: Double) = if (n == 1.0) t("1 serving", "حصة واحدة") else t("${n.short()} servings", "${n.short()} حصص")
fun newMeal(items: List<MealItem> = emptyList()) = Screen.EditMeal(SavedMeal(System.currentTimeMillis(), "", items))

/** One saved meal in a list: the plus logs it, a tap on the row opens it. */
@Composable
fun MealRow(vm: FitViewModel, m: SavedMeal, meal: Meal, day: Long, onLogged: () -> Unit = {}) = RowItem(
    m.name, sub = kcalText(m.perServing), lead = { Badge(Icons.Rounded.RamenDining, pal.energy, 44.dp) },
    trail = { RoundButton(Icons.Rounded.Add, t("Add ${m.name}", "أضف ${m.name}")) { vm.logMeal(meal, day, m); onLogged() } },
) { vm.open(Screen.EditMeal(m)) }

@Composable
fun MealsScreen(vm: FitViewModel) = Page(t("My meals", "وجباتي"), { vm.back() }, actions = { PlainButton(Icons.Rounded.Add, t("New meal", "وجبة جديدة")) { vm.open(newMeal()) } }) {
    if (vm.data.savedMeals.isEmpty()) {
        Empty(Icons.Rounded.RamenDining, t("No saved meals yet", "لا توجد وجبات محفوظة بعد"), t("Put together what you eat often, or a recipe for several servings.", "كوّن ما تأكله كثيرًا أو وصفة لعدة حصص."))
        MainButton(t("Make a meal", "أنشئ وجبة"), icon = Icons.Rounded.Add) { vm.open(newMeal()) }
    } else Group(note = t("The plus adds one serving to today.", "زر الإضافة يضيف حصة واحدة إلى اليوم.")) { vm.data.savedMeals.forEachIndexed { i, m -> if (i > 0) Divider(72.dp); MealRow(vm, m, vm.mealNow(), vm.today) } }
}

/** A usual meal or a recipe. Works on a copy until saved. */
@Composable
fun EditMealScreen(vm: FitViewModel, first: SavedMeal) {
    var m by remember { mutableStateOf(first) }
    fun set(x: SavedMeal) { m = x; vm.replace(Screen.EditMeal(x)) }
    val isNew = vm.data.savedMeals.none { it.id == first.id }
    var adding by remember { mutableStateOf(false) }
    var changing by remember { mutableStateOf<Int?>(null) }
    val named = m.copy(name = m.name.trim().ifEmpty { m.items.take(2).joinToString(sep) { it.food.label } })
    fun save() = vm.update { d -> d.copy(savedMeals = listOf(named) + d.savedMeals.filter { it.id != m.id }) }
    Page(if (isNew) t("New meal", "وجبة جديدة") else t("Change meal", "تعديل الوجبة"), { vm.back() }, bottom = {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MainButton(t("Save", "حفظ"), Modifier.weight(1f), m.items.isNotEmpty(), quiet = true) { save(); vm.back(); vm.message = t("Meal saved", "تم حفظ الوجبة") }
            MainButton(t("Save and eat", "حفظ وتسجيل"), Modifier.weight(1.4f), m.items.isNotEmpty()) { save(); vm.logMeal(vm.mealNow(), vm.day, named); vm.diary(vm.day) }
        }
    }) {
        Group { TextRow(t("Name, such as Oats with berries", "الاسم، مثل شوفان بالتوت"), m.name) { set(m.copy(name = it)) } }
        if (m.items.isNotEmpty()) Column { NutrientTiles(m.perServing); Soft(if (m.servings == 1.0) t("The whole meal", "الوجبة كاملة") else t("One of ${m.servings.short()} servings", "حصة من ${m.servings.short()} حصص"), Modifier.padding(horizontal = 16.dp, vertical = 8.dp), Type.note) }
        Group(t("What goes in", "المكونات")) {
            m.items.forEachIndexed { i, x ->
                RowItem(x.food.label, sub = "${amountText(x.food.id, x.grams)}$sep${x.food.forGrams(x.grams).kcal.roundToInt()} $kcalUnit", lead = { FoodPicture(vm, x.food.id, x.food.label, 38.dp) },
                    trail = { RoundButton(Icons.Rounded.Close, t("Remove ${x.food.label}", "إزالة ${x.food.label}"), tint = pal.soft, size = 28.dp) { set(m.copy(items = m.items.filterIndexed { k, _ -> k != i })) } }) { changing = i }
                Divider()
            }
            RowItem(t("Add a food", "إضافة طعام"), color = pal.accent, lead = { Icon(Icons.Rounded.AddCircle, null, tint = pal.accent) }) { adding = true }
        }
        Group(note = t("For a recipe, set how many servings it makes. The app then logs one of them.", "للوصفات حدد عدد الحصص، وسيسجل التطبيق حصة واحدة.")) {
            RowItem(t("Makes servings", "عدد الحصص"), trail = { Stepper(m.servings.short(), t("Fewer servings", "حصص أقل"), t("More servings", "حصص أكثر"), { set(m.copy(servings = (m.servings - 1).coerceAtLeast(1.0))) }, { set(m.copy(servings = (m.servings + 1).coerceAtMost(50.0))) }) })
        }
        if (!isNew) LinkButton(t("Delete this meal", "حذف هذه الوجبة"), Modifier.fillMaxWidth(), color = pal.red) { vm.back(); vm.update { d -> d.copy(savedMeals = d.savedMeals.filter { it.id != m.id }) } }
    }
    changing?.let { i -> m.items.getOrNull(i)?.let { x ->
        AmountSheet(vm, x.food, x.grams, t("Done", "تم"), { changing = null }) { g -> set(m.copy(items = m.items.mapIndexed { k, o -> if (k == i) x.copy(grams = g) else o })) }
    } }
    if (adding) FoodPicker(vm, { adding = false }) { f, g -> set(m.copy(items = m.items + MealItem(f, g))) }
}

/** Search in everything the app knows, then choose the amount. */
@Composable
private fun FoodPicker(vm: FitViewModel, close: () -> Unit, onPick: (Food, Double) -> Unit) {
    var picked by remember { mutableStateOf<Pair<Food, Double>?>(null) }
    val p = picked
    if (p != null) AmountSheet(vm, p.first, p.second, t("Add to the meal", "أضف إلى الوجبة"), { picked = null }) { onPick(p.first, it); close() }
    else Sheet(close) {
        var query by rememberSaveable { mutableStateOf("") }
        val found = foundFoods(vm, query); val packed = foundProducts(vm, query)
        Text(t("Add a food", "إضافة طعام"), style = Type.title)
        TextRow(t("Search food", "ابحث عن طعام"), query, search = true) { query = it }
        @Composable fun rows(list: List<Pair<Food, Double>>) = list.forEachIndexed { i, (f, g) -> if (i > 0) Divider(66.dp); RowItem(f.label, sub = densityText(f), lead = { FoodPicture(vm, f.id, f.label, 38.dp) }) { picked = f to g } }
        val mine = vm.data.history.filter { matches(it.food, query) }.take(if (query.isBlank()) 15 else 5)
        if (mine.isNotEmpty()) Group(t("Your foods", "أطعمتك")) { rows(mine.map { it.food to vm.usual(it.food) }) }
        if (found.isNotEmpty()) Group(t("Food list", "قائمة الأطعمة")) { rows(found.take(25).map { it to vm.usual(it) }) }
        if (packed.isNotEmpty()) Group(t("Products", "منتجات")) { rows(packed.map { it to vm.usual(it) }) }
        if (mine.isEmpty() && found.isEmpty() && packed.isEmpty()) Empty(Icons.Rounded.Search, t("Search by name", "ابحث بالاسم"), t("Foods and packaged products are both found here.", "تجد هنا الأطعمة والمنتجات المعبأة."))
        Spacer(Modifier.height(300.dp))
    }
}

@Composable
fun foundFoods(vm: FitViewModel, query: String): List<Food> = produceState(emptyList<Food>(), query, Lang.arabic) { value = if (query.isBlank()) emptyList() else withContext(Dispatchers.Default) { vm.foods.search(query, 50) } }.value

/** Packaged products come a moment later: there are hundreds of thousands to look through. */
@Composable
fun foundProducts(vm: FitViewModel, query: String): List<Food> = produceState(emptyList<Food>(), query) {
    if (query.trim().length < 3) { value = emptyList(); return@produceState }
    delay(350)
    value = withContext(Dispatchers.Default) { vm.products.search(query, 30) { !isActive } }
}.value

private fun clock(minute: Int) = "%02d:%02d".format(java.util.Locale.US, minute / 60, minute % 60)
private fun icon(k: ReminderKind) = when (k) { ReminderKind.BREAKFAST -> mealIcon(Meal.BREAKFAST); ReminderKind.LUNCH -> mealIcon(Meal.LUNCH); ReminderKind.DINNER -> mealIcon(Meal.DINNER); ReminderKind.WATER -> Icons.Rounded.WaterDrop; ReminderKind.TRAINING -> Icons.Rounded.FitnessCenter; ReminderKind.WEIGH_IN -> Icons.Rounded.MonitorWeight; ReminderKind.CHECK_IN -> Icons.Rounded.EventRepeat }

@Composable
fun RemindersScreen(vm: FitViewModel) {
    val context = LocalContext.current
    var allowed by remember { mutableStateOf(Notices.allowed(context)) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed = it }
    fun change(r: Reminder) {
        vm.update { d -> d.copy(reminders = d.reminders.map { if (it.kind == r.kind) r else it }) }
        if (r.on && !allowed && Build.VERSION.SDK_INT >= 33) ask.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
    fun time(now: Int, onPick: (Int) -> Unit) = TimePickerDialog(context, android.R.style.Theme_DeviceDefault_Dialog_Alert, { _, h, m -> onPick(h * 60 + m) }, now / 60, now % 60, true).show()
    Page(t("Reminders", "التذكيرات"), { vm.back() }) {
        val any = vm.data.reminders.any { it.on }
        if (any && !allowed) Card {
            Text(t("Notifications are off for this app", "الإشعارات متوقفة لهذا التطبيق"), style = Type.head)
            CardLink(t("Open phone settings", "فتح إعدادات الهاتف")) { context.startActivity(android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName)) }
        }
        if (vm.data.fasting?.covers(vm.today) == true) Group { RowItem(t("Ramadan times are used", "تُستخدم أوقات رمضان"), sub = t("Meals, water and training follow dawn and sunset", "تتبع الوجبات والماء والتدريب الفجر والمغرب"), lead = { Badge(Icons.Rounded.DarkMode, pal.energy, 40.dp) }, chevron = true) { vm.open(Screen.FastingPage) } }
        vm.data.reminders.forEach { r ->
            Group {
                SwitchRow(r.kind.label, when {
                    r.every > 0 -> t("Every ${r.every / 60} hours, ${clock(r.minute)} to ${clock(r.until)}", "كل ${r.every / 60} ساعات، من ${clock(r.minute)} إلى ${clock(r.until)}")
                    r.days.size == 7 -> t("Every day at ${clock(r.minute)}", "كل يوم الساعة ${clock(r.minute)}")
                    else -> r.days.sorted().joinToString(sep) { dayShort(it) } + " " + clock(r.minute)
                }, r.on, { Badge(icon(r.kind), if (r.on) pal.accent else pal.soft, 40.dp) }) { change(r.copy(on = it)) }
                if (r.on) {
                    Divider()
                    if (r.every > 0) {
                        RowItem(t("From", "من"), value = clock(r.minute), chevron = true) { time(r.minute) { change(r.copy(minute = it, until = maxOf(it, r.until))) } }; Divider()
                        RowItem(t("Until", "إلى"), value = clock(r.until), chevron = true) { time(r.until) { change(r.copy(until = it, minute = minOf(it, r.minute))) } }; Divider()
                        RowItem(t("Hours between", "الساعات بينها"), trail = { Stepper("${r.every / 60}", t("More often", "أكثر تكرارًا"), t("Less often", "أقل تكرارًا"), { change(r.copy(every = (r.every - 60).coerceAtLeast(60))) }, { change(r.copy(every = (r.every + 60).coerceAtMost(360))) }) })
                    } else {
                        RowItem(t("Time", "الوقت"), value = clock(r.minute), chevron = true) { time(r.minute) { change(r.copy(minute = it)) } }
                        val names = (1..7).map(::dayShort)
                        Chips(names, r.days.map { names[it - 1] }.toSet(), Modifier.padding(horizontal = 16.dp).padding(bottom = 12.dp)) { n -> val x = names.indexOf(n) + 1; (if (x in r.days) r.days - x else r.days + x).let { if (it.isNotEmpty()) change(r.copy(days = it)) } }
                    }
                }
            }
        }
        Soft(t("A meal you have already logged does not remind you.", "الوجبة التي سجلتها لا تذكّرك."), Modifier.padding(horizontal = 16.dp), Type.note)
        if (Build.MANUFACTURER.equals("xiaomi", true) || Build.MANUFACTURER.equals("redmi", true)) Card {
            Text(t("On Xiaomi phones", "على هواتف شاومي"), style = Type.head)
            Soft(t("If reminders come late or not at all: open the app info, switch on Autostart, and set Battery saver to No restrictions.", "إذا تأخرت التذكيرات أو لم تصل: افتح معلومات التطبيق وفعّل التشغيل التلقائي واجعل توفير البطارية بلا قيود."))
            CardLink(t("Open app info", "فتح معلومات التطبيق")) { context.startActivity(android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.fromParts("package", context.packageName, null))) }
        }
    }
}

fun dayShort(d: Int) = t(listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")[d - 1], listOf("الاثنين", "الثلاثاء", "الأربعاء", "الخميس", "الجمعة", "السبت", "الأحد")[d - 1])
