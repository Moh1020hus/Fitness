package app.offlinefit

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import app.offlinefit.core.*
import java.time.LocalDate
import kotlin.math.roundToInt

/** Seven days of meals that fit the plan. */
@Composable
fun WeekMealsScreen(vm: FitViewModel) {
    val week = vm.data.mealWeek?.takeIf { it.end >= vm.today }
    var twice by rememberSaveable { mutableStateOf(vm.data.mealWeek?.cookTwice ?: true) }
    var from by rememberSaveable { mutableLongStateOf(vm.today) }
    var renew by remember { mutableStateOf(false) }
    var open by remember { mutableStateOf<Meal?>(null) }
    var day by rememberSaveable { mutableLongStateOf(maxOf(vm.today, week?.start ?: vm.today)) }
    val setup = @Composable {
        Group { Column(Modifier.padding(12.dp)) { Segments(listOf(vm.today, vm.today + 1), from.coerceIn(vm.today, vm.today + 1), { if (it == vm.today) t("From today", "من اليوم") else t("From tomorrow", "من الغد") }) { from = it } }; Divider()
            SwitchRow(t("Cook lunch for two days", "طبخ الغداء ليومين"), t("Every second lunch is the one from the day before", "كل ثاني غداء هو غداء اليوم السابق"), twice) { twice = it } }
        MainButton(t("Plan my week", "خطط أسبوعي"), icon = Icons.Rounded.AutoAwesome, enabled = !vm.planning) { vm.planWeek(from.coerceIn(vm.today, vm.today + 1), twice); day = from; renew = false }
    }
    Page(t("Week of meals", "وجبات الأسبوع"), { vm.back() }, actions = { if (week != null) PlainButton(Icons.Rounded.ShoppingCart, t("Shopping list", "قائمة التسوق")) { vm.open(Screen.ShoppingPage) } }) {
        if (week == null) {
            Empty(Icons.Rounded.CalendarMonth, t("Plan seven days at once", "خطط لسبعة أيام دفعة واحدة"), t("Every day fits your calories and protein and uses foods you already eat where it can. The shopping list comes with it.", "كل يوم يناسب سعراتك وبروتينك ويستخدم أطعمة تأكلها قدر الإمكان، ومعه قائمة التسوق."))
            setup()
        } else {
            val shown = day.coerceIn(week.start, week.end); val plan = vm.planOn(shown); val meals = week.on(shown)
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(4.dp)) { (week.start..week.end).forEach { x ->
                val on = x == shown
                Column(Modifier.weight(1f).press { day = x }.semantics(true) { selected = on; contentDescription = longDate(x) }.clip(RoundedCornerShape(12.dp)).background(if (on) pal.fill else Color.Transparent).padding(vertical = 10.dp), Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally) {
                    val date = LocalDate.ofEpochDay(x)
                    Text(letter(date.dayOfWeek.value), style = Type.note.copy(fontWeight = FontWeight.Bold), color = if (x == vm.today) pal.accent else pal.soft)
                    Text("${date.dayOfMonth}", style = Type.head, color = if (x < vm.today) pal.soft else pal.text)
                }
            } }
            val n = meals.values.map { it.nutrients }.total()
            Card {
                Row(verticalAlignment = Alignment.CenterVertically) { Text(dayName(shown, vm.today), Modifier.weight(1f), style = Type.title); BigNumber(n.kcal.roundToInt().grouped(), kcalUnit) }
                plan?.let { p -> Soft(t("Target ${p.targetKcal.grouped()} kcal and ${p.proteinG} g protein. These meals have ${n.protein.roundToInt()} g.", "الهدف ${p.targetKcal.grouped()} سعرة و${p.proteinG} غ بروتين. في هذه الوجبات ${n.protein.roundToInt()} غ."), style = Type.note) }
            }
            Group { vm.mealsOn(shown).forEachIndexed { i, m ->
                if (i > 0) Divider(72.dp)
                val x = meals[m]; val eaten = vm.data.on(shown).any { it.meal == m }
                RowItem(x?.label ?: t("Nothing planned", "لا شيء مخطط"), sub = vm.data.mealName(m, shown) + (x?.let { sep + "${it.nutrients.kcal.roundToInt()} $kcalUnit" } ?: ""), lead = { Badge(mealIcon(m), mealColor(m, pal), 44.dp) },
                    trail = { if (eaten) Icon(Icons.Rounded.CheckCircle, t("Logged", "مسجل"), tint = pal.energy) }, chevron = x != null) { if (x != null) open = m else vm.swapPlanned(shown, m) }
            } }
            val left = vm.toBuy().count { it.name !in week.bought }
            Group { RowItem(t("Shopping list", "قائمة التسوق"), sub = if (left == 0) t("You have everything", "لديك كل شيء") else t("$left things to buy", "$left أصناف للشراء"), lead = { Badge(Icons.Rounded.ShoppingCart, pal.steps, 44.dp) }, chevron = true) { vm.open(Screen.ShoppingPage) } }
            LinkButton(t("Plan a new week", "تخطيط أسبوع جديد"), Modifier.fillMaxWidth()) { renew = true }
            open?.let { m -> meals[m]?.let { x -> PlannedSheet(vm, shown, m, x) { open = null } } }
        }
        Soft(t("The plan also shows as the suggestion for each meal in your food log. Weights are for the food as eaten.", "تظهر الخطة أيضًا كاقتراح لكل وجبة في سجل الطعام. الأوزان للطعام كما يؤكل."), Modifier.padding(horizontal = 12.dp), Type.note, TextAlign.Center)
    }
    if (renew) Sheet({ renew = false }) { Text(t("Plan a new week", "تخطيط أسبوع جديد"), style = Type.title); Soft(t("This replaces the meals and the shopping list you have now.", "يستبدل هذا الوجبات وقائمة التسوق الحالية.")); setup() }
}

@Composable
private fun PlannedSheet(vm: FitViewModel, day: Long, meal: Meal, x: PlannedMeal, close: () -> Unit) = Sheet(close) {
    Column { Soft(vm.data.mealName(meal, day) + sep + dayName(day, vm.today), style = Type.note.copy(fontWeight = FontWeight.SemiBold)); Text(x.label, style = Type.title) }
    NutrientTiles(x.nutrients)
    Group(t("What goes in", "المكونات")) { x.items.forEachIndexed { i, o -> if (i > 0) Divider(); RowItem(o.food.label, value = "${o.grams.short()} $gram", lead = { FoodPicture(vm, o.food.id, o.food.label, 34.dp) }) } }
    if (day <= vm.today) MainButton(t("I ate this", "أكلت هذا"), icon = Icons.Rounded.Check) { vm.logIdea(meal, day, x.idea(meal)); close() }
    MainButton(t("Something else", "شيء آخر"), quiet = true, icon = Icons.Rounded.Refresh) { vm.swapPlanned(day, meal) }
    LinkButton(t("Leave this meal out", "بدون هذه الوجبة"), Modifier.fillMaxWidth(), color = pal.red) { vm.update { d -> d.copy(mealWeek = d.mealWeek?.with(day, meal, null)) }; close() }
}

@Composable
fun ShoppingScreen(vm: FitViewModel) {
    val week = vm.data.mealWeek
    val context = LocalContext.current
    var own by rememberSaveable { mutableStateOf("") }
    fun change(f: (MealWeek) -> MealWeek) = vm.update { d -> d.copy(mealWeek = d.mealWeek?.let(f)) }
    fun tick(n: String) = change { it.copy(bought = if (n in it.bought) it.bought - n else it.bought + n) }
    val list = vm.toBuy()
    val send = {
        val lines = Aisle.entries.flatMap { a -> list.filter { it.aisle == a && it.name !in week?.bought.orEmpty() }.let { l -> if (l.isEmpty()) emptyList() else listOf("", a.label) + l.map { "- ${it.label}: ${it.amount}" } } } + week?.extra.orEmpty().filter { it !in week!!.bought }.let { l -> if (l.isEmpty()) l else listOf("") + l.map { "- $it" } }
        context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, (listOf(t("Shopping list", "قائمة التسوق")) + lines).joinToString("\n")), null))
    }
    Page(t("Shopping list", "قائمة التسوق"), { vm.back() }, above = week?.let { t("Meals from ${shortDate(maxOf(it.start, vm.today))} to ${shortDate(it.end)}", "وجبات ${shortDate(maxOf(it.start, vm.today))} إلى ${shortDate(it.end)}") },
        actions = { if (list.isNotEmpty()) PlainButton(Icons.Rounded.Share, t("Share the list", "مشاركة القائمة"), onClick = send) }) {
        if (week == null || (list.isEmpty() && week.extra.isEmpty())) Empty(Icons.Rounded.ShoppingCart, t("Nothing to buy yet", "لا شيء للشراء بعد"), t("Plan a week of meals first.", "خطط وجبات الأسبوع أولًا."))
        if (week != null) {
            val all = list.map { it.name } + week.extra; val got = all.count { it in week.bought }
            if (all.isNotEmpty()) Card {
                Text(t("$got of ${all.size} in the basket", "$got من ${all.size} في السلة"), style = Type.head)
                Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(pal.fill)) { Box(Modifier.fillMaxWidth(got / all.size.toFloat()).fillMaxHeight().background(pal.energy)) }
            }
            @Composable fun line(name: String, label: String, amount: String?, trail: (@Composable RowScope.() -> Unit)? = null) {
                val on = name in week.bought
                Row(Modifier.fillMaxWidth().press(shrink = false, role = androidx.compose.ui.semantics.Role.Checkbox) { tick(name) }.semantics { toggleableState = ToggleableState(on) }.heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 9.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    Icon(if (on) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked, null, Modifier.size(24.dp), tint = if (on) pal.energy else pal.soft)
                    Text(label, Modifier.weight(1f), color = if (on) pal.soft else pal.text, textDecoration = if (on) TextDecoration.LineThrough else null)
                    amount?.let { Soft(it, style = Type.body) }; trail?.invoke(this)
                }
            }
            Aisle.entries.forEach { a -> val some = list.filter { it.aisle == a }; if (some.isNotEmpty()) Group(a.label) { some.forEachIndexed { i, x -> if (i > 0) Divider(52.dp); line(x.name, x.label, x.amount) } } }
            Group(t("Your own", "إضافاتك")) {
                week.extra.forEach { x -> line(x, x, null) { RoundButton(Icons.Rounded.Close, t("Remove $x", "إزالة $x"), tint = pal.soft, size = 28.dp) { change { it.copy(extra = it.extra - x, bought = it.bought - x) } } }; Divider(52.dp) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextRow(t("Add something", "أضف شيئًا"), own, Modifier.weight(1f)) { own = it.take(60) }
                    if (own.isNotBlank()) RoundButton(Icons.Rounded.Add, t("Add to the list", "أضف إلى القائمة")) { val x = own.trim(); change { if (x in it.extra) it else it.copy(extra = it.extra + x) }; own = "" }
                    Spacer(Modifier.width(8.dp))
                }
            }
            Soft(t("Amounts are for one person and rounded up. Rice, pasta and lentils are dry weights, meat is raw.", "الكميات لشخص واحد ومقربة إلى الأعلى. الأرز والمعكرونة والعدس بالوزن الجاف واللحم نيء."), Modifier.padding(horizontal = 16.dp), Type.note)
        }
    }
}
