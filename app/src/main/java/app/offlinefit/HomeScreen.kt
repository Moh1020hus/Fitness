package app.offlinefit

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Assignment
import androidx.compose.material.icons.automirrored.rounded.DirectionsRun
import androidx.compose.material.icons.automirrored.rounded.DirectionsWalk
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.offlinefit.core.*
import kotlin.math.abs
import kotlin.math.roundToInt

fun litres(ml: Int) = "${(ml / 1000.0).let { if (ml % 100 == 0) it.short() else "%.2f".format(java.util.Locale.US, it) }} ${t("l", "ل")}"
val sep get() = if (Lang.arabic) "، " else ", "

/** Within a tenth or so of the target counts as reached: neither far too little nor too much. */
fun reached(kcal: Double, target: Int) = kcal >= target * 0.85 && kcal <= target * 1.1

/** The pages at the top and the cards below them, in their first order. Everything can be moved or hidden. */
val homePages get() = listOf("p-rings" to t("Rings", "الحلقات"), "p-week" to t("This week's nutrition", "تغذية هذا الأسبوع"), "p-energy" to t("Energy balance", "ميزان الطاقة"), "p-day" to t("Today's nutrition", "تغذية اليوم"))
val homeCards get() = listOf("food" to t("Food today", "طعام اليوم"), "insights" to t("Insights", "تحليلات"), "goals" to t("Your daily goals", "أهدافك اليومية"), "workouts" to t("Your weekly target", "هدفك الأسبوعي"), "body" to t("Body", "الجسم"),
    "habits" to t("Habits", "العادات"), "water" to t("Water", "الماء"), "nutrition" to t("Nutrition", "التغذية"), "stepcard" to t("Steps", "الخطوات"))
/** Small cards inside a section, which can be switched off one by one. */
val homeParts get() = mapOf("insights" to listOf("i-burn" to t("Calories burned", "السعرات المحروقة"), "i-trend" to t("Weight trend", "اتجاه الوزن")), "body" to listOf("b-weight" to t("Weight", "الوزن"), "b-fat" to t("Body fat", "دهون الجسم")),
    "habits" to listOf("h-weigh" to t("Weigh-in", "قياس الوزن"), "h-food" to t("Food log", "سجل الطعام")))
fun List<Pair<String, String>>.inOrder(saved: List<String>) = sortedBy { (id, _) -> saved.indexOf(id).let { if (it < 0) Int.MAX_VALUE else it } }

@Composable
fun HomeScreen(vm: FitViewModel) {
    val d = vm.data
    val plan = vm.plan ?: return
    val day = vm.today
    val week = (day - 6..day).toList()
    val sum = d.totals(day)
    val moves = vm.steps.log[day]
    fun shown(card: String) = card !in d.hidden
    Page("", actions = {
        PlainButton(Icons.Rounded.Tune, t("Change this page", "تعديل هذه الصفحة")) { vm.open(Screen.EditHome) }
        PlainButton(Icons.Rounded.History, t("Food history", "سجل الأطعمة")) { vm.open(Screen.History) }
        PlainButton(Icons.Outlined.Notifications, t("Reminders", "التذكيرات")) { vm.open(Screen.RemindersPage) }
    }, end = 96.dp) {
        TopPages(vm, plan)

        d.draft?.let { w ->
            FitCard(t("${w.label} is not finished", "لم تكتمل: ${w.label}"), onOpen = { vm.open(Screen.WorkoutNow) }) { CardLink(t("Continue", "متابعة")) { vm.open(Screen.WorkoutNow) } }
        }
        FastingCard(vm)
        val moon = remember(day) { Ramadan.next(day).first }
        if (d.fasting?.takeIf { it.on && it.end >= day } == null && moon - day <= 14 && shown("ramadan-$moon")) FitCard(if (moon <= day) t("Ramadan is now", "نحن في رمضان") else t("Ramadan is close", "اقترب رمضان"), onHide = { vm.hide("ramadan-$moon") }) {
            Soft(t("Meals, reminders and training can follow iftar and suhoor.", "يمكن للوجبات والتذكيرات والتدريب أن تتبع الإفطار والسحور."), style = Type.body); CardLink(t("Set it up", "إعداد")) { vm.open(Screen.FastingPage) }
        }
        if (vm.backups.failed) FitCard(t("The last backup did not work", "لم تنجح آخر نسخة احتياطية"), onOpen = { vm.open(Screen.BackupPage) }) { CardLink(t("Look at it", "عرض")) { vm.open(Screen.BackupPage) } }
        else if (vm.backups.folder == null && shown("backup")) FitCard(t("Keep your data safe", "احمِ بياناتك"), onHide = { vm.hide("backup") }) {
            Soft(t("A daily backup of everything, with your progress photos. It takes a minute to set up.", "نسخة يومية من كل شيء مع صور تقدمك. يستغرق الإعداد دقيقة."), style = Type.body); CardLink(t("Set up backups", "إعداد النسخ")) { vm.open(Screen.BackupPage) }
        }
        if (vm.checkDue) FitCard(t("Your weekly check-in is ready", "مراجعتك الأسبوعية جاهزة"), onOpen = { vm.open(Screen.CheckIn) }) {
            Soft(t("See how the week went and whether your calories should change.", "اطّلع على نتائج الأسبوع وهل يجب تغيير سعراتك."), style = Type.body); CardLink(t("Start the check-in", "ابدأ المراجعة")) { vm.open(Screen.CheckIn) }
        }
        if (d.program == null && shown("program")) FitCard(t("Get your own program", "احصل على برنامجك"), onHide = { vm.hide("program") }) {
            Soft(t("A plan for every day of the week that adapts to what you really burn.", "خطة لكل يوم في الأسبوع تتكيف مع ما تحرقه فعليًا."), style = Type.body); CardLink(t("Set up my program", "إعداد برنامجي")) { vm.open(Screen.Setup(SetupMode.NEW)) }
        }

        homeCards.inOrder(d.homeOrder).filter { shown(it.first) }.forEach { (id, _) -> key(id) { when (id) {
            "food" -> FoodCard(vm, plan, sum)
            "goals" -> GoalsCard(vm, plan, week)
            "workouts" -> WorkoutsCard(vm)
            "water" -> WaterCard(vm)
            "insights" -> HomeSection(t("Insights", "تحليلات"), { vm.open(Screen.BurnPage) }) {
                Parts(d, "insights") { when (it) {
                    "i-burn" -> { val line = remember(d, day) { (6 downTo 0).map { x -> WeighIn(day - x, vm.plans.burn(day - x).kcal.toDouble()) } }
                        HalfCard(t("Calories burned", "السعرات المحروقة"), t("Last 7 days", "آخر 7 أيام"), line.last().kg.roundToInt().grouped(), kcalUnit, { vm.open(Screen.BurnPage) }) { Spark(line, 100.0) } }
                    else -> if (shut(vm, Lock.BODY)) HalfCard(t("Weight trend", "اتجاه الوزن"), t("Locked", "مقفل"), "–", "", { vm.open(Screen.GoalPage) }) { Icon(Icons.Rounded.Lock, null, tint = pal.soft) } else { val line = WeightTrend.smooth(d.weighIns).filter { w -> w.epochDay > day - 30 }
                        HalfCard(t("Weight trend", "اتجاه الوزن"), t("Last 30 days", "آخر 30 يومًا"), (line.lastOrNull()?.kg ?: d.currentProfile!!.weightKg).short(), kg, { vm.open(Screen.GoalPage) }) { if (line.isNotEmpty()) Spark(line) } }
                } }
            }
            "body" -> Private(vm, t("Body", "الجسم")) { HomeSection(t("Body", "الجسم"), { vm.open(Screen.Body) }) { Parts(d, "body") { if (it == "b-weight") WeightCard(vm) else FatCard(vm) } } }
            "habits" -> HomeSection(t("Habits", "العادات"), null) { Parts(d, "habits") {
                val weigh = it == "h-weigh"; val done = if (weigh) d.weighIns.map { w -> w.epochDay }.toSet() else d.entries.map { e -> e.epochDay }.toSet()
                HalfCard(if (weigh) t("Weigh-in", "قياس الوزن") else t("Food log", "سجل الطعام"), t("Last 4 weeks", "آخر 4 أسابيع"), "${done.count { x -> x in monday(day)..day }}/7", t("this week", "هذا الأسبوع"), { vm.open(if (weigh) Screen.WeighDays else Screen.FoodDays) }) { FourWeeks(done, day) }
            } }
            "nutrition" -> HomeSection(t("Nutrition", "التغذية"), { vm.open(Screen.NutritionPage) }) { Halves { NutrientCard(vm, Nutrient.KCAL, sum, plan); NutrientCard(vm, Nutrient.FIBER, sum, plan) } }
            "stepcard" -> if (moves.steps == 0 && !d.followActivity) { if (shown("steps")) FitCard(t("Count your steps", "عُدّ خطواتك"), onHide = { vm.hide("steps") }) {
                Soft(t("Use this phone or your watch. Your daily calories then follow how much you move.", "استخدم هذا الهاتف أو ساعتك، وستتبع سعراتك اليومية مقدار حركتك."), style = Type.body)
                CardLink(t("Get started", "ابدأ")) { vm.open(Screen.StepsPage) }
            } } else FitCard(t("Steps", "الخطوات"), t("Last 7 days", "آخر 7 أيام"), onOpen = { vm.open(Screen.StepsPage) }) {
                Split({ Text(moves.steps.grouped(), style = Type.number.copy(fontSize = 25.sp), color = pal.accent); Text(t("Today", "اليوم"), style = Type.note.copy(fontSize = 14.sp), color = pal.accent) }) { WeekBars(week.map { vm.steps.log[it].steps.toDouble() }, week, pal.accent) }
            }
        } } }

        val tips = listOf("meals", "reminders").filter { shown(it) && (it != "meals" || d.savedMeals.isEmpty()) && (it != "reminders" || d.reminders.none { r -> r.on }) }
        if (tips.isNotEmpty()) Section(t("Good to know", "معلومات مفيدة"), Modifier.padding(top = 8.dp))
        if ("meals" in tips) FitCard(t("Save what you eat often", "احفظ ما تأكله كثيرًا"), onHide = { vm.hide("meals") }) {
            Soft(t("Put a usual meal or a recipe together once, then add it with one tap.", "كوّن وجبة معتادة أو وصفة مرة واحدة ثم أضفها بلمسة."), style = Type.body)
            CardLink(t("Make a meal", "أنشئ وجبة")) { vm.open(Screen.Meals) }
        }
        if ("reminders" in tips) FitCard(t("Reminders", "التذكيرات"), onHide = { vm.hide("reminders") }) {
            Soft(t("For meals, water, training and weigh-ins, at the times you choose.", "للوجبات والماء والتدريب وقياس الوزن، في الأوقات التي تختارها."), style = Type.body)
            CardLink(t("Set reminders", "ضبط التذكيرات")) { vm.open(Screen.RemindersPage) }
        }
        LinkButton(t("Change this page", "تعديل هذه الصفحة"), Modifier.fillMaxWidth()) { vm.open(Screen.EditHome) }
    }
}

@Composable
private fun HomeSection(title: String, all: (() -> Unit)?, content: @Composable () -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { Section(title, Modifier.weight(1f)); all?.let { LinkButton(t("See all", "عرض الكل"), onClick = it) } }
    content()
}

@Composable
private fun Parts(d: AppData, section: String, part: @Composable RowScope.(String) -> Unit) {
    val on = homeParts.getValue(section).map { it.first }.filter { it !in d.hidden }
    if (on.isNotEmpty()) Halves { on.forEach { part(it) } }
}

/** Days as dots, one row a week, the newest at the bottom. */
@Composable
private fun FourWeeks(done: Set<Long>, today: Long) = Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(5.dp)) {
    (3 downTo 0).forEach { w -> Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) { (0..6).forEach { i -> val x = monday(today) - w * 7 + i; Box(Modifier.size(10.dp).clip(CircleShape).background(if (x in done) pal.energy else if (x <= today) pal.line else Color.Transparent)) } } }
}

@Composable
private fun FoodCard(vm: FitViewModel, plan: WeightPlan, sum: Nutrients) {
    val d = vm.data; val day = vm.today
    val suggestion = remember(d, day, vm.shuffles.toMap(), Lang.arabic) { vm.suggestions(day).let { all -> all.firstOrNull { it.meal == vm.mealNow() } ?: all.firstOrNull() } }
    val eaten = d.on(day)
    FitCard(t("Food today", "طعام اليوم"), if (eaten.isEmpty()) t("Nothing logged yet", "لم تسجل شيئًا بعد") else vm.mealsOn(day).filter { m -> eaten.any { it.meal == m } }.joinToString(sep) { d.mealName(it, day) },
        onOpen = { vm.diary(day) }, onAdd = { vm.day = day; vm.open(Screen.AddFood(vm.mealNow(), day)) }, addLabel = t("Add food", "إضافة طعام")) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            MacroBar(t("Protein", "بروتين"), sum.protein, plan.proteinG, pal.protein, Modifier.weight(1f))
            MacroBar(t("Carbs", "كارب"), sum.carbs, plan.carbsG, pal.carbs, Modifier.weight(1f))
            MacroBar(t("Fat", "دهون"), sum.fat, plan.fatG, pal.fat, Modifier.weight(1f))
        }
        suggestion?.let { s ->
            Divider(0.dp)
            val n = s.idea.nutrients
            Column { Soft(d.mealName(s.meal, day).let { if (s.planned) t("Planned for ${it.lowercase()}", "مخطط: $it") else t("Suggestion for ${it.lowercase()}", "اقتراح: $it") }, style = Type.note); Text(s.idea.name, style = Type.head); Soft(t("${n.kcal.roundToInt()} kcal, ${n.protein.roundToInt()} g protein", "${n.kcal.roundToInt()} سعرة، ${n.protein.roundToInt()} غ بروتين")) }
            Row(horizontalArrangement = Arrangement.spacedBy(26.dp)) {
                CardLink(t("Add", "أضف")) { vm.logIdea(s.meal, day, s.idea) }
                CardLink(t("Week plan", "خطة الأسبوع")) { vm.open(Screen.WeekMeals) }
                CardLink(t("Another", "غيره")) { vm.shuffles[day to s.meal] = (vm.shuffles[day to s.meal] ?: 0) + 1 }
            }
        }
    }
}

/** Seven small rings. */
@Composable
private fun GoalsCard(vm: FitViewModel, plan: WeightPlan, week: List<Long>) {
    val d = vm.data
    val kcal = week.map { d.totals(it).kcal }
    val targets = week.map { vm.planOn(it)?.targetKcal ?: plan.targetKcal }
    FitCard(t("Your daily goals", "أهدافك اليومية"), t("Last 7 days", "آخر 7 أيام"), onOpen = { vm.open(Screen.Calories) }) {
        val n = week.indices.count { reached(kcal[it], targets[it]) }
        Split({ Text("$n/7", style = Type.number, color = pal.accent); Text(t("Achieved", "تحققت"), style = Type.note.copy(fontSize = 14.sp), color = pal.accent) }) {
            WeekRow(week, Modifier.semantics { contentDescription = t("Calorie goal reached on $n of 7 days", "تحقق هدف السعرات في $n من 7 أيام") }) { i ->
                TwoRings((kcal[i] / targets[i]).toFloat(), vm.steps.log[week[i]].steps / d.stepGoal.toFloat(), 25.dp, 2.6.dp, 1.8.dp)
            }
        }
    }
}

@Composable
private fun WorkoutsCard(vm: FitViewModel) {
    val d = vm.data; val day = vm.today
    val planned = d.trainingPlan?.days?.size?.takeIf { it > 0 } ?: 3
    val done = d.workouts.count { it.epochDay in monday(day)..day }
    FitCard(t("Your weekly target", "هدفك الأسبوعي"), week(monday(day)), onOpen = { vm.open(Screen.Workouts) }) {
        Text(buildTarget(done, planned), style = Type.sub, color = pal.soft)
        Box(Modifier.fillMaxWidth().height(12.dp).clip(CircleShape).background(if (pal.dark) Color(0xFF2D4D48) else pal.energyTrack)) { if (done > 0) Box(Modifier.fillMaxWidth(minOf(1f, done / planned.toFloat())).fillMaxHeight().clip(CircleShape).background(pal.energy)) }
        Soft(t("Two or more strength workouts a week keep your muscles while your weight changes.", "تمرينان أو أكثر لتقوية العضلات كل أسبوع يحافظان على عضلاتك أثناء تغير وزنك."), style = Type.sub)
    }
}

@Composable
private fun WaterCard(vm: FitViewModel) = FitCard(t("Water", "الماء"), t("Today", "اليوم")) {
    val goal = vm.data.waterGoal; val ml = vm.data.water[vm.today] ?: 0
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { BigNumber(litres(ml), t("of ${litres(goal)}", "من ${litres(goal)}")) }
        RoundButton(Icons.Rounded.Remove, t("Less water", "ماء أقل"), size = 40.dp) { vm.drink(-250) }; Spacer(Modifier.width(12.dp))
        RoundButton(Icons.Rounded.Add, t("Add a glass", "أضف كوبًا"), size = 40.dp) { vm.drink(250) }
    }
    Box(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(pal.stepsTrack)) { if (ml > 0) Box(Modifier.fillMaxWidth(minOf(1f, ml / goal.toFloat())).fillMaxHeight().clip(CircleShape).background(pal.steps)) }
}

private fun week(monday: Long) = t("${shortDate(monday)} to ${shortDate(monday + 6)}", "${shortDate(monday)} إلى ${shortDate(monday + 6)}")

@Composable
private fun buildTarget(done: Int, planned: Int) = androidx.compose.ui.text.buildAnnotatedString {
    pushStyle(androidx.compose.ui.text.SpanStyle(color = pal.energy, fontSize = 25.sp, fontFamily = Type.number.fontFamily, fontWeight = FontWeight.Normal)); append("$done"); pop()
    append(t("  of $planned workouts", "  من $planned تمارين"))
}

/** Number on the left, small chart on the right, as on every card of the home page. */
@Composable
fun Split(left: @Composable ColumnScope.() -> Unit, right: @Composable () -> Unit) = Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
    Column(Modifier.widthIn(min = 92.dp), content = left); Box(Modifier.weight(1f)) { right() }
}

@Composable
fun Spark(points: List<WeighIn>, least: Double = 0.5) {
    val color = pal.accent
    androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(62.dp).padding(6.dp)) {
        val x0 = points.first().epochDay; val span = (points.last().epochDay - x0).coerceAtLeast(1).toFloat()
        val low = points.minOf { it.kg }; val high = maxOf(points.maxOf { it.kg }, low + least)
        fun at(w: WeighIn) = androidx.compose.ui.geometry.Offset((w.epochDay - x0) / span * size.width, ((high - w.kg) / (high - low) * size.height).toFloat())
        points.zipWithNext { a, b -> drawLine(color, at(a), at(b), 2.dp.toPx(), androidx.compose.ui.graphics.StrokeCap.Round) }
        drawCircle(color, 4.5.dp.toPx(), at(points.last()))
    }
}

@Composable
fun Legend(icon: ImageVector, text: String, color: Color) = Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    Icon(icon, null, Modifier.size(20.dp), tint = color); Text(text, style = Type.head.copy(fontSize = 17.sp))
}

@Composable
fun Stat(value: String, label: String, modifier: Modifier, onClick: () -> Unit) = Column(modifier.press(onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally) {
    Text(value, style = Type.title.copy(fontWeight = FontWeight.Normal), color = pal.accent, maxLines = 1); Text(label, style = Type.section.copy(fontSize = 15.sp), textAlign = TextAlign.Center)
}

/** Blue words that do something, at the bottom of a card. */
@Composable
fun CardLink(text: String, onClick: () -> Unit) = Box(Modifier.heightIn(min = 40.dp).press(onClick = onClick), Alignment.CenterStart) { Text(text, style = Type.head.copy(fontSize = 16.sp), color = pal.accent) }

private data class Happened(val icon: ImageVector, val color: Color, val title: String, val sub: String, val value: String?, val open: () -> Unit)

/** Everything that was logged, newest day first. */
@Composable
fun JournalScreen(vm: FitViewModel) {
    val d = vm.data; val p = pal
    val days = (d.entries.map { it.epochDay } + d.workouts.map { it.epochDay } + d.weighIns.map { it.epochDay }).distinct().filter { it <= vm.today + 1 }.sortedDescending().take(60)
    Page(t("Journal", "اليوميات"), end = 96.dp) {
        if (days.isEmpty()) Column(Modifier.fillMaxWidth().padding(top = 130.dp), Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally) {
            Icon(Icons.AutoMirrored.Outlined.Assignment, null, Modifier.size(120.dp), tint = if (p.dark) Color(0xFF3C4556) else Color(0xFFC6DAFC))
            Text(t("No entries yet", "لا توجد مدخلات بعد"), style = Type.title.copy(fontSize = 20.sp))
            Soft(t("Food, workouts and weigh-ins you add show up here.", "ما تضيفه من طعام وتمارين وقياسات وزن يظهر هنا."), Modifier.padding(horizontal = 40.dp), Type.body, TextAlign.Center)
        }
        days.forEach { day ->
            val hidden = shut(vm, Lock.BODY)
            val events = buildList {
                d.workouts.filter { it.epochDay == day }.reversed().forEach { w -> add(Happened(Icons.Rounded.FitnessCenter, p.accent, w.label, t("${w.durationMin} min, ${setsText(w.setCount)}", "${w.durationMin} دقيقة، ${w.setCount} مجموعات"), null) { vm.open(Screen.Workouts) }) }
                d.weighIns.firstOrNull { it.epochDay == day }?.let { w -> add(Happened(Icons.Rounded.MonitorWeight, p.fat, t("Weigh-in", "قياس الوزن"), if (hidden) t("Locked", "مقفل") else "${w.kg.short()} ${t("kg", "كغ")}", null) { vm.open(Screen.Weight) }) }
                Meal.entries.reversed().forEach { m -> d.entries.filter { it.epochDay == day && it.meal == m }.takeIf { it.isNotEmpty() }?.let { l ->
                    add(Happened(mealIcon(m), p.energy, d.mealName(m, day), l.joinToString(sep) { it.label }, "${l.sumOf { it.nutrients.kcal }.roundToInt().grouped()} $kcalUnit") { vm.diary(day) })
                } }
            }
            Group(dayName(day, vm.today).let { if (day >= vm.today - 1) it else "$it$sep${shortDate(day)}" }) {
                events.forEachIndexed { i, e -> if (i > 0) Divider(68.dp); RowItem(e.title, sub = e.sub, value = e.value, lead = { Badge(e.icon, e.color, 38.dp) }) { e.open() } }
            }
        }
    }
}
