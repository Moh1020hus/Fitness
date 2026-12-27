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
private val sep get() = if (Lang.arabic) "، " else ", "

/** Within a tenth or so of the target counts as reached: neither far too little nor too much. */
fun reached(kcal: Double, target: Int) = kcal >= target * 0.85 && kcal <= target * 1.1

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
        PlainButton(Icons.Rounded.History, t("Food history", "سجل الأطعمة")) { vm.open(Screen.History) }
        PlainButton(Icons.Outlined.Notifications, t("Reminders", "التذكيرات")) { vm.open(Screen.RemindersPage) }
    }, end = 96.dp) {
        // The two rings
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.press(shrink = false) { vm.diary(day) }) {
                TwoRings((sum.kcal / plan.targetKcal).toFloat(), moves.steps / d.stepGoal.toFloat(), 184.dp, 8.dp, 9.dp) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(sum.kcal.roundToInt().toString(), style = Type.huge.copy(fontSize = if (sum.kcal >= 1000) 44.sp else 54.sp), color = pal.energy, maxLines = 1)
                        Text(moves.steps.toString(), style = Type.number, color = pal.steps, maxLines = 1)
                    }
                }
            }
            Row(Modifier.padding(top = 18.dp), Arrangement.spacedBy(22.dp)) {
                Legend(Icons.Rounded.LocalFireDepartment, t("Calories", "السعرات"), pal.energy)
                Legend(Icons.AutoMirrored.Rounded.DirectionsWalk, t("Steps", "الخطوات"), pal.steps)
            }
            Row(Modifier.fillMaxWidth().padding(top = 26.dp, bottom = 12.dp)) {
                val left = plan.targetKcal - sum.kcal.roundToInt()
                Stat(abs(left).grouped(), if (left >= 0) t("kcal left", "سعرة متبقية") else t("kcal over", "سعرة زائدة"), Modifier.weight(1f)) { vm.diary(day) }
                Stat((plan.proteinG - sum.protein.roundToInt()).coerceAtLeast(0).toString(), t("g protein left", "غ بروتين متبقٍ"), Modifier.weight(1f)) { vm.diary(day) }
                Stat(vm.km(day).short(), t("km", "كم"), Modifier.weight(1f)) { vm.open(Screen.StepsPage) }
            }
        }

        d.draft?.let { w ->
            FitCard(t("${w.label} is not finished", "لم تكتمل: ${w.label}"), onOpen = { vm.open(Screen.WorkoutNow) }) { CardLink(t("Continue", "متابعة")) { vm.open(Screen.WorkoutNow) } }
        }

        // What to eat next
        val suggestion = remember(d, day, vm.shuffles.toMap(), Lang.arabic) { vm.suggestions(day).let { all -> all.firstOrNull { it.meal == vm.mealNow() } ?: all.firstOrNull() } }
        val eaten = d.on(day)
        FitCard(t("Food today", "طعام اليوم"), if (eaten.isEmpty()) t("Nothing logged yet", "لم تسجل شيئًا بعد") else Meal.entries.filter { m -> eaten.any { it.meal == m } }.joinToString(sep) { it.label },
            onOpen = { vm.diary(day) }, onAdd = { vm.day = day; vm.open(Screen.AddFood(vm.mealNow(), day)) }, addLabel = t("Add food", "إضافة طعام")) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                MacroBar(t("Protein", "بروتين"), sum.protein, plan.proteinG, pal.protein, Modifier.weight(1f))
                MacroBar(t("Carbs", "كارب"), sum.carbs, plan.carbsG, pal.carbs, Modifier.weight(1f))
                MacroBar(t("Fat", "دهون"), sum.fat, plan.fatG, pal.fat, Modifier.weight(1f))
            }
            suggestion?.let { s ->
                Divider(0.dp)
                val n = s.idea.nutrients
                Column { Soft(t("Suggestion for ${s.meal.label.lowercase()}", "اقتراح: ${s.meal.label}"), style = Type.note); Text(s.idea.name, style = Type.head); Soft(t("${n.kcal.roundToInt()} kcal, ${n.protein.roundToInt()} g protein", "${n.kcal.roundToInt()} سعرة، ${n.protein.roundToInt()} غ بروتين")) }
                Row(horizontalArrangement = Arrangement.spacedBy(26.dp)) {
                    CardLink(t("Add", "أضف")) { vm.logIdea(s.meal, day, s.idea) }
                    CardLink(t("Another", "غيره")) { vm.shuffles[day to s.meal] = (vm.shuffles[day to s.meal] ?: 0) + 1 }
                }
            }
        }

        // Seven small rings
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

        // Workouts of the week
        val planned = d.trainingPlan?.days?.size?.takeIf { it > 0 } ?: 3
        val monday = day - (java.time.LocalDate.ofEpochDay(day).dayOfWeek.value - 1)
        val done = d.workouts.count { it.epochDay in monday..day }
        FitCard(t("Your weekly target", "هدفك الأسبوعي"), week(monday), onOpen = { vm.open(Screen.Workouts) }) {
            Text(buildTarget(done, planned), style = Type.sub, color = pal.soft)
            Box(Modifier.fillMaxWidth().height(12.dp).clip(CircleShape).background(if (pal.dark) Color(0xFF2D4D48) else pal.energyTrack)) { if (done > 0) Box(Modifier.fillMaxWidth(minOf(1f, done / planned.toFloat())).fillMaxHeight().clip(CircleShape).background(pal.energy)) }
            Soft(t("Two or more strength workouts a week keep your muscles while your weight changes.", "تمرينان أو أكثر لتقوية العضلات كل أسبوع يحافظان على عضلاتك أثناء تغير وزنك."), style = Type.sub)
        }

        if (moves.steps == 0 && !d.followActivity && shown("steps")) FitCard(t("Count your steps", "عُدّ خطواتك"), onHide = { vm.hide("steps") }) {
            Soft(t("Use this phone or your watch. Your daily calories then follow how much you move.", "استخدم هذا الهاتف أو ساعتك، وستتبع سعراتك اليومية مقدار حركتك."), style = Type.body)
            CardLink(t("Get started", "ابدأ")) { vm.open(Screen.StepsPage) }
        }

        FitCard(t("Water", "الماء"), t("Today", "اليوم")) {
            val ml = d.water[day] ?: 0
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { BigNumber(litres(ml), t("of ${litres(d.waterGoal)}", "من ${litres(d.waterGoal)}")) }
                RoundButton(Icons.Rounded.Remove, t("Less water", "ماء أقل"), size = 40.dp) { vm.drink(-250) }; Spacer(Modifier.width(12.dp))
                RoundButton(Icons.Rounded.Add, t("Add a glass", "أضف كوبًا"), size = 40.dp) { vm.drink(250) }
            }
            Box(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(pal.stepsTrack)) { if (ml > 0) Box(Modifier.fillMaxWidth(minOf(1f, ml / d.waterGoal.toFloat())).fillMaxHeight().clip(CircleShape).background(pal.steps)) }
        }

        Section(t("Trends", "الاتجاهات"), Modifier.padding(top = 8.dp))
        FitCard(t("Weight", "الوزن"), t("Last 30 days", "آخر 30 يومًا"), onOpen = { vm.open(Screen.Weight) }, onAdd = { vm.open(Screen.Weight) }, addLabel = t("Add weight", "إضافة وزن")) {
            val recent = WeightTrend.smooth(d.weighIns).filter { it.epochDay > day - 30 }
            Split({ BigNumber((d.currentProfile?.weightKg ?: 0.0).short(), t("kg", "كغ")); Text(t("Now", "الآن"), style = Type.note.copy(fontSize = 14.sp), color = pal.accent) }) {
                if (recent.size > 1) Spark(recent) else Soft(t("Weigh in regularly to see your trend", "سجّل وزنك بانتظام لترى الاتجاه"), style = Type.note, align = TextAlign.End, modifier = Modifier.fillMaxWidth())
            }
        }
        FitCard(t("Calories eaten", "السعرات المستهلكة"), t("Last 7 days", "آخر 7 أيام"), onOpen = { vm.open(Screen.Calories) }) {
            Split({ BigNumber(sum.kcal.roundToInt().grouped(), kcalUnit); Text(t("Today", "اليوم"), style = Type.note.copy(fontSize = 14.sp), color = pal.accent) }) { WeekBars(kcal, week, pal.accent) }
        }
        FitCard(t("Steps", "الخطوات"), t("Last 7 days", "آخر 7 أيام"), onOpen = { vm.open(Screen.StepsPage) }) {
            Split({ Text(moves.steps.grouped(), style = Type.number.copy(fontSize = 25.sp), color = pal.accent); Text(t("Today", "اليوم"), style = Type.note.copy(fontSize = 14.sp), color = pal.accent) }) { WeekBars(week.map { vm.steps.log[it].steps.toDouble() }, week, pal.accent) }
        }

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
    }
}

private fun week(monday: Long) = t("${shortDate(monday)} to ${shortDate(monday + 6)}", "${shortDate(monday)} إلى ${shortDate(monday + 6)}")

@Composable
private fun buildTarget(done: Int, planned: Int) = androidx.compose.ui.text.buildAnnotatedString {
    pushStyle(androidx.compose.ui.text.SpanStyle(color = pal.energy, fontSize = 25.sp, fontFamily = Type.number.fontFamily, fontWeight = FontWeight.Normal)); append("$done"); pop()
    append(t("  of $planned workouts", "  من $planned تمارين"))
}

/** Number on the left, small chart on the right, as on every card of the home page. */
@Composable
private fun Split(left: @Composable ColumnScope.() -> Unit, right: @Composable () -> Unit) = Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
    Column(Modifier.widthIn(min = 92.dp), content = left); Box(Modifier.weight(1f)) { right() }
}

@Composable
private fun Spark(points: List<WeighIn>) {
    val color = pal.accent
    androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(62.dp).padding(6.dp)) {
        val x0 = points.first().epochDay; val span = (points.last().epochDay - x0).coerceAtLeast(1).toFloat()
        val low = points.minOf { it.kg }; val high = maxOf(points.maxOf { it.kg }, low + 0.5)
        fun at(w: WeighIn) = androidx.compose.ui.geometry.Offset((w.epochDay - x0) / span * size.width, ((high - w.kg) / (high - low) * size.height).toFloat())
        points.zipWithNext { a, b -> drawLine(color, at(a), at(b), 2.dp.toPx(), androidx.compose.ui.graphics.StrokeCap.Round) }
        drawCircle(color, 4.5.dp.toPx(), at(points.last()))
    }
}

@Composable
private fun Legend(icon: ImageVector, text: String, color: Color) = Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    Icon(icon, null, Modifier.size(20.dp), tint = color); Text(text, style = Type.head.copy(fontSize = 17.sp))
}

@Composable
private fun Stat(value: String, label: String, modifier: Modifier, onClick: () -> Unit) = Column(modifier.press(onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally) {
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
            val events = buildList {
                d.workouts.filter { it.epochDay == day }.reversed().forEach { w -> add(Happened(Icons.Rounded.FitnessCenter, p.accent, w.label, t("${w.durationMin} min, ${setsText(w.setCount)}", "${w.durationMin} دقيقة، ${w.setCount} مجموعات"), null) { vm.open(Screen.Workouts) }) }
                d.weighIns.firstOrNull { it.epochDay == day }?.let { w -> add(Happened(Icons.Rounded.MonitorWeight, p.fat, t("Weigh-in", "قياس الوزن"), "${w.kg.short()} ${t("kg", "كغ")}", null) { vm.open(Screen.Weight) }) }
                Meal.entries.reversed().forEach { m -> d.entries.filter { it.epochDay == day && it.meal == m }.takeIf { it.isNotEmpty() }?.let { l ->
                    add(Happened(mealIcon(m), p.energy, m.label, l.joinToString(sep) { it.label }, "${l.sumOf { it.nutrients.kcal }.roundToInt().grouped()} $kcalUnit") { vm.diary(day) })
                } }
            }
            Group(dayName(day, vm.today).let { if (day >= vm.today - 1) it else "$it$sep${shortDate(day)}" }) {
                events.forEachIndexed { i, e -> if (i > 0) Divider(68.dp); RowItem(e.title, sub = e.sub, value = e.value, lead = { Badge(e.icon, e.color, 38.dp) }) { e.open() } }
            }
        }
    }
}
