package app.offlinefit

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Restaurant
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import app.offlinefit.core.*
import kotlin.math.roundToInt

/** Everything that can be followed about food. Null values are ones that a food does not state. */
enum class Nutrient(private val en: String, private val ar: String, val of: (Nutrients) -> Double?, val most: Boolean = false) {
    KCAL("Calories", "السعرات", { it.kcal }), PROTEIN("Protein", "البروتين", { it.protein }), FAT("Fat", "الدهون", { it.fat }), CARBS("Carbs", "الكربوهيدرات", { it.carbs }),
    FIBER("Fiber", "الألياف", { it.fiber }), NET("Net carbs", "الكارب الصافي", { n -> (n.carbs - (n.fiber ?: 0.0)).coerceAtLeast(0.0) }), SUGAR("Sugar", "السكر", { it.sugar }),
    SAT("Saturated fat", "الدهون المشبعة", { it.satFat }, true), SALT("Salt", "الملح", { it.sodiumMg?.div(400) }, true);

    val label get() = t(en, ar)
    val unit get() = if (this == KCAL) kcalUnit else gram
    /** 30 g of fiber, at most 6 g of salt and a tenth of the energy from saturated fat are what the German Nutrition Society advises. */
    fun target(p: WeightPlan): Double? = when (this) { KCAL -> p.targetKcal.toDouble(); PROTEIN -> p.proteinG.toDouble(); FAT -> p.fatG.toDouble(); CARBS -> p.carbsG.toDouble(); FIBER -> 30.0; NET -> (p.carbsG - 30.0).coerceAtLeast(20.0).coerceAtMost(p.carbsG.toDouble()); SUGAR -> null; SAT -> p.targetKcal * 0.1 / 9; SALT -> 6.0 }
    fun text(v: Double) = if (this == SALT || (v < 10 && this != KCAL)) v.short() else v.roundToInt().grouped()
    val color @Composable get() = when (this) { KCAL -> pal.energy; PROTEIN -> pal.protein; FAT, SAT -> pal.fat; CARBS, NET, FIBER, SUGAR -> pal.carbs; SALT -> pal.soft }
}

@Composable
fun RowScope.NutrientCard(vm: FitViewModel, n: Nutrient, sum: Nutrients, plan: WeightPlan) {
    val v = n.of(sum); val target = n.target(plan)
    HalfCard(n.label, t("Today", "اليوم"), v?.let(n::text) ?: "–", n.unit, { vm.open(Screen.NutrientPage(n)) }) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (target != null) { TargetBar(v ?: 0.0, target, n.color); Soft(if (n.most) t("At most ${n.text(target)} ${n.unit}", "${n.text(target)} ${n.unit} كحد أقصى") else t("Target ${n.text(target)} ${n.unit}", "الهدف ${n.text(target)} ${n.unit}"), style = Type.note, maxLines = 1) }
            else Soft(t("No target", "بلا هدف"), style = Type.note)
        }
    }
}

@Composable
fun NutritionScreen(vm: FitViewModel) {
    val plan = vm.plan ?: return; val sum = vm.data.totals(vm.today); val week = (vm.today - 6..vm.today).toList()
    Page(t("Nutrition", "التغذية"), { vm.back() }, actions = { PlainButton(Icons.Rounded.Restaurant, t("Food today", "طعام اليوم")) { vm.diary(vm.today) } }) {
        Section(t("Calories and macros", "السعرات والعناصر الكبرى"))
        Halves {
            val days = week.map { vm.data.totals(it) }; val logged = days.filter { it.kcal > 0 }
            HalfCard(t("Macros", "العناصر الكبرى"), t("Average of 7 days", "متوسط 7 أيام"), if (logged.isEmpty()) "–" else logged.map { it.kcal }.average().roundToInt().grouped(), kcalUnit, { vm.open(Screen.Calories) }) { MacroStacks(days) }
            NutrientCard(vm, Nutrient.KCAL, sum, plan)
        }
        Halves { NutrientCard(vm, Nutrient.PROTEIN, sum, plan); NutrientCard(vm, Nutrient.FAT, sum, plan) }
        Halves { NutrientCard(vm, Nutrient.CARBS, sum, plan); Spacer(Modifier.weight(1f)) }
        Section(t("Carb breakdown", "تفصيل الكربوهيدرات"))
        Halves { NutrientCard(vm, Nutrient.FIBER, sum, plan); NutrientCard(vm, Nutrient.NET, sum, plan) }
        Halves { NutrientCard(vm, Nutrient.SUGAR, sum, plan); Spacer(Modifier.weight(1f)) }
        Section(t("Fat and salt", "الدهون والملح"))
        Halves { NutrientCard(vm, Nutrient.SAT, sum, plan); NutrientCard(vm, Nutrient.SALT, sum, plan) }
        Soft(t("Fiber, sugar, saturated fat and salt only count foods that state them, so the real amount can be higher.", "الألياف والسكر والدهون المشبعة والملح تُحسب فقط من الأطعمة التي تذكرها، لذلك قد تكون الكمية الفعلية أعلى."), Modifier.padding(horizontal = 8.dp), Type.note)
    }
}

/** Seven thin columns, split into protein, fat and carbs by energy. */
@Composable
private fun MacroStacks(days: List<Nutrients>) {
    val top = days.maxOf { it.kcal }.coerceAtLeast(1.0)
    Row(Modifier.fillMaxWidth().height(54.dp), Arrangement.SpaceBetween, Alignment.Bottom) { days.forEach { n ->
        Column(Modifier.width(10.dp).clip(RoundedCornerShape(3.dp)), Arrangement.spacedBy(1.dp)) {
            val all = (n.carbs * 4 + n.fat * 9 + n.protein * 4).coerceAtLeast(1.0)
            if (n.kcal <= 0) Box(Modifier.fillMaxWidth().height(3.dp).background(pal.line))
            else listOf(n.carbs * 4 to pal.carbs, n.fat * 9 to pal.fat, n.protein * 4 to pal.protein).forEach { (k, c) -> Box(Modifier.fillMaxWidth().height((51 * n.kcal / top * k / all).dp).background(c)) }
        }
    } }
}

@Composable
fun NutrientScreen(vm: FitViewModel, n: Nutrient) {
    val plan = vm.plan ?: return
    var span by rememberSaveable { mutableIntStateOf(14) }
    val days = (vm.today - span + 1..vm.today).toList()
    val values = days.map { n.of(vm.data.totals(it)) ?: 0.0 }
    val logged = days.indices.filter { vm.data.totals(days[it]).kcal > 0 }
    Page(n.label, { vm.back() }) {
        Segments(listOf(7, 14, 30), span, { t("$it days", "$it يومًا") }) { span = it }
        FitCard(n.label, t("Last $span days", "آخر $span يومًا")) {
            if (logged.isEmpty()) Soft(t("Log some food to see this.", "سجّل بعض الطعام لترى هذا.")) else {
                Column { BigNumber(n.text(logged.map { values[it] }.average()), n.unit); Soft(t("Average on ${logged.size} logged days", "المعدل في ${logged.size} أيام مسجلة"), style = Type.note) }
                key(span) { Bars(days, values, n.target(plan), n.unit) }
            }
        }
        // Where it comes from
        val from = vm.data.entries.filter { it.epochDay in days }.groupBy { it.label }.mapValues { (_, l) -> l.sumOf { n.of(it.nutrients) ?: 0.0 } }.filter { it.value > 0 }.entries.sortedByDescending { it.value }.take(6)
        val all = values.sum()
        if (from.isNotEmpty() && all > 0) Group(t("Where most of it came from", "أكثر المصادر")) { from.forEachIndexed { i, (name, v) -> if (i > 0) Divider(); RowItem(name, value = "${(v / all * 100).roundToInt()}%") } }
    }
}
